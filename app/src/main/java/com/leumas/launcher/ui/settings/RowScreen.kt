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
import androidx.compose.material.icons.rounded.Remove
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
import com.leumas.launcher.data.settings.CardShape
import com.leumas.launcher.data.settings.HomeRow
import com.leumas.launcher.data.settings.RowKind
import com.leumas.launcher.data.settings.RowSize
import com.leumas.launcher.data.settings.WidgetSpot
import com.leumas.launcher.icons.AppIcon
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
            item { LookSection(row, vm) }
            if (row.kind.isApps) item {
                Section("Folders", "A folder is one card that opens to show apps, films and series.") {
                    Pills {
                        state.settings.folders.filter { it.row == row.id }.forEach { f -> Pill(f.name.ifBlank { "Folder" }) { vm.show(Overlay.FolderEdit(f.id)) } }
                        Pill("Add a folder", icon = Icons.Rounded.Add) { vm.addFolder(row.id) }
                    }
                }
            }
            when (row.kind) {
                RowKind.APPS -> item { AppsSection(row, state, vm) }
                RowKind.CHANNELS -> item {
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
                    items(widgets.orEmpty().filter { query.isBlank() || "${it.app} ${it.label}".contains(query.trim(), true) }, key = { it.info.provider.flattenToString() + it.label }) { choice ->
                        ChoiceRow(choice) { system.addWidget(row.id, choice) }
                    }
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun LookSection(row: HomeRow, vm: LauncherViewModel) = Section("Look", if (row.kind.custom) "Your own row." else "Leave the name empty to use \"${row.kind.label}\".") {
    var name by remember(row.id) { mutableStateOf(row.name) }
    GlassField(name, { name = it; vm.editRow(row.id) { r -> r.copy(name = it.trim()) } }, "Name")
    if (row.kind != RowKind.WIDGETS) Pills { CardShape.entries.forEach { s -> Pill(s.label, selected = row.shape == s) { vm.editRow(row.id) { it.copy(shape = s) } } } }
    Pills { RowSize.entries.forEach { s -> Pill(s.label, selected = row.size == s) { vm.editRow(row.id) { it.copy(size = s) } } } }
    Pills {
        Pill(if (row.hidden) "Show on home" else "Hide from home") { vm.editRow(row.id) { it.copy(hidden = !it.hidden) } }
        if (row.kind.custom) Pill("Delete row", icon = Icons.Rounded.Delete) { vm.deleteRow(row) }
    }
}

@Composable
private fun AppsSection(row: HomeRow, state: HomeState, vm: LauncherViewModel) {
    var query by remember(row.id) { mutableStateOf("") }
    Section("Apps", "They appear in the order you pick them.") {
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
