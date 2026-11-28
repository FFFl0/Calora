package com.calora.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.dp

/** Spacing on a 4-pt baseline; layouts mostly use 8/16/24/40. */
object Space {
    val xxs = 2.dp
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val section = 40.dp
    val gutter = 20.dp
}

/**
 * Corners are small and consistent: 4dp for controls, 8dp for sheets/plates.
 * Nothing in Calora is pill-shaped except the tiny status dots.
 */
object Corners {
    val control = RoundedCornerShape(4.dp)
    val plate = RoundedCornerShape(8.dp)
    val sheet = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
}

enum class ThemeMode { SYSTEM, LIGHT, DARK }

object Calora {
    val colors: CaloraColors
        @Composable @ReadOnlyComposable get() = LocalCaloraColors.current
    val type: CaloraType
        @Composable @ReadOnlyComposable get() = LocalCaloraType.current
}

@Composable
fun CaloraTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val c = if (dark) DarkCaloraColors else LightCaloraColors
    // Material is kept underneath only so platform pieces (date pickers, ripples,
    // text-field cursors) inherit the brand palette instead of Material purple.
    val scheme = if (dark) darkColorScheme(
        primary = c.ink, onPrimary = c.paper, secondary = c.olive, tertiary = c.tomato,
        background = c.paper, onBackground = c.ink, surface = c.card, onSurface = c.ink,
        surfaceVariant = c.sand, onSurfaceVariant = c.inkSoft, outline = c.rule, error = c.tomato,
        surfaceContainerHigh = c.card, surfaceContainer = c.card, surfaceContainerLow = c.paper,
    ) else lightColorScheme(
        primary = c.ink, onPrimary = c.paper, secondary = c.olive, tertiary = c.tomato,
        background = c.paper, onBackground = c.ink, surface = c.card, onSurface = c.ink,
        surfaceVariant = c.sand, onSurfaceVariant = c.inkSoft, outline = c.rule, error = c.tomato,
        surfaceContainerHigh = c.card, surfaceContainer = c.card, surfaceContainerLow = c.paper,
    )
    MaterialTheme(
        colorScheme = scheme,
        shapes = Shapes(
            extraSmall = Corners.control, small = Corners.control, medium = Corners.plate,
            large = Corners.plate, extraLarge = Corners.plate,
        ),
    ) {
        CompositionLocalProvider(
            LocalCaloraColors provides c,
            LocalCaloraType provides DefaultCaloraType,
            LocalContentColor provides c.ink,
            LocalTextSelectionColors provides TextSelectionColors(c.tomato, c.tomato.copy(alpha = 0.3f)),
            content = content,
        )
    }
}
