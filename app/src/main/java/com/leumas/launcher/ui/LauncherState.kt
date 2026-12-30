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
import com.leumas.launcher.data.media.Title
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
        /** Whether wide cards lay the logo over the banner; some banners have it in the picture. */
        val logoOnBanner: Boolean = true,
        /** The banner is only a colour, and the logo is the design. */
        val plainBanner: Boolean = false,
        /** The logo laid over the poster, and whether that poster is only a colour. */
        val logoOnPoster: Boolean = false,
        val plainPoster: Boolean = false,
    ) : HomeItem {
        override val key get() = "app:${app.packageName}"
        override val title get() = saved.customName ?: app.label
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

    data class Video(val video: MeeTubeItem, val music: Boolean = false) : HomeItem {
        override val key get() = "yt:${video.videoId}"
        override val title get() = video.title
    }

    /** A film or series that's new in Nuvio's catalogue. */
    data class Release(val info: Title) : HomeItem {
        override val key get() = "new:${info.id}"
        override val title get() = info.name
    }

    /** A card with more inside. */
    data class Folder(val folder: com.leumas.launcher.data.settings.Folder, val apps: List<App>) : HomeItem {
        override val key get() = "folder:${folder.id}"
        override val title get() = folder.name
    }

    data class Widget(val spot: com.leumas.launcher.data.settings.WidgetSpot) : HomeItem {
        override val key get() = "widget:${spot.id}"
        override val title get() = "Widget"
    }

    /** A story picked for them. */
    data class News(val article: com.leumas.launcher.data.news.Article) : HomeItem {
        override val key get() = "news:${article.link}"
        override val title get() = article.title
    }

    data class Watching(val item: WatchingEntity, val appLabel: String) : HomeItem {
        override val key get() = "watch:${item.id}"
        override val title get() = item.title
    }
}

sealed interface Overlay {
    data object None : Overlay
    /** Every app; [category] to start with one kind. */
    data class Drawer(val category: Category? = null) : Overlay
    /** The search bar, up from the dock, with its results above it. Home stays underneath. */
    data object Search : Overlay
    data object Settings : Overlay
    /** One carousel's name, look and contents. */
    data class Row(val id: String, val fromSettings: Boolean = false) : Overlay
    data class Folder(val id: String) : Overlay
    data class FolderEdit(val id: String) : Overlay
    /** The buttons on the bottom bar. */
    data object Dock : Overlay
    data object Sorter : Overlay
    data object LiveTv : Overlay
    /** The article that was opened, in reading mode. */
    data object Reader : Overlay
}

data class HomeState(
    val ready: Boolean = false,
    /** Every app that isn't binned, most opened first, then by name. */
    val apps: List<HomeItem.App> = emptyList(),
    val binned: List<HomeItem.App> = emptyList(),
    val recents: List<HomeItem.App> = emptyList(),
    val watching: List<HomeItem.Watching> = emptyList(),
    val channels: List<HomeItem.Channel> = emptyList(),
    /** The channels of each group that has a row. */
    val groupChannels: Map<String, List<HomeItem.Channel>> = emptyMap(),
    val tvGroups: List<com.leumas.launcher.data.db.TvGroup> = emptyList(),
    val games: List<HomeItem.Game> = emptyList(),
    val videos: List<HomeItem.Video> = emptyList(),
    val music: List<HomeItem.Video> = emptyList(),
    val releases: List<HomeItem.Release> = emptyList(),
    val topShows: List<HomeItem.Release> = emptyList(),
    val topFilms: List<HomeItem.Release> = emptyList(),
    /** Stories not read yet, best first. */
    val news: List<HomeItem.News> = emptyList(),
    /** What the hero cycles through. */
    val hero: List<HomeItem> = emptyList(),
    /** What the hero shows now. */
    val selected: HomeItem? = null,
    /** Chosen by hand rather than by the cycle: its card is highlighted, and it stays a while. */
    val picked: Boolean = false,
    val now: Long = 0,
    val settings: LauncherSettings = LauncherSettings(),
    val nuvioPackage: String? = null,
    val meeTubePackage: String? = null,
) {
    /** The app chosen for a row's name, while it's installed. */
    fun opens(row: com.leumas.launcher.data.settings.HomeRow): HomeItem.App? = row.opens.takeIf { it.isNotBlank() }?.let { pkg -> (apps + binned).firstOrNull { it.packageName == pkg } }
    val favourites: List<HomeItem.App> get() = apps.filter { it.saved.favourite }
    val unsorted: Int get() = apps.count { !it.saved.triaged || !it.saved.categorised }
}

data class PickerState(
    val app: HomeItem.App,
    val slot: ArtSlot = ArtSlot.GRID,
    val query: String = app.app.label,
    val loading: Boolean = false,
    val offline: Boolean = false,
    val results: List<ArtCandidate> = emptyList(),
    val saving: String? = null,
    /** Shows one source only; null for all. */
    val source: String? = null,
    /** The web image search is open. */
    val web: Boolean = false,
)

data class LiveBrowserState(
    val query: String = "",
    val groups: List<com.leumas.launcher.data.db.TvGroup> = emptyList(),
    val logos: Map<String, List<String>> = emptyMap(),
    /** The group that's open; null for the list of groups. */
    val open: LiveGroup? = null,
    val channels: List<ChannelEntity> = emptyList(),
    val sources: List<TvSourceEntity> = emptyList(),
    val total: Int = 0,
    val loading: Boolean = false,
)

/** What the Live TV page can show. */
sealed interface LiveGroup {
    data object All : LiveGroup
    data object Starred : LiveGroup
    data object Recent : LiveGroup
    data class Named(val name: String) : LiveGroup
}

/** What's typed in the search bar and what's been found for it, besides what's already in [HomeState]. */
data class SearchState(val words: String = "", val found: com.leumas.launcher.data.search.Found = com.leumas.launcher.data.search.Found())

/** Everything the screens can ask for. */
interface HomeActions {
    fun select(item: HomeItem)
    /** Moves the hero on (1) or back (-1). */
    fun step(by: Int)
    fun open(item: HomeItem)
    fun menu(app: HomeItem.App)
    fun show(overlay: Overlay)
    fun openSports()
    fun openApp(pkg: String) = Unit
    fun widgetView(context: android.content.Context, spot: com.leumas.launcher.data.settings.WidgetSpot): com.leumas.launcher.data.apps.HoldableView? = null
    fun openMeeTube(shortcut: com.leumas.launcher.data.media.MeeTubeConnector.Shortcut)
}
