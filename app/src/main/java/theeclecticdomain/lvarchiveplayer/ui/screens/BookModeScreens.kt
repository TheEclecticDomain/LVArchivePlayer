@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package theeclecticdomain.lvarchiveplayer.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import theeclecticdomain.lvarchiveplayer.core.AppMode
import theeclecticdomain.lvarchiveplayer.core.AppPrefs
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogDb
import theeclecticdomain.lvarchiveplayer.data.catalog.EbookCacheManager
import theeclecticdomain.lvarchiveplayer.data.catalog.BookTextDb
import theeclecticdomain.lvarchiveplayer.data.progress.EbookProgressStore
import theeclecticdomain.lvarchiveplayer.reader.EbookLocationModel
import theeclecticdomain.lvarchiveplayer.ui.components.BookRowCard
import theeclecticdomain.lvarchiveplayer.ui.components.CoverThumb
import theeclecticdomain.lvarchiveplayer.ui.components.EmptyState
import theeclecticdomain.lvarchiveplayer.ui.theme.MosaicArtCache
import theeclecticdomain.lvarchiveplayer.viewmodel.BookAuthorBooksViewModel
import theeclecticdomain.lvarchiveplayer.viewmodel.BookAuthorsViewModel
import theeclecticdomain.lvarchiveplayer.viewmodel.BookHomeViewModel
import theeclecticdomain.lvarchiveplayer.viewmodel.BookTitlesViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class BookPage {
    HOME,
    TITLES,
    AUTHORS,
    AUTHOR_BOOKS,
    DETAILS,
    READER
}

@Composable
fun BookTopBar(
    title: String,
    onMenu: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    TopAppBar(
        title = { Text(title, maxLines = 1) },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back") }
            } else {
                IconButton(onClick = onMenu) { Icon(Icons.Filled.Menu, contentDescription = "Menu") }
            }
        }
    )
}

@Composable
fun BookHomeScreen(
    onMenu: () -> Unit,
    onOpenTitles: () -> Unit,
    onOpenAuthors: () -> Unit,
    onOpenBook: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val viewModel: BookHomeViewModel = viewModel(
        factory = BookHomeViewModel.Factory(ctx.applicationContext)
    )
    val state by viewModel.uiState
    val recent = state.recent

    Scaffold(
        topBar = { BookTopBar("Books", onMenu = onMenu) },
    ) { pad ->
        Column(
            modifier = Modifier
                .padding(pad)
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = onOpenTitles, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Book, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Titles")
                }
                FilledTonalButton(onClick = onOpenAuthors, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Person, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Authors")
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("Continue reading", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            if (recent.isEmpty()) {
                Text("No recent books yet. Open a title to start reading.", style = MaterialTheme.typography.bodyMedium)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(recent, key = { it.id }) { row ->
                        Card(onClick = { onOpenBook(row.id) }) {
                            Column(Modifier.padding(12.dp)) {
                                Text(row.title, fontWeight = FontWeight.SemiBold)
                                val by = row.author?.takeIf { it.isNotBlank() } ?: "Unknown author"
                                Text(by, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BookTitlesScreen(
    onMenu: () -> Unit,
    onOpenBook: (String) -> Unit,
    onBackHome: () -> Unit,
) {
    val ctx = LocalContext.current
    val viewModel: BookTitlesViewModel = viewModel(
        factory = BookTitlesViewModel.Factory(ctx.applicationContext)
    )
    val state by viewModel.uiState
    val query = state.query
    val rows = state.rows
    val loading = state.loading

    Scaffold(
        topBar = { BookTopBar("Titles", onMenu = onMenu, onBack = onBackHome) },
    ) { pad ->
        Column(
            modifier = Modifier
                .padding(pad)
                .fillMaxSize()
                .padding(12.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { viewModel.updateQuery(it) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text("Search titles, authors, subjects…") },
                trailingIcon = null
            )
            Spacer(Modifier.height(10.dp))
            if (loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!loading && rows.isEmpty()) {
                    item(key = "book_titles_empty") {
                        EmptyState(
                            title = "No results",
                            message = "Try a broader title, author, or subject."
                        )
                    }
                }
                items(rows, key = { it.id }) { row ->
                    BookRowCard(
                        title = row.title,
                        subtitle = row.author?.takeIf { it.isNotBlank() } ?: "Unknown author",
                        meta = row.language,
                        coverUrl = row.coverUrl,
                        fallbackIdentifier = row.id,
                        onClick = { onOpenBook(row.id) }
                    )
                }
            }
        }
    }
}

@Composable
fun BookAuthorsScreen(
    onMenu: () -> Unit,
    onPickAuthor: (String) -> Unit,
    onBackHome: () -> Unit,
) {
    val ctx = LocalContext.current
    val viewModel: BookAuthorsViewModel = viewModel(
        factory = BookAuthorsViewModel.Factory(ctx.applicationContext)
    )
    val state by viewModel.uiState
    val rows = state.rows
    val loading = state.loading

    Scaffold(
        topBar = { BookTopBar("Authors", onMenu = onMenu, onBack = onBackHome) },
    ) { pad ->
        Column(
            modifier = Modifier
                .padding(pad)
                .fillMaxSize()
                .padding(12.dp)
        ) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(rows, key = { it.author }) { row ->
                    Card(onClick = { onPickAuthor(row.author) }) {
                        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(row.author, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            Text(row.count.toString(), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BookAuthorBooksScreen(
    author: String,
    onMenu: () -> Unit,
    onOpenBook: (String) -> Unit,
    onBackAuthors: () -> Unit,
) {
    val ctx = LocalContext.current
    val viewModel: BookAuthorBooksViewModel = viewModel(
        factory = BookAuthorBooksViewModel.Factory(ctx.applicationContext)
    )
    val state by viewModel.uiState
    val rows = state.rows
    val loading = state.loading

    LaunchedEffect(author) {
        viewModel.load(author)
    }

    Scaffold(
        topBar = { BookTopBar(author, onMenu = onMenu, onBack = onBackAuthors) },
    ) { pad ->
        Column(
            modifier = Modifier
                .padding(pad)
                .fillMaxSize()
                .padding(12.dp)
        ) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(rows, key = { it.id }) { row ->
                    Card(onClick = { onOpenBook(row.id) }) {
                        Column(Modifier.padding(12.dp)) {
                            Text(row.title, fontWeight = FontWeight.SemiBold)
                            Text(row.author ?: "", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BookDetailsScreen(
    details: BookTextDb.BookDetails,
    onMenu: () -> Unit,
    onRead: () -> Unit,
    onBack: () -> Unit,
    onListenAudiobook: ((CatalogDb.LinkedAudiobook) -> Unit)? = null,
    onListenWithTts: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var matchedAudiobooks by remember(details.id, details.bookTextId) { mutableStateOf<List<CatalogDb.LinkedAudiobook>>(emptyList()) }
    var loadingAudiobookMatches by remember(details.id, details.bookTextId) { mutableStateOf(details.bookTextId != null) }

    // Feed the Books mosaic cache as users browse.
    LaunchedEffect(details.id, details.coverUrl) {
        MosaicArtCache.cacheCoverIfNeeded(context, AppMode.BOOKS, details.id, details.coverUrl)
    }

    LaunchedEffect(details.id, details.bookTextId) {
        val bookTextId = details.bookTextId
        if (bookTextId == null) {
            matchedAudiobooks = emptyList()
            loadingAudiobookMatches = false
        } else {
            loadingAudiobookMatches = true
            matchedAudiobooks = try {
                CatalogDb.findAudiobooksForBookTextIdMainSafe(context, bookTextId)
            } catch (_: Exception) {
                emptyList()
            }
            loadingAudiobookMatches = false
        }
    }

    val rankedMatches = remember(details.title, details.author, matchedAudiobooks) {
        splitMatchedAudiobooks(details.title, details.author, matchedAudiobooks)
    }
    val primaryAudiobook = rankedMatches.first
    val otherAudiobooks = rankedMatches.second
    val matchedDescription = primaryAudiobook?.description?.trim()?.takeIf { it.isNotBlank() }

    Scaffold(
        topBar = { BookTopBar(details.title, onMenu = onMenu, onBack = onBack) },
    ) { pad ->
        Column(
            modifier = Modifier
                .padding(pad)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Text(details.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(details.author ?: "Unknown author")
            Spacer(Modifier.height(12.dp))

            details.language?.takeIf { it.isNotBlank() }?.let {
                Text("Language: $it", style = MaterialTheme.typography.bodySmall)
            }
            details.subjects?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(8.dp))
                Text("Subjects", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(it)
            }
            details.bookshelves?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(8.dp))
                Text("Bookshelves", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(it)
            }

            matchedDescription?.let {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Description from paired audiobook metadata",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
                Spacer(Modifier.height(4.dp))
                Text(it)
            }

            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BookDetailBadge("Book Text")
                BookDetailBadge("Book")
                BookDetailBadge("TTS")
                if (primaryAudiobook != null) {
                    BookDetailBadge("Paired")
                    BookDetailBadge("Human audio")
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Human audiobook", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            when {
                loadingAudiobookMatches -> {
                    Text(
                        "Looking for paired LibriVox recordings…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                    )
                }
                primaryAudiobook != null -> {
                    MatchedAudiobookCard(
                        recording = primaryAudiobook,
                        fallbackCoverUrl = details.coverUrl,
                        onListenAudiobook = onListenAudiobook
                    )
                }
                else -> {
                    Text(
                        "No paired LibriVox recording was found for this Book Text title in the current catalog.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                    )
                }
            }

            if (otherAudiobooks.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("Other recordings", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                otherAudiobooks.forEach { recording ->
                    MatchedAudiobookCard(
                        recording = recording,
                        fallbackCoverUrl = details.coverUrl,
                        onListenAudiobook = onListenAudiobook
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }

            Spacer(Modifier.height(16.dp))
            Text("Listen with TTS", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(
                if (primaryAudiobook != null) {
                    "Use your device voice in the player when you want TTS instead of the human recording."
                } else {
                    "No paired LibriVox recording was found, but you can still listen to this book with your device voice in the player."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
            )
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(
                onClick = { onListenWithTts?.invoke() },
                enabled = onListenWithTts != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Listen with TTS")
            }

            Spacer(Modifier.height(16.dp))
            val canRead = !details.epubUrl.isNullOrBlank()
            Button(onClick = onRead, enabled = canRead, modifier = Modifier.fillMaxWidth()) {
                Text(if (canRead) "Read book" else "EPUB unavailable")
            }
        }
    }
}

private fun splitMatchedAudiobooks(
    bookTitle: String,
    bookAuthor: String?,
    recordings: List<CatalogDb.LinkedAudiobook>
): Pair<CatalogDb.LinkedAudiobook?, List<CatalogDb.LinkedAudiobook>> {
    if (recordings.isEmpty()) return null to emptyList()
    val ranked = recordings
        .distinctBy { it.id }
        .sortedWith(
            compareByDescending<CatalogDb.LinkedAudiobook> { scoreMatchedAudiobook(it, bookTitle, bookAuthor) }
                .thenBy { it.title.lowercase() }
        )
    return ranked.first() to ranked.drop(1)
}

private fun scoreMatchedAudiobook(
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
    if (!hasBookPartMarker && !hasVolumeMarker) {
        score += 20
    }
    if (hasBookPartMarker) score -= 25
    if (hasVolumeMarker) score -= 10
    if (hasVersionMarker) score -= 5
    if (!recording.readers.isNullOrBlank()) score += 5
    if (!recording.description.isNullOrBlank()) score += 5
    return score
}

@Composable
private fun MatchedAudiobookCard(
    recording: CatalogDb.LinkedAudiobook,
    fallbackCoverUrl: String?,
    onListenAudiobook: ((CatalogDb.LinkedAudiobook) -> Unit)?,
) {
    val metaParts = buildList {
        recording.durationHint?.takeIf { it.isNotBlank() }?.let { add(it) }
        recording.readers?.takeIf { it.isNotBlank() }?.let {
            add(if (';' in it) "Group reader: $it" else "Reader: $it")
        }
    }
    val canListen = onListenAudiobook != null && (recording.m4bParts.isNotEmpty() || recording.mp3Chapters.isNotEmpty())

    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CoverThumb(
                coverUrl = recording.coverUrl ?: fallbackCoverUrl,
                fallbackIdentifier = recording.id,
                sizeDp = 56
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(recording.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                recording.author?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        metaParts.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                    )
                }
                Spacer(Modifier.height(4.dp))
                FilledTonalButton(onClick = { onListenAudiobook?.invoke(recording) }, enabled = canListen) {
                    Text("Play human audiobook")
                }
            }
        }
    }
}

@Composable
fun ReaderScreen(
    bookId: String,
    title: String,
    sourceUrl: String,
    initialGlobalPercent: Float? = null,
    onMenu: () -> Unit,
    onBack: () -> Unit,
    onListenWithTts: ((Float) -> Unit)? = null,
) {
    val ctx = LocalAppContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    val scrollState = rememberScrollState()
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var didRestoreStableLocation by remember(bookId) { mutableStateOf(false) }

    // Load reader settings
    val fontScale = remember { mutableStateOf(EbookProgressStore.fontScale(ctx)) }
    val lineHeight = remember { mutableStateOf(EbookProgressStore.lineHeight(ctx)) }
    val stripBookText = remember { mutableStateOf(EbookProgressStore.stripBookTextEnabled(ctx)) }

    LaunchedEffect(bookId) {
        loading = true
        error = null
        val cached = EbookCacheManager.getCachedText(ctx, bookId)
        if (cached != null) {
            text = cached
            loading = false
        }
        // Refresh if missing or stale
        if (cached == null || !EbookCacheManager.isCacheFresh(ctx, bookId)) {
            scope.launch {
                try {
                    val t = withContext(Dispatchers.IO) {
                        EbookCacheManager.fetchAndCacheText(
                            context = ctx,
                            bookId = bookId,
                            url = sourceUrl,
                            wifiOnly = AppPrefs.wifiOnlyCache(ctx),
                            stripBookTextMarkers = stripBookText.value
                        )
                    }
                    text = t
                } catch (e: Exception) {
                    if (text == null) error = (e.message ?: "Failed to fetch")
                } finally {
                    loading = false
                }
            }
        }
    }

    val chapterBoundaries = remember(text) { EbookLocationModel.buildChapterBoundaries(text.orEmpty()) }

    LaunchedEffect(text, textLayout, initialGlobalPercent, didRestoreStableLocation) {
        val body = text ?: return@LaunchedEffect
        val layout = textLayout ?: return@LaunchedEffect
        if (didRestoreStableLocation) return@LaunchedEffect
        val savedPosition = EbookProgressStore.loadReadingPosition(ctx, bookId)
        val targetOffset = when {
            savedPosition != null -> EbookLocationModel.globalOffsetFromPosition(body.length, chapterBoundaries, savedPosition)
            initialGlobalPercent != null && initialGlobalPercent > 0f -> (body.length * initialGlobalPercent.coerceIn(0f, 1f)).toInt().coerceIn(0, body.length)
            else -> -1
        }
        if (targetOffset >= 0) {
            val line = layout.getLineForOffset(targetOffset)
            scrollState.scrollTo(layout.getLineTop(line).toInt().coerceAtLeast(0))
        } else {
            val saved = EbookProgressStore.loadScroll(ctx, bookId)
            if (saved > 0) scrollState.scrollTo(saved)
        }
        didRestoreStableLocation = true
    }

    DisposableEffect(bookId, text, textLayout, chapterBoundaries, initialGlobalPercent) {
        onDispose {
            val layout = textLayout
            val body = text
            if (layout != null && body != null && body.isNotEmpty()) {
                val line = layout.getLineForVerticalPosition(scrollState.value.toFloat())
                val globalOffset = layout.getLineStart(line).coerceIn(0, body.length)
                val position = EbookLocationModel.positionFromGlobalOffset(bookId, chapterBoundaries, globalOffset)
                EbookProgressStore.saveReadingPosition(ctx, position)
            }
            EbookProgressStore.saveScroll(ctx, bookId, scrollState.value)
        }
    }

    Scaffold(
        topBar = {
            BookTopBar(title, onMenu = onMenu, onBack = onBack)
        }
    ) { pad ->
        Column(
            modifier = Modifier
                .padding(pad)
                .fillMaxSize()
        ) {
            // Quick reader settings row (MVP)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AssistChip(
                    onClick = {
                        val v = (fontScale.value + 0.1f).coerceAtMost(1.6f)
                        fontScale.value = v
                        EbookProgressStore.setFontScale(ctx, v)
                    },
                    label = { Text("A+") }
                )
                AssistChip(
                    onClick = {
                        val v = (fontScale.value - 0.1f).coerceAtLeast(0.8f)
                        fontScale.value = v
                        EbookProgressStore.setFontScale(ctx, v)
                    },
                    label = { Text("A-") }
                )
                AssistChip(
                    onClick = {
                        val v = (lineHeight.value + 0.05f).coerceAtMost(1.8f)
                        lineHeight.value = v
                        EbookProgressStore.setLineHeight(ctx, v)
                    },
                    label = { Text("Line+") }
                )
                AssistChip(
                    onClick = {
                        val v = (lineHeight.value - 0.05f).coerceAtLeast(1.1f)
                        lineHeight.value = v
                        EbookProgressStore.setLineHeight(ctx, v)
                    },
                    label = { Text("Line-") }
                )
                AssistChip(
                    onClick = {
                        stripBookText.value = true
                        EbookProgressStore.setStripBookTextEnabled(ctx, true)
                    },
                    label = { Text("Clean ON") }
                )
                if (onListenWithTts != null) {
                    AssistChip(
                        onClick = {
                            val bodyText = text
                            val layout = textLayout
                            val progress = if (bodyText != null && layout != null && bodyText.isNotEmpty()) {
                                val line = layout.getLineForVerticalPosition(scrollState.value.toFloat())
                                val globalOffset = layout.getLineStart(line).coerceIn(0, bodyText.length)
                                globalOffset.toFloat() / bodyText.length.toFloat()
                            } else {
                                0f
                            }
                            onListenWithTts.invoke(progress.coerceIn(0f, 1f))
                        },
                        label = { Text("TTS Player") }
                    )
                }
            }
            Divider()
            if (loading && text == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            if (error != null && text == null) {
                Text(
                    "Error: ${error}",
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.error
                )
            }
            val body = text
            if (body != null) {
                val base = MaterialTheme.typography.bodyLarge
                val scaledFontSize = base.fontSize * fontScale.value
                val scaledLineHeight = scaledFontSize * lineHeight.value
                Text(
                    text = body,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(16.dp),
                    style = base.copy(fontSize = scaledFontSize, lineHeight = scaledLineHeight),
                    onTextLayout = { textLayout = it }
                )
            }
        }
    }
}

/**
 * Tiny helper so BookMode screens can access an Activity context without threading it through every call.
 * MainActivity provides it.
 */
val LocalAppContext = staticCompositionLocalOf<android.content.Context> {
    error("LocalAppContext not provided")
}


@Composable
private fun BookDetailBadge(text: String) {
    Surface(
        shape = MaterialTheme.shapes.small,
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
