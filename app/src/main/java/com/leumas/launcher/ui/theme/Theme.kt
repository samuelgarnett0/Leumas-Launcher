package com.leumas.launcher.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.leumas.launcher.R

val Ink = Color(0xFF07080D)
val Periwinkle = Color(0xFF8C9AFF)
val LiveRed = Color(0xFFFF4D5E)
val KeepGreen = Color(0xFF4ADE9C)

@OptIn(ExperimentalTextApi::class)
private fun outfit(weight: Int) =
    Font(R.font.outfit, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

val Outfit = FontFamily(outfit(400), outfit(500), outfit(600), outfit(700))

private fun style(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0) =
    TextStyle(fontFamily = Outfit, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = tracking.em)

private val type = Typography(
    displaySmall = style(38, 42, FontWeight.Bold, -0.02),
    headlineLarge = style(30, 34, FontWeight.Bold, -0.015),
    headlineSmall = style(23, 28, FontWeight.SemiBold, -0.01),
    titleLarge = style(20, 25, FontWeight.SemiBold),
    titleMedium = style(16, 21, FontWeight.SemiBold),
    titleSmall = style(14, 18, FontWeight.SemiBold),
    bodyLarge = style(16, 23, FontWeight.Normal),
    bodyMedium = style(14, 20, FontWeight.Normal),
    bodySmall = style(12, 16, FontWeight.Normal),
    labelLarge = style(14, 18, FontWeight.SemiBold),
    labelMedium = style(12, 16, FontWeight.Medium),
    labelSmall = style(11, 14, FontWeight.SemiBold),
)

@Composable
fun LeumasTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = Periwinkle, onPrimary = Ink, secondary = Periwinkle, background = Ink, onBackground = Color.White,
        surface = Color(0xFF12141D), onSurface = Color.White, onSurfaceVariant = Color(0xB8FFFFFF), outline = Color(0x40FFFFFF),
        error = LiveRed,
    ),
    typography = type,
    content = content,
)
