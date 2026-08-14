package theeclecticdomain.lvarchiveplayer.search

internal data class SearchFacetOption(
    val label: String,
    val count: Int = 0,
) {
    val displayLabel: String
        get() = if (count > 0) "$label ($count)" else label
}

internal data class SearchFacetsState(
    val genres: List<SearchFacetOption> = emptyList(),
    val languages: List<SearchFacetOption> = emptyList(),
    val readers: List<SearchFacetOption> = emptyList(),
    val authors: List<SearchFacetOption> = emptyList(),
) {
    companion object {
        val Empty = SearchFacetsState()
    }
}

internal enum class SearchFilterChipType {
    MODE,
    MEDIA,
    GENRE,
    LANGUAGE,
    READER,
    AUTHOR,
}

internal data class SearchFilterChipState(
    val type: SearchFilterChipType,
    val label: String,
)
