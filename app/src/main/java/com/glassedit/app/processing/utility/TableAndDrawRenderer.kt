package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class FreehandDrawStroke(
    val points: List<Pair<Float, Float>>, // normalized 0..1
    val colorArgb: Int,
    val widthNorm: Float,
    val alpha: Float = 1f,
)

data class TableSpec(
    val rows: Int = 3,
    val cols: Int = 3,
    val cellData: List<String> = emptyList(), // row-major flattened cells
    val posXNorm: Float = 0.5f,
    val posYNorm: Float = 0.5f,
    val widthNorm: Float = 0.80f,
    val headerBgArgb: Int = Color.rgb(19, 41, 75),
    val headerTextArgb: Int = Color.WHITE,
    val bodyBgArgb: Int = Color.argb(235, 255, 255, 255),
    val bodyTextArgb: Int = Color.BLACK,
    val borderArgb: Int = Color.rgb(110, 128, 150),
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
        }
        for (s in strokes) {
            if (s.points.isEmpty()) continue
            val a = (s.alpha * 255f).toInt().coerceIn(10, 255)
            paint.color = Color.argb(a, Color.red(s.colorArgb), Color.green(s.colorArgb), Color.blue(s.colorArgb))
            val wPx = (s.widthNorm * minDim).coerceAtLeast(3f)
            paint.strokeWidth = wPx
            if (s.points.size == 1) {
                val (nx, ny) = s.points.first()
                paint.style = Paint.Style.FILL
                canvas.drawCircle(nx * out.width, ny * out.height, wPx * 0.5f, paint)
                paint.style = Paint.Style.STROKE
            } else {
                val path = Path()
                s.points.forEachIndexed { idx, (nx, ny) ->
                    val x = nx * out.width
                    val y = ny * out.height
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                canvas.drawPath(path, paint)
            }
        }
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

        val tableW = out.width * spec.widthNorm.coerceIn(0.3f, 0.96f)
        val rowH = (minOf(out.width, out.height) * 0.085f).coerceIn(32f, 110f)
        val tableH = rowH * rCount
        val left = (out.width * spec.posXNorm - tableW * 0.5f).coerceIn(4f, (out.width - tableW - 4f).coerceAtLeast(4f))
        val top = (out.height * spec.posYNorm - tableH * 0.5f).coerceIn(4f, (out.height - tableH - 4f).coerceAtLeast(4f))
        val cellW = tableW / cCount

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = spec.borderArgb
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = (rowH * 0.38f).coerceIn(14f, 40f)
        }

        for (r in 0 until rCount) {
            val isHeader = r == 0
            for (c in 0 until cCount) {
                val cl = left + c * cellW
                val ct = top + r * rowH
                val rect = RectF(cl, ct, cl + cellW, ct + rowH)
                bgPaint.color = when {
                    isHeader -> spec.headerBgArgb
                    r % 2 == 0 -> Color.argb(242, 241, 245, 249)
                    else -> spec.bodyBgArgb
                }
                canvas.drawRect(rect, bgPaint)
                canvas.drawRect(rect, borderPaint)

                val idx = r * cCount + c
                val raw = spec.cellData.getOrNull(idx)?.trim().orEmpty()
                var label = if (raw.isNotEmpty()) raw else if (isHeader) "Col ${c + 1}" else "R${r}C${c + 1}"
                textPaint.color = if (isHeader) spec.headerTextArgb else spec.bodyTextArgb
                textPaint.isFakeBoldText = isHeader
                val maxTextW = (cellW - 12f).coerceAtLeast(16f)
                val baseSize = (rowH * 0.38f).coerceIn(14f, 40f)
                textPaint.textSize = baseSize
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
            Canvas(tmp).drawBitmap(safe, 0f, 0f, null)
            tmp
        }
    }
}
