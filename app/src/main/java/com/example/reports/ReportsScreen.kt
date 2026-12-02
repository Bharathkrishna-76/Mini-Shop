package com.example.reports

import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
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
import java.io.File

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
        // Chronological (most recent day/month first) for time-series tabs
        ReportGrouping.DAILY, ReportGrouping.MONTHLY -> mapped.sortedByDescending { it.title }
        // Revenue descending for entity comparisons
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
    var exportStatus by remember { mutableStateOf<String?>(null) }

    val rawSales = remember(sales) { sales.map { it.sale } }
    val rows = remember(rawSales, grouping) { buildReportRows(rawSales, grouping) }
    val grandTotal = remember(rows) { rows.sumOf { it.total } }

    Column(modifier = Modifier.fillMaxSize()) {
        GradientHeader(
            title = "Sales Reports",
            subtitle = "${grouping.label} summary • ${Formatters.currency(grandTotal)}",
            badgeText = "REPORTS",
            onBackClick = onBack
        )

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            val hPad = responsiveHorizontalPadding(maxWidth)
            Column(modifier = Modifier.fillMaxSize()) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = hPad, vertical = 10.dp),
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

                Column(modifier = Modifier.padding(horizontal = hPad)) {
                    Button(
                        onClick = {
                            val result = exportReportCsv(context, grouping, rawSales)
                            exportStatus = result
                        },
                        enabled = rawSales.isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("export_csv_button")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Export ${grouping.label} CSV Report")
                    }
                    if (!exportStatus.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = exportStatus!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = customColors.success
                        )
                    }
                }

                LazyColumn(
                    contentPadding = PaddingValues(hPad),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    if (rows.isEmpty()) {
                        item {
                            EmptyStateBanner(
                                title = "No Sales Records to Report",
                                subtitle = "Generate bills to view Daily, Monthly, Shop-wise, Worker-wise, and Payment summaries."
                            )
                        }
                    }
                    items(rows, key = { it.title }) { row ->
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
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

private fun exportReportCsv(context: Context, grouping: ReportGrouping, sales: List<Sale>): String {
    return try {
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val file = File(dir, "billpulse_${grouping.name.lowercase()}_report.csv")
        file.writeText(buildSalesCsv(sales))

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "BillPulse ${grouping.label} Sales Report")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Export Sales Report"))
        "Exported ${sales.size} records to ${file.name}"
    } catch (e: Exception) {
        "Export failed: ${e.localizedMessage ?: "Unknown error"}"
    }
}
