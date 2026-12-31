package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import android.graphics.Canvas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Offline Book Mode page-flattening processor.
 * Corrects curved/arched book pages using a smooth sinusoidal vertical dewarp,
 * brightens center spine shadows, and optionally boosts page readability.
 */
object BookModeProcessor {

    suspend fun flatten(
        source: Bitmap,
        curveStrength: Float = 0.55f,   // 0..1.5 vertical arch flattening
        spineBrighten: Float = 0.45f,   // 0..1.2 brighten gutter/spine shadow
        pageEnhance: Float = 0.25f,     // 0..1.0 subtle crisp paper whitening
        horizontalKeystone: Float = 0f, // -0.5..0.5 tilt correction
    ): Bitmap = withContext(Dispatchers.Default) {
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return@withContext source
        val safe = ensureArgb(source)
        val w = safe.width
        val h = safe.height
        val srcPix = IntArray(w * h)
        safe.getPixels(srcPix, 0, w, 0, 0, w, h)
        val dstPix = IntArray(w * h)

        val archPx = curveStrength.coerceIn(0f, 1.5f) * h * 0.14f
        val spineK = spineBrighten.coerceIn(0f, 1.2f)
        val enhanceK = pageEnhance.coerceIn(0f, 1f)
        val keystone = horizontalKeystone.coerceIn(-0.5f, 0.5f)

        // Estimate soft white point for page enhance
        var whiteLum = 235f
        if (enhanceK > 0.01f) {
            var sampleMax = 0
            val stepY = (h / 32).coerceAtLeast(1)
            val stepX = (w / 32).coerceAtLeast(1)
            var y = stepY
            while (y < h - stepY) {
                var x = stepX
                while (x < w - stepX) {
                    val p = srcPix[y * w + x]
                    val l = (((p shr 16) and 0xFF) * 30 + ((p shr 8) and 0xFF) * 59 + (p and 0xFF) * 11) / 100
                    if (l > sampleMax) sampleMax = l
                    x += stepX
                }
                y += stepY
            }
            whiteLum = sampleMax.toFloat().coerceIn(170f, 252f)
        }

        val invWm1 = 1f / (w - 1).coerceAtLeast(1)
        val invHm1 = 1f / (h - 1).coerceAtLeast(1)

        for (y in 0 until h) {
            val yn = y * invHm1 // 0..1
            val rowOff = y * w
            // Slight horizontal taper for keystone
            val xScale = 1f + keystone * (yn - 0.5f) * 0.5f
            for (x in 0 until w) {
                val xn = x * invWm1 // 0..1
                // Book arch curve peaks at center (xn=0.5) or double-arch if curved page bends downward at edges
                val archWave = sin(xn * PI).toFloat()
                // Push upper half slightly inward and lower half slightly outward to straighten lines
                val verticalEnvelope = 1f - (yn - 0.5f) * 2f * 0.15f
                val srcY = (y + archPx * archWave * (1f - 2f * yn) * 0.65f * verticalEnvelope)
                    .coerceIn(0f, (h - 1).toFloat())
                val srcX = ((xn - 0.5f) * xScale + 0.5f) * (w - 1)
                val sx = srcX.coerceIn(0f, (w - 1).toFloat())

                // Bilinear sample for crisp text edges
                val x0 = sx.toInt()
                val y0 = srcY.toInt()
                val x1 = (x0 + 1).coerceAtMost(w - 1)
                val y1 = (y0 + 1).coerceAtMost(h - 1)
                val fx = sx - x0
                val fy = srcY - y0

                val p00 = srcPix[y0 * w + x0]
                val p10 = srcPix[y0 * w + x1]
                val p01 = srcPix[y1 * w + x0]
                val p11 = srcPix[y1 * w + x1]

                val w00 = (1f - fx) * (1f - fy)
                val w10 = fx * (1f - fy)
                val w01 = (1f - fx) * fy
                val w11 = fx * fy

                var r = ((p00 shr 16) and 0xFF) * w00 + ((p10 shr 16) and 0xFF) * w10 + ((p01 shr 16) and 0xFF) * w01 + ((p11 shr 16) and 0xFF) * w11
                var g = ((p00 shr 8) and 0xFF) * w00 + ((p10 shr 8) and 0xFF) * w10 + ((p01 shr 8) and 0xFF) * w01 + ((p11 shr 8) and 0xFF) * w11
                var b = (p00 and 0xFF) * w00 + (p10 and 0xFF) * w10 + (p01 and 0xFF) * w01 + (p11 and 0xFF) * w11

                // Center spine/gutter shadow brightening (Gaussian-like around xn = 0.5 and edges)
                if (spineK > 0.01f) {
                    val distCenter = (xn - 0.5f) * 2f
                    val spineMask = (1f - (distCenter * distCenter * 3.5f)).coerceIn(0f, 1f)
                    val lift = 1f + spineK * 0.42f * spineMask * (0.65f + 0.35f * (1f - cos(yn * PI).toFloat()) * 0.5f)
                    r *= lift
                    g *= lift
                    b *= lift
                }

                // Crisp paper whitening & text readability boost
                if (enhanceK > 0.01f) {
                    val scale = 255f / whiteLum
                    val nr = (r * scale).coerceIn(0f, 255f)
                    val ng = (g * scale).coerceIn(0f, 255f)
                    val nb = (b * scale).coerceIn(0f, 255f)
                    r = r * (1f - enhanceK) + nr * enhanceK
                    g = g * (1f - enhanceK) + ng * enhanceK
                    b = b * (1f - enhanceK) + nb * enhanceK
                    // Gentle S-curve contrast around mid-dark text
                    val c = 1f + enhanceK * 0.28f
                    r = (r - 128f) * c + 128f
                    g = (g - 128f) * c + 128f
                    b = (b - 128f) * c + 128f
                }

                val ri = r.roundToInt().coerceIn(0, 255)
                val gi = g.roundToInt().coerceIn(0, 255)
                val bi = b.roundToInt().coerceIn(0, 255)
                dstPix[rowOff + x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
            }
        }

        if (safe !== source && !safe.isRecycled) safe.recycle()
        Bitmap.createBitmap(dstPix, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun ensureArgb(source: Bitmap): Bitmap {
        return if (source.config == Bitmap.Config.ARGB_8888) {
            source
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
    }
}
