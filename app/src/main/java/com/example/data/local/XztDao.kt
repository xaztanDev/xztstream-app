package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface XztDao {
    @Query("SELECT * FROM cached_catalog ORDER BY isFeaturedHero DESC, rating DESC")
    fun observeCatalog(): Flow<List<CatalogTitleEntity>>

    @Query("SELECT * FROM cached_catalog WHERE id = :id LIMIT 1")
    suspend fun getTitleById(id: String): CatalogTitleEntity?

    @Query("SELECT * FROM cached_catalog WHERE id = :id LIMIT 1")
    fun observeTitleById(id: String): Flow<CatalogTitleEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCatalog(titles: List<CatalogTitleEntity>)

    @Query("UPDATE cached_catalog SET imdbId = :imdbId WHERE id = :titleId")
    suspend fun updateCatalogImdbId(titleId: String, imdbId: String)

    @Query("SELECT COUNT(*) FROM cached_catalog")
    suspend fun getCatalogCount(): Int

    @Query("SELECT * FROM watchlist ORDER BY addedAt DESC")
    fun observeWatchlist(): Flow<List<WatchlistEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM watchlist WHERE titleId = :titleId)")
    fun observeIsInWatchlist(titleId: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM watchlist WHERE titleId = :titleId)")
    suspend fun isInWatchlist(titleId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addToWatchlist(item: WatchlistEntity)

    @Query("DELETE FROM watchlist WHERE titleId = :titleId")
    suspend fun removeFromWatchlist(titleId: String)

    @Query("UPDATE watchlist SET pendingSync = 0 WHERE pendingSync = 1")
    suspend fun markAllWatchlistSynced()

    @Query("SELECT * FROM playback_progress ORDER BY updatedAt DESC")
    fun observeAllProgress(): Flow<List<PlaybackProgressEntity>>

    @Query("SELECT * FROM playback_progress WHERE titleId = :titleId LIMIT 1")
    fun observeProgress(titleId: String): Flow<PlaybackProgressEntity?>

    @Query("SELECT * FROM playback_progress WHERE titleId = :titleId LIMIT 1")
    suspend fun getProgress(titleId: String): PlaybackProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgress(progress: PlaybackProgressEntity)

    @Query("DELETE FROM playback_progress WHERE titleId = :titleId")
    suspend fun clearProgress(titleId: String)

    @Query("UPDATE playback_progress SET pendingSync = 0 WHERE pendingSync = 1")
    suspend fun markAllProgressSynced()

    @Query("SELECT COUNT(*) FROM offline_queue")
    fun observeOfflineQueueCount(): Flow<Int>

    @Query("SELECT * FROM offline_queue ORDER BY createdAt ASC")
    suspend fun getOfflineQueue(): List<OfflineQueueEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueueOfflineAction(action: OfflineQueueEntity)

    @Query("DELETE FROM offline_queue")
    suspend fun clearOfflineQueue()

    @Query("SELECT * FROM providers ORDER BY isActive DESC, displayName ASC")
    fun observeProviders(): Flow<List<ProviderEntity>>

    @Query("SELECT COUNT(*) FROM providers")
    suspend fun getProviderCount(): Int

    @Query("SELECT * FROM providers WHERE value = :value LIMIT 1")
    suspend fun getProvider(value: String): ProviderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProviders(providers: List<ProviderEntity>)

    @Query("UPDATE providers SET disabled = :disabled WHERE value = :value")
    suspend fun setProviderDisabled(value: String, disabled: Boolean)

    @Query("UPDATE providers SET isActive = 0")
    suspend fun clearActiveProviders()

    @Query("UPDATE providers SET isActive = 1, disabled = 0 WHERE value = :value")
    suspend fun setActiveProvider(value: String)

    @Query("SELECT * FROM watchlist ORDER BY addedAt DESC")
    suspend fun getAllWatchlistOnce(): List<WatchlistEntity>

    @Query("SELECT * FROM playback_progress ORDER BY updatedAt DESC")
    suspend fun getAllProgressOnce(): List<PlaybackProgressEntity>

    @Query("SELECT * FROM providers ORDER BY isActive DESC, displayName ASC")
    suspend fun getAllProvidersOnce(): List<ProviderEntity>

    @Query("DELETE FROM watchlist")
    suspend fun clearAllWatchlist()

    @Query("DELETE FROM playback_progress")
    suspend fun clearAllProgress()

    @Query("DELETE FROM providers")
    suspend fun clearAllProviders()

    @Query("DELETE FROM cached_catalog")
    suspend fun clearAllCatalog()

    @Query("DELETE FROM cached_catalog WHERE id LIKE 'xzt-%'")
    suspend fun clearSampleCatalog()

    @Query(
        """
        DELETE FROM cached_catalog
        WHERE id NOT IN (SELECT titleId FROM watchlist)
          AND id NOT IN (SELECT titleId FROM playback_progress)
        """
    )
    suspend fun clearUnpinnedCatalog()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllWatchlist(items: List<WatchlistEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllProgress(items: List<PlaybackProgressEntity>)
}
