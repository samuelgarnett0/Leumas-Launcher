package com.leumas.launcher

import com.leumas.launcher.data.live.ChannelKeys
import com.leumas.launcher.data.live.EspnEvent
import com.leumas.launcher.data.live.GameState
import com.leumas.launcher.data.live.LEAGUES
import com.leumas.launcher.data.live.M3uParser
import com.leumas.launcher.data.live.NuvioBackup
import com.leumas.launcher.data.live.LinkPatterns
import com.leumas.launcher.data.live.Scoreboard
import com.leumas.launcher.data.live.SportsRepository
import com.leumas.launcher.data.live.SportsRepository.Companion.toFixture
import com.leumas.launcher.data.live.XmltvParser
import com.leumas.launcher.data.db.ProgrammeEntity
import com.leumas.launcher.data.media.MeeTubeConnector
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LiveTvTest {
    @Test fun `playlist keeps live channels and leaves films out`() {
        val list = M3uParser.parse(
            """
            #EXTM3U url-tvg="https://guide.example/a.xml.gz,https://guide.example/b.xml"
            #EXTINF:-1 tvg-id="sport1.uk" tvg-logo="https://x/l.png" group-title="Sport;UK",Sport One, HD
            http://host/live/u/p/1.ts|User-Agent=VLC
            #EXTINF:-1 group-title="Films",A Film
            http://host/movie/u/p/2.mkv
            #EXTINF:-1,News
            #EXTGRP:News
            http://host/3.m3u8
            """.trimIndent().reader().buffered(),
        )
        assertEquals(listOf("Sport One, HD", "News"), list.entries.map { it.name })
        assertEquals(listOf("Sport", "News"), list.entries.map { it.group })
        assertEquals("sport1.uk", list.entries[0].tvgId)
        assertEquals(2, list.guideUrls.size)
    }

    @Test fun `channel keys and links match Nuvio's`() {
        val keys = ChannelKeys()
        assertEquals("p1|a.uk|One", keys.next("p1", "a.uk", "One"))
        assertEquals("p1|a.uk|One#2", keys.next("p1", "a.uk", "One"))
        assertEquals("p1||Two", keys.next("p1", null, "Two"))
        assertEquals("nuvio://livetv/channel?key=p1%7Ca.uk%7COne%232", (LinkPatterns.known("com.nuvio.livetv.mobile").channel + android.net.Uri.encode("p1|a.uk|One#2")))
        assertEquals("nuvio://livetv/sports?event=espn%3Asoccer%2Feng.1%3A7", (LinkPatterns.known("com.nuvio.livetv.mobile").game + android.net.Uri.encode("espn:soccer/eng.1:7")))
    }

    @Test fun `backup file gives playlists, favourites and private groups`() {
        val backup = NuvioBackup.parse(
            """{"format":1,"savedAt":1,"deviceId":"d","device":"Fold","data":{
              "playlists":{"t":"str","v":"[{\"id\":\"p1\",\"name\":\"Home\",\"url\":\"http://h/list.m3u\",\"enabled\":true},{\"id\":\"p2\",\"name\":\"X\",\"url\":\"\",\"xtreamServer\":\"http://s:80\",\"xtreamUsername\":\"u\",\"xtreamPassword\":\"p\"},{\"id\":\"p3\",\"name\":\"Portal\",\"url\":\"http://z\",\"sourceType\":\"stalker\"}]"},
              "epg_sources":{"t":"str","v":"[{\"id\":\"e\",\"url\":\"http://h/guide.xml\",\"enabled\":true}]"},
              "favorites":{"t":"str","v":"[\"p1|a|One\\np1::Sport\",\"p1|b|Two\"]"},
              "hidden_groups":{"t":"s","v":["Kids"]},"parental_pin":{"t":"str","v":"1234"},"locked_groups":{"t":"str","v":"[\"Locked\"]"}}}""",
        )!!
        assertEquals(listOf("p1", "p2"), backup.sources.map { it.id })
        assertEquals("http://h/guide.xml", backup.sources[0].epgUrl)
        assertEquals(1, backup.skipped)
        assertEquals(listOf("p1|a|One\np1::Sport", "p1|b|Two"), backup.favourites)
        assertEquals(setOf("Kids"), backup.setup.hiddenGroups)
        assertEquals(setOf("Locked"), backup.setup.lockedGroups)
        assertNull(NuvioBackup.parse("not json"))
        assertNull(NuvioBackup.parse("""{"data":{"other":{"t":"b","v":true}}}"""))
    }

    @Test fun `guide keeps only wanted channels and hours, in the right time zone`() {
        val at = XmltvParser.parseTime("20261224190000 +0100")!!
        assertEquals(XmltvParser.parseTime("20261224180000 +0000"), at)
        val found = ArrayList<ProgrammeEntity>()
        XmltvParser.parse(
            """<tv><channel id="A.uk"><display-name>A</display-name></channel>
               <programme start="20261224190000 +0100" stop="20261224200000 +0100" channel="A.uk"><title>The Match</title><desc>x</desc><icon src="http://i/1.jpg"/></programme>
               <programme start="20261224190000 +0100" stop="20261224200000 +0100" channel="B.uk"><title>Other</title></programme>
               <programme start="20261225190000 +0100" stop="20261225200000 +0100" channel="A.uk"><title>Later</title></programme></tv>""".byteInputStream(),
            setOf("a.uk"), at, at + 3_600_000L, found::add,
        )
        assertEquals(listOf("The Match"), found.map { it.title })
        assertEquals("http://i/1.jpg", found[0].icon)
    }

    @Test fun `scoreboard becomes fixtures with Nuvio's ids`() {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
        val event: EspnEvent = json.decodeFromString<Scoreboard>(
            """{"events":[{"id":"77","date":"2026-12-26T15:00Z","name":"Spurs at Arsenal","status":{"type":{"state":"in","shortDetail":"63'"}},
               "competitions":[{"venue":{"fullName":"Emirates"},"competitors":[
               {"homeAway":"home","score":"2","team":{"displayName":"Arsenal","color":"e20520","logo":"http://l"}},
               {"homeAway":"away","score":"1","team":{"displayName":"Tottenham Hotspur","shortDisplayName":"Spurs"}}]}]}]}""",
        ).events[0]
        val game = event.toFixture(LEAGUES.first { it.id == "soccer/eng.1" })!!
        assertEquals("espn:soccer/eng.1:77", game.nuvioId)
        assertEquals("Arsenal v Spurs", game.title)
        assertEquals(GameState.LIVE, game.state)
        assertEquals("2", game.first?.score)
        val soon = game.copy(espnId = "1", state = GameState.UPCOMING, start = game.start + 1)
        assertEquals(listOf("77", "1"), SportsRepository.arrange(listOf(soon, game), game.start).map { it.espnId })
    }

    @Test fun `MeeTube items give a video id and a full-size picture`() {
        assertEquals("dQw4w9WgXcQ", MeeTubeConnector.videoId("rec#dQw4w9WgXcQ"))
        assertNull(MeeTubeConnector.videoId("mix"))
        val wrapped = android.net.Uri.Builder().scheme("content").authority("io.yash.meetube.carart").appendPath("https://lh3.googleusercontent.com/abc=w60-h60-l90-rj").build()
        assertEquals("https://lh3.googleusercontent.com/abc=w1080-h1080-l90-rj", MeeTubeConnector.artLink(wrapped))
    }
}
