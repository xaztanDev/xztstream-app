package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.repository.XztCatalogRepository
import com.example.domain.model.ContentType
import com.example.domain.model.MediaTitle
import com.example.domain.model.NetworkStatus
import com.example.domain.model.SearchFilterState
import com.example.domain.model.YearFilterBand
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SearchUiState(
    val filterState: SearchFilterState = SearchFilterState(),
    val results: List<MediaTitle> = emptyList(),
    val watchlistIds: Set<String> = emptySet(),
    val isSearching: Boolean = false,
    val networkStatus: NetworkStatus = NetworkStatus.ONLINE,
    val totalResults: Int = 0,
    val hasMoreResults: Boolean = false
)

internal fun mergeSearchCatalog(
    remoteResults: List<MediaTitle>?,
    localCatalog: List<MediaTitle>
): List<MediaTitle> = (remoteResults.orEmpty() + localCatalog).distinctBy { it.id }

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel(
    private val repository: XztCatalogRepository
) : ViewModel() {

    private val _rawQuery = MutableStateFlow("")
    val rawQuery: StateFlow<String> = _rawQuery.asStateFlow()

    private val _selectedGenre = MutableStateFlow<String?>(null)
    private val _selectedYearBand = MutableStateFlow(YearFilterBand.ALL)
    private val _selectedContentType = MutableStateFlow<ContentType?>(null)
    private val _isSearching = MutableStateFlow(false)
    private val _visiblePage = MutableStateFlow(1)
    private val _remotePageRefresh = MutableStateFlow(0)

    private var cachedRemoteQuery: String? = null
    private var cachedRemoteResults: List<MediaTitle> = emptyList()
    private var cachedRemotePage = 1
    private var cachedRemoteHasMore = false
    private var isLoadingRemotePage = false

    private val debouncedQuery = _rawQuery
        .debounce(300L)
        .distinctUntilChanged()

    private val filterFlow = combine(
        debouncedQuery,
        _selectedGenre,
        _selectedYearBand,
        _selectedContentType
    ) { query, genre, yearBand, contentType ->
        SearchFilterState(
            query = query,
            selectedGenre = genre,
            selectedYearBand = yearBand,
            selectedContentType = contentType
        )
    }

    private val remoteSearchBaseFlow: Flow<Pair<String, List<MediaTitle>?>> =
        combine(debouncedQuery, repository.networkStatus, _remotePageRefresh) { query, netStatus, _ ->
            query.trim() to netStatus
        }.flatMapLatest { (trimmedQuery, netStatus) ->
            flow {
                if (trimmedQuery.isEmpty()) {
                    _isSearching.value = false
                    emit("" to null)
                } else if (netStatus == NetworkStatus.OFFLINE) {
                    _isSearching.value = false
                    emit(trimmedQuery to null)
                } else if (cachedRemoteQuery.equals(trimmedQuery, ignoreCase = true)) {
                    _isSearching.value = false
                    emit(trimmedQuery to cachedRemoteResults)
                } else {
                    _isSearching.value = true
                    emit(trimmedQuery to emptyList())
                    val result = repository.searchRemoteCatalog(trimmedQuery, page = 1)
                    val remotePage = result.getOrNull()
                    if (remotePage != null) {
                        cachedRemoteQuery = trimmedQuery
                        cachedRemoteResults = remotePage.titles
                        cachedRemotePage = 1
                        cachedRemoteHasMore = remotePage.hasMore
                    }
                    _isSearching.value = false
                    emit(trimmedQuery to remotePage?.titles)
                }
            }
        }

    val uiState: StateFlow<SearchUiState> = combine(
        filterFlow,
        remoteSearchBaseFlow,
        repository.catalog,
        repository.watchlistIds,
        _isSearching,
        repository.isCatalogLoading,
        repository.networkStatus,
        _visiblePage
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val filter = values[0] as SearchFilterState
        @Suppress("UNCHECKED_CAST")
        val remotePair = values[1] as Pair<String, List<MediaTitle>?>
        @Suppress("UNCHECKED_CAST")
        val localCatalog = values[2] as List<MediaTitle>
        @Suppress("UNCHECKED_CAST")
        val watchlistIds = values[3] as Set<String>
        val searchingRemote = values[4] as Boolean
        val catalogLoading = values[5] as Boolean
        val networkStatus = values[6] as NetworkStatus
        val visiblePage = values[7] as Int

        val trimmedQuery = filter.query.trim()
        val waitingForInitialCatalog = trimmedQuery.isEmpty() &&
            localCatalog.isEmpty() &&
            catalogLoading

        val searchCatalog = if (
            trimmedQuery.isNotEmpty() &&
            remotePair.first == trimmedQuery &&
            remotePair.second != null
        ) {
            mergeSearchCatalog(remotePair.second, localCatalog)
        } else {
            localCatalog
        }

        val allResults = when {
            searchingRemote || waitingForInitialCatalog -> emptyList()
            else -> repository.filterCatalog(searchCatalog, filter)
        }
        val results = allResults.take(visiblePage * RESULTS_PAGE_SIZE)

        SearchUiState(
            filterState = filter,
            results = results,
            watchlistIds = watchlistIds,
            isSearching = searchingRemote || waitingForInitialCatalog,
            networkStatus = networkStatus,
            totalResults = allResults.size,
            hasMoreResults = allResults.size > results.size ||
                (trimmedQuery.isNotEmpty() &&
                    networkStatus == NetworkStatus.ONLINE &&
                    remotePair.first == trimmedQuery &&
                    cachedRemoteHasMore)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SearchUiState(isSearching = true)
    )

    fun onQueryChange(newQuery: String) {
        _visiblePage.value = 1
        _rawQuery.value = newQuery
        if (newQuery.trim().isNotEmpty() &&
            !cachedRemoteQuery.equals(newQuery.trim(), ignoreCase = true)
        ) {
            _isSearching.value = true
        }
    }

    fun selectGenre(genre: String?) {
        _visiblePage.value = 1
        _selectedGenre.value = if (_selectedGenre.value == genre) null else genre
    }

    fun selectYearBand(yearBand: YearFilterBand) {
        _visiblePage.value = 1
        _selectedYearBand.value = if (_selectedYearBand.value == yearBand) YearFilterBand.ALL else yearBand
    }

    fun selectContentType(type: ContentType?) {
        _visiblePage.value = 1
        _selectedContentType.value = if (_selectedContentType.value == type) null else type
    }

    fun clearAllFilters() {
        _visiblePage.value = 1
        _rawQuery.value = ""
        _selectedGenre.value = null
        _selectedYearBand.value = YearFilterBand.ALL
        _selectedContentType.value = null
    }

    fun loadNextPage() {
        val currentState = uiState.value
        if (currentState.isSearching) return
        if (currentState.results.size < currentState.totalResults) {
            _visiblePage.value += 1
            return
        }
        val query = currentState.filterState.query.trim()
        if (
            query.isEmpty() ||
            currentState.networkStatus != NetworkStatus.ONLINE ||
            !cachedRemoteHasMore ||
            !cachedRemoteQuery.equals(query, ignoreCase = true) ||
            isLoadingRemotePage
        ) {
            return
        }

        isLoadingRemotePage = true
        _isSearching.value = true
        viewModelScope.launch {
            val requestedPage = cachedRemotePage + 1
            val result = repository.searchRemoteCatalog(query, requestedPage)
            val remotePage = result.getOrNull()
            if (remotePage != null) {
                cachedRemoteResults = (cachedRemoteResults + remotePage.titles)
                    .distinctBy { it.id }
                cachedRemotePage = requestedPage
                cachedRemoteHasMore = remotePage.hasMore
                _visiblePage.value += 1
                _remotePageRefresh.value += 1
            } else {
                cachedRemoteHasMore = false
                Log.w(
                    TAG,
                    "Unable to load search page $requestedPage.",
                    result.exceptionOrNull()
                )
                _remotePageRefresh.value += 1
            }
            isLoadingRemotePage = false
            _isSearching.value = false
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
            return SearchViewModel(repository) as T
        }
    }

    private companion object {
        const val TAG = "SearchViewModel"
        const val RESULTS_PAGE_SIZE = 20
    }
}
