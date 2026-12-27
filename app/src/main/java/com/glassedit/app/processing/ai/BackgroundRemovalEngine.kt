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

data class CutoutResult(
    val bitmap: Bitmap,
    val usedPortraitFallback: Boolean,
    val statusLabel: String,
)

/**
 * Fixed BackgroundRemovalEngine:
 * - Resamples the ML Kit segmentation mask properly from (maskW x maskH) to (srcW x srcH)
 *   so cutouts are pixel-accurate on every image resolution.
 * - Uses soft edge feathering and ensures software ARGB_8888 bitmaps.
 */
class BackgroundRemovalEngine(private val context: Context) {

    suspend fun removeBackground(
        source: Bitmap,
        replacementColor: Int? = null,
    ): CutoutResult = withContext(Dispatchers.Default) {
        val safeSource = if (source.config == Bitmap.Config.ARGB_8888) {
            source
        } else {
            val copy = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            Canvas(copy).drawBitmap(source.copy(Bitmap.Config.ARGB_8888, false), 0f, 0f, null)
            copy
        }

        val (maskData, maskW, maskH) = runSelfieSegmentationMask(safeSource)
        val composited = compositeWithResampledMask(safeSource, maskData, maskW, maskH, replacementColor)
        CutoutResult(
            bitmap = composited,
            usedPortraitFallback = true,
            statusLabel = "Cutout ready (portrait mode)",
        )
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
                    cont.resume(Triple(alpha, mw, mh))
                }
                .addOnFailureListener { err ->
                    segmenter.close()
                    cont.resumeWithException(err)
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
            val my = ((y.toFloat() / h) * (maskH - 1)).toInt().coerceIn(0, maskH - 1)
            val mRow = my * maskW
            val sRow = y * w
            for (x in 0 until w) {
                val mx = ((x.toFloat() / w) * (maskW - 1)).toInt().coerceIn(0, maskW - 1)
                val rawA = mask[mRow + mx]
                // Smooth threshold ramp for cleaner hair/shoulder edges
                val a = ((rawA - 0.15f) / 0.7f).coerceIn(0f, 1f)
                val p = srcPixels[sRow + x]
                if (!hasBg) {
                    val outA = (a * 255f).toInt().coerceIn(0, 255)
                    outPixels[sRow + x] = (outA shl 24) or (p and 0x00FFFFFF)
                } else {
                    val invA = 1f - a
                    val r = (Color.red(p) * a + bgR * invA).toInt().coerceIn(0, 255)
                    val g = (Color.green(p) * a + bgG * invA).toInt().coerceIn(0, 255)
                    val b = (Color.blue(p) * a + bgB * invA).toInt().coerceIn(0, 255)
                    outPixels[sRow + x] = Color.argb(255, r, g, b)
                }
            }
        }

        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(outPixels, 0, w, 0, 0, w, h)
        return result
    }
}
