package com.leumas.launcher

import android.content.ComponentName
import com.leumas.launcher.data.apps.InstalledApp
import com.leumas.launcher.data.db.AppEntity
import com.leumas.launcher.data.db.Category
import com.leumas.launcher.data.db.ChannelEntity
import com.leumas.launcher.data.db.ProgrammeEntity
import com.leumas.launcher.data.db.WatchingEntity
import com.leumas.launcher.data.live.Fixture
import com.leumas.launcher.data.live.GameState
import com.leumas.launcher.data.live.LEAGUES
import com.leumas.launcher.data.live.TeamSide
import com.leumas.launcher.data.live.Team
import com.leumas.launcher.data.media.MeeTubeItem
import com.leumas.launcher.data.media.Title
import com.leumas.launcher.data.settings.Folder
import com.leumas.launcher.data.settings.LauncherSettings
import com.leumas.launcher.ui.home.heroMix
import com.leumas.launcher.ui.HomeItem
import com.leumas.launcher.ui.HomeState

/** Made-up apps and channels for the tests. */
object Samples {
    const val NOW = 1_798_142_400_000L
    private const val MIN = 60_000L

    fun app(name: String, category: Category, accent: Long, opened: Long = 0, sorted: Boolean = false, hidden: Boolean = false, art: String? = null) = HomeItem.App(
        InstalledApp("test." + name.lowercase().replace(" ", ""), ComponentName("test", name), name, false, category),
        AppEntity("test." + name.lowercase().replace(" ", ""), category.name, accent = accent.toInt(), lastOpened = opened, triaged = sorted || hidden, categorised = sorted, hidden = hidden, launchCount = if (opened > 0) 5 else 0),
        grid = art, gridHasTitle = art != null,
    )

    fun apps(sorted: Boolean = false, art: (Int) -> String? = { null }) = listOf(
        app("Star Harbour", Category.GAMING, 0xFF3D6BFF, NOW - 12 * MIN, sorted, art = art(0)),
        app("Nuvio", Category.MEDIA, 0xFF7C4DFF, NOW - 50 * MIN, sorted, art = art(1)),
        app("MeeTube", Category.MEDIA, 0xFFFF2D55, NOW - 180 * MIN, sorted, art = art(2)),
        app("Courier Rush", Category.GAMING, 0xFFFF8A00, 0, sorted, art = art(3)),
        app("Banking", Category.DAILY, 0xFF00A884, NOW - 1500 * MIN, sorted, art = art(4)),
        app("Maps", Category.DAILY, 0xFF34A853, 0, sorted, art = art(5)),
        app("My Files", Category.TOOLS, 0xFFFFC107, 0, sorted, art = art(6)),
        app("Calculator", Category.TOOLS, 0xFF9E9E9E, 0, sorted, art = art(7)),
    )

    private fun side(name: String, short: String, colour: Long, score: String?) = TeamSide(name, short, null, colour.toInt(), score, id = short)

    fun home(apps: List<HomeItem.App> = apps(sorted = true)) = HomeState(
        ready = true, apps = apps, recents = apps.filter { it.saved.lastOpened > 0 }, selected = apps.first(), now = NOW,
        nuvioPackage = "test.nuvio", meeTubePackage = "test.meetube",
        watching = listOf(HomeItem.Watching(WatchingEntity("1", "test.nuvio", "The Long Winter", "Season 2, Episode 4", null, 31 * MIN, 52 * MIN, NOW), "Nuvio")),
        channels = listOf("Sport One", "News 24", "Cinema Gold").mapIndexed { i, n ->
            HomeItem.Channel(
                ChannelEntity("p|$i|$n", "p", n, null, "UK", "$i", i),
                ProgrammeEntity("$i", NOW - 30 * MIN, NOW + (20 + i * 15) * MIN, listOf("Boxing Day Build-up", "The Six", "Midnight Express")[i], null, null),
                ProgrammeEntity("$i", NOW + 50 * MIN, NOW + 90 * MIN, "Up Next", null, null),
            )
        },
        games = listOf(
            HomeItem.Game(Fixture("1", LEAGUES[0], "Reds v Blues", "North Park", NOW - 60 * MIN, GameState.LIVE, "63'", side("Reds", "RED", 0xFFD71920, "2"), side("Blues", "BLU", 0xFF1D4ED8, "1"))),
            HomeItem.Game(Fixture("2", LEAGUES[0], "Rovers v United", "The Vale", NOW + 300 * MIN, GameState.UPCOMING, "", side("Rovers", "ROV", 0xFF0F766E, null), side("United", "UTD", 0xFFF59E0B, null))),
        ),
        videos = listOf("Building a tiny house", "Live at the lake").mapIndexed { i, t -> HomeItem.Video(MeeTubeItem("abcdefghij$i", t, "A channel", null)) },
        releases = listOf("Night Ferry", "The Glass Orchard", "Paper Moons", "Low Tide", "Signal Hill").mapIndexed { i, t ->
            HomeItem.Release(Title("tt$i", if (i % 2 == 0) "series" else "movie", t, poster = "none:$i", releaseInfo = "2026–", released = "2026-12-1${i}T00:00:00.000Z", imdbRating = "7.$i", genres = listOf("Drama", "Mystery"), runtime = "48m"))
        },
        music = listOf("Slow Tide", "Neon Rain", "Harbour Lights", "Copper Sky").map { HomeItem.Video(MeeTubeItem(it.padEnd(11, '_'), it, "An artist", null), music = true) },
        settings = LauncherSettings(
            teams = listOf(Team("soccer/eng.1", "ROV", "Rovers")),
            folders = listOf(Folder("f1", "Streaming", "MEDIA", apps = listOf("test.nuvio", "test.meetube")), Folder("f2", "Money", "DAILY", apps = listOf("test.banking"))),
        ),
    ).let { it.copy(topShows = it.releases.reversed()) }.let { it.copy(hero = heroMix(it)) }

    fun search(words: String) = com.leumas.launcher.ui.SearchState(
        words,
        com.leumas.launcher.data.search.Found(
            google = listOf("manchester weather", "maps of london", "marathon 2027", "make pancakes"),
            store = listOf("Match Maker" to "Small Studio", "Magic Notes" to "Paper Co", "Maps" to "Already here").map { (n, m) -> com.leumas.launcher.data.search.StoreApp(n, m, null) },
            titles = listOf("Mainland", "Marrow", "Maple Street", "The Mast").mapIndexed { i, t -> Title("tt9$i", if (i % 2 == 0) "series" else "movie", t, releaseInfo = "202$i") },
            channels = listOf(ChannelEntity("p|9|Main Event", "p", "Main Event", null, "UK", "9", 9)),
            videoWords = listOf("making bread", "marble run"),
            songs = listOf("Magnolia", "Many Rivers", "Matinee").map { MeeTubeItem(it.padEnd(11, '_'), it, "An artist", null) },
        ),
    )
}
