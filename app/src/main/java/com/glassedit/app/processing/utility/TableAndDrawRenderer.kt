package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class FreehandDrawStroke(
    val points: List<Pair<Float, Float>>, // normalized 0..1
    val colorArgb: Int,
    val widthNorm: Float,
    val alpha: Float = 1f,
    val isEraser: Boolean = false,
)

data class TextStickerSpec(
    val text: String,
    val colorArgb: Int = Color.WHITE,
    val sizeNorm: Float = 0.08f,
    val posXNorm: Float = 0.5f,
    val posYNorm: Float = 0.5f,
    val rotationDegrees: Float = 0f,
    val scale: Float = 1f,
)

data class TableSpec(
    val rows: Int = 3,
    val cols: Int = 3,
    val cellData: List<String> = emptyList(), // row-major flattened cells
    val posXNorm: Float = 0.5f,
    val posYNorm: Float = 0.5f,
    val widthNorm: Float = 0.80f,
    val rowHeightNorm: Float = 0.085f,
    val transparentBg: Boolean = true,
    val headerBgArgb: Int = Color.argb(90, 19, 41, 75),
    val headerTextArgb: Int = Color.BLACK,
    val bodyBgArgb: Int = Color.argb(235, 255, 255, 255),
    val bodyTextArgb: Int = Color.BLACK,
    val borderArgb: Int = Color.argb(220, 30, 41, 59),
    val colDividers: List<Float> = emptyList(), // normalized 0..1 interior divider positions
    val borderWidthPx: Float = 2.5f,
    val fontFamily: String = "Sans",          // "Sans", "Serif", "Mono"
    val fontBold: Boolean = false,
    val fontItalic: Boolean = false,
    val fontScale: Float = 1.0f,
)

object TableAndDrawRenderer {

    suspend fun renderStrokes(
        source: Bitmap,
        strokes: List<FreehandDrawStroke>,
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = ensureMutableArgb(source)
        if (strokes.isEmpty()) return@withContext out
        val canvas = Canvas(out)
        val minDim = minOf(out.width, out.height).toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            isDither = true
        }
        val eraserXfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        for (s in strokes) {
            if (s.points.isEmpty()) continue
            if (s.isEraser) {
                paint.xfermode = eraserXfermode
                paint.color = Color.TRANSPARENT
            } else {
                paint.xfermode = null
                val a = (s.alpha * 255f).toInt().coerceIn(10, 255)
                paint.color = Color.argb(a, Color.red(s.colorArgb), Color.green(s.colorArgb), Color.blue(s.colorArgb))
            }
            val wPx = (s.widthNorm * minDim).coerceAtLeast(3f)
            paint.strokeWidth = wPx
            if (s.points.isEmpty()) continue
            if (s.points.size == 1) {
                val (nx, ny) = s.points.first()
                paint.style = Paint.Style.FILL
                canvas.drawCircle(nx * out.width, ny * out.height, wPx * 0.5f, paint)
                paint.style = Paint.Style.STROKE
            } else {
                val path = Path()
                var prevX = s.points[0].first * out.width
                var prevY = s.points[0].second * out.height
                path.moveTo(prevX, prevY)
                for (i in 1 until s.points.size) {
                    val cx = s.points[i].first * out.width
                    val cy = s.points[i].second * out.height
                    path.quadTo(prevX, prevY, (prevX + cx) * 0.5f, (prevY + cy) * 0.5f)
                    prevX = cx
                    prevY = cy
                }
                path.lineTo(prevX, prevY)
                canvas.drawPath(path, paint)
            }
        }
        out
    }

    suspend fun renderTextSticker(
        source: Bitmap,
        sticker: TextStickerSpec,
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = ensureMutableArgb(source)
        if (sticker.text.isBlank()) return@withContext out
        val canvas = Canvas(out)
        val cx = out.width * sticker.posXNorm.coerceIn(0.02f, 0.98f)
        val cy = out.height * sticker.posYNorm.coerceIn(0.02f, 0.98f)
        val textSize = (minOf(out.width, out.height) * sticker.sizeNorm * sticker.scale).coerceIn(18f, 260f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = sticker.colorArgb
            this.textSize = textSize
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
            val isDark = (Color.red(sticker.colorArgb) * 30 + Color.green(sticker.colorArgb) * 59 + Color.blue(sticker.colorArgb) * 11) / 100 < 128
            setShadowLayer(6f, 2f, 2f, if (isDark) Color.argb(180, 255, 255, 255) else Color.argb(190, 0, 0, 0))
        }
        canvas.save()
        canvas.rotate(sticker.rotationDegrees, cx, cy)
        val ty = cy - (paint.descent() + paint.ascent()) * 0.5f
        canvas.drawText(sticker.text, cx, ty, paint)
        canvas.restore()
        out
    }

    suspend fun renderTable(
        source: Bitmap,
        spec: TableSpec,
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = ensureMutableArgb(source)
        val rCount = spec.rows.coerceIn(1, 8)
        val cCount = spec.cols.coerceIn(1, 6)
        val canvas = Canvas(out)

        val tableW = out.width * spec.widthNorm.coerceIn(0.20f, 0.98f)
        val rowH = (minOf(out.width, out.height) * spec.rowHeightNorm.coerceIn(0.04f, 0.18f)).coerceIn(24f, 160f)
        val tableH = rowH * rCount
        val left = (out.width * spec.posXNorm - tableW * 0.5f).coerceIn(4f, (out.width - tableW - 4f).coerceAtLeast(4f))
        val top = (out.height * spec.posYNorm - tableH * 0.5f).coerceIn(4f, (out.height - tableH - 4f).coerceAtLeast(4f))
        // Compute column X boundaries from custom divider sliders (or even spacing if empty)
        val colBounds = FloatArray(cCount + 1)
        colBounds[0] = 0f
        colBounds[cCount] = 1f
        for (c in 1 until cCount) {
            val defaultDiv = c.toFloat() / cCount
            val rawDiv = spec.colDividers.getOrNull(c - 1) ?: defaultDiv
            val minDiv = colBounds[c - 1] + 0.05f
            val maxDiv = 1f - 0.05f * (cCount - c)
            colBounds[c] = rawDiv.coerceIn(minDiv, maxDiv.coerceAtLeast(minDiv))
        }

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = spec.borderWidthPx.coerceIn(0.8f, 18f)
            color = spec.borderArgb
        }
        val baseTypeface = when (spec.fontFamily) {
            "Serif" -> android.graphics.Typeface.SERIF
            "Mono" -> android.graphics.Typeface.MONOSPACE
            else -> android.graphics.Typeface.SANS_SERIF
        }
        val tfStyle = when {
            spec.fontBold && spec.fontItalic -> android.graphics.Typeface.BOLD_ITALIC
            spec.fontBold -> android.graphics.Typeface.BOLD
            spec.fontItalic -> android.graphics.Typeface.ITALIC
            else -> android.graphics.Typeface.NORMAL
        }
        val bodyTypeface = android.graphics.Typeface.create(baseTypeface, tfStyle)
        val headerTypeface = android.graphics.Typeface.create(baseTypeface, if (spec.fontItalic) android.graphics.Typeface.BOLD_ITALIC else android.graphics.Typeface.BOLD)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = bodyTypeface
        }

        for (r in 0 until rCount) {
            val isHeader = r == 0
            for (c in 0 until cCount) {
                val cl = left + colBounds[c] * tableW
                val cr = left + colBounds[c + 1] * tableW
                val cellW = (cr - cl).coerceAtLeast(8f)
                val ct = top + r * rowH
                val rect = RectF(cl, ct, cr, ct + rowH)
                if (!spec.transparentBg) {
                    bgPaint.color = when {
                        isHeader -> Color.rgb(19, 41, 75)
                        r % 2 == 0 -> Color.argb(242, 241, 245, 249)
                        else -> spec.bodyBgArgb
                    }
                    canvas.drawRect(rect, bgPaint)
                }
                // First row stays 100% transparent when transparentBg == true
                canvas.drawRect(rect, borderPaint)

                val idx = r * cCount + c
                val raw = spec.cellData.getOrNull(idx)?.trim().orEmpty()
                var label = if (raw.isNotEmpty()) raw else if (isHeader) "Col ${c + 1}" else "R${r}C${c + 1}"
                textPaint.color = if (!spec.transparentBg && isHeader) Color.WHITE else spec.bodyTextArgb
                textPaint.typeface = if (isHeader) headerTypeface else bodyTypeface
                val maxTextW = (cellW - 12f).coerceAtLeast(16f)
                textPaint.textSize = (rowH * 0.38f * spec.fontScale.coerceIn(0.45f, 3.0f)).coerceIn(10f, 110f)
                while (textPaint.measureText(label) > maxTextW && textPaint.textSize > 10f) {
                    textPaint.textSize -= 1.5f
                }
                while (textPaint.measureText(label) > maxTextW && label.length > 2) {
                    label = label.dropLast(2) + "…"
                }
                val ty = ct + rowH * 0.5f - (textPaint.descent() + textPaint.ascent()) * 0.5f
                canvas.drawText(label, cl + cellW * 0.5f, ty, textPaint)
            }
        }
        out
    }

    private fun ensureMutableArgb(source: Bitmap): Bitmap {
        return if (source.config == Bitmap.Config.ARGB_8888 && source.isMutable) {
            source.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            val tmp = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val safe = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
            try {
                Canvas(tmp).drawBitmap(safe, 0f, 0f, null)
            } finally {
                if (safe !== source && !safe.isRecycled) safe.recycle()
            }
            tmp
        }
    }
}
