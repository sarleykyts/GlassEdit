package com.glassedit.desktop

import com.glassedit.domain.usecase.OutputPathProvider
import com.glassedit.domain.usecase.SaveResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Desktop OutputPathProvider writing uniformly to ~/Downloads/GlassEdit.
 * Concurrency cap on Desktop is Semaphore(4) (JVM runs with -Xmx2g).
 */
class DesktopOutputPathProvider : OutputPathProvider {

    val decodeSemaphore: Semaphore = Semaphore(4)

    private val outputDir: File = File(System.getProperty("user.home"), "Downloads/GlassEdit").apply {
        mkdirs()
    }

    override val displayPath: String = outputDir.absolutePath

    override suspend fun writeBytes(
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        overwrite: Boolean,
    ): SaveResult = withContext(Dispatchers.IO) {
        try {
            var target = File(outputDir, fileName)
            if (!overwrite && target.exists()) {
                val dot = fileName.lastIndexOf('.')
                val base = if (dot > 0) fileName.substring(0, dot) else fileName
                val ext = if (dot > 0) fileName.substring(dot) else ""
                var i = 1
                while (target.exists()) {
                    target = File(outputDir, "${base}_$i$ext")
                    i++
                }
            }
            target.writeBytes(bytes)
            SaveResult.Success(location = target.absolutePath, finalFileName = target.name)
        } catch (e: Throwable) {
            SaveResult.Failure(e.message ?: "Desktop write failed", e)
        }
    }
}
