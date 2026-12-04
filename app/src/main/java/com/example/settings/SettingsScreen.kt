package com.example.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.admin.AdminDataResetCard
import com.example.admin.DataResetParentalDialog
import com.example.admin.DataResetSelection
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.auth.BiometricHelper
import com.example.auth.BiometricUnlockScreen
import com.example.auth.TermsAndConditionsDialog
import com.example.firebase.AppConfig
import com.example.share.InviteShareApkCard
import com.example.share.InviteShareApkDialog
import com.example.theme.AppPalette
import com.example.theme.LocalBillPulseColors
import com.example.theme.ThemeMode
import com.example.theme.UserSettingsState
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.responsiveHorizontalPadding
import com.example.update.AppUpdateChecker
import com.example.update.AppUpdateReport
import com.example.update.AppUpdateSettingsSection

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: UserSettingsState,
    onSelectPalette: (AppPalette) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onAcceptTerms: () -> Unit,
    appConfig: AppConfig = AppConfig(),
    updateReport: AppUpdateReport? = null,
    isCheckingUpdate: Boolean = false,
    onCheckUpdate: (() -> Unit)? = null,
    isSuperAdmin: Boolean = false,
    onResetWorkspaceData: ((DataResetSelection) -> Unit)? = null,
    showInviteShareApk: Boolean = false,
    inviteBusinessName: String = "",
    inviteDownloadUrl: String? = null
) {
    val context = LocalContext.current
    val customColors = LocalBillPulseColors.current
    val biometricSupported = remember { BiometricHelper.isBiometricAvailable(context) }
    var showTerms by remember { mutableStateOf(false) }
    var showBiometricPreview by remember { mutableStateOf(false) }
    var showDataResetDialog by remember { mutableStateOf(false) }
    var showInviteShareDialog by remember { mutableStateOf(false) }

    if (showBiometricPreview) {
        Dialog(
            onDismissRequest = { showBiometricPreview = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            BiometricUnlockScreen(
                userEmail = "Biometric Lock Preview",
                onUnlocked = { showBiometricPreview = false },
                onSignOut = { showBiometricPreview = false },
                isPreviewMode = true
            )
        }
    }

    val effectiveUpdateReport = updateReport ?: remember(appConfig) {
        AppUpdateChecker.evaluateAppUpdateStatus(appConfig = appConfig)
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onToggleNotifications(granted)
    }

    if (showTerms) {
        TermsAndConditionsDialog(
            onAccept = {
                onAcceptTerms()
                showTerms = false
            },
            onDismiss = { showTerms = false }
        )
    }

    if (showDataResetDialog && onResetWorkspaceData != null) {
        DataResetParentalDialog(
            onConfirmReset = onResetWorkspaceData,
            onDismiss = { showDataResetDialog = false }
        )
    }

    if (showInviteShareDialog && showInviteShareApk) {
        InviteShareApkDialog(
            businessName = inviteBusinessName,
            downloadUrl = inviteDownloadUrl ?: effectiveUpdateReport.downloadUrl,
            allowAdminInviteRole = isSuperAdmin,
            onDismiss = { showInviteShareDialog = false }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        GradientHeader(
            title = "Settings & Themes",
            subtitle = "Personalize colors, biometrics & offline sync",
            badgeText = "PREFERENCES"
        )

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            val hPad = responsiveHorizontalPadding(maxWidth, maxContentWidth = 720.dp)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = hPad, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Theme Palette & Mode
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Theme Palette", style = MaterialTheme.typography.titleMedium)
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AppPalette.entries.forEach { palette ->
                                FilterChip(
                                    selected = settings.palette == palette,
                                    onClick = { onSelectPalette(palette) },
                                    label = { Text(palette.label) },
                                    modifier = Modifier.testTag("palette_${palette.name}")
                                )
                            }
                        }

                        Text("Appearance Mode", style = MaterialTheme.typography.titleSmall)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = settings.themeMode == mode,
                                    onClick = { onSelectThemeMode(mode) },
                                    label = { Text(mode.label) },
                                    modifier = Modifier.testTag("theme_mode_${mode.name}")
                                )
                            }
                        }
                    }
                }

                // Security & Permissions (Biometric & Notification only)
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.Fingerprint, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("Biometric App Lock", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = if (biometricSupported) "Require fingerprint/face on launch" else "Biometric hardware unavailable",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = settings.biometricEnabled,
                                enabled = biometricSupported,
                                onCheckedChange = onToggleBiometric,
                                modifier = Modifier.testTag("biometric_switch")
                            )
                        }
                        OutlinedButton(
                            onClick = { showBiometricPreview = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("preview_biometric_animation_button")
                        ) {
                            Icon(Icons.Filled.Fingerprint, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Preview Fingerprint Unlock Animation")
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("Sales Notifications", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "Receive daily summaries & sync alerts",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = settings.notificationsEnabled,
                                onCheckedChange = { enable ->
                                    if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.POST_NOTIFICATIONS
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            onToggleNotifications(true)
                                        } else {
                                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    } else {
                                        onToggleNotifications(enable)
                                    }
                                },
                                modifier = Modifier.testTag("notifications_switch")
                            )
                        }
                    }
                }

                // Offline Persistence & Terms
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f, fill = false)
                            ) {
                                Icon(Icons.Filled.CloudDone, contentDescription = null, tint = customColors.success)
                                Spacer(Modifier.width(8.dp))
                                Text("Firestore Offline Cache", style = MaterialTheme.typography.titleSmall)
                            }
                            StatusPill(text = "Enabled", color = customColors.success)
                        }
                        Text(
                            text = "Persistent disk cache is active. Sales bills recorded offline automatically sync to Firestore when connectivity resumes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = { showTerms = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Filled.Description, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("View Terms & Conditions", textAlign = TextAlign.Center)
                        }
                    }
                }

                // App Version & Live Update Status (Available across all roles)
                AppUpdateSettingsSection(
                    report = effectiveUpdateReport,
                    isChecking = isCheckingUpdate,
                    onCheckNow = { onCheckUpdate?.invoke() }
                )

                // Invite & Share APK (Strictly Admin / Super Admin only — hidden from Workers)
                if (showInviteShareApk) {
                    InviteShareApkCard(
                        businessName = inviteBusinessName,
                        downloadUrl = inviteDownloadUrl ?: effectiveUpdateReport.downloadUrl,
                        onOpenInviteDialog = { showInviteShareDialog = true }
                    )
                }

                if (onResetWorkspaceData != null) {
                    AdminDataResetCard(
                        onOpenResetDialog = { showDataResetDialog = true }
                    )
                }
            }
        }
    }
}
