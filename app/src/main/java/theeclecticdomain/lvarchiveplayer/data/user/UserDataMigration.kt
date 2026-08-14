package theeclecticdomain.lvarchiveplayer.data.user

import android.content.Context
import theeclecticdomain.lvarchiveplayer.local.LocalLibrary
import java.io.File
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

internal object UserDataMigration {
    const val MIGRATION_KEY = "user_data_room_migrated_v1"

    private const val APP_PREFS = "lv_app_prefs"
    private const val EBOOK_PROGRESS_PREFS = "ebook_progress"
    private const val READIUM_PROGRESS_PREFS = "readium_reader_progress"
    private const val TTS_PROGRESS_PREFS = "tts_playback_state"
    private const val LOCAL_LIBRARY_FILE = "local_library.json"

    suspend fun ensureMigrated(context: Context, dao: UserDataDao) {
        if (dao.metaValue(MIGRATION_KEY) == "true") return

        val app = context.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()

        migrateCsvState(app.getString("favorites_csv", ""), UserDataStore.KIND_FAVORITE, now, dao)
        migrateCsvState(app.getString("hidden_csv", ""), UserDataStore.KIND_HIDDEN, now, dao)
        migrateCsvState(app.getString("finished_csv", ""), UserDataStore.KIND_FINISHED, now, dao)

        migrateAudioProgress(app.all, dao)
        migrateRecentSearches(app.getString("recent_searches", ""), dao)
        migrateBookmarks(app.getString("bookmarks_json", ""), dao)
        migrateNotes(app.getString("notes_json", ""), dao)
        migrateQueue(app.getString("queue_json", ""), dao)
        migrateCollections(app.getString("collections_json", ""), dao)
        migrateBookOverrides(app.getString("per_book_json", ""), dao)

        migrateEbookProgress(context.getSharedPreferences(EBOOK_PROGRESS_PREFS, Context.MODE_PRIVATE).all, dao)
        migrateReadiumProgress(context.getSharedPreferences(READIUM_PROGRESS_PREFS, Context.MODE_PRIVATE).all, dao)
        migrateTtsProgress(context.getSharedPreferences(TTS_PROGRESS_PREFS, Context.MODE_PRIVATE).getString("progress_json", null), dao)
        migrateLocalLibrary(File(context.filesDir, LOCAL_LIBRARY_FILE), dao)

        dao.upsertMeta(UserMetaEntity(MIGRATION_KEY, "true"))
    }

    private suspend fun migrateCsvState(raw: String?, kind: String, now: Long, dao: UserDataDao) {
        raw.orEmpty()
            .split("|")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .forEach { dao.upsertItemState(UserItemStateEntity(kind, it, now)) }
    }

    private suspend fun migrateAudioProgress(all: Map<String, *>, dao: UserDataDao) {
        val ids = linkedSetOf<String>()
        all.keys.forEach { key ->
            when {
                key.startsWith("pos_ms_") -> ids.add(key.removePrefix("pos_ms_"))
                key.startsWith("pos_idx_") -> ids.add(key.removePrefix("pos_idx_"))
                key.startsWith("last_played_ms_") -> ids.add(key.removePrefix("last_played_ms_"))
                key.startsWith("last_opened_ms_") -> ids.add(key.removePrefix("last_opened_ms_"))
                key.startsWith("progress_pct_") -> ids.add(key.removePrefix("progress_pct_"))
            }
        }

        ids.filter { it.isNotBlank() }.forEach { id ->
            val old = dao.audioProgress(id)
            dao.upsertAudioProgress(
                AudioProgressEntity(
                    workId = id,
                    mediaIndex = (all["pos_idx_$id"] as? Int) ?: old?.mediaIndex ?: 0,
                    positionMs = (all["pos_ms_$id"] as? Long) ?: old?.positionMs ?: 0L,
                    listenedPercent = (all["progress_pct_$id"] as? Int) ?: old?.listenedPercent,
                    lastPlayedMs = (all["last_played_ms_$id"] as? Long) ?: old?.lastPlayedMs ?: 0L,
                    lastOpenedMs = (all["last_opened_ms_$id"] as? Long) ?: old?.lastOpenedMs ?: 0L,
                )
            )
        }
    }

    private suspend fun migrateRecentSearches(raw: String?, dao: UserDataDao) {
        val items = raw.orEmpty().split("|").map { it.trim() }.filter { it.isNotBlank() }.takeLast(12)
        val baseTime = System.currentTimeMillis() - items.size
        items.forEachIndexed { index, query ->
            val display = query.replace("|", " ").trim().replace(Regex("\\s+"), " ").take(120)
            if (display.isNotBlank()) {
                dao.upsertRecentSearch(
                    RecentSearchEntity(
                        normalizedQuery = display.lowercase(Locale.ROOT),
                        query = display,
                        updatedAtMs = baseTime + index,
                    )
                )
            }
        }
    }

    private suspend fun migrateBookmarks(raw: String?, dao: UserDataDao) {
        val root = parseObj(raw)
        val books = root.optJSONObject("books") ?: return
        books.keys().asSequence().forEach { bookId ->
            val arr = books.optJSONArray(bookId) ?: return@forEach
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "").trim()
                val pos = o.optLong("pos", -1L)
                if (id.isBlank() || pos < 0L) continue
                val created = o.optLong("created", 0L)
                dao.upsertBookmark(
                    BookmarkEntity(
                        id = id,
                        bookId = bookId,
                        positionMs = pos,
                        createdAtMs = created,
                        updatedAtMs = o.optLong("updated", created),
                        chapterLabel = o.optString("chapter", "").takeIf { it.isNotBlank() },
                        title = o.optString("title", "").takeIf { it.isNotBlank() },
                    )
                )
            }
        }
    }

    private suspend fun migrateNotes(raw: String?, dao: UserDataDao) {
        val root = parseObj(raw)
        val books = root.optJSONObject("books") ?: return
        books.keys().asSequence().forEach { bookId ->
            val arr = books.optJSONArray(bookId) ?: return@forEach
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "").trim()
                val pos = o.optLong("pos", -1L)
                if (id.isBlank() || pos < 0L) continue
                val created = o.optLong("created", 0L)
                dao.upsertNote(
                    NoteEntity(
                        id = id,
                        bookId = bookId,
                        positionMs = pos,
                        title = o.optString("title", "").trim(),
                        body = o.optString("body", ""),
                        createdAtMs = created,
                        updatedAtMs = o.optLong("updated", created),
                    )
                )
            }
        }
    }

    private suspend fun migrateQueue(raw: String?, dao: UserDataDao) {
        val root = parseObj(raw)
        val arr = root.optJSONArray("ids") ?: JSONArray()
        val ids = (0 until arr.length()).mapNotNull { arr.optString(it, "").trim().takeIf { v -> v.isNotBlank() } }.distinct()
        if (ids.isNotEmpty()) dao.insertQueueItems(ids.mapIndexed { index, id -> QueueItemEntity(id, index) })
        dao.upsertQueueMeta(QueueMetaEntity(selectedIndex = root.optInt("index", 0).coerceIn(0, maxOf(0, ids.size - 1))))
    }

    private suspend fun migrateCollections(raw: String?, dao: UserDataDao) {
        val root = parseObj(raw)
        val collections = root.optJSONObject("collections") ?: return
        val now = System.currentTimeMillis()
        collections.keys().asSequence().forEach { name ->
            val arr = collections.optJSONArray(name) ?: JSONArray()
            if (arr.length() == 0) dao.upsertMeta(UserMetaEntity("collection_empty_$name", "true"))
            for (i in 0 until arr.length()) {
                val id = arr.optString(i, "").trim()
                if (id.isNotBlank()) dao.upsertCollectionItem(CollectionItemEntity(name, id, now + i))
            }
        }
    }

    private suspend fun migrateBookOverrides(raw: String?, dao: UserDataDao) {
        val root = parseObj(raw)
        val books = root.optJSONObject("books") ?: return
        books.keys().asSequence().forEach { bookId ->
            val o = books.optJSONObject(bookId) ?: return@forEach
            dao.upsertBookOverride(
                BookOverrideEntity(
                    bookId = bookId,
                    speed = if (o.has("speed")) o.optDouble("speed").toFloat() else null,
                    pitch = if (o.has("pitch")) o.optDouble("pitch").toFloat() else null,
                    silenceSkip = if (o.has("silence")) o.optBoolean("silence") else null,
                    volumeBoostDb = if (o.has("boost")) o.optInt("boost") else null,
                )
            )
        }
    }

    private suspend fun migrateEbookProgress(all: Map<String, *>, dao: UserDataDao) {
        val ids = linkedSetOf<String>()
        all.keys.forEach { key ->
            when {
                key.startsWith("scroll_") -> ids.add(key.removePrefix("scroll_"))
                key.startsWith("chapter_") -> ids.add(key.removePrefix("chapter_"))
                key.startsWith("char_") -> ids.add(key.removePrefix("char_"))
                key.startsWith("percent_") -> ids.add(key.removePrefix("percent_"))
            }
        }

        val recent = (all["recent_ids"] as? String).orEmpty().split("|").map { it.trim() }.filter { it.isNotBlank() }
        recent.forEach { ids.add(it) }
        val base = System.currentTimeMillis() - ids.size
        ids.filter { it.isNotBlank() }.forEachIndexed { index, id ->
            val old = dao.ebookProgress(id)
            dao.upsertEbookProgress(
                EbookProgressEntity(
                    bookId = id,
                    scroll = (all["scroll_$id"] as? Int) ?: old?.scroll ?: 0,
                    chapterIndex = (all["chapter_$id"] as? Int) ?: old?.chapterIndex,
                    charOffsetInChapter = (all["char_$id"] as? Int) ?: old?.charOffsetInChapter,
                    percentInChapter = (all["percent_$id"] as? Float) ?: old?.percentInChapter,
                    lastReadAtMs = base + index,
                )
            )
        }
    }

    private suspend fun migrateReadiumProgress(all: Map<String, *>, dao: UserDataDao) {
        val ids = linkedSetOf<String>()
        all.keys.forEach { key ->
            when {
                key.startsWith("progression_") -> ids.add(key.removePrefix("progression_"))
                key.startsWith("locator_") -> ids.add(key.removePrefix("locator_"))
            }
        }

        val now = System.currentTimeMillis()
        ids.filter { it.isNotBlank() }.forEach { id ->
            val old = dao.readiumProgress(id)
            dao.upsertReadiumProgress(
                ReadiumProgressEntity(
                    bookId = id,
                    progression = (all["progression_$id"] as? Float)?.coerceIn(0f, 1f) ?: old?.progression,
                    locatorJson = (all["locator_$id"] as? String)?.trim()?.takeIf { it.isNotBlank() } ?: old?.locatorJson,
                    updatedAtMs = now,
                )
            )
        }
    }

    private suspend fun migrateTtsProgress(raw: String?, dao: UserDataDao) {
        val root = parseObj(raw)
        val now = System.currentTimeMillis()
        root.keys().asSequence().forEach { bookId ->
            if (bookId.isNotBlank()) {
                dao.upsertTtsProgress(TtsProgressEntity(bookId, root.optDouble(bookId, 0.0).toFloat().coerceIn(0f, 1f), now))
            }
        }
    }

    private suspend fun migrateLocalLibrary(file: File, dao: UserDataDao) {
        if (!file.exists() || !file.isFile) return
        val arr = runCatching { JSONArray(file.readText(Charsets.UTF_8).trim()) }.getOrNull() ?: return
        val items = ArrayList<LocalItemEntity>(arr.length())
        val uris = ArrayList<LocalItemUriEntity>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val uri = o.optString("uri", "").trim()
            val title = o.optString("title", "").trim()
            val id = o.optString("id", "").trim().ifBlank { LocalLibrary.makeIdFromUri(uri) }
            if (uri.isBlank() || title.isBlank() || id.isBlank()) continue

            val legacyUris = o.optJSONArray("uris").toStringList()
            val audioUris = (o.optJSONArray("audioUris").toStringList().ifEmpty { legacyUris })
            val ext = o.optString("ext", "").trim().lowercase(Locale.US)
            val bookUri = o.optString("bookUri", "").trim().ifBlank { null }
            val kind = o.optString("kind", "").trim().ifBlank { LocalLibrary.ContentType.AUDIOBOOK.name }

            items += LocalItemEntity(
                id = id,
                title = title,
                uri = uri,
                coverUri = o.optString("coverUri", "").trim().ifBlank { null },
                ext = ext,
                addedAt = o.optLong("addedAt", 0L),
                kind = kind,
                bookUri = bookUri,
            )
            legacyUris.forEachIndexed { index, u -> uris += LocalItemUriEntity(id, "legacy", index, u) }
            audioUris.forEachIndexed { index, u -> uris += LocalItemUriEntity(id, "audio", index, u) }
        }
        if (items.isNotEmpty()) dao.upsertLocalItems(items)
        if (uris.isNotEmpty()) dao.upsertLocalUris(uris)
    }

    private fun parseObj(raw: String?): JSONObject =
        try {
            val value = raw.orEmpty().trim()
            if (value.isBlank()) JSONObject() else JSONObject(value)
        } catch (_: Throwable) {
            JSONObject()
        }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { optString(it, "").trim().takeIf { value -> value.isNotBlank() } }
    }
}
