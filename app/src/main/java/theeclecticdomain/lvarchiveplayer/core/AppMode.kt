package theeclecticdomain.lvarchiveplayer.core

/**
 * Top-level mode switch: Audiobooks vs Books.
 * Stored in prefs as "audiobooks" or "books".
 */
enum class AppMode {
    AUDIOBOOKS,
    BOOKS;

    companion object {
        fun parse(raw: String?): AppMode {
            return when (raw?.lowercase()?.trim()) {
                "books" -> BOOKS
                "audiobooks" -> AUDIOBOOKS
                "audio" -> AUDIOBOOKS
                "book" -> BOOKS
                else -> AUDIOBOOKS
            }
        }
    }
}
