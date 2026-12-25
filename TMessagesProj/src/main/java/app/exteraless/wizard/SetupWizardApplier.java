package app.exteraless.wizard;

import androidx.annotation.Nullable;

import com.radolyn.ayugram.utils.AyuState;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.LauncherIconController.LauncherIcon;
import org.telegram.ui.MainTabsLayout;

import app.exteraless.ai.AiConfig;
import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.appearance.AppearancePresets;
import app.exteraless.appearance.CustomFonts;
import app.exteraless.appearance.SheetSurfaceMode;
import app.exteraless.appicons.AppIcons;
import app.exteraless.chats.ChatsConfig;
import app.exteraless.demo.DemoBackend;
import app.exteraless.general.GeneralConfig;
import app.exteraless.plugins.PluginsController;
import app.exteraless.settings.AccountSettingsProfiles;
import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.helpers.CloudSettingsHelper;
import xyz.nextalone.nagram.NaConfig;

/**
 * Reads the current live account baseline and commits the finalized Setup Wizard draft atomically.
 *
 * Never mutates any preference during wizard exploration; untouched external subsystems
 * (AppIcons, PluginsController, BackgroundKeepAlive, CustomFonts) are never triggered.
 */
public final class SetupWizardApplier {

    public interface IconLoadedCallback {
        void onCurrentIconLoaded(String iconKey);
    }

    private SetupWizardApplier() {
    }

    public static int countOtherActivatedAccounts(int activeSlot) {
        int others = 0;
        for (int slot = 0; slot < UserConfig.MAX_ACCOUNT_COUNT; slot++) {
            if (slot == activeSlot) {
                continue;
            }
            if (UserConfig.getInstance(slot).isClientActivated() || DemoBackend.isTestAccount(slot)) {
                others++;
            }
        }
        return others;
    }

    public static SetupWizardState readBaseline(
            int account,
            int otherActivatedCount,
            boolean profilesAlreadyEnabled,
            @Nullable IconLoadedCallback onIconLoaded) {
        AppearanceConfig.ensureLoaded();
        ChatsConfig.ensureLoaded();
        GeneralConfig.init();

        SetupWizardState s = new SetupWizardState();
        s.presetId = AppearancePresets.currentPreset();
        s.presetChosen = false;
        s.m3Surface = SheetSurfaceMode.isM3(null);
        s.universalLiquidGlass = AppearanceConfig.universalLiquidGlass();
        s.bottomNavMode = MainTabsLayout.getBottomNavigationMode();
        s.navigationDrawer = AppearanceConfig.navigationDrawer();
        s.centerTitle = AppearanceConfig.centerTitle();
        s.avatarCorners = AppearanceConfig.avatarCorners.Int();
        s.dividerStyle = AppearanceConfig.dividerStyle.Int();
        s.squareFab = AppearanceConfig.squareFab();
        s.liquidGlassMaterial = AppearanceConfig.liquidGlassMaterial();
        s.elasticDragPills = AppearanceConfig.elasticDragPills.Bool();
        s.glassMessageMenu = AppearanceConfig.glassMessageMenu.Bool();
        s.useSystemFont = NekoConfig.typeface.Bool();
        s.customFontActive = CustomFonts.active();
        s.iconKey = SetupWizardState.DEFAULT_ICON_KEY;

        s.ghostMode = NekoConfig.isGhostModeActive();
        s.saveDeletedMessages = NaConfig.INSTANCE.getEnableSaveDeletedMessages().Bool();
        s.saveEditsHistory = NaConfig.INSTANCE.getEnableSaveEditsHistory().Bool();
        s.localPremium = NekoConfig.localPremium.Bool();

        s.iosMessageMenu = AppearanceConfig.iosMessageMenu.Bool();
        s.keepAttachButton = ChatsConfig.keepAttachButton.Bool();
        s.onDeviceAiSummary = AiConfig.getSummariesOnDevice();
        s.backgroundKeepAlive = GeneralConfig.backgroundKeepAlive();
        s.pluginsEngine = PluginsController.getInstance().isEngineEnabled();

        s.isolateAccountProfile = otherActivatedCount > 0 && !profilesAlreadyEnabled;

        if (onIconLoaded != null) {
            Utilities.globalQueue.postRunnable(() -> {
                String currentKey = SetupWizardState.DEFAULT_ICON_KEY;
                try {
                    LauncherIcon current = AppIcons.current();
                    if (current != null && current.key != null) {
                        currentKey = current.key;
                    }
                } catch (Throwable e) {
                    FileLog.e(e);
                }
                final String resolved = currentKey;
                AndroidUtilities.runOnUIThread(() -> onIconLoaded.onCurrentIconLoaded(resolved));
            });
        }
        return s;
    }

    public static SetupWizardLogic.Diff apply(
            LaunchActivity activity,
            @Nullable SetupWizardHost host,
            int account,
            SetupWizardState baseline,
            SetupWizardState draft) {
        AppearanceConfig.ensureLoaded();
        ChatsConfig.ensureLoaded();
        GeneralConfig.init();

        final SetupWizardLogic.Diff diff = SetupWizardLogic.computeDiff(baseline, draft);
        if (!diff.anyNekoConfigChanged && !diff.anyAppWideChanged && !draft.isolateAccountProfile) {
            return diff;
        }

        // 1. Enable per-account isolation BEFORE writing any nkmrcfg change so existing accounts stay untouched.
        if (draft.isolateAccountProfile && !AccountSettingsProfiles.isEnabled()) {
            try {
                AccountSettingsProfiles.enableForNewAccount(account);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        // 2. Apply all nkmrcfg / Appearance / AyuGram / Chats / General mutations in one batched pass.
        if (diff.anyNekoConfigChanged) {
            AccountSettingsProfiles.runBatched(() -> {
                if (diff.presetChanged) {
                    // Pass null activity so DrawerContainer is synced once by rebuildAllLayoutsAfterWizard.
                    AppearancePresets.applyPreset(draft.presetId, null);
                    applyVisualOverrides(draft, baseline, true);
                    AppearancePresets.refreshAppearance();
                } else if (diff.visualChanged) {
                    applyVisualOverrides(draft, baseline, false);
                    AppearancePresets.refreshAppearance();
                }

                if (diff.fontChanged) {
                    NekoConfig.typeface.setConfigBool(draft.useSystemFont);
                    String targetCustom = SetupWizardState.nonNull(draft.customFontActive);
                    if (!targetCustom.equals(SetupWizardState.nonNull(baseline.customFontActive))) {
                        CustomFonts.select(targetCustom);
                    } else {
                        AndroidUtilities.clearTypefaceCache();
                    }
                }

                if (diff.ghostChanged) {
                    NekoConfig.setGhostMode(draft.ghostMode);
                    AyuState.setAllowReadPacket(false, -1);
                }

                if (diff.ayuFlagsChanged) {
                    NaConfig.INSTANCE.getEnableSaveDeletedMessages().setConfigBool(draft.saveDeletedMessages);
                    NaConfig.INSTANCE.getEnableSaveEditsHistory().setConfigBool(draft.saveEditsHistory);
                }

                if (diff.localPremiumChanged) {
                    NekoConfig.localPremium.setConfigBool(draft.localPremium);
                }

                if (diff.iosMessageMenuChanged) {
                    AppearanceConfig.iosMessageMenu.setConfigBool(draft.iosMessageMenu);
                }

                if (diff.keepAttachChanged) {
                    ChatsConfig.keepAttachButton.setConfigBool(draft.keepAttachButton);
                }

                if (diff.keepAliveChanged) {
                    GeneralConfig.backgroundKeepAlive.setConfigBool(draft.backgroundKeepAlive);
                }
            });
        }

        // 3. Guarded external side effects (isolated per subsystem so an OEM failure never traps the overlay).
        if (diff.aiSummaryChanged) {
            try {
                AiConfig.setSummariesOnDevice(draft.onDeviceAiSummary);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        if (diff.keepAliveChanged) {
            try {
                ApplicationLoader.syncPushConnections();
                ApplicationLoader.startPushService();
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        if (diff.pluginsChanged) {
            try {
                PluginsController.getInstance().setEngineEnabled(draft.pluginsEngine);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        if (diff.iconChanged) {
            try {
                LauncherIcon target = findLauncherIcon(draft.iconKey);
                if (target != null) {
                    AppIcons.apply(target);
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        if (diff.ghostChanged || diff.localPremiumChanged) {
            try {
                NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.mainUserInfoChanged);
                if (diff.localPremiumChanged) {
                    NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.currentUserPremiumStatusChanged);
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        if (diff.anyNekoConfigChanged && !DemoBackend.isTestAccount(account)) {
            try {
                CloudSettingsHelper.getInstance().doAutoSync();
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        // 4. Single-pass UI rebuild while overlay still covers the screen (only when visible UI/config changed).
        if (diff.anyNekoConfigChanged || diff.aiSummaryChanged) {
            try {
                if (host != null) {
                    host.rebuildAllLayoutsAfterWizard(diff.fontChanged);
                } else if (activity != null) {
                    activity.syncDrawerContainerEnabled();
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        return diff;
    }

    private static void applyVisualOverrides(SetupWizardState draft, SetupWizardState baseline, boolean afterPreset) {
        if (afterPreset || draft.bottomNavMode != baseline.bottomNavMode) {
            MainTabsLayout.setBottomNavigationMode(draft.bottomNavMode);
            if (draft.bottomNavMode == SetupWizardState.BOTTOM_NAV_FLOATING) {
                AppearanceConfig.newNavigationBarStyle.setConfigBool(false);
            }
        }
        if (afterPreset || draft.navigationDrawer != baseline.navigationDrawer) {
            AppearanceConfig.navigationDrawer.setConfigBool(draft.navigationDrawer);
        }
        if (afterPreset || draft.centerTitle != baseline.centerTitle) {
            AppearanceConfig.setCenterTitle(draft.centerTitle);
        }
        if (afterPreset || draft.avatarCorners != baseline.avatarCorners) {
            AppearanceConfig.avatarCorners.setConfigInt(draft.avatarCorners);
        }
        if (afterPreset || draft.dividerStyle != baseline.dividerStyle) {
            AppearanceConfig.dividerStyle.setConfigInt(draft.dividerStyle);
            NaConfig.INSTANCE.getHideDividers().setConfigBool(
                    draft.dividerStyle == SetupWizardState.DIVIDER_HIDDEN);
            AppearanceConfig.segmentedDialogs.setConfigBool(
                    draft.dividerStyle == SetupWizardState.DIVIDER_SEGMENTS);
            if (draft.dividerStyle == SetupWizardState.DIVIDER_SEGMENTS) {
                AppearanceConfig.separateHeaders.setConfigBool(true);
            }
        }
        if (afterPreset || draft.squareFab != baseline.squareFab) {
            AppearanceConfig.squareFab.setConfigBool(draft.squareFab);
        }
        if (afterPreset || draft.liquidGlassMaterial != baseline.liquidGlassMaterial) {
            AppearanceConfig.liquidGlassMaterial.setConfigInt(draft.liquidGlassMaterial);
        }
        if (afterPreset || draft.elasticDragPills != baseline.elasticDragPills) {
            AppearanceConfig.elasticDragPills.setConfigBool(draft.elasticDragPills);
        }
        if (!afterPreset && draft.universalLiquidGlass != baseline.universalLiquidGlass) {
            AppearanceConfig.universalLiquidGlass.setConfigBool(draft.universalLiquidGlass);
        }
        if (!afterPreset && draft.glassMessageMenu != baseline.glassMessageMenu) {
            AppearanceConfig.glassMessageMenu.setConfigBool(draft.glassMessageMenu);
        }
    }

    @Nullable
    public static LauncherIcon findLauncherIcon(String key) {
        if (key == null) {
            return null;
        }
        for (LauncherIcon icon : LauncherIcon.values()) {
            if (key.equals(icon.key)) {
                return icon;
            }
        }
        return null;
    }
}
