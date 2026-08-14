package theeclecticdomain.lvarchiveplayer.downloads

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import theeclecticdomain.lvarchiveplayer.BuildConfig
import theeclecticdomain.lvarchiveplayer.R
import theeclecticdomain.lvarchiveplayer.core.MainActivity
import theeclecticdomain.lvarchiveplayer.util.AppErrorReporter
import theeclecticdomain.lvarchiveplayer.util.TempCachePolicy
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        DownloadConcurrencyLimiter.withPermit { runDownload() }
    }

    private suspend fun runDownload(): Result {
        val bookId = inputData.getString(INPUT_BOOK_ID)
            ?: return failBeforeStart("Download could not start: missing book ID.", "Missing inputData $INPUT_BOOK_ID")
        val url = inputData.getString(INPUT_URL)
            ?: return failBeforeStart("Download could not start: missing source URL.", "Missing inputData $INPUT_URL")
        val ext = inputData.getString(INPUT_EXT)
            ?: return failBeforeStart("Download could not start: missing file type.", "Missing inputData $INPUT_EXT bookId=$bookId")
        val partIndex = inputData.getInt(INPUT_PART_INDEX, 0)
        val displayTitle = inputData.getString(INPUT_DISPLAY_TITLE)?.takeIf { it.isNotBlank() }

        val outFile = TempCachePolicy.tempFileForPart(applicationContext, bookId, partIndex, ext, displayTitle)
        val tmpFile = File(outFile.absolutePath + PART_SUFFIX)
        outFile.parentFile?.mkdirs()

        return try {
            setForeground(createForegroundInfo(bookId, partIndex, downloadNotificationTitle("Starting", displayTitle), 0, indeterminate = true))

            if (outFile.exists() && outFile.length() > 0L) {
                val completedBytes = outFile.length()
                DownloadDatabase.recordCompleted(
                    context = applicationContext,
                    mediaKind = DownloadDatabase.MEDIA_KIND_AUDIOBOOK,
                    workId = bookId,
                    sourceType = ext,
                    partIndex = partIndex,
                    sourceUrl = url,
                    localPath = outFile.absolutePath,
                    bytesDownloaded = completedBytes,
                    totalBytes = completedBytes,
                    workRequestId = id.toString(),
                    displayTitle = displayTitle,
                )
                setDownloadProgress(bookId, partIndex, completedBytes, completedBytes)
                return Result.success()
            }

            checkCancelled(bookId, ext, partIndex)

            DownloadDatabase.recordRunning(
                context = applicationContext,
                mediaKind = DownloadDatabase.MEDIA_KIND_AUDIOBOOK,
                workId = bookId,
                sourceType = ext,
                partIndex = partIndex,
                sourceUrl = url,
                localPath = outFile.absolutePath,
                bytesDownloadedForRunningStart = tmpFile.takeIf { it.exists() }?.length() ?: 0L,
                workRequestId = id.toString(),
                displayTitle = displayTitle,
            )

            val expectedTotalBytes = downloadToPartFile(
                bookId = bookId,
                sourceType = ext,
                partIndex = partIndex,
                sourceUrl = url,
                outFile = outFile,
                displayTitle = displayTitle,
                tmpFile = tmpFile,
            )

            publishCompletedFile(tmpFile = tmpFile, outFile = outFile, expectedTotalBytes = expectedTotalBytes)

            val completedBytes = outFile.length().coerceAtLeast(0L)
            DownloadDatabase.recordCompleted(
                context = applicationContext,
                mediaKind = DownloadDatabase.MEDIA_KIND_AUDIOBOOK,
                workId = bookId,
                sourceType = ext,
                partIndex = partIndex,
                sourceUrl = url,
                localPath = outFile.absolutePath,
                bytesDownloaded = completedBytes,
                totalBytes = if (expectedTotalBytes > 0L) expectedTotalBytes else completedBytes,
                workRequestId = id.toString(),
                displayTitle = displayTitle,
            )
            setDownloadProgress(
                bookId = bookId,
                partIndex = partIndex,
                bytesDownloaded = completedBytes,
                totalBytes = if (expectedTotalBytes > 0L) expectedTotalBytes else completedBytes,
            )
            setForeground(createForegroundInfo(bookId, partIndex, downloadNotificationTitle("Download complete", displayTitle), 100, indeterminate = false))
            Result.success()
        } catch (e: DownloadCanceledException) {
            runCatching { tmpFile.delete() }
            DownloadDatabase.recordCancelled(
                context = applicationContext,
                mediaKind = DownloadDatabase.MEDIA_KIND_AUDIOBOOK,
                workId = bookId,
                sourceType = ext,
                partIndex = partIndex,
                sourceUrl = url,
                localPath = outFile.absolutePath,
                workRequestId = id.toString(),
                displayTitle = displayTitle,
            )
            Result.failure(workDataOf("cancelled" to true))
        } catch (e: HttpDownloadException) {
            if (!e.retryable) runCatching { tmpFile.delete() }
            DownloadDatabase.recordFailed(
                context = applicationContext,
                mediaKind = DownloadDatabase.MEDIA_KIND_AUDIOBOOK,
                workId = bookId,
                sourceType = ext,
                partIndex = partIndex,
                sourceUrl = url,
                localPath = outFile.absolutePath,
                failureMessage = e.message ?: "HTTP download failed.",
                bytesDownloaded = tmpFile.takeIf { it.exists() }?.length() ?: 0L,
                totalBytes = e.totalBytes,
                workRequestId = id.toString(),
                displayTitle = displayTitle,
            )
            reportDownloadProblem(
                userMessage = e.userMessage,
                technicalMessage = "bookId=$bookId partIndex=$partIndex url=${url.take(220)} retryable=${e.retryable} attempt=$runAttemptCount",
                throwable = e,
                bookId = bookId,
                partIndex = partIndex,
                showSnackbar = runAttemptCount == 0,
            )
            if (e.retryable) Result.retry() else Result.failure(workDataOf("error" to (e.message ?: "HTTP download failed")))
        } catch (e: Exception) {
            if (isStopped) {
                runCatching { tmpFile.delete() }
                DownloadDatabase.recordCancelled(
                    context = applicationContext,
                    mediaKind = DownloadDatabase.MEDIA_KIND_AUDIOBOOK,
                    workId = bookId,
                    sourceType = ext,
                    partIndex = partIndex,
                    sourceUrl = url,
                    localPath = outFile.absolutePath,
                    workRequestId = id.toString(),
                    displayTitle = displayTitle,
                )
                return Result.failure(workDataOf("cancelled" to true))
            }

            // Preserve the .part file for retry/resume unless the error is a permanent HTTP failure.
            val partialBytes = tmpFile.takeIf { it.exists() }?.length() ?: 0L
            val message = "Download interrupted: ${e.message ?: e.javaClass.simpleName}. Retrying."
            DownloadDatabase.recordFailed(
                context = applicationContext,
                mediaKind = DownloadDatabase.MEDIA_KIND_AUDIOBOOK,
                workId = bookId,
                sourceType = ext,
                partIndex = partIndex,
                sourceUrl = url,
                localPath = outFile.absolutePath,
                failureMessage = e.message ?: e.javaClass.simpleName,
                bytesDownloaded = partialBytes,
                workRequestId = id.toString(),
                displayTitle = displayTitle,
            )
            reportDownloadProblem(
                userMessage = message.take(260),
                technicalMessage = "bookId=$bookId partIndex=$partIndex url=${url.take(220)} attempt=$runAttemptCount partialBytes=$partialBytes",
                throwable = e,
                bookId = bookId,
                partIndex = partIndex,
                showSnackbar = runAttemptCount == 0,
            )
            Result.retry()
        }
    }

    private suspend fun downloadToPartFile(
        bookId: String,
        sourceType: String,
        partIndex: Int,
        sourceUrl: String,
        outFile: File,
        displayTitle: String?,
        tmpFile: File,
    ): Long {
        var resumeFrom = tmpFile.takeIf { it.exists() }?.length() ?: 0L
        var restartedAfterBadRange = false

        while (true) {
            checkCancelled(bookId, sourceType, partIndex)
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(sourceUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "LVArchivePlayer/${BuildConfig.VERSION_NAME} (Android)")
                    if (resumeFrom > 0L) {
                        setRequestProperty("Range", "bytes=$resumeFrom-")
                    }
                }

                val code = connection.responseCode
                if (resumeFrom > 0L && code == HttpURLConnection.HTTP_OK) {
                    // The server ignored Range. Restart cleanly instead of appending duplicate bytes.
                    tmpFile.delete()
                    resumeFrom = 0L
                } else if (resumeFrom > 0L && code == HTTP_RANGE_NOT_SATISFIABLE && !restartedAfterBadRange) {
                    tmpFile.delete()
                    resumeFrom = 0L
                    restartedAfterBadRange = true
                    continue
                } else if (code !in 200..299) {
                    throw httpFailure(code, connection)
                }

                val append = resumeFrom > 0L && code == HttpURLConnection.HTTP_PARTIAL
                val startingBytes = if (append) resumeFrom else 0L
                val responseLength = connection.contentLengthLong
                val expectedTotalBytes = parseContentRangeTotal(connection.getHeaderField("Content-Range"))
                    ?: if (responseLength > 0L) startingBytes + responseLength else -1L

                checkStorageOrThrow(outFile = outFile, expectedTotalBytes = expectedTotalBytes, alreadyHaveBytes = startingBytes)
                recordAndPublishProgress(bookId, sourceType, partIndex, sourceUrl, outFile, displayTitle, startingBytes, expectedTotalBytes)

                connection.inputStream.use { input ->
                    FileOutputStream(tmpFile, append).use { output ->
                        val buffer = ByteArray(BUFFER_BYTES)
                        var downloaded = startingBytes
                        var lastRecorded = startingBytes
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            checkCancelled(bookId, sourceType, partIndex)
                            output.write(buffer, 0, read)
                            downloaded += read

                            if (downloaded - lastRecorded >= PROGRESS_GRANULARITY_BYTES) {
                                lastRecorded = downloaded
                                recordAndPublishProgress(bookId, sourceType, partIndex, sourceUrl, outFile, displayTitle, downloaded, expectedTotalBytes)
                            }
                        }
                        output.fd.sync()
                        recordAndPublishProgress(bookId, sourceType, partIndex, sourceUrl, outFile, displayTitle, downloaded, expectedTotalBytes)
                    }
                }

                val actualBytes = tmpFile.length().coerceAtLeast(0L)
                if (actualBytes <= 0L) {
                    throw IOException("Downloaded file was empty.")
                }
                if (expectedTotalBytes > 0L && actualBytes != expectedTotalBytes) {
                    throw IOException("Downloaded $actualBytes bytes, expected $expectedTotalBytes bytes.")
                }
                return if (expectedTotalBytes > 0L) expectedTotalBytes else actualBytes
            } finally {
                connection?.disconnect()
            }
        }
    }

    private suspend fun recordAndPublishProgress(
        bookId: String,
        sourceType: String,
        partIndex: Int,
        sourceUrl: String,
        outFile: File,
        displayTitle: String?,
        bytesDownloaded: Long,
        totalBytes: Long,
    ) {
        checkCancelled(bookId, sourceType, partIndex)
        DownloadDatabase.recordProgress(
            context = applicationContext,
            mediaKind = DownloadDatabase.MEDIA_KIND_AUDIOBOOK,
            workId = bookId,
            sourceType = sourceType,
            partIndex = partIndex,
            bytesDownloaded = bytesDownloaded,
            totalBytes = totalBytes,
            sourceUrl = sourceUrl,
            localPath = outFile.absolutePath,
            displayTitle = displayTitle,
        )
        setDownloadProgress(bookId, partIndex, bytesDownloaded, totalBytes)
        val pct = percent(bytesDownloaded, totalBytes)
        setForeground(
            createForegroundInfo(
                bookId = bookId,
                partIndex = partIndex,
                title = downloadNotificationTitle("Downloading", displayTitle),
                progressPercent = pct,
                indeterminate = totalBytes <= 0L,
            )
        )
    }

    private fun publishCompletedFile(tmpFile: File, outFile: File, expectedTotalBytes: Long) {
        if (!tmpFile.exists() || tmpFile.length() <= 0L) {
            throw IOException("Downloaded file was not saved.")
        }
        if (expectedTotalBytes > 0L && tmpFile.length() != expectedTotalBytes) {
            throw IOException("Partial file size ${tmpFile.length()} did not match expected $expectedTotalBytes bytes.")
        }
        if (outFile.exists() && !outFile.delete()) {
            throw IOException("Could not replace the old cached file.")
        }
        if (!tmpFile.renameTo(outFile)) {
            tmpFile.copyTo(outFile, overwrite = true)
            if (!tmpFile.delete()) {
                throw IOException("Downloaded file was saved, but the temporary file could not be removed.")
            }
        }
        if (!outFile.exists() || outFile.length() <= 0L) {
            throw IOException("Saved download file is missing or empty.")
        }
        if (expectedTotalBytes > 0L && outFile.length() != expectedTotalBytes) {
            throw IOException("Saved ${outFile.length()} bytes, expected $expectedTotalBytes bytes.")
        }
    }

    private fun checkStorageOrThrow(outFile: File, expectedTotalBytes: Long, alreadyHaveBytes: Long) {
        if (expectedTotalBytes <= 0L) return
        val remainingBytes = (expectedTotalBytes - alreadyHaveBytes).coerceAtLeast(0L)
        val usableBytes = outFile.parentFile?.usableSpace ?: applicationContext.cacheDir.usableSpace
        val requiredBytes = remainingBytes + STORAGE_SAFETY_MARGIN_BYTES
        if (usableBytes < requiredBytes) {
            throw HttpDownloadException(
                userMessage = "Not enough storage for this download.",
                technical = "usableBytes=$usableBytes requiredBytes=$requiredBytes expectedTotalBytes=$expectedTotalBytes alreadyHaveBytes=$alreadyHaveBytes",
                retryable = false,
                totalBytes = expectedTotalBytes,
            )
        }
    }

    private fun checkCancelled(bookId: String, sourceType: String, partIndex: Int) {
        if (isStopped || DownloadDatabase.isCancelled(
                context = applicationContext,
                mediaKind = DownloadDatabase.MEDIA_KIND_AUDIOBOOK,
                workId = bookId,
                sourceType = sourceType,
                partIndex = partIndex,
            )
        ) {
            throw DownloadCanceledException()
        }
    }

    private suspend fun setDownloadProgress(bookId: String, partIndex: Int, bytesDownloaded: Long, totalBytes: Long) {
        setProgress(
            workDataOf(
                "book_id" to bookId,
                "part_index" to partIndex,
                "bytes_downloaded" to bytesDownloaded.coerceAtLeast(0L),
                "total_bytes" to totalBytes,
                "progress_percent" to percent(bytesDownloaded, totalBytes),
            )
        )
    }

    private fun failBeforeStart(userMessage: String, technicalMessage: String): Result {
        AppErrorReporter.report(
            context = applicationContext,
            userMessage = userMessage,
            technicalMessage = technicalMessage,
            showSnackbar = true,
        )
        return Result.failure(workDataOf("error" to technicalMessage))
    }

    private fun httpFailure(code: Int, connection: HttpURLConnection): HttpDownloadException {
        val retryable = code == HTTP_REQUEST_TIMEOUT || code == HTTP_TOO_MANY_REQUESTS || code in 500..599
        val serverMessage = connection.responseMessage?.takeIf { it.isNotBlank() }
        val message = listOfNotNull("HTTP $code", serverMessage).joinToString(" ")
        return HttpDownloadException(
            userMessage = if (retryable) {
                "Download temporarily failed: $message. Retrying."
            } else {
                "Download failed: $message."
            },
            technical = message,
            retryable = retryable,
            totalBytes = connection.contentLengthLong.coerceAtLeast(-1L),
        )
    }

    private fun reportDownloadProblem(
        userMessage: String,
        technicalMessage: String,
        throwable: Throwable?,
        bookId: String,
        partIndex: Int,
        showSnackbar: Boolean,
    ) {
        AppErrorReporter.report(
            context = applicationContext,
            userMessage = userMessage,
            technicalMessage = technicalMessage,
            throwable = throwable,
            showSnackbar = showSnackbar,
        )
        runCatching { postDownloadProblemNotification(bookId, partIndex, userMessage) }
            .onFailure { notificationError ->
                AppErrorReporter.report(
                    context = applicationContext,
                    userMessage = "Download problem notification could not be shown.",
                    technicalMessage = "bookId=$bookId partIndex=$partIndex",
                    throwable = notificationError,
                    showSnackbar = false,
                )
            }
    }

    private fun postDownloadProblemNotification(bookId: String, partIndex: Int, message: String) {
        val channelId = DOWNLOAD_CHANNEL_ID
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureDownloadChannel(nm, channelId)

        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Download problem")
            .setContentText(message.take(120))
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setOnlyAlertOnce(true)
            .setOngoing(false)
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent(bookId, partIndex))
            .build()

        nm.notify(downloadNotificationId(bookId, partIndex), notification)
    }

    private fun createForegroundInfo(
        bookId: String,
        partIndex: Int,
        title: String,
        progressPercent: Int,
        indeterminate: Boolean,
    ): ForegroundInfo {
        val channelId = DOWNLOAD_CHANNEL_ID
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureDownloadChannel(nm, channelId)

        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(if (!indeterminate && progressPercent > 0) "$progressPercent%" else "In progress")
            .setContentIntent(openAppPendingIntent(bookId, partIndex))
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, progressPercent.coerceIn(0, 100), indeterminate)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Cancel",
                WorkManager.getInstance(applicationContext).createCancelPendingIntent(id),
            )
            .build()

        val notificationId = downloadNotificationId(bookId, partIndex)
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    private fun openAppPendingIntent(bookId: String, partIndex: Int): PendingIntent {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or immutablePendingIntentFlag()
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("open_downloads", true)
            putExtra("download_book_id", bookId)
            putExtra("download_part_index", partIndex)
        }
        return PendingIntent.getActivity(applicationContext, downloadNotificationId(bookId, partIndex), intent, flags)
    }

    private fun downloadNotificationTitle(prefix: String, displayTitle: String?): String =
        displayTitle?.trim()?.takeIf { it.isNotBlank() }?.let { "$prefix: ${it.take(80)}" } ?: prefix

    private fun immutablePendingIntentFlag(): Int = if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0

    private fun ensureDownloadChannel(nm: NotificationManager, channelId: String) {
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(channelId) == null) {
            val ch = NotificationChannel(channelId, "Downloads", NotificationManager.IMPORTANCE_LOW)
            nm.createNotificationChannel(ch)
        }
    }

    private fun downloadNotificationId(bookId: String, partIndex: Int): Int {
        val raw = (bookId.hashCode() * 31) + partIndex
        return 1001 + (raw and 0x7FFF)
    }

    private fun parseContentRangeTotal(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        val totalPart = value.substringAfter('/', missingDelimiterValue = "").trim()
        if (totalPart.isBlank() || totalPart == "*") return null
        return totalPart.toLongOrNull()?.takeIf { it > 0L }
    }

    private fun percent(bytesDownloaded: Long, totalBytes: Long): Int =
        if (totalBytes > 0L) ((bytesDownloaded.coerceAtLeast(0L) * 100L) / max(1L, totalBytes)).toInt().coerceIn(0, 100) else 0

    private class DownloadCanceledException : IllegalStateException("Download canceled.")

    private class HttpDownloadException(
        val userMessage: String,
        technical: String,
        val retryable: Boolean,
        val totalBytes: Long = -1L,
    ) : IOException(technical)

    private companion object {
        private const val INPUT_BOOK_ID = "book_id"
        private const val INPUT_URL = "url"
        private const val INPUT_EXT = "ext"
        private const val INPUT_PART_INDEX = "part_index"
        private const val INPUT_DISPLAY_TITLE = "display_title"
        private const val PART_SUFFIX = ".part"
        private const val DOWNLOAD_CHANNEL_ID = "downloads"
        private const val CONNECT_TIMEOUT_MS = 20_000
        private const val READ_TIMEOUT_MS = 60_000
        private const val BUFFER_BYTES = 256 * 1024
        private const val PROGRESS_GRANULARITY_BYTES = 1L * 1024L * 1024L
        private const val STORAGE_SAFETY_MARGIN_BYTES = 25L * 1024L * 1024L
        private const val HTTP_REQUEST_TIMEOUT = 408
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private const val HTTP_RANGE_NOT_SATISFIABLE = 416
    }
}
