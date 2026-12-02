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
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.firebase.AdminAccount
import com.example.firebase.AdminStatus
import com.example.firebase.AppConfig
import com.example.firebase.BillPulseRepository
import com.example.firebase.FirebaseClient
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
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
    data class MaintenanceBlocked(val message: String, val isGlobal: Boolean) : AuthRouteState
    data class SuperAdminReady(val user: FirebaseUser, val workspace: Workspace) : AuthRouteState
    data class AdminReady(val user: FirebaseUser, val workspace: Workspace, val adminAccount: AdminAccount? = null) : AuthRouteState
    data class WorkerFirstLoginPhoto(val user: FirebaseUser, val worker: Worker) : AuthRouteState
    data class WorkerReady(val user: FirebaseUser, val worker: Worker) : AuthRouteState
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

    private val _biometricPassed = MutableStateFlow(false)
    private var splashFinished = false
    private var requireBiometric = false
    private var suppressAutoSignIn = false
    private var activeResolvedUid: String? = null
    private var resolveJob: Job? = null
    private var autoSignInJob: Job? = null

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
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

    fun onAuthStateUpdated(user: FirebaseUser?, biometricEnabled: Boolean) {
        requireBiometric = biometricEnabled
        if (!splashFinished) return
        evaluateCurrentUser(user, forceResolve = false)
    }

    private fun evaluateCurrentUser(user: FirebaseUser?, forceResolve: Boolean) {
        if (user == null) {
            resolveJob?.cancel()
            activeResolvedUid = null
            _biometricPassed.value = false
            _routeState.value = AuthRouteState.Unauthenticated
            return
        }
        if (requireBiometric && !_biometricPassed.value) {
            resolveJob?.cancel()
            activeResolvedUid = null
            _routeState.value = AuthRouteState.BiometricGate(user)
            return
        }
        val current = _routeState.value
        val alreadyResolvedForUser = activeResolvedUid == user.uid &&
            (current is AuthRouteState.SuperAdminReady ||
                current is AuthRouteState.AdminReady ||
                current is AuthRouteState.WorkerReady ||
                current is AuthRouteState.WorkerFirstLoginPhoto ||
                current is AuthRouteState.ResolvingRole)
        if (forceResolve || !alreadyResolvedForUser) {
            resolveUserRole(user)
        }
    }

    fun refreshSession() {
        auth.currentUser?.let { resolveUserRole(it) }
    }

    private fun resolveUserRole(user: FirebaseUser) {
        resolveJob?.cancel()
        activeResolvedUid = user.uid
        resolveJob = viewModelScope.launch {
            _routeState.value = AuthRouteState.ResolvingRole(user)
            try {
                val userEmail = user.email?.trim()?.lowercase(java.util.Locale.US).orEmpty()

                // 1. Strictly ONE Super Admin (manages all Admins & global governance)
                if (userEmail == BillPulseRepository.SUPER_ADMIN_EMAIL) {
                    val existingWs = repository.getWorkspaceOnce(user.uid)
                    if (existingWs != null) {
                        repository.ensureDefaultShopIfEmpty(user.uid)
                        _routeState.value = AuthRouteState.SuperAdminReady(user, existingWs)
                    } else {
                        val defaultName = user.displayName?.takeIf { it.isNotBlank() }
                            ?.let { "$it Enterprise" } ?: "BillPulse HQ"
                        val created = repository.createOrEnsureWorkspace(defaultName)
                        created.fold(
                            onSuccess = { ws ->
                                _routeState.value = AuthRouteState.SuperAdminReady(user, ws)
                            },
                            onFailure = { err ->
                                denyUnauthorizedLogin(
                                    "Login Denied: Failed to initialize Super Admin hub (${err.localizedMessage ?: "error"})."
                                )
                            }
                        )
                    }
                    return@launch
                }

                // 2. Super-Admin-authorized Admins (manage their own Shops, Workers, Catalog & Billing)
                val adminAccount = repository.findAdminForCurrentUser()
                if (adminAccount != null) {
                    if (adminAccount.statusEnum() == AdminStatus.INACTIVE) {
                        denyUnauthorizedLogin(
                            "Login Denied: Admin account '${adminAccount.email}' is inactive. Contact Super Admin (${BillPulseRepository.SUPER_ADMIN_EMAIL})."
                        )
                        return@launch
                    }
                    val claimResult = repository.claimAdminSessionIfNeeded(adminAccount)
                    if (claimResult.isFailure) {
                        denyUnauthorizedLogin(
                            "Login Denied: Unable to verify Admin session (${claimResult.exceptionOrNull()?.localizedMessage ?: "error"})."
                        )
                        return@launch
                    }
                    val existingWs = repository.getWorkspaceOnce(user.uid)
                    if (existingWs != null) {
                        repository.ensureDefaultShopIfEmpty(user.uid)
                        _routeState.value = AuthRouteState.AdminReady(user, existingWs, adminAccount)
                    } else {
                        val bizName = adminAccount.businessName.ifBlank {
                            user.displayName?.takeIf { it.isNotBlank() }?.let { "$it Enterprise" } ?: "Retail Workspace"
                        }
                        val created = repository.createOrEnsureWorkspace(bizName)
                        created.fold(
                            onSuccess = { ws ->
                                _routeState.value = AuthRouteState.AdminReady(user, ws, adminAccount)
                            },
                            onFailure = { err ->
                                denyUnauthorizedLogin(
                                    "Login Denied: Failed to initialize Admin workspace (${err.localizedMessage ?: "error"})."
                                )
                            }
                        )
                    }
                    return@launch
                }

                // 3. Check Admin-invited Worker record by UID or Gmail
                val worker = repository.findWorkerForCurrentUser()
                if (worker != null) {
                    if (worker.statusEnum() == WorkerStatus.INACTIVE) {
                        denyUnauthorizedLogin(
                            "Login Denied: Worker account '${worker.email}' is inactive. Contact your Admin."
                        )
                        return@launch
                    }
                    repository.claimWorkerUidIfNeeded(worker)
                    val ws = repository.getWorkspaceOnce(worker.ownerId)
                    if (ws != null && ws.maintenanceMode) {
                        _routeState.value = AuthRouteState.MaintenanceBlocked(ws.maintenanceMessage, false)
                        return@launch
                    }
                    if (!worker.firstLoginDone) {
                        _routeState.value = AuthRouteState.WorkerFirstLoginPhoto(user, worker)
                    } else {
                        _routeState.value = AuthRouteState.WorkerReady(user, worker)
                    }
                    return@launch
                }

                // 4. Unauthorized user -> strictly deny login and sign out immediately
                val displayEmail = userEmail.ifBlank { "This account" }
                denyUnauthorizedLogin(
                    "Login Denied: '$displayEmail' is not authorized. Ask the Super Admin (${BillPulseRepository.SUPER_ADMIN_EMAIL}) to add you as an Admin, or ask your Admin to invite you as a Worker."
                )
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

    private suspend fun denyUnauthorizedLogin(reason: String) {
        withContext(NonCancellable) {
            autoSignInJob?.cancel()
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
        if (config.maintenanceMode && currentRoute !is AuthRouteState.SuperAdminReady) {
            _routeState.value = AuthRouteState.MaintenanceBlocked(config.maintenanceMessage, true)
        }
    }

    fun attemptAutoSignIn(context: Context) {
        if (auth.currentUser != null || suppressAutoSignIn || _authLoading.value) return
        val clientId = try {
            context.getString(R.string.default_web_client_id)
        } catch (_: Exception) {
            return
        }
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
                    auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                    _biometricPassed.value = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Silent auto sign-in fallback handled by visible Google Sign-In button
            }
        }
    }

    fun onGoogleSignInClicked(context: Context) {
        val clientId = try {
            context.getString(R.string.default_web_client_id)
        } catch (_: Exception) {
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
                val cred = credentialManager.getCredential(credentialContext, request).credential
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                    _biometricPassed.value = true
                    _authLoading.value = false
                    auth.currentUser?.let { evaluateCurrentUser(it, forceResolve = false) }
                } else {
                    _authLoading.value = false
                    _authError.value = "Unexpected credential type returned."
                }
            } catch (e: GetCredentialCancellationException) {
                Log.w(TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
                _authLoading.value = false
                _authError.value = "Google Sign-In was cancelled. Choose an authorized Google account to continue."
            } catch (e: NoCredentialException) {
                Log.w(TAG, "No Google credentials found: ${e.message}", e)
                _authLoading.value = false
                _authError.value = "No Google account found on this device. Add an authorized Google account in device Settings and try again."
            } catch (e: CancellationException) {
                _authLoading.value = false
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Google Sign-In failed", e)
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
