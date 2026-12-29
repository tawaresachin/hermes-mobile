package com.hermes.mobile.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp


/** Single source of truth for "is the active scheme dark?" — replaces the
 * deleted LocalDarkTheme CompositionLocal. Derived from the scheme itself. */
@Composable
fun isDarkMaterialTheme(): Boolean =
    MaterialTheme.colorScheme.background.luminance() < 0.5f

// Dynamic color OFF by default: the brand scheme is the identity; a
// wallpaper-derived scheme would silently re-skin the app per device.
@Composable
fun HermesMobileTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> HermesDarkScheme
        else -> HermesLightScheme
    }
    // One shape system everywhere: 10dp small (chips/inputs), 20dp medium
    // (bubbles/cards), 28dp large (sheets). No per-screen radii.
    val shapes = Shapes(
        small = RoundedCornerShape(10.dp),
        medium = RoundedCornerShape(20.dp),
        large = RoundedCornerShape(28.dp)
    )
    MaterialTheme(colorScheme = colorScheme, typography = HermesTypography, shapes = shapes, content = content)
}
