# Proposal

## Why

The tokens landed but the system did not: two primaries coexist (Telegram blue `0xFF0088CC` vs indigo `HermesPrimary 0xFF6366F1`) plus voice-neon, table, session-status and bubble palettes, and screens still bypass `MaterialTheme.colorScheme` with raw colors throughout, so any recolor just cements two call sites per change. Chat, Home, and Settings overload chrome and duplicate state (connection shown twice with different words, token use in two places, errors auto-dismissing), while "faster to scan/send" has never been measured — no baseline, no device check. This change finishes the visual system before restyling, gives every state one home and one wording, and requires on-device proof before anything is called done.

## What Changes

- **BREAKING** Adopt a single accent and scheme-only theming: screens read `MaterialTheme.colorScheme/typography/shapes` only; no new direct `Hermes*` color refs or raw dp/duration literals in touched files. Migrate per screen; delete each legacy `Color.kt` val when its last consumer moves. Ship the missing `token-map.md` (or delete its references) as the canonical token table with foreground/background contrast pairs. Remove the `LocalDarkTheme` second truth (provided in `MainActivity` vs the theme parameter, re-provided in Settings without re-wrapping `MaterialTheme`).
- **BREAKING** Single status language: a plain-language state inventory (thinking / streaming / tool running / queued / approval needed / model / disconnected / context low / error) with one home, one wording, and one visual treatment per state. Model name stays stable in the header (no priority that hides it while streaming), token use appears in exactly one place, connection is shown only when it isn't healthy (keep the 400ms debounce, drop the permanent bar), and errors needing action persist with a fixing action instead of auto-dismissing in 4–6s.
- **BREAKING** Honest information architecture: every destination gets one labelled entry point from a declarative destination table, replacing the bespoke 280dp drawer with its 250ms `MenuActionGate` tap hack (M3 component or a documented exception) and the global `ChatNav`/`VoiceNav` one-shot objects. Sessions keep one entry point and one row implementation with one delete risk model (confirm vs immediate+Undo reconciled) and a scannable preview (content, not a message count). Settings' single 1,246-line scroll becomes navigable sections with no duplicated Connection/Account status or primary actions. Decide Chat-as-start-destination explicitly (`Navigation.kt:81` bottom nav is Home/Chat/Settings; Voice/Sessions/Kanban/Terminal hide in the drawer).
- Every hidden gesture (swipe, double-tap, long-press wake) gets a visible equivalent; replace Telegram read-ticks with agent-meaningful states.
- Split state out of god files before restyling that screen: `ChatScreen.kt` (~2,800 lines), `HomeScreen.kt` (1,090 lines), `SettingsScreen.kt` fuse ViewModel, polling, QR/trust logic, and UI. Consolidate the three polling loops (5s in Home and Chat, 10s in Settings) into one shared status flow from the repository layer.
- Define the measurable bar before visual work (taps-to-send, time-to-first-token, streaming frame time, APK size) and require light/dark screenshots or a real device check at small width, large font, IME open, offline, and streaming for each state. Delete `material3-window-size-class` if unused as proof the no-new-dependency rule has teeth.
- Accessibility fixes that are token-independent: 48dp minimum targets (from systemic 18dp ⋮, 24dp Stop, 32dp overflow, 40dp composer buttons), AA contrast for small text (unused `HermesPrimaryDarkAA`; white-at-alpha timestamps on pale `UserBubbleLight` likely near-invisible), reduced-motion gating on infinite waveform/thinking animations, and non-color-only treatments for action-needed states.

## Capabilities

### New Capabilities
- `visual-system`: single-accent scheme-only theming, token table with contrast pairs, per-screen migration and legacy-val deletion, dark-theme single truth, spacing/shape/motion tokens with a documented motion budget.
- `chat-status-language`: plain-language state inventory with one home, wording, and treatment per state; stable model identity; single token-use location; connection shown only when unhealthy; errors that need action persist with a fixing action.
- `information-architecture`: declarative destination table with one labelled entry point per destination; drawer/gate and one-shot nav-object replacement; sessions single-entry/row/delete-model; settings section navigation without duplicated status/actions; explicit start destination.
- `gesture-and-state-accessibility`: visible equivalents for hidden gestures; agent-meaningful message states replacing read-ticks; 48dp targets, AA small-text contrast, reduced-motion gating, non-color-only action states.
- `verification-baseline`: pre-work baseline metrics (taps-to-send, time-to-first-token, frame time, APK size) and the per-state device check matrix (light/dark, small width, large font, IME open, offline, streaming) required before done.

### Modified Capabilities

(None — `openspec list --specs` is empty; all capabilities above are new.)

## Impact

- Affected code: `ui/theme/` (`Color.kt`, `Theme.kt`, `Type.kt`); screens in `ui/screens/` (`chat/`, `home/`, `settings/`, `sessions/`, `voice/`, `kanban/`, `terminal/`); navigation (`Navigation.kt` bottom nav + drawer); `ChatScreen.kt`, `HomeScreen.kt`, `SettingsScreen.kt` state/ViewModel splits; repository-layer polling consolidation.
- APIs: no network API change; internal navigation surface changes (drawer/gate/one-shot objects replaced).
- Dependencies: no new dependencies (any addition must delete more code than it adds); `material3-window-size-class` deletion candidate.
- Tooling: baseline measurement and screenshot/device checks become a required done-bar; `assembleDebug` alone no longer proves done.
- Author decisions (tasks gate): messenger frame; Chat as start destination; single indigo accent (`HermesPrimary`); keep watermark, voice-neon orb/palette, and glass pills, each tied to a state (132dp spacer coupling removed); measurable bar = taps-to-send + time-to-first-token.

