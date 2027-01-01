package com.glassedit.app.processing.utility

import android.content.ContentResolver
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ExifField(
    val tag: String,
    val value: String,
    val isSensitive: Boolean = false,
)

/**
 * 100% offline EXIF / metadata inspector.
 * Displays image technical metadata and flags sensitive GPS/device/timestamp fields before export.
 */
object ExifInspector {

    suspend fun inspect(
        resolver: ContentResolver,
        uri: Uri,
    ): List<ExifField> = withContext(Dispatchers.IO) {
        val fields = mutableListOf<ExifField>()
        try {
            resolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                fun add(label: String, tag: String, sensitive: Boolean = false) {
                    val v = exif.getAttribute(tag)?.trim()
                    if (!v.isNullOrEmpty()) fields.add(ExifField(label, v, sensitive))
                }
                add("Image Width", ExifInterface.TAG_IMAGE_WIDTH)
                add("Image Length", ExifInterface.TAG_IMAGE_LENGTH)
                add("Orientation", ExifInterface.TAG_ORIENTATION)
                add("Camera Make", ExifInterface.TAG_MAKE, sensitive = true)
                add("Camera Model", ExifInterface.TAG_MODEL, sensitive = true)
                add("Date Taken", ExifInterface.TAG_DATETIME_ORIGINAL, sensitive = true)
                add("Software", ExifInterface.TAG_SOFTWARE)
                add("ISO Speed", ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
                add("Aperture (F-Stop)", ExifInterface.TAG_F_NUMBER)
                add("Exposure Time", ExifInterface.TAG_EXPOSURE_TIME)
                add("Focal Length", ExifInterface.TAG_FOCAL_LENGTH)
                add("Flash", ExifInterface.TAG_FLASH)
                val latLong = exif.latLong
                if (latLong != null && latLong.size >= 2) {
                    fields.add(
                        ExifField(
                            "GPS Location",
                            "${"%.5f".format(latLong[0])}, ${"%.5f".format(latLong[1])}",
                            isSensitive = true,
                        )
                    )
                }
                add("GPS Timestamp", ExifInterface.TAG_GPS_TIMESTAMP, sensitive = true)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // Unreadable or non-EXIF image
        }
        fields
    }
}
