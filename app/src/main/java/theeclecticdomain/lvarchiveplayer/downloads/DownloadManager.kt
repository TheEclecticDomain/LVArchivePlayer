package theeclecticdomain.lvarchiveplayer.downloads

import android.content.Context
import androidx.work.*
import theeclecticdomain.lvarchiveplayer.util.AppErrorReporter
import theeclecticdomain.lvarchiveplayer.util.NetworkUtils
import theeclecticdomain.lvarchiveplayer.util.TempCachePolicy
import java.util.UUID
import java.util.concurrent.TimeUnit

object DownloadManager {
    private val wifiOnlySkipNotified = mutableSetOf<String>()

    fun enqueuePartDownload(
        context: Context,
        bookId: String,
        partIndex: Int,
        url: String,
        ext: String,
        preferWifi: Boolean,
        replaceExisting: Boolean = false,
        displayTitle: String? = null,
    ): UUID? {
        val outFile = TempCachePolicy.tempFileForPart(context, bookId, partIndex, ext, displayTitle)

        val waitingForWifi = preferWifi && !NetworkUtils.isOnWifi(context)

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (preferWifi) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()

        val req = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(constraints)
            .setInputData(
                workDataOf(
                    "book_id" to bookId,
                    "part_index" to partIndex,
                    "url" to url,
                    "ext" to ext,
                    "display_title" to displayTitle.orEmpty()
                )
            )
            .addTag("downloads")
            .addTag("audiobook_download")
            .addTag("download_${bookId}_p$partIndex")
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        return try {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "download_${bookId}_p$partIndex",
                if (replaceExisting) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                req
            )
            if (waitingForWifi) {
                DownloadDatabase.recordWaitingForWifi(
                    context = context,
                    mediaKind = DownloadDatabase.MEDIA_KIND_AUDIOBOOK,
                    workId = bookId,
                    sourceType = ext,
                    partIndex = partIndex,
                    sourceUrl = url,
                    localPath = outFile.absolutePath,
                    workRequestId = req.id.toString(),
                    displayTitle = displayTitle,
                )
                val key = bookId.ifBlank { "unknown" }
                val shouldNotify = synchronized(wifiOnlySkipNotified) { wifiOnlySkipNotified.add(key) }
                AppErrorReporter.report(
                    context = context,
                    userMessage = "Download queued for Wi‑Fi.",
                    technicalMessage = "bookId=$bookId partIndex=$partIndex ext=$ext network=unmetered",
                    showSnackbar = shouldNotify
                )
            } else {
                DownloadDatabase.recordQueued(
                    context = context,
                    mediaKind = DownloadDatabase.MEDIA_KIND_AUDIOBOOK,
                    workId = bookId,
                    sourceType = ext,
                    partIndex = partIndex,
                    sourceUrl = url,
                    localPath = outFile.absolutePath,
                    workRequestId = req.id.toString(),
                    displayTitle = displayTitle,
                )
            }
            req.id
        } catch (t: Throwable) {
            DownloadDatabase.recordFailed(
                context = context,
                mediaKind = DownloadDatabase.MEDIA_KIND_AUDIOBOOK,
                workId = bookId,
                sourceType = ext,
                partIndex = partIndex,
                sourceUrl = url,
                localPath = outFile.absolutePath,
                failureMessage = t.message ?: t.javaClass.simpleName,
                workRequestId = req.id.toString(),
                displayTitle = displayTitle,
            )
            AppErrorReporter.report(
                context = context,
                userMessage = "Download could not be queued.",
                technicalMessage = "bookId=$bookId partIndex=$partIndex ext=$ext url=${url.take(220)}",
                throwable = t
            )
            null
        }
    }

    fun localPartFile(context: Context, bookId: String, partIndex: Int, ext: String): java.io.File? {
        val tracked = DownloadDatabase.listRecordsForWork(context, DownloadDatabase.MEDIA_KIND_AUDIOBOOK, bookId)
            .firstOrNull { it.partIndex == partIndex && it.sourceType.equals(ext, ignoreCase = true) }
            ?.localPath
            ?.takeIf { it.isNotBlank() }
            ?.let { java.io.File(it) }
        if (tracked != null && tracked.exists() && tracked.length() > 0L) return tracked

        val legacy = TempCachePolicy.tempFileForPart(context, bookId, partIndex, ext)
        return if (legacy.exists() && legacy.length() > 0) legacy else null
    }

    fun cancelAllForBook(context: Context, bookId: String) {
        cancelTrackedWork(context, DownloadDatabase.MEDIA_KIND_AUDIOBOOK, bookId)
    }

    fun cancelTrackedWork(context: Context, mediaKind: String, workId: String) {
        val records = DownloadDatabase.listRecordsForWork(context, mediaKind, workId)
        records.forEach { record ->
            cancelWorkRequestIfPresent(context, record)
            if (record.mediaKind == DownloadDatabase.MEDIA_KIND_AUDIOBOOK) {
                runCatching {
                    WorkManager.getInstance(context).cancelUniqueWork("download_${record.workId}_p${record.partIndex}")
                }
            }
            if (record.status != DownloadDatabase.STATUS_COMPLETED) {
                DownloadDatabase.recordCancelled(
                    context = context,
                    mediaKind = record.mediaKind,
                    workId = record.workId,
                    sourceType = record.sourceType,
                    partIndex = record.partIndex,
                    sourceUrl = record.sourceUrl,
                    localPath = record.localPath,
                    workRequestId = record.workRequestId,
                    displayTitle = record.displayTitle,
                )
            }
        }
    }

    fun retryTrackedWork(context: Context, mediaKind: String, workId: String, preferWifi: Boolean): Int {
        val records = DownloadDatabase.listRecordsForWork(context, mediaKind, workId)
        if (records.isEmpty()) return 0

        return when (mediaKind) {
            DownloadDatabase.MEDIA_KIND_AUDIOBOOK -> retryAudiobookRecords(context, records, preferWifi)
            DownloadDatabase.MEDIA_KIND_BOOK -> {
                EbookDownloadManager.retryTrackedDownload(context, records.first(), preferWifi)
                1
            }
            else -> 0
        }
    }

    private fun retryAudiobookRecords(
        context: Context,
        records: List<DownloadDatabase.DownloadRecord>,
        preferWifi: Boolean,
    ): Int {
        var queued = 0
        records
            .filter { it.status != DownloadDatabase.STATUS_COMPLETED }
            .sortedBy { it.partIndex }
            .forEach { record ->
                val url = record.sourceUrl?.takeIf { it.isNotBlank() }
                if (url == null) {
                    DownloadDatabase.recordFailed(
                        context = context,
                        mediaKind = record.mediaKind,
                        workId = record.workId,
                        sourceType = record.sourceType,
                        partIndex = record.partIndex,
                        sourceUrl = record.sourceUrl,
                        localPath = record.localPath,
                        failureMessage = "Cannot retry: source URL is missing.",
                        bytesDownloaded = record.bytesDownloaded,
                        totalBytes = record.totalBytes,
                        workRequestId = record.workRequestId,
                        displayTitle = record.displayTitle,
                    )
                    return@forEach
                }

                val requestId = enqueuePartDownload(
                    context = context,
                    bookId = record.workId,
                    partIndex = record.partIndex,
                    url = url,
                    ext = record.sourceType.ifBlank { "mp3" },
                    preferWifi = preferWifi,
                    replaceExisting = true,
                    displayTitle = record.displayTitle,
                )
                if (requestId != null) queued++
            }
        return queued
    }

    private fun cancelWorkRequestIfPresent(context: Context, record: DownloadDatabase.DownloadRecord) {
        record.workRequestId
            ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
            ?.let { id ->
                runCatching { WorkManager.getInstance(context).cancelWorkById(id) }
                    .onFailure { t ->
                        AppErrorReporter.report(
                            context = context,
                            userMessage = "Download cancellation failed.",
                            technicalMessage = "workId=${record.workId} requestId=${record.workRequestId}",
                            throwable = t,
                            showSnackbar = false,
                        )
                    }
            }
    }

    fun deleteTrackedWork(context: Context, mediaKind: String, workId: String) {
        val records = DownloadDatabase.listRecordsForWork(context, mediaKind, workId)
        records.forEach { record ->
            cancelWorkRequestIfPresent(context, record)
            if (record.mediaKind == DownloadDatabase.MEDIA_KIND_AUDIOBOOK) {
                runCatching {
                    WorkManager.getInstance(context).cancelUniqueWork("download_${record.workId}_p${record.partIndex}")
                }
            }
        }

        when (mediaKind) {
            DownloadDatabase.MEDIA_KIND_AUDIOBOOK -> deleteAllParts(context, workId)
            DownloadDatabase.MEDIA_KIND_BOOK -> EbookDownloadManager.deleteDownloadedBook(context, workId)
            else -> DownloadDatabase.deleteByWorkId(context, mediaKind, workId)
        }
    }

    /** Delete all cached parts for a book. */
    fun deleteAllParts(context: Context, bookId: String) {
        try {
            DownloadDatabase.listRecordsForWork(context, DownloadDatabase.MEDIA_KIND_AUDIOBOOK, bookId).forEach { record ->
                record.localPath?.takeIf { it.isNotBlank() }?.let { path ->
                    runCatching { java.io.File(path).delete() }
                    runCatching { java.io.File(path + ".part").delete() }
                }
            }
            TempCachePolicy.deleteAllForBook(context, bookId)
            DownloadDatabase.deleteByWorkId(context, DownloadDatabase.MEDIA_KIND_AUDIOBOOK, bookId)
        } catch (t: Throwable) {
            AppErrorReporter.report(
                context = context,
                userMessage = "Could not delete downloaded audio.",
                technicalMessage = "bookId=$bookId",
                throwable = t
            )
        }
    }

    fun deleteDownloadedFile(context: Context, file: java.io.File): Boolean {
        return try {
            val deleted = !file.exists() || file.delete()
            if (deleted) DownloadDatabase.deleteByLocalPath(context, file.absolutePath)
            deleted
        } catch (t: Throwable) {
            AppErrorReporter.report(
                context = context,
                userMessage = "Could not delete downloaded file.",
                technicalMessage = "path=${file.absolutePath}",
                throwable = t
            )
            false
        }
    }

    fun clearAllDownloads(context: Context) {
        try {
            DownloadDatabase.listAllRecords(context).forEach { record ->
                cancelWorkRequestIfPresent(context, record)
                if (record.mediaKind == DownloadDatabase.MEDIA_KIND_AUDIOBOOK) {
                    runCatching {
                        WorkManager.getInstance(context).cancelUniqueWork("download_${record.workId}_p${record.partIndex}")
                    }
                }
            }
            TempCachePolicy.clearAll(context)
            EbookDownloadManager.clearAllDownloads(context)
            DownloadDatabase.clearAll(context)
        } catch (t: Throwable) {
            AppErrorReporter.report(
                context = context,
                userMessage = "Could not clear downloads.",
                technicalMessage = "clearAllDownloads",
                throwable = t
            )
        }
    }
}
