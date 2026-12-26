package com.leumas.launcher.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {
    @Query("SELECT * FROM apps") fun observe(): Flow<List<AppEntity>>
    @Query("SELECT * FROM apps") suspend fun all(): List<AppEntity>
    @Query("SELECT * FROM apps WHERE packageName = :pkg") suspend fun get(pkg: String): AppEntity?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertNew(apps: List<AppEntity>)

    @Query("UPDATE apps SET lastOpened = :at, launchCount = launchCount + 1 WHERE packageName = :pkg")
    suspend fun launched(pkg: String, at: Long)

    @Query("UPDATE apps SET category = :category, categorised = 1 WHERE packageName = :pkg")
    suspend fun setCategory(pkg: String, category: String)

    @Query("UPDATE apps SET hidden = :hidden, triaged = 1 WHERE packageName = :pkg")
    suspend fun triage(pkg: String, hidden: Boolean)

    @Query("UPDATE apps SET customName = :name WHERE packageName = :pkg") suspend fun rename(pkg: String, name: String?)

    @Query("UPDATE apps SET favourite = :on WHERE packageName = :pkg") suspend fun setFavourite(pkg: String, on: Boolean)

    /** Puts an app back exactly as it was before a swipe. */
    @Query("UPDATE apps SET hidden = :hidden, triaged = :triaged, category = :category, categorised = :categorised WHERE packageName = :pkg")
    suspend fun restoreSort(pkg: String, hidden: Boolean, triaged: Boolean, category: String, categorised: Boolean)

    @Query("UPDATE apps SET triaged = 0, categorised = 0 WHERE hidden = 0") suspend fun resetSort()
    @Query("UPDATE apps SET accent = :accent WHERE packageName = :pkg") suspend fun setAccent(pkg: String, accent: Int?)
    @Query("UPDATE apps SET artCheckedAt = :at WHERE packageName = :pkg") suspend fun setArtChecked(pkg: String, at: Long)
    @Query("UPDATE apps SET artCheckedAt = 0") suspend fun recheckAllArt()
}

@Dao
interface ArtworkDao {
    @Query("SELECT * FROM artwork") fun observe(): Flow<List<ArtworkEntity>>
    @Query("SELECT * FROM artwork WHERE packageName = :pkg") suspend fun forApp(pkg: String): List<ArtworkEntity>
    @Upsert suspend fun put(art: ArtworkEntity)
    @Query("DELETE FROM artwork WHERE packageName = :pkg AND slot = :slot") suspend fun delete(pkg: String, slot: String)
}

@Dao
interface TvDao {
    @Query("SELECT * FROM tv_sources ORDER BY rowid") fun observeSources(): Flow<List<TvSourceEntity>>
    @Query("SELECT * FROM tv_sources ORDER BY rowid") suspend fun sources(): List<TvSourceEntity>
    @Upsert suspend fun putSource(source: TvSourceEntity)
    @Query("DELETE FROM tv_sources WHERE id = :id") suspend fun deleteSource(id: String)
    @Query("DELETE FROM tv_channels") suspend fun deleteChannels()
    @Query("DELETE FROM tv_channels WHERE sourceId NOT IN (SELECT id FROM tv_sources)") suspend fun deleteOrphans()
    @Query("DELETE FROM tv_sources WHERE synced = 1") suspend fun deleteSyncedSources()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertChannels(channels: List<ChannelEntity>)

    @Transaction
    suspend fun replaceChannels(channels: List<ChannelEntity>) {
        deleteChannels()
        channels.chunked(500).forEach { insertChannels(it) }
    }

    @Transaction
    suspend fun replaceSynced(sources: List<TvSourceEntity>) {
        deleteSyncedSources()
        sources.forEach { putSource(it) }
        deleteOrphans()
    }

    @Query("SELECT * FROM tv_channels WHERE sourceId IN (:sources) ORDER BY position") suspend fun channelsFrom(sources: List<String>): List<ChannelEntity>
    @Query("SELECT COUNT(DISTINCT base) FROM tv_channels") fun observeCount(): Flow<Int>
    @Query("SELECT COUNT(DISTINCT base) FROM tv_channels") suspend fun count(): Int
    @Query("SELECT `key` FROM tv_channels WHERE favourite >= 0 ORDER BY favourite") suspend fun favouriteKeys(): List<String>
    @Query("SELECT `key` FROM tv_channels WHERE recent >= 0 ORDER BY recent") suspend fun recentKeys(): List<String>

    /** Favourites first, then recently watched, then one from every group in turn, so no group crowds out the rest. */
    @Query(
        """SELECT `key`, sourceId, name, logo, groupName, tvgId, position, favourite, recent, base FROM
           (SELECT *, ROW_NUMBER() OVER (PARTITION BY groupName ORDER BY position) AS place FROM tv_channels) ORDER BY
           CASE WHEN favourite >= 0 THEN 0 WHEN recent >= 0 THEN 1 ELSE 2 END,
           CASE WHEN favourite >= 0 THEN favourite WHEN recent >= 0 THEN recent ELSE place END, position
           LIMIT :limit""",
    )
    fun observeHome(limit: Int): Flow<List<ChannelEntity>>

    /** The first [each] channels of every one of these groups. */
    @Query(
        """SELECT `key`, sourceId, name, logo, groupName, tvgId, position, favourite, recent, base FROM
           (SELECT *, ROW_NUMBER() OVER (PARTITION BY groupName ORDER BY position) AS place FROM tv_channels WHERE groupName IN (:groups))
           WHERE place <= :each ORDER BY position""",
    )
    fun observeGroups(groups: List<String>, each: Int): Flow<List<ChannelEntity>>

    /** The first few logos of each group, for its card. */
    @Query(
        """SELECT groupName AS name, logo FROM
           (SELECT groupName, logo, position, ROW_NUMBER() OVER (PARTITION BY groupName ORDER BY position) AS place FROM tv_channels WHERE groupName != '' AND logo IS NOT NULL)
           WHERE place <= 4 ORDER BY position""",
    )
    fun observePreviews(): Flow<List<GroupLogo>>

    /** Every group, in order. */
    @Query("SELECT groupName AS name, COUNT(*) AS count FROM tv_channels WHERE groupName != '' GROUP BY groupName ORDER BY MIN(position)")
    fun observeGroupList(): Flow<List<TvGroup>>

    @Query(
        """SELECT * FROM tv_channels WHERE (:group IS NULL OR groupName = :group) AND (:starred = 0 OR favourite >= 0) AND (:recent = 0 OR recent >= 0)
           AND (name LIKE '%' || :query || '%' OR groupName LIKE '%' || :query || '%')
           ORDER BY CASE WHEN :starred = 1 THEN favourite WHEN :recent = 1 THEN recent ELSE 0 END, position""",
    )
    suspend fun search(query: String, group: String? = null, starred: Boolean = false, recent: Boolean = false): List<ChannelEntity>

    @Query("SELECT DISTINCT tvgId FROM tv_channels WHERE tvgId IS NOT NULL AND (favourite >= 0 OR recent >= 0)")
    suspend fun savedGuideIds(): List<String>

    @Query("UPDATE tv_channels SET favourite = :order WHERE `key` = :key") suspend fun setFavourite(key: String, order: Int)
    @Query("SELECT COALESCE(MAX(favourite), -1) + 1 FROM tv_channels") suspend fun nextFavourite(): Int
    @Query("UPDATE tv_channels SET recent = recent + 1 WHERE recent >= 0") suspend fun ageRecents()
    @Query("UPDATE tv_channels SET recent = 0 WHERE `key` = :key") suspend fun setNewestRecent(key: String)

    @Transaction
    suspend fun watched(key: String) {
        ageRecents()
        setNewestRecent(key)
    }

    @Query("SELECT * FROM tv_programmes WHERE stop > :now AND start <= :until ORDER BY start")
    fun observeProgrammes(now: Long, until: Long): Flow<List<ProgrammeEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertProgrammes(items: List<ProgrammeEntity>)
    @Query("DELETE FROM tv_programmes WHERE stop < :before") suspend fun dropOldProgrammes(before: Long)
}

@Dao
interface WatchingDao {
    @Query("SELECT * FROM watching ORDER BY updatedAt DESC LIMIT 20") fun observe(): Flow<List<WatchingEntity>>
    @Query("SELECT * FROM watching WHERE packageName = :pkg ORDER BY updatedAt DESC") fun of(pkg: String): Flow<List<WatchingEntity>>
    @Upsert suspend fun put(item: WatchingEntity)
    @Query("DELETE FROM watching WHERE id = :id") suspend fun delete(id: String)
    @Query("DELETE FROM watching WHERE id NOT IN (SELECT id FROM watching ORDER BY updatedAt DESC LIMIT 200)") suspend fun trim()
}

@Database(
    entities = [
        AppEntity::class, ArtworkEntity::class, TvSourceEntity::class,
        ChannelEntity::class, ProgrammeEntity::class, WatchingEntity::class,
    ],
    version = 4,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)], // 2: favourite and renamed apps. 3: backup servers. 4: channels in several groups
)
abstract class LauncherDatabase : RoomDatabase() {
    abstract fun apps(): AppDao
    abstract fun artwork(): ArtworkDao
    abstract fun tv(): TvDao
    abstract fun watching(): WatchingDao

    companion object {
        fun open(context: Context): LauncherDatabase =
            Room.databaseBuilder(context, LauncherDatabase::class.java, "launcher.db").build()
    }
}
