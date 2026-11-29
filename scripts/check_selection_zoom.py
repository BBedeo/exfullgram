#!/usr/bin/env python3
"""Guard: selection zoom setting, live preview and smooth ChatActivity zoom."""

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
        'addConfig("OEChatsSelectionZoom", ConfigItem.configTypeBool, false)',
        'addConfig("OEChatsSelectionZoomScale", ConfigItem.configTypeInt, 78)',
        "fun isSelectionZoomEnabled(): Boolean",
        "fun selectionZoomScaleFactor(): Float",
    ):
        if needle not in config:
            failures.append(f"ChatsConfig.kt missing `{needle}`")

    preview = read("java/app/exteraless/chats/SelectionZoomPreviewCell.java")
    for needle in ("SeekBarView", "ChatsConfig.selectionZoomScale", "PreviewCanvasView", "updateFromConfig()"):
        if needle not in preview:
            failures.append(f"SelectionZoomPreviewCell.java missing `{needle}`")

    settings = read("java/app/exteraless/settings/OpenExteraChatsActivity.java")
    for needle in (
        "TYPE_SELECTION_ZOOM_PREVIEW",
        "selectionZoomRow",
        "selectionZoomPreviewRow",
        "SelectionZoomPreviewCell",
    ):
        if needle not in settings:
            failures.append(f"OpenExteraChatsActivity.java missing `{needle}`")

    chat = read("java/org/telegram/ui/ChatActivity.java")
    for needle in (
        "selectionZoomLayoutScale",
        "updateSelectionZoom(true);",
        "updateSelectionZoom(false);",
        "applySelectionZoomTransform()",
        "chatListView.setClipBounds(null)",
        "canvas.scale(selectionZoomScale, selectionZoomScale,",
    ):
        if needle not in chat:
            failures.append(f"ChatActivity.java missing `{needle}`")

    if failures:
        for failure in failures:
            print(f"FAIL: {failure}")
        return 1
    print("PASS: selection zoom config, preview and ChatActivity animation are wired")
    return 0


if __name__ == "__main__":
    sys.exit(main())
