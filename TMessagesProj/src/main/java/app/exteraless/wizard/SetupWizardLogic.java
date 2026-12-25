package app.exteraless.wizard;

import java.util.Objects;

/**
 * Pure-Java state machine, preset propagation, per-step rollback, diff computation,
 * auto-trigger decision table, and 20-channel spring target generator for the Setup Wizard.
 */
public final class SetupWizardLogic {

    public static final int STEP_WELCOME = 0;
    public static final int STEP_STYLE = 1;
    public static final int STEP_LAYOUT = 2;
    public static final int STEP_POLISH = 3;
    public static final int STEP_PRIVACY = 4;
    public static final int STEP_FEATURES = 5;
    public static final int STEP_SUMMARY = 6;
    public static final int STEP_COUNT = 7;
    public static final int CONFIG_STEP_COUNT = 5;

    public static final int SCENE_HERO = 0;
    public static final int SCENE_CHAT_LIST = 1;
    public static final int SCENE_CHAT_ROOM = 2;
    public static final int SCENE_SUMMARY = 3;

    public static final int SP_GLASS_MIX = 0;
    public static final int SP_GLASS_MATERIAL = 1;
    public static final int SP_DOCK_FLOAT = 2;
    public static final int SP_DOCK_VISIBLE = 3;
    public static final int SP_DRAWER_MIX = 4;
    public static final int SP_CENTER_TITLE = 5;
    public static final int SP_AVATAR_CORNER = 6;
    public static final int SP_SEGMENT_CARDS = 7;
    public static final int SP_DIVIDER_LINE = 8;
    public static final int SP_SQUARE_FAB = 9;
    public static final int SP_SCENE_CHAT_ROOM = 10;
    public static final int SP_GHOST_MIX = 11;
    public static final int SP_DELETED_MIX = 12;
    public static final int SP_EDITED_MIX = 13;
    public static final int SP_LOCAL_PREM_MIX = 14;
    public static final int SP_IOS_MENU_MIX = 15;
    public static final int SP_KEEP_ATTACH_MIX = 16;
    public static final int SP_AI_SUMMARY_MIX = 17;
    public static final int SP_PLUGINS_MIX = 18;
    public static final int SP_SUMMARY_LIFT = 19;
    public static final int SPRING_COUNT = 20;

    private SetupWizardLogic() {
    }

    public static final class Diff {
        public final boolean presetChanged;
        public final boolean visualChanged;
        public final boolean fontChanged;
        public final boolean iconChanged;
        public final boolean ghostChanged;
        public final boolean ayuFlagsChanged;
        public final boolean localPremiumChanged;
        public final boolean iosMessageMenuChanged;
        public final boolean keepAttachChanged;
        public final boolean aiSummaryChanged;
        public final boolean keepAliveChanged;
        public final boolean pluginsChanged;
        public final boolean anyNekoConfigChanged;
        public final boolean anyAppWideChanged;
        public final int totalChangedCount;

        Diff(boolean presetChanged,
             boolean visualChanged,
             boolean fontChanged,
             boolean iconChanged,
             boolean ghostChanged,
             boolean ayuFlagsChanged,
             boolean localPremiumChanged,
             boolean iosMessageMenuChanged,
             boolean keepAttachChanged,
             boolean aiSummaryChanged,
             boolean keepAliveChanged,
             boolean pluginsChanged,
             int totalChangedCount) {
            this.presetChanged = presetChanged;
            this.visualChanged = visualChanged;
            this.fontChanged = fontChanged;
            this.iconChanged = iconChanged;
            this.ghostChanged = ghostChanged;
            this.ayuFlagsChanged = ayuFlagsChanged;
            this.localPremiumChanged = localPremiumChanged;
            this.iosMessageMenuChanged = iosMessageMenuChanged;
            this.keepAttachChanged = keepAttachChanged;
            this.aiSummaryChanged = aiSummaryChanged;
            this.keepAliveChanged = keepAliveChanged;
            this.pluginsChanged = pluginsChanged;
            this.anyNekoConfigChanged = presetChanged || visualChanged || fontChanged
                    || ghostChanged || ayuFlagsChanged || localPremiumChanged
                    || iosMessageMenuChanged || keepAttachChanged || keepAliveChanged;
            this.anyAppWideChanged = iconChanged || aiSummaryChanged || pluginsChanged;
            this.totalChangedCount = totalChangedCount;
        }
    }

    /**
     * Applies one of the 4 curated AppearancePresets defaults into {@code draft},
     * mirroring AppearancePresets.kt exactly (restoring {@code baseline.navigationDrawer}
     * for presets where PresetSpec.navigationDrawer is null).
     */
    public static void applyPresetToDraft(SetupWizardState draft, SetupWizardState baseline, int presetId) {
        if (draft == null || baseline == null) {
            return;
        }
        if (presetId < SetupWizardState.PRESET_MAX_IOS_GLASS || presetId > SetupWizardState.PRESET_CLASSIC) {
            return;
        }
        draft.presetId = presetId;
        draft.presetChosen = true;
        applyPresetVisualDefaults(draft, baseline, presetId);
    }

    private static void applyPresetVisualDefaults(SetupWizardState target, SetupWizardState baseline, int presetId) {
        switch (presetId) {
            case SetupWizardState.PRESET_MAX_IOS_GLASS:
                target.m3Surface = false;
                target.universalLiquidGlass = true;
                target.liquidGlassMaterial = SetupWizardState.GLASS_MATERIAL_EXPRESSIVE;
                target.elasticDragPills = true;
                target.glassMessageMenu = true;
                target.bottomNavMode = SetupWizardState.BOTTOM_NAV_FLOATING;
                target.navigationDrawer = false;
                target.centerTitle = true;
                target.squareFab = false;
                target.dividerStyle = SetupWizardState.DIVIDER_LINE;
                break;
            case SetupWizardState.PRESET_BALANCED_IOS_GLASS:
                target.m3Surface = false;
                target.universalLiquidGlass = true;
                target.liquidGlassMaterial = SetupWizardState.GLASS_MATERIAL_BALANCED;
                target.elasticDragPills = true;
                target.glassMessageMenu = true;
                target.bottomNavMode = SetupWizardState.BOTTOM_NAV_FLOATING;
                target.navigationDrawer = false;
                target.centerTitle = true;
                target.squareFab = false;
                target.dividerStyle = SetupWizardState.DIVIDER_LINE;
                break;
            case SetupWizardState.PRESET_MATERIAL3:
                target.m3Surface = true;
                target.universalLiquidGlass = false;
                target.liquidGlassMaterial = SetupWizardState.GLASS_MATERIAL_BALANCED;
                target.elasticDragPills = false;
                target.glassMessageMenu = false;
                target.bottomNavMode = SetupWizardState.BOTTOM_NAV_SHOW;
                target.navigationDrawer = baseline.navigationDrawer;
                target.centerTitle = false;
                target.squareFab = true;
                target.dividerStyle = SetupWizardState.DIVIDER_SEGMENTS;
                break;
            case SetupWizardState.PRESET_CLASSIC:
            default:
                target.m3Surface = false;
                target.universalLiquidGlass = false;
                target.liquidGlassMaterial = SetupWizardState.GLASS_MATERIAL_BALANCED;
                target.elasticDragPills = false;
                target.glassMessageMenu = true;
                target.bottomNavMode = SetupWizardState.BOTTOM_NAV_SHOW;
                target.navigationDrawer = baseline.navigationDrawer;
                target.centerTitle = false;
                target.squareFab = true;
                target.dividerStyle = SetupWizardState.DIVIDER_LINE;
                break;
        }
    }

    /**
     * Reverts ONLY the current step's fields back to their inherited default (Step 1's chosen
     * preset for Steps 2–3 when a preset was explicitly picked, or {@code baseline} otherwise),
     * preserving earlier steps' customizations, and returns the next step index.
     */
    public static int skipStep(SetupWizardState draft, SetupWizardState baseline, int step) {
        if (draft == null || baseline == null) {
            return Math.min(STEP_SUMMARY, step + 1);
        }
        SetupWizardState inherited = baseline.copy();
        if (draft.presetChosen && draft.presetId >= SetupWizardState.PRESET_MAX_IOS_GLASS
                && draft.presetId <= SetupWizardState.PRESET_CLASSIC) {
            applyPresetVisualDefaults(inherited, baseline, draft.presetId);
        }

        switch (step) {
            case STEP_STYLE:
                draft.presetId = baseline.presetId;
                draft.presetChosen = false;
                draft.m3Surface = baseline.m3Surface;
                draft.universalLiquidGlass = baseline.universalLiquidGlass;
                draft.bottomNavMode = baseline.bottomNavMode;
                draft.navigationDrawer = baseline.navigationDrawer;
                draft.centerTitle = baseline.centerTitle;
                draft.dividerStyle = baseline.dividerStyle;
                draft.squareFab = baseline.squareFab;
                draft.liquidGlassMaterial = baseline.liquidGlassMaterial;
                draft.elasticDragPills = baseline.elasticDragPills;
                draft.glassMessageMenu = baseline.glassMessageMenu;
                break;
            case STEP_LAYOUT:
                draft.bottomNavMode = inherited.bottomNavMode;
                draft.navigationDrawer = inherited.navigationDrawer;
                draft.centerTitle = inherited.centerTitle;
                draft.avatarCorners = baseline.avatarCorners;
                draft.dividerStyle = inherited.dividerStyle;
                draft.squareFab = inherited.squareFab;
                break;
            case STEP_POLISH:
                draft.liquidGlassMaterial = inherited.liquidGlassMaterial;
                draft.elasticDragPills = inherited.elasticDragPills;
                draft.useSystemFont = baseline.useSystemFont;
                draft.customFontActive = baseline.customFontActive;
                draft.iconKey = baseline.iconKey;
                break;
            case STEP_PRIVACY:
                draft.ghostMode = baseline.ghostMode;
                draft.saveDeletedMessages = baseline.saveDeletedMessages;
                draft.saveEditsHistory = baseline.saveEditsHistory;
                draft.localPremium = baseline.localPremium;
                break;
            case STEP_FEATURES:
                draft.iosMessageMenu = baseline.iosMessageMenu;
                draft.keepAttachButton = baseline.keepAttachButton;
                draft.onDeviceAiSummary = baseline.onDeviceAiSummary;
                draft.backgroundKeepAlive = baseline.backgroundKeepAlive;
                draft.pluginsEngine = baseline.pluginsEngine;
                break;
            default:
                break;
        }
        return Math.min(STEP_SUMMARY, step + 1);
    }

    public static int nextStep(int step) {
        return Math.min(STEP_SUMMARY, Math.max(STEP_WELCOME, step + 1));
    }

    public static int prevStep(int step, boolean manualMode) {
        int floor = manualMode ? STEP_STYLE : STEP_WELCOME;
        return Math.max(floor, step - 1);
    }

    public static boolean isFirstScreen(int step, boolean manualMode) {
        return step <= (manualMode ? STEP_STYLE : STEP_WELCOME);
    }

    public static boolean isMaterial3Draft(SetupWizardState draft) {
        return draft != null && !draft.universalLiquidGlass && draft.m3Surface;
    }

    public static boolean shouldShowLiquidGlassControls(SetupWizardState draft) {
        return draft != null && draft.universalLiquidGlass;
    }

    public static boolean shouldShowIosMessageMenuOption(SetupWizardState draft) {
        return !isMaterial3Draft(draft);
    }

    public static int previewSceneForStep(int step) {
        if (step <= STEP_WELCOME) return SCENE_HERO;
        if (step <= STEP_POLISH) return SCENE_CHAT_LIST;
        if (step <= STEP_FEATURES) return SCENE_CHAT_ROOM;
        return SCENE_SUMMARY;
    }

    /** Computes exact per-subsystem dirty flags so untouched subsystems are never invoked on Finish. */
    public static Diff computeDiff(SetupWizardState baseline, SetupWizardState draft) {
        boolean presetChanged = draft.presetChosen
                && draft.presetId >= SetupWizardState.PRESET_MAX_IOS_GLASS
                && draft.presetId <= SetupWizardState.PRESET_CLASSIC
                && draft.presetId != baseline.presetId;

        boolean visualChanged = draft.universalLiquidGlass != baseline.universalLiquidGlass
                || draft.bottomNavMode != baseline.bottomNavMode
                || draft.navigationDrawer != baseline.navigationDrawer
                || draft.centerTitle != baseline.centerTitle
                || draft.avatarCorners != baseline.avatarCorners
                || draft.dividerStyle != baseline.dividerStyle
                || draft.squareFab != baseline.squareFab
                || draft.liquidGlassMaterial != baseline.liquidGlassMaterial
                || draft.elasticDragPills != baseline.elasticDragPills
                || draft.glassMessageMenu != baseline.glassMessageMenu;

        boolean fontChanged = draft.useSystemFont != baseline.useSystemFont
                || !Objects.equals(SetupWizardState.nonNull(draft.customFontActive),
                SetupWizardState.nonNull(baseline.customFontActive));

        boolean iconChanged = !Objects.equals(
                SetupWizardState.nonNullIcon(draft.iconKey),
                SetupWizardState.nonNullIcon(baseline.iconKey));

        boolean ghostChanged = draft.ghostMode != baseline.ghostMode;
        boolean ayuFlagsChanged = draft.saveDeletedMessages != baseline.saveDeletedMessages
                || draft.saveEditsHistory != baseline.saveEditsHistory;
        boolean localPremiumChanged = draft.localPremium != baseline.localPremium;
        boolean iosMessageMenuChanged = shouldShowIosMessageMenuOption(draft)
                && draft.iosMessageMenu != baseline.iosMessageMenu;
        boolean keepAttachChanged = draft.keepAttachButton != baseline.keepAttachButton;
        boolean aiSummaryChanged = draft.onDeviceAiSummary != baseline.onDeviceAiSummary;
        boolean keepAliveChanged = draft.backgroundKeepAlive != baseline.backgroundKeepAlive;
        boolean pluginsChanged = draft.pluginsEngine != baseline.pluginsEngine;

        int count = 0;
        if (presetChanged) count++;
        if (draft.universalLiquidGlass != baseline.universalLiquidGlass) count++;
        if (draft.bottomNavMode != baseline.bottomNavMode) count++;
        if (draft.navigationDrawer != baseline.navigationDrawer) count++;
        if (draft.centerTitle != baseline.centerTitle) count++;
        if (draft.avatarCorners != baseline.avatarCorners) count++;
        if (draft.dividerStyle != baseline.dividerStyle) count++;
        if (draft.squareFab != baseline.squareFab) count++;
        if (draft.liquidGlassMaterial != baseline.liquidGlassMaterial) count++;
        if (draft.elasticDragPills != baseline.elasticDragPills) count++;
        if (draft.glassMessageMenu != baseline.glassMessageMenu) count++;
        if (fontChanged) count++;
        if (iconChanged) count++;
        if (ghostChanged) count++;
        if (draft.saveDeletedMessages != baseline.saveDeletedMessages) count++;
        if (draft.saveEditsHistory != baseline.saveEditsHistory) count++;
        if (localPremiumChanged) count++;
        if (iosMessageMenuChanged) count++;
        if (keepAttachChanged) count++;
        if (aiSummaryChanged) count++;
        if (keepAliveChanged) count++;
        if (pluginsChanged) count++;

        return new Diff(
                presetChanged,
                visualChanged,
                fontChanged,
                iconChanged,
                ghostChanged,
                ayuFlagsChanged,
                localPremiumChanged,
                iosMessageMenuChanged,
                keepAttachChanged,
                aiSummaryChanged,
                keepAliveChanged,
                pluginsChanged,
                count
        );
    }

    /** Pure 11-gate decision table for automatic post-login wizard presentation. */
    public static boolean shouldAutoTrigger(
            String accountId,
            boolean activated,
            boolean alreadyDone,
            boolean pending,
            boolean migrationRestored,
            boolean appLocked,
            boolean hasTos,
            boolean hasBlockingUpdate,
            boolean hasBlockingIntent,
            boolean onCleanMainTabs,
            boolean alreadyShowing) {
        if (accountId == null || accountId.isEmpty()) return false;
        if (!activated) return false;
        if (alreadyDone) return false;
        if (!pending) return false;
        if (migrationRestored) return false;
        if (appLocked) return false;
        if (hasTos) return false;
        if (hasBlockingUpdate) return false;
        if (hasBlockingIntent) return false;
        if (!onCleanMainTabs) return false;
        return !alreadyShowing;
    }

    /**
     * Maps {@code (draft, step)} into 20 normalized {@code [0..1]} spring targets for
     * {@link SetupWizardPreviewView}. Always writes finite clamped values.
     */
    public static void computeSpringTargets(SetupWizardState draft, int step, float[] out) {
        if (out == null || out.length < SPRING_COUNT || draft == null) {
            return;
        }
        final int scene = previewSceneForStep(step);
        final boolean chatRoom = scene == SCENE_CHAT_ROOM;
        final boolean summary = scene == SCENE_SUMMARY;

        out[SP_GLASS_MIX] = draft.universalLiquidGlass ? 1f : 0f;
        out[SP_GLASS_MATERIAL] = draft.universalLiquidGlass
                ? clamp01(draft.liquidGlassMaterial / 2f)
                : 0f;
        out[SP_DOCK_VISIBLE] = draft.bottomNavMode == SetupWizardState.BOTTOM_NAV_HIDE ? 0f : 1f;
        out[SP_DOCK_FLOAT] = draft.bottomNavMode == SetupWizardState.BOTTOM_NAV_FLOATING ? 1f : 0f;
        out[SP_DRAWER_MIX] = draft.navigationDrawer ? 1f : 0f;
        out[SP_CENTER_TITLE] = draft.centerTitle ? 1f : 0f;
        out[SP_AVATAR_CORNER] = clamp01(draft.avatarCorners / (float) SetupWizardState.AVATAR_CORNERS_MAX);
        out[SP_SEGMENT_CARDS] = draft.dividerStyle == SetupWizardState.DIVIDER_SEGMENTS ? 1f : 0f;
        out[SP_DIVIDER_LINE] = draft.dividerStyle == SetupWizardState.DIVIDER_LINE ? 1f : 0f;
        out[SP_SQUARE_FAB] = draft.squareFab ? 1f : 0f;
        out[SP_SCENE_CHAT_ROOM] = chatRoom ? 1f : 0f;
        out[SP_GHOST_MIX] = draft.ghostMode ? 1f : 0f;
        out[SP_DELETED_MIX] = draft.saveDeletedMessages ? 1f : 0f;
        out[SP_EDITED_MIX] = draft.saveEditsHistory ? 1f : 0f;
        out[SP_LOCAL_PREM_MIX] = draft.localPremium ? 1f : 0f;
        out[SP_IOS_MENU_MIX] = (shouldShowIosMessageMenuOption(draft) && draft.iosMessageMenu && step == STEP_FEATURES)
                ? 1f : 0f;
        out[SP_KEEP_ATTACH_MIX] = draft.keepAttachButton ? 1f : 0f;
        out[SP_AI_SUMMARY_MIX] = draft.onDeviceAiSummary ? 1f : 0f;
        out[SP_PLUGINS_MIX] = draft.pluginsEngine ? 1f : 0f;
        out[SP_SUMMARY_LIFT] = summary ? 1f : 0f;
    }

    private static float clamp01(float v) {
        if (!Float.isFinite(v)) return 0f;
        return Math.max(0f, Math.min(1f, v));
    }
}
