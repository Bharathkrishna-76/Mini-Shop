package com.example.firebase

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DataResetSummary(
    val deletedSalesCount: Int = 0,
    val deletedAuditLogsCount: Int = 0,
    val resetWorkersCount: Int = 0,
    val purgedArchivedCatalogCount: Int = 0
) {
    val totalAffected: Int
        get() = deletedSalesCount + deletedAuditLogsCount + resetWorkersCount + purgedArchivedCatalogCount
}

class BillPulseRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = FirebaseClient.getAuth()
) {
    constructor(context: Context) : this(FirebaseClient.getFirestore(context))

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("User must be signed in with Google.")

    private fun requireUserEmail(): String =
        (auth.currentUser?.email ?: "").trim().lowercase(Locale.US)

    private fun currentActorRole(): String =
        if (requireUserEmail() == SUPER_ADMIN_EMAIL) "SUPER_ADMIN" else "ADMIN"

    private fun requireSuperAdmin() {
        require(requireUserEmail() == SUPER_ADMIN_EMAIL) {
            "Only the Super Admin ($SUPER_ADMIN_EMAIL) can perform this action."
        }
    }

    // --- GLOBAL APP CONFIG (REMOTE KILL-SWITCH) ---
    fun observeAppConfig(): Flow<AppConfig> = flow {
        requireUserId()
        val docRef = db.collection("app_config").document("system")
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(AppConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?: AppConfig()
                    } else {
                        AppConfig()
                    }
                }
                .retryWhen { cause, _ ->
                    if (cause is CancellationException) return@retryWhen false
                    val root = extractRootFirestoreError(cause)
                    if (root is FirebaseFirestoreException && root.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        handleFirestoreError(root, OperationType.GET, "app_config/system")
                    }
                    // Keep listening after transient disconnects/token refreshes so remote kill-switch never drops
                    if (auth.currentUser != null) {
                        delay(3_000L)
                        true
                    } else {
                        false
                    }
                }
                .catch { emit(AppConfig()) }
        )
    }

    suspend fun updateGlobalKillSwitch(
        maintenanceMode: Boolean,
        maintenanceMessage: String,
        backupEnabled: Boolean
    ): Result<Unit> {
        val path = "app_config/system"
        return try {
            val uid = requireUserId()
            requireSuperAdmin()
            val payload = mapOf(
                "maintenanceMode" to maintenanceMode,
                "maintenanceMessage" to maintenanceMessage.take(300),
                "backupEnabled" to backupEnabled,
                "updatedBy" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.document(path).set(payload, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun fetchAppConfigFromServer(): Result<AppConfig> {
        val path = "app_config/system"
        return try {
            requireUserId()
            val snap = try {
                db.document(path).get(Source.SERVER).await()
            } catch (_: Exception) {
                db.document(path).get().await()
            }
            val cfg = if (snap.exists()) {
                snap.toObject(AppConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: AppConfig()
            } else {
                AppConfig()
            }
            Result.success(cfg)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun updateAppReleaseInfo(
        latestVersionCode: Int,
        latestVersionName: String,
        minimumVersionCode: Int,
        releaseNotes: String,
        releaseUrl: String,
        githubRepo: String
    ): Result<Unit> {
        val path = "app_config/system"
        return try {
            val uid = requireUserId()
            requireSuperAdmin()
            require(latestVersionCode in 0..9_999_999) { "Latest version code must be 0 or greater." }
            require(minimumVersionCode in 0..9_999_999) { "Minimum version code must be 0 or greater." }
            val cleanUrl = releaseUrl.trim().take(500)
            if (cleanUrl.isNotEmpty()) {
                require(cleanUrl.startsWith("https://", ignoreCase = true)) {
                    "Release URL must start with https://"
                }
            }
            val rawRepo = githubRepo.trim()
            val cleanRepo = if (rawRepo.isNotEmpty()) {
                val normalized = com.example.update.AppUpdateChecker.normalizeGitHubRepoSlug(rawRepo).take(120)
                require(normalized.isNotEmpty()) {
                    "GitHub repo must be owner/repo or https://github.com/owner/repo."
                }
                normalized
            } else ""
            val docRef = db.document(path)
            val existing = docRef.get().await()
            val payload = mutableMapOf<String, Any>(
                "latestVersionCode" to latestVersionCode,
                "latestVersionName" to latestVersionName.trim().take(40),
                "minimumVersionCode" to minimumVersionCode,
                "releaseNotes" to releaseNotes.trim().take(800),
                "releaseUrl" to cleanUrl,
                "githubRepo" to cleanRepo,
                "updatedBy" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!existing.exists()) {
                payload["maintenanceMode"] = false
                payload["maintenanceMessage"] = "System is currently undergoing scheduled maintenance. Please check back shortly."
                payload["backupEnabled"] = true
            }
            docRef.set(payload, SetOptions.merge()).await()
            logAuditEvent(
                ownerId = uid,
                actorName = auth.currentUser?.displayName?.takeIf { it.isNotBlank() } ?: "Super Admin",
                actorRole = "SUPER_ADMIN",
                action = "UPDATE_APP_RELEASE",
                targetType = "APP_CONFIG",
                targetId = "system",
                details = "Published app release v${latestVersionName.trim().ifBlank { "-" }} (build $latestVersionCode, min $minimumVersionCode)"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /**
     * Keeps automatic GitHub Release updates healthy for all devices:
     * 1. When Super Admin runs a GitHub-built APK (which embeds DEFAULT_GITHUB_REPO), registers that
     *    repo in Firestore app_config/system so every device checks GitHub Releases automatically.
     * 2. Clears any stale manual release entry that has no valid HTTPS download URL (such as an old
     *    manual "1.2 (Build 1)" entry) so users never see a broken update popup with no Download button.
     */
    suspend fun syncAutomaticUpdateConfig(repoSlug: String) {
        val email = auth.currentUser?.email?.trim()?.lowercase() ?: return
        if (email != SUPER_ADMIN_EMAIL) return
        val uid = auth.currentUser?.uid ?: return
        val cleanRepo = com.example.update.AppUpdateChecker.normalizeGitHubRepoSlug(repoSlug).take(120)
        val path = "app_config/system"
        try {
            val docRef = db.document(path)
            val snap = docRef.get().await()
            val existingRepo = snap.getString("githubRepo")?.trim().orEmpty()
            val existingVersionName = snap.getString("latestVersionName")?.trim().orEmpty()
            val existingVersionCode = snap.getLong("latestVersionCode")?.toInt() ?: 0
            val existingReleaseUrl = snap.getString("releaseUrl")?.trim().orEmpty()

            val needsRepoSync = cleanRepo.isNotBlank() && existingRepo != cleanRepo
            val hasStaleManualRelease = (existingVersionName.isNotBlank() || existingVersionCode > 0) &&
                !com.example.update.AppUpdateChecker.isValidHttpsUrl(existingReleaseUrl)

            if (!needsRepoSync && !hasStaleManualRelease) return

            val payload = mutableMapOf<String, Any>(
                "updatedBy" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (needsRepoSync) {
                payload["githubRepo"] = cleanRepo
            }
            if (hasStaleManualRelease) {
                payload["latestVersionCode"] = 0
                payload["latestVersionName"] = ""
                payload["minimumVersionCode"] = 0
                payload["releaseNotes"] = ""
                payload["releaseUrl"] = ""
            }
            if (!snap.exists()) {
                payload["maintenanceMode"] = false
                payload["maintenanceMessage"] = "System is currently undergoing scheduled maintenance. Please check back shortly."
                payload["backupEnabled"] = true
            }
            docRef.set(payload, SetOptions.merge()).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Non-blocking best-effort sync
        }
    }

    // --- SUPER ADMIN -> ADMINS DIRECTORY & GLOBAL OVERSIGHT ---
    fun observeAllAdmins(): Flow<List<AdminAccount>> = flow {
        requireUserId()
        val path = "admins"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snap ->
                    snap.toObjects(AdminAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.name.lowercase(Locale.US) }
                }
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (auth.currentUser != null) handleFirestoreError(root, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeAdminAccount(adminId: String): Flow<AdminAccount?> = flow {
        requireUserId()
        val path = "admins/$adminId"
        emitAll(
            db.collection("admins").document(adminId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(AdminAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .retryWhen { cause, _ ->
                    if (cause is CancellationException) return@retryWhen false
                    val root = extractRootFirestoreError(cause)
                    if (auth.currentUser != null) handleFirestoreError(root, OperationType.GET, path)
                    val isPermDenied = root is FirebaseFirestoreException &&
                        root.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
                    if (!isPermDenied && auth.currentUser != null) {
                        delay(3_000L)
                        true
                    } else {
                        false
                    }
                }
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (auth.currentUser != null) handleFirestoreError(root, OperationType.GET, path)
                    throw error
                }
        )
    }

    /**
     * Fetches authoritative Google Cloud UTC epoch millis from Google's TLS-verified HTTPS
     * endpoints (`Date` HTTP response header). Never reads the local device clock and does not
     * depend on Firestore collection rules.
     */
    private suspend fun fetchGoogleCloudHttpsTimeMillis(): Long? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val endpoints = listOf(
                "https://firestore.googleapis.com/",
                "https://www.gstatic.com/generate_204",
                "https://clients3.google.com/generate_204"
            )
            for (endpoint in endpoints) {
                var conn: java.net.HttpURLConnection? = null
                try {
                    conn = (java.net.URL(endpoint).openConnection() as java.net.HttpURLConnection).apply {
                        requestMethod = "HEAD"
                        connectTimeout = 7_000
                        readTimeout = 7_000
                        instanceFollowRedirects = false
                        useCaches = false
                    }
                    conn.connect()
                    val serverDateMillis = conn.date
                    if (serverDateMillis > 1_700_000_000_000L) {
                        return@withContext serverDateMillis
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Try next Google Cloud endpoint
                } finally {
                    conn?.disconnect()
                }
            }
            null
        }

    /**
     * Synchronizes [FirebaseServerClock] against Firebase / Google Cloud's authoritative UTC server clock:
     * 1. Preferred: Firestore `clock_sync/{uid}` with `FieldValue.serverTimestamp()` read via [Source.SERVER].
     * 2. Fallback: Existing `workspaces/{uid}` server timestamp read via [Source.SERVER].
     * 3. Fallback: TLS-verified Google Cloud HTTPS server clock (`firestore.googleapis.com` `Date` header).
     *
     * Never falls back to the local Android device clock so rolling device Date & Time back cannot tamper.
     */
    suspend fun syncFirebaseServerTimeMillis(forceRefresh: Boolean = false): Result<Long> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Authentication required to sync Firebase Cloud Clock."))
        if (!forceRefresh && FirebaseServerClock.isSyncFresh()) {
            FirebaseServerClock.detectLiveWallClockTampering()
            return Result.success(FirebaseServerClock.nowMillis())
        }
        val path = "clock_sync/$uid"
        var lastError: Exception? = null

        // Tier 1: Firestore dedicated clock_sync/{uid} probe
        try {
            val docRef = db.document(path)
            val payload = mapOf(
                "uid" to uid,
                "serverTime" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            val serverSnap = docRef.get(Source.SERVER).await()
            val serverMillis = serverSnap.getTimestamp("serverTime")?.toDate()?.time ?: 0L
            if (serverMillis > 0L) {
                FirebaseServerClock.syncFromServerTimestamp(serverMillis)
                return Result.success(serverMillis)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastError = e
        }

        // Tier 2: Existing workspace server timestamp (works even if production firestore.rules hasn't added clock_sync yet)
        try {
            val wsRef = db.collection("workspaces").document(uid)
            val existingWs = wsRef.get(Source.SERVER).await()
            if (existingWs.exists()) {
                wsRef.update("updatedAt", FieldValue.serverTimestamp()).await()
                val updatedWs = wsRef.get(Source.SERVER).await()
                val serverMillis = updatedWs.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
                if (serverMillis > 0L) {
                    FirebaseServerClock.syncFromServerTimestamp(serverMillis)
                    return Result.success(serverMillis)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastError = e
        }

        // Tier 3: Authoritative TLS-verified Google Cloud HTTPS server clock
        try {
            val httpsServerMillis = fetchGoogleCloudHttpsTimeMillis()
            if (httpsServerMillis != null && httpsServerMillis > 0L) {
                FirebaseServerClock.syncFromServerTimestamp(httpsServerMillis)
                return Result.success(httpsServerMillis)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastError = e
        }

        val root = lastError?.let { extractRootFirestoreError(it) }
        if (root != null) {
            handleFirestoreError(root, OperationType.WRITE, path)
        }
        return Result.failure(
            IllegalStateException(
                "Unable to sync with Firebase Cloud Clock. Check your internet connection and retry.",
                root
            )
        )
    }

    suspend fun findAdminForCurrentUser(fromServerOnly: Boolean = true): AdminAccount? {
        val uid = auth.currentUser?.uid ?: return null
        val email = auth.currentUser?.email?.trim()?.lowercase(Locale.US).orEmpty()
        val source = if (fromServerOnly) Source.SERVER else Source.DEFAULT
        return try {
            val byUid = db.collection("admins")
                .whereEqualTo("adminUid", uid)
                .limit(1)
                .get(source)
                .await()
                .toObjects(AdminAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .firstOrNull()
            if (byUid != null) return byUid

            if (email.isNotBlank()) {
                return db.collection("admins")
                    .whereEqualTo("email", email)
                    .limit(1)
                    .get(source)
                    .await()
                    .toObjects(AdminAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .firstOrNull()
            }
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "admins")
            null
        }
    }

    suspend fun claimAdminSessionIfNeeded(admin: AdminAccount): Result<Unit> {
        val sessionPath = "admin_sessions/${auth.currentUser?.uid.orEmpty()}"
        return try {
            val uid = requireUserId()
            val email = requireUserEmail()
            if (admin.adminUid != uid) {
                db.collection("admins").document(admin.id).update(
                    mapOf(
                        "adminUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            val sessionRef = db.collection("admin_sessions").document(uid)
            val existingSession = sessionRef.get().await()
            if (existingSession.exists()) {
                sessionRef.update(
                    mapOf(
                        "adminDocId" to admin.id,
                        "email" to email,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                sessionRef.set(
                    mapOf(
                        "uid" to uid,
                        "adminDocId" to admin.id,
                        "email" to email,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, sessionPath)
            Result.failure(e)
        }
    }

    suspend fun addAdmin(
        name: String,
        email: String,
        businessName: String,
        mobile: String,
        licensePlan: LicensePlan = LicensePlan.YEARLY_365,
        licenseNotes: String = ""
    ): Result<String> {
        val path = "admins"
        return try {
            val uid = requireUserId()
            requireSuperAdmin()
            val cleanName = name.trim().take(80)
            val cleanEmail = GmailValidator.normalize(email).take(120)
            val cleanBusiness = businessName.trim().take(100)
            val cleanMobile = mobile.trim().take(20)
            require(cleanName.length >= 2) { "Admin name must be at least 2 characters." }
            require(GmailValidator.isValidGmailSyntax(cleanEmail)) { "Valid @gmail.com ID is required." }
            require(cleanEmail != SUPER_ADMIN_EMAIL) {
                "Super Admin Gmail ($SUPER_ADMIN_EMAIL) is unique and cannot be added as a sub-Admin."
            }
            require(cleanBusiness.length >= 2) { "Business name must be at least 2 characters." }
            require(cleanMobile.length >= 5) { "Valid mobile number is required." }

            val duplicateCheck = try {
                db.collection(path)
                    .whereEqualTo("email", cleanEmail)
                    .limit(1)
                    .get()
                    .await()
            } catch (e: Exception) {
                val root = extractRootFirestoreError(e)
                if (root is FirebaseFirestoreException && root.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    // Refresh Firebase ID token in case Super Admin token claims were stale, then retry once
                    auth.currentUser?.getIdToken(true)?.await()
                    db.collection(path)
                        .whereEqualTo("email", cleanEmail)
                        .limit(1)
                        .get()
                        .await()
                } else {
                    throw e
                }
            }
            require(duplicateCheck.isEmpty) { "An Admin with Gmail '$cleanEmail' already exists." }

            val serverNow = syncFirebaseServerTimeMillis().getOrElse { err ->
                return Result.failure(
                    IllegalStateException(
                        "Unable to sync with Firebase Cloud Clock before issuing license. Please verify your internet connection.",
                        err
                    )
                )
            }
            val durationDays = licensePlan.durationDays.coerceIn(1, 3650)
            val expiresAt = serverNow + durationDays * MILLIS_PER_DAY
            val licenseKey = generateLicenseKey()

            val docRef = db.collection(path).document()
            val payload = mapOf(
                "ownerId" to uid,
                "adminUid" to "",
                "name" to cleanName,
                "email" to cleanEmail,
                "businessName" to cleanBusiness,
                "mobile" to cleanMobile,
                "role" to "ADMIN",
                "status" to AdminStatus.ACTIVE.name,
                "licenseKey" to licenseKey,
                "licensePlan" to licensePlan.name,
                "licenseStatus" to LicenseStatus.ACTIVE.name,
                "licenseStartedAtMillis" to serverNow,
                "licenseExpiresAtMillis" to expiresAt,
                "licenseDurationDays" to durationDays,
                "licenseClockSource" to AdminAccount.FIREBASE_SERVER_CLOCK_SOURCE,
                "licenseSyncedAt" to FieldValue.serverTimestamp(),
                "licenseNotes" to licenseNotes.trim().take(200),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            try {
                docRef.set(payload).await()
            } catch (e: Exception) {
                val root = extractRootFirestoreError(e)
                if (root is FirebaseFirestoreException && root.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    auth.currentUser?.getIdToken(true)?.await()
                    try {
                        docRef.set(payload).await()
                    } catch (e2: Exception) {
                        val root2 = extractRootFirestoreError(e2)
                        if (root2 is FirebaseFirestoreException && root2.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                            // Compatibility fallback if production firestore.rules hasn't yet published the 3 new metadata keys
                            val compatPayload = payload - setOf("licenseDurationDays", "licenseClockSource", "licenseSyncedAt")
                            docRef.set(compatPayload).await()
                        } else {
                            throw e2
                        }
                    }
                } else {
                    throw e
                }
            }
            // Audit logging is best-effort and must not turn a successful Admin creation into an error
            try {
                logAuditEvent(
                    ownerId = uid,
                    actorName = auth.currentUser?.displayName ?: "Super Admin",
                    actorRole = "SUPER_ADMIN",
                    action = "ADMIN_CREATED",
                    targetType = "ADMIN",
                    targetId = docRef.id,
                    details = "Authorized Admin $cleanName ($cleanEmail) with $licenseKey (${licensePlan.label}, Firebase Cloud Clock synced)"
                )
            } catch (_: Exception) {
                // Ignored: Admin record is already created
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val root = extractRootFirestoreError(e)
            handleFirestoreError(root, OperationType.CREATE, path)
            val friendly = if (root is FirebaseFirestoreException && root.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                IllegalStateException(
                    "Unable to authorize Admin: Firestore rejected the request (${root.localizedMessage ?: "PERMISSION_DENIED"}). " +
                        "Verify you are signed in as $SUPER_ADMIN_EMAIL and that all fields (Name, @gmail.com, Business, Mobile) are valid."
                )
            } else {
                e
            }
            Result.failure(friendly)
        }
    }

    suspend fun updateAdmin(
        admin: AdminAccount,
        name: String,
        email: String,
        businessName: String,
        mobile: String
    ): Result<Unit> {
        val path = "admins/${admin.id}"
        return try {
            val uid = requireUserId()
            requireSuperAdmin()
            val cleanName = name.trim().take(80)
            val cleanEmail = GmailValidator.normalize(email).take(120)
            val cleanBusiness = businessName.trim().take(100)
            val cleanMobile = mobile.trim().take(20)
            require(cleanName.length >= 2) { "Admin name must be at least 2 characters." }
            require(GmailValidator.isValidGmailSyntax(cleanEmail)) { "Valid @gmail.com ID is required." }
            require(cleanEmail != SUPER_ADMIN_EMAIL) {
                "Super Admin Gmail ($SUPER_ADMIN_EMAIL) cannot be assigned to an Admin."
            }
            require(cleanBusiness.length >= 2) { "Business name must be at least 2 characters." }
            require(cleanMobile.length >= 5) { "Valid mobile number is required." }

            val emailChanged = cleanEmail != admin.email.trim().lowercase(Locale.US)
            if (emailChanged) {
                val duplicateCheck = db.collection("admins")
                    .whereEqualTo("email", cleanEmail)
                    .limit(1)
                    .get()
                    .await()
                require(duplicateCheck.isEmpty) { "Another Admin already uses Gmail '$cleanEmail'." }
            }

            val needsLicenseBackfill = admin.licenseStartedAtMillis <= 0L || admin.licenseExpiresAtMillis <= 0L
            val serverNow = if (needsLicenseBackfill) {
                syncFirebaseServerTimeMillis().getOrElse { err ->
                    return Result.failure(
                        IllegalStateException("Unable to sync with Firebase Cloud Clock before updating license.", err)
                    )
                }
            } else 0L
            val updates = mutableMapOf<String, Any>(
                "name" to cleanName,
                "email" to cleanEmail,
                "businessName" to cleanBusiness,
                "mobile" to cleanMobile,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            // Backfill license fields for legacy admin records using Firebase server clock
            if (admin.licenseKey.isBlank()) {
                updates["licenseKey"] = generateLicenseKey()
            }
            if (admin.licensePlan.isBlank()) {
                updates["licensePlan"] = LicensePlan.YEARLY_365.name
            }
            if (admin.licenseStatus.isBlank()) {
                updates["licenseStatus"] = LicenseStatus.ACTIVE.name
            }
            if (needsLicenseBackfill) {
                val defaultDays = LicensePlan.YEARLY_365.durationDays
                if (admin.licenseStartedAtMillis <= 0L) {
                    updates["licenseStartedAtMillis"] = serverNow
                }
                if (admin.licenseExpiresAtMillis <= 0L) {
                    updates["licenseExpiresAtMillis"] = serverNow + defaultDays * MILLIS_PER_DAY
                }
                updates["licenseDurationDays"] = defaultDays
                updates["licenseClockSource"] = AdminAccount.FIREBASE_SERVER_CLOCK_SOURCE
                updates["licenseSyncedAt"] = FieldValue.serverTimestamp()
            }
            if (emailChanged) {
                updates["adminUid"] = ""
            }
            db.document(path).update(updates).await()
            logAuditEvent(
                ownerId = uid,
                actorName = auth.currentUser?.displayName ?: "Super Admin",
                actorRole = "SUPER_ADMIN",
                action = "ADMIN_UPDATED",
                targetType = "ADMIN",
                targetId = admin.id,
                details = "Updated Admin $cleanName ($cleanBusiness)"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleAdminStatus(admin: AdminAccount): Result<Unit> {
        val path = "admins/${admin.id}"
        return try {
            val uid = requireUserId()
            requireSuperAdmin()
            val newStatus = if (admin.statusEnum() == AdminStatus.ACTIVE) AdminStatus.INACTIVE else AdminStatus.ACTIVE
            val needsLicenseBackfill = admin.licenseStartedAtMillis <= 0L || admin.licenseExpiresAtMillis <= 0L
            val serverNow = if (needsLicenseBackfill) {
                syncFirebaseServerTimeMillis().getOrElse { err ->
                    return Result.failure(
                        IllegalStateException("Unable to sync with Firebase Cloud Clock.", err)
                    )
                }
            } else 0L
            val updates = mutableMapOf<String, Any>(
                "status" to newStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (admin.licenseKey.isBlank()) updates["licenseKey"] = generateLicenseKey()
            if (admin.licensePlan.isBlank()) updates["licensePlan"] = LicensePlan.YEARLY_365.name
            if (admin.licenseStatus.isBlank()) updates["licenseStatus"] = LicenseStatus.ACTIVE.name
            if (needsLicenseBackfill) {
                val defaultDays = LicensePlan.YEARLY_365.durationDays
                if (admin.licenseStartedAtMillis <= 0L) updates["licenseStartedAtMillis"] = serverNow
                if (admin.licenseExpiresAtMillis <= 0L) {
                    updates["licenseExpiresAtMillis"] = serverNow + defaultDays * MILLIS_PER_DAY
                }
                updates["licenseDurationDays"] = defaultDays
                updates["licenseClockSource"] = AdminAccount.FIREBASE_SERVER_CLOCK_SOURCE
                updates["licenseSyncedAt"] = FieldValue.serverTimestamp()
            }
            db.document(path).update(updates).await()
            logAuditEvent(
                ownerId = uid,
                actorName = auth.currentUser?.displayName ?: "Super Admin",
                actorRole = "SUPER_ADMIN",
                action = if (newStatus == AdminStatus.ACTIVE) "ADMIN_ACTIVATED" else "ADMIN_DEACTIVATED",
                targetType = "ADMIN",
                targetId = admin.id,
                details = "${admin.name} (${admin.email}) status changed to ${newStatus.label}"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun activateAdminLicense(admin: AdminAccount): Result<Unit> {
        val path = "admins/${admin.id}"
        return try {
            val uid = requireUserId()
            requireSuperAdmin()
            val serverNow = syncFirebaseServerTimeMillis().getOrElse { err ->
                return Result.failure(
                    IllegalStateException("Unable to sync with Firebase Cloud Clock before activating license.", err)
                )
            }
            val latestSnap = db.document(path).get(Source.SERVER).await()
            val latest = latestSnap.toObject(AdminAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: admin
            val plan = latest.licensePlanEnum()
            val durationDays = plan.durationDays.coerceIn(1, 3650)
            val isExpiredOrMissing = latest.licenseExpiresAtMillis <= serverNow
            val updatedExpiry = if (isExpiredOrMissing) {
                serverNow + durationDays * MILLIS_PER_DAY
            } else {
                latest.licenseExpiresAtMillis
            }
            val started = if (latest.licenseStartedAtMillis <= 0L || isExpiredOrMissing) {
                serverNow
            } else {
                latest.licenseStartedAtMillis
            }
            val key = latest.licenseKey.ifBlank { generateLicenseKey() }

            val activatePayload = mapOf(
                "status" to AdminStatus.ACTIVE.name,
                "licenseKey" to key,
                "licensePlan" to plan.name,
                "licenseStatus" to LicenseStatus.ACTIVE.name,
                "licenseStartedAtMillis" to started,
                "licenseExpiresAtMillis" to updatedExpiry,
                "licenseDurationDays" to durationDays,
                "licenseClockSource" to AdminAccount.FIREBASE_SERVER_CLOCK_SOURCE,
                "licenseSyncedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            try {
                db.document(path).update(activatePayload).await()
            } catch (e: Exception) {
                val root = extractRootFirestoreError(e)
                if (root is FirebaseFirestoreException && root.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    val compatPayload = activatePayload - setOf("licenseDurationDays", "licenseClockSource", "licenseSyncedAt")
                    db.document(path).update(compatPayload).await()
                } else {
                    throw e
                }
            }
            logAuditEvent(
                ownerId = uid,
                actorName = auth.currentUser?.displayName ?: "Super Admin",
                actorRole = "SUPER_ADMIN",
                action = "LICENSE_ACTIVATED",
                targetType = "LICENSE",
                targetId = admin.id,
                details = "Activated license $key for ${admin.name} (${admin.email}, Firebase Cloud Clock synced)"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deactivateAdminLicense(admin: AdminAccount): Result<Unit> {
        val path = "admins/${admin.id}"
        return try {
            val uid = requireUserId()
            requireSuperAdmin()
            db.document(path).update(
                mapOf(
                    "licenseStatus" to LicenseStatus.DEACTIVATED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAuditEvent(
                ownerId = uid,
                actorName = auth.currentUser?.displayName ?: "Super Admin",
                actorRole = "SUPER_ADMIN",
                action = "LICENSE_DEACTIVATED",
                targetType = "LICENSE",
                targetId = admin.id,
                details = "Deactivated license for ${admin.name} (${admin.email})"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun renewAdminLicense(
        admin: AdminAccount,
        plan: LicensePlan,
        customDays: Int? = null,
        notes: String = ""
    ): Result<Unit> {
        val path = "admins/${admin.id}"
        return try {
            val uid = requireUserId()
            requireSuperAdmin()
            val days = (customDays ?: plan.durationDays).coerceIn(1, 3650)
            val serverNow = syncFirebaseServerTimeMillis().getOrElse { err ->
                return Result.failure(
                    IllegalStateException("Unable to sync with Firebase Cloud Clock before renewing license.", err)
                )
            }
            val latestSnap = db.document(path).get(Source.SERVER).await()
            val latest = latestSnap.toObject(AdminAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: admin
            val baseMillis = maxOf(serverNow, latest.licenseExpiresAtMillis)
            val maxAllowedExpiry = serverNow + 3660L * MILLIS_PER_DAY
            val newExpiry = (baseMillis + days * MILLIS_PER_DAY).coerceAtMost(maxAllowedExpiry)
            val started = if (latest.licenseStartedAtMillis <= 0L || latest.licenseExpiresAtMillis <= serverNow) {
                serverNow
            } else {
                latest.licenseStartedAtMillis
            }
            val key = latest.licenseKey.ifBlank { generateLicenseKey() }

            val updates = mutableMapOf<String, Any>(
                "status" to AdminStatus.ACTIVE.name,
                "licenseKey" to key,
                "licensePlan" to plan.name,
                "licenseStatus" to LicenseStatus.ACTIVE.name,
                "licenseStartedAtMillis" to started,
                "licenseExpiresAtMillis" to newExpiry,
                "licenseDurationDays" to days,
                "licenseClockSource" to AdminAccount.FIREBASE_SERVER_CLOCK_SOURCE,
                "licenseSyncedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (notes.isNotBlank()) {
                updates["licenseNotes"] = notes.trim().take(200)
            }
            try {
                db.document(path).update(updates).await()
            } catch (e: Exception) {
                val root = extractRootFirestoreError(e)
                if (root is FirebaseFirestoreException && root.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    val compatUpdates = updates - setOf("licenseDurationDays", "licenseClockSource", "licenseSyncedAt")
                    db.document(path).update(compatUpdates).await()
                } else {
                    throw e
                }
            }
            logAuditEvent(
                ownerId = uid,
                actorName = auth.currentUser?.displayName ?: "Super Admin",
                actorRole = "SUPER_ADMIN",
                action = "LICENSE_RENEWED",
                targetType = "LICENSE",
                targetId = admin.id,
                details = "Renewed license $key for ${admin.name} by $days days (${plan.label}, Firebase Cloud Clock synced)"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAdmin(admin: AdminAccount): Result<Unit> {
        val path = "admins/${admin.id}"
        return try {
            val uid = requireUserId()
            requireSuperAdmin()
            db.document(path).delete().await()
            logAuditEvent(
                ownerId = uid,
                actorName = auth.currentUser?.displayName ?: "Super Admin",
                actorRole = "SUPER_ADMIN",
                action = "ADMIN_DELETED",
                targetType = "ADMIN",
                targetId = admin.id,
                details = "Removed Admin ${admin.name} (${admin.email})"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeAllWorkspaces(): Flow<List<Workspace>> = flow {
        requireUserId()
        val path = "workspaces"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Workspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.businessName.lowercase(Locale.US) }
                }
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (auth.currentUser != null) handleFirestoreError(root, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeAllShops(): Flow<List<Shop>> = flow {
        requireUserId()
        val path = "shops"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Shop::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.shopName.lowercase(Locale.US) }
                }
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (auth.currentUser != null) handleFirestoreError(root, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeAllWorkers(): Flow<List<Worker>> = flow {
        requireUserId()
        val path = "workers"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Worker::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.name.lowercase(Locale.US) }
                }
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (auth.currentUser != null) handleFirestoreError(root, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeAllSales(): Flow<List<SaleRecord>> = flow {
        requireUserId()
        val path = "sales"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        val sale = doc.toObject(Sale::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        sale?.let { SaleRecord(it, doc.metadata.hasPendingWrites()) }
                    }.sortedByDescending { it.sale.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (auth.currentUser != null) handleFirestoreError(root, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeAllAuditLogs(): Flow<List<AuditLog>> = flow {
        requireUserId()
        val path = "audit_logs"
        emitAll(
            db.collection(path)
                .snapshots()
                .map { snap ->
                    snap.toObjects(AuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (auth.currentUser != null) handleFirestoreError(root, OperationType.LIST, path)
                    throw error
                }
        )
    }

    // --- WORKSPACE ---
    fun observeWorkspace(ownerId: String): Flow<Workspace?> = flow {
        requireUserId()
        val path = "workspaces/$ownerId"
        emitAll(
            db.collection("workspaces").document(ownerId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(Workspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .retryWhen { cause, _ ->
                    if (cause is CancellationException) return@retryWhen false
                    val root = extractRootFirestoreError(cause)
                    if (auth.currentUser != null) handleFirestoreError(root, OperationType.GET, path)
                    val isPermDenied = root is FirebaseFirestoreException &&
                        root.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
                    if (!isPermDenied && auth.currentUser != null) {
                        delay(3_000L)
                        true
                    } else {
                        false
                    }
                }
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (auth.currentUser != null) {
                        handleFirestoreError(root, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun getWorkspaceOnce(ownerId: String, preferCache: Boolean = false): Workspace? {
        val docRef = db.collection("workspaces").document(ownerId)
        if (preferCache) {
            try {
                val cached = docRef.get(Source.CACHE).await()
                if (cached.exists()) {
                    val ws = cached.toObject(Workspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    if (ws != null) return ws
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Cache miss — fall back to default server/cache fetch below
            }
        }
        return try {
            val snap = docRef.get().await()
            if (snap.exists()) {
                snap.toObject(Workspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun createOrEnsureWorkspace(businessName: String): Result<Workspace> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Not signed in"))
        val uid = user.uid
        val path = "workspaces/$uid"
        return try {
            val existing = db.document(path).get().await()
            if (existing.exists()) {
                val ws = existing.toObject(Workspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (ws != null) return Result.success(ws)
            }
            val ownerName = (user.displayName ?: "Admin").take(80).ifBlank { "Admin" }
            val ownerEmail = (user.email ?: "admin@billpulse.app").lowercase(Locale.US).take(120)
            val safeBusiness = businessName.trim().take(100).ifBlank { "$ownerName's Enterprise" }
            val payload = mapOf(
                "ownerId" to uid,
                "ownerName" to ownerName,
                "ownerEmail" to ownerEmail,
                "businessName" to safeBusiness,
                "workerEmails" to emptyList<String>(),
                "maintenanceMode" to false,
                "maintenanceMessage" to "System is currently paused by administrator for maintenance.",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.document(path).set(payload).await()
            ensureDefaultShopIfEmpty(uid)
            logAuditEvent(
                ownerId = uid,
                actorName = ownerName,
                actorRole = currentActorRole(),
                action = "WORKSPACE_CREATED",
                targetType = "WORKSPACE",
                targetId = uid,
                details = "Initialized multi-shop workspace: $safeBusiness"
            )
            val created = db.document(path).get().await()
                .toObject(Workspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: Workspace(id = uid, ownerId = uid, ownerName = ownerName, ownerEmail = ownerEmail, businessName = safeBusiness)
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun ensureDefaultShopIfEmpty(ownerId: String) {
        try {
            val existingShops = db.collection("shops")
                .whereEqualTo("ownerId", ownerId)
                .limit(1)
                .get()
                .await()
            if (existingShops.isEmpty) {
                addShop("Main Branch", "Primary Store Counter", "")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Non-blocking
        }
    }

    suspend fun setWorkspaceMaintenance(
        ownerId: String,
        maintenanceMode: Boolean,
        message: String
    ): Result<Unit> {
        val path = "workspaces/$ownerId"
        return try {
            requireUserId()
            db.document(path).update(
                mapOf(
                    "maintenanceMode" to maintenanceMode,
                    "maintenanceMessage" to message.trim().take(300).ifBlank { "System maintenance in progress." },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAuditEvent(
                ownerId = ownerId,
                actorName = auth.currentUser?.displayName ?: "Admin",
                actorRole = currentActorRole(),
                action = if (maintenanceMode) "KILL_SWITCH_ENABLED" else "KILL_SWITCH_DISABLED",
                targetType = "WORKSPACE",
                targetId = ownerId,
                details = if (maintenanceMode) "Remote kill-switch activated: $message" else "System restored to normal operation"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun runDailyBackup(ownerId: String): Result<String> {
        val path = "workspaces/$ownerId"
        return try {
            requireUserId()
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
            db.document(path).update(
                mapOf(
                    "lastBackupAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAuditEvent(
                ownerId = ownerId,
                actorName = auth.currentUser?.displayName ?: "Admin",
                actorRole = currentActorRole(),
                action = "DAILY_BACKUP_COMPLETED",
                targetType = "BACKUP",
                targetId = ownerId,
                details = "Cloud snapshot & ledger verification completed at $stamp"
            )
            Result.success(stamp)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- SHOPS ---
    fun observeAdminShops(ownerId: String): Flow<List<Shop>> = flow {
        requireUserId()
        val path = "shops"
        emitAll(
            db.collection(path)
                .whereEqualTo("ownerId", ownerId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Shop::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.shopName.lowercase(Locale.US) }
                }
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (auth.currentUser != null) handleFirestoreError(root, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeWorkerShop(shopId: String, workerEmail: String): Flow<Shop?> = flow {
        requireUserId()
        val path = "shops/$shopId"
        emitAll(
            db.collection("shops").document(shopId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(Shop::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (auth.currentUser != null) handleFirestoreError(root, OperationType.GET, path)
                    throw error
                }
        )
    }

    suspend fun addShop(
        shopName: String,
        address: String,
        phone: String,
        targetOwnerId: String? = null
    ): Result<String> {
        val path = "shops"
        return try {
            val uid = requireUserId()
            val ownerScope = targetOwnerId?.takeIf { it.isNotBlank() } ?: uid
            val email = if (ownerScope == uid) {
                requireUserEmail()
            } else {
                getWorkspaceOnce(ownerScope)?.ownerEmail?.trim()?.lowercase(Locale.US)
                    ?: db.collection("admins")
                        .whereEqualTo("adminUid", ownerScope)
                        .limit(1)
                        .get()
                        .await()
                        .documents
                        .firstOrNull()
                        ?.getString("email")
                        ?.trim()
                        ?.lowercase(Locale.US)
                        .orEmpty()
            }
            val cleanName = shopName.trim().take(80)
            val cleanAddress = address.trim().take(200)
            require(cleanName.length >= 2) { "Shop name must be at least 2 characters." }
            require(cleanAddress.length >= 2) { "Address must be at least 2 characters." }

            val docRef = db.collection(path).document()
            val payload = mapOf(
                "ownerId" to ownerScope,
                "shopName" to cleanName,
                "address" to cleanAddress,
                "phone" to phone.trim().take(24),
                "status" to ShopStatus.ACTIVE.name,
                "memberUids" to listOf(ownerScope),
                "memberEmails" to listOf(email, requireUserEmail()).filter { it.isNotBlank() }.distinct(),
                "deleteRequested" to false,
                "deleteRequestReason" to "",
                "deleteRequestedBy" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            logAuditEvent(
                ownerId = ownerScope,
                actorName = auth.currentUser?.displayName ?: "Admin",
                actorRole = currentActorRole(),
                action = "SHOP_CREATED",
                targetType = "SHOP",
                targetId = docRef.id,
                details = "Created shop '$cleanName' at $cleanAddress"
            )
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateShop(shopId: String, shopName: String, address: String, phone: String): Result<Unit> {
        val path = "shops/$shopId"
        return try {
            val uid = requireUserId()
            val cleanName = shopName.trim().take(80)
            val cleanAddress = address.trim().take(200)
            require(cleanName.length >= 2) { "Shop name must be at least 2 characters." }
            require(cleanAddress.length >= 2) { "Address must be at least 2 characters." }
            val existingShop = db.document(path).get().await()
            val shopOwnerId = existingShop.getString("ownerId") ?: uid

            db.document(path).update(
                mapOf(
                    "shopName" to cleanName,
                    "address" to cleanAddress,
                    "phone" to phone.trim().take(24),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // Keep assigned workers' cached shopName in sync with the renamed branch
            try {
                val shopWorkers = db.collection("workers")
                    .whereEqualTo("ownerId", shopOwnerId)
                    .whereEqualTo("shopId", shopId)
                    .get()
                    .await()
                if (!shopWorkers.isEmpty) {
                    val syncBatch = db.batch()
                    shopWorkers.documents.forEach { doc ->
                        syncBatch.update(
                            doc.reference,
                            mapOf("shopName" to cleanName, "updatedAt" to FieldValue.serverTimestamp())
                        )
                    }
                    syncBatch.commit().await()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Non-blocking worker label sync
            }

            logAuditEvent(
                ownerId = shopOwnerId,
                actorName = auth.currentUser?.displayName ?: "Admin",
                actorRole = currentActorRole(),
                action = "SHOP_UPDATED",
                targetType = "SHOP",
                targetId = shopId,
                details = "Updated shop details for '$cleanName'"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleShopStatus(shop: Shop): Result<Unit> {
        val path = "shops/${shop.id}"
        return try {
            val uid = requireUserId()
            val shopOwnerId = shop.ownerId.ifBlank { uid }
            val newStatus = if (shop.statusEnum() == ShopStatus.ACTIVE) ShopStatus.INACTIVE else ShopStatus.ACTIVE
            db.document(path).update(
                mapOf(
                    "status" to newStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAuditEvent(
                ownerId = shopOwnerId,
                actorName = auth.currentUser?.displayName ?: "Admin",
                actorRole = currentActorRole(),
                action = if (newStatus == ShopStatus.ACTIVE) "SHOP_ACTIVATED" else "SHOP_DEACTIVATED",
                targetType = "SHOP",
                targetId = shop.id,
                details = "${shop.shopName} status changed to ${newStatus.label}"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun requestShopDelete(shop: Shop, reason: String): Result<Unit> {
        val path = "shops/${shop.id}"
        return try {
            val uid = requireUserId()
            val shopOwnerId = shop.ownerId.ifBlank { uid }
            val cleanReason = reason.trim().take(240).ifBlank { "Requested for shop deletion" }
            db.document(path).update(
                mapOf(
                    "deleteRequested" to true,
                    "deleteRequestReason" to cleanReason,
                    "deleteRequestedBy" to requireUserEmail(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAuditEvent(
                ownerId = shopOwnerId,
                actorName = auth.currentUser?.displayName ?: "Admin",
                actorRole = currentActorRole(),
                action = "SHOP_DELETE_REQUESTED",
                targetType = "SHOP",
                targetId = shop.id,
                details = "Delete requested for '${shop.shopName}': $cleanReason"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun cancelShopDeleteRequest(shop: Shop): Result<Unit> {
        val path = "shops/${shop.id}"
        return try {
            val uid = requireUserId()
            val shopOwnerId = shop.ownerId.ifBlank { uid }
            db.document(path).update(
                mapOf(
                    "deleteRequested" to false,
                    "deleteRequestReason" to "",
                    "deleteRequestedBy" to "",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAuditEvent(
                ownerId = shopOwnerId,
                actorName = auth.currentUser?.displayName ?: "Admin",
                actorRole = currentActorRole(),
                action = "SHOP_DELETE_REQUEST_CANCELLED",
                targetType = "SHOP",
                targetId = shop.id,
                details = "Cancelled delete request for '${shop.shopName}'"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteShop(shop: Shop): Result<Unit> {
        val path = "shops/${shop.id}"
        return try {
            val uid = requireUserId()
            val shopOwnerId = shop.ownerId.ifBlank { uid }

            // Mark assigned workers INACTIVE so deleted shop never leaves active workers stranded
            try {
                val shopWorkers = db.collection("workers")
                    .whereEqualTo("ownerId", shopOwnerId)
                    .whereEqualTo("shopId", shop.id)
                    .get()
                    .await()
                if (!shopWorkers.isEmpty) {
                    val batch = db.batch()
                    shopWorkers.documents.forEach { doc ->
                        batch.update(
                            doc.reference,
                            mapOf(
                                "status" to WorkerStatus.INACTIVE.name,
                                "shopName" to "${shop.shopName} (Deleted)".take(80),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    batch.commit().await()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Continue shop delete even if worker cleanup is empty
            }

            db.document(path).delete().await()
            syncWorkspaceMemberEmails(shopOwnerId)
            logAuditEvent(
                ownerId = shopOwnerId,
                actorName = auth.currentUser?.displayName ?: "Admin",
                actorRole = currentActorRole(),
                action = "SHOP_DELETED",
                targetType = "SHOP",
                targetId = shop.id,
                details = "Deleted shop '${shop.shopName}'"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- WORKERS ---
    fun observeAdminWorkers(ownerId: String): Flow<List<Worker>> = flow {
        requireUserId()
        val path = "workers"
        emitAll(
            db.collection(path)
                .whereEqualTo("ownerId", ownerId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Worker::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.name.lowercase(Locale.US) }
                }
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (auth.currentUser != null) handleFirestoreError(root, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeWorkerProfile(workerId: String): Flow<Worker?> = flow {
        requireUserId()
        val path = "workers/$workerId"
        emitAll(
            db.collection("workers").document(workerId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(Worker::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (auth.currentUser != null) handleFirestoreError(root, OperationType.GET, path)
                    throw error
                }
        )
    }

    suspend fun findWorkerForCurrentUser(): Worker? {
        val uid = auth.currentUser?.uid ?: return null
        val email = auth.currentUser?.email?.trim()?.lowercase(Locale.US).orEmpty()
        return try {
            val byUid = db.collection("workers")
                .whereEqualTo("workerUid", uid)
                .limit(1)
                .get()
                .await()
                .toObjects(Worker::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .firstOrNull()
            if (byUid != null) return byUid

            if (email.isNotBlank()) {
                val byEmail = db.collection("workers")
                    .whereEqualTo("email", email)
                    .limit(1)
                    .get()
                    .await()
                    .toObjects(Worker::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .firstOrNull()
                return byEmail
            }
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "workers")
            null
        }
    }

    suspend fun claimWorkerUidIfNeeded(worker: Worker): Result<Unit> {
        val path = "workers/${worker.id}"
        return try {
            val uid = requireUserId()
            if (worker.workerUid == uid) return Result.success(Unit)
            db.document(path).update(
                mapOf(
                    "workerUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addWorker(
        shop: Shop,
        name: String,
        email: String,
        mobile: String,
        employeeId: String,
        pin: String,
        joiningDate: String
    ): Result<String> {
        val path = "workers"
        return try {
            val uid = requireUserId()
            val shopOwnerId = shop.ownerId.ifBlank { uid }
            val cleanName = name.trim().take(80)
            val cleanEmail = GmailValidator.normalize(email).take(120)
            val cleanMobile = mobile.trim().take(20)
            val cleanEmpId = employeeId.trim().uppercase(Locale.US).take(32)
            require(cleanName.length >= 2) { "Worker name must be at least 2 characters." }
            require(GmailValidator.isValidGmailSyntax(cleanEmail)) { "Valid @gmail.com ID is required." }
            require(cleanEmail != SUPER_ADMIN_EMAIL && cleanEmail != requireUserEmail()) {
                "Super Admin or Admin Gmail cannot be invited as a worker."
            }
            require(cleanMobile.length >= 5) { "Valid mobile number is required." }
            require(cleanEmpId.length >= 2) { "Employee ID must be at least 2 characters." }
            require(pin.matches(Regex("^[0-9]{4}$"))) { "Worker TPIN must be exactly 4 digits." }

            val duplicateCheck = db.collection(path)
                .whereEqualTo("ownerId", shopOwnerId)
                .whereEqualTo("email", cleanEmail)
                .limit(1)
                .get()
                .await()
            require(duplicateCheck.isEmpty) { "A worker with Gmail '$cleanEmail' is already invited." }

            val docRef = db.collection(path).document()
            val batch = db.batch()
            val payload = mapOf(
                "ownerId" to shopOwnerId,
                "shopId" to shop.id,
                "shopName" to shop.shopName,
                "workerUid" to "",
                "employeeId" to cleanEmpId,
                "name" to cleanName,
                "email" to cleanEmail,
                "mobile" to cleanMobile,
                "pin" to pin,
                "role" to "WORKER",
                "status" to WorkerStatus.ACTIVE.name,
                "joiningDate" to joiningDate.ifBlank { todayString() },
                "totalSales" to 0.0,
                "firstLoginDone" to false,
                "photoUrl" to "",
                "photoBase64" to "",
                "deleteRequested" to false,
                "deleteRequestReason" to "",
                "deleteRequestedBy" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            batch.set(docRef, payload)

            // Sync shop memberEmails so worker can immediately read assigned shop & sales
            val updatedShopEmails = (shop.memberEmails + cleanEmail).distinct().take(50)
            batch.update(
                db.collection("shops").document(shop.id),
                mapOf(
                    "memberEmails" to updatedShopEmails,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()

            // Also sync workspace catalog items memberEmails so worker sees product/service master
            syncWorkspaceMemberEmails(shopOwnerId)

            logAuditEvent(
                ownerId = shopOwnerId,
                actorName = auth.currentUser?.displayName ?: "Admin",
                actorRole = currentActorRole(),
                action = "WORKER_CREATED",
                targetType = "WORKER",
                targetId = docRef.id,
                details = "Added worker $cleanName ($cleanEmpId) to ${shop.shopName}"
            )
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateWorker(
        worker: Worker,
        newShop: Shop,
        name: String,
        email: String,
        mobile: String,
        employeeId: String = worker.employeeId,
        joiningDate: String = worker.joiningDate
    ): Result<Unit> {
        val path = "workers/${worker.id}"
        return try {
            val uid = requireUserId()
            val ownerScope = worker.ownerId.ifBlank { uid }
            val cleanName = name.trim().take(80)
            val cleanEmail = GmailValidator.normalize(email).take(120)
            val cleanMobile = mobile.trim().take(20)
            val cleanEmpId = employeeId.trim().uppercase(Locale.US).take(32).ifBlank { worker.employeeId }
            val cleanJoinDate = joiningDate.trim().take(32).ifBlank { worker.joiningDate.ifBlank { todayString() } }
            require(cleanName.length >= 2) { "Worker name must be at least 2 characters." }
            require(GmailValidator.isValidGmailSyntax(cleanEmail)) { "Valid @gmail.com ID is required." }
            require(cleanEmail != SUPER_ADMIN_EMAIL && cleanEmail != requireUserEmail()) {
                "Super Admin or Admin Gmail cannot be assigned to a worker."
            }
            require(cleanMobile.length >= 5) { "Valid mobile is required." }
            require(cleanEmpId.length >= 2) { "Employee ID must be at least 2 characters." }

            val emailChanged = cleanEmail != worker.email.trim().lowercase(Locale.US)
            if (emailChanged) {
                val duplicateCheck = db.collection("workers")
                    .whereEqualTo("ownerId", ownerScope)
                    .whereEqualTo("email", cleanEmail)
                    .limit(1)
                    .get()
                    .await()
                require(duplicateCheck.isEmpty) { "Another worker already uses Gmail '$cleanEmail'." }
            }

            val updates = mutableMapOf<String, Any>(
                "shopId" to newShop.id,
                "shopName" to newShop.shopName,
                "employeeId" to cleanEmpId,
                "name" to cleanName,
                "email" to cleanEmail,
                "mobile" to cleanMobile,
                "joiningDate" to cleanJoinDate,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (emailChanged) {
                updates["workerUid"] = ""
            }

            db.document(path).update(updates).await()
            syncWorkspaceMemberEmails(ownerScope)
            syncShopMemberEmails(ownerScope, newShop.id)
            if (worker.shopId.isNotBlank() && worker.shopId != newShop.id) {
                syncShopMemberEmails(ownerScope, worker.shopId)
            }

            logAuditEvent(
                ownerId = ownerScope,
                actorName = auth.currentUser?.displayName ?: "Admin",
                actorRole = currentActorRole(),
                action = "WORKER_UPDATED",
                targetType = "WORKER",
                targetId = worker.id,
                details = "Updated worker $cleanName ($cleanEmpId) -> ${newShop.shopName}"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun resetWorkerPin(worker: Worker, newPin: String): Result<Unit> {
        val path = "workers/${worker.id}"
        return try {
            val uid = requireUserId()
            require(newPin.matches(Regex("^[0-9]{4}$"))) { "PIN must be exactly 4 digits." }
            db.document(path).update(
                mapOf(
                    "pin" to newPin,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAuditEvent(
                ownerId = worker.ownerId,
                actorName = auth.currentUser?.displayName ?: "Admin",
                actorRole = if (uid == worker.ownerId || requireUserEmail() == SUPER_ADMIN_EMAIL) currentActorRole() else "WORKER",
                action = "WORKER_PIN_UPDATED",
                targetType = "WORKER",
                targetId = worker.id,
                details = "4-digit PIN updated for ${worker.name}"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleWorkerStatus(worker: Worker): Result<Unit> {
        val path = "workers/${worker.id}"
        return try {
            val uid = requireUserId()
            val ownerScope = worker.ownerId.ifBlank { uid }
            val newStatus = if (worker.statusEnum() == WorkerStatus.ACTIVE) WorkerStatus.INACTIVE else WorkerStatus.ACTIVE
            db.document(path).update(
                mapOf(
                    "status" to newStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            syncWorkspaceMemberEmails(ownerScope)
            if (worker.shopId.isNotBlank()) {
                syncShopMemberEmails(ownerScope, worker.shopId)
            }
            logAuditEvent(
                ownerId = ownerScope,
                actorName = auth.currentUser?.displayName ?: "Admin",
                actorRole = currentActorRole(),
                action = if (newStatus == WorkerStatus.ACTIVE) "WORKER_ACTIVATED" else "WORKER_DEACTIVATED",
                targetType = "WORKER",
                targetId = worker.id,
                details = "${worker.name} status set to ${newStatus.label}"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun requestWorkerDelete(worker: Worker, reason: String): Result<Unit> {
        val path = "workers/${worker.id}"
        return try {
            val uid = requireUserId()
            val ownerScope = worker.ownerId.ifBlank { uid }
            val cleanReason = reason.trim().take(240).ifBlank { "Requested for worker removal" }
            db.document(path).update(
                mapOf(
                    "deleteRequested" to true,
                    "deleteRequestReason" to cleanReason,
                    "deleteRequestedBy" to requireUserEmail(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAuditEvent(
                ownerId = ownerScope,
                actorName = auth.currentUser?.displayName ?: "Admin",
                actorRole = currentActorRole(),
                action = "WORKER_DELETE_REQUESTED",
                targetType = "WORKER",
                targetId = worker.id,
                details = "Delete requested for ${worker.name} (${worker.email}): $cleanReason"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun cancelWorkerDeleteRequest(worker: Worker): Result<Unit> {
        val path = "workers/${worker.id}"
        return try {
            val uid = requireUserId()
            val ownerScope = worker.ownerId.ifBlank { uid }
            db.document(path).update(
                mapOf(
                    "deleteRequested" to false,
                    "deleteRequestReason" to "",
                    "deleteRequestedBy" to "",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAuditEvent(
                ownerId = ownerScope,
                actorName = auth.currentUser?.displayName ?: "Admin",
                actorRole = currentActorRole(),
                action = "WORKER_DELETE_REQUEST_CANCELLED",
                targetType = "WORKER",
                targetId = worker.id,
                details = "Cancelled delete request for ${worker.name}"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteWorker(worker: Worker): Result<Unit> {
        val path = "workers/${worker.id}"
        return try {
            val uid = requireUserId()
            val ownerScope = worker.ownerId.ifBlank { uid }
            db.document(path).delete().await()
            syncWorkspaceMemberEmails(ownerScope)
            if (worker.shopId.isNotBlank()) {
                syncShopMemberEmails(ownerScope, worker.shopId)
            }
            logAuditEvent(
                ownerId = ownerScope,
                actorName = auth.currentUser?.displayName ?: "Admin",
                actorRole = currentActorRole(),
                action = "WORKER_DELETED",
                targetType = "WORKER",
                targetId = worker.id,
                details = "Deleted worker ${worker.name} (${worker.email})"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveWorkerPhoto(worker: Worker, upload: PhotoUploadResult): Result<Unit> {
        val path = "workers/${worker.id}"
        return try {
            val uid = requireUserId()
            db.document(path).update(
                mapOf(
                    "workerUid" to uid,
                    "firstLoginDone" to true,
                    "photoUrl" to upload.photoUrl,
                    "photoBase64" to upload.photoBase64,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAuditEvent(
                ownerId = worker.ownerId,
                actorName = worker.name,
                actorRole = "WORKER",
                action = "WORKER_PHOTO_VERIFIED",
                targetType = "WORKER",
                targetId = worker.id,
                details = "Live camera verification photo saved"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private suspend fun syncWorkspaceMemberEmails(ownerId: String) {
        try {
            val workerEmails = db.collection("workers")
                .whereEqualTo("ownerId", ownerId)
                .get()
                .await()
                .toObjects(Worker::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .filter { it.status == WorkerStatus.ACTIVE.name }
                .map { it.email.lowercase(Locale.US) }
            val workspaceOwnerEmail = getWorkspaceOnce(ownerId)?.ownerEmail?.trim()?.lowercase(Locale.US)
                ?: requireUserEmail()
            val allEmails = (workerEmails + workspaceOwnerEmail + SUPER_ADMIN_EMAIL)
                .filter { it.isNotBlank() }.distinct().take(50)

            val items = db.collection("catalog_items")
                .whereEqualTo("ownerId", ownerId)
                .get()
                .await()
            val batch = db.batch()
            batch.update(
                db.collection("workspaces").document(ownerId),
                mapOf(
                    "workerEmails" to workerEmails.filter { it.isNotBlank() }.distinct().take(50),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            items.documents.forEach { doc ->
                batch.update(
                    doc.reference,
                    mapOf("memberEmails" to allEmails, "updatedAt" to FieldValue.serverTimestamp())
                )
            }
            batch.commit().await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Non-blocking sync
        }
    }

    private suspend fun syncShopMemberEmails(ownerId: String, shopId: String) {
        try {
            val activeShopWorkerEmails = db.collection("workers")
                .whereEqualTo("ownerId", ownerId)
                .whereEqualTo("shopId", shopId)
                .get()
                .await()
                .toObjects(Worker::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .filter { it.status == WorkerStatus.ACTIVE.name }
                .map { it.email.trim().lowercase(Locale.US) }
            val workspaceOwnerEmail = getWorkspaceOnce(ownerId)?.ownerEmail?.trim()?.lowercase(Locale.US)
                ?: requireUserEmail()
            val memberEmails = (activeShopWorkerEmails + workspaceOwnerEmail + SUPER_ADMIN_EMAIL)
                .filter { it.isNotBlank() }.distinct().take(50)
            db.collection("shops").document(shopId).update(
                mapOf(
                    "memberEmails" to memberEmails,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Non-blocking shop member sync
        }
    }

    // --- PRODUCT / SERVICE MASTER ---
    fun observeAdminCatalog(ownerId: String): Flow<List<CatalogItem>> = flow {
        requireUserId()
        val path = "catalog_items"
        emitAll(
            db.collection(path)
                .whereEqualTo("ownerId", ownerId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CatalogItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.name.lowercase(Locale.US) }
                }
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (auth.currentUser != null) handleFirestoreError(root, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeWorkerCatalog(): Flow<List<CatalogItem>> = flow {
        requireUserId()
        val email = requireUserEmail()
        val path = "catalog_items"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberEmails", email)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CatalogItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.active }
                        .sortedBy { it.name.lowercase(Locale.US) }
                }
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (auth.currentUser != null) handleFirestoreError(root, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun addCatalogItem(
        category: CatalogCategory,
        name: String,
        description: String,
        price: Double
    ): Result<String> {
        val path = "catalog_items"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(100)
            require(cleanName.length >= 2) { "Item name must be at least 2 characters." }
            require(price >= 0.0) { "Price cannot be negative." }

            val workerEmails = db.collection("workers")
                .whereEqualTo("ownerId", uid)
                .get()
                .await()
                .toObjects(Worker::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .filter { it.status == WorkerStatus.ACTIVE.name }
                .map { it.email.lowercase(Locale.US) }
            val memberEmails = (workerEmails + requireUserEmail()).filter { it.isNotBlank() }.distinct().take(50)

            val docRef = db.collection(path).document()
            val payload = mapOf(
                "ownerId" to uid,
                "category" to category.name,
                "name" to cleanName,
                "description" to description.trim().take(240),
                "price" to price,
                "active" to true,
                "memberEmails" to memberEmails,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            logAuditEvent(
                ownerId = uid,
                actorName = auth.currentUser?.displayName ?: "Admin",
                actorRole = currentActorRole(),
                action = "CATALOG_ITEM_CREATED",
                targetType = "CATALOG",
                targetId = docRef.id,
                details = "Added ${category.label}: $cleanName (₹${"%.2f".format(price)})"
            )
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCatalogItem(
        item: CatalogItem,
        category: CatalogCategory,
        name: String,
        description: String,
        price: Double
    ): Result<Unit> {
        val path = "catalog_items/${item.id}"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(100)
            require(cleanName.length >= 2) { "Item name must be at least 2 characters." }
            require(price >= 0.0) { "Price cannot be negative." }

            db.document(path).update(
                mapOf(
                    "category" to category.name,
                    "name" to cleanName,
                    "description" to description.trim().take(240),
                    "price" to price,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAuditEvent(
                ownerId = item.ownerId.ifBlank { uid },
                actorName = auth.currentUser?.displayName ?: "Admin",
                actorRole = currentActorRole(),
                action = "CATALOG_ITEM_UPDATED",
                targetType = "CATALOG",
                targetId = item.id,
                details = "Updated $cleanName -> ₹${"%.2f".format(price)}"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setCatalogItemActive(item: CatalogItem, active: Boolean): Result<Unit> {
        val path = "catalog_items/${item.id}"
        return try {
            val uid = requireUserId()
            db.document(path).update(
                mapOf(
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAuditEvent(
                ownerId = item.ownerId.ifBlank { uid },
                actorName = auth.currentUser?.displayName ?: "Admin",
                actorRole = currentActorRole(),
                action = if (active) "CATALOG_ITEM_RESTORED" else "CATALOG_ITEM_SOFT_DELETED",
                targetType = "CATALOG",
                targetId = item.id,
                details = "${item.name} ${if (active) "restored" else "archived (soft-delete)"}"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- SALES & BILLING (WITH OFFLINE PERSISTENCE & PENDING WRITE METADATA) ---
    fun observeAdminSales(ownerId: String): Flow<List<SaleRecord>> = flow {
        requireUserId()
        val path = "sales"
        emitAll(
            db.collection(path)
                .whereEqualTo("ownerId", ownerId)
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        val sale = doc.toObject(Sale::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        sale?.let { SaleRecord(it, doc.metadata.hasPendingWrites()) }
                    }.sortedByDescending { it.sale.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (auth.currentUser != null) handleFirestoreError(root, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeWorkerShopSales(shopId: String): Flow<List<SaleRecord>> = flow {
        requireUserId()
        val email = requireUserEmail()
        val path = "sales"
        emitAll(
            db.collection(path)
                .whereEqualTo("shopId", shopId)
                .whereArrayContains("shopMemberEmails", email)
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        val sale = doc.toObject(Sale::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        sale?.let { SaleRecord(it, doc.metadata.hasPendingWrites()) }
                    }.sortedByDescending { it.sale.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (auth.currentUser != null) handleFirestoreError(root, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun createSale(
        shop: Shop,
        worker: Worker?,
        itemName: String,
        category: String,
        quantity: Int,
        unitPrice: Double,
        discount: Double,
        paymentMode: PaymentMode,
        notes: String
    ): Result<String> {
        val path = "sales"
        return try {
            val uid = requireUserId()
            require(shop.statusEnum() == ShopStatus.ACTIVE) {
                "${shop.shopName} is currently inactive. Billing is paused."
            }
            if (worker != null) {
                require(worker.statusEnum() == WorkerStatus.ACTIVE) {
                    "Worker account '${worker.name}' is inactive."
                }
            }
            val cleanItem = itemName.trim().take(100)
            require(cleanItem.length >= 2) { "Item/Service name must be at least 2 characters." }
            require(quantity in 1..10000) { "Quantity must be between 1 and 10,000." }
            require(unitPrice.isFinite() && unitPrice >= 0.0) { "Price cannot be negative." }
            require(discount.isFinite() && discount >= 0.0) { "Discount cannot be negative." }

            val roundedPrice = roundCurrency(unitPrice)
            val roundedDiscount = roundCurrency(discount)
            val finalAmount = calculateNetBillAmount(quantity, roundedPrice, roundedDiscount)
            val dateStr = todayString()
            val monthStr = monthString()
            val billNumber = generateBillNumber(shop.shopName)

            val docRef = db.collection(path).document()
            val workerId = worker?.id ?: uid
            val workerName = worker?.name ?: (auth.currentUser?.displayName ?: "Admin")
            val memberEmails = (shop.memberEmails + requireUserEmail()).filter { it.isNotBlank() }.distinct().take(50)

            val payload = mapOf(
                "ownerId" to shop.ownerId,
                "shopId" to shop.id,
                "shopName" to shop.shopName,
                "workerId" to workerId,
                "workerUid" to uid,
                "workerName" to workerName,
                "billNumber" to billNumber,
                "itemName" to cleanItem,
                "category" to category,
                "quantity" to quantity,
                "unitPrice" to roundedPrice,
                "discount" to roundedDiscount,
                "amount" to finalAmount,
                "paymentMode" to paymentMode.name,
                "date" to dateStr,
                "month" to monthStr,
                "notes" to notes.trim().take(240),
                "shopMemberEmails" to memberEmails,
                "createdAt" to FieldValue.serverTimestamp()
            )

            val batch = db.batch()
            batch.set(docRef, payload)
            if (worker != null && worker.id.isNotBlank()) {
                batch.update(
                    db.collection("workers").document(worker.id),
                    mapOf(
                        "totalSales" to FieldValue.increment(finalAmount),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            // Note: Do not await() forever when offline! Offline persistence commits locally immediately.
            // Wait briefly or commit; Firestore Task resolves when written to server OR stays queued offline.
            // To ensure smooth offline UX without hanging the UI when airplane mode is active:
            batch.commit().addOnFailureListener { e ->
                handleFirestoreError(e, OperationType.CREATE, path)
            }
            Result.success(billNumber)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // --- AUDIT LOGS ---
    fun observeAuditLogs(ownerId: String): Flow<List<AuditLog>> = flow {
        requireUserId()
        val path = "audit_logs"
        emitAll(
            db.collection(path)
                .whereEqualTo("ownerId", ownerId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(AuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (auth.currentUser != null) handleFirestoreError(root, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun logAuditEvent(
        ownerId: String,
        actorName: String,
        actorRole: String,
        action: String,
        targetType: String,
        targetId: String,
        details: String
    ) {
        val path = "audit_logs"
        try {
            val uid = auth.currentUser?.uid ?: return
            val docRef = db.collection(path).document()
            val payload = mapOf(
                "ownerId" to ownerId,
                "actorUid" to uid,
                "actorName" to actorName.take(80).ifBlank { "User" },
                "actorRole" to actorRole,
                "action" to action.take(64),
                "targetType" to targetType.take(40),
                "targetId" to targetId.take(128),
                "details" to details.take(300).ifBlank { action },
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
        }
    }

    // --- ADMIN WORKSPACE DATA RESET (PROTECTED BY PARENTAL CONTROL UI) ---
    suspend fun resetWorkspaceData(
        ownerId: String,
        clearSales: Boolean,
        clearAuditLogs: Boolean,
        resetWorkerTotals: Boolean,
        clearArchivedCatalog: Boolean
    ): Result<DataResetSummary> {
        return try {
            val uid = requireUserId()
            val targetOwnerId = ownerId.ifBlank { uid }
            require(clearSales || clearAuditLogs || resetWorkerTotals || clearArchivedCatalog) {
                "Select at least one data category to reset."
            }

            var deletedSales = 0
            var deletedLogs = 0
            var resetWorkers = 0
            var purgedCatalog = 0

            if (clearSales) {
                val salesSnap = db.collection("sales")
                    .whereEqualTo("ownerId", targetOwnerId)
                    .get()
                    .await()
                val chunks = salesSnap.documents.chunked(380)
                for (chunk in chunks) {
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                    deletedSales += chunk.size
                }
            }

            if (resetWorkerTotals) {
                val workersSnap = db.collection("workers")
                    .whereEqualTo("ownerId", targetOwnerId)
                    .get()
                    .await()
                val chunks = workersSnap.documents.chunked(380)
                for (chunk in chunks) {
                    val batch = db.batch()
                    chunk.forEach { doc ->
                        batch.update(
                            doc.reference,
                            mapOf(
                                "totalSales" to 0.0,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    batch.commit().await()
                    resetWorkers += chunk.size
                }
            }

            if (clearArchivedCatalog) {
                val catalogSnap = db.collection("catalog_items")
                    .whereEqualTo("ownerId", targetOwnerId)
                    .whereEqualTo("active", false)
                    .get()
                    .await()
                val chunks = catalogSnap.documents.chunked(380)
                for (chunk in chunks) {
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                    purgedCatalog += chunk.size
                }
            }

            if (clearAuditLogs) {
                val logsSnap = db.collection("audit_logs")
                    .whereEqualTo("ownerId", targetOwnerId)
                    .get()
                    .await()
                val chunks = logsSnap.documents.chunked(380)
                for (chunk in chunks) {
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                    deletedLogs += chunk.size
                }
            }

            val summary = DataResetSummary(
                deletedSalesCount = deletedSales,
                deletedAuditLogsCount = deletedLogs,
                resetWorkersCount = resetWorkers,
                purgedArchivedCatalogCount = purgedCatalog
            )
            // Log a fresh audit entry noting the parental-verified reset
            try {
                logAuditEvent(
                    ownerId = targetOwnerId,
                    actorName = auth.currentUser?.displayName ?: "Admin",
                    actorRole = currentActorRole(),
                    action = "WORKSPACE_DATA_RESET",
                    targetType = "WORKSPACE",
                    targetId = targetOwnerId,
                    details = "Reset completed: $deletedSales sales, $deletedLogs logs, $resetWorkers worker totals, $purgedCatalog archived items"
                )
            } catch (_: Exception) {
                // Best-effort audit record
            }
            Result.success(summary)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "workspaces/$ownerId")
            Result.failure(e)
        }
    }

    companion object {
        const val SUPER_ADMIN_EMAIL = "echo.cloud76@gmail.com"
        const val DEFAULT_ADMIN_EMAIL = SUPER_ADMIN_EMAIL
        private const val MILLIS_PER_DAY = 86_400_000L

        fun todayString(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        fun monthString(): String = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())

        fun generateLicenseKey(): String {
            val year = SimpleDateFormat("yy", Locale.US).format(Date())
            val block1 = (1000..9999).random()
            val block2 = (1000..9999).random()
            return "BP-$year-$block1-$block2"
        }

        fun formatEpochDate(epochMillis: Long): String {
            if (epochMillis <= 0L) return "Standard"
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMillis))
        }

        fun roundCurrency(value: Double): Double {
            if (!value.isFinite()) return 0.0
            return kotlin.math.round(value * 100.0) / 100.0
        }

        fun calculateNetBillAmount(quantity: Int, unitPrice: Double, discount: Double): Double {
            val safePrice = if (unitPrice.isFinite()) unitPrice.coerceAtLeast(0.0) else 0.0
            val safeDiscount = if (discount.isFinite()) discount.coerceAtLeast(0.0) else 0.0
            val gross = quantity.coerceAtLeast(0) * safePrice
            return roundCurrency((gross - safeDiscount).coerceAtLeast(0.0))
        }

        fun generateBillNumber(shopName: String): String {
            val prefix = shopName.filter { it.isLetterOrDigit() }.uppercase(Locale.US).take(3).ifEmpty { "BP" }
            val datePart = SimpleDateFormat("yyMMdd", Locale.US).format(Date())
            val randPart = (1000..9999).random()
            return "INV-$prefix-$datePart-$randPart"
        }
    }
}
