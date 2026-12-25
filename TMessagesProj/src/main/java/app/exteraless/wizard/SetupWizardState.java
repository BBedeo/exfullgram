package app.exteraless.wizard;

import java.util.Objects;

/**
 * Pure-Java configuration snapshot for the ExFullGram Setup Wizard.
 *
 * Kept strictly Android-free so every state transition, preset cascade, per-step rollback,
 * diff calculation, and spring target vector can be verified directly in JUnit.
 */
public final class SetupWizardState {

    public static final int PRESET_CUSTOM = -1;
    public static final int PRESET_MAX_IOS_GLASS = 0;
    public static final int PRESET_BALANCED_IOS_GLASS = 1;
    public static final int PRESET_MATERIAL3 = 2;
    public static final int PRESET_CLASSIC = 3;

    public static final int BOTTOM_NAV_SHOW = 0;
    public static final int BOTTOM_NAV_HIDE = 1;
    public static final int BOTTOM_NAV_FLOATING = 2;

    public static final int DIVIDER_HIDDEN = 0;
    public static final int DIVIDER_LINE = 1;
    public static final int DIVIDER_SEGMENTS = 2;

    public static final int AVATAR_CORNERS_MAX = 28;
    public static final int GLASS_MATERIAL_CLEAR = 0;
    public static final int GLASS_MATERIAL_BALANCED = 1;
    public static final int GLASS_MATERIAL_EXPRESSIVE = 2;

    public static final String DEFAULT_ICON_KEY = "ExteralessIcon";

    // Step 1 — Style & Preset
    public int presetId = PRESET_CUSTOM;
    public boolean presetChosen;
    public boolean m3Surface;
    public boolean universalLiquidGlass;

    // Step 2 — Chat list & Navigation
    public int bottomNavMode = BOTTOM_NAV_SHOW;
    public boolean navigationDrawer;
    public boolean centerTitle;
    public int avatarCorners = AVATAR_CORNERS_MAX;
    public int dividerStyle = DIVIDER_LINE;
    public boolean squareFab = true;

    // Step 3 — Glass, Typography & App Icon
    public int liquidGlassMaterial = GLASS_MATERIAL_BALANCED;
    public boolean elasticDragPills;
    public boolean glassMessageMenu = true;
    /** Matches NekoConfig.typeface (true = System font, false = bundled Roboto). */
    public boolean useSystemFont = true;
    /** Non-empty when an imported custom font is currently active in CustomFonts. */
    public String customFontActive = "";
    public String iconKey = DEFAULT_ICON_KEY;

    // Step 4 — Privacy & AyuGram
    public boolean ghostMode;
    public boolean saveDeletedMessages;
    public boolean saveEditsHistory;
    public boolean localPremium;

    // Step 5 — Chats, Local AI & ExFullGram Features
    public boolean iosMessageMenu;
    public boolean keepAttachButton;
    public boolean onDeviceAiSummary;
    public boolean backgroundKeepAlive;
    public boolean pluginsEngine;

    // Step 6 — Account Profile Isolation
    public boolean isolateAccountProfile;

    public SetupWizardState copy() {
        SetupWizardState c = new SetupWizardState();
        c.presetId = presetId;
        c.presetChosen = presetChosen;
        c.m3Surface = m3Surface;
        c.universalLiquidGlass = universalLiquidGlass;
        c.bottomNavMode = bottomNavMode;
        c.navigationDrawer = navigationDrawer;
        c.centerTitle = centerTitle;
        c.avatarCorners = avatarCorners;
        c.dividerStyle = dividerStyle;
        c.squareFab = squareFab;
        c.liquidGlassMaterial = liquidGlassMaterial;
        c.elasticDragPills = elasticDragPills;
        c.glassMessageMenu = glassMessageMenu;
        c.useSystemFont = useSystemFont;
        c.customFontActive = customFontActive == null ? "" : customFontActive;
        c.iconKey = iconKey == null ? DEFAULT_ICON_KEY : iconKey;
        c.ghostMode = ghostMode;
        c.saveDeletedMessages = saveDeletedMessages;
        c.saveEditsHistory = saveEditsHistory;
        c.localPremium = localPremium;
        c.iosMessageMenu = iosMessageMenu;
        c.keepAttachButton = keepAttachButton;
        c.onDeviceAiSummary = onDeviceAiSummary;
        c.backgroundKeepAlive = backgroundKeepAlive;
        c.pluginsEngine = pluginsEngine;
        c.isolateAccountProfile = isolateAccountProfile;
        return c;
    }

    public boolean equalsState(SetupWizardState o) {
        if (o == null) return false;
        return presetId == o.presetId
                && presetChosen == o.presetChosen
                && m3Surface == o.m3Surface
                && universalLiquidGlass == o.universalLiquidGlass
                && bottomNavMode == o.bottomNavMode
                && navigationDrawer == o.navigationDrawer
                && centerTitle == o.centerTitle
                && avatarCorners == o.avatarCorners
                && dividerStyle == o.dividerStyle
                && squareFab == o.squareFab
                && liquidGlassMaterial == o.liquidGlassMaterial
                && elasticDragPills == o.elasticDragPills
                && glassMessageMenu == o.glassMessageMenu
                && useSystemFont == o.useSystemFont
                && Objects.equals(nonNull(customFontActive), nonNull(o.customFontActive))
                && Objects.equals(nonNullIcon(iconKey), nonNullIcon(o.iconKey))
                && ghostMode == o.ghostMode
                && saveDeletedMessages == o.saveDeletedMessages
                && saveEditsHistory == o.saveEditsHistory
                && localPremium == o.localPremium
                && iosMessageMenu == o.iosMessageMenu
                && keepAttachButton == o.keepAttachButton
                && onDeviceAiSummary == o.onDeviceAiSummary
                && backgroundKeepAlive == o.backgroundKeepAlive
                && pluginsEngine == o.pluginsEngine
                && isolateAccountProfile == o.isolateAccountProfile;
    }

    static String nonNull(String s) {
        return s == null ? "" : s;
    }

    static String nonNullIcon(String s) {
        return (s == null || s.isEmpty()) ? DEFAULT_ICON_KEY : s;
    }
}
