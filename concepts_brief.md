# Concepts brief — Hermes mobile UI/UX revamp (lightweight, modern AI app)

Mode: brainstorm synthesis. Grounded in the current tree (uncommitted token edits in
`Color.kt`/`Theme.kt`/`Type.kt`; screens in `ui/`). No spec drafted yet.

## Anchored hypothesis, as challenged

Keep Compose/Kotlin, clarify the visual system, simplify chat/home/settings, cut heavy
chrome before adding features; success = faster to scan/send, clearer states, no new
dependencies unless they delete more code than they add.

Every lens attacked the hypothesis the same way: **the tokens landed, the system did not.**
`Color.kt` itself says shared vals "remain legacy until screens adopt scheme colours
per-stage," `token-map.md` is cited in comments but does not exist, and screens still
bypass `MaterialTheme.colorScheme` with raw colours/dp throughout. The bottleneck the
reviewers found is structural — duplicated state, overloaded surfaces, hidden
destinations — not chromatic.

## Convergence (all or most lenses)

1. **There is no single visual system yet.** Two primaries coexist (Telegram blue
   `0xFF0088CC` vs indigo `HermesPrimary 0xFF6366F1`), plus voice-neon, table,
   session-status and bubble palettes. `Theme.kt` hardcodes raw `Color(0x…)` per scheme.
   Screens read `HermesPrimary`/`Color.White`/`LightFgMuted`/`SuccessGreen` directly
   (`InputBar.kt:262,279`, `HomeScreen.kt`, `MessageBubble.kt:119-123`) instead of
   `colorScheme`. Two dark-mode truths exist: `LocalDarkTheme` provided in
   `MainActivity` vs the theme parameter (and re-provided in Settings without
   re-wrapping `MaterialTheme`).
2. **"Faster to scan/send" is unmeasured.** No baseline (taps-to-send, time-to-first-token,
   frame time, APK size), no screenshot/golden tests, no device check. `assembleDebug`
   proves compilation only — contrast, IME anchoring, header truncation at 360dp,
   large-font layout and TalkBack labels are all unverified.
3. **State is duplicated and fragmented.** Connection renders twice with different words
   (Home dot row vs the debounced 400ms `ConnectionStatusBar`, which is hard-coded
   `visible = true` and permanently taxes the chat surface saying "Connected"). Token
   use shows twice (chat header line and above-composer meter, different wording).
   Streaming/model/tool/approval/error/queue live in ~15 parallel `StateFlow`s and at
   least six visual places, with errors auto-dismissing in 4–6s. The chat header's
   subtitle priority (streaming > provider > model) makes the model disappear exactly
   when it matters.
4. **Chrome is structural, not thematic.** Chat header: logo, title, two-line meta,
   Swarm icon, Sessions, Search, New Chat. Composer: up to six 40dp controls, a hidden
   long-press wake gesture (7dp dot affordance), queue visibility living in bubbles not
   the composer. A stack of conditional bars (search, selection, reply, edit, meter,
   approval, notices) shrinks the transcript and pulses the layout. The always-on
   240dp `HermesWatermark` forces a magic 132dp spacer in `EmptyChatState`.
5. **Information architecture works against the goal.** Bottom nav is Home/Chat/Settings
   (`Navigation.kt:81`) while Voice/Sessions/Kanban/Terminal hide behind a bespoke
   280dp drawer with a 250ms `MenuActionGate` tap hack. Sessions have three entry
   points, two row implementations, and two different delete risk models (confirm vs
   immediate + Undo); the row "preview" is a message *count*, not content, so the list
   cannot be scanned. Settings is one 1,246-line scroll through ~12 sections with
   duplicated Connection/Account status and duplicated primary actions.
6. **God files block safe change.** `ChatScreen.kt` (~2,800 lines) and `HomeScreen.kt`
   (1,090 lines) fuse ViewModel, polling (duplicated 5s loops in Home, Chat, and a 10s
   loop in Settings), QR/trust logic and UI in one file. Any visual pass churns
   behaviour code in the same diff.
7. **Accessibility debt is token-independent.** Sub-48dp targets are systemic (18dp ⋮,
   24dp Stop, 32dp overflow, 40dp composer buttons); indigo-500 small text sits near
   4.0:1 (light) / 3.6:1 (dark) despite an unused `HermesPrimaryDarkAA`; white-at-alpha
   timestamps on pale `UserBubbleLight` are likely near-invisible; no reduced-motion
   gating on infinite waveform/thinking animations; colour-only status bands with 11sp
   captions for states that need action.

## Divergence

- **Start destination:** zoom-out proposes making Chat the start destination (few lines
  in `Navigation.kt`) — the cheapest real "faster to send" win. Codebase-details and
  comprehension counter that Telegram-familiar Home/chat patterns are learned behaviour;
  removing them retrains users. Unresolved: is this a messenger or an agent console?
- **Delete vs migrate palettes:** zoom-out/inventive say delete legacy vals and the
  watermark/drawer outright (`MaterialTheme.colorScheme` + M3 drawer/chips already
  exist). Structural warns a big-bang delete breaks bypassing screens invisibly
  (compile-green, visually wrong) — migrate per screen, delete each legacy val when its
  last consumer moves.
- **Status persistence:** readiness notes persistent "Connected" reassures after
  Tailscale drops; inventive/comprehension want a single prioritised status slot
  (action-needed > error > streaming > connection) that only shows when it matters.
- **Motion:** inventive-catalyst wants an "intermediary" status arbiter and an adaptive
  composer; structural/comprehension are more conservative — a documented motion
  budget and visible equivalents for every hidden gesture, before adaptive layouts
  (which risk muscle-memory and boundary flicker).
- **Voice/wake chrome:** watermark, glass pills and the neon FRIDAY palette are brand
  identity to some lenses, pure cost to others. Nobody defended keeping the 132dp
  spacer coupling.

## Recommendation — do these, in order

### 1. Finish the system before restyling (per-screen migration, one truth)

One accent, `MaterialTheme.colorScheme/typography/shapes` only; ship the missing
`token-map.md` (or delete its references) as the canonical token table with
foreground/background contrast pairs. Migrate screen-by-screen; delete each legacy
`Color.kt` val when its last consumer moves; no new direct `Hermes*` refs or raw
dp/duration literals in touched files; remove the `LocalDarkTheme` second truth.
Split ViewModel/state out of `ChatScreen`/`HomeScreen`/`SettingsScreen` files before
restyling that screen, and consolidate the three polling loops into one shared status
flow from the repository layer.

*Trade-off:* upfront cost and slower one-off tweaks, but it's the only path that stops
re-drift within a release or two. Skipping it just renames the bloat — token edits on a
dual system cement two call sites for every future colour change.

### 2. One status language + honest IA, proven on device

Define a plain-language state inventory (thinking / streaming / tool running / queued /
approval needed / model / disconnected / context low / error) with one home, one
wording and one visual treatment per state: model name stable in the header, token use
in exactly one place, connection shown only when it isn't healthy (keep the 400ms
debounce, drop the permanent bar), errors needing action persist with a fixing action
instead of auto-dismissing. Give every destination one labelled entry point via a
declarative destination table (replace the MenuActionGate drawer with an M3 component
or document it as an explicit exception; drop the global `ChatNav`/`VoiceNav` one-shot
objects). Decide Chat-as-start-destination explicitly. Every hidden gesture (swipe,
double-tap, long-press wake) gets a visible equivalent; replace Telegram read-ticks
with agent-meaningful states.

Then prove it: define the baseline before visual work (taps-to-send, time-to-first-token,
streaming frame time, APK size) and require light/dark screenshots or a real device
check at small width, large font, IME open, offline and streaming for each state.
`material3-window-size-class` is declared but apparently unused — deleting it is a cheap
proof the "no dependency that doesn't delete code" rule has teeth.

*Trade-off:* hiding Swarm/status chrome costs power users one-tap setup and offline
reassurance; persistent-error rules need care so transient notices don't linger. The
alternative — declaring victory after token recolours — was rejected by all seven lenses:
chat would still carry the same bars, gestures, modes and competing status channels,
just in new colours.

## Open questions for the human

1. Messenger (Telegram-familiar: bubbles, ticks, swipe gestures) or agent console
   (status-first, fewer destinations)? This decides the start destination and how much
   chrome to delete vs retrain.
2. Is Home retained at all, or demoted behind Chat? Who is the primary user — daily
   sender, or operator checking sessions/kanban/terminal?
3. One accent: indigo `HermesPrimary`, Telegram blue, or system dynamic colour (API 31+,
   built in, but kills the brand)?
4. Keep/cut list for decorative identity: watermark, voice-neon palette/orb, glass
   drawer pills — with the state each surviving element is tied to.
5. What is the measurable bar: which 2–3 tasks must get faster, and by what on-device
   check?
