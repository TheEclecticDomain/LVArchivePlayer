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
import theeclecticdomain.lvarchiveplayer.core.MainActivity
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogDb
import theeclecticdomain.lvarchiveplayer.data.catalog.BookTextDb
import theeclecticdomain.lvarchiveplayer.ui.screens.AuthorBooksScreen
import theeclecticdomain.lvarchiveplayer.ui.screens.AuthorsBrowseScreen
import theeclecticdomain.lvarchiveplayer.ui.screens.BackupRestoreScreenContent
import theeclecticdomain.lvarchiveplayer.ui.screens.BrowseValuesScreenContent
import theeclecticdomain.lvarchiveplayer.ui.screens.CollectionDetailScreenContent
import theeclecticdomain.lvarchiveplayer.ui.screens.CollectionsScreenContent
import theeclecticdomain.lvarchiveplayer.ui.screens.DiagnosticsScreenContent
import theeclecticdomain.lvarchiveplayer.ui.screens.DonateScreen
import theeclecticdomain.lvarchiveplayer.ui.screens.HiddenScreenContent
import theeclecticdomain.lvarchiveplayer.ui.screens.MyLibraryScreen
import theeclecticdomain.lvarchiveplayer.ui.screens.QueueScreenContent
import theeclecticdomain.lvarchiveplayer.ui.screens.SavedScreen
import theeclecticdomain.lvarchiveplayer.ui.screens.SimpleBookListScreenContent
import theeclecticdomain.lvarchiveplayer.ui.screens.TitlesBrowseScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AppRootLibraryBrowsePrimaryRoutes(
    activity: MainActivity,
    snackbarHostState: SnackbarHostState,
    currentPage: MutableSlot<AppPage>,
    selectedAuthor: MutableSlot<String?>,
    menuExpanded: MutableSlot<Boolean>,
    showSettings: MutableSlot<Boolean>,
    showAbout: MutableSlot<Boolean>,
    showDbInfo: MutableSlot<Boolean>,
    selectedId: MutableSlot<String?>,
    details: MutableSlot<CatalogDb.BookDetails?>,
    selectedBookId: MutableSlot<String?>,
    selectedBookDetails: MutableSlot<BookTextDb.BookDetails?>,
    showPlayer: MutableSlot<Boolean>,
    clearPairedNavigationTargets: () -> Unit,
    openLocalItem: (String) -> Unit,
    goHome: () -> Unit,
    openTitles: () -> Unit,
    openAuthors: () -> Unit,
    openMyLibrary: () -> Unit,
    openSaved: () -> Unit,
    openQueue: () -> Unit,
    openCollections: () -> Unit,
    openHidden: () -> Unit,
    openRecent: () -> Unit,
    openDownloads: () -> Unit,
    openGenres: () -> Unit,
    openLanguages: () -> Unit,
    openReaders: () -> Unit,
    openDonate: () -> Unit,
    openBackup: () -> Unit,
    openDiagnostics: () -> Unit,
) {
    val routeScope = rememberCoroutineScope()

    fun openTitleMenuItem(bookId: String) {
        val cleanId = bookId.trim()
        if (cleanId.isBlank()) return

        clearPairedNavigationTargets()

        if (cleanId.startsWith("pg_", ignoreCase = true)) {
            selectedId.value = null
            details.value = null
            selectedBookDetails.value = null
            selectedBookId.value = cleanId
            return
        }

        selectedBookId.value = null
        selectedBookDetails.value = null
        details.value = null
        selectedId.value = cleanId
    }

                    when (currentPage.value) {
AppPage.TITLES -> {
                                        TitlesBrowseScreen(
                                            snackbarHostState = snackbarHostState,
                                            menuExpanded = menuExpanded.value,
                                            setMenuExpanded = { menuExpanded.value = it },
                                            onMenuHome = { goHome() },
                                            onMenuTitles = { openTitles() },
                                            onMenuAuthors = { openAuthors() },
                                            onMenuSaved = { openSaved() },
                                            onMenuQueue = { openQueue() },
                                            onMenuCollections = { openCollections() },
                                            onMenuHidden = { openHidden() },
                                            onMenuRecent = { openRecent() },
                                            onMenuDownloads = { openDownloads() },
                                            onMenuGenres = { openGenres() },
                                            onMenuLanguages = { openLanguages() },
                                            onMenuReaders = { openReaders() },
                                            onMenuDonate = { openDonate() },
                                            onMenuBackup = { openBackup() },
                                            onMenuDiagnostics = { openDiagnostics() },
                                onMenuSettings = { showSettings.value = true },
                                onMenuAbout = { showAbout.value = true },
                                onMenuDbInfo = { showDbInfo.value = true },
                                            onOpenBook = { bookId ->
                                                openTitleMenuItem(bookId)
                                            },
                                            onBackHome = { goHome() }
                                        )
                                    }

                                    AppPage.AUTHORS -> {
                                        AuthorsBrowseScreen(
                                            snackbarHostState = snackbarHostState,
                                            menuExpanded = menuExpanded.value,
                                            setMenuExpanded = { menuExpanded.value = it },
                                            onMenuHome = { goHome() },
                                            onMenuTitles = { openTitles() },
                                            onMenuAuthors = { openAuthors() },
                                            onMenuSaved = { openSaved() },
                                            onMenuQueue = { openQueue() },
                                            onMenuCollections = { openCollections() },
                                            onMenuHidden = { openHidden() },
                                            onMenuRecent = { openRecent() },
                                            onMenuDownloads = { openDownloads() },
                                            onMenuGenres = { openGenres() },
                                            onMenuLanguages = { openLanguages() },
                                            onMenuReaders = { openReaders() },
                                            onMenuDonate = { openDonate() },
                                            onMenuBackup = { openBackup() },
                                            onMenuDiagnostics = { openDiagnostics() },
                                onMenuSettings = { showSettings.value = true },
                                onMenuAbout = { showAbout.value = true },
                                onMenuDbInfo = { showDbInfo.value = true },
                                            onOpenBook = { bookId ->
                                                openTitleMenuItem(bookId)
                                            },
                                            onPickAuthor = { author ->
                                                selectedAuthor.value = author
                                                currentPage.value = AppPage.AUTHOR_BOOKS
                                            },
                                            onBackHome = { goHome() }
                                        )
                                    }

                                    AppPage.AUTHOR_BOOKS -> {
                                        val a = selectedAuthor.value
                                        if (a == null) {
                                            currentPage.value = AppPage.AUTHORS
                                        } else {
                                            AuthorBooksScreen(
                                                author = a,
                                                menuExpanded = menuExpanded.value,
                                                setMenuExpanded = { menuExpanded.value = it },
                                                onMenuHome = { goHome() },
                                                onMenuTitles = { openTitles() },
                                                onMenuAuthors = { openAuthors() },
                                                onMenuSaved = { openSaved() },
                                                onMenuQueue = { openQueue() },
                                                onMenuCollections = { openCollections() },
                                                onMenuHidden = { openHidden() },
                                                onMenuRecent = { openRecent() },
                                                onMenuDownloads = { openDownloads() },
                                                onMenuGenres = { openGenres() },
                                                onMenuLanguages = { openLanguages() },
                                                onMenuReaders = { openReaders() },
                                                onMenuDonate = { openDonate() },
                                                onMenuBackup = { openBackup() },
                                                onMenuDiagnostics = { openDiagnostics() },
                                onMenuSettings = { showSettings.value = true },
                                onMenuAbout = { showAbout.value = true },
                                onMenuDbInfo = { showDbInfo.value = true },
                                                onOpenBook = { bookId ->
                                                    openTitleMenuItem(bookId)
                                                },
                                                onBackAuthors = {
                                                    currentPage.value = AppPage.AUTHORS
                                                    selectedAuthor.value = null
                                                }
                                            )
                                        }
                                    }

                                    AppPage.DONATE -> {
                                        DonateScreen(
                                            menuExpanded = menuExpanded.value,
                                            setMenuExpanded = { menuExpanded.value = it },
                                            onMenuHome = { goHome() },
                                            onMenuTitles = { openTitles() },
                                            onMenuAuthors = { openAuthors() },
                                            onMenuSaved = { openSaved() },
                                            onMenuQueue = { openQueue() },
                                            onMenuCollections = { openCollections() },
                                            onMenuHidden = { openHidden() },
                                            onMenuRecent = { openRecent() },
                                            onMenuDownloads = { openDownloads() },
                                            onMenuGenres = { openGenres() },
                                            onMenuLanguages = { openLanguages() },
                                            onMenuReaders = { openReaders() },
                                            onMenuDonate = { openDonate() },
                                            onMenuBackup = { openBackup() },
                                            onMenuDiagnostics = { openDiagnostics() },
                                onMenuSettings = { showSettings.value = true },
                                onMenuAbout = { showAbout.value = true },
                                onMenuDbInfo = { showDbInfo.value = true },
                                            onBackHome = { goHome() }
                                        )
                                    }

                                    AppPage.SAVED -> {
                                        SavedScreen(
                                            menuExpanded = menuExpanded.value,
                                            setMenuExpanded = { menuExpanded.value = it },
                                            onMenuHome = { goHome() },
                                            onMenuTitles = { openTitles() },
                                            onMenuAuthors = { openAuthors() },
                                            onMenuSaved = { openSaved() },
                                            onMenuQueue = { openQueue() },
                                            onMenuCollections = { openCollections() },
                                            onMenuHidden = { openHidden() },
                                            onMenuRecent = { openRecent() },
                                            onMenuDownloads = { openDownloads() },
                                            onMenuGenres = { openGenres() },
                                            onMenuLanguages = { openLanguages() },
                                            onMenuReaders = { openReaders() },
                                            onMenuDonate = { openDonate() },
                                            onMenuBackup = { openBackup() },
                                            onMenuDiagnostics = { openDiagnostics() },
                                            onMenuSettings = { showSettings.value = true },
                                            onMenuAbout = { showAbout.value = true },
                                            onMenuDbInfo = { showDbInfo.value = true },
                                            onOpenBook = { bookId ->
                                                openTitleMenuItem(bookId)
                                            },
                                            onBackHome = { goHome() }
                                        )
                                    }

                                    AppPage.MY_LIBRARY -> {
                                        MyLibraryScreen(
                                            menuExpanded = menuExpanded.value,
                                            setMenuExpanded = { menuExpanded.value = it },
                                            onMenuHome = { goHome() },
                                            onMenuMyLibrary = { openMyLibrary() },
                                            onMenuTitles = { openTitles() },
                                            onMenuAuthors = { openAuthors() },
                                            onMenuSaved = { openSaved() },
                                            onMenuQueue = { openQueue() },
                                            onMenuCollections = { openCollections() },
                                            onMenuHidden = { openHidden() },
                                            onMenuRecent = { openRecent() },
                                            onMenuDownloads = { openDownloads() },
                                            onMenuGenres = { openGenres() },
                                            onMenuLanguages = { openLanguages() },
                                            onMenuReaders = { openReaders() },
                                            onMenuDonate = { openDonate() },
                                            onMenuBackup = { openBackup() },
                                            onMenuDiagnostics = { openDiagnostics() },
                                            onMenuSettings = { showSettings.value = true },
                                            onMenuAbout = { showAbout.value = true },
                                            onMenuDbInfo = { showDbInfo.value = true },
                                            onOpenBook = { bookId ->
                                                if (bookId.startsWith("pg_")) {
                                                    selectedId.value = null
                                                    details.value = null
                                                    selectedBookDetails.value = null
                                                    clearPairedNavigationTargets()
                                                    selectedBookId.value = bookId
                                                } else {
                                                    selectedBookId.value = null
                                                    selectedBookDetails.value = null
                                                    details.value = null
                                                    clearPairedNavigationTargets()
                                                    selectedId.value = bookId
                                                }
                                            },
                                            onOpenLocalItem = { localId ->
                                                openLocalItem(localId)
                                            },
                                            onBackHome = { goHome() }
                                        )
                                    }

                                    AppPage.DOWNLOADS -> {
                                        AppRootDownloadsRoute(
                                            menuExpanded = menuExpanded.value,
                                            setMenuExpanded = { menuExpanded.value = it },
                                            onMenuHome = { goHome() },
                                            onMenuTitles = { openTitles() },
                                            onMenuAuthors = { openAuthors() },
                                            onMenuSaved = { openSaved() },
                                            onMenuQueue = { openQueue() },
                                            onMenuCollections = { openCollections() },
                                            onMenuHidden = { openHidden() },
                                            onMenuRecent = { openRecent() },
                                            onMenuDownloads = { openDownloads() },
                                            onMenuGenres = { openGenres() },
                                            onMenuLanguages = { openLanguages() },
                                            onMenuReaders = { openReaders() },
                                            onMenuDonate = { openDonate() },
                                            onMenuBackup = { openBackup() },
                                            onMenuDiagnostics = { openDiagnostics() },
                                            onMenuSettings = { showSettings.value = true },
                                            onMenuAbout = { showAbout.value = true },
                                            onMenuDbInfo = { showDbInfo.value = true },
                                            onBackHome = { goHome() }
                                        )
                                    }

                                    AppPage.STORAGE -> {
                                        AppRootStorageRoute(
                                            menuExpanded = menuExpanded.value,
                                            setMenuExpanded = { menuExpanded.value = it },
                                            onMenuHome = { goHome() },
                                            onMenuTitles = { openTitles() },
                                            onMenuAuthors = { openAuthors() },
                                            onMenuSaved = { openSaved() },
                                            onMenuQueue = { openQueue() },
                                            onMenuCollections = { openCollections() },
                                            onMenuHidden = { openHidden() },
                                            onMenuRecent = { openRecent() },
                                            onMenuDownloads = { openDownloads() },
                                            onMenuGenres = { openGenres() },
                                            onMenuLanguages = { openLanguages() },
                                            onMenuReaders = { openReaders() },
                                            onMenuDonate = { openDonate() },
                                            onMenuBackup = { openBackup() },
                                            onMenuDiagnostics = { openDiagnostics() },
                                            onMenuSettings = { showSettings.value = true },
                                            onMenuAbout = { showAbout.value = true },
                                            onMenuDbInfo = { showDbInfo.value = true },
                                            onBackHome = { goHome() }
                                        )
                                    }
                                    AppPage.QUEUE -> {
                                        StandardScreenScaffold(
                                            title = "Queue",
                                            snackbarHostState = snackbarHostState,
                                            menuExpanded = menuExpanded.value,
                                            setMenuExpanded = { menuExpanded.value = it },
                                            onMenuHome = { goHome() },
                                            onMenuTitles = { openTitles() },
                                            onMenuAuthors = { openAuthors() },
                                            onMenuSaved = { openSaved() },
                                            onMenuQueue = { openQueue() },
                                            onMenuCollections = { openCollections() },
                                            onMenuHidden = { openHidden() },
                                            onMenuRecent = { openRecent() },
                                            onMenuDownloads = { openDownloads() },
                                            onMenuGenres = { openGenres() },
                                            onMenuLanguages = { openLanguages() },
                                            onMenuReaders = { openReaders() },
                                            onMenuDonate = { openDonate() },
                                            onMenuBackup = { openBackup() },
                                            onMenuDiagnostics = { openDiagnostics() },
                                            onMenuSettings = { showSettings.value = true },
                                            onMenuAbout = { showAbout.value = true },
                                            onMenuDbInfo = { showDbInfo.value = true },
                                            onBack = { goHome() }
                                        ) { pv ->
                                            Box(Modifier.padding(pv).fillMaxSize()) {
                                                QueueScreenContent(
                                                    onOpenBook = { id ->
                                                        selectedId.value = id
                                                        routeScope.launch { details.value = CatalogDb.getDetailsMainSafe(activity, id) }
                                                    },
                                                    onPlayBook = { id ->
                                                        selectedId.value = id
                                                        routeScope.launch { details.value = CatalogDb.getDetailsMainSafe(activity, id) }
                                                        showPlayer.value = true
                                                    }
                                                )
                                            }
                                        }
                                    }
                        else -> Unit
                    }
                
}

@Composable
internal fun AppRootLibraryBrowseCollectionRoutes(
    activity: MainActivity,
    snackbarHostState: SnackbarHostState,
    currentPage: MutableSlot<AppPage>,
    selectedCollection: MutableSlot<String?>,
    menuExpanded: MutableSlot<Boolean>,
    showSettings: MutableSlot<Boolean>,
    showAbout: MutableSlot<Boolean>,
    showDbInfo: MutableSlot<Boolean>,
    selectedId: MutableSlot<String?>,
    details: MutableSlot<CatalogDb.BookDetails?>,
    selectedBookId: MutableSlot<String?>,
    selectedBookDetails: MutableSlot<BookTextDb.BookDetails?>,
    clearPairedNavigationTargets: () -> Unit,
    goHome: () -> Unit,
    openTitles: () -> Unit,
    openAuthors: () -> Unit,
    openMyLibrary: () -> Unit,
    openSaved: () -> Unit,
    openQueue: () -> Unit,
    openCollections: () -> Unit,
    openHidden: () -> Unit,
    openRecent: () -> Unit,
    openDownloads: () -> Unit,
    openGenres: () -> Unit,
    openLanguages: () -> Unit,
    openReaders: () -> Unit,
    openDonate: () -> Unit,
    openBackup: () -> Unit,
    openDiagnostics: () -> Unit,
) {
    val routeScope = rememberCoroutineScope()

                    when (currentPage.value) {
AppPage.COLLECTIONS -> {
                                        StandardScreenScaffold(
                                            title = "Collections",
                                            snackbarHostState = snackbarHostState,
                                            menuExpanded = menuExpanded.value,
                                            setMenuExpanded = { menuExpanded.value = it },
                                            onMenuHome = { goHome() },
                                            onMenuTitles = { openTitles() },
                                            onMenuAuthors = { openAuthors() },
                                            onMenuSaved = { openSaved() },
                                            onMenuQueue = { openQueue() },
                                            onMenuCollections = { openCollections() },
                                            onMenuHidden = { openHidden() },
                                            onMenuRecent = { openRecent() },
                                            onMenuDownloads = { openDownloads() },
                                            onMenuGenres = { openGenres() },
                                            onMenuLanguages = { openLanguages() },
                                            onMenuReaders = { openReaders() },
                                            onMenuDonate = { openDonate() },
                                            onMenuBackup = { openBackup() },
                                            onMenuDiagnostics = { openDiagnostics() },
                                            onMenuSettings = { showSettings.value = true },
                                            onMenuAbout = { showAbout.value = true },
                                            onMenuDbInfo = { showDbInfo.value = true },
                                            onBack = { goHome() }
                                        ) { pv ->
                                            Box(Modifier.padding(pv).fillMaxSize()) {
                                                CollectionsScreenContent(onOpenCollection = { c ->
                                                    selectedCollection.value = c
                                                    currentPage.value = AppPage.COLLECTION_DETAIL
                                                })
                                            }
                                        }
                                    }
                                    AppPage.COLLECTION_DETAIL -> {
                                        val c = selectedCollection.value
                                        if (c == null) {
                                            currentPage.value = AppPage.COLLECTIONS
                                        } else {
                                            StandardScreenScaffold(
                                                title = c,
                                                snackbarHostState = snackbarHostState,
                                                menuExpanded = menuExpanded.value,
                                                setMenuExpanded = { menuExpanded.value = it },
                                                onMenuHome = { goHome() },
                                                onMenuTitles = { openTitles() },
                                                onMenuAuthors = { openAuthors() },
                                                onMenuSaved = { openSaved() },
                                                onMenuQueue = { openQueue() },
                                                onMenuCollections = { openCollections() },
                                                onMenuHidden = { openHidden() },
                                                onMenuRecent = { openRecent() },
                                                onMenuDownloads = { openDownloads() },
                                                onMenuGenres = { openGenres() },
                                                onMenuLanguages = { openLanguages() },
                                                onMenuReaders = { openReaders() },
                                                onMenuDonate = { openDonate() },
                                                onMenuBackup = { openBackup() },
                                                onMenuDiagnostics = { openDiagnostics() },
                                                onMenuSettings = { showSettings.value = true },
                                                onMenuAbout = { showAbout.value = true },
                                                onMenuDbInfo = { showDbInfo.value = true },
                                                onBack = { currentPage.value = AppPage.COLLECTIONS; selectedCollection.value = null }
                                            ) { pv ->
                                                Box(Modifier.padding(pv).fillMaxSize()) {
                                                    CollectionDetailScreenContent(collectionName = c, onOpenBook = { id ->
                                                        val cleanId = id.trim()
                                                        if (cleanId.isNotBlank()) {
                                                            clearPairedNavigationTargets()
                                                            if (cleanId.startsWith("pg_", ignoreCase = true)) {
                                                                selectedId.value = null
                                                                details.value = null
                                                                selectedBookId.value = cleanId
                                                                selectedBookDetails.value = null
                                                                routeScope.launch {
                                                                    val book = withContext(Dispatchers.IO) {
                                                                        BookTextDb.getDetailsByAnyIdMainSafe(activity, cleanId)
                                                                    }
                                                                    if (book != null) {
                                                                        selectedBookId.value = book.id
                                                                        selectedBookDetails.value = book
                                                                    } else {
                                                                        selectedBookId.value = null
                                                                        selectedBookDetails.value = null
                                                                        snackbarHostState.showSnackbar("Book not found.")
                                                                    }
                                                                }
                                                            } else {
                                                                selectedBookId.value = null
                                                                selectedBookDetails.value = null
                                                                selectedId.value = cleanId
                                                                details.value = null
                                                                routeScope.launch {
                                                                    val audiobook = withContext(Dispatchers.IO) {
                                                                        CatalogDb.getDetailsMainSafe(activity, cleanId)
                                                                    }
                                                                    if (audiobook != null) {
                                                                        selectedId.value = audiobook.id
                                                                        details.value = audiobook
                                                                    } else {
                                                                        selectedId.value = null
                                                                        details.value = null
                                                                        snackbarHostState.showSnackbar("Audiobook not found.")
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    })
                                                }
                                            }
                                        }
                                    }
                                    AppPage.HIDDEN -> {
                                        StandardScreenScaffold(
                                            title = "Hidden",
                                            snackbarHostState = snackbarHostState,
                                            menuExpanded = menuExpanded.value,
                                            setMenuExpanded = { menuExpanded.value = it },
                                            onMenuHome = { goHome() },
                                            onMenuTitles = { openTitles() },
                                            onMenuAuthors = { openAuthors() },
                                            onMenuSaved = { openSaved() },
                                            onMenuQueue = { openQueue() },
                                            onMenuCollections = { openCollections() },
                                            onMenuHidden = { openHidden() },
                                            onMenuRecent = { openRecent() },
                                            onMenuDownloads = { openDownloads() },
                                            onMenuGenres = { openGenres() },
                                            onMenuLanguages = { openLanguages() },
                                            onMenuReaders = { openReaders() },
                                            onMenuDonate = { openDonate() },
                                            onMenuBackup = { openBackup() },
                                            onMenuDiagnostics = { openDiagnostics() },
                                            onMenuSettings = { showSettings.value = true },
                                            onMenuAbout = { showAbout.value = true },
                                            onMenuDbInfo = { showDbInfo.value = true },
                                            onBack = { goHome() }
                                        ) { pv ->
                                            Box(Modifier.padding(pv).fillMaxSize()) {
                                                HiddenScreenContent(onOpenBook = { id ->
                                                    selectedId.value = id
                                                    routeScope.launch { details.value = CatalogDb.getDetailsMainSafe(activity, id) }
                                                })
                                            }
                                        }
                                    }
                                    AppPage.RECENTLY_ADDED -> {
                                        StandardScreenScaffold(
                                            title = "Recently added",
                                            snackbarHostState = snackbarHostState,
                                            menuExpanded = menuExpanded.value,
                                            setMenuExpanded = { menuExpanded.value = it },
                                            onMenuHome = { goHome() },
                                            onMenuTitles = { openTitles() },
                                            onMenuAuthors = { openAuthors() },
                                            onMenuSaved = { openSaved() },
                                            onMenuQueue = { openQueue() },
                                            onMenuCollections = { openCollections() },
                                            onMenuHidden = { openHidden() },
                                            onMenuRecent = { openRecent() },
                                            onMenuDownloads = { openDownloads() },
                                            onMenuGenres = { openGenres() },
                                            onMenuLanguages = { openLanguages() },
                                            onMenuReaders = { openReaders() },
                                            onMenuDonate = { openDonate() },
                                            onMenuBackup = { openBackup() },
                                            onMenuDiagnostics = { openDiagnostics() },
                                            onMenuSettings = { showSettings.value = true },
                                            onMenuAbout = { showAbout.value = true },
                                            onMenuDbInfo = { showDbInfo.value = true },
                                            onBack = { goHome() }
                                        ) { pv ->
                                            val rowsRecent by produceState(initialValue = emptyList<CatalogDb.BookRow>(), activity) {
                                                value = CatalogDb.recentlyAddedMainSafe(activity, 80)
                                            }
                                            Box(Modifier.padding(pv).fillMaxSize()) {
                                                SimpleBookListScreenContent(rows = rowsRecent, onOpenBook = { id ->
                                                    selectedId.value = id
                                                    routeScope.launch { details.value = CatalogDb.getDetailsMainSafe(activity, id) }
                                                })
                                            }
                                        }
                                    }
                        else -> Unit
                    }
                
}

@Composable
internal fun AppRootLibraryBrowseFacetRoutes(
    activity: MainActivity,
    snackbarHostState: SnackbarHostState,
    currentPage: MutableSlot<AppPage>,
    browseValue: MutableSlot<String?>,
    menuExpanded: MutableSlot<Boolean>,
    showSettings: MutableSlot<Boolean>,
    showAbout: MutableSlot<Boolean>,
    showDbInfo: MutableSlot<Boolean>,
    selectedId: MutableSlot<String?>,
    details: MutableSlot<CatalogDb.BookDetails?>,
    goHome: () -> Unit,
    openTitles: () -> Unit,
    openAuthors: () -> Unit,
    openMyLibrary: () -> Unit,
    openSaved: () -> Unit,
    openQueue: () -> Unit,
    openCollections: () -> Unit,
    openHidden: () -> Unit,
    openRecent: () -> Unit,
    openDownloads: () -> Unit,
    openGenres: () -> Unit,
    openLanguages: () -> Unit,
    openReaders: () -> Unit,
    openDonate: () -> Unit,
    openBackup: () -> Unit,
    openDiagnostics: () -> Unit,
) {
    val routeScope = rememberCoroutineScope()

                    when (currentPage.value) {
AppPage.BROWSE_GENRES -> {
                                        if (browseValue.value == null) {
                                            StandardScreenScaffold(
                                                title = "Genres",
                                                snackbarHostState = snackbarHostState,
                                                menuExpanded = menuExpanded.value,
                                                setMenuExpanded = { menuExpanded.value = it },
                                                onMenuHome = { goHome() },
                                                onMenuTitles = { openTitles() },
                                                onMenuAuthors = { openAuthors() },
                                                onMenuSaved = { openSaved() },
                                                onMenuQueue = { openQueue() },
                                                onMenuCollections = { openCollections() },
                                                onMenuHidden = { openHidden() },
                                                onMenuRecent = { openRecent() },
                                                onMenuDownloads = { openDownloads() },
                                                onMenuGenres = { openGenres() },
                                                onMenuLanguages = { openLanguages() },
                                                onMenuReaders = { openReaders() },
                                                onMenuDonate = { openDonate() },
                                                onMenuBackup = { openBackup() },
                                                onMenuDiagnostics = { openDiagnostics() },
                                                onMenuSettings = { showSettings.value = true },
                                                onMenuAbout = { showAbout.value = true },
                                                onMenuDbInfo = { showDbInfo.value = true },
                                                onBack = { goHome() }
                                            ) { pv ->
                                                val vals by produceState(initialValue = emptyList<String>(), activity) {
                                                    value = CatalogDb.listGenresMainSafe(activity)
                                                }
                                                Box(Modifier.padding(pv).fillMaxSize()) {
                                                    BrowseValuesScreenContent(values = vals, onPick = { v -> browseValue.value = v })
                                                }
                                            }
                                        } else {
                                            val v = browseValue.value!!
                                            StandardScreenScaffold(
                                                title = v,
                                                snackbarHostState = snackbarHostState,
                                                menuExpanded = menuExpanded.value,
                                                setMenuExpanded = { menuExpanded.value = it },
                                                onMenuHome = { goHome() },
                                                onMenuTitles = { openTitles() },
                                                onMenuAuthors = { openAuthors() },
                                                onMenuSaved = { openSaved() },
                                                onMenuQueue = { openQueue() },
                                                onMenuCollections = { openCollections() },
                                                onMenuHidden = { openHidden() },
                                                onMenuRecent = { openRecent() },
                                                onMenuDownloads = { openDownloads() },
                                                onMenuGenres = { openGenres() },
                                                onMenuLanguages = { openLanguages() },
                                                onMenuReaders = { openReaders() },
                                                onMenuDonate = { openDonate() },
                                                onMenuBackup = { openBackup() },
                                                onMenuDiagnostics = { openDiagnostics() },
                                                onMenuSettings = { showSettings.value = true },
                                                onMenuAbout = { showAbout.value = true },
                                                onMenuDbInfo = { showDbInfo.value = true },
                                                onBack = { browseValue.value = null }
                                            ) { pv ->
                                                val rowsG by produceState(initialValue = emptyList<CatalogDb.BookRow>(), activity, v) {
                                                    value = CatalogDb.booksByGenreMainSafe(activity, v, 200)
                                                }
                                                Box(Modifier.padding(pv).fillMaxSize()) {
                                                    SimpleBookListScreenContent(rows = rowsG, onOpenBook = { id ->
                                                        selectedId.value = id
                                                        routeScope.launch { details.value = CatalogDb.getDetailsMainSafe(activity, id) }
                                                    })
                                                }
                                            }
                                        }
                                    }
                                    AppPage.BROWSE_LANGUAGES -> {
                                        if (browseValue.value == null) {
                                            StandardScreenScaffold(
                                                title = "Languages",
                                                snackbarHostState = snackbarHostState,
                                                menuExpanded = menuExpanded.value,
                                                setMenuExpanded = { menuExpanded.value = it },
                                                onMenuHome = { goHome() },
                                                onMenuTitles = { openTitles() },
                                                onMenuAuthors = { openAuthors() },
                                                onMenuSaved = { openSaved() },
                                                onMenuQueue = { openQueue() },
                                                onMenuCollections = { openCollections() },
                                                onMenuHidden = { openHidden() },
                                                onMenuRecent = { openRecent() },
                                                onMenuDownloads = { openDownloads() },
                                                onMenuGenres = { openGenres() },
                                                onMenuLanguages = { openLanguages() },
                                                onMenuReaders = { openReaders() },
                                                onMenuDonate = { openDonate() },
                                                onMenuBackup = { openBackup() },
                                                onMenuDiagnostics = { openDiagnostics() },
                                                onMenuSettings = { showSettings.value = true },
                                                onMenuAbout = { showAbout.value = true },
                                                onMenuDbInfo = { showDbInfo.value = true },
                                                onBack = { goHome() }
                                            ) { pv ->
                                                val vals by produceState(initialValue = emptyList<String>(), activity) {
                                                    value = CatalogDb.listLanguagesMainSafe(activity)
                                                }
                                                Box(Modifier.padding(pv).fillMaxSize()) {
                                                    BrowseValuesScreenContent(values = vals, onPick = { v -> browseValue.value = v })
                                                }
                                            }
                                        } else {
                                            val v = browseValue.value!!
                                            StandardScreenScaffold(
                                                title = v,
                                                snackbarHostState = snackbarHostState,
                                                menuExpanded = menuExpanded.value,
                                                setMenuExpanded = { menuExpanded.value = it },
                                                onMenuHome = { goHome() },
                                                onMenuTitles = { openTitles() },
                                                onMenuAuthors = { openAuthors() },
                                                onMenuSaved = { openSaved() },
                                                onMenuQueue = { openQueue() },
                                                onMenuCollections = { openCollections() },
                                                onMenuHidden = { openHidden() },
                                                onMenuRecent = { openRecent() },
                                                onMenuDownloads = { openDownloads() },
                                                onMenuGenres = { openGenres() },
                                                onMenuLanguages = { openLanguages() },
                                                onMenuReaders = { openReaders() },
                                                onMenuDonate = { openDonate() },
                                                onMenuBackup = { openBackup() },
                                                onMenuDiagnostics = { openDiagnostics() },
                                                onMenuSettings = { showSettings.value = true },
                                                onMenuAbout = { showAbout.value = true },
                                                onMenuDbInfo = { showDbInfo.value = true },
                                                onBack = { browseValue.value = null }
                                            ) { pv ->
                                                val rowsL by produceState(initialValue = emptyList<CatalogDb.BookRow>(), activity, v) {
                                                    value = CatalogDb.booksByLanguageMainSafe(activity, v, 200)
                                                }
                                                Box(Modifier.padding(pv).fillMaxSize()) {
                                                    SimpleBookListScreenContent(rows = rowsL, onOpenBook = { id ->
                                                        selectedId.value = id
                                                        routeScope.launch { details.value = CatalogDb.getDetailsMainSafe(activity, id) }
                                                    })
                                                }
                                            }
                                        }
                                    }
                                    AppPage.BROWSE_READERS -> {
                                        if (browseValue.value == null) {
                                            StandardScreenScaffold(
                                                title = "Readers",
                                                snackbarHostState = snackbarHostState,
                                                menuExpanded = menuExpanded.value,
                                                setMenuExpanded = { menuExpanded.value = it },
                                                onMenuHome = { goHome() },
                                                onMenuTitles = { openTitles() },
                                                onMenuAuthors = { openAuthors() },
                                                onMenuSaved = { openSaved() },
                                                onMenuQueue = { openQueue() },
                                                onMenuCollections = { openCollections() },
                                                onMenuHidden = { openHidden() },
                                                onMenuRecent = { openRecent() },
                                                onMenuDownloads = { openDownloads() },
                                                onMenuGenres = { openGenres() },
                                                onMenuLanguages = { openLanguages() },
                                                onMenuReaders = { openReaders() },
                                                onMenuDonate = { openDonate() },
                                                onMenuBackup = { openBackup() },
                                                onMenuDiagnostics = { openDiagnostics() },
                                                onMenuSettings = { showSettings.value = true },
                                                onMenuAbout = { showAbout.value = true },
                                                onMenuDbInfo = { showDbInfo.value = true },
                                                onBack = { goHome() }
                                            ) { pv ->
                                                val vals by produceState(initialValue = emptyList<String>(), activity) {
                                                    value = CatalogDb.listReadersMainSafe(activity)
                                                }
                                                Box(Modifier.padding(pv).fillMaxSize()) {
                                                    BrowseValuesScreenContent(values = vals, onPick = { v -> browseValue.value = v })
                                                }
                                            }
                                        } else {
                                            val v = browseValue.value!!
                                            StandardScreenScaffold(
                                                title = v,
                                                snackbarHostState = snackbarHostState,
                                                menuExpanded = menuExpanded.value,
                                                setMenuExpanded = { menuExpanded.value = it },
                                                onMenuHome = { goHome() },
                                                onMenuTitles = { openTitles() },
                                                onMenuAuthors = { openAuthors() },
                                                onMenuSaved = { openSaved() },
                                                onMenuQueue = { openQueue() },
                                                onMenuCollections = { openCollections() },
                                                onMenuHidden = { openHidden() },
                                                onMenuRecent = { openRecent() },
                                                onMenuDownloads = { openDownloads() },
                                                onMenuGenres = { openGenres() },
                                                onMenuLanguages = { openLanguages() },
                                                onMenuReaders = { openReaders() },
                                                onMenuDonate = { openDonate() },
                                                onMenuBackup = { openBackup() },
                                                onMenuDiagnostics = { openDiagnostics() },
                                                onMenuSettings = { showSettings.value = true },
                                                onMenuAbout = { showAbout.value = true },
                                                onMenuDbInfo = { showDbInfo.value = true },
                                                onBack = { browseValue.value = null }
                                            ) { pv ->
                                                val rowsR by produceState(initialValue = emptyList<CatalogDb.BookRow>(), activity, v) {
                                                    value = CatalogDb.booksByReaderMainSafe(activity, v, 200)
                                                }
                                                Box(Modifier.padding(pv).fillMaxSize()) {
                                                    SimpleBookListScreenContent(rows = rowsR, onOpenBook = { id ->
                                                        selectedId.value = id
                                                        routeScope.launch { details.value = CatalogDb.getDetailsMainSafe(activity, id) }
                                                    })
                                                }
                                            }
                                        }
                                    }
                                    AppPage.BACKUP_RESTORE -> {
                                        StandardScreenScaffold(
                                            title = "Backup / Restore",
                                                snackbarHostState = snackbarHostState,
                                            menuExpanded = menuExpanded.value,
                                            setMenuExpanded = { menuExpanded.value = it },
                                            onMenuHome = { goHome() },
                                            onMenuTitles = { openTitles() },
                                            onMenuAuthors = { openAuthors() },
                                            onMenuSaved = { openSaved() },
                                            onMenuQueue = { openQueue() },
                                            onMenuCollections = { openCollections() },
                                            onMenuHidden = { openHidden() },
                                            onMenuRecent = { openRecent() },
                                            onMenuDownloads = { openDownloads() },
                                            onMenuGenres = { openGenres() },
                                            onMenuLanguages = { openLanguages() },
                                            onMenuReaders = { openReaders() },
                                            onMenuDonate = { openDonate() },
                                            onMenuBackup = { openBackup() },
                                            onMenuDiagnostics = { openDiagnostics() },
                                            onMenuSettings = { showSettings.value = true },
                                            onMenuAbout = { showAbout.value = true },
                                            onMenuDbInfo = { showDbInfo.value = true },
                                            onBack = { goHome() }
                                        ) { pv ->
                                            Box(Modifier.padding(pv).fillMaxSize()) {
                                                BackupRestoreScreenContent()
                                            }
                                        }
                                    }
                                    AppPage.DIAGNOSTICS -> {
                                        StandardScreenScaffold(
                                            title = "Diagnostics",
                                                snackbarHostState = snackbarHostState,
                                            menuExpanded = menuExpanded.value,
                                            setMenuExpanded = { menuExpanded.value = it },
                                            onMenuHome = { goHome() },
                                            onMenuTitles = { openTitles() },
                                            onMenuAuthors = { openAuthors() },
                                            onMenuSaved = { openSaved() },
                                            onMenuQueue = { openQueue() },
                                            onMenuCollections = { openCollections() },
                                            onMenuHidden = { openHidden() },
                                            onMenuRecent = { openRecent() },
                                            onMenuDownloads = { openDownloads() },
                                            onMenuGenres = { openGenres() },
                                            onMenuLanguages = { openLanguages() },
                                            onMenuReaders = { openReaders() },
                                            onMenuDonate = { openDonate() },
                                            onMenuBackup = { openBackup() },
                                            onMenuDiagnostics = { openDiagnostics() },
                                            onMenuSettings = { showSettings.value = true },
                                            onMenuAbout = { showAbout.value = true },
                                            onMenuDbInfo = { showDbInfo.value = true },
                                            onBack = { goHome() }
                                        ) { pv ->
                                            Box(Modifier.padding(pv).fillMaxSize()) {
                                                DiagnosticsScreenContent()
                                            }
                                        }
                                    }
                        else -> Unit
                    }
                
}
