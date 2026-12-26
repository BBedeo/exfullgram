<div align="center">

<img src="assets/logo.png" width="128" alt="ExFullGram">

# ExFullGram

> **Unofficial fork of exteraless. Not affiliated with the original exteraless developers.**
>
> For bug reports, feature requests, and support, please use [GitHub Issues](https://github.com/BBedeo/exfullgram/issues) — do not contact upstream developers.

Open-source Android Telegram client with a permission-gated plugin runtime and a unified Liquid Glass UI engine.

[![Latest Release](https://img.shields.io/github/v/release/BBedeo/exfullgram?style=flat-square)](https://github.com/BBedeo/exfullgram/releases/latest)
[![License](https://img.shields.io/github/license/BBedeo/exfullgram?style=flat-square)](LICENSE)
![Platform](https://img.shields.io/badge/Platform-Android%20%C2%B7%20arm64--v8a%20%2F%20x86__64-2ea44f?style=flat-square)
![Stack](https://img.shields.io/badge/Stack-Java%20%C2%B7%20C%2B%2B%20%C2%B7%20Python%203.11-536dfe?style=flat-square)

</div>

---

## Overview & Why This Fork Exists

ExFullGram is a fork of **exteraless** / [NagramX](https://github.com/risin42/NagramX) built on top of Telegram for Android `13.2.1` (`com.exfullgram.app`, 64-bit `arm64-v8a` and `x86_64` only).

It reimplements exteraGram's plugin ecosystem and client customizations as fully open-source code, while adding two major architectural differences compared to upstream clients:

1. **Permission-gated plugin runtime**: upstream exteraGram executes third-party plugins with unrestricted access. ExFullGram enforces an explicit permission model — plugins declare required capabilities on the install sheet, denied calls fail quietly and are recorded in an activity log, and crash-isolation logic disables misbehaving plugins automatically.
2. **Unified Liquid Glass UI engine**: a custom optical surface and spring-animation layer (`LiquidGlassOptics`, `ElasticGlassPillRenderer`, `GlassMorph`) bringing refraction, specular rims, and pill morphing across headers, menus, composers, sliders, and media controls.

The project is under active daily development (`v1.4.x`) and battle-tested in everyday use. Some exteraGram features are still being ported — if something is missing, open an issue in [Issues](https://github.com/BBedeo/exfullgram/issues).

---

## Key Features & Improvements

### Plugin Runtime & Security
- **Broad exteraGram compatibility**: supports single-file `.plugin` scripts, `.elyx`/`.eaf` archives, DEX plugins, and Java method hooks (Xposed API) running on a custom Python 3.11 Chaquopy build.
- **Granular capability permissions**: network access, filesystem access, reading/sending messages, intents, preferences, method hooks, and native libraries. Unpermitted calls are blocked silently and logged.
- **Auditable activity log**: searchable and exportable per-plugin runtime log.
- **Crash protection & safe mode**: automatically disables any plugin that repeatedly crashes the client, and falls back to safe mode after repeated startup failures.
- **Backup & verification**: full export/import of installed plugins alongside their settings, plus a static AST verification and R8 mapping test suite over a plugin corpus ([`tests/`](tests/README.md)).

### Liquid Glass UI & Interaction Engine
- **Optical glass surfaces**: floating action bar pills, morphing overflow menus, glass swipe-back submenus, and glass dialog-selection headers (`LiquidGlassTuning`, `LiquidGlassEffect`, `LiquidGlassOptics`).
- **Adaptive glass composer**: capsule input bar with spring-animated attach and mic circles — the attach circle smoothly collapses while typing to expand the input field (configurable).
- **Interactive glass controls**: persistent Liquid Glass mini-player on the main screen, lens-style held thumbs on sliders/scrubbers, and optional lifted iOS-style message context menus.
- **Theme support**: Monet dynamic theming (including Inugram style), Material 3 surfaces, and classic themes.

### Messaging, Media & Privacy
- **Live Typing Previews**: optional real-time draft streaming in private chats using Telegram's official `sendMessageTextDraftAction`, with server flood-limit throttling (`1.2s` cooldown, burst caps) and automatic suppression in Ghost Mode ([details](docs/live-typing-preview.md)).
- **Message Snapshots**: select messages and render them into a clean image sheet (`SelectionSnapshotSheet`) to copy, send, or dismiss.
- **Ghost Mode & Message History**: configurable Ghost Mode and retention of deleted/edited messages with per-chat exceptions.
- **Round Video & Camera**: wide-angle camera initialization option, voice-reactive send button animation, and clean zoom bar layout above the FPS counter.
- **Media & Utilities**: Material 3 music player with synced lyrics and queue, custom AI provider replacement for Telegram's built-in editor and summaries, and QR login for secondary devices from the drawer.

### Self-Updating Release Flow
- **In-app GitHub updater**: `GitHubUpdater` tracks versioned `vX.Y.Z` releases (ignoring `ci-<sha>` commit build artifacts), downloads signed APKs via `FileProvider`, triggers the Android package installer, and relaunches into the updated build via `AppUpdateReceiver` ([details](docs/updates.md)).

---

## Quick Start & Installation

### Prebuilt APK
1. Download the latest release APK (`ExFullGram-v*.apk`) from the [Releases page](https://github.com/BBedeo/exfullgram/releases).
2. Install on a 64-bit Android device (`arm64-v8a` or `x86_64`).
3. Package ID is `com.exfullgram.app`, so it installs side-by-side without replacing official Telegram.

### Building from Source
Requirements on the build machine: **JDK 21**, **Android SDK** (with NDK and CMake), and **Python 3.11**.

1. Clone with submodules:

   ```bash
   git clone --recursive --shallow-submodules https://github.com/BBedeo/exfullgram.git ExFullGram
   ```

   If already cloned without submodules:

   ```bash
   git submodule update --init --recursive --depth=1
   ```

2. Obtain `TELEGRAM_APP_ID` and `TELEGRAM_APP_HASH` from [my.telegram.org](https://my.telegram.org/auth) and create `local.properties` in the repository root:

   ```properties
   TELEGRAM_APP_ID=<your_app_id>
   TELEGRAM_APP_HASH=<your_app_hash>
   ```

   If the system `python3` is not 3.11, specify the interpreter path:

   ```properties
   CHAQUOPY_BUILD_PYTHON=/usr/bin/python3.11
   ```

3. *(Optional)* Release signing: place `TMessagesProj/release.keystore` and add to `local.properties`:

   ```properties
   KEYSTORE_PASS=<store_password>
   ALIAS_NAME=<key_alias>
   ALIAS_PASS=<key_password>
   ```

   No keystore is tracked in git; without one, Gradle signs builds with the standard Android debug key.

4. *(Optional)* Replace `TMessagesProj/google-services.json` with your Firebase config (`com.exfullgram.app`) for push notifications, and optionally set `MAPS_API_KEY` or `GLYPH_API_KEY` in `local.properties` (and `BaseRemoteHelper.CHANNEL_METADATA_ID` for metadata updates).

5. Build the APK:

   ```bash
   ./gradlew :TMessagesProj:assembleDebug
   ```

   The Python runtime is compiled from `TMessagesProj/chaquopy` during the Gradle build.

**ABI selection:** `NATIVE_TARGET` accepts `arm64-v8a`, `x86_64` (single ABI, faster builds), empty / `universal` (both 64-bit ABIs), or `SKIP` (Java/resources only). 32-bit ABIs are not built.

### GitHub Actions CI
Configure two repository secrets and run the **Release Build** workflow:
- `LOCAL_PROPERTIES`: base64-encoded `local.properties` (`base64 -w0 local.properties`)
- `RELEASE_KEYSTORE`: base64-encoded keystore (`base64 -w0 TMessagesProj/release.keystore`); without it the workflow stops

---

## Project Documentation

- [In-App Updater & Release Pipeline](docs/updates.md)
- [Live Typing Previews](docs/live-typing-preview.md)
- [Settings Migration Across Signing Keys](docs/settings-migration.md)
- [Bot Privacy Spec](docs/bot-privacy.md)
- [Visual Design System](DESIGN_SYSTEM.md)
- [Plugin Corpus & R8 Verification Suite](tests/README.md)

---

## Upstream & Credits

ExFullGram is licensed under the **GNU General Public License v3.0** ([`LICENSE`](LICENSE)).

Pre-fork upstream git history is squashed at the fork point, while full attribution to the original projects and contributors whose work made this client possible lives here:

- **Base clients & upstream contributors**:
  - [Telegram for Android](https://github.com/DrKLO/Telegram) (`DrKLO` / Nikolai Kudashov, `xaxtix`, `dkaraush`, `thermatk`, `arm64v8a`, and contributors)
  - **exteraless** (`Huecoder`, `PoZorKino`, `avjx2d6`, `0CYBER`, and contributors)
  - [NagramX](https://github.com/risin42/NagramX) (`risin42`, `luvletter2333`, and contributors)
  - [Nagram](https://github.com/NextAlone/Nagram) (`NextAlone` and contributors)
  - [Nekogram](https://github.com/Nekogram/Nekogram) / NekoX (`nekohasekai`, `omg-xtao` / `xtaodada`, `NekoInverter`, `satouriko`, `tehcneko`, and contributors)
- **Design credits**: icons and visual assets inherited from exteraGram belong to their respective original authors.
- **Ecosystem inspiration & components**:
  - [exteraGram](https://github.com/exteraSquad/exteraGram)
  - [AyuGram](https://github.com/AyuGram/AyuGram4A)
  - [Cherrygram](https://github.com/arsLan4k1390/Cherrygram)
  - [Dr4iv3rNope](https://github.com/Dr4iv3rNope/NotSoAndroidAyuGram)
  - [Inugram](https://github.com/teidesu/inugram)
  - [Nekogram](https://github.com/Nekogram/Nekogram)
  - [OctoGram](https://github.com/OctoGramApp/OctoGram)
