package com.example.data.remote

import android.content.Context
import com.example.domain.model.ArtworkKey
import com.example.domain.model.ContentType
import com.example.domain.model.MediaTitle
import com.example.domain.model.ShelfCategory
import com.example.domain.model.StreamSource
import com.example.provider.ProviderStream
import com.example.provider.ProviderManifestEntry
import com.example.provider.ProviderManifestParser
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Url
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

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

interface StreamBackendApi {
    @GET("manifest.json")
    suspend fun getDefaultManifest(): Response<ResponseBody>

    @GET("health")
    suspend fun getDefaultHealth(): Response<ResponseBody>

    @GET
    suspend fun getRaw(@Url endpointUrl: String): Response<ResponseBody>
}

class StreamApiService(
    private val defaultBaseUrl: String = DEFAULT_BASE_API_URL,
    private val applicationContext: Context? = null
) {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val healthAdapter = moshi.adapter(StreamApiHealthResponse::class.java)
    private val cinemetaCatalogAdapter = moshi.adapter(CinemetaCatalogResponse::class.java)
    private val cinemetaMetaAdapter = moshi.adapter(CinemetaMetaEnvelope::class.java)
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

    suspend fun fetchRealCatalog(baseUrl: String = defaultBaseUrl): Result<List<MediaTitle>> =
        withContext(Dispatchers.IO) {
            runCatching {
                withTimeout(14_000L) {
                    coroutineScope {
                        val normalized = normalizeBaseUrl(baseUrl)
                        val customCatalogDeferred = async {
                            runCatching {
                                val resp = api.getRaw("$normalized/catalog.json")
                                if (resp.isSuccessful) {
                                    val body = resp.body()?.string().orEmpty()
                                    val envelope = moshi.adapter(RemoteCatalogEnvelope::class.java).fromJson(body)
                                    CatalogSchemaValidator.validateAndMap(envelope).getOrNull().orEmpty()
                                } else {
                                    emptyList()
                                }
                            }.getOrDefault(emptyList())
                        }
                        val trendingMoviesDeferred = async {
                            fetchCinemetaFeed(
                                url = CINEMETA_TOP_MOVIES,
                                defaultType = ContentType.MOVIE,
                                defaultShelf = ShelfCategory.TRENDING,
                                limit = 24
                            )
                        }
                        val popularSeriesDeferred = async {
                            fetchCinemetaFeed(
                                url = CINEMETA_TOP_SERIES,
                                defaultType = ContentType.SERIES,
                                defaultShelf = ShelfCategory.POPULAR,
                                limit = 20
                            )
                        }
                        val topRatedMoviesDeferred = async {
                            fetchCinemetaFeed(
                                url = CINEMETA_FEATURED_MOVIES,
                                defaultType = ContentType.MOVIE,
                                defaultShelf = ShelfCategory.DRAMA,
                                limit = 20
                            )
                        }

                        val merged = (
                            customCatalogDeferred.await() +
                                trendingMoviesDeferred.await() +
                                popularSeriesDeferred.await() +
                                topRatedMoviesDeferred.await()
                            ).distinctBy { it.id }

                        if (merged.isEmpty()) {
                            throw IllegalStateException("No catalog titles returned from stream API")
                        }

                        val hasHero = merged.any { it.isFeaturedHero }
                        if (hasHero) {
                            merged
                        } else {
                            merged.mapIndexed { idx, item ->
                                if (idx == 0) item.copy(isFeaturedHero = true) else item
                            }
                        }
                    }
                }
            }
        }

    suspend fun searchCatalog(query: String): Result<List<MediaTitle>> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                return@withContext Result.success(emptyList())
            }
            runCatching {
                val encoded = URLEncoder.encode(trimmed, Charsets.UTF_8.name()).replace("+", "%20")
                withTimeout(10_000L) {
                    coroutineScope {
                        val moviesDeferred = async {
                            fetchCinemetaFeed(
                                url = "$CINEMETA_V3_BASE/catalog/movie/top/search=$encoded.json",
                                defaultType = ContentType.MOVIE,
                                defaultShelf = ShelfCategory.TRENDING,
                                limit = 20
                            )
                        }
                        val seriesDeferred = async {
                            fetchCinemetaFeed(
                                url = "$CINEMETA_V3_BASE/catalog/series/top/search=$encoded.json",
                                defaultType = ContentType.SERIES,
                                defaultShelf = ShelfCategory.POPULAR,
                                limit = 15
                            )
                        }
                        (moviesDeferred.await() + seriesDeferred.await()).distinctBy { it.id }
                    }
                }
            }
        }

    suspend fun fetchProviderStreams(
        providerId: String,
        link: String,
        contentType: ContentType,
        baseUrl: String = defaultBaseUrl
    ): Result<List<ProviderStream>> = withContext(Dispatchers.IO) {
        runCatching {
            require(providerId.matches(Regex("[A-Za-z0-9_-]+"))) {
                "Invalid provider ID."
            }
            val context = applicationContext
                ?: throw IllegalStateException("Provider stream execution requires an Android context.")
            val normalized = normalizeBaseUrl(baseUrl)
            withTimeout(25_000L) {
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
                    type = if (contentType == ContentType.SERIES) "series" else "movie"
                )
                providerStreamsAdapter.fromJson(json)
                    ?: throw IllegalStateException("Provider returned malformed stream data.")
            }
        }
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

    private suspend fun fetchCinemetaFeed(
        url: String,
        defaultType: ContentType,
        defaultShelf: ShelfCategory,
        limit: Int
    ): List<MediaTitle> = runCatching {
        val response = api.getRaw(url)
        if (!response.isSuccessful) return emptyList()
        val rawBody = response.body()?.string().orEmpty()
        parseCinemetaCatalogJson(rawBody, defaultType, defaultShelf)
            .getOrDefault(emptyList())
            .take(limit)
    }.getOrDefault(emptyList())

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
        val streamPair = PLAYABLE_STREAM_POOL[Math.floorMod(rawId.hashCode(), PLAYABLE_STREAM_POOL.size)]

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
                primaryUrl = streamPair.first,
                backupUrl = streamPair.second,
                isAdaptiveHls = streamPair.first.endsWith(".m3u8", ignoreCase = true),
                qualityLabel = if (streamPair.first.endsWith(".m3u8", ignoreCase = true)) "1080p HLS" else "4K HDR",
                subtitleLanguage = "English",
                audioLanguages = listOf("English")
            ),
            artworkKey = ArtworkKey.entries[index % ArtworkKey.entries.size],
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            isFeaturedHero = index == 0 && defaultShelf == ShelfCategory.TRENDING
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
        const val DEFAULT_BASE_API_URL = "https://backend-for-xztstream3.vercel.app"
        private const val MAX_PROVIDER_SCRIPT_LENGTH = 2_000_000
        private const val CINEMETA_TOP_MOVIES = "https://cinemeta-catalogs.strem.io/top/catalog/movie/top.json"
        private const val CINEMETA_TOP_SERIES = "https://cinemeta-catalogs.strem.io/top/catalog/series/top.json"
        private const val CINEMETA_FEATURED_MOVIES = "https://cinemeta-catalogs.strem.io/imdbRating/catalog/movie/imdbRating.json"
        private const val CINEMETA_V3_BASE = "https://v3-cinemeta.strem.io"

        private val PLAYABLE_STREAM_POOL = listOf(
            "https://bitdash-a.akamaihd.net/content/sintel/hls/playlist.m3u8" to
                "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
            "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4" to
                "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8",
            "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8" to
                "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
            "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8" to
                "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4"
        )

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
