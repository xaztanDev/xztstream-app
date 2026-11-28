package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.domain.model.ArtworkKey
import com.example.domain.model.ContentType
import com.example.domain.model.MediaTitle
import com.example.domain.model.ShelfCategory
import com.example.domain.model.StreamSource
import com.example.provider.ProviderStream
import com.example.provider.ProviderExternalIds
import com.example.provider.ProviderManifestEntry
import com.example.provider.ProviderManifestParser
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.JsonReader
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import retrofit2.http.Url
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import okio.Buffer

@JsonClass(generateAdapter = true)
data class StreamApiHealthResponse(
    @Json(name = "status") val status: String = "",
    @Json(name = "timestamp") val timestamp: String? = null
)

@JsonClass(generateAdapter = true)
data class CinemetaCatalogResponse(
    @Json(name = "metas") val metas: List<CinemetaMetaDto>? = null
)

@JsonClass(generateAdapter = true)
data class CinemetaMetaEnvelope(
    @Json(name = "meta") val meta: CinemetaMetaDto? = null
)

@JsonClass(generateAdapter = true)
data class CinemetaMetaDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "imdb_id") val imdbId: String? = null,
    @Json(name = "type") val type: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "poster") val poster: String? = null,
    @Json(name = "background") val background: String? = null,
    @Json(name = "description") val description: String? = null,
    @Json(name = "releaseInfo") val releaseInfo: String? = null,
    @Json(name = "year") val year: String? = null,
    @Json(name = "runtime") val runtime: String? = null,
    @Json(name = "imdbRating") val imdbRating: String? = null,
    @Json(name = "genres") val genres: List<String>? = null,
    @Json(name = "genre") val genre: List<String>? = null,
    @Json(name = "cast") val cast: List<String>? = null,
    @Json(name = "director") val director: List<String>? = null
)

@JsonClass(generateAdapter = true)
data class TmdbFindResponse(
    @Json(name = "movie_results") val movieResults: List<TmdbFindResult>? = null,
    @Json(name = "tv_results") val tvResults: List<TmdbFindResult>? = null
)

@JsonClass(generateAdapter = true)
data class TmdbFindResult(
    @Json(name = "id") val id: Long? = null
)

@JsonClass(generateAdapter = true)
data class TmdbExternalIdsResponse(
    @Json(name = "imdb_id") val imdbId: String? = null
)

data class RemoteCatalogPage(
    val titles: List<MediaTitle>,
    val hasMore: Boolean
)

private data class CinemetaFeedPage(
    val titles: List<MediaTitle>,
    val hasMore: Boolean
)

interface StreamBackendApi {
    @GET("manifest.json")
    suspend fun getDefaultManifest(): Response<ResponseBody>

    @GET("health")
    suspend fun getDefaultHealth(): Response<ResponseBody>

    @GET
    suspend fun getRaw(@Url endpointUrl: String): Response<ResponseBody>

    @GET
    suspend fun findTmdbByExternalId(
        @Url endpointUrl: String,
        @Header("Authorization") authorization: String,
        @Query("external_source") externalSource: String
    ): Response<ResponseBody>

    @GET
    suspend fun getTmdbExternalIds(
        @Url endpointUrl: String,
        @Header("Authorization") authorization: String
    ): Response<ResponseBody>
}

class StreamApiService(
    private val defaultBaseUrl: String = DEFAULT_BASE_API_URL,
    private val applicationContext: Context? = null,
    private val tmdbAccessToken: String = BuildConfig.TMDB_ACCESS_TOKEN
) {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val healthAdapter = moshi.adapter(StreamApiHealthResponse::class.java)
    private val cinemetaCatalogAdapter = moshi.adapter(CinemetaCatalogResponse::class.java)
    private val cinemetaMetaAdapter = moshi.adapter(CinemetaMetaEnvelope::class.java)
    private val tmdbFindAdapter = moshi.adapter(TmdbFindResponse::class.java)
    private val tmdbExternalIdsAdapter = moshi.adapter(TmdbExternalIdsResponse::class.java)
    private val providerStreamsAdapter = moshi.adapter<List<ProviderStream>>(
        Types.newParameterizedType(List::class.java, ProviderStream::class.java)
    )

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .addInterceptor(
            HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }
        )
        .build()

    private val retrofit: Retrofit = Retrofit.Builder()
        .baseUrl(ensureTrailingSlash(normalizeBaseUrl(defaultBaseUrl)))
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()

    private val api: StreamBackendApi = retrofit.create(StreamBackendApi::class.java)

    suspend fun checkHealth(baseUrl: String = defaultBaseUrl): Result<StreamApiHealthResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val normalized = normalizeBaseUrl(baseUrl)
                val endpoint = "$normalized/health"
                withTimeout(8_000L) {
                    val response = if (normalized == normalizeBaseUrl(defaultBaseUrl)) {
                        api.getDefaultHealth()
                    } else {
                        api.getRaw(endpoint)
                    }
                    if (!response.isSuccessful) {
                        throw IllegalStateException("Health check HTTP ${response.code()}")
                    }
                    val rawBody = response.body()?.string().orEmpty()
                    parseHealthJson(rawBody).getOrThrow()
                }
            }
        }

    suspend fun fetchManifest(baseUrl: String = defaultBaseUrl): Result<List<ProviderManifestEntry>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val normalized = normalizeBaseUrl(baseUrl)
                val endpoint = "$normalized/manifest.json"
                withTimeout(10_000L) {
                    val response = if (normalized == normalizeBaseUrl(defaultBaseUrl)) {
                        api.getDefaultManifest()
                    } else {
                        api.getRaw(endpoint)
                    }
                    if (!response.isSuccessful) {
                        throw IllegalStateException("Manifest HTTP ${response.code()}")
                    }
                    val rawBody = response.body()?.string().orEmpty()
                    parseManifestJson(rawBody).getOrThrow()
                }
            }
        }

    suspend fun fetchRealCatalog(
        baseUrl: String = defaultBaseUrl,
        page: Int = 1
    ): Result<RemoteCatalogPage> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(page >= 1) { "Catalog page must be at least 1." }
                withTimeout(14_000L) {
                    coroutineScope {
                        val normalized = normalizeBaseUrl(baseUrl)
                        val customCatalogDeferred = async {
                            if (page == 1) fetchCustomCatalog(normalized) else emptyList()
                        }
                        val trendingMoviesDeferred = async {
                            fetchCinemetaFeed(
                                url = CINEMETA_TOP_MOVIES,
                                defaultType = ContentType.MOVIE,
                                defaultShelf = ShelfCategory.TRENDING,
                                page = page
                            )
                        }
                        val popularSeriesDeferred = async {
                            fetchCinemetaFeed(
                                url = CINEMETA_TOP_SERIES,
                                defaultType = ContentType.SERIES,
                                defaultShelf = ShelfCategory.POPULAR,
                                page = page
                            )
                        }
                        val topRatedMoviesDeferred = async {
                            fetchCinemetaFeed(
                                url = CINEMETA_FEATURED_MOVIES,
                                defaultType = ContentType.MOVIE,
                                defaultShelf = ShelfCategory.DRAMA,
                                page = page
                            )
                        }

                        val trendingMovies = trendingMoviesDeferred.await()
                        val popularSeries = popularSeriesDeferred.await()
                        val topRatedMovies = topRatedMoviesDeferred.await()
                        val merged = (
                            customCatalogDeferred.await() +
                                trendingMovies.titles +
                                popularSeries.titles +
                                topRatedMovies.titles
                            ).distinctBy { it.id }

                        if (merged.isEmpty()) {
                            if (page == 1) {
                                throw IllegalStateException("No catalog titles returned from stream API")
                            }
                            return@coroutineScope RemoteCatalogPage(emptyList(), false)
                        }

                        val hasHero = merged.any { it.isFeaturedHero }
                        val titles = if (hasHero || page > 1) {
                            merged
                        } else {
                            merged.mapIndexed { idx, item ->
                                if (idx == 0) item.copy(isFeaturedHero = true) else item
                            }
                        }
                        RemoteCatalogPage(
                            titles = titles,
                            hasMore = trendingMovies.hasMore ||
                                popularSeries.hasMore ||
                                topRatedMovies.hasMore
                        )
                    }
                }
            }
        }

    suspend fun searchCatalog(query: String, page: Int = 1): Result<RemoteCatalogPage> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                return@withContext Result.success(RemoteCatalogPage(emptyList(), false))
            }
            runCatching {
                require(page >= 1) { "Search page must be at least 1." }
                val encoded = URLEncoder.encode(trimmed, Charsets.UTF_8.name()).replace("+", "%20")
                withTimeout(10_000L) {
                    coroutineScope {
                        val moviesDeferred = async {
                            fetchCinemetaFeed(
                                url = "$CINEMETA_V3_BASE/catalog/movie/top/search=$encoded.json",
                                defaultType = ContentType.MOVIE,
                                defaultShelf = ShelfCategory.TRENDING,
                                page = page
                            )
                        }
                        val seriesDeferred = async {
                            fetchCinemetaFeed(
                                url = "$CINEMETA_V3_BASE/catalog/series/top/search=$encoded.json",
                                defaultType = ContentType.SERIES,
                                defaultShelf = ShelfCategory.POPULAR,
                                page = page
                            )
                        }
                        val movies = moviesDeferred.await()
                        val series = seriesDeferred.await()
                        RemoteCatalogPage(
                            titles = (movies.titles + series.titles).distinctBy { it.id },
                            hasMore = movies.hasMore || series.hasMore
                        )
                    }
                }
            }
        }

    suspend fun fetchProviderStreams(
        providerId: String,
        link: String,
        contentType: ContentType,
        baseUrl: String = defaultBaseUrl,
        externalIds: ProviderExternalIds = ProviderExternalIds.fromTitleId(link)
    ): Result<List<ProviderStream>> = withContext(Dispatchers.IO) {
        try {
            require(providerId.matches(Regex("[A-Za-z0-9_-]+"))) {
                "Invalid provider ID."
            }
            val context = applicationContext
                ?: throw IllegalStateException("Provider stream execution requires an Android context.")
            val normalized = normalizeBaseUrl(baseUrl)
            Result.success(withTimeout(25_000L) {
                val response = api.getRaw("$normalized/dist/$providerId/stream.js")
                if (!response.isSuccessful) {
                    throw IllegalStateException("Provider stream script HTTP ${response.code()}")
                }
                val script = response.body()?.string()
                    ?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Provider stream script is empty.")
                if (script.length > MAX_PROVIDER_SCRIPT_LENGTH) {
                    throw IllegalStateException("Provider stream script exceeds the allowed size.")
                }
                val json = ProviderStreamScriptExecutor(context).execute(
                    script = script,
                    origin = normalized,
                    providerId = providerId,
                    link = link,
                    type = if (contentType == ContentType.SERIES) "series" else "movie",
                    tmdbId = externalIds.tmdbId,
                    imdbId = externalIds.imdbId
                )
                providerStreamsAdapter.fromJson(json)
                    ?: throw IllegalStateException("Provider returned malformed stream data.")
            })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure<List<ProviderStream>>(error)
        }
    }

    suspend fun resolveProviderExternalIds(title: MediaTitle): ProviderExternalIds =
        withContext(Dispatchers.IO) {
            val idsFromTitleId = ProviderExternalIds.fromTitleId(title.id)
            val knownImdbId = title.imdbId?.trim()?.takeIf { it.matches(Regex("tt\\d+")) }
            val knownIds = idsFromTitleId.copy(imdbId = knownImdbId ?: idsFromTitleId.imdbId)
            val token = tmdbAccessToken.trim()
            if (
                token.isEmpty() ||
                token.startsWith("YOUR_", ignoreCase = true) ||
                (knownIds.tmdbId == null && knownIds.imdbId == null)
            ) {
                return@withContext knownIds
            }

            var resolvedIds = knownIds
            try {
                withTimeout(TMDb_REQUEST_TIMEOUT_MS) {
                    val authorization = "Bearer $token"
                    val mediaPath = if (title.contentType == ContentType.SERIES) "tv" else "movie"
                    val tmdbId = knownIds.tmdbId ?: run {
                        val findResponse = api.findTmdbByExternalId(
                            endpointUrl = "$TMDB_API_BASE/find/${knownIds.imdbId}",
                            authorization = authorization,
                            externalSource = "imdb_id"
                        )
                        val findJson = readSuccessfulJson(findResponse, "TMDB ID lookup")
                        val findResult = tmdbFindAdapter.fromJson(findJson)
                            ?: throw IllegalArgumentException("Malformed TMDB find response.")
                        val result = if (mediaPath == "tv") {
                            findResult.tvResults?.firstOrNull() ?: findResult.movieResults?.firstOrNull()
                        } else {
                            findResult.movieResults?.firstOrNull() ?: findResult.tvResults?.firstOrNull()
                        }
                        result?.id?.toString()
                            ?: throw IllegalStateException("TMDB did not find an ID for ${title.id}.")
                    }
                    resolvedIds = resolvedIds.copy(tmdbId = tmdbId)

                    val idsResponse = api.getTmdbExternalIds(
                        endpointUrl = "$TMDB_API_BASE/$mediaPath/$tmdbId/external_ids",
                        authorization = authorization
                    )
                    val idsJson = readSuccessfulJson(idsResponse, "TMDB external IDs")
                    val externalIds = tmdbExternalIdsAdapter.fromJson(idsJson)
                        ?: throw IllegalArgumentException("Malformed TMDB external IDs response.")
                    resolvedIds = resolvedIds.copy(
                        imdbId = externalIds.imdbId
                            ?.takeIf { it.matches(Regex("tt\\d+")) }
                            ?: resolvedIds.imdbId
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "TMDB external ID lookup failed for ${title.id}; using known IDs.", error)
            }
            resolvedIds
        }

    suspend fun fetchTitleDetails(id: String, type: ContentType): Result<MediaTitle> =
        withContext(Dispatchers.IO) {
            runCatching {
                val typeSlug = if (type == ContentType.SERIES) "series" else "movie"
                val url = "$CINEMETA_V3_BASE/meta/$typeSlug/$id.json"
                withTimeout(8_000L) {
                    val response = api.getRaw(url)
                    if (!response.isSuccessful) {
                        throw IllegalStateException("Meta HTTP ${response.code()}")
                    }
                    val rawBody = response.body()?.string().orEmpty()
                    parseCinemetaMetaJson(rawBody, type).getOrThrow()
                }
            }
        }

    private suspend fun fetchCustomCatalog(baseUrl: String): List<MediaTitle> {
        return try {
            withTimeout(FEED_REQUEST_TIMEOUT_MS) {
                val response = api.getRaw("$baseUrl/catalog.json")
                if (!response.isSuccessful) {
                    throw IllegalStateException("Custom catalog HTTP ${response.code()}")
                }
                val rawBody = response.body()?.string().orEmpty()
                requireJsonObject(rawBody, "Custom catalog")
                val envelope = moshi.adapter(RemoteCatalogEnvelope::class.java).fromJson(rawBody)
                CatalogSchemaValidator.validateAndMap(envelope).getOrElse { throw it }
            }
        } catch (timeout: TimeoutCancellationException) {
            Log.w(TAG, "Custom catalog request timed out.", timeout)
            emptyList()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Custom catalog request failed.", error)
            emptyList()
        }
    }

    private suspend fun fetchCinemetaFeed(
        url: String,
        defaultType: ContentType,
        defaultShelf: ShelfCategory,
        page: Int
    ): CinemetaFeedPage {
        return try {
            withTimeout(FEED_REQUEST_TIMEOUT_MS) {
                val response = api.getRaw(paginatedCatalogUrl(url, page))
                if (!response.isSuccessful) {
                    throw IllegalStateException("Cinemeta catalog HTTP ${response.code()}")
                }
                val rawBody = response.body()?.string().orEmpty()
                val responseItemCount = countCinemetaCatalogItems(rawBody)
                val titles = parseCinemetaCatalogJson(rawBody, defaultType, defaultShelf).getOrThrow()
                CinemetaFeedPage(
                    titles = titles.take(FEED_PAGE_SIZE),
                    hasMore = responseItemCount >= FEED_PAGE_SIZE
                )
            }
        } catch (timeout: TimeoutCancellationException) {
            Log.w(TAG, "Cinemeta feed timed out: $url", timeout)
            CinemetaFeedPage(emptyList(), false)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Cinemeta feed failed: $url", error)
            CinemetaFeedPage(emptyList(), false)
        }
    }

    private fun countCinemetaCatalogItems(rawJson: String): Int {
        requireJsonObject(rawJson, "Cinemeta catalog")
        return cinemetaCatalogAdapter.fromJson(rawJson)?.metas?.size ?: 0
    }

    internal fun paginatedCatalogUrl(url: String, page: Int): String {
        require(page >= 1) { "Catalog page must be at least 1." }
        if (page == 1) return url
        val offset = (page - 1) * FEED_PAGE_SIZE
        return "${url.removeSuffix(".json")}/skip=$offset.json"
    }

    private fun requireJsonObject(rawJson: String, payloadName: String) {
        if (rawJson.isBlank()) {
            throw IllegalArgumentException("$payloadName response is empty.")
        }
        val reader = JsonReader.of(Buffer().writeUtf8(rawJson))
        if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
            throw IllegalArgumentException("$payloadName response is not a JSON object.")
        }
        reader.readJsonValue()
        if (reader.peek() != JsonReader.Token.END_DOCUMENT) {
            throw IllegalArgumentException("$payloadName response contains trailing data.")
        }
    }

    private fun readSuccessfulJson(
        response: Response<ResponseBody>,
        payloadName: String
    ): String {
        if (!response.isSuccessful) {
            throw IllegalStateException("$payloadName HTTP ${response.code()}")
        }
        val rawJson = response.body()?.string().orEmpty()
        requireJsonObject(rawJson, payloadName)
        return rawJson
    }

    fun parseHealthJson(rawJson: String): Result<StreamApiHealthResponse> {
        if (rawJson.isBlank()) {
            return Result.failure(IllegalArgumentException("Health response body is empty"))
        }
        return runCatching {
            val parsed = healthAdapter.fromJson(rawJson)
                ?: throw IllegalArgumentException("Malformed health JSON payload")
            if (parsed.status.isBlank()) {
                throw IllegalStateException("Health status field is missing")
            }
            parsed
        }
    }

    fun parseManifestJson(rawJson: String): Result<List<ProviderManifestEntry>> =
        ProviderManifestParser.parseAndValidate(rawJson)

    fun parseCinemetaCatalogJson(
        rawJson: String,
        defaultType: ContentType = ContentType.MOVIE,
        defaultShelf: ShelfCategory = ShelfCategory.TRENDING
    ): Result<List<MediaTitle>> {
        if (rawJson.isBlank()) {
            return Result.failure(IllegalArgumentException("Catalog JSON is empty"))
        }
        return runCatching {
            requireJsonObject(rawJson, "Cinemeta catalog")
            val parsed = cinemetaCatalogAdapter.fromJson(rawJson)
                ?: throw IllegalArgumentException("Malformed Cinemeta catalog JSON")
            val metas = parsed.metas.orEmpty()
            val mapped = metas.mapIndexedNotNull { index, dto ->
                mapCinemetaMetaToMediaTitle(dto, defaultType, defaultShelf, index)
            }
            if (mapped.isEmpty()) {
                throw IllegalStateException("No valid catalog items found")
            }
            mapped
        }
    }

    fun parseCinemetaMetaJson(
        rawJson: String,
        defaultType: ContentType = ContentType.MOVIE
    ): Result<MediaTitle> {
        if (rawJson.isBlank()) {
            return Result.failure(IllegalArgumentException("Meta JSON is empty"))
        }
        return runCatching {
            requireJsonObject(rawJson, "Cinemeta metadata")
            val envelope = cinemetaMetaAdapter.fromJson(rawJson)
            val dto = envelope?.meta ?: throw IllegalArgumentException("Malformed Cinemeta meta payload")
            mapCinemetaMetaToMediaTitle(dto, defaultType, ShelfCategory.TRENDING, 0)
                ?: throw IllegalStateException("Incomplete metadata entry")
        }
    }

    private fun mapCinemetaMetaToMediaTitle(
        dto: CinemetaMetaDto,
        defaultType: ContentType,
        defaultShelf: ShelfCategory,
        index: Int
    ): MediaTitle? {
        val rawId = dto.imdbId?.trim()?.takeIf { it.isNotEmpty() }
            ?: dto.id?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null
        val title = dto.name?.trim()?.takeIf { it.isNotEmpty() } ?: return null

        val contentType = when {
            dto.type.equals("series", ignoreCase = true) -> ContentType.SERIES
            dto.type.equals("movie", ignoreCase = true) -> ContentType.MOVIE
            else -> defaultType
        }

        val normalizedGenres = (dto.genres ?: dto.genre).orEmpty()
            .map { raw ->
                when (raw.trim().lowercase()) {
                    "science fiction", "sci-fi & fantasy" -> "Sci-Fi"
                    else -> raw.trim()
                }
            }
            .filter { it.isNotEmpty() }
            .distinct()
            .ifEmpty { listOf(if (contentType == ContentType.SERIES) "Drama" else "Action") }

        val releaseYear = extractYear(dto.releaseInfo)
            ?: extractYear(dto.year)
            ?: 2024

        val runtimeMinutes = extractRuntimeMinutes(dto.runtime)
            ?: if (contentType == ContentType.SERIES) 45 else 112

        val rating = dto.imdbRating?.toDoubleOrNull()?.coerceIn(0.0, 10.0) ?: 7.8

        val posterUrl = dto.poster?.trim()?.takeIf { CatalogSchemaValidator.isValidHttpUrl(it) }
            ?: rawId.takeIf { it.startsWith("tt", ignoreCase = true) }
                ?.let { "https://images.metahub.space/poster/medium/$it/img" }
        val backdropUrl = dto.background?.trim()?.takeIf { CatalogSchemaValidator.isValidHttpUrl(it) }
            ?: rawId.takeIf { it.startsWith("tt", ignoreCase = true) }
                ?.let { "https://images.metahub.space/background/medium/$it/img" }
            ?: posterUrl

        val synopsis = dto.description?.trim()?.takeIf { it.isNotEmpty() }
            ?: "$title ($releaseYear) • ${normalizedGenres.joinToString(", ")}"

        val castList = dto.cast.orEmpty()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(6)
            .ifEmpty { listOf("Featured Cast") }

        val directorName = dto.director.orEmpty()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?: if (contentType == ContentType.SERIES) "Series Ensemble" else "Cinema Release"

        val shelf = resolveShelf(normalizedGenres, rating, defaultShelf)
        return MediaTitle(
            id = rawId,
            title = title,
            tagline = "${normalizedGenres.take(2).joinToString(" • ")} • $releaseYear",
            synopsis = synopsis,
            releaseYear = releaseYear,
            runtimeMinutes = runtimeMinutes,
            rating = rating,
            maturityRating = if (contentType == ContentType.SERIES) "TV-14" else "PG-13",
            contentType = contentType,
            genres = normalizedGenres,
            cast = castList,
            director = directorName,
            shelfCategory = shelf,
            streamSource = StreamSource(
                primaryUrl = "",
                backupUrl = "",
                isAdaptiveHls = false,
                qualityLabel = "Provider Stream",
                subtitleLanguage = null,
                audioLanguages = emptyList()
            ),
            artworkKey = ArtworkKey.entries[index % ArtworkKey.entries.size],
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            isFeaturedHero = index == 0 && defaultShelf == ShelfCategory.TRENDING,
            imdbId = dto.imdbId?.trim()?.takeIf { it.matches(Regex("tt\\d+")) }
                ?: rawId.takeIf { it.matches(Regex("tt\\d+")) }
        )
    }

    private fun resolveShelf(
        genres: List<String>,
        rating: Double,
        fallback: ShelfCategory
    ): ShelfCategory {
        val lower = genres.map { it.lowercase() }
        return when {
            fallback == ShelfCategory.TRENDING && rating >= 7.5 -> ShelfCategory.TRENDING
            lower.any { it.contains("sci-fi") || it.contains("thriller") || it.contains("mystery") || it.contains("horror") } ->
                ShelfCategory.SCIFI_NOIR
            lower.any { it.contains("action") || it.contains("adventure") } ->
                ShelfCategory.ACTION
            lower.any { it.contains("drama") || it.contains("crime") || it.contains("biography") } ->
                ShelfCategory.DRAMA
            else -> fallback
        }
    }

    private fun extractYear(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val match = Regex("(19\\d{2}|20\\d{2})").find(raw) ?: return null
        return match.value.toIntOrNull()?.takeIf { it in 1920..2035 }
    }

    private fun extractRuntimeMinutes(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val match = Regex("(\\d{1,3})").find(raw) ?: return null
        return match.value.toIntOrNull()?.takeIf { it in 1..600 }
    }

    companion object {
        private const val TAG = "StreamApiService"
        private const val FEED_REQUEST_TIMEOUT_MS = 8_000L
        private const val TMDb_REQUEST_TIMEOUT_MS = 6_000L
        private const val FEED_PAGE_SIZE = 20
        const val DEFAULT_BASE_API_URL = "https://backend-for-xztstream3.vercel.app"
        private const val MAX_PROVIDER_SCRIPT_LENGTH = 2_000_000
        private const val CINEMETA_TOP_MOVIES = "https://cinemeta-catalogs.strem.io/top/catalog/movie/top.json"
        private const val CINEMETA_TOP_SERIES = "https://cinemeta-catalogs.strem.io/top/catalog/series/top.json"
        private const val CINEMETA_FEATURED_MOVIES = "https://cinemeta-catalogs.strem.io/imdbRating/catalog/movie/imdbRating.json"
        private const val CINEMETA_V3_BASE = "https://v3-cinemeta.strem.io"
        private const val TMDB_API_BASE = "https://api.themoviedb.org/3"

        fun normalizeBaseUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim().trimEnd('/')
            if (trimmed.isEmpty()) return DEFAULT_BASE_API_URL
            require(
                trimmed.startsWith("https://", ignoreCase = true) ||
                    trimmed.startsWith("http://", ignoreCase = true)
            ) {
                "Base API URL must start with http:// or https://"
            }
            return trimmed
        }

        private fun ensureTrailingSlash(url: String): String =
            if (url.endsWith("/")) url else "$url/"
    }
}
