package com.omerfarukay.paysnap.features.settlements.data

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.omerfarukay.paysnap.features.settlements.domain.GroupSummaryReportData
import com.omerfarukay.paysnap.features.settlements.domain.ReportLabels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.Normalizer
import java.util.Locale

/**
 * Generates a styled A4 PDF group expense & settlement report using Android's native PdfDocument
 * and exposes share helpers backed by FileProvider.
 */
object GroupSummaryPdfGenerator {

    private const val PAGE_WIDTH = 595 // A4 at 72 dpi
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 36f
    private const val CONTENT_WIDTH = PAGE_WIDTH - MARGIN * 2f

    private val brandTeal = Color.parseColor("#0F766E")
    private val brandTealSoft = Color.parseColor("#F0FDFA")
    private val slate900 = Color.parseColor("#0F172A")
    private val slate600 = Color.parseColor("#475569")
    private val slate400 = Color.parseColor("#94A3B8")
    private val slate100 = Color.parseColor("#F1F5F9")
    private val borderGray = Color.parseColor("#E2E8F0")
    private val emerald600 = Color.parseColor("#16A34A")
    private val emeraldBg = Color.parseColor("#DCFCE7")
    private val crimson600 = Color.parseColor("#DC2626")

    suspend fun generatePdfUri(
        context: Context,
        data: GroupSummaryReportData,
        labels: ReportLabels,
    ): Uri = withContext(Dispatchers.IO) {
        val document = PdfDocument()
        try {
            renderDocument(document, data, labels)

            val reportsDir = File(context.cacheDir, "reports").apply { mkdirs() }
            // Keep cache tidy by pruning older temporary reports
            reportsDir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach {
                runCatching { it.delete() }
            }

            val safeName = sanitizeFileName(data.groupName)
            val outFile = File(reportsDir, "denk_${safeName}_${System.currentTimeMillis()}.pdf")

            FileOutputStream(outFile).use { fos ->
                document.writeTo(fos)
            }

            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile,
            )
        } finally {
            runCatching { document.close() }
        }
    }

    fun sharePdf(context: Context, pdfUri: Uri, chooserTitle: String, subject: String): Boolean {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, pdfUri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            clipData = ClipData.newRawUri(subject, pdfUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return try {
            context.startActivity(chooser)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    fun shareText(context: Context, text: String, chooserTitle: String, subject: String): Boolean {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return try {
            context.startActivity(chooser)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    private fun renderDocument(
        document: PdfDocument,
        data: GroupSummaryReportData,
        labels: ReportLabels,
    ) {
        val currency = data.currency
        var pageNumber = 1
        var page: PdfDocument.Page? =
            document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        var canvas = page!!.canvas
        var y = MARGIN

        try {
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1f
                color = borderGray
            }
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 20f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(215, 255, 255, 255)
                textSize = 10f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = slate900
                textSize = 13f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = slate900
                textSize = 10.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val bodyBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = slate900
                textSize = 10.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = slate600
                textSize = 9.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val rightBoldPaint = Paint(bodyBoldPaint).apply { textAlign = Paint.Align.RIGHT }
            val rightMutedPaint = Paint(mutedPaint).apply { textAlign = Paint.Align.RIGHT }

            fun drawFooter(targetCanvas: Canvas, num: Int) {
                val footerY = PAGE_HEIGHT - 22f
                strokePaint.color = borderGray
                targetCanvas.drawLine(MARGIN, footerY - 14f, PAGE_WIDTH - MARGIN, footerY - 14f, strokePaint)
                val footerPaint = Paint(mutedPaint).apply { color = slate400; textSize = 8.5f }
                targetCanvas.drawText(labels.footerBrand, MARGIN, footerY, footerPaint)
                val pageNumPaint = Paint(footerPaint).apply { textAlign = Paint.Align.RIGHT }
                targetCanvas.drawText("#$num", PAGE_WIDTH - MARGIN, footerY, pageNumPaint)
            }

            fun ensureSpace(neededHeight: Float, onNewPage: (() -> Unit)? = null) {
                if (y + neededHeight > PAGE_HEIGHT - 46f) {
                    drawFooter(canvas, pageNumber)
                    page?.let { document.finishPage(it) }
                    page = null
                    pageNumber += 1
                    val nextPage = document.startPage(
                        PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
                    )
                    page = nextPage
                    canvas = nextPage.canvas
                    y = MARGIN
                    onNewPage?.invoke()
                }
            }

            // 1. HEADER BANNER
            val headerRect = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 78f)
            fillPaint.color = brandTeal
            canvas.drawRoundRect(headerRect, 12f, 12f, fillPaint)

            canvas.drawText(truncateText(data.groupName, titlePaint, CONTENT_WIDTH - 120f), MARGIN + 18f, y + 34f, titlePaint)
            canvas.drawText(
                truncateText("${labels.reportTitle}  •  ${data.generatedAtFormatted}", subtitlePaint, CONTENT_WIDTH - 120f),
                MARGIN + 18f,
                y + 56f,
                subtitlePaint,
            )

            // Currency pill on top-right of banner
            val badgeText = currency.code
            val badgePaint = Paint(bodyBoldPaint).apply {
                color = brandTeal
                textSize = 11f
                textAlign = Paint.Align.CENTER
            }
            val badgeRect = RectF(PAGE_WIDTH - MARGIN - 64f, y + 24f, PAGE_WIDTH - MARGIN - 16f, y + 50f)
            fillPaint.color = Color.WHITE
            canvas.drawRoundRect(badgeRect, 13f, 13f, fillPaint)
            canvas.drawText(badgeText, badgeRect.centerX(), badgeRect.centerY() + 4f, badgePaint)

            y += 94f

            // 2. KPI STRIP (3 Cards)
            val gap = 10f
            val cardW = (CONTENT_WIDTH - gap * 2f) / 3f
            val kpiItems = listOf(
                labels.totalSpending to currency.formatMinor(data.totalSpendingMinor),
                labels.expensesLabel to data.expenseCount.toString(),
                labels.membersLabel to data.memberRows.size.toString(),
            )
            kpiItems.forEachIndexed { idx, (label, value) ->
                val left = MARGIN + idx * (cardW + gap)
                val rect = RectF(left, y, left + cardW, y + 56f)
                fillPaint.color = if (idx == 0) brandTealSoft else slate100
                canvas.drawRoundRect(rect, 10f, 10f, fillPaint)
                strokePaint.color = if (idx == 0) Color.parseColor("#99F6E4") else borderGray
                canvas.drawRoundRect(rect, 10f, 10f, strokePaint)

                canvas.drawText(truncateText(label, mutedPaint, cardW - 20f), left + 12f, y + 20f, mutedPaint)
                val valPaint = Paint(bodyBoldPaint).apply {
                    textSize = 15f
                    color = if (idx == 0) brandTeal else slate900
                }
                canvas.drawText(truncateText(value, valPaint, cardW - 20f), left + 12f, y + 43f, valPaint)
            }
            y += 76f

            // 3. SETTLEMENT PLAN SECTION
            ensureSpace(64f)
            canvas.drawText(labels.settlementsHeader, MARGIN, y, sectionPaint)
            y += 12f

            if (data.settlements.isEmpty()) {
                val settledRect = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 36f)
                fillPaint.color = emeraldBg
                canvas.drawRoundRect(settledRect, 8f, 8f, fillPaint)
                val settledPaint = Paint(bodyBoldPaint).apply { color = emerald600 }
                canvas.drawText(
                    truncateText(labels.allSettledMessage, settledPaint, CONTENT_WIDTH - 28f),
                    MARGIN + 14f,
                    y + 22f,
                    settledPaint,
                )
                y += 52f
            } else {
                data.settlements.forEachIndexed { index, tx ->
                    ensureSpace(34f)
                    val rowRect = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 30f)
                    fillPaint.color = if (index % 2 == 0) brandTealSoft else Color.WHITE
                    canvas.drawRoundRect(rowRect, 6f, 6f, fillPaint)
                    strokePaint.color = borderGray
                    canvas.drawRoundRect(rowRect, 6f, 6f, strokePaint)

                    val amountMaxWidth = 110f
                    val transferText = "${tx.fromName}  ->  ${tx.toName}"
                    canvas.drawText(
                        truncateText(transferText, bodyPaint, CONTENT_WIDTH - amountMaxWidth - 32f),
                        MARGIN + 12f,
                        y + 19f,
                        bodyPaint,
                    )
                    rightBoldPaint.color = brandTeal
                    canvas.drawText(
                        truncateText(currency.formatMinor(tx.amountMinor), rightBoldPaint, amountMaxWidth),
                        PAGE_WIDTH - MARGIN - 12f,
                        y + 19f,
                        rightBoldPaint,
                    )
                    y += 35f
                }
                y += 12f
            }

            // 4. MEMBER BALANCES TABLE
            val colPaidX = MARGIN + CONTENT_WIDTH * 0.56f
            val colShareX = MARGIN + CONTENT_WIDTH * 0.78f
            val colNetX = PAGE_WIDTH - MARGIN - 10f
            val colAmountMaxW = CONTENT_WIDTH * 0.20f

            fun drawBalancesTableHeader() {
                val headerBar = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 24f)
                fillPaint.color = slate100
                canvas.drawRoundRect(headerBar, 6f, 6f, fillPaint)
                rightMutedPaint.color = slate600
                canvas.drawText(truncateText(labels.membersLabel, mutedPaint, CONTENT_WIDTH * 0.34f), MARGIN + 10f, y + 16f, mutedPaint)
                canvas.drawText(truncateText(labels.paidLabel, rightMutedPaint, colAmountMaxW), colPaidX, y + 16f, rightMutedPaint)
                canvas.drawText(truncateText(labels.shareLabel, rightMutedPaint, colAmountMaxW), colShareX, y + 16f, rightMutedPaint)
                canvas.drawText(truncateText(labels.netLabel, rightMutedPaint, colAmountMaxW), colNetX, y + 16f, rightMutedPaint)
                y += 28f
            }

            ensureSpace(72f)
            canvas.drawText(labels.balancesHeader, MARGIN, y, sectionPaint)
            y += 12f
            drawBalancesTableHeader()

            data.memberRows.forEachIndexed { index, row ->
                ensureSpace(26f, onNewPage = { drawBalancesTableHeader() })
                if (index % 2 == 1) {
                    fillPaint.color = Color.parseColor("#F8FAFC")
                    canvas.drawRect(MARGIN, y - 4f, PAGE_WIDTH - MARGIN, y + 20f, fillPaint)
                }
                canvas.drawText(truncateText(row.displayName, bodyBoldPaint, CONTENT_WIDTH * 0.34f), MARGIN + 10f, y + 12f, bodyBoldPaint)
                rightMutedPaint.color = slate600
                canvas.drawText(truncateText(currency.formatMinor(row.paidMinor), rightMutedPaint, colAmountMaxW), colPaidX, y + 12f, rightMutedPaint)
                canvas.drawText(truncateText(currency.formatMinor(row.owedMinor), rightMutedPaint, colAmountMaxW), colShareX, y + 12f, rightMutedPaint)

                val netSign = if (row.netMinor > 0L) "+" else ""
                rightBoldPaint.color = when {
                    row.netMinor > 0L -> emerald600
                    row.netMinor < 0L -> crimson600
                    else -> slate600
                }
                canvas.drawText(
                    truncateText("$netSign${currency.formatMinor(row.netMinor)}", rightBoldPaint, colAmountMaxW),
                    colNetX,
                    y + 12f,
                    rightBoldPaint,
                )
                y += 24f
            }
            y += 18f

            // 5. RECENT EXPENSES LIST
            if (data.recentExpenses.isNotEmpty()) {
                fun drawRecentExpensesHeader() {
                    canvas.drawText(labels.recentExpensesHeader, MARGIN, y, sectionPaint)
                    y += 14f
                }

                ensureSpace(64f)
                drawRecentExpensesHeader()

                data.recentExpenses.forEachIndexed { index, exp ->
                    ensureSpace(24f, onNewPage = { drawRecentExpensesHeader() })
                    if (index % 2 == 0) {
                        fillPaint.color = Color.parseColor("#F8FAFC")
                        canvas.drawRect(MARGIN, y - 4f, PAGE_WIDTH - MARGIN, y + 18f, fillPaint)
                    }
                    canvas.drawText(truncateText(exp.title, bodyPaint, CONTENT_WIDTH * 0.50f), MARGIN + 10f, y + 11f, bodyPaint)
                    rightMutedPaint.color = slate400
                    canvas.drawText(truncateText(exp.dateFormatted, rightMutedPaint, CONTENT_WIDTH * 0.22f), colShareX, y + 11f, rightMutedPaint)
                    rightBoldPaint.color = slate900
                    canvas.drawText(truncateText(currency.formatMinor(exp.totalMinor), rightBoldPaint, colAmountMaxW), colNetX, y + 11f, rightBoldPaint)
                    y += 22f
                }

                if (data.hasMoreExpenses && labels.recentExpensesLimitNote.isNotBlank()) {
                    ensureSpace(20f)
                    y += 6f
                    mutedPaint.color = slate400
                    canvas.drawText(
                        truncateText(labels.recentExpensesLimitNote, mutedPaint, CONTENT_WIDTH - 20f),
                        MARGIN + 10f,
                        y + 8f,
                        mutedPaint,
                    )
                    mutedPaint.color = slate600
                    y += 18f
                }
            }

            drawFooter(canvas, pageNumber)
            page?.let { document.finishPage(it) }
            page = null
        } finally {
            // Ensure an open page is always finished so document.close() in the caller
            // never masks the original exception with IllegalStateException("Current page not finished!").
            page?.let { runCatching { document.finishPage(it) } }
        }
    }

    internal fun sanitizeFileName(groupName: String): String {
        val turkishMapped = buildString(groupName.length) {
            for (ch in groupName) {
                when (ch) {
                    'ç', 'Ç' -> append('c')
                    'ğ', 'Ğ' -> append('g')
                    'ı', 'İ' -> append('i')
                    'ö', 'Ö' -> append('o')
                    'ş', 'Ş' -> append('s')
                    'ü', 'Ü' -> append('u')
                    else -> append(ch)
                }
            }
        }
        val ascii = Normalizer.normalize(turkishMapped, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        return ascii
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "group" }
            .take(28)
    }

    private fun truncateText(text: String, paint: Paint, maxWidth: Float): String =
        truncateTextByWidth(text, maxWidth) { paint.measureText(it) }

    internal fun truncateTextByWidth(
        text: String,
        maxWidth: Float,
        measure: (String) -> Float,
    ): String {
        if (text.isEmpty() || measure(text) <= maxWidth) return text
        val ellipsis = "\u2026"
        var end = text.length
        while (end > 0) {
            // Never slice between a UTF-16 high/low surrogate pair (e.g. emoji)
            end = text.offsetByCodePoints(end, -1)
            if (end == 0) break
            val candidate = text.substring(0, end) + ellipsis
            if (measure(candidate) <= maxWidth) return candidate
        }
        return ellipsis
    }
}
