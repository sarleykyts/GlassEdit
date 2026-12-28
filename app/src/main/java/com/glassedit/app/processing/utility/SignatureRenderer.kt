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
 * Renders smooth Bezier finger/stylus strokes directly onto a 100% transparent ARGB_8888 PNG bitmap.
 */
object SignatureRenderer {

    suspend fun renderTransparent(
        strokes: List<SignatureStroke>,
        width: Int = 1200,
        height: Int = 520,
        opacity: Float = 1f,
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        out.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            isDither = true
        }
        val op = opacity.coerceIn(0.15f, 1f)
        for (s in strokes) {
            if (s.points.isEmpty()) continue
            val a = (Color.alpha(s.colorArgb) * op).toInt().coerceIn(20, 255)
            paint.color = Color.argb(a, Color.red(s.colorArgb), Color.green(s.colorArgb), Color.blue(s.colorArgb))
            paint.strokeWidth = s.widthPx * (width / 360f)
            if (s.points.size == 1) {
                val (nx, ny) = s.points.first()
                paint.style = Paint.Style.FILL
                canvas.drawCircle(nx * width, ny * height, paint.strokeWidth * 0.5f, paint)
                paint.style = Paint.Style.STROKE
            } else {
                val path = Path()
                var prevX = s.points[0].first * width
                var prevY = s.points[0].second * height
                path.moveTo(prevX, prevY)
                for (i in 1 until s.points.size) {
                    val cx = s.points[i].first * width
                    val cy = s.points[i].second * height
                    val midX = (prevX + cx) * 0.5f
                    val midY = (prevY + cy) * 0.5f
                    path.quadTo(prevX, prevY, midX, midY)
                    prevX = cx
                    prevY = cy
                }
                path.lineTo(prevX, prevY)
                canvas.drawPath(path, paint)
            }
        }
        out
    }
}
