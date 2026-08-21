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
import androidx.compose.foundation.Image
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import theeclecticdomain.lvarchiveplayer.R
import theeclecticdomain.lvarchiveplayer.core.AppPrefs
import theeclecticdomain.lvarchiveplayer.core.SupportConfig
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogDb
import theeclecticdomain.lvarchiveplayer.data.catalog.BookTextDb
import theeclecticdomain.lvarchiveplayer.downloads.DownloadDatabase
import theeclecticdomain.lvarchiveplayer.downloads.DownloadManager
import theeclecticdomain.lvarchiveplayer.navigation.APP_SCREEN_PADDING
import theeclecticdomain.lvarchiveplayer.navigation.StandardScreenScaffold
import theeclecticdomain.lvarchiveplayer.ui.components.BookRowCard
import theeclecticdomain.lvarchiveplayer.ui.components.BookThumbTile
import theeclecticdomain.lvarchiveplayer.ui.components.CoverThumb
import theeclecticdomain.lvarchiveplayer.ui.components.EmptyState
import theeclecticdomain.lvarchiveplayer.ui.components.SkeletonBookRowList
import theeclecticdomain.lvarchiveplayer.ui.components.ViewAllTile
import theeclecticdomain.lvarchiveplayer.ui.components.listItemAnim
import theeclecticdomain.lvarchiveplayer.util.AppErrorReporter
import theeclecticdomain.lvarchiveplayer.util.SnackbarManager
import theeclecticdomain.lvarchiveplayer.util.TempCachePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun LeftMenuButton(
    menuExpanded: Boolean,
    setMenuExpanded: (Boolean) -> Unit,
    onMenuHome: () -> Unit,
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
    onMenuDbInfo: () -> Unit
) {
    IconButton(onClick = { setMenuExpanded(true) }) {
        Icon(Icons.Filled.Menu, contentDescription = "Menu")
    }
}

@Composable
internal fun TitlesBrowseScreen(
    snackbarHostState: SnackbarHostState,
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
    onOpenBook: (String) -> Unit,
    onBackHome: () -> Unit
) {
    val ctx = LocalContext.current
    var letter by remember { mutableStateOf('A') }
    var filter by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<CatalogDb.BookRow>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(letter, filter) {
        loading = true
        rows = withContext(Dispatchers.IO) { CatalogDb.listTitlesMainSafe(ctx, letter, filter) }
        loading = false
    }

    StandardScreenScaffold(
        title = "Titles",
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
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .padding(APP_SCREEN_PADDING)
        ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            var open by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { open = true }) { Text(letter.toString()) }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    ('A'..'Z').forEach { c ->
                        DropdownMenuItem(text = { Text(c.toString()) }, onClick = {
                            open = false
                            letter = c
                        })
                    }
                }
            }

            OutlinedTextField(
                modifier = Modifier.weight(1f),
                value = filter,
                onValueChange = { filter = it },
                label = { Text("Filter") },
                singleLine = true
            )
        }

        Spacer(Modifier.height(12.dp))
        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
        }

        if (loading) {
            SkeletonBookRowList()
        } else if (rows.isEmpty()) {
            EmptyState(
                title = "No matches",
                message = "Try a different letter or filter."
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(rows, key = { it.id }) { b ->
                    BookRowCard(
                        title = b.title,
                        subtitle = b.author,
                        meta = b.durationHint,
                        coverUrl = b.coverUrl,
                        fallbackIdentifier = b.id,
                        onClick = { onOpenBook(b.id) },
                        modifier = Modifier.listItemAnim()
                    )
                }
            }
        }
    }
    }
}

@Composable
internal fun AuthorsBrowseScreen(
    snackbarHostState: SnackbarHostState,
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
    onOpenBook: (String) -> Unit,
    onPickAuthor: (String) -> Unit,
    onBackHome: () -> Unit
) {
    val ctx = LocalContext.current
    var letter by remember { mutableStateOf('A') }
    var filter by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<CatalogDb.AuthorRow>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(letter, filter) {
        loading = true
        rows = withContext(Dispatchers.IO) { CatalogDb.listAuthorsMainSafe(ctx, letter, filter) }
        loading = false
    }

    StandardScreenScaffold(
        title = "Authors",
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
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .padding(APP_SCREEN_PADDING)
        ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            var open by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { open = true }) { Text(letter.toString()) }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    ('A'..'Z').forEach { c ->
                        DropdownMenuItem(text = { Text(c.toString()) }, onClick = {
                            open = false
                            letter = c
                        })
                    }
                }
            }

            OutlinedTextField(
                modifier = Modifier.weight(1f),
                value = filter,
                onValueChange = { filter = it },
                label = { Text("Filter") },
                singleLine = true
            )
        }

        
        Spacer(Modifier.height(12.dp))

        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            SkeletonBookRowList(count = 6)
        } else if (rows.isEmpty()) {
            EmptyState(
                title = "No authors found",
                message = "Try a different letter or filter."
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(rows, key = { it.author }) { a ->
                    // Load a small preview set of this author's books to show a horizontal strip of thumbnails.
                    var preview by remember(a.author) { mutableStateOf<List<CatalogDb.BookRow>>(emptyList()) }
                    LaunchedEffect(a.author) {
                        preview = withContext(Dispatchers.IO) {
                            CatalogDb.listBooksByAuthorMainSafe(ctx, a.author, limit = 12)
                        }
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    a.author,
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(a.count.toString(), style = MaterialTheme.typography.bodySmall)
                            }

                            if (preview.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    item(key = "view_all_${a.author}") { ViewAllTile(label = "View all") { onPickAuthor(a.author) } }
                                    items(preview, key = { it.id }) { b ->
                                        BookThumbTile(
                                            title = b.title,
                                            coverUrl = b.coverUrl,
                                            fallbackIdentifier = b.id,
                                            onClick = { onOpenBook(b.id) }
                                        )
                                    }
                                }
                            } else {
                                Spacer(Modifier.height(10.dp))
                                // Lightweight skeleton strip to avoid empty jump while preview loads
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(4, key = { index -> "author_preview_skeleton_$index" }) {
                                        val t = rememberInfiniteTransition(label = "thumbPulse")
                                        val alpha by t.animateFloat(
                                            initialValue = 0.22f,
                                            targetValue = 0.08f,
                                            animationSpec = infiniteRepeatable(animation = tween(900), repeatMode = RepeatMode.Reverse),
                                            label = "alpha"
                                        )
                                        Box(
                                            Modifier
                                                .width(112.dp)
                                                .height(152.dp)
                                                .clip(MaterialTheme.shapes.large)
                                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            OutlinedButton(onClick = { onPickAuthor(a.author) }) { Text("Browse titles") }
                        }
                    }
                }
            }
        }
    }
}
}

@Composable
internal fun AuthorBooksScreen(
    author: String,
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
    onOpenBook: (String) -> Unit,
    onBackAuthors: () -> Unit
) {
    val ctx = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var rows by remember { mutableStateOf<List<CatalogDb.BookRow>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(author) {
        loading = true
        rows = withContext(Dispatchers.IO) { CatalogDb.listBooksByAuthorMainSafe(ctx, author) }
        loading = false
    }

    StandardScreenScaffold(
        title = author,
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
        onBack = onBackAuthors
    ) { pad ->
        Column(
            modifier = Modifier
                .padding(pad)
                .fillMaxSize()
                .padding(16.dp)
        ) {
            if (loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                SkeletonBookRowList(count = 6)
            } else if (rows.isEmpty()) {
                EmptyState(
                    title = "No titles found",
                    message = "This author has no titles in the current catalog."
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(rows, key = { it.id }) { b ->
                        BookRowCard(
                            title = b.title,
                            subtitle = b.author,
                            meta = b.durationHint,
                            coverUrl = b.coverUrl,
                            fallbackIdentifier = b.id,
                            onClick = { onOpenBook(b.id) },
                            modifier = Modifier.listItemAnim()
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DonateScreen(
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
    onBackHome: () -> Unit
) {
    val ctx = LocalContext.current
    fun openExternal(url: String) {
        try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {}
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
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
                onMenuDbInfo = onMenuDbInfo
            )
            Spacer(Modifier.width(8.dp))
            Text("Support", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.weight(1f))
            OutlinedButton(onClick = onBackHome) { Text("Back") }
        }

        Spacer(Modifier.height(16.dp))

        val pm = ctx.packageManager
        val pkgName = ctx.packageName
        val versionName = try { pm.getPackageInfo(pkgName, 0).versionName } catch (_: Exception) { "unknown" }
        val feedbackSubject = "LV Archive Player Feedback (v$versionName)"
        val feedbackBody =
            "Device: " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + "\n" +
                    "Android: " + android.os.Build.VERSION.RELEASE + " (SDK " + android.os.Build.VERSION.SDK_INT + ")\n" +
                    "App: " + pkgName + " v" + versionName + "\n\n" +
                    "What happened?\n"

        fun openFeedback() {
            val feedbackLink = SupportConfig.FEEDBACK_LINK_URL.trim()
            val feedbackEmail = SupportConfig.FEEDBACK_EMAIL.trim()
            val intent = when {
                feedbackLink.isNotBlank() -> Intent(Intent.ACTION_VIEW, Uri.parse(feedbackLink))
                feedbackEmail.isNotBlank() -> Intent(Intent.ACTION_SENDTO).apply {
                    data = Uri.parse("mailto:" + Uri.encode(feedbackEmail))
                    putExtra(Intent.EXTRA_SUBJECT, feedbackSubject)
                    putExtra(Intent.EXTRA_TEXT, feedbackBody)
                }
                else -> Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, feedbackSubject)
                        putExtra(Intent.EXTRA_TEXT, feedbackSubject + "\n\n" + feedbackBody)
                    },
                    "Share feedback"
                )
            }
            try { ctx.startActivity(intent) } catch (_: Exception) { }
        }

        Text(
            "LV Archive Player is free and ad-free. If you'd like to support development, testing, and preservation work, optional support is appreciated."
                    + "\n\nNeed help or want to report a bug? Use the feedback button below.",
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(12.dp))

        Card {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Feedback", style = MaterialTheme.typography.titleMedium)
                FilledTonalButton(onClick = { openFeedback() }, modifier = Modifier.fillMaxWidth()) { Text("Send feedback") }
                SupportConfig.WEBSITE_URL.trim().takeIf { it.isNotBlank() }?.let { website ->
                    OutlinedButton(onClick = { openExternal(website) }, modifier = Modifier.fillMaxWidth()) { Text("Project website") }
                }
                OutlinedButton(
                    onClick = { openExternal("https://theeclecticdomain.github.io/LVArchivePlayer/") },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Privacy Policy")
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Card {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Support the project", style = MaterialTheme.typography.titleMedium)
                val cashAppTag = SupportConfig.normalizedCashAppCashtag()
                val cashAppUrl = SupportConfig.cashAppUrl()
                if (cashAppTag != null && cashAppUrl != null) {
                    Text("Cash App: $cashAppTag", style = MaterialTheme.typography.bodyMedium)
                    Image(
                        painter = painterResource(R.drawable.cashapp_support_qr),
                        contentDescription = "Cash App QR code for $cashAppTag",
                        modifier = Modifier
                            .size(220.dp)
                            .align(Alignment.CenterHorizontally)
                    )
                    FilledTonalButton(onClick = { openExternal(cashAppUrl) }, modifier = Modifier.fillMaxWidth()) { Text("Open Cash App support link") }
                } else {
                    Text(
                        "A support link can be added later by filling in SupportConfig.CASH_APP_CASHTAG.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                OutlinedButton(onClick = { openExternal("https://librivox.org") }, modifier = Modifier.fillMaxWidth()) { Text("LibriVox") }
                OutlinedButton(onClick = { openExternal("https://archive.org") }, modifier = Modifier.fillMaxWidth()) { Text("Internet Archive") }
                OutlinedButton(onClick = { openExternal("https://www.gutenberg.org") }, modifier = Modifier.fillMaxWidth()) { Text("Project Gutenberg") }
            }
        }
    }
}

private data class SavedLibraryRow(
    val id: String,
    val title: String,
    val author: String?,
    val meta: String?,
    val coverUrl: String?,
    val isBookText: Boolean,
)

@Composable
internal fun SavedScreen(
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
    onOpenBook: (String) -> Unit,
    onBackHome: () -> Unit
) {
    val ctx = LocalContext.current
    var rows by remember { mutableStateOf<List<SavedLibraryRow>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect("saved") {
        loading = true
        rows = withContext(Dispatchers.IO) {
            val ids = AppPrefs.favoriteIds(ctx)
            ids.mapNotNull { rawId ->
                val id = rawId.trim()
                if (id.isBlank()) {
                    null
                } else if (id.startsWith("pg_", ignoreCase = true)) {
                    val d = BookTextDb.getDetailsByAnyId(ctx, id)
                    d?.let {
                        SavedLibraryRow(
                            id = it.id,
                            title = it.title,
                            author = it.author,
                            meta = listOfNotNull(
                                it.language?.takeIf { v -> v.isNotBlank() },
                                "Book Text"
                            ).joinToString(" · "),
                            coverUrl = it.coverUrl,
                            isBookText = true,
                        )
                    }
                } else {
                    val audio = CatalogDb.getDetails(ctx, id)
                    if (audio != null) {
                        SavedLibraryRow(
                            id = audio.id,
                            title = audio.title,
                            author = audio.author,
                            meta = audio.durationHint?.takeIf { it.isNotBlank() } ?: "Audiobook",
                            coverUrl = audio.coverUrl,
                            isBookText = false,
                        )
                    } else {
                        val text = BookTextDb.getDetailsByAnyId(ctx, id)
                        text?.let {
                            SavedLibraryRow(
                                id = it.id,
                                title = it.title,
                                author = it.author,
                                meta = listOfNotNull(
                                    it.language?.takeIf { v -> v.isNotBlank() },
                                    "Book Text"
                                ).joinToString(" · "),
                                coverUrl = it.coverUrl,
                                isBookText = true,
                            )
                        }
                    }
                }
            }
        }
        loading = false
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
                onMenuDbInfo = onMenuDbInfo
            )
            Spacer(Modifier.width(8.dp))
            Text("Saved", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.weight(1f))
            OutlinedButton(onClick = onBackHome) { Text("Back") }
        }

        Spacer(Modifier.height(12.dp))
        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
        }

        if (rows.isEmpty() && !loading) {
            Text("No saved books yet. Tap ‘Save’ on a book’s detail page.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                items(rows, key = { it.id }) { row ->
                    Card(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpenBook(row.id) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CoverThumb(coverUrl = row.coverUrl, fallbackIdentifier = row.id, sizeDp = 56)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(row.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (!row.author.isNullOrBlank()) {
                                    Text(row.author!!, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (!row.meta.isNullOrBlank()) {
                                    Text(row.meta, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DownloadsScreen(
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
    onBackHome: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var records by remember { mutableStateOf<List<DownloadDatabase.DownloadRecord>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    suspend fun refreshRecords() {
        records = withContext(Dispatchers.IO) {
            DownloadDatabase.listAllRecords(ctx).map { record ->
                if (!record.displayTitle.isNullOrBlank()) record
                else record.copy(displayTitle = resolveDownloadTitle(ctx, record))
            }
        }
        loading = false
    }

    LaunchedEffect(Unit) {
        while (true) {
            refreshRecords()
            val hasActive = records.any { it.status in activeDownloadStatuses }
            delay(if (hasActive) 1_000L else 3_000L)
        }
    }

    val groups = remember(records) { buildDownloadGroups(records) }
    val activeCount = groups.count { it.status in activeDownloadStatuses }
    val failedCount = groups.count { it.status == DownloadDatabase.STATUS_FAILED || it.status == DownloadDatabase.STATUS_MISSING_FILE }
    val completedCount = groups.count { it.status == DownloadDatabase.STATUS_COMPLETED }
    val storedBytes = groups
        .filter { it.status == DownloadDatabase.STATUS_COMPLETED }
        .sumOf { it.bytesDownloaded.coerceAtLeast(0L) }
    val networkMode = AppPrefs.downloadNetworkMode(ctx)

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
                onMenuDbInfo = onMenuDbInfo
            )
            Spacer(Modifier.width(8.dp))
            Text("Downloads", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.weight(1f))
            OutlinedButton(onClick = onBackHome) { Text("Back") }
        }

        Spacer(Modifier.height(12.dp))

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Download status", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Active: $activeCount • Completed: $completedCount • Needs attention: $failedCount",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Stored from tracked downloads: ${TempCachePolicy.formatBytes(storedBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Network: ${networkMode.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { DownloadManager.clearAllDownloads(ctx) }
                            refreshRecords()
                        }
                    }) { Text("Delete all") }
                    OutlinedButton(onClick = { scope.launch { refreshRecords() } }) { Text("Refresh") }
                    OutlinedButton(onClick = onMenuSettings) { Text("Network settings") }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        when {
            loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            groups.isEmpty() -> {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("No downloads yet.", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Queued, running, completed, and failed downloads will appear here once they are tracked in downloads.db.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            else -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(groups, key = { it.key }) { group ->
                    DownloadProgressCard(
                        group = group,
                        onCancel = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    DownloadManager.cancelTrackedWork(ctx, group.mediaKind, group.workId)
                                }
                                refreshRecords()
                                SnackbarManager.show("Download canceled")
                            }
                        },
                        onRetry = {
                            scope.launch {
                                val queuedOrStarted = withContext(Dispatchers.IO) {
                                    runCatching {
                                        DownloadManager.retryTrackedWork(
                                            context = ctx,
                                            mediaKind = group.mediaKind,
                                            workId = group.workId,
                                            preferWifi = AppPrefs.downloadWifiOnly(ctx),
                                        )
                                    }.getOrElse { throwable ->
                                        AppErrorReporter.report(
                                            context = ctx,
                                            userMessage = "Download retry failed.",
                                            technicalMessage = "mediaKind=${group.mediaKind} workId=${group.workId}",
                                            throwable = throwable,
                                        )
                                        0
                                    }
                                }
                                refreshRecords()
                                if (queuedOrStarted > 0) {
                                    SnackbarManager.show("Download retry started")
                                }
                            }
                        },
                        onDelete = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    DownloadManager.deleteTrackedWork(ctx, group.mediaKind, group.workId)
                                }
                                refreshRecords()
                            }
                        }
                    )
                }
            }
        }
    }
}

private val activeDownloadStatuses = setOf(
    DownloadDatabase.STATUS_RUNNING,
    DownloadDatabase.STATUS_QUEUED,
    DownloadDatabase.STATUS_WAITING_FOR_WIFI,
)

private val cancellableDownloadStatuses = setOf(
    DownloadDatabase.STATUS_RUNNING,
    DownloadDatabase.STATUS_QUEUED,
)

private val retryableDownloadStatuses = setOf(
    DownloadDatabase.STATUS_FAILED,
    DownloadDatabase.STATUS_MISSING_FILE,
    DownloadDatabase.STATUS_CANCELLED,
    DownloadDatabase.STATUS_WAITING_FOR_WIFI,
)

private data class DownloadUiGroup(
    val key: String,
    val mediaKind: String,
    val workId: String,
    val displayTitle: String?,
    val sourceSummary: String,
    val partCount: Int,
    val status: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val updatedAtMs: Long,
    val failureMessage: String?,
)

@Composable
private fun DownloadProgressCard(
    group: DownloadUiGroup,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
) {
    val progressKnown = group.totalBytes > 0L
    val progress = if (progressKnown) {
        (group.bytesDownloaded.toFloat() / group.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val percent = (progress * 100f).toInt().coerceIn(0, 100)

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = downloadGroupTitle(group),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${group.sourceSummary} • ${group.partCount} ${if (group.partCount == 1) "part" else "parts"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                AssistChip(
                    onClick = {},
                    label = { Text(downloadStatusLabel(group.status)) }
                )
            }

            if (group.status == DownloadDatabase.STATUS_RUNNING || group.status == DownloadDatabase.STATUS_QUEUED) {
                if (progressKnown) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "${TempCachePolicy.formatBytes(group.bytesDownloaded)} / ${TempCachePolicy.formatBytes(group.totalBytes)} • $percent%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(
                        text = "${TempCachePolicy.formatBytes(group.bytesDownloaded)} downloaded • size unknown",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val sizeText = if (progressKnown) {
                    "${TempCachePolicy.formatBytes(group.bytesDownloaded)} / ${TempCachePolicy.formatBytes(group.totalBytes)}"
                } else {
                    TempCachePolicy.formatBytes(group.bytesDownloaded)
                }
                Text(
                    text = sizeText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!group.failureMessage.isNullOrBlank() && group.status != DownloadDatabase.STATUS_CANCELLED) {
                Text(
                    text = group.failureMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Spacer(Modifier.weight(1f))
                if (group.status in cancellableDownloadStatuses) {
                    OutlinedButton(onClick = onCancel) { Text("Cancel") }
                }
                if (group.status in retryableDownloadStatuses) {
                    OutlinedButton(onClick = onRetry) { Text("Retry") }
                }
                OutlinedButton(onClick = onDelete) { Text("Delete") }
            }
        }
    }
}

private fun buildDownloadGroups(records: List<DownloadDatabase.DownloadRecord>): List<DownloadUiGroup> {
    return records
        .groupBy { "${it.mediaKind}|${it.workId}" }
        .map { (key, groupRecords) ->
            val sorted = groupRecords.sortedWith(compareBy<DownloadDatabase.DownloadRecord> { it.sourceType }.thenBy { it.partIndex })
            val status = aggregateDownloadStatus(sorted)
            val hasAnyKnownTotal = sorted.any { it.totalBytes > 0L }
            val allTotalsKnown = sorted.all { it.totalBytes > 0L }
            val totalBytes = when {
                allTotalsKnown -> sorted.sumOf { it.totalBytes.coerceAtLeast(0L) }
                hasAnyKnownTotal -> sorted.sumOf { it.totalBytes.coerceAtLeast(0L) }
                else -> -1L
            }
            val bytesDownloaded = sorted.sumOf { record ->
                when {
                    record.bytesDownloaded > 0L -> record.bytesDownloaded
                    record.status == DownloadDatabase.STATUS_COMPLETED && record.totalBytes > 0L -> record.totalBytes
                    else -> 0L
                }
            }
            val sourceSummary = sorted
                .map { it.sourceType.uppercase() }
                .distinct()
                .joinToString(" + ")
                .ifBlank { "Download" }

            DownloadUiGroup(
                key = key,
                mediaKind = sorted.firstOrNull()?.mediaKind.orEmpty(),
                workId = sorted.firstOrNull()?.workId.orEmpty(),
                displayTitle = sorted.firstNotNullOfOrNull { it.displayTitle?.takeIf { title -> title.isNotBlank() } },
                sourceSummary = sourceSummary,
                partCount = sorted.size,
                status = status,
                bytesDownloaded = bytesDownloaded,
                totalBytes = totalBytes,
                updatedAtMs = sorted.maxOfOrNull { it.updatedAtMs } ?: 0L,
                failureMessage = sorted.firstOrNull { !it.failureMessage.isNullOrBlank() }?.failureMessage,
            )
        }
        .sortedWith(compareBy<DownloadUiGroup> { downloadStatusSortRank(it.status) }.thenByDescending { it.updatedAtMs })
}

private fun aggregateDownloadStatus(records: List<DownloadDatabase.DownloadRecord>): String {
    val statuses = records.map { it.status }.toSet()
    return when {
        DownloadDatabase.STATUS_RUNNING in statuses -> DownloadDatabase.STATUS_RUNNING
        DownloadDatabase.STATUS_QUEUED in statuses -> DownloadDatabase.STATUS_QUEUED
        DownloadDatabase.STATUS_WAITING_FOR_WIFI in statuses -> DownloadDatabase.STATUS_WAITING_FOR_WIFI
        DownloadDatabase.STATUS_FAILED in statuses -> DownloadDatabase.STATUS_FAILED
        DownloadDatabase.STATUS_MISSING_FILE in statuses -> DownloadDatabase.STATUS_MISSING_FILE
        DownloadDatabase.STATUS_CANCELLED in statuses -> DownloadDatabase.STATUS_CANCELLED
        statuses.isNotEmpty() && statuses.all { it == DownloadDatabase.STATUS_COMPLETED } -> DownloadDatabase.STATUS_COMPLETED
        else -> records.firstOrNull()?.status ?: DownloadDatabase.STATUS_QUEUED
    }
}

private fun downloadStatusSortRank(status: String): Int = when (status) {
    DownloadDatabase.STATUS_RUNNING -> 0
    DownloadDatabase.STATUS_QUEUED -> 1
    DownloadDatabase.STATUS_WAITING_FOR_WIFI -> 2
    DownloadDatabase.STATUS_FAILED -> 3
    DownloadDatabase.STATUS_MISSING_FILE -> 4
    DownloadDatabase.STATUS_CANCELLED -> 5
    DownloadDatabase.STATUS_COMPLETED -> 6
    else -> 7
}

private fun downloadStatusLabel(status: String): String = when (status) {
    DownloadDatabase.STATUS_RUNNING -> "Downloading"
    DownloadDatabase.STATUS_QUEUED -> "Queued"
    DownloadDatabase.STATUS_WAITING_FOR_WIFI -> "Waiting for Wi‑Fi"
    DownloadDatabase.STATUS_COMPLETED -> "Complete"
    DownloadDatabase.STATUS_FAILED -> "Failed"
    DownloadDatabase.STATUS_MISSING_FILE -> "Missing file"
    DownloadDatabase.STATUS_CANCELLED -> "Canceled"
    else -> status.replace('_', ' ').replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
}

private fun downloadGroupTitle(group: DownloadUiGroup): String {
    group.displayTitle?.takeIf { it.isNotBlank() }?.let { return it }
    val type = when (group.mediaKind) {
        DownloadDatabase.MEDIA_KIND_AUDIOBOOK -> "Audiobook"
        DownloadDatabase.MEDIA_KIND_BOOK -> "Book"
        else -> "Download"
    }
    return "$type ${group.workId}"
}

private suspend fun resolveDownloadTitle(context: android.content.Context, record: DownloadDatabase.DownloadRecord): String? {
    return runCatching {
        when (record.mediaKind) {
            DownloadDatabase.MEDIA_KIND_AUDIOBOOK -> CatalogDb.getDetailsMainSafe(context, record.workId)?.title
            DownloadDatabase.MEDIA_KIND_BOOK -> BookTextDb.getDetailsMainSafe(context, record.workId)?.title
            else -> null
        }
    }.getOrNull()?.trim()?.takeIf { it.isNotBlank() }
}
