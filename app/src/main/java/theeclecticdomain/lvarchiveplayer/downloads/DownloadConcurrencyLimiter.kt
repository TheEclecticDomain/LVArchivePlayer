package theeclecticdomain.lvarchiveplayer.downloads

import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Small in-process guard that keeps WorkManager from running too many large file writes at once.
 * WorkManager still owns persistence/retries; this only protects low-end devices while workers
 * are executing in this process.
 */
object DownloadConcurrencyLimiter {
    private const val MAX_ACTIVE_DOWNLOADS = 2
    private val semaphore = Semaphore(MAX_ACTIVE_DOWNLOADS)

    suspend fun <T> withPermit(block: suspend () -> T): T = semaphore.withPermit { block() }
}
