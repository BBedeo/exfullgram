#!/usr/bin/env python3
"""Guard: Phase 1 Liquid Glass morph engine core, extended merge shader, and debug sandbox."""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"
TEST = ROOT / "TMessagesProj/src/test"


def read(path: Path) -> str:
    try:
        return path.read_text(encoding="utf-8")
    except FileNotFoundError:
        return ""


def main() -> int:
    errors = []

    def need(text: str, snippet: str, msg: str) -> None:
        if snippet not in text:
            errors.append(msg)

    if (ROOT / "preview/liquid-glass-preview.html").exists():
        errors.append("preview/liquid-glass-preview.html must stay removed")

    shader = read(MAIN / "res/raw/liquid_glass_merge_shader.agsl")
    for token in (
        "uniform float4 shapeRadii[6];",
        "uniform float4 shapeRole[6];",
        "uniform float4 roleOptics[4];",
        "uniform float mergeChroma;",
        "uniform float rolesOn;",
        "float cornerRadius(",
        "float4 roleAt(",
        "float2 outwardSafe(",
        "float2 foldUvRect(",
        "float2 foldUv(",
        "clamp(floor(shapeRole[i].x + 0.5), 0.0, 3.0)",
        "tintSrc.a > half(1.0)",
        "float localThickness = min(thickness, 0.90 * minHalf);",
        "smallRefract = smoothstep(",
        "neckClarity",
        "blendOverlap",
        "crowdOverlap",
        "crowdDamp",
        "neckRim",
        "1.0 - smoothstep(0.0, nearK, deltaD)",
        "edgeScale",
        "aaSd",
    ):
        need(shader, token, f"merge shader missing {token}")
    if "float edgeStable" in shader:
        errors.append("merge shader must not retain dead float edgeStable")

    effect = read(MAIN / "java/org/telegram/ui/Components/blur3/LiquidGlassEffect.java")
    for token in (
        "MERGE_STRIDE_EXT = 16",
        "MERGE_ROLES = 4",
        "public void setMergeOptics(",
        "public void setMergeShapeSmoothness(",
        "public void setMergeShapeMetrics(",
        'setFloatUniform("shapeRadii"',
        'setFloatUniform("shapeRole"',
        'setFloatUniform("roleOptics"',
        'setFloatUniform("rolesOn"',
        'setFloatUniform("mergeChroma"',
        "setMergeShapes(shapes, count, mergeK, fillColor, MERGE_STRIDE);",
        "mergeRolesOn = false;",
        "mergeFailureReason(",
    ):
        need(effect, token, f"LiquidGlassEffect missing {token}")

    drawable = read(MAIN / "java/org/telegram/ui/Components/blur3/drawable/BlurredBackgroundDrawable.java")
    for token in (
        "setMergeShapes(float[] shapes, int count, float mergeK, int fillColor, int stride)",
        "public BlurredBackgroundDrawable setMergeOptics(",
        "public BlurredBackgroundDrawable setMergeShapeSmoothness(",
        "public BlurredBackgroundDrawable setMergeShapeMetrics(",
        "hasMergeRoleOptics",
        "hasMergeRoleOptics = false;",
        "mergeStride < LiquidGlassEffect.MERGE_STRIDE_EXT",
        "extPad",
    ):
        need(drawable, token, f"BlurredBackgroundDrawable missing {token}")

    math = read(MAIN / "java/app/exteraless/appearance/morph/GlassMorphMath.java")
    for token in ("clamp01(p)", "bridgeRadius(", "containmentMargin(", "isContainedIn(", "canFinishAbsorb(",
                  "absorbVisualPresence(", "chainAnchor(", "crossfadeAlpha(", "shouldIncludeInMerge(",
                  "shouldMergePair(", "MERGE_EXIT_K_PX", "RECOIL_PINCH_KICK", "contentAlpha(", "glassAlpha(",
                  "smoothstep(0.22f, 0.78f, u)", "SEED_INSET_FACTOR", "emergeSeedAnchor(",
                  "canHideImmediatelyOnAbsorb(", "shouldKeepMergeSession(", "effectiveWaveDelay(",
                  "anchorClearance(", "neighborClearance(", "blendReceiverMask("):
        need(math, token, f"GlassMorphMath missing {token}")
    if "velocityStretch" in math:
        errors.append("GlassMorphMath must not retain velocityStretch")

    preset = read(MAIN / "java/app/exteraless/appearance/morph/LiquidGlassPreset.java")
    for token in ("IOS_EXACT", "LIQUID_SOAP", "SOFT", "TIGHT"):
        need(preset, token, f"LiquidGlassPreset missing {token}")

    scene = read(MAIN / "java/app/exteraless/appearance/morph/GlassMorphScene.java")
    for token in (
        "public void draw(",
        "public void invalidateGlass()",
        "public boolean bridgeAvailable()",
        "public void setLegacy(",
        "public void setBridgeAllowed(",
        "public void setTimeScale(",
        "setHeaderGlassLens(true)",
        "setMergeShapeSmoothness(",
        "setMergeShapeMetrics(",
        "MATERIALIZE_STIFFNESS_SCALE",
        "BLUR_EPSILON",
        "drawGlassSubpixel(",
        "public boolean isInteractive(",
        "setClickable(false)",
        "ABSORB_FINISH_PRESENCE",
        "shouldIncludeInMerge(",
        "shouldMergePair(",
        "waitingToAbsorb",
        "relinkDependents(",
        "canFinishAbsorb(",
        "kickRecoil(",
        "wasBridged",
        "mergeGlass.setClipToOutline(false);",
        "isMergeCandidate(",
        "drawnSinceShow",
        "chainedWait",
        "relinkForAbsorb(",
        "liveContainmentMargin(",
        "shouldKeepMergeSession(",
        "setForceMergeZeroK(",
        "blob.delay = 0f;",
        "public boolean isClusterAtRest(",
        "private float spatialClearance(",
        "private Blob resolveChainRoot(",
    ):
        need(scene, token, f"GlassMorphScene missing {token}")
    emerge_block = scene.split("public void emerge(@NonNull View view, @Nullable View from, float delaySec, boolean waitForPartner)", 1)[1].split("public void absorb(", 1)[0]
    need(emerge_block, "!blob.drawnSinceShow", "GlassMorphScene.emerge must gate fromRest on !blob.drawnSinceShow")
    need(emerge_block, "effectiveWaveDelay(", "GlassMorphScene.emerge must call effectiveWaveDelay()")
    absorb_block = scene.split("public void absorb(@NonNull View view", 1)[1].split("public void materialize(", 1)[0]
    need(absorb_block, "if (view.getVisibility() != View.VISIBLE)", "GlassMorphScene.absorb must early-noop on GONE views")
    need(absorb_block, "!blob.transition", "GlassMorphScene.absorb must require !blob.transition for fromRest")
    need(absorb_block, "effectiveWaveDelay(", "GlassMorphScene.absorb must call effectiveWaveDelay()")
    vis_block = scene.split("private float visualPresence(Blob blob)", 1)[1].split("private int indexOf(", 1)[0]
    need(vis_block, "computeRect(blob);", "visualPresence must refresh computeRect(blob) before isContainedIn")
    snap_block = scene.split("private void snapSeedToPartner(", 1)[1].split("private Blob resolveLivePartner(", 1)[0]
    need(snap_block, "drawnRect(p, a);", "snapSeedToPartner must read drawnRect(p, a)")
    if "layoutRect(p, a)" in snap_block:
        errors.append("snapSeedToPartner must not fall back to layoutRect(p, a)")
    if "velocityStretch" in scene:
        errors.append("GlassMorphScene must not retain velocityStretch")
    if "swallowed[" in scene:
        errors.append("GlassMorphScene must not retain binary swallowed[] pop-in")

    morph_text = read(MAIN / "java/app/exteraless/appearance/morph/GlassMorphTextView.java")
    for token in (
        "crossfadeAlpha(",
        "ValueAnimator.getDurationScale()",
        "Build.VERSION_CODES.TIRAMISU",
        "public void setText(",
    ):
        need(morph_text, token, f"GlassMorphTextView missing {token}")

    math_test = read(TEST / "java/app/exteraless/appearance/morph/GlassMorphMathTest.java")
    need(math_test, "mergeRadiusStaysNonNegativeThroughOvershootBothWays", "GlassMorphMathTest missing overshoot guard test")
    need(math_test, "absorbInterruptedNearZeroReachesFullPresenceWithoutRollback", "GlassMorphMathTest missing absorb interrupt test")
    need(math_test, "pinchOffAndCoalescenceRecoilPeaksInRangeAndSettlesCleanly", "GlassMorphMathTest missing recoil test")
    need(math_test, "rapidReversalKeepsSymmetricIconVisibilityAndPositiveBridge", "GlassMorphMathTest missing rapid reversal test")
    need(math_test, "emergeReversedMidwayNeverHidesImmediatelyAndSeedPeeksCloseToEdge", "GlassMorphMathTest missing reverse teleport test")
    need(math_test, "mergeSessionLatchHoldsBetweenWaveLinksAndReleasesOnce", "GlassMorphMathTest missing merge session latch test")
    need(math_test, "spamTapReversalsAndRepeatedHiddenAbsorbNeverLockCluster", "GlassMorphMathTest missing spam-tap cluster regression test")
    need(math_test, "noOvertakingOnAbsorb", "GlassMorphMathTest missing absorb order invariant test")
    need(math_test, "effectiveWaveDelayIsZeroForInFlightReversals", "GlassMorphMathTest missing in-flight zero delay test")
    need(math_test, "spatialClearanceSuppressesIconOverlapWithoutHidePop", "GlassMorphMathTest missing spatial clearance test")

    sandbox = read(MAIN / "java/app/exteraless/settings/GlassSandboxActivity.java")
    for token in (
        "Theme.getCachedWallpaper()",
        "topPanelChatActivity(",
        "invalidateGlass()",
        "headerScene.draw(",
        "GlassMorphTextView",
        "mergeFailureReason(",
        "OEGlassSandboxScenePair",
        "OEGlassSandboxSceneToolbar",
        "OEGlassSandboxForceMerge",
        "Math.abs(v - binding.value)",
    ):
        need(sandbox, token, f"GlassSandboxActivity missing {token}")
    toggle_block = sandbox.split("private void toggleClusterEmerge()", 1)[1].split("private void togglePairEmerge()", 1)[0]
    for token in (
        "headerScene.isClusterAtRest(searchBtn, downloadBtn, lockBtn)",
        "headerScene.emerge(searchBtn, menuBtn, 0f);",
        "headerScene.emerge(downloadBtn, menuBtn, fromRest ? 0.025f : 0f);",
        "headerScene.emerge(lockBtn, menuBtn, fromRest ? 0.050f : 0f);",
        "headerScene.absorb(searchBtn, menuBtn, 0f);",
        "headerScene.absorb(downloadBtn, menuBtn, fromRest ? 0.015f : 0f);",
        "headerScene.absorb(lockBtn, menuBtn, fromRest ? 0.030f : 0f);",
    ):
        need(toggle_block, token, f"toggleClusterEmerge missing stationary anchor call {token}")
    if "beginRecording(" in sandbox:
        errors.append("GlassSandboxActivity must not call GlassSourceBitmap.beginRecording()")

    other = read(MAIN / "java/app/exteraless/settings/OpenExteraOtherActivity.java")
    for token in ("glassSandboxRow", "new GlassSandboxActivity()"):
        need(other, token, f"OpenExteraOtherActivity missing {token}")

    helper = read(MAIN / "java/tw/nekomimi/nekogram/helpers/SettingsHelper.java")
    for token in ('"glasssandbox"', "new GlassSandboxActivity()"):
        need(helper, token, f"SettingsHelper missing {token}")

    for locale in ("values/strings_oe_general.xml", "values-ru-rRU/strings_oe_general.xml"):
        xml = read(MAIN / f"res/{locale}")
        for key in ("OEGeneralDebugHeader", "OEGeneralGlassSandbox", "OEGlassSandboxNewEngine",
                    "OEGlassSandboxForceMerge", "OEGlassSandboxScenePair", "OEGlassSandboxSceneToolbar"):
            need(xml, key, f"{locale} missing {key}")

    if errors:
        for e in errors:
            print("FAIL:", e)
        return 1
    print("PASS: Phase 1 Liquid Glass morph engine and sandbox invariants hold")
    return 0


if __name__ == "__main__":
    sys.exit(main())
