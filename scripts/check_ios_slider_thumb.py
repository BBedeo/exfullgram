#!/usr/bin/env python3
"""Guards the shared iOS slider thumb: one drawer for every iOS-style slider, with the real shader."""
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
CALLERS = (
    "org/telegram/ui/Components/SeekBarView.java",
    "org/telegram/ui/Components/SlideChooseView.java",
    "org/telegram/ui/Components/PhotoEditorSeekBar.java",
)
# the player bars pop the thumb out of the track
POPPING = (
    "app/exteraless/player/WavySeekBar.java",
    "app/exteraless/player/PlayerCollapsedBar.java",
)
# these bars keep their own dot at rest; the glass thumb pops out of it while the bar is held
DOTTED = (
    "org/telegram/ui/Components/SeekBar.java",
    "org/telegram/ui/Components/VideoPlayerSeekBar.java",
)
errors = []
for path in DOTTED:
    text = (ROOT / path).read_text(encoding="utf-8")
    for needle in ("IosSliderThumb.replacesDot()", ".drawScrub(", "* (1f - Math.min(1f, pop))"):
        if needle not in text:
            errors.append(f"{path}: missing {needle}")
for paths, needles in ((CALLERS, ("iosThumb.clipTrack(", "iosThumb.draw(")), (POPPING, ("iosThumb.drawPopping(",))):
    for path in paths:
        text = (ROOT / path).read_text(encoding="utf-8")
        for needle in ("IosSliderThumb(this)",) + needles:
            if needle not in text:
                errors.append(f"{path}: missing {needle}")
drawer = (ROOT / "app/exteraless/appearance/glass/IosSliderThumb.java").read_text(encoding="utf-8")
# the held thumb is the lifted tab pill: its lens, its rim numbers and its magnification
for needle in ("R.raw.liquid_glass_tab_lens_shader", 'setFloatUniform("rim", dpf2(10) * p, dpf2(14) * p)',
               "final float magnify = 1f + .1f * p;", "dpf2(36f + 18f * press)", "dpf2(22f + 12f * press)",
               "LiquidGlassTuning.isPowerSaverBlocking()", "public float drawScrub(",
               "canvas.clipPath(path)", "public void drawPopping(",
               "Build.VERSION.SDK_INT >= 33", "GlassTokens.isActive()",
               "ValueAnimator.areAnimatorsEnabled()", "track.draw(c)"):
    if needle not in drawer:
        errors.append(f"IosSliderThumb: missing {needle}")
# SeekBarView once skipped the track for every custom style, so the iOS slider had a thumb and no line
seek_bar = (ROOT / CALLERS[0]).read_text(encoding="utf-8")
if "custom == SLIDER_STYLE_MD3" not in seek_bar or "needCustomDraw() != -1) {\n                return;" in seek_bar:
    errors.append("SeekBarView: drawProgressBar must skip only the MD3 track")
if errors:
    sys.exit("\n".join(errors))
print("iOS slider thumb: OK")
