package com.example

import com.example.auth.RoleAccessDecision
import com.example.auth.evaluateRoleAccessDecision
import com.example.firebase.AdminAccount
import com.example.firebase.AdminStatus
import com.example.firebase.BillPulseRepository
import com.example.firebase.CatalogCategory
import com.example.firebase.GmailVerificationResult
import com.example.firebase.GmailValidator
import com.example.firebase.LicensePlan
import com.example.firebase.LicenseStatus
import com.example.firebase.PaymentMode
import com.example.firebase.Sale
import com.example.firebase.Worker
import com.example.firebase.WorkerStatus
import com.example.firebase.Workspace
import com.example.reports.ReportGrouping
import com.example.reports.buildReportRows
import com.example.reports.buildSalesCsv
import com.example.ui.components.Formatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.system.measureTimeMillis

/**
 * Pure-JVM Role-Based Login & High-Volume Stress Tests.
 * Runs quickly in both local Gradle and GitHub Actions CI.
 */
class BillPulseStressUnitTests {

    @Test
    fun `role login decision enforces Single Super Admin, Licensed Admin, Active Worker, and Unauthorized denial`() {
        val now = 1_760_000_000_000L

        // 1. Strictly ONE Super Admin (case & whitespace normalized) -> always SuperAdminAccess
        assertEquals(
            RoleAccessDecision.SuperAdminAccess,
            evaluateRoleAccessDecision(
                userEmail = "  Echo.Cloud76@Gmail.Com  ",
                adminAccount = null,
                worker = null,
                workerWorkspace = Workspace(maintenanceMode = true),
                nowMillis = now
            )
        )

        // Even if someone tried putting an admin or worker record with another email, only exact echo.cloud76 gets Super Admin
        val fakeOtherDecision = evaluateRoleAccessDecision(
            userEmail = "other.superadmin@gmail.com",
            adminAccount = null,
            worker = null,
            workerWorkspace = null,
            nowMillis = now
        )
        assertTrue(fakeOtherDecision is RoleAccessDecision.Denied)

        // 2. Licensed & active Admin -> AdminAccess
        val validAdmin = AdminAccount(
            id = "adm-1",
            ownerId = "super-uid",
            name = "Priya Sharma",
            email = "priya.retail@gmail.com",
            businessName = "Sharma Retail",
            status = AdminStatus.ACTIVE.name,
            licenseStatus = LicenseStatus.ACTIVE.name,
            licenseStartedAtMillis = now - 86_400_000L,
            licenseExpiresAtMillis = now + 30L * 86_400_000L
        )
        val adminDecision = evaluateRoleAccessDecision(
            userEmail = "priya.retail@gmail.com",
            adminAccount = validAdmin,
            worker = null,
            workerWorkspace = null,
            nowMillis = now
        )
        assertTrue(adminDecision is RoleAccessDecision.AdminAccess)

        // 3. Admin with missing/zero expiry -> Denied (no perpetual bypass)
        val missingExpiryAdmin = validAdmin.copy(licenseExpiresAtMillis = 0L)
        assertFalse(missingExpiryAdmin.isAccessAllowed(now))
        assertEquals(0, missingExpiryAdmin.daysRemaining(now))
        assertTrue(
            evaluateRoleAccessDecision(
                userEmail = "priya.retail@gmail.com",
                adminAccount = missingExpiryAdmin,
                worker = null,
                workerWorkspace = null,
                nowMillis = now
            ) is RoleAccessDecision.Denied
        )

        // 4. Admin with expired license -> Denied
        val expiredAdmin = validAdmin.copy(licenseExpiresAtMillis = now)
        assertTrue(
            evaluateRoleAccessDecision(
                userEmail = "priya.retail@gmail.com",
                adminAccount = expiredAdmin,
                worker = null,
                workerWorkspace = null,
                nowMillis = now
            ) is RoleAccessDecision.Denied
        )

        // 5. Admin with deactivated license -> Denied
        val deactivatedLicAdmin = validAdmin.copy(licenseStatus = LicenseStatus.DEACTIVATED.name)
        assertTrue(
            evaluateRoleAccessDecision(
                userEmail = "priya.retail@gmail.com",
                adminAccount = deactivatedLicAdmin,
                worker = null,
                workerWorkspace = null,
                nowMillis = now
            ) is RoleAccessDecision.Denied
        )

        // 6. Inactive Admin -> Denied
        val inactiveAdmin = validAdmin.copy(status = AdminStatus.INACTIVE.name)
        assertTrue(
            evaluateRoleAccessDecision(
                userEmail = "priya.retail@gmail.com",
                adminAccount = inactiveAdmin,
                worker = null,
                workerWorkspace = null,
                nowMillis = now
            ) is RoleAccessDecision.Denied
        )

        // 7. Active Worker needing first-login photo
        val firstLoginWorker = Worker(
            id = "w-1",
            ownerId = "admin-uid",
            shopId = "shop-1",
            name = "Aarav",
            email = "aarav.staff@gmail.com",
            status = WorkerStatus.ACTIVE.name,
            firstLoginDone = false
        )
        val workerFirstDecision = evaluateRoleAccessDecision(
            userEmail = "aarav.staff@gmail.com",
            adminAccount = null,
            worker = firstLoginWorker,
            workerWorkspace = Workspace(ownerId = "admin-uid", maintenanceMode = false),
            nowMillis = now
        )
        assertTrue(workerFirstDecision is RoleAccessDecision.WorkerAccess)
        workerFirstDecision as RoleAccessDecision.WorkerAccess
        assertTrue(workerFirstDecision.requiresFirstLoginPhoto)
        assertFalse(workerFirstDecision.blockedByWorkspaceMaintenance)

        // 8. Active Worker after first login -> ready
        val readyWorkerDecision = evaluateRoleAccessDecision(
            userEmail = "aarav.staff@gmail.com",
            adminAccount = null,
            worker = firstLoginWorker.copy(firstLoginDone = true),
            workerWorkspace = Workspace(ownerId = "admin-uid", maintenanceMode = false),
            nowMillis = now
        ) as RoleAccessDecision.WorkerAccess
        assertFalse(readyWorkerDecision.requiresFirstLoginPhoto)
        assertFalse(readyWorkerDecision.blockedByWorkspaceMaintenance)

        // 9. Active Worker under workspace maintenance -> blockedByWorkspaceMaintenance = true
        val maintWorkerDecision = evaluateRoleAccessDecision(
            userEmail = "aarav.staff@gmail.com",
            adminAccount = null,
            worker = firstLoginWorker.copy(firstLoginDone = true),
            workerWorkspace = Workspace(
                ownerId = "admin-uid",
                maintenanceMode = true,
                maintenanceMessage = "Closing stock count"
            ),
            nowMillis = now
        ) as RoleAccessDecision.WorkerAccess
        assertTrue(maintWorkerDecision.blockedByWorkspaceMaintenance)
        assertEquals("Closing stock count", maintWorkerDecision.maintenanceMessage)

        // 10. Inactive Worker -> Denied
        assertTrue(
            evaluateRoleAccessDecision(
                userEmail = "aarav.staff@gmail.com",
                adminAccount = null,
                worker = firstLoginWorker.copy(status = WorkerStatus.INACTIVE.name),
                workerWorkspace = Workspace(ownerId = "admin-uid", maintenanceMode = false),
                nowMillis = now
            ) is RoleAccessDecision.Denied
        )

        // 11. Blank or completely unknown email -> Denied
        assertTrue(
            evaluateRoleAccessDecision("", null, null, null, now) is RoleAccessDecision.Denied
        )
        assertTrue(
            evaluateRoleAccessDecision("random.stranger@gmail.com", null, null, null, now) is RoleAccessDecision.Denied
        )
    }

    @Test
    fun `stress test 3000 sales across 50 shops and 150 workers for reports grouping and revenue conservation`() {
        val categories = CatalogCategory.entries
        val modes = PaymentMode.entries
        val largeSales = List(3000) { idx ->
            val shopIdx = idx % 50
            val workerIdx = idx % 150
            val day = 1 + (idx % 28)
            val month = 1 + (idx % 6)
            val unitPrice = 125.0 + (idx % 12) * 35.0
            val qty = 1L + (idx % 4)
            val discount = if (idx % 5 == 0) 25.0 else 0.0
            val net = BillPulseRepository.calculateNetBillAmount(qty.toInt(), unitPrice, discount)
            val dateStr = "2026-%02d-%02d".format(month, day)
            val monthStr = "2026-%02d".format(month)
            Sale(
                id = "sale-$idx",
                ownerId = "owner-${idx % 10}",
                shopId = "shop-$shopIdx",
                shopName = "Branch ${shopIdx + 1}",
                workerId = "worker-$workerIdx",
                workerName = "Staff ${workerIdx + 1}",
                billNumber = "INV-B$shopIdx-$idx",
                itemName = "Service Item ${idx % 30}",
                category = categories[idx % categories.size].name,
                quantity = qty,
                unitPrice = unitPrice,
                discount = discount,
                amount = net,
                paymentMode = modes[idx % modes.size].name,
                date = dateStr,
                month = monthStr,
                notes = if (idx % 20 == 0) "Note, \"priority\"\nline2" else ""
            )
        }

        val expectedTotal = largeSales.sumOf { it.amount }
        val elapsedMs = measureTimeMillis {
            ReportGrouping.entries.forEach { grouping ->
                val rows = buildReportRows(largeSales, grouping)
                assertTrue(rows.isNotEmpty())
                val bucketedTotal = rows.sumOf { it.total }
                val bucketedCount = rows.sumOf { it.count }
                assertEquals(3000, bucketedCount)
                assertEquals(expectedTotal, bucketedTotal, 0.05)

                if (grouping == ReportGrouping.DAILY || grouping == ReportGrouping.MONTHLY) {
                    val keys = rows.map { it.title }
                    assertEquals(keys.sortedDescending(), keys)
                } else {
                    val totals = rows.map { it.total }
                    assertEquals(totals.sortedDescending(), totals)
                }
            }
        }
        assertTrue("Report grouping stress took too long: ${elapsedMs}ms", elapsedMs < 3000L)
    }

    @Test
    fun `stress test 2000 row RFC 4180 CSV export handles commas, quotes, newlines cleanly`() {
        val sales = List(2000) { i ->
            Sale(
                id = "csv-$i",
                billNumber = "BP-$i",
                date = "2026-04-${"%02d".format(1 + (i % 28))}",
                month = "2026-04",
                shopName = "Plaza \"$i\", Floor ${i % 5}",
                workerName = "Staff #$i",
                itemName = "Combo, \"Special\" ($i)",
                category = "SERVICES",
                quantity = 2,
                unitPrice = 499.95,
                discount = 49.90,
                amount = 950.0,
                paymentMode = "UPI",
                notes = "Line1\nLine2\r\nLine3"
            )
        }
        var csv = ""
        val elapsedMs = measureTimeMillis {
            csv = buildSalesCsv(sales)
        }
        val lines = csv.lines()
        assertEquals(2001, lines.size)
        assertTrue(lines.first().startsWith("BillNumber,Date,Month"))
        assertTrue(lines[1].contains("\"Plaza \"\"0\"\", Floor 0\""))
        assertTrue(lines[1].contains("\"Line1 Line2  Line3\""))
        assertTrue("CSV export stress took too long: ${elapsedMs}ms", elapsedMs < 3000L)
    }

    @Test
    fun `stress test 10000 currency rounding, NaN or Infinity guards, and net bill edge cases`() {
        assertEquals(0.0, BillPulseRepository.roundCurrency(Double.NaN), 0.0)
        assertEquals(0.0, BillPulseRepository.roundCurrency(Double.POSITIVE_INFINITY), 0.0)
        assertEquals(0.0, BillPulseRepository.roundCurrency(Double.NEGATIVE_INFINITY), 0.0)
        assertEquals(0.0, BillPulseRepository.calculateNetBillAmount(2, Double.NaN, 0.0), 0.0)
        assertEquals(0.0, BillPulseRepository.calculateNetBillAmount(2, Double.POSITIVE_INFINITY, 0.0), 0.0)
        assertEquals(200.0, BillPulseRepository.calculateNetBillAmount(2, 100.0, Double.NaN), 0.0)

        for (i in 1..10_000) {
            val qty = (i % 15) + 1
            val unitPrice = (i % 250) + 0.33
            val discount = if (i % 7 == 0) unitPrice * (qty + 2) else (i % 25) * 0.10
            val net = BillPulseRepository.calculateNetBillAmount(qty, unitPrice, discount)
            assertTrue(net.isFinite())
            assertTrue(net >= 0.0)
            if (i % 7 == 0) {
                assertEquals(0.0, net, 0.0001)
            }
            val formatted = Formatters.compactCurrency(net)
            assertTrue(formatted.isNotBlank())
        }

        val generatedBills = (1..500).map { BillPulseRepository.generateBillNumber("Main Plaza") }.toSet()
        assertTrue("Expected distinct invoice numbers under rapid generation", generatedBills.size >= 400)
    }

    @Test
    fun `stress test 1000 rapid live Gmail verifications and Admin license boundary sweeps`() {
        val existingEmails = (1..200).map { "admin$it@gmail.com" }.toSet()
        val blockedEmails = setOf(BillPulseRepository.SUPER_ADMIN_EMAIL, "owner.locked@gmail.com")

        for (i in 0 until 1000) {
            when (i % 5) {
                0 -> {
                    val res = GmailValidator.verifyWhileTyping(
                        rawInput = "  New.User.$i@Gmail.COM ",
                        existingEmails = existingEmails,
                        blockedEmails = blockedEmails
                    )
                    assertTrue(res is GmailVerificationResult.Valid)
                    assertEquals("new.user.$i@gmail.com", res.normalizedEmail)
                }
                1 -> {
                    val res = GmailValidator.verifyWhileTyping(
                        rawInput = "staff$i@outlook.com",
                        existingEmails = existingEmails,
                        blockedEmails = blockedEmails
                    )
                    assertTrue(res is GmailVerificationResult.Invalid)
                }
                2 -> {
                    val res = GmailValidator.verifyWhileTyping(
                        rawInput = BillPulseRepository.SUPER_ADMIN_EMAIL,
                        existingEmails = existingEmails,
                        blockedEmails = blockedEmails
                    )
                    assertTrue(res is GmailVerificationResult.Invalid)
                }
                3 -> {
                    val dupIdx = 1 + (i % 200)
                    val res = GmailValidator.verifyWhileTyping(
                        rawInput = "admin$dupIdx@gmail.com",
                        existingEmails = existingEmails,
                        blockedEmails = blockedEmails
                    )
                    assertTrue(res is GmailVerificationResult.Invalid)
                }
                else -> {
                    val res = GmailValidator.verifyWhileTyping(
                        rawInput = "partial$i@gm",
                        existingEmails = existingEmails,
                        blockedEmails = blockedEmails
                    )
                    assertTrue(res is GmailVerificationResult.Incomplete)
                }
            }
        }

        val now = 1_760_000_000_000L
        for (i in 0 until 1000) {
            val plan = LicensePlan.entries[i % LicensePlan.entries.size]
            val delta = when (i % 4) {
                0 -> -86_400_000L
                1 -> 0L
                2 -> 1L
                else -> plan.durationDays * 86_400_000L
            }
            val acct = AdminAccount(
                id = "stress-$i",
                email = "stress$i@gmail.com",
                status = if (i % 9 == 0) AdminStatus.INACTIVE.name else AdminStatus.ACTIVE.name,
                licensePlan = plan.name,
                licenseStatus = if (i % 11 == 0) LicenseStatus.DEACTIVATED.name else LicenseStatus.ACTIVE.name,
                licenseStartedAtMillis = now - 86_400_000L,
                licenseExpiresAtMillis = if (delta == -86_400_000L) now - 1000L else now + delta
            )
            val expectedAllowed = acct.statusEnum() == AdminStatus.ACTIVE &&
                acct.licenseStatusEnum() == LicenseStatus.ACTIVE &&
                acct.licenseExpiresAtMillis > now
            assertEquals(expectedAllowed, acct.isAccessAllowed(now))
        }
    }
}
