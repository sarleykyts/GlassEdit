package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import com.glassedit.app.processing.cpp.CroplyNativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Single movable/rotatable/scalable image layer used by Layers & Object Editing and Stamp Editor.
 */
data class LayerObject(
    val id: String,
    val name: String,
    val bitmap: Bitmap,
    val xNorm: Float = 0.5f,
    val yNorm: Float = 0.5f,
    val scale: Float = 0.65f,
    val rotationDegrees: Float = 0f,
    val alpha: Float = 1f,
    val visible: Boolean = true,
    val locked: Boolean = false,
)

enum class StampShape(val label: String) {
    CIRCLE("Circle"),
    SQUARE("Square"),
    RECTANGLE("Rectangle"),
}

data class ExtractedStamp(
    val bitmap: Bitmap,
    val shape: StampShape,
)

object LayersRenderer {

    suspend fun composite(
        background: Bitmap?,
        layers: List<LayerObject>,
        outputWidth: Int = background?.width ?: 1280,
        outputHeight: Int = background?.height ?: 1280,
        backgroundColor: Int = Color.WHITE,
    ): Bitmap = withContext(Dispatchers.Default) {
        val w = outputWidth.coerceAtLeast(1)
        val h = outputHeight.coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (background != null) {
            canvas.drawBitmap(
                background,
                Rect(0, 0, background.width, background.height),
                RectF(0f, 0f, w.toFloat(), h.toFloat()),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
            )
        } else {
            canvas.drawColor(backgroundColor)
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for (layer in layers) {
            if (!layer.visible || layer.alpha <= 0.01f) continue
            paint.alpha = (layer.alpha * 255f).roundToInt().coerceIn(0, 255)
            val cx = layer.xNorm * w
            val cy = layer.yNorm * h
            val baseRef = minOf(w, h).toFloat()
            val bmpRatio = layer.bitmap.width.toFloat() / layer.bitmap.height.coerceAtLeast(1)
            val drawW: Float
            val drawH: Float
            if (bmpRatio >= 1f) {
                drawW = baseRef * layer.scale
                drawH = drawW / bmpRatio
            } else {
                drawH = baseRef * layer.scale
                drawW = drawH * bmpRatio
            }
            canvas.save()
            canvas.rotate(layer.rotationDegrees, cx, cy)
            canvas.drawBitmap(
                layer.bitmap,
                Rect(0, 0, layer.bitmap.width, layer.bitmap.height),
                RectF(cx - drawW * 0.5f, cy - drawH * 0.5f, cx + drawW * 0.5f, cy + drawH * 0.5f),
                paint,
            )
            canvas.restore()
        }
        out
    }

    /**
     * Converts a scanned paper stamp image into a genuinely transparent PNG stamp.
     * Samples the border paper brightness/tint adaptively and suppresses bright paper halos
     * on anti-aliased ink edges so pasted stamps blend naturally instead of looking copy-pasted.
     */
    suspend fun extractTransparentStamp(
        source: Bitmap,
        whiteThreshold: Int = 205,
    ): Bitmap = withContext(Dispatchers.Default) {
        val safe = ensureSoftwareArgb(source)
        val w = safe.width
        val h = safe.height
        val pix = IntArray(w * h)
        safe.getPixels(pix, 0, w, 0, 0, w, h)

        // Estimate background paper color from outer border pixels (top/bottom/left/right)
        var br = 0L; var bg = 0L; var bb = 0L; var bc = 0L
        val stepX = maxOf(1, w / 32)
        val stepY = maxOf(1, h / 32)
        for (x in 0 until w step stepX) {
            val pt = pix[x]; br += (pt shr 16) and 0xFF; bg += (pt shr 8) and 0xFF; bb += pt and 0xFF; bc++
            val pb = pix[(h - 1) * w + x]; br += (pb shr 16) and 0xFF; bg += (pb shr 8) and 0xFF; bb += pb and 0xFF; bc++
        }
        for (y in 0 until h step stepY) {
            val pl = pix[y * w]; br += (pl shr 16) and 0xFF; bg += (pl shr 8) and 0xFF; bb += pl and 0xFF; bc++
            val pr = pix[y * w + (w - 1)]; br += (pr shr 16) and 0xFF; bg += (pr shr 8) and 0xFF; bb += pr and 0xFF; bc++
        }
        val paperR = if (bc > 0) (br / bc).toFloat() else 250f
        val paperG = if (bc > 0) (bg / bc).toFloat() else 250f
        val paperB = if (bc > 0) (bb / bc).toFloat() else 250f
        val paperLum = (paperR * 0.30f + paperG * 0.59f + paperB * 0.11f).coerceIn(150f, 255f)

        // Combine user slider with adaptive paper luminance so warm/gray scans clean up transparently
        val adaptiveBase = minOf(whiteThreshold.toFloat(), paperLum - 18f).coerceIn(115f, 248f)
        val feather = 26f

        if (CroplyNativeBridge.isAvailable) {
            val outBmp = safe.copy(Bitmap.Config.ARGB_8888, true)
            val ok = CroplyNativeBridge.nativeExtractTransparentStampInPlace(
                outBmp,
                paperR,
                paperG,
                paperB,
                adaptiveBase,
                feather,
            )
            if (ok) return@withContext outBmp
            if (!outBmp.isRecycled) outBmp.recycle()
        }

        for (i in pix.indices) {
            val p = pix[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val maxC = maxOf(r, g, b)
            val minC = minOf(r, g, b)
            val sat = if (maxC > 0) (maxC - minC).toFloat() / maxC else 0f
            val lum = (r * 30 + g * 59 + b * 11) / 100f

            // Color distance from sampled paper tone
            val dr = r - paperR
            val dg = g - paperG
            val db = b - paperB
            val paperDist = kotlin.math.sqrt(dr * dr + dg * dg + db * db)

            // Preserve colored stamp ink even if moderately bright; remove neutral paper fully
            val effectiveLum = lum - sat * 85f
            val nearPaper = paperDist < 28f && sat < 0.14f
            val alpha = when {
                nearPaper -> 0
                effectiveLum >= adaptiveBase + feather -> 0
                effectiveLum <= adaptiveBase - feather -> 255
                else -> (((adaptiveBase + feather - effectiveLum) / (feather * 2f)) * 255f).roundToInt().coerceIn(0, 255)
            }

            if (alpha == 0) {
                pix[i] = 0
            } else if (alpha < 235) {
                // Halo suppression: un-mix white/paper fringe, then premultiply for ARGB_8888
                val afRaw = alpha / 255f
                val af = afRaw.coerceAtLeast(0.25f)
                val straightR = (((r - paperR * (1f - afRaw)) / af)).roundToInt().coerceIn(0, 255)
                val straightG = (((g - paperG * (1f - afRaw)) / af)).roundToInt().coerceIn(0, 255)
                val straightB = (((b - paperB * (1f - afRaw)) / af)).roundToInt().coerceIn(0, 255)
                val outR = (straightR * afRaw).roundToInt().coerceIn(0, alpha)
                val outG = (straightG * afRaw).roundToInt().coerceIn(0, alpha)
                val outB = (straightB * afRaw).roundToInt().coerceIn(0, alpha)
                pix[i] = (alpha shl 24) or (outR shl 16) or (outG shl 8) or outB
            } else {
                pix[i] = (alpha shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Automatically locates the ink-dense stamp region inside a document image.
     * Pass 1 detects colored stamps (blue, red, purple, green ink).
     * Pass 2 falls back to high-density dark/black/gray ink regions when no colored stamp is present.
     */
    suspend fun autoDetectAndExtractStamp(
        source: Bitmap,
        whiteThreshold: Int = 205,
    ): ExtractedStamp? = withContext(Dispatchers.Default) {
        val safe = ensureSoftwareArgb(source)
        val w = safe.width
        val h = safe.height
        val step = (maxOf(w, h) / 240).coerceAtLeast(1)
        val gw = (w / step).coerceAtLeast(1)
        val gh = (h / step).coerceAtLeast(1)
        val pix = IntArray(w * h)
        safe.getPixels(pix, 0, w, 0, 0, w, h)

        var minX = w; var minY = h; var maxX = 0; var maxY = 0
        var hits = 0

        // Pass 1: strongly colored stamp ink (blue, red, purple, green ink stamps)
        for (y in 0 until h step step) {
            val row = y * w
            for (x in 0 until w step step) {
                val p = pix[row + x]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val maxC = maxOf(r, g, b)
                val minC = minOf(r, g, b)
                val sat = if (maxC > 0) (maxC - minC).toFloat() / maxC else 0f
                val lum = (r * 30 + g * 59 + b * 11) / 100
                if (sat > 0.22f && lum < 230) {
                    hits++
                    if (x < minX) minX = x
                    if (y < minY) minY = y
                    if (x > maxX) maxX = x
                    if (y > maxY) maxY = y
                }
            }
        }

        // Pass 2: black/dark-gray ink stamp fallback (use inner 6%-94% region to avoid page scan borders)
        val minRequiredHits = (gw * gh * 0.004f).toInt().coerceAtLeast(12)
        if (hits < minRequiredHits || maxX <= minX || maxY <= minY) {
            minX = w; minY = h; maxX = 0; maxY = 0; hits = 0
            val bx0 = (w * 0.04f).toInt()
            val by0 = (h * 0.04f).toInt()
            val bx1 = (w * 0.96f).toInt()
            val by1 = (h * 0.96f).toInt()
            for (y in by0 until by1 step step) {
                val row = y * w
                for (x in bx0 until bx1 step step) {
                    val p = pix[row + x]
                    val r = (p shr 16) and 0xFF
                    val g = (p shr 8) and 0xFF
                    val b = p and 0xFF
                    val lum = (r * 30 + g * 59 + b * 11) / 100
                    if (lum < 145) {
                        hits++
                        if (x < minX) minX = x
                        if (y < minY) minY = y
                        if (x > maxX) maxX = x
                        if (y > maxY) maxY = y
                    }
                }
            }
        }

        if (hits < minRequiredHits || maxX <= minX || maxY <= minY) {
            return@withContext null
        }

        val padX = ((maxX - minX) * 0.06f).roundToInt().coerceAtLeast(8)
        val padY = ((maxY - minY) * 0.06f).roundToInt().coerceAtLeast(8)
        val l = (minX - padX).coerceIn(0, w - 1)
        val t = (minY - padY).coerceIn(0, h - 1)
        val r = (maxX + padX).coerceIn(l + 10, w)
        val b = (maxY + padY).coerceIn(t + 10, h)
        val cropW = r - l
        val cropH = b - t

        // Reject if it spans practically the entire image (>92% both axes)
        if (cropW > w * 0.92f && cropH > h * 0.92f) return@withContext null

        val ratio = cropW.toFloat() / cropH.toFloat()
        val shape = when {
            ratio in 0.80f..1.25f -> StampShape.CIRCLE
            ratio in 0.72f..1.38f -> StampShape.SQUARE
            else -> StampShape.RECTANGLE
        }

        val sub = Bitmap.createBitmap(safe, l, t, cropW, cropH)
        val transparent = extractTransparentStamp(sub, whiteThreshold)
        val shaped = applyShapeMask(transparent, shape)
        sub.recycle()
        if (shaped !== transparent) transparent.recycle()
        ExtractedStamp(shaped, shape)
    }

    /**
     * Extracts a stamp from the user's freehand lasso outline, recognizes its shape
     * (CIRCLE, SQUARE, or RECTANGLE) from circularity & aspect ratio, crops to that exact
     * shape, and removes the paper background cleanly.
     */
    suspend fun extractStampFromLasso(
        source: Bitmap,
        pointsNorm: List<Pair<Float, Float>>,
        whiteThreshold: Int = 205,
    ): ExtractedStamp? = withContext(Dispatchers.Default) {
        if (pointsNorm.size < 4) return@withContext null
        val safe = ensureSoftwareArgb(source)
        val w = safe.width
        val h = safe.height

        var minNx = 1f; var minNy = 1f; var maxNx = 0f; var maxNy = 0f
        var perimeter = 0f
        for (i in pointsNorm.indices) {
            val (px, py) = pointsNorm[i]
            if (px < minNx) minNx = px
            if (py < minNy) minNy = py
            if (px > maxNx) maxNx = px
            if (py > maxNy) maxNy = py
            val (nx, ny) = pointsNorm[(i + 1) % pointsNorm.size]
            perimeter += hypot((nx - px) * w, (ny - py) * h)
        }

        var area2 = 0f
        for (i in pointsNorm.indices) {
            val (x1, y1) = pointsNorm[i]
            val (x2, y2) = pointsNorm[(i + 1) % pointsNorm.size]
            area2 += (x1 * w) * (y2 * h) - (x2 * w) * (y1 * h)
        }
        val area = abs(area2) * 0.5f

        val l = (minNx.coerceIn(0f, 0.98f) * w).roundToInt()
        val t = (minNy.coerceIn(0f, 0.98f) * h).roundToInt()
        val r = (maxNx.coerceIn(minNx + 0.02f, 1f) * w).roundToInt().coerceIn(l + 8, w)
        val b = (maxNy.coerceIn(minNy + 0.02f, 1f) * h).roundToInt().coerceIn(t + 8, h)
        val cropW = r - l
        val cropH = b - t

        val aspect = cropW.toFloat() / cropH.toFloat()
        val circularity = if (perimeter > 1f) (4f * PI.toFloat() * area) / (perimeter * perimeter) else 0f
        val shape = when {
            aspect in 0.78f..1.28f && circularity >= 0.72f -> StampShape.CIRCLE
            aspect in 0.80f..1.25f -> StampShape.SQUARE
            else -> StampShape.RECTANGLE
        }

        val sub = Bitmap.createBitmap(safe, l, t, cropW, cropH)
        val transparent = extractTransparentStamp(sub, whiteThreshold)
        val shaped = applyShapeMask(transparent, shape)
        sub.recycle()
        if (shaped !== transparent) transparent.recycle()
        ExtractedStamp(shaped, shape)
    }

    private fun applyShapeMask(src: Bitmap, shape: StampShape): Bitmap {
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(out)
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        val path = Path()
        when (shape) {
            StampShape.CIRCLE -> {
                val r = minOf(w, h) * 0.5f
                path.addCircle(w * 0.5f, h * 0.5f, r, Path.Direction.CW)
            }
            StampShape.SQUARE -> {
                val side = minOf(w, h).toFloat()
                val ox = (w - side) * 0.5f
                val oy = (h - side) * 0.5f
                val rr = side * 0.04f
                path.addRoundRect(RectF(ox, oy, ox + side, oy + side), rr, rr, Path.Direction.CW)
            }
            StampShape.RECTANGLE -> {
                val rr = minOf(w, h) * 0.03f
                path.addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), rr, rr, Path.Direction.CW)
            }
        }
        canvas.drawPath(path, maskPaint)
        val xfer = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        }
        canvas.drawBitmap(src, 0f, 0f, xfer)
        return out
    }

    private fun ensureSoftwareArgb(source: Bitmap): Bitmap {
        return if (source.config == Bitmap.Config.ARGB_8888) {
            source
        } else {
            val tmp = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val s = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
            Canvas(tmp).drawBitmap(s, 0f, 0f, null)
            tmp
        }
    }
}
