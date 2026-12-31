package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import com.glassedit.domain.model.PaletteColor
import com.glassedit.domain.usecase.PaletteExtractorCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Android wrapper around pure-Kotlin k-means PaletteExtractorCore.
 * Downsamples to 100x100 on Dispatchers.Default (< 50 ms).
 */
object PaletteExtractor {

    suspend fun extract(bitmap: Bitmap, k: Int = 6): List<PaletteColor> = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return@withContext emptyList()
        }
        val safeSrc = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }
        val sample = Bitmap.createScaledBitmap(safeSrc, 100, 100, true)
        try {
            val pixels = IntArray(100 * 100)
            sample.getPixels(pixels, 0, 100, 0, 0, 100, 100)
            PaletteExtractorCore.extract(argbPixels = pixels, k = k, iterations = 10)
        } finally {
            if (sample !== safeSrc && sample !== bitmap && !sample.isRecycled) sample.recycle()
            if (safeSrc !== bitmap && !safeSrc.isRecycled) safeSrc.recycle()
        }
    }
}
