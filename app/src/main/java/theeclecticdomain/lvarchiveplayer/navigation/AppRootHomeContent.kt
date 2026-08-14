@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package theeclecticdomain.lvarchiveplayer.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import theeclecticdomain.lvarchiveplayer.core.AppPrefs
import theeclecticdomain.lvarchiveplayer.core.MainActivity
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogDb
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogReadinessState
import theeclecticdomain.lvarchiveplayer.playback.player.NowPlayingHomeCard
import theeclecticdomain.lvarchiveplayer.search.SearchUiState
import theeclecticdomain.lvarchiveplayer.search.SearchViewModel
import theeclecticdomain.lvarchiveplayer.ui.components.ActiveSearchFilterChips
import theeclecticdomain.lvarchiveplayer.ui.components.CatalogReadinessBanner
import theeclecticdomain.lvarchiveplayer.ui.components.RecentSearchChips
import theeclecticdomain.lvarchiveplayer.ui.components.SearchFacetSection
import theeclecticdomain.lvarchiveplayer.ui.components.SearchFeedbackCard
import theeclecticdomain.lvarchiveplayer.ui.components.UnifiedSearchResultCard
import theeclecticdomain.lvarchiveplayer.ui.components.listItemAnim
import theeclecticdomain.lvarchiveplayer.ui.screens.ContinueListeningItem
import theeclecticdomain.lvarchiveplayer.ui.screens.ContinueListeningSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun AppRootHomeContent(
    activity: MainActivity,
    needsNotif: Boolean,
    catalogReadiness: CatalogReadinessState,
    nowPlayingBookId: String?,
    nowPlayingTitle: String?,
    nowPlayingAuthor: String?,
    nowPlayingCover: String?,
    isNowPlaying: Boolean,
    continueRows: List<ContinueListeningItem>,
    searchState: SearchUiState,
    searchViewModel: SearchViewModel,
    resultFavoriteRevision: Int,
    onRequestNotificationPermission: () -> Unit,
    onRetryCatalog: () -> Unit,
    onPlayPauseNowPlaying: () -> Unit,
    onOpenNowPlaying: (String) -> Unit,
    onContinueSelect: (CatalogDb.BookRow) -> Unit,
    onOpenTitles: () -> Unit,
    onOpenAuthors: () -> Unit,
    onOpenGenres: () -> Unit,
    onOpenLanguages: () -> Unit,
    onOpenReaders: () -> Unit,
    onOpenSearchResultDetails: (UnifiedSearchRow) -> Unit,
    onReadSearchResult: (String, String?) -> Unit,
    onListenSearchResult: (String) -> Unit,
    onDownloadSearchResult: (UnifiedSearchRow) -> Unit,
    onSaveSearchResult: (UnifiedSearchRow) -> Unit,
) {
    var continueExpanded by remember { mutableStateOf(true) }

LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (needsNotif) {
                                    item(key = "home_notification_permission") {
                                        Card(Modifier.fillMaxWidth()) {
                                            Column(Modifier.padding(12.dp)) {
                                                Text("Enable playback notifications", style = MaterialTheme.typography.titleMedium)
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    "This lets you control playback from the lock screen and notification shade.",
                                                    style = MaterialTheme.typography.bodySmall
                                                )
                                                Spacer(Modifier.height(8.dp))
                                                Button(onClick = { onRequestNotificationPermission() }) {
                                                    Text("Enable")
                                                }
                                            }
                                        }
                                    }
                                }

                                if (!catalogReadiness.isReady) {
                                    item(key = "home_catalog_readiness") {
                                        CatalogReadinessBanner(
                                            state = catalogReadiness,
                                            onRetry = onRetryCatalog
                                        )
                                    }
                                }

                                if (nowPlayingBookId != null) {
                                    item(key = "home_now_playing") {
                                        NowPlayingHomeCard(
                                            title = nowPlayingTitle ?: "Now playing",
                                            author = nowPlayingAuthor,
                                            coverUrl = nowPlayingCover,
                                            isPlaying = isNowPlaying,
                                            onPlayPause = onPlayPauseNowPlaying,
                                            onOpen = { nowPlayingBookId?.let(onOpenNowPlaying) }
                                        )
                                    }
                                }

                                if (continueRows.isNotEmpty()) {
                                    item(key = "home_continue_header") {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "Continue listening",
                                                style = MaterialTheme.typography.titleMedium,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(onClick = { continueExpanded = !continueExpanded }) {
                                                Icon(
                                    imageVector = if (continueExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                                    contentDescription = if (continueExpanded) "Collapse" else "Expand"
                                                )
                                            }
                                        }
                                    }

                                    if (continueExpanded) {
                                        item(key = "home_continue_section") {
                                            ContinueListeningSection(items = continueRows, onSelect = onContinueSelect)
                                        }
                                    }
                                }

                                                                    item(key = "home_search_card") {
                                    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            OutlinedTextField(
                                                value = searchState.query,
                                                onValueChange = searchViewModel::updateQuery,
                                                placeholder = { Text("Search books and audiobooks") },
                                                singleLine = true,
                                                leadingIcon = {
                                                    Icon(Icons.Filled.Search, contentDescription = null)
                                                },
                                                trailingIcon = {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        if (searchState.hasInput) {
                                                            IconButton(onClick = searchViewModel::clearSearch) {
                                                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                                                            }
                                                        }
                                                        IconButton(onClick = { searchViewModel.setFiltersExpanded(!searchState.filtersExpanded) }) {
                                                            Icon(
                                                                imageVector = if (searchState.filtersExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                                                contentDescription = if (searchState.filtersExpanded) "Hide filters" else "Show filters"
                                                            )
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.fillMaxWidth()
                                            )

                                            ActiveSearchFilterChips(
                                                chips = searchState.activeFilterChips,
                                                onClear = searchViewModel::clearFilterChip,
                                            )

                                            if (!searchState.hasInput && searchState.recentSearches.isNotEmpty()) {
                                                RecentSearchChips(
                                                    recentSearches = searchState.recentSearches,
                                                    onSelect = searchViewModel::useRecentSearch,
                                                    onClearAll = searchViewModel::clearRecentSearches,
                                                )
                                            }

                                            AnimatedVisibility(visible = searchState.filtersExpanded) {
                                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                                    Text("Filters", style = MaterialTheme.typography.labelLarge)

                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                                        FilterChip(
                                                            selected = searchState.searchMode == CatalogDb.SearchMode.ALL,
                                                            onClick = { searchViewModel.updateSearchMode(CatalogDb.SearchMode.ALL) },
                                                            label = { Text("All fields") }
                                                        )
                                                        FilterChip(
                                                            selected = searchState.searchMode == CatalogDb.SearchMode.TITLE,
                                                            onClick = { searchViewModel.updateSearchMode(CatalogDb.SearchMode.TITLE) },
                                                            label = { Text("Title") }
                                                        )
                                                        FilterChip(
                                                            selected = searchState.searchMode == CatalogDb.SearchMode.AUTHOR,
                                                            onClick = { searchViewModel.updateSearchMode(CatalogDb.SearchMode.AUTHOR) },
                                                            label = { Text("Author") }
                                                        )
                                                    }

                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                                        FilterChip(
                                                            selected = searchState.mediaFilter == LibraryMediaFilter.ALL,
                                                            onClick = { searchViewModel.updateMediaFilter(LibraryMediaFilter.ALL) },
                                                            label = { Text("Books + audiobooks") }
                                                        )
                                                        FilterChip(
                                                            selected = searchState.mediaFilter == LibraryMediaFilter.AUDIOBOOKS,
                                                            onClick = { searchViewModel.updateMediaFilter(LibraryMediaFilter.AUDIOBOOKS) },
                                                            label = { Text("Audiobooks") }
                                                        )
                                                        FilterChip(
                                                            selected = searchState.mediaFilter == LibraryMediaFilter.BOOKS,
                                                            onClick = { searchViewModel.updateMediaFilter(LibraryMediaFilter.BOOKS) },
                                                            label = { Text("Books") }
                                                        )
                                                    }

                                                    Text(
                                                        text = if (searchState.selectedFilterCount == 0) "Filters" else "Filters · ${searchState.selectedFilterCount} active",
                                                        style = MaterialTheme.typography.labelLarge
                                                    )
                                                    if (searchState.isLoadingFacets) {
                                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                                    }
                                                    SearchFacetSection(
                                                        title = "Genre",
                                                        selectedValue = searchState.genreFilter,
                                                        options = searchState.facets.genres,
                                                        onSelect = searchViewModel::updateGenreFilter
                                                    )
                                                    SearchFacetSection(
                                                        title = "Language",
                                                        selectedValue = searchState.languageFilter,
                                                        options = searchState.facets.languages,
                                                        onSelect = searchViewModel::updateLanguageFilter
                                                    )
                                                    if (searchState.readerFilter.isNotBlank() || searchState.facets.readers.isNotEmpty()) {
                                                        SearchFacetSection(
                                                            title = "Reader",
                                                            selectedValue = searchState.readerFilter,
                                                            options = searchState.facets.readers,
                                                            onSelect = searchViewModel::updateReaderFilter
                                                        )
                                                    }
                                                    SearchFacetSection(
                                                        title = "Author",
                                                        selectedValue = searchState.authorFilter,
                                                        options = searchState.facets.authors,
                                                        onSelect = searchViewModel::updateAuthorFilter
                                                    )

                                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        item(key = "shortcut_titles") {
                                                            AssistChip(onClick = { onOpenTitles() }, label = { Text("Titles") })
                                                        }
                                                        item(key = "shortcut_authors") {
                                                            AssistChip(onClick = { onOpenAuthors() }, label = { Text("Authors") })
                                                        }
                                                        item(key = "shortcut_genres") {
                                                            AssistChip(onClick = { onOpenGenres() }, label = { Text("Genres") })
                                                        }
                                                        item(key = "shortcut_languages") {
                                                            AssistChip(onClick = { onOpenLanguages() }, label = { Text("Languages") })
                                                        }
                                                    }

                                                    TextButton(onClick = searchViewModel::resetFilters) {
                                                        Text("Reset filters")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                if (!searchState.hasInput) {
                                    item(key = "search_prompt") {
                                        SearchFeedbackCard(
                                            title = "Search as you type",
                                            body = "Start typing or tap a facet to search books and audiobooks instantly. Paired titles are labeled so reading and listening paths are easy to spot."
                                        )
                                    }
                                } else if (searchState.status == "Preparing catalog…") {
                                    item(key = "search_catalog_preparing") {
                                        SearchFeedbackCard(
                                            title = "Catalog preparing",
                                            body = "Search will start as soon as the bundled offline catalogs finish installing or verifying.",
                                            loading = true
                                        )
                                    }
                                } else if (searchState.status == "Catalog unavailable") {
                                    item(key = "search_catalog_unavailable") {
                                        SearchFeedbackCard(
                                            title = "Catalog unavailable",
                                            body = "The bundled catalog files could not be prepared. Use the readiness card above to retry, or open Database info for details."
                                        )
                                    }
                                } else if (searchState.isSearching) {
                                    item(key = "search_in_progress") {
                                        SearchFeedbackCard(
                                            title = "Searching",
                                            body = "Updating results as you type…",
                                            loading = true
                                        )
                                    }
                                } else if (searchState.status == "Search unavailable") {
                                    item(key = "search_unavailable") {
                                        SearchFeedbackCard(
                                            title = "Search unavailable",
                                            body = searchState.errorMessage?.let { "The offline catalog search failed: $it" }
                                                ?: "The offline catalog search failed. Try again after the catalogs finish preparing."
                                        )
                                    }
                                } else if (searchState.results.isEmpty()) {
                                    item(key = "search_no_results") {
                                        SearchFeedbackCard(
                                            title = "No results",
                                            body = "Try a broader title, author, genre, reader, or language facet."
                                        )
                                    }
                                } else {
                                    item(key = "search_status") {
                                        Text(searchState.status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }

                                items(searchState.results, key = { row -> "${row.kind.name}:${row.id}" }) { row ->
                                    val isSaved by produceState(initialValue = false, row.id, resultFavoriteRevision) {
                                        value = withContext(Dispatchers.IO) { AppPrefs.isFavorite(activity, row.id) }
                                    }
                                    UnifiedSearchResultCard(
                                        row = row,
                                        modifier = Modifier.listItemAnim(),
                                        isSaved = isSaved,
                                        onClick = { onOpenSearchResultDetails(row) },
                                        onRead = row.readBookId?.let { bookId ->
                                            { onReadSearchResult(bookId, row.listenAudiobookId) }
                                        },
                                        onListen = row.listenAudiobookId?.let { audiobookId ->
                                            { onListenSearchResult(audiobookId) }
                                        },
                                        onDownload = if (row.canDownload) {
                                            { onDownloadSearchResult(row) }
                                        } else {
                                            null
                                        },
                                        onSave = if (row.canSave) {
                                            { onSaveSearchResult(row) }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
}
