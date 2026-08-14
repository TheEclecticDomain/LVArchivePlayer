package theeclecticdomain.lvarchiveplayer.util

import android.content.Context
import java.io.File
import kotlin.math.roundToInt

/**
 * Audiobook cache rules:
 * - Files are stored under cacheDir/audiobooks.
 * - The cache uses a generous 20 GB cap and evicts oldest files first when necessary.
 * - Explicit downloads are managed separately and are not deleted simply because playback ends.
 */
object TempCachePolicy {
    private const val CACHE_DIR = "audiobooks"
    private const val MAX_CACHE_BYTES: Long = 20L * 1024L * 1024L * 1024L // 20 GB

    fun cacheRoot(context: Context): File {
        val dir = File(context.cacheDir, CACHE_DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun tempFileForPart(
        context: Context,
        bookId: String,
        partIndex: Int,
        ext: String,
        displayTitle: String? = null,
    ): File {
        val safeId = sanitizeForFilename(bookId).ifBlank { "book" }
        val safeTitle = sanitizeForFilename(displayTitle.orEmpty())
        val prefix = if (safeTitle.isNotBlank()) {
            "${safeTitle}__${safeId}"
        } else {
            safeId
        }
        val safeExt = sanitizeExtension(ext)
        val dir = cacheRoot(context)
        return File(dir, "${prefix}_p${partIndex.toString().padStart(3, '0')}.$safeExt")
    }

    fun totalCacheBytes(context: Context): Long {
        val dir = cacheRoot(context)
        return dir.walkTopDown().filter { it.isFile }.map { it.length() }.sum()
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> "${((bytes / gb) * 10).roundToInt() / 10.0} GB"
            bytes >= mb -> "${((bytes / mb) * 10).roundToInt() / 10.0} MB"
            bytes >= kb -> "${((bytes / kb) * 10).roundToInt() / 10.0} KB"
            else -> "$bytes B"
        }
    }

    fun evictIfNeeded(context: Context) {
        val cap = MAX_CACHE_BYTES
        val dir = cacheRoot(context)
        if (!dir.exists()) return

        var total = totalCacheBytes(context)
        if (total <= cap) return

        // LRU-ish: delete oldest files first (by lastModified)
        val files = dir.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() } ?: return
        for (f in files) {
            if (total <= cap) break
            val len = f.length()
            f.delete()
            total -= len
        }
    }

    fun deleteAllForBook(context: Context, bookId: String) {
        val safe = sanitizeForFilename(bookId).ifBlank { bookId.replace(Regex("[^a-zA-Z0-9_-]"), "_") }
        val dir = cacheRoot(context)
        dir.listFiles()?.forEach { f ->
            if (f.isFile && (
                    f.name.startsWith("${safe}_p") ||
                    f.name.contains("__${safe}_p")
                )
            ) {
                try { f.delete() } catch (_: Exception) {}
            }
        }
    }

    fun clearAll(context: Context) {
        val dir = cacheRoot(context)
        dir.listFiles()?.forEach { f ->
            try { if (f.isFile) f.delete() } catch (_: Exception) {}
        }
    }

    private fun sanitizeForFilename(value: String): String = value
        .trim()
        .replace(Regex("[\\\\/:*?\"<>|]+"), " ")
        .replace(Regex("\\s+"), "_")
        .replace(Regex("[^A-Za-z0-9._-]+"), "_")
        .trim('_', '.', '-')
        .take(90)

    private fun sanitizeExtension(value: String): String = value
        .lowercase()
        .replace(Regex("[^a-z0-9]"), "")
        .ifBlank { "bin" }
        .take(8)
}
