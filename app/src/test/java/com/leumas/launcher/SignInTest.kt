package com.leumas.launcher

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.leumas.launcher.data.db.LauncherDatabase
import com.leumas.launcher.data.live.LiveTvRepository
import com.leumas.launcher.data.live.NameCleaner
import com.leumas.launcher.data.live.XtreamClient
import com.leumas.launcher.data.settings.SettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.net.UnknownHostException

/** Accounts with a server, username and password, against a pretend provider. */
@RunWith(RobolectricTestRunner::class)
class SignInTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, LauncherDatabase::class.java).allowMainThreadQueries().build()
    private val asked = ArrayList<HttpUrl>()
    private val agents = HashSet<String?>()
    private var provider: (HttpUrl) -> Pair<Int, String> = ::good
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url
        synchronized(asked) { asked += url; agents += chain.request().header("User-Agent") }
        val (code, body) = provider(url)
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("").body(body.toResponseBody()).build()
    }.build()
    private val settings = SettingsStore(context)
    init { File(context.filesDir, "channels").deleteRecursively() }
    private val tv = LiveTvRepository(context, http, db.tv(), settings)

    @Before fun fresh() = runBlocking { settings.update { it.copy(nuvioBackupUri = "", nuvioBackupStamp = 0, nuvioProfile = 0, nuvioFavouritesStamp = 0, showHiddenTv = false, hiddenTvGroups = 0) } }
    @After fun close() = db.close()

    private fun good(url: HttpUrl): Pair<Int, String> = when (url.queryParameter("action")) {
        "get_live_categories" -> 200 to """[{"category_id":"4","category_name":"Sport"}]"""
        "get_live_streams" -> 200 to """[{"stream_id":9,"name":"Sport One","epg_channel_id":"s1","stream_icon":null,"category_id":"4","extra":[1]},{"stream_id":10,"name":"News"}]"""
        else -> if (url.encodedPath.endsWith("player_api.php")) 200 to """{"user_info":{"auth":1,"status":"Active","exp_date":null},"server_info":{}}""" else 404 to ""
    }

    private fun backup(server: String, more: String = "", choices: String = "") = File(context.cacheDir, "backup.json").run {
        val playlists = """[{"id":"p1","name":"My TV","url":"","enabled":true,"xtreamServer":"$server","xtreamUsername":"me","xtreamPassword":"a&b c"$more}]"""
        writeText("""{"format":1,"data":{"playlists":{"t":"str","v":${org.json.JSONObject.quote(playlists)}}$choices}}""")
        Uri.fromFile(this)
    }

    @Test fun `an account in the backup loads, with the login intact`() = runBlocking {
        assertEquals("Synced 2 channels in 2 groups", tv.importBackup(backup("http://tv.example:8080")))
        assertEquals(listOf("Sport One", "News"), db.tv().search("").map { it.name }.sortedDescending())
        assertTrue(asked.all { it.queryParameter("username") == "me" && it.queryParameter("password") == "a&b c" && it.port == 8080 })
        assertFalse("Named as an app providers don't know", agents.any { it!!.contains("Leumas") })
    }

    @Test fun `pasted links, spare servers, numbered lists and missing groups all still load`() = runBlocking {
        provider = { url ->
            when {
                url.host == "down.example" -> throw UnknownHostException()
                url.queryParameter("action") == "get_live_categories" -> 500 to ""
                url.queryParameter("action") == "get_live_streams" -> 200 to """{"0":{"stream_id":"9","name":"Sport One"},"1":{"stream_id":"10"}}"""
                else -> good(url)
            }
        }
        assertEquals("Synced 2 channels in 1 group", tv.importBackup(backup("down.example:80/get.php?username=me&type=m3u", ""","xtreamBackupHosts":["http://up.example/tv/"]""")))
        assertEquals(setOf("Sport One", "Channel 10"), db.tv().search("").map { it.name }.toSet())
        assertTrue(asked.any { it.toString().startsWith("http://up.example/tv/player_api.php?") })
    }

    @Test fun `the plain playlist is used when the account page is missing`() = runBlocking {
        provider = { if (it.encodedPath == "/get.php") 200 to "#EXTM3U\n#EXTINF:-1,Sport One\nhttp://x/live/me/p/9.ts\n" else 404 to "" }
        assertNull(tv.signIn("tv.example", "me", "p"))
        assertEquals("Sport One", db.tv().search("").single().name)
    }

    @Test fun `a failure says why`() = runBlocking {
        suspend fun why(answer: (HttpUrl) -> Pair<Int, String>): String {
            provider = answer
            return tv.importBackup(backup("http://tv.example"))
        }
        assertTrue(why { 200 to """{"user_info":{"auth":0}}""" }.contains("My TV: The provider says the username or password is wrong."))
        assertTrue(why { 200 to """{"user_info":{"auth":1,"status":"Active","exp_date":"1000000000"}}""" }.contains("ran out on 2001-09-0"))
        assertTrue(why { 200 to """{"user_info":{"auth":1,"status":"Banned"}}""" }.contains("\"Banned\""))
        assertTrue(why { 403 to "" }.contains("error 403"))
        assertTrue(why { throw UnknownHostException("tv.example") }.contains("couldn't be found"))
        assertTrue(why { 200 to "<html>Blocked</html>" }.contains("isn't a channel list"))
        assertFalse(db.tv().sources().single().error!!.contains("a&b"))
    }

    @Test fun `a failed sign-in leaves nothing, and Nuvio's copy replaces one made here`() = runBlocking {
        provider = { 200 to """{"user_info":{"auth":0}}""" }
        assertEquals("The provider says the username or password is wrong.", tv.signIn("tv.example", "me", "x"))
        assertTrue(db.tv().sources().isEmpty())
        assertEquals("That server address isn't valid", tv.signIn("http://", "me", "x"))
        provider = ::good
        assertNull(tv.signIn("tv.example:80/c/", "me", "a&b c"))
        assertEquals(2, db.tv().search("").size)
        tv.importBackup(backup("http://tv.example"))
        assertEquals("p1", db.tv().sources().single().id)
        assertEquals(2, db.tv().search("").size)
    }

    @Test fun `server addresses are cleaned`() {
        mapOf(
            " tv.example:8080/ " to "http://tv.example:8080", "HTTPS://TV.example/get.php?username=a&password=b" to "https://tv.example",
            "http://tv.example/iptv/player_api.php" to "http://tv.example/iptv", "http://tv.example/live/a/b/1.ts" to "http://tv.example",
            "http://my\u2013tv.example/c/" to "http://my-tv.example",
        ).forEach { (typed, server) -> assertEquals(server, XtreamClient.server(typed)) }
        assertNull(XtreamClient.server("  "))
    }

    /** Ten groups of 400 channels, as big providers have. */
    private fun big(url: HttpUrl): Pair<Int, String> = when (url.queryParameter("action")) {
        "get_live_categories" -> 200 to (0..9).joinToString(",", "[", "]") { """{"category_id":"$it","category_name":"Group $it"}""" }
        "get_live_streams" -> 200 to (0 until 4000).joinToString(",", "[", "]") { """{"stream_id":$it,"name":"Channel $it","category_id":"${it / 400}"}""" }
        else -> good(url)
    }

    @Test fun `every group comes across, in full, and none crowds out the others`() = runBlocking {
        provider = ::big
        assertEquals("Synced 4000 channels in 10 groups", tv.importBackup(backup("http://tv.example")))
        assertEquals((0..9).map { "Group $it" to 400 }, tv.groups.first().map { it.name to it.count })
        assertEquals(4000, tv.search("", null, false).size)
        assertEquals(400, tv.search("", "Group 7", false).size)
        assertEquals(10, tv.homeChannels().first().take(10).map { it.groupName }.distinct().size)
        assertEquals(setOf("Group 3", "Group 8"), tv.channelsIn(listOf("Group 3", "Group 8")).first().map { it.groupName }.toSet())
    }

    @Test fun `only the chosen profile's hidden groups are left out`() = runBlocking {
        provider = ::big
        fun hide(vararg n: Int) = n.joinToString(",", "[", "]") { "\"Group $it\"" }
        val file = backup("http://tv.example", choices = ""","hidden_groups":{"t":"s","v":${hide(1, 2)}},"hidden_groups_p2":{"t":"s","v":${hide(1, 2, 3, 4, 5, 6, 7, 8, 9)}},"parental_pin":{"t":"str","v":"1234"},"locked_groups":{"t":"s","v":${hide(5)}}""")
        assertEquals("Synced 2800 channels in 7 groups. Left out 2 hidden in Nuvio", tv.importBackup(file))
        assertEquals(listOf(1, 2), settings.current().nuvioProfiles)
        settings.update { it.copy(nuvioProfile = 2) }; tv.refresh(force = true)
        assertEquals(listOf("Group 0"), tv.groups.first().map { it.name })
        settings.update { it.copy(showHiddenTv = true) }; tv.refresh(force = true)
        assertEquals((0..9).filter { it != 5 }.map { "Group $it" }, tv.groups.first().map { it.name })
    }

    @Test fun `groups come from the plain playlist when the group list is refused`() = runBlocking {
        provider = { url ->
            when {
                url.queryParameter("action") == "get_live_categories" -> 500 to ""
                url.encodedPath == "/get.php" -> 200 to "#EXTM3U\n#EXTINF:-1 group-title=\"Sport\",Sport One\nhttp://x/me/p/9\n#EXTINF:-1 group-title=\"News\",News\nhttp://x/live/me/p/10.ts\n"
                else -> good(url)
            }
        }
        assertEquals("Synced 2 channels in 2 groups", tv.importBackup(backup("http://tv.example")))
        assertEquals("Sport", tv.search("Sport One", null, false).single().groupName)
    }

    /** A provider's raw list, tidied up in Nuvio: its groups hidden, own groups made from them, and everything renamed. */
    private fun raw(url: HttpUrl): Pair<Int, String> = when (url.queryParameter("action")) {
        "get_live_categories" -> 200 to """[{"category_id":"1","category_name":"UK| ENTERTAINMENT"},{"category_id":"2","category_name":"UK| SKY"},{"category_id":"3","category_name":"CS| CHRISTMAS"}]"""
        "get_live_streams" -> 200 to """[{"stream_id":1,"name":"UK: BBC ONE FHD","epg_channel_id":"bbc1.uk","category_id":"1"},{"stream_id":2,"name":"UK: BBC TWO FHD","epg_channel_id":"bbc2.uk","category_id":"1"},
            {"stream_id":3,"name":"UK: SKY ARTS HD","category_id":"2"},{"stream_id":4,"name":"UK: SKY ATLANTIC HD","stream_icon":"http://x/a.png","category_id":"2"},{"stream_id":5,"name":"CS: Elf","category_id":"3"}]"""
        else -> good(url)
    }

    private fun tidy(suffix: String = "", sky: String = "Sky Arts"): String {
        fun text(value: String) = """{"t":"str","v":${org.json.JSONObject.quote(value)}}"""
        fun spot(key: String, group: String) = "\"p1|$key\\ncopy:$group\""
        val groups = """[{"id":"custom:g","name":"General","keys":[${spot("bbc1.uk|UK: BBC ONE FHD", "custom:g")},${spot("bbc2.uk|UK: BBC 2 old name", "custom:g")}]},
            {"id":"custom:s","name":"Sky","keys":[${spot("|UK: SKY ATLANTIC HD", "custom:s")},${spot("|UK: SKY ARTS HD", "custom:s")},"p1||Gone"]}]"""
        return ""","custom_groups$suffix":${text(groups)},"hidden_groups$suffix":{"t":"s","v":["UK| ENTERTAINMENT","UK| SKY"]},"group_order$suffix":${text("""["custom:s","custom:g"]""")},
            "favorites$suffix":${text("[${spot("bbc1.uk|UK: BBC ONE FHD", "custom:g")}]")},"group_names":${text("""{"CS| CHRISTMAS":"Christmas"}""")},
            "channel_names":${text("""{"p1|bbc1.uk|UK: BBC ONE FHD":"BBC One","p1|bbc2.uk|UK: BBC 2 old name":"BBC Two",${spot("|UK: SKY ARTS HD", "custom:s")}:"$sky"}""")},
            "channel_logos":${text("""{"p1|bbc1.uk|UK: BBC ONE FHD":"http://x/one.png"}""")},"name_removals":${text("UK, HD")}"""
    }

    @Test fun `groups, names, logos and order made in Nuvio come across`() = runBlocking {
        provider = ::raw
        val said = tv.importBackup(backup("http://tv.example", choices = tidy()))
        assertEquals("Synced 5 channels in 3 groups, 2 of them your own\n1 of the channels in your groups aren't in your provider's list any more", said)
        assertEquals(listOf("Sky", "Christmas", "General"), tv.groups.first().map { it.name })
        assertEquals(listOf("SKY ATLANTIC", "Sky Arts"), tv.search("", "Sky", false).map { it.name })
        val general = tv.search("", "General", false)
        assertEquals(listOf("BBC One", "BBC Two"), general.map { it.name })
        assertEquals("http://x/one.png", general[0].logo)
        assertEquals("Opened by the provider's own key", "p1|bbc1.uk|UK: BBC ONE FHD", general[0].link)
        assertEquals(listOf("BBC One"), tv.search("", null, true).map { it.name })
        assertEquals("BBC One", tv.homeChannels().first().first().name)
    }

    @Test fun `a new export shows without asking the provider again, and keeps stars added here`() = runBlocking {
        provider = ::raw
        tv.importBackup(backup("http://tv.example", choices = tidy()))
        tv.toggleFavourite(tv.search("Sky Arts", null, false).single())
        val before = asked.count { "xmltv" !in it.encodedPath }
        backup("http://tv.example", choices = tidy(sky = "Arts!"))
        tv.refresh()
        assertEquals(before, asked.count { "xmltv" !in it.encodedPath })
        assertEquals(listOf("SKY ATLANTIC", "Arts!"), tv.search("", "Sky", false).map { it.name })
        assertEquals(setOf("BBC One", "Arts!"), tv.search("", null, true).map { it.name }.toSet())
    }

    @Test fun `the profile that made the groups is used without asking, and sharing rules are followed`() = runBlocking {
        provider = ::raw
        tv.importBackup(backup("http://tv.example", choices = tidy("_p3")))
        assertEquals(3, settings.current().nuvio.profile)
        assertEquals(listOf("Sky", "Christmas", "General"), tv.groups.first().map { it.name })
        val policy = org.json.JSONObject.quote("""{"version":1,"policy":{"version":1,"all":["live/custom_groups","live/group_order","live/hidden_groups"],"individual":[]},"values":{}}""")
        tv.importBackup(backup("http://tv.example", choices = tidy("_all") + ""","settings_sharing_device_v1":{"t":"str","v":$policy}"""))
        assertEquals(listOf("Sky", "Christmas", "General"), tv.groups.first().map { it.name })
    }

    @Test fun `names are tidied like Nuvio's`() {
        val terms = NameCleaner.terms("USA, UK, HD, 4K")
        mapOf("UK: Sky Arts HD" to "Sky Arts", "|USA| ESPN" to "ESPN", "USA Network" to "USA Network", "4KIDS" to "4KIDS", "XHD" to "XHD", "HD" to "HD", "Sky (UK)" to "Sky").forEach { (from, to) ->
            assertEquals(to, NameCleaner.remove(from, terms))
        }
        mapOf("UK: Sky Arts" to "Sky Arts", "[FR] Canal+" to "Canal+", "ESPN (US)" to "ESPN", "US Open" to "US Open", "France 24" to "France 24", "Sky: Arts" to "Sky: Arts").forEach { (from, to) ->
            assertEquals(to, NameCleaner.dropCountry(from))
        }
    }
}
