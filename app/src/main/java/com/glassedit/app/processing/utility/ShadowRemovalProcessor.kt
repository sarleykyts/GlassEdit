package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Offline document Shadow Removal engine using flat-field illumination normalization.
 * Estimates the local background lighting via a downsampled box blur and divides it out
 * so shadows lift cleanly to crisp paper white while keeping ink sharp and dark.
 */
object ShadowRemovalProcessor {

    suspend fun removeShadows(
        source: Bitmap,
        strength: Float = 0.78f,
        contrastBoost: Float = 1.15f,
    ): Bitmap = withContext(Dispatchers.Default) {
        val safeSrc = if (source.config == Bitmap.Config.ARGB_8888) {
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
        val w = safeSrc.width
        val h = safeSrc.height
        val s = strength.coerceIn(0f, 1f)
        if (s <= 0.01f) {
            val copy = safeSrc.copy(Bitmap.Config.ARGB_8888, true)
            if (safeSrc !== source && !safeSrc.isRecycled) safeSrc.recycle()
            return@withContext copy
        }

        // Downsample strongly to estimate the smooth illumination field (shadows), ignoring thin text
        val smallW = (w / 16).coerceIn(16, 96)
        val smallH = (h / 16).coerceIn(16, 96)
        val down = Bitmap.createScaledBitmap(safeSrc, smallW, smallH, true)
        val smallPix = IntArray(smallW * smallH)
        down.getPixels(smallPix, 0, smallW, 0, 0, smallW, smallH)
        down.recycle()

        // Use a local dilation-like luminance max pass so dark ink strokes don't dim the lighting map
        val lum = IntArray(smallW * smallH) { i ->
            val p = smallPix[i]
            ((Color.red(p) * 30 + Color.green(p) * 59 + Color.blue(p) * 11) / 100)
        }
        val dilated = IntArray(smallW * smallH)
        val r = 2
        for (y in 0 until smallH) {
            for (x in 0 until smallW) {
                var maxL = 60
                for (dy in -r..r) {
                    val sy = (y + dy).coerceIn(0, smallH - 1)
                    val row = sy * smallW
                    for (dx in -r..r) {
                        val sx = (x + dx).coerceIn(0, smallW - 1)
                        val v = lum[row + sx]
                        if (v > maxL) maxL = v
                    }
                }
                dilated[y * smallW + x] = maxL
            }
        }
        val bgArgb = IntArray(smallW * smallH) { i ->
            val v = dilated[i].coerceIn(60, 255)
            Color.argb(255, v, v, v)
        }
        val bgSmall = Bitmap.createBitmap(bgArgb, smallW, smallH, Bitmap.Config.ARGB_8888)
        val bgFull = Bitmap.createScaledBitmap(bgSmall, w, h, true)
        bgSmall.recycle()

        val srcPix = IntArray(w * h)
        val bgPix = IntArray(w * h)
        val outPix = IntArray(w * h)
        safeSrc.getPixels(srcPix, 0, w, 0, 0, w, h)
        bgFull.getPixels(bgPix, 0, w, 0, 0, w, h)
        bgFull.recycle()

        val boost = contrastBoost.coerceIn(1.0f, 1.5f)
        for (i in srcPix.indices) {
            val p = srcPix[i]
            val bgL = (bgPix[i] and 0xFF).coerceAtLeast(60).toFloat()
            val targetGain = (248f / bgL).coerceIn(0.85f, 3.2f)
            val gain = 1f + (targetGain - 1f) * s

            var rr = ((p shr 16) and 0xFF) * gain
            var gg = ((p shr 8) and 0xFF) * gain
            var bb = (p and 0xFF) * gain

            // Gentle S-contrast around mid-high gray to keep printed text dark & legible
            rr = (rr - 128f) * (1f + (boost - 1f) * s) + 128f
            gg = (gg - 128f) * (1f + (boost - 1f) * s) + 128f
            bb = (bb - 128f) * (1f + (boost - 1f) * s) + 128f

            outPix[i] = (0xFF shl 24) or
                (rr.roundToInt().coerceIn(0, 255) shl 16) or
                (gg.roundToInt().coerceIn(0, 255) shl 8) or
                bb.roundToInt().coerceIn(0, 255)
        }
        if (safeSrc !== source && !safeSrc.isRecycled) safeSrc.recycle()
        Bitmap.createBitmap(outPix, w, h, Bitmap.Config.ARGB_8888)
    }
}
