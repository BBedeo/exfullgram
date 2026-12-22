#!/usr/bin/env python3
"""Guards the chat header menus: the title's hold menu, the ring a menu pours back into, search from that menu."""
import pathlib
import sys

JAVA = pathlib.Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
errors = []


def need(name, *needles):
    text = (JAVA / name).read_text(encoding="utf-8")
    errors.extend(f"{name}: missing {needle}" for needle in needles if needle not in text)


# the title reaches under the status bar: its menu starts below it, the copy of the title stays where the title is
need("Components/ButtonGrowPopup.java",
     "if (buttonRect.top < statusBar && buttonRect.bottom > statusBar) {",
     "iconShift = cy - buttonRect.centerY();",
     "rect.centerY() + iconShift - h / 2f")
# a menu pours back into the pill at rest, not into the one swollen by the finger that opened it
need("ActionBar/ActionBar.java", "glassMenuLastRect.set(menuLeft, menuTop, menuRight, menuBottom);",
     "out.set(glassMenuLastRect);")
if "out.set(glassDrawableMenu.getBounds());" in (JAVA / "ActionBar/ActionBar.java").read_text(encoding="utf-8"):
    errors.append("ActionBar: the menu must not take the pressed bounds of the pill")
# while a menu holds the pill it still follows the buttons: a frozen rect hid the search button and then popped it in
if (JAVA / "ActionBar/ActionBar.java").read_text(encoding="utf-8").count(
        "glassMenuLastRect.set(menuLeft, menuTop, menuRight, menuBottom);") < 2:
    errors.append("ActionBar: the pill rect must keep updating while the menu overlay holds the pill")
# search hides the title, so the menu that grew from it goes at once and does not pour back over the field
need("Components/ChatAvatarContainer.java", "options.dismissNow();\n                    openSearch();")
need("Components/ItemOptions.java", "public void dismissNow() {", "actionBarPopupWindow.dismiss(false);")
# the header stays visible under an open menu: the captures of the glass have only the content of the screen
need("../utils/glass/source/GlassSourceCrossfade.java", "public void setHeader(", "header.capture(c, headerPosition);")
need("ChatActivity.java", "menuSource.setHeader(", "child == topPanelLayout")
need("DialogsActivity.java", "menuSource.setHeader(")
need("ProfileActivity.java", "buttonsGlass.menuSource.setHeader(")
need("../utils/glass/BaseFragmentSimpleGlass.java", "menuGlassSource.setHeader(")
# the mute menu: one timed row, its picker has the times; the last picked times came twice when they were the same
if "muteForLastSelected" in (JAVA / "Components/ChatNotificationsPopupWrapper.java").read_text(encoding="utf-8"):
    errors.append("ChatNotificationsPopupWrapper: no quick rows of the last picked times")

if errors:
    sys.exit("\n".join(errors))
print("Title menu: OK")
