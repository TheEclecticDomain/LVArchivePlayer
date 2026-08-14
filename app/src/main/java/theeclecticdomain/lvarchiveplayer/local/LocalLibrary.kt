package theeclecticdomain.lvarchiveplayer.local

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogDb
import theeclecticdomain.lvarchiveplayer.data.user.UserDataStore
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local file index (no backend).
 *
 * Tracks imported SAF items and folder-scanned local works.
 */
object LocalLibrary {

    enum class ContentType {
        BOOK,
        AUDIOBOOK,
        MUSIC,
        PAIRED_BOOK_AUDIO
    }

    data class Item(
        val id: String,
        val title: String,
        /** Primary uri: selected file uri or folder uri for folder imports. */
        val uri: String,
        /** Legacy field kept for backward compatibility with older JSON. */
        val uris: List<String> = emptyList(),
        /** Internal cover uri (file://...) if we extracted/copied one. */
        val coverUri: String? = null,
        /** Primary format hint: m4b | mp3 | epub | txt | folder */
        val ext: String,
        val addedAt: Long,
        val kind: ContentType = inferKind(ext = ext, bookUri = null, audioUris = uris),
        val bookUri: String? = null,
        val audioUris: List<String> = emptyList()
    ) {
        fun resolvedAudioUris(): List<String> = if (audioUris.isNotEmpty()) audioUris else uris
        fun canRead(): Boolean = !bookUri.isNullOrBlank()
        fun canListen(): Boolean = resolvedAudioUris().isNotEmpty()
        fun primaryAudioExt(): String = when {
            ext == "m4b" -> "m4b"
            ext == "mp3" -> "mp3"
            resolvedAudioUris().any { it.lowercase().endsWith(".m4b") } -> "m4b"
            else -> "mp3"
        }
        fun displayTypeLabel(): String = when (kind) {
            ContentType.BOOK -> "Book"
            ContentType.AUDIOBOOK -> "Audiobook"
            ContentType.MUSIC -> "Music"
            ContentType.PAIRED_BOOK_AUDIO -> "Book + audio"
        }
        fun secondaryMetaLabel(): String = buildList {
            bookUri?.let {
                add(
                    when {
                        it.lowercase().endsWith(".epub") -> "EPUB"
                        it.lowercase().endsWith(".txt") -> "TXT"
                        else -> "Text"
                    }
                )
            }
            if (canListen()) {
                val audioExtLabel = if (primaryAudioExt() == "m4b") "M4B" else "MP3"
                val count = resolvedAudioUris().size
                add(if (count > 1) "$audioExtLabel • $count files" else audioExtLabel)
            }
        }.joinToString(" • ")
    }

    private data class FolderBucket(
        val folderUri: String,
        val folderName: String,
        val textFiles: MutableList<ScannedFile> = mutableListOf(),
        val audioFiles: MutableList<ScannedFile> = mutableListOf(),
        val imageFiles: MutableList<Pair<String, Long>> = mutableListOf(),
    )

    private data class ScannedFile(
        val uri: String,
        val name: String,
        val size: Long,
    )

    private data class BucketClassification(
        val kind: ContentType,
        val title: String,
        val ext: String,
        val bookUri: String?,
        val audioUris: List<String>,
    )

    private const val FILE_NAME = "local_library.json"

    private fun uriExists(context: Context, rawUri: String?): Boolean {
        if (rawUri.isNullOrBlank()) return false
        return try {
            val parsed = Uri.parse(rawUri)
            when (parsed.scheme?.lowercase()) {
                "content" -> context.contentResolver.openAssetFileDescriptor(parsed, "r")?.use { true } ?: false
                "file" -> parsed.path?.let { File(it).exists() } == true
                else -> File(rawUri).exists()
            }
        } catch (_: Exception) {
            false
        }
    }

    fun hasReadableBookSource(context: Context, item: Item): Boolean = uriExists(context, item.bookUri)

    fun hasPlayableAudioSource(context: Context, item: Item): Boolean =
        item.resolvedAudioUris().any { uriExists(context, it) }

    private fun indexFile(context: Context): File = File(context.filesDir, FILE_NAME)

    fun makeIdFromUri(uri: String): String {
        val h = uri.hashCode()
        return "local_${kotlin.math.abs(h)}"
    }

    fun load(context: Context): List<Item> = UserDataStore.loadLocalItems(context)

    fun save(context: Context, items: List<Item>) {
        UserDataStore.saveLocalItems(context, items)
    }

    fun findById(context: Context, id: String): Item? = load(context).firstOrNull { it.id == id }

    fun removeById(context: Context, id: String) {
        UserDataStore.deleteLocalItem(context, id)
    }

    /**
     * Rename only the app-facing display title for an imported local item.
     *
     * The underlying SAF uri, file path, folder name, and imported audio/text uri list are not changed.
     */
    fun renameDisplayTitle(context: Context, id: String, newTitle: String): Boolean {
        val cleanTitle = newTitle
            .trim()
            .replace(Regex("\\s+"), " ")
            .take(160)
        if (cleanTitle.isBlank()) return false

        var changed = false
        val updated = load(context).map { item ->
            if (item.id == id && item.title != cleanTitle) {
                changed = true
                item.copy(title = cleanTitle)
            } else {
                item
            }
        }
        if (changed) save(context, updated)
        return changed
    }

    fun extFromName(name: String): String {
        val n = name.lowercase()
        return when {
            n.endsWith(".m4b") -> "m4b"
            n.endsWith(".mp3") -> "mp3"
            n.endsWith(".epub") -> "epub"
            n.endsWith(".txt") -> "txt"
            else -> ""
        }
    }

    fun displayName(context: Context, uri: Uri): String {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val v = c.getString(idx)
                        if (!v.isNullOrBlank()) return v
                    }
                }
            }
        } catch (_: Exception) {}
        return (uri.lastPathSegment ?: "Local item").takeLast(96)
    }

    private fun takePersistableRead(context: Context, uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
        } catch (_: Exception) {}
    }

    /** Import a list of SAF Uris. Returns the number of newly-added items. */
    fun importUris(context: Context, uris: List<Uri>): Int {
        if (uris.isEmpty()) return 0
        val existing = load(context)
        val byUri = existing.associateBy { it.uri }.toMutableMap()
        var added = 0
        val now = System.currentTimeMillis()

        for (u in uris) {
            val rawTitle = displayName(context, u)
            val cleanTitle = stripExtension(rawTitle)
            val ext = extFromName(rawTitle)
            if (ext.isBlank()) continue
            takePersistableRead(context, u)
            val us = u.toString()
            if (byUri.containsKey(us)) continue
            val id = makeIdFromUri(us)
            val coverUri = buildCoverAndChaptersForSingle(context, id, ext, u)
            val kind = when (ext) {
                "epub", "txt" -> ContentType.BOOK
                "m4b" -> ContentType.AUDIOBOOK
                "mp3" -> ContentType.MUSIC
                else -> ContentType.AUDIOBOOK
            }
            val bookUri = if (ext == "epub" || ext == "txt") us else null
            val audioUris = if (ext == "m4b" || ext == "mp3") listOf(us) else emptyList()
            byUri[us] = Item(
                id = id,
                title = cleanTitle.ifBlank { rawTitle },
                uri = us,
                ext = ext,
                addedAt = now,
                coverUri = coverUri,
                kind = kind,
                bookUri = bookUri,
                audioUris = audioUris,
                uris = audioUris
            )
            added += 1
        }

        val merged = byUri.values.sortedByDescending { it.addedAt }
        save(context, merged)
        return added
    }

    /**
     * Import supported local works from a selected tree.
     *
     * Same-folder logic only:
     * - text + audio => paired local work
     * - text only => book
     * - audio only => audiobook or music using conservative heuristics
     */
    fun importTree(context: Context, treeUri: Uri): Int {
        takePersistableRead(context, treeUri)
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return 0
        val existing = load(context).toMutableList()
        val existingIds = existing.mapTo(linkedSetOf()) { it.id }
        val buckets = linkedMapOf<String, FolderBucket>()

        fun bucketFor(dir: DocumentFile): FolderBucket {
            return buckets.getOrPut(dir.uri.toString()) {
                FolderBucket(
                    folderUri = dir.uri.toString(),
                    folderName = dir.name?.takeIf { it.isNotBlank() } ?: "Local item"
                )
            }
        }

        fun walk(dir: DocumentFile) {
            val bucket = bucketFor(dir)
            dir.listFiles().forEach { child ->
                if (child.isDirectory) {
                    walk(child)
                } else if (child.isFile) {
                    val name = (child.name ?: "").trim()
                    val lower = name.lowercase()
                    val scanned = ScannedFile(child.uri.toString(), name, child.length())
                    when {
                        lower.endsWith(".epub") || lower.endsWith(".txt") -> bucket.textFiles.add(scanned)
                        lower.endsWith(".m4b") || lower.endsWith(".mp3") -> bucket.audioFiles.add(scanned)
                        lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") -> {
                            bucket.imageFiles.add(scanned.uri to scanned.size)
                        }
                    }
                }
            }
        }
        walk(root)

        var added = 0
        val now = System.currentTimeMillis()
        buckets.values
            .sortedBy { it.folderName.lowercase() }
            .forEach { bucket ->
                val classification = classifyBucket(bucket) ?: return@forEach
                val id = makeIdFromUri(bucket.folderUri)
                if (existingIds.contains(id)) return@forEach
                val coverFromFolder = copyBestFolderCoverToInternal(context, id, bucket.imageFiles)
                val coverUri = coverFromFolder ?: classification.audioUris.firstOrNull()?.takeIf {
                    classification.ext == "m4b"
                }?.let { audioUri ->
                    buildCoverAndChaptersForSingle(context, id, "m4b", Uri.parse(audioUri))
                }
                existing.add(
                    0,
                    Item(
                        id = id,
                        title = classification.title,
                        uri = bucket.folderUri,
                        uris = classification.audioUris,
                        coverUri = coverUri,
                        ext = classification.ext,
                        addedAt = now,
                        kind = classification.kind,
                        bookUri = classification.bookUri,
                        audioUris = classification.audioUris
                    )
                )
                existingIds.add(id)
                added += 1
            }

        if (added > 0) save(context, existing.sortedByDescending { it.addedAt })
        return added
    }

    fun asDetails(item: Item): CatalogDb.BookDetails {
        val audio = item.resolvedAudioUris()
        val m4b = if (item.primaryAudioExt() == "m4b") audio else emptyList()
        val mp3 = if (item.primaryAudioExt() == "mp3") audio else emptyList()
        val authorLabel = when (item.kind) {
            ContentType.BOOK -> "Local book"
            ContentType.AUDIOBOOK -> "Local audiobook"
            ContentType.MUSIC -> "Local music"
            ContentType.PAIRED_BOOK_AUDIO -> "Paired local work"
        }
        return CatalogDb.BookDetails(
            id = item.id,
            title = item.title,
            author = authorLabel,
            authors = null,
            translators = null,
            readers = null,
            genres = null,
            language = null,
            totaltimesecs = null,
            durationHint = null,
            description = null,
            coverUrl = item.coverUri,
            librivoxUrl = null,
            librivoxProjectUrl = null,
            archiveIdentifier = null,
            archiveItemUrl = null,
            m4bParts = m4b,
            mp3Chapters = mp3
        )
    }

    private fun classifyBucket(bucket: FolderBucket): BucketClassification? {
        val texts = bucket.textFiles.sortedBy { it.name.lowercase() }
        val audios = bucket.audioFiles.sortedBy { it.name.lowercase() }
        if (texts.isEmpty() && audios.isEmpty()) return null

        val preferredText = choosePreferredText(texts)
        val primaryAudioExt = choosePrimaryAudioExt(audios)
        val sortedAudioUris = sortAudioUris(audios, primaryAudioExt)
        val folderTitle = bucket.folderName.ifBlank { "Local item" }
        val titleFromText = preferredText?.name?.let { stripExtension(it) }?.takeIf { it.isNotBlank() }
        val title = when {
            preferredText != null && audios.isEmpty() && texts.size == 1 -> titleFromText ?: folderTitle
            preferredText != null && audios.isNotEmpty() -> titleFromText ?: folderTitle
            else -> folderTitle
        }

        return when {
            preferredText != null && sortedAudioUris.isNotEmpty() -> BucketClassification(
                kind = ContentType.PAIRED_BOOK_AUDIO,
                title = title,
                ext = primaryAudioExt,
                bookUri = preferredText.uri,
                audioUris = sortedAudioUris,
            )
            preferredText != null -> BucketClassification(
                kind = ContentType.BOOK,
                title = title,
                ext = extFromName(preferredText.name).ifBlank { "txt" },
                bookUri = preferredText.uri,
                audioUris = emptyList(),
            )
            sortedAudioUris.isNotEmpty() -> BucketClassification(
                kind = classifyAudioOnlyBucket(bucket, audios),
                title = title,
                ext = primaryAudioExt,
                bookUri = null,
                audioUris = sortedAudioUris,
            )
            else -> null
        }
    }

    private fun classifyAudioOnlyBucket(bucket: FolderBucket, audios: List<ScannedFile>): ContentType {
        if (audios.any { it.name.lowercase().endsWith(".m4b") }) return ContentType.AUDIOBOOK
        val names = audios.map { it.name.lowercase() }
        val hasChapterLikeNames = names.any {
            "chapter" in it || "part" in it || "section" in it || Regex("""\\bcd\\s*\\d+\\b""").containsMatchIn(it)
        }
        if (hasChapterLikeNames) return ContentType.AUDIOBOOK

        val looksLikeAlbum = bucket.imageFiles.isNotEmpty() && audios.size >= 2 && names.none {
            "chapter" in it || "part" in it || "section" in it
        }
        if (looksLikeAlbum) return ContentType.MUSIC

        return if (audios.size == 1) ContentType.MUSIC else ContentType.AUDIOBOOK
    }

    private fun choosePreferredText(texts: List<ScannedFile>): ScannedFile? {
        if (texts.isEmpty()) return null
        return texts.sortedWith(
            compareByDescending<ScannedFile> { it.name.lowercase().endsWith(".epub") }
                .thenBy { it.name.lowercase() }
        ).firstOrNull()
    }

    private fun choosePrimaryAudioExt(audios: List<ScannedFile>): String {
        return if (audios.any { it.name.lowercase().endsWith(".m4b") }) "m4b" else "mp3"
    }

    private fun sortAudioUris(audios: List<ScannedFile>, ext: String): List<String> {
        return audios
            .filter { it.name.lowercase().endsWith(".$ext") }
            .sortedBy { it.name.lowercase() }
            .map { it.uri }
    }

    // ---- Metadata helpers ----

    private fun buildCoverAndChaptersForSingle(context: Context, bookId: String, ext: String, uri: Uri): String? {
        return try {
            if (ext == "m4b") {
                val res = Mp4MetaExtractor.extract(context, uri)
                saveChapters(context, bookId, res.chapters)
                val cover = res.coverBytes
                if (cover != null && cover.isNotEmpty()) {
                    val guessedExt = if (isPng(cover)) "png" else "jpg"
                    Mp4MetaExtractor.writeCoverToInternal(context, bookId, cover, guessedExt)
                } else null
            } else null
        } catch (_: Throwable) {
            null
        }
    }

    fun loadChapters(context: Context, bookId: String): List<Mp4MetaExtractor.Chapter> {
        val f = File(context.filesDir, "local_meta/$bookId.chapters.json")
        if (!f.exists()) return emptyList()
        return try {
            val raw = f.readText(Charsets.UTF_8)
            val arr = JSONArray(raw)
            val out = ArrayList<Mp4MetaExtractor.Chapter>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val t = o.optString("title", "").ifBlank { "Chapter ${i + 1}" }
                val s = o.optLong("startMs", 0L)
                out.add(Mp4MetaExtractor.Chapter(t, s))
            }
            out.sortedBy { it.startMs }
        } catch (_: Throwable) { emptyList() }
    }

    private fun saveChapters(context: Context, bookId: String, chapters: List<Mp4MetaExtractor.Chapter>) {
        if (chapters.isEmpty()) return
        val dir = File(context.filesDir, "local_meta")
        if (!dir.exists()) dir.mkdirs()
        val f = File(dir, "$bookId.chapters.json")
        val arr = JSONArray()
        chapters.forEach {
            val o = JSONObject()
            o.put("title", it.title)
            o.put("startMs", it.startMs)
            arr.put(o)
        }
        f.writeText(arr.toString(2), Charsets.UTF_8)
    }

    private fun isPng(bytes: ByteArray): Boolean {
        return bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
    }

    private fun copyBestFolderCoverToInternal(context: Context, bookId: String, candidates: List<Pair<String, Long>>): String? {
        if (candidates.isEmpty()) return null
        fun score(uri: String, size: Long): Long {
            val n = uri.lowercase()
            var s = size
            if (n.contains("cover")) s += 10_000_000
            if (n.contains("folder")) s += 9_000_000
            if (n.contains("front")) s += 8_000_000
            return s
        }
        val best = candidates.maxByOrNull { score(it.first, it.second) } ?: return null
        val src = Uri.parse(best.first)
        val ext = when {
            best.first.lowercase().endsWith(".png") -> "png"
            best.first.lowercase().endsWith(".webp") -> "webp"
            else -> "jpg"
        }
        val dir = File(context.filesDir, "local_covers")
        if (!dir.exists()) dir.mkdirs()
        val outFile = File(dir, "$bookId.$ext")
        try {
            context.contentResolver.openInputStream(src)?.use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
        } catch (_: Throwable) { return null }
        return Uri.fromFile(outFile).toString()
    }

    private fun normalizeExt(ext: String, title: String, bookUri: String?, audioUris: List<String>): String {
        val normalized = ext.lowercase().trim()
        return when (normalized) {
            "m4b", "mp3", "epub", "txt", "folder" -> normalized
            else -> when {
                !bookUri.isNullOrBlank() -> extFromName(bookUri)
                audioUris.any { it.lowercase().endsWith(".m4b") } -> "m4b"
                audioUris.any { it.lowercase().endsWith(".mp3") } -> "mp3"
                else -> extFromName(title)
            }.ifBlank { "folder" }
        }
    }

    private fun inferKind(ext: String, bookUri: String?, audioUris: List<String>): ContentType {
        return when {
            !bookUri.isNullOrBlank() && audioUris.isNotEmpty() -> ContentType.PAIRED_BOOK_AUDIO
            !bookUri.isNullOrBlank() -> ContentType.BOOK
            ext == "m4b" -> ContentType.AUDIOBOOK
            ext == "mp3" && audioUris.size > 1 -> ContentType.AUDIOBOOK
            ext == "mp3" -> ContentType.MUSIC
            ext == "folder" && audioUris.isNotEmpty() -> ContentType.AUDIOBOOK
            else -> ContentType.AUDIOBOOK
        }
    }

    private fun String.toContentTypeOrNull(): ContentType? = runCatching { ContentType.valueOf(this) }.getOrNull()

    private fun stripExtension(name: String): String {
        return name.substringBeforeLast('.', name).trim()
    }
}
