package app.exteraless.appearance.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;

import app.exteraless.appearance.LiquidGlassTuning;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.SeekBarView;

import xyz.nextalone.nagram.NaConfig;

/**
 * The thumb of every iOS-style slider, one instance per bar: a white capsule that lifts into the glass lens of the
 * Chats tab pill while held, on springs. Each frame call {@link #clipTrack} around the track drawing (it also moves the springs),
 * then {@link #draw}.
 */
public final class IosSliderThumb {
    /** Draws the slider's track in view coordinates. */
    public interface Track {
        void draw(Canvas canvas);
    }

    private final View host;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final GlassRim rim = new GlassRim();
    private RenderNode node;
    private RuntimeShader lens;
    private boolean lensFailed;
    private AnimatedFloat popped;

    private long lastTime;
    private float lastCx;
    private float press, pressSpeed, stretch, stretchSpeed;
    private float radius;

    public IosSliderThumb(View host) {
        this.host = host;
    }

    /** Music and video bars take the thumb together with the iOS sliders; without glass they keep their dot. */
    public static boolean replacesDot() {
        return NaConfig.INSTANCE.getSliderStyle().Int() == SeekBarView.SLIDER_STYLE_IOS && GlassTokens.isActive();
    }

    /**
     * For a bar with a dot of its own: the glass thumb pops out of the track while the bar is held.
     *
     * @return the pop, by which the bar shrinks its dot
     */
    public float drawScrub(Canvas canvas, float cx, float cy, int width, boolean held, Track track) {
        if (popped == null) {
            popped = new AnimatedFloat(host, 0, 320, CubicBezierInterpolator.EASE_OUT_BACK);
        }
        final boolean still = Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled();
        final float pop = Math.max(0f, popped.set(held ? 1f : 0f, still));
        drawPopping(canvas, cx, cy, width, pop, track);
        return pop;
    }

    /** Cuts the thumb out of the track where the lens is going to redraw it. The caller saves and restores. */
    public void clipTrack(Canvas canvas, float cx, float cy, float targetPress, int width) {
        advance(cx, targetPress);
        // the version check is repeated here so lint sees it guard clipOutPath
        if (Build.VERSION.SDK_INT >= 33 && refracts(canvas)) {
            layout(cx, cy, width);
            path.rewind();
            path.addRoundRect(rect, radius, radius, Path.Direction.CW);
            canvas.clipOutPath(path);
        }
    }

    /** @param track the same drawing the view puts on screen, so the lens refracts exactly what is under it */
    public void draw(Canvas canvas, float cx, float cy, int width, Track track) {
        layout(cx, cy, width);
        final boolean glass = GlassTokens.isActive();
        final boolean refracts = refracts(canvas);
        final float p = Math.max(0f, Math.min(1f, press));

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x28000000);
        if (glass) {
            paint.setAlpha(Math.round(0x28 * (1f - p)));
        }
        rect.offset(0, dpf2(1.4f));
        canvas.drawRoundRect(rect, radius, radius, paint);
        rect.offset(0, -dpf2(1.4f));

        if (refracts) {
            drawLens(canvas, cx, cy, p, track);
        }

        paint.setColor(0xFFFFFFFF);
        if (glass) {
            // without the lens the thumb has to stay visible over the track
            paint.setAlpha(Math.round(AndroidUtilities.lerp(255f, refracts ? 0x16 : 0x99, p)));
        }
        canvas.drawRoundRect(rect, radius, radius, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dpf2(0.75f));
        paint.setColor(0x1E000000);
        if (refracts) {
            // like the lifted pill, the lens has no drawn outline: its edge is the light
            paint.setAlpha(Math.round(0x1E * (1f - p)));
        }
        canvas.drawRoundRect(rect, radius, radius, paint);

        if (glass) {
            rim.draw(canvas, rect, radius, radius, p);
        }
    }

    /** The thumb grows out of the track by {@code pop}; at zero only the track is drawn. */
    public void drawPopping(Canvas canvas, float cx, float cy, int width, float pop, Track track) {
        final boolean show = pop > 0.01f;
        canvas.save();
        if (show) {
            // the clip has to match the thumb, which grows by scaling
            canvas.scale(pop, pop, cx, cy);
            clipTrack(canvas, cx, cy, 1f, width);
            canvas.scale(1f / pop, 1f / pop, cx, cy);
        }
        track.draw(canvas);
        canvas.restore();
        if (show) {
            canvas.save();
            canvas.scale(pop, pop, cx, cy);
            draw(canvas, cx, cy, width, c -> {
                // the thumb is drawn scaled; its lens has to see the track at the real size
                c.save();
                c.scale(1f / pop, 1f / pop, cx, cy);
                track.draw(c);
                c.restore();
            });
            canvas.restore();
        }
    }

    private boolean refracts(Canvas canvas) {
        return Build.VERSION.SDK_INT >= 33 && press > 0.01f && canvas.isHardwareAccelerated() && GlassTokens.isActive()
                && !LiquidGlassTuning.isPowerSaverBlocking() && loadLens();
    }

    private boolean loadLens() {
        if (lens == null && !lensFailed && Build.VERSION.SDK_INT >= 33) {
            try {
                lens = new RuntimeShader(AndroidUtilities.readRes(R.raw.liquid_glass_tab_lens_shader));
                node = new RenderNode("IosSliderThumb");
            } catch (RuntimeException e) {
                FileLog.e(e);
                lensFailed = true;
            }
        }
        return lens != null;
    }

    private void layout(float cx, float cy, int width) {
        final float w = Math.min(width, dpf2(36f + 18f * press) + 2f * stretch);
        // lifted, but never out of its own view
        final float tall = dpf2(22f + 12f * press) - 0.35f * stretch;
        final float h = host.getHeight() > 0 ? Math.min(host.getHeight(), tall) : tall;
        // at the ends the capsule keeps its shape and stops at the edge
        final float left = Math.max(0, Math.min(width - w, cx - w / 2f));
        rect.set(left, cy - h / 2f, left + w, cy + h / 2f);
        radius = Math.min(rect.width(), rect.height()) / 2f;
    }

    /** One spring pops the thumb after the finger's press, the other stretches it with the finger's speed. */
    private void advance(float cx, float targetPress) {
        final long now = SystemClock.uptimeMillis();
        final long gap = now - lastTime;
        if (lastTime == 0 || Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()) {
            lastTime = now;
            lastCx = cx;
            press = targetPress;
            pressSpeed = stretch = stretchSpeed = 0;
            return;
        }
        if (gap <= 0) {
            return;
        }
        // after a pause neither the distance moved nor a leftover stretch means anything
        final boolean paused = gap > 100;
        if (paused) {
            stretch = stretchSpeed = 0;
        }
        final float dt = paused ? 0.016f : gap / 1000f;
        final float speed = paused ? 0f : Math.abs(cx - lastCx) / dt;
        lastTime = now;
        lastCx = cx;
        final float stretchTarget = targetPress > 0 ? Math.min(speed * 0.01f, dp(8)) : 0f;

        final int steps = (int) Math.ceil(dt * 60f);
        final float step = dt / steps;
        for (int i = 0; i < steps; i++) {
            // stiffness 500, damping ratio 0.55
            pressSpeed += (500f * (targetPress - press) - 24.6f * pressSpeed) * step;
            press += pressSpeed * step;
            // stiffness 350, damping ratio 0.4
            stretchSpeed += (350f * (stretchTarget - stretch) - 15f * stretchSpeed) * step;
            stretch += stretchSpeed * step;
        }

        if (stretchTarget == 0 && Math.abs(targetPress - press) < 0.002f && Math.abs(pressSpeed) < 0.02f
                && Math.abs(stretch) < 0.25f && Math.abs(stretchSpeed) < 2f) {
            press = targetPress;
            pressSpeed = stretch = stretchSpeed = 0;
        } else {
            host.postInvalidateOnAnimation();
        }
    }

    private void drawLens(Canvas canvas, float cx, float cy, float p, Track track) {
        if (Build.VERSION.SDK_INT < 33) {
            return;
        }
        final float w = rect.width();
        final float h = rect.height();
        node.setPosition(0, 0, (int) Math.ceil(w), (int) Math.ceil(h));
        final Canvas c = node.beginRecording();
        c.translate(-rect.left, -rect.top);
        // the lens shows the track a little larger, as the pill shows its tabs
        final float magnify = 1f + .1f * p;
        c.scale(magnify, magnify, cx, cy);
        track.draw(c);
        node.endRecording();

        lens.setFloatUniform("center", w / 2f, h / 2f);
        lens.setFloatUniform("size", w / 2f, h / 2f);
        // the pill's rim: how deep it reaches and how far inwards its very edge samples
        lens.setFloatUniform("rim", dpf2(10) * p, dpf2(14) * p);
        // the effect keeps the uniforms it was made with
        node.setRenderEffect(RenderEffect.createRuntimeShaderEffect(lens, "img"));

        canvas.save();
        path.rewind();
        path.addRoundRect(rect, radius, radius, Path.Direction.CW);
        canvas.clipPath(path);
        canvas.translate(rect.left, rect.top);
        canvas.drawRenderNode(node);
        canvas.restore();
    }
}
