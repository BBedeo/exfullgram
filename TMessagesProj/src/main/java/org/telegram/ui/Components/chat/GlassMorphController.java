package org.telegram.ui.Components.chat;

import android.graphics.Canvas;
import android.os.Build;
import android.view.MotionEvent;

import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.blur3.LiquidGlassEffect;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;

import app.exteraless.appearance.GlassMorph;
import app.exteraless.appearance.LiquidGlassTuning;

/**
 * The chat's bottom panels flow into each other as one liquid glass drop: the old panel's glass shapes stretch,
 * tear and merge into the new one's, drawn by one merge shader in place of the panels' own glass.
 */
public class GlassMorphController {

    public interface Listener {
        /** Every frame of the morph: the panels take their alpha from it. */
        void onMorphFrame();

        /** The morph is over or cancelled: the panels go back to their usual state. */
        void onMorphEnd();
    }

    private static final float CONTENT_OUT = 0.35f;
    private static final float CONTENT_IN = 0.65f;
    private static final int S = GlassMorph.STRIDE;
    private static final int M = LiquidGlassEffect.MERGE_STRIDE;

    private final ChatInputViewsContainer container;
    private final BlurredBackgroundDrawable glass;
    private final Listener listener;
    private final FloatValueHolder holder = new FloatValueHolder(0f);
    private final SpringAnimation spring;

    private final float[] from = new float[GlassMorph.MAX * S];
    private final float[] to = new float[GlassMorph.MAX * S];
    private final float[] frame = new float[GlassMorph.MAX * S];
    private final float[] packed = new float[GlassMorph.MAX * M];
    private final int[] fromIndex = new int[GlassMorph.MAX];
    private final int[] toIndex = new int[GlassMorph.MAX];
    private final int[] kind = new int[GlassMorph.MAX];
    private final float[] fillInset = new float[3];
    private int fromCount, frameCount;
    private GlassShapeSource fromSource, toSource;
    private int fromId = -1, toId = -1;
    private boolean running, restarting;

    public GlassMorphController(ChatInputViewsContainer container, BlurredBackgroundDrawable glass, Listener listener) {
        this.container = container;
        this.glass = glass;
        this.listener = listener;
        spring = new SpringAnimation(holder);
        spring.setSpring(new SpringForce(1f)
                .setStiffness(app.exteraless.appearance.morph.LiquidGlassPreset.DEFAULT.stiffness)
                .setDampingRatio(app.exteraless.appearance.morph.LiquidGlassPreset.DEFAULT.damping));
        spring.setMinimumVisibleChange(0.002f);
        spring.addUpdateListener((animation, value, velocity) -> {
            container.invalidate();
            listener.onMorphFrame();
        });
        spring.addEndListener((animation, canceled, value, velocity) -> finish());
    }

    /** Liquid Glass on, its merge lens available (Android 13+) and motion allowed. */
    public static boolean available() {
        return Build.VERSION.SDK_INT >= 33 && LiquidGlassTuning.isActive() && LiquidGlassTuning.motionEnabled()
                && LiquidGlassEffect.mergeActive();
    }

    /**
     * Flows the glass of panel {@code fromId} into panel {@code toId}. A morph already running goes on from the
     * shapes it shows now. Returns false where the morph is off: the panels switch as before.
     */
    public boolean start(int fromId, GlassShapeSource from, int toId, GlassShapeSource to) {
        if (!available() || from == null || to == null || !container.isAttachedToWindow() || container.getWidth() == 0) {
            return false;
        }
        final int count;
        if (running) {
            System.arraycopy(frame, 0, this.from, 0, frameCount * S);
            count = frameCount;
        } else {
            count = from.fillGlassShapes(container, this.from);
        }
        if (count == 0) {
            cancel();
            return false;
        }
        if (running) {
            restarting = true;
            spring.cancel();
            restarting = false;
            if (fromSource != from && fromSource != to) {
                fromSource.setGlassSuppressed(false);
            }
            if (toSource != from && toSource != to) {
                toSource.setGlassSuppressed(false);
            }
        }
        fromCount = frameCount = count;
        System.arraycopy(this.from, 0, frame, 0, count * S);
        this.fromSource = from;
        this.toSource = to;
        this.fromId = fromId;
        this.toId = toId;
        from.setGlassSuppressed(true);
        to.setGlassSuppressed(true);
        running = true;
        holder.setValue(0f);
        spring.setStartValue(0f);
        spring.setStartVelocity(0f);
        spring.animateToFinalPosition(1f);
        container.invalidate();
        return true;
    }

    public boolean isRunning() {
        return running;
    }

    public int getFromId() {
        return running ? fromId : -1;
    }

    public int getToId() {
        return running ? toId : -1;
    }

    public float getProgress() {
        return holder.getValue();
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    /** The old panel's content goes in the first third. */
    public float contentAlphaOld() {
        return 1f - clamp01(getProgress() / CONTENT_OUT);
    }

    /** The new panel's content comes in the last third. */
    public float contentAlphaNew() {
        return clamp01((getProgress() - CONTENT_IN) / (1f - CONTENT_IN));
    }

    /** A coloured button's label: once its colour has filled half of the drop. */
    public float labelAlpha() {
        return clamp01((GlassMorph.fillProgress(getProgress()) - 0.5f) / 0.5f);
    }

    public boolean newAcceptsTouches() {
        return getProgress() >= CONTENT_IN;
    }

    /** Before the new panel takes touches, no new touch starts in the drop; a gesture already going on goes on. */
    public boolean blocksTouch(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            blockingGesture = running && !newAcceptsTouches() && glass.getBounds().contains((int) ev.getX(), (int) ev.getY());
        }
        return blockingGesture;
    }

    private boolean blockingGesture;

    public void draw(Canvas canvas) {
        if (!running) {
            return;
        }
        final float density = AndroidUtilities.density;
        int toCount = toSource.fillGlassShapes(container, to);
        if (toCount == 0) {
            // the new panel is not laid out yet: hold the old shapes
            System.arraycopy(from, 0, to, 0, fromCount * S);
            toCount = fromCount;
        }
        final float p = getProgress();
        frameCount = GlassMorph.frame(from, fromCount, to, toCount, p, density, frame);
        GlassMorph.pair(from, fromCount, to, toCount, fromIndex, toIndex, kind);

        final GlassShapeSource colored = toSource.getFillColor() != 0 ? toSource : fromSource;
        final int fillColor = colored.getFillColor();
        colored.getFillInset(fillInset);
        for (int n = 0; n < frameCount; n++) {
            final int o = n * M, f = n * S;
            System.arraycopy(frame, f, packed, o, S);
            // the colour enters from where the drop came from: the old shape's centre held inside the new one
            final int src = fromIndex[n] * S;
            final float cx = (from[src] + from[src + 2]) / 2f, cy = (from[src + 1] + from[src + 3]) / 2f;
            packed[o + 6] = Math.max(frame[f], Math.min(frame[f + 2], cx));
            packed[o + 7] = Math.max(frame[f + 1], Math.min(frame[f + 3], cy));
            packed[o + 8] = fillInset[0];
            packed[o + 9] = fillInset[1];
            packed[o + 10] = fillInset[2];
        }
        // no union at the first and the last frame: they are the panels as drawn the usual way
        final float k = GlassMorph.mergeRadius(frame, frameCount, density) * (float) Math.sin(Math.PI * clamp01(p));
        glass.setMergeShapes(packed, frameCount, k, fillColor);
        glass.draw(canvas);
    }

    /** The input's own drops as one glass, while no panel morph runs; {@link #endLiquid} once they are apart again. */
    public void drawLiquid(Canvas canvas, float[] shapes, int count, float k) {
        for (int n = 0; n < count; n++) {
            final int o = n * M, f = n * S;
            System.arraycopy(shapes, f, packed, o, S);
            packed[o + 6] = (shapes[f] + shapes[f + 2]) / 2f;
            packed[o + 7] = (shapes[f + 1] + shapes[f + 3]) / 2f;
            packed[o + 8] = packed[o + 9] = packed[o + 10] = 0f;
        }
        glass.setMergeShapes(packed, count, k, 0);
        glass.draw(canvas);
    }

    public void endLiquid() {
        if (!running) {
            glass.clearMergeShapes();
        }
    }

    public void updateColors() {
        glass.updateColors();
    }

    /** Stops the morph at once, e.g. when the chat closes or the theme changes: every panel gets its glass back. */
    public void cancel() {
        if (running) {
            spring.cancel();
        }
    }

    private void finish() {
        if (restarting || !running) {
            return;
        }
        running = false;
        if (fromSource != null) {
            fromSource.setGlassSuppressed(false);
        }
        if (toSource != null) {
            toSource.setGlassSuppressed(false);
        }
        fromSource = toSource = null;
        glass.clearMergeShapes();
        container.invalidate();
        listener.onMorphEnd();
    }
}
