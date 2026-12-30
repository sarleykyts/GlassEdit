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
        // Placed neatly side-by-side at the top of the A4 page for cyber cafe printing
        val DEFAULT_FRONT = IdCardPlacement(xNorm = 0.275f, yNorm = 0.145f, widthNorm = 0.408f, rotationDegrees = 0f)
        val DEFAULT_BACK = IdCardPlacement(xNorm = 0.725f, yNorm = 0.145f, widthNorm = 0.408f, rotationDegrees = 0f)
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

    suspend fun render(
        frontBitmap: Bitmap?,
        frontPlacement: IdCardPlacement,
        backBitmap: Bitmap?,
        backPlacement: IdCardPlacement,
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

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        fun drawCard(bmp: Bitmap, p: IdCardPlacement) {
            if (bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) return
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
                val cy = p.yNorm.coerceIn(0.02f, 0.98f) * out.height
                val dst = RectF(cx - drawW * 0.5f, cy - drawH * 0.5f, cx + drawW * 0.5f, cy + drawH * 0.5f)
                canvas.save()
                canvas.rotate(p.rotationDegrees, cx, cy)
                canvas.drawBitmap(safeBmp, null, dst, paint)
                canvas.restore()
            } finally {
                if (safeBmp !== bmp && !safeBmp.isRecycled) safeBmp.recycle()
            }
        }

        if (frontBitmap != null) drawCard(frontBitmap, frontPlacement)
        if (backBitmap != null) drawCard(backBitmap, backPlacement)
        out
    }
}
