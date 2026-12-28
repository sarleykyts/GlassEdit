package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class WatermarkPosition(val label: String) {
    TOP_LEFT("Top Left"),
    TOP_CENTER("Top Center"),
    TOP_RIGHT("Top Right"),
    CENTER("Center"),
    BOTTOM_LEFT("Bottom Left"),
    BOTTOM_CENTER("Bottom Center"),
    BOTTOM_RIGHT("Bottom Right"),
    TILED("Tiled (Diagonal)"),
}

object WatermarkProcessor {

    suspend fun applyTextWatermark(
        source: Bitmap,
        text: String,
        alpha: Int = 150,
        textSizeRatio: Float = 0.055f,
        position: WatermarkPosition = WatermarkPosition.BOTTOM_RIGHT,
        colorArgb: Int = Color.WHITE,
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = if (source.config == Bitmap.Config.ARGB_8888 && source.isMutable) {
            source.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            val tmp = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val hwCopy = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
            try {
                Canvas(tmp).drawBitmap(hwCopy, 0f, 0f, null)
            } finally {
                if (hwCopy !== source && !hwCopy.isRecycled) hwCopy.recycle()
            }
            tmp
        }
        if (text.isBlank()) return@withContext out
        val canvas = Canvas(out)
        val a = alpha.coerceIn(20, 255)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(a, Color.red(colorArgb), Color.green(colorArgb), Color.blue(colorArgb))
            textSize = (minOf(out.width, out.height) * textSizeRatio).coerceAtLeast(18f)
            val isDark = (Color.red(colorArgb) * 30 + Color.green(colorArgb) * 59 + Color.blue(colorArgb) * 11) / 100 < 128
            setShadowLayer(4f, 1.5f, 1.5f, if (isDark) Color.argb((a * 0.55f).toInt(), 255, 255, 255) else Color.argb((a * 0.7f).toInt(), 0, 0, 0))
            isFakeBoldText = true
        }
        val margin = minOf(out.width, out.height) * 0.045f
        val topY = margin - paint.ascent()
        val centerY = out.height * 0.5f - (paint.descent() + paint.ascent()) * 0.5f

        when (position) {
            WatermarkPosition.TOP_LEFT -> {
                paint.textAlign = Paint.Align.LEFT
                canvas.drawText(text, margin, topY, paint)
            }
            WatermarkPosition.TOP_CENTER -> {
                paint.textAlign = Paint.Align.CENTER
                canvas.drawText(text, out.width * 0.5f, topY, paint)
            }
            WatermarkPosition.TOP_RIGHT -> {
                paint.textAlign = Paint.Align.RIGHT
                canvas.drawText(text, out.width - margin, topY, paint)
            }
            WatermarkPosition.CENTER -> {
                paint.textAlign = Paint.Align.CENTER
                canvas.drawText(text, out.width * 0.5f, centerY, paint)
            }
            WatermarkPosition.BOTTOM_LEFT -> {
                paint.textAlign = Paint.Align.LEFT
                canvas.drawText(text, margin, out.height - margin, paint)
            }
            WatermarkPosition.BOTTOM_CENTER -> {
                paint.textAlign = Paint.Align.CENTER
                canvas.drawText(text, out.width * 0.5f, out.height - margin, paint)
            }
            WatermarkPosition.BOTTOM_RIGHT -> {
                paint.textAlign = Paint.Align.RIGHT
                canvas.drawText(text, out.width - margin, out.height - margin, paint)
            }
            WatermarkPosition.TILED -> {
                paint.textAlign = Paint.Align.CENTER
                canvas.save()
                canvas.rotate(-30f, out.width * 0.5f, out.height * 0.5f)
                val stepX = (paint.measureText(text) + paint.textSize * 2.2f).coerceAtLeast(120f)
                val stepY = (paint.textSize * 3.8f).coerceAtLeast(90f)
                var y = -out.height.toFloat()
                while (y < out.height * 2f) {
                    var x = -out.width.toFloat()
                    while (x < out.width * 2f) {
                        canvas.drawText(text, x, y, paint)
                        x += stepX
                    }
                    y += stepY
                }
                canvas.restore()
            }
        }
        out
    }
}
