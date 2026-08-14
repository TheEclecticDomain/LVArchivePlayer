package theeclecticdomain.lvarchiveplayer.search

import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogDb
import theeclecticdomain.lvarchiveplayer.navigation.LibraryMediaFilter
import java.text.Normalizer
import java.util.Locale

/**
 * Single normalization path for catalog search input.
 *
 * Keep raw UI text in the ViewModel, but use this object for every decision that
 * affects whether a search should run, what gets sent to SQLite/FTS, and how
 * results are ranked. That keeps trailing spaces, repeated spaces, case changes,
 * facets, and title:/author: prefixes from behaving differently in each layer.
 */
internal object SearchQueryNormalizer {
    private val PrefixRegex = Regex("^\\s*(author|title)\\s*:\\s*", RegexOption.IGNORE_CASE)
    private val WhitespaceRegex = Regex("\\s+")
    private val CombiningMarkRegex = Regex("\\p{M}+")
    private val TokenBreakRegex = Regex("[^a-z0-9]+")

    fun normalizeInput(
        query: String,
        language: String,
        selectedMode: CatalogDb.SearchMode,
        mediaFilter: LibraryMediaFilter,
        genre: String = "",
        reader: String = "",
        author: String = "",
    ): NormalizedSearchInput {
        val normalizedQuery = normalizeQuery(query)
        return NormalizedSearchInput(
            query = normalizedQuery,
            language = normalizeFacetValue(language),
            selectedMode = selectedMode,
            mediaFilter = mediaFilter,
            genre = normalizeFacetValue(genre),
            reader = normalizeFacetValue(reader),
            author = normalizeFacetValue(author),
        )
    }

    fun normalizeQuery(raw: String): NormalizedSearchQuery {
        var compact = collapseWhitespace(raw)
        var modeOverride: CatalogDb.SearchMode? = null

        val prefix = PrefixRegex.find(compact)
        if (prefix != null) {
            modeOverride = when (prefix.groupValues[1].lowercase(Locale.ROOT)) {
                "author" -> CatalogDb.SearchMode.AUTHOR
                "title" -> CatalogDb.SearchMode.TITLE
                else -> null
            }
            compact = collapseWhitespace(compact.substring(prefix.range.last + 1))
        }

        val folded = foldForSearch(compact)
        val tokens = folded
            .replace(TokenBreakRegex, " ")
            .trim()
            .split(WhitespaceRegex)
            .filter { it.isNotBlank() }
            .distinct()
            .take(MaxTokens)

        return NormalizedSearchQuery(
            raw = raw,
            text = compact,
            foldedText = tokens.joinToString(" "),
            tokens = tokens,
            modeOverride = modeOverride,
        )
    }

    fun normalizeLanguage(raw: String): String = normalizeFacetValue(raw)

    fun normalizeFacetValue(raw: String): String = collapseWhitespace(raw)

    fun foldForSearch(raw: String?): String {
        val source = raw.orEmpty()
        if (source.isBlank()) return ""
        return Normalizer.normalize(source, Normalizer.Form.NFKD)
            .replace(CombiningMarkRegex, "")
            .lowercase(Locale.ROOT)
            .replace(WhitespaceRegex, " ")
            .trim()
    }

    private fun collapseWhitespace(raw: String): String = raw.trim().replace(WhitespaceRegex, " ")

    private const val MaxTokens = 8
}

internal data class NormalizedSearchInput(
    val query: NormalizedSearchQuery,
    val language: String,
    val selectedMode: CatalogDb.SearchMode,
    val mediaFilter: LibraryMediaFilter,
    val genre: String,
    val reader: String,
    val author: String,
) {
    val effectiveMode: CatalogDb.SearchMode
        get() = query.modeOverride ?: selectedMode

    val hasInput: Boolean
        get() = query.hasText || language.isNotBlank() || genre.isNotBlank() || reader.isNotBlank() || author.isNotBlank()

    val stableKey: String
        get() = listOf(
            query.stableKey,
            SearchQueryNormalizer.foldForSearch(language),
            SearchQueryNormalizer.foldForSearch(genre),
            SearchQueryNormalizer.foldForSearch(reader),
            SearchQueryNormalizer.foldForSearch(author),
            effectiveMode.name,
            mediaFilter.name,
        ).joinToString("|")
}

internal data class NormalizedSearchQuery(
    val raw: String,
    val text: String,
    val foldedText: String,
    val tokens: List<String>,
    val modeOverride: CatalogDb.SearchMode?,
) {
    val hasText: Boolean
        get() = tokens.isNotEmpty()

    val stableKey: String
        get() = listOf(foldedText, modeOverride?.name.orEmpty()).joinToString("|")

    fun tokensForFallback(maxTokens: Int = 6): List<String> = tokens.take(maxTokens)

    fun toFtsMatch(mode: CatalogDb.SearchMode): String {
        if (tokens.isEmpty()) return ""
        return when (mode) {
            CatalogDb.SearchMode.TITLE -> tokens.joinToString(" AND ") { "title:${it}*" }
            CatalogDb.SearchMode.AUTHOR -> tokens.joinToString(" AND ") { "author:${it}*" }
            CatalogDb.SearchMode.ALL -> tokens.joinToString(" AND ") { "${it}*" }
        }
    }

    fun matchesField(value: String?): Boolean {
        if (tokens.isEmpty()) return true
        val foldedValue = SearchQueryNormalizer.foldForSearch(value)
        return tokens.all { foldedValue.contains(it) }
    }
}
