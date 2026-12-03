package com.example.share

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import com.example.theme.LocalBillPulseColors
import com.example.ui.components.GlassCard
import com.example.ui.components.StatusPill
import kotlinx.coroutines.launch

/**
 * Admin-only card for inviting teammates and sharing the BillPulse APK file directly.
 * Never rendered for Worker accounts.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InviteShareApkCard(
    businessName: String,
    downloadUrl: String?,
    onOpenInviteDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val customColors = LocalBillPulseColors.current

    GlassCard(
        onClick = onOpenInviteDialog,
        modifier = modifier
            .fillMaxWidth()
            .testTag("admin_invite_share_apk_card")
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
                    Icon(
                        imageVector = Icons.Filled.PersonAdd,
                        contentDescription = "Invite and Share APK",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("Invite & Share APK", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Share BillPulse v${BuildConfig.VERSION_NAME} APK & team invite",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                StatusPill(text = "ADMIN ONLY", color = customColors.success)
            }

            Text(
                text = "Send the BillPulse APK file or onboarding invite link directly to your authorized staff for ${businessName.ifBlank { "your workspace" }}.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = onOpenInviteDialog,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("open_invite_share_apk_button")
            ) {
                Icon(Icons.Filled.Share, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (!downloadUrl.isNullOrBlank()) "Invite & Share APK / Link" else "Invite & Share APK",
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InviteShareApkDialog(
    businessName: String,
    downloadUrl: String?,
    allowAdminInviteRole: Boolean = false,
    initialInviteeName: String = "",
    initialInviteeEmail: String = "",
    initialRoleLabel: String = "Worker",
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val customColors = LocalBillPulseColors.current
    val scope = rememberCoroutineScope()

    var inviteeName by remember(initialInviteeName) { mutableStateOf(initialInviteeName) }
    var inviteeEmail by remember(initialInviteeEmail) { mutableStateOf(initialInviteeEmail) }
    var roleLabel by remember(initialRoleLabel) { mutableStateOf(initialRoleLabel) }
    var isPreparingApk by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    val invitePreview = remember(businessName, inviteeName, inviteeEmail, roleLabel, downloadUrl) {
        ApkShareHelper.buildInviteMessage(
            businessName = businessName,
            inviteeName = inviteeName,
            inviteeEmail = inviteeEmail,
            roleLabel = roleLabel,
            downloadUrl = downloadUrl
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        ),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 540.dp)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        icon = {
            Icon(
                imageVector = Icons.Filled.Android,
                contentDescription = "Share BillPulse APK",
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "Invite & Share BillPulse APK",
                modifier = Modifier.testTag("invite_share_apk_dialog_title")
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Installed APK: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                if (allowAdminInviteRole) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf("Worker", "Admin").forEach { role ->
                            FilterChip(
                                selected = roleLabel == role,
                                onClick = { roleLabel = role },
                                label = { Text("Invite $role") },
                                modifier = Modifier.testTag("invite_role_$role")
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = inviteeName,
                    onValueChange = { if (it.length <= 60) inviteeName = it },
                    label = { Text("Staff / Recipient Name (Optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("invite_name_input")
                )

                OutlinedTextField(
                    value = inviteeEmail,
                    onValueChange = { if (it.length <= 120) inviteeEmail = it.trim() },
                    label = { Text("Authorized Gmail ID (Optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("invite_email_input")
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))

                Text("Invite Preview", style = MaterialTheme.typography.labelLarge)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = invitePreview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .padding(12.dp)
                            .testTag("invite_preview_text")
                    )
                }

                Button(
                    onClick = {
                        if (isPreparingApk) return@Button
                        isPreparingApk = true
                        statusMessage = null
                        statusIsError = false
                        scope.launch {
                            val result = ApkShareHelper.shareInstalledApk(context, invitePreview)
                            isPreparingApk = false
                            result.fold(
                                onSuccess = { msg ->
                                    statusMessage = msg
                                    statusIsError = false
                                },
                                onFailure = { err ->
                                    statusMessage = err.localizedMessage ?: "Failed to share APK file."
                                    statusIsError = true
                                }
                            )
                        }
                    },
                    enabled = !isPreparingApk,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("share_apk_file_button")
                ) {
                    if (isPreparingApk) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Preparing APK...")
                    } else {
                        Icon(Icons.Filled.Android, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Share APK File", textAlign = TextAlign.Center)
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val ok = ApkShareHelper.shareInviteMessage(context, invitePreview)
                            statusMessage = if (ok) "Opening share sheet for invite..." else "No share app found."
                            statusIsError = !ok
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("share_invite_text_button")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share Invite", textAlign = TextAlign.Center)
                    }

                    OutlinedButton(
                        onClick = {
                            val ok = ApkShareHelper.copyInviteToClipboard(context, invitePreview)
                            statusMessage = if (ok) "Invite copied to clipboard." else "Unable to copy invite."
                            statusIsError = !ok
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("copy_invite_button")
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy Invite", textAlign = TextAlign.Center)
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Text(
                        text = statusMessage!!,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = if (statusIsError) MaterialTheme.colorScheme.error else customColors.success,
                        modifier = Modifier.testTag("invite_share_status")
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}
