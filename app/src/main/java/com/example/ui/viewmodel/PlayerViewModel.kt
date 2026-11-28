package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.preferences.UserSettings
import com.example.data.preferences.UserSettingsStore
import com.example.data.repository.XztCatalogRepository
import com.example.data.repository.ResolvedProviderStream
import com.example.domain.model.MediaTitle
import com.example.domain.model.NetworkStatus
import com.example.provider.ProviderSubtitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class PlayerEngineMode {
    NATIVE_EXOPLAYER,
    WEBVIEW_EMBED
}

data class PlayerInitialState(
    val isLoading: Boolean = true,
    val media: MediaTitle? = null,
    val resumePositionMs: Long = 0L,
    val playerEngineMode: PlayerEngineMode = PlayerEngineMode.NATIVE_EXOPLAYER,
    val activeStreamUrl: String = "",
    val activeProviderName: String? = null,
    val availableStreams: List<ResolvedProviderStream> = emptyList(),
    val activeStreamIndex: Int = 0,
    val streamSubtitles: List<ProviderSubtitle> = emptyList(),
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
            _state.value = PlayerInitialState(isLoading = true)
            val currentSettings = settingsStore.settings.first()
            val title = repository.getTitleById(titleId)
            if (title == null) {
                _state.value = PlayerInitialState(
                    isLoading = false,
                    errorMessage = "Title not found in catalog."
                )
                return@launch
            }
            val streamsResult: Result<List<ResolvedProviderStream>> = try {
                repository.resolvePlaybackStreams(
                    title = title,
                    baseUrl = currentSettings.baseApiUrl,
                    onProviderAttempt = { providerName ->
                        _state.value = _state.value.copy(
                            isLoading = true,
                            media = title,
                            activeProviderName = providerName,
                            errorMessage = null
                        )
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
            val streams = streamsResult.getOrElse { error ->
                Log.e(TAG, "Provider stream resolution failed for $titleId.", error)
                _state.value = PlayerInitialState(
                    isLoading = false,
                    media = title,
                    errorMessage = "Stream tidak tersedia untuk provider ini."
                )
                return@launch
            }
            val resolvedTitle = repository.getTitleById(titleId) ?: title
            val firstStream = streams.firstOrNull()
            if (firstStream == null) {
                _state.value = PlayerInitialState(
                    isLoading = false,
                    media = resolvedTitle,
                    errorMessage = "Stream tidak tersedia untuk provider ini."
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
            val firstProviderStream = firstStream.stream
            _state.value = PlayerInitialState(
                isLoading = false,
                media = resolvedTitle,
                resumePositionMs = savedMs,
                activeStreamUrl = firstProviderStream.link,
                activeProviderName = firstStream.providerName,
                availableStreams = streams,
                streamSubtitles = firstProviderStream.subtitles,
                errorMessage = null
            )
        }
    }

    fun handleExoPlayerError(positionMs: Long): Boolean {
        val current = _state.value
        if (current.playerEngineMode != PlayerEngineMode.NATIVE_EXOPLAYER) return false

        val nextIndex = current.activeStreamIndex + 1
        val next = current.availableStreams.getOrNull(nextIndex)
        if (next != null) {
            _state.value = current.copy(
                isLoading = false,
                resumePositionMs = positionMs.coerceAtLeast(0L),
                playerEngineMode = PlayerEngineMode.NATIVE_EXOPLAYER,
                activeStreamUrl = next.stream.link,
                activeProviderName = next.providerName,
                activeStreamIndex = nextIndex,
                streamSubtitles = next.stream.subtitles,
                errorMessage = null
            )
            return true
        }

        _state.value = current.copy(
            isLoading = false,
            resumePositionMs = positionMs.coerceAtLeast(0L),
            playerEngineMode = PlayerEngineMode.WEBVIEW_EMBED,
            errorMessage = null
        )
        return true
    }

    fun selectStream(index: Int, positionMs: Long) {
        val current = _state.value
        val selected = current.availableStreams.getOrNull(index) ?: return
        _state.value = current.copy(
            isLoading = false,
            resumePositionMs = positionMs.coerceAtLeast(0L),
            playerEngineMode = PlayerEngineMode.NATIVE_EXOPLAYER,
            activeStreamUrl = selected.stream.link,
            activeProviderName = selected.providerName,
            activeStreamIndex = index,
            streamSubtitles = selected.stream.subtitles,
            errorMessage = null
        )
    }

    fun selectPlayerEngine(mode: PlayerEngineMode, positionMs: Long) {
        val current = _state.value
        if (current.activeStreamUrl.isBlank()) return
        _state.value = current.copy(
            isLoading = false,
            resumePositionMs = positionMs.coerceAtLeast(0L),
            playerEngineMode = mode,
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

    private companion object {
        const val TAG = "PlayerViewModel"
    }
}
