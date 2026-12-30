package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.glassedit.app.processing.cpp.CroplyNativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Offline Photo Retouching processor:
 * - Skin smoothing (edge-preserving luma smoothing restricted to skin-tone pixels)
 * - Teeth whitening (selective desaturation & lift on bright warm tooth tones)
 * - Red-eye reduction (detects & neutralizes dominant red glare pixels)
 * - Portrait appearance boost (gentle warmth + clarity contrast)
 */
object RetouchProcessor {

    suspend fun apply(
        source: Bitmap,
        smoothSkin: Float = 0f,
        whitenTeeth: Float = 0f,
        reduceRedEye: Boolean = false,
        portraitBoost: Float = 0f,
        removeBlemishes: Float = 0f,
    ): Bitmap = withContext(Dispatchers.Default) {
        val safe = ensureArgb(source)
        if (CroplyNativeBridge.isAvailable) {
            val outBmp = safe.copy(Bitmap.Config.ARGB_8888, true)
            val ok = CroplyNativeBridge.nativeRetouchInPlace(
                outBmp,
                smoothSkin,
                whitenTeeth,
                reduceRedEye,
                portraitBoost,
                removeBlemishes,
            )
            if (safe !== source && !safe.isRecycled) safe.recycle()
            if (ok) return@withContext outBmp
            if (!outBmp.isRecycled) outBmp.recycle()
        }
        val w = safe.width
        val h = safe.height
        val pix = IntArray(w * h)
        safe.getPixels(pix, 0, w, 0, 0, w, h)
        val out = pix.copyOf()

        val smooth = smoothSkin.coerceIn(0f, 1f)
        val whiten = whitenTeeth.coerceIn(0f, 1f)
        val boost = portraitBoost.coerceIn(0f, 1f)
        val blemish = removeBlemishes.coerceIn(0f, 1f)

        // Isolated blemish healer: replaces small dark/reddish skin spots with local clean skin tone
        if (blemish > 0.02f) {
            val br = if (w * h > 2_000_000) 2 else 3
            for (y in br until h - br) {
                val row = y * w
                for (x in br until w - br) {
                    val idx = row + x
                    val c = pix[idx]
                    val cr = (c shr 16) and 0xFF
                    val cg = (c shr 8) and 0xFF
                    val cb = c and 0xFF
                    val isSkin = cr > 75 && cg > 35 && cb > 18 && cr > cg && cr > cb && (cr - cg) > 10
                    if (!isSkin) continue
                    // Zero-allocation 8-neighbor perimeter sampling for fast slider dragging
                    val p0 = pix[(y - br) * w + x]
                    val p1 = pix[(y + br) * w + x]
                    val p2 = pix[row + (x - br)]
                    val p3 = pix[row + (x + br)]
                    val p4 = pix[(y - br) * w + (x - br)]
                    val p5 = pix[(y - br) * w + (x + br)]
                    val p6 = pix[(y + br) * w + (x - br)]
                    val p7 = pix[(y + br) * w + (x + br)]
                    val ar = (((p0 shr 16) and 0xFF) + ((p1 shr 16) and 0xFF) + ((p2 shr 16) and 0xFF) + ((p3 shr 16) and 0xFF) +
                        ((p4 shr 16) and 0xFF) + ((p5 shr 16) and 0xFF) + ((p6 shr 16) and 0xFF) + ((p7 shr 16) and 0xFF)) / 8
                    val ag = (((p0 shr 8) and 0xFF) + ((p1 shr 8) and 0xFF) + ((p2 shr 8) and 0xFF) + ((p3 shr 8) and 0xFF) +
                        ((p4 shr 8) and 0xFF) + ((p5 shr 8) and 0xFF) + ((p6 shr 8) and 0xFF) + ((p7 shr 8) and 0xFF)) / 8
                    val ab = ((p0 and 0xFF) + (p1 and 0xFF) + (p2 and 0xFF) + (p3 and 0xFF) +
                        (p4 and 0xFF) + (p5 and 0xFF) + (p6 and 0xFF) + (p7 and 0xFF)) / 8
                    val cLum = (cr * 30 + cg * 59 + cb * 11) / 100
                    val aLum = (ar * 30 + ag * 59 + ab * 11) / 100
                    // Only heal pixels noticeably darker or redder than surrounding clean skin
                    val isDarkSpot = (aLum - cLum) in 12..58
                    val isRedSpot = (cr - cg) - (ar - ag) in 12..55
                    if (isDarkSpot || isRedSpot) {
                        val k = blemish * 0.85f
                        val nr = (cr * (1f - k) + ar * k).roundToInt().coerceIn(0, 255)
                        val ng = (cg * (1f - k) + ag * k).roundToInt().coerceIn(0, 255)
                        val nb = (cb * (1f - k) + ab * k).roundToInt().coerceIn(0, 255)
                        out[idx] = (c and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
                    }
                }
            }
        }

        if (smooth > 0.02f) {
            val r = if (w * h > 2_000_000) 1 else 2
            for (y in r until h - r) {
                val row = y * w
                for (x in r until w - r) {
                    val idx = row + x
                    val c = pix[idx]
                    val cr = (c shr 16) and 0xFF
                    val cg = (c shr 8) and 0xFF
                    val cb = c and 0xFF
                    // Classic RGB skin-tone heuristic
                    val isSkin = cr > 85 && cg > 40 && cb > 20 && cr > cg && cr > cb && (cr - cg) > 12 && (max(cr, max(cg, cb)) - min(cr, min(cg, cb))) > 15
                    if (!isSkin) continue
                    var sr = 0; var sg = 0; var sb = 0; var cnt = 0
                    for (dy in -r..r) {
                        val srow = (y + dy) * w
                        for (dx in -r..r) {
                            val p = pix[srow + x + dx]
                            val pr = (p shr 16) and 0xFF
                            val pg = (p shr 8) and 0xFF
                            val pb = p and 0xFF
                            // Edge-preserving: only average pixels close in tone so eyes/brows stay sharp
                            if (abs(pr - cr) + abs(pg - cg) + abs(pb - cb) < 72) {
                                sr += pr; sg += pg; sb += pb; cnt++
                            }
                        }
                    }
                    if (cnt > 0) {
                        val ar = sr / cnt; val ag = sg / cnt; val ab = sb / cnt
                        val nr = (cr * (1f - smooth * 0.72f) + ar * smooth * 0.72f).roundToInt().coerceIn(0, 255)
                        val ng = (cg * (1f - smooth * 0.72f) + ag * smooth * 0.72f).roundToInt().coerceIn(0, 255)
                        val nb = (cb * (1f - smooth * 0.72f) + ab * smooth * 0.72f).roundToInt().coerceIn(0, 255)
                        out[idx] = (c and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
                    }
                }
            }
        }

        for (i in out.indices) {
            val p = out[i]
            var r = (p shr 16) and 0xFF
            var g = (p shr 8) and 0xFF
            var b = p and 0xFF

            if (whiten > 0.02f) {
                val lum = (r * 30 + g * 59 + b * 11) / 100
                // Warm yellowish-white tooth highlight band (avoids skin & dark mouth)
                if (lum in 145..242 && r >= g && g >= b && (r - b) in 14..78 && (r - g) < 32) {
                    val avg = (r + g + b) / 3f
                    val desat = whiten * 0.65f
                    val lift = whiten * 22f
                    r = (r * (1f - desat) + avg * desat + lift).roundToInt().coerceIn(0, 255)
                    g = (g * (1f - desat) + avg * desat + lift).roundToInt().coerceIn(0, 255)
                    b = (b * (1f - desat) + avg * desat + lift + whiten * 8f).roundToInt().coerceIn(0, 255)
                }
            }

            if (reduceRedEye) {
                val otherAvg = (g + b) * 0.5f
                if (r > 110 && r > g * 1.65f && r > b * 1.65f && (r - otherAvg) > 55f) {
                    val nr = otherAvg.roundToInt().coerceIn(0, 255)
                    r = nr
                }
            }

            if (boost > 0.02f) {
                val contrast = 1f + boost * 0.16f
                r = ((r - 128f) * contrast + 128f + boost * 7f).roundToInt().coerceIn(0, 255)
                g = ((g - 128f) * contrast + 128f + boost * 3f).roundToInt().coerceIn(0, 255)
                b = ((b - 128f) * contrast + 128f - boost * 2f).roundToInt().coerceIn(0, 255)
            }

            out[i] = (p and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
        }
        if (safe !== source && !safe.isRecycled) safe.recycle()
        Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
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
