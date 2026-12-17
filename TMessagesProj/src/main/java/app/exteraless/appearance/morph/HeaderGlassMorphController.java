package app.exteraless.appearance.morph;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.LiquidGlassEffect;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;

import app.exteraless.appearance.LiquidGlassTuning;

/**
 * Reusable Android Liquid Glass header morph & tactile press bridge owned by {@code ActionBar} (and reusable by
 * {@code SimpleActionBar} in Phase 2B).
 * <p>
 * Decoupled from {@code ActionBar} internals via {@link Host}, drives at most 2 lazy cluster merge drawables
 * ({@code mergeGlassLeft} and {@code mergeGlassRight}, {@code MERGE_STRIDE_EXT = 16}) sampled from the host's own
 * live {@link BlurredBackgroundDrawableViewFactory}, runs a single {@link Choreographer} callback strictly while
 * animating ({@code 0.00 ms} idle cost), and applies Action Mode child fade/scale strictly on Canvas in
 * {@code ActionBarMenu.drawChild} so external {@code View.alpha}/{@code View.scale} owners are never clobbered.
 */
public final class HeaderGlassMorphController {

    public interface Host {
        @NonNull ViewGroup getHostView();
        @Nullable BlurredBackgroundDrawableViewFactory getGlassFactory();
        @Nullable BlurredBackgroundColorProvider getGlassColorProvider();
        boolean isGlassActive();
        boolean isMenuOverlayActive();
        boolean isActionModeShowing();
        boolean isSearchFieldShowing();
        @Nullable ViewGroup getActionModeContainer();
        @Nullable ViewGroup getNormalMenuContainer();
        @Nullable View getBackButtonView();
        @Nullable View getTitleView();
        @Nullable View getSubtitleView();
        @Nullable BlurredBackgroundDrawable getRestingBackDrawable();
        @Nullable BlurredBackgroundDrawable getRestingMenuDrawable();
        @NonNull Rect getBackRestRect();
        @NonNull Rect getTitleRestRect();
        @NonNull Rect getMenuRestRect();
        boolean isBackPillHittable();
        boolean isTitlePillHittable();
        boolean isMenuPillHittable();
        boolean hasActionModeRightAnchor();
        float getPillShadowAlpha();
        boolean isDrawableLiquidGlassEnabled(@Nullable BlurredBackgroundDrawable drawable);
        void onActionModeMorphFactorChanged(float factor);
        void onActionModeMorphFinishedOpen();
        void onActionModeMorphFinishedClose();
    }

    private final Host host;
    private final HeaderGlassMorphLogic.PressState press =
            new HeaderGlassMorphLogic.PressState(HeaderGlassMorphLogic.TOTAL_PRESS_SLOTS);
    private final HeaderGlassMorphLogic.RecoilBank normalRecoil =
            new HeaderGlassMorphLogic.RecoilBank(HeaderGlassMorphLogic.NORMAL_SLOTS);
    private final HeaderGlassMorphLogic.ActionModeEngine am = new HeaderGlassMorphLogic.ActionModeEngine();
    private final HeaderGlassMorphLogic.ActionModeEngine.StepResult stepResult =
            new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

    private final LiquidGlassPreset preset = LiquidGlassPreset.IOS_EXACT;
    private boolean actionModeMorphEnabled;

    // Lazy cluster merge drawables (max 2 per header, cleared to alpha=0 + empty bounds at [idle])
    @Nullable private BlurredBackgroundDrawable mergeGlassLeft;
    @Nullable private BlurredBackgroundDrawable mergeGlassRight;
    private boolean mergeLeftActive;
    private boolean mergeRightActive;

    // Choreographer state
    private boolean frameScheduled;
    private long lastFrameNanos;
    private final Choreographer.FrameCallback frameCallback = this::onFrame;

    // Pointer tracking (ActionBar-local coordinates via findPointerIndex)
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private int pressedSlot = -1;
    private boolean pendingDownConfirm;

    // Action Mode clickable pill press registry (updated each draw, zero alloc)
    private final View[] amPressViews = new View[HeaderGlassMorphLogic.MAX_AM_PRESS];
    private final Rect[] amPressRects = new Rect[HeaderGlassMorphLogic.MAX_AM_PRESS];
    private int amPressCount;

    // Action Mode child input-revocation restore table (guards against clobbering disabled items like forwardItem)
    private final View[] revokedViews = new View[HeaderGlassMorphLogic.MAX_AM_SLOTS + 4];
    private final boolean[] revokedEnabled = new boolean[HeaderGlassMorphLogic.MAX_AM_SLOTS + 4];
    private final boolean[] revokedClickable = new boolean[HeaderGlassMorphLogic.MAX_AM_SLOTS + 4];
    private int revokedCount;
    private boolean inputRevoked;

    // Action Mode sync scratch buffers (zero per-frame alloc)
    private final Object[] syncKeys = new Object[HeaderGlassMorphLogic.MAX_AM_SLOTS];
    private final float[] syncRestCx = new float[HeaderGlassMorphLogic.MAX_AM_SLOTS];
    private final float[] syncRestCy = new float[HeaderGlassMorphLogic.MAX_AM_SLOTS];
    private final float[] syncRestHalf = new float[HeaderGlassMorphLogic.MAX_AM_SLOTS];

    // API 31+ optical icon blur tracking for replacedSwap (zero-alloc, strict null-reset on rest/detach)
    private static final float ICON_BLUR_EPSILON = 0.1f;
    private final View[] blurredViews = new View[HeaderGlassMorphLogic.MAX_AM_SLOTS];
    private final float[] blurredRadii = new float[HeaderGlassMorphLogic.MAX_AM_SLOTS];
    private final boolean[] blurredSeen = new boolean[HeaderGlassMorphLogic.MAX_AM_SLOTS];
    private int blurredCount;
    private final Object[] transientBlurHosts = new Object[HeaderGlassMorphLogic.MAX_AM_SLOTS];

    // Left cluster morph state (counter & close button)
    @Nullable private View leftCounterView;
    @Nullable private View leftCloseView;
    private boolean leftCloseIsAnchor;
    private final float[] leftAnchorRect = new float[4];
    private final float[] counterRestRect = new float[4];
    private final float[] counterCurRect = new float[4];
    private final float[] extraCloseRestRect = new float[4];
    private final float[] extraCloseCurRect = new float[4];
    private float leftCounterAlpha = 1f;
    private float leftCounterPillAlpha = 1f;
    private float leftCounterScale = 1f;
    private float leftCloseAlpha = 1f;
    private float leftCloseScale = 1f;

    public HeaderGlassMorphController(@NonNull Host host) {
        this.host = host;
        for (int i = 0; i < amPressRects.length; i++) {
            amPressRects[i] = new Rect();
        }
    }

    /** Enables Phase 2A C3 Action Mode liquid fan & dynamic ghost-slot swaps (off in C2 press-only commit). */
    public void setActionModeMorphEnabled(boolean enabled) {
        if (actionModeMorphEnabled == enabled) {
            return;
        }
        actionModeMorphEnabled = enabled;
        if (!enabled) {
            settleActionModeOnly();
        }
    }

    public boolean isActionModeMorphEnabled() {
        return actionModeMorphEnabled;
    }

    /** True when header Liquid Glass press & morph engine is live for this host. */
    public boolean isActive() {
        return host.isGlassActive()
                && host.getGlassFactory() != null
                && LiquidGlassTuning.motionEnabled();
    }

    /** True when Action Mode liquid morphing specifically should own Action Mode transitions. */
    public boolean isActionModeMorphActive() {
        return actionModeMorphEnabled && isActive();
    }

    /** True when Level B AGSL merge shader is available on this device and host factory supports RenderNode glass. */
    public boolean bridgeAvailable() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || !LiquidGlassEffect.mergeActive()
                || !isActive()) {
            return false;
        }
        final BlurredBackgroundDrawable ref = host.getRestingMenuDrawable() != null
                ? host.getRestingMenuDrawable() : host.getRestingBackDrawable();
        return ref != null && host.isDrawableLiquidGlassEnabled(ref) && ref.shouldHaveDisplayList();
    }

    public boolean isAnimating() {
        return press.isAnimating() || normalRecoil.isAnimating() || (actionModeMorphEnabled && am.isAnimating());
    }

    public boolean isActionModeTransitionRunning() {
        return actionModeMorphEnabled && (am.fanActive || am.pendingFanOpen || am.isAnimating());
    }

    public boolean isActionModeFanActive() {
        return actionModeMorphEnabled && (am.fanActive || am.pendingFanOpen);
    }

    public boolean isMergingLeft() {
        return mergeLeftActive;
    }

    public boolean isMergingRight() {
        return mergeRightActive;
    }

    public float getActionModeFactor() {
        return am.factor();
    }

    /** Staggered normal-header fade (open 0..0.30, close returns 0.45..0) synced across ActionBar & ChatActivity. */
    public float getNormalHeaderFade() {
        return HeaderGlassMorphLogic.normalHeaderFadeOut(am.factor(), am.isClosing());
    }

    /** Standalone Level-A counter pill alpha during fan open/close (strictly 1f at idle). */
    public float getLeftCounterPillAlpha() {
        return isActionModeMorphActive() && am.fanActive ? leftCounterPillAlpha : 1f;
    }

    /** Standalone Level-A close pill alpha during fan open/close (strictly 1f at idle). */
    public float getLeftClosePillAlpha() {
        return isActionModeMorphActive() && am.fanActive
                ? (leftCloseIsAnchor ? leftCloseAlpha : leftCounterPillAlpha)
                : 1f;
    }

    // -------------------------------------------------------------------------
    // Tactile press & recoil queries (normal + Action Mode pills)
    // -------------------------------------------------------------------------

    public float getNormalPressLevel(int slot) {
        return isActive() ? press.level(slot) : 0f;
    }

    public float getNormalElasticPress(int slot) {
        return isActive() ? HeaderGlassMorphLogic.elasticPressProgress(press.level(slot)) : 0f;
    }

    public float getNormalPressScale(int slot, float widthPx, float heightPx) {
        if (!isActive()) {
            return 1f;
        }
        return HeaderGlassMorphLogic.scaleForPill(
                press.level(slot), widthPx, heightPx, HeaderGlassMorphLogic.WIDE_PILL_MAX_DELTA);
    }

    public float getNormalRecoil(int slot) {
        return isActive() ? normalRecoil.offset(slot) : 0f;
    }

    public void kickMenuWidthRecoil(float oldWidthPx, float newWidthPx) {
        if (!isActive() || host.isMenuOverlayActive() || host.isActionModeShowing()) {
            return;
        }
        if (Math.abs(newWidthPx - oldWidthPx) > AndroidUtilities.dp(6)) {
            normalRecoil.kick(HeaderGlassMorphLogic.SLOT_MENU, HeaderGlassMorphLogic.MENU_WIDTH_RECOIL_KICK);
            ensureFrame();
        }
    }

    public void clearActionModePressRects() {
        for (int i = 0; i < amPressCount; i++) {
            amPressViews[i] = null;
            amPressRects[i].setEmpty();
        }
        amPressCount = 0;
    }

    /** Registers a clickable Action Mode pill rect (in ActionBar-local coordinates) for tactile press hit-testing. */
    public void registerActionModePressRect(@Nullable View view, int l, int t, int r, int b) {
        if (view == null || amPressCount >= amPressViews.length || r <= l || b <= t) {
            return;
        }
        if (!isClickableActionModePill(view)) {
            return;
        }
        final int idx = amPressCount++;
        amPressViews[idx] = view;
        amPressRects[idx].set(l, t, r, b);
    }

    public static boolean isClickableActionModePill(@Nullable View view) {
        if (view == null || !view.isEnabled() || !view.isClickable()) {
            return false;
        }
        final String cls = view.getClass().getSimpleName();
        return "ActionBarMenuItem".equals(cls) || view instanceof ImageView;
    }

    public float getActionModePressLevel(@Nullable View view) {
        if (view == null || !isActive()) {
            return 0f;
        }
        final int slot = findAmPressSlot(view);
        return slot >= 0 ? press.level(HeaderGlassMorphLogic.NORMAL_SLOTS + slot) : 0f;
    }

    public float getActionModeElasticPress(@Nullable View view) {
        return HeaderGlassMorphLogic.elasticPressProgress(getActionModePressLevel(view));
    }

    public float getActionModePressScale(@Nullable View view, float widthPx, float heightPx) {
        final float lvl = getActionModePressLevel(view);
        if (lvl <= 0f) {
            return 1f;
        }
        return HeaderGlassMorphLogic.scaleForPill(lvl, widthPx, heightPx, HeaderGlassMorphLogic.WIDE_PILL_MAX_DELTA);
    }

    private int findAmPressSlot(View view) {
        for (int i = 0; i < amPressCount; i++) {
            if (amPressViews[i] == view) {
                return i;
            }
        }
        return -1;
    }

    // -------------------------------------------------------------------------
    // Touch hit-testing (ActionBar-local coordinates via findPointerIndex)
    // -------------------------------------------------------------------------

    public void onTouchEvent(@NonNull MotionEvent ev) {
        if (!isActive() || host.isMenuOverlayActive()) {
            if (activePointerId != MotionEvent.INVALID_POINTER_ID || press.isAnimating()) {
                activePointerId = MotionEvent.INVALID_POINTER_ID;
                pressedSlot = -1;
                pendingDownConfirm = false;
                press.releaseAll(true);
                ensureFrameIfNeeded();
            }
            return;
        }
        final int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            activePointerId = ev.getPointerId(0);
            final float x = ev.getX(0);
            final float y = ev.getY(0);
            final int hit = hitTestSlot(x, y);
            if (pressedSlot >= 0 && pressedSlot != hit) {
                press.releaseImmediate(pressedSlot);
            }
            pressedSlot = hit;
            pendingDownConfirm = hit >= 0;
            if (hit >= 0) {
                press.setPressed(hit, true);
                ensureFrame();
            }
        } else if (action == MotionEvent.ACTION_MOVE && activePointerId != MotionEvent.INVALID_POINTER_ID && pressedSlot >= 0) {
            final int idx = ev.findPointerIndex(activePointerId);
            if (idx < 0) {
                releaseActivePress(false);
                return;
            }
            final float x = ev.getX(idx);
            final float y = ev.getY(idx);
            final int slop = AndroidUtilities.dp(6);
            if (!isPointInSlot(pressedSlot, x, y, slop)) {
                releaseActivePress(true);
            }
        } else if (action == MotionEvent.ACTION_POINTER_UP && activePointerId != MotionEvent.INVALID_POINTER_ID) {
            if (ev.getPointerId(ev.getActionIndex()) == activePointerId) {
                releaseActivePress(false);
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            releaseActivePress(action == MotionEvent.ACTION_CANCEL);
        }
    }

    /** Must be called after {@code ActionBar.dispatchTouchEvent} determines whether {@code ACTION_DOWN} was accepted. */
    public void onTouchDispatchResult(boolean handled) {
        if (pendingDownConfirm) {
            pendingDownConfirm = false;
            if (!handled && pressedSlot >= 0) {
                releaseActivePress(true);
            }
        }
    }

    private void releaseActivePress(boolean immediate) {
        activePointerId = MotionEvent.INVALID_POINTER_ID;
        pendingDownConfirm = false;
        if (pressedSlot >= 0) {
            if (immediate) {
                press.releaseImmediate(pressedSlot);
            } else {
                press.setPressed(pressedSlot, false);
            }
            pressedSlot = -1;
            ensureFrameIfNeeded();
        }
    }

    private int hitTestSlot(float x, float y) {
        if (host.isActionModeShowing()) {
            for (int i = 0; i < amPressCount; i++) {
                if (containsRect(amPressRects[i], x, y, 0)) {
                    return HeaderGlassMorphLogic.NORMAL_SLOTS + i;
                }
            }
            if (host.isBackPillHittable() && containsRect(host.getBackRestRect(), x, y, 0)) {
                return HeaderGlassMorphLogic.SLOT_BACK;
            }
            return -1;
        }
        if (host.isBackPillHittable() && containsRect(host.getBackRestRect(), x, y, 0)) {
            return HeaderGlassMorphLogic.SLOT_BACK;
        }
        if (host.isMenuPillHittable() && containsRect(host.getMenuRestRect(), x, y, 0)) {
            return HeaderGlassMorphLogic.SLOT_MENU;
        }
        if (host.isTitlePillHittable() && containsRect(host.getTitleRestRect(), x, y, 0)) {
            return HeaderGlassMorphLogic.SLOT_TITLE;
        }
        return -1;
    }

    private boolean isPointInSlot(int slot, float x, float y, int slop) {
        if (slot == HeaderGlassMorphLogic.SLOT_BACK) {
            return host.isBackPillHittable() && containsRect(host.getBackRestRect(), x, y, slop);
        }
        if (slot == HeaderGlassMorphLogic.SLOT_TITLE) {
            return host.isTitlePillHittable() && containsRect(host.getTitleRestRect(), x, y, slop);
        }
        if (slot == HeaderGlassMorphLogic.SLOT_MENU) {
            return host.isMenuPillHittable() && containsRect(host.getMenuRestRect(), x, y, slop);
        }
        final int amIdx = slot - HeaderGlassMorphLogic.NORMAL_SLOTS;
        return amIdx >= 0 && amIdx < amPressCount && containsRect(amPressRects[amIdx], x, y, slop);
    }

    private static boolean containsRect(Rect r, float x, float y, int slop) {
        return !r.isEmpty()
                && x >= r.left - slop && x <= r.right + slop
                && y >= r.top - slop && y <= r.bottom + slop;
    }

    // -------------------------------------------------------------------------
    // Action Mode Lifecycle Hooks (C3)
    // -------------------------------------------------------------------------

    /**
     * Called from {@code ActionBar.showActionMode(animated, ...)}.
     * Synchronously restores visibility/clickability of {@code actionMode}, restores revoked children on mid-close
     * reversal BEFORE same-frame callbacks run, and arms {@code pendingFanOpen} only when opening from closed.
     */
    public void onActionModeShow(boolean animated) {
        if (!isActionModeMorphActive()) {
            return;
        }
        final ViewGroup amView = host.getActionModeContainer();
        if (amView == null) {
            return;
        }
        press.releaseAll(true);
        amView.setVisibility(View.VISIBLE);
        amView.setAlpha(1f);
        amView.setClickable(true);

        final boolean reversingMidClose = am.fanActive && am.fanState[0] > 0f;
        if (reversingMidClose) {
            restoreRevokedChildren();
        }

        final Rect menuRect = host.getMenuRestRect();
        final int pad = AndroidUtilities.dp(6);
        final boolean hasMenu = !menuRect.isEmpty() && host.hasActionModeRightAnchor();
        final float ml = hasMenu ? menuRect.left + pad : 0f;
        final float mt = hasMenu ? menuRect.top + pad : 0f;
        final float mr = hasMenu ? menuRect.right - pad : 0f;
        final float mb = hasMenu ? menuRect.bottom - pad : 0f;
        final boolean hostReady = host.getHostView().getWidth() > 0 && host.getHostView().isAttachedToWindow();

        am.requestOpen(animated, hostReady, hasMenu, ml, mt, mr, mb);
        applyNormalHeaderFade(am.factor());
        host.onActionModeMorphFactorChanged(am.factor());

        if (!animated || !hostReady) {
            applyNormalHeaderHiddenForOpen();
            host.onActionModeMorphFinishedOpen();
            clearAllIconBlurs();
            clearMergeDrawables();
        } else {
            ensureFrame();
        }
        invalidateActionModeContainer();
        host.getHostView().invalidate();
    }

    /**
     * Called from {@code ActionBar.hideActionMode()}.
     * Synchronously disables {@code actionMode} clickability and saves+revokes visible children's
     * {@code (enabled, clickable)} guarded by {@code !inputRevoked}, restores normal header views {@code VISIBLE}
     * with smooth starting alpha (no 1-frame flash after {@code showActionMode(false)}), and drives outside-in close.
     */
    public void onActionModeHide(boolean animated) {
        if (!actionModeMorphEnabled) {
            return;
        }
        final ViewGroup amView = host.getActionModeContainer();
        press.releaseAll(true);
        if (amView != null) {
            amView.setClickable(false);
            revokeActionModeChildrenInput(amView);
        }
        restoreNormalViewsVisibleForClose();

        if (!animated || !isActionModeMorphActive() || !host.getHostView().isAttachedToWindow()) {
            finishCloseNow();
            return;
        }
        final boolean started = am.requestClose(true);
        clearAllIconBlurs();
        if (!started) {
            finishCloseNow();
        } else {
            ensureFrame();
            invalidateActionModeContainer();
            host.getHostView().invalidate();
        }
    }

    /** Called when {@code ActionBarMenuItem.setVisibility} changes on a child of {@code actionMode}. */
    public void onActionModeItemVisibilityChanged(@NonNull View item, int oldVis, int newVis) {
        if (!isActionModeMorphActive() || am.pendingFanOpen || !host.isActionModeShowing()) {
            return;
        }
        if (oldVis == newVis) {
            return;
        }
        // Visibility diffs are committed strictly post-layout (onActionModeLayout / prepareActionModeDraw),
        // so same-frame GONE -> VISIBLE toggles never trigger spurious spawns, bloats, or recoils.
        invalidateActionModeContainer();
        host.getHostView().invalidate();
    }

    /**
     * Called synchronously from {@code ActionBarMenu.onLayout} when Action Mode lays out updated children.
     * Commits the final post-layout visible set and applies compensating {@code translationX} BEFORE draw starts,
     * eliminating 1-frame teleports on displaced surviving neighbors (e.g. {@code selectBetween} when {@code copy} appears).
     */
    public void onActionModeLayout(float offsetX, int pillSize, float rowCy) {
        if (!isActionModeMorphActive() || !am.actionModeOpen || am.fanActive || am.pendingFanOpen
                || host.isMenuOverlayActive()) {
            return;
        }
        final ViewGroup amView = host.getActionModeContainer();
        if (amView == null || amView.getWidth() <= 0) {
            return;
        }
        final int nRight = collectRightItems(amView, offsetX, pillSize / 2, rowCy);
        final boolean topologyChanged = am.syncRightItems(
                syncKeys, syncRestCx, syncRestCy, syncRestHalf, nRight, true, preset.matchScale);
        for (int i = 0; i < nRight; i++) {
            syncKeys[i] = null;
        }
        if (topologyChanged) {
            releaseActionModePressSlots();
            if (am.isAnimating()) {
                am.step(0f, preset.smoothness * AndroidUtilities.density, preset, stepResult);
                applyActionModeSlotTranslations();
                syncReplacedIconBlurs();
                ensureFrame();
                invalidateActionModeContainer();
                host.getHostView().invalidate();
            }
        }
    }

    private void releaseActionModePressSlots() {
        for (int i = 0; i < HeaderGlassMorphLogic.MAX_AM_PRESS; i++) {
            press.releaseImmediate(HeaderGlassMorphLogic.NORMAL_SLOTS + i);
        }
        if (pressedSlot >= HeaderGlassMorphLogic.NORMAL_SLOTS) {
            pressedSlot = -1;
            activePointerId = MotionEvent.INVALID_POINTER_ID;
            pendingDownConfirm = false;
        }
    }

    public void onActionModeRecreated() {
        settleActionModeOnly();
    }

    public void onMenuCleared(boolean isActionMode) {
        if (isActionMode) {
            settleActionModeOnly();
        }
    }

    /** Called synchronously inside {@code ActionBar.setMenuOverlay(overlay, item)} before overlay reads start rect. */
    public void onOverlayOpened() {
        settle();
    }

    /** Called synchronously inside {@code ActionBar.setMenuOverlay(null, null)} when submenu overlay finishes closing. */
    public void onOverlayClosed() {
        cancelFrame();
        press.reset();
        normalRecoil.reset();
        clearActionModeSlotTranslations();
        clearAllIconBlurs();
        clearMergeDrawables();
        if (host.isActionModeShowing()) {
            restoreRevokedChildren();
            am.snapOpen();
            am.needsSnapSync = true;
            applyNormalHeaderHiddenForOpen();
            final ViewGroup amView = host.getActionModeContainer();
            if (amView != null) {
                amView.setVisibility(View.VISIBLE);
                amView.setAlpha(1f);
                amView.setClickable(true);
            }
        }
        invalidateActionModeContainer();
        host.getHostView().invalidate();
    }

    // -------------------------------------------------------------------------
    // Per-Frame Action Mode Layout Sync & Level B Merge Packing / Drawing
    // -------------------------------------------------------------------------

    /**
     * Synchronizes Action Mode right-cluster items and left-cluster counter/close geometry before drawing pills.
     * Must be called from {@code ActionBar.dispatchDraw} while Action Mode is visible/morphing.
     *
     * @return true if {@link #drawMergedLeft(Canvas)} / {@link #drawMergedRight(Canvas)} should handle merged glass.
     */
    public void prepareActionModeDraw(float offsetX, int p, int s, int t, int b,
                                      boolean hasBack, int backCx,
                                      @Nullable View counterView, boolean counterFits, int counterL, int counterR,
                                      @Nullable View extraCloseView, int extraCloseCx) {
        mergeLeftActive = false;
        mergeRightActive = false;
        if (!isActionModeMorphActive()) {
            clearMergeDrawables();
            return;
        }
        final ViewGroup amView = host.getActionModeContainer();
        if (amView == null || (!am.actionModeOpen && !am.fanActive && !am.pendingFanOpen)) {
            clearMergeDrawables();
            return;
        }

        // 1. Collect all currently VISIBLE ActionBarMenuItem children strictly (skips trailing spacer views).
        // If a newly-VISIBLE menu item is still awaiting its first layout pass (width <= 0 && layoutRequested),
        // defer syncRightItems for this single pre-layout frame so onActionModeLayout commits the full set atomically.
        final int shapeHalfMax = s / 2;
        final float rowCy = (t + b) * 0.5f;
        final boolean preLayoutPending = hasUnmeasuredVisibleMenuItem(amView);
        if (preLayoutPending) {
            ensureFrame();
        } else if (amView.getWidth() > 0 || !am.pendingFanOpen) {
            final int nRight = collectRightItems(amView, offsetX, shapeHalfMax, rowCy);
            final boolean wasPending = am.pendingFanOpen;
            final boolean allowDynamicSwaps = am.actionModeOpen && !am.fanActive && !am.pendingFanOpen && !host.isMenuOverlayActive();
            final boolean topologyChanged = am.syncRightItems(
                    syncKeys, syncRestCx, syncRestCy, syncRestHalf, nRight, allowDynamicSwaps, preset.matchScale);
            if (topologyChanged && !wasPending && allowDynamicSwaps) {
                releaseActionModePressSlots();
            }
            if ((wasPending && !am.pendingFanOpen) || (topologyChanged && (am.fanActive || am.isAnimating()))) {
                // Re-project slot geometry synchronously onto this very frame (zero 1-frame flash at rest).
                am.step(0f, preset.smoothness * AndroidUtilities.density, preset, stepResult);
            }
            if (am.isAnimating()) {
                ensureFrame();
            }
            // Clear references from scratch array
            for (int i = 0; i < nRight; i++) {
                syncKeys[i] = null;
            }
        }

        // Write pure horizontal delta translation onto live ActionBarMenuItems (ActionBarMenuItem adds transitionOffset)
        applyActionModeSlotTranslations();

        // 2. Pack Right cluster for Level B merge (<= 6 shapes)
        final float density = AndroidUtilities.density;
        final float smoothPx = preset.smoothness * density;
        final float thicknessDp = LiquidGlassTuning.thicknessDp();
        if (bridgeAvailable() && !host.isMenuOverlayActive()) {
            mergeRightActive = am.packRightCluster(smoothPx, density, thicknessDp, HeaderGlassMorphLogic.ROLE_HEADER);
        } else {
            am.mergeRightLatched = false;
            mergeRightActive = false;
        }
        if (!mergeRightActive) {
            clearMergeDrawable(mergeGlassRight);
        }

        // 3. Prepare Left cluster (back / close / counter)
        leftCounterView = counterFits ? counterView : null;
        leftCloseView = extraCloseView;
        final float fanT = am.factor();
        final boolean closing = am.isClosing();
        final float leftT = (!closing && !am.hasNormalMenuAnchor)
                ? HeaderGlassMorphLogic.absentAnchorPhase(fanT, false) : fanT;
        final float leftPi = HeaderGlassMorphLogic.leftCompanionProgress(leftT, closing);
        leftCloseIsAnchor = !hasBack && extraCloseView != null;

        boolean hasLeftAnchor = false;
        if (hasBack) {
            hasLeftAnchor = true;
            final float backPress = press.level(HeaderGlassMorphLogic.SLOT_BACK);
            final float backRecoil = normalRecoil.offset(HeaderGlassMorphLogic.SLOT_BACK);
            final float anchorHalf = shapeHalfMax + AndroidUtilities.dp(2.4f) * backPress + shapeHalfMax * backRecoil;
            HeaderGlassMorphLogic.ActionModeEngine.writeCircleRect(leftAnchorRect, backCx, rowCy, Math.max(1f, anchorHalf));
            leftCloseAlpha = extraCloseView != null ? GlassMorphMath.contentAlpha(leftPi, !closing, false) : 1f;
            leftCloseScale = extraCloseView != null ? HeaderGlassMorphLogic.dropRadiusScale(leftPi, preset.matchScale) : 1f;
        } else if (leftCloseIsAnchor) {
            hasLeftAnchor = true;
            final float closePhase = am.hasNormalMenuAnchor ? fanT : HeaderGlassMorphLogic.absentAnchorPhase(fanT, closing);
            final float sc = am.fanActive ? HeaderGlassMorphLogic.absentAnchorScale(closePhase) : 1f;
            HeaderGlassMorphLogic.ActionModeEngine.writeCircleRect(leftAnchorRect, extraCloseCx, rowCy, shapeHalfMax * sc);
            leftCloseAlpha = am.fanActive ? closePhase : 1f;
            leftCloseScale = sc;
        } else {
            leftCloseAlpha = 1f;
            leftCloseScale = 1f;
        }

        final boolean hasCounter = counterFits && counterView != null && counterR > counterL;
        if (hasCounter) {
            counterRestRect[0] = counterL;
            counterRestRect[1] = t + p;
            counterRestRect[2] = counterR;
            counterRestRect[3] = b - p;
            leftCounterAlpha = am.pendingFanOpen ? 0f
                    : (am.fanActive ? GlassMorphMath.contentAlpha(leftPi, !closing, false) : 1f);
            leftCounterScale = am.fanActive ? HeaderGlassMorphLogic.dropRadiusScale(leftPi, preset.matchScale) : 1f;
        } else {
            leftCounterAlpha = 1f;
            leftCounterScale = 1f;
        }

        final boolean hasExtraClose = hasBack && extraCloseView != null;
        if (hasExtraClose) {
            HeaderGlassMorphLogic.ActionModeEngine.writeCircleRect(extraCloseRestRect, extraCloseCx, rowCy, shapeHalfMax);
        }

        if (bridgeAvailable() && !host.isMenuOverlayActive() && hasLeftAnchor && (hasCounter || hasExtraClose)) {
            mergeLeftActive = am.packLeftCluster(
                    leftAnchorRect, true,
                    counterRestRect, hasCounter,
                    extraCloseRestRect, hasExtraClose,
                    smoothPx, density, thicknessDp, HeaderGlassMorphLogic.ROLE_HEADER,
                    preset.matchScale, counterCurRect, extraCloseCurRect);
        } else {
            am.mergeLeftLatched = false;
            am.leftCompanionsSubmerged = false;
            mergeLeftActive = false;
            if (hasCounter) {
                System.arraycopy(counterRestRect, 0, counterCurRect, 0, 4);
            }
            if (hasExtraClose) {
                System.arraycopy(extraCloseRestRect, 0, extraCloseCurRect, 0, 4);
            }
        }
        // Keep GlassEngine capture bounds steady across the ActionBar pill strip while merging
        // so DownscaleScrollableNoiseSuppressor never thrashes or leaves Frame-0 uncaptured strips.
        final int hostW = host.getHostView().getWidth();
        if (hostW > 0 && b > t) {
            if (mergeLeftActive && mergeGlassLeft != null) {
                mergeGlassLeft.setReservedBounds(0, t, hostW, b);
            }
            if (mergeRightActive && mergeGlassRight != null) {
                mergeGlassRight.setReservedBounds(0, t, hostW, b);
            }
        }
        if (!mergeLeftActive) {
            clearMergeDrawable(mergeGlassLeft);
        }
        if (am.leftCompanionsSubmerged) {
            leftCounterAlpha = 0f;
            leftCounterPillAlpha = 0f;
            if (!leftCloseIsAnchor) {
                leftCloseAlpha = 0f;
            }
        } else {
            final boolean leftMaterialize = !bridgeAvailable() || !hasLeftAnchor;
            leftCounterPillAlpha = am.fanActive ? GlassMorphMath.glassAlpha(leftPi, !closing, leftMaterialize) : 1f;
            if (am.fanActive && hasCounter && hasLeftAnchor
                    && counterCurRect[2] > counterCurRect[0]
                    && leftAnchorRect[2] > leftAnchorRect[0]) {
                final float cCx = (counterCurRect[0] + counterCurRect[2]) * 0.5f;
                final float cCy = (counterCurRect[1] + counterCurRect[3]) * 0.5f;
                final float aCx = (leftAnchorRect[0] + leftAnchorRect[2]) * 0.5f;
                final float aCy = (leftAnchorRect[1] + leftAnchorRect[3]) * 0.5f;
                final float dist = (float) Math.hypot(cCx - aCx, cCy - aCy);
                final float cRestH = Math.max(1f, counterRestRect[3] - counterRestRect[1]);
                leftCounterAlpha *= GlassMorphMath.fanAnchorClearance(dist, cRestH);
                if (!closing) {
                    final float cGap = GlassMorphMath.edgeGap(leftAnchorRect, counterCurRect);
                    final float daylight = cGap <= 0f ? 0f
                            : GlassMorphMath.smoothstep(0f, Math.max(2f, cRestH * 0.10f), cGap);
                    leftCounterAlpha *= daylight;
                }
            }
        }
    }

    /** True if {@code child} is packed inside {@code mergeGlassRight} or suppressed as an overlapping >6 overflow pill. */
    public boolean isRightActionModePillSuppressed(@NonNull View child) {
        if (!isActionModeMorphActive()) {
            return false;
        }
        if (am.pendingFanOpen) {
            return true;
        }
        final int idx = am.findSlot(child);
        if (idx < 0) {
            return false;
        }
        return am.shouldSuppressOverflowSlot(am.slots[idx]);
    }

    /** Returns live animated pill rect (left, top, right, bottom) for a resting/Level-A right Action Mode item, if tracked. */
    public boolean getLiveRightPillRect(@NonNull View child, @NonNull float[] outRect4) {
        if (!isActionModeMorphActive()) {
            return false;
        }
        final int idx = am.findSlot(child);
        if (idx < 0 || am.slots[idx].ghost) {
            return false;
        }
        System.arraycopy(am.slots[idx].rect, 0, outRect4, 0, 4);
        return true;
    }

    /** Returns Level-A standalone pill alpha {@code [0..1]} for a right Action Mode item (strictly {@code 1f} at idle). */
    public float getRightActionModePillAlpha(@NonNull View child) {
        if (!isActionModeMorphActive()) {
            return 1f;
        }
        if (am.pendingFanOpen) {
            return 0f;
        }
        if (!am.fanActive && !am.isAnimating()) {
            return 1f;
        }
        final int idx = am.findSlot(child);
        if (idx < 0 || am.slots[idx].ghost) {
            return 1f;
        }
        final HeaderGlassMorphLogic.AmSlot s = am.slots[idx];
        if (!am.fanActive && s.replacedSwap) {
            return 1f;
        }
        final boolean materialize = am.fanActive ? (!am.hasNormalMenuAnchor || !mergeRightActive) : s.inPlace;
        return s.p[0] >= 0.996f ? 1f
                : GlassMorphMath.glassAlpha(s.p[0], !am.isClosing(), materialize);
    }

    /** Draws {@code mergeGlassLeft} if active this frame. */
    public void drawMergedLeft(@NonNull Canvas canvas) {
        if (!mergeLeftActive || am.packLeftCount <= 1) {
            return;
        }
        final BlurredBackgroundDrawable d = ensureMergeDrawable(true);
        if (d == null) {
            return;
        }
        final float leftAnchorAlpha = am.hasNormalMenuAnchor
                ? am.factor() : HeaderGlassMorphLogic.absentAnchorPhase(am.factor(), am.isClosing());
        final int alpha = (leftCloseIsAnchor && am.fanActive) ? Math.round(255f * leftAnchorAlpha) : 255;
        if (alpha <= 0) {
            clearMergeDrawable(d);
            return;
        }
        final BlurredBackgroundDrawable sibling = host.getRestingBackDrawable();
        if (sibling != null) {
            d.setSourceOffset(sibling.getSourceOffsetX(), sibling.getSourceOffsetY());
        }
        d.setShadowAlpha(host.getPillShadowAlpha());
        d.setElasticPressProgress(leftCloseIsAnchor
                ? 0f : HeaderGlassMorphLogic.elasticPressProgress(press.level(HeaderGlassMorphLogic.SLOT_BACK)));
        d.setAlpha(alpha);
        d.setMergeOptics(null, 0f);
        d.setMergeShapeSmoothness(am.packLeftK, am.packLeftCount);
        d.setMergeShapeMetrics(am.packLeftScale, am.packLeftBevel, am.packLeftCount);
        d.setMergeShapes(am.packLeftShapes, am.packLeftCount, am.packLeftMaxK, 0, HeaderGlassMorphLogic.MERGE_STRIDE_EXT);
        d.draw(canvas);
    }

    /** Draws {@code mergeGlassRight} if active this frame. */
    public void drawMergedRight(@NonNull Canvas canvas) {
        if (!mergeRightActive || am.packRightCount <= 1) {
            return;
        }
        final BlurredBackgroundDrawable d = ensureMergeDrawable(false);
        if (d == null) {
            return;
        }
        final int alpha = (!am.hasNormalMenuAnchor && am.fanActive) ? Math.round(255f * am.factor()) : 255;
        if (alpha <= 0) {
            clearMergeDrawable(d);
            return;
        }
        final BlurredBackgroundDrawable menuSibling = host.getRestingMenuDrawable();
        final BlurredBackgroundDrawable sibling = (menuSibling != null && !menuSibling.getBounds().isEmpty())
                ? menuSibling : host.getRestingBackDrawable();
        if (sibling != null) {
            d.setSourceOffset(sibling.getSourceOffsetX(), sibling.getSourceOffsetY());
        }
        d.setShadowAlpha(host.getPillShadowAlpha());
        d.setElasticPressProgress(0f);
        d.setAlpha(alpha);
        d.setMergeOptics(null, 0f);
        d.setMergeShapeSmoothness(am.packRightK, am.packRightCount);
        d.setMergeShapeMetrics(am.packRightScale, am.packRightBevel, am.packRightCount);
        d.setMergeShapes(am.packRightShapes, am.packRightCount, am.packRightMaxK, 0, HeaderGlassMorphLogic.MERGE_STRIDE_EXT);
        d.draw(canvas);
    }

    /** True while normal {@code glassDrawableMenu} should skip its own {@code .draw(canvas)} (drawn inside mergeRight). */
    public boolean suppressesNormalMenuDraw() {
        return mergeRightActive && am.hasNormalMenuAnchor && am.fanActive;
    }

    /**
     * True while normal {@code glassDrawableBack} should skip its own {@code .draw(canvas)}.
     * Mutually exclusive with {@code ActionBar.drawActionModeGlassPills} ({@code alphaInt > 0}), so {@code ←}/{@code ×}
     * draws strictly once at full {@code 255} alpha on every frame {@code t in [0..1]}.
     */
    public boolean suppressesNormalBackDraw() {
        return !leftCloseIsAnchor && am.fanActive && (mergeLeftActive || Math.round(255f * am.factor()) > 0);
    }

    /** True while standalone Action Mode back pill should be skipped (drawn inside {@code mergeGlassLeft}). */
    public boolean isLeftBackSuppressed() {
        return mergeLeftActive && !leftCloseIsAnchor;
    }

    /** True while standalone Action Mode close pill for {@code view} is drawn inside {@code mergeGlassLeft} or submerged. */
    public boolean isLeftCloseSuppressed(@Nullable View view) {
        return (mergeLeftActive || (am.leftCompanionsSubmerged && !leftCloseIsAnchor) || am.pendingFanOpen)
                && view != null && view == leftCloseView;
    }

    /** True while standalone Action Mode counter pill for {@code view} is drawn inside {@code mergeGlassLeft} or submerged. */
    public boolean isLeftCounterSuppressed(@Nullable View view) {
        return (mergeLeftActive || am.leftCompanionsSubmerged || am.pendingFanOpen) && view != null && view == leftCounterView;
    }

    /** Live uniform scale of an absent-back left close anchor during Level-A materialize fallback. */
    public float getLeftCloseScale() {
        return leftCloseScale;
    }

    // -------------------------------------------------------------------------
    // ActionBarMenu.drawChild Canvas-Only Transform Queries (Zero View.alpha writes!)
    // -------------------------------------------------------------------------

    /**
     * Returns canvas morph alpha multiplier {@code [0..1]} for an Action Mode child.
     * Fast-path: {@code >= 0.996f} avoids {@code saveLayerAlpha}; {@code <= 0.004f} skips drawing.
     */
    public float getActionModeChildDrawAlpha(@NonNull View child) {
        if (!isActionModeMorphActive()) {
            return 1f;
        }
        if (am.pendingFanOpen) {
            return 0f;
        }
        if (!am.fanActive && !am.isAnimating()) {
            return 1f;
        }
        if (child == leftCounterView) {
            return am.fanActive ? leftCounterAlpha : 1f;
        }
        if (child == leftCloseView) {
            return am.fanActive ? leftCloseAlpha : 1f;
        }
        final int idx = am.findSlot(child);
        if (idx >= 0) {
            return am.slots[idx].drawAlpha;
        }
        return am.fanActive
                ? (am.hasNormalMenuAnchor ? am.factor() : HeaderGlassMorphLogic.absentAnchorPhase(am.factor(), am.isClosing()))
                : 1f;
    }

    /**
     * Draws departing icons strictly on Canvas (zero {@code View.alpha} writes, zero allocations) before
     * {@code ActionBarMenu} draws live children:
     * (1) absorbing {@code ghost} drops whose Android View is already {@code GONE}, fading continuously {@code 1 -> 0},
     * (2) outgoing {@code replacedSwap} icons crossfading out inside the same circular glass pill (zero empty circle).
     */
    public void drawActionModeTransientIcons(@NonNull Canvas canvas, float menuOffsetX, float menuOffsetY) {
        if (!isActionModeMorphActive() || am.pendingFanOpen || (!am.isAnimating() && !am.fanActive)
                || host.isMenuOverlayActive()) {
            return;
        }
        for (int i = 0; i < HeaderGlassMorphLogic.MAX_AM_SLOTS; i++) {
            final HeaderGlassMorphLogic.AmSlot s = am.slots[i];
            if (!s.active) {
                continue;
            }
            if (s.ghost && mergeRightActive && s.packedInMerge
                    && s.drawAlpha > 0.004f && s.key instanceof ActionBarMenuItem) {
                drawDepartingItemIcon(canvas, i, (ActionBarMenuItem) s.key,
                        s.cx[0] - menuOffsetX, s.cy[0] - menuOffsetY, s.drawAlpha, s.drawScale, 0f);
            } else if (!s.ghost && s.replacedSwap && s.replacedOutAlpha > 0.004f
                    && s.replacedFromKey instanceof ActionBarMenuItem) {
                final float outScale = HeaderGlassMorphLogic.replacedOutgoingIconScale(s.p[0]) * (1f + s.recoil[0]);
                final float outBlurPx = s.replacedOutBlurDp * AndroidUtilities.density;
                drawDepartingItemIcon(canvas, i, (ActionBarMenuItem) s.replacedFromKey,
                        s.cx[0] - menuOffsetX, s.cy[0] - menuOffsetY, s.replacedOutAlpha, outScale, outBlurPx);
            }
        }
    }

    private void drawDepartingItemIcon(@NonNull Canvas canvas, int slotIndex, @NonNull ActionBarMenuItem item,
                                       float cx, float cy, float slotAlpha, float scale, float blurPx) {
        if (item.getVisibility() == View.VISIBLE) {
            return;
        }
        final View iconView = item.getIconView();
        if (iconView == null || iconView.getVisibility() != View.VISIBLE) {
            return;
        }
        final int w = iconView.getWidth();
        final int h = iconView.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        final float effAlpha = slotAlpha * item.getAlpha() * iconView.getAlpha();
        if (effAlpha <= 0.004f) {
            return;
        }
        if (blurPx >= ICON_BLUR_EPSILON && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && canvas.isHardwareAccelerated() && slotIndex >= 0 && slotIndex < transientBlurHosts.length) {
            TransientIconBlurHost blurHost = (TransientIconBlurHost) transientBlurHosts[slotIndex];
            if (blurHost == null) {
                blurHost = new TransientIconBlurHost();
                transientBlurHosts[slotIndex] = blurHost;
            }
            blurHost.draw(canvas, iconView, cx, cy, w, h, effAlpha, scale, blurPx);
            return;
        }
        final float left = cx - w * 0.5f;
        final float top = cy - h * 0.5f;
        final int save;
        if (effAlpha >= 0.996f) {
            save = canvas.save();
        } else {
            final float pad = AndroidUtilities.dp(4) + Math.max(0f, (scale - 1f) * Math.max(w, h));
            save = canvas.saveLayerAlpha(left - pad, top - pad, left + w + pad, top + h + pad,
                    Math.round(255f * effAlpha));
        }
        if (Math.abs(scale - 1f) > 0.0005f) {
            canvas.scale(scale, scale, cx, cy);
        }
        canvas.translate(left, top);
        iconView.draw(canvas);
        canvas.restoreToCount(save);
    }

    /**
     * Returns combined canvas scale (morph scale * tactile press scale) for an Action Mode child.
     * Strictly uniform ({@code w == h}, zero aspect distortion).
     */
    public float getActionModeChildDrawScale(@NonNull View child) {
        if (!isActive()) {
            return 1f;
        }
        float morphScale = 1f;
        if (actionModeMorphEnabled) {
            if (child == leftCounterView) {
                morphScale = leftCounterScale;
            } else if (child == leftCloseView) {
                morphScale = leftCloseScale;
            } else {
                final int idx = am.findSlot(child);
                if (idx >= 0) {
                    final HeaderGlassMorphLogic.AmSlot s = am.slots[idx];
                    morphScale = s.drawScale * (1f + s.recoil[0]);
                }
            }
        }
        final float pressScale = getActionModePressScale(child, child.getWidth(), child.getHeight());
        return morphScale * pressScale;
    }

    /** Pure Canvas X translation (in px) so emerging counter/close content rides inside its left merge pill. */
    public float getActionModeChildTranslateX(@NonNull View child) {
        if (!isActionModeMorphActive() || !mergeLeftActive) {
            return 0f;
        }
        if (child == leftCounterView
                && counterCurRect[2] > counterCurRect[0]
                && counterRestRect[2] > counterRestRect[0]) {
            return ((counterCurRect[0] + counterCurRect[2]) - (counterRestRect[0] + counterRestRect[2])) * 0.5f;
        }
        if (child == leftCloseView && !leftCloseIsAnchor
                && extraCloseCurRect[2] > extraCloseCurRect[0]
                && extraCloseRestRect[2] > extraCloseRestRect[0]) {
            return ((extraCloseCurRect[0] + extraCloseCurRect[2]) - (extraCloseRestRect[0] + extraCloseRestRect[2])) * 0.5f;
        }
        return 0f;
    }

    /** Returns canvas X pivot in {@code ActionBarMenu}-local resting coordinates for scaling {@code child}. */
    public float getActionModeChildPivotX(@NonNull View child, float menuOffsetX) {
        if (child == leftCounterView && counterRestRect[2] > counterRestRect[0]) {
            return (counterRestRect[0] + counterRestRect[2]) * 0.5f - menuOffsetX;
        }
        if (child == leftCloseView && !leftCloseIsAnchor && extraCloseRestRect[2] > extraCloseRestRect[0]) {
            return (extraCloseRestRect[0] + extraCloseRestRect[2]) * 0.5f - menuOffsetX;
        }
        return child.getX() + child.getWidth() * 0.5f;
    }

    /** Returns canvas Y pivot in {@code ActionBarMenu}-local coordinates for scaling {@code child}. */
    public float getActionModeChildPivotY(@NonNull View child) {
        return child.getY() + child.getHeight() * 0.5f;
    }

    /** Returns tight translated pill bounds in {@code ActionBarMenu} coords for {@code saveLayerAlpha} on weight=1 counters. */
    public boolean getActionModeChildLayerBounds(@NonNull View child, float menuOffsetX, @NonNull float[] outLtrb) {
        if (child == leftCounterView && counterCurRect[2] > counterCurRect[0]) {
            final float pad = AndroidUtilities.dp(8);
            outLtrb[0] = counterCurRect[0] - menuOffsetX - pad;
            outLtrb[1] = Math.min(child.getY(), counterCurRect[1]) - pad;
            outLtrb[2] = counterCurRect[2] - menuOffsetX + pad;
            outLtrb[3] = Math.max(child.getY() + child.getHeight(), counterCurRect[3]) + pad;
            return true;
        }
        if (child == leftCloseView && !leftCloseIsAnchor && mergeLeftActive
                && extraCloseCurRect[2] > extraCloseCurRect[0]) {
            final float pad = AndroidUtilities.dp(8);
            outLtrb[0] = extraCloseCurRect[0] - menuOffsetX - pad;
            outLtrb[1] = Math.min(child.getY(), extraCloseCurRect[1]) - pad;
            outLtrb[2] = extraCloseCurRect[2] - menuOffsetX + pad;
            outLtrb[3] = Math.max(child.getY() + child.getHeight(), extraCloseCurRect[3]) + pad;
            return true;
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Lifecycle, Theme & Cleanup
    // -------------------------------------------------------------------------

    public void updateColors() {
        if (mergeGlassLeft != null) {
            mergeGlassLeft.updateColors();
            mergeGlassLeft.invalidateDisplayList();
        }
        if (mergeGlassRight != null) {
            mergeGlassRight.updateColors();
            mergeGlassRight.invalidateDisplayList();
        }
    }

    public void updateShadowAlpha(float alpha) {
        if (mergeGlassLeft != null) {
            mergeGlassLeft.setShadowAlpha(alpha);
        }
        if (mergeGlassRight != null) {
            mergeGlassRight.setShadowAlpha(alpha);
        }
    }

    public void onHostSizeChanged(int w, int h) {
        if (isAnimating()) {
            settle();
        }
    }

    /** Immediately settles all springs, cancels Choreographer, restores views, and clears merge drawables to idle. */
    public void settle() {
        cancelFrame();
        activePointerId = MotionEvent.INVALID_POINTER_ID;
        pressedSlot = -1;
        pendingDownConfirm = false;
        press.reset();
        normalRecoil.reset();
        settleActionModeOnly();
        invalidateActionModeContainer();
        host.getHostView().invalidate();
    }

    private void invalidateActionModeContainer() {
        final ViewGroup amView = host.getActionModeContainer();
        if (amView != null) {
            amView.invalidate();
        }
    }

    private void settleActionModeOnly() {
        final boolean wasClosingOrActive = am.fanActive || am.pendingFanOpen || am.isAnimating();
        final boolean shouldBeOpen = host.isActionModeShowing();
        clearActionModeSlotTranslations();
        if (shouldBeOpen) {
            restoreRevokedChildren();
            am.snapOpen();
            applyNormalHeaderHiddenForOpen();
            final ViewGroup amView = host.getActionModeContainer();
            if (amView != null) {
                amView.setVisibility(View.VISIBLE);
                amView.setAlpha(1f);
                amView.setClickable(true);
            }
            if (wasClosingOrActive) {
                host.onActionModeMorphFactorChanged(1f);
                host.onActionModeMorphFinishedOpen();
            }
        } else if (wasClosingOrActive || am.actionModeOpen || inputRevoked) {
            finishCloseNow();
        } else {
            am.snapClosed();
        }
        clearAllIconBlurs();
        clearMergeDrawables();
        invalidateActionModeContainer();
    }

    private void finishCloseNow() {
        clearActionModeSlotTranslations();
        clearAllIconBlurs();
        restoreRevokedChildren();
        am.snapClosed();
        clearMergeDrawables();
        restoreNormalHeaderFullyVisible();
        invalidateActionModeContainer();
        host.onActionModeMorphFactorChanged(0f);
        host.onActionModeMorphFinishedClose();
    }

    private boolean hasUnmeasuredVisibleMenuItem(@NonNull ViewGroup amView) {
        final boolean parentPending = amView.isLayoutRequested();
        for (int i = 0, n = amView.getChildCount(); i < n; i++) {
            final View child = amView.getChildAt(i);
            if (child == null || child.getVisibility() != View.VISIBLE || child.getWidth() > 0) {
                continue;
            }
            if (!"ActionBarMenuItem".equals(child.getClass().getSimpleName())) {
                continue;
            }
            final ViewGroup.LayoutParams lp = child.getLayoutParams();
            if ((lp == null || lp.width != 0) && (parentPending || child.isLayoutRequested())) {
                return true;
            }
        }
        return false;
    }

    private int collectRightItems(@NonNull ViewGroup amView, float offsetX, int shapeHalfMax, float rowCy) {
        int nRight = 0;
        for (int i = 0, n = amView.getChildCount(); i < n && nRight < syncKeys.length; i++) {
            final View child = amView.getChildAt(i);
            if (child == null || child.getVisibility() != View.VISIBLE || child.getWidth() <= 0) {
                continue;
            }
            if (!"ActionBarMenuItem".equals(child.getClass().getSimpleName())) {
                continue;
            }
            final float restCx = offsetX + (child.getLeft() + child.getRight()) * 0.5f;
            int half = Math.min(shapeHalfMax, Math.max(AndroidUtilities.dp(10), child.getWidth() / 2 - AndroidUtilities.dp(1)));
            if (child.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                final ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) child.getLayoutParams();
                half = Math.min(half, Math.max(AndroidUtilities.dp(10),
                        (child.getWidth() + lp.leftMargin + lp.rightMargin) / 2 - AndroidUtilities.dp(1)));
            }
            syncKeys[nRight] = child;
            syncRestCx[nRight] = restCx;
            syncRestCy[nRight] = rowCy;
            syncRestHalf[nRight] = half;
            nRight++;
        }
        return nRight;
    }

    private void applyActionModeSlotTranslations() {
        for (int i = 0; i < HeaderGlassMorphLogic.MAX_AM_SLOTS; i++) {
            final HeaderGlassMorphLogic.AmSlot slot = am.slots[i];
            if (!slot.active || slot.ghost || !(slot.key instanceof View)) {
                continue;
            }
            final View v = (View) slot.key;
            final float dx = (am.fanActive || !GlassMorphMath.atRest(slot.cx[0], slot.cx[1], slot.restCx, 300f))
                    ? (slot.cx[0] - slot.restCx) : 0f;
            if ((dx == 0f && v.getTranslationX() != 0f) || Math.abs(v.getTranslationX() - dx) > 0.05f) {
                v.setTranslationX(dx);
            }
        }
    }

    private void clearActionModeSlotTranslations() {
        for (int i = 0; i < HeaderGlassMorphLogic.MAX_AM_SLOTS; i++) {
            final HeaderGlassMorphLogic.AmSlot s = am.slots[i];
            if (s.active && !s.ghost && s.key instanceof View) {
                ((View) s.key).setTranslationX(0f);
            }
        }
        final ViewGroup amView = host.getActionModeContainer();
        if (amView != null) {
            for (int i = 0, n = amView.getChildCount(); i < n; i++) {
                final View child = amView.getChildAt(i);
                if (child != null && "ActionBarMenuItem".equals(child.getClass().getSimpleName())) {
                    child.setTranslationX(0f);
                }
            }
        }
    }

    private void revokeActionModeChildrenInput(@NonNull ViewGroup amView) {
        if (inputRevoked) {
            return;
        }
        revokedCount = 0;
        inputRevoked = true;
        for (int i = 0, n = amView.getChildCount(); i < n && revokedCount < revokedViews.length; i++) {
            final View child = amView.getChildAt(i);
            if (child == null) {
                continue;
            }
            if ("ActionBarMenuItem".equals(child.getClass().getSimpleName()) || child instanceof ImageView) {
                revokedViews[revokedCount] = child;
                revokedEnabled[revokedCount] = child.isEnabled();
                revokedClickable[revokedCount] = child.isClickable();
                revokedCount++;
                child.setEnabled(false);
                child.setClickable(false);
            }
        }
    }

    private void restoreRevokedChildren() {
        if (!inputRevoked) {
            return;
        }
        for (int i = 0; i < revokedCount; i++) {
            final View child = revokedViews[i];
            if (child != null) {
                child.setEnabled(revokedEnabled[i]);
                child.setClickable(revokedClickable[i]);
                revokedViews[i] = null;
            }
        }
        revokedCount = 0;
        inputRevoked = false;
    }

    private void applyNormalHeaderFade(float amFactor) {
        final float normalFade = HeaderGlassMorphLogic.normalHeaderFadeOut(amFactor, am.isClosing());
        final float menuAlpha = HeaderGlassMorphLogic.normalMenuContentAlpha(amFactor);
        final ViewGroup menu = host.getNormalMenuContainer();
        if (menu != null) {
            if (menuAlpha <= 0.004f) {
                menu.setAlpha(0f);
                if (menu.getVisibility() == View.VISIBLE) {
                    menu.setVisibility(View.INVISIBLE);
                }
            } else {
                if (menu.getVisibility() != View.VISIBLE) {
                    menu.setVisibility(View.VISIBLE);
                }
                menu.setAlpha(menuAlpha);
            }
        }
        if (!host.isSearchFieldShowing()) {
            final View title = host.getTitleView();
            if (title != null && title.getVisibility() != View.GONE) {
                title.setAlpha(normalFade);
            }
            final View sub = host.getSubtitleView();
            if (sub != null && sub.getVisibility() != View.GONE) {
                sub.setAlpha(normalFade);
            }
        }
    }

    private void applyNormalHeaderHiddenForOpen() {
        final ViewGroup menu = host.getNormalMenuContainer();
        if (menu != null) {
            menu.setAlpha(0f);
            menu.setVisibility(View.INVISIBLE);
        }
        if (!host.isSearchFieldShowing()) {
            final View title = host.getTitleView();
            if (title != null && title.getVisibility() == View.VISIBLE) {
                title.setAlpha(0f);
                title.setVisibility(View.INVISIBLE);
            }
            final View sub = host.getSubtitleView();
            if (sub != null && sub.getVisibility() == View.VISIBLE) {
                sub.setAlpha(0f);
                sub.setVisibility(View.INVISIBLE);
            }
        }
    }

    private void restoreNormalViewsVisibleForClose() {
        final float t = am.factor();
        final float menuAlpha = HeaderGlassMorphLogic.normalMenuContentAlpha(t);
        final ViewGroup menu = host.getNormalMenuContainer();
        if (menu != null) {
            menu.setAlpha(menuAlpha);
            if (menuAlpha > 0.004f) {
                menu.setVisibility(View.VISIBLE);
            }
        }
        if (!host.isSearchFieldShowing()) {
            final float normalFade = HeaderGlassMorphLogic.normalHeaderFadeOut(t, true);
            final View title = host.getTitleView();
            if (title != null && title.getVisibility() != View.GONE) {
                title.setAlpha(normalFade);
                title.setVisibility(View.VISIBLE);
            }
            final View sub = host.getSubtitleView();
            if (sub != null && sub.getVisibility() != View.GONE) {
                sub.setAlpha(normalFade);
                sub.setVisibility(View.VISIBLE);
            }
        }
    }

    private void restoreNormalHeaderFullyVisible() {
        final ViewGroup menu = host.getNormalMenuContainer();
        if (menu != null) {
            menu.setAlpha(1f);
            menu.setVisibility(View.VISIBLE);
        }
        if (!host.isSearchFieldShowing()) {
            final View title = host.getTitleView();
            if (title != null && title.getVisibility() != View.GONE) {
                title.setAlpha(1f);
                title.setVisibility(View.VISIBLE);
            }
            final View sub = host.getSubtitleView();
            if (sub != null && sub.getVisibility() != View.GONE) {
                sub.setAlpha(1f);
                sub.setVisibility(View.VISIBLE);
            }
        }
    }

    @Nullable
    private BlurredBackgroundDrawable ensureMergeDrawable(boolean left) {
        BlurredBackgroundDrawable d = left ? mergeGlassLeft : mergeGlassRight;
        if (d != null) {
            return d;
        }
        final BlurredBackgroundDrawableViewFactory factory = host.getGlassFactory();
        if (factory == null) {
            return null;
        }
        d = factory.create(host.getHostView())
                .setColorProvider(host.getGlassColorProvider())
                .setRadius(AndroidUtilities.dp(23))
                .setPadding(AndroidUtilities.dp(6))
                .setHeaderGlassLens(true);
        d.setLiquidGlassEffectAllowed();
        d.setClipToOutline(false);
        d.setElasticPressProgress(0f);
        d.setShadowAlpha(host.getPillShadowAlpha());
        d.updateColors();
        final int hostW = host.getHostView().getWidth();
        final int hostH = host.getHostView().getHeight();
        if (hostW > 0 && hostH > 0) {
            d.setReservedBounds(0, 0, hostW, hostH);
        }
        // Copy live sourceOffset from an actively-drawn sibling so Frame 0 on translated hosts never shifts!
        final BlurredBackgroundDrawable restingMenu = host.getRestingMenuDrawable();
        final BlurredBackgroundDrawable sibling = left
                ? host.getRestingBackDrawable()
                : ((restingMenu != null && !restingMenu.getBounds().isEmpty()) ? restingMenu : host.getRestingBackDrawable());
        if (sibling != null) {
            d.setSourceOffset(sibling.getSourceOffsetX(), sibling.getSourceOffsetY());
        }
        if (left) {
            mergeGlassLeft = d;
        } else {
            mergeGlassRight = d;
        }
        return d;
    }

    private void clearMergeDrawables() {
        mergeLeftActive = false;
        mergeRightActive = false;
        clearMergeDrawable(mergeGlassLeft);
        clearMergeDrawable(mergeGlassRight);
    }

    private static void clearMergeDrawable(@Nullable BlurredBackgroundDrawable d) {
        if (d != null) {
            d.clearMergeShapes();
            d.setBounds(0, 0, 0, 0);
            d.setAlpha(0);
        }
    }

    /**
     * Synchronizes API 31+ optical {@link RenderEffect} blur on live incoming {@code replacedSwap} icon views and
     * immediately clears {@code setRenderEffect(null)} once blur decays below {@link #ICON_BLUR_EPSILON} or ends.
     */
    private void syncReplacedIconBlurs() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return;
        }
        final boolean allow = isActionModeMorphActive() && !am.pendingFanOpen && !am.fanActive
                && !host.isMenuOverlayActive();
        if (!allow) {
            clearAllIconBlurs();
            return;
        }
        for (int i = 0; i < blurredCount; i++) {
            blurredSeen[i] = false;
        }
        final float density = AndroidUtilities.density;
        for (int i = 0; i < HeaderGlassMorphLogic.MAX_AM_SLOTS; i++) {
            final HeaderGlassMorphLogic.AmSlot s = am.slots[i];
            if (!s.active || s.ghost || !s.replacedSwap || s.drawBlurDp <= 0f
                    || !(s.key instanceof ActionBarMenuItem)) {
                continue;
            }
            final ActionBarMenuItem item = (ActionBarMenuItem) s.key;
            if (item.getVisibility() != View.VISIBLE) {
                continue;
            }
            final View iconView = item.getIconView();
            if (iconView == null) {
                continue;
            }
            final float radiusPx = s.drawBlurDp * density;
            if (radiusPx < ICON_BLUR_EPSILON) {
                continue;
            }
            int tracked = -1;
            for (int j = 0; j < blurredCount; j++) {
                if (blurredViews[j] == iconView) {
                    tracked = j;
                    break;
                }
            }
            if (tracked >= 0) {
                blurredSeen[tracked] = true;
                final float prev = blurredRadii[tracked];
                final float step = radiusPx < 2f ? 0.05f : 0.2f;
                if (Math.abs(prev - radiusPx) >= step) {
                    blurredRadii[tracked] = radiusPx;
                    iconView.setRenderEffect(RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.DECAL));
                }
            } else if (blurredCount < blurredViews.length) {
                final int idx = blurredCount++;
                blurredViews[idx] = iconView;
                blurredRadii[idx] = radiusPx;
                blurredSeen[idx] = true;
                iconView.setRenderEffect(RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.DECAL));
            }
        }
        int write = 0;
        for (int i = 0; i < blurredCount; i++) {
            if (blurredSeen[i]) {
                if (write != i) {
                    blurredViews[write] = blurredViews[i];
                    blurredRadii[write] = blurredRadii[i];
                    blurredViews[i] = null;
                    blurredRadii[i] = 0f;
                }
                write++;
            } else {
                if (blurredViews[i] != null) {
                    blurredViews[i].setRenderEffect(null);
                    blurredViews[i] = null;
                }
                blurredRadii[i] = 0f;
            }
        }
        blurredCount = write;
    }

    private void clearAllIconBlurs() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return;
        }
        for (int i = 0; i < blurredCount; i++) {
            if (blurredViews[i] != null) {
                blurredViews[i].setRenderEffect(null);
                blurredViews[i] = null;
            }
            blurredRadii[i] = 0f;
            blurredSeen[i] = false;
        }
        blurredCount = 0;
        for (int i = 0; i < transientBlurHosts.length; i++) {
            if (transientBlurHosts[i] != null) {
                ((TransientIconBlurHost) transientBlurHosts[i]).discard();
            }
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    private static final class TransientIconBlurHost {
        private final RenderNode node = new RenderNode("HeaderMorphIconBlur");
        private float lastBlur = -1f;

        TransientIconBlurHost() {
            node.setClipToBounds(false);
        }

        void draw(@NonNull Canvas canvas, @NonNull View iconView, float cx, float cy,
                  int w, int h, float alpha, float scale, float blurPx) {
            final int pad = (int) Math.ceil(blurPx * 2.5f) + AndroidUtilities.dp(4)
                    + Math.max(0, (int) Math.ceil((scale - 1f) * Math.max(w, h)));
            final int nodeW = Math.max(1, w + pad * 2);
            final int nodeH = Math.max(1, h + pad * 2);
            node.setPosition(0, 0, nodeW, nodeH);
            node.setAlpha(alpha);
            final float step = blurPx < 2f ? 0.05f : 0.2f;
            if (Math.abs(lastBlur - blurPx) >= step) {
                lastBlur = blurPx;
                node.setRenderEffect(RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.DECAL));
            }
            final Canvas c = node.beginRecording();
            if (Math.abs(scale - 1f) > 0.0005f) {
                c.scale(scale, scale, pad + w * 0.5f, pad + h * 0.5f);
            }
            c.translate(pad, pad);
            iconView.draw(c);
            node.endRecording();
            canvas.save();
            canvas.translate(cx - w * 0.5f - pad, cy - h * 0.5f - pad);
            canvas.drawRenderNode(node);
            canvas.restore();
        }

        void discard() {
            node.setRenderEffect(null);
            node.discardDisplayList();
            lastBlur = -1f;
        }
    }

    // -------------------------------------------------------------------------
    // Choreographer Frame Loop
    // -------------------------------------------------------------------------

    private void ensureFrame() {
        if (frameScheduled) {
            return;
        }
        if (!host.getHostView().isAttachedToWindow()) {
            settle();
            return;
        }
        frameScheduled = true;
        lastFrameNanos = 0L;
        Choreographer.getInstance().postFrameCallback(frameCallback);
    }

    private void ensureFrameIfNeeded() {
        if (isAnimating()) {
            ensureFrame();
        } else {
            cancelFrame();
        }
    }

    private void cancelFrame() {
        if (frameScheduled) {
            frameScheduled = false;
            Choreographer.getInstance().removeFrameCallback(frameCallback);
        }
        lastFrameNanos = 0L;
    }

    private void onFrame(long frameTimeNanos) {
        frameScheduled = false;
        if (!host.getHostView().isAttachedToWindow() || !isActive()) {
            settle();
            return;
        }
        final float frameDt = lastFrameNanos == 0L
                ? (1f / 60f)
                : ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f);
        lastFrameNanos = frameTimeNanos;

        final float rawDt = HeaderGlassMorphLogic.clampRawDt(frameDt);
        final float durScale = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ? ValueAnimator.getDurationScale() : 1f;
        final float morphDt = HeaderGlassMorphLogic.normalizeMorphDt(frameDt, durScale);

        boolean alive = press.step(rawDt);
        alive |= normalRecoil.step(morphDt);
        boolean dirtyActionMode = host.isActionModeShowing() && alive;

        if (actionModeMorphEnabled && (am.fanActive || am.pendingFanOpen || am.isAnimating())) {
            dirtyActionMode = true;
            final float prevFactor = am.factor();
            am.step(morphDt, preset.smoothness * AndroidUtilities.density, preset, stepResult);
            if (stepResult.kickNormalMenuCoalesce) {
                normalRecoil.kick(HeaderGlassMorphLogic.SLOT_MENU, GlassMorphMath.RECOIL_COALESCE_KICK);
                alive = true;
            }
            if (stepResult.kickNormalBackCoalesce) {
                normalRecoil.kick(HeaderGlassMorphLogic.SLOT_BACK, GlassMorphMath.RECOIL_COALESCE_KICK * 0.65f);
                alive = true;
            }
            final float curFactor = am.factor();
            if (stepResult.reachedClose) {
                finishCloseNow();
            } else {
                if (am.fanActive || stepResult.reachedOpen || Math.abs(curFactor - prevFactor) > 1e-4f) {
                    applyNormalHeaderFade(curFactor);
                    host.onActionModeMorphFactorChanged(curFactor);
                }
                if (stepResult.reachedOpen) {
                    clearActionModeSlotTranslations();
                    clearAllIconBlurs();
                    applyNormalHeaderHiddenForOpen();
                    host.onActionModeMorphFinishedOpen();
                } else {
                    syncReplacedIconBlurs();
                }
            }
            alive |= stepResult.alive;
        }

        if (dirtyActionMode) {
            // Re-record ActionBarMenu's hardware RenderNode so drawChild saveLayerAlpha / scale never freezes mid-morph!
            invalidateActionModeContainer();
        }
        host.getHostView().invalidate();
        if (alive) {
            frameScheduled = true;
            Choreographer.getInstance().postFrameCallback(frameCallback);
        } else {
            lastFrameNanos = 0L;
            if (!am.fanActive && !am.isAnimating()) {
                clearAllIconBlurs();
                clearMergeDrawables();
                invalidateActionModeContainer();
            }
        }
    }
}
