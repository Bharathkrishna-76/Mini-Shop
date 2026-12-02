package com.example.reports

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.firebase.PaymentMode
import com.example.firebase.Sale
import com.example.firebase.SaleRecord
import com.example.theme.LocalBillPulseColors
import com.example.theme.MonoFontFamily
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.Formatters
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.responsiveHorizontalPadding

enum class ReportGrouping(val label: String) {
    DAILY("Daily"),
    MONTHLY("Monthly"),
    SHOP_WISE("Shop-wise"),
    WORKER_WISE("Worker-wise"),
    PAYMENT_MODE("Payment Mode")
}

internal data class ReportRow(
    val title: String,
    val count: Int,
    val total: Double,
    val avgTicket: Double
)

internal fun buildReportRows(rawSales: List<Sale>, grouping: ReportGrouping): List<ReportRow> {
    val grouped: Map<String, List<Sale>> = when (grouping) {
        ReportGrouping.DAILY -> rawSales.groupBy { it.date }
        ReportGrouping.MONTHLY -> rawSales.groupBy { it.month }
        ReportGrouping.SHOP_WISE -> rawSales.groupBy { it.shopName }
        ReportGrouping.WORKER_WISE -> rawSales.groupBy { it.workerName }
        ReportGrouping.PAYMENT_MODE -> rawSales.groupBy { it.paymentModeEnum().label }
    }
    val mapped = grouped.map { (k, list) ->
        val total = list.sumOf { it.amount }
        ReportRow(
            title = k,
            count = list.size,
            total = total,
            avgTicket = if (list.isNotEmpty()) total / list.size else 0.0
        )
    }
    return when (grouping) {
        ReportGrouping.DAILY, ReportGrouping.MONTHLY -> mapped.sortedByDescending { it.title }
        else -> mapped.sortedByDescending { it.total }
    }
}

internal fun csvEscape(value: String): String {
    val cleaned = value.replace("\r", " ").replace("\n", " ")
    val escaped = cleaned.replace("\"", "\"\"")
    return "\"$escaped\""
}

internal fun buildSalesCsv(sales: List<Sale>): String {
    val header = "BillNumber,Date,Month,Shop,Worker,Item,Category,Qty,UnitPrice,Discount,Total,PaymentMode,Notes\n"
    val body = sales.joinToString("\n") { s ->
        listOf(
            csvEscape(s.billNumber),
            csvEscape(s.date),
            csvEscape(s.month),
            csvEscape(s.shopName),
            csvEscape(s.workerName),
            csvEscape(s.itemName),
            csvEscape(s.category),
            s.quantity.toString(),
            s.unitPrice.toString(),
            s.discount.toString(),
            s.amount.toString(),
            csvEscape(s.paymentMode),
            csvEscape(s.notes)
        ).joinToString(",")
    }
    return header + body
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportsScreen(
    sales: List<SaleRecord>,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val customColors = LocalBillPulseColors.current
    var grouping by remember { mutableStateOf(ReportGrouping.DAILY) }
    var filterConfig by remember { mutableStateOf(ReportFilterConfig()) }
    var showCustomDialog by remember { mutableStateOf(false) }
    var exportStatus by remember { mutableStateOf<String?>(null) }

    val allSales = remember(sales) { sales.map { it.sale } }
    val shopNames = remember(allSales) { allSales.map { it.shopName }.filter { it.isNotBlank() }.distinct().sorted() }
    val workerNames = remember(allSales) { allSales.map { it.workerName }.filter { it.isNotBlank() }.distinct().sorted() }
    val categories = remember(allSales) { allSales.map { it.category }.filter { it.isNotBlank() }.distinct().sorted() }

    val filteredSales = remember(allSales, filterConfig) {
        filterSalesForReport(allSales, filterConfig)
    }
    val rows = remember(filteredSales, grouping) { buildReportRows(filteredSales, grouping) }
    val grandTotal = remember(rows) { rows.sumOf { it.total } }

    if (showCustomDialog) {
        CustomReportBuilderDialog(
            initial = filterConfig,
            shopNames = shopNames,
            workerNames = workerNames,
            categories = categories,
            onApply = { updated ->
                filterConfig = updated
                showCustomDialog = false
            },
            onReset = {
                filterConfig = ReportFilterConfig()
                showCustomDialog = false
            },
            onDismiss = { showCustomDialog = false }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        GradientHeader(
            title = "Sales Reports",
            subtitle = "${grouping.label} • ${filteredSales.size} bills • ${Formatters.currency(grandTotal)}",
            badgeText = "PDF & EXCEL",
            onBackClick = onBack
        )

        val fontScale = LocalDensity.current.fontScale
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            val hPad = responsiveHorizontalPadding(maxWidth)
            val stackReportRow = maxWidth < 360.dp && fontScale >= 1.4f
            LazyColumn(
                contentPadding = PaddingValues(horizontal = hPad, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("reports_list")
            ) {
                item {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ReportGrouping.entries.forEach { g ->
                            FilterChip(
                                selected = grouping == g,
                                onClick = { grouping = g },
                                label = { Text(g.label) },
                                modifier = Modifier.testTag("report_tab_${g.name}")
                            )
                        }
                    }
                }

                // Quick Custom Data & Export Studio Card
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                    Icon(
                                        Icons.Filled.FilterList,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text("Quick PDF & Excel Reports", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = filterConfig.summaryDescription(),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = { showCustomDialog = true },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("report_custom_filter_button")
                                ) {
                                    Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (filterConfig.hasActiveFilters) "Custom Data (Active)" else "Custom Data")
                                }
                            }

                            // Quick Date Range Presets
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf(
                                    ReportDatePreset.ALL_TIME,
                                    ReportDatePreset.TODAY,
                                    ReportDatePreset.LAST_7_DAYS,
                                    ReportDatePreset.LAST_30_DAYS
                                ).forEach { preset ->
                                    FilterChip(
                                        selected = filterConfig.datePreset == preset,
                                        onClick = { filterConfig = filterConfig.copy(datePreset = preset) },
                                        label = { Text(preset.label) },
                                        modifier = Modifier.testTag("report_date_${preset.name}")
                                    )
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))

                            // Quick Export Buttons: PDF, Excel (.xlsx), CSV
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        exportStatus = exportReportPdf(
                                            context = context,
                                            grouping = grouping,
                                            filteredSales = filteredSales,
                                            rows = rows,
                                            filter = filterConfig
                                        )
                                    },
                                    enabled = filteredSales.isNotEmpty(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("export_pdf_button")
                                ) {
                                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Quick PDF", textAlign = TextAlign.Center)
                                }

                                Button(
                                    onClick = {
                                        exportStatus = exportReportExcel(
                                            context = context,
                                            grouping = grouping,
                                            filteredSales = filteredSales,
                                            rows = rows,
                                            filter = filterConfig
                                        )
                                    },
                                    enabled = filteredSales.isNotEmpty(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = customColors.success,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("export_excel_button")
                                ) {
                                    Icon(Icons.Filled.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Quick Excel", textAlign = TextAlign.Center)
                                }

                                OutlinedButton(
                                    onClick = {
                                        exportStatus = exportReportCsv(
                                            context = context,
                                            grouping = grouping,
                                            sales = filteredSales,
                                            filter = filterConfig
                                        )
                                    },
                                    enabled = filteredSales.isNotEmpty(),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("export_csv_button")
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Export CSV", textAlign = TextAlign.Center)
                                }
                            }

                            if (!exportStatus.isNullOrBlank()) {
                                Text(
                                    text = exportStatus!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = customColors.success,
                                    modifier = Modifier.testTag("report_export_status")
                                )
                            }
                        }
                    }
                }

                if (rows.isEmpty()) {
                    item {
                        EmptyStateBanner(
                            title = if (allSales.isEmpty()) "No Sales Records to Report" else "No Matching Records",
                            subtitle = if (allSales.isEmpty()) {
                                "Generate bills to create Daily, Monthly, Shop-wise, Worker-wise, PDF, and Excel reports."
                            } else {
                                "Adjust your custom report filters to include matching bills."
                            }
                        )
                    }
                }

                items(rows, key = { it.title }) { row ->
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        val rowTitleBlock: @Composable (Modifier) -> Unit = { colMod ->
                            Column(modifier = colMod) {
                                Text(
                                    text = row.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    StatusPill(
                                        text = "${row.count} bills",
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "Avg ${Formatters.compactCurrency(row.avgTicket)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.align(Alignment.CenterVertically)
                                    )
                                }
                            }
                        }
                        if (stackReportRow) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowTitleBlock(Modifier.fillMaxWidth())
                                Text(
                                    text = Formatters.currency(row.total),
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = customColors.success
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                rowTitleBlock(Modifier.weight(1f))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = Formatters.currency(row.total),
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = customColors.success
                                )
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
private fun CustomReportBuilderDialog(
    initial: ReportFilterConfig,
    shopNames: List<String>,
    workerNames: List<String>,
    categories: List<String>,
    onApply: (ReportFilterConfig) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    var datePreset by remember { mutableStateOf(initial.datePreset) }
    var fromDate by remember { mutableStateOf(initial.fromDate) }
    var toDate by remember { mutableStateOf(initial.toDate) }
    var selectedShop by remember { mutableStateOf(initial.selectedShop) }
    var selectedWorker by remember { mutableStateOf(initial.selectedWorker) }
    var selectedPaymentMode by remember { mutableStateOf(initial.selectedPaymentMode) }
    var selectedCategory by remember { mutableStateOf(initial.selectedCategory) }
    var customTitle by remember { mutableStateOf(initial.customTitle) }
    var customNotes by remember { mutableStateOf(initial.customNotes) }
    var includeItemized by remember { mutableStateOf(initial.includeItemizedBills) }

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
        icon = { Icon(Icons.Filled.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Custom Report Data & Filters") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = customTitle,
                    onValueChange = { if (it.length <= 60) customTitle = it },
                    label = { Text("Custom Report Title (Optional)") },
                    placeholder = { Text("e.g. Monthly Branch Audit Report") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("report_custom_title_input")
                )
                OutlinedTextField(
                    value = customNotes,
                    onValueChange = { if (it.length <= 140) customNotes = it },
                    label = { Text("Custom Header Notes (Optional)") },
                    placeholder = { Text("Prepared for tax / branch review") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("report_custom_notes_input")
                )

                Text("Date Range", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ReportDatePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = datePreset == preset,
                            onClick = { datePreset = preset },
                            label = { Text(preset.label) }
                        )
                    }
                }
                if (datePreset == ReportDatePreset.CUSTOM) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = fromDate,
                            onValueChange = { if (it.length <= 10) fromDate = it },
                            label = { Text("From (YYYY-MM-DD)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("report_from_date_input")
                        )
                        OutlinedTextField(
                            value = toDate,
                            onValueChange = { if (it.length <= 10) toDate = it },
                            label = { Text("To (YYYY-MM-DD)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("report_to_date_input")
                        )
                    }
                }

                if (shopNames.isNotEmpty()) {
                    Text("Filter by Shop", style = MaterialTheme.typography.titleSmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = selectedShop.isBlank(),
                            onClick = { selectedShop = "" },
                            label = { Text("All Shops") }
                        )
                        shopNames.forEach { shop ->
                            FilterChip(
                                selected = selectedShop == shop,
                                onClick = { selectedShop = shop },
                                label = { Text(shop) }
                            )
                        }
                    }
                }

                if (workerNames.isNotEmpty()) {
                    Text("Filter by Worker", style = MaterialTheme.typography.titleSmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = selectedWorker.isBlank(),
                            onClick = { selectedWorker = "" },
                            label = { Text("All Workers") }
                        )
                        workerNames.forEach { worker ->
                            FilterChip(
                                selected = selectedWorker == worker,
                                onClick = { selectedWorker = worker },
                                label = { Text(worker) }
                            )
                        }
                    }
                }

                Text("Payment Mode", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = selectedPaymentMode.isBlank(),
                        onClick = { selectedPaymentMode = "" },
                        label = { Text("All Modes") }
                    )
                    PaymentMode.entries.forEach { mode ->
                        FilterChip(
                            selected = selectedPaymentMode == mode.name,
                            onClick = { selectedPaymentMode = mode.name },
                            label = { Text(mode.label) }
                        )
                    }
                }

                if (categories.isNotEmpty()) {
                    Text("Category", style = MaterialTheme.typography.titleSmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = selectedCategory.isBlank(),
                            onClick = { selectedCategory = "" },
                            label = { Text("All Categories") }
                        )
                        categories.forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = { Text(cat) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = includeItemized,
                        onCheckedChange = { includeItemized = it }
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Include itemized bills table in PDF & Excel",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onApply(
                        ReportFilterConfig(
                            datePreset = datePreset,
                            fromDate = fromDate.trim(),
                            toDate = toDate.trim(),
                            selectedShop = selectedShop,
                            selectedWorker = selectedWorker,
                            selectedPaymentMode = selectedPaymentMode,
                            selectedCategory = selectedCategory,
                            customTitle = customTitle.trim(),
                            customNotes = customNotes.trim(),
                            includeItemizedBills = includeItemized
                        )
                    )
                },
                modifier = Modifier.testTag("apply_custom_report_button")
            ) {
                Text("Apply Filters")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onReset) { Text("Reset") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}
