package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Normalized placement of an ID card on the ISO A4 page (210 x 297 mm).
 * [xNorm], [yNorm] are the center coordinates in 0..1 page space.
 * [widthNorm] is the card width as a fraction of the page width.
 */
data class IdCardPlacement(
    val xNorm: Float,
    val yNorm: Float,
    val widthNorm: Float = 0.408f, // ~85.6 mm standard ID-1 width on 210 mm A4
    val rotationDegrees: Float = 0f,
) {
    companion object {
        // Side-by-side at the top of the A4 page (default cyber cafe layout)
        val DEFAULT_FRONT = IdCardPlacement(xNorm = 0.275f, yNorm = 0.145f, widthNorm = 0.408f, rotationDegrees = 0f)
        val DEFAULT_BACK = IdCardPlacement(xNorm = 0.725f, yNorm = 0.145f, widthNorm = 0.408f, rotationDegrees = 0f)

        // Stacked vertically at the top of the A4 page (great for enlarged 1.25x / 1.5x prints)
        val STACKED_FRONT = IdCardPlacement(xNorm = 0.500f, yNorm = 0.160f, widthNorm = 0.510f, rotationDegrees = 0f)
        val STACKED_BACK = IdCardPlacement(xNorm = 0.500f, yNorm = 0.405f, widthNorm = 0.510f, rotationDegrees = 0f)
    }
}

/**
 * Renders Front and Back ID card images onto a crisp blank white ISO A4 page.
 * Output dimensions at 300 DPI: 2480 x 3508 px (210 x 297 mm).
 */
object A4IdPrintRenderer {
    const val A4_WIDTH_300DPI = 2480
    const val A4_HEIGHT_300DPI = 3508
    const val A4_ASPECT_RATIO = 210f / 297f
    const val A4_WIDTH_MM = 210f
    const val A4_HEIGHT_MM = 297f

    /** Vertical offset step (in normalized page height) for printing 2 or 3 duplicate pairs. */
    fun pairStepNorm(frontPlacement: IdCardPlacement, backPlacement: IdCardPlacement): Float {
        val baseY = maxOf(frontPlacement.yNorm, backPlacement.yNorm)
        val minY = minOf(frontPlacement.yNorm, backPlacement.yNorm)
        val span = (baseY - minY).coerceAtLeast(0f)
        // Leave comfortable scissor-cut margin below each pair
        return (span + 0.26f).coerceIn(0.24f, 0.34f)
    }

    suspend fun render(
        frontBitmap: Bitmap?,
        frontPlacement: IdCardPlacement,
        backBitmap: Bitmap?,
        backPlacement: IdCardPlacement,
        pairs: Int = 1,
        drawCutBorder: Boolean = false,
        pageWidth: Int = A4_WIDTH_300DPI,
        pageHeight: Int = A4_HEIGHT_300DPI,
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = Bitmap.createBitmap(
            pageWidth.coerceAtLeast(100),
            pageHeight.coerceAtLeast(100),
            Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)

        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.rgb(160, 170, 184)
            strokeWidth = (out.width / 2480f * 2.2f).coerceAtLeast(1f)
        }

        fun drawCard(bmp: Bitmap, p: IdCardPlacement, yShiftNorm: Float) {
            if (bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) return
            val targetY = p.yNorm + yShiftNorm
            if (targetY > 0.96f) return
            val safeBmp = if (bmp.config == Bitmap.Config.HARDWARE) {
                bmp.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                bmp
            }
            try {
                val drawW = (p.widthNorm.coerceIn(0.10f, 0.96f) * out.width)
                val aspect = safeBmp.height.toFloat() / safeBmp.width.toFloat().coerceAtLeast(1f)
                val drawH = drawW * aspect
                val cx = p.xNorm.coerceIn(0.02f, 0.98f) * out.width
                val cy = targetY.coerceIn(0.02f, 0.98f) * out.height
                val dst = RectF(cx - drawW * 0.5f, cy - drawH * 0.5f, cx + drawW * 0.5f, cy + drawH * 0.5f)
                canvas.save()
                canvas.rotate(p.rotationDegrees, cx, cy)
                canvas.drawBitmap(safeBmp, null, dst, imgPaint)
                if (drawCutBorder) {
                    canvas.drawRect(dst, borderPaint)
                }
                canvas.restore()
            } finally {
                if (safeBmp !== bmp && !safeBmp.isRecycled) safeBmp.recycle()
            }
        }

        val count = pairs.coerceIn(1, 3)
        val step = pairStepNorm(frontPlacement, backPlacement)
        for (i in 0 until count) {
            val dy = i * step
            if (frontBitmap != null) drawCard(frontBitmap, frontPlacement, dy)
            if (backBitmap != null) drawCard(backBitmap, backPlacement, dy)
        }
        out
    }
}
