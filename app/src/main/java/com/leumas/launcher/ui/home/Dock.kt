package com.leumas.launcher.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.leumas.launcher.data.media.MeeTubeConnector.Shortcut
import com.leumas.launcher.data.settings.DockAction
import com.leumas.launcher.data.settings.DockItem
import com.leumas.launcher.ui.HomeActions
import com.leumas.launcher.ui.HomeState
import com.leumas.launcher.ui.Overlay
import com.leumas.launcher.ui.components.LocalHaze
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

// A floating glass bar in the style of Nuvio's, always at the bottom, within reach of a thumb.
private val Glass = Color(0xFF1C1C1E)
private val Idle = Color(0xFF969CA3)
private val Lit = Color(0xFFF5F5F5)
private val Pill = Lit.copy(alpha = 0.15f)
private val INSET = 4.dp
/** How far the dock floats above the bottom, and how tall it is with its labels. */
internal val DOCK_GAP = 14.dp
internal val DOCK_HEIGHT = 64.dp

/** Whether the labels show: scrolling down hides them and scrolling up brings them back. */
class DockScroll : NestedScrollConnection {
    var labels by mutableStateOf(true)
    private var travelled = 0f

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        val y = available.y
        travelled = if (travelled * y < 0) y else travelled + y
        if (abs(travelled) > 60f) { labels = travelled > 0; travelled = 0f }
        return Offset.Zero
    }
}

/** The name under a button: the one given to it, else that of what it opens. */
fun DockItem.title(state: HomeState): String = name.ifBlank {
    when (action) {
        DockAction.APP -> state.app(target)?.title ?: if (state.ready) "Choose app" else ""
        DockAction.FOLDER -> state.settings.folders.firstOrNull { it.id == target }?.name?.ifBlank { null } ?: action.label
        else -> action.label
    }
}

private fun HomeState.app(pkg: String) = (apps + binned).firstOrNull { it.packageName == pkg }

private fun open(item: DockItem, state: HomeState, searching: Boolean, actions: HomeActions, goTop: () -> Unit, goNews: () -> Unit) {
    when (item.action) {
        DockAction.HOME -> if (searching) actions.show(Overlay.None) else goTop()
        DockAction.SEARCH -> actions.show(if (searching) Overlay.None else Overlay.Search)
        DockAction.LIBRARY, DockAction.MEDIA, DockAction.GAMING, DockAction.DAILY, DockAction.TOOLS -> actions.show(Overlay.Drawer(item.action.category))
        DockAction.LIVE_TV -> actions.show(Overlay.LiveTv)
        DockAction.SPORTS -> actions.openSports()
        DockAction.NEWS -> goNews()
        DockAction.MORE -> actions.show(Overlay.Settings)
        DockAction.SORTER -> actions.show(Overlay.Sorter)
        DockAction.SUBSCRIPTIONS -> actions.openMeeTube(Shortcut.SUBSCRIPTIONS)
        DockAction.SHORTS -> actions.openMeeTube(Shortcut.SHORTS)
        DockAction.VIDEO_SEARCH -> actions.openMeeTube(Shortcut.SEARCH)
        DockAction.MEETUNE -> actions.openMeeTube(Shortcut.MEETUNE)
        // One that's gone can be given something else to do.
        DockAction.APP -> state.app(item.target)?.let(actions::open) ?: actions.show(Overlay.Dock)
        DockAction.FOLDER -> actions.show(if (state.settings.folders.any { it.id == item.target }) Overlay.Folder(item.target) else Overlay.Dock)
    }
}

/** Fills the page it floats over, and places itself. Holding it opens its editor. */
@Composable
fun Dock(scroll: DockScroll, active: Boolean, searching: Boolean, state: HomeState, actions: HomeActions, goNews: () -> Unit = {}, goTop: () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val items = state.settings.dock
    val labels by animateFloatAsState(if (scroll.labels) 1f else 0f, tween(300, easing = FastOutSlowInEasing), label = "dock labels")
    val margin = minOf(58.dp - 30.dp * labels, maxOf(0.dp, (maxWidth - (48.dp * items.size + INSET * 2)) / 2))
    val width = minOf(dockWidth(items.size), maxWidth - margin * 2)
    val height = DOCK_HEIGHT - 16.dp * (1f - labels)

    // The button just chosen stays lit while its page opens. Home again once we're back.
    val home = items.indexOfFirst { it.action == DockAction.HOME }
    val search = items.indexOfFirst { it.action == DockAction.SEARCH }
    var chosen by remember(items) { mutableIntStateOf(if (searching) search else home) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(searching, items) { chosen = if (searching) search else if (chosen == search) home else chosen }
    LaunchedEffect(chosen, active, items) {
        if (chosen == home || !active) return@LaunchedEffect
        var wait = 700L
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try { delay(wait); chosen = home } finally { wait = 150L }
        }
    }
    val place = Modifier.align(Alignment.BottomCenter).padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + DOCK_GAP)
    DockBar(
        items, state, chosen, { chosen = it; open(items[it], state, searching, actions, goTop, goNews) }, { actions.show(Overlay.Dock) }, labels, place.size(width, height),
    )
}

/** Six buttons make it as wide as Nuvio's bar. */
fun dockWidth(count: Int): Dp = 65.dp * count + INSET * 2 + 2.dp

@Composable
fun DockBar(tabs: List<DockItem>, state: HomeState, chosen: Int, choose: (Int) -> Unit, onHold: () -> Unit, labels: Float, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val position = remember { Animatable(chosen.coerceAtLeast(0).toFloat()) }
    var held by remember { mutableStateOf(false) }
    var finger by remember { mutableFloatStateOf(0f) }
    val slide = spring<Float>(dampingRatio = 1f, stiffness = 1000f)
    LaunchedEffect(chosen, held) { if (!held && chosen >= 0) position.animateTo(chosen.toFloat(), slide) }
    val swell by animateFloatAsState(if (held) 1.3f else 1f, spring(0.65f, 250f), label = "pill")
    val lift by animateFloatAsState(if (held) 1.025f else 1f, spring(0.6f, 267f), label = "bar")
    val glow by animateFloatAsState(if (held) 1f else 0f, spring(0.6f, 267f), label = "glow")
    val grow by animateFloatAsState(if (held) 1.2f else 1f, spring(1f, 1000f), label = "icon")
    // Without a Home button nothing is lit until it's touched.
    val shown by animateFloatAsState(if (chosen >= 0 || held) 1f else 0f, tween(200), label = "lit")
    val pick by rememberUpdatedState(choose)
    var editing by remember { mutableStateOf(false) }
    val haze = LocalHaze.current

    Box(
        modifier.graphicsLayer { scaleX = lift; scaleY = lift }.pointerInput(tabs.size) {
            // Sliding along the bar carries the pill with the finger, and letting go opens the tab it's on. Taps are the tabs' own.
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val each = (size.width - 2 * INSET.toPx()) / tabs.size
                val last = tabs.lastIndex.toFloat()
                val first = ((down.position.x - INSET.toPx()) / each).toInt().coerceIn(0, tabs.lastIndex)
                held = true
                editing = false
                finger = down.position.x
                scope.launch { position.animateTo(first.toFloat(), slide) }
                var sliding = false
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        val by = change.position - down.position
                        if (by.getDistance() > viewConfiguration.touchSlop) sliding = true
                        if (sliding) {
                            change.consume()
                            finger = change.position.x
                            val at = (first + by.x / each).coerceIn(0f, last)
                            if (!change.pressed) { if (!editing) pick(at.roundToInt()); break }
                            scope.launch { position.animateTo(at, slide) }
                        } else if (!change.pressed) break
                    }
                } finally {
                    held = false
                }
            }
        },
    ) {
        Box(
            Modifier.matchParentSize().clip(CircleShape)
                .then(
                    if (haze == null) Modifier.background(Glass)
                    else Modifier.hazeEffect(haze, HazeStyle(backgroundColor = Color.Black, tint = HazeTint(Glass.copy(alpha = 0.55f)), blurRadius = 24.dp, noiseFactor = 0f)),
                )
                .drawWithContent { drawContent(); rim(); shine(finger, glow) },
        )
        Box(Modifier.matchParentSize().graphicsLayer { alpha = shown }.drawWithContent { pill(position.value, tabs.size, swell, finger, glow) })
        Row(Modifier.matchParentSize().padding(horizontal = INSET)) {
            tabs.forEachIndexed { i, tab ->
                val title = tab.title(state)
                val touch = remember { MutableInteractionSource() }
                val focused by touch.collectIsFocusedAsState()
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .then(if (focused) Modifier.padding(vertical = INSET).background(Color.White.copy(alpha = 0.3f), CircleShape) else Modifier)
                        .combinedClickable(touch, null, role = Role.Tab, onLongClickLabel = "Change the bar", onLongClick = { editing = true; onHold() }) { choose(i) }
                        .semantics { contentDescription = title; selected = i == chosen },
                    Alignment.Center,
                ) {
                    // Lit as far as the pill covers it.
                    val cover = (1f - abs(position.value - i)).coerceIn(0f, 1f) * shown
                    val tint = lerp(Idle, Lit, cover)
                    Column(
                        Modifier.graphicsLayer { scaleX = 1f + (grow - 1f) * cover; scaleY = scaleX }.clearAndSetSemantics { },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        DockIcon(if (tab.action == DockAction.APP && state.ready && state.app(tab.target) == null) tab.copy(icon = DockAction.APP.icon) else tab, tint, cover, 28.dp, Modifier.offset(y = 2.dp * labels))
                        if (labels > 0f) Box(Modifier.height(LABEL * labels).alpha(labels), Alignment.TopCenter) {
                            Text(
                                title, Modifier.requiredHeight(LABEL), color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = TextStyle(fontFamily = FontFamily.Default, fontSize = if (title.length > 8 || tabs.size > 6) 11.sp else 13.sp, fontWeight = if (cover > 0.5f) FontWeight.Bold else FontWeight.Normal),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The height of one line of a label. */
private val LABEL = 16.dp

private fun DrawScope.pill(position: Float, count: Int, swell: Float, finger: Float, glow: Float) {
    val inset = INSET.toPx()
    val each = (size.width - 2 * inset) / count
    val tall = size.height - 2 * inset
    val pill = Size(each * swell, tall * swell)
    val corner = CornerRadius(minOf(each, tall) / 2 * swell)
    val at = Offset(inset + (position + 0.5f) * each - pill.width / 2, (size.height - pill.height) / 2)
    drawRoundRect(Pill, at, pill, corner)
    if (glow > 0f) drawRoundRect(light(finger, glow), at, pill, corner)
}

/** Light under the finger. */
private fun DrawScope.shine(finger: Float, glow: Float) { if (glow > 0f) drawRect(light(finger, glow)) }

private fun DrawScope.light(finger: Float, glow: Float) = (0.15f * glow.coerceIn(0f, 1f)).let { a ->
    Brush.radialGradient(0f to Lit.copy(alpha = a), 0.45f to Lit.copy(alpha = a * 0.43f), 1f to Lit.copy(alpha = 0f), center = Offset(finger, size.height / 2), radius = 300.dp.toPx())
}

/** The glass edge: a fine highlight, and a warm glow that fades inwards, both strongest along the top. */
private fun DrawScope.rim() {
    val line = 1.dp.toPx()
    fun ring(depth: Float, width: Float, brush: Brush, alpha: Float) = drawRoundRect(
        brush, Offset(depth, depth), Size(size.width - 2 * depth, size.height - 2 * depth), CornerRadius(size.height / 2 - depth), alpha, Stroke(width), blendMode = BlendMode.Plus,
    )
    val warm = Color(0xFF3A2018)
    val glow = Brush.verticalGradient(listOf(warm, warm.copy(alpha = 0.08f)))
    for (i in 0 until 9) {
        val depth = i + 0.5f
        ring(depth * line, line, glow, exp(-0.0565f * depth - 0.0322f * depth * depth))
    }
    ring(0.4f * line, 0.8f * line, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.02f))), 1f)
}

// Two icons that aren't Material ones.

internal val SearchIcon: ImageVector by lazy {
    ImageVector.Builder("Search", 20.dp, 20.dp, 20f, 20f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
            moveTo(3f, 9f); arcToRelative(6f, 6f, 0f, true, true, 12f, 0f); arcToRelative(6f, 6f, 0f, true, true, -12f, 0f)
            moveTo(13.4f, 13.4f); lineTo(17f, 17f)
        }
    }.build()
}

internal val LibraryIcon: ImageVector by lazy {
    ImageVector.Builder("Library", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(5.5f, 3.7f); quadTo(6.4f, 2f, 8.5f, 2f); horizontalLineTo(15.5f); quadTo(17.6f, 2f, 18.5f, 3.7f); close()
            moveTo(3.4f, 6.7f); quadTo(4.2f, 4.7f, 6.3f, 4.7f); horizontalLineTo(17.9f); quadTo(20f, 4.7f, 20.8f, 6.7f)
            quadTo(19f, 6.35f, 15.5f, 6.35f); horizontalLineTo(8.7f); quadTo(5.2f, 6.35f, 3.4f, 6.7f); close()
        }
        path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
            moveTo(8f, 7.5f); horizontalLineTo(16f)
            curveTo(20.6f, 7.5f, 22.3f, 8.6f, 21.8f, 12.4f); lineTo(21f, 18f); curveTo(20.5f, 21.2f, 19.5f, 22f, 16f, 22f)
            horizontalLineTo(8f); curveTo(4.5f, 22f, 3.5f, 21.2f, 3f, 18f); lineTo(2.2f, 12.4f); curveTo(1.7f, 8.6f, 3.4f, 7.5f, 8f, 7.5f); close()
            moveTo(8.8f, 17.25f); arcToRelative(0.75f, 0.75f, 0f, false, false, 0f, 1.5f); horizontalLineTo(15.2f); arcToRelative(0.75f, 0.75f, 0f, false, false, 0f, -1.5f); close()
        }
    }.build()
}
