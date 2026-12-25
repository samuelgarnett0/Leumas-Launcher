package com.leumas.launcher.ui.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import com.leumas.launcher.ui.theme.Ink
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import androidx.compose.ui.unit.dp

/** A whole screen of frosted glass over the home screen. */
@Composable
fun OverlayScaffold(content: @Composable BoxScope.() -> Unit) {
    val haze = LocalHaze.current
    Box(
        Modifier.fillMaxSize()
            .then(
                if (haze == null) Modifier.background(Color(0xF5090A10))
                else Modifier.hazeEffect(haze, HazeStyle(backgroundColor = Ink, tint = HazeTint(Ink.copy(alpha = 0.72f)), blurRadius = 44.dp, noiseFactor = 0.05f)),
            )
            // Stops taps reaching the home screen. Not clickable(), which would make screen readers treat it all as one button.
            .pointerInput(Unit) { detectTapGestures { } }
            .safeDrawingPadding().imePadding(),
        content = content,
    )
}
