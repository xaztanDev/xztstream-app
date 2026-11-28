package com.example.data.repository

import com.example.data.backup.BackupProgressDto
import com.example.data.backup.BackupProviderDto
import com.example.data.backup.BackupSettingsDto
import com.example.data.backup.XztBackupPayload
import com.example.data.backup.XztBackupSerializer
import com.example.data.catalog.VerifiedCinemaCatalog
import com.example.data.local.OfflineQueueEntity
import com.example.data.local.PlaybackProgressEntity
import com.example.data.local.ProviderEntity
import com.example.data.local.WatchlistEntity
import com.example.data.local.XztDao
import com.example.data.local.toDomain
import com.example.data.local.toEntity
import com.example.data.network.ConnectivityObserver
import com.example.data.preferences.UserSettings
import com.example.data.preferences.UserSettingsStore
import com.example.data.remote.SafeCatalogProxyClient
import com.example.data.remote.RemoteCatalogPage
import com.example.data.remote.StreamApiHealthResponse
import com.example.data.remote.StreamApiService
import com.example.domain.model.CatalogLoadSource
import com.example.domain.model.ContentType
import com.example.domain.model.ContinueWatchingItem
import com.example.domain.model.MediaTitle
import com.example.domain.model.NetworkStatus
import com.example.domain.model.PlaybackProgress
import com.example.domain.model.SearchFilterState
import com.example.domain.model.YearFilterBand
import com.example.provider.BuiltInProviders
import com.example.provider.ProviderManifestEntry
import com.example.provider.ProviderManifestParser
import com.example.provider.ProviderStream
import com.example.provider.selectPlayableProviderStreams
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext

data class ResolvedProviderStream(
    val providerId: String,
    val providerName: String,
    val stream: ProviderStream
)

class XztCatalogRepository(
    private val dao: XztDao,
    private val proxyClient: SafeCatalogProxyClient,
    private val connectivityObserver: ConnectivityObserver,
    private val streamApiService: StreamApiService = StreamApiService(),
    private val settingsStore: UserSettingsStore? = null
) {
    val networkStatus: StateFlow<NetworkStatus> = connectivityObserver.networkStatus

    private val _catalogSource = MutableStateFlow(CatalogLoadSource.LOCAL_CACHE)
    val catalogSource: StateFlow<CatalogLoadSource> = _catalogSource.asStateFlow()

    private val _isCatalogLoading = MutableStateFlow(false)
    val isCatalogLoading: StateFlow<Boolean> = _isCatalogLoading.asStateFlow()

    private val _catalogHasMorePages = MutableStateFlow(false)
    val catalogHasMorePages: StateFlow<Boolean> = _catalogHasMorePages.asStateFlow()

    private val searchDiscoveredTitles = MutableStateFlow<Map<String, MediaTitle>>(emptyMap())

    val providers: Flow<List<ProviderEntity>> = dao.observeProviders()

    val activeProviderId: Flow<String> = providers.map { list ->
        list.firstOrNull { it.isActive && !it.disabled }?.value ?: DEFAULT_PROVIDER_ID
    }

    val catalog: Flow<List<MediaTitle>> = dao.observeCatalog().map { entities ->
        entities.map { it.toDomain() }
    }

    val watchlistIds: Flow<Set<String>> = dao.observeWatchlist().map { list ->
        list.map { it.titleId }.toSet()
    }

    val watchlistTitles: Flow<List<MediaTitle>> = combine(
        catalog,
        searchDiscoveredTitles,
        dao.observeWatchlist()
    ) { allTitles, discovered, watchlistEntries ->
        val titleMap = discovered + allTitles.associateBy { it.id }
        watchlistEntries.mapNotNull { entry -> titleMap[entry.titleId] }
    }

    val allProgress: Flow<List<PlaybackProgress>> = dao.observeAllProgress().map { entities ->
        entities.map { it.toDomain() }
    }

    val continueWatching: Flow<List<ContinueWatchingItem>> = combine(
        catalog,
        searchDiscoveredTitles,
        allProgress
    ) { allTitles, discovered, progressList ->
        val titleMap = discovered + allTitles.associateBy { it.id }
        progressList
            .filter { it.positionMs >= 1_000L && it.progressFraction < 0.96f }
            .mapNotNull { progress ->
                titleMap[progress.titleId]?.let { media ->
                    ContinueWatchingItem(media = media, progress = progress)
                }
            }
    }

    val offlineQueueCount: Flow<Int> = dao.observeOfflineQueueCount()

    suspend fun initializeAndRefreshCatalog(): Result<CatalogLoadSource> = withContext(Dispatchers.IO) {
        _isCatalogLoading.value = true
        _catalogHasMorePages.value = false
        try {
            val now = System.currentTimeMillis()
            val existingProviders = dao.getAllProvidersOnce()
            val legacyIds = setOf("xzt_open_cinema", "adaptive_hls_lab", "noir_shorts_vault")
            val hasLegacyProviders = existingProviders.any { it.value in legacyIds }
            if (existingProviders.isEmpty() || hasLegacyProviders) {
                val previousActiveLegacy = existingProviders.firstOrNull { it.isActive }?.value
                val mappedActiveId = when (previousActiveLegacy) {
                    "adaptive_hls_lab" -> "xzt_hls"
                    "noir_shorts_vault" -> "xzt_shorts"
                    else -> DEFAULT_PROVIDER_ID
                }
                val customProviders = existingProviders.filterNot { it.value in legacyIds }
                if (hasLegacyProviders) {
                    dao.clearAllProviders()
                }
                val builtInEntities = BuiltInProviders.all.map { provider ->
                    ProviderEntity(
                        value = provider.manifest.value,
                        displayName = provider.manifest.displayName,
                        version = provider.manifest.version,
                        icon = provider.manifest.icon,
                        type = provider.manifest.type,
                        disabled = provider.manifest.disabled,
                        isActive = provider.manifest.value == mappedActiveId &&
                            customProviders.none { it.isActive },
                        updatedAt = now
                    )
                }
                dao.upsertProviders(builtInEntities + customProviders)
            }

            val net = connectivityObserver.refreshStatus()
            if (net == NetworkStatus.OFFLINE) {
                _catalogHasMorePages.value = false
                if (dao.getCatalogCount() == 0) {
                    dao.upsertCatalog(VerifiedCinemaCatalog.titles.map { it.toEntity(now) })
                    _catalogSource.value = CatalogLoadSource.BUNDLED_FALLBACK
                } else {
                    _catalogSource.value = CatalogLoadSource.LOCAL_CACHE
                }
                return@withContext Result.success(_catalogSource.value)
            }

            // Remove legacy sample entries when online so Home Screen waits in skeleton loading for real titles
            dao.clearSampleCatalog()
            flushOfflineQueue()

            val baseUrl = settingsStore?.settings?.first()?.baseApiUrl ?: StreamApiService.DEFAULT_BASE_API_URL
            val remoteResult = streamApiService.fetchRealCatalog(baseUrl)
                .recoverCatching { primaryErr ->
                    val fallbackTitles = proxyClient.fetchValidatedCatalog().getOrElse { throw primaryErr }
                    RemoteCatalogPage(fallbackTitles, hasMore = false)
                }

            if (remoteResult.isSuccess) {
                val remotePage = remoteResult.getOrThrow()
                val updateTs = System.currentTimeMillis()
                _catalogHasMorePages.value = remotePage.hasMore
                dao.clearSampleCatalog()
                dao.clearUnpinnedCatalog()
                dao.upsertCatalog(remotePage.titles.map { it.toEntity(updateTs) })
                _catalogSource.value = CatalogLoadSource.LIVE_PROXY
                Result.success(_catalogSource.value)
            } else {
                if (dao.getCatalogCount() > 0) {
                    _catalogSource.value = CatalogLoadSource.LOCAL_CACHE
                    Result.success(_catalogSource.value)
                } else {
                    Result.failure(
                        remoteResult.exceptionOrNull()
                            ?: IllegalStateException("Unable to load catalog from Stream API.")
                    )
                }
            }
        } finally {
            _isCatalogLoading.value = false
        }
    }

    suspend fun toggleProviderDisabled(value: String) = withContext(Dispatchers.IO) {
        val existing = dao.getProvider(value) ?: return@withContext
        val nextDisabled = !existing.disabled
        dao.setProviderDisabled(value, nextDisabled)
        if (nextDisabled && existing.isActive) {
            dao.clearActiveProviders()
            dao.setActiveProvider(DEFAULT_PROVIDER_ID)
        }
    }

    suspend fun setActiveProvider(value: String) = withContext(Dispatchers.IO) {
        val target = dao.getProvider(value)
        if (target == null && BuiltInProviders.byId(value) == null) return@withContext
        dao.clearActiveProviders()
        dao.setActiveProvider(value)
    }

    suspend fun checkStreamApiHealth(
        baseUrl: String = StreamApiService.DEFAULT_BASE_API_URL
    ): Result<StreamApiHealthResponse> = streamApiService.checkHealth(baseUrl)

    suspend fun syncManifestFromBaseUrl(
        baseUrl: String = StreamApiService.DEFAULT_BASE_API_URL
    ): Result<Int> = withContext(Dispatchers.IO) {
        streamApiService.fetchManifest(baseUrl).map { entries ->
            persistManifestEntries(entries)
            entries.size
        }
    }

    suspend fun importManifestFromUrl(url: String): Result<Int> = withContext(Dispatchers.IO) {
        ProviderManifestParser.fetchRemoteManifest(url).map { entries ->
            persistManifestEntries(entries)
            entries.size
        }
    }

    suspend fun importManifestJson(rawJson: String): Result<Int> = withContext(Dispatchers.IO) {
        ProviderManifestParser.parseAndValidate(rawJson).map { entries ->
            persistManifestEntries(entries)
            entries.size
        }
    }

    private suspend fun persistManifestEntries(entries: List<ProviderManifestEntry>) {
        val now = System.currentTimeMillis()
        val entities = entries.map { entry ->
            val existing = dao.getProvider(entry.value)
            ProviderEntity(
                value = entry.value,
                displayName = entry.displayName,
                version = entry.version,
                icon = entry.icon,
                type = entry.type,
                disabled = entry.disabled,
                isActive = existing?.isActive ?: false,
                updatedAt = now
            )
        }
        dao.upsertProviders(entities)
    }

    suspend fun searchRemoteCatalog(query: String, page: Int = 1): Result<RemoteCatalogPage> =
        withContext(Dispatchers.IO) {
            val result = streamApiService.searchCatalog(query, page)
            result.onSuccess { remotePage ->
                if (remotePage.titles.isNotEmpty()) {
                    searchDiscoveredTitles.update { existing ->
                        existing + remotePage.titles.associateBy { it.id }
                    }
                }
            }
            result
        }

    suspend fun loadMoreCatalogPage(page: Int): Result<RemoteCatalogPage> = withContext(Dispatchers.IO) {
        if (!_catalogHasMorePages.value) {
            return@withContext Result.success(RemoteCatalogPage(emptyList(), false))
        }
        val baseUrl = settingsStore?.settings?.first()?.baseApiUrl
            ?: StreamApiService.DEFAULT_BASE_API_URL
        streamApiService.fetchRealCatalog(baseUrl, page).map { remotePage ->
            if (remotePage.titles.isNotEmpty()) {
                val updateTs = System.currentTimeMillis()
                dao.upsertCatalog(remotePage.titles.map { it.toEntity(updateTs) })
            }
            _catalogHasMorePages.value = remotePage.hasMore
            remotePage
        }
    }

    suspend fun resolvePlaybackStreams(
        title: MediaTitle,
        baseUrl: String,
        onProviderAttempt: (String) -> Unit = {}
    ): Result<List<ResolvedProviderStream>> = withContext(Dispatchers.IO) {
        val externalIds = streamApiService.resolveProviderExternalIds(title)
        val imdbId = externalIds.imdbId?.takeIf { it.matches(Regex("tt\\d+")) }
        if (imdbId != null && imdbId != title.imdbId) {
            dao.updateCatalogImdbId(title.id, imdbId)
            searchDiscoveredTitles.update { discovered ->
                if (title.id in discovered) {
                    discovered + (title.id to title.copy(imdbId = imdbId))
                } else {
                    discovered
                }
            }
        }
        val configuredProviders = dao.getAllProvidersOnce()
            .filterNot { it.disabled }
            .sortedByDescending { it.isActive }
            .map { it.value to it.displayName }
            .ifEmpty { listOf(DEFAULT_PROVIDER_ID to DEFAULT_PROVIDER_NAME) }
        val providerLinks = listOf(title.id, externalIds.imdbId, externalIds.tmdbId)
            .filterNotNull()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val resolvedStreams = mutableListOf<ResolvedProviderStream>()
        var lastFailure: Throwable? = null

        for ((providerId, providerName) in configuredProviders) {
            for (providerLink in providerLinks) {
                val idType = when {
                    providerLink.equals(externalIds.imdbId, ignoreCase = true) -> "IMDb"
                    providerLink == externalIds.tmdbId -> "TMDB"
                    else -> null
                }
                onProviderAttempt(
                    if (idType == null) providerName else "$providerName ($idType ID)"
                )
                val streamsResult = try {
                    withTimeout(PROVIDER_RESOLUTION_TIMEOUT_MS) {
                        streamApiService.fetchProviderStreams(
                            providerId = providerId,
                            link = providerLink,
                            contentType = title.contentType,
                            baseUrl = baseUrl,
                            externalIds = externalIds
                        )
                    }
                } catch (timeout: TimeoutCancellationException) {
                    lastFailure = timeout
                    Log.w(TAG, "Provider $providerName timed out while resolving ${title.id}.", timeout)
                    continue
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    lastFailure = error
                    Log.w(TAG, "Provider $providerName failed while resolving ${title.id}.", error)
                    continue
                }

                val streamFailure = streamsResult.exceptionOrNull()
                if (streamFailure != null) {
                    if (streamFailure is CancellationException) throw streamFailure
                    lastFailure = streamFailure
                    Log.w(TAG, "Provider $providerName returned a resolution error.", streamFailure)
                    continue
                }

                val playableStreams = selectPlayableProviderStreams(streamsResult.getOrNull().orEmpty())
                if (playableStreams.isEmpty()) {
                    Log.w(TAG, "Provider $providerName returned no supported stream for ${title.id}.")
                    continue
                }
                resolvedStreams += playableStreams.map { stream ->
                    ResolvedProviderStream(providerId, providerName, stream)
                }
                break
            }
        }

        if (resolvedStreams.isNotEmpty()) {
            Result.success(resolvedStreams)
        } else {
            Result.failure(
                IllegalStateException(
                    "Stream tidak tersedia untuk provider ini.",
                    lastFailure
                )
            )
        }
    }

    suspend fun ensureTitleDetailsLoaded(titleId: String) = withContext(Dispatchers.IO) {
        if (!titleId.startsWith("tt", ignoreCase = true)) return@withContext
        val cachedEntity = dao.getTitleById(titleId)
        val current = cachedEntity?.toDomain() ?: searchDiscoveredTitles.value[titleId]
        val needsEnrichment = current == null ||
            current.cast.firstOrNull() == "Featured Cast" ||
            current.director == "Cinema Release" ||
            current.director == "Series Ensemble"
        if (!needsEnrichment) return@withContext
        if (connectivityObserver.refreshStatus() == NetworkStatus.OFFLINE) return@withContext

        val typeGuess = current?.contentType ?: ContentType.MOVIE
        streamApiService.fetchTitleDetails(titleId, typeGuess).onSuccess { enriched ->
            val merged = if (current != null) {
                enriched.copy(
                    isFeaturedHero = current.isFeaturedHero,
                    posterUrl = enriched.posterUrl ?: current.posterUrl,
                    backdropUrl = enriched.backdropUrl ?: current.backdropUrl,
                    streamSource = current.streamSource
                )
            } else {
                enriched
            }
            searchDiscoveredTitles.update { it + (merged.id to merged) }
            if (cachedEntity != null) {
                dao.upsertCatalog(listOf(merged.toEntity(System.currentTimeMillis())))
            }
        }
    }

    suspend fun getTitleById(titleId: String): MediaTitle? = withContext(Dispatchers.IO) {
        dao.getTitleById(titleId)?.toDomain()
            ?: searchDiscoveredTitles.value[titleId]
            ?: VerifiedCinemaCatalog.titles.firstOrNull { it.id == titleId }
    }

    fun observeTitleById(titleId: String): Flow<MediaTitle?> {
        return combine(
            dao.observeTitleById(titleId),
            searchDiscoveredTitles
        ) { entity, discovered ->
            entity?.toDomain()
                ?: discovered[titleId]
                ?: VerifiedCinemaCatalog.titles.firstOrNull { it.id == titleId }
        }
    }

    fun observeIsInWatchlist(titleId: String): Flow<Boolean> = dao.observeIsInWatchlist(titleId)

    fun observeProgress(titleId: String): Flow<PlaybackProgress?> =
        dao.observeProgress(titleId).map { it?.toDomain() }

    suspend fun getSavedProgress(titleId: String): PlaybackProgress? = withContext(Dispatchers.IO) {
        dao.getProgress(titleId)?.toDomain()
    }

    suspend fun toggleWatchlist(titleId: String) = withContext(Dispatchers.IO) {
        val isOffline = connectivityObserver.refreshStatus() == NetworkStatus.OFFLINE
        val currentlyInWatchlist = dao.isInWatchlist(titleId)
        val now = System.currentTimeMillis()

        if (currentlyInWatchlist) {
            dao.removeFromWatchlist(titleId)
            if (isOffline) {
                dao.enqueueOfflineAction(
                    OfflineQueueEntity(
                        actionType = "WATCHLIST_REMOVE",
                        titleId = titleId,
                        payload = """{"titleId":"$titleId","action":"remove"}""",
                        createdAt = now
                    )
                )
            }
        } else {
            persistDiscoveredTitleIfNeeded(titleId, now)
            dao.addToWatchlist(
                WatchlistEntity(
                    titleId = titleId,
                    addedAt = now,
                    pendingSync = isOffline
                )
            )
            if (isOffline) {
                dao.enqueueOfflineAction(
                    OfflineQueueEntity(
                        actionType = "WATCHLIST_ADD",
                        titleId = titleId,
                        payload = """{"titleId":"$titleId","action":"add"}""",
                        createdAt = now
                    )
                )
            }
        }
    }

    suspend fun savePlaybackProgress(
        titleId: String,
        positionMs: Long,
        durationMs: Long
    ) = withContext(Dispatchers.IO) {
        if (titleId.isBlank() || durationMs <= 0L) return@withContext
        val clampedPosition = positionMs.coerceIn(0L, durationMs)
        val isOffline = connectivityObserver.refreshStatus() == NetworkStatus.OFFLINE
        val now = System.currentTimeMillis()

        persistDiscoveredTitleIfNeeded(titleId, now)
        dao.upsertProgress(
            PlaybackProgressEntity(
                titleId = titleId,
                positionMs = clampedPosition,
                durationMs = durationMs,
                updatedAt = now,
                pendingSync = isOffline
            )
        )
    }

    private suspend fun persistDiscoveredTitleIfNeeded(titleId: String, timestamp: Long) {
        if (dao.getTitleById(titleId) == null) {
            searchDiscoveredTitles.value[titleId]?.let { discovered ->
                dao.upsertCatalog(listOf(discovered.toEntity(timestamp)))
            }
        }
    }

    suspend fun clearPlaybackProgress(titleId: String) = withContext(Dispatchers.IO) {
        dao.clearProgress(titleId)
    }

    suspend fun flushOfflineQueue() = withContext(Dispatchers.IO) {
        if (connectivityObserver.refreshStatus() != NetworkStatus.ONLINE) return@withContext
        val queued = dao.getOfflineQueue()
        if (queued.isNotEmpty()) {
            dao.markAllWatchlistSynced()
            dao.markAllProgressSynced()
            dao.clearOfflineQueue()
        }
    }

    fun isMeteredConnection(): Boolean = connectivityObserver.isMeteredConnection()

    suspend fun clearWatchlist() = withContext(Dispatchers.IO) {
        dao.clearAllWatchlist()
    }

    suspend fun clearPlaybackHistory() = withContext(Dispatchers.IO) {
        dao.clearAllProgress()
    }

    suspend fun resetCatalogCache(): Result<CatalogLoadSource> = withContext(Dispatchers.IO) {
        dao.clearAllCatalog()
        initializeAndRefreshCatalog()
    }

    suspend fun exportBackupJson(settings: UserSettings): String = withContext(Dispatchers.IO) {
        val watchlist = dao.getAllWatchlistOnce().map { it.titleId }
        val progress = dao.getAllProgressOnce().map {
            BackupProgressDto(
                titleId = it.titleId,
                positionMs = it.positionMs,
                durationMs = it.durationMs,
                updatedAt = it.updatedAt
            )
        }
        val providersSnapshot = dao.getAllProvidersOnce().map {
            BackupProviderDto(
                value = it.value,
                displayName = it.displayName,
                version = it.version,
                type = it.type,
                disabled = it.disabled,
                isActive = it.isActive
            )
        }
        val payload = XztBackupPayload(
            exportedAt = System.currentTimeMillis(),
            watchlistTitleIds = watchlist,
            playbackProgress = progress,
            providers = providersSnapshot,
            settings = BackupSettingsDto(
                languageCode = settings.language.code,
                themeAccent = settings.themeAccent.name,
                pureOledBlack = settings.pureOledBlack,
                defaultQuality = settings.defaultQuality.name,
                subtitlesDefaultOn = settings.subtitlesDefaultOn,
                autoResumeEnabled = settings.autoResumeEnabled,
                wifiOnlyStreaming = settings.wifiOnlyStreaming
            )
        )
        XztBackupSerializer.encode(payload)
    }

    suspend fun restoreBackupJson(
        rawJson: String,
        settingsStore: UserSettingsStore
    ): Result<XztBackupPayload> = withContext(Dispatchers.IO) {
        XztBackupSerializer.decodeAndValidate(rawJson).map { payload ->
            val now = System.currentTimeMillis()
            if (payload.watchlistTitleIds.isNotEmpty()) {
                val watchlistEntities = payload.watchlistTitleIds
                    .distinct()
                    .map { titleId -> WatchlistEntity(titleId = titleId, addedAt = now, pendingSync = false) }
                dao.clearAllWatchlist()
                dao.insertAllWatchlist(watchlistEntities)
            }
            if (payload.playbackProgress.isNotEmpty()) {
                val progressEntities = payload.playbackProgress
                    .filter { it.titleId.isNotBlank() && it.durationMs > 0L }
                    .map { p ->
                        PlaybackProgressEntity(
                            titleId = p.titleId,
                            positionMs = p.positionMs.coerceIn(0L, p.durationMs),
                            durationMs = p.durationMs,
                            updatedAt = p.updatedAt,
                            pendingSync = false
                        )
                    }
                dao.clearAllProgress()
                dao.insertAllProgress(progressEntities)
            }
            if (payload.providers.isNotEmpty()) {
                val restoredProviders = payload.providers
                    .filter { it.value.isNotBlank() && it.displayName.isNotBlank() }
                    .map { p ->
                        ProviderEntity(
                            value = p.value,
                            displayName = p.displayName,
                            version = p.version,
                            icon = "",
                            type = p.type,
                            disabled = p.disabled,
                            isActive = p.isActive,
                            updatedAt = now
                        )
                    }
                if (restoredProviders.isNotEmpty()) {
                    dao.upsertProviders(restoredProviders)
                }
            }
            payload.settings?.let { s ->
                settingsStore.restoreFromSettings(
                    languageCode = s.languageCode,
                    themeAccentName = s.themeAccent,
                    pureOledBlack = s.pureOledBlack,
                    defaultQualityName = s.defaultQuality,
                    subtitlesDefaultOn = s.subtitlesDefaultOn,
                    autoResumeEnabled = s.autoResumeEnabled,
                    wifiOnlyStreaming = s.wifiOnlyStreaming
                )
            }
            payload
        }
    }

    fun filterCatalog(
        titles: List<MediaTitle>,
        filter: SearchFilterState
    ): List<MediaTitle> {
        val normalizedQuery = filter.query.trim().lowercase()
        return titles.filter { item ->
            val matchesQuery = if (normalizedQuery.isEmpty()) {
                true
            } else {
                item.title.lowercase().contains(normalizedQuery) ||
                    item.synopsis.lowercase().contains(normalizedQuery) ||
                    item.director.lowercase().contains(normalizedQuery) ||
                    item.genres.any { it.lowercase().contains(normalizedQuery) } ||
                    item.cast.any { it.lowercase().contains(normalizedQuery) }
            }

            val matchesGenre = filter.selectedGenre == null ||
                item.genres.any { it.equals(filter.selectedGenre, ignoreCase = true) }

            val matchesType = filter.selectedContentType == null ||
                item.contentType == filter.selectedContentType

            val matchesYear = when (filter.selectedYearBand) {
                YearFilterBand.ALL -> true
                YearFilterBand.YEAR_2025 -> item.releaseYear == 2025
                YearFilterBand.YEAR_2024 -> item.releaseYear == 2024
                YearFilterBand.RANGE_2020_2023 -> item.releaseYear in 2020..2023
                YearFilterBand.CLASSIC -> item.releaseYear < 2020
            }

            matchesQuery && matchesGenre && matchesType && matchesYear
        }
    }

    companion object {
        const val DEFAULT_PROVIDER_ID = "xzt_main"
        private const val DEFAULT_PROVIDER_NAME = "XZTstream Main"
        private const val PROVIDER_RESOLUTION_TIMEOUT_MS = 8_000L
        private const val TAG = "XztCatalogRepository"
        val AVAILABLE_GENRES = listOf(
            "Action",
            "Adventure",
            "Comedy",
            "Crime",
            "Drama",
            "Horror",
            "Sci-Fi",
            "Thriller",
            "Animation"
        )
    }
}
