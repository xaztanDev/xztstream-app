package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import com.example.domain.model.MediaTitle
import com.example.domain.model.NetworkStatus
import com.example.domain.model.ShelfCategory
import com.example.ui.components.ContinueWatchingCard
import com.example.ui.components.ErrorRecoveryScreen
import com.example.ui.components.OfflineBanner
import com.example.ui.components.ShimmerCatalogLoadingState
import com.example.ui.components.TitlePosterCard
import com.example.ui.components.XztArtworkImage
import com.example.ui.components.XztBrandHeader
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.HomeUiState
import com.example.ui.viewmodel.HomeViewModel

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenDetail: (String) -> Unit,
    onPlayTitle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = LocalAppStrings.current
    val colorScheme = MaterialTheme.colorScheme

    when (val ui = state) {
        is HomeUiState.Loading -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .background(colorScheme.background)
            ) {
                ShimmerCatalogLoadingState()
            }
        }
        is HomeUiState.Error -> {
            ErrorRecoveryScreen(
                title = "Catalog Unavailable",
                message = ui.message,
                primaryActionLabel = "Retry Connection",
                onPrimaryAction = { viewModel.loadCatalog(initial = true) },
                modifier = modifier
            )
        }
        is HomeUiState.Ready -> {
            LazyColumn(
                modifier = modifier
                    .fillMaxSize()
                    .background(colorScheme.background)
                    .testTag("home_feed"),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                item(key = "header") {
                    XztBrandHeader(
                        networkStatus = ui.networkStatus,
                        catalogSource = ui.catalogSource,
                        onRefreshClick = { viewModel.loadCatalog(initial = false) }
                    )
                    if (ui.isRefreshing) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp),
                            color = colorScheme.primary,
                            trackColor = colorScheme.surfaceVariant
                        )
                    }
                    OfflineBanner(
                        visible = ui.networkStatus == NetworkStatus.OFFLINE,
                        queuedActionsCount = ui.offlineQueueCount
                    )
                }

                item(key = "hero") {
                    FeaturedHeroBanner(
                        hero = ui.heroTitle,
                        isInWatchlist = ui.watchlistIds.contains(ui.heroTitle.id),
                        onPlayClick = { onPlayTitle(ui.heroTitle.id) },
                        onDetailClick = { onOpenDetail(ui.heroTitle.id) },
                        onToggleWatchlist = { viewModel.toggleWatchlist(ui.heroTitle.id) }
                    )
                }

                if (ui.continueWatching.isNotEmpty()) {
                    item(key = "continue_watching") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            ShelfHeader(title = strings.continueWatching, count = ui.continueWatching.size)
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(
                                    items = ui.continueWatching,
                                    key = { it.media.id }
                                ) { cwItem ->
                                    ContinueWatchingCard(
                                        item = cwItem,
                                        onResumeClick = { onPlayTitle(cwItem.media.id) },
                                        onDetailClick = { onOpenDetail(cwItem.media.id) }
                                    )
                                }
                            }
                        }
                    }
                }

                ui.shelves.forEach { (category, titles) ->
                    item(key = "shelf_${category.name}") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            ShelfHeader(title = category.title, count = titles.size)
                            PagedTitleShelf(
                                category = category,
                                titles = titles,
                                page = ui.shelfPage,
                                watchlistIds = ui.watchlistIds,
                                onReachEnd = { viewModel.loadMoreTitles(ui.shelfPage) },
                                onOpenDetail = onOpenDetail,
                                onToggleWatchlist = viewModel::toggleWatchlist
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PagedTitleShelf(
    category: ShelfCategory,
    titles: List<MediaTitle>,
    page: Int,
    watchlistIds: Set<String>,
    onReachEnd: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onToggleWatchlist: (String) -> Unit
) {
    val listState = rememberLazyListState()
    val visibleTitles = remember(titles, page) {
        titles.take(page * HomeViewModel.SHELF_PAGE_SIZE)
    }

    LaunchedEffect(listState, page, titles.size) {
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            layoutInfo.totalItemsCount > 0 &&
                lastVisibleIndex >= layoutInfo.totalItemsCount - 3
        }.distinctUntilChanged()
            .collect { reachedEnd ->
                if (reachedEnd) onReachEnd()
            }
    }

    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(
            items = visibleTitles,
            key = { "${category.name}_${it.id}" }
        ) { media ->
            TitlePosterCard(
                media = media,
                isInWatchlist = watchlistIds.contains(media.id),
                onClick = { onOpenDetail(media.id) },
                onToggleWatchlist = { onToggleWatchlist(media.id) }
            )
        }
    }
}

@Composable
private fun FeaturedHeroBanner(
    hero: MediaTitle,
    isInWatchlist: Boolean,
    onPlayClick: () -> Unit,
    onDetailClick: () -> Unit,
    onToggleWatchlist: () -> Unit
) {
    val strings = LocalAppStrings.current
    val colorScheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .widthIn(max = 760.dp)
            .height(380.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(colorScheme.surface)
            .border(1.dp, colorScheme.outline, RoundedCornerShape(16.dp))
            .testTag("featured_hero_card")
    ) {
        XztArtworkImage(
            remoteUrl = hero.backdropUrl,
            fallbackKey = hero.artworkKey,
            contentDescription = "${hero.title} featured backdrop",
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to colorScheme.background.copy(alpha = 0.2f),
                            0.45f to colorScheme.background.copy(alpha = 0.55f),
                            1.0f to colorScheme.background.copy(alpha = 0.96f)
                        )
                    )
                )
        )

        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                color = colorScheme.primary,
                shape = RoundedCornerShape(4.dp)
            ) {
                Text(
                    text = strings.featuredBadge,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            Surface(
                color = colorScheme.background.copy(alpha = 0.8f),
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, colorScheme.outline)
            ) {
                Text(
                    text = hero.streamSource.qualityLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = hero.title,
                style = MaterialTheme.typography.displaySmall,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${hero.releaseYear} • ${hero.runtimeMinutes}m • ${hero.genres.joinToString(" / ")}",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
            Text(
                text = hero.tagline,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onPlayClick,
                    colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("hero_play_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        text = strings.watchNow,
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary
                    )
                }

                OutlinedButton(
                    onClick = onToggleWatchlist,
                    border = BorderStroke(1.dp, colorScheme.outline),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant.copy(alpha = 0.85f),
                        contentColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("hero_watchlist_button")
                ) {
                    Icon(
                        imageVector = if (isInWatchlist) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = if (isInWatchlist) "In Watchlist" else "Add to Watchlist",
                        tint = if (isInWatchlist) colorScheme.primary else TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                OutlinedButton(
                    onClick = onDetailClick,
                    border = BorderStroke(1.dp, colorScheme.outline),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surfaceVariant.copy(alpha = 0.85f),
                        contentColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("hero_detail_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "Title details",
                        tint = TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ShelfHeader(
    title: String,
    count: Int
) {
    val strings = LocalAppStrings.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary
        )
        Text(
            text = strings.titlesCount(count),
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary
        )
    }
}
