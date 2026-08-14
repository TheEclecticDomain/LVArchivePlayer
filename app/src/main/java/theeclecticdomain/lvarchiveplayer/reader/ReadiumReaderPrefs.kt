package theeclecticdomain.lvarchiveplayer.reader

import android.content.Context
import theeclecticdomain.lvarchiveplayer.data.preferences.DataStorePreferencesCompat
import org.readium.r2.navigator.epub.EpubPreferences

/**
 * Persistent user-facing EPUB reader preferences for the Readium reader.
 */
object ReadiumReaderPrefs {
    private const val PREFS = "readium_reader_prefs"
    private const val KEY_FONT_SIZE = "font_size"
    private const val KEY_LINE_HEIGHT = "line_height"
    private const val KEY_SCROLL = "scroll"

    private fun prefs(ctx: Context): DataStorePreferencesCompat = DataStorePreferencesCompat(ctx, PREFS)

    data class State(
        val fontSize: Double = 1.0,
        val lineHeight: Double = 1.45,
        val scroll: Boolean = true,
    ) {
        fun toEpubPreferences(): EpubPreferences = EpubPreferences(
            fontSize = fontSize,
            lineHeight = lineHeight,
            scroll = scroll,
            publisherStyles = false,
        )

        companion object {
            fun from(preferences: EpubPreferences): State = State(
                fontSize = (preferences.fontSize ?: 1.0).coerceIn(0.8, 2.4),
                lineHeight = (preferences.lineHeight ?: 1.45).coerceIn(1.1, 2.2),
                scroll = preferences.scroll ?: true,
            )
        }
    }

    fun load(ctx: Context): State {
        val p = prefs(ctx)
        return State(
            fontSize = p.getFloat(KEY_FONT_SIZE, 1.0f).toDouble().coerceIn(0.8, 2.4),
            lineHeight = p.getFloat(KEY_LINE_HEIGHT, 1.45f).toDouble().coerceIn(1.1, 2.2),
            scroll = p.getBoolean(KEY_SCROLL, true),
        )
    }

    fun save(ctx: Context, state: State) {
        prefs(ctx).edit()
            .putFloat(KEY_FONT_SIZE, state.fontSize.toFloat())
            .putFloat(KEY_LINE_HEIGHT, state.lineHeight.toFloat())
            .putBoolean(KEY_SCROLL, state.scroll)
            .apply()
    }

    fun reset(ctx: Context): State {
        val state = State()
        save(ctx, state)
        return state
    }
}
