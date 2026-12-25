package com.leumas.launcher.data.media

import android.content.Context
import android.net.Uri
import android.util.Log
import android.util.Xml
import com.leumas.launcher.data.art.Pace
import com.leumas.launcher.data.art.WikidataApi
import com.leumas.launcher.data.settings.Follow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import retrofit2.HttpException
import java.io.IOException
import java.io.InputStream
import java.time.OffsetDateTime
import java.util.concurrent.ConcurrentHashMap

/** A subject to be shown videos about, with channels to start from until there's something to go by. */
enum class VideoTopic(val label: String, val channels: List<String>) {
    TECH("Tech", listOf("UCBJycsmduvYEL83R_U4JriQ", "UCXuqSBlHAE6Xw-yeJA0Tunw", "UCMiJRAwDNSNzuYeN2uWa0pA", "UCddiUEpeqJcYeBxX1IVBKvQ")),
    FOOTBALL("Football", listOf("UCNAf1k0yIjyGu3k9BwAg3lg", "UCZ7wY7MRDSygp63HIEfdQZA", "UClhp9g6TPiqCTOlcw0ROfNg", "UCG5qGWdu8nIRZqJ_GgDwQ-w")),
    FILM("Film and TV", listOf("UCi8e0iOVk1fEOogdfu4YgfA", "UCWOA1ZGywLbqmigxE4Qlvuw", "UCjmJDM5pRKbUlVIzDYYWb6g", "UC2iUwfYi_1FCGGqhOUNx-iA")),
    GAMING("Gaming", listOf("UCKy1dAqELo0zrOtPkf0eTMw", "UC-2Y8dQb0S6DtpxNgAKoJKA", "UCjBp_7RuDBUYbd1LegWEJ8g", "UCNvzD7Z-g64bPXxGzaQaa4g")),
    SCIENCE("Science", listOf("UCHnyfMqiRRG1u-2MsSQLbXA", "UCsXVk37bltHxD1rDPwtNM8Q", "UC6107grRI4m0o2-emgoDnAA", "UCAuUUnT6oDeKwE6v1NGQxug")),
    CARS("Cars and F1", listOf("UCjOl2AUblVmg2rA_cRgZkFg", "UCUhFaUpnq31m6TNX2VKVSVA", "UCB_qr75-ydFVKSF9Dmo6izg")),
    COMEDY("Comedy", listOf("UCqFzWxSCi39LnW1JKFR3efg", "UCCj956IF62FbT7Gouszaj9w")),
    FOOD("Food", listOf("UChBEbMKI1eCcejTtmI32UEw", "UCpSgg_ECBj25s9moCDfSTsA", "UCJHA_jMfCvEnv-3kRjTCQXw", "UCIEv3lZ_tNXHzL3ox-_uUGQ")),
    FITNESS("Fitness", listOf("UCFKE7WVJfvaHW5q283SxchA", "UCe0TLA0EsQbE-MjuHXevj2A", "UCAxW1XT0iEJo0TYlRfn6rYQ")),
    MUSIC("Live music", listOf("UC-FQUIVQ-bZiefzBiQAa8Fw", "UC4eYXhJI4-7wSWc8UNRwD4A", "UC2Qw1dzXDBAZPwS7zm37g8g")),
    NEWS("News", listOf("UC16niRr50-MSBwiO3YDb3RA", "UCoMdktPbSTixAyNGwb-UYkQ", "UCTrQ7HXWRRxr7OsOtodr2_w")),
}

/** A video watched in MeeTube, as far as it says. */
data class Watched(val title: String, val channel: String)

/** What the videos are chosen from: channels followed here, channels watched (latest first), teams, and subjects. */
data class VideoTaste(
    val follows: List<Follow> = emptyList(), val watched: List<Watched> = emptyList(), val clubs: List<String> = emptyList(), val topics: Set<VideoTopic> = emptySet(),
)

/**
 * Videos to watch in MeeTube. It keeps its own recommendations to itself, so these are made here: the latest from
 * channels followed or watched, the clubs followed and chosen subjects, read from YouTube's public feed of each channel.
 */
class UploadsRepository(context: Context, private val http: OkHttpClient, private val wikidata: WikidataApi) {
    private val _videos = MutableStateFlow<List<MeeTubeItem>>(emptyList())
    val videos: StateFlow<List<MeeTubeItem>> = _videos
    private class Feed(val at: Long, val videos: List<MeeTubeItem>)
    private val feeds = ConcurrentHashMap<String, Feed>()
    /** Channel ids by name. Blank when there's none to be found. */
    private val known = context.getSharedPreferences("channels", Context.MODE_PRIVATE)
    private val wikiPace = Pace(1_500)

    /** Shows what's quick to find first, then adds the channels that have to be looked up by name. */
    suspend fun refresh(taste: VideoTaste, now: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        val names = taste.watched.map { it.channel }.groupingBy { it }.eachCount()
        val often = names.keys.sortedByDescending { names.getValue(it) }.take(12)
        fun known() = buildMap {
            taste.topics.flatMap { it.channels }.forEach { put(it, 0) }
            taste.clubs.mapNotNull { known.getString("club:$it", null)?.ifBlank { null } }.forEach { put(it, 4) }
            often.forEach { name -> known.getString(name, null)?.ifBlank { null }?.let { put(it, 5 + minOf(names.getValue(name), 4)) } }
            taste.follows.forEach { put(it.id, 7) }
        }
        suspend fun show(channels: Map<String, Int>) {
            load(channels.keys, now)
            _videos.value = mix(channels.mapNotNull { (id, liked) -> feeds[id]?.let { it.videos to liked } }, taste.watched.map { it.title }.toSet(), now)
        }
        val first = known()
        show(first)
        for (club in taste.clubs.take(6)) learn("club:$club") { clubChannel(club) }
        for (name in often) learn(name) { channelNamed(name) }
        val all = known()
        if (all != first) show(all)
    }

    private suspend fun load(ids: Set<String>, now: Long) = coroutineScope {
        val few = Semaphore(6)
        ids.filter { id -> feeds[id].let { it == null || now - it.at > 25 * 60_000 } }.map { id ->
            async { few.withPermit { feed(id)?.let { feeds[id] = Feed(now, it.second) } } }
        }.awaitAll()
    }

    /** Remembers the answer, "none" included; asks again another day if the service couldn't say. */
    private suspend fun learn(key: String, find: suspend () -> String?) {
        if (known.contains(key)) return
        try {
            known.edit().putString(key, find().orEmpty()).apply()
        } catch (e: IOException) {
            Log.w("Uploads", "A channel couldn't be looked up: ${e.message}")
        } catch (e: HttpException) {
            if (e.code() == 429 || e.code() == 403) wikiPace.tooMany()
        } catch (e: SerializationException) {
            Log.w("Uploads", "Wikidata sent an unexpected reply")
        }
    }

    /** The channel with exactly this name: its address is often the name itself, else Wikidata may know it. */
    private suspend fun channelNamed(name: String): String? {
        fun same(id: String) = get(feedLink(id), ::parse)?.first?.let { plain(it) == plain(name) } == true
        val handle = name.filter { it.isLetterOrDigit() || it in "._-" }
        if (handle.length >= 3) get("https://www.youtube.com/@" + Uri.encode(handle)) { it.bufferedReader().readText() }
            ?.let { CANONICAL.find(it)?.groupValues?.get(1) }?.takeIf(::same)?.let { return it }
        return wikiChannels("$name haswbstatement:P2397").firstOrNull(::same)
    }

    /** A football club's own channel. Only clubs count, as there are plenty of other Chelseas. */
    private suspend fun clubChannel(name: String): String? = wikiChannels("$name haswbstatement:P31=Q476028 haswbstatement:P2397").firstOrNull()

    private suspend fun wikiChannels(query: String): List<String> {
        wikiPace.await()
        val entity = wikidata.search(query).query?.search?.firstOrNull()?.title ?: return emptyList()
        wikiPace.await()
        return wikidata.claims(entity).claims["P2397"].orEmpty().filter { (it["rank"] as? JsonPrimitive)?.contentOrNull != "deprecated" }
            .mapNotNull { claim -> (((claim["mainsnak"] as? JsonObject)?.get("datavalue") as? JsonObject)?.get("value") as? JsonPrimitive)?.contentOrNull }
            .filter(ID::matches).take(4)
    }

    /** Finds the channel behind a link, @name or id. Null when there isn't one. */
    @Throws(IOException::class)
    suspend fun find(text: String): Follow? = withContext(Dispatchers.IO) {
        val words = text.trim()
        val given = ID.find(words)?.value
        val handle = if (given != null) null else HANDLE.find(words)?.value ?: "@$words".takeIf { HANDLE.matches(it) } ?: return@withContext null
        val id = given ?: get("https://www.youtube.com/$handle") { it.bufferedReader().readText() }?.let { page -> CANONICAL.find(page)?.groupValues?.get(1) }
            ?: return@withContext null
        // YouTube's feeds are sometimes down for a while. The page has already shown the channel exists.
        val name = try { get(feedLink(id), ::parse)?.first } catch (e: IOException) { handle ?: throw e }
        name?.let { Follow(id, it) }
    }

    private fun feed(id: String): Pair<String, List<MeeTubeItem>>? = try {
        get(feedLink(id), ::parse)
    } catch (e: IOException) {
        null
    }

    // Without "Android" in the name, or YouTube sends its mobile site, which has no channel id in it.
    private fun <T> get(link: String, read: (InputStream) -> T): T? = http.newCall(Request.Builder().url(link).header("User-Agent", "LeumasLauncher").build()).execute().use { r ->
        when {
            r.isSuccessful -> read(r.body.byteStream())
            r.code == 404 -> null
            else -> throw IOException("YouTube answered ${r.code}")
        }
    }

    companion object {
        private const val DAY = 86_400_000L
        private val ID = Regex("UC[A-Za-z0-9_-]{22}")
        private val HANDLE = Regex("@[\\p{L}\\p{N}._-]{3,}")
        private val CANONICAL = Regex("<link rel=\"canonical\" href=\"https://www\\.youtube\\.com/channel/(UC[A-Za-z0-9_-]{22})\"")
        private fun feedLink(id: String) = "https://www.youtube.com/feeds/videos.xml?channel_id=$id"

        private fun plain(name: String) = name.lowercase().filter { it.isLetterOrDigit() }

        /**
         * Newest first, but a well-liked channel's videos count as newer, and each further video from the same channel
         * as older, so no single one fills the row. Leaves out Shorts and what's been watched.
         */
        fun mix(channels: List<Pair<List<MeeTubeItem>, Int>>, watched: Set<String>, now: Long): List<MeeTubeItem> = channels.flatMap { (videos, liked) ->
            videos.filter { !it.short && it.title !in watched && it.published > now - 45 * DAY }.sortedByDescending { it.published }.take(6)
                .mapIndexed { i, video -> video to (now - video.published) / DAY.toDouble() + i * 3 - liked }
        }.sortedBy { it.second }.map { it.first }.distinctBy { it.videoId }.take(30)

        /** A channel's name and its latest videos. */
        fun parse(input: InputStream): Pair<String, List<MeeTubeItem>> = try {
            val xml = Xml.newPullParser().apply { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false); setInput(input, null) }
            var channel = ""
            val videos = ArrayList<MeeTubeItem>()
            var entry = false
            var id = ""; var title = ""; var at = 0L; var short = false
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType == XmlPullParser.START_TAG) when (xml.name) {
                    "entry" -> { entry = true; id = ""; title = ""; at = 0; short = false }
                    "title" -> if (entry) title = xml.nextText() else channel = xml.nextText()
                    "yt:videoId" -> id = xml.nextText()
                    "link" -> if (entry && "/shorts/" in xml.getAttributeValue(null, "href").orEmpty()) short = true
                    "published" -> xml.nextText().let { t -> if (entry) at = runCatching { OffsetDateTime.parse(t).toInstant().toEpochMilli() }.getOrDefault(0) }
                } else if (xml.eventType == XmlPullParser.END_TAG && xml.name == "entry") {
                    entry = false
                    if (id.isNotBlank()) videos += MeeTubeItem(id, title, channel, "https://i.ytimg.com/vi/$id/hq720.jpg", at, short)
                }
            }
            channel to videos
        } catch (e: XmlPullParserException) {
            throw IOException("Not a channel feed", e)
        }
    }
}
