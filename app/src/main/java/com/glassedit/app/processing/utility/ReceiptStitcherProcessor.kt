package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Vertically stitches multiple receipts, chat screenshots, or long document captures
 * into a single seamless tall image with optional overlap trimming and divider lines.
 */
object ReceiptStitcherProcessor {

    suspend fun stitchVertical(
        bitmaps: List<Bitmap>,
        overlapTrimPx: Int = 0,
        dividerThicknessPx: Int = 0,
        dividerColorArgb: Int = Color.rgb(203, 213, 225),
        maxOutputWidth: Int = 1400,
    ): Bitmap = withContext(Dispatchers.Default) {
        val valid = bitmaps.filter { !it.isRecycled && it.width > 0 && it.height > 0 }
        require(valid.isNotEmpty()) { "No images selected to stitch" }

        val targetW = valid.maxOf { it.width }.coerceIn(64, maxOutputWidth)
        val scaledHeights = valid.mapIndexed { idx, bmp ->
            val sh = (bmp.height.toFloat() * (targetW.toFloat() / bmp.width.toFloat())).toInt().coerceAtLeast(1)
            val trim = if (idx > 0) overlapTrimPx.coerceIn(0, (sh * 0.45f).toInt()) else 0
            (sh - trim).coerceAtLeast(1)
        }
        val totalDivider = (valid.size - 1).coerceAtLeast(0) * dividerThicknessPx.coerceAtLeast(0)
        val totalH = (scaledHeights.sum() + totalDivider).coerceIn(1, 14000)

        val out = Bitmap.createBitmap(targetW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)

        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val divPaint = Paint().apply { color = dividerColorArgb }

        var curY = 0
        valid.forEachIndexed { idx, bmp ->
            val scale = targetW.toFloat() / bmp.width.toFloat()
            val fullScaledH = (bmp.height * scale).toInt().coerceAtLeast(1)
            val trimPx = if (idx > 0) overlapTrimPx.coerceIn(0, (fullScaledH * 0.45f).toInt()) else 0
            val srcTop = (trimPx / scale).toInt().coerceIn(0, (bmp.height - 1).coerceAtLeast(0))
            val drawH = scaledHeights[idx]
            if (curY >= totalH) return@forEachIndexed
            val clippedH = minOf(drawH, totalH - curY)

            val safe = if (bmp.config == Bitmap.Config.HARDWARE) bmp.copy(Bitmap.Config.ARGB_8888, false) else bmp
            try {
                val srcRect = Rect(0, srcTop, safe.width, safe.height)
                val dstRect = Rect(0, curY, targetW, curY + clippedH)
                canvas.drawBitmap(safe, srcRect, dstRect, imgPaint)
            } finally {
                if (safe !== bmp && !safe.isRecycled) safe.recycle()
            }
            curY += clippedH
            if (idx < valid.lastIndex && dividerThicknessPx > 0 && curY < totalH) {
                val dEnd = minOf(curY + dividerThicknessPx, totalH)
                canvas.drawRect(0f, curY.toFloat(), targetW.toFloat(), dEnd.toFloat(), divPaint)
                curY = dEnd
            }
        }
        out
    }
}
