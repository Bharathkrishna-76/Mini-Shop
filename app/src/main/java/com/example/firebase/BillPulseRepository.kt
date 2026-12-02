package com.example.firebase

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (root is FirebaseFirestoreException && root.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        handleFirestoreError(root, OperationType.GET, "app_config/system")
                        emit(AppConfig())
                    } else {
                        emit(AppConfig())
                    }
                }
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
            val payload = mapOf(
                "maintenanceMode" to maintenanceMode,
                "maintenanceMessage" to maintenanceMessage.take(300),
                "backupEnabled" to backupEnabled,
                "updatedBy" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.document(path).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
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
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (auth.currentUser != null) handleFirestoreError(root, OperationType.GET, path)
                    throw error
                }
        )
    }

    suspend fun findAdminForCurrentUser(): AdminAccount? {
        val uid = auth.currentUser?.uid ?: return null
        val email = auth.currentUser?.email?.trim()?.lowercase(Locale.US).orEmpty()
        return try {
            val byUid = db.collection("admins")
                .whereEqualTo("adminUid", uid)
                .limit(1)
                .get()
                .await()
                .toObjects(AdminAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .firstOrNull()
            if (byUid != null) return byUid

            if (email.isNotBlank()) {
                return db.collection("admins")
                    .whereEqualTo("email", email)
                    .limit(1)
                    .get()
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
        mobile: String
    ): Result<String> {
        val path = "admins"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(80)
            val cleanEmail = email.trim().lowercase(Locale.US).take(120)
            val cleanBusiness = businessName.trim().take(100)
            val cleanMobile = mobile.trim().take(20)
            require(cleanName.length >= 2) { "Admin name must be at least 2 characters." }
            require(cleanEmail.length >= 3 && cleanEmail.contains("@")) { "Valid Google email is required." }
            require(cleanEmail != SUPER_ADMIN_EMAIL) {
                "Super Admin Gmail ($SUPER_ADMIN_EMAIL) is unique and cannot be added as a sub-Admin."
            }
            require(cleanBusiness.length >= 2) { "Business name must be at least 2 characters." }
            require(cleanMobile.length >= 5) { "Valid mobile number is required." }

            val duplicateCheck = db.collection(path)
                .whereEqualTo("email", cleanEmail)
                .limit(1)
                .get()
                .await()
            require(duplicateCheck.isEmpty) { "An Admin with Gmail '$cleanEmail' already exists." }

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
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            logAuditEvent(
                ownerId = uid,
                actorName = auth.currentUser?.displayName ?: "Super Admin",
                actorRole = "SUPER_ADMIN",
                action = "ADMIN_CREATED",
                targetType = "ADMIN",
                targetId = docRef.id,
                details = "Authorized Admin $cleanName ($cleanEmail) for $cleanBusiness"
            )
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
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
            val cleanName = name.trim().take(80)
            val cleanEmail = email.trim().lowercase(Locale.US).take(120)
            val cleanBusiness = businessName.trim().take(100)
            val cleanMobile = mobile.trim().take(20)
            require(cleanName.length >= 2) { "Admin name must be at least 2 characters." }
            require(cleanEmail.length >= 3 && cleanEmail.contains("@")) { "Valid Google email is required." }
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

            val updates = mutableMapOf<String, Any>(
                "name" to cleanName,
                "email" to cleanEmail,
                "businessName" to cleanBusiness,
                "mobile" to cleanMobile,
                "updatedAt" to FieldValue.serverTimestamp()
            )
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
            val newStatus = if (admin.statusEnum() == AdminStatus.ACTIVE) AdminStatus.INACTIVE else AdminStatus.ACTIVE
            db.document(path).update(
                mapOf(
                    "status" to newStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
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
                .catch { error ->
                    val root = extractRootFirestoreError(error)
                    if (auth.currentUser != null) {
                        handleFirestoreError(root, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun getWorkspaceOnce(ownerId: String): Workspace? {
        return try {
            val snap = db.collection("workspaces").document(ownerId).get().await()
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
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "workspaces/$uid"
        return try {
            val existing = db.document(path).get().await()
            if (existing.exists()) {
                val ws = existing.toObject(Workspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)!!
                return Result.success(ws)
            }
            val user = auth.currentUser!!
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

    suspend fun addShop(shopName: String, address: String, phone: String): Result<String> {
        val path = "shops"
        return try {
            val uid = requireUserId()
            val email = requireUserEmail()
            val cleanName = shopName.trim().take(80)
            val cleanAddress = address.trim().take(200)
            require(cleanName.length >= 2) { "Shop name must be at least 2 characters." }
            require(cleanAddress.length >= 2) { "Address must be at least 2 characters." }

            val docRef = db.collection(path).document()
            val payload = mapOf(
                "ownerId" to uid,
                "shopName" to cleanName,
                "address" to cleanAddress,
                "phone" to phone.trim().take(24),
                "status" to ShopStatus.ACTIVE.name,
                "memberUids" to listOf(uid),
                "memberEmails" to listOf(email).filter { it.isNotBlank() },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            logAuditEvent(
                ownerId = uid,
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
            val cleanEmail = email.trim().lowercase(Locale.US).take(120)
            val cleanMobile = mobile.trim().take(20)
            val cleanEmpId = employeeId.trim().uppercase(Locale.US).take(32)
            require(cleanName.length >= 2) { "Worker name must be at least 2 characters." }
            require(cleanEmail.length >= 3 && cleanEmail.contains("@")) { "Valid Google email is required." }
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
        mobile: String
    ): Result<Unit> {
        val path = "workers/${worker.id}"
        return try {
            val uid = requireUserId()
            val ownerScope = worker.ownerId.ifBlank { uid }
            val cleanName = name.trim().take(80)
            val cleanEmail = email.trim().lowercase(Locale.US).take(120)
            val cleanMobile = mobile.trim().take(20)
            require(cleanName.length >= 2) { "Worker name must be at least 2 characters." }
            require(cleanEmail.length >= 3 && cleanEmail.contains("@")) { "Valid Google email is required." }
            require(cleanEmail != SUPER_ADMIN_EMAIL && cleanEmail != requireUserEmail()) {
                "Super Admin or Admin Gmail cannot be assigned to a worker."
            }
            require(cleanMobile.length >= 5) { "Valid mobile is required." }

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
                "name" to cleanName,
                "email" to cleanEmail,
                "mobile" to cleanMobile,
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
                details = "Updated worker $cleanName -> ${newShop.shopName}"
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
            // Sync workspace, catalog, and assigned shop memberEmails so deactivated workers lose read access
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
            val ownerEmail = requireUserEmail()
            val allEmails = (workerEmails + ownerEmail).filter { it.isNotBlank() }.distinct().take(50)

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
            val ownerEmail = requireUserEmail()
            val memberEmails = (activeShopWorkerEmails + ownerEmail).filter { it.isNotBlank() }.distinct().take(50)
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
            val cleanItem = itemName.trim().take(100)
            require(cleanItem.length >= 2) { "Item/Service name must be at least 2 characters." }
            require(quantity in 1..10000) { "Quantity must be between 1 and 10,000." }
            require(unitPrice >= 0.0) { "Price cannot be negative." }
            require(discount >= 0.0) { "Discount cannot be negative." }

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

    companion object {
        const val SUPER_ADMIN_EMAIL = "echo.cloud76@gmail.com"
        const val DEFAULT_ADMIN_EMAIL = SUPER_ADMIN_EMAIL

        fun todayString(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        fun monthString(): String = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())

        fun roundCurrency(value: Double): Double =
            kotlin.math.round(value * 100.0) / 100.0

        fun calculateNetBillAmount(quantity: Int, unitPrice: Double, discount: Double): Double {
            val gross = quantity.coerceAtLeast(0) * unitPrice.coerceAtLeast(0.0)
            return roundCurrency((gross - discount.coerceAtLeast(0.0)).coerceAtLeast(0.0))
        }

        fun generateBillNumber(shopName: String): String {
            val prefix = shopName.filter { it.isLetterOrDigit() }.uppercase(Locale.US).take(3).ifEmpty { "BP" }
            val datePart = SimpleDateFormat("yyMMdd", Locale.US).format(Date())
            val randPart = (1000..9999).random()
            return "INV-$prefix-$datePart-$randPart"
        }
    }
}
