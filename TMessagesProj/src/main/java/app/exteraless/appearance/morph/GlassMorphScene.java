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
    private static final float CHAIN_RELEASE_PROGRESS = 0.26f;
    private static final float ABSORB_FINISH_PRESENCE = 0.01f;
    private static final float BLUR_EPSILON = 0.1f, ALPHA_EPSILON = 0.001f, SCALE_EPSILON = 0.0005f;
    /** The current ExFullGram appearance of a header button (sandbox comparator): 350 ms ease-out quint, scale 0.4. */
    private static final float LEGACY_DURATION = 0.35f, LEGACY_SCALE = 0.4f;

    // a spring per channel: position, velocity
    private static final int CX = 0, CY = 2, W = 4, H = 6, P = 8, MS = 10, RISE = 12, FW = 14, FH = 16, RECOIL = 18, CHANNELS = 20;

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
        /** True while reverse-chain absorb waits for delay or an upstream absorbing child. */
        boolean waitingToAbsorb;
        /** True only for explicit stepped cascades that wait on partner progress or absorbing children. */
        boolean chainedWait;
        /** True once rendered since becoming VISIBLE, so mid-flight absorb never snaps straight to GONE. */
        boolean drawnSinceShow;
        /** True while an emerging drop is actively merged with its partner, to fire pinch-off recoil. */
        boolean wasBridged;
        /** Materializing: no bounce. */
        boolean critical;
        boolean hideAtRest;
        float delay;
        float pulseTime = -1f;
        float legacyTime = -1f;
        boolean legacyIn;
        boolean enabled = true;
        boolean restoreClickable;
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
    private final Blob[] packedBlobs = new Blob[MAX];
    private int count;
    private LiquidGlassPreset preset = LiquidGlassPreset.DEFAULT;
    private @Nullable BlurredBackgroundDrawable mergeGlass;
    private boolean merging;
    private boolean legacy;
    private boolean bridgeAllowed = true;
    private boolean forceMergeZeroK;
    private float timeScale = 1f;
    private boolean running;
    private long lastFrameNanos;
    private final float[] packed = new float[MAX * STRIDE];
    private final float[] shapeK = new float[MAX];
    private final float[] shapeScale = new float[MAX];
    private final float[] shapeBevel = new float[MAX];
    private final float[] blobPerK = new float[MAX];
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

    /** Debug comparator: renders visible shapes through mergeGlass at rest and in motion with k = 0. */
    public void setForceMergeZeroK(boolean force) {
        if (forceMergeZeroK != force) {
            forceMergeZeroK = force;
            host.invalidate();
        }
    }

    public boolean isForceMergeZeroK() {
        return forceMergeZeroK;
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
        blob.glass.setLiquidGlassEffectAllowed();
        blob.glass.setHeaderGlassLens(true);
        blob.glass.setPadding(padding);
        blob.glass.updateColors();
        setOutlineClipped(blob, !(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && LiquidGlassEffect.engineActive()));
        blob.s[P] = view.getVisibility() == View.VISIBLE ? 1f : 0f;
        blob.drawnSinceShow = view.getVisibility() == View.VISIBLE;
        blob.targetP = blob.s[P];
        blob.s[MS] = 1f;
        blob.s[FW] = blob.s[FH] = 1f;
        if (blob.s[P] < ENABLED_FROM || view.getVisibility() != View.VISIBLE) {
            setEnabled(blob, false);
        }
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
                relinkDependents(blob, blob.partner);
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
        emerge(view, from, delaySec, false);
    }

    /** Staggered {@link #emerge(View, View)} with optional explicit partner-progress chain wait for stepped cascades. */
    public void emerge(@NonNull View view, @Nullable View from, float delaySec, boolean waitForPartner) {
        final Blob blob = find(view), source = from != null ? find(from) : null;
        if (blob == null) {
            return;
        }
        final boolean wasHidden = view.getVisibility() != View.VISIBLE;
        if (wasHidden) {
            blob.drawnSinceShow = false;
        }
        view.setVisibility(View.VISIBLE);
        if (startInstantOrLegacy(blob, true, from, delaySec)) {
            return;
        }
        if (source == null || source == blob || !place(source)) {
            materialize(view, true);
            return;
        }
        final boolean submergedAtSource;
        if (!wasHidden) {
            if (!blob.drawnSinceShow) {
                submergedAtSource = true;
            } else if (blob.s[P] <= ABSORB_FINISH_PRESENCE
                    && source.view.getVisibility() == View.VISIBLE && !isWaitingToEmerge(source)) {
                computeRect(blob);
                drawnRect(source, a);
                submergedAtSource = GlassMorphMath.isContainedIn(blob.rect, a);
            } else {
                submergedAtSource = false;
            }
        } else {
            submergedAtSource = false;
        }
        blob.pending = false;
        blob.pendingFrom = null;
        blob.pendingDelay = 0f;
        blob.partner = source;
        blob.waitingToAbsorb = false;
        blob.chainedWait = false;
        blob.wasBridged = false;
        blob.s[RECOIL + 1] = 0f;
        blob.hideAtRest = false;
        blob.critical = false;
        blob.legacyTime = -1f;
        blob.delay = 0f;
        blob.transition = true;
        blob.targetP = 1f;
        blob.targetMs = 1f;
        if (wasHidden || submergedAtSource) {
            final boolean fromRest = wasHidden
                    || (!blob.drawnSinceShow && Math.abs(blob.s[P]) <= ALPHA_EPSILON && Math.abs(blob.s[P + 1]) < 0.01f);
            setChannel(blob, P, 0f);
            blob.delay = GlassMorphMath.effectiveWaveDelay(delaySec, fromRest);
            blob.needsSeedSnap = true;
            blob.chainedWait = fromRest && waitForPartner;
            if (blob.delay <= 0f) {
                snapSeedToPartner(blob, false);
                kickRecoil(resolveLivePartner(blob), GlassMorphMath.RECOIL_BUD_KICK);
            }
            apply(blob);
        } else {
            // interrupted absorb midway: turn around smoothly with existing velocity
            blob.s[P] = GlassMorphMath.clamp01(blob.s[P]);
            blob.delay = 0f;
            blob.needsSeedSnap = false;
            blob.chainedWait = false;
            apply(blob);
        }
        setEnabled(blob, isBlobInteractive(blob));
        start();
    }

    /** Hides {@code view} flowing into {@code into}; GONE only once it rests there. Without a bound {@code into} it dematerializes. */
    public void absorb(@NonNull View view, @Nullable View into) {
        absorb(view, into, 0f, false);
    }

    /** Staggered {@link #absorb(View, View)} with an explicit wave delay in seconds (scaled by timeScale). */
    public void absorb(@NonNull View view, @Nullable View into, float delaySec) {
        absorb(view, into, delaySec, false);
    }

    /** Staggered {@link #absorb(View, View)} with optional explicit child-wait sequencing for stepped cascades. */
    public void absorb(@NonNull View view, @Nullable View into, float delaySec, boolean waitForChildren) {
        final Blob blob = find(view), target = into != null ? find(into) : null;
        if (blob == null) {
            return;
        }
        if (view.getVisibility() != View.VISIBLE) {
            relinkForAbsorb(blob, target);
            blob.drawnSinceShow = false;
            blob.delay = 0f;
            if (blob.transition || blob.critical || blob.hideAtRest
                    || blob.needsSeedSnap || blob.waitingToAbsorb
                    || blob.s[P] > 0f || blob.s[P + 1] != 0f) {
                settle(blob, 0f);
            }
            setEnabled(blob, false);
            return;
        }
        final float liveMargin = liveContainmentMargin(blob, target);
        if (GlassMorphMath.canHideImmediatelyOnAbsorb(isWaitingToEmerge(blob), blob.drawnSinceShow, blob.s[P], liveMargin)) {
            relinkForAbsorb(blob, target);
            blob.drawnSinceShow = false;
            blob.view.setVisibility(View.GONE);
            blob.view.setAlpha(0f);
            settle(blob, 0f);
            setEnabled(blob, false);
            if (blob.placed) {
                apply(blob);
            }
            host.invalidate();
            return;
        }
        if (startInstantOrLegacy(blob, false, null, 0f)) {
            return;
        }
        if (target == null || target == blob || !place(target)) {
            materialize(view, false);
            return;
        }
        final boolean fromRest = !blob.transition && !blob.critical && blob.legacyTime < 0f
                && blob.s[P] >= 0.999f && Math.abs(blob.s[P + 1]) < 0.01f;
        blob.needsSeedSnap = false;
        blob.partner = target;
        blob.hideAtRest = true;
        blob.critical = false;
        blob.transition = true;
        blob.targetP = 0f;
        blob.targetMs = 1f;
        blob.chainedWait = fromRest && waitForChildren;
        blob.delay = GlassMorphMath.effectiveWaveDelay(delaySec, fromRest);
        blob.waitingToAbsorb = blob.delay > 0f || (blob.chainedWait && hasActiveAbsorbingChild(blob));
        blob.wasBridged = false;
        blob.s[RECOIL + 1] = 0f;
        setEnabled(blob, false);
        start();
    }

    /** iOS materialize: synchronized fade/scale/blur of content and glass without bounce; no neighbour needed. */
    public void materialize(@NonNull View view, boolean show) {
        final Blob blob = find(view);
        if (blob == null) {
            return;
        }
        if (!show && view.getVisibility() != View.VISIBLE && blob.s[P] <= ABSORB_FINISH_PRESENCE) {
            setEnabled(blob, false);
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
        blob.waitingToAbsorb = false;
        blob.chainedWait = false;
        blob.wasBridged = false;
        blob.partner = null;
        blob.transition = false;
        blob.critical = true;
        blob.criticalScale = scale;
        blob.delay = 0f;
        blob.hideAtRest = !show;
        blob.targetP = show ? 1f : 0f;
        blob.targetMs = show ? 1f : scale;
        if (!show) {
            setEnabled(blob, false);
        }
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
        if (blob == null || legacy || !LiquidGlassTuning.motionEnabled() || !place(blob)
                || blob.view.getVisibility() != View.VISIBLE || isWaitingToEmerge(blob)
                || blob.targetP < 0.5f || blob.hideAtRest || blob.s[P] <= ALPHA_EPSILON) {
            return;
        }
        if (blob.pulseTime < 0f) {
            blob.s[RISE] = blob.s[RISE + 1] = blob.s[FW + 1] = blob.s[FH + 1] = 0f;
            blob.s[FW] = blob.s[FH] = 1f;
        }
        blob.pulseTime = 0f;
        start();
    }

    /** True only when {@code view} is visible, not hiding, and past the interactive presence threshold. */
    public boolean isInteractive(@NonNull View view) {
        final Blob blob = find(view);
        return blob != null && isBlobInteractive(blob);
    }

    /** True when every bound view is settled (hidden and idle, or visible at rest {@code p >= 0.999}). */
    public boolean isClusterAtRest(@NonNull View... views) {
        for (View view : views) {
            final Blob blob = find(view);
            if (blob == null) {
                continue;
            }
            if (blob.pending || blob.transition || blob.critical || blob.legacyTime >= 0f) {
                return false;
            }
            if (view.getVisibility() == View.VISIBLE
                    && (blob.s[P] < 0.999f || Math.abs(blob.s[P + 1]) >= 0.01f)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isBlobInteractive(Blob blob) {
        return blob.view.getVisibility() == View.VISIBLE
                && !isWaitingToEmerge(blob)
                && blob.targetP >= 0.5f
                && !blob.hideAtRest
                && GlassMorphMath.clamp01(blob.s[P]) >= ENABLED_FROM;
    }

    /** Draws the glass of the cluster: from the host's {@code dispatchDraw}, before its children. */
    public void draw(@NonNull Canvas canvas) {
        boolean transition = false;
        boolean anyUnseparated = false;
        boolean anyPendingWave = false;
        boolean anyAbsorbing = false;
        boolean anyActiveTransition = false;
        float k = 0f;
        int shapes = 0;
        for (int i = 0; i < count; i++) {
            blobPerK[i] = 0f;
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
            if (!blob.placed || blob.view.getVisibility() != View.VISIBLE) {
                continue;
            }
            if (!blob.critical) {
                if (blob.transition) {
                    anyActiveTransition = true;
                }
                if (isWaitingToEmerge(blob) || isWaitingToAbsorb(blob)) {
                    anyPendingWave = true;
                }
                if (blob.transition && blob.targetP == 0f && blob.hideAtRest
                        && GlassMorphMath.shouldIncludeInMerge(visualPresence(blob), blob.transition, blob.targetP)) {
                    anyAbsorbing = true;
                }
            }
            if (!blob.transition || isWaitingToEmerge(blob) || isWaitingToAbsorb(blob)) {
                continue;
            }
            final float visP = visualPresence(blob);
            if (!GlassMorphMath.shouldIncludeInMerge(visP, blob.transition, blob.targetP)) {
                continue;
            }
            transition = true;
            float bk = GlassMorphMath.mergeK(smoothPx, visP);
            final Blob partner = resolveLivePartner(blob);
            boolean bridgedNow = false;
            boolean neckConnected = false;
            float gap = 0f;
            if (partner != null && partner.placed) {
                gap = GlassMorphMath.edgeGap(blob.rect, partner.rect);
                bk = GlassMorphMath.bridgeRadius(smoothPx, visP, gap);
                bridgedNow = GlassMorphMath.shouldMergePair(bk, gap);
                neckConnected = gap <= 0f || bk > gap * 2f;
                if (bridgedNow) {
                    anyUnseparated = true;
                }
                final int pid = indexOf(partner);
                if (pid >= 0 && bk > 0.001f) {
                    blobPerK[pid] = Math.max(blobPerK[pid], bk);
                }
            } else if (bk > GlassMorphMath.MERGE_EXIT_K_PX) {
                anyUnseparated = true;
            }
            if (blob.targetP >= 0.5f && blob.wasBridged && !neckConnected && partner != null && gap > 0f) {
                kickRecoil(blob, GlassMorphMath.RECOIL_PINCH_KICK);
            }
            blob.wasBridged = blob.targetP >= 0.5f && neckConnected;
            blobPerK[i] = Math.max(blobPerK[i], bk);
            k = Math.max(k, bk);
        }
        for (int i = 0; i < count; i++) {
            final Blob bi = blobs[i];
            if (!isMergeCandidate(bi)) {
                continue;
            }
            final boolean activeI = bi.transition && !isWaitingToAbsorb(bi);
            final float visPi = activeI ? visualPresence(bi) : 0f;
            for (int j = i + 1; j < count; j++) {
                final Blob bj = blobs[j];
                if (!isMergeCandidate(bj)) {
                    continue;
                }
                final float gap = GlassMorphMath.edgeGap(bi.rect, bj.rect);
                final boolean activeJ = bj.transition && !isWaitingToAbsorb(bj);
                final float ki = activeI ? GlassMorphMath.bridgeRadius(smoothPx, visPi, gap) : 0f;
                final float kj = activeJ ? GlassMorphMath.bridgeRadius(smoothPx, visualPresence(bj), gap) : 0f;
                float pairK = Math.max(ki, kj);
                if (gap <= 0f && (bi.transition || bj.transition || bi.s[RECOIL] != 0f || bj.s[RECOIL] != 0f)) {
                    transition = true;
                    anyUnseparated = true;
                    if (pairK <= 0.001f && !GlassMorphMath.isContainedIn(bi.rect, bj.rect)
                            && !GlassMorphMath.isContainedIn(bj.rect, bi.rect)) {
                        pairK = GlassMorphMath.bridgeRadius(smoothPx, 0.5f, gap);
                    }
                    if (pairK > 0.001f) {
                        blobPerK[i] = Math.max(blobPerK[i], pairK);
                        blobPerK[j] = Math.max(blobPerK[j], pairK);
                        k = Math.max(k, pairK);
                    }
                } else if (gap > 0f && (activeI || activeJ) && GlassMorphMath.shouldMergePair(pairK, gap)) {
                    anyUnseparated = true;
                    blobPerK[i] = Math.max(blobPerK[i], pairK);
                    blobPerK[j] = Math.max(blobPerK[j], pairK);
                    k = Math.max(k, pairK);
                }
            }
        }
        final int thicknessDp = LiquidGlassTuning.thicknessDp();
        final boolean wantMerge = GlassMorphMath.shouldKeepMergeSession(
                merging, transition && anyUnseparated, anyPendingWave, anyAbsorbing, anyActiveTransition, k);
        final boolean shaderReady = bridgeAllowed && !legacy
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && LiquidGlassEffect.mergeActive();
        final boolean forcedZero = forceMergeZeroK && shaderReady;
        boolean merge = forcedZero || (wantMerge && bridgeAvailable());
        if (merge) {
            for (int i = 0; i < count; i++) {
                final Blob blob = blobs[i];
                if (!isMergeCandidate(blob)) {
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
                shapeK[shapes] = forcedZero ? 0f : blobPerK[i];
                shapeScale[shapes] = GlassMorphMath.clamp01(curMin / restMin);
                shapeBevel[shapes] = LiquidGlassOptics.bevel(curMin, AndroidUtilities.density, thicknessDp);
                packedBlobs[shapes] = blob;
                shapes++;
            }
            if (shapes > 1 || (forcedZero && shapes > 0)) {
                for (int i = 0; i < shapes; i++) {
                    packedBlobs[i].drawnSinceShow = true;
                }
                if (mergeGlass == null) {
                    mergeGlass = factory.create(host, colors);
                    mergeGlass.setLiquidGlassEffectAllowed();
                    mergeGlass.setHeaderGlassLens(true);
                    mergeGlass.setPadding(padding);
                    mergeGlass.setClipToOutline(false);
                    mergeGlass.updateColors();
                }
                mergeGlass.setMergeOptics(preset.opticsAsIs() ? null : preset.roleOptics(optics), preset.chroma);
                mergeGlass.setMergeShapeSmoothness(shapeK, shapes);
                mergeGlass.setMergeShapeMetrics(shapeScale, shapeBevel, shapes);
                mergeGlass.setMergeShapes(packed, shapes, forcedZero ? 0f : k, 0, STRIDE);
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
            if (!blob.placed || isWaitingToEmerge(blob)
                    || blob.view.getVisibility() != View.VISIBLE
                    || blob.rect[2] - blob.rect[0] < 0.5f) {
                continue;
            }
            final float visP = visualPresence(blob);
            if (!GlassMorphMath.shouldIncludeInMerge(visP, blob.transition, blob.targetP)) {
                continue;
            }
            if (!merge && blob.transition && !blob.critical) {
                final Blob p = resolveLivePartner(blob);
                if (p != null && !p.critical && GlassMorphMath.isContainedIn(blob.rect, p.rect)) {
                    continue;
                }
            }
            final float alpha = legacy ? GlassMorphMath.clamp01(visP)
                    : GlassMorphMath.glassAlpha(visP, blob.targetP >= 0.5f, blob.critical);
            if (alpha <= ALPHA_EPSILON) {
                continue;
            }
            setOutlineClipped(blob, outlineClip);
            final BlurredBackgroundDrawable glass = blob.glass;
            final float blurPx = (blob.critical && blob.legacyTime < 0f)
                    ? preset.blur * AndroidUtilities.density * (1f - alpha) : 0f;
            if (blob.critical && blob.legacyTime < 0f && blurPx >= BLUR_EPSILON
                    && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canvas.isHardwareAccelerated()) {
                MaterializeBlurHost hostNode = (MaterializeBlurHost) blob.blurHost;
                if (hostNode == null) {
                    hostNode = new MaterializeBlurHost();
                    blob.blurHost = hostNode;
                }
                blob.drawnSinceShow = true;
                hostNode.draw(canvas, glass, blob.rect, padding, blurPx, alpha);
            } else {
                discardBlurHost(blob);
                blob.drawnSinceShow = true;
                glass.setAlpha(Math.round(255f * alpha));
                drawGlassSubpixel(canvas, glass, blob.rect, padding);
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
        boolean hidAny = false;
        for (int i = 0; i < count; i++) {
            final Blob b0 = blobs[i];
            final boolean wasVis = b0.view.getVisibility() == View.VISIBLE;
            busy |= step(b0, dt);
            if (wasVis && b0.view.getVisibility() != View.VISIBLE) {
                hidAny = true;
            }
        }
        if (hidAny) {
            for (int i = 0; i < count; i++) {
                final Blob b0 = blobs[i];
                if (b0.waitingToAbsorb && b0.delay <= 0f && (!b0.chainedWait || !hasActiveAbsorbingChild(b0))) {
                    busy |= step(b0, dt);
                }
            }
        }
        for (int i = 0; i < count; i++) {
            if (blobs[i].placed) {
                computeRect(blobs[i]);
            }
        }
        for (int i = 0; i < count; i++) {
            apply(blobs[i]);
        }
        if (!busy) {
            for (int i = 0; i < count; i++) {
                if (blobs[i].s[RECOIL] != 0f || blobs[i].s[RECOIL + 1] != 0f) {
                    busy = true;
                    break;
                }
            }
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
        if (blob.view.getVisibility() != View.VISIBLE
                && !blob.transition && !blob.critical && blob.legacyTime < 0f) {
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
                    blob.drawnSinceShow = false;
                    blob.chainedWait = false;
                    blob.view.setVisibility(View.GONE);
                    blob.view.setAlpha(0f);
                    setEnabled(blob, false);
                }
                return false;
            }
            return true;
        }
        boolean moving = false;
        if (blob.pulseTime >= 0f) {
            blob.pulseTime += dt;
            final float[] s = blob.s;
            final float upK = GlassMorphMath.stiffness(GlassMorphMath.PULSE_UP_RESPONSE);
            final float upZ = GlassMorphMath.dampingRatio(GlassMorphMath.PULSE_UP_BOUNCE);
            final float dnK = GlassMorphMath.stiffness(GlassMorphMath.PULSE_DOWN_RESPONSE);
            GlassMorphMath.springStep(s, RISE, 1f, upK, upZ, dt);
            if (blob.pulseTime >= GlassMorphMath.PULSE_DOWN_HEIGHT_DELAY) {
                GlassMorphMath.springStep(s, FH, 0f, dnK,
                        GlassMorphMath.dampingRatio(GlassMorphMath.PULSE_DOWN_HEIGHT_BOUNCE), dt);
            } else if (!GlassMorphMath.atRest(s[FH], s[FH + 1], 1f)) {
                GlassMorphMath.springStep(s, FH, 1f, upK, 1f, dt);
            }
            if (blob.pulseTime >= GlassMorphMath.PULSE_DOWN_WIDTH_DELAY) {
                GlassMorphMath.springStep(s, FW, 0f, dnK,
                        GlassMorphMath.dampingRatio(GlassMorphMath.PULSE_DOWN_WIDTH_BOUNCE), dt);
            } else if (!GlassMorphMath.atRest(s[FW], s[FW + 1], 1f)) {
                GlassMorphMath.springStep(s, FW, 1f, upK, 1f, dt);
            }
            final float psx = GlassMorphMath.pulseScale(s[RISE], s[FW],
                    GlassMorphMath.pulseM(s[W] / AndroidUtilities.density));
            final float psy = GlassMorphMath.pulseScale(s[RISE], s[FH],
                    GlassMorphMath.pulseM(s[H] / AndroidUtilities.density));
            if (blob.pulseTime >= GlassMorphMath.PULSE_DOWN_WIDTH_DELAY
                    && GlassMorphMath.atRest(s[RISE], s[RISE + 1], 1f)
                    && GlassMorphMath.atRest(s[FW], s[FW + 1], 0f)
                    && GlassMorphMath.atRest(s[FH], s[FH + 1], 0f)
                    && Math.abs(psx - 1f) <= SCALE_EPSILON
                    && Math.abs(psy - 1f) <= SCALE_EPSILON) {
                // the same scale 1 as at rest before the pulse
                blob.pulseTime = -1f;
                s[RISE] = s[RISE + 1] = s[FW + 1] = s[FH + 1] = 0f;
                s[FW] = s[FH] = 1f;
            } else {
                moving = true;
            }
        }
        if (!GlassMorphMath.atRest(blob.s[RECOIL], blob.s[RECOIL + 1], 0f)) {
            GlassMorphMath.springStep(blob.s, RECOIL, 0f,
                    GlassMorphMath.stiffness(GlassMorphMath.RECOIL_RESPONSE),
                    GlassMorphMath.dampingRatio(GlassMorphMath.RECOIL_BOUNCE), dt);
            if (GlassMorphMath.atRest(blob.s[RECOIL], blob.s[RECOIL + 1], 0f)) {
                setChannel(blob, RECOIL, 0f);
            } else {
                moving = true;
            }
        }
        if (blob.needsSeedSnap) {
            final float remDt = Math.max(0f, dt - blob.delay);
            blob.delay = Math.max(0f, blob.delay - dt);
            final Blob direct = blob.partner;
            final boolean partnerReady = !blob.chainedWait || direct == null || !direct.placed || direct.targetP < 0.5f
                    || direct.view.getVisibility() != View.VISIBLE
                    || (!isWaitingToEmerge(direct) && direct.s[P] >= CHAIN_RELEASE_PROGRESS);
            if (blob.delay > 0f || !partnerReady) {
                snapSeedToPartner(blob, false);
                blob.needsSeedSnap = true;
                return true;
            }
            snapSeedToPartner(blob, true);
            kickRecoil(resolveLivePartner(blob), GlassMorphMath.RECOIL_BUD_KICK);
            dt = remDt;
            if (dt <= 1e-5f) {
                return true;
            }
        } else if (blob.waitingToAbsorb) {
            final float remDt = Math.max(0f, dt - blob.delay);
            blob.delay = Math.max(0f, blob.delay - dt);
            if (blob.delay > 0f || (blob.chainedWait && hasActiveAbsorbingChild(blob))) {
                return true;
            }
            blob.waitingToAbsorb = false;
            dt = remDt;
            if (dt <= 1e-5f) {
                return true;
            }
        } else if (blob.delay > 0f) {
            blob.delay -= dt;
            if (blob.delay > 0f) {
                return true;
            }
            dt = -blob.delay;
            blob.delay = 0f;
            if (dt <= 1e-5f) {
                return true;
            }
        }
        // the target: its place, or the concentric seed inside the drop it flows into
        layoutRect(blob, b);
        float tw = b[2] - b[0], th = b[3] - b[1];
        float tcx = (b[0] + b[2]) / 2f, tcy = (b[1] + b[3]) / 2f;
        final Blob absorbPartner = (blob.partner != null && blob.targetP == 0f) ? resolveLivePartner(blob) : null;
        if (absorbPartner != null && absorbPartner.placed) {
            drawnRect(absorbPartner, a);
            final float pw = Math.max(1f, absorbPartner.s[W] * absorbPartner.s[MS]);
            final float ph = Math.max(1f, absorbPartner.s[H] * absorbPartner.s[MS]);
            final float baseScale = preset.matchScale;
            final float uni = Math.min(
                    tw > 0f ? Math.min(tw * baseScale, pw) / tw : baseScale,
                    th > 0f ? Math.min(th * baseScale, ph) / th : baseScale);
            tw *= uni;
            th *= uni;
            GlassMorphMath.chainAnchor(a, b, point);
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
        final boolean materializeVanished = blob.critical && blob.targetP == 0f && s[P] <= ALPHA_EPSILON;
        final boolean absorbingHide = blob.transition && blob.targetP == 0f && blob.hideAtRest;
        final float bestMargin = absorbingHide ? liveContainmentMargin(blob, absorbPartner) : -Float.MAX_VALUE;
        boolean absorbedInside = false;
        if (absorbingHide && s[P] <= GlassMorphMath.ABSORB_SEAMLESS_PRESENCE) {
            final float absorbK = GlassMorphMath.mergeK(preset.smoothness * AndroidUtilities.density, s[P]);
            absorbedInside = GlassMorphMath.canFinishAbsorb(s[P], blob.targetP, bestMargin, absorbK, ABSORB_FINISH_PRESENCE);
        }
        final boolean springsAtRest = restPx(s, CX, tcx) && restPx(s, CY, tcy)
                && restPx(s, W, tw) && restPx(s, H, th)
                && GlassMorphMath.atRest(s[P], s[P + 1], blob.targetP)
                && GlassMorphMath.atRest(s[MS], s[MS + 1], blob.targetMs);
        final boolean hasAnchor = absorbPartner != null || resolveRootAnchor(blob) != null;
        final boolean rest = materializeVanished || absorbedInside
                || (springsAtRest && (!absorbingHide || bestMargin >= -0.25f || !hasAnchor));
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
            blob.waitingToAbsorb = false;
            blob.chainedWait = false;
            blob.wasBridged = false;
            discardBlurHost(blob);
            if (blob.hideAtRest && blob.targetP == 0f) {
                // the one GONE rule: only once the drop rests inside its neighbour or has dematerialized
                blob.hideAtRest = false;
                blob.drawnSinceShow = false;
                final Blob receiver = absorbPartner != null ? absorbPartner : resolveRootAnchor(blob);
                if (receiver != null && receiver != blob) {
                    kickRecoil(receiver, GlassMorphMath.RECOIL_COALESCE_KICK);
                }
                relinkDependents(blob, blob.partner);
                blob.partner = null;
                blob.view.setVisibility(View.GONE);
                blob.view.setAlpha(0f);
                setBlur(blob, 0f);
                setEnabled(blob, false);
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
            setEnabled(blob, isBlobInteractive(blob));
        } else if (blob.transition) {
            view.setScaleX((r[2] - r[0]) / lw);
            view.setScaleY((r[3] - r[1]) / lh);
            final float iconA = GlassMorphMath.contentAlpha(visualPresence(blob), blob.targetP >= 0.5f, false)
                    * spatialClearance(blob, Math.min(lw, lh));
            view.setAlpha(iconA);
            setBlur(blob, iconA > ALPHA_EPSILON ? preset.blur * 0.45f * AndroidUtilities.density * (1f - iconA) : 0f);
            setEnabled(blob, isBlobInteractive(blob));
        } else if (blob.critical) {
            view.setScaleX((r[2] - r[0]) / lw);
            view.setScaleY((r[3] - r[1]) / lh);
            final float iconA = GlassMorphMath.contentAlpha(blob.s[P], blob.targetP >= 0.5f, true);
            view.setAlpha(iconA);
            setBlur(blob, iconA > ALPHA_EPSILON ? preset.blur * AndroidUtilities.density * (1f - iconA) : 0f);
            setEnabled(blob, isBlobInteractive(blob));
        } else {
            if (view instanceof GlassMorphTextView) {
                view.setScaleX(blob.s[W] > 0f ? (r[2] - r[0]) / blob.s[W] : 1f);
                view.setScaleY(blob.s[H] > 0f ? (r[3] - r[1]) / blob.s[H] : 1f);
            } else {
                view.setScaleX((r[2] - r[0]) / lw);
                view.setScaleY((r[3] - r[1]) / lh);
            }
            final float p = GlassMorphMath.clamp01(blob.s[P]);
            view.setAlpha(p);
            setBlur(blob, 0f);
            setEnabled(blob, isBlobInteractive(blob));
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
            blob.waitingToAbsorb = false;
            blob.chainedWait = false;
            blob.wasBridged = false;
            if (blob.hideAtRest && blob.targetP == 0f) {
                blob.drawnSinceShow = false;
                blob.view.setVisibility(View.GONE);
                blob.view.setAlpha(0f);
                setEnabled(blob, false);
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
                blob.drawnSinceShow = false;
                blob.view.setVisibility(View.GONE);
                blob.view.setAlpha(0f);
                setEnabled(blob, false);
            }
            settle(blob, show ? 1f : 0f);
            if (placed) {
                apply(blob);
            } else if (show) {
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
            setEnabled(blob, false);
            host.invalidate();
            return true;
        }
        if (legacy) {
            blob.needsSeedSnap = false;
            blob.waitingToAbsorb = false;
            blob.chainedWait = false;
            blob.partner = null;
            blob.transition = false;
            blob.hideAtRest = false;
            blob.delay = 0f;
            blob.targetP = show ? 1f : 0f;
            blob.targetMs = 1f;
            blob.legacyIn = show;
            blob.legacyTime = 0f;
            setEnabled(blob, show && GlassMorphMath.clamp01(blob.s[P]) >= ENABLED_FROM);
            start();
            return true;
        }
        return false;
    }

    private void settle(Blob blob, float presence) {
        blob.pending = false;
        blob.pendingFrom = null;
        blob.pendingDelay = 0f;
        blob.delay = 0f;
        blob.legacyTime = -1f;
        blob.pulseTime = -1f;
        blob.needsSeedSnap = false;
        blob.waitingToAbsorb = false;
        blob.chainedWait = false;
        blob.wasBridged = false;
        if (presence <= 0.001f) {
            blob.drawnSinceShow = false;
        }
        relinkDependents(blob, blob.partner);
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
        setChannel(blob, RECOIL, 0f);
        discardBlurHost(blob);
        blob.s[RISE] = blob.s[RISE + 1] = blob.s[FW + 1] = blob.s[FH + 1] = 0f;
        blob.s[FW] = blob.s[FH] = 1f;
    }

    private void snapSeedToPartner(Blob blob, boolean inheritVelocity) {
        blob.needsSeedSnap = false;
        Blob p = resolveLivePartner(blob);
        if (p == null) {
            p = resolveRootAnchor(blob);
        }
        if (p == null || !p.placed || p.view.getVisibility() != View.VISIBLE || isWaitingToEmerge(p)) {
            snapRect(blob);
            return;
        }
        layoutRect(blob, b);
        final float rw = b[2] - b[0], rh = b[3] - b[1];
        drawnRect(p, a);
        final float pw = Math.max(1f, a[2] - a[0]), ph = Math.max(1f, a[3] - a[1]);
        final float baseScale = preset.matchScale;
        final float uni = Math.min(
                rw > 0f ? Math.min(rw * baseScale, pw) / rw : baseScale,
                rh > 0f ? Math.min(rh * baseScale, ph) / rh : baseScale);
        final float sw = rw * uni, sh = rh * uni;
        GlassMorphMath.emergeSeedAnchor(a, b, Math.min(sw, sh) * 0.5f, GlassMorphMath.SEED_INSET_FACTOR, point);
        setChannel(blob, CX, point[0]);
        setChannel(blob, CY, point[1]);
        setChannel(blob, W, sw);
        setChannel(blob, H, sh);
        setChannel(blob, MS, 1f);
        if (inheritVelocity) {
            final float dx = (b[0] + b[2]) * 0.5f - point[0];
            final float dy = (b[1] + b[3]) * 0.5f - point[1];
            final float len = (float) Math.hypot(dx, dy);
            if (len > 1f) {
                final float ux = dx / len, uy = dy / len;
                final float proj = Math.max(0f, p.s[CX + 1] * ux + p.s[CY + 1] * uy);
                blob.s[CX + 1] = ux * proj;
                blob.s[CY + 1] = uy * proj;
                if (len > 8f) {
                    blob.s[P + 1] = Math.min(4f, proj / len);
                }
            }
        }
    }

    @Nullable
    private Blob resolveLivePartner(Blob blob) {
        Blob cur = blob.partner;
        for (int step = 0; step < MAX && cur != null && cur != blob; step++) {
            if (cur.placed && cur.view.getVisibility() == View.VISIBLE && !isWaitingToEmerge(cur)) {
                return cur;
            }
            cur = cur.partner;
        }
        return null;
    }

    @Nullable
    private Blob resolveRootAnchor(Blob blob) {
        Blob cur = blob.partner;
        for (int step = 0; step < MAX && cur != null && cur != blob; step++) {
            if (cur.placed && cur.view.getVisibility() == View.VISIBLE && !isWaitingToEmerge(cur)
                    && cur.targetP >= 0.5f && !cur.hideAtRest) {
                return cur;
            }
            cur = cur.partner;
        }
        return null;
    }

    @Nullable
    private Blob resolveChainRoot(Blob blob) {
        Blob cur = blob.partner;
        Blob root = null;
        for (int step = 0; step < MAX && cur != null && cur != blob; step++) {
            if (cur.placed && cur.view.getVisibility() == View.VISIBLE && !isWaitingToEmerge(cur)) {
                root = cur;
                if (cur.partner == null) {
                    return cur;
                }
            }
            cur = cur.partner;
        }
        return root;
    }

    private static float distanceToSpine(float px, float py, float l, float t, float r, float bt) {
        final float ocx = (l + r) * 0.5f, ocy = (t + bt) * 0.5f;
        final float ohw = Math.max(0f, (r - l) * 0.5f), ohh = Math.max(0f, (bt - t) * 0.5f);
        final float or = Math.min(ohw, ohh);
        final float sx = ohw - or, sy = ohh - or;
        final float qx = Math.max(ocx - sx, Math.min(ocx + sx, px));
        final float qy = Math.max(ocy - sy, Math.min(ocy + sy, py));
        return (float) Math.hypot(px - qx, py - qy);
    }

    private static float minorLayoutSize(Blob blob) {
        final View v = blob.view;
        return Math.max(0f, Math.min(v.getRight() - v.getLeft(), v.getBottom() - v.getTop()));
    }

    private float receiverMask(Blob other, float otherSizePx, Blob receiver, Blob anchor) {
        computeRect(receiver);
        final float rl = receiver.rect[0], rt = receiver.rect[1], rr = receiver.rect[2], rb = receiver.rect[3];
        final float recvLive = Math.max(0f, Math.min(rr - rl, rb - rt));
        final float dist = distanceToSpine(other.s[CX], other.s[CY], rl, rt, rr, rb);
        final float start = GlassMorphMath.NEIGHBOR_MASK_START * recvLive;
        final float endFactor = receiver == anchor
                ? GlassMorphMath.ANCHOR_CLEAR_START : GlassMorphMath.NEIGHBOR_CLEAR_START;
        final float end = Math.max(start + 1e-3f, endFactor * Math.max(otherSizePx, recvLive));
        return GlassMorphMath.smoothstep(start, end, dist);
    }

    private float spatialClearance(Blob blob, float blobSizePx) {
        final Blob anchor = resolveChainRoot(blob);
        if (anchor == null || !anchor.placed || blobSizePx <= 0f) {
            return 1f;
        }
        computeRect(anchor);
        final float al = anchor.rect[0], at = anchor.rect[1], ar = anchor.rect[2], ab = anchor.rect[3];
        final float anchorLive = Math.max(0f, Math.min(ar - al, ab - at));
        final float selfCx = blob.s[CX], selfCy = blob.s[CY];
        final float anchorClear = GlassMorphMath.anchorClearance(
                distanceToSpine(selfCx, selfCy, al, at, ar, ab), blobSizePx, anchorLive);
        if (anchorClear <= 0f) {
            return 0f;
        }
        final View av = anchor.view;
        final float all = av.getLeft(), alt = av.getTop(), alr = av.getRight(), alb = av.getBottom();
        final View bv = blob.view;
        final float selfRestDist = distanceToSpine(
                (bv.getLeft() + bv.getRight()) * 0.5f, (bv.getTop() + bv.getBottom()) * 0.5f, all, alt, alr, alb);
        final int selfIdx = indexOf(blob);
        float minNeighborClear = 1f;
        for (int i = 0; i < count; i++) {
            final Blob other = blobs[i];
            if (other == blob || other == anchor || !other.placed || other.critical
                    || other.view.getVisibility() != View.VISIBLE || isWaitingToEmerge(other)) {
                continue;
            }
            final float otherSize = minorLayoutSize(other);
            final boolean otherSettled = !other.transition && other.legacyTime < 0f && other.s[P] > ALPHA_EPSILON;
            if (!otherSettled) {
                if (resolveChainRoot(other) != anchor) {
                    continue;
                }
                final View ov = other.view;
                final float otherRestDist = distanceToSpine(
                        (ov.getLeft() + ov.getRight()) * 0.5f, (ov.getTop() + ov.getBottom()) * 0.5f, all, alt, alr, alb);
                final boolean higherPriority = otherRestDist < selfRestDist - 1f
                        || (Math.abs(otherRestDist - selfRestDist) <= 1f
                        && (otherSize > blobSizePx + 0.5f
                        || (Math.abs(otherSize - blobSizePx) <= 0.5f && i < selfIdx)));
                if (!higherPriority) {
                    continue;
                }
                if (!GlassMorphMath.shouldIncludeInMerge(visualPresence(other), other.transition, other.targetP)) {
                    continue;
                }
            }
            final float distToOther = (float) Math.hypot(selfCx - other.s[CX], selfCy - other.s[CY]);
            final float pairSize = 0.5f * (blobSizePx + otherSize);
            final float mask;
            if (otherSettled) {
                mask = 1f;
            } else {
                Blob primary = resolveLivePartner(other);
                if (primary == null) {
                    primary = anchor;
                }
                final float mPrim = receiverMask(other, otherSize, primary, anchor);
                final Blob root = resolveRootAnchor(other);
                if (root == null || root == primary) {
                    mask = mPrim;
                } else {
                    final float mRoot = receiverMask(other, otherSize, root, anchor);
                    computeRect(primary);
                    final float primLive = Math.max(0f,
                            Math.min(primary.rect[2] - primary.rect[0], primary.rect[3] - primary.rect[1]));
                    computeRect(root);
                    final float rl = root.rect[0], rt = root.rect[1], rr = root.rect[2], rb = root.rect[3];
                    final float rootLive = Math.max(0f, Math.min(rr - rl, rb - rt));
                    final float pStart = Math.max(0f, 0.5f * (rootLive - primLive));
                    final float pEndFactor = root == anchor
                            ? GlassMorphMath.ANCHOR_CLEAR_START : GlassMorphMath.NEIGHBOR_CLEAR_START;
                    final float pEnd = Math.max(pStart + 1e-3f,
                            pEndFactor * Math.max(minorLayoutSize(primary), rootLive));
                    final float pMask = GlassMorphMath.smoothstep(pStart, pEnd,
                            distanceToSpine(primary.s[CX], primary.s[CY], rl, rt, rr, rb));
                    mask = GlassMorphMath.blendReceiverMask(mPrim, mRoot, pMask);
                }
            }
            minNeighborClear = Math.min(minNeighborClear,
                    GlassMorphMath.neighborClearance(distToOther, pairSize, mask));
        }
        return anchorClear * minNeighborClear;
    }

    private static boolean isWaitingToEmerge(Blob blob) {
        return blob.transition && blob.targetP == 1f && (blob.needsSeedSnap || blob.delay > 0f);
    }

    private static boolean isWaitingToAbsorb(Blob blob) {
        return blob.transition && blob.targetP == 0f && (blob.waitingToAbsorb || blob.delay > 0f);
    }

    private static boolean partnerChainContains(@Nullable Blob start, Blob needle) {
        Blob cur = start;
        for (int step = 0; step < MAX && cur != null; step++) {
            if (cur == needle) {
                return true;
            }
            cur = cur.partner;
        }
        return false;
    }

    private void relinkDependents(Blob removed, @Nullable Blob replacement) {
        final Blob next = replacement == removed ? null : replacement;
        for (int i = 0; i < count; i++) {
            final Blob other = blobs[i];
            if (other != removed && other.partner == removed) {
                other.partner = (next == other || (next != null && partnerChainContains(next, other))) ? null : next;
            }
        }
    }

    private boolean hasActiveAbsorbingChild(Blob parent) {
        for (int i = 0; i < count; i++) {
            final Blob child = blobs[i];
            if (child != parent && child.placed && child.view.getVisibility() == View.VISIBLE
                    && child.transition && child.targetP == 0f && child.partner == parent
                    && !partnerChainContains(parent, child)) {
                return true;
            }
        }
        return false;
    }

    private boolean isMergeCandidate(Blob blob) {
        return blob.placed && !blob.critical && !isWaitingToEmerge(blob)
                && blob.view.getVisibility() == View.VISIBLE
                && blob.rect[2] - blob.rect[0] >= 0.5f
                && GlassMorphMath.shouldIncludeInMerge(visualPresence(blob), blob.transition, blob.targetP);
    }

    private void relinkForAbsorb(Blob blob, @Nullable Blob target) {
        if (target != null && target != blob && !partnerChainContains(target, blob)) {
            blob.partner = target;
        }
    }

    private float liveContainmentMargin(Blob blob, @Nullable Blob preferred) {
        if (!blob.placed) {
            return -Float.MAX_VALUE;
        }
        computeRect(blob);
        float best = -Float.MAX_VALUE;
        final Blob primary = (preferred != null && preferred != blob && preferred.placed
                && preferred.view.getVisibility() == View.VISIBLE && !isWaitingToEmerge(preferred))
                ? preferred : resolveLivePartner(blob);
        if (primary != null && primary.placed) {
            drawnRect(primary, a);
            best = Math.max(best, GlassMorphMath.containmentMargin(blob.rect, a));
        }
        final Blob root = resolveRootAnchor(blob);
        if (root != null && root != primary && root.placed) {
            drawnRect(root, a);
            best = Math.max(best, GlassMorphMath.containmentMargin(blob.rect, a));
        }
        return best;
    }

    private float visualPresence(Blob blob) {
        if (!(blob.transition && blob.targetP == 0f && blob.hideAtRest) || isWaitingToAbsorb(blob)) {
            return blob.s[P];
        }
        Blob anchor = resolveLivePartner(blob);
        if (anchor == null) {
            anchor = resolveRootAnchor(blob);
        }
        if (anchor == null || !anchor.placed) {
            return blob.s[P];
        }
        computeRect(blob);
        drawnRect(anchor, a);
        if (GlassMorphMath.isContainedIn(blob.rect, a)) {
            return blob.s[P];
        }
        layoutRect(blob, b);
        GlassMorphMath.chainAnchor(a, b, point);
        final float dist = (float) Math.hypot(blob.s[CX] - point[0], blob.s[CY] - point[1]);
        final float restDist = (float) Math.hypot((b[0] + b[2]) * 0.5f - point[0], (b[1] + b[3]) * 0.5f - point[1]);
        return GlassMorphMath.absorbVisualPresence(blob.s[P], dist, restDist);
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
        final float recoilScale = 1f + s[RECOIL];
        w *= recoilScale;
        h *= recoilScale;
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
        return Math.abs(s[channel] - target) <= 0.15f && Math.abs(s[channel + 1]) <= 1.0f;
    }

    private void setBlur(Blob blob, float radius) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return;
        }
        if (radius < BLUR_EPSILON) {
            radius = 0f;
        }
        final float step = radius < 2f ? 0.05f : 0.2f;
        if (Math.abs(blob.blur - radius) < step && (radius == 0f) == (blob.blur == 0f)) {
            return;
        }
        blob.blur = radius;
        blob.view.setRenderEffect(radius == 0f ? null : RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL));
    }

    private static void setEnabled(Blob blob, boolean enabled) {
        final View view = blob.view;
        if (!enabled) {
            if (view.isClickable()) {
                blob.restoreClickable = true;
            }
            if (blob.enabled || view.isEnabled()) {
                view.setEnabled(false);
            }
            if (view.isClickable()) {
                view.setClickable(false);
            }
            if (blob.enabled) {
                view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            }
            blob.enabled = false;
        } else {
            if (!blob.enabled || !view.isEnabled()) {
                view.setEnabled(true);
            }
            if (blob.restoreClickable && !view.isClickable()) {
                view.setClickable(true);
            }
            if (!blob.enabled) {
                view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
            }
            blob.enabled = true;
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

    private static void drawGlassSubpixel(Canvas canvas, BlurredBackgroundDrawable glass, float[] rect, int padding) {
        final float l = rect[0], t = rect[1], r = rect[2], bt = rect[3];
        final int il = Math.round(l), it = Math.round(t);
        final int ir = Math.max(il + 1, Math.round(r)), ib = Math.max(it + 1, Math.round(bt));
        final float w = r - l, h = bt - t;
        final float bw = ir - il, bh = ib - it;
        final float sx = bw > 0f ? w / bw : 1f, sy = bh > 0f ? h / bh : 1f;
        final float dx = (l + r) * 0.5f - (il + ir) * 0.5f;
        final float dy = (t + bt) * 0.5f - (it + ib) * 0.5f;
        final float bcx = (il + ir) * 0.5f, bcy = (it + ib) * 0.5f;
        final float maxR = Math.min(bw, bh) * 0.5f;
        glass.setRadius(Math.min(rect[4] / Math.max(Math.min(sx, sy), 1e-4f), maxR));
        glass.setBounds(il - padding, it - padding, ir + padding, ib + padding);
        if (Math.abs(dx) > 1e-4f || Math.abs(dy) > 1e-4f || Math.abs(sx - 1f) > 1e-3f || Math.abs(sy - 1f) > 1e-3f) {
            canvas.save();
            canvas.translate(dx, dy);
            canvas.scale(sx, sy, bcx, bcy);
            glass.draw(canvas);
            canvas.restore();
        } else {
            glass.draw(canvas);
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
            final float step = blurPx < 2f ? 0.05f : 0.2f;
            if (Math.abs(lastBlur - blurPx) >= step) {
                lastBlur = blurPx;
                node.setRenderEffect(RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.DECAL));
            }
            glass.setAlpha(255);
            final Canvas c = node.beginRecording();
            c.translate(-nodeL, -nodeT);
            drawGlassSubpixel(c, glass, rect, padding);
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

    private void kickRecoil(@Nullable Blob blob, float velocity) {
        if (blob == null || legacy || !LiquidGlassTuning.motionEnabled()) {
            return;
        }
        blob.s[RECOIL + 1] = Math.max(-2.2f, Math.min(2.2f, blob.s[RECOIL + 1] + velocity));
        start();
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
