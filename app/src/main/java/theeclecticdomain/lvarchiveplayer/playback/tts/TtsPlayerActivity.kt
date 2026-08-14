package theeclecticdomain.lvarchiveplayer.playback.tts

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import theeclecticdomain.lvarchiveplayer.core.AppMode
import theeclecticdomain.lvarchiveplayer.core.AppPrefs
import theeclecticdomain.lvarchiveplayer.ui.components.CoverThumb
import theeclecticdomain.lvarchiveplayer.ui.theme.LVAppTheme

class TtsPlayerActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_BOOK_ID = "book_id"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_AUTHOR = "author"
        private const val EXTRA_COVER_URL = "cover_url"
        private const val EXTRA_SOURCE_URL = "source_url"
        private const val EXTRA_LANGUAGE = "language"
        private const val EXTRA_FORMAT_HINT = "format_hint"
        private const val EXTRA_SOURCE_BADGE = "source_badge"
        private const val EXTRA_PAIRED_AUDIOBOOK_ID = "paired_audiobook_id"
        private const val EXTRA_PROGRESS = "initial_progress"

        internal fun newIntent(context: Context, spec: TtsBookSpec?, progress: Float? = null): Intent {
            return Intent(context, TtsPlayerActivity::class.java).apply {
                if (spec != null) {
                    putExtra(EXTRA_BOOK_ID, spec.bookId)
                    putExtra(EXTRA_TITLE, spec.title)
                    putExtra(EXTRA_AUTHOR, spec.author)
                    putExtra(EXTRA_COVER_URL, spec.coverUrl)
                    putExtra(EXTRA_SOURCE_URL, spec.sourceUrl)
                    putExtra(EXTRA_FORMAT_HINT, spec.formatHint)
                    putExtra(EXTRA_LANGUAGE, spec.language)
                    putExtra(EXTRA_SOURCE_BADGE, spec.sourceBadge.name)
                    putExtra(EXTRA_PAIRED_AUDIOBOOK_ID, spec.pairedAudiobookId)
                }
                if (progress != null) putExtra(EXTRA_PROGRESS, progress.coerceIn(0f, 1f))
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val spec = intent.toBookSpec()
        val initialProgress = if (intent.hasExtra(EXTRA_PROGRESS)) intent.getFloatExtra(EXTRA_PROGRESS, 0f).coerceIn(0f, 1f) else null
        if (spec != null) {
            TtsPlaybackService.startOrResume(this, spec, initialProgress)
        }
        setContent {
            LVAppTheme(
                themeMode = AppPrefs.themeMode(this, AppMode.AUDIOBOOKS),
                ui = AppPrefs.uiCustomization(this, AppMode.AUDIOBOOKS)
            ) {
                TtsPlayerRoute(onClose = { finish() })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val spec = intent.toBookSpec()
        val initialProgress = if (intent.hasExtra(EXTRA_PROGRESS)) intent.getFloatExtra(EXTRA_PROGRESS, 0f).coerceIn(0f, 1f) else null
        if (spec != null) {
            TtsPlaybackService.startOrResume(this, spec, initialProgress)
        }
    }

    private fun Intent.toBookSpec(): TtsBookSpec? {
        val bookId = getStringExtra(EXTRA_BOOK_ID)?.trim().orEmpty()
        val title = getStringExtra(EXTRA_TITLE)?.trim().orEmpty()
        val sourceUrl = getStringExtra(EXTRA_SOURCE_URL)?.trim().orEmpty()
        if (bookId.isBlank() || title.isBlank() || sourceUrl.isBlank()) return null
        val badge = getStringExtra(EXTRA_SOURCE_BADGE)?.let { runCatching { TtsSourceBadge.valueOf(it) }.getOrNull() } ?: TtsSourceBadge.BOOK_TEXT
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
}

@Composable
private fun TtsPlayerRoute(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val state by TtsPlaybackRepository.state.collectAsStateWithLifecycle()
    TtsPlayerScreen(
        state = state,
        onClose = onClose,
        onPlayPause = {
            if (state.isPlaying) TtsPlaybackService.pause(ctx) else TtsPlaybackService.resume(ctx)
        },
        onStop = { TtsPlaybackService.stop(ctx) },
        onSeek = { TtsPlaybackService.seek(ctx, it) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TtsPlayerScreen(
    state: TtsPlaybackState,
    onClose: () -> Unit,
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
    onSeek: (Float) -> Unit,
) {
    val spec = state.spec
    val sourceBadge = when (spec?.sourceBadge) {
        TtsSourceBadge.LOCAL -> "Local"
        else -> "Book Text"
    }
    var sliderValue by remember(state.progress) { mutableStateOf(state.progress.coerceIn(0f, 1f)) }
    LaunchedEffect(state.progress) {
        sliderValue = state.progress.coerceIn(0f, 1f)
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("TTS Player", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = "Close")
                }
            }

            CoverThumb(
                coverUrl = spec?.coverUrl,
                fallbackIdentifier = spec?.bookId ?: "tts",
                sizeDp = 220
            )

            Text(spec?.title ?: "Preparing Text to Speech…", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            spec?.author?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.titleMedium)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TtsPlayerBadge(sourceBadge)
                TtsPlayerBadge("TTS")
                if (!spec?.pairedAudiobookId.isNullOrBlank()) TtsPlayerBadge("Human audiobook available")
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Listening mode", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        when {
                            !spec?.pairedAudiobookId.isNullOrBlank() -> "You are listening with your device voice. A separate human audiobook is also available for this title."
                            else -> "You are listening with your device voice because no human audiobook is required for this experience."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            if (spec == null) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("No TTS session is active", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Start TTS from a book page, the reader, or the paired-book controls in the audiobook player.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            if (state.status == TtsPlaybackStatus.INITIALIZING || state.status == TtsPlaybackStatus.LOADING) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Text(
                text = state.message ?: when (state.status) {
                    TtsPlaybackStatus.PLAYING -> "Speaking with Text to Speech."
                    TtsPlaybackStatus.PAUSED -> "Paused."
                    TtsPlaybackStatus.ERROR -> "TTS is unavailable right now."
                    TtsPlaybackStatus.LOADING -> "Preparing the book text for TTS…"
                    TtsPlaybackStatus.INITIALIZING -> "Preparing Text to Speech…"
                    TtsPlaybackStatus.IDLE -> "Ready"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.status == TtsPlaybackStatus.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            state.languageMessage?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Text("${state.progressPercentText} through text", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it.coerceIn(0f, 1f) },
                onValueChangeFinished = { onSeek(sliderValue) },
                enabled = state.totalChars > 0
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(onClick = { onSeek((state.progress - 0.02f).coerceIn(0f, 1f)) }, enabled = state.totalChars > 0) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text("Back")
                }
                Button(onClick = onPlayPause, enabled = state.spec != null) {
                    Icon(if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text(if (state.isPlaying) "Pause" else "Play")
                }
                FilledTonalButton(onClick = { onSeek((state.progress + 0.02f).coerceIn(0f, 1f)) }, enabled = state.totalChars > 0) {
                    Text("Forward")
                    Spacer(Modifier.size(6.dp))
                    Icon(Icons.Filled.SkipNext, contentDescription = null)
                }
            }

            OutlinedButton(onClick = onStop, enabled = state.spec != null) {
                Icon(Icons.Filled.Stop, contentDescription = null)
                Spacer(Modifier.size(6.dp))
                Text("Stop")
            }

            if (state.status == TtsPlaybackStatus.ERROR) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("TTS needs attention", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            state.message ?: "The TTS engine was not able to start this book.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "Install or enable an Android Text to Speech voice on this device, then try again.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun TtsPlayerBadge(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = MaterialTheme.shapes.small
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}
