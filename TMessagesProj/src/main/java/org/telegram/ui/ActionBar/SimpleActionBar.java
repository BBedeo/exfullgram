package org.telegram.ui.ActionBar;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Choreographer;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.Components.AnimatedTextView;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import app.exteraless.appearance.LiquidGlassTuning;
import app.exteraless.appearance.morph.GlassMorphMath;
import app.exteraless.appearance.morph.HeaderGlassMorphLogic;
import app.exteraless.appearance.morph.LiquidGlassPreset;
import org.telegram.utils.glass.source.GlassSourceCrossfade;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;

import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;

/**
 * Lightweight header for the "simple glass" screens (settings-like lists under a progressive blur).
 * It mirrors the commonly used part of the {@link ActionBar} API: back button, centered title and
 * subtitle, menu with popup sub items, search and action mode. Buttons sit on glass pills; the
 * menu pill morphs into the search field and into the action mode pill.
 */
public class SimpleActionBar extends FrameLayout implements FactorAnimator.Target, NotificationCenter.NotificationCenterDelegate, Theme.Colorable, MenuOverlayHost {
    static final long DURATION = 380;

    private static final int ANIMATOR_SEARCH = 0;
    private static final int ANIMATOR_ACTION_MODE = 1;
    private static final int ANIMATOR_SEARCH_CLEAR = 2;
    private static final int ANIMATOR_BACK_PRESSED = 3;
    private static final int ANIMATOR_MENU_PRESSED = 4;
    private static final int ANIMATOR_DONE_PRESSED = 5;
    private static final int ANIMATOR_TITLE_PRESSED = 6;
    private static final int PRESS_BACK = 0;
    private static final int PRESS_MENU = 1;
    private static final int PRESS_DONE = 2;
    private static final int PRESS_TITLE = 3;

    final Theme.ResourcesProvider resourcesProvider;

    private final BackButtonView backButton;
    private final TitleLayout titleLayout;
    private SimpleActionBarMenu menu;
    private SimpleActionBarMenu actionMode;
    private AnimatedTextView actionModeTitle;
    private AnimatedTextView actionModeSubtitle;
    private SimpleActionBarDoneButton doneButton;

    private FrameLayout searchLayout;
    private EditTextBoldCursor searchField;
    private ImageView searchClearButton;
    private TextView searchCaptionView;
    private SimpleActionBarMenuItem searchItem;
    private CharSequence searchFieldHint;
    private CharSequence pendingSearchFieldText;
    private boolean searchFieldVisible;

    private boolean actionModeVisible;

    private BlurredBackgroundDrawable glassBack;
    private BlurredBackgroundDrawable glassMenu;
    private BlurredBackgroundDrawable glassDone;
    private BlurredBackgroundDrawable glassTitle;
    private boolean drawGlassTitle = true;
    private final app.exteraless.appearance.M3BarLift m3BarLift = new app.exteraless.appearance.M3BarLift(this);

    /** The page under the bar: a Material 3 bar has a fill only while it is scrolled. */
    public void setPageUnderBar(View page) {
        m3BarLift.follow(page);
    }
    private float glassMenuRadius = -1;
    private boolean compactTextMenu;
    private final org.telegram.ui.Components.AnimatedFloat compactMenu =
            new org.telegram.ui.Components.AnimatedFloat(this, 0, DURATION, CubicBezierInterpolator.EASE_OUT_QUINT);
    private final RectF titlePillRect = new RectF();
    private final RectF glassBackRect = new RectF();
    private final RectF glassDoneRect = new RectF();
    private boolean backPressActive;
    private boolean menuPressActive;
    private boolean donePressActive;
    private boolean titlePressActive;
    private final HeaderGlassMorphLogic.PressState glassPressState = new HeaderGlassMorphLogic.PressState(4);
    private int pressActivePointerId = MotionEvent.INVALID_POINTER_ID;
    private boolean pressFrameScheduled;
    private long pressLastFrameNanos;
    private final Choreographer.FrameCallback pressFrameCallback = this::onPressFrame;
    private static final float AM_FAN_OPEN_K = GlassMorphMath.fanStiffness(LiquidGlassPreset.IOS_EXACT.stiffness);
    private static final float AM_FAN_OPEN_Z = GlassMorphMath.fanDamping(LiquidGlassPreset.IOS_EXACT.damping);
    private static final float AM_FAN_CLOSE_K = GlassMorphMath.fanCloseStiffness(LiquidGlassPreset.IOS_EXACT.stiffness);
    private static final float AM_FAN_CLOSE_Z = GlassMorphMath.fanCloseDamping(LiquidGlassPreset.IOS_EXACT.damping);
    private final float[] amFanState = new float[2];
    private float amFanTarget;
    private float amFanPeakT;
    private boolean amFanActive;
    private boolean amFanRunning;
    private boolean amFanCoalesceKicked;
    private BlurredBackgroundDrawableViewFactory glassFactory;
    private BlurredBackgroundColorProvider glassColorProvider;
    /** The glass of the buttons over a colored header (a profile); the menus stay on {@link #glassColorProvider}. */
    @Nullable
    private BlurredBackgroundColorProvider buttonsGlassColorProvider;
    /** The glass of the buttons when they have their own source, e.g. made like the buttons of a profile. */
    @Nullable
    private BlurredBackgroundDrawableViewFactory buttonsGlassFactory;

    private Utilities.Callback0Return<SimpleActionBarMenuOverlay> menuOverlayProvider;
    private SimpleActionBarMenuOverlay openMenuOverlay;
    private ActionBarMenuItem openMenuItem;

    private final BoolAnimator searchAnimator = new BoolAnimator(ANIMATOR_SEARCH, this, CubicBezierInterpolator.EASE_OUT_QUINT, DURATION);
    private final BoolAnimator actionModeAnimator = new BoolAnimator(ANIMATOR_ACTION_MODE, this, CubicBezierInterpolator.EASE_OUT_QUINT, DURATION);
    private final BoolAnimator searchClearAnimator = new BoolAnimator(ANIMATOR_SEARCH_CLEAR, this, CubicBezierInterpolator.EASE_OUT_QUINT, 250);
    private final BoolAnimator backPressAnimator = new BoolAnimator(ANIMATOR_BACK_PRESSED, this, CubicBezierInterpolator.EASE_OUT_QUINT, 220, false);
    private final BoolAnimator menuPressAnimator = new BoolAnimator(ANIMATOR_MENU_PRESSED, this, CubicBezierInterpolator.EASE_OUT_QUINT, 220, false);
    private final BoolAnimator donePressAnimator = new BoolAnimator(ANIMATOR_DONE_PRESSED, this, CubicBezierInterpolator.EASE_OUT_QUINT, 220, false);
    private final BoolAnimator titlePressAnimator = new BoolAnimator(ANIMATOR_TITLE_PRESSED, this, CubicBezierInterpolator.EASE_OUT_QUINT, 220, false);

    private static final float PILL_WIDTH_SPRING_STIFFNESS = LiquidGlassPreset.IOS_EXACT.stiffness;
    private static final float PILL_WIDTH_SPRING_DAMPING = LiquidGlassPreset.IOS_EXACT.damping;
    private static final float TITLE_HIDE_SPRING_STIFFNESS = GlassMorphMath.stiffness(0.28f);
    private static final float TITLE_HIDE_SPRING_DAMPING = GlassMorphMath.dampingRatio(0.08f);
    private static final float MENU_JELLY_SPRING_STIFFNESS = GlassMorphMath.stiffness(GlassMorphMath.RECOIL_RESPONSE);
    private static final float MENU_JELLY_SPRING_DAMPING = GlassMorphMath.dampingRatio(GlassMorphMath.RECOIL_BOUNCE);

    private final FloatValueHolder titleRevealHolder = new FloatValueHolder(1f);
    private SpringAnimation titleRevealSpring;
    private float titleRevealTarget = 1f;

    private final FloatValueHolder simpleTitleWidthHolder = new FloatValueHolder(0f);
    private SpringAnimation simpleTitleWidthSpring;
    private boolean simpleTitleWidthInitialized;
    private float lastSimpleTitleWidthTarget = -1f;

    private final FloatValueHolder menuPillJellyHolder = new FloatValueHolder(0f);
    private SpringAnimation menuPillJellySpring;
    private boolean menuPillJellyPending;

    private ActionBar.ActionBarMenuOnItemClick actionBarMenuOnItemClick;

    private boolean occupyStatusBar = true;
    private int extraHeight;
    private boolean animationsAllowed;
    private boolean attached;

    private int titleColor, subtitleColor, itemsColor, itemsActionModeColor, itemsBackgroundColor, itemsActionModeBackgroundColor;
    private boolean hasCustomTitleColor, hasCustomSubtitleColor, hasCustomItemsColor, hasCustomItemsActionModeColor, hasCustomItemsBackgroundColor, hasCustomItemsActionModeBackgroundColor;

    public SimpleActionBar(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        setClipChildren(false);
        setWillNotDraw(false);
        resolveColors();

        titleLayout = new TitleLayout(context);
        addView(titleLayout, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));

        backButton = new BackButtonView(context);
        backButton.setVisibility(GONE);
        backButton.setContentDescription(LocaleController.getString(R.string.AccDescrGoBack));
        backButton.setOnClickListener(v -> {
            if (!actionModeVisible && searchFieldVisible) {
                closeSearchField();
                return;
            }
            onItemClick(-1);
        });
        addView(backButton, LayoutHelper.createFrame(46, 46, Gravity.TOP | Gravity.LEFT));
    }

    /* Glass */

    public void setupGlass(BlurredBackgroundDrawableViewFactory factory, BlurredBackgroundColorProvider colorProvider) {
        glassFactory = factory;
        glassColorProvider = colorProvider;
        createButtonsGlass();
    }

    private void createButtonsGlass() {
        final BlurredBackgroundDrawableViewFactory factory = buttonsGlassFactory != null ? buttonsGlassFactory : glassFactory;
        if (factory == null) {
            return;
        }
        final BlurredBackgroundColorProvider buttonsColors = buttonsGlassColorProvider != null ? buttonsGlassColorProvider : glassColorProvider;
        glassBack = factory.create(this).setColorProvider(buttonsColors).setRadius(dp(23)).setPadding(dp(6)).setHeaderGlassLens(true);
        glassMenu = factory.create(this).setColorProvider(buttonsColors).setRadius(dp(23)).setPadding(dp(6)).setHeaderGlassLens(true);
        glassDone = factory.create(this).setColorProvider(buttonsColors).setRadius(dp(23)).setPadding(dp(6)).setHeaderGlassLens(true);
        glassTitle = factory.create(this).setColorProvider(buttonsColors).setRadius(dp(23)).setPadding(dp(6)).setHeaderGlassLens(true);
        glassMenuRadius = dp(23);
        invalidate();
    }

    public void setDrawGlassTitle(boolean draw) {
        if (drawGlassTitle != draw) {
            drawGlassTitle = draw;
            invalidate();
        }
    }

    /**
     * The back, the done and the menu buttons on glass of their own source, set before {@link #setupGlass};
     * {@link #setMenuGlass} puts the menus on it too, so that they start as the button.
     */
    public void setButtonsGlass(@Nullable BlurredBackgroundDrawableViewFactory factory) {
        buttonsGlassFactory = factory;
        if (glassFactory != null) {
            createButtonsGlass();
        }
    }

    /**
     * The glass color of the back, the done and the menu buttons, e.g. tinted like the content of a colored header.
     * Call {@link #updateButtonsGlassColors()} when its colors change.
     */
    public void setButtonsGlassColorProvider(@Nullable BlurredBackgroundColorProvider provider) {
        buttonsGlassColorProvider = provider;
        final BlurredBackgroundColorProvider colors = provider != null ? provider : glassColorProvider;
        if (glassBack != null) {
            glassBack.setColorProvider(colors);
            glassMenu.setColorProvider(colors);
            glassDone.setColorProvider(colors);
            if (glassTitle != null) {
                glassTitle.setColorProvider(colors);
            }
        }
        invalidate();
    }

    public void updateButtonsGlassColors() {
        if (glassBack != null) {
            glassBack.updateColors();
            glassMenu.updateColors();
            glassDone.updateColors();
            if (glassTitle != null) {
                glassTitle.updateColors();
            }
        }
        invalidate();
        if (openMenuOverlay != null) {
            openMenuOverlay.invalidate();
        }
    }

    /** The glass color of the buttons, a menu growing out of the pill starts with it. */
    @Override
    public int getButtonsGlassBackgroundColor() {
        final BlurredBackgroundColorProvider colors = buttonsGlassColorProvider != null ? buttonsGlassColorProvider : glassColorProvider;
        return colors != null ? colors.getBackgroundColor() : 0;
    }

    @Nullable
    @Override
    public BlurredBackgroundColorProvider getMenuGlassColorProvider() {
        return glassColorProvider;
    }

    @Nullable
    @Override
    public BlurredBackgroundColorProvider getButtonsGlassColorProvider() {
        return buttonsGlassColorProvider != null ? buttonsGlassColorProvider : glassColorProvider;
    }

    private boolean menuGlassStroke = true;

    /** Without the stroke of the menus' glass, e.g. over a colored header, where it would vanish at once on closing. */
    public void setMenuGlassStroke(boolean stroke) {
        menuGlassStroke = stroke;
    }

    @Override
    public boolean hasMenuGlassStroke() {
        return menuGlassStroke;
    }

    @Nullable
    private BlurredBackgroundDrawableViewFactory menuGlassFactory;
    @Nullable
    private GlassSourceCrossfade menuGlassSource;

    /**
     * The glass of the menus: the glass of the buttons going over to frosted glass by {@code source}'s progress,
     * see {@link #setMenuGlassFrostedProgress}; without a source the menus are on the glass of the buttons.
     */
    public void setMenuGlass(@Nullable BlurredBackgroundDrawableViewFactory factory, @Nullable GlassSourceCrossfade source) {
        menuGlassFactory = factory;
        menuGlassSource = source;
    }

    /** 0 while a menu is the button's glass, 1 once it is open: its frosted glass. */
    @Override
    public void setMenuGlassFrostedProgress(float progress) {
        if (menuGlassSource != null) {
            menuGlassSource.setProgress(progress);
        }
    }

    /** A new glass drawable of a menu owned by {@code owner}, like the ones of the buttons; null without glass. */
    @Nullable
    @Override
    public BlurredBackgroundDrawable createMenuGlass(View owner) {
        final BlurredBackgroundDrawableViewFactory factory = menuGlassFactory != null ? menuGlassFactory : glassFactory;
        if (factory == null) {
            return null;
        }
        return factory.create(owner).setColorProvider(glassColorProvider).setRadius(dp(23)).setPadding(dp(6)).setHeaderGlassLens(true);
    }

    @Override
    public boolean isHeaderGlassLensEnabled() {
        return true;
    }

    /* Menu overlay */

    /** Where the menus open: the overlay of the fragment, see {@link BaseFragment#getSimpleMenuOverlay()}. */
    public void setMenuOverlayProvider(Utilities.Callback0Return<SimpleActionBarMenuOverlay> provider) {
        menuOverlayProvider = provider;
    }

    @Nullable
    SimpleActionBarMenuOverlay getMenuOverlay() {
        return menuOverlayProvider != null ? menuOverlayProvider.run() : null;
    }

    /** The overlay draws the glass of {@code item} while its menu is shown; null when it has closed. */
    @Override
    public void setMenuOverlay(@Nullable SimpleActionBarMenuOverlay overlay, @Nullable ActionBarMenuItem item) {
        openMenuOverlay = overlay;
        openMenuItem = item;
        if (isMenuPillInOverlay()) {
            menuPressActive = false;
            glassPressState.releaseImmediate(PRESS_MENU);
            menuPressAnimator.setValue(false, false);
        }
        invalidate();
    }

    /** The overlay showing a menu of this bar, opened or closing. */
    @Nullable
    @Override
    public Theme.ResourcesProvider getMenuResourcesProvider() {
        return resourcesProvider;
    }

    @Nullable
    @Override
    public SimpleActionBarMenuOverlay getOpenMenuOverlay() {
        return openMenuOverlay;
    }

    private boolean isMenuPillInOverlay() {
        return openMenuItem != null && openMenuItem.getParent() == menu;
    }

    /** The menu pill with its buttons, drawn by the overlay while a menu grows out of it. */
    @Override
    public View getMenuView() {
        return menu;
    }

    public boolean isMenuOverlayOpened() {
        return openMenuOverlay != null && openMenuOverlay.isOpened();
    }

    public void closeMenuOverlay(boolean animated) {
        if (openMenuOverlay != null) {
            openMenuOverlay.close(animated);
        }
    }

    /**
     * The glass under {@code item} in this bar's coordinates. Returns true when it is the menu pill:
     * the menu then grows out of the whole pill, and the bar leaves the pill and its buttons to the
     * overlay while the menu is shown. Otherwise (an action mode item) it is the item's circle.
     */
    @Override
    public boolean getMenuItemGlassRect(ActionBarMenuItem item, RectF out) {
        if (item.getParent() == menu && getSearchFactor() == 0 && getActionModeFactor() == 0) {
            computeMenuPill(out);
            return true;
        }
        final float half = dp(23);
        final View itemMenu = (View) item.getParent();
        final float cx = (itemMenu != null ? itemMenu.getX() : 0) + item.getX() + item.getWidth() / 2f;
        final float cy = getRowTop() + ActionBar.getCurrentActionBarHeight() / 2f;
        out.set(cx - half, cy - half, cx + half, cy + half);
        return false;
    }

    private static boolean containsExpanded(RectF rect, float x, float y, float slop) {
        return !rect.isEmpty()
                && x >= rect.left - slop && x <= rect.right + slop
                && y >= rect.top - slop && y <= rect.bottom + slop;
    }

    private boolean useSpringGlassPress() {
        return LiquidGlassTuning.isActive() && LiquidGlassTuning.motionEnabled();
    }

    private float getPillPressLevel(int slot, BoolAnimator fallback) {
        if (!LiquidGlassTuning.motionEnabled()) {
            return 0f;
        }
        return LiquidGlassTuning.isActive() ? glassPressState.level(slot) : fallback.getFloatValue();
    }

    private void ensurePressFrame() {
        if (pressFrameScheduled) {
            return;
        }
        if (!attached || getVisibility() != VISIBLE || !useSpringGlassPress()) {
            settleGlassPress();
            settleActionModeFan();
            return;
        }
        pressFrameScheduled = true;
        pressLastFrameNanos = 0L;
        Choreographer.getInstance().postFrameCallback(pressFrameCallback);
    }

    private void cancelPressFrame() {
        if (pressFrameScheduled) {
            pressFrameScheduled = false;
            Choreographer.getInstance().removeFrameCallback(pressFrameCallback);
        }
        pressLastFrameNanos = 0L;
    }

    private void onPressFrame(long frameTimeNanos) {
        pressFrameScheduled = false;
        if (!attached || getVisibility() != VISIBLE || !useSpringGlassPress()) {
            settleGlassPress();
            settleActionModeFan();
            return;
        }
        final float rawDt = pressLastFrameNanos == 0L ? (1f / 60f) : ((frameTimeNanos - pressLastFrameNanos) / 1_000_000_000f);
        pressLastFrameNanos = frameTimeNanos;
        final boolean pressAlive = glassPressState.step(rawDt);
        final boolean fanAlive = amFanRunning && stepActionModeFan(rawDt);
        invalidate();
        if (pressAlive || fanAlive) {
            pressFrameScheduled = true;
            Choreographer.getInstance().postFrameCallback(pressFrameCallback);
        } else {
            pressLastFrameNanos = 0L;
        }
    }

    private boolean stepActionModeFan(float rawDt) {
        final float scale = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ? ValueAnimator.getDurationScale() : 1f;
        if (scale <= 0f) {
            snapActionModeFan(amFanTarget);
            applyFactors(false);
            return false;
        }
        final float dt = Math.min(Math.max(0f, rawDt) / scale, 1f / 30f);
        final boolean closing = amFanTarget < 0.5f;
        final float prevT = amFanState[0];
        final float k = closing ? AM_FAN_CLOSE_K : AM_FAN_OPEN_K;
        final float z = closing ? AM_FAN_CLOSE_Z : AM_FAN_OPEN_Z;
        if (dt > 0f) {
            GlassMorphMath.springStep(amFanState, 0, amFanTarget, k, z, dt);
        }
        if (!closing) {
            amFanPeakT = Math.max(amFanPeakT, amFanState[0]);
            if (GlassMorphMath.atRest(amFanState[0], amFanState[1], 1f, 2f)) {
                amFanState[0] = 1f;
                amFanState[1] = 0f;
                amFanRunning = false;
            }
        } else {
            if (amFanState[0] <= 0f) {
                amFanState[0] = 0f;
                amFanState[1] = 0f;
            }
            if (GlassMorphMath.shouldKickFanCoalesce(true, amFanCoalesceKicked, amFanPeakT, prevT, amFanState[0])) {
                amFanCoalesceKicked = true;
                menuPillJellyPending = false;
                kickMenuPillJelly();
            }
            if (amFanState[0] <= 0f
                    || (amFanState[0] <= GlassMorphMath.FAN_CLOSE_SETTLE_T
                            && Math.abs(amFanState[1]) <= GlassMorphMath.FAN_CLOSE_SETTLE_V)) {
                amFanState[0] = 0f;
                amFanState[1] = 0f;
                amFanRunning = false;
                if (!amFanCoalesceKicked && amFanPeakT >= GlassMorphMath.FAN_COALESCE_MIN_PEAK_T) {
                    amFanCoalesceKicked = true;
                    menuPillJellyPending = false;
                    kickMenuPillJelly();
                }
                amFanPeakT = 0f;
            }
        }
        applyFactors(true);
        return amFanRunning;
    }

    private void snapActionModeFan(float target) {
        amFanActive = useSpringGlassPress();
        amFanTarget = target;
        amFanState[0] = target;
        amFanState[1] = 0f;
        amFanRunning = false;
        amFanCoalesceKicked = false;
        if (target <= 0f) {
            amFanPeakT = 0f;
        }
    }

    private void settleActionModeFan() {
        final boolean wasActive = amFanActive || amFanRunning;
        final float target = actionModeVisible ? 1f : 0f;
        amFanTarget = target;
        amFanState[0] = target;
        amFanState[1] = 0f;
        amFanRunning = false;
        amFanActive = useSpringGlassPress();
        amFanCoalesceKicked = false;
        if (target <= 0f) {
            amFanPeakT = 0f;
        }
        if (actionMode != null) {
            actionMode.resetFanMotion();
        }
        if (wasActive) {
            applyFactors(false);
        }
    }

    private void clearGlassPress(boolean immediate) {
        backPressActive = false;
        menuPressActive = false;
        donePressActive = false;
        titlePressActive = false;
        pressActivePointerId = MotionEvent.INVALID_POINTER_ID;
        if (useSpringGlassPress()) {
            glassPressState.releaseAll(immediate);
            if (glassPressState.isAnimating()) {
                ensurePressFrame();
            }
        } else {
            backPressAnimator.setValue(false, true);
            menuPressAnimator.setValue(false, true);
            donePressAnimator.setValue(false, true);
            titlePressAnimator.setValue(false, true);
        }
    }

    private void clearGlassPress() {
        clearGlassPress(false);
    }

    private void settleGlassPress() {
        if (!amFanRunning) {
            cancelPressFrame();
        }
        backPressActive = false;
        menuPressActive = false;
        donePressActive = false;
        titlePressActive = false;
        pressActivePointerId = MotionEvent.INVALID_POINTER_ID;
        final boolean hadLevel = glassPressState.isAnimating()
                || glassPressState.level(PRESS_BACK) > 0f
                || glassPressState.level(PRESS_MENU) > 0f
                || glassPressState.level(PRESS_DONE) > 0f
                || glassPressState.level(PRESS_TITLE) > 0f;
        glassPressState.reset();
        backPressAnimator.setValue(false, false);
        menuPressAnimator.setValue(false, false);
        donePressAnimator.setValue(false, false);
        titlePressAnimator.setValue(false, false);
        if (hadLevel) {
            invalidate();
        }
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        animationsAllowed = attached;
        compactMenu.set(compactTextMenu && menu != null && menu.isTextOnly() ? 1f : 0f);

        if ((glassBack != null || glassMenu != null || glassTitle != null)
                && app.exteraless.appearance.M3SurfaceHelper.isMaterial3OpaqueChrome()) {
            final int barBottom = Math.max(0, getHeight() - extraHeight);
            final int barColor = Theme.multAlpha(app.exteraless.appearance.M3SurfaceHelper.getTopBarColor(resourcesProvider, true), m3BarLift.get());
            canvas.drawRect(0, 0, getWidth(), barBottom, Theme.fillingPaint(barColor));
            glassBackRect.setEmpty();
            glassDoneRect.setEmpty();
            titlePillRect.setEmpty();
            super.dispatchDraw(canvas);
            return;
        }

        final int p = dp(6);
        final boolean motionEnabled = app.exteraless.appearance.LiquidGlassTuning.motionEnabled();

        if (glassBack != null && backButton.getVisibility() == VISIBLE && backButton.getAlpha() > 0) {
            final float cx = backButton.getX() + backButton.getWidth() / 2f, cy = backButton.getY() + backButton.getHeight() / 2f;
            final float hw = backButton.getWidth() / 2f * backButton.getScaleX(), hh = backButton.getHeight() / 2f * backButton.getScaleY();
            glassBackRect.set(cx - hw, cy - hh, cx + hw, cy + hh);
            final float press = getPillPressLevel(PRESS_BACK, backPressAnimator);
            final float pressScale = HeaderGlassMorphLogic.scaleForPill(press, glassBackRect.width(), glassBackRect.height(), HeaderGlassMorphLogic.WIDE_PILL_MAX_DELTA);
            final float swellX = glassBackRect.width() * 0.5f * (pressScale - 1f);
            final float swellY = glassBackRect.height() * 0.5f * (pressScale - 1f);
            glassBack.setBounds((int) (glassBackRect.left - swellX) - p, (int) (glassBackRect.top - swellY) - p,
                    (int) (glassBackRect.right + swellX) + p, (int) (glassBackRect.bottom + swellY) + p);
            glassBack.setElasticPressProgress(HeaderGlassMorphLogic.elasticPressProgress(press));
            glassBack.setAlpha((int) (255 * backButton.getAlpha()));
            glassBack.draw(canvas);
        } else {
            glassBackRect.setEmpty();
        }

        if (glassDone != null && doneButton != null && doneButton.drawsGlass() && doneButton.getVisibility() == VISIBLE && doneButton.getAlpha() > 0) {
            final float cx = doneButton.getX() + doneButton.getWidth() / 2f, cy = doneButton.getY() + doneButton.getHeight() / 2f;
            final float hw = doneButton.getWidth() / 2f * doneButton.getScaleX(), hh = doneButton.getHeight() / 2f * doneButton.getScaleY();
            glassDoneRect.set(cx - hw, cy - hh, cx + hw, cy + hh);
            final float press = getPillPressLevel(PRESS_DONE, donePressAnimator);
            final float pressScale = HeaderGlassMorphLogic.scaleForPill(press, glassDoneRect.width(), glassDoneRect.height(), HeaderGlassMorphLogic.WIDE_PILL_MAX_DELTA);
            final float swellX = glassDoneRect.width() * 0.5f * (pressScale - 1f);
            final float swellY = glassDoneRect.height() * 0.5f * (pressScale - 1f);
            glassDone.setBounds((int) (glassDoneRect.left - swellX) - p, (int) (glassDoneRect.top - swellY) - p,
                    (int) (glassDoneRect.right + swellX) + p, (int) (glassDoneRect.bottom + swellY) + p);
            glassDone.setElasticPressProgress(HeaderGlassMorphLogic.elasticPressProgress(press));
            glassDone.setAlpha((int) (255 * doneButton.getAlpha()));
            glassDone.draw(canvas);
        } else {
            glassDoneRect.setEmpty();
        }

        if (glassTitle != null) {
            final float titleAlpha = computeTitlePill(titlePillRect);
            if (titleAlpha > 0 && !titlePillRect.isEmpty()) {
                final float radius = Math.min(dp(23), titlePillRect.height() / 2f);
                glassTitle.setRadius(radius);
                final float press = getPillPressLevel(PRESS_TITLE, titlePressAnimator);
                final float pressScale = HeaderGlassMorphLogic.scaleForPill(press, titlePillRect.width(), titlePillRect.height(), HeaderGlassMorphLogic.WIDE_PILL_MAX_DELTA);
                final float swellX = titlePillRect.width() * 0.5f * (pressScale - 1f);
                final float swellY = titlePillRect.height() * 0.5f * (pressScale - 1f);
                glassTitle.setBounds((int) (titlePillRect.left - swellX) - p, (int) (titlePillRect.top - swellY) - p,
                        (int) (titlePillRect.right + swellX) + p, (int) (titlePillRect.bottom + swellY) + p);
                glassTitle.setElasticPressProgress(HeaderGlassMorphLogic.elasticPressProgress(press));
                glassTitle.setAlpha((int) (255 * titleAlpha));
                glassTitle.draw(canvas);
            }
        } else {
            titlePillRect.setEmpty();
        }

        if (glassMenu != null) {
            final float alpha = computeMenuPill(menuPillRect);
            // a menu growing out of the pill takes over its glass
            final boolean pillInOverlay = isMenuPillInOverlay();
            if (alpha > 0 && menuPillRect.width() > 0 && !pillInOverlay) {
                final float radius = menuPillRect.height() / 2f;
                if (Math.abs(radius - glassMenuRadius) > 0.5f) {
                    glassMenuRadius = radius;
                    glassMenu.setRadius(radius);
                }
                final float press = getPillPressLevel(PRESS_MENU, menuPressAnimator);
                final float j = motionEnabled ? menuPillJellyHolder.getValue() : 0f;
                final float pressScale = HeaderGlassMorphLogic.scaleForPill(press, menuPillRect.width(), menuPillRect.height(), HeaderGlassMorphLogic.WIDE_PILL_MAX_DELTA);
                final float swellX = menuPillRect.width() * 0.5f * (pressScale - 1f);
                final float swellY = menuPillRect.height() * 0.5f * (pressScale - 1f);
                final float jellyX = menuPillRect.width() * 0.045f * j;
                final float jellyY = -menuPillRect.height() * 0.055f * j;
                glassMenu.setBounds((int) (menuPillRect.left - swellX - jellyX) - p, (int) (menuPillRect.top - swellY - jellyY) - p,
                        (int) (menuPillRect.right + swellX + jellyX) + p, (int) (menuPillRect.bottom + swellY + jellyY) + p);
                glassMenu.setElasticPressProgress(HeaderGlassMorphLogic.elasticPressProgress(press));
                glassMenu.setAlpha((int) (255 * alpha));
                glassMenu.draw(canvas);
            }
        }

        super.dispatchDraw(canvas);
    }

    private boolean canPlayJellySpring() {
        return isAnimationsAllowed() && (android.os.Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled());
    }

    private float getStagedSearchProgress() {
        final float s = getSearchFactor();
        if (searchFieldVisible) {
            // Let the title pill vanish out of the way before expanding the search pill.
            return Utilities.clamp01((s - 0.30f) / 0.70f);
        }
        // Finish collapsing the search pill cleanly to the right (EASE_OUT_QUINT hits ~0.06 around halfway)
        // before revealing the centered title pill out of nowhere.
        return Utilities.clamp01((s - 0.06f) / 0.94f);
    }

    private float getStagedActionModeProgress() {
        final float a = getActionModeFactor();
        if (amFanActive) {
            return a;
        }
        if (actionModeVisible) {
            return Utilities.clamp01((a - 0.30f) / 0.70f);
        }
        return Utilities.clamp01((a - 0.06f) / 0.94f);
    }

    private void syncTitleRevealSpring(boolean animated) {
        final float s = getSearchFactor();
        final float a = getActionModeFactor();
        final boolean closingSettled = !searchFieldVisible && !actionModeVisible && s <= 0.06f && a <= 0.06f;
        final float desired = closingSettled ? 1f : 0f;
        if (titleRevealSpring == null) {
            titleRevealSpring = new SpringAnimation(titleRevealHolder, desired);
            titleRevealSpring.setMinimumVisibleChange(SpringAnimation.MIN_VISIBLE_CHANGE_SCALE);
            titleRevealSpring.setSpring(new SpringForce(desired)
                    .setStiffness(PILL_WIDTH_SPRING_STIFFNESS)
                    .setDampingRatio(PILL_WIDTH_SPRING_DAMPING));
            titleRevealSpring.addUpdateListener((animation, value, velocity) -> applyFactors());
        }
        if (!animated || !canPlayJellySpring()) {
            if (titleRevealTarget != desired || titleRevealSpring.isRunning()) {
                titleRevealSpring.cancel();
                titleRevealHolder.setValue(desired);
                titleRevealTarget = desired;
            }
            return;
        }
        if (titleRevealTarget != desired) {
            titleRevealTarget = desired;
            if (desired > 0.5f) {
                titleRevealSpring.getSpring().setStiffness(PILL_WIDTH_SPRING_STIFFNESS).setDampingRatio(PILL_WIDTH_SPRING_DAMPING);
                titleRevealSpring.animateToFinalPosition(1f);
            } else {
                // Fast clean disappearance in place before search/action pill covers center.
                titleRevealSpring.getSpring().setStiffness(TITLE_HIDE_SPRING_STIFFNESS).setDampingRatio(TITLE_HIDE_SPRING_DAMPING);
                titleRevealSpring.animateToFinalPosition(0f);
            }
        }
    }

    private float getRestMenuPillLeft() {
        final float menuWidth = menu != null && menu.getVisibility() != GONE ? menu.getPillWidth() : 0f;
        if (menuWidth <= 0f) {
            return getWidth() - dp(6);
        }
        final float right = getWidth() - dp(6) - getDoneButtonSpace(false);
        return right - Math.max(menuWidth, dp(46));
    }

    private float computeTitlePill(RectF rect) {
        if (!drawGlassTitle) {
            rect.setEmpty();
            return 0f;
        }
        final float reveal = titleRevealHolder.getValue();
        final float baseAlpha = Utilities.clamp01(reveal / 0.42f) * titlesAlpha;
        if (baseAlpha <= 0.01f || titleLayout.getVisibility() != VISIBLE || titleLayout.getAlpha() <= 0.01f) {
            rect.setEmpty();
            return 0f;
        }

        final SimpleTextView tv0 = titleLayout.titleViews[0];
        final SimpleTextView tv1 = titleLayout.titleViews[1];
        final float a0 = (tv0 != null && tv0.getVisibility() == VISIBLE && !TextUtils.isEmpty(tv0.getText())) ? tv0.getAlpha() : 0f;
        final float a1 = (tv1 != null && tv1.getVisibility() == VISIBLE && !TextUtils.isEmpty(tv1.getText())) ? tv1.getAlpha() : 0f;
        final float titleAlphaSum = a0 + a1;
        if (titleAlphaSum <= 0.01f) {
            rect.setEmpty();
            return 0f;
        }

        final SimpleTextView primaryTv = (a0 >= a1 && tv0 != null && a0 > 0f) ? tv0 : tv1;
        final float w0 = a0 > 0f ? Math.max(tv0.getTextWidth(), tv0.getFullContentWidth()) : 0f;
        final float w1 = a1 > 0f ? Math.max(tv1.getTextWidth(), tv1.getFullContentWidth()) : 0f;
        float contentWidth = (w0 * a0 + w1 * a1) / Math.max(titleAlphaSum, 0.01f);

        final SimpleTextView sub = titleLayout.subtitleView;
        if (sub != null && sub.getVisibility() == VISIBLE && sub.getAlpha() > 0.05f && !TextUtils.isEmpty(sub.getText())) {
            contentWidth = Math.max(contentWidth, Math.max(sub.getTextWidth(), sub.getFullContentWidth()));
        }
        final SimpleTextView subOut = titleLayout.subtitleOutView;
        if (subOut != null && subOut.getVisibility() == VISIBLE && subOut.getAlpha() > 0.05f && !TextUtils.isEmpty(subOut.getText())) {
            contentWidth = Math.max(contentWidth, Math.max(subOut.getTextWidth(), subOut.getFullContentWidth()));
        }
        if (contentWidth <= 0f) {
            rect.setEmpty();
            return 0f;
        }

        final int width = getWidth();
        if (width <= 0) {
            rect.setEmpty();
            return 0f;
        }
        final float gap = dp(6);
        float safeLeft = gap;
        if (backButton.getVisibility() == VISIBLE && backButton.getAlpha() > 0.05f) {
            safeLeft = Math.max(safeLeft, backButton.getX() + backButton.getWidth() * backButton.getScaleX() + gap);
        }
        float safeRight = width - gap;
        if (doneButton != null && doneButton.getVisibility() == VISIBLE && doneButton.getAlpha() > 0.05f) {
            safeRight = Math.min(safeRight, doneButton.getX() - gap);
        }
        final float menuWidth = menu != null && menu.getVisibility() != GONE ? menu.getPillWidth() : 0f;
        if (glassMenu != null && menuWidth > 0f) {
            safeRight = Math.min(safeRight, getRestMenuPillLeft() - gap);
        }
        for (int i = 0, N = getChildCount(); i < N; i++) {
            final View child = getChildAt(i);
            if (!isOwnChild(child) && child.getVisibility() == VISIBLE && child.getAlpha() > 0.05f) {
                final float cLeft = child.getX();
                final float cRight = cLeft + child.getWidth() * child.getScaleX();
                if (cLeft + child.getWidth() * 0.5f > width * 0.5f) {
                    safeRight = Math.min(safeRight, cLeft - gap);
                } else {
                    safeLeft = Math.max(safeLeft, cRight + gap);
                }
            }
        }
        if (safeRight <= safeLeft + dp(24)) {
            rect.setEmpty();
            return 0f;
        }

        final float minPillWidth = dp(46);
        final float hPad = dp(18);
        final float maxAllowed = Math.max(minPillWidth, safeRight - safeLeft);
        final float rawPillWidth = Math.min(maxAllowed, Math.max(minPillWidth, contentWidth + hPad * 2f));
        if (simpleTitleWidthSpring == null) {
            simpleTitleWidthSpring = new SpringAnimation(simpleTitleWidthHolder, rawPillWidth);
            simpleTitleWidthSpring.setSpring(new SpringForce(rawPillWidth)
                    .setStiffness(PILL_WIDTH_SPRING_STIFFNESS)
                    .setDampingRatio(PILL_WIDTH_SPRING_DAMPING));
            simpleTitleWidthSpring.addUpdateListener((animation, value, velocity) -> invalidate());
        }
        if (!simpleTitleWidthInitialized || !canPlayJellySpring() || reveal < 0.85f) {
            simpleTitleWidthSpring.cancel();
            simpleTitleWidthHolder.setValue(rawPillWidth);
            lastSimpleTitleWidthTarget = rawPillWidth;
            simpleTitleWidthInitialized = true;
        } else if (Math.abs(rawPillWidth - lastSimpleTitleWidthTarget) > dp(1)) {
            lastSimpleTitleWidthTarget = rawPillWidth;
            simpleTitleWidthSpring.animateToFinalPosition(rawPillWidth);
        }
        final float pillWidth = Math.min(maxAllowed, Math.max(minPillWidth, simpleTitleWidthHolder.getValue()));
        final float centerX = titleLayout.getLeft() + titleLayout.getTranslationX()
                + primaryTv.getLeft() + primaryTv.getWidth() * 0.5f + primaryTv.getTranslationX();
        float pillLeft = Math.round(centerX - pillWidth * 0.5f);
        if (pillLeft + pillWidth > safeRight) {
            pillLeft = safeRight - pillWidth;
        }
        if (pillLeft < safeLeft) {
            pillLeft = safeLeft;
        }
        final float pillRight = Math.min(safeRight, pillLeft + pillWidth);

        final float cy = getRowTop() + ActionBar.getCurrentActionBarHeight() * 0.5f;
        final float half = dp(23);
        final float revealScaleX = lerp(0.32f, 1.0f, reveal);
        final float revealScaleY = lerp(0.52f, 1.0f, reveal * 0.97f);
        final float cx = (pillLeft + pillRight) * 0.5f;
        final float hw = (pillRight - pillLeft) * 0.5f * revealScaleX;
        final float hh = half * revealScaleY;
        rect.set(cx - hw, cy - hh, cx + hw, cy + hh);
        return Math.min(1f, baseAlpha * Math.min(1f, titleAlphaSum));
    }

    private final RectF menuPillRect = new RectF();

    /** Where the glass of the right pill starts. */
    public float getMenuPillLeft() {
        computeMenuPill(menuPillRect);
        return menuPillRect.left;
    }

    /**
     * Visible bounds of the right pill: the menu or the action mode buttons, morphing into the search field.
     * Returns the pill alpha; a pill narrower than a single button shrinks as a circle.
     */
    private float computeMenuPill(RectF rect) {
        final int p = dp(6);
        final float half = dp(23);
        final float cy = getRowTop() + ActionBar.getCurrentActionBarHeight() / 2f;
        final float s = getStagedSearchProgress();
        final float a = getStagedActionModeProgress();
        final float menuWidth = menu != null && menu.getVisibility() != GONE ? menu.getPillWidth() : 0;
        final float modeWidth = actionMode != null ? actionMode.getPillWidth() : 0;
        final float width;
        final float fade;
        if (menuWidth <= 0) {
            // no regular menu: the action mode pill fades in place together with its buttons
            width = modeWidth;
            fade = a;
        } else if (modeWidth <= 0) {
            width = menuWidth;
            fade = 1f - a;
        } else {
            width = lerp(menuWidth, modeWidth, a);
            fade = 1f;
        }
        final float sk = s * (1f - a);
        // a pill narrower than a button shrinks as a circle; a fading pill shrinks a little
        final float k = Math.min(1f, width / (half * 2)) * lerp(0.8f, 1f, fade);

        final float halfV = lerp(half, (float) dp(18), compactMenu.get() * (1f - a) * (1f - s));

        float right = getWidth() - p - getDoneButtonSpace(false);
        float left = right - Math.max(width, half * 2);
        float top = cy - halfV, bottom = cy + halfV;
        if (k < 1f) {
            final float cx = (left + right) / 2f;
            final float hw = (right - left) / 2f - half * (1f - k);
            left = cx - hw;
            right = cx + hw;
            top = cy - halfV * k;
            bottom = cy + halfV * k;
        }
        rect.set(
            lerp(left, getSearchPillLeft(), sk),
            lerp(top, cy - half, sk),
            lerp(right, getWidth() - p, sk),
            lerp(bottom, cy + half, sk)
        );
        return lerp(Math.min(1f, width / (half * 2)) * fade, 1f, sk);
    }

    @Override
    protected boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
        if (child == menu && isMenuPillInOverlay()) {
            return false; // the overlay draws the buttons inside the menu growing out of their pill
        }
        float pressScale = 1f;
        float pivotX = 0f;
        float pivotY = 0f;
        if (app.exteraless.appearance.LiquidGlassTuning.motionEnabled()) {
            if (child == backButton) {
                final float f = getPillPressLevel(PRESS_BACK, backPressAnimator);
                if (f > 0.001f) {
                    pressScale = HeaderGlassMorphLogic.scaleForPill(f, child.getWidth(), child.getHeight(), HeaderGlassMorphLogic.WIDE_PILL_MAX_DELTA);
                    pivotX = child.getX() + child.getWidth() * 0.5f;
                    pivotY = child.getY() + child.getHeight() * 0.5f;
                }
            } else if (child == doneButton) {
                final float f = getPillPressLevel(PRESS_DONE, donePressAnimator);
                if (f > 0.001f) {
                    pressScale = HeaderGlassMorphLogic.scaleForPill(f, child.getWidth(), child.getHeight(), HeaderGlassMorphLogic.WIDE_PILL_MAX_DELTA);
                    pivotX = child.getX() + child.getWidth() * 0.5f;
                    pivotY = child.getY() + child.getHeight() * 0.5f;
                }
            } else if (child == menu && !menuPillRect.isEmpty()) {
                final float f = getPillPressLevel(PRESS_MENU, menuPressAnimator);
                if (f > 0.001f) {
                    pressScale = HeaderGlassMorphLogic.scaleForPill(f, menuPillRect.width(), menuPillRect.height(), HeaderGlassMorphLogic.WIDE_PILL_MAX_DELTA);
                    pivotX = menuPillRect.centerX();
                    pivotY = menuPillRect.centerY();
                }
            } else if (child == titleLayout && !titlePillRect.isEmpty()) {
                final float f = getPillPressLevel(PRESS_TITLE, titlePressAnimator);
                if (f > 0.001f) {
                    pressScale = HeaderGlassMorphLogic.scaleForPill(f, titlePillRect.width(), titlePillRect.height(), HeaderGlassMorphLogic.WIDE_PILL_MAX_DELTA);
                    pivotX = titlePillRect.centerX();
                    pivotY = titlePillRect.centerY();
                }
            }
        }
        if (child == searchLayout && getStagedSearchProgress() < 1f) {
            computeMenuPill(menuPillRect);
            canvas.save();
            canvas.clipRect(menuPillRect);
            final boolean result = super.drawChild(canvas, child, drawingTime);
            canvas.restore();
            return result;
        }
        if (pressScale > 1.0005f) {
            canvas.save();
            canvas.scale(pressScale, pressScale, pivotX, pivotY);
            final boolean result = super.drawChild(canvas, child, drawingTime);
            canvas.restore();
            return result;
        }
        return super.drawChild(canvas, child, drawingTime);
    }

    private float getSearchPillLeft() {
        return hasBackButton() ? dp(6 + 46 + 6) : dp(6);
    }

    /** Without a back button the close button appears only in action mode. */
    private boolean hasBackButton() {
        return backButton.drawable != null;
    }

    boolean isAnimationsAllowed() {
        return animationsAllowed && attached;
    }

    /* Layout */

    public void setOccupyStatusBar(boolean value) {
        if (occupyStatusBar != value) {
            occupyStatusBar = value;
            requestLayout();
        }
    }

    public boolean getOccupyStatusBar() {
        return occupyStatusBar;
    }

    public void setExtraHeight(int value) {
        if (extraHeight != value) {
            extraHeight = value;
            requestLayout();
        }
    }

    public int getExtraHeight() {
        return extraHeight;
    }

    private int getRowTop() {
        return occupyStatusBar ? AndroidUtilities.statusBarHeight : 0;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int width = MeasureSpec.getSize(widthMeasureSpec);
        final int rowTop = getRowTop();
        final int rowHeight = ActionBar.getCurrentActionBarHeight();
        final int height = rowTop + rowHeight + extraHeight;
        final boolean hasBack = hasBackButton();

        final int buttonTop = rowTop + (rowHeight - dp(46)) / 2;
        setMargins(backButton, dp(6), buttonTop, 0);

        final float menuWidth = menu != null && menu.getVisibility() != GONE ? menu.getTargetPillWidth() : 0;
        final float doneSpace = getDoneButtonSpace(true);
        final int titleSide = Math.max(hasBack ? dp(64) : dp(18), menuWidth > 0 || doneSpace > 0 ? (int) (menuWidth + doneSpace) + dp(6 + 12) : 0);
        titleLayout.setSideInset(titleSide);
        // same span the glass title pill is clamped to when drawn (see computeTitlePill)
        titleLayout.setSafeSpan(hasBack ? dp(58) : dp(6),
                width - (menuWidth > 0 ? Math.max((int) menuWidth, dp(46)) + (int) doneSpace + dp(12) : (int) doneSpace + dp(6)));
        setMargins(titleLayout, 0, rowTop, 0);
        titleLayout.getLayoutParams().height = rowHeight;

        if (menu != null) {
            setMargins(menu, 0, rowTop, dp(10));
            menu.getLayoutParams().height = rowHeight;
        }
        if (actionMode != null) {
            setMargins(actionMode, 0, rowTop, dp(10));
            actionMode.getLayoutParams().height = rowHeight;
        }
        if (actionModeTitle != null) {
            final float modeWidth = actionMode != null ? actionMode.getTargetPillWidth() : 0;
            final int right = (int) modeWidth + dp(6 + 12);
            if (hasActionModeSubtitle()) {
                setMargins(actionModeTitle, dp(66), rowTop + rowHeight / 2 - dp(22), right);
                actionModeTitle.getLayoutParams().height = dp(22);
                setMargins(actionModeSubtitle, dp(66), rowTop + rowHeight / 2 + dp(1), right);
                actionModeSubtitle.getLayoutParams().height = dp(18);
            } else {
                setMargins(actionModeTitle, dp(66), rowTop, right);
                actionModeTitle.getLayoutParams().height = rowHeight;
            }
        }
        if (searchLayout != null) {
            setMargins(searchLayout, (int) getSearchPillLeft(), buttonTop, dp(6));
        }
        if (doneButton != null) {
            setMargins(doneButton, 0, buttonTop, dp(6));
        }

        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }

    private boolean isOwnChild(View child) {
        return child == backButton || child == titleLayout || child == menu || child == actionMode || child == actionModeTitle || child == actionModeSubtitle || child == searchLayout || child == doneButton;
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        // custom children (buttons added by screens) are centered in the header row, below the status bar
        final int rowTop = getRowTop();
        final int rowHeight = ActionBar.getCurrentActionBarHeight();
        final int width = right - left;
        for (int i = 0, N = getChildCount(); i < N; i++) {
            final View child = getChildAt(i);
            if (isOwnChild(child) || child.getVisibility() == GONE) {
                continue;
            }
            final LayoutParams lp = (LayoutParams) child.getLayoutParams();
            final int w = child.getMeasuredWidth(), h = child.getMeasuredHeight();
            final int horizontal = Gravity.getAbsoluteGravity(lp.gravity, getLayoutDirection()) & Gravity.HORIZONTAL_GRAVITY_MASK;
            final int l;
            if (horizontal == Gravity.RIGHT) {
                l = width - w - lp.rightMargin;
            } else if (horizontal == Gravity.CENTER_HORIZONTAL) {
                l = (width - w) / 2 + lp.leftMargin - lp.rightMargin;
            } else {
                l = lp.leftMargin;
            }
            final int t = rowTop + (rowHeight - h) / 2 + lp.topMargin - lp.bottomMargin;
            child.layout(l, t, l + w, t + h);
        }
    }

    private static void setMargins(View view, int left, int top, int right) {
        final MarginLayoutParams lp = (MarginLayoutParams) view.getLayoutParams();
        lp.leftMargin = left;
        lp.topMargin = top;
        lp.rightMargin = right;
    }

    private boolean forceSkipTouches;

    /** Lets touches that miss the buttons through to the content below, e.g. a collapsing header. */
    public void setForceSkipTouches(boolean value) {
        forceSkipTouches = value;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        final boolean motion = app.exteraless.appearance.LiquidGlassTuning.motionEnabled();
        final boolean springPress = useSpringGlassPress();
        final int action = ev.getActionMasked();
        if (!motion) {
            if (backPressActive || menuPressActive || donePressActive || titlePressActive || glassPressState.isAnimating()) {
                settleGlassPress();
            }
        } else if (action == MotionEvent.ACTION_DOWN) {
            pressActivePointerId = ev.getPointerId(0);
            final float x = ev.getX();
            final float y = ev.getY();
            final float touchPad = dp(4);
            if (glassBackRect.isEmpty() && backButton.getVisibility() == VISIBLE && backButton.getWidth() > 0) {
                glassBackRect.set(backButton.getX(), backButton.getY(),
                        backButton.getX() + backButton.getWidth(), backButton.getY() + backButton.getHeight());
            }
            if (glassMenu != null && menuPillRect.isEmpty()) {
                computeMenuPill(menuPillRect);
            }
            if (glassTitle != null && titlePillRect.isEmpty()) {
                computeTitlePill(titlePillRect);
            }
            backPressActive = glassBack != null && backButton.getVisibility() == VISIBLE && backButton.getAlpha() > 0.05f
                    && containsExpanded(glassBackRect, x, y, touchPad);
            menuPressActive = glassMenu != null && !isMenuPillInOverlay() && !menuPillRect.isEmpty()
                    && containsExpanded(menuPillRect, x, y, touchPad);
            donePressActive = glassDone != null && doneButton != null && doneButton.drawsGlass()
                    && doneButton.getVisibility() == VISIBLE && doneButton.getAlpha() > 0.05f
                    && containsExpanded(glassDoneRect, x, y, touchPad);
            titlePressActive = !backPressActive && !menuPressActive && !donePressActive
                    && glassTitle != null && !titlePillRect.isEmpty()
                    && containsExpanded(titlePillRect, x, y, touchPad);
            if (springPress) {
                glassPressState.setPressed(PRESS_BACK, backPressActive);
                glassPressState.setPressed(PRESS_MENU, menuPressActive);
                glassPressState.setPressed(PRESS_DONE, donePressActive);
                glassPressState.setPressed(PRESS_TITLE, titlePressActive);
                if (backPressActive || menuPressActive || donePressActive || titlePressActive) {
                    ensurePressFrame();
                }
            } else {
                backPressAnimator.setValue(backPressActive, true);
                menuPressAnimator.setValue(menuPressActive, true);
                donePressAnimator.setValue(donePressActive, true);
                titlePressAnimator.setValue(titlePressActive, true);
            }
            final boolean handled = super.dispatchTouchEvent(ev);
            if (!handled && springPress) {
                clearGlassPress(true);
            }
            return handled;
        } else if (action == MotionEvent.ACTION_MOVE) {
            final int idx = pressActivePointerId != MotionEvent.INVALID_POINTER_ID
                    ? ev.findPointerIndex(pressActivePointerId) : 0;
            if (idx < 0) {
                clearGlassPress(true);
            } else {
                final float x = ev.getX(idx);
                final float y = ev.getY(idx);
                final float moveSlop = dp(10);
                if (backPressActive && !containsExpanded(glassBackRect, x, y, moveSlop)) {
                    backPressActive = false;
                    if (springPress) glassPressState.releaseImmediate(PRESS_BACK); else backPressAnimator.setValue(false, true);
                }
                if (menuPressActive && (isMenuPillInOverlay() || !containsExpanded(menuPillRect, x, y, moveSlop))) {
                    menuPressActive = false;
                    if (springPress) glassPressState.releaseImmediate(PRESS_MENU); else menuPressAnimator.setValue(false, true);
                }
                if (donePressActive && !containsExpanded(glassDoneRect, x, y, moveSlop)) {
                    donePressActive = false;
                    if (springPress) glassPressState.releaseImmediate(PRESS_DONE); else donePressAnimator.setValue(false, true);
                }
                if (titlePressActive && !containsExpanded(titlePillRect, x, y, moveSlop)) {
                    titlePressActive = false;
                    if (springPress) glassPressState.releaseImmediate(PRESS_TITLE); else titlePressAnimator.setValue(false, true);
                }
                if (springPress && glassPressState.isAnimating()) {
                    ensurePressFrame();
                }
            }
        } else if (action == MotionEvent.ACTION_POINTER_UP) {
            final int liftedId = ev.getPointerId(ev.getActionIndex());
            if (liftedId == pressActivePointerId) {
                clearGlassPress(false);
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            clearGlassPress(action == MotionEvent.ACTION_CANCEL);
        }
        return super.dispatchTouchEvent(ev);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        super.onTouchEvent(event);
        return !forceSkipTouches;
    }

    /* Colors */

    private int getThemedColor(int key) {
        return Theme.getColor(key, resourcesProvider);
    }

    private void resolveColors() {
        if (!hasCustomTitleColor) titleColor = getThemedColor(Theme.key_windowBackgroundWhiteBlackText);
        if (!hasCustomSubtitleColor) subtitleColor = getThemedColor(Theme.key_windowBackgroundWhiteGrayText);
        if (!hasCustomItemsColor) itemsColor = getThemedColor(Theme.key_windowBackgroundWhiteBlackText);
        if (!hasCustomItemsActionModeColor) itemsActionModeColor = getThemedColor(Theme.key_windowBackgroundWhiteBlackText);
        if (!hasCustomItemsBackgroundColor) itemsBackgroundColor = getThemedColor(Theme.key_listSelector);
        if (!hasCustomItemsActionModeBackgroundColor) itemsActionModeBackgroundColor = getThemedColor(Theme.key_listSelector);
    }

    @Override
    public void updateColors() {
        resolveColors();
        titleLayout.updateColors();
        backButton.updateColors();
        if (menu != null) {
            menu.updateItemsColors();
        }
        if (actionMode != null) {
            actionMode.updateItemsColors();
        }
        if (actionModeTitle != null) {
            actionModeTitle.setTextColor(itemsActionModeColor);
        }
        if (doneButton != null) {
            doneButton.updateColors();
        }
        if (actionModeSubtitle != null) {
            actionModeSubtitle.setTextColor(subtitleColor);
        }
        if (searchField != null) {
            updateSearchColors();
        }
        if (glassBack != null) {
            glassBack.updateColors();
        }
        if (glassMenu != null) {
            glassMenu.updateColors();
        }
        if (glassDone != null) {
            glassDone.updateColors();
        }
        if (glassTitle != null) {
            glassTitle.updateColors();
        }
        invalidate();
    }

    public void setTitleColor(int color) {
        hasCustomTitleColor = true;
        titleColor = color;
        titleLayout.updateColors();
    }

    public void setSubtitleColor(int color) {
        hasCustomSubtitleColor = true;
        subtitleColor = color;
        titleLayout.updateColors();
    }

    public void setItemsColor(int color, boolean isActionMode) {
        if (isActionMode) {
            hasCustomItemsActionModeColor = true;
            itemsActionModeColor = color;
        } else {
            hasCustomItemsColor = true;
            itemsColor = color;
        }
        updateColors();
    }

    public void setItemsBackgroundColor(int color, boolean isActionMode) {
        if (isActionMode) {
            hasCustomItemsActionModeBackgroundColor = true;
            itemsActionModeBackgroundColor = color;
        } else {
            hasCustomItemsBackgroundColor = true;
            itemsBackgroundColor = color;
        }
        updateColors();
    }

    int getItemsColor(boolean isActionMode) {
        return isActionMode ? itemsActionModeColor : itemsColor;
    }

    int getItemsBackgroundColor(boolean isActionMode) {
        return isActionMode ? itemsActionModeBackgroundColor : itemsBackgroundColor;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        NotificationCenter.getGlobalInstance().addWeakObserver(this, NotificationCenter.didSetNewTheme);
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility != VISIBLE) {
            settleGlassPress();
            if (amFanRunning) {
                settleActionModeFan();
                cancelPressFrame();
            }
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        attached = false;
        animationsAllowed = false;
        settleActionModeFan();
        settleGlassPress();
        cancelPressFrame();
        if (titleRevealSpring != null) {
            titleRevealSpring.cancel();
        }
        if (simpleTitleWidthSpring != null) {
            simpleTitleWidthSpring.cancel();
        }
        cancelMenuPillJelly();
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetNewTheme);
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.didSetNewTheme) {
            updateColors();
        }
    }

    /* Back button */

    public void setBackButtonImage(int resId) {
        setBackButtonDrawable(resId != 0 ? ContextCompat.getDrawable(getContext(), resId).mutate() : null);
    }

    public void setBackButtonDrawable(@Nullable Drawable drawable) {
        backButton.setDrawable(drawable);
        applyFactors();
        requestLayout();
    }

    /** Changes the icon of the back button with a shrink/grow animation; the glass circle stays in place. */
    public void setBackButtonImageAnimated(int resId) {
        final Drawable drawable = ContextCompat.getDrawable(getContext(), resId).mutate();
        final boolean hadBack = hasBackButton();
        backButton.replaceDrawable(drawable);
        if (!hadBack) {
            applyFactors();
            requestLayout();
        }
    }

    public Drawable getBackButtonDrawable() {
        return backButton.drawable;
    }

    public View getBackButton() {
        return backButton;
    }

    public void setBackButtonContentDescription(CharSequence description) {
        backButton.setContentDescription(description);
    }

    /* Title */

    public void setTitle(CharSequence value) {
        titleLayout.setTitle(value);
    }

    public void setTitleAnimated(CharSequence title, boolean fromBottom, long duration) {
        setTitleAnimated(title, fromBottom, duration, CubicBezierInterpolator.EASE_OUT_QUINT);
    }

    public void setTitleAnimated(CharSequence title, boolean fromBottom, long duration, Interpolator interpolator) {
        if (!isAnimationsAllowed()) {
            setTitle(title);
            return;
        }
        titleLayout.setTitleAnimated(title, fromBottom, duration, interpolator);
    }

    public String getTitle() {
        final CharSequence title = titleLayout.titleViews[0] != null ? titleLayout.titleViews[0].getText() : null;
        return title != null ? title.toString() : null;
    }

    public SimpleTextView getTitleTextView() {
        return titleLayout.titleViews[0];
    }

    /** Second title view, used by {@link #setTitleAnimated}; may be null. */
    public SimpleTextView getTitleTextView2() {
        return titleLayout.titleViews[1];
    }

    public Paint.FontMetricsInt getTitleFontMetricsInt() {
        titleLayout.createTitleView(0);
        return titleLayout.titleViews[0].getTextPaint().getFontMetricsInt();
    }

    public void setSubtitle(CharSequence value) {
        titleLayout.setSubtitle(value);
    }

    /** Changes a shown subtitle with a short slide and fade, e.g. a counter; shows or hides it at once. */
    public void setSubtitleAnimated(CharSequence value) {
        if (!isAnimationsAllowed()) {
            setSubtitle(value);
            return;
        }
        titleLayout.setSubtitleAnimated(value);
    }

    public String getSubtitle() {
        return titleLayout.subtitle != null ? titleLayout.subtitle.toString() : null;
    }

    public SimpleTextView getSubtitleTextView() {
        return titleLayout.subtitleView;
    }

    private float titlesAlpha = 1f;

    /** Extra alpha of the title and the subtitle, multiplied by the search and action mode fade. */
    public void setTitlesAlpha(float alpha) {
        if (titlesAlpha != alpha) {
            titlesAlpha = alpha;
            applyFactors();
        }
    }

    public float getTitlesAlpha() {
        return titlesAlpha;
    }

    /* Menu */

    public void setActionBarMenuOnItemClick(ActionBar.ActionBarMenuOnItemClick listener) {
        actionBarMenuOnItemClick = listener;
    }

    public ActionBar.ActionBarMenuOnItemClick getActionBarMenuOnItemClick() {
        return actionBarMenuOnItemClick;
    }

    void onItemClick(int id) {
        if (actionBarMenuOnItemClick != null) {
            actionBarMenuOnItemClick.onItemClick(id);
        }
    }

    boolean canOpenMenu() {
        return actionBarMenuOnItemClick == null || actionBarMenuOnItemClick.canOpenMenu();
    }

    /** A shorter pill with smaller text while the menu holds only text buttons. */
    public void setCompactTextMenu() {
        compactTextMenu = true;
        createMenu().setTextItemsSize(13);
        invalidate();
    }

    public SimpleActionBarMenu createMenu() {
        if (menu == null) {
            menu = new SimpleActionBarMenu(getContext(), this, false);
            addView(menu, indexOfChild(backButton), LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.RIGHT));
            applyFactors();
        }
        return menu;
    }

    public SimpleActionBarMenu getMenu() {
        return menu;
    }

    /* Done button */

    /**
     * Creates the confirm button right of the menu. Its color and shape follow the experimental
     * settings; the text ("Save", "Create", "Apply") is shown by the text shape and read by TalkBack.
     * A click on an active button calls the menu listener with {@code id}.
     */
    public SimpleActionBarDoneButton createDoneButton(int id, CharSequence text) {
        if (doneButton == null) {
            doneButton = new SimpleActionBarDoneButton(getContext(), this, id, text);
            addView(doneButton, indexOfChild(backButton), LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 46, Gravity.TOP | Gravity.RIGHT));
            applyFactors();
        }
        return doneButton;
    }

    public SimpleActionBarDoneButton getDoneButton() {
        return doneButton;
    }

    /** Removes the done button, e.g. to create it again with another style. */
    public void removeDoneButton() {
        if (doneButton != null) {
            removeView(doneButton);
            doneButton = null;
            applyFactors();
            requestLayout();
        }
    }

    void onDoneButtonFactorChanged() {
        applyFactors();
    }

    /** Width the done button takes from the right edge, including the gap before the menu pill. */
    private float getDoneButtonSpace(boolean target) {
        if (doneButton == null || doneButton.getVisibility() == GONE && target) {
            return 0;
        }
        final float visible = target ? doneButton.getTargetVisibleFactor() : doneButton.getVisibleFactor() * (1f - getSearchFactor()) * (1f - getActionModeFactor());
        return (doneButton.getButtonWidth() + dp(12)) * visible;
    }

    public void onMenuButtonPressed() {
        if (!actionModeVisible && menu != null) {
            menu.onMenuButtonPressed();
        }
    }

    /* Action mode */

    public SimpleActionBarMenu createActionMode() {
        if (actionMode == null) {
            actionMode = new SimpleActionBarMenu(getContext(), this, true);
            addView(actionMode, indexOfChild(backButton), LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.RIGHT));

            actionModeTitle = new AnimatedTextView(getContext(), true, true, true);
            actionModeTitle.setTextSize(dp(18));
            actionModeTitle.setTypeface(AndroidUtilities.bold());
            actionModeTitle.setTextColor(itemsActionModeColor);
            actionModeTitle.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            actionModeTitle.setEllipsizeByGradient(true);
            actionModeTitle.setAnimationProperties(0.6f, 0, 320, CubicBezierInterpolator.EASE_OUT_QUINT);
            addView(actionModeTitle, indexOfChild(backButton), LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));
            applyFactors();
        }
        return actionMode;
    }

    public SimpleActionBarMenu getActionMode() {
        return actionMode;
    }

    public boolean actionModeIsExist() {
        return actionMode != null;
    }

    public AnimatedTextView getActionModeTitle() {
        createActionMode();
        return actionModeTitle;
    }

    public void setActionModeTitle(CharSequence title, boolean animated) {
        createActionMode();
        actionModeTitle.setText(title, animated && isAnimationsAllowed() && actionModeVisible);
    }

    /** Second line under the action mode title, e.g. the number of the selected files; empty to hide. */
    public void setActionModeSubtitle(CharSequence subtitle, boolean animated) {
        createActionMode();
        if (actionModeSubtitle == null) {
            if (TextUtils.isEmpty(subtitle)) {
                return;
            }
            actionModeSubtitle = new AnimatedTextView(getContext(), true, true, true);
            actionModeSubtitle.setTextSize(dp(14));
            actionModeSubtitle.setTextColor(subtitleColor);
            actionModeSubtitle.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            actionModeSubtitle.setEllipsizeByGradient(true);
            actionModeSubtitle.setAnimationProperties(0.35f, 0, 320, CubicBezierInterpolator.EASE_OUT_QUINT);
            addView(actionModeSubtitle, indexOfChild(backButton), LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 18, Gravity.TOP | Gravity.LEFT));
            applyFactors();
        }
        final boolean hadSubtitle = hasActionModeSubtitle();
        actionModeSubtitle.setText(subtitle, animated && isAnimationsAllowed() && actionModeVisible);
        actionModeSubtitle.setTag(TextUtils.isEmpty(subtitle) ? null : 1);
        if (hadSubtitle != hasActionModeSubtitle()) {
            requestLayout();
        }
    }

    private boolean hasActionModeSubtitle() {
        return actionModeSubtitle != null && actionModeSubtitle.getTag() != null;
    }

    public void setActionModeCount(int count, boolean animated) {
        setActionModeTitle(LocaleController.formatNumber(count, ' '), animated);
    }

    public void showActionMode() {
        showActionMode(true);
    }

    public void showActionMode(boolean animated) {
        if (actionMode == null || actionModeVisible) {
            return;
        }
        actionModeVisible = true;
        cancelMenuPillJelly();
        if (menu != null) {
            menu.hideAllPopupMenus();
        }
        if (searchField != null && searchFieldVisible) {
            AndroidUtilities.hideKeyboard(searchField);
        }
        final boolean animate = animated && isAnimationsAllowed();
        if (useSpringGlassPress()) {
            if (animate) {
                if (!amFanActive) {
                    amFanState[0] = actionModeAnimator.getFloatValue();
                    amFanState[1] = 0f;
                    amFanActive = true;
                }
                amFanTarget = 1f;
                amFanCoalesceKicked = false;
                amFanRunning = true;
                actionModeAnimator.setValue(true, false);
                ensurePressFrame();
            } else {
                snapActionModeFan(1f);
                actionModeAnimator.setValue(true, false);
            }
        } else {
            amFanActive = false;
            amFanRunning = false;
            actionMode.resetFanMotion();
            actionModeAnimator.setValue(true, animate);
        }
        applyFactors(animated);
        backButton.setActionMode(true, animate);
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needCheckSystemBarColors);
    }

    public void hideActionMode() {
        if (actionMode == null || !actionModeVisible) {
            return;
        }
        actionModeVisible = false;
        actionMode.hideAllPopupMenus();
        final boolean animate = isAnimationsAllowed();
        if (useSpringGlassPress()) {
            if (animate) {
                if (!amFanActive) {
                    amFanState[0] = actionModeAnimator.getFloatValue();
                    amFanState[1] = 0f;
                    amFanActive = true;
                }
                amFanPeakT = Math.max(amFanPeakT, amFanState[0]);
                amFanTarget = 0f;
                amFanCoalesceKicked = false;
                amFanRunning = true;
                actionModeAnimator.setValue(false, false);
                ensurePressFrame();
            } else {
                snapActionModeFan(0f);
                actionModeAnimator.setValue(false, false);
            }
        } else {
            if (glassMenu != null && animate) {
                menuPillJellyPending = true;
            }
            amFanActive = false;
            amFanRunning = false;
            actionMode.resetFanMotion();
            actionModeAnimator.setValue(false, animate);
        }
        applyFactors();
        backButton.setActionMode(false, animate);
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needCheckSystemBarColors);
    }

    public boolean isActionModeShowed() {
        return actionMode != null && actionModeVisible;
    }

    public float getActionModeFactor() {
        return amFanActive ? GlassMorphMath.clamp01(amFanState[0]) : actionModeAnimator.getFloatValue();
    }

    /* Search */

    void setSearchItem(@Nullable SimpleActionBarMenuItem item) {
        if (item == null && searchItem != null && searchFieldVisible) {
            closeSearchField(true);
        }
        searchItem = item;
    }

    private ActionBarMenuItem.ActionBarMenuItemSearchListener getSearchListener() {
        return searchItem != null ? searchItem.getSearchListener() : null;
    }

    public float getSearchFactor() {
        return searchAnimator.getFloatValue();
    }

    public boolean isSearchFieldVisible() {
        return searchFieldVisible;
    }

    public void setSearchFieldHint(CharSequence hint) {
        searchFieldHint = hint;
        if (searchField != null) {
            searchField.setHint(hint);
        }
    }

    public void setSearchFieldText(CharSequence text) {
        if (searchField == null) {
            pendingSearchFieldText = text;
            return;
        }
        searchField.setText(text);
        if (!TextUtils.isEmpty(text)) {
            searchField.setSelection(text.length());
        }
    }

    public EditTextBoldCursor getSearchField() {
        createSearchLayout();
        return searchField;
    }

    public void openSearchField(boolean animated) {
        openSearchField(true, animated);
    }

    public void openSearchField(String text, boolean animated) {
        if (openSearchField(true, animated) && text != null) {
            setSearchFieldText(text);
        }
    }

    public boolean openSearchField(boolean openKeyboard, boolean animated) {
        if (searchItem == null || searchFieldVisible || actionModeVisible) {
            return false;
        }
        final ActionBarMenuItem.ActionBarMenuItemSearchListener listener = getSearchListener();
        if (listener != null) {
            listener.onPreToggleSearch();
            if (!listener.canToggleSearch()) {
                return false;
            }
        }
        createSearchLayout();
        searchFieldVisible = true;
        cancelMenuPillJelly();
        if (menu != null) {
            menu.hideAllPopupMenus();
        }
        searchField.setText(pendingSearchFieldText != null ? pendingSearchFieldText : "");
        pendingSearchFieldText = null;
        searchField.requestFocus();
        if (openKeyboard) {
            AndroidUtilities.showKeyboard(searchField);
        }
        searchAnimator.setValue(true, animated && isAnimationsAllowed());
        applyFactors(animated);
        if (listener != null) {
            listener.onSearchExpand();
        }
        return true;
    }

    public void closeSearchField() {
        closeSearchField(true);
    }

    public void closeSearchField(boolean closeKeyboard) {
        if (!searchFieldVisible) {
            return;
        }
        final ActionBarMenuItem.ActionBarMenuItemSearchListener listener = getSearchListener();
        if (listener != null && !listener.canCollapseSearch()) {
            return;
        }
        searchFieldVisible = false;
        if (glassMenu != null && isAnimationsAllowed()) {
            menuPillJellyPending = true;
        }
        searchField.clearFocus();
        if (closeKeyboard) {
            AndroidUtilities.hideKeyboard(searchField);
        }
        searchAnimator.setValue(false, isAnimationsAllowed());
        applyFactors();
        if (listener != null) {
            listener.onSearchCollapse();
        }
    }

    /**
     * Whether a back press stays in the header: it closes an open menu or the search field. A closing
     * menu takes it too: a back gesture whose touch has started closing the menu must not leave the screen.
     */
    public boolean hasBackAction() {
        return openMenuOverlay != null || !actionModeVisible && searchFieldVisible;
    }

    /** Closes an open menu or the search field. Returns true if the back press was consumed. */
    public boolean onBackPressed() {
        if (openMenuOverlay != null) {
            closeMenuOverlay(true);
            return true;
        }
        if (!actionModeVisible && searchFieldVisible) {
            closeSearchField();
            return true;
        }
        return false;
    }

    private void createSearchLayout() {
        if (searchLayout != null) {
            return;
        }
        final Context context = getContext();
        searchLayout = new FrameLayout(context);
        searchLayout.setVisibility(INVISIBLE);
        addView(searchLayout, indexOfChild(backButton), LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 46, Gravity.TOP | Gravity.LEFT));


        final LinearLayout searchFieldLayout = new LinearLayout(context);
        searchFieldLayout.setOrientation(LinearLayout.HORIZONTAL);
        searchLayout.addView(searchFieldLayout, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.LEFT | Gravity.TOP, 18, 0, 42, 0));

        searchCaptionView = new TextView(context);
        searchCaptionView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        searchCaptionView.setSingleLine(true);
        searchCaptionView.setEllipsize(TextUtils.TruncateAt.END);
        searchCaptionView.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        searchCaptionView.setPadding(0, 0, dp(4), 0);
        searchCaptionView.setVisibility(GONE);
        searchFieldLayout.addView(searchCaptionView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT));

        searchField = new EditTextBoldCursor(context) {
            @Override
            public boolean onKeyDown(int keyCode, KeyEvent event) {
                if (keyCode == KeyEvent.KEYCODE_DEL && length() == 0 && isSearchCaptionVisible()) {
                    clearSearchCaption();
                    return true;
                }
                return super.onKeyDown(keyCode, event);
            }
        };
        searchField.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        searchField.setSingleLine(true);
        searchField.setBackground(null);
        searchField.setPadding(0, 0, 0, 0);
        searchField.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        searchField.setInputType(searchField.getInputType() | EditorInfo.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        searchField.setImeOptions(EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_ACTION_SEARCH);
        searchField.setTextIsSelectable(false);
        searchField.setCursorSize(dp(20));
        searchField.setCursorWidth(1.5f);
        if (searchFieldHint != null) {
            searchField.setHint(searchFieldHint);
        }
        searchField.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || event != null && (event.getAction() == KeyEvent.ACTION_UP && event.getKeyCode() == KeyEvent.KEYCODE_SEARCH || event.getAction() == KeyEvent.ACTION_DOWN && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                AndroidUtilities.hideKeyboard(searchField);
                final ActionBarMenuItem.ActionBarMenuItemSearchListener listener = getSearchListener();
                if (listener != null) {
                    listener.onSearchPressed(searchField);
                }
            }
            return false;
        });
        searchField.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                checkSearchClearButton();
                final ActionBarMenuItem.ActionBarMenuItemSearchListener listener = getSearchListener();
                if (listener != null) {
                    listener.onTextChanged(searchField);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
        searchFieldLayout.addView(searchField, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f));

        searchClearButton = new ImageView(context);
        searchClearButton.setScaleType(ImageView.ScaleType.CENTER);
        searchClearButton.setImageResource(R.drawable.ic_close_white);
        searchClearButton.setContentDescription(LocaleController.getString(R.string.ClearButton));
        searchClearButton.setOnClickListener(v -> {
            if (searchField.length() != 0) {
                searchField.setText("");
            } else if (isSearchCaptionVisible()) {
                clearSearchCaption();
            }
            searchField.requestFocus();
            AndroidUtilities.showKeyboard(searchField);
        });
        searchLayout.addView(searchClearButton, LayoutHelper.createFrame(42, 42, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 2, 0));

        updateSearchColors();
        checkSearchClearButton();
        onFactorChanged(ANIMATOR_SEARCH_CLEAR, searchClearAnimator.getFloatValue(), 0, null);
    }

    private void updateSearchColors() {
        searchField.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        searchCaptionView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        searchField.setHintTextColor(getThemedColor(Theme.key_windowBackgroundWhiteHintText));
        searchField.setCursorColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        searchField.setHighlightColor(getThemedColor(Theme.key_chat_inTextSelectionHighlight));
        searchField.setHandlesColor(getThemedColor(Theme.key_chat_TextSelectionCursor));
        final PorterDuffColorFilter filter = new PorterDuffColorFilter(getThemedColor(Theme.key_windowBackgroundWhiteGrayIcon), PorterDuff.Mode.SRC_IN);
        searchClearButton.setColorFilter(filter);
        searchClearButton.setBackground(Theme.createSelectorDrawable(itemsBackgroundColor, 1));
    }

    /** A non editable prefix of the search query, e.g. the selected color; null to hide. */
    public void setSearchFieldCaption(CharSequence caption) {
        createSearchLayout();
        searchCaptionView.setText(caption);
        searchCaptionView.setVisibility(TextUtils.isEmpty(caption) ? GONE : VISIBLE);
        checkSearchClearButton();
    }

    private boolean isSearchCaptionVisible() {
        return searchCaptionView != null && searchCaptionView.getVisibility() == VISIBLE;
    }

    private void clearSearchCaption() {
        final ActionBarMenuItem.ActionBarMenuItemSearchListener listener = getSearchListener();
        if (listener != null && !listener.canClearCaption()) {
            return;
        }
        searchCaptionView.setVisibility(GONE);
        checkSearchClearButton();
        if (listener != null) {
            listener.onCaptionCleared();
        }
    }

    private void checkSearchClearButton() {
        if (searchField == null) {
            return;
        }
        final ActionBarMenuItem.ActionBarMenuItemSearchListener listener = getSearchListener();
        final boolean visible = searchField.length() > 0 || isSearchCaptionVisible() && (listener == null || listener.showClearForCaption())
            || listener != null && listener.forceShowClear();
        searchClearAnimator.setValue(visible, isAnimationsAllowed() && searchFieldVisible);
        searchClearButton.setEnabled(visible);
    }

    /* Animations */

    private void cancelMenuPillJelly() {
        menuPillJellyPending = false;
        if (menuPillJellySpring != null) {
            menuPillJellySpring.cancel();
        }
        menuPillJellyHolder.setValue(0f);
    }

    private void kickMenuPillJelly() {
        if (glassMenu == null || !canPlayJellySpring()) {
            return;
        }
        if (menuPillJellySpring == null) {
            menuPillJellySpring = new SpringAnimation(menuPillJellyHolder, 0f);
            menuPillJellySpring.setMinimumVisibleChange(SpringAnimation.MIN_VISIBLE_CHANGE_SCALE);
            menuPillJellySpring.setSpring(new SpringForce(0f)
                    .setStiffness(MENU_JELLY_SPRING_STIFFNESS)
                    .setDampingRatio(MENU_JELLY_SPRING_DAMPING));
            menuPillJellySpring.addUpdateListener((animation, value, velocity) -> {
                if (menu != null) {
                    final float menuScale = lerp(0.7f, 1f, (1f - getStagedSearchProgress()) * (1f - getStagedActionModeProgress()));
                    menu.setScaleX(menuScale * (1f + 0.045f * value));
                    menu.setScaleY(menuScale * (1f - 0.055f * value));
                }
                invalidate();
            });
        }
        menuPillJellySpring.cancel();
        menuPillJellySpring.setStartVelocity(6.8f);
        menuPillJellySpring.animateToFinalPosition(0f);
    }

    @Override
    public void onFactorChanged(int id, float factor, float fraction, FactorAnimator callee) {
        if (id == ANIMATOR_SEARCH_CLEAR) {
            if (searchClearButton != null) {
                searchClearButton.setAlpha(factor);
                searchClearButton.setScaleX(0.5f + 0.5f * factor);
                searchClearButton.setScaleY(0.5f + 0.5f * factor);
                searchClearButton.setVisibility(factor > 0 ? VISIBLE : INVISIBLE);
            }
            return;
        }
        if (id == ANIMATOR_BACK_PRESSED || id == ANIMATOR_MENU_PRESSED || id == ANIMATOR_DONE_PRESSED || id == ANIMATOR_TITLE_PRESSED) {
            invalidate();
            return;
        }
        applyFactors();
    }

    private void applyFactors() {
        applyFactors(true);
    }

    private void applyFactors(boolean animateTitleReveal) {
        final float s = getStagedSearchProgress();
        final float a = getStagedActionModeProgress();
        final float sk = s * (1f - a);

        syncTitleRevealSpring(animateTitleReveal);
        if (menuPillJellyPending && !searchFieldVisible && !actionModeVisible
                && getSearchFactor() <= 0.14f && getActionModeFactor() <= 0.14f) {
            menuPillJellyPending = false;
            kickMenuPillJelly();
        }
        final float reveal = titleRevealHolder.getValue();
        final float titleAlpha = Utilities.clamp01(reveal / 0.42f) * titlesAlpha;
        final float titleScaleX = lerp(0.32f, 1f, reveal);
        final float titleScaleY = lerp(0.52f, 1f, reveal * 0.97f);
        if (titleLayout.getWidth() > 0 && titleLayout.getHeight() > 0) {
            titleLayout.setPivotX(titleLayout.getWidth() * 0.5f);
            titleLayout.setPivotY(titleLayout.getHeight() * 0.5f);
        }
        setAlphaAndVisibility(titleLayout, titleAlpha);
        titleLayout.setScaleX(titleScaleX);
        titleLayout.setScaleY(titleScaleY);

        if (doneButton != null) {
            final float hide = (1f - s) * (1f - a);
            final float visible = doneButton.getVisibleFactor() * hide;
            setAlphaAndVisibility(doneButton, visible);
            final float scale = doneButton.drawsGlass() ? lerp(0.6f, 1f, visible) : lerp(0.8f, 1f, hide);
            doneButton.setScaleX(scale);
            doneButton.setScaleY(scale);
        }
        if (menu != null) {
            menu.setTranslationX(-getDoneButtonSpace(false));
            final float menuAlpha = (1f - s) * (1f - a);
            setAlphaAndVisibility(menu, menuAlpha);
            final float j = menuPillJellyHolder.getValue();
            final float scale = lerp(0.7f, 1f, menuAlpha);
            menu.setPivotX(menu.getWidth() - dp(19));
            menu.setPivotY(menu.getHeight() / 2f);
            menu.setScaleX(scale * (1f + 0.045f * j));
            menu.setScaleY(scale * (1f - 0.055f * j));
        }
        // custom children (screen buttons, avatars) behave like the menu
        final float customAlpha = Utilities.clamp01(reveal / 0.42f);
        for (int i = 0, N = getChildCount(); i < N; i++) {
            final View child = getChildAt(i);
            if (!isOwnChild(child) && child.getVisibility() != GONE) {
                setAlphaAndVisibility(child, customAlpha);
            }
        }
        if (actionMode != null) {
            if (amFanActive) {
                setAlphaAndVisibility(actionMode, a > 0.001f ? 1f : 0f);
                actionMode.setScaleX(1f);
                actionMode.setScaleY(1f);
                actionMode.applyFanProgress(a, true, !actionModeVisible);
            } else {
                actionMode.resetFanMotion();
                setAlphaAndVisibility(actionMode, a);
                final float scale = lerp(0.7f, 1f, a);
                actionMode.setPivotX(actionMode.getWidth() - dp(19));
                actionMode.setPivotY(actionMode.getHeight() / 2f);
                actionMode.setScaleX(scale);
                actionMode.setScaleY(scale);
            }
        }
        final float titleAmAlpha = amFanActive ? GlassMorphMath.smoothstep(0.16f, 0.86f, a) : a;
        if (actionModeTitle != null) {
            setAlphaAndVisibility(actionModeTitle, titleAmAlpha);
            actionModeTitle.setTranslationX(-dp(16) * (1f - a));
        }
        if (actionModeSubtitle != null) {
            setAlphaAndVisibility(actionModeSubtitle, titleAmAlpha);
            actionModeSubtitle.setTranslationX(-dp(16) * (1f - a));
        }
        if (searchLayout != null) {
            final float searchTextAlpha = searchFieldVisible ? Utilities.clamp01((sk - 0.16f) / 0.62f) : Utilities.clamp01(sk / 0.72f);
            setAlphaAndVisibility(searchLayout, searchTextAlpha);
            computeMenuPill(menuPillRect);
            searchLayout.setTranslationX(Math.max(0, menuPillRect.left - getSearchPillLeft()));
        }
        if (hasBackButton()) {
            backButton.setVisibility(VISIBLE);
            backButton.setAlpha(1f);
            backButton.setScaleX(1f);
            backButton.setScaleY(1f);
        } else {
            backButton.setVisibility(a > 0 ? VISIBLE : GONE);
            backButton.setAlpha(a);
            backButton.setScaleX(lerp(0.6f, 1f, a));
            backButton.setScaleY(lerp(0.6f, 1f, a));
        }
        backButton.invalidate();
        invalidate();
    }

    private static void setAlphaAndVisibility(View view, float alpha) {
        view.setAlpha(alpha);
        view.setVisibility(alpha > 0 ? VISIBLE : INVISIBLE);
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        backButton.setEnabled(enabled);
        if (menu != null) {
            menu.setEnabled(enabled);
        }
        if (doneButton != null) {
            doneButton.setEnabled(enabled);
        }
    }

    /* Back button view: crossfades its icon with a cross in action mode */

    private class BackButtonView extends View implements FactorAnimator.Target {
        private Drawable drawable;
        private Drawable replacedDrawable;
        private final Drawable closeDrawable;
        private final BoolAnimator closeAnimator = new BoolAnimator(0, this, CubicBezierInterpolator.EASE_OUT_QUINT, DURATION);
        private final FactorAnimator replaceAnimator = new FactorAnimator(1, this, CubicBezierInterpolator.EASE_OUT_QUINT, DURATION, 1f);

        BackButtonView(Context context) {
            super(context);
            closeDrawable = ContextCompat.getDrawable(context, R.drawable.ic_ab_close).mutate();
            updateColors();
        }

        void setDrawable(Drawable drawable) {
            replaceAnimator.cancel();
            replaceAnimator.forceFactor(1f);
            replacedDrawable = null;
            if (this.drawable != null) {
                this.drawable.setCallback(null);
            }
            this.drawable = drawable;
            if (drawable != null) {
                drawable.setCallback(this);
                if (!actionModeVisible) {
                    closeAnimator.setValue(false, false);
                }
            }
            updateColors();
            invalidate();
        }

        /** The old icon shrinks away and the new one grows in its place, the glass circle stays. */
        void replaceDrawable(Drawable drawable) {
            if (this.drawable == null || !isAnimationsAllowed()) {
                setDrawable(drawable);
                return;
            }
            final Drawable old = this.drawable;
            setDrawable(drawable);
            replacedDrawable = old;
            replaceAnimator.forceFactor(0f);
            replaceAnimator.animateTo(1f);
        }

        @Override
        protected boolean verifyDrawable(@NonNull Drawable who) {
            return who == drawable || who == replacedDrawable || super.verifyDrawable(who);
        }

        void updateColors() {
            setBackground(Theme.createSelectorDrawable(itemsBackgroundColor, 1));
            if (drawable instanceof BackDrawable) {
                ((BackDrawable) drawable).setColor(itemsColor);
                ((BackDrawable) drawable).setRotatedColor(itemsActionModeColor);
            } else if (drawable instanceof MenuDrawable) {
                ((MenuDrawable) drawable).setIconColor(itemsColor);
            } else if (drawable != null) {
                drawable.setColorFilter(new PorterDuffColorFilter(itemsColor, PorterDuff.Mode.SRC_IN));
            }
            closeDrawable.setColorFilter(new PorterDuffColorFilter(itemsActionModeColor, PorterDuff.Mode.SRC_IN));
            invalidate();
        }

        void setActionMode(boolean value, boolean animated) {
            if (drawable == null) {
                // the close button is shown alone: it scales in and out with the action mode
                if (value) {
                    closeAnimator.setValue(true, false);
                }
                return;
            }
            if (drawable instanceof BackDrawable) {
                ((BackDrawable) drawable).setRotation(value ? 1 : 0, animated);
                return;
            }
            closeAnimator.setValue(value, animated);
        }

        @Override
        public void onFactorChanged(int id, float factor, float fraction, FactorAnimator callee) {
            invalidate();
        }

        @Override
        public void onFactorChangeFinished(int id, float finalFactor, FactorAnimator callee) {
            if (id == 1 && finalFactor == 1f) {
                replacedDrawable = null;
            }
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            final float cx = getWidth() / 2f, cy = getHeight() / 2f;
            final float f = closeAnimator.getFloatValue();
            final float r = replaceAnimator.getFactor();
            if (replacedDrawable != null && r < 0.5f) {
                drawCentered(canvas, replacedDrawable, cx, cy, (1f - f) * (1f - r * 2f), 0);
            } else if (drawable != null && f < 1f) {
                drawCentered(canvas, drawable, cx, cy, (1f - f) * Math.min(1f, (r - 0.5f) * 2f + (replacedDrawable == null ? 1f : 0f)), -90f * f);
            }
            if (f > 0f) {
                drawCentered(canvas, closeDrawable, cx, cy, f, 90f * (1f - f));
            }
        }

        private void drawCentered(Canvas canvas, Drawable d, float cx, float cy, float alpha, float rotation) {
            int w = d.getIntrinsicWidth(), h = d.getIntrinsicHeight();
            if (w <= 0 || h <= 0) {
                w = h = dp(24);
            }
            // some drawables (BackDrawable) ignore their bounds, so the canvas is moved instead
            d.setBounds(0, 0, w, h);
            d.setAlpha((int) (255 * alpha));
            canvas.save();
            canvas.rotate(rotation, cx, cy);
            final float scale = lerp(0.6f, 1f, alpha);
            canvas.scale(scale, scale, cx, cy);
            canvas.translate(cx - w / 2f, cy - h / 2f);
            d.draw(canvas);
            canvas.restore();
        }

        @Override
        public void setAlpha(float alpha) {
            super.setAlpha(alpha);
            SimpleActionBar.this.invalidate();
        }

        @Override
        public void setTranslationX(float translationX) {
            super.setTranslationX(translationX);
            SimpleActionBar.this.invalidate();
        }
    }

    /* Title and subtitle, centered between the back button and the menu */

    private class TitleLayout extends FrameLayout {
        final SimpleTextView[] titleViews = new SimpleTextView[2];
        SimpleTextView subtitleView;
        /** The previous subtitle while it slides out, see {@link #setSubtitleAnimated}. */
        SimpleTextView subtitleOutView;
        CharSequence subtitle;
        private int sideInset;

        TitleLayout(Context context) {
            super(context);
            setClipChildren(false);
        }

        private int safeLeft;
        private int safeRight = -1;

        void setSideInset(int value) {
            if (sideInset != value) {
                sideInset = value;
                requestLayout();
            }
        }

        /** The span the glass title pill may occupy (between the back button and the menu pill), or -1 for none. */
        void setSafeSpan(int left, int right) {
            if (safeLeft != left || safeRight != right) {
                safeLeft = left;
                safeRight = right;
                requestLayout();
            }
        }

        /**
         * Centre of the title: the middle of the row, moved only as far as the pill around the text needs to
         * stay inside the safe span. The pill is clamped the same way when it is drawn, so text and pill stay concentric.
         */
        private int titleCenterX(int width) {
            float center = width / 2f;
            if (safeRight < 0) {
                return Math.round(center);
            }
            int contentWidth = 0;
            for (SimpleTextView view : titleViews) {
                if (view != null && view.getVisibility() != GONE) {
                    contentWidth = Math.max(contentWidth, view.getMeasuredWidth());
                }
            }
            if (hasSubtitle()) {
                contentWidth = Math.max(contentWidth, subtitleView.getMeasuredWidth());
            }
            final float pill = Math.min(safeRight - safeLeft, contentWidth + dp(36));
            if (center + pill / 2f > safeRight) {
                center = safeRight - pill / 2f;
            }
            if (center - pill / 2f < safeLeft) {
                center = safeLeft + pill / 2f;
            }
            return Math.round(center);
        }

        void createTitleView(int i) {
            if (titleViews[i] != null) {
                return;
            }
            final SimpleTextView view = new SimpleTextView(getContext());
            view.setGravity(Gravity.CENTER);
            view.setTypeface(AndroidUtilities.bold());
            view.setTextSize(17);
            view.setTextColor(titleColor);
            view.setEmojiColor(titleColor);
            view.setDrawablePadding(dp(4));
            view.setPadding(0, dp(8), 0, dp(8));
            view.setRightDrawableTopPadding(-dp(1));
            titleViews[i] = view;
            addView(view, 0, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP));
        }

        void setTitle(CharSequence value) {
            createTitleView(0);
            if (titleViews[1] != null) {
                titleViews[1].animate().cancel();
                titleViews[1].setVisibility(GONE);
            }
            titleViews[0].animate().cancel();
            titleViews[0].setAlpha(1f);
            titleViews[0].setTranslationY(0);
            titleViews[0].setText(value);
            titleViews[0].setVisibility(TextUtils.isEmpty(value) ? INVISIBLE : VISIBLE);
        }

        void setTitleAnimated(CharSequence value, boolean fromBottom, long duration, Interpolator interpolator) {
            createTitleView(0);
            createTitleView(1);
            final SimpleTextView old = titleViews[0];
            titleViews[0] = titleViews[1];
            titleViews[1] = old;

            final SimpleTextView now = titleViews[0];
            now.animate().cancel();
            now.setText(value);
            now.setVisibility(VISIBLE);
            now.setAlpha(0f);
            now.setTranslationY(fromBottom ? dp(16) : -dp(16));
            now.animate().alpha(1f).translationY(0).setDuration(duration).setInterpolator(interpolator).start();

            old.animate().cancel();
            old.animate().alpha(0f).translationY(fromBottom ? -dp(16) : dp(16)).setDuration(duration).setInterpolator(interpolator)
                .withEndAction(() -> old.setVisibility(GONE)).start();
            requestLayout();
        }

        private SimpleTextView createSubtitleView() {
            final SimpleTextView view = new SimpleTextView(getContext());
            view.setGravity(Gravity.CENTER);
            view.setTextSize(14);
            view.setTextColor(subtitleColor);
            addView(view, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP));
            return view;
        }

        void setSubtitle(CharSequence value) {
            subtitle = value;
            if (subtitleOutView != null) {
                subtitleOutView.animate().cancel();
                subtitleOutView.setVisibility(GONE);
            }
            if (subtitleView == null) {
                if (TextUtils.isEmpty(value)) {
                    return;
                }
                subtitleView = createSubtitleView();
            }
            subtitleView.animate().cancel();
            subtitleView.setAlpha(1f);
            subtitleView.setTranslationY(0);
            subtitleView.setText(value);
            subtitleView.setVisibility(TextUtils.isEmpty(value) ? GONE : VISIBLE);
            requestLayout();
        }

        void setSubtitleAnimated(CharSequence value) {
            if (!hasSubtitle() || TextUtils.isEmpty(value) || TextUtils.equals(subtitle, value)) {
                if (!TextUtils.equals(subtitle, value)) {
                    setSubtitle(value);
                }
                return;
            }
            subtitle = value;
            if (subtitleOutView == null) {
                subtitleOutView = createSubtitleView();
            }
            final SimpleTextView out = subtitleView;
            subtitleView = subtitleOutView;
            subtitleOutView = out;

            subtitleView.animate().cancel();
            subtitleView.setText(value);
            subtitleView.setVisibility(VISIBLE);
            subtitleView.setAlpha(0f);
            subtitleView.setTranslationY(dp(6));
            subtitleView.animate().alpha(1f).translationY(0).setDuration(DURATION).setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();

            out.animate().cancel();
            out.animate().alpha(0f).translationY(-dp(6)).setDuration(DURATION).setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                .withEndAction(() -> out.setVisibility(GONE)).start();
            requestLayout();
        }

        private boolean isSubtitleView(View child) {
            return child == subtitleView || child == subtitleOutView;
        }

        void updateColors() {
            for (SimpleTextView view : titleViews) {
                if (view != null) {
                    view.setTextColor(titleColor);
                    view.setEmojiColor(titleColor);
                }
            }
            if (subtitleView != null) {
                subtitleView.setTextColor(subtitleColor);
            }
            if (subtitleOutView != null) {
                subtitleOutView.setTextColor(subtitleColor);
            }
        }

        private boolean hasSubtitle() {
            return subtitleView != null && subtitleView.getVisibility() != GONE;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            final int width = MeasureSpec.getSize(widthMeasureSpec);
            final int height = MeasureSpec.getSize(heightMeasureSpec);
            // with a wide menu the title leaves the middle of the row instead of being cut there
            final int available = Math.max(Math.max(0, width - sideInset * 2), safeRight - safeLeft - dp(36));
            for (SimpleTextView view : titleViews) {
                if (view != null && view.getVisibility() != GONE) {
                    view.measure(MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(dp(24) + view.getPaddingTop() + view.getPaddingBottom(), MeasureSpec.AT_MOST));
                }
            }
            if (hasSubtitle()) {
                subtitleView.measure(MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(dp(20), MeasureSpec.AT_MOST));
            }
            if (subtitleOutView != null && subtitleOutView.getVisibility() != GONE) {
                subtitleOutView.measure(MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(dp(20), MeasureSpec.AT_MOST));
            }
            for (int i = 0, N = getChildCount(); i < N; i++) {
                final View child = getChildAt(i);
                if (child != titleViews[0] && child != titleViews[1] && !isSubtitleView(child) && child.getVisibility() != GONE) {
                    measureChildWithMargins(child, widthMeasureSpec, 0, heightMeasureSpec, 0);
                }
            }
            setMeasuredDimension(width, height);
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            final int width = right - left;
            final int rowHeight = bottom - top;
            final boolean hasSubtitle = hasSubtitle();
            final int centerX = titleCenterX(width);
            for (SimpleTextView view : titleViews) {
                if (view == null || view.getVisibility() == GONE) {
                    continue;
                }
                final int textTop = hasSubtitle
                    ? (rowHeight / 2 - view.getTextHeight()) / 2 + dp(5)
                    : (rowHeight - view.getTextHeight()) / 2;
                final int l = centerX - view.getMeasuredWidth() / 2;
                final int t = textTop - view.getPaddingTop();
                view.layout(l, t, l + view.getMeasuredWidth(), t + view.getMeasuredHeight());
            }
            if (hasSubtitle) {
                for (SimpleTextView view : new SimpleTextView[] { subtitleView, subtitleOutView }) {
                    if (view == null || view.getVisibility() == GONE) {
                        continue;
                    }
                    final int textTop = rowHeight / 2 + (rowHeight / 2 - view.getTextHeight()) / 2 - dp(2);
                    final int l = centerX - view.getMeasuredWidth() / 2;
                    view.layout(l, textTop, l + view.getMeasuredWidth(), textTop + view.getTextHeight());
                }
            }
            for (int i = 0, N = getChildCount(); i < N; i++) {
                final View child = getChildAt(i);
                if (child != titleViews[0] && child != titleViews[1] && !isSubtitleView(child) && child.getVisibility() != GONE) {
                    final LayoutParams lp = (LayoutParams) child.getLayoutParams();
                    final int l = lp.leftMargin;
                    final int t = (rowHeight - child.getMeasuredHeight()) / 2 + lp.topMargin - lp.bottomMargin;
                    child.layout(l, t, l + child.getMeasuredWidth(), t + child.getMeasuredHeight());
                }
            }
        }
    }
}
