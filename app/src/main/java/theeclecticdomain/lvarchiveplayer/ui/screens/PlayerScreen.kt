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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogDb
import theeclecticdomain.lvarchiveplayer.ui.theme.ProgressStyle
import theeclecticdomain.lvarchiveplayer.ui.theme.ProgressShape
import theeclecticdomain.lvarchiveplayer.ui.theme.ProgressLayout
import theeclecticdomain.lvarchiveplayer.ui.components.ThemedSlider
import theeclecticdomain.lvarchiveplayer.playback.tts.toTtsSpec
import theeclecticdomain.lvarchiveplayer.playback.tts.startTtsPlayer
import theeclecticdomain.lvarchiveplayer.playback.player.seekToGlobalPosition
import theeclecticdomain.lvarchiveplayer.playback.player.findActivity
import theeclecticdomain.lvarchiveplayer.local.LocalLibrary
import theeclecticdomain.lvarchiveplayer.data.catalog.BookTextDb
import theeclecticdomain.lvarchiveplayer.data.user.UserLibrary
import theeclecticdomain.lvarchiveplayer.downloads.DownloadManager
import theeclecticdomain.lvarchiveplayer.playback.player.BookmarkSortOption
import theeclecticdomain.lvarchiveplayer.playback.player.NowPlayingSheet
import theeclecticdomain.lvarchiveplayer.playback.player.formatTime
import theeclecticdomain.lvarchiveplayer.playback.service.PlayerController
import theeclecticdomain.lvarchiveplayer.ui.components.BookmarkShapedIconButton
import theeclecticdomain.lvarchiveplayer.ui.theme.BookmarkIconShape
import theeclecticdomain.lvarchiveplayer.ui.theme.UiCustomization
import theeclecticdomain.lvarchiveplayer.util.SnackbarManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun PlayerScreen(
    title: String,
    author: String?,
    controller: PlayerController,
    bookId: String,
    coverUrl: String?,
    m4bParts: List<String>,
    mp3Chapters: List<String>,
    disallowCellular: Boolean,
    ui: UiCustomization,
    onOpenMenu: () -> Unit,
    onBack: () -> Unit,
    onOpenLinkedBook: (String, Float, String) -> Unit,
) {
    val player = controller.player
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    // Now Playing is intentionally immersive: hide system bars while this screen is visible.
    // Users can swipe to reveal transient bars (standard Android immersive behavior).
	val act = ctx.findActivity()
	val window = act?.window
	val decorView = window?.decorView

	// Apply immersive mode when entering, restore when leaving.
	DisposableEffect(window) {
		if (window == null || decorView == null) {
			onDispose { }
		} else {
			val insetsController = WindowCompat.getInsetsController(window, decorView)
			val oldBehavior = insetsController.systemBarsBehavior
			insetsController.systemBarsBehavior =
				WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
			insetsController.hide(WindowInsetsCompat.Type.systemBars())
			onDispose {
				insetsController.show(WindowInsetsCompat.Type.systemBars())
				insetsController.systemBarsBehavior = oldBehavior
			}
		}
	}

	// Re-assert hiding. Some devices will re-show bars on focus/insets changes.
	SideEffect {
		if (window != null && decorView != null) {
			val c = WindowCompat.getInsetsController(window, decorView)
			c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
			c.hide(WindowInsetsCompat.Type.systemBars())
		}
	}

    var isPlaying by remember { mutableStateOf(false) }
    var idx by remember { mutableStateOf(0) }

    // When playing a single M4B item, we may still have a logical chapter timeline
    // (computed from MP3 chapter durations). In that case, we track a logical chapter index
    // separately from ExoPlayer's media-item index.
    var logicalChapterIdx by remember { mutableStateOf(0) }

    // Whole-book timeline is computed once inside the controller.
    val chapterDurations by controller.chapterDurationsMs.collectAsStateWithLifecycle(initialValue = emptyList())
    val chapterStarts by controller.chapterStartsMs.collectAsStateWithLifecycle(initialValue = emptyList())
    val chapterTitles by controller.chapterTitles.collectAsStateWithLifecycle(initialValue = emptyList())
    val bookDurationMs by controller.bookDurationMs.collectAsStateWithLifecycle(initialValue = 0L)

    var globalPositionMs by remember { mutableStateOf(0L) }

    // Current chapter position/duration
    var chapterPositionMs by remember { mutableStateOf(0L) }
    var chapterDurationMs by remember { mutableStateOf(0L) }

    // Cache status (M4B parts only for now)
    var cachedParts by remember { mutableStateOf(0) }
    var totalParts by remember { mutableStateOf(m4bParts.size) }

    // Player params
    var speed by remember { mutableStateOf(controller.getSpeed()) }
    var pitch by remember { mutableStateOf(controller.getPitch()) }
    var sleepMinutes by remember { mutableStateOf(0) }

    // Bookmarks
    var bookmarks by remember(bookId) { mutableStateOf<List<UserLibrary.Bookmark>>(emptyList()) }
    var bookmarkSort by remember(bookId) { mutableStateOf(BookmarkSortOption.TIMELINE) }
    var editingBookmark by remember(bookId) { mutableStateOf<UserLibrary.Bookmark?>(null) }

    fun refreshBookmarks() {
        scope.launch {
            bookmarks = withContext(Dispatchers.IO) { UserLibrary.listBookmarks(ctx, bookId) }
        }
    }

    LaunchedEffect(bookId) {
        bookmarks = withContext(Dispatchers.IO) { UserLibrary.listBookmarks(ctx, bookId) }
    }

    // Bottom sheet
    var sheet by remember { mutableStateOf<NowPlayingSheet?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val scrollState = rememberScrollState()
    var linkedBookTextId by remember(bookId) { mutableStateOf<String?>(null) }
    var linkedLookupDone by remember(bookId) { mutableStateOf(false) }
    var showNoteEditor by remember(bookId) { mutableStateOf(false) }

    LaunchedEffect(bookId) {
        linkedLookupDone = false
        linkedBookTextId = withContext(Dispatchers.IO) { CatalogDb.findLinkedBookTextIdMainSafe(ctx, bookId) }
        linkedLookupDone = true
    }

    LaunchedEffect(player, m4bParts, chapterStarts, bookDurationMs) {
        while (true) {
            isPlaying = player.isPlaying
            idx = player.currentMediaItemIndex
            totalParts = m4bParts.size
            cachedParts = m4bParts.indices.count { i ->
                DownloadManager.localPartFile(ctx, bookId, i, "m4b") != null
            }

            val curIdx = player.currentMediaItemIndex.coerceAtLeast(0)
            val mediaPos = player.currentPosition.coerceAtLeast(0L)

            // If we're using a logical chapter timeline (e.g. MP3-derived chapters while playing M4B),
            // we need a *part base* computed from the player's timeline windows, not chapterStarts[curIdx].
            // Otherwise, multi-part M4B would be treated as if each part were a chapter.
            val logicalMode = (chapterStarts.size > 1 && player.mediaItemCount > 0 && player.mediaItemCount != chapterStarts.size)
            val base = if (logicalMode) {
                val tl = player.currentTimeline
                if (tl.isEmpty) 0L else {
                    val w = androidx.media3.common.Timeline.Window()
                    var sum = 0L
                    var unknown = false
                    val upto = curIdx.coerceAtMost(tl.windowCount)
                    for (i in 0 until upto) {
                        tl.getWindow(i, w)
						val durMs = w.durationMs
						if (durMs > 0 && durMs != androidx.media3.common.C.TIME_UNSET) {
							sum += durMs
                        } else {
                            unknown = true
                        }
                    }
                    if (unknown) {
						// Some streams (often multi-part M4B) report TIME_UNSET durations until prepared/buffered.
						// Use the already-computed bookDurationMs as a stable hint for estimating the current base.
						val totalHint = bookDurationMs.takeIf { it > 0L }
						if (totalHint != null && tl.windowCount > 0) {
                            (totalHint * curIdx.toLong() / tl.windowCount.toLong()).coerceAtLeast(0L)
                        } else {
                            sum
                        }
                    } else {
                        sum
                    }
                }
            } else {
                chapterStarts.getOrNull(curIdx) ?: 0L
            }
            globalPositionMs = (base + mediaPos).coerceAtLeast(0L)

            // If we're using a multi-chapter logical timeline (e.g. MP3-derived chapters while playing M4B),
            // compute chapter-relative position and duration from that timeline.
            if (logicalMode) {
                // Find the last chapter start <= globalPositionMs.
                val starts = chapterStarts
                var lo = 0
                var hi = starts.size - 1
                var found = 0
                while (lo <= hi) {
                    val mid = (lo + hi) ushr 1
                    val s = starts[mid]
                    if (s <= globalPositionMs) {
                        found = mid
                        lo = mid + 1
                    } else {
                        hi = mid - 1
                    }
                }
                logicalChapterIdx = found

                val chStart = starts.getOrElse(found) { 0L }
                chapterPositionMs = (globalPositionMs - chStart).coerceAtLeast(0L)
                val chDur = chapterDurations.getOrNull(found) ?: 0L
                chapterDurationMs = if (chDur > 0L) chDur else 0L
            } else {
                logicalChapterIdx = curIdx
                chapterPositionMs = mediaPos
                val d = player.duration
                chapterDurationMs = if (d > 0 && d != androidx.media3.common.C.TIME_UNSET) d else 0L
            }

            kotlinx.coroutines.delay(500)
        }
    }

    // --- UI ---
    Scaffold(
        // Immersive: do not auto-pad for system bars; we intentionally draw edge-to-edge.
        contentWindowInsets = WindowInsets(0),
        topBar = {
			TopAppBar(
				// Let the background draw under the status bar; only the bar content is inset-safe.
				modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
				title = { Text("Now Playing", maxLines = 1, overflow = TextOverflow.Ellipsis) },
				navigationIcon = {
					IconButton(onClick = onOpenMenu) {
						Icon(Icons.Filled.Menu, contentDescription = "Menu")
					}
				},
				actions = {
					
					// Bookmark icons can be styled from Customize UI.
					val bmShape = if (ui.enabled) ui.bookmarkIconShape else BookmarkIconShape.NONE
					val bmBg = if (ui.enabled) ui.buttonColor().copy(alpha = 0.22f) else Color.Transparent
					val bmTint = if (ui.enabled) ui.textColor() else MaterialTheme.colorScheme.onSurface

					BookmarkShapedIconButton(
						shape = bmShape,
						containerColor = bmBg,
						contentColor = bmTint,
						onClick = { sheet = NowPlayingSheet.BOOKMARKS }
					) {
						Icon(Icons.Filled.Bookmarks, contentDescription = "Bookmarks", tint = bmTint)
					}

// One-tap bookmark add.
					BookmarkShapedIconButton(
						shape = bmShape,
						containerColor = bmBg,
						contentColor = bmTint,
						onClick = {
							val logicalMode = (chapterStarts.size > 1 && player.mediaItemCount > 0 && player.mediaItemCount != chapterStarts.size)
							val currentIdx = (if (logicalMode) logicalChapterIdx else idx).coerceAtLeast(0)
							val ch = chapterTitles.getOrNull(currentIdx)?.takeIf { it.isNotBlank() }
							scope.launch {
							    val added = withContext(Dispatchers.IO) { UserLibrary.addBookmark(ctx, bookId, globalPositionMs, ch) }
							    bookmarks = withContext(Dispatchers.IO) { UserLibrary.listBookmarks(ctx, bookId) }
							    SnackbarManager.show(if (added) "Bookmark added" else "Bookmark already exists")
							}
						}
					) {
						Icon(Icons.Filled.CollectionsBookmark, contentDescription = "Add bookmark", tint = bmTint)
					}

                    TextButton(onClick = { showNoteEditor = true }) {
                        Text("Note")
                    }

					// Collapse the full player UI (does not stop playback).
					IconButton(onClick = onBack) {
						Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Collapse")
					}
				},
				colors = TopAppBarDefaults.topAppBarColors(
					containerColor = Color.Transparent,
					scrolledContainerColor = Color.Transparent
				),
				// We manage insets explicitly (modifier above + immersive mode), so disable M3 defaults.
				windowInsets = WindowInsets(0)
			)
        }
    ) { pad ->
        // Content (with blurred cover background)
        val primaryUrl = coverUrl?.takeIf { it.isNotBlank() }
        val fallbackUrl = "https://archive.org/services/img/${bookId}"
        val imgUrl = primaryUrl ?: fallbackUrl

        Box(
            modifier = Modifier
                .fillMaxSize()
        ) {
            // Blurred background copy of the current cover.
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(imgUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .blur(28.dp)
                    .graphicsLayer { alpha = 0.55f }
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(pad)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
            // Big cover
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                shape = MaterialTheme.shapes.extraLarge
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(imgUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = "Cover",
                    modifier = Modifier.fillMaxSize()
                )
            }

// Title / author
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!author.isNullOrBlank()) {
                    Text(
                        author,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Whole-book timeline scrubber (primary)
            ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // UI customization (optional)
                    val progressStyle = if (ui.enabled) ui.progressStyle else ProgressStyle.RECT
                    val progressLayout = if (ui.enabled) ui.progressLayout else ProgressLayout.STACKED
                    val progressShape = if (ui.enabled) ui.progressShape else ProgressShape.ROUNDED
                    val progressColor = if (ui.enabled) ui.progressColor() else MaterialTheme.colorScheme.primary
                    val sideBySide = progressLayout == ProgressLayout.SIDE_BY_SIDE && bookDurationMs > 0L && chapterDurationMs > 0L

                    if (bookDurationMs > 0) {
                        if (sideBySide) {
                            // Book + Chapter progress side-by-side (requested option).
                            val logicalMode = (chapterStarts.size > 1 && player.mediaItemCount > 0 && player.mediaItemCount != chapterStarts.size)
                            val shownChapterIndex = if (logicalMode) logicalChapterIdx else idx
                            val shownChapterTotal = if (logicalMode) chapterStarts.size.coerceAtLeast(1) else player.mediaItemCount.coerceAtLeast(1)
                            val chapterIdx = (shownChapterIndex + 1).coerceAtLeast(1)
                            val chapterTotal = shownChapterTotal

                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Whole-book progress
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "Book",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                                    )
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            formatTime(globalPositionMs),
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                        Spacer(Modifier.weight(1f))
                                        Text(
                                            formatTime(bookDurationMs),
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }

                                    var userScrubMs by remember { mutableStateOf<Long?>(null) }
                                    val shownPos = userScrubMs ?: globalPositionMs
                                    ThemedSlider(
                                        value = (shownPos.coerceAtLeast(0L).toFloat() / bookDurationMs.toFloat()).coerceIn(0f, 1f),
                                        onValueChange = { frac -> userScrubMs = (frac * bookDurationMs).toLong() },
                                        onValueChangeFinished = {
                                            val target = userScrubMs
                                            if (target != null) seekToGlobalPosition(player, target, chapterDurations)
                                            userScrubMs = null
                                        },
                                        style = progressStyle,
                                        shape = progressShape,
                                        color = progressColor,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                // Chapter progress
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "Chapter $chapterIdx / $chapterTotal",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                                    )
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text(formatTime(chapterPositionMs), style = MaterialTheme.typography.labelMedium)
                                        Spacer(Modifier.weight(1f))
                                        Text(formatTime(chapterDurationMs), style = MaterialTheme.typography.labelMedium)
                                    }

                                    var userChapterScrubMs by remember { mutableStateOf<Long?>(null) }
                                    val shownChapterPos = userChapterScrubMs ?: chapterPositionMs
                                    ThemedSlider(
                                        value = (shownChapterPos.toFloat() / chapterDurationMs.toFloat()).coerceIn(0f, 1f),
                                        onValueChange = { frac -> userChapterScrubMs = (frac * chapterDurationMs).toLong() },
                                        onValueChangeFinished = {
                                            val target = userChapterScrubMs
                                            if (target != null) {
                                                seekToShownChapterPosition(
                                                    controller = controller,
                                                    player = player,
                                                    logicalMode = logicalMode,
                                                    chapterStarts = chapterStarts,
                                                    chapterIndex = shownChapterIndex,
                                                    targetInChapterMs = target,
                                                    chapterDurationMs = chapterDurationMs
                                                )
                                            }
                                            userChapterScrubMs = null
                                        },
                                        style = progressStyle,
                                        shape = progressShape,
                                        color = progressColor,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        } else {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                formatTime(globalPositionMs),
                                style = MaterialTheme.typography.labelMedium
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                formatTime(bookDurationMs),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }

                        var userScrubMs by remember { mutableStateOf<Long?>(null) }
                        val shownPos = userScrubMs ?: globalPositionMs


                        ThemedSlider(
                            value = (shownPos.coerceAtLeast(0L).toFloat() / bookDurationMs.toFloat()).coerceIn(0f, 1f),
                            onValueChange = { frac -> userScrubMs = (frac * bookDurationMs).toLong() },
                            onValueChangeFinished = {
                                val target = userScrubMs
                                if (target != null) seekToGlobalPosition(player, target, chapterDurations)
                                userScrubMs = null
                            },
                            style = progressStyle,
                            shape = progressShape,
                            color = progressColor,
                            modifier = Modifier.fillMaxWidth()
                        )

                        }

                                                // Minimal “loved feature”: show subtle bookmark markers on the main timeline.
                        // (Common request across audiobook/podcast players.)
                        if (bookmarks.isNotEmpty()) {
                            val markerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(16.dp)
                                    .clickable { sheet = NowPlayingSheet.BOOKMARKS }
                            ) {
                                val y = size.height / 2f
                                val r = 2.dp.toPx()
                                for (bm in bookmarks) {
                                    val frac = (bm.positionMs.toFloat() / bookDurationMs.toFloat()).coerceIn(0f, 1f)
                                    val x = size.width * frac
                                    drawCircle(
                                        color = markerColor,
                                        radius = r,
                                        center = Offset(x, y)
                                    )
                                }
                            }
                        }
                    } else {
                        Text("Building book timeline…", style = MaterialTheme.typography.bodySmall)
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }


                    if (!sideBySide) {

                    // Per-chapter progress (secondary)
                    val logicalMode = (chapterStarts.size > 1 && player.mediaItemCount > 0 && player.mediaItemCount != chapterStarts.size)
                    val shownChapterIndex = if (logicalMode) logicalChapterIdx else idx
                    val shownChapterTotal = if (logicalMode) chapterStarts.size.coerceAtLeast(1) else player.mediaItemCount.coerceAtLeast(1)

                    if (chapterDurationMs > 0L) {
                        val chapterIdx = (shownChapterIndex + 1).coerceAtLeast(1)
                        val chapterTotal = shownChapterTotal
                        Text(
                            "Chapter $chapterIdx / $chapterTotal",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                        )

                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(formatTime(chapterPositionMs), style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.weight(1f))
                            Text(formatTime(chapterDurationMs), style = MaterialTheme.typography.labelMedium)
                        }

                        var userChapterScrubMs by remember { mutableStateOf<Long?>(null) }
                        val shownChapterPos = userChapterScrubMs ?: chapterPositionMs
                        ThemedSlider(
                            value = (shownChapterPos.toFloat() / chapterDurationMs.toFloat()).coerceIn(0f, 1f),
                            onValueChange = { frac -> userChapterScrubMs = (frac * chapterDurationMs).toLong() },
                            onValueChangeFinished = {
                                val target = userChapterScrubMs
                                if (target != null) {
                                    seekToShownChapterPosition(
                                        controller = controller,
                                        player = player,
                                        logicalMode = logicalMode,
                                        chapterStarts = chapterStarts,
                                        chapterIndex = shownChapterIndex,
                                        targetInChapterMs = target,
                                        chapterDurationMs = chapterDurationMs
                                    )
                                }
                                userChapterScrubMs = null
                            },
                            style = progressStyle,
                            shape = progressShape,
                            color = progressColor,
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Whole-book progress bar for quick visual scan
                        if (bookDurationMs > 0L) {
                            LinearProgressIndicator(
                                progress = { (globalPositionMs.toFloat() / bookDurationMs.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Spacer(Modifier.height(6.dp))
                    }

                    }

                    // Transport controls (big)
                    val backS = (controller.getSkipBackMs() / 1000).toInt()
                    val fwdS = (controller.getSkipForwardMs() / 1000).toInt()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Chapter skip.
                        // - In MP3 mode, chapters are media items.
                        // - In M4B logical mode, chapters are time offsets within item #0.
                        val logicalMode = (chapterStarts.size > 1 && player.mediaItemCount > 0 && player.mediaItemCount != chapterStarts.size)
                        val shownChapterIndex = if (logicalMode) logicalChapterIdx else idx
                        val shownChapterTotal = if (logicalMode) chapterStarts.size.coerceAtLeast(1) else player.mediaItemCount.coerceAtLeast(1)

                        val canPrevChapter = if (logicalMode) shownChapterIndex > 0 else player.hasPreviousMediaItem()
                        val canNextChapter = if (logicalMode) shownChapterIndex < (shownChapterTotal - 1) else player.hasNextMediaItem()

                        FilledTonalIconButton(
                            onClick = {
                                if (!canPrevChapter) return@FilledTonalIconButton
                                if (logicalMode) controller.seekToChapter(shownChapterIndex - 1) else player.seekToPreviousMediaItem()
                            },
                            enabled = canPrevChapter,
                            modifier = Modifier.size(52.dp)
                        ) {
                            Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous chapter")
                        }

                        FilledTonalIconButton(
                            onClick = { controller.skipBack() },
                            modifier = Modifier.size(56.dp)
                        ) {
                            Text("−$backS", style = MaterialTheme.typography.labelLarge)
                        }

                        FilledIconButton(
                            onClick = { if (isPlaying) player.pause() else player.play() },
                            modifier = Modifier.size(72.dp)
                        ) {
                            Icon(
                                if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                modifier = Modifier.size(40.dp)
                            )
                        }

                        FilledTonalIconButton(
                            onClick = { controller.skipForward() },
                            modifier = Modifier.size(56.dp)
                        ) {
                            Text("+$fwdS", style = MaterialTheme.typography.labelLarge)
                        }

                        FilledTonalIconButton(
                            onClick = {
                                if (!canNextChapter) return@FilledTonalIconButton
                                if (logicalMode) controller.seekToChapter(shownChapterIndex + 1) else player.seekToNextMediaItem()
                            },
                            enabled = canNextChapter,
                            modifier = Modifier.size(52.dp)
                        ) {
                            Icon(Icons.Filled.SkipNext, contentDescription = "Next chapter")
                        }
                    }
                }
            }


            // Quick actions row (scrollable so we can keep UI minimal while still offering key tools)
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                contentPadding = PaddingValues(horizontal = 2.dp)
            ) {
                item(key = "quick_speed_pitch") {
                    AssistChip(
                        onClick = { sheet = NowPlayingSheet.SPEED },
                        label = { Text("Speed/Pitch") }
                    )
                }
                item(key = "quick_sleep_timer") {
                    AssistChip(
                        onClick = { sheet = NowPlayingSheet.SLEEP },
                        label = { Text(if (sleepMinutes == 0) "Sleep off" else "Sleep $sleepMinutes") }
                    )
                }
                item(key = "quick_chapters") {
                    AssistChip(
                        onClick = { sheet = NowPlayingSheet.CHAPTERS },
                        label = { Text("Chapters") }
                    )
                }
                item(key = "quick_bookmarks") {
                    AssistChip(
                        onClick = { sheet = NowPlayingSheet.BOOKMARKS },
                        label = {
                            val n = bookmarks.size
                            Text(if (n == 0) "Bookmarks" else "Bookmarks ($n)")
                        }
                    )
                }
                item(key = "quick_info_and_paired_book") {
                    AssistChip(
                        onClick = { sheet = NowPlayingSheet.INFO },
                        label = { Text("Info") }
                    )
                    AssistChip(
                        onClick = { sheet = NowPlayingSheet.FOLLOW_ALONG },
                        label = { Text("Paired Book") }
                    )
                }
            }

            // Lightweight “what’s playing” hint (works for MP3, M4B, and local folders)
            if (chapterTitles.isNotEmpty()) {
                val logicalMode = (chapterStarts.size > 1 && player.mediaItemCount > 0 && player.mediaItemCount != chapterStarts.size)
                val current = (if (logicalMode) logicalChapterIdx else idx).coerceIn(0, chapterTitles.lastIndex)
                Text(
                    chapterTitles.getOrNull(current).orEmpty().ifBlank { "Chapter ${current + 1}" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            }
        }
    }

    if (showNoteEditor) {
        NoteEditorDialog(
            bookId = bookId,
            initialNote = null,
            initialPositionMs = globalPositionMs,
            onDismiss = { showNoteEditor = false },
            onSaved = { SnackbarManager.show("Note saved") }
        )
    }


    val currentEditingBookmark = editingBookmark
    if (currentEditingBookmark != null) {
        BookmarkEditorDialog(
            bookmark = currentEditingBookmark,
            onDismiss = { editingBookmark = null },
            onSaved = {
                refreshBookmarks()
                SnackbarManager.show("Bookmark updated")
            },
            onDeleted = {
                scope.launch {
                    withContext(Dispatchers.IO) { UserLibrary.deleteBookmark(ctx, bookId, currentEditingBookmark.id) }
                    refreshBookmarks()
                    SnackbarManager.show("Bookmark removed")
                }
            }
        )
    }

    if (sheet != null) {
        ModalBottomSheet(
            onDismissRequest = { sheet = null },
            sheetState = sheetState
        ) {
            when (sheet) {
                NowPlayingSheet.SPEED -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Playback", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { s ->
                                AssistChip(
                                    onClick = { speed = s; controller.setSpeed(s) },
                                    label = { Text("${String.format("%.2f", s)}x") }
                                )
                            }
                        }

                        Text("Speed: ${String.format("%.2f", speed)}x", style = MaterialTheme.typography.bodySmall)
                        Slider(
                            value = speed,
                            onValueChange = { speed = it; controller.setSpeed(it) },
                            valueRange = 0.5f..2.0f
                        )

                        Text("Pitch: ${String.format("%.2f", pitch)}x", style = MaterialTheme.typography.bodySmall)
                        Slider(
                            value = pitch,
                            onValueChange = { pitch = it; controller.setPitch(it) },
                            valueRange = 0.5f..2.0f
                        )

                        Spacer(Modifier.height(18.dp))
                    }
                }

                NowPlayingSheet.SLEEP -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Sleep timer", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (sleepMinutes == 0) "Off" else "Stops in $sleepMinutes minutes",
                            style = MaterialTheme.typography.bodySmall
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { sleepMinutes = 0; controller.clearSleepTimer() }) { Text("Off") }
                            listOf(10, 15, 30, 45, 60).forEach { m ->
                                OutlinedButton(onClick = { sleepMinutes = m; controller.setSleepTimerMinutes(m) }) {
                                    Text("$m")
                                }
                            }
                        }

                        Spacer(Modifier.height(18.dp))
                    }
                }

                NowPlayingSheet.CHAPTERS -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Text(
                            "Chapters",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )

                        if (chapterTitles.isEmpty()) {
                            Text("No chapter list available for this item.", modifier = Modifier.padding(12.dp))
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 520.dp)
                            ) {
                                itemsIndexed(chapterTitles) { cIdx, label0 ->
                                    val startMs = chapterStarts.getOrNull(cIdx) ?: 0L
                                    val label = label0.ifBlank { "Chapter ${cIdx + 1}" }
                                    val logicalMode = (chapterStarts.size > 1 && player.mediaItemCount > 0 && player.mediaItemCount != chapterStarts.size)
                                    val selected = if (logicalMode) cIdx == logicalChapterIdx else cIdx == idx
                                    ListItem(
                                        headlineContent = {
                                            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        },
                                        supportingContent = {
                                            Text("Starts at ${formatTime(startMs)}")
                                        },
                                        trailingContent = { if (selected) Text("●") },
                                        modifier = Modifier.clickable { controller.seekToChapter(cIdx) }
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(18.dp))
                    }
                }

                NowPlayingSheet.BOOKMARKS -> {
                    val displayedBookmarks = remember(bookmarks, bookmarkSort) {
                        when (bookmarkSort) {
                            BookmarkSortOption.TIMELINE -> bookmarks.sortedBy { it.positionMs }
                            BookmarkSortOption.NEWEST -> bookmarks.sortedByDescending { it.updatedAtMs }
                            BookmarkSortOption.TITLE -> bookmarks.sortedWith(
                                compareBy<UserLibrary.Bookmark>({ it.displayTitle().lowercase() }, { it.positionMs })
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Text(
                            "Bookmarks",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                        Text(
                            "Rename bookmarks, clean up older markers, or jump back to saved spots.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )

                        LazyRow(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(BookmarkSortOption.values().toList(), key = { it.name }) { option ->
                                FilterChip(
                                    selected = bookmarkSort == option,
                                    onClick = { bookmarkSort = option },
                                    label = { Text(option.label) }
                                )
                            }
                        }

                        if (displayedBookmarks.isEmpty()) {
                            Text(
                                "No bookmarks yet. Tap the bookmark button in the top bar to save your spot.",
                                modifier = Modifier.padding(12.dp)
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 520.dp)
                            ) {
                                items(displayedBookmarks, key = { it.id }) { bm ->
                                    val fallbackLabel = bm.chapterLabel?.ifBlank { null }
                                    val supporting = buildList {
                                        add("At ${formatTime(bm.positionMs)}")
                                        if (!fallbackLabel.isNullOrBlank() && fallbackLabel != bm.displayTitle()) add(fallbackLabel)
                                    }.joinToString(" • ")
                                    ListItem(
                                        headlineContent = {
                                            Text(bm.displayTitle(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        },
                                        supportingContent = {
                                            Text(supporting, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        },
                                        trailingContent = {
                                            Row {
                                                IconButton(onClick = { editingBookmark = bm }) {
                                                    Icon(Icons.Filled.Edit, contentDescription = "Rename bookmark")
                                                }
                                                IconButton(
                                                    onClick = {
                                                        scope.launch {
                                                            withContext(Dispatchers.IO) { UserLibrary.deleteBookmark(ctx, bookId, bm.id) }
                                                            bookmarks = withContext(Dispatchers.IO) { UserLibrary.listBookmarks(ctx, bookId) }
                                                            SnackbarManager.show("Bookmark removed")
                                                        }
                                                    }
                                                ) {
                                                    Icon(Icons.Filled.Close, contentDescription = "Remove bookmark")
                                                }
                                            }
                                        },
                                        modifier = Modifier.clickable {
                                            if (bookId.startsWith("local_")) {
                                                val localItem = LocalLibrary.findById(ctx, bookId)
                                                if (localItem == null || !LocalLibrary.hasPlayableAudioSource(ctx, localItem)) {
                                                    sheet = null
                                                    SnackbarManager.show("This local audio file is no longer available. Re-import it from My Library.")
                                                    return@clickable
                                                }
                                            }
                                            val wasPlaying = player.isPlaying
                                            seekToGlobalPosition(player, bm.positionMs, chapterDurations)
                                            if (wasPlaying) player.play()
                                            sheet = null
                                            SnackbarManager.show("Jumped to ${formatTime(bm.positionMs)}")
                                        }
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(18.dp))
                    }
                }

                NowPlayingSheet.INFO -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Session info", style = MaterialTheme.typography.titleMedium)
                        if (totalParts > 0) {
                            Text("Session cache: $cachedParts / $totalParts M4B parts cached", style = MaterialTheme.typography.bodySmall)
                        }
                        Text("Item index: #$idx", style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Auto-mode: streaming prefers MP3 chapters when available; M4B is used as a fallback or when already cached.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (disallowCellular) {
                            Text("Cellular playback disabled (Settings).", style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(18.dp))
                    }
                }

                NowPlayingSheet.FOLLOW_ALONG -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Paired Book", style = MaterialTheme.typography.titleMedium)
                        when {
                            !linkedLookupDone -> {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                Text("Checking for a paired Book Text book…", style = MaterialTheme.typography.bodySmall)
                            }
                            linkedBookTextId.isNullOrBlank() -> {
                                Text("No paired Book Text book is available for this recording yet.", style = MaterialTheme.typography.bodyMedium)
                            }
                            else -> {
                                Text("Paired Book Text book found. Open the sister text at the current audiobook position, or switch to device TTS in the player.", style = MaterialTheme.typography.bodySmall)
                                FilledTonalButton(onClick = {
                                    val duration = bookDurationMs.takeIf { it > 0L } ?: 0L
                                    val progress = if (duration > 0L) (globalPositionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
                                    onOpenLinkedBook(linkedBookTextId!!, progress, bookId)
                                    sheet = null
                                }) {
                                    Text("Open paired book here")
                                }
                                OutlinedButton(onClick = {
                                    val linkedId = linkedBookTextId ?: return@OutlinedButton
                                    val duration = bookDurationMs.takeIf { it > 0L } ?: 0L
                                    val progress = if (duration > 0L) (globalPositionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
                                    scope.launch {
                                        val bookDetails = withContext(Dispatchers.IO) { BookTextDb.getDetailsByAnyIdMainSafe(ctx, linkedId) }
                                        val spec = bookDetails?.toTtsSpec(bookId)
                                        if (spec == null) {
                                            SnackbarManager.show("No readable paired book source is available for TTS.")
                                        } else {
                                            startTtsPlayer(ctx, spec, progress)
                                            sheet = null
                                        }
                                    }
                                }) {
                                    Text("Listen with TTS player")
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                    }
                }


                null -> Unit
            }
        }
    }
}

private fun seekToShownChapterPosition(
    controller: PlayerController,
    player: androidx.media3.exoplayer.ExoPlayer,
    logicalMode: Boolean,
    chapterStarts: List<Long>,
    chapterIndex: Int,
    targetInChapterMs: Long,
    chapterDurationMs: Long,
) {
    val safeTargetInChapter = if (chapterDurationMs > 0L) {
        targetInChapterMs.coerceIn(0L, chapterDurationMs)
    } else {
        targetInChapterMs.coerceAtLeast(0L)
    }

    if (logicalMode) {
        // The chapter slider displays a logical chapter inside an M4B plan. In that mode,
        // ExoPlayer's current media item is the M4B part, not the displayed chapter, so a
        // raw player.seekTo(relativeMs) jumps to the wrong place. Convert back to book time.
        val chapterBaseMs = chapterStarts.getOrNull(chapterIndex.coerceAtLeast(0)) ?: 0L
        controller.seekToBookPositionMs((chapterBaseMs + safeTargetInChapter).coerceAtLeast(0L))
        return
    }

    val itemCount = player.mediaItemCount
    if (itemCount > 0) {
        val mediaIndex = chapterIndex.coerceIn(0, itemCount - 1)
        player.seekTo(mediaIndex, safeTargetInChapter)
    } else {
        player.seekTo(safeTargetInChapter)
    }
}

