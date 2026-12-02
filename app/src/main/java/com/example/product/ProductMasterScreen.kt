package com.example.product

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.firebase.CatalogCategory
import com.example.firebase.CatalogItem
import com.example.theme.LocalBillPulseColors
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.Formatters
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.responsiveHorizontalPadding

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProductMasterScreen(
    items: List<CatalogItem>,
    onAddItem: (CatalogCategory, String, String, Double) -> Unit,
    onUpdateItem: (CatalogItem, CatalogCategory, String, String, Double) -> Unit,
    onSetActive: (CatalogItem, Boolean) -> Unit,
    onBack: (() -> Unit)? = null
) {
    var selectedCategory by remember { mutableStateOf<CatalogCategory?>(null) }
    var showArchived by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showDialog by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<CatalogItem?>(null) }
    val customColors = LocalBillPulseColors.current

    val filteredItems = remember(items, selectedCategory, showArchived, searchQuery) {
        val q = searchQuery.trim().lowercase()
        items.filter { item ->
            val catMatch = selectedCategory == null || item.categoryEnum() == selectedCategory
            val activeMatch = showArchived || item.active
            val queryMatch = q.isBlank() ||
                item.name.lowercase().contains(q) ||
                item.description.lowercase().contains(q) ||
                item.categoryEnum().label.lowercase().contains(q)
            catMatch && activeMatch && queryMatch
        }
    }

    if (showDialog) {
        CatalogFormDialog(
            initialItem = editingItem,
            onDismiss = {
                showDialog = false
                editingItem = null
            },
            onSave = { category, name, desc, price ->
                val target = editingItem
                if (target == null) {
                    onAddItem(category, name, desc, price)
                } else {
                    onUpdateItem(target, category, name, desc, price)
                }
                showDialog = false
                editingItem = null
            }
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingItem = null
                    showDialog = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_catalog_fab")
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Add Product or Service")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            GradientHeader(
                title = "Product & Service Master",
                subtitle = "${items.count { it.active }} active • ${items.count { !it.active }} soft-deleted",
                badgeText = "CATALOG",
                onBackClick = onBack
            )

            val fontScale = LocalDensity.current.fontScale
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .imePadding()
            ) {
                val hPad = responsiveHorizontalPadding(maxWidth)
                val compactCatalogCard = maxWidth < 360.dp && fontScale >= 1.5f
                Column(modifier = Modifier.fillMaxSize()) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("Search service, product, or package") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = hPad, end = hPad, top = 10.dp)
                            .testTag("catalog_search_input")
                    )

                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = hPad, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text("All") }
                        )
                        CatalogCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = { Text(cat.label) }
                            )
                        }
                        FilterChip(
                            selected = showArchived,
                            onClick = { showArchived = !showArchived },
                            label = { Text(if (showArchived) "Showing Archived" else "Hide Archived") }
                        )
                    }

                    LazyColumn(
                        contentPadding = PaddingValues(start = hPad, end = hPad, top = 8.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) {
                        if (filteredItems.isEmpty()) {
                            item {
                                EmptyStateBanner(
                                    title = "No Catalog Items",
                                    subtitle = "Add Services, Products, or Packages with default pricing. Items are soft-deleted and never lost."
                                )
                            }
                        }
                        items(filteredItems, key = { it.id }) { item ->
                            GlassCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("catalog_card_${item.id}")
                            ) {
                                val infoContent: @Composable (Modifier) -> Unit = { colMod ->
                                    Column(modifier = colMod) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            StatusPill(
                                                text = item.categoryEnum().label,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            if (!item.active) {
                                                StatusPill(
                                                    text = "Archived",
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            text = item.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (item.description.isNotBlank()) {
                                            Text(
                                                text = item.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 3,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = Formatters.currency(item.price),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = customColors.success
                                        )
                                    }
                                }
                                val actionButtons: @Composable () -> Unit = {
                                    Row {
                                        IconButton(
                                            onClick = {
                                                editingItem = item
                                                showDialog = true
                                            },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("edit_catalog_${item.id}")
                                        ) {
                                            Icon(Icons.Filled.Edit, contentDescription = "Edit ${item.name}")
                                        }
                                        IconButton(
                                            onClick = { onSetActive(item, !item.active) },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("archive_catalog_${item.id}")
                                        ) {
                                            Icon(
                                                imageVector = if (item.active) Icons.Filled.Archive else Icons.Filled.Restore,
                                                contentDescription = if (item.active) "Soft delete ${item.name}" else "Restore ${item.name}",
                                                tint = if (item.active) MaterialTheme.colorScheme.error else customColors.success
                                            )
                                        }
                                    }
                                }
                                if (compactCatalogCard) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        infoContent(Modifier.fillMaxWidth())
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            actionButtons()
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        infoContent(Modifier.weight(1f))
                                        Spacer(Modifier.width(8.dp))
                                        actionButtons()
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
private fun CatalogFormDialog(
    initialItem: CatalogItem?,
    onDismiss: () -> Unit,
    onSave: (CatalogCategory, String, String, Double) -> Unit
) {
    var category by remember { mutableStateOf(initialItem?.categoryEnum() ?: CatalogCategory.SERVICES) }
    var name by remember { mutableStateOf(initialItem?.name ?: "") }
    var description by remember { mutableStateOf(initialItem?.description ?: "") }
    var priceText by remember { mutableStateOf(initialItem?.price?.toString() ?: "") }

    val price = priceText.toDoubleOrNull()
    val isValid = name.trim().length >= 2 && price != null && price >= 0.0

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
        title = { Text(if (initialItem == null) "Add Service / Product" else "Edit Catalog Item") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 400.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CatalogCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Item Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("catalog_name_input")
                )
                OutlinedTextField(
                    value = priceText,
                    onValueChange = { input ->
                        val cleaned = buildString {
                            var dotSeen = false
                            for (ch in input) {
                                if (ch.isDigit()) append(ch)
                                else if (ch == '.' && !dotSeen) {
                                    append(ch)
                                    dotSeen = true
                                }
                            }
                        }
                        priceText = cleaned
                    },
                    label = { Text("Default Price (₹)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("catalog_price_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (Optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(category, name, description, price ?: 0.0) },
                enabled = isValid,
                modifier = Modifier.testTag("save_catalog_button")
            ) {
                Text(if (initialItem == null) "Add Item" else "Save Changes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
