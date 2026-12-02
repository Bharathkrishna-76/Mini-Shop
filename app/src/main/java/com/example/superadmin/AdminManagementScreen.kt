package com.example.superadmin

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
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.SupervisorAccount
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.firebase.AdminAccount
import com.example.firebase.AdminStatus
import com.example.firebase.BillPulseRepository
import com.example.firebase.SaleRecord
import com.example.firebase.Shop
import com.example.firebase.Worker
import com.example.firebase.Workspace
import com.example.theme.LocalBillPulseColors
import com.example.theme.MonoFontFamily
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.Formatters
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.responsiveHorizontalPadding

private enum class AdminFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    INACTIVE("Inactive")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminManagementScreen(
    admins: List<AdminAccount>,
    workspaces: List<Workspace>,
    shops: List<Shop>,
    workers: List<Worker>,
    sales: List<SaleRecord>,
    onAddAdmin: (name: String, email: String, businessName: String, mobile: String) -> Unit,
    onUpdateAdmin: (admin: AdminAccount, name: String, email: String, businessName: String, mobile: String) -> Unit,
    onToggleStatus: (AdminAccount) -> Unit,
    onBack: (() -> Unit)? = null
) {
    val customColors = LocalBillPulseColors.current
    var searchQuery by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(AdminFilter.ALL) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingAdmin by remember { mutableStateOf<AdminAccount?>(null) }

    val activeCount = remember(admins) { admins.count { it.statusEnum() == AdminStatus.ACTIVE } }

    val filteredAdmins = remember(admins, searchQuery, filter) {
        val q = searchQuery.trim().lowercase()
        admins.filter { admin ->
            val matchesFilter = when (filter) {
                AdminFilter.ALL -> true
                AdminFilter.ACTIVE -> admin.statusEnum() == AdminStatus.ACTIVE
                AdminFilter.INACTIVE -> admin.statusEnum() == AdminStatus.INACTIVE
            }
            val matchesQuery = q.isBlank() ||
                admin.name.lowercase().contains(q) ||
                admin.email.lowercase().contains(q) ||
                admin.businessName.lowercase().contains(q) ||
                admin.mobile.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    if (showAddDialog) {
        AddOrEditAdminDialog(
            initial = null,
            onDismiss = { showAddDialog = false },
            onSave = { name, email, businessName, mobile ->
                onAddAdmin(name, email, businessName, mobile)
                showAddDialog = false
            }
        )
    }

    editingAdmin?.let { target ->
        AddOrEditAdminDialog(
            initial = target,
            onDismiss = { editingAdmin = null },
            onSave = { name, email, businessName, mobile ->
                onUpdateAdmin(target, name, email, businessName, mobile)
                editingAdmin = null
            }
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = "Add Admin") },
                text = { Text("Add Admin") },
                modifier = Modifier.testTag("add_admin_fab")
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            GradientHeader(
                title = "Admin Directory",
                subtitle = "${admins.size} Authorized Admins ($activeCount active)",
                badgeText = "SUPER ADMIN",
                onBackClick = onBack
            )

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            ) {
                val hPad = responsiveHorizontalPadding(maxWidth)
                LazyColumn(
                    contentPadding = PaddingValues(start = hPad, end = hPad, top = 16.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("admin_management_list")
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SupervisorAccount,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Single Super Admin: ${BillPulseRepository.SUPER_ADMIN_EMAIL}",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = "Authorized Admins sign in with Google, launch their workspace, and manage Shops & Workers.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                label = { Text("Search admins by name, email, or business") },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("admin_search_input")
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                AdminFilter.entries.forEach { f ->
                                    FilterChip(
                                        selected = filter == f,
                                        onClick = { filter = f },
                                        label = { Text(f.label) },
                                        modifier = Modifier.testTag("admin_filter_${f.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }

                    if (filteredAdmins.isEmpty()) {
                        item {
                            EmptyStateBanner(
                                title = "No Admins Found",
                                subtitle = if (searchQuery.isBlank()) {
                                    "Tap 'Add Admin' to authorize an Admin account for shops and worker management."
                                } else {
                                    "Try clearing your search or switching filter chips."
                                }
                            )
                        }
                    } else {
                        items(filteredAdmins, key = { it.id }) { admin ->
                            val resolvedUid = admin.adminUid.ifBlank {
                                workspaces.firstOrNull { it.ownerEmail.equals(admin.email, ignoreCase = true) }?.ownerId.orEmpty()
                            }
                            val adminShops = remember(shops, resolvedUid) {
                                if (resolvedUid.isBlank()) emptyList() else shops.filter { it.ownerId == resolvedUid }
                            }
                            val adminWorkers = remember(workers, resolvedUid) {
                                if (resolvedUid.isBlank()) emptyList() else workers.filter { it.ownerId == resolvedUid }
                            }
                            val adminRevenue = remember(sales, resolvedUid) {
                                if (resolvedUid.isBlank()) 0.0
                                else sales.filter { it.sale.ownerId == resolvedUid }.sumOf { it.sale.amount }
                            }
                            val isActive = admin.statusEnum() == AdminStatus.ACTIVE

                            GlassCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("admin_card_${admin.id}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f, fill = false)) {
                                            Text(admin.name, style = MaterialTheme.typography.titleMedium)
                                            Spacer(Modifier.height(2.dp))
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    Icons.Filled.Business,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    text = admin.businessName,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        StatusPill(
                                            text = admin.statusEnum().label,
                                            color = if (isActive) customColors.success else MaterialTheme.colorScheme.error
                                        )
                                    }

                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Filled.Email,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = admin.email,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Filled.Phone,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = admin.mobile,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.Storefront, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("${adminShops.size} Shops", style = MaterialTheme.typography.labelMedium)
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("${adminWorkers.size} Workers", style = MaterialTheme.typography.labelMedium)
                                        }
                                        Text(
                                            text = if (resolvedUid.isBlank()) "Pending Sign-In"
                                            else "Sales ${Formatters.compactCurrency(adminRevenue)}",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontFamily = MonoFontFamily,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = if (resolvedUid.isBlank()) customColors.warning else customColors.success
                                        )
                                    }

                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { editingAdmin = admin },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .heightIn(min = 42.dp)
                                                .testTag("edit_admin_${admin.id}")
                                        ) {
                                            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Edit")
                                        }
                                        OutlinedButton(
                                            onClick = { onToggleStatus(admin) },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .heightIn(min = 42.dp)
                                                .testTag("toggle_admin_${admin.id}")
                                        ) {
                                            Text(if (isActive) "Deactivate" else "Activate")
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

@Composable
private fun AddOrEditAdminDialog(
    initial: AdminAccount?,
    onDismiss: () -> Unit,
    onSave: (name: String, email: String, businessName: String, mobile: String) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var email by remember { mutableStateOf(initial?.email.orEmpty()) }
    var businessName by remember { mutableStateOf(initial?.businessName.orEmpty()) }
    var mobile by remember { mutableStateOf(initial?.mobile.orEmpty()) }

    val trimmedEmail = email.trim().lowercase()
    val isReservedSuperAdminEmail = trimmedEmail == BillPulseRepository.SUPER_ADMIN_EMAIL
    val emailValid = trimmedEmail.length >= 3 && trimmedEmail.contains("@") && !isReservedSuperAdminEmail
    val canSave = name.trim().length >= 2 &&
        emailValid &&
        businessName.trim().length >= 2 &&
        mobile.trim().length >= 5

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        ),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .padding(horizontal = 24.dp),
        title = { Text(if (initial == null) "Authorize New Admin" else "Edit Admin Details") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Admin Full Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_name_input")
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Authorized Google Email *") },
                    supportingText = {
                        if (isReservedSuperAdminEmail) {
                            Text(
                                "Reserved for the single Super Admin account.",
                                color = MaterialTheme.colorScheme.error
                            )
                        } else {
                            Text("Admin signs in with this Google account.")
                        }
                    },
                    isError = isReservedSuperAdminEmail,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_email_input")
                )
                OutlinedTextField(
                    value = businessName,
                    onValueChange = { businessName = it },
                    label = { Text("Enterprise / Business Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_business_input")
                )
                OutlinedTextField(
                    value = mobile,
                    onValueChange = { mobile = it },
                    label = { Text("Mobile Number *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_mobile_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim(), trimmedEmail, businessName.trim(), mobile.trim()) },
                enabled = canSave,
                modifier = Modifier.testTag("save_admin_button")
            ) {
                Text(if (initial == null) "Authorize Admin" else "Save Changes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
