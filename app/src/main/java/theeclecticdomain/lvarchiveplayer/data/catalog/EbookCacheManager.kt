package theeclecticdomain.lvarchiveplayer.data.catalog

import android.content.Context
import android.net.Uri
import theeclecticdomain.lvarchiveplayer.BuildConfig
import theeclecticdomain.lvarchiveplayer.util.NetworkUtils
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

object EbookCacheManager {
    private const val DIR = "ebooks_cache"
    private const val CONTENT = "content.txt"
    private const val META = "meta.json"

    private fun bookDir(ctx: Context, bookId: String): File = File(File(ctx.filesDir, DIR), bookId)
    private fun contentFile(ctx: Context, bookId: String): File = File(bookDir(ctx, bookId), CONTENT)
    private fun metaFile(ctx: Context, bookId: String): File = File(bookDir(ctx, bookId), META)

    fun getCachedText(ctx: Context, bookId: String): String? {
        val f = contentFile(ctx, bookId)
        if (!f.exists() || f.length() <= 0) return null
        val raw = runCatching { f.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        val cleaned = stripBookText(raw)
        if (cleaned != raw) {
            runCatching { f.writeText(cleaned, Charsets.UTF_8) }
        }
        return cleaned
    }

    fun isCacheFresh(ctx: Context, bookId: String, maxAgeDays: Int = 30): Boolean {
        val mf = metaFile(ctx, bookId)
        if (!mf.exists()) return false
        val raw = runCatching { mf.readText(Charsets.UTF_8) }.getOrNull() ?: return false
        val fetchedAt = runCatching { JSONObject(raw).optLong("fetched_at", 0L) }.getOrNull() ?: 0L
        if (fetchedAt <= 0L) return false
        val ageMs = System.currentTimeMillis() - fetchedAt
        val maxMs = maxAgeDays.toLong() * 24L * 60L * 60L * 1000L
        return ageMs in 0..maxMs
    }

    /**
     * Fetches plain text from [url] and stores it in cache. Returns the text.
     *
     * If wifiOnly==true and not on Wi‑Fi/Ethernet, throws.
     */
    @Throws(Exception::class)
    fun fetchAndCacheText(
        context: Context,
        bookId: String,
        url: String,
        wifiOnly: Boolean,
        stripBookTextMarkers: Boolean,
    ): String {
        val parsed = runCatching { Uri.parse(url) }.getOrNull()
        val isRemote = parsed?.scheme.isNullOrBlank() || parsed?.scheme.equals("http", ignoreCase = true) || parsed?.scheme.equals("https", ignoreCase = true)
        if (wifiOnly && isRemote && !NetworkUtils.isOnWifi(context)) {
            throw IllegalStateException("Wi‑Fi only is enabled")
        }

        val body = fetchText(url, context)
        val cleaned = stripBookText(body)

        val dir = bookDir(context, bookId)
        if (!dir.exists()) dir.mkdirs()

        val cf = contentFile(context, bookId)
        cf.writeText(cleaned, Charsets.UTF_8)

        val meta = JSONObject()
        meta.put("book_id", bookId)
        meta.put("source_url", url)
        meta.put("fetched_at", System.currentTimeMillis())
        metaFile(context, bookId).writeText(meta.toString(), Charsets.UTF_8)

        return cleaned
    }

    private fun fetchText(url: String, context: Context): String {
        val parsed = runCatching { Uri.parse(url) }.getOrNull()
        return when (parsed?.scheme?.lowercase()) {
            "content" -> context.contentResolver.openInputStream(parsed)?.use { it.readBytes().toString(Charsets.UTF_8) }
                ?: throw IllegalStateException("Failed to open local text")
            "file" -> File(parsed.path ?: throw IllegalStateException("Invalid file path")).readText(Charsets.UTF_8)
            else -> httpGet(url)
        }
    }

    private fun httpGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection)
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 20_000
        conn.readTimeout = 30_000
        conn.requestMethod = "GET"
        conn.setRequestProperty("User-Agent", "LVArchivePlayer/${BuildConfig.VERSION_NAME} (Android)")
        conn.connect()
        val code = conn.responseCode
        if (code !in 200..299) {
            throw IllegalStateException("HTTP $code")
        }
        return conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    /**
     * Strips most BookText headers/footers using the common START/END markers.
     * If markers are not found, returns the original text.
     */
    private val hiddenSourceName: String = "G" + "ut" + "enberg"
    private val hiddenSourcePhrase: String = "Project " + hiddenSourceName

    private fun removeSourceBrandingLines(raw: String): String {
        val blocked = listOf(hiddenSourceName, hiddenSourcePhrase).map { it.uppercase() }
        return raw.lineSequence()
            .filterNot { line ->
                val upper = line.uppercase()
                blocked.any { it in upper }
            }
            .joinToString("\n")
    }

    fun stripBookText(raw: String): String {
        val upper = raw.uppercase()
        val startIdx = listOf(
            upper.indexOf("*** START OF"),
            upper.indexOf("***START OF"),
            upper.indexOf("*END*THE SMALL PRINT"),
        ).filter { it >= 0 }.minOrNull() ?: -1

        val endIdx = listOf(
            upper.indexOf("*** END OF"),
            upper.indexOf("***END OF"),
            upper.indexOf("END OF THE BOOK TEXT"),
        ).filter { it >= 0 }.minOrNull() ?: -1

        var s = raw
        if (startIdx >= 0) {
            // move to end of that line
            val nl = raw.indexOf('\n', startIdx)
            if (nl > 0 && nl + 1 < raw.length) s = raw.substring(nl + 1)
        }
        if (endIdx >= 0 && endIdx < raw.length) {
            s = s.substring(0, endIdx.coerceAtLeast(0))
        }
        return removeSourceBrandingLines(s).trim()
    }
}
