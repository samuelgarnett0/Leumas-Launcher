package com.leumas.launcher.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.leumas.launcher.ui.theme.Ink
import com.leumas.launcher.ui.theme.Periwinkle
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/** What floating glass blurs. Null inside something that is itself floating. */
val LocalHaze = compositionLocalOf<HazeState?> { null }

/** A light catching the top-left edge and leaving faintly at the bottom-right. */
private val specular = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.42f), 0.35f to Color.White.copy(alpha = 0.10f),
    0.7f to Color.White.copy(alpha = 0.05f), 1f to Color.White.copy(alpha = 0.22f),
)

/** Clear glass, for controls resting on the ambient background. */
fun Modifier.glass(shape: Shape, strength: Float = 1f): Modifier = this
    .clip(shape)
    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.15f * strength), Color.White.copy(alpha = 0.06f * strength))))
    .border(0.8.dp, specular, shape)

/** Frosted glass, for things floating over content: really blurs what is behind it. */
@Composable
fun Modifier.frosted(shape: Shape, tint: Color = Ink.copy(alpha = 0.55f)): Modifier {
    val haze = LocalHaze.current
    val base = clip(shape)
    val filled = if (haze == null) base.background(Color(0xF012141D)) else base.hazeEffect(
        haze, HazeStyle(backgroundColor = Ink, tint = HazeTint(tint), blurRadius = 28.dp, noiseFactor = 0.06f),
    )
    return filled
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.03f))))
        .border(0.8.dp, specular, shape)
}

/** The room light: glows in the colour of whatever is selected, and eases to the next one. */
@Composable
fun AmbientBackground(accent: Color, modifier: Modifier = Modifier) {
    val main by animateColorAsState(accent.forGlow(), tween(900), label = "ambient")
    val side by animateColorAsState(accent.shiftHue(42f).forGlow(), tween(1300), label = "ambientSide")
    Box(
        modifier.fillMaxSize().background(Ink).drawBehind {
            val r = size.maxDimension
            fun glow(color: Color, alpha: Float, x: Float, y: Float, radius: Float) {
                val at = Offset(size.width * x, size.height * y)
                drawRect(Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), at, r * radius))
            }
            glow(main, 0.55f, 0.12f, 0f, 0.75f)
            glow(side, 0.34f, 1f, 0.35f, 0.65f)
            glow(main, 0.26f, 0.35f, 1.05f, 0.6f)
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Ink.copy(alpha = 0.35f))), size = Size(size.width, size.height))
        },
    )
}

fun Color.shiftHue(degrees: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(toArgb(), hsv)
    return Color.hsv((hsv[0] + degrees + 360f) % 360f, hsv[1], hsv[2])
}

/** Keeps a glow visible for near-black art and calm for near-white. Greys stay grey. */
fun Color.forGlow(): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(toArgb(), hsv)
    return Color.hsv(hsv[0], hsv[1].coerceAtMost(0.85f), hsv[2].coerceIn(0.42f, 0.85f))
}

fun accentOf(argb: Int?): Color = argb?.let(::Color) ?: Periwinkle

@Composable
fun Pill(
    text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, selected: Boolean = false,
    enabled: Boolean = true, onClick: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = CircleShape
    val content = if (selected) Ink else Color.White
    val surface = if (selected) Modifier.clip(shape).background(Color.White) else Modifier.glass(shape, if (onClick == null) 0.6f else 1f)
    Row(
        modifier
            .then(if (onClick != null) Modifier.heightIn(min = 44.dp) else Modifier.heightIn(min = 32.dp))
            .then(surface)
            .then(if (focused) Modifier.border(2.dp, Periwinkle, shape) else Modifier)
            .then(if (onClick != null) Modifier.clickable(interaction, androidx.compose.material3.ripple(), enabled, role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = if (onClick == null) 12.dp else 17.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(18.dp), tint = content)
        Text(
            text, color = content.copy(alpha = if (enabled) 1f else 0.5f), maxLines = 1,
            style = if (onClick == null) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
fun GlassIconButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, size: Dp = 46.dp, bare: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier.size(size)
            .then(if (bare) Modifier.clip(CircleShape) else Modifier.glass(CircleShape))
            .then(if (focused) Modifier.border(2.dp, Periwinkle, CircleShape) else Modifier)
            .clickable(interaction, androidx.compose.material3.ripple(), role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(22.dp), tint = Color.White) }
}

/** A frosted sheet over the home screen: from the bottom when folded, a centred panel when unfolded. */
@Composable
fun GlassSheet(visible: Boolean, wide: Boolean, onClose: () -> Unit, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    AnimatedVisibility(visible, enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
                .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close", onClick = onClose),
        )
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(visible, enter = slideInVertically(tween(300)) { it }, exit = slideOutVertically(tween(220)) { it }) {
            val shape = if (wide) RoundedCornerShape(32.dp) else RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
            Box(
                modifier
                    .then(if (wide) Modifier.padding(24.dp).widthIn(max = 860.dp) else Modifier)
                    .fillMaxWidth()
                    .frosted(shape, Ink.copy(alpha = 0.66f))
                    // Taps on the sheet itself mustn't reach the scrim.
                    .pointerInput(Unit) { detectTapGestures { } },
            ) { CompositionLocalProvider(LocalHaze provides null, LocalContentColor provides Color.White) { content() } }
        }
    }
}
