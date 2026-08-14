package theeclecticdomain.lvarchiveplayer.playback.tts

import android.content.Context
import android.net.Uri
import android.text.Html
import theeclecticdomain.lvarchiveplayer.data.catalog.EbookCacheManager
import theeclecticdomain.lvarchiveplayer.data.user.UserDataStore
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

internal enum class TtsSourceBadge {
    BOOK_TEXT,
    LOCAL
}

internal data class TtsBookSpec(
    val bookId: String,
    val title: String,
    val author: String?,
    val coverUrl: String?,
    val sourceUrl: String,
    val formatHint: String? = null,
    val language: String?,
    val sourceBadge: TtsSourceBadge,
    val pairedAudiobookId: String? = null,
)

internal enum class TtsPlaybackStatus {
    IDLE,
    INITIALIZING,
    LOADING,
    PLAYING,
    PAUSED,
    ERROR
}

internal data class TtsPlaybackState(
    val status: TtsPlaybackStatus = TtsPlaybackStatus.IDLE,
    val spec: TtsBookSpec? = null,
    val progress: Float = 0f,
    val spokenChars: Int = 0,
    val totalChars: Int = 0,
    val message: String? = null,
    val languageMessage: String? = null,
) {
    val isActive: Boolean get() = status != TtsPlaybackStatus.IDLE
    val isPlaying: Boolean get() = status == TtsPlaybackStatus.PLAYING
    val canResume: Boolean get() = status == TtsPlaybackStatus.PAUSED || status == TtsPlaybackStatus.ERROR
    val progressPercentText: String get() = "${(progress.coerceIn(0f, 1f) * 100f).roundToInt()}%"
}

internal object TtsPlaybackRepository {
    private val internal = MutableStateFlow(TtsPlaybackState())
    val state: StateFlow<TtsPlaybackState> = internal.asStateFlow()

    fun update(state: TtsPlaybackState) {
        internal.value = state
    }
}

internal object TtsProgressStore {
    fun loadProgress(context: Context, bookId: String): Float? =
        UserDataStore.ttsProgress(context, bookId)

    fun saveProgress(context: Context, bookId: String, progress: Float) {
        UserDataStore.saveTtsProgress(context, bookId, progress)
    }
}

internal object TtsTextExtractor {
    private const val CACHE_DIR = "tts_cache"

    fun loadText(context: Context, spec: TtsBookSpec): String {
        cachedText(context, spec)?.let { return it }
        val format = spec.formatHint?.lowercase(Locale.US)
        val raw = when {
            format == "epub" || spec.sourceUrl.lowercase().endsWith(".epub") -> readEpubText(context, spec.sourceUrl)
            format == "html" || format == "htm" || spec.sourceUrl.lowercase().endsWith(".html") || spec.sourceUrl.lowercase().endsWith(".htm") -> htmlToText(readString(context, spec.sourceUrl))
            else -> readString(context, spec.sourceUrl)
        }
        val cleaned = normalizeForSpeech(EbookCacheManager.stripBookText(raw))
        if (cleaned.isBlank()) throw IllegalStateException("No readable text was found for TTS.")
        writeCache(context, spec, cleaned)
        return cleaned
    }

    private fun cacheDir(context: Context): File = File(context.filesDir, CACHE_DIR).apply { mkdirs() }
    private fun cacheFile(context: Context, bookId: String): File = File(cacheDir(context), "${bookId}.txt")
    private fun cacheMetaFile(context: Context, bookId: String): File = File(cacheDir(context), "${bookId}.json")

    private fun cachedText(context: Context, spec: TtsBookSpec): String? {
        val textFile = cacheFile(context, spec.bookId)
        val metaFile = cacheMetaFile(context, spec.bookId)
        if (!textFile.exists() || !metaFile.exists()) return null
        val ok = runCatching {
            val meta = JSONObject(metaFile.readText(Charsets.UTF_8))
            meta.optString("source_url") == spec.sourceUrl
        }.getOrDefault(false)
        if (!ok) return null
        return runCatching { textFile.readText(Charsets.UTF_8) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun writeCache(context: Context, spec: TtsBookSpec, text: String) {
        runCatching {
            cacheFile(context, spec.bookId).writeText(text, Charsets.UTF_8)
            cacheMetaFile(context, spec.bookId).writeText(
                JSONObject()
                    .put("source_url", spec.sourceUrl)
                    .put("cached_at", System.currentTimeMillis())
                    .toString(),
                Charsets.UTF_8
            )
        }
    }

    private fun readString(context: Context, sourceUrl: String): String {
        openInputStream(context, sourceUrl).use { input ->
            return input.readBytes().toString(Charsets.UTF_8)
        }
    }

    private fun readEpubText(context: Context, sourceUrl: String): String {
        val parts = ArrayList<String>()
        openInputStream(context, sourceUrl).use { raw ->
            ZipInputStream(raw.buffered()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val name = entry.name.lowercase(Locale.US)
                        val isDocument = name.endsWith(".xhtml") || name.endsWith(".html") || name.endsWith(".htm") || name.endsWith(".xml")
                        val skip = name.contains("toc") || name.contains("nav") || name.contains("cover")
                        if (isDocument && !skip) {
                            val text = htmlToText(zip.readBytes().toString(Charsets.UTF_8)).trim()
                            if (text.length > 40) parts.add(text)
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }
        if (parts.isEmpty()) throw IllegalStateException("This EPUB could not be converted to speech text.")
        return parts.joinToString("\n\n")
    }

    private fun htmlToText(raw: String): String {
        val noScript = raw
            .replace(Regex("<script[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("<style[^>]*>.*?</style>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
        return Html.fromHtml(noScript, Html.FROM_HTML_MODE_LEGACY).toString()
    }

    private fun openInputStream(context: Context, sourceUrl: String): InputStream {
        val parsed = runCatching { Uri.parse(sourceUrl) }.getOrNull()
        return when (parsed?.scheme?.lowercase(Locale.US)) {
            "content" -> context.contentResolver.openInputStream(parsed)
                ?: throw IllegalStateException("Failed to open local text source.")
            "file" -> File(parsed.path ?: throw IllegalStateException("Invalid local file path.")).inputStream()
            "http", "https", null, "" -> {
                val conn = (URL(sourceUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 20_000
                    readTimeout = 45_000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "ArchiveMedia/TTS")
                }
                conn.connect()
                val code = conn.responseCode
                if (code !in 200..299) {
                    conn.disconnect()
                    throw IllegalStateException("Text source returned HTTP $code.")
                }
                conn.inputStream
            }
            else -> File(sourceUrl).inputStream()
        }
    }

    private fun normalizeForSpeech(raw: String): String {
        return raw
            .replace("\u0000", " ")
            .replace(Regex("[\\t\\u000B\\f\\r]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .replace(Regex("[ ]{2,}"), " ")
            .trim()
    }
}

internal object TtsLocaleResolver {
    fun resolve(language: String?): Locale? {
        val normalized = language?.trim().orEmpty()
        if (normalized.isBlank()) return null
        val direct = Locale.forLanguageTag(normalized)
        if (direct.language.lowercase(Locale.US) != "und" && direct.language.isNotBlank()) {
            return direct
        }
        return Locale.getAvailableLocales().firstOrNull {
            it.displayLanguage.equals(normalized, ignoreCase = true) ||
                it.getDisplayLanguage(Locale.ENGLISH).equals(normalized, ignoreCase = true)
        }
    }
}
