package theeclecticdomain.lvarchiveplayer.data.progress

import android.content.Context
import theeclecticdomain.lvarchiveplayer.data.user.UserDataStore
import org.json.JSONObject
import org.readium.r2.shared.publication.Locator

/**
 * EPUB progress + locator store for the Readium-based reader.
 * Backing storage is now Room.
 */
object ReadiumProgressStore {
    fun saveProgression(ctx: Context, bookId: String, progression: Float) {
        UserDataStore.saveReadiumProgression(ctx, bookId, progression)
        EbookProgressStore.markRecent(ctx, bookId)
    }

    fun loadProgression(ctx: Context, bookId: String): Float? =
        UserDataStore.readiumProgression(ctx, bookId)

    fun saveLocator(ctx: Context, bookId: String, locator: Locator) {
        UserDataStore.saveReadiumLocator(ctx, bookId, locator.toJSON().toString())
        EbookProgressStore.markRecent(ctx, bookId)
    }

    fun clearLocator(ctx: Context, bookId: String) {
        UserDataStore.clearReadiumLocator(ctx, bookId)
    }

    fun clearProgression(ctx: Context, bookId: String) {
        UserDataStore.clearReadiumProgression(ctx, bookId)
    }

    fun loadLocator(ctx: Context, bookId: String): Locator? {
        val raw = UserDataStore.readiumLocatorJson(ctx, bookId).orEmpty()
        if (raw.isBlank()) return null
        return runCatching {
            Locator.fromJSON(JSONObject(raw))
        }.getOrNull()
    }
}
