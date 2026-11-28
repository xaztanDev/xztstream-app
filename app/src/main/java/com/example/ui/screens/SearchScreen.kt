package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import com.example.data.repository.XztCatalogRepository
import com.example.domain.model.ContentType
import com.example.domain.model.MediaTitle
import com.example.domain.model.NetworkStatus
import com.example.domain.model.YearFilterBand
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.OfflineBanner
import com.example.ui.components.ShimmerSearchLoadingState
import com.example.ui.components.XztArtworkImage
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.SearchViewModel
import java.util.Locale

@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    onOpenDetail: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val rawQuery by viewModel.rawQuery.collectAsStateWithLifecycle()
    val strings = LocalAppStrings.current
    val colorScheme = MaterialTheme.colorScheme

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = strings.searchTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
                if (uiState.filterState.activeFilterCount > 0 || rawQuery.isNotBlank()) {
                    TextButton(
                        onClick = { viewModel.clearAllFilters() },
                        modifier = Modifier.testTag("reset_filters_button")
                    ) {
                        Text(
                            text = strings.resetFilters(uiState.filterState.activeFilterCount),
                            color = colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            OutlinedTextField(
                value = rawQuery,
                onValueChange = { viewModel.onQueryChange(it) },
                placeholder = {
                    Text(
                        text = strings.searchPlaceholder,
                        color = TextMuted
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = strings.navSearch,
                        tint = TextSecondary
                    )
                },
                trailingIcon = {
                    if (rawQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { viewModel.onQueryChange("") },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear search query",
                                tint = TextSecondary
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colorScheme.surface,
                    unfocusedContainerColor = colorScheme.surface,
                    focusedBorderColor = colorScheme.primary,
                    unfocusedBorderColor = colorScheme.outline,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    cursorColor = colorScheme.primary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_input")
            )
        }

        OfflineBanner(
            visible = uiState.networkStatus == NetworkStatus.OFFLINE,
            queuedActionsCount = 0
        )

        if (uiState.isSearching) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = colorScheme.primary,
                trackColor = colorScheme.surfaceVariant
            )
        }

        // Content Type facet row
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FacetChip(
                    label = strings.allTypes,
                    selected = uiState.filterState.selectedContentType == null,
                    onClick = { viewModel.selectContentType(null) },
                    testTag = "filter_type_all"
                )
            }
            items(ContentType.entries) { type ->
                FacetChip(
                    label = type.label,
                    selected = uiState.filterState.selectedContentType == type,
                    onClick = { viewModel.selectContentType(type) },
                    testTag = "filter_type_${type.name}"
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Genre facet row
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FacetChip(
                    label = strings.allGenres,
                    selected = uiState.filterState.selectedGenre == null,
                    onClick = { viewModel.selectGenre(null) },
                    testTag = "filter_genre_all"
                )
            }
            items(XztCatalogRepository.AVAILABLE_GENRES) { genre ->
                FacetChip(
                    label = genre,
                    selected = uiState.filterState.selectedGenre == genre,
                    onClick = { viewModel.selectGenre(genre) },
                    testTag = "filter_genre_$genre"
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Year band facet row
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(YearFilterBand.entries) { band ->
                FacetChip(
                    label = band.label,
                    selected = uiState.filterState.selectedYearBand == band,
                    onClick = { viewModel.selectYearBand(band) },
                    testTag = "filter_year_${band.name}"
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        when {
            uiState.isSearching -> {
                ShimmerSearchLoadingState()
            }
            uiState.results.isEmpty() -> {
                EmptyStatePanel(
                    title = strings.noMatchesTitle,
                    subtitle = strings.noMatchesSubtitle,
                    actionLabel = strings.resetFilters(uiState.filterState.activeFilterCount),
                    onActionClick = { viewModel.clearAllFilters() }
                )
            }
            else -> {
                val resultsListState = rememberLazyListState()
                LaunchedEffect(
                    resultsListState,
                    uiState.results.size,
                    uiState.hasMoreResults,
                    uiState.isSearching
                ) {
                    snapshotFlow {
                        val layoutInfo = resultsListState.layoutInfo
                        val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                        layoutInfo.totalItemsCount > 0 &&
                            lastVisibleIndex >= layoutInfo.totalItemsCount - 3
                    }.distinctUntilChanged()
                        .collect { reachedEnd ->
                            if (reachedEnd) viewModel.loadNextPage()
                        }
                }
                LazyColumn(
                    state = resultsListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("search_results_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "count") {
                        Text(
                            text = strings.resultsCount(uiState.totalResults),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                    items(
                        items = uiState.results,
                        key = { it.id }
                    ) { media ->
                        SearchResultRow(
                            media = media,
                            isInWatchlist = uiState.watchlistIds.contains(media.id),
                            onClick = { onOpenDetail(media.id) },
                            onToggleWatchlist = { viewModel.toggleWatchlist(media.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FacetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val colorScheme = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colorScheme.surface,
            labelColor = TextSecondary,
            selectedContainerColor = colorScheme.primary,
            selectedLabelColor = TextPrimary
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = colorScheme.outline,
            selectedBorderColor = colorScheme.primary
        ),
        modifier = Modifier.testTag(testTag)
    )
}

@Composable
fun SearchResultRow(
    media: MediaTitle,
    isInWatchlist: Boolean,
    onClick: () -> Unit,
    onToggleWatchlist: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        color = colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("search_result_${media.id}")
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(74.dp)
                    .height(104.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colorScheme.surfaceVariant)
                    .border(1.dp, colorScheme.outline, RoundedCornerShape(8.dp))
            ) {
                XztArtworkImage(
                    remoteUrl = media.posterUrl,
                    fallbackKey = media.artworkKey,
                    contentDescription = "${media.title} thumbnail",
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = media.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f", media.rating),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "• ${media.releaseYear} • ${media.contentType.label} • ${media.runtimeMinutes}m",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = media.genres.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 1
                )
                Text(
                    text = media.synopsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onToggleWatchlist,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("search_watchlist_${media.id}")
            ) {
                Icon(
                    imageVector = if (isInWatchlist) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    contentDescription = if (isInWatchlist) "Remove from Watchlist" else "Add to Watchlist",
                    tint = if (isInWatchlist) colorScheme.primary else TextSecondary
                )
            }
        }
        }
    }
