package app.exteraless.appearance.morph;

import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import app.exteraless.appearance.LiquidGlassTuning;

/**
 * Reusable single-pill tactile press spring driver ({@link GlassMorphMath#pressStep}, {@code 0.28s / 0.86},
 * unscaled {@code rawDt}, {@link GlassMorphMath#PRESS_MIN_TAP_LEVEL} tap latch) for standalone glass pills such as
 * {@code FragmentSearchField}. Unregisters its {@link Choreographer} callback automatically on settle, visibility
 * loss, or detach so resting overhead is zero.
 */
public final class GlassPressDriver {

    public interface Listener {
        void onPressLevelChanged(float level, float elasticProgress);
    }

    private final View host;
    private final Listener listener;
    private final HeaderGlassMorphLogic.PressState press = new HeaderGlassMorphLogic.PressState(1);
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private boolean frameScheduled;
    private long lastFrameNanos;

    private final Choreographer.FrameCallback frameCallback = this::onFrame;

    public GlassPressDriver(@NonNull View host, @NonNull Listener listener) {
        this.host = host;
        this.listener = listener;
    }

    public float getLevel() {
        return press.level(0);
    }

    public float getElasticProgress() {
        return HeaderGlassMorphLogic.elasticPressProgress(press.level(0));
    }

    public boolean isAnimating() {
        return press.isAnimating();
    }

    /**
     * Feeds a touch event from {@code host.dispatchTouchEvent} when glass press is eligible.
     * Always pair an {@code ACTION_DOWN} with {@link #onTouchDispatchResult(boolean)} so pass-through {@code false}
     * releases immediately instead of leaving the pill inflated.
     */
    public void onTouchEvent(@NonNull MotionEvent ev, boolean eligible, float slopPx) {
        if (!eligible || !LiquidGlassTuning.motionEnabled()) {
            if (activePointerId != MotionEvent.INVALID_POINTER_ID || press.isAnimating()) {
                settle();
            }
            return;
        }
        final int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            activePointerId = ev.getPointerId(0);
            press.setPressed(0, true);
            ensureFrame();
        } else if (action == MotionEvent.ACTION_MOVE && activePointerId != MotionEvent.INVALID_POINTER_ID) {
            final int idx = ev.findPointerIndex(activePointerId);
            if (idx < 0) {
                activePointerId = MotionEvent.INVALID_POINTER_ID;
                press.setPressed(0, false);
                ensureFrame();
                return;
            }
            final float x = ev.getX(idx);
            final float y = ev.getY(idx);
            final boolean inside = x >= -slopPx && x <= host.getWidth() + slopPx
                    && y >= -slopPx && y <= host.getHeight() + slopPx;
            if (!inside && press.isTargetPressed(0)) {
                press.releaseImmediate(0);
                ensureFrame();
            }
        } else if (action == MotionEvent.ACTION_POINTER_UP && activePointerId != MotionEvent.INVALID_POINTER_ID) {
            final int liftedId = ev.getPointerId(ev.getActionIndex());
            if (liftedId == activePointerId) {
                activePointerId = MotionEvent.INVALID_POINTER_ID;
                press.setPressed(0, false);
                ensureFrame();
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            activePointerId = MotionEvent.INVALID_POINTER_ID;
            if (action == MotionEvent.ACTION_CANCEL) {
                press.releaseImmediate(0);
            } else {
                press.setPressed(0, false);
            }
            ensureFrame();
        }
    }

    /** Must be called after {@code super.dispatchTouchEvent(ev)} on {@code ACTION_DOWN}. */
    public void onTouchDispatchResult(boolean handled) {
        if (!handled && activePointerId != MotionEvent.INVALID_POINTER_ID) {
            activePointerId = MotionEvent.INVALID_POINTER_ID;
            press.releaseImmediate(0);
            ensureFrame();
        }
    }

    /** Immediately cancels the frame callback and snaps the press level to 0. */
    public void settle() {
        cancelFrame();
        activePointerId = MotionEvent.INVALID_POINTER_ID;
        final boolean hadLevel = press.level(0) > 0f || press.isAnimating();
        press.reset();
        if (hadLevel) {
            listener.onPressLevelChanged(0f, 0f);
            host.invalidate();
        }
    }

    private void ensureFrame() {
        if (frameScheduled) {
            return;
        }
        if (!host.isAttachedToWindow() || host.getVisibility() != View.VISIBLE) {
            settle();
            return;
        }
        frameScheduled = true;
        lastFrameNanos = 0L;
        Choreographer.getInstance().postFrameCallback(frameCallback);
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
        if (!host.isAttachedToWindow() || host.getVisibility() != View.VISIBLE || !LiquidGlassTuning.motionEnabled()) {
            settle();
            return;
        }
        final float rawDt = lastFrameNanos == 0L ? (1f / 60f) : ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f);
        lastFrameNanos = frameTimeNanos;
        final boolean alive = press.step(rawDt);
        final float lvl = press.level(0);
        listener.onPressLevelChanged(lvl, HeaderGlassMorphLogic.elasticPressProgress(lvl));
        host.invalidate();
        if (alive) {
            frameScheduled = true;
            Choreographer.getInstance().postFrameCallback(frameCallback);
        } else {
            lastFrameNanos = 0L;
        }
    }
}
