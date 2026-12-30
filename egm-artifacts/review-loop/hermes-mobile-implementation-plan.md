# Implementation plan — hermes-mobile

Principle: every item below traces to a verified source fact. Items from the earlier review that verification killed are listed at the end so nobody re-implements them. Smallest diff first; schema-changing work is explicitly deferred to Phase 5.

## Phase 0 — baseline (no behavior change, ~30 min)

- `grep -n "aliasIds"` in `HermesApiService.kt` to pin the exact assignment site (known: populated only in `healthCheck`, ~:290 and :536; `fetchModelOptions` at :1025 never touches it).
- Read `saveActiveRun` shape and `RunController.recoverFromTranscript` (:711) before Phase 1.3 — need to know what timestamp material survives process death.
- `./gradlew :app:testDebugUnitTest` green before touching anything. This is the gate for every phase below.

## Phase 1 — correctness one-liners

| # | Fix | Where | Test |
|---|---|---|---|
| 1.1 | `tail.optLong("timestamp", 0L)` → mirror the correct pattern already used at `HermesRepository.kt:247-248` (`optDouble`, seconds→millis when `> 1e9`). This is why the poll-path patch never fires: seconds (~1.7e9) always lose to local millis (~1.7e12) at `applyServerResponse:457`. | `HermesRepository.kt:538` | New unit test: seconds-float fixture into `pollServerResponse`/`applyServerResponse` path asserts existing bubble patched, no duplicate row inserted. |
| 1.2 | Update `aliasIds` inside `fetchModelOptions()` the same way `healthCheck` does. Kills the cold-start race where a send before the init health check lands ships `provider` with an alias model → server 400. | `HermesApiService.kt:1025` | Unit test with fake `/api/model/options` JSON: after fetch, alias set contains the alias id. |
| 1.3 | `fetchDefaultModelId()` fallback `models.firstOrNull()` (:1103) sends an arbitrary provider's model unpaired. Change: if `current` nonblank but absent from list, throw `IllegalStateException("server default model not in model list")`. Only caller is `RunController.kt:235`, inside the try that already converts failures to FAILED tick + banner — no crash escapes. | `HermesApiService.kt:1099-1103` | Unit test: `current` missing → throws; `current` present → returns it. |
| 1.4 | `recoverFromTranscript` finalizes with the last assistant message, no time filter. Use the existing-but-unused `latestFinalAssistantSince(sid, sinceMs)` (:730) with `sinceMs` = timestamp of the user row preceding the streaming placeholder (both fetched via existing `getMessagesOnce`). Prevents adopting the previous turn's reply after process death. | `RunController.kt:711,730` | Unit test: transcript fixture with two assistant messages; recovery adopts only the post-user-row one. |

## Phase 2 — user-visible usability

**2.1 FAILED bubble retry (wiring exists, UI doesn't).** Verified facts: admission failure flips the row to FAILED (`RunController.kt:249`); `startTurn(userMsgId=…)` already handles row reuse — flips FAILED→SENT (:218) and inserts a fresh placeholder. The `MessageStatus.FAILED` icon at `MessageBubble.kt:75` is a plain 14 dp `Icon`, not tappable.

- `MessageBubble`: new optional `onRetry: (() -> Unit)?` param; when `status == FAILED && onRetry != null`, wrap the icon in `IconButton` (visual icon stays 14 dp, touch target becomes the button's).
- Call site in `ChatScreen` LazyColumn item: pass `onRetry = { vm.retryFailed(message) }`.
- VM `retryFailed(message)`: if `message.content` starts with `/` and length ≤ 200 and no attachment (skill case) → delegate to existing `sendMessage(content)` so skill expansion re-runs correctly, accepting a new row for skills only. Otherwise → existing `startTurn` row-reuse path with `query = message.content`, `attachmentUrl/Type` from the row, `replyTo = message.replyToText`. Known fidelity limits, stated honestly: `attachmentPath` is not persisted on the row, so wire text falls back to the URL note (`TurnText.kt:35` — still functional); model/provider aren't persisted, so retry uses the session's current model (same as `/retry` today).
- Test: `startTurn(userMsgId)` FAILED→SENT transition already covered by construction at :218; add RunController test asserting status flips and placeholder inserted.

**2.2 Streaming placeholder invisible until first token.** Blank assistant rows are filtered out at `ChatScreen.kt:2022-2025`, so after sending, the screen is empty for seconds. Fix: exempt `isStreaming` rows in that filter. `MessageBubble` already renders the streaming branch (empty `StreamingText` + "thinking…" header text, `ChatScreen.kt:3391`). No UI test infra verified — manual verify: send a message, placeholder visible before first token arrives.

**2.3 ⋮ menu target.** 18 dp `.size()` with `minimumInteractiveComponentSize()` fighting it (`MessageBubble.kt:316-321`). Cheapest correct fix: drop the explicit `.size(18.dp)` on the `IconButton`, keep the 14 dp icon inside; the button's default 48 dp target wins. One line.

## Phase 3 — performance (no schema change)

Ordered cheapest-first; stop when scroll/stream jank is gone — Phase 5 exists only if measurement says otherwise.

1. **Drop `streamingContent` from `displayMessages` remember keys** (`ChatScreen.kt:2014`). The filter (`filteredMessages:3394`) doesn't read it; it only existed for the blank-row visibility handled in 2.2. Kills the ~20 Hz full-list re-filter.
2. **`prefs` lazy** (`HermesApiService.kt:268`): `by lazy { getSharedPreferences(...) }`, mirroring `secretPrefs:300` in the same file. One line.
3. **PTY client singleton.** `staticPtyHttpClient()` (:75) builds a new `OkHttpClient` per terminal connect (`TerminalScreen.kt:513,532`); `createHttpClient()` (:444) is dead code, zero callers — delete it. Build the PTY client once (application-context `AuthInterceptor`), still return the *fresh* baseUrl from prefs each call. **Blocker found in verification:** `GatewayPtyClient.close()` calls `connectionPool.evictAll()` + `dispatcher.cancelAll()` — that must be removed/replaced with socket-close only before sharing, or closing one terminal kills the shared client. Verify the close path before merging this step.
4. **`collectAsStateWithLifecycle` sweep**: 63 `collectAsState()` sites, 0 lifecycle-aware. Mechanical swap, one screen per commit so compile errors bisect cleanly. NavHost destinations get a lifecycle owner that makes this safe.
5. **Avatar**: `AsyncImage(R.drawable.hermes_girl)` (`MessageBubble.kt:299`) → `Image(painterResource(...))`. Bundled drawable doesn't need Coil.
6. **`formatTime`**: hoist `SimpleDateFormat` into a `remember` (currently allocated per call, :43).
7. **Sized image requests**: image `AsyncImage`s (:392, :406) decode full-res into a ≤400 dp slot. Build `ImageRequest` with `.size()` from the already-known `bubbleMax` (94% width, :167).
8. **Table parse gate**: `remember(bubbleContent) { parseTablesOf(...) }` (:478) re-parses per streaming chunk. Gate on `!isStreaming` — during streaming the table renders as inline text, lifts into the overlay on settle. Stated behavior change; `parseTablesOf` is already JVM-tested (:663 comment), parser untouched.

## Phase 4 — security (scoped to what's actually reachable)

Verification narrowed this considerably: `ResponseMedia.extract` (`ResponseMedia.kt:23,79`) can only emit `data:image…` URLs or relative `/api/mobile/file?path=…` paths — the regex matches absolute paths only, so agent MEDIA content **cannot** inject an arbitrary http URL. The remaining surface is the persisted/server `attachment_url` reaching the pass-through at `MessageBubble.kt:160` (`startsWith("http")` accepted verbatim).

- In `absoluteImageUrl` (:158-162): if the value starts with `http`, parse `java.net.URI(value).host` and compare (case-insensitive) to `URI(baseUrl).host`; mismatch → `null`. `data:` and relative pass through unchanged. `URI.getHost()` strips ports, so Tailscale `100.x:port` bases work. Extract as a small internal helper so it's unit-testable.
- Apply the same helper where the non-image file row invokes `onImageTap` with the raw URL (:428).
- Unit tests: relative path ✓, `data:` ✓, same-host http ✓, foreign-host http ✗, uppercase host ✓, baseUrl with port ✓.
- Out of scope, verified intentional: cleartext `base-config` (`network_security_config.xml:15`) is a documented Tailscale/LAN tradeoff gated by `isTrustedServerHost` (`SettingsViewModel.kt:1463`). Don't touch.

## Phase 5 — deferred, only if Phase 3 measurements demand it

Room window (`LIMIT` + load-older) / Paging 3 / FTS5. Requires DB v8→v9 migration + migration test (no destructive fallback exists, by design). Precondition to check first: does the server `/messages` endpoint support pagination params? `fetchSessionMessages` currently pulls `limit=10000` (`HermesApiService.kt:1816`) — if the server ignores offset params, this phase is blocked on a server change, not an app change. Decide with a 5,000-message fixture scroll test after Phase 3, not before.

## Phase 6 — CI

`.github/workflows/ci.yml` runs only `:app:testDebugUnitTest`. Add `lintDebug` + `assembleDebug` steps to the existing job. The 6 `androidTest` files stay manual for now (no emulator budget in the free runner — stated tradeoff, not an oversight).

## Explicitly NOT doing (verified false or intentional — don't re-file)

- **LIKE-escape bug**: already fixed. `HermesRepository.kt:964-968` escapes `\`, `%`, `_` and `Database.kt` declares `ESCAPE '\'`.
- **5 s reconnect poll**: reconnect-only by design (`ChatScreen.kt:1032` gates on `!= CONNECTED`); not a background wakeup.
- **`limit=10000`**: deferred to Phase 5 precondition check, not a standalone fix.
- **Coil's separate OkHttp client** (`HermesApp.kt:68-78`): leave it; different cache policy, merging is scope creep.

## Commit order

1. Phase 1 (four independent fixes, each with its test) → 2. Phase 2 → 3. Phase 3 items 1–3, verify, then 4–8 → 4. Phase 4 → 5. Phase 6. Run `:app:testDebugUnitTest` after every step; implementation requires switching out of Plan mode.

Skipped: runtime profiling (no Macrobenchmark/baseline profiles in-repo) — rankings are from code evidence, and Phase 5's go/no-go depends on a measurement not taken. Risks to know: the exact `aliasIds` assignment site and `saveActiveRun` persisted shape need the Phase 0 read before 1.2/1.4 are written; and the PTY `close()` evictAll/cancelAll removal (Phase 3.3) is the one step that can break terminal cleanup if done carelessly.
