package theeclecticdomain.lvarchiveplayer.search

import android.content.Context
import theeclecticdomain.lvarchiveplayer.core.AppPrefs
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogDb
import theeclecticdomain.lvarchiveplayer.data.catalog.BookTextDb
import theeclecticdomain.lvarchiveplayer.navigation.LibraryMediaFilter
import theeclecticdomain.lvarchiveplayer.navigation.UnifiedSearchRow
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Data-layer entry point for the unified offline catalog search experience.
 *
 * The repository owns the blocking SQLite work and exposes main-safe suspend APIs to
 * the ViewModel. Keeping this logic out of Compose prevents recomposition from doing
 * database work and gives search one place to evolve ranking, facets, and caching.
 */
internal class SearchRepository(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext: Context = context.applicationContext

    suspend fun search(request: SearchRequest): SearchResponse = withContext(ioDispatcher) {
        val input = SearchQueryNormalizer.normalizeInput(
            query = request.query,
            language = request.languageFilter,
            selectedMode = request.searchMode,
            mediaFilter = request.mediaFilter,
            genre = request.genreFilter,
            reader = request.readerFilter,
            author = request.authorFilter,
        )
        val rows = integratedLibrarySearch(input = input, limitPerType = request.limitPerType)
        SearchResponse(rows = rows)
    }


    suspend fun loadRecentSearches(): List<String> = withContext(ioDispatcher) {
        AppPrefs.recentSearches(appContext)
    }

    suspend fun rememberRecentSearch(query: String): List<String> = withContext(ioDispatcher) {
        AppPrefs.pushRecentSearch(appContext, query)
        AppPrefs.recentSearches(appContext)
    }

    suspend fun clearRecentSearches(): List<String> = withContext(ioDispatcher) {
        AppPrefs.clearRecentSearches(appContext)
        emptyList()
    }

    suspend fun loadFacets(mediaFilter: LibraryMediaFilter): SearchFacetsState = withContext(ioDispatcher) {
        val includeAudiobooks = mediaFilter != LibraryMediaFilter.BOOKS
        val includeBooks = mediaFilter != LibraryMediaFilter.AUDIOBOOKS

        val genres = if (includeAudiobooks) {
            CatalogDb.listGenreFacetsMainSafe(appContext, limit = FacetLimit)
                .map { it.toSearchFacetOption() }
        } else {
            emptyList()
        }

        val readers = if (includeAudiobooks) {
            CatalogDb.listReaderFacetsMainSafe(appContext, limit = FacetLimit)
                .map { it.toSearchFacetOption() }
        } else {
            emptyList()
        }

        val languageRows = mutableListOf<CatalogDb.FacetRow>()
        if (includeAudiobooks) {
            languageRows += CatalogDb.listLanguageFacetsMainSafe(appContext, limit = FacetLimit)
        }
        if (includeBooks) {
            languageRows += BookTextDb.listLanguageFacetsMainSafe(appContext, limit = FacetLimit)
        }
        val languages = mergeFacetRows(languageRows, FacetLimit)

        val authorRows = mutableListOf<CatalogDb.FacetRow>()
        if (includeAudiobooks) {
            authorRows += CatalogDb.listAuthorFacetsMainSafe(appContext, limit = FacetLimit)
        }
        if (includeBooks) {
            authorRows += BookTextDb.listAuthorFacetsMainSafe(appContext, limit = FacetLimit)
        }
        val authors = mergeFacetRows(authorRows, FacetLimit)

        SearchFacetsState(
            genres = genres,
            languages = languages,
            readers = readers,
            authors = authors,
        )
    }

    private suspend fun integratedLibrarySearch(
        input: NormalizedSearchInput,
        limitPerType: Int = 60,
    ): List<UnifiedSearchRow> {
        val out = ArrayList<UnifiedSearchRow>()
        val normalizedQuery = input.query
        val effectiveSearchMode = input.effectiveMode
        val mediaFilter = input.mediaFilter

        val audiobookRows = if (mediaFilter != LibraryMediaFilter.BOOKS) {
            CatalogDb.searchMainSafe(
                context = appContext,
                query = normalizedQuery.text,
                mode = effectiveSearchMode,
                language = input.language,
                genre = input.genre,
                reader = input.reader,
                author = input.author,
                limit = limitPerType,
            )
        } else {
            emptyList()
        }
        val linkedBookIdsByAudiobookId = CatalogDb.linkedBookTextIdsForAudiobooksMainSafe(
            context = appContext,
            audiobookIds = audiobookRows.map { it.id },
        )
        val linkedBookRowsById = BookTextDb.rowsByIdsMainSafe(
            context = appContext,
            ids = linkedBookIdsByAudiobookId.values.distinct(),
        ).associateBy { it.id }

        audiobookRows.forEachIndexed { index, row ->
            val linkedBookId = linkedBookIdsByAudiobookId[row.id]
            val linkedBookRow = linkedBookId?.let { linkedBookRowsById[it] }
            val badges = buildList {
                add("LibriVox")
                add("Audiobook")
                if (linkedBookRow != null) add("Paired")
            }
            val metaBits = buildList {
                row.durationHint?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
            out += UnifiedSearchRow(
                kind = LibraryMediaFilter.AUDIOBOOKS,
                id = row.id,
                title = row.title,
                subtitle = row.author,
                meta = metaBits.joinToString(" · ").takeIf { it.isNotBlank() },
                coverUrl = row.coverUrl,
                fallbackIdentifier = row.id,
                badges = badges,
                discoveryText = linkedBookRow?.title
                    ?.takeIf { it.isNotBlank() }
                    ?.let { "Paired Book Text book available" },
                searchRank = index,
                readBookId = linkedBookId,
                listenAudiobookId = row.id,
                canDownload = true,
            )
        }

        val bookRows = if (mediaFilter != LibraryMediaFilter.AUDIOBOOKS && input.reader.isBlank()) {
            BookTextDb.searchBooksMainSafe(
                context = appContext,
                query = normalizedQuery.text,
                mode = effectiveSearchMode,
                language = input.language,
                author = input.author,
                genre = input.genre,
                limit = limitPerType,
            )
        } else {
            emptyList()
        }
        val bookTextIds = bookRows.mapNotNull { it.id.removePrefix("pg_").toIntOrNull() }
        val audiobookCountsByBookTextId = CatalogDb.linkedAudiobookCountsForBookTextIdsMainSafe(
            context = appContext,
            bookTextIds = bookTextIds,
        )
        val primaryAudiobookIdsByBookTextId = CatalogDb.primaryLinkedAudiobookIdsForBookTextIdsMainSafe(
            context = appContext,
            bookTextIds = bookTextIds,
        )

        bookRows.forEachIndexed { index, row ->
            val bookTextId = row.id.removePrefix("pg_").toIntOrNull()
            val linkedCount = bookTextId?.let { audiobookCountsByBookTextId[it] } ?: 0
            val badges = buildList {
                add("Book Text")
                add("Book")
                if (linkedCount > 0) add("Paired")
            }
            val metaBits = buildList {
                row.language?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
            val discoveryText = when {
                linkedCount > 1 -> "$linkedCount paired LibriVox recordings available"
                linkedCount == 1 -> "Paired LibriVox recording available"
                else -> null
            }
            out += UnifiedSearchRow(
                kind = LibraryMediaFilter.BOOKS,
                id = row.id,
                title = row.title,
                subtitle = row.author,
                meta = metaBits.joinToString(" · ").takeIf { it.isNotBlank() },
                coverUrl = row.coverUrl,
                fallbackIdentifier = row.id,
                badges = badges,
                discoveryText = discoveryText,
                searchRank = index,
                readBookId = row.id,
                listenAudiobookId = bookTextId?.let { primaryAudiobookIdsByBookTextId[it] },
                canDownload = true,
            )
        }

        return when (mediaFilter) {
            LibraryMediaFilter.AUDIOBOOKS,
            LibraryMediaFilter.BOOKS -> out
            LibraryMediaFilter.ALL -> out.sortedWith(
                compareByDescending<UnifiedSearchRow> { "Paired" in it.badges }
                    .thenBy { relevanceBucket(normalizedQuery, it) }
                    .thenBy { it.searchRank }
                    .thenBy { it.kind != LibraryMediaFilter.AUDIOBOOKS }
                    .thenBy { SearchQueryNormalizer.foldForSearch(it.title) },
            )
        }
    }

    private fun relevanceBucket(query: NormalizedSearchQuery, row: UnifiedSearchRow): Int {
        if (!query.hasText) return 50
        val q = query.foldedText
        val title = SearchQueryNormalizer.foldForSearch(row.title)
        val subtitle = SearchQueryNormalizer.foldForSearch(row.subtitle)
        return when {
            title == q -> 0
            title.startsWith(q) -> 1
            subtitle == q -> 2
            subtitle.startsWith(q) -> 3
            query.tokens.all { title.contains(it) } -> 4
            query.tokens.all { subtitle.contains(it) } -> 5
            else -> 20
        }
    }

    private fun mergeFacetRows(rows: List<CatalogDb.FacetRow>, limit: Int): List<SearchFacetOption> {
        if (rows.isEmpty()) return emptyList()
        return rows
            .groupBy { SearchQueryNormalizer.foldForSearch(it.label) }
            .values
            .mapNotNull { grouped ->
                val label = grouped.maxByOrNull { it.count }?.label?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                SearchFacetOption(label = label, count = grouped.sumOf { it.count })
            }
            .sortedWith(compareByDescending<SearchFacetOption> { it.count }.thenBy { SearchQueryNormalizer.foldForSearch(it.label) })
            .take(limit)
    }

    private fun CatalogDb.FacetRow.toSearchFacetOption(): SearchFacetOption {
        return SearchFacetOption(label = label, count = count)
    }

    private companion object {
        const val FacetLimit = 28
    }
}

internal data class SearchRequest(
    val query: String,
    val searchMode: CatalogDb.SearchMode,
    val mediaFilter: LibraryMediaFilter,
    val languageFilter: String,
    val genreFilter: String = "",
    val readerFilter: String = "",
    val authorFilter: String = "",
    val limitPerType: Int = 60,
)

internal data class SearchResponse(
    val rows: List<UnifiedSearchRow>,
)
