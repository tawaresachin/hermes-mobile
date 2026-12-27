package com.hermes.mobile.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.unit.dp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

// ─── Dark color scheme (Telegram inspired) ───
private val DarkColorScheme = darkColorScheme(
    primary = HermesPrimary,
    onPrimary = DarkBg,
    primaryContainer = HermesPrimaryDark,
    secondary = HermesSecondary,
    onSecondary = DarkBg,
    tertiary = HermesPrimary,
    background = DarkBg,
    onBackground = DarkFg,
    surface = DarkSurface,
    onSurface = DarkFg,
    surfaceVariant = DarkSurface2,
    onSurfaceVariant = DarkFgMuted,
    outline = DarkBorder,
    outlineVariant = DarkBorder,
    error = ErrorDark,
    onError = DarkBg,
    inverseSurface = LightSurface,
    inverseOnSurface = LightFg,
)

// ─── Light color scheme (Telegram inspired) ───
private val LightColorScheme = lightColorScheme(
    primary = HermesPrimary,
    onPrimary = OnAccentWhite,
    primaryContainer = AccentContainerLight,
    secondary = HermesSecondary,
    onSecondary = OnAccentWhite,
    tertiary = HermesPrimary,
    background = LightBg,
    onBackground = LightFg,
    surface = LightSurface,
    onSurface = LightFg,
    surfaceVariant = LightSurface2,
    onSurfaceVariant = LightFgMuted,
    outline = LightBorder,
    outlineVariant = LightBorder,
    error = ErrorLight,
    onError = OnAccentWhite,
    inverseSurface = DarkSurface,
    inverseOnSurface = DarkFg,
)

// ─── LocalDarkTheme — allows Settings to override system theme ───
val LocalDarkTheme = staticCompositionLocalOf { false }

@Composable
fun HermesMobileTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colorScheme.background.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = HermesTypography,
        shapes = HermesShapes,
        content = content
    )
}

// Token scales (see token-map.md)

/** One radius scale for the whole app; chat keeps its bubble-tail exception. */
val HermesShapes = Shapes(
 extraSmall = RoundedCornerShape(4.dp),
 small = RoundedCornerShape(8.dp),
 medium = RoundedCornerShape(12.dp),
 large = RoundedCornerShape(16.dp),
 extraLarge = RoundedCornerShape(24.dp),
)

/** 4dp spacing grid. */
object HermesSpacing {
 val xxs = 2.dp
 val xs = 4.dp
 val sm = 8.dp
 val md = 12.dp
 val lg = 16.dp
 val xl = 24.dp
 val xxl = 32.dp
}

/** Motion durations + emphasized easing. */
object HermesMotion {
 const val durShort = 150
 const val durMedium = 250
 const val durLong = 400
 val emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}
