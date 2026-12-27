package com.glassedit.util

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Shared geometry math for Fit-to-Ratio, incremental zoom, and seam alignment.
 */
object GeometryMath {

    /**
     * Fit-to-Ratio scaling: strictly uses min(...) so content is never cropped.
     * Do NOT substitute max(...) — that is Fill/Crop mode.
     */
    fun computeFitTransform(
        srcWidth: Float,
        srcHeight: Float,
        targetWidth: Float,
        targetHeight: Float,
    ): FitPlacement {
        require(srcWidth > 0f && srcHeight > 0f) { "Source dimensions must be positive" }
        require(targetWidth > 0f && targetHeight > 0f) { "Target dimensions must be positive" }
        val scale = min(targetWidth / srcWidth, targetHeight / srcHeight)
        val drawnW = srcWidth * scale
        val drawnH = srcHeight * scale
        val offsetX = (targetWidth - drawnW) * 0.5f
        val offsetY = (targetHeight - drawnH) * 0.5f
        return FitPlacement(scale = scale, offsetX = offsetX, offsetY = offsetY, drawnWidth = drawnW, drawnHeight = drawnH)
    }

    /**
     * Incremental gesture zoom helper (Red-Line Rule #5): always multiplies current scale.
     */
    fun applyIncrementalZoom(
        currentScale: Float,
        zoomDelta: Float,
        minScale: Float = 1.0f,
        maxScale: Float = 3.0f,
    ): Float = (currentScale * zoomDelta).coerceIn(minScale, maxScale)

    /**
     * Clamp collage cell pan offset so image stays inside its cell bounds when scale >= 1.
     */
    fun clampOffset(
        offset: Float,
        containerSize: Float,
        imageScaledSize: Float,
    ): Float {
        val maxOffset = max(0f, (imageScaledSize - containerSize) * 0.5f)
        return offset.coerceIn(-maxOffset, maxOffset)
    }

    /**
     * Compute bounding box dimensions after rotating by [degrees].
     */
    fun rotatedBounds(width: Float, height: Float, degrees: Float): Pair<Float, Float> {
        val rad = degrees * (kotlin.math.PI / 180.0)
        val c = abs(kotlin.math.cos(rad)).toFloat()
        val s = abs(kotlin.math.sin(rad)).toFloat()
        return (width * c + height * s) to (width * s + height * c)
    }
}

data class FitPlacement(
    val scale: Float,
    val offsetX: Float,
    val offsetY: Float,
    val drawnWidth: Float,
    val drawnHeight: Float,
)

/**
 * Pure Kotlin 4x5 ColorMatrix math for filter chains.
 */
object ColorMatrixMath {
    fun identity(): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )

    /**
     * Multiply two 4x5 row-major color matrices: result applies [first] then [second].
     */
    fun concat(first: FloatArray, second: FloatArray): FloatArray {
        val out = FloatArray(20)
        for (row in 0 until 4) {
            val r5 = row * 5
            for (col in 0 until 4) {
                out[r5 + col] =
                    second[r5 + 0] * first[0 * 5 + col] +
                    second[r5 + 1] * first[1 * 5 + col] +
                    second[r5 + 2] * first[2 * 5 + col] +
                    second[r5 + 3] * first[3 * 5 + col]
            }
            out[r5 + 4] =
                second[r5 + 0] * first[0 * 5 + 4] +
                second[r5 + 1] * first[1 * 5 + 4] +
                second[r5 + 2] * first[2 * 5 + 4] +
                second[r5 + 3] * first[3 * 5 + 4] +
                second[r5 + 4]
        }
        return out
    }

    fun chain(matrices: List<FloatArray>): FloatArray {
        var acc = identity()
        for (m in matrices) {
            acc = concat(acc, m)
        }
        return acc
    }

    fun saturation(sat: Float): FloatArray {
        val invSat = 1f - sat
        val r = 0.213f * invSat
        val g = 0.715f * invSat
        val b = 0.072f * invSat
        return floatArrayOf(
            r + sat, g, b, 0f, 0f,
            r, g + sat, b, 0f, 0f,
            r, g, b + sat, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
    }

    fun contrast(scale: Float): FloatArray {
        val t = (-0.5f * scale + 0.5f) * 255f
        return floatArrayOf(
            scale, 0f, 0f, 0f, t,
            0f, scale, 0f, 0f, t,
            0f, 0f, scale, 0f, t,
            0f, 0f, 0f, 1f, 0f,
        )
    }

    fun rgbScale(r: Float, g: Float, b: Float, offset: Float = 0f): FloatArray = floatArrayOf(
        r, 0f, 0f, 0f, offset,
        0f, g, 0f, 0f, offset,
        0f, 0f, b, 0f, offset,
        0f, 0f, 0f, 1f, 0f,
    )

    fun relativeLuminance(argb: Int): Float {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    fun rgbToHsl(rInt: Int, gInt: Int, bInt: Int): FloatArray {
        val r = rInt / 255f
        val g = gInt / 255f
        val b = bInt / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val l = (maxC + minC) * 0.5f
        val s = if (delta == 0f) 0f else delta / (1f - abs(2f * l - 1f))
        val h = when {
            delta == 0f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }
        return floatArrayOf(h, s, l)
    }
}
