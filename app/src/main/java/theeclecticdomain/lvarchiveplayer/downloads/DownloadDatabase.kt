package theeclecticdomain.lvarchiveplayer.downloads

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import theeclecticdomain.lvarchiveplayer.util.AppErrorReporter
import java.io.File

/**
 * App-local download state database.
 *
 * This is intentionally separate from the large bundled catalog databases:
 * catalog.db/book_text.db are replaceable read-only catalog assets, while downloads.db is
 * user/device state that must survive catalog refreshes and app restarts.
 */
object DownloadDatabase {
    const val MEDIA_KIND_AUDIOBOOK = "audiobook"
    const val MEDIA_KIND_BOOK = "book"

    const val STATUS_QUEUED = "queued"
    const val STATUS_WAITING_FOR_WIFI = "waiting_for_wifi"
    const val STATUS_RUNNING = "running"
    const val STATUS_COMPLETED = "completed"
    const val STATUS_FAILED = "failed"
    const val STATUS_MISSING_FILE = "missing_file"
    const val STATUS_CANCELLED = "cancelled"

    private const val DATABASE_NAME = "downloads.db"
    private const val DATABASE_VERSION = 2
    private const val TABLE = "download_items"

    private const val COL_ID = "id"
    private const val COL_MEDIA_KIND = "media_kind"
    private const val COL_WORK_ID = "work_id"
    private const val COL_SOURCE_TYPE = "source_type"
    private const val COL_PART_INDEX = "part_index"
    private const val COL_SOURCE_URL = "source_url"
    private const val COL_LOCAL_PATH = "local_path"
    private const val COL_STATUS = "status"
    private const val COL_BYTES_DOWNLOADED = "bytes_downloaded"
    private const val COL_TOTAL_BYTES = "total_bytes"
    private const val COL_CREATED_AT_MS = "created_at_ms"
    private const val COL_UPDATED_AT_MS = "updated_at_ms"
    private const val COL_COMPLETED_AT_MS = "completed_at_ms"
    private const val COL_FAILURE_MESSAGE = "failure_message"
    private const val COL_WORK_REQUEST_ID = "work_request_id"
    private const val COL_DISPLAY_TITLE = "display_title"

    data class DownloadRecord(
        val id: String,
        val mediaKind: String,
        val workId: String,
        val sourceType: String,
        val partIndex: Int,
        val sourceUrl: String?,
        val localPath: String?,
        val status: String,
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val createdAtMs: Long,
        val updatedAtMs: Long,
        val completedAtMs: Long?,
        val failureMessage: String?,
        val workRequestId: String?,
        val displayTitle: String?,
    )

    @Volatile
    private var helper: Helper? = null

    private fun helper(context: Context): Helper {
        val existing = helper
        if (existing != null) return existing
        return synchronized(this) {
            helper ?: Helper(context.applicationContext).also { helper = it }
        }
    }

    fun ensureCreated(context: Context) {
        runSafely(context, "ensureCreated") {
            helper(context).writableDatabase
        }
    }

    fun recordQueued(
        context: Context,
        mediaKind: String,
        workId: String,
        sourceType: String,
        partIndex: Int,
        sourceUrl: String?,
        localPath: String?,
        workRequestId: String? = null,
        displayTitle: String? = null,
    ) {
        upsertState(
            context = context,
            mediaKind = mediaKind,
            workId = workId,
            sourceType = sourceType,
            partIndex = partIndex,
            sourceUrl = sourceUrl,
            localPath = localPath,
            status = STATUS_QUEUED,
            bytesDownloaded = 0L,
            totalBytes = -1L,
            completedAtMs = null,
            failureMessage = null,
            workRequestId = workRequestId,
            displayTitle = displayTitle,
        )
    }

    fun recordWaitingForWifi(
        context: Context,
        mediaKind: String,
        workId: String,
        sourceType: String,
        partIndex: Int,
        sourceUrl: String?,
        localPath: String? = null,
        workRequestId: String? = null,
        displayTitle: String? = null,
    ) {
        upsertState(
            context = context,
            mediaKind = mediaKind,
            workId = workId,
            sourceType = sourceType,
            partIndex = partIndex,
            sourceUrl = sourceUrl,
            localPath = localPath,
            status = STATUS_WAITING_FOR_WIFI,
            bytesDownloaded = 0L,
            totalBytes = -1L,
            completedAtMs = null,
            failureMessage = null,
            workRequestId = workRequestId,
            displayTitle = displayTitle,
        )
    }

    fun recordRunning(
        context: Context,
        mediaKind: String,
        workId: String,
        sourceType: String,
        partIndex: Int,
        sourceUrl: String?,
        localPath: String?,
        totalBytes: Long = -1L,
        bytesDownloadedForRunningStart: Long = 0L,
        workRequestId: String? = null,
        displayTitle: String? = null,
    ) {
        upsertState(
            context = context,
            mediaKind = mediaKind,
            workId = workId,
            sourceType = sourceType,
            partIndex = partIndex,
            sourceUrl = sourceUrl,
            localPath = localPath,
            status = STATUS_RUNNING,
            bytesDownloaded = bytesDownloadedForRunningStart.coerceAtLeast(0L),
            totalBytes = totalBytes,
            completedAtMs = null,
            failureMessage = null,
            workRequestId = workRequestId,
            displayTitle = displayTitle,
        )
    }

    fun recordProgress(
        context: Context,
        mediaKind: String,
        workId: String,
        sourceType: String,
        partIndex: Int,
        bytesDownloaded: Long,
        totalBytes: Long,
        sourceUrl: String? = null,
        localPath: String? = null,
        displayTitle: String? = null,
    ) {
        runSafely(context, "recordProgress") {
            val db = helper(context).writableDatabase
            val now = System.currentTimeMillis()
            val values = ContentValues().apply {
                put(COL_STATUS, STATUS_RUNNING)
                put(COL_BYTES_DOWNLOADED, bytesDownloaded.coerceAtLeast(0L))
                put(COL_TOTAL_BYTES, totalBytes)
                put(COL_UPDATED_AT_MS, now)
                sourceUrl?.let { put(COL_SOURCE_URL, it) }
                localPath?.let { put(COL_LOCAL_PATH, it) }
                cleanDisplayTitle(displayTitle)?.let { put(COL_DISPLAY_TITLE, it) }
            }
            val id = recordId(mediaKind, workId, sourceType, partIndex)
            if (existingStatus(db, id) == STATUS_CANCELLED) return@runSafely
            val rows = db.update(TABLE, values, "$COL_ID=? AND $COL_STATUS<>?", arrayOf(id, STATUS_CANCELLED))
            if (rows <= 0) {
                upsertStateLocked(
                    db = db,
                    mediaKind = mediaKind,
                    workId = workId,
                    sourceType = sourceType,
                    partIndex = partIndex,
                    sourceUrl = sourceUrl,
                    localPath = localPath,
                    status = STATUS_RUNNING,
                    bytesDownloaded = bytesDownloaded,
                    totalBytes = totalBytes,
                    completedAtMs = null,
                    failureMessage = null,
                    workRequestId = null,
                    displayTitle = displayTitle,
                    now = now,
                )
            }
        }
    }

    fun recordCompleted(
        context: Context,
        mediaKind: String,
        workId: String,
        sourceType: String,
        partIndex: Int,
        sourceUrl: String?,
        localPath: String?,
        bytesDownloaded: Long,
        totalBytes: Long = bytesDownloaded,
        workRequestId: String? = null,
        displayTitle: String? = null,
    ) {
        val now = System.currentTimeMillis()
        upsertState(
            context = context,
            mediaKind = mediaKind,
            workId = workId,
            sourceType = sourceType,
            partIndex = partIndex,
            sourceUrl = sourceUrl,
            localPath = localPath,
            status = STATUS_COMPLETED,
            bytesDownloaded = bytesDownloaded.coerceAtLeast(0L),
            totalBytes = totalBytes,
            completedAtMs = now,
            failureMessage = null,
            workRequestId = workRequestId,
            displayTitle = displayTitle,
        )
    }

    fun recordFailed(
        context: Context,
        mediaKind: String,
        workId: String,
        sourceType: String,
        partIndex: Int,
        sourceUrl: String?,
        localPath: String? = null,
        failureMessage: String?,
        bytesDownloaded: Long = 0L,
        totalBytes: Long = -1L,
        workRequestId: String? = null,
        displayTitle: String? = null,
    ) {
        upsertState(
            context = context,
            mediaKind = mediaKind,
            workId = workId,
            sourceType = sourceType,
            partIndex = partIndex,
            sourceUrl = sourceUrl,
            localPath = localPath,
            status = STATUS_FAILED,
            bytesDownloaded = bytesDownloaded.coerceAtLeast(0L),
            totalBytes = totalBytes,
            completedAtMs = null,
            failureMessage = failureMessage?.take(500),
            workRequestId = workRequestId,
            displayTitle = displayTitle,
        )
    }

    fun recordCancelled(
        context: Context,
        mediaKind: String,
        workId: String,
        sourceType: String,
        partIndex: Int,
        sourceUrl: String? = null,
        localPath: String? = null,
        workRequestId: String? = null,
        displayTitle: String? = null,
    ) {
        runSafely(context, "recordCancelled") {
            val db = helper(context).writableDatabase
            val now = System.currentTimeMillis()
            val id = recordId(mediaKind, workId, sourceType, partIndex)
            val values = ContentValues().apply {
                put(COL_STATUS, STATUS_CANCELLED)
                put(COL_UPDATED_AT_MS, now)
                putNull(COL_COMPLETED_AT_MS)
                put(COL_FAILURE_MESSAGE, "Canceled by user.")
                sourceUrl?.let { put(COL_SOURCE_URL, it) }
                localPath?.let { put(COL_LOCAL_PATH, it) }
                workRequestId?.let { put(COL_WORK_REQUEST_ID, it) }
                cleanDisplayTitle(displayTitle)?.let { put(COL_DISPLAY_TITLE, it) }
            }
            val rows = db.update(TABLE, values, "$COL_ID=?", arrayOf(id))
            if (rows <= 0) {
                upsertStateLocked(
                    db = db,
                    mediaKind = mediaKind,
                    workId = workId,
                    sourceType = sourceType,
                    partIndex = partIndex,
                    sourceUrl = sourceUrl,
                    localPath = localPath,
                    status = STATUS_CANCELLED,
                    bytesDownloaded = 0L,
                    totalBytes = -1L,
                    completedAtMs = null,
                    failureMessage = "Canceled by user.",
                    workRequestId = workRequestId,
                    displayTitle = displayTitle,
                    now = now,
                )
            }
        }
    }

    fun isCancelled(
        context: Context,
        mediaKind: String,
        workId: String,
        sourceType: String,
        partIndex: Int,
    ): Boolean {
        var cancelled = false
        runSafely(context, "isCancelled") {
            val db = helper(context).readableDatabase
            db.query(
                TABLE,
                arrayOf(COL_STATUS),
                "$COL_ID=?",
                arrayOf(recordId(mediaKind, workId, sourceType, partIndex)),
                null,
                null,
                null,
                "1",
            ).use { cursor ->
                cancelled = cursor.moveToFirst() && cursor.getString(0) == STATUS_CANCELLED
            }
        }
        return cancelled
    }

    fun markMissingFile(
        context: Context,
        mediaKind: String,
        workId: String,
        sourceType: String,
        partIndex: Int,
    ) {
        runSafely(context, "markMissingFile") {
            val db = helper(context).writableDatabase
            val now = System.currentTimeMillis()
            val values = ContentValues().apply {
                put(COL_STATUS, STATUS_MISSING_FILE)
                put(COL_UPDATED_AT_MS, now)
                putNull(COL_COMPLETED_AT_MS)
                put(COL_FAILURE_MESSAGE, "Local download file is missing.")
            }
            db.update(TABLE, values, "$COL_ID=?", arrayOf(recordId(mediaKind, workId, sourceType, partIndex)))
        }
    }

    fun listCompletedWorkIds(context: Context, mediaKind: String): Set<String> {
        val ids = linkedSetOf<String>()
        val stale = mutableListOf<DownloadRecord>()
        runSafely(context, "listCompletedWorkIds") {
            val db = helper(context).readableDatabase
            db.query(
                TABLE,
                null,
                "$COL_MEDIA_KIND=? AND $COL_STATUS=?",
                arrayOf(mediaKind, STATUS_COMPLETED),
                null,
                null,
                "$COL_UPDATED_AT_MS DESC",
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val record = cursor.toDownloadRecord()
                    val path = record.localPath
                    if (!path.isNullOrBlank() && File(path).exists() && File(path).length() > 0L) {
                        ids.add(record.workId)
                    } else {
                        stale.add(record)
                    }
                }
            }
        }
        stale.forEach { markMissingFile(context, it.mediaKind, it.workId, it.sourceType, it.partIndex) }
        return ids
    }

    fun listAllRecords(context: Context): List<DownloadRecord> {
        val out = mutableListOf<DownloadRecord>()
        val stale = mutableListOf<DownloadRecord>()
        runSafely(context, "listAllRecords") {
            val db = helper(context).readableDatabase
            db.query(
                TABLE,
                null,
                null,
                null,
                null,
                null,
                "CASE $COL_STATUS " +
                    "WHEN '$STATUS_RUNNING' THEN 0 " +
                    "WHEN '$STATUS_QUEUED' THEN 1 " +
                    "WHEN '$STATUS_WAITING_FOR_WIFI' THEN 2 " +
                    "WHEN '$STATUS_FAILED' THEN 3 " +
                    "WHEN '$STATUS_MISSING_FILE' THEN 4 " +
                    "WHEN '$STATUS_CANCELLED' THEN 5 " +
                    "ELSE 6 END ASC, $COL_UPDATED_AT_MS DESC",
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val record = cursor.toDownloadRecord()
                    val path = record.localPath
                    if (record.status == STATUS_COMPLETED &&
                        !path.isNullOrBlank() &&
                        (!File(path).exists() || File(path).length() <= 0L)
                    ) {
                        stale.add(record)
                        out.add(
                            record.copy(
                                status = STATUS_MISSING_FILE,
                                completedAtMs = null,
                                failureMessage = "Local download file is missing."
                            )
                        )
                    } else {
                        out.add(record)
                    }
                }
            }
        }
        stale.forEach { markMissingFile(context, it.mediaKind, it.workId, it.sourceType, it.partIndex) }
        return out
    }

    fun listRecordsForWork(context: Context, mediaKind: String, workId: String): List<DownloadRecord> {
        val out = mutableListOf<DownloadRecord>()
        runSafely(context, "listRecordsForWork") {
            val db = helper(context).readableDatabase
            db.query(
                TABLE,
                null,
                "$COL_MEDIA_KIND=? AND $COL_WORK_ID=?",
                arrayOf(mediaKind, workId),
                null,
                null,
                "$COL_SOURCE_TYPE ASC, $COL_PART_INDEX ASC",
            ).use { cursor ->
                while (cursor.moveToNext()) out.add(cursor.toDownloadRecord())
            }
        }
        return out
    }

    fun deleteByWorkId(context: Context, mediaKind: String, workId: String) {
        runSafely(context, "deleteByWorkId") {
            helper(context).writableDatabase.delete(
                TABLE,
                "$COL_MEDIA_KIND=? AND $COL_WORK_ID=?",
                arrayOf(mediaKind, workId),
            )
        }
    }

    fun deleteByLocalPath(context: Context, localPath: String) {
        runSafely(context, "deleteByLocalPath") {
            helper(context).writableDatabase.delete(TABLE, "$COL_LOCAL_PATH=?", arrayOf(localPath))
        }
    }

    fun clearMediaKind(context: Context, mediaKind: String) {
        runSafely(context, "clearMediaKind") {
            helper(context).writableDatabase.delete(TABLE, "$COL_MEDIA_KIND=?", arrayOf(mediaKind))
        }
    }

    fun clearAll(context: Context) {
        runSafely(context, "clearAll") {
            helper(context).writableDatabase.delete(TABLE, null, null)
        }
    }

    fun clearStatuses(context: Context, statuses: Set<String>) {
        if (statuses.isEmpty()) return
        runSafely(context, "clearStatuses") {
            val placeholders = statuses.joinToString(",") { "?" }
            helper(context).writableDatabase.delete(
                TABLE,
                "$COL_STATUS IN ($placeholders)",
                statuses.toTypedArray(),
            )
        }
    }

    private fun upsertState(
        context: Context,
        mediaKind: String,
        workId: String,
        sourceType: String,
        partIndex: Int,
        sourceUrl: String?,
        localPath: String?,
        status: String,
        bytesDownloaded: Long,
        totalBytes: Long,
        completedAtMs: Long?,
        failureMessage: String?,
        workRequestId: String?,
        displayTitle: String? = null,
    ) {
        runSafely(context, "upsertState") {
            val db = helper(context).writableDatabase
            upsertStateLocked(
                db = db,
                mediaKind = mediaKind,
                workId = workId,
                sourceType = sourceType,
                partIndex = partIndex,
                sourceUrl = sourceUrl,
                localPath = localPath,
                status = status,
                bytesDownloaded = bytesDownloaded,
                totalBytes = totalBytes,
                completedAtMs = completedAtMs,
                failureMessage = failureMessage,
                workRequestId = workRequestId,
                displayTitle = displayTitle,
                now = System.currentTimeMillis(),
            )
        }
    }

    private fun upsertStateLocked(
        db: SQLiteDatabase,
        mediaKind: String,
        workId: String,
        sourceType: String,
        partIndex: Int,
        sourceUrl: String?,
        localPath: String?,
        status: String,
        bytesDownloaded: Long,
        totalBytes: Long,
        completedAtMs: Long?,
        failureMessage: String?,
        workRequestId: String?,
        displayTitle: String? = null,
        now: Long,
    ) {
        val id = recordId(mediaKind, workId, sourceType, partIndex)
        val createdAt = existingCreatedAt(db, id) ?: now
        val values = ContentValues().apply {
            put(COL_ID, id)
            put(COL_MEDIA_KIND, mediaKind)
            put(COL_WORK_ID, workId)
            put(COL_SOURCE_TYPE, sourceType)
            put(COL_PART_INDEX, partIndex)
            put(COL_SOURCE_URL, sourceUrl)
            put(COL_LOCAL_PATH, localPath)
            put(COL_STATUS, status)
            put(COL_BYTES_DOWNLOADED, bytesDownloaded.coerceAtLeast(0L))
            put(COL_TOTAL_BYTES, totalBytes)
            put(COL_CREATED_AT_MS, createdAt)
            put(COL_UPDATED_AT_MS, now)
            if (completedAtMs != null) put(COL_COMPLETED_AT_MS, completedAtMs) else putNull(COL_COMPLETED_AT_MS)
            put(COL_FAILURE_MESSAGE, failureMessage)
            put(COL_WORK_REQUEST_ID, workRequestId)
            cleanDisplayTitle(displayTitle)?.let { put(COL_DISPLAY_TITLE, it) }
        }
        val rows = db.update(TABLE, values, "$COL_ID=?", arrayOf(id))
        if (rows <= 0) {
            db.insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    private fun existingStatus(db: SQLiteDatabase, id: String): String? {
        db.query(
            TABLE,
            arrayOf(COL_STATUS),
            "$COL_ID=?",
            arrayOf(id),
            null,
            null,
            null,
            "1",
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }

    private fun existingCreatedAt(db: SQLiteDatabase, id: String): Long? {
        db.query(
            TABLE,
            arrayOf(COL_CREATED_AT_MS),
            "$COL_ID=?",
            arrayOf(id),
            null,
            null,
            null,
            "1",
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getLong(0) else null
        }
    }

    private fun cleanDisplayTitle(value: String?): String? =
        value?.trim()?.replace(Regex("\\s+"), " ")?.take(180)?.takeIf { it.isNotBlank() }

    private fun recordId(mediaKind: String, workId: String, sourceType: String, partIndex: Int): String =
        listOf(mediaKind, workId, sourceType, partIndex.toString()).joinToString(separator = "|")

    private inline fun runSafely(context: Context, operation: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            AppErrorReporter.report(
                context = context.applicationContext,
                userMessage = "Download database update failed.",
                technicalMessage = "operation=$operation",
                throwable = t,
                showSnackbar = false,
            )
        }
    }

    private fun Cursor.toDownloadRecord(): DownloadRecord {
        fun string(name: String): String? = getString(getColumnIndexOrThrow(name))
        fun optionalString(name: String): String? {
            val index = getColumnIndex(name)
            return if (index >= 0 && !isNull(index)) getString(index) else null
        }
        fun long(name: String): Long = getLong(getColumnIndexOrThrow(name))
        fun nullableLong(name: String): Long? {
            val index = getColumnIndexOrThrow(name)
            return if (isNull(index)) null else getLong(index)
        }
        fun int(name: String): Int = getInt(getColumnIndexOrThrow(name))

        return DownloadRecord(
            id = string(COL_ID).orEmpty(),
            mediaKind = string(COL_MEDIA_KIND).orEmpty(),
            workId = string(COL_WORK_ID).orEmpty(),
            sourceType = string(COL_SOURCE_TYPE).orEmpty(),
            partIndex = int(COL_PART_INDEX),
            sourceUrl = string(COL_SOURCE_URL),
            localPath = string(COL_LOCAL_PATH),
            status = string(COL_STATUS).orEmpty(),
            bytesDownloaded = long(COL_BYTES_DOWNLOADED),
            totalBytes = long(COL_TOTAL_BYTES),
            createdAtMs = long(COL_CREATED_AT_MS),
            updatedAtMs = long(COL_UPDATED_AT_MS),
            completedAtMs = nullableLong(COL_COMPLETED_AT_MS),
            failureMessage = string(COL_FAILURE_MESSAGE),
            workRequestId = string(COL_WORK_REQUEST_ID),
            displayTitle = optionalString(COL_DISPLAY_TITLE),
        )
    }

    private class Helper(context: Context) : SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {
        init {
            setWriteAheadLoggingEnabled(true)
        }

        override fun onConfigure(db: SQLiteDatabase) {
            super.onConfigure(db)
            db.setForeignKeyConstraintsEnabled(true)
        }

        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TABLE (
                    $COL_ID TEXT PRIMARY KEY NOT NULL,
                    $COL_MEDIA_KIND TEXT NOT NULL,
                    $COL_WORK_ID TEXT NOT NULL,
                    $COL_SOURCE_TYPE TEXT NOT NULL,
                    $COL_PART_INDEX INTEGER NOT NULL DEFAULT 0,
                    $COL_SOURCE_URL TEXT,
                    $COL_LOCAL_PATH TEXT,
                    $COL_STATUS TEXT NOT NULL,
                    $COL_BYTES_DOWNLOADED INTEGER NOT NULL DEFAULT 0,
                    $COL_TOTAL_BYTES INTEGER NOT NULL DEFAULT -1,
                    $COL_CREATED_AT_MS INTEGER NOT NULL,
                    $COL_UPDATED_AT_MS INTEGER NOT NULL,
                    $COL_COMPLETED_AT_MS INTEGER,
                    $COL_FAILURE_MESSAGE TEXT,
                    $COL_WORK_REQUEST_ID TEXT,
                    $COL_DISPLAY_TITLE TEXT
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS idx_download_items_unique_part " +
                    "ON $TABLE($COL_MEDIA_KIND, $COL_WORK_ID, $COL_SOURCE_TYPE, $COL_PART_INDEX)"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_download_items_status ON $TABLE($COL_STATUS, $COL_UPDATED_AT_MS)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_download_items_work ON $TABLE($COL_MEDIA_KIND, $COL_WORK_ID)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_download_items_local_path ON $TABLE($COL_LOCAL_PATH)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) {
                runCatching { db.execSQL("ALTER TABLE $TABLE ADD COLUMN $COL_DISPLAY_TITLE TEXT") }
            }
        }
    }
}
