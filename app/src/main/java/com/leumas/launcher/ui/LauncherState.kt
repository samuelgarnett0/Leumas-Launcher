package com.leumas.launcher.ui

import com.leumas.launcher.data.apps.InstalledApp
import com.leumas.launcher.data.art.ArtCandidate
import com.leumas.launcher.data.db.AppEntity
import com.leumas.launcher.data.db.ArtSlot
import com.leumas.launcher.data.db.Category
import com.leumas.launcher.data.db.ChannelEntity
import com.leumas.launcher.data.db.ProgrammeEntity
import com.leumas.launcher.data.db.TvSourceEntity
import com.leumas.launcher.data.db.WatchingEntity
import com.leumas.launcher.data.live.Fixture
import com.leumas.launcher.data.media.MeeTubeItem
import com.leumas.launcher.data.settings.LauncherSettings

/** Anything that can be selected on the home screen and shown in the hero. */
sealed interface HomeItem {
    val key: String
    val title: String

    data class App(
        val app: InstalledApp, val saved: AppEntity,
        val grid: String? = null, val hero: String? = null, val logo: String? = null,
        /** Game posters already carry the title in the picture; others get the logo laid over them. */
        val gridHasTitle: Boolean = false,
    ) : HomeItem {
        override val key get() = "app:${app.packageName}"
        override val title get() = app.label
        val packageName get() = app.packageName
        val category get() = Category.of(saved.category)
    }

    data class Channel(val channel: ChannelEntity, val now: ProgrammeEntity?, val next: ProgrammeEntity?) : HomeItem {
        override val key get() = "tv:${channel.key}"
        override val title get() = channel.name
    }

    data class Game(val game: Fixture) : HomeItem {
        override val key get() = "game:${game.nuvioId}"
        override val title get() = game.title
    }

    data class Video(val video: MeeTubeItem) : HomeItem {
        override val key get() = "yt:${video.videoId}"
        override val title get() = video.title
    }

    data class Watching(val item: WatchingEntity, val appLabel: String) : HomeItem {
        override val key get() = "watch:${item.id}"
        override val title get() = item.title
    }
}

sealed interface Overlay {
    data object None : Overlay
    data object Drawer : Overlay
    data object Settings : Overlay
    data object Sorter : Overlay
    data object LiveTv : Overlay
}

data class HomeState(
    val ready: Boolean = false,
    /** Every app that isn't binned, most opened first, then by name. */
    val apps: List<HomeItem.App> = emptyList(),
    val binned: List<HomeItem.App> = emptyList(),
    val recents: List<HomeItem.App> = emptyList(),
    val watching: List<HomeItem.Watching> = emptyList(),
    val channels: List<HomeItem.Channel> = emptyList(),
    val games: List<HomeItem.Game> = emptyList(),
    val videos: List<HomeItem.Video> = emptyList(),
    val filter: Category? = null,
    val selected: HomeItem? = null,
    val now: Long = 0,
    val settings: LauncherSettings = LauncherSettings(),
    val nuvioPackage: String? = null,
    val meeTubePackage: String? = null,
) {
    val shown: List<HomeItem.App> get() = if (filter == null) apps else apps.filter { it.category == filter }
    val unsorted: Int get() = apps.count { !it.saved.triaged || !it.saved.categorised }
    val showsMedia: Boolean get() = filter == null || filter == Category.MEDIA
}

data class PickerState(
    val app: HomeItem.App,
    val slot: ArtSlot = ArtSlot.GRID,
    val query: String = app.title,
    val loading: Boolean = false,
    val offline: Boolean = false,
    val results: List<ArtCandidate> = emptyList(),
    val saving: String? = null,
)

data class LiveBrowserState(
    val query: String = "",
    val channels: List<ChannelEntity> = emptyList(),
    val sources: List<TvSourceEntity> = emptyList(),
    val total: Int = 0,
    val loading: Boolean = false,
)

/** Everything the screens can ask for. */
interface HomeActions {
    fun select(item: HomeItem)
    fun open(item: HomeItem)
    fun menu(app: HomeItem.App)
    fun filter(category: Category?)
    fun show(overlay: Overlay)
    fun openSports()
    fun openMeeTube(shortcut: com.leumas.launcher.data.media.MeeTubeConnector.Shortcut)
}
