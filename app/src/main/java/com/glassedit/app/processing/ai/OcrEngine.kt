package com.glassedit.app.processing.ai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class OcrElementResult(
    val text: String,
    val boundingBox: Rect?,
)

data class OcrBlockResult(
    val text: String,
    val boundingBox: Rect?,
    val elements: List<OcrElementResult> = emptyList(),
)

data class OcrResult(
    val fullText: String,
    val blocks: List<OcrBlockResult>,
)

/**
 * Offline OCR engine using bundled ML Kit Latin Text Recognition.
 * Runs a fast direct pass first; if low-res or sparse results, runs an upscaled
 * contrast-enhanced retry pass and maps bounding boxes back to original coordinates.
 */
class OcrEngine {

    private val recognizer: TextRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognize(bitmap: Bitmap): OcrResult {
        val safe = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else bitmap
        try {
            val first = runOnce(safe)
            val shouldRetry = first.fullText.isBlank() || (maxOf(safe.width, safe.height) < 1200 && first.blocks.size < 2)
            if (!shouldRetry) return first

            val scale = if (maxOf(safe.width, safe.height) < 1200) 1.75f else 1.0f
            val enhanced = buildEnhancedCopy(safe, scale)
            return try {
                val second = runOnce(enhanced)
                if (second.fullText.length > first.fullText.length) {
                    val invX = safe.width.toFloat() / enhanced.width.coerceAtLeast(1)
                    val invY = safe.height.toFloat() / enhanced.height.coerceAtLeast(1)
                    scaleResultBack(second, invX, invY)
                } else {
                    first
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                first
            } finally {
                if (enhanced !== safe && !enhanced.isRecycled) enhanced.recycle()
            }
        } finally {
            if (safe !== bitmap && !safe.isRecycled) safe.recycle()
        }
    }

    private suspend fun runOnce(bitmap: Bitmap): OcrResult = suspendCancellableCoroutine { cont ->
        val image = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                val blocks = visionText.textBlocks.map { block ->
                    val wordElements = block.lines.flatMap { line ->
                        line.elements.map { el ->
                            OcrElementResult(text = el.text, boundingBox = el.boundingBox)
                        }
                    }
                    OcrBlockResult(
                        text = block.text,
                        boundingBox = block.boundingBox,
                        elements = wordElements,
                    )
                }
                if (cont.isActive) cont.resume(OcrResult(fullText = visionText.text, blocks = blocks))
            }
            .addOnFailureListener { error ->
                if (cont.isActive) cont.resumeWithException(error)
            }
            .addOnCanceledListener {
                if (cont.isActive) cont.cancel()
            }
    }

    private fun buildEnhancedCopy(src: Bitmap, scale: Float): Bitmap {
        val maxDim = 2600
        val longest = maxOf(src.width, src.height).coerceAtLeast(1)
        val safeScale = if (longest > maxDim) {
            maxDim.toFloat() / longest
        } else {
            scale.coerceAtMost(maxDim.toFloat() / longest)
        }
        val tw = (src.width * safeScale).toInt().coerceIn(1, maxDim)
        val th = (src.height * safeScale).toInt().coerceIn(1, maxDim)
        val out = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val cm = ColorMatrix(
            floatArrayOf(
                1.28f, 0f, 0f, 0f, -24f,
                0f, 1.28f, 0f, 0f, -24f,
                0f, 0f, 1.28f, 0f, -24f,
                0f, 0f, 0f, 1f, 0f,
            )
        )
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        c.drawBitmap(src, null, android.graphics.RectF(0f, 0f, tw.toFloat(), th.toFloat()), p)
        return out
    }

    private fun scaleResultBack(res: OcrResult, invScaleX: Float, invScaleY: Float): OcrResult {
        if (kotlin.math.abs(invScaleX - 1f) < 0.005f && kotlin.math.abs(invScaleY - 1f) < 0.005f) return res
        fun sRect(r: Rect?): Rect? = r?.let {
            Rect(
                (it.left * invScaleX).toInt(),
                (it.top * invScaleY).toInt(),
                (it.right * invScaleX).toInt(),
                (it.bottom * invScaleY).toInt(),
            )
        }
        return OcrResult(
            fullText = res.fullText,
            blocks = res.blocks.map { b ->
                b.copy(
                    boundingBox = sRect(b.boundingBox),
                    elements = b.elements.map { e -> e.copy(boundingBox = sRect(e.boundingBox)) },
                )
            },
        )
    }

    fun close() {
        recognizer.close()
    }
}
