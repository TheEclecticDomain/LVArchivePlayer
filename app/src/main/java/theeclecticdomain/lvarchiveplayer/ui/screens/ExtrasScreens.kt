package theeclecticdomain.lvarchiveplayer.ui.screens

import android.app.Activity
import android.net.Uri
import android.os.Build
import theeclecticdomain.lvarchiveplayer.BuildConfig
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import theeclecticdomain.lvarchiveplayer.core.AppPrefs
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogDb
import theeclecticdomain.lvarchiveplayer.data.user.BackupRestoreManager
import theeclecticdomain.lvarchiveplayer.data.user.UserLibrary
import theeclecticdomain.lvarchiveplayer.ui.components.BookRowCard
import theeclecticdomain.lvarchiveplayer.ui.components.EmptyState
import theeclecticdomain.lvarchiveplayer.ui.components.SkeletonBookRowList
import theeclecticdomain.lvarchiveplayer.ui.components.listItemAnim
import theeclecticdomain.lvarchiveplayer.util.SnackbarManager
import theeclecticdomain.lvarchiveplayer.util.TempCachePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * These are "extra" pages (queue/collections/hidden/etc.).
 *
 * MVP24 polish: these screens are now designed to be rendered INSIDE a Scaffold
 * (StandardScreenScaffold in MainActivity), so they do not render their own top titles.
 */

@Composable
fun QueueScreenContent(
    onOpenBook: (String) -> Unit,
    onPlayBook: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var q by remember { mutableStateOf(UserLibrary.QueueState()) }
    var rows by remember { mutableStateOf<List<CatalogDb.BookRow>>(emptyList()) }

    LaunchedEffect(Unit) {
        q = withContext(Dispatchers.IO) { UserLibrary.getQueue(context) }
    }

    LaunchedEffect(q.ids) {
        loading = true
        rows = withContext(Dispatchers.IO) { CatalogDb.rowsByIdsMainSafe(context, q.ids) }
        loading = false
    }

    Column(modifier.fillMaxSize().padding(16.dp)) {
        if (loading) {
            SkeletonBookRowList(count = 8)
            return
        }

        if (rows.isEmpty()) {
            EmptyState(
                title = "Nothing queued",
                message = "Add books from a book page using ‘Add to queue’."
            )
            return
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(rows, key = { it.id }) { r ->
                BookRowCard(
                    title = r.title,
                    subtitle = r.author,
                    meta = r.durationHint,
                    coverUrl = r.coverUrl,
                    fallbackIdentifier = r.id,
                    onClick = { onOpenBook(r.id) },
                    modifier = Modifier.listItemAnim(),
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onPlayBook(r.id) }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Play")
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    q = withContext(Dispatchers.IO) {
                                        UserLibrary.removeFromQueue(context, r.id)
                                        UserLibrary.getQueue(context)
                                    }
                                    SnackbarManager.show("Removed from queue")
                                }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove")
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun CollectionsScreenContent(
    onOpenCollection: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var collections by remember { mutableStateOf<List<String>>(emptyList()) }
    var renameTarget by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        scope.launch {
            collections = withContext(Dispatchers.IO) { UserLibrary.listCollections(context) }
        }
    }

    LaunchedEffect(Unit) {
        loading = true
        collections = withContext(Dispatchers.IO) { UserLibrary.listCollections(context) }
        loading = false
    }

    renameTarget?.let { originalName ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename collection") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This only changes the collection name shown in the app.")
                    OutlinedTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        singleLine = true,
                        label = { Text("Collection name") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = renameText.trim().isNotBlank(),
                    onClick = {
                        val newName = renameText.trim()
                        scope.launch {
                            val renamed = withContext(Dispatchers.IO) {
                                UserLibrary.renameCollection(context, originalName, newName)
                            }
                            renameTarget = null
                            renameText = ""
                            collections = withContext(Dispatchers.IO) { UserLibrary.listCollections(context) }
                            SnackbarManager.show(if (renamed) "Collection renamed" else "Collection not found")
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete collection?") },
            text = { Text("This removes the collection from your library. It does not delete any books or downloaded files.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { UserLibrary.deleteCollection(context, target) }
                            deleteTarget = null
                            collections = withContext(Dispatchers.IO) { UserLibrary.listCollections(context) }
                            SnackbarManager.show("Collection deleted")
                        }
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }

    Column(modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("New collection") },
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = {
                    val targetName = name.trim()
                    scope.launch {
                        withContext(Dispatchers.IO) { UserLibrary.createCollection(context, targetName) }
                        SnackbarManager.show("Collection created")
                        name = ""
                        collections = withContext(Dispatchers.IO) { UserLibrary.listCollections(context) }
                    }
                },
                enabled = name.isNotBlank()
            ) {
                Icon(Icons.Default.Add, contentDescription = "Create")
            }
        }

        Spacer(Modifier.height(12.dp))

        if (loading) {
            // A lightweight skeleton list (list items are simpler than book rows)
            SkeletonBookRowList(count = 6)
            return
        }

        if (collections.isEmpty()) {
            EmptyState(
                title = "No collections yet",
                message = "Create one above, then add books from a book page."
            )
            return
        }

        LazyColumn {
            items(collections, key = { it }) { c ->
                ListItem(
                    headlineContent = { Text(c, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        val count by produceState(initialValue = 0, c) {
                            value = withContext(Dispatchers.IO) { UserLibrary.collectionIds(context, c).size }
                        }
                        Text("$count books")
                    },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    renameTarget = c
                                    renameText = c
                                }
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = "Rename collection")
                            }
                            IconButton(onClick = { deleteTarget = c }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete collection")
                            }
                        }
                    },
                    modifier = Modifier.clickable { onOpenCollection(c) }
                )
                Divider()
            }
        }
    }
}

@Composable
fun CollectionDetailScreenContent(
    collectionName: String,
    onOpenBook: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf(true) }
    var rows by remember { mutableStateOf<List<CatalogDb.BookRow>>(emptyList()) }
    var removeTarget by remember { mutableStateOf<CatalogDb.BookRow?>(null) }
    var reloadVersion by remember { mutableStateOf(0) }

    LaunchedEffect(collectionName, reloadVersion) {
        loading = true
        rows = withContext(Dispatchers.IO) {
            val ids = UserLibrary.collectionIds(context, collectionName)
            CatalogDb.rowsByIdsMainSafe(context, ids)
        }
        loading = false
    }

    removeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            title = { Text("Remove from collection?") },
            text = { Text("Remove ‘${target.title}’ from $collectionName? The book and any downloaded files will stay in your library.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                UserLibrary.removeFromCollection(context, collectionName, target.id)
                            }
                            removeTarget = null
                            reloadVersion += 1
                            SnackbarManager.show("Removed from collection")
                        }
                    }
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { removeTarget = null }) { Text("Cancel") }
            }
        )
    }

    Column(modifier.fillMaxSize().padding(16.dp)) {
        Text(collectionName, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text("Open a book, or remove items from this collection.", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))

        if (loading) {
            SkeletonBookRowList(count = 8)
            return
        }

        if (rows.isEmpty()) {
            EmptyState(
                title = "Empty collection",
                message = "Add books from a book page."
            )
            return
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(rows, key = { it.id }) { r ->
                BookRowCard(
                    title = r.title,
                    subtitle = r.author,
                    meta = r.durationHint,
                    coverUrl = r.coverUrl,
                    fallbackIdentifier = r.id,
                    onClick = { onOpenBook(r.id) },
                    modifier = Modifier.listItemAnim(),
                    trailing = {
                        IconButton(onClick = { removeTarget = r }) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove from collection")
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun HiddenScreenContent(
    onOpenBook: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    var loading by remember { mutableStateOf(true) }
    var rows by remember { mutableStateOf<List<CatalogDb.BookRow>>(emptyList()) }

    LaunchedEffect(Unit) {
        loading = true
        rows = withContext(Dispatchers.IO) {
            val ids = AppPrefs.hiddenIds(context)
            CatalogDb.rowsByIdsMainSafe(context, ids)
        }
        loading = false
    }

    Column(modifier.fillMaxSize().padding(16.dp)) {
        if (loading) {
            SkeletonBookRowList(count = 8)
            return
        }

        if (rows.isEmpty()) {
            EmptyState(
                title = "No hidden books",
                message = "Hidden books will show up here so you can restore them anytime."
            )
            return
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(rows, key = { it.id }) { r ->
                BookRowCard(
                    title = r.title,
                    subtitle = r.author,
                    meta = r.durationHint,
                    coverUrl = r.coverUrl,
                    fallbackIdentifier = r.id,
                    onClick = { onOpenBook(r.id) },
                    modifier = Modifier.listItemAnim()
                )
            }
        }
    }
}

@Composable
fun DiagnosticsScreenContent(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lastError = remember { AppPrefs.lastError(context) }

    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        Text("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        Text("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        Spacer(Modifier.height(12.dp))
        Text("Last error", style = MaterialTheme.typography.titleMedium)
        Text(if (lastError.isBlank()) "(none)" else lastError)
    }
}

@Composable
fun BrowseValuesScreenContent(
    values: List<String>,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxSize().padding(16.dp)) {
        if (values.isEmpty()) {
            EmptyState(
                title = "No values",
                message = "No items were found for this category."
            )
            return
        }
        LazyColumn {
            items(values, key = { it }) { v ->
                ListItem(
                    headlineContent = { Text(v) },
                    modifier = Modifier.clickable { onPick(v) }
                )
                Divider()
            }
        }
    }
}

@Composable
fun SimpleBookListScreenContent(
    rows: List<CatalogDb.BookRow>,
    onOpenBook: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxSize().padding(16.dp)) {
        if (rows.isEmpty()) {
            EmptyState(
                title = "No results",
                message = "Try a different filter or search term."
            )
            return
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(rows, key = { it.id }) { r ->
                BookRowCard(
                    title = r.title,
                    subtitle = r.author,
                    meta = r.durationHint,
                    coverUrl = r.coverUrl,
                    fallbackIdentifier = r.id,
                    onClick = { onOpenBook(r.id) },
                    modifier = Modifier.listItemAnim()
                )
            }
        }
    }
}

@Composable
fun BackupRestoreScreenContent(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var lastActionMessage by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            runCatching {
                withContext(Dispatchers.IO) {
                    BackupRestoreManager.exportToUri(context, uri)
                }
            }.fold(
                onSuccess = { result ->
                    val summary = "Backup saved. ${TempCachePolicy.formatBytes(result.backupBytes)} written."
                    lastActionMessage = summary
                    SnackbarManager.show(summary)
                    summary
                },
                onFailure = { t ->
                    val summary = t.message ?: "Backup export failed."
                    lastActionMessage = summary
                    SnackbarManager.show(summary)
                    summary
                }
            )
            busy = false
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        pendingRestoreUri = uri
    }

    if (pendingRestoreUri != null) {
        AlertDialog(
            onDismissRequest = {
                if (!busy) pendingRestoreUri = null
            },
            confirmButton = {
                Button(
                    enabled = !busy,
                    onClick = {
                        val restoreUri = pendingRestoreUri ?: return@Button
                        scope.launch {
                            busy = true
                            val result = runCatching {
                                withContext(Dispatchers.IO) {
                                    BackupRestoreManager.restoreFromUri(context, restoreUri)
                                }
                            }
                            busy = false
                            pendingRestoreUri = null
                            result.fold(
                                onSuccess = {
                                    val summary = "Backup restored. Reloading your library and settings…"
                                    lastActionMessage = summary
                                    SnackbarManager.show(summary)
                                    (context as? Activity)?.recreate()
                                },
                                onFailure = { t ->
                                    val summary = t.message ?: "Restore failed."
                                    lastActionMessage = summary
                                    SnackbarManager.show(summary)
                                }
                            )
                        }
                    }
                ) {
                    Text(if (busy) "Restoring…" else "Restore")
                }
            },
            dismissButton = {
                OutlinedButton(
                    enabled = !busy,
                    onClick = { pendingRestoreUri = null }
                ) { Text("Cancel") }
            },
            title = { Text("Restore from backup?") },
            text = {
                Text(
                    "This replaces notes, bookmarks, progress, queue, My Library metadata, local pairings, and settings on this device with the selected backup. If the backup is invalid, nothing will be changed."
                )
            }
        )
    }

    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ElevatedCard {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Keep your library state safe", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Export a backup file you can keep offline. Restoring brings back saved items, notes, bookmarks, reading and listening progress, queue state, My Library metadata, local pairings, and UI settings.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Downloaded media files are not bundled into the backup. Local items are restored from their saved metadata, so Android may still ask you to re-import a local folder or file if its permission is no longer available.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        ElevatedCard {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Included in every backup", style = MaterialTheme.typography.titleSmall)
                Text("• Saved items, hidden items, queue, and collections")
                Text("• Notes, bookmarks, reading progress, and listening progress")
                Text("• My Library imports, local paired mappings, chapter metadata, and local cover art")
                Text("• Reader and player preferences, customization, and continue state")
                Text("• Backup schema versioning for safe future restores")
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            FilledTonalButton(
                enabled = !busy,
                onClick = { exportLauncher.launch(BackupRestoreManager.suggestedFileName()) },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.Backup, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (busy) "Working…" else "Export backup")
            }
            FilledTonalButton(
                enabled = !busy,
                onClick = { importLauncher.launch(arrayOf("application/json", "text/*", "*/*")) },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.Restore, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (busy) "Working…" else "Restore backup")
            }
        }

        lastActionMessage?.let { message ->
            OutlinedCard {
                Text(
                    message,
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        Spacer(Modifier.height(4.dp))
        Text(
            "Tip: keep at least one recent backup somewhere outside the phone before you clear app data or move to a new device.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
