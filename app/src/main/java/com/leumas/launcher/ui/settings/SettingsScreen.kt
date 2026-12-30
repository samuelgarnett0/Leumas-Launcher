package com.leumas.launcher.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import com.leumas.launcher.data.Troubles
import com.leumas.launcher.data.settings.CardNames
import com.leumas.launcher.data.settings.arranged
import com.leumas.launcher.ui.components.OrderList
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.leumas.launcher.data.live.LEAGUES
import com.leumas.launcher.ui.HomeState
import com.leumas.launcher.ui.LauncherViewModel
import com.leumas.launcher.ui.LiveBrowserState
import com.leumas.launcher.ui.Overlay
import com.leumas.launcher.ui.Posture
import com.leumas.launcher.ui.SystemHooks
import com.leumas.launcher.ui.components.GlassField
import com.leumas.launcher.ui.components.OverlayBar
import com.leumas.launcher.ui.components.OverlayScaffold
import com.leumas.launcher.ui.components.GlassIconButton
import com.leumas.launcher.ui.components.Pill
import com.leumas.launcher.data.settings.HeroSource
import com.leumas.launcher.data.settings.RowKind
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.rounded.Add
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leumas.launcher.data.media.VideoTopic
import com.leumas.launcher.data.search.SearchSource
import com.leumas.launcher.ui.components.glass
import com.leumas.launcher.ui.sorter.BinRow
import com.leumas.launcher.ui.theme.Ink
import com.leumas.launcher.ui.theme.LiveRed

@Composable
fun SettingsScreen(state: HomeState, live: LiveBrowserState, posture: Posture, system: SystemHooks, vm: LauncherViewModel) = OverlayScaffold {
    val side = if (posture.unfolded) 28.dp else 16.dp
    Column(Modifier.fillMaxSize().padding(top = 10.dp), Arrangement.spacedBy(12.dp)) {
        OverlayBar("Settings", { vm.show(Overlay.None) }, Modifier.padding(horizontal = side))
        LazyVerticalStaggeredGrid(
            StaggeredGridCells.Fixed(if (posture.unfolded) 2 else 1), Modifier.fillMaxSize(),
            contentPadding = PaddingValues(side, 0.dp, side, 32.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalItemSpacing = 14.dp,
        ) {
            item { HomeSection(state, system, vm) }
            item { HeroSection(state, vm) }
            item { NewsSection(state, vm) }
            item { RowsSection(state, vm) }
            item { SearchSection(state, vm) }
            item { ArtSection(state, system, vm) }
            item { LiveSection(state, live, vm) }
            item { SportSection(state, vm) }
            item { TeamsSection(state, vm) }
            item { MediaSection(state, system, vm) }
            item { TroublesSection(vm) }
            if (state.binned.isNotEmpty()) item {
                Section("Bin", "Hidden from the home screen and search. Still installed.") {
                    state.binned.forEach { app -> BinRow(app, { vm.uninstall(app) }, { vm.bin(app, false) }) }
                }
            }
        }
    }
}

@Composable
private fun HomeSection(state: HomeState, system: SystemHooks, vm: LauncherViewModel) = Section(
    "Home screen", if (system.isDefaultHome) "Leumas is your home screen." else "Leumas isn't your home screen yet.",
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Pill(if (system.isDefaultHome) "Change home app" else "Make it my home screen", selected = !system.isDefaultHome) { system.askToBeHome() }
        Pill("Bottom bar") { vm.show(Overlay.Dock) }
        Pill(if (state.unsorted > 0) "Sort ${state.unsorted} apps" else "App sorter") { vm.show(Overlay.Sorter) }
    }
    Note("Hold any app for its artwork, category and favourite star. Hold the bottom bar to change its buttons. Swipe the top banner to move through it. Swipe right for the news: on the banner or a row, only once it's at its start.")
}

@Composable
private fun HeroSection(state: HomeState, vm: LauncherViewModel) = Section(
    "Top banner", "It moves through these by itself, with more of what you open most.",
) {
    val s = state.settings
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HeroSource.entries.forEach { source ->
            val on = source in s.hero
            Pill(source.label, selected = on) { vm.saveSettings { it.copy(hero = if (on) it.hero - source else it.hero + source) } }
        }
    }
    Text("Change every", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(5, 8, 15, 30, 0).forEach { n ->
            Pill(if (n == 0) "Don't change" else "$n seconds", selected = s.heroSeconds == n) { vm.saveSettings { it.copy(heroSeconds = n) } }
        }
    }
}

@Composable
private fun SearchSection(state: HomeState, vm: LauncherViewModel) = Section(
    "Search", "Your apps always come first. What you type is sent to the services behind the rows you leave on.",
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SearchSource.entries.forEach { source ->
            val on = source.name !in state.settings.searchOff
            Pill(source.label, selected = on) { vm.saveSettings { it.copy(searchOff = if (on) it.searchOff + source.name else it.searchOff - source.name) } }
        }
    }
}

@Composable
private fun RowsSection(state: HomeState, vm: LauncherViewModel) = Section(
    "Rows", "Tap a row for its name, card shape and size. You can also hold a row's title on the home screen.",
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("Add widgets", icon = Icons.Rounded.Add) { vm.addRow(RowKind.WIDGETS) }
        Pill("Add a row of apps", icon = Icons.Rounded.Add) { vm.addRow(RowKind.APPS) }
        Pill("Add TV channels", icon = Icons.Rounded.Add) { vm.addRow(RowKind.CHANNELS) }
    }
    Text("Names on poster and square cards", style = MaterialTheme.typography.titleSmall)
    NamePills(state.settings.rows.filter { it.kind.hasNames }.map { it.names }.distinct().singleOrNull()) { n -> vm.saveSettings { s -> s.copy(rows = s.rows.map { it.copy(names = n) }) } }
    val named = state.settings.rows.filter { it.kind.hasNames }
    if (named.any { it.names != CardNames.NEVER }) NamePlace(named.map { it.nameOnCard }.distinct().singleOrNull()) { on -> vm.saveSettings { s -> s.copy(rows = s.rows.map { it.copy(nameOnCard = on) }) } }
    OrderList(state.settings.rows, { it.id }, { it.title }, { keys -> vm.saveSettings { s -> s.copy(rows = s.rows.arranged(keys) { it.id }) } }) { row ->
        Column(Modifier.weight(1f).clickable(onClickLabel = "Change this row") { vm.show(Overlay.Row(row.id, fromSettings = true)) }.padding(8.dp)) {
            Text(row.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (row.kind == RowKind.WIDGETS) "${row.widgets.size} widgets" else "${row.shape.label}, ${row.size.label.lowercase()}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            )
        }
        Box(Modifier.toggleable(!row.hidden, role = Role.Switch) { on -> vm.editRow(row.id) { it.copy(hidden = !on) } }.semantics { contentDescription = "Show ${row.title}" }) { GlassSwitch(!row.hidden) }
    }
}

/** Why it last closed by itself, or what it got past. */
@Composable
private fun TroublesSection(vm: LauncherViewModel) {
    var found by remember { mutableStateOf<List<String>>(emptyList()) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    LaunchedEffect(Unit) { found = vm.troubles() }
    if (found.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Section("Problems", "What went wrong most recently. It stays on this phone unless you send it.") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(if (open) "Hide" else "Show") { open = !open }
            Pill("Send") {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Troubles.report(found))
                runCatching { context.startActivity(Intent.createChooser(send, "Send the details").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            Pill("Clear") { scope.launch { vm.clearTroubles(); found = emptyList() } }
        }
        if (open) found.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun TeamsSection(state: HomeState, vm: LauncherViewModel) = Section(
    "My teams", "Their next matches come first, on the home screen and in the top banner. Teams you follow in Nuvio + IPTV arrive with its backup file.",
) {
    val mine = state.settings.teams
    if (mine.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        mine.forEach { team -> Pill(team.name, icon = Icons.Rounded.Close) { vm.toggleTeam(team) } }
    }
    var league by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val teams by vm.teams.collectAsStateWithLifecycle()
    Text("Add a team from", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LEAGUES.filter { it.hasTeams }.forEach { l -> Pill(l.name, selected = league == l.id) { league = l.id; query = ""; vm.loadTeams(l.id) } }
    }
    if (league != null) {
        val found = teams?.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }
        if (teams.orEmpty().size > 24) GlassField(query, { query = it }, "Find a team")
        if (found == null) Note("Loading teams…")
        else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            found.take(60).forEach { team -> Pill(team.name, selected = mine.any { it.key == team.key }) { vm.toggleTeam(team) } }
        }
    }
}

@Composable
private fun ArtSection(state: HomeState, system: SystemHooks, vm: LauncherViewModel) = Section(
    "Artwork", "A free SteamGridDB key unlocks community posters, banners and logos. Without one, Steam, Wikimedia, free logo libraries, Google Play and App Store artwork are used.",
) {
    val s = state.settings
    var key by remember(s.steamGridDbKey) { mutableStateOf(s.steamGridDbKey) }
    var google by remember(s.googleKey) { mutableStateOf(s.googleKey) }
    var cx by remember(s.googleCx) { mutableStateOf(s.googleCx) }
    var more by remember { mutableStateOf(s.googleKey.isNotBlank()) }
    GlassField(key, { key = it }, "SteamGridDB API key", secret = true)
    if (more) {
        GlassField(google, { google = it }, "Google API key (optional)", secret = true)
        GlassField(cx, { cx = it }, "Google search engine ID")
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Pill("Save and find artwork", selected = true) { vm.saveArtKeys(key, google, cx) }
        Pill("Get a key") { system.openLink("https://www.steamgriddb.com/profile/preferences/api") }
        if (!more) Pill("Add Google search") { more = true }
    }
    Toggle("App logos over posters", "Except posters that already have a title or symbol in them. Hold an app to change just that one.", s.logosOnPosters) { on -> vm.saveSettings { it.copy(logosOnPosters = on) } }
}

@Composable
private fun LiveSection(state: HomeState, live: LiveBrowserState, vm: LauncherViewModel) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importBackup) }
    var adding by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var server by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var guide by remember { mutableStateOf("") }
    val finish = { ok: Boolean -> busy = false; if (ok) { adding = ""; server = ""; user = ""; password = ""; link = ""; guide = "" } }
    val apps = state.apps + state.binned
    val nuvio = apps.firstOrNull { it.packageName == state.nuvioPackage }?.title
    Section("Live TV", if (nuvio != null) "Channels and matches open in $nuvio." else "Nuvio + IPTV isn't installed, so channels can't be opened yet.") {
        val choices = vm.nuvioChoices()
        if (choices.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            choices.forEach { (pkg, name) -> Pill(name, selected = pkg == state.nuvioPackage) { vm.saveSettings { it.copy(nuvioPackage = pkg) } } }
        }
        if (nuvio != null) {
            val links by vm.nuvioLinks.collectAsStateWithLifecycle()
            Note(
                "Matched to the version installed: " + listOfNotNull(
                    "channels".takeIf { links.channel != null }, "matches".takeIf { links.game != null },
                    "films and series".takeIf { links.title != null },
                ).joinToString(", ") + if (links.hasLive) " open directly." else " open directly. This version has no live TV links, so channels and matches open the app itself.",
            )
            Note("Once it's running, it opens straight where you asked. To keep it running, open Recents, tap Nuvio's icon and choose Keep open. After a full close it plays its own intro first.")
        }
        Note(
            "Sync from the backup file Nuvio + IPTV exports in its Live TV settings. Export over the same file later and the launcher picks up the changes by itself.",
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Pill(if (state.settings.nuvioBackupUri.isBlank()) "Choose backup file" else "Choose another file", selected = state.settings.nuvioBackupUri.isBlank()) {
                pick.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
            }
            Pill("Sign in", selected = adding == "login") { adding = if (adding == "login") "" else "login" }
            Pill("Playlist link", selected = adding == "link") { adding = if (adding == "link") "" else "link" }
            if (live.sources.isNotEmpty()) Pill(if (live.loading) "Refreshing…" else "Refresh", enabled = !live.loading) { vm.refreshLive() }
        }
        if (adding.isNotEmpty()) Note("The backup file is better when you have it: with channels added here, Nuvio opens on its home page, not on the channel.")
        if (adding == "login") {
            GlassField(server, { server = it }, "Server address, such as http://example.com:8080", link = true, action = ImeAction.Next)
            GlassField(user, { user = it }, "Username", link = true, action = ImeAction.Next)
            GlassField(password, { password = it }, "Password", secret = true)
            Pill(if (busy) "Signing in…" else "Sign in to provider", selected = true, enabled = !busy && server.isNotBlank() && user.isNotBlank() && password.isNotBlank()) {
                busy = true; vm.signIn(server, user, password, finish)
            }
        }
        if (adding == "link") {
            GlassField(link, { link = it }, "M3U playlist link", link = true)
            GlassField(guide, { guide = it }, "XMLTV guide link (optional)", link = true)
            Pill(if (busy) "Adding…" else "Add", selected = true, enabled = !busy && link.trim().startsWith("http")) { busy = true; vm.addPlaylist(link, guide, finish) }
        }
        if (live.total > 0) Note("${live.total} channels in ${live.groups.size} groups.")
        val copy = state.settings.nuvio
        if (state.settings.nuvioBackupUri.isNotBlank() && copy.savedAt > 0) {
            val made = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(copy.savedAt))
            Note(
                "Nuvio backup made $made, with ${copy.groups} groups of your own and ${copy.names} names you've changed. For anything changed since, export it again." +
                    if (copy.missing > 0) " ${copy.missing} channels in your groups aren't in your provider's list any more." else "",
            )
        }
        if (state.settings.nuvioProfiles.size > 1) {
            Text("Nuvio profile", style = MaterialTheme.typography.titleSmall)
            Note("Its groups, order and favourites are used, and what it hides stays hidden.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                state.settings.nuvioProfiles.forEach { n -> Pill("Profile $n", selected = n == (state.settings.nuvioProfile.takeIf { it > 0 } ?: copy.profile), enabled = !live.loading) { vm.changeTv { it.copy(nuvioProfile = n) } } }
            }
        }
        val hidden = state.settings.hiddenTvGroups
        if (state.settings.nuvioBackupUri.isNotBlank() && (hidden > 0 || state.settings.showHiddenTv)) Toggle(
            "Show what's hidden in Nuvio", if (hidden > 0) "$hidden of your provider's groups are hidden there. Groups with a PIN stay hidden either way." else "Groups with a PIN stay hidden either way.",
            state.settings.showHiddenTv,
        ) { on -> vm.changeTv { it.copy(showHiddenTv = on) } }
        live.sources.forEach { source ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(source.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        source.error ?: if (source.synced) "Synced from Nuvio" else "Added here", style = MaterialTheme.typography.bodySmall,
                        color = if (source.error != null) LiveRed else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!source.synced) Pill("Remove") { vm.removeSource(source.id) }
            }
        }
    }
}

@Composable
private fun SportSection(state: HomeState, vm: LauncherViewModel) = Section("Sport", "Matches from these appear on the home screen.") {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LEAGUES.forEach { league ->
            val on = league.id in state.settings.leagues
            Pill(league.name, selected = on) { vm.saveSettings { it.copy(leagues = if (on) it.leagues - league.id else it.leagues + league.id) } }
        }
    }
    Toggle("Hide scores", "Keeps results off the home screen.", state.settings.hideScores) { on -> vm.saveSettings { it.copy(hideScores = on) } }
}

@Composable
private fun MediaSection(state: HomeState, system: SystemHooks, vm: LauncherViewModel) = Section(
    "MeeTube and Continue", if (state.meeTubePackage != null) "MeeTube is connected." else "MeeTube isn't installed.",
) {
    Note(
        "To show films, channels and videos you were watching, Android asks you to allow notification access. " +
            "Leumas only reads what a player says is playing, and keeps it on this phone.",
    )
    Pill(if (system.canSeeMedia) "Allowed. Manage" else "Allow Continue Watching", selected = !system.canSeeMedia) { system.askToSeeMedia() }
    if (state.meeTubePackage != null) {
        var channel by remember { mutableStateOf("") }
        Note(
            "MeeTube doesn't share its Recommended page or your subscriptions, so the MeeTube row makes its own: new videos from channels you " +
                "watch (once Continue Watching is allowed), clubs you follow, channels you add below, and these subjects.",
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            VideoTopic.entries.forEach { topic ->
                val on = topic in state.settings.videoTopics
                Pill(topic.label, selected = on) { vm.saveSettings { it.copy(videoTopics = if (on) it.videoTopics - topic else it.videoTopics + topic) } }
            }
        }
        GlassField(channel, { channel = it }, "YouTube channel link or @name", link = true)
        Pill("Follow channel", enabled = channel.isNotBlank()) { vm.follow(channel); channel = "" }
        if (state.settings.follows.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.settings.follows.forEach { f ->
                Pill(f.name, icon = Icons.Rounded.Close) { vm.saveSettings { s -> s.copy(follows = s.follows - f) } }
            }
        }
    }
}

@Composable
internal fun Section(title: String, summary: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(26.dp), 0.75f).padding(20.dp), Arrangement.spacedBy(13.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Note(summary)
        }
        content()
    }
}

@Composable
internal fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun Toggle(title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        GlassSwitch(on)
    }
}

@Composable
private fun GlassSwitch(on: Boolean) {
    Switch(on, null, colors = SwitchDefaults.colors(checkedTrackColor = Color.White, checkedThumbColor = Ink, uncheckedTrackColor = Color.White.copy(alpha = 0.12f), uncheckedThumbColor = Color.White))
}
