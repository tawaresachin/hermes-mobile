# UI Baseline — measured before the revamp (2026-12-28)

Measured on `sdk_gphone64_arm64` emulator (1080×2400, density 420) with the
pre-revamp debug APK, unless noted as code-derived. Baseline commits are
recorded in the revamp checkpoint.

| Metric | Before | How measured |
|---|---|---|
| Cold launch (MainActivity `TotalTime`) | 810 / 919 / 1002 ms (median 919) | `adb shell am start -W`, 3 runs, force-stop between |
| Debug APK size | 20 MB | `app/build/outputs/apk/debug/` |
| Taps from launch to a sent first message | **3** (Home → Chat tab → composer → Send) | Navigation graph: `startDestination = Home`; Chat requires one tab tap, then composer focus, then Send. Emulator `input tap` did not register on the headless AVD, so this is code-derived, not tap-verified. |
| First-token latency (TTFT) | Not measurable here | The emulator's configured gateway (`localhost:8642`) is not reachable from the AVD; no model call was made. Waived for this environment — see spec §7. No TTFT claim is made. |
| Touch targets < 48dp in chat | ≥6 distinct sites | Code audit: message ⋮ menu (18dp box), selection checkbox (22dp), stop button 32dp (ChatScreen.kt:3237), switch-model icon 32dp (:1919), cancel-approval 32dp (:3248), send/attach/mic 40dp (InputBar.kt) |
| Contrast failures (computed) | ≥2 | Light timestamp on light user bubble ≈1.2:1 (white 65% on pale green); accent-filled send button white-on-#6366F1 = 4.47:1 |
| Palette | 25 named colors, 17 with direct screen usages | `grep` census in token-map.md |
| Type scale | 7 sizes, steps of 1sp (11,12,13,14,15,16,17sp) | `grep` census in token-map.md |

## Notes

- The AVD is paired (shows "Connected") but its gateway is the host's
  localhost, unreachable inside the emulator; chat screens therefore could
  not be exercised end-to-end. Device verification of the revamp is limited
  to launch + Home render + navigation that does not need the gateway.
- Screenshots of the pre-revamp UI were not captured (headless AVD tap
  input did not register); contrast figures above are computed from the
  hex values, not sampled from pixels.
