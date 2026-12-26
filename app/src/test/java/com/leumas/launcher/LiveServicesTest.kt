package com.leumas.launcher

import android.content.ComponentName
import androidx.test.core.app.ApplicationProvider
import com.leumas.launcher.data.apps.InstalledApp
import com.leumas.launcher.data.db.ArtSlot
import com.leumas.launcher.data.db.AppEntity
import com.leumas.launcher.data.db.Category
import com.leumas.launcher.data.live.LEAGUES
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.io.File

/** Asks the real services, so it only runs on request: LIVE=1 ./gradlew testDebugUnitTest --tests '*LiveServicesTest*' */
@RunWith(RobolectricTestRunner::class)
@Config(application = LauncherApp::class)
class LiveServicesTest {
    private val c by lazy { ApplicationProvider.getApplicationContext<LauncherApp>().container }

    @Before fun onlyOnRequest() {
        assumeTrue(System.getenv("LIVE") == "1")
        ShadowLog.stream = System.out
    }

    @Test fun `the news comes in, and can be read`() = runBlocking {
        val news = c.news
        news.refresh(com.leumas.launcher.data.news.NewsChoice(com.leumas.launcher.data.news.NewsTopic.entries.toSet(), listOf("Chelsea FC")))
        val paper = news.paper.value
        println("all ${paper.all.size}, papers ${paper.all.groupingBy { it.source }.eachCount()}")
        println("sections ${paper.all.flatMap { it.topics }.groupingBy { it }.eachCount()}")
        paper.mine.take(15).forEach { println("${it.source} | ${it.title} | ${(System.currentTimeMillis() - it.at) / 3_600_000}h | ${it.picture != null}") }
        assertTrue(paper.mine.size > 60)
        for (host in listOf("9to5google.com", "variety.com")) {
            val page = news.page(paper.all.first { host in it.link }.link)
            println("$host: ${page?.title} | ${page?.words} words | ${page?.blocks?.size} blocks")
            assertTrue(page != null && page.words > 80)
        }
        println("found: ${news.find("9to5google.com")}")
    }

    @Test fun `every league answers`() = runBlocking {
        for (league in LEAGUES) {
            c.sports.refresh(setOf(league.id))
            println("${league.id}: " + c.sports.games.value.joinToString(limit = 2) { "${it.title} ${it.state} ${it.status} ${it.first?.score}-${it.second?.score}" })
        }
        assertTrue(ShadowLog.getLogsForTag("Sports").isNullOrEmpty())
        c.sports.refresh(LEAGUES.map { it.id }.toSet())
        assertTrue(c.sports.games.value.isNotEmpty())
    }

    @Test fun `teams, releases, folders and channels answer`() = runBlocking {
        val arsenal = c.sports.teams("soccer/eng.1").first { it.name == "Arsenal" }
        val knicks = c.sports.teams("basketball/nba").first { it.name.contains("Knicks") }
        val england = c.sports.teams("rugby/180659").first { it.name == "England" }
        c.sports.refresh(emptySet(), listOf(arsenal, knicks, england))
        c.sports.games.value.forEach { println("${it.title} | ${it.league.name} | ${java.time.Instant.ofEpochMilli(it.start)} | ${it.nuvioId} | ${it.first?.color} ${it.second?.color}") }
        assertTrue(listOf(arsenal, knicks).all { t -> c.sports.games.value.any { it.has(setOf(t.key)) } })

        c.releases.refresh(true, listOf("Dune: Part Two"))
        val shelves = c.releases.shelves.value
        println("new: " + shelves.fresh.take(8).joinToString { "${it.name} (${it.released?.take(10)}, ${it.years})" })
        println("shows: " + shelves.shows.take(5).joinToString { it.name } + " films: " + shelves.films.take(5).joinToString { it.name })
        assertTrue(shelves.fresh.size > 10 && shelves.shows.size > 10 && shelves.films.size > 10)

        val comedies = com.leumas.launcher.data.media.CataloguesRepository.BUILT_IN.first { it.name == "Comedy series" }
        println("comedies: " + c.catalogues.titles(comedies)?.take(5)?.joinToString { it.name })
        println("add-on: " + c.catalogues.addon("https://v3-cinemeta.strem.io/manifest.json")?.joinToString { it.name })
        assertTrue(!c.catalogues.titles(comedies).isNullOrEmpty())

        val channel = c.uploads.find("@GoogleDevelopers")!!
        c.uploads.refresh(com.leumas.launcher.data.media.VideoTaste(listOf(channel)))
        println("$channel: " + c.uploads.videos.value.take(3).joinToString { it.title })
        assertTrue(c.uploads.videos.value.isNotEmpty())
    }

    @Test fun `artwork is found for games and everyday apps`() = runBlocking {
        val apps = listOf(
            Triple("Stardew Valley", "com.chucklefish.stardewvalley", Category.GAMING), Triple("WhatsApp", "com.whatsapp", Category.DAILY),
            Triple("Maps", "com.google.android.apps.maps", Category.DAILY), Triple("Spotify", "com.spotify.music", Category.MEDIA),
            Triple("Chrome", "com.android.chrome", Category.TOOLS), Triple("Monzo", "co.uk.getmondo", Category.DAILY),
        ).map { (name, pkg, category) -> InstalledApp(pkg, ComponentName(pkg, "Main"), name, false, category) to AppEntity(pkg, category.name) }
        c.database.apps().insertNew(apps.map { it.second })
        c.art.resolveMissing(apps)
        withTimeoutOrNull(45_000) { while (c.database.apps().observe().first().any { it.artCheckedAt == 0L }) delay(300) }
        val found = c.art.artwork.first()
        apps.forEach { (app, _) ->
            println("${app.label}: " + found.filter { it.packageName == app.packageName }.joinToString { "${it.slot} ${it.source} ${it.sourceUrl}" })
            found.filter { it.packageName == app.packageName }.forEach {
                File(it.localPath).copyTo(File("build/live/${app.label}-${it.slot}").apply { parentFile!!.mkdirs() }, overwrite = true)
            }
        }
        assertTrue(ArtSlot.entries.all { slot -> found.any { it.packageName == "com.chucklefish.stardewvalley" && it.slot == slot.name } })
        // Free services may turn a shared address away part-way, so one everyday app is enough.
        assertTrue(apps.drop(1).any { (app, _) -> found.any { it.packageName == app.packageName } })
        println("picker: " + c.art.browse("WhatsApp", "com.whatsapp", false).groupingBy { "${it.source} ${it.slot}" }.eachCount())
    }

    @Test fun `there is something to pick for Claude`() = runBlocking {
        val found = c.art.browse("Claude", "com.anthropic.claude", false)
        println("claude: " + found.groupingBy { "${it.source} ${it.slot}" }.eachCount())
        val out = File("build/live/claude").apply { deleteRecursively(); mkdirs() }
        found.filter { it.url.startsWith("/") }.forEachIndexed { i, a -> File(a.url).copyTo(File(out, "%02d-${a.source}-${a.slot}.${File(a.url).extension}".format(i))) }
        assertTrue(ArtSlot.entries.all { slot -> found.any { it.slot == slot } })
        val banner = found.first { it.source == "Google Play" && it.slot == ArtSlot.HERO }
        println("play banner saved: " + c.art.pin("com.anthropic.claude", banner))
    }

    @Test fun `videos are recommended`() = runBlocking {
        fun w(channel: String) = com.leumas.launcher.data.media.Watched("x", channel)
        suspend fun show(name: String, taste: com.leumas.launcher.data.media.VideoTaste) {
            c.uploads.refresh(taste)
            println("videos $name: ${c.uploads.videos.value.size} " + c.uploads.videos.value.take(14).joinToString { "${it.subtitle}: ${it.title.take(28)}" })
        }
        show("new", com.leumas.launcher.data.media.VideoTaste(topics = com.leumas.launcher.data.settings.LauncherSettings().videoTopics))
        show("learned", com.leumas.launcher.data.media.VideoTaste(watched = listOf("GothamChess", "Marques Brownlee", "No Such Channel Qzx").map(::w), clubs = listOf("Chelsea", "Arsenal")))
    }

    @Test fun `search answers`() = runBlocking {
        for (words in listOf("the bear", "arsenal", "duolingo")) {
            var done = com.leumas.launcher.data.search.Found()
            c.search.look(words, com.leumas.launcher.data.search.SearchSource.entries.toSet(), null, done).collect { done = it }
            println("search $words: google=${done.google} store=${done.store.take(4).map { it.name }} titles=${done.titles.take(5).map { it.name + " " + it.type }}")
        }
    }
}
