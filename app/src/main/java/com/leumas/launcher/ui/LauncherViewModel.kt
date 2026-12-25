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
import com.leumas.launcher.data.live.Team
import com.leumas.launcher.data.media.MeeTubeConnector
import com.leumas.launcher.data.media.NowPlayingListener
import com.leumas.launcher.data.media.CatalogueLink
import com.leumas.launcher.data.settings.Folder
import com.leumas.launcher.data.settings.HeroSource
import com.leumas.launcher.data.settings.HomeRow
import com.leumas.launcher.data.settings.LauncherSettings
import com.leumas.launcher.data.settings.RowKind
import com.leumas.launcher.data.settings.WidgetSpot
import com.leumas.launcher.data.settings.edit
import com.leumas.launcher.data.settings.tvGroups
import com.leumas.launcher.data.db.TvGroup
import com.leumas.launcher.data.settings.move
import com.leumas.launcher.ui.home.heroMix
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.drop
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

    /** What the hero shows: put there by its own cycle, or [byHand]. */
    private data class Stage(val key: String? = null, val byHand: Boolean = false)
    private val stage = MutableStateFlow(Stage())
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
        val watching: List<com.leumas.launcher.data.db.WatchingEntity>, val tv: Tv,
        val games: List<HomeItem.Game>, val videos: List<HomeItem.Video>, val music: List<HomeItem.Video>, val releases: com.leumas.launcher.data.media.ReleasesRepository.Shelves,
    )

    private class Tv(val home: List<HomeItem.Channel>, val byGroup: Map<String, List<HomeItem.Channel>>, val groups: List<TvGroup>)

    private val tvGroupsShown = c.settings.settings.map { it.rows.tvGroups }.distinctUntilChanged()

    private val channels = combine(
        c.liveTv.homeChannels(),
        tvGroupsShown.flatMapLatest { c.liveTv.channelsIn(it) },
        c.liveTv.groups,
        clock.flatMapLatest { now -> c.liveTv.programmes(now) },
        clock,
    ) { home, inGroups, groups, programmes, now ->
        val byChannel = programmes.groupBy { it.channelId }
        fun card(ch: ChannelEntity): HomeItem.Channel {
            val listing = ch.tvgId?.trim()?.lowercase()?.let(byChannel::get).orEmpty()
            return HomeItem.Channel(ch, listing.firstOrNull { now in it.start until it.stop }, listing.firstOrNull { it.start > now })
        }
        Tv(home.map(::card), inGroups.map(::card).groupBy { it.channel.groupName }, groups)
    }

    private val media = combine(
        c.database.watching().observe(), channels, c.sports.games,
        combine(c.uploads.videos, c.meeTube.items, ::Pair), c.releases.shelves,
    ) { watching, tv, games, (videos, music), releases ->
        Media(watching, tv, games.map(HomeItem::Game), videos.map { HomeItem.Video(it) }, music.map { HomeItem.Video(it, music = true) }, releases)
    }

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
        appCards, media, partners, combine(stage, clock) { s, t -> s to t },
    ) { apps, media, (settings, nuvio, meetube), (stage, now) ->
        val labels = (apps.visible + apps.binned).associate { it.packageName to it.title }
        val watching = media.watching.filter { it.packageName in labels }
            .filter { it.durationMs <= 0 || it.positionMs < it.durationMs * 0.95 }
            .map { HomeItem.Watching(it, labels.getValue(it.packageName)) }
        val recents = apps.visible.filter { it.saved.lastOpened > 0 }.sortedByDescending { it.saved.lastOpened }.take(12)
        val games = if (nuvio != null || settings.leagues.isNotEmpty() || settings.teams.isNotEmpty()) media.games else emptyList()
        val base = HomeState(
            ready = true, apps = apps.visible, binned = apps.binned, recents = recents, watching = watching,
            channels = media.tv.home, groupChannels = media.tv.byGroup, tvGroups = media.tv.groups, games = games,
            videos = if (meetube != null) media.videos else emptyList(), music = if (meetube != null) media.music else emptyList(), releases = media.releases.fresh.map(HomeItem::Release),
            topShows = media.releases.shows.map(HomeItem::Release), topFilms = media.releases.films.map(HomeItem::Release),
            now = now, settings = settings, nuvioPackage = nuvio, meeTubePackage = meetube,
        )
        val hero = heroMix(base)
        val all = sequence {
            yieldAll(hero); yieldAll(base.apps); yieldAll(watching); yieldAll(base.channels); base.groupChannels.values.forEach { yieldAll(it) }; yieldAll(games); yieldAll(base.videos); yieldAll(base.music); yieldAll(base.releases); yieldAll(base.topShows); yieldAll(base.topFilms)
        }
        val current = all.firstOrNull { it.key == stage.key }
        base.copy(hero = hero, selected = current ?: hero.firstOrNull() ?: base.apps.firstOrNull(), picked = stage.byHand && current != null)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    // ---- live TV browser

    private val liveQuery = MutableStateFlow("")
    private val liveGroup = MutableStateFlow<LiveGroup?>(null)
    val liveBrowser: StateFlow<LiveBrowserState> = combine(
        liveQuery,
        // A search looks everywhere; otherwise it's the open group.
        combine(liveQuery.debounce(150), liveGroup, c.liveTv.channelCount, c.liveTv.homeChannels()) { q, g, _, _ -> q.trim() to g }.mapLatest { (q, g) ->
            g to if (q.isEmpty() && g == null) emptyList()
            else c.liveTv.search(q, (g as? LiveGroup.Named)?.name.takeIf { q.isEmpty() }, starred = q.isEmpty() && g == LiveGroup.Starred, recent = q.isEmpty() && g == LiveGroup.Recent)
        },
        c.liveTv.sources, combine(c.liveTv.groups, c.liveTv.previews) { g, l -> g to l.groupBy({ it.name }, { it.logo }) }, combine(c.liveTv.channelCount, c.liveTv.loading, ::Pair),
    ) { query, (group, found), sources, (groups, logos), (total, loading) -> LiveBrowserState(query, groups, logos, group, found, sources, total, loading) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LiveBrowserState())

    init {
        // New apps, and apps whose artwork was reset, are looked up as soon as they appear.
        partners.map { it.second }.distinctUntilChanged().onEach { c.nuvio.match(it) }.launchIn(viewModelScope)
        // A group just put on the home screen has no listings yet.
        tvGroupsShown.drop(1).debounce(2_000).filter { it.isNotEmpty() }.onEach { c.liveTv.refreshGuide() }.launchIn(viewModelScope)
        viewModelScope.launch { c.art.welcomeNewSources() }
        installed.debounce(400).onEach { c.art.resolveMissing(it) }.launchIn(viewModelScope)
    }

    // ---- rows

    fun editRow(id: String, change: (HomeRow) -> HomeRow) = saveSettings { it.copy(rows = it.rows.edit(id, change)) }
    fun moveRow(id: String, by: Int) = saveSettings { it.copy(rows = it.rows.move(id, by)) }

    /** Adds a row at the top and opens it to be filled. */
    fun addRow(kind: RowKind) {
        val row = HomeRow(kind, id = java.util.UUID.randomUUID().toString())
        viewModelScope.launch {
            c.settings.update { it.copy(rows = listOf(row) + it.rows) }
            state.first { s -> s.settings.rows.any { it.id == row.id } }
            _overlay.value = Overlay.Row(row.id, fromSettings = true)
        }
    }

    fun deleteRow(row: HomeRow) {
        if (!row.kind.custom) return
        row.widgets.forEach { c.widgets.delete(it.id) }
        saveSettings { s ->
            // Its folders move to Favourites rather than vanish.
            s.copy(rows = s.rows.filterNot { it.id == row.id }, folders = s.folders.map { if (it.row == row.id) it.copy(row = RowKind.FAVOURITES.name) else it })
        }
        back()
    }

    // ---- folders

    fun addFolder(rowId: String, first: HomeItem.App? = null) {
        val folder = Folder(java.util.UUID.randomUUID().toString(), "New folder", rowId)
        viewModelScope.launch {
            c.settings.update { it.copy(folders = it.folders + folder) }
            if (first != null) putInFolder(folder.id, first, true)
            state.first { s -> s.settings.folders.any { it.id == folder.id } }
            _picker.value = null
            _overlay.value = Overlay.FolderEdit(folder.id)
        }
    }

    fun editFolder(id: String, change: (Folder) -> Folder) = saveSettings { s -> s.copy(folders = s.folders.map { if (it.id == id) change(it) else it }) }

    /** An app is in one folder at a time. */
    fun putInFolder(id: String, app: HomeItem.App, inside: Boolean) = saveSettings { s ->
        s.copy(folders = s.folders.map { f ->
            val without = f.copy(apps = f.apps - app.packageName, cover = if (f.cover == app.packageName && !(inside && f.id == id)) "" else f.cover)
            if (inside && f.id == id) without.copy(apps = f.apps - app.packageName + app.packageName) else if (inside || f.id == id) without else f
        })
    }

    fun deleteFolder(id: String) {
        _overlay.value = Overlay.None
        saveSettings { s -> s.copy(folders = s.folders.filterNot { it.id == id }) }
    }

    suspend fun titles(link: CatalogueLink) = c.catalogues.titles(link)

    suspend fun addonLists(link: String): List<CatalogueLink>? = c.catalogues.addon(link).also {
        if (it == null) say("That isn't an add-on link") else if (it.isEmpty()) say("That add-on has no lists of films or series")
    }?.ifEmpty { null }

    fun widgetChoices() = c.widgets.choices()
    fun widgetName(spot: WidgetSpot): String? = c.widgets.info(spot.id)?.loadLabel(getApplication<Application>().packageManager)

    fun widgetAdded(rowId: String, spot: WidgetSpot) = editRow(rowId) { it.copy(widgets = it.widgets + spot) }

    fun moveWidget(rowId: String, at: Int, by: Int) = editRow(rowId) { row ->
        if (at !in row.widgets.indices || at + by !in row.widgets.indices) row
        else row.copy(widgets = row.widgets.toMutableList().apply { add(at + by, removeAt(at)) })
    }

    fun removeWidget(rowId: String, spot: WidgetSpot) {
        c.widgets.delete(spot.id)
        editRow(rowId) { row -> row.copy(widgets = row.widgets.filterNot { it.id == spot.id }) }
    }

    override fun widgetView(context: android.content.Context, spot: WidgetSpot) =
        c.widgets.view(context, spot) as? com.leumas.launcher.data.apps.HoldableView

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
                c.settings.settings.map { it.leagues to it.teams }.distinctUntilChanged().collectLatest { (leagues, teams) -> c.sports.refresh(leagues, teams) }
            }
            launch { c.settings.settings.map { it.follows }.distinctUntilChanged().collectLatest { c.uploads.refresh(it) } }
            launch {
                // Only fetched when something will show it.
                partners.map { (s, nuvio, _) -> nuvio != null && (s.rows.any { !it.hidden && it.kind in setOf(RowKind.NEW_RELEASES, RowKind.TOP_SHOWS, RowKind.TOP_FILMS) } || HeroSource.RELEASES in s.hero) }
                    .distinctUntilChanged().collectLatest(::refreshReleases)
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
                if (soon || minutes % 15 == 0) launch { c.settings.current().let { c.sports.refresh(it.leagues, it.teams) } }
                if (minutes % 30 == 0) launch { c.uploads.refresh(c.settings.current().follows) }
            }
        }
    }

    private suspend fun refreshReleases(wanted: Boolean) =
        c.releases.refresh(wanted, c.database.watching().observe().first().map { it.title })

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
        if (_picker.value != null) _picker.value = null
        else _overlay.value = when (val now = _overlay.value) {
            is Overlay.Row -> if (now.fromSettings) Overlay.Settings else Overlay.None
            // Back to the folder, unless it has just been deleted.
            is Overlay.FolderEdit -> if (state.value.settings.folders.any { it.id == now.id }) Overlay.Folder(now.id) else Overlay.None
            // First out of the search or group, then out of Live TV.
            Overlay.LiveTv -> if (liveQuery.value.isEmpty() && liveGroup.value == null) Overlay.None else { liveQuery.value = ""; liveGroup.value = null; now }
            else -> Overlay.None
        }
    }

    private fun say(text: String) {
        messageQueue.trySend(text)
    }

    // ---- home

    override fun select(item: HomeItem) { stage.value = Stage(item.key, byHand = true) }

    override fun step(by: Int) {
        val s = state.value
        if (s.hero.isEmpty()) return
        val at = s.hero.indexOfFirst { it.key == s.selected?.key }
        stage.value = Stage(s.hero[if (at < 0) 0 else (at + by).mod(s.hero.size)].key)
    }

    override fun show(overlay: Overlay) {
        if (overlay == Overlay.LiveTv) { liveQuery.value = ""; liveGroup.value = null }
        _overlay.value = overlay
    }

    override fun open(item: HomeItem) {
        val s = state.value
        when (item) {
            is HomeItem.App -> {
                if (c.apps.launch(item.packageName)) _overlay.value = Overlay.None else say("${item.title} can't be opened")
            }
            is HomeItem.Channel -> {
                viewModelScope.launch { c.liveTv.watched(item.channel) }
                nuvio(c.nuvio.channel(item.channel.link))
            }
            is HomeItem.Game -> nuvio(c.nuvio.game(item.game.nuvioId))
            is HomeItem.Release -> nuvio(c.nuvio.title(item.info.type, item.info.id))
            is HomeItem.Video -> s.meeTubePackage?.let { if (!c.meeTube.openVideo(it, item.video.videoId)) c.apps.launch(it) }
                ?: say("MeeTube isn't installed")
            is HomeItem.Watching -> resume(item)
            is HomeItem.Folder -> _overlay.value = Overlay.Folder(item.folder.id)
            is HomeItem.Widget -> Unit // it takes its own touches
        }
    }

    private fun resume(item: HomeItem.Watching) {
        val pkg = item.item.packageName
        if (NowPlayingListener.isAllowed(getApplication()) && NowPlayingListener.resume(getApplication(), pkg, item.title)) return
        if (pkg == state.value.meeTubePackage && c.meeTube.openSearch(pkg, listOfNotNull(item.title, item.item.subtitle).joinToString(" "))) return
        if (!c.apps.launch(pkg)) say("${item.appLabel} can't be opened")
    }

    private fun nuvio(link: String?) {
        val pkg = state.value.nuvioPackage ?: return say("Install Nuvio + IPTV, or choose the app in Settings")
        // Versions without this link still open, on their own home page.
        if ((link == null || !c.nuvio.open(pkg, link)) && !c.apps.launch(pkg)) say("Nuvio couldn't be opened")
    }

    override fun openSports() = nuvio(c.nuvio.sports())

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
    fun favourite(app: HomeItem.App, on: Boolean) { viewModelScope.launch { c.apps.setFavourite(app.packageName, on) } }
    fun rename(app: HomeItem.App, name: String) { viewModelScope.launch { c.apps.rename(app.packageName, name) } }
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
    fun pickerSlot(slot: ArtSlot) = _picker.update { it?.copy(slot = slot, source = null) }
    fun pickerSource(source: String?) = _picker.update { it?.copy(source = source) }
    fun webArt(open: Boolean) = _picker.update { it?.copy(web = open) }
    /** A picture held in the web search. */
    fun pinFromWeb(url: String, slot: ArtSlot) { _picker.update { it?.copy(slot = slot, web = false) }; pinUrl(url) }
    fun pickerQuery(query: String) = _picker.update { it?.copy(query = query) }

    fun findArt() {
        val p = _picker.value ?: return
        search?.cancel()
        _picker.update { it?.copy(loading = true, offline = false, results = emptyList(), source = null) }
        search = viewModelScope.launch {
            val found = try {
                c.art.browse(p.query.ifBlank { p.app.title }, p.app.packageName, p.app.category == Category.GAMING) { part ->
                    _picker.update { if (it?.app?.packageName == p.app.packageName) it.copy(results = part) else it }
                }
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
    fun openGroup(group: LiveGroup) { liveQuery.value = ""; liveGroup.value = group }

    /** Gives a group its own row on the home screen, or takes that row away. */
    fun toggleGroupRow(group: String) = saveSettings { s ->
        val own = s.rows.firstOrNull { it.kind == RowKind.CHANNELS && it.groups == listOf(group) }
        if (own != null) return@saveSettings s.copy(rows = s.rows - own)
        // Next to the other TV row.
        val at = s.rows.indexOfLast { it.kind == RowKind.TV || it.kind == RowKind.CHANNELS } + 1
        s.copy(rows = s.rows.toMutableList().apply { add(at, HomeRow(RowKind.CHANNELS, id = java.util.UUID.randomUUID().toString(), groups = listOf(group))) })
    }

    /** Changes which of Nuvio's channels come across, and loads them again. */
    fun changeTv(change: (LauncherSettings) -> LauncherSettings) { viewModelScope.launch { c.settings.update(change); c.liveTv.refresh() } }
    fun openChannel(channel: ChannelEntity) = open(HomeItem.Channel(channel, null, null))
    fun toggleFavourite(channel: ChannelEntity) { viewModelScope.launch { c.liveTv.toggleFavourite(channel) } }
    fun refreshLive() { viewModelScope.launch { c.liveTv.refresh(force = true) } }
    fun removeSource(id: String) { viewModelScope.launch { c.liveTv.removeSource(id) } }
    /** Adds a playlist or an account, says how it went, and tells the form whether it can close. */
    fun addPlaylist(url: String, guide: String, done: (Boolean) -> Unit) = addSource(done) { c.liveTv.addPlaylist(url, guide) }
    fun signIn(server: String, user: String, password: String, done: (Boolean) -> Unit) = addSource(done) { c.liveTv.signIn(server, user, password) }

    private fun addSource(done: (Boolean) -> Unit, add: suspend () -> String?) {
        viewModelScope.launch {
            val problem = add()
            say(problem ?: "Channels added")
            done(problem == null)
        }
    }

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

    /** What the installed Nuvio can be asked to open. */
    val nuvioLinks = c.nuvio.patterns

    private val _teams = MutableStateFlow<List<Team>?>(emptyList())
    /** The teams of the competition being looked at in Settings; null while they load. */
    val teams = _teams.asStateFlow()
    private var teamSearch: Job? = null

    fun loadTeams(league: String) {
        teamSearch?.cancel()
        _teams.value = null
        teamSearch = viewModelScope.launch {
            val found = c.sports.teams(league)
            _teams.value = found
            if (found.isEmpty()) say("Couldn't load the teams")
        }
    }

    fun toggleTeam(team: Team) = saveSettings { s ->
        s.copy(teams = if (s.teams.any { it.key == team.key }) s.teams.filterNot { it.key == team.key } else s.teams + team)
    }

    fun follow(text: String) {
        viewModelScope.launch {
            val channel = try {
                c.uploads.find(text)
            } catch (e: IOException) {
                return@launch say("YouTube couldn't be reached")
            }
            if (channel == null) return@launch say("No channel found. Try its youtube.com/channel/… link")
            c.settings.update { s -> s.copy(follows = s.follows.filterNot { it.id == channel.id } + channel) }
            say("Following ${channel.name}")
        }
    }

    fun nuvioChoices(): List<Pair<String, String>> {
        val linked = c.nuvio.handlers().toSet()
        return state.value.let { it.apps + it.binned }.filter { it.packageName in linked || it.packageName in NuvioLinks.KNOWN }
            .map { it.packageName to it.title }
    }
}
