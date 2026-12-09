#!/usr/bin/env python3
"""Header buttons on the chat list fade in and out, and the glass pill around them narrows along with the fade.

Bare booleans made the downloads and lock buttons pop in one frame, and the pill only shrank once a faded
button went GONE, so it stayed wide and empty for a moment.
"""
import pathlib
import sys

ui = pathlib.Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
dialogs = (ui / "DialogsActivity.java").read_text(encoding="utf-8")
menu = (ui / "ActionBar/ActionBarMenu.java").read_text(encoding="utf-8")
errors = []
for needle in ("final float factor0 = animatorDownloadsItemVisible.getFloatValue();",
               "final float factor0 = animatorPasscodeItemVisible.getFloatValue();",
               "item.pillWidthFollowsAlpha = true;",
               "actionBar.checkMenuItemsWidth();"):
    if needle not in dialogs:
        errors.append(f"DialogsActivity: missing {needle}")
for item in ("optionsItem", "passcodeItem", "downloadsItem", "speedItem", "searchItem"):
    if f"FragmentFloatingButton.setAnimatedVisibility({item}, factor);" in dialogs:
        errors.append(f"DialogsActivity: {item} must fade through setHeaderItemVisibility so the pill follows it")
if "pillWidthFollowsAlpha" not in menu or "leftmost.getWidth() * (1f - leftmost.getAlpha())" not in menu:
    errors.append("ActionBarMenu: getItemsWidth must count a fading item by its alpha")

# back from a chat, the stories row animates under glass motion instead of jumping the list
if "updateStoriesVisibility(app.exteraless.appearance.LiquidGlassTuning.isActive()" not in dialogs:
    errors.append("DialogsActivity: onResume must animate the stories row under glass motion")

if errors:
    print("Header item fades check failed:")
    for e in errors:
        print(" -", e)
    sys.exit(1)
print("Header item fades check passed")
