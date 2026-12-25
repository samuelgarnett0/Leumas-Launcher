package com.leumas.launcher.ui.drawer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.leumas.launcher.data.art.TitleMatch
import com.leumas.launcher.data.db.Category
import com.leumas.launcher.ui.HomeActions
import com.leumas.launcher.ui.HomeItem
import com.leumas.launcher.ui.HomeState
import com.leumas.launcher.ui.Overlay
import com.leumas.launcher.ui.Posture
import com.leumas.launcher.ui.components.CentredNote
import com.leumas.launcher.ui.components.GlassField
import com.leumas.launcher.ui.components.OverlayBar
import com.leumas.launcher.ui.components.OverlayScaffold
import com.leumas.launcher.ui.components.Pill
import com.leumas.launcher.ui.components.PosterCard

/** Every app as a cover, filtered as you type. Enter opens the first match. */
@Composable
fun DrawerScreen(state: HomeState, posture: Posture, actions: HomeActions, start: Overlay.Drawer = Overlay.Drawer()) = OverlayScaffold {
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(start.category) }
    val typing = remember { FocusRequester() }
    LaunchedEffect(start) { if (start.search) runCatching { typing.requestFocus() } }
    val wanted = TitleMatch.normalise(query)
    val shown = state.apps
        .filter { category == null || it.category == category }
        .filter { wanted.isEmpty() || wanted in TitleMatch.normalise(it.title) }
        .sortedWith(
            compareByDescending<HomeItem.App> { wanted.isNotEmpty() && TitleMatch.normalise(it.title).startsWith(wanted) }
                .thenBy(java.text.Collator.getInstance()) { it.title },
        )
    val side = if (posture.unfolded) 28.dp else 16.dp
    Column(Modifier.fillMaxSize().padding(top = 10.dp), Arrangement.spacedBy(12.dp)) {
        OverlayBar("All apps", { actions.show(Overlay.None) }, Modifier.padding(horizontal = side))
        GlassField(
            query, { query = it }, "Search ${state.apps.size} apps", Modifier.padding(horizontal = side).focusRequester(typing), Icons.Rounded.Search,
            action = ImeAction.Go, onDone = { if (query.isNotBlank()) shown.firstOrNull()?.let(actions::open) },
        )
        LazyRow(contentPadding = PaddingValues(horizontal = side), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            item { Pill("All", selected = category == null) { category = null } }
            items(Category.entries) { c -> Pill(c.label, selected = category == c) { category = c } }
        }
        if (shown.isEmpty()) CentredNote("No apps found", "Binned apps are kept in Settings, under Bin.")
        LazyVerticalGrid(
            if (posture.unfolded) GridCells.Adaptive(138.dp) else GridCells.Adaptive(104.dp), Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = side, end = side, top = 6.dp, bottom = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(shown, key = { it.key }) { app ->
                PosterCard(app, false, { actions.open(app) }, { actions.menu(app) }, Modifier.fillMaxWidth().animateItem())
            }
        }
    }
}
