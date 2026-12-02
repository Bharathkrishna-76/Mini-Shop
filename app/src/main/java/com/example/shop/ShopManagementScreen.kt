package com.example.shop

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.firebase.SaleRecord
import com.example.firebase.Shop
import com.example.firebase.ShopStatus
import com.example.firebase.Worker
import com.example.theme.LocalBillPulseColors
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.Formatters
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.responsiveHorizontalPadding

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShopManagementScreen(
    shops: List<Shop>,
    workers: List<Worker>,
    sales: List<SaleRecord>,
    onAddShop: (name: String, address: String, phone: String) -> Unit,
    onUpdateShop: (shopId: String, name: String, address: String, phone: String) -> Unit,
    onToggleStatus: (Shop) -> Unit,
    onBack: (() -> Unit)? = null
) {
    var showFormDialog by remember { mutableStateOf(false) }
    var editingShop by remember { mutableStateOf<Shop?>(null) }
    var viewingShop by remember { mutableStateOf<Shop?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var activeOnly by remember { mutableStateOf(false) }
    val customColors = LocalBillPulseColors.current

    val filteredShops = remember(shops, searchQuery, activeOnly) {
        val q = searchQuery.trim().lowercase()
        shops.filter { shop ->
            val statusMatch = !activeOnly || shop.statusEnum() == ShopStatus.ACTIVE
            val queryMatch = q.isBlank() ||
                shop.shopName.lowercase().contains(q) ||
                shop.address.lowercase().contains(q) ||
                shop.phone.lowercase().contains(q)
            statusMatch && queryMatch
        }
    }

    if (showFormDialog) {
        ShopFormDialog(
            initialShop = editingShop,
            onDismiss = {
                showFormDialog = false
                editingShop = null
            },
            onSave = { name, address, phone ->
                val target = editingShop
                if (target == null) {
                    onAddShop(name, address, phone)
                } else {
                    onUpdateShop(target.id, name, address, phone)
                }
                showFormDialog = false
                editingShop = null
            }
        )
    }

    viewingShop?.let { shop ->
        val shopWorkers = workers.filter { it.shopId == shop.id }
        val shopRevenue = sales.filter { it.sale.shopId == shop.id }.sumOf { it.sale.amount }
        val shopBills = sales.count { it.sale.shopId == shop.id }
        AlertDialog(
            onDismissRequest = { viewingShop = null },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            ),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .padding(horizontal = 24.dp),
            icon = { Icon(Icons.Filled.Storefront, contentDescription = null) },
            title = { Text(shop.shopName) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Address: ${shop.address}", style = MaterialTheme.typography.bodyMedium)
                    if (shop.phone.isNotBlank()) {
                        Text("Phone: ${shop.phone}", style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("Status: ${shop.statusEnum().label}", style = MaterialTheme.typography.bodyMedium)
                    Text("Assigned Workers: ${shopWorkers.size}", style = MaterialTheme.typography.bodyMedium)
                    Text("Total Bills: $shopBills", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Total Revenue: ${Formatters.currency(shopRevenue)}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            confirmButton = {
                Button(onClick = { viewingShop = null }) { Text("Close") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        editingShop = shop
                        viewingShop = null
                        showFormDialog = true
                    }
                ) {
                    Text("Edit")
                }
            }
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingShop = null
                    showFormDialog = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_shop_fab")
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Add Shop")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            GradientHeader(
                title = "Shop Branches",
                subtitle = "${shops.count { it.statusEnum() == ShopStatus.ACTIVE }} active of ${shops.size} total shops",
                badgeText = "SHOPS",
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
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = hPad, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            label = { Text("Search branch by name, address, or phone") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("shop_search_input")
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = !activeOnly,
                                onClick = { activeOnly = false },
                                label = { Text("All (${shops.size})") },
                                modifier = Modifier.testTag("shop_filter_all")
                            )
                            FilterChip(
                                selected = activeOnly,
                                onClick = { activeOnly = true },
                                label = { Text("Active (${shops.count { it.statusEnum() == ShopStatus.ACTIVE }})") },
                                modifier = Modifier.testTag("shop_filter_active")
                            )
                        }
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(start = hPad, end = hPad, top = 6.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) {
                        if (shops.isEmpty()) {
                            item {
                                EmptyStateBanner(
                                    title = "No Shops Added Yet",
                                    subtitle = "Tap the + button to register your first retail shop branch."
                                )
                            }
                        } else if (filteredShops.isEmpty()) {
                            item {
                                EmptyStateBanner(
                                    title = "No Matching Shops",
                                    subtitle = "Try clearing your search or status filter."
                                )
                            }
                        }
                        items(filteredShops, key = { it.id }) { shop ->
                            val isActive = shop.statusEnum() == ShopStatus.ACTIVE
                            val branchSales = sales.filter { it.sale.shopId == shop.id }.sumOf { it.sale.amount }
                            val branchWorkers = workers.count { it.shopId == shop.id }

                            GlassCard(
                                onClick = { viewingShop = shop },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("shop_card_${shop.id}")
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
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
                                                imageVector = Icons.Filled.Storefront,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(24.dp)
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                text = shop.shopName,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        StatusPill(
                                            text = shop.statusEnum().label,
                                            color = if (isActive) customColors.success else MaterialTheme.colorScheme.error
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Filled.LocationOn,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = shop.address,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (shop.phone.isNotBlank()) {
                                        Spacer(Modifier.height(4.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Filled.Phone,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = shop.phone,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                                text = Formatters.currency(branchSales),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = "$branchWorkers workers assigned",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = {
                                                    editingShop = shop
                                                    showFormDialog = true
                                                },
                                                modifier = Modifier.testTag("edit_shop_${shop.id}")
                                            ) {
                                                Icon(Icons.Filled.Edit, contentDescription = "Edit ${shop.shopName}")
                                            }
                                            Switch(
                                                checked = isActive,
                                                onCheckedChange = { onToggleStatus(shop) },
                                                modifier = Modifier.testTag("toggle_shop_${shop.id}")
                                            )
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
private fun ShopFormDialog(
    initialShop: Shop?,
    onDismiss: () -> Unit,
    onSave: (name: String, address: String, phone: String) -> Unit
) {
    var name by remember { mutableStateOf(initialShop?.shopName ?: "") }
    var address by remember { mutableStateOf(initialShop?.address ?: "") }
    var phone by remember { mutableStateOf(initialShop?.phone ?: "") }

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
        title = { Text(if (initialShop == null) "Add New Shop" else "Edit Shop") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 400.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Shop Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("shop_name_input")
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Branch Address") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("shop_address_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Contact Phone (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("shop_phone_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, address, phone) },
                enabled = name.trim().length >= 2 && address.trim().length >= 2,
                modifier = Modifier.testTag("save_shop_button")
            ) {
                Text(if (initialShop == null) "Create Shop" else "Save Changes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
