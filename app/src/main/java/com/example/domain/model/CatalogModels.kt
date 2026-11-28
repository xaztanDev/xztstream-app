package com.example.domain.model

enum class ContentType(val label: String) {
    MOVIE("Movie"),
    SERIES("Series"),
    SHORT("Short")
}

enum class ShelfCategory(val title: String) {
    TRENDING("Trending Now"),
    POPULAR("Popular on XZTstream"),
    ACTION("Action & Adrenaline"),
    DRAMA("Prestige Drama"),
    SCIFI_NOIR("Sci-Fi & Noir")
}

enum class ArtworkKey {
    HERO_OBSIDIAN,
    POSTER_HORIZON,
    POSTER_VELVET,
    POSTER_KINETIC
}

data class StreamSource(
    val primaryUrl: String,
    val backupUrl: String,
    val isAdaptiveHls: Boolean,
    val qualityLabel: String,
    val subtitleLanguage: String?,
    val audioLanguages: List<String>
)

data class MediaTitle(
    val id: String,
    val title: String,
    val tagline: String,
    val synopsis: String,
    val releaseYear: Int,
    val runtimeMinutes: Int,
    val rating: Double,
    val maturityRating: String,
    val contentType: ContentType,
    val genres: List<String>,
    val cast: List<String>,
    val director: String,
    val shelfCategory: ShelfCategory,
    val streamSource: StreamSource,
    val artworkKey: ArtworkKey,
    val posterUrl: String?,
    val backdropUrl: String?,
    val isFeaturedHero: Boolean = false,
    val imdbId: String? = null
)

data class PlaybackProgress(
    val titleId: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    val pendingSync: Boolean = false
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val remainingMinutes: Int
        get() {
            val remainingMs = (durationMs - positionMs).coerceAtLeast(0L)
            return ((remainingMs + 59_999L) / 60_000L).toInt()
        }
}

data class ContinueWatchingItem(
    val media: MediaTitle,
    val progress: PlaybackProgress
)

enum class YearFilterBand(val label: String) {
    ALL("Any Year"),
    YEAR_2025("2025"),
    YEAR_2024("2024"),
    RANGE_2020_2023("2020–2023"),
    CLASSIC("Before 2020")
}

data class SearchFilterState(
    val query: String = "",
    val selectedGenre: String? = null,
    val selectedYearBand: YearFilterBand = YearFilterBand.ALL,
    val selectedContentType: ContentType? = null
) {
    val activeFilterCount: Int
        get() = listOfNotNull(
            selectedGenre,
            selectedContentType,
            selectedYearBand.takeIf { it != YearFilterBand.ALL }
        ).size
}

enum class NetworkStatus {
    ONLINE,
    OFFLINE
}

enum class CatalogLoadSource(val label: String) {
    LIVE_PROXY("Synced"),
    LOCAL_CACHE("Cached"),
    BUNDLED_FALLBACK("Offline Catalog")
}
