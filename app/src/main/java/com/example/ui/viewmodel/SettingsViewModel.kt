package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.DefaultStreamQuality
import com.example.data.preferences.ThemeAccent
import com.example.data.preferences.UserSettings
import com.example.data.preferences.UserSettingsStore
import com.example.data.repository.XztCatalogRepository
import com.example.provider.ProviderIntegrationTester
import com.example.provider.ProviderSuiteReport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: UserSettings = UserSettings(),
    val watchlistCount: Int = 0,
    val progressCount: Int = 0,
    val catalogCount: Int = 0,
    val isRunningDiagnostics: Boolean = false,
    val diagnosticsReport: ProviderSuiteReport? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class SettingsViewModel(
    private val repository: XztCatalogRepository,
    private val settingsStore: UserSettingsStore
) : ViewModel() {

    private val statusMessage = MutableStateFlow<String?>(null)
    private val errorMessage = MutableStateFlow<String?>(null)
    private val isRunningDiagnostics = MutableStateFlow(false)
    private val diagnosticsReport = MutableStateFlow<ProviderSuiteReport?>(null)
    private val providerTester = ProviderIntegrationTester()

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsStore.settings,
        repository.watchlistIds,
        repository.allProgress,
        repository.catalog,
        isRunningDiagnostics,
        diagnosticsReport,
        statusMessage,
        errorMessage
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val settings = values[0] as UserSettings
        @Suppress("UNCHECKED_CAST")
        val watchlist = values[1] as Set<String>
        @Suppress("UNCHECKED_CAST")
        val progress = values[2] as List<*>
        @Suppress("UNCHECKED_CAST")
        val catalog = values[3] as List<*>
        val runningDiag = values[4] as Boolean
        val report = values[5] as ProviderSuiteReport?
        val status = values[6] as String?
        val error = values[7] as String?

        SettingsUiState(
            settings = settings,
            watchlistCount = watchlist.size,
            progressCount = progress.size,
            catalogCount = catalog.size,
            isRunningDiagnostics = runningDiag,
            diagnosticsReport = report,
            statusMessage = status,
            errorMessage = error
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState()
    )

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            settingsStore.setLanguage(language)
        }
    }

    fun setThemeAccent(accent: ThemeAccent) {
        viewModelScope.launch {
            settingsStore.setThemeAccent(accent)
        }
    }

    fun setPureOledBlack(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setPureOledBlack(enabled)
        }
    }

    fun setDefaultQuality(quality: DefaultStreamQuality) {
        viewModelScope.launch {
            settingsStore.setDefaultQuality(quality)
        }
    }

    fun setSubtitlesDefaultOn(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setSubtitlesDefaultOn(enabled)
        }
    }

    fun setAutoResumeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setAutoResumeEnabled(enabled)
        }
    }

    fun setWifiOnlyStreaming(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setWifiOnlyStreaming(enabled)
        }
    }

    fun switchAccount(accountId: String) {
        viewModelScope.launch {
            settingsStore.switchAccount(accountId)
            val isId = uiState.value.settings.language == AppLanguage.INDONESIAN
            statusMessage.value = if (isId) "Akun berhasil diganti" else "Account switched"
            errorMessage.value = null
        }
    }

    fun addAndSwitchAccount(name: String, handle: String) {
        viewModelScope.launch {
            settingsStore.addAndSwitchAccount(name, handle)
            val isId = uiState.value.settings.language == AppLanguage.INDONESIAN
            statusMessage.value = if (isId) "Akun baru ditambahkan & aktif" else "Account added & active"
            errorMessage.value = null
        }
    }

    fun signOut() {
        viewModelScope.launch {
            settingsStore.signOut()
            val isId = uiState.value.settings.language == AppLanguage.INDONESIAN
            statusMessage.value = if (isId) "Berhasil keluar dari akun" else "Signed out of account"
            errorMessage.value = null
        }
    }

    fun clearPlaybackHistory() {
        viewModelScope.launch {
            repository.clearPlaybackHistory()
            val isId = uiState.value.settings.language == AppLanguage.INDONESIAN
            statusMessage.value = if (isId) "Riwayat pemutaran dihapus" else "Playback history cleared"
            errorMessage.value = null
        }
    }

    fun clearWatchlist() {
        viewModelScope.launch {
            repository.clearWatchlist()
            val isId = uiState.value.settings.language == AppLanguage.INDONESIAN
            statusMessage.value = if (isId) "Daftar tonton dikosongkan" else "Watchlist cleared"
            errorMessage.value = null
        }
    }

    fun resetCatalogCache() {
        viewModelScope.launch {
            repository.resetCatalogCache()
            val isId = uiState.value.settings.language == AppLanguage.INDONESIAN
            statusMessage.value = if (isId) "Cache katalog disegarkan" else "Catalog cache refreshed"
            errorMessage.value = null
        }
    }

    suspend fun buildBackupJson(): String {
        val current = settingsStore.settings.first()
        return repository.exportBackupJson(current)
    }

    fun notifyBackupExported(success: Boolean, detail: String? = null) {
        val isId = uiState.value.settings.language == AppLanguage.INDONESIAN
        if (success) {
            statusMessage.value = if (isId) "Backup berhasil disimpan" else "Backup exported successfully"
            errorMessage.value = null
        } else {
            errorMessage.value = detail ?: if (isId) "Gagal menyimpan backup" else "Failed to export backup"
        }
    }

    fun restoreFromJson(rawJson: String) {
        viewModelScope.launch {
            val isId = uiState.value.settings.language == AppLanguage.INDONESIAN
            repository.restoreBackupJson(rawJson, settingsStore)
                .onSuccess { payload ->
                    statusMessage.value = if (isId) {
                        "Backup dipulihkan (${payload.watchlistTitleIds.size} daftar, ${payload.playbackProgress.size} riwayat)"
                    } else {
                        "Restored (${payload.watchlistTitleIds.size} saved, ${payload.playbackProgress.size} history)"
                    }
                    errorMessage.value = null
                }
                .onFailure { err ->
                    errorMessage.value = err.message
                        ?: if (isId) "File backup tidak valid" else "Invalid backup file"
                }
        }
    }

    fun runSourceDiagnostics() {
        viewModelScope.launch {
            isRunningDiagnostics.value = true
            diagnosticsReport.value = null
            val report = providerTester.testAllProviders()
            diagnosticsReport.value = report
            isRunningDiagnostics.value = false
        }
    }

    fun dismissDiagnostics() {
        diagnosticsReport.value = null
    }

    fun dismissBanner() {
        statusMessage.value = null
        errorMessage.value = null
    }

    class Factory(
        private val repository: XztCatalogRepository,
        private val settingsStore: UserSettingsStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(repository, settingsStore) as T
        }
    }
}
