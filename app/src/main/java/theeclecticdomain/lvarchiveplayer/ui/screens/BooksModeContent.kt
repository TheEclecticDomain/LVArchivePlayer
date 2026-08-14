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
import theeclecticdomain.lvarchiveplayer.core.MainActivity
import theeclecticdomain.lvarchiveplayer.data.catalog.BookTextDb
import theeclecticdomain.lvarchiveplayer.playback.tts.startTtsPlayer
import theeclecticdomain.lvarchiveplayer.playback.tts.toTtsSpec
import theeclecticdomain.lvarchiveplayer.reader.ReadiumReaderActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@androidx.compose.runtime.Composable
internal fun BooksModeContent(
    activity: MainActivity,
    openMenu: () -> Unit,
    launchReaderBookId: String? = null,
    launchReaderPercent: Float? = null,
    launchReaderSourceAudiobookId: String? = null,
    onLaunchConsumed: () -> Unit = {},
) {
    val ctx = LocalContext.current

    // Books-mode navigation state
    var currentBookPage by remember { mutableStateOf(BookPage.HOME) }
    var selectedBookId by remember { mutableStateOf<String?>(null) }
    var selectedBookDetails by remember { mutableStateOf<BookTextDb.BookDetails?>(null) }
    var selectedBookLoadFailed by remember { mutableStateOf(false) }
    var selectedAuthor by remember { mutableStateOf<String?>(null) }
    var launchedReaderPercent by remember { mutableStateOf<Float?>(null) }
    val booksModeScope = rememberCoroutineScope()

    // Ensure BookText DB is installed when entering Books mode.
    LaunchedEffect("book_text_install") {
        withContext(Dispatchers.IO) { BookTextDb.installOrUpdateMainSafe(activity) }
    }

    val openBook: (String) -> Unit = { id ->
        selectedBookId = id
        selectedBookDetails = null
        selectedBookLoadFailed = false
        launchedReaderPercent = null
        currentBookPage = BookPage.DETAILS
        booksModeScope.launch {
            val loaded = withContext(Dispatchers.IO) { BookTextDb.getDetailsByAnyIdMainSafe(activity, id) }
            selectedBookDetails = loaded
            selectedBookLoadFailed = loaded == null
        }
    }

    LaunchedEffect(launchReaderBookId, launchReaderPercent) {
        val raw = launchReaderBookId ?: return@LaunchedEffect
        val details = withContext(Dispatchers.IO) { BookTextDb.getDetailsByAnyIdMainSafe(activity, raw) }
        if (details != null) {
            selectedBookId = details.id
            selectedBookDetails = details
            selectedBookLoadFailed = false
            launchedReaderPercent = launchReaderPercent
            currentBookPage = BookPage.DETAILS

            val epubUrl = details.epubUrl
            if (!epubUrl.isNullOrBlank()) {
                ctx.startActivity(
                    ReadiumReaderActivity.newIntent(
                        context = ctx,
                        bookId = details.id,
                        title = details.title,
                        epubUrl = epubUrl,
                        initialProgression = launchReaderPercent,
                        sourceAudiobookId = launchReaderSourceAudiobookId,
                        forceOpenAtInitialProgression = launchReaderPercent != null
                    )
                )
            }
        }
        onLaunchConsumed()
    }

    when (currentBookPage) {
        BookPage.HOME -> {
            BookHomeScreen(
                onMenu = openMenu,
                onOpenTitles = { currentBookPage = BookPage.TITLES },
                onOpenAuthors = { currentBookPage = BookPage.AUTHORS },
                onOpenBook = openBook
            )
        }
        BookPage.TITLES -> {
            BookTitlesScreen(
                onMenu = openMenu,
                onOpenBook = openBook,
                onBackHome = { currentBookPage = BookPage.HOME }
            )
        }
        BookPage.AUTHORS -> {
            BookAuthorsScreen(
                onMenu = openMenu,
                onPickAuthor = { author ->
                    selectedAuthor = author
                    currentBookPage = BookPage.AUTHOR_BOOKS
                },
                onBackHome = { currentBookPage = BookPage.HOME }
            )
        }
        BookPage.AUTHOR_BOOKS -> {
            val author = selectedAuthor ?: ""
            BookAuthorBooksScreen(
                author = author,
                onMenu = openMenu,
                onOpenBook = openBook,
                onBackAuthors = { currentBookPage = BookPage.AUTHORS }
            )
        }
        BookPage.DETAILS -> {
            val details = selectedBookDetails
            if (details == null) {
                Scaffold(
                    topBar = {
                        BookTopBar(
                            "Book details",
                            onMenu = openMenu,
                            onBack = {
                                currentBookPage = BookPage.TITLES
                                selectedBookId = null
                                selectedBookLoadFailed = false
                            }
                        )
                    }
                ) { pad ->
                    Column(
                        modifier = Modifier
                            .padding(pad)
                            .fillMaxSize()
                            .padding(16.dp)
                    ) {
                        Text(if (selectedBookLoadFailed) "Book not found." else "Loading…")
                    }
                }
            } else {
                BookDetailsScreen(
                    details = details,
                    onMenu = openMenu,
                    onBack = {
                        currentBookPage = BookPage.HOME
                        selectedBookId = null
                        selectedBookDetails = null
                        selectedBookLoadFailed = false
                    },
                    onRead = {
                        val epubUrl = details.epubUrl
                        if (!epubUrl.isNullOrBlank()) {
                            ctx.startActivity(
                                ReadiumReaderActivity.newIntent(
                                    context = ctx,
                                    bookId = details.id,
                                    title = details.title,
                                    epubUrl = epubUrl,
                                    initialProgression = launchedReaderPercent,
                                    sourceAudiobookId = launchReaderSourceAudiobookId,
                                    forceOpenAtInitialProgression = launchedReaderPercent != null
                                )
                            )
                        }
                    },
                    onListenWithTts = {
                        val spec = details.toTtsSpec(launchReaderSourceAudiobookId)
                        if (spec != null) startTtsPlayer(ctx, spec, launchedReaderPercent)
                    }
                )
            }
        }
        BookPage.READER -> {
            currentBookPage = if (selectedBookDetails != null) BookPage.DETAILS else BookPage.HOME
        }
    }
}
