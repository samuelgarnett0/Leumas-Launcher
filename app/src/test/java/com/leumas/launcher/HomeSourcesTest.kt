package com.leumas.launcher

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.leumas.launcher.data.db.LauncherDatabase
import com.leumas.launcher.data.live.EspnEvent
import com.leumas.launcher.data.live.GameState
import com.leumas.launcher.data.live.LinkPatterns
import com.leumas.launcher.data.live.NuvioBackup
import com.leumas.launcher.data.live.NuvioLinks
import com.leumas.launcher.data.live.Scoreboard
import com.leumas.launcher.data.live.ScoreboardApi
import com.leumas.launcher.data.live.SportsRepository
import com.leumas.launcher.data.live.Team
import com.leumas.launcher.data.live.TeamsReply
import com.leumas.launcher.data.media.AddonApi
import com.leumas.launcher.data.media.Catalogue
import com.leumas.launcher.data.media.CataloguesRepository
import com.leumas.launcher.data.media.Manifest
import com.leumas.launcher.data.media.ReleasesRepository
import com.leumas.launcher.data.media.Title
import com.leumas.launcher.data.media.MeeTubeItem
import com.leumas.launcher.data.media.UploadsRepository
import com.leumas.launcher.data.settings.HeroSource
import com.leumas.launcher.data.settings.HomeRow
import com.leumas.launcher.data.settings.RowKind
import com.leumas.launcher.data.settings.move
import com.leumas.launcher.ui.HomeItem
import com.leumas.launcher.ui.home.heroMix
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Where the home screen's rows and hero come from. */
@RunWith(RobolectricTestRunner::class)
@Config(application = LauncherApp::class)
class HomeSourcesTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    /** A file shaped like an app's code: each text after its length, then a zero. */
    private fun apk(vararg texts: String) = File.createTempFile("app", ".apk").also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("classes2.dex"))
            texts.forEach { zip.write(byteArrayOf(it.length.toByte())); zip.write(it.toByteArray()); zip.write(0) }
        }
    }.path

    @Test fun `links are read from the installed app`() {
        val phone = apk("https://a.b/channel/", "nuvio://livetv/channel?key=", "nuvio://livetv/sports?event=", "nuvio://livetv/sports", "nuvio://meta?type=", "nuvio://auth/x")
        assertEquals(LinkPatterns.PHONE, LinkPatterns.from(NuvioLinks.linksIn(phone)))
        val tv = apk("nuvio://livetv", "nuvio://livetv/channel/", "nuvio://livetv/game/", "nuvio://meta?type=")
        assertEquals(LinkPatterns.TV, LinkPatterns.from(NuvioLinks.linksIn(tv)))
        val plain = LinkPatterns.from(NuvioLinks.linksIn(apk("nuvio://meta?type=", "nuvio://downloads", "https://x.y/live/")))
        assertEquals(LinkPatterns.PLAIN, plain)
        assertEquals(LinkPatterns.PHONE, LinkPatterns.decode(LinkPatterns.PHONE.encode()))
        assertEquals(LinkPatterns.TV, LinkPatterns.known("com.nuvio.livetv.test"))
        assertEquals(LinkPatterns.PHONE, LinkPatterns.known("com.nuvio.livetv.mobile.debug"))
    }

    /** This launcher's own compiled code holds both formats, so it stands in for a real app. */
    @Test fun `links are read from a real apk`() {
        val built = File("build/outputs/apk/debug/app-debug.apk")
        org.junit.Assume.assumeTrue("needs assembleDebug first", built.exists())
        val found = NuvioLinks.linksIn(built.path)
        assertTrue("$found", found.containsAll(listOf("nuvio://livetv/channel?key=", "nuvio://livetv/sports?event=", "nuvio://livetv/game/", "nuvio://meta?type=")))
    }

    @Test fun `followed teams come from the backup, every profile`() {
        val backup = NuvioBackup.parse(
            """{"data":{"playlists":{"t":"str","v":"[]"},
              "sports_mine":{"t":"str","v":"{\"teams\":[{\"l\":\"soccer/eng.1\",\"id\":\"359\",\"n\":\"Arsenal\",\"a\":\"ARS\",\"c\":4293002528,\"logo\":\"http://l\"}],\"pins\":[\"football/nfl\"],\"leagues\":[\"racing/f1\"]}"},
              "sports_mine_p2":{"t":"str","v":"{\"teams\":[{\"l\":\"basketball/nba\",\"id\":\"18\",\"n\":\"Knicks\",\"a\":\"NY\",\"c\":null,\"logo\":\"\"},{\"l\":\"soccer/uefa.champions\",\"id\":\"359\",\"n\":\"Arsenal\"}]}"}}}""",
        )!!
        assertEquals(listOf("soccer:359", "basketball/nba:18"), backup.teams.map { it.key })
        assertEquals(0xFFE20520.toInt(), backup.teams[0].color)
        assertEquals(setOf("football/nfl", "racing/f1"), backup.leagues)
    }

    @Test fun `a followed team's next match is found in any competition`() = runBlocking {
        val now = java.time.Instant.parse("2026-12-25T12:00:00Z").toEpochMilli()
        val event = """{"id":"9","date":"2027-01-20T20:00Z","name":"Inter at Arsenal","league":{"slug":"uefa.champions","name":"UEFA Champions League"},
            "competitions":[{"status":{"type":{"state":"pre"}},"competitors":[
            {"homeAway":"home","score":{"displayValue":"0"},"team":{"id":"359","displayName":"Arsenal","logos":[{"href":"http://a"}]}},
            {"homeAway":"away","team":{"id":"110","displayName":"Inter"}}]}]}"""
        val api = object : ScoreboardApi {
            override suspend fun scoreboard(league: String) = Scoreboard()
            override suspend fun schedule(league: String, team: String, upcoming: Boolean?): Scoreboard {
                assertEquals("soccer/all", league)
                return Scoreboard(listOf(json.decodeFromString<EspnEvent>(event)))
            }
            override suspend fun teams(league: String) = json.decodeFromString<TeamsReply>("""{"sports":[{"leagues":[{"teams":[{"team":{"id":"110","displayName":"Inter","color":"0000ff"}}]}]}]}""")
        }
        val sports = SportsRepository(api)
        sports.refresh(emptySet(), listOf(Team("soccer/eng.1", "359", "Arsenal", color = 7)), now)
        val game = sports.games.value.single()
        assertEquals("espn:soccer/uefa.champions:9", game.nuvioId) // the id Nuvio + IPTV gives it
        assertEquals("Arsenal v Inter", game.title)
        assertEquals("http://a", game.first?.logo)
        assertEquals(7, game.first?.color)
        assertEquals(0xFF0000FF.toInt(), game.second?.color)
    }

    @Test fun `new releases leave out what isn't out, and lean towards what was watched`() {
        val now = java.time.Instant.parse("2026-12-25T12:00:00Z").toEpochMilli()
        fun title(id: Int, name: String, kind: String, out: String) = Title("tt$id", "movie", name, "p", released = "${out}T00:00:00.000Z", genres = listOf(kind))
        val all = listOf(
            title(1, "Old One", "Drama", "2020-01-01"), title(2, "Next Year", "Drama", "2027-02-01"), title(3, "Newest", "Comedy", "2026-12-20"),
            title(4, "Space Thing", "Sci-Fi", "2026-12-01"), title(5, "Star Road", "Sci-Fi", "2026-06-01"),
        )
        assertEquals(listOf("Newest", "Space Thing", "Star Road"), ReleasesRepository.pick(all, emptyList(), now).map { it.name })
        // Star Road was watched: it goes, and its kind moves up.
        assertEquals(listOf("Space Thing", "Newest"), ReleasesRepository.pick(all, listOf("Star Road S1 E2"), now).map { it.name })
    }

    @Test fun `an add-on's lists can fill a folder`() = runBlocking {
        assertEquals("https://a.b/x/manifest.json", CataloguesRepository.manifestLink(" stremio://a.b/x/configure "))
        assertEquals("https://a.b/manifest.json", CataloguesRepository.manifestLink("https://a.b/manifest.json"))
        assertEquals(null, CataloguesRepository.manifestLink("netflix"))
        val asked = ArrayList<String>()
        val repository = CataloguesRepository(object : AddonApi {
            override suspend fun manifest(url: String) = json.decodeFromString<Manifest>(
                """{"name":"Services","catalogs":[{"type":"series","id":"nfx","name":"Netflix"},{"type":"movie","id":"yr","name":"New","extra":[{"name":"genre","isRequired":true,"options":["2026"]}]},
                    {"type":"movie","id":"find","extra":[{"name":"search","isRequired":true}]},{"type":"tv","id":"live"}]}""",
            )
            override suspend fun titles(url: String): Catalogue { asked += url; return json.decodeFromString("""{"metas":[{"id":"tt1","type":"series","name":"One","poster":"p"}]}""") }
        })
        val lists = repository.addon("https://a.b/manifest.json")!!
        assertEquals(listOf("Netflix series" to "https://a.b/catalog/series/nfx.json", "New films" to "https://a.b/catalog/movie/yr/genre=2026.json"), lists.map { it.name to it.url })
        assertEquals("One", repository.titles(lists[0])!!.single().name)
        repository.titles(lists[0])
        assertEquals(1, asked.size)
    }

    @Test fun `saved rows keep their order and gain new kinds`() {
        val saved = listOf(HomeRow(RowKind.WIDGETS, id = "w"), HomeRow(RowKind.GAMING, name = "Play"))
        val rows = HomeRow.complete(saved)
        assertEquals(listOf("w", "GAMING"), rows.take(2).map { it.id })
        assertEquals(HomeRow.START.size + 1, rows.size)
        assertEquals("GAMING", rows.move("GAMING", -1)[0].id)
        assertEquals(rows, rows.move("w", -1))
    }

    @Test fun `a channel's feed gives its new videos`() {
        val (name, videos) = UploadsRepository.parse(
            """<?xml version="1.0"?><feed xmlns:yt="y" xmlns:media="m" xmlns="a"><yt:channelId>c</yt:channelId><title>Some Channel</title><published>2010-01-01T00:00:00+00:00</published>
            <entry><id>yt:video:abcdefghijk</id><yt:videoId>abcdefghijk</yt:videoId><title>First &amp; best</title><link rel="alternate" href="https://www.youtube.com/shorts/abcdefghijk"/><published>2026-12-24T10:00:00+00:00</published>
            <media:group><media:title>First</media:title></media:group></entry></feed>""".byteInputStream(),
        )
        assertEquals("Some Channel", name)
        assertEquals("First & best", videos.single().title)
        assertEquals(1_798_106_400_000L, videos.single().published)
        assertTrue(videos.single().short)
    }

    @Test fun `recommended videos are fresh, mixed, and new to you`() {
        val now = 1_800_000_000_000L
        fun video(id: String, days: Int, short: Boolean = false) = MeeTubeItem(id, id, "c", null, now - days * 86_400_000L, short)
        val news = listOf(video("n0", 0), video("n1", 0), video("n2", 0), video("n3", 0), video("old", 90)) to 0
        val liked = listOf(video("l1", 3), video("seen", 1), video("s", 0, short = true)) to 6
        val row = UploadsRepository.mix(listOf(news, liked), setOf("seen"), now).map { it.videoId }
        assertEquals("l1", row.first())
        assertEquals(setOf("n0", "n1", "n2", "n3", "l1"), row.toSet())
        // A busy channel gives way to a quieter one.
        assertEquals(listOf("n0", "q", "n1"), UploadsRepository.mix(listOf(news, listOf(video("q", 2)) to 0), emptySet(), now).take(3).map { it.videoId })
    }

    @Test fun `the hero mixes its sources and follows the settings`() {
        val home = Samples.home()
        val kinds = home.hero.take(6).map { it::class }.toSet()
        assertTrue("$kinds", kinds.size >= 4)
        // A followed team plays today, so it leads.
        assertEquals("Rovers v United", (home.hero.first() as HomeItem.Game).title)
        assertEquals(home.hero.map { it.key }.distinct(), home.hero.map { it.key })
        val only = heroMix(home.copy(settings = home.settings.copy(hero = setOf(HeroSource.RELEASES))))
        assertTrue(only.isNotEmpty() && only.all { it is HomeItem.Release })
        assertTrue(heroMix(home.copy(games = home.games.map { HomeItem.Game(it.game.copy(state = GameState.FINISHED)) })).none { it is HomeItem.Game })
    }

    /** Someone updating from the first version keeps what they sorted. */
    @Test fun `older databases are upgraded`() = listOf(1, 2, 3).forEach { version -> runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = context.getDatabasePath("launcher.db").apply { parentFile!!.mkdirs(); delete() }
        val schema = json.parseToJsonElement(File("schemas/com.leumas.launcher.data.db.LauncherDatabase/$version.json").readText())
        fun kotlinx.serialization.json.JsonElement.at(key: String) = (this as kotlinx.serialization.json.JsonObject).getValue(key)
        fun kotlinx.serialization.json.JsonElement.text() = (this as kotlinx.serialization.json.JsonPrimitive).content
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            (schema.at("database").at("entities") as kotlinx.serialization.json.JsonArray).forEach { e ->
                val table = e.at("tableName").text()
                db.execSQL(e.at("createSql").text().replace("\${TABLE_NAME}", table))
                ((e as kotlinx.serialization.json.JsonObject)["indices"] as? kotlinx.serialization.json.JsonArray)?.forEach { db.execSQL(it.at("createSql").text().replace("\${TABLE_NAME}", table)) }
            }
            (schema.at("database").at("setupQueries") as kotlinx.serialization.json.JsonArray).forEach { db.execSQL(it.text()) }
            db.execSQL("INSERT INTO apps (packageName, category, hidden, triaged, categorised, lastOpened, launchCount, artCheckedAt) VALUES ('a.b', 'GAMING', 0, 1, 1, 5, 3, 0)")
            db.execSQL("INSERT INTO tv_sources (id, name, m3uUrl, xtreamServer, xtreamUser, xtreamPass, userAgent, epgUrl, synced, lastUpdated) VALUES ('p', 'TV', '', 's', 'u', 'p', '', '', 1, 0)")
            db.version = version
        }
        val db = LauncherDatabase.open(context)
        val app = db.apps().get("a.b")!!
        assertEquals("GAMING", app.category)
        assertEquals(false, app.favourite)
        assertEquals("", db.tv().sources().single().backupServers)
        db.close()
    } }
}
