#!/usr/bin/env python3
"""Static regression guards for ExFullGram Setup Wizard integration.

Verifies resource parity across all 7 locales, upgrade/migration gating,
LaunchActivity lifecycle & back-gesture ordering, Settings & deep-link wiring,
zero reflection, zero draw-path allocations in SetupWizardPreviewView, and
AccountSettingsProfiles isolation invariants.
"""
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
RES = ROOT / "TMessagesProj/src/main/res"
WIZARD_DIR = JAVA / "app/exteraless/wizard"

LOCALES = (
    "values",
    "values-ru-rRU",
    "values-uk-rUA",
    "values-ar",
    "values-es",
    "values-pl-rPL",
    "values-zh-rCN",
)


def read_src(rel: str) -> str:
    return (JAVA / rel).read_text(encoding="utf-8")


def parse_wizard_strings(locale_dir: str) -> tuple[list[str], set[str], list[str]]:
    path = RES / locale_dir / "exfullgram_wizard.xml"
    tree = ET.parse(path)
    names: list[str] = []
    empty: list[str] = []
    for elem in tree.getroot().findall("string"):
        name = elem.attrib.get("name", "")
        names.append(name)
        text = "".join(elem.itertext()).strip()
        if not text:
            empty.append(name)
    return names, set(names), empty


def main() -> int:
    failures: list[str] = []

    def check(name: str, ok: bool, detail: str = "") -> None:
        status = "PASS" if ok else "FAIL"
        print(f"{status}: {name}" + (f" ({detail})" if detail and not ok else ""))
        if not ok:
            failures.append(f"{name}: {detail}" if detail else name)

    # 1. 7-locale XML parity
    base_list, base_keys, base_empty = parse_wizard_strings("values")
    check("Default values/exfullgram_wizard.xml has unique non-empty strings",
          len(base_list) == len(base_keys) and not base_empty and len(base_keys) >= 80,
          f"count={len(base_list)} unique={len(base_keys)} empty={base_empty}")
    for loc in LOCALES[1:]:
        loc_list, loc_keys, loc_empty = parse_wizard_strings(loc)
        missing = sorted(base_keys - loc_keys)
        extra = sorted(loc_keys - base_keys)
        dups = len(loc_list) != len(loc_keys)
        check(f"Locale {loc}/exfullgram_wizard.xml matches default keys",
              not missing and not extra and not dups and not loc_empty,
              f"missing={missing[:5]} extra={extra[:5]} dups={dups} empty={loc_empty[:5]}")
    check("EFGSetupWizardTitle and Info exist in default locale",
          {"EFGSetupWizardTitle", "EFGSetupWizardTitleInfo"} <= base_keys)

    # 2. MigrationBackup isolation
    migration = read_src("app/exteraless/backup/MigrationBackup.java")
    check("MigrationBackup excludes exfullgram_setup_wizard from backup/restore",
          '"exfullgram_setup_wizard"' in migration)
    check("MigrationBackup marks migration restored",
          "SetupWizardPrefs.markMigrationRestored()" in migration)

    # 3. LaunchActivity lifecycle, back order, bar contrast, interrupt handling
    launch = read_src("org/telegram/ui/LaunchActivity.java")
    check("LaunchActivity bootstraps existing accounts on upgrade",
          "SetupWizardPrefs.bootstrapExistingAccountsOnUpgrade()" in launch)
    check("LaunchActivity wires SetupWizardController pause/resume/destroy",
          all(s in launch for s in (
              "SetupWizardController.onActivityPaused(this)",
              "SetupWizardController.onActivityResumed(this)",
              "SetupWizardController.onActivityDestroyed(this)",
              "SetupWizardController.dismissForInterrupt(this)",
              "SetupWizardController.dismissImmediate()",
          )))
    back_section = launch.split("public boolean onBackPressed(boolean invoked)", 1)[-1][:1200]
    passcode_idx = back_section.find("passcodeDialog != null")
    wizard_back_idx = back_section.find("SetupWizardController.onBackPressed(invoked)")
    check("LaunchActivity checks passcodeDialog strictly before SetupWizardController.onBackPressed",
          passcode_idx != -1 and wizard_back_idx != -1 and passcode_idx < wizard_back_idx,
          f"passcode_idx={passcode_idx} wizard_back_idx={wizard_back_idx}")
    check("LaunchActivity updates system bar colors when SetupWizardController is showing",
          "SetupWizardController.isShowing()" in launch and "SetupWizardController.isSurfaceLight()" in launch)
    check("LaunchActivity syncs drawer container after beforeAccountSwitch",
          "AccountSettingsProfiles.beforeAccountSwitch(currentAccount, account);" in launch
          and "syncDrawerContainerEnabled();" in launch
          and launch.index("AccountSettingsProfiles.beforeAccountSwitch(currentAccount, account);")
              < launch.index("syncDrawerContainerEnabled();", launch.index("AccountSettingsProfiles.beforeAccountSwitch(currentAccount, account);")))

    # 4. Login / Test / 2FA / Logout wiring
    login = read_src("org/telegram/ui/LoginActivity.java")
    demo = read_src("app/exteraless/demo/DemoBackend.java")
    tfa1 = read_src("org/telegram/ui/TwoStepVerificationSetupActivity.java")
    tfa2 = read_src("org/telegram/ui/TwoStepVerificationActivity.java")
    mc = read_src("org/telegram/messenger/MessagesController.java")

    check("LoginActivity notifies AccountSettingsProfiles.onAccountLoggedIn and marks wizard pending",
          "AccountSettingsProfiles.onAccountLoggedIn(currentAccount)" in login
          and "SetupWizardPrefs.markAccountPendingAfterLogin(currentAccount)" in login)
    check("DemoBackend.addTestAccount marks new Test account pending",
          "SetupWizardPrefs.markAccountPendingAfterLogin(free)" in demo)
    check("2FA activities invoke maybeShowSetupWizard",
          "maybeShowSetupWizard()" in tfa1 and "maybeShowSetupWizard()" in tfa2)
    check("MessagesController forgets Test wizard state before forgetSlot and handles all-logged-out",
          "SetupWizardPrefs.forgetAccount(testWizardId)" in mc
          and "AccountSettingsProfiles.onAllAccountsLoggedOut()" in mc
          and mc.index("AccountSettingsProfiles.idFor(currentAccount)") < mc.index("DemoBackend.forgetSlot(currentAccount)"))

    # 5. Manual Settings entry & Deep link
    other = read_src("app/exteraless/settings/OpenExteraOtherActivity.java")
    helper = read_src("tw/nekomimi/nekogram/helpers/SettingsHelper.java")
    check("OpenExteraOtherActivity exposes setupWizard row calling SetupWizardController.showManual",
          'addRow("setupWizard")' in other and "SetupWizardController.showManual(" in other)
    check("SettingsHelper indexes OEGeneral:setupWizard and handles exteraless/wizard deep link",
          '"OEGeneral:setupWizard", "EFGSetupWizardTitle"' in helper
          and '"wizard"' in helper
          and 'case "wizard":' in helper
          and "SetupWizardController.showManual(" in helper)

    # 6. Zero reflection inside app/exteraless/wizard/
    bad_reflection: list[str] = []
    for path in sorted(WIZARD_DIR.glob("*.java")):
        text = path.read_text(encoding="utf-8")
        for token in ("Class.forName", "getDeclaredField", "getDeclaredMethod", "setAccessible("):
            if token in text:
                bad_reflection.append(f"{path.name}:{token}")
    check("Zero reflection in app/exteraless/wizard/", not bad_reflection, str(bad_reflection))

    # 7. SetupWizardPreviewView uses frozen GlassMorphMath and avoids draw-path allocations
    preview = read_src("app/exteraless/wizard/SetupWizardPreviewView.java")
    check("SetupWizardPreviewView uses GlassMorphMath.springStep",
          "GlassMorphMath.springStep(" in preview)
    on_draw_idx = preview.find("protected void onDraw(")
    on_draw_body = preview[on_draw_idx:] if on_draw_idx != -1 else ""
    draw_allocs = re.findall(r"\bnew\s+(?:Paint|RectF|Rect|Path|LinearGradient|RadialGradient|Shader)\s*\(", on_draw_body)
    check("Zero Paint/RectF/Path/Gradient allocations in SetupWizardPreviewView.onDraw",
          not draw_allocs, str(draw_allocs))

    # 8. AccountSettingsProfiles & CloudSettingsHelper hardening
    profiles = read_src("app/exteraless/settings/AccountSettingsProfiles.java")
    cloud = read_src("tw/nekomimi/nekogram/helpers/CloudSettingsHelper.java")
    check("AccountSettingsProfiles supports batching, LiteMode mirror keys, and account lifecycle hooks",
          all(s in profiles for s in (
              "enableForNewAccount(",
              "onAccountLoggedIn(",
              "onAllAccountsLoggedOut(",
              "runBatched(",
              "__efg_lite_chat_blur",
              "__efg_lite_liquid_glass",
          )))
    check("CloudSettingsHelper skips auto-sync for Test accounts",
          "DemoBackend.isTestAccount(" in cloud)

    if failures:
        print(f"\n{len(failures)} setup-wizard check(s) failed.")
        return 1
    print("\nAll setup-wizard checks passed.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
