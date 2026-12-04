# Settings Migration Across Signing Key Changes

> Currently not needed: releases are built with the `release.keystore` (`CN=ExFullGram`) and install
> cleanly in-place. This mechanism is kept in the codebase in case of a future signing key rotation;
> the version numbers below (`1.3.99`, `1.4.N`) are illustrative examples.

Android rejects in-place APK upgrades when the signing certificate changes, so moving between keys
requires exporting settings, uninstalling the old build, and restoring them after installing the new one.

## What Is Migrated

`ExFullGram-settings-<date>.json` written to the public `Downloads` directory
(`app.exteraless.backup.MigrationBackup`):

- `nkmrcfg`, `mainconfig`, `themeconfig`, and favorite stickers via `SettingsBackupHelper`
  (covering `NekoConfig`, `NaConfig`, ExFullGram settings, presets, ghost lists, local names, etc.).
- Mod preference files matched by filename prefix (`exfullgram_`, `exteraless_`, `oe_`, `neko...`,
  `video_external_subtitles`), covering per-account profiles and notifications. Excluded keys are
  listed in `MOD_PREFS_DENY`.

Excluded intentionally: Telegram sessions, app lock passcode, API keys/tokens (since the export resides
in shared `Downloads`), Test Mode state, plugin binaries/state, fonts, icons, wallpapers, and themes.

## Release Procedure

1. Transitional release (old signing key, e.g. `1.3.99`): add `<!-- exfullgram:backup -->` to the
   release notes. The in-app update sheet will show a "Back up your settings" card.
2. Re-signed release (new key): include `<!-- exfullgram:resign -->` in the release notes and bump
   the version line (`exFullNewKeyBaseCommits` in `TMessagesProj/build.gradle`). Older installs will
   present a 3-step migration sheet: export backup, download APK to `Downloads`, uninstall old app.
   Keep the marker in subsequent releases until users have migrated so older versions do not fail with
   a signature conflict.
3. A fresh install with no logged-in accounts automatically scans `Downloads` and offers to restore
   settings (`RestoreBackupSheet`), with a manual file picker fallback.

Markers are standard HTML comments and are stripped from rendered release notes. Verification script: `scripts/check_migration.py`.
