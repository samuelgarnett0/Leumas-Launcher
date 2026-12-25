package com.leumas.launcher.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class Category(val label: String) {
    MEDIA("Media"), GAMING("Gaming"), DAILY("Daily"), TOOLS("Tools");

    companion object {
        fun of(name: String?): Category = entries.firstOrNull { it.name == name } ?: DAILY
    }
}

enum class ArtSlot { GRID, HERO, LOGO }

/** Everything the launcher remembers about one app. Survives the app being uninstalled and put back. */
@Entity(tableName = "apps")
data class AppEntity(
    @PrimaryKey val packageName: String,
    val category: String,
    /** Binned in the sorter, or hidden by hand: not shown on the home screen or in the drawer. */
    val hidden: Boolean = false,
    /** Answered "keep or bin" in the sorter. */
    val triaged: Boolean = false,
    /** Category chosen by the user (sorter or menu), not guessed. */
    val categorised: Boolean = false,
    val lastOpened: Long = 0,
    val launchCount: Int = 0,
    val accent: Int? = null,
    /** When artwork was last looked up on the web (0 = never). */
    val artCheckedAt: Long = 0,
    /** Starred: first on the home screen and in the hero. */
    @ColumnInfo(defaultValue = "0") val favourite: Boolean = false,
    /** The user's own name for it. */
    val customName: String? = null,
)

/** The artwork in use for one slot of one app. [pinned] art was picked by hand and is never replaced. */
@Entity(tableName = "artwork", primaryKeys = ["packageName", "slot"])
data class ArtworkEntity(
    val packageName: String,
    val slot: String,
    val sourceUrl: String,
    val localPath: String,
    val source: String,
    val pinned: Boolean,
    val updatedAt: Long,
)

@Entity(tableName = "tv_sources")
data class TvSourceEntity(
    /** Nuvio + IPTV's own playlist id when synced from its backup: channel links depend on it. */
    @PrimaryKey val id: String,
    val name: String,
    val m3uUrl: String,
    val xtreamServer: String,
    val xtreamUser: String,
    val xtreamPass: String,
    val userAgent: String,
    val epgUrl: String,
    val synced: Boolean,
    val lastUpdated: Long = 0,
    val error: String? = null,
    /** Other addresses for the same account, one a line. */
    @ColumnInfo(defaultValue = "") val backupServers: String = "",
)

@Entity(tableName = "tv_channels", indices = [Index("name"), Index("favourite"), Index("recent")])
data class ChannelEntity(
    @PrimaryKey val key: String,
    val sourceId: String,
    val name: String,
    val logo: String?,
    val groupName: String,
    val tvgId: String?,
    val position: Int,
    /** Order among favourites / recents, or -1. */
    val favourite: Int = -1,
    val recent: Int = -1,
    /** The provider's own channel behind it: the same one can be in several groups. Nuvio's links use this. */
    @ColumnInfo(defaultValue = "") val base: String = "",
) {
    val link get() = base.ifEmpty { key }
}

@Entity(tableName = "tv_programmes", primaryKeys = ["channelId", "start"], indices = [Index("stop")])
data class ProgrammeEntity(
    val channelId: String,
    val start: Long,
    val stop: Long,
    val title: String,
    val description: String?,
    val icon: String?,
)

/** Something recently watched, as reported by a player's media session. */
@Entity(tableName = "watching")
data class WatchingEntity(
    @PrimaryKey val id: String,
    val packageName: String,
    val title: String,
    val subtitle: String?,
    val art: String?,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
)

/** A group of channels, as it's named in Nuvio or by the provider. */
data class TvGroup(val name: String, val count: Int)

data class GroupLogo(val name: String, val logo: String)
