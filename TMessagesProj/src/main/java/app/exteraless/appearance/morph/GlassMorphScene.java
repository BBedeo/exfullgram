package app.exteraless.appearance.morph;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.view.Choreographer;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.LiquidGlassEffect;
import org.telegram.ui.Components.blur3.LiquidGlassOptics;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;

import app.exteraless.appearance.LiquidGlassTuning;

/**
 * The Liquid Glass morph engine for one cluster of glass buttons over one backdrop (iOS GlassEffectContainer): a
 * button comes out of its neighbour and flows back into it, materializes without one, pulses when its content changes.
 * <p>
 * Level A, wherever the glass motion is on: each button's glass follows its spring. Level B, Android 13+ with the
 * merge shader: while a button flows, the cluster is drawn as one union of drops with a liquid bridge between them;
 * at the end the union hands the drawing back to each button's glass in the same frame. Without the motion (Liquid
 * Glass or its motion off, animations off) everything is set at once.
 * <p>
 * The bound views are direct children of {@code host}, without a background of their own: the scene draws their glass
 * from {@link #draw}, called by the host's {@code dispatchDraw} before its children. Their content follows the drop:
 * translation, scale, alpha and the materialize blur; they take no touches while less than 0.65 there.
 */
public final class GlassMorphScene {

    public static final int ROLE_ENGINE = 0, ROLE_HEADER = 1, ROLE_PILL = 2, ROLE_MENU = 3;

    private static final int MAX = 6;
    private static final int STRIDE = 16;
    private static final float ENABLED_FROM = 0.65f;
    private static final float MATERIALIZE_STIFFNESS_SCALE = 0.45f;
    private static final float SEED_INSET_FACTOR = 0.65f;
    /** The current ExFullGram appearance of a header button (sandbox comparator): 350 ms ease-out quint, scale 0.4. */
    private static final float LEGACY_DURATION = 0.35f, LEGACY_SCALE = 0.4f;

    // a spring per channel: position, velocity
    private static final int CX = 0, CY = 2, W = 4, H = 6, P = 8, MS = 10, RISE = 12, FW = 14, FH = 16, CHANNELS = 18;

    private static final class Blob {
        View view;
        BlurredBackgroundDrawable glass;
        float radius;
        int role;
        boolean placed;
        final float[] s = new float[CHANNELS];
        float targetP = 1f, targetMs = 1f;
        float criticalScale = 1f;
        /** Flows into it: tracks edge gap, anchor bulge, and seed origin. */
        @Nullable Blob partner;
        /** Emerging or absorbing: in the union. */
        boolean transition;
        /** True while staggered emerge waits for its delay before budding out. */
        boolean needsSeedSnap;
        /** Materializing: no bounce. */
        boolean critical;
        boolean hideAtRest;
        float delay;
        float pulseTime = -1f;
        float legacyTime = -1f;
        boolean legacyIn;
        boolean enabled = true;
        boolean outlineClipped = true;
        float blur = -1f;
        @Nullable Object blurHost;
        /** Shown before its first layout: emerges from {@link #pendingFrom} once laid out. */
        boolean pending;
        @Nullable View pendingFrom;
        float pendingDelay;
        // the drop as drawn: left, top, right, bottom, radius
        final float[] rect = new float[5];
    }

    private final ViewGroup host;
    private final BlurredBackgroundDrawableViewFactory factory;
    private final @Nullable BlurredBackgroundColorProvider colors;
    private final Blob[] blobs = new Blob[MAX];
    private int count;
    private LiquidGlassPreset preset = LiquidGlassPreset.DEFAULT;
    private @Nullable BlurredBackgroundDrawable mergeGlass;
    private boolean merging;
    private boolean legacy;
    private boolean bridgeAllowed = true;
    private float timeScale = 1f;
    private boolean running;
    private long lastFrameNanos;
    private final float[] packed = new float[MAX * STRIDE];
    private final float[] shapeK = new float[MAX];
    private final float[] shapeScale = new float[MAX];
    private final float[] shapeBevel = new float[MAX];
    private final float[] blobPerK = new float[MAX];
    private final boolean[] swallowed = new boolean[MAX];
    private final float[] optics = new float[16];
    private final float[] a = new float[4], b = new float[4], point = new float[2];
    private final int padding = AndroidUtilities.dp(10);

    private final Choreographer.FrameCallback frame = this::onFrame;

    public GlassMorphScene(@NonNull ViewGroup host, @NonNull BlurredBackgroundDrawableViewFactory factory,
                           @Nullable BlurredBackgroundColorProvider colors) {
        this.host = host;
        this.factory = factory;
        this.colors = colors;
        host.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull View v) {
            }

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {
                finishAll();
            }
        });
    }

    public void setPreset(@NonNull LiquidGlassPreset preset) {
        this.preset = preset;
        host.invalidate();
    }

    public LiquidGlassPreset getPreset() {
        return preset;
    }

    /** Sandbox: the buttons appear the way ExFullGram does now, in place, without the engine. */
    public void setLegacy(boolean legacy) {
        if (this.legacy != legacy) {
            finishAll();
            this.legacy = legacy;
        }
    }

    /** Sandbox: off keeps the cluster on level A, without the bridge. */
    public void setBridgeAllowed(boolean allowed) {
        bridgeAllowed = allowed;
        host.invalidate();
    }

    /** Sandbox: slow motion, 1 for real time. */
    public void setTimeScale(float timeScale) {
        this.timeScale = Math.max(0.05f, timeScale);
    }

    /** The cluster is drawn as one union now (level B). */
    public boolean isMerging() {
        return merging;
    }

    public boolean isAnimating() {
        return running;
    }

    /** Level B is there on this device with the current preset. */
    public boolean bridgeAvailable() {
        return bridgeAllowed && !legacy && preset.smoothness > 0f
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && LiquidGlassEffect.mergeActive();
    }

    /** {@code radius} in px, below 0 for a capsule; {@code role} one of the ROLE_ constants. */
    public void bind(@NonNull View view, float radius, int role) {
        if (find(view) != null || count == MAX) {
            return;
        }
        final Blob blob = new Blob();
        blob.view = view;
        blob.radius = radius;
        blob.role = role;
        blob.glass = factory.create(host, colors);
        blob.glass.setHeaderGlassLens(true);
        blob.glass.setPadding(padding);
        blob.glass.updateColors();
        setOutlineClipped(blob, !(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && LiquidGlassEffect.engineActive()));
        blob.s[P] = view.getVisibility() == View.VISIBLE ? 1f : 0f;
        blob.targetP = blob.s[P];
        blob.s[MS] = 1f;
        blob.s[FW] = blob.s[FH] = 1f;
        blobs[count++] = blob;
        place(blob);
    }

    public void invalidateGlass() {
        for (int i = 0; i < count; i++) {
            if (blobs[i].glass != null) {
                blobs[i].glass.invalidateDisplayList();
            }
        }
        if (mergeGlass != null) {
            mergeGlass.invalidateDisplayList();
        }
        host.invalidate();
    }

    public void unbind(@NonNull View view) {
        for (int i = 0; i < count; i++) {
            if (blobs[i].view == view) {
                final Blob blob = blobs[i];
                System.arraycopy(blobs, i + 1, blobs, i, count - i - 1);
                blobs[--count] = null;
                for (int j = 0; j < count; j++) {
                    if (blobs[j].partner == blob) {
                        blobs[j].partner = null;
                    }
                }
                view.setTranslationX(0f);
                view.setTranslationY(0f);
                view.setScaleX(1f);
                view.setScaleY(1f);
                view.setAlpha(1f);
                setBlur(blob, 0f);
                discardBlurHost(blob);
                setEnabled(blob, true);
                host.invalidate();
                return;
            }
        }
    }

    /** Shows {@code view} coming out of {@code from}; without a bound {@code from} it materializes. A new call midway turns it round with its speed. */
    public void emerge(@NonNull View view, @Nullable View from) {
        emerge(view, from, 0f);
    }

    /** Staggered {@link #emerge(View, View)}: waits {@code delaySec} (scaled by timeScale) before budding out of {@code from}. */
    public void emerge(@NonNull View view, @Nullable View from, float delaySec) {
        final Blob blob = find(view), source = from != null ? find(from) : null;
        if (blob == null) {
            return;
        }
        view.setVisibility(View.VISIBLE);
        if (startInstantOrLegacy(blob, true, from, delaySec)) {
            return;
        }
        if (source == null || source == blob || !place(source)) {
            materialize(view, true);
            return;
        }
        blob.partner = source;
        blob.hideAtRest = false;
        blob.critical = false;
        blob.transition = true;
        blob.targetP = 1f;
        blob.targetMs = 1f;
        if (blob.s[P] <= 0.001f && Math.abs(blob.s[P + 1]) < 0.01f) {
            blob.delay = Math.max(0f, delaySec);
            blob.needsSeedSnap = true;
            if (blob.delay <= 0f) {
                snapSeedToPartner(blob);
            } else {
                apply(blob);
            }
        } else {
            // interrupted absorb midway: turn around smoothly with existing velocity
            blob.delay = 0f;
            blob.needsSeedSnap = false;
        }
        start();
    }

    /** Hides {@code view} flowing into {@code into}; GONE only once it rests there. Without a bound {@code into} it dematerializes. */
    public void absorb(@NonNull View view, @Nullable View into) {
        final Blob blob = find(view), target = into != null ? find(into) : null;
        float delay = 0f;
        if (blob != null && target != null && target != blob && blob.placed && target.placed
                && blob.s[P] >= 0.999f && Math.abs(blob.s[P + 1]) < 0.01f) {
            drawnRect(blob, a);
            drawnRect(target, b);
            final float d = (float) Math.hypot((a[0] + a[2] - b[0] - b[2]) / 2f, (a[1] + a[3] - b[1] - b[3]) / 2f);
            delay = GlassMorphMath.matchedDelay(d, (float) Math.hypot(host.getWidth(), host.getHeight()));
        }
        absorb(view, into, delay);
    }

    /** Staggered {@link #absorb(View, View)} with an explicit wave delay in seconds (scaled by timeScale). */
    public void absorb(@NonNull View view, @Nullable View into, float delaySec) {
        final Blob blob = find(view), target = into != null ? find(into) : null;
        if (blob == null) {
            return;
        }
        if (blob.needsSeedSnap && blob.delay > 0f && blob.s[P] <= 0.001f) {
            blob.view.setVisibility(View.GONE);
            settle(blob, 0f);
            if (blob.placed) {
                apply(blob);
            }
            host.invalidate();
            return;
        }
        if (!blob.hideAtRest && blob.targetP == 0f && blob.s[P] <= 0.001f && view.getVisibility() == View.GONE) {
            return;
        }
        if (startInstantOrLegacy(blob, false, null, 0f)) {
            return;
        }
        if (target == null || target == blob || !place(target)) {
            materialize(view, false);
            return;
        }
        final boolean fromRest = blob.s[P] >= 0.999f && Math.abs(blob.s[P + 1]) < 0.01f;
        blob.needsSeedSnap = false;
        blob.partner = target;
        blob.hideAtRest = true;
        blob.critical = false;
        blob.transition = true;
        blob.targetP = 0f;
        blob.targetMs = 1f;
        blob.delay = fromRest ? Math.max(0f, delaySec) : 0f;
        start();
    }

    /** iOS materialize: synchronized fade/scale/blur of content and glass without bounce; no neighbour needed. */
    public void materialize(@NonNull View view, boolean show) {
        final Blob blob = find(view);
        if (blob == null) {
            return;
        }
        if (!show && view.getVisibility() != View.VISIBLE && blob.s[P] <= 0.001f) {
            return;
        }
        if (show) {
            view.setVisibility(View.VISIBLE);
        }
        if (startInstantOrLegacy(blob, show, null, 0f)) {
            return;
        }
        final float scale = GlassMorphMath.materializeScale(
                Math.max(view.getWidth(), view.getHeight()) / AndroidUtilities.density);
        blob.needsSeedSnap = false;
        blob.partner = null;
        blob.transition = false;
        blob.critical = true;
        blob.criticalScale = scale;
        blob.delay = 0f;
        blob.hideAtRest = !show;
        blob.targetP = show ? 1f : 0f;
        blob.targetMs = show ? 1f : scale;
        if (show && blob.s[P] <= 0.001f) {
            snapRect(blob);
            setChannel(blob, P, 0f);
            setChannel(blob, MS, scale);
        } else if (!show && blob.s[P] >= 0.999f) {
            snapRect(blob);
            setChannel(blob, P, 1f);
            setChannel(blob, MS, 1f);
        }
        apply(blob);
        start();
    }

    /** iOS ScalePulse of a capsule whose content changed: rises at once, falls in height and then in width. */
    public void pulse(@NonNull View view) {
        final Blob blob = find(view);
        if (blob == null || legacy || !LiquidGlassTuning.motionEnabled() || !place(blob)) {
            return;
        }
        blob.pulseTime = 0f;
        blob.s[RISE] = blob.s[RISE + 1] = blob.s[FW + 1] = blob.s[FH + 1] = 0f;
        blob.s[FW] = blob.s[FH] = 1f;
        start();
    }

    /** Draws the glass of the cluster: from the host's {@code dispatchDraw}, before its children. */
    public void draw(@NonNull Canvas canvas) {
        boolean transition = false;
        float k = 0f;
        int shapes = 0;
        for (int i = 0; i < count; i++) {
            blobPerK[i] = 0f;
            swallowed[i] = false;
        }
        for (int i = 0; i < count; i++) {
            final Blob blob = blobs[i];
            if (!place(blob)) {
                continue;
            }
            if (blob.pending) {
                // laid out now: the show asked for before
                blob.pending = false;
                final View pf = blob.pendingFrom;
                final float pd = blob.pendingDelay;
                blob.pendingFrom = null;
                blob.pendingDelay = 0f;
                emerge(blob.view, pf, pd);
                apply(blob);
            }
            if (!running && !blob.transition && blob.legacyTime < 0f && blob.targetP >= 0.999f) {
                snapRect(blob);
            }
            computeRect(blob);
        }
        final float smoothPx = preset.smoothness * AndroidUtilities.density;
        for (int i = 0; i < count; i++) {
            final Blob blob = blobs[i];
            if (!blob.placed || !blob.transition || isWaitingToEmerge(blob) || (blob.delay > 0f && blob.targetP == 0f)) {
                continue;
            }
            transition = true;
            float bk = GlassMorphMath.mergeK(smoothPx, blob.s[P]);
            final Blob partner = blob.partner;
            if (partner != null && partner.placed && !isWaitingToEmerge(partner)) {
                final float gap = GlassMorphMath.edgeGap(blob.rect, partner.rect);
                bk = GlassMorphMath.bridgeRadius(smoothPx, blob.s[P], gap);
                final boolean hiddenInside = bk <= 0.001f
                        && partner.view.getVisibility() == View.VISIBLE && !partner.critical
                        && GlassMorphMath.isContainedIn(blob.rect, partner.rect);
                if (hiddenInside) {
                    swallowed[i] = true;
                } else {
                    final int pid = indexOf(partner);
                    if (pid >= 0) {
                        blobPerK[pid] = Math.max(blobPerK[pid], bk);
                    }
                }
            }
            blobPerK[i] = Math.max(blobPerK[i], bk);
            k = Math.max(k, bk);
        }
        for (int i = 0; i < count; i++) {
            if (!swallowed[i]) {
                continue;
            }
            Blob cur = blobs[i].partner;
            boolean anchorVisible = false;
            for (int step = 0; step < MAX && cur != null; step++) {
                final int pid = indexOf(cur);
                if (pid < 0 || !cur.placed || cur.critical || cur.view.getVisibility() != View.VISIBLE || isWaitingToEmerge(cur)) {
                    break;
                }
                if (!swallowed[pid]) {
                    anchorVisible = true;
                    break;
                }
                cur = cur.partner;
            }
            if (!anchorVisible) {
                swallowed[i] = false;
            }
        }
        final int thicknessDp = LiquidGlassTuning.thicknessDp();
        boolean merge = transition && k > 0.001f && bridgeAvailable();
        if (merge) {
            for (int i = 0; i < count; i++) {
                final Blob blob = blobs[i];
                if (!blob.placed || blob.critical || swallowed[i] || isWaitingToEmerge(blob)
                        || blob.view.getVisibility() != View.VISIBLE || blob.rect[2] - blob.rect[0] < 0.5f) {
                    continue;
                }
                final int o = shapes * STRIDE;
                java.util.Arrays.fill(packed, o, o + STRIDE, 0f);
                final float l = blob.rect[0];
                final float t = blob.rect[1];
                final float r = blob.rect[2];
                final float bt = blob.rect[3];
                final float curMin = Math.min(r - l, bt - t);
                final float rad = blob.radius < 0f
                        ? curMin / 2f
                        : Math.min(blob.rect[4], curMin / 2f);
                layoutRect(blob, b);
                final float restMin = Math.max(1f, Math.min(b[2] - b[0], b[3] - b[1]));
                packed[o] = l;
                packed[o + 1] = t;
                packed[o + 2] = r;
                packed[o + 3] = bt;
                packed[o + 4] = rad;
                packed[o + 15] = blob.role;
                shapeK[shapes] = blobPerK[i];
                shapeScale[shapes] = GlassMorphMath.clamp01(curMin / restMin);
                shapeBevel[shapes] = LiquidGlassOptics.bevel(curMin, AndroidUtilities.density, thicknessDp);
                shapes++;
            }
            if (shapes > 0) {
                if (mergeGlass == null) {
                    mergeGlass = factory.create(host, colors);
                    mergeGlass.setHeaderGlassLens(true);
                    mergeGlass.setPadding(padding);
                    mergeGlass.updateColors();
                }
                mergeGlass.setMergeOptics(preset.opticsAsIs() ? null : preset.roleOptics(optics), preset.chroma);
                mergeGlass.setMergeShapeSmoothness(shapeK, shapes);
                mergeGlass.setMergeShapeMetrics(shapeScale, shapeBevel, shapes);
                mergeGlass.setMergeShapes(packed, shapes, k, 0, STRIDE);
                mergeGlass.draw(canvas);
            } else {
                merge = false;
                if (merging && mergeGlass != null) {
                    mergeGlass.clearMergeShapes();
                }
            }
        } else if (merging && mergeGlass != null) {
            // the hand-over: the union is gone in the same frame the buttons draw their own glass again
            mergeGlass.clearMergeShapes();
        }
        merging = merge;
        final boolean outlineClip = !(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && LiquidGlassEffect.engineActive());
        for (int i = 0; i < count; i++) {
            final Blob blob = blobs[i];
            if (merge && !blob.critical) {
                continue;
            }
            if (!blob.placed || swallowed[i] || isWaitingToEmerge(blob)
                    || blob.view.getVisibility() != View.VISIBLE || blob.rect[2] - blob.rect[0] < 0.5f) {
                continue;
            }
            final float alpha = legacy ? GlassMorphMath.clamp01(blob.s[P])
                    : GlassMorphMath.glassAlpha(blob.s[P], blob.targetP >= 0.5f, blob.critical);
            if (alpha <= 0.004f) {
                continue;
            }
            setOutlineClipped(blob, outlineClip);
            final BlurredBackgroundDrawable glass = blob.glass;
            glass.setRadius(blob.rect[4]);
            glass.setBounds((int) Math.floor(blob.rect[0]) - padding, (int) Math.floor(blob.rect[1]) - padding,
                    (int) Math.ceil(blob.rect[2]) + padding, (int) Math.ceil(blob.rect[3]) + padding);
            final float blurPx = (blob.critical && blob.legacyTime < 0f)
                    ? preset.blur * AndroidUtilities.density * (1f - alpha) : 0f;
            if (blob.critical && blob.legacyTime < 0f && blurPx >= 0.5f
                    && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canvas.isHardwareAccelerated()) {
                MaterializeBlurHost hostNode = (MaterializeBlurHost) blob.blurHost;
                if (hostNode == null) {
                    hostNode = new MaterializeBlurHost();
                    blob.blurHost = hostNode;
                }
                hostNode.draw(canvas, glass, blob.rect, padding, blurPx, alpha);
            } else {
                discardBlurHost(blob);
                glass.setAlpha(Math.round(255f * alpha));
                glass.draw(canvas);
            }
        }
    }

    // ---- the frame loop

    private void start() {
        if (!running) {
            running = true;
            lastFrameNanos = 0;
            Choreographer.getInstance().postFrameCallback(frame);
        }
        host.invalidate();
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
        boolean busy = false;
        for (int i = 0; i < count; i++) {
            busy |= step(blobs[i], dt);
        }
        for (int i = 0; i < count; i++) {
            apply(blobs[i]);
        }
        host.invalidate();
        if (busy) {
            Choreographer.getInstance().postFrameCallback(frame);
        } else {
            running = false;
        }
    }

    /** True while the blob still moves. */
    private boolean step(Blob blob, float dt) {
        if (!blob.placed) {
            return false;
        }
        if (blob.legacyTime >= 0f) {
            blob.legacyTime += dt / LEGACY_DURATION;
            final float t = Math.min(1f, blob.legacyTime);
            final float e = CubicBezierInterpolator.EASE_OUT_QUINT.getInterpolation(t);
            final float p = blob.legacyIn ? e : 1f - e;
            snapRect(blob);
            setChannel(blob, P, p);
            setChannel(blob, MS, GlassMorphMath.lerp(LEGACY_SCALE, 1f, p));
            if (t >= 1f) {
                blob.legacyTime = -1f;
                if (!blob.legacyIn) {
                    blob.view.setVisibility(View.GONE);
                }
                return false;
            }
            return true;
        }
        boolean moving = false;
        if (blob.pulseTime >= 0f) {
            blob.pulseTime += dt;
            final float[] s = blob.s;
            GlassMorphMath.springStep(s, RISE, 1f, GlassMorphMath.stiffness(GlassMorphMath.PULSE_UP_RESPONSE),
                    GlassMorphMath.dampingRatio(GlassMorphMath.PULSE_UP_BOUNCE), dt);
            if (blob.pulseTime >= GlassMorphMath.PULSE_DOWN_HEIGHT_DELAY) {
                GlassMorphMath.springStep(s, FH, 0f, GlassMorphMath.stiffness(GlassMorphMath.PULSE_DOWN_RESPONSE),
                        GlassMorphMath.dampingRatio(GlassMorphMath.PULSE_DOWN_HEIGHT_BOUNCE), dt);
            }
            if (blob.pulseTime >= GlassMorphMath.PULSE_DOWN_WIDTH_DELAY) {
                GlassMorphMath.springStep(s, FW, 0f, GlassMorphMath.stiffness(GlassMorphMath.PULSE_DOWN_RESPONSE),
                        GlassMorphMath.dampingRatio(GlassMorphMath.PULSE_DOWN_WIDTH_BOUNCE), dt);
            }
            if (blob.pulseTime >= GlassMorphMath.PULSE_DOWN_WIDTH_DELAY
                    && GlassMorphMath.atRest(s[RISE], s[RISE + 1], 1f)
                    && GlassMorphMath.atRest(s[FW], s[FW + 1], 0f) && GlassMorphMath.atRest(s[FH], s[FH + 1], 0f)) {
                // the same scale 1 as at rest before the pulse
                blob.pulseTime = -1f;
                s[RISE] = s[RISE + 1] = s[FW + 1] = s[FH + 1] = 0f;
                s[FW] = s[FH] = 1f;
            } else {
                moving = true;
            }
        }
        if (blob.delay > 0f) {
            blob.delay -= dt;
            if (blob.delay > 0f) {
                return true;
            }
            dt = -blob.delay;
            blob.delay = 0f;
            if (blob.needsSeedSnap) {
                snapSeedToPartner(blob);
            }
            if (dt <= 1e-5f) {
                return true;
            }
        }
        // the target: its place, or the seed inside the drop it flows into
        layoutRect(blob, b);
        float tw = b[2] - b[0], th = b[3] - b[1];
        float tcx = (b[0] + b[2]) / 2f, tcy = (b[1] + b[3]) / 2f;
        if (blob.partner != null && blob.targetP == 0f && blob.partner.placed) {
            tw *= preset.matchScale;
            th *= preset.matchScale;
            drawnRect(blob.partner, a);
            GlassMorphMath.transitionAnchor(a, b, Math.max(tw, th) * SEED_INSET_FACTOR, point);
            tcx = point[0];
            tcy = point[1];
        }
        final float[] s = blob.s;
        final float k = preset.stiffness, z = preset.damping;
        if (blob.critical) {
            final float km = k * MATERIALIZE_STIFFNESS_SCALE, zp = Math.max(1f, z);
            GlassMorphMath.springStep(s, P, blob.targetP, km, zp, dt);
            setChannel(blob, CX, tcx);
            setChannel(blob, CY, tcy);
            setChannel(blob, W, tw);
            setChannel(blob, H, th);
            setChannel(blob, MS, GlassMorphMath.lerp(blob.criticalScale, 1f, GlassMorphMath.clamp01(s[P])));
        } else {
            GlassMorphMath.springStep(s, CX, tcx, k, z, dt);
            GlassMorphMath.springStep(s, CY, tcy, k, z, dt);
            GlassMorphMath.springStep(s, W, tw, k, z, dt);
            GlassMorphMath.springStep(s, H, th, k, z, dt);
            GlassMorphMath.springStep(s, P, blob.targetP, k, z, dt);
            GlassMorphMath.springStep(s, MS, blob.targetMs, k, Math.max(1f, z), dt);
        }
        final boolean materializeVanished = blob.critical && blob.targetP == 0f && s[P] <= 0.004f;
        final boolean rest = materializeVanished || (restPx(s, CX, tcx) && restPx(s, CY, tcy)
                && restPx(s, W, tw) && restPx(s, H, th)
                && GlassMorphMath.atRest(s[P], s[P + 1], blob.targetP)
                && GlassMorphMath.atRest(s[MS], s[MS + 1], blob.targetMs));
        if (rest) {
            setChannel(blob, CX, tcx);
            setChannel(blob, CY, tcy);
            setChannel(blob, W, tw);
            setChannel(blob, H, th);
            setChannel(blob, P, blob.targetP);
            setChannel(blob, MS, blob.targetMs);
            blob.transition = false;
            blob.critical = false;
            blob.needsSeedSnap = false;
            discardBlurHost(blob);
            if (blob.hideAtRest && blob.targetP == 0f) {
                // the one GONE rule: only once the drop rests inside its neighbour or has dematerialized
                blob.hideAtRest = false;
                blob.partner = null;
                blob.view.setVisibility(View.GONE);
                setChannel(blob, MS, 1f);
            }
            return moving;
        }
        return true;
    }

    /** The content follows the drop: choreographed opacity/blur, uniform scale in liquid drops, synced materialize. */
    private void apply(Blob blob) {
        if (!blob.placed) {
            return;
        }
        final View view = blob.view;
        if (isWaitingToEmerge(blob)) {
            view.setAlpha(0f);
            setBlur(blob, 0f);
            setEnabled(blob, false);
            return;
        }
        computeRect(blob);
        layoutRect(blob, b);
        final float lw = Math.max(1f, b[2] - b[0]), lh = Math.max(1f, b[3] - b[1]);
        final float[] r = blob.rect;
        view.setTranslationX((r[0] + r[2] - b[0] - b[2]) / 2f);
        view.setTranslationY((r[1] + r[3] - b[1] - b[3]) / 2f);
        if (blob.legacyTime >= 0f) {
            final float p = GlassMorphMath.clamp01(blob.s[P]);
            view.setScaleX((r[2] - r[0]) / lw);
            view.setScaleY((r[3] - r[1]) / lh);
            view.setAlpha(p);
            setBlur(blob, 0f);
            setEnabled(blob, p >= ENABLED_FROM);
        } else if (blob.transition) {
            view.setScaleX((r[2] - r[0]) / lw);
            view.setScaleY((r[3] - r[1]) / lh);
            final float iconA = GlassMorphMath.contentAlpha(blob.s[P], blob.targetP >= 0.5f, false);
            view.setAlpha(iconA);
            setBlur(blob, preset.blur * 0.7f * AndroidUtilities.density * (1f - iconA));
            setEnabled(blob, GlassMorphMath.clamp01(blob.s[P]) >= ENABLED_FROM);
        } else if (blob.critical) {
            view.setScaleX((r[2] - r[0]) / lw);
            view.setScaleY((r[3] - r[1]) / lh);
            final float iconA = GlassMorphMath.contentAlpha(blob.s[P], blob.targetP >= 0.5f, true);
            view.setAlpha(iconA);
            setBlur(blob, preset.blur * AndroidUtilities.density * (1f - iconA));
            setEnabled(blob, GlassMorphMath.clamp01(blob.s[P]) >= ENABLED_FROM);
        } else {
            view.setScaleX((r[2] - r[0]) / lw);
            view.setScaleY((r[3] - r[1]) / lh);
            final float p = GlassMorphMath.clamp01(blob.s[P]);
            view.setAlpha(p);
            setBlur(blob, 0f);
            setEnabled(blob, p >= ENABLED_FROM);
        }
    }

    private void finishAll() {
        running = false;
        Choreographer.getInstance().removeFrameCallback(frame);
        for (int i = 0; i < count; i++) {
            final Blob blob = blobs[i];
            blob.legacyTime = -1f;
            blob.pulseTime = -1f;
            blob.delay = 0f;
            if (blob.hideAtRest && blob.targetP == 0f) {
                blob.view.setVisibility(View.GONE);
            }
            settle(blob, blob.targetP);
            if (blob.placed) {
                apply(blob);
            }
        }
        if (mergeGlass != null) {
            mergeGlass.clearMergeShapes();
        }
        merging = false;
        host.invalidate();
    }

    // ---- helpers

    /**
     * Without the motion everything is set at once; a view not laid out yet waits for its layout to be shown; the
     * sandbox's legacy mode tweens in place. True when handled.
     */
    private boolean startInstantOrLegacy(Blob blob, boolean show, @Nullable View from, float delaySec) {
        blob.pending = false;
        blob.pendingFrom = null;
        blob.pendingDelay = 0f;
        final boolean placed = place(blob);
        if (!LiquidGlassTuning.motionEnabled() || !placed && !show) {
            if (!show) {
                blob.view.setVisibility(View.GONE);
            }
            settle(blob, show ? 1f : 0f);
            if (placed) {
                apply(blob);
            } else {
                blob.view.setAlpha(1f);
            }
            host.invalidate();
            return true;
        }
        if (!placed) {
            blob.pending = true;
            blob.pendingFrom = from;
            blob.pendingDelay = Math.max(0f, delaySec);
            blob.view.setAlpha(0f);
            host.invalidate();
            return true;
        }
        if (legacy) {
            blob.needsSeedSnap = false;
            blob.partner = null;
            blob.transition = false;
            blob.hideAtRest = false;
            blob.delay = 0f;
            blob.targetP = show ? 1f : 0f;
            blob.targetMs = 1f;
            blob.legacyIn = show;
            blob.legacyTime = 0f;
            start();
            return true;
        }
        return false;
    }

    private void settle(Blob blob, float presence) {
        blob.pending = false;
        blob.pendingFrom = null;
        blob.pendingDelay = 0f;
        blob.needsSeedSnap = false;
        blob.partner = null;
        blob.transition = false;
        blob.critical = false;
        blob.hideAtRest = false;
        blob.targetP = presence;
        blob.targetMs = 1f;
        if (blob.placed) {
            snapRect(blob);
        }
        setChannel(blob, P, presence);
        setChannel(blob, MS, 1f);
        discardBlurHost(blob);
        blob.s[RISE] = blob.s[RISE + 1] = blob.s[FW + 1] = blob.s[FH + 1] = 0f;
        blob.s[FW] = blob.s[FH] = 1f;
    }

    private void snapSeedToPartner(Blob blob) {
        blob.needsSeedSnap = false;
        if (blob.partner == null || !blob.partner.placed) {
            snapRect(blob);
            return;
        }
        layoutRect(blob, b);
        final float sw = (b[2] - b[0]) * preset.matchScale, sh = (b[3] - b[1]) * preset.matchScale;
        if (blob.partner.view.getVisibility() == View.VISIBLE && !isWaitingToEmerge(blob.partner)) {
            drawnRect(blob.partner, a);
        } else {
            layoutRect(blob.partner, a);
        }
        GlassMorphMath.transitionAnchor(a, b, Math.max(sw, sh) * SEED_INSET_FACTOR, point);
        setChannel(blob, CX, point[0]);
        setChannel(blob, CY, point[1]);
        setChannel(blob, W, sw);
        setChannel(blob, H, sh);
        setChannel(blob, MS, 1f);
    }

    private static boolean isWaitingToEmerge(Blob blob) {
        return blob.transition && blob.targetP == 1f && (blob.needsSeedSnap || blob.delay > 0f);
    }

    private int indexOf(Blob blob) {
        for (int i = 0; i < count; i++) {
            if (blobs[i] == blob) {
                return i;
            }
        }
        return -1;
    }

    /** Puts the drop on its place once the view is laid out; false until then. */
    private boolean place(Blob blob) {
        if (!blob.placed && blob.view.getWidth() > 0 && blob.view.getHeight() > 0 && blob.view.getParent() == host) {
            blob.placed = true;
            snapRect(blob);
            apply(blob);
        }
        return blob.placed;
    }

    private void snapRect(Blob blob) {
        layoutRect(blob, b);
        setChannel(blob, CX, (b[0] + b[2]) / 2f);
        setChannel(blob, CY, (b[1] + b[3]) / 2f);
        setChannel(blob, W, b[2] - b[0]);
        setChannel(blob, H, b[3] - b[1]);
    }

    private static void layoutRect(Blob blob, float[] out) {
        final View v = blob.view;
        out[0] = v.getLeft();
        out[1] = v.getTop();
        out[2] = v.getRight();
        out[3] = v.getBottom();
    }

    /** The drop as drawn now: its springs, synchronized materialize scale, and pulse (circles stay uniform). */
    private void computeRect(Blob blob) {
        final float[] s = blob.s;
        float ms = s[MS];
        if (blob.critical && blob.legacyTime < 0f) {
            final float ga = GlassMorphMath.glassAlpha(s[P], blob.targetP >= 0.5f, true);
            ms = GlassMorphMath.lerp(blob.criticalScale, 1f, ga);
        }
        float w = Math.max(0f, s[W]) * ms, h = Math.max(0f, s[H]) * ms;
        if (blob.pulseTime >= 0f) {
            w *= GlassMorphMath.pulseScale(s[RISE], s[FW], GlassMorphMath.pulseM(s[W] / AndroidUtilities.density));
            h *= GlassMorphMath.pulseScale(s[RISE], s[FH], GlassMorphMath.pulseM(s[H] / AndroidUtilities.density));
        }
        final float[] r = blob.rect;
        r[0] = s[CX] - w / 2f;
        r[1] = s[CY] - h / 2f;
        r[2] = s[CX] + w / 2f;
        r[3] = s[CY] + h / 2f;
        r[4] = blob.radius < 0f ? Math.min(w, h) / 2f : Math.min(blob.radius, Math.min(w, h) / 2f);
    }

    private void drawnRect(Blob blob, float[] out) {
        computeRect(blob);
        System.arraycopy(blob.rect, 0, out, 0, 4);
    }

    private static void setChannel(Blob blob, int channel, float value) {
        blob.s[channel] = value;
        blob.s[channel + 1] = 0f;
    }

    private static boolean restPx(float[] s, int channel, float target) {
        return Math.abs(s[channel] - target) < 0.25f && Math.abs(s[channel + 1]) < 4f;
    }

    private void setBlur(Blob blob, float radius) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return;
        }
        if (radius < 0.5f) {
            radius = 0f;
        }
        if (Math.abs(blob.blur - radius) < 0.25f && (radius == 0f) == (blob.blur == 0f)) {
            return;
        }
        blob.blur = radius;
        blob.view.setRenderEffect(radius == 0f ? null : RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL));
    }

    private static void setEnabled(Blob blob, boolean enabled) {
        if (blob.enabled != enabled) {
            blob.enabled = enabled;
            blob.view.setEnabled(enabled);
            blob.view.setImportantForAccessibility(enabled
                    ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
    }

    private static void setOutlineClipped(Blob blob, boolean clipped) {
        if (blob.outlineClipped != clipped) {
            blob.outlineClipped = clipped;
            blob.glass.setClipToOutline(clipped);
        }
    }

    private static void discardBlurHost(Blob blob) {
        if (blob.blurHost != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ((MaterializeBlurHost) blob.blurHost).discard();
            blob.blurHost = null;
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    private static final class MaterializeBlurHost {
        private final RenderNode node = new RenderNode("MorphMaterializeGlass");
        private float lastBlur = -1f;

        MaterializeBlurHost() {
            node.setClipToBounds(false);
        }

        void draw(Canvas canvas, BlurredBackgroundDrawable glass, float[] rect, int padding, float blurPx, float alpha) {
            final int pad = (int) Math.ceil(blurPx * 2.5f) + padding;
            final int nodeL = (int) Math.floor(rect[0]) - pad;
            final int nodeT = (int) Math.floor(rect[1]) - pad;
            final int nodeW = Math.max(1, (int) Math.ceil(rect[2]) + pad - nodeL);
            final int nodeH = Math.max(1, (int) Math.ceil(rect[3]) + pad - nodeT);
            node.setPosition(0, 0, nodeW, nodeH);
            node.setAlpha(alpha);
            if (Math.abs(lastBlur - blurPx) >= 0.25f) {
                lastBlur = blurPx;
                node.setRenderEffect(RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.DECAL));
            }
            glass.setAlpha(255);
            final Canvas c = node.beginRecording();
            c.translate(-nodeL, -nodeT);
            glass.draw(c);
            node.endRecording();
            canvas.save();
            canvas.translate(nodeL, nodeT);
            canvas.drawRenderNode(node);
            canvas.restore();
        }

        void discard() {
            node.setRenderEffect(null);
            node.discardDisplayList();
            lastBlur = -1f;
        }
    }

    @Nullable
    private Blob find(View view) {
        for (int i = 0; i < count; i++) {
            if (blobs[i].view == view) {
                return blobs[i];
            }
        }
        return null;
    }
}
