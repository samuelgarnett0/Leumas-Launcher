package com.leumas.launcher.ui.home

import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.leumas.launcher.data.db.Category
import com.leumas.launcher.data.media.MeeTubeConnector
import com.leumas.launcher.ui.HomeActions
import com.leumas.launcher.ui.HomeItem
import com.leumas.launcher.ui.HomeState
import com.leumas.launcher.ui.Overlay
import com.leumas.launcher.ui.Posture
import com.leumas.launcher.ui.clockTime
import com.leumas.launcher.ui.components.AppCapsule
import com.leumas.launcher.ui.components.CentredNote
import com.leumas.launcher.ui.components.ChannelCard
import com.leumas.launcher.ui.components.GameCard
import com.leumas.launcher.ui.components.GlassIconButton
import com.leumas.launcher.ui.components.Pill
import com.leumas.launcher.ui.components.PosterCard
import com.leumas.launcher.ui.components.VideoCard
import com.leumas.launcher.ui.components.WatchingCard
import com.leumas.launcher.ui.components.LocalHaze
import com.leumas.launcher.ui.components.frosted
import com.leumas.launcher.ui.lastOpened
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

@Composable
fun HomeScreen(state: HomeState, posture: Posture, actions: HomeActions, goHome: Flow<Unit>, active: Boolean) {
    if (!state.ready) return
    if (posture.unfolded) UnfoldedHome(state, posture, actions, goHome) else FoldedHome(state, actions, goHome)
}

/** First tap brings an app to the hero, the second opens it; the folded screen opens straight away. */
private fun HomeActions.tap(item: HomeItem, state: HomeState, unfolded: Boolean) {
    if (!unfolded || state.settings.oneTapLaunch || state.selected?.key == item.key) open(item) else select(item)
}

// ---- unfolded: about 4:3

@Composable
private fun UnfoldedHome(state: HomeState, posture: Posture, actions: HomeActions, goHome: Flow<Unit>) {
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { goHome.collect { list.animateScrollToItem(0) } }
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = 28.dp
        val top = insets.calculateTopPadding()
        val hinge = posture.tabletopHinge?.let { with(LocalDensity.current) { it.toDp() } }
        // Hero, filters and the poster shelf fit one screen; half-folded, the hero fills the upper half.
        val hero = hinge?.let { (it - top - 78.dp).coerceIn(180.dp, 520.dp) } ?: (maxHeight * 0.41f).coerceIn(230.dp, 420.dp)
        val poster = ((maxHeight - top - hero - 190.dp) * (2f / 3f)).coerceIn(136.dp, 196.dp)
        LazyColumn(
            Modifier.fillMaxSize(), list,
            contentPadding = PaddingValues(top = top + 10.dp, bottom = insets.calculateBottomPadding() + 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "bar") { TopBar(state, actions, Modifier.padding(horizontal = side)) }
            item(key = "hero") { Hero(state, hero, compact = false, actions, Modifier.padding(horizontal = side)) }
            item(key = "filters") { Filters(state, actions, PaddingValues(horizontal = side)) }
            item(key = "posters") { PosterShelf(state, poster, side, actions) }
            shelves(state, side, 276.dp, unfolded = true, actions)
        }
    }
}

@Composable
private fun TopBar(state: HomeState, actions: HomeActions, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Row(Modifier.weight(1f), Arrangement.spacedBy(12.dp), Alignment.Bottom) {
            Text(context.clockTime(state.now), style = MaterialTheme.typography.headlineSmall)
            Text(
                android.text.format.DateFormat.format("EEEE d MMMM", state.now).toString(), Modifier.padding(bottom = 2.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.unsorted > 0) Pill("Sort ${state.unsorted}", icon = Icons.Rounded.Swipe) { actions.show(Overlay.Sorter) }
        if (state.nuvioPackage != null || state.channels.isNotEmpty()) GlassIconButton(Icons.Rounded.LiveTv, "Live TV") { actions.show(Overlay.LiveTv) }
        GlassIconButton(Icons.Rounded.Search, "Search all apps") { actions.show(Overlay.Drawer) }
        GlassIconButton(Icons.Rounded.Settings, "Settings") { actions.show(Overlay.Settings) }
    }
}

@Composable
private fun PosterShelf(state: HomeState, width: Dp, side: Dp, actions: HomeActions) {
    val apps = state.shown
    if (apps.isEmpty()) {
        CentredNote("Nothing here yet", "Swipe apps into ${state.filter?.label ?: "a category"} with Sort, or hold any app to move it.")
        return
    }
    val list = rememberLazyListState()
    LaunchedEffect(state.filter) { list.scrollToItem(0) }
    // After a swipe settles, the card at the front takes the stage. A tap doesn't move the shelf.
    val dragged by list.interactionSource.collectIsDraggedAsState()
    var swiped by remember { mutableStateOf(false) }
    LaunchedEffect(dragged) { if (dragged) swiped = true }
    LaunchedEffect(list, apps) {
        androidx.compose.runtime.snapshotFlow { list.isScrollInProgress }.distinctUntilChanged().filter { !it }.collect {
            if (swiped && !dragged) {
                swiped = false
                val atEnd = !list.canScrollForward
                val visible = list.layoutInfo.visibleItemsInfo
                val index = if (atEnd) visible.lastOrNull()?.index else visible.firstOrNull { it.offset >= -it.size / 3 }?.index
                index?.let(apps::getOrNull)?.let(actions::select)
            }
        }
    }
    LazyRow(
        state = list, contentPadding = PaddingValues(horizontal = side, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        flingBehavior = rememberSnapFlingBehavior(list, SnapPosition.Start),
    ) {
        items(apps, key = { it.key }, contentType = { "poster" }) { app ->
            PosterCard(
                app, state.selected?.key == app.key, { actions.tap(app, state, true) }, { actions.menu(app) },
                Modifier.width(width).animateItem(), onFocused = { actions.select(app) },
            )
        }
    }
}

// ---- folded: about 10:16

@Composable
private fun FoldedHome(state: HomeState, actions: HomeActions, goHome: Flow<Unit>) {
    val grid = rememberLazyGridState()
    LaunchedEffect(Unit) { goHome.collect { grid.animateScrollToItem(0) } }
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val underDock = remember { HazeState() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = 16.dp
        val columns = if (maxWidth < 600.dp) 2 else 4
        val hero = (maxHeight * 0.33f).coerceIn(200.dp, 290.dp)
        LazyVerticalGrid(
            GridCells.Fixed(columns), Modifier.fillMaxSize().hazeSource(underDock), grid,
            contentPadding = PaddingValues(
                start = side, end = side, top = insets.calculateTopPadding() + 8.dp, bottom = insets.calculateBottomPadding() + 104.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val full: (androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan) = { GridItemSpan(maxLineSpan) }
            item(key = "hero", span = full) { Hero(state, hero, compact = true, actions) }
            item(key = "filters", span = full) { Filters(state, actions, PaddingValues(bottom = 8.dp)) }
            if (state.shown.isEmpty()) item(key = "empty", span = full) {
                CentredNote("Nothing here yet", "Swipe apps into ${state.filter?.label ?: "a category"} with Sort, or hold any app to move it.")
            }
            fun posters(apps: List<HomeItem.App>) = items(apps, key = { it.key }, contentType = { "poster" }) { app ->
                PosterCard(
                    app, state.selected?.key == app.key, { actions.tap(app, state, false) }, { actions.menu(app) },
                    Modifier.fillMaxWidth().animateItem(), onFocused = { actions.select(app) },
                )
            }
            // Your most used covers, then what's on, then everything else: nothing is a long scroll away.
            val shelves = shelvesFor(state, actions)
            val first = if (shelves.isEmpty()) state.shown.size else columns * 2
            posters(state.shown.take(first))
            shelves.forEach { shelf ->
                item(key = "shelf:${shelf.title}", span = full) { ShelfRow(shelf, state, 0.dp, 208.dp, false, actions) }
            }
            if (state.shown.size > first) {
                item(key = "rest", span = full) { ShelfTitle(if (state.filter == null) "All apps" else "More ${state.filter.label}") }
                posters(state.shown.drop(first))
            }
        }
        // The dock is part of home, so it needs its own view of what's scrolling beneath it.
        CompositionLocalProvider(LocalHaze provides underDock) { Dock(state, actions, Modifier.align(Alignment.BottomCenter)) }
    }
}

@Composable
private fun Dock(state: HomeState, actions: HomeActions, modifier: Modifier = Modifier) {
    Row(
        modifier.navigationBarsPadding().padding(bottom = 12.dp).frosted(CircleShape).padding(horizontal = 10.dp, vertical = 7.dp),
        Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
    ) {
        GlassIconButton(Icons.Rounded.Apps, "All apps", size = 52.dp, bare = true) { actions.show(Overlay.Drawer) }
        GlassIconButton(Icons.Rounded.LiveTv, "Live TV", size = 52.dp, bare = true) { actions.show(Overlay.LiveTv) }
        GlassIconButton(Icons.Rounded.SportsSoccer, "Sports", size = 52.dp, bare = true) { actions.openSports() }
        Box {
            GlassIconButton(Icons.Rounded.Swipe, "Sort apps, ${state.unsorted} left", size = 52.dp, bare = true) { actions.show(Overlay.Sorter) }
            if (state.unsorted > 0) com.leumas.launcher.ui.components.Badge(
                if (state.unsorted > 99) "99+" else "${state.unsorted}", true, Modifier.align(Alignment.TopEnd),
            )
        }
        GlassIconButton(Icons.Rounded.Settings, "Settings", size = 52.dp, bare = true) { actions.show(Overlay.Settings) }
    }
}

// ---- shared

@Composable
private fun Filters(state: HomeState, actions: HomeActions, padding: PaddingValues) {
    LazyRow(contentPadding = padding, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        item { Pill("All", selected = state.filter == null) { actions.filter(null) } }
        items(Category.entries) { c -> Pill(c.label, selected = state.filter == c) { actions.filter(c) } }
    }
}

@Composable
private fun ShelfTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        if (action != null) Pill(action, onClick = onAction)
    }
}

private class Shelf(val title: String, val action: String? = null, val onAction: () -> Unit = {}, val items: List<HomeItem>, val header: List<Pair<String, () -> Unit>> = emptyList())

private fun shelvesFor(state: HomeState, actions: HomeActions): List<Shelf> = buildList {
    val recents: List<HomeItem> = (if (state.showsMedia) state.watching.take(8) else emptyList()) +
        state.recents.filter { state.filter == null || it.category == state.filter }
    if (recents.isNotEmpty()) add(Shelf(if (state.watching.isNotEmpty() && state.showsMedia) "Continue" else "Recently opened", items = recents))
    if (state.showsMedia) {
        if (state.channels.isNotEmpty()) add(Shelf("On now", "All channels", { actions.show(Overlay.LiveTv) }, state.channels))
        if (state.games.isNotEmpty()) add(Shelf("Sport", "Sports hub".takeIf { state.nuvioPackage != null }, actions::openSports, state.games))
        if (state.meeTubePackage != null) add(
            Shelf("MeeTube", items = state.videos, header = MeeTubeConnector.Shortcut.entries.map { it.label to { actions.openMeeTube(it) } }),
        )
    }
}

private fun LazyListScope.shelves(state: HomeState, side: Dp, card: Dp, unfolded: Boolean, actions: HomeActions) {
    shelvesFor(state, actions).forEach { shelf ->
        item(key = "shelf:${shelf.title}") { ShelfRow(shelf, state, side, card, unfolded, actions) }
    }
}

@Composable
private fun ShelfRow(shelf: Shelf, state: HomeState, side: Dp, width: Dp, unfolded: Boolean, actions: HomeActions) {
    Column {
        ShelfTitle(shelf.title, Modifier.padding(horizontal = side), shelf.action, shelf.onAction)
        if (shelf.header.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = side), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                items(shelf.header) { (label, go) -> Pill(label, onClick = go) }
            }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = side, vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(shelf.items, key = { it.key }, contentType = { it::class }) { item ->
                ItemCard(item, state, { actions.tap(item, state, unfolded) }, actions, Modifier.width(width).animateItem())
            }
        }
    }
}

@Composable
private fun ItemCard(item: HomeItem, state: HomeState, onClick: () -> Unit, actions: HomeActions, modifier: Modifier) {
    val selected = state.selected?.key == item.key
    val focus = { actions.select(item) }
    when (item) {
        is HomeItem.App -> AppCapsule(item, lastOpened(item.saved.lastOpened, state.now), selected, onClick, { actions.menu(item) }, modifier, focus)
        is HomeItem.Watching -> WatchingCard(item, selected, onClick, modifier, focus)
        is HomeItem.Channel -> ChannelCard(item, state.now, selected, onClick, modifier, focus)
        is HomeItem.Game -> GameCard(item, state.settings.hideScores, selected, onClick, modifier, focus)
        is HomeItem.Video -> VideoCard(item, selected, onClick, modifier, focus)
    }
}
