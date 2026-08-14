package theeclecticdomain.lvarchiveplayer.playback.service

import android.content.Context
import java.io.File
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/**
 * Small on-disk cache for audiobook logical timelines.
 *
 * This avoids re-probing every MP3 chapter URL, or re-reading a local M4B duration hint,
 * each time the app process is restarted. The cache is deliberately JSON instead of a new
 * Room database because stable 28 does not currently ship Room dependencies and this data is
 * disposable/rebuildable.
 */
object TimelineCache {
    private const val SCHEMA_VERSION = 1
    const val KIND_MP3_CHAPTER_DURATIONS = "mp3_chapter_durations_v1"
    const val KIND_LOCAL_M4B_CHAPTERS = "local_m4b_chapters_v1"

    data class CachedTimeline(
        val titles: List<String>,
        val startsMs: List<Long>,
        val durationsMs: List<Long>,
        val totalDurationMs: Long,
        val generatedAtMs: Long
    ) {
        val itemCount: Int get() = durationsMs.size
        fun hasUsefulDurationData(): Boolean = totalDurationMs > 0L || durationsMs.any { it > 0L }
    }

    fun load(
        context: Context,
        bookId: String,
        sourceKind: String,
        sourceUrls: List<String>,
        expectedItemCount: Int
    ): CachedTimeline? {
        if (bookId.isBlank() || sourceKind.isBlank() || sourceUrls.isEmpty() || expectedItemCount <= 0) return null
        val appContext = context.applicationContext
        val hash = sourceHash(bookId, sourceKind, sourceUrls)
        val f = cacheFile(appContext, bookId, hash)
        if (!f.exists()) return null

        return try {
            val o = JSONObject(f.readText(Charsets.UTF_8))
            if (o.optInt("schemaVersion", -1) != SCHEMA_VERSION) return null
            if (o.optString("bookId") != bookId) return null
            if (o.optString("sourceKind") != sourceKind) return null
            if (o.optString("sourceHash") != hash) return null
            if (o.optInt("sourceCount", -1) != sourceUrls.size) return null
            if (o.optInt("itemCount", -1) != expectedItemCount) return null

            val durations = o.optJSONArray("durationsMs").toLongList()
            val starts = o.optJSONArray("startsMs").toLongList()
            val titles = o.optJSONArray("titles").toStringList()
            val total = o.optLong("totalDurationMs", 0L).coerceAtLeast(0L)
            val generatedAt = o.optLong("generatedAtMs", 0L).coerceAtLeast(0L)

            if (durations.size != expectedItemCount) return null
            if (starts.isNotEmpty() && starts.size != expectedItemCount) return null
            if (titles.isNotEmpty() && titles.size != expectedItemCount) return null
            if (durations.any { it < 0L } || starts.any { it < 0L }) return null

            val safeStarts = if (starts.size == expectedItemCount) starts else startsFromDurations(durations)
            val safeTitles = if (titles.size == expectedItemCount) titles else List(expectedItemCount) { idx -> "Chapter ${idx + 1}" }
            val safeTotal = total.takeIf { it > 0L } ?: totalFrom(safeStarts, durations)
            CachedTimeline(
                titles = safeTitles,
                startsMs = safeStarts,
                durationsMs = durations,
                totalDurationMs = safeTotal,
                generatedAtMs = generatedAt
            ).takeIf { it.hasUsefulDurationData() }
        } catch (_: Throwable) {
            try { f.delete() } catch (_: Throwable) {}
            null
        }
    }

    fun save(
        context: Context,
        bookId: String,
        sourceKind: String,
        sourceUrls: List<String>,
        titles: List<String>,
        startsMs: List<Long>,
        durationsMs: List<Long>,
        totalDurationMs: Long
    ) {
        if (bookId.isBlank() || sourceKind.isBlank() || sourceUrls.isEmpty() || durationsMs.isEmpty()) return
        if (startsMs.isNotEmpty() && startsMs.size != durationsMs.size) return
        if (titles.isNotEmpty() && titles.size != durationsMs.size) return
        if (durationsMs.any { it < 0L } || startsMs.any { it < 0L }) return
        val safeStarts = if (startsMs.size == durationsMs.size) startsMs else startsFromDurations(durationsMs)
        val safeTotal = totalDurationMs.takeIf { it > 0L } ?: totalFrom(safeStarts, durationsMs)
        if (safeTotal <= 0L && durationsMs.none { it > 0L }) return

        val appContext = context.applicationContext
        val hash = sourceHash(bookId, sourceKind, sourceUrls)
        val f = cacheFile(appContext, bookId, hash)
        val dir = f.parentFile ?: return
        if (!dir.exists()) dir.mkdirs()

        val o = JSONObject().apply {
            put("schemaVersion", SCHEMA_VERSION)
            put("bookId", bookId)
            put("sourceKind", sourceKind)
            put("sourceHash", hash)
            put("sourceCount", sourceUrls.size)
            put("itemCount", durationsMs.size)
            put("generatedAtMs", System.currentTimeMillis())
            put("totalDurationMs", safeTotal)
            put("titles", JSONArray().apply { titles.forEach { put(it) } })
            put("startsMs", JSONArray().apply { safeStarts.forEach { put(it) } })
            put("durationsMs", JSONArray().apply { durationsMs.forEach { put(it) } })
        }

        val tmp = File(dir, f.name + ".tmp")
        try {
            tmp.writeText(o.toString(2), Charsets.UTF_8)
            if (f.exists()) f.delete()
            tmp.renameTo(f)
        } catch (_: Throwable) {
            try { tmp.delete() } catch (_: Throwable) {}
        }
    }

    fun startsFromDurations(durationsMs: List<Long>): List<Long> {
        val out = ArrayList<Long>(durationsMs.size)
        var acc = 0L
        for (d in durationsMs) {
            out.add(acc)
            acc += d.coerceAtLeast(0L)
        }
        return out
    }

    fun totalFrom(startsMs: List<Long>, durationsMs: List<Long>): Long {
        if (durationsMs.isEmpty()) return 0L
        val lastStart = startsMs.getOrNull(durationsMs.lastIndex) ?: startsFromDurations(durationsMs).lastOrNull() ?: 0L
        return (lastStart + durationsMs.last().coerceAtLeast(0L)).coerceAtLeast(0L)
    }

    private fun cacheFile(context: Context, bookId: String, hash: String): File {
        val dir = File(context.filesDir, "timeline_cache")
        return File(dir, "${safeName(bookId)}_${hash.take(16)}.timeline.json")
    }

    private fun sourceHash(bookId: String, sourceKind: String, sourceUrls: List<String>): String {
        val md = MessageDigest.getInstance("SHA-256")
        fun update(s: String) {
            md.update(s.toByteArray(Charsets.UTF_8))
            md.update(0.toByte())
        }
        update("schema=$SCHEMA_VERSION")
        update("book=$bookId")
        update("kind=$sourceKind")
        sourceUrls.forEachIndexed { idx, url -> update("$idx=$url") }
        return md.digest().joinToString("") { b -> "%02x".format(b.toInt() and 0xFF) }
    }

    private fun safeName(raw: String): String = raw
        .replace(Regex("[^A-Za-z0-9._-]+"), "_")
        .trim('_')
        .ifBlank { "timeline" }
        .take(80)

    private fun JSONArray?.toLongList(): List<Long> {
        if (this == null) return emptyList()
        val out = ArrayList<Long>(length())
        for (i in 0 until length()) out.add(optLong(i, 0L).coerceAtLeast(0L))
        return out
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        val out = ArrayList<String>(length())
        for (i in 0 until length()) out.add(optString(i, "").ifBlank { "Chapter ${i + 1}" })
        return out
    }
}
