package com.leumas.launcher.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.leumas.launcher.data.settings.Folder
import com.leumas.launcher.ui.HomeItem
import com.leumas.launcher.ui.components.AppCapsule
import com.leumas.launcher.ui.components.Badge
import com.leumas.launcher.ui.components.CardLabel
import com.leumas.launcher.ui.components.GlassIconButton
import com.leumas.launcher.ui.components.LocalCardLabel
import com.leumas.launcher.ui.components.PosterCard

/** Whether this folder is drawn as overlapping cards, which takes at least two. */
val HomeItem.Folder.binder get() = folder.cover == Folder.BINDER && apps.size > 1

/** How many cards of a closed stack are drawn. */
private val HomeItem.Folder.seen get() = minOf(apps.size, folder.most.coerceIn(Folder.MOST))

/** How far each card behind the first pokes out: as chosen, or a centimetre, less when there are many. */
internal fun HomeItem.Folder.edge(width: Dp): Dp =
    (folder.depth?.coerceIn(Folder.DEPTH)?.toFloat() ?: minOf(Folder.DEPTH.last * 2f / maxOf(1, seen - 1), Folder.DEPTH.last.toFloat())).dp * (width / 126.dp).coerceIn(0.6f, 1f)

/** A closed stack is a card wide, plus the edges behind it. */
fun folderWidth(item: HomeItem.Folder, width: Dp): Dp = if (!item.binder) width else width + item.edge(width) * (item.seen - 1)

private val GAP = 10.dp
private val END = 52.dp

/** The folder's apps as they look on their own, each tucked behind the one before. [open], they slide apart into ordinary cards in the carousel. */
@Composable
fun StackCard(
    item: HomeItem.Folder, wide: Boolean, card: DpSize, open: Boolean, name: String?, appName: (HomeItem.App) -> String?, onCard: Boolean,
    onTap: () -> Unit, onHold: () -> Unit, onApp: (HomeItem.App) -> Unit, onAppHold: (HomeItem.App) -> Unit, onMore: () -> Unit, modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && !open) 0.975f else 1f, label = "press")
    // One movement drives everything, read only while laying out and drawing so it stays smooth.
    val spread = animateFloatAsState(if (open) 1f else 0f, spring(dampingRatio = 0.82f, stiffness = 260f), label = "spread")
    val apart by remember { derivedStateOf { spread.value > 0.002f } }
    val seen = item.seen
    val edge = item.edge(card.width)
    val apps = if (open || apart) item.apps else item.apps.take(seen)
    val hidden = item.apps.size - if (edge > 0.dp) seen else 1
    val shape = RoundedCornerShape(12.dp)
    fun faded() = spread.value.coerceIn(0f, 1f)
    // The folder's name is gone before its apps' names arrive, so they're never over each other.
    fun leaving() = (1f - spread.value / 0.4f).coerceIn(0f, 1f)
    fun arriving() = ((spread.value - 0.5f) / 0.5f).coerceIn(0f, 1f)

    Box(
        modifier.layout { measurable, constraints ->
            val closed = folderWidth(item, card.width).toPx()
            val opened = ((card.width + GAP) * item.apps.size + END).toPx()
            val w = lerp(closed, opened, spread.value).toInt().coerceAtLeast(0)
            val placed = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
            layout(w, placed.height) { placed.place(0, 0) }
        }.graphicsLayer { scaleX = scale; scaleY = scale },
    ) {
        apps.forEachIndexed { i, app ->
            key(app.key) {
                Column(
                    Modifier.zIndex(-i.toFloat())
                        .offset { IntOffset(lerp(edge.toPx() * minOf(i, seen - 1), (card.width + GAP).toPx() * i, spread.value).toInt(), 0) }
                        .width(card.width)
                        .then(if (open) Modifier else Modifier.clearAndSetSemantics { }.focusProperties { canFocus = false }),
                ) {
                    val label = appName(app)
                    Box(Modifier.size(card)) {
                        CompositionLocalProvider(LocalCardLabel provides label?.takeIf { onCard }?.let { CardLabel(it, ::arriving) }) {
                            if (wide) AppCapsule(app, null, false, { onApp(app) }, { onAppHold(app) }, Modifier.size(card), brand = true)
                            else PosterCard(app, false, { onApp(app) }, { onAppHold(app) }, Modifier.size(card), caption = false)
                        }
                        // Its edge falls into the shadow of the card in front, until it's out from behind.
                        if (i > 0 && edge > 0.dp) Box(
                            Modifier.align(Alignment.CenterEnd).size(edge, card.height).graphicsLayer { alpha = 1f - faded() }.clip(RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp))
                                .background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.6f), 0.45f to Color.Transparent)),
                        )
                    }
                    if (label != null && !onCard) Caption(label, Modifier.graphicsLayer { alpha = arriving() })
                }
            }
        }
        // The closed stack is one thing to press, whatever is in it.
        Column(Modifier.zIndex(1f).width(folderWidth(item, card.width)).graphicsLayer { alpha = leaving() }) {
            Box(
                Modifier.fillMaxWidth().height(card.height).then(
                    if (open) Modifier else Modifier.combinedClickable(
                        interactionSource = interaction, indication = null, onClickLabel = "Spread out", onClick = onTap, onLongClickLabel = "Change this folder",
                        onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onHold() },
                    ).semantics(mergeDescendants = true) { contentDescription = "${item.title}, folder" },
                ),
            ) {
                Box(Modifier.size(card).clip(shape).clearAndSetSemantics { }) {
                    if (name != null && onCard) CardLabel(name) { 1f }.Draw(this)
                    if (hidden > 0) Badge("+$hidden", false, Modifier.align(Alignment.TopEnd).padding(7.dp))
                }
            }
            if (name != null && !onCard) Caption(name)
        }
        if (open || apart) Column(
            Modifier.align(Alignment.TopEnd).height(card.height).graphicsLayer { alpha = faded() }
                .then(if (open) Modifier else Modifier.clearAndSetSemantics { }),
            Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        ) {
            GlassIconButton(Icons.Rounded.UnfoldLess, "Restack ${item.title}", Modifier.rotate(90f), onClick = onTap)
            GlassIconButton(Icons.Rounded.Folder, "Open ${item.title}", onClick = onMore)
        }
    }
}

/** A name under a card. The card itself is read out with its name. */
@Composable
internal fun Caption(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier.padding(top = 7.dp).clearAndSetSemantics { }, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.92f),
    maxLines = 1, overflow = TextOverflow.Ellipsis,
)
