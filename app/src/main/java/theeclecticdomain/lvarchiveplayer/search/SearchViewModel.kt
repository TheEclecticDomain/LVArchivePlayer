package theeclecticdomain.lvarchiveplayer.search

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogDb
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogReadiness
import theeclecticdomain.lvarchiveplayer.navigation.LibraryMediaFilter
import theeclecticdomain.lvarchiveplayer.navigation.UnifiedSearchRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Screen-level state holder for search.
 *
 * Compose sends user events here. The ViewModel debounces input, watches catalog
 * readiness, loads facet options, and exposes one immutable UI state back to the screen.
 */
internal class SearchViewModel(
    private val repository: SearchRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var facetsJob: Job? = null

    init {
        viewModelScope.launch {
            val recent = repository.loadRecentSearches()
            _uiState.update { it.copy(recentSearches = recent) }
        }

        viewModelScope.launch {
            CatalogReadiness.state.collectLatest { readiness ->
                if (readiness.isReady) {
                    scheduleFacetLoad()
                }
                scheduleSearch(immediate = true)
            }
        }
    }

    fun updateQuery(query: String) {
        val previousKey = _uiState.value.normalizedInput().stableKey
        _uiState.update { it.copy(query = query) }
        if (_uiState.value.normalizedInput().stableKey != previousKey) {
            scheduleSearch()
        }
    }

    fun updateSearchMode(searchMode: CatalogDb.SearchMode) {
        val previousKey = _uiState.value.normalizedInput().stableKey
        _uiState.update { it.copy(searchMode = searchMode) }
        if (_uiState.value.normalizedInput().stableKey != previousKey) {
            scheduleSearch(immediate = true)
        }
    }

    fun updateMediaFilter(mediaFilter: LibraryMediaFilter) {
        val previousKey = _uiState.value.normalizedInput().stableKey
        _uiState.update {
            it.copy(
                mediaFilter = mediaFilter,
                readerFilter = if (mediaFilter == LibraryMediaFilter.BOOKS) "" else it.readerFilter,
            )
        }
        scheduleFacetLoad()
        if (_uiState.value.normalizedInput().stableKey != previousKey) {
            scheduleSearch(immediate = true)
        }
    }

    fun updateGenreFilter(genreFilter: String) {
        updateFacet { current -> current.copy(genreFilter = toggleFacet(current.genreFilter, genreFilter)) }
    }

    fun updateLanguageFilter(languageFilter: String) {
        updateFacet { current -> current.copy(languageFilter = toggleFacet(current.languageFilter, languageFilter)) }
    }

    fun updateReaderFilter(readerFilter: String) {
        updateFacet { current -> current.copy(readerFilter = toggleFacet(current.readerFilter, readerFilter)) }
    }

    fun updateAuthorFilter(authorFilter: String) {
        updateFacet { current -> current.copy(authorFilter = toggleFacet(current.authorFilter, authorFilter)) }
    }

    fun clearGenreFilter() = updateFacet { it.copy(genreFilter = "") }
    fun clearLanguageFilter() = updateFacet { it.copy(languageFilter = "") }
    fun clearReaderFilter() = updateFacet { it.copy(readerFilter = "") }
    fun clearAuthorFilter() = updateFacet { it.copy(authorFilter = "") }

    fun setFiltersExpanded(expanded: Boolean) {
        _uiState.update { it.copy(filtersExpanded = expanded) }
    }

    fun useRecentSearch(query: String) {
        updateQuery(query)
        _uiState.update { it.copy(filtersExpanded = false) }
    }

    fun clearRecentSearches() {
        viewModelScope.launch {
            val recent = repository.clearRecentSearches()
            _uiState.update { it.copy(recentSearches = recent) }
        }
    }

    fun clearFilterChip(type: SearchFilterChipType) {
        when (type) {
            SearchFilterChipType.MODE -> updateSearchMode(CatalogDb.SearchMode.ALL)
            SearchFilterChipType.MEDIA -> updateMediaFilter(LibraryMediaFilter.ALL)
            SearchFilterChipType.GENRE -> clearGenreFilter()
            SearchFilterChipType.LANGUAGE -> clearLanguageFilter()
            SearchFilterChipType.READER -> clearReaderFilter()
            SearchFilterChipType.AUTHOR -> clearAuthorFilter()
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                query = "",
                genreFilter = "",
                languageFilter = "",
                readerFilter = "",
                authorFilter = "",
                results = emptyList(),
                isSearching = false,
                status = "",
                errorMessage = null,
            )
        }
    }

    fun resetFilters() {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                query = "",
                searchMode = CatalogDb.SearchMode.ALL,
                mediaFilter = LibraryMediaFilter.ALL,
                genreFilter = "",
                languageFilter = "",
                readerFilter = "",
                authorFilter = "",
                results = emptyList(),
                isSearching = false,
                status = "",
                errorMessage = null,
            )
        }
        scheduleFacetLoad()
    }

    private fun updateFacet(transform: (SearchUiState) -> SearchUiState) {
        val previousKey = _uiState.value.normalizedInput().stableKey
        _uiState.update(transform)
        if (_uiState.value.normalizedInput().stableKey != previousKey) {
            scheduleSearch(immediate = true)
        }
    }

    private fun toggleFacet(current: String, requested: String): String {
        val normalizedCurrent = SearchQueryNormalizer.foldForSearch(current)
        val normalizedRequested = SearchQueryNormalizer.foldForSearch(requested)
        return if (normalizedCurrent.isNotBlank() && normalizedCurrent == normalizedRequested) "" else requested
    }

    private fun scheduleFacetLoad() {
        facetsJob?.cancel()
        facetsJob = viewModelScope.launch {
            val readiness = CatalogReadiness.state.value
            if (!readiness.isReady) {
                _uiState.update { it.copy(facets = SearchFacetsState.Empty, isLoadingFacets = false) }
                return@launch
            }

            val mediaFilter = _uiState.value.mediaFilter
            _uiState.update { it.copy(isLoadingFacets = true) }
            val facets = try {
                repository.loadFacets(mediaFilter)
            } catch (throwable: Throwable) {
                if (throwable is CancellationException) throw throwable
                SearchFacetsState.Empty
            }
            _uiState.update { current ->
                if (current.mediaFilter == mediaFilter) {
                    current.copy(facets = facets, isLoadingFacets = false)
                } else {
                    current
                }
            }
        }
    }

    private fun scheduleSearch(immediate: Boolean = false) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val snapshot = _uiState.value
            val normalizedInput = snapshot.normalizedInput()

            if (!normalizedInput.hasInput) {
                _uiState.update {
                    it.copy(
                        results = emptyList(),
                        isSearching = false,
                        status = "",
                        errorMessage = null,
                    )
                }
                return@launch
            }

            val readiness = CatalogReadiness.state.value
            if (!readiness.isReady) {
                _uiState.update {
                    it.copy(
                        results = emptyList(),
                        isSearching = false,
                        status = if (readiness.isFailed) "Catalog unavailable" else "Preparing catalog…",
                        errorMessage = readiness.error,
                    )
                }
                return@launch
            }

            if (!immediate) {
                delay(SearchDebounceMs)
            }

            _uiState.update {
                if (!it.hasSameNormalizedInputs(normalizedInput)) {
                    it
                } else {
                    it.copy(isSearching = true, status = "Searching…", errorMessage = null)
                }
            }

            val response = try {
                repository.search(
                    SearchRequest(
                        query = normalizedInput.query.text,
                        searchMode = normalizedInput.effectiveMode,
                        mediaFilter = normalizedInput.mediaFilter,
                        languageFilter = normalizedInput.language,
                        genreFilter = normalizedInput.genre,
                        readerFilter = normalizedInput.reader,
                        authorFilter = normalizedInput.author,
                        limitPerType = 60,
                    ),
                )
            } catch (throwable: Throwable) {
                if (throwable is CancellationException) throw throwable
                _uiState.update { current ->
                    if (!current.hasSameNormalizedInputs(normalizedInput)) {
                        current
                    } else {
                        current.copy(
                            results = emptyList(),
                            isSearching = false,
                            status = "Search unavailable",
                            errorMessage = throwable.message ?: throwable.javaClass.simpleName,
                        )
                    }
                }
                return@launch
            }

            val recentSearches = if (normalizedInput.query.hasText && response.rows.isNotEmpty()) {
                repository.rememberRecentSearch(normalizedInput.query.text)
            } else {
                _uiState.value.recentSearches
            }

            _uiState.update { current ->
                if (!current.hasSameNormalizedInputs(normalizedInput)) {
                    current.copy(recentSearches = recentSearches)
                } else {
                    current.copy(
                        recentSearches = recentSearches,
                        results = response.rows,
                        isSearching = false,
                        status = when {
                            response.rows.isNotEmpty() -> "${response.rows.size} result" + if (response.rows.size == 1) "" else "s"
                            !normalizedInput.hasInput -> ""
                            else -> "No matches"
                        },
                        errorMessage = null,
                    )
                }
            }
        }
    }

    private fun SearchUiState.hasSameNormalizedInputs(other: NormalizedSearchInput): Boolean {
        return normalizedInput().stableKey == other.stableKey
    }

    internal class Factory(context: Context) : ViewModelProvider.Factory {
        private val appContext = context.applicationContext

        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            if (modelClass.isAssignableFrom(SearchViewModel::class.java)) {
                return SearchViewModel(SearchRepository(appContext)) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }

    private companion object {
        const val SearchDebounceMs = 350L
    }
}

internal data class SearchUiState(
    val query: String = "",
    val searchMode: CatalogDb.SearchMode = CatalogDb.SearchMode.ALL,
    val mediaFilter: LibraryMediaFilter = LibraryMediaFilter.ALL,
    val genreFilter: String = "",
    val languageFilter: String = "",
    val readerFilter: String = "",
    val authorFilter: String = "",
    val filtersExpanded: Boolean = false,
    val facets: SearchFacetsState = SearchFacetsState.Empty,
    val isLoadingFacets: Boolean = false,
    val recentSearches: List<String> = emptyList(),
    val results: List<UnifiedSearchRow> = emptyList(),
    val isSearching: Boolean = false,
    val status: String = "",
    val errorMessage: String? = null,
) {
    val hasInput: Boolean
        get() = normalizedInput().hasInput

    val selectedFilterCount: Int
        get() = activeFilterChips.size

    val activeFilterChips: List<SearchFilterChipState>
        get() = buildList {
            if (searchMode != CatalogDb.SearchMode.ALL) {
                add(
                    SearchFilterChipState(
                        type = SearchFilterChipType.MODE,
                        label = when (searchMode) {
                            CatalogDb.SearchMode.TITLE -> "Title only"
                            CatalogDb.SearchMode.AUTHOR -> "Author only"
                            CatalogDb.SearchMode.ALL -> "All fields"
                        },
                    ),
                )
            }
            if (mediaFilter != LibraryMediaFilter.ALL) {
                add(
                    SearchFilterChipState(
                        type = SearchFilterChipType.MEDIA,
                        label = when (mediaFilter) {
                            LibraryMediaFilter.AUDIOBOOKS -> "Audiobooks"
                            LibraryMediaFilter.BOOKS -> "Books"
                            LibraryMediaFilter.ALL -> "Books + audiobooks"
                        },
                    ),
                )
            }
            genreFilter.takeIf { it.isNotBlank() }?.let {
                add(SearchFilterChipState(SearchFilterChipType.GENRE, "Genre: $it"))
            }
            languageFilter.takeIf { it.isNotBlank() }?.let {
                add(SearchFilterChipState(SearchFilterChipType.LANGUAGE, "Language: $it"))
            }
            readerFilter.takeIf { it.isNotBlank() }?.let {
                add(SearchFilterChipState(SearchFilterChipType.READER, "Reader: $it"))
            }
            authorFilter.takeIf { it.isNotBlank() }?.let {
                add(SearchFilterChipState(SearchFilterChipType.AUTHOR, "Author: $it"))
            }
        }

    fun normalizedInput(): NormalizedSearchInput = SearchQueryNormalizer.normalizeInput(
        query = query,
        language = languageFilter,
        selectedMode = searchMode,
        mediaFilter = mediaFilter,
        genre = genreFilter,
        reader = readerFilter,
        author = authorFilter,
    )
}
