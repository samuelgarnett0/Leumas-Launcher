package com.leumas.launcher.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.leumas.launcher.data.apps.WidgetChoice
import com.leumas.launcher.data.apps.Widgets
import com.leumas.launcher.data.settings.CardNames
import com.leumas.launcher.data.settings.CardShape
import com.leumas.launcher.data.settings.HomeRow
import com.leumas.launcher.data.settings.RowKind
import com.leumas.launcher.data.settings.RowSize
import com.leumas.launcher.data.settings.WidgetSpot
import com.leumas.launcher.data.settings.arranged
import com.leumas.launcher.icons.AppIcon
import com.leumas.launcher.ui.HomeItem
import com.leumas.launcher.ui.components.OrderList
import com.leumas.launcher.ui.home.appCards
import com.leumas.launcher.ui.HomeState
import com.leumas.launcher.ui.LauncherViewModel
import com.leumas.launcher.ui.Overlay
import com.leumas.launcher.ui.Posture
import com.leumas.launcher.ui.SystemHooks
import com.leumas.launcher.ui.components.GlassField
import com.leumas.launcher.ui.components.GlassIconButton
import com.leumas.launcher.ui.components.OverlayBar
import com.leumas.launcher.ui.components.OverlayScaffold
import com.leumas.launcher.ui.components.Pill
import com.leumas.launcher.ui.components.glass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Everything about one carousel. */
@Composable
fun RowScreen(id: String, state: HomeState, posture: Posture, system: SystemHooks, vm: LauncherViewModel) = OverlayScaffold {
    val row = state.settings.rows.firstOrNull { it.id == id } ?: return@OverlayScaffold
    val side = if (posture.unfolded) 28.dp else 16.dp
    val widgets by produceState<List<WidgetChoice>?>(null, row.kind) {
        if (row.kind == RowKind.WIDGETS) value = withContext(Dispatchers.Default) { vm.widgetChoices() }
    }
    var query by remember(id) { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(top = 10.dp), Arrangement.spacedBy(12.dp)) {
        OverlayBar(row.title, vm::back, Modifier.padding(horizontal = side))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(side, 0.dp, side, 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { LookSection(row, state, vm) }
            item { OpensSection(row, state, vm) }
            if (row.kind.isApps) item {
                Section("Folders", "A folder is one card that opens to show apps, films and series.") {
                    Pills {
                        state.settings.folders.filter { it.row == row.id }.forEach { f -> Pill(f.name.ifBlank { "Folder" }) { vm.show(Overlay.FolderEdit(f.id)) } }
                        Pill("Add a folder", icon = Icons.Rounded.Add) { vm.addFolder(row.id) }
                    }
                }
            }
            if (row.kind.isApps) item { OrderSection(row, state, vm) }
            when (row.kind) {
                RowKind.APPS -> item { AppsSection(row, state, vm) }
                RowKind.CHANNELS -> item {
                    if (row.groups.size > 1) Section("Order", "Drag the handles, or use the arrows.") {
                        OrderList(row.groups, { it }, { it }, { keys -> vm.editRow(row.id) { it.copy(groups = it.groups.arranged(keys) { g -> g }) } }) { OrderName(it) }
                    }
                    if (row.groups.size > 1) androidx.compose.foundation.layout.Spacer(Modifier.size(14.dp))
                    Section("Channel groups", if (state.tvGroups.isEmpty()) "Add your live TV in Settings first." else "The first channels of each group you choose.") {
                        GlassField(query, { query = it }, "Search ${state.tvGroups.size} groups")
                        Pills {
                            state.tvGroups.filter { it.name.contains(query.trim(), true) }.sortedByDescending { it.name in row.groups }.take(150).forEach { group ->
                                val on = group.name in row.groups
                                Pill("${group.name}  ${group.count}", icon = if (on) Icons.Rounded.Close else Icons.Rounded.Add, selected = on) {
                                    vm.editRow(row.id) { it.copy(groups = if (on) it.groups - group.name else it.groups + group.name) }
                                }
                            }
                        }
                    }
                }
                RowKind.WIDGETS -> {
                    if (row.widgets.isNotEmpty()) item { PlacedSection(row, vm) }
                    item {
                        Section("Add a widget", "Android may ask once whether Leumas can show widgets.") {
                            GlassField(query, { query = it }, "Search widgets")
                            if (widgets == null) Note("Finding widgets…")
                        }
                    }
                    items(widgets.orEmpty().distinctBy { "${it.info.provider.flattenToString()} ${it.info.profile} ${it.label}" }.filter { query.isBlank() || "${it.app} ${it.label}".contains(query.trim(), true) }, key = { "${it.info.provider.flattenToString()} ${it.info.profile} ${it.label}" }) { choice ->
                        ChoiceRow(choice) { system.addWidget(row.id, choice) }
                    }
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun LookSection(row: HomeRow, state: HomeState, vm: LauncherViewModel) = Section("Look", if (row.kind.custom) "Your own row." else "Leave the name empty to use \"${row.kind.label}\".") {
    var name by remember(row.id) { mutableStateOf(row.name) }
    GlassField(name, { name = it; vm.editRow(row.id) { r -> r.copy(name = it.trim()) } }, "Name")
    if (row.kind != RowKind.WIDGETS) Pills { CardShape.entries.forEach { s -> Pill(s.label, selected = row.shape == s) { vm.editRow(row.id) { it.copy(shape = s) } } } }
    Pills { RowSize.entries.forEach { s -> Pill(s.label, selected = row.size == s) { vm.editRow(row.id) { it.copy(size = s) } } } }
    if (row.kind.hasNames && row.shape != CardShape.WIDE) {
        Text("Names", style = MaterialTheme.typography.titleSmall)
        NamePills(row.names) { n -> vm.editRow(row.id) { it.copy(names = n) } }
        if (row.names != CardNames.NEVER) NamePlace(row.nameOnCard) { on -> vm.editRow(row.id) { it.copy(nameOnCard = on) } }
    }
    Pills {
        Pill(if (row.hidden) "Show on home" else "Hide from home") { vm.editRow(row.id) { it.copy(hidden = !it.hidden) } }
        val at = state.settings.rows.indexOfFirst { it.id == row.id }
        Pill("Move row up", icon = Icons.Rounded.KeyboardArrowUp, enabled = at > 0) { vm.moveRow(row.id, -1) }
        Pill("Move row down", icon = Icons.Rounded.KeyboardArrowDown, enabled = at < state.settings.rows.lastIndex) { vm.moveRow(row.id, 1) }
        if (row.kind.custom) Pill("Delete row", icon = Icons.Rounded.Delete) { vm.deleteRow(row) }
    }
}

/** Where a tap on the row's name goes. */
@Composable
private fun OpensSection(row: HomeRow, state: HomeState, vm: LauncherViewModel) {
    val chosen = state.opens(row)
    var choosing by remember(row.id) { mutableStateOf(false) }
    var query by remember(row.id) { mutableStateOf("") }
    val usual = when (row.kind) {
        RowKind.VIDEOS -> "MeeTube"
        RowKind.MUSIC -> "MeeTube's music"
        RowKind.SPORT -> "Nuvio's sports"
        RowKind.NEW_RELEASES, RowKind.TOP_SHOWS, RowKind.TOP_FILMS -> "Nuvio"
        RowKind.TV -> "Live TV"
        RowKind.MEDIA, RowKind.GAMING, RowKind.DAILY, RowKind.TOOLS -> "All its apps"
        RowKind.APPS, RowKind.CHANNELS, RowKind.WIDGETS -> "This page"
        RowKind.FAVOURITES, RowKind.CONTINUE -> "Nothing"
    }
    Section("Tapping its name opens", "Its own app or page, or any app you choose.") {
        Pills {
            Pill(usual, selected = chosen == null) { choosing = false; vm.editRow(row.id) { it.copy(opens = "") } }
            if (chosen != null) Pill(chosen.title, selected = true) { choosing = !choosing }
            Pill(if (chosen == null) "Choose an app" else "Another app") { choosing = !choosing }
        }
        if (choosing) {
            GlassField(query, { query = it }, "Find an app")
            Pills {
                state.apps.filter { it.packageName != row.opens && it.title.contains(query.trim(), true) }.sortedBy { it.title.lowercase() }.forEach { app ->
                    Pill(app.title) { choosing = false; query = ""; vm.editRow(row.id) { it.copy(opens = app.packageName) } }
                }
            }
        }
    }
}

@Composable
private fun AppsSection(row: HomeRow, state: HomeState, vm: LauncherViewModel) {
    var query by remember(row.id) { mutableStateOf("") }
    Section("Apps", "Tap to add one, and tap a chosen one to take it off.") {
        val chosen = row.apps.mapNotNull { pkg -> state.apps.firstOrNull { it.packageName == pkg } }
        if (chosen.isNotEmpty()) Pills {
            chosen.forEach { app -> Pill(app.title, icon = Icons.Rounded.Close, selected = true) { vm.editRow(row.id) { it.copy(apps = it.apps - app.packageName) } } }
        }
        GlassField(query, { query = it }, "Search apps")
        Pills {
            state.apps.filter { it.packageName !in row.apps && it.title.contains(query.trim(), true) }.sortedBy { it.title.lowercase() }.forEach { app ->
                Pill(app.title, icon = Icons.Rounded.Add) { vm.editRow(row.id) { it.copy(apps = it.apps + app.packageName) } }
            }
        }
    }
}

@Composable
internal fun NamePills(chosen: CardNames?, onPick: (CardNames) -> Unit) = Pills { CardNames.entries.forEach { n -> Pill(n.label, selected = chosen == n) { onPick(n) } } }

@Composable
internal fun NamePlace(onCard: Boolean?, onPick: (Boolean) -> Unit) = Pills {
    Pill("Under the card", selected = onCard == false) { onPick(false) }
    Pill("On the card", selected = onCard == true) { onPick(true) }
}

@Composable
internal fun androidx.compose.foundation.layout.RowScope.OrderName(name: String) =
    Text(name, Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** The row's cards, to put in any order. */
@Composable
private fun OrderSection(row: HomeRow, state: HomeState, vm: LauncherViewModel) {
    val cards = appCards(row, state)
    if (cards.size < 2) return
    Section("Order", "Drag the handles, or use the arrows. New ones go at the end.") {
        if (row.order.isNotEmpty()) Pills { Pill("Back to the usual order", icon = Icons.Rounded.Refresh) { vm.arrange(row.id, emptyList()) } }
        OrderList(cards, { it.key }, { it.title }, { keys -> vm.arrange(row.id, keys) }) { card ->
            val pkg = (card as? HomeItem.App)?.packageName
            if (pkg != null) AsyncImage(AppIcon(pkg), null, Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)))
            else Icon(Icons.Rounded.Folder, null, Modifier.size(32.dp).padding(4.dp))
            OrderName(card.title.ifBlank { "Folder" })
        }
    }
}

@Composable
private fun PlacedSection(row: HomeRow, vm: LauncherViewModel) = Section("On this row", "Change how wide and tall each one is, and their order.") {
    row.widgets.forEachIndexed { i, spot ->
        fun change(to: WidgetSpot) = vm.editRow(row.id) { r -> r.copy(widgets = r.widgets.map { if (it.id == spot.id) to else it }) }
        val name = remember(spot.id) { vm.widgetName(spot) } ?: "Missing widget"
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                GlassIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Move $name earlier", bare = true) { vm.moveWidget(row.id, i, -1) }
                GlassIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Move $name later", bare = true) { vm.moveWidget(row.id, i, 1) }
                GlassIconButton(Icons.Rounded.Close, "Remove $name", bare = true) { vm.removeWidget(row.id, spot) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Stepper("Width", spot.width) { change(spot.copy(width = (spot.width + it).coerceIn(Widgets.WIDTH))) }
                Stepper("Height", spot.height) { change(spot.copy(height = (spot.height + it).coerceIn(Widgets.HEIGHT))) }
            }
        }
    }
}

@Composable
private fun Stepper(label: String, value: Int, onStep: (Int) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    GlassIconButton(Icons.Rounded.Remove, "$label smaller", bare = true) { onStep(-20) }
    Text("$label $value", style = MaterialTheme.typography.bodyMedium)
    GlassIconButton(Icons.Rounded.Add, "$label larger", bare = true) { onStep(20) }
}

@Composable
private fun ChoiceRow(choice: WidgetChoice, onAdd: () -> Unit) {
    val context = LocalContext.current
    val preview by produceState<Any?>(null, choice.info) {
        value = withContext(Dispatchers.IO) { runCatching { choice.info.loadPreviewImage(context, 0) }.getOrNull() }
    }
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().glass(shape, 0.75f).clickable(role = Role.Button, onClickLabel = "Add", onClick = onAdd).padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(104.dp, 72.dp).clip(RoundedCornerShape(10.dp)), Alignment.Center) {
            AsyncImage(preview ?: AppIcon(choice.info.provider.packageName), null, if (preview != null) Modifier.fillMaxSize() else Modifier.size(44.dp), contentScale = ContentScale.Fit)
        }
        Column(Modifier.weight(1f)) {
            Text(choice.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${choice.app}  ·  ${choice.width} × ${choice.height}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
internal fun Pills(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
