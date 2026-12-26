package com.leumas.launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.leumas.launcher.icons.AppIcon
import com.leumas.launcher.ui.HomeItem
import com.leumas.launcher.ui.theme.Ink
import java.io.File

/** Local artwork is a path; anything else is a link. */
fun artModel(path: String?): Any? = path?.let { if (it.startsWith("/")) File(it) else it }

/** A soft mesh of the app's own colours. */
fun Modifier.mesh(accent: Color): Modifier = drawBehind {
    val base = accent.forGlow()
    drawRect(Brush.linearGradient(listOf(lerp(base, Color.Black, 0.45f), lerp(base.shiftHue(-24f), Color.Black, 0.72f))))
    fun blob(color: Color, x: Float, y: Float, r: Float, a: Float) = drawRect(
        Brush.radialGradient(listOf(color.copy(alpha = a), Color.Transparent), Offset(size.width * x, size.height * y), size.maxDimension * r),
    )
    blob(base, 0.1f, 0.05f, 0.7f, 0.95f)
    blob(base.shiftHue(38f), 1f, 0.4f, 0.6f, 0.6f)
    blob(lerp(base, Color.White, 0.35f), 0.35f, 0.42f, 0.38f, 0.45f)
    blob(base.shiftHue(-40f), 0.2f, 1f, 0.55f, 0.6f)
}

/** The 2:3 cover of an app: real art, else its brand logo, else its own icon under glass. */
@Composable
fun PosterArt(app: HomeItem.App, modifier: Modifier = Modifier, caption: Boolean = true) {
    val accent = accentOf(app.saved.accent)
    // The mesh is underneath real art too, so a card is never black while its picture loads.
    Box(modifier.mesh(accent)) {
        when {
            app.grid != null -> {
                AsyncImage(artModel(app.grid), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                if (app.logoOnPoster) Box(
                    // Darkest behind the logo, as on banners. A plain colour stays pure.
                    if (app.plainPoster) Modifier.fillMaxSize() else Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Black.copy(alpha = 0.18f)))),
                    Alignment.Center,
                ) {
                    if (app.logo != null) AsyncImage(artModel(app.logo), null, Modifier.fillMaxWidth(0.76f).fillMaxHeight(0.36f), contentScale = ContentScale.Fit)
                    else AsyncImage(AppIcon(app.packageName), null, Modifier.fillMaxWidth(0.44f).aspectRatio(1f).clip(RoundedCornerShape(14.dp)))
                }
            }
            app.logo != null -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                IconHaze(app)
                LogoPlate(app, Modifier.fillMaxWidth(0.8f).fillMaxHeight(0.34f))
            }
            else -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                IconHaze(app)
                IconUnderGlass(app, 0.56f)
            }
        }
        // Bottom vignette, so the caption reads on any art.
        if (caption) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.82f))))
        if (caption) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(12.dp)) {
            if (app.grid != null && app.logo != null && !app.gridHasTitle && !app.logoOnPoster) {
                LogoPlate(app, Modifier.fillMaxWidth(0.78f).size(width = 160.dp, height = 40.dp), Alignment.BottomStart)
            } else {
                Text(app.title, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The transparent logo. A dark one gets a soft light behind it, so black lettering still shows. */
@Composable
fun LogoPlate(app: HomeItem.App, modifier: Modifier = Modifier, alignment: Alignment = Alignment.Center) {
    Box(
        modifier.drawBehind {
            drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.20f), Color.Transparent), center, size.maxDimension * 0.55f))
        },
        alignment,
    ) {
        AsyncImage(artModel(app.logo), app.title, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, alignment = alignment)
    }
}

/** The icon itself, enormous and out of focus, as the light in the picture. */
@Composable
private fun IconHaze(app: HomeItem.App) {
    AsyncImage(
        AppIcon(app.packageName, bleed = true), null,
        Modifier.fillMaxSize().blur(48.dp), contentScale = ContentScale.Crop, alpha = 0.55f,
    )
}

@Composable
private fun IconUnderGlass(app: HomeItem.App, fraction: Float) {
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
        val side = minOf(maxWidth, maxHeight) * fraction
        val shape = RoundedCornerShape(side * 0.28f)
        Box(
            Modifier.offset(y = -maxHeight * 0.05f).size(side * 1.3f)
                .glass(RoundedCornerShape(side * 0.36f), 1.5f),
            Alignment.Center,
        ) {
            AsyncImage(AppIcon(app.packageName), null, Modifier.size(side).clip(shape))
        }
    }
}

/** A brand card: the logo (or the icon) alone on near-black, the way streaming apps show services. */
@Composable
fun BrandArt(app: HomeItem.App, modifier: Modifier = Modifier) {
    val accent = accentOf(app.saved.accent)
    Box(modifier.background(Brush.verticalGradient(listOf(lerp(accent, Color.Black, 0.62f), Color(0xFF050505)))), Alignment.Center) {
        if (app.logo != null) LogoPlate(app, Modifier.fillMaxWidth(0.7f).fillMaxHeight(0.5f))
        else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
            AsyncImage(AppIcon(app.packageName), null, Modifier.size(50.dp))
            Text(app.title, Modifier.padding(horizontal = 10.dp), style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A wide card for an app: its banner with the logo on top, or its icon when it has no logo. Without a banner, a brand card. */
@Composable
fun BannerArt(app: HomeItem.App, modifier: Modifier = Modifier) {
    if (app.hero == null) return BrandArt(app, modifier)
    Box(modifier.mesh(accentOf(app.saved.accent)), Alignment.Center) {
        AsyncImage(artModel(app.hero), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (app.logoOnBanner) {
            // Darkest behind the logo, so it reads on any picture and the edges keep their colour. A plain colour stays pure.
            if (!app.plainBanner) Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Black.copy(alpha = 0.22f)))))
            if (app.logo != null) AsyncImage(artModel(app.logo), app.title, Modifier.fillMaxWidth(0.66f).fillMaxHeight(0.5f), contentScale = ContentScale.Fit)
            else AsyncImage(AppIcon(app.packageName), app.title, Modifier.fillMaxHeight(0.46f).aspectRatio(1f).clip(RoundedCornerShape(14.dp)))
        }
    }
}

/** The wide backdrop for an app. Without [logo] room is left below for the hero's own title; [low] when it's far wider than tall. */
@Composable
fun HeroArt(app: HomeItem.App, modifier: Modifier = Modifier, logo: Boolean = true, low: Boolean = false) {
    val accent = accentOf(app.saved.accent)
    Box(modifier.mesh(accent)) {
        when {
            app.hero != null -> AsyncImage(artModel(app.hero), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            app.grid != null -> {
                // No wide art: the poster stands sharp at the side of its own soft light.
                AsyncImage(artModel(app.grid), null, Modifier.fillMaxSize().blur(56.dp), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Ink.copy(alpha = 0.25f)))
                AsyncImage(
                    artModel(app.grid), null,
                    (if (logo) Modifier.align(Alignment.CenterEnd).padding(end = 20.dp).fillMaxHeight(0.8f) else Modifier.align(BiasAlignment(0f, if (low) -0.62f else -0.6f)).fillMaxHeight(if (low) 0.36f else 0.47f))
                        .shadow(28.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp)),
                    contentScale = ContentScale.FillHeight,
                )
            }
            else -> Box(Modifier.fillMaxSize()) {
                IconHaze(app)
                Box(if (logo) Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.42f) else Modifier.align(BiasAlignment(0f, if (low) -0.6f else -0.55f)).size(if (low) 150.dp else 210.dp)) { IconUnderGlass(app, 0.5f) }
            }
        }
    }
}

@Composable
fun CentredNote(title: String, body: String, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Column(
        modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
