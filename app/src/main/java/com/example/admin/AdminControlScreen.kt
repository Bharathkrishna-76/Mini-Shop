package com.example.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.firebase.AppConfig
import com.example.firebase.AuditLog
import com.example.firebase.Workspace
import com.example.theme.LocalBillPulseColors
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.responsiveHorizontalPadding
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminControlScreen(
    workspace: Workspace,
    appConfig: AppConfig,
    auditLogs: List<AuditLog>,
    onToggleWorkspaceMaintenance: (Boolean, String) -> Unit,
    onToggleGlobalKillSwitch: (Boolean, String) -> Unit,
    onRunDailyBackup: () -> Unit,
    isSuperAdmin: Boolean = true,
    onBack: (() -> Unit)? = null
) {
    val customColors = LocalBillPulseColors.current
    var maintenanceMessage by remember(workspace.maintenanceMessage) {
        mutableStateOf(workspace.maintenanceMessage)
    }
    var showGlobalKillConfirm by remember { mutableStateOf(false) }
    var auditQuery by remember { mutableStateOf("") }
    val timeFormatter = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.US) }

    val filteredLogs = remember(auditLogs, auditQuery) {
        val q = auditQuery.trim().lowercase()
        if (q.isBlank()) auditLogs.take(40)
        else auditLogs.filter {
            it.action.lowercase().contains(q) ||
                it.details.lowercase().contains(q) ||
                it.actorName.lowercase().contains(q) ||
                it.actorRole.lowercase().contains(q)
        }.take(40)
    }

    if (showGlobalKillConfirm) {
        val nextEnabled = !appConfig.maintenanceMode
        AlertDialog(
            onDismissRequest = { showGlobalKillConfirm = false },
            icon = {
                Icon(
                    Icons.Filled.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text(if (nextEnabled) "Enable Global Kill-Switch?" else "Disable Global Kill-Switch?")
            },
            text = {
                Text(
                    if (nextEnabled) {
                        "This immediately locks all worker accounts into maintenance mode across the platform until disabled."
                    } else {
                        "This restores normal access for all authorized accounts."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showGlobalKillConfirm = false
                        onToggleGlobalKillSwitch(nextEnabled, maintenanceMessage)
                    },
                    colors = if (nextEnabled) {
                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                    modifier = Modifier.testTag("confirm_global_killswitch_button")
                ) {
                    Text(if (nextEnabled) "Enable Kill-Switch" else "Restore Access")
                }
            },
            dismissButton = {
                TextButton(onClick = { showGlobalKillConfirm = false }) { Text("Cancel") }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        GradientHeader(
            title = "Admin Control & Audit",
            subtitle = "Kill-Switch, Backups & Activity Logs",
            badgeText = "GOVERNANCE",
            onBackClick = onBack
        )

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .imePadding()
        ) {
            val hPad = responsiveHorizontalPadding(maxWidth)
            LazyColumn(
                contentPadding = PaddingValues(horizontal = hPad, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        Icons.Filled.PowerSettingsNew,
                                        contentDescription = null,
                                        tint = if (workspace.maintenanceMode) MaterialTheme.colorScheme.error else customColors.success
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text("Remote Kill-Switch", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = if (workspace.maintenanceMode) "Workers blocked in maintenance mode" else "All shops operational",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Switch(
                                    checked = workspace.maintenanceMode,
                                    onCheckedChange = { enabled ->
                                        onToggleWorkspaceMaintenance(enabled, maintenanceMessage)
                                    },
                                    modifier = Modifier.testTag("workspace_killswitch_toggle")
                                )
                            }
                            OutlinedTextField(
                                value = maintenanceMessage,
                                onValueChange = { maintenanceMessage = it },
                                label = { Text("Maintenance Banner Message") },
                                maxLines = 2,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (isSuperAdmin) {
                                Button(
                                    onClick = { showGlobalKillConfirm = true },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (appConfig.maintenanceMode) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("global_killswitch_button")
                                ) {
                                    Text(
                                        text = if (appConfig.maintenanceMode) "Disable Global System Kill-Switch"
                                        else "Toggle Global System Kill-Switch",
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.Backup, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text("Daily Cloud Backup", style = MaterialTheme.typography.titleMedium)
                                        val lastText = workspace.lastBackupAt?.toDate()?.let { timeFormatter.format(it) } ?: "Not run yet"
                                        Text(
                                            text = "Last verified: $lastText",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                StatusPill(text = "Spark Plan", color = customColors.success)
                            }
                            Button(
                                onClick = onRunDailyBackup,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("run_backup_button")
                            ) {
                                Text("Verify & Log Daily Backup", textAlign = TextAlign.Center)
                            }
                        }
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Audit Logs & Activity Tracking", style = MaterialTheme.typography.titleMedium)
                        }
                        OutlinedTextField(
                            value = auditQuery,
                            onValueChange = { auditQuery = it },
                            label = { Text("Filter audit logs by action, actor, or details") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("audit_search_input")
                        )
                    }
                }

                if (filteredLogs.isEmpty()) {
                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = if (auditQuery.isBlank()) "No audit events recorded yet." else "No audit events match \"$auditQuery\".",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }

                items(filteredLogs, key = { it.id }) { log ->
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                StatusPill(text = log.action, color = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = log.createdAt?.toDate()?.let { timeFormatter.format(it) } ?: "Just now",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(log.details, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "By ${log.actorName} (${log.actorRole})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
