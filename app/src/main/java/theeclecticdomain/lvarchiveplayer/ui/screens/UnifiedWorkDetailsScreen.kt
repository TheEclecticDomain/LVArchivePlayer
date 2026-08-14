@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package theeclecticdomain.lvarchiveplayer.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import theeclecticdomain.lvarchiveplayer.core.AppMode
import theeclecticdomain.lvarchiveplayer.core.AppPrefs
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogDb
import theeclecticdomain.lvarchiveplayer.data.catalog.BookTextDb
import theeclecticdomain.lvarchiveplayer.data.user.UserLibrary
import theeclecticdomain.lvarchiveplayer.local.LocalLibrary
import theeclecticdomain.lvarchiveplayer.playback.tts.toTtsSpec
import theeclecticdomain.lvarchiveplayer.ui.components.CoverThumb
import theeclecticdomain.lvarchiveplayer.ui.theme.MosaicArtCache
import theeclecticdomain.lvarchiveplayer.util.NetworkUtils
import theeclecticdomain.lvarchiveplayer.util.SnackbarManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class WorkOverrideEditorState(
    val speed: Float,
    val pitch: Float,
    val silenceSkip: Boolean,
    val volumeBoostDb: Int,
)

/**
 * Unified work page used by both Book Text book routes and LibriVox/local
 * audiobook routes. The caller keeps navigation and playback decisions; this screen
 * owns only presentation and lightweight paired-work discovery for the selected item.
 */
@Composable
internal fun UnifiedWorkDetailsScreen(
    audiobook: CatalogDb.BookDetails?,
    book: BookTextDb.BookDetails?,
    disallowCellular: Boolean,
    onBack: () -> Unit,
    onPlayAudiobook: (CatalogDb.BookDetails, Boolean) -> Unit,
    onPlayAudiobookFromPosition: (CatalogDb.BookDetails, Long) -> Unit,
    onReadBook: (BookTextDb.BookDetails) -> Unit,
    onListenWithTts: (BookTextDb.BookDetails) -> Unit,
    onPlayLinkedAudiobook: (CatalogDb.LinkedAudiobook) -> Unit,
) {
    val ctx = LocalContext.current
    val selectedAudioId = audiobook?.id
    val selectedBookKey = book?.id ?: book?.bookTextId?.toString().orEmpty()

    var linkedBook by remember(selectedAudioId) { mutableStateOf<BookTextDb.BookDetails?>(null) }
    var linkedBookLookupDone by remember(selectedAudioId) { mutableStateOf(selectedAudioId == null || selectedAudioId.startsWith("local_")) }

    var matchedAudiobooks by remember(selectedBookKey) { mutableStateOf<List<CatalogDb.LinkedAudiobook>>(emptyList()) }
    var loadingAudiobookMatches by remember(selectedBookKey) { mutableStateOf(book?.bookTextId != null) }

    LaunchedEffect(selectedAudioId) {
        val audio = audiobook
        if (audio == null || audio.id.startsWith("local_")) {
            linkedBook = null
            linkedBookLookupDone = true
            return@LaunchedEffect
        }
        linkedBookLookupDone = false
        linkedBook = withContext(Dispatchers.IO) {
            val linkedId = CatalogDb.findLinkedBookTextIdMainSafe(ctx, audio.id)
            linkedId?.let {
                BookTextDb.installOrUpdateMainSafe(ctx)
                BookTextDb.getDetailsByAnyIdMainSafe(ctx, it)
            }
        }
        linkedBookLookupDone = true
    }

    LaunchedEffect(selectedBookKey) {
        val bookTextId = book?.bookTextId
        if (bookTextId == null) {
            matchedAudiobooks = emptyList()
            loadingAudiobookMatches = false
            return@LaunchedEffect
        }
        loadingAudiobookMatches = true
        matchedAudiobooks = try {
            CatalogDb.findAudiobooksForBookTextIdMainSafe(ctx, bookTextId)
        } catch (_: Exception) {
            emptyList()
        }
        loadingAudiobookMatches = false
    }

    LaunchedEffect(book?.id, book?.coverUrl) {
        val b = book ?: linkedBook ?: return@LaunchedEffect
        MosaicArtCache.cacheCoverIfNeeded(ctx, AppMode.BOOKS, b.id, b.coverUrl)
    }
    LaunchedEffect(audiobook?.id, audiobook?.coverUrl) {
        val a = audiobook ?: return@LaunchedEffect
        MosaicArtCache.cacheCoverIfNeeded(ctx, AppMode.AUDIOBOOKS, a.id, a.coverUrl)
    }

    val effectiveBook = book ?: linkedBook
    val rankedMatches = remember(book?.title, book?.author, matchedAudiobooks) {
        splitUnifiedMatchedAudiobooks(book?.title.orEmpty(), book?.author, matchedAudiobooks)
    }
    val primaryLinkedAudiobook = rankedMatches.first
    val otherLinkedAudiobooks = rankedMatches.second
    val playableAudio = audiobook
    val localItem = remember(audiobook?.id) {
        audiobook?.id?.takeIf { it.startsWith("local_") }?.let { LocalLibrary.findById(ctx, it) }
    }
    val canPlayCurrentAudio = remember(localItem, audiobook?.id) {
        localItem?.let { LocalLibrary.hasPlayableAudioSource(ctx, it) } ?: (audiobook != null)
    }

    val displayTitle = effectiveBook?.title ?: audiobook?.title ?: "Work details"
    val displayAuthor = effectiveBook?.author?.takeIf { it.isNotBlank() }
        ?: audiobook?.author?.takeIf { it.isNotBlank() }
        ?: "Unknown author"
    val coverUrl = effectiveBook?.coverUrl ?: audiobook?.coverUrl
    val fallbackIdentifier = effectiveBook?.id ?: audiobook?.archiveIdentifier ?: audiobook?.id ?: "work"
    val hasHumanAudio = playableAudio != null || primaryLinkedAudiobook != null
    val hasReadableBook = effectiveBook?.epubUrl?.isNotBlank() == true
    val paired = (effectiveBook != null && hasHumanAudio) || (audiobook != null && linkedBook != null)
    val summary = audiobook?.description?.trim()?.takeIf { it.isNotBlank() }
        ?: primaryLinkedAudiobook?.description?.trim()?.takeIf { it.isNotBlank() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { pad ->
        Column(
            modifier = Modifier
                .padding(pad)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                        CoverThumb(
                            coverUrl = coverUrl,
                            fallbackIdentifier = fallbackIdentifier,
                            sizeDp = 116
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(displayTitle, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text(displayAuthor, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            WorkBadgeRow(
                                labels = buildList {
                                    if (effectiveBook != null) add("Book Text")
                                    if (effectiveBook != null) add("Book")
                                    if (audiobook?.id?.startsWith("local_") == true) add("Local")
                                    if (audiobook != null && audiobook.id.startsWith("local_").not()) add("LibriVox")
                                    if (hasHumanAudio) add("Audiobook")
                                    if (hasReadableBook) add("Readable")
                                    if (paired) add("Paired")
                                    if (effectiveBook != null) add("TTS")
                                }.distinct()
                            )
                        }
                    }

                    WorkPrimaryActions(
                        playableAudio = playableAudio,
                        canPlayCurrentAudio = canPlayCurrentAudio,
                        book = effectiveBook,
                        primaryLinkedAudiobook = primaryLinkedAudiobook,
                        onPlayAudiobook = onPlayAudiobook,
                        onReadBook = onReadBook,
                        onListenWithTts = onListenWithTts,
                        onPlayLinkedAudiobook = onPlayLinkedAudiobook
                    )
                }
            }

            if (playableAudio != null) {
                WorkUserActionsCard(
                    audiobook = playableAudio,
                    canQueue = canPlayCurrentAudio
                )
            } else if (effectiveBook != null) {
                WorkBookTextActionsCard(book = effectiveBook)
            }

            WorkMetadataCard(
                audiobook = audiobook,
                book = effectiveBook,
                localItem = localItem,
                canPlayCurrentAudio = canPlayCurrentAudio
            )

            WorkReadingCard(
                book = effectiveBook,
                linkedBookLookupDone = linkedBookLookupDone,
                startedFromAudiobook = audiobook != null && book == null,
                onReadBook = onReadBook,
                onListenWithTts = onListenWithTts
            )

            WorkListeningCard(
                currentAudiobook = playableAudio,
                currentAudioCanPlay = canPlayCurrentAudio,
                primaryLinkedAudiobook = primaryLinkedAudiobook,
                otherLinkedAudiobooks = otherLinkedAudiobooks,
                loadingAudiobookMatches = loadingAudiobookMatches,
                fallbackCoverUrl = effectiveBook?.coverUrl,
                onPlayAudiobook = onPlayAudiobook,
                onPlayLinkedAudiobook = onPlayLinkedAudiobook
            )

            if (!summary.isNullOrBlank()) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Summary", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(summary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            if (playableAudio != null) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Notes and bookmarks", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        BookNotesSection(
                            bookId = playableAudio.id,
                            onPlayHere = { targetMs -> onPlayAudiobookFromPosition(playableAudio, targetMs) }
                        )
                    }
                }
            }

            if (disallowCellular) {
                Text(
                    "Cellular playback is disabled in Settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun WorkPrimaryActions(
    playableAudio: CatalogDb.BookDetails?,
    canPlayCurrentAudio: Boolean,
    book: BookTextDb.BookDetails?,
    primaryLinkedAudiobook: CatalogDb.LinkedAudiobook?,
    onPlayAudiobook: (CatalogDb.BookDetails, Boolean) -> Unit,
    onReadBook: (BookTextDb.BookDetails) -> Unit,
    onListenWithTts: (BookTextDb.BookDetails) -> Unit,
    onPlayLinkedAudiobook: (CatalogDb.LinkedAudiobook) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (playableAudio != null) {
                Button(
                    onClick = { onPlayAudiobook(playableAudio, false) },
                    enabled = canPlayCurrentAudio,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Headphones, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (playableAudio.id.startsWith("local_")) "Play local audio" else "Play audiobook")
                }
            } else if (primaryLinkedAudiobook != null) {
                Button(
                    onClick = { onPlayLinkedAudiobook(primaryLinkedAudiobook) },
                    enabled = primaryLinkedAudiobook.m4bParts.isNotEmpty() || primaryLinkedAudiobook.mp3Chapters.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Headphones, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Play LibriVox")
                }
            }

            if (book != null) {
                Button(
                    onClick = { onReadBook(book) },
                    enabled = !book.epubUrl.isNullOrBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Book, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (!book.epubUrl.isNullOrBlank()) "Read" else "EPUB unavailable")
                }
            }
        }

        if (book != null) {
            FilledTonalButton(
                onClick = { onListenWithTts(book) },
                enabled = book.toTtsSpec() != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Listen with TTS")
            }
        }
    }
}

@Composable
private fun WorkUserActionsCard(
    audiobook: CatalogDb.BookDetails,
    canQueue: Boolean,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var isFav by remember(audiobook.id) { mutableStateOf(false) }
    var isHidden by remember(audiobook.id) { mutableStateOf(false) }
    var isFinished by remember(audiobook.id) { mutableStateOf(false) }

    LaunchedEffect(audiobook.id) {
        val flags = withContext(Dispatchers.IO) {
            Triple(
                AppPrefs.isFavorite(ctx, audiobook.id),
                AppPrefs.isHidden(ctx, audiobook.id),
                AppPrefs.isFinished(ctx, audiobook.id),
            )
        }
        isFav = flags.first
        isHidden = flags.second
        isFinished = flags.third
    }
    var showCollectionsDialog by remember { mutableStateOf(false) }
    var showOverridesDialog by remember { mutableStateOf(false) }

    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Library actions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    scope.launch {
                        isFav = withContext(Dispatchers.IO) { AppPrefs.toggleFavorite(ctx, audiobook.id) }
                        SnackbarManager.show(if (isFav) "Saved" else "Removed from Saved")
                    }
                }) {
                    Icon(if (isFav) Icons.Filled.Star else Icons.Outlined.StarBorder, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isFav) "Saved" else "Save")
                }
                OutlinedButton(onClick = {
                    val shareUrl = audiobook.archiveItemUrl ?: audiobook.librivoxUrl ?: audiobook.librivoxProjectUrl
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, audiobook.title)
                        putExtra(Intent.EXTRA_TEXT, listOfNotNull(audiobook.title, shareUrl).joinToString("\n"))
                    }
                    runCatching { ctx.startActivity(Intent.createChooser(intent, "Share")) }
                }) {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Share")
                }
                OutlinedButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { UserLibrary.enqueue(ctx, audiobook.id, playNext = false) }
                        SnackbarManager.show("Added to queue")
                    }
                }, enabled = canQueue) { Text("Queue") }
                OutlinedButton(onClick = { showCollectionsDialog = true }) { Text("Collection") }
            }
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    scope.launch {
                        isHidden = withContext(Dispatchers.IO) { AppPrefs.toggleHidden(ctx, audiobook.id) }
                        SnackbarManager.show(if (isHidden) "Hidden" else "Unhidden")
                    }
                }) { Text(if (isHidden) "Unhide" else "Hide") }
                OutlinedButton(onClick = {
                    scope.launch {
                        val nextFinished = !isFinished
                        withContext(Dispatchers.IO) { AppPrefs.markFinished(ctx, audiobook.id, nextFinished) }
                        isFinished = nextFinished
                        SnackbarManager.show(if (isFinished) "Marked finished" else "Marked not finished")
                    }
                }) { Text(if (isFinished) "Finished" else "Mark finished") }
                OutlinedButton(onClick = { showOverridesDialog = true }) { Text("Per-book settings") }
                OutlinedButton(onClick = { scope.launch { sendAudiobookReport(ctx, audiobook) } }) { Text("Report") }
            }
        }
    }

    if (showCollectionsDialog) {
        WorkCollectionsDialog(
            workId = audiobook.id,
            onDismiss = { showCollectionsDialog = false }
        )
    }

    if (showOverridesDialog) {
        WorkAudioOverridesDialog(
            workId = audiobook.id,
            onDismiss = { showOverridesDialog = false }
        )
    }
}

@Composable
private fun WorkBookTextActionsCard(book: BookTextDb.BookDetails) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var isFav by remember(book.id) { mutableStateOf(false) }

    LaunchedEffect(book.id) {
        isFav = withContext(Dispatchers.IO) { AppPrefs.isFavorite(ctx, book.id) }
    }

    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Library actions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    scope.launch {
                        isFav = withContext(Dispatchers.IO) { AppPrefs.toggleFavorite(ctx, book.id) }
                        SnackbarManager.show(if (isFav) "Saved" else "Removed from Saved")
                    }
                }) {
                    Icon(if (isFav) Icons.Filled.Star else Icons.Outlined.StarBorder, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isFav) "Saved" else "Save")
                }

                OutlinedButton(onClick = {
                    val shareUrl = book.bookTextPageUrl ?: book.htmlUrl ?: book.epubUrl ?: book.textUrl
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, book.title)
                        putExtra(Intent.EXTRA_TEXT, listOfNotNull(book.title, shareUrl).joinToString("\n"))
                    }
                    runCatching { ctx.startActivity(Intent.createChooser(intent, "Share")) }
                }) {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Share")
                }
            }
        }
    }
}

@Composable
private fun WorkCollectionsDialog(workId: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var collections by remember(workId) { mutableStateOf<List<String>>(emptyList()) }
    var picked by remember(workId) { mutableStateOf("") }

    LaunchedEffect(workId) {
        val loaded = withContext(Dispatchers.IO) { UserLibrary.listCollections(ctx) }
        collections = loaded
        picked = loaded.firstOrNull().orEmpty()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val target = picked.trim()
                if (target.isNotBlank()) {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            UserLibrary.createCollection(ctx, target)
                            UserLibrary.toggleInCollection(ctx, target, workId)
                        }
                        SnackbarManager.show("Added to $target")
                        onDismiss()
                    }
                } else {
                    onDismiss()
                }
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("Add to collection") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (collections.isEmpty()) {
                    Text("No collections yet. Create one from the Collections page.")
                } else {
                    var expanded by remember { mutableStateOf(false) }
                    Box {
                        OutlinedButton(onClick = { expanded = true }) { Text(if (picked.isBlank()) "Choose" else picked) }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            collections.forEach { collection ->
                                DropdownMenuItem(text = { Text(collection) }, onClick = {
                                    picked = collection
                                    expanded = false
                                })
                            }
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun WorkAudioOverridesDialog(workId: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var loaded by remember(workId) { mutableStateOf<WorkOverrideEditorState?>(null) }

    LaunchedEffect(workId) {
        loaded = withContext(Dispatchers.IO) {
            val base = UserLibrary.getOverrides(ctx, workId)
            WorkOverrideEditorState(
                speed = base.speed ?: AppPrefs.savedSpeed(ctx),
                pitch = base.pitch ?: AppPrefs.savedPitch(ctx),
                silenceSkip = base.silenceSkip ?: AppPrefs.silenceSkipEnabled(ctx),
                volumeBoostDb = base.volumeBoostDb ?: AppPrefs.volumeBoostDb(ctx),
            )
        }
    }

    val state = loaded
    if (state == null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
            title = { Text("Per-book settings") },
            text = { Text("Loading settings…") }
        )
        return
    }

    var speed by remember(state) { mutableStateOf(state.speed) }
    var pitch by remember(state) { mutableStateOf(state.pitch) }
    var silence by remember(state) { mutableStateOf(state.silenceSkip) }
    var boost by remember(state) { mutableStateOf(state.volumeBoostDb) }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val next = UserLibrary.BookOverrides(
                    speed = speed,
                    pitch = pitch,
                    silenceSkip = silence,
                    volumeBoostDb = boost
                )
                scope.launch {
                    withContext(Dispatchers.IO) { UserLibrary.setOverrides(ctx, workId, next) }
                    SnackbarManager.show("Saved per-book settings")
                    onDismiss()
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("Per-book settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Speed: ${String.format("%.2f", speed)}")
                Slider(value = speed, onValueChange = { speed = it }, valueRange = 0.5f..2.0f)
                Text("Pitch: ${String.format("%.2f", pitch)}")
                Slider(value = pitch, onValueChange = { pitch = it }, valueRange = 0.5f..2.0f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = silence, onCheckedChange = { silence = it })
                    Spacer(Modifier.width(8.dp))
                    Text("Skip silence")
                }
                Text("Volume boost: ${boost} dB")
                Slider(value = boost.toFloat(), onValueChange = { boost = it.toInt() }, valueRange = 0f..12f)
            }
        }
    )
}

@Composable
private fun WorkMetadataCard(
    audiobook: CatalogDb.BookDetails?,
    book: BookTextDb.BookDetails?,
    localItem: LocalLibrary.Item?,
    canPlayCurrentAudio: Boolean,
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Details", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            WorkMetadataLine("Authors", book?.authors ?: book?.author ?: audiobook?.authors ?: audiobook?.author)
            WorkMetadataLine("Translators", audiobook?.translators)
            WorkMetadataLine("Readers", audiobook?.readers)
            WorkMetadataLine("Genres", audiobook?.genres)
            WorkMetadataLine("Language", book?.language ?: audiobook?.language)
            audiobook?.totaltimesecs?.takeIf { it > 0 }?.let { seconds ->
                val hrs = String.format("%.1f", seconds.toFloat() / 3600f)
                WorkMetadataLine("Duration", "≈ ${hrs}h (${seconds}s)")
            }
            WorkMetadataLine("Subjects", book?.subjects)
            WorkMetadataLine("Bookshelves", book?.bookshelves)

            if (localItem != null && !canPlayCurrentAudio) {
                Divider()
                Text(
                    "This local audio file is no longer available. Re-import it from My Library if the folder moved or Android dropped access.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun WorkReadingCard(
    book: BookTextDb.BookDetails?,
    linkedBookLookupDone: Boolean,
    startedFromAudiobook: Boolean,
    onReadBook: (BookTextDb.BookDetails) -> Unit,
    onListenWithTts: (BookTextDb.BookDetails) -> Unit,
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Read", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            when {
                book != null -> {
                    Text(
                        if (startedFromAudiobook) "A paired Book Text book is available for this recording." else "Open the Book Text or use device TTS.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { onReadBook(book) }, enabled = !book.epubUrl.isNullOrBlank(), modifier = Modifier.weight(1f)) {
                            Text(if (!book.epubUrl.isNullOrBlank()) "Read book" else "EPUB unavailable")
                        }
                        FilledTonalButton(onClick = { onListenWithTts(book) }, enabled = book.toTtsSpec() != null, modifier = Modifier.weight(1f)) {
                            Text("TTS")
                        }
                    }
                }
                !linkedBookLookupDone -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Looking for a paired Book Text book…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                startedFromAudiobook -> {
                    Text("No paired Book Text book is available for this recording yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> {
                    Text("No readable Book Text is attached to this work yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun WorkListeningCard(
    currentAudiobook: CatalogDb.BookDetails?,
    currentAudioCanPlay: Boolean,
    primaryLinkedAudiobook: CatalogDb.LinkedAudiobook?,
    otherLinkedAudiobooks: List<CatalogDb.LinkedAudiobook>,
    loadingAudiobookMatches: Boolean,
    fallbackCoverUrl: String?,
    onPlayAudiobook: (CatalogDb.BookDetails, Boolean) -> Unit,
    onPlayLinkedAudiobook: (CatalogDb.LinkedAudiobook) -> Unit,
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Listen", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            when {
                currentAudiobook != null -> {
                    CurrentAudiobookCard(
                        audiobook = currentAudiobook,
                        canPlay = currentAudioCanPlay,
                        onPlay = { onPlayAudiobook(currentAudiobook, true) }
                    )
                }
                loadingAudiobookMatches -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Looking for paired LibriVox recordings…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                primaryLinkedAudiobook != null -> {
                    LinkedAudiobookCard(
                        recording = primaryLinkedAudiobook,
                        fallbackCoverUrl = fallbackCoverUrl,
                        label = "Best LibriVox match",
                        onPlay = onPlayLinkedAudiobook
                    )
                }
                else -> {
                    Text("No paired LibriVox recording was found for this Book Text title in the current catalog.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (otherLinkedAudiobooks.isNotEmpty()) {
                Divider()
                Text("Other recordings", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                otherLinkedAudiobooks.forEach { recording ->
                    LinkedAudiobookCard(
                        recording = recording,
                        fallbackCoverUrl = fallbackCoverUrl,
                        label = null,
                        onPlay = onPlayLinkedAudiobook
                    )
                }
            }
        }
    }
}

@Composable
private fun CurrentAudiobookCard(
    audiobook: CatalogDb.BookDetails,
    canPlay: Boolean,
    onPlay: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CoverThumb(coverUrl = audiobook.coverUrl, fallbackIdentifier = audiobook.archiveIdentifier ?: audiobook.id, sizeDp = 58)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(audiobook.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                audiobook.author?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                audiobook.durationHint?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                FilledTonalButton(onClick = onPlay, enabled = canPlay) { Text("Resume / play") }
            }
        }
    }
}

@Composable
private fun LinkedAudiobookCard(
    recording: CatalogDb.LinkedAudiobook,
    fallbackCoverUrl: String?,
    label: String?,
    onPlay: (CatalogDb.LinkedAudiobook) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CoverThumb(coverUrl = recording.coverUrl ?: fallbackCoverUrl, fallbackIdentifier = recording.id, sizeDp = 58)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                label?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                Text(recording.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                recording.author?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                val meta = buildList {
                    recording.durationHint?.takeIf { it.isNotBlank() }?.let { add(it) }
                    recording.readers?.takeIf { it.isNotBlank() }?.let { add(if (';' in it) "Group reader" else "Reader: $it") }
                }.joinToString(" • ")
                if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FilledTonalButton(
                    onClick = { onPlay(recording) },
                    enabled = recording.m4bParts.isNotEmpty() || recording.mp3Chapters.isNotEmpty()
                ) { Text("Play human audiobook") }
            }
        }
    }
}

@Composable
private fun WorkBadgeRow(labels: List<String>) {
    if (labels.isEmpty()) return
    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEach { WorkBadge(it) }
    }
}

@Composable
private fun WorkBadge(text: String) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Text(text = text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
    }
}

@Composable
private fun WorkMetadataLine(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Text("$label: $value", style = MaterialTheme.typography.bodySmall)
}

private suspend fun sendAudiobookReport(ctx: android.content.Context, d: CatalogDb.BookDetails) {
    val pm = ctx.packageManager
    val pkgName = ctx.packageName
    val ver = try { pm.getPackageInfo(pkgName, 0).versionName } catch (_: Exception) { "unknown" }
    val cat = try { CatalogDb.getMetaMainSafe(ctx, "updated_utc") } catch (_: Exception) { "" }
    val net = if (NetworkUtils.isOnWifi(ctx)) "WiFi" else "Cellular"

    val subject = "Book report: ${d.id} (v$ver)"
    val body =
        "Book ID: ${d.id}\n" +
            "Title: ${d.title}\n" +
            "Archive ID: ${d.archiveIdentifier ?: ""}\n" +
            "Archive Item: ${d.archiveItemUrl ?: ""}\n" +
            "M4B parts: ${d.m4bParts.size}\n" +
            "MP3 chapters: ${d.mp3Chapters.size}\n" +
            "Network: $net\n" +
            "Catalog updated_utc: $cat\n" +
            "App: $pkgName v$ver\n\n" +
            "Describe the problem:\n"

    val intent = Intent(Intent.ACTION_SENDTO).apply {
        data = Uri.parse("mailto:")
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, body)
    }
    runCatching { ctx.startActivity(intent) }
}

private fun splitUnifiedMatchedAudiobooks(
    bookTitle: String,
    bookAuthor: String?,
    recordings: List<CatalogDb.LinkedAudiobook>
): Pair<CatalogDb.LinkedAudiobook?, List<CatalogDb.LinkedAudiobook>> {
    if (recordings.isEmpty()) return null to emptyList()
    val ranked = recordings
        .distinctBy { it.id }
        .sortedWith(
            compareByDescending<CatalogDb.LinkedAudiobook> { scoreUnifiedMatchedAudiobook(it, bookTitle, bookAuthor) }
                .thenBy { it.title.lowercase() }
        )
    return ranked.first() to ranked.drop(1)
}

private fun scoreUnifiedMatchedAudiobook(
    recording: CatalogDb.LinkedAudiobook,
    bookTitle: String,
    bookAuthor: String?
): Int {
    fun normalize(value: String?): String {
        return value
            ?.lowercase()
            ?.replace(Regex("[^a-z0-9]+"), " ")
            ?.trim()
            .orEmpty()
    }

    val normalizedRecordingTitle = normalize(recording.title)
    val normalizedBookTitle = normalize(bookTitle)
    val normalizedRecordingAuthor = normalize(recording.author)
    val normalizedBookAuthor = normalize(bookAuthor)
    val lowerTitle = recording.title.lowercase()

    var score = 0
    if (normalizedRecordingTitle == normalizedBookTitle && normalizedBookTitle.isNotBlank()) score += 120
    if (normalizedBookTitle.isNotBlank() && normalizedRecordingTitle.startsWith(normalizedBookTitle)) score += 70
    if (normalizedBookTitle.isNotBlank() && normalizedRecordingTitle.contains(normalizedBookTitle)) score += 35
    if (normalizedBookAuthor.isNotBlank() && normalizedRecordingAuthor == normalizedBookAuthor) score += 20

    val hasBookPartMarker = Regex("""\b(book|part|chapter)\s*[0-9ivxlcdm]+\b""").containsMatchIn(lowerTitle)
    val hasVolumeMarker = Regex("""\bvol(?:ume)?\.?\s*[0-9ivxlcdm]+\b""").containsMatchIn(lowerTitle)
    val hasVersionMarker = Regex("""\bversion\s*[0-9ivxlcdm]+\b""").containsMatchIn(lowerTitle)
    if (!hasBookPartMarker && !hasVolumeMarker) score += 20
    if (hasBookPartMarker) score -= 25
    if (hasVolumeMarker) score -= 10
    if (hasVersionMarker) score -= 5
    if (!recording.readers.isNullOrBlank()) score += 5
    if (!recording.description.isNullOrBlank()) score += 5
    return score
}
