package app.exteraless.wizard;

import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.LaunchActivity;

import app.exteraless.demo.DemoBackend;
import app.exteraless.settings.AccountSettingsProfiles;

/**
 * Single lifecycle coordinator for the fullscreen ExFullGram Setup Wizard overlay.
 *
 * Manages auto-trigger gating, manual launch from Settings / deep links, back-gesture
 * handling (including Android 14+ dry-run queries), pause/resume Choreographer suspension,
 * and safe cleanup across account switch, logout, ToS/blocking-update interrupts, and Activity destroy.
 */
public final class SetupWizardController {

    private static final int MAX_TRANSITION_RETRIES = 10;
    private static final long TRANSITION_RETRY_DELAY_MS = 60L;

    private static LaunchActivity activeActivity;
    private static SetupWizardHost activeHost;
    private static SetupWizardOverlay activeOverlay;
    private static int activeAccount = -1;
    private static boolean activeManual;
    private static boolean dismissing;
    private static boolean pendingPosted;
    private static int pendingRetryCount;
    private static int pendingGeneration;
    private static LaunchActivity pendingActivity;

    private SetupWizardController() {
    }

    public static boolean isShowing() {
        return activeOverlay != null;
    }

    public static boolean isShowingFor(@Nullable LaunchActivity activity) {
        return activeOverlay != null && activeActivity == activity;
    }

    public static boolean isSurfaceLight() {
        return activeOverlay != null && activeOverlay.isSurfaceLight();
    }

    private static void cancelPendingCheck() {
        pendingGeneration++;
        pendingPosted = false;
        pendingRetryCount = 0;
        pendingActivity = null;
    }

    private static void dismissIfStaleActivity(LaunchActivity current) {
        if (activeOverlay != null && activeActivity != null
                && (activeActivity != current || activeActivity.isFinishing() || activeActivity.isDestroyed())) {
            dismissImmediate();
        }
        if (pendingPosted && pendingActivity != null
                && (pendingActivity != current || pendingActivity.isFinishing() || pendingActivity.isDestroyed())) {
            cancelPendingCheck();
        }
    }

    public static void maybeShowPending(
            @Nullable LaunchActivity activity,
            @Nullable SetupWizardHost host,
            int account) {
        if (activity == null || host == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        dismissIfStaleActivity(activity);
        if (activeOverlay != null) {
            return;
        }
        if (pendingPosted) {
            if (pendingRetryCount > 0 && !host.isLayoutTransitionInProgress()) {
                pendingGeneration++;
                pendingPosted = false;
                pendingActivity = null;
            } else {
                return;
            }
        }
        if (!SetupWizardPrefs.isPending(account)) {
            return;
        }
        pendingRetryCount = 0;
        schedulePendingCheck(activity, host, account, 0L);
    }

    private static void schedulePendingCheck(
            LaunchActivity activity,
            SetupWizardHost host,
            int account,
            long delayMs) {
        final int gen = ++pendingGeneration;
        pendingPosted = true;
        pendingActivity = activity;
        Runnable check = () -> {
            if (gen != pendingGeneration) {
                return;
            }
            pendingPosted = false;
            pendingActivity = null;
            tryShowPendingNow(activity, host, account);
        };
        if (delayMs > 0L) {
            AndroidUtilities.runOnUIThread(check, delayMs);
        } else {
            AndroidUtilities.runOnUIThread(check);
        }
    }

    private static void tryShowPendingNow(LaunchActivity activity, SetupWizardHost host, int account) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (account != UserConfig.selectedAccount || !UserConfig.isValidAccount(account)) {
            return;
        }
        boolean activated = UserConfig.getInstance(account).isClientActivated()
                || DemoBackend.isTestAccount(account);
        String accountId = activated ? AccountSettingsProfiles.idFor(account) : "";
        boolean canShow = host.canShowSetupWizard();
        boolean hasTos = UserConfig.getInstance(account).unacceptedTermsOfService != null;
        boolean hasBlockingUpdate = SharedConfig.pendingAppUpdate != null
                && SharedConfig.pendingAppUpdate.can_not_skip;

        boolean allow = SetupWizardLogic.shouldAutoTrigger(
                accountId,
                activated,
                SetupWizardPrefs.isDone(account),
                SetupWizardPrefs.isPending(account),
                SetupWizardPrefs.isMigrationRestored(),
                SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter,
                hasTos,
                hasBlockingUpdate,
                !canShow,
                canShow,
                activeOverlay != null
        );
        if (!allow) {
            if (host.isLayoutTransitionInProgress()
                    && pendingRetryCount < MAX_TRANSITION_RETRIES
                    && activeOverlay == null
                    && SetupWizardPrefs.isPending(account)) {
                pendingRetryCount++;
                schedulePendingCheck(activity, host, account, TRANSITION_RETRY_DELAY_MS);
            }
            return;
        }
        pendingRetryCount = 0;
        attachOverlay(activity, host, account, false);
    }

    public static boolean showManual(
            @Nullable LaunchActivity activity,
            @Nullable SetupWizardHost host,
            int account) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return false;
        }
        dismissIfStaleActivity(activity);
        if (!UserConfig.isValidAccount(account)) {
            return false;
        }
        boolean activated = UserConfig.getInstance(account).isClientActivated()
                || DemoBackend.isTestAccount(account);
        if (!activated) {
            return false;
        }
        if (activeOverlay != null) {
            return true;
        }
        attachOverlay(activity, host, account, true);
        return true;
    }

    private static void attachOverlay(
            LaunchActivity activity,
            @Nullable SetupWizardHost host,
            int account,
            boolean manual) {
        FrameLayout container = activity.getMainContainerFrameLayout();
        if (container == null) {
            return;
        }
        dismissing = false;
        activeActivity = activity;
        activeHost = host;
        activeAccount = account;
        activeManual = manual;

        final SetupWizardOverlay[] holder = new SetupWizardOverlay[1];
        SetupWizardOverlay overlay = new SetupWizardOverlay(
                activity,
                host,
                account,
                manual,
                new SetupWizardOverlay.Callback() {
                    @Override
                    public void onFinish(SetupWizardState baseline, SetupWizardState draft) {
                        if (dismissing) {
                            return;
                        }
                        dismissing = true;
                        try {
                            SetupWizardApplier.apply(activity, host, account, baseline, draft);
                            if (!manual) {
                                SetupWizardPrefs.markCompleted(account);
                            }
                        } catch (Throwable e) {
                            FileLog.e(e);
                        }
                        animateAndDetach(holder[0]);
                    }

                    @Override
                    public void onSkipAll() {
                        if (dismissing) {
                            return;
                        }
                        dismissing = true;
                        if (!manual) {
                            SetupWizardPrefs.markSkipped(account);
                        }
                        animateAndDetach(holder[0]);
                    }

                    @Override
                    public void onSurfaceLuminanceChanged() {
                        if (activeOverlay == holder[0] && activeHost != null) {
                            activeHost.onWizardVisibilityChanged(true);
                        }
                    }
                }
        );
        holder[0] = overlay;
        activeOverlay = overlay;
        container.addView(overlay, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        overlay.playEnterAnimation();
        if (host != null) {
            host.onWizardVisibilityChanged(true);
        }
    }

    private static void animateAndDetach(SetupWizardOverlay overlay) {
        overlay.playExitAnimation(() -> detachIfMatches(overlay));
    }

    private static void detachIfMatches(SetupWizardOverlay overlay) {
        if (overlay == null) {
            return;
        }
        if (overlay.getParent() instanceof ViewGroup) {
            ((ViewGroup) overlay.getParent()).removeView(overlay);
        }
        overlay.release();
        if (activeOverlay == overlay) {
            SetupWizardHost prevHost = activeHost;
            activeOverlay = null;
            activeActivity = null;
            activeHost = null;
            activeAccount = -1;
            activeManual = false;
            dismissing = false;
            if (prevHost != null) {
                prevHost.onWizardVisibilityChanged(false);
            }
        }
    }

    /**
     * Intercepts Back presses while the wizard is showing.
     *
     * Contract: when {@code invoked == false} (Android 14+ predictive back start query),
     * returns {@code true} without mutating step state or starting dismissal.
     */
    public static boolean onBackPressed(boolean invoked) {
        if (activeOverlay == null) {
            return false;
        }
        if (dismissing) {
            return true;
        }
        if (!invoked) {
            return true;
        }
        activeOverlay.handleBackAction();
        return true;
    }

    public static void onActivityPaused(@Nullable LaunchActivity activity) {
        if (activity == null || pendingActivity == activity) {
            cancelPendingCheck();
        }
        if (activeOverlay != null && (activity == null || activeActivity == activity)) {
            activeOverlay.onHostPaused();
        }
    }

    public static void onActivityResumed(@Nullable LaunchActivity activity) {
        if (activeOverlay != null && (activity == null || activeActivity == activity)) {
            activeOverlay.onHostResumed();
        }
    }

    /**
     * Dismisses the wizard without marking the account done/skipped (used when ToS,
     * blocking update, or an actionable external intent interrupts onboarding).
     */
    public static void dismissForInterrupt(@Nullable LaunchActivity activity) {
        if (activity == null || pendingActivity == activity) {
            cancelPendingCheck();
        }
        if (activeOverlay == null) {
            return;
        }
        if (activity != null && activeActivity != activity) {
            return;
        }
        dismissImmediate();
    }

    public static void onActivityDestroyed(@Nullable LaunchActivity activity) {
        if (activity == null) {
            return;
        }
        if (pendingActivity == activity) {
            cancelPendingCheck();
        }
        if (activeActivity != activity) {
            return;
        }
        dismissImmediate();
    }

    public static void dismissImmediate() {
        cancelPendingCheck();
        SetupWizardOverlay overlay = activeOverlay;
        if (overlay == null) {
            return;
        }
        overlay.cancelAnimations();
        detachIfMatches(overlay);
    }
}
