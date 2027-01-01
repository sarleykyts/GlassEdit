package com.glassedit.app.processing.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.roundToInt

data class CutoutResult(
    val bitmap: Bitmap,
    val usedPortraitFallback: Boolean,
    val statusLabel: String,
)

/**
 * Refined BackgroundRemovalEngine:
 * - Preserves people's faces, skin, and hair with smooth feathered ML Kit selfie masks.
 * - Detects when no person is present (e.g. a stamp, logo, or signature on light paper)
 *   and switches to chroma/luminance subject extraction so non-portraits are never distorted.
 */
class BackgroundRemovalEngine(context: Context) {

    @Suppress("UNUSED_PRIVATE_PROPERTY")
    private val appContext: Context = context.applicationContext

    suspend fun removeBackground(
        source: Bitmap,
        replacementColor: Int? = null,
    ): CutoutResult = withContext(Dispatchers.Default) {
        val safeSource = if (source.config == Bitmap.Config.ARGB_8888) {
            source
        } else {
            val copy = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val hwSafe = if (source.config == Bitmap.Config.HARDWARE) {
                source.copy(Bitmap.Config.ARGB_8888, false)
            } else source
            try {
                Canvas(copy).drawBitmap(hwSafe, 0f, 0f, null)
            } finally {
                if (hwSafe !== source && !hwSafe.isRecycled) hwSafe.recycle()
            }
            copy
        }

        try {
            val (maskData, maskW, maskH) = runSelfieSegmentationMask(safeSource)
            val fgCoverage = maskData.count { it > 0.5f }.toFloat() / maskData.size.coerceAtLeast(1)

            return@withContext if (maskW > 0 && maskH > 0 && fgCoverage >= 0.06f && fgCoverage <= 0.94f) {
                val composited = compositeWithResampledMask(safeSource, maskData, maskW, maskH, replacementColor)
                CutoutResult(
                    bitmap = composited,
                    usedPortraitFallback = false,
                    statusLabel = "Cutout ready (portrait & face preserved)",
                )
            } else {
                val graphicCutout = removePaperOrUniformBackground(safeSource, replacementColor)
                CutoutResult(
                    bitmap = graphicCutout,
                    usedPortraitFallback = true,
                    statusLabel = "Cutout ready (stamp/object mode)",
                )
            }
        } finally {
            if (safeSource !== source && !safeSource.isRecycled) {
                safeSource.recycle()
            }
        }
    }

    private suspend fun runSelfieSegmentationMask(source: Bitmap): Triple<FloatArray, Int, Int> =
        suspendCancellableCoroutine { cont ->
            val options = SelfieSegmenterOptions.Builder()
                .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
                .build()
            val segmenter = Segmentation.getClient(options)
            val inputImage = InputImage.fromBitmap(source, 0)
            segmenter.process(inputImage)
                .addOnSuccessListener { mask ->
                    val mw = mask.width
                    val mh = mask.height
                    val buf = mask.buffer
                    buf.rewind()
                    val alpha = FloatArray(mw * mh)
                    for (i in alpha.indices) {
                        alpha[i] = if (buf.remaining() >= 4) buf.float.coerceIn(0f, 1f) else 0f
                    }
                    segmenter.close()
                    if (cont.isActive) cont.resume(Triple(alpha, mw, mh))
                }
                .addOnFailureListener { err ->
                    segmenter.close()
                    if (cont.isActive) cont.resumeWithException(err)
                }
                .addOnCanceledListener {
                    segmenter.close()
                    if (cont.isActive) cont.cancel()
                }
            cont.invokeOnCancellation {
                runCatching { segmenter.close() }
            }
        }

    private fun compositeWithResampledMask(
        source: Bitmap,
        mask: FloatArray,
        maskW: Int,
        maskH: Int,
        replacementColor: Int?,
    ): Bitmap {
        val w = source.width
        val h = source.height
        val srcPixels = IntArray(w * h)
        val outPixels = IntArray(w * h)
        source.getPixels(srcPixels, 0, w, 0, 0, w, h)

        val hasBg = replacementColor != null
        val bgR = replacementColor?.let { Color.red(it) } ?: 0
        val bgG = replacementColor?.let { Color.green(it) } ?: 0
        val bgB = replacementColor?.let { Color.blue(it) } ?: 0

        for (y in 0 until h) {
            val fy = (y.toFloat() / (h - 1).coerceAtLeast(1)) * (maskH - 1)
            val y0 = fy.toInt().coerceIn(0, maskH - 1)
            val y1 = (y0 + 1).coerceIn(0, maskH - 1)
            val ty = fy - y0
            val sRow = y * w
            for (x in 0 until w) {
                val fx = (x.toFloat() / (w - 1).coerceAtLeast(1)) * (maskW - 1)
                val x0 = fx.toInt().coerceIn(0, maskW - 1)
                val x1 = (x0 + 1).coerceIn(0, maskW - 1)
                val tx = fx - x0
                // Bilinear mask resampling eliminates jagged edges around faces & hair
                val top = mask[y0 * maskW + x0] * (1f - tx) + mask[y0 * maskW + x1] * tx
                val bot = mask[y1 * maskW + x0] * (1f - tx) + mask[y1 * maskW + x1] * tx
                val rawA = top * (1f - ty) + bot * ty
                val a = ((rawA - 0.18f) / 0.62f).coerceIn(0f, 1f)
                val p = srcPixels[sRow + x]
                if (!hasBg) {
                    val outA = (a * 255f).roundToInt().coerceIn(0, 255)
                    outPixels[sRow + x] = (outA shl 24) or (p and 0x00FFFFFF)
                } else {
                    val invA = 1f - a
                    val r = (Color.red(p) * a + bgR * invA).roundToInt().coerceIn(0, 255)
                    val g = (Color.green(p) * a + bgG * invA).roundToInt().coerceIn(0, 255)
                    val b = (Color.blue(p) * a + bgB * invA).roundToInt().coerceIn(0, 255)
                    outPixels[sRow + x] = Color.argb(255, r, g, b)
                }
            }
        }

        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(outPixels, 0, w, 0, 0, w, h)
        return result
    }

    /**
     * Border-sampled background removal tailored for stamps, logos, and signatures on paper.
     */
    private fun removePaperOrUniformBackground(source: Bitmap, replacementColor: Int?): Bitmap {
        val w = source.width
        val h = source.height
        val pix = IntArray(w * h)
        val out = IntArray(w * h)
        source.getPixels(pix, 0, w, 0, 0, w, h)

        val rs = ArrayList<Int>()
        val gs = ArrayList<Int>()
        val bs = ArrayList<Int>()
        val stepX = maxOf(1, w / 40)
        val stepY = maxOf(1, h / 40)
        for (x in 0 until w step stepX) {
            val pt = pix[x]; rs.add(Color.red(pt)); gs.add(Color.green(pt)); bs.add(Color.blue(pt))
            val pb = pix[(h - 1) * w + x]; rs.add(Color.red(pb)); gs.add(Color.green(pb)); bs.add(Color.blue(pb))
        }
        for (y in 0 until h step stepY) {
            val pl = pix[y * w]; rs.add(Color.red(pl)); gs.add(Color.green(pl)); bs.add(Color.blue(pl))
            val pr = pix[y * w + (w - 1)]; rs.add(Color.red(pr)); gs.add(Color.green(pr)); bs.add(Color.blue(pr))
        }
        rs.sort(); gs.sort(); bs.sort()
        val m = rs.size / 2
        val bgR0 = rs.getOrElse(m) { 255 }
        val bgG0 = gs.getOrElse(m) { 255 }
        val bgB0 = bs.getOrElse(m) { 255 }

        val hasBg = replacementColor != null
        val repR = replacementColor?.let { Color.red(it) } ?: 0
        val repG = replacementColor?.let { Color.green(it) } ?: 0
        val repB = replacementColor?.let { Color.blue(it) } ?: 0

        for (i in pix.indices) {
            val p = pix[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val dist = abs(r - bgR0) + abs(g - bgG0) + abs(b - bgB0)
            val a = ((dist - 24f) / 68f).coerceIn(0f, 1f)
            if (!hasBg) {
                val outA = (a * 255f).roundToInt().coerceIn(0, 255)
                out[i] = (outA shl 24) or (r shl 16) or (g shl 8) or b
            } else {
                val invA = 1f - a
                out[i] = Color.argb(
                    255,
                    (r * a + repR * invA).roundToInt().coerceIn(0, 255),
                    (g * a + repG * invA).roundToInt().coerceIn(0, 255),
                    (b * a + repB * invA).roundToInt().coerceIn(0, 255),
                )
            }
        }
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(out, 0, w, 0, 0, w, h)
        return result
    }
}
