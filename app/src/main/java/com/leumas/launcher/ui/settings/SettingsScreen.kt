package com.leumas.launcher.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import com.leumas.launcher.ui.components.Pill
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
            item { ArtSection(state, system, vm) }
            item { LiveSection(state, live, vm) }
            item { SportSection(state, vm) }
            item { MediaSection(state, system) }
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
        Pill(if (state.unsorted > 0) "Sort ${state.unsorted} apps" else "App sorter") { vm.show(Overlay.Sorter) }
    }
    Toggle("Open apps with one tap when unfolded", "Off: the first tap shows an app at the top, the second opens it.", state.settings.oneTapLaunch) { on ->
        vm.saveSettings { it.copy(oneTapLaunch = on) }
    }
}

@Composable
private fun ArtSection(state: HomeState, system: SystemHooks, vm: LauncherViewModel) = Section(
    "Artwork", "A free SteamGridDB key unlocks community posters, banners and logos. Without one, Steam, Wikimedia and store artwork are used.",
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
}

@Composable
private fun LiveSection(state: HomeState, live: LiveBrowserState, vm: LauncherViewModel) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importBackup) }
    var adding by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf("") }
    var guide by remember { mutableStateOf("") }
    val apps = state.apps + state.binned
    val nuvio = apps.firstOrNull { it.packageName == state.nuvioPackage }?.title
    Section("Live TV", if (nuvio != null) "Channels and matches open in $nuvio." else "Nuvio + IPTV isn't installed, so channels can't be opened yet.") {
        val choices = vm.nuvioChoices()
        if (choices.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            choices.forEach { (pkg, name) -> Pill(name, selected = pkg == state.nuvioPackage) { vm.saveSettings { it.copy(nuvioPackage = pkg) } } }
        }
        Note(
            "Sync from the backup file Nuvio + IPTV exports in its Live TV settings. Export over the same file later and the launcher picks up the changes by itself.",
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Pill(if (state.settings.nuvioBackupUri.isBlank()) "Choose backup file" else "Choose another file", selected = state.settings.nuvioBackupUri.isBlank()) {
                pick.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
            }
            Pill("Add a playlist link") { adding = !adding }
            if (live.sources.isNotEmpty()) Pill(if (live.loading) "Refreshing…" else "Refresh", enabled = !live.loading) { vm.refreshLive() }
        }
        if (adding) {
            Note("For forks that can't export a backup. Channels then open the app rather than the exact channel.")
            GlassField(link, { link = it }, "M3U playlist link", link = true)
            GlassField(guide, { guide = it }, "XMLTV guide link (optional)", link = true)
            Pill("Add", selected = true, enabled = link.startsWith("http")) { vm.addPlaylist(link, guide); adding = false; link = ""; guide = "" }
        }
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
private fun MediaSection(state: HomeState, system: SystemHooks) = Section(
    "MeeTube and Continue", if (state.meeTubePackage != null) "MeeTube is connected." else "MeeTube isn't installed.",
) {
    Note(
        "To show films, channels and videos you were watching, Android asks you to allow notification access. " +
            "Leumas only reads what a player says is playing, and keeps it on this phone.",
    )
    Pill(if (system.canSeeMedia) "Allowed. Manage" else "Allow Continue Watching", selected = !system.canSeeMedia) { system.askToSeeMedia() }
}

@Composable
private fun Section(title: String, summary: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(26.dp), 0.75f).padding(20.dp), Arrangement.spacedBy(13.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Note(summary)
        }
        content()
    }
}

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Toggle(title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(on, null, colors = SwitchDefaults.colors(checkedTrackColor = Color.White, checkedThumbColor = Ink, uncheckedTrackColor = Color.White.copy(alpha = 0.12f), uncheckedThumbColor = Color.White))
    }
}
