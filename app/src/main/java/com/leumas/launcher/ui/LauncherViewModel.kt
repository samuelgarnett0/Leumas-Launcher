package com.leumas.launcher.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.leumas.launcher.LauncherApp
import com.leumas.launcher.data.apps.InstalledApp
import com.leumas.launcher.data.art.ArtCandidate
import com.leumas.launcher.data.db.AppEntity
import com.leumas.launcher.data.db.ArtSlot
import com.leumas.launcher.data.db.Category
import com.leumas.launcher.data.db.ChannelEntity
import com.leumas.launcher.data.live.GameState
import com.leumas.launcher.data.live.NuvioLinks
import com.leumas.launcher.data.media.MeeTubeConnector
import com.leumas.launcher.data.media.NowPlayingListener
import com.leumas.launcher.data.settings.LauncherSettings
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

class LauncherViewModel(application: Application) : AndroidViewModel(application), HomeActions {
    private val c = (application as LauncherApp).container

    private val filter = MutableStateFlow<Category?>(null)
    private val selectedKey = MutableStateFlow<String?>(null)
    private val clock = MutableStateFlow(System.currentTimeMillis())
    /** Bumped when an app is installed or removed, so Nuvio and MeeTube are looked for again. */
    private val installed = c.apps.apps.filterNotNull()

    private val _overlay = MutableStateFlow<Overlay>(Overlay.None)
    val overlay = _overlay.asStateFlow()
    private val _picker = MutableStateFlow<PickerState?>(null)
    val picker = _picker.asStateFlow()
    private val messageQueue = Channel<String>(Channel.BUFFERED)
    val messages = messageQueue.receiveAsFlow()
    private val homePresses = Channel<Unit>(Channel.CONFLATED)
    /** The home button, pressed while already home. */
    val goHome = homePresses.receiveAsFlow()

    private data class Media(
        val watching: List<com.leumas.launcher.data.db.WatchingEntity>, val channels: List<HomeItem.Channel>,
        val games: List<HomeItem.Game>, val videos: List<HomeItem.Video>,
    )

    private val channels = combine(
        c.liveTv.homeChannels(),
        clock.flatMapLatest { now -> c.liveTv.programmes(now) },
        clock,
    ) { channels, programmes, now ->
        val byChannel = programmes.groupBy { it.channelId }
        channels.map { ch ->
            val listing = ch.tvgId?.trim()?.lowercase()?.let(byChannel::get).orEmpty()
            HomeItem.Channel(ch, listing.firstOrNull { now in it.start until it.stop }, listing.firstOrNull { it.start > now })
        }
    }

    private val media = combine(
        c.database.watching().observe(), channels, c.sports.games, c.meeTube.items,
    ) { watching, tv, games, videos -> Media(watching, tv, games.map(HomeItem::Game), videos.map(HomeItem::Video)) }

    private data class Apps(val visible: List<HomeItem.App>, val binned: List<HomeItem.App>)

    private val appCards = combine(installed, c.art.artwork) { apps, art ->
        val byApp = art.groupBy { it.packageName }
        val cards = apps.map { (app, saved) ->
            val mine = byApp[app.packageName].orEmpty().associateBy { it.slot }
            val grid = mine[ArtSlot.GRID.name]
            HomeItem.App(
                app, saved, grid?.localPath, mine[ArtSlot.HERO.name]?.localPath, mine[ArtSlot.LOGO.name]?.localPath,
                gridHasTitle = grid?.source == "SteamGridDB" || grid?.source == "Steam",
            )
        }
        // Most opened first; the rest stay in name order.
        Apps(cards.filterNot { it.saved.hidden }.sortedByDescending { it.saved.launchCount }, cards.filter { it.saved.hidden })
    }

    private val partners = combine(c.settings.settings, installed.map { list -> list.map { it.first.packageName } }.distinctUntilChanged()) { s, _ ->
        Triple(s, c.nuvio.packageFor(s.nuvioPackage), c.meeTube.packageFor(s.meeTubePackage))
    }

    val state: StateFlow<HomeState> = combine(
        appCards, media, partners, combine(filter, selectedKey, clock) { f, s, t -> Triple(f, s, t) },
    ) { apps, media, (settings, nuvio, meetube), (filter, selectedKey, now) ->
        val labels = (apps.visible + apps.binned).associate { it.packageName to it.title }
        val watching = media.watching.filter { it.packageName in labels }
            .filter { it.durationMs <= 0 || it.positionMs < it.durationMs * 0.95 }
            .map { HomeItem.Watching(it, labels.getValue(it.packageName)) }
        val recents = apps.visible.filter { it.saved.lastOpened > 0 }.sortedByDescending { it.saved.lastOpened }.take(12)
        val games = if (nuvio != null || settings.leagues.isNotEmpty()) media.games else emptyList()
        val all = sequence {
            yieldAll(apps.visible); yieldAll(watching); yieldAll(media.channels); yieldAll(games); yieldAll(media.videos)
        }
        HomeState(
            ready = true, apps = apps.visible, binned = apps.binned, recents = recents, watching = watching,
            channels = media.channels, games = games, videos = media.videos, filter = filter,
            selected = all.firstOrNull { it.key == selectedKey }
                ?: (if (filter == null) recents.firstOrNull() else null)
                ?: apps.visible.firstOrNull { filter == null || it.category == filter },
            now = now, settings = settings, nuvioPackage = nuvio, meeTubePackage = meetube,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    // ---- live TV browser

    private val liveQuery = MutableStateFlow("")
    val liveBrowser: StateFlow<LiveBrowserState> = combine(
        liveQuery,
        combine(liveQuery.debounce(150), c.liveTv.channelCount, c.liveTv.homeChannels()) { q, _, _ -> q }.mapLatest { c.liveTv.search(it.trim()) },
        c.liveTv.sources, c.liveTv.channelCount, c.liveTv.loading,
    ) { query, found, sources, total, loading -> LiveBrowserState(query, found, sources, total, loading) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LiveBrowserState())

    init {
        // New apps, and apps whose artwork was reset, are looked up as soon as they appear.
        installed.debounce(400).onEach { c.art.resolveMissing(it) }.launchIn(viewModelScope)
    }

    private var foreground: Job? = null

    /** While the home screen is showing: the clock ticks, scores and channels stay fresh. */
    fun onShown() {
        foreground?.cancel()
        foreground = viewModelScope.launch {
            launch { c.liveTv.refresh() }
            launch {
                c.apps.refresh()
                c.meeTube.refresh(partners.first().third)
            }
            launch {
                c.settings.settings.map { it.leagues }.distinctUntilChanged().collect { leagues ->
                    c.sports.refresh(leagues)
                }
            }
            var minutes = 0
            while (isActive) {
                clock.value = System.currentTimeMillis()
                c.art.resolveMissing(installed.first()) // picks up any that were offline or told to wait
                delay(60_000 - System.currentTimeMillis() % 60_000)
                minutes++
                val soon = c.sports.games.value.any {
                    it.state == GameState.LIVE || (it.state == GameState.UPCOMING && it.start < System.currentTimeMillis() + 60_000)
                }
                if (soon || minutes % 15 == 0) launch { c.sports.refresh(c.settings.current().leagues) }
            }
        }
    }

    fun onHidden() {
        foreground?.cancel()
    }

    fun onHomePressed() {
        _overlay.value = Overlay.None
        _picker.value = null
        homePresses.trySend(Unit)
    }

    /** Back: closes whatever is open. A home screen itself has nothing behind it. */
    fun back() {
        if (_picker.value != null) _picker.value = null else _overlay.value = Overlay.None
    }

    private fun say(text: String) {
        messageQueue.trySend(text)
    }

    // ---- home

    override fun select(item: HomeItem) { selectedKey.value = item.key }

    override fun filter(category: Category?) {
        filter.value = category
        selectedKey.value = null
    }

    override fun show(overlay: Overlay) {
        if (overlay == Overlay.LiveTv) liveQuery.value = ""
        _overlay.value = overlay
    }

    override fun open(item: HomeItem) {
        selectedKey.value = item.key
        val s = state.value
        when (item) {
            is HomeItem.App -> {
                if (c.apps.launch(item.packageName)) _overlay.value = Overlay.None else say("${item.title} can't be opened")
            }
            is HomeItem.Channel -> {
                viewModelScope.launch { c.liveTv.watched(item.channel) }
                nuvio { NuvioLinks.channel(it, item.channel.key) }
            }
            is HomeItem.Game -> nuvio { NuvioLinks.game(it, item.game.nuvioId) }
            is HomeItem.Video -> s.meeTubePackage?.let { if (!c.meeTube.openVideo(it, item.video.videoId)) c.apps.launch(it) }
                ?: say("MeeTube isn't installed")
            is HomeItem.Watching -> resume(item)
        }
    }

    private fun resume(item: HomeItem.Watching) {
        val pkg = item.item.packageName
        if (NowPlayingListener.isAllowed(getApplication()) && NowPlayingListener.resume(getApplication(), pkg, item.title)) return
        if (pkg == state.value.meeTubePackage && c.meeTube.openSearch(pkg, listOfNotNull(item.title, item.item.subtitle).joinToString(" "))) return
        if (!c.apps.launch(pkg)) say("${item.appLabel} can't be opened")
    }

    private fun nuvio(link: (String) -> String) {
        val pkg = state.value.nuvioPackage ?: return say("Install Nuvio + IPTV, or choose the app in Settings")
        // Forks without this link still open, on their own home page.
        if (!c.nuvio.open(pkg, link(pkg)) && !c.apps.launch(pkg)) say("Nuvio couldn't be opened")
    }

    override fun openSports() = nuvio { NuvioLinks.sports() }

    override fun openMeeTube(shortcut: MeeTubeConnector.Shortcut) {
        val pkg = state.value.meeTubePackage ?: return say("MeeTube isn't installed")
        if (!c.meeTube.openShortcut(pkg, shortcut)) c.apps.launch(pkg)
    }

    // ---- one app

    override fun menu(app: HomeItem.App) {
        _picker.value = PickerState(app)
        findArt()
    }

    fun closeMenu() { _picker.value = null }
    fun appInfo(app: HomeItem.App) = c.apps.openAppInfo(app.packageName)
    fun uninstall(app: HomeItem.App) = c.apps.requestUninstall(app.packageName)
    fun setCategory(app: HomeItem.App, category: Category) { viewModelScope.launch { c.apps.setCategory(app.packageName, category) } }
    fun bin(app: HomeItem.App, bin: Boolean) { viewModelScope.launch { c.apps.keepOrBin(app.packageName, bin) } }

    // ---- sorter

    fun keepOrBin(app: HomeItem.App, bin: Boolean) = bin(app, bin)
    fun undoSort(before: AppEntity) { viewModelScope.launch { c.apps.restore(before) } }
    fun sortAgain() { viewModelScope.launch { c.apps.resetSort() } }

    // ---- art picker

    private var search: Job? = null
    fun pickerSlot(slot: ArtSlot) = _picker.update { it?.copy(slot = slot) }
    fun pickerQuery(query: String) = _picker.update { it?.copy(query = query) }

    fun findArt() {
        val p = _picker.value ?: return
        search?.cancel()
        _picker.update { it?.copy(loading = true, offline = false, results = emptyList()) }
        search = viewModelScope.launch {
            val found = try {
                c.art.browse(p.query.ifBlank { p.app.title }, p.app.packageName, p.app.category == Category.GAMING)
            } catch (e: IOException) {
                null
            }
            _picker.update { it?.copy(loading = false, offline = found == null, results = found.orEmpty()) }
        }
    }

    fun pin(art: ArtCandidate) = savePin(art.url) { c.art.pin(it, art) }
    fun pinUrl(url: String) = savePin(url) { c.art.pinUrl(it, _picker.value?.slot ?: ArtSlot.GRID, url) }
    fun pinLocal(uri: Uri) = savePin(uri.toString()) { c.art.pinLocal(it, _picker.value?.slot ?: ArtSlot.GRID, uri) }

    private fun savePin(id: String, save: suspend (String) -> Boolean) {
        val p = _picker.value ?: return
        _picker.update { it?.copy(saving = id) }
        viewModelScope.launch {
            val ok = save(p.app.packageName)
            _picker.update { it?.copy(saving = null) }
            say(if (ok) "Artwork saved for ${p.app.title}" else "That picture couldn't be read")
        }
    }

    fun resetArt() {
        val p = _picker.value ?: return
        viewModelScope.launch {
            c.art.reset(p.app.packageName)
            say("Finding new artwork for ${p.app.title}")
        }
    }

    // ---- live TV and settings

    fun liveSearch(query: String) { liveQuery.value = query }
    fun openChannel(channel: ChannelEntity) = open(HomeItem.Channel(channel, null, null))
    fun toggleFavourite(channel: ChannelEntity) { viewModelScope.launch { c.liveTv.toggleFavourite(channel) } }
    fun refreshLive() { viewModelScope.launch { c.liveTv.refresh(force = true) } }
    fun removeSource(id: String) { viewModelScope.launch { c.liveTv.removeSource(id) } }
    fun addPlaylist(url: String, guide: String) { viewModelScope.launch { c.liveTv.addPlaylist("", url, guide) } }

    fun importBackup(uri: Uri) {
        runCatching {
            getApplication<Application>().contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        say("Reading the backup…")
        viewModelScope.launch { say(c.liveTv.importBackup(uri)) }
    }

    fun saveSettings(change: (LauncherSettings) -> LauncherSettings) { viewModelScope.launch { c.settings.update(change) } }

    fun saveArtKeys(steamGridDb: String, googleKey: String, googleCx: String) {
        viewModelScope.launch {
            val accepted = try {
                steamGridDb.isBlank() || c.art.testKey(steamGridDb)
            } catch (e: IOException) {
                null
            }
            if (accepted == false) return@launch say("SteamGridDB didn't accept that key")
            c.settings.update { it.copy(steamGridDbKey = steamGridDb, googleKey = googleKey, googleCx = googleCx) }
            c.art.recheckAll()
            say(if (accepted == null) "Saved. It'll be checked when you're online" else "Saved. Finding artwork…")
        }
    }

    fun nuvioChoices(): List<Pair<String, String>> {
        val linked = c.nuvio.handlers().toSet()
        return state.value.let { it.apps + it.binned }.filter { it.packageName in linked || it.packageName in NuvioLinks.KNOWN }
            .map { it.packageName to it.title }
    }
}
