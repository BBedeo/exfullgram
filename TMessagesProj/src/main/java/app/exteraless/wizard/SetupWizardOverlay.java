package app.exteraless.wizard;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.LauncherIconController.LauncherIcon;

import java.util.ArrayList;
import java.util.Locale;

import app.exteraless.general.RomBackgroundHelper;
import app.exteraless.settings.AccountSettingsProfiles;

/**
 * Fullscreen responsive ExFullGram Setup Wizard overlay.
 *
 * Features:
 * - Portrait stacked layout and inset-aware 2-column landscape/tablet layout.
 * - Single persistent {@link SetupWizardPreviewView} smoothly morphing across all 7 screens.
 * - Full skip ("Skip all") and per-step skip ("Skip step") with exact rollback semantics.
 * - Explicit {@link LocaleController#isRTL} layout discipline, 4-edge {@link WindowInsetsCompat},
 *   and self-contained bounded pill toggles immune to external switch overhang/clipping.
 */
public final class SetupWizardOverlay extends FrameLayout
        implements NotificationCenter.NotificationCenterDelegate {

    public interface Callback {
        void onFinish(SetupWizardState baseline, SetupWizardState draft);
        void onSkipAll();
        void onSurfaceLuminanceChanged();
    }

    private static final LauncherIcon[] CURATED_ICONS = {
            LauncherIcon.EXTERALESS,
            LauncherIcon.BLUEPRINT,
            LauncherIcon.AYU,
            LauncherIcon.FLOPPI_VIOLET,
            LauncherIcon.FLOPPI_AURORA,
            LauncherIcon.FLOPPI_CHROME,
            LauncherIcon.TELEGRAM
    };

    private final Callback callback;
    private final boolean manualMode;
    private final int otherActivatedAccounts;
    private final boolean profilesAlreadyEnabled;

    private final SetupWizardState baseline;
    private final SetupWizardState draft;
    private boolean userPickedIcon;
    private int currentStep;
    private boolean released;
    private boolean committing;

    // Insets & responsive mode
    private int insetLeft;
    private int insetTop;
    private int insetRight;
    private int insetBottom;
    private boolean twoColumnMode;
    private boolean previewVisible = true;

    // Theme palette
    private int colorBg;
    private int colorSurface;
    private int colorSurfaceSelected;
    private int colorBorder;
    private int colorTextPrimary;
    private int colorTextSecondary;
    private int colorAccent;
    private int colorOnAccent;
    private boolean surfaceLight;

    // Persistent views
    private final LinearLayout topBar;
    private final TextView backButton;
    private final StepProgressView progressView;
    private final TextView stepCounterText;
    private final TextView skipAllButton;

    private final LinearLayout previewContainer;
    private final SetupWizardPreviewView previewView;
    private final TextView previewCaptionView;

    private final ScrollView stepScrollView;
    private final FrameLayout stepContentHost;
    private LinearLayout activeStepContainer;

    private final LinearLayout bottomBar;
    private final TextView skipStepButton;
    private final TextView primaryButton;

    public SetupWizardOverlay(
            LaunchActivity activity,
            @Nullable SetupWizardHost host,
            int account,
            boolean manual,
            Callback callback) {
        super(activity);
        this.callback = callback;
        this.manualMode = manual;
        this.otherActivatedAccounts = SetupWizardApplier.countOtherActivatedAccounts(account);
        this.profilesAlreadyEnabled = AccountSettingsProfiles.isEnabled();
        this.currentStep = manual ? SetupWizardLogic.STEP_STYLE : SetupWizardLogic.STEP_WELCOME;

        this.baseline = SetupWizardApplier.readBaseline(
                account,
                otherActivatedAccounts,
                profilesAlreadyEnabled,
                this::onAsyncIconResolved);
        this.draft = baseline.copy();

        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);

        refreshPalette();

        // Top Bar
        topBar = new LinearLayout(activity);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        addView(topBar);

        backButton = makeTopGhostButton(activity);
        backButton.setText(LocaleController.isRTL ? "→" : "←");
        backButton.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        backButton.setOnClickListener(v -> handleBackAction());

        progressView = new StepProgressView(activity);

        stepCounterText = new TextView(activity);
        stepCounterText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        stepCounterText.setTypeface(AndroidUtilities.bold());
        stepCounterText.setSingleLine(true);
        stepCounterText.setGravity(Gravity.CENTER);
        stepCounterText.setFontFeatureSettings("tnum");

        skipAllButton = makeTopGhostButton(activity);
        skipAllButton.setText(getString(R.string.EFGSetupWizardSkipAll));
        skipAllButton.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        skipAllButton.setOnClickListener(v -> {
            if (!committing) {
                callback.onSkipAll();
            }
        });

        assembleTopBarChildren();

        // Persistent Preview Panel (vertical LinearLayout so caption sits cleanly below the mini-phone bezel)
        previewContainer = new LinearLayout(activity);
        previewContainer.setOrientation(LinearLayout.VERTICAL);
        previewView = new SetupWizardPreviewView(activity);
        previewContainer.addView(previewView, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, 0, 1f));

        previewCaptionView = new TextView(activity);
        previewCaptionView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        previewCaptionView.setGravity(Gravity.CENTER);
        previewCaptionView.setSingleLine(true);
        previewCaptionView.setEllipsize(TextUtils.TruncateAt.END);
        previewContainer.addView(previewCaptionView, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 12, 2, 12, 2));
        addView(previewContainer);

        // Scrollable Step Content Host
        stepScrollView = new ScrollView(activity);
        stepScrollView.setFillViewport(true);
        stepScrollView.setVerticalScrollBarEnabled(false);
        stepScrollView.setOverScrollMode(OVER_SCROLL_NEVER);
        stepContentHost = new FrameLayout(activity);
        stepScrollView.addView(stepContentHost, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(stepScrollView);

        // Bottom CTA Bar
        bottomBar = new LinearLayout(activity);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        addView(bottomBar);

        skipStepButton = new TextView(activity);
        skipStepButton.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        skipStepButton.setTypeface(AndroidUtilities.bold());
        skipStepButton.setGravity(Gravity.CENTER);
        skipStepButton.setSingleLine(true);
        skipStepButton.setEllipsize(TextUtils.TruncateAt.END);
        skipStepButton.setPadding(dp(14), 0, dp(14), 0);
        attachPressFeedback(skipStepButton);
        skipStepButton.setOnClickListener(v -> handleSkipStep());

        primaryButton = new TextView(activity);
        primaryButton.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        primaryButton.setTypeface(AndroidUtilities.bold());
        primaryButton.setGravity(Gravity.CENTER);
        primaryButton.setSingleLine(true);
        primaryButton.setEllipsize(TextUtils.TruncateAt.END);
        primaryButton.setPadding(dp(18), 0, dp(18), 0);
        attachPressFeedback(primaryButton);
        primaryButton.setOnClickListener(v -> handlePrimaryAction());

        assembleBottomBarChildren();

        // 4-edge WindowInsetsCompat (API 35/36 edge-to-edge + display cutout safe)
        ViewCompat.setOnApplyWindowInsetsListener(this, (v, windowInsets) -> {
            Insets sys = AndroidUtilities.getDefaultWindowInsets(windowInsets, false);
            if (sys.left != insetLeft || sys.top != insetTop
                    || sys.right != insetRight || sys.bottom != insetBottom) {
                insetLeft = sys.left;
                insetTop = sys.top;
                insetRight = sys.right;
                insetBottom = sys.bottom;
                requestLayout();
            }
            return WindowInsetsCompat.CONSUMED;
        });

        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.didSetNewTheme);

        applyChromeColors();
        previewView.setState(draft, currentStep, false);
        rebuildStepContent(0, false);
        updateNavigationChrome(false);
    }

    private void onAsyncIconResolved(String resolvedKey) {
        if (released || resolvedKey == null || baseline == null || draft == null) {
            return;
        }
        baseline.iconKey = resolvedKey;
        if (!userPickedIcon) {
            draft.iconKey = resolvedKey;
            if (currentStep == SetupWizardLogic.STEP_POLISH) {
                rebuildStepContent(0, false);
            }
        }
    }

    private void assembleTopBarChildren() {
        topBar.removeAllViews();
        final boolean rtl = LocaleController.isRTL;
        if (!rtl) {
            topBar.addView(backButton, LayoutHelper.createLinear(38, 38, Gravity.CENTER_VERTICAL, 0, 0, 8, 0));
            topBar.addView(progressView, LayoutHelper.createLinear(0, 12, 1f, Gravity.CENTER_VERTICAL, 4, 0, 8, 0));
            topBar.addView(stepCounterText, LayoutHelper.createLinear(36, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 0, 0, 8, 0));
            topBar.addView(skipAllButton, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 36, Gravity.CENTER_VERTICAL));
        } else {
            topBar.addView(skipAllButton, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 36, Gravity.CENTER_VERTICAL, 0, 0, 8, 0));
            topBar.addView(stepCounterText, LayoutHelper.createLinear(36, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 0, 0, 8, 0));
            topBar.addView(progressView, LayoutHelper.createLinear(0, 12, 1f, Gravity.CENTER_VERTICAL, 4, 0, 8, 0));
            topBar.addView(backButton, LayoutHelper.createLinear(38, 38, Gravity.CENTER_VERTICAL));
        }
    }

    private void assembleBottomBarChildren() {
        bottomBar.removeAllViews();
        final boolean rtl = LocaleController.isRTL;
        if (!rtl) {
            bottomBar.addView(skipStepButton, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 48, Gravity.CENTER_VERTICAL, 0, 0, 10, 0));
            bottomBar.addView(primaryButton, LayoutHelper.createLinear(0, 48, 1f, Gravity.CENTER_VERTICAL));
        } else {
            bottomBar.addView(primaryButton, LayoutHelper.createLinear(0, 48, 1f, Gravity.CENTER_VERTICAL, 0, 0, 10, 0));
            bottomBar.addView(skipStepButton, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 48, Gravity.CENTER_VERTICAL));
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        ViewCompat.requestApplyInsets(this);
    }

    public boolean isSurfaceLight() {
        return surfaceLight;
    }

    public void onHostPaused() {
        previewView.pauseMotion();
    }

    public void onHostResumed() {
        previewView.resumeMotion();
    }

    public void playEnterAnimation() {
        setAlpha(0f);
        setScaleX(0.97f);
        setScaleY(0.97f);
        animate().cancel();
        animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(260)
                .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                .setListener(null)
                .start();
    }

    public void playExitAnimation(Runnable onEnd) {
        animate().cancel();
        animate()
                .alpha(0f)
                .scaleX(0.97f)
                .scaleY(0.97f)
                .setDuration(220)
                .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                .setListener(new AnimatorListenerAdapter() {
                    private boolean fired;

                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (!fired) {
                            fired = true;
                            if (onEnd != null) onEnd.run();
                        }
                    }

                    @Override
                    public void onAnimationCancel(Animator animation) {
                        if (!fired) {
                            fired = true;
                            if (onEnd != null) onEnd.run();
                        }
                    }
                })
                .start();
    }

    public void cancelAnimations() {
        animate().cancel();
        if (activeStepContainer != null) {
            activeStepContainer.animate().cancel();
        }
        previewView.pauseMotion();
    }

    public void release() {
        if (released) {
            return;
        }
        released = true;
        cancelAnimations();
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetNewTheme);
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.didSetNewTheme && !released) {
            boolean prevLight = surfaceLight;
            refreshPalette();
            applyChromeColors();
            previewView.updateThemeColors();
            rebuildStepContent(0, false);
            if (prevLight != surfaceLight) {
                callback.onSurfaceLuminanceChanged();
            }
        }
    }

    public void handleBackAction() {
        if (committing) {
            return;
        }
        if (SetupWizardLogic.isFirstScreen(currentStep, manualMode)) {
            callback.onSkipAll();
            return;
        }
        int prev = SetupWizardLogic.prevStep(currentStep, manualMode);
        navigateToStep(prev, -1);
    }

    private void handleSkipStep() {
        if (committing) {
            return;
        }
        if (currentStep == SetupWizardLogic.STEP_WELCOME) {
            callback.onSkipAll();
            return;
        }
        if (currentStep >= SetupWizardLogic.STEP_STYLE && currentStep <= SetupWizardLogic.STEP_FEATURES) {
            int next = SetupWizardLogic.skipStep(draft, baseline, currentStep);
            if (currentStep == SetupWizardLogic.STEP_POLISH) {
                userPickedIcon = false;
            }
            navigateToStep(next, +1);
        }
    }

    private void handlePrimaryAction() {
        if (committing) {
            return;
        }
        if (currentStep == SetupWizardLogic.STEP_SUMMARY) {
            committing = true;
            callback.onFinish(baseline, draft);
            return;
        }
        int next = SetupWizardLogic.nextStep(currentStep);
        navigateToStep(next, +1);
    }

    private void navigateToStep(int targetStep, int direction) {
        if (targetStep == currentStep) {
            return;
        }
        currentStep = targetStep;
        previewView.setState(draft, currentStep, true);
        updateNavigationChrome(true);
        rebuildStepContent(direction, true);
    }

    private void notifyDraftChanged() {
        previewView.setState(draft, currentStep, true);
    }

    private void refreshPalette() {
        int bg = Theme.getColor(Theme.key_windowBackgroundWhite);
        int grayBg = Theme.getColor(Theme.key_windowBackgroundGray);
        surfaceLight = ColorUtils.calculateLuminance(bg) > 0.5;
        colorBg = surfaceLight ? bg : blend(bg, 0xFF0E141C, 0.25f);
        colorSurface = surfaceLight
                ? blend(grayBg == 0 ? 0xFFF2F5FA : grayBg, 0xFFFFFFFF, 0.35f)
                : blend(bg, 0xFF222D3B, 0.55f);
        colorAccent = Theme.getColor(Theme.key_featuredStickers_addButton);
        if (colorAccent == 0) {
            colorAccent = 0xFF3390EC;
        }
        colorOnAccent = ColorUtils.calculateLuminance(colorAccent) > 0.65 ? 0xFF0F172A : 0xFFFFFFFF;
        colorSurfaceSelected = ColorUtils.setAlphaComponent(colorAccent, surfaceLight ? 24 : 42);
        colorBorder = surfaceLight ? 0x1A0F172A : 0x22FFFFFF;
        colorTextPrimary = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        if (colorTextPrimary == 0) {
            colorTextPrimary = surfaceLight ? 0xFF111827 : 0xFFF1F5F9;
        }
        colorTextSecondary = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText);
        if (colorTextSecondary == 0) {
            colorTextSecondary = surfaceLight ? 0xFF64748B : 0xFF94A3B8;
        }
    }

    private void applyChromeColors() {
        setBackgroundColor(colorBg);
        backButton.setTextColor(colorTextPrimary);
        backButton.setBackground(makeRoundedDrawable(colorSurface, 0, dp(19)));
        skipAllButton.setTextColor(colorTextSecondary);
        skipAllButton.setBackground(makeRoundedDrawable(Color.TRANSPARENT, 0, dp(18)));
        stepCounterText.setTextColor(colorTextSecondary);
        previewCaptionView.setTextColor(colorTextSecondary);
        progressView.setColors(colorAccent, colorSurface);

        skipStepButton.setTextColor(colorTextPrimary);
        skipStepButton.setBackground(makeRoundedDrawable(colorSurface, colorBorder, dp(14)));

        primaryButton.setTextColor(colorOnAccent);
        primaryButton.setBackground(makeRoundedDrawable(colorAccent, 0, dp(14)));
    }

    private void updateNavigationChrome(boolean animated) {
        final boolean isWelcome = currentStep == SetupWizardLogic.STEP_WELCOME;
        final boolean isSummary = currentStep == SetupWizardLogic.STEP_SUMMARY;
        final boolean isConfigStep = currentStep >= SetupWizardLogic.STEP_STYLE
                && currentStep <= SetupWizardLogic.STEP_FEATURES;

        backButton.setVisibility(SetupWizardLogic.isFirstScreen(currentStep, manualMode)
                ? (manualMode ? VISIBLE : INVISIBLE)
                : VISIBLE);
        backButton.setText(SetupWizardLogic.isFirstScreen(currentStep, manualMode) && manualMode
                ? "×"
                : (LocaleController.isRTL ? "→" : "←"));

        progressView.setVisibility(isWelcome ? INVISIBLE : VISIBLE);
        progressView.setProgress(isSummary ? SetupWizardLogic.CONFIG_STEP_COUNT : currentStep, animated);

        if (isConfigStep) {
            stepCounterText.setVisibility(VISIBLE);
            stepCounterText.setText(String.format(Locale.US, "%d / %d",
                    currentStep, SetupWizardLogic.CONFIG_STEP_COUNT));
        } else {
            stepCounterText.setVisibility(GONE);
        }

        skipAllButton.setVisibility(isSummary ? INVISIBLE : VISIBLE);

        if (isWelcome) {
            skipStepButton.setVisibility(VISIBLE);
            skipStepButton.setText(getString(R.string.EFGSetupWizardSkipAll));
            primaryButton.setText(getString(R.string.EFGSetupWizardStart));
        } else if (isSummary) {
            skipStepButton.setVisibility(GONE);
            primaryButton.setText(getString(R.string.EFGSetupWizardApply));
        } else {
            skipStepButton.setVisibility(VISIBLE);
            skipStepButton.setText(getString(R.string.EFGSetupWizardSkipStep));
            primaryButton.setText(getString(R.string.EFGSetupWizardNext));
        }

        previewCaptionView.setText(captionForStep(currentStep));
    }

    private String captionForStep(int step) {
        switch (step) {
            case SetupWizardLogic.STEP_WELCOME:
                return getString(R.string.EFGSetupWizardPreviewHero);
            case SetupWizardLogic.STEP_STYLE:
            case SetupWizardLogic.STEP_LAYOUT:
            case SetupWizardLogic.STEP_POLISH:
                return getString(R.string.EFGSetupWizardPreviewList);
            case SetupWizardLogic.STEP_PRIVACY:
            case SetupWizardLogic.STEP_FEATURES:
                return getString(R.string.EFGSetupWizardPreviewChat);
            default:
                return getString(R.string.EFGSetupWizardPreviewSummary);
        }
    }

    private void rebuildStepContent(int direction, boolean animated) {
        final Context ctx = getContext();
        final LinearLayout nextContainer = new LinearLayout(ctx);
        nextContainer.setOrientation(LinearLayout.VERTICAL);
        nextContainer.setPadding(dp(20), dp(4), dp(20), dp(16));

        switch (currentStep) {
            case SetupWizardLogic.STEP_WELCOME:
                buildWelcomeStep(ctx, nextContainer);
                break;
            case SetupWizardLogic.STEP_STYLE:
                buildStyleStep(ctx, nextContainer);
                break;
            case SetupWizardLogic.STEP_LAYOUT:
                buildLayoutStep(ctx, nextContainer);
                break;
            case SetupWizardLogic.STEP_POLISH:
                buildPolishStep(ctx, nextContainer);
                break;
            case SetupWizardLogic.STEP_PRIVACY:
                buildPrivacyStep(ctx, nextContainer);
                break;
            case SetupWizardLogic.STEP_FEATURES:
                buildFeaturesStep(ctx, nextContainer);
                break;
            case SetupWizardLogic.STEP_SUMMARY:
            default:
                buildSummaryStep(ctx, nextContainer);
                break;
        }

        final LinearLayout outgoing = activeStepContainer;
        activeStepContainer = nextContainer;
        stepScrollView.scrollTo(0, 0);

        stepContentHost.removeAllViews();
        stepContentHost.addView(nextContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (outgoing != null) {
            outgoing.animate().cancel();
        }
        if (animated && direction != 0) {
            final float rtlSign = LocaleController.isRTL ? -1f : 1f;
            nextContainer.setAlpha(0f);
            nextContainer.setTranslationX(dp(24) * direction * rtlSign);
            nextContainer.animate()
                    .alpha(1f)
                    .translationX(0f)
                    .setDuration(220)
                    .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                    .start();
        }
    }

    // ---- Step Builders ----

    private void buildWelcomeStep(Context ctx, LinearLayout root) {
        addStepHeader(ctx, root,
                getString(R.string.EFGSetupWizardWelcomeTitle),
                getString(R.string.EFGSetupWizardWelcomeDesc));
        addInfoBullet(ctx, root, getString(R.string.EFGSetupWizardPillarVisualTitle),
                getString(R.string.EFGSetupWizardPillarVisualDesc));
        addInfoBullet(ctx, root, getString(R.string.EFGSetupWizardPillarPrivacyTitle),
                getString(R.string.EFGSetupWizardPillarPrivacyDesc));
        addInfoBullet(ctx, root, getString(R.string.EFGSetupWizardPillarExtrasTitle),
                getString(R.string.EFGSetupWizardPillarExtrasDesc));
    }

    private void buildStyleStep(Context ctx, LinearLayout root) {
        addStepHeader(ctx, root,
                getString(R.string.EFGSetupWizardStep1Title),
                getString(R.string.EFGSetupWizardStep1Desc));
        addPresetCard(ctx, root, SetupWizardState.PRESET_MAX_IOS_GLASS,
                getString(R.string.OEAppearancePresetMaxIosGlass),
                getString(R.string.OEAppearancePresetMaxIosGlassInfo));
        addPresetCard(ctx, root, SetupWizardState.PRESET_BALANCED_IOS_GLASS,
                getString(R.string.OEAppearancePresetBalancedIosGlass),
                getString(R.string.OEAppearancePresetBalancedIosGlassInfo));
        addPresetCard(ctx, root, SetupWizardState.PRESET_MATERIAL3,
                getString(R.string.OEAppearancePresetMaterial3),
                getString(R.string.OEAppearancePresetMaterial3Info));
        addPresetCard(ctx, root, SetupWizardState.PRESET_CLASSIC,
                getString(R.string.OEAppearancePresetClassic),
                getString(R.string.OEAppearancePresetClassicInfo));
    }

    private void buildLayoutStep(Context ctx, LinearLayout root) {
        addStepHeader(ctx, root,
                getString(R.string.EFGSetupWizardStep2Title),
                getString(R.string.EFGSetupWizardStep2Desc));

        addSegmentedGroup(ctx, root,
                getString(R.string.EFGSetupWizardDockLabel),
                new String[]{
                        getString(R.string.EFGSetupWizardDockFloating),
                        getString(R.string.EFGSetupWizardDockStandard),
                        getString(R.string.EFGSetupWizardDockHidden)
                },
                draft.bottomNavMode == SetupWizardState.BOTTOM_NAV_FLOATING ? 0
                        : (draft.bottomNavMode == SetupWizardState.BOTTOM_NAV_HIDE ? 2 : 1),
                idx -> {
                    draft.bottomNavMode = idx == 0 ? SetupWizardState.BOTTOM_NAV_FLOATING
                            : (idx == 2 ? SetupWizardState.BOTTOM_NAV_HIDE : SetupWizardState.BOTTOM_NAV_SHOW);
                    notifyDraftChanged();
                });

        addSegmentedGroup(ctx, root,
                getString(R.string.EFGSetupWizardAvatarLabel),
                new String[]{
                        getString(R.string.EFGSetupWizardAvatarRound),
                        getString(R.string.EFGSetupWizardAvatarRounded),
                        getString(R.string.EFGSetupWizardAvatarSquare)
                },
                draft.avatarCorners >= 22 ? 0 : (draft.avatarCorners >= 12 ? 1 : 2),
                idx -> {
                    draft.avatarCorners = idx == 0 ? 28 : (idx == 1 ? 16 : 8);
                    notifyDraftChanged();
                });

        addSegmentedGroup(ctx, root,
                getString(R.string.EFGSetupWizardDividerLabel),
                new String[]{
                        getString(R.string.EFGSetupWizardDividerCards),
                        getString(R.string.EFGSetupWizardDividerLine),
                        getString(R.string.EFGSetupWizardDividerNone)
                },
                draft.dividerStyle == SetupWizardState.DIVIDER_SEGMENTS ? 0
                        : (draft.dividerStyle == SetupWizardState.DIVIDER_HIDDEN ? 2 : 1),
                idx -> {
                    draft.dividerStyle = idx == 0 ? SetupWizardState.DIVIDER_SEGMENTS
                            : (idx == 2 ? SetupWizardState.DIVIDER_HIDDEN : SetupWizardState.DIVIDER_LINE);
                    notifyDraftChanged();
                });

        addToggleRow(ctx, root,
                getString(R.string.EFGSetupWizardDrawerTitle),
                getString(R.string.EFGSetupWizardDrawerDesc),
                draft.navigationDrawer,
                v -> {
                    draft.navigationDrawer = v;
                    notifyDraftChanged();
                });

        addToggleRow(ctx, root,
                getString(R.string.EFGSetupWizardCenterTitle),
                getString(R.string.EFGSetupWizardCenterTitleDesc),
                draft.centerTitle,
                v -> {
                    draft.centerTitle = v;
                    notifyDraftChanged();
                });

        addToggleRow(ctx, root,
                getString(R.string.EFGSetupWizardSquareFabTitle),
                getString(R.string.EFGSetupWizardSquareFabDesc),
                draft.squareFab,
                v -> {
                    draft.squareFab = v;
                    notifyDraftChanged();
                });
    }

    private void buildPolishStep(Context ctx, LinearLayout root) {
        addStepHeader(ctx, root,
                getString(R.string.EFGSetupWizardStep3Title),
                getString(R.string.EFGSetupWizardStep3Desc));

        // Dependent Liquid Glass block (shown ONLY when Step 1 enabled Liquid Glass)
        if (SetupWizardLogic.shouldShowLiquidGlassControls(draft)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                addSegmentedGroup(ctx, root,
                        getString(R.string.EFGSetupWizardGlassMaterialLabel),
                        new String[]{
                                getString(R.string.EFGSetupWizardGlassClear),
                                getString(R.string.EFGSetupWizardGlassBalanced),
                                getString(R.string.EFGSetupWizardGlassExpressive)
                        },
                        draft.liquidGlassMaterial,
                        idx -> {
                            draft.liquidGlassMaterial = idx;
                            notifyDraftChanged();
                        });
            } else {
                addNoticeBanner(ctx, root, getString(R.string.EFGSetupWizardGlassApiNote));
            }
            addToggleRow(ctx, root,
                    getString(R.string.EFGSetupWizardElasticTitle),
                    getString(R.string.EFGSetupWizardElasticDesc),
                    draft.elasticDragPills,
                    v -> {
                        draft.elasticDragPills = v;
                        notifyDraftChanged();
                    });
        }

        // Typography selector (preserves imported custom font unless explicitly changed)
        final boolean hasCustom = !TextUtils.isEmpty(baseline.customFontActive);
        final String[] fontLabels = hasCustom
                ? new String[]{
                        getString(R.string.OEAppearanceCustomFontDefault),
                        getString(R.string.OEAppearanceCustomFontSystem),
                        getString(R.string.EFGSetupWizardCustomFontKeep)
                }
                : new String[]{
                        getString(R.string.OEAppearanceCustomFontDefault),
                        getString(R.string.OEAppearanceCustomFontSystem)
                };
        final int fontSelected = !TextUtils.isEmpty(draft.customFontActive)
                ? 2 : (draft.useSystemFont ? 1 : 0);
        addSegmentedGroup(ctx, root,
                getString(R.string.EFGSetupWizardFontLabel),
                fontLabels,
                fontSelected,
                idx -> {
                    if (idx == 0) {
                        draft.useSystemFont = false;
                        draft.customFontActive = "";
                    } else if (idx == 1) {
                        draft.useSystemFont = true;
                        draft.customFontActive = "";
                    } else {
                        draft.customFontActive = baseline.customFontActive;
                        draft.useSystemFont = baseline.useSystemFont;
                    }
                    notifyDraftChanged();
                });

        // Curated App Icon quick picker (uses public LauncherIcon.background / foreground drawables)
        addSectionLabel(ctx, root, getString(R.string.EFGSetupWizardIconLabel));
        addIconPickerStrip(ctx, root);
    }

    private void buildPrivacyStep(Context ctx, LinearLayout root) {
        addStepHeader(ctx, root,
                getString(R.string.EFGSetupWizardStep4Title),
                getString(R.string.EFGSetupWizardStep4Desc));

        addToggleRow(ctx, root,
                getString(R.string.EFGSetupWizardGhostTitle),
                getString(R.string.EFGSetupWizardGhostDesc),
                draft.ghostMode,
                v -> {
                    draft.ghostMode = v;
                    notifyDraftChanged();
                });

        addToggleRow(ctx, root,
                getString(R.string.EFGSetupWizardDeletedTitle),
                getString(R.string.EFGSetupWizardDeletedDesc),
                draft.saveDeletedMessages,
                v -> {
                    draft.saveDeletedMessages = v;
                    notifyDraftChanged();
                });

        addToggleRow(ctx, root,
                getString(R.string.EFGSetupWizardEditsTitle),
                getString(R.string.EFGSetupWizardEditsDesc),
                draft.saveEditsHistory,
                v -> {
                    draft.saveEditsHistory = v;
                    notifyDraftChanged();
                });

        addToggleRow(ctx, root,
                getString(R.string.EFGSetupWizardLocalPremiumTitle),
                getString(R.string.EFGSetupWizardLocalPremiumDesc),
                draft.localPremium,
                v -> {
                    draft.localPremium = v;
                    notifyDraftChanged();
                });
    }

    private void buildFeaturesStep(Context ctx, LinearLayout root) {
        addStepHeader(ctx, root,
                getString(R.string.EFGSetupWizardStep5Title),
                getString(R.string.EFGSetupWizardStep5Desc));

        // Matches IosMessageMenu.enabled(): hidden under Material 3 surface
        if (SetupWizardLogic.shouldShowIosMessageMenuOption(draft)) {
            addToggleRow(ctx, root,
                    getString(R.string.EFGSetupWizardIosMenuTitle),
                    getString(R.string.EFGSetupWizardIosMenuDesc),
                    draft.iosMessageMenu,
                    v -> {
                        draft.iosMessageMenu = v;
                        notifyDraftChanged();
                    });
        }

        addToggleRow(ctx, root,
                getString(R.string.EFGSetupWizardKeepAttachTitle),
                getString(R.string.EFGSetupWizardKeepAttachDesc),
                draft.keepAttachButton,
                v -> {
                    draft.keepAttachButton = v;
                    notifyDraftChanged();
                });

        addToggleRow(ctx, root,
                getString(R.string.EFGSetupWizardAiSummaryTitle),
                getString(R.string.EFGSetupWizardAiSummaryDesc),
                draft.onDeviceAiSummary,
                v -> {
                    draft.onDeviceAiSummary = v;
                    notifyDraftChanged();
                });

        String keepAliveDesc = RomBackgroundHelper.isChineseOem()
                ? getString(R.string.EFGSetupWizardKeepAliveOemDesc)
                : getString(R.string.EFGSetupWizardKeepAliveDesc);
        addToggleRow(ctx, root,
                getString(R.string.EFGSetupWizardKeepAliveTitle),
                keepAliveDesc,
                draft.backgroundKeepAlive,
                v -> {
                    draft.backgroundKeepAlive = v;
                    notifyDraftChanged();
                });

        addToggleRow(ctx, root,
                getString(R.string.EFGSetupWizardPluginsTitle),
                getString(R.string.EFGSetupWizardPluginsDesc),
                draft.pluginsEngine,
                v -> {
                    draft.pluginsEngine = v;
                    notifyDraftChanged();
                });
    }

    private void buildSummaryStep(Context ctx, LinearLayout root) {
        addStepHeader(ctx, root,
                getString(R.string.EFGSetupWizardSummaryTitle),
                getString(R.string.EFGSetupWizardSummaryDesc));

        SetupWizardLogic.Diff diff = SetupWizardLogic.computeDiff(baseline, draft);
        addSummaryRow(ctx, root, getString(R.string.EFGSetupWizardSummaryStyle), presetTitle(draft.presetId));
        addSummaryRow(ctx, root, getString(R.string.EFGSetupWizardSummaryNav),
                draft.bottomNavMode == SetupWizardState.BOTTOM_NAV_FLOATING
                        ? getString(R.string.EFGSetupWizardDockFloating)
                        : (draft.bottomNavMode == SetupWizardState.BOTTOM_NAV_HIDE
                                ? getString(R.string.EFGSetupWizardDockHidden)
                                : getString(R.string.EFGSetupWizardDockStandard)));

        ArrayList<String> enabledFeatures = new ArrayList<>();
        if (draft.ghostMode) enabledFeatures.add(getString(R.string.EFGSetupWizardGhostTitle));
        if (draft.saveDeletedMessages) enabledFeatures.add(getString(R.string.EFGSetupWizardDeletedTitle));
        if (draft.saveEditsHistory) enabledFeatures.add(getString(R.string.EFGSetupWizardEditsTitle));
        if (draft.onDeviceAiSummary) enabledFeatures.add(getString(R.string.EFGSetupWizardAiSummaryTitle));
        if (draft.pluginsEngine) enabledFeatures.add(getString(R.string.EFGSetupWizardPluginsTitle));
        addSummaryRow(ctx, root, getString(R.string.EFGSetupWizardSummaryFeatures),
                enabledFeatures.isEmpty()
                        ? getString(R.string.EFGSetupWizardSummaryDefault)
                        : TextUtils.join(" · ", enabledFeatures));

        if (otherActivatedAccounts > 0 && !profilesAlreadyEnabled) {
            addToggleRow(ctx, root,
                    getString(R.string.EFGSetupWizardIsolateTitle),
                    getString(R.string.EFGSetupWizardIsolateDesc),
                    draft.isolateAccountProfile,
                    v -> draft.isolateAccountProfile = v);
        }

        if (otherActivatedAccounts > 0 && diff.anyAppWideChanged) {
            addNoticeBanner(ctx, root, getString(R.string.EFGSetupWizardAppWideNote));
        }
    }

    private String presetTitle(int presetId) {
        switch (presetId) {
            case SetupWizardState.PRESET_MAX_IOS_GLASS:
                return getString(R.string.OEAppearancePresetMaxIosGlass);
            case SetupWizardState.PRESET_BALANCED_IOS_GLASS:
                return getString(R.string.OEAppearancePresetBalancedIosGlass);
            case SetupWizardState.PRESET_MATERIAL3:
                return getString(R.string.OEAppearancePresetMaterial3);
            case SetupWizardState.PRESET_CLASSIC:
                return getString(R.string.OEAppearancePresetClassic);
            default:
                return getString(R.string.OEAppearancePresetCustom);
        }
    }

    // ---- Reusable Anti-Slop Building Blocks ----

    private void addStepHeader(Context ctx, LinearLayout root, String title, String subtitle) {
        TextView titleView = new TextView(ctx);
        titleView.setText(title);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setTextColor(colorTextPrimary);
        titleView.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        root.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 4));

        TextView subView = new TextView(ctx);
        subView.setText(subtitle);
        subView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        subView.setTextColor(colorTextSecondary);
        subView.setLineSpacing(dpf2(2), 1f);
        subView.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        root.addView(subView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 14));
    }

    private void addSectionLabel(Context ctx, LinearLayout root, String label) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setTextColor(colorTextSecondary);
        tv.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        root.addView(tv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 2, 8, 2, 6));
    }

    private void addInfoBullet(Context ctx, LinearLayout root, String title, String desc) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(makeRoundedDrawable(colorSurface, colorBorder, dp(14)));

        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        t.setTypeface(AndroidUtilities.bold());
        t.setTextColor(colorTextPrimary);
        t.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        card.addView(t);

        TextView d = new TextView(ctx);
        d.setText(desc);
        d.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        d.setTextColor(colorTextSecondary);
        d.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        card.addView(d, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 3, 0, 0));

        root.addView(card, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));
    }

    private void addNoticeBanner(Context ctx, LinearLayout root, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        tv.setTextColor(colorTextSecondary);
        tv.setPadding(dp(12), dp(10), dp(12), dp(10));
        tv.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        tv.setBackground(makeRoundedDrawable(colorSurface, colorBorder, dp(12)));
        root.addView(tv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 10));
    }

    private void addSummaryRow(Context ctx, LinearLayout root, String label, String value) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(14), dp(10), dp(14), dp(10));
        row.setBackground(makeRoundedDrawable(colorSurface, colorBorder, dp(12)));

        TextView l = new TextView(ctx);
        l.setText(label);
        l.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        l.setTextColor(colorTextSecondary);
        l.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        row.addView(l);

        TextView v = new TextView(ctx);
        v.setText(value);
        v.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        v.setTypeface(AndroidUtilities.bold());
        v.setTextColor(colorTextPrimary);
        v.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        row.addView(v, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

        root.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));
    }

    private void addPresetCard(Context ctx, LinearLayout root, int presetId, String title, String subtitle) {
        final boolean selected = draft.presetId == presetId;
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(makeRoundedDrawable(
                selected ? colorSurfaceSelected : colorSurface,
                selected ? colorAccent : colorBorder,
                dp(14)));
        attachPressFeedback(card);

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        t.setTypeface(AndroidUtilities.bold());
        t.setTextColor(colorTextPrimary);
        t.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        textCol.addView(t);

        TextView s = new TextView(ctx);
        s.setText(subtitle);
        s.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        s.setTextColor(colorTextSecondary);
        s.setMaxLines(2);
        s.setEllipsize(TextUtils.TruncateAt.END);
        s.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        textCol.addView(s, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

        RadioDotView dot = new RadioDotView(ctx, selected, colorAccent, colorBorder);
        if (!LocaleController.isRTL) {
            card.addView(textCol, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL, 0, 0, 12, 0));
            card.addView(dot, LayoutHelper.createLinear(20, 20, Gravity.CENTER_VERTICAL));
        } else {
            card.addView(dot, LayoutHelper.createLinear(20, 20, Gravity.CENTER_VERTICAL, 0, 0, 12, 0));
            card.addView(textCol, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL));
        }

        card.setOnClickListener(v -> {
            SetupWizardLogic.applyPresetToDraft(draft, baseline, presetId);
            notifyDraftChanged();
            rebuildStepContent(0, false);
        });

        root.addView(card, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));
    }

    private interface IntConsumer {
        void accept(int value);
    }

    private interface BoolConsumer {
        void accept(boolean value);
    }

    private void addSegmentedGroup(Context ctx, LinearLayout root, String label,
                                   String[] options, int selectedIndex, IntConsumer onPick) {
        addSectionLabel(ctx, root, label);
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(4), dp(4), dp(4), dp(4));
        bar.setBackground(makeRoundedDrawable(colorSurface, colorBorder, dp(14)));

        final TextView[] buttons = new TextView[options.length];
        for (int i = 0; i < options.length; i++) {
            final int idx = LocaleController.isRTL ? (options.length - 1 - i) : i;
            TextView btn = new TextView(ctx);
            btn.setText(options[idx]);
            btn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            btn.setTypeface(AndroidUtilities.bold());
            btn.setGravity(Gravity.CENTER);
            btn.setMaxLines(2);
            btn.setEllipsize(TextUtils.TruncateAt.END);
            btn.setPadding(dp(6), dp(9), dp(6), dp(9));
            attachPressFeedback(btn);
            buttons[idx] = btn;
            bar.addView(btn, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL));
        }

        Runnable styleButtons = () -> {
            for (int i = 0; i < buttons.length; i++) {
                boolean active = i == selectedIndex;
                buttons[i].setTextColor(active ? colorOnAccent : colorTextPrimary);
                buttons[i].setBackground(active
                        ? makeRoundedDrawable(colorAccent, 0, dp(10))
                        : null);
            }
        };
        styleButtons.run();

        for (int i = 0; i < buttons.length; i++) {
            final int chosen = i;
            buttons[i].setOnClickListener(v -> {
                for (int j = 0; j < buttons.length; j++) {
                    boolean active = j == chosen;
                    buttons[j].setTextColor(active ? colorOnAccent : colorTextPrimary);
                    buttons[j].setBackground(active
                            ? makeRoundedDrawable(colorAccent, 0, dp(10))
                            : null);
                }
                onPick.accept(chosen);
            });
        }

        root.addView(bar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));
    }

    private void addToggleRow(Context ctx, LinearLayout root, String title, String subtitle,
                              boolean initialValue, BoolConsumer onToggle) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(11), dp(14), dp(11));
        row.setBackground(makeRoundedDrawable(colorSurface, colorBorder, dp(14)));
        attachPressFeedback(row);

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        t.setTypeface(AndroidUtilities.bold());
        t.setTextColor(colorTextPrimary);
        t.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        textCol.addView(t);

        TextView s = new TextView(ctx);
        s.setText(subtitle);
        s.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        s.setTextColor(colorTextSecondary);
        s.setMaxLines(2);
        s.setEllipsize(TextUtils.TruncateAt.END);
        s.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        textCol.addView(s, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

        WizardToggleView toggle = new WizardToggleView(ctx, initialValue, colorAccent, colorBorder, surfaceLight);
        if (!LocaleController.isRTL) {
            row.addView(textCol, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL, 0, 0, 12, 0));
            row.addView(toggle, LayoutHelper.createLinear(44, 26, Gravity.CENTER_VERTICAL));
        } else {
            row.addView(toggle, LayoutHelper.createLinear(44, 26, Gravity.CENTER_VERTICAL, 0, 0, 12, 0));
            row.addView(textCol, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL));
        }

        row.setOnClickListener(v -> {
            boolean next = !toggle.isChecked();
            toggle.setChecked(next, true);
            onToggle.accept(next);
        });

        root.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));
    }

    private void addIconPickerStrip(Context ctx, LinearLayout root) {
        android.widget.HorizontalScrollView hsv = new android.widget.HorizontalScrollView(ctx);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setOverScrollMode(OVER_SCROLL_NEVER);

        LinearLayout strip = new LinearLayout(ctx);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setPadding(dp(2), dp(2), dp(2), dp(4));

        final ArrayList<LinearLayout> chips = new ArrayList<>();
        for (int i = 0; i < CURATED_ICONS.length; i++) {
            final LauncherIcon icon = CURATED_ICONS[LocaleController.isRTL ? (CURATED_ICONS.length - 1 - i) : i];
            final boolean selected = icon.key.equals(draft.iconKey);

            LinearLayout chip = new LinearLayout(ctx);
            chip.setOrientation(LinearLayout.VERTICAL);
            chip.setGravity(Gravity.CENTER_HORIZONTAL);
            chip.setPadding(dp(8), dp(8), dp(8), dp(8));
            chip.setTag(icon.key);
            chip.setBackground(makeRoundedDrawable(
                    selected ? colorSurfaceSelected : colorSurface,
                    selected ? colorAccent : colorBorder,
                    dp(14)));
            attachPressFeedback(chip);

            IconCircleView iconView = new IconCircleView(ctx, icon);
            chip.addView(iconView, LayoutHelper.createLinear(42, 42, Gravity.CENTER_HORIZONTAL));

            TextView name = new TextView(ctx);
            name.setText(getString(icon.title));
            name.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
            name.setTextColor(colorTextPrimary);
            name.setGravity(Gravity.CENTER);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            chip.addView(name, LayoutHelper.createLinear(62, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 5, 0, 0));

            chips.add(chip);
            strip.addView(chip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 8, 0));

            chip.setOnClickListener(v -> {
                userPickedIcon = true;
                draft.iconKey = icon.key;
                for (LinearLayout c : chips) {
                    boolean active = icon.key.equals(c.getTag());
                    c.setBackground(makeRoundedDrawable(
                            active ? colorSurfaceSelected : colorSurface,
                            active ? colorAccent : colorBorder,
                            dp(14)));
                }
                notifyDraftChanged();
            });
        }
        hsv.addView(strip);
        root.addView(hsv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));
    }

    // ---- Responsive Measurement & Layout ----

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int w = MeasureSpec.getSize(widthMeasureSpec);
        final int h = MeasureSpec.getSize(heightMeasureSpec);
        setMeasuredDimension(w, h);

        final int usableW = Math.max(dp(160), w - insetLeft - insetRight);
        final int usableH = Math.max(dp(200), h - insetTop - insetBottom);
        twoColumnMode = usableW >= dp(560) && usableW > usableH;

        final int topBarH = dp(48);
        final int bottomBarH = dp(64);

        if (twoColumnMode) {
            final int leftW = (int) (usableW * 0.44f);
            final int rightW = usableW - leftW;
            previewVisible = true;
            previewContainer.measure(
                    MeasureSpec.makeMeasureSpec(leftW - dp(24), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(Math.max(dp(140), usableH - dp(40)), MeasureSpec.EXACTLY));

            topBar.measure(
                    MeasureSpec.makeMeasureSpec(rightW - dp(32), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(topBarH, MeasureSpec.EXACTLY));
            bottomBar.measure(
                    MeasureSpec.makeMeasureSpec(rightW - dp(40), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(bottomBarH, MeasureSpec.EXACTLY));
            final int scrollH = Math.max(dp(80), usableH - topBarH - bottomBarH - dp(8));
            stepScrollView.measure(
                    MeasureSpec.makeMeasureSpec(rightW, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(scrollH, MeasureSpec.EXACTLY));
        } else {
            topBar.measure(
                    MeasureSpec.makeMeasureSpec(usableW - dp(32), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(topBarH, MeasureSpec.EXACTLY));
            bottomBar.measure(
                    MeasureSpec.makeMeasureSpec(usableW - dp(40), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(bottomBarH, MeasureSpec.EXACTLY));

            previewVisible = usableH >= dp(360);
            final int previewH = previewVisible
                    ? Math.min(dp(224), Math.max(dp(104), (int) (usableH * 0.31f)))
                    : 0;
            previewContainer.measure(
                    MeasureSpec.makeMeasureSpec(previewVisible ? (usableW - dp(24)) : 0, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(previewH, MeasureSpec.EXACTLY));
            final int scrollH = Math.max(dp(80), usableH - topBarH - previewH - bottomBarH - dp(8));
            stepScrollView.measure(
                    MeasureSpec.makeMeasureSpec(usableW, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(scrollH, MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        final int w = right - left;
        final int h = bottom - top;
        final int usableW = Math.max(dp(160), w - insetLeft - insetRight);
        final int usableH = Math.max(dp(200), h - insetTop - insetBottom);
        final int ox = insetLeft;
        final int oy = insetTop;

        final int topBarH = topBar.getMeasuredHeight();
        final int bottomBarH = bottomBar.getMeasuredHeight();

        final int desiredPreviewVis = previewVisible ? VISIBLE : GONE;
        if (previewContainer.getVisibility() != desiredPreviewVis) {
            post(() -> {
                if (released) {
                    return;
                }
                int vis = previewVisible ? VISIBLE : GONE;
                if (previewContainer.getVisibility() != vis) {
                    previewContainer.setVisibility(vis);
                    if (vis == GONE) {
                        previewView.pauseMotion();
                    } else {
                        previewView.resumeMotion();
                    }
                }
            });
        }

        if (twoColumnMode) {
            final int leftW = (int) (usableW * 0.44f);
            final int rightW = usableW - leftW;
            final int previewX = ox + (LocaleController.isRTL ? (rightW + dp(12)) : dp(12));
            final int panelX = ox + (LocaleController.isRTL ? 0 : leftW);

            final int pw = previewContainer.getMeasuredWidth();
            final int ph = previewContainer.getMeasuredHeight();
            final int py = oy + (usableH - ph) / 2;
            previewContainer.layout(previewX, py, previewX + pw, py + ph);

            topBar.layout(panelX + dp(16), oy + dp(4), panelX + dp(16) + topBar.getMeasuredWidth(), oy + dp(4) + topBarH);
            final int scrollTop = oy + dp(4) + topBarH;
            stepScrollView.layout(panelX, scrollTop, panelX + stepScrollView.getMeasuredWidth(),
                    scrollTop + stepScrollView.getMeasuredHeight());
            final int botTop = oy + usableH - bottomBarH;
            bottomBar.layout(panelX + dp(20), botTop, panelX + dp(20) + bottomBar.getMeasuredWidth(), oy + usableH);
        } else {
            topBar.layout(ox + dp(16), oy + dp(4), ox + dp(16) + topBar.getMeasuredWidth(), oy + dp(4) + topBarH);
            int curY = oy + dp(4) + topBarH;
            if (previewVisible) {
                previewContainer.layout(ox + dp(12), curY, ox + dp(12) + previewContainer.getMeasuredWidth(),
                        curY + previewContainer.getMeasuredHeight());
                curY += previewContainer.getMeasuredHeight();
            } else {
                previewContainer.layout(0, 0, 0, 0);
            }
            stepScrollView.layout(ox, curY, ox + stepScrollView.getMeasuredWidth(),
                    curY + stepScrollView.getMeasuredHeight());
            final int botTop = oy + usableH - bottomBarH;
            bottomBar.layout(ox + dp(20), botTop, ox + dp(20) + bottomBar.getMeasuredWidth(), oy + usableH);
        }
    }

    // ---- Styling & Custom Bounded Widgets ----

    private static TextView makeTopGhostButton(Context ctx) {
        TextView tv = new TextView(ctx);
        tv.setGravity(Gravity.CENTER);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setSingleLine(true);
        tv.setPadding(dp(10), 0, dp(10), 0);
        attachPressFeedback(tv);
        return tv;
    }

    private static void attachPressFeedback(View view) {
        view.setOnTouchListener((v, event) -> {
            final int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate().cancel();
                v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90)
                        .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.animate().cancel();
                v.animate().scaleX(1f).scaleY(1f).setDuration(180)
                        .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();
            }
            return false;
        });
    }

    private static GradientDrawable makeRoundedDrawable(int fillColor, int strokeColor, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fillColor);
        d.setCornerRadius(radiusPx);
        if (strokeColor != 0) {
            d.setStroke(dp(1), strokeColor);
        }
        return d;
    }

    private static int blend(int c1, int c2, float ratio) {
        float t = Math.max(0f, Math.min(1f, ratio));
        float inv = 1f - t;
        return Color.argb(255,
                Math.round(Color.red(c1) * inv + Color.red(c2) * t),
                Math.round(Color.green(c1) * inv + Color.green(c2) * t),
                Math.round(Color.blue(c1) * inv + Color.blue(c2) * t));
    }

    /** Segmented 5-step progress pill with smooth spring-like interpolation. */
    private static final class StepProgressView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private int activeColor = 0xFF3390EC;
        private int trackColor = 0x22000000;
        private float current = 1f;
        private ValueAnimator animator;

        StepProgressView(Context context) {
            super(context);
        }

        void setColors(int active, int track) {
            activeColor = active;
            trackColor = track;
            invalidate();
        }

        void setProgress(int stepIndex, boolean animated) {
            float target = Math.max(0f, Math.min(SetupWizardLogic.CONFIG_STEP_COUNT, stepIndex));
            if (animator != null) {
                animator.cancel();
            }
            if (!animated) {
                current = target;
                invalidate();
                return;
            }
            animator = ValueAnimator.ofFloat(current, target);
            animator.setDuration(260);
            animator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            animator.addUpdateListener(a -> {
                current = (float) a.getAnimatedValue();
                invalidate();
            });
            animator.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            final int n = SetupWizardLogic.CONFIG_STEP_COUNT;
            final float w = getWidth();
            final float h = dp(4);
            final float y = (getHeight() - h) * 0.5f;
            final float gap = dp(5);
            final float segW = Math.max(dp(8), (w - gap * (n - 1)) / n);
            final float r = h * 0.5f;
            final boolean rtl = LocaleController.isRTL;

            for (int i = 0; i < n; i++) {
                final int drawIdx = rtl ? (n - 1 - i) : i;
                final float x = drawIdx * (segW + gap);
                rect.set(x, y, x + segW, y + h);
                paint.setColor(trackColor);
                canvas.drawRoundRect(rect, r, r, paint);

                final float fill = Math.max(0f, Math.min(1f, current - i));
                if (fill > 0.01f) {
                    paint.setColor(activeColor);
                    if (!rtl) {
                        rect.set(x, y, x + segW * fill, y + h);
                    } else {
                        rect.set(x + segW * (1f - fill), y, x + segW, y + h);
                    }
                    canvas.drawRoundRect(rect, r, r, paint);
                }
            }
        }
    }

    /** Self-contained radio indicator drawn strictly within bounds. */
    private static final class RadioDotView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean checked;
        private final int accent;
        private final int border;

        RadioDotView(Context context, boolean checked, int accent, int border) {
            super(context);
            this.checked = checked;
            this.accent = accent;
            this.border = border;
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float cx = getWidth() * 0.5f;
            float cy = getHeight() * 0.5f;
            float r = Math.min(cx, cy) - dpf2(1.5f);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dpf2(1.8f));
            paint.setColor(checked ? accent : border);
            canvas.drawCircle(cx, cy, r, paint);
            if (checked) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(accent);
                canvas.drawCircle(cx, cy, r * 0.55f, paint);
            }
        }
    }

    /**
     * Bounded pill toggle drawn strictly inside its 44×26dp view bounds — zero external
     * overhang, zero clip/alpha issues during step transitions or card press scaling.
     */
    private static final class WizardToggleView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF track = new RectF();
        private final int accentColor;
        private final int offColor;
        private boolean checked;
        private float progress;
        private ValueAnimator animator;

        WizardToggleView(Context context, boolean checked, int accentColor, int borderColor, boolean light) {
            super(context);
            this.checked = checked;
            this.progress = checked ? 1f : 0f;
            this.accentColor = accentColor;
            this.offColor = light ? 0x33111827 : 0x38FFFFFF;
        }

        boolean isChecked() {
            return checked;
        }

        void setChecked(boolean value, boolean animated) {
            if (checked == value) return;
            checked = value;
            if (animator != null) animator.cancel();
            if (!animated) {
                progress = value ? 1f : 0f;
                invalidate();
                return;
            }
            animator = ValueAnimator.ofFloat(progress, value ? 1f : 0f);
            animator.setDuration(200);
            animator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            animator.addUpdateListener(a -> {
                progress = (float) a.getAnimatedValue();
                invalidate();
            });
            animator.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            final float w = getWidth();
            final float h = getHeight();
            final float r = h * 0.5f;
            track.set(0f, 0f, w, h);
            paint.setColor(ColorUtils.blendARGB(offColor, accentColor, progress));
            canvas.drawRoundRect(track, r, r, paint);

            final float pad = dp(3);
            final float thumbR = (h - pad * 2f) * 0.5f;
            final float travel = w - pad * 2f - thumbR * 2f;
            final float effective = LocaleController.isRTL ? (1f - progress) : progress;
            final float cx = pad + thumbR + travel * effective;
            paint.setColor(0xFFFFFFFF);
            canvas.drawCircle(cx, h * 0.5f, thumbR, paint);
        }
    }

    /** Circular launcher icon thumbnail rendered directly from public LauncherIcon drawables. */
    private static final class IconCircleView extends View {
        private final Path clip = new Path();
        @Nullable
        private final Drawable bg;
        @Nullable
        private final Drawable fg;

        IconCircleView(Context context, LauncherIcon icon) {
            super(context);
            Drawable b = null;
            Drawable f = null;
            try {
                b = ContextCompat.getDrawable(context, icon.background);
                f = ContextCompat.getDrawable(context, icon.foreground);
            } catch (Throwable ignore) {
            }
            this.bg = b;
            this.fg = f;
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            clip.rewind();
            clip.addCircle(w * 0.5f, h * 0.5f, Math.min(w, h) * 0.5f, Path.Direction.CW);
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            final int size = Math.min(getWidth(), getHeight());
            if (size <= 0) return;
            final int bleed = size / 4;
            canvas.save();
            canvas.clipPath(clip);
            if (bg != null) {
                bg.setBounds(-bleed, -bleed, size + bleed, size + bleed);
                bg.draw(canvas);
            }
            if (fg != null) {
                fg.setBounds(-bleed, -bleed, size + bleed, size + bleed);
                fg.draw(canvas);
            }
            canvas.restore();
        }
    }
}
