package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.repository.XztCatalogRepository
import com.example.domain.model.MediaTitle
import com.example.domain.model.NetworkStatus
import com.example.domain.model.PlaybackProgress
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class WatchlistEntryUi(
    val media: MediaTitle,
    val progress: PlaybackProgress?
)

data class WatchlistUiState(
    val entries: List<WatchlistEntryUi> = emptyList(),
    val networkStatus: NetworkStatus = NetworkStatus.ONLINE,
    val offlineQueueCount: Int = 0
)

class WatchlistViewModel(
    private val repository: XztCatalogRepository
) : ViewModel() {

    val uiState: StateFlow<WatchlistUiState> = combine(
        repository.watchlistTitles,
        repository.allProgress,
        repository.networkStatus,
        repository.offlineQueueCount
    ) { titles, progressList, networkStatus, queueCount ->
        val progressByTitle = progressList.associateBy { it.titleId }
        WatchlistUiState(
            entries = titles.map { media ->
                WatchlistEntryUi(
                    media = media,
                    progress = progressByTitle[media.id]
                )
            },
            networkStatus = networkStatus,
            offlineQueueCount = queueCount
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = WatchlistUiState()
    )

    fun removeFromWatchlist(titleId: String) {
        viewModelScope.launch {
            repository.toggleWatchlist(titleId)
        }
    }

    class Factory(private val repository: XztCatalogRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return WatchlistViewModel(repository) as T
        }
    }
}
