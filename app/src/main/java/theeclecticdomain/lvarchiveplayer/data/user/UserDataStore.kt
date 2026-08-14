package theeclecticdomain.lvarchiveplayer.data.user

import android.content.Context
import android.os.Looper
import android.util.Log
import theeclecticdomain.lvarchiveplayer.local.LocalLibrary
import theeclecticdomain.lvarchiveplayer.reader.ReadingPosition
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

internal object UserDataStore {
    const val KIND_FAVORITE = "favorite"
    const val KIND_HIDDEN = "hidden"
    const val KIND_FINISHED = "finished"

    private const val MAX_RECENT_SEARCHES = 12

    private const val TAG = "UserDataStore"

    /**
     * Legacy blocking bridge for non-UI callers that have not been migrated to repository/
     * ViewModel suspend paths yet. Compose screens should call this only from Dispatchers.IO.
     */
    private fun <T> blockingWithDaoCompatibility(context: Context, block: suspend (UserDataDao) -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Log.w(TAG, "Blocking Room compatibility call reached the main thread. Move this call behind a ViewModel/repository IO path.")
        }
        return runBlocking(Dispatchers.IO) {
            val dao = UserDataDatabase.get(context.applicationContext).dao()
            UserDataMigration.ensureMigrated(context.applicationContext, dao)
            block(dao)
        }
    }

    fun hasState(context: Context, kind: String, workId: String): Boolean =
        blockingWithDaoCompatibility(context) { it.hasItemState(kind, workId) }

    fun toggleState(context: Context, kind: String, workId: String): Boolean =
        blockingWithDaoCompatibility(context) { dao ->
            val now = System.currentTimeMillis()
            val exists = dao.hasItemState(kind, workId)
            if (exists) {
                dao.deleteItemState(kind, workId)
                false
            } else {
                dao.upsertItemState(UserItemStateEntity(kind, workId, now))
                true
            }
        }

    fun setState(context: Context, kind: String, workId: String, enabled: Boolean) =
        blockingWithDaoCompatibility(context) { dao ->
            if (enabled) dao.upsertItemState(UserItemStateEntity(kind, workId, System.currentTimeMillis()))
            else dao.deleteItemState(kind, workId)
        }

    fun stateIds(context: Context, kind: String): List<String> =
        blockingWithDaoCompatibility(context) { it.itemStateIds(kind) }

    fun markOpened(context: Context, workId: String) =
        blockingWithDaoCompatibility(context) { dao ->
            val now = System.currentTimeMillis()
            val old = dao.audioProgress(workId)
            dao.upsertAudioProgress(
                old?.copy(lastOpenedMs = now)
                    ?: AudioProgressEntity(
                        workId = workId,
                        mediaIndex = 0,
                        positionMs = 0L,
                        listenedPercent = null,
                        lastPlayedMs = 0L,
                        lastOpenedMs = now,
                    )
            )
        }

    fun saveAudioPosition(context: Context, workId: String, mediaIndex: Int, positionMs: Long) =
        blockingWithDaoCompatibility(context) { dao ->
            val now = System.currentTimeMillis()
            val old = dao.audioProgress(workId)
            dao.upsertAudioProgress(
                old?.copy(
                    mediaIndex = mediaIndex.coerceAtLeast(0),
                    positionMs = positionMs.coerceAtLeast(0L),
                    lastPlayedMs = now,
                ) ?: AudioProgressEntity(
                    workId = workId,
                    mediaIndex = mediaIndex.coerceAtLeast(0),
                    positionMs = positionMs.coerceAtLeast(0L),
                    listenedPercent = null,
                    lastPlayedMs = now,
                    lastOpenedMs = 0L,
                )
            )
        }

    fun saveListenedPercent(context: Context, workId: String, percent: Int) =
        blockingWithDaoCompatibility(context) { dao ->
            val old = dao.audioProgress(workId)
            dao.upsertAudioProgress(
                old?.copy(listenedPercent = percent.coerceIn(0, 100))
                    ?: AudioProgressEntity(
                        workId = workId,
                        mediaIndex = 0,
                        positionMs = 0L,
                        listenedPercent = percent.coerceIn(0, 100),
                        lastPlayedMs = 0L,
                        lastOpenedMs = 0L,
                    )
            )
        }

    fun listenedPercent(context: Context, workId: String): Int? =
        blockingWithDaoCompatibility(context) { it.audioProgress(workId)?.listenedPercent?.coerceIn(0, 100) }

    fun audioPosition(context: Context, workId: String): Pair<Int, Long> =
        blockingWithDaoCompatibility(context) { dao ->
            val p = dao.audioProgress(workId)
            (p?.mediaIndex ?: 0) to (p?.positionMs ?: 0L)
        }

    fun recentAudioIds(context: Context, limit: Int): List<String> =
        blockingWithDaoCompatibility(context) { it.recentAudioIds(limit.coerceAtLeast(0)) }

    fun recentSearches(context: Context): List<String> =
        blockingWithDaoCompatibility(context) { it.recentSearchQueries(MAX_RECENT_SEARCHES) }

    fun pushRecentSearch(context: Context, query: String) {
        val normalizedLabel = normalizeRecentSearchLabel(query)
        if (normalizedLabel.isBlank()) return
        val key = normalizedLabel.lowercase(Locale.ROOT)
        blockingWithDaoCompatibility(context) { dao ->
            dao.upsertRecentSearch(RecentSearchEntity(key, normalizedLabel, System.currentTimeMillis()))
            val stale = dao.oldRecentSearchKeys(MAX_RECENT_SEARCHES)
            if (stale.isNotEmpty()) dao.deleteRecentSearches(stale)
        }
    }

    fun clearRecentSearches(context: Context) =
        blockingWithDaoCompatibility(context) { it.clearRecentSearches() }

    private fun normalizeRecentSearchLabel(q: String): String =
        q.replace("|", " ")
            .trim()
            .replace(Regex("\\s+"), " ")
            .take(120)

    // ---- Bookmark / note / queue / collection / overrides APIs ----

    fun listBookmarks(context: Context, bookId: String): List<UserLibrary.Bookmark> =
        blockingWithDaoCompatibility(context) { dao ->
            dao.bookmarksForBook(bookId).map {
                UserLibrary.Bookmark(
                    id = it.id,
                    bookId = it.bookId,
                    positionMs = it.positionMs,
                    createdAtMs = it.createdAtMs,
                    chapterLabel = it.chapterLabel,
                    title = it.title,
                    updatedAtMs = it.updatedAtMs,
                )
            }
        }

    fun addBookmark(context: Context, bookId: String, positionMs: Long, chapterLabel: String?, title: String?): Boolean =
        blockingWithDaoCompatibility(context) { dao ->
            val pos = positionMs.coerceAtLeast(0L)
            val existing = dao.bookmarkEntitiesForBook(bookId)
            if (existing.any { kotlin.math.abs(it.positionMs - pos) <= 1_000L }) return@blockingWithDaoCompatibility false
            val now = System.currentTimeMillis()
            dao.upsertBookmark(
                BookmarkEntity(
                    id = UUID.randomUUID().toString(),
                    bookId = bookId,
                    positionMs = pos,
                    createdAtMs = now,
                    updatedAtMs = now,
                    chapterLabel = chapterLabel?.trim()?.takeIf { it.isNotBlank() },
                    title = title?.trim()?.takeIf { it.isNotBlank() },
                )
            )
            true
        }

    fun deleteBookmark(context: Context, bookId: String, bookmarkId: String) =
        blockingWithDaoCompatibility(context) { it.deleteBookmark(bookId, bookmarkId.trim()) }

    fun saveBookmark(context: Context, bookmark: UserLibrary.Bookmark): UserLibrary.Bookmark =
        blockingWithDaoCompatibility(context) { dao ->
            val now = System.currentTimeMillis()
            val existing = dao.bookmarkEntitiesForBook(bookmark.bookId).firstOrNull { it.id == bookmark.id }
            val saved = bookmark.copy(
                createdAtMs = existing?.createdAtMs ?: bookmark.createdAtMs.takeIf { it > 0L } ?: now,
                updatedAtMs = now,
                title = bookmark.title?.trim()?.takeIf { it.isNotBlank() },
                chapterLabel = bookmark.chapterLabel?.trim()?.takeIf { it.isNotBlank() },
            )
            dao.upsertBookmark(
                BookmarkEntity(
                    id = saved.id,
                    bookId = saved.bookId,
                    positionMs = saved.positionMs.coerceAtLeast(0L),
                    createdAtMs = saved.createdAtMs,
                    updatedAtMs = saved.updatedAtMs,
                    chapterLabel = saved.chapterLabel,
                    title = saved.title,
                )
            )
            saved
        }

    fun listNotes(context: Context, bookId: String): List<UserLibrary.Note> =
        blockingWithDaoCompatibility(context) { dao ->
            dao.notesForBook(bookId).map {
                UserLibrary.Note(
                    id = it.id,
                    bookId = it.bookId,
                    positionMs = it.positionMs,
                    title = it.title,
                    body = it.body,
                    createdAtMs = it.createdAtMs,
                    updatedAtMs = it.updatedAtMs,
                )
            }
        }

    fun listAllNotes(context: Context): List<UserLibrary.Note> =
        blockingWithDaoCompatibility(context) { dao ->
            dao.allNotes().map {
                UserLibrary.Note(
                    id = it.id,
                    bookId = it.bookId,
                    positionMs = it.positionMs,
                    title = it.title,
                    body = it.body,
                    createdAtMs = it.createdAtMs,
                    updatedAtMs = it.updatedAtMs,
                )
            }
        }

    fun saveNote(context: Context, note: UserLibrary.Note): UserLibrary.Note =
        blockingWithDaoCompatibility(context) { dao ->
            val now = System.currentTimeMillis()
            val existing = dao.notesForBook(note.bookId).firstOrNull { it.id == note.id }
            val saved = note.copy(
                createdAtMs = existing?.createdAtMs ?: note.createdAtMs.takeIf { it > 0L } ?: now,
                updatedAtMs = now,
            )
            dao.upsertNote(
                NoteEntity(
                    id = saved.id,
                    bookId = saved.bookId,
                    positionMs = saved.positionMs.coerceAtLeast(0L),
                    title = saved.title,
                    body = saved.body,
                    createdAtMs = saved.createdAtMs,
                    updatedAtMs = saved.updatedAtMs,
                )
            )
            saved
        }

    fun deleteNote(context: Context, bookId: String, noteId: String) =
        blockingWithDaoCompatibility(context) { it.deleteNote(bookId, noteId.trim()) }

    fun getQueue(context: Context): UserLibrary.QueueState =
        blockingWithDaoCompatibility(context) { dao ->
            val ids = dao.queueIds()
            val index = (dao.queueIndex() ?: 0).coerceIn(0, maxOf(0, ids.size - 1))
            UserLibrary.QueueState(ids = ids, index = index)
        }

    fun setQueue(context: Context, state: UserLibrary.QueueState) =
        blockingWithDaoCompatibility(context) { dao ->
            dao.clearQueueItems()
            val ids = state.ids.distinct().filter { it.isNotBlank() }
            if (ids.isNotEmpty()) {
                dao.insertQueueItems(ids.mapIndexed { index, id -> QueueItemEntity(id, index) })
            }
            dao.upsertQueueMeta(QueueMetaEntity(selectedIndex = state.index.coerceIn(0, maxOf(0, ids.size - 1))))
        }

    fun listCollections(context: Context): List<String> =
        blockingWithDaoCompatibility(context) { dao ->
            (dao.collectionNames() + dao.emptyCollectionNames())
                .distinct()
                .sortedBy { it.lowercase(Locale.ROOT) }
        }

    fun collectionIds(context: Context, name: String): List<String> =
        blockingWithDaoCompatibility(context) { it.collectionIds(name) }

    fun createCollection(context: Context, name: String) =
        blockingWithDaoCompatibility(context) { dao ->
            val n = name.trim()
            if (n.isNotBlank() && dao.collectionIds(n).isEmpty()) {
                // Empty collections are represented in metadata so they survive until first item.
                dao.upsertMeta(UserMetaEntity("collection_empty_$n", "true"))
            }
        }

    fun deleteCollection(context: Context, name: String) =
        blockingWithDaoCompatibility(context) { dao ->
            dao.deleteCollection(name)
            dao.deleteMeta("collection_empty_${name.trim()}")
        }

    fun renameCollection(context: Context, oldName: String, newName: String): Boolean =
        blockingWithDaoCompatibility(context) { dao ->
            val old = oldName.trim()
            val new = newName.trim()
            if (old.isBlank() || new.isBlank()) return@blockingWithDaoCompatibility false
            if (old == new) return@blockingWithDaoCompatibility true

            val oldItems = dao.collectionItems(old)
            val oldWasEmpty = dao.metaValue("collection_empty_$old") != null
            if (oldItems.isEmpty() && !oldWasEmpty) return@blockingWithDaoCompatibility false

            oldItems.forEach { item ->
                dao.upsertCollectionItem(item.copy(name = new))
            }
            dao.deleteCollection(old)
            dao.deleteMeta("collection_empty_$old")

            if (oldItems.isEmpty()) {
                // Preserve a renamed empty collection unless the destination already has items.
                if (dao.collectionIds(new).isEmpty()) dao.upsertMeta(UserMetaEntity("collection_empty_$new", "true"))
            } else {
                // A collection with items must not also be listed as an empty collection.
                dao.deleteMeta("collection_empty_$new")
            }
            true
        }

    fun removeFromCollection(context: Context, name: String, bookId: String) =
        blockingWithDaoCompatibility(context) { dao ->
            val n = name.trim()
            if (n.isBlank() || bookId.isBlank()) return@blockingWithDaoCompatibility
            val before = dao.collectionIds(n)
            val existed = before.isNotEmpty() || dao.metaValue("collection_empty_$n") != null
            dao.deleteCollectionItem(n, bookId)
            if (existed && dao.collectionIds(n).isEmpty()) dao.upsertMeta(UserMetaEntity("collection_empty_$n", "true"))
        }

    fun toggleInCollection(context: Context, name: String, bookId: String): Boolean =
        blockingWithDaoCompatibility(context) { dao ->
            val n = name.trim()
            if (n.isBlank() || bookId.isBlank()) return@blockingWithDaoCompatibility false
            val exists = dao.hasCollectionItem(n, bookId)
            if (exists) {
                dao.deleteCollectionItem(n, bookId)
                if (dao.collectionIds(n).isEmpty()) dao.upsertMeta(UserMetaEntity("collection_empty_$n", "true"))
                false
            } else {
                dao.deleteMeta("collection_empty_$n")
                dao.upsertCollectionItem(CollectionItemEntity(n, bookId, System.currentTimeMillis()))
                true
            }
        }

    fun getOverrides(context: Context, bookId: String): UserLibrary.BookOverrides =
        blockingWithDaoCompatibility(context) { dao ->
            dao.bookOverride(bookId)?.let {
                UserLibrary.BookOverrides(
                    speed = it.speed,
                    pitch = it.pitch,
                    silenceSkip = it.silenceSkip,
                    volumeBoostDb = it.volumeBoostDb,
                )
            } ?: UserLibrary.BookOverrides()
        }

    fun setOverrides(context: Context, bookId: String, overrides: UserLibrary.BookOverrides) =
        blockingWithDaoCompatibility(context) { dao ->
            dao.upsertBookOverride(
                BookOverrideEntity(
                    bookId = bookId,
                    speed = overrides.speed,
                    pitch = overrides.pitch,
                    silenceSkip = overrides.silenceSkip,
                    volumeBoostDb = overrides.volumeBoostDb,
                )
            )
        }

    fun saveEbookScroll(context: Context, bookId: String, scroll: Int) =
        blockingWithDaoCompatibility(context) { dao ->
            val now = System.currentTimeMillis()
            val old = dao.ebookProgress(bookId)
            dao.upsertEbookProgress(
                old?.copy(scroll = scroll.coerceAtLeast(0), lastReadAtMs = now)
                    ?: EbookProgressEntity(
                        bookId = bookId,
                        scroll = scroll.coerceAtLeast(0),
                        chapterIndex = null,
                        charOffsetInChapter = null,
                        percentInChapter = null,
                        lastReadAtMs = now,
                    )
            )
        }

    fun ebookScroll(context: Context, bookId: String): Int =
        blockingWithDaoCompatibility(context) { it.ebookProgress(bookId)?.scroll ?: 0 }

    fun saveReadingPosition(context: Context, position: ReadingPosition) =
        blockingWithDaoCompatibility(context) { dao ->
            val now = System.currentTimeMillis()
            val old = dao.ebookProgress(position.bookTextId)
            dao.upsertEbookProgress(
                old?.copy(
                    chapterIndex = position.chapterIndex.coerceAtLeast(0),
                    charOffsetInChapter = position.charOffsetInChapter.coerceAtLeast(0),
                    percentInChapter = position.percentInChapter.coerceIn(0f, 1f),
                    lastReadAtMs = now,
                ) ?: EbookProgressEntity(
                    bookId = position.bookTextId,
                    scroll = 0,
                    chapterIndex = position.chapterIndex.coerceAtLeast(0),
                    charOffsetInChapter = position.charOffsetInChapter.coerceAtLeast(0),
                    percentInChapter = position.percentInChapter.coerceIn(0f, 1f),
                    lastReadAtMs = now,
                )
            )
        }

    fun readingPosition(context: Context, bookId: String): ReadingPosition? =
        blockingWithDaoCompatibility(context) { dao ->
            val p = dao.ebookProgress(bookId) ?: return@blockingWithDaoCompatibility null
            if (p.chapterIndex == null && p.charOffsetInChapter == null && p.percentInChapter == null) return@blockingWithDaoCompatibility null
            ReadingPosition(
                bookTextId = bookId,
                chapterIndex = p.chapterIndex?.coerceAtLeast(0) ?: 0,
                charOffsetInChapter = p.charOffsetInChapter?.coerceAtLeast(0) ?: 0,
                percentInChapter = p.percentInChapter?.coerceIn(0f, 1f) ?: 0f,
            )
        }

    fun recentEbookIds(context: Context, limit: Int): List<String> =
        blockingWithDaoCompatibility(context) { it.recentEbookIds(limit.coerceAtLeast(0)) }

    fun markEbookRecent(context: Context, bookId: String) =
        blockingWithDaoCompatibility(context) { dao ->
            val now = System.currentTimeMillis()
            val old = dao.ebookProgress(bookId)
            dao.upsertEbookProgress(
                old?.copy(lastReadAtMs = now)
                    ?: EbookProgressEntity(bookId, 0, null, null, null, now)
            )
        }

    fun saveReadiumProgression(context: Context, bookId: String, progression: Float) =
        blockingWithDaoCompatibility(context) { dao ->
            val now = System.currentTimeMillis()
            val old = dao.readiumProgress(bookId)
            dao.upsertReadiumProgress(
                old?.copy(progression = progression.coerceIn(0f, 1f), updatedAtMs = now)
                    ?: ReadiumProgressEntity(bookId, progression.coerceIn(0f, 1f), null, now)
            )
        }

    fun readiumProgression(context: Context, bookId: String): Float? =
        blockingWithDaoCompatibility(context) { it.readiumProgress(bookId)?.progression?.coerceIn(0f, 1f) }

    fun saveReadiumLocator(context: Context, bookId: String, locatorJson: String) =
        blockingWithDaoCompatibility(context) { dao ->
            val now = System.currentTimeMillis()
            val old = dao.readiumProgress(bookId)
            dao.upsertReadiumProgress(
                old?.copy(locatorJson = locatorJson, updatedAtMs = now)
                    ?: ReadiumProgressEntity(bookId, null, locatorJson, now)
            )
        }

    fun readiumLocatorJson(context: Context, bookId: String): String? =
        blockingWithDaoCompatibility(context) { it.readiumProgress(bookId)?.locatorJson?.trim()?.takeIf { raw -> raw.isNotBlank() } }

    fun clearReadiumLocator(context: Context, bookId: String) =
        blockingWithDaoCompatibility(context) { it.clearReadiumLocator(bookId, System.currentTimeMillis()) }

    fun clearReadiumProgression(context: Context, bookId: String) =
        blockingWithDaoCompatibility(context) { it.clearReadiumProgression(bookId, System.currentTimeMillis()) }

    fun saveTtsProgress(context: Context, bookId: String, progress: Float) =
        blockingWithDaoCompatibility(context) { dao ->
            dao.upsertTtsProgress(TtsProgressEntity(bookId, progress.coerceIn(0f, 1f), System.currentTimeMillis()))
        }

    fun ttsProgress(context: Context, bookId: String): Float? =
        blockingWithDaoCompatibility(context) { it.ttsProgress(bookId)?.progress?.coerceIn(0f, 1f) }

    fun loadLocalItems(context: Context): List<LocalLibrary.Item> =
        blockingWithDaoCompatibility(context) { dao ->
            dao.localItems().map { entity ->
                val legacyUris = dao.localUrisForRole(entity.id, "legacy").map { it.uri }
                val audioUris = dao.localUrisForRole(entity.id, "audio").map { it.uri }
                LocalLibrary.Item(
                    id = entity.id,
                    title = entity.title,
                    uri = entity.uri,
                    uris = legacyUris,
                    coverUri = entity.coverUri,
                    ext = entity.ext,
                    addedAt = entity.addedAt,
                    kind = runCatching { LocalLibrary.ContentType.valueOf(entity.kind) }.getOrDefault(LocalLibrary.ContentType.AUDIOBOOK),
                    bookUri = entity.bookUri,
                    audioUris = audioUris,
                )
            }
        }

    fun saveLocalItems(context: Context, items: List<LocalLibrary.Item>) =
        blockingWithDaoCompatibility(context) { dao ->
            dao.clearLocalUris()
            dao.clearLocalItems()
            dao.upsertLocalItems(
                items.map {
                    LocalItemEntity(
                        id = it.id,
                        title = it.title,
                        uri = it.uri,
                        coverUri = it.coverUri,
                        ext = it.ext,
                        addedAt = it.addedAt,
                        kind = it.kind.name,
                        bookUri = it.bookUri,
                    )
                }
            )
            val uris = buildList {
                items.forEach { item ->
                    item.uris.forEachIndexed { index, uri -> add(LocalItemUriEntity(item.id, "legacy", index, uri)) }
                    item.resolvedAudioUris().forEachIndexed { index, uri -> add(LocalItemUriEntity(item.id, "audio", index, uri)) }
                }
            }
            if (uris.isNotEmpty()) dao.upsertLocalUris(uris)
        }

    fun deleteLocalItem(context: Context, id: String) =
        blockingWithDaoCompatibility(context) { dao ->
            dao.deleteLocalUris(id)
            dao.deleteLocalItem(id)
        }

    // ---- Backup/restore ----

    fun exportJson(context: Context): JSONObject =
        blockingWithDaoCompatibility(context) { dao ->
            JSONObject().apply {
                put("item_states", JSONArray().apply {
                    dao.allItemStates().forEach { e ->
                        put(JSONObject().put("kind", e.kind).put("work_id", e.workId).put("updated_at_ms", e.updatedAtMs))
                    }
                })
                put("audio_progress", JSONArray().apply {
                    dao.allAudioProgress().forEach { e ->
                        put(JSONObject()
                            .put("work_id", e.workId)
                            .put("media_index", e.mediaIndex)
                            .put("position_ms", e.positionMs)
                            .put("listened_percent", e.listenedPercent ?: JSONObject.NULL)
                            .put("last_played_ms", e.lastPlayedMs)
                            .put("last_opened_ms", e.lastOpenedMs))
                    }
                })
                put("recent_searches", JSONArray().apply {
                    dao.allRecentSearches().forEach { e ->
                        put(JSONObject().put("normalized_query", e.normalizedQuery).put("query", e.query).put("updated_at_ms", e.updatedAtMs))
                    }
                })
                put("bookmarks", JSONArray().apply {
                    dao.allBookmarks().forEach { e ->
                        put(JSONObject()
                            .put("id", e.id).put("book_id", e.bookId).put("position_ms", e.positionMs)
                            .put("created_at_ms", e.createdAtMs).put("updated_at_ms", e.updatedAtMs)
                            .put("chapter_label", e.chapterLabel ?: JSONObject.NULL).put("title", e.title ?: JSONObject.NULL))
                    }
                })
                put("notes", JSONArray().apply {
                    dao.allNotes().forEach { e ->
                        put(JSONObject()
                            .put("id", e.id).put("book_id", e.bookId).put("position_ms", e.positionMs)
                            .put("title", e.title).put("body", e.body)
                            .put("created_at_ms", e.createdAtMs).put("updated_at_ms", e.updatedAtMs))
                    }
                })
                put("queue", JSONObject().apply {
                    put("index", dao.queueIndex() ?: 0)
                    put("ids", JSONArray().apply { dao.queueIds().forEach { put(it) } })
                })
                put("collections", JSONArray().apply {
                    dao.allCollections().forEach { e ->
                        put(JSONObject().put("name", e.name).put("work_id", e.workId).put("added_at_ms", e.addedAtMs))
                    }
                })
                put("book_overrides", JSONArray().apply {
                    dao.allBookOverrides().forEach { e ->
                        put(JSONObject()
                            .put("book_id", e.bookId)
                            .put("speed", e.speed ?: JSONObject.NULL)
                            .put("pitch", e.pitch ?: JSONObject.NULL)
                            .put("silence_skip", e.silenceSkip ?: JSONObject.NULL)
                            .put("volume_boost_db", e.volumeBoostDb ?: JSONObject.NULL))
                    }
                })
                put("ebook_progress", JSONArray().apply {
                    dao.allEbookProgress().forEach { e ->
                        put(JSONObject()
                            .put("book_id", e.bookId).put("scroll", e.scroll)
                            .put("chapter_index", e.chapterIndex ?: JSONObject.NULL)
                            .put("char_offset", e.charOffsetInChapter ?: JSONObject.NULL)
                            .put("percent", e.percentInChapter ?: JSONObject.NULL)
                            .put("last_read_at_ms", e.lastReadAtMs))
                    }
                })
                put("readium_progress", JSONArray().apply {
                    dao.allReadiumProgress().forEach { e ->
                        put(JSONObject()
                            .put("book_id", e.bookId)
                            .put("progression", e.progression ?: JSONObject.NULL)
                            .put("locator_json", e.locatorJson ?: JSONObject.NULL)
                            .put("updated_at_ms", e.updatedAtMs))
                    }
                })
                put("tts_progress", JSONArray().apply {
                    dao.allTtsProgress().forEach { e ->
                        put(JSONObject().put("book_id", e.bookId).put("progress", e.progress).put("updated_at_ms", e.updatedAtMs))
                    }
                })
                put("local_items", JSONArray().apply {
                    dao.localItems().forEach { e ->
                        put(JSONObject()
                            .put("id", e.id).put("title", e.title).put("uri", e.uri)
                            .put("cover_uri", e.coverUri ?: JSONObject.NULL)
                            .put("ext", e.ext).put("added_at", e.addedAt).put("kind", e.kind)
                            .put("book_uri", e.bookUri ?: JSONObject.NULL))
                    }
                })
                put("local_item_uris", JSONArray().apply {
                    dao.localUris().forEach { e ->
                        put(JSONObject().put("item_id", e.itemId).put("role", e.role).put("position", e.position).put("uri", e.uri))
                    }
                })
            }
        }

    fun restoreJson(context: Context, root: JSONObject) =
        blockingWithDaoCompatibility(context) { dao ->
            dao.clearItemStates()
            dao.clearAudioProgress()
            dao.clearRecentSearches()
            dao.clearBookmarks()
            dao.clearNotes()
            dao.clearQueueItems()
            dao.clearQueueMeta()
            dao.clearCollections()
            dao.clearBookOverrides()
            dao.clearEbookProgress()
            dao.clearReadiumProgress()
            dao.clearTtsProgress()
            dao.clearLocalUris()
            dao.clearLocalItems()

            val itemStates = root.optJSONArray("item_states") ?: JSONArray()
            for (i in 0 until itemStates.length()) {
                val o = itemStates.optJSONObject(i) ?: continue
                dao.upsertItemState(UserItemStateEntity(o.optString("kind"), o.optString("work_id"), o.optLong("updated_at_ms")))
            }

            val audio = root.optJSONArray("audio_progress") ?: JSONArray()
            for (i in 0 until audio.length()) {
                val o = audio.optJSONObject(i) ?: continue
                dao.upsertAudioProgress(AudioProgressEntity(
                    workId = o.optString("work_id"),
                    mediaIndex = o.optInt("media_index"),
                    positionMs = o.optLong("position_ms"),
                    listenedPercent = if (o.isNull("listened_percent")) null else o.optInt("listened_percent"),
                    lastPlayedMs = o.optLong("last_played_ms"),
                    lastOpenedMs = o.optLong("last_opened_ms"),
                ))
            }

            val searches = root.optJSONArray("recent_searches") ?: JSONArray()
            for (i in 0 until searches.length()) {
                val o = searches.optJSONObject(i) ?: continue
                dao.upsertRecentSearch(RecentSearchEntity(o.optString("normalized_query"), o.optString("query"), o.optLong("updated_at_ms")))
            }

            val bookmarks = root.optJSONArray("bookmarks") ?: JSONArray()
            for (i in 0 until bookmarks.length()) {
                val o = bookmarks.optJSONObject(i) ?: continue
                dao.upsertBookmark(BookmarkEntity(
                    id = o.optString("id"),
                    bookId = o.optString("book_id"),
                    positionMs = o.optLong("position_ms"),
                    createdAtMs = o.optLong("created_at_ms"),
                    updatedAtMs = o.optLong("updated_at_ms"),
                    chapterLabel = o.optString("chapter_label", "").takeIf { it.isNotBlank() },
                    title = o.optString("title", "").takeIf { it.isNotBlank() },
                ))
            }

            val notes = root.optJSONArray("notes") ?: JSONArray()
            for (i in 0 until notes.length()) {
                val o = notes.optJSONObject(i) ?: continue
                dao.upsertNote(NoteEntity(
                    id = o.optString("id"),
                    bookId = o.optString("book_id"),
                    positionMs = o.optLong("position_ms"),
                    title = o.optString("title"),
                    body = o.optString("body"),
                    createdAtMs = o.optLong("created_at_ms"),
                    updatedAtMs = o.optLong("updated_at_ms"),
                ))
            }

            val queue = root.optJSONObject("queue") ?: JSONObject()
            val ids = queue.optJSONArray("ids") ?: JSONArray()
            val queueItems = (0 until ids.length()).mapNotNull { idx ->
                ids.optString(idx, "").takeIf { it.isNotBlank() }?.let { QueueItemEntity(it, idx) }
            }
            if (queueItems.isNotEmpty()) dao.insertQueueItems(queueItems)
            dao.upsertQueueMeta(QueueMetaEntity(selectedIndex = queue.optInt("index", 0)))

            val collections = root.optJSONArray("collections") ?: JSONArray()
            for (i in 0 until collections.length()) {
                val o = collections.optJSONObject(i) ?: continue
                dao.upsertCollectionItem(CollectionItemEntity(o.optString("name"), o.optString("work_id"), o.optLong("added_at_ms")))
            }

            val overrides = root.optJSONArray("book_overrides") ?: JSONArray()
            for (i in 0 until overrides.length()) {
                val o = overrides.optJSONObject(i) ?: continue
                dao.upsertBookOverride(BookOverrideEntity(
                    bookId = o.optString("book_id"),
                    speed = if (o.isNull("speed")) null else o.optDouble("speed").toFloat(),
                    pitch = if (o.isNull("pitch")) null else o.optDouble("pitch").toFloat(),
                    silenceSkip = if (o.isNull("silence_skip")) null else o.optBoolean("silence_skip"),
                    volumeBoostDb = if (o.isNull("volume_boost_db")) null else o.optInt("volume_boost_db"),
                ))
            }

            val ebooks = root.optJSONArray("ebook_progress") ?: JSONArray()
            for (i in 0 until ebooks.length()) {
                val o = ebooks.optJSONObject(i) ?: continue
                dao.upsertEbookProgress(EbookProgressEntity(
                    bookId = o.optString("book_id"),
                    scroll = o.optInt("scroll"),
                    chapterIndex = if (o.isNull("chapter_index")) null else o.optInt("chapter_index"),
                    charOffsetInChapter = if (o.isNull("char_offset")) null else o.optInt("char_offset"),
                    percentInChapter = if (o.isNull("percent")) null else o.optDouble("percent").toFloat(),
                    lastReadAtMs = o.optLong("last_read_at_ms"),
                ))
            }

            val readium = root.optJSONArray("readium_progress") ?: JSONArray()
            for (i in 0 until readium.length()) {
                val o = readium.optJSONObject(i) ?: continue
                dao.upsertReadiumProgress(ReadiumProgressEntity(
                    bookId = o.optString("book_id"),
                    progression = if (o.isNull("progression")) null else o.optDouble("progression").toFloat(),
                    locatorJson = o.optString("locator_json", "").takeIf { it.isNotBlank() },
                    updatedAtMs = o.optLong("updated_at_ms"),
                ))
            }

            val tts = root.optJSONArray("tts_progress") ?: JSONArray()
            for (i in 0 until tts.length()) {
                val o = tts.optJSONObject(i) ?: continue
                dao.upsertTtsProgress(TtsProgressEntity(o.optString("book_id"), o.optDouble("progress").toFloat(), o.optLong("updated_at_ms")))
            }

            val localItems = root.optJSONArray("local_items") ?: JSONArray()
            val localEntities = ArrayList<LocalItemEntity>(localItems.length())
            for (i in 0 until localItems.length()) {
                val o = localItems.optJSONObject(i) ?: continue
                localEntities += LocalItemEntity(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    uri = o.optString("uri"),
                    coverUri = o.optString("cover_uri", "").takeIf { it.isNotBlank() },
                    ext = o.optString("ext"),
                    addedAt = o.optLong("added_at"),
                    kind = o.optString("kind"),
                    bookUri = o.optString("book_uri", "").takeIf { it.isNotBlank() },
                )
            }
            if (localEntities.isNotEmpty()) dao.upsertLocalItems(localEntities)

            val localUris = root.optJSONArray("local_item_uris") ?: JSONArray()
            val uriEntities = ArrayList<LocalItemUriEntity>(localUris.length())
            for (i in 0 until localUris.length()) {
                val o = localUris.optJSONObject(i) ?: continue
                uriEntities += LocalItemUriEntity(
                    itemId = o.optString("item_id"),
                    role = o.optString("role"),
                    position = o.optInt("position"),
                    uri = o.optString("uri"),
                )
            }
            if (uriEntities.isNotEmpty()) dao.upsertLocalUris(uriEntities)

            dao.upsertMeta(UserMetaEntity(UserDataMigration.MIGRATION_KEY, "true"))
        }
}
