package app.exteraless.appearance.morph;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.text.TextUtils;
import android.view.Choreographer;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;

import app.exteraless.appearance.LiquidGlassTuning;

/**
 * Reusable interruptible text crossfader for morphing glass capsules: swaps labels with blur/scale/alpha springs
 * synchronized with {@link GlassMorphScene} timing and {@code timeScale}, keeping both labels centred while width changes.
 */
public class GlassMorphTextView extends FrameLayout {

    private static final float STIFFNESS = GlassMorphMath.stiffness(0.32f), DAMPING = 1f;
    private static final float MIN_SCALE = 0.88f, BLUR_EPSILON = 0.1f;

    private TextView incoming, outgoing;
    private CharSequence targetText = "", outgoingText = "";
    private final float[] progress = {1f, 0f};
    private float inBlur = -1f, outBlur = -1f;
    private float timeScale = 1f, maxBlurDp = 5f;
    private boolean running;
    private long lastFrameNanos;

    private final Choreographer.FrameCallback frame = this::onFrame;

    public GlassMorphTextView(@NonNull Context context) {
        super(context);
        setClipChildren(false);
        setClipToPadding(false);
        incoming = makeLabel(context);
        outgoing = makeLabel(context);
        outgoing.setVisibility(GONE);
        addView(outgoing);
        addView(incoming);
    }

    private static TextView makeLabel(Context context) {
        final TextView tv = new TextView(context);
        tv.setSingleLine(true);
        tv.setGravity(Gravity.CENTER);
        return tv;
    }

    public void setText(@Nullable CharSequence text) {
        setText(text, false);
    }

    /** Swaps to {@code text}; mid-flight calls reverse cleanly with current crossfade progress and velocity. */
    public void setText(@Nullable CharSequence text, boolean animated) {
        final CharSequence next = text != null ? text : "";
        if (TextUtils.equals(targetText, next)) {
            if (!animated) {
                finishInstant();
            }
            return;
        }
        if (!animated || !isLaidOut() || !LiquidGlassTuning.motionEnabled()) {
            targetText = next;
            outgoingText = "";
            incoming.setText(next);
            outgoing.setText("");
            outgoing.setVisibility(GONE);
            finishInstant();
            requestLayout();
            return;
        }
        final boolean reversing = outgoing.getVisibility() == VISIBLE
                && progress[0] < 0.999f && TextUtils.equals(outgoingText, next);
        swapViews();
        if (reversing) {
            final CharSequence prevTarget = targetText;
            targetText = outgoingText;
            outgoingText = prevTarget;
            progress[0] = GlassMorphMath.clamp01(1f - progress[0]);
            progress[1] = -progress[1];
        } else {
            outgoingText = targetText;
            targetText = next;
            incoming.setText(next);
            incoming.setVisibility(VISIBLE);
            outgoing.setVisibility(VISIBLE);
            progress[0] = progress[0] >= 0.999f ? 0f : GlassMorphMath.clamp01(1f - progress[0]);
            progress[1] = 0f;
        }
        apply();
        requestLayout();
        start();
    }

    public void setTextColor(int color) {
        incoming.setTextColor(color);
        outgoing.setTextColor(color);
    }

    public void setTextSize(int unit, float size) {
        incoming.setTextSize(unit, size);
        outgoing.setTextSize(unit, size);
        requestLayout();
    }

    public void setTypeface(@Nullable Typeface tf) {
        incoming.setTypeface(tf);
        outgoing.setTypeface(tf);
        requestLayout();
    }

    public void setMinWidth(int minWidth) {
        setMinimumWidth(minWidth);
        requestLayout();
    }

    public void setGravity(int gravity) {
        incoming.setGravity(gravity);
        outgoing.setGravity(gravity);
    }

    public void setTimeScale(float timeScale) {
        this.timeScale = Math.max(0.05f, timeScale);
    }

    public void setMaxBlurDp(float maxBlurDp) {
        this.maxBlurDp = Math.max(0f, maxBlurDp);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int padH = getPaddingLeft() + getPaddingRight();
        final int padV = getPaddingTop() + getPaddingBottom();
        final int wMode = MeasureSpec.getMode(widthMeasureSpec);
        final int hMode = MeasureSpec.getMode(heightMeasureSpec);
        final int childWSpec = wMode == MeasureSpec.UNSPECIFIED
                ? MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                : MeasureSpec.makeMeasureSpec(Math.max(0, MeasureSpec.getSize(widthMeasureSpec) - padH), MeasureSpec.AT_MOST);
        final int childHSpec = hMode == MeasureSpec.UNSPECIFIED
                ? MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                : MeasureSpec.makeMeasureSpec(Math.max(0, MeasureSpec.getSize(heightMeasureSpec) - padV), MeasureSpec.AT_MOST);
        incoming.measure(childWSpec, childHSpec);
        if (outgoing.getVisibility() != GONE) {
            outgoing.measure(childWSpec, childHSpec);
        }
        final int w = Math.max(getSuggestedMinimumWidth(), incoming.getMeasuredWidth() + padH);
        final int h = Math.max(getSuggestedMinimumHeight(), incoming.getMeasuredHeight() + padV);
        setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        final int cx = (getPaddingLeft() + (right - left) - getPaddingRight()) / 2;
        final int cy = (getPaddingTop() + (bottom - top) - getPaddingBottom()) / 2;
        layoutCentered(incoming, cx, cy);
        if (outgoing.getVisibility() != GONE) {
            layoutCentered(outgoing, cx, cy);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stop();
        progress[0] = 1f;
        progress[1] = 0f;
        outgoingText = "";
        outgoing.setText("");
        outgoing.setVisibility(GONE);
        apply();
    }

    private void finishInstant() {
        stop();
        progress[0] = 1f;
        progress[1] = 0f;
        outgoingText = "";
        outgoing.setText("");
        outgoing.setVisibility(GONE);
        apply();
    }

    private void start() {
        if (!running) {
            running = true;
            lastFrameNanos = 0;
            Choreographer.getInstance().postFrameCallback(frame);
        }
    }

    private void stop() {
        if (running) {
            running = false;
            Choreographer.getInstance().removeFrameCallback(frame);
        }
    }

    private void onFrame(long frameTimeNanos) {
        if (!running) {
            return;
        }
        float dt = lastFrameNanos == 0 ? 1f / 120f : (frameTimeNanos - lastFrameNanos) / 1e9f;
        lastFrameNanos = frameTimeNanos;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            final float scale = ValueAnimator.getDurationScale();
            if (scale > 0f) {
                dt /= scale;
            }
        }
        dt = Math.max(0f, Math.min(dt, 1f / 30f)) * timeScale;
        GlassMorphMath.springStep(progress, 0, 1f, STIFFNESS, DAMPING, dt);
        if (GlassMorphMath.atRest(progress[0], progress[1], 1f)) {
            finishInstant();
            return;
        }
        apply();
        Choreographer.getInstance().postFrameCallback(frame);
    }

    private void apply() {
        final float u = GlassMorphMath.clamp01(progress[0]);
        final float inAlpha = GlassMorphMath.crossfadeAlpha(u);
        final float inScale = GlassMorphMath.lerp(MIN_SCALE, 1f, u);
        final float maxPx = maxBlurDp * AndroidUtilities.density;
        incoming.setAlpha(inAlpha);
        incoming.setScaleX(inScale);
        incoming.setScaleY(inScale);
        inBlur = applyBlur(incoming, inBlur, maxPx * (1f - u));
        if (outgoing.getVisibility() != GONE) {
            final float outU = 1f - u;
            final float outAlpha = GlassMorphMath.crossfadeAlpha(outU);
            final float outScale = GlassMorphMath.lerp(MIN_SCALE, 1f, outU);
            outgoing.setAlpha(outAlpha);
            outgoing.setScaleX(outScale);
            outgoing.setScaleY(outScale);
            outBlur = applyBlur(outgoing, outBlur, maxPx * u);
        } else {
            outBlur = applyBlur(outgoing, outBlur, 0f);
        }
    }

    private void swapViews() {
        final TextView tmpView = incoming;
        incoming = outgoing;
        outgoing = tmpView;
        final float tmpBlur = inBlur;
        inBlur = outBlur;
        outBlur = tmpBlur;
    }

    private static void layoutCentered(TextView child, int cx, int cy) {
        final int w = child.getMeasuredWidth();
        final int h = child.getMeasuredHeight();
        final int l = cx - w / 2;
        final int t = cy - h / 2;
        child.layout(l, t, l + w, t + h);
        child.setPivotX(w * 0.5f);
        child.setPivotY(h * 0.5f);
    }

    private static float applyBlur(TextView view, float prevBlur, float radius) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return 0f;
        }
        if (radius < BLUR_EPSILON) {
            radius = 0f;
        }
        final float step = radius < 2f ? 0.05f : 0.2f;
        if (Math.abs(prevBlur - radius) < step && (radius == 0f) == (prevBlur == 0f)) {
            return prevBlur;
        }
        view.setRenderEffect(radius == 0f ? null : RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL));
        return radius;
    }
}
