package com.example.admin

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.ui.components.GlassCard
import com.example.ui.components.StatusPill
import kotlinx.coroutines.delay

/**
 * Pure validation helper for the Parental Control / Accidental Deletion Guard.
 */
object DataResetParentalGuard {
    const val CONFIRM_PHRASE = "RESET DATA"

    data class Challenge(val left: Int, val right: Int) {
        val expectedAnswer: Int get() = left + right
        val prompt: String get() = "$left + $right = ?"
    }

    fun generateChallenge(seed: Long = System.currentTimeMillis()): Challenge {
        val left = 11 + ((seed / 7L).toInt().and(0x7fffffff) % 18)
        val right = 6 + ((seed / 13L).toInt().and(0x7fffffff) % 14)
        return Challenge(left = left, right = right)
    }

    fun isVerificationSatisfied(
        hasSelectedScope: Boolean,
        challenge: Challenge,
        answerInput: String,
        phraseInput: String,
        countdownSecondsRemaining: Int
    ): Boolean {
        if (!hasSelectedScope) return false
        if (countdownSecondsRemaining > 0) return false
        val parsed = answerInput.trim().toIntOrNull() ?: return false
        if (parsed != challenge.expectedAnswer) return false
        return phraseInput.trim().equals(CONFIRM_PHRASE, ignoreCase = false)
    }
}

data class DataResetSelection(
    val clearSales: Boolean = true,
    val clearAuditLogs: Boolean = false,
    val resetWorkerTotals: Boolean = true,
    val clearArchivedCatalog: Boolean = false
) {
    val hasAnySelected: Boolean
        get() = clearSales || clearAuditLogs || resetWorkerTotals || clearArchivedCatalog
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminDataResetCard(
    onOpenResetDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("admin_data_reset_card")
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
                        imageVector = Icons.Filled.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("Workspace Data Reset", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Protected by Parental Control & Accidental Deletion Lock",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                StatusPill(text = "Parental Lock", color = MaterialTheme.colorScheme.error)
            }

            Text(
                text = "Safely clear workspace sales history, activity logs, worker sales counters, or archived catalog entries. Requires solving a verification challenge, typing RESET DATA, and waiting out the safety lock.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedButton(
                onClick = onOpenResetDialog,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("open_data_reset_button")
            ) {
                Icon(Icons.Filled.DeleteForever, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Open Data Reset (Parental Guard)", textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun DataResetParentalDialog(
    onConfirmReset: (DataResetSelection) -> Unit,
    onDismiss: () -> Unit,
    initialChallenge: DataResetParentalGuard.Challenge = remember { DataResetParentalGuard.generateChallenge() },
    initialCountdownSeconds: Int = 3
) {
    var clearSales by remember { mutableStateOf(true) }
    var resetWorkerTotals by remember { mutableStateOf(true) }
    var clearAuditLogs by remember { mutableStateOf(false) }
    var clearArchivedCatalog by remember { mutableStateOf(false) }

    var answerInput by remember { mutableStateOf("") }
    var phraseInput by remember { mutableStateOf("") }
    var secondsLeft by remember { mutableIntStateOf(initialCountdownSeconds.coerceAtLeast(0)) }

    val selection = DataResetSelection(
        clearSales = clearSales,
        clearAuditLogs = clearAuditLogs,
        resetWorkerTotals = resetWorkerTotals,
        clearArchivedCatalog = clearArchivedCatalog
    )

    val challengeAnswerOk = answerInput.trim().toIntOrNull() == initialChallenge.expectedAnswer
    val phraseOk = phraseInput.trim() == DataResetParentalGuard.CONFIRM_PHRASE

    // Start safety countdown only once both parental checks pass
    LaunchedEffect(challengeAnswerOk, phraseOk, selection.hasAnySelected) {
        if (challengeAnswerOk && phraseOk && selection.hasAnySelected) {
            var remaining = initialCountdownSeconds.coerceAtLeast(0)
            secondsLeft = remaining
            while (remaining > 0) {
                delay(1000L)
                remaining -= 1
                secondsLeft = remaining
            }
        } else {
            secondsLeft = initialCountdownSeconds.coerceAtLeast(0)
        }
    }

    val canConfirm = DataResetParentalGuard.isVerificationSatisfied(
        hasSelectedScope = selection.hasAnySelected,
        challenge = initialChallenge,
        answerInput = answerInput,
        phraseInput = phraseInput,
        countdownSecondsRemaining = secondsLeft
    )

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
                imageVector = Icons.Filled.Warning,
                contentDescription = "Parental control warning",
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(
                text = "Parental Control • Data Reset",
                modifier = Modifier.testTag("data_reset_dialog_title")
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Accidental deletion guard is active. Selected records will be permanently erased from your workspace.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                Text("1. Choose Data to Reset", style = MaterialTheme.typography.titleSmall)

                ResetScopeCheckboxRow(
                    label = "Clear Sales History & Bills",
                    subtitle = "Removes all recorded bills from your workspace ledger",
                    checked = clearSales,
                    onCheckedChange = { clearSales = it },
                    tag = "reset_scope_sales"
                )
                ResetScopeCheckboxRow(
                    label = "Reset Worker Sales Counters to ₹0",
                    subtitle = "Resets cumulative sales totals for workers in your workspace",
                    checked = resetWorkerTotals,
                    onCheckedChange = { resetWorkerTotals = it },
                    tag = "reset_scope_worker_totals"
                )
                ResetScopeCheckboxRow(
                    label = "Clear Activity Audit Logs",
                    subtitle = "Clears previous workspace audit trail history",
                    checked = clearAuditLogs,
                    onCheckedChange = { clearAuditLogs = it },
                    tag = "reset_scope_audit_logs"
                )
                ResetScopeCheckboxRow(
                    label = "Purge Archived Catalog Items",
                    subtitle = "Permanently removes soft-deleted (inactive) catalog items",
                    checked = clearArchivedCatalog,
                    onCheckedChange = { clearArchivedCatalog = it },
                    tag = "reset_scope_archived_catalog"
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))

                Text("2. Parental Control Verification", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = answerInput,
                    onValueChange = { input ->
                        if (input.length <= 4 && input.all(Char::isDigit)) answerInput = input
                    },
                    label = { Text("Solve to unlock: ${initialChallenge.prompt}") },
                    isError = answerInput.isNotEmpty() && !challengeAnswerOk,
                    supportingText = {
                        Text(
                            text = if (challengeAnswerOk) "Challenge verified" else "Enter the sum to prove adult/admin intent",
                            color = if (challengeAnswerOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("data_reset_math_input")
                )

                OutlinedTextField(
                    value = phraseInput,
                    onValueChange = { if (it.length <= 16) phraseInput = it.uppercase() },
                    label = { Text("Type ${DataResetParentalGuard.CONFIRM_PHRASE} to confirm") },
                    isError = phraseInput.isNotEmpty() && !phraseOk,
                    supportingText = {
                        Text(
                            text = when {
                                phraseOk && challengeAnswerOk && secondsLeft > 0 -> "Safety lock unlocking in ${secondsLeft}s..."
                                phraseOk -> "Confirmation phrase matched"
                                else -> "Exact uppercase phrase required: ${DataResetParentalGuard.CONFIRM_PHRASE}"
                            }
                        )
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("data_reset_phrase_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirmReset(selection)
                    onDismiss()
                },
                enabled = canConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("confirm_data_reset_button")
            ) {
                Text(
                    text = if (challengeAnswerOk && phraseOk && secondsLeft > 0) {
                        "Wait ${secondsLeft}s..."
                    } else {
                        "Confirm Reset"
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun ResetScopeCheckboxRow(
    label: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
        Spacer(Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
