package theeclecticdomain.lvarchiveplayer.data.user

import android.content.Context

/**
 * User library facade.
 *
 * Backing storage is now Room (`user_data.db`) instead of JSON blobs in SharedPreferences.
 * The public synchronous API is intentionally preserved so the UI/playback code can be
 * migrated to repository + Flow screen by screen without a risky app-wide rewrite.
 */
object UserLibrary {

    data class QueueState(
        val ids: List<String> = emptyList(),
        val index: Int = 0
    )

    data class BookOverrides(
        val speed: Float? = null,
        val pitch: Float? = null,
        val silenceSkip: Boolean? = null,
        val volumeBoostDb: Int? = null
    )

    data class Bookmark(
        val id: String,
        val bookId: String,
        val positionMs: Long,
        val createdAtMs: Long,
        val chapterLabel: String? = null,
        val title: String? = null,
        val updatedAtMs: Long = createdAtMs
    ) {
        fun displayTitle(): String = title?.trim().takeIf { !it.isNullOrBlank() }
            ?: chapterLabel?.trim().takeIf { !it.isNullOrBlank() }
            ?: "Bookmark"
    }

    data class Note(
        val id: String,
        val bookId: String,
        val positionMs: Long,
        val title: String,
        val body: String,
        val createdAtMs: Long,
        val updatedAtMs: Long
    )

    // ---- Bookmarks ----
    fun listBookmarks(context: Context, bookId: String): List<Bookmark> =
        UserDataStore.listBookmarks(context, bookId)

    /** Adds a bookmark for the book at a whole-book position (ms). Returns true if added, false if deduped. */
    fun addBookmark(context: Context, bookId: String, positionMs: Long, chapterLabel: String? = null, title: String? = null): Boolean =
        UserDataStore.addBookmark(context, bookId, positionMs, chapterLabel, title)

    fun deleteBookmark(context: Context, bookId: String, bookmarkId: String) =
        UserDataStore.deleteBookmark(context, bookId, bookmarkId)

    fun saveBookmark(context: Context, bookmark: Bookmark): Bookmark =
        UserDataStore.saveBookmark(context, bookmark)

    // ---- Notes ----
    fun listNotes(context: Context, bookId: String): List<Note> =
        UserDataStore.listNotes(context, bookId)

    fun listAllNotes(context: Context): List<Note> =
        UserDataStore.listAllNotes(context)

    fun saveNote(context: Context, note: Note): Note =
        UserDataStore.saveNote(context, note)

    fun deleteNote(context: Context, bookId: String, noteId: String) =
        UserDataStore.deleteNote(context, bookId, noteId)

    // ---- Queue ----
    fun getQueue(context: Context): QueueState =
        UserDataStore.getQueue(context)

    fun setQueue(context: Context, state: QueueState) =
        UserDataStore.setQueue(context, state)

    fun enqueue(context: Context, bookId: String, playNext: Boolean = false) {
        val q = getQueue(context)
        val ids = q.ids.toMutableList()
        ids.remove(bookId)
        val idx = q.index.coerceIn(0, maxOf(0, ids.size))
        if (playNext && ids.isNotEmpty()) {
            ids.add((idx + 1).coerceAtMost(ids.size), bookId)
            setQueue(context, QueueState(ids, idx))
        } else {
            ids.add(bookId)
            setQueue(context, QueueState(ids, q.index.coerceIn(0, maxOf(0, ids.size - 1))))
        }
    }

    fun removeFromQueue(context: Context, bookId: String) {
        val q = getQueue(context)
        val ids = q.ids.toMutableList()
        val oldIndex = q.index
        val removedAt = ids.indexOf(bookId)
        if (removedAt >= 0) ids.removeAt(removedAt)
        val newIndex = when {
            ids.isEmpty() -> 0
            removedAt < 0 -> oldIndex.coerceIn(0, ids.size - 1)
            removedAt < oldIndex -> (oldIndex - 1).coerceIn(0, ids.size - 1)
            oldIndex >= ids.size -> ids.size - 1
            else -> oldIndex.coerceIn(0, ids.size - 1)
        }
        setQueue(context, QueueState(ids, newIndex))
    }

    fun advanceQueue(context: Context): String? {
        val q = getQueue(context)
        if (q.ids.isEmpty()) return null
        val nextIdx = (q.index + 1).coerceAtMost(q.ids.size - 1)
        setQueue(context, q.copy(index = nextIdx))
        return q.ids.getOrNull(nextIdx)
    }

    // ---- Collections ----
    fun listCollections(context: Context): List<String> =
        UserDataStore.listCollections(context)

    fun collectionIds(context: Context, name: String): List<String> =
        UserDataStore.collectionIds(context, name)

    fun createCollection(context: Context, name: String) =
        UserDataStore.createCollection(context, name)

    fun deleteCollection(context: Context, name: String) =
        UserDataStore.deleteCollection(context, name)

    fun renameCollection(context: Context, oldName: String, newName: String): Boolean =
        UserDataStore.renameCollection(context, oldName, newName)

    fun removeFromCollection(context: Context, name: String, bookId: String) =
        UserDataStore.removeFromCollection(context, name, bookId)

    fun toggleInCollection(context: Context, name: String, bookId: String): Boolean =
        UserDataStore.toggleInCollection(context, name, bookId)

    // ---- Per-book overrides ----
    fun getOverrides(context: Context, bookId: String): BookOverrides =
        UserDataStore.getOverrides(context, bookId)

    fun setOverrides(context: Context, bookId: String, overrides: BookOverrides) =
        UserDataStore.setOverrides(context, bookId, overrides)
}
