package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class BlankPaperType(val label: String) {
    RULED("Ruled Lined"),
    GRID("Graph Grid"),
    DOT_GRID("Dot Grid"),
    CORNELL("Cornell Notes"),
    MUSIC_STAFF("Music Staff"),
}

data class PrintMetrics(
    val widthCmAt300: Float,
    val heightCmAt300: Float,
    val widthCmAt150: Float,
    val heightCmAt150: Float,
    val megapixels: Float,
    val recommendation: String,
)

/**
 * Pure offline print, document, comparison, contact-sheet, and archive utilities:
 * - #15 Simple offline Barcode / Data-Matrix Graphic Generator (Code-39 visual barcode)
 * - #16 Printable Blank Paper Generator (A4 PDF)
 * - #17 Page Numbering & Header/Footer Stamper
 * - #18 Print-Size & DPI Calculator
 * - #19 Before / After Comparison Exporter
 * - #20 Contact Sheet / Index PDF Generator
 * - #21 Batch ZIP Exporter
 */
object PrintAndUtilityProcessors {

    // #15 Pure offline Code-39 Barcode Generator (no external deps)
    private val CODE39_MAP = mapOf(
        '0' to "nnnwwnwnn", '1' to "wnnwnnnnw", '2' to "nnwwnnnnw", '3' to "wnwwnnnnn",
        '4' to "nnnwwnnnw", '5' to "wnnwwnnnn", '6' to "nnwwwnnnn", '7' to "nnnwnnwnw",
        '8' to "wnnwnnwnn", '9' to "nnwwnnwnn", 'A' to "wnnnnwnnw", 'B' to "nnwnnwnnw",
        'C' to "wnwnnwnnn", 'D' to "nnnnwwnnw", 'E' to "wnnnwwnnn", 'F' to "nnwnwwnnn",
        'G' to "nnnnnwwnw", 'H' to "wnnnnwwnn", 'I' to "nnwnnwwnn", 'J' to "nnnnwwwnn",
        'K' to "wnnnnnnww", 'L' to "nnwnnnnww", 'M' to "wnwnnnnwn", 'N' to "nnnnwnnww",
        'O' to "wnnnwnnwn", 'P' to "nnwnwnnwn", 'Q' to "nnnnnnwww", 'R' to "wnnnnnwwn",
        'S' to "nnwnnnwwn", 'T' to "nnnnwnwwn", 'U' to "wwnnnnnnw", 'V' to "nwwnnnnnw",
        'W' to "wwwnnnnnn", 'X' to "nwnnwnnnw", 'Y' to "wwnnwnnnn", 'Z' to "nwwnwnnnn",
        '-' to "nwnnnnwnw", '.' to "wwnnnnwnn", ' ' to "nwwnnnwnn", '$' to "nwnwnwnnn",
        '/' to "nwnwnnnwn", '+' to "nwnnnwnwn", '%' to "nnnwnwnwn", '*' to "nwnnwnwnn",
    )

    suspend fun generateCode39Barcode(
        rawText: String,
        widthPx: Int = 960,
        heightPx: Int = 340,
        includeLabel: Boolean = true,
    ): Bitmap = withContext(Dispatchers.Default) {
        val cleaned = rawText.uppercase().filter { it in CODE39_MAP && it != '*' }.ifEmpty { "CROPLY" }
        val encoded = "*$cleaned*"
        val modules = mutableListOf<Pair<Boolean, Int>>() // (isBar, widthUnits)
        for (c in encoded) {
            val pat = CODE39_MAP[c] ?: continue
            pat.forEachIndexed { idx, ch ->
                modules.add((idx % 2 == 0) to (if (ch == 'w') 3 else 1))
            }
            modules.add(false to 1) // inter-char gap
        }
        val totalUnits = modules.sumOf { it.second }.coerceAtLeast(1)
        val out = Bitmap.createBitmap(widthPx.coerceAtLeast(320), heightPx.coerceAtLeast(140), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)

        val padX = out.width * 0.06f
        val barAreaW = out.width - padX * 2f
        val unitW = barAreaW / totalUnits
        val barTop = out.height * 0.12f
        val barBottom = if (includeLabel) out.height * 0.76f else out.height * 0.88f

        val barPaint = Paint().apply { color = Color.BLACK }
        var curX = padX
        for ((isBar, units) in modules) {
            val segW = units * unitW
            if (isBar) canvas.drawRect(curX, barTop, curX + segW, barBottom, barPaint)
            curX += segW
        }
        if (includeLabel) {
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = (out.height * 0.13f).coerceIn(16f, 44f)
                typeface = Typeface.MONOSPACE
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(cleaned, out.width * 0.5f, out.height * 0.91f, tp)
        }
        out
    }

    // #16 Printable Blank A4 Paper Generator (exact 595 x 842 pt)
    suspend fun generateBlankPaperA4Pdf(
        type: BlankPaperType,
        spacingMm: Float = 8f,
        lineColorArgb: Int = Color.rgb(180, 198, 218),
    ): ByteArray = withContext(Dispatchers.Default) {
        val pdf = PdfDocument()
        try {
            val pageW = 595
            val pageH = 842
            val ptPerMm = 595f / 210f
            val step = (spacingMm.coerceIn(4f, 18f) * ptPerMm)
            val margin = 12f * ptPerMm

            val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = lineColorArgb
                strokeWidth = 0.75f
            }
            val marginPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(225, 130, 130)
                strokeWidth = 1.0f
            }

            when (type) {
                BlankPaperType.RULED -> {
                    var y = margin + step * 2f
                    while (y < pageH - margin) {
                        canvas.drawLine(margin, y, pageW - margin, y, paint)
                        y += step
                    }
                    canvas.drawLine(margin + 18f * ptPerMm, margin, margin + 18f * ptPerMm, pageH - margin, marginPaint)
                }
                BlankPaperType.GRID -> {
                    var x = margin
                    while (x <= pageW - margin) {
                        canvas.drawLine(x, margin, x, pageH - margin, paint)
                        x += step
                    }
                    var y = margin
                    while (y <= pageH - margin) {
                        canvas.drawLine(margin, y, pageW - margin, y, paint)
                        y += step
                    }
                }
                BlankPaperType.DOT_GRID -> {
                    paint.style = Paint.Style.FILL
                    var y = margin
                    while (y <= pageH - margin) {
                        var x = margin
                        while (x <= pageW - margin) {
                            canvas.drawCircle(x, y, 1.35f, paint)
                            x += step
                        }
                        y += step
                    }
                }
                BlankPaperType.CORNELL -> {
                    val cueX = margin + 52f * ptPerMm
                    val summaryY = pageH - margin - 42f * ptPerMm
                    var y = margin + 22f * ptPerMm
                    while (y < summaryY) {
                        canvas.drawLine(margin, y, pageW - margin, y, paint)
                        y += step
                    }
                    canvas.drawLine(cueX, margin + 22f * ptPerMm, cueX, summaryY, marginPaint)
                    canvas.drawLine(margin, summaryY, pageW - margin, summaryY, marginPaint)
                    canvas.drawLine(margin, margin + 22f * ptPerMm, pageW - margin, margin + 22f * ptPerMm, marginPaint)
                }
                BlankPaperType.MUSIC_STAFF -> {
                    val lineGap = 6.5f
                    val staffGap = 38f
                    var sy = margin + 24f
                    while (sy + lineGap * 4f < pageH - margin) {
                        for (i in 0 until 5) {
                            canvas.drawLine(margin, sy + i * lineGap, pageW - margin, sy + i * lineGap, paint)
                        }
                        sy += lineGap * 4f + staffGap
                    }
                }
            }
            pdf.finishPage(page)
            val out = ByteArrayOutputStream()
            pdf.writeTo(out)
            out.toByteArray()
        } finally {
            pdf.close()
        }
    }

    // #17 Page Numbering & Header/Footer Stamper
    suspend fun stampHeaderFooter(
        source: Bitmap,
        headerText: String = "",
        footerText: String = "",
        pageNumberText: String = "",
        textColorArgb: Int = Color.rgb(71, 85, 105),
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val sz = (minOf(out.width, out.height) * 0.026f).coerceIn(14f, 44f)
        val pad = sz * 1.15f
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColorArgb
            textSize = sz
            typeface = Typeface.SANS_SERIF
        }
        if (headerText.isNotBlank()) {
            tp.textAlign = Paint.Align.CENTER
            canvas.drawText(headerText.trim(), out.width * 0.5f, pad + sz * 0.6f, tp)
        }
        if (footerText.isNotBlank()) {
            tp.textAlign = Paint.Align.LEFT
            canvas.drawText(footerText.trim(), pad, out.height - pad * 0.55f, tp)
        }
        if (pageNumberText.isNotBlank()) {
            tp.textAlign = Paint.Align.RIGHT
            canvas.drawText(pageNumberText.trim(), out.width - pad, out.height - pad * 0.55f, tp)
        }
        out
    }

    // #18 Print-Size & DPI Calculator
    fun calculatePrintMetrics(widthPx: Int, heightPx: Int): PrintMetrics {
        val w = widthPx.coerceAtLeast(1)
        val h = heightPx.coerceAtLeast(1)
        val w300 = w / 300f * 2.54f
        val h300 = h / 300f * 2.54f
        val w150 = w / 150f * 2.54f
        val h150 = h / 150f * 2.54f
        val mp = (w.toLong() * h.toLong()) / 1_000_000f
        val rec = when {
            w300 >= 21f && h300 >= 29.7f -> "Sharp full A4 print at 300 DPI"
            w150 >= 21f && h150 >= 29.7f -> "Good A4 print at 150 DPI (or smaller glossy print at 300 DPI)"
            w300 >= 10f && h300 >= 15f -> "Sharp 4×6\" photo or ID print at 300 DPI"
            else -> "Best for small prints or screen sharing"
        }
        return PrintMetrics(w300, h300, w150, h150, mp, rec)
    }

    // #19 Before / After Comparison Exporter
    suspend fun renderBeforeAfter(
        before: Bitmap,
        after: Bitmap,
        splitOverlay: Boolean = false,
        showLabels: Boolean = true,
    ): Bitmap = withContext(Dispatchers.Default) {
        val targetW = 1600
        val targetH = (targetW * (after.height.toFloat() / after.width.coerceAtLeast(1))).toInt().coerceIn(200, 2200)
        val out = Bitmap.createBitmap(if (splitOverlay) targetW else targetW + 12, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        if (splitOverlay) {
            val half = targetW / 2
            canvas.save()
            canvas.clipRect(0, 0, half, targetH)
            canvas.drawBitmap(before, null, RectF(0f, 0f, targetW.toFloat(), targetH.toFloat()), paint)
            canvas.restore()
            canvas.save()
            canvas.clipRect(half, 0, targetW, targetH)
            canvas.drawBitmap(after, null, RectF(0f, 0f, targetW.toFloat(), targetH.toFloat()), paint)
            canvas.restore()
            val line = Paint().apply { color = Color.WHITE; strokeWidth = 6f }
            canvas.drawLine(half.toFloat(), 0f, half.toFloat(), targetH.toFloat(), line)
        } else {
            val cellW = (targetW - 12) / 2f
            canvas.drawBitmap(before, null, RectF(0f, 0f, cellW, targetH.toFloat()), paint)
            canvas.drawBitmap(after, null, RectF(cellW + 12f, 0f, targetW.toFloat() + 12f, targetH.toFloat()), paint)
        }
        if (showLabels) {
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 36f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                setShadowLayer(6f, 2f, 2f, Color.BLACK)
            }
            canvas.drawText("BEFORE", 24f, 54f, tp)
            canvas.drawText("AFTER", out.width * 0.5f + 24f, 54f, tp)
        }
        out
    }

    // #20 Contact Sheet / Index PDF Generator
    suspend fun generateContactSheetPdf(
        items: List<Pair<String, Bitmap>>,
        cols: Int = 3,
    ): ByteArray = withContext(Dispatchers.Default) {
        val pdf = PdfDocument()
        try {
            val pageW = 595
            val pageH = 842
            val cCount = cols.coerceIn(2, 5)
            val rCount = 4
            val perPage = cCount * rCount
            val margin = 28f
            val gap = 12f
            val cellW = (pageW - margin * 2f - gap * (cCount - 1)) / cCount
            val cellH = (pageH - margin * 2f - gap * (rCount - 1)) / rCount
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(30, 41, 59)
                textSize = 8.5f
                textAlign = Paint.Align.CENTER
            }
            val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = Color.rgb(203, 213, 225)
                strokeWidth = 0.8f
            }

            var idx = 0
            var pageNum = 1
            while (idx < items.size) {
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                for (slot in 0 until perPage) {
                    if (idx >= items.size) break
                    val (label, bmp) = items[idx]
                    val r = slot / cCount
                    val c = slot % cCount
                    val x = margin + c * (cellW + gap)
                    val y = margin + r * (cellH + gap)
                    canvas.drawRect(x, y, x + cellW, y + cellH, border)
                    val imgH = cellH - 18f
                    val scale = minOf((cellW - 8f) / bmp.width.coerceAtLeast(1), (imgH - 8f) / bmp.height.coerceAtLeast(1))
                    val dw = bmp.width * scale
                    val dh = bmp.height * scale
                    val dl = x + (cellW - dw) * 0.5f
                    val dt = y + (imgH - dh) * 0.5f
                    canvas.drawBitmap(bmp, null, RectF(dl, dt, dl + dw, dt + dh), paint)
                    canvas.drawText(label.take(22), x + cellW * 0.5f, y + cellH - 5f, tp)
                    idx++
                }
                pdf.finishPage(page)
                pageNum++
            }
            val out = ByteArrayOutputStream()
            pdf.writeTo(out)
            out.toByteArray()
        } finally {
            pdf.close()
        }
    }

    // #21 Batch ZIP Exporter
    suspend fun createZip(files: List<Pair<String, ByteArray>>): ByteArray = withContext(Dispatchers.IO) {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            val used = mutableSetOf<String>()
            for ((rawName, bytes) in files) {
                var safeName = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifEmpty { "file.bin" }
                if (!used.add(safeName)) {
                    val base = safeName.substringBeforeLast('.')
                    val ext = safeName.substringAfterLast('.', "")
                    var n = 2
                    while (!used.add(if (ext.isNotEmpty()) "${base}_$n.$ext" else "${base}_$n")) n++
                    safeName = if (ext.isNotEmpty()) "${base}_$n.$ext" else "${base}_$n"
                }
                zos.putNextEntry(ZipEntry(safeName))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        baos.toByteArray()
    }
}
