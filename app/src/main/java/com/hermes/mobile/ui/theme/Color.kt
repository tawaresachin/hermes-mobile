package com.hermes.mobile.ui.theme

import androidx.compose.ui.graphics.Color

// ═══════════════════════════════════════════════════════════
// Paper + ink palette (revamped screens spec)
// ═══════════════════════════════════════════════════════════

// ── Brand accent ──
val TelegramBlue        = Color(0xFF0088CC)
val TelegramBlueLight   = Color(0xFF33A0D6)
val TelegramBlueDark    = Color(0xFF2AABEE)

// ── Dark theme (warm navy) ──
val DarkBg = Color(0xFF171512)
val DarkSurface = Color(0xFF23201C) // cards
val DarkSurface2 = Color(0xFF2E2A25) // elevated / variant
val DarkBorder = Color(0xFF3D3831)
val DarkFg = Color(0xFFF5F1EA) // primary text
val DarkFgMuted = Color(0xFFA49E94) // secondary

// ── Light theme (paper) ──
val LightBg = Color(0xFFF6F2EC)
val LightSurface = Color(0xFFFFFDF9)
val LightSurface2 = Color(0xFFEFE9DF) // variant
val LightBorder = Color(0xFFE7E1D8)
val LightFg = Color(0xFF191817)
val LightFgMuted = Color(0xFF76706A)

// ── Semantic (text + shape always disambiguate; colour never alone) ──
val ErrorLight = Color(0xFFB3261E)
val ErrorDark = Color(0xFFF2B8B5)
val OnAccentWhite = Color(0xFFFFFFFF)
val AccentContainerLight = Color(0xFFE8F3FA)

val ErrorRed        = ErrorLight   // failure / destructive
val SuccessGreen    = Color(0xFF1E7D32) // success / connected / active
val WarningAmber    = Color(0xFF9A6700) // pinned / favourite (set-state)

// Legacy aliases
val TelegramRed   = ErrorRed
val TelegramGreen = SuccessGreen
val TelegramAmber = WarningAmber

// ── Extended semantic ──
val ReadReceiptBlue    = Color(0xFF4FC3F7)  // delivered ticks on own message
val ApprovalWarning    = Color(0xFFE5A100)  // approval card border

// ── Table tokens ──
val TableBgLight       = Color(0xFFF1EBDF)
val TableBgDark        = Color(0xFF2B3A4A)
val TableHeaderBgLight = Color(0xFFEFE9DF)
val TableHeaderBgDark  = Color(0xFF1E2D3D)
val TableTextHeaderLight = LightFg
val TableTextHeaderDark  = Color.White
val TableTextBodyLight   = LightFgMuted
val TableTextBodyDark    = Color(0xFFB0BEC5)
val TableDividerLight    = LightBorder
val TableDividerDark     = Color(0xFF3D4F60)

// ── Session status badges ──
val StatusWorking      = TelegramBlue
val StatusDone         = SuccessGreen
val StatusError        = ErrorRed
val StatusNeedsInput   = WarningAmber

// ── Chat bubbles (user = accent blue, assistant = warm card) ──
val UserBubbleLight    = TelegramBlue
val UserBubbleDark     = Color(0xFF2B5278)   // dark blue on dark
val OtherBubbleLight   = Color(0xFFF1EBDF)
val OtherBubbleDark    = Color(0xFF23201C)

// ── Chat background ──
val ChatBackgroundLight = LightBg
val ChatBackgroundDark  = DarkBg
val InputBarLight       = LightSurface
val InputBarDark        = DarkSurface

// ═══════════════════════════════════════════════════════════
// Voice sphere — FRIDAY/Siri neon palette
// (the conversation orb's palette in VoiceScreen)
// ═══════════════════════════════════════════════════════════
val VoiceNeonCyan      = Color(0xFF69E5E5)
val VoiceNeonBlue      = Color(0xFF3D8BFF)
val VoiceNeonViolet    = Color(0xFF8A3BFF)
val VoiceNeonMagenta   = Color(0xFFFF4DD2)
val VoiceNeonRed       = Color(0xFFFF4D4D)
val VoiceCoreWhite     = Color(0xFFF2F7FF)

// ════════════════════════════════════════════════════════════
// BACKWARD-COMPATIBLE ALIASES
// ════════════════════════════════════════════════════════════

// Brand
val HermesPrimary       = TelegramBlue
val HermesPrimaryLight  = TelegramBlueLight
val HermesPrimaryDark   = TelegramBlueDark
val HermesSecondary     = TelegramBlue
// Backward-compatible aliases
val HermesPrimaryDarkAA = Color(0xFF005FCC)  // AAA-safe for light mode
val HermesSecondaryDark = Color(0xFF1D4ED8)  // darker blue
val HermesAccent        = TelegramBlue
