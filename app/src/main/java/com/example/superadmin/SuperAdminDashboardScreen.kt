package com.example.superadmin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.SupervisorAccount
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import com.example.firebase.AdminAccount
import com.example.firebase.AdminStatus
import com.example.firebase.AppConfig
import com.example.firebase.BillPulseRepository
import com.example.firebase.SaleRecord
import com.example.firebase.Shop
import com.example.firebase.Worker
import com.example.firebase.Workspace
import com.example.share.InviteShareApkCard
import com.example.theme.LocalBillPulseColors
import com.example.theme.MonoFontFamily
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.Formatters
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientHeader
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.MiniSparklineChart
import com.example.ui.components.StatusPill
import com.example.ui.components.responsiveHorizontalPadding
import com.example.update.AppUpdateChecker
import com.example.update.AppUpdateReport
import com.example.update.AppUpdateStatusBannerCard

private data class SuperAdminModuleSpec(
    val label: String,
    val caption: String,
    val icon: ImageVector,
    val accentColor: Color,
    val testTag: String,
    val onClick: () -> Unit
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SuperAdminDashboardScreen(
    workspace: Workspace,
    appConfig: AppConfig,
    admins: List<AdminAccount>,
    workspaces: List<Workspace>,
    shops: List<Shop>,
    workers: List<Worker>,
    sales: List<SaleRecord>,
    onNavigateAdmins: () -> Unit,
    onNavigateShops: () -> Unit,
    onNavigateWorkers: () -> Unit,
    onNavigateProducts: () -> Unit,
    onNavigateAnalytics: () -> Unit,
    onNavigateReports: () -> Unit,
    onNavigateControl: () -> Unit,
    onNavigateHistory: () -> Unit = {},
    updateReport: AppUpdateReport? = null,
    isCheckingUpdate: Boolean = false,
    onCheckUpdate: () -> Unit = {},
    onOpenUpdateDetails: () -> Unit = {},
    onOpenInviteShareApk: (() -> Unit)? = null
) {
    val customColors = LocalBillPulseColors.current
    val effectiveUpdateReport = updateReport ?: remember(appConfig) {
        AppUpdateChecker.evaluateAppUpdateStatus(appConfig = appConfig)
    }
    val fontScale = LocalDensity.current.fontScale
    val today = remember { BillPulseRepository.todayString() }
    val month = remember { BillPulseRepository.monthString() }

    val todaySales = remember(sales, today) { sales.filter { it.sale.date == today } }
    val monthSales = remember(sales, month) { sales.filter { it.sale.month == month } }
    val todayTotal = remember(todaySales) { todaySales.sumOf { it.sale.amount } }
    val monthTotal = remember(monthSales) { monthSales.sumOf { it.sale.amount } }
    val totalAllTime = remember(sales) { sales.sumOf { it.sale.amount } }
    val avgTicket = remember(sales, totalAllTime) {
        if (sales.isNotEmpty()) totalAllTime / sales.size else 0.0
    }

    val sparklineValues = remember(sales) {
        sales.map { it.sale }
            .groupBy { it.date }
            .entries
            .sortedBy { it.key }
            .takeLast(7)
            .map { entry -> entry.value.sumOf { it.amount } }
    }

    val activeAdminsCount = remember(admins) { admins.count { it.isAccessAllowed() } }
    val activeShopsCount = remember(shops) { shops.count { it.status == "ACTIVE" } }
    val activeWorkersCount = remember(workers) { workers.count { it.status == "ACTIVE" } }
    val deleteRequestCount = remember(shops, workers) {
        shops.count { it.deleteRequested } + workers.count { it.deleteRequested }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        GradientHeader(
            title = "${Formatters.greetingForHour()}, Super Admin",
            subtitle = "Single Super Admin Control Center",
            badgeText = if (appConfig.maintenanceMode) "GLOBAL LOCK ON" else "SUPER ADMIN"
        )

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            val hPad = responsiveHorizontalPadding(maxWidth)
            val stackKpis = maxWidth < 320.dp || (maxWidth < 400.dp && fontScale >= 1.5f) || (maxWidth < 460.dp && fontScale >= 1.85f)
            val hubCols = if (maxWidth < 320.dp || (maxWidth < 380.dp && fontScale >= 1.35f) || (maxWidth < 440.dp && fontScale >= 1.65f)) 2 else 3
            val compactButtons = maxWidth < 350.dp || fontScale >= 1.4f
            val compactAdminCard = maxWidth < 360.dp && fontScale >= 1.5f

            val modules = listOf(
                SuperAdminModuleSpec("Admins", "$activeAdminsCount active", Icons.Filled.SupervisorAccount, MaterialTheme.colorScheme.primary, "super_quick_admins", onNavigateAdmins),
                SuperAdminModuleSpec("Shops", "$activeShopsCount active", Icons.Filled.Storefront, customColors.success, "super_quick_shops", onNavigateShops),
                SuperAdminModuleSpec("Workers", "$activeWorkersCount staff", Icons.Filled.Groups, MaterialTheme.colorScheme.tertiary, "super_quick_workers", onNavigateWorkers),
                SuperAdminModuleSpec("Products", "Catalog", Icons.Filled.Inventory2, MaterialTheme.colorScheme.secondary, "super_quick_products", onNavigateProducts),
                SuperAdminModuleSpec("Reports", "Exports", Icons.Filled.Assessment, customColors.warning, "super_quick_reports", onNavigateReports),
                SuperAdminModuleSpec("Control", "Global Lock", Icons.Filled.Security, MaterialTheme.colorScheme.error, "super_quick_control", onNavigateControl)
            )

            LazyColumn(
                contentPadding = PaddingValues(horizontal = hPad, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("super_admin_dashboard_list")
            ) {
                // 1. Platform Revenue Pulse Card
                item {
                    GlassCard(
                        onClick = onNavigateAnalytics,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("super_admin_pulse_card")
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f, fill = false)) {
                                    Text(
                                        text = "Platform Revenue Today",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = Formatters.currency(todayTotal),
                                        style = MaterialTheme.typography.headlineMedium.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                StatusPill(
                                    text = "${todaySales.size} bills today",
                                    color = customColors.success
                                )
                            }

                            if (sparklineValues.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                MiniSparklineChart(
                                    values = sparklineValues,
                                    lineColor = customColors.success,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                )
                            }

                            Spacer(Modifier.height(12.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                            Spacer(Modifier.height(10.dp))

                            if (compactButtons) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        SuperStatColumn("This Month", Formatters.compactCurrency(monthTotal), Modifier.weight(1f))
                                        SuperStatColumn("Avg Ticket", Formatters.compactCurrency(avgTicket), Modifier.weight(1f))
                                    }
                                    FilledTonalButton(
                                        onClick = onNavigateAnalytics,
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        Text("Analytics", style = MaterialTheme.typography.labelMedium)
                                        Spacer(Modifier.width(4.dp))
                                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Open Analytics", modifier = Modifier.size(16.dp))
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SuperStatColumn("This Month", Formatters.compactCurrency(monthTotal), Modifier.weight(1f))
                                    SuperStatColumn("Avg Ticket", Formatters.compactCurrency(avgTicket), Modifier.weight(1f))
                                    FilledTonalButton(
                                        onClick = onNavigateAnalytics,
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Analytics", style = MaterialTheme.typography.labelMedium)
                                        Spacer(Modifier.width(4.dp))
                                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Open Analytics", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Hierarchy Snapshot KPIs
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val kpiList = listOf(
                            Triple("Licensed Admins", admins.size.toString(), Icons.Filled.SupervisorAccount) to (MaterialTheme.colorScheme.primary to "$activeAdminsCount active"),
                            Triple("Workspaces", workspaces.size.coerceAtLeast(1).toString(), Icons.Filled.Business) to (MaterialTheme.colorScheme.secondary to if (deleteRequestCount > 0) "$deleteRequestCount del req" else "1 Super Admin"),
                            Triple("Total Shops", shops.size.toString(), Icons.Filled.Storefront) to (customColors.success to "$activeShopsCount active"),
                            Triple("Total Workers", workers.size.toString(), Icons.Filled.Groups) to (MaterialTheme.colorScheme.tertiary to "$activeWorkersCount active")
                        )
                        if (stackKpis) {
                            kpiList.forEach { (main, style) ->
                                KpiMetricCard(
                                    label = main.first,
                                    value = main.second,
                                    icon = main.third,
                                    accentColor = style.first,
                                    subtitle = style.second,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            kpiList.chunked(2).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    rowItems.forEach { (main, style) ->
                                        KpiMetricCard(
                                            label = main.first,
                                            value = main.second,
                                            icon = main.third,
                                            accentColor = style.first,
                                            subtitle = style.second,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Super Admin Command Hub
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Super Admin Hub",
                            style = MaterialTheme.typography.titleMedium
                        )
                        modules.chunked(hubCols).forEach { rowModules ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowModules.forEach { mod ->
                                    SuperModuleTile(
                                        label = mod.label,
                                        caption = mod.caption,
                                        icon = mod.icon,
                                        accentColor = mod.accentColor,
                                        onClick = mod.onClick,
                                        modifier = Modifier.weight(1f).testTag(mod.testTag)
                                    )
                                }
                                repeat(hubCols - rowModules.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                // 4. Admins Directory Preview
                item {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Authorized Admins (${admins.size})",
                            style = MaterialTheme.typography.titleMedium
                        )
                        TextButton(
                            onClick = onNavigateAdmins,
                            modifier = Modifier.testTag("manage_all_admins_button")
                        ) {
                            Text("Manage All")
                        }
                    }
                }

                if (admins.isEmpty()) {
                    item {
                        EmptyStateBanner(
                            title = "Add Your First Admin",
                            subtitle = "Authorize Admin Google accounts so they can log in, create shops, and manage workers."
                        )
                    }
                } else {
                    items(admins.take(5), key = { it.id }) { admin ->
                        val resolvedUid = admin.adminUid.ifBlank {
                            workspaces.firstOrNull { it.ownerEmail.equals(admin.email, ignoreCase = true) }?.ownerId.orEmpty()
                        }
                        val adminShops = remember(shops, resolvedUid) {
                            if (resolvedUid.isBlank()) 0 else shops.count { it.ownerId == resolvedUid }
                        }
                        val adminWorkers = remember(workers, resolvedUid) {
                            if (resolvedUid.isBlank()) 0 else workers.count { it.ownerId == resolvedUid }
                        }
                        GlassCard(
                            onClick = onNavigateAdmins,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val licStatus = admin.effectiveLicenseStatus()
                            if (compactAdminCard) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = admin.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        StatusPill(
                                            text = if (admin.isAccessAllowed()) "Licensed" else licStatus.label,
                                            color = if (admin.isAccessAllowed()) customColors.success else MaterialTheme.colorScheme.error
                                        )
                                    }
                                    Text(
                                        text = "${admin.businessName} • ${admin.email}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (resolvedUid.isBlank()) "Pending Sign-In • ${licStatus.label}"
                                        else "$adminShops shops • $adminWorkers workers • ${licStatus.label}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = admin.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${admin.businessName} • ${admin.email}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (resolvedUid.isBlank()) "Pending Sign-In • ${licStatus.label}"
                                            else "$adminShops shops • $adminWorkers workers • ${licStatus.label}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    StatusPill(
                                        text = if (admin.isAccessAllowed()) "Licensed" else licStatus.label,
                                        color = if (admin.isAccessAllowed()) customColors.success else MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. Recent Platform Sales Footer Link
                if (sales.isNotEmpty()) {
                    item {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Total Platform Bills: ${sales.size}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                            TextButton(onClick = onNavigateHistory) {
                                Text("Billing History")
                            }
                        }
                    }
                }

                item {
                    AppUpdateStatusBannerCard(
                        report = effectiveUpdateReport,
                        isChecking = isCheckingUpdate,
                        onCheckNow = onCheckUpdate,
                        onOpenDetails = onOpenUpdateDetails
                    )
                }

                if (onOpenInviteShareApk != null) {
                    item {
                        InviteShareApkCard(
                            businessName = workspace.businessName,
                            downloadUrl = effectiveUpdateReport.downloadUrl,
                            onOpenInviteDialog = onOpenInviteShareApk
                        )
                    }
                }

                item { Spacer(Modifier.height(8.dp)) }
            }
        }
    }
}

@Composable
private fun SuperStatColumn(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun SuperModuleTile(
    label: String,
    caption: String,
    icon: ImageVector,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        onClick = onClick,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = accentColor,
                    modifier = Modifier.size(21.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}
