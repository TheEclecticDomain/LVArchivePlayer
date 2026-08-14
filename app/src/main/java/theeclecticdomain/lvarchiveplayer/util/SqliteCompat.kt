package theeclecticdomain.lvarchiveplayer.util

object SqliteCompat {
    @Volatile
    private var loaded = false
    private val lock = Any()

    fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            System.loadLibrary("sqliteX")
            loaded = true
        }
    }
}
