package com.leumas.launcher.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.leumas.launcher.data.live.GameState
import com.leumas.launcher.data.live.TeamSide
import com.leumas.launcher.ui.HomeItem
import com.leumas.launcher.ui.gameTime
import com.leumas.launcher.ui.theme.Ink
import com.leumas.launcher.ui.theme.LiveRed
import com.leumas.launcher.ui.theme.Periwinkle
import com.leumas.launcher.ui.untilTime

/**
 * The body every card shares: it lifts and glows in its own colour when selected, focused by a
 * D-pad, or pressed.
 */
@Composable
fun LiftCard(
    description: String, selected: Boolean, glow: Color, onClick: () -> Unit, modifier: Modifier = Modifier,
    radius: Dp = 20.dp, onLongClick: (() -> Unit)? = null, onFocused: () -> Unit = {}, content: @Composable BoxScope.() -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bounce = spring<Float>(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)
    val scale by animateFloatAsState(if (pressed) 0.965f else if (selected) 1.045f else 1f, bounce, label = "lift")
    val rise by animateFloatAsState(if (selected) -5f else 0f, bounce, label = "rise")
    val depth by animateDpAsState(if (selected) 26.dp else 5.dp, label = "depth")
    val shape = RoundedCornerShape(radius)
    val light = glow.forGlow()
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale; translationY = rise.dp.toPx() }
            .shadow(depth, shape, ambientColor = if (selected) light else Color.Black, spotColor = if (selected) light else Color.Black)
            .clip(shape)
            .background(Ink)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .combinedClickable(
                interactionSource = interaction, indication = androidx.compose.material3.ripple(), onClick = onClick,
                onLongClickLabel = onLongClick?.let { "Change artwork and options" },
                onLongClick = onLongClick?.let { { haptics.performHapticFeedback(HapticFeedbackType.LongPress); it() } },
            )
            .semantics { contentDescription = description },
    ) {
        content()
        Box(
            Modifier.matchParentSize().border(
                if (selected) 2.dp else 0.8.dp,
                Brush.linearGradient(
                    0f to Color.White.copy(alpha = if (selected) 0.95f else 0.38f), 0.4f to (if (selected) light else Color.White.copy(alpha = 0.08f)),
                    1f to Color.White.copy(alpha = if (selected) 0.55f else 0.16f),
                ),
                shape,
            ),
        )
    }
}

@Composable
fun PosterCard(
    app: HomeItem.App, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier, onFocused: () -> Unit = {}, caption: Boolean = true,
) = LiftCard(app.title, selected, accentOf(app.saved.accent), onClick, if (caption) modifier.aspectRatio(2f / 3f) else modifier, if (caption) 20.dp else 12.dp, onLongClick = onLongClick, onFocused = onFocused) {
    PosterArt(app, Modifier.fillMaxSize(), caption)
}

@Composable
fun ReleaseCard(item: HomeItem.Release, rank: Int?, tag: String?, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, onFocused: () -> Unit = {}, wide: Boolean = false) =
    LiftCard(listOfNotNull(rank?.toString(), item.title, tag).joinToString(", "), selected, channelColor(item.title), onClick, modifier, 12.dp, onFocused = onFocused) {
        Box(Modifier.matchParentSize().mesh(channelColor(item.title)), Alignment.Center) {
            Text(
                item.title, Modifier.padding(8.dp), style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 4,
                overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        AsyncImage(if (wide) item.info.background ?: item.info.poster else item.info.poster, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        if (wide) {
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.75f))))
            AsyncImage(item.info.logo, null, Modifier.align(Alignment.Center).fillMaxWidth(0.62f).fillMaxHeight(0.42f), contentScale = ContentScale.Fit)
        }
        if (rank != null) {
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 0.35f to Color.Transparent)))
            Text(
                "$rank", Modifier.align(Alignment.TopStart).padding(start = 9.dp),
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                    brush = Brush.verticalGradient(listOf(Color.White, Color(0xFFB9BDC4))),
                    shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 8f),
                ),
            )
        }
        if (tag != null) Text(
            tag, Modifier.align(Alignment.BottomCenter).clip(RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp)).background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1,
        )
    }

/** A 16:9 card with a picture, a caption and maybe a progress bar. */
@Composable
private fun WideCard(
    title: String, subtitle: String?, selected: Boolean, glow: Color, onClick: () -> Unit, modifier: Modifier, onFocused: () -> Unit,
    onLongClick: (() -> Unit)? = null, badge: String? = null, live: Boolean = false, progress: Float? = null, logo: (@Composable () -> Unit)? = null, art: @Composable BoxScope.() -> Unit,
) = LiftCard(listOfNotNull(badge, title, subtitle).joinToString(", "), selected, glow, onClick, modifier, 12.dp, onLongClick, onFocused) {
    art()
    Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.86f))))
    if (badge != null) Badge(badge, live, Modifier.align(Alignment.TopEnd).padding(7.dp))
    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 11.dp, vertical = 8.dp)) {
        if (logo != null) logo()
        else Text(title, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (progress != null) ProgressLine(progress, Modifier.padding(top = 7.dp), if (live) LiveRed else Color.White)
    }
}

@Composable
fun ProgressLine(progress: Float, modifier: Modifier = Modifier, color: Color = Color.White) {
    Box(modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f))) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(color))
    }
}

@Composable
fun Badge(text: String, live: Boolean, modifier: Modifier = Modifier) {
    Text(
        text, modifier.clip(RoundedCornerShape(7.dp)).background(if (live) LiveRed else Color.Black.copy(alpha = 0.55f)).padding(horizontal = 7.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1,
    )
}

@Composable
fun AppCapsule(app: HomeItem.App, subtitle: String?, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier, onFocused: () -> Unit = {}, brand: Boolean = false) =
    if (brand) LiftCard(app.title, selected, accentOf(app.saved.accent), onClick, modifier, 12.dp, onLongClick, onFocused) { BannerArt(app, Modifier.matchParentSize()) }
    else WideCard(
        app.title, subtitle, selected, accentOf(app.saved.accent), onClick, modifier, onFocused, onLongClick,
        // The logo in place of the name; nothing when the banner already shows it.
        logo = when {
            app.hero != null && !app.logoOnBanner -> ({})
            app.logo != null -> ({ AsyncImage(artModel(app.logo), null, Modifier.padding(bottom = 4.dp).fillMaxWidth(0.6f).height(34.dp), contentScale = ContentScale.Fit, alignment = Alignment.BottomStart) })
            else -> null
        },
    ) { HeroArt(app, Modifier.fillMaxSize()) }

@Composable
fun WatchingCard(item: HomeItem.Watching, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, onFocused: () -> Unit = {}) {
    val w = item.item
    WideCard(
        w.title, w.subtitle ?: item.appLabel, selected, Periwinkle, onClick, modifier, onFocused,
        badge = if (w.durationMs > 0) "${(w.durationMs - w.positionMs).coerceAtLeast(0) / 60_000}m left" else item.appLabel,
        progress = if (w.durationMs > 0) w.positionMs.toFloat() / w.durationMs else null,
    ) {
        Picture(w.art)
    }
}

@Composable
fun VideoCard(item: HomeItem.Video, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, onFocused: () -> Unit = {}) =
    WideCard(item.title, item.video.subtitle, selected, Color(0xFFFF2D55), onClick, modifier, onFocused) {
        Picture(item.video.art)
    }

/** Whether this folder is drawn as overlapping cards, which takes at least two. */
val HomeItem.Folder.binder get() = folder.cover == com.leumas.launcher.data.settings.Folder.BINDER && apps.size > 1

/** How far each card behind the first pokes out: a centimetre, or less to fit up to five in a carousel. */
private const val CM = 63f
private const val BINDER_MOST = 5
private fun edge(cards: Int, width: Dp): Dp = minOf(CM * 2 / (cards - 1), CM).dp * (width / 126.dp).coerceIn(0.6f, 1f)

/** A binder is a card wide, plus the edges behind it. */
fun folderWidth(item: HomeItem.Folder, width: Dp): Dp = if (!item.binder) width else minOf(item.apps.size, BINDER_MOST).let { width + edge(it, width) * (it - 1) }

/** The folder's apps as they look on their own, side by side with each tucked behind the one before. */
@Composable
fun BinderCard(item: HomeItem.Folder, wide: Boolean, card: DpSize, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.975f else 1f, label = "binder")
    val shown = item.apps.take(BINDER_MOST)
    val edge = edge(shown.size, card.width)
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale }.combinedClickable(
            interactionSource = interaction, indication = null, onClick = onClick, onLongClickLabel = "Change this folder",
            onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLongClick() },
        ).semantics(mergeDescendants = true) { contentDescription = "${item.title}, folder" },
    ) {
        // The furthest back is drawn first.
        shown.withIndex().reversed().forEach { (i, app) ->
            Box(Modifier.offset(x = edge * i).size(card).shadow(10.dp, shape, ambientColor = Color.Black, spotColor = Color.Black).clip(shape).background(Ink)) {
                if (wide) BannerArt(app, Modifier.matchParentSize()) else PosterArt(app, Modifier.matchParentSize(), caption = false)
                // Its edge falls into the shadow of the card in front.
                if (i > 0) Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(edge).background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.6f), 0.45f to Color.Transparent)))
                Box(Modifier.matchParentSize().border(0.8.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.38f), Color.White.copy(alpha = 0.12f))), shape))
            }
        }
    }
}

/** A folder: its own picture, the artwork of one app inside, or a collage of the first four. */
@Composable
fun FolderCard(item: HomeItem.Folder, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier, wide: Boolean = false, named: Boolean = false) {
    val cover = item.apps.firstOrNull { it.packageName == item.folder.cover }
    val picture = item.folder.picture
    LiftCard("${item.title}, folder", false, Periwinkle, onClick, modifier, 12.dp, onLongClick) {
        if (picture != null) {
            Box(Modifier.matchParentSize().mesh(channelColor(item.title)))
            AsyncImage(artModel(picture), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            if (named) Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f))))
        } else if (cover != null) {
            if (wide || cover.grid == null) BannerArt(cover, Modifier.matchParentSize()) else PosterArt(cover, Modifier.matchParentSize(), caption = false)
        } else Box(Modifier.matchParentSize().mesh(channelColor(item.title)), Alignment.Center) {
            Column(Modifier.padding(bottom = if (named) 16.dp else 0.dp), Arrangement.spacedBy(8.dp)) {
                item.apps.take(4).chunked(if (wide) 4 else 2).forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        line.forEach { app -> AsyncImage(com.leumas.launcher.icons.AppIcon(app.packageName), null, Modifier.size(38.dp).clip(RoundedCornerShape(10.dp))) }
                    }
                }
            }
            if (item.apps.isEmpty()) Icon(Icons.Rounded.Folder, null, Modifier.size(44.dp), tint = Color.White.copy(alpha = 0.8f))
        }
        if (named && cover == null) Text(
            item.title, Modifier.align(Alignment.BottomStart).padding(horizontal = 11.dp, vertical = 8.dp), style = MaterialTheme.typography.titleSmall,
            color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        // The mark that says there's more inside.
        Icon(Icons.Rounded.Folder, null, Modifier.align(Alignment.TopEnd).padding(7.dp).size(16.dp), tint = Color.White.copy(alpha = 0.75f))
    }
}

/** Just the picture, filling the card: an album cover, or a video in a square or poster row. */
@Composable
fun CoverCard(item: HomeItem.Video, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, onFocused: () -> Unit = {}) =
    LiftCard(listOfNotNull(item.title, item.video.subtitle).joinToString(", "), selected, Color(0xFFFF2D55), onClick, modifier, 12.dp, onFocused = onFocused) {
        Box(Modifier.matchParentSize().mesh(channelColor(item.title)))
        AsyncImage(item.video.art, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
    }

/** Fills with a square cover too: the sharp picture sits on a soft copy of itself. */
@Composable
fun BoxScope.Picture(art: String?) {
    Box(Modifier.matchParentSize().mesh(Periwinkle))
    if (art == null) return
    AsyncImage(artModel(art), null, Modifier.matchParentSize().blur(30.dp), contentScale = ContentScale.Crop, alpha = 0.8f)
    AsyncImage(artModel(art), null, Modifier.matchParentSize(), contentScale = ContentScale.Fit)
}

@Composable
fun ChannelCard(item: HomeItem.Channel, now: Long, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, onFocused: () -> Unit = {}) {
    val on = item.now
    val context = LocalContext.current
    WideCard(
        on?.title ?: item.title,
        when {
            on != null -> "${item.title}  ·  ${context.untilTime(on.stop)}"
            else -> item.channel.groupName
        },
        selected, channelColor(item.title), onClick, modifier, onFocused, badge = "LIVE", live = true,
        progress = on?.let { (now - it.start).toFloat() / (it.stop - it.start) },
    ) { ChannelArt(item, Modifier.matchParentSize()) }
}

@Composable
fun ChannelArt(item: HomeItem.Channel, modifier: Modifier = Modifier, hero: Boolean = false) {
    Box(modifier.mesh(channelColor(item.title)), Alignment.Center) {
        val still = item.now?.icon
        if (still != null) AsyncImage(still, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(
            if (still != null) Modifier.align(Alignment.TopEnd).padding(10.dp).size(52.dp, 32.dp) else if (hero) Modifier.align(Alignment.CenterEnd).padding(end = 36.dp).fillMaxWidth(0.3f).fillMaxHeight(0.5f)
            else Modifier.align(Alignment.TopCenter).padding(top = 12.dp).fillMaxWidth(0.42f).fillMaxHeight(0.42f),
            Alignment.Center,
        ) {
            if (item.channel.logo != null) AsyncImage(item.channel.logo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            else if (still == null) Text(
                item.title, style = if (hero) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

/** A steady colour for a channel, from its name. */
fun channelColor(name: String): Color = Color.hsv(((name.hashCode() % 360) + 360) % 360f, 0.55f, 0.6f)

@Composable
fun GameCard(item: HomeItem.Game, hideScores: Boolean, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, onFocused: () -> Unit = {}) {
    val g = item.game
    val context = LocalContext.current
    val live = g.state == GameState.LIVE
    LiftCard(
        "${g.league.name}, ${g.title}, ${if (live && !hideScores) g.status else context.gameTime(g)}", selected,
        accentOf(g.first?.color), onClick, modifier, 12.dp, onFocused = onFocused,
    ) {
        GameArt(item, Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f))))
        Badge(if (live) "LIVE" else g.league.name, live, Modifier.align(Alignment.TopEnd).padding(7.dp))
        val a = g.first
        val b = g.second
        if (a != null && b != null) Row(
            Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 14.dp),
            Arrangement.SpaceEvenly, Alignment.CenterVertically,
        ) {
            Crest(a, 40.dp)
            Text(
                if (hideScores || a.score == null || b.score == null) "v" else "${a.score} – ${b.score}",
                style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1,
            )
            Crest(b, 40.dp)
        }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 11.dp, vertical = 8.dp)) {
            Text(g.title, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (live && !hideScores) "${g.league.name}  ·  ${g.status}" else context.gameTime(g),
                style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun Crest(side: TeamSide, size: Dp) {
    if (side.logo != null) AsyncImage(side.logo, side.name, Modifier.size(size), contentScale = ContentScale.Fit)
    else Box(Modifier.size(size).glass(CircleShape), Alignment.Center) { Text(side.short, style = MaterialTheme.typography.titleMedium, color = Color.White) }
}

/** Both teams' colours, meeting on a slant. */
@Composable
fun GameArt(item: HomeItem.Game, modifier: Modifier = Modifier) {
    val g = item.game
    val one = g.first?.let { accentOf(it.color) } ?: channelColor(g.league.name)
    val two = g.second?.let { accentOf(it.color) } ?: one.shiftHue(30f)
    Box(modifier.mesh(one).drawBehind {
        val half = Path().apply {
            moveTo(size.width * 0.58f, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height); lineTo(size.width * 0.42f, size.height); close()
        }
        drawPath(half, Brush.linearGradient(listOf(two.forGlow(), androidx.compose.ui.graphics.lerp(two.forGlow(), Color.Black, 0.55f))))
    })
}
