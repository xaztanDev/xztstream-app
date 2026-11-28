package com.example.provider

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ProviderManifestEntry(
    @Json(name = "display_name") val displayName: String,
    @Json(name = "value") val value: String,
    @Json(name = "version") val version: String,
    @Json(name = "icon") val icon: String = "",
    @Json(name = "type") val type: String = "global",
    @Json(name = "disabled") val disabled: Boolean = false
)

data class ProviderCatalogSection(
    val title: String,
    val filter: String
)

data class ProviderGenre(
    val title: String,
    val filter: String
)

data class ProviderPost(
    val title: String,
    val link: String,
    val image: String = ""
)

data class ProviderDirectLink(
    val title: String,
    val link: String,
    val type: String // "movie" or "series"
)

data class ProviderLinkGroup(
    val title: String,
    val quality: String = "",
    val episodesLink: String = "",
    val directLinks: List<ProviderDirectLink> = emptyList()
)

data class ProviderMetaInfo(
    val title: String,
    val synopsis: String,
    val image: String = "",
    val imdbId: String = "",
    val type: String, // "movie" or "series"
    val linkList: List<ProviderLinkGroup> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ProviderStream(
    @Json(name = "server") val server: String = "",
    @Json(name = "link") val link: String,
    @Json(name = "type") val type: String = "",
    @Json(name = "quality") val quality: String = "",
    @Json(name = "subtitles") val subtitles: List<ProviderSubtitle> = emptyList()
)

data class ProviderExternalIds(
    val tmdbId: String? = null,
    val imdbId: String? = null
) {
    companion object {
        fun fromTitleId(id: String): ProviderExternalIds {
            val normalizedId = id.trim()
            return when {
                normalizedId.matches(Regex("tt\\d+")) ->
                    ProviderExternalIds(imdbId = normalizedId)
                normalizedId.matches(Regex("\\d+")) ->
                    ProviderExternalIds(tmdbId = normalizedId)
                else -> ProviderExternalIds()
            }
        }
    }
}

@JsonClass(generateAdapter = true)
data class ProviderSubtitle(
    @Json(name = "language") val language: String? = null,
    @Json(name = "uri") val uri: String = "",
    @Json(name = "type") val type: String? = null,
    @Json(name = "title") val title: String? = null
)

fun ProviderSubtitle.normalizedLanguage(): String? {
    val languageCode = language?.trim()?.lowercase()
    val subtitleLabel = title?.trim()?.lowercase().orEmpty()
    return when {
        languageCode == "id" || languageCode == "ind" ||
            subtitleLabel.contains("indones") ||
            subtitleLabel.contains("bahasa indonesia") -> "id"
        languageCode.isNullOrEmpty() -> null
        else -> languageCode
    }
}

fun selectHlsProviderStream(streams: List<ProviderStream>): ProviderStream? =
    streams.firstOrNull { stream ->
        val url = stream.link.substringBefore('?').substringBefore('#')
        (stream.type.equals("m3u8", ignoreCase = true) || url.endsWith(".m3u8", ignoreCase = true)) &&
            (stream.link.startsWith("https://", ignoreCase = true) ||
                stream.link.startsWith("http://", ignoreCase = true))
    }

fun selectPlayableProviderStreams(streams: List<ProviderStream>): List<ProviderStream> {
    val playable = streams.filter { stream ->
        val url = stream.link.substringBefore('?').substringBefore('#')
        val validHttpUrl = stream.link.startsWith("https://", ignoreCase = true) ||
            stream.link.startsWith("http://", ignoreCase = true)
        val hls = stream.type.equals("m3u8", ignoreCase = true) ||
            url.endsWith(".m3u8", ignoreCase = true)
        val mp4 = stream.type.equals("mp4", ignoreCase = true) ||
            url.endsWith(".mp4", ignoreCase = true)
        validHttpUrl && (hls || mp4)
    }
    return playable.sortedByDescending { stream ->
        stream.type.equals("m3u8", ignoreCase = true) ||
            stream.link.substringBefore('?').substringBefore('#').endsWith(".m3u8", ignoreCase = true)
    }
}

data class ProviderEpisodeLink(
    val title: String,
    val link: String
)

/**
 * Native Kotlin contract mirroring the modular Provider architecture
 * (catalog, posts, meta, stream, episodes) without dynamic JS code execution.
 */
interface XztMediaProvider {
    val manifest: ProviderManifestEntry
    val description: String

    fun getCatalog(): List<ProviderCatalogSection>
    fun getGenres(): List<ProviderGenre>
    suspend fun getPosts(filter: String, page: Int = 1): List<ProviderPost>
    suspend fun getSearchPosts(searchQuery: String, page: Int = 1): List<ProviderPost>
    suspend fun getMeta(link: String): ProviderMetaInfo?
    suspend fun getStream(link: String, type: String): List<ProviderStream>
    suspend fun getEpisodes(url: String): List<ProviderEpisodeLink>
}
