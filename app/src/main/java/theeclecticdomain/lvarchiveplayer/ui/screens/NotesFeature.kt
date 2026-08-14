@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package theeclecticdomain.lvarchiveplayer.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogDb
import theeclecticdomain.lvarchiveplayer.data.catalog.BookTextDb
import theeclecticdomain.lvarchiveplayer.data.user.UserLibrary
import theeclecticdomain.lvarchiveplayer.local.LocalLibrary
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class NoteResolvedItem(
    val note: UserLibrary.Note,
    val title: String,
    val author: String?,
    val sourceLabel: String,
    val canOpen: Boolean,
    val canJump: Boolean,
    val availabilityMessage: String? = null,
)

private const val UNATTACHED_NOTE_BOOK_ID = "__unattached_note__"

private fun isUnattachedNote(bookId: String): Boolean = bookId == UNATTACHED_NOTE_BOOK_ID

private enum class NoteSortOption(val label: String) {
    NEWEST_UPDATED("Newest"),
    OLDEST("Oldest"),
    TITLE_WORK("By work")
}

private fun noteTimeLabel(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val h = totalSeconds / 3600L
    val m = (totalSeconds % 3600L) / 60L
    val s = totalSeconds % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private fun formatAnnotationDate(ms: Long): String {
    if (ms <= 0L) return ""
    return runCatching {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))
    }.getOrElse { "" }
}

private fun parseNoteTimestamp(text: String): Long? {
    val raw = text.trim()
    if (raw.isBlank()) return null
    val parts = raw.split(":").map { it.trim() }
    return try {
        when (parts.size) {
            1 -> parts[0].toLongOrNull()?.times(1000L)
            2 -> {
                val m = parts[0].toLongOrNull() ?: return null
                val s = parts[1].toLongOrNull() ?: return null
                ((m * 60L) + s).times(1000L)
            }
            3 -> {
                val h = parts[0].toLongOrNull() ?: return null
                val m = parts[1].toLongOrNull() ?: return null
                val s = parts[2].toLongOrNull() ?: return null
                ((h * 3600L) + (m * 60L) + s).times(1000L)
            }
            else -> null
        }
    } catch (_: Throwable) {
        null
    }
}

private suspend fun resolveNoteItem(context: android.content.Context, note: UserLibrary.Note): NoteResolvedItem {
    if (isUnattachedNote(note.bookId)) {
        return NoteResolvedItem(
            note = note,
            title = "Unattached note",
            author = null,
            sourceLabel = "Notes",
            canOpen = false,
            canJump = false,
            availabilityMessage = null
        )
    }

    if (note.bookId.startsWith("local_")) {
        val item = LocalLibrary.findById(context, note.bookId)
        if (item == null) {
            return NoteResolvedItem(
                note = note,
                title = "Missing local item",
                author = null,
                sourceLabel = "Local",
                canOpen = false,
                canJump = false,
                availabilityMessage = "This imported local item is no longer available. Re-import it from My Library."
            )
        }
        val details = LocalLibrary.asDetails(item)
        val hasReadableBook = LocalLibrary.hasReadableBookSource(context, item)
        val hasPlayableAudio = LocalLibrary.hasPlayableAudioSource(context, item)
        val canOpen = hasReadableBook || hasPlayableAudio
        val availabilityMessage = when {
            hasReadableBook && hasPlayableAudio -> null
            hasPlayableAudio -> "Text file unavailable. Re-import to restore reading actions."
            hasReadableBook -> "Audio file unavailable. Re-import to restore listening actions."
            else -> "This imported local item is no longer available. Re-import it from My Library."
        }
        return NoteResolvedItem(
            note = note,
            title = details?.title ?: item.title,
            author = details?.author,
            sourceLabel = "Local",
            canOpen = canOpen,
            canJump = hasPlayableAudio,
            availabilityMessage = availabilityMessage
        )
    }

    if (note.bookId.startsWith("pg_")) {
        val details = BookTextDb.getDetailsByAnyIdMainSafe(context, note.bookId)
        return NoteResolvedItem(
            note = note,
            title = details?.title ?: note.bookId,
            author = details?.author,
            sourceLabel = "Book Text",
            canOpen = details != null,
            canJump = false,
            availabilityMessage = if (details == null) "This Book Text book is no longer available in the catalog." else null
        )
    }

    val details = CatalogDb.getDetailsMainSafe(context, note.bookId)
    val hasAudio = details?.m4bParts?.isNotEmpty() == true || details?.mp3Chapters?.isNotEmpty() == true
    return NoteResolvedItem(
        note = note,
        title = details?.title ?: note.bookId,
        author = details?.author,
        sourceLabel = "LibriVox",
        canOpen = details != null,
        canJump = hasAudio,
        availabilityMessage = if (details == null) "This audiobook is no longer available in the catalog." else null
    )
}

private fun filterAndSortNotes(
    rows: List<NoteResolvedItem>,
    query: String,
    sort: NoteSortOption,
): List<NoteResolvedItem> {
    val normalized = query.trim().lowercase(Locale.getDefault())
    val filtered = if (normalized.isBlank()) {
        rows
    } else {
        rows.filter { row ->
            listOf(
                row.note.title,
                row.note.body,
                row.title,
                row.author.orEmpty(),
                row.sourceLabel,
                noteTimeLabel(row.note.positionMs)
            ).joinToString("\n").lowercase(Locale.getDefault()).contains(normalized)
        }
    }

    return when (sort) {
        NoteSortOption.NEWEST_UPDATED -> filtered.sortedWith(
            compareByDescending<NoteResolvedItem> { it.note.updatedAtMs }.thenBy { it.title.lowercase(Locale.getDefault()) }
        )
        NoteSortOption.OLDEST -> filtered.sortedWith(
            compareBy<NoteResolvedItem> { it.note.createdAtMs }.thenBy { it.title.lowercase(Locale.getDefault()) }
        )
        NoteSortOption.TITLE_WORK -> filtered.sortedWith(
            compareBy<NoteResolvedItem>({ it.title.lowercase(Locale.getDefault()) }, { it.note.positionMs }, { it.note.updatedAtMs })
        )
    }
}


private fun wrapSelection(value: TextFieldValue, prefix: String, suffix: String = prefix, placeholder: String = "text"): TextFieldValue {
    val start = value.selection.min.coerceIn(0, value.text.length)
    val end = value.selection.max.coerceIn(0, value.text.length)
    val selected = value.text.substring(start, end).ifBlank { placeholder }
    val inserted = prefix + selected + suffix
    val nextText = value.text.replaceRange(start, end, inserted)
    val selectionStart = start + prefix.length
    val selectionEnd = selectionStart + selected.length
    return TextFieldValue(nextText, TextRange(selectionStart, selectionEnd))
}

private fun prefixSelectedLines(value: TextFieldValue, prefix: String): TextFieldValue {
    val start = value.selection.min.coerceIn(0, value.text.length)
    val end = value.selection.max.coerceIn(0, value.text.length)
    val lineStart = value.text.lastIndexOf('\n', (start - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
    val lineEnd = value.text.indexOf('\n', end).let { if (it < 0) value.text.length else it }
    val selectedBlock = value.text.substring(lineStart, lineEnd)
    val replacement = selectedBlock
        .split('\n')
        .joinToString("\n") { line -> if (line.startsWith(prefix)) line else prefix + line }
    val nextText = value.text.replaceRange(lineStart, lineEnd, replacement)
    return TextFieldValue(nextText, TextRange((end + prefix.length).coerceAtMost(nextText.length)))
}

private fun insertHeading(value: TextFieldValue): TextFieldValue = prefixSelectedLines(value, "## ")
private fun insertBullet(value: TextFieldValue): TextFieldValue = prefixSelectedLines(value, "• ")
private fun insertNumbered(value: TextFieldValue): TextFieldValue = prefixSelectedLines(value, "1. ")
private fun insertCheckbox(value: TextFieldValue): TextFieldValue = prefixSelectedLines(value, "☐ ")
private fun insertQuote(value: TextFieldValue): TextFieldValue = prefixSelectedLines(value, "> ")

@Composable
fun NoteEditorDialog(
    bookId: String,
    initialNote: UserLibrary.Note?,
    initialPositionMs: Long,
    onDismiss: () -> Unit,
    onSaved: (UserLibrary.Note) -> Unit,
    onDeleted: (() -> Unit)? = null,
    allowTimestamp: Boolean = true
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember(initialNote?.id, bookId, initialPositionMs) {
        mutableStateOf(initialNote?.title ?: "")
    }
    var body by remember(initialNote?.id, bookId, initialPositionMs) {
        mutableStateOf(TextFieldValue(initialNote?.body ?: ""))
    }
    var timestampText by remember(initialNote?.id, bookId, initialPositionMs) {
        mutableStateOf(noteTimeLabel(initialNote?.positionMs ?: initialPositionMs))
    }

    fun persistAndClose() {
        val resolvedPosition = if (allowTimestamp) {
            parseNoteTimestamp(timestampText) ?: (initialNote?.positionMs ?: initialPositionMs)
        } else {
            0L
        }
        val rawTitle = title.trim()
        val trimmedBody = body.text.trim()
        val isNew = initialNote == null
        if (isNew && rawTitle.isBlank() && trimmedBody.isBlank()) {
            onDismiss()
            return
        }
        val trimmedTitle = rawTitle.ifBlank {
            if (allowTimestamp) "Note at ${noteTimeLabel(resolvedPosition)}" else "Untitled note"
        }
        val nextNote = UserLibrary.Note(
            id = initialNote?.id ?: UUID.randomUUID().toString(),
            bookId = bookId,
            positionMs = resolvedPosition.coerceAtLeast(0L),
            title = trimmedTitle,
            body = trimmedBody,
            createdAtMs = initialNote?.createdAtMs ?: System.currentTimeMillis(),
            updatedAtMs = System.currentTimeMillis()
        )
        scope.launch {
            val saved = withContext(Dispatchers.IO) { UserLibrary.saveNote(ctx, nextNote) }
            onSaved(saved)
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = { persistAndClose() },
        title = { Text(if (initialNote == null) "Add note" else "Edit note") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Title") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                )
                if (allowTimestamp) {
                    OutlinedTextField(
                        value = timestampText,
                        onValueChange = { timestampText = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Timestamp (mm:ss or hh:mm:ss)") },
                        singleLine = true
                    )
                }
                Text("Text tools", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item("bold") { AssistChip(onClick = { body = wrapSelection(body, "**", "**", "bold text") }, label = { Text("Bold") }) }
                    item("italic") { AssistChip(onClick = { body = wrapSelection(body, "*", "*", "italic text") }, label = { Text("Italic") }) }
                    item("heading") { AssistChip(onClick = { body = insertHeading(body) }, label = { Text("Heading") }) }
                    item("bullet") { AssistChip(onClick = { body = insertBullet(body) }, label = { Text("Bullet") }) }
                    item("numbered") { AssistChip(onClick = { body = insertNumbered(body) }, label = { Text("Numbered") }) }
                    item("check") { AssistChip(onClick = { body = insertCheckbox(body) }, label = { Text("Check") }) }
                    item("quote") { AssistChip(onClick = { body = insertQuote(body) }, label = { Text("Quote") }) }
                    item("code") { AssistChip(onClick = { body = wrapSelection(body, "`", "`", "code") }, label = { Text("Code") }) }
                }
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Note") },
                    minLines = if (allowTimestamp) 6 else 10,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                )
                Text(
                    "Formatting is saved as plain text markers so notes stay portable.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { persistAndClose() }) { Text("Save") }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (initialNote != null && onDeleted != null) {
                    TextButton(onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { UserLibrary.deleteNote(ctx, bookId, initialNote.id) }
                            onDeleted()
                            onDismiss()
                        }
                    }) { Text("Delete") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
fun BookmarkEditorDialog(
    bookmark: UserLibrary.Bookmark,
    onDismiss: () -> Unit,
    onSaved: (UserLibrary.Bookmark) -> Unit,
    onDeleted: (() -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember(bookmark.id) { mutableStateOf(bookmark.title.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename bookmark") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Position ${noteTimeLabel(bookmark.positionMs)}",
                    style = MaterialTheme.typography.bodySmall
                )
                if (!bookmark.chapterLabel.isNullOrBlank()) {
                    Text(
                        bookmark.chapterLabel!!,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Bookmark title") },
                    placeholder = { Text("Optional custom title") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                )
                Text(
                    "Leave the title blank to fall back to the chapter name or a simple bookmark label.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    val saved = withContext(Dispatchers.IO) {
                        UserLibrary.saveBookmark(ctx, bookmark.copy(title = title.trim().ifBlank { null }))
                    }
                    onSaved(saved)
                    onDismiss()
                }
            }) { Text("Save") }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onDeleted != null) {
                    TextButton(onClick = {
                        onDeleted()
                        onDismiss()
                    }) { Text("Delete") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
fun BookNotesSection(
    bookId: String,
    onPlayHere: (Long) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var notes by remember(bookId) { mutableStateOf<List<UserLibrary.Note>>(emptyList()) }
    var editing by remember(bookId) { mutableStateOf<UserLibrary.Note?>(null) }

    fun refreshNotes() {
        scope.launch {
            notes = withContext(Dispatchers.IO) { UserLibrary.listNotes(ctx, bookId) }
        }
    }

    LaunchedEffect(bookId) {
        notes = withContext(Dispatchers.IO) { UserLibrary.listNotes(ctx, bookId) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Notes", style = MaterialTheme.typography.titleMedium)
            Text("(${notes.size})", style = MaterialTheme.typography.bodyMedium)
        }

        if (notes.isEmpty()) {
            Text("No notes yet for this title.", style = MaterialTheme.typography.bodySmall)
        } else {
            notes.forEach { note ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(note.title, style = MaterialTheme.typography.titleSmall)
                        Text(noteTimeLabel(note.positionMs), style = MaterialTheme.typography.bodySmall)
                        if (note.body.isNotBlank()) {
                            Text(note.body, style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onPlayHere(note.positionMs) }) { Text("Jump to note") }
                            OutlinedButton(onClick = { editing = note }) { Text("Edit") }
                        }
                    }
                }
            }
        }
    }

    val currentEditing = editing
    if (currentEditing != null) {
        NoteEditorDialog(
            bookId = bookId,
            initialNote = currentEditing,
            initialPositionMs = currentEditing.positionMs,
            onDismiss = { editing = null },
            onSaved = {
                refreshNotes()
            },
            onDeleted = {
                refreshNotes()
            }
        )
    }
}

@Composable
fun NotesHubOverlay(
    snackbarHostState: SnackbarHostState,
    onDismiss: () -> Unit,
    onOpenBook: (String) -> Unit,
    onPlayFromNote: (String, Long) -> Unit
) {
    val ctx = LocalContext.current
    var reloadToken by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf<List<NoteResolvedItem>>(emptyList()) }
    var editing by remember { mutableStateOf<UserLibrary.Note?>(null) }
    var creatingUnattachedNote by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(NoteSortOption.NEWEST_UPDATED) }
    var groupByWork by remember { mutableStateOf(false) }

    LaunchedEffect(reloadToken) {
        rows = withContext(Dispatchers.IO) {
            val notes = UserLibrary.listAllNotes(ctx)
            notes.map { resolveNoteItem(ctx, it) }
        }
    }

    val filteredRows by remember(rows, query, sort) {
        derivedStateOf { filterAndSortNotes(rows, query, sort) }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = { Text("Notes") },
                    navigationIcon = {
                        androidx.compose.material3.IconButton(onClick = onDismiss) {
                            androidx.compose.material3.Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        TextButton(onClick = { creatingUnattachedNote = true }) {
                            Text("New note")
                        }
                        androidx.compose.material3.IconButton(onClick = onDismiss) {
                            androidx.compose.material3.Icon(Icons.Filled.Close, contentDescription = "Close")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                )
            }
        ) { pad ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(pad)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Search notes") },
                        placeholder = { Text("Search note text, titles, authors, or timestamps") },
                        singleLine = true
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(NoteSortOption.values().toList(), key = { it.name }) { option ->
                            FilterChip(
                                selected = sort == option,
                                onClick = { sort = option },
                                label = { Text(option.label) }
                            )
                        }
                        item(key = "notes_group_by_work") {
                            FilterChip(
                                selected = groupByWork,
                                onClick = { groupByWork = !groupByWork },
                                label = { Text("Group by work") }
                            )
                        }
                    }
                }

                when {
                    rows.isEmpty() -> {
                        Box(Modifier.fillMaxSize().padding(24.dp)) {
                            Text("Your notes will show up here once you save them from a listening session, reading session, or the New note button.")
                        }
                    }
                    filteredRows.isEmpty() -> {
                        Box(Modifier.fillMaxSize().padding(24.dp)) {
                            Text("No notes match your current search.")
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (groupByWork) {
                                filteredRows
                                    .groupBy { it.title to it.author }
                                    .forEach { (key, groupRows) ->
                                        item("header_${key.first}_${key.second.orEmpty()}") {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 6.dp, bottom = 2.dp)
                                            ) {
                                                Text(key.first, style = MaterialTheme.typography.titleMedium)
                                                key.second?.takeIf { it.isNotBlank() }?.let {
                                                    Text(it, style = MaterialTheme.typography.bodySmall)
                                                }
                                            }
                                        }
                                        items(groupRows, key = { it.note.id }) { row ->
                                            NoteHubRow(
                                                row = row,
                                                onOpenBook = onOpenBook,
                                                onPlayFromNote = onPlayFromNote,
                                                onEdit = { editing = it }
                                            )
                                        }
                                    }
                            } else {
                                items(filteredRows, key = { it.note.id }) { row ->
                                    NoteHubRow(
                                        row = row,
                                        onOpenBook = onOpenBook,
                                        onPlayFromNote = onPlayFromNote,
                                        onEdit = { editing = it }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val currentEditing = editing
    if (currentEditing != null) {
        NoteEditorDialog(
            bookId = currentEditing.bookId,
            initialNote = currentEditing,
            initialPositionMs = currentEditing.positionMs,
            onDismiss = { editing = null },
            onSaved = {
                reloadToken += 1
            },
            onDeleted = {
                reloadToken += 1
            },
            allowTimestamp = !isUnattachedNote(currentEditing.bookId)
        )
    }

    if (creatingUnattachedNote) {
        NoteEditorDialog(
            bookId = UNATTACHED_NOTE_BOOK_ID,
            initialNote = null,
            initialPositionMs = 0L,
            onDismiss = { creatingUnattachedNote = false },
            onSaved = {
                reloadToken += 1
            },
            onDeleted = {
                reloadToken += 1
            },
            allowTimestamp = false
        )
    }
}

@Composable
private fun NoteHubRow(
    row: NoteResolvedItem,
    onOpenBook: (String) -> Unit,
    onPlayFromNote: (String, Long) -> Unit,
    onEdit: (UserLibrary.Note) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                row.note.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                row.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val metaBits = buildList {
                add(row.sourceLabel)
                row.author?.takeIf { it.isNotBlank() }?.let { add(it) }
                if (!isUnattachedNote(row.note.bookId)) add(noteTimeLabel(row.note.positionMs))
            }
            Text(
                metaBits.joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            formatAnnotationDate(row.note.updatedAtMs).takeIf { it.isNotBlank() }?.let {
                Text("Updated $it", style = MaterialTheme.typography.bodySmall)
            }
            if (row.note.body.isNotBlank()) {
                Text(row.note.body, style = MaterialTheme.typography.bodyMedium)
            }
            row.availabilityMessage?.takeIf { !row.canJump || !row.canOpen }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (row.canOpen) {
                    OutlinedButton(onClick = { onOpenBook(row.note.bookId) }) {
                        Text("Open item")
                    }
                }
                if (row.canJump) {
                    OutlinedButton(onClick = { onPlayFromNote(row.note.bookId, row.note.positionMs) }) {
                        Text("Jump to note")
                    }
                }
                OutlinedButton(onClick = { onEdit(row.note) }) { Text("Edit") }
            }
        }
    }
}
