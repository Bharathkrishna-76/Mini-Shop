package com.example.update

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.firebase.AppConfig
import com.example.firebase.BillPulseRepository
import com.example.theme.BillPulseColors
import com.example.theme.LocalBillPulseColors
import com.example.ui.components.GlassCard
import com.example.ui.components.StatusPill
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun severityVisuals(
    severity: AppUpdateSeverity,
    customColors: BillPulseColors,
    primary: Color,
    error: Color
): Pair<Color, ImageVector> = when (severity) {
    AppUpdateSeverity.UP_TO_DATE -> customColors.success to Icons.Filled.CheckCircle
    AppUpdateSeverity.UPDATE_AVAILABLE -> customColors.warning to Icons.Filled.SystemUpdate
    AppUpdateSeverity.REQUIRED_UPDATE -> error to Icons.Filled.Warning
    AppUpdateSeverity.NOT_CONFIGURED -> primary to Icons.Filled.NewReleases
    AppUpdateSeverity.ERROR -> error to Icons.Filled.Warning
}

@Stable
class InAppUpdateSession(
    private val triggerStart: () -> Unit,
    private val triggerCancel: () -> Unit,
    private val triggerInstallNow: () -> Unit,
    private val triggerOpenPermission: () -> Unit
) {
    var state: InAppUpdateInstallState by mutableStateOf(InAppUpdateInstallState.Idle)
        internal set

    val isBusy: Boolean
        get() = state is InAppUpdateInstallState.Preparing ||
            state is InAppUpdateInstallState.Downloading ||
            state is InAppUpdateInstallState.LaunchingInstaller

    fun startLiveUpdate() = triggerStart()
    fun cancel() = triggerCancel()
    fun installNow() = triggerInstallNow()
    fun openPermissionSettings() = triggerOpenPermission()
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Manages live in-app APK streaming download, byte-level progress, Android 8+ unknown-sources
 * permission handoff, and fast native [android.content.pm.PackageInstaller] session installation
 * (with automatic [androidx.core.content.FileProvider] fallback and concrete OS error feedback).
 */
@Composable
fun rememberInAppUpdateSession(
    report: AppUpdateReport
): InAppUpdateSession {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var installJob by remember { mutableStateOf<Job?>(null) }
    var lastDownloadedApk by remember { mutableStateOf<File?>(null) }
    var latestReportRef by remember { mutableStateOf(report) }
    latestReportRef = report

    lateinit var session: InAppUpdateSession

    fun launchFallbackIntentInstaller(apkFile: File) {
        val result = InAppUpdateInstaller.launchApkInstall(context, apkFile)
        result.fold(
            onSuccess = {
                session.state = InAppUpdateInstallState.ReadyToInstall(
                    apkFile = apkFile,
                    totalBytes = apkFile.length()
                )
            },
            onFailure = { err ->
                session.state = InAppUpdateInstallState.Error(
                    message = err.localizedMessage ?: "Unable to open Android package installer."
                )
            }
        )
    }

    fun triggerNativeInstall(apkFile: File) {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            session.state = InAppUpdateInstallState.Error(
                message = "Downloaded update file was cleared. Tap Retry to download again."
            )
            return
        }
        if (!InAppUpdateInstaller.canRequestPackageInstalls(context)) {
            session.state = InAppUpdateInstallState.PermissionRequired(apkFile = apkFile)
            return
        }
        lastDownloadedApk = apkFile
        installJob?.cancel()
        session.state = InAppUpdateInstallState.LaunchingInstaller(apkFile = apkFile)
        installJob = scope.launch {
            try {
                val sessionResult = InAppUpdateInstaller.installViaPackageInstallerSession(context, apkFile)
                if (sessionResult.isFailure) {
                    launchFallbackIntentInstaller(apkFile)
                    return@launch
                }
                // Guard against custom OEM ROMs that silently drop PackageInstaller broadcasts
                delay(10_000L)
                if (session.state is InAppUpdateInstallState.LaunchingInstaller) {
                    launchFallbackIntentInstaller(apkFile)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                launchFallbackIntentInstaller(apkFile)
            }
        }
    }

    fun startDownload() {
        val current = session.state
        if (current is InAppUpdateInstallState.ReadyToInstall && current.apkFile.exists()) {
            triggerNativeInstall(current.apkFile)
            return
        }
        if (current is InAppUpdateInstallState.PermissionRequired && current.apkFile.exists()) {
            triggerNativeInstall(current.apkFile)
            return
        }
        if (downloadJob?.isActive == true) return

        session.state = InAppUpdateInstallState.Preparing()
        downloadJob = scope.launch {
            try {
                val result = InAppUpdateInstaller.downloadApkLive(
                    context = context,
                    report = latestReportRef,
                    onState = { newState -> session.state = newState }
                )
                result.fold(
                    onSuccess = { apkFile ->
                        lastDownloadedApk = apkFile
                        triggerNativeInstall(apkFile)
                    },
                    onFailure = { err ->
                        session.state = InAppUpdateInstallState.Error(
                            message = err.localizedMessage ?: "Failed to download app update."
                        )
                    }
                )
            } catch (e: CancellationException) {
                session.state = InAppUpdateInstallState.Idle
                throw e
            }
        }
    }

    session = remember {
        InAppUpdateSession(
            triggerStart = { startDownload() },
            triggerCancel = {
                downloadJob?.cancel()
                downloadJob = null
                installJob?.cancel()
                installJob = null
                session.state = InAppUpdateInstallState.Idle
            },
            triggerInstallNow = {
                val apkFile = when (val st = session.state) {
                    is InAppUpdateInstallState.ReadyToInstall -> st.apkFile
                    is InAppUpdateInstallState.PermissionRequired -> st.apkFile
                    is InAppUpdateInstallState.LaunchingInstaller -> st.apkFile
                    else -> lastDownloadedApk?.takeIf { it.exists() && it.length() > 0L }
                }
                if (apkFile != null) {
                    triggerNativeInstall(apkFile)
                } else {
                    startDownload()
                }
            },
            triggerOpenPermission = {
                val opened = InAppUpdateInstaller.openUnknownSourcesSettings(context)
                if (!opened) {
                    session.state = InAppUpdateInstallState.Error(
                        message = "Please enable 'Install unknown apps' for BillPulse in Android Settings, then tap Install."
                    )
                }
            }
        )
    }

    // Receive Android PackageInstaller session callbacks so the OS install confirmation prompt
    // launches directly from the foreground Activity and real install errors are surfaced immediately.
    LaunchedEffect(Unit) {
        UpdateInstallResultReceiver.events.collect { event ->
            val currentApk = when (val st = session.state) {
                is InAppUpdateInstallState.LaunchingInstaller -> st.apkFile
                is InAppUpdateInstallState.ReadyToInstall -> st.apkFile
                else -> lastDownloadedApk
            }
            when (event) {
                is PackageInstallEvent.ConfirmNeeded -> {
                    installJob?.cancel()
                    val activity = context.findActivity()
                    val launched = runCatching {
                        val confirm = event.confirmIntent
                        if (activity != null) {
                            activity.startActivity(confirm)
                        } else {
                            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(confirm)
                        }
                    }.isSuccess
                    if (launched) {
                        if (currentApk != null && currentApk.exists()) {
                            session.state = InAppUpdateInstallState.ReadyToInstall(
                                apkFile = currentApk,
                                totalBytes = currentApk.length()
                            )
                        } else {
                            session.state = InAppUpdateInstallState.Idle
                        }
                    } else if (currentApk != null && currentApk.exists()) {
                        launchFallbackIntentInstaller(currentApk)
                    } else {
                        session.state = InAppUpdateInstallState.Error(
                            message = "Unable to display Android installation dialog. Tap Retry Update."
                        )
                    }
                }
                PackageInstallEvent.Success -> {
                    installJob?.cancel()
                    session.state = InAppUpdateInstallState.Idle
                }
                is PackageInstallEvent.Aborted -> {
                    installJob?.cancel()
                    if (currentApk != null && currentApk.exists()) {
                        session.state = InAppUpdateInstallState.ReadyToInstall(
                            apkFile = currentApk,
                            totalBytes = currentApk.length()
                        )
                    } else {
                        session.state = InAppUpdateInstallState.Error(message = event.message)
                    }
                }
                is PackageInstallEvent.Failed -> {
                    installJob?.cancel()
                    session.state = InAppUpdateInstallState.Error(message = event.message)
                }
            }
        }
    }

    // Reset download state if a newer release tag arrives
    val releaseKey = remember(report.latestVersionName, report.latestVersionCode, report.downloadUrl) {
        "${report.latestVersionName.orEmpty()}_${report.latestVersionCode ?: 0}_${report.downloadUrl.orEmpty()}"
    }
    LaunchedEffect(releaseKey) {
        if (!session.isBusy && session.state !is InAppUpdateInstallState.PermissionRequired) {
            session.state = InAppUpdateInstallState.Idle
        }
    }

    // Auto-resume native APK installation the instant the user grants "Install unknown apps" and returns
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val st = session.state
                if (st is InAppUpdateInstallState.PermissionRequired &&
                    InAppUpdateInstaller.canRequestPackageInstalls(context)
                ) {
                    triggerNativeInstall(st.apkFile)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    return session
}

@Composable
private fun InAppUpdateProgressBlock(
    state: InAppUpdateInstallState,
    onCancel: () -> Unit,
    onInstallNow: () -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val customColors = LocalBillPulseColors.current
    when (state) {
        InAppUpdateInstallState.Idle -> Unit
        is InAppUpdateInstallState.Preparing -> {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(12.dp),
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("in_app_update_preparing_block")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        TextButton(onClick = onCancel) {
                            Text("Cancel")
                        }
                    }
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                        strokeCap = StrokeCap.Round
                    )
                }
            }
        }
        is InAppUpdateInstallState.Downloading -> {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                shape = RoundedCornerShape(12.dp),
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("in_app_update_downloading_block")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.percentInt?.let { "Downloading update... $it%" } ?: "Downloading update...",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (state.totalBytes > 0L) {
                                "${InAppUpdateInstaller.formatBytes(state.downloadedBytes)} / ${InAppUpdateInstaller.formatBytes(state.totalBytes)}"
                            } else {
                                InAppUpdateInstaller.formatBytes(state.downloadedBytes)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (state.progressFraction != null) {
                        LinearProgressIndicator(
                            progress = { state.progressFraction.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp),
                            strokeCap = StrokeCap.Round
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp),
                            strokeCap = StrokeCap.Round
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = onCancel,
                            modifier = Modifier.testTag("in_app_update_cancel_button")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Cancel Download")
                        }
                    }
                }
            }
        }
        is InAppUpdateInstallState.ReadyToInstall -> {
            Surface(
                color = customColors.success.copy(alpha = 0.14f),
                shape = RoundedCornerShape(12.dp),
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("in_app_update_ready_block")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = customColors.success,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Update downloaded (${InAppUpdateInstaller.formatBytes(state.totalBytes)}) and ready to install.",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Button(
                        onClick = onInstallNow,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("in_app_update_install_now_button")
                    ) {
                        Icon(Icons.Filled.InstallMobile, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Install Update Live")
                    }
                }
            }
        }
        is InAppUpdateInstallState.PermissionRequired -> {
            Surface(
                color = customColors.warning.copy(alpha = 0.16f),
                shape = RoundedCornerShape(12.dp),
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("in_app_update_permission_block")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.Security,
                            contentDescription = null,
                            tint = customColors.warning,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Install Permission Needed",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onOpenPermissionSettings,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("in_app_update_grant_permission_button")
                    ) {
                        Icon(Icons.Filled.Security, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Allow App Installs")
                    }
                }
            }
        }
        is InAppUpdateInstallState.LaunchingInstaller -> {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                shape = RoundedCornerShape(12.dp),
                modifier = modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = "Preparing Android installer...",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
                    )
                }
            }
        }
        is InAppUpdateInstallState.Error -> {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                shape = RoundedCornerShape(12.dp),
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("in_app_update_error_block")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    if (state.canRetry) {
                        OutlinedButton(
                            onClick = onRetry,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("in_app_update_retry_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry Live Update")
                        }
                    }
                }
            }
        }
    }
}

/**
 * Persistent top in-app update notification strip displayed whenever a newer APK release is found.
 * Tapping Update starts the live in-app download & installation dialog directly (no browser redirect).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppUpdateNotificationBanner(
    report: AppUpdateReport,
    onOpenDetails: () -> Unit,
    onUpdateNow: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isUpdate = report.severity == AppUpdateSeverity.UPDATE_AVAILABLE ||
        report.severity == AppUpdateSeverity.REQUIRED_UPDATE
    if (!isUpdate) return

    val customColors = LocalBillPulseColors.current
    val isRequired = report.severity == AppUpdateSeverity.REQUIRED_UPDATE
    val bgColor = if (isRequired) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        customColors.warning.copy(alpha = 0.18f)
    }
    val accentColor = if (isRequired) MaterialTheme.colorScheme.error else customColors.warning
    val textColor = if (isRequired) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface

    Surface(
        onClick = onOpenDetails,
        color = bgColor,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("in_app_update_notification_banner")
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f, fill = false)
            ) {
                Icon(
                    imageVector = Icons.Filled.NotificationsActive,
                    contentDescription = "Update notification",
                    tint = accentColor,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        text = if (isRequired) {
                            "Required Update: ${report.latestVersionLabel()}"
                        } else {
                            "Update Available: ${report.latestVersionLabel()}"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = textColor
                    )
                    Text(
                        text = "Installed v${report.installedVersionName} (Build ${report.installedVersionCode}) → New ${report.latestVersionLabel()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = textColor.copy(alpha = 0.85f)
                    )
                }
            }
            Button(
                onClick = { (onUpdateNow ?: onOpenDetails).invoke() },
                colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("banner_download_update_button")
            ) {
                Text("Update Live")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppUpdateStatusBannerCard(
    report: AppUpdateReport,
    isChecking: Boolean,
    onCheckNow: () -> Unit,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier
) {
    val customColors = LocalBillPulseColors.current
    val (accent, icon) = severityVisuals(
        report.severity,
        customColors,
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.error
    )
    val hasNewer = report.severity == AppUpdateSeverity.UPDATE_AVAILABLE ||
        report.severity == AppUpdateSeverity.REQUIRED_UPDATE

    GlassCard(
        onClick = onOpenDetails,
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_app_update_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Icon(icon, contentDescription = "App update status", tint = accent)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "App Update Status",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                StatusPill(
                    text = if (isChecking) "Checking..." else report.severity.badgeLabel,
                    color = accent
                )
            }

            Text(
                text = report.statusHeadline,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .weight(1f, fill = false)
                ) {
                    Text(
                        text = "Installed: v${report.installedVersionName} (Build ${report.installedVersionCode})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (hasNewer || !report.latestVersionName.isNullOrBlank() || report.latestVersionCode != null) {
                        Text(
                            text = "Latest: ${report.latestVersionLabel()}",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (hasNewer) accent else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                OutlinedButton(
                    onClick = onCheckNow,
                    enabled = !isChecking,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("dashboard_check_update_button")
                ) {
                    if (isChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Checking")
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Check app latest update",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Check Update")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppUpdateSettingsSection(
    report: AppUpdateReport,
    isChecking: Boolean,
    onCheckNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val customColors = LocalBillPulseColors.current
    val installSession = rememberInAppUpdateSession(report)
    var showDetailsDialog by remember { mutableStateOf(false) }
    val (accent, icon) = severityVisuals(
        report.severity,
        customColors,
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.error
    )
    val hasInstallableUpdate = !report.downloadUrl.isNullOrBlank() &&
        (report.severity == AppUpdateSeverity.UPDATE_AVAILABLE || report.severity == AppUpdateSeverity.REQUIRED_UPDATE)

    if (showDetailsDialog) {
        AppUpdateDetailsDialog(
            report = report,
            isChecking = isChecking,
            onCheckNow = onCheckNow,
            onDismiss = { showDetailsDialog = false }
        )
    }

    val versionSummary = if (hasInstallableUpdate && !report.latestVersionName.isNullOrBlank()) {
        "v${report.installedVersionName} → v${report.latestVersionName}"
    } else {
        "v${report.installedVersionName} • Build ${report.installedVersionCode}"
    }

    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_app_update_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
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
                    Surface(
                        color = accent.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("App Update", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = versionSummary,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                StatusPill(
                    text = if (isChecking) "Checking..." else report.severity.badgeLabel,
                    color = accent
                )
            }

            InAppUpdateProgressBlock(
                state = installSession.state,
                onCancel = installSession::cancel,
                onInstallNow = installSession::installNow,
                onOpenPermissionSettings = installSession::openPermissionSettings,
                onRetry = installSession::startLiveUpdate
            )

            if (hasInstallableUpdate && installSession.state is InAppUpdateInstallState.Idle) {
                Button(
                    onClick = installSession::startLiveUpdate,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("open_update_link_button")
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Update Now", textAlign = TextAlign.Center)
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val fontScale = LocalDensity.current.fontScale
                val sideBySide = maxWidth >= 300.dp && fontScale < 1.3f

                val checkButton: @Composable (Modifier) -> Unit = { btnMod ->
                    OutlinedButton(
                        onClick = onCheckNow,
                        enabled = !isChecking && !installSession.isBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = btnMod
                            .heightIn(min = 48.dp)
                            .testTag("check_app_update_button")
                    ) {
                        if (isChecking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Checking...", textAlign = TextAlign.Center)
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Check Update", textAlign = TextAlign.Center)
                        }
                    }
                }

                val notesButton: @Composable (Modifier) -> Unit = { btnMod ->
                    OutlinedButton(
                        onClick = { showDetailsDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = btnMod
                            .heightIn(min = 48.dp)
                            .testTag("view_release_notes_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NewReleases,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("What's New", textAlign = TextAlign.Center)
                    }
                }

                if (sideBySide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        checkButton(Modifier.weight(1f))
                        notesButton(Modifier.weight(1f))
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        checkButton(Modifier.fillMaxWidth())
                        notesButton(Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
fun AppUpdateDetailsDialog(
    report: AppUpdateReport,
    isChecking: Boolean,
    onCheckNow: () -> Unit,
    onDismiss: () -> Unit,
    isMandatory: Boolean = false,
    autoStartInstall: Boolean = false,
    onAutoStartConsumed: () -> Unit = {}
) {
    val customColors = LocalBillPulseColors.current
    val installSession = rememberInAppUpdateSession(report)
    val (accent, icon) = severityVisuals(
        report.severity,
        customColors,
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.error
    )
    val hasInstallableUpdate = !report.downloadUrl.isNullOrBlank() &&
        (report.severity == AppUpdateSeverity.UPDATE_AVAILABLE || report.severity == AppUpdateSeverity.REQUIRED_UPDATE)

    LaunchedEffect(autoStartInstall, hasInstallableUpdate) {
        if (autoStartInstall && hasInstallableUpdate && installSession.state is InAppUpdateInstallState.Idle) {
            onAutoStartConsumed()
            installSession.startLiveUpdate()
        }
    }

    val blockDismiss = isMandatory || installSession.isBusy

    AlertDialog(
        onDismissRequest = { if (!blockDismiss) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = !blockDismiss,
            dismissOnClickOutside = !blockDismiss
        ),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        icon = { Icon(icon, contentDescription = null, tint = accent) },
        title = {
            Text(
                text = report.severity.badgeLabel,
                modifier = Modifier.testTag("update_details_dialog_title")
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = report.statusHeadline,
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = report.statusDetail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                UpdateMetaRow(
                    label = "Installed",
                    value = "v${report.installedVersionName} (Build ${report.installedVersionCode})"
                )
                UpdateMetaRow(
                    label = "Latest",
                    value = formatLatestVersionAndBuild(report)
                )
                if (report.minimumVersionCode > 0 && isMandatory) {
                    UpdateMetaRow(
                        label = "Min Build",
                        value = "Build ${report.minimumVersionCode}"
                    )
                }
                val cleanedNotes = remember(
                    report.releaseNotes,
                    report.installedVersionName,
                    report.latestVersionName
                ) {
                    formatCleanReleaseNotes(
                        rawNotes = report.releaseNotes,
                        fromVersion = report.installedVersionName,
                        toVersion = report.latestVersionName
                    )
                }
                if (cleanedNotes.isNotBlank()) {
                    Text(
                        text = "What's Changed",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = cleanedNotes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                InAppUpdateProgressBlock(
                    state = installSession.state,
                    onCancel = installSession::cancel,
                    onInstallNow = installSession::installNow,
                    onOpenPermissionSettings = installSession::openPermissionSettings,
                    onRetry = installSession::startLiveUpdate
                )
            }
        },
        confirmButton = {
            when (installSession.state) {
                is InAppUpdateInstallState.Preparing,
                is InAppUpdateInstallState.Downloading,
                is InAppUpdateInstallState.LaunchingInstaller -> {
                    Button(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.testTag("dialog_open_update_button")
                    ) {
                        Text("Updating Live...")
                    }
                }
                is InAppUpdateInstallState.ReadyToInstall -> {
                    Button(
                        onClick = installSession::installNow,
                        modifier = Modifier.testTag("dialog_open_update_button")
                    ) {
                        Text("Install Now")
                    }
                }
                is InAppUpdateInstallState.PermissionRequired -> {
                    Button(
                        onClick = installSession::openPermissionSettings,
                        modifier = Modifier.testTag("dialog_open_update_button")
                    ) {
                        Text("Allow Installs")
                    }
                }
                is InAppUpdateInstallState.Error -> {
                    Button(
                        onClick = installSession::startLiveUpdate,
                        modifier = Modifier.testTag("dialog_open_update_button")
                    ) {
                        Text("Retry Update")
                    }
                }
                InAppUpdateInstallState.Idle -> {
                    if (hasInstallableUpdate) {
                        Button(
                            onClick = installSession::startLiveUpdate,
                            modifier = Modifier.testTag("dialog_open_update_button")
                        ) {
                            Text("Update Now")
                        }
                    } else {
                        Button(
                            onClick = onCheckNow,
                            enabled = !isChecking,
                            modifier = Modifier.testTag("dialog_check_update_button")
                        ) {
                            Text(if (isChecking) "Checking..." else "Check Again")
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (installSession.isBusy) {
                TextButton(onClick = installSession::cancel) {
                    Text("Cancel")
                }
            } else if (isMandatory) {
                TextButton(
                    onClick = onCheckNow,
                    enabled = !isChecking
                ) {
                    Text(if (isChecking) "Checking..." else "Re-Check")
                }
            } else {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("dialog_maybe_later_button")
                ) {
                    Text(if (hasInstallableUpdate) "Maybe Later" else "Close")
                }
            }
        }
    )
}

@Composable
private fun UpdateMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End
        )
    }
}

internal fun formatLatestVersionAndBuild(report: AppUpdateReport): String {
    val rawName = report.latestVersionName?.trim().orEmpty()
    val formattedName = when {
        rawName.isBlank() -> ""
        rawName.startsWith("v", ignoreCase = true) -> rawName
        else -> "v$rawName"
    }
    val vCode = report.latestVersionCode?.takeIf { it > 0 }
        ?: report.latestVersionName?.let { AppUpdateChecker.deriveVersionCodeFromTag(it) }
    return buildString {
        if (formattedName.isNotBlank()) append(formattedName)
        if (vCode != null) {
            if (isNotEmpty()) append(" ")
            append("(Build $vCode)")
        }
    }.ifBlank { "Not published yet" }
}

internal fun formatCleanReleaseNotes(
    rawNotes: String,
    fromVersion: String? = null,
    toVersion: String? = null
): String {
    val byAuthorUrlRegex = Regex("""\s+by\s+@\S+\s+in\s+https?://\S+""", RegexOption.IGNORE_CASE)
    val inlineUrlRegex = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
    val cleanedLines = rawNotes
        .replace("\r\n", "\n")
        .lines()
        .map { it.trim() }
        .filter { line ->
            line.isNotBlank() &&
                !line.startsWith("#") &&
                !line.startsWith("**Full Changelog**", ignoreCase = true) &&
                !line.startsWith("Full Changelog:", ignoreCase = true) &&
                !line.startsWith("New Contributors", ignoreCase = true)
        }
        .mapNotNull { line ->
            val withoutAuthorUrl = line
                .replace(byAuthorUrlRegex, "")
                .replace(inlineUrlRegex, "")
                .replace("**", "")
                .trim()
            if (withoutAuthorUrl.isBlank() || withoutAuthorUrl.contains("github.com/", ignoreCase = true)) {
                null
            } else if (withoutAuthorUrl.startsWith("- ") || withoutAuthorUrl.startsWith("* ")) {
                "• " + withoutAuthorUrl.drop(2).trim()
            } else {
                withoutAuthorUrl
            }
        }

    if (cleanedLines.isNotEmpty()) {
        return cleanedLines.joinToString("\n").trim()
    }

    val cleanFrom = fromVersion?.trim()?.removePrefix("v")?.removePrefix("V").orEmpty()
    val cleanTo = toVersion?.trim()?.removePrefix("v")?.removePrefix("V").orEmpty()
    return if (cleanFrom.isNotBlank() && cleanTo.isNotBlank() && cleanFrom != cleanTo) {
        "Changes from v$cleanFrom to v$cleanTo:\n• Includes the latest app fixes and performance improvements."
    } else {
        ""
    }
}

@Stable
class AppUpdateController(
    report: AppUpdateReport,
    private val triggerCheck: () -> Unit,
    private val openDialog: (autoStartInstall: Boolean) -> Unit,
    private val closeDialog: () -> Unit
) {
    var report: AppUpdateReport by mutableStateOf(report)
        internal set
    var isChecking: Boolean by mutableStateOf(false)
        internal set
    var showDetailsDialog: Boolean by mutableStateOf(false)
        internal set
    var autoStartInstallInDialog: Boolean by mutableStateOf(false)
        internal set

    fun checkNow() = triggerCheck()
    fun openDetails() = openDialog(false)
    fun openAndStartLiveUpdate() = openDialog(true)
    fun consumeAutoStartInstall() {
        autoStartInstallInDialog = false
    }
    fun dismissDetails() = closeDialog()
}

internal object InAppUpdatePromptTracker {
    @Volatile
    var dismissedVersionKey: String? = null
}

@Composable
fun rememberAppUpdateController(
    repository: BillPulseRepository,
    appConfig: AppConfig,
    autoPromptOnStartup: Boolean = true
): AppUpdateController {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var latestGithub by remember { mutableStateOf<GitHubReleaseSnapshot?>(null) }
    var latestCheckError by remember { mutableStateOf<String?>(null) }
    var lastCheckedMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var startupPromptedKey by remember { mutableStateOf<String?>(null) }
    var lastQueriedRepoSlug by remember { mutableStateOf<String?>(null) }
    var activeCheckJob by remember { mutableStateOf<Job?>(null) }
    var latestAppConfigRef by remember { mutableStateOf(appConfig) }
    latestAppConfigRef = appConfig

    val initialReport = remember {
        AppUpdateChecker.evaluateAppUpdateStatus(
            appConfig = appConfig,
            githubRelease = null,
            checkedAtEpochMillis = System.currentTimeMillis()
        )
    }

    lateinit var controller: AppUpdateController

    fun maybeNotifyAndPrompt(
        evaluated: AppUpdateReport,
        forceOsNotify: Boolean = false,
        ignoreSessionDismissal: Boolean = false
    ) {
        val isUpdate = evaluated.severity == AppUpdateSeverity.UPDATE_AVAILABLE ||
            evaluated.severity == AppUpdateSeverity.REQUIRED_UPDATE
        if (!isUpdate) return

        val key = AppUpdateNotificationHelper.versionKey(evaluated)
        val isMandatory = evaluated.severity == AppUpdateSeverity.REQUIRED_UPDATE

        // Show in-app popup notification ("Update Now" / "Maybe Later") first without
        // colliding with OS runtime permission dialogs on Android 13-16.
        if (autoPromptOnStartup || ignoreSessionDismissal) {
            val alreadyDismissed = !isMandatory && !ignoreSessionDismissal &&
                InAppUpdatePromptTracker.dismissedVersionKey == key
            if (!alreadyDismissed && (ignoreSessionDismissal || startupPromptedKey != key)) {
                startupPromptedKey = key
                controller.showDetailsDialog = true
            }
        }

        // Also deliver a native Android notification when notification permission is granted
        if (AppUpdateNotificationHelper.hasNotificationPermission(context)) {
            AppUpdateNotificationHelper.notifyUpdateIfNeeded(
                context = context,
                report = evaluated,
                forceNotify = forceOsNotify
            )
        }
    }

    fun runCheck(
        showModalAfter: Boolean = false,
        allowStartupPrompt: Boolean = false,
        forceOsNotify: Boolean = false,
        restartIfRunning: Boolean = false,
        ignoreSessionDismissal: Boolean = false
    ) {
        if (activeCheckJob?.isActive == true) {
            if (!restartIfRunning) return
            activeCheckJob?.cancel()
        }
        controller.isChecking = true
        if (showModalAfter) {
            controller.showDetailsDialog = true
        }
        activeCheckJob = scope.launch {
            try {
                val serverResult = repository.fetchAppConfigFromServer()
                val effectiveCfg = serverResult.getOrElse { latestAppConfigRef }
                var ghRelease: GitHubReleaseSnapshot? = latestGithub
                var errMsg: String? = null

                val repoSlug = AppUpdateChecker.resolveEffectiveGitHubRepo(effectiveCfg)
                lastQueriedRepoSlug = repoSlug
                if (repoSlug.isNotBlank()) {
                    val ghResult = AppUpdateChecker.fetchLatestGitHubRelease(repoSlug)
                    ghResult.fold(
                        onSuccess = { snap -> ghRelease = snap },
                        onFailure = { err ->
                            if (effectiveCfg.latestVersionCode <= 0 && effectiveCfg.latestVersionName.isBlank()) {
                                errMsg = err.localizedMessage ?: "Unable to check for app updates."
                            }
                        }
                    )
                } else {
                    ghRelease = null
                    if (serverResult.isFailure) {
                        errMsg = serverResult.exceptionOrNull()?.localizedMessage ?: "Unable to contact server."
                    }
                }

                latestGithub = ghRelease
                latestCheckError = errMsg
                lastCheckedMillis = System.currentTimeMillis()
                val evaluated = AppUpdateChecker.evaluateAppUpdateStatus(
                    appConfig = effectiveCfg,
                    githubRelease = ghRelease,
                    checkedAtEpochMillis = lastCheckedMillis,
                    errorMessage = errMsg,
                    checkedRepoSlug = repoSlug
                )
                controller.report = evaluated
                controller.isChecking = false
                if (allowStartupPrompt || forceOsNotify || ignoreSessionDismissal) {
                    maybeNotifyAndPrompt(
                        evaluated = evaluated,
                        forceOsNotify = forceOsNotify,
                        ignoreSessionDismissal = ignoreSessionDismissal
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (activeCheckJob?.isActive != true) {
                    controller.isChecking = false
                }
            }
        }
    }

    controller = remember {
        AppUpdateController(
            report = initialReport,
            triggerCheck = {
                InAppUpdatePromptTracker.dismissedVersionKey = null
                runCheck(
                    showModalAfter = false,
                    allowStartupPrompt = true,
                    forceOsNotify = true,
                    restartIfRunning = true,
                    ignoreSessionDismissal = true
                )
            },
            openDialog = { autoStart ->
                controller.autoStartInstallInDialog = autoStart
                controller.showDetailsDialog = true
                if (!autoStart) {
                    runCheck(
                        showModalAfter = false,
                        allowStartupPrompt = false,
                        forceOsNotify = false,
                        restartIfRunning = false
                    )
                }
            },
            closeDialog = {
                val rep = controller.report
                if (rep.severity == AppUpdateSeverity.UPDATE_AVAILABLE) {
                    InAppUpdatePromptTracker.dismissedVersionKey = AppUpdateNotificationHelper.versionKey(rep)
                }
                controller.autoStartInstallInDialog = false
                controller.showDetailsDialog = false
            }
        )
    }

    // Eagerly clean any leftover APK from a completed upgrade, ensure notification channel, & check for updates
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            InAppUpdateInstaller.cleanupDownloadedApks(context)
        }
        AppUpdateNotificationHelper.ensureChannel(context)
        repository.syncAutomaticUpdateConfig(AppUpdateChecker.defaultGitHubRepo())
        runCheck(showModalAfter = false, allowStartupPrompt = autoPromptOnStartup, restartIfRunning = false)
    }

    // Periodic foreground check (every 10 minutes)
    LaunchedEffect(Unit) {
        while (true) {
            delay(10 * 60 * 1000L)
            runCheck(showModalAfter = false, allowStartupPrompt = autoPromptOnStartup, restartIfRunning = false)
        }
    }

    // Silently re-check for new APK releases whenever app returns to foreground
    DisposableEffect(lifecycleOwner, autoPromptOnStartup) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                runCheck(showModalAfter = false, allowStartupPrompt = autoPromptOnStartup, restartIfRunning = false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // React live when Super Admin publishes a new release in Firestore app_config/system
    LaunchedEffect(appConfig) {
        val evaluated = AppUpdateChecker.evaluateAppUpdateStatus(
            appConfig = appConfig,
            githubRelease = latestGithub,
            checkedAtEpochMillis = lastCheckedMillis,
            errorMessage = latestCheckError
        )
        controller.report = evaluated
        if (autoPromptOnStartup) {
            maybeNotifyAndPrompt(evaluated)
        }
    }

    // Only re-query if repoSlug actually changed from what we already queried (prevents cancelling initial check!)
    LaunchedEffect(appConfig.githubRepo, appConfig.releaseUrl) {
        val repoSlug = AppUpdateChecker.resolveEffectiveGitHubRepo(appConfig)
        if (repoSlug.isNotBlank() && repoSlug != lastQueriedRepoSlug) {
            runCheck(
                showModalAfter = false,
                allowStartupPrompt = autoPromptOnStartup,
                restartIfRunning = false
            )
        }
    }

    return controller
}
