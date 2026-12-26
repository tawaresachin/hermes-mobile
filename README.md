# Hermes Mobile

<p align="center">
<img src="https://img.shields.io/github/v/tag/tawaresachin/hermes-mobile?label=version&color=blue&style=for-the-badge" alt="version">
<img src="https://img.shields.io/badge/Android-8.0%2B-green?style=for-the-badge&logo=android&logoColor=white" alt="android">
<img src="https://img.shields.io/badge/License-MIT-brightgreen?style=for-the-badge" alt="MIT">
<img src="https://img.shields.io/badge/works%20with-Hermes%20Agent-orange?style=for-the-badge" alt="hermes agent">
</p>

Hermes Mobile is an Android app for your [Hermes Agent](https://hermes-agent.nousresearch.com). It connects straight to the gateway on your computer or phone (default port 8642), so you can chat, send voice notes and files, and manage the server from your phone. Everything stays between the app and your gateway: there is no cloud relay, no bridge server, and no account to create.

You pair it by scanning one QR code. It works with Hermes Agent on Windows, macOS, Linux, and Termux.

## Download

[**⬇ Latest APK**](https://github.com/tawaresachin/hermes-mobile/releases/latest) ·
[all releases](https://github.com/tawaresachin/hermes-mobile/releases)

One signed APK supports every Android 8+ device. Download it, open it, allow installs from unknown sources once, then pair it with the QR code from your server.

The in-app updater checks the APK's SHA-256 against `SHA256SUMS` from the same GitHub release. A detached GPG signature, `SHA256SUMS.asc`, is also published for manual checks; its key is in the [plugin repo](https://github.com/tawaresachin/hermes-mobile-plugin/blob/main/docs/hermes-release-public-key.asc). The app itself does not verify the GPG signature.

## A look at the app

<p align="center">
<img src="docs/assets/hermes-mobile-demo.gif" width="260" alt="Hermes Mobile walkthrough: home, sessions, and settings">
</p>

<table align="center">
  <tr>
    <td align="center"><img src="docs/screenshots/01-home.jpg" width="200" alt="Home: status and recents"><br><sub>Home: status &amp; recents</sub></td>
    <td align="center"><img src="docs/screenshots/02-chat.jpg" width="200" alt="Chat: replies and files"><br><sub>Chat: replies &amp; files</sub></td>
    <td align="center"><img src="docs/screenshots/03-voice.jpg" width="200" alt="Voice: press to talk"><br><sub>Voice: press to talk</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/04-sessions.jpg" width="200" alt="Sessions: everywhere"><br><sub>Sessions: everywhere</sub></td>
    <td align="center"><img src="docs/screenshots/05-settings-connect.jpg" width="200" alt="Settings: pairing"><br><sub>Settings: pairing</sub></td>
    <td align="center"><img src="docs/screenshots/06-settings-usage.jpg" width="200" alt="Usage and preferences"><br><sub>Usage &amp; preferences</sub></td>
  </tr>
</table>

## Features

### Chat

- Replies stream in with Markdown and syntax-highlighted code, using a Telegram-style interface.
- The model picker lists the models your server actually has, with a Global toggle to change it server-wide. Each session remembers its own choice.
- Slash commands such as `/new`, `/stop`, and `/model` come from your server, with a searchable sheet you filter by typing.
- Retry any message from its menu. Long turns keep running on the server if you leave the screen; when you come back, the result is waiting.
- A context meter above the input shows live token usage and window size from the server.
- **Swarm mode** is a per-session toggle in the chat header. For larger, multi-part tasks, the agent can run a Kanban Swarm graph (parallel workers, then a verifier and synthesizer) instead of working serially. Simple questions still get normal answers. If your agent is not configured for Swarm yet, the app can install [`hermes-mobile-plugin`](https://github.com/tawaresachin/hermes-mobile-plugin) with one tap. The plugin creates the worker profile and enables the gateway dispatcher so Swarm works without a laptop.
- **Kanban** puts the agent's task board on your phone. Open a board, create and assign tasks, follow subtasks and comments, and work on cards without going back to a computer.

### Files

- Send photos or documents to the agent, and receive its output as downloadable file cards.
- Preview images, multi-page PDFs, Office files, JSON, and code inside the app. Anything else opens with your device's external app.
- Save any attachment to your device with one tap.

### Voice

- Press to talk using Whisper speech-to-text on your server, and hear replies spoken back with text-to-speech.

### Sessions

- The app stays synced with all your Hermes sessions from desktop, Telegram, CLI, and other phones. It refreshes when you open it and every 10 seconds.
- Titles, archive state, and deletions match the server, and each session shows where it came from.
- Transcripts download the first time you open a session. You can reply directly into a desktop or Telegram conversation from your phone.

### Server controls

- **Settings** has the connection card (URL, key, test, QR scan from camera or gallery), chat text size, Token Optimizer for shorter replies, auto-approve tools, keep-awake, and dark theme.
- **About** shows app and agent versions. Its update check can update Hermes Agent and restart the gateway from your phone.
- Crash reports upload on the next launch, and "Share logs" sends the current log buffer.

## Get started

1. On your computer, install [Hermes Agent](https://hermes-agent.nousresearch.com) and then [`hermes-mobile-plugin`](https://github.com/tawaresachin/hermes-mobile-plugin):
   ```bash
   python3 -m pip install git+https://github.com/tawaresachin/hermes-mobile-plugin && hermes-mobile-plugin install
   ```
   The plugin needs Python 3.10+. Its installer writes the API key, allows phone access, deploys and enables the plugin, then shows a QR code. Check that `hermes plugins list` says `enabled`.
2. On your phone, install the latest [Hermes Mobile APK](https://github.com/tawaresachin/hermes-mobile/releases).
3. Open Settings in the app, choose **Connect with QR**, and scan the code. The URL, API key, and connection test set themselves up.

If your phone and server are on different networks, put both on [Tailscale](https://tailscale.com) or another tunnel. The QR code contains an address your phone can reach.

## Requirements

- Hermes Agent with `hermes-mobile-plugin` installed, and the gateway running (`api_server` on port 8642).
- Android 8.0+ (minSdk 26).
- A network path between your phone and server, such as the same Wi-Fi, Tailscale, or a tunnel.

## Build from source

```bash
./gradlew :app:assembleDebug # APK in app/build/outputs/apk/debug/
./gradlew :app:testDebugUnitTest # 165 unit tests
```

You need JDK 17+, Android SDK 35, Kotlin, and Jetpack Compose (Material 3). The app uses a single Activity, MVVM, OkHttp + SSE to the gateway, and a Room cache. There is no third-party backend.

## Versioning and releases

The app and plugin are separate products and version independently. [`scripts/release.sh`](scripts/release.sh) is the only supported way to bump a version. It updates `versionName` and the derived `versionCode` (or the plugin's `plugin.yaml` and `pyproject.toml`), tags `vX.Y.Z` in the right repo, pushes, syncs the deployed plugin copy, and verifies the version contract with `scripts/check_versions.sh`. That check also runs as a pre-commit hook.

Pushing a tag publishes the app automatically: CI builds the release-signed APK, GPG-signs `SHA256SUMS`, and creates the GitHub release (`release.yml`). The in-app updater checks SHA-256 against `SHA256SUMS` from the same release. To confirm the GPG signature, verify `SHA256SUMS.asc` yourself. The signing key exists only in the repo secrets `GPG_PRIVATE_KEY` and `GPG_PASSPHRASE`; it is never kept on a developer machine or in a file.

```bash
./scripts/release.sh 0.0.48 # app only
./scripts/release.sh none 0.0.7 # plugin only
```

## Troubleshooting

| Symptom | What to try |
|---|---|
| QR scan says the server is unreachable | Confirm both devices are on the same Wi-Fi or Tailscale. Run Settings → Test. Regenerate the QR code on the server with `hermes-mobile-plugin qr`. |
| File previews are blank | Update the plugin and restart the gateway. Then tap ⋯ → Open externally. |
| Connected, but voice fails | Check that the agent's STT and TTS providers work on the server. |
| The app crashed | Relaunch it (it reports the crash on its own). For more detail, open Settings → About → Share logs. |

## License

MIT © 2026 Sachin Taware. See [LICENSE](LICENSE).
