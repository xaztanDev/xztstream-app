package com.example.data.remote

import com.example.domain.model.ArtworkKey
import com.example.domain.model.ContentType
import com.example.domain.model.MediaTitle
import com.example.domain.model.ShelfCategory
import com.example.domain.model.StreamSource
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import retrofit2.http.Url
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class RemoteCatalogEnvelope(
    @Json(name = "version") val version: String? = null,
    @Json(name = "items") val items: List<RemoteTitleDto>? = null
)

@JsonClass(generateAdapter = true)
data class RemoteTitleDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "tagline") val tagline: String? = null,
    @Json(name = "synopsis") val synopsis: String? = null,
    @Json(name = "releaseYear") val releaseYear: Int? = null,
    @Json(name = "runtimeMinutes") val runtimeMinutes: Int? = null,
    @Json(name = "rating") val rating: Double? = null,
    @Json(name = "maturityRating") val maturityRating: String? = null,
    @Json(name = "contentType") val contentType: String? = null,
    @Json(name = "genres") val genres: List<String>? = null,
    @Json(name = "cast") val cast: List<String>? = null,
    @Json(name = "director") val director: String? = null,
    @Json(name = "shelfCategory") val shelfCategory: String? = null,
    @Json(name = "streamUrl") val streamUrl: String? = null,
    @Json(name = "backupStreamUrl") val backupStreamUrl: String? = null,
    @Json(name = "isAdaptiveHls") val isAdaptiveHls: Boolean? = null,
    @Json(name = "qualityLabel") val qualityLabel: String? = null,
    @Json(name = "subtitleLanguage") val subtitleLanguage: String? = null,
    @Json(name = "audioLanguages") val audioLanguages: List<String>? = null,
    @Json(name = "posterUrl") val posterUrl: String? = null,
    @Json(name = "backdropUrl") val backdropUrl: String? = null,
    @Json(name = "isFeaturedHero") val isFeaturedHero: Boolean? = null,
    @Json(name = "imdbId") val imdbId: String? = null
)

interface CatalogProxyApi {
    @GET
    suspend fun fetchCatalog(@Url proxyEndpoint: String): Response<RemoteCatalogEnvelope>

    @GET("catalog/search")
    suspend fun searchProxy(
        @Query("q") query: String,
        @Query("genre") genre: String? = null,
        @Query("type") type: String? = null
    ): Response<RemoteCatalogEnvelope>
}

object CatalogSchemaValidator {
    fun validateAndMap(envelope: RemoteCatalogEnvelope?): Result<List<MediaTitle>> {
        if (envelope == null || envelope.items == null) {
            return Result.failure(IllegalArgumentException("Malformed catalog payload: missing items array"))
        }
        val validated = envelope.items.mapIndexedNotNull { index, dto ->
            validateSingleDto(dto, index)
        }
        return if (validated.isEmpty()) {
            Result.failure(IllegalStateException("Schema validation rejected all catalog items"))
        } else {
            Result.success(validated)
        }
    }

    fun validateSingleDto(dto: RemoteTitleDto, index: Int = 0): MediaTitle? {
        val id = dto.id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val title = dto.title?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val synopsis = dto.synopsis?.trim()?.takeIf { it.length >= 10 } ?: return null
        val streamUrl = dto.streamUrl?.trim()?.takeIf { isValidHttpUrl(it) } ?: return null
        val year = dto.releaseYear?.takeIf { it in 1920..2035 } ?: return null
        val runtime = dto.runtimeMinutes?.takeIf { it in 1..600 } ?: return null
        val rating = (dto.rating ?: 7.5).coerceIn(0.0, 10.0)

        val resolvedType = ContentType.entries.firstOrNull {
            it.name.equals(dto.contentType, ignoreCase = true)
        } ?: ContentType.MOVIE

        val resolvedShelf = ShelfCategory.entries.firstOrNull {
            it.name.equals(dto.shelfCategory, ignoreCase = true)
        } ?: ShelfCategory.TRENDING

        val artworkFallback = ArtworkKey.entries[index % ArtworkKey.entries.size]

        return MediaTitle(
            id = id,
            title = title,
            tagline = dto.tagline?.trim().orEmpty().ifEmpty { "Featured on XZTstream" },
            synopsis = synopsis,
            releaseYear = year,
            runtimeMinutes = runtime,
            rating = rating,
            maturityRating = dto.maturityRating?.trim().orEmpty().ifEmpty { "TV-14" },
            contentType = resolvedType,
            genres = dto.genres?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }
                ?: listOf("Drama"),
            cast = dto.cast?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }
                ?: listOf("Ensemble Cast"),
            director = dto.director?.trim().orEmpty().ifEmpty { "XZTstream Originals" },
            shelfCategory = resolvedShelf,
            streamSource = StreamSource(
                primaryUrl = streamUrl,
                backupUrl = dto.backupStreamUrl?.trim()?.takeIf { isValidHttpUrl(it) } ?: streamUrl,
                isAdaptiveHls = dto.isAdaptiveHls ?: streamUrl.endsWith(".m3u8", ignoreCase = true),
                qualityLabel = dto.qualityLabel?.trim().orEmpty().ifEmpty { "1080p HD" },
                subtitleLanguage = dto.subtitleLanguage?.trim()?.takeIf { it.isNotEmpty() },
                audioLanguages = dto.audioLanguages?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }
                    ?: listOf("English")
            ),
            artworkKey = artworkFallback,
            posterUrl = dto.posterUrl?.takeIf { isValidHttpUrl(it) },
            backdropUrl = dto.backdropUrl?.takeIf { isValidHttpUrl(it) },
            isFeaturedHero = dto.isFeaturedHero ?: false,
            imdbId = dto.imdbId?.trim()?.takeIf { it.matches(Regex("tt\\d+")) }
                ?: id.takeIf { it.matches(Regex("tt\\d+")) }
        )
    }

    fun isValidHttpUrl(url: String): Boolean {
        return url.startsWith("https://", ignoreCase = true) ||
            url.startsWith("http://", ignoreCase = true)
    }
}

class SafeCatalogProxyClient(
    private val proxyEndpointUrl: String = DEFAULT_PUBLIC_PROXY_ENDPOINT
) {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .addInterceptor(
            HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }
        )
        .build()

    private val retrofit: Retrofit = Retrofit.Builder()
        .baseUrl("https://proxy.xztstream.invalid/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()

    private val api: CatalogProxyApi = retrofit.create(CatalogProxyApi::class.java)

    suspend fun fetchValidatedCatalog(timeoutMs: Long = 5_000L): Result<List<MediaTitle>> {
        if (proxyEndpointUrl.isBlank()) {
            return Result.failure(IllegalStateException("Remote proxy endpoint not configured; using local catalog"))
        }
        return runCatching {
            withTimeout(timeoutMs) {
                val response = api.fetchCatalog(proxyEndpointUrl)
                if (!response.isSuccessful) {
                    throw IllegalStateException("Proxy returned HTTP ${response.code()}")
                }
                CatalogSchemaValidator.validateAndMap(response.body()).getOrThrow()
            }
        }
    }

    companion object {
        // Public non-secret proxy endpoint slot; empty triggers deterministic local cache + verified open cinema fallback
        const val DEFAULT_PUBLIC_PROXY_ENDPOINT = ""
    }
}
