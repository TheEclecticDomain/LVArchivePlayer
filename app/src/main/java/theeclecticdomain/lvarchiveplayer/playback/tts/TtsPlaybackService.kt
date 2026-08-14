package theeclecticdomain.lvarchiveplayer.playback.tts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import theeclecticdomain.lvarchiveplayer.R
import theeclecticdomain.lvarchiveplayer.core.AppPrefs
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TtsPlaybackService : Service() {

    companion object {
        private const val CHANNEL_ID = "tts_playback"
        private const val CHANNEL_NAME = "Text to Speech"
        private const val NOTIF_ID = 2401

        private const val ACTION_START = "theeclecticdomain.lvarchiveplayer.tts.START"
        private const val ACTION_PAUSE = "theeclecticdomain.lvarchiveplayer.tts.PAUSE"
        private const val ACTION_RESUME = "theeclecticdomain.lvarchiveplayer.tts.RESUME"
        private const val ACTION_STOP = "theeclecticdomain.lvarchiveplayer.tts.STOP"
        private const val ACTION_SEEK = "theeclecticdomain.lvarchiveplayer.tts.SEEK"

        private const val EXTRA_BOOK_ID = "extra_book_id"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_AUTHOR = "extra_author"
        private const val EXTRA_COVER_URL = "extra_cover_url"
        private const val EXTRA_SOURCE_URL = "extra_source_url"
        private const val EXTRA_LANGUAGE = "extra_language"
        private const val EXTRA_FORMAT_HINT = "extra_format_hint"
        private const val EXTRA_SOURCE_BADGE = "extra_source_badge"
        private const val EXTRA_PAIRED_AUDIOBOOK_ID = "extra_paired_audiobook_id"
        private const val EXTRA_PROGRESS = "extra_progress"
        private const val EXTRA_FORCE_PROGRESS = "extra_force_progress"

        internal fun startOrResume(context: Context, spec: TtsBookSpec, progress: Float? = null) {
            val intent = Intent(context, TtsPlaybackService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_BOOK_ID, spec.bookId)
                putExtra(EXTRA_TITLE, spec.title)
                putExtra(EXTRA_AUTHOR, spec.author)
                putExtra(EXTRA_COVER_URL, spec.coverUrl)
                putExtra(EXTRA_SOURCE_URL, spec.sourceUrl)
                putExtra(EXTRA_FORMAT_HINT, spec.formatHint)
                putExtra(EXTRA_LANGUAGE, spec.language)
                putExtra(EXTRA_SOURCE_BADGE, spec.sourceBadge.name)
                putExtra(EXTRA_PAIRED_AUDIOBOOK_ID, spec.pairedAudiobookId)
                if (progress != null) {
                    putExtra(EXTRA_PROGRESS, progress.coerceIn(0f, 1f))
                    putExtra(EXTRA_FORCE_PROGRESS, true)
                }
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun pause(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, TtsPlaybackService::class.java).setAction(ACTION_PAUSE))
        }

        fun resume(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, TtsPlaybackService::class.java).setAction(ACTION_RESUME))
        }

        fun stop(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, TtsPlaybackService::class.java).setAction(ACTION_STOP))
        }

        fun seek(context: Context, progress: Float) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, TtsPlaybackService::class.java)
                    .setAction(ACTION_SEEK)
                    .putExtra(EXTRA_PROGRESS, progress.coerceIn(0f, 1f))
            )
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpec: TtsBookSpec? = null
    private var pendingProgress: Float? = null
    private var pendingForceProgress: Boolean = false
    private var currentSpec: TtsBookSpec? = null
    private var currentText: String? = null
    private var currentCharIndex: Int = 0
    private var currentChunkStart: Int = 0
    private var currentChunkEnd: Int = 0
    private var currentUtteranceId: String? = null
    private var loadingJob: Job? = null
    private var keepSpeaking = false
    private var languageMessage: String? = null
    private var audioManager: AudioManager? = null
    private var lastSavedBucket: Int = -1
    private var audioFocusRequest: AudioFocusRequest? = null
    private var audioFocusGranted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        startForeground(NOTIF_ID, buildNotification("Preparing TTS", null, false))
        initTts()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val spec = intent.toBookSpec() ?: currentSpec
                if (spec == null) {
                    publishError(null, "No TTS book source was provided.")
                } else {
                    val hasProgress = intent.hasExtra(EXTRA_PROGRESS)
                    val requestedProgress = if (hasProgress) intent.getFloatExtra(EXTRA_PROGRESS, 0f).coerceIn(0f, 1f) else null
                    val forceProgress = intent.getBooleanExtra(EXTRA_FORCE_PROGRESS, false)
                    if (!ttsReady) {
                        pendingSpec = spec
                        pendingProgress = requestedProgress
                        pendingForceProgress = forceProgress
                        publishState(TtsPlaybackStatus.INITIALIZING, spec = spec, message = "Preparing Text to Speech…")
                    } else {
                        startForSpec(spec, requestedProgress, forceProgress)
                    }
                }
            }
            ACTION_PAUSE -> pausePlayback()
            ACTION_RESUME -> resumePlayback()
            ACTION_STOP -> stopPlayback(resetSession = true)
            ACTION_SEEK -> {
                val progress = intent.getFloatExtra(EXTRA_PROGRESS, 0f).coerceIn(0f, 1f)
                seekTo(progress)
            }
            else -> Unit
        }
        return START_STICKY
    }

    override fun onDestroy() {
        loadingJob?.cancel()
        keepSpeaking = false
        currentUtteranceId = null
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        abandonAudioFocus()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun initTts() {
        publishState(TtsPlaybackStatus.INITIALIZING, message = "Preparing Text to Speech…")
        tts = TextToSpeech(applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                tts?.setOnUtteranceProgressListener(listener)
                tts?.setSpeechRate(AppPrefs.savedSpeed(this))
                tts?.setPitch(AppPrefs.savedPitch(this))
                val spec = pendingSpec
                if (spec != null) {
                    val progress = pendingProgress
                    val force = pendingForceProgress
                    pendingSpec = null
                    pendingProgress = null
                    pendingForceProgress = false
                    startForSpec(spec, progress, force)
                } else {
                    publishState(TtsPlaybackStatus.PAUSED, message = "Text to Speech ready.")
                }
            } else {
                ttsReady = false
                publishError(currentSpec, "Text to Speech is unavailable on this device.")
            }
        }
    }

    private fun startForSpec(spec: TtsBookSpec, requestedProgress: Float?, forceProgress: Boolean) {
        val previousBookId = currentSpec?.bookId
        currentSpec = spec
        languageMessage = applyLocale(spec)
        if (currentText != null && previousBookId == spec.bookId) {
            val effective = when {
                forceProgress && requestedProgress != null -> requestedProgress
                requestedProgress != null -> requestedProgress
                else -> null
            }
            if (effective != null) {
                setCharIndexFromProgress(effective)
            }
            speakFromCurrent(resumeIfPaused = true)
            return
        }
        loadingJob?.cancel()
        keepSpeaking = false
        runCatching { tts?.stop() }
        currentText = null
        currentCharIndex = 0
        lastSavedBucket = -1
        publishState(TtsPlaybackStatus.LOADING, spec = spec, progress = 0f, message = "Preparing book text for TTS…", languageMessage = languageMessage)
        loadingJob = serviceScope.launch {
            val loaded = runCatching {
                withContext(Dispatchers.IO) { TtsTextExtractor.loadText(this@TtsPlaybackService, spec) }
            }
            loaded.onSuccess { text ->
                currentText = text
                val progress = when {
                    forceProgress && requestedProgress != null -> requestedProgress
                    requestedProgress != null -> requestedProgress
                    else -> TtsProgressStore.loadProgress(this@TtsPlaybackService, spec.bookId) ?: 0f
                }
                setCharIndexFromProgress(progress)
                speakFromCurrent(resumeIfPaused = false)
            }.onFailure { error ->
                publishError(spec, error.message ?: "Unable to prepare this book for TTS.")
            }
        }
    }

    private fun applyLocale(spec: TtsBookSpec): String? {
        val engine = tts ?: return null
        val preferred = TtsLocaleResolver.resolve(spec.language)
        if (preferred == null) return null
        val availability = engine.isLanguageAvailable(preferred)
        return if (availability >= TextToSpeech.LANG_AVAILABLE) {
            engine.language = preferred
            null
        } else {
            "This TTS engine does not support ${spec.language ?: "this book language"} on this device. Using the default voice instead."
        }
    }

    private fun pausePlayback() {
        val spec = currentSpec ?: return
        keepSpeaking = false
        currentUtteranceId = null
        runCatching { tts?.stop() }
        abandonAudioFocus()
        saveProgress(spec)
        publishState(TtsPlaybackStatus.PAUSED, spec = spec, progress = currentProgress(), message = "TTS paused.", languageMessage = languageMessage)
        updateNotification(false)
    }

    private fun resumePlayback() {
        if (!ttsReady) {
            publishState(TtsPlaybackStatus.INITIALIZING, spec = currentSpec, message = "Preparing Text to Speech…")
            return
        }
        if (currentText.isNullOrBlank() && currentSpec != null) {
            startForSpec(currentSpec!!, null, false)
            return
        }
        if (currentText.isNullOrBlank()) {
            publishError(currentSpec, "No TTS book is loaded.")
            return
        }
        if (currentCharIndex >= (currentText?.length ?: 0)) currentCharIndex = 0
        speakFromCurrent(resumeIfPaused = true)
    }

    private fun stopPlayback(resetSession: Boolean) {
        keepSpeaking = false
        currentUtteranceId = null
        currentSpec?.let { saveProgress(it) }
        runCatching { tts?.stop() }
        abandonAudioFocus()
        if (resetSession) {
            publishState(TtsPlaybackStatus.IDLE)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        } else {
            publishState(TtsPlaybackStatus.PAUSED, spec = currentSpec, progress = currentProgress(), message = "TTS paused.", languageMessage = languageMessage)
            updateNotification(false)
        }
    }

    private fun seekTo(progress: Float) {
        val text = currentText
        val spec = currentSpec
        if (text.isNullOrBlank() || spec == null) return
        setCharIndexFromProgress(progress)
        saveProgress(spec)
        if (keepSpeaking) {
            speakFromCurrent(resumeIfPaused = false)
        } else {
            val progressText = "${(currentProgress() * 100f).toInt()}%"
            publishState(TtsPlaybackStatus.PAUSED, spec = spec, progress = currentProgress(), message = "Moved to $progressText of the book.", languageMessage = languageMessage)
            updateNotification(false)
        }
    }

    private fun setCharIndexFromProgress(progress: Float) {
        val text = currentText.orEmpty()
        if (text.isEmpty()) {
            currentCharIndex = 0
            return
        }
        val target = (progress.coerceIn(0f, 1f) * text.length.toFloat()).toInt().coerceIn(0, text.length)
        currentCharIndex = snapBackToSentenceBoundary(text, target)
        lastSavedBucket = -1
    }

    private fun snapBackToSentenceBoundary(text: String, target: Int): Int {
        if (target <= 0) return 0
        var i = target.coerceAtMost(text.length - 1)
        val min = max(0, i - 400)
        while (i > min) {
            val ch = text[i]
            if (ch == '.' || ch == '!' || ch == '?' || ch == '\n') {
                return (i + 1).coerceIn(0, text.length)
            }
            i--
        }
        return target.coerceIn(0, text.length)
    }

    private fun speakFromCurrent(resumeIfPaused: Boolean) {
        val spec = currentSpec ?: return
        val text = currentText
        val engine = tts
        if (text.isNullOrBlank() || engine == null) {
            publishError(spec, "No readable text is loaded for TTS.")
            return
        }
        if (!requestAudioFocus()) {
            publishError(spec, "Another app is holding audio focus right now.")
            return
        }
        keepSpeaking = true
        if (currentCharIndex >= text.length) currentCharIndex = 0
        val chunk = nextChunk(text, currentCharIndex)
        if (chunk == null) {
            currentCharIndex = text.length
            abandonAudioFocus()
            saveProgress(spec, 1f)
            publishState(TtsPlaybackStatus.PAUSED, spec = spec, progress = 1f, message = "Finished. Press play to start again.", languageMessage = languageMessage)
            updateNotification(false)
            return
        }
        currentChunkStart = chunk.first
        currentChunkEnd = chunk.second
        val utteranceId = UUID.randomUUID().toString()
        currentUtteranceId = utteranceId
        publishState(
            TtsPlaybackStatus.PLAYING,
            spec = spec,
            progress = currentProgress(text.length),
            message = if (resumeIfPaused) "Resuming TTS…" else "Speaking with TTS…",
            languageMessage = languageMessage
        )
        updateNotification(true)
        engine.setSpeechRate(AppPrefs.savedSpeed(this))
        engine.setPitch(AppPrefs.savedPitch(this))
        engine.speak(text.substring(chunk.first, chunk.second), TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
    }

    private fun nextChunk(text: String, start: Int): Pair<Int, Int>? {
        var safeStart = start.coerceIn(0, text.length)
        while (safeStart < text.length && text[safeStart].isWhitespace()) safeStart++
        if (safeStart >= text.length) return null
        val maxEnd = (safeStart + 2800).coerceAtMost(text.length)
        val minEnd = (safeStart + 900).coerceAtMost(maxEnd)
        var bestEnd = -1
        var i = maxEnd - 1
        while (i >= minEnd) {
            val ch = text[i]
            if (ch == '.' || ch == '!' || ch == '?' || ch == '\n') {
                bestEnd = i + 1
                break
            }
            i--
        }
        if (bestEnd <= safeStart) {
            i = maxEnd - 1
            while (i > safeStart) {
                if (text[i].isWhitespace()) {
                    bestEnd = i + 1
                    break
                }
                i--
            }
        }
        if (bestEnd <= safeStart) bestEnd = maxEnd
        return safeStart to bestEnd.coerceIn(safeStart, text.length)
    }

    private fun currentProgress(totalLength: Int = currentText?.length ?: 0): Float {
        if (totalLength <= 0) return 0f
        return currentCharIndex.toFloat().div(totalLength.toFloat()).coerceIn(0f, 1f)
    }

    private fun saveProgress(spec: TtsBookSpec, progress: Float = currentProgress()) {
        val bucket = (progress.coerceIn(0f, 1f) * 100f).toInt()
        if (bucket != lastSavedBucket || progress == 0f || progress >= 0.999f) {
            TtsProgressStore.saveProgress(this, spec.bookId, progress)
            lastSavedBucket = bucket
        }
    }

    private fun publishError(spec: TtsBookSpec?, message: String) {
        keepSpeaking = false
        abandonAudioFocus()
        publishState(TtsPlaybackStatus.ERROR, spec = spec, progress = currentProgress(), message = message, languageMessage = languageMessage)
        updateNotification(false)
    }

    private fun publishState(
        status: TtsPlaybackStatus,
        spec: TtsBookSpec? = currentSpec,
        progress: Float = currentProgress(),
        message: String? = null,
        languageMessage: String? = null,
    ) {
        val text = currentText.orEmpty()
        TtsPlaybackRepository.update(
            TtsPlaybackState(
                status = status,
                spec = spec,
                progress = progress,
                spokenChars = currentCharIndex.coerceIn(0, text.length),
                totalChars = text.length,
                message = message,
                languageMessage = languageMessage,
            )
        )
    }

    private fun updateNotification(isPlaying: Boolean) {
        val state = TtsPlaybackRepository.state.value
        val spec = state.spec
        val title = spec?.title ?: "Text to Speech"
        val text = buildString {
            spec?.author?.takeIf { it.isNotBlank() }?.let { append(it) }
            if (isNotEmpty()) append(" • ")
            append(state.progressPercentText)
            append(" through text")
        }
        val notification = buildNotification(title, text, isPlaying)
        if (isPlaying) {
            startForeground(NOTIF_ID, notification)
        } else {
            stopForeground(STOP_FOREGROUND_DETACH)
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID, notification)
        }
    }

    private fun buildNotification(title: String, text: String?, isPlaying: Boolean): Notification {
        val openIntent = TtsPlayerActivity.newIntent(this, null)
        val contentPending = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or pendingMutabilityFlag()
        )
        val toggleActionIntent = Intent(this, TtsPlaybackService::class.java).setAction(if (isPlaying) ACTION_PAUSE else ACTION_RESUME)
        val stopActionIntent = Intent(this, TtsPlaybackService::class.java).setAction(ACTION_STOP)
        val togglePending = PendingIntent.getService(this, 101, toggleActionIntent, PendingIntent.FLAG_UPDATE_CURRENT or pendingMutabilityFlag())
        val stopPending = PendingIntent.getService(this, 102, stopActionIntent, PendingIntent.FLAG_UPDATE_CURRENT or pendingMutabilityFlag())
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_play)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentPending)
            .setOnlyAlertOnce(true)
            .setOngoing(isPlaying)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, if (isPlaying) "Pause" else "Play", togglePending)
            .addAction(0, "Stop", stopPending)
            .build()
    }

    private fun pendingMutabilityFlag(): Int = if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        CHANNEL_NAME,
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "TTS playback controls"
                        setShowBadge(false)
                        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    }
                )
            }
        }
    }

    private fun requestAudioFocus(): Boolean {
        val manager = audioManager ?: return true
        if (audioFocusGranted) return true
        return if (Build.VERSION.SDK_INT >= 26) {
            if (audioFocusRequest == null) {
                audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(false)
                    .build()
            }
            val result = manager.requestAudioFocus(audioFocusRequest!!)
            audioFocusGranted = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            audioFocusGranted
        } else {
            @Suppress("DEPRECATION")
            val result = manager.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
            audioFocusGranted = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            audioFocusGranted
        }
    }

    private fun abandonAudioFocus() {
        val manager = audioManager ?: return
        if (!audioFocusGranted) return
        if (Build.VERSION.SDK_INT >= 26) {
            audioFocusRequest?.let { manager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            manager.abandonAudioFocus(null)
        }
        audioFocusGranted = false
    }

    private fun Intent.toBookSpec(): TtsBookSpec? {
        val bookId = getStringExtra(EXTRA_BOOK_ID)?.trim().orEmpty()
        val title = getStringExtra(EXTRA_TITLE)?.trim().orEmpty()
        val sourceUrl = getStringExtra(EXTRA_SOURCE_URL)?.trim().orEmpty()
        if (bookId.isBlank() || title.isBlank() || sourceUrl.isBlank()) return null
        val badge = getStringExtra(EXTRA_SOURCE_BADGE)?.let {
            runCatching { TtsSourceBadge.valueOf(it) }.getOrNull()
        } ?: TtsSourceBadge.BOOK_TEXT
        return TtsBookSpec(
            bookId = bookId,
            title = title,
            author = getStringExtra(EXTRA_AUTHOR)?.trim()?.takeIf { it.isNotBlank() },
            coverUrl = getStringExtra(EXTRA_COVER_URL)?.trim()?.takeIf { it.isNotBlank() },
            sourceUrl = sourceUrl,
            formatHint = getStringExtra(EXTRA_FORMAT_HINT)?.trim()?.takeIf { it.isNotBlank() },
            language = getStringExtra(EXTRA_LANGUAGE)?.trim()?.takeIf { it.isNotBlank() },
            sourceBadge = badge,
            pairedAudiobookId = getStringExtra(EXTRA_PAIRED_AUDIOBOOK_ID)?.trim()?.takeIf { it.isNotBlank() },
        )
    }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            val spec = currentSpec ?: return
            publishState(TtsPlaybackStatus.PLAYING, spec = spec, progress = currentProgress(), message = "Speaking with TTS…", languageMessage = languageMessage)
            updateNotification(true)
        }

        override fun onDone(utteranceId: String?) {
            if (utteranceId == null || utteranceId != currentUtteranceId) return
            currentCharIndex = currentChunkEnd
            currentSpec?.let { saveProgress(it) }
            if (keepSpeaking) {
                serviceScope.launch { speakFromCurrent(resumeIfPaused = false) }
            } else {
                serviceScope.launch {
                    publishState(TtsPlaybackStatus.PAUSED, spec = currentSpec, progress = currentProgress(), message = "TTS paused.", languageMessage = languageMessage)
                    updateNotification(false)
                }
            }
        }

        override fun onError(utteranceId: String?) {
            if (utteranceId == null || utteranceId != currentUtteranceId) return
            serviceScope.launch {
                publishError(currentSpec, "The TTS engine could not continue this book.")
            }
        }

        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            if (utteranceId == null || utteranceId != currentUtteranceId) return
            currentCharIndex = (currentChunkStart + end).coerceIn(0, currentText?.length ?: 0)
            currentSpec?.let { saveProgress(it) }
            publishState(TtsPlaybackStatus.PLAYING, spec = currentSpec, progress = currentProgress(), message = "Speaking with TTS…", languageMessage = languageMessage)
        }
    }
}
