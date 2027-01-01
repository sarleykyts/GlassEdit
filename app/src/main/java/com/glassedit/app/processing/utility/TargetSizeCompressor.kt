package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

data class TargetCompressResult(
    val bytes: ByteArray,
    val finalQuality: Int,
    val finalWidth: Int,
    val finalHeight: Int,
    val hitTarget: Boolean,
)

/**
 * Binary-search JPEG/WebP compressor that automatically fits an image under a target byte budget
 * (e.g., 100 KB, 200 KB, 500 KB, 1 MB, 2 MB for government portals & visa uploads).
 */
object TargetSizeCompressor {

    suspend fun compressToTargetBytes(
        source: Bitmap,
        targetMaxBytes: Long,
        useWebp: Boolean = false,
    ): TargetCompressResult = withContext(Dispatchers.Default) {
        val budget = targetMaxBytes.coerceAtLeast(16_384L)
        val fmt = if (useWebp) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY
            else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
        } else {
            Bitmap.CompressFormat.JPEG
        }

        val base = if (source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else source

        var bestBytes = ByteArray(0)
        var bestQ = 80
        var curW = base.width
        var curH = base.height
        var scale = 1.0f

        try {
            for (attempt in 0 until 6) {
                coroutineContext.ensureActive()
                val minW = minOf(120, base.width).coerceAtLeast(1)
                val minH = minOf(120, base.height).coerceAtLeast(1)
                val scaledW = (base.width * scale).toInt().coerceAtLeast(minW)
                val scaledH = (base.height * scale).toInt().coerceAtLeast(minH)
                val candidate = if (scale >= 0.999f) base else Bitmap.createScaledBitmap(base, scaledW, scaledH, true)
                try {
                    var lo = 12
                    var hi = 95
                    var fitBytes: ByteArray? = null
                    var fitQ = lo
                    while (lo <= hi) {
                        coroutineContext.ensureActive()
                        val mid = (lo + hi) / 2
                        val baos = ByteArrayOutputStream()
                        candidate.compress(fmt, mid, baos)
                        val bytes = baos.toByteArray()
                        if (bytes.size <= budget) {
                            fitBytes = bytes
                            fitQ = mid
                            lo = mid + 1
                        } else {
                            hi = mid - 1
                        }
                    }
                    if (fitBytes != null) {
                        return@withContext TargetCompressResult(
                            bytes = fitBytes,
                            finalQuality = fitQ,
                            finalWidth = candidate.width,
                            finalHeight = candidate.height,
                            hitTarget = true,
                        )
                    }
                    // Save smallest attempt as fallback
                    val baos = ByteArrayOutputStream()
                    candidate.compress(fmt, 12, baos)
                    bestBytes = baos.toByteArray()
                    bestQ = 12
                    curW = candidate.width
                    curH = candidate.height
                } finally {
                    if (candidate !== base && !candidate.isRecycled) candidate.recycle()
                }
                scale *= 0.78f
            }
        } finally {
            if (base !== source && !base.isRecycled) base.recycle()
        }

        TargetCompressResult(
            bytes = bestBytes,
            finalQuality = bestQ,
            finalWidth = curW,
            finalHeight = curH,
            hitTarget = bestBytes.size <= budget,
        )
    }
}
