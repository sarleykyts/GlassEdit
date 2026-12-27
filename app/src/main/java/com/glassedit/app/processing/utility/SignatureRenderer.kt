package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SignatureStroke(
    val points: List<Pair<Float, Float>>, // normalized 0..1
    val colorArgb: Int,
    val widthPx: Float,
)

/**
 * Renders finger/stylus strokes directly onto a 100% transparent ARGB_8888 PNG bitmap.
 */
object SignatureRenderer {

    suspend fun renderTransparent(
        strokes: List<SignatureStroke>,
        width: Int = 1200,
        height: Int = 520,
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        out.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        for (s in strokes) {
            if (s.points.isEmpty()) continue
            paint.color = s.colorArgb
            paint.strokeWidth = s.widthPx * (width / 360f)
            if (s.points.size == 1) {
                val (nx, ny) = s.points.first()
                paint.style = Paint.Style.FILL
                canvas.drawCircle(nx * width, ny * height, paint.strokeWidth * 0.5f, paint)
                paint.style = Paint.Style.STROKE
            } else {
                val path = Path()
                s.points.forEachIndexed { idx, (nx, ny) ->
                    val x = nx * width
                    val y = ny * height
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                canvas.drawPath(path, paint)
            }
        }
        out
    }
}
