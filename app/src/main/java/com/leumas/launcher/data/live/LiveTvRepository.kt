package com.leumas.launcher.data.live

import android.content.Context
import android.net.Uri
import android.util.JsonReader
import android.util.JsonToken
import android.util.Log
import com.leumas.launcher.data.db.ChannelEntity
import com.leumas.launcher.data.db.ProgrammeEntity
import com.leumas.launcher.data.db.TvDao
import com.leumas.launcher.data.db.TvSourceEntity
import com.leumas.launcher.data.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.zip.GZIPInputStream

/** Live channels and what's on, from the same playlists Nuvio + IPTV uses. */
class LiveTvRepository(
    private val context: Context,
    private val http: OkHttpClient,
    private val dao: TvDao,
    private val settings: SettingsStore,
) {
    val sources = dao.observeSources()
    val channelCount = dao.observeCount()
    fun homeChannels() = dao.observeHome(HOME_CHANNELS)
    fun programmes(now: Long) = dao.observeProgrammes(now, now + 3 * HOUR)
    suspend fun search(query: String) = dao.search(query)

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private val lock = Mutex()

    /** Reads the backup, keeps permission to read it again, and loads its channels. The result is shown to the user. */
    suspend fun importBackup(uri: Uri): String = withContext(Dispatchers.IO) {
        val backup = readBackup(uri) ?: return@withContext "That isn't a Nuvio + IPTV backup file"
        if (backup.sources.isEmpty()) return@withContext "That backup has no M3U or Xtream playlists in it"
        settings.update { it.copy(nuvioBackupUri = uri.toString(), nuvioBackupStamp = 0) }
        refresh(force = true)
        val failed = dao.sources().count { it.synced && it.error != null }
        buildString {
            append("Synced ${backup.sources.size} playlist${if (backup.sources.size == 1) "" else "s"}")
            if (backup.favourites.isNotEmpty()) append(" and ${backup.favourites.size} favourites")
            if (failed > 0) append(". $failed couldn't be loaded")
            if (backup.skipped > 0) append(". ${backup.skipped} of a type the launcher can't read")
        }
    }

    private fun readBackup(uri: Uri): NuvioBackup? = runCatching {
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
    }.getOrNull()?.let(NuvioBackup::parse)

    suspend fun addPlaylist(name: String, url: String, guide: String) {
        dao.putSource(
            TvSourceEntity(
                id = UUID.randomUUID().toString(), name = name.ifBlank { "Playlist" }, m3uUrl = url.trim(), xtreamServer = "",
                xtreamUser = "", xtreamPass = "", userAgent = "", epgUrl = guide.trim(), synced = false,
            ),
        )
        refresh(force = true)
    }

    suspend fun removeSource(id: String) {
        dao.deleteSource(id)
        dao.deleteOrphans()
    }

    suspend fun toggleFavourite(channel: ChannelEntity) =
        dao.setFavourite(channel.key, if (channel.favourite >= 0) -1 else dao.nextFavourite())

    suspend fun watched(channel: ChannelEntity) = dao.watched(channel.key)

    /** Brings channels (twice a day) and the guide (every three hours) up to date; [force] does both now. */
    suspend fun refresh(force: Boolean = false) = withContext(Dispatchers.IO) {
        lock.withLock {
            _loading.value = true
            try {
                doRefresh(force)
            } finally {
                _loading.value = false
            }
        }
    }

    private suspend fun doRefresh(force: Boolean) {
        val saved = settings.current()
        val backup = saved.nuvioBackupUri.takeIf { it.isNotBlank() }?.let { readBackup(Uri.parse(it)) }
        val before = dao.sources().associateBy { it.id }
        if (backup != null) {
            dao.replaceSynced(backup.sources.map { s -> s.copy(lastUpdated = before[s.id]?.lastUpdated ?: 0, error = before[s.id]?.error) })
        }
        val now = System.currentTimeMillis()
        val sources = dao.sources()
        val keys = ChannelKeys() // shared, as in the fork: a repeat in a second playlist gets "#2" too
        // A newly exported backup brings its own favourites and recents; between exports, what was
        // changed in the launcher stands.
        val stamp = backup?.hashCode() ?: 0
        val newBackup = backup != null && stamp != saved.nuvioBackupStamp
        val favourites = (if (newBackup) backup!!.favourites else dao.favouriteKeys()).order()
        val recents = (if (newBackup) backup!!.recents else dao.recentKeys()).order()
        val stale = force || newBackup || dao.count() == 0 || sources.any { now - it.lastUpdated > 12 * HOUR }
        val embeddedGuides = ArrayList<String>()
        if (stale) for (source in sources) {
            try {
                val (entries, guides) = load(source)
                embeddedGuides += guides
                val several = sources.size > 1
                val rows = entries.mapIndexedNotNull { i, e ->
                    val key = keys.next(source.id, e.tvgId, e.name)
                    val private = backup != null && (key in backup.hiddenChannels || e.group in backup.privateGroups ||
                        (several && "${source.id}::${e.group}" in backup.privateGroups))
                    val favourite = favourites[key] ?: -1
                    val adult = favourite < 0 && ADULT.containsMatchIn(e.group)
                    if (private || adult) return@mapIndexedNotNull null
                    ChannelEntity(
                        key = key, sourceId = source.id, name = e.name, logo = e.logo, groupName = e.group, tvgId = e.tvgId,
                        position = i, favourite = favourite, recent = recents[key] ?: -1,
                    )
                }
                dao.replaceChannels(source.id, rows)
                dao.putSource(source.copy(lastUpdated = now, error = if (rows.isEmpty()) "No live channels in it" else null))
            } catch (e: IOException) {
                Log.w(TAG, "Playlist failed: ${e.javaClass.simpleName}") // never the link: it holds the login
                dao.putSource(source.copy(error = "Couldn't be loaded"))
            } catch (e: IllegalStateException) {
                dao.putSource(source.copy(error = "Sent something that isn't a channel list"))
            }
        }
        if (newBackup) settings.update { s ->
            val leagues = LEAGUES.map { it.id }.filter { it in backup!!.leagues }
            s.copy(nuvioBackupStamp = stamp, teams = backup!!.teams.ifEmpty { s.teams }, leagues = s.leagues + leagues)
        }
        if (stale || now - lastGuide > 3 * HOUR) {
            loadGuide(sources, embeddedGuides, now)
            lastGuide = now
        }
    }

    private fun List<String>.order(): Map<String, Int> = withIndex().associate { it.value to it.index }

    private var lastGuide = 0L

    private fun load(source: TvSourceEntity): Pair<List<M3uEntry>, List<String>> {
        if (source.xtreamServer.isNotBlank()) return xtream(source) to emptyList()
        return open(source.m3uUrl, source.userAgent) { M3uParser.parse(it.bufferedReader()) }.let { it.entries to it.guideUrls }
    }

    private fun xtreamUrl(source: TvSourceEntity, file: String, action: String? = null): String {
        val base = source.xtreamServer.trim().trimEnd('/').let { if (it.startsWith("http")) it else "http://$it" }
        val url = "$base/$file".toHttpUrlOrNull() ?: throw IOException("Bad server address")
        return url.newBuilder().addQueryParameter("username", source.xtreamUser.trim()).addQueryParameter("password", source.xtreamPass.trim())
            .apply { action?.let { addQueryParameter("action", it) } }.build().toString()
    }

    private fun xtream(source: TvSourceEntity): List<M3uEntry> {
        val groups = HashMap<String, String>()
        open(xtreamUrl(source, "player_api.php", "get_live_categories"), source.userAgent) { input ->
            objects(input) { o -> o["category_id"]?.let { groups[it] = o["category_name"].orEmpty() } }
        }
        val out = ArrayList<M3uEntry>()
        open(xtreamUrl(source, "player_api.php", "get_live_streams"), source.userAgent) { input ->
            objects(input) { o ->
                val name = o["name"].orEmpty().replace("\n", " ").trim()
                if (name.isNotEmpty()) out += M3uEntry(
                    name = name,
                    tvgId = o["epg_channel_id"]?.replace("\"", "'")?.trim()?.ifEmpty { null },
                    logo = o["stream_icon"]?.trim()?.ifEmpty { null },
                    group = groups[o["category_id"]].orEmpty().split(';').first().trim().ifEmpty { "Uncategorized" },
                    url = "",
                )
            }
        }
        return out
    }

    /** Reads a big JSON array one flat object at a time. */
    private fun objects(input: InputStream, each: (Map<String, String>) -> Unit) {
        JsonReader(input.bufferedReader()).use { json ->
            json.isLenient = true
            check(json.peek() == JsonToken.BEGIN_ARRAY) { "Not a list" }
            json.beginArray()
            while (json.hasNext()) {
                val row = HashMap<String, String>()
                json.beginObject()
                while (json.hasNext()) {
                    val key = json.nextName()
                    when (json.peek()) {
                        JsonToken.STRING, JsonToken.NUMBER -> row[key] = json.nextString()
                        else -> json.skipValue()
                    }
                }
                json.endObject()
                each(row)
            }
            json.endArray()
        }
    }

    private suspend fun loadGuide(sources: List<TvSourceEntity>, embedded: List<String>, now: Long) {
        val wanted = (dao.savedGuideIds() + dao.firstGuideIds(HOME_CHANNELS)).mapTo(HashSet()) { it.trim().lowercase() }
        if (wanted.isEmpty()) return
        val links = sources.flatMap { s ->
            listOfNotNull(s.epgUrl.ifBlank { null }, if (s.xtreamServer.isNotBlank()) runCatching { xtreamUrl(s, "xmltv.php") }.getOrNull() else null)
        } + embedded
        dao.dropOldProgrammes(now)
        for (link in links.distinct()) {
            try {
                open(link, "") { input ->
                    val batch = ArrayList<ProgrammeEntity>()
                    fun flush() {
                        if (batch.isNotEmpty()) runBlocking { dao.insertProgrammes(batch.toList()) }
                        batch.clear()
                    }
                    XmltvParser.parse(input, wanted, now, now + 12 * HOUR) {
                        batch += it
                        if (batch.size >= 200) flush()
                    }
                    flush()
                }
            } catch (e: IOException) {
                Log.w(TAG, "Guide failed: ${e.javaClass.simpleName}")
            } catch (e: org.xmlpull.v1.XmlPullParserException) {
                Log.w(TAG, "Guide isn't valid XMLTV")
            }
        }
    }

    private fun <T> open(url: String, userAgent: String, read: (InputStream) -> T): T {
        val link = url.toHttpUrlOrNull() ?: throw IOException("Bad link")
        val request = Request.Builder().url(link).apply { if (userAgent.isNotBlank()) header("User-Agent", userAgent) }.build()
        return http.newCall(request).execute().use { reply ->
            if (!reply.isSuccessful) throw IOException("HTTP ${reply.code}")
            val input = BufferedInputStream(reply.body.byteStream())
            // .gz guides are often served without saying so.
            input.mark(2)
            val zipped = input.read() == 0x1f && input.read() == 0x8b
            input.reset()
            read(if (zipped) GZIPInputStream(input) else input)
        }
    }

    private companion object {
        const val TAG = "LiveTv"
        const val HOUR = 3_600_000L
        const val HOME_CHANNELS = 30
        val ADULT = Regex("\\b(adults?|xxx|18\\+|porn)", RegexOption.IGNORE_CASE)
    }
}
