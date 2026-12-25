package com.leumas.launcher.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.leumas.launcher.data.settings.DockAction
import com.leumas.launcher.data.settings.DockItem
import com.leumas.launcher.data.settings.moved
import com.leumas.launcher.ui.HomeState
import com.leumas.launcher.ui.LauncherViewModel
import com.leumas.launcher.ui.Overlay
import com.leumas.launcher.ui.Posture
import com.leumas.launcher.ui.components.GlassField
import com.leumas.launcher.ui.components.OverlayBar
import com.leumas.launcher.ui.components.OverlayScaffold
import com.leumas.launcher.ui.components.Pill
import com.leumas.launcher.ui.home.DOCK_GLYPHS
import com.leumas.launcher.ui.home.DOCK_HEIGHT
import com.leumas.launcher.ui.home.DockBar
import com.leumas.launcher.ui.home.dockWidth
import com.leumas.launcher.ui.home.title

/** The bottom bar's editor. The bar itself is at the top: tap a button to change it below. */
@Composable
fun DockScreen(state: HomeState, posture: Posture, vm: LauncherViewModel) = OverlayScaffold {
    val items = state.settings.dock
    var chosen by rememberSaveable { mutableStateOf(items.first().id) }
    val at = items.indexOfFirst { it.id == chosen }.coerceAtLeast(0)
    val item = items[at]
    val side = if (posture.unfolded) 28.dp else 16.dp
    Column(Modifier.fillMaxSize().padding(top = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        OverlayBar("Bottom bar", { vm.show(Overlay.None) }, Modifier.padding(horizontal = side))
        DockBar(items, state, at, { chosen = items[it].id }, {}, 1f, Modifier.padding(horizontal = side).widthIn(max = dockWidth(items.size)).fillMaxWidth().height(DOCK_HEIGHT))
        LazyColumn(Modifier.widthIn(max = 760.dp).fillMaxSize(), contentPadding = PaddingValues(side, 4.dp, side, 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item(key = "button") {
                Section(item.title(state), "Tap a button on the bar above to change it.") {
                    Pills {
                        Pill("Move left", icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft, enabled = at > 0) { vm.editDock { it.moved(item.id, -1) } }
                        Pill("Move right", icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight, enabled = at < items.lastIndex) { vm.editDock { it.moved(item.id, 1) } }
                        Pill("Remove", icon = Icons.Rounded.Delete, enabled = items.size > 1) {
                            chosen = (items.getOrNull(at + 1) ?: items[maxOf(0, at - 1)]).id
                            vm.editDock { list -> list.filterNot { it.id == item.id } }
                        }
                        Pill("Add a button", icon = Icons.Rounded.Add, enabled = items.size < DockItem.MOST) {
                            // Something that isn't on the bar yet, right after this one.
                            val action = DockAction.entries.firstOrNull { a -> a != DockAction.APP && items.none { it.action == a } } ?: DockAction.LIBRARY
                            val new = DockItem(action, id = java.util.UUID.randomUUID().toString())
                            vm.editDock { list -> list.toMutableList().apply { add((indexOfFirst { it.id == item.id } + 1), new) } }
                            chosen = new.id
                        }
                    }
                    key(item.id) {
                        var name by remember { mutableStateOf(item.name) }
                        GlassField(name, { name = it; vm.editDockItem(item.id) { i -> i.copy(name = name.trim()) } }, "Name")
                    }
                    Pills {
                        Pill("Put the usual bar back") { chosen = DockItem.START.first().id; vm.editDock { DockItem.START } }
                        Pill("All settings") { vm.show(Overlay.Settings) }
                    }
                }
            }
            item(key = "icon") { IconSection(item, vm) }
            item(key = "opens") { OpensSection(item, state, vm) }
        }
    }
}

@Composable
private fun IconSection(item: DockItem, vm: LauncherViewModel) = Section("Icon", "Pick one, or use a picture of your own.") {
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { vm.dockPicture(item.id, it) } }
    Pills {
        Pill(if (item.action == DockAction.APP) "App's own" else "Usual", selected = item.icon.isBlank()) { vm.editDockItem(item.id) { it.copy(icon = "") } }
        Pill("From phone", icon = Icons.Rounded.Image, selected = item.icon.startsWith("/")) {
            photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        DOCK_GLYPHS.forEach { (name, glyph) ->
            val on = item.icon == name
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(if (on) Color.White else Color.Transparent)
                    .clickable(role = Role.RadioButton) { vm.editDockItem(item.id) { it.copy(icon = name) } }
                    .semantics { contentDescription = "$name icon"; selected = on },
                Alignment.Center,
            ) { Icon(glyph(), null, Modifier.size(26.dp), tint = if (on) Color.Black else Color.White.copy(alpha = 0.85f)) }
        }
    }
}

@Composable
private fun OpensSection(item: DockItem, state: HomeState, vm: LauncherViewModel) = Section("Opens", "A page, a kind of app, a folder, or any app on the phone.") {
    // A name or icon chosen for what it did before would no longer fit.
    fun set(action: DockAction, target: String = "") = vm.editDockItem(item.id) { if (it.action == action && it.target == target) it else DockItem(action, target, id = it.id) }
    val tube = setOf(DockAction.SUBSCRIPTIONS, DockAction.SHORTS, DockAction.VIDEO_SEARCH, DockAction.MEETUNE)
    Pills {
        DockAction.entries.filter { it != DockAction.APP && it != DockAction.FOLDER && (it !in tube || state.meeTubePackage != null) }.forEach { a ->
            Pill(if (a == DockAction.MORE) "Settings" else a.label, selected = item.action == a) { set(a) }
        }
        state.settings.folders.forEach { f ->
            Pill(f.name.ifBlank { "Folder" }, icon = DOCK_GLYPHS.getValue("Folder")(), selected = item.action == DockAction.FOLDER && item.target == f.id) { set(DockAction.FOLDER, f.id) }
        }
    }
    var query by rememberSaveable { mutableStateOf("") }
    GlassField(query, { query = it }, "Search apps")
    Pills {
        state.apps.filter { it.title.contains(query.trim(), true) }
            .sortedWith(compareByDescending<com.leumas.launcher.ui.HomeItem.App> { item.action == DockAction.APP && it.packageName == item.target }.thenBy { it.title.lowercase() })
            .forEach { app -> Pill(app.title, selected = item.action == DockAction.APP && item.target == app.packageName) { set(DockAction.APP, app.packageName) } }
    }
}
