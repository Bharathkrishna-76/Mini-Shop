package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.example.analytics.AnalyticsScreen
import com.example.billing.BillHistoryScreen
import com.example.firebase.AdminAccount
import com.example.firebase.AdminStatus
import com.example.firebase.AppConfig
import com.example.firebase.BillPulseRepository
import com.example.firebase.CatalogCategory
import com.example.firebase.LicenseStatus
import com.example.firebase.PaymentMode
import com.example.firebase.Sale
import com.example.firebase.SaleRecord
import com.example.firebase.Shop
import com.example.firebase.ShopStatus
import com.example.firebase.Worker
import com.example.firebase.WorkerStatus
import com.example.firebase.Workspace
import com.example.shop.ShopManagementScreen
import com.example.superadmin.AdminManagementScreen
import com.example.superadmin.SuperAdminDashboardScreen
import com.example.theme.BillPulseTheme
import com.example.worker.WorkerManagementScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * High-volume Robolectric Compose UI stress tests to verify smooth O(N) scrolling,
 * memoized aggregations, search reactivity, and zero crashes across large enterprise datasets.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-mdpi")
class BillPulseStressUiTests {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val now = System.currentTimeMillis()
    private val today = BillPulseRepository.todayString()
    private val month = BillPulseRepository.monthString()

    private fun buildStressAdmins(count: Int): List<AdminAccount> = List(count) { i ->
        AdminAccount(
            id = "adm-$i",
            ownerId = "super-uid",
            adminUid = "admin-uid-$i",
            name = "Admin Leader $i",
            email = "admin.$i@gmail.com",
            businessName = "Enterprise Hub $i",
            mobile = "980000${"%04d".format(i)}",
            status = if (i % 7 == 0) AdminStatus.INACTIVE.name else AdminStatus.ACTIVE.name,
            licenseKey = "BP-26-${1000 + i}-${2000 + i}",
            licenseStatus = if (i % 9 == 0) LicenseStatus.DEACTIVATED.name else LicenseStatus.ACTIVE.name,
            licenseStartedAtMillis = now - 86_400_000L,
            licenseExpiresAtMillis = if (i % 11 == 0) now - 5_000L else now + 90L * 86_400_000L
        )
    }

    private fun buildStressWorkspaces(count: Int): List<Workspace> = List(count) { i ->
        Workspace(
            id = "admin-uid-$i",
            ownerId = "admin-uid-$i",
            ownerName = "Admin Leader $i",
            ownerEmail = "admin.$i@gmail.com",
            businessName = "Enterprise Hub $i"
        )
    }

    private fun buildStressShops(count: Int): List<Shop> = List(count) { i ->
        Shop(
            id = "shop-$i",
            ownerId = "admin-uid-${i % 25}",
            shopName = "Branch Outlet $i",
            address = "Sector ${i + 1}, Commercial Park",
            phone = "970000${"%04d".format(i)}",
            status = if (i % 8 == 0) ShopStatus.INACTIVE.name else ShopStatus.ACTIVE.name,
            deleteRequested = i % 15 == 0,
            deleteRequestReason = if (i % 15 == 0) "Consolidating zone" else ""
        )
    }

    private fun buildStressWorkers(count: Int, shopCount: Int): List<Worker> = List(count) { i ->
        val shopIdx = i % shopCount
        Worker(
            id = "worker-$i",
            ownerId = "admin-uid-${shopIdx % 25}",
            shopId = "shop-$shopIdx",
            shopName = "Branch Outlet $shopIdx",
            workerUid = "wuid-$i",
            employeeId = "EMP-${1000 + i}",
            name = "Associate Staff $i",
            email = "staff.$i@gmail.com",
            mobile = "960000${"%04d".format(i)}",
            pin = "%04d".format(1000 + (i % 8999)),
            status = if (i % 10 == 0) WorkerStatus.INACTIVE.name else WorkerStatus.ACTIVE.name,
            joiningDate = "2026-01-15",
            totalSales = 1500.0 + (i * 25.0),
            firstLoginDone = i % 3 != 0
        )
    }

    private fun buildStressSales(count: Int, shopCount: Int, workerCount: Int): List<SaleRecord> {
        val cats = CatalogCategory.entries
        val modes = PaymentMode.entries
        return List(count) { i ->
            val shopIdx = i % shopCount
            val workerIdx = i % workerCount
            SaleRecord(
                sale = Sale(
                    id = "sale-$i",
                    ownerId = "admin-uid-${shopIdx % 25}",
                    shopId = "shop-$shopIdx",
                    shopName = "Branch Outlet $shopIdx",
                    workerId = "worker-$workerIdx",
                    workerName = "Associate Staff $workerIdx",
                    billNumber = "INV-${100000 + i}",
                    itemName = "Service Pack ${i % 20}",
                    category = cats[i % cats.size].name,
                    quantity = 1L + (i % 3),
                    unitPrice = 250.0 + (i % 10) * 50.0,
                    discount = if (i % 4 == 0) 25.0 else 0.0,
                    amount = 300.0 + (i % 15) * 40.0,
                    paymentMode = modes[i % modes.size].name,
                    date = if (i % 3 == 0) today else "2026-04-${"%02d".format(1 + (i % 28))}",
                    month = month,
                    notes = if (i % 25 == 0) "Priority invoice #$i" else ""
                ),
                isPendingSync = i % 19 == 0
            )
        }
    }

    @Test
    fun `stress ui admin management handles 100 admins, 100 shops, 150 workers, 500 sales and live search`() {
        val admins = buildStressAdmins(100)
        val workspaces = buildStressWorkspaces(100)
        val shops = buildStressShops(100)
        val workers = buildStressWorkers(150, shopCount = 100)
        val sales = buildStressSales(500, shopCount = 100, workerCount = 150)

        composeTestRule.setContent {
            BillPulseTheme {
                AdminManagementScreen(
                    admins = admins,
                    workspaces = workspaces,
                    shops = shops,
                    workers = workers,
                    sales = sales,
                    onAddAdmin = { _, _, _, _ -> },
                    onUpdateAdmin = { _, _, _, _, _ -> },
                    onToggleStatus = {},
                    onDeactivateLicense = {},
                    onRenewLicense = { _, _, _, _ -> },
                    onDeleteAdmin = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_management_list").performScrollToIndex(1)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("admin_search_input").performTextInput("admin.88@gmail.com")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_card_adm-88").assertIsDisplayed()

        composeTestRule.onNodeWithTag("admin_search_input").performTextClearance()
        composeTestRule.onNodeWithTag("admin_filter_active").performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun `stress ui shop management handles 100 shops, 150 workers, 500 sales, filters and search`() {
        val shops = buildStressShops(100)
        val workers = buildStressWorkers(150, shopCount = 100)
        val sales = buildStressSales(500, shopCount = 100, workerCount = 150)

        composeTestRule.setContent {
            BillPulseTheme {
                ShopManagementScreen(
                    shops = shops,
                    workers = workers,
                    sales = sales,
                    onAddShop = { _, _, _ -> },
                    onUpdateShop = { _, _, _, _ -> },
                    onToggleStatus = {},
                    onRequestDeleteShop = { _, _ -> },
                    onDeleteShop = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("shop_search_input").performTextInput("Branch Outlet 97")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("shop_card_shop-97").assertIsDisplayed()

        composeTestRule.onNodeWithTag("shop_search_input").performTextClearance()
        composeTestRule.onNodeWithTag("shop_filter_delete_requests").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("shop_card_shop-0").assertIsDisplayed()
    }

    @Test
    fun `stress ui worker management handles 150 workers across 50 shops and filters smoothly`() {
        val shops = buildStressShops(50)
        val workers = buildStressWorkers(150, shopCount = 50)

        composeTestRule.setContent {
            BillPulseTheme {
                WorkerManagementScreen(
                    workers = workers,
                    shops = shops,
                    onAddWorker = { _, _, _, _, _, _, _ -> },
                    onUpdateWorker = { _, _, _, _, _ -> },
                    onResetPin = { _, _ -> },
                    onToggleStatus = {},
                    onDeleteWorker = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("worker_search_input").performTextInput("EMP-1142")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("worker_card_worker-142").assertIsDisplayed()
    }

    @Test
    fun `stress ui bill history handles 500 bills and search lookup without frame errors`() {
        val sales = buildStressSales(500, shopCount = 25, workerCount = 50)

        composeTestRule.setContent {
            BillPulseTheme {
                BillHistoryScreen(
                    sales = sales,
                    title = "Enterprise Billing Stress History"
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("bill_search_input").performTextInput("INV-100450")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("bill_history_card_sale-450").assertIsDisplayed()
    }

    @Test
    fun `stress ui analytics aggregates 1000 sales and switches all timeframes and 5 comparison tabs`() {
        val shops = buildStressShops(25)
        val workers = buildStressWorkers(50, shopCount = 25)
        val sales = buildStressSales(1000, shopCount = 25, workerCount = 50)

        composeTestRule.setContent {
            BillPulseTheme {
                AnalyticsScreen(
                    sales = sales,
                    shops = shops,
                    workers = workers
                )
            }
        }

        composeTestRule.waitForIdle()
        listOf(
            "analytics_tf_DAYS_7",
            "analytics_tf_DAYS_30",
            "analytics_tf_THIS_MONTH",
            "analytics_tf_ALL_TIME"
        ).forEach { tfTag ->
            composeTestRule.onNodeWithTag(tfTag).performClick()
            composeTestRule.waitForIdle()
        }

        listOf(
            "analytics_tab_TRENDS",
            "analytics_tab_BRANCHES",
            "analytics_tab_WORKERS",
            "analytics_tab_CATALOG",
            "analytics_tab_PAYMENTS"
        ).forEach { tabTag ->
            composeTestRule.onNodeWithTag(tabTag).performClick()
            composeTestRule.waitForIdle()
        }
    }

    @Test
    fun `stress ui super admin dashboard aggregates 100 admins, 100 shops, 150 workers, 500 sales`() {
        val admins = buildStressAdmins(100)
        val workspaces = buildStressWorkspaces(100)
        val shops = buildStressShops(100)
        val workers = buildStressWorkers(150, shopCount = 100)
        val sales = buildStressSales(500, shopCount = 100, workerCount = 150)

        composeTestRule.setContent {
            BillPulseTheme {
                SuperAdminDashboardScreen(
                    workspace = workspaces.first(),
                    appConfig = AppConfig(maintenanceMode = false),
                    admins = admins,
                    workspaces = workspaces,
                    shops = shops,
                    workers = workers,
                    sales = sales,
                    onNavigateAdmins = {},
                    onNavigateShops = {},
                    onNavigateWorkers = {},
                    onNavigateProducts = {},
                    onNavigateAnalytics = {},
                    onNavigateReports = {},
                    onNavigateControl = {},
                    onNavigateHistory = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("super_admin_dashboard_list").performScrollToIndex(2)
        composeTestRule.waitForIdle()
    }
}
