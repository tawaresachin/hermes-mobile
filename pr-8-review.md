# PR #8 review — `fix/ui-ux-qa-audit`

Scope: all changes vs `origin/main` (`gh pr diff`, ~3,900 lines across 36 files).
Focus: retry/recovery logic in `RunController` and `ChatScreen`, Home redesign,
icon/token swaps, test changes. Each finding below was checked directly in the
code; claims I could not verify are listed under "Checked and dropped", not as
findings. The branch was not compiled or test-run during this review.

## Medium

### 1. Recovered empty run can steal the previous turn's answer

`RunController.fetchSessionMessages()` ends with `lastOrNull { role == "assistant" }`
with no time bound. The recovery path calls it after a run ends with no streamed
content. In any session with a prior turn, that fetch returns the previous answer,
which then gets written into this run's bubble.

Scenario: turn 2's run fails before the agent replies → the bubble shows turn 1's
answer as if it were the reply to turn 2.

Fix: bound the fetch to this run. Capture the start time before streaming and
ignore transcript messages older than it:

```kotlin
val runStartedAtMs = System.currentTimeMillis()
// in fetchSessionMessages, after parsing:
val last = messages.lastOrNull {
    it.role == "assistant" && it.timestampMs() >= runStartedAtMs
}
```

Reuse whatever seconds/millis conversion the transcript parser already uses
(there is one around line 252) rather than adding a second heuristic.

### 2. Retrying a failed skill command sends the literal slash text

Skill sends store the friendly text (`/archify foo`) in the message row and send
the server-expanded prompt as the wire query (`RunController.startTurn`, the
`displayText` parameter). Retry only has the row content, so it re-sends
`/archify foo` raw. The agent gets the unexpanded command instead of the skill
prompt.

Scenario: a `/archify` turn fails → tap retry → the retry runs as a plain
message starting with `/archify`, not as the skill invocation.

Smallest fix: in `retryMessage`, if the stored content starts with `/`, run it
through `resolveSkillCommand` again before calling `startTurn` — the same
expansion the original send path does. The durable fix is persisting the
expanded query next to the display text; that is a schema change, so note it
and move on.

### 3. "Tap to retry" can be a dead end

Two cases reach a FAILED row with blank content, and both show a retry label
that does nothing:

- A recovered run with no transcript answer leaves a blank FAILED assistant
  bubble. `retryMessage` returns early on blank content, so the tap is inert.
- An attachment-only user message (photo or voice, no caption) that fails to
  send. The bubble draws "Tap to retry", but `onRetry` is only supplied when
  `content.isNotBlank()`, and the clickable is disabled without it.

Fix both ends. Supply `onRetry` when there is anything to resend, and don't
draw a retry prompt when there isn't:

```kotlin
// ChatScreen affordance wiring
onRetry = if (msg.content.isNotBlank() || msg.attachmentUrl.isNotBlank())
    ({ retryMessage(msg) }) else null

// MessageBubble FAILED tick
if (onRetry != null) {
    Row(Modifier.clickable { onRetry() } /* ... */) { /* icon + "Tap to retry" */ }
} else {
    Text("Failed to send")
}
```

`retryMessage` already forwards `attachmentUrl`/`attachType`, so attachment-only
retry works once the affordance is wired.

### 4. Queued retry can strand a message in SENDING forever

`retryMessage` writes SENDING to the DB, then queues the retry. If the user
presses Stop while it waits, `stopStreaming()` clears the queue and the queued
ids without resetting their status. If the process dies while queued, the same
row stays SENDING. Nothing sweeps SENDING user rows at startup (the existing
stale-streaming sweep only touches assistant rows), so the bubble shows a
permanent spinner with no retry path — retry requires FAILED.

Fix: when clearing the queue in `stopStreaming()`, mark each queued id FAILED
before clearing:

```kotlin
viewModelScope.launch {
    _queuedIds.value.forEach { repository.markMessageFailed(it) }
    pendingQueue.clear()
    _queuedIds.value = emptySet()
}
```

`markMessageFailed` already exists in `HermesRepository` for the "queued
message cancelled via its Stop square" case — `stopStreaming()` just never
calls it.

A startup sweep (SENDING older than the last session activity → FAILED) covers
the process-death case. This flaw predates the PR for normal queued sends; the
retry path inherits it, which is why it is flagged here.

## Low

### 5. Retry start has a double-start window

`retryMessage` checks `_isStreaming` after a suspending DB write, and
`startTurn` inserts into the turns map from inside its own coroutine. A second
send submitted in between can start a turn that the retry launch then overwrites
— or vice versa. The window is one DB write, so it needs a fast second tap, but
the guard belongs in `RunController`, where the map lives:

```kotlin
// start of startTurn, before scope.launch
if (turns.value.containsKey(sessionId)) { onAdmitError("Already running"); return }
```

### 6. Retry drops local attachment paths silently

Retry forwards `attachmentUrl` and `attachType` but not the local file path, so
a failed local-file attachment retries as text-only with no indication. The code
comment acknowledges this. Carry the path from the failed row through
`retryMessage` into `startTurn`; if the row does not store it, that is the gap
to close.

### 7. Session `updatedAt` can pin a session to the top with a skewed clock

`updatedAt = maxOf(existing, now)` means a device clock ahead of real time keeps
that session sorted first indefinitely. Plain `updatedAt = now` is the simpler
rule; ordering problems from clock changes are rarer than a permanently stuck
sort key.

### 8. Retry tap target is small and unlabeled

The FAILED tick is a 14dp icon plus `labelSmall` text with 4dp/2dp padding —
roughly 20dp tall, against the 48dp guideline — and has no button role or
`onClickLabel`, so TalkBack does not announce it as a retry action. Add
`Modifier.minimumInteractiveComponentSize()`, `onClickLabel = "Retry"`, and
padding that reaches a usable target.

### 9. Home "Features" section collapse state is ephemeral

The expanded flag uses plain `remember` inside a `LazyColumn` item, so scrolling
the section off screen or rotating collapses it. The header row is clickable
with no announced state. Use `rememberSaveable` and set `stateDescription` on
the header ("Expanded"/"Collapsed").

### 10. Retry and recovery paths have no logging

The recover-path catch and the silent status-write catches swallow failures
with no log line, so a broken retry in the field leaves nothing to diagnose.
Add `Log.w` with the reasoning already present in the comments at those sites.

## Checked and dropped

- **Stop-circle icon vector.** The inner subpath winds opposite to the outer, so
  the nonzero fill rule renders a ring correctly. Not a bug.
- **Deleted drawer-gate tests.** `MenuActionGate` itself was removed with the
  drawer redesign, so deleting `HomeDrawerGuardTest` and `MenuActionGateTest`
  is correct. The replacement pills test covers the new surface.
- **First-run login gate staying up after pairing.** Real, but `MainActivity` is
  unchanged in this PR — the listener-before-key-write ordering is pre-existing.
  Worth a separate fix: recompute `apiPaired` after the encrypted write lands,
  or listen on the encrypted prefs too.
- **Transcript timestamp seconds/millis heuristic.** Matches the pattern already
  used elsewhere in the same file, and the wire contract was not verified
  either way. Not flagged without evidence.
- **Assistant-row FAILED reaching retry.** Nothing in `ChatScreen` assigns FAILED
  to assistant rows today; the role check in `retryMessage` is a latent guard,
  not a live bug.

## What's good

- The deferred-busy check in `retryMessage` (re-checking after the DB write in
  case the queued predecessor started meanwhile) is the right instinct — finding
  5 is about where the check ultimately needs to live.
- `finalizeTurn` handling the duplicate-transcript case (clearing the
  placeholder instead of double-inserting) is correct and easy to get wrong.
- Cleanups landing as intended: single dense icon set, spacing tokens replacing
  magic numbers, `LazyListState`-keyed session list, swipe-to-delete confined
  to the sessions screen.

## Suggested order

1. Finding 1 (wrong answer shown) and finding 3 (dead retry) — user-visible.
2. Finding 2 (skill retry) — visible to anyone using skills.
3. Finding 4 (stranded SENDING) — needs Stop or process death while queued.
4. Lows as convenient; finding 5's guard is a few lines in one place.
