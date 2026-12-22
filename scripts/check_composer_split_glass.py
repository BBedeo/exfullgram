#!/usr/bin/env python3
"""With Liquid Glass on, the chat input bar is a header-glass pill plus a joined attach/mic glass capsule.

The attach and mic buttons share a single glass capsule right of the field pill with zero gap
between them; typing collapses attach while the capsule's left edge and pill edge follow on a
spring. With Liquid Glass off the bar stays exactly as upstream draws it.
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
need(container, "private float computeJoinedCapsule(", "ChatInputViewsContainer: attach and mic must render as one joined glass capsule")
need(container, "GlassMorphController.available()", "ChatInputViewsContainer: the liquid necks need the merge lens and motion on")
need(container, "sideButtons.endLiquid();", "ChatInputViewsContainer: side buttons must get their own glass back")
need(container, "LiquidGlassPreset.DEFAULT.stiffness", "ChatInputViewsContainer: the pill edge must use the engine spring")

need(enter, "public boolean fillLiquidSplit(", "ChatActivityEnterView: fillLiquidSplit is missing")
need(enter, "public void setLiquidSplitButtons(", "ChatActivityEnterView: setLiquidSplitButtons is missing")
need(enter, "setRightMargin(scheduledButton, iconRowMargin());\n        scheduledButton.setTranslationX(0);",
     "ChatActivityEnterView: the lazily created calendar button must get the split margin")
need(enter, "setRightMargin(attachButton, 0);", "ChatActivityEnterView: attachButton must sit flush against the mic slot")
need(enter, "out.attachFullLeft =", "ChatActivityEnterView: fillLiquidSplit must report attachFullLeft for smooth contraction")
need(enter, "public void setGlassMorphReturning(", "ChatActivityEnterView: setGlassMorphReturning is required for return morphs")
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
need(chat, "chatActivityEnterView.setGlassMorphReturning(", "ChatActivity: return morphs must keep the joined capsule geometry")
island = re.search(r"setInputIslandBubbleDrawable\((.+?)\);\n", chat, re.S)
if not island or "topPanelChatActivity" not in island[1] or "setHeaderGlassLens(true)" not in island[1]:
    errors.append("ChatActivity: the input pill must use the chat header's glass and lens")
elif "glassBackgroundDrawableFactory.create(chatInputViewsContainer, blurredBackgroundColorProvider)" not in island[1]:
    errors.append("ChatActivity: with Liquid Glass off the input pill must stay upstream")

# a two-line field drops the attach circle less than its own height: the page-down button must stack above it
side = root / "Components/chat/layouts/ChatActivitySideControlsButtonsLayout.java"
if "totalHeight += Math.max(0f, (height + gap) * visibility - attachDrop);" not in side.read_text(encoding="utf-8"):
    errors.append("ChatActivitySideControlsButtonsLayout: buttons above a dropped attach circle must clear it")

# the send circle wears the same hairline glass rim as the header buttons and the attach circle
enter = (root / "Components/ChatActivityEnterView.java").read_text(encoding="utf-8")
if "sendRim.draw(canvas, backgroundRect, dp(RADIUS), dp(RADIUS), 1f);" not in enter:
    errors.append("ChatActivityEnterView.SendButton: the send circle needs the GlassRim under Liquid Glass")

# starting or ending an edit fades the composer's buttons under glass motion instead of popping them
for needle in ("private boolean editButtonsFade() {", "fadeOutEditButton(doneButton, fadeButtons);",
               "fadeInEditButton(sendButtonContainer, false);", "fadeInEditButton(attachButton, true);"):
    if needle not in enter:
        errors.append(f"ChatActivityEnterView: edit buttons must fade, missing {needle}")
if "final boolean swapNotify = notifyVisible && animated" not in enter:
    errors.append("ChatActivityEnterView: the scheduled and silent buttons must swap with a fade under glass motion")
if "LiquidGlassTuning.isActive() && app.exteraless.appearance.LiquidGlassTuning.motionEnabled()" not in enter:
    errors.append("ChatActivityEnterView: the edit buttons fade only under Liquid Glass motion, upstream stays as is")

if errors:
    print("Composer split glass check failed:")
    for error in errors:
        print(" -", error)
    sys.exit(1)
print("Composer split glass check passed")
