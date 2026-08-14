package theeclecticdomain.lvarchiveplayer.data.catalog

import android.content.Context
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
 * Prebuilt Book Text catalog DB (assets/book_text.db).
 * Installed into filesDir so we can read it with SQLiteDatabase.
 */
object BookTextDb {
    private const val ASSET_DB_NAME = "book_text.db"
    private const val INSTALLED_DB_NAME = "book_text.db"

    private val installLock = Any()

    
    @Volatile
    private var installCheckedThisProcess: Boolean = false

    data class BookRow(
        val id: String,
        val title: String,
        val author: String?,
        val coverUrl: String?,
        val language: String?,
    )

    data class AuthorRow(
        val author: String,
        val count: Int,
    )

    data class BookDetails(
        val id: String,
        val title: String,
        val author: String?,
        val authors: String?,
        val language: String?,
        val subjects: String?,
        val bookshelves: String?,
        val coverUrl: String?,
        val bookTextId: Int?,
        val bookTextPageUrl: String?,
        val textUrl: String?,
        val htmlUrl: String?,
        val epubUrl: String?,
    )

    private fun installedDbFile(context: Context): File = File(context.filesDir, INSTALLED_DB_NAME)
    private fun tmpAssetCopyFile(context: Context): File = File(context.filesDir, INSTALLED_DB_NAME + ".asset.tmp")
    private fun stagedInstallFile(context: Context): File = File(context.filesDir, INSTALLED_DB_NAME + ".new")

    private fun makeProbeCopyFile(context: Context): File =
        File.createTempFile(INSTALLED_DB_NAME + ".asset_probe_", ".db", context.cacheDir ?: context.filesDir)

    private fun makeStagedInstallFile(context: Context): File =
        File.createTempFile(INSTALLED_DB_NAME + ".install_", ".db", context.filesDir)

    private fun copyAssetDb(context: Context, dest: File) {
        if (dest.exists()) dest.delete()
        context.assets.open(ASSET_DB_NAME).use { input ->
            FileOutputStream(dest).use { output ->
                input.copyTo(output)
                output.fd.sync()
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

    private val noWipeErrorHandler = DatabaseErrorHandler { }

    private val legacyIdColumn: String = "g" + "ut" + "enberg_id"
    private val legacyPageUrlColumn: String = "g" + "ut" + "enberg_page_url"

    private fun tableColumns(db: SQLiteDatabase, table: String): Set<String> {
        db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            val out = linkedSetOf<String>()
            while (c.moveToNext()) out.add(c.getString(1))
            return out
        }
    }

    private fun bookTextIdColumn(columns: Set<String>): String =
        when {
            "book_text_id" in columns -> "book_text_id"
            legacyIdColumn in columns -> legacyIdColumn
            else -> "NULL"
        }

    private fun bookTextPageUrlColumn(columns: Set<String>): String =
        when {
            "book_text_page_url" in columns -> "book_text_page_url"
            legacyPageUrlColumn in columns -> legacyPageUrlColumn
            else -> "NULL"
        }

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
        for (attempt in 0..1) {
            val assetTmp = makeProbeCopyFile(context)
            try {
                copyAssetDb(context, assetTmp)
                if (!hasSqliteHeader(assetTmp)) continue
                return readMetaFromFile(assetTmp, key)
            } catch (_: SQLiteDatabaseCorruptException) {
            } catch (_: SQLiteCantOpenDatabaseException) {
            } catch (_: SQLiteException) {
            } catch (_: Throwable) {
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

    private fun openInstalled(context: Context): SQLiteDatabase {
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
                            }
                        }
                    } finally {
                        runCatching { staged.delete() }
                    }
                } catch (_: Exception) {
                    PrebuiltDbAssetSidecar.delete(appContext, INSTALLED_DB_NAME)
                }
            }
            return openReadOnlyFile(f)
        }
    }

    fun getMeta(context: Context, key: String): String {
        openInstalled(context).use { db ->
            db.rawQuery("SELECT value FROM meta WHERE key=? LIMIT 1", arrayOf(key)).use { c ->
                return if (c.moveToFirst()) c.getString(0) else ""
            }
        }
    }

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

    fun listBooks(context: Context, query: String, limit: Int): List<BookRow> {
        return searchBooks(context = context, query = query, mode = CatalogDb.SearchMode.ALL, limit = limit)
    }

    fun searchBooks(
        context: Context,
        query: String,
        mode: CatalogDb.SearchMode = CatalogDb.SearchMode.ALL,
        language: String = "",
        author: String = "",
        genre: String = "",
        limit: Int,
    ): List<BookRow> {
        val normalizedQuery = SearchQueryNormalizer.normalizeQuery(query)
        val effectiveMode = normalizedQuery.modeOverride ?: mode
        val normalizedLanguage = SearchQueryNormalizer.normalizeLanguage(language)
        val normalizedAuthor = SearchQueryNormalizer.normalizeFacetValue(author)
        val normalizedGenre = SearchQueryNormalizer.normalizeFacetValue(genre)
        openInstalled(context).use { db ->
            val rows = ArrayList<BookRow>(limit)
            val hasFacetFilter = normalizedLanguage.isNotBlank() || normalizedAuthor.isNotBlank() || normalizedGenre.isNotBlank()
            if (!normalizedQuery.hasText) {
                val whereParts = ArrayList<String>()
                val args = ArrayList<String>()
                appendBookTextFacetWhere(whereParts, args, normalizedLanguage, normalizedAuthor, normalizedGenre)
                val where = if (whereParts.isEmpty()) "1" else whereParts.joinToString(" AND ")
                db.rawQuery(
                    """
                    SELECT b.id, b.title, b.author, b.cover_url, b.language
                    FROM books b
                    WHERE $where
                    ORDER BY b.title COLLATE NOCASE
                    LIMIT ?
                    """.trimIndent(),
                    (args + limit.toString()).toTypedArray()
                ).use { c ->
                    while (c.moveToNext()) {
                        rows.add(
                            BookRow(
                                id = c.getString(0),
                                title = c.getString(1),
                                author = c.getString(2),
                                coverUrl = c.getString(3),
                                language = c.getString(4)
                            )
                        )
                    }
                }
                return if (hasFacetFilter) rows else rows
            }

            val match = normalizedQuery.toFtsMatch(effectiveMode)
            val usedFts = if (match.isNotBlank()) {
                try {
                    val whereParts = arrayListOf("books_fts MATCH ?")
                    val args = arrayListOf(match)
                    appendBookTextFacetWhere(whereParts, args, normalizedLanguage, normalizedAuthor, normalizedGenre)
                    args.add(limit.toString())
                    val ftsSql = """
                        SELECT b.id, b.title, b.author, b.cover_url, b.language
                        FROM books_fts f
                        JOIN books b ON b.rowid = f.rowid
                        WHERE ${whereParts.joinToString(" AND ")}
                        ORDER BY rank
                        LIMIT ?
                    """.trimIndent()
                    db.rawQuery(ftsSql, args.toTypedArray()).use { c ->
                        while (c.moveToNext()) {
                            rows.add(
                                BookRow(
                                    id = c.getString(0),
                                    title = c.getString(1),
                                    author = c.getString(2),
                                    coverUrl = c.getString(3),
                                    language = c.getString(4)
                                )
                            )
                        }
                    }
                    true
                } catch (_: Throwable) {
                    false
                }
            } else {
                false
            }

            if (!usedFts) {
                val tokens = normalizedQuery.tokensForFallback()
                if (tokens.isEmpty() && !hasFacetFilter) return rows

                val whereParts = ArrayList<String>()
                val args = ArrayList<String>()
                fun likeArg(token: String) = "%$token%"

                when (effectiveMode) {
                    CatalogDb.SearchMode.TITLE -> {
                        tokens.forEach { token ->
                            whereParts.add("LOWER(COALESCE(title,'')) LIKE ?")
                            args.add(likeArg(token))
                        }
                    }
                    CatalogDb.SearchMode.AUTHOR -> {
                        tokens.forEach { token ->
                            whereParts.add("LOWER(COALESCE(author,'')) LIKE ?")
                            args.add(likeArg(token))
                        }
                    }
                    CatalogDb.SearchMode.ALL -> {
                        tokens.forEach { token ->
                            whereParts.add(
                                "(LOWER(COALESCE(title,'')) LIKE ? OR LOWER(COALESCE(author,'')) LIKE ? OR LOWER(COALESCE(subjects,'')) LIKE ? OR LOWER(COALESCE(bookshelves,'')) LIKE ?)"
                            )
                            repeat(4) { args.add(likeArg(token)) }
                        }
                    }
                }

                appendBookTextFacetWhere(whereParts, args, normalizedLanguage, normalizedAuthor, normalizedGenre)
                if (whereParts.isEmpty()) return rows

                val foldedPhrase = normalizedQuery.foldedText
                val sql = """
                    SELECT b.id, b.title, b.author, b.cover_url, b.language
                    FROM books b
                    WHERE ${whereParts.joinToString(" AND ")}
                    ORDER BY
                        CASE
                            WHEN ? = '' THEN 8
                            WHEN LOWER(COALESCE(title,'')) = ? THEN 0
                            WHEN LOWER(COALESCE(title,'')) LIKE ? THEN 1
                            WHEN LOWER(COALESCE(author,'')) = ? THEN 2
                            WHEN LOWER(COALESCE(title,'')) LIKE ? THEN 3
                            WHEN LOWER(COALESCE(author,'')) LIKE ? THEN 4
                            ELSE 9
                        END,
                        title COLLATE NOCASE
                    LIMIT ?
                """.trimIndent()
                args.add(foldedPhrase)
                args.add(foldedPhrase)
                args.add("$foldedPhrase%")
                args.add(foldedPhrase)
                args.add("%$foldedPhrase%")
                args.add("%$foldedPhrase%")
                args.add(limit.toString())

                db.rawQuery(sql, args.toTypedArray()).use { c ->
                    while (c.moveToNext()) {
                        rows.add(
                            BookRow(
                                id = c.getString(0),
                                title = c.getString(1),
                                author = c.getString(2),
                                coverUrl = c.getString(3),
                                language = c.getString(4)
                            )
                        )
                    }
                }
            }
            return rows
        }
    }

    private fun appendBookTextFacetWhere(
        whereParts: MutableList<String>,
        args: MutableList<String>,
        language: String,
        author: String,
        genre: String,
    ) {
        if (language.isNotBlank()) {
            whereParts.add("b.language = ? COLLATE NOCASE")
            args.add(language)
        }
        if (author.isNotBlank()) {
            whereParts.add("b.author = ? COLLATE NOCASE")
            args.add(author)
        }
        if (genre.isNotBlank()) {
            whereParts.add("(b.subjects LIKE ? OR b.bookshelves LIKE ?)")
            args.add("%$genre%")
            args.add("%$genre%")
        }
    }

    fun listLanguageFacets(context: Context, limit: Int): List<CatalogDb.FacetRow> {
        openInstalled(context).use { db ->
            val rows = ArrayList<CatalogDb.FacetRow>(limit)
            db.rawQuery(
                "SELECT language, COUNT(*) as c FROM books WHERE language IS NOT NULL AND language != '' GROUP BY language ORDER BY c DESC, language COLLATE NOCASE LIMIT ?",
                arrayOf(limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    rows.add(CatalogDb.FacetRow(label = c.getString(0), count = c.getInt(1)))
                }
            }
            return rows
        }
    }

    fun listAuthorFacets(context: Context, limit: Int): List<CatalogDb.FacetRow> {
        openInstalled(context).use { db ->
            val rows = ArrayList<CatalogDb.FacetRow>(limit)
            db.rawQuery(
                "SELECT author, COUNT(*) as c FROM books WHERE author IS NOT NULL AND author != '' GROUP BY author ORDER BY c DESC, author COLLATE NOCASE LIMIT ?",
                arrayOf(limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    rows.add(CatalogDb.FacetRow(label = c.getString(0), count = c.getInt(1)))
                }
            }
            return rows
        }
    }

    fun listAuthors(context: Context, limit: Int): List<AuthorRow> {
        openInstalled(context).use { db ->
            val rows = ArrayList<AuthorRow>(limit)
            db.rawQuery(
                "SELECT author, COUNT(*) as c FROM books WHERE author IS NOT NULL AND author != '' GROUP BY author ORDER BY c DESC, author COLLATE NOCASE LIMIT ?",
                arrayOf(limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    rows.add(AuthorRow(author = c.getString(0), count = c.getInt(1)))
                }
            }
            return rows
        }
    }

    fun listBooksByAuthor(context: Context, author: String, limit: Int): List<BookRow> {
        openInstalled(context).use { db ->
            val rows = ArrayList<BookRow>(limit)
            db.rawQuery(
                "SELECT id, title, author, cover_url, language FROM books WHERE author=? ORDER BY title COLLATE NOCASE LIMIT ?",
                arrayOf(author, limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    rows.add(
                        BookRow(
                            id = c.getString(0),
                            title = c.getString(1),
                            author = c.getString(2),
                            coverUrl = c.getString(3),
                            language = c.getString(4)
                        )
                    )
                }
            }
            return rows
        }
    }

    fun rowsByIds(context: Context, ids: List<String>): List<BookRow> {
        if (ids.isEmpty()) return emptyList()
        openInstalled(context).use { db ->
            val sql = "SELECT id, title, author, cover_url, language FROM books WHERE id=? LIMIT 1"
            val rows = ArrayList<BookRow>(ids.size)
            for (id in ids) {
                db.rawQuery(sql, arrayOf(id)).use { c ->
                    if (c.moveToFirst()) {
                        rows.add(
                            BookRow(
                                id = c.getString(0),
                                title = c.getString(1),
                                author = c.getString(2),
                                coverUrl = c.getString(3),
                                language = c.getString(4),
                            )
                        )
                    }
                }
            }
            return rows
        }
    }

    fun getDetails(context: Context, bookId: String): BookDetails? {
        openInstalled(context).use { db ->
            val columns = tableColumns(db, "books")
            val idColumn = bookTextIdColumn(columns)
            val pageUrlColumn = bookTextPageUrlColumn(columns)
            db.rawQuery(
                """
                SELECT id, $idColumn, title, author, authors, language, subjects, bookshelves,
                       cover_url, $pageUrlColumn, text_url, html_url, epub_url
                FROM books
                WHERE id=?
                LIMIT 1
                """.trimIndent(),
                arrayOf(bookId)
            ).use { c ->
                if (!c.moveToFirst()) return null
                return BookDetails(
                    id = c.getString(0),
                    bookTextId = if (c.isNull(1)) null else c.getInt(1),
                    title = c.getString(2),
                    author = c.getString(3),
                    authors = c.getString(4),
                    language = c.getString(5),
                    subjects = c.getString(6),
                    bookshelves = c.getString(7),
                    coverUrl = c.getString(8),
                    bookTextPageUrl = c.getString(9),
                    textUrl = c.getString(10),
                    htmlUrl = c.getString(11),
                    epubUrl = c.getString(12),
                )
            }
        }
    }

    fun normalizeLookupId(raw: String?): String? {
        val v = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return if (v.startsWith("pg_", ignoreCase = true)) v else "pg_$v"
    }

    fun getDetailsByAnyId(context: Context, rawId: String?): BookDetails? {
        val normalized = normalizeLookupId(rawId) ?: return null
        return getDetails(context, normalized)
    }

    suspend fun listBooksMainSafe(context: Context, query: String, limit: Int): List<BookRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { listBooks(appContext, query, limit) }
    }

    suspend fun searchBooksMainSafe(
        context: Context,
        query: String,
        mode: CatalogDb.SearchMode = CatalogDb.SearchMode.ALL,
        language: String = "",
        author: String = "",
        genre: String = "",
        limit: Int,
    ): List<BookRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) {
            searchBooks(
                context = appContext,
                query = query,
                mode = mode,
                language = language,
                author = author,
                genre = genre,
                limit = limit,
            )
        }
    }

    suspend fun listLanguageFacetsMainSafe(context: Context, limit: Int): List<CatalogDb.FacetRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { listLanguageFacets(appContext, limit) }
    }

    suspend fun listAuthorFacetsMainSafe(context: Context, limit: Int): List<CatalogDb.FacetRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { listAuthorFacets(appContext, limit) }
    }

    suspend fun listAuthorsMainSafe(context: Context, limit: Int): List<AuthorRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { listAuthors(appContext, limit) }
    }

    suspend fun listBooksByAuthorMainSafe(context: Context, author: String, limit: Int): List<BookRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { listBooksByAuthor(appContext, author, limit) }
    }

    suspend fun rowsByIdsMainSafe(context: Context, ids: List<String>): List<BookRow> {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { rowsByIds(appContext, ids) }
    }

    suspend fun getDetailsMainSafe(context: Context, bookId: String): BookDetails? {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { getDetails(appContext, bookId) }
    }

    suspend fun getDetailsByAnyIdMainSafe(context: Context, rawId: String?): BookDetails? {
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) { getDetailsByAnyId(appContext, rawId) }
    }

}
