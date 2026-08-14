package theeclecticdomain.lvarchiveplayer.playback.service

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer

/**
 * Holds a single ExoPlayer instance for the whole app + playback service.
 *
 * Keep this intentionally simple/compatible across Media3 versions.
 * Advanced audio features (silence skip, audio focus tuning) are handled
 * elsewhere or guarded behind try/catch when available.
 */
object PlayerHolder {
    @Volatile private var player: ExoPlayer? = null

    // Tracks the desired silence-skip setting; applied when possible.
    @Volatile private var silenceSkipEnabled: Boolean = false

    fun setSilenceSkipEnabled(enabled: Boolean) {
        silenceSkipEnabled = enabled
        val p = player
        if (p != null) {
            try { p.setSkipSilenceEnabled(enabled) } catch (_: Throwable) { /* older Media3 */ }
        }
    }

    fun get(context: Context): ExoPlayer {
        val existing = player
        if (existing != null) return existing

        return synchronized(this) {
            player ?: ExoPlayer.Builder(context.applicationContext)
                .build()
                .also { p ->
                    // ---- Audio focus + noisy-device handling (Audible-grade baseline) ----
                    // Let Media3/ExoPlayer manage AudioFocusRequest + focus-change behavior.
                    // This ensures focus handling also applies when playback is controlled
                    // via MediaSession (notification / lockscreen / headset buttons).
                    try {
                        val attrs = AudioAttributes.Builder()
                            .setUsage(C.USAGE_MEDIA)
                            // Audiobooks are speech-first; this improves focus + routing behavior.
                            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                            .build()
                        p.setAudioAttributes(attrs, /* handleAudioFocus= */ true)
                    } catch (_: Throwable) {
                        // Best-effort for older Media3 builds.
                    }

                    // Pause automatically when headphones / BT output disconnects.
                    try { p.setHandleAudioBecomingNoisy(true) } catch (_: Throwable) { /* older Media3 */ }

                    // Best-effort apply silence skipping if supported by this Media3 version.
                    try { p.setSkipSilenceEnabled(silenceSkipEnabled) } catch (_: Throwable) {}
                    player = p
                }
        }
    }

    fun release() {
        synchronized(this) {
            player?.release()
            player = null
        }
    }
}
