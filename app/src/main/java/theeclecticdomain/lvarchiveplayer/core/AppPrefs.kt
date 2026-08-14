package theeclecticdomain.lvarchiveplayer.core

import android.content.Context
import theeclecticdomain.lvarchiveplayer.data.preferences.DataStorePreferencesCompat
import theeclecticdomain.lvarchiveplayer.data.user.UserDataStore
import theeclecticdomain.lvarchiveplayer.ui.theme.BackgroundMode
import theeclecticdomain.lvarchiveplayer.ui.theme.BookmarkIconShape
import theeclecticdomain.lvarchiveplayer.ui.theme.ProgressLayout
import theeclecticdomain.lvarchiveplayer.ui.theme.ProgressShape
import theeclecticdomain.lvarchiveplayer.ui.theme.ProgressStyle
import theeclecticdomain.lvarchiveplayer.ui.theme.UiCustomization
import java.util.Locale

object AppPrefs {
    private const val PREFS = "lv_app_prefs"
    private const val KEY_APP_MODE = "app_mode" // audiobooks | books
    private const val KEY_WIFI_ONLY_CACHE = "wifi_only_cache"
    private const val KEY_DISALLOW_CELLULAR = "disallow_cellular"

    // Player convenience
    private const val KEY_SKIP_BACK_MS = "skip_back_ms"
    private const val KEY_SKIP_FWD_MS = "skip_fwd_ms"
    private const val KEY_SPEED = "play_speed"
    private const val KEY_PITCH = "play_pitch"
    private const val KEY_VOLUME_BOOST_DB = "volume_boost_db"
    private const val KEY_SILENCE_SKIP = "silence_skip"

    // Resume behavior
    private const val KEY_REWIND_ON_RESUME_MS = "rewind_on_resume_ms"

    // Library state
    private const val KEY_HIDDEN = "hidden_csv"
    private const val KEY_FINISHED = "finished_csv"

    // Queue / Collections / Per-book overrides are stored as JSON strings.
    private const val KEY_QUEUE_JSON = "queue_json"
    private const val KEY_COLLECTIONS_JSON = "collections_json"
    private const val KEY_PER_BOOK_JSON = "per_book_json"

    // Bookmarks / Notes are stored as JSON strings.
    private const val KEY_BOOKMARKS_JSON = "bookmarks_json"
    private const val KEY_NOTES_JSON = "notes_json"

    // Search suggestions
    private const val KEY_RECENT_SEARCHES = "recent_searches"

    // Downloads behavior
    private const val KEY_DOWNLOAD_WIFI_ONLY = "download_wifi_only"
    private const val KEY_DOWNLOAD_NETWORK_MODE = "download_network_mode" // wifi_only | wifi_or_cellular
    private const val KEY_DELETE_AFTER_FINISH = "delete_after_finish"
    private const val KEY_AUTO_DOWNLOAD_NEXT = "auto_download_next"

    // Diagnostics
    private const val KEY_LAST_ERROR = "last_error"

    // Library convenience
    private const val KEY_FAVORITES = "favorites_csv"

    // Theme (mode-specific)
    private const val KEY_THEME_MODE = "theme_mode" // "dark" | "system" (per-mode)

    // Dynamic mosaic background (per-mode; applied everywhere except Now Playing)
    private const val KEY_MOSAIC_ENABLED = "mosaic_enabled"

    // ---- Customize UI (per-mode) ----
    private const val KEY_UI_ENABLED = "ui_enabled"
    private const val KEY_UI_BG_MODE = "ui_bg_mode" // mosaic | image | solid
    private const val KEY_UI_BG_COLOR = "ui_bg_color_argb"
    private const val KEY_UI_BG_IMAGE_URI = "ui_bg_image_uri"

    private const val KEY_UI_TEXT_COLOR = "ui_text_color_argb"
    private const val KEY_UI_BUTTON_COLOR = "ui_button_color_argb"

    private const val KEY_UI_BOOKMARK_ICON_SHAPE = "ui_bookmark_icon_shape" // none | circle | rounded | pill

    private const val KEY_UI_PROGRESS_STYLE = "ui_progress_style" // rect | wavy
    private const val KEY_UI_PROGRESS_LAYOUT = "ui_progress_layout" // stacked | side_by_side
    private const val KEY_UI_PROGRESS_SHAPE = "ui_progress_shape" // square | rounded | pill
    private const val KEY_UI_PROGRESS_COLOR = "ui_progress_color_argb"

    private fun modeSuffix(mode: AppMode): String = when (mode) {
        AppMode.AUDIOBOOKS -> "_audio"
        AppMode.BOOKS -> "_books"
    }

    private fun keyForMode(base: String, mode: AppMode): String = base + modeSuffix(mode)

    private fun prefs(context: Context): DataStorePreferencesCompat =
        DataStorePreferencesCompat(context, PREFS)

    // ---- App mode ----
    fun appMode(context: Context): AppMode = AppMode.parse(prefs(context).getString(KEY_APP_MODE, "audiobooks"))

    fun setAppMode(context: Context, mode: AppMode) {
        val v = if (mode == AppMode.BOOKS) "books" else "audiobooks"
        prefs(context).edit().putString(KEY_APP_MODE, v).apply()
    }

    fun wifiOnlyCache(context: Context): Boolean =
        prefs(context).getBoolean(KEY_WIFI_ONLY_CACHE, true)

    fun setWifiOnlyCache(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_WIFI_ONLY_CACHE, value).apply()
    }

    fun disallowCellular(context: Context): Boolean =
        prefs(context).getBoolean(KEY_DISALLOW_CELLULAR, false)

    fun setDisallowCellular(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_DISALLOW_CELLULAR, value).apply()
    }

    fun skipBackMs(context: Context): Long =
        prefs(context).getLong(KEY_SKIP_BACK_MS, 10_000L)

    fun setSkipBackMs(context: Context, value: Long) {
        prefs(context).edit().putLong(KEY_SKIP_BACK_MS, value.coerceIn(1_000L, 120_000L)).apply()
    }

    fun skipForwardMs(context: Context): Long =
        prefs(context).getLong(KEY_SKIP_FWD_MS, 30_000L)

    fun setSkipForwardMs(context: Context, value: Long) {
        prefs(context).edit().putLong(KEY_SKIP_FWD_MS, value.coerceIn(1_000L, 300_000L)).apply()
    }

    fun savedSpeed(context: Context): Float =
        prefs(context).getFloat(KEY_SPEED, 1.0f)

    fun setSavedSpeed(context: Context, value: Float) {
        prefs(context).edit().putFloat(KEY_SPEED, value.coerceIn(0.5f, 2.0f)).apply()
    }

    fun savedPitch(context: Context): Float =
        prefs(context).getFloat(KEY_PITCH, 1.0f)

    fun setSavedPitch(context: Context, value: Float) {
        prefs(context).edit().putFloat(KEY_PITCH, value.coerceIn(0.5f, 2.0f)).apply()
    }

    /** Volume boost in dB, 0..12 (approx). */
    fun volumeBoostDb(context: Context): Int =
        prefs(context).getInt(KEY_VOLUME_BOOST_DB, 0)

    fun setVolumeBoostDb(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_VOLUME_BOOST_DB, value.coerceIn(0, 12)).apply()
    }

    fun silenceSkipEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SILENCE_SKIP, false)

    fun setSilenceSkipEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_SILENCE_SKIP, value).apply()
    }

    // ---- Rewind-on-resume ----
    fun rewindOnResumeMs(context: Context): Long =
        prefs(context).getLong(KEY_REWIND_ON_RESUME_MS, 8_000L)

    fun setRewindOnResumeMs(context: Context, value: Long) {
        prefs(context).edit().putLong(KEY_REWIND_ON_RESUME_MS, value.coerceIn(0L, 60_000L)).apply()
    }

    fun themeMode(context: Context, mode: AppMode): String {
        val p = prefs(context)
        val key = keyForMode(KEY_THEME_MODE, mode)
        // Back-compat: if the mode-specific key hasn't been set yet, fall back to old global.
        return if (p.contains(key)) (p.getString(key, "dark") ?: "dark")
        else (p.getString(KEY_THEME_MODE, "dark") ?: "dark")
    }

    fun setThemeMode(context: Context, mode: AppMode, value: String) {
        val v = if (value == "system") "system" else "dark"
        prefs(context).edit().putString(keyForMode(KEY_THEME_MODE, mode), v).apply()
    }

    // Convenience: operate on the currently-selected mode.
    fun themeMode(context: Context): String = themeMode(context, appMode(context))
    fun setThemeMode(context: Context, value: String) = setThemeMode(context, appMode(context), value)

    // ---- Dynamic mosaic background ----
    fun mosaicEnabled(context: Context, mode: AppMode): Boolean {
        val p = prefs(context)
        val key = keyForMode(KEY_MOSAIC_ENABLED, mode)
        // Back-compat: if the mode-specific key hasn't been set yet, fall back to old global.
        return if (p.contains(key)) p.getBoolean(key, true) else p.getBoolean(KEY_MOSAIC_ENABLED, true)
    }

    fun setMosaicEnabled(context: Context, mode: AppMode, value: Boolean) {
        prefs(context).edit().putBoolean(keyForMode(KEY_MOSAIC_ENABLED, mode), value).apply()
    }

    fun mosaicEnabled(context: Context): Boolean = mosaicEnabled(context, appMode(context))
    fun setMosaicEnabled(context: Context, value: Boolean) = setMosaicEnabled(context, appMode(context), value)

    // ---- Customize UI ----
    fun uiCustomization(context: Context, mode: AppMode): UiCustomization {
        val p = prefs(context)

        fun b(key: String, def: Boolean): Boolean {
            val k = keyForMode(key, mode)
            return if (p.contains(k)) p.getBoolean(k, def) else p.getBoolean(key, def)
        }
        fun s(key: String, def: String?): String? {
            val k = keyForMode(key, mode)
            return if (p.contains(k)) p.getString(k, def) else p.getString(key, def)
        }
        fun i(key: String, def: Int): Int {
            val k = keyForMode(key, mode)
            return if (p.contains(k)) p.getInt(k, def) else p.getInt(key, def)
        }

        return UiCustomization(
            enabled = b(KEY_UI_ENABLED, false),
            backgroundMode = BackgroundMode.parse(s(KEY_UI_BG_MODE, BackgroundMode.MOSAIC.id)),
            backgroundColorArgb = i(KEY_UI_BG_COLOR, 0xCC0B0B0D.toInt()),
            backgroundImageUri = s(KEY_UI_BG_IMAGE_URI, null),

            textColorArgb = i(KEY_UI_TEXT_COLOR, 0xFFF2F2F5.toInt()),
            buttonColorArgb = i(KEY_UI_BUTTON_COLOR, 0xFF7AA2FF.toInt()),

            bookmarkIconShape = BookmarkIconShape.parse(s(KEY_UI_BOOKMARK_ICON_SHAPE, BookmarkIconShape.ROUNDED.id)),

            progressStyle = ProgressStyle.parse(s(KEY_UI_PROGRESS_STYLE, ProgressStyle.RECT.id)),
            progressLayout = ProgressLayout.parse(s(KEY_UI_PROGRESS_LAYOUT, ProgressLayout.STACKED.id)),
            progressShape = ProgressShape.parse(s(KEY_UI_PROGRESS_SHAPE, ProgressShape.ROUNDED.id)),
            progressColorArgb = i(KEY_UI_PROGRESS_COLOR, 0xFF7AA2FF.toInt()),
        )
    }

    fun uiCustomization(context: Context): UiCustomization = uiCustomization(context, appMode(context))

    fun setUiCustomization(context: Context, mode: AppMode, cfg: UiCustomization) {
        val e = prefs(context).edit()
        e.putBoolean(keyForMode(KEY_UI_ENABLED, mode), cfg.enabled)
        e.putString(keyForMode(KEY_UI_BG_MODE, mode), cfg.backgroundMode.id)
        e.putInt(keyForMode(KEY_UI_BG_COLOR, mode), cfg.backgroundColorArgb)
        e.putString(keyForMode(KEY_UI_BG_IMAGE_URI, mode), cfg.backgroundImageUri)

        e.putInt(keyForMode(KEY_UI_TEXT_COLOR, mode), cfg.textColorArgb)
        e.putInt(keyForMode(KEY_UI_BUTTON_COLOR, mode), cfg.buttonColorArgb)

        e.putString(keyForMode(KEY_UI_BOOKMARK_ICON_SHAPE, mode), cfg.bookmarkIconShape.id)

        e.putString(keyForMode(KEY_UI_PROGRESS_STYLE, mode), cfg.progressStyle.id)
        e.putString(keyForMode(KEY_UI_PROGRESS_LAYOUT, mode), cfg.progressLayout.id)
        e.putString(keyForMode(KEY_UI_PROGRESS_SHAPE, mode), cfg.progressShape.id)
        e.putInt(keyForMode(KEY_UI_PROGRESS_COLOR, mode), cfg.progressColorArgb)
        e.apply()
    }

    fun setUiCustomization(context: Context, cfg: UiCustomization) =
        setUiCustomization(context, appMode(context), cfg)

    fun clearUiCustomization(context: Context, mode: AppMode) {
        prefs(context).edit()
            .remove(keyForMode(KEY_UI_ENABLED, mode))
            .remove(keyForMode(KEY_UI_BG_MODE, mode))
            .remove(keyForMode(KEY_UI_BG_COLOR, mode))
            .remove(keyForMode(KEY_UI_BG_IMAGE_URI, mode))
            .remove(keyForMode(KEY_UI_TEXT_COLOR, mode))
            .remove(keyForMode(KEY_UI_BUTTON_COLOR, mode))
            .remove(keyForMode(KEY_UI_BOOKMARK_ICON_SHAPE, mode))
            .remove(keyForMode(KEY_UI_PROGRESS_STYLE, mode))
            .remove(keyForMode(KEY_UI_PROGRESS_LAYOUT, mode))
            .remove(keyForMode(KEY_UI_PROGRESS_SHAPE, mode))
            .remove(keyForMode(KEY_UI_PROGRESS_COLOR, mode))
            .apply()
    }

    fun clearUiCustomization(context: Context) = clearUiCustomization(context, appMode(context))

    // ---- Favorites ----
    private fun parseCsv(csv: String?): MutableSet<String> {
        val out = linkedSetOf<String>()
        (csv ?: "")
            .split("|")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .forEach { out.add(it) }
        return out
    }

    private fun writeCsv(set: Set<String>): String = set.joinToString("|")

    fun isFavorite(context: Context, bookId: String): Boolean =
        UserDataStore.hasState(context, UserDataStore.KIND_FAVORITE, bookId)

    fun toggleFavorite(context: Context, bookId: String): Boolean =
        UserDataStore.toggleState(context, UserDataStore.KIND_FAVORITE, bookId)

    fun favoriteIds(context: Context): List<String> =
        UserDataStore.stateIds(context, UserDataStore.KIND_FAVORITE)

    // ---- Hidden ----
    fun isHidden(context: Context, bookId: String): Boolean =
        UserDataStore.hasState(context, UserDataStore.KIND_HIDDEN, bookId)

    fun toggleHidden(context: Context, bookId: String): Boolean =
        UserDataStore.toggleState(context, UserDataStore.KIND_HIDDEN, bookId)

    fun hiddenIds(context: Context): List<String> =
        UserDataStore.stateIds(context, UserDataStore.KIND_HIDDEN)

    // ---- Finished ----
    fun isFinished(context: Context, bookId: String): Boolean =
        UserDataStore.hasState(context, UserDataStore.KIND_FINISHED, bookId)

    fun markFinished(context: Context, bookId: String, finished: Boolean) {
        UserDataStore.setState(context, UserDataStore.KIND_FINISHED, bookId, finished)
    }

    fun finishedIds(context: Context): List<String> =
        UserDataStore.stateIds(context, UserDataStore.KIND_FINISHED)

    // ---- Queue (JSON) ----
    fun queueJson(context: Context): String = prefs(context).getString(KEY_QUEUE_JSON, "") ?: ""
    fun setQueueJson(context: Context, json: String) { prefs(context).edit().putString(KEY_QUEUE_JSON, json).apply() }

    // ---- Collections (JSON) ----
    fun collectionsJson(context: Context): String = prefs(context).getString(KEY_COLLECTIONS_JSON, "") ?: ""
    fun setCollectionsJson(context: Context, json: String) { prefs(context).edit().putString(KEY_COLLECTIONS_JSON, json).apply() }

    // ---- Per-book overrides (JSON) ----
    fun perBookJson(context: Context): String = prefs(context).getString(KEY_PER_BOOK_JSON, "") ?: ""
    fun setPerBookJson(context: Context, json: String) { prefs(context).edit().putString(KEY_PER_BOOK_JSON, json).apply() }

    // ---- Bookmarks (JSON) ----
    fun bookmarksJson(context: Context): String = prefs(context).getString(KEY_BOOKMARKS_JSON, "") ?: ""
    fun setBookmarksJson(context: Context, json: String) { prefs(context).edit().putString(KEY_BOOKMARKS_JSON, json).apply() }

    // ---- Notes (JSON) ----
    fun notesJson(context: Context): String = prefs(context).getString(KEY_NOTES_JSON, "") ?: ""
    fun setNotesJson(context: Context, json: String) { prefs(context).edit().putString(KEY_NOTES_JSON, json).apply() }

    // ---- Recent searches ----
    private const val MAX_RECENT_SEARCHES = 12

    private fun parseRecentSearchList(value: String?): MutableList<String> {
        return (value ?: "")
            .split("|")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toMutableList()
    }

    private fun normalizeRecentSearchLabel(q: String): String {
        return q
            .replace("|", " ")
            .trim()
            .replace(Regex("\\s+"), " ")
            .take(120)
    }

    fun recentSearches(context: Context): List<String> =
        UserDataStore.recentSearches(context)

    fun pushRecentSearch(context: Context, q: String) {
        UserDataStore.pushRecentSearch(context, q)
    }

    fun clearRecentSearches(context: Context) {
        UserDataStore.clearRecentSearches(context)
    }

    // ---- Download behavior toggles ----
    enum class DownloadNetworkMode(val id: String, val label: String, val description: String) {
        WIFI_ONLY(
            id = "wifi_only",
            label = "Wi‑Fi only",
            description = "Queue downloads now, but only run them on Wi‑Fi or another unmetered network."
        ),
        WIFI_OR_CELLULAR(
            id = "wifi_or_cellular",
            label = "Wi‑Fi + cellular",
            description = "Run downloads on any connected network. This may use mobile data."
        );

        companion object {
            fun parse(raw: String?): DownloadNetworkMode =
                values().firstOrNull { it.id == raw } ?: WIFI_ONLY
        }
    }

    fun downloadNetworkMode(context: Context): DownloadNetworkMode {
        val p = prefs(context)
        return if (p.contains(KEY_DOWNLOAD_NETWORK_MODE)) {
            DownloadNetworkMode.parse(p.getString(KEY_DOWNLOAD_NETWORK_MODE, DownloadNetworkMode.WIFI_ONLY.id))
        } else {
            if (p.getBoolean(KEY_DOWNLOAD_WIFI_ONLY, true)) DownloadNetworkMode.WIFI_ONLY else DownloadNetworkMode.WIFI_OR_CELLULAR
        }
    }

    fun setDownloadNetworkMode(context: Context, mode: DownloadNetworkMode) {
        prefs(context).edit()
            .putString(KEY_DOWNLOAD_NETWORK_MODE, mode.id)
            .putBoolean(KEY_DOWNLOAD_WIFI_ONLY, mode == DownloadNetworkMode.WIFI_ONLY)
            .apply()
    }

    fun downloadWifiOnly(context: Context): Boolean = downloadNetworkMode(context) == DownloadNetworkMode.WIFI_ONLY
    fun setDownloadWifiOnly(context: Context, value: Boolean) {
        setDownloadNetworkMode(
            context = context,
            mode = if (value) DownloadNetworkMode.WIFI_ONLY else DownloadNetworkMode.WIFI_OR_CELLULAR
        )
    }

    fun cellularDownloadsAllowed(context: Context): Boolean = downloadNetworkMode(context) == DownloadNetworkMode.WIFI_OR_CELLULAR

    fun deleteAfterFinish(context: Context): Boolean = prefs(context).getBoolean(KEY_DELETE_AFTER_FINISH, false)
    fun setDeleteAfterFinish(context: Context, value: Boolean) { prefs(context).edit().putBoolean(KEY_DELETE_AFTER_FINISH, value).apply() }

    fun autoDownloadNext(context: Context): Boolean = prefs(context).getBoolean(KEY_AUTO_DOWNLOAD_NEXT, false)
    fun setAutoDownloadNext(context: Context, value: Boolean) { prefs(context).edit().putBoolean(KEY_AUTO_DOWNLOAD_NEXT, value).apply() }

    // ---- Diagnostics ----
    fun lastError(context: Context): String = prefs(context).getString(KEY_LAST_ERROR, "") ?: ""
    fun setLastError(context: Context, message: String) { prefs(context).edit().putString(KEY_LAST_ERROR, message.take(4000)).apply() }

    // Resume positions
    fun markOpened(context: Context, bookId: String) {
        UserDataStore.markOpened(context, bookId)
    }

    fun savePosition(context: Context, bookId: String, mediaIndex: Int, positionMs: Long) {
        UserDataStore.saveAudioPosition(context, bookId, mediaIndex, positionMs)
    }

    fun saveListenedPercent(context: Context, bookId: String, percent: Int) {
        UserDataStore.saveListenedPercent(context, bookId, percent)
    }

    fun listenedPercent(context: Context, bookId: String): Int? =
        UserDataStore.listenedPercent(context, bookId)

    fun loadPosition(context: Context, bookId: String): Pair<Int, Long> =
        UserDataStore.audioPosition(context, bookId)

    fun recentBookIds(context: Context, limit: Int = 10): List<String> =
        UserDataStore.recentAudioIds(context, limit)

}
