# Investigation report

**Question:** Can Swarm mode be re-introduced in the Hermes Mobile chat, backed by a real agent-side Kanban swarm configuration that the hermes-mobile-plugin installs when missing?

**Purpose:** The chat-header Swarm toggle was removed in commit 1ef0272; the user wants it back, working end-to-end, with the one-time server-side swarm configuration installed by the plugin.

**Done when:** Swarm toggle visible on every chat session with the original Hive icon; enabling it on an unconfigured agent installs the swarm configuration through the plugin; a real swarm graph is created and completed E2E; tests and release green

## What we looked at

- ChatScreen.kt (text)
- Hermes-Mobile-v0.1.39.apk (apk)
- classes.dex (raw-binary)
- config.yaml (text)
- kanban_swarm.py (text)
- swarm-board-final.json (text)
- swarm-status-now.json (text)
- swarm-status-preinstall.json (text)
- swarm-status-released.json (text)
- /Users/sachintaware/Documents/github/hermes-mobile
- /Users/sachintaware/Documents/github/hermes-mobile-plugin
- ~/.hermes/config.yaml
- ~/.hermes/plugins/hermes-mobile-plugin

## What we found

### Hermes Agent ships Kanban Swarm v1 natively: hermes_cli/kanban_swarm.py builds a planning root plus parallel specialist workers, a verifier and a synthesizer on the existing Kanban kernel, so no second scheduler is needed.

- **Confidence:** Seen it (observed)
- **Evidence:**
  - `ev_3c2178ea8b9f589cc444a8ac817b675fc974b05ceb29fbd4d1691a6675f929dc` — kanban_swarm.py: lines 1–40 of 300 (UTF-8). (path=/Users/sachintaware/.hermes/hermes-agent/hermes_cli/kanban_swarm.py)

### The plugin's POST /api/mobile/kanban/swarm/install created the swarm worker profile as a config+env clone of the active profile and reported ready=true with restart_required=false in 10s; a second call created nothing (created=[], already=[swarm]), proving idempotency.

- **Confidence:** Seen it (observed)
- **Evidence:**
  - `ev_3d3b8422764a6cd1721b543daa547958aa241373567cf861ca182e28a157a0b6` — swarm-status-now.json: lines 1–1 of 1 (UTF-8). (path=/tmp/swarm-status-now.json)

### Before the install the host was not swarm-ready: kanban was already on the api_server toolset and kanban.dispatch_in_gateway was already true, but the only profile on disk was default, so a card assigned to the swarm worker profile had no profile to spawn.

- **Confidence:** Seen it (observed)
- **Evidence:**
  - `ev_3a1128d47030dbf9d13d6158f9896d34f5eab89e515f530193bb344e2a1420c3` — config.yaml: lines 1–200 of 1017 (UTF-8). (path=/Users/sachintaware/.hermes/config.yaml)
  - `ev_c076b9cb177a42341697cf45c2c9a9ebbb2d7b5eda9ce668d18e6dade058cc0e` — swarm-status-preinstall.json: lines 1–1 of 1 (UTF-8). (path=/tmp/swarm-status-preinstall.json)

### The shipped release APK (Hermes-Mobile-v0.1.39.apk, sha256 e5c1d8e6…) contains both the SWARM_DIRECTIVE text and the two plugin route strings (/api/mobile/kanban/swarm, /install), so the feature is in the artifact and not only in source.

- **Confidence:** Seen it (observed)
- **Evidence:**
  - `ev_efc05280b389b52d8c9b9b7e4b619abb9e698d2781ebf1380917bd3b5173b092` — 5 strings match "SWARM MODE".
  - `ev_4ce33945a29a2708bfdd30a892c56e14c503cc09ab4312e6989980cefba73a9c` — 2 strings match "api/mobile/kanban/swarm".

### The chat header again carries the original per-session Swarm toggle: an icon-only IconButton with Icons.Filled.Hive, vertically centred between the weight spacer and Search, tinted HermesPrimary when ON — the exact placement removed in 1ef0272.

- **Confidence:** Seen it (observed)
- **Evidence:**
  - `ev_c6b9a7a1d93b0c161f3ab257d460628c2beec869ef426d15ba69557ec759a915` — ChatScreen.kt: lines 1861–1880 of 3376 (UTF-8). (path=/Users/sachintaware/Documents/github/hermes-mobile/app/src/main/java/com/hermes/mobile/ui/screens/chat/ChatScreen.kt)

### A real Kanban Swarm v1 graph ran end to end after the plugin's install: parallel worker cards (ocean salinity, river mineral transport) completed on the created 'swarm' profile, the verifier gated with a pass verdict, the synthesizer produced the artifact, and the app's own board route (/api/mobile/kanban/board) lists all five cards in the done column.

- **Confidence:** Seen it (observed)
- **Evidence:**
  - `ev_ebda79d169f082d62d719656328e0e6f8b7719d7daad8c5a0c7ee2b4e152373a` — swarm-board-final.json: lines 1–1 of 1 (UTF-8). (path=/tmp/swarm-board-final.json)

### The rebuilt release APK (00:34) carries the final logic, not the first draft: the neutral 'Swarm mode on, agent not ready' description and the corrected worker-title directive text are both present in classes.dex.

- **Confidence:** Seen it (observed)
- **Evidence:**
  - `ev_4cbb045f7cca208096933be7be79eced3be9454b48cb0056e1431e1fb105127e` — 1 strings match "agent not ready".
  - `ev_587472ad3cdbfbe30ce712f5565f035abf6bbe8d6721877d835180b5784f751e` — 1 strings match "worker TITLE is its whole brief".

### The published release APK v0.1.40 (downloaded from the GitHub release, sha256 matches SHA256SUMS) contains the swarm directive, the final 'agent not ready' toggle copy and the swarm install route, so the shipped artifact — not just the source tree — carries the feature.

- **Confidence:** Seen it (observed)
- **Evidence:**
  - `ev_8eee1ca6947be9a4a2fbc3cc46a647becf281bef04d3ce810d19ef4b237f0f85` — 1 strings match "SWARM MODE (ON for this session)".
  - `ev_f919846bc8b3ff316249024bd64840c8ad6d93de49ac3cf6f1b827c5405cbbff` — 1 strings match "agent not ready".
  - `ev_a405fe22f4c1d21ef43b7771d7db79f8fd4fa3d898614b8a6fe9cc36724f2990` — 1 strings match "/api/mobile/kanban/swarm/install".

### On the released stack the plugin reports the host swarm-ready: worker/verifier/synthesizer all resolve to the swarm profile, the kanban toolset is on the api_server platform, the gateway dispatcher is enabled, and a repeat install returns created=[] already=[swarm] with no restart needed — so the app's one-tap path is a no-op on a configured host.

- **Confidence:** Seen it (observed)
- **Evidence:**
  - `ev_c129214526177960731628237ce719a96648d13d75aa8956a0a62e3da5ead380` — swarm-status-released.json: lines 1–1 of 1 (UTF-8). (path=/tmp/swarm-status-released.json)

## Open questions

- Does the Swarm toggle render correctly on a real phone (icon alignment, dialog, restart dialog)? No Android device or emulator is adb-visible in this session, so only the build, unit tests, engine-free DEX string probes and the live gateway were verified. _(severity Medium, Open)_
  - would settle it: adb: install the next CI APK on a device and screenshot the chat header twice (Swarm OFF/ON) plus the setup dialog

## How this was done

- **Mode:** Clean room (nothing inside the original was read)
- **Engines:** builtin
- **Limitations:**
  - The file is read as text as it is stored: nothing is run, rendered or formatted, and text a program builds or downloads while it runs isn't here.
  - only strings stored in the file are searched (absence is not proof)

## Handoff

SHIPPED AND VERIFIED. App v0.1.40: tag on branch feat/terminal-vt-emulator (commit 008c1e6), CI release.yml success, GitHub release has signed APK + SHA256SUMS(+.asc), downloaded APK's sha256 matches and its classes.dex carries the swarm directive, the 'agent not ready' copy and the /api/mobile/kanban/swarm/install route. Plugin v0.0.46: tagged at e91218a (after deleting release.sh's premature tag and re-running auto-tag.yml, which built the wheel/sdist, attached them to the GitHub release and dispatched PyPI — pypi.org now serves 0.0.46). Deployed plugin dir == plugin commit e91218a (stopgap file removed, stashes restored; stash list empty).

FEATURE: chat header Swarm toggle (Icons.Filled.Hive IconToggleButton) -> per-session pref session_swarm:<id> -> RunController sends TurnText.buildInstructions(applyTerse, api.isSwarmUsable(id)); SwarmGate drops the directive only when the host is KNOWN not-live. Readiness from plugin GET /api/mobile/kanban/swarm; POST .../install creates the 'swarm' profile (config+env clone, no_alias), enables the api_server kanban toolset and dispatch_in_gateway; all three roles use 'swarm'. Live swarm ran end-to-end: peers t_c5ca1176/t_51d1d0da -> verifier t_bf061561 (gate pass) -> synthesizer t_3f27d11d, all five cards done on the board the app reads.

NEXT (all optional): (1) on-device visual check when a phone is adb-visible (unk_b06ddc7597e34b3d); (2) the plugin's pre-existing CI failure (test_pty_routes::test_spawned_process_default_dir_is_runtime_home on macos-latest) still red and blocks no release; (3) commit the uncommitted learning-graph WIP in ~/Documents/github/hermes-mobile-plugin (it now blocks scripts/release.sh's clean-tree gate); (4) app main is behind the feature branch — merge when desired.

TRAPS: release.sh positional args <app|none> <plugin|none>; a plugin bump needs a clean plugin tree AND its own auto-tag.yml to create the tag — release.sh's tag makes auto-tag skip and then no wheel/release/pypi exists (fixed here by deleting the tag and running gh workflow run auto-tag.yml). release.sh's deploy step copies src/*.py into the deployed plugin, which resurrects undeployed stopgap files — redeploy from the commit instead. 'hermes gateway restart' can return with api_server parked on port 8642 — restart once more and recheck /health. Kotlin tests: ./gradlew testDebugUnitTest; plugin tests need PYTHONPATH=<agent site-packages>:<dotenv dir from the uv cache>. Cards on 'default' can stall silently while the gateway serves chats; use 'swarm' and hermes pause/resume around dispatch-sensitive deploys.

