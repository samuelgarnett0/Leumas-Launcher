package com.leumas.launcher.ui.folder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.leumas.launcher.data.media.CatalogueLink
import com.leumas.launcher.data.media.CataloguesRepository
import com.leumas.launcher.data.media.Title
import com.leumas.launcher.data.settings.Folder
import com.leumas.launcher.ui.HomeItem
import com.leumas.launcher.ui.HomeState
import com.leumas.launcher.ui.LauncherViewModel
import com.leumas.launcher.ui.Overlay
import com.leumas.launcher.ui.Posture
import com.leumas.launcher.ui.components.CentredNote
import com.leumas.launcher.ui.components.GlassField
import com.leumas.launcher.ui.components.GlassIconButton
import com.leumas.launcher.ui.components.OverlayBar
import com.leumas.launcher.ui.components.OverlayScaffold
import com.leumas.launcher.ui.components.Pill
import com.leumas.launcher.ui.components.PosterCard
import com.leumas.launcher.ui.components.ReleaseCard
import com.leumas.launcher.ui.settings.Note
import com.leumas.launcher.ui.settings.Section
import kotlinx.coroutines.launch

/** What's inside a folder: its apps, then each of its lists. */
@Composable
fun FolderScreen(id: String, state: HomeState, posture: Posture, vm: LauncherViewModel) = OverlayScaffold {
    val folder = state.settings.folders.firstOrNull { it.id == id } ?: return@OverlayScaffold
    // A list that's missing is loading; an empty one couldn't be loaded.
    val lists = remember(id) { mutableStateMapOf<String, List<Title>>() }
    LaunchedEffect(folder.lists) { folder.lists.forEach { link -> launch { lists[link.url] = vm.titles(link).orEmpty() } } }
    val apps = folder.apps.mapNotNull { pkg -> state.apps.firstOrNull { it.packageName == pkg } }
    val side = if (posture.unfolded) 28.dp else 16.dp
    Column(Modifier.fillMaxSize().padding(top = 10.dp), Arrangement.spacedBy(12.dp)) {
        OverlayBar(folder.name, vm::back, Modifier.padding(horizontal = side)) {
            GlassIconButton(Icons.Rounded.Edit, "Change this folder") { vm.show(Overlay.FolderEdit(id)) }
        }
        if (apps.isEmpty() && folder.lists.isEmpty()) CentredNote("Empty folder", "Add apps, films and series with the pencil above.")
        LazyVerticalGrid(
            GridCells.Adaptive(if (posture.unfolded) 126.dp else 104.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(side, 6.dp, side, 32.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(apps, key = { it.key }) { app -> PosterCard(app, false, { vm.open(app) }, { vm.menu(app) }, Modifier.fillMaxWidth()) }
            folder.lists.forEach { link ->
                item(key = link.url, span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.padding(top = 10.dp)) {
                        Text(link.name.replaceFirstChar { it.uppercase() }, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                        val found = lists[link.url]
                        if (found == null) Note("Loading…") else if (found.isEmpty()) Note("This list couldn't be loaded.")
                    }
                }
                items(lists[link.url].orEmpty().filter { it.poster != null }.distinctBy { it.id }, key = { link.url + it.id }) { title ->
                    val item = HomeItem.Release(title)
                    ReleaseCard(item, null, null, false, { vm.open(item) }, Modifier.fillMaxWidth().aspectRatio(126f / 186f))
                }
            }
        }
    }
}

/** Naming and filling a folder. */
@Composable
fun FolderEditScreen(id: String, state: HomeState, posture: Posture, vm: LauncherViewModel) = OverlayScaffold {
    val folder = state.settings.folders.firstOrNull { it.id == id } ?: return@OverlayScaffold
    fun change(to: (Folder) -> Folder) = vm.editFolder(id, to)
    val side = if (posture.unfolded) 28.dp else 16.dp
    Column(Modifier.fillMaxSize().padding(top = 10.dp), Arrangement.spacedBy(12.dp)) {
        OverlayBar(folder.name.ifBlank { "Folder" }, vm::back, Modifier.padding(horizontal = side))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(side, 0.dp, side, 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Section("Folder", "Its card sits at the front of the row you choose.") {
                    var name by remember(id) { mutableStateOf(folder.name) }
                    GlassField(name, { name = it; change { f -> f.copy(name = it.trim()) } }, "Name")
                    Pills { state.settings.rows.filter { it.kind.isApps }.forEach { row -> Pill(row.title, selected = folder.row == row.id) { change { it.copy(row = row.id) } } } }
                    if (folder.apps.isNotEmpty()) {
                        Text("Picture on the card", style = MaterialTheme.typography.titleSmall)
                        Pills {
                            Pill("Collage", selected = folder.cover.isBlank()) { change { it.copy(cover = "") } }
                            state.apps.filter { it.packageName in folder.apps }.forEach { app ->
                                Pill(app.title, selected = folder.cover == app.packageName) { change { it.copy(cover = app.packageName) } }
                            }
                        }
                    }
                    Pill("Delete folder", icon = Icons.Rounded.Delete) { vm.deleteFolder(id) }
                }
            }
            item {
                Section("Films and series", "They open in Nuvio.") {
                    var link by remember { mutableStateOf("") }
                    var offered by remember { mutableStateOf<List<CatalogueLink>?>(null) }
                    var adding by remember { mutableStateOf(false) }
                    val scope = rememberCoroutineScope()
                    if (folder.lists.isNotEmpty()) Pills {
                        folder.lists.forEach { l -> Pill(l.name, icon = Icons.Rounded.Close, selected = true) { change { it.copy(lists = it.lists - l) } } }
                    }
                    Note("For one service, such as everything on Netflix, paste the link of an add-on that lists it. Any add-on you use in Nuvio works.")
                    GlassField(link, { link = it }, "Add-on link", link = true)
                    Pills {
                        Pill(if (adding) "Reading…" else "Show its lists", enabled = link.isNotBlank() && !adding) {
                            adding = true
                            scope.launch { offered = vm.addonLists(link); adding = false }
                        }
                        if (offered != null) Pill("Built-in lists") { offered = null }
                    }
                    Pills {
                        (offered ?: CataloguesRepository.BUILT_IN).filter { l -> folder.lists.none { it.url == l.url } }.take(80).forEach { l ->
                            Pill(l.name, icon = Icons.Rounded.Add) { change { it.copy(lists = it.lists + l) } }
                        }
                    }
                }
            }
            item {
                Section("Apps", "Apps in a folder leave their category's row. They stay in Library, Favourites and Continue.") {
                    var query by remember { mutableStateOf("") }
                    GlassField(query, { query = it }, "Search apps")
                    Pills {
                        state.apps.filter { it.title.contains(query.trim(), true) }.sortedWith(compareBy({ it.packageName !in folder.apps }, { it.title.lowercase() })).forEach { app ->
                            val inside = app.packageName in folder.apps
                            Pill(app.title, icon = if (inside) Icons.Rounded.Close else Icons.Rounded.Add, selected = inside) { vm.putInFolder(id, app, !inside) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Pills(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
