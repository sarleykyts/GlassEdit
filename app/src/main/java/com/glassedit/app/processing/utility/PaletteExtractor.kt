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
        val sample = Bitmap.createScaledBitmap(bitmap, 100, 100, true)
        val pixels = IntArray(100 * 100)
        sample.getPixels(pixels, 0, 100, 0, 0, 100, 100)
        PaletteExtractorCore.extract(argbPixels = pixels, k = k, iterations = 10)
    }
}
