package com.glassedit.app.data.batch

import com.glassedit.domain.model.ImageItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger

data class BatchProgress(
    val completed: Int,
    val failed: Int,
    val total: Int,
    val currentFile: String,
) {
    val fraction: Float get() = if (total == 0) 0f else (completed + failed).toFloat() / total
}

/**
 * Bounded batch scheduler using the global Semaphore(2) decode limit on Android.
 */
object BatchScheduler {
    // Separate concurrency limiter from ImageIO.decodeSemaphore (non-reentrant!)
    // so processOne() calling ImageIO.decodeFull/decodePreview never deadlocks.
    private val batchPermit = Semaphore(2)

    suspend fun run(
        items: List<ImageItem>,
        onProgress: (BatchProgress) -> Unit,
        processOne: suspend (ImageItem) -> Result<Unit>,
    ): BatchProgress = coroutineScope {
        val completed = AtomicInteger(0)
        val failed = AtomicInteger(0)
        val total = items.size

        items.map { item ->
            async(Dispatchers.Default) {
                batchPermit.withPermit {
                    val success = try {
                        processOne(item).getOrThrow()
                        true
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                        false
                    }
                    if (success) completed.incrementAndGet() else failed.incrementAndGet()
                    val snap = BatchProgress(
                        completed = completed.get(),
                        failed = failed.get(),
                        total = total,
                        currentFile = item.displayName,
                    )
                    withContext(Dispatchers.Main) {
                        onProgress(snap)
                    }
                }
            }
        }.awaitAll()

        BatchProgress(
            completed = completed.get(),
            failed = failed.get(),
            total = total,
            currentFile = "",
        )
    }
}
