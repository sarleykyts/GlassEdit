package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Multi-up N-per-sheet ISO A4 imposition renderer (2-up or 4-up)
 * with optional wide left binding margin so staples, spirals, or laminators never clip text.
 */
object PrintSheetRenderer {
    const val A4_WIDTH_300DPI = 2480
    const val A4_HEIGHT_300DPI = 3508

    suspend fun renderSheet(
        bitmaps: List<Bitmap>,
        pagesPerSheet: Int = 2,      // 2 or 4
        wideLeftMargin: Boolean = false,
        leftMarginMm: Float = 22f,   // Used when wideLeftMargin == true
        showCutGuides: Boolean = true,
        sheetWidth: Int = A4_WIDTH_300DPI,
        sheetHeight: Int = A4_HEIGHT_300DPI,
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = Bitmap.createBitmap(
            sheetWidth.coerceAtLeast(100),
            sheetHeight.coerceAtLeast(100),
            Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)

        val perSheet = if (pagesPerSheet >= 4) 4 else 2
        val cols = if (perSheet == 4) 2 else 1
        val rows = 2

        val pxPerMmX = out.width / 210f
        val pxPerMmY = out.height / 297f
        val leftPx = (if (wideLeftMargin) leftMarginMm.coerceIn(12f, 45f) else 6f) * pxPerMmX
        val rightPx = 6f * pxPerMmX
        val topPx = 6f * pxPerMmY
        val bottomPx = 6f * pxPerMmY
        val gapX = 6f * pxPerMmX
        val gapY = 6f * pxPerMmY

        val usableW = (out.width - leftPx - rightPx - gapX * (cols - 1)).coerceAtLeast(10f)
        val usableH = (out.height - topPx - bottomPx - gapY * (rows - 1)).coerceAtLeast(10f)
        val slotW = usableW / cols
        val slotH = usableH / rows

        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.rgb(180, 190, 202)
            strokeWidth = (out.width / 2480f * 2f).coerceAtLeast(1f)
        }
        val marginHintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.rgb(203, 213, 225)
            strokeWidth = (out.width / 2480f * 2f).coerceAtLeast(1f)
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(12f, 10f), 0f)
        }

        // Subtle binding gutter marker when wideLeftMargin is enabled (preview/guide only when showCutGuides)
        if (wideLeftMargin && showCutGuides) {
            canvas.drawLine(leftPx - 2f * pxPerMmX, 0f, leftPx - 2f * pxPerMmX, out.height.toFloat(), marginHintPaint)
        }

        val count = minOf(perSheet, bitmaps.size)
        for (i in 0 until count) {
            val bmp = bitmaps[i]
            if (bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) continue
            val r = i / cols
            val c = i % cols
            val sl = leftPx + c * (slotW + gapX)
            val st = topPx + r * (slotH + gapY)

            // Fit image inside slot preserving aspect ratio (no cropping of document text!)
            val scale = minOf(slotW / bmp.width.toFloat(), slotH / bmp.height.toFloat())
            val drawW = bmp.width * scale
            val drawH = bmp.height * scale
            val dl = sl + (slotW - drawW) * 0.5f
            val dt = st + (slotH - drawH) * 0.5f
            val dst = RectF(dl, dt, dl + drawW, dt + drawH)

            val safeBmp = if (bmp.config == Bitmap.Config.HARDWARE) {
                bmp.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                bmp
            }
            try {
                canvas.drawBitmap(safeBmp, null, dst, imgPaint)
                if (showCutGuides) {
                    canvas.drawRect(sl, st, sl + slotW, st + slotH, borderPaint)
                }
            } finally {
                if (safeBmp !== bmp && !safeBmp.isRecycled) safeBmp.recycle()
            }
        }
        out
    }
}
