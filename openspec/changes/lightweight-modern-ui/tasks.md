# Tasks

Decisions locked at the tasks gate: messenger frame, Chat-first start, indigo accent, keep watermark/voice-neon orb/glass pills (each tied to a state), bar = taps-to-send + time-to-first-token. No-new-bypass rule applies from Task 2.1 onward: any touched file reads scheme/tokens only.

## 1. Baseline and decisions record

- [ ] 1.1 Record the five gate decisions in `design.md`/`proposal.md` (already drafted) and confirm no spec wording assumes the rejected alternatives — verify `openspec validate lightweight-modern-ui --strict` passes and specs read consistently with messenger/Chat-first/indigo.
- [ ] 1.2 Capture the pre-change baseline on a named device/build: taps-to-send (cold launch → message sent) and time-to-first-token (send → first streamed token), 3 runs each, recorded in `docs/ui-baseline.md` — verify the file contains device, build, and all six numbers before any restyling starts.

## 2. Foundations

- [ ] 2.1 Ship `ui/theme/token-map.md`: canonical table of every token with light/dark values and measured foreground/background contrast pairs (small text ≥4.5:1) — verify every pair in the table meets AA and no `Color.kt` val is missing from it.
- [ ] 2.2 Remove `LocalDarkTheme` as a second truth; Settings theme override re-wraps `MaterialTheme` so all screens re-render together — verify on device that toggling appearance in Settings updates Chat, Home, and Settings in the same composition pass.
- [ ] 2.3 Replace the 5s/5s/10s polling loops with one shared status flow in the repository layer; Home, Chat, Settings collect it — verify on device that connection/session state is identical across the three screens with no per-screen loop remaining (grep shows one polling site).
- [ ] 2.4 Introduce the declarative destination table (id/label/icon/route) driving bottom bar + drawer affordance, swap in the M3 navigation component (glass-pill visual treatment retained), delete the 250ms `MenuActionGate` and `ChatNav`/`VoiceNav` globals in favour of nav arguments/results, and set Chat as the deterministic cold-launch start — verify on device: cold launch lands on Chat with no redirect flash, and Home/Voice/Sessions/Kanban/Terminal each open in ≤1 labelled tap.
- [ ] 2.5 Remove `material3-window-size-class` if unused (grep-verified), proving the no-new-dependency rule — verify `./gradlew assembleDebug` succeeds and no source references the artifact.

## 3. Settings migration

- [ ] 3.1 Extract Settings state/polling/QR-trust logic out of the 1,246-line `SettingsScreen.kt` into ViewModel/repository — verify `./gradlew assembleDebug` succeeds and Settings behavior is unchanged on device.
- [ ] 3.2 Convert the single scroll to section navigation and delete duplicated Connection/Account status and primary actions (single status home from Task 2.3) — verify on device: each section reachable by label, status shown once, screenshots at small width + large font recorded.

## 4. Sessions migration

- [ ] 4.1 Unify Sessions to one entry point and one row implementation; row preview shows the latest message snippet (not a count); reconcile confirm vs immediate+Undo into one delete model — verify on device: one entry, snippet preview visible, delete behaves identically from every surface, and Undo/confirm path works.

## 5. Home migration

- [ ] 5.1 Split state/ViewModel out of the 1,090-line `HomeScreen.kt` before restyling — verify `./gradlew assembleDebug` succeeds and Home behavior is unchanged on device.
- [ ] 5.2 Migrate Home to scheme-only theming (Task 2.1 tokens), delete its legacy `Color.kt` consumers, and remove the 132dp voice/wake spacer coupling — verify on device in light/dark: no raw `Hermes*`/dp literals remain in Home files (grep), layout holds with IME open.

## 6. Chat migration

- [ ] 6.1 Split state/ViewModel/polling out of the ~2,800-line `ChatScreen.kt` before restyling — verify `./gradlew assembleDebug` succeeds and streaming send/receive is unchanged on device.
- [ ] 6.2 Migrate Chat to scheme-only theming; delete each legacy `Color.kt` val at its last consumer; no new bypass introduced — verify grep-clean for raw color refs in chat files and light/dark screenshots recorded.
- [ ] 6.3 Apply the status language: one prioritised status slot (action-needed > error > approval > streaming > connection), model name stable in header during streaming, token use in exactly one place, connection shown only when unhealthy (400ms debounce kept), action-needed errors persist with their fixing action — verify on device in streaming and offline states: model name never displaced, no stacked bars, error persists until acted on.
- [ ] 6.4 Replace Telegram read-ticks with agent states (queued/sent/running/done/failed) with retry on failure, and give every swipe/double-tap/long-press action a visible equivalent — verify on device: each gesture action also reachable via a visible control, failed message shows retry.
- [ ] 6.5 Accessibility pass on Chat: 48dp minimum targets (fix 18dp ⋮, 24dp Stop, 32dp overflow, 40dp composer), AA small-text contrast (adopt or delete `HermesPrimaryDarkAA`; fix timestamps on pale `UserBubbleLight`), reduced-motion gating for waveform/thinking/orb animations, non-color-only action-needed treatment — verify on device at large font with reduced motion on: targets measurably ≥48dp, timestamps legible, animations static.

## 7. Voice, Kanban, Terminal migrations

- [ ] 7.1 Migrate Voice/Kanban/Terminal to scheme-only theming with the same token/status rules; keep the watermark tied to the empty-chat state and the voice-neon orb/palette tied to the listening state (documented in `token-map.md`) — verify each screen compiles grep-clean and shows correct light/dark screenshots with its chrome state present only in its tied state.
- [ ] 7.2 Delete any remaining legacy `Color.kt` vals whose last consumer moved in Tasks 3–7 and confirm `token-map.md` matches the final palette — verify grep shows no unreferenced legacy vals and `assembleDebug` succeeds.

## 8. Final verification

- [ ] 8.1 Device matrix for every migrated screen/state: light/dark, small width, large font, IME open, offline, streaming (waiver recorded per missing cell) — verify evidence (screenshots/notes) filed under `docs/ui-baseline.md` companion notes for every cell.
- [ ] 8.2 Re-measure taps-to-send and time-to-first-token on the same device/build class as Task 1.2 and compare against baseline — verify both metrics recorded, neither regressed, and taps-to-send improved by the Chat-first start; record the deltas in `docs/ui-baseline.md`.

## Workflow follow-up

- Archive the change after the project's review requirements are satisfied.
- Verify the archived result.
