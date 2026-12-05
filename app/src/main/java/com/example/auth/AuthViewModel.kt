package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.firebase.AdminAccount
import com.example.firebase.AdminStatus
import com.example.firebase.AppConfig
import com.example.firebase.BillPulseRepository
import com.example.firebase.FirebaseClient
import com.example.firebase.LicenseStatus
import com.example.firebase.Worker
import com.example.firebase.WorkerStatus
import com.example.firebase.Workspace
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

sealed interface AuthRouteState {
    data object Splash : AuthRouteState
    data object Unauthenticated : AuthRouteState
    data class BiometricGate(val user: FirebaseUser) : AuthRouteState
    data class ResolvingRole(val user: FirebaseUser) : AuthRouteState
    data class MaintenanceBlocked(
        val message: String,
        val isGlobal: Boolean,
        val workspaceOwnerId: String? = null
    ) : AuthRouteState
    data class SuperAdminReady(val user: FirebaseUser, val workspace: Workspace) : AuthRouteState
    data class AdminReady(val user: FirebaseUser, val workspace: Workspace, val adminAccount: AdminAccount? = null) : AuthRouteState
    data class WorkerFirstLoginPhoto(val user: FirebaseUser, val worker: Worker) : AuthRouteState
    data class WorkerReady(val user: FirebaseUser, val worker: Worker) : AuthRouteState
}

internal sealed interface RoleAccessDecision {
    data object SuperAdminAccess : RoleAccessDecision
    data class AdminAccess(val adminAccount: AdminAccount) : RoleAccessDecision
    data class WorkerAccess(
        val worker: Worker,
        val requiresFirstLoginPhoto: Boolean,
        val blockedByWorkspaceMaintenance: Boolean,
        val maintenanceMessage: String
    ) : RoleAccessDecision
    data class Denied(val reason: String) : RoleAccessDecision
}

internal fun evaluateRoleAccessDecision(
    userEmail: String,
    adminAccount: AdminAccount?,
    worker: Worker?,
    workerWorkspace: Workspace?,
    nowMillis: Long = com.example.firebase.FirebaseServerClock.nowMillis()
): RoleAccessDecision {
    val cleanEmail = userEmail.trim().lowercase(java.util.Locale.US)
    if (cleanEmail == BillPulseRepository.SUPER_ADMIN_EMAIL) {
        return RoleAccessDecision.SuperAdminAccess
    }
    if (adminAccount != null) {
        if (adminAccount.statusEnum() == AdminStatus.INACTIVE) {
            return RoleAccessDecision.Denied(
                "Login Denied: Admin account '${adminAccount.email}' is inactive. Contact Super Admin (${BillPulseRepository.SUPER_ADMIN_EMAIL})."
            )
        }
        if (adminAccount.licenseExpiresAtMillis <= 0L) {
            return RoleAccessDecision.Denied(
                "Login Denied: License validity period for '${adminAccount.email}' is missing or expired. Contact Super Admin (${BillPulseRepository.SUPER_ADMIN_EMAIL})."
            )
        }
        return when (adminAccount.effectiveLicenseStatus(nowMillis)) {
            LicenseStatus.DEACTIVATED -> RoleAccessDecision.Denied(
                "Login Denied: License for '${adminAccount.email}' is deactivated. Contact Super Admin (${BillPulseRepository.SUPER_ADMIN_EMAIL})."
            )
            LicenseStatus.EXPIRED -> RoleAccessDecision.Denied(
                "Login Denied: License for '${adminAccount.email}' expired on ${BillPulseRepository.formatEpochDate(adminAccount.licenseExpiresAtMillis)}. Contact Super Admin (${BillPulseRepository.SUPER_ADMIN_EMAIL}) to renew."
            )
            LicenseStatus.ACTIVE -> RoleAccessDecision.AdminAccess(adminAccount)
        }
    }
    if (worker != null) {
        if (worker.statusEnum() == WorkerStatus.INACTIVE) {
            return RoleAccessDecision.Denied(
                "Login Denied: Worker account '${worker.email}' is inactive. Contact your Admin."
            )
        }
        val blocked = workerWorkspace?.maintenanceMode == true
        return RoleAccessDecision.WorkerAccess(
            worker = worker,
            requiresFirstLoginPhoto = !worker.firstLoginDone,
            blockedByWorkspaceMaintenance = blocked,
            maintenanceMessage = workerWorkspace?.maintenanceMessage ?: "Workspace maintenance is currently active."
        )
    }
    val displayEmail = cleanEmail.ifBlank { "This account" }
    return RoleAccessDecision.Denied(
        "Login Denied: '$displayEmail' is not authorized. Ask the Super Admin (${BillPulseRepository.SUPER_ADMIN_EMAIL}) to add you as an Admin, or ask your Admin to invite you as a Worker."
    )
}

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

class AuthViewModel(
    private val repository: BillPulseRepository,
    private val auth: FirebaseAuth = FirebaseClient.getAuth(),
    private val appContext: Context
) : ViewModel() {

    private val _routeState = MutableStateFlow<AuthRouteState>(AuthRouteState.Splash)
    val routeState: StateFlow<AuthRouteState> = _routeState.asStateFlow()

    private val _authLoading = MutableStateFlow(false)
    val authLoading: StateFlow<Boolean> = _authLoading.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private sealed interface RoleResolutionOutcome {
        data class Route(
            val state: AuthRouteState,
            val postReadyTask: (suspend () -> Unit)? = null
        ) : RoleResolutionOutcome

        data class Denied(val reason: String) : RoleResolutionOutcome
    }

    private val _biometricPassed = MutableStateFlow(false)
    private var splashFinished = false
    private var requireBiometric = false
    private var suppressAutoSignIn = false
    private var activeResolvedUid: String? = null
    private var resolveJob: Job? = null
    private var autoSignInJob: Job? = null
    private var prefetchedUid: String? = null
    private var prefetchedDeferred: Deferred<RoleResolutionOutcome>? = null

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    private fun clearPrefetch() {
        prefetchedDeferred?.cancel()
        prefetchedDeferred = null
        prefetchedUid = null
    }

    /**
     * Silently warms up role verification, Cloud Clock sync, and workspace lookup while the user
     * is still on Splash or scanning their fingerprint on [AuthRouteState.BiometricGate].
     * Never changes [_routeState] or signs out until biometric verification completes.
     */
    private fun startPrefetchIfNeeded(user: FirebaseUser) {
        val existing = prefetchedDeferred
        if (prefetchedUid == user.uid && existing != null && !existing.isCancelled) {
            return
        }
        clearPrefetch()
        prefetchedUid = user.uid
        prefetchedDeferred = viewModelScope.async {
            computeRoleResolution(user)
        }
    }

    fun onSplashComplete(biometricEnabled: Boolean) {
        splashFinished = true
        requireBiometric = biometricEnabled
        evaluateCurrentUser(auth.currentUser, forceResolve = true)
    }

    fun onBiometricVerified() {
        _biometricPassed.value = true
        evaluateCurrentUser(auth.currentUser, forceResolve = true)
    }

    fun onBiometricSettingChanged(biometricEnabled: Boolean) {
        requireBiometric = biometricEnabled
    }

    fun onAuthStateUpdated(user: FirebaseUser?, biometricEnabled: Boolean) {
        requireBiometric = biometricEnabled
        if (!splashFinished) {
            if (user != null) {
                startPrefetchIfNeeded(user)
            } else {
                clearPrefetch()
            }
            return
        }
        evaluateCurrentUser(user, forceResolve = false)
    }

    private fun evaluateCurrentUser(user: FirebaseUser?, forceResolve: Boolean) {
        if (user == null) {
            resolveJob?.cancel()
            clearPrefetch()
            activeResolvedUid = null
            _biometricPassed.value = false
            _routeState.value = AuthRouteState.Unauthenticated
            return
        }
        val current = _routeState.value
        val alreadyInActiveSession = activeResolvedUid == user.uid &&
            (current is AuthRouteState.SuperAdminReady ||
                current is AuthRouteState.AdminReady ||
                current is AuthRouteState.WorkerReady ||
                current is AuthRouteState.WorkerFirstLoginPhoto)
        if (!alreadyInActiveSession && requireBiometric && !_biometricPassed.value) {
            resolveJob?.cancel()
            activeResolvedUid = null
            _routeState.value = AuthRouteState.BiometricGate(user)
            startPrefetchIfNeeded(user)
            return
        }
        val alreadyResolvedForUser = alreadyInActiveSession ||
            (activeResolvedUid == user.uid && current is AuthRouteState.ResolvingRole)
        if (forceResolve || !alreadyResolvedForUser) {
            resolveUserRole(user, allowPrefetch = true)
        }
    }

    fun refreshSession() {
        val current = auth.currentUser
        if (current != null) {
            clearPrefetch()
            resolveUserRole(current, allowPrefetch = false)
        } else {
            _routeState.value = AuthRouteState.Unauthenticated
        }
    }

    private fun resolveUserRole(user: FirebaseUser, allowPrefetch: Boolean) {
        resolveJob?.cancel()
        activeResolvedUid = user.uid

        val reusablePrefetch = if (allowPrefetch &&
            prefetchedUid == user.uid &&
            prefetchedDeferred != null &&
            prefetchedDeferred?.isCancelled == false
        ) {
            prefetchedDeferred.also {
                prefetchedDeferred = null
                prefetchedUid = null
            }
        } else {
            clearPrefetch()
            null
        }

        resolveJob = viewModelScope.launch {
            // Skip flashing the full-screen loading spinner if background prefetch already completed
            if (reusablePrefetch == null || !reusablePrefetch.isCompleted) {
                _routeState.value = AuthRouteState.ResolvingRole(user)
            }
            try {
                val outcome = reusablePrefetch?.await() ?: computeRoleResolution(user)
                when (outcome) {
                    is RoleResolutionOutcome.Route -> {
                        if (outcome.state is AuthRouteState.SuperAdminReady ||
                            outcome.state is AuthRouteState.AdminReady ||
                            outcome.state is AuthRouteState.WorkerReady ||
                            outcome.state is AuthRouteState.WorkerFirstLoginPhoto
                        ) {
                            _biometricPassed.value = true
                        }
                        _routeState.value = outcome.state
                        outcome.postReadyTask?.let { backgroundTask ->
                            viewModelScope.launch {
                                runCatching { backgroundTask() }
                            }
                        }
                    }
                    is RoleResolutionOutcome.Denied -> {
                        denyUnauthorizedLogin(outcome.reason)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error resolving role", e)
                denyUnauthorizedLogin(
                    "Login Denied: ${e.localizedMessage ?: "Unable to verify authorized role."}"
                )
            }
        }
    }

    private suspend fun computeRoleResolution(user: FirebaseUser): RoleResolutionOutcome = coroutineScope {
        val userEmail = user.email?.trim()?.lowercase(java.util.Locale.US).orEmpty()

        if (userEmail == BillPulseRepository.SUPER_ADMIN_EMAIL) {
            val existingWs = repository.getWorkspaceOnce(user.uid, preferCache = true)
            if (existingWs != null) {
                return@coroutineScope RoleResolutionOutcome.Route(
                    state = AuthRouteState.SuperAdminReady(user, existingWs),
                    postReadyTask = {
                        repository.syncFirebaseServerTimeMillis()
                        repository.ensureDefaultShopIfEmpty(user.uid)
                    }
                )
            }
            val defaultName = user.displayName?.takeIf { it.isNotBlank() }
                ?.let { "$it Enterprise" } ?: "BillPulse HQ"
            val created = repository.createOrEnsureWorkspace(defaultName)
            return@coroutineScope created.fold(
                onSuccess = { ws ->
                    RoleResolutionOutcome.Route(
                        state = AuthRouteState.SuperAdminReady(user, ws),
                        postReadyTask = { repository.syncFirebaseServerTimeMillis() }
                    )
                },
                onFailure = { err ->
                    RoleResolutionOutcome.Denied(
                        "Login Denied: Failed to initialize Super Admin hub (${err.localizedMessage ?: "error"})."
                    )
                }
            )
        }

        // Parallelize independent server checks to cut startup latency drastically
        val globalConfigDeferred = async { repository.fetchAppConfigFromServer().getOrNull() }
        val adminDeferred = async { repository.findAdminForCurrentUser(fromServerOnly = true) }
        val workerDeferred = async { repository.findWorkerForCurrentUser() }
        val clockDeferred = async { repository.syncFirebaseServerTimeMillis() }

        val globalConfig = globalConfigDeferred.await()
        if (globalConfig?.maintenanceMode == true) {
            adminDeferred.cancel()
            workerDeferred.cancel()
            clockDeferred.cancel()
            return@coroutineScope RoleResolutionOutcome.Route(
                state = AuthRouteState.MaintenanceBlocked(
                    message = globalConfig.maintenanceMessage.ifBlank {
                        "Platform maintenance is currently active by Super Admin."
                    },
                    isGlobal = true
                )
            )
        }

        val adminAccount = adminDeferred.await()
        val worker: Worker?
        val workerWs: Workspace?
        val verifiedNowMillis: Long

        if (adminAccount != null) {
            workerDeferred.cancel()
            worker = null
            workerWs = null
            // Fail-closed Firebase Cloud Clock verification for Admin accounts
            val clockResult = clockDeferred.await()
            if (clockResult.isFailure) {
                return@coroutineScope RoleResolutionOutcome.Denied(
                    "Login Denied: Unable to verify license with Firebase Cloud Clock. Check your internet connection and try again."
                )
            }
            verifiedNowMillis = clockResult.getOrThrow()
        } else {
            clockDeferred.cancel()
            worker = workerDeferred.await()
            workerWs = if (worker != null && worker.statusEnum() == WorkerStatus.ACTIVE) {
                repository.getWorkspaceOnce(worker.ownerId)
            } else {
                null
            }
            verifiedNowMillis = com.example.firebase.FirebaseServerClock.nowMillis()
        }

        when (val decision = evaluateRoleAccessDecision(userEmail, adminAccount, worker, workerWs, nowMillis = verifiedNowMillis)) {
            RoleAccessDecision.SuperAdminAccess -> RoleResolutionOutcome.Denied("Unexpected role resolution state.")
            is RoleAccessDecision.Denied -> {
                val clockNote = if (adminAccount != null && com.example.firebase.FirebaseServerClock.isDeviceClockTampered) {
                    " (Device clock mismatch detected; verified via Firebase Cloud Clock.)"
                } else ""
                RoleResolutionOutcome.Denied(decision.reason + clockNote)
            }
            is RoleAccessDecision.AdminAccess -> {
                val acct = decision.adminAccount
                val isFirstBind = acct.adminUid != user.uid
                if (isFirstBind) {
                    val claimResult = repository.claimAdminSessionIfNeeded(acct)
                    if (claimResult.isFailure) {
                        return@coroutineScope RoleResolutionOutcome.Denied(
                            "Login Denied: Unable to verify Admin session (${claimResult.exceptionOrNull()?.localizedMessage ?: "error"})."
                        )
                    }
                }
                val existingWs = repository.getWorkspaceOnce(user.uid, preferCache = !isFirstBind)
                if (existingWs != null) {
                    RoleResolutionOutcome.Route(
                        state = AuthRouteState.AdminReady(user, existingWs, acct),
                        postReadyTask = {
                            if (!isFirstBind) {
                                repository.claimAdminSessionIfNeeded(acct)
                            }
                            repository.ensureDefaultShopIfEmpty(user.uid)
                        }
                    )
                } else {
                    val bizName = acct.businessName.ifBlank {
                        user.displayName?.takeIf { it.isNotBlank() }?.let { "$it Enterprise" } ?: "Retail Workspace"
                    }
                    val created = repository.createOrEnsureWorkspace(bizName)
                    created.fold(
                        onSuccess = { ws ->
                            RoleResolutionOutcome.Route(
                                state = AuthRouteState.AdminReady(user, ws, acct),
                                postReadyTask = if (!isFirstBind) {
                                    { repository.claimAdminSessionIfNeeded(acct) }
                                } else null
                            )
                        },
                        onFailure = { err ->
                            RoleResolutionOutcome.Denied(
                                "Login Denied: Failed to initialize Admin workspace (${err.localizedMessage ?: "error"})."
                            )
                        }
                    )
                }
            }
            is RoleAccessDecision.WorkerAccess -> {
                val activeWorker = decision.worker
                val needsUidClaim = activeWorker.workerUid != user.uid
                if (needsUidClaim) {
                    repository.claimWorkerUidIfNeeded(activeWorker)
                }
                val nextRoute = when {
                    decision.blockedByWorkspaceMaintenance -> AuthRouteState.MaintenanceBlocked(
                        message = decision.maintenanceMessage,
                        isGlobal = false,
                        workspaceOwnerId = activeWorker.ownerId
                    )
                    decision.requiresFirstLoginPhoto -> AuthRouteState.WorkerFirstLoginPhoto(user, activeWorker)
                    else -> AuthRouteState.WorkerReady(user, activeWorker)
                }
                RoleResolutionOutcome.Route(state = nextRoute)
            }
        }
    }

    private suspend fun denyUnauthorizedLogin(reason: String) {
        withContext(NonCancellable) {
            autoSignInJob?.cancel()
            clearPrefetch()
            suppressAutoSignIn = true
            _authError.value = reason
            activeResolvedUid = null
            _biometricPassed.value = false
            _authLoading.value = false
            try {
                CredentialManager.create(appContext).clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state on deny: ${e.message}")
            }
            auth.signOut()
            _routeState.value = AuthRouteState.Unauthenticated
        }
    }

    fun checkGlobalKillSwitch(config: AppConfig, currentRoute: AuthRouteState) {
        val blockableRole = currentRoute is AuthRouteState.AdminReady ||
            currentRoute is AuthRouteState.WorkerReady ||
            currentRoute is AuthRouteState.WorkerFirstLoginPhoto ||
            (currentRoute is AuthRouteState.MaintenanceBlocked && !currentRoute.isGlobal)
        if (config.maintenanceMode && blockableRole) {
            _routeState.value = AuthRouteState.MaintenanceBlocked(config.maintenanceMessage, isGlobal = true)
        } else if (!config.maintenanceMode && currentRoute is AuthRouteState.MaintenanceBlocked && currentRoute.isGlobal) {
            refreshSession()
        }
    }

    fun checkWorkspaceKillSwitch(workspace: Workspace?, currentRoute: AuthRouteState) {
        if (workspace == null) return
        val blockableWorker = currentRoute is AuthRouteState.WorkerReady ||
            currentRoute is AuthRouteState.WorkerFirstLoginPhoto
        if (workspace.maintenanceMode && blockableWorker) {
            _routeState.value = AuthRouteState.MaintenanceBlocked(
                message = workspace.maintenanceMessage,
                isGlobal = false,
                workspaceOwnerId = workspace.ownerId
            )
        } else if (!workspace.maintenanceMode &&
            currentRoute is AuthRouteState.MaintenanceBlocked &&
            !currentRoute.isGlobal &&
            currentRoute.workspaceOwnerId == workspace.ownerId
        ) {
            refreshSession()
        }
    }

    private fun resolveDefaultWebClientId(context: Context): String? {
        val resId = context.resources.getIdentifier(
            "default_web_client_id",
            "string",
            context.packageName
        )
        if (resId == 0) return null
        return runCatching { context.getString(resId) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    fun attemptAutoSignIn(context: Context) {
        if (auth.currentUser != null || suppressAutoSignIn || _authLoading.value) return
        val clientId = resolveDefaultWebClientId(context) ?: return
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(googleIdOption).build()
        val credentialManager = CredentialManager.create(context)
        val activityContext = context.findActivity() ?: context
        autoSignInJob?.cancel()
        autoSignInJob = viewModelScope.launch {
            try {
                val cred = credentialManager.getCredential(activityContext, request).credential
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    _biometricPassed.value = true
                    auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                }
            } catch (e: CancellationException) {
                _biometricPassed.value = false
                throw e
            } catch (_: Exception) {
                _biometricPassed.value = false
                // Silent auto sign-in fallback handled by visible Google Sign-In button
            }
        }
    }

    fun onGoogleSignInClicked(context: Context) {
        val clientId = resolveDefaultWebClientId(context)
        if (clientId == null) {
            _authError.value = "Google Sign-In configuration missing."
            return
        }
        autoSignInJob?.cancel()
        suppressAutoSignIn = false
        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(signInOption).build()
        val credentialManager = CredentialManager.create(context)
        val credentialContext = context.findActivity() ?: context

        _authLoading.value = true
        _authError.value = null
        viewModelScope.launch {
            try {
                val cred = try {
                    credentialManager.getCredential(credentialContext, request).credential
                } catch (primaryErr: Exception) {
                    // Android 7-11 (API 24-30) devices with older Play Services sometimes fail GetSignInWithGoogleOption
                    // but succeed with GetGoogleIdOption (filterByAuthorizedAccounts = false).
                    if (primaryErr is GetCredentialProviderConfigurationException ||
                        primaryErr is GetCredentialUnsupportedException
                    ) {
                        val fallbackOption = GetGoogleIdOption.Builder()
                            .setFilterByAuthorizedAccounts(false)
                            .setServerClientId(clientId)
                            .setAutoSelectEnabled(false)
                            .build()
                        val fallbackRequest = GetCredentialRequest.Builder()
                            .addCredentialOption(fallbackOption)
                            .build()
                        credentialManager.getCredential(credentialContext, fallbackRequest).credential
                    } else {
                        throw primaryErr
                    }
                }
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    _biometricPassed.value = true
                    auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                    _authLoading.value = false
                    auth.currentUser?.let { evaluateCurrentUser(it, forceResolve = false) }
                } else {
                    _authLoading.value = false
                    _authError.value = "Unexpected credential type returned."
                }
            } catch (e: GetCredentialCancellationException) {
                Log.w(TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
                _biometricPassed.value = false
                _authLoading.value = false
                _authError.value = "Google Sign-In was cancelled. Choose an authorized Google account to continue."
            } catch (e: NoCredentialException) {
                Log.w(TAG, "No Google credentials found: ${e.message}", e)
                _biometricPassed.value = false
                _authLoading.value = false
                _authError.value = "No Google account found on this device. Add an authorized Google account in device Settings and try again."
            } catch (e: GetCredentialProviderConfigurationException) {
                Log.e(TAG, "Credential provider unavailable on this Android version", e)
                _biometricPassed.value = false
                _authLoading.value = false
                _authError.value = "Google Sign-In requires updated Google Play Services on this device. Update Google Play Services from Play Store and retry."
            } catch (e: GetCredentialUnsupportedException) {
                Log.e(TAG, "Credential Manager unsupported on device", e)
                _biometricPassed.value = false
                _authLoading.value = false
                _authError.value = "Google Play Services Credential Provider is unavailable. Update Google Play Services and ensure a Google account is added."
            } catch (e: CancellationException) {
                _biometricPassed.value = false
                _authLoading.value = false
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Google Sign-In failed", e)
                _biometricPassed.value = false
                _authLoading.value = false
                _authError.value = e.localizedMessage ?: "Google Sign-In failed."
            }
        }
    }

    fun signOut(context: Context) {
        val credentialManager = CredentialManager.create(context)
        autoSignInJob?.cancel()
        viewModelScope.launch {
            withContext(NonCancellable) {
                suppressAutoSignIn = true
                try {
                    credentialManager.clearCredentialState(ClearCredentialStateRequest())
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to clear credential state: ${e.message}")
                } finally {
                    resolveJob?.cancel()
                    clearPrefetch()
                    activeResolvedUid = null
                    _biometricPassed.value = false
                    auth.signOut()
                    _routeState.value = AuthRouteState.Unauthenticated
                }
            }
        }
    }

    fun clearError() {
        _authError.value = null
    }

    private companion object {
        const val TAG = "AuthViewModel"
    }
}
