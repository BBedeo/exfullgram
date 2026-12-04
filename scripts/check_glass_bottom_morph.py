#!/usr/bin/env python3
"""With Liquid Glass on, the chat's bottom panels flow into each other as one glass drop.

One merge shader draws up to 6 rounded rects as a smooth union; every bottom panel hands over its glass
shapes; a controller in ChatActivity runs the morph. With Liquid Glass off, below Android 13 or with
reduced motion the panels switch exactly as before.
"""
import pathlib
import sys

base = pathlib.Path(__file__).resolve().parents[1] / "TMessagesProj/src/main"
ui = base / "java/org/telegram/ui"
errors = []


def read(path):
    try:
        return path.read_text(encoding="utf-8")
    except FileNotFoundError:
        errors.append(f"{path.name} is missing")
        return ""


def need(text, snippet, message):
    if snippet not in text:
        errors.append(message)


shader = read(base / "res/raw/liquid_glass_merge_shader.agsl")
effect = read(ui / "Components/blur3/LiquidGlassEffect.java")
drawable = read(ui / "Components/blur3/drawable/BlurredBackgroundDrawable.java")

for name in ("shapes", "shapeExtra", "fillShape", "shapeCount", "mergeK", "fillColor"):
    if f" {name}" not in shader:
        errors.append(f"merge shader: uniform {name} is missing")
    need(effect, f'setFloatUniform("{name}"', f"LiquidGlassEffect: {name} is never set")

need(effect, "public void setMergeShapes(float[] shapes, int count, float mergeK, int fillColor)",
     "LiquidGlassEffect: setMergeShapes is missing")
need(effect, "public void clearMergeShapes(", "LiquidGlassEffect: clearMergeShapes is missing")
need(drawable, "public BlurredBackgroundDrawable setMergeShapes(", "BlurredBackgroundDrawable: setMergeShapes is missing")
need(drawable, "public void clearMergeShapes(", "BlurredBackgroundDrawable: clearMergeShapes is missing")

chat_ui = ui / "Components/chat"
source = read(chat_ui / "GlassShapeSource.java")
need(source, "int fillGlassShapes(View container, float[] out);", "GlassShapeSource: fillGlassShapes is missing")
need(source, "void setGlassSuppressed(boolean suppressed);", "GlassShapeSource: setGlassSuppressed is missing")
for name in ("ChatActivityActionsButtonsLayout", "ChatActivityChannelButtonsLayout"):
    layout = read(chat_ui / f"layouts/{name}.java")
    need(layout, "GlassShapeSource {", f"{name}: must hand over its glass shapes")
    need(layout, "public int fillGlassShapes(", f"{name}: fillGlassShapes is missing")
    need(layout, "public void setGlassSuppressed(", f"{name}: setGlassSuppressed is missing")
round_button = read(chat_ui / "buttons/ChatActivityBlurredRoundButton.java")
need(round_button, "public void setGlassSuppressed(", "ChatActivityBlurredRoundButton: setGlassSuppressed is missing")
container = read(chat_ui / "ChatInputViewsContainer.java")
need(container, "public int fillBubbleShapes(", "ChatInputViewsContainer: the input bubble must hand over its shapes")
chat = read(ui / "ChatActivity.java")
need(chat, "private GlassShapeSource glassSourceFor(int containerId)", "ChatActivity: no glass shape source per bottom panel")

controller = read(chat_ui / "GlassMorphController.java")
for gate in ("Build.VERSION.SDK_INT >= 33", "LiquidGlassTuning.isActive()", "LiquidGlassTuning.motionEnabled()",
             "LiquidGlassEffect.mergeActive()"):
    need(controller, gate, f"GlassMorphController: the morph must be gated on {gate}")
need(controller, "if (!available()", "GlassMorphController.start: must check available() first")
visibility = read(chat_ui / "ChatActivityBottomViewsVisibilityController.java")
need(visibility, "public void setOnPriorityChangedListener(", "visibility controller: no priority change listener")
pause = chat[chat.find("public void onPause() {"):][:1500]
need(pause, "glassMorph.cancel()", "ChatActivity.onPause: a running morph must stop and give the panels their glass back")
need(chat, "chatInputViewsContainer.setGlassMorph(", "ChatActivity: the container must draw the morph")
need(container, "glassMorph.cancel()", "ChatInputViewsContainer: a detached container must stop the morph")

need(controller, "ev.getActionMasked() == MotionEvent.ACTION_DOWN",
     "GlassMorphController.blocksTouch: only new gestures are blocked, one already started must reach its view")
need(drawable, "merging ? mergeMinSide :", "BlurredBackgroundDrawable: the merged lens band must follow the shapes, not their union box")
need(controller, "GlassMorph.fillProgress(", "GlassMorphController: a coloured label must wait for its colour")
channel = read(chat_ui / "layouts/ChatActivityChannelButtonsLayout.java")
need(channel, "public int getFillColor()", "ChatActivityChannelButtonsLayout: the accent must be poured in by the morph")
need(channel, "accentAlpha > 0 && !glassSuppressed", "ChatActivityChannelButtonsLayout: the accent paint must wait for the morph")
need(shader, "float poured = fillMask(", "merge shader: no colour fill")

if errors:
    for error in errors:
        print("FAIL:", error)
    sys.exit(1)
print("glass bottom morph: ok")
