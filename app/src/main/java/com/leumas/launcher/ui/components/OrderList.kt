package com.leumas.launcher.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.leumas.launcher.data.settings.shifted
import kotlin.math.roundToInt

private val LINE = 56.dp

/** A list to put in order, by dragging the handle or with the arrows. [onOrder] gets the keys as they now stand. */
@Composable
fun <T> OrderList(saved: List<T>, key: (T) -> String, name: (T) -> String, onOrder: (List<String>) -> Unit, line: @Composable RowScope.(T) -> Unit) {
    // The new order shows at once, without waiting for it to be saved, so quick taps each count.
    var items by remember(saved.map(key)) { mutableStateOf(saved) }
    val latest = saved.associateBy(key)
    val report by rememberUpdatedState(onOrder)
    fun move(from: Int, to: Int) { items = items.shifted(from, to); report(items.map(key)) }
    val haptics = LocalHapticFeedback.current
    val height = with(LocalDensity.current) { LINE.toPx() }
    // While one is held the others make room. The list itself stays put until it's let go, or the finger would lose its line.
    var held by remember { mutableStateOf<String?>(null) }
    var from by remember { mutableStateOf(0) }
    var pulled by remember { mutableFloatStateOf(0f) }
    val to = (from + (pulled / height).roundToInt()).coerceIn(0, maxOf(0, items.lastIndex))
    Column {
        items.forEachIndexed { i, old ->
            val id = key(old)
            val item = latest[id] ?: old
            key(id) {
                val mine = held == id
                val aside by animateFloatAsState(if (held == null || mine) 0f else if (i in (from + 1)..to) -height else if (i in to until from) height else 0f, if (held == null) snap() else spring(), label = "aside")
                Row(
                    Modifier.height(LINE).zIndex(if (mine) 1f else 0f)
                        .graphicsLayer { if (!mine) translationY = aside else { translationY = pulled; scaleX = 1.02f; scaleY = 1.02f; alpha = 0.9f } },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(40.dp, LINE).testTag("drag:$id").pointerInput(id) {
                            detectDragGestures(
                                onDragStart = { from = items.indexOfFirst { key(it) == id }.coerceAtLeast(0); pulled = 0f; held = id; haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                                onDragEnd = {
                                    val end = (from + (pulled / height).roundToInt()).coerceIn(0, maxOf(0, items.lastIndex))
                                    if (end != from) move(from, end)
                                    held = null; pulled = 0f
                                },
                                onDragCancel = { held = null; pulled = 0f },
                            ) { change, by -> change.consume(); pulled += by.y }
                        },
                        Alignment.Center,
                    ) { Icon(Icons.Rounded.DragHandle, null, Modifier.size(22.dp), tint = Color.White.copy(alpha = 0.55f)) }
                    line(item)
                    GlassIconButton(Icons.Rounded.KeyboardArrowUp, "Move ${name(item)} up", bare = true) { items.indexOfFirst { key(it) == id }.let { if (it > 0) move(it, it - 1) } }
                    GlassIconButton(Icons.Rounded.KeyboardArrowDown, "Move ${name(item)} down", bare = true) { items.indexOfFirst { key(it) == id }.let { if (it in 0 until items.lastIndex) move(it, it + 1) } }
                }
            }
        }
    }
}
