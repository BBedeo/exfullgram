# ExFullGram Updates

How in-app updates work, what actually runs on the device, and how to publish a new build.

## On-Device Flow

1. On every `onResume`, `LaunchActivity.checkAppUpdate(false, null)` checks
   `BaseRemoteHelper.hasMetadataChannel()`. This fork has no metadata channel, so
   control always routes to `app.exteraless.updater.GitHubUpdater`.
2. `GitHubUpdater.check(false)` respects the configured channel (`NaConfig.autoUpdateChannel`:
   `Off` / `Releases` / `Beta`), a 6-hour throttle, and "Skip version" (`skipped_tag`).
3. The stable channel queries `GET /repos/BBedeo/exfullgram/releases/latest`, while beta
   queries the releases list. In both modes, **only tags formatted as `vX.Y.Z`** are considered:
   CI publishes a `ci-<sha>` prerelease on every commit using the runner's signing key,
   so it cannot be installed over a local/release build.
4. If the release is newer (`BuildVars.BUILD_VERSION_STRING`, then `/compare`, then
   `published_at`), `UpdateSheet` slides up from the bottom: the app name and version are
   assembled locally, and release notes are stripped of upstream branding.
5. Tapping "Update" downloads the APK into `cacheDir/updates` and hands it to the system
   package installer (`ACTION_VIEW` + `FileProvider ${applicationId}.provider`), after verifying
   `canRequestPackageInstalls()` so Android does not silently reject the prompt.
6. Once the package is replaced, Android broadcasts `ACTION_MY_PACKAGE_REPLACED` and
   `AppUpdateReceiver` relaunches the app into the new version. Starting with Android 10,
   the OS may block background activity launches (`Background activity launch blocked`),
   leaving the user on the system installer's "Open" button without throwing an exception
   (logged to logcat only). Relaunch is triggered only for updates initiated inside the app:
   `GitHubUpdater.install()` sets the `relaunch_after_update` flag, whereas manual APK
   installs from a file manager do not auto-relaunch.

## Why "Apply on the Fly" Is Not Possible

Android does not hot-swap loaded classes: ART holds `base.apk` in process memory, so new code
takes effect only after reinstalling the package and restarting the process. In addition, the
package signature is verified by the installer, and `resources.arsc` or native libraries cannot
be swapped live. Therefore, the system installer is required; the closest thing to an in-place update is auto-relaunching immediately after install (which is implemented). Live reloading
of **settings** (without new code) continues to work via `NaConfig`, `AppearancePresets.applyPreset()`,
and `PluginsController.restart()`.

## Preset-Aware Styling

`UpdateSheet` inherits its backdrop from `BottomSheet`, which selects one of three surface modes
(`LiquidGlassTuning.isActive()` -> Liquid Glass, `SheetSurfaceMode.isM3()` -> Material 3,
otherwise classic). Sheet contents read the same modes through `app.exteraless.appearance.SheetSurfaceMode`:
accent color (Material blue token in M3), card corner radius (`AppearanceConfig.sectionRadius()` in M3),
stroke (`outlineVariant` in M3, 0.6dp specular rim in Glass), 20/22/10dp button radii, and
progress track styling. Previously, the Material 3 preset did not enable M3 chrome because
`BottomSheet` required `GlassOutlineStyle.SOLID` while the preset sets `HIDDEN`.

## Publishing a Release

1. Build the release APK: `./gradlew :TMessagesProj:assembleRelease -x lint`
   (`TMessagesProj/build/outputs/apk/release/`).
2. The git tag must contain `X.Y.Z` — the release version is parsed from it. The APK version
   string is `1.<commits/100>.<commits%100>` from `git rev-list --count 6ba4739f1^..HEAD` (up to
   commit 376). Starting from commit 377, the **1.4** line uses `1.4.<commits-377>` via
   `exFullNewLineBaseCommits` in `TMessagesProj/build.gradle`; building with `COMMIT_ID` appends
   a commit suffix (`1.3.70-3f99855`). Only the first three numeric components are compared, so the
   tag must match `X.Y.Z` to avoid self-update loops or missed updates.
3. Create a non-`prerelease`, non-`draft` GitHub release and attach the `.apk` asset:

   ```bash
   curl -sS -X POST -H "Authorization: token $GITHUB_TOKEN" \
        -H "Accept: application/vnd.github+json" \
        https://api.github.com/repos/BBedeo/exfullgram/releases \
        -d '{"tag_name":"v1.3.70","name":"ExFullGram 1.3.70","prerelease":false,"draft":true}'
   curl -sS -X POST -H "Authorization: token $GITHUB_TOKEN" \
        -H "Content-Type: application/vnd.android.package-archive" \
        "https://uploads.github.com/repos/BBedeo/exfullgram/releases/<id>/assets?name=ExFullGram-v1.3.70(1631).apk" \
        --data-binary @'ExFullGram-v1.3.70(1631).apk'
   ```

   The asset filename mirrors Gradle's output (`ExFullGram-v<version>(<code>).apk`, with no ABI
   tag in the filename, so `pickAsset()` matches any `.apk`). Then `PATCH /releases/<id>` with
   `{"draft":false}` — drafts remain hidden from the in-app updater.
   The release body holds the notes in two languages: Russian first, then a line with the hidden
   marker `<!-- exfullgram:en -->`, then English. The GitHub page hides the marker and shows both
   parts. The app (`GitHubUpdater.pickLanguage`) shows the Russian part when its language is
   Russian and the English part otherwise. A body without the marker is shown whole, so older
   releases still read the same; when one part is empty, the other one is shown. Older APKs show
   both parts.
   Write notes for people, not developers: what changed for them, no code names, paths or dp.

   ```text
   • Свои пресеты оформления — …

   <!-- exfullgram:en -->
   • Your own appearance presets — …
   ```

4. Verify: `GET /repos/BBedeo/exfullgram/releases/latest` returns the new tag and `.apk` asset.
   On-device: Settings -> Check for updates (or profile menu item) -> Update sheet -> Update ->
   installer -> app relaunches into the new version (unless blocked by OS background-launch policy).

CI (`.github/workflows/release.yml`) builds an APK on every push and publishes a `ci-<sha>`
prerelease. It is never offered to the app as an update — it exists strictly as a build artifact.
`fetch-depth: 0` is required in the workflow; without full history `git rev-list` fails and the
APK falls back to the base Telegram version (`13.2.1/1261`), which appears newer than the fork.

## Device Verification Notes

- 2026-11-23, `ASER026102012465`, Android 14: build `1.3.71 (1632)` installed via the system
  installer; `dumpsys package com.exfullgram.app` confirms `versionName=1.3.71` and registered
  receiver `app.exteraless.updater.AppUpdateReceiver` with `MY_PACKAGE_REPLACED`; cold start
  completed with zero entries in `logcat -b crash`.
- Release `v1.3.71` published as standard release (non-`draft`, non-`prerelease`), and
  `GET /releases/latest` returns it with asset `ExFullGram-v1.3.71.1632.apk` (GitHub normalizes
  parentheses in asset names while preserving `.apk`, so `pickAsset()` resolves it by extension).
