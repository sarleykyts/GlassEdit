package com.glassedit.app.processing.edit

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.glassedit.domain.model.AdjustmentParams
import com.glassedit.domain.model.FilterPreset
import com.glassedit.domain.usecase.FilterLibrary
import com.glassedit.util.ColorMatrixMath
import com.glassedit.app.processing.cpp.CroplyNativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Full offline adjustments & filter chain processor.
 * - Preview mode runs on max edge 1024 with 16ms debounce in the UI layer.
 * - Full-size output runs all CPU LUT and convolution kernels at full resolution.
 */
object AdjustmentsProcessor {

    suspend fun apply(
        source: Bitmap,
        params: AdjustmentParams,
        filterChain: List<FilterPreset> = emptyList(),
        isPreview: Boolean = false,
    ): Bitmap = withContext(Dispatchers.Default) {
        if (params.isIdentity && filterChain.isEmpty()) {
            return@withContext source.copy(Bitmap.Config.ARGB_8888, true)
        }

        // 1. Combine basic color matrices + filter chain into ONE single GPU/Canvas pass
        val matrices = mutableListOf<FloatArray>()
        if (params.exposure != 0f) {
            val gain = 2.0f.pow(params.exposure)
            matrices.add(ColorMatrixMath.rgbScale(gain, gain, gain))
        }
        if (params.contrast != 0f) {
            matrices.add(ColorMatrixMath.contrast(1f + params.contrast * 0.6f))
        }
        if (params.saturation != 0f) {
            matrices.add(ColorMatrixMath.saturation((1f + params.saturation).coerceAtLeast(0f)))
        }
        if (params.temperature != 0f) {
            matrices.add(
                ColorMatrixMath.rgbScale(
                    r = (1f + params.temperature * 0.18f).coerceAtLeast(0.5f),
                    g = 1f,
                    b = (1f - params.temperature * 0.18f).coerceAtLeast(0.5f),
                )
            )
        }
        if (params.tint != 0f) {
            matrices.add(
                ColorMatrixMath.rgbScale(
                    r = (1f + params.tint * 0.10f).coerceAtLeast(0.5f),
                    g = (1f - params.tint * 0.15f).coerceAtLeast(0.5f),
                    b = (1f + params.tint * 0.10f).coerceAtLeast(0.5f),
                )
            )
        }
        if (filterChain.isNotEmpty()) {
            matrices.add(FilterLibrary.combineChain(filterChain))
        }

        val working = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(working)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        if (matrices.isNotEmpty()) {
            val combined = ColorMatrixMath.chain(matrices)
            paint.colorFilter = ColorMatrixColorFilter(ColorMatrix(combined))
        }
        canvas.drawBitmap(source, 0f, 0f, paint)

        // 2. Per-pixel 256-entry LUT pass: highlights, shadows, tone curve, and vibrance (skin-tone protected)
        val needsLut = params.highlights != 0f || params.shadows != 0f ||
            params.vibrance != 0f || params.curveLift != 0f ||
            params.curveGamma != 1f || params.curveGain != 1f

        if (needsLut) {
            applyToneLutAndVibrance(working, params)
        }

        // 3. Spatial kernels: noise reduction (simplified bilateral), clarity (unsharp mask), sharpness (3x3)
        var result = working
        if (params.noiseReduction > 0f) {
            val radius = if (isPreview) 1 else 2
            val denoised = applySimplifiedBilateral(result, radius, params.noiseReduction)
            if (denoised !== result && result !== source && !result.isRecycled) result.recycle()
            result = denoised
        }
        if (params.sharpness > 0f || params.clarity > 0f) {
            val amount = (params.sharpness * 0.8f + params.clarity * 0.5f).coerceIn(0f, 1.4f)
            val sharpened = applySharpen3x3(result, amount)
            if (sharpened !== result && result !== source && !result.isRecycled) result.recycle()
            result = sharpened
        }

        if (params.vignette > 0f) {
            applyVignette(result, params.vignette.coerceIn(0f, 1f))
        }

        result
    }

    private fun applyVignette(bitmap: Bitmap, strength: Float) {
        if (CroplyNativeBridge.isAvailable && CroplyNativeBridge.nativeVignetteInPlace(bitmap, strength)) {
            return
        }
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val maxDistSq = cx * cx + cy * cy
        for (y in 0 until h) {
            val dy = y - cy
            val dySq = dy * dy
            val row = y * w
            for (x in 0 until w) {
                val dx = x - cx
                val normDist = ((dx * dx + dySq) / maxDistSq).coerceIn(0f, 1f)
                val falloff = (normDist * normDist) * strength * 0.85f
                val factor = (1f - falloff).coerceIn(0.08f, 1f)
                val idx = row + x
                val p = pixels[idx]
                val al = p and 0xFF000000.toInt()
                val r = (((p shr 16) and 0xFF) * factor).roundToInt().coerceIn(0, 255)
                val g = (((p shr 8) and 0xFF) * factor).roundToInt().coerceIn(0, 255)
                val b = ((p and 0xFF) * factor).roundToInt().coerceIn(0, 255)
                pixels[idx] = al or (r shl 16) or (g shl 8) or b
            }
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun applyToneLutAndVibrance(bitmap: Bitmap, params: AdjustmentParams) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val lut = IntArray(256) { i ->
            var v = i / 255f
            // Tone curve: lift / gamma / gain
            v = (v + params.curveLift * 0.35f).coerceIn(0f, 1f)
            v = v.pow(1f / params.curveGamma.coerceIn(0.4f, 2.5f))
            v = (v * params.curveGain).coerceIn(0f, 1f)
            // Segmented highlights/shadows mapping
            if (params.shadows != 0f) {
                val shadowWeight = (1f - v).pow(2f)
                v += params.shadows * 0.25f * shadowWeight
            }
            if (params.highlights != 0f) {
                val highlightWeight = v.pow(2f)
                v += params.highlights * 0.25f * highlightWeight
            }
            (v * 255f).roundToInt().coerceIn(0, 255)
        }

        val vib = params.vibrance
        for (i in pixels.indices) {
            val p = pixels[i]
            val a = p and 0xFF000000.toInt()
            var r = lut[(p shr 16) and 0xFF]
            var g = lut[(p shr 8) and 0xFF]
            var b = lut[p and 0xFF]

            if (vib != 0f) {
                val maxC = maxOf(r, maxOf(g, b))
                val minC = minOf(r, minOf(g, b))
                val sat = if (maxC == 0) 0f else (maxC - minC).toFloat() / maxC
                // Simplified skin-tone protection: damp vibrance when R > G > B
                val isSkinLike = r > g && g > b && (r - b) > 20
                val protection = if (isSkinLike) 0.35f else 1.0f
                val factor = vib * (1f - sat) * protection
                val avg = (r + g + b) / 3f
                r = (r + (r - avg) * factor).roundToInt().coerceIn(0, 255)
                g = (g + (g - avg) * factor).roundToInt().coerceIn(0, 255)
                b = (b + (b - avg) * factor).roundToInt().coerceIn(0, 255)
            }
            pixels[i] = a or (r shl 16) or (g shl 8) or b
        }

        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun applySharpen3x3(src: Bitmap, amount: Float): Bitmap {
        val w = src.width
        val h = src.height
        val input = IntArray(w * h)
        val output = IntArray(w * h)
        src.getPixels(input, 0, w, 0, 0, w, h)
        System.arraycopy(input, 0, output, 0, input.size)

        val center = 1f + 4f * amount
        val edge = -amount
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val c = input[idx]
                val u = input[idx - w]
                val d = input[idx + w]
                val l = input[idx - 1]
                val r = input[idx + 1]

                val red = (
                    ((c shr 16) and 0xFF) * center +
                    (((u shr 16) and 0xFF) + ((d shr 16) and 0xFF) + ((l shr 16) and 0xFF) + ((r shr 16) and 0xFF)) * edge
                ).roundToInt().coerceIn(0, 255)
                val grn = (
                    ((c shr 8) and 0xFF) * center +
                    (((u shr 8) and 0xFF) + ((d shr 8) and 0xFF) + ((l shr 8) and 0xFF) + ((r shr 8) and 0xFF)) * edge
                ).roundToInt().coerceIn(0, 255)
                val blu = (
                    (c and 0xFF) * center +
                    ((u and 0xFF) + (d and 0xFF) + (l and 0xFF) + (r and 0xFF)) * edge
                ).roundToInt().coerceIn(0, 255)

                output[idx] = (c and 0xFF000000.toInt()) or (red shl 16) or (grn shl 8) or blu
            }
        }
        return Bitmap.createBitmap(output, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applySimplifiedBilateral(src: Bitmap, radius: Int, strength: Float): Bitmap {
        val w = src.width
        val h = src.height
        val input = IntArray(w * h)
        val output = IntArray(w * h)
        src.getPixels(input, 0, w, 0, 0, w, h)
        System.arraycopy(input, 0, output, 0, input.size)

        val sigmaRange = (22f + strength * 45f)
        val denom = 2f * sigmaRange * sigmaRange
        for (y in radius until h - radius) {
            for (x in radius until w - radius) {
                val center = input[y * w + x]
                val cr = (center shr 16) and 0xFF
                val cg = (center shr 8) and 0xFF
                val cb = center and 0xFF

                var sumR = 0f
                var sumG = 0f
                var sumB = 0f
                var sumW = 0f

                for (dy in -radius..radius) {
                    for (dx in -radius..radius) {
                        val n = input[(y + dy) * w + (x + dx)]
                        val nr = (n shr 16) and 0xFF
                        val ng = (n shr 8) and 0xFF
                        val nb = n and 0xFF
                        val diff = abs(nr - cr) + abs(ng - cg) + abs(nb - cb)
                        val wVal = exp(-(diff * diff) / denom)
                        sumR += nr * wVal
                        sumG += ng * wVal
                        sumB += nb * wVal
                        sumW += wVal
                    }
                }
                val safeW = if (sumW > 1e-5f) sumW else 1f
                val rOut = (sumR / safeW).roundToInt().coerceIn(0, 255)
                val gOut = (sumG / safeW).roundToInt().coerceIn(0, 255)
                val bOut = (sumB / safeW).roundToInt().coerceIn(0, 255)
                output[y * w + x] = (center and 0xFF000000.toInt()) or (rOut shl 16) or (gOut shl 8) or bOut
            }
        }
        return Bitmap.createBitmap(output, w, h, Bitmap.Config.ARGB_8888)
    }
}
