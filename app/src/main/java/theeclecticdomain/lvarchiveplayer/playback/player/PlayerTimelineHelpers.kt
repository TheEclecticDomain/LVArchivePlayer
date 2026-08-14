@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package theeclecticdomain.lvarchiveplayer.playback.player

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
import androidx.compose.material.icons.filled.Edit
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun computeGlobalTimelineInfo(player: androidx.media3.exoplayer.ExoPlayer): GlobalTimelineInfo {
    val timeline = player.currentTimeline
    if (timeline.isEmpty) {
        return GlobalTimelineInfo(0L, 0L, emptyList())
    }

    val window = androidx.media3.common.Timeline.Window()
    val starts = ArrayList<Long>(timeline.windowCount)
    var total = 0L
    for (i in 0 until timeline.windowCount) {
        starts.add(total)
        timeline.getWindow(i, window)
        val d = window.durationMs
        if (d != androidx.media3.common.C.TIME_UNSET) {
            total += d
        }
    }

    val curIndex = player.currentMediaItemIndex.coerceIn(0, starts.lastIndex)
    val curBase = starts.getOrElse(curIndex) { 0L }
    val globalPos = curBase + player.currentPosition
    return GlobalTimelineInfo(total, globalPos, starts)
}

internal fun seekToGlobalPosition(
    player: androidx.media3.exoplayer.ExoPlayer,
    targetMs: Long,
    chapterDurationsMs: List<Long>
) {
    val clamped = targetMs.coerceAtLeast(0L)

    // Special-case: playing a single M4B item while we have a logical chapter timeline
    // (built from MP3 chapter durations). In this case, the global position maps directly
    // to time within media item #0.
    if (player.mediaItemCount == 1 && chapterDurationsMs.size > 1) {
        player.seekTo(0, clamped)
        return
    }

    // Prefer our cached per-chapter durations when we have a complete set.
    if (chapterDurationsMs.isNotEmpty() && chapterDurationsMs.all { it > 0L }) {
        var remaining = clamped
        for (i in chapterDurationsMs.indices) {
            val dur = chapterDurationsMs[i]
            if (remaining < dur) {
                player.seekTo(i, remaining)
                return
            }
            remaining -= dur
        }
        val lastIdx = (chapterDurationsMs.size - 1).coerceAtLeast(0)
        player.seekTo(lastIdx, chapterDurationsMs[lastIdx].coerceAtLeast(0L))
        return
    }

    // Fallback: timeline-based mapping.
    val timeline = player.currentTimeline
    if (timeline.isEmpty) return

    val window = androidx.media3.common.Timeline.Window()
    var cursor = 0L
    for (i in 0 until timeline.windowCount) {
        timeline.getWindow(i, window)
        val d = window.durationMs
        val dur = if (d == androidx.media3.common.C.TIME_UNSET) 0L else d
        if (i == timeline.windowCount - 1 || clamped < cursor + dur) {
            val inWindow = (clamped - cursor).coerceAtLeast(0L)
            player.seekTo(i, inWindow)
            return
        }
        cursor += dur
    }
}
