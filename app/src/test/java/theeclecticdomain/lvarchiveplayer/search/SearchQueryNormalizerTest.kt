package theeclecticdomain.lvarchiveplayer.search

import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogDb
import theeclecticdomain.lvarchiveplayer.navigation.LibraryMediaFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchQueryNormalizerTest {
    @Test
    fun normalizeQuery_collapsesWhitespaceFoldsAccentsAndDeduplicatesTokens() {
        val normalized = SearchQueryNormalizer.normalizeQuery("  Émile   Zola  Émile  ")

        assertEquals("Émile Zola Émile", normalized.text)
        assertEquals("emile zola", normalized.foldedText)
        assertEquals(listOf("emile", "zola"), normalized.tokens)
        assertNull(normalized.modeOverride)
        assertTrue(normalized.hasText)
    }

    @Test
    fun normalizeQuery_recognizesAuthorAndTitlePrefixes() {
        val authorQuery = SearchQueryNormalizer.normalizeQuery(" author:  Jules   Verne ")
        val titleQuery = SearchQueryNormalizer.normalizeQuery("TITLE: Twenty Thousand Leagues")

        assertEquals(CatalogDb.SearchMode.AUTHOR, authorQuery.modeOverride)
        assertEquals("Jules Verne", authorQuery.text)
        assertEquals("author:jules* AND author:verne*", authorQuery.toFtsMatch(CatalogDb.SearchMode.AUTHOR))

        assertEquals(CatalogDb.SearchMode.TITLE, titleQuery.modeOverride)
        assertEquals("title:twenty* AND title:thousand* AND title:leagues*", titleQuery.toFtsMatch(CatalogDb.SearchMode.TITLE))
    }

    @Test
    fun normalizeInput_hasStableKeyForEquivalentInput() {
        val first = SearchQueryNormalizer.normalizeInput(
            query = "  alice   adventures ",
            language = " English ",
            selectedMode = CatalogDb.SearchMode.ALL,
            mediaFilter = LibraryMediaFilter.ALL,
            genre = " Children's Fiction ",
        )
        val second = SearchQueryNormalizer.normalizeInput(
            query = "alice adventures",
            language = "English",
            selectedMode = CatalogDb.SearchMode.ALL,
            mediaFilter = LibraryMediaFilter.ALL,
            genre = "Children's Fiction",
        )

        assertTrue(first.hasInput)
        assertEquals(first.stableKey, second.stableKey)
        assertEquals(CatalogDb.SearchMode.ALL, first.effectiveMode)
    }

    @Test
    fun blankInputWithoutFacetsDoesNotSearch() {
        val normalized = SearchQueryNormalizer.normalizeInput(
            query = "     ",
            language = "",
            selectedMode = CatalogDb.SearchMode.ALL,
            mediaFilter = LibraryMediaFilter.ALL,
        )

        assertFalse(normalized.hasInput)
        assertEquals("", normalized.query.toFtsMatch(CatalogDb.SearchMode.ALL))
    }
}
