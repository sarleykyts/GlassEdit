package com.glassedit.domain.usecase

import com.glassedit.domain.model.PaletteColor
import com.glassedit.util.ColorMatrixMath
import kotlin.math.sqrt

/**
 * Pure Kotlin k-means color palette extractor (zero Android/network dependencies).
 * Designed to run on a 100x100 downsampled ARGB pixel array in < 50 ms.
 */
object PaletteExtractorCore {

    fun extract(
        argbPixels: IntArray,
        k: Int = 6,
        iterations: Int = 10,
    ): List<PaletteColor> {
        val targetK = k.coerceIn(5, 8)
        val opaque = argbPixels.filter { ((it ushr 24) and 0xFF) >= 128 }
        if (opaque.isEmpty()) return emptyList()

        // Deterministic evenly-spaced initial centroids for repeatable offline results
        val step = (opaque.size / targetK).coerceAtLeast(1)
        val centroidsR = FloatArray(targetK)
        val centroidsG = FloatArray(targetK)
        val centroidsB = FloatArray(targetK)
        for (i in 0 until targetK) {
            val c = opaque[(i * step).coerceAtMost(opaque.lastIndex)]
            centroidsR[i] = ((c shr 16) and 0xFF).toFloat()
            centroidsG[i] = ((c shr 8) and 0xFF).toFloat()
            centroidsB[i] = (c and 0xFF).toFloat()
        }

        val counts = IntArray(targetK)
        val sumR = FloatArray(targetK)
        val sumG = FloatArray(targetK)
        val sumB = FloatArray(targetK)

        repeat(iterations) {
            counts.fill(0)
            sumR.fill(0f)
            sumG.fill(0f)
            sumB.fill(0f)

            for (pixel in opaque) {
                val r = ((pixel shr 16) and 0xFF).toFloat()
                val g = ((pixel shr 8) and 0xFF).toFloat()
                val b = (pixel and 0xFF).toFloat()

                var bestIdx = 0
                var bestDist = Float.MAX_VALUE
                for (cIdx in 0 until targetK) {
                    val dr = r - centroidsR[cIdx]
                    val dg = g - centroidsG[cIdx]
                    val db = b - centroidsB[cIdx]
                    val d = dr * dr + dg * dg + db * db
                    if (d < bestDist) {
                        bestDist = d
                        bestIdx = cIdx
                    }
                }
                counts[bestIdx]++
                sumR[bestIdx] += r
                sumG[bestIdx] += g
                sumB[bestIdx] += b
            }

            for (cIdx in 0 until targetK) {
                if (counts[cIdx] > 0) {
                    centroidsR[cIdx] = sumR[cIdx] / counts[cIdx]
                    centroidsG[cIdx] = sumG[cIdx] / counts[cIdx]
                    centroidsB[cIdx] = sumB[cIdx] / counts[cIdx]
                }
            }
        }

        return (0 until targetK)
            .filter { counts[it] > 0 }
            .sortedByDescending { counts[it] }
            .map { idx ->
                val r = centroidsR[idx].toInt().coerceIn(0, 255)
                val g = centroidsG[idx].toInt().coerceIn(0, 255)
                val b = centroidsB[idx].toInt().coerceIn(0, 255)
                val argb = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                val hex = "#%02X%02X%02X".format(r, g, b)
                PaletteColor(
                    hex = hex,
                    argb = argb,
                    population = counts[idx],
                    hsl = ColorMatrixMath.rgbToHsl(r, g, b),
                )
            }
    }

    fun colorDistance(argbA: Int, argbB: Int): Float {
        val dr = ((argbA shr 16) and 0xFF) - ((argbB shr 16) and 0xFF)
        val dg = ((argbA shr 8) and 0xFF) - ((argbB shr 8) and 0xFF)
        val db = (argbA and 0xFF) - (argbB and 0xFF)
        return sqrt((dr * dr + dg * dg + db * db).toFloat())
    }
}
