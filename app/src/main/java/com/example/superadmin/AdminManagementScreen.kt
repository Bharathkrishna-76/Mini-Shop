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
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.SupervisorAccount
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.firebase.AdminAccount
import com.example.firebase.AdminStatus
import com.example.firebase.BillPulseRepository
import com.example.firebase.GmailVerificationResult
import com.example.firebase.GmailValidator
import com.example.firebase.LicensePlan
import com.example.firebase.LicenseStatus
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
    INACTIVE("Inactive"),
    LICENSE_OFF("License Off"),
    EXPIRED("Expired")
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
    onAddAdminWithLicense: ((name: String, email: String, businessName: String, mobile: String, plan: LicensePlan, notes: String) -> Unit)? = null,
    onActivateLicense: (AdminAccount) -> Unit = {},
    onDeactivateLicense: (AdminAccount) -> Unit = {},
    onRenewLicense: (AdminAccount, LicensePlan, Int?, String) -> Unit = { _, _, _, _ -> },
    onDeleteAdmin: (AdminAccount) -> Unit = {},
    onBack: (() -> Unit)? = null
) {
    val customColors = LocalBillPulseColors.current
    var searchQuery by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(AdminFilter.ALL) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingAdmin by remember { mutableStateOf<AdminAccount?>(null) }
    var renewTarget by remember { mutableStateOf<AdminAccount?>(null) }
    var deleteTarget by remember { mutableStateOf<AdminAccount?>(null) }

    val activeCount = remember(admins) { admins.count { it.isAccessAllowed() } }
    val workspaceOwnerByEmail = remember(workspaces) {
        workspaces.associate { it.ownerEmail.trim().lowercase() to it.ownerId }
    }
    val shopsByOwner = remember(shops) { shops.groupBy { it.ownerId } }
    val workersByOwner = remember(workers) { workers.groupBy { it.ownerId } }
    val revenueByOwner = remember(sales) {
        sales.groupBy { it.sale.ownerId }.mapValues { (_, list) -> list.sumOf { it.sale.amount } }
    }

    val filteredAdmins = remember(admins, searchQuery, filter) {
        val q = searchQuery.trim().lowercase()
        admins.filter { admin ->
            val effectiveLicense = admin.effectiveLicenseStatus()
            val matchesFilter = when (filter) {
                AdminFilter.ALL -> true
                AdminFilter.ACTIVE -> admin.statusEnum() == AdminStatus.ACTIVE && effectiveLicense == LicenseStatus.ACTIVE
                AdminFilter.INACTIVE -> admin.statusEnum() == AdminStatus.INACTIVE
                AdminFilter.LICENSE_OFF -> effectiveLicense == LicenseStatus.DEACTIVATED
                AdminFilter.EXPIRED -> effectiveLicense == LicenseStatus.EXPIRED
            }
            val matchesQuery = q.isBlank() ||
                admin.name.lowercase().contains(q) ||
                admin.email.lowercase().contains(q) ||
                admin.businessName.lowercase().contains(q) ||
                admin.mobile.lowercase().contains(q) ||
                admin.licenseKey.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    if (showAddDialog) {
        AddOrEditAdminDialog(
            initial = null,
            existingAdminEmails = admins.map { it.email.trim().lowercase() }.toSet(),
            onDismiss = { showAddDialog = false },
            onSave = { name, email, businessName, mobile, plan, notes ->
                if (onAddAdminWithLicense != null) {
                    onAddAdminWithLicense(name, email, businessName, mobile, plan, notes)
                } else {
                    onAddAdmin(name, email, businessName, mobile)
                }
                showAddDialog = false
            }
        )
    }

    editingAdmin?.let { target ->
        val otherEmails = admins.filter { it.id != target.id }.map { it.email.trim().lowercase() }.toSet()
        AddOrEditAdminDialog(
            initial = target,
            existingAdminEmails = otherEmails,
            onDismiss = { editingAdmin = null },
            onSave = { name, email, businessName, mobile, _, _ ->
                onUpdateAdmin(target, name, email, businessName, mobile)
                editingAdmin = null
            }
        )
    }

    renewTarget?.let { target ->
        RenewLicenseDialog(
            admin = target,
            onDismiss = { renewTarget = null },
            onConfirm = { plan, customDays, notes ->
                onRenewLicense(target, plan, customDays, notes)
                renewTarget = null
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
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
                    Icons.Filled.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Delete Admin & License") },
            text = {
                Text(
                    "Remove Admin authorization and license for ${target.name} (${target.email})? They will immediately lose login access."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteAdmin(target)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_admin_button")
                ) {
                    Text("Delete Admin")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel")
                }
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
                title = "Admin & License Hub",
                subtitle = "${admins.size} Admins ($activeCount licensed & active)",
                badgeText = "SUPER ADMIN",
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
                                            text = "Authorize Admins with live @gmail.com verification, issue/renew licenses, and control access.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                label = { Text("Search admins by name, Gmail, business, or key") },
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
                                    "Tap 'Add Admin' to authorize a @gmail.com Admin account with an active license."
                                } else {
                                    "Try clearing your search or switching filter chips."
                                }
                            )
                        }
                    } else {
                        items(filteredAdmins, key = { it.id }) { admin ->
                            val resolvedUid = admin.adminUid.ifBlank {
                                workspaceOwnerByEmail[admin.email.trim().lowercase()].orEmpty()
                            }
                            val adminShops = if (resolvedUid.isBlank()) emptyList() else shopsByOwner[resolvedUid].orEmpty()
                            val adminWorkers = if (resolvedUid.isBlank()) emptyList() else workersByOwner[resolvedUid].orEmpty()
                            val adminRevenue = if (resolvedUid.isBlank()) 0.0 else revenueByOwner[resolvedUid] ?: 0.0
                            val isAccountActive = admin.statusEnum() == AdminStatus.ACTIVE
                            val effectiveLicense = admin.effectiveLicenseStatus()
                            val licenseColor = when (effectiveLicense) {
                                LicenseStatus.ACTIVE -> customColors.success
                                LicenseStatus.DEACTIVATED -> MaterialTheme.colorScheme.error
                                LicenseStatus.EXPIRED -> customColors.warning
                            }
                            val daysLeft = admin.daysRemaining()
                            val cloudTag = if (admin.isCloudClockVerified()) " • Cloud Clock" else ""
                            val expiryText = if (admin.licenseExpiresAtMillis > 0L) {
                                "${BillPulseRepository.formatEpochDate(admin.licenseExpiresAtMillis)} (${daysLeft}d left$cloudTag)"
                            } else {
                                "Active License"
                            }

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
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            StatusPill(
                                                text = admin.statusEnum().label,
                                                color = if (isAccountActive) customColors.success else MaterialTheme.colorScheme.error
                                            )
                                            StatusPill(
                                                text = effectiveLicense.label,
                                                color = licenseColor
                                            )
                                        }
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
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Filled.Key,
                                                contentDescription = null,
                                                tint = licenseColor,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = "${admin.licenseKey.ifBlank { "BP-STD-LICENSE" }} • ${admin.licensePlanEnum().label} • $expiryText",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (admin.licenseNotes.isNotBlank()) {
                                            Text(
                                                text = "Note: ${admin.licenseNotes}",
                                                style = MaterialTheme.typography.labelSmall,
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

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))

                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { editingAdmin = admin },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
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
                                                .heightIn(min = 48.dp)
                                                .testTag("toggle_admin_${admin.id}")
                                        ) {
                                            Text(if (isAccountActive) "Deactivate" else "Activate")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                if (effectiveLicense == LicenseStatus.DEACTIVATED) {
                                                    onActivateLicense(admin)
                                                } else {
                                                    onDeactivateLicense(admin)
                                                }
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("toggle_license_${admin.id}")
                                        ) {
                                            Icon(Icons.Filled.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                if (effectiveLicense == LicenseStatus.DEACTIVATED) "Enable License"
                                                else "Disable License"
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = { renewTarget = admin },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("renew_license_${admin.id}")
                                        ) {
                                            Icon(Icons.Filled.Autorenew, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Renew")
                                        }
                                        OutlinedButton(
                                            onClick = { deleteTarget = admin },
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = MaterialTheme.colorScheme.error
                                            ),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("delete_admin_${admin.id}")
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddOrEditAdminDialog(
    initial: AdminAccount?,
    existingAdminEmails: Set<String>,
    onDismiss: () -> Unit,
    onSave: (name: String, email: String, businessName: String, mobile: String, plan: LicensePlan, notes: String) -> Unit
) {
    val customColors = LocalBillPulseColors.current
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var email by remember { mutableStateOf(initial?.email.orEmpty()) }
    var businessName by remember { mutableStateOf(initial?.businessName.orEmpty()) }
    var mobile by remember { mutableStateOf(initial?.mobile.orEmpty()) }
    var selectedPlan by remember { mutableStateOf(initial?.licensePlanEnum() ?: LicensePlan.YEARLY_365) }
    var licenseNotes by remember { mutableStateOf(initial?.licenseNotes.orEmpty()) }

    val verification = remember(email, existingAdminEmails) {
        GmailValidator.verifyWhileTyping(
            rawInput = email,
            existingEmails = existingAdminEmails,
            duplicateLabel = "An Admin with this Gmail ID is already authorized."
        )
    }
    val canSave = name.trim().length >= 2 &&
        verification.isValid &&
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
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        title = { Text(if (initial == null) "Authorize New Admin" else "Edit Admin Details") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 80) name = it },
                    label = { Text("Admin Full Name *") },
                    isError = name.isNotEmpty() && name.trim().length < 2,
                    supportingText = if (name.isNotEmpty() && name.trim().length < 2) {
                        { Text("Enter at least 2 characters") }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_name_input")
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { if (it.length <= 120) email = it },
                    label = { Text("Verified Admin Gmail (@gmail.com) *") },
                    trailingIcon = {
                        when (verification) {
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
                            text = verification.message,
                            color = when (verification) {
                                is GmailVerificationResult.Valid -> customColors.success
                                is GmailVerificationResult.Empty -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.error
                            },
                            modifier = Modifier.testTag("admin_email_verification_status")
                        )
                    },
                    isError = verification.isError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_email_input")
                )
                OutlinedTextField(
                    value = businessName,
                    onValueChange = { if (it.length <= 100) businessName = it },
                    label = { Text("Enterprise / Business Name *") },
                    isError = businessName.isNotEmpty() && businessName.trim().length < 2,
                    supportingText = if (businessName.isNotEmpty() && businessName.trim().length < 2) {
                        { Text("Enter at least 2 characters") }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_business_input")
                )
                OutlinedTextField(
                    value = mobile,
                    onValueChange = { if (it.length <= 20) mobile = it },
                    label = { Text("Mobile Number *") },
                    isError = mobile.isNotEmpty() && mobile.trim().length < 5,
                    supportingText = if (mobile.isNotEmpty() && mobile.trim().length < 5) {
                        { Text("Enter at least 5 digits") }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_mobile_input")
                )
                if (initial == null) {
                    Text(
                        text = "License Validity Plan",
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            LicensePlan.MONTHLY_30,
                            LicensePlan.QUARTERLY_90,
                            LicensePlan.HALF_YEAR_180,
                            LicensePlan.YEARLY_365
                        ).forEach { plan ->
                            FilterChip(
                                selected = selectedPlan == plan,
                                onClick = { selectedPlan = plan },
                                label = { Text(plan.label) },
                                modifier = Modifier.testTag("admin_license_plan_${plan.name.lowercase()}")
                            )
                        }
                    }
                    OutlinedTextField(
                        value = licenseNotes,
                        onValueChange = { licenseNotes = it },
                        label = { Text("License Note (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Synced directly to Firebase Cloud Clock with server-side anti-tamper security.",
                        style = MaterialTheme.typography.bodySmall,
                        color = customColors.success,
                        modifier = Modifier.testTag("admin_license_cloud_clock_notice")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        name.trim(),
                        verification.normalizedEmail,
                        businessName.trim(),
                        mobile.trim(),
                        selectedPlan,
                        licenseNotes.trim()
                    )
                },
                enabled = canSave,
                modifier = Modifier.testTag("save_admin_button")
            ) {
                Text(
                    text = if (initial == null) "Authorize & Issue License" else "Save Changes",
                    textAlign = TextAlign.Center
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RenewLicenseDialog(
    admin: AdminAccount,
    onDismiss: () -> Unit,
    onConfirm: (plan: LicensePlan, customDays: Int?, notes: String) -> Unit
) {
    var selectedPlan by remember { mutableStateOf(admin.licensePlanEnum()) }
    var customDaysText by remember { mutableStateOf("30") }
    var notes by remember { mutableStateOf(admin.licenseNotes) }
    val customDays = customDaysText.trim().toIntOrNull()
    val canRenew = selectedPlan != LicensePlan.CUSTOM || (customDays != null && customDays in 1..3650)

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
        icon = { Icon(Icons.Filled.Autorenew, contentDescription = null) },
        title = { Text("Renew Admin License") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${admin.name} (${admin.email})",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "Current key: ${admin.licenseKey.ifBlank { "New Key" }} • Status: ${admin.effectiveLicenseStatus().label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LicensePlan.entries.forEach { plan ->
                        FilterChip(
                            selected = selectedPlan == plan,
                            onClick = { selectedPlan = plan },
                            label = { Text(plan.label) },
                            modifier = Modifier.testTag("renew_plan_${plan.name.lowercase()}")
                        )
                    }
                }
                if (selectedPlan == LicensePlan.CUSTOM) {
                    OutlinedTextField(
                        value = customDaysText,
                        onValueChange = { input ->
                            if (input.all(Char::isDigit) && input.length <= 4) customDaysText = input
                        },
                        label = { Text("Extend by Days (1 - 3650)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("renew_custom_days_input")
                    )
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Renewal Note (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Renewal expiry is calculated using Firebase Cloud Clock (tamper-protected).",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalBillPulseColors.current.success,
                    modifier = Modifier.testTag("renew_license_cloud_clock_notice")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val daysArg = if (selectedPlan == LicensePlan.CUSTOM) customDays else null
                    onConfirm(selectedPlan, daysArg, notes.trim())
                },
                enabled = canRenew,
                modifier = Modifier.testTag("confirm_renew_license_button")
            ) {
                Text("Renew & Activate", textAlign = TextAlign.Center)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
