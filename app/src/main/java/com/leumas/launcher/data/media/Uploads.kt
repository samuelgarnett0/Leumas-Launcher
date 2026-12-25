package com.leumas.launcher.data.media

import android.util.Xml
import com.leumas.launcher.data.settings.Follow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.io.InputStream
import java.time.OffsetDateTime

/** New videos from the channels followed here, read from YouTube's public feed of each channel. */
class UploadsRepository(private val http: OkHttpClient) {
    private val _videos = MutableStateFlow<List<MeeTubeItem>>(emptyList())
    val videos: StateFlow<List<MeeTubeItem>> = _videos
    private var last = emptyMap<String, List<MeeTubeItem>>()

    suspend fun refresh(follows: List<Follow>, now: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        last = coroutineScope {
            follows.map { f -> async { f.id to (feed(f.id)?.second ?: last[f.id].orEmpty()) } }.awaitAll()
        }.toMap()
        _videos.value = last.values.flatten().filter { it.published > now - 21 * 86_400_000L }.sortedByDescending { it.published }.take(24)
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
        private val ID = Regex("UC[A-Za-z0-9_-]{22}")
        private val HANDLE = Regex("@[\\p{L}\\p{N}._-]{3,}")
        private val CANONICAL = Regex("<link rel=\"canonical\" href=\"https://www\\.youtube\\.com/channel/(UC[A-Za-z0-9_-]{22})\"")
        private fun feedLink(id: String) = "https://www.youtube.com/feeds/videos.xml?channel_id=$id"

        /** A channel's name and its latest videos. */
        fun parse(input: InputStream): Pair<String, List<MeeTubeItem>> = try {
            val xml = Xml.newPullParser().apply { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false); setInput(input, null) }
            var channel = ""
            val videos = ArrayList<MeeTubeItem>()
            var entry = false
            var id = ""; var title = ""; var at = 0L
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType == XmlPullParser.START_TAG) when (xml.name) {
                    "entry" -> { entry = true; id = ""; title = ""; at = 0 }
                    "title" -> if (entry) title = xml.nextText() else channel = xml.nextText()
                    "yt:videoId" -> id = xml.nextText()
                    "published" -> xml.nextText().let { t -> if (entry) at = runCatching { OffsetDateTime.parse(t).toInstant().toEpochMilli() }.getOrDefault(0) }
                } else if (xml.eventType == XmlPullParser.END_TAG && xml.name == "entry") {
                    entry = false
                    if (id.isNotBlank()) videos += MeeTubeItem(id, title, channel, "https://i.ytimg.com/vi/$id/hq720.jpg", at)
                }
            }
            channel to videos
        } catch (e: XmlPullParserException) {
            throw IOException("Not a channel feed", e)
        }
    }
}
