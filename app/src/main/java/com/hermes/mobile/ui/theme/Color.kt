package com.hermes.mobile.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color

// One scheme, role-named. Primary (telegram-blue derivative) = the ONE
// accent; secondary (green) = done/success RESULT only, tertiary (amber)
// = running/warning RESULT only — never decoration (design.md v7 §3).
// Every pair below was contrast-checked at 4.5:1+ for the text it carries
// (see docs/token-map.md for the ratio table and the old-token mapping).
// #0088CC itself fails AA on paper (3.49:1), so the accent role uses
// accessible derivatives: light #006FA8 (4.90:1 on paper), dark #5EB1E8
// (6.91:1 on dark surface); #0088CC stays the decorative hue they derive from.

private val LightPrimary = Color(0xFF006FA8)
private val DarkPrimary = Color(0xFF5EB1E8)

val HermesLightScheme = androidx.compose.material3.lightColorScheme(
    primary = LightPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6EBF7),
    onPrimaryContainer = Color(0xFF004A6B),
    secondary = Color(0xFF2E7D32),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDFF2E1),
    onSecondaryContainer = Color(0xFF123B1E),
    tertiary = Color(0xFF8A5A00),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE8C2),
    onTertiaryContainer = Color(0xFF4A2F00),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF4F6F9),
    onBackground = Color(0xFF14181D),
    surface = Color(0xFFFFFFFF),
surfaceContainerLowest = Color(0xFFFFFFFF),
surfaceContainerLow = Color(0xFFF0F3F7),
surfaceContainer = Color(0xFFE9EEF3),
surfaceContainerHigh = Color(0xFFE2E8F0),
surfaceContainerHighest = Color(0xFFD7DFE9),
    onSurface = Color(0xFF14181D),
    surfaceVariant = Color(0xFFE3E8EF),
    onSurfaceVariant = Color(0xFF55606D),
    outline = Color(0xFF7A8594),
    outlineVariant = Color(0xFFC4CDD8)
)

val HermesDarkScheme = androidx.compose.material3.darkColorScheme(
    primary = DarkPrimary,
    onPrimary = Color(0xFF06293D),
    primaryContainer = Color(0xFF0B3D5C),
    onPrimaryContainer = Color(0xFFD6EBF7),
    secondary = Color(0xFF81C784),
    onSecondary = Color(0xFF0D2818),
    secondaryContainer = Color(0xFF1F4D2E),
    onSecondaryContainer = Color(0xFFC8E6C9),
    tertiary = Color(0xFFF2B544),
    onTertiary = Color(0xFF121212),
    tertiaryContainer = Color(0xFF5C3D00),
    onTertiaryContainer = Color(0xFFFFE8C2),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0E1116),
    onBackground = Color(0xFFE6EAF0),
    surface = Color(0xFF151A21),
surfaceContainerLowest = Color(0xFF0A0D11),
surfaceContainerLow = Color(0xFF12171E),
surfaceContainer = Color(0xFF171E27),
surfaceContainerHigh = Color(0xFF1F2833),
surfaceContainerHighest = Color(0xFF2A3441),
    onSurface = Color(0xFFE6EAF0),
    surfaceVariant = Color(0xFF242C36),
    onSurfaceVariant = Color(0xFFA9B3C0),
    outline = Color(0xFF7E8896),
    outlineVariant = Color(0xFF2E3742)
)

// Brand artwork only (logo gradient) — not an app UI role, see token-map.
val HermesGreen = Color(0xFF7ED957)
val HermesViolet = Color(0xFF8B5CF6)

// Code-block backgrounds sit outside the scheme (dark editor surface in
// both modes is the norm); roles live in ui/components/CodeBlock.
val CodeBgDark = Color(0xFF1E1E1E)
val CodeBgLight = Color(0xFFF4F4F3)
