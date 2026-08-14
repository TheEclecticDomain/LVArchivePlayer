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
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import theeclecticdomain.lvarchiveplayer.core.AppPrefs
import theeclecticdomain.lvarchiveplayer.core.SupportConfig
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogDb
import theeclecticdomain.lvarchiveplayer.viewmodel.DatabaseInfoViewModel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@Composable
internal fun DatabaseInfoScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val reportScope = rememberCoroutineScope()
    val viewModel: DatabaseInfoViewModel = viewModel(
        factory = DatabaseInfoViewModel.Factory(ctx.applicationContext)
    )
    val state by viewModel.uiState
    val bookCount = state.bookCount
    val authorCount = state.authorCount
    val audioCount = state.audioCount
    val dbSizeBytes = state.dbSizeBytes
    val dbPath = state.dbPath
    val updatedUtc = state.updatedUtc
    val sourceNote = state.sourceNote

    fun formatBytes(b: Long?): String {
        val v = b ?: return ""
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            v >= gb -> String.format("%.2f GB", v / gb)
            v >= mb -> String.format("%.2f MB", v / mb)
            v >= kb -> String.format("%.1f KB", v / kb)
            else -> "$v B"
        }
    }

    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onBack) { Text("Back") }
        }
        Spacer(Modifier.height(12.dp))
        Text("Database info", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))

        if (updatedUtc.isNotBlank()) Text("Catalog updated: $updatedUtc", style = MaterialTheme.typography.bodyMedium)
        if (sourceNote.isNotBlank()) Text(sourceNote, style = MaterialTheme.typography.bodySmall)

        Spacer(Modifier.height(10.dp))

        if (dbPath.isNotBlank()) Text("Installed DB path: $dbPath", style = MaterialTheme.typography.bodySmall)
        if (dbSizeBytes != null) Text("Installed DB size: ${formatBytes(dbSizeBytes)}", style = MaterialTheme.typography.bodySmall)

        Spacer(Modifier.height(10.dp))

        Text("Stats", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text("Books: ${bookCount ?: "…"}", style = MaterialTheme.typography.bodySmall)
        Text("Authors: ${authorCount ?: "…"}", style = MaterialTheme.typography.bodySmall)
        Text("Audio source rows: ${audioCount ?: "…"}", style = MaterialTheme.typography.bodySmall)

        Spacer(Modifier.height(12.dp))
        Text(
            "Note: the catalog database is bundled with the app (assets/catalog.db) and is copied into internal storage on first run. " +
                "If the bundled catalog changes (meta.updated_utc), the installed DB is replaced automatically on launch.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}


@Composable
internal fun AboutScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val reportScope = rememberCoroutineScope()
    val versionName = remember(ctx) {
        try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "unknown"
        } catch (_: Exception) {
            "unknown"
        }
    }

    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onBack) { Text("Back") }
        }
        Spacer(Modifier.height(12.dp))
        Text("About", style = MaterialTheme.typography.headlineSmall)
        Text(
            "LV Archive Player $versionName",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "LV Archive Player is an independent public-domain reading and listening app. " +
                    "It combines a bundled LibriVox audiobook catalog with a bundled Project Gutenberg book catalog, " +
                    "supports streaming and offline audiobook playback, EPUB/TXT reading, text-to-speech, notes, bookmarks, collections, " +
                    "and local audiobook/eBook imports.\n\n" +
                    "Audiobook recordings: LibriVox volunteers\n" +
                    "Audiobook file hosting: Internet Archive\n" +
                    "eBook catalog and texts: Project Gutenberg\n\n" +
                    "LV Archive Player is not an official LibriVox, Internet Archive, or Project Gutenberg application. " +
                    "Alpha software may contain incomplete features or defects.",
            style = MaterialTheme.typography.bodyMedium
        )

        Spacer(Modifier.height(12.dp))

        OutlinedButton(onClick = {
            reportScope.launch {
                val pm = ctx.packageManager
                val pkgName = ctx.packageName
                val ver = try { pm.getPackageInfo(pkgName, 0).versionName } catch (_: Exception) { "unknown" }
                val cat = try { CatalogDb.getMetaMainSafe(ctx, "updated_utc") } catch (_: Exception) { "" }

                val subject = "LV Archive Player Feedback (v$ver)"
                val body =
                    "Device: " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + "\n" +
                    "Android: " + android.os.Build.VERSION.RELEASE + " (SDK " + android.os.Build.VERSION.SDK_INT + ")\n" +
                    "App: " + pkgName + " v" + ver + "\n" +
                    "Catalog updated_utc: " + cat + "\n\n" +
                    "What happened?\n"

                val feedbackLink = SupportConfig.FEEDBACK_LINK_URL.trim()
                val feedbackEmail = SupportConfig.FEEDBACK_EMAIL.trim()
                val intent = when {
                    feedbackLink.isNotBlank() -> Intent(Intent.ACTION_VIEW, Uri.parse(feedbackLink))
                    feedbackEmail.isNotBlank() -> Intent(Intent.ACTION_SENDTO).apply {
                        data = Uri.parse("mailto:" + Uri.encode(feedbackEmail))
                        putExtra(Intent.EXTRA_SUBJECT, subject)
                        putExtra(Intent.EXTRA_TEXT, body)
                    }
                    else -> Intent.createChooser(
                        Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, subject)
                            putExtra(Intent.EXTRA_TEXT, subject + "\n\n" + body)
                        },
                        "Share feedback"
                    )
                }
                try { ctx.startActivity(intent) } catch (_: Exception) { }

            }
        }) { Text("Send feedback") }

        val website = SupportConfig.WEBSITE_URL.trim()
        if (website.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(onClick = {
                try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(website))) } catch (_: Exception) { }
            }) { Text("Project website") }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            "Tip: session cache lives in Android's cache storage and may be cleared by the OS when space is low.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}


internal data class ContinueListeningItem(
    val row: CatalogDb.BookRow,
    val listenedPercent: Int?
)

internal fun estimateContinueListeningPercent(
    context: android.content.Context,
    bookId: String,
    details: CatalogDb.BookDetails
): Int? {
    AppPrefs.listenedPercent(context, bookId)?.let { return it }

    val (mediaIndex, positionMs) = AppPrefs.loadPosition(context, bookId)
    val totalMs = (details.totaltimesecs ?: 0) * 1000L
    val partCount = maxOf(details.m4bParts.size, details.mp3Chapters.size, 1)

    if (partCount == 1 && totalMs > 0L) {
        return ((positionMs.coerceAtLeast(0L).toDouble() / totalMs.toDouble()) * 100.0).toInt().coerceIn(0, 100)
    }

    if (partCount > 1) {
        val clampedIndex = mediaIndex.coerceIn(0, partCount - 1)
        if (totalMs > 0L) {
            val approxPartMs = totalMs / partCount.toLong()
            if (approxPartMs > 0L) {
                val approxBookPos = clampedIndex.toLong() * approxPartMs + positionMs.coerceIn(0L, approxPartMs)
                return ((approxBookPos.toDouble() / totalMs.toDouble()) * 100.0).toInt().coerceIn(0, 100)
            }
        }
        return ((clampedIndex.toDouble() / partCount.toDouble()) * 100.0).toInt().coerceIn(0, 100)
    }

    return null
}

@Composable
internal fun ContinueListeningSection(
    items: List<ContinueListeningItem>,
    onSelect: (CatalogDb.BookRow) -> Unit
) {
    if (items.isEmpty()) return

    @Composable
    fun ContinueListeningPosterTile(item: ContinueListeningItem) {
        val row = item.row
        val primaryUrl = row.coverUrl?.takeIf { it.isNotBlank() }
        val fallbackUrl = if (row.id.startsWith("local_")) null else "https://archive.org/services/img/${row.id}"
        val imageUrl = primaryUrl ?: fallbackUrl

        Column(
            modifier = Modifier
                .width(150.dp)
                .clickable { onSelect(row) }
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(225.dp),
                shape = MaterialTheme.shapes.large
            ) {
                if (imageUrl != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(imageUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = row.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = row.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = row.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (!row.author.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = row.author!!,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item.listenedPercent?.let { pct ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "$pct% listened",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { pct.coerceIn(0, 100) / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(end = 4.dp)
    ) {
        items(items, key = { it.row.id }) { item ->
            ContinueListeningPosterTile(item)
        }
    }
    Spacer(Modifier.height(12.dp))
}
