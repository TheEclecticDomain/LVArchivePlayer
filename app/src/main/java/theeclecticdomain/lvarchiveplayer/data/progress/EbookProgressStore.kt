package theeclecticdomain.lvarchiveplayer.data.progress

import android.content.Context
import theeclecticdomain.lvarchiveplayer.data.preferences.DataStorePreferencesCompat
import theeclecticdomain.lvarchiveplayer.data.user.UserDataStore
import theeclecticdomain.lvarchiveplayer.reader.ReadingPosition

/**
 * Stores per-ebook reading position + simple reader preferences.
 *
 * Progress is now stored in Room. Reader display preferences are stored in Preferences DataStore.
 */
object EbookProgressStore {
    private const val PREFS = "ebook_progress"

    private const val KEY_FONT_SCALE = "font_scale"
    private const val KEY_LINE_HEIGHT = "line_height"
    private const val KEY_STRIP_BOOK_TEXT = "strip_book_text"

    private fun prefs(ctx: Context): DataStorePreferencesCompat = DataStorePreferencesCompat(ctx, PREFS)

    fun saveScroll(ctx: Context, bookId: String, scroll: Int) {
        UserDataStore.saveEbookScroll(ctx, bookId, scroll)
    }

    fun loadScroll(ctx: Context, bookId: String): Int =
        UserDataStore.ebookScroll(ctx, bookId)

    fun saveReadingPosition(ctx: Context, position: ReadingPosition) {
        UserDataStore.saveReadingPosition(ctx, position)
    }

    fun loadReadingPosition(ctx: Context, bookTextId: String): ReadingPosition? =
        UserDataStore.readingPosition(ctx, bookTextId)

    fun recentBookIds(ctx: Context, limit: Int): List<String> =
        UserDataStore.recentEbookIds(ctx, limit)

    fun markRecent(ctx: Context, bookId: String) {
        UserDataStore.markEbookRecent(ctx, bookId)
    }

    fun fontScale(ctx: Context): Float = prefs(ctx).getFloat(KEY_FONT_SCALE, 1.0f)
    fun setFontScale(ctx: Context, v: Float) {
        prefs(ctx).edit().putFloat(KEY_FONT_SCALE, v.coerceIn(0.8f, 1.8f)).apply()
    }

    fun lineHeight(ctx: Context): Float = prefs(ctx).getFloat(KEY_LINE_HEIGHT, 1.35f)
    fun setLineHeight(ctx: Context, v: Float) {
        prefs(ctx).edit().putFloat(KEY_LINE_HEIGHT, v.coerceIn(1.1f, 2.2f)).apply()
    }

    fun stripBookTextEnabled(ctx: Context): Boolean = true
    fun setStripBookTextEnabled(ctx: Context, enabled: Boolean) {
        // Text cleanup stays enabled so source branding never appears in the reader.
    }
}
