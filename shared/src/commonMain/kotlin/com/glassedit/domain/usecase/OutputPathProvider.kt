package com.glassedit.domain.usecase

/**
 * Single cross-platform entry point for output storage.
 * - Android implementation writes to MediaStore.Downloads (RELATIVE_PATH = "Download/GlassEdit").
 * - Desktop implementation writes to ~/Downloads/GlassEdit.
 */
interface OutputPathProvider {
    val displayPath: String
    suspend fun writeBytes(
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        overwrite: Boolean = false,
    ): SaveResult
}

sealed interface SaveResult {
    data class Success(val location: String, val finalFileName: String) : SaveResult
    data class Failure(val reason: String, val cause: Throwable? = null) : SaveResult
}
