package com.leumas.launcher.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.leumas.launcher.data.live.GameState
import com.leumas.launcher.ui.HomeActions
import com.leumas.launcher.ui.HomeItem
import com.leumas.launcher.ui.HomeState
import com.leumas.launcher.ui.accent
import com.leumas.launcher.ui.clockTime
import com.leumas.launcher.ui.components.ChannelArt
import com.leumas.launcher.ui.components.Crest
import com.leumas.launcher.ui.components.GameArt
import com.leumas.launcher.ui.components.HeroArt
import com.leumas.launcher.ui.components.LogoPlate
import com.leumas.launcher.ui.components.Picture
import com.leumas.launcher.ui.components.Pill
import com.leumas.launcher.ui.components.ProgressLine
import com.leumas.launcher.ui.components.forGlow
import com.leumas.launcher.ui.gameTime
import com.leumas.launcher.ui.lastOpened
import com.leumas.launcher.ui.theme.Ink
import com.leumas.launcher.ui.untilTime

/** The big stage: cross-fades to whatever is selected. Swipe it sideways to walk through the apps. */
@Composable
fun Hero(state: HomeState, height: Dp, compact: Boolean, actions: HomeActions, modifier: Modifier = Modifier) {
    val latest by rememberUpdatedState(state)
    val shape = RoundedCornerShape(if (compact) 26.dp else 32.dp)
    AnimatedContent(
        targetState = state.selected,
        modifier = modifier.fillMaxWidth().height(height)
            .shadow(24.dp, shape, ambientColor = state.selected.accent.forGlow(), spotColor = state.selected.accent.forGlow())
            .clip(shape)
            .border(0.8.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.4f), Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.18f))), shape)
            .pointerInput(Unit) {
                var moved = 0f
                detectHorizontalDragGestures(onDragStart = { moved = 0f }, onDragEnd = {
                    val apps = latest.shown
                    val at = apps.indexOfFirst { it.key == latest.selected?.key }
                    if (apps.isNotEmpty() && kotlin.math.abs(moved) > 48.dp.toPx()) {
                        actions.select(apps[(at + (if (moved < 0) 1 else -1) + apps.size) % apps.size])
                    }
                }) { change, amount -> change.consume(); moved += amount }
            },
        transitionSpec = { (fadeIn(tween(460)) + scaleIn(tween(620), initialScale = 1.05f)) togetherWith fadeOut(tween(420)) },
        contentKey = { it?.key }, label = "hero",
    ) { item ->
        Box(Modifier.fillMaxSize().background(Ink)) {
            when (item) {
                is HomeItem.App -> HeroArt(item, Modifier.fillMaxSize())
                is HomeItem.Channel -> ChannelArt(item, Modifier.fillMaxSize(), hero = true)
                is HomeItem.Game -> GameArt(item, Modifier.fillMaxSize())
                is HomeItem.Video -> Picture(item.video.art)
                is HomeItem.Watching -> Picture(item.item.art)
                null -> Unit
            }
            Scrim()
            if (item != null) HeroText(item, state, compact, actions)
        }
    }
}

@Composable
private fun BoxScope.Scrim() {
    Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.25f to Color.Transparent, 1f to Ink.copy(alpha = 0.88f))))
    Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0f to Ink.copy(alpha = 0.62f), 0.6f to Color.Transparent)))
}

@Composable
private fun BoxScope.HeroText(item: HomeItem, state: HomeState, compact: Boolean, actions: HomeActions) {
    val context = LocalContext.current
    val pad = if (compact) 18.dp else 28.dp
    if (item is HomeItem.Game) {
        val a = item.game.first
        val b = item.game.second
        if (a != null && b != null) Row(
            Modifier.align(if (compact) Alignment.TopCenter else Alignment.CenterEnd).padding(pad), Arrangement.spacedBy(if (compact) 22.dp else 34.dp), Alignment.CenterVertically,
        ) {
            val size = if (compact) 62.dp else 104.dp
            Crest(a, size)
            Text(
                if (state.settings.hideScores || a.score == null || b.score == null) "v" else "${a.score} – ${b.score}",
                style = if (compact) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.displaySmall,
            )
            Crest(b, size)
        }
    }
    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(pad), Arrangement.spacedBy(if (compact) 9.dp else 12.dp)) {
        if (item is HomeItem.App && item.logo != null) {
            LogoPlate(item, Modifier.widthIn(max = if (compact) 190.dp else 320.dp).fillMaxWidth().height(if (compact) 56.dp else 96.dp), Alignment.BottomStart)
        } else {
            val title = when (item) { is HomeItem.Channel -> item.now?.title ?: item.title; else -> item.title }
            Text(
                title, Modifier.fillMaxWidth(if (compact || item is HomeItem.Game) 1f else 0.7f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = if (compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.displaySmall,
            )
        }
        val line = when (item) {
            is HomeItem.Channel -> listOfNotNull(
                item.title, item.now?.let { context.untilTime(it.stop) }, item.next?.let { "Next: ${it.title}, ${context.clockTime(it.start)}" }.takeUnless { compact },
            ).joinToString("  ·  ")
            is HomeItem.Game -> listOfNotNull(
                if (item.game.state == GameState.LIVE && !state.settings.hideScores) item.game.status else context.gameTime(item.game), item.game.venue,
            ).joinToString("  ·  ")
            is HomeItem.Video -> item.video.subtitle
            is HomeItem.Watching -> item.item.subtitle
            is HomeItem.App -> null
        }
        if (!line.isNullOrBlank()) Text(line, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        val progress = when (item) {
            is HomeItem.Channel -> item.now?.let { (state.now - it.start).toFloat() / (it.stop - it.start) }
            is HomeItem.Watching -> item.item.takeIf { it.durationMs > 0 }?.let { it.positionMs.toFloat() / it.durationMs }
            else -> null
        }
        if (progress != null) ProgressLine(progress, Modifier.widthIn(max = 320.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            val (label, icon) = when (item) {
                is HomeItem.App -> "Launch" to Icons.Rounded.PlayArrow
                is HomeItem.Channel -> "Watch live" to Icons.Rounded.LiveTv
                is HomeItem.Game -> (if (item.game.state == GameState.LIVE) "Watch live" else "Open match") to Icons.Rounded.SportsSoccer
                is HomeItem.Video -> "Play in MeeTube" to Icons.Rounded.PlayArrow
                is HomeItem.Watching -> "Resume" to Icons.Rounded.PlayArrow
            }
            Pill(label, icon = icon, selected = true) { actions.open(item) }
            when (item) {
                is HomeItem.App -> {
                    if (!compact) Pill("Artwork", icon = Icons.Rounded.Tune) { actions.menu(item) }
                    Pill(lastOpened(item.saved.lastOpened, state.now))
                    if (!compact) Pill(item.category.label)
                }
                is HomeItem.Channel -> if (!compact) Pill(item.channel.groupName)
                is HomeItem.Game -> Pill(item.game.league.name)
                is HomeItem.Watching -> Pill(item.appLabel)
                is HomeItem.Video -> Unit
            }
        }
    }
}
