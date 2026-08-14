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
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogReadiness
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogReadinessState
import theeclecticdomain.lvarchiveplayer.data.catalog.BookTextDb
import theeclecticdomain.lvarchiveplayer.playback.service.PlayerController
import theeclecticdomain.lvarchiveplayer.search.SearchUiState
import theeclecticdomain.lvarchiveplayer.search.SearchViewModel
import theeclecticdomain.lvarchiveplayer.ui.screens.ContinueListeningItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AppRootLibraryBrowseContent(
    activity: MainActivity,
    currentPage: MutableSlot<AppPage>,
    selectedId: MutableSlot<String?>,
    selectedBookDetails: MutableSlot<BookTextDb.BookDetails?>,
    details: MutableSlot<CatalogDb.BookDetails?>,
    showPlayer: MutableSlot<Boolean>,
    continueRows: List<ContinueListeningItem>,
    onRefreshContinueRows: () -> Unit,
    needsNotif: Boolean,
    catalogReadiness: CatalogReadinessState,
    nowPlayingBookId: String?,
    nowPlayingTitle: String?,
    nowPlayingAuthor: String?,
    nowPlayingCover: String?,
    controller: PlayerController,
    scope: CoroutineScope,
    searchState: SearchUiState,
    searchViewModel: SearchViewModel,
    resultFavoriteRevision: Int,
    onRequestNotificationPermission: () -> Unit,
    openNowPlaying: (String) -> Unit,
    openContinueListeningRow: (CatalogDb.BookRow) -> Unit,
    openTitles: () -> Unit,
    openAuthors: () -> Unit,
    openGenres: () -> Unit,
    openLanguages: () -> Unit,
    openReaders: () -> Unit,
    openSearchResultDetails: (UnifiedSearchRow) -> Unit,
    openReaderFromSearch: (String, String?) -> Unit,
    playAudiobookFromSearch: (String) -> Unit,
    downloadSearchResult: (UnifiedSearchRow) -> Unit,
    saveSearchResult: (UnifiedSearchRow) -> Unit,
    primaryRoutes: @Composable () -> Unit,
    secondaryRoutes: @Composable () -> Unit,
) {
                            LaunchedEffect(currentPage.value, selectedId.value, selectedBookDetails.value, details.value, showPlayer.value) {
                                if (currentPage.value != AppPage.HOME || selectedId.value != null || selectedBookDetails.value != null || details.value != null || showPlayer.value) {
                                    return@LaunchedEffect
                                }
                                onRefreshContinueRows()
                            }

                            if (currentPage.value != AppPage.HOME) {
                                when (currentPage.value) {
                                    AppPage.TITLES,
                                    AppPage.AUTHORS,
                                    AppPage.AUTHOR_BOOKS,
                                    AppPage.DONATE,
                                    AppPage.SAVED,
                                    AppPage.MY_LIBRARY,
                                    AppPage.DOWNLOADS,
                                    AppPage.STORAGE,
                                    AppPage.QUEUE -> primaryRoutes()
                                    else -> secondaryRoutes()
                                }
                            } else {
                                AppRootHomeContent(
                                    activity = activity,
                                    needsNotif = needsNotif,
                                    catalogReadiness = catalogReadiness,
                                    nowPlayingBookId = nowPlayingBookId,
                                    nowPlayingTitle = nowPlayingTitle,
                                    nowPlayingAuthor = nowPlayingAuthor,
                                    nowPlayingCover = nowPlayingCover,
                                    isNowPlaying = controller.player.isPlaying,
                                    continueRows = continueRows,
                                    searchState = searchState,
                                    searchViewModel = searchViewModel,
                                    resultFavoriteRevision = resultFavoriteRevision,
                                    onRequestNotificationPermission = { onRequestNotificationPermission() },
                                    onRetryCatalog = {
                                        scope.launch {
                                            CatalogReadiness.prepare(activity.applicationContext, force = true)
                                        }
                                    },
                                    onPlayPauseNowPlaying = {
                                        val p = controller.player
                                        if (p.isPlaying) p.pause() else p.play()
                                    },
                                    onOpenNowPlaying = { bookId -> openNowPlaying(bookId) },
                                    onContinueSelect = { row -> openContinueListeningRow(row) },
                                    onOpenTitles = { openTitles() },
                                    onOpenAuthors = { openAuthors() },
                                    onOpenGenres = { openGenres() },
                                    onOpenLanguages = { openLanguages() },
                                    onOpenReaders = { openReaders() },
                                    onOpenSearchResultDetails = { row -> openSearchResultDetails(row) },
                                    onReadSearchResult = { bookId, sourceAudiobookId -> openReaderFromSearch(bookId, sourceAudiobookId) },
                                    onListenSearchResult = { audiobookId -> playAudiobookFromSearch(audiobookId) },
                                    onDownloadSearchResult = { row -> downloadSearchResult(row) },
                                    onSaveSearchResult = { row -> saveSearchResult(row) },
                                )
                            }
                
}
