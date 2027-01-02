package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class CloneStampOp(
    val srcXNorm: Float,
    val srcYNorm: Float,
    val dstXNorm: Float,
    val dstYNorm: Float,
    val radiusNorm: Float = 0.055f,
    val softness: Float = 0.65f,
)

enum class AnnotationKind(val label: String) {
    ARROW("Arrow"),
    RECT("Rectangle"),
    CIRCLE("Circle"),
    BADGE("Step Badge"),
}

data class CalloutAnnotation(
    val kind: AnnotationKind,
    val x1Norm: Float,
    val y1Norm: Float,
    val x2Norm: Float,
    val y2Norm: Float,
    val colorArgb: Int = Color.rgb(220, 38, 38),
    val strokePx: Float = 6f,
    val badgeNumber: Int = 1,
)

enum class FrameStyle(val label: String) {
    POLAROID("Polaroid"),
    CLASSIC_WHITE("Gallery White"),
    DARK_MAT("Dark Mat"),
    SOFT_SHADOW("Shadow Card"),
}

/**
 * Pure offline creative editing engines:
 * - Healing Brush & Clone Stamp
 * - RGB Curves & Split-Tone Editor
 * - Auto-Trim Solid Borders
 * - Callout & Markup Annotator
 * - Frame & Polaroid Studio
 * - Meme & Caption Bar Maker
 */
object CreativeStudioProcessors {

    // #9 Healing Brush & Clone Stamp
    suspend fun applyCloneStamp(
        source: Bitmap,
        ops: List<CloneStampOp>,
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = copyMutable(source)
        if (ops.isEmpty()) return@withContext out
        val w = out.width
        val h = out.height
        val minDim = minOf(w, h).toFloat()

        val srcPixels = IntArray(w * h)
        out.getPixels(srcPixels, 0, w, 0, 0, w, h)
        val dstPixels = srcPixels.clone()

        for (op in ops) {
            val sx = (op.srcXNorm.coerceIn(0f, 1f) * w).toInt()
            val sy = (op.srcYNorm.coerceIn(0f, 1f) * h).toInt()
            val dx = (op.dstXNorm.coerceIn(0f, 1f) * w).toInt()
            val dy = (op.dstYNorm.coerceIn(0f, 1f) * h).toInt()
            val r = (op.radiusNorm.coerceIn(0.01f, 0.25f) * minDim).toInt().coerceAtLeast(4)
            val rF = r.toFloat()
            val soft = op.softness.coerceIn(0.1f, 1f)

            for (oy in -r..r) {
                val py = dy + oy
                val qy = sy + oy
                if (py !in 0 until h || qy !in 0 until h) continue
                for (ox in -r..r) {
                    val px = dx + ox
                    val qx = sx + ox
                    if (px !in 0 until w || qx !in 0 until w) continue
                    val dist = hypot(ox.toFloat(), oy.toFloat())
                    if (dist > rF) continue
                    val t = (dist / rF)
                    val blend = if (t < 1f - soft) 1f else ((1f - t) / soft).coerceIn(0f, 1f)
                    val sp = srcPixels[qy * w + qx]
                    val dp = dstPixels[py * w + px]
                    val nr = (Color.red(dp) * (1f - blend) + Color.red(sp) * blend).toInt()
                    val ng = (Color.green(dp) * (1f - blend) + Color.green(sp) * blend).toInt()
                    val nb = (Color.blue(dp) * (1f - blend) + Color.blue(sp) * blend).toInt()
                    dstPixels[py * w + px] = Color.rgb(nr, ng, nb)
                }
            }
        }
        out.setPixels(dstPixels, 0, w, 0, 0, w, h)
        out
    }

    // #10 RGB Curves & Split-Tone Editor
    suspend fun applyRgbCurvesAndSplitTone(
        source: Bitmap,
        redGain: Float = 1f,
        greenGain: Float = 1f,
        blueGain: Float = 1f,
        midGamma: Float = 1f,
        shadowTintArgb: Int = Color.TRANSPARENT,
        shadowStrength: Float = 0f,
        highlightTintArgb: Int = Color.TRANSPARENT,
        highlightStrength: Float = 0f,
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = copyMutable(source)
        val w = out.width
        val h = out.height
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)

        val invGamma = (1f / midGamma.coerceIn(0.4f, 2.5f))
        val sStr = shadowStrength.coerceIn(0f, 0.7f)
        val hStr = highlightStrength.coerceIn(0f, 0.7f)
        val sr = Color.red(shadowTintArgb)
        val sg = Color.green(shadowTintArgb)
        val sb = Color.blue(shadowTintArgb)
        val hr = Color.red(highlightTintArgb)
        val hg = Color.green(highlightTintArgb)
        val hb = Color.blue(highlightTintArgb)

        val rLut = IntArray(256)
        val gLut = IntArray(256)
        val bLut = IntArray(256)
        for (v in 0..255) {
            val base = Math.pow((v / 255.0), invGamma.toDouble()).toFloat() * 255f
            rLut[v] = (base * redGain.coerceIn(0.5f, 1.6f)).coerceIn(0f, 255f).toInt()
            gLut[v] = (base * greenGain.coerceIn(0.5f, 1.6f)).coerceIn(0f, 255f).toInt()
            bLut[v] = (base * blueGain.coerceIn(0.5f, 1.6f)).coerceIn(0f, 255f).toInt()
        }

        for (i in pixels.indices) {
            val p = pixels[i]
            var r = rLut[Color.red(p)].toFloat()
            var g = gLut[Color.green(p)].toFloat()
            var b = bLut[Color.blue(p)].toFloat()
            val lum = (r * 0.299f + g * 0.587f + b * 0.114f) / 255f
            if (sStr > 0.005f) {
                val sw = (1f - lum).coerceIn(0f, 1f) * sStr
                r = r * (1f - sw) + sr * sw
                g = g * (1f - sw) + sg * sw
                b = b * (1f - sw) + sb * sw
            }
            if (hStr > 0.005f) {
                val hw = lum.coerceIn(0f, 1f) * hStr
                r = r * (1f - hw) + hr * hw
                g = g * (1f - hw) + hg * hw
                b = b * (1f - hw) + hb * hw
            }
            pixels[i] = Color.argb(Color.alpha(p), r.toInt().coerceIn(0, 255), g.toInt().coerceIn(0, 255), b.toInt().coerceIn(0, 255))
        }
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        out
    }

    // #11 Auto-Trim Solid Borders
    suspend fun autoTrimSolidBorders(
        source: Bitmap,
        tolerance: Int = 28,
        paddingPx: Int = 4,
    ): Bitmap = withContext(Dispatchers.Default) {
        if (source.isRecycled || source.width < 12 || source.height < 12) return@withContext source
        val safe = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
        try {
            val w = safe.width
            val h = safe.height
            val ref = safe.getPixel(0, 0)
            val rr = Color.red(ref)
            val rg = Color.green(ref)
            val rb = Color.blue(ref)
            val tol = tolerance.coerceIn(4, 90)

            fun matchesBg(c: Int): Boolean =
                abs(Color.red(c) - rr) <= tol &&
                    abs(Color.green(c) - rg) <= tol &&
                    abs(Color.blue(c) - rb) <= tol

            var top = 0
            while (top < h / 2) {
                var solid = true
                var x = 0
                while (x < w) {
                    if (!matchesBg(safe.getPixel(x, top))) { solid = false; break }
                    x += maxOf(1, w / 80)
                }
                if (!solid) break
                top++
            }
            var bottom = h - 1
            while (bottom > top + 8) {
                var solid = true
                var x = 0
                while (x < w) {
                    if (!matchesBg(safe.getPixel(x, bottom))) { solid = false; break }
                    x += maxOf(1, w / 80)
                }
                if (!solid) break
                bottom--
            }
            var left = 0
            while (left < w / 2) {
                var solid = true
                var y = top
                while (y <= bottom) {
                    if (!matchesBg(safe.getPixel(left, y))) { solid = false; break }
                    y += maxOf(1, h / 80)
                }
                if (!solid) break
                left++
            }
            var right = w - 1
            while (right > left + 8) {
                var solid = true
                var y = top
                while (y <= bottom) {
                    if (!matchesBg(safe.getPixel(right, y))) { solid = false; break }
                    y += maxOf(1, h / 80)
                }
                if (!solid) break
                right--
            }

            val fl = (left - paddingPx).coerceAtLeast(0)
            val ft = (top - paddingPx).coerceAtLeast(0)
            val fr = (right + paddingPx).coerceAtMost(w - 1)
            val fb = (bottom + paddingPx).coerceAtMost(h - 1)
            val cw = (fr - fl + 1).coerceAtLeast(8)
            val ch = (fb - ft + 1).coerceAtLeast(8)
            Bitmap.createBitmap(safe, fl, ft, cw, ch)
        } finally {
            if (safe !== source && !safe.isRecycled) safe.recycle()
        }
    }

    // #12 Callout & Markup Annotator
    suspend fun renderAnnotations(
        source: Bitmap,
        annotations: List<CalloutAnnotation>,
    ): Bitmap = withContext(Dispatchers.Default) {
        val out = copyMutable(source)
        if (annotations.isEmpty()) return@withContext out
        val canvas = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()
        val minDim = minOf(w, h)

        for (ann in annotations) {
            val x1 = ann.x1Norm * w
            val y1 = ann.y1Norm * h
            val x2 = ann.x2Norm * w
            val y2 = ann.y2Norm * h
            val sw = (ann.strokePx / 1000f * minDim).coerceAtLeast(3f)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ann.colorArgb
                style = Paint.Style.STROKE
                strokeWidth = sw
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            when (ann.kind) {
                AnnotationKind.ARROW -> {
                    canvas.drawLine(x1, y1, x2, y2, paint)
                    val angle = atan2(y2 - y1, x2 - x1)
                    val headLen = (sw * 4.5f).coerceAtLeast(18f)
                    val p = Path().apply {
                        moveTo(x2, y2)
                        lineTo(x2 - headLen * cos(angle - 0.5).toFloat(), y2 - headLen * sin(angle - 0.5).toFloat())
                        lineTo(x2 - headLen * cos(angle + 0.5).toFloat(), y2 - headLen * sin(angle + 0.5).toFloat())
                        close()
                    }
                    paint.style = Paint.Style.FILL
                    canvas.drawPath(p, paint)
                }
                AnnotationKind.RECT -> {
                    canvas.drawRoundRect(
                        RectF(minOf(x1, x2), minOf(y1, y2), maxOf(x1, x2), maxOf(y1, y2)),
                        sw * 2f, sw * 2f, paint
                    )
                }
                AnnotationKind.CIRCLE -> {
                    canvas.drawOval(RectF(minOf(x1, x2), minOf(y1, y2), maxOf(x1, x2), maxOf(y1, y2)), paint)
                }
                AnnotationKind.BADGE -> {
                    val r = (minDim * 0.045f).coerceIn(18f, 70f)
                    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ann.colorArgb }
                    val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = (r * 0.12f).coerceAtLeast(2f)
                        color = Color.WHITE
                    }
                    canvas.drawCircle(x1, y1, r, fill)
                    canvas.drawCircle(x1, y1, r, ring)
                    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.WHITE
                        textSize = r * 1.15f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        textAlign = Paint.Align.CENTER
                    }
                    val ty = y1 - (tp.ascent() + tp.descent()) * 0.5f
                    canvas.drawText(ann.badgeNumber.toString(), x1, ty, tp)
                }
            }
        }
        out
    }

    // #13 Frame & Polaroid Studio
    suspend fun applyFrameOrPolaroid(
        source: Bitmap,
        style: FrameStyle = FrameStyle.POLAROID,
        borderPercent: Float = 0.07f,
        caption: String = "",
    ): Bitmap = withContext(Dispatchers.Default) {
        val safe = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
        try {
            val w = safe.width
            val h = safe.height
            val pad = (minOf(w, h) * borderPercent.coerceIn(0.02f, 0.22f)).toInt().coerceAtLeast(12)
            val bottomExtra = if (style == FrameStyle.POLAROID) (pad * 2.4f).toInt() else pad
            val outW = w + pad * 2
            val outH = h + pad + bottomExtra
            val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val bgColor = when (style) {
                FrameStyle.POLAROID -> Color.rgb(252, 250, 246)
                FrameStyle.CLASSIC_WHITE -> Color.WHITE
                FrameStyle.DARK_MAT -> Color.rgb(18, 20, 26)
                FrameStyle.SOFT_SHADOW -> Color.rgb(238, 242, 246)
            }
            canvas.drawColor(bgColor)

            if (style == FrameStyle.SOFT_SHADOW) {
                val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(55, 0, 0, 0)
                }
                canvas.drawRoundRect(
                    RectF(pad + 6f, pad + 10f, (pad + w + 6).toFloat(), (pad + h + 10).toFloat()),
                    18f, 18f, shadowPaint
                )
            }
            canvas.drawBitmap(safe, pad.toFloat(), pad.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

            if (caption.isNotBlank()) {
                val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (style == FrameStyle.DARK_MAT) Color.WHITE else Color.rgb(30, 41, 59)
                    textSize = (bottomExtra * 0.36f).coerceIn(18f, 76f)
                    typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
                    textAlign = Paint.Align.CENTER
                }
                val cy = pad + h + bottomExtra * 0.54f - (tp.ascent() + tp.descent()) * 0.5f
                canvas.drawText(caption.trim(), outW * 0.5f, cy, tp)
            }
            out
        } finally {
            if (safe !== source && !safe.isRecycled) safe.recycle()
        }
    }

    // #14 Meme & Caption Bar Maker
    suspend fun applyMemeCaption(
        source: Bitmap,
        topText: String,
        bottomText: String,
        barMode: Boolean = true,
        barBgArgb: Int = Color.WHITE,
        textArgb: Int = Color.BLACK,
        fontScale: Float = 1.0f,
    ): Bitmap = withContext(Dispatchers.Default) {
        val safe = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
        try {
            val w = safe.width
            val h = safe.height
            val baseSize = (minOf(w, h) * 0.068f * fontScale.coerceIn(0.5f, 2.2f)).coerceIn(20f, 140f)
            val topBarH = if (barMode && topText.isNotBlank()) (baseSize * 1.9f).toInt() else 0
            val botBarH = if (barMode && bottomText.isNotBlank()) (baseSize * 1.9f).toInt() else 0
            val out = Bitmap.createBitmap(w, h + topBarH + botBarH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            if (barMode) {
                canvas.drawColor(barBgArgb)
            } else {
                // Classic Overlay keeps a fully transparent background so overlaid text floats cleanly
                canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            }
            canvas.drawBitmap(safe, 0f, topBarH.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

            val isDarkOverlayText = !barMode && (
                (Color.red(textArgb) * 0.299 + Color.green(textArgb) * 0.587 + Color.blue(textArgb) * 0.114) < 128.0
            )
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textArgb
                textSize = baseSize
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val stroke = Paint(fill).apply {
                style = Paint.Style.STROKE
                strokeWidth = (baseSize * 0.14f).coerceAtLeast(3f)
                color = if (isDarkOverlayText) Color.WHITE else Color.BLACK
            }

            fun drawFitted(text: String, cy: Float) {
                if (text.isBlank()) return
                var sz = baseSize
                fill.textSize = sz
                stroke.textSize = sz
                val maxW = w * 0.92f
                while (fill.measureText(text) > maxW && sz > 16f) {
                    sz -= 2f
                    fill.textSize = sz
                    stroke.textSize = sz
                }
                val baseline = cy - (fill.ascent() + fill.descent()) * 0.5f
                if (!barMode) canvas.drawText(text, w * 0.5f, baseline, stroke)
                canvas.drawText(text, w * 0.5f, baseline, fill)
            }

            if (topText.isNotBlank()) {
                val cy = if (barMode) topBarH * 0.5f else baseSize * 0.95f
                drawFitted(topText.trim(), cy)
            }
            if (bottomText.isNotBlank()) {
                val cy = if (barMode) topBarH + h + botBarH * 0.5f else topBarH + h - baseSize * 0.65f
                drawFitted(bottomText.trim(), cy)
            }
            out
        } finally {
            if (safe !== source && !safe.isRecycled) safe.recycle()
        }
    }

    private fun copyMutable(source: Bitmap): Bitmap {
        return if (source.config == Bitmap.Config.ARGB_8888 && source.isMutable) {
            source.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val safe = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
            try {
                Canvas(out).drawBitmap(safe, 0f, 0f, null)
            } finally {
                if (safe !== source && !safe.isRecycled) safe.recycle()
            }
            out
        }
    }
}
