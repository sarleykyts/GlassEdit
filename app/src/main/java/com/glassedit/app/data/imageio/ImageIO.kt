package com.glassedit.app.data.imageio

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Red-Line Rule #4: Never decode more than 2 full-size Bitmaps simultaneously.
 * Every BitmapFactory.decode* / ImageDecoder.decode* call is wrapped in this Semaphore(2).
 */
object ImageIO {

    val decodeSemaphore: Semaphore = Semaphore(2)

    suspend fun decodeFull(
        resolver: ContentResolver,
        uri: Uri,
    ): Bitmap = withContext(Dispatchers.IO) {
        decodeSemaphore.withPermit {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(resolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = true
                }
            } else {
                resolver.openInputStream(uri)?.use { input ->
                    val opts = BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                        inMutable = true
                    }
                    BitmapFactory.decodeStream(input, null, opts)
                        ?: error("Failed to decode bitmap from $uri")
                } ?: error("Cannot open input stream for $uri")
            }
        }
    }

    /**
     * Downsample bitmap so its longest edge <= [maxEdge] (default 1024 for live slider preview).
     */
    suspend fun decodePreview(
        resolver: ContentResolver,
        uri: Uri,
        maxEdge: Int = 1024,
    ): Bitmap = withContext(Dispatchers.IO) {
        decodeSemaphore.withPermit {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(resolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val srcMax = maxOf(info.size.width, info.size.height).coerceAtLeast(1)
                    var sample = 1
                    while (srcMax / (sample * 2) >= maxEdge) {
                        sample *= 2
                    }
                    decoder.setTargetSampleSize(sample)
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = true
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(uri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, bounds)
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    error("Failed to read image bounds from $uri")
                }
                val srcMax = maxOf(bounds.outWidth, bounds.outHeight)
                var sample = 1
                while (srcMax / (sample * 2) >= maxEdge) {
                    sample *= 2
                }
                resolver.openInputStream(uri)?.use { input ->
                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                        inMutable = true
                    }
                    BitmapFactory.decodeStream(input, null, opts)
                        ?: error("Failed to decode preview from $uri")
                } ?: error("Cannot open input stream for $uri")
            }
        }
    }

    suspend fun decodeDownsampled(
        bitmap: Bitmap,
        maxEdge: Int,
    ): Bitmap = withContext(Dispatchers.Default) {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxEdge) return@withContext bitmap
        val ratio = maxEdge.toFloat() / longest.toFloat()
        val w = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val h = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(bitmap, w, h, true)
    }

    /**
     * Encode bitmap cleanly WITHOUT copying any source EXIF metadata.
     * GPS tags are strictly never written (Red-Line Rule #6).
     */
    suspend fun encodeClean(
        bitmap: Bitmap,
        format: OutputFormat,
        quality: Int = 90,
        dpi300: Boolean = false,
        optionalUserComment: String? = null,
        cacheDir: File? = null,
    ): ByteArray = withContext(Dispatchers.Default) {
        val compressFormat = when (format) {
            OutputFormat.JPEG -> Bitmap.CompressFormat.JPEG
            OutputFormat.PNG -> Bitmap.CompressFormat.PNG
            OutputFormat.WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
        }
        val baos = ByteArrayOutputStream()
        bitmap.compress(compressFormat, quality.coerceIn(1, 100), baos)
        val rawBytes = baos.toByteArray()

        // Only attach non-identifying resolution / user-approved OCR comment for JPEG
        if (format == OutputFormat.JPEG && (dpi300 || !optionalUserComment.isNullOrBlank()) && cacheDir != null) {
            return@withContext writeAllowedJpegTags(rawBytes, cacheDir, dpi300, optionalUserComment)
        }
        rawBytes
    }

    private fun writeAllowedJpegTags(
        jpegBytes: ByteArray,
        cacheDir: File,
        dpi300: Boolean,
        optionalUserComment: String?,
    ): ByteArray {
        val tempFile = File.createTempFile("ge_exif_", ".jpg", cacheDir)
        return try {
            FileOutputStream(tempFile).use { it.write(jpegBytes) }
            val exif = ExifInterface(tempFile.absolutePath)
            // Explicitly guarantee GPS attributes are cleared
            ExifStripper.stripGps(exif)
            if (dpi300) {
                exif.setAttribute(ExifInterface.TAG_X_RESOLUTION, "300/1")
                exif.setAttribute(ExifInterface.TAG_Y_RESOLUTION, "300/1")
                exif.setAttribute(ExifInterface.TAG_RESOLUTION_UNIT, "2") // inches
            }
            if (!optionalUserComment.isNullOrBlank()) {
                exif.setAttribute(ExifInterface.TAG_USER_COMMENT, optionalUserComment)
            }
            exif.saveAttributes()
            tempFile.readBytes()
        } finally {
            tempFile.delete()
        }
    }

    /**
     * Re-decode JPEG bytes under decodeSemaphore (used by PdfSuiteProcessor compression).
     */
    suspend fun decodeJpegBytes(bytes: ByteArray): Bitmap? = withContext(Dispatchers.IO) {
        decodeSemaphore.withPermit {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
    }
}

enum class OutputFormat(val extension: String, val mimeType: String) {
    JPEG("jpg", "image/jpeg"),
    PNG("png", "image/png"),
    WEBP("webp", "image/webp"),
}

object ExifStripper {
    private val gpsTags = listOf(
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE,
        ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_TIMESTAMP,
        ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_GPS_PROCESSING_METHOD,
    )

    fun stripGps(exif: ExifInterface) {
        for (tag in gpsTags) {
            exif.setAttribute(tag, null)
        }
    }
}
