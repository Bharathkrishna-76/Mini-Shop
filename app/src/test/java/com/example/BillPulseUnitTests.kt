package com.example

import androidx.biometric.BiometricManager.Authenticators
import com.example.auth.BiometricHelper
import com.example.billing.formatReceiptText
import com.example.firebase.AdminAccount
import com.example.firebase.AdminStatus
import com.example.firebase.AppConfig
import com.example.firebase.BillPulseRepository
import com.example.firebase.CatalogCategory
import com.example.firebase.GmailVerificationResult
import com.example.firebase.GmailValidator
import com.example.firebase.LicenseStatus
import com.example.firebase.PaymentMode
import com.example.firebase.Sale
import com.example.firebase.ShopStatus
import com.example.firebase.WorkerStatus
import com.example.admin.DataResetParentalGuard
import com.example.admin.DataResetSelection
import com.example.reports.ReportDatePreset
import com.example.reports.ReportFilterConfig
import com.example.reports.ReportGrouping
import com.example.reports.buildExcelWorkbookBytes
import com.example.reports.buildReportRows
import com.example.reports.buildSalesCsv
import com.example.reports.csvEscape
import com.example.reports.filterSalesForReport
import com.example.share.ApkShareHelper
import com.example.ui.components.Formatters
import com.example.update.AppUpdateChecker
import com.example.update.AppUpdateNotificationHelper
import com.example.update.AppUpdateSeverity
import com.example.update.GitHubReleaseSnapshot
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BillPulseUnitTests {

    @Test
    fun `model enum parsers map valid strings and fallback safely`() {
        assertEquals(ShopStatus.ACTIVE, ShopStatus.fromRaw("ACTIVE"))
        assertEquals(ShopStatus.INACTIVE, ShopStatus.fromRaw("INACTIVE"))
        assertEquals(ShopStatus.ACTIVE, ShopStatus.fromRaw("UNKNOWN_VALUE"))

        assertEquals(WorkerStatus.ACTIVE, WorkerStatus.fromRaw("ACTIVE"))
        assertEquals(WorkerStatus.INACTIVE, WorkerStatus.fromRaw("INACTIVE"))
        assertEquals(WorkerStatus.ACTIVE, WorkerStatus.fromRaw(""))

        assertEquals(CatalogCategory.SERVICES, CatalogCategory.fromRaw("SERVICES"))
        assertEquals(CatalogCategory.PRODUCTS, CatalogCategory.fromRaw("PRODUCTS"))
        assertEquals(CatalogCategory.PACKAGES, CatalogCategory.fromRaw("PACKAGES"))
        assertEquals(CatalogCategory.SERVICES, CatalogCategory.fromRaw("INVALID"))

        assertEquals(PaymentMode.CASH, PaymentMode.fromRaw("CASH"))
        assertEquals(PaymentMode.UPI, PaymentMode.fromRaw("UPI"))
        assertEquals(PaymentMode.CARD, PaymentMode.fromRaw("CARD"))
        assertEquals(PaymentMode.BANK_TRANSFER, PaymentMode.fromRaw("BANK_TRANSFER"))
        assertEquals(PaymentMode.CASH, PaymentMode.fromRaw("CRYPTO"))
    }

    @Test
    fun `formatters format currency, compact currency, and greetings accurately`() {
        assertEquals("₹1,250.5", Formatters.currency(1250.5))
        assertEquals("₹0", Formatters.currency(0.0))

        assertEquals("₹450", Formatters.compactCurrency(450.0))
        assertEquals("₹2.5K", Formatters.compactCurrency(2500.0))
        assertEquals("₹1.5L", Formatters.compactCurrency(150_000.0))
        assertEquals("-₹2K", Formatters.compactCurrency(-2000.0))

        assertEquals("Good morning", Formatters.greetingForHour(9))
        assertEquals("Good afternoon", Formatters.greetingForHour(14))
        assertEquals("Good evening", Formatters.greetingForHour(20))
    }

    @Test
    fun `repository currency rounding and net bill calculation handle edge cases`() {
        // Classic IEEE-754 floating-point drift: 3 * 0.1 = 0.30000000000000004
        assertEquals(0.30, BillPulseRepository.roundCurrency(3 * 0.1), 0.0001)
        assertEquals(19.99, BillPulseRepository.roundCurrency(19.994), 0.0001)
        assertEquals(20.00, BillPulseRepository.roundCurrency(19.996), 0.0001)

        // Normal bill
        assertEquals(950.0, BillPulseRepository.calculateNetBillAmount(2, 500.0, 50.0), 0.0001)
        // Floating-point discount drift
        assertEquals(29.70, BillPulseRepository.calculateNetBillAmount(3, 10.10, 0.60), 0.0001)
        // Discount larger than gross clamps to 0.0
        assertEquals(0.0, BillPulseRepository.calculateNetBillAmount(1, 100.0, 250.0), 0.0001)
        // Negative inputs guarded safely
        assertEquals(0.0, BillPulseRepository.calculateNetBillAmount(-2, 100.0, 0.0), 0.0001)
        assertEquals(200.0, BillPulseRepository.calculateNetBillAmount(2, 100.0, -50.0), 0.0001)

        val billNo = BillPulseRepository.generateBillNumber("Central Mall")
        assertTrue(billNo.startsWith("INV-CEN-"))
        assertTrue(billNo.length >= 16)
    }

    @Test
    fun `biometric helper avoids API below 30 illegal strong plus device credential combo`() {
        val api28 = BiometricHelper.allowedAuthenticators(28)
        val api29 = BiometricHelper.allowedAuthenticators(29)
        val api30 = BiometricHelper.allowedAuthenticators(30)
        val api36 = BiometricHelper.allowedAuthenticators(36)

        assertEquals(Authenticators.BIOMETRIC_WEAK, api28)
        assertEquals(Authenticators.BIOMETRIC_WEAK, api29)
        assertEquals(0, api29 and Authenticators.DEVICE_CREDENTIAL)

        assertTrue((api30 and Authenticators.BIOMETRIC_STRONG) != 0)
        assertTrue((api30 and Authenticators.DEVICE_CREDENTIAL) != 0)
        assertEquals(api30, api36)
    }

    @Test
    fun `csv escaping and sales csv export conform to RFC 4180`() {
        assertEquals("\"Simple\"", csvEscape("Simple"))
        assertEquals("\"Shop \"\"Alpha\"\", East\"", csvEscape("Shop \"Alpha\", East"))
        assertEquals("\"Line 1 Line 2\"", csvEscape("Line 1\nLine 2"))
        assertEquals("\"A  B\"", csvEscape("A\r\nB"))

        val sale = Sale(
            id = "s1",
            billNumber = "BP-20260401-1234",
            shopName = "Main, \"Central\"",
            workerName = "Ravi",
            itemName = "Haircut & Spa",
            category = "SERVICES",
            quantity = 2,
            unitPrice = 300.0,
            discount = 50.0,
            amount = 550.0,
            paymentMode = "UPI",
            date = "2026-04-01",
            month = "2026-04",
            notes = "VIP\ncustomer"
        )
        val csv = buildSalesCsv(listOf(sale))
        val lines = csv.lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].contains("BillNumber,Date,Month"))
        assertTrue(lines[0].endsWith(",Notes"))
        assertTrue(lines[1].contains("\"Main, \"\"Central\"\"\""))
        assertTrue(lines[1].contains("\"VIP customer\""))
    }

    @Test
    fun `report rows sort chronologically for daily and monthly and by revenue for entities`() {
        val sales = listOf(
            Sale(id = "1", date = "2026-03-01", month = "2026-03", shopName = "Beta", workerName = "Anu", amount = 2000.0, paymentMode = "CASH"),
            Sale(id = "2", date = "2026-04-05", month = "2026-04", shopName = "Alpha", workerName = "Raj", amount = 500.0, paymentMode = "UPI"),
            Sale(id = "3", date = "2026-04-05", month = "2026-04", shopName = "Alpha", workerName = "Raj", amount = 700.0, paymentMode = "UPI")
        )

        val daily = buildReportRows(sales, ReportGrouping.DAILY)
        assertEquals(listOf("2026-04-05", "2026-03-01"), daily.map { it.title })
        assertEquals(1200.0, daily[0].total, 0.001)
        assertEquals(600.0, daily[0].avgTicket, 0.001)

        val monthly = buildReportRows(sales, ReportGrouping.MONTHLY)
        assertEquals(listOf("2026-04", "2026-03"), monthly.map { it.title })

        val byShop = buildReportRows(sales, ReportGrouping.SHOP_WISE)
        assertEquals(listOf("Beta", "Alpha"), byShop.map { it.title })

        val byPayment = buildReportRows(sales, ReportGrouping.PAYMENT_MODE)
        assertEquals(listOf("Cash", "UPI"), byPayment.map { it.title })
    }

    @Test
    fun `receipt text formatter includes discount and notes only when present`() {
        val withExtras = formatReceiptText(
            billNumber = "INV-DOW-260410-9999",
            shopName = "Downtown Branch",
            workerName = "Arjun",
            itemName = "Premium Service",
            quantity = 2,
            unitPrice = 400.0,
            discount = 50.0,
            netAmount = 750.0,
            paymentMode = PaymentMode.UPI,
            date = "2026-04-10",
            notes = "Regular client"
        )
        assertTrue(withExtras.contains("Bill #: INV-DOW-260410-9999"))
        assertTrue(withExtras.contains("Discount: -₹50"))
        assertTrue(withExtras.contains("Net Paid: ₹750"))
        assertTrue(withExtras.contains("Note: Regular client"))

        val minimal = formatReceiptText(
            billNumber = "BP-20260410-1111",
            shopName = "Westside",
            workerName = "",
            itemName = "Basic Item",
            quantity = 1,
            unitPrice = 200.0,
            discount = 0.0,
            netAmount = 200.0,
            paymentMode = PaymentMode.CASH,
            date = "2026-04-10",
            notes = ""
        )
        assertFalse(minimal.contains("Discount:"))
        assertFalse(minimal.contains("Note:"))
        assertFalse(minimal.contains("Billed By:"))
    }

    @Test
    fun `gmail validator verifies live typing, rejects non-gmail, duplicates, blocked, and super admin email`() {
        assertTrue(GmailValidator.verifyWhileTyping("") is GmailVerificationResult.Empty)
        assertTrue(GmailValidator.verifyWhileTyping("alex.patel") is GmailVerificationResult.Incomplete)
        assertTrue(GmailValidator.verifyWhileTyping("alex.patel@gm") is GmailVerificationResult.Incomplete)

        val nonGmail = GmailValidator.verifyWhileTyping("alex.patel@yahoo.com")
        assertTrue(nonGmail is GmailVerificationResult.Invalid)
        assertFalse(nonGmail.isValid)

        val reserved = GmailValidator.verifyWhileTyping("echo.cloud76@gmail.com")
        assertTrue(reserved is GmailVerificationResult.Invalid)
        assertFalse(reserved.isValid)

        val dup = GmailValidator.verifyWhileTyping(
            rawInput = "priya.sharma@gmail.com",
            existingEmails = setOf("priya.sharma@gmail.com")
        )
        assertTrue(dup is GmailVerificationResult.Invalid)

        val blocked = GmailValidator.verifyWhileTyping(
            rawInput = "owner.admin@gmail.com",
            blockedEmails = setOf("owner.admin@gmail.com")
        )
        assertTrue(blocked is GmailVerificationResult.Invalid)

        val valid = GmailValidator.verifyWhileTyping("  New.Worker99@Gmail.com ")
        assertTrue(valid is GmailVerificationResult.Valid)
        assertEquals("new.worker99@gmail.com", valid.normalizedEmail)
        assertTrue(GmailValidator.isValidGmailSyntax("staff.user@gmail.com"))
        assertFalse(GmailValidator.isValidGmailSyntax("ab@gmail.com"))
    }

    @Test
    fun `admin account license status enforces active, deactivated, and expiration windows`() {
        val now = 1_750_000_000_000L
        val activeAdmin = AdminAccount(
            status = AdminStatus.ACTIVE.name,
            licenseStatus = LicenseStatus.ACTIVE.name,
            licenseExpiresAtMillis = now + 5 * 86_400_000L
        )
        assertEquals(LicenseStatus.ACTIVE, activeAdmin.effectiveLicenseStatus(now))
        assertEquals(5, activeAdmin.daysRemaining(now))
        assertTrue(activeAdmin.isAccessAllowed(now))

        val expiredAdmin = activeAdmin.copy(licenseExpiresAtMillis = now - 1000L)
        assertEquals(LicenseStatus.EXPIRED, expiredAdmin.effectiveLicenseStatus(now))
        assertEquals(0, expiredAdmin.daysRemaining(now))
        assertFalse(expiredAdmin.isAccessAllowed(now))

        val deactivatedLicense = activeAdmin.copy(licenseStatus = LicenseStatus.DEACTIVATED.name)
        assertEquals(LicenseStatus.DEACTIVATED, deactivatedLicense.effectiveLicenseStatus(now))
        assertFalse(deactivatedLicense.isAccessAllowed(now))

        val inactiveAccount = activeAdmin.copy(status = AdminStatus.INACTIVE.name)
        assertFalse(inactiveAccount.isAccessAllowed(now))
    }

    @Test
    fun `app update checker parses SemVer, validates repo and URLs, and evaluates all severities`() {
        assertEquals(listOf(1, 2, 3), AppUpdateChecker.parseSemVer("v1.2.3-beta"))
        assertEquals(listOf(2, 0, 0), AppUpdateChecker.parseSemVer("2"))
        assertTrue(AppUpdateChecker.compareSemVer(listOf(1, 2, 0), listOf(1, 1, 9)) > 0)
        assertTrue(AppUpdateChecker.compareSemVer(listOf(1, 0, 0), listOf(1, 0, 0)) == 0)

        assertTrue(AppUpdateChecker.isValidGitHubRepoSlug("echo-org/billpulse"))
        assertFalse(AppUpdateChecker.isValidGitHubRepoSlug("https://github.com/echo-org/billpulse"))
        assertTrue(AppUpdateChecker.isValidHttpsUrl("https://github.com/echo-org/billpulse/releases"))
        assertFalse(AppUpdateChecker.isValidHttpsUrl("http://github.com/echo-org/billpulse"))

        val unconfigured = AppUpdateChecker.evaluateAppUpdateStatus(
            installedVersionCode = 1,
            installedVersionName = "1.0.0",
            appConfig = AppConfig()
        )
        assertEquals(AppUpdateSeverity.NOT_CONFIGURED, unconfigured.severity)

        val upToDate = AppUpdateChecker.evaluateAppUpdateStatus(
            installedVersionCode = 3,
            installedVersionName = "1.0.3",
            appConfig = AppConfig(
                latestVersionCode = 3,
                latestVersionName = "1.0.3",
                minimumVersionCode = 1,
                releaseUrl = "https://github.com/echo-org/billpulse/releases"
            )
        )
        assertEquals(AppUpdateSeverity.UP_TO_DATE, upToDate.severity)

        val updateByCode = AppUpdateChecker.evaluateAppUpdateStatus(
            installedVersionCode = 3,
            installedVersionName = "1.0.3",
            appConfig = AppConfig(
                latestVersionCode = 5,
                latestVersionName = "1.0.5",
                minimumVersionCode = 2,
                releaseNotes = "Bug fixes",
                releaseUrl = "https://github.com/echo-org/billpulse/releases/v1.0.5"
            )
        )
        assertEquals(AppUpdateSeverity.UPDATE_AVAILABLE, updateByCode.severity)
        assertEquals("https://github.com/echo-org/billpulse/releases/v1.0.5", updateByCode.downloadUrl)

        val updateByGitHubTag = AppUpdateChecker.evaluateAppUpdateStatus(
            installedVersionCode = 3,
            installedVersionName = "1.0.3",
            appConfig = AppConfig(githubRepo = "echo-org/billpulse"),
            githubRelease = GitHubReleaseSnapshot(
                tagName = "v1.1.0",
                title = "v1.1.0",
                releaseNotes = "GitHub release",
                htmlUrl = "https://github.com/echo-org/billpulse/releases/tag/v1.1.0",
                apkDownloadUrl = "https://github.com/echo-org/billpulse/releases/download/v1.1.0/app.apk"
            )
        )
        assertEquals(AppUpdateSeverity.UPDATE_AVAILABLE, updateByGitHubTag.severity)
        assertEquals(
            "https://github.com/echo-org/billpulse/releases/download/v1.1.0/app.apk",
            updateByGitHubTag.downloadUrl
        )

        val requiredUpdate = AppUpdateChecker.evaluateAppUpdateStatus(
            installedVersionCode = 2,
            installedVersionName = "1.0.2",
            appConfig = AppConfig(
                latestVersionCode = 6,
                latestVersionName = "1.0.6",
                minimumVersionCode = 4
            )
        )
        assertEquals(AppUpdateSeverity.REQUIRED_UPDATE, requiredUpdate.severity)

        val errored = AppUpdateChecker.evaluateAppUpdateStatus(
            installedVersionCode = 2,
            installedVersionName = "1.0.2",
            appConfig = AppConfig(),
            errorMessage = "Network timeout"
        )
        assertEquals(AppUpdateSeverity.ERROR, errored.severity)
        assertEquals("Network timeout", errored.statusDetail)
    }

    @Test
    fun `parental data reset guard enforces math answer, phrase, countdown, and scope selection`() {
        val challenge = DataResetParentalGuard.Challenge(left = 14, right = 9)
        assertEquals(23, challenge.expectedAnswer)

        val validSelection = DataResetSelection(clearSales = true, clearAuditLogs = false, resetWorkerTotals = false, clearArchivedCatalog = false)
        val emptySelection = DataResetSelection(clearSales = false, clearAuditLogs = false, resetWorkerTotals = false, clearArchivedCatalog = false)

        // Fails if any condition is missing
        assertFalse(DataResetParentalGuard.isVerificationSatisfied(validSelection.hasAnySelected, challenge, "22", "RESET DATA", 0))
        assertFalse(DataResetParentalGuard.isVerificationSatisfied(validSelection.hasAnySelected, challenge, "23", "reset data", 0))
        assertFalse(DataResetParentalGuard.isVerificationSatisfied(validSelection.hasAnySelected, challenge, "23", "RESET DATA", 1))
        assertFalse(DataResetParentalGuard.isVerificationSatisfied(emptySelection.hasAnySelected, challenge, "23", "RESET DATA", 0))

        // Passes when all conditions satisfied
        assertTrue(DataResetParentalGuard.isVerificationSatisfied(validSelection.hasAnySelected, challenge, " 23 ", " RESET DATA ", 0))
    }

    @Test
    fun `custom report filtering and excel xlsx generation produce valid sheets and escaped XML`() {
        val sales = listOf(
            Sale(
                id = "s1",
                billNumber = "BP-20261202-1001",
                shopId = "shop-1",
                shopName = "Alpha & Co",
                workerId = "w1",
                workerName = "Aarav",
                itemName = "Haircut & Styling <VIP>",
                category = CatalogCategory.SERVICES.name,
                quantity = 1,
                unitPrice = 600.0,
                discount = 50.0,
                amount = 550.0,
                paymentMode = PaymentMode.UPI.name,
                date = "2026-12-02",
                month = "2026-12"
            ),
            Sale(
                id = "s2",
                billNumber = "BP-20261202-1002",
                shopId = "shop-2",
                shopName = "Beta Branch",
                workerId = "w2",
                workerName = "Neha",
                itemName = "Serum",
                category = CatalogCategory.PRODUCTS.name,
                quantity = 2,
                unitPrice = 200.0,
                discount = 0.0,
                amount = 400.0,
                paymentMode = PaymentMode.CASH.name,
                date = "2026-12-02",
                month = "2026-12"
            )
        )

        val config = ReportFilterConfig(
            customTitle = "Q4 Alpha & Co Report",
            customNotes = "Prepared for audit <2026>",
            datePreset = ReportDatePreset.ALL_TIME,
            selectedShop = "Alpha & Co",
            selectedPaymentMode = PaymentMode.UPI.name,
            selectedCategory = CatalogCategory.SERVICES.name
        )

        val filtered = filterSalesForReport(sales, config)
        assertEquals(1, filtered.size)
        assertEquals("BP-20261202-1001", filtered.first().billNumber)

        val rows = buildReportRows(filtered, ReportGrouping.SHOP_WISE)
        val xlsxBytes = buildExcelWorkbookBytes(
            grouping = ReportGrouping.SHOP_WISE,
            filteredSales = filtered,
            rows = rows,
            filter = config
        )
        assertTrue(xlsxBytes.size > 500)

        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(xlsxBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("xl/workbook.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet1.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet2.xml"))

        val sheet1 = entries["xl/worksheets/sheet1.xml"].orEmpty()
        assertTrue(sheet1.contains("Q4 Alpha &amp; Co Report"))
        assertTrue(sheet1.contains("Prepared for audit &lt;2026&gt;"))

        val sheet2 = entries["xl/worksheets/sheet2.xml"].orEmpty()
        assertTrue(sheet2.contains("BP-20261202-1001"))
        assertTrue(sheet2.contains("Haircut &amp; Styling &lt;VIP&gt;"))
    }

    @Test
    fun `update notification content and version label format installed vs latest cleanly`() {
        val report = AppUpdateChecker.evaluateAppUpdateStatus(
            installedVersionCode = 10002,
            installedVersionName = "1.0.2",
            appConfig = AppConfig(
                latestVersionCode = 10005,
                latestVersionName = "1.0.5",
                releaseNotes = "Added Admin APK sharing and instant update alerts",
                releaseUrl = "https://github.com/example/billpulse/releases/v1.0.5"
            )
        )
        assertEquals(AppUpdateSeverity.UPDATE_AVAILABLE, report.severity)
        assertEquals("v1.0.5 (Build 10005)", report.latestVersionLabel())

        val (title, body) = AppUpdateNotificationHelper.buildNotificationContent(report)
        assertTrue(title.contains("v1.0.5"))
        assertTrue(body.contains("v1.0.2"))
        assertTrue(body.contains("v1.0.5"))
        assertTrue(body.contains("Admin APK sharing"))
    }

    @Test
    fun `admin invite message includes business name, authorized gmail, version, and release link`() {
        val msg = ApkShareHelper.buildInviteMessage(
            businessName = "Sharma Retail",
            inviteeName = "Aarav",
            inviteeEmail = "aarav.staff@gmail.com",
            roleLabel = "Worker",
            downloadUrl = "https://github.com/example/billpulse/releases/latest",
            versionName = "1.0.5",
            versionCode = 10005
        )
        assertTrue(msg.contains("Hi Aarav,"))
        assertTrue(msg.contains("Sharma Retail"))
        assertTrue(msg.contains("v1.0.5 (Build 10005)"))
        assertTrue(msg.contains("aarav.staff@gmail.com"))
        assertTrue(msg.contains("https://github.com/example/billpulse/releases/latest"))
    }

    @Test
    fun `github repo normalization accepts owner-repo and full github urls and extracts from releaseUrl`() {
        assertEquals("Bharathkrishna-76/BillPulse", AppUpdateChecker.normalizeGitHubRepoSlug("Bharathkrishna-76/BillPulse"))
        assertEquals("Bharathkrishna-76/BillPulse", AppUpdateChecker.normalizeGitHubRepoSlug("https://github.com/Bharathkrishna-76/BillPulse"))
        assertEquals("Bharathkrishna-76/BillPulse", AppUpdateChecker.normalizeGitHubRepoSlug("https://github.com/Bharathkrishna-76/BillPulse.git"))
        assertEquals("Bharathkrishna-76/BillPulse", AppUpdateChecker.normalizeGitHubRepoSlug("https://github.com/Bharathkrishna-76/BillPulse/releases/latest"))
        assertEquals("Bharathkrishna-76/BillPulse", AppUpdateChecker.normalizeGitHubRepoSlug("github.com/Bharathkrishna-76/BillPulse/"))
        assertEquals("", AppUpdateChecker.normalizeGitHubRepoSlug("not-a-valid-repo"))

        // Automatically extracts owner/repo from releaseUrl when githubRepo is blank
        val resolved = AppUpdateChecker.resolveEffectiveGitHubRepo(
            AppConfig(
                githubRepo = "",
                releaseUrl = "https://github.com/Bharathkrishna-76/BillPulse/releases/tag/v1.0.4"
            )
        )
        assertEquals("Bharathkrishna-76/BillPulse", resolved)
        assertEquals(10005, AppUpdateChecker.deriveVersionCodeFromTag("v1.0.5"))
        assertEquals(20304, AppUpdateChecker.deriveVersionCodeFromTag("2.3.4"))
    }

    @Test
    fun `github public releases atom feed parser finds highest semver tag without api rate limits`() {
        val sampleAtom = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <title>BillPulse v1.0.2</title>
                <link rel="alternate" type="text/html" href="https://github.com/Bharathkrishna-76/BillPulse/releases/tag/v1.0.2"/>
              </entry>
              <entry>
                <title>BillPulse v1.0.5</title>
                <link rel="alternate" type="text/html" href="https://github.com/Bharathkrishna-76/BillPulse/releases/tag/v1.0.5"/>
                <content type="html">&lt;p&gt;Changes from v1.0.3 to v1.0.5:&lt;/p&gt;&lt;ul&gt;&lt;li&gt;Faster APK install&lt;/li&gt;&lt;/ul&gt;</content>
              </entry>
              <entry>
                <title>BillPulse v1.0.3</title>
                <link rel="alternate" type="text/html" href="https://github.com/Bharathkrishna-76/BillPulse/releases/tag/v1.0.3"/>
              </entry>
            </feed>
        """.trimIndent()

        val snap = AppUpdateChecker.parseAtomFeedLatestRelease(sampleAtom, "Bharathkrishna-76/BillPulse")
        org.junit.Assert.assertNotNull(snap)
        assertEquals("v1.0.5", snap!!.tagName)
        assertEquals("https://github.com/Bharathkrishna-76/BillPulse/releases/tag/v1.0.5", snap.htmlUrl)
        assertTrue(snap.releaseNotes.contains("Faster APK install"))

        val evaluated = AppUpdateChecker.evaluateAppUpdateStatus(
            installedVersionCode = 10002,
            installedVersionName = "1.0.2",
            appConfig = AppConfig(githubRepo = "Bharathkrishna-76/BillPulse"),
            githubRelease = snap
        )
        assertEquals(AppUpdateSeverity.UPDATE_AVAILABLE, evaluated.severity)
        assertEquals("v1.0.5", evaluated.latestVersionName)
        assertEquals("Bharathkrishna-76/BillPulse", evaluated.checkedRepoSlug)
    }

    @Test
    fun `github release overrides stale manual firestore release and ignores url-less stale entry`() {
        val staleConfig = AppConfig(
            latestVersionCode = 1,
            latestVersionName = "1.2",
            releaseUrl = "",
            githubRepo = "Bharathkrishna-76/BillPulse"
        )

        // Without GitHub release, stale URL-less "1.2 (Build 1)" does NOT trigger a broken update popup
        val withoutGh = AppUpdateChecker.evaluateAppUpdateStatus(
            installedVersionCode = 10003,
            installedVersionName = "1.0.3",
            appConfig = staleConfig,
            githubRelease = null
        )
        assertEquals(AppUpdateSeverity.NOT_CONFIGURED, withoutGh.severity)

        // With live GitHub release v1.0.4, GitHub ALWAYS wins over stale "1.2" and provides APK download URL
        val withGh = AppUpdateChecker.evaluateAppUpdateStatus(
            installedVersionCode = 10003,
            installedVersionName = "1.0.3",
            appConfig = staleConfig,
            githubRelease = GitHubReleaseSnapshot(
                tagName = "v1.0.4",
                title = "BillPulse v1.0.4",
                releaseNotes = "Automatic release",
                htmlUrl = "https://github.com/Bharathkrishna-76/BillPulse/releases/tag/v1.0.4",
                apkDownloadUrl = "https://github.com/Bharathkrishna-76/BillPulse/releases/download/v1.0.4/BillPulse-v1.0.4-debug.apk"
            )
        )
        assertEquals(AppUpdateSeverity.UPDATE_AVAILABLE, withGh.severity)
        assertEquals("v1.0.4", withGh.latestVersionName)
        assertEquals("App Updates", withGh.sourceLabel)
        assertEquals(
            "https://github.com/Bharathkrishna-76/BillPulse/releases/download/v1.0.4/BillPulse-v1.0.4-debug.apk",
            withGh.downloadUrl
        )
    }

    @Test
    fun `firebase server clock resists device wall clock rollback and detects clock tampering`() {
        com.example.firebase.FirebaseServerClock.reset()
        try {
            val trueServerTime = 1_800_000_000_000L
            val tamperedDeviceWallClock = trueServerTime - 365L * 86_400_000L // Phone rolled back 1 year!
            val uptimeAnchor = 50_000L

            val synced = com.example.firebase.FirebaseServerClock.syncFromServerTimestamp(
                serverMillis = trueServerTime,
                wallClockMillis = tamperedDeviceWallClock,
                elapsedRealtimeMillis = uptimeAnchor
            )
            assertTrue(synced.isSynced)
            assertTrue("Rolling phone clock back 1 year must flag tampering", synced.isDeviceClockTampered)

            // 10 seconds later on monotonic uptime clock — even though wall clock is 1 year behind,
            // FirebaseServerClock.nowMillis() advances monotonically from trueServerTime!
            val tenSecondsLaterServerNow = com.example.firebase.FirebaseServerClock.nowMillis(
                elapsedRealtimeMillis = uptimeAnchor + 10_000L,
                fallbackWallClockMillis = tamperedDeviceWallClock
            )
            assertEquals(trueServerTime + 10_000L, tenSecondsLaterServerNow)

            // An Admin whose license expired 1 second before trueServerTime stays EXPIRED despite rolled-back phone clock
            val expiredAdmin = AdminAccount(
                id = "adm_tamper",
                email = "admin@gmail.com",
                status = AdminStatus.ACTIVE.name,
                licenseStatus = LicenseStatus.ACTIVE.name,
                licenseStartedAtMillis = trueServerTime - 30L * 86_400_000L,
                licenseExpiresAtMillis = trueServerTime - 1_000L,
                licenseDurationDays = 30,
                licenseClockSource = AdminAccount.FIREBASE_SERVER_CLOCK_SOURCE
            )
            assertTrue(expiredAdmin.isCloudClockVerified())
            assertEquals(LicenseStatus.EXPIRED, expiredAdmin.effectiveLicenseStatus(tenSecondsLaterServerNow))
            assertFalse(expiredAdmin.isAccessAllowed(tenSecondsLaterServerNow))

            // Mid-session live wall clock rollback detection
            assertTrue(
                com.example.firebase.FirebaseServerClock.detectLiveWallClockTampering(
                    wallClockMillis = trueServerTime - 600_000L,
                    elapsedRealtimeMillis = uptimeAnchor + 15_000L
                )
            )
        } finally {
            com.example.firebase.FirebaseServerClock.reset()
        }
    }

    @Test
    fun `in-app updater resolves direct apk url from github expanded assets and validates apk zip header`() {
        val sampleHtml = """
            <ul>
              <li><a href="/Bharathkrishna-76/BillPulse/releases/download/v1.0.5/BillPulse-v1.0.5-debug.apk" rel="nofollow">BillPulse-v1.0.5-debug.apk</a></li>
              <li><a href="/Bharathkrishna-76/BillPulse/archive/refs/tags/v1.0.5.zip">Source code</a></li>
            </ul>
        """.trimIndent()
        val parsed = AppUpdateChecker.parseApkDownloadUrlFromExpandedAssets(sampleHtml)
        assertEquals(
            "https://github.com/Bharathkrishna-76/BillPulse/releases/download/v1.0.5/BillPulse-v1.0.5-debug.apk",
            parsed
        )

        val validApkHeader = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
        val htmlErrorHeader = "<!DOCTYPE html>".toByteArray()
        assertTrue(com.example.update.InAppUpdateInstaller.isApkZipMagicHeader(validApkHeader))
        assertFalse(com.example.update.InAppUpdateInstaller.isApkZipMagicHeader(htmlErrorHeader))
        assertEquals("14.5 MB", com.example.update.InAppUpdateInstaller.formatBytes((14.5 * 1024 * 1024).toLong()))
        assertEquals("512 KB", com.example.update.InAppUpdateInstaller.formatBytes(512L * 1024L))

        val longGitHubSignedCdnUrl = "https://release-assets.githubusercontent.com/github-production-release-asset/12345/67890?" +
            "sp=r&sv=2018-11-09&sr=b&rscd=attachment%3B+filename%3DBillPulse-v1.0.7.apk&sig=" + "A".repeat(750)
        assertTrue(longGitHubSignedCdnUrl.length > 500)
        assertTrue(com.example.update.InAppUpdateInstaller.isValidDownloadHttpsUrl(longGitHubSignedCdnUrl))
        assertFalse(com.example.update.InAppUpdateInstaller.isValidDownloadHttpsUrl("http://release-assets.githubusercontent.com/app.apk"))
    }

    @Test
    fun `release note formatter strips github urls and formats version-to-version bullet changes`() {
        val ciGeneratedNotes = """
            Changes from v1.0.9 to v1.1.0:
            - Faster native APK update installation
            - Instant login after fingerprint unlock
            **Full Changelog**: https://github.com/Bharathkrishna-76/Mini-Shop/compare/v1.0.9...v1.1.0
        """.trimIndent()

        val formatted = com.example.update.formatCleanReleaseNotes(
            rawNotes = ciGeneratedNotes,
            fromVersion = "1.0.9",
            toVersion = "v1.1.0"
        )
        assertTrue(formatted.contains("Changes from v1.0.9 to v1.1.0:"))
        assertTrue(formatted.contains("• Faster native APK update installation"))
        assertTrue(formatted.contains("• Instant login after fingerprint unlock"))
        assertFalse(formatted.contains("github.com"))
        assertFalse(formatted.contains("Full Changelog"))

        // Legacy GitHub release that only had auto Full Changelog URL produces clean version diff fallback
        val legacyOnlyUrl = "**Full Changelog**: https://github.com/Bharathkrishna-76/Mini-Shop/compare/v1.0.9...v1.1.0"
        val fallback = com.example.update.formatCleanReleaseNotes(
            rawNotes = legacyOnlyUrl,
            fromVersion = "1.0.9",
            toVersion = "v1.1.0"
        )
        assertTrue(fallback.contains("Changes from v1.0.9 to v1.1.0:"))
        assertFalse(fallback.contains("github.com"))
    }

    @Test
    fun `firebase server clock isSyncFresh stays false on cold start and true within monotonic window`() {
        com.example.firebase.FirebaseServerClock.reset()
        try {
            assertFalse(com.example.firebase.FirebaseServerClock.isSyncFresh())
            val serverNow = 1_765_000_000_000L
            val anchorUptime = 100_000L
            com.example.firebase.FirebaseServerClock.syncFromServerTimestamp(
                serverMillis = serverNow,
                wallClockMillis = serverNow,
                elapsedRealtimeMillis = anchorUptime
            )
            assertTrue(
                com.example.firebase.FirebaseServerClock.isSyncFresh(
                    maxAgeMillis = 300_000L,
                    elapsedRealtimeMillis = anchorUptime + 60_000L
                )
            )
            assertFalse(
                com.example.firebase.FirebaseServerClock.isSyncFresh(
                    maxAgeMillis = 300_000L,
                    elapsedRealtimeMillis = anchorUptime + 301_000L
                )
            )
        } finally {
            com.example.firebase.FirebaseServerClock.reset()
        }
    }
}


