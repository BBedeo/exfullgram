#!/usr/bin/env python3
"""Guard: low-power Chinese ROM background keep-alive uses non-wakeup alarm, quiet FGS, and OEM autostart."""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"


def read(rel: str) -> str:
    return (MAIN / rel).read_text(encoding="utf-8", errors="ignore")


def main() -> int:
    failures = []

    cfg = read("kotlin/app/exteraless/general/GeneralConfig.kt")
    if "OEGeneralBackgroundKeepAlive" not in cfg or "fun backgroundKeepAlive()" not in cfg:
        failures.append("GeneralConfig must expose backgroundKeepAlive config")

    manifest = read("AndroidManifest.xml")
    for pkg in (
        "com.miui.securitycenter",
        "com.coloros.safecenter",
        "com.oplus.battery",
        "com.oplus.safecenter",
        "com.oppo.safe",
        "com.vivo.permissionmanager",
        "com.iqoo.secure",
        "com.huawei.systemmanager",
        "com.meizu.safe",
        "com.transsion.phonemaster",
    ):
        if pkg not in manifest:
            failures.append(f"AndroidManifest <queries> missing OEM package {pkg}")

    loader = read("java/org/telegram/messenger/ApplicationLoader.java")
    for token in (
        "GeneralConfig.backgroundKeepAlive()",
        "AlarmManager.ELAPSED_REALTIME",
        "AlarmManager.INTERVAL_HALF_HOUR",
        "PendingIntent.getForegroundService",
        "Build.VERSION_CODES.O",
        "shouldRunPushService()",
        "syncPushConnections()",
    ):
        if token not in loader:
            failures.append(f"ApplicationLoader missing keep-alive requirement: {token}")

    conn = read("java/org/telegram/tgnet/ConnectionsManager.java")
    if "GeneralConfig.backgroundKeepAlive()" not in conn or "volatile Boolean pushConnectionEnabled" not in conn:
        failures.append("ConnectionsManager must honor GeneralConfig.backgroundKeepAlive() with volatile pushConnectionEnabled")

    svc = read("java/org/telegram/messenger/NotificationsService.java")
    for token in (
        "CHANNEL_ID_QUIET",
        "IMPORTANCE_MIN",
        "setSilent(!visible)",
        "Build.VERSION_CODES.O",
        "stopSelf()",
        "ApplicationLoader.shouldRunPushService()",
    ):
        if token not in svc:
            failures.append(f"NotificationsService missing quiet keep-alive requirement: {token}")

    ui = read("java/app/exteraless/settings/OpenExteraGeneralActivity.java")
    for token in (
        "bgKeepAliveRow",
        "romAutostartRow",
        "RomBackgroundHelper.openAutostartSettings",
        "|| position == romAutostartRow",
    ):
        if token not in ui:
            failures.append(f"OpenExteraGeneralActivity missing UI wiring: {token}")

    for locale in ("values/strings_oe_general.xml", "values-ru-rRU/strings_oe_general.xml"):
        xml = read(f"res/{locale}")
        for key in ("OEGeneralBgKeepAlive", "OEGeneralBgKeepAliveNotif", "OEGeneralRomAutostart"):
            if key not in xml:
                failures.append(f"{locale} missing string {key}")

    for failure in failures:
        print("FAIL:", failure)
    if failures:
        return 1
    print("PASS: low-power Chinese ROM keep-alive invariants hold")
    return 0


if __name__ == "__main__":
    sys.exit(main())
