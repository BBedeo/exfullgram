#!/usr/bin/env python3
"""Guard: round-video camera flip GPU transition, settings preview, and search wiring."""

from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"


def read(rel: str) -> str:
    path = MAIN / rel
    if not path.exists():
        raise FileNotFoundError(f"missing {path}")
    return path.read_text(encoding="utf-8", errors="ignore")


def main() -> int:
    failures: list[str] = []

    config = read("kotlin/app/exteraless/chats/ChatsConfig.kt")
    for needle in (
        'addConfig("OEChatsRoundVideoFlipTransition", ConfigItem.configTypeInt, 0)',
        'addConfig("OEChatsRoundVideoFlipDuration", ConfigItem.configTypeInt, 380)',
        "fun roundVideoFlipTransitionMode(): Int",
        "fun roundVideoFlipDurationMs(): Int",
    ):
        if needle not in config:
            failures.append(f"ChatsConfig.kt missing `{needle}`")

    for res_rel in ("res/values/strings_oe_chats.xml", "res/values-ru-rRU/strings_oe_chats.xml"):
        res = read(res_rel)
        for key in (
            "OEChatsRoundVideoFlipTransition",
            "OEChatsRoundVideoFlipOff",
            "OEChatsRoundVideoFlipBlur",
            "OEChatsRoundVideoFlipMix",
            "OEChatsRoundVideoFlipZoom",
            "OEChatsRoundVideoFlipDuration",
        ):
            if f'name="{key}"' not in res:
                failures.append(f"{res_rel} missing `{key}`")

    preview = read("java/app/exteraless/chats/RoundVideoFlipPreviewCell.java")
    for needle in (
        "PreviewCircleView",
        "SeekBarView",
        "ChatsConfig.roundVideoFlipDuration",
        "updateFromConfig()",
    ):
        if needle not in preview:
            failures.append(f"RoundVideoFlipPreviewCell.java missing `{needle}`")

    settings = read("java/app/exteraless/settings/OpenExteraChatsActivity.java")
    for needle in (
        "TYPE_ROUND_VIDEO_FLIP_PREVIEW",
        "roundVideoFlipTransitionRow",
        "roundVideoFlipPreviewRow",
        "RoundVideoFlipPreviewCell",
    ):
        if needle not in settings:
            failures.append(f"OpenExteraChatsActivity.java missing `{needle}`")

    helper = read("java/tw/nekomimi/nekogram/helpers/SettingsHelper.java")
    if 'SEARCH_TITLE_ALIASES.put("OEChats:roundVideoFlipPreview", "OEChatsRoundVideoFlipDuration")' not in helper:
        failures.append("SettingsHelper.java missing OEChats:roundVideoFlipPreview alias")

    cam = read("java/org/telegram/ui/Components/InstantCameraView.java")
    for needle in (
        "flipTransitionProgram",
        "easeIosCubicBezier",
        "DO_FLIP",
        "DO_REINIT_MESSAGE",
        "onDrawEncoderFrame",
        "flipFromSurfaceIndex",
    ):
        if needle not in cam:
            failures.append(f"InstantCameraView.java missing `{needle}`")

    if failures:
        for failure in failures:
            print(f"FAIL: {failure}")
        return 1
    print("PASS: round-video flip GPU transition, preview and settings are wired")
    return 0


if __name__ == "__main__":
    sys.exit(main())
