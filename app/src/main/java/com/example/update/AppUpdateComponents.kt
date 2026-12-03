package com.example.update

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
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
import kotlinx.coroutines.launch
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

/**
 * Persistent top in-app update notification strip displayed whenever a newer APK release is found.
 * Guarantees users immediately see both the installed and latest update versions even if OS
 * notifications are muted.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppUpdateNotificationBanner(
    report: AppUpdateReport,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isUpdate = report.severity == AppUpdateSeverity.UPDATE_AVAILABLE ||
        report.severity == AppUpdateSeverity.REQUIRED_UPDATE
    if (!isUpdate) return

    val context = LocalContext.current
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
            val url = report.downloadUrl
            Button(
                onClick = {
                    if (!url.isNullOrBlank()) {
                        AppUpdateChecker.openSafeHttpsUrl(context, url)
                    } else {
                        onOpenDetails()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("banner_download_update_button")
            ) {
                Text(if (!url.isNullOrBlank()) "Update" else "View")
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
    isSuperAdmin: Boolean = false,
    onOpenReleaseEditor: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val customColors = LocalBillPulseColors.current
    val (accent, icon) = severityVisuals(
        report.severity,
        customColors,
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.error
    )
    val timeText = remember(report.checkedAtEpochMillis) {
        SimpleDateFormat("MMM dd, HH:mm", Locale.US).format(Date(report.checkedAtEpochMillis))
    }

    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_app_update_card")
    ) {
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
                    Icon(icon, contentDescription = null, tint = accent)
                    Spacer(Modifier.width(8.dp))
                    Text("App Version & Update Status", style = MaterialTheme.typography.titleMedium)
                }
                StatusPill(
                    text = if (isChecking) "Checking..." else report.severity.badgeLabel,
                    color = accent
                )
            }

            Text(
                text = report.statusHeadline,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
            )
            Text(
                text = report.statusDetail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))

            UpdateMetaRow(
                label = "Installed Version",
                value = "v${report.installedVersionName} (Build ${report.installedVersionCode})"
            )
            UpdateMetaRow(
                label = "Latest Release",
                value = buildString {
                    val vName = report.latestVersionName
                    val vCode = report.latestVersionCode
                    if (!vName.isNullOrBlank()) append(vName)
                    if (vCode != null) {
                        if (isNotEmpty()) append(" ")
                        append("(Build $vCode)")
                    }
                    if (isEmpty()) append("Not published yet")
                }
            )
            UpdateMetaRow(
                label = "Source & Checked",
                value = "${report.sourceLabel} • $timeText"
            )

            if (report.releaseNotes.isNotBlank()) {
                Text(
                    text = "Release Notes: ${report.releaseNotes}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Button(
                onClick = onCheckNow,
                enabled = !isChecking,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("check_app_update_button")
            ) {
                if (isChecking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Checking Latest Update...", textAlign = TextAlign.Center)
                } else {
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Check Latest Update", textAlign = TextAlign.Center)
                }
            }

            val url = report.downloadUrl
            if (!url.isNullOrBlank()) {
                OutlinedButton(
                    onClick = { AppUpdateChecker.openSafeHttpsUrl(context, url) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("open_update_link_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Open Release / Download", textAlign = TextAlign.Center)
                }
            }

            if (isSuperAdmin && onOpenReleaseEditor != null) {
                OutlinedButton(
                    onClick = onOpenReleaseEditor,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("manage_release_config_button")
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Publish Release Info (Super Admin)", textAlign = TextAlign.Center)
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
    isMandatory: Boolean = false
) {
    val context = LocalContext.current
    val customColors = LocalBillPulseColors.current
    val (accent, icon) = severityVisuals(
        report.severity,
        customColors,
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.error
    )

    AlertDialog(
        onDismissRequest = { if (!isMandatory) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = !isMandatory,
            dismissOnClickOutside = !isMandatory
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
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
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
                    value = buildString {
                        val vName = report.latestVersionName
                        val vCode = report.latestVersionCode
                        if (!vName.isNullOrBlank()) append(vName)
                        if (vCode != null) {
                            if (isNotEmpty()) append(" ")
                            append("(Build $vCode)")
                        }
                        if (isEmpty()) append("No release published")
                    }
                )
                if (report.minimumVersionCode > 0) {
                    UpdateMetaRow(
                        label = "Min Build",
                        value = "Build ${report.minimumVersionCode}"
                    )
                }
                UpdateMetaRow(label = "Source", value = report.sourceLabel)
                if (report.releaseNotes.isNotBlank()) {
                    Text(
                        text = "What's New",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = report.releaseNotes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            val url = report.downloadUrl
            if (!url.isNullOrBlank() &&
                (report.severity == AppUpdateSeverity.UPDATE_AVAILABLE || report.severity == AppUpdateSeverity.REQUIRED_UPDATE)
            ) {
                Button(
                    onClick = {
                        AppUpdateChecker.openSafeHttpsUrl(context, url)
                        if (!isMandatory) onDismiss()
                    },
                    modifier = Modifier.testTag("dialog_open_update_button")
                ) {
                    Text("Download Update")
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
        },
        dismissButton = {
            if (isMandatory) {
                TextButton(
                    onClick = onCheckNow,
                    enabled = !isChecking
                ) {
                    Text(if (isChecking) "Checking..." else "Re-Check")
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
        }
    )
}

@Composable
fun SuperAdminReleaseConfigDialog(
    currentConfig: AppConfig,
    onSave: (
        latestVersionCode: Int,
        latestVersionName: String,
        minimumVersionCode: Int,
        releaseNotes: String,
        releaseUrl: String,
        githubRepo: String
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var versionCodeText by remember(currentConfig.latestVersionCode) {
        mutableStateOf(
            if (currentConfig.latestVersionCode > 0) currentConfig.latestVersionCode.toString()
            else AppUpdateChecker.installedVersionCode().toString()
        )
    }
    var versionNameText by remember(currentConfig.latestVersionName) {
        mutableStateOf(
            currentConfig.latestVersionName.ifBlank { AppUpdateChecker.installedVersionName() }
        )
    }
    var minCodeText by remember(currentConfig.minimumVersionCode) {
        mutableStateOf(
            if (currentConfig.minimumVersionCode > 0) currentConfig.minimumVersionCode.toString() else "0"
        )
    }
    var githubRepoText by remember(currentConfig.githubRepo) {
        mutableStateOf(currentConfig.githubRepo)
    }
    var releaseUrlText by remember(currentConfig.releaseUrl) {
        mutableStateOf(currentConfig.releaseUrl)
    }
    var releaseNotesText by remember(currentConfig.releaseNotes) {
        mutableStateOf(currentConfig.releaseNotes)
    }

    val parsedCode = versionCodeText.trim().toIntOrNull()
    val parsedMinCode = minCodeText.trim().toIntOrNull()
    val repoValid = githubRepoText.isBlank() || AppUpdateChecker.isValidGitHubRepoSlug(githubRepoText)
    val urlValid = releaseUrlText.isBlank() || AppUpdateChecker.isValidHttpsUrl(releaseUrlText)
    val canSave = parsedCode != null && parsedCode >= 0 &&
        parsedMinCode != null && parsedMinCode >= 0 &&
        versionNameText.trim().isNotBlank() &&
        repoValid && urlValid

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
            Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        },
        title = { Text("Publish App Release Status") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 400.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Set latest release details so Super Admin, Admins, and Workers see live update status.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = versionNameText,
                    onValueChange = { if (it.length <= 40) versionNameText = it },
                    label = { Text("Latest Version Name (e.g. 1.0.2)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("release_version_name_input")
                )
                OutlinedTextField(
                    value = versionCodeText,
                    onValueChange = { if (it.length <= 7 && it.all(Char::isDigit)) versionCodeText = it },
                    label = { Text("Latest Build Code (integer)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("release_version_code_input")
                )
                OutlinedTextField(
                    value = minCodeText,
                    onValueChange = { if (it.length <= 7 && it.all(Char::isDigit)) minCodeText = it },
                    label = { Text("Minimum Required Build Code (0 = optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("release_min_code_input")
                )
                OutlinedTextField(
                    value = githubRepoText,
                    onValueChange = { if (it.length <= 120) githubRepoText = it },
                    label = { Text("GitHub Repo (optional owner/repo)") },
                    isError = !repoValid,
                    supportingText = if (!repoValid) {
                        { Text("Use owner/repo format, e.g. myorg/billpulse") }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("release_github_repo_input")
                )
                OutlinedTextField(
                    value = releaseUrlText,
                    onValueChange = { if (it.length <= 500) releaseUrlText = it },
                    label = { Text("Download / Release URL (https://...)") },
                    isError = !urlValid,
                    supportingText = if (!urlValid) {
                        { Text("URL must begin with https://") }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("release_url_input")
                )
                OutlinedTextField(
                    value = releaseNotesText,
                    onValueChange = { if (it.length <= 800) releaseNotesText = it },
                    label = { Text("Release Notes (What's New)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("release_notes_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        parsedCode ?: 0,
                        versionNameText.trim(),
                        parsedMinCode ?: 0,
                        releaseNotesText.trim(),
                        releaseUrlText.trim(),
                        githubRepoText.trim()
                    )
                    onDismiss()
                },
                enabled = canSave,
                modifier = Modifier.testTag("save_release_config_button")
            ) {
                Text("Publish")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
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

@Stable
class AppUpdateController(
    report: AppUpdateReport,
    private val triggerCheck: () -> Unit,
    private val openDialog: () -> Unit,
    private val closeDialog: () -> Unit
) {
    var report: AppUpdateReport by mutableStateOf(report)
        internal set
    var isChecking: Boolean by mutableStateOf(false)
        internal set
    var showDetailsDialog: Boolean by mutableStateOf(false)
        internal set

    fun checkNow() = triggerCheck()
    fun openDetails() = openDialog()
    fun dismissDetails() = closeDialog()
}

@Composable
fun rememberAppUpdateController(
    repository: BillPulseRepository,
    appConfig: AppConfig,
    autoPromptOnStartup: Boolean = false
): AppUpdateController {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var latestGithub by remember { mutableStateOf<GitHubReleaseSnapshot?>(null) }
    var latestCheckError by remember { mutableStateOf<String?>(null) }
    var lastCheckedMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var startupPromptedKey by remember { mutableStateOf<String?>(null) }
    var notificationPermissionRequested by remember { mutableStateOf(false) }

    val initialReport = remember {
        AppUpdateChecker.evaluateAppUpdateStatus(
            appConfig = appConfig,
            githubRelease = null,
            checkedAtEpochMillis = System.currentTimeMillis()
        )
    }

    lateinit var controller: AppUpdateController

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            AppUpdateNotificationHelper.notifyUpdateIfNeeded(
                context = context,
                report = controller.report,
                forceNotify = true
            )
        }
    }

    fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !notificationPermissionRequested &&
            !AppUpdateNotificationHelper.hasNotificationPermission(context)
        ) {
            notificationPermissionRequested = true
            try {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } catch (_: Throwable) {
                // Safe no-op in non-activity test hosts
            }
        }
    }

    fun maybeNotifyAndPrompt(evaluated: AppUpdateReport, forceOsNotify: Boolean = false) {
        val isUpdate = evaluated.severity == AppUpdateSeverity.UPDATE_AVAILABLE ||
            evaluated.severity == AppUpdateSeverity.REQUIRED_UPDATE
        if (!isUpdate) return

        // Always deliver a real Android system notification when a new release is detected
        if (AppUpdateNotificationHelper.hasNotificationPermission(context)) {
            AppUpdateNotificationHelper.notifyUpdateIfNeeded(
                context = context,
                report = evaluated,
                forceNotify = forceOsNotify
            )
        } else {
            requestNotificationPermissionIfNeeded()
        }

        if (autoPromptOnStartup) {
            val key = AppUpdateNotificationHelper.versionKey(evaluated)
            if (startupPromptedKey != key) {
                startupPromptedKey = key
                controller.showDetailsDialog = true
            }
        }
    }

    fun runCheck(
        showModalAfter: Boolean = false,
        allowStartupPrompt: Boolean = false,
        forceOsNotify: Boolean = false
    ) {
        if (controller.isChecking) return
        controller.isChecking = true
        if (showModalAfter) {
            controller.showDetailsDialog = true
        }
        scope.launch {
            val serverResult = repository.fetchAppConfigFromServer()
            val effectiveCfg = serverResult.getOrElse { appConfig }
            var ghRelease: GitHubReleaseSnapshot? = latestGithub
            var errMsg: String? = null

            val repoSlug = AppUpdateChecker.resolveEffectiveGitHubRepo(effectiveCfg)
            if (repoSlug.isNotBlank()) {
                val ghResult = AppUpdateChecker.fetchLatestGitHubRelease(repoSlug)
                ghResult.fold(
                    onSuccess = { snap -> ghRelease = snap },
                    onFailure = { err ->
                        // Only surface GitHub error if Firestore Cloud Release Config also has no version info
                        if (effectiveCfg.latestVersionCode <= 0 && effectiveCfg.latestVersionName.isBlank()) {
                            errMsg = err.localizedMessage ?: "Failed to query GitHub release."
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
                errorMessage = errMsg
            )
            controller.report = evaluated
            controller.isChecking = false
            if (allowStartupPrompt || forceOsNotify) {
                maybeNotifyAndPrompt(evaluated, forceOsNotify = forceOsNotify)
            }
        }
    }

    controller = remember {
        AppUpdateController(
            report = initialReport,
            triggerCheck = {
                runCheck(showModalAfter = false, allowStartupPrompt = true, forceOsNotify = true)
            },
            openDialog = {
                controller.showDetailsDialog = true
                runCheck(showModalAfter = false, allowStartupPrompt = false, forceOsNotify = false)
            },
            closeDialog = { controller.showDetailsDialog = false }
        )
    }

    // Create update notification channel eagerly & run automatic in-app update check on startup
    LaunchedEffect(Unit) {
        AppUpdateNotificationHelper.ensureChannel(context)
        if (autoPromptOnStartup) {
            runCheck(showModalAfter = false, allowStartupPrompt = true)
        }
    }

    // Re-check for new APK releases whenever app returns to foreground
    DisposableEffect(lifecycleOwner, autoPromptOnStartup) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && autoPromptOnStartup) {
                runCheck(showModalAfter = false, allowStartupPrompt = true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // React live when Super Admin publishes a new release in Firestore app_config/system
    LaunchedEffect(appConfig) {
        if (!controller.isChecking) {
            val evaluated = AppUpdateChecker.evaluateAppUpdateStatus(
                appConfig = appConfig,
                githubRelease = latestGithub,
                checkedAtEpochMillis = lastCheckedMillis,
                errorMessage = latestCheckError
            )
            controller.report = evaluated
            maybeNotifyAndPrompt(evaluated)
        }
    }

    LaunchedEffect(appConfig.githubRepo) {
        val repoSlug = AppUpdateChecker.resolveEffectiveGitHubRepo(appConfig)
        if (repoSlug.isNotBlank()) {
            runCheck(showModalAfter = false, allowStartupPrompt = autoPromptOnStartup)
        }
    }

    return controller
}
