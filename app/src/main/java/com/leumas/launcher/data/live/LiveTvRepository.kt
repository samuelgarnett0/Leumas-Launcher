package com.leumas.launcher.data.live

import android.content.Context
import android.net.Uri
import android.util.Log
import com.leumas.launcher.data.db.ChannelEntity
import com.leumas.launcher.data.db.ProgrammeEntity
import com.leumas.launcher.data.db.TvDao
import com.leumas.launcher.data.db.TvSourceEntity
import com.leumas.launcher.data.settings.SettingsStore
import com.leumas.launcher.data.settings.tvGroups
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.UUID

/** Live channels and what's on, from the same playlists Nuvio + IPTV uses. */
class LiveTvRepository(
    private val context: Context,
    http: OkHttpClient,
    private val dao: TvDao,
    private val settings: SettingsStore,
) {
    private val tv = TvHttp(http)
    private val xtream = XtreamClient(tv)
    val sources = dao.observeSources()
    val channelCount = dao.observeCount()
    fun homeChannels() = dao.observeHome(HOME_CHANNELS)
    fun programmes(now: Long) = dao.observeProgrammes(now, now + 3 * HOUR)
    val groups = dao.observeGroupList()
    fun channelsIn(groups: List<String>) = if (groups.isEmpty()) flowOf(emptyList()) else dao.observeGroups(groups, HOME_CHANNELS)
    suspend fun search(query: String, group: String?, starred: Boolean) = dao.search(query, group, starred)

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private val lock = Mutex()

    /** Reads the backup, keeps permission to read it again, and loads its channels. The result is shown to the user. */
    suspend fun importBackup(uri: Uri): String = withContext(Dispatchers.IO) {
        val backup = readBackup(uri) ?: return@withContext "That isn't a Nuvio + IPTV backup file"
        if (backup.sources.isEmpty()) return@withContext "That backup has no M3U or Xtream playlists in it"
        settings.update { it.copy(nuvioBackupUri = uri.toString(), nuvioBackupStamp = 0) }
        refresh(force = true)
        val failed = dao.sources().filter { it.synced && it.error != null }
        buildString {
            val (channels, groups) = dao.count() to dao.observeGroupList().first().size
            append("Synced $channels channel${if (channels == 1) "" else "s"} in $groups group${if (groups == 1) "" else "s"}")
            val hidden = settings.current().hiddenTvGroups
            if (hidden > 0) append(". Left out $hidden hidden in Nuvio")
            failed.forEach { append("\n${it.name}: ${it.error}") }
            if (backup.skipped > 0) append("\n${backup.skipped} more of a type the launcher can't read")
        }
    }

    private suspend fun readBackup(uri: Uri): NuvioBackup? = runCatching {
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
    }.getOrNull()?.let { NuvioBackup.parse(it, settings.current().nuvioProfile) }

    /** Adds a playlist link; null when it worked, else why not. */
    suspend fun addPlaylist(url: String, guide: String): String? = add(source("Playlist", guide).copy(m3uUrl = url.trim()))

    /** Signs in to an account with a server, username and password; null when it worked, else why not. */
    suspend fun signIn(server: String, user: String, password: String): String? {
        val base = XtreamClient.server(server) ?: return "That server address isn't valid"
        return add(source(base.substringAfter("://"), "").copy(xtreamServer = base, xtreamUser = user.trim(), xtreamPass = password.trim()))
    }

    private fun source(name: String, guide: String) = TvSourceEntity(
        id = UUID.randomUUID().toString(), name = name, m3uUrl = "", xtreamServer = "", xtreamUser = "", xtreamPass = "",
        userAgent = "", epgUrl = guide.trim(), synced = false,
    )

    private suspend fun add(source: TvSourceEntity): String? {
        dao.putSource(source)
        refresh(force = true)
        // Gone already when Nuvio's backup turned out to bring the same account.
        val problem = dao.sources().firstOrNull { it.id == source.id }?.error ?: return null
        removeSource(source.id)
        return problem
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
        val keys = ChannelKeys() // shared, as in Nuvio + IPTV: a repeat in a second playlist gets "#2" too
        // A newly exported backup brings its own favourites and recents; between exports, what was
        // changed in the launcher stands.
        val stamp = backup?.hashCode() ?: 0
        val newBackup = backup != null && stamp != saved.nuvioBackupStamp
        val favourites = (if (newBackup) backup!!.favourites else dao.favouriteKeys()).order()
        val recents = (if (newBackup) backup!!.recents else dao.recentKeys()).order()
        val stale = force || newBackup || dao.count() == 0 || sources.any { now - it.lastUpdated > 12 * HOUR }
        val embeddedGuides = ArrayList<String>()
        val leftOut = HashSet<String>()
        if (stale) for (source in sources) {
            try {
                val (entries, guides) = load(source)
                embeddedGuides += guides
                val several = sources.size > 1
                val rows = entries.mapIndexedNotNull { i, e ->
                    fun within(groups: Set<String>) = e.group in groups || (several && "${source.id}::${e.group}" in groups)
                    val key = keys.next(source.id, e.tvgId, e.name)
                    val locked = backup != null && within(backup.lockedGroups)
                    val hidden = backup != null && !saved.showHiddenTv && (within(backup.hiddenGroups).also { if (it) leftOut += e.group } || key in backup.hiddenChannels)
                    val favourite = favourites[key] ?: -1
                    val adult = favourite < 0 && ADULT.containsMatchIn(e.group)
                    if (locked || hidden || adult) return@mapIndexedNotNull null
                    ChannelEntity(
                        key = key, sourceId = source.id, name = e.name, logo = e.logo, groupName = e.group, tvgId = e.tvgId,
                        position = i, favourite = favourite, recent = recents[key] ?: -1,
                    )
                }
                dao.replaceChannels(source.id, rows)
                dao.putSource(source.copy(lastUpdated = now, error = if (entries.isEmpty()) "There are no live channels in it." else null))
            } catch (e: IOException) {
                Log.w(TAG, "Playlist failed: ${e.javaClass.simpleName}") // never the link: it holds the login
                dao.putSource(source.copy(error = SourceProblem.of(e)))
            } catch (e: IllegalStateException) {
                dao.putSource(source.copy(error = SourceProblem.of(e)))
            }
        }
        // An account signed in to here gives way to the same one from Nuvio, whose channels open directly.
        val (synced, own) = dao.sources().filter { it.xtreamServer.isNotBlank() }.partition { it.synced }
        for (mine in own) if (synced.any { it.error == null && it.lastUpdated > 0 && it.xtreamUser.trim() == mine.xtreamUser && mine.xtreamServer in XtreamClient.servers(it) }) removeSource(mine.id)
        if (stale) settings.update { it.copy(hiddenTvGroups = leftOut.size) }
        if (backup != null && backup.profiles != saved.nuvioProfiles) settings.update { it.copy(nuvioProfiles = backup.profiles) }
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

    /** Fetches listings again, for channels newly put on the home screen. */
    suspend fun refreshGuide() { lastGuide = 0; refresh() }

    private fun load(source: TvSourceEntity): Pair<List<M3uEntry>, List<String>> {
        if (source.xtreamServer.isNotBlank()) return xtream.channels(source) to emptyList()
        return tv.open(source.m3uUrl, source.userAgent) { M3uParser.parse(it.bufferedReader()) }.let { it.entries to it.guideUrls }
    }

    private suspend fun loadGuide(sources: List<TvSourceEntity>, embedded: List<String>, now: Long) {
        val shown = homeChannels().first() + channelsIn(settings.current().rows.tvGroups).first()
        val wanted = (dao.savedGuideIds() + shown.mapNotNull { it.tvgId }).mapTo(HashSet()) { it.trim().lowercase() }
        if (wanted.isEmpty()) return
        val links = sources.flatMap { s ->
            listOfNotNull(s.epgUrl.ifBlank { null }?.let { it to "" }, if (s.xtreamServer.isNotBlank()) XtreamClient.guide(s)?.let { it to s.userAgent } else null)
        } + embedded.map { it to "" }
        dao.dropOldProgrammes(now)
        for ((link, agent) in links.distinct()) {
            try {
                tv.open(link, agent) { input ->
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

    private companion object {
        const val TAG = "LiveTv"
        const val HOUR = 3_600_000L
        const val HOME_CHANNELS = 30
        val ADULT = Regex("\\b(adults?|xxx|18\\+|porn)", RegexOption.IGNORE_CASE)
    }
}
