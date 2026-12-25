package app.exteraless.wizard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SetupWizardLogicTest {

    private static SetupWizardState defaultBaseline() {
        SetupWizardState s = new SetupWizardState();
        s.presetId = SetupWizardState.PRESET_CLASSIC;
        s.navigationDrawer = true;
        s.avatarCorners = 28;
        s.useSystemFont = true;
        s.customFontActive = "";
        s.iconKey = SetupWizardState.DEFAULT_ICON_KEY;
        return s;
    }

    @Test
    public void presetCascadeUpdatesDependentStepsAndRestoresDrawerOnM3AndClassic() {
        SetupWizardState base = defaultBaseline();
        SetupWizardState draft = base.copy();

        SetupWizardLogic.applyPresetToDraft(draft, base, SetupWizardState.PRESET_MAX_IOS_GLASS);
        assertTrue(draft.presetChosen);
        assertTrue(draft.universalLiquidGlass);
        assertFalse(draft.m3Surface);
        assertEquals(SetupWizardState.GLASS_MATERIAL_EXPRESSIVE, draft.liquidGlassMaterial);
        assertEquals(SetupWizardState.BOTTOM_NAV_FLOATING, draft.bottomNavMode);
        assertFalse(draft.navigationDrawer);
        assertTrue(draft.centerTitle);
        assertFalse(draft.squareFab);
        assertTrue(draft.elasticDragPills);
        assertTrue(draft.glassMessageMenu);
        assertFalse(draft.iosMessageMenu);
        assertTrue(SetupWizardLogic.shouldShowLiquidGlassControls(draft));
        assertTrue(SetupWizardLogic.shouldShowIosMessageMenuOption(draft));

        SetupWizardLogic.applyPresetToDraft(draft, base, SetupWizardState.PRESET_MATERIAL3);
        assertTrue(draft.presetChosen);
        assertFalse(draft.universalLiquidGlass);
        assertTrue(draft.m3Surface);
        assertEquals(SetupWizardState.BOTTOM_NAV_SHOW, draft.bottomNavMode);
        assertTrue("M3 PresetSpec has navigationDrawer=null and must restore baseline", draft.navigationDrawer);
        assertEquals(SetupWizardState.DIVIDER_SEGMENTS, draft.dividerStyle);
        assertTrue(draft.squareFab);
        assertFalse(draft.elasticDragPills);
        assertFalse(draft.glassMessageMenu);
        assertFalse(SetupWizardLogic.shouldShowLiquidGlassControls(draft));
        assertFalse(SetupWizardLogic.shouldShowIosMessageMenuOption(draft));

        SetupWizardLogic.applyPresetToDraft(draft, base, SetupWizardState.PRESET_CLASSIC);
        assertFalse(draft.m3Surface);
        assertTrue("Classic PresetSpec has navigationDrawer=null and must restore baseline", draft.navigationDrawer);
        assertEquals(SetupWizardState.DIVIDER_LINE, draft.dividerStyle);
        assertTrue(SetupWizardLogic.shouldShowIosMessageMenuOption(draft));
    }

    @Test
    public void customMaterial3SurfaceStillHidesIosMessageMenuWhenStep1Untouched() {
        SetupWizardState base = defaultBaseline();
        base.presetId = SetupWizardState.PRESET_CUSTOM;
        base.m3Surface = true;
        base.universalLiquidGlass = false;
        SetupWizardState draft = base.copy();

        assertTrue(SetupWizardLogic.isMaterial3Draft(draft));
        assertFalse(SetupWizardLogic.shouldShowIosMessageMenuOption(draft));

        draft.iosMessageMenu = true;
        SetupWizardLogic.Diff diff = SetupWizardLogic.computeDiff(base, draft);
        assertFalse("Suppressed M3 iosMessageMenu must not mark diff dirty", diff.iosMessageMenuChanged);
    }

    @Test
    public void skipStepRollsBackOnlyCurrentStepPreservingEarlierChoices() {
        SetupWizardState base = defaultBaseline();
        SetupWizardState draft = base.copy();

        // Pick Max Glass on Step 1
        SetupWizardLogic.applyPresetToDraft(draft, base, SetupWizardState.PRESET_MAX_IOS_GLASS);
        // Customize Step 2 then skip Step 2 -> must revert to Max Glass defaults, NOT Classic baseline
        draft.bottomNavMode = SetupWizardState.BOTTOM_NAV_HIDE;
        draft.avatarCorners = 8;
        int next = SetupWizardLogic.skipStep(draft, base, SetupWizardLogic.STEP_LAYOUT);
        assertEquals(SetupWizardLogic.STEP_POLISH, next);
        assertEquals(SetupWizardState.BOTTOM_NAV_FLOATING, draft.bottomNavMode);
        assertEquals(base.avatarCorners, draft.avatarCorners);
        assertTrue(draft.presetChosen);

        // Toggle Step 4 options then skip Step 4 -> Step 4 reverts, Step 1 stays intact
        draft.ghostMode = true;
        draft.saveDeletedMessages = true;
        next = SetupWizardLogic.skipStep(draft, base, SetupWizardLogic.STEP_PRIVACY);
        assertEquals(SetupWizardLogic.STEP_FEATURES, next);
        assertFalse(draft.ghostMode);
        assertFalse(draft.saveDeletedMessages);
        assertTrue(draft.universalLiquidGlass);

        // Skip Step 1 -> reverts presetChosen and all preset-cascaded fields back to baseline
        next = SetupWizardLogic.skipStep(draft, base, SetupWizardLogic.STEP_STYLE);
        assertEquals(SetupWizardLogic.STEP_LAYOUT, next);
        assertFalse(draft.presetChosen);
        assertEquals(base.presetId, draft.presetId);
        assertEquals(base.universalLiquidGlass, draft.universalLiquidGlass);
        assertEquals(base.bottomNavMode, draft.bottomNavMode);
        assertEquals(base.navigationDrawer, draft.navigationDrawer);
    }

    @Test
    public void diffDetectsOnlyModifiedSubsystemsIncludingCustomFontClear() {
        SetupWizardState base = defaultBaseline();
        base.customFontActive = "MyFont.ttf";
        base.useSystemFont = false;
        SetupWizardState draft = base.copy();

        SetupWizardLogic.Diff empty = SetupWizardLogic.computeDiff(base, draft);
        assertEquals(0, empty.totalChangedCount);
        assertFalse(empty.anyNekoConfigChanged);
        assertFalse(empty.anyAppWideChanged);
        assertFalse(empty.iconChanged);
        assertFalse(empty.pluginsChanged);
        assertFalse(empty.keepAliveChanged);
        assertFalse(empty.fontChanged);

        // Switching from imported custom font to Default (useSystemFont stays false, customFontActive cleared)
        draft.customFontActive = "";
        draft.onDeviceAiSummary = true;
        SetupWizardLogic.Diff changed = SetupWizardLogic.computeDiff(base, draft);
        assertTrue(changed.fontChanged);
        assertTrue(changed.aiSummaryChanged);
        assertTrue(changed.anyNekoConfigChanged);
        assertTrue(changed.anyAppWideChanged);
        assertFalse(changed.iconChanged);
        assertFalse(changed.pluginsChanged);
        assertFalse(changed.keepAliveChanged);
        assertEquals(2, changed.totalChangedCount);
    }

    @Test
    public void autoTriggerRequiresAllElevenGuardsToPass() {
        assertTrue(SetupWizardLogic.shouldAutoTrigger(
                "live_12345", true, false, true, false, false, false, false, false, true, false));

        assertFalse(SetupWizardLogic.shouldAutoTrigger(
                "", true, false, true, false, false, false, false, false, true, false));
        assertFalse(SetupWizardLogic.shouldAutoTrigger(
                "live_12345", false, false, true, false, false, false, false, false, true, false));
        assertFalse(SetupWizardLogic.shouldAutoTrigger(
                "live_12345", true, true, true, false, false, false, false, false, true, false));
        assertFalse(SetupWizardLogic.shouldAutoTrigger(
                "live_12345", true, false, false, false, false, false, false, false, true, false));
        assertFalse(SetupWizardLogic.shouldAutoTrigger(
                "live_12345", true, false, true, true, false, false, false, false, true, false));
        assertFalse(SetupWizardLogic.shouldAutoTrigger(
                "live_12345", true, false, true, false, true, false, false, false, true, false));
        assertFalse(SetupWizardLogic.shouldAutoTrigger(
                "live_12345", true, false, true, false, false, true, false, false, true, false));
        assertFalse(SetupWizardLogic.shouldAutoTrigger(
                "live_12345", true, false, true, false, false, false, true, false, true, false));
        assertFalse(SetupWizardLogic.shouldAutoTrigger(
                "live_12345", true, false, true, false, false, false, false, true, true, false));
        assertFalse(SetupWizardLogic.shouldAutoTrigger(
                "live_12345", true, false, true, false, false, false, false, false, false, false));
        assertFalse(SetupWizardLogic.shouldAutoTrigger(
                "live_12345", true, false, true, false, false, false, false, false, true, true));
    }

    @Test
    public void springTargetsStayFiniteAndNormalizedAcrossAllStepsAndPresets() {
        SetupWizardState base = defaultBaseline();
        float[] targets = new float[SetupWizardLogic.SPRING_COUNT];
        int[] presets = {
                SetupWizardState.PRESET_MAX_IOS_GLASS,
                SetupWizardState.PRESET_BALANCED_IOS_GLASS,
                SetupWizardState.PRESET_MATERIAL3,
                SetupWizardState.PRESET_CLASSIC
        };
        for (int p : presets) {
            SetupWizardState draft = base.copy();
            SetupWizardLogic.applyPresetToDraft(draft, base, p);
            draft.ghostMode = true;
            draft.saveDeletedMessages = true;
            draft.saveEditsHistory = true;
            draft.localPremium = true;
            draft.iosMessageMenu = true;
            draft.keepAttachButton = true;
            draft.onDeviceAiSummary = true;
            draft.pluginsEngine = true;

            for (int step = 0; step < SetupWizardLogic.STEP_COUNT; step++) {
                SetupWizardLogic.computeSpringTargets(draft, step, targets);
                for (int i = 0; i < targets.length; i++) {
                    assertTrue("Finite spring target at " + i, Float.isFinite(targets[i]));
                    assertTrue("Spring target >= 0 at " + i, targets[i] >= 0f);
                    assertTrue("Spring target <= 1 at " + i, targets[i] <= 1f);
                }
                if (p == SetupWizardState.PRESET_MATERIAL3) {
                    assertEquals(0f, targets[SetupWizardLogic.SP_IOS_MENU_MIX], 0.0001f);
                }
            }
        }
        // Verify scene transitions
        SetupWizardLogic.computeSpringTargets(base, SetupWizardLogic.STEP_POLISH, targets);
        assertEquals(0f, targets[SetupWizardLogic.SP_SCENE_CHAT_ROOM], 0.0001f);
        assertEquals(0f, targets[SetupWizardLogic.SP_SUMMARY_LIFT], 0.0001f);

        SetupWizardLogic.computeSpringTargets(base, SetupWizardLogic.STEP_PRIVACY, targets);
        assertEquals(1f, targets[SetupWizardLogic.SP_SCENE_CHAT_ROOM], 0.0001f);

        SetupWizardLogic.computeSpringTargets(base, SetupWizardLogic.STEP_SUMMARY, targets);
        assertEquals(0f, targets[SetupWizardLogic.SP_SCENE_CHAT_ROOM], 0.0001f);
        assertEquals(1f, targets[SetupWizardLogic.SP_SUMMARY_LIFT], 0.0001f);
    }

    @Test
    public void computeDiffCountsGlassOnlyAndPreservesCustomFontRevertSymmetry() {
        SetupWizardState base = defaultBaseline();
        base.customFontActive = "MyFont.ttf";
        base.useSystemFont = true;

        SetupWizardState onlyGlass = base.copy();
        onlyGlass.universalLiquidGlass = !base.universalLiquidGlass;
        SetupWizardLogic.Diff glassDiff = SetupWizardLogic.computeDiff(base, onlyGlass);
        assertTrue(glassDiff.visualChanged);
        assertTrue(glassDiff.anyNekoConfigChanged);
        assertEquals(1, glassDiff.totalChangedCount);

        SetupWizardState onlyGlassMenu = base.copy();
        onlyGlassMenu.glassMessageMenu = !base.glassMessageMenu;
        SetupWizardLogic.Diff menuDiff = SetupWizardLogic.computeDiff(base, onlyGlassMenu);
        assertTrue(menuDiff.visualChanged);
        assertTrue(menuDiff.anyNekoConfigChanged);
        assertEquals(1, menuDiff.totalChangedCount);

        // Simulate tapping Default -> then Keep Custom (restoring both customFontActive & useSystemFont)
        SetupWizardState fontDraft = base.copy();
        fontDraft.useSystemFont = false;
        fontDraft.customFontActive = "";
        assertTrue(SetupWizardLogic.computeDiff(base, fontDraft).fontChanged);

        fontDraft.customFontActive = base.customFontActive;
        fontDraft.useSystemFont = base.useSystemFont;
        SetupWizardLogic.Diff reverted = SetupWizardLogic.computeDiff(base, fontDraft);
        assertFalse(reverted.fontChanged);
        assertEquals(0, reverted.totalChangedCount);
    }
}
