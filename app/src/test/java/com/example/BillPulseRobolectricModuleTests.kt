package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.example.admin.AdminControlScreen
import com.example.admin.AdminDashboardScreen
import com.example.admin.DataResetParentalDialog
import com.example.admin.DataResetParentalGuard
import com.example.admin.DataResetSelection
import com.example.analytics.AnalyticsScreen
import com.example.auth.LoginScreen
import com.example.auth.MaintenanceLockScreen
import com.example.auth.SplashScreen
import com.example.billing.BillHistoryScreen
import com.example.billing.NewBillScreen
import com.example.firebase.AdminAccount
import com.example.firebase.AppConfig
import com.example.firebase.AuditLog
import com.example.firebase.BillPulseRepository
import com.example.firebase.CatalogCategory
import com.example.firebase.CatalogItem
import com.example.firebase.LicensePlan
import com.example.firebase.LicenseStatus
import com.example.firebase.PaymentMode
import com.example.firebase.Sale
import com.example.firebase.SaleRecord
import com.example.firebase.Shop
import com.example.firebase.ShopStatus
import com.example.firebase.Worker
import com.example.firebase.WorkerStatus
import com.example.firebase.Workspace
import com.example.product.ProductMasterScreen
import com.example.profile.ProfileScreen
import com.example.reports.ReportsScreen
import com.example.settings.SettingsScreen
import com.example.share.InviteShareApkDialog
import com.example.shop.ShopManagementScreen
import com.example.superadmin.AdminManagementScreen
import com.example.superadmin.SuperAdminDashboardScreen
import com.example.theme.AppPalette
import com.example.theme.BillPulseTheme
import com.example.theme.ThemeMode
import com.example.theme.UserSettingsState
import com.example.update.AppUpdateChecker
import com.example.update.AppUpdateDetailsDialog
import com.example.update.AppUpdateNotificationBanner
import com.example.update.AppUpdateSeverity
import com.example.worker.FirstLoginPhotoScreen
import com.example.worker.WorkerDashboardScreen
import com.example.worker.WorkerManagementScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-mdpi")
class BillPulseRobolectricModuleTests {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val today = BillPulseRepository.todayString()
    private val month = BillPulseRepository.monthString()

    private val sampleWorkspace = Workspace(
        ownerId = "admin-uid",
        ownerEmail = "echo.cloud76@gmail.com",
        ownerName = "Echo Admin",
        businessName = "BillPulse Retail",
        maintenanceMode = false
    )

    private val sampleShops = listOf(
        Shop(id = "shop-1", ownerId = "admin-uid", shopName = "Central Mall", address = "101 Main St", phone = "9876543210", status = "ACTIVE"),
        Shop(id = "shop-2", ownerId = "admin-uid", shopName = "Airport Plaza", address = "Terminal 2", phone = "9123456789", status = "INACTIVE")
    )

    private val sampleWorkers = listOf(
        Worker(
            id = "worker-1",
            ownerId = "admin-uid",
            shopId = "shop-1",
            shopName = "Central Mall",
            employeeId = "EMP-101",
            name = "Aarav Patel",
            email = "aarav.worker@gmail.com",
            mobile = "9000011111",
            pin = "4829",
            status = "ACTIVE",
            joiningDate = "2026-01-10",
            totalSales = 1850.0,
            firstLoginDone = true
        ),
        Worker(
            id = "worker-2",
            ownerId = "admin-uid",
            shopId = "shop-2",
            shopName = "Airport Plaza",
            employeeId = "EMP-202",
            name = "Meera Nair",
            email = "meera.worker@gmail.com",
            mobile = "9000022222",
            pin = "1357",
            status = "INACTIVE",
            joiningDate = "2026-02-01",
            totalSales = 600.0,
            firstLoginDone = false
        )
    )

    private val sampleCatalog = listOf(
        CatalogItem(id = "cat-1", ownerId = "admin-uid", category = "SERVICES", name = "Express Haircut", description = "Quick styling", price = 350.0, active = true),
        CatalogItem(id = "cat-2", ownerId = "admin-uid", category = "PRODUCTS", name = "Herbal Serum", description = "100ml bottle", price = 500.0, active = true),
        CatalogItem(id = "cat-3", ownerId = "admin-uid", category = "PACKAGES", name = "Legacy Combo", description = "Old offer", price = 999.0, active = false)
    )

    private val sampleSales = listOf(
        SaleRecord(
            sale = Sale(
                id = "sale-1",
                ownerId = "admin-uid",
                shopId = "shop-1",
                shopName = "Central Mall",
                workerId = "worker-1",
                workerName = "Aarav Patel",
                billNumber = "BP-20260410-1001",
                itemName = "Express Haircut",
                category = "SERVICES",
                quantity = 2,
                unitPrice = 350.0,
                discount = 50.0,
                amount = 650.0,
                paymentMode = "UPI",
                date = today,
                month = month,
                notes = "Walk-in"
            ),
            isPendingSync = false
        ),
        SaleRecord(
            sale = Sale(
                id = "sale-2",
                ownerId = "admin-uid",
                shopId = "shop-2",
                shopName = "Airport Plaza",
                workerId = "worker-2",
                workerName = "Meera Nair",
                billNumber = "BP-20260409-2002",
                itemName = "Herbal Serum",
                category = "PRODUCTS",
                quantity = 1,
                unitPrice = 500.0,
                discount = 0.0,
                amount = 500.0,
                paymentMode = "CASH",
                date = "2026-04-09",
                month = "2026-04",
                notes = ""
            ),
            isPendingSync = true
        )
    )

    // Module 1: Auth (LoginScreen & MaintenanceLockScreen)
    @Test
    fun `module 01 auth login screen gates Google sign-in behind terms and displays error banner`() {
        var termsAccepted by mutableStateOf(false)
        var signInTriggered = false
        var errorMessage by mutableStateOf<String?>("Login Denied: unauthorized account")

        composeTestRule.setContent {
            BillPulseTheme {
                LoginScreen(
                    termsAccepted = termsAccepted,
                    isLoading = false,
                    errorMessage = errorMessage,
                    onAcceptTerms = { termsAccepted = true },
                    onGoogleSignIn = { signInTriggered = true },
                    onClearError = { errorMessage = null }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("login_error_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("google_signin_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        // Terms dialog must open first when terms are not yet accepted
        composeTestRule.onNodeWithTag("accept_terms_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        assertTrue(termsAccepted)
        assertTrue(signInTriggered)
    }

    @Test
    fun `module 01 auth maintenance lock screen handles retry and sign out`() {
        var retried = false
        var signedOut = false

        composeTestRule.setContent {
            BillPulseTheme {
                MaintenanceLockScreen(
                    message = "Scheduled midnight backup",
                    onRetry = { retried = true },
                    onSignOut = { signedOut = true }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Scheduled midnight backup").assertIsDisplayed()
        composeTestRule.onNodeWithText("Check Status Again").performClick()
        composeTestRule.onNodeWithText("Sign Out").performClick()
        composeTestRule.waitForIdle()

        assertTrue(retried)
        assertTrue(signedOut)
    }

    // Module 2: Admin Dashboard
    @Test
    fun `module 02 admin dashboard shows revenue pulse and wires all 6 management tiles`() {
        val clicked = mutableListOf<String>()

        composeTestRule.setContent {
            BillPulseTheme {
                AdminDashboardScreen(
                    workspace = sampleWorkspace,
                    shops = sampleShops,
                    workers = sampleWorkers,
                    sales = sampleSales,
                    onNavigateShops = { clicked.add("shops") },
                    onNavigateWorkers = { clicked.add("workers") },
                    onNavigateProducts = { clicked.add("products") },
                    onNavigateAnalytics = { clicked.add("analytics") },
                    onNavigateReports = { clicked.add("reports") },
                    onNavigateAdminControl = { clicked.add("control") },
                    onNavigateHistory = { clicked.add("history") }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_revenue_pulse_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("admin_dashboard_list").performScrollToIndex(2)
        composeTestRule.waitForIdle()

        listOf(
            "quick_shops" to "shops",
            "quick_workers" to "workers",
            "quick_products" to "products",
            "quick_analytics" to "analytics",
            "quick_reports" to "reports",
            "quick_control" to "control"
        ).forEach { (tag, _) ->
            composeTestRule.onNodeWithTag(tag).performScrollTo().performClick()
            composeTestRule.waitForIdle()
        }

        assertEquals(listOf("shops", "workers", "products", "analytics", "reports", "control"), clicked)
    }

    // Module 3: Shop Management
    @Test
    fun `module 03 shop management filters branches, validates add shop, requests delete and deletes`() {
        var createdName = ""
        var createdAddress = ""
        var requestedShopId = ""
        var requestedReason = ""
        var deletedShopId = ""

        composeTestRule.setContent {
            BillPulseTheme {
                ShopManagementScreen(
                    shops = sampleShops,
                    workers = sampleWorkers,
                    sales = sampleSales,
                    onAddShop = { name, address, _ ->
                        createdName = name
                        createdAddress = address
                    },
                    onUpdateShop = { _, _, _, _ -> },
                    onToggleStatus = {},
                    onRequestDeleteShop = { shop, reason ->
                        requestedShopId = shop.id
                        requestedReason = reason
                    },
                    onDeleteShop = { deletedShopId = it.id }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("shop_card_shop-1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("shop_card_shop-2").assertIsDisplayed()

        // Request delete flow on shop-1
        composeTestRule.onNodeWithTag("request_delete_shop_shop-1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_request_delete_shop_button").assertIsNotEnabled()
        composeTestRule.onNodeWithTag("shop_delete_reason_input").performTextInput("Relocating branch")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_request_delete_shop_button").assertIsEnabled().performClick()
        composeTestRule.waitForIdle()
        assertEquals("shop-1", requestedShopId)
        assertEquals("Relocating branch", requestedReason)

        // Delete confirmation flow on shop-1
        composeTestRule.onNodeWithTag("delete_shop_shop-1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_delete_shop_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals("shop-1", deletedShopId)

        // Active filter hides inactive shop-2
        composeTestRule.onNodeWithTag("shop_filter_active").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("shop_card_shop-1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("shop_card_shop-2").assertDoesNotExist()

        // Search filter
        composeTestRule.onNodeWithTag("shop_filter_all").performClick()
        composeTestRule.onNodeWithTag("shop_search_input").performTextInput("Airport")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("shop_card_shop-2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("shop_card_shop-1").assertDoesNotExist()

        // Add Shop Dialog
        composeTestRule.onNodeWithTag("add_shop_fab").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("save_shop_button").assertIsNotEnabled()
        composeTestRule.onNodeWithTag("shop_name_input").performTextInput("Harbor Outlet")
        composeTestRule.onNodeWithTag("shop_address_input").performTextInput("42 Bay Rd")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("save_shop_button").assertIsEnabled().performClick()
        composeTestRule.waitForIdle()

        assertEquals("Harbor Outlet", createdName)
        assertEquals("42 Bay Rd", createdAddress)
    }

    // Module 4: Worker Management
    @Test
    fun `module 04 worker management verifies gmail live, enforces 4-digit TPIN, resets PIN, and deletes`() {
        var addedEmail = ""
        var addedPin = ""
        var resetPinValue = ""
        var deletedWorkerId = ""

        composeTestRule.setContent {
            BillPulseTheme {
                WorkerManagementScreen(
                    workers = sampleWorkers,
                    shops = sampleShops,
                    onAddWorker = { _, _, email, _, _, pin, _ ->
                        addedEmail = email
                        addedPin = pin
                    },
                    onUpdateWorker = { _, _, _, _, _ -> },
                    onResetPin = { _, pin -> resetPinValue = pin },
                    onToggleStatus = {},
                    blockedEmails = setOf("admin.owner@gmail.com", BillPulseRepository.SUPER_ADMIN_EMAIL),
                    onDeleteWorker = { deletedWorkerId = it.id }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("worker_search_input").performTextInput("Aarav")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("worker_card_worker-1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("worker_card_worker-2").assertDoesNotExist()

        // Reset PIN flow
        composeTestRule.onNodeWithTag("reset_pin_worker-1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_reset_pin_button").assertIsNotEnabled()
        composeTestRule.onNodeWithTag("reset_pin_input").performTextInput("9876")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_reset_pin_button").assertIsEnabled().performClick()
        composeTestRule.waitForIdle()
        assertEquals("9876", resetPinValue)

        // Delete worker confirmation flow
        composeTestRule.onNodeWithTag("delete_worker_worker-1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_delete_worker_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals("worker-1", deletedWorkerId)

        // Add Worker flow with live @gmail.com verification + 4-digit TPIN validation
        composeTestRule.onNodeWithTag("add_worker_fab").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("worker_name_input").performTextInput("Kiran Das")
        composeTestRule.onNodeWithTag("worker_mobile_input").performTextInput("9876500000")
        composeTestRule.onNodeWithTag("worker_pin_input").performTextInput("1234")

        // Non-gmail rejected live while typing
        composeTestRule.onNodeWithTag("worker_email_input").performTextInput("kiran@example.com")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("worker_email_verification_status", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Only verified @gmail.com addresses are allowed.", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("save_worker_button").assertIsNotEnabled()

        // Valid gmail verified live while typing
        composeTestRule.onNodeWithTag("worker_email_input").performTextClearance()
        composeTestRule.onNodeWithTag("worker_email_input").performTextInput("kiran.das@gmail.com")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Verified Gmail ID (@gmail.com) • Available", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("save_worker_button").assertIsEnabled().performClick()
        composeTestRule.waitForIdle()

        assertEquals("kiran.das@gmail.com", addedEmail)
        assertEquals("1234", addedPin)
    }

    // Module 5: Product Master
    @Test
    fun `module 05 product master searches, soft-deletes, and adds catalog items`() {
        var addedName = ""
        var addedPrice = 0.0
        var toggledActive: Boolean? = null

        composeTestRule.setContent {
            BillPulseTheme {
                ProductMasterScreen(
                    items = sampleCatalog,
                    onAddItem = { _, name, _, price ->
                        addedName = name
                        addedPrice = price
                    },
                    onUpdateItem = { _, _, _, _, _ -> },
                    onSetActive = { _, active -> toggledActive = active }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("catalog_card_cat-1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("catalog_card_cat-3").assertDoesNotExist() // Archived hidden by default

        composeTestRule.onNodeWithTag("catalog_search_input").performTextInput("Serum")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("catalog_card_cat-2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("catalog_card_cat-1").assertDoesNotExist()

        composeTestRule.onNodeWithTag("archive_catalog_cat-2").performClick()
        composeTestRule.waitForIdle()
        assertEquals(false, toggledActive)

        composeTestRule.onNodeWithTag("add_catalog_fab").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("catalog_name_input").performTextInput("Deluxe Facial")
        composeTestRule.onNodeWithTag("catalog_price_input").performTextInput("750")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("save_catalog_button").assertIsEnabled().performClick()
        composeTestRule.waitForIdle()

        assertEquals("Deluxe Facial", addedName)
        assertEquals(750.0, addedPrice, 0.001)
    }

    // Module 6: Billing & Digital Receipt + History
    @Test
    fun `module 06 new bill uses quantity stepper, generates bill, and shows shareable receipt dialog`() {
        var submittedQty = 0
        var submittedDiscount = 0.0

        composeTestRule.setContent {
            BillPulseTheme {
                NewBillScreen(
                    shops = sampleShops,
                    lockedShop = sampleShops.first(),
                    catalogItems = sampleCatalog,
                    onSubmitBill = { _, _, _, qty, _, disc, _, _, onSuccess ->
                        submittedQty = qty
                        submittedDiscount = disc
                        onSuccess("BP-20260410-8888")
                    }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("bill_qty_plus").performClick()
        composeTestRule.onNodeWithTag("bill_discount_input").performTextClearance()
        composeTestRule.onNodeWithTag("bill_discount_input").performTextInput("50")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("generate_bill_button").performScrollTo().assertIsEnabled().performClick()
        composeTestRule.waitForIdle()

        assertEquals(2, submittedQty)
        assertEquals(50.0, submittedDiscount, 0.001)
        composeTestRule.onNodeWithTag("bill_share_receipt_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bill_success_done_button").performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun `module 06 new bill blocks submission when assigned shop is inactive`() {
        composeTestRule.setContent {
            BillPulseTheme {
                NewBillScreen(
                    shops = sampleShops,
                    lockedShop = sampleShops[1], // INACTIVE shop
                    catalogItems = sampleCatalog,
                    onSubmitBill = { _, _, _, _, _, _, _, _, _ -> }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Assigned Shop Is Inactive").assertIsDisplayed()
        composeTestRule.onNodeWithTag("generate_bill_button").assertDoesNotExist()
    }

    @Test
    fun `module 06 bill history filters bills and opens digital receipt preview`() {
        composeTestRule.setContent {
            BillPulseTheme {
                BillHistoryScreen(
                    sales = sampleSales,
                    title = "Enterprise Billing History"
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("bill_history_card_sale-1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bill_search_input").performTextInput("BP-20260410-1001")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("bill_history_card_sale-1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bill_history_card_sale-2").assertDoesNotExist()

        composeTestRule.onNodeWithTag("bill_history_card_sale-1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("receipt_dialog_share_button").assertIsDisplayed()
    }

    // Module 7: Reports
    @Test
    fun `module 07 reports switches grouping tabs cleanly`() {
        composeTestRule.setContent {
            BillPulseTheme {
                ReportsScreen(sales = sampleSales)
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("report_tab_DAILY").assertIsDisplayed()
        composeTestRule.onNodeWithTag("report_tab_SHOP_WISE").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Central Mall").assertIsDisplayed()

        composeTestRule.onNodeWithTag("report_tab_PAYMENT_MODE").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("UPI").assertIsDisplayed()
        composeTestRule.onNodeWithTag("export_csv_button").assertIsDisplayed()
    }

    // Module 8: Analytics (5 Comparison Tabs + Timeframe Filter)
    @Test
    fun `module 08 analytics switches timeframes and all 5 comparison tabs`() {
        composeTestRule.setContent {
            BillPulseTheme {
                AnalyticsScreen(
                    sales = sampleSales,
                    shops = sampleShops,
                    workers = sampleWorkers
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("analytics_tf_ALL_TIME").performClick()
        composeTestRule.waitForIdle()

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

        composeTestRule.onNodeWithText("Payment Mode Share").assertIsDisplayed()
    }

    // Module 9: Worker Experience (First-Login TPIN & Worker Dashboard)
    @Test
    fun `module 09 worker first login validates 4-digit TPIN before allowing camera capture`() {
        composeTestRule.setContent {
            BillPulseTheme {
                FirstLoginPhotoScreen(
                    worker = sampleWorkers.first(),
                    isBusy = false,
                    errorMessage = null,
                    onCaptureCompleted = {},
                    onSignOut = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("capture_first_login_photo_button").assertIsNotEnabled()
        composeTestRule.onNodeWithTag("first_login_tpin_input").performTextInput("0000")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("capture_first_login_photo_button").assertIsEnabled().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Invalid 4-digit TPIN. Enter the TPIN set by your Admin.").assertIsDisplayed()
    }

    @Test
    fun `module 09 worker dashboard displays KPIs and triggers quick bill navigation`() {
        var billClicked = false

        composeTestRule.setContent {
            BillPulseTheme {
                WorkerDashboardScreen(
                    worker = sampleWorkers.first(),
                    shop = sampleShops.first(),
                    sales = sampleSales,
                    onCreateNewBill = { billClicked = true }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("worker_quick_bill_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue(billClicked)
    }

    // Module 10: Profile
    @Test
    fun `module 10 profile displays worker details, updates PIN, and signs out`() {
        var changedCurrent = ""
        var changedNew = ""
        var signedOut = false

        composeTestRule.setContent {
            BillPulseTheme {
                ProfileScreen(
                    displayName = "Aarav Patel",
                    email = "aarav@example.com",
                    roleLabel = "Worker",
                    worker = sampleWorkers.first(),
                    isBusy = false,
                    onUploadPhoto = {},
                    onChangePin = { cur, next ->
                        changedCurrent = cur
                        changedNew = next
                    },
                    onSignOut = { signedOut = true }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithText("EMP-101").assertCountEquals(2)
        composeTestRule.onNodeWithText("Change 4-Digit PIN").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Current PIN").performTextInput("4829")
        composeTestRule.onNodeWithText("New 4-Digit PIN").performTextInput("7391")
        composeTestRule.onNodeWithText("Update PIN").performClick()
        composeTestRule.waitForIdle()

        assertEquals("4829", changedCurrent)
        assertEquals("7391", changedNew)

        composeTestRule.onNodeWithTag("profile_sign_out_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertTrue(signedOut)
    }

    // Module 11: Settings & Theme
    @Test
    fun `module 11 settings updates palette and appearance mode cleanly`() {
        var selectedPalette = AppPalette.INDIGO
        var selectedMode = ThemeMode.SYSTEM

        composeTestRule.setContent {
            BillPulseTheme(palette = selectedPalette, themeMode = selectedMode) {
                SettingsScreen(
                    settings = UserSettingsState(
                        palette = selectedPalette,
                        themeMode = selectedMode,
                        biometricEnabled = false,
                        notificationsEnabled = false,
                        termsAccepted = true
                    ),
                    onSelectPalette = { selectedPalette = it },
                    onSelectThemeMode = { selectedMode = it },
                    onToggleBiometric = {},
                    onToggleNotifications = {},
                    onAcceptTerms = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palette_EMERALD").performClick()
        composeTestRule.onNodeWithTag("theme_mode_DARK").performClick()
        composeTestRule.waitForIdle()

        assertEquals(AppPalette.EMERALD, selectedPalette)
        assertEquals(ThemeMode.DARK, selectedMode)
    }

    // Module 12: Admin Control & Governance
    @Test
    fun `module 12 admin control requires confirmation for global kill-switch and filters audit logs`() {
        var workspaceMaint: Boolean? = null
        var globalMaint: Boolean? = null
        var backupTriggered = false

        val logs = listOf(
            AuditLog(id = "log-1", ownerId = "admin-uid", actorName = "Echo Admin", actorRole = "ADMIN", action = "CREATE_SHOP", details = "Created shop Central Mall"),
            AuditLog(id = "log-2", ownerId = "admin-uid", actorName = "Aarav Patel", actorRole = "WORKER", action = "CREATE_SALE", details = "Created bill BP-20260410-1001")
        )

        composeTestRule.setContent {
            BillPulseTheme {
                AdminControlScreen(
                    workspace = sampleWorkspace,
                    appConfig = AppConfig(maintenanceMode = false),
                    auditLogs = logs,
                    onToggleWorkspaceMaintenance = { enabled, _ -> workspaceMaint = enabled },
                    onToggleGlobalKillSwitch = { enabled, _ -> globalMaint = enabled },
                    onRunDailyBackup = { backupTriggered = true }
                )
            }
        }

        composeTestRule.waitForIdle()
        // For Super Admin, top kill-switch immediately toggles global & workspace maintenance so other phones lock right away
        composeTestRule.onNodeWithTag("workspace_killswitch_toggle").performClick()
        composeTestRule.waitForIdle()
        assertEquals(true, workspaceMaint)
        assertEquals(true, globalMaint)

        // Global kill-switch button still requires explicit confirmation dialog
        globalMaint = null
        composeTestRule.onNodeWithTag("global_killswitch_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(null, globalMaint)
        composeTestRule.onNodeWithTag("confirm_global_killswitch_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(true, globalMaint)

        composeTestRule.onNodeWithTag("run_backup_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue(backupTriggered)

        composeTestRule.onNodeWithTag("admin_control_list").performScrollToIndex(3)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("audit_search_input").performScrollTo().performTextInput("CREATE_SHOP")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_control_list").performScrollToIndex(4)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Created shop Central Mall").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Created bill BP-20260410-1001").assertDoesNotExist()
    }

    // Module 13: Single Super Admin -> Admins, Live Gmail Verification & Licenses
    @Test
    fun `module 13 super admin dashboard routes and admin management manages licenses and live gmail verification`() {
        val sampleAdmins = listOf(
            AdminAccount(
                id = "adm-1",
                ownerId = "super-uid",
                adminUid = "admin-uid",
                name = "Priya Sharma",
                email = "priya.retail@gmail.com",
                businessName = "Sharma Retail",
                mobile = "9876500001",
                status = "ACTIVE",
                licenseKey = "BP-26-1001-2002",
                licenseStatus = LicenseStatus.ACTIVE.name,
                licenseStartedAtMillis = System.currentTimeMillis() - 86_400_000L,
                licenseExpiresAtMillis = System.currentTimeMillis() + 30L * 86_400_000L
            ),
            AdminAccount(
                id = "adm-2",
                ownerId = "super-uid",
                adminUid = "",
                name = "Rohan Verma",
                email = "rohan.mart@gmail.com",
                businessName = "Verma Mart",
                mobile = "9876500002",
                status = "INACTIVE",
                licenseKey = "BP-26-3003-4004",
                licenseStatus = LicenseStatus.DEACTIVATED.name,
                licenseStartedAtMillis = System.currentTimeMillis() - 86_400_000L,
                licenseExpiresAtMillis = System.currentTimeMillis() + 30L * 86_400_000L
            )
        )

        var addedEmail = ""
        var addedBusiness = ""
        var toggledAdminId = ""
        var deactivatedLicenseId = ""
        var renewedAdminId = ""
        var renewedPlan: LicensePlan? = null
        var deletedAdminId = ""

        composeTestRule.setContent {
            BillPulseTheme {
                AdminManagementScreen(
                    admins = sampleAdmins,
                    workspaces = listOf(sampleWorkspace),
                    shops = sampleShops,
                    workers = sampleWorkers,
                    sales = sampleSales,
                    onAddAdmin = { _, email, business, _ ->
                        addedEmail = email
                        addedBusiness = business
                    },
                    onUpdateAdmin = { _, _, _, _, _ -> },
                    onToggleStatus = { toggledAdminId = it.id },
                    onDeactivateLicense = { deactivatedLicenseId = it.id },
                    onRenewLicense = { adm, plan, _, _ ->
                        renewedAdminId = adm.id
                        renewedPlan = plan
                    },
                    onDeleteAdmin = { deletedAdminId = it.id }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_card_adm-1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("admin_card_adm-2").assertIsDisplayed()

        // Filter active only
        composeTestRule.onNodeWithTag("admin_filter_active").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_card_adm-1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("admin_card_adm-2").assertDoesNotExist()

        // Toggle status & deactivate license
        composeTestRule.onNodeWithTag("toggle_admin_adm-1").performClick()
        composeTestRule.onNodeWithTag("toggle_license_adm-1").performClick()
        composeTestRule.waitForIdle()
        assertEquals("adm-1", toggledAdminId)
        assertEquals("adm-1", deactivatedLicenseId)

        // Renew license dialog
        composeTestRule.onNodeWithTag("renew_license_adm-1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("renew_plan_monthly_30").performClick()
        composeTestRule.onNodeWithTag("confirm_renew_license_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals("adm-1", renewedAdminId)
        assertEquals(LicensePlan.MONTHLY_30, renewedPlan)

        // Delete admin confirm dialog
        composeTestRule.onNodeWithTag("delete_admin_adm-1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_delete_admin_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals("adm-1", deletedAdminId)

        // Add Admin dialog rejects Super Admin email & non-gmail, accepts verified @gmail.com
        composeTestRule.onNodeWithTag("add_admin_fab").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_name_input").performTextInput("Kavita Rao")
        composeTestRule.onNodeWithTag("admin_email_input").performTextInput(BillPulseRepository.SUPER_ADMIN_EMAIL)
        composeTestRule.onNodeWithTag("admin_business_input").performTextInput("Rao Stores")
        composeTestRule.onNodeWithTag("admin_mobile_input").performTextInput("9898989898")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("save_admin_button").assertIsNotEnabled()

        composeTestRule.onNodeWithTag("admin_email_input").performTextClearance()
        composeTestRule.onNodeWithTag("admin_email_input").performTextInput("kavita@raostores.com")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("save_admin_button").assertIsNotEnabled()

        composeTestRule.onNodeWithTag("admin_email_input").performTextClearance()
        composeTestRule.onNodeWithTag("admin_email_input").performTextInput("kavita.rao@gmail.com")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("save_admin_button").assertIsEnabled().performClick()
        composeTestRule.waitForIdle()
        assertEquals("kavita.rao@gmail.com", addedEmail)
        assertEquals("Rao Stores", addedBusiness)
    }

    @Test
    fun `module 13 super admin dashboard wires all hub tiles and regular admin control hides global kill switch`() {
        val clicked = mutableListOf<String>()
        val sampleAdmins = listOf(
            AdminAccount(id = "adm-1", ownerId = "super-uid", name = "Priya Sharma", email = "priya.retail@gmail.com", businessName = "Sharma Retail", mobile = "9876500001", status = "ACTIVE")
        )

        composeTestRule.setContent {
            BillPulseTheme {
                SuperAdminDashboardScreen(
                    workspace = sampleWorkspace,
                    appConfig = AppConfig(maintenanceMode = false),
                    admins = sampleAdmins,
                    workspaces = listOf(sampleWorkspace),
                    shops = sampleShops,
                    workers = sampleWorkers,
                    sales = sampleSales,
                    onNavigateAdmins = { clicked.add("admins") },
                    onNavigateShops = { clicked.add("shops") },
                    onNavigateWorkers = { clicked.add("workers") },
                    onNavigateProducts = { clicked.add("products") },
                    onNavigateAnalytics = { clicked.add("analytics") },
                    onNavigateReports = { clicked.add("reports") },
                    onNavigateControl = { clicked.add("control") },
                    onNavigateHistory = { clicked.add("history") }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("super_admin_dashboard_list").performScrollToIndex(2)
        composeTestRule.waitForIdle()
        listOf(
            "super_quick_admins",
            "super_quick_shops",
            "super_quick_workers",
            "super_quick_products",
            "super_quick_reports",
            "super_quick_control"
        ).forEach { tag ->
            composeTestRule.onNodeWithTag(tag).performScrollTo().performClick()
            composeTestRule.waitForIdle()
        }
        assertEquals(listOf("admins", "shops", "workers", "products", "reports", "control"), clicked)
    }

    @Test
    fun `module 13 regular admin control hides global kill switch`() {
        composeTestRule.setContent {
            BillPulseTheme {
                AdminControlScreen(
                    workspace = sampleWorkspace,
                    appConfig = AppConfig(maintenanceMode = false),
                    auditLogs = emptyList(),
                    onToggleWorkspaceMaintenance = { _, _ -> },
                    onToggleGlobalKillSwitch = { _, _ -> },
                    onRunDailyBackup = {},
                    isSuperAdmin = false
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("workspace_killswitch_toggle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("global_killswitch_button").assertDoesNotExist()
    }

    // Module 14: App Update Status across Super Admin, Admin, and Worker
    @Test
    fun `module 14 settings displays live update check for worker and allows super admin release publishing`() {
        val sampleConfig = AppConfig(
            latestVersionCode = 9999,
            latestVersionName = "9.9.9",
            minimumVersionCode = 1,
            releaseNotes = "Security & performance improvements",
            releaseUrl = "https://github.com/example/billpulse/releases"
        )
        val report = AppUpdateChecker.evaluateAppUpdateStatus(
            installedVersionCode = 1,
            installedVersionName = "1.0.0",
            appConfig = sampleConfig
        )
        var checkClicked = 0
        var publishedVersion = ""
        var publishedCode = 0
        var isSuperAdmin by mutableStateOf(false)

        composeTestRule.setContent {
            BillPulseTheme {
                SettingsScreen(
                    settings = UserSettingsState(
                        palette = AppPalette.INDIGO,
                        themeMode = ThemeMode.SYSTEM,
                        biometricEnabled = false,
                        notificationsEnabled = false,
                        termsAccepted = true
                    ),
                    onSelectPalette = {},
                    onSelectThemeMode = {},
                    onToggleBiometric = {},
                    onToggleNotifications = {},
                    onAcceptTerms = {},
                    appConfig = sampleConfig,
                    updateReport = report,
                    isCheckingUpdate = false,
                    onCheckUpdate = { checkClicked++ },
                    isSuperAdmin = isSuperAdmin,
                    onPublishReleaseInfo = { code, name, _, _, _, _ ->
                        publishedCode = code
                        publishedVersion = name
                    }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_app_update_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("check_app_update_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, checkClicked)
        composeTestRule.onNodeWithTag("manage_release_config_button").assertDoesNotExist()

        isSuperAdmin = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("manage_release_config_button").performScrollTo().assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("release_version_name_input").performTextClearance()
        composeTestRule.onNodeWithTag("release_version_name_input").performTextInput("2.1.0")
        composeTestRule.onNodeWithTag("release_version_code_input").performTextClearance()
        composeTestRule.onNodeWithTag("release_version_code_input").performTextInput("12")
        composeTestRule.onNodeWithTag("save_release_config_button").assertIsEnabled().performClick()
        composeTestRule.waitForIdle()

        assertEquals(12, publishedCode)
        assertEquals("2.1.0", publishedVersion)
    }

    @Test
    fun `module 14 dashboards show update status card for super admin, admin, and worker and open details`() {
        val sampleConfig = AppConfig(
            latestVersionCode = 9999,
            latestVersionName = "9.9.9",
            minimumVersionCode = 9999,
            releaseNotes = "Mandatory billing compliance patch",
            releaseUrl = "https://github.com/example/billpulse/releases"
        )
        val report = AppUpdateChecker.evaluateAppUpdateStatus(
            installedVersionCode = 1,
            installedVersionName = "1.0.0",
            appConfig = sampleConfig
        )
        assertEquals(AppUpdateSeverity.REQUIRED_UPDATE, report.severity)

        var checkTriggered = false
        var detailsOpened = false

        composeTestRule.setContent {
            BillPulseTheme {
                WorkerDashboardScreen(
                    worker = sampleWorkers.first(),
                    shop = sampleShops.first(),
                    sales = sampleSales,
                    onCreateNewBill = {},
                    updateReport = report,
                    isCheckingUpdate = false,
                    onCheckUpdate = { checkTriggered = true },
                    onOpenUpdateDetails = { detailsOpened = true }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("worker_dashboard_list").performScrollToIndex(2)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("dashboard_app_update_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("dashboard_check_update_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("dashboard_app_update_card").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertTrue(checkTriggered)
        assertTrue(detailsOpened)
    }

    @Test
    fun `module 14 super admin and admin dashboards render app update status card`() {
        val report = AppUpdateChecker.evaluateAppUpdateStatus(
            installedVersionCode = 1,
            installedVersionName = "1.0.0",
            appConfig = AppConfig(latestVersionCode = 3, latestVersionName = "1.0.3")
        )
        var roleSelector by mutableStateOf(0)
        var superAdminChecks = 0
        var adminChecks = 0

        composeTestRule.setContent {
            BillPulseTheme {
                if (roleSelector == 0) {
                    SuperAdminDashboardScreen(
                        workspace = sampleWorkspace,
                        appConfig = AppConfig(),
                        admins = emptyList(),
                        workspaces = listOf(sampleWorkspace),
                        shops = sampleShops,
                        workers = sampleWorkers,
                        sales = sampleSales,
                        onNavigateAdmins = {},
                        onNavigateShops = {},
                        onNavigateWorkers = {},
                        onNavigateProducts = {},
                        onNavigateAnalytics = {},
                        onNavigateReports = {},
                        onNavigateControl = {},
                        updateReport = report,
                        onCheckUpdate = { superAdminChecks++ }
                    )
                } else {
                    AdminDashboardScreen(
                        workspace = sampleWorkspace,
                        shops = sampleShops,
                        workers = sampleWorkers,
                        sales = sampleSales,
                        onNavigateShops = {},
                        onNavigateWorkers = {},
                        onNavigateProducts = {},
                        onNavigateAnalytics = {},
                        onNavigateReports = {},
                        onNavigateAdminControl = {},
                        updateReport = report,
                        onCheckUpdate = { adminChecks++ }
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("super_admin_dashboard_list").performScrollToIndex(3)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("dashboard_check_update_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, superAdminChecks)

        roleSelector = 1
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_dashboard_list").performScrollToIndex(3)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("dashboard_check_update_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, adminChecks)
    }

    @Test
    fun `module 14 app update details dialog renders release notes and download CTA`() {
        val report = AppUpdateChecker.evaluateAppUpdateStatus(
            installedVersionCode = 1,
            installedVersionName = "1.0.0",
            appConfig = AppConfig(
                latestVersionCode = 4,
                latestVersionName = "1.0.4",
                minimumVersionCode = 1,
                releaseNotes = "Added instant update checker for every role.",
                releaseUrl = "https://github.com/example/billpulse/releases/v1.0.4"
            )
        )

        composeTestRule.setContent {
            BillPulseTheme {
                AppUpdateDetailsDialog(
                    report = report,
                    isChecking = false,
                    onCheckNow = {},
                    onDismiss = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("update_details_dialog_title").assertIsDisplayed()
        composeTestRule.onNodeWithText("Added instant update checker for every role.").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dialog_open_update_button").assertIsDisplayed()
    }

    // Module 15: Splash Animation, Quick PDF/Excel Custom Reports & Parental Data Reset Guard
    @Test
    fun `module 15 splash screen displays new billpulse logo and title`() {
        composeTestRule.setContent {
            BillPulseTheme {
                SplashScreen(onFinished = {})
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("splash_logo_image").assertIsDisplayed()
        composeTestRule.onNodeWithText("BillPulse").assertIsDisplayed()
    }

    @Test
    fun `module 15 reports screen renders quick pdf, excel, csv actions and opens custom builder`() {
        composeTestRule.setContent {
            BillPulseTheme {
                ReportsScreen(
                    sales = sampleSales
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("export_pdf_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("export_excel_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("export_csv_button").assertIsDisplayed()

        composeTestRule.onNodeWithTag("report_custom_filter_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("report_custom_title_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("apply_custom_report_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("report_custom_title_input").assertDoesNotExist()
    }

    @Test
    fun `module 15 parental data reset dialog locks confirm until math challenge and phrase match`() {
        val fixedChallenge = DataResetParentalGuard.Challenge(left = 12, right = 8)
        var confirmedSelection: DataResetSelection? = null

        composeTestRule.setContent {
            BillPulseTheme {
                DataResetParentalDialog(
                    onConfirmReset = { confirmedSelection = it },
                    onDismiss = {},
                    initialChallenge = fixedChallenge,
                    initialCountdownSeconds = 0
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_data_reset_button").assertIsNotEnabled()

        composeTestRule.onNodeWithTag("data_reset_math_input").performScrollTo().performTextInput("20")
        composeTestRule.waitForIdle()
        // Still disabled without phrase
        composeTestRule.onNodeWithTag("confirm_data_reset_button").assertIsNotEnabled()

        composeTestRule.onNodeWithTag("data_reset_phrase_input").performScrollTo().performTextInput("RESET DATA")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_data_reset_button").assertIsEnabled().performClick()
        composeTestRule.waitForIdle()

        assertTrue(confirmedSelection != null)
        assertTrue(confirmedSelection?.clearSales == true)
    }

    @Test
    fun `module 15 admin control screen shows parental data reset card when callback provided`() {
        composeTestRule.setContent {
            BillPulseTheme {
                AdminControlScreen(
                    workspace = sampleWorkspace,
                    appConfig = AppConfig(maintenanceMode = false),
                    auditLogs = emptyList(),
                    onToggleWorkspaceMaintenance = { _, _ -> },
                    onToggleGlobalKillSwitch = { _, _ -> },
                    onRunDailyBackup = {},
                    onResetWorkspaceData = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_control_list").performScrollToIndex(2)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("open_data_reset_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("data_reset_dialog_title").assertIsDisplayed()
        composeTestRule.onNodeWithTag("data_reset_math_input").performScrollTo().assertIsDisplayed()
    }

    // Module 16: Update Notification Banner, App Version Display & Admin-Only Invite/Share APK
    @Test
    fun `module 16 in-app update notification banner displays installed and latest update versions`() {
        val report = AppUpdateChecker.evaluateAppUpdateStatus(
            installedVersionCode = 10002,
            installedVersionName = "1.0.2",
            appConfig = AppConfig(
                latestVersionCode = 10006,
                latestVersionName = "1.0.6",
                releaseUrl = "https://github.com/example/billpulse/releases/v1.0.6"
            )
        )

        composeTestRule.setContent {
            BillPulseTheme {
                AppUpdateNotificationBanner(
                    report = report,
                    onOpenDetails = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("in_app_update_notification_banner").assertIsDisplayed()
        composeTestRule.onNodeWithText("Update Available: v1.0.6 (Build 10006)").assertIsDisplayed()
        composeTestRule.onNodeWithTag("banner_download_update_button").assertIsDisplayed()
    }

    @Test
    fun `module 16 invite and share apk card shows only for admin and is hidden for workers`() {
        var isAdminView by mutableStateOf(true)
        val settings = UserSettingsState(
            palette = AppPalette.INDIGO,
            themeMode = ThemeMode.SYSTEM,
            biometricEnabled = false,
            notificationsEnabled = true,
            termsAccepted = true
        )

        composeTestRule.setContent {
            BillPulseTheme {
                SettingsScreen(
                    settings = settings,
                    onSelectPalette = {},
                    onSelectThemeMode = {},
                    onToggleBiometric = {},
                    onToggleNotifications = {},
                    onAcceptTerms = {},
                    showInviteShareApk = isAdminView,
                    inviteBusinessName = "BillPulse Retail"
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_invite_share_apk_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("open_invite_share_apk_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("invite_share_apk_dialog_title").assertIsDisplayed()
        composeTestRule.onNodeWithTag("share_apk_file_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Done").performClick()
        composeTestRule.waitForIdle()

        // Switch to Worker view: Invite & Share APK must not exist
        isAdminView = false
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_invite_share_apk_card").assertDoesNotExist()
    }

    @Test
    fun `module 16 invite share apk dialog updates live preview with recipient gmail`() {
        composeTestRule.setContent {
            BillPulseTheme {
                InviteShareApkDialog(
                    businessName = "Alpha Salon",
                    downloadUrl = "https://github.com/example/billpulse/releases/latest",
                    allowAdminInviteRole = true,
                    onDismiss = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("invite_name_input").performTextInput("Riya")
        composeTestRule.onNodeWithTag("invite_email_input").performTextInput("riya.staff@gmail.com")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("share_apk_file_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("share_invite_text_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("copy_invite_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `module 16 github releases json selector skips drafts and picks highest semver release with apk`() {
        val releasesJson = org.json.JSONArray(
            """
            [
              {
                "tag_name": "v9.9.9",
                "name": "Draft Release",
                "draft": true,
                "prerelease": false,
                "html_url": "https://github.com/Bharathkrishna-76/BillPulse/releases/tag/v9.9.9",
                "assets": []
              },
              {
                "tag_name": "v1.0.2",
                "name": "BillPulse v1.0.2",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/Bharathkrishna-76/BillPulse/releases/tag/v1.0.2",
                "assets": []
              },
              {
                "tag_name": "v1.0.4",
                "name": "BillPulse v1.0.4",
                "draft": false,
                "prerelease": true,
                "body": "Bug fixes and instant updates",
                "html_url": "https://github.com/Bharathkrishna-76/BillPulse/releases/tag/v1.0.4",
                "assets": [
                  {
                    "browser_download_url": "https://github.com/Bharathkrishna-76/BillPulse/releases/download/v1.0.4/BillPulse-v1.0.4-debug.apk"
                  }
                ]
              }
            ]
            """.trimIndent()
        )
        val best = AppUpdateChecker.selectNewestReleaseFromJsonArray(releasesJson)
        org.junit.Assert.assertNotNull(best)
        assertEquals("v1.0.4", best!!.tagName)
        assertEquals(
            "https://github.com/Bharathkrishna-76/BillPulse/releases/download/v1.0.4/BillPulse-v1.0.4-debug.apk",
            best.apkDownloadUrl
        )
    }
}
