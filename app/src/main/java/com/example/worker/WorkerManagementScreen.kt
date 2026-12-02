package com.example.worker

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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.firebase.BillPulseRepository
import com.example.firebase.GmailVerificationResult
import com.example.firebase.GmailValidator
import com.example.firebase.Shop
import com.example.firebase.ShopStatus
import com.example.firebase.Worker
import com.example.firebase.WorkerStatus
import com.example.theme.LocalBillPulseColors
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.Formatters
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.WorkerAvatar
import com.example.ui.components.responsiveHorizontalPadding

private enum class WorkerFilterMode {
    ALL,
    ACTIVE,
    DELETE_REQUESTS
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkerManagementScreen(
    workers: List<Worker>,
    shops: List<Shop>,
    onAddWorker: (Shop, name: String, email: String, mobile: String, employeeId: String, pin: String, joiningDate: String) -> Unit,
    onUpdateWorker: (Worker, Shop, name: String, email: String, mobile: String) -> Unit,
    onResetPin: (Worker, newPin: String) -> Unit,
    onToggleStatus: (Worker) -> Unit,
    blockedEmails: Set<String> = emptySet(),
    onRequestDeleteWorker: (Worker, String) -> Unit = { _, _ -> },
    onCancelDeleteRequest: (Worker) -> Unit = {},
    onDeleteWorker: (Worker) -> Unit = {},
    onBack: (() -> Unit)? = null
) {
    var showWorkerDialog by remember { mutableStateOf(false) }
    var editingWorker by remember { mutableStateOf<Worker?>(null) }
    var resetPinTarget by remember { mutableStateOf<Worker?>(null) }
    var requestDeleteTarget by remember { mutableStateOf<Worker?>(null) }
    var deleteConfirmTarget by remember { mutableStateOf<Worker?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf(WorkerFilterMode.ALL) }
    val customColors = LocalBillPulseColors.current

    val deleteRequestsCount = remember(workers) { workers.count { it.deleteRequested } }

    val filteredWorkers = remember(workers, searchQuery, filterMode) {
        val q = searchQuery.trim().lowercase()
        workers.filter { w ->
            val modeMatch = when (filterMode) {
                WorkerFilterMode.ALL -> true
                WorkerFilterMode.ACTIVE -> w.statusEnum() == WorkerStatus.ACTIVE
                WorkerFilterMode.DELETE_REQUESTS -> w.deleteRequested
            }
            val queryMatch = q.isBlank() ||
                w.name.lowercase().contains(q) ||
                w.email.lowercase().contains(q) ||
                w.employeeId.lowercase().contains(q) ||
                w.shopName.lowercase().contains(q)
            modeMatch && queryMatch
        }
    }

    if (showWorkerDialog) {
        val existingWorkerEmails = workers
            .filter { it.id != editingWorker?.id }
            .map { GmailValidator.normalize(it.email) }
            .toSet()
        WorkerFormDialog(
            initialWorker = editingWorker,
            shops = shops,
            existingWorkerEmails = existingWorkerEmails,
            blockedEmails = blockedEmails,
            onDismiss = {
                showWorkerDialog = false
                editingWorker = null
            },
            onCreate = { shop, name, email, mobile, empId, pin, joinDate ->
                onAddWorker(shop, name, email, mobile, empId, pin, joinDate)
                showWorkerDialog = false
                editingWorker = null
            },
            onUpdate = { worker, shop, name, email, mobile ->
                onUpdateWorker(worker, shop, name, email, mobile)
                showWorkerDialog = false
                editingWorker = null
            }
        )
    }

    resetPinTarget?.let { target ->
        ResetPinDialog(
            worker = target,
            onDismiss = { resetPinTarget = null },
            onConfirm = { newPin ->
                onResetPin(target, newPin)
                resetPinTarget = null
            }
        )
    }

    requestDeleteTarget?.let { target ->
        var reason by remember(target.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { requestDeleteTarget = null },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            ),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            icon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = customColors.warning) },
            title = { Text("Request Worker Deletion") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Flag ${target.name} (${target.email}) for removal review.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Reason for Removal *") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth().testTag("worker_delete_reason_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRequestDeleteWorker(target, reason.trim())
                        requestDeleteTarget = null
                    },
                    enabled = reason.trim().length >= 3,
                    modifier = Modifier.testTag("confirm_request_delete_worker_button")
                ) {
                    Text("Submit Request")
                }
            },
            dismissButton = {
                TextButton(onClick = { requestDeleteTarget = null }) { Text("Cancel") }
            }
        )
    }

    deleteConfirmTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteConfirmTarget = null },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            ),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            icon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Delete Worker") },
            text = {
                Text(
                    "Remove ${target.name} (${target.email}) from ${target.shopName}? They will immediately lose billing & login access."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteWorker(target)
                        deleteConfirmTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_worker_button")
                ) {
                    Text("Delete Worker")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmTarget = null }) { Text("Cancel") }
            }
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingWorker = null
                    showWorkerDialog = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_worker_fab")
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Add Worker")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            GradientHeader(
                title = "Worker Directory",
                subtitle = "${workers.count { it.statusEnum() == WorkerStatus.ACTIVE }} active staff across ${shops.size} shops",
                badgeText = "STAFF",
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
                Column(modifier = Modifier.fillMaxSize()) {
                    if (workers.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = hPad, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                label = { Text("Search worker by name, Gmail, ID, or shop") },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("worker_search_input")
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = filterMode == WorkerFilterMode.ALL,
                                    onClick = { filterMode = WorkerFilterMode.ALL },
                                    label = { Text("All (${workers.size})") },
                                    modifier = Modifier.testTag("worker_filter_all")
                                )
                                FilterChip(
                                    selected = filterMode == WorkerFilterMode.ACTIVE,
                                    onClick = { filterMode = WorkerFilterMode.ACTIVE },
                                    label = { Text("Active (${workers.count { it.statusEnum() == WorkerStatus.ACTIVE }})") },
                                    modifier = Modifier.testTag("worker_filter_active")
                                )
                                FilterChip(
                                    selected = filterMode == WorkerFilterMode.DELETE_REQUESTS,
                                    onClick = { filterMode = WorkerFilterMode.DELETE_REQUESTS },
                                    label = { Text("Delete Requests ($deleteRequestsCount)") },
                                    modifier = Modifier.testTag("worker_filter_delete_requests")
                                )
                            }
                        }
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(start = hPad, end = hPad, top = 8.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) {
                        if (shops.isEmpty()) {
                            item {
                                EmptyStateBanner(
                                    title = "Create a Shop First",
                                    subtitle = "Add at least one shop branch before assigning workers and 4-digit PINs."
                                )
                            }
                        } else if (workers.isEmpty()) {
                            item {
                                EmptyStateBanner(
                                    title = "No Workers Assigned",
                                    subtitle = "Tap + to onboard a worker with their verified @gmail.com ID, shop assignment, and 4-digit PIN."
                                )
                            }
                        } else if (filteredWorkers.isEmpty()) {
                            item {
                                EmptyStateBanner(
                                    title = "No Matching Workers",
                                    subtitle = "Try clearing your search or status filter."
                                )
                            }
                        }

                        items(filteredWorkers, key = { it.id }) { worker ->
                            val isActive = worker.statusEnum() == WorkerStatus.ACTIVE
                            GlassCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("worker_card_${worker.id}")
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f, fill = false)
                                        ) {
                                            WorkerAvatar(
                                                name = worker.name,
                                                photoUrl = worker.photoUrl,
                                                photoBase64 = worker.photoBase64,
                                                sizeDp = 50
                                            )
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                                Text(
                                                    text = worker.name,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${worker.employeeId} • ${worker.shopName}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = worker.email,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        StatusPill(
                                            text = worker.statusEnum().label,
                                            color = if (isActive) customColors.success else MaterialTheme.colorScheme.error
                                        )
                                    }

                                    if (worker.deleteRequested) {
                                        Spacer(Modifier.height(6.dp))
                                        StatusPill(
                                            text = "Delete Requested",
                                            color = customColors.warning
                                        )
                                        if (worker.deleteRequestReason.isNotBlank()) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = "Reason: ${worker.deleteRequestReason}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = customColors.warning
                                            )
                                        }
                                    }

                                    Spacer(Modifier.height(12.dp))

                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column {
                                            Text(
                                                text = "Sales: ${Formatters.currency(worker.totalSales)}",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = if (worker.firstLoginDone) "Verified • TPIN ${worker.pin}" else "Pending 1st login • TPIN ${worker.pin}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = { resetPinTarget = worker },
                                                modifier = Modifier.testTag("reset_pin_${worker.id}")
                                            ) {
                                                Icon(Icons.Filled.LockReset, contentDescription = "Reset PIN")
                                            }
                                            Switch(
                                                checked = isActive,
                                                onCheckedChange = { onToggleStatus(worker) },
                                                modifier = Modifier.testTag("toggle_worker_${worker.id}")
                                            )
                                        }
                                    }

                                    Spacer(Modifier.height(8.dp))
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
                                    Spacer(Modifier.height(8.dp))

                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                editingWorker = worker
                                                showWorkerDialog = true
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("edit_worker_${worker.id}")
                                        ) {
                                            Icon(Icons.Filled.Edit, contentDescription = "Edit Worker", modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Edit")
                                        }
                                        if (worker.deleteRequested) {
                                            OutlinedButton(
                                                onClick = { onCancelDeleteRequest(worker) },
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("cancel_delete_worker_${worker.id}")
                                            ) {
                                                Icon(Icons.Filled.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Cancel Request")
                                            }
                                        } else {
                                            OutlinedButton(
                                                onClick = { requestDeleteTarget = worker },
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("request_delete_worker_${worker.id}")
                                            ) {
                                                Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Request Delete")
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = { deleteConfirmTarget = worker },
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = MaterialTheme.colorScheme.error
                                            ),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("delete_worker_${worker.id}")
                                        ) {
                                            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Delete")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkerFormDialog(
    initialWorker: Worker?,
    shops: List<Shop>,
    existingWorkerEmails: Set<String>,
    blockedEmails: Set<String>,
    onDismiss: () -> Unit,
    onCreate: (Shop, String, String, String, String, String, String) -> Unit,
    onUpdate: (Worker, Shop, String, String, String) -> Unit
) {
    val customColors = LocalBillPulseColors.current
    var selectedShop by remember {
        mutableStateOf(
            shops.firstOrNull { it.id == initialWorker?.shopId } ?: shops.firstOrNull()
        )
    }
    var shopExpanded by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(initialWorker?.name ?: "") }
    var email by remember { mutableStateOf(initialWorker?.email ?: "") }
    var mobile by remember { mutableStateOf(initialWorker?.mobile ?: "") }
    var empId by remember { mutableStateOf(initialWorker?.employeeId ?: "EMP-${(100..999).random()}") }
    var pin by remember { mutableStateOf(initialWorker?.pin ?: "") }
    var joiningDate by remember { mutableStateOf(initialWorker?.joiningDate ?: BillPulseRepository.todayString()) }

    val isCreate = initialWorker == null
    val emailVerification = remember(email, existingWorkerEmails, blockedEmails) {
        GmailValidator.verifyWhileTyping(
            rawInput = email,
            existingEmails = existingWorkerEmails,
            duplicateLabel = "A worker with this Gmail ID is already invited.",
            blockedEmails = blockedEmails,
            blockedLabel = "Admin or Super Admin Gmail cannot be assigned to a worker."
        )
    }
    val pinValid = !isCreate || pin.matches(Regex("^[0-9]{4}$"))
    val formValid = selectedShop != null &&
        name.trim().length >= 2 &&
        emailVerification.isValid &&
        mobile.trim().length >= 5 &&
        (!isCreate || empId.trim().length >= 2) &&
        pinValid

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
        title = { Text(if (isCreate) "Add Worker" else "Edit Worker") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (shops.isEmpty()) {
                    Text(
                        text = "No shops available yet. Please create at least one shop branch before onboarding a worker.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                ExposedDropdownMenuBox(
                    expanded = shopExpanded,
                    onExpandedChange = { if (shops.isNotEmpty()) shopExpanded = it }
                ) {
                    val selectedShopLabel = selectedShop?.let { s ->
                        if (s.statusEnum() == ShopStatus.INACTIVE) "${s.shopName} (Inactive)" else s.shopName
                    } ?: "Select Shop"
                    OutlinedTextField(
                        value = selectedShopLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Assigned Shop") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = shopExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .testTag("worker_shop_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = shopExpanded,
                        onDismissRequest = { shopExpanded = false }
                    ) {
                        shops.forEach { shop ->
                            val label = if (shop.statusEnum() == ShopStatus.INACTIVE) {
                                "${shop.shopName} (Inactive)"
                            } else {
                                shop.shopName
                            }
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    selectedShop = shop
                                    shopExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Full Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("worker_name_input")
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Verified Worker Gmail (@gmail.com)") },
                    trailingIcon = {
                        when (emailVerification) {
                            is GmailVerificationResult.Valid -> Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Gmail verified",
                                tint = customColors.success
                            )
                            is GmailVerificationResult.Empty -> null
                            else -> Icon(
                                imageVector = Icons.Filled.Error,
                                contentDescription = "Invalid Gmail",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    },
                    supportingText = {
                        Text(
                            text = emailVerification.message,
                            color = when (emailVerification) {
                                is GmailVerificationResult.Valid -> customColors.success
                                is GmailVerificationResult.Empty -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.error
                            },
                            modifier = Modifier.testTag("worker_email_verification_status")
                        )
                    },
                    isError = emailVerification.isError,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth().testTag("worker_email_input")
                )
                OutlinedTextField(
                    value = mobile,
                    onValueChange = { mobile = it },
                    label = { Text("Mobile Number") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth().testTag("worker_mobile_input")
                )
                if (isCreate) {
                    OutlinedTextField(
                        value = empId,
                        onValueChange = { empId = it },
                        label = { Text("Employee ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("worker_empid_input")
                    )
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { input ->
                            if (input.length <= 4 && input.all { it.isDigit() }) pin = input
                        },
                        label = { Text("4-Digit TPIN (Required)") },
                        singleLine = true,
                        isError = pin.isNotEmpty() && pin.length != 4,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth().testTag("worker_pin_input")
                    )
                    OutlinedTextField(
                        value = joiningDate,
                        onValueChange = { joiningDate = it },
                        label = { Text("Joining Date (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val shop = selectedShop ?: return@Button
                    val cleanEmail = emailVerification.normalizedEmail
                    if (isCreate) {
                        onCreate(shop, name, cleanEmail, mobile, empId, pin, joiningDate)
                    } else {
                        onUpdate(initialWorker!!, shop, name, cleanEmail, mobile)
                    }
                },
                enabled = formValid,
                modifier = Modifier.testTag("save_worker_button")
            ) {
                Text(if (isCreate) "Add Worker" else "Save Changes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ResetPinDialog(
    worker: Worker,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var newPin by remember { mutableStateOf("") }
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
        icon = { Icon(Icons.Filled.Pin, contentDescription = null) },
        title = { Text("Reset 4-Digit PIN") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Enter a new 4-digit PIN for ${worker.name}.")
                OutlinedTextField(
                    value = newPin,
                    onValueChange = { input ->
                        if (input.length <= 4 && input.all { it.isDigit() }) newPin = input
                    },
                    label = { Text("New 4-Digit PIN") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth().testTag("reset_pin_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(newPin) },
                enabled = newPin.length == 4,
                modifier = Modifier.testTag("confirm_reset_pin_button")
            ) {
                Text("Reset PIN")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
