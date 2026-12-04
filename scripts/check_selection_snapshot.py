#!/usr/bin/env python3
"""Static checks for the «Снимок» (snapshot of selected messages) feature.

Verifies wiring only; it is NOT a substitute for a build or a look on a device.
"""
from pathlib import Path
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
RES = ROOT / "TMessagesProj/src/main/res"

chat = (JAVA / "org/telegram/ui/ChatActivity.java").read_text(encoding="utf-8")
sheet = (JAVA / "app/exteraless/chats/SelectionSnapshotSheet.java").read_text(encoding="utf-8")

checks = {
    "Selection bar has the snapshot icon":
        "addItemWithWidth(nkactionbarbtn_snapshot" in chat,
    "Overflow menu has the snapshot item for a full bar":
        "addSubItem(nkbtn_snapshot" in chat,
    "Icon-or-overflow choice runs before the overflow visibility is computed":
        "updateActionModeSnapshotButton();" in chat
        and chat.index("private void updateActionModeOtherButton()") < chat.index("updateActionModeSnapshotButton();")
        < chat.index("actionModeOtherItem.getVisibleSubItemsCount()"),
    "Both entry points open the snapshot":
        "id == nkactionbarbtn_snapshot || id == nkbtn_snapshot" in chat
        and "SelectionSnapshotSheet.show(" in chat,
    "Snapshot ids do not collide":
        chat.count("= 2060;") == 1 and chat.count("= 2061;") == 1,
    "Real ChatMessageCells on the chat wallpaper":
        "new ChatMessageCell(" in sheet and "getBackgroundImage()" in chat and "drawWallpaper(" in sheet,
    "Shared wallpaper bounds are restored":
        "copyBounds(savedBounds)" in sheet and "setBounds(savedBounds)" in sheet,
    "Bitmap size is capped and OOM is reported, not thrown":
        "MAX_PIXELS" in sheet and "bitmapScale(" in sheet and "catch (Throwable" in sheet,
    "Copy goes through the FileProvider clipboard helper":
        "MessageHelper.addFileToClipboard(" in sheet and "getCacheDir()" in sheet,
    "PNG is written off the UI thread":
        "Utilities.globalQueue.postRunnable" in sheet,
    "No network or Test-only branch (pure UI, same in Test Mode)":
        "DemoBackend" not in sheet and "ConnectionsManager" not in sheet,
}

for directory in ("values", "values-ru-rRU"):
    xml = ET.parse(RES / directory / "strings_oe_chats.xml")
    found = {x.attrib.get("name") for x in xml.findall("string")}
    checks[f"Strings in {directory}"] = {
        "OEMessagesSnapshot", "OEMessagesSnapshotCopied", "OEMessagesSnapshotFailed"} <= found

# bitmapScale(): same formula as in Java, checked on a long selection
MAX_PIXELS = 8_000_000
def bitmap_scale(w, h):
    return 1.0 if w * h <= MAX_PIXELS else (MAX_PIXELS / (w * h)) ** 0.5
assert bitmap_scale(1080, 2000) == 1.0
assert int(1080 * bitmap_scale(1080, 40000)) * int(40000 * bitmap_scale(1080, 40000)) <= MAX_PIXELS

failed = [name for name, ok in checks.items() if not ok]
for name, ok in checks.items():
    print(f"{'PASS' if ok else 'FAIL'}: {name}")
if failed:
    raise SystemExit(f"{len(failed)} selection-snapshot checks failed")
