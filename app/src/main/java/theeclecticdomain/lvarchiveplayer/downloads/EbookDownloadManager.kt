package theeclecticdomain.lvarchiveplayer.downloads

import android.content.Context
import android.net.Uri
import theeclecticdomain.lvarchiveplayer.BuildConfig
import theeclecticdomain.lvarchiveplayer.data.catalog.EbookCacheManager
import theeclecticdomain.lvarchiveplayer.data.catalog.BookTextDb
import theeclecticdomain.lvarchiveplayer.util.NetworkUtils
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object EbookDownloadManager {
    data class DownloadResult(
        val label: String,
        val file: File,
    )

    fun downloadForOffline(
        context: Context,
        book: BookTextDb.BookDetails,
        preferWifi: Boolean,
    ): DownloadResult {
        val epubUrl = book.epubUrl?.trim().orEmpty()
        if (epubUrl.isNotBlank()) {
            return trackBookDownload(
                context = context,
                bookId = book.id,
                sourceType = "epub",
                sourceUrl = epubUrl,
                localFile = cachedEpubFile(context, book.id),
                displayTitle = book.title,
            ) {
                downloadEpub(context, book.id, epubUrl, preferWifi)
            }
        }

        val textUrl = book.textUrl?.trim().orEmpty()
        if (textUrl.isNotBlank()) {
            val outFile = cachedTextFile(context, book.id)
            return trackBookDownload(
                context = context,
                bookId = book.id,
                sourceType = "txt",
                sourceUrl = textUrl,
                localFile = outFile,
                displayTitle = book.title,
            ) {
                EbookCacheManager.fetchAndCacheText(
                    context = context,
                    bookId = book.id,
                    url = textUrl,
                    wifiOnly = preferWifi,
                    stripBookTextMarkers = true,
                )
                DownloadResult(
                    label = "Text",
                    file = outFile,
                )
            }
        }

        throw IllegalStateException("No EPUB or text download source is available.")
    }

    fun retryTrackedDownload(
        context: Context,
        record: DownloadDatabase.DownloadRecord,
        preferWifi: Boolean,
    ): DownloadResult {
        val sourceUrl = record.sourceUrl?.trim().orEmpty()
        if (sourceUrl.isBlank()) {
            DownloadDatabase.recordFailed(
                context = context,
                mediaKind = DownloadDatabase.MEDIA_KIND_BOOK,
                workId = record.workId,
                sourceType = record.sourceType,
                partIndex = 0,
                sourceUrl = record.sourceUrl,
                localPath = record.localPath,
                failureMessage = "Cannot retry: source URL is missing.",
                bytesDownloaded = record.bytesDownloaded,
                totalBytes = record.totalBytes,
                workRequestId = record.workRequestId,
                displayTitle = record.displayTitle,
            )
            throw IllegalStateException("Cannot retry: source URL is missing.")
        }

        val sourceType = record.sourceType.ifBlank { "epub" }.lowercase()
        return when (sourceType) {
            "epub" -> trackBookDownload(
                context = context,
                bookId = record.workId,
                sourceType = "epub",
                sourceUrl = sourceUrl,
                localFile = cachedEpubFile(context, record.workId),
                displayTitle = record.displayTitle,
            ) {
                downloadEpub(context, record.workId, sourceUrl, preferWifi)
            }

            "txt", "text" -> {
                val outFile = cachedTextFile(context, record.workId)
                trackBookDownload(
                    context = context,
                    bookId = record.workId,
                    sourceType = "txt",
                    sourceUrl = sourceUrl,
                    localFile = outFile,
                    displayTitle = record.displayTitle,
                ) {
                    checkCancelled(context, record.workId, "txt")
                    EbookCacheManager.fetchAndCacheText(
                        context = context,
                        bookId = record.workId,
                        url = sourceUrl,
                        wifiOnly = preferWifi,
                        stripBookTextMarkers = true,
                    )
                    checkCancelled(context, record.workId, "txt")
                    DownloadResult(
                        label = "Text",
                        file = outFile,
                    )
                }
            }

            else -> throw IllegalStateException("Cannot retry unsupported book download type: $sourceType")
        }
    }

    private fun trackBookDownload(
        context: Context,
        bookId: String,
        sourceType: String,
        sourceUrl: String,
        localFile: File,
        displayTitle: String? = null,
        block: () -> DownloadResult,
    ): DownloadResult {
        DownloadDatabase.recordRunning(
            context = context,
            mediaKind = DownloadDatabase.MEDIA_KIND_BOOK,
            workId = bookId,
            sourceType = sourceType,
            partIndex = 0,
            sourceUrl = sourceUrl,
            localPath = localFile.absolutePath,
            displayTitle = displayTitle,
        )

        return try {
            val result = block()
            val completedBytes = result.file.length().coerceAtLeast(0L)
            DownloadDatabase.recordCompleted(
                context = context,
                mediaKind = DownloadDatabase.MEDIA_KIND_BOOK,
                workId = bookId,
                sourceType = sourceType,
                partIndex = 0,
                sourceUrl = sourceUrl,
                localPath = result.file.absolutePath,
                bytesDownloaded = completedBytes,
                totalBytes = completedBytes,
                displayTitle = displayTitle,
            )
            result
        } catch (t: Throwable) {
            val message = t.message ?: t.javaClass.simpleName
            if (t is DownloadCanceledException) {
                if (sourceType == "epub") {
                    runCatching { File(localFile.parentFile, "$bookId.epub.part").delete() }
                }
                DownloadDatabase.recordCancelled(
                    context = context,
                    mediaKind = DownloadDatabase.MEDIA_KIND_BOOK,
                    workId = bookId,
                    sourceType = sourceType,
                    partIndex = 0,
                    sourceUrl = sourceUrl,
                    localPath = localFile.absolutePath,
                    displayTitle = displayTitle,
                )
            } else if (message.contains("Wi", ignoreCase = true) && message.contains("Fi", ignoreCase = true)) {
                DownloadDatabase.recordWaitingForWifi(
                    context = context,
                    mediaKind = DownloadDatabase.MEDIA_KIND_BOOK,
                    workId = bookId,
                    sourceType = sourceType,
                    partIndex = 0,
                    sourceUrl = sourceUrl,
                    localPath = localFile.absolutePath,
                    displayTitle = displayTitle,
                )
            } else {
                DownloadDatabase.recordFailed(
                    context = context,
                    mediaKind = DownloadDatabase.MEDIA_KIND_BOOK,
                    workId = bookId,
                    sourceType = sourceType,
                    partIndex = 0,
                    sourceUrl = sourceUrl,
                    localPath = localFile.absolutePath,
                    failureMessage = message,
                    bytesDownloaded = localFile.takeIf { it.exists() }?.length() ?: 0L,
                    displayTitle = displayTitle,
                )
            }
            throw t
        }
    }

    private fun downloadEpub(
        context: Context,
        bookId: String,
        epubUrl: String,
        preferWifi: Boolean,
    ): DownloadResult {
        val parsed = runCatching { Uri.parse(epubUrl) }.getOrNull()
        val remote = parsed?.scheme.isNullOrBlank() || parsed?.scheme.equals("http", ignoreCase = true) || parsed?.scheme.equals("https", ignoreCase = true)
        if (preferWifi && remote && !NetworkUtils.isOnWifi(context)) {
            throw IllegalStateException("Download waiting for Wi‑Fi.")
        }

        val outFile = cachedEpubFile(context, bookId)
        if (looksLikeZip(outFile)) {
            return DownloadResult(label = "EPUB", file = outFile)
        }

        val tmpFile = File(outFile.parentFile, "$bookId.epub.part")
        runCatching { outFile.delete() }
        runCatching { tmpFile.delete() }
        checkCancelled(context, bookId, "epub")

        when (parsed?.scheme?.lowercase()) {
            "content" -> {
                context.contentResolver.openInputStream(parsed)?.use { input ->
                    tmpFile.outputStream().use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Failed to open local EPUB.")
            }
            "file" -> {
                val src = File(parsed.path ?: throw IllegalStateException("Invalid local EPUB path."))
                if (!src.exists()) throw IllegalStateException("Local EPUB file does not exist.")
                src.inputStream().use { input ->
                    tmpFile.outputStream().use { output -> input.copyTo(output) }
                }
            }
            else -> {
                val connection = (URL(epubUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 20_000
                    readTimeout = 60_000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "LVArchivePlayer/${BuildConfig.VERSION_NAME} (Android)")
                }
                try {
                    connection.connect()
                    val code = connection.responseCode
                    if (code !in 200..299) throw IllegalStateException("EPUB download failed: HTTP $code")
                    val total = connection.contentLengthLong.coerceAtLeast(-1L)
                    DownloadDatabase.recordProgress(
                        context = context,
                        mediaKind = DownloadDatabase.MEDIA_KIND_BOOK,
                        workId = bookId,
                        sourceType = "epub",
                        partIndex = 0,
                        bytesDownloaded = 0L,
                        totalBytes = total,
                        sourceUrl = epubUrl,
                        localPath = outFile.absolutePath,
                    )
                    connection.inputStream.use { input ->
                        tmpFile.outputStream().use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            var read: Int
                            var done = 0L
                            var lastRecorded = 0L
                            while (input.read(buffer).also { read = it } != -1) {
                                checkCancelled(context, bookId, "epub")
                                output.write(buffer, 0, read)
                                done += read
                                if (done - lastRecorded >= 1L * 1024L * 1024L) {
                                    lastRecorded = done
                                    DownloadDatabase.recordProgress(
                                        context = context,
                                        mediaKind = DownloadDatabase.MEDIA_KIND_BOOK,
                                        workId = bookId,
                                        sourceType = "epub",
                                        partIndex = 0,
                                        bytesDownloaded = done,
                                        totalBytes = total,
                                        sourceUrl = epubUrl,
                                        localPath = outFile.absolutePath,
                                    )
                                }
                            }
                            DownloadDatabase.recordProgress(
                                context = context,
                                mediaKind = DownloadDatabase.MEDIA_KIND_BOOK,
                                workId = bookId,
                                sourceType = "epub",
                                partIndex = 0,
                                bytesDownloaded = done,
                                totalBytes = total,
                                sourceUrl = epubUrl,
                                localPath = outFile.absolutePath,
                            )
                        }
                    }
                } finally {
                    connection.disconnect()
                }
            }
        }

        if (!looksLikeZip(tmpFile)) {
            runCatching { tmpFile.delete() }
            throw IllegalStateException("Downloaded file was not a valid EPUB.")
        }

        if (!tmpFile.renameTo(outFile)) {
            tmpFile.copyTo(outFile, overwrite = true)
            tmpFile.delete()
        }

        return DownloadResult(label = "EPUB", file = outFile)
    }


    private fun checkCancelled(context: Context, bookId: String, sourceType: String) {
        if (DownloadDatabase.isCancelled(
                context = context,
                mediaKind = DownloadDatabase.MEDIA_KIND_BOOK,
                workId = bookId,
                sourceType = sourceType,
                partIndex = 0,
            )
        ) {
            throw DownloadCanceledException()
        }
    }

    private class DownloadCanceledException : IllegalStateException("Download canceled.")


    fun deleteDownloadedBook(context: Context, bookId: String) {
        runCatching { cachedEpubFile(context, bookId).delete() }
        runCatching { cachedTextFile(context, bookId).delete() }
        runCatching { cachedTextFile(context, bookId).parentFile?.takeIf { it.isDirectory && it.listFiles().isNullOrEmpty() }?.delete() }
        DownloadDatabase.deleteByWorkId(context, DownloadDatabase.MEDIA_KIND_BOOK, bookId)
    }

    fun clearAllDownloads(context: Context) {
        runCatching { File(context.filesDir, "epubs").deleteRecursively() }
        runCatching { File(context.filesDir, "ebooks_cache").deleteRecursively() }
        DownloadDatabase.clearMediaKind(context, DownloadDatabase.MEDIA_KIND_BOOK)
    }

    private fun cachedEpubFile(context: Context, bookId: String): File {
        val dir = File(context.filesDir, "epubs").apply { mkdirs() }
        val safe = bookId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(dir, "$safe.epub")
    }

    private fun cachedTextFile(context: Context, bookId: String): File =
        File(File(context.filesDir, "ebooks_cache"), "${bookId}/content.txt")

    private fun looksLikeZip(file: File): Boolean {
        if (!file.exists() || file.length() < 4L) return false
        return runCatching {
            file.inputStream().use { input ->
                val sig = ByteArray(4)
                input.read(sig) == 4 &&
                    sig[0] == 0x50.toByte() &&
                    sig[1] == 0x4B.toByte() &&
                    sig[2] == 0x03.toByte() &&
                    sig[3] == 0x04.toByte()
            }
        }.getOrDefault(false)
    }
}
