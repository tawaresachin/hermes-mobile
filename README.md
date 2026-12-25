# Hermes Mobile

<p align="center">
  <img src="https://img.shields.io/github/v/tag/tawaresachin/hermes-mobile?label=version&color=blue&style=for-the-badge" alt="version">
  <img src="https://img.shields.io/badge/Android-8.0%2B-green?style=for-the-badge&logo=android&logoColor=white" alt="android">
  <img src="https://img.shields.io/badge/License-MIT-brightgreen?style=for-the-badge" alt="MIT">
  <img src="https://img.shields.io/badge/works%20with-Hermes%20Agent-orange?style=for-the-badge" alt="hermes agent">
</p>

Your Hermes Agent, in your pocket. A native Android app that connects **directly to the gateway
running on your own computer or phone** (default port 8642) — chat, voice, files, and full server
management from anywhere on your network or over Tailscale. No cloud relay, no bridge server, no
app accounts: your agent, your machine, your key.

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

## See it first

| Home — status & recents | Chat — streaming + files | Voice — press to talk | Sessions — all platforms | Settings — pairing | Usage & prefs |
|---|---|---|---|---|---|
| <img src="docs/screenshots/01-home.jpg" width="170"> | <img src="docs/screenshots/02-chat.jpg" width="170"> | <img src="docs/screenshots/03-voice.jpg" width="170"> | <img src="docs/screenshots/04-sessions.jpg" width="170"> | <img src="docs/screenshots/05-settings-connect.jpg" width="170"> | <img src="docs/screenshots/06-settings-usage.jpg" width="170"> |

## Features

### 💬 Chat, done right
- **Streaming replies** with Markdown + syntax-highlighted code, Telegram-style UX
- **Per-session model picker** — every model your server has, listed live (zero hardcoded
  models), with a Global toggle to set it server-wide; your choice sticks per session
- **Slash commands** (`/new`, `/stop`, `/model`…) with a type-to-filter sheet, built from your
  actual server commands
- **Retry any message** from its menu; long turns keep running server-side even if you leave
  the screen — come back and everything is already there
- **Context meter** above the input: live tokens used / window, straight from server truth
- **Swarm mode** — a per-session toggle in the chat header: for substantive multi-part work your
  agent orchestrates a real Kanban Swarm graph (parallel specialist workers → verifier →
  synthesizer) instead of doing it serially itself; simple asks are still answered normally.
  If your agent isn't configured for it yet, the app offers a one-tap install through
  [`hermes-mobile-plugin`](https://github.com/tawaresachin/hermes-mobile-plugin) — it creates the
  worker profile and enables the gateway dispatcher, so Swarm works without a laptop
- **Kanban** — your agent's task board, on the phone: open any board, create and assign tasks,
  follow subtasks and comments, and act on a card without a laptop

### 📁 Files
- Send photos/documents to your agent; receive its output as **downloadable file cards**
- In-app previews: images, multi-page PDF, Office docs, JSON/code — with safe fallback and
  "Open externally" for anything else
- One-tap **save to device** on every attachment

### 🎤 Voice
- **Press to talk** (Whisper STT on your server), replies spoken back (TTS)

### 🗂 Sessions
- **Always in sync** — the app auto-pulls every Hermes session (desktop, Telegram, CLI, other
  phones) on open and every 10s; titles, archive state and deletions mirror the server, with a
  provenance chip per session. Transcripts download lazily the first time you open a session,
  and you can reply straight into a desktop/Telegram conversation from your phone

### ⚙️ You own the server — from the phone
- **Settings:** connection card (URL/key/test, QR scan **camera or gallery**), chat text size,
  Token Optimizer (shorter replies), auto-approve tools, keep computer awake, dark theme
- **About:** app + agent versions with an update check that can actually **update Hermes Agent
  and restart the gateway** — remotely
- Crash reports upload themselves on next launch; "Share logs" ships the buffer

## Get started (3 steps)

1. On your computer: install [Hermes Agent](https://hermes-agent.nousresearch.com), then
   [`hermes-mobile-plugin`](https://github.com/tawaresachin/hermes-mobile-plugin) —
   `python3 -m pip install git+https://github.com/tawaresachin/hermes-mobile-plugin && hermes-mobile-plugin install`
   prints a QR (needs Python 3.10+). The install writes the API key, allows phone access,
   deploys and enables the plugin itself — `hermes plugins list` must say `enabled`.
2. On your phone: install the latest
   [Hermes Mobile APK](https://github.com/tawaresachin/hermes-mobile/releases).
3. App → Settings → **Connect with QR** → scan. URL, API key, and connection test configure
   themselves.

Different network? Put both devices on [Tailscale](https://tailscale.com) (or any tunnel) — the
QR carries the address your phone can reach.

## Requirements

- Hermes Agent with `hermes-mobile-plugin` installed, gateway running (api_server, port 8642)
- Android 8.0+ (minSdk 26). Phone and server network-reachable (LAN / Tailscale / tunnel)

## Build from source

```bash
./gradlew :app:assembleDebug        # APK → app/build/outputs/apk/debug/
./gradlew :app:testDebugUnitTest    # 165 unit tests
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
./scripts/release.sh 0.0.48           # app only
./scripts/release.sh none 0.0.7       # plugin only
```

## Troubleshooting

| Symptom | Fix |
|---|---|
| QR scan says unreachable | Same Wi-Fi/Tailscale? Settings → Test; regenerate QR on the server with `hermes-mobile-plugin qr` |
| Files preview blank | Update the plugin (restart gateway after); tap ⋯ → Open externally |
| Connected but voice fails | Check the agent's STT/TTS providers work on the server first |
| App crashed | Relaunch (it self-reports); Settings → About → Share logs |

## License

MIT © 2026 Sachin Taware — see [LICENSE](LICENSE).
