package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

data class DetectedFontStyle(
    val family: String,        // "Sans", "Serif", or "Mono"
    val isBold: Boolean,
    val isItalic: Boolean,
    val estimatedSizeNorm: Float,
    val summary: String,
    val confidence: Float,
)

/**
 * 100% offline heuristic font-style detector for scanned/photographed document text.
 * Analyzes stroke thickness ratio (bold), vertical slant correlation (italic),
 * glyph stroke variance / terminal density (serif vs sans), and column spacing uniformity (mono).
 */
object FontStyleDetector {

    suspend fun detect(
        source: Bitmap,
        region: Rect? = null,
    ): DetectedFontStyle = withContext(Dispatchers.Default) {
        if (source.isRecycled || source.width <= 4 || source.height <= 4) {
            return@withContext DetectedFontStyle("Sans", false, false, 0.035f, "Default Sans (image too small)", 0.3f)
        }
        val safe = if (source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            source
        }
        try {
            val left = (region?.left ?: (safe.width / 8)).coerceIn(0, safe.width - 1)
            val top = (region?.top ?: (safe.height / 8)).coerceIn(0, safe.height - 1)
            val right = (region?.right ?: (safe.width * 7 / 8)).coerceIn(left + 1, safe.width)
            val bottom = (region?.bottom ?: (safe.height * 7 / 8)).coerceIn(top + 1, safe.height)
            val rw = right - left
            val rh = bottom - top

            val maxSample = 280
            val step = maxOf(1, maxOf(rw, rh) / maxSample)
            val sw = (rw / step).coerceAtLeast(8)
            val sh = (rh / step).coerceAtLeast(8)

            // Compute grayscale luminance + adaptive threshold (mean - 18)
            val lum = IntArray(sw * sh)
            var sumLum = 0L
            for (y in 0 until sh) {
                val sy = (top + y * step).coerceAtMost(safe.height - 1)
                for (x in 0 until sw) {
                    val sx = (left + x * step).coerceAtMost(safe.width - 1)
                    val p = safe.getPixel(sx, sy)
                    val l = (Color.red(p) * 30 + Color.green(p) * 59 + Color.blue(p) * 11) / 100
                    lum[y * sw + x] = l
                    sumLum += l
                }
            }
            val mean = (sumLum / (sw * sh).coerceAtLeast(1)).toInt()
            val thr = (mean - 18).coerceIn(30, 210)

            var inkPixels = 0
            var horizontalRuns = 0
            var totalRunLen = 0
            var slantedPairs = 0
            var verticalPairs = 0
            var thinEdges = 0
            var colInkCounts = IntArray(sw)
            var rowInkCounts = IntArray(sh)

            for (y in 1 until sh - 1) {
                var inRun = false
                var runLen = 0
                for (x in 1 until sw - 1) {
                    val isInk = lum[y * sw + x] < thr
                    if (isInk) {
                        inkPixels++
                        colInkCounts[x]++
                        rowInkCounts[y]++
                        if (!inRun) {
                            inRun = true
                            runLen = 1
                        } else {
                            runLen++
                        }
                        if (lum[(y - 1) * sw + (x + 1)] < thr && lum[(y + 1) * sw + (x - 1)] < thr) slantedPairs++
                        if (lum[(y - 1) * sw + x] < thr && lum[(y + 1) * sw + x] < thr) verticalPairs++
                        val leftWhite = lum[y * sw + (x - 1)] >= thr
                        val rightWhite = lum[y * sw + (x + 1)] >= thr
                        if (leftWhite && rightWhite) thinEdges++
                    } else if (inRun) {
                        horizontalRuns++
                        totalRunLen += runLen
                        inRun = false
                        runLen = 0
                    }
                }
            }

            if (inkPixels < 25) {
                return@withContext DetectedFontStyle("Sans", false, false, 0.035f, "Sans (low text contrast)", 0.35f)
            }

            val avgStroke = totalRunLen.toFloat() / horizontalRuns.coerceAtLeast(1).toFloat()
            val inkDensity = inkPixels.toFloat() / (sw * sh).toFloat()
            val isBold = avgStroke >= 2.85f || (inkDensity >= 0.24f && avgStroke >= 2.2f)
            val isItalic = slantedPairs > (verticalPairs * 0.62f) && slantedPairs > 35

            // Serif vs Sans vs Mono heuristics
            val thinRatio = thinEdges.toFloat() / inkPixels.toFloat()
            val nonEmptyCols = colInkCounts.count { it > 0 }
            val gaps = mutableListOf<Int>()
            var gapLen = 0
            for (c in colInkCounts) {
                if (c == 0) gapLen++ else {
                    if (gapLen in 2..20) gaps.add(gapLen)
                    gapLen = 0
                }
            }
            val gapMean = if (gaps.isNotEmpty()) gaps.average().toFloat() else 0f
            val gapVar = if (gaps.size >= 4 && gapMean > 0f) {
                gaps.map { abs(it - gapMean) }.average().toFloat() / gapMean
            } else 1f

            val family = when {
                gaps.size >= 5 && gapVar < 0.28f && nonEmptyCols > sw / 4 -> "Mono"
                thinRatio > 0.26f -> "Serif"
                else -> "Sans"
            }

            // Estimate line height -> normalized font size
            val textRows = rowInkCounts.count { it >= (sw * 0.04f).toInt().coerceAtLeast(2) }
            val estNorm = ((textRows.toFloat() / sh.toFloat()) * 0.095f).coerceIn(0.025f, 0.095f)
            val styleLabel = buildString {
                append(family)
                if (isBold) append(" • Bold")
                if (isItalic) append(" • Italic")
            }
            DetectedFontStyle(
                family = family,
                isBold = isBold,
                isItalic = isItalic,
                estimatedSizeNorm = estNorm,
                summary = styleLabel,
                confidence = if (inkPixels > 250) 0.78f else 0.55f,
            )
        } finally {
            if (safe !== source && !safe.isRecycled) safe.recycle()
        }
    }
}
