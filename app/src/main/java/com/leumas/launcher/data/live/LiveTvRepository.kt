package com.leumas.launcher.data.live

import android.content.Context
import android.net.Uri
import android.util.Log
import com.leumas.launcher.data.db.ChannelEntity
import com.leumas.launcher.data.db.ProgrammeEntity
import com.leumas.launcher.data.db.TvDao
import com.leumas.launcher.data.db.TvSourceEntity
import com.leumas.launcher.data.settings.NuvioCopy
import com.leumas.launcher.data.settings.SettingsStore
import com.leumas.launcher.data.settings.tvGroups
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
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
    private val cache = ChannelCache(File(context.filesDir, "channels"))
    val sources = dao.observeSources()
    val channelCount = dao.observeCount()
    /** The same channel can be in several groups; the home row has it once. */
    fun homeChannels() = dao.observeHome(HOME_CHANNELS * 3).map { list -> list.distinctBy { it.link }.take(HOME_CHANNELS) }
    fun programmes(now: Long) = dao.observeProgrammes(now, now + 3 * HOUR)
    val groups = dao.observeGroupList()
    fun channelsIn(groups: List<String>) = if (groups.isEmpty()) flowOf(emptyList()) else dao.observeGroups(groups, HOME_CHANNELS)
    suspend fun search(query: String, group: String?, starred: Boolean, recent: Boolean = false) =
        dao.search(query, group, starred, recent).let { list -> if (group == null) list.distinctBy { it.link } else list }
    val previews = dao.observePreviews()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private val lock = Mutex()

    /** Reads the backup, keeps permission to read it again, and loads its channels. The result is shown to the user. */
    suspend fun importBackup(uri: Uri): String = withContext(Dispatchers.IO) {
        val backup = readBackup(uri) ?: return@withContext "That isn't a Nuvio + IPTV backup file"
        if (backup.sources.isEmpty()) return@withContext "That backup has no M3U or Xtream playlists in it"
        settings.update { it.copy(nuvioBackupUri = uri.toString(), nuvioBackupStamp = 0, nuvioFavouritesStamp = 0) }
        refresh(force = true)
        val failed = dao.sources().filter { it.synced && it.error != null }
        buildString {
            val (channels, groups) = dao.count() to dao.observeGroupList().first().size
            append("Synced $channels channel${if (channels == 1) "" else "s"} in $groups group${if (groups == 1) "" else "s"}")
            val hidden = settings.current().hiddenTvGroups
            val copy = settings.current().nuvio
            when {
                copy.groups > 0 -> append(", ${copy.groups} of them your own")
                hidden > 0 -> append(". Left out $hidden hidden in Nuvio")
            }
            if (copy.missing > 0) append("\n${copy.missing} of the channels in your groups aren't in your provider's list any more")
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
        refresh()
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
        val embeddedGuides = ArrayList<String>()
        var loaded = false
        for (source in dao.sources()) {
            if (!force && now - source.lastUpdated < 12 * HOUR && cache.has(source.id)) continue
            loaded = true
            try {
                val list = load(source)
                embeddedGuides += list.guideUrls
                val keys = ChannelKeys()
                if (list.entries.isNotEmpty()) cache.write(source.id, RawList(list.entries.map { e -> RawChannel(keys.next(source.id, e.tvgId, e.name), source.id, e.name, e.tvgId, e.logo, e.group, e.number) }, list.groups))
                dao.putSource(source.copy(lastUpdated = now, error = if (list.entries.isEmpty()) "There are no live channels in it." else null))
            } catch (e: IOException) {
                Log.w(TAG, "Playlist failed: ${e.javaClass.simpleName}") // never the link: it holds the login
                dao.putSource(source.copy(error = SourceProblem.of(e)))
            } catch (e: IllegalStateException) {
                dao.putSource(source.copy(error = SourceProblem.of(e)))
            }
        }
        // An account signed in to here gives way to the same one from Nuvio, whose channels open directly.
        val (synced, own) = dao.sources().filter { it.xtreamServer.isNotBlank() }.partition { it.synced }
        for (mine in own) if (synced.any { it.error == null && it.lastUpdated > 0 && it.xtreamUser.trim() == mine.xtreamUser && mine.xtreamServer in XtreamClient.servers(it) }) dao.deleteSource(mine.id)

        val stamp = listOf(backup, saved.showHiddenTv, dao.sources().map { it.id }, LAYOUT).hashCode()
        // Until its backup can be read again (its file is being replaced, say), what's there stays.
        val unreadable = backup == null && saved.nuvioBackupUri.isNotBlank()
        if (!unreadable && (loaded || stamp != saved.nuvioBackupStamp)) {
            // Newly exported favourites count; otherwise what was changed in the launcher stands.
            val favouritesStamp = backup?.favourites?.hashCode() ?: 0
            val favourites = if (backup != null && favouritesStamp != saved.nuvioFavouritesStamp) backup.favourites else dao.favouriteKeys()
            val recents = (dao.recentKeys() + backup?.recents.orEmpty()).distinct()
            val sources = dao.sources()
            cache.keepOnly(sources.map { it.id })
            val setup = backup?.setup ?: TvSetup()
            val lists = sources.mapNotNull { s -> cache.read(s.id)?.let { s.id to it } }
            val result = ChannelLayout(setup, favourites, recents).arrange(lists, saved.showHiddenTv)
            // A provider that couldn't be reached, and whose list isn't to hand, keeps the channels it had.
            val kept = dao.channelsFrom(sources.map { it.id }.filter { id -> id !in setup.hiddenSources && lists.none { it.first == id } })
                .mapIndexed { i, ch -> ch.copy(position = result.channels.size + i) }
            dao.replaceChannels(result.channels + kept)
            settings.update { s ->
                val leagues = LEAGUES.map { it.id }.filter { it in backup?.leagues.orEmpty() }
                if (backup == null) s.copy(nuvioBackupStamp = stamp, hiddenTvGroups = 0)
                else s.copy(
                    nuvioBackupStamp = stamp, nuvioFavouritesStamp = favouritesStamp, hiddenTvGroups = result.hiddenGroups, nuvioProfiles = backup.profiles,
                    nuvio = NuvioCopy(backup.savedAt, backup.profile, backup.setup.ownGroups.size, backup.setup.channelNames.size + backup.setup.groupNames.size, result.missing),
                    teams = backup.teams.ifEmpty { s.teams }, leagues = if (stamp != saved.nuvioBackupStamp) s.leagues + leagues else s.leagues,
                )
            }
            loaded = true
        }
        if (loaded || now - lastGuide > 3 * HOUR) {
            loadGuide(dao.sources(), embeddedGuides, now)
            lastGuide = now
        }
    }

    private var lastGuide = 0L

    /** Fetches listings again, for channels newly put on the home screen. */
    suspend fun refreshGuide() { lastGuide = 0; refresh() }

    private fun load(source: TvSourceEntity): M3uPlaylist {
        if (source.xtreamServer.isNotBlank()) return xtream.channels(source)
        return tv.open(source.m3uUrl, source.userAgent) { M3uParser.parse(it.bufferedReader()) }
    }

    private suspend fun loadGuide(sources: List<TvSourceEntity>, embedded: List<String>, now: Long) {
        val shown = homeChannels().first() + channelsIn(settings.current().rows.tvGroups).first()
        val wanted = (dao.savedGuideIds() + shown.mapNotNull { it.tvgId }).mapTo(HashSet()) { it.trim().lowercase() }
        if (wanted.isEmpty()) return
        val links = sources.flatMap { s ->
            s.epgUrl.split('\n').filter { it.isNotBlank() }.map { it to "" } + listOfNotNull(if (s.xtreamServer.isNotBlank()) XtreamClient.guide(s)?.let { it to s.userAgent } else null)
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
        /** Goes up when channels are laid out differently, so an update of the launcher shows it at once. */
        const val LAYOUT = 1
    }
}
