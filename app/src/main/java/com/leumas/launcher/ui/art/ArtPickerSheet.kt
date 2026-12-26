package com.leumas.launcher.ui.art

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.leumas.launcher.data.art.ArtCandidate
import com.leumas.launcher.data.db.ArtSlot
import com.leumas.launcher.data.db.Category
import com.leumas.launcher.ui.HomeState
import com.leumas.launcher.ui.LauncherViewModel
import com.leumas.launcher.ui.PickerState
import com.leumas.launcher.ui.Posture
import com.leumas.launcher.ui.components.CentredNote
import com.leumas.launcher.ui.components.GlassField
import com.leumas.launcher.ui.components.GlassIconButton
import com.leumas.launcher.ui.components.Pill
import com.leumas.launcher.ui.components.BannerArt
import com.leumas.launcher.ui.components.PosterArt
import com.leumas.launcher.ui.components.glass
import com.leumas.launcher.ui.theme.Periwinkle

private val ArtSlot.label get() = when (this) { ArtSlot.GRID -> "Posters"; ArtSlot.HERO -> "Banners"; ArtSlot.LOGO -> "Logos" }

/** Long-press on any app: its artwork first, then everything else about it. */
@Composable
fun ArtPickerSheet(picker: PickerState, state: HomeState, posture: Posture, vm: LauncherViewModel) {
    // The live copy, so a new poster shows here the moment it's saved.
    val app = (state.apps + state.binned).firstOrNull { it.packageName == picker.app.packageName } ?: picker.app
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::pinLocal) }
    var link by remember(picker.app.packageName) { mutableStateOf<String?>(null) }
    var renaming by remember(picker.app.packageName) { mutableStateOf(false) }
    var filing by remember(picker.app.packageName) { mutableStateOf(false) }
    var name by remember(app.packageName) { mutableStateOf(app.title) }
    val here = picker.results.filter { it.slot == picker.slot }.distinctBy { it.url }
    val sources = here.map { it.source }.distinct()
    val results = here.filter { picker.source == null || it.source == picker.source }
    if (picker.web) WebArt(picker, app.title, vm)

    Column(
        Modifier.fillMaxHeight(if (posture.unfolded) 0.88f else 0.9f).padding(top = 18.dp).navigationBarsPadding().imePadding(),
        Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            // As it looks on a card.
            if (picker.slot == ArtSlot.GRID) PosterArt(app, Modifier.size(58.dp, 87.dp).clip(RoundedCornerShape(12.dp)), caption = false)
            else BannerArt(app, Modifier.size(155.dp, 87.dp).clip(RoundedCornerShape(12.dp)))
            Column(Modifier.weight(1f)) {
                Text("Change artwork", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(app.title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            GlassIconButton(Icons.Rounded.Close, "Close", onClick = vm::closeMenu)
        }
        Results(results, picker, app, vm, Modifier.weight(1f), empty = {
            Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), Alignment.Center) {
                when {
                    picker.loading -> CircularProgressIndicator(color = Color.White)
                    picker.offline -> CentredNote("Can't reach the artwork services", "Check your connection, then search again.")
                    else -> CentredNote(
                        "No ${picker.slot.label.lowercase()} found",
                        "Try another name, or tap Search the web." + if (state.settings.steamGridDbKey.isBlank()) " A free SteamGridDB key, added in Settings, finds thousands more for games." else "",
                    )
                }
            }
        }) {
            Chips {
                Category.entries.forEach { c -> Pill(c.label, selected = app.category == c) { vm.setCategory(app, c) } }
            }
            Chips {
                Pill(if (renaming) "Save name" else "Rename", icon = Icons.Rounded.Edit, selected = renaming) { if (renaming) vm.rename(app, name); renaming = !renaming }
                Pill("Folder", icon = Icons.Rounded.Folder, selected = filing) { filing = !filing }
                Pill("App info", icon = Icons.Rounded.Info) { vm.appInfo(app) }
                Pill(if (app.saved.favourite) "Favourite" else "Add to favourites", icon = Icons.Rounded.Star, selected = app.saved.favourite) { vm.favourite(app, !app.saved.favourite) }
                Pill(if (app.saved.hidden) "Put back" else "Bin", icon = Icons.Rounded.VisibilityOff) { vm.bin(app, !app.saved.hidden); vm.closeMenu() }
                if (!app.app.isSystem) Pill("Uninstall", icon = Icons.Rounded.Delete) { vm.uninstall(app) }
            }
            if (renaming) GlassField(
                name, { name = it }, "Name, or empty for ${app.app.label}", Modifier.fillMaxWidth(), action = ImeAction.Done,
                onDone = { vm.rename(app, name); renaming = false },
            )
            if (filing) Chips {
                state.settings.folders.forEach { f ->
                    val inside = app.packageName in f.apps
                    Pill(f.name.ifBlank { "Folder" }, selected = inside) { vm.putInFolder(f.id, app, !inside) }
                }
                Pill("New folder", icon = Icons.Rounded.Add) { vm.addFolder(app.category.name, app) }
            }
            GlassField(
                picker.query, vm::pickerQuery, "Search for artwork", Modifier.fillMaxWidth(), Icons.Rounded.Search, action = ImeAction.Search, onDone = vm::findArt,
            )
            Chips {
                ArtSlot.entries.forEach { slot -> Pill(slot.label, selected = picker.slot == slot) { vm.pickerSlot(slot) } }
                if (picker.slot != ArtSlot.HERO && app.grid != null) Pill("Logo over poster", icon = if (app.logoOnPoster) Icons.Rounded.Check else null, selected = app.logoOnPoster) { vm.logoOnPoster(app, !app.logoOnPoster) }
                if (picker.slot != ArtSlot.GRID && app.hero != null) Pill("Logo over banner", icon = if (app.logoOnBanner) Icons.Rounded.Check else null, selected = app.logoOnBanner) { vm.logoOnBanner(app, !app.logoOnBanner) }
                Pill("Search the web", icon = Icons.Rounded.Language) { vm.webArt(true) }
                Pill("From phone", icon = Icons.Rounded.Image) { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                Pill("Paste a link", icon = Icons.Rounded.Link) { link = if (link == null) "" else null }
                Pill("Reset", icon = Icons.Rounded.Refresh) { vm.resetArt() }
            }
            link?.let { text ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    GlassField(text, { link = it }, "https://…", Modifier.weight(1f), Icons.Rounded.Link, link = true, onDone = { vm.pinUrl(text) })
                    Pill("Use", selected = true, enabled = text.isNotBlank() && picker.saving == null) { vm.pinUrl(text) }
                }
            }
            if (sources.size > 1) Chips {
                Pill("All", selected = picker.source == null) { vm.pickerSource(null) }
                sources.forEach { s -> Pill(s, selected = picker.source == s) { vm.pickerSource(s) } }
            }
        }
    }
}

/** The controls scroll away with the pictures, so choosing gets nearly the whole sheet. */
@Composable
private fun Results(results: List<ArtCandidate>, picker: PickerState, app: com.leumas.launcher.ui.HomeItem.App, vm: LauncherViewModel, modifier: Modifier, empty: @Composable () -> Unit, controls: @Composable () -> Unit) {
    val (min, ratio) = when (picker.slot) { ArtSlot.GRID -> 112.dp to 2f / 3f; ArtSlot.HERO -> 260.dp to 2.4f; ArtSlot.LOGO -> 170.dp to 1.9f }
    LazyVerticalGrid(
        GridCells.Adaptive(min), modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp, 4.dp, 20.dp, 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "controls", span = { GridItemSpan(maxLineSpan) }) { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { controls() } }
        if (results.isEmpty()) item(key = "empty", span = { GridItemSpan(maxLineSpan) }) { empty() }
        items(results, key = { it.url }) { art ->
            val shape = RoundedCornerShape(16.dp)
            Box(
                Modifier.fillMaxWidth().aspectRatio(ratio).glass(shape)
                    .clickable(enabled = picker.saving == null, onClickLabel = "Use this for ${app.title}") { vm.pin(art) },
            ) {
                val logo = picker.slot == ArtSlot.LOGO
                AsyncImage(
                    com.leumas.launcher.ui.components.artModel(art.thumb), "${art.source} artwork, ${art.width} by ${art.height}",
                    Modifier.fillMaxSize().padding(if (logo) 16.dp else 0.dp), contentScale = if (logo) ContentScale.Fit else ContentScale.Crop,
                )
                Text(
                    art.source, Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(7.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 7.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                )
                if (picker.saving == art.url) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Periwinkle)
            }
        }
    }
}

@Composable
private fun Chips(content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { content() }
}
