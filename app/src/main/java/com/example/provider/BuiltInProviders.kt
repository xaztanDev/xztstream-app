package com.example.provider

import com.example.data.catalog.VerifiedCinemaCatalog
import com.example.domain.model.MediaTitle

/**
 * Built-in compliant open-media providers implementing the modular XztMediaProvider contract.
 */
object BuiltInProviders {

    val all: List<XztMediaProvider> = listOf(
        OpenCinemaArchiveProvider(),
        AdaptiveHlsReferenceProvider(),
        CuratedShortsSeriesProvider()
    )

    fun byId(value: String): XztMediaProvider? = all.firstOrNull { it.manifest.value == value }

    private class OpenCinemaArchiveProvider : XztMediaProvider {
        override val manifest = ProviderManifestEntry(
            displayName = "XZTstream Main",
            value = "xzt_main",
            version = "1.0.0",
            icon = "",
            type = "global",
            disabled = false
        )

        override val description = ""

        override fun getCatalog(): List<ProviderCatalogSection> = listOf(
            ProviderCatalogSection("Trending Now", "/category/trending"),
            ProviderCatalogSection("Popular Films", "/category/popular"),
            ProviderCatalogSection("Sci-Fi & Noir", "/category/scifi-noir")
        )

        override fun getGenres(): List<ProviderGenre> = listOf(
            ProviderGenre("Sci-Fi", "/genre/sci-fi"),
            ProviderGenre("Action", "/genre/action"),
            ProviderGenre("Drama", "/genre/drama"),
            ProviderGenre("Thriller", "/genre/thriller")
        )

        override suspend fun getPosts(filter: String, page: Int): List<ProviderPost> {
            val filtered = when {
                filter.contains("trending") -> VerifiedCinemaCatalog.titles.filter { it.rating >= 8.5 }
                filter.contains("popular") -> VerifiedCinemaCatalog.titles.filter { it.releaseYear >= 2023 }
                filter.contains("scifi") -> VerifiedCinemaCatalog.titles.filter { it.genres.contains("Sci-Fi") }
                else -> VerifiedCinemaCatalog.titles
            }
            return filtered.map { it.toProviderPost() }
        }

        override suspend fun getSearchPosts(searchQuery: String, page: Int): List<ProviderPost> {
            val q = searchQuery.trim().lowercase()
            return VerifiedCinemaCatalog.titles
                .filter { it.title.lowercase().contains(q) || it.synopsis.lowercase().contains(q) }
                .map { it.toProviderPost() }
        }

        override suspend fun getMeta(link: String): ProviderMetaInfo? {
            val id = link.removePrefix("xzt://title/")
            val media = VerifiedCinemaCatalog.titles.firstOrNull { it.id == id } ?: return null
            return ProviderMetaInfo(
                title = media.title,
                synopsis = media.synopsis,
                image = media.posterUrl.orEmpty(),
                imdbId = "",
                type = if (media.contentType.name == "SERIES") "series" else "movie",
                linkList = listOf(
                    ProviderLinkGroup(
                        title = if (media.contentType.name == "SERIES") "Season 1" else "Feature Presentation",
                        quality = media.streamSource.qualityLabel,
                        episodesLink = if (media.contentType.name == "SERIES") "xzt://episodes/${media.id}/s1" else "",
                        directLinks = if (media.contentType.name == "SERIES") {
                            emptyList()
                        } else {
                            listOf(
                                ProviderDirectLink(
                                    title = media.title,
                                    link = media.streamSource.primaryUrl,
                                    type = "movie"
                                )
                            )
                        }
                    )
                )
            )
        }

        override suspend fun getStream(link: String, type: String): List<ProviderStream> {
            val matched = VerifiedCinemaCatalog.titles.firstOrNull {
                it.streamSource.primaryUrl == link || it.id == link.removePrefix("xzt://title/")
            }
            return if (matched != null) {
                listOf(
                    ProviderStream(
                        server = "Primary CDN",
                        link = matched.streamSource.primaryUrl,
                        type = if (matched.streamSource.isAdaptiveHls) "m3u8" else "mp4",
                        quality = matched.streamSource.qualityLabel
                    ),
                    ProviderStream(
                        server = "Backup Mirror",
                        link = matched.streamSource.backupUrl,
                        type = if (matched.streamSource.backupUrl.endsWith(".m3u8")) "m3u8" else "mp4",
                        quality = "HD"
                    )
                )
            } else {
                listOf(
                    ProviderStream(
                        server = "Direct Stream",
                        link = link,
                        type = if (link.endsWith(".m3u8")) "m3u8" else "mp4",
                        quality = "Auto"
                    )
                )
            }
        }

        override suspend fun getEpisodes(url: String): List<ProviderEpisodeLink> {
            val titleId = url.removePrefix("xzt://episodes/").substringBefore("/")
            val media = VerifiedCinemaCatalog.titles.firstOrNull { it.id == titleId } ?: return emptyList()
            return listOf(
                ProviderEpisodeLink(title = "Episode 1 • Pilot", link = media.streamSource.primaryUrl),
                ProviderEpisodeLink(title = "Episode 2 • Signal", link = media.streamSource.backupUrl)
            )
        }
    }

    private class AdaptiveHlsReferenceProvider : XztMediaProvider {
        override val manifest = ProviderManifestEntry(
            displayName = "XZTstream HLS",
            value = "xzt_hls",
            version = "1.4.0",
            icon = "",
            type = "global",
            disabled = false
        )

        override val description = ""

        override fun getCatalog(): List<ProviderCatalogSection> = listOf(
            ProviderCatalogSection("Adaptive HLS Streams", "/hls/all")
        )

        override fun getGenres(): List<ProviderGenre> = listOf(
            ProviderGenre("Sci-Fi", "/genre/sci-fi"),
            ProviderGenre("Animation", "/genre/animation")
        )

        override suspend fun getPosts(filter: String, page: Int): List<ProviderPost> =
            VerifiedCinemaCatalog.titles.filter { it.streamSource.isAdaptiveHls }.map { it.toProviderPost() }

        override suspend fun getSearchPosts(searchQuery: String, page: Int): List<ProviderPost> {
            val q = searchQuery.trim().lowercase()
            return VerifiedCinemaCatalog.titles
                .filter { it.streamSource.isAdaptiveHls && it.title.lowercase().contains(q) }
                .map { it.toProviderPost() }
        }

        override suspend fun getMeta(link: String): ProviderMetaInfo? =
            OpenCinemaArchiveProvider().getMeta(link)

        override suspend fun getStream(link: String, type: String): List<ProviderStream> =
            OpenCinemaArchiveProvider().getStream(link, type)

        override suspend fun getEpisodes(url: String): List<ProviderEpisodeLink> =
            OpenCinemaArchiveProvider().getEpisodes(url)
    }

    private class CuratedShortsSeriesProvider : XztMediaProvider {
        override val manifest = ProviderManifestEntry(
            displayName = "XZTstream Shorts",
            value = "xzt_shorts",
            version = "1.2.0",
            icon = "",
            type = "global",
            disabled = false
        )

        override val description = ""

        override fun getCatalog(): List<ProviderCatalogSection> = listOf(
            ProviderCatalogSection("Anthology Series", "/series"),
            ProviderCatalogSection("Short Films", "/shorts")
        )

        override fun getGenres(): List<ProviderGenre> = listOf(
            ProviderGenre("Drama", "/genre/drama"),
            ProviderGenre("Thriller", "/genre/thriller")
        )

        override suspend fun getPosts(filter: String, page: Int): List<ProviderPost> =
            VerifiedCinemaCatalog.titles
                .filter { it.contentType.name != "MOVIE" }
                .map { it.toProviderPost() }

        override suspend fun getSearchPosts(searchQuery: String, page: Int): List<ProviderPost> {
            val q = searchQuery.trim().lowercase()
            return VerifiedCinemaCatalog.titles
                .filter { it.contentType.name != "MOVIE" && it.title.lowercase().contains(q) }
                .map { it.toProviderPost() }
        }

        override suspend fun getMeta(link: String): ProviderMetaInfo? =
            OpenCinemaArchiveProvider().getMeta(link)

        override suspend fun getStream(link: String, type: String): List<ProviderStream> =
            OpenCinemaArchiveProvider().getStream(link, type)

        override suspend fun getEpisodes(url: String): List<ProviderEpisodeLink> =
            OpenCinemaArchiveProvider().getEpisodes(url)
    }

    private fun MediaTitle.toProviderPost(): ProviderPost = ProviderPost(
        title = title,
        link = "xzt://title/$id",
        image = posterUrl.orEmpty()
    )
}
