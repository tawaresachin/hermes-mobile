# Spec Delta

## Purpose

One accent and one token system for the whole app, so a color or spacing change has exactly one place to change and every screen renders from the same scheme in light and dark.

## ADDED Requirements

### Requirement: Single accent from the color scheme
Every screen SHALL obtain its colors from the active color scheme's accent and surface roles, and SHALL NOT declare a second primary or read legacy color values directly.

#### Scenario: Accent renders identically across screens
- **WHEN** any screen (Home, Chat, Sessions, Settings, Voice) requests its primary action color
- **THEN** it receives the scheme's single accent color, identical in value on every screen

#### Scenario: Dark mode uses the scheme pair, not a second palette
- **WHEN** the app is in dark mode and a screen needs a container or on-accent color
- **THEN** it uses the dark scheme's corresponding roles, with no screen-specific dark palette branch

### Requirement: Canonical token table with contrast pairs
The app SHALL ship a canonical token table documenting every token's light and dark value and its intended foreground/background pairings with measured contrast ratios, and code comments SHALL NOT reference a token document that does not exist.

#### Scenario: Token lookup is unambiguous
- **WHEN** a developer needs a color, spacing, shape, or motion value for a touched file
- **THEN** the token table gives exactly one token for that intent, with its light/dark values and contrast pair

#### Scenario: Small accent text meets contrast
- **WHEN** accent-colored text at label size renders on the light or dark surface
- **THEN** its measured contrast ratio is at least 4.5:1, verified on device (see verification-baseline)

### Requirement: Per-screen migration, legacy values deleted last-consumer-first
Screens SHALL migrate to scheme tokens one screen at a time, and each legacy color value SHALL be deleted only when its last consumer has moved, so the app never compiles green while rendering wrong.

#### Scenario: A migrated screen has no legacy references
- **WHEN** a screen's migration completes
- **THEN** that screen contains no direct legacy color references and no hard-coded color, spacing, or duration literals

#### Scenario: Legacy value removed only at zero consumers
- **WHEN** the last consumer of a legacy color value migrates
- **THEN** the value is deleted in the same change, and the build passes

### Requirement: One dark-theme truth
The app SHALL have exactly one source of truth for whether dark theme is active, driving both the composed color scheme and any reported dark-mode state.

#### Scenario: Settings override re-themes the whole app
- **WHEN** the user toggles dark theme in Settings
- **THEN** every screen, including the settings screen itself, re-renders in the new scheme with no stale-mode surfaces

#### Scenario: System theme change propagates once
- **WHEN** the OS theme flips while the app is running
- **THEN** the app re-renders from the single truth with no screen keeping the previous scheme
