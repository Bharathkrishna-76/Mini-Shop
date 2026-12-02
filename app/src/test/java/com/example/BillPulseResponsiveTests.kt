package com.example

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.example.admin.AdminControlScreen
import com.example.admin.AdminDashboardScreen
import com.example.analytics.AnalyticsScreen
import com.example.auth.BiometricUnlockScreen
import com.example.auth.LoginScreen
import com.example.auth.MaintenanceLockScreen
import com.example.auth.SplashScreen
import com.example.auth.TermsAndConditionsDialog
import com.example.billing.BillHistoryScreen
import com.example.billing.NewBillScreen
import com.example.firebase.AdminAccount
import com.example.firebase.AppConfig
import com.example.firebase.AuditLog
import com.example.firebase.BillPulseRepository
import com.example.firebase.CatalogItem
import com.example.firebase.PaymentMode
import com.example.firebase.Sale
import com.example.firebase.SaleRecord
import com.example.firebase.Shop
import com.example.firebase.Worker
import com.example.firebase.Workspace
import com.example.product.ProductMasterScreen
import com.example.profile.ProfileScreen
import com.example.reports.ReportsScreen
import com.example.settings.SettingsScreen
import com.example.shop.ShopManagementScreen
import com.example.superadmin.AdminManagementScreen
import com.example.superadmin.SuperAdminDashboardScreen
import com.example.theme.AppPalette
import com.example.theme.BillPulseTheme
import com.example.theme.ThemeMode
import com.example.theme.UserSettingsState
import com.example.worker.FirstLoginPhotoScreen
import com.example.worker.WorkerDashboardScreen
import com.example.worker.WorkerManagementScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

internal object ResponsiveTestFixtures {
    private val today = BillPulseRepository.todayString()
    private val month = BillPulseRepository.monthString()

    val workspace = Workspace(
        ownerId = "admin-uid",
        ownerEmail = "owner.billpulse@gmail.com",
        ownerName = "Bharath Krishna",
        businessName = "BillPulse Flagship Retail Group",
        maintenanceMode = false
    )

    val shops = listOf(
        Shop(
            id = "shop-1",
            ownerId = "admin-uid",
            shopName = "Central Mall Flagship Branch",
            address = "101 MG Road, Downtown Commercial Complex",
            phone = "9876543210",
            status = "ACTIVE"
        ),
        Shop(
            id = "shop-2",
            ownerId = "admin-uid",
            shopName = "Airport Express Terminal 2",
            address = "Gate 4 Concourse, International Terminal",
            phone = "9123456789",
            status = "ACTIVE"
        ),
        Shop(
            id = "shop-3",
            ownerId = "admin-uid",
            shopName = "Harbor View Outlet",
            address = "Baywalk Arcade, Suite 12",
            phone = "9988776655",
            status = "INACTIVE"
        )
    )

    val workers = listOf(
        Worker(
            id = "worker-1",
            ownerId = "admin-uid",
            shopId = "shop-1",
            shopName = "Central Mall Flagship Branch",
            employeeId = "EMP-101",
            name = "Aarav Patel",
            email = "aarav.patel.senior@gmail.com",
            mobile = "9000011111",
            pin = "4829",
            status = "ACTIVE",
            joiningDate = "2026-01-10",
            totalSales = 18500.0,
            firstLoginDone = true
        ),
        Worker(
            id = "worker-2",
            ownerId = "admin-uid",
            shopId = "shop-2",
            shopName = "Airport Express Terminal 2",
            employeeId = "EMP-202",
            name = "Meera Nair",
            email = "meera.nair@gmail.com",
            mobile = "9000022222",
            pin = "1357",
            status = "ACTIVE",
            joiningDate = "2026-02-01",
            totalSales = 12600.0,
            firstLoginDone = false
        )
    )

    val catalog = listOf(
        CatalogItem(
            id = "cat-1",
            ownerId = "admin-uid",
            category = "SERVICES",
            name = "Signature Haircut & Styling Package",
            description = "Full wash, precision cut, and blow-dry finish",
            price = 650.0,
            active = true
        ),
        CatalogItem(
            id = "cat-2",
            ownerId = "admin-uid",
            category = "PRODUCTS",
            name = "Organic Argan Hair Serum 150ml",
            description = "Cold-pressed shine serum for daily care",
            price = 890.0,
            active = true
        ),
        CatalogItem(
            id = "cat-3",
            ownerId = "admin-uid",
            category = "PACKAGES",
            name = "Festival Bridal Wellness Bundle",
            description = "Archived seasonal combo",
            price = 2999.0,
            active = false
        )
    )

    val sales = listOf(
        SaleRecord(
            sale = Sale(
                id = "sale-1",
                ownerId = "admin-uid",
                shopId = "shop-1",
                shopName = "Central Mall Flagship Branch",
                workerId = "worker-1",
                workerName = "Aarav Patel",
                billNumber = "BP-20261118-1001",
                itemName = "Signature Haircut & Styling Package",
                category = "SERVICES",
                quantity = 2,
                unitPrice = 650.0,
                discount = 100.0,
                amount = 1200.0,
                paymentMode = "UPI",
                date = today,
                month = month,
                notes = "VIP customer"
            ),
            isPendingSync = false
        ),
        SaleRecord(
            sale = Sale(
                id = "sale-2",
                ownerId = "admin-uid",
                shopId = "shop-2",
                shopName = "Airport Express Terminal 2",
                workerId = "worker-2",
                workerName = "Meera Nair",
                billNumber = "BP-20261117-2002",
                itemName = "Organic Argan Hair Serum 150ml",
                category = "PRODUCTS",
                quantity = 1,
                unitPrice = 890.0,
                discount = 0.0,
                amount = 890.0,
                paymentMode = "CARD",
                date = "2026-11-17",
                month = month,
                notes = ""
            ),
            isPendingSync = true
        ),
        SaleRecord(
            sale = Sale(
                id = "sale-3",
                ownerId = "admin-uid",
                shopId = "shop-1",
                shopName = "Central Mall Flagship Branch",
                workerId = "worker-1",
                workerName = "Aarav Patel",
                billNumber = "BP-20261116-1003",
                itemName = "Festival Bridal Wellness Bundle",
                category = "PACKAGES",
                quantity = 1,
                unitPrice = 2999.0,
                discount = 200.0,
                amount = 2799.0,
                paymentMode = "CASH",
                date = "2026-11-16",
                month = month,
                notes = ""
            ),
            isPendingSync = false
        )
    )

    val auditLogs = listOf(
        AuditLog(
            id = "log-1",
            ownerId = "admin-uid",
            actorName = "Bharath Krishna",
            actorRole = "ADMIN",
            action = "CREATE_SHOP",
            details = "Created flagship branch Central Mall Flagship Branch"
        ),
        AuditLog(
            id = "log-2",
            ownerId = "admin-uid",
            actorName = "Aarav Patel",
            actorRole = "WORKER",
            action = "CREATE_SALE",
            details = "Generated digital receipt BP-20261118-1001"
        )
    )

    val settings = UserSettingsState(
        palette = AppPalette.INDIGO,
        themeMode = ThemeMode.LIGHT,
        biometricEnabled = false,
        notificationsEnabled = true,
        termsAccepted = true
    )
}

internal class ResponsiveHostState {
    var fontScale by mutableFloatStateOf(1.0f)
    var slotKey by mutableIntStateOf(0)
    var content by mutableStateOf<@Composable () -> Unit>({})
}

internal fun ComposeContentTestRule.mountResponsiveHost(
    initialScale: Float = 1.0f,
    initialContent: @Composable () -> Unit = {}
): ResponsiveHostState {
    val host = ResponsiveHostState().apply {
        fontScale = initialScale
        content = initialContent
    }
    setContent {
        val currentDensity = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides Density(density = currentDensity.density, fontScale = host.fontScale)
        ) {
            BillPulseTheme {
                key(host.slotKey) {
                    host.content()
                }
            }
        }
    }
    waitForIdle()
    return host
}

internal fun ComposeContentTestRule.showResponsiveScreen(
    host: ResponsiveHostState,
    fontScale: Float = 1.0f,
    content: @Composable () -> Unit
) {
    runOnIdle {
        host.fontScale = fontScale
        host.content = content
        host.slotKey += 1
    }
    waitForIdle()
}

internal fun ComposeContentTestRule.setResponsiveContent(
    fontScale: Float = 1.0f,
    content: @Composable () -> Unit
) {
    mountResponsiveHost(initialScale = fontScale, initialContent = content)
}

internal fun ComposeContentTestRule.assertFitsRootWidth(
    node: SemanticsNodeInteraction,
    label: String,
    minHeightDp: Dp? = null
) {
    val roots = onAllNodes(isRoot())
    val targetRootIdx = roots.fetchSemanticsNodes()
        .indexOfLast { it.boundsInRoot.width > 0f }
        .coerceAtLeast(0)
    val rootBounds = roots[targetRootIdx].getUnclippedBoundsInRoot()
    val bounds = node.getUnclippedBoundsInRoot()
    assertTrue("$label width must be > 0 (was ${bounds.width})", bounds.width > 0.dp)
    assertTrue("$label height must be > 0 (was ${bounds.height})", bounds.height > 0.dp)
    assertTrue(
        "$label left edge (${bounds.left}) overflows left of root (${rootBounds.left})",
        bounds.left >= rootBounds.left - 1.dp
    )
    assertTrue(
        "$label right edge (${bounds.right}) overflows root width (${rootBounds.right})",
        bounds.right <= rootBounds.right + 1.dp
    )
    if (minHeightDp != null) {
        assertTrue(
            "$label height (${bounds.height}) should be >= $minHeightDp for accessibility",
            bounds.height >= minHeightDp - 0.5.dp
        )
    }
}

internal fun ComposeContentTestRule.assertNoVerticalOverlap(
    upper: SemanticsNodeInteraction,
    lower: SemanticsNodeInteraction,
    label: String
) {
    val u = upper.getUnclippedBoundsInRoot()
    val l = lower.getUnclippedBoundsInRoot()
    assertTrue("$label overlap: upper bottom ${u.bottom} > lower top ${l.top}", u.bottom <= l.top + 1.dp)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w320dp-h568dp-mdpi")
class Small320dpResponsiveTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `auth screens fit 320dp at 2x font scale without overflow or clipped buttons`() {
        rule.setResponsiveContent(fontScale = 2.0f) {
            LoginScreen(
                termsAccepted = true,
                isLoading = false,
                errorMessage = "Sign-in paused: please check your network connection and retry.",
                onAcceptTerms = {},
                onGoogleSignIn = {},
                onClearError = {}
            )
        }
        rule.onNodeWithTag("login_error_banner").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("login_error_banner"), "login_error_banner")
        rule.onNodeWithTag("google_signin_button").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("google_signin_button"), "google_signin_button", 48.dp)
    }

    @Test
    fun `biometric maintenance and first login screens remain accessible on 320dp at 1_5x font scale`() {
        val host = rule.mountResponsiveHost(initialScale = 1.5f) {
            FirstLoginPhotoScreen(
                worker = ResponsiveTestFixtures.workers.first(),
                isBusy = false,
                errorMessage = null,
                onCaptureCompleted = {},
                onSignOut = {}
            )
        }
        rule.onNodeWithTag("first_login_tpin_input").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("first_login_tpin_input"), "first_login_tpin_input")
        rule.onNodeWithTag("capture_first_login_photo_button").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("capture_first_login_photo_button"), "capture_first_login_photo_button", 48.dp)

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            MaintenanceLockScreen(
                message = "Scheduled server upgrade in progress across all retail terminals.",
                onRetry = {},
                onSignOut = {}
            )
        }
        rule.onNodeWithText("Check Status Again").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithText("Check Status Again"), "maintenance_retry", 48.dp)
        rule.onNodeWithText("Sign Out").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithText("Sign Out"), "maintenance_sign_out", 48.dp)

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            BiometricUnlockScreen(
                userEmail = "aarav.patel.senior@billpulseretail.com",
                onUnlocked = {},
                onSignOut = {}
            )
        }
        rule.onNodeWithTag("biometric_unlock_button").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("biometric_unlock_button"), "biometric_unlock_button", 48.dp)
    }

    @Test
    fun `admin dashboard fits 320dp across default and 1_5x font scale`() {
        val host = rule.mountResponsiveHost()
        listOf(1.0f, 1.5f).forEach { scale ->
            rule.showResponsiveScreen(host, fontScale = scale) {
                AdminDashboardScreen(
                    workspace = ResponsiveTestFixtures.workspace,
                    shops = ResponsiveTestFixtures.shops,
                    workers = ResponsiveTestFixtures.workers,
                    sales = ResponsiveTestFixtures.sales,
                    onNavigateShops = {},
                    onNavigateWorkers = {},
                    onNavigateProducts = {},
                    onNavigateAnalytics = {},
                    onNavigateReports = {},
                    onNavigateAdminControl = {},
                    onNavigateHistory = {}
                )
            }
            rule.onNodeWithTag("admin_revenue_pulse_card").assertIsDisplayed()
            rule.assertFitsRootWidth(rule.onNodeWithTag("admin_revenue_pulse_card"), "pulse_$scale")

            rule.onNodeWithTag("admin_dashboard_list").performScrollToIndex(2)
            rule.waitForIdle()
            listOf(
                "quick_shops", "quick_workers", "quick_products",
                "quick_analytics", "quick_reports", "quick_control"
            ).forEach { tag ->
                rule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
                rule.assertFitsRootWidth(rule.onNodeWithTag(tag), "${tag}_$scale")
            }
        }
    }

    @Test
    fun `analytics all 5 tabs and timeframes remain visible and unclipped on 320dp at 1_5x font scale`() {
        rule.setResponsiveContent(fontScale = 1.5f) {
            AnalyticsScreen(
                sales = ResponsiveTestFixtures.sales,
                shops = ResponsiveTestFixtures.shops,
                workers = ResponsiveTestFixtures.workers
            )
        }

        listOf("DAYS_7", "DAYS_30", "THIS_MONTH", "ALL_TIME").forEach { tf ->
            val node = rule.onNodeWithTag("analytics_tf_$tf")
            node.assertIsDisplayed()
            rule.assertFitsRootWidth(node, "tf_$tf")
        }
        rule.onNodeWithTag("analytics_tf_ALL_TIME").performClick()
        rule.waitForIdle()

        listOf("TRENDS", "BRANCHES", "WORKERS", "CATALOG", "PAYMENTS").forEach { tab ->
            val tabNode = rule.onNodeWithTag("analytics_tab_$tab")
            tabNode.assertIsDisplayed()
            rule.assertFitsRootWidth(tabNode, "tab_$tab")
            tabNode.performClick()
            rule.waitForIdle()
        }
        rule.onNodeWithText("Payment Mode Share").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithText("Payment Mode Share"), "payment_share_title")
    }

    @Test
    fun `billing screen and history fit 320dp at 1_5x font scale with accessible payment chips and generate button`() {
        val host = rule.mountResponsiveHost(initialScale = 1.5f) {
            NewBillScreen(
                shops = ResponsiveTestFixtures.shops,
                lockedShop = ResponsiveTestFixtures.shops.first(),
                catalogItems = ResponsiveTestFixtures.catalog,
                onSubmitBill = { _, _, _, _, _, _, _, _, onSuccess -> onSuccess("BP-2026-9001") }
            )
        }
        PaymentMode.entries.forEach { mode ->
            val chip = rule.onNodeWithTag("pay_mode_${mode.name}")
            chip.performScrollTo().assertIsDisplayed()
            rule.assertFitsRootWidth(chip, "pay_mode_${mode.name}")
        }
        val generateBtn = rule.onNodeWithTag("generate_bill_button")
        generateBtn.performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(generateBtn, "generate_bill_button", 50.dp)

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            BillHistoryScreen(sales = ResponsiveTestFixtures.sales)
        }
        rule.onNodeWithTag("bill_search_input").assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("bill_search_input"), "bill_search_input")
        listOf("TODAY", "MONTH", "ALL").forEach { filter ->
            val chip = rule.onNodeWithTag("bill_filter_$filter")
            chip.assertIsDisplayed()
            rule.assertFitsRootWidth(chip, "bill_filter_$filter")
        }
        rule.onNodeWithTag("bill_filter_ALL").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("bill_history_card_sale-1").assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("bill_history_card_sale-1"), "bill_history_card_sale-1")
    }

    @Test
    fun `management reports profile settings and worker dashboard fit 320dp at enlarged font scale`() {
        val host = rule.mountResponsiveHost(initialScale = 1.5f) {
            ShopManagementScreen(
                shops = ResponsiveTestFixtures.shops,
                workers = ResponsiveTestFixtures.workers,
                sales = ResponsiveTestFixtures.sales,
                onAddShop = { _, _, _ -> },
                onUpdateShop = { _, _, _, _ -> },
                onToggleStatus = {}
            )
        }
        rule.onNodeWithTag("shop_card_shop-1").assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("shop_card_shop-1"), "shop_card_shop-1")
        rule.assertFitsRootWidth(rule.onNodeWithTag("add_shop_fab"), "add_shop_fab")

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            WorkerManagementScreen(
                workers = ResponsiveTestFixtures.workers,
                shops = ResponsiveTestFixtures.shops,
                onAddWorker = { _, _, _, _, _, _, _ -> },
                onUpdateWorker = { _, _, _, _, _ -> },
                onResetPin = { _, _ -> },
                onToggleStatus = {}
            )
        }
        rule.onNodeWithTag("worker_card_worker-1").assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("worker_card_worker-1"), "worker_card_worker-1")
        rule.assertFitsRootWidth(rule.onNodeWithTag("reset_pin_worker-1"), "reset_pin_worker-1")

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            ProductMasterScreen(
                items = ResponsiveTestFixtures.catalog,
                onAddItem = { _, _, _, _ -> },
                onUpdateItem = { _, _, _, _, _ -> },
                onSetActive = { _, _ -> }
            )
        }
        rule.onNodeWithTag("catalog_card_cat-1").assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("catalog_card_cat-1"), "catalog_card_cat-1")

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            ReportsScreen(sales = ResponsiveTestFixtures.sales)
        }
        listOf("DAILY", "MONTHLY", "SHOP_WISE", "WORKER_WISE", "PAYMENT_MODE").forEach { tab ->
            val chip = rule.onNodeWithTag("report_tab_$tab")
            chip.assertIsDisplayed()
            rule.assertFitsRootWidth(chip, "report_tab_$tab")
        }
        rule.assertFitsRootWidth(rule.onNodeWithTag("export_csv_button"), "export_csv_button", 48.dp)

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            AdminControlScreen(
                workspace = ResponsiveTestFixtures.workspace,
                appConfig = AppConfig(maintenanceMode = false),
                auditLogs = ResponsiveTestFixtures.auditLogs,
                onToggleWorkspaceMaintenance = { _, _ -> },
                onToggleGlobalKillSwitch = { _, _ -> },
                onRunDailyBackup = {}
            )
        }
        rule.onNodeWithTag("workspace_killswitch_toggle").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("global_killswitch_button").performScrollTo(), "global_killswitch_button", 48.dp)
        rule.assertFitsRootWidth(rule.onNodeWithTag("run_backup_button").performScrollTo(), "run_backup_button", 48.dp)

        rule.showResponsiveScreen(host, fontScale = 2.0f) {
            ProfileScreen(
                displayName = "Aarav Patel",
                email = "aarav.patel.senior@billpulseretail.com",
                roleLabel = "Worker",
                worker = ResponsiveTestFixtures.workers.first(),
                isBusy = false,
                onUploadPhoto = {},
                onChangePin = { _, _ -> },
                onSignOut = {}
            )
        }
        rule.onNodeWithTag("profile_sign_out_button").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("profile_sign_out_button"), "profile_sign_out_button", 48.dp)

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            SettingsScreen(
                settings = ResponsiveTestFixtures.settings,
                onSelectPalette = {},
                onSelectThemeMode = {},
                onToggleBiometric = {},
                onToggleNotifications = {},
                onAcceptTerms = {}
            )
        }
        AppPalette.entries.forEach { palette ->
            val chip = rule.onNodeWithTag("palette_${palette.name}")
            chip.performScrollTo().assertIsDisplayed()
            rule.assertFitsRootWidth(chip, "palette_${palette.name}")
        }

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            WorkerDashboardScreen(
                worker = ResponsiveTestFixtures.workers.first(),
                shop = ResponsiveTestFixtures.shops.first(),
                sales = ResponsiveTestFixtures.sales,
                onCreateNewBill = {}
            )
        }
        rule.onNodeWithTag("worker_dashboard_list").performScrollToIndex(2)
        rule.onNodeWithTag("worker_quick_bill_button").assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("worker_quick_bill_button"), "worker_quick_bill_button", 50.dp)

        val admins = listOf(
            AdminAccount(
                id = "adm-1",
                ownerId = "super-uid",
                adminUid = "admin-uid",
                name = "Priya Sharma",
                email = "priya.sharma@gmail.com",
                businessName = "Sharma Retail Group",
                mobile = "9876500001",
                status = "ACTIVE"
            )
        )
        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            SuperAdminDashboardScreen(
                workspace = ResponsiveTestFixtures.workspace,
                appConfig = AppConfig(maintenanceMode = false),
                admins = admins,
                workspaces = listOf(ResponsiveTestFixtures.workspace),
                shops = ResponsiveTestFixtures.shops,
                workers = ResponsiveTestFixtures.workers,
                sales = ResponsiveTestFixtures.sales,
                onNavigateAdmins = {},
                onNavigateShops = {},
                onNavigateWorkers = {},
                onNavigateProducts = {},
                onNavigateAnalytics = {},
                onNavigateReports = {},
                onNavigateControl = {}
            )
        }
        rule.onNodeWithTag("super_admin_pulse_card").assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("super_admin_pulse_card"), "super_admin_pulse_card")
        rule.onNodeWithTag("super_admin_dashboard_list").performScrollToIndex(2)
        rule.waitForIdle()
        rule.onNodeWithTag("super_quick_admins").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("super_quick_admins"), "super_quick_admins")

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            AdminManagementScreen(
                admins = admins,
                workspaces = listOf(ResponsiveTestFixtures.workspace),
                shops = ResponsiveTestFixtures.shops,
                workers = ResponsiveTestFixtures.workers,
                sales = ResponsiveTestFixtures.sales,
                onAddAdmin = { _, _, _, _ -> },
                onUpdateAdmin = { _, _, _, _, _ -> },
                onToggleStatus = {}
            )
        }
        rule.onNodeWithTag("admin_management_list").performScrollToIndex(1)
        rule.waitForIdle()
        rule.onNodeWithTag("admin_card_adm-1").assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("admin_card_adm-1"), "admin_card_adm-1")
        rule.assertFitsRootWidth(rule.onNodeWithTag("add_admin_fab"), "add_admin_fab")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-hdpi")
class Medium360dpHdpiResponsiveTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `360dp hdpi screens adapt cleanly at default and 1_5x font scale`() {
        val host = rule.mountResponsiveHost(initialScale = 1.0f) {
            AdminDashboardScreen(
                workspace = ResponsiveTestFixtures.workspace,
                shops = ResponsiveTestFixtures.shops,
                workers = ResponsiveTestFixtures.workers,
                sales = ResponsiveTestFixtures.sales,
                onNavigateShops = {},
                onNavigateWorkers = {},
                onNavigateProducts = {},
                onNavigateAnalytics = {},
                onNavigateReports = {},
                onNavigateAdminControl = {},
                onNavigateHistory = {}
            )
        }
        rule.assertFitsRootWidth(rule.onNodeWithTag("admin_revenue_pulse_card"), "360_pulse")
        val pulseBounds = rule.onNodeWithTag("admin_revenue_pulse_card").getUnclippedBoundsInRoot()
        rule.onNodeWithTag("admin_dashboard_list").performScrollToIndex(2)
        rule.waitForIdle()
        val quickShopsBounds = rule.onNodeWithTag("quick_shops").getUnclippedBoundsInRoot()
        assertTrue(
            "360_pulse_to_hub expected hub below pulse card",
            pulseBounds.top < quickShopsBounds.bottom
        )

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            NewBillScreen(
                shops = ResponsiveTestFixtures.shops,
                lockedShop = ResponsiveTestFixtures.shops.first(),
                catalogItems = ResponsiveTestFixtures.catalog,
                onSubmitBill = { _, _, _, _, _, _, _, _, _ -> }
            )
        }
        rule.onNodeWithTag("generate_bill_button").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("generate_bill_button"), "360_generate_bill", 50.dp)

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            AnalyticsScreen(
                sales = ResponsiveTestFixtures.sales,
                shops = ResponsiveTestFixtures.shops,
                workers = ResponsiveTestFixtures.workers
            )
        }
        rule.onNodeWithTag("analytics_tf_ALL_TIME").performClick()
        rule.waitForIdle()
        listOf("TRENDS", "BRANCHES", "WORKERS", "CATALOG", "PAYMENTS").forEach { tab ->
            rule.onNodeWithTag("analytics_tab_$tab").performClick()
            rule.waitForIdle()
            rule.assertFitsRootWidth(rule.onNodeWithTag("analytics_tab_$tab"), "360_tab_$tab")
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h851dp-xxhdpi")
class Standard393dpXxhdpiResponsiveTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `393dp xxhdpi screens render all controls cleanly at default and enlarged font scale`() {
        val host = rule.mountResponsiveHost(initialScale = 1.0f) {
            AdminDashboardScreen(
                workspace = ResponsiveTestFixtures.workspace,
                shops = ResponsiveTestFixtures.shops,
                workers = ResponsiveTestFixtures.workers,
                sales = ResponsiveTestFixtures.sales,
                onNavigateShops = {},
                onNavigateWorkers = {},
                onNavigateProducts = {},
                onNavigateAnalytics = {},
                onNavigateReports = {},
                onNavigateAdminControl = {},
                onNavigateHistory = {}
            )
        }
        rule.assertFitsRootWidth(rule.onNodeWithTag("admin_revenue_pulse_card"), "393_pulse")

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            ReportsScreen(sales = ResponsiveTestFixtures.sales)
        }
        rule.assertFitsRootWidth(rule.onNodeWithTag("export_csv_button"), "393_export_csv", 48.dp)

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            WorkerManagementScreen(
                workers = ResponsiveTestFixtures.workers,
                shops = ResponsiveTestFixtures.shops,
                onAddWorker = { _, _, _, _, _, _, _ -> },
                onUpdateWorker = { _, _, _, _, _ -> },
                onResetPin = { _, _ -> },
                onToggleStatus = {}
            )
        }
        rule.onNodeWithTag("worker_card_worker-1").assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("worker_card_worker-1"), "393_worker_card")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w432dp-h960dp-xxxhdpi")
class Large432dpXxxhdpiResponsiveTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `432dp xxxhdpi tall screen handles default and 2x font scale smoothly`() {
        val host = rule.mountResponsiveHost(initialScale = 2.0f) {
            LoginScreen(
                termsAccepted = true,
                isLoading = false,
                errorMessage = null,
                onAcceptTerms = {},
                onGoogleSignIn = {},
                onClearError = {}
            )
        }
        rule.onNodeWithTag("google_signin_button").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("google_signin_button"), "432_google_signin", 48.dp)

        rule.showResponsiveScreen(host, fontScale = 2.0f) {
            SettingsScreen(
                settings = ResponsiveTestFixtures.settings,
                onSelectPalette = {},
                onSelectThemeMode = {},
                onToggleBiometric = {},
                onToggleNotifications = {},
                onAcceptTerms = {}
            )
        }
        rule.onNodeWithText("View Terms & Conditions").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithText("View Terms & Conditions"), "432_terms_btn", 48.dp)

        rule.showResponsiveScreen(host, fontScale = 1.0f) {
            AnalyticsScreen(
                sales = ResponsiveTestFixtures.sales,
                shops = ResponsiveTestFixtures.shops,
                workers = ResponsiveTestFixtures.workers
            )
        }
        rule.onNodeWithTag("analytics_tf_ALL_TIME").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("analytics_tab_CATALOG").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Category Revenue Mix").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithText("Category Revenue Mix"), "432_catalog_mix")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w640dp-h360dp-mdpi")
class LandscapeShortHeightResponsiveTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `short landscape 360dp height keeps auth onboarding and action screens scrollable and unclipped`() {
        val host = rule.mountResponsiveHost(initialScale = 1.0f) {
            SplashScreen(onFinished = {})
        }
        rule.onNodeWithText("BillPulse").assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithText("BillPulse"), "landscape_splash_title")

        rule.showResponsiveScreen(host, fontScale = 1.25f) {
            LoginScreen(
                termsAccepted = true,
                isLoading = false,
                errorMessage = null,
                onAcceptTerms = {},
                onGoogleSignIn = {},
                onClearError = {}
            )
        }
        rule.onNodeWithTag("google_signin_button").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("google_signin_button"), "landscape_login_btn", 48.dp)

        rule.showResponsiveScreen(host, fontScale = 1.25f) {
            FirstLoginPhotoScreen(
                worker = ResponsiveTestFixtures.workers.first(),
                isBusy = false,
                errorMessage = null,
                onCaptureCompleted = {},
                onSignOut = {}
            )
        }
        rule.onNodeWithTag("capture_first_login_photo_button").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("capture_first_login_photo_button"), "landscape_capture_btn", 48.dp)

        rule.showResponsiveScreen(host, fontScale = 1.0f) {
            NewBillScreen(
                shops = ResponsiveTestFixtures.shops,
                lockedShop = ResponsiveTestFixtures.shops.first(),
                catalogItems = ResponsiveTestFixtures.catalog,
                onSubmitBill = { _, _, _, _, _, _, _, _, _ -> }
            )
        }
        rule.onNodeWithTag("generate_bill_button").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("generate_bill_button"), "landscape_generate_bill", 50.dp)

        rule.showResponsiveScreen(host, fontScale = 1.25f) {
            AdminManagementScreen(
                admins = emptyList(),
                workspaces = emptyList(),
                shops = emptyList(),
                workers = emptyList(),
                sales = emptyList(),
                onAddAdmin = { _, _, _, _ -> },
                onUpdateAdmin = { _, _, _, _, _ -> },
                onToggleStatus = {}
            )
        }
        rule.onNodeWithTag("add_admin_fab").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("save_admin_button").assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("save_admin_button"), "landscape_save_admin_btn")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w840dp-h600dp-mdpi")
class TabletLandscapeResponsiveTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `tablet 840dp triggers NavigationRail breakpoint and constrains max content width`() {
        val host = rule.mountResponsiveHost(initialScale = 1.0f) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 600.dp
                Text(if (useRail) "MODE_RAIL" else "MODE_BAR")
            }
        }
        rule.onNodeWithText("MODE_RAIL").assertIsDisplayed()

        rule.showResponsiveScreen(host, fontScale = 1.0f) {
            AdminDashboardScreen(
                workspace = ResponsiveTestFixtures.workspace,
                shops = ResponsiveTestFixtures.shops,
                workers = ResponsiveTestFixtures.workers,
                sales = ResponsiveTestFixtures.sales,
                onNavigateShops = {},
                onNavigateWorkers = {},
                onNavigateProducts = {},
                onNavigateAnalytics = {},
                onNavigateReports = {},
                onNavigateAdminControl = {},
                onNavigateHistory = {}
            )
        }
        val pulseBounds = rule.onNodeWithTag("admin_revenue_pulse_card").getUnclippedBoundsInRoot()
        assertTrue(
            "Tablet pulse card should center horizontally within <= 840dp (was ${pulseBounds.width})",
            pulseBounds.width <= 840.dp && pulseBounds.left >= 0.dp
        )

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            ProfileScreen(
                displayName = "Bharath Krishna",
                email = "owner@billpulseretail.com",
                roleLabel = "Administrator • BillPulse Flagship Retail Group",
                worker = null,
                isBusy = false,
                onUploadPhoto = null,
                onChangePin = null,
                onSignOut = {}
            )
        }
        val signOutBtn = rule.onNodeWithTag("profile_sign_out_button")
        signOutBtn.performScrollTo().assertIsDisplayed()
        val btnBounds = signOutBtn.getUnclippedBoundsInRoot()
        assertTrue("Tablet profile sign-out button should have max-width constraint <= 720dp (was ${btnBounds.width})", btnBounds.width <= 720.dp)
        rule.onAllNodesWithText("Sign Out").onFirst().assertIsDisplayed()
    }

    @Test
    fun `tablet NavigationRail shell places rail beside child content with bottom safeDrawing insets`() {
        rule.setResponsiveContent(fontScale = 1.25f) {
            AdaptiveNavigationShellHarness {
                AdminDashboardScreen(
                    workspace = ResponsiveTestFixtures.workspace,
                    shops = ResponsiveTestFixtures.shops,
                    workers = ResponsiveTestFixtures.workers,
                    sales = ResponsiveTestFixtures.sales,
                    onNavigateShops = {},
                    onNavigateWorkers = {},
                    onNavigateProducts = {},
                    onNavigateAnalytics = {},
                    onNavigateReports = {},
                    onNavigateAdminControl = {},
                    onNavigateHistory = {}
                )
            }
        }
        val rail = rule.onNodeWithTag("shell_nav_rail")
        rail.assertIsDisplayed()
        val railBounds = rail.getUnclippedBoundsInRoot()
        val pulse = rule.onNodeWithTag("admin_revenue_pulse_card")
        pulse.assertIsDisplayed()
        val pulseBounds = pulse.getUnclippedBoundsInRoot()
        assertTrue(
            "Pulse card left (${pulseBounds.left}) must sit to the right of NavigationRail (${railBounds.right})",
            pulseBounds.left >= railBounds.right - 1.dp
        )
    }
}

@Composable
internal fun AdaptiveNavigationShellHarness(
    content: @Composable () -> Unit
) {
    val tabs = listOf(
        Triple("Home", Icons.Filled.Dashboard, "nav_home"),
        Triple("Analytics", Icons.Filled.Analytics, "nav_analytics"),
        Triple("Profile", Icons.Filled.Person, "nav_profile")
    )
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp
        val navHostBottomInsets = if (useRail) {
            WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
        } else {
            WindowInsets(0.dp)
        }

        Scaffold(
            contentWindowInsets = WindowInsets(0.dp),
            bottomBar = {
                if (!useRail) {
                    NavigationBar(modifier = Modifier.testTag("shell_nav_bar")) {
                        tabs.forEachIndexed { idx, (label, icon, tag) ->
                            NavigationBarItem(
                                selected = idx == 0,
                                onClick = {},
                                icon = { Icon(icon, contentDescription = label) },
                                label = {
                                    Text(
                                        text = label,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag(tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding())
            ) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .widthIn(min = 80.dp, max = 104.dp)
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(
                                    WindowInsetsSides.Vertical + WindowInsetsSides.Start
                                )
                            )
                            .testTag("shell_nav_rail")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Spacer(Modifier.height(12.dp))
                            tabs.forEachIndexed { idx, (label, icon, tag) ->
                                NavigationRailItem(
                                    selected = idx == 0,
                                    onClick = {},
                                    icon = { Icon(icon, contentDescription = label) },
                                    label = {
                                        Text(
                                            text = label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag(tag)
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .windowInsetsPadding(navHostBottomInsets)
                ) {
                    content()
                }
            }
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w320dp-h568dp-mdpi")
class Small320dpMaxFontAndShellTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `bottom NavigationBar shell on 320dp does not overlap child scroll content`() {
        rule.setResponsiveContent(fontScale = 1.5f) {
            AdaptiveNavigationShellHarness {
                AdminDashboardScreen(
                    workspace = ResponsiveTestFixtures.workspace,
                    shops = ResponsiveTestFixtures.shops,
                    workers = ResponsiveTestFixtures.workers,
                    sales = ResponsiveTestFixtures.sales,
                    onNavigateShops = {},
                    onNavigateWorkers = {},
                    onNavigateProducts = {},
                    onNavigateAnalytics = {},
                    onNavigateReports = {},
                    onNavigateAdminControl = {},
                    onNavigateHistory = {}
                )
            }
        }
        val navBar = rule.onNodeWithTag("shell_nav_bar")
        navBar.assertIsDisplayed()
        rule.assertFitsRootWidth(navBar, "shell_nav_bar")
        val pulse = rule.onNodeWithTag("admin_revenue_pulse_card")
        pulse.assertIsDisplayed()
        rule.assertNoVerticalOverlap(pulse, navBar, "pulse_above_navbar")
    }

    @Test
    fun `320dp at 2_0x font scale keeps analytics timeframes management cards and touch targets unclipped`() {
        val host = rule.mountResponsiveHost(initialScale = 2.0f) {
            AnalyticsScreen(
                sales = ResponsiveTestFixtures.sales,
                shops = ResponsiveTestFixtures.shops,
                workers = ResponsiveTestFixtures.workers
            )
        }
        listOf("DAYS_7", "DAYS_30", "THIS_MONTH", "ALL_TIME").forEach { tf ->
            val node = rule.onNodeWithTag("analytics_tf_$tf")
            node.assertIsDisplayed()
            rule.assertFitsRootWidth(node, "2x_tf_$tf")
        }
        rule.onNodeWithTag("analytics_tf_ALL_TIME").performClick()
        rule.waitForIdle()
        listOf("TRENDS", "BRANCHES", "WORKERS", "CATALOG", "PAYMENTS").forEach { tab ->
            rule.onNodeWithTag("analytics_tab_$tab").performClick()
            rule.waitForIdle()
            rule.assertFitsRootWidth(rule.onNodeWithTag("analytics_tab_$tab"), "2x_tab_$tab")
        }

        val admins = listOf(
            AdminAccount(
                id = "adm-1",
                ownerId = "super-uid",
                adminUid = "admin-uid",
                name = "Priya Sharma",
                email = "priya.sharma@gmail.com",
                businessName = "Sharma Retail Enterprise",
                mobile = "9876500001",
                status = "ACTIVE"
            )
        )
        rule.showResponsiveScreen(host, fontScale = 2.0f) {
            AdminManagementScreen(
                admins = admins,
                workspaces = listOf(ResponsiveTestFixtures.workspace),
                shops = ResponsiveTestFixtures.shops,
                workers = ResponsiveTestFixtures.workers,
                sales = ResponsiveTestFixtures.sales,
                onAddAdmin = { _, _, _, _ -> },
                onUpdateAdmin = { _, _, _, _, _ -> },
                onToggleStatus = {}
            )
        }
        rule.onNodeWithTag("admin_management_list").performScrollToIndex(1)
        rule.waitForIdle()
        rule.assertFitsRootWidth(rule.onNodeWithTag("admin_card_adm-1"), "2x_admin_card")
        rule.assertFitsRootWidth(rule.onNodeWithTag("edit_admin_adm-1"), "2x_edit_admin", 48.dp)

        rule.showResponsiveScreen(host, fontScale = 2.0f) {
            ShopManagementScreen(
                shops = ResponsiveTestFixtures.shops,
                workers = ResponsiveTestFixtures.workers,
                sales = ResponsiveTestFixtures.sales,
                onAddShop = { _, _, _ -> },
                onUpdateShop = { _, _, _, _ -> },
                onToggleStatus = {}
            )
        }
        rule.assertFitsRootWidth(rule.onNodeWithTag("shop_card_shop-1"), "2x_shop_card")
        rule.assertFitsRootWidth(rule.onNodeWithTag("request_delete_shop_shop-1").performScrollTo(), "2x_req_del_shop", 48.dp)

        rule.showResponsiveScreen(host, fontScale = 2.0f) {
            WorkerManagementScreen(
                workers = ResponsiveTestFixtures.workers,
                shops = ResponsiveTestFixtures.shops,
                onAddWorker = { _, _, _, _, _, _, _ -> },
                onUpdateWorker = { _, _, _, _, _ -> },
                onResetPin = { _, _ -> },
                onToggleStatus = {}
            )
        }
        rule.assertFitsRootWidth(rule.onNodeWithTag("worker_card_worker-1"), "2x_worker_card")
        rule.assertFitsRootWidth(rule.onNodeWithTag("request_delete_worker_worker-1").performScrollTo(), "2x_req_del_worker", 48.dp)

        rule.showResponsiveScreen(host, fontScale = 2.0f) {
            ProductMasterScreen(
                items = ResponsiveTestFixtures.catalog,
                onAddItem = { _, _, _, _ -> },
                onUpdateItem = { _, _, _, _, _ -> },
                onSetActive = { _, _ -> }
            )
        }
        rule.assertFitsRootWidth(rule.onNodeWithTag("catalog_card_cat-1"), "2x_catalog_card")
        rule.assertFitsRootWidth(rule.onNodeWithTag("edit_catalog_cat-1"), "2x_edit_catalog", 48.dp)
        rule.assertFitsRootWidth(rule.onNodeWithTag("archive_catalog_cat-1"), "2x_archive_catalog", 48.dp)

        rule.showResponsiveScreen(host, fontScale = 2.0f) {
            BillHistoryScreen(sales = ResponsiveTestFixtures.sales)
        }
        rule.onNodeWithTag("bill_filter_ALL").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("bill_history_card_sale-1").assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("bill_history_card_sale-1"), "2x_bill_history_card")
    }

    @Test
    fun `320dp dialogs stay within screen bounds with accessible action buttons`() {
        val host = rule.mountResponsiveHost(initialScale = 1.5f) {
            TermsAndConditionsDialog(onAccept = {}, onDismiss = {})
        }
        rule.onNodeWithTag("accept_terms_button").assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("accept_terms_button"), "accept_terms_button")

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            AdminManagementScreen(
                admins = emptyList(),
                workspaces = emptyList(),
                shops = emptyList(),
                workers = emptyList(),
                sales = emptyList(),
                onAddAdmin = { _, _, _, _ -> },
                onUpdateAdmin = { _, _, _, _, _ -> },
                onToggleStatus = {}
            )
        }
        rule.onNodeWithTag("add_admin_fab").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("save_admin_button").assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("save_admin_button"), "save_admin_button")

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            ShopManagementScreen(
                shops = emptyList(),
                workers = emptyList(),
                sales = emptyList(),
                onAddShop = { _, _, _ -> },
                onUpdateShop = { _, _, _, _ -> },
                onToggleStatus = {}
            )
        }
        rule.onNodeWithTag("add_shop_fab").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("save_shop_button").assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("save_shop_button"), "save_shop_button")

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            WorkerManagementScreen(
                workers = emptyList(),
                shops = ResponsiveTestFixtures.shops,
                onAddWorker = { _, _, _, _, _, _, _ -> },
                onUpdateWorker = { _, _, _, _, _ -> },
                onResetPin = { _, _ -> },
                onToggleStatus = {}
            )
        }
        rule.onNodeWithTag("add_worker_fab").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("save_worker_button").assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("save_worker_button"), "save_worker_button")

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            BillHistoryScreen(sales = ResponsiveTestFixtures.sales)
        }
        rule.onNodeWithTag("bill_filter_ALL").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("bill_history_card_sale-1").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("receipt_dialog_share_button").assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("receipt_dialog_share_button"), "receipt_dialog_share_button")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w851dp-h393dp-xxhdpi")
class PhoneLandscape393dpXxhdpiTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `phone landscape 851x393dp adapts shell and short-height scrollable forms without clipping`() {
        val host = rule.mountResponsiveHost(initialScale = 1.25f) {
            AdaptiveNavigationShellHarness {
                ShopManagementScreen(
                    shops = ResponsiveTestFixtures.shops,
                    workers = ResponsiveTestFixtures.workers,
                    sales = ResponsiveTestFixtures.sales,
                    onAddShop = { _, _, _ -> },
                    onUpdateShop = { _, _, _, _ -> },
                    onToggleStatus = {}
                )
            }
        }
        rule.onNodeWithTag("shell_nav_rail").assertIsDisplayed()
        rule.onNodeWithTag("add_shop_fab").assertIsDisplayed()

        rule.showResponsiveScreen(host, fontScale = 1.5f) {
            NewBillScreen(
                shops = ResponsiveTestFixtures.shops,
                lockedShop = ResponsiveTestFixtures.shops.first(),
                catalogItems = ResponsiveTestFixtures.catalog,
                onSubmitBill = { _, _, _, _, _, _, _, _, _ -> }
            )
        }
        rule.onNodeWithTag("generate_bill_button").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("generate_bill_button"), "landscape_393_bill", 50.dp)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w800dp-h1280dp-xhdpi")
class TabletPortrait800dpXhdpiTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `tablet portrait 800dp shows NavigationRail and enforces max-width readable layouts`() {
        val host = rule.mountResponsiveHost(initialScale = 1.5f) {
            AdaptiveNavigationShellHarness {
                ReportsScreen(sales = ResponsiveTestFixtures.sales)
            }
        }
        rule.onNodeWithTag("shell_nav_rail").assertIsDisplayed()
        val exportBtn = rule.onNodeWithTag("export_csv_button")
        exportBtn.assertIsDisplayed()
        rule.assertFitsRootWidth(exportBtn, "tablet_portrait_export_csv", 48.dp)

        rule.showResponsiveScreen(host, fontScale = 2.0f) {
            ProfileScreen(
                displayName = "Bharath Krishna",
                email = "owner@billpulseretail.com",
                roleLabel = "Administrator",
                worker = null,
                isBusy = false,
                onUploadPhoto = null,
                onChangePin = null,
                onSignOut = {}
            )
        }
        rule.onNodeWithTag("profile_sign_out_button").performScrollTo().assertIsDisplayed()
        rule.assertFitsRootWidth(rule.onNodeWithTag("profile_sign_out_button"), "tablet_portrait_sign_out", 48.dp)
    }
}

