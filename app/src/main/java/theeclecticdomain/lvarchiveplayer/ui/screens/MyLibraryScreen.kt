package theeclecticdomain.lvarchiveplayer.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import theeclecticdomain.lvarchiveplayer.core.AppPrefs
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogDb
import theeclecticdomain.lvarchiveplayer.data.catalog.BookTextDb
import theeclecticdomain.lvarchiveplayer.downloads.DownloadDatabase
import theeclecticdomain.lvarchiveplayer.local.LocalLibrary
import theeclecticdomain.lvarchiveplayer.navigation.StandardScreenScaffold
import theeclecticdomain.lvarchiveplayer.ui.components.CoverThumb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class MyLibraryTab(val title: String) {
    BOOKS("Books"),
    AUDIOBOOKS("Audiobooks"),
    MUSIC("Music")
}

private enum class LibraryEntryType {
    BOOK_TEXT,
    LIBRIVOX,
    LOCAL
}

private data class LibraryEntry(
    val id: String,
    val title: String,
    val subtitle: String?,
    val meta: String?,
    val coverUrl: String?,
    val fallbackIdentifier: String,
    val type: LibraryEntryType,
    val badges: List<String>,
    val localItem: LocalLibrary.Item? = null,
)

private data class LibraryRefreshSnapshot(
    val favoriteIds: Set<String>,
    val downloadedBookIds: Set<String>,
    val downloadedAudiobookIds: Set<String>,
    val bookTextRows: List<BookTextDb.BookRow>,
    val librivoxRows: List<CatalogDb.BookRow>,
    val localItems: List<LocalLibrary.Item>,
)

/**
 * Final user-facing library hub.
 *
 * The structure is content-first:
 * - Books
 * - Audiobooks
 * - Music
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyLibraryScreen(
    menuExpanded: Boolean,
    setMenuExpanded: (Boolean) -> Unit,
    onMenuHome: () -> Unit,
    onMenuMyLibrary: () -> Unit,
    onMenuTitles: () -> Unit,
    onMenuAuthors: () -> Unit,
    onMenuSaved: () -> Unit,
    onMenuQueue: () -> Unit,
    onMenuCollections: () -> Unit,
    onMenuHidden: () -> Unit,
    onMenuRecent: () -> Unit,
    onMenuDownloads: () -> Unit,
    onMenuGenres: () -> Unit,
    onMenuLanguages: () -> Unit,
    onMenuReaders: () -> Unit,
    onMenuDonate: () -> Unit,
    onMenuBackup: () -> Unit,
    onMenuDiagnostics: () -> Unit,
    onMenuSettings: () -> Unit,
    onMenuAbout: () -> Unit,
    onMenuDbInfo: () -> Unit,
    onOpenBook: (String) -> Unit,
    onOpenLocalItem: (String) -> Unit,
    onBackHome: () -> Unit
) {
    val ctx = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val libraryScope = rememberCoroutineScope()

    val tabs = remember { MyLibraryTab.entries }
    var tabIndex by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }

    var favoriteIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var downloadedBookIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var downloadedAudiobookIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var bookTextRows by remember { mutableStateOf<List<BookTextDb.BookRow>>(emptyList()) }
    var librivoxRows by remember { mutableStateOf<List<CatalogDb.BookRow>>(emptyList()) }
    var localItems by remember { mutableStateOf<List<LocalLibrary.Item>>(emptyList()) }

    var importing by remember { mutableStateOf(false) }
    var importStatus by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<LibraryEntry?>(null) }
    var renameText by remember { mutableStateOf("") }

    fun refreshLibrary() {
        libraryScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                val favorites = AppPrefs.favoriteIds(ctx)
                val favoriteSet = favorites.toSet()

                val favBookIds = favorites.filter { it.startsWith("pg_") }
                val favAudioIds = favorites.filter { it.startsWith("lv_") }

                val cachedBookIds = listDownloadedBookTextIds(ctx)
                val cachedAudioIds = listDownloadedAudiobookIds(ctx)

                val orderedBookIds = favBookIds + cachedBookIds.filterNot { it in favBookIds }
                val orderedAudioIds = favAudioIds + cachedAudioIds.filterNot { it in favAudioIds }

                LibraryRefreshSnapshot(
                    favoriteIds = favoriteSet,
                    downloadedBookIds = cachedBookIds,
                    downloadedAudiobookIds = cachedAudioIds,
                    bookTextRows = BookTextDb.rowsByIdsMainSafe(ctx, orderedBookIds),
                    librivoxRows = CatalogDb.rowsByIdsMainSafe(ctx, orderedAudioIds),
                    localItems = LocalLibrary.load(ctx),
                )
            }

            favoriteIds = snapshot.favoriteIds
            downloadedBookIds = snapshot.downloadedBookIds
            downloadedAudiobookIds = snapshot.downloadedAudiobookIds
            bookTextRows = snapshot.bookTextRows
            librivoxRows = snapshot.librivoxRows
            localItems = snapshot.localItems
        }
    }

    val pickFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris: List<Uri> ->
            if (uris.isEmpty()) return@rememberLauncherForActivityResult
            importing = true
            importStatus = "Importing…"
            try {
                val added = LocalLibrary.importUris(ctx, uris)
                importStatus = if (added <= 0) "Nothing new to import." else if (added == 1) "Imported 1 item." else "Imported $added items."
            } catch (e: Exception) {
                importStatus = "Import failed: ${e.message ?: "unknown error"}"
            } finally {
                importing = false
                refreshLibrary()
            }
        }
    )

    val pickFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = { treeUri: Uri? ->
            if (treeUri == null) return@rememberLauncherForActivityResult
            importing = true
            importStatus = "Scanning folder…"
            try {
                val added = LocalLibrary.importTree(ctx, treeUri)
                importStatus = if (added <= 0) "Nothing new to import." else if (added == 1) "Imported 1 item." else "Imported $added items."
            } catch (e: Exception) {
                importStatus = "Import failed: ${e.message ?: "unknown error"}"
            } finally {
                importing = false
                refreshLibrary()
            }
        }
    )

    LaunchedEffect(Unit) {
        refreshLibrary()
    }

    val currentTab = tabs[tabIndex]
    val entries = remember(currentTab, query, bookTextRows, librivoxRows, localItems, favoriteIds, downloadedBookIds, downloadedAudiobookIds) {
        buildEntriesForTab(
            tab = currentTab,
            query = query,
            bookTextRows = bookTextRows,
            librivoxRows = librivoxRows,
            localItems = localItems,
            favoriteIds = favoriteIds,
            downloadedBookIds = downloadedBookIds,
            downloadedAudiobookIds = downloadedAudiobookIds,
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = {
                renameTarget = null
                renameText = ""
            },
            title = { Text("Rename display title") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "This only changes how the item appears in My Library. The actual file or folder name is not changed.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        singleLine = true,
                        label = { Text("Display title") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val renamed = LocalLibrary.renameDisplayTitle(ctx, target.id, renameText)
                        importStatus = if (renamed) "Renamed display title." else "Display title was unchanged."
                        renameTarget = null
                        renameText = ""
                        refreshLibrary()
                    },
                    enabled = renameText.trim().isNotBlank()
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        renameTarget = null
                        renameText = ""
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    StandardScreenScaffold(
        title = "My Library",
        snackbarHostState = snackbarHostState,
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
        onBack = onBackHome
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Text(
                    text = libraryIntroForTab(currentTab),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))

                PrimaryTabRow(selectedTabIndex = tabIndex) {
                    tabs.forEachIndexed { idx, tab ->
                        Tab(
                            selected = tabIndex == idx,
                            onClick = { tabIndex = idx },
                            text = { Text(tab.title) }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${entries.size} item${if (entries.size == 1) "" else "s"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { refreshLibrary() }) { Text("Refresh") }
                }

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text(searchLabelForTab(currentTab)) },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(10.dp))

                Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
                    Button(
                        onClick = {
                            pickFilesLauncher.launch(
                                arrayOf(
                                    "audio/*",
                                    "text/plain",
                                    "application/epub+zip",
                                    "image/*",
                                    "*/*"
                                )
                            )
                        },
                        enabled = !importing
                    ) {
                        Icon(Icons.Filled.LibraryAdd, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Import files")
                    }
                    OutlinedButton(
                        onClick = { pickFolderLauncher.launch(null) },
                        enabled = !importing
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Import folder")
                    }
                }

                if (importStatus.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        importStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(12.dp))

                if (entries.isEmpty()) {
                    EmptyStateCard(
                        title = emptyTitleForTab(currentTab),
                        body = emptyBodyForTab(currentTab)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(entries, key = { it.type.name + ":" + it.id }) { entry ->
                            LibraryEntryCard(
                                entry = entry,
                                onClick = {
                                    if (entry.type == LibraryEntryType.LOCAL) {
                                        onOpenLocalItem(entry.id)
                                    } else {
                                        onOpenBook(entry.id)
                                    }
                                },
                                onRenameLocal = if (entry.type == LibraryEntryType.LOCAL) {
                                    {
                                        renameTarget = entry
                                        renameText = entry.title
                                    }
                                } else null,
                                onRemoveLocal = if (entry.type == LibraryEntryType.LOCAL) {
                                    {
                                        LocalLibrary.removeById(ctx, entry.id)
                                        refreshLibrary()
                                    }
                                } else null
                            )
                        }
                    }
                }
            }

        }
    }
}

@Composable
private fun LibraryEntryCard(
    entry: LibraryEntry,
    onClick: () -> Unit,
    onRenameLocal: (() -> Unit)?,
    onRemoveLocal: (() -> Unit)?
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CoverThumb(
                coverUrl = entry.coverUrl,
                fallbackIdentifier = entry.fallbackIdentifier,
                sizeDp = 56
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!entry.subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = entry.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f)
                    )
                }
                if (entry.badges.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        entry.badges.forEach { badge ->
                            LibraryBadge(text = badge)
                        }
                    }
                }
                if (!entry.meta.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = entry.meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (onRenameLocal != null || onRemoveLocal != null) {
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (onRenameLocal != null) {
                        IconButton(onClick = onRenameLocal) {
                            Icon(Icons.Filled.Edit, contentDescription = "Rename display title")
                        }
                    }
                    if (onRemoveLocal != null) {
                        IconButton(onClick = onRemoveLocal) {
                            Icon(Icons.Filled.Delete, contentDescription = "Remove")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryBadge(text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

private fun buildEntriesForTab(
    tab: MyLibraryTab,
    query: String,
    bookTextRows: List<BookTextDb.BookRow>,
    librivoxRows: List<CatalogDb.BookRow>,
    localItems: List<LocalLibrary.Item>,
    favoriteIds: Set<String>,
    downloadedBookIds: Set<String>,
    downloadedAudiobookIds: Set<String>,
): List<LibraryEntry> {
    val remoteBookEntries = bookTextRows.map { row ->
        LibraryEntry(
            id = row.id,
            title = row.title,
            subtitle = row.author,
            meta = row.language,
            coverUrl = row.coverUrl,
            fallbackIdentifier = row.id,
            type = LibraryEntryType.BOOK_TEXT,
            badges = buildList {
                add("Book Text")
                if (row.id in favoriteIds) add("Saved")
                if (row.id in downloadedBookIds) add("Downloaded")
            }
        )
    }

    val remoteAudiobookEntries = librivoxRows.map { row ->
        LibraryEntry(
            id = row.id,
            title = row.title,
            subtitle = row.author,
            meta = row.durationHint,
            coverUrl = row.coverUrl,
            fallbackIdentifier = row.id,
            type = LibraryEntryType.LIBRIVOX,
            badges = buildList {
                add("LibriVox")
                if (row.id in favoriteIds) add("Saved")
                if (row.id in downloadedAudiobookIds) add("Downloaded")
            }
        )
    }

    val localBookEntries = localItems
        .filter { it.kind == LocalLibrary.ContentType.BOOK || it.kind == LocalLibrary.ContentType.PAIRED_BOOK_AUDIO }
        .map { it.toLibraryEntry() }

    val localAudiobookEntries = localItems
        .filter { it.kind == LocalLibrary.ContentType.AUDIOBOOK || it.kind == LocalLibrary.ContentType.PAIRED_BOOK_AUDIO }
        .map { it.toLibraryEntry() }

    val localMusicEntries = localItems
        .filter { it.kind == LocalLibrary.ContentType.MUSIC }
        .map { it.toLibraryEntry() }

    val raw = when (tab) {
        MyLibraryTab.BOOKS -> remoteBookEntries + localBookEntries
        MyLibraryTab.AUDIOBOOKS -> remoteAudiobookEntries + localAudiobookEntries
        MyLibraryTab.MUSIC -> localMusicEntries
    }

    val q = query.trim().lowercase()
    return raw
        .filter {
            q.isBlank() ||
                it.title.lowercase().contains(q) ||
                (it.subtitle?.lowercase()?.contains(q) == true) ||
                (it.meta?.lowercase()?.contains(q) == true) ||
                it.badges.any { badge -> badge.lowercase().contains(q) }
        }
        .sortedWith(compareBy<LibraryEntry> { entrySortBucket(it) }.thenBy { it.title.lowercase() })
}

private fun LocalLibrary.Item.toLibraryEntry(): LibraryEntry {
    return LibraryEntry(
        id = id,
        title = title,
        subtitle = when (kind) {
            LocalLibrary.ContentType.BOOK -> "Local book"
            LocalLibrary.ContentType.AUDIOBOOK -> "Local audiobook"
            LocalLibrary.ContentType.MUSIC -> "Local music"
            LocalLibrary.ContentType.PAIRED_BOOK_AUDIO -> "Read + listen"
        },
        meta = secondaryMetaLabel().ifBlank { displayTypeLabel() },
        coverUrl = coverUri,
        fallbackIdentifier = id,
        type = LibraryEntryType.LOCAL,
        badges = buildList {
            add("Local")
            if (kind == LocalLibrary.ContentType.PAIRED_BOOK_AUDIO) add("Paired")
        },
        localItem = this,
    )
}

private fun entrySortBucket(entry: LibraryEntry): Int {
    return when (entry.type) {
        LibraryEntryType.BOOK_TEXT -> 0
        LibraryEntryType.LIBRIVOX -> 0
        LibraryEntryType.LOCAL -> 1
    }
}

private fun libraryIntroForTab(tab: MyLibraryTab): String {
    return when (tab) {
        MyLibraryTab.BOOKS -> "Saved Book Text books, local text imports, and paired local works live here."
        MyLibraryTab.AUDIOBOOKS -> "Saved LibriVox titles, downloaded audio, and paired local works live here."
        MyLibraryTab.MUSIC -> "Your local music stays separate from books and audiobooks."
    }
}

private fun searchLabelForTab(tab: MyLibraryTab): String {
    return when (tab) {
        MyLibraryTab.BOOKS -> "Search books"
        MyLibraryTab.AUDIOBOOKS -> "Search audiobooks"
        MyLibraryTab.MUSIC -> "Search music"
    }
}

private fun emptyTitleForTab(tab: MyLibraryTab): String {
    return when (tab) {
        MyLibraryTab.BOOKS -> "No books in your library yet"
        MyLibraryTab.AUDIOBOOKS -> "No audiobooks in your library yet"
        MyLibraryTab.MUSIC -> "No music in your library yet"
    }
}

private fun emptyBodyForTab(tab: MyLibraryTab): String {
    return when (tab) {
        MyLibraryTab.BOOKS -> "Saved Book Text books, local EPUB or TXT imports, and paired local works will show up here."
        MyLibraryTab.AUDIOBOOKS -> "Saved LibriVox works, downloaded audio, local audiobook imports, and paired local works will show up here."
        MyLibraryTab.MUSIC -> "Import local albums or tracks and they’ll appear here without getting mixed into books or audiobooks."
    }
}

private fun listDownloadedAudiobookIds(context: android.content.Context): Set<String> =
    DownloadDatabase.listCompletedWorkIds(context, DownloadDatabase.MEDIA_KIND_AUDIOBOOK)

private fun listDownloadedBookTextIds(context: android.content.Context): Set<String> =
    DownloadDatabase.listCompletedWorkIds(context, DownloadDatabase.MEDIA_KIND_BOOK)

@Composable
fun LocalWorkDetailsScreen(
    item: LocalLibrary.Item,
    onBack: () -> Unit,
    onRead: () -> Unit,
    onListen: () -> Unit,
    onListenWithTts: (() -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val hasReadableText = remember(item) { LocalLibrary.hasReadableBookSource(ctx, item) }
    val hasPlayableAudio = remember(item) { LocalLibrary.hasPlayableAudioSource(ctx, item) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(onClick = onBack) { Text("Back") }
            if (item.canRead()) {
                Button(onClick = onRead, enabled = hasReadableText) { Text("Read") }
                FilledTonalButton(onClick = { onListenWithTts?.invoke() }, enabled = hasReadableText && onListenWithTts != null) { Text("Listen with TTS") }
            }
            if (item.canListen()) {
                FilledTonalButton(onClick = onListen, enabled = hasPlayableAudio) { Text("Listen") }
            }
        }

        CoverThumb(
            coverUrl = item.coverUri,
            fallbackIdentifier = item.id,
            sizeDp = 180
        )
        if (item.coverUri.isNullOrBlank()) {
            Text(
                "No cover art was found in this folder, so the app is using a clean fallback tile.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Text(item.title, style = MaterialTheme.typography.headlineSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LibraryBadge("Local")
            when (item.kind) {
                LocalLibrary.ContentType.PAIRED_BOOK_AUDIO -> {
                    LibraryBadge("Paired")
                    LibraryBadge("Book")
                    LibraryBadge("Audiobook")
                }
                LocalLibrary.ContentType.BOOK -> LibraryBadge("Book")
                LocalLibrary.ContentType.AUDIOBOOK -> LibraryBadge("Audiobook")
                LocalLibrary.ContentType.MUSIC -> LibraryBadge("Music")
            }
        }
        Text(
            item.displayTypeLabel(),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        item.secondaryMetaLabel().takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if ((item.canRead() && !hasReadableText) || (item.canListen() && !hasPlayableAudio)) {
            EmptyStateCard(
                title = "Local files need attention",
                body = "One or more imported files are no longer available. Re-import this folder from My Library if it moved or Android dropped access."
            )
        }

        when (item.kind) {
            LocalLibrary.ContentType.PAIRED_BOOK_AUDIO -> {
                Text(
                    "This folder was imported as one paired work, so reading and listening stay together.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LocalLibrary.ContentType.BOOK -> {
                Text(
                    "This local item was imported as a book.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            else -> Unit
        }
    }
}

@Composable
private fun EmptyStateCard(title: String, body: String) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
