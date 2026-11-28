package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.model.ArtworkKey
import com.example.domain.model.ContentType
import com.example.domain.model.MediaTitle
import com.example.domain.model.PlaybackProgress
import com.example.domain.model.ShelfCategory
import com.example.domain.model.StreamSource

@Entity(tableName = "cached_catalog")
data class CatalogTitleEntity(
    @PrimaryKey val id: String,
    val title: String,
    val tagline: String,
    val synopsis: String,
    val releaseYear: Int,
    val runtimeMinutes: Int,
    val rating: Double,
    val maturityRating: String,
    val contentType: String,
    val genresCsv: String,
    val castCsv: String,
    val director: String,
    val shelfCategory: String,
    val primaryStreamUrl: String,
    val backupStreamUrl: String,
    val isAdaptiveHls: Boolean,
    val qualityLabel: String,
    val subtitleLanguage: String?,
    val audioLanguagesCsv: String,
    val artworkKey: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val isFeaturedHero: Boolean,
    val cachedAt: Long,
    val imdbId: String? = null
)

@Entity(tableName = "watchlist")
data class WatchlistEntity(
    @PrimaryKey val titleId: String,
    val addedAt: Long,
    val pendingSync: Boolean = false
)

@Entity(tableName = "playback_progress")
data class PlaybackProgressEntity(
    @PrimaryKey val titleId: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    val pendingSync: Boolean = false
)

@Entity(tableName = "offline_queue")
data class OfflineQueueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val actionType: String,
    val titleId: String,
    val payload: String,
    val createdAt: Long
)

@Entity(tableName = "providers")
data class ProviderEntity(
    @PrimaryKey val value: String,
    val displayName: String,
    val version: String,
    val icon: String,
    val type: String,
    val disabled: Boolean,
    val isActive: Boolean,
    val updatedAt: Long
)

fun CatalogTitleEntity.toDomain(): MediaTitle {
    val resolvedType = ContentType.entries.firstOrNull { it.name == contentType } ?: ContentType.MOVIE
    val resolvedShelf = ShelfCategory.entries.firstOrNull { it.name == shelfCategory } ?: ShelfCategory.TRENDING
    val resolvedArt = ArtworkKey.entries.firstOrNull { it.name == artworkKey } ?: ArtworkKey.POSTER_HORIZON
    return MediaTitle(
        id = id,
        title = title,
        tagline = tagline,
        synopsis = synopsis,
        releaseYear = releaseYear,
        runtimeMinutes = runtimeMinutes,
        rating = rating,
        maturityRating = maturityRating,
        contentType = resolvedType,
        genres = genresCsv.split("|").map { it.trim() }.filter { it.isNotEmpty() },
        cast = castCsv.split("|").map { it.trim() }.filter { it.isNotEmpty() },
        director = director,
        shelfCategory = resolvedShelf,
        streamSource = StreamSource(
            primaryUrl = primaryStreamUrl,
            backupUrl = backupStreamUrl,
            isAdaptiveHls = isAdaptiveHls,
            qualityLabel = qualityLabel,
            subtitleLanguage = subtitleLanguage,
            audioLanguages = audioLanguagesCsv.split("|").map { it.trim() }.filter { it.isNotEmpty() }
        ),
        artworkKey = resolvedArt,
        posterUrl = posterUrl,
        backdropUrl = backdropUrl,
        isFeaturedHero = isFeaturedHero,
        imdbId = imdbId
    )
}

fun MediaTitle.toEntity(cachedAt: Long): CatalogTitleEntity = CatalogTitleEntity(
    id = id,
    title = title,
    tagline = tagline,
    synopsis = synopsis,
    releaseYear = releaseYear,
    runtimeMinutes = runtimeMinutes,
    rating = rating,
    maturityRating = maturityRating,
    contentType = contentType.name,
    genresCsv = genres.joinToString("|"),
    castCsv = cast.joinToString("|"),
    director = director,
    shelfCategory = shelfCategory.name,
    primaryStreamUrl = streamSource.primaryUrl,
    backupStreamUrl = streamSource.backupUrl,
    isAdaptiveHls = streamSource.isAdaptiveHls,
    qualityLabel = streamSource.qualityLabel,
    subtitleLanguage = streamSource.subtitleLanguage,
    audioLanguagesCsv = streamSource.audioLanguages.joinToString("|"),
    artworkKey = artworkKey.name,
    posterUrl = posterUrl,
    backdropUrl = backdropUrl,
    isFeaturedHero = isFeaturedHero,
    cachedAt = cachedAt,
    imdbId = imdbId
)

fun PlaybackProgressEntity.toDomain(): PlaybackProgress = PlaybackProgress(
    titleId = titleId,
    positionMs = positionMs,
    durationMs = durationMs,
    updatedAt = updatedAt,
    pendingSync = pendingSync
)
