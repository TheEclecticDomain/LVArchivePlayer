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
import coil.compose.AsyncImage
import coil.request.ImageRequest
import theeclecticdomain.lvarchiveplayer.core.MainActivity
import theeclecticdomain.lvarchiveplayer.local.LocalLibrary
import theeclecticdomain.lvarchiveplayer.playback.tts.startTtsPlayer
import theeclecticdomain.lvarchiveplayer.playback.tts.toTtsSpec
import theeclecticdomain.lvarchiveplayer.reader.ReadiumReaderActivity
import theeclecticdomain.lvarchiveplayer.ui.screens.LocalWorkDetailsScreen
import theeclecticdomain.lvarchiveplayer.ui.screens.ReaderScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun LocalReaderScreenHost(
    readerItem: LocalLibrary.Item?,
    onMenu: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    if (readerItem == null || readerItem.bookUri.isNullOrBlank()) {
        Text("Loading…")
    } else {
        ReaderScreen(
            bookId = readerItem.id,
            title = readerItem.title,
            sourceUrl = readerItem.bookUri ?: "",
            onMenu = onMenu,
            onBack = onBack,
            onListenWithTts = { progress ->
                val spec = readerItem.toTtsSpec()
                if (spec != null) {
                    startTtsPlayer(context, spec, progress)
                }
            }
        )
    }
}

@Composable
internal fun LocalPairedWorkHost(
    activity: MainActivity,
    item: LocalLibrary.Item,
    onBack: () -> Unit,
    onOpenReader: (LocalLibrary.Item) -> Unit,
    onPlay: (LocalLibrary.Item) -> Unit,
    onStatus: (String) -> Unit,
) {
    LocalWorkDetailsScreen(
        item = item,
        onBack = onBack,
        onRead = {
            val textUri = item.bookUri
            if (textUri.isNullOrBlank()) {
                onStatus("No local text source was found for this item.")
            } else if (!LocalLibrary.hasReadableBookSource(activity, item)) {
                onStatus("This local text file is no longer available. Re-import it from My Library.")
            } else if (item.ext.equals("epub", ignoreCase = true)) {
                activity.startActivity(
                    ReadiumReaderActivity.newIntent(
                        context = activity,
                        bookId = item.id,
                        title = item.title,
                        epubUrl = textUri
                    )
                )
            } else {
                onOpenReader(item)
            }
        },
        onListen = {
            if (!item.canListen()) {
                onStatus("No local audio source was found for this item.")
            } else if (!LocalLibrary.hasPlayableAudioSource(activity, item)) {
                onStatus("This local audio file is no longer available. Re-import it from My Library.")
            } else {
                onPlay(item)
            }
        },
        onListenWithTts = {
            val spec = item.toTtsSpec()
            if (spec == null) {
                onStatus("No local text source was found for TTS.")
            } else if (!LocalLibrary.hasReadableBookSource(activity, item)) {
                onStatus("This local text file is no longer available. Re-import it from My Library.")
            } else {
                startTtsPlayer(activity, spec)
            }
        }
    )
}
