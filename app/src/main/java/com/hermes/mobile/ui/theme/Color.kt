package com.hermes.mobile.ui.theme

import androidx.compose.ui.graphics.Color

// ═══════════════════════════════════════════════════════════
// Telegram-inspired color palette
// Reference: Telegram Android design tokens
// ═══════════════════════════════════════════════════════════

// ── Brand accent — Telegram Blue ──
val TelegramBlue        = Color(0xFF0088CC)
val TelegramBlueLight   = Color(0xFF33A0D6)
val TelegramBlueDark    = Color(0xFF2AABEE)

// ── Dark theme (Telegram navy) ──
val DarkBg = Color(0xFF171512)
val DarkSurface = Color(0xFF23201C) // cards
val DarkSurface2 = Color(0xFF2E2A25) // elevated / variant
val DarkBorder = Color(0xFF3D3831)
val DarkFg = Color(0xFFF5F1EA) // primary text
val DarkFgMuted = Color(0xFFA49E94) // secondary

// ── Light theme (Telegram white) ──
val LightBg = Color(0xFFF6F2EC)
val LightSurface = Color(0xFFFFFDF9)
val LightSurface2 = Color(0xFFEFE9DF) // variant
val LightBorder = Color(0xFFE7E1D8)
val LightFg = Color(0xFF191817)
val LightFgMuted = Color(0xFF6B665F)

// Scheme status AA pairs + accent pairings (see token-map.md; shared semantic
// vals below remain legacy until screens adopt scheme colours per-stage).
val ErrorLight = Color(0xFFB3261E)
val ErrorDark = Color(0xFFF2B8B5)
val OnAccentWhite = Color(0xFFFFFFFF)
val AccentContainerLight = Color(0xFFE8F3FA)

// ── Semantic ──
val TelegramRed        = Color(0xFFE53935)
val TelegramGreen      = Color(0xFF43A047)
val TelegramAmber      = Color(0xFFFB8C00)

// ── Extended semantic (new) ──
val ReadReceiptBlue    = Color(0xFF4FC3F7)  // read receipt double-check
val ApprovalWarning    = Color(0xFFE5A100)  // approval card border

// ── Semantic aliases (moved up for forward references) ──
val ErrorRed      = TelegramRed
val SuccessGreen  = TelegramGreen
val WarningAmber  = TelegramAmber

// ── Table tokens ──
val TableBgLight       = Color(0xFFEEF2F7)
val TableBgDark        = Color(0xFF2B3A4A)
val TableHeaderBgLight = Color(0xFFDCE4ED)
val TableHeaderBgDark  = Color(0xFF1E2D3D)
val TableTextHeaderLight = Color(0xFF1A1A1A)
val TableTextHeaderDark  = Color.White
val TableTextBodyLight   = Color(0xFF425262)
val TableTextBodyDark    = Color(0xFFB0BEC5)
val TableDividerLight    = Color(0xFFC4CDD4)
val TableDividerDark     = Color(0xFF3D4F60)

// ── Session status badges ──
val StatusWorking      = Color(0xFFB44DFF)  // purple
val StatusDone         = Color(0xFF34A853)  // green
val StatusError        = ErrorRed
val StatusNeedsInput   = WarningAmber

// ── Chat bubbles ──
val UserBubbleLight    = Color(0xFFE1FFC7)   // classic Telegram green
val UserBubbleDark     = Color(0xFF2B5278)   // dark blue on dark
val OtherBubbleLight   = Color(0xFFFFFFFF)   // white
val OtherBubbleDark    = Color(0xFF1E2B39)   // dark navy

// ── Telegram chat background ──
val ChatBackgroundLight = Color(0xFFEFF2F5)  // Telegram light chat gray
val ChatBackgroundDark  = Color(0xFF0E1621)  // Telegram dark chat navy
val InputBarLight       = Color(0xFFFFFFFF)  // Telegram input: white field
val InputBarDark        = Color(0xFF17212B)  // Telegram dark input field

// ── Code blocks ──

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
