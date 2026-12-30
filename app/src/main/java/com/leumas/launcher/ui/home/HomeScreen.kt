package com.leumas.launcher.ui.home

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.leumas.launcher.data.apps.Widgets
import com.leumas.launcher.data.media.MeeTubeConnector
import com.leumas.launcher.data.settings.CardNames
import com.leumas.launcher.data.settings.CardShape
import com.leumas.launcher.data.settings.arranged
import com.leumas.launcher.data.settings.HomeRow
import com.leumas.launcher.data.settings.RowKind
import com.leumas.launcher.ui.HomeActions
import com.leumas.launcher.ui.HomeItem
import com.leumas.launcher.ui.HomeState
import com.leumas.launcher.ui.Overlay
import com.leumas.launcher.ui.Posture
import com.leumas.launcher.ui.components.AppCapsule
import com.leumas.launcher.ui.components.CentredNote
import com.leumas.launcher.ui.components.ChannelCard
import com.leumas.launcher.ui.components.CoverCard
import com.leumas.launcher.ui.components.CardLabel
import com.leumas.launcher.ui.components.FolderCard
import com.leumas.launcher.ui.components.LocalCardLabel
import com.leumas.launcher.ui.components.GameCard
import com.leumas.launcher.ui.components.LocalHaze
import com.leumas.launcher.ui.components.PosterCard
import com.leumas.launcher.ui.components.ReleaseCard
import com.leumas.launcher.ui.components.VideoCard
import com.leumas.launcher.ui.components.WatchingCard
import com.leumas.launcher.ui.components.glass
import com.leumas.launcher.ui.lastOpened
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

/** Home, with the [news] page a swipe to its left if there is one. That page is given the way back. */
@Composable
fun HomeScreen(
    state: HomeState, posture: Posture, actions: HomeActions, goHome: Flow<Boolean>, active: Boolean, searching: Boolean = false,
    news: (@Composable (goHome: () -> Unit) -> Unit)? = null, search: @Composable () -> Unit = {},
) {
    if (!state.ready) return
    val pages = rememberPagerState(1) { 2 }
    val scope = rememberCoroutineScope()
    val beside by rememberUpdatedState(news != null)
    val home = { scope.launch { pages.animateScrollToPage(1) }; Unit }
    val presses = remember { MutableSharedFlow<Boolean>(extraBufferCapacity = 1) }
    LaunchedEffect(Unit) { goHome.collect { atOnce -> presses.emit(atOnce); if (!beside) Unit else if (atOnce) pages.scrollToPage(1) else pages.animateScrollToPage(1) } }
    if (news == null) return HomePage(state, posture, actions, presses, active, searching, null, search)
    // Made the first time it's pulled at, so it never slows home down, and kept from then on.
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(pages) { snapshotFlow { pages.currentPage != 1 || pages.currentPageOffsetFraction != 0f }.collect { if (it) pulled = true } }
    BackHandler(active && pages.currentPage == 0, home)
    HorizontalPager(pages, Modifier.fillMaxSize().background(Color.Black), beyondViewportPageCount = if (pulled) 1 else 0, userScrollEnabled = !searching, key = { it }) { page ->
        val here = pages.settledPage == page
        // The one out of sight can't be reached with a keyboard or screen reader.
        Box((if (here || pages.isScrollInProgress) Modifier else Modifier.clearAndSetSemantics { }).focusProperties { onEnter = { if (!here) cancelFocusChange() } }.focusGroup()) {
            if (page == 0) news(home)
            else HomePage(state, posture, actions, presses, active && here, searching, { scope.launch { pages.animateScrollToPage(0) } }, search)
        }
    }
}

/** Laid out like Nuvio's own home: a full-width hero fading into black, carousels, a floating dock. [search] rises from the dock. */
@Composable
private fun HomePage(state: HomeState, posture: Posture, actions: HomeActions, goHome: Flow<Boolean>, active: Boolean, searching: Boolean, goNews: (() -> Unit)?, search: @Composable () -> Unit) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val dock = remember { DockScroll() }
    // The one stack that's spread out. Another, or moving up or down, puts it back.
    var stack by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(list) { snapshotFlow { list.isScrollInProgress }.collect { if (it) stack = null } }
    BackHandler(active && stack != null) { stack = null }
    LaunchedEffect(Unit) { goHome.collect { atOnce -> dock.labels = true; stack = null; if (atOnce) list.scrollToItem(0) else list.animateScrollToItem(0) } }
    LaunchedEffect(searching) { if (searching) dock.labels = true }
    val insets = WindowInsets.navigationBars.asPaddingValues()
    val underDock = remember { HazeState() }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val side = if (posture.unfolded) 24.dp else 16.dp
        // Half-folded, the hero is the upper half.
        val hero = posture.tabletopHinge?.let { with(LocalDensity.current) { it.toDp() } }?.coerceIn(220.dp, 560.dp)
            ?: (maxHeight * 0.565f).coerceIn(260.dp, 560.dp)
        val shelves = rowsFor(state, actions)
        LazyColumn(
            Modifier.fillMaxSize().hazeSource(underDock).nestedScroll(dock)
                .then(if (searching) Modifier.clearAndSetSemantics { } else Modifier).focusProperties { onEnter = { if (searching) cancelFocusChange() } }.focusGroup(), list,
            contentPadding = PaddingValues(bottom = insets.calculateBottomPadding() + 110.dp),
        ) {
            item(key = "hero") {
                Hero(state, hero, posture.unfolded, active, actions, Modifier.graphicsParallax { if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset else 0 }, newsBeside = goNews != null)
            }
            if (state.apps.isEmpty()) item(key = "empty") { CentredNote("No apps here", "Binned apps are kept in More, under Bin.") }
            items(shelves, key = { it.row.id }) { shelf -> ShelfRow(shelf, state, side, actions, stack, { stack = if (stack == it) null else it }, Modifier.animateItem()) }
        }
        // The dock is part of home, so it needs its own view of what's scrolling beneath it.
        CompositionLocalProvider(LocalHaze provides underDock) {
            AnimatedVisibility(searching, enter = fadeIn(tween(180)) + slideInVertically(tween(280)) { it / 8 }, exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 8 }) { search() }
            Dock(dock, active, searching, state, actions, goNews ?: { actions.show(Overlay.Settings) }) { dock.labels = true; scope.launch { list.animateScrollToItem(0) } }
        }
    }
}

// ---- carousels

/** Going back along a row stops at its start. Only a new pull that begins there brings in the news. */
private class StopAtStart(private val list: LazyListState) : NestedScrollConnection {
    private var fromStart = true
    /** Asked at each touch, as the row may still be gliding from the last one. */
    fun touched() { fromStart = !list.canScrollBackward }
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (consumed.x != 0f) fromStart = false
        return if (fromStart) Offset.Zero else Offset(available.x, 0f)
    }
    override suspend fun onPostFling(consumed: Velocity, available: Velocity) = if (fromStart) Velocity.Zero else Velocity(available.x, 0f)
}

/** One carousel. */
private class Shelf(
    val row: HomeRow, val items: List<HomeItem>, val title: String = row.title, val ranked: Boolean = false,
    val tiles: List<Pair<String, () -> Unit>> = emptyList(), val more: (() -> Unit)? = null,
)

/** The cards of a row of apps and folders, in the order set by hand if there is one. */
internal fun appCards(row: HomeRow, state: HomeState): List<HomeItem> {
    val folders = state.settings.folders.filter { it.row == row.id }
        .map { f -> HomeItem.Folder(f, f.apps.mapNotNull { pkg -> state.apps.firstOrNull { it.packageName == pkg } }) }
    val apps = when (row.kind) {
        RowKind.FAVOURITES -> state.favourites
        RowKind.APPS -> row.apps.mapNotNull { pkg -> state.apps.firstOrNull { it.packageName == pkg } }
        else -> {
            val filed = state.settings.folders.flatMap { it.apps }.toSet()
            state.apps.filter { it.category == row.kind.category && it.packageName !in filed }.sortedByDescending { it.saved.favourite }
        }
    }
    return (folders + apps).arranged(row.order, HomeItem::key)
}

/** The carousels to show, in the chosen order. Empty ones are left out, except your own, which offer to be filled. */
private fun rowsFor(state: HomeState, actions: HomeActions): List<Shelf> = state.settings.rows.filterNot { it.hidden }.map { row ->
    val category = row.kind.category
    fun shortcuts(vararg which: MeeTubeConnector.Shortcut) =
        if (state.meeTubePackage == null) emptyList() else which.map { it.label to { actions.openMeeTube(it) } }
    val edit = { actions.show(Overlay.Row(row.id)) }
    val nuvio = state.nuvioPackage?.let { pkg -> { actions.openApp(pkg) } }
    when (row.kind) {
        RowKind.FAVOURITES -> Shelf(row, appCards(row, state))
        RowKind.CONTINUE -> Shelf(row, state.watching.take(6) + state.recents, if (state.watching.isEmpty() && row.name.isBlank()) "Recently Opened" else row.title)
        RowKind.MEDIA, RowKind.GAMING, RowKind.DAILY, RowKind.TOOLS ->
            Shelf(row, appCards(row, state), more = { actions.show(Overlay.Drawer(category)) })
        RowKind.SPORT -> Shelf(row, state.games, more = actions::openSports.takeIf { state.nuvioPackage != null })
        RowKind.TV -> Shelf(row, state.channels, more = { actions.show(Overlay.LiveTv) })
        RowKind.NEW_RELEASES -> Shelf(row, state.releases, more = nuvio)
        RowKind.TOP_SHOWS -> Shelf(row, state.topShows, ranked = true, more = nuvio)
        RowKind.TOP_FILMS -> Shelf(row, state.topFilms, ranked = true, more = nuvio)
        RowKind.VIDEOS -> Shelf(
            row, state.videos, tiles = shortcuts(MeeTubeConnector.Shortcut.SUBSCRIPTIONS, MeeTubeConnector.Shortcut.SHORTS, MeeTubeConnector.Shortcut.SEARCH),
            more = state.meeTubePackage?.let { pkg -> { actions.openApp(pkg) } },
        )
        RowKind.MUSIC -> Shelf(row, state.music, tiles = shortcuts(MeeTubeConnector.Shortcut.MEETUNE), more = state.meeTubePackage?.let { { actions.openMeeTube(MeeTubeConnector.Shortcut.MEETUNE) } })
        RowKind.APPS -> appCards(row, state)
            .let { Shelf(row, it, tiles = if (it.isEmpty()) listOf("Add apps" to edit) else emptyList(), more = edit) }
        RowKind.CHANNELS -> row.groups.flatMap { state.groupChannels[it].orEmpty() }
            .let { Shelf(row, it, tiles = if (it.isEmpty()) listOf("Choose groups" to edit) else emptyList(), more = edit) }
        RowKind.WIDGETS -> Shelf(row, row.widgets.map(HomeItem::Widget), tiles = if (row.widgets.isEmpty()) listOf("Add a widget" to edit) else emptyList(), more = edit)
    }
}.filter { it.items.isNotEmpty() || it.tiles.isNotEmpty() }
    // One channel can be in two of a row's groups.
    .map { Shelf(it.row, it.items.distinctBy(HomeItem::key), it.title, it.ranked, it.tiles, state.opens(it.row)?.let { app -> { actions.open(app) } } ?: it.more) }

@Composable
private fun ShelfRow(shelf: Shelf, state: HomeState, side: Dp, actions: HomeActions, stack: String?, onStack: (String) -> Unit, modifier: Modifier) {
    val row = shelf.row
    // Continue is a little larger than the rest, as in Nuvio.
    val scale = row.size.scale * if (row.kind == RowKind.CONTINUE) 1.2f else 1f
    val size = DpSize(row.shape.width.dp * scale, row.shape.height.dp * scale)
    val edit = { actions.show(Overlay.Row(row.id)) }
    Column(modifier.padding(bottom = 22.dp)) {
        val more = shelf.more
        Row(
            Modifier.padding(horizontal = side - 8.dp).clip(RoundedCornerShape(12.dp))
                .combinedClickable(onClickLabel = if (more != null) "Open" else null, onLongClickLabel = "Change this row", onLongClick = edit, onClick = more ?: {})
                .height(48.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(shelf.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, maxLines = 1)
            if (more != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.padding(start = 2.dp).size(22.dp), tint = Color.White.copy(alpha = 0.45f))
        }
        val list = rememberLazyListState()
        val stacks = shelf.items.any { it is HomeItem.Folder && it.binder }
        val at = if (stack == null) -1 else shelf.items.indexOfFirst { it is HomeItem.Folder && it.binder && it.folder.id == stack }
        var was by remember { mutableIntStateOf(-1) }
        LaunchedEffect(at) {
            if (at >= 0) {
                was = at
                delay(140) // until there's room to move into
                list.animateScrollToItem(at)
            } else if (was >= 0) {
                // From somewhere along it, back to where it stands.
                if (list.firstVisibleItemIndex == was && list.firstVisibleItemScrollOffset > 0) list.animateScrollToItem(was)
                was = -1
            }
        }
        val stop = remember(list) { StopAtStart(list) }
        LazyRow(
            Modifier.nestedScroll(stop).pointerInput(stop) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); stop.touched() } }, state = list, contentPadding = PaddingValues(start = side, end = side, top = 6.dp), 
            // An open stack is one very wide item, which snapping would never let you rest inside.
            flingBehavior = if (at >= 0) ScrollableDefaults.flingBehavior() else rememberSnapFlingBehavior(list, SnapPosition.Start),
            horizontalArrangement = Arrangement.spacedBy(if (row.kind == RowKind.CONTINUE) 16.dp else 10.dp),
        ) {
            itemsIndexed(shelf.items, key = { _, it -> it.key }, contentType = { _, it -> it::class }) { i, item ->
                Card(item, row, (i + 1).takeIf { shelf.ranked }, size, state, actions, edit, stack, onStack, if (stacks) Modifier.animateItem(placementSpec = null) else Modifier.animateItem())
            }
            items(shelf.tiles, key = { "tile:" + it.first }) { (label, go) ->
                val tile = if (shelf.items.isEmpty()) DpSize(150.dp, 84.dp) else DpSize(minOf(size.width, size.height), size.height)
                Box(
                    Modifier.size(tile).glass(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = go).padding(8.dp), Alignment.Center,
                ) { Text(label, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center) }
            }
        }
    }
}

/** Any item, in the shape its row asks for. */
@Composable
private fun Card(item: HomeItem, row: HomeRow, rank: Int?, size: DpSize, state: HomeState, actions: HomeActions, edit: () -> Unit, stack: String?, onStack: (String) -> Unit, modifier: Modifier) {
    val selected = state.picked && state.selected?.key == item.key
    val focus = { actions.select(item) }
    val open = { actions.open(item) }
    val wide = row.shape == CardShape.WIDE
    val flat = modifier.size(size)
    fun named(pictured: Boolean) = when (row.names) { CardNames.ALWAYS -> true; CardNames.NEEDED -> !pictured; CardNames.NEVER -> false }
    when (item) {
        is HomeItem.App -> {
            val menu = { actions.menu(item) }
            if (row.kind == RowKind.CONTINUE) AppCapsule(item, lastOpened(item.saved.lastOpened, state.now), selected, open, menu, flat, focus)
            else if (wide) AppCapsule(item, null, selected, open, menu, flat, focus, brand = true)
            else Captioned(item.title.takeIf { named(item.grid != null) }, null, size, row.nameOnCard, modifier) { PosterCard(item, selected, open, menu, it, focus, caption = false) }
        }
        is HomeItem.Folder -> {
            val menu = { actions.show(Overlay.FolderEdit(item.folder.id)) }
            val name = named(item.folder.picture != null)
            if (item.binder) StackCard(
                item, wide, size, stack == item.folder.id, item.title.takeIf { name }, { app -> app.title.takeIf { !wide && named(app.grid != null) } }, row.nameOnCard,
                { onStack(item.folder.id) }, menu, { actions.open(it) }, { actions.menu(it) }, open, modifier,
            )
            else if (wide) FolderCard(item, open, menu, flat, wide = true, named = name)
            else Captioned(item.title.takeIf { name }, null, size, row.nameOnCard, modifier) { FolderCard(item, open, menu, it) }
        }
        is HomeItem.Watching -> WatchingCard(item, selected, open, flat, focus)
        is HomeItem.Channel -> ChannelCard(item, state.now, selected, open, flat, focus)
        is HomeItem.Game -> GameCard(item, state.settings.hideScores, selected, open, flat, focus)
        is HomeItem.News -> Unit // only in the hero and on its own page
        is HomeItem.Video ->
            if (wide) VideoCard(item, selected, open, flat, focus)
            else Captioned(item.title.takeIf { named(false) }, item.video.subtitle, size, row.nameOnCard, modifier) { CoverCard(item, selected, open, it, focus) }
        is HomeItem.Release ->
            if (wide) ReleaseCard(item, rank, releaseTag(item, state.now), selected, open, flat, focus, wide = true)
            else Captioned(item.title.takeIf { named(item.info.poster != null) }, null, size, row.nameOnCard, modifier) { ReleaseCard(item, rank, releaseTag(item, state.now), selected, open, it, focus) }
        is HomeItem.Widget -> WidgetCard(item, row.size.scale, actions, edit, modifier)
    }
}

@Composable
private fun WidgetCard(item: HomeItem.Widget, scale: Float, actions: HomeActions, edit: () -> Unit, modifier: Modifier) {
    val spot = item.spot
    val width = (spot.width * scale).toInt()
    val height = (spot.height * scale).toInt()
    val context = LocalContext.current
    val view = remember(spot.id) { actions.widgetView(context, spot) }
    if (view == null) {
        Box(modifier.size(width.dp, height.dp).glass(RoundedCornerShape(16.dp)).clickable(onClick = edit), Alignment.Center) {
            Text("This widget's app is gone", Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
        return
    }
    LaunchedEffect(view, width, height) { runCatching { view.updateAppWidgetSize(Widgets.size(width, height), listOf(android.util.SizeF(width.toFloat(), height.toFloat()))) } }
    AndroidView({ view }, modifier.size(width.dp, height.dp).clip(RoundedCornerShape(16.dp)), update = { it.onHold = edit })
}

@Composable
private fun Captioned(title: String?, subtitle: String?, size: DpSize, onCard: Boolean, modifier: Modifier, card: @Composable (Modifier) -> Unit) {
    Column(modifier.width(size.width)) {
        CompositionLocalProvider(LocalCardLabel provides title?.takeIf { onCard }?.let { CardLabel(it) }) { card(Modifier.size(size)) }
        // The card itself is read out with its name, so nothing is lost without one here.
        if (title == null || onCard) return@Column
        Caption(title)
        if (!subtitle.isNullOrBlank()) Text(
            subtitle, Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val DAY = 86_400_000L

private fun releaseTag(item: HomeItem.Release, now: Long): String? {
    val at = item.info.releasedAt ?: return null
    return when {
        at > now -> "Coming " + DateFormat.format("d MMM", at)
        at > now - 45 * DAY -> "Just Added"
        else -> null
    }
}
