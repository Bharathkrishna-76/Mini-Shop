package com.example.analytics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.firebase.BillPulseRepository
import com.example.firebase.CatalogCategory
import com.example.firebase.PaymentMode
import com.example.firebase.Sale
import com.example.firebase.SaleRecord
import com.example.firebase.Shop
import com.example.firebase.Worker
import com.example.theme.LocalBillPulseColors
import com.example.theme.MonoFontFamily
import com.example.ui.components.ChartPoint
import com.example.ui.components.ChartSlice
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.Formatters
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientHeader
import com.example.ui.components.HorizontalComparisonBars
import com.example.ui.components.PaymentDonutChart
import com.example.ui.components.RatioBreakdownBar
import com.example.ui.components.RevenueLineAreaChart
import com.example.ui.components.StatusPill
import com.example.ui.components.VerticalColumnChart
import com.example.ui.components.responsiveHorizontalPadding
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

enum class AnalyticsTimeframe(val label: String, val shortLabel: String) {
    DAYS_7("7 Days", "7D"),
    DAYS_30("30 Days", "30D"),
    THIS_MONTH("This Month", "Month"),
    ALL_TIME("All Time", "All")
}

enum class AnalyticsComparisonTab(val label: String, val icon: ImageVector) {
    TRENDS("Trends", Icons.AutoMirrored.Filled.TrendingUp),
    BRANCHES("Branches", Icons.Filled.Storefront),
    WORKERS("Staff", Icons.Filled.Groups),
    CATALOG("Catalog", Icons.Filled.Inventory2),
    PAYMENTS("Payments", Icons.Filled.Payments)
}

enum class ComparisonMetric(val label: String) {
    REVENUE("Revenue"),
    BILLS("Bills"),
    AVG_TICKET("Avg Ticket")
}

enum class ProductMetric(val label: String) {
    REVENUE("Revenue"),
    UNITS("Units Sold")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalyticsScreen(
    sales: List<SaleRecord>,
    shops: List<Shop> = emptyList(),
    workers: List<Worker> = emptyList()
) {
    val customColors = LocalBillPulseColors.current
    var timeframe by remember { mutableStateOf(AnalyticsTimeframe.DAYS_30) }
    var activeTab by remember { mutableStateOf(AnalyticsComparisonTab.TRENDS) }
    var selectedShopId by remember { mutableStateOf<String?>(null) }
    var showShopMenu by remember { mutableStateOf(false) }

    var branchMetric by remember { mutableStateOf(ComparisonMetric.REVENUE) }
    var workerMetric by remember { mutableStateOf(ComparisonMetric.REVENUE) }
    var productMetric by remember { mutableStateOf(ProductMetric.REVENUE) }

    val todayStr = remember { BillPulseRepository.todayString() }
    val thisMonthStr = remember { BillPulseRepository.monthString() }
    val cutoff7Str = remember { daysAgoDateString(6) }
    val cutoff30Str = remember { daysAgoDateString(29) }

    val shopOptions = remember(shops, sales) {
        val map = linkedMapOf<String, String>()
        shops.forEach { if (it.id.isNotBlank()) map[it.id] = it.shopName }
        sales.forEach { if (it.sale.shopId.isNotBlank()) map.putIfAbsent(it.sale.shopId, it.sale.shopName) }
        map.entries.map { it.key to it.value }
    }

    val filteredSales = remember(sales, timeframe, selectedShopId, cutoff7Str, cutoff30Str, thisMonthStr) {
        val raw = sales.map { it.sale }
            .let { list -> if (selectedShopId == null) list else list.filter { it.shopId == selectedShopId } }
        when (timeframe) {
            AnalyticsTimeframe.DAYS_7 -> raw.filter { it.date >= cutoff7Str }
            AnalyticsTimeframe.DAYS_30 -> raw.filter { it.date >= cutoff30Str }
            AnalyticsTimeframe.THIS_MONTH -> raw.filter { it.month == thisMonthStr }
            AnalyticsTimeframe.ALL_TIME -> raw
        }
    }

    val totalRevenue = remember(filteredSales) { filteredSales.sumOf { it.amount } }
    val totalBills = filteredSales.size
    val avgTicket = remember(totalRevenue, totalBills) {
        if (totalBills > 0) totalRevenue / totalBills else 0.0
    }
    val totalDiscounts = remember(filteredSales) { filteredSales.sumOf { it.discount } }
    val grossRevenue = remember(totalRevenue, totalDiscounts) { totalRevenue + totalDiscounts }
    val discountedBillsCount = remember(filteredSales) { filteredSales.count { it.discount > 0.0 } }
    val todayTotal = remember(sales, todayStr, selectedShopId) {
        sales.asSequence()
            .map { it.sale }
            .filter { it.date == todayStr && (selectedShopId == null || it.shopId == selectedShopId) }
            .sumOf { it.amount }
    }

    val dailyTrend = remember(filteredSales) {
        filteredSales.groupBy { it.date }
            .entries
            .sortedBy { it.key }
            .takeLast(14)
            .map { (date, list) ->
                ChartPoint(
                    label = date.takeLast(5),
                    value = list.sumOf { it.amount },
                    subtitle = "${list.size} bills"
                )
            }
    }

    val peakDay = remember(dailyTrend) { dailyTrend.maxByOrNull { it.value } }
    val dailyAverage = remember(dailyTrend, totalRevenue) {
        if (dailyTrend.isNotEmpty()) totalRevenue / dailyTrend.size else 0.0
    }
    val growthPercent = remember(dailyTrend) {
        if (dailyTrend.size >= 2) {
            val prev = dailyTrend[dailyTrend.size - 2].value
            val curr = dailyTrend.last().value
            if (prev > 0.0) (((curr - prev) / prev) * 100).toInt() else 100
        } else 0
    }

    val weekdayMix = remember(filteredSales) {
        buildWeekdayChartPoints(filteredSales)
    }

    val branchComparison = remember(filteredSales, branchMetric) {
        filteredSales.groupBy { it.shopName }
            .map { (name, list) ->
                val sum = list.sumOf { it.amount }
                val count = list.size.toDouble()
                val avg = if (list.isNotEmpty()) sum / list.size else 0.0
                val metricValue = when (branchMetric) {
                    ComparisonMetric.REVENUE -> sum
                    ComparisonMetric.BILLS -> count
                    ComparisonMetric.AVG_TICKET -> avg
                }
                ChartPoint(
                    label = name,
                    value = metricValue,
                    subtitle = "${list.size} bills • Rev ${Formatters.compactCurrency(sum)}"
                )
            }
            .sortedByDescending { it.value }
            .take(6)
    }

    val workerComparison = remember(filteredSales, workerMetric) {
        filteredSales.groupBy { it.workerName }
            .map { (name, list) ->
                val sum = list.sumOf { it.amount }
                val count = list.size.toDouble()
                val avg = if (list.isNotEmpty()) sum / list.size else 0.0
                val metricValue = when (workerMetric) {
                    ComparisonMetric.REVENUE -> sum
                    ComparisonMetric.BILLS -> count
                    ComparisonMetric.AVG_TICKET -> avg
                }
                ChartPoint(
                    label = name,
                    value = metricValue,
                    subtitle = "${list.size} bills • Avg ${Formatters.compactCurrency(avg)}"
                )
            }
            .sortedByDescending { it.value }
            .take(8)
    }

    val categoryMix = remember(filteredSales) {
        val grouped = filteredSales.groupBy { it.category }
        val order = listOf(
            CatalogCategory.SERVICES.name to "Services",
            CatalogCategory.PRODUCTS.name to "Products",
            CatalogCategory.PACKAGES.name to "Packages",
            "CUSTOM" to "Custom"
        )
        order.mapNotNull { (key, label) ->
            val list = grouped[key].orEmpty()
            if (list.isNotEmpty()) {
                ChartPoint(
                    label = label,
                    value = list.sumOf { it.amount },
                    subtitle = "${list.size} bills"
                )
            } else null
        }
    }

    val productComparison = remember(filteredSales, productMetric) {
        filteredSales.groupBy { it.itemName }
            .map { (name, list) ->
                val units = list.sumOf { it.quantity }
                val sum = list.sumOf { it.amount }
                ChartPoint(
                    label = name,
                    value = if (productMetric == ProductMetric.REVENUE) sum else units.toDouble(),
                    subtitle = "$units units • ${list.size} bills"
                )
            }
            .sortedByDescending { it.value }
            .take(8)
    }

    val paymentSlices = remember(filteredSales) {
        val palette = mapOf(
            PaymentMode.UPI to Color(0xFF10B981),
            PaymentMode.CASH to Color(0xFF4338CA),
            PaymentMode.CARD to Color(0xFF06B6D4),
            PaymentMode.BANK_TRANSFER to Color(0xFF8B5CF6)
        )
        PaymentMode.entries.mapNotNull { mode ->
            val sum = filteredSales.filter { it.paymentModeEnum() == mode }.sumOf { it.amount }
            if (sum > 0.0) ChartSlice(mode.label, sum, palette[mode] ?: Color.Gray) else null
        }
    }

    val paymentAvgTicketComparison = remember(filteredSales) {
        PaymentMode.entries.mapNotNull { mode ->
            val list = filteredSales.filter { it.paymentModeEnum() == mode }
            if (list.isNotEmpty()) {
                val sum = list.sumOf { it.amount }
                val avg = sum / list.size
                ChartPoint(
                    label = mode.label,
                    value = avg,
                    subtitle = "${list.size} bills • Total ${Formatters.compactCurrency(sum)}"
                )
            } else null
        }.sortedByDescending { it.value }
    }

    val selectedShopLabel = remember(selectedShopId, shopOptions) {
        shopOptions.firstOrNull { it.first == selectedShopId }?.second ?: "All Branches"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        GradientHeader(
            title = "Revenue Analytics",
            subtitle = "$selectedShopLabel • ${workers.count { it.status == "ACTIVE" }} active staff",
            badgeText = "${timeframe.label.uppercase(Locale.US)} • $totalBills BILLS",
            trailingContent = if (shopOptions.size > 1) {
                {
                    Box {
                        Surface(
                            color = Color.White.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.30f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showShopMenu = true }
                                .testTag("analytics_shop_filter")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = if (selectedShopId == null) "All Shops" else selectedShopLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = "Filter shop",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showShopMenu,
                            onDismissRequest = { showShopMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("All Branches") },
                                onClick = {
                                    selectedShopId = null
                                    showShopMenu = false
                                }
                            )
                            shopOptions.forEach { (id, name) ->
                                DropdownMenuItem(
                                    text = { Text(name) },
                                    onClick = {
                                        selectedShopId = id
                                        showShopMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
            } else null
        )

        val fontScale = LocalDensity.current.fontScale
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            val hPad = responsiveHorizontalPadding(maxWidth)
            val twoColumnKpis = maxWidth < 360.dp || fontScale >= 1.35f
            val compactHeader = maxWidth < 340.dp || fontScale >= 1.4f
            val twoRowTimeframe = (maxWidth < 360.dp && fontScale >= 1.5f) || (maxWidth < 400.dp && fontScale >= 1.75f)

            Column(modifier = Modifier.fillMaxSize()) {
                // Compact Top Controls: Timeframe Segmented Bar + Comparison Tab Buttons
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = hPad, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Segmented Timeframe Control (2x2 grid on narrow enlarged-font screens)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val timeframeChip: @Composable (androidx.compose.foundation.layout.RowScope, AnalyticsTimeframe) -> Unit = { rowScope, tf ->
                            val isSelected = timeframe == tf
                            with(rowScope) {
                                Surface(
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = RoundedCornerShape(9.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(9.dp))
                                        .clickable { timeframe = tf }
                                        .testTag("analytics_tf_${tf.name}")
                                ) {
                                    Text(
                                        text = tf.shortLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                                    )
                                }
                            }
                        }
                        if (twoRowTimeframe) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                AnalyticsTimeframe.entries.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        pair.forEach { tf -> timeframeChip(this, tf) }
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                AnalyticsTimeframe.entries.forEach { tf -> timeframeChip(this, tf) }
                            }
                        }
                    }

                    // Comparison Mode Tab Buttons (wraps cleanly without off-screen clipping)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AnalyticsComparisonTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            Surface(
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    customColors.glassSurface
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else customColors.glassBorder
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { activeTab = tab }
                                    .testTag("analytics_tab_${tab.name}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                                ) {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.label,
                                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Focused Tab Content Viewport (only the selected comparison view)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(start = hPad, end = hPad, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (filteredSales.isEmpty()) {
                        EmptyStateBanner(
                            title = "No Analytics Data for ${timeframe.label}",
                            subtitle = "Worker bills will populate charts and comparison insights for $selectedShopLabel."
                        )
                    } else {
                        // Compact Executive KPI Summary Bar
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            if (twoColumnKpis) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CompactStatTile(
                                            label = "Revenue",
                                            value = Formatters.compactCurrency(totalRevenue),
                                            accent = customColors.success,
                                            modifier = Modifier.weight(1f)
                                        )
                                        CompactStatTile(
                                            label = "Avg Ticket",
                                            value = Formatters.compactCurrency(avgTicket),
                                            accent = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CompactStatTile(
                                            label = "Today",
                                            value = Formatters.compactCurrency(todayTotal),
                                            accent = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        CompactStatTile(
                                            label = "Growth",
                                            value = "${if (growthPercent >= 0) "+" else ""}$growthPercent%",
                                            accent = if (growthPercent >= 0) customColors.success else MaterialTheme.colorScheme.error,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    CompactStatTile(
                                        label = "Revenue",
                                        value = Formatters.compactCurrency(totalRevenue),
                                        accent = customColors.success,
                                        modifier = Modifier.weight(1f)
                                    )
                                    CompactStatTile(
                                        label = "Avg Ticket",
                                        value = Formatters.compactCurrency(avgTicket),
                                        accent = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    CompactStatTile(
                                        label = "Today",
                                        value = Formatters.compactCurrency(todayTotal),
                                        accent = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    CompactStatTile(
                                        label = "Growth",
                                        value = "${if (growthPercent >= 0) "+" else ""}$growthPercent%",
                                        accent = if (growthPercent >= 0) customColors.success else MaterialTheme.colorScheme.error,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        when (activeTab) {
                            AnalyticsComparisonTab.TRENDS -> {
                                // 1. Interactive Daily Revenue Line/Area Chart
                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                                Text(
                                                    text = "Revenue Growth Trend",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "Tap any date node to inspect sales",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            StatusPill(
                                                text = "${if (growthPercent >= 0) "+" else ""}$growthPercent%",
                                                color = if (growthPercent >= 0) customColors.success else MaterialTheme.colorScheme.error
                                            )
                                        }
                                        Spacer(Modifier.height(12.dp))
                                        RevenueLineAreaChart(
                                            points = dailyTrend,
                                            lineColor = MaterialTheme.colorScheme.primary,
                                            fillColor = customColors.success
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                                        Spacer(Modifier.height(10.dp))
                                        if (compactHeader) {
                                            Column(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Column {
                                                    Text(
                                                        text = "Daily Average",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    Text(
                                                        text = Formatters.currency(dailyAverage),
                                                        style = MaterialTheme.typography.titleSmall.copy(
                                                            fontFamily = MonoFontFamily,
                                                            fontWeight = FontWeight.Bold
                                                        ),
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Column {
                                                    Text(
                                                        text = "Peak Day (${peakDay?.label ?: "-"})",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    Text(
                                                        text = Formatters.currency(peakDay?.value ?: 0.0),
                                                        style = MaterialTheme.typography.titleSmall.copy(
                                                            fontFamily = MonoFontFamily,
                                                            fontWeight = FontWeight.Bold
                                                        ),
                                                        color = customColors.success,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        } else {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "Daily Average",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    Text(
                                                        text = Formatters.currency(dailyAverage),
                                                        style = MaterialTheme.typography.titleSmall.copy(
                                                            fontFamily = MonoFontFamily,
                                                            fontWeight = FontWeight.Bold
                                                        ),
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Spacer(Modifier.width(8.dp))
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    horizontalAlignment = Alignment.End
                                                ) {
                                                    Text(
                                                        text = "Peak Day (${peakDay?.label ?: "-"})",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        textAlign = TextAlign.End
                                                    )
                                                    Text(
                                                        text = Formatters.currency(peakDay?.value ?: 0.0),
                                                        style = MaterialTheme.typography.titleSmall.copy(
                                                            fontFamily = MonoFontFamily,
                                                            fontWeight = FontWeight.Bold
                                                        ),
                                                        color = customColors.success,
                                                        textAlign = TextAlign.End,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                // 2. Additional Analysis: Weekday Sales Pattern Column Chart
                                if (weekdayMix.isNotEmpty()) {
                                    val bestDay = weekdayMix.maxByOrNull { it.value }
                                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            FlowRow(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        Icons.Filled.CalendarMonth,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(
                                                        text = "Day-of-Week Sales Pattern",
                                                        style = MaterialTheme.typography.titleMedium,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                if (bestDay != null) {
                                                    StatusPill(
                                                        text = "Best: ${bestDay.label}",
                                                        color = customColors.success
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.height(12.dp))
                                            VerticalColumnChart(
                                                items = weekdayMix,
                                                barColors = listOf(
                                                    MaterialTheme.colorScheme.primary,
                                                    customColors.success,
                                                    MaterialTheme.colorScheme.tertiary,
                                                    MaterialTheme.colorScheme.secondary
                                                )
                                            )
                                        }
                                    }
                                }
                            }

                    AnalyticsComparisonTab.BRANCHES -> {
                        val metricFormatter: (Double) -> String = when (branchMetric) {
                            ComparisonMetric.BILLS -> { v -> "${v.toInt()} bills" }
                            ComparisonMetric.REVENUE, ComparisonMetric.AVG_TICKET -> Formatters::currency
                        }
                        val compactMetricFormatter: (Double) -> String = when (branchMetric) {
                            ComparisonMetric.BILLS -> { v -> "${v.toInt()}" }
                            ComparisonMetric.REVENUE, ComparisonMetric.AVG_TICKET -> Formatters::compactCurrency
                        }
                        val refTotal = if (branchMetric == ComparisonMetric.REVENUE) totalRevenue else null

                        // Metric Selector Chips
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ComparisonMetric.entries.forEach { metric ->
                                FilterChip(
                                    selected = branchMetric == metric,
                                    onClick = { branchMetric = metric },
                                    label = { Text(metric.label) }
                                )
                            }
                        }

                        if (branchComparison.isNotEmpty()) {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Branch Visual Comparison",
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        StatusPill(
                                            text = "${branchComparison.size} shops",
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    VerticalColumnChart(
                                        items = branchComparison.take(5),
                                        barColors = listOf(
                                            MaterialTheme.colorScheme.primary,
                                            customColors.success,
                                            MaterialTheme.colorScheme.tertiary,
                                            customColors.warning,
                                            MaterialTheme.colorScheme.secondary
                                        ),
                                        compactFormatter = compactMetricFormatter,
                                        detailFormatter = metricFormatter
                                    )
                                }
                            }

                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = "Branch Ranking (${branchMetric.label})",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    HorizontalComparisonBars(
                                        items = branchComparison,
                                        barColor = MaterialTheme.colorScheme.primary,
                                        showRank = true,
                                        totalReference = refTotal,
                                        valueFormatter = metricFormatter
                                    )
                                }
                            }
                        }
                    }

                    AnalyticsComparisonTab.WORKERS -> {
                        val metricFormatter: (Double) -> String = when (workerMetric) {
                            ComparisonMetric.BILLS -> { v -> "${v.toInt()} bills" }
                            ComparisonMetric.REVENUE, ComparisonMetric.AVG_TICKET -> Formatters::currency
                        }
                        val refTotal = if (workerMetric == ComparisonMetric.REVENUE) totalRevenue else null

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ComparisonMetric.entries.forEach { metric ->
                                FilterChip(
                                    selected = workerMetric == metric,
                                    onClick = { workerMetric = metric },
                                    label = { Text(metric.label) }
                                )
                            }
                        }

                        val topWorker = workerComparison.firstOrNull()
                        if (topWorker != null) {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                FlowRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = if (compactHeader) Modifier.fillMaxWidth() else Modifier.weight(1f, fill = false)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.EmojiEvents,
                                            contentDescription = "Top worker",
                                            tint = customColors.warning,
                                            modifier = Modifier.size(30.dp)
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column {
                                            Text(
                                                text = "Top Performer (${workerMetric.label})",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = topWorker.label,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (!topWorker.subtitle.isNullOrBlank()) {
                                                Text(
                                                    text = topWorker.subtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = metricFormatter(topWorker.value),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = customColors.success
                                    )
                                }
                            }
                        }

                        if (workerComparison.isNotEmpty()) {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Staff Comparison",
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        StatusPill(
                                            text = "${workerComparison.size} active",
                                            color = customColors.success
                                        )
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    HorizontalComparisonBars(
                                        items = workerComparison,
                                        barColor = customColors.success,
                                        showRank = true,
                                        totalReference = refTotal,
                                        valueFormatter = metricFormatter
                                    )
                                }
                            }
                        }
                    }

                    AnalyticsComparisonTab.CATALOG -> {
                        if (categoryMix.isNotEmpty()) {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Filled.Category,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text("Category Revenue Mix", style = MaterialTheme.typography.titleMedium)
                                        }
                                        StatusPill(
                                            text = "${categoryMix.size} categories",
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    VerticalColumnChart(
                                        items = categoryMix,
                                        barColors = listOf(
                                            MaterialTheme.colorScheme.primary,
                                            customColors.success,
                                            MaterialTheme.colorScheme.tertiary,
                                            customColors.warning
                                        )
                                    )
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ProductMetric.entries.forEach { metric ->
                                FilterChip(
                                    selected = productMetric == metric,
                                    onClick = { productMetric = metric },
                                    label = { Text(metric.label) }
                                )
                            }
                        }

                        if (productComparison.isNotEmpty()) {
                            val itemFormatter: (Double) -> String = if (productMetric == ProductMetric.UNITS) {
                                { v -> "${v.toInt()} units" }
                            } else {
                                Formatters::currency
                            }
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Top Items (${productMetric.label})",
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        StatusPill(
                                            text = "Top ${productComparison.size}",
                                            color = MaterialTheme.colorScheme.tertiary
                                        )
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    HorizontalComparisonBars(
                                        items = productComparison,
                                        barColor = MaterialTheme.colorScheme.tertiary,
                                        showRank = true,
                                        totalReference = if (productMetric == ProductMetric.REVENUE) totalRevenue else null,
                                        valueFormatter = itemFormatter
                                    )
                                }
                            }
                        }
                    }

                    AnalyticsComparisonTab.PAYMENTS -> {
                        if (paymentSlices.isNotEmpty()) {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Filled.PieChart,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text("Payment Mode Share", style = MaterialTheme.typography.titleMedium)
                                        }
                                        StatusPill(
                                            text = "${paymentSlices.size} modes",
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                    Spacer(Modifier.height(14.dp))
                                    PaymentDonutChart(slices = paymentSlices)
                                }
                            }
                        }

                        if (paymentAvgTicketComparison.isNotEmpty()) {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text("Avg Ticket Size by Payment Mode", style = MaterialTheme.typography.titleMedium)
                                    Spacer(Modifier.height(12.dp))
                                    HorizontalComparisonBars(
                                        items = paymentAvgTicketComparison,
                                        barColor = MaterialTheme.colorScheme.secondary,
                                        showRank = false
                                    )
                                }
                            }
                        }

                        // Gross vs Discounts Impact Analysis
                        val discountPct = if (grossRevenue > 0.0) (totalDiscounts / grossRevenue) * 100.0 else 0.0
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Filled.Percent,
                                            contentDescription = null,
                                            tint = customColors.warning,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Net Sales vs Discounts", style = MaterialTheme.typography.titleMedium)
                                    }
                                    StatusPill(
                                        text = "${"%.1f".format(Locale.US, discountPct)}% disc",
                                        color = customColors.warning
                                    )
                                }
                                Spacer(Modifier.height(12.dp))
                                RatioBreakdownBar(
                                    segments = listOf(
                                        ChartSlice("Net Collected", totalRevenue, customColors.success),
                                        ChartSlice("Discounts", totalDiscounts, customColors.warning)
                                    )
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "$discountedBillsCount of $totalBills bills included a discount • Gross billed: ${Formatters.currency(grossRevenue)}",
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
        }
    }
}

@Composable
private fun CompactStatTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun buildWeekdayChartPoints(sales: List<Sale>): List<ChartPoint> {
    if (sales.isEmpty()) return emptyList()
    val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val orderedDays = listOf(
        Calendar.MONDAY to "Mon",
        Calendar.TUESDAY to "Tue",
        Calendar.WEDNESDAY to "Wed",
        Calendar.THURSDAY to "Thu",
        Calendar.FRIDAY to "Fri",
        Calendar.SATURDAY to "Sat",
        Calendar.SUNDAY to "Sun"
    )
    val buckets = linkedMapOf<Int, MutableList<Sale>>()
    orderedDays.forEach { (day, _) -> buckets[day] = mutableListOf() }

    sales.forEach { sale ->
        val parsed = try { parser.parse(sale.date) } catch (_: Exception) { null }
        if (parsed != null) {
            val cal = Calendar.getInstance().apply { time = parsed }
            buckets[cal.get(Calendar.DAY_OF_WEEK)]?.add(sale)
        }
    }

    val nonEmpty = orderedDays.filter { (day, _) -> buckets[day].orEmpty().isNotEmpty() }
    if (nonEmpty.isEmpty()) return emptyList()

    return orderedDays.map { (day, label) ->
        val list = buckets[day].orEmpty()
        ChartPoint(
            label = label,
            value = list.sumOf { it.amount },
            subtitle = "${list.size} bills"
        )
    }
}

private fun daysAgoDateString(daysAgo: Int): String {
    val cal = Calendar.getInstance()
    cal.add(Calendar.DAY_OF_YEAR, -daysAgo)
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
}
