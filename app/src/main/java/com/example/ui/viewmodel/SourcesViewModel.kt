package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.ProviderEntity
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.UserSettings
import com.example.data.preferences.UserSettingsStore
import com.example.data.remote.StreamApiService
import com.example.data.repository.XztCatalogRepository
import com.example.domain.model.NetworkStatus
import com.example.provider.BuiltInProviders
import com.example.provider.ProviderCatalogSection
import com.example.provider.ProviderGenre
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface BackendHealthUi {
    data object Idle : BackendHealthUi
    data object Checking : BackendHealthUi
    data class Healthy(val status: String, val timestamp: String?) : BackendHealthUi
    data class Unreachable(val reason: String) : BackendHealthUi
}

data class ProviderItemUi(
    val entity: ProviderEntity,
    val description: String,
    val catalogSections: List<ProviderCatalogSection>,
    val genres: List<ProviderGenre>,
    val isBuiltIn: Boolean
)

data class SourcesUiState(
    val providers: List<ProviderItemUi> = emptyList(),
    val activeProviderId: String = XztCatalogRepository.DEFAULT_PROVIDER_ID,
    val baseApiUrl: String = StreamApiService.DEFAULT_BASE_API_URL,
    val healthStatus: BackendHealthUi = BackendHealthUi.Idle,
    val networkStatus: NetworkStatus = NetworkStatus.ONLINE,
    val isImporting: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class SourcesViewModel(
    private val repository: XztCatalogRepository,
    private val settingsStore: UserSettingsStore
) : ViewModel() {

    private val isImporting = MutableStateFlow(false)
    private val healthStatus = MutableStateFlow<BackendHealthUi>(BackendHealthUi.Idle)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val errorMessage = MutableStateFlow<String?>(null)

    private data class SourcesControlState(
        val baseApiUrl: String,
        val health: BackendHealthUi,
        val importing: Boolean,
        val status: String?,
        val error: String?
    )

    private val controlFlow = combine(
        settingsStore.settings,
        healthStatus,
        isImporting,
        statusMessage,
        errorMessage
    ) { settings: UserSettings, health, importing, status, error ->
        SourcesControlState(
            baseApiUrl = settings.baseApiUrl,
            health = health,
            importing = importing,
            status = status,
            error = error
        )
    }

    val uiState: StateFlow<SourcesUiState> = combine(
        repository.providers,
        repository.networkStatus,
        controlFlow
    ) { entities, network, ctrl ->
        val items = entities.map { entity ->
            val impl = BuiltInProviders.byId(entity.value)
            ProviderItemUi(
                entity = entity,
                description = "",
                catalogSections = emptyList(),
                genres = emptyList(),
                isBuiltIn = impl != null
            )
        }
        val activeId = entities.firstOrNull { it.isActive }?.value ?: XztCatalogRepository.DEFAULT_PROVIDER_ID
        SourcesUiState(
            providers = items,
            activeProviderId = activeId,
            baseApiUrl = ctrl.baseApiUrl,
            healthStatus = ctrl.health,
            networkStatus = network,
            isImporting = ctrl.importing,
            statusMessage = ctrl.status,
            errorMessage = ctrl.error
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SourcesUiState()
    )

    init {
        viewModelScope.launch {
            val baseUrl = settingsStore.settings.first().baseApiUrl
            if (repository.networkStatus.value == NetworkStatus.ONLINE) {
                runHealthCheckInternal(baseUrl, showBanner = false)
                runSyncManifestInternal(baseUrl, showBanner = false)
            }
        }
    }

    fun toggleProviderEnabled(value: String) {
        viewModelScope.launch {
            repository.toggleProviderDisabled(value)
        }
    }

    fun setActiveProvider(value: String) {
        viewModelScope.launch {
            repository.setActiveProvider(value)
            val entity = uiState.value.providers.firstOrNull { it.entity.value == value }?.entity
            val displayName = entity?.displayName
                ?: BuiltInProviders.byId(value)?.manifest?.displayName
                ?: value
            statusMessage.value = displayName
            errorMessage.value = null
        }
    }

    fun checkBackendHealth() {
        viewModelScope.launch {
            val baseUrl = uiState.value.baseApiUrl
            runHealthCheckInternal(baseUrl, showBanner = true)
        }
    }

    fun syncManifestFromDefaultSource() {
        viewModelScope.launch {
            val baseUrl = uiState.value.baseApiUrl
            runSyncManifestInternal(baseUrl, showBanner = true)
        }
    }

    fun updateBaseApiUrl(rawUrl: String) {
        viewModelScope.launch {
            runCatching {
                settingsStore.setBaseApiUrl(rawUrl)
            }.onSuccess {
                val normalized = StreamApiService.normalizeBaseUrl(rawUrl)
                statusMessage.value = "Base API URL: $normalized"
                errorMessage.value = null
                runHealthCheckInternal(normalized, showBanner = false)
                runSyncManifestInternal(normalized, showBanner = true)
            }.onFailure { err ->
                errorMessage.value = err.message ?: "Invalid Base API URL"
            }
        }
    }

    fun resetBaseApiUrl() {
        updateBaseApiUrl(StreamApiService.DEFAULT_BASE_API_URL)
    }

    fun importManifestFromUrl(url: String) {
        viewModelScope.launch {
            isImporting.value = true
            statusMessage.value = null
            errorMessage.value = null
            repository.importManifestFromUrl(url)
                .onSuccess { count ->
                    statusMessage.value = "Validated and imported $count provider entry(s) from manifest.json"
                }
                .onFailure { err ->
                    errorMessage.value = err.message ?: "Failed to validate manifest.json"
                }
            isImporting.value = false
        }
    }

    fun importManifestFromJson(rawJson: String) {
        viewModelScope.launch {
            isImporting.value = true
            statusMessage.value = null
            errorMessage.value = null
            repository.importManifestJson(rawJson)
                .onSuccess { count ->
                    statusMessage.value = "Validated and imported $count provider entry(s)"
                }
                .onFailure { err ->
                    errorMessage.value = err.message ?: "Invalid manifest.json format"
                }
            isImporting.value = false
        }
    }

    fun dismissBannerMessage() {
        statusMessage.value = null
        errorMessage.value = null
    }

    private suspend fun runHealthCheckInternal(baseUrl: String, showBanner: Boolean) {
        healthStatus.value = BackendHealthUi.Checking
        val isId = settingsStore.settings.first().language == AppLanguage.INDONESIAN
        repository.checkStreamApiHealth(baseUrl)
            .onSuccess { resp ->
                healthStatus.value = BackendHealthUi.Healthy(
                    status = resp.status,
                    timestamp = resp.timestamp
                )
                if (showBanner) {
                    statusMessage.value = if (isId) {
                        "Endpoint /health aktif (${resp.status})"
                    } else {
                        "Endpoint /health reachable (${resp.status})"
                    }
                    errorMessage.value = null
                }
            }
            .onFailure { err ->
                val reason = err.message ?: "Health check failed"
                healthStatus.value = BackendHealthUi.Unreachable(reason)
                if (showBanner) {
                    errorMessage.value = reason
                }
            }
    }

    private suspend fun runSyncManifestInternal(baseUrl: String, showBanner: Boolean) {
        isImporting.value = true
        val isId = settingsStore.settings.first().language == AppLanguage.INDONESIAN
        repository.syncManifestFromBaseUrl(baseUrl)
            .onSuccess { count ->
                if (showBanner) {
                    statusMessage.value = if (isId) {
                        "Sinkronisasi /manifest.json selesai ($count sumber)"
                    } else {
                        "Synced /manifest.json ($count sources)"
                    }
                    errorMessage.value = null
                }
            }
            .onFailure { err ->
                if (showBanner) {
                    errorMessage.value = err.message ?: "Failed to load /manifest.json"
                }
            }
        isImporting.value = false
    }

    class Factory(
        private val repository: XztCatalogRepository,
        private val settingsStore: UserSettingsStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SourcesViewModel(repository, settingsStore) as T
        }
    }
}
