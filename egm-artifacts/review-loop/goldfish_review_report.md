# Goldfish Annotated Review Report

**Target:** `egm-artifacts/review-loop/hermes-mobile-implementation-plan.md` *(full file, lines 1–74; staged copy sha256 `0addc4aa…463d`, verified identical to `/Users/sachintaware/.opencode/plan/hermes-mobile-implementation-plan.md`)*
**Active Scope Files:**
- `egm-artifacts/review-loop/hermes-mobile-implementation-plan.md`

**Status: unresolved** — Round 1 is not clean (open Blockers/Majors below, decided before any fixes are applied). Settled findings: none yet.

Root-session deterministic checks merged into this FindingsList: staged/original sha256 match; `createHttpClient` repo grep (definition only, `HermesApiService.kt:444`); `ResponseMedia` location check (`object` :21, `extract` :60 in `ui/chat/ResponseMedia.kt`).

## Prioritized Findings & AI Suggestions

### [Issue 1] [`implementation_readiness`] - Severity: Blocker
* **Affected Scope:** [egm-artifacts/review-loop/hermes-mobile-implementation-plan.md:L22] (FAILED-retry usability item)
* **Discrepancy Description:** Plan has no item wiring a retry affordance for FAILED bubbles. Admission failure marks the row FAILED and surfaces a transient banner, but the tick is not tappable; the only path is `/retry`, which resends raw content as a new row and breaks skill-expansion/attachment fidelity.
* **Rationale:** Retry plumbing already exists — `startTurn(userMsgId=…)` reuses the row and flips it to SENT (`RunController.kt:218`) — with no UI wired to it. This is user-visible every failed send.
* **AI Suggestion:** PROPOSE FIX
* **Justification:** Valid. The fix is small (tap target on the FAILED tick) and reuses existing plumbing; the plan should carry it as a named phase item instead of leaving FAILED as a dead end.
* ***Proposed Edit:***
* Location: FAILED-status item (plan L22 area) / new usability phase item
* Change: Add: "Wire FAILED tick tap → `startTurn(userMsgId = rowId)` resend-same-row (reuse exists at `RunController.kt:218`); deprecate `/retry`-as-new-row for this path (`ChatScreen.kt:697-700`)."

### [Issue 2] [`implementation_readiness`] - Severity: Blocker
* **Affected Scope:** [egm-artifacts/review-loop/hermes-mobile-implementation-plan.md:L18] (alias/model phase item)
* **Discrepancy Description:** `aliasIds` is refreshed only inside `healthCheck` (`HermesApiService.kt:290-294, :536`); `fetchModelOptions` (:1025) never updates it. A send before the health check lands ships the wrong `provider` for an alias model (server 400), and once connected the 5 s poll stops (`ChatScreen.kt:1032` loop gates on != CONNECTED for health), so new routes stay stale until reconnect.
* **Rationale:** Cold-start race produces spurious run-start failures; staleness persists for the whole connected session.
* **AI Suggestion:** PROPOSE FIX
* **Justification:** Valid and cheap: update `aliasIds` inside `fetchModelOptions` (single assignment site added next to the parse) in addition to the health-check refresh.
* ***Proposed Edit:***
* Location: alias phase item
* Change: Add: "Refresh `aliasIds` inside `fetchModelOptions()` too (`HermesApiService.kt:1025`), not only in `healthCheck` (:536)."

### [Issue 3] [`implementation_readiness`] - Severity: Blocker
* **Affected Scope:** [egm-artifacts/review-loop/hermes-mobile-implementation-plan.md:L18] (recovery item; see also Issue 9)
* **Discrepancy Description:** `recoverFromTranscript` (`RunController.kt:711`) finalizes with the last assistant message and no time filter, so orphaned-run recovery can finalize a turn with the previous turn's reply. A filtered helper (`latestFinalAssistantSince`) exists but is unused on this path.
* **Rationale:** Wrong-body finalization is a silent accuracy bug on exactly the recovery path meant to be safe.
* **AI Suggestion:** PROPOSE FIX
* **Justification:** Valid. Use `latestFinalAssistantSince` with the turn's start time on the recovery path. The call signature in the plan is wrong as sketched — corrected in Issue 9.
* ***Proposed Edit:***
* Location: recovery item (plan L18)
* Change: Replace the sketched call with the correct form from Issue 9; add regression test: recovery after a prior completed turn must not reuse that turn's body.

### [Issue 4] [`implementation_readiness`] - Severity: Major
* **Affected Scope:** [egm-artifacts/review-loop/hermes-mobile-implementation-plan.md] (model-default item)
* **Discrepancy Description:** `fetchDefaultModelId` falls back to `models.firstOrNull()` (`HermesApiService.kt:1103`) when the server `current` is absent — an arbitrary provider's model, sent without its provider pairing.
* **Rationale:** Silent wrong-model sends; failure surfaces far from the cause.
* **AI Suggestion:** PROPOSE FIX
* **Justification:** Valid. Prefer a same-provider default; if none exists, throw/surface instead of guessing.
* ***Proposed Edit:***
* Location: model-default item
* Change: Add: "Replace `models.firstOrNull()` fallback (:1103) with same-provider default or a surfaced error."

### [Issue 5] [`implementation_readiness`] - Severity: Major
* **Affected Scope:** [egm-artifacts/review-loop/hermes-mobile-implementation-plan.md:L48] (image URL security item)
* **Discrepancy Description:** `absoluteImageUrl` passes any `http…`/`data:` URL through (`MessageBubble.kt:158-162`), so agent-generated content can make the app fetch arbitrary hosts (IP leak / tracking pixels).
* **Rationale:** Server/agent content is untrusted input to a network-facing sink; the app already knows its one trusted host.
* **AI Suggestion:** PROPOSE FIX
* **Justification:** Valid. Restrict passthrough to the configured server host (same host trust already applied to API base URLs via `isTrustedServerHost`); keep `data:` handling explicit.
* ***Proposed Edit:***
* Location: security item (plan L48)
* Change: Add host allowlist step: only pass through URLs whose host equals the configured server host; block/log others.

### [Issue 6] [`implementation_readiness`] - Severity: Major
* **Affected Scope:** [egm-artifacts/review-loop/hermes-mobile-implementation-plan.md] (search item)
* **Discrepancy Description:** Plan carries a "fix LIKE escaping" item, but escaping is already implemented end-to-end: `HermesRepository.kt:969-973` escapes `\`, `%`, `_` and `Database.kt:56` declares `ESCAPE '\'`.
* **Rationale:** Implementing an already-done fix wastes a phase and risks double-escaping regressions.
* **AI Suggestion:** PROPOSE FIX
* **Justification:** The plan item is stale, not the code. Replace the fix item with a verify-only note + a unit test pinning literal `%`/`_` search behavior.
* ***Proposed Edit:***
* Location: search item
* Change: Replace "escape LIKE pattern" fix with: "Verified already escaped (`HermesRepository.kt:969-973`, `Database.kt:56`); add pinning test only."

### [Issue 7] [`implementation_readiness`] - Severity: Major
* **Affected Scope:** [egm-artifacts/review-loop/hermes-mobile-implementation-plan.md] (data-layer/perf phase)
* **Discrepancy Description:** Paging/FTS work implies a schema change, but Room DB v8 has migrations 1→8 with no `fallbackToDestructiveMigration` (intentional crash-loudly design). The plan does not state the new migration + migration test step.
* **Rationale:** Without an explicit 8→9 migration and test, this phase either crashes upgrades or quietly grows a destructive fallback.
* **AI Suggestion:** PROPOSE FIX
* **Justification:** Valid. One explicit step keeps the no-destructive-fallback invariant intact.
* ***Proposed Edit:***
* Location: data-layer phase
* Change: Add: "Schema change ships as migration 8→9 with a migration test; no `fallbackToDestructiveMigration`."

### [Issue 8] [`implementation_readiness`] - Severity: Major
* **Affected Scope:** [egm-artifacts/review-loop/hermes-mobile-implementation-plan.md] (timestamp item)
* **Discrepancy Description:** The P0 timestamp fix (`HermesRepository.kt:538` `optLong` seconds vs millis guard at :457; correct pattern at :247-248) must land with a seconds-float regression fixture; the plan should state the fixture explicitly so the fix isn't "verified" by a millis-shaped test that passes either way.
* **Rationale:** Unit-shape mismatch bugs regress silently without a shape-pinned test.
* **AI Suggestion:** PROPOSE FIX
* **Justification:** Valid, one line + one test. State the fixture: JSON `{"timestamp": 1.7e9}` (float seconds) must patch the existing streamed bubble.
* ***Proposed Edit:***
* Location: timestamp item
* Change: Add: "Regression test uses a seconds-float fixture (shape-pinned); millis-shaped fixtures do not count."

### [Issue 9] [`codebase_details`] - Severity: Major
* **Affected Scope:** [egm-artifacts/review-loop/hermes-mobile-implementation-plan.md:L18] (recovery item; pairs with Issue 3)
* **Discrepancy Description:** Plan states `cancelAll` evidence and helper signature incorrectly in two places. (a) Plan L39: "`GatewayPtyClient.close()` calls `connectionPool.evictAll()` + `dispatcher.cancelAll()`" — actual `close()` (`GatewayPtyClient.kt:163-175`) calls `executorService.shutdown()` and `connectionPool.evictAll()` only; no `dispatcher.cancelAll()` exists in the function, so Phase 3.3's "remove evictAll+cancelAll" names a call that isn't there. (b) Plan L18: `latestFinalAssistantSince(sid, sinceMs)` with "(both fetched via existing getMessagesOnce)" — actual signature is `latestFinalAssistantSince(messages: List<JSONObject>, sinceMs: Long)` (`RunController.kt:730-733`); the first argument is the server transcript JSON list (from `api.fetchSessionMessages`), not a session id, and `getMessagesOnce` returns local DB rows. The sketched call won't compile.
* **Rationale:** The shared-client hazard is real (shutdown/evictAll on the shared `staticPtyHttpClient` breaks it), but wrong evidence and a non-compiling sketch send the implementer down a wrong path.
* **AI Suggestion:** PROPOSE FIX
* **Justification:** Valid on both counts (reviewer verified against source; underlying `recoverFromTranscript` :711 no-filter claim is accurate and stands).
* ***Proposed Edit:***
* Location: plan L39 (Blocker evidence) and Phase 3.3 instruction
* Change: Replace "`dispatcher.cancelAll()`" with "`executorService.shutdown()` (`GatewayPtyClient.kt:163-175`)"; Phase 3.3: remove "cancelAll" from the removal list, keep evictAll + skip shutdown on the shared client.
* Location: plan L18 (recovery item)
* Change: Replace `latestFinalAssistantSince(sid, sinceMs)` sketch with `latestFinalAssistantSince(transcript: List<JSONObject>, sinceMs: Long)` sourced from `api.fetchSessionMessages`; delete "(both fetched via existing getMessagesOnce)".

### [Issue 10] [`codebase_details`] - Severity: Major
* **Affected Scope:** [egm-artifacts/review-loop/hermes-mobile-implementation-plan.md:L66] ("verified false / don't re-file" entry)
* **Discrepancy Description:** Plan claims polling is "reconnect-only by design (ChatScreen.kt:1032 gates on != CONNECTED)". Line 1032 is `pollJob = viewModelScope.launch {` inside `startResponsePolling()` (1029-1064); there is no CONNECTED gate in that loop: it delays 5 s (:1035), fetches live context every ~20 s regardless (:1039-1047), and the only skip is `if (repository.runController.isBusy(sid)) continue` at :1050, which skips only the transcript poll. Polling is continuous while started.
* **Rationale:** A "verified false" entry that mischaracterizes the cited code will suppress a real re-file (continuous polling cost when busy/idle) and mislead the implementer.
* **AI Suggestion:** PROPOSE FIX
* **Justification:** Valid; the 5 s delay claim is accurate, the gating characterization is not. Correct the entry to describe continuous polling; if the intent was the health-check loop (`ChatScreen.kt:1032` region in the other function), cite that function precisely instead.
* ***Proposed Edit:***
* Location: plan L66
* Change: Replace "reconnect-only by design" claim with: "response polling is continuous while started (5 s delay, `ChatScreen.kt:1029-1064`; ~20 s live-context fetch; `isBusy` skips only the transcript poll at :1050)". Remove the "don't re-file" framing for the polling-cost item.

### [Issue 11] [`codebase_details`] - Severity: Nit (batch)
* **Affected Scope:** [egm-artifacts/review-loop/hermes-mobile-implementation-plan.md:L22,L29,L31,L37,L39,L41-L43,L48,L53] (line citations throughout)
* **Discrepancy Description:** Consistent +1…+12 line drift (substance correct, cites stale — plan likely written against an older snapshot): FAILED icon `MessageBubble.kt:75`→:77-78; thinking header `ChatScreen:3391`→:3401-3403; blank-stream filter `ChatScreen:2022-2025`→comment :2021-2025, logic :2029-2037; `displayMessages` keys `:2014`→:2026; `TerminalScreen.kt:513,532`→:514,:533; avatar AsyncImage `:299`→:301; ⋮ menu `:316-321`→:317-323; `formatTime :43`→def :45; AsyncImage `:392,:406`→:394,:408; `bubbleMax :167`→:169; `startsWith("http")` `:160`→:162; `onImageTap :428`→:427-431; `isTrustedServerHost SettingsViewModel:1463`→:1469; `HermesRepository:964-968`→:969-973 (escape substance verified exact).
* **Rationale:** Individually trivial, collectively they tax every implementer lookup; one mechanical pass fixes all.
* **AI Suggestion:** PROPOSE FIX
* **Justification:** Cheap, mechanical, high lookup-value. Fix as one batch edit.
* ***Proposed Edit:***
* Location: each citation above
* Change: Update line numbers to the reviewer's verified values.

### [Issue 12] [`codebase_details`] - Severity: Nit
* **Affected Scope:** [egm-artifacts/review-loop/hermes-mobile-implementation-plan.md:L48] (`ResponseMedia.extract` citation)
* **Discrepancy Description:** Reviewer located `ui/chat/ResponseMedia.kt` but did not read lines :23,79, so neither confirmed nor denied the plan's citation. Root check: `object ResponseMedia` is at :21 and `fun extract` at :60.
* **Rationale:** Citation is stale in the same drift pattern as Issue 11.
* **AI Suggestion:** PROPOSE FIX
* **Justification:** Fold into the Issue 11 batch: cite `ResponseMedia.kt:21` (object) / `:60` (extract).
* ***Proposed Edit:***
* Location: plan L48
* Change: Replace `ResponseMedia.kt:23,79` with `ResponseMedia.kt:21,60`.

### [Issue 13] [`codebase_details`] - Severity: Nit
* **Affected Scope:** [egm-artifacts/review-loop/hermes-mobile-implementation-plan.md:L39] ("`createHttpClient()` is dead code, zero callers")
* **Discrepancy Description:** Reviewer could not confirm the zero-caller claim from read regions (location `HermesApiService.kt:444` exact). Root repo grep: the only hit is the definition itself — zero call sites.
* **Rationale:** The plan's claim is checkable and checks out; the reviewer's "unverified" is a coverage limit, not a discrepancy.
* **AI Suggestion:** CONTEST
* **Justification:** Evidence the reviewer could read but didn't cover: `grep -rn createHttpClient app/src/main` returns only `HermesApiService.kt:444` (the definition). Claim stands; no edit.
* ***Proposed Edit:***
* Location: —
* Change: None.

### [Issue 14] [`implementation_readiness`] - Severity: Nit
* **Affected Scope:** [egm-artifacts/review-loop/hermes-mobile-implementation-plan.md] (CI coverage)
* **Discrepancy Description:** Plan does not address CI: `.github/workflows/ci.yml` runs only `:app:testDebugUnitTest` — no lint, no assemble, and the 6 `androidTest` files never run in CI.
* **Rationale:** Perf/lint regressions and instrumented-test rot land silently.
* **AI Suggestion:** PROPOSE FIX
* **Justification:** Small, contained: add lintDebug + assembleDebug to CI; schedule androidTest (or explicitly accept the gap in the plan).
* ***Proposed Edit:***
* Location: new CI item
* Change: Add: "CI: add `lintDebug` + `assembleDebug`; run or explicitly waive the 6 androidTest files."
