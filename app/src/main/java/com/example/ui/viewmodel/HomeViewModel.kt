package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.repository.XztCatalogRepository
import com.example.domain.model.CatalogLoadSource
import com.example.domain.model.ContinueWatchingItem
import com.example.domain.model.MediaTitle
import com.example.domain.model.NetworkStatus
import com.example.domain.model.ShelfCategory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class Ready(
        val heroTitle: MediaTitle,
        val continueWatching: List<ContinueWatchingItem>,
        val shelves: Map<ShelfCategory, List<MediaTitle>>,
        val shelfPage: Int,
        val watchlistIds: Set<String>,
        val networkStatus: NetworkStatus,
        val catalogSource: CatalogLoadSource,
        val offlineQueueCount: Int,
        val isRefreshing: Boolean
    ) : HomeUiState

    data class Error(val message: String) : HomeUiState
}

class HomeViewModel(
    private val repository: XztCatalogRepository
) : ViewModel() {

    private val isLoading = MutableStateFlow(true)
    private val isRefreshing = MutableStateFlow(false)
    private val errorMessage = MutableStateFlow<String?>(null)
    private val shelfPage = MutableStateFlow(1)
    private var nextCatalogPage = 2
    private var isLoadingMoreCatalog = false

    private data class CatalogBundle(
        val titles: List<MediaTitle>,
        val continueWatching: List<ContinueWatchingItem>,
        val watchlistIds: Set<String>,
        val networkStatus: NetworkStatus,
        val catalogSource: CatalogLoadSource,
        val offlineQueueCount: Int,
        val activeProviderId: String
    )

    private val catalogBundleFlow = combine(
        repository.catalog,
        repository.continueWatching,
        repository.watchlistIds,
        repository.networkStatus,
        repository.catalogSource,
        repository.offlineQueueCount,
        repository.activeProviderId
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        CatalogBundle(
            titles = values[0] as List<MediaTitle>,
            continueWatching = values[1] as List<ContinueWatchingItem>,
            watchlistIds = values[2] as Set<String>,
            networkStatus = values[3] as NetworkStatus,
            catalogSource = values[4] as CatalogLoadSource,
            offlineQueueCount = values[5] as Int,
            activeProviderId = values[6] as String
        )
    }

    val uiState: StateFlow<HomeUiState> = combine(
        catalogBundleFlow,
        isLoading,
        repository.isCatalogLoading,
        isRefreshing,
        errorMessage,
        shelfPage
    ) { values ->
        val bundle = values[0] as CatalogBundle
        val loading = values[1] as Boolean
        val repoLoading = values[2] as Boolean
        val refreshing = values[3] as Boolean
        val error = values[4] as String?
        val currentShelfPage = values[5] as Int
        val providerTitles = when (bundle.activeProviderId) {
            "xzt_hls" -> bundle.titles.filter { it.streamSource.isAdaptiveHls }
            "xzt_shorts" -> bundle.titles.filter { it.contentType.name != "MOVIE" }
            else -> bundle.titles
        }.ifEmpty { bundle.titles }

        when {
            (loading || repoLoading) && providerTitles.isEmpty() -> HomeUiState.Loading
            error != null && providerTitles.isEmpty() -> HomeUiState.Error(error)
            providerTitles.isEmpty() -> HomeUiState.Error("No cinema titles available.")
            else -> {
                val hero = providerTitles.firstOrNull { it.isFeaturedHero } ?: providerTitles.first()
                val shelves = linkedMapOf<ShelfCategory, List<MediaTitle>>()
                ShelfCategory.entries.forEach { category ->
                    val items = when (category) {
                        ShelfCategory.TRENDING -> providerTitles.filter {
                            it.shelfCategory == ShelfCategory.TRENDING || it.rating >= 8.7
                        }
                        ShelfCategory.POPULAR -> providerTitles.filter {
                            it.shelfCategory == ShelfCategory.POPULAR || it.releaseYear >= 2024
                        }
                        ShelfCategory.ACTION -> providerTitles.filter {
                            it.shelfCategory == ShelfCategory.ACTION ||
                                it.genres.any { g -> g.equals("Action", ignoreCase = true) }
                        }
                        ShelfCategory.DRAMA -> providerTitles.filter {
                            it.shelfCategory == ShelfCategory.DRAMA ||
                                it.genres.any { g -> g.equals("Drama", ignoreCase = true) }
                        }
                        ShelfCategory.SCIFI_NOIR -> providerTitles.filter {
                            it.shelfCategory == ShelfCategory.SCIFI_NOIR ||
                                it.genres.any { g ->
                                    g.equals("Sci-Fi", ignoreCase = true) ||
                                        g.equals("Thriller", ignoreCase = true)
                                }
                        }
                    }.distinctBy { it.id }
                    if (items.isNotEmpty()) {
                        shelves[category] = items
                    }
                }
                HomeUiState.Ready(
                    heroTitle = hero,
                    continueWatching = bundle.continueWatching,
                    shelves = shelves,
                    shelfPage = currentShelfPage,
                    watchlistIds = bundle.watchlistIds,
                    networkStatus = bundle.networkStatus,
                    catalogSource = bundle.catalogSource,
                    offlineQueueCount = bundle.offlineQueueCount,
                    isRefreshing = refreshing
                )
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState.Loading
    )

    init {
        loadCatalog(initial = true)
        viewModelScope.launch {
            repository.networkStatus
                .collect { status ->
                    if (status == NetworkStatus.ONLINE) {
                        repository.flushOfflineQueue()
                    }
                }
        }
    }

    fun loadCatalog(initial: Boolean = false) {
        viewModelScope.launch {
            nextCatalogPage = 2
            if (initial) {
                isLoading.value = true
                shelfPage.value = 1
            } else {
                isRefreshing.value = true
            }
            errorMessage.value = null
            repository.initializeAndRefreshCatalog()
                .onFailure { err ->
                    errorMessage.value = err.message ?: "Unable to load catalog."
                }
            isLoading.value = false
            isRefreshing.value = false
        }
    }

    fun loadMoreTitles(currentPage: Int) {
        val readyState = uiState.value as? HomeUiState.Ready ?: return
        if (shelfPage.value != currentPage) return
        if (readyState.shelves.values.any { it.size > currentPage * SHELF_PAGE_SIZE }) {
            shelfPage.value = currentPage + 1
            return
        }
        if (isLoadingMoreCatalog || !repository.catalogHasMorePages.value) return

        isLoadingMoreCatalog = true
        viewModelScope.launch {
            val requestedPage = nextCatalogPage
            var shouldLoadAnotherPage = false
            repository.loadMoreCatalogPage(requestedPage)
                .onSuccess { pageResult ->
                    nextCatalogPage = requestedPage + 1
                    if (pageResult.titles.isNotEmpty()) {
                        shelfPage.value = currentPage + 1
                    } else if (pageResult.hasMore) {
                        shouldLoadAnotherPage = true
                    }
                }
                .onFailure { error ->
                    Log.w(TAG, "Unable to load catalog page $requestedPage.", error)
                }
            isLoadingMoreCatalog = false
            if (shouldLoadAnotherPage) loadMoreTitles(currentPage)
        }
    }

    fun toggleWatchlist(titleId: String) {
        viewModelScope.launch {
            repository.toggleWatchlist(titleId)
        }
    }

    class Factory(private val repository: XztCatalogRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HomeViewModel(repository) as T
        }
    }

    companion object {
        const val SHELF_PAGE_SIZE = 20
        const val TAG = "HomeViewModel"
    }
}
