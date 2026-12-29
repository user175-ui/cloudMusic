package com.cloudpulse.music.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.cloudpulse.music.data.model.Track
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "recent_plays")
data class RecentPlayEntity(
    @PrimaryKey val trackId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val coverUrl: String,
    val durationMs: Long,
    val fee: Int,
    val playCount: Int,
    val lastPlayedAt: Long
) {
    fun toTrack() = Track(trackId, title, artist, album, coverUrl, durationMs, fee)
}

@Entity(tableName = "daily_listen_stats")
data class DailyListenStatEntity(
    @PrimaryKey val dayKey: String, // yyyy-MM-dd
    val listenSeconds: Long
)

@Entity(tableName = "downloaded_tracks")
data class DownloadedTrackEntity(
    @PrimaryKey val trackId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val coverUrl: String,
    val durationMs: Long,
    val localPath: String,
    val qualityLabel: String,
    val sizeBytes: Long,
    val downloadedAt: Long
) {
    fun toTrack() = Track(
        id = trackId,
        title = title,
        artist = artist,
        album = album,
        coverUrl = coverUrl,
        durationMs = durationMs,
        isDownloaded = true,
        localPath = localPath
    )
}

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val keyword: String,
    val updatedAt: Long
)

@Entity(
    tableName = "fallback_source_mappings",
    indices = [Index(value = ["trackSignature"])]
)
data class FallbackMappingEntity(
    @PrimaryKey val trackId: Long,
    val provider: String,
    val externalId: String,
    val cid: Long,
    val matchedTitle: String,
    val matchedAuthor: String,
    val durationMs: Long,
    val isManual: Boolean,
    val updatedAt: Long,
    val trackSignature: String = ""
)

@Entity(tableName = "blocked_fallback_sources")
data class BlockedFallbackSourceEntity(
    @PrimaryKey val externalId: String,
    val trackId: Long = 0L,
    val trackSignature: String = "",
    val title: String = "",
    val author: String = "",
    val blockedAt: Long = 0L
)

@Entity(tableName = "local_liked_tracks")
data class LocalLikedTrackEntity(
    @PrimaryKey val trackId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val coverUrl: String,
    val durationMs: Long,
    val fee: Int,
    val likedAt: Long
) {
    fun toTrack() = Track(
        id = trackId,
        title = title,
        artist = artist,
        album = album,
        coverUrl = coverUrl,
        durationMs = durationMs,
        fee = fee
    )
}

@Dao
interface MusicDao {

    // 最近播放（上限 300 首）
    @Query("SELECT * FROM recent_plays ORDER BY lastPlayedAt DESC LIMIT 300")
    fun observeRecentPlays(): Flow<List<RecentPlayEntity>>

    @Query("SELECT * FROM recent_plays ORDER BY lastPlayedAt DESC LIMIT :limit")
    suspend fun getAllRecentPlays(limit: Int = 300): List<RecentPlayEntity>

    @Query("SELECT * FROM recent_plays WHERE trackId = :id LIMIT 1")
    suspend fun getRecentPlay(id: Long): RecentPlayEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecentPlay(entity: RecentPlayEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecentPlays(entities: List<RecentPlayEntity>)

    @Query("DELETE FROM recent_plays WHERE trackId NOT IN (SELECT trackId FROM recent_plays ORDER BY lastPlayedAt DESC LIMIT :limit)")
    suspend fun trimRecentPlaysToLimit(limit: Int = 300)

    // 本地听歌时长统计
    @Query("SELECT COALESCE(listenSeconds, 0) FROM daily_listen_stats WHERE dayKey = :dayKey")
    fun observeDayListenSeconds(dayKey: String): Flow<Long?>

    @Query("SELECT COALESCE(SUM(listenSeconds), 0) FROM daily_listen_stats")
    fun observeTotalListenSeconds(): Flow<Long>

    @Query("SELECT listenSeconds FROM daily_listen_stats WHERE dayKey = :dayKey LIMIT 1")
    suspend fun getDayListenSeconds(dayKey: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDayListenStat(entity: DailyListenStatEntity)

    // 离线下载
    @Query("SELECT * FROM downloaded_tracks ORDER BY downloadedAt DESC")
    fun observeDownloads(): Flow<List<DownloadedTrackEntity>>

    @Query("SELECT * FROM downloaded_tracks WHERE trackId = :trackId LIMIT 1")
    suspend fun getDownload(trackId: Long): DownloadedTrackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownload(entity: DownloadedTrackEntity)

    @Query("DELETE FROM downloaded_tracks WHERE trackId = :trackId")
    suspend fun deleteDownload(trackId: Long)

    // 搜索历史
    @Query("SELECT keyword FROM search_history ORDER BY updatedAt DESC LIMIT 12")
    fun observeSearchHistory(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearchHistory(entity: SearchHistoryEntity)

    @Query("DELETE FROM search_history")
    suspend fun clearSearchHistory()

    // 备用音源映射（按网易云 trackId 记忆 B站 bvid/cid，并支持同歌签名兜底）
    @Query("SELECT * FROM fallback_source_mappings ORDER BY updatedAt DESC")
    suspend fun getAllFallbackMappings(): List<FallbackMappingEntity>

    @Query("SELECT * FROM fallback_source_mappings WHERE trackId = :trackId LIMIT 1")
    suspend fun getFallbackMapping(trackId: Long): FallbackMappingEntity?

    @Query("SELECT * FROM fallback_source_mappings WHERE trackSignature = :signature AND isManual = 1 ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getManualFallbackMappingBySignature(signature: String): FallbackMappingEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFallbackMapping(entity: FallbackMappingEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFallbackMappings(entities: List<FallbackMappingEntity>)

    @Query("DELETE FROM fallback_source_mappings WHERE trackId = :trackId")
    suspend fun deleteFallbackMapping(trackId: Long)

    // 已屏蔽的 B 站备用音源（按 bvid 全局过滤，同时记录所属曲目便于恢复）
    @Query("SELECT * FROM blocked_fallback_sources ORDER BY blockedAt DESC")
    suspend fun getAllBlockedFallbackSources(): List<BlockedFallbackSourceEntity>

    @Query("SELECT externalId FROM blocked_fallback_sources")
    suspend fun getAllBlockedExternalIds(): List<String>

    @Query(
        """
        SELECT * FROM blocked_fallback_sources
        WHERE trackId = :trackId OR (:signature != '' AND trackSignature = :signature)
        ORDER BY blockedAt DESC
        """
    )
    suspend fun getBlockedFallbackSourcesForTrack(
        trackId: Long,
        signature: String
    ): List<BlockedFallbackSourceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBlockedFallbackSource(entity: BlockedFallbackSourceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBlockedFallbackSources(entities: List<BlockedFallbackSourceEntity>)

    @Query("DELETE FROM blocked_fallback_sources WHERE externalId = :externalId")
    suspend fun deleteBlockedFallbackSource(externalId: String)

    // 本地红心兜底（用于网易云服务端拒收的下架/无版权灰歌）
    @Query("SELECT * FROM local_liked_tracks ORDER BY likedAt DESC")
    suspend fun getAllLocalLikedTracks(): List<LocalLikedTrackEntity>

    @Query("SELECT trackId FROM local_liked_tracks")
    suspend fun getAllLocalLikedIds(): List<Long>

    @Query("SELECT * FROM local_liked_tracks WHERE trackId = :trackId LIMIT 1")
    suspend fun getLocalLikedTrack(trackId: Long): LocalLikedTrackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLocalLikedTrack(entity: LocalLikedTrackEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLocalLikedTracks(entities: List<LocalLikedTrackEntity>)

    @Query("DELETE FROM local_liked_tracks WHERE trackId = :trackId")
    suspend fun deleteLocalLikedTrack(trackId: Long)
}

@Database(
    entities = [
        RecentPlayEntity::class,
        DailyListenStatEntity::class,
        DownloadedTrackEntity::class,
        SearchHistoryEntity::class,
        FallbackMappingEntity::class,
        BlockedFallbackSourceEntity::class,
        LocalLikedTrackEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun musicDao(): MusicDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `fallback_source_mappings` (
                        `trackId` INTEGER NOT NULL,
                        `provider` TEXT NOT NULL,
                        `externalId` TEXT NOT NULL,
                        `cid` INTEGER NOT NULL,
                        `matchedTitle` TEXT NOT NULL,
                        `matchedAuthor` TEXT NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `isManual` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`trackId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_liked_tracks` (
                        `trackId` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT NOT NULL,
                        `coverUrl` TEXT NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `fee` INTEGER NOT NULL,
                        `likedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`trackId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `fallback_source_mappings` ADD COLUMN `trackSignature` TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_fallback_source_mappings_trackSignature` ON `fallback_source_mappings` (`trackSignature`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `blocked_fallback_sources` (
                        `externalId` TEXT NOT NULL,
                        `trackId` INTEGER NOT NULL,
                        `trackSignature` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `author` TEXT NOT NULL,
                        `blockedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`externalId`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun create(context: Context): AppDatabase = Room.databaseBuilder(
            context.applicationContext,
            AppDatabase::class.java,
            "cloudpulse.db"
        ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .fallbackToDestructiveMigration(true)
            .build()
    }
}
