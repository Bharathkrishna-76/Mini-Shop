package com.example.auth

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.fragment.app.FragmentActivity
import com.example.BuildConfig
import com.example.R
import com.example.firebase.AppConfig
import com.example.theme.LocalBillPulseColors
import com.example.ui.components.GlassCard
import com.example.update.AppUpdateChecker
import com.example.update.AppUpdateDetailsDialog
import com.example.update.AppUpdateNotificationBanner
import com.example.update.AppUpdateNotificationHelper
import com.example.update.AppUpdateReport
import com.example.update.AppUpdateSeverity
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoginScreen(
    termsAccepted: Boolean,
    isLoading: Boolean,
    errorMessage: String?,
    onAcceptTerms: () -> Unit,
    onGoogleSignIn: () -> Unit,
    onClearError: () -> Unit
) {
    var showTermsDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loginUpdateReport by remember { mutableStateOf<AppUpdateReport?>(null) }
    var checkingLoginUpdate by remember { mutableStateOf(false) }
    var showLoginUpdateDialog by remember { mutableStateOf(false) }
    var notifPermissionRequested by remember { mutableStateOf(false) }

    val loginNotifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val rep = loginUpdateReport
        if (granted && rep != null) {
            AppUpdateNotificationHelper.notifyUpdateIfNeeded(context, rep, forceNotify = true)
        }
    }

    fun checkLoginGitHubUpdate(forceNotify: Boolean = false) {
        val repoSlug = AppUpdateChecker.defaultGitHubRepo()
        if (repoSlug.isBlank() || checkingLoginUpdate) return
        checkingLoginUpdate = true
        scope.launch {
            AppUpdateNotificationHelper.ensureChannel(context)
            val ghSnap = AppUpdateChecker.fetchLatestGitHubRelease(repoSlug).getOrNull()
            checkingLoginUpdate = false
            if (ghSnap != null) {
                val evaluated = AppUpdateChecker.evaluateAppUpdateStatus(
                    appConfig = AppConfig(githubRepo = repoSlug),
                    githubRelease = ghSnap,
                    checkedRepoSlug = repoSlug
                )
                loginUpdateReport = evaluated
                if (evaluated.severity == AppUpdateSeverity.UPDATE_AVAILABLE ||
                    evaluated.severity == AppUpdateSeverity.REQUIRED_UPDATE
                ) {
                    if (AppUpdateNotificationHelper.hasNotificationPermission(context)) {
                        AppUpdateNotificationHelper.notifyUpdateIfNeeded(context, evaluated, forceNotify = forceNotify)
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifPermissionRequested) {
                        notifPermissionRequested = true
                        runCatching {
                            loginNotifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        checkLoginGitHubUpdate(forceNotify = false)
    }

    var autoStartLoginInstall by remember { mutableStateOf(false) }

    if (showLoginUpdateDialog && loginUpdateReport != null) {
        AppUpdateDetailsDialog(
            report = loginUpdateReport!!,
            isChecking = checkingLoginUpdate,
            onCheckNow = { checkLoginGitHubUpdate(forceNotify = true) },
            onDismiss = {
                autoStartLoginInstall = false
                showLoginUpdateDialog = false
            },
            isMandatory = loginUpdateReport!!.severity == AppUpdateSeverity.REQUIRED_UPDATE,
            autoStartInstall = autoStartLoginInstall,
            onAutoStartConsumed = { autoStartLoginInstall = false }
        )
    }
    var pendingSignInAfterTerms by remember { mutableStateOf(false) }
    val customColors = LocalBillPulseColors.current

    if (showTermsDialog) {
        TermsAndConditionsDialog(
            onAccept = {
                onAcceptTerms()
                showTermsDialog = false
                if (pendingSignInAfterTerms) {
                    pendingSignInAfterTerms = false
                    onGoogleSignIn()
                }
            },
            onDismiss = {
                pendingSignInAfterTerms = false
                showTermsDialog = false
            }
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        customColors.gradientStart.copy(alpha = 0.18f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
    ) {
        val compactWidth = maxWidth < 360.dp
        val compactHeight = maxHeight < 520.dp
        val outerPad = if (compactWidth) 14.dp else 20.dp
        val bannerMinHeight = if (compactHeight) 136.dp else 190.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(outerPad),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = 520.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = bannerMinHeight)
                        .clip(RoundedCornerShape(24.dp))
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_hero_commerce_banner),
                        contentDescription = "BillPulse Hero Banner",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                                )
                            )
                            .padding(if (compactWidth) 16.dp else 20.dp),
                        contentAlignment = Alignment.BottomStart
                    ) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(
                                    painter = painterResource(id = R.drawable.billpulse_logo_fg),
                                    contentDescription = stringResource(R.string.app_name),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = Color.White
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Multi-Shop POS, Billing & Live Analytics",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.88f)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))

                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(if (compactWidth) 16.dp else 22.dp)) {
                        Text(
                            text = "Sign In",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Use your authorized Google account to continue.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(Modifier.height(14.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Checkbox(
                                checked = termsAccepted,
                                onCheckedChange = { checked ->
                                    if (checked) showTermsDialog = true
                                },
                                modifier = Modifier.testTag("terms_checkbox")
                            )
                            TextButton(
                                onClick = { showTermsDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("view_terms_button")
                            ) {
                                Text(
                                    text = if (termsAccepted) "Terms & Conditions accepted" else "Review & accept Terms & Conditions",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        if (!errorMessage.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("login_error_banner")
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Block,
                                                contentDescription = "Login Denied",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = if (errorMessage.startsWith("Login Denied")) "Login Denied" else "Sign-In Notice",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                        TextButton(onClick = onClearError) {
                                            Text("Dismiss")
                                        }
                                    }
                                    Text(
                                        text = errorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(16.dp))

                        Button(
                            onClick = {
                                if (!termsAccepted) {
                                    pendingSignInAfterTerms = true
                                    showTermsDialog = true
                                } else {
                                    onGoogleSignIn()
                                }
                            },
                            enabled = !isLoading,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("google_signin_button")
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(12.dp))
                                Text("Signing in...")
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.VerifiedUser,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.sign_in_with_google),
                                    style = MaterialTheme.typography.labelLarge,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }

                loginUpdateReport?.let { report ->
                    if (report.severity == AppUpdateSeverity.UPDATE_AVAILABLE ||
                        report.severity == AppUpdateSeverity.REQUIRED_UPDATE
                    ) {
                        Spacer(Modifier.height(14.dp))
                        AppUpdateNotificationBanner(
                            report = report,
                            onOpenDetails = {
                                autoStartLoginInstall = false
                                showLoginUpdateDialog = true
                            },
                            onUpdateNow = {
                                autoStartLoginInstall = true
                                showLoginUpdateDialog = true
                            }
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    text = "BillPulse v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("login_app_version_label")
                )
            }
        }
    }
}

@Composable
fun TermsAndConditionsDialog(
    onAccept: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        ),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        icon = {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text(stringResource(R.string.terms_title)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "By continuing to BillPulse, you agree to the following operational terms:",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "1. Multi-Shop Isolation: Workers may access only the shop branch assigned by their Administrator.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "2. Verification Photo: Workers must capture a live camera verification photo on first sign-in.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "3. Offline Billing Sync: Bills created offline are encrypted locally and synced automatically to Firebase Firestore when network returns.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "4. Audit Compliance: Administrative actions, catalog changes, and sales logs are recorded in immutable audit trails.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onAccept,
                modifier = Modifier.testTag("accept_terms_button")
            ) {
                Text(stringResource(R.string.terms_accept))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.terms_decline))
            }
        }
    )
}

@Composable
fun BiometricUnlockScreen(
    userEmail: String,
    onUnlocked: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    var errorText by remember { mutableStateOf<String?>(null) }

    fun triggerBiometric() {
        val activity = context as? FragmentActivity
        if (activity != null && BiometricHelper.isBiometricAvailable(context)) {
            BiometricHelper.showBiometricPrompt(
                activity = activity,
                title = context.getString(R.string.biometric_unlock_title),
                subtitle = context.getString(R.string.biometric_unlock_subtitle),
                onSuccess = onUnlocked,
                onError = { msg -> errorText = msg }
            )
        } else {
            onUnlocked()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassCard(modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Filled.Fingerprint,
                    contentDescription = "Biometric unlock",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(64.dp)
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Biometric Verification",
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Signed in as $userEmail",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                if (!errorText.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = errorText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = { triggerBiometric() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("biometric_unlock_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Unlock with Biometrics", textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors()
                ) {
                    Text("Sign Out")
                }
            }
        }
    }
}
