package com.glassedit.app.processing.ai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class BrushStroke(
    val normalizedPoints: List<Pair<Float, Float>>,
    val normalizedRadius: Float,
)

/**
 * Robust zero-model privacy & text tools (strictly uses ARGB_8888 getPixels/setPixels
 * so row-stride differences across Android devices never corrupt brush masks).
 */
object TextPrivacyProcessor {

    private fun ensureSoftwareArgb(source: Bitmap): Bitmap {
        return if (source.config == Bitmap.Config.ARGB_8888 && source.isMutable) {
            source.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            val safeSrc = if (source.config == Bitmap.Config.HARDWARE) {
                source.copy(Bitmap.Config.ARGB_8888, false)
            } else source
            c.drawBitmap(safeSrc, 0f, 0f, null)
            out
        }
    }

    suspend fun eraseRegions(
        source: Bitmap,
        regions: List<Rect>,
        paddingPx: Int = 6,
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = ensureSoftwareArgb(source)
        val w = out.width
        val h = out.height
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)

        for (rawRect in regions) {
            val left = (rawRect.left - paddingPx).coerceIn(0, w - 1)
            val top = (rawRect.top - paddingPx).coerceIn(0, h - 1)
            val right = (rawRect.right + paddingPx).coerceIn(left + 1, w)
            val bottom = (rawRect.bottom + paddingPx).coerceIn(top + 1, h)
            val fill = sampleRingMedian(pixels, w, h, left, top, right, bottom)
            for (y in top until bottom) {
                val row = y * w
                for (x in left until right) {
                    pixels[row + x] = fill
                }
            }
            smoothRectInPlace(pixels, w, h, left, top, right, bottom, passes = 5)
        }
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        out
    }

    suspend fun eraseBrushStrokes(
        source: Bitmap,
        strokes: List<BrushStroke>,
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = ensureSoftwareArgb(source)
        if (strokes.isEmpty()) return@withContext out
        val w = out.width
        val h = out.height

        val maskInt = renderBrushMaskArgb(w, h, strokes)
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)

        val minDim = minOf(w, h).toFloat()
        for (stroke in strokes) {
            if (stroke.normalizedPoints.isEmpty()) continue
            val pxR = (stroke.normalizedRadius * minDim).roundToInt().coerceAtLeast(4)
            var minX = w; var minY = h; var maxX = 0; var maxY = 0
            for ((nx, ny) in stroke.normalizedPoints) {
                val x = (nx * w).roundToInt()
                val y = (ny * h).roundToInt()
                if (x - pxR < minX) minX = x - pxR
                if (y - pxR < minY) minY = y - pxR
                if (x + pxR > maxX) maxX = x + pxR
                if (y + pxR > maxY) maxY = y + pxR
            }
            val left = minX.coerceIn(0, w - 1)
            val top = minY.coerceIn(0, h - 1)
            val right = maxX.coerceIn(left + 1, w)
            val bottom = maxY.coerceIn(top + 1, h)
            val fill = sampleUnmaskedRing(pixels, maskInt, w, h, left, top, right, bottom)
            for (y in top until bottom) {
                val row = y * w
                for (x in left until right) {
                    val idx = row + x
                    if (((maskInt[idx] shr 16) and 0xFF) > 100) {
                        pixels[idx] = fill
                    }
                }
            }
        }

        // Smooth masked pixels with 3 diffusion passes (single reused scratch buffer)
        val scratch = IntArray(pixels.size)
        repeat(3) {
            System.arraycopy(pixels, 0, scratch, 0, pixels.size)
            val copy = scratch
            for (y in 1 until h - 1) {
                val row = y * w
                for (x in 1 until w - 1) {
                    val idx = row + x
                    if (((maskInt[idx] shr 16) and 0xFF) > 100) {
                        val p1 = copy[idx - 1]; val p2 = copy[idx + 1]
                        val p3 = copy[idx - w]; val p4 = copy[idx + w]
                        val r = (Color.red(p1) + Color.red(p2) + Color.red(p3) + Color.red(p4)) / 4
                        val g = (Color.green(p1) + Color.green(p2) + Color.green(p3) + Color.green(p4)) / 4
                        val b = (Color.blue(p1) + Color.blue(p2) + Color.blue(p3) + Color.blue(p4)) / 4
                        pixels[idx] = Color.argb(255, r, g, b)
                    }
                }
            }
        }

        out.setPixels(pixels, 0, w, 0, 0, w, h)
        out
    }

    suspend fun blurBrushStrokes(
        source: Bitmap,
        strokes: List<BrushStroke>,
        blurRadius: Int = 14,
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = ensureSoftwareArgb(source)
        if (strokes.isEmpty()) return@withContext out
        val w = out.width
        val h = out.height

        val blurredFull = boxBlurCpu(out, radius = blurRadius.coerceIn(4, 24))
        val maskInt = renderBrushMaskArgb(w, h, strokes)
        val dstPixels = IntArray(w * h)
        val blurPixels = IntArray(w * h)
        out.getPixels(dstPixels, 0, w, 0, 0, w, h)
        blurredFull.getPixels(blurPixels, 0, w, 0, 0, w, h)

        for (i in dstPixels.indices) {
            val a = ((maskInt[i] shr 16) and 0xFF) / 255f
            if (a > 0f) {
                val s = dstPixels[i]
                val b = blurPixels[i]
                val r = (Color.red(s) * (1f - a) + Color.red(b) * a).roundToInt().coerceIn(0, 255)
                val g = (Color.green(s) * (1f - a) + Color.green(b) * a).roundToInt().coerceIn(0, 255)
                val bl = (Color.blue(s) * (1f - a) + Color.blue(b) * a).roundToInt().coerceIn(0, 255)
                dstPixels[i] = Color.argb(255, r, g, bl)
            }
        }
        out.setPixels(dstPixels, 0, w, 0, 0, w, h)
        blurredFull.recycle()
        out
    }

    suspend fun highlightBrushStrokes(
        source: Bitmap,
        strokes: List<BrushStroke>,
        highlightColor: Int,
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = ensureSoftwareArgb(source)
        if (strokes.isEmpty()) return@withContext out
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = highlightColor
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val minDim = minOf(out.width, out.height).toFloat()
        for (stroke in strokes) {
            if (stroke.normalizedPoints.isEmpty()) continue
            val r = (stroke.normalizedRadius * minDim).coerceAtLeast(6f)
            paint.strokeWidth = r * 2f
            if (stroke.normalizedPoints.size == 1) {
                val (nx, ny) = stroke.normalizedPoints.first()
                paint.style = Paint.Style.FILL
                canvas.drawCircle(nx * out.width, ny * out.height, r, paint)
                paint.style = Paint.Style.STROKE
            } else {
                val path = Path()
                stroke.normalizedPoints.forEachIndexed { idx, (nx, ny) ->
                    val px = nx * out.width; val py = ny * out.height
                    if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                canvas.drawPath(path, paint)
            }
        }
        out
    }

    suspend fun blurRegions(
        source: Bitmap,
        regions: List<Rect>,
        blurRadius: Int = 14,
        paddingPx: Int = 10,
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = ensureSoftwareArgb(source)
        val w = out.width
        val h = out.height
        val canvas = Canvas(out)
        for (rawRect in regions) {
            val left = (rawRect.left - paddingPx).coerceIn(0, w - 1)
            val top = (rawRect.top - paddingPx).coerceIn(0, h - 1)
            val right = (rawRect.right + paddingPx).coerceIn(left + 1, w)
            val bottom = (rawRect.bottom + paddingPx).coerceIn(top + 1, h)
            val sub = Bitmap.createBitmap(out, left, top, right - left, bottom - top)
            val blurred = boxBlurCpu(sub, radius = blurRadius.coerceIn(3, 24))
            canvas.drawBitmap(blurred, left.toFloat(), top.toFloat(), null)
            sub.recycle()
            blurred.recycle()
        }
        out
    }

    suspend fun highlightRegions(
        source: Bitmap,
        blocks: List<OcrBlockResult>,
        keywordFilter: String = "",
        highlightColor: Int = Color.argb(120, 255, 241, 118),
        paddingPx: Int = 6,
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = ensureSoftwareArgb(source)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = highlightColor
            style = Paint.Style.FILL
        }
        val query = keywordFilter.trim()
        for (block in blocks) {
            if (query.isNotEmpty()) {
                // Match at exact word/element level so ONLY the keyword is highlighted!
                val matchingElements = block.elements.filter { el ->
                    el.boundingBox != null && el.text.contains(query, ignoreCase = true)
                }
                if (matchingElements.isNotEmpty()) {
                    for (el in matchingElements) {
                        val rect = el.boundingBox ?: continue
                        canvas.drawRoundRect(
                            (rect.left - 3).toFloat(),
                            (rect.top - 2).toFloat(),
                            (rect.right + 3).toFloat(),
                            (rect.bottom + 2).toFloat(),
                            6f,
                            6f,
                            paint,
                        )
                    }
                } else if (block.text.contains(query, ignoreCase = true)) {
                    // Fallback if word elements unavailable: interpolate horizontally inside block
                    val rect = block.boundingBox ?: continue
                    val idx = block.text.indexOf(query, ignoreCase = true)
                    val len = block.text.length.coerceAtLeast(1)
                    val l = rect.left + (rect.width() * idx.toFloat() / len)
                    val r = rect.left + (rect.width() * (idx + query.length).toFloat() / len)
                    canvas.drawRoundRect(l - 2f, rect.top.toFloat() - 2f, r + 2f, rect.bottom.toFloat() + 2f, 6f, 6f, paint)
                }
            } else {
                val rect = block.boundingBox ?: continue
                canvas.drawRoundRect(
                    (rect.left - paddingPx).toFloat(),
                    (rect.top - paddingPx).toFloat(),
                    (rect.right + paddingPx).toFloat(),
                    (rect.bottom + paddingPx).toFloat(),
                    8f,
                    8f,
                    paint,
                )
            }
        }
        out
    }

    private fun renderBrushMaskArgb(w: Int, h: Int, strokes: List<BrushStroke>): IntArray {
        val maskBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(maskBmp)
        canvas.drawColor(Color.BLACK)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val minDim = minOf(w, h).toFloat()
        for (stroke in strokes) {
            if (stroke.normalizedPoints.isEmpty()) continue
            val pxR = (stroke.normalizedRadius * minDim).coerceAtLeast(4f)
            paint.strokeWidth = pxR * 2f
            if (stroke.normalizedPoints.size == 1) {
                val (nx, ny) = stroke.normalizedPoints.first()
                paint.style = Paint.Style.FILL
                canvas.drawCircle(nx * w, ny * h, pxR, paint)
                paint.style = Paint.Style.STROKE
            } else {
                val path = Path()
                stroke.normalizedPoints.forEachIndexed { idx, (nx, ny) ->
                    val px = nx * w; val py = ny * h
                    if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                canvas.drawPath(path, paint)
            }
        }
        val out = IntArray(w * h)
        maskBmp.getPixels(out, 0, w, 0, 0, w, h)
        maskBmp.recycle()
        return out
    }

    private fun sampleUnmaskedRing(pixels: IntArray, maskInt: IntArray, w: Int, h: Int, left: Int, top: Int, right: Int, bottom: Int): Int {
        var sr = 0L; var sg = 0L; var sb = 0L; var c = 0L
        val pad = 4
        val l = (left - pad).coerceAtLeast(0)
        val t = (top - pad).coerceAtLeast(0)
        val r = (right + pad).coerceAtMost(w - 1)
        val b = (bottom + pad).coerceAtMost(h - 1)
        for (x in l..r) {
            val ti = t * w + x; if (((maskInt[ti] shr 16) and 0xFF) < 60) { val p = pixels[ti]; sr += Color.red(p); sg += Color.green(p); sb += Color.blue(p); c++ }
            val bi = b * w + x; if (((maskInt[bi] shr 16) and 0xFF) < 60) { val p = pixels[bi]; sr += Color.red(p); sg += Color.green(p); sb += Color.blue(p); c++ }
        }
        for (y in t..b) {
            val li = y * w + l; if (((maskInt[li] shr 16) and 0xFF) < 60) { val p = pixels[li]; sr += Color.red(p); sg += Color.green(p); sb += Color.blue(p); c++ }
            val ri = y * w + r; if (((maskInt[ri] shr 16) and 0xFF) < 60) { val p = pixels[ri]; sr += Color.red(p); sg += Color.green(p); sb += Color.blue(p); c++ }
        }
        return if (c > 0) Color.argb(255, (sr / c).toInt(), (sg / c).toInt(), (sb / c).toInt()) else Color.WHITE
    }

    private fun smoothRectInPlace(pixels: IntArray, w: Int, h: Int, left: Int, top: Int, right: Int, bottom: Int, passes: Int) {
        val scratch = IntArray(pixels.size)
        repeat(passes) {
            System.arraycopy(pixels, 0, scratch, 0, pixels.size)
            val copy = scratch
            for (y in top.coerceAtLeast(1) until bottom.coerceAtMost(h - 1)) {
                val row = y * w
                for (x in left.coerceAtLeast(1) until right.coerceAtMost(w - 1)) {
                    val idx = row + x
                    val p1 = copy[idx - 1]; val p2 = copy[idx + 1]
                    val p3 = copy[idx - w]; val p4 = copy[idx + w]
                    val r = (Color.red(p1) + Color.red(p2) + Color.red(p3) + Color.red(p4)) / 4
                    val g = (Color.green(p1) + Color.green(p2) + Color.green(p3) + Color.green(p4)) / 4
                    val b = (Color.blue(p1) + Color.blue(p2) + Color.blue(p3) + Color.blue(p4)) / 4
                    pixels[idx] = Color.argb(255, r, g, b)
                }
            }
        }
    }

    private fun boxBlurCpu(src: Bitmap, radius: Int): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        val tmp = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val window = radius * 2 + 1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var r = 0; var g = 0; var b = 0
                for (dx in -radius..radius) {
                    val sx = (x + dx).coerceIn(0, w - 1)
                    val p = pix[row + sx]
                    r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF
                }
                tmp[row + x] = (0xFF shl 24) or ((r / window) shl 16) or ((g / window) shl 8) or (b / window)
            }
        }
        for (x in 0 until w) {
            for (y in 0 until h) {
                var r = 0; var g = 0; var b = 0
                for (dy in -radius..radius) {
                    val sy = (y + dy).coerceIn(0, h - 1)
                    val p = tmp[sy * w + x]
                    r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF
                }
                pix[y * w + x] = (0xFF shl 24) or ((r / window) shl 16) or ((g / window) shl 8) or (b / window)
            }
        }
        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Text Editor helper: optionally erases an existing OCR rect using smooth ring-average inpaint,
     * then draws replacement or newly added text at the target rect / normalized position.
     */
    suspend fun replaceOrAddText(
        source: Bitmap,
        eraseRect: Rect?,
        newText: String,
        textColor: Int = Color.BLACK,
        textSizePx: Float = 0f,
        posXNorm: Float = 0.5f,
        posYNorm: Float = 0.5f,
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = if (eraseRect != null) {
            eraseRegions(source, listOf(eraseRect), paddingPx = 5)
        } else {
            ensureSoftwareArgb(source)
        }
        if (newText.isBlank()) return@withContext out
        val canvas = Canvas(out)
        val size = if (textSizePx > 0f) {
            textSizePx
        } else if (eraseRect != null) {
            (eraseRect.height() * 0.82f).coerceIn(16f, 160f)
        } else {
            (minOf(out.width, out.height) * 0.06f).coerceIn(18f, 140f)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = size
            isFakeBoldText = true
        }
        val x = if (eraseRect != null) eraseRect.left.toFloat() else (out.width * posXNorm)
        val y = if (eraseRect != null) (eraseRect.bottom - eraseRect.height() * 0.16f) else (out.height * posYNorm)
        if (eraseRect == null) paint.textAlign = Paint.Align.CENTER
        canvas.drawText(newText, x, y, paint)
        out
    }

    /**
     * Erase exact keyword matches at word/element level (with horizontal fallback if elements unavailable).
     */
    suspend fun eraseByKeyword(
        source: Bitmap,
        blocks: List<OcrBlockResult>,
        keyword: String,
        paddingPx: Int = 5,
    ): Bitmap = withContext(Dispatchers.Default) {
        val query = keyword.trim()
        if (query.isEmpty()) return@withContext ensureSoftwareArgb(source)
        val rects = findKeywordRects(blocks, query)
        if (rects.isEmpty()) return@withContext ensureSoftwareArgb(source)
        eraseRegions(source, rects, paddingPx = paddingPx)
    }

    /**
     * Find & replace exact keyword matches with newText in place.
     */
    suspend fun replaceByKeyword(
        source: Bitmap,
        blocks: List<OcrBlockResult>,
        keyword: String,
        replacement: String,
        textColor: Int = Color.BLACK,
        textSizePx: Float = 0f,
    ): Bitmap = withContext(Dispatchers.Default) {
        val query = keyword.trim()
        if (query.isEmpty()) return@withContext ensureSoftwareArgb(source)
        val rects = findKeywordRects(blocks, query)
        if (rects.isEmpty()) return@withContext ensureSoftwareArgb(source)
        val out = eraseRegions(source, rects, paddingPx = 5)
        if (replacement.isBlank()) return@withContext out
        val canvas = Canvas(out)
        for (rect in rects) {
            val size = if (textSizePx > 0f) textSizePx else (rect.height() * 0.82f).coerceIn(16f, 160f)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textColor
                textSize = size
                isFakeBoldText = true
            }
            canvas.drawText(replacement, rect.left.toFloat(), rect.bottom - rect.height() * 0.16f, paint)
        }
        out
    }

    private fun findKeywordRects(blocks: List<OcrBlockResult>, query: String): List<Rect> {
        val rects = mutableListOf<Rect>()
        for (block in blocks) {
            val matchingElements = block.elements.filter { el ->
                el.boundingBox != null && el.text.contains(query, ignoreCase = true)
            }
            if (matchingElements.isNotEmpty()) {
                for (el in matchingElements) {
                    el.boundingBox?.let { rects.add(it) }
                }
            } else if (block.text.contains(query, ignoreCase = true)) {
                val rect = block.boundingBox ?: continue
                val idx = block.text.indexOf(query, ignoreCase = true)
                val len = block.text.length.coerceAtLeast(1)
                val l = (rect.left + rect.width() * idx.toFloat() / len).roundToInt()
                val r = (rect.left + rect.width() * (idx + query.length).toFloat() / len).roundToInt()
                rects.add(Rect(l, rect.top, maxOf(l + 4, r), rect.bottom))
            }
        }
        return rects
    }

    /**
     * Blur exact keyword matches at word/element level (with horizontal fallback if elements unavailable).
     */
    suspend fun blurByKeyword(
        source: Bitmap,
        blocks: List<OcrBlockResult>,
        keyword: String,
        blurRadius: Int = 14,
        paddingPx: Int = 8,
    ): Bitmap = withContext(Dispatchers.Default) {
        val query = keyword.trim()
        if (query.isEmpty()) return@withContext ensureSoftwareArgb(source)
        val rects = findKeywordRects(blocks, query)
        if (rects.isEmpty()) return@withContext ensureSoftwareArgb(source)
        blurRegions(source, rects, blurRadius = blurRadius, paddingPx = paddingPx)
    }

    /**
     * Lightweight offline font style estimator for an OCR text region.
     * Returns one of: "Sans", "Serif", "Mono", or "Bold".
     */
    fun detectFontStyle(source: Bitmap, rect: Rect): String {
        return runCatching {
            val l = rect.left.coerceIn(0, source.width - 1)
            val t = rect.top.coerceIn(0, source.height - 1)
            val r = rect.right.coerceIn(l + 1, source.width)
            val b = rect.bottom.coerceIn(t + 1, source.height)
            val rw = r - l
            val rh = b - t
            if (rw < 8 || rh < 8) return "Sans"
            val safe = if (source.config == Bitmap.Config.HARDWARE) {
                source.copy(Bitmap.Config.ARGB_8888, false)
            } else source
            val pix = IntArray(rw * rh)
            safe.getPixels(pix, 0, rw, l, t, rw, rh)
            var darkCount = 0
            var topEdgeDark = 0
            var botEdgeDark = 0
            for (y in 0 until rh) {
                for (x in 0 until rw) {
                    val p = pix[y * rw + x]
                    val lum = (Color.red(p) * 30 + Color.green(p) * 59 + Color.blue(p) * 11) / 100
                    if (lum < 135) {
                        darkCount++
                        if (y == 0 || y == 1) topEdgeDark++
                        if (y == rh - 1 || y == rh - 2) botEdgeDark++
                    }
                }
            }
            val density = darkCount.toFloat() / (rw * rh)
            val edgeRatio = (topEdgeDark + botEdgeDark).toFloat() / (rw * 4f).coerceAtLeast(1f)
            when {
                density > 0.34f -> "Bold"
                edgeRatio > 0.24f -> "Serif"
                rw.toFloat() / rh > 5.2f -> "Mono"
                else -> "Sans"
            }
        }.getOrDefault("Sans")
    }

    /**
     * Trimmed-median ring sampling resists neighboring ink strokes bleeding into the erase fill color.
     */
    private fun sampleRingMedian(pixels: IntArray, w: Int, h: Int, left: Int, top: Int, right: Int, bottom: Int): Int {
        val rs = ArrayList<Int>()
        val gs = ArrayList<Int>()
        val bs = ArrayList<Int>()
        val ty = (top - 3).coerceAtLeast(0)
        val by = (bottom + 2).coerceAtMost(h - 1)
        val lx = (left - 3).coerceAtLeast(0)
        val rx = (right + 2).coerceAtMost(w - 1)
        for (x in lx..rx step maxOf(1, (rx - lx) / 24)) {
            val pt = pixels[ty * w + x]; rs.add(Color.red(pt)); gs.add(Color.green(pt)); bs.add(Color.blue(pt))
            val pb = pixels[by * w + x]; rs.add(Color.red(pb)); gs.add(Color.green(pb)); bs.add(Color.blue(pb))
        }
        for (y in ty..by step maxOf(1, (by - ty) / 16)) {
            val pl = pixels[y * w + lx]; rs.add(Color.red(pl)); gs.add(Color.green(pl)); bs.add(Color.blue(pl))
            val pr = pixels[y * w + rx]; rs.add(Color.red(pr)); gs.add(Color.green(pr)); bs.add(Color.blue(pr))
        }
        if (rs.isEmpty()) return Color.WHITE
        rs.sort(); gs.sort(); bs.sort()
        val m = rs.size / 2
        return Color.argb(255, rs[m], gs[m], bs[m])
    }

    /**
     * Formatted text renderer used by Text Editor with font style, alignment, margins,
     * line spacing, and optional page layout framing.
     */
    suspend fun replaceOrAddFormattedText(
        source: Bitmap,
        eraseRect: Rect?,
        newText: String,
        textColor: Int = Color.BLACK,
        textSizePx: Float = 42f,
        posXNorm: Float = 0.5f,
        posYNorm: Float = 0.5f,
        fontStyleName: String = "Sans",
        alignment: String = "Center",
        marginPx: Float = 24f,
        lineSpacing: Float = 1.25f,
        pageLayout: String = "Original",
    ): Bitmap = withContext(Dispatchers.Default) {
        val base0 = if (eraseRect != null) {
            eraseRegions(source, listOf(eraseRect), paddingPx = 5)
        } else {
            ensureSoftwareArgb(source)
        }
        val out = when (pageLayout) {
            "Portrait" -> fitCanvas(base0, 1080, 1440)
            "Landscape" -> fitCanvas(base0, 1440, 1080)
            "Square" -> fitCanvas(base0, 1200, 1200)
            else -> base0
        }
        if (newText.isBlank()) return@withContext out

        val canvas = Canvas(out)
        val tf = when (fontStyleName) {
            "Serif" -> android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.NORMAL)
            "Mono" -> android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.NORMAL)
            "Bold" -> android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
            "Cursive" -> android.graphics.Typeface.create("cursive", android.graphics.Typeface.NORMAL)
            else -> android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.NORMAL)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = textSizePx.coerceIn(14f, 180f)
            typeface = tf
            textAlign = when (alignment) {
                "Left" -> Paint.Align.LEFT
                "Right" -> Paint.Align.RIGHT
                else -> Paint.Align.CENTER
            }
        }
        val safeMargin = marginPx.coerceIn(0f, out.width * 0.35f)
        val maxLineW = (out.width - safeMargin * 2f).coerceAtLeast(out.width * 0.3f)
        val wrappedLines = mutableListOf<String>()
        for (rawLine in newText.split("\n")) {
            if (rawLine.isBlank() || paint.measureText(rawLine) <= maxLineW) {
                wrappedLines.add(rawLine)
            } else {
                var cur = ""
                for (word in rawLine.split(" ")) {
                    val cand = if (cur.isEmpty()) word else "$cur $word"
                    if (paint.measureText(cand) <= maxLineW) {
                        cur = cand
                    } else {
                        if (cur.isNotEmpty()) wrappedLines.add(cur)
                        cur = word
                    }
                }
                if (cur.isNotEmpty()) wrappedLines.add(cur)
            }
        }
        val lineH = paint.textSize * lineSpacing.coerceIn(0.9f, 2.5f)
        val x = (safeMargin + (out.width - safeMargin * 2f) * posXNorm.coerceIn(0f, 1f)).coerceIn(8f, out.width - 8f)
        val startY = (out.height * posYNorm).coerceIn(paint.textSize, out.height - 8f)
        wrappedLines.forEachIndexed { idx, line ->
            canvas.drawText(line, x, startY + idx * lineH, paint)
        }
        out
    }

    private fun fitCanvas(src: Bitmap, tw: Int, th: Int): Bitmap {
        val out = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        val sc = minOf(tw.toFloat() / src.width, th.toFloat() / src.height)
        val dw = src.width * sc
        val dh = src.height * sc
        val l = (tw - dw) * 0.5f
        val t = (th - dh) * 0.5f
        c.drawBitmap(src, null, android.graphics.RectF(l, t, l + dw, t + dh), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return out
    }
}
