# Hermes Mobile — Critical Review & Feature Requirements

**Date:** 2026-12-31  
**Scope:** `tawaresachin/hermes-mobile` v0.1.50 (31k LOC, Kotlin/Jetpack Compose, minSdk 26)  
**Reference:** Official [Hermes Mobile by Nous Research](https://hermesagent.com/mobile) (Android 9+, iOS 26+, Google Play + App Store, Hermes Cloud + self-hosted)

---

## Executive Summary

This is a **capable self-hosted companion app** for the Hermes Agent gateway. It delivers chat, voice, terminal, kanban, file handling, and server control over a local/Tailscale network — all without cloud dependencies. The architecture (single-Activity MVVM, Hilt, OkHttp/SSE, Room, Compose M3) is sound and the codebase is well-structured with evidence-backed QA remediation already applied (see `craft_anything_qa_audit_report.md` + `craft_anything_remediation_verification.md`).

**However, compared to the official Hermes Mobile, this app has significant gaps in:**
- **Distribution & onboarding** (no iOS, no cloud option, no Play Store/App Store presence)
- **Agent ecosystem** (no multi-agent, no group chat, no skill store, no routines UX)
- **Platform integration** (no push notifications, no biometric lock, no widgets/bubbles, no Android shortcuts)
- **Accessibility & localization** (zero string resources, minimal contentDescription)
- **Security hardening** (plaintext fallback on some ROMs, no cert pinning, no app-level lock)
- **Scalability** (unbounded in-memory lists, no pagination on capability/profile endpoints)

The app is **production-viable for power users** who self-host and accept the trade-offs, but **not a drop-in replacement** for the official app's breadth.

---

## 1. Feature Parity Matrix vs Official Hermes Mobile (Nous Research)

| Capability | Official (Nous) | This App | Gap | Priority |
|------------|-----------------|----------|-----|----------|
| **Platform** | Android 9+ (API 28), iOS 26+ | Android 8+ (minSdk 26) only | No iOS | P0 |
| **Distribution** | Google Play, App Store, hermesagent.com | GitHub Releases (APK sideload) | No store listing, no auto-update via store | P1 |
| **Cloud/Managed** | Hermes Cloud (one-click), Nous Portal sign-in | Self-hosted only | No managed offering | P1 |
| **Auth** | Apple/Google sign-in + API key for self-hosted | QR pairing with API key only | No OAuth, no account recovery | P1 |
| **Chat** | Streaming, markdown, code blocks, per-session model, retry, context meter | ✅ Equivalent | — | — |
| **Voice** | Live voice, voice messages, Siri/Shortcuts/Action Button | Press-to-talk, hands-free screen, "Hey Hermes" wake word | No Siri/Shortcuts/Action Button, no voice messages as separate feature | P2 |
| **Files** | Share from any app (links, photos, videos, files) | Share target (text, image, PDF, Office), camera/gallery picker | No video share, no link share from browser | P2 |
| **App Integrations** | Notion, Slack, Asana, Canva via skills/MCP | Skills listed in Capabilities, no dedicated UI/store | No skill marketplace, no OAuth flows for SaaS | P1 |
| **Routines** | Scheduled routines UX (morning briefing, etc.) | Scheduled jobs/skills in Settings, no routine builder | No "Routines" first-class UX | P2 |
| **Agents** | Multiple agents (name, picture, skills, memory), group chat | Single gateway connection | No multi-agent, no group chat | P1 |
| **Notifications** | Push via `hermes-mobile-app-connector` (encrypted previews) | Polling (ResponseWatcherService 10s, KanbanWatcherService 20s–5m) | No push, no encrypted previews, battery cost | P0 |
| **Lock Screen / Live Activity** | iOS Live Activity, Dynamic Island | None | No Android equivalent (ongoing notification, bubbles) | P2 |
| **Device Access** | Calendar, Reminders, Contacts, Location, Alarms, Health (iOS, per-agent opt-in) | None | No Android equivalents (Calendar Provider, Health Connect) | P2 |
| **Biometric App Lock** | Face ID / Touch ID | None | No app-level lock | P0 |
| **Shortcuts / Automation** | Siri, Shortcuts, Control Center, Action Button | None | No Android App Shortcuts, no Quick Settings tile | P2 |
| **Terminal** | SSH via gateway | Full shell via authenticated API (PTY over HTTP) | Equivalent (different transport) | — |
| **Server Control** | Update agent, restart gateway, manage plugins | ✅ Equivalent (About screen updates agent + restarts) | — | — |
| **Kanban / Swarm** | Not a first-class feature in official app | ✅ Strong differentiator (swarm graph, kanban board) | — | — |
| **Offline / Cache** | Sessions cached, reads work offline | Room cache exists, but transcript lazy-load is online-only | Limited offline | P2 |
| **Tablet / Foldable** | iPad optimized, adaptive layouts | `values-w600dp`/`w840dp` exist, minimal adaptive use | No two-pane, no foldable awareness | P2 |
| **Accessibility** | Full VoiceOver / TalkBack | Minimal `contentDescription`, no `semantics` on custom controls | a11y gaps | P1 |
| **Localization** | Multiple languages | **Zero string resources** (all inline) | No i18n possible | P1 |

---

## 2. Usability & User-Centric Functionality

### Strengths
- **QR pairing** works well (camera + gallery decode, downsampled to avoid OOM)
- **Share target** activity lets users send content from other apps directly to chat
- **Context meter** (live tokens/window) is a power-user win
- **Per-session model picker** with global toggle, favorites, search — no hardcoded models
- **Swarm + Kanban** is a genuine differentiator (parallel specialists → verifier → synthesizer)
- **Terminal via authenticated API** — no SSH keys, works over same tunnel
- **Draft persistence** survives app restarts
- **Wake word self-test** with fixture scoring

### Gaps
| Area | Issue | Evidence |
|------|-------|----------|
| **Onboarding** | No first-run tutorial, no empty-state guidance for unpaired state | `SettingsScreen` shows connection card but no guided flow |
| **Empty states** | Chat/Sessions/Kanban have basic placeholders but no actionable hints | `EmptyChatState.kt`, `SessionsScreen.kt` |
| **Error recovery** | Toast errors disappear; no persistent error banner with retry | `SettingsViewModel.setError()` is transient |
| **Search** | Session search missing; model picker has it but sessions don't | `SessionsScreen.kt` — no search field |
| **Keyboard handling** | Composer placeholder wraps on narrow screens (fixed in 0.1.47 but worth regression testing) | `InputBar.kt` |
| **Haptics** | Only on tab switch; no haptic on send, long-press, pull-to-refresh | `Haptics.kt` limited to `MainNavigation` |
| **Copy/Share message** | Long-press menu has "Copy" but no "Share message" | `MessageActions.kt` |
| **Markdown export** | No "Export conversation as Markdown/PDF" | — |
| **Session tagging/folders** | Only pin; no custom tags, folders, or projects | `Session` model has `pinned` only |
| **Undo** | Swipe-delete/archive undo exists on Sessions | `SessionsScreen.kt` |

---

## 3. Scalability & Performance

### Current Bottlenecks (from audit + code inspection)

| Component | Issue | Impact | Location |
|-----------|-------|--------|----------|
| **Session sync** | 10s poll fetches full session list; transcript lazy-loads 0.5–5 MB on first open | Bandwidth spikes, slow first-open on large histories | `HermesRepository.pollServerResponse()`, `ChatScreen` |
| **Capabilities/Profiles** | No pagination; entire lists held as unbounded `List<JSONObject>` in `UiState` | OOM risk on large gateways (audit: 25 MB cap) | `SettingsViewModel.CapabilitiesState`, `agent_profiles_routes.py` |
| **Message limit** | Hardcoded `limit=10000` on history fetch | Excessive payload, UI jank on render | `HermesApiService.kt:1816` |
| **RunController polling** | Exponential backoff (100→150→250ms) but no ceiling on total duration | Long-running turns keep polling indefinitely | `RunController.kt:153–171` |
| **Kanban poll** | 20s base, up to 5min backoff; no SSE/event stream | Latency on task updates | `KanbanWatcherService.kt:227–228` |
| **Cold start** | 1.2s measured (mac.apk runtime) | Perceptible delay | — |
| **Image decoding** | QR gallery picker downsamples but chat attachments load full-res via Coil | Potential OOM on large images | `FilePreviewSheet.kt`, `AttachmentPreview.kt` |

### Recommended Fixes
1. **Add cursor-based pagination** to `/api/mobile/agent-profiles`, `/api/mobile/capabilities/*` (session list already paginates at `limit=200&offset`)
2. **Cap message fetch at 100–200**; implement infinite scroll in `ChatScreen`
3. **Replace polling with SSE** for session sync and kanban events (gateway already supports SSE for chat streaming)
4. **Move capability/profile lists to `Immutable` data classes** (already started in `SettingsViewModel.kt` with `@Immutable` `CapabilityItem`)
5. **Add `maxMessages` preference** (Token Optimizer could imply this)
6. **Profile cold start** with `Macrobenchmark` / `Perfetto` traces

---

## 4. Security

### Current Posture (from `craft_anything_qa_audit_report.md` + code)

| Control | Status | Notes |
|---------|--------|-------|
| **Encrypted storage** | ✅ `EncryptedSharedPreferences` (AES256-GCM) | Falls back to plaintext on MIUI/Xiaomi keystore failures; warning shown but data still stored |
| **Credential policy** | ✅ `CredentialStorePolicy` — never writes to plaintext | `SessionCredentials` holds in-memory only when encryption unavailable |
| **Cleartext guard** | ✅ `ServerHostGuard.isTrustedHttpHost()` — private/LAN/Tailscale only | Blocks public HTTP; QR pairing enforces same check |
| **API key in QR** | ⚠️ Treated as password — no expiration, no rotation UI | `QrPairing.kt` |
| **Certificate pinning** | ❌ None | MITM risk on compromised LAN/Tailscale |
| **Biometric app lock** | ❌ None | App opens to full chat history without auth |
| **Crash logs** | ✅ Written to `~/.hermes/mobile-logs/` (user-owned) | No cloud telemetry |
| **Update verification** | ✅ SHA-256 vs `SHA256SUMS` from GitHub Release | GPG signature (`SHA256SUMS.asc`) published but not verified by app |
| **Network security config** | ✅ `network_security_config.xml` + `ServerHostGuard` dual enforcement | Good |
| **Foreground services** | ✅ Proper types (`dataSync`, `microphone`) | Android 14+ compliant |
| **ContentProvider** | ✅ `FileProvider` for cache files (no storage permission) | Good |

### Critical Gaps
1. **No app-level lock** — anyone with unlocked phone sees all chats, can send commands, access terminal
2. **No cert pinning** — especially important since many users run on plain HTTP over Tailscale
3. **Plaintext fallback stores credentials** — `SecurePrefs.get()` returns plain prefs on failure; caller must check `isEncrypted` (done in `AuthInterceptor` but not everywhere)
4. **QR code = persistent credential** — no pairing code expiry, no revocation UI in app (server-side `hermes-mobile-plugin qr` regenerates)
5. **No session invalidation on password change** — if gateway API key rotates, app keeps old key until manual re-pair

---

## 5. Modern AI App Aligned UI/UX

### What "Modern AI App" Expects (2026 baseline)

| Expectation | This App | Official App | Gap |
|-------------|----------|--------------|-----|
| **Multi-modal input** (text, voice, image, file, camera) | ✅ Text, voice, camera, gallery, file picker | ✅ + video, links | Video, link share |
| **Streaming with citations/tools visible** | ✅ Tool cards, streaming text, thinking indicators | ✅ | — |
| **Per-conversation model selection** | ✅ Per-session, persisted | ✅ | — |
| **Agent personas / multiple agents** | ❌ Single gateway | ✅ Named agents, pictures, group chat | Major |
| **Skill / tool marketplace** | ❌ List only in Capabilities | ✅ Notion/Slack/Asana/Canva connectors | Major |
| **Routines / scheduled automations** | ⚠️ Settings list only | ✅ First-class "Routines" UX | UX gap |
| **Push notifications with actions** | ❌ Polling only | ✅ Encrypted previews, approve/reply from notification | Critical |
| **Lock screen / ambient awareness** | ❌ None | ✅ Live Activity, Dynamic Island | Platform gap |
| **System integration** (shortcuts, widgets, share sheet) | ✅ Share target only | ✅ Siri, Shortcuts, Control Center, Action Button, Share sheet | Major |
| **On-device / hybrid inference** | ❌ None | ❌ (cloud/self-hosted only) | Future |
| **Accessibility (TalkBack/VoiceOver)** | ⚠️ Minimal | ✅ Full | a11y |
| **Localization** | ❌ None | ✅ Multiple languages | i18n |
| **Dark/theme sync** | ✅ Manual toggle | ✅ System-follow + manual | Partial |
| **Onboarding / progressive disclosure** | ❌ None | ✅ Guided setup | UX |

### This App's Unique Strengths (keep & amplify)
- **Swarm/Kanban** — multi-agent orchestration *on the phone* (official app doesn't have this)
- **Terminal via API** — no SSH, works over same auth
- **Server control from phone** — update agent, restart gateway, manage plugins
- **Wake word ("Hey Hermes")** — fully offline, on-device TFLite
- **No cloud dependency** — privacy-first architecture

---

## 6. Code Quality & Maintainability

| Metric | Value | Assessment |
|--------|-------|------------|
| **Total Kotlin LOC** | ~31,000 | Medium |
| **Largest files** | `ChatScreen.kt` (3,644), `HermesApiService.kt` (2,052), `SettingsViewModel.kt` (1,521) | Consider splitting |
| **Test count** | 43 unit + 15 instrumented | Low coverage for surface area |
| **String resources** | 1 (`app_name`) | **Critical i18n blocker** |
| **ContentDescription usage** | ~20 icons; most decorative icons `contentDescription = null` | a11y debt |
| **Architecture** | Single Activity, MVVM, Hilt, Compose M3, Room, DataStore, OkHttp/SSE | Modern, consistent |
| **Lint baseline** | Present (`lint-baseline.xml`) | Good |
| **Minify** | Release only (debug unminified for test ABI) | Acceptable trade-off |
| **Dependencies** | Pinned, minimal (no Retrofit/Gson, no crashlytics) | Good supply-chain hygiene |

### Technical Debt Hotspots
1. **`ChatScreen.kt` (3.6k lines)** — god composable; extract `MessageList`, `Composer`, `ModelPicker`, `ApprovalBar` into separate files
2. **`HermesApiService.kt` (2k lines)** — all endpoints in one file; split by domain (`ChatApi`, `SessionApi`, `SettingsApi`, `TerminalApi`)
3. **`SettingsViewModel.kt` (1.5k lines)** — too many responsibilities; split into `ConnectionVm`, `CapabilitiesVm`, `ProfilesVm`, `WakeVm`, `UpdateVm`
4. **Inline strings everywhere** — blocks i18n; migrate to `strings.xml` + `stringResource()`
5. **`JSONObject` in UiState** — breaks immutability, causes recomposition; already being replaced with `@Immutable` data classes
6. **No pagination types** — API responses lack `cursor`/`nextPage` fields

---

## 7. Improvement & Feature Requirements

### P0 — Release Blockers / Security / Parity

| ID | Requirement | Rationale | Effort |
|----|-------------|-----------|--------|
| **P0-1** | **Biometric app lock** (BiometricPrompt + CryptoObject) | Prevent unauthorized chat/terminal access on unlocked phone | M |
| **P0-2** | **Push notifications** via `hermes-mobile-app-connector` plugin (or FCM fallback) | Battery-efficient, real-time alerts; official app has this | L |
| **P0-3** | **Certificate pinning** (OkHttp `CertificatePinner`) | Mitigate MITM on LAN/Tailscale | S |
| **P0-4** | **API key rotation UI** + automatic re-pair prompt on 401 | Credential hygiene; current manual re-pair only | M |
| **P0-5** | **Migrate all UI strings to `strings.xml`** | Unblocks localization, improves maintainability | L (mechanical) |
| **P0-6** | **Add `contentDescription` to all interactive icons** | TalkBack accessibility compliance | S |
| **P0-7** | **Session pagination** (cursor-based, 50/page) + infinite scroll | Scalability; avoid 10k message fetch | M |
| **P0-8** | **Capabilities/Profiles pagination** | Prevent OOM on large gateways | M |

### P1 — Core UX & Platform Integration

| ID | Requirement | Rationale | Effort |
|----|-------------|-----------|--------|
| **P1-1** | **Onboarding flow** (welcome → QR scan → test connection → first chat) | Reduce drop-off for new users | M |
| **P1-2** | **Android App Shortcuts** (New Chat, Voice, Terminal) | Quick access from launcher | S |
| **P1-3** | **Quick Settings tile** (Toggle wake word, Open Voice) | Platform integration parity | S |
| **P1-4** | **Ongoing notification** for active stream / wake listening | Live Activity equivalent | M |
| **P1-5** | **Conversation bubbles** (Android 11+ `Notification.BubbleMetadata`) | Multitasking while chatting | M |
| **P1-6** | **Widget** (1×1: connection status; 2×1: recent sessions) | Glanceable status | M |
| **P1-7** | **Share sheet: link handling** (extract URL, send to chat) | Official app supports link share | S |
| **P1-8** | **Video attachment support** (send/preview) | Parity with official | M |
| **P1-9** | **Search in Sessions screen** | Discoverability | S |
| **P1-10** | **Export conversation** (Markdown / PDF) | Data portability | M |

### P2 — Agent Ecosystem & Differentiators

| ID | Requirement | Rationale | Effort |
|----|-------------|-----------|--------|
| **P2-1** | **Multi-agent support** (switch gateway profiles, each with name/icon) | Official app has this; power users run multiple agents | L |
| **P2-2** | **Skill Store UI** (browse, install, configure MCP servers/OAuth) | Capabilities list is read-only; no install flow | L |
| **P2-3** | **Routines builder** (schedule, trigger, action) | "Routines" is a headline official feature | L |
| **P2-4** | **Group chat** (multiple agents in one session) | Official differentiator | L |
| **P2-5** | **Calendar/Health integration** (Android Calendar Provider, Health Connect) | Official iOS has Device Access | L |
| **P2-6** | **Offline-first mode** (Room cache full transcripts, queue outbound) | Resilience on flaky networks | L |
| **P2-7** | **Tablet / foldable layout** (two-pane: sessions list + chat) | `values-w600dp` exists but unused | M |
| **P2-8** | **RTL support** | Global distribution | S |

### P3 — Architecture & Quality

| ID | Requirement | Rationale | Effort |
|----|-------------|-----------|--------|
| **P3-1** | **Split `ChatScreen.kt`** into `MessageList`, `Composer`, `ModelPicker`, `ApprovalBar` | Maintainability | M |
| **P3-2** | **Split `HermesApiService.kt`** by domain | Maintainability | M |
| **P3-3** | **Split `SettingsViewModel.kt`** into feature ViewModels | Testability, separation | M |
| **P3-4** | **Add Macrobenchmark + Perfetto CI** | Cold start, scroll jank, memory | M |
| **P3-5** | **Increase test coverage** (target 60%+ on ViewModels/Repository) | Confidence in refactors | L |
| **P3-6** | **SSE for session sync & kanban** (replace polling) | Battery, latency | M |
| **P3-7** | **Structured logging** (DiagLog → structured JSON, logcat tags) | Debuggability | S |

### P4 — Distribution & Polish

| ID | Requirement | Rationale | Effort |
|----|-------------|-----------|--------|
| **P4-1** | **Play Store listing** (internal test track first) | Reach, auto-update, trust | L (process) |
| **P4-2** | **iOS app** (SwiftUI, shared gateway protocol) | 50%+ mobile market | XL |
| **P4-3** | **GPG signature verification in updater** | Supply chain security | S |
| **P4-4** | **Crash reporting opt-in** (local only, user can share) | Quality signal | M |
| **P4-5** | **Themed app icon** (monochrome for Android 13+) | Platform polish | S |
| **P4-6** | **Dynamic color (Material You)** | Android 12+ personalization | S |

---

## 8. Risk Assessment

| Risk | Likelihood | Impact | Mitigation |
|------|------------|--------|------------|
| **Plaintext credential leak on MIUI/Xiaomi** | Medium | High | P0-1 (biometric lock), P0-3 (cert pinning), user warning already shown |
| **OOM on large gateway (profiles/skills)** | Low (most gateways small) | High | P0-7, P0-8 (pagination) |
| **Push notification dependency on plugin** | High (plugin must be installed/enabled) | Medium | Document clearly; fallback to polling with user notice |
| **No iOS → limited audience** | Certain | High | P4-2 (long-term) |
| **API drift between this plugin & official connector** | Medium | Medium | Track official `hermes-mobile-app-connector` spec; consider converging |
| **Wake word false positives/negatives** | Medium | Low | Self-test exists; sensitivity slider; log diagnostics |
| **Terminal PTY over HTTP vs SSH** | Low | Low | Different transport, same capability; document |

---

## 9. Recommended Next Steps (30/60/90)

### 30 Days (Stabilize & Harden)
1. **P0-1, P0-3, P0-6** — Biometric lock, cert pinning, a11y labels
2. **P0-5** — String extraction (script-assisted + manual review)
3. **P0-7, P0-8** — Pagination on sessions/capabilities/profiles
4. **P1-9** — Session search
4. **Fix any regression** from string extraction (layout overflow, truncation)

### 60 Days (Platform Integration)
1. **P1-1** — Onboarding flow
2. **P1-2, P1-3** — App shortcuts + Quick Settings tile
3. **P1-4** — Ongoing notification for active stream
4. **P1-7, P1-8** — Link share + video attachment
5. **P3-6** — SSE for session sync (gateway work + app)

### 90 Days (Ecosystem & Differentiation)
1. **P2-1** — Multi-agent profile switching
2. **P2-2** — Skill Store MVP (list → install → configure)
3. **P2-3** — Routines builder (cron + trigger UI)
4. **P3-1, P3-2, P3-3** — Major file splits (tech debt)
5. **P4-1** — Play Store internal test track

---

## 10. Appendix: Key File References

| Area | Files |
|------|-------|
| **Navigation & screens** | `Navigation.kt`, `MainActivity.kt`, `HomeScreen.kt`, `ChatScreen.kt`, `SessionsScreen.kt`, `VoiceScreen.kt`, `TerminalScreen.kt`, `KanbanScreen.kt`, `SettingsScreen.kt` |
| **Network & security** | `HermesApiService.kt`, `AuthInterceptor.kt`, `ServerHostGuard.kt`, `ConnectionSecurity.kt`, `CredentialStorePolicy.kt`, `SecurePrefs.kt` |
| **Repository & sync** | `HermesRepository.kt`, `RunController.kt`, `DraftStore.kt`, `HomeUiStore.kt` |
| **Notifications** | `ResponseWatcherService.kt`, `KanbanWatcherService.kt`, `ApprovalActionReceiver.kt`, `NotificationReplyReceiver.kt` |
| **Wake word** | `WakeWordService.kt`, `WakeWordDetector.kt`, `WakeCoordinator.kt`, `WakeWordBus.kt` |
| **Settings ViewModels** | `SettingsViewModel.kt`, `SettingsProfiles.kt`, `CapabilitiesCard.kt`, `WakeWordSelfTest.kt` |
| **UI Components** | `ModelPickerSheet.kt`, `MessageBubble.kt`, `InputBar.kt`, `FilePreviewSheet.kt`, `MarkdownText.kt` |
| **Update** | `AppUpdateChecker.kt`, `scripts/release.sh` |
| **Tests** | `app/src/test/...`, `app/src/androidTest/...` (43 total) |

---

**Prepared by:** Automated code review (OpenCode + REA evidence)  
**Method:** Static analysis of `hermes-mobile` v0.1.50 + audit artifacts + official app public documentation  
**Disclaimer:** This review reflects the codebase state at commit `8d7919b`. Runtime behavior on physical devices may vary. Always validate on target hardware.