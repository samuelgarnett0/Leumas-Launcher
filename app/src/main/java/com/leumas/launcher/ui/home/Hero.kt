package com.leumas.launcher.ui.home

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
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
import com.leumas.launcher.ui.components.artModel
import com.leumas.launcher.icons.AppIcon
import com.leumas.launcher.ui.components.Picture
import com.leumas.launcher.ui.components.ProgressLine
import com.leumas.launcher.ui.components.mesh
import com.leumas.launcher.ui.gameTime
import com.leumas.launcher.ui.lastOpened
import com.leumas.launcher.ui.news.ago
import com.leumas.launcher.ui.untilTime
import kotlinx.coroutines.delay

/** How long something chosen by hand stays before the cycle goes on. */
private const val PICKED_SECONDS = 20
private val IMDB = Color(0xFFF5C518)

/** The hero scrolls away at half speed, so the rows slide over it. */
fun Modifier.graphicsParallax(scrolled: () -> Int) = graphicsLayer {
    translationY = scrolled() * 0.45f
    alpha = (1f - scrolled() / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
}

/**
 * The full-width stage: cross-fades to whatever is selected, and moves on by itself through
 * [HomeState.hero] while home is in front ([active]) and nobody is touching it. Swipe it sideways
 * to move by hand; tap to open what it shows.
 */
@Composable
fun Hero(state: HomeState, height: Dp, large: Boolean, active: Boolean, actions: HomeActions, modifier: Modifier = Modifier, newsBeside: Boolean = false) {
    val latest by rememberUpdatedState(state)
    var touched by remember { mutableStateOf(false) }
    val seconds = state.settings.heroSeconds
    val lifecycle = LocalLifecycleOwner.current
    val context = LocalContext.current
    LaunchedEffect(state.selected?.key, state.picked, seconds, active, touched, state.hero.size) {
        if (seconds <= 0 || !active || touched || state.hero.size < 2) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // With a screen reader, the words shouldn't change while they're being read.
            if (context.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled) return@repeatOnLifecycle
            delay((if (latest.picked) maxOf(PICKED_SECONDS, seconds) else seconds) * 1000L)
            actions.step(1)
        }
    }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(modifier.fillMaxWidth().height(height)) {
        AnimatedContent(
            targetState = state.selected,
            modifier = Modifier.fillMaxSize()
                .pointerInput(newsBeside) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var moved = 0f
                        // At its first item with news to the left, a swipe to the right isn't taken, so it pulls that page in.
                        val atSide = newsBeside && latest.hero.let { h -> h.size < 2 || h.first().key == latest.selected?.key }
                        val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over -> if (!atSide || over < 0) { change.consume(); moved = over } } ?: return@awaitEachGesture
                        touched = true
                        try {
                            if (horizontalDrag(drag.id) { moved += it.positionChange().x; it.consume() } && kotlin.math.abs(moved) > 48.dp.toPx()) actions.step(if (moved < 0) 1 else -1)
                        } finally { touched = false }
                    }
                }
                .clickable(interaction, null, onClickLabel = "Open", role = Role.Button) { latest.selected?.let(actions::open) },
            transitionSpec = { (fadeIn(tween(520)) + scaleIn(tween(700), initialScale = 1.04f)) togetherWith fadeOut(tween(480)) },
            contentKey = { it?.key }, label = "hero",
        ) { item ->
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                when (item) {
                    is HomeItem.App -> BoxWithConstraints { HeroArt(item, Modifier.fillMaxSize(), logo = false, low = maxWidth > maxHeight * 1.6f) }
                    is HomeItem.Channel -> ChannelArt(item, Modifier.fillMaxSize(), hero = true)
                    is HomeItem.Game -> GameArt(item, Modifier.fillMaxSize())
                    is HomeItem.Video -> Picture(item.video.art)
                    is HomeItem.News -> Picture(item.article.picture)
                    is HomeItem.Watching -> Picture(item.item.art)
                    is HomeItem.Release -> Box(Modifier.fillMaxSize().mesh(item.accent)) {
                        AsyncImage(item.info.background ?: item.info.poster, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.4f))
                    }
                    is HomeItem.Widget, is HomeItem.Folder, null -> Unit
                }
                // Into the black of the page, and a touch at the top for the status bar.
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.35f), 0.14f to Color.Transparent, 0.45f to Color.Transparent,
                            0.7f to Color.Black.copy(alpha = 0.55f), 0.88f to Color.Black.copy(alpha = 0.93f), 1f to Color.Black,
                        ),
                    ),
                )
                if (item != null) HeroText(item, state, large, focused)
            }
        }
        if (state.hero.size > 1) Dots(state, Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp))
    }
}

/** Where the cycle is. */
@Composable
private fun Dots(state: HomeState, modifier: Modifier) {
    val at = state.hero.indexOfFirst { it.key == state.selected?.key }
    Row(modifier.clearAndSetSemantics { }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        state.hero.indices.forEach { i ->
            val width by animateDpAsState(if (i == at) 32.dp else 8.dp, label = "dot")
            Box(Modifier.size(width, 8.dp).clip(CircleShape).background(Color.White.copy(alpha = if (i == at) 1f else 0.85f)))
        }
    }
}

/** The outlined box, the facts beside it, and the line of facts above. */
private class Facts(val line: List<String>, val box: List<String>, val rating: String? = null, val after: String? = null)

@Composable
private fun facts(item: HomeItem, state: HomeState): Facts {
    val context = LocalContext.current
    return when (item) {
        is HomeItem.App -> Facts(listOf("App", item.category.label, lastOpened(item.saved.lastOpened, state.now)), listOf("LAUNCH"), after = "Favourite".takeIf { item.saved.favourite })
        is HomeItem.Channel -> Facts(
            listOfNotNull(item.title, item.now?.let { context.untilTime(it.stop) }), listOf("LIVE", "WATCH"), after = item.next?.let { "${context.clockTime(it.start)}  ${it.title}" },
        )
        is HomeItem.Game -> {
            val g = item.game
            val live = g.state == GameState.LIVE
            Facts(
                listOfNotNull(g.league.name, if (live) null else context.gameTime(g)),
                if (live) listOfNotNull("LIVE", g.status.takeUnless { state.settings.hideScores || it.isBlank() }) else listOf(if (g.state == GameState.UPCOMING) "UPCOMING" else "FINISHED"),
                after = g.venue,
            )
        }
        is HomeItem.Video -> Facts(listOfNotNull(if (item.music) "MeeTube Music" else "MeeTube", item.video.subtitle?.ifBlank { null }), if (item.music) listOf("PLAY") else listOf("NEW", "PLAY"))
        is HomeItem.News -> Facts(listOf("News", item.article.source).filter { it.isNotBlank() }, listOf("READ"), after = ago(item.article.at, state.now))
        is HomeItem.Watching -> Facts(listOfNotNull(item.appLabel, item.item.subtitle), listOf("RESUME"), after = item.item.takeIf { it.durationMs > 0 }?.let { "${(it.durationMs - it.positionMs) / 60_000}m left" })
        is HomeItem.Widget, is HomeItem.Folder -> Facts(emptyList(), emptyList())
        is HomeItem.Release -> Facts(
            listOfNotNull(if (item.info.type == "series") "Series" else "Movie", item.info.kinds.firstOrNull(), item.info.runtime, item.info.years),
            listOf("NEW", "NUVIO"), rating = item.info.imdbRating?.ifBlank { null },
        )
    }
}

@Composable
private fun BoxScope.HeroText(item: HomeItem, state: HomeState, large: Boolean, focused: Boolean) {
    if (item is HomeItem.Game) {
        val a = item.game.first
        val b = item.game.second
        if (a != null && b != null) Row(Modifier.align(BiasAlignment(0f, -0.2f)), Arrangement.spacedBy(if (large) 40.dp else 26.dp), Alignment.CenterVertically) {
            val size = if (large) 116.dp else 92.dp
            Crest(a, size)
            Text(if (state.settings.hideScores || a.score == null || b.score == null) "v" else "${a.score} – ${b.score}", style = MaterialTheme.typography.displaySmall)
            Crest(b, size)
        }
    }
    // On a plain colour the logo is the picture, so it's large and in the middle.
    val centred = item is HomeItem.App && item.plainBanner && item.logoOnBanner
    if (item is HomeItem.App && centred) {
        val box = Modifier.align(BiasAlignment(0f, -0.15f))
        if (item.logo != null) AsyncImage(artModel(item.logo), item.title, box.fillMaxWidth(if (large) 0.44f else 0.7f).fillMaxHeight(0.3f), contentScale = ContentScale.Fit)
        else AsyncImage(AppIcon(item.packageName), item.title, box.size(if (large) 150.dp else 130.dp).clip(RoundedCornerShape(34.dp)))
    }
    val facts = facts(item, state)
    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 34.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally,
    ) {
        val logo = (item as? HomeItem.Release)?.info?.logo
        val box = Modifier.widthIn(max = if (large) 340.dp else 270.dp).fillMaxWidth().height(if (large) 96.dp else 78.dp)
        when {
            centred -> Unit
            // A banner that already shows the brand gets the name in words, not a second logo.
            item is HomeItem.App && item.logo != null && (item.hero == null || item.logoOnBanner) -> LogoPlate(item, box)
            logo != null -> AsyncImage(logo, item.title, box, contentScale = ContentScale.Fit)
            else -> Text(
                if (item is HomeItem.Channel) item.now?.title ?: item.title else item.title, Modifier.widthIn(max = 620.dp), maxLines = if (item is HomeItem.News) 3 else 2, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, style = if (item is HomeItem.App || item is HomeItem.Release) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineLarge,
            )
        }
        Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            facts.line.forEachIndexed { i, fact ->
                if (i > 0) Dot()
                Text(fact, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val shape = RoundedCornerShape(6.dp)
            Row(
                Modifier.clip(shape).background(Color.White.copy(alpha = if (focused) 0.25f else 0f)).border(1.dp, Color.White.copy(alpha = if (focused) 1f else 0.55f), shape)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
            ) {
                facts.box.forEachIndexed { i, word ->
                    if (i > 0) Box(Modifier.size(1.dp, 13.dp).background(Color.White.copy(alpha = 0.5f)))
                    Text(word, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
            if (facts.rating != null) {
                Dot()
                Text(
                    "IMDb", Modifier.clip(RoundedCornerShape(3.dp)).background(IMDB).padding(horizontal = 4.dp), color = Color.Black,
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Black,
                )
                Text(facts.rating, color = IMDB, style = MaterialTheme.typography.titleSmall)
            }
            if (facts.after != null) {
                Dot()
                Text(facts.after, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (item is HomeItem.Watching && item.item.durationMs > 0) ProgressLine(item.item.positionMs.toFloat() / item.item.durationMs, Modifier.widthIn(max = 200.dp))
    }
}

@Composable
private fun Dot() = Box(Modifier.size(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.6f)))
