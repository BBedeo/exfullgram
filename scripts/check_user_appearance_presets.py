#!/usr/bin/env python3
"""Static guard for user-saved appearance presets (UserAppearancePresets).

Presets are global (not per account profile) and must survive in-place updates, so they live
in their own SharedPreferences file and are never wiped on a version change. The Appearance
screen must expose save/import rows that settings search can find.
"""

from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"
STORE = MAIN / "kotlin/app/exteraless/appearance/UserAppearancePresets.kt"
BUILT_IN = MAIN / "kotlin/app/exteraless/appearance/AppearancePresets.kt"
SCREEN = MAIN / "java/app/exteraless/settings/OpenExteraAppearanceActivity.java"
PROFILES = MAIN / "java/app/exteraless/settings/AccountSettingsProfiles.java"
STRINGS = {
    "values/strings_oe_appearance.xml",
    "values-ru/strings_oe_liquid_glass.xml",
}
KEYS = [
    "OEAppearanceSaveUserPreset",
    "OEAppearanceImportUserPreset",
    "OEAppearanceUserPresetName",
    "OEAppearanceUserPresetDefaultName",
    "OEAppearanceUserPresetInfo",
    "OEAppearanceUserPresetSaved",
    "OEAppearanceUserPresetImported",
    "OEAppearanceUserPresetInvalid",
    "OEAppearanceUserPresetDeleteConfirm",
]

errors = []


def check(ok, message):
    if not ok:
        errors.append(message)


store = STORE.read_text(encoding="utf-8")
built_in = BUILT_IN.read_text(encoding="utf-8")
screen = SCREEN.read_text(encoding="utf-8")
profiles = PROFILES.read_text(encoding="utf-8")

# Storage: own prefs file, not the account-profile-swapped nkmrcfg, never cleared.
check('PREFS_FILE = "exfullgram_appearance_user_presets"' in store, "presets must use their own prefs file")
check('"nkmrcfg"' not in store and "getPreferences()" not in store,
      "presets must not be stored in nkmrcfg (account profiles would swap them)")
check(".clear()" not in store, "presets must never be cleared")
check("exfullgram_appearance_user_presets" not in profiles,
      "account profiles must not copy the global preset store")
check("BuildVars.BUILD_VERSION" not in store and "versionCode" not in store,
      "presets must not depend on the app version")

# Snapshot: cosmetic keys only, migration flags excluded, import sanitized.
check("AppearanceConfig.items()" in store, "snapshot must include all AppearanceConfig items")
for key in ("OEAppearanceTitleTextMigrated", "OEAppearanceM3PresetSyncV2", "OEAppearanceCustomFont"):
    check(f'"{key}"' in store, f"{key} must be excluded from presets")
for banned in ("UserConfig", "ConnectionsManager", "MessagesStorage", "AccountInstance"):
    check(banned not in store, f"presets must not touch {banned}")
check("sanitize(" in store and "FILE_FORMAT" in store, "imported files must be format-checked and sanitized")
check("MAX_FILE_BYTES" in store, "import must cap the file size")

# Shared refresh path with built-in presets.
check("fun refreshAppearance()" in built_in, "AppearancePresets.refreshAppearance() must exist")
check("AppearancePresets.refreshAppearance()" in store, "user presets must reuse the built-in refresh tail")

# Screen wiring and search rows.
for row in ("saveUserPreset", "importUserPreset"):
    check(f'addRow("{row}")' in screen, f'Appearance screen must add row "{row}"')
check("UserAppearancePresets.list()" in screen, "preset picker must list user presets")
check("UserAppearancePresets.currentName()" in screen, "selected-preset row must show a matching user preset")
check(all(s in screen for s in ("options.openSwipeback(actions)", "UserAppearancePresets.rename(",
                                "UserAppearancePresets.share(", "confirmDeleteUserPreset(preset)")),
      "user presets need a hold menu (rename/share/delete)")
check("REQUEST_CODE_IMPORT_PRESET" in screen, "import must go through the document picker")

for rel in sorted(STRINGS):
    names = {e.attrib.get("name"): (e.text or "") for e in ET.parse(MAIN / "res" / rel).getroot().findall("string")}
    for key in KEYS:
        check(names.get(key), f"{rel}: missing string {key}")
    check("%1$d" in names.get("OEAppearanceUserPresetDefaultName", ""), f"{rel}: default name needs %1$d")
    for key in ("OEAppearanceUserPresetSaved", "OEAppearanceUserPresetImported", "OEAppearanceUserPresetDeleteConfirm"):
        check("%1$s" in names.get(key, ""), f"{rel}: {key} needs %1$s")

# Settings search resolves <prefix><Key> -> OEAppearanceSaveUserPreset / OEAppearanceImportUserPreset.
check(re.search(r'getSearchPrefix\(\)\s*\{\s*return "OEAppearance";', screen) is not None,
      "Appearance search prefix changed; update the string names")

if errors:
    for e in errors:
        print("FAIL:", e)
    sys.exit(1)
print("OK: user appearance presets")
