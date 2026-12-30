# Design

## Context

See `proposal.md` (Why) and the five delta specs under `specs/` (What). Ground facts this design builds on, all verified in the current code: two primaries coexist (`0xFF0088CC` Telegram blue vs `HermesPrimary 0xFF6366F1`, plus voice-neon FRIDAY, table, session-status, and bubble palettes) and screens bypass `MaterialTheme.colorScheme` with raw colors; `LocalDarkTheme` is a second truth (provided in `MainActivity` alongside the theme parameter, re-provided in Settings without re-wrapping `MaterialTheme`); `ChatScreen.kt` (~2,800 lines), `HomeScreen.kt` (1,090 lines), and `SettingsScreen.kt` (1,246-line single scroll) fuse ViewModel, polling (5s Home, 5s Chat, 10s Settings), QR/trust logic, and UI; `Navigation.kt:81` bottom nav is Home/Chat/Settings with Voice/Sessions/Kanban/Terminal hidden in a bespoke 280dp drawer behind a 250ms `MenuActionGate` and global `ChatNav`/`VoiceNav` one-shot objects; systemic sub-48dp targets (18dp ⋮, 24dp Stop, 32dp overflow, 40dp composer); `HermesPrimaryDarkAA` exists but is unused; a 132dp spacer couples voice/wake chrome to layout. The `token-map.md` referenced in code comments does not exist. `openspec list --specs` is empty — every capability here is new.

## Goals / Non-Goals

**Goals:**
- Finish the visual system per screen with scheme-only theming, so future recolors touch the scheme once, and delete each legacy value at its last consumer.
- Make the how-to-use states legible in one pass: one status home/wording per state, one labelled entry per destination, visible equivalents for hidden gestures.
- Split state out of the three god files before restyling them, and fold the three polling loops into one shared status flow in the repository layer.
- Prove "lighter/faster" against a recorded baseline and a per-state device matrix, not a compile.

**Non-Goals:**
- No network API, protocol, or data-model change; no server work.
- No new dependencies (any addition must delete as much as it adds; `material3-window-size-class` is a deletion candidate).
- No feature work (new screens, new agent capabilities) — this change makes existing surfaces legible and measurable.
- No big-bang rewrite: migration is per screen, reversible screen by screen.

## Decisions

### D1. Scheme-only theming, one accent, migrate per screen — never big-bang
Screens read `MaterialTheme.colorScheme` / typography / shapes only. Migrate one screen at a time; delete each legacy `Color.kt` val when its last consumer moves; ship `token-map.md` (or delete its references) as the canonical table with light/dark values and measured foreground/background contrast pairs. The accent value itself is an open question (below); the mechanism is not.
- *Alternative rejected — recolor-only pass on the dual system:* cements two call sites per future color change and leaves chat with the same bars, gestures, modes, and competing status channels in new colors.
- *Alternative rejected — big-bang palette delete:* breaks bypassing screens invisibly (compile-green, visually wrong).

### D2. One dark-theme truth
Remove `LocalDarkTheme` as a second source; the Settings override re-wraps the theme (or the single provided value drives `MaterialTheme` composition), so the settings screen and every other screen re-render together.
- *Alternative rejected — keep both, document divergence:* the divergence is the bug; a documented second truth is still a second truth.

### D3. One status slot, prioritised, with a plain-language inventory
One slot renders the highest-priority active state — action-needed > error > approval > streaming/activity > connection — with lower states folded in, not stacked. Model name is stable in the header (never displaced by provider/streaming text), token use lives in exactly one place, connection keeps its 400ms debounce but shows only when unhealthy (drop the permanent bar we saw in the walkthrough), and errors needing action persist with their fixing action instead of auto-dismissing in 4–6s.
- *Alternative considered — persistent "Connected" reassurance:* rejected as default; healthy-state chrome taxes every glance. If the author wants the reassurance, it goes in Home/Settings status, not the chat surface.
- *Alternative considered — permanently stacked meters/bars:* rejected; stacking shrinks the transcript and forces the user to reconcile 3–4 channels.

### D4. Declarative destination table; standard navigation component; no tap gates or one-shot objects
One destination table (id, label, icon, route) drives the bottom bar and any drawer affordance; every destination (incl. Voice, Sessions, Kanban, Terminal) gets a labelled entry. Replace the bespoke 280dp drawer + 250ms `MenuActionGate` with the M3 navigation component (or a documented exception with rationale recorded here), and replace `ChatNav`/`VoiceNav` globals with navigation arguments/results. Start destination is decided explicitly (open question) and kept deterministic on cold launch.
- *Alternative rejected — keep drawer, add labels inside it:* preserves the tap-gate hack and two navigation idioms; labels without a single table still diverge.

### D5. Sessions: one entry, one row, one delete model; Settings: sections
Sessions keep a single entry point and a single row implementation; the row preview shows the latest message snippet, not a count; the confirm-vs-immediate+Undo models are reconciled into one. Settings becomes section navigation (no 1,246-line scroll, no duplicated Connection/Account status or primary actions).
- *Alternative rejected — keep both delete models, document them:* two risk models for the same destructive action is a data-loss footgun, not a preference.

### D6. Split state before restyling god files; one shared polling flow
For `ChatScreen.kt`, `HomeScreen.kt`, `SettingsScreen.kt`: extract ViewModel/state and non-UI logic (QR/trust, polling) into repository/state layers first, in the same screen's migration step, then restyle. Replace the 5s/5s/10s loops with one shared status flow from the repository layer; screens collect it.
- *Alternative rejected — restyle in place, split later:* visual diffs churn behavior code in 1,090–2,800-line files; defects become unattributable.

### D7. Hidden gestures get visible equivalents; agent-meaningful message states
Swipe/double-tap/long-press actions each gain a visible affordance; no action is gesture-only. Telegram read-ticks are replaced by queued/sent/running/done/failed states with retry on failure.
- *Alternative considered — adaptive composer/intermediary arbiter:* rejected for now; it risks muscle-memory breakage and boundary flicker for a smaller gain than visible equivalents + one status slot. Revisit only with baseline evidence.

### D8. Accessibility floor is token-independent and lands with each screen
48dp minimum targets, AA (≥4.5:1) for small text on its actual background (adopt or delete the unused `HermesPrimaryDarkAA`; fix white-at-alpha timestamps on pale `UserBubbleLight`), reduced-motion gating for infinite waveform/thinking/orb animations, and text+icon (never color-only) treatment for action-needed states. Each migrated screen carries its fixes; the device matrix verifies them.

### D9. Baseline first, device matrix as the done bar
Record the decided bar (taps-to-send, time-to-first-token, streaming frame time, APK size) on a named device/build before the first restyle. A state is done only with light/dark, small-width, large-font, IME-open, offline, and streaming evidence (or a recorded waiver per cell). `assembleDebug` passing is necessary, never sufficient.

## Risks / Trade-offs

- [Upfront cost; one-off tweaks get slower while two systems coexist] → Accept: per-screen migration bounds the coexistence window; D1's no-new-bypass rule (enforced in review) stops it growing.
- [Power users lose one-tap Swarm/status setup cadence] → Mitigate: labelled entries keep every destination one tap from the table; record any removed shortcut in the migration notes with its replacement path.
- [Persistent-error rule lingers if transient notices are misclassified as action-needed] → Mitigate: classify in the inventory (D3) before implementing persistence; transient notices still auto-dismiss.
- [Visual diffs churn behavior code in god files] → Mitigate: D6 split-before-restyling per screen; device matrix per state catches regressions.
- [Watermark / voice-neon palette+orb / glass drawer pills may be brand identity, not cost] → Mitigate: keep/cut is an explicit open question tied to a state each survivor must carry; nothing survives on nostalgia alone.
- [Start-destination change retrains Telegram-familiar users] → Mitigate: decided explicitly (open question), deterministic cold launch, no redirect flash; Chat-first is the cheapest "faster to send" win if chosen.

## Migration Plan

1. Record the baseline (D9) and decide the open questions below — before the first screen migration.
2. Land foundations that unblock screens: `token-map.md`, single dark-theme truth (D2), shared polling flow (D6), destination table + navigation component swap (D4). Each is its own step; screens migrate onto them.
3. Migrate screen by screen (suggested order: Settings → Sessions → Home → Chat → Voice/Kanban/Terminal), each step = state split (D6) + scheme-only migration (D1) + status/gesture/a11y fixes (D3, D7, D8) + device matrix (D9). Delete each legacy color value at its last consumer; remove `material3-window-size-class` if unused.
4. Rollback: per screen — revert that screen's step; foundations (token table, polling flow, destination table) are additive until their consumers land, so a single screen revert does not strand the app. No data migration exists to roll back.

## Open Questions

Resolved by the author at the tasks gate (2026-12-27):
- **Frame: messenger** (Telegram-familiar, minimal chrome, status only when needed) — D3/D4 emphasis confirmed: action-needed-only slot, unhealthy-only connection bar.
- **Start destination: Chat first** — deterministic cold launch into Chat; Home remains in the destination table.
- **Accent: indigo** `HermesPrimary 0xFF6366F1` as the single scheme primary.
- **Keep/cut: keep all three** — watermark (tied to empty-chat state), voice-neon orb/palette (tied to voice-listening state), glass drawer pills (visual treatment retained on the navigation component). The 132dp spacer coupling is still removed — chrome survives, layout coupling does not.
- **Measurable bar: taps-to-send + time-to-first-token**, baselined before restyling (D9), verified on device at the end.
