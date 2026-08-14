@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package theeclecticdomain.lvarchiveplayer.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import theeclecticdomain.lvarchiveplayer.core.AppPrefs
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogDb
import theeclecticdomain.lvarchiveplayer.data.catalog.BookTextDb
import theeclecticdomain.lvarchiveplayer.data.user.UserLibrary
import theeclecticdomain.lvarchiveplayer.local.LocalLibrary
import theeclecticdomain.lvarchiveplayer.ui.components.CoverThumb
import theeclecticdomain.lvarchiveplayer.util.NetworkUtils
import theeclecticdomain.lvarchiveplayer.util.SnackbarManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class OverrideEditorState(
    val speed: Float,
    val pitch: Float,
    val silenceSkip: Boolean,
    val volumeBoostDb: Int,
)

@Composable
internal fun DetailsScreen(
    d: CatalogDb.BookDetails,
    disallowCellular: Boolean,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onPlayFromPosition: (Long) -> Unit,
    onOpenLink: (String) -> Unit,
    onOpenLinkedBook: (String) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val localItem = remember(d.id) { if (d.id.startsWith("local_")) LocalLibrary.findById(ctx, d.id) else null }
    val canPlayCurrentItem = remember(localItem, d.id) { localItem?.let { LocalLibrary.hasPlayableAudioSource(ctx, it) } ?: true }
    var linkedBookId by remember(d.id) { mutableStateOf<String?>(null) }
    var linkedBookTitle by remember(d.id) { mutableStateOf<String?>(null) }
    var linkedLookupDone by remember(d.id) { mutableStateOf(d.id.startsWith("local_")) }

    LaunchedEffect(d.id) {
        if (d.id.startsWith("local_")) {
            linkedBookId = null
            linkedBookTitle = null
            linkedLookupDone = true
        } else {
            linkedLookupDone = false
            val resolvedLinkedId = withContext(Dispatchers.IO) { CatalogDb.findLinkedBookTextIdMainSafe(ctx, d.id) }
            linkedBookId = resolvedLinkedId
            linkedBookTitle = withContext(Dispatchers.IO) {
                resolvedLinkedId?.let { BookTextDb.getDetailsByAnyIdMainSafe(ctx, it)?.title }
            }
            linkedLookupDone = true
        }
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp)
    ) {

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onBack) { Text("Back") }
            Button(onClick = onPlay, enabled = canPlayCurrentItem) { Text("Play") }
        }
        Spacer(Modifier.height(12.dp))

        Text(d.title, style = MaterialTheme.typography.headlineSmall)
        if (!d.author.isNullOrBlank()) Text(d.author!!, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            when {
                localItem?.kind == LocalLibrary.ContentType.MUSIC -> {
                    DetailBadge("Local")
                    DetailBadge("Music")
                }
                localItem != null -> {
                    DetailBadge("Local")
                    DetailBadge("Audiobook")
                }
                else -> {
                    DetailBadge("LibriVox")
                    DetailBadge("Audiobook")
                }
            }
            if (!linkedBookId.isNullOrBlank()) DetailBadge("Paired")
        }
        Spacer(Modifier.height(8.dp))

        // Saved + share
        var isFav by remember(d.id) { mutableStateOf(false) }
        var isHidden by remember(d.id) { mutableStateOf(false) }
        var isFinished by remember(d.id) { mutableStateOf(false) }
        var showCollectionsDialog by remember { mutableStateOf(false) }
        var showOverridesDialog by remember { mutableStateOf(false) }

        LaunchedEffect(d.id) {
            val flags = withContext(Dispatchers.IO) {
                Triple(
                    AppPrefs.isFavorite(ctx, d.id),
                    AppPrefs.isHidden(ctx, d.id),
                    AppPrefs.isFinished(ctx, d.id),
                )
            }
            isFav = flags.first
            isHidden = flags.second
            isFinished = flags.third
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                scope.launch {
                    isFav = withContext(Dispatchers.IO) { AppPrefs.toggleFavorite(ctx, d.id) }
                    SnackbarManager.show(if (isFav) "Saved" else "Removed from Saved")
                }
            }) {
                Icon(if (isFav) Icons.Filled.Star else Icons.Outlined.StarBorder, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(if (isFav) "Saved" else "Save")
            }

            OutlinedButton(onClick = {
                val shareUrl = d.archiveItemUrl ?: d.librivoxUrl ?: d.librivoxProjectUrl
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, d.title)
                    putExtra(Intent.EXTRA_TEXT, listOfNotNull(d.title, shareUrl).joinToString("\n"))
                }
                try { ctx.startActivity(Intent.createChooser(intent, "Share")) } catch (_: Exception) {}
            }) {
                Icon(Icons.Filled.Share, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Share")
            }
        }
        Spacer(Modifier.height(8.dp))

        // Queue / Collections / Hide / Finished
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                scope.launch {
                    withContext(Dispatchers.IO) { UserLibrary.enqueue(ctx, d.id, playNext = false) }
                    SnackbarManager.show("Added to queue")
                }
            }) { Text("Add to queue") }

            OutlinedButton(onClick = { showCollectionsDialog = true }) { Text("Add to collection") }

            OutlinedButton(onClick = {
                scope.launch {
                    isHidden = withContext(Dispatchers.IO) { AppPrefs.toggleHidden(ctx, d.id) }
                    SnackbarManager.show(if (isHidden) "Hidden" else "Unhidden")
                }
            }) { Text(if (isHidden) "Unhide" else "Hide") }

            OutlinedButton(onClick = {
                scope.launch {
                    val nextFinished = !isFinished
                    withContext(Dispatchers.IO) { AppPrefs.markFinished(ctx, d.id, nextFinished) }
                    isFinished = nextFinished
                    SnackbarManager.show(if (isFinished) "Marked finished" else "Marked not finished")
                }
            }) { Text(if (isFinished) "Finished" else "Mark finished") }
        }

        Spacer(Modifier.height(8.dp))

        OutlinedButton(onClick = { showOverridesDialog = true }) { Text("Per-book settings") }

        if (showCollectionsDialog) {
            var collections by remember(d.id) { mutableStateOf<List<String>>(emptyList()) }
            var picked by remember(d.id) { mutableStateOf("") }

            LaunchedEffect(d.id) {
                val loaded = withContext(Dispatchers.IO) { UserLibrary.listCollections(ctx) }
                collections = loaded
                picked = loaded.firstOrNull().orEmpty()
            }

            AlertDialog(
                onDismissRequest = { showCollectionsDialog = false },
                confirmButton = {
                    TextButton(onClick = {
                        val target = picked.trim()
                        if (target.isNotBlank()) {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    UserLibrary.createCollection(ctx, target)
                                    UserLibrary.toggleInCollection(ctx, target, d.id)
                                }
                                SnackbarManager.show("Added to $target")
                                showCollectionsDialog = false
                            }
                        } else {
                            showCollectionsDialog = false
                        }
                    }) { Text("Add") }
                },
                dismissButton = { TextButton(onClick = { showCollectionsDialog = false }) { Text("Cancel") } },
                title = { Text("Add to collection") },
                text = {
                    Column {
                        if (collections.isEmpty()) {
                            Text("No collections yet. Create one from the Collections page.")
                        } else {
                            var expanded by remember { mutableStateOf(false) }
                            Box {
                                OutlinedButton(onClick = { expanded = true }) { Text(if (picked.isBlank()) "Choose" else picked) }
                                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                    collections.forEach { c ->
                                        DropdownMenuItem(text = { Text(c) }, onClick = {
                                            picked = c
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

        if (showOverridesDialog) {
            var loaded by remember(d.id) { mutableStateOf<OverrideEditorState?>(null) }

            LaunchedEffect(d.id) {
                loaded = withContext(Dispatchers.IO) {
                    val base = UserLibrary.getOverrides(ctx, d.id)
                    OverrideEditorState(
                        speed = base.speed ?: AppPrefs.savedSpeed(ctx),
                        pitch = base.pitch ?: AppPrefs.savedPitch(ctx),
                        silenceSkip = base.silenceSkip ?: AppPrefs.silenceSkipEnabled(ctx),
                        volumeBoostDb = base.volumeBoostDb ?: AppPrefs.volumeBoostDb(ctx),
                    )
                }
            }

            val state = loaded
            if (state != null) {
                var speed by remember(state) { mutableStateOf(state.speed) }
                var pitch by remember(state) { mutableStateOf(state.pitch) }
                var silence by remember(state) { mutableStateOf(state.silenceSkip) }
                var boost by remember(state) { mutableStateOf(state.volumeBoostDb) }

                AlertDialog(
                    onDismissRequest = { showOverridesDialog = false },
                    confirmButton = {
                        TextButton(onClick = {
                            val next = UserLibrary.BookOverrides(
                                speed = speed,
                                pitch = pitch,
                                silenceSkip = silence,
                                volumeBoostDb = boost
                            )
                            scope.launch {
                                withContext(Dispatchers.IO) { UserLibrary.setOverrides(ctx, d.id, next) }
                                SnackbarManager.show("Saved per-book settings")
                                showOverridesDialog = false
                            }
                        }) { Text("Save") }
                    },
                    dismissButton = { TextButton(onClick = { showOverridesDialog = false }) { Text("Cancel") } },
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
        }

        // Cover art (jpg from the item page). We use the catalog cover_url if available;
        // otherwise fall back to Archive.org's generic thumbnail endpoint.
        CoverThumb(
            coverUrl = d.coverUrl,
            fallbackIdentifier = d.archiveIdentifier ?: d.id,
            sizeDp = 180
        )
        Spacer(Modifier.height(8.dp))

        @Composable
        fun line(label: String, value: String?) {
            if (!value.isNullOrBlank()) Text("$label: $value", style = MaterialTheme.typography.bodySmall)
        }

        line("Authors", d.authors ?: d.author)
        line("Translators", d.translators)
        line("Readers", d.readers)
        line("Genres", d.genres)
        line("Language", d.language)
        if (d.totaltimesecs != null && d.totaltimesecs > 0) {
            val hrs = String.format("%.1f", d.totaltimesecs.toFloat() / 3600f)
            line("Duration", "≈ ${hrs}h (${d.totaltimesecs}s)")
        }

        if (localItem != null && !canPlayCurrentItem) {
            Spacer(Modifier.height(10.dp))
            Text(
                "This local audio file is no longer available. Re-import it from My Library if the folder moved or Android dropped access.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (!d.id.startsWith("local_")) {
            Spacer(Modifier.height(10.dp))
            Text("Paired book", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            when {
                !linkedLookupDone -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Text("Looking for a paired Book Text book…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                linkedBookId.isNullOrBlank() -> {
                    Text("No paired Book Text book is available for this recording yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> {
                    linkedBookTitle?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(6.dp))
                    }
                    FilledTonalButton(onClick = { onOpenLinkedBook(linkedBookId!!) }) {
                        Text("Open paired book")
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (!d.description.isNullOrBlank()) {
            Text("Summary", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(d.description!!, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
        }

        BookNotesSection(
            bookId = d.id,
            onPlayHere = onPlayFromPosition
        )

        Spacer(Modifier.height(12.dp))

        // Source link buttons removed per request (LibriVox / Archive.org / LV Project).
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = {
                scope.launch {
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
                try { ctx.startActivity(intent) } catch (_: Exception) { }

                }
            }) { Text("Report") }
        }

        Spacer(Modifier.height(12.dp))
        if (disallowCellular) {
            Text("Cellular playback is disabled in Settings.", style = MaterialTheme.typography.bodySmall)
        }
    }
}



@Composable
private fun DetailBadge(text: String) {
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
