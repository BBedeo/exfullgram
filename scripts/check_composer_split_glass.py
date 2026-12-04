#!/usr/bin/env python3
"""With Liquid Glass on, the chat input bar is a header-glass pill plus separate glass circles.

The attach and mic buttons sit in their own glass circles right of the field pill; the pill edge
follows them on a spring. With Liquid Glass off the bar stays exactly as upstream draws it.
"""
import pathlib
import re
import sys

root = pathlib.Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
container = (root / "Components/chat/ChatInputViewsContainer.java").read_text(encoding="utf-8")
enter = (root / "Components/ChatActivityEnterView.java").read_text(encoding="utf-8")
chat = (root / "ChatActivity.java").read_text(encoding="utf-8")
errors = []


def need(text, snippet, message):
    if snippet not in text:
        errors.append(message)


need(container, "public void setSplitButtons(", "ChatInputViewsContainer: setSplitButtons is missing")
need(container, "SpringAnimation", "ChatInputViewsContainer: the pill edge must follow the buttons on a spring")
need(container, "setElasticPressProgress(", "ChatInputViewsContainer: pressed circles must use the elastic lens")
need(container, "LiquidGlassTuning.motionEnabled()", "ChatInputViewsContainer: jelly motion must respect the motion setting")
need(container, "addOnPreDrawListener(", "ChatInputViewsContainer: button animations must redraw the glass")

need(enter, "public boolean fillLiquidSplit(", "ChatActivityEnterView: fillLiquidSplit is missing")
need(enter, "public void setLiquidSplitButtons(", "ChatActivityEnterView: setLiquidSplitButtons is missing")
need(enter, "!audioVideoButtonContainerForbidden && !isMenuState && !liquidSplitButtons",
     "ChatActivityEnterView: the mic must not draw its blue disc on the glass circle")
need(enter, "!captionNearAttach && !recordShown && keepsAttachWhileTyping()",
     "ChatActivityEnterView: the attach circle must leave with the text unless 'keep the attach button' is on")
need(enter, "if (liquidSplitButtons) {\n            layoutParams.rightMargin += dp(",
     "ChatActivityEnterView: the text must stay inside the shorter pill")

split = re.search(r"liquidInputSplit = (.+?);", chat)
if not split or "LiquidGlassTuning.isActive()" not in split[1]:
    errors.append("ChatActivity: the split bar must be gated on LiquidGlassTuning.isActive()")
need(chat, "chatActivityEnterView.setLiquidSplitButtons(true);", "ChatActivity: the split bar is never enabled")
island = re.search(r"setInputIslandBubbleDrawable\((.+?)\);\n", chat, re.S)
if not island or "topPanelChatActivity" not in island[1] or "setHeaderGlassLens(true)" not in island[1]:
    errors.append("ChatActivity: the input pill must use the chat header's glass and lens")
elif "glassBackgroundDrawableFactory.create(chatInputViewsContainer, blurredBackgroundColorProvider)" not in island[1]:
    errors.append("ChatActivity: with Liquid Glass off the input pill must stay upstream")

if errors:
    print("Composer split glass check failed:")
    for error in errors:
        print(" -", error)
    sys.exit(1)
print("Composer split glass check passed")
