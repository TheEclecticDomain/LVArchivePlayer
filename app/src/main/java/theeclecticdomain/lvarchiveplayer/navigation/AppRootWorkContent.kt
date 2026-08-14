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
import theeclecticdomain.lvarchiveplayer.playback.service.PlayerController
import theeclecticdomain.lvarchiveplayer.playback.tts.startTtsPlayer
import theeclecticdomain.lvarchiveplayer.playback.tts.toTtsSpec
import theeclecticdomain.lvarchiveplayer.reader.ReadiumReaderActivity
import theeclecticdomain.lvarchiveplayer.ui.screens.PlayerScreen
import theeclecticdomain.lvarchiveplayer.ui.screens.UnifiedWorkDetailsScreen
import theeclecticdomain.lvarchiveplayer.ui.theme.UiCustomization
import theeclecticdomain.lvarchiveplayer.util.NetworkUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AppRootBookDetailsContent(
    activity: MainActivity,
    selectedBookDetails: MutableSlot<BookTextDb.BookDetails?>,
    selectedBookId: MutableSlot<String?>,
    selectedId: MutableSlot<String?>,
    details: MutableSlot<CatalogDb.BookDetails?>,
    pairedReturnBookDetails: MutableSlot<BookTextDb.BookDetails?>,
    pairedReturnAudiobookDetails: MutableSlot<CatalogDb.BookDetails?>,
    showPlayer: MutableSlot<Boolean>,
    status: MutableSlot<String>,
    controller: PlayerController,
    wifiOnlyCache: Boolean,
    disallowCellular: Boolean,
    scope: CoroutineScope,
) {
                            val book = selectedBookDetails.value
                            if (book == null) {
                                Text("Loading…")
                            } else {
                                UnifiedWorkDetailsScreen(
                                    audiobook = null,
                                    book = book,
                                    disallowCellular = disallowCellular,
                                    onBack = {
                                        val returnAudiobook = pairedReturnAudiobookDetails.value
                                        if (returnAudiobook != null) {
                                            selectedBookDetails.value = null
                                            selectedBookId.value = null
                                            selectedId.value = returnAudiobook.id
                                            details.value = returnAudiobook
                                            pairedReturnAudiobookDetails.value = null
                                        } else {
                                            selectedBookDetails.value = null
                                            selectedBookId.value = null
                                        }
                                    },
                                    onPlayAudiobook = { audiobookDetails, resume ->
                                        if (!audiobookDetails.id.startsWith("local_") && disallowCellular && !NetworkUtils.isOnWifi(activity)) {
                                            status.value = "Cellular playback is disabled in Settings."
                                        } else {
                                            pairedReturnBookDetails.value = book
                                            pairedReturnAudiobookDetails.value = null
                                            selectedBookDetails.value = null
                                            selectedBookId.value = null
                                            selectedId.value = audiobookDetails.id
                                            details.value = audiobookDetails
                                            controller.setWifiOnlyCache(wifiOnlyCache)
                                            controller.setNowPlayingMeta(audiobookDetails.id, audiobookDetails.title, audiobookDetails.author, audiobookDetails.coverUrl)
                                            controller.play(
                                                bookId = audiobookDetails.id,
                                                m4bParts = audiobookDetails.m4bParts,
                                                mp3Chapters = audiobookDetails.mp3Chapters,
                                                bookTotalTimeSecs = audiobookDetails.totaltimesecs,
                                                resume = resume
                                            )
                                            showPlayer.value = true
                                        }
                                    },
                                    onPlayAudiobookFromPosition = { audiobookDetails, targetMs ->
                                        if (!audiobookDetails.id.startsWith("local_") && disallowCellular && !NetworkUtils.isOnWifi(activity)) {
                                            status.value = "Cellular playback is disabled in Settings."
                                        } else {
                                            pairedReturnBookDetails.value = book
                                            pairedReturnAudiobookDetails.value = null
                                            selectedBookDetails.value = null
                                            selectedBookId.value = null
                                            selectedId.value = audiobookDetails.id
                                            details.value = audiobookDetails
                                            controller.setWifiOnlyCache(wifiOnlyCache)
                                            controller.setNowPlayingMeta(audiobookDetails.id, audiobookDetails.title, audiobookDetails.author, audiobookDetails.coverUrl)
                                            controller.play(
                                                bookId = audiobookDetails.id,
                                                m4bParts = audiobookDetails.m4bParts,
                                                mp3Chapters = audiobookDetails.mp3Chapters,
                                                bookTotalTimeSecs = audiobookDetails.totaltimesecs,
                                                resume = true
                                            )
                                            controller.seekToBookPositionMs(targetMs)
                                            showPlayer.value = true
                                        }
                                    },
                                    onReadBook = { workBook ->
                                        val epubUrl = workBook.epubUrl
                                        if (!epubUrl.isNullOrBlank()) {
                                            activity.startActivity(
                                                ReadiumReaderActivity.newIntent(
                                                    context = activity,
                                                    bookId = workBook.id,
                                                    title = workBook.title,
                                                    epubUrl = epubUrl
                                                )
                                            )
                                        } else {
                                            status.value = "EPUB unavailable for this title."
                                        }
                                    },
                                    onListenWithTts = { workBook ->
                                        val spec = workBook.toTtsSpec()
                                        if (spec != null) {
                                            startTtsPlayer(activity, spec)
                                        } else {
                                            status.value = "No readable text source is available for TTS on this title."
                                        }
                                    },
                                    onPlayLinkedAudiobook = { recording ->
                                        scope.launch {
                                            if (disallowCellular && !NetworkUtils.isOnWifi(activity)) {
                                                status.value = "Cellular playback is disabled in Settings."
                                                return@launch
                                            }
                                            val audiobookDetails = withContext(Dispatchers.IO) {
                                                CatalogDb.getDetailsMainSafe(activity, recording.id) ?: recording.asBookDetails()
                                            }
                                            pairedReturnBookDetails.value = book
                                            pairedReturnAudiobookDetails.value = null
                                            selectedBookDetails.value = null
                                            selectedBookId.value = null
                                            selectedId.value = audiobookDetails.id
                                            details.value = audiobookDetails
                                            controller.setWifiOnlyCache(wifiOnlyCache)
                                            controller.setNowPlayingMeta(audiobookDetails.id, audiobookDetails.title, audiobookDetails.author, audiobookDetails.coverUrl)
                                            controller.play(
                                                bookId = audiobookDetails.id,
                                                m4bParts = audiobookDetails.m4bParts,
                                                mp3Chapters = audiobookDetails.mp3Chapters,
                                                bookTotalTimeSecs = audiobookDetails.totaltimesecs,
                                                resume = true
                                            )
                                            showPlayer.value = true
                                        }
                                    }
                                )
                            }
                
}

@Composable
internal fun AppRootPlayerContent(
    activity: MainActivity,
    details: MutableSlot<CatalogDb.BookDetails?>,
    selectedId: MutableSlot<String?>,
    selectedBookId: MutableSlot<String?>,
    selectedBookDetails: MutableSlot<BookTextDb.BookDetails?>,
    pairedReturnBookDetails: MutableSlot<BookTextDb.BookDetails?>,
    showPlayer: MutableSlot<Boolean>,
    menuExpanded: MutableSlot<Boolean>,
    status: MutableSlot<String>,
    controller: PlayerController,
    disallowCellular: Boolean,
    uiConfig: UiCustomization,
    scope: CoroutineScope,
) {
                            val d = details.value
                            if (d == null) {
                                Text("Loading…")
                            } else {
                                PlayerScreen(
                                    title = d.title,
                                    author = d.author,
                                    controller = controller,
                                    bookId = d.id,
                                    coverUrl = d.coverUrl,
                                    m4bParts = d.m4bParts,
                                    mp3Chapters = d.mp3Chapters,
                                    disallowCellular = disallowCellular,
                                    ui = uiConfig,
                                    onOpenMenu = { menuExpanded.value = true },
                                    onBack = {
                                        // Collapse / back should NOT stop playback. It only hides the full player UI.
                                        val returnBook = pairedReturnBookDetails.value
                                        if (returnBook != null) {
                                            showPlayer.value = false
                                            selectedId.value = null
                                            details.value = null
                                            selectedBookId.value = returnBook.id
                                            selectedBookDetails.value = returnBook
                                            pairedReturnBookDetails.value = null
                                        } else {
                                            showPlayer.value = false
                                        }
                                    },
                                    onOpenLinkedBook = { linkedId, progress, sourceAudiobookId ->
                                        scope.launch {
                                            BookTextDb.installOrUpdateMainSafe(activity)
                                            val book = BookTextDb.getDetailsByAnyIdMainSafe(activity, linkedId)
                                            if (book == null) {
                                                status.value = "Paired book not found."
                                                return@launch
                                            }
                                            val epubUrl = book.epubUrl
                                            if (epubUrl.isNullOrBlank()) {
                                                status.value = "The paired book does not have an EPUB available."
                                                return@launch
                                            }
                                            activity.startActivity(
                                                ReadiumReaderActivity.newIntent(
                                                    context = activity,
                                                    bookId = book.id,
                                                    title = book.title,
                                                    epubUrl = epubUrl,
                                                    initialProgression = progress,
                                                    sourceAudiobookId = sourceAudiobookId,
                                                    forceOpenAtInitialProgression = progress != null
                                                )
                                            )
                                            showPlayer.value = false
                                        }
                                    }
                                )
                            }
                
}

@Composable
internal fun AppRootAudiobookDetailsContent(
    activity: MainActivity,
    selectedId: MutableSlot<String?>,
    details: MutableSlot<CatalogDb.BookDetails?>,
    selectedBookId: MutableSlot<String?>,
    selectedBookDetails: MutableSlot<BookTextDb.BookDetails?>,
    pairedReturnAudiobookDetails: MutableSlot<CatalogDb.BookDetails?>,
    showPlayer: MutableSlot<Boolean>,
    status: MutableSlot<String>,
    controller: PlayerController,
    wifiOnlyCache: Boolean,
    disallowCellular: Boolean,
    scope: CoroutineScope,
) {
                            val d = details.value
                            if (d == null) {
                                Text("Loading…")
                            } else {
                                UnifiedWorkDetailsScreen(
                                    audiobook = d,
                                    book = null,
                                    disallowCellular = disallowCellular,
                                    onBack = {
                                        details.value = null
                                        selectedId.value = null
                                    },
                                    onPlayAudiobook = { audiobookDetails, resume ->
                                        if (!audiobookDetails.id.startsWith("local_") && disallowCellular && !NetworkUtils.isOnWifi(activity)) {
                                            status.value = "Cellular playback is disabled in Settings."
                                        } else {
                                            controller.setWifiOnlyCache(wifiOnlyCache)
                                            controller.setNowPlayingMeta(audiobookDetails.id, audiobookDetails.title, audiobookDetails.author, audiobookDetails.coverUrl)
                                            controller.play(
                                                bookId = audiobookDetails.id,
                                                m4bParts = audiobookDetails.m4bParts,
                                                mp3Chapters = audiobookDetails.mp3Chapters,
                                                bookTotalTimeSecs = audiobookDetails.totaltimesecs,
                                                resume = resume
                                            )
                                            selectedId.value = audiobookDetails.id
                                            details.value = audiobookDetails
                                            showPlayer.value = true
                                        }
                                    },
                                    onPlayAudiobookFromPosition = { audiobookDetails, targetMs ->
                                        if (!audiobookDetails.id.startsWith("local_") && disallowCellular && !NetworkUtils.isOnWifi(activity)) {
                                            status.value = "Cellular playback is disabled in Settings."
                                        } else {
                                            controller.setWifiOnlyCache(wifiOnlyCache)
                                            controller.setNowPlayingMeta(audiobookDetails.id, audiobookDetails.title, audiobookDetails.author, audiobookDetails.coverUrl)
                                            controller.play(
                                                bookId = audiobookDetails.id,
                                                m4bParts = audiobookDetails.m4bParts,
                                                mp3Chapters = audiobookDetails.mp3Chapters,
                                                bookTotalTimeSecs = audiobookDetails.totaltimesecs,
                                                resume = true
                                            )
                                            controller.seekToBookPositionMs(targetMs)
                                            selectedId.value = audiobookDetails.id
                                            details.value = audiobookDetails
                                            showPlayer.value = true
                                        }
                                    },
                                    onReadBook = { workBook ->
                                        val epubUrl = workBook.epubUrl
                                        if (!epubUrl.isNullOrBlank()) {
                                            activity.startActivity(
                                                ReadiumReaderActivity.newIntent(
                                                    context = activity,
                                                    bookId = workBook.id,
                                                    title = workBook.title,
                                                    epubUrl = epubUrl,
                                                    sourceAudiobookId = d.id
                                                )
                                            )
                                        } else {
                                            status.value = "EPUB unavailable for this title."
                                        }
                                    },
                                    onListenWithTts = { workBook ->
                                        val spec = workBook.toTtsSpec(d.id)
                                        if (spec != null) {
                                            startTtsPlayer(activity, spec)
                                        } else {
                                            status.value = "No readable text source is available for TTS on this title."
                                        }
                                    },
                                    onPlayLinkedAudiobook = { recording ->
                                        scope.launch {
                                            if (disallowCellular && !NetworkUtils.isOnWifi(activity)) {
                                                status.value = "Cellular playback is disabled in Settings."
                                                return@launch
                                            }
                                            val audiobookDetails = withContext(Dispatchers.IO) {
                                                CatalogDb.getDetailsMainSafe(activity, recording.id) ?: recording.asBookDetails()
                                            }
                                            pairedReturnAudiobookDetails.value = d
                                            selectedBookDetails.value = null
                                            selectedBookId.value = null
                                            selectedId.value = audiobookDetails.id
                                            details.value = audiobookDetails
                                            controller.setWifiOnlyCache(wifiOnlyCache)
                                            controller.setNowPlayingMeta(audiobookDetails.id, audiobookDetails.title, audiobookDetails.author, audiobookDetails.coverUrl)
                                            controller.play(
                                                bookId = audiobookDetails.id,
                                                m4bParts = audiobookDetails.m4bParts,
                                                mp3Chapters = audiobookDetails.mp3Chapters,
                                                bookTotalTimeSecs = audiobookDetails.totaltimesecs,
                                                resume = true
                                            )
                                            showPlayer.value = true
                                        }
                                    }
                                )
                            }
                
}
