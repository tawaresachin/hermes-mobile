# Hermes Mobile

<p align="center">
  <img src="https://img.shields.io/github/v/tag/tawaresachin/hermes-mobile?label=version&color=0088CC&style=for-the-badge" alt="version">
  <img src="https://img.shields.io/badge/Android-8.0%2B-green?style=for-the-badge&logo=android&logoColor=white" alt="android">
  <img src="https://img.shields.io/badge/License-MIT-brightgreen?style=for-the-badge" alt="MIT">
  <img src="https://img.shields.io/badge/works%20with-Hermes%20Agent-orange?style=for-the-badge" alt="hermes agent">
</p>

<p align="center">
  <img src="docs/assets/hero.svg" width="860" alt="Hermes Mobile — chat, voice, terminal and Kanban from your phone">
</p>

Your Hermes Agent, in your pocket. A native Android app that connects **directly to the gateway
running on your own computer or phone** (default port 8642) for chat, voice, files, and server
management, over your network or Tailscale. There is no cloud relay, bridge server, or app account
in between: the app talks to your agent with your API key.

Pairs in one QR scan. Works with any Hermes Agent install — Windows, macOS, Linux, Termux.

## Download

[**⬇ Latest APK**](https://github.com/tawaresachin/hermes-mobile/releases/latest) ·
[all releases](https://github.com/tawaresachin/hermes-mobile/releases)

One signed APK covers every device (Android 8+). Download → tap → allow unknown
sources once → pair with your server's QR. The in-app updater verifies the APK's
SHA-256 against `SHA256SUMS` from the same GitHub release. `SHA256SUMS.asc` (GPG
detached signature, key published in the
[plugin repo](https://github.com/tawaresachin/hermes-mobile-plugin/blob/main/docs/hermes-release-public-key.asc))
is published for manual verification; the app does not check it.

## See it in action

| Home | Chat | Voice | Sessions | Settings | Usage |
|------|------|-------|----------|----------|-------|
| <a href="docs/gifs/01-home.gif"><img src="docs/gifs/01-home.gif" width="180" height="400" alt="Home"></a> | <a href="docs/gifs/02-chat.gif"><img src="docs/gifs/02-chat.gif" width="180" height="400" alt="Chat"></a> | <a href="docs/gifs/03-voice.gif"><img src="docs/gifs/03-voice.gif" width="180" height="400" alt="Voice"></a> | <a href="docs/gifs/04-sessions.gif"><img src="docs/gifs/04-sessions.gif" width="180" height="400" alt="Sessions"></a> | <a href="docs/gifs/05-settings.gif"><img src="docs/gifs/05-settings.gif" width="180" height="400" alt="Settings"></a> | <a href="docs/gifs/06-usage.gif"><img src="docs/gifs/06-usage.gif" width="180" height="400" alt="Usage"></a> |

| Terminal | Kanban | Settings in detail | Walkthrough |
|----------|--------|--------------------|-------------|
| <a href="docs/gifs/07-terminal.gif"><img src="docs/gifs/07-terminal.gif" width="180" height="400" alt="Terminal"></a> | <a href="docs/gifs/08-kanban.gif"><img src="docs/gifs/08-kanban.gif" width="180" height="400" alt="Kanban"></a> | <a href="docs/gifs/09-settings-detail.gif"><img src="docs/gifs/09-settings-detail.gif" width="180" height="400" alt="Settings in detail"></a> | <a href="docs/assets/hermes-mobile-demo.gif"><img src="docs/assets/hermes-mobile-demo.gif" width="180" height="400" alt="Walkthrough: home, sessions and settings"></a> |

*These are screen recordings of the release APK (v0.1.43) running in an emulator against a live gateway. Chat includes picking a model; Kanban includes creating a task (deleted again after filming). The Terminal clip predates the v0.1.45 soft-keyboard fix, so it only shows connecting to the gateway shell — typing into the terminal works now.*

<p align="center"><img src="docs/assets/divider.svg" width="900" alt=""></p>

## Features

### 💬 Chat
- **Streaming replies** with Markdown + syntax-highlighted code, Telegram-style UX
- **Per-session model picker** — every model your server has, listed live (zero hardcoded
  models), with a Global toggle to set it server-wide; your choice sticks per session
- **Slash commands** (`/new`, `/stop`, `/model`…) with a type-to-filter sheet, built from your
  actual server commands
- **Retry any message** from its menu; long turns keep running server-side even if you leave
  the screen — come back and everything is already there
- **Context meter** above the input: live tokens used / window, straight from server truth
- **Swarm mode** — a per-session toggle in the chat header. For bigger multi-part jobs the agent
  builds a Kanban Swarm graph (parallel specialists → verifier → synthesizer) and runs it in the
  background. Simple asks are still answered normally. If Swarm isn't set up yet, the app offers a
  one-tap install through [`hermes-mobile-plugin`](https://github.com/tawaresachin/hermes-mobile-plugin):
  it creates the worker profile and enables the gateway dispatcher
- **Kanban** — your agent's task board, on the phone: open any board, create and assign tasks,
  follow subtasks and comments, and act on a card without a laptop. The entry appears in the
  Home drawer once Kanban mode is on for your agent (Settings → Kanban Mode)

### 📁 Files
- Send photos/documents to your agent; receive its output as **downloadable file cards**
- In-app previews: images, multi-page PDF, Office docs, JSON/code — with safe fallback and
  "Open externally" for anything else
- One-tap **save to device** on every attachment

### 🎤 Voice
- **Press to talk** in chat (Whisper STT on your server), replies spoken back (TTS)
- **Voice screen** — a hands-free conversation view: tap the circle, speak any time, and Hermes
  answers out loud. Optional "Hey Hermes" wake word in Settings

### 🗂 Sessions
- **Always in sync** — the app auto-pulls every Hermes session (desktop, Telegram, CLI, other
  phones) on open and every 10s; titles, archive state and deletions mirror the server, with a
  provenance chip per session. Transcripts download lazily the first time you open a session,
  and you can reply straight into a desktop/Telegram conversation from your phone

### 🖥️ Terminal
- A full shell on the gateway host, from the app (Home drawer → Terminal). Connects through the
  authenticated API, so there's no separate SSH setup; the usual Ctrl-C / Esc / Tab toolbar is
  built in

### ⚙️ Server control, from the phone
- **Settings:** connection card (URL/key/test, QR scan **camera or gallery**), chat text size,
  Token Optimizer (shorter replies), auto-approve tools, keep computer awake, dark theme,
  scheduled jobs & skills, capabilities, model providers, agent profiles, and server usage
  counts (sessions, messages, tokens)
- **About:** app + agent versions with an update check that can actually **update Hermes Agent
  and restart the gateway** — remotely
- Crash reports upload themselves on next launch; "Share logs" ships the buffer

<p align="center"><img src="docs/assets/divider.svg" width="900" alt=""></p>

## Get started (3 steps)

1. On your computer: install [Hermes Agent](https://hermes-agent.nousresearch.com), then
   [`hermes-mobile-plugin`](https://github.com/tawaresachin/hermes-mobile-plugin) —
   `python3 -m pip install hermes-mobile-plugin && hermes-mobile-plugin install`
   prints a QR (needs Python 3.10+). The install writes the API key, allows phone access,
   deploys and enables the plugin itself — `hermes plugins list` must say `enabled`.
2. On your phone: install the latest
   [Hermes Mobile APK](https://github.com/tawaresachin/hermes-mobile/releases).
3. App → Settings → **QR Code** → scan. URL, API key, and connection test configure themselves.

Different network? Put both devices on [Tailscale](https://tailscale.com) (or any tunnel) — the
QR carries the address your phone can reach.

## Requirements

- Hermes Agent ≥ 0.23.6 with `hermes-mobile-plugin` installed, gateway running (api_server, port 8642)
- Android 8.0+ (minSdk 26). Phone and server network-reachable (LAN / Tailscale / tunnel)

## Build from source

```bash
./gradlew :app:assembleDebug        # APK → app/build/outputs/apk/debug/
./gradlew :app:testDebugUnitTest    # unit tests
```

JDK 17+, Android SDK 35, Kotlin + Jetpack Compose (Material 3). Architecture: single Activity,
MVVM, OkHttp + SSE to the gateway; Room cache; no third-party backend.

## Versioning & releases

App and plugin are separate products with independent versions.
[`scripts/release.sh`](scripts/release.sh) is the only sanctioned bump path: it sets
`versionName` + derived `versionCode` (or the plugin's `plugin.yaml`/`pyproject.toml`), tags
`vX.Y.Z` on the right repos, pushes, syncs the deployed plugin copy, and verifies the whole
contract (`scripts/check_versions.sh`, also installed as a pre-commit hook).

The tag push publishes the app automatically: CI builds the release-signed APK, GPG-signs
`SHA256SUMS`, and creates the GitHub release (`release.yml`). The in-app updater verifies
SHA-256 against `SHA256SUMS` from the same release; verify `SHA256SUMS.asc` manually if you
want GPG-signature confirmation. The signing key lives only in the
repo secrets `GPG_PRIVATE_KEY` / `GPG_PASSPHRASE` — never on a developer machine, never in a file.

```bash
./scripts/release.sh 0.1.46           # app only
./scripts/release.sh none 0.0.51      # plugin only
```

## Security & privacy

- The API key stays between your gateway and this app: it's written to your agent's config with
  owner-only permissions, and the QR code contains it — treat the QR like a password and don't
  share screenshots of the pairing page.
- Plain HTTP on a trusted LAN is convenient but unencrypted. Off your LAN, put Tailscale Serve or
  another HTTPS tunnel in front of the gateway (the plugin README walks through it).
- Crash reports and shared logs go to your own agent's `~/.hermes/mobile-logs/` directory,
  nowhere else.

## Troubleshooting

| Symptom | Fix |
|---|---|
| QR scan says unreachable | Same Wi-Fi/Tailscale? Settings → Test; regenerate QR on the server with `hermes-mobile-plugin qr` |
| Files preview blank | Update the plugin (restart gateway after); tap ⋯ → Open externally |
| Connected but voice fails | Check the agent's STT/TTS providers work on the server first |
| Kanban missing from the Home drawer | Turn on Kanban Mode in Settings (your agent build must expose it). Just installed or upgraded the plugin? Restart the gateway so it loads the new code — routes from the old version stay 404 until then |
| App crashed | Relaunch (it self-reports); Settings → About → Share logs |

## License

MIT © 2026 Sachin Taware — see [LICENSE](LICENSE).
