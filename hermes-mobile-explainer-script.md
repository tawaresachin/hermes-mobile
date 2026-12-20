# hermes-mobile explainer — script

## Format
- Silent captioned walkthrough (no voiceover).
- Final video: `hermes-mobile-explainer.mp4` (69.3s, 1080x1920, 30fps, H.264).
- Raw capture: `hermes-mobile-explainer-raw.mp4` (adb screenrecord, emulator display).
- Captions: `hermes-mobile-explainer.srt`.

## Environment (live)
- App: `com.hermes.mobile` v0.1.40 (debug APK `app/build/outputs/apk/debug/Hermes-Mobile-v0.1.40.apk`) installed on Android emulator (`emulator-5554`, sdk_gphone64_arm64).
- Agent: real `hermes-agent` gateway running locally (`http://127.0.0.1:8642`, health OK, version 0.23.6). App connected via emulator host mapping `http://10.0.2.2:8642` with API key auth (key masked in UI; not shown/recorded).
- Pre-recording check: app launched cleanly; connection showed "Connected" on Home/Settings; a live chat prompt was sent before recording and returned a real agent response (including terminal tool output), confirming end-to-end connectivity.

## Storyboard
1. **0:00–0:03 — Title card:** "hermes-mobile / Quick Walkthrough / Live demo with a real Hermes Agent".
2. **0:03–0:09 — Intro/Home:** Home screen shows greeting, connected status, gateway URL, and recent sessions.
3. **0:09–0:17 — Connection:** Settings confirms "Connected via Local Network" to the live Hermes Agent.
4. **0:17–0:27 — Core flow 1 (send request):** Open Chat, start a new chat, type a prompt.
5. **0:27–0:51 — Live response:** Agent replies live in chat (real backend response).
6. **0:51–1:06 — Core flow 2 (key feature):** Open Kanban board from features menu to show task tracking.
7. **1:06–1:09 — Closing card:** Install/pair CTA and repo URL.

## Privacy
- No API keys, tokens, personal IPs, emails, or sensitive logs shown. API key field masked in Settings; local gateway uses emulator loopback mapping (`10.0.2.2`).
