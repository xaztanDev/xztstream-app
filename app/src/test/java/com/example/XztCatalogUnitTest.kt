package com.example

import com.example.data.backup.BackupProgressDto
import com.example.data.backup.BackupSettingsDto
import com.example.data.backup.XztBackupPayload
import com.example.data.backup.XztBackupSerializer
import com.example.data.catalog.VerifiedCinemaCatalog
import com.example.data.local.toDomain
import com.example.data.local.toEntity
import com.example.data.remote.CatalogSchemaValidator
import com.example.data.remote.RemoteCatalogEnvelope
import com.example.data.remote.RemoteTitleDto
import com.example.data.remote.StreamApiService
import com.example.domain.model.ContentType
import com.example.domain.model.PlaybackProgress
import com.example.domain.model.SearchFilterState
import com.example.domain.model.YearFilterBand
import com.example.provider.BuiltInProviders
import com.example.provider.ProviderIntegrationTester
import com.example.provider.ProviderManifestParser
import com.example.provider.ProviderPost
import com.example.provider.ProviderSchemaValidator
import com.example.provider.ProviderStream
import com.example.provider.ProviderSubtitle
import com.example.provider.ProviderExternalIds
import com.example.provider.normalizedLanguage
import com.example.provider.selectPlayableProviderStreams
import com.example.provider.selectHlsProviderStream
import com.example.provider.SchemaValidationResult
import com.example.ui.components.formatDurationMs
import com.example.ui.viewmodel.mergeSearchCatalog
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XztCatalogUnitTest {

    @Test
    fun schemaValidator_rejectsMalformedItemsAndAcceptsValidItems() {
        val invalidUrlDto = RemoteTitleDto(
            id = "bad-1",
            title = "Bad Stream",
            synopsis = "Valid length synopsis for validation",
            releaseYear = 2025,
            runtimeMinutes = 90,
            streamUrl = "ftp://invalid-scheme/video.mp4"
        )
        assertNull(CatalogSchemaValidator.validateSingleDto(invalidUrlDto))

        val validDto = RemoteTitleDto(
            id = "good-1",
            title = "Obsidian Signal",
            synopsis = "A crisp valid cinema synopsis for validation.",
            releaseYear = 2025,
            runtimeMinutes = 102,
            rating = 8.8,
            contentType = "MOVIE",
            genres = listOf("Sci-Fi", "Thriller"),
            streamUrl = "https://example.com/stream.m3u8",
            imdbId = "tt33764258"
        )
        val result = CatalogSchemaValidator.validateAndMap(
            RemoteCatalogEnvelope(version = "0.0.0.0", items = listOf(invalidUrlDto, validDto))
        )
        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrThrow().size)
        assertEquals("Obsidian Signal", result.getOrThrow().first().title)
        assertEquals("tt33764258", result.getOrThrow().first().imdbId)
    }

    @Test
    fun catalogEntity_roundTripsImdbId() {
        val title = VerifiedCinemaCatalog.titles.first().copy(imdbId = "tt33764258")

        val restored = title.toEntity(cachedAt = 123L).toDomain()

        assertEquals("tt33764258", restored.imdbId)
    }

    @Test
    fun catalogFilter_combinesQueryGenreTypeAndYearDeterministically() {
        val titles = VerifiedCinemaCatalog.titles
        val filter = SearchFilterState(
            query = "Tears",
            selectedGenre = "Sci-Fi",
            selectedYearBand = YearFilterBand.YEAR_2025,
            selectedContentType = ContentType.MOVIE
        )
        val normalizedQuery = filter.query.trim().lowercase()
        val matched = titles.filter { item ->
            item.title.lowercase().contains(normalizedQuery) &&
                item.genres.any { it.equals(filter.selectedGenre, ignoreCase = true) } &&
                item.releaseYear == 2025 &&
                item.contentType == ContentType.MOVIE
        }
        assertEquals(1, matched.size)
        assertEquals("xzt-tears-of-steel", matched.first().id)
    }

    @Test
    fun searchCatalog_mergeKeepsLocalResultsAndPrefersRemoteDuplicates() {
        val localTitles = VerifiedCinemaCatalog.titles.take(2)
        val remoteDuplicate = localTitles.first().copy(title = "Updated Remote Title")

        val merged = mergeSearchCatalog(
            remoteResults = listOf(remoteDuplicate),
            localCatalog = localTitles
        )

        assertEquals(2, merged.size)
        assertEquals("Updated Remote Title", merged.first().title)
        assertEquals(localTitles[1].id, merged[1].id)
    }

    @Test
    fun playbackProgress_formatsDurationAndCalculatesRemainingMinutes() {
        val progress = PlaybackProgress(
            titleId = "xzt-tears-of-steel",
            positionMs = 150_000L,
            durationMs = 600_000L,
            updatedAt = 1000L
        )
        assertEquals(0.25f, progress.progressFraction, 0.001f)
        assertEquals(8, progress.remainingMinutes)
        assertEquals("02:30", formatDurationMs(progress.positionMs))
        assertEquals("1:05:00", formatDurationMs(3_900_000L))
    }

    @Test
    fun manifestParser_validatesProviderManifestJsonAndRejectsUnsafeIds() {
        val json = """
            [
              {
                "display_name": "Open Archive",
                "value": "open_archive",
                "version": "1.2",
                "icon": "",
                "type": "global",
                "disabled": false
              },
              {
                "display_name": "Invalid Space Id",
                "value": "bad id!",
                "version": "1.0",
                "icon": "",
                "type": "global",
                "disabled": true
              }
            ]
        """.trimIndent()

        val result = ProviderManifestParser.parseAndValidate(json)
        assertTrue(result.isSuccess)
        val entries = result.getOrThrow()
        assertEquals(1, entries.size)
        assertEquals("open_archive", entries.first().value)
        assertFalse(entries.first().disabled)
    }

    @Test
    fun builtInProviders_implementCatalogPostsMetaAndStreams() = runBlocking {
        val primary = BuiltInProviders.byId("xzt_main")!!
        assertEquals("XZTstream Main", primary.manifest.displayName)
        assertTrue(primary.getCatalog().isNotEmpty())
        val posts = primary.getPosts("/category/trending", page = 1)
        assertTrue(posts.isNotEmpty())
        val meta = primary.getMeta(posts.first().link)
        assertEquals("Tears of Steel", meta?.title)
        val streams = primary.getStream(posts.first().link, "movie")
        assertTrue(streams.isNotEmpty())
    }

    @Test
    fun backupSerializer_roundTripsValidPayloadAndRejectsForeignJson() {
        val payload = XztBackupPayload(
            exportedAt = 123456789L,
            watchlistTitleIds = listOf("xzt-tears-of-steel"),
            playbackProgress = listOf(
                BackupProgressDto("xzt-tears-of-steel", 42_000L, 120_000L, 123456789L)
            ),
            settings = BackupSettingsDto(
                languageCode = "id",
                themeAccent = "COBALT",
                pureOledBlack = true,
                defaultQuality = "HD_1080",
                subtitlesDefaultOn = true,
                autoResumeEnabled = true,
                wifiOnlyStreaming = false
            )
        )
        val json = XztBackupSerializer.encode(payload)
        val decoded = XztBackupSerializer.decodeAndValidate(json)
        assertTrue(decoded.isSuccess)
        assertEquals("COBALT", decoded.getOrThrow().settings?.themeAccent)
        assertEquals(listOf("xzt-tears-of-steel"), decoded.getOrThrow().watchlistTitleIds)

        val invalid = XztBackupSerializer.decodeAndValidate("""{"app":"OtherApp"}""")
        assertTrue(invalid.isFailure)
    }

    @Test
    fun providerIntegrationTester_validatesAllBuiltInProvidersEndToEnd() = runBlocking {
        val invalidPost = ProviderSchemaValidator.validatePosts(
            listOf(ProviderPost(title = "", link = "", image = "ftp://bad-image"))
        )
        assertTrue(invalidPost is SchemaValidationResult.Invalid)

        val invalidStream = ProviderSchemaValidator.validateStreams(
            listOf(ProviderStream(server = "CDN", link = "not-a-url", type = "mp4", quality = "1080p"))
        )
        assertTrue(invalidStream is SchemaValidationResult.Invalid)

        val suiteReport = ProviderIntegrationTester().testAllProviders()
        assertEquals(3, suiteReport.reports.size)
        assertEquals(3, suiteReport.passedProviders)
        assertEquals(0, suiteReport.failedProviders)
        assertTrue(suiteReport.reports.all { it.isOverallPassed })
    }

    @Test
    fun providerStreamSelection_requiresHttpHlsAndAcceptsQueryParameters() {
        val hls = ProviderStream(
            server = "Primary",
            link = "https://cdn.example/video.m3u8?token=abc",
            type = "m3u8",
            quality = "1080p"
        )
        val mp4 = ProviderStream(
            server = "Backup",
            link = "https://cdn.example/video.mp4",
            type = "mp4",
            quality = "1080p"
        )
        val unsafe = ProviderStream(
            server = "Invalid",
            link = "file:///video.m3u8",
            type = "m3u8",
            quality = "Auto"
        )

        assertEquals(hls, selectHlsProviderStream(listOf(mp4, unsafe, hls)))
        assertNull(selectHlsProviderStream(listOf(mp4, unsafe)))
    }

    @Test
    fun providerStreamSelection_acceptsHlsAndMp4AndPrefersHls() {
        val mp4 = ProviderStream(
            server = "MP4",
            link = "https://cdn.example/video.mp4?token=abc",
            type = "mp4"
        )
        val hls = ProviderStream(
            server = "HLS",
            link = "https://cdn.example/video.m3u8?token=abc",
            type = "m3u8"
        )
        val unsupported = ProviderStream(
            server = "Page",
            link = "https://cdn.example/watch",
            type = "html"
        )

        assertEquals(listOf(hls, mp4), selectPlayableProviderStreams(listOf(mp4, unsupported, hls)))
    }

    @Test
    fun providerExternalIds_extractsKnownImdbAndTmdbIds() {
        assertEquals(
            ProviderExternalIds(imdbId = "tt33764258"),
            ProviderExternalIds.fromTitleId("tt33764258")
        )
        assertEquals(
            ProviderExternalIds(tmdbId = "12345"),
            ProviderExternalIds.fromTitleId("12345")
        )
        assertEquals(ProviderExternalIds(), ProviderExternalIds.fromTitleId("xzt-title-id"))
    }

    @Test
    fun providerSubtitleLanguage_normalizesIndonesianNamesAndCodes() {
        assertEquals(
            "id",
            ProviderSubtitle(language = "In", title = "Indonesian").normalizedLanguage()
        )
        assertEquals(
            "id",
            ProviderSubtitle(language = "ind").normalizedLanguage()
        )
    }

    @Test
    fun streamApiService_defaultsToVercelBackendAndParsesHealthAndManifest() {
        assertEquals(
            "https://backend-for-xztstream3.vercel.app",
            StreamApiService.DEFAULT_BASE_API_URL
        )
        assertEquals(
            "https://backend-for-xztstream3.vercel.app",
            StreamApiService.normalizeBaseUrl("https://backend-for-xztstream3.vercel.app/")
        )
        assertEquals(
            "https://backend-for-xztstream3.vercel.app",
            StreamApiService.normalizeBaseUrl("   ")
        )

        val apiService = StreamApiService()
        assertEquals(
            "https://cinemeta-catalogs.strem.io/top/catalog/movie/top/skip=20.json",
            apiService.paginatedCatalogUrl(
                "https://cinemeta-catalogs.strem.io/top/catalog/movie/top.json",
                page = 2
            )
        )
        assertEquals(
            "https://v3-cinemeta.strem.io/catalog/movie/top/search=Arrival/skip=40.json",
            apiService.paginatedCatalogUrl(
                "https://v3-cinemeta.strem.io/catalog/movie/top/search=Arrival.json",
                page = 3
            )
        )
        val healthOk = apiService.parseHealthJson(
            """{"status":"healthy","timestamp":"2026-11-26T06:44:03.000Z"}"""
        )
        assertTrue(healthOk.isSuccess)
        assertEquals("healthy", healthOk.getOrThrow().status)

        val healthBad = apiService.parseHealthJson("""{"timestamp":"2026-11-26"}""")
        assertTrue(healthBad.isFailure)

        val manifestOk = apiService.parseManifestJson(
            """
            [
              {
                "display_name": "ValoraFilm",
                "value": "valorafilm",
                "version": "2.27",
                "icon": "",
                "type": "global",
                "disabled": false
              }
            ]
            """.trimIndent()
        )
        assertTrue(manifestOk.isSuccess)
        assertEquals(1, manifestOk.getOrThrow().size)
        assertEquals("valorafilm", manifestOk.getOrThrow().first().value)
    }

    @Test
    fun streamApiService_rejectsRawImdbIdsAndHtmlAsCatalogJson() {
        val apiService = StreamApiService()

        assertTrue(apiService.parseCinemetaCatalogJson("tt33764258").isFailure)
        assertTrue(apiService.parseCinemetaCatalogJson("<html>provider error</html>").isFailure)
        assertTrue(apiService.parseCinemetaMetaJson("tt33764258").isFailure)
    }
}
