package com.leumas.launcher.ui.sorter

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.leumas.launcher.data.db.AppEntity
import com.leumas.launcher.data.db.Category
import com.leumas.launcher.ui.HomeItem
import com.leumas.launcher.ui.HomeState
import com.leumas.launcher.ui.LauncherViewModel
import com.leumas.launcher.ui.Overlay
import com.leumas.launcher.ui.Posture
import com.leumas.launcher.ui.components.CentredNote
import com.leumas.launcher.ui.components.GlassIconButton
import com.leumas.launcher.ui.components.OverlayBar
import com.leumas.launcher.ui.components.OverlayScaffold
import com.leumas.launcher.ui.components.Pill
import com.leumas.launcher.ui.components.PosterArt
import com.leumas.launcher.ui.components.ProgressLine
import com.leumas.launcher.ui.components.glass
import com.leumas.launcher.ui.theme.KeepGreen
import com.leumas.launcher.ui.theme.LiveRed
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

val Category.icon: ImageVector
    get() = when (this) {
        Category.MEDIA -> Icons.Rounded.Movie
        Category.GAMING -> Icons.Rounded.SportsEsports
        Category.DAILY -> Icons.Rounded.Today
        Category.TOOLS -> Icons.Rounded.Build
    }

val Category.colour: Color
    get() = when (this) {
        Category.MEDIA -> Color(0xFFFF7AB2)
        Category.GAMING -> Color(0xFF8C9AFF)
        Category.DAILY -> Color(0xFFFFC05C)
        Category.TOOLS -> Color(0xFF5FD4E8)
    }

private class Side(val label: String, val icon: ImageVector, val colour: Color, val pile: List<HomeItem.App>, val category: Category?)

@Composable
fun SorterScreen(state: HomeState, posture: Posture, vm: LauncherViewModel) = SorterContent(
    state, posture,
    onDecision = { decision ->
        when (decision) {
            is SortDecision.KeepOrBin -> vm.keepOrBin(decision.app, decision.bin)
            is SortDecision.File -> vm.setCategory(decision.app, decision.category)
            SortDecision.Later -> Unit
        }
    },
    onUndo = vm::undoSort, onUninstall = vm::uninstall, onRestore = { vm.bin(it, false) }, onSortAgain = vm::sortAgain,
    onClose = { vm.show(Overlay.None) },
)

@Composable
fun SorterContent(
    state: HomeState, posture: Posture, onDecision: (SortDecision) -> Unit, onUndo: (AppEntity) -> Unit,
    onUninstall: (HomeItem.App) -> Unit, onRestore: (HomeItem.App) -> Unit, onSortAgain: () -> Unit, onClose: () -> Unit,
    session: SortSession = remember { SortSession() },
) = OverlayScaffold {
    val triage = session.toTriage(state.apps)
    val triaging = triage.isNotEmpty()
    val toFile = session.toFile(state.apps)
    val deck = if (triaging) triage else session.round(state.apps)
    LaunchedEffect(triaging, deck.size, toFile.size) { session.advance(state.apps) }
    val pad = if (posture.unfolded) 28.dp else 16.dp

    Column(Modifier.fillMaxSize().padding(top = 10.dp), Arrangement.spacedBy(10.dp)) {
        OverlayBar(if (deck.isEmpty() && toFile.isEmpty()) "All sorted" else if (triaging) "Keep or bin" else "Which shelf?", onClose, Modifier.padding(horizontal = pad)) {
            if (session.canUndo) GlassIconButton(Icons.AutoMirrored.Rounded.Undo, "Undo last swipe") { session.undo()?.let(onUndo) }
        }
        if (deck.isEmpty()) {
            if (toFile.isEmpty()) Finished(state, pad, onUninstall, onRestore, { session.restart(); onSortAgain() }, onClose)
            return@Column
        }
        // Two passes over the kept apps, shown as one bar: half for keep or bin, half for shelves.
        val total = (state.apps.size + state.binned.size).coerceAtLeast(1)
        val done = if (triaging) (total - triage.size) / (2f * total) else 0.5f + (state.apps.size - toFile.size) / (2f * state.apps.size.coerceAtLeast(1))
        ProgressLine(done, Modifier.padding(horizontal = pad))
        Text(
            if (triaging) "${triage.size} to go. Binning only hides an app; nothing is uninstalled."
            else if (session.lastRound) "${deck.size} to go. Swipe up to leave an app in ${deck.first().category.label}."
            else "${deck.size} to go. Swipe up for neither, and it comes back with the other two.",
            Modifier.padding(horizontal = pad), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val left = if (triaging) Side("Bin", Icons.Rounded.Delete, LiveRed, state.binned, null)
        else session.left.let { c -> Side(c.label, c.icon, c.colour, state.apps.filter { it.saved.categorised && it.category == c }, c) }
        val right = if (triaging) Side("Keep", Icons.Rounded.Check, KeepGreen, state.apps.filter { it.saved.triaged }, null)
        else session.right.let { c -> Side(c.label, c.icon, c.colour, state.apps.filter { it.saved.categorised && it.category == c }, c) }
        Table(deck, left, right, triaging, posture, session, Modifier.weight(1f)) { app, swipe ->
            session.swipe(app, triaging, swipe)?.let(onDecision)
        }
    }
}

/** The cards in the middle, and a pile either side (unfolded) or two big buttons beneath (folded). */
@Composable
private fun Table(
    deck: List<HomeItem.App>, left: Side, right: Side, triaging: Boolean, posture: Posture, session: SortSession,
    modifier: Modifier, onSwipe: (HomeItem.App, Swipe) -> Unit,
) {
    val top = deck.first()
    val answer by rememberUpdatedState(onSwipe)
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val focus = remember { FocusRequester() }
    var lean by remember { mutableFloatStateOf(0f) } // -1 = all the way left, 1 = right
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    BoxWithConstraints(
        modifier.fillMaxWidth().drawBehind {
            // The side you're leaning towards lights up.
            val colour = if (lean < 0) left.colour else right.colour
            val x = if (lean < 0) 0f else size.width
            drawRect(Brush.radialGradient(listOf(colour.copy(alpha = 0.5f * abs(lean).coerceAtMost(1f)), Color.Transparent), Offset(x, size.height / 2), size.minDimension * 0.75f))
        },
    ) {
        val buttons = if (posture.unfolded) 0.dp else 112.dp
        val cardWidth = minOf((maxHeight - buttons - 28.dp) * (2f / 3f), maxWidth * (if (posture.unfolded) 0.36f else 0.74f), 380.dp)
        key(top.key, triaging) {
            val offset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
            var leaving by remember { mutableStateOf(false) }
            val widthPx = constraints.maxWidth.toFloat()
            val heightPx = constraints.maxHeight.toFloat()
            LaunchedEffect(offset) {
                lean = 0f
                androidx.compose.runtime.snapshotFlow { offset.value.x }.collect { lean = (it / (widthPx * 0.3f)).coerceIn(-1f, 1f) }
            }
            fun fly(swipe: Swipe) {
                if (leaving || (triaging && swipe == Swipe.UP)) return
                leaving = true
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                scope.launch {
                    val y = offset.value.y
                    offset.animateTo(
                        when (swipe) { Swipe.LEFT -> Offset(-widthPx, y); Swipe.RIGHT -> Offset(widthPx, y); Swipe.UP -> Offset(offset.value.x, -heightPx * 1.2f) }, tween(230),
                    )
                    lean = 0f
                    answer(top, swipe)
                }
            }
            Row(Modifier.fillMaxSize().padding(bottom = buttons), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                if (posture.unfolded) Pile(left, Swipe.LEFT, session, cardWidth) { fly(Swipe.LEFT) }
                Box(
                    Modifier.focusRequester(focus).onKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                        when (e.key) {
                            Key.DirectionLeft -> { fly(Swipe.LEFT); true }
                            Key.DirectionRight -> { fly(Swipe.RIGHT); true }
                            Key.DirectionUp -> if (triaging) false else { fly(Swipe.UP); true }
                            else -> false
                        }
                    }.focusable(),
                    Alignment.Center,
                ) {
                    deck.drop(1).take(2).withIndex().reversed().forEach { (i, app) ->
                        SortCard(app, Modifier.width(cardWidth).graphicsLayer {
                            val near = 1f - (i + 1) * 0.06f + abs(lean) * 0.05f
                            scaleX = near; scaleY = near; // From the bottom edge, so each card shows a clear lip below the one in front.
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                            translationY = (i + 1) * 13.dp.toPx() * (1f - abs(lean) * 0.6f); alpha = 0.9f - i * 0.25f
                        })
                    }
                    SortCard(
                        top,
                        Modifier.width(cardWidth)
                            .pointerInput(top.key, triaging) {
                                // Counted here, not read back from the animation, which lags by a frame.
                                var dragged = Offset.Zero
                                val speed = VelocityTracker()
                                detectDragGestures(
                                    onDragStart = { dragged = offset.value; speed.resetTracking() },
                                    onDragEnd = {
                                        // A quick flick counts for more than the distance it covered.
                                        val flick = speed.calculateVelocity()
                                        val x = dragged.x + flick.x * 0.12f
                                        val y = dragged.y + flick.y * 0.12f
                                        val far = minOf(size.width * 0.34f, 130.dp.toPx())
                                        when {
                                            !triaging && y < -far * 1.1f && abs(y) > abs(x) -> fly(Swipe.UP)
                                            x < -far -> fly(Swipe.LEFT)
                                            x > far -> fly(Swipe.RIGHT)
                                            else -> scope.launch { offset.animateTo(Offset.Zero, spring(0.6f, 420f)) }
                                        }
                                    },
                                    onDragCancel = { scope.launch { offset.animateTo(Offset.Zero) } },
                                ) { change, amount ->
                                    change.consume()
                                    speed.addPosition(change.uptimeMillis, dragged + amount)
                                    dragged += amount
                                    val to = dragged
                                    if (!leaving) scope.launch { offset.snapTo(to) }
                                }
                            }
                            // After the gesture, so the finger is measured against something that isn't moving.
                            .offset { IntOffset(offset.value.x.roundToInt(), offset.value.y.roundToInt()) }
                            .graphicsLayer { rotationZ = offset.value.x / widthPx * 22f },
                        stamp = if (abs(lean) < 0.25f) null else if (lean < 0) left else right,
                    )
                }
                if (posture.unfolded) Pile(right, Swipe.RIGHT, session, cardWidth) { fly(Swipe.RIGHT) }
            }
            if (!posture.unfolded) Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp, 0.dp, 16.dp, 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
            ) {
                BigAnswer(left, Swipe.LEFT, session, Modifier.weight(1f)) { fly(Swipe.LEFT) }
                if (!triaging) GlassIconButton(Icons.Rounded.KeyboardArrowUp, if (session.lastRound) "Leave as it is" else "Neither", size = 56.dp) { fly(Swipe.UP) }
                BigAnswer(right, Swipe.RIGHT, session, Modifier.weight(1f)) { fly(Swipe.RIGHT) }
            } else if (!triaging) Pill(
                if (session.lastRound) "Leave as it is" else "Neither", Modifier.align(Alignment.TopCenter), Icons.Rounded.KeyboardArrowUp,
            ) { fly(Swipe.UP) }
        }
    }
}

@Composable
private fun SortCard(app: HomeItem.App, modifier: Modifier, stamp: Side? = null) {
    val shape = RoundedCornerShape(30.dp)
    Box(modifier.shadow(22.dp, shape).glass(shape).semantics { contentDescription = app.title }) {
        // Laid out by width; 2:3 like every other cover.
        PosterArt(app, Modifier.fillMaxWidth().posterRatio(), caption = false)
        Column(Modifier.align(Alignment.BottomStart).padding(20.dp), Arrangement.spacedBy(8.dp)) {
            Text(app.title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Pill("Looks like ${app.category.label}", icon = app.category.icon)
        }
        if (stamp != null) Row(
            Modifier.align(Alignment.TopCenter).padding(top = 22.dp).clip(CircleShape).background(stamp.colour).padding(horizontal = 18.dp, vertical = 9.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            Icon(stamp.icon, null, tint = Color.Black)
            Text(stamp.label, style = MaterialTheme.typography.titleLarge, color = Color.Black)
        }
    }
}

private fun Modifier.posterRatio() = aspectRatio(2f / 3f)

/** Unfolded: what has gone to this side so far. Tap it to send the card there. */
@Composable
private fun Pile(side: Side, swipe: Swipe, session: SortSession, cardWidth: Dp, onClick: () -> Unit) {
    val width = cardWidth * 0.52f
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.width(width).clickable(role = Role.Button, onClickLabel = side.label, onClick = onClick), Alignment.Center) {
            val shape = RoundedCornerShape(20.dp)
            Box(Modifier.width(width).posterRatio().glass(shape, 0.7f), Alignment.Center) { Icon(side.icon, null, Modifier.size(38.dp), tint = side.colour) }
            side.pile.takeLast(3).forEachIndexed { i, app ->
                PosterArt(
                    app, Modifier.width(width).posterRatio().graphicsLayer { rotationZ = (i - 1) * 5f; scaleX = 0.92f; scaleY = 0.92f }.shadow(8.dp, shape).clip(shape), caption = false,
                )
            }
        }
        SideLabel(side, swipe, session, "${side.pile.size}")
    }
}

@Composable
private fun BigAnswer(side: Side, swipe: Swipe, session: SortSession, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        Row(
            Modifier.fillMaxWidth().clip(CircleShape).background(side.colour.copy(alpha = 0.24f)).glass(CircleShape, 0.6f)
                .clickable(role = Role.Button, onClick = onClick).padding(vertical = 15.dp),
            Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
        ) {
            Icon(side.icon, null, tint = side.colour)
            Text(side.label, style = MaterialTheme.typography.titleMedium)
        }
        if (side.category != null) SideLabel(side, swipe, session, null)
    }
}

/** In the shelf rounds either side can be switched to another category. */
@Composable
private fun SideLabel(side: Side, swipe: Swipe, session: SortSession, count: String?) {
    var open by remember { mutableStateOf(false) }
    if (side.category == null) {
        Text("${side.label}${count?.let { "  $it" }.orEmpty()}", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        return
    }
    Box {
        Text(
            if (count != null) "${side.label}  $count  ▾" else "Change  ▾",
            Modifier.clip(CircleShape).clickable(onClickLabel = "Choose another category") { open = true }.padding(horizontal = 14.dp, vertical = 10.dp),
            style = if (count != null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium,
        )
        DropdownMenu(open, { open = false }) {
            Category.entries.forEach { c ->
                DropdownMenuItem({ Text(c.label) }, { session.choose(swipe, c); open = false }, leadingIcon = { Icon(c.icon, null, tint = c.colour) })
            }
        }
    }
}

@Composable
private fun Finished(
    state: HomeState, pad: Dp, onUninstall: (HomeItem.App) -> Unit, onRestore: (HomeItem.App) -> Unit, onSortAgain: () -> Unit, onClose: () -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(pad, 6.dp, pad, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                Category.entries.forEach { c ->
                    Column(Modifier.weight(1f).glass(RoundedCornerShape(22.dp)).padding(vertical = 16.dp), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) {
                        Icon(c.icon, null, tint = c.colour)
                        Text("${state.apps.count { it.category == c }}", style = MaterialTheme.typography.headlineSmall)
                        Text(c.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(10.dp)) {
                Pill("Done", selected = true, onClick = onClose)
                Pill("Sort again", onClick = onSortAgain)
            }
        }
        if (state.binned.isEmpty()) item { CentredNote("The bin is empty", "Apps you swipe left are hidden and listed here.") }
        else item { Text("In the bin", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleLarge) }
        items(state.binned, key = { it.key }) { BinRow(it, { onUninstall(it) }, { onRestore(it) }, Modifier.animateItem()) }
    }
}

@Composable
fun BinRow(app: HomeItem.App, onUninstall: () -> Unit, onRestore: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp), 0.8f).padding(9.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        PosterArt(app, Modifier.size(40.dp, 60.dp).clip(RoundedCornerShape(10.dp)), caption = false)
        Column(Modifier.weight(1f)) {
            Text(app.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (app.app.isSystem) Text("Part of the phone, so it can only be hidden", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Pill("Put back", onClick = onRestore)
        if (!app.app.isSystem) Pill("Uninstall", onClick = onUninstall)
    }
}
