package theeclecticdomain.lvarchiveplayer.playback.service

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import theeclecticdomain.lvarchiveplayer.core.AppMode
import theeclecticdomain.lvarchiveplayer.core.AppPrefs
import theeclecticdomain.lvarchiveplayer.data.user.UserLibrary
import theeclecticdomain.lvarchiveplayer.downloads.DownloadManager
import theeclecticdomain.lvarchiveplayer.local.LocalLibrary
import theeclecticdomain.lvarchiveplayer.local.Mp3Probe
import theeclecticdomain.lvarchiveplayer.local.Mp4MetaExtractor
import theeclecticdomain.lvarchiveplayer.ui.theme.MosaicArtCache
import theeclecticdomain.lvarchiveplayer.util.AppErrorReporter
import theeclecticdomain.lvarchiveplayer.util.TempCachePolicy
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * MVP6:
 * - Resume position per book (stored in SharedPreferences)
 * - Sleep timer (pause after N minutes)
 * - Basic playback error fallback:
 *     If M4B plan fails quickly and MP3 chapters exist, switch to MP3 plan.
 * - Tempo + pitch controls via PlaybackParameters.
 */
class PlayerController(private val context: Context) {
    val player: ExoPlayer = PlayerHolder.get(context)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var wifiOnlyCache: Boolean = AppPrefs.wifiOnlyCache(context)

        private var bookDurationHintMs: Long? = null
    private var pendingBookSeekMs: Long? = null

private var speed: Float = 1.0f
    private var pitch: Float = 1.0f

    private var skipBackMs: Long = AppPrefs.skipBackMs(context)
    private var skipFwdMs: Long = AppPrefs.skipForwardMs(context)

    private var loudness: LoudnessEnhancer? = null
    private var volumeBoostDb: Int = AppPrefs.volumeBoostDb(context)

    private var currentBookId: String? = null
    private var lastPlan: SourcePlan? = null
    private var lastMp3Fallback: List<String> = emptyList()

    // ---- Book timeline (computed once per book) ----
    // We keep these in the controller so the UI doesn't recompute (and accidentally duplicate)
    // chapter timestamps every time the user taps a chapter.
    private var timelineBookId: String? = null
    private var timelineChapterUrlsHash: Int = 0
    private var timelineJob: Job? = null
    private var timelineCacheSourceKind: String? = null
    private var timelineCacheSourceUrls: List<String> = emptyList()
    private var lastTimelineCacheWriteSignature: Int = 0

    /** Per-chapter durations in ms. 0 means unknown. */
    private val _chapterDurationsMs = MutableStateFlow<List<Long>>(emptyList())
    val chapterDurationsMs: StateFlow<List<Long>> = _chapterDurationsMs

    /** Per-chapter start offsets in ms (cumulative). */
    private val _chapterStartsMs = MutableStateFlow<List<Long>>(emptyList())
    val chapterStartsMs: StateFlow<List<Long>> = _chapterStartsMs

    /** Chapter display titles aligned with chapterStartsMs/chapterDurationsMs. */
    private val _chapterTitles = MutableStateFlow<List<String>>(emptyList())
    val chapterTitles: StateFlow<List<String>> = _chapterTitles

    /** Total book duration (sum of chapter durations), in ms. */
    private val _bookDurationMs = MutableStateFlow(0L)
    val bookDurationMs: StateFlow<Long> = _bookDurationMs

    /** Display title used by the PlaybackService / notification. */
    private val _nowPlayingTitle = MutableStateFlow<String?>(null)
    val nowPlayingTitle: StateFlow<String?> = _nowPlayingTitle


    /** Book ID of the active session (used for mini-player and quick navigation). */
    private val _nowPlayingBookId = MutableStateFlow<String?>(null)
    val nowPlayingBookId: StateFlow<String?> = _nowPlayingBookId

    private val _nowPlayingAuthor = MutableStateFlow<String?>(null)
    val nowPlayingAuthor: StateFlow<String?> = _nowPlayingAuthor

    private val _nowPlayingCoverUrl = MutableStateFlow<String?>(null)
    val nowPlayingCoverUrl: StateFlow<String?> = _nowPlayingCoverUrl

    private var sleepJob: Job? = null
    private var savePosJob: Job? = null

    init {
        // Restore player convenience settings
        speed = AppPrefs.savedSpeed(context)
        pitch = AppPrefs.savedPitch(context)
        applyPlaybackParams()

        // Restore audio processor settings
        PlayerHolder.setSilenceSkipEnabled(AppPrefs.silenceSkipEnabled(context))

        // Attach loudness enhancer (best-effort; may fail on some devices)
        try {
            val sessionId = player.audioSessionId
            if (sessionId != 0) {
                loudness = LoudnessEnhancer(sessionId).apply {
                    enabled = volumeBoostDb > 0
                    // LoudnessEnhancer uses millibels
                    setTargetGain(volumeBoostDb * 100)
                }
            }
        } catch (_: Throwable) {
            loudness = null
        }

        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                // Fatal playback errors are now surfaced instead of only being written to prefs.
                val plan = lastPlan
                val bookId = currentBookId
                val friendly = friendlyPlaybackError(error)
                val diagnostic = "${error.errorCodeName}: ${error.message ?: "no message"}"

                // Basic fallback: if we were playing m4b and have mp3 chapters, switch.
                if (plan != null && bookId != null && plan.mode == "m4b" && lastMp3Fallback.isNotEmpty()) {
                    AppErrorReporter.report(
                        context = context,
                        userMessage = "$friendly Trying MP3 chapters instead.",
                        technicalMessage = diagnostic,
                        throwable = error
                    )
                    // Avoid infinite loops: clear fallback list after using once
                    val mp3 = lastMp3Fallback
                    lastMp3Fallback = emptyList()
                    play(bookId, emptyList(), mp3, bookTotalTimeSecs = null, forceMode = "mp3", resume = false)
                    return
                }

                AppErrorReporter.report(
                    context = context,
                    userMessage = friendly,
                    technicalMessage = diagnostic,
                    throwable = error
                )
            }

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                updateKnownDurationForCurrentItem()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                updateKnownDurationForCurrentItem()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                updateKnownDurationForCurrentItem()

                if (playbackState == Player.STATE_ENDED) {
                    val id = currentBookId
                    if (id != null) {
                        AppPrefs.markFinished(context, id, true)

                        // Optional: delete downloads after finish.
                        if (AppPrefs.deleteAfterFinish(context)) {
                            try {
                                DownloadManager.deleteAllParts(context, id)
                            } catch (t: Throwable) {
                                AppErrorReporter.report(
                                    context = context,
                                    userMessage = "Could not delete downloaded audio after finishing.",
                                    technicalMessage = "bookId=$id",
                                    throwable = t
                                )
                            }
                        }

                        // Auto-play next in queue if available.
                        val nextId = UserLibrary.advanceQueue(context)
                        if (nextId != null && nextId != id) {
                            // We cannot know the next book's URLs here; the UI will.
                            // So we just stop and let the UI "Play Next".
                            // (MainActivity will show a Play Next button.)
                        }
                    }
                }
            }
        })
    }

    private fun friendlyPlaybackError(error: PlaybackException): String {
        val detail = error.message?.trim().orEmpty()
        val reason = when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "network connection failed"
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "server returned an HTTP error"
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "audio file was not found"
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED -> "audio file could not be parsed"
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED -> "audio decoder failed"
            else -> error.errorCodeName.lowercase().replace('_', ' ')
        }
        return if (detail.isBlank()) {
            "Playback failed: $reason."
        } else {
            "Playback failed: $reason. $detail"
        }.take(260)
    }

    private fun updateKnownDurationForCurrentItem() {
        val idx = player.currentMediaItemIndex
        if (idx < 0) return
        val dur = player.duration
        if (dur <= 0L || dur == androidx.media3.common.C.TIME_UNSET) return

        val cur = _chapterDurationsMs.value
        // In M4B logical-timeline mode, the player has one media item while the UI timeline
        // may have many logical chapters built from MP3 chapter durations. Do not write the
        // full M4B duration into chapter 1 or cache that corrupted mapping.
        if (lastPlan?.mode == "m4b" && cur.size > player.mediaItemCount) return
        if (idx >= cur.size) return
        if (cur[idx] == dur) return

        val next = cur.toMutableList()
        next[idx] = dur
        _chapterDurationsMs.value = next
        recomputeStartsAndTotal(next)
        scheduleTimelineCacheWriteIfUseful()
        attemptPendingSeekIfReady()
    }

    private fun attemptPendingSeekIfReady() {
        val target = pendingBookSeekMs ?: return
        val tl = player.currentTimeline
        if (tl.isEmpty) return

        // Only retry when *all* window durations are known, otherwise we may still mis-map.
        val w = androidx.media3.common.Timeline.Window()
        for (i in 0 until tl.windowCount) {
            tl.getWindow(i, w)
            val d = w.durationMs
            if (d <= 0L || d == androidx.media3.common.C.TIME_UNSET) return
        }

        pendingBookSeekMs = null
        // Now window durations are available; do an exact mapping.
        seekToBookTimeMs(target)
    }

    private data class TimelineLists(
        val titles: List<String>,
        val startsMs: List<Long>,
        val durationsMs: List<Long>,
        val totalDurationMs: Long
    )

    private fun recomputeStartsAndTotal(durations: List<Long>) {
        val starts = TimelineCache.startsFromDurations(durations)
        val total = durations.sumOf { it.coerceAtLeast(0L) }
        _chapterStartsMs.value = starts
        _bookDurationMs.value = total
    }

    private fun buildTimelineFromDurations(titles: List<String>, durations: List<Long>): TimelineLists {
        val safeDurations = durations.map { it.coerceAtLeast(0L) }
        val starts = TimelineCache.startsFromDurations(safeDurations)
        return TimelineLists(
            titles = normalizeTimelineTitles(titles, safeDurations.size),
            startsMs = starts,
            durationsMs = safeDurations,
            totalDurationMs = safeDurations.sumOf { it.coerceAtLeast(0L) }
        )
    }

    private fun buildTimelineFromChapters(chapters: List<Mp4MetaExtractor.Chapter>, durationMsHint: Long = 0L): TimelineLists {
        val sorted = chapters.sortedBy { it.startMs }
        val starts = sorted.map { it.startMs.coerceAtLeast(0L) }
        val durations = ArrayList<Long>(starts.size)
        for (i in starts.indices) {
            val end = starts.getOrNull(i + 1) ?: durationMsHint.coerceAtLeast(0L)
            durations.add((end - starts[i]).coerceAtLeast(0L))
        }
        val total = if (durationMsHint > 0L) {
            durationMsHint
        } else {
            TimelineCache.totalFrom(starts, durations)
        }
        return TimelineLists(
            titles = normalizeTimelineTitles(sorted.map { it.title }, starts.size),
            startsMs = starts,
            durationsMs = durations,
            totalDurationMs = total
        )
    }

    private fun applyTimelineLists(lists: TimelineLists) {
        _chapterTitles.value = normalizeTimelineTitles(lists.titles, lists.durationsMs.size)
        _chapterStartsMs.value = lists.startsMs
        _chapterDurationsMs.value = lists.durationsMs
        _bookDurationMs.value = lists.totalDurationMs
    }

    private fun applyCachedTimeline(cached: TimelineCache.CachedTimeline, fallbackTitles: List<String>) {
        val titles = if (cached.titles.size == cached.itemCount) cached.titles else fallbackTitles
        applyTimelineLists(
            TimelineLists(
                titles = normalizeTimelineTitles(titles, cached.itemCount),
                startsMs = cached.startsMs,
                durationsMs = cached.durationsMs,
                totalDurationMs = cached.totalDurationMs
            )
        )
    }

    private fun normalizeTimelineTitles(titles: List<String>, count: Int): List<String> =
        List(count.coerceAtLeast(0)) { idx -> titles.getOrNull(idx)?.ifBlank { null } ?: "Chapter ${idx + 1}" }

    private fun setTimelineCacheIdentity(sourceKind: String?, sourceUrls: List<String>) {
        timelineCacheSourceKind = sourceKind
        timelineCacheSourceUrls = sourceUrls
        lastTimelineCacheWriteSignature = 0
    }

    private fun scheduleTimelineCacheWriteIfUseful() {
        val bookId = timelineBookId ?: return
        val kind = timelineCacheSourceKind ?: return
        val urls = timelineCacheSourceUrls
        if (urls.isEmpty()) return

        val durations = _chapterDurationsMs.value
        if (durations.isEmpty() || durations.none { it > 0L }) return
        val starts = _chapterStartsMs.value
        val titles = _chapterTitles.value
        val total = _bookDurationMs.value
        val signature = listOf(
            bookId,
            kind,
            urls.joinToString("|"),
            durations.joinToString(","),
            total.toString()
        ).joinToString("#").hashCode()
        if (signature == lastTimelineCacheWriteSignature) return
        lastTimelineCacheWriteSignature = signature

        scope.launch(Dispatchers.IO) {
            TimelineCache.save(
                context = context,
                bookId = bookId,
                sourceKind = kind,
                sourceUrls = urls,
                titles = titles,
                startsMs = starts,
                durationsMs = durations,
                totalDurationMs = total
            )
        }
    }

    private fun currentBookProgressPercent(): Int? {
        val itemCount = player.mediaItemCount
        if (itemCount <= 0) return null

        val idx = player.currentMediaItemIndex.coerceAtLeast(0)
        val pos = player.currentPosition.coerceAtLeast(0L)
        val starts = _chapterStartsMs.value
        val durations = _chapterDurationsMs.value
        val total = _bookDurationMs.value

        if (total > 0L && idx in starts.indices) {
            val bookPos = (starts[idx] + pos).coerceIn(0L, total)
            return ((bookPos.toDouble() / total.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        }

        if (itemCount == 1) {
            val dur = player.duration
            if (dur > 0L && dur != androidx.media3.common.C.TIME_UNSET) {
                return ((pos.toDouble() / dur.toDouble()) * 100.0).toInt().coerceIn(0, 100)
            }
        }

        val curDur = durations.getOrNull(idx) ?: 0L
        if (curDur > 0L && itemCount > 0) {
            val fractional = idx.toDouble() + (pos.coerceAtMost(curDur).toDouble() / curDur.toDouble())
            return ((fractional / itemCount.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        }

        if (itemCount > 1) {
            return ((idx.toDouble() / itemCount.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        }

        return null
    }

    /**
     * Compute chapter timestamps once per book, then persist them by book/source hash.
     *
     * On future opens we synchronously restore the small JSON timeline cache before doing any
     * placeholder reset or MP3 probing. That keeps already-opened audiobooks from showing
     * "Building book timeline…" again and prevents repeated network duration probes.
     *
     * Strategy on a true cache miss: lightweight MP3 probing (HEAD + small range GET) so we
     * don't download full files.
     */
    fun prepareTimelineOnce(bookId: String, chapterUrls: List<String>) {
        if (chapterUrls.isEmpty()) return

        val hash = chapterUrls.joinToString("|").hashCode()
        val existingDurations = _chapterDurationsMs.value
        val existingTimelineIsUseful = _bookDurationMs.value > 0L || existingDurations.any { it > 0L }
        if (
            timelineBookId == bookId &&
            timelineChapterUrlsHash == hash &&
            existingDurations.size == chapterUrls.size &&
            existingTimelineIsUseful
        ) {
            return
        }

        timelineBookId = bookId
        timelineChapterUrlsHash = hash
        timelineJob?.cancel()
        setTimelineCacheIdentity(TimelineCache.KIND_MP3_CHAPTER_DURATIONS, chapterUrls)

        val fallbackTitles = chapterUrls.mapIndexed { idx, u -> guessLabelFromUrl(u, idx) }

        val cached = TimelineCache.load(
            context = context,
            bookId = bookId,
            sourceKind = TimelineCache.KIND_MP3_CHAPTER_DURATIONS,
            sourceUrls = chapterUrls,
            expectedItemCount = chapterUrls.size
        )
        if (cached != null) {
            applyCachedTimeline(cached, fallbackTitles)
            attemptPendingSeekIfReady()
            return
        }

        // Cache miss: show a one-time placeholder only while the first timeline is being built.
        _chapterDurationsMs.value = List(chapterUrls.size) { 0L }
        _chapterStartsMs.value = List(chapterUrls.size) { 0L }
        _bookDurationMs.value = 0L
        _chapterTitles.value = fallbackTitles

        timelineJob = scope.launch(Dispatchers.IO) {
            val out = ArrayList<Long>(chapterUrls.size)
            var firstProbeError: Throwable? = null
            var probeErrorCount = 0
            for (u in chapterUrls) {
                val ms = try {
                    val uri = Uri.parse(u)
                    val scheme = uri.scheme?.lowercase()
                    when {
                        scheme == "http" || scheme == "https" -> {
                            // Mp3Probe uses an Int timeout; keep it small because the user may be on very slow networks.
                            Mp3Probe.estimateDurationMs(u, timeoutMs = 12_000) ?: 0L
                        }
                        scheme == "content" || scheme == "file" || scheme == null -> {
                            // Local file/SAF track: use MediaMetadataRetriever so downloads behave identically.
                            readMediaDurationMs(uri, scheme)
                        }
                        else -> 0L
                    }
                } catch (t: Throwable) {
                    if (firstProbeError == null) firstProbeError = t
                    probeErrorCount += 1
                    0L
                }
                out.add(ms)
            }

            if (probeErrorCount > 0 && out.none { it > 0L }) {
                AppErrorReporter.report(
                    context = context,
                    userMessage = "Could not build chapter timing. Playback can continue, but chapter progress may be incomplete.",
                    technicalMessage = "bookId=$bookId probeErrors=$probeErrorCount chapters=${chapterUrls.size}",
                    throwable = firstProbeError,
                    showSnackbar = true
                )
            }

            val lists = buildTimelineFromDurations(fallbackTitles, out)
            TimelineCache.save(
                context = context,
                bookId = bookId,
                sourceKind = TimelineCache.KIND_MP3_CHAPTER_DURATIONS,
                sourceUrls = chapterUrls,
                titles = lists.titles,
                startsMs = lists.startsMs,
                durationsMs = lists.durationsMs,
                totalDurationMs = lists.totalDurationMs
            )
            withContext(Dispatchers.Main.immediate) {
                if (timelineBookId == bookId && timelineChapterUrlsHash == hash) {
                    applyTimelineLists(lists)
                    attemptPendingSeekIfReady()
                }
            }
        }
    }

    /**
     * Use a provided timeline (e.g., chapters extracted from a local M4B).
     * This makes MP3 and M4B behave identically for the user.
     */
    fun setTimelineFromChapters(bookId: String, chapters: List<Mp4MetaExtractor.Chapter>, durationMsHint: Long = 0L) {
        if (chapters.isEmpty()) {
            _chapterTitles.value = emptyList()
            return
        }
        timelineBookId = bookId
        timelineChapterUrlsHash = 0
        timelineJob?.cancel()
        setTimelineCacheIdentity(null, emptyList())
        applyTimelineLists(buildTimelineFromChapters(chapters, durationMsHint))
    }

    private fun prepareLocalM4bTimelineFromChapters(
        bookId: String,
        sourceUrls: List<String>,
        chapters: List<Mp4MetaExtractor.Chapter>
    ) {
        if (chapters.isEmpty()) return
        val hash = sourceUrls.joinToString("|").hashCode()
        timelineBookId = bookId
        timelineChapterUrlsHash = hash
        timelineJob?.cancel()
        setTimelineCacheIdentity(TimelineCache.KIND_LOCAL_M4B_CHAPTERS, sourceUrls)

        val fallback = buildTimelineFromChapters(chapters, durationMsHint = 0L)
        val cached = TimelineCache.load(
            context = context,
            bookId = bookId,
            sourceKind = TimelineCache.KIND_LOCAL_M4B_CHAPTERS,
            sourceUrls = sourceUrls,
            expectedItemCount = chapters.size
        )
        if (cached != null) {
            applyCachedTimeline(cached, fallback.titles)
            return
        }

        // Cache miss: use embedded chapter starts immediately, then read the true M4B
        // duration once so the last chapter length can be persisted for future opens.
        applyTimelineLists(fallback)

        timelineJob = scope.launch(Dispatchers.IO) {
            val durationHint = sourceUrls.firstOrNull()?.let { raw ->
                try {
                    val uri = Uri.parse(raw)
                    readMediaDurationMs(uri, uri.scheme?.lowercase())
                } catch (t: Throwable) {
                    AppErrorReporter.report(
                        context = context,
                        userMessage = "Could not read local M4B duration. Chapter timing may be incomplete.",
                        technicalMessage = "bookId=$bookId source=${raw.take(180)}",
                        throwable = t,
                        showSnackbar = true
                    )
                    0L
                }
            } ?: 0L

            val lists = buildTimelineFromChapters(chapters, durationHint)
            TimelineCache.save(
                context = context,
                bookId = bookId,
                sourceKind = TimelineCache.KIND_LOCAL_M4B_CHAPTERS,
                sourceUrls = sourceUrls,
                titles = lists.titles,
                startsMs = lists.startsMs,
                durationsMs = lists.durationsMs,
                totalDurationMs = lists.totalDurationMs
            )
            withContext(Dispatchers.Main.immediate) {
                if (timelineBookId == bookId && timelineChapterUrlsHash == hash) {
                    applyTimelineLists(lists)
                }
            }
        }
    }

    private fun readMediaDurationMs(uri: Uri, scheme: String?): Long {
        val mmr = MediaMetadataRetriever()
        return try {
            if (scheme == "content") {
                val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                    ?: throw IllegalStateException("Unable to open content URI")
                pfd.use { fd ->
                    mmr.setDataSource(fd.fileDescriptor)
                }
            } else {
                mmr.setDataSource(context, uri)
            }
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } finally {
            try { mmr.release() } catch (_: Throwable) {}
        }
    }


    private fun guessLabelFromUrl(url: String, idx: Int): String {
        // For SAF/content:// URIs, the lastPathSegment is often opaque (e.g., "document/1234"),
        // so we try to resolve the real display name. This makes local folder chapter titles
        // match the user's filenames.
        try {
            val uri = Uri.parse(url)
            if (uri.scheme.equals("content", ignoreCase = true)) {
                context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val name = c.getString(0) ?: ""
                        val cleaned = name
                            .replace(Regex("\\.(mp3|m4b|m4a)$", RegexOption.IGNORE_CASE), "")
                            .replace('_', ' ')
                            .replace('-', ' ')
                            .trim()
                        if (cleaned.isNotBlank()) return cleaned
                    }
                }
            }
        } catch (_: Throwable) { }

        val clean = url.substringAfterLast('/').substringBefore('?')
            .replace('_', ' ')
            .replace('-', ' ')
            .replace(Regex("\\.(mp3|m4b|m4a)$", RegexOption.IGNORE_CASE), "")
            .trim()
        return if (clean.isBlank()) "Chapter ${idx + 1}" else clean
    }

    fun setWifiOnlyCache(wifiOnly: Boolean) {
        wifiOnlyCache = wifiOnly
        AppPrefs.setWifiOnlyCache(context, wifiOnly)
    }

    fun setSpeed(value: Float) {
        speed = value.coerceIn(0.5f, 2.0f)
        AppPrefs.setSavedSpeed(context, speed)
        applyPlaybackParams()
    }

    fun setPitch(value: Float) {
        pitch = value.coerceIn(0.5f, 2.0f)
        AppPrefs.setSavedPitch(context, pitch)
        applyPlaybackParams()
    }

    fun setSkipBackMs(value: Long) {
        skipBackMs = value.coerceIn(1_000L, 120_000L)
        AppPrefs.setSkipBackMs(context, skipBackMs)
    }

    fun setSkipForwardMs(value: Long) {
        skipFwdMs = value.coerceIn(1_000L, 300_000L)
        AppPrefs.setSkipForwardMs(context, skipFwdMs)
    }

    fun getSkipBackMs(): Long = skipBackMs
    fun getSkipForwardMs(): Long = skipFwdMs

    fun skipBack() {
        val pos = player.currentPosition
        val next = (pos - skipBackMs).coerceAtLeast(0L)
        player.seekTo(next)
    }

    fun skipForward() {
        val pos = player.currentPosition
        val dur = player.duration
        val limit = if (dur > 0 && dur != androidx.media3.common.C.TIME_UNSET) dur else Long.MAX_VALUE
        val next = (pos + skipFwdMs).coerceAtMost(limit)
        player.seekTo(next)
    }

    fun setVolumeBoostDb(db: Int) {
        volumeBoostDb = db.coerceIn(0, 12)
        AppPrefs.setVolumeBoostDb(context, volumeBoostDb)
        try {
            val le = loudness
            if (le != null) {
                le.enabled = volumeBoostDb > 0
                le.setTargetGain(volumeBoostDb * 100)
            }
        } catch (_: Throwable) {}
    }

    fun getVolumeBoostDb(): Int = volumeBoostDb

    fun setSilenceSkipEnabled(enabled: Boolean) {
        AppPrefs.setSilenceSkipEnabled(context, enabled)
        PlayerHolder.setSilenceSkipEnabled(enabled)
    }

    fun getSpeed(): Float = speed
    fun getPitch(): Float = pitch

    private fun applyPlaybackParams() {
        player.playbackParameters = PlaybackParameters(speed, pitch)
    }

    data class SourcePlan(val mode: String, val urls: List<String>)

    /**
     * Source selection rules (user should NOT care about MP3 vs M4B):
     *  - If the book is downloaded (local cached parts OR local content/file URIs): play local.
     *  - If streaming: prefer MP3 chapters on BOTH Wi‑Fi and cellular (more reliable + chapters).
     *  - Fallback to M4B streaming only if MP3 isn't available.
     */
    private fun choosePlan(
        bookId: String,
        m4bParts: List<String>,
        mp3Chapters: List<String>,
        forceMode: String? = null
    ): SourcePlan? {
        val m4b = m4bParts.filter { it.isNotBlank() }
        val mp3 = mp3Chapters.filter { it.isNotBlank() }

        if (forceMode == "m4b") return if (m4b.isNotEmpty()) SourcePlan("m4b", m4b) else null
        if (forceMode == "mp3") return if (mp3.isNotEmpty()) SourcePlan("mp3", mp3) else null

        // Local sources explicitly provided (SAF/content:// or file://)
        fun isLocalUri(u: String): Boolean {
            val scheme = try { Uri.parse(u).scheme } catch (_: Throwable) { null }
            return scheme == "content" || scheme == "file"
        }
        val hasLocalM4b = m4b.isNotEmpty() && m4b.all(::isLocalUri)
        val hasLocalMp3 = mp3.isNotEmpty() && mp3.all(::isLocalUri)
        if (hasLocalM4b) return SourcePlan("m4b", m4b)
        if (hasLocalMp3) return SourcePlan("mp3", mp3)

        // Downloaded (cached) parts. Prefer M4B if it's what was downloaded; otherwise MP3.
        val allCachedM4b = m4b.isNotEmpty() && m4b.indices.all { idx ->
            DownloadManager.localPartFile(context, bookId, idx, "m4b") != null
        }
        if (allCachedM4b) return SourcePlan("m4b", m4b)

        val allCachedMp3 = mp3.isNotEmpty() && mp3.indices.all { idx ->
            DownloadManager.localPartFile(context, bookId, idx, "mp3") != null
        }
        if (allCachedMp3) return SourcePlan("mp3", mp3)

        // Streaming: MP3 always preferred; fallback to M4B only if MP3 isn't present.
        return when {
            mp3.isNotEmpty() -> SourcePlan("mp3", mp3)
            m4b.isNotEmpty() -> SourcePlan("m4b", m4b)
            else -> null
        }
    }

    /**
     * @param resume if true, seeks to saved (index, positionMs) after prepare.
     */
    private fun ensurePlaybackService() {
        val intent = Intent(context, PlaybackService::class.java)
        // IMPORTANT (targetSdk 35 / Android 14+): when using a foreground playback service
        // we must call startForeground() quickly. PlaybackService now posts an immediate
        // "Preparing playback" notification, then upgrades to a full media notification.
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (e: Exception) {
            AppErrorReporter.report(
                context = context,
                userMessage = "Playback service could not start. Playback controls may be unavailable.",
                technicalMessage = "Failed to start PlaybackService foreground service.",
                throwable = e
            )
        }

    }


    fun setNowPlayingMeta(bookId: String, title: String?, author: String?, coverUrl: String?) {
        _nowPlayingBookId.value = bookId
        _nowPlayingTitle.value = title
        _nowPlayingAuthor.value = author
        _nowPlayingCoverUrl.value = coverUrl
    }

    fun play(
        bookId: String,
        m4bParts: List<String>,
        mp3Chapters: List<String>,
        bookTotalTimeSecs: Int? = null,
        forceMode: String? = null,
        resume: Boolean = true
    ) {
        currentBookId = bookId
        AppPrefs.markOpened(context, bookId)
        bookDurationHintMs = bookTotalTimeSecs?.takeIf { it > 0 }?.toLong()?.times(1000L)
        if (_nowPlayingBookId.value != bookId) _nowPlayingBookId.value = bookId

        // Dynamic Mosaic Background: cache cover art (best-effort, async).
        // This is deliberately non-blocking so it can't impact playback start.
        val cover = _nowPlayingCoverUrl.value
        if (!cover.isNullOrBlank()) {
            scope.launch(Dispatchers.IO) {
                try { MosaicArtCache.cacheCoverIfNeeded(context, AppMode.AUDIOBOOKS, bookId, cover) } catch (_: Throwable) {}
            }
        }

        // Apply per-book overrides (if any) before playback starts.
        val overrides = UserLibrary.getOverrides(context, bookId)
        overrides.speed?.let { speed = it.coerceIn(0.5f, 2.0f) }
        overrides.pitch?.let { pitch = it.coerceIn(0.5f, 2.0f) }
        overrides.silenceSkip?.let { PlayerHolder.setSilenceSkipEnabled(it) }
        overrides.volumeBoostDb?.let { setVolumeBoostDb(it) }

        TempCachePolicy.evictIfNeeded(context)
        ensurePlaybackService()

        val plan = choosePlan(bookId, m4bParts, mp3Chapters, forceMode) ?: run {
            AppErrorReporter.report(
                context = context,
                userMessage = "No playable audio source is available for this audiobook.",
                technicalMessage = "bookId=$bookId m4bParts=${m4bParts.size} mp3Chapters=${mp3Chapters.size} forceMode=$forceMode"
            )
            return
        }
        lastPlan = plan
        lastMp3Fallback = mp3Chapters.filter { it.isNotBlank() }

        val mime = if (plan.mode == "m4b") MimeTypes.AUDIO_MP4 else MimeTypes.AUDIO_MPEG

        // If the playlist is built from content:// or file:// URIs, treat it as local.
        val isLocalSources = plan.urls.all { u ->
            val scheme = try { Uri.parse(u).scheme } catch (_: Throwable) { null }
            scheme == "content" || scheme == "file"
        }

        // Prefer local if ALL parts are cached (downloaded by our DownloadManager).
        val allCached = (!isLocalSources) && plan.urls.indices.all { idx ->
            DownloadManager.localPartFile(context, bookId, idx, plan.mode) != null
        }

        val bookTitle = _nowPlayingTitle.value ?: "Audiobook"
        val bookAuthor = _nowPlayingAuthor.value
        val mediaItems: List<MediaItem> = if (allCached) {
            plan.urls.indices.map { idx ->
                val f = DownloadManager.localPartFile(context, bookId, idx, plan.mode)!!
                // Hide file/container details from the user; keep notification text consistent.
                MediaItem.Builder()
                    .setUri(Uri.fromFile(f))
                    .setMimeType(mime)
                    .setMediaId("${bookId}#p$idx")
                    .setTag("local")
                    .setMediaMetadata(
                        androidx.media3.common.MediaMetadata.Builder()
                            .setTitle(bookTitle)
                            .setArtist(bookAuthor)
                            .setAlbumTitle(bookTitle)
                            .build()
                    )
                    .build()
            }
        } else if (isLocalSources) {
            // Local media selected via SAF (content://) or direct file:// URIs.
            plan.urls.mapIndexed { idx, url ->
                MediaItem.Builder()
                    .setUri(Uri.parse(url))
                    .setMimeType(mime)
                    .setMediaId("${bookId}#p$idx")
                    .setTag("local")
                    .setMediaMetadata(
                        androidx.media3.common.MediaMetadata.Builder()
                            .setTitle(bookTitle)
                            .setArtist(bookAuthor)
                            .setAlbumTitle(bookTitle)
                            .build()
                    )
                    .build()
            }
        } else {
            plan.urls.mapIndexed { idx, url ->
                MediaItem.Builder()
                    .setUri(Uri.parse(url))
                    .setMimeType(mime)
                    .setMediaId("${bookId}#p$idx")
                    .setTag("remote")
                    .setMediaMetadata(
                        androidx.media3.common.MediaMetadata.Builder()
                            .setTitle(bookTitle)
                            .setArtist(bookAuthor)
                            .setAlbumTitle(bookTitle)
                            .build()
                    )
                    .build()
            }
        }

        // Timeline model:
        // - MP3 mode: playlist == chapters.
        // - M4B mode:
        //   - If MP3 chapter URLs exist, we use them to build a logical timeline.
        //   - If this is a *local user-provided* M4B, we extract chapters from the file (saved by LocalLibrary)
        //     so MP3 and M4B behave identically in the UI.

        var usedLocalTimeline = false
        if (plan.mode == "m4b") {
            val localChapters = LocalLibrary.loadChapters(context, bookId)
            if (localChapters.isNotEmpty()) {
                prepareLocalM4bTimelineFromChapters(bookId, plan.urls, localChapters)
                usedLocalTimeline = true
            }
        }

        if (!usedLocalTimeline) {
            if (plan.mode == "mp3") {
                prepareTimelineOnce(bookId, plan.urls)
            } else {
                val mp3ForTimeline = lastMp3Fallback
                if (mp3ForTimeline.isNotEmpty()) {
                    // M4B playback still uses the MP3 chapter list as the logical book timeline.
                    // prepareTimelineOnce() now checks the persistent timeline cache first, so
                    // reopening an already-built book does not re-probe the MP3 chapter URLs.
                    prepareTimelineOnce(bookId, mp3ForTimeline)
                } else {
                    // No chapter timeline source is available. Keep a simple single-item timeline
                    // and let ExoPlayer fill in the exact duration when it becomes known.
                    timelineJob?.cancel()
                    timelineBookId = bookId
                    timelineChapterUrlsHash = plan.urls.joinToString("|").hashCode()
                    setTimelineCacheIdentity(null, emptyList())
                    val hint = bookDurationHintMs?.coerceAtLeast(0L) ?: 0L
                    applyTimelineLists(
                        TimelineLists(
                            titles = listOf("Full Book"),
                            startsMs = listOf(0L),
                            durationsMs = listOf(hint),
                            totalDurationMs = hint
                        )
                    )
                }
            }
        }

        try {
            player.setMediaItems(mediaItems, true)
            player.prepare()
            applyPlaybackParams()
        } catch (t: Throwable) {
            AppErrorReporter.report(
                context = context,
                userMessage = "Playback could not be prepared.",
                technicalMessage = "bookId=$bookId mode=${plan.mode} itemCount=${mediaItems.size}",
                throwable = t
            )
            return
        }

        if (resume) {
            val (idx, ms) = AppPrefs.loadPosition(context, bookId)
            if (idx >= 0 && ms > 0) {
                val rewind = AppPrefs.rewindOnResumeMs(context)
                val seek = (ms - rewind).coerceAtLeast(0L)
                player.seekTo(idx, seek)
            }
        }

        try {
            player.play()
        } catch (t: Throwable) {
            AppErrorReporter.report(
                context = context,
                userMessage = "Playback could not start.",
                technicalMessage = "bookId=$bookId mode=${plan.mode}",
                throwable = t
            )
            return
        }

        // Start periodic position saving
        savePosJob?.cancel()
        savePosJob = scope.launch {
            while (isActive) {
                delay(3000)
                val id = currentBookId ?: continue
                AppPrefs.savePosition(context, id, player.currentMediaItemIndex, player.currentPosition)
                currentBookProgressPercent()?.let { AppPrefs.saveListenedPercent(context, id, it) }
            }
        }

        // Background cache for session: only if using M4B plan AND the sources are remote HTTP.
        if (!allCached && !isLocalSources && plan.mode == "m4b") {
            plan.urls.forEachIndexed { idx, url ->
                DownloadManager.enqueuePartDownload(
                    context = context,
                    bookId = bookId,
                    partIndex = idx,
                    url = url,
                    ext = "m4b",
                    preferWifi = wifiOnlyCache,
                    displayTitle = bookTitle
                )
            }
        }

        // Optional: auto-download the next chapter/part when the user enables it.
        if (AppPrefs.autoDownloadNext(context) && !allCached && !isLocalSources) {
            val nextIdx = 1
            if (plan.urls.size > nextIdx) {
                val url = plan.urls[nextIdx]
                DownloadManager.enqueuePartDownload(
                    context = context,
                    bookId = bookId,
                    partIndex = nextIdx,
                    url = url,
                    ext = if (plan.mode == "m4b") "m4b" else "mp3",
                    preferWifi = AppPrefs.downloadWifiOnly(context),
                    displayTitle = bookTitle
                )
            }
        }
    }

    fun setSleepTimerMinutes(minutes: Int) {
        sleepJob?.cancel()
        if (minutes <= 0) return
        sleepJob = scope.launch {
            delay(minutes.toLong() * 60_000L)
            player.pause()
        }
    }

    fun clearSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
    }

    /**
     * Seeks to the start of a chapter.
     *
     * In this app, chapter navigation is represented as individual media items in the
     * ExoPlayer playlist (e.g., one MP3 per chapter). That means chapterIndex maps
     * directly to ExoPlayer's media item index.
     */

    /**
     * Seek within the *book timeline* (milliseconds from the start of the book), even when the
     * active playback plan is split across multiple MediaItems (e.g. multi-part M4B).
     */
    private fun seekToBookTimeMs(bookTimeMs: Long) {
        val tl = player.currentTimeline
        if (tl.isEmpty) return

        var remaining = bookTimeMs.coerceAtLeast(0L)
        val window = androidx.media3.common.Timeline.Window()

        for (i in 0 until tl.windowCount) {
            tl.getWindow(i, window)
            val d = window.durationMs

            // If duration is unknown (common for some remote progressive streams), don't assume the
            // target belongs to this window. Instead:
            //  1) estimate the window index from a total-duration hint (if available), and seek there
            //  2) remember the desired bookTime and retry once timeline window durations become known.
            if (d == androidx.media3.common.C.TIME_UNSET || d <= 0L) {
                val totalHint = bookDurationHintMs
                if (totalHint != null && totalHint > 0 && tl.windowCount > 1) {
                    val est = ((bookTimeMs.toDouble() / totalHint.toDouble()) * tl.windowCount.toDouble()).toInt()
                        .coerceIn(0, tl.windowCount - 1)
                    pendingBookSeekMs = bookTimeMs
                    player.seekTo(est, 0L)
                } else {
                    // Best-effort fallback: seek within current window.
                    player.seekTo(i, remaining)
                }
                return
            }

            if (remaining < d) {
                player.seekTo(i, remaining)
                return
            }
            remaining -= d
        }

        // Past the end: seek to the end of the final window.
        val last = tl.windowCount - 1
        tl.getWindow(last, window)
        val lastDur = window.durationMs
        val pos = if (lastDur > 0 && lastDur != androidx.media3.common.C.TIME_UNSET) lastDur - 1 else 0L
        player.seekTo(last, pos)
    }
    fun seekToBookPositionMs(positionMs: Long) {
        seekToBookTimeMs(positionMs)
    }

    fun seekToChapter(chapterIndex: Int) {
        if (chapterIndex < 0) return

        val itemCount = player.mediaItemCount
        if (itemCount <= 0) return

        // If we have a logical chapter timeline (computed from MP3 chapter durations) and we're
        // currently using an M4B plan, treat chapterIndex as a *book time* offset.
        // This works for both single-part and multi-part M4B.
        val starts = _chapterStartsMs.value
        if (lastPlan?.mode == "m4b" && starts.size > 1) {
            val t = starts.getOrNull(chapterIndex) ?: return
            seekToBookTimeMs(t)
            return
        }

        if (chapterIndex >= itemCount) return
        player.seekTo(chapterIndex, 0L)
    }


    fun endSession(bookId: String?) {
        savePosJob?.cancel()
        savePosJob = null
        clearSleepTimer()

        player.pause()
        player.stop()
        player.clearMediaItems()
        currentBookId = null
        _nowPlayingBookId.value = null
        _nowPlayingTitle.value = null
        _nowPlayingAuthor.value = null
        _nowPlayingCoverUrl.value = null
        lastPlan = null
        lastMp3Fallback = emptyList()
    }

    fun release() {
        savePosJob?.cancel()
        clearSleepTimer()
        try {
            loudness?.release()
        } catch (_: Throwable) {}
        loudness = null
        scope.cancel()
        /* player is held by PlayerHolder */
    }
}
