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

    engine_shader = read(MAIN / "res/raw/liquid_glass_engine_shader.agsl")
    need(engine_shader, "1.0 - smoothstep(-0.85, 0.6, sdRaw)", "engine shader edge AA smoothstep must be ascending")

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
        "effectiveMaxK",
        "floatingAaPad(",
        "if (left >= 0f && bLeft < 0)",
    ):
        need(drawable, token, f"BlurredBackgroundDrawable missing {token}")

    math = read(MAIN / "java/app/exteraless/appearance/morph/GlassMorphMath.java")
    for token in ("clamp01(p)", "bridgeRadius(", "containmentMargin(", "isContainedIn(", "canFinishAbsorb(",
                  "absorbVisualPresence(", "chainAnchor(", "crossfadeAlpha(", "shouldIncludeInMerge(",
                  "shouldMergePair(", "MERGE_EXIT_K_PX", "RECOIL_PINCH_KICK", "contentAlpha(", "glassAlpha(",
                  "smoothstep(0.22f, 0.78f, u)", "SEED_INSET_FACTOR", "emergeSeedAnchor(",
                  "canHideImmediatelyOnAbsorb(", "shouldKeepMergeSession(",
                  "fanThreshold(", "smoothClamp01(", "smoothClamp01Deriv(", "fanProgress(", "fanAnchorClearance(",
                  "FAN_STIFFNESS_SCALE", "fanStiffness(", "fanDamping(", "FAN_CLOSE_STIFFNESS_SCALE",
                  "fanCloseStiffness(", "fanCloseDamping(", "FAN_COALESCE_TRIGGER_T",
                  "FAN_COALESCE_MIN_PEAK_T", "FAN_LAND_TRIGGER_P", "RECOIL_LAND_KICK",
                  "shouldKickFanCoalesce(", "shouldKickFanLand(", "pressStep(", "PRESS_MIN_TAP_LEVEL"):
        need(math, token, f"GlassMorphMath missing {token}")
    for forbidden in ("neighborClearance", "blendReceiverMask"):
        if forbidden in math:
            errors.append(f"GlassMorphMath must not reintroduce {forbidden}")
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
        "public void fanCluster(",
        "private boolean stepFan(",
        "private void applyFanGeometry(",
        "private void detachFromFan(",
        "submergedFanPair",
        "public void setPressed(",
        "public boolean isClusterExpanded(",
        "allFanMembersSubmerged(",
        "fanCoalesceKicked",
        "fanLandKicked",
        "pressPendingRelease",
        "rawDt",
    ):
        need(scene, token, f"GlassMorphScene missing {token}")
    for forbidden in ("isClusterAtRest", "neighborClearance", "blendReceiverMask"):
        if forbidden in scene:
            errors.append(f"GlassMorphScene must not reintroduce {forbidden}")
    absorb_block = scene.split("public void absorb(@NonNull View view", 1)[1].split("public void materialize(", 1)[0]
    need(absorb_block, "if (view.getVisibility() != View.VISIBLE)", "GlassMorphScene.absorb must early-noop on GONE views")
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
    need(math_test, "fanClusterOrderOutsideInGapAndReversibleIcons", "GlassMorphMathTest missing fanCluster invariant test")
    need(math_test, "fanClusterPacingTakesFullCriticallyDampedDuration", "GlassMorphMathTest missing fanCluster pacing test")
    need(math_test, "pressSpringLiftsQuickTapSettlesCleanlyAndIsIndependentOfFanState", "GlassMorphMathTest missing press spring test")
    need(math_test, "fanClusterCloseNeverReboundsAndKicksCoalesceAtEntry", "GlassMorphMathTest missing fanCluster close recoil/rebound test")
    need(math_test, "fanClusterOpenLandingRecoilWavesInOrderAndSettlesToZero", "GlassMorphMathTest missing fanCluster open landing recoil test")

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
        "toolbarGlass.setElasticPillLens(true);",
        "toolbarGlass.setClipToOutline(true);",
        "TOOLBAR_EXPANDED_W_DP",
        "TOOLBAR_PAD_DP",
        "toolbarClipPath",
    ):
        need(sandbox, token, f"GlassSandboxActivity missing {token}")
    toggle_block = sandbox.split("private void toggleClusterEmerge()", 1)[1].split("private void togglePairEmerge()", 1)[0]
    need(toggle_block, "headerScene.fanCluster(menuBtn, clusterVisible, searchBtn, downloadBtn, lockBtn);",
         "toggleClusterEmerge must drive header cluster via single master-spring fanCluster()")
    if "beginRecording(" in sandbox:
        errors.append("GlassSandboxActivity must not call GlassSourceBitmap.beginRecording()")

    other = read(MAIN / "java/app/exteraless/settings/OpenExteraSettingsActivity.java")
    for token in ("glassSandboxRow", "new GlassSandboxActivity()"):
        need(other, token, f"OpenExteraSettingsActivity missing {token}")

    helper = read(MAIN / "java/tw/nekomimi/nekogram/helpers/SettingsHelper.java")
    for token in ('"glasssandbox"', "new GlassSandboxActivity()"):
        need(helper, token, f"SettingsHelper missing {token}")

    for locale in ("values/strings_oe_general.xml", "values-ru-rRU/strings_oe_general.xml"):
        xml = read(MAIN / f"res/{locale}")
        for key in ("OEGeneralDebugHeader", "OEGeneralGlassSandbox", "OEGlassSandboxNewEngine",
                    "OEGlassSandboxForceMerge", "OEGlassSandboxScenePair", "OEGlassSandboxSceneToolbar"):
            need(xml, key, f"{locale} missing {key}")

    # Phase 2A: Real Header Liquid Glass Morphing bridge & wiring
    hdr_logic = read(MAIN / "java/app/exteraless/appearance/morph/HeaderGlassMorphLogic.java")
    for token in (
        "class PressState",
        "class RecoilBank",
        "class ActionModeEngine",
        "pendingFanOpen",
        "packRightCluster(",
        "packLeftCluster(",
        "shouldSuppressOverflowSlot(",
        "isSubmergedFanPair(",
        "normalizeMorphDt(",
        "scaleForPill(",
        "WIDE_PILL_MAX_DELTA",
        "SEARCH_FIELD_MAX_DELTA",
        "normalHeaderFadeOut(",
        "opticalBevelPx(",
        "GlassMorphMath.bridgeRadius(",
        "GlassMorphMath.emergeSeedAnchor(",
        "GlassMorphMath.contentAlpha(",
        "emergeAnchorKey",
        "leftCompanionsSubmerged",
        "findNearestSettledVisibleSlot(",
        "actionModeItemMarginPx(",
        "replacedSwap",
        "replacedFromKey",
        "replacedOutgoingIconAlpha(",
        "replacedIncomingIconAlpha(",
        "replacedOutgoingIconScale(",
        "replacedIncomingIconScale(",
        "replacedOutgoingIconBlurDp(",
        "replacedIncomingIconBlurDp(",
        "REPLACED_SWAP_RECOIL_KICK",
        "iconBlurDp(",
        "absentAnchorPhase(",
        "ACTION_MODE_PITCH_DP",
    ):
        need(hdr_logic, token, f"HeaderGlassMorphLogic missing {token}")
    # the layout follows the engine: no curves of the header's own
    for forbidden in ("pairBridgeRadius", "dropTravelU", "dropRadiusScale", "leftCompanionProgress",
                      "dynamicDropIconAlpha", "DYNAMIC_"):
        if forbidden in hdr_logic:
            errors.append(f"HeaderGlassMorphLogic must use the curves of GlassMorphMath, not {forbidden}")
    for forbidden in ("import android.", "LocaleController.isRTL"):
        if forbidden in hdr_logic:
            errors.append(f"HeaderGlassMorphLogic must not contain {forbidden}")

    hdr_ctrl = read(MAIN / "java/app/exteraless/appearance/morph/HeaderGlassMorphController.java")
    for token in (
        "public interface Host",
        "setActionModeMorphEnabled(",
        "onActionModeShow(",
        "onActionModeHide(",
        "prepareActionModeDraw(",
        "drawMergedLeft(",
        "drawMergedRight(",
        "onOverlayOpened(",
        "onOverlayClosed(",
        "getMenuPillRadius(",
        "invalidateActionModeContainer(",
        "getRightActionModePillAlpha(",
        "onActionModeLayout(",
        "hasUnmeasuredVisibleMenuItem(",
        "setMergeOptics(null, 0f)",
        "onTouchDispatchResult(",
        "getActionModeChildDrawAlpha(",
        "getActionModeChildDrawScale(",
        "getActionModeChildTranslateX(",
        "getActionModeChildLayerBounds(",
        "drawActionModeTransientIcons(",
        "syncIconBlurs(",
        "clearAllIconBlurs(",
        "TransientIconBlurHost",
        "getNormalHeaderFade(",
        "getLeftCounterPillAlpha(",
        "ValueAnimator.getDurationScale()",
        "Build.VERSION_CODES.TIRAMISU",
        "setAlpha(0);",
        "setBounds(0, 0, 0, 0);",
    ):
        need(hdr_ctrl, token, f"HeaderGlassMorphController missing {token}")

    press_drv = read(MAIN / "java/app/exteraless/appearance/morph/GlassPressDriver.java")
    for token in ("onTouchEvent(", "onTouchDispatchResult(", "settle(", "Choreographer.getInstance()"):
        need(press_drv, token, f"GlassPressDriver missing {token}")

    hdr_test = read(TEST / "java/app/exteraless/appearance/morph/HeaderGlassMorphLogicTest.java")
    for token in (
        "pressStateLiftsQuickTapSettlesCleanlyAndRespectsWidePillCap",
        "actionModeFanOpenCloseSymmetryZeroReboundAndCoalesceTiming",
        "midCloseReversalPreservesVelocityWithoutArmingPendingOpen",
        "absentRightAnchorMaterializesInPlaceAndSkipsMenuCoalesce",
        "dynamicGhostSlotAbsorbRevivalAndRightmostFallback",
        "overSixTabletItemsCapMergeAtSixAndSuppressOverlappingOverflow",
        "midCloseReversalPreservesSavedNormalMenuAnchorEvenIfMenuRectIsEmpty",
        "absentAnchorNeverEngagesMergeAndSettlesEverySlotToFullAlpha",
        "opticalBevelMatchesLiquidGlassOpticsFormulaForHeaderPills",
        "overlaySnapOpenWithNeedsSnapSyncPreventsSwapsAndMergeOnClose",
        "oneToTwoSelectionSwapReplacesInPlaceAndDynamicEmergeNeverOverlapsNeighborIcon",
        "displacedNeighborHasZeroFrameZeroTeleportAndGlidesSynchronouslyWithInsertedAndRemovedSlot",
        "sameFrameVisibilityChurnAndSimultaneousInsertNeverBloatOrClumpSelectBetween",
        "localDynamicSwapIsolatesStationaryButtonsFromMerge",
        "singleDropKeepsTheSandboxNeckOnTightRows",
        "fanNeckNeverBreaksWhileNeighboursOverlap",
        "singleDropRunsOnThePresetSpring",
        "ghostRunsOnThePresetSpringAndKicksItsNeighbour",
        "fanAnchorBudsAndItsGlassBreathes",
        "buttonPitchLeavesTheSandboxGap",
        "leftClusterMatchesSwelledAnchorDiameterZeroesExtSlotsAndReleasesImmediatelyOnSubmerge",
        "actionModeMarginStaysConstantForOneToFiveButtonsAndZeroJumpOnNarrowSqueeze",
        "chatOneToTwoAndTwoToOneCyclesHaveZeroJumpLiquidMotionAndImmediateStart",
        "threeToFiveDualEmergeAndFiveToThreeAbsorbAvoidSubmergedStubAndReachExplosion",
        "replacedSwapCrossfadesOutgoingAndIncomingIconsWithZeroEmptyFrameAndCleansUpOnRevival",
        "dynamicEmergeAndGhostMatchVisibleDurationOneToOneAndFadeIconsSmoothly",
        "absentAnchorStaggerSeparatesNormalHeaderAndRightButtonsOnOpenAndClose",
        "replacedSwapBreathesGlassAppliesOpposingIconScaleAndOpticalBlurAndSettlesToZeroBlur",
        "sandboxMatchedDynamicTempoGivesReadableLiquidWaistAndSymmetricDuration",
    ):
        need(hdr_test, token, f"HeaderGlassMorphLogicTest missing {token}")

    action_bar = read(MAIN / "java/org/telegram/ui/ActionBar/ActionBar.java")
    for token in (
        "HeaderGlassMorphController",
        "headerMorph.setActionModeMorphEnabled(true);",
        "headerMorph.onOverlayOpened();",
        "headerMorph.onOverlayClosed();",
        "getMenuPillRadius()",
        "headerMorph.onActionModeShow(",
        "headerMorph.onActionModeHide(",
        "onActionModeLayout(",
        "prepareActionModeMorph(",
        "syncPillOutlineClip(",
        "clearUnusedActionModePills(",
        "public void onPause()",
        "settleAllGlassAnimationsOnDetach(",
        "headerMorph.suppressesNormalMenuDraw()",
        "headerMorph.suppressesNormalBackDraw()",
        "ownsItemGlassPill(",
        "getNormalHeaderFade()",
        "drawActionModeTransientIcons(",
        "target instanceof org.telegram.ui.Components.AnimatedTextView",
    ):
        need(action_bar, token, f"ActionBar missing Phase 2A token {token}")

    action_bar_menu = read(MAIN / "java/org/telegram/ui/ActionBar/ActionBarMenu.java")
    for token in (
        "public boolean isGlassMode()",
        "ScaleStateListAnimator.reset(",
        "parentActionBar.isActionModeShowed()",
        "getActionModeChildDrawAlpha(",
        "getActionModeChildTranslateX(",
        "drawActionModeTransientIcons(",
        "onMenuItemVisibilityChanged(",
        "onMenuCleared(this)",
    ):
        need(action_bar_menu, token, f"ActionBarMenu missing Phase 2A token {token}")

    menu_item = read(MAIN / "java/org/telegram/ui/ActionBar/ActionBarMenuItem.java")
    for token in ("cancelDragOpenPending()", "onMenuItemVisibilityChanged(this, oldVis, newVis)"):
        need(menu_item, token, f"ActionBarMenuItem missing Phase 2A token {token}")

    search_field = read(MAIN / "java/org/telegram/ui/Components/FragmentSearchField.java")
    for token in ("GlassPressDriver", "settleGlassPress()", "onTouchDispatchResult("):
        need(search_field, token, f"FragmentSearchField missing Phase 2A token {token}")

    right_sliding = read(MAIN / "java/org/telegram/ui/RightSlidingDialogContainer.java")
    for token in ("currentActionBarView.isGlassMode()", "currentActionBarView.getActionModeFactor()"):
        need(right_sliding, token, f"RightSlidingDialogContainer missing Phase 2A token {token}")

    dialogs = read(MAIN / "java/org/telegram/ui/DialogsActivity.java")
    for token in (
        "actionBar.setOnActionModeFactorChangeListener(",
        "actionBar.isHeaderGlassMorphActive()",
        "actionModeViews.clear();",
    ):
        need(dialogs, token, f"DialogsActivity missing Phase 2A token {token}")

    chat = read(MAIN / "java/org/telegram/ui/ChatActivity.java")
    for token in (
        "actionModeLayoutTransition",
        "actionBar.isHeaderGlassMorphActive() ? null : actionModeLayoutTransition",
        "actionBar.setHeaderGlassLens(app.exteraless.appearance.LiquidGlassTuning.isActive());",
        "actionBar.getNormalHeaderFade()",
    ):
        need(chat, token, f"ChatActivity missing Phase 2A token {token}")

    overlay = read(MAIN / "java/org/telegram/ui/ActionBar/SimpleActionBarMenuOverlay.java")
    for token in ("startFromItemPill", "bar.ownsItemGlassPill(item)"):
        need(overlay, token, f"SimpleActionBarMenuOverlay missing {token}")

    if errors:
        for e in errors:
            print("FAIL:", e)
        return 1
    print("PASS: Phase 1 + Phase 2A Liquid Glass morph engine, sandbox, and header invariants hold")
    return 0


if __name__ == "__main__":
    sys.exit(main())
