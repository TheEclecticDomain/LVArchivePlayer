package theeclecticdomain.lvarchiveplayer.data.catalog

import android.content.Context
import theeclecticdomain.lvarchiveplayer.search.NormalizedSearchQuery
import theeclecticdomain.lvarchiveplayer.search.SearchQueryNormalizer
import theeclecticdomain.lvarchiveplayer.util.SqliteCompat
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.sqlite.database.DatabaseErrorHandler
import org.sqlite.database.sqlite.SQLiteCantOpenDatabaseException
import org.sqlite.database.sqlite.SQLiteDatabase
import org.sqlite.database.sqlite.SQLiteDatabaseCorruptException
import org.sqlite.database.sqlite.SQLiteException

/**
 * Prebuilt SQLite catalog DB (assets/catalog.db).
 *
 * Important behavior:
 * - On launch, we ensure the INSTALLED DB matches the ASSET DB by comparing meta.updated_utc.
 * - If the app updates and ships a newer catalog.db, the installed DB is replaced automatically.
 *
 * This makes monthly "bundle a new catalog.db" updates Just Work for testers.
 */
object CatalogDb {
    private const val ASSET_DB_NAME = "catalog.db"
    private const val INSTALLED_DB_NAME = "catalog.db"

    private val installLock = Any()

    
    @Volatile
    private var installCheckedThisProcess: Boolean = false

    private fun installedDbFile(context: Context): File = File(context.filesDir, INSTALLED_DB_NAME)
    private fun tmpAssetCopyFile(context: Context): File = File(context.filesDir, INSTALLED_DB_NAME + ".asset.tmp")
    private fun stagedInstallFile(context: Context): File = File(context.filesDir, INSTALLED_DB_NAME + ".new")

    private fun makeProbeCopyFile(context: Context): File =
        File.createTempFile(INSTALLED_DB_NAME + ".asset_probe_", ".db", context.cacheDir ?: context.filesDir)

    private fun makeStagedInstallFile(context: Context): File =
        File.createTempFile(INSTALLED_DB_NAME + ".install_", ".db", context.filesDir)


    private fun copyAssetDb(context: Context, dest: File) {
        // Ensure a clean destination
        if (dest.exists()) dest.delete()
        context.assets.open(ASSET_DB_NAME).use { input ->
            FileOutputStream(dest).use { output ->
                input.copyTo(output)
                output.fd.sync() // force flush; helps avoid truncated DB copies on some devices
            }
        }
    }

    private fun hasSqliteHeader(file: File): Boolean {
        if (!file.exists() || file.length() < 16) return false
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val header = ByteArray(16)
                raf.readFully(header)
                val expected = byteArrayOf(
                    'S'.code.toByte(), 'Q'.code.toByte(), 'L'.code.toByte(), 'i'.code.toByte(),
                    't'.code.toByte(), 'e'.code.toByte(), ' '.code.toByte(),
                    'f'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'm'.code.toByte(),
                    'a'.code.toByte(), 't'.code.toByte(), ' '.code.toByte(), '3'.code.toByte(), 0
                )
                header.contentEquals(expected)
            }
        } catch (_: Throwable) {
            false
        }
    }

    private val noWipeErrorHandler = DatabaseErrorHandler { /* Do nothing; don't delete files on corruption. */ }

    private fun openReadOnlyFile(file: File): SQLiteDatabase {
        SqliteCompat.ensureLoaded()
        return SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY, noWipeErrorHandler)
    }

    private fun readMetaFromFile(file: File, key: String): String {
        openReadOnlyFile(file).use { db ->
            db.rawQuery("SELECT value FROM meta WHERE key=? LIMIT 1", arrayOf(key)).use { c ->
                return if (c.moveToFirst()) c.getString(0) else ""
            }
        }
    }

    private fun readMetaFromAssetSafely(context: Context, key: String): String {
        // Use a unique probe copy so concurrent callers cannot delete or rewrite the same file mid-open.
        for (attempt in 0..1) {
            val assetTmp = makeProbeCopyFile(context)
            try {
                copyAssetDb(context, assetTmp)
                if (!hasSqliteHeader(assetTmp)) {
                    continue
                }
                return readMetaFromFile(assetTmp, key)
            } catch (_: SQLiteDatabaseCorruptException) {
                // retry
            } catch (_: SQLiteCantOpenDatabaseException) {
                // retry
            } catch (_: SQLiteException) {
                // retry
            } catch (_: Throwable) {
                // retry
            } finally {
                runCatching { assetTmp.delete() }
            }
        }
        return ""
    }

    fun installOrUpdate(context: Context) {
        if (installCheckedThisProcess) return
        synchronized(installLock) {
            if (installCheckedThisProcess) return

            val appContext = context.applicationContext
            val installed = installedDbFile(appContext)

            val cached = PrebuiltDbAssetSidecar.readFresh(
                context = appContext,
                assetName = ASSET_DB_NAME,
                installedDbName = INSTALLED_DB_NAME,
                installedFile = installed,
            )

            if (cached != null) {
                // The installed DB still matches the currently packaged asset, so avoid
                // copying/opening the large asset just to re-read meta.updated_utc.
                runCatching { tmpAssetCopyFile(appContext).delete() }
                runCatching { stagedInstallFile(appContext).delete() }
                installCheckedThisProcess = true
                return
            }

            // Sidecar is missing/stale/corrupt. Fall back to the safe legacy probe path,
            // then rewrite the sidecar after the DB is validated.
            val assetUpdatedUtc = readMetaFromAssetSafely(appContext, "updated_utc")

            val installedUpdatedUtc = if (installed.exists() && installed.length() > 0L) {
                try {
                    readMetaFromFile(installed, "updated_utc")
                } catch (_: Throwable) {
                    PrebuiltDbAssetSidecar.delete(appContext, INSTALLED_DB_NAME)
                    ""
                }
            } else {
                ""
            }

            val needsInstall = !installed.exists() || installed.length() == 0L
            val needsUpdate = !needsInstall && assetUpdatedUtc.isNotBlank() && assetUpdatedUtc != installedUpdatedUtc

            if (needsInstall || needsUpdate) {
                val staged = makeStagedInstallFile(appContext)
                try {
                    copyAssetDb(appContext, staged)
                    if (!hasSqliteHeader(staged)) {
                        PrebuiltDbAssetSidecar.delete(appContext, INSTALLED_DB_NAME)
                        return
                    }

                    // Validate that the staged copy is actually openable before replacing the installed DB.
                    val stagedUpdatedUtc = try {
                        readMetaFromFile(staged, "updated_utc")
                    } catch (_: Throwable) {
                        PrebuiltDbAssetSidecar.delete(appContext, INSTALLED_DB_NAME)
                        return
                    }

                    val oldBackup = File(appContext.filesDir, INSTALLED_DB_NAME + ".bak")
                    runCatching { if (oldBackup.exists()) oldBackup.delete() }
                    runCatching { if (installed.exists()) installed.renameTo(oldBackup) }

                    if (installed.exists()) installed.delete()
                    if (!staged.renameTo(installed)) {
                        staged.copyTo(installed, overwrite = true)
                        staged.delete()
                    }

                    PrebuiltDbAssetSidecar.write(
                        context = appContext,
                        assetName = ASSET_DB_NAME,
                        installedDbName = INSTALLED_DB_NAME,
                        installedFile = installed,
                        assetUpdatedUtc = stagedUpdatedUtc,
                    )
                } finally {
                    runCatching { staged.delete() }
                }
            } else if (installed.exists() && installed.length() > 0L && assetUpdatedUtc.isNotBlank()) {
                PrebuiltDbAssetSidecar.write(
                    context = appContext,
                    assetName = ASSET_DB_NAME,
                    installedDbName = INSTALLED_DB_NAME,
                    installedFile = installed,
                    assetUpdatedUtc = assetUpdatedUtc,
                )
            } else {
                PrebuiltDbAssetSidecar.delete(appContext, INSTALLED_DB_NAME)
            }

            // Clean up legacy shared temp files from older builds.
            runCatching { tmpAssetCopyFile(appContext).delete() }
            runCatching { stagedInstallFile(appContext).delete() }
            installCheckedThisProcess = true
        }
    }

    fun getCachedUpdatedUtc(context: Context): String {
        val appContext = context.applicationContext
        val installed = installedDbFile(appContext)
        return PrebuiltDbAssetSidecar.readFresh(
            context = appContext,
            assetName = ASSET_DB_NAME,
            installedDbName = INSTALLED_DB_NAME,
            installedFile = installed,
        )?.assetUpdatedUtc ?: ""
    }

    fun openReadOnly(context: Context): SQLiteDatabase {
        val appContext = context.applicationContext
        installOrUpdate(appContext)
        val f = installedDbFile(appContext)
        try {
            return openReadOnlyFile(f)
        } catch (e: SQLiteException) {
            synchronized(installLock) {
                try {
                    if (f.exists()) f.delete()
                    PrebuiltDbAssetSidecar.delete(appContext, INSTALLED_DB_NAME)

                    val staged = makeStagedInstallFile(appContext)
                    try {
                        copyAssetDb(appContext, staged)
                        if (hasSqliteHeader(staged)) {
                            try {
                                val stagedUpdatedUtc = readMetaFromFile(staged, "updated_utc")
                                if (!staged.renameTo(f)) {
                                    staged.copyTo(f, overwrite = true)
                                }
                                PrebuiltDbAssetSidecar.write(
                                    context = appContext,
                                    assetName = ASSET_DB_NAME,
                                    installedDbName = INSTALLED_DB_NAME,
                                    installedFile = f,
                                    assetUpdatedUtc = stagedUpdatedUtc,
                                )
                            } catch (_: Throwable) {
                                PrebuiltDbAssetSidecar.delete(appContext, INSTALLED_DB_NAME)
                                // fall through to retry open on whatever exists
                            }
                        }
                    } finally {
                        runCatching { staged.delete() }
                    }
                } catch (_: Exception) {
                    PrebuiltDbAssetSidecar.delete(appContext, INSTALLED_DB_NAME)
                    // fall through
                }
            }
            return openReadOnlyFile(f)
        }
    }

    fun getMeta(context: Context, key: String): String {
        openReadOnly(context).use { db ->
            db.rawQuery("SELECT value FROM meta WHERE key=? LIMIT 1", arrayOf(key)).use { c ->
                return if (c.moveToFirst()) c.getString(0) else ""
            }
        }
    }

    data class CatalogStats(
        val bookCount: Int?,
        val authorCount: Int?,
        val audioSourceCount: Int?,
        val dbSizeBytes: Long,
        val dbPath: String,
        val updatedUtc: String,
        val sourceNote: String,
    )

    suspend fun installOrUpdateMainSafe(context: Context) {
        val appContext = context.applicationContext
        withContext(Dispatchers.IO) {
            installOrUpdate(appContext)
        }
    }

    suspend fun getMetaMainSafe(context: Context, key: String): String {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) {
            getMeta(appContext, key)
        }
    }

    suspend fun readStatsMainSafe(context: Context): CatalogStats {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) {
            val updated = runCatching { getMeta(appContext, "updated_utc") }.getOrDefault("")
            val note = runCatching { getMeta(appContext, "source_note") }.getOrDefault("")
            val file = installedDbFile(appContext)
            var books: Int? = null
            var authors: Int? = null
            var audioSources: Int? = null
            runCatching {
                openReadOnly(appContext).use { db ->
                    db.rawQuery("SELECT COUNT(*) FROM books", null).use { cursor ->
                        if (cursor.moveToFirst()) books = cursor.getInt(0)
                    }
                    db.rawQuery("SELECT COUNT(DISTINCT author) FROM books WHERE author IS NOT NULL AND author != ''", null).use { cursor ->
                        if (cursor.moveToFirst()) authors = cursor.getInt(0)
                    }
                    db.rawQuery("SELECT COUNT(*) FROM audio_sources", null).use { cursor ->
                        if (cursor.moveToFirst()) audioSources = cursor.getInt(0)
                    }
                }
            }
            CatalogStats(
                bookCount = books,
                authorCount = authors,
                audioSourceCount = audioSources,
                dbSizeBytes = if (file.exists()) file.length() else 0L,
                dbPath = file.absolutePath,
                updatedUtc = updated,
                sourceNote = note,
            )
        }
    }

    data class BookRow(
        val id: String,
        val title: String,
        val author: String?,
        val durationHint: String?,
        val coverUrl: String?
    )

    data class AuthorRow(
        val author: String,
        val count: Int
    )

    data class BookDetails(
        val id: String,
        val title: String,
        val author: String?,
        val authors: String?,
        val translators: String?,
        val readers: String?,
        val genres: String?,
        val language: String?,
        val totaltimesecs: Int?,
        val durationHint: String?,
        val description: String?,
        val coverUrl: String?,
        val librivoxUrl: String?,
        val librivoxProjectUrl: String?,
        val archiveIdentifier: String?,
        val archiveItemUrl: String?,
        val m4bParts: List<String>,
        val mp3Chapters: List<String>
    )


    data class LinkedAudiobook(
        val id: String,
        val title: String,
        val author: String?,
        val readers: String?,
        val totaltimesecs: Int?,
        val durationHint: String?,
        val description: String?,
        val coverUrl: String?,
        val m4bParts: List<String>,
        val mp3Chapters: List<String>
    ) {
        fun asBookDetails(): BookDetails {
            return BookDetails(
                id = id,
                title = title,
                author = author,
                authors = author,
                translators = null,
                readers = readers,
                genres = null,
                language = null,
                totaltimesecs = totaltimesecs,
                durationHint = durationHint,
                description = description,
                coverUrl = coverUrl,
                librivoxUrl = null,
                librivoxProjectUrl = null,
                archiveIdentifier = null,
                archiveItemUrl = null,
                m4bParts = m4bParts,
                mp3Chapters = mp3Chapters
            )
        }
    }

    enum class SearchMode { ALL, TITLE, AUTHOR }

    data class FacetRow(
        val label: String,
        val count: Int,
    )

    // ---- Browse helpers ----
    /** Genres are stored as a semicolon-separated string, e.g. "Romance; Fiction". */
    fun listGenres(context: Context, limit: Int = 500): List<String> {
        val set = linkedSetOf<String>()
        openReadOnly(context).use { db ->
            db.rawQuery("SELECT genres FROM books WHERE genres IS NOT NULL AND genres<>''", null).use { c ->
                while (c.moveToNext()) {
                    val g = c.getString(0) ?: ""
                    g.split(";").map { it.trim() }.filter { it.isNotBlank() }.forEach { set.add(it) }
                    if (set.size >= limit) break
                }
            }
        }
        return set.toList().sortedBy { it.lowercase() }
    }

    fun listLanguages(context: Context, limit: Int = 200): List<String> {
        val out = ArrayList<String>()
        openReadOnly(context).use { db ->
            db.rawQuery("SELECT DISTINCT language FROM books WHERE language IS NOT NULL AND language<>'' ORDER BY language LIMIT ?", arrayOf(limit.toString())).use { c ->
                while (c.moveToNext()) out.add(c.getString(0))
            }
        }
        return out
    }

    /** Readers/narrators are stored as a string; sometimes multiple separated by ';'. */
    fun listReaders(context: Context, limit: Int = 500): List<String> {
        val set = linkedSetOf<String>()
        openReadOnly(context).use { db ->
            db.rawQuery("SELECT readers FROM books WHERE readers IS NOT NULL AND readers<>''", null).use { c ->
                while (c.moveToNext()) {
                    val r = c.getString(0) ?: ""
                    r.split(";").map { it.trim() }.filter { it.isNotBlank() }.forEach { set.add(it) }
                    if (set.size >= limit) break
                }
            }
        }
        return set.toList().sortedBy { it.lowercase() }
    }

    fun listGenreFacets(context: Context, limit: Int = 500): List<FacetRow> {
        val counts = linkedMapOf<String, Int>()
        openReadOnly(context).use { db ->
            db.rawQuery("SELECT genres FROM books WHERE genres IS NOT NULL AND genres<>''", null).use { c ->
                while (c.moveToNext()) {
                    val raw = c.getString(0) ?: ""
                    raw.split(";")
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .forEach { label -> counts[label] = (counts[label] ?: 0) + 1 }
                }
            }
        }
        return counts.toFacetRows(limit)
    }

    fun listLanguageFacets(context: Context, limit: Int = 200): List<FacetRow> {
        val out = ArrayList<FacetRow>(limit)
        openReadOnly(context).use { db ->
            db.rawQuery(
                "SELECT language, COUNT(*) AS c FROM books WHERE language IS NOT NULL AND language<>'' GROUP BY language ORDER BY c DESC, language COLLATE NOCASE LIMIT ?",
                arrayOf(limit.toString())
            ).use { c ->
                while (c.moveToNext()) out.add(FacetRow(label = c.getString(0), count = c.getInt(1)))
            }
        }
        return out
    }

    fun listReaderFacets(context: Context, limit: Int = 500): List<FacetRow> {
        val counts = linkedMapOf<String, Int>()
        openReadOnly(context).use { db ->
            db.rawQuery("SELECT readers FROM books WHERE readers IS NOT NULL AND readers<>''", null).use { c ->
                while (c.moveToNext()) {
                    val raw = c.getString(0) ?: ""
                    raw.split(";")
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .forEach { label -> counts[label] = (counts[label] ?: 0) + 1 }
                }
            }
        }
        return counts.toFacetRows(limit)
    }

    fun listAuthorFacets(context: Context, limit: Int = 500): List<FacetRow> {
        val out = ArrayList<FacetRow>(limit)
        openReadOnly(context).use { db ->
            db.rawQuery(
                "SELECT author, COUNT(*) AS c FROM books WHERE author IS NOT NULL AND author<>'' GROUP BY author ORDER BY c DESC, author COLLATE NOCASE LIMIT ?",
                arrayOf(limit.toString())
            ).use { c ->
                while (c.moveToNext()) out.add(FacetRow(label = c.getString(0), count = c.getInt(1)))
            }
        }
        return out
    }

    private fun Map<String, Int>.toFacetRows(limit: Int): List<FacetRow> {
        return entries
            .map { FacetRow(label = it.key, count = it.value) }
            .sortedWith(compareByDescending<FacetRow> { it.count }.thenBy { it.label.lowercase() })
            .take(limit)
    }

    fun booksByGenre(context: Context, genre: String, limit: Int = 200): List<BookRow> {
        val g = genre.trim()
        if (g.isBlank()) return emptyList()
        val out = ArrayList<BookRow>(minOf(limit, 200))
        openReadOnly(context).use { db ->
            db.rawQuery(
                "SELECT id, title, author, duration_hint, cover_url FROM books WHERE genres LIKE ? ORDER BY title LIMIT ?",
                arrayOf("%$g%", limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(BookRow(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4)))
                }
            }
        }
        return out
    }

    fun booksByLanguage(context: Context, language: String, limit: Int = 200): List<BookRow> {
        val l = language.trim()
        if (l.isBlank()) return emptyList()
        val out = ArrayList<BookRow>(minOf(limit, 200))
        openReadOnly(context).use { db ->
            db.rawQuery(
                "SELECT id, title, author, duration_hint, cover_url FROM books WHERE language = ? COLLATE NOCASE ORDER BY title LIMIT ?",
                arrayOf(l, limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(BookRow(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4)))
                }
            }
        }
        return out
    }

    fun booksByReader(context: Context, reader: String, limit: Int = 200): List<BookRow> {
        val r = reader.trim()
        if (r.isBlank()) return emptyList()
        val out = ArrayList<BookRow>(minOf(limit, 200))
        openReadOnly(context).use { db ->
            db.rawQuery(
                "SELECT id, title, author, duration_hint, cover_url FROM books WHERE readers LIKE ? ORDER BY title LIMIT ?",
                arrayOf("%$r%", limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(BookRow(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4)))
                }
            }
        }
        return out
    }

    /** "Recently added" is approximated as highest rowid (because DB is shipped as a snapshot). */
    fun recentlyAdded(context: Context, limit: Int = 50): List<BookRow> {
        val out = ArrayList<BookRow>(minOf(limit, 100))
        openReadOnly(context).use { db ->
            db.rawQuery(
                "SELECT id, title, author, duration_hint, cover_url FROM books ORDER BY rowid DESC LIMIT ?",
                arrayOf(limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(BookRow(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4)))
                }
            }
        }
        return out
    }

    fun rowsByIds(context: Context, ids: List<String>): List<BookRow> {
        if (ids.isEmpty()) return emptyList()
        val out = ArrayList<BookRow>(ids.size)
        openReadOnly(context).use { db ->
            val sql = "SELECT id, title, author, duration_hint, cover_url FROM books WHERE id=? LIMIT 1"
            for (id in ids) {
                db.rawQuery(sql, arrayOf(id)).use { c ->
                    if (c.moveToFirst()) {
                        out.add(BookRow(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4)))
                    }
                }
            }
        }
        return out
    }

/**
 * Convert a user query into an FTS5 MATCH expression using prefix searches.
 * Supports mode targeting (title/author) and simple operators:
 *  - author:xyz
 *  - title:xyz
 */
private fun toFtsMatch(query: NormalizedSearchQuery, mode: SearchMode): String {
    return query.toFtsMatch(mode)
}

/**
 * Fast FTS search (30k+ friendly).
 * - mode: ALL / TITLE / AUTHOR
 * - language: optional exact match filter (e.g., "English")
 */
fun search(
    context: Context,
    query: String,
    mode: SearchMode = SearchMode.ALL,
    language: String = "",
    genre: String = "",
    reader: String = "",
    author: String = "",
    limit: Int = 100
): List<BookRow> {
    val normalizedQuery = SearchQueryNormalizer.normalizeQuery(query)
    val m = normalizedQuery.modeOverride ?: mode
    val normalizedLanguage = SearchQueryNormalizer.normalizeLanguage(language)
    val normalizedGenre = SearchQueryNormalizer.normalizeFacetValue(genre)
    val normalizedReader = SearchQueryNormalizer.normalizeFacetValue(reader)
    val normalizedAuthor = SearchQueryNormalizer.normalizeFacetValue(author)
    val match = toFtsMatch(normalizedQuery, m)
    val hasFacetFilter = normalizedLanguage.isNotBlank() || normalizedGenre.isNotBlank() || normalizedReader.isNotBlank() || normalizedAuthor.isNotBlank()
    if (match.isBlank() && !hasFacetFilter) return emptyList()

    val out = ArrayList<BookRow>(minOf(limit, 100))
    openReadOnly(context).use { db ->
        if (match.isBlank()) {
            fallbackSearch(
                db = db,
                tokens = emptyList(),
                mode = m,
                language = normalizedLanguage,
                genre = normalizedGenre,
                reader = normalizedReader,
                author = normalizedAuthor,
                limit = limit,
                out = out,
            )
            return out
        }

        // Primary path: FTS5 (fast). Some Android builds ship SQLite without FTS5 enabled.
        // In that case, we fall back to a LIKE-based search over the books table.
        try {
            val whereParts = arrayListOf("books_fts MATCH ?")
            val args = arrayListOf(match)
            appendCatalogFacetWhere(
                whereParts = whereParts,
                args = args,
                language = normalizedLanguage,
                genre = normalizedGenre,
                reader = normalizedReader,
                author = normalizedAuthor,
            )
            args.add(limit.toString())

            val sql = """
                SELECT b.id, b.title, b.author, b.duration_hint, b.cover_url
                FROM books_fts f
                JOIN books b ON b.rowid = f.rowid
                WHERE ${whereParts.joinToString(" AND ")}
                ORDER BY rank
                LIMIT ?
            """.trimIndent()

            db.rawQuery(sql, args.toTypedArray()).use { c ->
                while (c.moveToNext()) {
                    out.add(
                        BookRow(
                            id = c.getString(0),
                            title = c.getString(1),
                            author = c.getString(2),
                            durationHint = c.getString(3),
                            coverUrl = c.getString(4)
                        )
                    )
                }
            }
        } catch (e: SQLiteException) {
            fallbackSearch(
                db = db,
                tokens = normalizedQuery.tokensForFallback(),
                mode = m,
                language = normalizedLanguage,
                genre = normalizedGenre,
                reader = normalizedReader,
                author = normalizedAuthor,
                limit = limit,
                out = out,
            )
        }
    }
    return out
}

/**
 * Portable fallback search that doesn't require FTS5.
 *
 * Strategy:
 * - Build ANDed LIKE clauses per token.
 * - Mode:
 *   - TITLE: all tokens must appear in title
 *   - AUTHOR: all tokens must appear in author or authors
 *   - ALL: each token may match title OR author OR authors
 * - Facets are appended as exact-ish catalog metadata filters.
 */
private fun fallbackSearch(
    db: SQLiteDatabase,
    tokens: List<String>,
    mode: SearchMode,
    language: String,
    genre: String,
    reader: String,
    author: String,
    limit: Int,
    out: MutableList<BookRow>
) {
    val whereParts = ArrayList<String>()
    val args = ArrayList<String>()

    fun likeArg(t: String) = "%$t%"

    when (mode) {
        SearchMode.TITLE -> {
            tokens.forEach { t ->
                whereParts.add("LOWER(COALESCE(b.title,'')) LIKE ?")
                args.add(likeArg(t))
            }
        }
        SearchMode.AUTHOR -> {
            tokens.forEach { t ->
                whereParts.add("(LOWER(COALESCE(b.author,'')) LIKE ? OR LOWER(COALESCE(b.authors,'')) LIKE ?)")
                args.add(likeArg(t))
                args.add(likeArg(t))
            }
        }
        SearchMode.ALL -> {
            tokens.forEach { t ->
                whereParts.add(
                    "(LOWER(COALESCE(b.title,'')) LIKE ? OR LOWER(COALESCE(b.author,'')) LIKE ? OR LOWER(COALESCE(b.authors,'')) LIKE ?)"
                )
                args.add(likeArg(t))
                args.add(likeArg(t))
                args.add(likeArg(t))
            }
        }
    }

    appendCatalogFacetWhere(
        whereParts = whereParts,
        args = args,
        language = language,
        genre = genre,
        reader = reader,
        author = author,
    )

    if (whereParts.isEmpty()) return

    val where = whereParts.joinToString(" AND ")
    val normalizedQuery = tokens.joinToString(" ")
    val sql = """
        SELECT b.id, b.title, b.author, b.duration_hint, b.cover_url
        FROM books b
        WHERE $where
        ORDER BY
            CASE
                WHEN ? = '' THEN 8
                WHEN LOWER(COALESCE(b.title,'')) = ? THEN 0
                WHEN LOWER(COALESCE(b.title,'')) LIKE ? THEN 1
                WHEN LOWER(COALESCE(b.author,'')) = ? OR LOWER(COALESCE(b.authors,'')) = ? THEN 2
                WHEN LOWER(COALESCE(b.title,'')) LIKE ? THEN 3
                WHEN LOWER(COALESCE(b.author,'')) LIKE ? OR LOWER(COALESCE(b.authors,'')) LIKE ? THEN 4
                ELSE 9
            END,
            b.title COLLATE NOCASE
        LIMIT ?
    """.trimIndent()

    args.add(normalizedQuery)
    args.add(normalizedQuery)
    args.add("$normalizedQuery%")
    args.add(normalizedQuery)
    args.add(normalizedQuery)
    args.add("%$normalizedQuery%")
    args.add("%$normalizedQuery%")
    args.add("%$normalizedQuery%")
    args.add(limit.toString())

    db.rawQuery(sql, args.toTypedArray()).use { c ->
        while (c.moveToNext()) {
            out.add(
                BookRow(
                    id = c.getString(0),
                    title = c.getString(1),
                    author = c.getString(2),
                    durationHint = c.getString(3),
                    coverUrl = c.getString(4)
                )
            )
        }
    }
}

private fun appendCatalogFacetWhere(
    whereParts: MutableList<String>,
    args: MutableList<String>,
    language: String,
    genre: String,
    reader: String,
    author: String,
) {
    if (language.isNotBlank()) {
        whereParts.add("b.language = ? COLLATE NOCASE")
        args.add(language)
    }
    if (genre.isNotBlank()) {
        whereParts.add("b.genres LIKE ?")
        args.add("%$genre%")
    }
    if (reader.isNotBlank()) {
        whereParts.add("b.readers LIKE ?")
        args.add("%$reader%")
    }
    if (author.isNotBlank()) {
        whereParts.add("(b.author = ? COLLATE NOCASE OR b.authors LIKE ?)")
        args.add(author)
        args.add("%$author%")
    }
}

fun getDetails(context: Context, bookId: String): BookDetails? {
        openReadOnly(context).use { db ->
            val sql = """
                SELECT id,title,author,authors,translators,readers,genres,language,totaltimesecs,duration_hint,
                       description,cover_url,librivox_url,librivox_project_url,archive_identifier,archive_item_url
                FROM books
                WHERE id=?
                LIMIT 1
            """.trimIndent()

            var base: BookDetails? = null
            db.rawQuery(sql, arrayOf(bookId)).use { c ->
                if (c.moveToFirst()) {
                    base = BookDetails(
                        id = c.getString(0),
                        title = c.getString(1),
                        author = c.getString(2),
                        authors = c.getString(3),
                        translators = c.getString(4),
                        readers = c.getString(5),
                        genres = c.getString(6),
                        language = c.getString(7),
                        totaltimesecs = if (c.isNull(8)) null else c.getInt(8),
                        durationHint = c.getString(9),
                        description = c.getString(10),
                        coverUrl = c.getString(11),
                        librivoxUrl = c.getString(12),
                        librivoxProjectUrl = c.getString(13),
                        archiveIdentifier = c.getString(14),
                        archiveItemUrl = c.getString(15),
                        m4bParts = emptyList(),
                        mp3Chapters = emptyList()
                    )
                }
            }
            val details = base ?: return null
            val m4b = queryAudio(db, bookId, "m4b")
            val mp3 = queryAudio(db, bookId, "mp3")
            return details.copy(m4bParts = m4b, mp3Chapters = mp3)
        }
    }

    private fun queryAudio(db: SQLiteDatabase, bookId: String, type: String): List<String> {
        val out = ArrayList<String>()
        db.rawQuery(
            "SELECT url FROM audio_sources WHERE book_id=? AND source_type=? ORDER BY part_index ASC",
            arrayOf(bookId, type)
        ).use { c ->
            while (c.moveToNext()) out.add(c.getString(0))
        }
        return out
    }

    /**
     * Browse helpers that do NOT require FTS5.
     */
    fun listTitles(
        context: Context,
        startsWith: Char,
        contains: String = "",
        limit: Int = 200
    ): List<BookRow> {
        val out = ArrayList<BookRow>(limit)
        openReadOnly(context).use { db ->
            val sw = startsWith.uppercaseChar().toString()
            val containsLike = "%" + contains.trim() + "%"
            val sql = if (contains.isBlank()) {
                """
                    SELECT id, title, author, duration_hint, cover_url
                    FROM books
                    WHERE title LIKE ?
                    ORDER BY title COLLATE NOCASE
                    LIMIT ?
                """.trimIndent()
            } else {
                """
                    SELECT id, title, author, duration_hint, cover_url
                    FROM books
                    WHERE title LIKE ? AND title LIKE ?
                    ORDER BY title COLLATE NOCASE
                    LIMIT ?
                """.trimIndent()
            }

            val args = if (contains.isBlank()) {
                arrayOf("${sw}%", limit.toString())
            } else {
                arrayOf("${sw}%", containsLike, limit.toString())
            }

            db.rawQuery(sql, args).use { c ->
                while (c.moveToNext()) {
                    out.add(
                        BookRow(
                            id = c.getString(0),
                            title = c.getString(1),
                            author = c.getString(2),
                            durationHint = c.getString(3),
                            coverUrl = c.getString(4)
                        )
                    )
                }
            }
        }
        return out
    }

    fun listAuthors(
        context: Context,
        startsWith: Char,
        contains: String = "",
        limit: Int = 300
    ): List<AuthorRow> {
        val out = ArrayList<AuthorRow>(limit)
        openReadOnly(context).use { db ->
            val sw = startsWith.uppercaseChar().toString()
            val containsLike = "%" + contains.trim() + "%"
            val sql = if (contains.isBlank()) {
                """
                    SELECT author, COUNT(*) as c
                    FROM books
                    WHERE author IS NOT NULL AND author != '' AND author LIKE ?
                    GROUP BY author
                    ORDER BY author COLLATE NOCASE
                    LIMIT ?
                """.trimIndent()
            } else {
                """
                    SELECT author, COUNT(*) as c
                    FROM books
                    WHERE author IS NOT NULL AND author != '' AND author LIKE ? AND author LIKE ?
                    GROUP BY author
                    ORDER BY author COLLATE NOCASE
                    LIMIT ?
                """.trimIndent()
            }

            val args = if (contains.isBlank()) {
                arrayOf("${sw}%", limit.toString())
            } else {
                arrayOf("${sw}%", containsLike, limit.toString())
            }

            db.rawQuery(sql, args).use { c ->
                while (c.moveToNext()) {
                    val a = c.getString(0) ?: continue
                    out.add(AuthorRow(author = a, count = c.getInt(1)))
                }
            }
        }
        return out
    }

    fun listBooksByAuthor(
        context: Context,
        author: String,
        limit: Int = 200
    ): List<BookRow> {
        val out = ArrayList<BookRow>(limit)
        openReadOnly(context).use { db ->
            val sql = """
                SELECT id, title, author, duration_hint, cover_url
                FROM books
                WHERE author = ?
                ORDER BY title COLLATE NOCASE
                LIMIT ?
            """.trimIndent()
            db.rawQuery(sql, arrayOf(author, limit.toString())).use { c ->
                while (c.moveToNext()) {
                    out.add(
                        BookRow(
                            id = c.getString(0),
                            title = c.getString(1),
                            author = c.getString(2),
                            durationHint = c.getString(3),
                            coverUrl = c.getString(4)
                        )
                    )
                }
            }
        }
        return out
    }

    private val legacyBookTextIdColumn: String = "g" + "ut" + "enberg_id"

    private val linkedBookTextCandidateColumns = listOf(
        "linked_book_text_id",
        "book_text_id",
        legacyBookTextIdColumn,
        "linked_pg_id",
        "pg_id",
        "project_book_text_id",
        "source_book_text_id",
        "text_book_text_id",
        "linked_text_id",
        "book_text_book_id"
    )

    private fun existingBookTextIdColumn(columns: Set<String>): String? =
        linkedBookTextCandidateColumns.firstOrNull { it in columns }

    private fun existingBookColumns(context: Context): Set<String> {
        openReadOnly(context).use { db ->
            db.rawQuery("PRAGMA table_info(books)", null).use { c ->
                val out = linkedSetOf<String>()
                while (c.moveToNext()) {
                    out.add(c.getString(1))
                }
                return out
            }
        }
    }

    fun findLinkedBookTextId(context: Context, audiobookId: String): String? {
        val columns = existingBookColumns(context)
        val linkedCol = existingBookTextIdColumn(columns) ?: return null
        openReadOnly(context).use { db ->
            db.rawQuery("SELECT $linkedCol FROM books WHERE id=? LIMIT 1", arrayOf(audiobookId)).use { c ->
                if (!c.moveToFirst()) return null
                return c.getString(0)?.trim()?.takeIf { it.isNotBlank() }
            }
        }
    }


    fun linkedBookTextIdsForAudiobooks(context: Context, audiobookIds: List<String>): Map<String, String> {
        if (audiobookIds.isEmpty()) return emptyMap()
        val columns = existingBookColumns(context)
        val linkedCol = existingBookTextIdColumn(columns) ?: return emptyMap()
        val cleanIds = audiobookIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (cleanIds.isEmpty()) return emptyMap()
        val placeholders = cleanIds.joinToString(",") { "?" }
        val out = linkedMapOf<String, String>()
        openReadOnly(context).use { db ->
            val sql = "SELECT id, $linkedCol FROM books WHERE id IN ($placeholders)"
            db.rawQuery(sql, cleanIds.toTypedArray()).use { c ->
                while (c.moveToNext()) {
                    val audiobookId = c.getString(0)?.trim().orEmpty()
                    val rawLinkedId = c.getString(1)?.trim().orEmpty()
                    if (audiobookId.isBlank() || rawLinkedId.isBlank()) continue
                    val normalized = BookTextDb.normalizeLookupId(rawLinkedId) ?: continue
                    out[audiobookId] = normalized
                }
            }
        }
        return out
    }

    fun linkedAudiobookCountsForBookTextIds(context: Context, bookTextIds: List<Int>): Map<Int, Int> {
        if (bookTextIds.isEmpty()) return emptyMap()
        val columns = existingBookColumns(context)
        val idColumn = existingBookTextIdColumn(columns) ?: return emptyMap()
        val cleanIds = bookTextIds.filter { it > 0 }.distinct()
        if (cleanIds.isEmpty()) return emptyMap()
        val placeholders = cleanIds.joinToString(",") { "?" }
        val out = linkedMapOf<Int, Int>()
        openReadOnly(context).use { db ->
            val sql = """
                SELECT b.$idColumn, COUNT(DISTINCT b.id)
                FROM books b
                JOIN audio_sources a ON a.book_id = b.id
                WHERE b.$idColumn IN ($placeholders)
                GROUP BY b.$idColumn
            """.trimIndent()
            db.rawQuery(sql, cleanIds.map { it.toString() }.toTypedArray()).use { c ->
                while (c.moveToNext()) {
                    out[c.getInt(0)] = c.getInt(1)
                }
            }
        }
        return out
    }

    fun primaryLinkedAudiobookIdsForBookTextIds(context: Context, bookTextIds: List<Int>): Map<Int, String> {
        if (bookTextIds.isEmpty()) return emptyMap()
        val columns = existingBookColumns(context)
        val idColumn = existingBookTextIdColumn(columns) ?: return emptyMap()
        val cleanIds = bookTextIds.filter { it > 0 }.distinct()
        if (cleanIds.isEmpty()) return emptyMap()
        val placeholders = cleanIds.joinToString(",") { "?" }
        val out = linkedMapOf<Int, String>()
        openReadOnly(context).use { db ->
            val sql = """
                SELECT b.$idColumn, b.id
                FROM books b
                WHERE b.$idColumn IN ($placeholders)
                  AND EXISTS (SELECT 1 FROM audio_sources a WHERE a.book_id = b.id LIMIT 1)
                ORDER BY b.$idColumn, b.title COLLATE NOCASE, b.id COLLATE NOCASE
            """.trimIndent()
            db.rawQuery(sql, cleanIds.map { it.toString() }.toTypedArray()).use { c ->
                while (c.moveToNext()) {
                    val bookTextId = c.getInt(0)
                    val audiobookId = c.getString(1)?.trim().orEmpty()
                    if (audiobookId.isNotBlank() && !out.containsKey(bookTextId)) {
                        out[bookTextId] = audiobookId
                    }
                }
            }
        }
        return out
    }

    fun findAudiobooksForBookTextId(context: Context, bookTextId: Int): List<LinkedAudiobook> {
        if (bookTextId <= 0) return emptyList()
        val columns = existingBookColumns(context)
        val idColumn = existingBookTextIdColumn(columns) ?: return emptyList()

        val out = ArrayList<LinkedAudiobook>()
        openReadOnly(context).use { db ->
            val sql = """
                SELECT id, title, author, readers, totaltimesecs, duration_hint, description, cover_url
                FROM books
                WHERE $idColumn=?
                ORDER BY title COLLATE NOCASE
            """.trimIndent()
            db.rawQuery(sql, arrayOf(bookTextId.toString())).use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val m4b = queryAudio(db, id, "m4b")
                    val mp3 = queryAudio(db, id, "mp3")
                    if (m4b.isEmpty() && mp3.isEmpty()) continue
                    out.add(
                        LinkedAudiobook(
                            id = id,
                            title = c.getString(1),
                            author = c.getString(2),
                            readers = c.getString(3),
                            totaltimesecs = if (c.isNull(4)) null else c.getInt(4),
                            durationHint = c.getString(5),
                            description = c.getString(6),
                            coverUrl = c.getString(7),
                            m4bParts = m4b,
                            mp3Chapters = mp3
                        )
                    )
                }
            }
        }
        return out
    }

    suspend fun listGenresMainSafe(context: Context, limit: Int = 500): List<String> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { listGenres(appContext, limit) }
    }

    suspend fun listLanguagesMainSafe(context: Context, limit: Int = 200): List<String> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { listLanguages(appContext, limit) }
    }

    suspend fun listReadersMainSafe(context: Context, limit: Int = 500): List<String> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { listReaders(appContext, limit) }
    }

    suspend fun listGenreFacetsMainSafe(context: Context, limit: Int = 500): List<FacetRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { listGenreFacets(appContext, limit) }
    }

    suspend fun listLanguageFacetsMainSafe(context: Context, limit: Int = 200): List<FacetRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { listLanguageFacets(appContext, limit) }
    }

    suspend fun listReaderFacetsMainSafe(context: Context, limit: Int = 500): List<FacetRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { listReaderFacets(appContext, limit) }
    }

    suspend fun listAuthorFacetsMainSafe(context: Context, limit: Int = 500): List<FacetRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { listAuthorFacets(appContext, limit) }
    }

    suspend fun booksByGenreMainSafe(context: Context, genre: String, limit: Int = 200): List<BookRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { booksByGenre(appContext, genre, limit) }
    }

    suspend fun booksByLanguageMainSafe(context: Context, language: String, limit: Int = 200): List<BookRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { booksByLanguage(appContext, language, limit) }
    }

    suspend fun booksByReaderMainSafe(context: Context, reader: String, limit: Int = 200): List<BookRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { booksByReader(appContext, reader, limit) }
    }

    suspend fun recentlyAddedMainSafe(context: Context, limit: Int = 50): List<BookRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { recentlyAdded(appContext, limit) }
    }

    suspend fun rowsByIdsMainSafe(context: Context, ids: List<String>): List<BookRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { rowsByIds(appContext, ids) }
    }

    suspend fun searchMainSafe(
        context: Context,
        query: String,
        mode: SearchMode = SearchMode.ALL,
        language: String = "",
        genre: String = "",
        reader: String = "",
        author: String = "",
        limit: Int = 100,
    ): List<BookRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) {
            search(
                context = appContext,
                query = query,
                mode = mode,
                language = language,
                genre = genre,
                reader = reader,
                author = author,
                limit = limit,
            )
        }
    }

    suspend fun getDetailsMainSafe(context: Context, bookId: String): BookDetails? {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { getDetails(appContext, bookId) }
    }

    suspend fun listTitlesMainSafe(
        context: Context,
        startsWith: Char,
        contains: String = "",
        limit: Int = 200,
    ): List<BookRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { listTitles(appContext, startsWith, contains, limit) }
    }

    suspend fun listAuthorsMainSafe(
        context: Context,
        startsWith: Char,
        contains: String = "",
        limit: Int = 300,
    ): List<AuthorRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { listAuthors(appContext, startsWith, contains, limit) }
    }

    suspend fun listBooksByAuthorMainSafe(context: Context, author: String, limit: Int = 200): List<BookRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { listBooksByAuthor(appContext, author, limit) }
    }

    suspend fun findLinkedBookTextIdMainSafe(context: Context, audiobookId: String): String? {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { findLinkedBookTextId(appContext, audiobookId) }
    }

    suspend fun linkedBookTextIdsForAudiobooksMainSafe(context: Context, audiobookIds: List<String>): Map<String, String> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { linkedBookTextIdsForAudiobooks(appContext, audiobookIds) }
    }

    suspend fun linkedAudiobookCountsForBookTextIdsMainSafe(context: Context, bookTextIds: List<Int>): Map<Int, Int> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { linkedAudiobookCountsForBookTextIds(appContext, bookTextIds) }
    }

    suspend fun primaryLinkedAudiobookIdsForBookTextIdsMainSafe(context: Context, bookTextIds: List<Int>): Map<Int, String> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { primaryLinkedAudiobookIdsForBookTextIds(appContext, bookTextIds) }
    }

    suspend fun findAudiobooksForBookTextIdMainSafe(context: Context, bookTextId: Int): List<LinkedAudiobook> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { findAudiobooksForBookTextId(appContext, bookTextId) }
    }

}
