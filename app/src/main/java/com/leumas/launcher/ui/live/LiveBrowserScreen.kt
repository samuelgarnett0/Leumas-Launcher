package com.leumas.launcher.ui.live

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
        if (live.channels.isEmpty() && !live.loading) CentredNote("No channels found", "Try part of the name, or a group such as Sports.")
        LazyVerticalGrid(
            GridCells.Adaptive(if (posture.unfolded) 330.dp else 300.dp), Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = side, end = side, bottom = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(live.channels, key = { it.key }) { channel -> ChannelRow(channel, { vm.openChannel(channel) }, { vm.toggleFavourite(channel) }) }
        }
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
            Text(channel.groupName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val on = channel.favourite >= 0
        GlassIconButton(if (on) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (on) "Remove from favourites" else "Add to favourites", bare = true, onClick = onStar)
    }
}
