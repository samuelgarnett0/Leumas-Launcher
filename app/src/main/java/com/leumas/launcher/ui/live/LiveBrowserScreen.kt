package com.leumas.launcher.ui.live

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import com.leumas.launcher.data.settings.RowKind
import com.leumas.launcher.ui.LiveGroup
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.leumas.launcher.data.db.ChannelEntity
import com.leumas.launcher.ui.HomeState
import com.leumas.launcher.ui.LauncherViewModel
import com.leumas.launcher.ui.LiveBrowserState
import com.leumas.launcher.ui.Overlay
import com.leumas.launcher.ui.Posture
import com.leumas.launcher.ui.components.CentredNote
import com.leumas.launcher.ui.components.GlassField
import com.leumas.launcher.ui.components.GlassIconButton
import com.leumas.launcher.ui.components.OverlayBar
import com.leumas.launcher.ui.components.OverlayScaffold
import com.leumas.launcher.ui.components.Pill
import com.leumas.launcher.ui.components.channelColor
import com.leumas.launcher.ui.components.glass
import com.leumas.launcher.ui.components.mesh

/** All channels. Tap to watch in Nuvio; the star puts a channel first on the home screen. */
@Composable
fun LiveBrowserScreen(live: LiveBrowserState, state: HomeState, posture: Posture, vm: LauncherViewModel) = OverlayScaffold {
    val side = if (posture.unfolded) 28.dp else 16.dp
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importBackup) }
    Column(Modifier.fillMaxSize().padding(top = 10.dp), Arrangement.spacedBy(12.dp)) {
        OverlayBar("Live TV", { vm.show(Overlay.None) }, Modifier.padding(horizontal = side)) {
            if (state.nuvioPackage != null) GlassIconButton(Icons.Rounded.SportsSoccer, "Sports hub") { vm.openSports() }
        }
        if (live.total == 0 && !live.loading) {
            CentredNote(
                "Bring your channels over",
                "In Nuvio + IPTV, open Live TV settings and export a backup to a file. Choose that file here and your playlists, " +
                    "favourites and recent channels appear on the home screen, each opening straight into Nuvio.",
            )
            Row(Modifier.align(Alignment.CenterHorizontally), Arrangement.spacedBy(10.dp)) {
                Pill("Choose backup file", selected = true) { pick.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
                Pill("Sign in or use a link") { vm.show(Overlay.Settings) }
            }
            return@Column
        }
        GlassField(live.query, vm::liveSearch, if (live.loading) "Loading channels…" else "Search ${live.total} channels", Modifier.padding(horizontal = side), Icons.Rounded.Search)
        val listing = live.query.isNotBlank() || live.open != null
        if (posture.unfolded) Row(Modifier.fillMaxSize().padding(horizontal = side), Arrangement.spacedBy(18.dp)) {
            GroupList(live, state, vm, PaddingValues(bottom = 28.dp), Modifier.width(320.dp))
            Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) {
                if (listing) Channels(live, state, vm, PaddingValues(bottom = 28.dp)) else CentredNote("Choose a group", "${live.groups.size} groups, ${live.total} channels.")
            }
        } else if (listing) Channels(live, state, vm, PaddingValues(start = side, end = side, bottom = 28.dp))
        else GroupList(live, state, vm, PaddingValues(start = side, end = side, bottom = 28.dp), Modifier)
    }
}

@Composable
private fun GroupList(live: LiveBrowserState, state: HomeState, vm: LauncherViewModel, padding: PaddingValues, modifier: Modifier) {
    val starred = state.channels.filter { it.channel.favourite >= 0 }.map { it.channel }
    val recent = state.channels.filter { it.channel.recent >= 0 }.map { it.channel }.sortedBy { it.recent }
    LazyColumn(modifier.fillMaxHeight(), contentPadding = padding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (starred.isNotEmpty()) item(key = "starred") { GroupCard("Favourites", Icons.Rounded.Star, starred.mapNotNull { it.logo }, null, live.open == LiveGroup.Starred) { vm.openGroup(LiveGroup.Starred) } }
        if (recent.isNotEmpty()) item(key = "recent") { GroupCard("Recently watched", Icons.Rounded.History, recent.mapNotNull { it.logo }, null, live.open == LiveGroup.Recent) { vm.openGroup(LiveGroup.Recent) } }
        items(live.groups.distinctBy { it.name }, key = { "group:" + it.name }) { group ->
            val it = LiveGroup.Named(group.name)
            GroupCard(group.name, Icons.Rounded.LiveTv, live.logos[group.name].orEmpty(), group.count, live.open == it) { vm.openGroup(it) }
        }
        item(key = "all") { GroupCard("All channels", Icons.Rounded.Apps, emptyList(), live.total, live.open == LiveGroup.All) { vm.openGroup(LiveGroup.All) } }
    }
}

/** Laid out like a group in Nuvio's Live TV: its first logos, then how many channels. */
@Composable
private fun GroupCard(name: String, icon: ImageVector, logos: List<String>, count: Int?, open: Boolean, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.glass(shape, 0.8f).then(if (open) Modifier.background(Color.White.copy(alpha = 0.18f), shape) else Modifier)
            .clickable(role = Role.Button, onClick = onOpen).fillMaxWidth().padding(12.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp)), Alignment.Center) { Icon(icon, null, Modifier.size(22.dp)) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                logos.take(4).forEach { AsyncImage(it, null, Modifier.size(30.dp, 20.dp).background(Color.White.copy(alpha = 0.07f), RoundedCornerShape(5.dp)).padding(2.dp), contentScale = ContentScale.Fit) }
                if (count != null) Text(if (count == 1) "1 channel" else "$count channels", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ColumnScope.Channels(live: LiveBrowserState, state: HomeState, vm: LauncherViewModel, padding: PaddingValues) {
    val group = (live.open as? LiveGroup.Named)?.name?.takeIf { live.query.isBlank() }
    if (group != null) Row(Modifier.padding(horizontal = 20.dp).fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Text(group, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val on = state.settings.rows.any { it.kind == RowKind.CHANNELS && it.groups == listOf(group) }
        Pill(if (on) "On home" else "Add to home", icon = if (on) Icons.Rounded.Check else Icons.Rounded.Add, selected = on) { vm.toggleGroupRow(group) }
    }
    if (live.channels.isEmpty() && !live.loading) CentredNote("No channels found", "Try part of the name, or a group such as Sports.")
    LazyVerticalGrid(
        GridCells.Adaptive(300.dp), Modifier.fillMaxWidth().weight(1f), contentPadding = padding,
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(live.channels.distinctBy { it.key }, key = { it.key }) { channel -> ChannelRow(channel, { vm.openChannel(channel) }, { vm.toggleFavourite(channel) }) }
    }
}

@Composable
private fun ChannelRow(channel: ChannelEntity, onOpen: () -> Unit, onStar: () -> Unit) {
    Row(
        Modifier.glass(RoundedCornerShape(20.dp), 0.8f).clickable(onClickLabel = "Watch", onClick = onOpen).padding(9.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(84.dp, 50.dp).clip(RoundedCornerShape(13.dp)).mesh(channelColor(channel.name)), Alignment.Center) {
            AsyncImage(channel.logo, null, Modifier.size(58.dp, 34.dp), contentScale = ContentScale.Fit)
        }
        Column(Modifier.weight(1f)) {
            Text(channel.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (channel.groupName.isNotEmpty()) Text(channel.groupName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val on = channel.favourite >= 0
        GlassIconButton(if (on) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (on) "Remove from favourites" else "Add to favourites", bare = true, onClick = onStar)
    }
}
