package com.glassedit.app.processing.optimize

import android.graphics.Bitmap
import com.glassedit.app.data.imageio.ImageIO
import com.glassedit.app.data.imageio.OutputFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object ImageOptimizer {

    suspend fun compress(
        bitmap: Bitmap,
        quality: Int,
        format: OutputFormat = OutputFormat.JPEG,
        maxEdge: Int? = null,
        cacheDir: File? = null,
    ): ByteArray = withContext(Dispatchers.Default) {
        val scaled = if (maxEdge != null) ImageIO.decodeDownsampled(bitmap, maxEdge) else bitmap
        ImageIO.encodeClean(
            bitmap = scaled,
            format = format,
            quality = quality,
            dpi300 = false,
            cacheDir = cacheDir,
        )
    }
}
