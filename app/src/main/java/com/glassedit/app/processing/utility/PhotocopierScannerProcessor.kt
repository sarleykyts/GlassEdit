package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.PointF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot

enum class PhotocopyMode(val label: String) {
    MAGIC_COLOR("Magic Color"),
    BW_PHOTOCOPY("B&W Photocopy"),
    CRISP_GRAY("Crisp Grayscale"),
    ORIGINAL("Original Enhanced"),
}

/**
 * 100% offline perspective quad scanner & photocopier filter processor.
 * Uses Android's Matrix.setPolyToPoly for crisp homography correction from 4 corners.
 */
object PhotocopierScannerProcessor {

    suspend fun scanAndEnhance(
        source: Bitmap,
        cornersNorm: List<PointF>, // TL, TR, BR, BL in 0..1
        mode: PhotocopyMode = PhotocopyMode.MAGIC_COLOR,
        thresholdBias: Float = 0f, // -0.35..0.35
    ): Bitmap = withContext(Dispatchers.Default) {
        if (source.isRecycled || source.width <= 4 || source.height <= 4) return@withContext source
        val safe = if (source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else source

        val pts = if (cornersNorm.size == 4) cornersNorm else listOf(
            PointF(0f, 0f), PointF(1f, 0f), PointF(1f, 1f), PointF(0f, 1f)
        )
        val w = safe.width.toFloat()
        val h = safe.height.toFloat()
        val src = floatArrayOf(
            pts[0].x * w, pts[0].y * h,
            pts[1].x * w, pts[1].y * h,
            pts[2].x * w, pts[2].y * h,
            pts[3].x * w, pts[3].y * h,
        )
        val topW = hypot(src[2] - src[0], src[3] - src[1])
        val botW = hypot(src[4] - src[6], src[5] - src[7])
        val leftH = hypot(src[6] - src[0], src[7] - src[1])
        val rightH = hypot(src[4] - src[2], src[5] - src[3])
        val outW = maxOf(topW, botW).toInt().coerceIn(64, 2400)
        val outH = maxOf(leftH, rightH).toInt().coerceIn(64, 3200)

        val dst = floatArrayOf(
            0f, 0f,
            outW.toFloat(), 0f,
            outW.toFloat(), outH.toFloat(),
            0f, outH.toFloat(),
        )

        val warped = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(warped)
        canvas.drawColor(Color.WHITE)
        val mat = Matrix()
        val mapped = mat.setPolyToPoly(src, 0, dst, 0, 4)
        try {
            if (mapped) {
                canvas.drawBitmap(safe, mat, null)
            } else {
                canvas.drawBitmap(safe, null, android.graphics.Rect(0, 0, outW, outH), null)
            }
        } finally {
            if (safe !== source && !safe.isRecycled) safe.recycle()
        }

        val pixels = try {
            IntArray(outW * outH)
        } catch (t: Throwable) {
            if (!warped.isRecycled) warped.recycle()
            throw t
        }
        warped.getPixels(pixels, 0, outW, 0, 0, outW, outH)

        // Compute rough global mean luminance for adaptive contrast
        var lumSum = 0L
        val sampleStep = maxOf(1, pixels.size / 20000)
        var sampleCount = 0
        var idx = 0
        while (idx < pixels.size) {
            val c = pixels[idx]
            lumSum += (Color.red(c) * 30 + Color.green(c) * 59 + Color.blue(c) * 11) / 100
            sampleCount++
            idx += sampleStep
        }
        val meanLum = (lumSum / sampleCount.coerceAtLeast(1)).toFloat()
        val bias = (thresholdBias.coerceIn(-0.35f, 0.35f) * 120f)
        val bwThr = (meanLum - 14f + bias).coerceIn(45f, 225f)

        for (i in pixels.indices) {
            val p = pixels[i]
            val r = Color.red(p)
            val g = Color.green(p)
            val b = Color.blue(p)
            val lum = (r * 30 + g * 59 + b * 11) / 100f
            pixels[i] = when (mode) {
                PhotocopyMode.BW_PHOTOCOPY -> {
                    val v = if (lum < bwThr) 18 else 255
                    Color.rgb(v, v, v)
                }
                PhotocopyMode.CRISP_GRAY -> {
                    val stretched = ((lum - 35f - bias * 0.5f) / 175f * 255f).coerceIn(0f, 255f).toInt()
                    Color.rgb(stretched, stretched, stretched)
                }
                PhotocopyMode.MAGIC_COLOR -> {
                    val gain = (242f / meanLum.coerceAtLeast(95f)).coerceIn(1.0f, 1.55f)
                    val nr = (((r - 12f) * gain) + bias * 0.25f).coerceIn(0f, 255f).toInt()
                    val ng = (((g - 12f) * gain) + bias * 0.25f).coerceIn(0f, 255f).toInt()
                    val nb = (((b - 12f) * gain) + bias * 0.25f).coerceIn(0f, 255f).toInt()
                    Color.rgb(nr, ng, nb)
                }
                PhotocopyMode.ORIGINAL -> {
                    val c = 1.16f
                    val nr = ((r - 128f) * c + 132f + bias * 0.2f).coerceIn(0f, 255f).toInt()
                    val ng = ((g - 128f) * c + 132f + bias * 0.2f).coerceIn(0f, 255f).toInt()
                    val nb = ((b - 128f) * c + 132f + bias * 0.2f).coerceIn(0f, 255f).toInt()
                    Color.rgb(nr, ng, nb)
                }
            }
        }
        warped.setPixels(pixels, 0, outW, 0, 0, outW, outH)
        warped
    }
}
