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
    WIDE_RULED("Wide Ruled"),
    GRID("Graph Grid"),
    DOT_GRID("Dot Grid"),
    CORNELL("Cornell Notes"),
    MUSIC_STAFF("Music Staff"),
    ISOMETRIC("Isometric Grid"),
    CALLIGRAPHY("Calligraphy"),
    CHECKLIST("To-Do Checklist"),
    LEGAL_PAD("Legal Pad"),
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

    private fun drawBlankPaperOnCanvas(
        canvas: Canvas,
        pageW: Int,
        pageH: Int,
        type: BlankPaperType,
        spacingMm: Float,
        lineColorArgb: Int,
    ) {
        val bg = if (type == BlankPaperType.LEGAL_PAD) Color.rgb(254, 249, 195) else Color.WHITE
        canvas.drawColor(bg)
        val ptPerMm = pageW / 210f
        val effectiveMm = if (type == BlankPaperType.WIDE_RULED) maxOf(spacingMm, 11f) else spacingMm
        val step = (effectiveMm.coerceIn(4f, 18f) * ptPerMm)
        val margin = 12f * ptPerMm
        val strokeScale = (pageW / 595f).coerceAtLeast(0.8f)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lineColorArgb
            strokeWidth = 0.75f * strokeScale
        }
        val marginPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(225, 115, 115)
            strokeWidth = 1.05f * strokeScale
        }

        when (type) {
            BlankPaperType.RULED, BlankPaperType.WIDE_RULED, BlankPaperType.LEGAL_PAD -> {
                var y = margin + step * 2f
                while (y < pageH - margin) {
                    canvas.drawLine(margin, y, pageW - margin, y, paint)
                    y += step
                }
                val mx = margin + 18f * ptPerMm
                canvas.drawLine(mx, margin, mx, pageH - margin, marginPaint)
                if (type == BlankPaperType.LEGAL_PAD) {
                    canvas.drawLine(mx + 2.2f * ptPerMm, margin, mx + 2.2f * ptPerMm, pageH - margin, marginPaint)
                }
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
                        canvas.drawCircle(x, y, 1.35f * strokeScale, paint)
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
                val lineGap = 6.5f * strokeScale
                val staffGap = 38f * strokeScale
                var sy = margin + 24f * strokeScale
                while (sy + lineGap * 4f < pageH - margin) {
                    for (i in 0 until 5) {
                        canvas.drawLine(margin, sy + i * lineGap, pageW - margin, sy + i * lineGap, paint)
                    }
                    sy += lineGap * 4f + staffGap
                }
            }
            BlankPaperType.ISOMETRIC -> {
                val dx = step * 0.866f
                var x = margin
                while (x <= pageW - margin) {
                    canvas.drawLine(x, margin, x, pageH - margin, paint)
                    x += dx
                }
                val diagStep = step
                var y0 = -pageH.toFloat()
                while (y0 < pageH * 2f) {
                    canvas.drawLine(margin, y0, pageW - margin, y0 + (pageW - margin * 2f) * 0.577f, paint)
                    canvas.drawLine(margin, y0, pageW - margin, y0 - (pageW - margin * 2f) * 0.577f, paint)
                    y0 += diagStep
                }
            }
            BlankPaperType.CALLIGRAPHY -> {
                val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = lineColorArgb
                    strokeWidth = 0.7f * strokeScale
                    pathEffect = android.graphics.DashPathEffect(floatArrayOf(6f * strokeScale, 4f * strokeScale), 0f)
                }
                var y = margin + step * 2f
                val bandH = step * 2.2f
                while (y + bandH < pageH - margin) {
                    canvas.drawLine(margin, y, pageW - margin, y, paint)
                    canvas.drawLine(margin, y + bandH * 0.35f, pageW - margin, y + bandH * 0.35f, guidePaint)
                    canvas.drawLine(margin, y + bandH * 0.7f, pageW - margin, y + bandH * 0.7f, paint)
                    canvas.drawLine(margin, y + bandH, pageW - margin, y + bandH, guidePaint)
                    y += bandH + step * 0.9f
                }
            }
            BlankPaperType.CHECKLIST -> {
                paint.style = Paint.Style.STROKE
                val boxSize = minOf(step * 0.62f, 14f * strokeScale)
                var y = margin + step * 2f
                while (y < pageH - margin) {
                    val rect = RectF(margin, y - boxSize, margin + boxSize, y)
                    canvas.drawRoundRect(rect, 2f * strokeScale, 2f * strokeScale, paint)
                    canvas.drawLine(margin + boxSize + 8f * strokeScale, y, pageW - margin, y, paint)
                    y += step * 1.15f
                }
            }
        }
    }

    // Live preview bitmap for Blank Paper PDF so users see exact output before exporting
    suspend fun renderBlankPaperPreview(
        type: BlankPaperType,
        spacingMm: Float = 8f,
        lineColorArgb: Int = Color.rgb(180, 198, 218),
        widthPx: Int = 595,
        heightPx: Int = 842,
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = Bitmap.createBitmap(widthPx.coerceAtLeast(200), heightPx.coerceAtLeast(280), Bitmap.Config.ARGB_8888)
        drawBlankPaperOnCanvas(Canvas(out), out.width, out.height, type, spacingMm, lineColorArgb)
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
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
            drawBlankPaperOnCanvas(page.canvas, pageW, pageH, type, spacingMm, lineColorArgb)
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

    // #19 Before / After Comparison Exporter (preserves original image aspect ratios — zero squishing)
    suspend fun renderBeforeAfter(
        before: Bitmap,
        after: Bitmap,
        splitOverlay: Boolean = false,
        showLabels: Boolean = true,
    ): Bitmap = withContext(Dispatchers.Default) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val out: Bitmap
        var afterLabelX = 24f
        if (splitOverlay) {
            val targetW = maxOf(before.width, after.width).coerceIn(400, 1800)
            val targetH = (targetW * (after.height.toFloat() / after.width.coerceAtLeast(1))).toInt().coerceIn(240, 2200)
            out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawColor(Color.WHITE)
            val half = targetW / 2
            afterLabelX = half + 24f
            fun drawCenterCrop(bmp: Bitmap) {
                val scale = maxOf(targetW.toFloat() / bmp.width.coerceAtLeast(1), targetH.toFloat() / bmp.height.coerceAtLeast(1))
                val dw = bmp.width * scale
                val dh = bmp.height * scale
                val dx = (targetW - dw) * 0.5f
                val dy = (targetH - dh) * 0.5f
                canvas.drawBitmap(bmp, null, RectF(dx, dy, dx + dw, dy + dh), paint)
            }
            canvas.save()
            canvas.clipRect(0, 0, half, targetH)
            drawCenterCrop(before)
            canvas.restore()
            canvas.save()
            canvas.clipRect(half, 0, targetW, targetH)
            drawCenterCrop(after)
            canvas.restore()
            val line = Paint().apply { color = Color.WHITE; strokeWidth = 6f }
            canvas.drawLine(half.toFloat(), 0f, half.toFloat(), targetH.toFloat(), line)
        } else {
            // Side-by-side at TRUE original proportions (height-aligned, zero distortion)
            val gap = 14
            val refH = maxOf(before.height, after.height).coerceIn(320, 1600)
            val rawW1 = (before.width.toFloat() / before.height.coerceAtLeast(1)) * refH
            val rawW2 = (after.width.toFloat() / after.height.coerceAtLeast(1)) * refH
            val maxTotalW = 2400f
            val fit = minOf(1f, (maxTotalW - gap) / (rawW1 + rawW2).coerceAtLeast(1f))
            val w1 = (rawW1 * fit).toInt().coerceAtLeast(1)
            val w2 = (rawW2 * fit).toInt().coerceAtLeast(1)
            val hOut = (refH * fit).toInt().coerceAtLeast(1)
            out = Bitmap.createBitmap(w1 + gap + w2, hOut, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(before, null, RectF(0f, 0f, w1.toFloat(), hOut.toFloat()), paint)
            canvas.drawBitmap(after, null, RectF((w1 + gap).toFloat(), 0f, (w1 + gap + w2).toFloat(), hOut.toFloat()), paint)
            afterLabelX = (w1 + gap + 24).toFloat()
        }
        if (showLabels) {
            val canvas = Canvas(out)
            val labelSize = (out.height * 0.042f).coerceIn(22f, 44f)
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = labelSize
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                setShadowLayer(6f, 2f, 2f, Color.BLACK)
            }
            canvas.drawText("BEFORE", 24f, labelSize + 18f, tp)
            canvas.drawText("AFTER", afterLabelX, labelSize + 18f, tp)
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
                    if (!bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                        val safeBmp = if (bmp.config == Bitmap.Config.HARDWARE) {
                            bmp.copy(Bitmap.Config.ARGB_8888, false)
                        } else bmp
                        try {
                            canvas.drawBitmap(safeBmp, null, RectF(dl, dt, dl + dw, dt + dh), paint)
                        } finally {
                            if (safeBmp !== bmp && !safeBmp.isRecycled) safeBmp.recycle()
                        }
                    }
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
                var safeName = rawName.replace("..", "_").replace(Regex("[^A-Za-z0-9._-]"), "_").trimStart('.').ifEmpty { "file.bin" }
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
