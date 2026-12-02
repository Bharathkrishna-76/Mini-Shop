package com.example.reports

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.firebase.Sale
import com.example.ui.components.Formatters
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class ReportDatePreset(val label: String) {
    ALL_TIME("All Time"),
    TODAY("Today"),
    LAST_7_DAYS("Last 7 Days"),
    LAST_30_DAYS("Last 30 Days"),
    CUSTOM("Custom Dates")
}

data class ReportFilterConfig(
    val datePreset: ReportDatePreset = ReportDatePreset.ALL_TIME,
    val fromDate: String = "",
    val toDate: String = "",
    val selectedShop: String = "",
    val selectedWorker: String = "",
    val selectedPaymentMode: String = "",
    val selectedCategory: String = "",
    val customTitle: String = "",
    val customNotes: String = "",
    val includeItemizedBills: Boolean = true
) {
    val hasActiveFilters: Boolean
        get() = datePreset != ReportDatePreset.ALL_TIME ||
            selectedShop.isNotBlank() ||
            selectedWorker.isNotBlank() ||
            selectedPaymentMode.isNotBlank() ||
            selectedCategory.isNotBlank()

    fun summaryDescription(referenceDate: Date = Date()): String {
        val parts = mutableListOf<String>()
        val (start, end) = resolveDateBounds(referenceDate)
        when {
            start.isNotBlank() && end.isNotBlank() && start == end -> parts.add("Date: $start")
            start.isNotBlank() && end.isNotBlank() -> parts.add("Period: $start to $end")
            start.isNotBlank() -> parts.add("From: $start")
            end.isNotBlank() -> parts.add("Up to: $end")
            else -> parts.add("Period: All Time")
        }
        if (selectedShop.isNotBlank()) parts.add("Shop: $selectedShop")
        if (selectedWorker.isNotBlank()) parts.add("Worker: $selectedWorker")
        if (selectedPaymentMode.isNotBlank()) parts.add("Payment: $selectedPaymentMode")
        if (selectedCategory.isNotBlank()) parts.add("Category: $selectedCategory")
        return parts.joinToString(" | ")
    }

    fun resolveDateBounds(referenceDate: Date = Date()): Pair<String, String> {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val today = fmt.format(referenceDate)
        return when (datePreset) {
            ReportDatePreset.ALL_TIME -> "" to ""
            ReportDatePreset.TODAY -> today to today
            ReportDatePreset.LAST_7_DAYS -> {
                val cal = Calendar.getInstance().apply {
                    time = referenceDate
                    add(Calendar.DAY_OF_YEAR, -6)
                }
                fmt.format(cal.time) to today
            }
            ReportDatePreset.LAST_30_DAYS -> {
                val cal = Calendar.getInstance().apply {
                    time = referenceDate
                    add(Calendar.DAY_OF_YEAR, -29)
                }
                fmt.format(cal.time) to today
            }
            ReportDatePreset.CUSTOM -> fromDate.trim() to toDate.trim()
        }
    }
}

internal fun filterSalesForReport(
    sales: List<Sale>,
    filter: ReportFilterConfig,
    referenceDate: Date = Date()
): List<Sale> {
    val (boundStart, boundEnd) = filter.resolveDateBounds(referenceDate)
    val shopFilter = filter.selectedShop.trim()
    val workerFilter = filter.selectedWorker.trim()
    val modeFilter = filter.selectedPaymentMode.trim()
    val categoryFilter = filter.selectedCategory.trim()

    return sales.filter { sale ->
        val dateOk = (boundStart.isBlank() || sale.date >= boundStart) &&
            (boundEnd.isBlank() || sale.date <= boundEnd)
        val shopOk = shopFilter.isBlank() || sale.shopName.equals(shopFilter, ignoreCase = true)
        val workerOk = workerFilter.isBlank() || sale.workerName.equals(workerFilter, ignoreCase = true)
        val modeOk = modeFilter.isBlank() || sale.paymentMode.equals(modeFilter, ignoreCase = true)
        val categoryOk = categoryFilter.isBlank() || sale.category.equals(categoryFilter, ignoreCase = true)
        dateOk && shopOk && workerOk && modeOk && categoryOk
    }
}

internal fun xmlEscape(value: String): String {
    val sb = StringBuilder(value.length)
    for (ch in value) {
        when (ch) {
            '&' -> sb.append("&amp;")
            '<' -> sb.append("&lt;")
            '>' -> sb.append("&gt;")
            '"' -> sb.append("&quot;")
            '\'' -> sb.append("&apos;")
            else -> {
                // Strip control characters disallowed in XML 1.0
                if (ch.code >= 0x20 || ch == '\t' || ch == '\n' || ch == '\r') {
                    sb.append(ch)
                }
            }
        }
    }
    return sb.toString()
}

private fun colLetter(zeroBasedCol: Int): String {
    var col = zeroBasedCol + 1
    val sb = StringBuilder()
    while (col > 0) {
        val rem = (col - 1) % 26
        sb.append(('A'.code + rem).toChar())
        col = (col - 1) / 26
    }
    return sb.reverse().toString()
}

private fun buildWorksheetXml(rows: List<List<Any>>, headerRowIndices: Set<Int> = emptySet()): String {
    val sb = StringBuilder()
    sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
    rows.forEachIndexed { rIdx, row ->
        val excelRow = rIdx + 1
        val styleAttr = if (rIdx in headerRowIndices) """ s="1"""" else ""
        sb.append("""<row r="$excelRow">""")
        row.forEachIndexed { cIdx, cell ->
            val ref = "${colLetter(cIdx)}$excelRow"
            when (cell) {
                is Number -> {
                    val numStr = if (cell is Double && !cell.isFinite()) "0" else cell.toString()
                    sb.append("""<c r="$ref"$styleAttr><v>$numStr</v></c>""")
                }
                else -> {
                    val text = xmlEscape(cell.toString())
                    sb.append("""<c r="$ref" t="inlineStr"$styleAttr><is><t>$text</t></is></c>""")
                }
            }
        }
        sb.append("</row>")
    }
    sb.append("</sheetData></worksheet>")
    return sb.toString()
}

/**
 * Generates a real Office Open XML (.xlsx) Excel workbook with Summary & Transactions sheets.
 * Uses only java.util.zip.ZipOutputStream so it works reliably on Android 7 through Android 16.
 */
internal fun buildExcelWorkbookBytes(
    grouping: ReportGrouping,
    filteredSales: List<Sale>,
    rows: List<ReportRow>,
    filter: ReportFilterConfig,
    generatedAt: Date = Date()
): ByteArray {
    val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(generatedAt)
    val reportTitle = filter.customTitle.trim().ifBlank { "BillPulse ${grouping.label} Report" }
    val grandTotal = filteredSales.sumOf { it.amount }
    val avgTicket = if (filteredSales.isNotEmpty()) grandTotal / filteredSales.size else 0.0

    val summaryRows = mutableListOf<List<Any>>()
    summaryRows.add(listOf(reportTitle))
    summaryRows.add(listOf("Generated At", stamp, "Grouping", grouping.label))
    summaryRows.add(listOf("Filters", filter.summaryDescription(generatedAt)))
    if (filter.customNotes.isNotBlank()) {
        summaryRows.add(listOf("Notes", filter.customNotes.trim()))
    }
    summaryRows.add(listOf("Total Bills", filteredSales.size, "Total Revenue", grandTotal, "Avg Ticket", avgTicket))
    summaryRows.add(emptyList())
    val summaryTableHeaderIdx = summaryRows.size
    summaryRows.add(listOf(grouping.label, "Bill Count", "Total Revenue", "Average Ticket"))
    rows.forEach { r ->
        summaryRows.add(listOf(r.title, r.count, r.total, r.avgTicket))
    }

    val txRows = mutableListOf<List<Any>>()
    txRows.add(
        listOf(
            "Bill Number", "Date", "Month", "Shop", "Worker", "Item",
            "Category", "Qty", "Unit Price", "Discount", "Net Amount", "Payment Mode", "Notes"
        )
    )
    if (filter.includeItemizedBills) {
        filteredSales.forEach { s ->
            txRows.add(
                listOf(
                    s.billNumber,
                    s.date,
                    s.month,
                    s.shopName,
                    s.workerName,
                    s.itemName,
                    s.category,
                    s.quantity,
                    s.unitPrice,
                    s.discount,
                    s.amount,
                    s.paymentMode,
                    s.notes
                )
            )
        }
    }

    val contentTypesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>"""

    val rootRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

    val workbookXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="Summary" sheetId="1" r:id="rId1"/>
    <sheet name="Transactions" sheetId="2" r:id="rId2"/>
  </sheets>
</workbook>"""

    val workbookRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
  <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

    val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="2">
    <font><sz val="11"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><name val="Calibri"/></font>
  </fonts>
  <fills count="1"><fill><patternFill patternType="none"/></fill></fills>
  <borders count="1"><border/></borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="2">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>
  </cellXfs>
</styleSheet>"""

    val sheet1Xml = buildWorksheetXml(summaryRows, headerRowIndices = setOf(0, summaryTableHeaderIdx))
    val sheet2Xml = buildWorksheetXml(txRows, headerRowIndices = setOf(0))

    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zos ->
        fun addEntry(name: String, content: String) {
            zos.putNextEntry(ZipEntry(name))
            zos.write(content.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        addEntry("[Content_Types].xml", contentTypesXml)
        addEntry("_rels/.rels", rootRelsXml)
        addEntry("xl/workbook.xml", workbookXml)
        addEntry("xl/_rels/workbook.xml.rels", workbookRelsXml)
        addEntry("xl/styles.xml", stylesXml)
        addEntry("xl/worksheets/sheet1.xml", sheet1Xml)
        addEntry("xl/worksheets/sheet2.xml", sheet2Xml)
    }
    return baos.toByteArray()
}

private fun shareExportedFile(
    context: Context,
    file: File,
    mimeType: String,
    subject: String,
    chooserTitle: String
) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, subject)
        // ClipData ensures URI read permissions propagate properly on Android 7-11 (API 24-30)
        clipData = ClipData.newRawUri(file.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(shareIntent, chooserTitle).apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(chooser)
}

private fun safeFileStamp(): String =
    SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())

internal fun exportReportExcel(
    context: Context,
    grouping: ReportGrouping,
    filteredSales: List<Sale>,
    rows: List<ReportRow>,
    filter: ReportFilterConfig
): String {
    return try {
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val file = File(dir, "billpulse_${grouping.name.lowercase()}_${safeFileStamp()}.xlsx")
        val bytes = buildExcelWorkbookBytes(grouping, filteredSales, rows, filter)
        file.writeBytes(bytes)
        shareExportedFile(
            context = context,
            file = file,
            mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            subject = filter.customTitle.trim().ifBlank { "BillPulse ${grouping.label} Excel Report" },
            chooserTitle = "Share Excel Report (.xlsx)"
        )
        "Excel report ready: ${file.name} (${filteredSales.size} bills)"
    } catch (e: Exception) {
        "Excel export failed: ${e.localizedMessage ?: "Unknown error"}"
    }
}

internal fun exportReportPdf(
    context: Context,
    grouping: ReportGrouping,
    filteredSales: List<Sale>,
    rows: List<ReportRow>,
    filter: ReportFilterConfig
): String {
    val pdf = PdfDocument()
    return try {
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f
        val contentWidth = pageWidth - margin * 2

        val headerBgPaint = Paint().apply { color = AndroidColor.parseColor("#0D1730") }
        val accentPaint = Paint().apply { color = AndroidColor.parseColor("#4F46E5") }
        val cardBgPaint = Paint().apply { color = AndroidColor.parseColor("#F1F5F9") }
        val stripePaint = Paint().apply { color = AndroidColor.parseColor("#F8FAFC") }
        val dividerPaint = Paint().apply {
            color = AndroidColor.parseColor("#CBD5E1")
            strokeWidth = 1f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#CBD5E1")
            textSize = 10f
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#0F172A")
            textSize = 12.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val tableHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#1E293B")
            textSize = 9.2f
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#64748B")
            textSize = 8.5f
        }
        val kpiValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#0F172A")
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val generatedAt = Date()
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(generatedAt)
        val reportTitle = filter.customTitle.trim().ifBlank { "BillPulse ${grouping.label} Report" }
        val grandTotal = filteredSales.sumOf { it.amount }
        val avgTicket = if (filteredSales.isNotEmpty()) grandTotal / filteredSales.size else 0.0

        var pageNumber = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var canvas = page.canvas
        var y = margin

        fun drawFooter() {
            canvas.drawLine(margin, pageHeight - 36f, pageWidth - margin, pageHeight - 36f, dividerPaint)
            canvas.drawText("BillPulse POS Report • Generated $stamp", margin, pageHeight - 20f, mutedPaint)
            val pageText = "Page $pageNumber"
            val tw = mutedPaint.measureText(pageText)
            canvas.drawText(pageText, pageWidth - margin - tw, pageHeight - 20f, mutedPaint)
        }

        fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > pageHeight - 52f) {
                drawFooter()
                pdf.finishPage(page)
                pageNumber += 1
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                canvas = page.canvas
                y = margin
            }
        }

        fun clipText(text: String, maxChars: Int): String =
            if (text.length <= maxChars) text else text.take(maxChars - 1) + "…"

        // Brand Header Banner
        canvas.drawRoundRect(RectF(margin, y, pageWidth - margin, y + 72f), 10f, 10f, headerBgPaint)
        canvas.drawText(clipText(reportTitle, 48), margin + 16f, y + 28f, titlePaint)
        canvas.drawText(
            clipText("${grouping.label} Breakdown • ${filter.summaryDescription(generatedAt)}", 90),
            margin + 16f,
            y + 46f,
            subtitlePaint
        )
        if (filter.customNotes.isNotBlank()) {
            canvas.drawText(clipText("Note: ${filter.customNotes.trim()}", 90), margin + 16f, y + 61f, subtitlePaint)
        }
        y += 86f

        // 3 KPI Summary Boxes
        val boxGap = 10f
        val boxW = (contentWidth - boxGap * 2) / 3f
        val kpis = listOf(
            "Total Revenue" to Formatters.currency(grandTotal),
            "Total Bills" to "${filteredSales.size}",
            "Average Bill" to Formatters.currency(avgTicket)
        )
        kpis.forEachIndexed { idx, (label, value) ->
            val left = margin + idx * (boxW + boxGap)
            canvas.drawRoundRect(RectF(left, y, left + boxW, y + 48f), 8f, 8f, cardBgPaint)
            canvas.drawText(label, left + 12f, y + 18f, mutedPaint)
            canvas.drawText(clipText(value, 18), left + 12f, y + 36f, kpiValuePaint)
        }
        y += 64f

        // Grouped Summary Table
        canvas.drawText("${grouping.label} Summary", margin, y, sectionPaint)
        y += 10f
        canvas.drawRoundRect(RectF(margin, y, pageWidth - margin, y + 22f), 4f, 4f, accentPaint)
        canvas.drawText(grouping.label, margin + 8f, y + 14.5f, tableHeaderPaint)
        canvas.drawText("Bills", margin + 275f, y + 14.5f, tableHeaderPaint)
        canvas.drawText("Avg Bill", margin + 335f, y + 14.5f, tableHeaderPaint)
        canvas.drawText("Total Revenue", margin + 430f, y + 14.5f, tableHeaderPaint)
        y += 24f

        rows.forEachIndexed { idx, row ->
            ensureSpace(20f)
            if (idx % 2 == 1) {
                canvas.drawRect(margin, y, pageWidth - margin, y + 19f, stripePaint)
            }
            canvas.drawText(clipText(row.title, 38), margin + 8f, y + 13f, bodyPaint)
            canvas.drawText(row.count.toString(), margin + 275f, y + 13f, bodyPaint)
            canvas.drawText(Formatters.currency(row.avgTicket), margin + 335f, y + 13f, bodyPaint)
            canvas.drawText(Formatters.currency(row.total), margin + 430f, y + 13f, bodyPaint)
            canvas.drawLine(margin, y + 19f, pageWidth - margin, y + 19f, dividerPaint)
            y += 19f
        }

        // Itemized Bills Table (if enabled)
        if (filter.includeItemizedBills && filteredSales.isNotEmpty()) {
            y += 18f
            ensureSpace(50f)
            canvas.drawText("Itemized Bills (${filteredSales.size})", margin, y, sectionPaint)
            y += 10f

            fun drawBillTableHeader() {
                canvas.drawRoundRect(RectF(margin, y, pageWidth - margin, y + 22f), 4f, 4f, headerBgPaint)
                canvas.drawText("Date", margin + 6f, y + 14.5f, tableHeaderPaint)
                canvas.drawText("Bill #", margin + 68f, y + 14.5f, tableHeaderPaint)
                canvas.drawText("Shop", margin + 150f, y + 14.5f, tableHeaderPaint)
                canvas.drawText("Item", margin + 245f, y + 14.5f, tableHeaderPaint)
                canvas.drawText("Mode", margin + 390f, y + 14.5f, tableHeaderPaint)
                canvas.drawText("Amount", margin + 450f, y + 14.5f, tableHeaderPaint)
                y += 24f
            }

            drawBillTableHeader()
            filteredSales.forEachIndexed { idx, sale ->
                if (y + 19f > pageHeight - 52f) {
                    ensureSpace(44f)
                    drawBillTableHeader()
                }
                if (idx % 2 == 1) {
                    canvas.drawRect(margin, y, pageWidth - margin, y + 18f, stripePaint)
                }
                canvas.drawText(sale.date, margin + 6f, y + 12.5f, bodyPaint)
                canvas.drawText(clipText(sale.billNumber, 14), margin + 68f, y + 12.5f, bodyPaint)
                canvas.drawText(clipText(sale.shopName, 16), margin + 150f, y + 12.5f, bodyPaint)
                canvas.drawText(clipText("${sale.itemName} x${sale.quantity}", 26), margin + 245f, y + 12.5f, bodyPaint)
                canvas.drawText(sale.paymentModeEnum().label, margin + 390f, y + 12.5f, bodyPaint)
                canvas.drawText(Formatters.currency(sale.amount), margin + 450f, y + 12.5f, bodyPaint)
                y += 18f
            }
        }

        drawFooter()
        pdf.finishPage(page)

        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val file = File(dir, "billpulse_${grouping.name.lowercase()}_${safeFileStamp()}.pdf")
        file.outputStream().use { out -> pdf.writeTo(out) }

        shareExportedFile(
            context = context,
            file = file,
            mimeType = "application/pdf",
            subject = reportTitle,
            chooserTitle = "Share PDF Report"
        )
        "PDF report ready: ${file.name} (${filteredSales.size} bills)"
    } catch (e: Exception) {
        "PDF export failed: ${e.localizedMessage ?: "Unknown error"}"
    } finally {
        pdf.close()
    }
}

internal fun exportReportCsv(
    context: Context,
    grouping: ReportGrouping,
    sales: List<Sale>,
    filter: ReportFilterConfig = ReportFilterConfig()
): String {
    return try {
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val file = File(dir, "billpulse_${grouping.name.lowercase()}_${safeFileStamp()}.csv")
        file.writeText(buildSalesCsv(sales))

        shareExportedFile(
            context = context,
            file = file,
            mimeType = "text/csv",
            subject = filter.customTitle.trim().ifBlank { "BillPulse ${grouping.label} Sales Report" },
            chooserTitle = "Export Sales Report (CSV)"
        )
        "Exported ${sales.size} records to ${file.name}"
    } catch (e: Exception) {
        "Export failed: ${e.localizedMessage ?: "Unknown error"}"
    }
}
