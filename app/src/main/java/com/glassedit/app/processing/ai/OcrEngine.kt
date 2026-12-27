package com.glassedit.app.processing.ai

import android.graphics.Bitmap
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
 * Offline OCR engine using bundled com.google.mlkit:text-recognition:16.0.1 (Latin only).
 * Captures both block-level and word/element-level bounding boxes for exact keyword highlighting
 * and interactive Text Editor replacement.
 */
class OcrEngine {

    private val recognizer: TextRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognize(bitmap: Bitmap): OcrResult = suspendCancellableCoroutine { cont ->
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
                cont.resume(OcrResult(fullText = visionText.text, blocks = blocks))
            }
            .addOnFailureListener { error ->
                cont.resumeWithException(error)
            }
    }

    fun close() {
        recognizer.close()
    }
}
