package theeclecticdomain.lvarchiveplayer.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import theeclecticdomain.lvarchiveplayer.navigation.LibraryMediaFilter
import theeclecticdomain.lvarchiveplayer.navigation.UnifiedSearchRow
import theeclecticdomain.lvarchiveplayer.search.SearchFacetOption
import theeclecticdomain.lvarchiveplayer.search.SearchFilterChipState
import theeclecticdomain.lvarchiveplayer.search.SearchFilterChipType
import theeclecticdomain.lvarchiveplayer.search.SearchQueryNormalizer

@Composable
internal fun SearchFeedbackCard(
    title: String,
    body: String,
    loading: Boolean = false,
    modifier: Modifier = Modifier,
) {
    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (loading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun SearchFacetSection(
    title: String,
    selectedValue: String,
    options: List<SearchFacetOption>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty() && selectedValue.isBlank()) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (selectedValue.isNotBlank() && options.none { SearchQueryNormalizer.foldForSearch(it.label) == SearchQueryNormalizer.foldForSearch(selectedValue) }) {
                item(key = "selected_$title") {
                    FilterChip(
                        selected = true,
                        onClick = { onSelect(selectedValue) },
                        label = { Text(selectedValue, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
            items(options, key = { option -> "${title}_${option.label}" }) { option ->
                val selected = SearchQueryNormalizer.foldForSearch(option.label) == SearchQueryNormalizer.foldForSearch(selectedValue)
                FilterChip(
                    selected = selected,
                    onClick = { onSelect(option.label) },
                    label = {
                        Text(
                            text = option.displayLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }
    }
}


@Composable
internal fun ActiveSearchFilterChips(
    chips: List<SearchFilterChipState>,
    onClear: (SearchFilterChipType) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (chips.isEmpty()) return

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(chips, key = { chip -> chip.type.name }) { chip ->
            FilterChip(
                selected = true,
                onClick = { onClear(chip.type) },
                label = {
                    Text(
                        text = "${chip.label} ×",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
    }
}

@Composable
internal fun RecentSearchChips(
    recentSearches: List<String>,
    onSelect: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (recentSearches.isEmpty()) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("Recent searches", style = MaterialTheme.typography.labelLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(recentSearches, key = { query -> "recent_$query" }) { query ->
                AssistChip(
                    onClick = { onSelect(query) },
                    leadingIcon = { Icon(Icons.Filled.History, contentDescription = null) },
                    label = {
                        Text(
                            text = query,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
            item(key = "clear_recent_searches") {
                AssistChip(
                    onClick = onClearAll,
                    label = { Text("Clear") }
                )
            }
        }
    }
}

@Composable
internal fun UnifiedSearchResultCard(
    row: UnifiedSearchRow,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSaved: Boolean = false,
    onRead: (() -> Unit)? = null,
    onListen: (() -> Unit)? = null,
    onDownload: (() -> Unit)? = null,
    onSave: (() -> Unit)? = null,
) {
    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            CoverThumb(
                coverUrl = row.coverUrl,
                fallbackIdentifier = row.fallbackIdentifier,
                sizeDp = 64
            )
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    row.badges.forEach { badge ->
                        SearchBadge(text = badge)
                    }
                }
                Text(
                    text = row.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!row.subtitle.isNullOrBlank()) {
                    Text(
                        text = row.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f)
                    )
                }
                if (!row.meta.isNullOrBlank()) {
                    Text(
                        text = row.meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!row.discoveryText.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (row.kind == LibraryMediaFilter.BOOKS) Icons.Filled.Headphones else Icons.Filled.AutoStories,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = row.discoveryText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                SearchResultActionsRow(
                    row = row,
                    isSaved = isSaved,
                    onRead = onRead,
                    onListen = onListen,
                    onDownload = onDownload,
                    onSave = onSave,
                )
            }
        }
    }
}

@Composable
private fun SearchResultActionsRow(
    row: UnifiedSearchRow,
    isSaved: Boolean,
    onRead: (() -> Unit)?,
    onListen: (() -> Unit)?,
    onDownload: (() -> Unit)?,
    onSave: (() -> Unit)?,
) {
    val showRead = row.readBookId != null && onRead != null
    val showListen = row.listenAudiobookId != null && onListen != null
    val showDownload = row.canDownload && onDownload != null
    val showSave = row.canSave && onSave != null
    if (!showRead && !showListen && !showDownload && !showSave) return

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showRead) {
            SearchResultActionChip(
                label = "Read",
                icon = { Icon(Icons.Filled.Book, contentDescription = null) },
                onClick = onRead!!
            )
        }
        if (showListen) {
            SearchResultActionChip(
                label = "Listen",
                icon = { Icon(Icons.Filled.Headphones, contentDescription = null) },
                onClick = onListen!!
            )
        }
        if (showDownload) {
            SearchResultActionChip(
                label = "Download",
                icon = { Icon(Icons.Filled.Download, contentDescription = null) },
                onClick = onDownload!!
            )
        }
        if (showSave) {
            SearchResultActionChip(
                label = if (isSaved) "Saved" else "Save",
                icon = { Icon(if (isSaved) Icons.Filled.Star else Icons.Outlined.StarBorder, contentDescription = null) },
                onClick = onSave!!
            )
        }
    }
}

@Composable
private fun SearchResultActionChip(
    label: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    AssistChip(
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = icon,
    )
}

@Composable
private fun SearchBadge(text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}
