@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package theeclecticdomain.lvarchiveplayer.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.StatFs
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import theeclecticdomain.lvarchiveplayer.core.AppPrefs
import theeclecticdomain.lvarchiveplayer.downloads.DownloadDatabase
import theeclecticdomain.lvarchiveplayer.downloads.DownloadManager
import theeclecticdomain.lvarchiveplayer.util.SnackbarManager
import theeclecticdomain.lvarchiveplayer.util.TempCachePolicy
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun StorageScreen(
    menuExpanded: Boolean,
    setMenuExpanded: (Boolean) -> Unit,
    onMenuHome: () -> Unit,
    onMenuTitles: () -> Unit,
    onMenuAuthors: () -> Unit,
    onMenuSaved: () -> Unit,
    onMenuQueue: () -> Unit = {},
    onMenuCollections: () -> Unit = {},
    onMenuHidden: () -> Unit = {},
    onMenuRecent: () -> Unit = {},
    onMenuDownloads: () -> Unit,
    onMenuGenres: () -> Unit = {},
    onMenuLanguages: () -> Unit = {},
    onMenuReaders: () -> Unit = {},
    onMenuDonate: () -> Unit,
    onMenuBackup: () -> Unit = {},
    onMenuDiagnostics: () -> Unit = {},
    onMenuSettings: () -> Unit,
    onMenuAbout: () -> Unit,
    onMenuDbInfo: () -> Unit,
    onBackHome: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf<StorageSnapshot?>(null) }
    var loading by remember { mutableStateOf(true) }

    suspend fun refresh() {
        loading = true
        snapshot = withContext(Dispatchers.IO) { buildStorageSnapshot(ctx) }
        loading = false
    }

    LaunchedEffect(Unit) {
        refresh()
        while (true) {
            delay(5_000L)
            refresh()
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LeftMenuButton(
                menuExpanded = menuExpanded,
                setMenuExpanded = setMenuExpanded,
                onMenuHome = onMenuHome,
                onMenuTitles = onMenuTitles,
                onMenuAuthors = onMenuAuthors,
                onMenuSaved = onMenuSaved,
                onMenuQueue = onMenuQueue,
                onMenuCollections = onMenuCollections,
                onMenuHidden = onMenuHidden,
                onMenuRecent = onMenuRecent,
                onMenuDownloads = onMenuDownloads,
                onMenuGenres = onMenuGenres,
                onMenuLanguages = onMenuLanguages,
                onMenuReaders = onMenuReaders,
                onMenuDonate = onMenuDonate,
                onMenuBackup = onMenuBackup,
                onMenuDiagnostics = onMenuDiagnostics,
                onMenuSettings = onMenuSettings,
                onMenuAbout = onMenuAbout,
                onMenuDbInfo = onMenuDbInfo,
            )
            Spacer(Modifier.width(8.dp))
            Text("Storage", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.weight(1f))
            OutlinedButton(onClick = onBackHome) { Text("Back") }
        }

        Spacer(Modifier.height(12.dp))

        if (loading && snapshot == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            return@Column
        }

        val current = snapshot ?: return@Column

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                StorageOverviewCard(current)
            }
            item {
                DownloadStorageBreakdownCard(current)
            }
            item {
                AppStorageBreakdownCard(current)
            }
            item {
                StorageCleanupCard(
                    snapshot = current,
                    onRefresh = { scope.launch { refresh() } },
                    onOpenSystemStorage = { openSystemAppStorage(ctx) },
                    onClearCompletedAudiobooks = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                clearCompletedDownloads(ctx, DownloadDatabase.MEDIA_KIND_AUDIOBOOK)
                            }
                            refresh()
                            SnackbarManager.show("Completed audiobook downloads deleted")
                        }
                    },
                    onClearCompletedBooks = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                clearCompletedDownloads(ctx, DownloadDatabase.MEDIA_KIND_BOOK)
                            }
                            refresh()
                            SnackbarManager.show("Completed book downloads deleted")
                        }
                    },
                    onClearProblemRows = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                DownloadDatabase.clearStatuses(
                                    ctx,
                                    setOf(
                                        DownloadDatabase.STATUS_FAILED,
                                        DownloadDatabase.STATUS_MISSING_FILE,
                                        DownloadDatabase.STATUS_CANCELLED,
                                    ),
                                )
                            }
                            refresh()
                            SnackbarManager.show("Download problem rows cleared")
                        }
                    },
                    onClearPartialFiles = {
                        scope.launch {
                            val removed = withContext(Dispatchers.IO) { deletePartialDownloadFiles(ctx) }
                            refresh()
                            SnackbarManager.show("Removed ${removed.count} partial files (${TempCachePolicy.formatBytes(removed.bytes)})")
                        }
                    },
                    onDeleteAllDownloads = {
                        scope.launch {
                            withContext(Dispatchers.IO) { DownloadManager.clearAllDownloads(ctx) }
                            refresh()
                            SnackbarManager.show("All tracked downloads deleted")
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun StorageOverviewCard(snapshot: StorageSnapshot) {
    val usedFraction = if (snapshot.deviceTotalBytes > 0L) {
        ((snapshot.deviceTotalBytes - snapshot.deviceAvailableBytes).toFloat() / snapshot.deviceTotalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Device storage", style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(progress = { usedFraction }, modifier = Modifier.fillMaxWidth())
            Text(
                "Free: ${TempCachePolicy.formatBytes(snapshot.deviceAvailableBytes)} • Total: ${TempCachePolicy.formatBytes(snapshot.deviceTotalBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "LV Archive Player app data: ${TempCachePolicy.formatBytes(snapshot.appSpecificBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DownloadStorageBreakdownCard(snapshot: StorageSnapshot) {
    val ctx = LocalContext.current
    val networkMode = AppPrefs.downloadNetworkMode(ctx)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Downloads", style = MaterialTheme.typography.titleMedium)
            Text(
                "Network policy: ${networkMode.label}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            StorageMetricRow("Tracked download files", snapshot.trackedDownloadBytes)
            StorageMetricRow("Audiobooks", snapshot.trackedAudiobookBytes)
            StorageMetricRow("Books", snapshot.trackedBookBytes)
            StorageMetricRow("Active / queued bytes", snapshot.activeDownloadBytes)
            StorageMetricRow("Partial .part files", snapshot.partialFileBytes)
            Text(
                "Rows: ${snapshot.downloadRowCount} • Completed: ${snapshot.completedRowCount} • Active: ${snapshot.activeRowCount} • Needs attention: ${snapshot.problemRowCount}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AppStorageBreakdownCard(snapshot: StorageSnapshot) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("App-specific storage", style = MaterialTheme.typography.titleMedium)
            StorageMetricRow("Internal files", snapshot.internalFilesBytes)
            StorageMetricRow("Internal cache", snapshot.internalCacheBytes)
            StorageMetricRow("Databases", snapshot.databaseBytes)
            StorageMetricRow("No-backup files", snapshot.noBackupBytes)
            StorageMetricRow("External app-specific files", snapshot.externalAppSpecificBytes)
            Text(
                "Downloaded audio is stored under app cache; downloaded books are stored under app files.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StorageCleanupCard(
    snapshot: StorageSnapshot,
    onRefresh: () -> Unit,
    onOpenSystemStorage: () -> Unit,
    onClearCompletedAudiobooks: () -> Unit,
    onClearCompletedBooks: () -> Unit,
    onClearProblemRows: () -> Unit,
    onClearPartialFiles: () -> Unit,
    onDeleteAllDownloads: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Storage actions", style = MaterialTheme.typography.titleMedium)
            Text(
                "Cleanup uses downloads.db only. It does not scan old untracked legacy downloads.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onRefresh, modifier = Modifier.weight(1f)) { Text("Refresh") }
                OutlinedButton(onClick = onOpenSystemStorage, modifier = Modifier.weight(1f)) { Text("System") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onClearCompletedAudiobooks,
                    enabled = snapshot.trackedAudiobookBytes > 0L,
                    modifier = Modifier.weight(1f),
                ) { Text("Clear audio") }
                OutlinedButton(
                    onClick = onClearCompletedBooks,
                    enabled = snapshot.trackedBookBytes > 0L,
                    modifier = Modifier.weight(1f),
                ) { Text("Clear books") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onClearProblemRows,
                    enabled = snapshot.problemRowCount > 0,
                    modifier = Modifier.weight(1f),
                ) { Text("Clear errors") }
                OutlinedButton(
                    onClick = onClearPartialFiles,
                    enabled = snapshot.partialFileBytes > 0L && snapshot.activeRowCount == 0,
                    modifier = Modifier.weight(1f),
                ) { Text("Clear partials") }
            }
            OutlinedButton(
                onClick = onDeleteAllDownloads,
                enabled = snapshot.downloadRowCount > 0 || snapshot.trackedDownloadBytes > 0L,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Delete all tracked downloads") }
        }
    }
}

@Composable
private fun StorageMetricRow(label: String, bytes: Long) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = TempCachePolicy.formatBytes(bytes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private data class StorageSnapshot(
    val deviceAvailableBytes: Long,
    val deviceTotalBytes: Long,
    val appSpecificBytes: Long,
    val internalFilesBytes: Long,
    val internalCacheBytes: Long,
    val noBackupBytes: Long,
    val databaseBytes: Long,
    val externalAppSpecificBytes: Long,
    val trackedDownloadBytes: Long,
    val trackedAudiobookBytes: Long,
    val trackedBookBytes: Long,
    val activeDownloadBytes: Long,
    val partialFileBytes: Long,
    val downloadRowCount: Int,
    val completedRowCount: Int,
    val activeRowCount: Int,
    val problemRowCount: Int,
)

private data class PartialCleanupResult(val count: Int, val bytes: Long)

private fun buildStorageSnapshot(context: Context): StorageSnapshot {
    DownloadDatabase.ensureCreated(context)
    val records = DownloadDatabase.listAllRecords(context)
    val stat = runCatching { StatFs(context.filesDir.absolutePath) }.getOrNull()
    val internalFilesBytes = directoryBytes(context.filesDir)
    val internalCacheBytes = directoryBytes(context.cacheDir)
    val noBackupBytes = directoryBytes(context.noBackupFilesDir)
    val databaseBytes = databaseBytes(context)
    val externalBytes = context.getExternalFilesDirs(null).filterNotNull().sumOf { directoryBytes(it) } +
        context.externalCacheDirs.filterNotNull().sumOf { directoryBytes(it) }

    val completedRecords = records.filter { it.status == DownloadDatabase.STATUS_COMPLETED }
    val trackedAudiobookBytes = completedRecords
        .filter { it.mediaKind == DownloadDatabase.MEDIA_KIND_AUDIOBOOK }
        .sumOf { verifiedRecordBytes(it) }
    val trackedBookBytes = completedRecords
        .filter { it.mediaKind == DownloadDatabase.MEDIA_KIND_BOOK }
        .sumOf { verifiedRecordBytes(it) }
    val activeBytes = records
        .filter { it.status in storageActiveStatuses }
        .sumOf { it.bytesDownloaded.coerceAtLeast(0L) }
    val partialBytes = partialDownloadFiles(context).sumOf { it.length().coerceAtLeast(0L) }

    val appSpecificBytes = internalFilesBytes + internalCacheBytes + noBackupBytes + databaseBytes + externalBytes

    return StorageSnapshot(
        deviceAvailableBytes = stat?.availableBytes ?: 0L,
        deviceTotalBytes = stat?.totalBytes ?: 0L,
        appSpecificBytes = appSpecificBytes,
        internalFilesBytes = internalFilesBytes,
        internalCacheBytes = internalCacheBytes,
        noBackupBytes = noBackupBytes,
        databaseBytes = databaseBytes,
        externalAppSpecificBytes = externalBytes,
        trackedDownloadBytes = trackedAudiobookBytes + trackedBookBytes,
        trackedAudiobookBytes = trackedAudiobookBytes,
        trackedBookBytes = trackedBookBytes,
        activeDownloadBytes = activeBytes,
        partialFileBytes = partialBytes,
        downloadRowCount = records.size,
        completedRowCount = completedRecords.size,
        activeRowCount = records.count { it.status in storageActiveStatuses },
        problemRowCount = records.count { it.status in storageProblemStatuses },
    )
}

private val storageActiveStatuses = setOf(
    DownloadDatabase.STATUS_RUNNING,
    DownloadDatabase.STATUS_QUEUED,
    DownloadDatabase.STATUS_WAITING_FOR_WIFI,
)

private val storageProblemStatuses = setOf(
    DownloadDatabase.STATUS_FAILED,
    DownloadDatabase.STATUS_MISSING_FILE,
    DownloadDatabase.STATUS_CANCELLED,
)

private fun verifiedRecordBytes(record: DownloadDatabase.DownloadRecord): Long {
    val path = record.localPath?.takeIf { it.isNotBlank() } ?: return record.bytesDownloaded.coerceAtLeast(0L)
    val file = File(path)
    return if (file.exists() && file.isFile) file.length().coerceAtLeast(0L) else 0L
}

private fun clearCompletedDownloads(context: Context, mediaKind: String) {
    DownloadDatabase.listAllRecords(context)
        .filter { it.mediaKind == mediaKind }
        .groupBy { it.workId }
        .filterValues { records -> records.isNotEmpty() && records.all { it.status == DownloadDatabase.STATUS_COMPLETED } }
        .keys
        .forEach { workId -> DownloadManager.deleteTrackedWork(context, mediaKind, workId) }
}

private fun deletePartialDownloadFiles(context: Context): PartialCleanupResult {
    var count = 0
    var bytes = 0L
    partialDownloadFiles(context).forEach { file ->
        val len = file.length().coerceAtLeast(0L)
        if (runCatching { file.delete() }.getOrDefault(false)) {
            count += 1
            bytes += len
        }
    }
    return PartialCleanupResult(count, bytes)
}

private fun partialDownloadFiles(context: Context): List<File> {
    val roots = listOf(
        File(context.cacheDir, "audiobooks"),
        File(context.filesDir, "epubs"),
        File(context.filesDir, "ebooks_cache"),
    )
    return roots
        .filter { it.exists() }
        .flatMap { root ->
            root.walkTopDown().filter { it.isFile && it.name.endsWith(".part", ignoreCase = true) }.toList()
        }
}

private fun databaseBytes(context: Context): Long {
    return context.databaseList().sumOf { name ->
        val db = context.getDatabasePath(name)
        listOf(db, File(db.absolutePath + "-wal"), File(db.absolutePath + "-shm"))
            .sumOf { if (it.exists() && it.isFile) it.length().coerceAtLeast(0L) else 0L }
    }
}

private fun directoryBytes(dir: File?): Long {
    if (dir == null || !dir.exists()) return 0L
    return runCatching {
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length().coerceAtLeast(0L) }
    }.getOrDefault(0L)
}

private fun openSystemAppStorage(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.parse("package:${context.packageName}")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
        .onFailure { SnackbarManager.show("Could not open Android app storage settings") }
}
