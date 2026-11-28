package com.example

import android.app.Application
import com.example.data.local.XztDatabase
import com.example.data.network.ConnectivityObserver
import com.example.data.preferences.UserSettingsStore
import com.example.data.remote.SafeCatalogProxyClient
import com.example.data.remote.StreamApiService
import com.example.data.repository.XztCatalogRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AppContainer(application: Application) {
    val database: XztDatabase by lazy { XztDatabase.getInstance(application) }
    val connectivityObserver: ConnectivityObserver by lazy { ConnectivityObserver(application) }
    val proxyClient: SafeCatalogProxyClient by lazy { SafeCatalogProxyClient() }
    val streamApiService: StreamApiService by lazy {
        StreamApiService(applicationContext = application.applicationContext)
    }
    val settingsStore: UserSettingsStore by lazy { UserSettingsStore(application) }
    val repository: XztCatalogRepository by lazy {
        XztCatalogRepository(
            dao = database.xztDao(),
            proxyClient = proxyClient,
            connectivityObserver = connectivityObserver,
            streamApiService = streamApiService,
            settingsStore = settingsStore
        )
    }
}

class XztStreamApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val _boundaryError = MutableStateFlow<Throwable?>(null)
    val boundaryError: StateFlow<Throwable?> = _boundaryError.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            _boundaryError.value = throwable
            // Only delegate if main thread cannot recover; otherwise surface ErrorBoundary UI
            if (thread.name != "main") {
                return@setDefaultUncaughtExceptionHandler
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    fun reportUiBoundaryError(throwable: Throwable) {
        _boundaryError.value = throwable
    }

    fun clearBoundaryError() {
        _boundaryError.value = null
    }
}
