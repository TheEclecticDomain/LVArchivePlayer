@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package theeclecticdomain.lvarchiveplayer.navigation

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
import androidx.compose.material.icons.filled.Search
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import theeclecticdomain.lvarchiveplayer.core.AppMode
import theeclecticdomain.lvarchiveplayer.core.AppPrefs
import theeclecticdomain.lvarchiveplayer.core.MainActivity
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogDb
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogReadiness
import theeclecticdomain.lvarchiveplayer.data.catalog.BookTextDb
import theeclecticdomain.lvarchiveplayer.downloads.DownloadManager
import theeclecticdomain.lvarchiveplayer.downloads.EbookDownloadManager
import theeclecticdomain.lvarchiveplayer.local.LocalLibrary
import theeclecticdomain.lvarchiveplayer.playback.player.MiniPlayerBar
import theeclecticdomain.lvarchiveplayer.playback.service.PlayerController
import theeclecticdomain.lvarchiveplayer.reader.ReadiumReaderActivity
import theeclecticdomain.lvarchiveplayer.search.SearchViewModel
import theeclecticdomain.lvarchiveplayer.ui.dialogs.CustomizeUiDialog
import theeclecticdomain.lvarchiveplayer.ui.dialogs.SettingsDialog
import theeclecticdomain.lvarchiveplayer.ui.screens.AboutScreen
import theeclecticdomain.lvarchiveplayer.ui.screens.BookPage
import theeclecticdomain.lvarchiveplayer.ui.screens.DatabaseInfoScreen
import theeclecticdomain.lvarchiveplayer.ui.screens.LocalAppContext
import theeclecticdomain.lvarchiveplayer.ui.screens.NotesHubOverlay
import theeclecticdomain.lvarchiveplayer.ui.theme.BackgroundMode
import theeclecticdomain.lvarchiveplayer.ui.theme.CustomImageBackground
import theeclecticdomain.lvarchiveplayer.ui.theme.DynamicMosaicBackground
import theeclecticdomain.lvarchiveplayer.ui.theme.LVAppTheme
import theeclecticdomain.lvarchiveplayer.ui.theme.MosaicArtCache
import theeclecticdomain.lvarchiveplayer.util.NetworkUtils
import theeclecticdomain.lvarchiveplayer.util.SnackbarManager
import theeclecticdomain.lvarchiveplayer.util.TempCachePolicy
import theeclecticdomain.lvarchiveplayer.viewmodel.AppNavigationViewModel
import theeclecticdomain.lvarchiveplayer.viewmodel.AppSettingsViewModel
import theeclecticdomain.lvarchiveplayer.viewmodel.ContinueListeningViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@androidx.compose.runtime.Composable
internal fun AppRoot(activity: MainActivity, startInDownloads: Boolean = false) {

            val navigationViewModel: AppNavigationViewModel = viewModel()
            val settingsViewModel: AppSettingsViewModel = viewModel(
                factory = AppSettingsViewModel.Factory(activity.applicationContext)
            )
            val continueListeningViewModel: ContinueListeningViewModel = viewModel(
                factory = ContinueListeningViewModel.Factory(activity.applicationContext)
            )
            var appMode by settingsViewModel.appModeState
            var themeMode by settingsViewModel.themeModeState
            var uiConfig by settingsViewModel.uiConfigState
            var mosaicEnabled by settingsViewModel.mosaicEnabledState
            var wifiOnlyCache by settingsViewModel.wifiOnlyCacheState
            var disallowCellular by settingsViewModel.disallowCellularState

            var showAbout by navigationViewModel.showAboutState
            var showSettings by navigationViewModel.showSettingsState
            var showCustomizeUi by navigationViewModel.showCustomizeUiState
            var showDbInfo by navigationViewModel.showDbInfoState
            var showNotesHub by navigationViewModel.showNotesHubState
            var currentBookPage by navigationViewModel.currentBookPageState
            var selectedBookAuthor by navigationViewModel.selectedBookAuthorState
            var selectedBookId by navigationViewModel.selectedBookIdState
            var selectedBookDetails by navigationViewModel.selectedBookDetailsState
            var localReaderItem by navigationViewModel.localReaderItemState
            var currentPage by navigationViewModel.currentPageState
            var selectedAuthor by navigationViewModel.selectedAuthorState
            var selectedCollection by navigationViewModel.selectedCollectionState
            var browseValue by navigationViewModel.browseValueState
            var menuExpanded by navigationViewModel.menuExpandedState
            var selectedId by navigationViewModel.selectedIdState
            var details by navigationViewModel.detailsState
            var showPlayer by navigationViewModel.showPlayerState
            var pairedReturnBookDetails by navigationViewModel.pairedReturnBookDetailsState
            var pairedReturnAudiobookDetails by navigationViewModel.pairedReturnAudiobookDetailsState
            var status by navigationViewModel.statusState
            var resultFavoriteRevision by navigationViewModel.resultFavoriteRevisionState
            var continueRows by continueListeningViewModel.rowsState

            LVAppTheme(themeMode = themeMode, ui = uiConfig) {
                CompositionLocalProvider(LocalAppContext provides activity) {
                                    val controller = remember { PlayerController(activity) }
                    val snackbarHostState = remember { SnackbarHostState() }
                    val catalogReadiness by CatalogReadiness.state.collectAsStateWithLifecycle()
                    val searchViewModel: SearchViewModel = viewModel(
                        factory = SearchViewModel.Factory(activity.applicationContext)
                    )
                    val searchState by searchViewModel.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(Unit) {
                    SnackbarManager.events.collect { ev ->
                        snackbarHostState.showSnackbar(
                            message = ev.message,
                            actionLabel = ev.actionLabel,
                            withDismissAction = true,
                            duration = SnackbarDuration.Short
                        )
                    }
                }

                var needsNotif by remember {
                    mutableStateOf(
                        Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    )
                }

                val requestNotifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                    needsNotif = Build.VERSION.SDK_INT >= 33 && !granted
                }

                val showIncompleteMenuEntries = false

                fun clearPairedNavigationTargets() {
                    navigationViewModel.clearPairedNavigationTargets()
                }

                fun goHome() {
                    navigationViewModel.openHome()
                }

                fun openTitles() {
                    navigationViewModel.openTitles()
                }

                fun openAuthors() {
                    navigationViewModel.openAuthors()
                }

                fun openDonate() {
                    navigationViewModel.openDonate()
                }

                fun openSaved() {
                    navigationViewModel.openSaved()
                }

                fun openMyLibrary() {
                    navigationViewModel.openMyLibrary()
                }

                fun openDownloads() {
                    navigationViewModel.openDownloads()
                }
                LaunchedEffect(startInDownloads) {
                    if (startInDownloads) openDownloads()
                }


                fun openStorage() {
                    navigationViewModel.openStorage()
                }

                fun openQueue() {
                    navigationViewModel.openQueue()
                }

                fun openCollections() {
                    navigationViewModel.openCollections()
                }

                fun openHidden() {
                    navigationViewModel.openHidden()
                }

                fun openRecent() {
                    navigationViewModel.openRecent()
                }

                fun openGenres() {
                    navigationViewModel.openGenres()
                }

                fun openLanguages() {
                    navigationViewModel.openLanguages()
                }

                fun openReaders() {
                    navigationViewModel.openReaders()
                }

                fun openBackup() {
                    navigationViewModel.openBackup()
                }

                fun openDiagnostics() {
                    navigationViewModel.openDiagnostics()
                }

                val scope = rememberCoroutineScope()

                // Durable detail loaders.
                //
                // Titles/Authors/Saved are rendered inside LibraryBrowseContent. In 0.34 their
                // click handlers launched detail DB work from a child rememberCoroutineScope, then
                // immediately set selectedId/selectedBookId. That removed the browse composable
                // from the tree and cancelled the child scope before the DB call could complete,
                // leaving the details screen stuck on "Loading…" forever.
                //
                // These loaders live at the root, so selecting a row can safely navigate first
                // and the root will finish resolving details even after the browse screen leaves
                // composition. They also recover from any older route that only sets the id.
                LaunchedEffect(selectedId) {
                    val id = selectedId
                    if (id == null || id.startsWith("local_")) return@LaunchedEffect
                    if (details?.id == id) return@LaunchedEffect

                    details = null
                    status = "Loading details…"
                    val loaded = runCatching {
                        withContext(Dispatchers.IO) { CatalogDb.getDetailsMainSafe(activity, id) }
                    }.getOrNull()

                    if (selectedId == id) {
                        if (loaded != null) {
                            details = loaded
                            status = ""
                        } else {
                            selectedId = null
                            details = null
                            status = "Audiobook not found."
                        }
                    }
                }

                LaunchedEffect(selectedBookId) {
                    val id = selectedBookId
                    if (id == null) return@LaunchedEffect
                    if (selectedBookDetails?.id == id) return@LaunchedEffect

                    selectedBookDetails = null
                    status = "Loading details…"
                    val loaded = runCatching {
                        withContext(Dispatchers.IO) { BookTextDb.getDetailsByAnyIdMainSafe(activity, id) }
                    }.getOrNull()

                    if (selectedBookId == id) {
                        if (loaded != null) {
                            selectedBookId = loaded.id
                            selectedBookDetails = loaded
                            status = ""
                        } else {
                            selectedBookId = null
                            selectedBookDetails = null
                            status = "Book not found."
                        }
                    }
                }

                fun playLocalItem(item: LocalLibrary.Item, resume: Boolean = true) {
                    if (!LocalLibrary.hasPlayableAudioSource(activity, item)) {
                        status = "This local audio file is no longer available. Re-import it from My Library."
                        return
                    }
                    val d = LocalLibrary.asDetails(item)
                    details = d
                    selectedId = item.id
                    controller.setWifiOnlyCache(wifiOnlyCache)
                    controller.setNowPlayingMeta(item.id, item.title, d.author, d.coverUrl)
                    controller.play(
                        bookId = item.id,
                        m4bParts = d.m4bParts,
                        mp3Chapters = d.mp3Chapters,
                        bookTotalTimeSecs = null,
                        forceMode = if (item.primaryAudioExt() == "m4b") "m4b" else "mp3",
                        resume = resume
                    )
                    showPlayer = true
                }

                fun openLocalItem(localId: String) {
                    val itm = LocalLibrary.findById(activity, localId)
                    if (itm != null) {
                        details = LocalLibrary.asDetails(itm)
                        selectedId = localId
                        showPlayer = false
                        localReaderItem = null
                    } else {
                        status = "Local file not found. Try re-importing it from My Library."
                    }
                }

                fun openNowPlaying(bookId: String) {
                    if (details?.id == bookId) {
                        showPlayer = true
                        return
                    }

                    if (bookId.startsWith("local_")) {
                        val itm = LocalLibrary.findById(activity, bookId)
                        if (itm != null && LocalLibrary.hasPlayableAudioSource(activity, itm)) {
                            details = LocalLibrary.asDetails(itm)
                            selectedId = bookId
                            showPlayer = true
                        } else {
                            status = "This local audio file is no longer available. Re-import it from My Library."
                        }
                        return
                    }

                    selectedId = bookId
                    status = "Loading details…"
                    scope.launch {
                        val d = withContext(Dispatchers.IO) {
                            CatalogDb.getDetailsMainSafe(activity, bookId)
                        }
                        details = d
                        status = ""
                        if (d != null) {
                            showPlayer = true
                        }
                    }
                }



                fun openReaderFromSearch(bookId: String, sourceAudiobookId: String? = null) {
                    val cleanBookId = bookId.trim()
                    if (cleanBookId.isBlank()) return
                    status = "Opening book…"
                    scope.launch {
                        val book = withContext(Dispatchers.IO) {
                            BookTextDb.getDetailsMainSafe(activity, cleanBookId) ?: BookTextDb.getDetailsByAnyIdMainSafe(activity, cleanBookId)
                        }
                        val epubUrl = book?.epubUrl
                        if (book == null) {
                            status = "Book not found."
                            return@launch
                        }
                        if (epubUrl.isNullOrBlank()) {
                            status = "EPUB unavailable for this title."
                            return@launch
                        }
                        activity.startActivity(
                            ReadiumReaderActivity.newIntent(
                                context = activity,
                                bookId = book.id,
                                title = book.title,
                                epubUrl = epubUrl,
                                sourceAudiobookId = sourceAudiobookId
                            )
                        )
                        status = ""
                    }
                }

                fun playAudiobookFromSearch(audiobookId: String) {
                    val cleanAudiobookId = audiobookId.trim()
                    if (cleanAudiobookId.isBlank()) return
                    if (!cleanAudiobookId.startsWith("local_") && disallowCellular && !NetworkUtils.isOnWifi(activity)) {
                        status = "Cellular playback is disabled in Settings."
                        return
                    }

                    status = "Loading audio…"
                    scope.launch {
                        val audiobook = withContext(Dispatchers.IO) {
                            if (cleanAudiobookId.startsWith("local_")) {
                                LocalLibrary.findById(activity, cleanAudiobookId)
                                    ?.takeIf { LocalLibrary.hasPlayableAudioSource(activity, it) }
                                    ?.let { LocalLibrary.asDetails(it) }
                            } else {
                                CatalogDb.getDetailsMainSafe(activity, cleanAudiobookId)
                            }
                        }

                        if (audiobook == null) {
                            status = if (cleanAudiobookId.startsWith("local_")) {
                                "Local file not found. Try re-importing it from My Library."
                            } else {
                                "Audiobook not found."
                            }
                            return@launch
                        }

                        clearPairedNavigationTargets()
                        selectedId = audiobook.id
                        details = audiobook
                            controller.setWifiOnlyCache(wifiOnlyCache)
                        controller.setNowPlayingMeta(audiobook.id, audiobook.title, audiobook.author, audiobook.coverUrl)
                        controller.play(
                            bookId = audiobook.id,
                            m4bParts = audiobook.m4bParts,
                            mp3Chapters = audiobook.mp3Chapters,
                            bookTotalTimeSecs = audiobook.totaltimesecs,
                            forceMode = if (audiobook.id.startsWith("local_") && audiobook.m4bParts.isNotEmpty()) "m4b" else null,
                            resume = true
                        )
                        showPlayer = true
                        status = ""
                    }
                }

                fun openSearchResultDetails(row: UnifiedSearchRow) {
                    status = "Loading details…"
                    scope.launch {
                        if (row.kind == LibraryMediaFilter.BOOKS) {
                            val d = withContext(Dispatchers.IO) {
                                BookTextDb.getDetailsMainSafe(activity, row.id)
                            }
                            clearPairedNavigationTargets()
                            selectedBookId = row.id
                            selectedBookDetails = d
                        } else {
                            clearPairedNavigationTargets()
                            selectedId = row.id
                            val d = withContext(Dispatchers.IO) {
                                CatalogDb.getDetailsMainSafe(activity, row.id)
                            }
                            details = d
                        }
                        status = ""
                    }
                }

                fun saveSearchResult(row: UnifiedSearchRow) {
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) { AppPrefs.toggleFavorite(activity, row.id) }
                        navigationViewModel.bumpResultFavoriteRevision()
                        SnackbarManager.show(if (saved) "Saved" else "Removed from Saved")
                    }
                }

                fun downloadSearchResult(row: UnifiedSearchRow) {
                    status = "Preparing download…"
                    scope.launch {
                        try {
                            if (row.kind == LibraryMediaFilter.BOOKS) {
                                val bookId = row.readBookId ?: row.id
                                val book = withContext(Dispatchers.IO) { BookTextDb.getDetailsMainSafe(activity, bookId) }
                                if (book == null) {
                                    status = "Book not found."
                                    return@launch
                                }
                                val result = withContext(Dispatchers.IO) {
                                    EbookDownloadManager.downloadForOffline(
                                        context = activity.applicationContext,
                                        book = book,
                                        preferWifi = AppPrefs.downloadWifiOnly(activity),
                                    )
                                }
                                SnackbarManager.show("Downloaded ${result.label}: ${book.title}")
                            } else {
                                val audioId = row.listenAudiobookId ?: row.id
                                val audiobook = withContext(Dispatchers.IO) { CatalogDb.getDetailsMainSafe(activity, audioId) }
                                if (audiobook == null) {
                                    status = "Audiobook not found."
                                    return@launch
                                }
                                val useM4b = audiobook.m4bParts.isNotEmpty()
                                val urls = if (useM4b) audiobook.m4bParts else audiobook.mp3Chapters
                                val ext = if (useM4b) "m4b" else "mp3"
                                if (urls.isEmpty()) {
                                    status = "No downloadable audio source found."
                                    return@launch
                                }
                                val preferWifi = AppPrefs.downloadWifiOnly(activity)
                                val queued = urls.mapIndexedNotNull { index, url ->
                                    DownloadManager.enqueuePartDownload(
                                        context = activity.applicationContext,
                                        bookId = audiobook.id,
                                        partIndex = index,
                                        url = url,
                                        ext = ext,
                                        preferWifi = preferWifi,
                                        displayTitle = audiobook.title,
                                    )
                                }.size
                                if (queued > 0) {
                                    SnackbarManager.show("Queued $queued audio download" + if (queued == 1) "" else "s")
                                } else {
                                    SnackbarManager.show("Download waiting for Wi‑Fi")
                                }
                            }
                        } catch (throwable: Throwable) {
                            val message = throwable.message?.takeIf { it.isNotBlank() } ?: throwable.javaClass.simpleName
                            SnackbarManager.show("Download failed: $message")
                        } finally {
                            status = ""
                        }
                    }
                }


                // Make the system back button navigate within the app rather than exiting.
                BackHandler(enabled = localReaderItem != null || showPlayer || selectedId != null || selectedBookId != null || selectedBookDetails != null || showSettings || showAbout || showDbInfo || currentPage != AppPage.HOME) {
                    when {
                        localReaderItem != null -> localReaderItem = null
                        showPlayer -> {
                            val returnBook = pairedReturnBookDetails
                            if (returnBook != null) {
                                showPlayer = false
                                selectedId = null
                                details = null
                                selectedBookId = returnBook.id
                                selectedBookDetails = returnBook
                                pairedReturnBookDetails = null
                            } else {
                                showPlayer = false
                            }
                        }
                        selectedBookId != null || selectedBookDetails != null -> {
                            val returnAudiobook = pairedReturnAudiobookDetails
                            if (returnAudiobook != null) {
                                selectedBookDetails = null
                                selectedBookId = null
                                selectedId = returnAudiobook.id
                                details = returnAudiobook
                                pairedReturnAudiobookDetails = null
                            } else {
                                selectedBookDetails = null
                                selectedBookId = null
                            }
                        }
                        selectedId != null -> {
                            selectedId = null
                            details = null
                            pairedReturnBookDetails = null
                        }
                        showSettings -> showSettings = false
                        showAbout -> showAbout = false
                        showDbInfo -> showDbInfo = false
                        currentPage == AppPage.AUTHOR_BOOKS -> {
                            currentPage = AppPage.AUTHORS
                            selectedAuthor = null
                        }
                        currentPage == AppPage.COLLECTION_DETAIL -> {
                            currentPage = AppPage.COLLECTIONS
                            selectedCollection = null
                        }
                        (currentPage == AppPage.BROWSE_GENRES || currentPage == AppPage.BROWSE_LANGUAGES || currentPage == AppPage.BROWSE_READERS) && browseValue != null -> {
                            browseValue = null
                        }
                        currentPage != AppPage.HOME -> goHome()
                    }
                }

                DisposableEffect(Unit) {
                    onDispose { controller.release() }
                }

                val nowPlayingBookId by controller.nowPlayingBookId.collectAsStateWithLifecycle(initialValue = null)
                val nowPlayingTitle by controller.nowPlayingTitle.collectAsStateWithLifecycle(initialValue = null)
                val nowPlayingAuthor by controller.nowPlayingAuthor.collectAsStateWithLifecycle(initialValue = null)
                val nowPlayingCover by controller.nowPlayingCoverUrl.collectAsStateWithLifecycle(initialValue = null)

                LaunchedEffect(Unit) {
                    settingsViewModel.setAppMode(AppMode.AUDIOBOOKS)
                    CatalogReadiness.prepare(activity.applicationContext)
                }



                fun openContinueListeningRow(row: CatalogDb.BookRow) {
                    status = "Loading…"
                    scope.launch {
                        val d = withContext(Dispatchers.IO) {
                            if (row.id.startsWith("local_")) {
                                LocalLibrary.findById(activity, row.id)
                                    ?.takeIf { LocalLibrary.hasPlayableAudioSource(activity, it) }
                                    ?.let { LocalLibrary.asDetails(it) }
                            } else {
                                CatalogDb.getDetailsMainSafe(activity, row.id)
                            }
                        }

                        if (d == null) {
                            status = if (row.id.startsWith("local_")) {
                                "Local file not found. Try re-importing it from My Library."
                            } else {
                                "Item not found."
                            }
                            return@launch
                        }

                        if (!d.id.startsWith("local_") && disallowCellular && !NetworkUtils.isOnWifi(activity)) {
                            status = "Cellular playback is disabled in Settings."
                            return@launch
                        }

                        details = d
                        selectedId = row.id
                            controller.setWifiOnlyCache(wifiOnlyCache)
                        controller.setNowPlayingMeta(d.id, d.title, d.author, d.coverUrl)
                        controller.play(
                            bookId = d.id,
                            m4bParts = d.m4bParts,
                            mp3Chapters = d.mp3Chapters,
                            bookTotalTimeSecs = d.totaltimesecs,
                            forceMode = if (row.id.startsWith("local_") && d.m4bParts.isNotEmpty()) "m4b" else null,
                            resume = true
                        )
                        showPlayer = true
                        status = ""
                    }
                }


                

                
                val currentPageSlot = mutableSlot({ currentPage }, { currentPage = it })
                val selectedAuthorSlot = mutableSlot({ selectedAuthor }, { selectedAuthor = it })
                val selectedCollectionSlot = mutableSlot({ selectedCollection }, { selectedCollection = it })
                val browseValueSlot = mutableSlot({ browseValue }, { browseValue = it })
                val menuExpandedSlot = mutableSlot({ menuExpanded }, { menuExpanded = it })
                val showSettingsSlot = mutableSlot({ showSettings }, { showSettings = it })
                val showAboutSlot = mutableSlot({ showAbout }, { showAbout = it })
                val showDbInfoSlot = mutableSlot({ showDbInfo }, { showDbInfo = it })
                val selectedIdSlot = mutableSlot({ selectedId }, { selectedId = it })
                val detailsSlot = mutableSlot({ details }, { details = it })
                val selectedBookIdSlot = mutableSlot({ selectedBookId }, { selectedBookId = it })
                val selectedBookDetailsSlot = mutableSlot({ selectedBookDetails }, { selectedBookDetails = it })
                val showPlayerSlot = mutableSlot({ showPlayer }, { showPlayer = it })
                val pairedReturnBookDetailsSlot = mutableSlot({ pairedReturnBookDetails }, { pairedReturnBookDetails = it })
                val pairedReturnAudiobookDetailsSlot = mutableSlot({ pairedReturnAudiobookDetails }, { pairedReturnAudiobookDetails = it })
                val statusSlot = mutableSlot({ status }, { status = it })
                @Composable
                fun LibraryBrowsePrimaryRoutes() {
                    AppRootLibraryBrowsePrimaryRoutes(
                        activity = activity,
                        snackbarHostState = snackbarHostState,
                        currentPage = currentPageSlot,
                        selectedAuthor = selectedAuthorSlot,
                        menuExpanded = menuExpandedSlot,
                        showSettings = showSettingsSlot,
                        showAbout = showAboutSlot,
                        showDbInfo = showDbInfoSlot,
                        selectedId = selectedIdSlot,
                        details = detailsSlot,
                        selectedBookId = selectedBookIdSlot,
                        selectedBookDetails = selectedBookDetailsSlot,
                        showPlayer = showPlayerSlot,
                        clearPairedNavigationTargets = { clearPairedNavigationTargets() },
                        openLocalItem = { localId -> openLocalItem(localId) },
                        goHome = { goHome() },
                        openTitles = { openTitles() },
                        openAuthors = { openAuthors() },
                        openMyLibrary = { openMyLibrary() },
                        openSaved = { openSaved() },
                        openQueue = { openQueue() },
                        openCollections = { openCollections() },
                        openHidden = { openHidden() },
                        openRecent = { openRecent() },
                        openDownloads = { openDownloads() },
                        openGenres = { openGenres() },
                        openLanguages = { openLanguages() },
                        openReaders = { openReaders() },
                        openDonate = { openDonate() },
                        openBackup = { openBackup() },
                        openDiagnostics = { openDiagnostics() },
                    )
                }

                @Composable
                fun LibraryBrowseCollectionRoutes() {
                    AppRootLibraryBrowseCollectionRoutes(
                        activity = activity,
                        snackbarHostState = snackbarHostState,
                        currentPage = currentPageSlot,
                        selectedCollection = selectedCollectionSlot,
                        menuExpanded = menuExpandedSlot,
                        showSettings = showSettingsSlot,
                        showAbout = showAboutSlot,
                        showDbInfo = showDbInfoSlot,
                        selectedId = selectedIdSlot,
                        details = detailsSlot,
                        selectedBookId = selectedBookIdSlot,
                        selectedBookDetails = selectedBookDetailsSlot,
                        clearPairedNavigationTargets = { clearPairedNavigationTargets() },
                        goHome = { goHome() },
                        openTitles = { openTitles() },
                        openAuthors = { openAuthors() },
                        openMyLibrary = { openMyLibrary() },
                        openSaved = { openSaved() },
                        openQueue = { openQueue() },
                        openCollections = { openCollections() },
                        openHidden = { openHidden() },
                        openRecent = { openRecent() },
                        openDownloads = { openDownloads() },
                        openGenres = { openGenres() },
                        openLanguages = { openLanguages() },
                        openReaders = { openReaders() },
                        openDonate = { openDonate() },
                        openBackup = { openBackup() },
                        openDiagnostics = { openDiagnostics() },
                    )
                }

                @Composable
                fun LibraryBrowseFacetRoutes() {
                    AppRootLibraryBrowseFacetRoutes(
                        activity = activity,
                        snackbarHostState = snackbarHostState,
                        currentPage = currentPageSlot,
                        browseValue = browseValueSlot,
                        menuExpanded = menuExpandedSlot,
                        showSettings = showSettingsSlot,
                        showAbout = showAboutSlot,
                        showDbInfo = showDbInfoSlot,
                        selectedId = selectedIdSlot,
                        details = detailsSlot,
                        goHome = { goHome() },
                        openTitles = { openTitles() },
                        openAuthors = { openAuthors() },
                        openMyLibrary = { openMyLibrary() },
                        openSaved = { openSaved() },
                        openQueue = { openQueue() },
                        openCollections = { openCollections() },
                        openHidden = { openHidden() },
                        openRecent = { openRecent() },
                        openDownloads = { openDownloads() },
                        openGenres = { openGenres() },
                        openLanguages = { openLanguages() },
                        openReaders = { openReaders() },
                        openDonate = { openDonate() },
                        openBackup = { openBackup() },
                        openDiagnostics = { openDiagnostics() },
                    )
                }

                @Composable
                fun LibraryBrowseSecondaryRoutes() {
                    when (currentPage) {
                        AppPage.COLLECTIONS,
                        AppPage.COLLECTION_DETAIL,
                        AppPage.HIDDEN,
                        AppPage.RECENTLY_ADDED -> LibraryBrowseCollectionRoutes()
                        else -> LibraryBrowseFacetRoutes()
                    }
                }

                @Composable
                fun LibraryBrowseContent() {
                    AppRootLibraryBrowseContent(
                        activity = activity,
                        currentPage = currentPageSlot,
                        selectedId = selectedIdSlot,
                        selectedBookDetails = selectedBookDetailsSlot,
                        details = detailsSlot,
                        showPlayer = showPlayerSlot,
                        continueRows = continueRows,
                        onRefreshContinueRows = { continueListeningViewModel.refreshHomeRows() },
                        needsNotif = needsNotif,
                        catalogReadiness = catalogReadiness,
                        nowPlayingBookId = nowPlayingBookId,
                        nowPlayingTitle = nowPlayingTitle,
                        nowPlayingAuthor = nowPlayingAuthor,
                        nowPlayingCover = nowPlayingCover,
                        controller = controller,
                        scope = scope,
                        searchState = searchState,
                        searchViewModel = searchViewModel,
                        resultFavoriteRevision = resultFavoriteRevision,
                        onRequestNotificationPermission = { requestNotifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        openNowPlaying = { bookId -> openNowPlaying(bookId) },
                        openContinueListeningRow = { row -> openContinueListeningRow(row) },
                        openTitles = { openTitles() },
                        openAuthors = { openAuthors() },
                        openGenres = { openGenres() },
                        openLanguages = { openLanguages() },
                        openReaders = { openReaders() },
                        openSearchResultDetails = { row -> openSearchResultDetails(row) },
                        openReaderFromSearch = { bookId, sourceAudiobookId -> openReaderFromSearch(bookId, sourceAudiobookId = sourceAudiobookId) },
                        playAudiobookFromSearch = { audiobookId -> playAudiobookFromSearch(audiobookId) },
                        downloadSearchResult = { row -> downloadSearchResult(row) },
                        saveSearchResult = { row -> saveSearchResult(row) },
                        primaryRoutes = { LibraryBrowsePrimaryRoutes() },
                        secondaryRoutes = { LibraryBrowseSecondaryRoutes() },
                    )
                }

                @Composable
                fun BookDetailsContent() {
                    AppRootBookDetailsContent(
                        activity = activity,
                        selectedBookDetails = selectedBookDetailsSlot,
                        selectedBookId = selectedBookIdSlot,
                        selectedId = selectedIdSlot,
                        details = detailsSlot,
                        pairedReturnBookDetails = pairedReturnBookDetailsSlot,
                        pairedReturnAudiobookDetails = pairedReturnAudiobookDetailsSlot,
                        showPlayer = showPlayerSlot,
                        status = statusSlot,
                        controller = controller,
                        wifiOnlyCache = wifiOnlyCache,
                        disallowCellular = disallowCellular,
                        scope = scope,
                    )
                }

                @Composable
                fun PlayerContent() {
                    AppRootPlayerContent(
                        activity = activity,
                        details = detailsSlot,
                        selectedId = selectedIdSlot,
                        selectedBookId = selectedBookIdSlot,
                        selectedBookDetails = selectedBookDetailsSlot,
                        pairedReturnBookDetails = pairedReturnBookDetailsSlot,
                        showPlayer = showPlayerSlot,
                        menuExpanded = menuExpandedSlot,
                        status = statusSlot,
                        controller = controller,
                        disallowCellular = disallowCellular,
                        uiConfig = uiConfig,
                        scope = scope,
                    )
                }

                @Composable
                fun DetailsContent() {
                    AppRootAudiobookDetailsContent(
                        activity = activity,
                        selectedId = selectedIdSlot,
                        details = detailsSlot,
                        selectedBookId = selectedBookIdSlot,
                        selectedBookDetails = selectedBookDetailsSlot,
                        pairedReturnAudiobookDetails = pairedReturnAudiobookDetailsSlot,
                        showPlayer = showPlayerSlot,
                        status = statusSlot,
                        controller = controller,
                        wifiOnlyCache = wifiOnlyCache,
                        disallowCellular = disallowCellular,
                        scope = scope,
                    )
                }

                val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
                val drawerScope = scope

                LaunchedEffect(menuExpanded) {
                    if (menuExpanded) drawerState.open() else drawerState.close()
                }
                LaunchedEffect(drawerState) {
                    snapshotFlow { drawerState.currentValue }
                        .distinctUntilChanged()
                        .collect { v ->
                            val open = v == DrawerValue.Open
                            if (menuExpanded != open) menuExpanded = open
                        }
                }

                ModalNavigationDrawer(
                    drawerState = drawerState,
                    drawerContent = {
                        AppRootDrawerContent(
                            appMode = appMode,
                            currentPage = currentPage,
                            currentBookPage = currentBookPage,
                            showNotesHub = showNotesHub,
                            showIncompleteMenuEntries = showIncompleteMenuEntries,
                            onCloseDrawer = { menuExpanded = false; drawerScope.launch { drawerState.close() } },
                            onHome = { goHome() },
                            onBookHome = { navigationViewModel.resetBookRoute(BookPage.HOME) },
                            onMyLibrary = { openMyLibrary() },
                            onTitles = { openTitles() },
                            onBookTitles = { navigationViewModel.resetBookRoute(BookPage.TITLES) },
                            onAuthors = { openAuthors() },
                            onBookAuthors = { navigationViewModel.resetBookRoute(BookPage.AUTHORS) },
                            onSaved = { openSaved() },
                            onDownloads = { openDownloads() },
                            onStorage = { openStorage() },
                            onQueue = { openQueue() },
                            onCollections = { openCollections() },
                            onNotes = { showNotesHub = true },
                            onHidden = { openHidden() },
                            onRecent = { openRecent() },
                            onGenres = { openGenres() },
                            onLanguages = { openLanguages() },
                            onReaders = { openReaders() },
                            onDonate = { openDonate() },
                            onBackup = { openBackup() },
                            onDiagnostics = { openDiagnostics() },
                            onSettings = { showSettings = true },
                            onAbout = { showAbout = true },
                            onDbInfo = { showDbInfo = true },
                        )
                    }
                ) {


                val surfaceColor = if (!showPlayer && mosaicEnabled) Color.Transparent else MaterialTheme.colorScheme.background
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = surfaceColor
                ) {
                    Box(Modifier.fillMaxSize()) {
                        // Global background (everything except Now Playing).
                        if (!showPlayer) {
                            val scrim = if (uiConfig.enabled) uiConfig.backgroundColor() else MaterialTheme.colorScheme.background

                            when {
                                uiConfig.enabled &&
                                    uiConfig.backgroundMode == BackgroundMode.IMAGE &&
                                    !uiConfig.backgroundImageUri.isNullOrBlank() -> {
                                    CustomImageBackground(
                                        uriString = uiConfig.backgroundImageUri,
                                        modifier = Modifier.matchParentSize(),
                                        scrimColor = scrim
                                    )
                                }

                                uiConfig.enabled && uiConfig.backgroundMode == BackgroundMode.SOLID -> {
                                    Box(
                                        Modifier
                                            .matchParentSize()
                                            .background(scrim.copy(alpha = 1f))
                                    )
                                }

                                mosaicEnabled -> {
                                    DynamicMosaicBackground(
                                        enabled = true,
                                        mode = appMode,
                                        modifier = Modifier.matchParentSize(),
                                        scrimColor = scrim
                                    )
                                }

                                else -> {
                                    Box(
                                        Modifier
                                            .matchParentSize()
                                            .background(MaterialTheme.colorScheme.background)
                                    )
                                }
                            }
                        }
                    // Insets:
                    // - Inset-safe screens: apply safeDrawing padding so content never draws under system bars.
                    // - Now Playing: immersive, draws edge-to-edge and manages system bars itself.
                    val rootModifier = if (showPlayer) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(APP_SCREEN_PADDING)
                    }
                    Column(rootModifier) {

						// Keep the big header only on the HOME feed.
						// IMPORTANT: Never show this header on Now Playing (immersive) or on sub-screens.
						if (currentPage == AppPage.HOME && !showPlayer && selectedId == null && selectedBookId == null && selectedBookDetails == null && !showAbout && !showDbInfo) {
							Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
								IconButton(onClick = { menuExpanded = true }) {
									Icon(Icons.Filled.Menu, contentDescription = "Menu")
								}
							}
							Spacer(Modifier.height(4.dp))
						}

                        val selectedLocalItem = selectedId
                            ?.takeIf { it.startsWith("local_") }
                            ?.let { LocalLibrary.findById(activity, it) }

                        val screenKey by remember {
                            derivedStateOf {
                                when {
                                    localReaderItem != null -> "local_reader"
                                    showPlayer -> "player"
                                    showAbout -> "about"
                                    showDbInfo -> "dbinfo"
                                    selectedId != null -> "details_${selectedId ?: ""}"
                                    selectedBookId != null -> "work_book_${selectedBookId ?: selectedBookDetails?.id ?: ""}"
                                    selectedBookDetails != null -> "work_book_${selectedBookDetails?.id ?: ""}"
                                    else -> "page_${currentPage.name}_${browseValue ?: ""}_${selectedAuthor ?: ""}_${selectedCollection ?: ""}"
                                }
                            }
                        }

                        AnimatedContent(
                            targetState = screenKey,
                            transitionSpec = {
                                (fadeIn(tween(160)) togetherWith fadeOut(tween(160))).using(SizeTransform(clip = false))
                            },
                            label = "screenCrossfade"
                        ) {
                            when {
                            showAbout -> {
                                AboutScreen(onBack = { showAbout = false })
                            }

                            showDbInfo -> {
                                DatabaseInfoScreen(onBack = { showDbInfo = false })
                            }

                            selectedId == null && selectedBookId == null && selectedBookDetails == null -> {
                                LibraryBrowseContent()
                            }

                            localReaderItem != null -> {
                                LocalReaderScreenHost(
                                    readerItem = localReaderItem,
                                    onMenu = { menuExpanded = true },
                                    onBack = { localReaderItem = null }
                                )
                            }

                            selectedLocalItem != null && (selectedLocalItem.kind == LocalLibrary.ContentType.BOOK || selectedLocalItem.kind == LocalLibrary.ContentType.PAIRED_BOOK_AUDIO) -> {
                                LocalPairedWorkHost(
                                    activity = activity,
                                    item = selectedLocalItem,
                                    onBack = {
                                        details = null
                                        selectedId = null
                                    },
                                    onOpenReader = { localReaderItem = it },
                                    onPlay = { playLocalItem(it, resume = true) },
                                    onStatus = { status = it }
                                )
                            }

                            selectedBookId != null || selectedBookDetails != null -> {
                                BookDetailsContent()
                            }

                            showPlayer -> {
                                PlayerContent()
                            }

                            else -> {
                                DetailsContent()
                            }
                        }
                    }
                    } // Column

                    if (showNotesHub) {
                        NotesHubOverlay(
                            snackbarHostState = snackbarHostState,
                            onDismiss = { showNotesHub = false },
                            onOpenBook = { bookId ->
                                scope.launch {
                                    val d = if (bookId.startsWith("local_")) {
                                        withContext(Dispatchers.IO) { LocalLibrary.findById(activity, bookId)?.let { LocalLibrary.asDetails(it) } }
                                    } else {
                                        CatalogDb.getDetailsMainSafe(activity, bookId)
                                    }
                                    if (d != null) {
                                        details = d
                                        selectedId = bookId
                                        showPlayer = false
                                        showNotesHub = false
                                    } else if (bookId.startsWith("local_")) {
                                        status = "This local file is no longer available. Re-import it from My Library."
                                    }
                                }
                            },
                            onPlayFromNote = { bookId, posMs ->
                                scope.launch {
                                    val d = if (bookId.startsWith("local_")) {
                                        withContext(Dispatchers.IO) {
                                            LocalLibrary.findById(activity, bookId)
                                                ?.takeIf { LocalLibrary.hasPlayableAudioSource(activity, it) }
                                                ?.let { LocalLibrary.asDetails(it) }
                                        }
                                    } else {
                                        CatalogDb.getDetailsMainSafe(activity, bookId)
                                    }
                                    if (d != null) {
                                        details = d
                                        selectedId = bookId
                                                            controller.setWifiOnlyCache(wifiOnlyCache)
                                        controller.setNowPlayingMeta(d.id, d.title, d.author, d.coverUrl)
                                        controller.play(d.id, d.m4bParts, d.mp3Chapters, bookTotalTimeSecs = d.totaltimesecs, resume = true)
                                        controller.seekToBookPositionMs(posMs)
                                        showPlayer = true
                                        showNotesHub = false
                                    } else if (bookId.startsWith("local_")) {
                                        status = "This local audio file is no longer available. Re-import it from My Library."
                                    }
                                }
                            }
                        )
                    }

                    AnimatedVisibility(
                            modifier = Modifier.align(Alignment.BottomCenter),
                            visible = (!showPlayer && nowPlayingBookId != null),
                            enter = slideInVertically(animationSpec = tween(220)) { it } + fadeIn(animationSpec = tween(220)),
                            exit = slideOutVertically(animationSpec = tween(180)) { it } + fadeOut(animationSpec = tween(180))
                        ) {
                            MiniPlayerBar(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(8.dp),
                                title = nowPlayingTitle ?: "Now playing",
                                author = nowPlayingAuthor,
                                coverUrl = nowPlayingCover,
                                isPlaying = controller.player.isPlaying,
                                onPlayPause = {
                                    val p = controller.player
                                    if (p.isPlaying) p.pause() else p.play()
                                },
                                onExpand = { openNowPlaying(nowPlayingBookId!!) },
                                onClose = {
                                    controller.endSession(nowPlayingBookId)
                                    val returnBook = pairedReturnBookDetails
                                    if (returnBook != null) {
                                        showPlayer = false
                                        selectedId = null
                                        details = null
                                        selectedBookId = returnBook.id
                                        selectedBookDetails = returnBook
                                        pairedReturnBookDetails = null
                                    } else if (selectedId == nowPlayingBookId) {
                                        // If the user was viewing the same book details, close them too.
                                        showPlayer = false
                                        selectedId = null
                                        details = null
                                    }
                                }
                            )
                        }
                    } // Box
                }

                if (showSettings) {
                    SettingsDialog(
                        controller = controller,
                        wifiOnlyCache = wifiOnlyCache,
                        disallowCellular = disallowCellular,
                        cacheSize = TempCachePolicy.formatBytes(TempCachePolicy.totalCacheBytes(activity)),
                        onDismiss = { showSettings = false },
                        onOpenCustomizeUi = { showCustomizeUi = true },
                        onSetWifiOnlyCache = {
                            settingsViewModel.setWifiOnlyCache(it)
                            controller.setWifiOnlyCache(it)
                        },
                        onSetDisallowCellular = {
                            settingsViewModel.setDisallowCellular(it)
                        },
                        onClearCache = {
                            DownloadManager.clearAllDownloads(activity)
                        }
                    )
                }

                if (showCustomizeUi) {
                    CustomizeUiDialog(
                        mode = appMode,
                        ui = uiConfig,
                        themeMode = themeMode,
                        mosaicEnabled = mosaicEnabled,
                        onSetThemeMode = {
                            settingsViewModel.setThemeMode(it)
                        },
                        onSetMosaicEnabled = {
                            settingsViewModel.setMosaicEnabled(it)
                        },
                        onClearMosaicCache = {
                            MosaicArtCache.clear(activity, appMode)
                            SnackbarManager.show("Mosaic cache cleared")
                        },
                        onApplyUi = {
                            settingsViewModel.setUiCustomization(it)
                        },
                        onClearUi = {
                            settingsViewModel.clearUiCustomization()
                        },
                        onDismiss = { showCustomizeUi = false }
                    )
                }

                }
            }
        }
    

}
