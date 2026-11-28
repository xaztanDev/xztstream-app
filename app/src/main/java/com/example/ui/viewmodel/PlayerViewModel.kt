package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.preferences.UserSettings
import com.example.data.preferences.UserSettingsStore
import com.example.data.repository.XztCatalogRepository
import com.example.domain.model.MediaTitle
import com.example.domain.model.NetworkStatus
import com.example.provider.ProviderSubtitle
import com.example.provider.selectHlsProviderStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlayerInitialState(
    val isLoading: Boolean = true,
    val media: MediaTitle? = null,
    val resumePositionMs: Long = 0L,
    val activeStreamUrl: String = "",
    val streamSubtitles: List<ProviderSubtitle> = emptyList(),
    val usingBackupSource: Boolean = false,
    val errorMessage: String? = null
)

class PlayerViewModel(
    private val titleId: String,
    private val restartFromStart: Boolean,
    private val repository: XztCatalogRepository,
    private val settingsStore: UserSettingsStore
) : ViewModel() {

    private val _state = MutableStateFlow(PlayerInitialState())
    val state: StateFlow<PlayerInitialState> = _state.asStateFlow()

    val networkStatus: StateFlow<NetworkStatus> = repository.networkStatus
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = NetworkStatus.ONLINE
        )

    val settings: StateFlow<UserSettings> = settingsStore.settings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UserSettings()
        )

    fun isMeteredConnection(): Boolean = repository.isMeteredConnection()

    init {
        loadStreamTarget()
    }

    fun loadStreamTarget() {
        viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true, errorMessage = null)
            val currentSettings = settingsStore.settings.first()
            val title = repository.getTitleById(titleId)
            if (title == null) {
                _state.value = PlayerInitialState(
                    isLoading = false,
                    errorMessage = "Title not found in catalog."
                )
                return@launch
            }
            val streamsResult = repository.resolvePlaybackStreams(
                title = title,
                baseUrl = currentSettings.baseApiUrl
            )
            val stream = streamsResult.getOrElse { error ->
                _state.value = PlayerInitialState(
                    isLoading = false,
                    media = title,
                    errorMessage = error.message ?: "Unable to resolve a provider stream."
                )
                return@launch
            }
            val hlsStream = selectHlsProviderStream(stream)
            if (hlsStream == null) {
                _state.value = PlayerInitialState(
                    isLoading = false,
                    media = title,
                    errorMessage = "The active provider did not return an HLS (.m3u8) stream."
                )
                return@launch
            }
            val savedMs = if (restartFromStart || !currentSettings.autoResumeEnabled) {
                0L
            } else {
                val progress = repository.getSavedProgress(titleId)
                if (progress != null && progress.progressFraction < 0.96f) {
                    progress.positionMs
                } else {
                    0L
                }
            }
            _state.value = PlayerInitialState(
                isLoading = false,
                media = title,
                resumePositionMs = savedMs,
                activeStreamUrl = hlsStream.link,
                streamSubtitles = hlsStream.subtitles,
                usingBackupSource = false,
                errorMessage = null
            )
        }
    }

    fun switchToBackupStream() {
        val currentMedia = _state.value.media ?: return
        _state.value = _state.value.copy(
            activeStreamUrl = currentMedia.streamSource.backupUrl,
            streamSubtitles = emptyList(),
            usingBackupSource = true,
            errorMessage = null
        )
    }

    fun persistProgress(positionMs: Long, durationMs: Long) {
        if (durationMs <= 0L) return
        viewModelScope.launch {
            repository.savePlaybackProgress(
                titleId = titleId,
                positionMs = positionMs,
                durationMs = durationMs
            )
        }
    }

    class Factory(
        private val titleId: String,
        private val restartFromStart: Boolean,
        private val repository: XztCatalogRepository,
        private val settingsStore: UserSettingsStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PlayerViewModel(titleId, restartFromStart, repository, settingsStore) as T
        }
    }
}
