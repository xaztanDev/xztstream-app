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

sealed interface DetailUiState {
    data object Loading : DetailUiState
    data class Ready(
        val media: MediaTitle,
        val isInWatchlist: Boolean,
        val savedProgress: PlaybackProgress?,
        val relatedTitles: List<MediaTitle>,
        val networkStatus: NetworkStatus
    ) : DetailUiState

    data class NotFound(val titleId: String) : DetailUiState
}

class DetailViewModel(
    private val titleId: String,
    private val repository: XztCatalogRepository
) : ViewModel() {

    val uiState: StateFlow<DetailUiState> = combine(
        repository.observeTitleById(titleId),
        repository.observeIsInWatchlist(titleId),
        repository.observeProgress(titleId),
        repository.catalog,
        repository.networkStatus
    ) { title, inWatchlist, progress, catalog, networkStatus ->
        if (title == null) {
            DetailUiState.NotFound(titleId)
        } else {
            val related = catalog
                .filter { it.id != title.id && it.genres.any { g -> title.genres.contains(g) } }
                .take(6)
            DetailUiState.Ready(
                media = title,
                isInWatchlist = inWatchlist,
                savedProgress = progress?.takeIf { it.positionMs >= 1_000L && it.progressFraction < 0.96f },
                relatedTitles = related,
                networkStatus = networkStatus
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DetailUiState.Loading
    )

    init {
        viewModelScope.launch {
            repository.ensureTitleDetailsLoaded(titleId)
        }
    }

    fun toggleWatchlist() {
        viewModelScope.launch {
            repository.toggleWatchlist(titleId)
        }
    }

    class Factory(
        private val titleId: String,
        private val repository: XztCatalogRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DetailViewModel(titleId, repository) as T
        }
    }
}
