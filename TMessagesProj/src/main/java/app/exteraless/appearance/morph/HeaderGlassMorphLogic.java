package app.exteraless.appearance.morph;

import java.util.Arrays;

/**
 * Pure-Java physics, state-machine, and cluster packing logic for {@link HeaderGlassMorphController} and
 * {@link GlassPressDriver}. Zero Android imports so every invariant runs in standalone JUnit 4 tests.
 * <p>
 * Reuses {@link GlassMorphMath} 1:1 (Phase 1 golden reference): soft tactile press ({@code 0.28s / 0.86} on unscaled
 * {@code rawDt}), single interruptible master-spring Action Mode fan ({@code fanStiffness/fanDamping} open,
 * {@code fanCloseStiffness/fanCloseDamping} close clamped at {@code t = 0}), dynamic ghost-slot swaps, and split
 * Left/Right {@code MERGE_MAX = 6} packing with {@link GlassMorphMath#shouldKeepMergeSession} hysteresis.
 */
public final class HeaderGlassMorphLogic {

    private HeaderGlassMorphLogic() {
    }

    /** Normal header pill slot indices. */
    public static final int SLOT_BACK = 0, SLOT_TITLE = 1, SLOT_MENU = 2, NORMAL_SLOTS = 3;
    /** Maximum Action Mode pill press channels tracked simultaneously. */
    public static final int MAX_AM_PRESS = 10;
    /** Total press channels (3 normal + 10 Action Mode). */
    public static final int TOTAL_PRESS_SLOTS = NORMAL_SLOTS + MAX_AM_PRESS;
    /** Maximum Action Mode right-cluster slots tracked (live + absorbing ghosts). */
    public static final int MAX_AM_SLOTS = 12;
    /** Hard per-cluster merge shader shape budget matching {@code LiquidGlassEffect.MERGE_MAX}. */
    public static final int MERGE_MAX = 6;
    /** Extended shape stride matching {@code LiquidGlassEffect.MERGE_STRIDE_EXT}. */
    public static final int MERGE_STRIDE_EXT = 16;
    /** Header optical role matching {@link GlassMorphScene#ROLE_HEADER}. */
    public static final int ROLE_HEADER = 1;
    /** Maximum wide-pill press scale delta for ActionBar title/menu capsules and search fields. */
    public static final float WIDE_PILL_MAX_DELTA = 0.032f;
    public static final float SEARCH_FIELD_MAX_DELTA = 0.015f;
    /** Starting circular scale when materializing an anchor pill with no normal-mode counterpart. */
    public static final float ABSENT_ANCHOR_START_SCALE = 0.72f;
    /** Dynamic single/pair Action Mode swap spring stiffness scale (sandbox-matched ~350-370 ms liquid flow). */
    public static final float DYNAMIC_SWAP_STIFFNESS_SCALE = 0.48f;
    /** Dynamic ghost retraction spring stiffness & damping calibrated 1:1 with emerge (~350-367 ms both ways). */
    public static final float DYNAMIC_GHOST_STIFFNESS_SCALE = 0.36f;
    public static final float DYNAMIC_GHOST_DAMPING = 0.88f;
    /** Subtle radial glass breath impulse (~+2.2% swell) when swapping icons in place inside a solid pill. */
    public static final float REPLACED_SWAP_RECOIL_KICK = 0.95f;
    /** Opposing icon micro-scale floor and peak optical defocus (dp, API 31+) during in-place icon swaps. */
    public static final float REPLACED_ICON_MIN_SCALE = 0.82f;
    public static final float REPLACED_ICON_MAX_BLUR_DP = 3.5f;
    /** Minimum stabilized button count for Action Mode horizontal margin calculation (0 px jump on 1..5 swaps). */
    public static final int STABLE_ACTION_MODE_ITEMS = 5;
    /** Gentle radial breath impulse when normal menu pill width changes appreciably. */
    public static final float MENU_WIDTH_RECOIL_KICK = GlassMorphMath.RECOIL_BUD_KICK * 0.72f;
    /** Velocity cap matching {@link GlassMorphScene} radial recoil safety ceiling. */
    public static final float MAX_RECOIL_VELOCITY = 2.2f;
    /** Sub-frame clamp upper bound (30 fps floor) applied after durationScale normalization. */
    public static final float MAX_STEP_DT = 1f / 30f;

    /** Clamps an unclamped frame delta (seconds) for unscaled tactile press springs. */
    public static float clampRawDt(float frameDtSec) {
        if (!Float.isFinite(frameDtSec) || frameDtSec <= 0f) {
            return 0f;
        }
        return Math.min(frameDtSec, MAX_STEP_DT);
    }

    /**
     * Normalizes an unclamped frame delta by {@code ValueAnimator.getDurationScale()} <em>before</em> clamping to
     * {@link #MAX_STEP_DT} (invariant from RG e4491f279 so slow-mo never blows up or stalls).
     */
    public static float normalizeMorphDt(float frameDtSec, float durationScale) {
        if (!Float.isFinite(frameDtSec) || frameDtSec <= 0f) {
            return 0f;
        }
        final float scaled = (Float.isFinite(durationScale) && durationScale > 0f)
                ? (frameDtSec / durationScale)
                : frameDtSec;
        return Math.min(Math.max(0f, scaled), MAX_STEP_DT);
    }

    /**
     * Computes uniform glass pill press scale: circular buttons lift up to {@code +8%}
     * ({@link GlassMorphMath#PRESS_SCALE_DELTA}); wide capsules scale proportionally gentler capped at
     * {@code maxWideDelta} so wide bars never distort text or clip outside tight padding.
     */
    public static float scaleForPill(float level, float widthPx, float heightPx, float maxWideDelta) {
        if (!Float.isFinite(level) || level <= 0f
                || !Float.isFinite(widthPx) || widthPx <= 0f
                || !Float.isFinite(heightPx) || heightPx <= 0f) {
            return 1f;
        }
        final float safeWide = (Float.isFinite(maxWideDelta) && maxWideDelta > 0f)
                ? Math.min(GlassMorphMath.PRESS_SCALE_DELTA, maxWideDelta)
                : WIDE_PILL_MAX_DELTA;
        final float delta;
        if (widthPx <= heightPx * 1.15f) {
            delta = GlassMorphMath.PRESS_SCALE_DELTA;
        } else {
            final float ratioScaled = GlassMorphMath.PRESS_SCALE_DELTA * (heightPx / widthPx) * 1.35f;
            delta = Math.min(safeWide, Math.max(safeWide * 0.5f, ratioScaled));
        }
        return 1f + delta * level;
    }

    /** Optical elastic press progress strictly proportional to the smoothed press spring channel. */
    public static float elasticPressProgress(float level) {
        if (!Float.isFinite(level) || level <= 0f) {
            return 0f;
        }
        return GlassMorphMath.clamp01(level) * 0.85f;
    }

    /** Smooth crossfade alpha for normal {@code menu} content while Action Mode opens/closes. */
    public static float normalMenuContentAlpha(float amFactor) {
        return 1f - GlassMorphMath.smoothstep(0f, 0.38f, GlassMorphMath.clamp01(amFactor));
    }

    /** Swift crossfade for normal chat title/subtitle/avatar (open 0..0.30; close returns only in 0.45..0). */
    public static float normalHeaderFadeOut(float amFactor) {
        return normalHeaderFadeOut(amFactor, false);
    }

    /**
     * Staggered normal-header visibility curve ({@code 1 -> 0} on open in {@code 0..0.30}; {@code 0 -> 1} on close
     * strictly after {@code 0.45..0} so returning chat title & avatar never collide with departing Action Mode pills).
     */
    public static float normalHeaderFadeOut(float amFactor, boolean closing) {
        final float u = GlassMorphMath.clamp01(amFactor);
        return closing
                ? (1f - GlassMorphMath.smoothstep(0f, 0.45f, u))
                : (1f - GlassMorphMath.smoothstep(0f, 0.30f, u));
    }

    /**
     * Staggered right-button phase for {@code absent-anchor} headers (e.g. {@code ChatActivity} with avatar on right):
     * stays {@code 0} while header clears on open ({@code 0.25..1.0}) and exits completely by {@code t = 0.50} on close
     * ({@code 1.0..0.50}), leaving a clean non-overlapping deadband {@code [0.45, 0.50]} before the header returns.
     */
    public static float absentAnchorPhase(float amFactor, boolean closing) {
        final float u = GlassMorphMath.clamp01(amFactor);
        return closing
                ? GlassMorphMath.clamp01((u - 0.50f) / 0.50f)
                : GlassMorphMath.clamp01((u - 0.25f) / 0.75f);
    }

    /** Outgoing icon alpha during an in-place {@code replacedSwap} crossfade ({@code 1 -> 0} over {@code p in [0, 0.44]}). */
    public static float replacedOutgoingIconAlpha(float p) {
        return 1f - GlassMorphMath.smoothstep(0f, 0.44f, GlassMorphMath.clamp01(p));
    }

    /** Incoming icon alpha during an in-place {@code replacedSwap} crossfade ({@code 0 -> 1} over {@code p in [0.04, 0.52]}). */
    public static float replacedIncomingIconAlpha(float p) {
        return GlassMorphMath.smoothstep(0.04f, 0.52f, GlassMorphMath.clamp01(p));
    }

    /** Outgoing icon micro-scale during {@code replacedSwap} ({@code 1.0 -> 0.82} as it dissolves into glass). */
    public static float replacedOutgoingIconScale(float p) {
        return GlassMorphMath.lerp(1f, REPLACED_ICON_MIN_SCALE,
                GlassMorphMath.smoothstep(0f, 0.44f, GlassMorphMath.clamp01(p)));
    }

    /** Incoming icon micro-scale during {@code replacedSwap} ({@code 0.82 -> 1.0} as it crystallizes out of glass). */
    public static float replacedIncomingIconScale(float p) {
        return GlassMorphMath.lerp(REPLACED_ICON_MIN_SCALE, 1f,
                GlassMorphMath.smoothstep(0.04f, 0.58f, GlassMorphMath.clamp01(p)));
    }

    /** Outgoing icon optical defocus (dp, API 31+) during {@code replacedSwap} ({@code 0 -> 3.5 dp}). */
    public static float replacedOutgoingIconBlurDp(float p) {
        return REPLACED_ICON_MAX_BLUR_DP * GlassMorphMath.smoothstep(0f, 0.44f, GlassMorphMath.clamp01(p));
    }

    /** Incoming icon optical defocus (dp, API 31+) during {@code replacedSwap} ({@code 3.5 -> 0 dp}). */
    public static float replacedIncomingIconBlurDp(float p) {
        return REPLACED_ICON_MAX_BLUR_DP * (1f - GlassMorphMath.smoothstep(0.04f, 0.58f, GlassMorphMath.clamp01(p)));
    }

    /**
     * Smooth Phase-1-matched icon visibility curve for dynamic emerging & absorbing drops: strictly {@code 0} while
     * overlapping the anchor's icon body ({@code dist <= 0.55 * diam}), then smoothly ramps across {@code p in [0.22, 0.90]}
     * with zero Frame-0 drop on hide and zero final-frame pop on appear.
     */
    public static float dynamicDropIconAlpha(float p, float distToAnchor, float diam) {
        return GlassMorphMath.smoothstep(0.22f, 0.90f, GlassMorphMath.clamp01(p))
                * GlassMorphMath.fanAnchorClearance(distToAnchor, diam);
    }

    /** Optical bevel width (px) matching {@code LiquidGlassOptics.bevel} 1:1 with standalone {@code actionModePills}. */
    public static float opticalBevelPx(float minSidePx, float density, float thicknessSettingDp) {
        final float d = (Float.isFinite(density) && density > 1f) ? density : 1f;
        final float side = (Float.isFinite(minSidePx) && minSidePx > 1f) ? minSidePx : 1f;
        final float thick = (Float.isFinite(thicknessSettingDp) && thicknessSettingDp > 0f) ? thicknessSettingDp : 11f;
        final float width = Math.max(6f, Math.min(15f, (side / d) * 0.18f * thick / 11f)) * d;
        return Math.max(Math.min(width, 0.45f * side), 1f);
    }

    /** Smooth crossfade alpha for the Action Mode right anchor icon when morphing from normal {@code menu}. */
    public static float actionModeAnchorAlpha(float amFactor, boolean hasNormalMenuAnchor) {
        final float u = GlassMorphMath.clamp01(amFactor);
        return hasNormalMenuAnchor ? GlassMorphMath.smoothstep(0.35f, 0.85f, u) : GlassMorphMath.smoothstep(0.15f, 0.75f, u);
    }

    /** Uniform circular scale for an anchor pill materializing in place when no normal-mode pill backs it. */
    public static float absentAnchorScale(float progress) {
        return GlassMorphMath.lerp(ABSENT_ANCHOR_START_SCALE, 1f, GlassMorphMath.clamp01(progress));
    }

    /** True when two fan-driven seeds sit submerged together at {@code t ~ 0} (suppresses frame-0 stub, RG 4eaba77a8). */
    public static boolean isSubmergedFanPair(boolean aFan, float aP, boolean bFan, float bP, boolean contained) {
        return contained || (aFan && bFan && aP <= 0.02f && bP <= 0.02f);
    }

    /**
     * Lead travel curve for an emerging liquid drop ({@code C1} monotonic on {@code [0..1]}): center separation
     * leads radius inflation so daylight opens around {@code p ~ 0.48..0.52} even on tight {@code 4..6dp} ActionBar gaps.
     */
    public static float dropTravelU(float p) {
        final float u = GlassMorphMath.clamp01(p);
        return 1f - (float) Math.pow(1f - u, 1.65);
    }

    /**
     * Delayed radius growth curve ({@code seedScale -> 1.0}) lagging behind {@link #dropTravelU(float)} so an emerging
     * drop starts visibly smaller ({@code ~0.58-0.60x}), forms a true concave hourglass waist across {@code p ~ 0.45..0.68},
     * and blooms smoothly to {@code 1.00x} after pinch-off.
     */
    public static float dropRadiusScale(float p, float seedScale) {
        final float u = GlassMorphMath.clamp01(p);
        final float s = Math.max(0.25f, Math.min(1f, seedScale));
        final float grow = u * u * (0.45f + 0.55f * u);
        return GlassMorphMath.lerp(s, 1f, grow);
    }

    /**
     * Left Action Mode companion ({@code counter} / {@code close}) progress from {@code fanT}:
     * on open uses {@link GlassMorphMath#fanProgress(float, float)}; on close accelerates retraction so the companion
     * finishes submerging into {@code ←} by {@code fanT = 0.45} (before the chat title begins returning at {@code 0.45..0}),
     * eliminating both {@code mergeGlassLeft} linger on {@code ←} and counter-over-title overlap.
     */
    public static float leftCompanionProgress(float fanT, boolean closing) {
        final float t = GlassMorphMath.clamp01(fanT);
        if (!closing) {
            return GlassMorphMath.fanProgress(t, 1f);
        }
        return GlassMorphMath.clamp01((t - 0.45f) / 0.55f);
    }

    /**
     * Pure-Java equivalent of {@code AndroidUtilities.dp(float)} ({@code ceil(dp * density)}).
     */
    private static int dpPx(float dp, float density) {
        if (!Float.isFinite(dp) || dp == 0f) {
            return 0;
        }
        final float d = (Float.isFinite(density) && density > 0f) ? density : 1f;
        return (int) Math.ceil(dp * d);
    }

    /**
     * Computes stable Action Mode horizontal item margin (px) so 1..5 buttons always share the exact same pitch
     * ({@code Δmargin == 0 px} on stationary {@code ↪}/{@code 🗑}/{@code ⋮} across {@code 1 ↔ 2 ↔ 3} swaps), while
     * preserving the {@code dp(130)} left/right reserve required by {@code DialogsActivity} ({@code 360 dp}) and
     * {@code SearchViewPager} ({@code 390 dp}) {@code NumberTextView} counter pills.
     */
    public static int actionModeItemMarginPx(int widthPx, int itemCount, int itemsWidthPx, float density) {
        final float d = (Float.isFinite(density) && density > 0f) ? density : 1f;
        final int dp5 = dpPx(5f, d);
        if (itemCount <= 0) {
            return -dp5;
        }
        final int dp10 = dpPx(10f, d);
        final int dp130 = dpPx(130f, d);
        final int safeWidth = Math.max(dpPx(48f, d) * itemCount, itemsWidthPx);
        final int stableItems = Math.max(itemCount, STABLE_ACTION_MODE_ITEMS);
        final int avgItemW = safeWidth / itemCount;
        final int stableWidth = safeWidth + (stableItems - itemCount) * avgItemW;
        final int spare = widthPx - dp130 - (stableWidth - stableItems * dp10);
        return -dp5 + Math.max(0, Math.min(dp5, spare / (stableItems * 2)));
    }

    /**
     * Gap-adaptive smooth-union bridge radius (px) for real-world header pairs whose resting gap ({@code 4..6dp} in
     * 4-5 button {@code ChatActivity} Action Mode rows or left {@code [← 1]}) is tighter than the Phase 1 sandbox
     * {@code 10dp} gap. Paired with {@link #dropTravelU} and {@link #dropRadiusScale}, forms an expressive concave
     * hourglass waist across {@code p ~ 0.48..0.68} and cleanly pinches off at {@code p ~ 0.72..0.78}.
     */
    public static float pairBridgeRadius(float smoothPx, float p, float gapPx, float restGapPx) {
        final float u = GlassMorphMath.clamp01(p);
        if (smoothPx <= 0f || u <= 0f || u >= 0.84f) {
            return 0f;
        }
        final float cappedRestGap = Math.max(0f, Math.min(restGapPx, smoothPx * 0.75f));
        final float refGap = Math.max(1f, smoothPx * 0.50f);
        final float tightRatio = Math.max(0.20f, Math.min(1f, cappedRestGap / refGap));
        final float effSmooth = smoothPx * GlassMorphMath.lerp(0.70f, 0.98f, tightRatio);
        final float reachHi = Math.max(effSmooth * 0.62f, cappedRestGap * 1.45f);
        final float reachLo = reachHi - effSmooth * 0.36f;
        final float rise = GlassMorphMath.smoothstep(0f, 0.08f, u);
        final float relStart = GlassMorphMath.lerp(0.65f, 0.71f, tightRatio);
        final float relEnd = GlassMorphMath.lerp(0.79f, 0.835f, tightRatio);
        final float release = 1f - GlassMorphMath.smoothstep(relStart, relEnd, u);
        final float reach = GlassMorphMath.smoothstep(reachHi, reachLo, gapPx);
        return Math.max(0f, effSmooth * rise * release * reach);
    }

    /**
     * Reusable multi-slot tactile press spring bank ({@link GlassMorphMath#pressStep}) with quick-tap
     * {@link GlassMorphMath#PRESS_MIN_TAP_LEVEL} latch and clean zero-spin rest settlement.
     */
    public static final class PressState {
        private final int capacity;
        private final float[] state;
        private final float[] target;
        private final boolean[] pendingRelease;

        public PressState(int capacity) {
            this.capacity = Math.max(1, capacity);
            this.state = new float[this.capacity * 2];
            this.target = new float[this.capacity];
            this.pendingRelease = new boolean[this.capacity];
        }

        public int capacity() {
            return capacity;
        }

        public void setPressed(int slot, boolean pressed) {
            if (slot < 0 || slot >= capacity) {
                return;
            }
            if (pressed) {
                pendingRelease[slot] = false;
                target[slot] = 1f;
            } else {
                final float cur = state[slot * 2];
                if (target[slot] > 0.5f && cur < GlassMorphMath.PRESS_MIN_TAP_LEVEL) {
                    pendingRelease[slot] = true;
                } else {
                    pendingRelease[slot] = false;
                    target[slot] = 0f;
                }
            }
        }

        /** Immediately releases a slot without waiting for {@code PRESS_MIN_TAP_LEVEL} (e.g. pass-through return false). */
        public void releaseImmediate(int slot) {
            if (slot < 0 || slot >= capacity) {
                return;
            }
            pendingRelease[slot] = false;
            target[slot] = 0f;
        }

        /** Releases every pressed slot cleanly (animated release if lifted, or instant if below latch threshold). */
        public void releaseAll(boolean immediate) {
            for (int i = 0; i < capacity; i++) {
                if (immediate) {
                    pendingRelease[i] = false;
                    target[i] = 0f;
                } else if (target[i] > 0.5f) {
                    setPressed(i, false);
                }
            }
        }

        /** Snaps every slot immediately to 0 with zero velocity (on pause/detach/visibility loss). */
        public void reset() {
            Arrays.fill(state, 0f);
            Arrays.fill(target, 0f);
            Arrays.fill(pendingRelease, false);
        }

        public void resetSlot(int slot) {
            if (slot < 0 || slot >= capacity) {
                return;
            }
            state[slot * 2] = 0f;
            state[slot * 2 + 1] = 0f;
            target[slot] = 0f;
            pendingRelease[slot] = false;
        }

        public float level(int slot) {
            if (slot < 0 || slot >= capacity) {
                return 0f;
            }
            return Math.max(0f, state[slot * 2]);
        }

        public boolean isTargetPressed(int slot) {
            return slot >= 0 && slot < capacity && target[slot] > 0.5f;
        }

        public boolean isAnimating() {
            for (int i = 0; i < capacity; i++) {
                final int o = i * 2;
                if (target[i] > 0.5f || pendingRelease[i]
                        || !GlassMorphMath.atRest(state[o], state[o + 1], 0f)) {
                    return true;
                }
            }
            return false;
        }

        /** Steps every active press channel by unscaled {@code rawDt}. Returns true if another frame is needed. */
        public boolean step(float rawDt) {
            final float dt = clampRawDt(rawDt);
            boolean alive = false;
            for (int i = 0; i < capacity; i++) {
                final int o = i * 2;
                if (target[i] <= 0.5f && !pendingRelease[i]
                        && GlassMorphMath.atRest(state[o], state[o + 1], 0f)) {
                    state[o] = 0f;
                    state[o + 1] = 0f;
                    continue;
                }
                if (dt > 0f) {
                    GlassMorphMath.pressStep(state, o, target[i], dt);
                }
                if (pendingRelease[i] && state[o] >= GlassMorphMath.PRESS_MIN_TAP_LEVEL) {
                    pendingRelease[i] = false;
                    target[i] = 0f;
                }
                if (target[i] <= 0.5f && !pendingRelease[i]
                        && GlassMorphMath.atRest(state[o], state[o + 1], 0f)) {
                    state[o] = 0f;
                    state[o + 1] = 0f;
                } else {
                    alive = true;
                }
            }
            return alive;
        }
    }

    /**
     * Radial surface-tension recoil spring bank for normal header pills ({@code back}, {@code title}, {@code menu}).
     * Zeroes residual state inside {@code atRest} branches so {@code Choreographer} never spins.
     */
    public static final class RecoilBank {
        private final int capacity;
        private final float[] state;

        public RecoilBank(int capacity) {
            this.capacity = Math.max(1, capacity);
            this.state = new float[this.capacity * 2];
        }

        public void kick(int slot, float velocityKick) {
            if (slot < 0 || slot >= capacity || !Float.isFinite(velocityKick)) {
                return;
            }
            final int vIdx = slot * 2 + 1;
            state[vIdx] = Math.min(MAX_RECOIL_VELOCITY, Math.max(-MAX_RECOIL_VELOCITY, state[vIdx] + velocityKick));
        }

        public float offset(int slot) {
            if (slot < 0 || slot >= capacity) {
                return 0f;
            }
            return state[slot * 2];
        }

        public void resetSlot(int slot) {
            if (slot < 0 || slot >= capacity) {
                return;
            }
            state[slot * 2] = 0f;
            state[slot * 2 + 1] = 0f;
        }

        public void reset() {
            Arrays.fill(state, 0f);
        }

        public boolean isAnimating() {
            for (int i = 0; i < capacity; i++) {
                final int o = i * 2;
                if (!GlassMorphMath.atRest(state[o], state[o + 1], 0f)) {
                    return true;
                }
            }
            return false;
        }

        public boolean step(float dt) {
            if (dt <= 0f) {
                return isAnimating();
            }
            final float rk = GlassMorphMath.stiffness(GlassMorphMath.RECOIL_RESPONSE);
            final float rz = GlassMorphMath.dampingRatio(GlassMorphMath.RECOIL_BOUNCE);
            boolean alive = false;
            for (int i = 0; i < capacity; i++) {
                final int o = i * 2;
                if (GlassMorphMath.atRest(state[o], state[o + 1], 0f)) {
                    state[o] = 0f;
                    state[o + 1] = 0f;
                    continue;
                }
                GlassMorphMath.springStep(state, o, 0f, rk, rz, dt);
                if (GlassMorphMath.atRest(state[o], state[o + 1], 0f)) {
                    state[o] = 0f;
                    state[o + 1] = 0f;
                } else {
                    alive = true;
                }
            }
            return alive;
        }
    }

    /**
     * One tracked Action Mode pill slot (either a live visible {@code ActionBarMenuItem} or an absorbing ghost drop
     * whose underlying Android View is already {@code GONE}).
     */
    public static final class AmSlot {
        /** Opaque identity key (e.g. {@code System.identityHashCode} or Android {@code View} reference). */
        public Object key;
        public boolean active;
        public boolean ghost;
        /** Layout-resting center X/Y and pill half-size (px in ActionBar coordinates). */
        public float restCx, restCy, restHalf;
        /** Spring-animated center X/Y and half-size (position, velocity). */
        public final float[] cx = new float[2];
        public final float[] cy = new float[2];
        public final float[] half = new float[2];
        /** Per-slot presence for dynamic emerge/absorb swaps (position, velocity). */
        public final float[] p = new float[2];
        public float targetP;
        /** Radial landing/absorption recoil (position, velocity). */
        public final float[] recoil = new float[2];
        /** Last drawn pill circle rect (left, top, right, bottom) in ActionBar coordinates. */
        public final float[] rect = new float[4];
        /** Cached previous-frame pre-collapse geometry so ghost slots seed at exact pre-GONE position. */
        public float prevCx, prevCy, prevHalf;
        public boolean hasPrev;
        /** Right-to-left rank within the Action Mode fan (0 = anchor, 1 = nearest left sibling, ...). */
        public int fanOrder;
        public boolean landKicked;
        /** Ghost anchor key (null = materialize-out fallback when 0 survivors remain). */
        public Object ghostAnchorKey;
        /** Settled neighbor key this dynamic slot emerged from (isolates pair merge from unrelated sliding neighbors). */
        public Object emergeAnchorKey;
        /** Tracks active liquid neck during dynamic emerge so a subtle pinch-off recoil fires once on separation. */
        public boolean wasBridged;
        /** Per-slot morph visual alpha/scale/blur (applied strictly on Canvas / API 31+ RenderEffect). */
        public float drawAlpha = 1f;
        public float drawScale = 1f;
        public float drawBlurDp;
        /** Set during merge packing when this slot is included in mergeGlassRight. */
        public boolean packedInMerge;
        /** True while materializing cleanly in place (stays on native Level A without dragging neighbors into merge). */
        public boolean inPlace;
        /**
         * True when this slot replaced a departing pill at the exact same position (e.g. {@code ✎ ↔ ❐/✔}):
         * the circular glass backing stays continuous at full size & opacity from Frame 0 with a subtle radial
         * breath while the outgoing icon ({@link #replacedFromKey}) cross-fades & optically blurs into the incoming
         * icon with zero empty frame, AND adjacent ghosts/emerging drops can merge directly into/out of this solid pill.
         */
        public boolean replacedSwap;
        /** Departing item key crossfading out inside this {@link #replacedSwap} pill (drawn strictly on Canvas). */
        public Object replacedFromKey;
        public float replacedOutStartAlpha;
        public float replacedOutAlpha;
        public float replacedOutBlurDp;
        /** Optional emerging/absorbing neighbor key whose progress drives this displaced slot's slide synchronously. */
        public Object slideLeaderKey;
        public float slideStartCx;
        /** Seed origin & scale for dynamic drop emerge ({@link #dropTravelU} + {@link #dropRadiusScale}). */
        public boolean emergeFromSeed;
        public float emergeStartCx, emergeStartCy, emergeSeedScale;
        /** Reversible rail outer endpoint and initial icon alpha for absorbing ghost drops. */
        public float ghostFullCx, ghostFullCy;
        public float ghostStartAlpha = 1f;

        public void clear() {
            key = null;
            active = false;
            ghost = false;
            restCx = restCy = restHalf = 0f;
            cx[0] = cx[1] = cy[0] = cy[1] = half[0] = half[1] = 0f;
            p[0] = p[1] = targetP = 0f;
            recoil[0] = recoil[1] = 0f;
            rect[0] = rect[1] = rect[2] = rect[3] = 0f;
            prevCx = prevCy = prevHalf = 0f;
            hasPrev = false;
            fanOrder = 0;
            landKicked = false;
            ghostAnchorKey = null;
            emergeAnchorKey = null;
            wasBridged = false;
            drawAlpha = 1f;
            drawScale = 1f;
            drawBlurDp = 0f;
            packedInMerge = false;
            inPlace = false;
            replacedSwap = false;
            replacedFromKey = null;
            replacedOutStartAlpha = 0f;
            replacedOutAlpha = 0f;
            replacedOutBlurDp = 0f;
            slideLeaderKey = null;
            slideStartCx = 0f;
            emergeFromSeed = false;
            emergeStartCx = emergeStartCy = 0f;
            emergeSeedScale = 1f;
            ghostFullCx = ghostFullCy = 0f;
            ghostStartAlpha = 1f;
        }
    }

    /**
     * Complete Action Mode fan + dynamic swap + split Left/Right Level B merge packer.
     * Pre-allocates all arrays once at construction (zero per-frame allocations).
     */
    public static final class ActionModeEngine {
        public final AmSlot[] slots = new AmSlot[MAX_AM_SLOTS];
        public final float[] fanState = new float[2];
        public float fanTarget;
        public float fanPeakT;
        public boolean fanActive;
        public boolean pendingFanOpen;
        public boolean needsSnapSync;
        public boolean fanCoalesceKicked;
        public boolean actionModeOpen;
        public boolean mergeRightLatched;
        public boolean mergeLeftLatched;
        public boolean leftCompanionsSubmerged;
        public boolean hasNormalMenuAnchor;
        public final float[] normalMenuAnchorRect = new float[4];

        // Scratch arrays for zero-alloc packing & geometry checks
        private final int[] orderBuf = new int[MAX_AM_SLOTS];
        private final boolean[] preSettledBuf = new boolean[MAX_AM_SLOTS];
        private final boolean[] handledPassBuf = new boolean[MAX_AM_SLOTS];
        private final float[] seedOut = new float[2];
        private final float[] anchorBox = new float[4];
        private final float[] targetBox = new float[4];
        private final float[] packedRects = new float[MERGE_MAX * 4];
        public final float[] packRightShapes = new float[MERGE_MAX * MERGE_STRIDE_EXT];
        public final float[] packRightK = new float[MERGE_MAX];
        public final float[] packRightScale = new float[MERGE_MAX];
        public final float[] packRightBevel = new float[MERGE_MAX];
        public int packRightCount;
        public float packRightMaxK;

        public final float[] packLeftShapes = new float[MERGE_MAX * MERGE_STRIDE_EXT];
        public final float[] packLeftK = new float[MERGE_MAX];
        public final float[] packLeftScale = new float[MERGE_MAX];
        public final float[] packLeftBevel = new float[MERGE_MAX];
        public int packLeftCount;
        public float packLeftMaxK;

        public ActionModeEngine() {
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                slots[i] = new AmSlot();
            }
        }

        public float factor() {
            if (fanActive) {
                return GlassMorphMath.clamp01(fanState[0]);
            }
            return actionModeOpen ? 1f : 0f;
        }

        public boolean isClosing() {
            return fanActive && fanTarget < 0.5f;
        }

        public boolean isOpening() {
            return fanActive && fanTarget >= 0.5f;
        }

        public boolean isAnimating() {
            if (fanActive || pendingFanOpen) {
                return true;
            }
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                final AmSlot s = slots[i];
                if (!s.active) {
                    continue;
                }
                if (s.ghost
                        || !GlassMorphMath.atRest(s.p[0], s.p[1], s.targetP)
                        || !GlassMorphMath.atRest(s.cx[0], s.cx[1], s.restCx, 300f)
                        || !GlassMorphMath.atRest(s.cy[0], s.cy[1], s.restCy, 300f)
                        || !GlassMorphMath.atRest(s.half[0], s.half[1], s.restHalf, 50f)
                        || !GlassMorphMath.atRest(s.recoil[0], s.recoil[1], 0f)) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Starts opening Action Mode. Arms {@link #pendingFanOpen} ONLY when opening from fully closed
         * ({@code !fanActive && fanState[0] <= 0f && animated && hostReady}); mid-close reversals flip target to 1
         * directly preserving velocity without blanking visible mid-flight pills.
         */
        public boolean requestOpen(boolean animated, boolean hostReady, boolean hasNormalMenu,
                                   float menuL, float menuT, float menuR, float menuB) {
            actionModeOpen = true;
            final boolean reversingMidClose = fanActive && fanState[0] > 0f;
            if (!reversingMidClose) {
                hasNormalMenuAnchor = hasNormalMenu && menuR > menuL && menuB > menuT;
                if (hasNormalMenuAnchor) {
                    normalMenuAnchorRect[0] = menuL;
                    normalMenuAnchorRect[1] = menuT;
                    normalMenuAnchorRect[2] = menuR;
                    normalMenuAnchorRect[3] = menuB;
                } else {
                    Arrays.fill(normalMenuAnchorRect, 0f);
                }
            }
            if (!animated || !hostReady) {
                snapOpen();
                return false;
            }
            needsSnapSync = false;
            if (reversingMidClose) {
                // Reversing mid-close: keep live spring position, velocity & saved normal menu anchor!
                pendingFanOpen = false;
                fanTarget = 1f;
                return false;
            }
            fanActive = true;
            pendingFanOpen = true;
            fanState[0] = 0f;
            fanState[1] = 0f;
            fanTarget = 1f;
            fanPeakT = 0f;
            fanCoalesceKicked = false;
            mergeRightLatched = false;
            mergeLeftLatched = false;
            leftCompanionsSubmerged = false;
            return true;
        }

        /** Starts closing Action Mode outside-in. Returns true if animated close began, false if snapped immediately. */
        public boolean requestClose(boolean animated) {
            actionModeOpen = false;
            pendingFanOpen = false;
            needsSnapSync = false;
            if (!animated || (!fanActive && fanState[0] <= 0f && countActiveLiveSlots() == 0)) {
                snapClosed();
                return false;
            }
            if (!fanActive) {
                fanActive = true;
                fanState[0] = 1f;
                fanState[1] = 0f;
                fanPeakT = 1f;
                fanCoalesceKicked = false;
            }
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                final AmSlot s = slots[i];
                if (s.active && !s.ghost) {
                    s.inPlace = false;
                    s.replacedSwap = false;
                    s.replacedFromKey = null;
                    s.replacedOutStartAlpha = 0f;
                    s.replacedOutAlpha = 0f;
                    s.replacedOutBlurDp = 0f;
                    s.drawBlurDp = 0f;
                    s.emergeFromSeed = false;
                    s.emergeAnchorKey = null;
                    s.wasBridged = false;
                    s.slideLeaderKey = null;
                }
            }
            fanTarget = 0f;
            return true;
        }

        public void snapOpen() {
            actionModeOpen = true;
            pendingFanOpen = false;
            needsSnapSync = countActiveLiveSlots() == 0;
            fanActive = false;
            fanState[0] = 1f;
            fanState[1] = 0f;
            fanTarget = 1f;
            fanPeakT = 1f;
            fanCoalesceKicked = false;
            mergeRightLatched = false;
            mergeLeftLatched = false;
            leftCompanionsSubmerged = false;
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                final AmSlot s = slots[i];
                if (!s.active) {
                    continue;
                }
                if (s.ghost) {
                    s.clear();
                } else {
                    s.cx[0] = s.restCx;
                    s.cx[1] = 0f;
                    s.cy[0] = s.restCy;
                    s.cy[1] = 0f;
                    s.half[0] = s.restHalf;
                    s.half[1] = 0f;
                    s.p[0] = 1f;
                    s.p[1] = 0f;
                    s.targetP = 1f;
                    s.recoil[0] = s.recoil[1] = 0f;
                    s.landKicked = true;
                    s.inPlace = false;
                    s.replacedSwap = false;
                    s.replacedFromKey = null;
                    s.replacedOutStartAlpha = 0f;
                    s.replacedOutAlpha = 0f;
                    s.replacedOutBlurDp = 0f;
                    s.emergeAnchorKey = null;
                    s.wasBridged = false;
                    s.slideLeaderKey = null;
                    s.slideStartCx = s.restCx;
                    s.drawAlpha = 1f;
                    s.drawScale = 1f;
                    s.drawBlurDp = 0f;
                    writeCircleRect(s.rect, s.restCx, s.restCy, s.restHalf);
                }
            }
        }

        public void snapClosed() {
            actionModeOpen = false;
            pendingFanOpen = false;
            needsSnapSync = false;
            fanActive = false;
            fanState[0] = 0f;
            fanState[1] = 0f;
            fanTarget = 0f;
            fanPeakT = 0f;
            fanCoalesceKicked = false;
            mergeRightLatched = false;
            mergeLeftLatched = false;
            leftCompanionsSubmerged = false;
            packRightCount = 0;
            packLeftCount = 0;
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                slots[i].clear();
            }
        }

        public int findSlot(Object key) {
            if (key == null) {
                return -1;
            }
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                if (slots[i].active && slots[i].key == key) {
                    return i;
                }
            }
            return -1;
        }

        private int allocSlot() {
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                if (!slots[i].active) {
                    return i;
                }
            }
            // Evict the smallest-presence ghost if full
            int bestGhost = -1;
            float bestP = Float.MAX_VALUE;
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                if (slots[i].active && slots[i].ghost && slots[i].p[0] < bestP) {
                    bestP = slots[i].p[0];
                    bestGhost = i;
                }
            }
            if (bestGhost >= 0) {
                slots[bestGhost].clear();
                return bestGhost;
            }
            return -1;
        }

        public int countActiveLiveSlots() {
            int n = 0;
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                if (slots[i].active && !slots[i].ghost) {
                    n++;
                }
            }
            return n;
        }

        /**
         * Synchronizes visible right-cluster Action Mode items against tracked slots.
         * Call on the first post-layout pass (resolving {@link #pendingFanOpen}) and on every layout/draw while open.
         * Items are sorted strictly by physical {@code restCx} descending (rightmost = anchor, never Locale RTL).
         *
         * @param allowDynamicSwaps true when Action Mode is open and settled enough to spawn ghost absorbs / emerges.
         */
        public boolean syncRightItems(Object[] keys, float[] restCx, float[] restCy, float[] restHalf,
                                      int count, boolean allowDynamicSwaps, float matchScale) {
            boolean topologyChanged = false;
            final boolean wasPending = pendingFanOpen;
            if (wasPending) {
                pendingFanOpen = false;
                topologyChanged = true;
                for (int i = 0; i < MAX_AM_SLOTS; i++) {
                    slots[i].clear();
                }
            }
            final boolean effectiveDynamicSwaps = allowDynamicSwaps && !needsSnapSync;
            if (needsSnapSync && count > 0) {
                needsSnapSync = false;
            }

            // Mark current live keys and snapshot which existing slots were already settled before this pass.
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                slots[i].packedInMerge = false; // reused temporarily as "seen in this pass" flag
                preSettledBuf[i] = slots[i].active && !slots[i].ghost && slots[i].p[0] >= 0.99f;
            }
            // Pre-mark existing live keys that remain visible so new items can detect in-place slot replacements
            // (e.g. 1->2 selection swap ✎ -> ❐/✔) instead of spawning on top of a neighboring icon.
            final int safeCount = Math.min(count, MAX_AM_SLOTS);
            for (int k = 0; k < safeCount; k++) {
                handledPassBuf[k] = false;
                final int existing = findSlot(keys[k]);
                if (existing >= 0) {
                    slots[existing].packedInMerge = true;
                }
            }

            // Pass A: update all existing surviving slots AND allocate continuous replaced-slot swaps (replacedGoneIdx >= 0)
            // first so Pass B can cleanly anchor adjacent brand-new drops (e.g. 2->1 ↩ emerging from continuous full-glass ✎).
            for (int k = 0; k < safeCount; k++) {
                final Object key = keys[k];
                if (key == null) {
                    handledPassBuf[k] = true;
                    continue;
                }
                int idx = findSlot(key);
                if (idx >= 0) {
                    handledPassBuf[k] = true;
                    final AmSlot s = slots[idx];
                    s.packedInMerge = true;
                    final boolean xMoved = Math.abs(s.restCx - restCx[k]) > 0.5f;
                    if (xMoved || Math.abs(s.restHalf - restHalf[k]) > 0.5f) {
                        topologyChanged = true;
                    }
                    if (xMoved && effectiveDynamicSwaps && !fanActive) {
                        s.slideStartCx = s.cx[0];
                        s.slideLeaderKey = null;
                    }
                    s.restCx = restCx[k];
                    s.restCy = restCy[k];
                    s.restHalf = restHalf[k];
                    if (s.ghost) {
                        // Seamless revival of absorbing ghost back to live!
                        s.ghost = false;
                        s.emergeAnchorKey = s.ghostAnchorKey;
                        s.ghostAnchorKey = null;
                        s.wasBridged = false;
                        s.inPlace = false;
                        s.replacedSwap = false;
                        s.replacedFromKey = null;
                        s.replacedOutStartAlpha = 0f;
                        s.replacedOutAlpha = 0f;
                        s.replacedOutBlurDp = 0f;
                        s.drawBlurDp = 0f;
                        s.slideLeaderKey = null;
                        s.targetP = 1f;
                        s.landKicked = s.p[0] >= GlassMorphMath.FAN_LAND_TRIGGER_P;
                        // Re-attach to the exact reversible rail ONLY when rail endpoints match (0 px jump on 86 <-> 87);
                        // if another slot shifted restCx, leave emergeFromSeed=false so the 4-spring path glides smoothly.
                        final int ancIdx = s.emergeAnchorKey != null ? findSlot(s.emergeAnchorKey) : -1;
                        if (ancIdx >= 0 && !slots[ancIdx].ghost
                                && Math.abs(s.ghostFullCx - s.restCx) <= 1f
                                && Math.abs(s.ghostFullCy - s.restCy) <= 1f) {
                            final AmSlot anc = slots[ancIdx];
                            writeCircleRect(anchorBox, anc.cx[0], anc.cy[0], Math.max(1f, anc.half[0]));
                            writeCircleRect(targetBox, s.restCx, s.restCy, s.restHalf);
                            final float seedHalf = Math.min(anc.half[0], s.restHalf * matchScale);
                            GlassMorphMath.emergeSeedAnchor(anchorBox, targetBox, seedHalf,
                                    GlassMorphMath.SEED_INSET_FACTOR, seedOut);
                            s.emergeFromSeed = true;
                            s.emergeStartCx = seedOut[0];
                            s.emergeStartCy = seedOut[1];
                            s.emergeSeedScale = s.restHalf > 0f ? Math.min(1f, seedHalf / s.restHalf) : matchScale;
                        } else {
                            s.emergeFromSeed = false;
                        }
                        topologyChanged = true;
                    } else if (!effectiveDynamicSwaps && !fanActive) {
                        s.cx[0] = s.restCx;
                        s.cx[1] = 0f;
                        s.cy[0] = s.restCy;
                        s.cy[1] = 0f;
                        s.half[0] = s.restHalf;
                        s.half[1] = 0f;
                        s.p[0] = 1f;
                        s.p[1] = 0f;
                        s.targetP = 1f;
                        s.inPlace = false;
                        s.replacedSwap = false;
                        s.replacedFromKey = null;
                        s.replacedOutStartAlpha = 0f;
                        s.replacedOutAlpha = 0f;
                        s.replacedOutBlurDp = 0f;
                        s.emergeFromSeed = false;
                        s.emergeAnchorKey = null;
                        s.wasBridged = false;
                        s.slideLeaderKey = null;
                        s.drawAlpha = 1f;
                        s.drawScale = 1f;
                        s.drawBlurDp = 0f;
                        writeCircleRect(s.rect, s.restCx, s.restCy, s.restHalf);
                    } else if (effectiveDynamicSwaps && !fanActive && s.p[0] >= 0.995f) {
                        // Keep settled surviving slots locked to current margin-adjusted half so drawScale never spikes > 1f.
                        s.half[0] = s.restHalf;
                        s.half[1] = 0f;
                    }
                } else if (effectiveDynamicSwaps && !wasPending && !(fanActive && fanTarget >= 0.5f && fanState[0] <= 0.02f)) {
                    // Check if this brand-new item directly replaces a solid departing slot at the same position.
                    int replacedGoneIdx = -1;
                    float bestGoneDist = restHalf[k] * 1.45f;
                    for (int g = 0; g < MAX_AM_SLOTS; g++) {
                        final AmSlot gs = slots[g];
                        if (gs.active && !gs.ghost && !gs.packedInMerge && gs.hasPrev
                                && (gs.replacedSwap || gs.p[0] >= 0.55f)) {
                            final float dist = Math.abs(gs.prevCx - restCx[k]);
                            if (dist <= bestGoneDist) {
                                // Ensure no other brand-new key in this pass is strictly closer to gs.prevCx.
                                boolean anotherCloser = false;
                                for (int k2 = 0; k2 < safeCount; k2++) {
                                    if (k2 == k || handledPassBuf[k2] || keys[k2] == null || findSlot(keys[k2]) >= 0) {
                                        continue;
                                    }
                                    if (Math.abs(gs.prevCx - restCx[k2]) + 0.5f < dist) {
                                        anotherCloser = true;
                                        break;
                                    }
                                }
                                if (!anotherCloser) {
                                    bestGoneDist = dist;
                                    replacedGoneIdx = g;
                                }
                            }
                        }
                    }
                    if (replacedGoneIdx >= 0) {
                        handledPassBuf[k] = true;
                        final AmSlot goneSlot = slots[replacedGoneIdx];
                        final Object oldKey = goneSlot.key;
                        final float prevRecPos = goneSlot.recoil[0];
                        final float prevRecVel = goneSlot.recoil[1];
                        final Object crossfadeFromKey;
                        final float crossfadeStartAlpha;
                        if (goneSlot.replacedSwap && goneSlot.drawAlpha < 0.05f
                                && goneSlot.replacedFromKey != null && goneSlot.replacedFromKey != key) {
                            // Rapid double-replace A -> B -> C while B has barely appeared: keep fading A smoothly.
                            crossfadeFromKey = goneSlot.replacedFromKey;
                            crossfadeStartAlpha = GlassMorphMath.clamp01(goneSlot.replacedOutAlpha);
                        } else if (oldKey != null && oldKey != key) {
                            crossfadeFromKey = oldKey;
                            crossfadeStartAlpha = GlassMorphMath.clamp01(goneSlot.drawAlpha);
                        } else {
                            crossfadeFromKey = null;
                            crossfadeStartAlpha = 0f;
                        }
                        if (oldKey != null) {
                            retargetReferences(oldKey, key);
                        }
                        goneSlot.clear();
                        preSettledBuf[replacedGoneIdx] = false;
                        idx = allocSlot();
                        if (idx < 0) {
                            continue;
                        }
                        preSettledBuf[idx] = false;
                        topologyChanged = true;
                        final AmSlot s = slots[idx];
                        s.clear();
                        s.active = true;
                        s.key = key;
                        s.packedInMerge = true;
                        s.restCx = restCx[k];
                        s.restCy = restCy[k];
                        s.restHalf = restHalf[k];
                        s.cx[0] = s.restCx;
                        s.cy[0] = s.restCy;
                        // Continuous circular glass backing stays full size & full opacity from Frame 0 with a subtle radial breath.
                        s.half[0] = s.restHalf;
                        s.p[0] = 0f;
                        s.targetP = 1f;
                        s.recoil[0] = prevRecPos;
                        s.recoil[1] = Math.min(MAX_RECOIL_VELOCITY * 0.7f,
                                Math.max(0f, prevRecVel) + REPLACED_SWAP_RECOIL_KICK);
                        s.inPlace = true;
                        s.replacedSwap = true;
                        s.replacedFromKey = crossfadeFromKey;
                        s.replacedOutStartAlpha = crossfadeStartAlpha;
                        s.replacedOutAlpha = crossfadeStartAlpha;
                        s.replacedOutBlurDp = 0f;
                        s.landKicked = false;
                        s.drawAlpha = 0f;
                        s.drawScale = REPLACED_ICON_MIN_SCALE;
                        s.drawBlurDp = REPLACED_ICON_MAX_BLUR_DP;
                        writeCircleRect(s.rect, s.cx[0], s.cy[0], Math.max(1f, s.half[0] * (1f + s.recoil[0])));
                        s.prevCx = s.restCx;
                        s.prevCy = s.restCy;
                        s.prevHalf = s.restHalf;
                        s.hasPrev = true;
                    }
                }
            }

            // Pass B: allocate remaining brand-new items (emerge as liquid drops from nearest settled or continuous replacedSwap anchor).
            for (int k = safeCount - 1; k >= 0; k--) {
                if (handledPassBuf[k]) {
                    continue;
                }
                final Object key = keys[k];
                if (key == null) {
                    continue;
                }
                final int idx = allocSlot();
                if (idx < 0) {
                    continue;
                }
                preSettledBuf[idx] = false;
                topologyChanged = true;
                final AmSlot s = slots[idx];
                s.clear();
                s.active = true;
                s.key = key;
                s.packedInMerge = true;
                s.restCx = restCx[k];
                s.restCy = restCy[k];
                s.restHalf = restHalf[k];
                s.targetP = 1f;
                if (wasPending || (fanActive && fanTarget >= 0.5f && fanState[0] <= 0.02f)) {
                    s.cx[0] = s.restCx;
                    s.cy[0] = s.restCy;
                    s.half[0] = s.restHalf;
                    s.p[0] = 0f;
                    s.landKicked = false;
                } else if (effectiveDynamicSwaps) {
                    final int neigh = findNearestSettledVisibleSlot(keys, restCx, restHalf, safeCount, k);
                    if (neigh >= 0) {
                        // Seed from the anchor's live visual position when it is also sliding (e.g. simultaneous
                        // middle-slot hide + outer-slot add where copy glides x0->x1 as selectBetween buds at x0).
                        final int neighSlot = findSlot(keys[neigh]);
                        final boolean useLive = neighSlot >= 0 && slots[neighSlot].active
                                && !slots[neighSlot].ghost && slots[neighSlot].half[0] > 0f;
                        final float nCx = useLive ? slots[neighSlot].cx[0] : restCx[neigh];
                        final float nCy = useLive ? slots[neighSlot].cy[0] : restCy[neigh];
                        final float nHalf = useLive ? slots[neighSlot].half[0] : restHalf[neigh];
                        writeCircleRect(anchorBox, nCx, nCy, nHalf);
                        writeCircleRect(targetBox, s.restCx, s.restCy, s.restHalf);
                        final float seedHalf = Math.min(nHalf, s.restHalf * matchScale);
                        GlassMorphMath.emergeSeedAnchor(anchorBox, targetBox, seedHalf,
                                GlassMorphMath.SEED_INSET_FACTOR, seedOut);
                        s.cx[0] = seedOut[0];
                        s.cy[0] = seedOut[1];
                        s.half[0] = seedHalf;
                        s.p[0] = 0f;
                        s.inPlace = false;
                        s.replacedSwap = false;
                        s.emergeFromSeed = true;
                        s.emergeStartCx = seedOut[0];
                        s.emergeStartCy = seedOut[1];
                        s.emergeSeedScale = s.restHalf > 0f ? Math.min(1f, seedHalf / s.restHalf) : matchScale;
                        s.emergeAnchorKey = keys[neigh];
                        s.wasBridged = false;
                        s.landKicked = false;
                    } else {
                        s.cx[0] = s.restCx;
                        s.cy[0] = s.restCy;
                        s.half[0] = s.restHalf * ABSENT_ANCHOR_START_SCALE;
                        s.p[0] = 0f;
                        s.inPlace = true;
                        s.replacedSwap = false;
                        s.landKicked = false;
                    }
                } else {
                    s.cx[0] = s.restCx;
                    s.cy[0] = s.restCy;
                    s.half[0] = s.restHalf;
                    s.p[0] = 1f;
                    s.landKicked = true;
                }
                s.drawAlpha = s.p[0] <= 0.004f ? 0f : 1f;
                s.drawScale = s.restHalf > 0f ? Math.min(1f, s.half[0] / s.restHalf) : 1f;
                writeCircleRect(s.rect, s.cx[0], s.cy[0], Math.max(1f, s.half[0]));
                s.prevCx = s.cx[0];
                s.prevCy = s.cy[0];
                s.prevHalf = s.half[0];
                s.hasPrev = true;
            }

            // Any previously live slot missing in this pass becomes a ghost slot (if dynamic swaps allowed) or clears.
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                final AmSlot s = slots[i];
                if (!s.active || s.ghost || s.packedInMerge) {
                    continue;
                }
                topologyChanged = true;
                if (effectiveDynamicSwaps && s.hasPrev) {
                    final boolean oldEmergeFromSeed = s.emergeFromSeed;
                    final Object oldEmergeAnchorKey = s.emergeAnchorKey;
                    final boolean oldReplacedSwap = s.replacedSwap;
                    final float oldDrawAlpha = GlassMorphMath.clamp01(s.drawAlpha);
                    final boolean settledPos = GlassMorphMath.atRest(s.cx[0], s.cx[1], s.restCx, 300f);
                    final float spawnCx = settledPos ? s.prevCx : s.cx[0];
                    final float spawnCy = settledPos ? s.prevCy : s.cy[0];
                    final float spawnHalf = settledPos ? s.prevHalf : s.half[0];

                    s.ghost = true;
                    s.inPlace = false;
                    s.replacedSwap = false;
                    s.replacedFromKey = null;
                    s.replacedOutStartAlpha = 0f;
                    s.replacedOutAlpha = 0f;
                    s.replacedOutBlurDp = 0f;
                    s.drawBlurDp = 0f;
                    s.emergeFromSeed = false;
                    s.emergeAnchorKey = null;
                    s.wasBridged = false;
                    s.slideLeaderKey = null;
                    s.targetP = 0f;
                    s.recoil[0] = s.recoil[1] = 0f;
                    s.cx[0] = spawnCx;
                    s.cy[0] = spawnCy;
                    s.half[0] = spawnHalf;

                    // Keep the exact emerging anchor if still live (0 px jump on 86 <-> 87 reversal); otherwise pick nearest.
                    Object chosenAnchor = null;
                    if (oldEmergeFromSeed && oldEmergeAnchorKey != null) {
                        for (int kk = 0; kk < safeCount; kk++) {
                            if (keys[kk] == oldEmergeAnchorKey) {
                                chosenAnchor = oldEmergeAnchorKey;
                                break;
                            }
                        }
                    }
                    if (chosenAnchor == null) {
                        chosenAnchor = pickGhostAnchorKey(s.cx[0], keys, restCx, safeCount, null);
                    }
                    s.ghostAnchorKey = chosenAnchor;

                    if (oldReplacedSwap || s.p[0] >= 0.99f) {
                        s.p[0] = 1f;
                        s.p[1] = 0f;
                        s.ghostFullCx = spawnCx;
                        s.ghostFullCy = spawnCy;
                        s.ghostStartAlpha = oldReplacedSwap ? oldDrawAlpha : 1f;
                    } else if (oldEmergeFromSeed && chosenAnchor != null && chosenAnchor == oldEmergeAnchorKey) {
                        // Exact same reversible rail: keep live s.p[0] & s.p[1] velocity with 0 px jump!
                        s.ghostFullCx = s.restCx;
                        s.ghostFullCy = s.restCy;
                        s.ghostStartAlpha = 1f;
                    } else if (oldEmergeFromSeed && chosenAnchor != null) {
                        // Re-anchored mid-emerge (e.g. 5->3 where immediate anchor also vanished): invert dropTravelU for 0 px jump.
                        final int ancIdx = findSlot(chosenAnchor);
                        if (ancIdx >= 0 && !slots[ancIdx].ghost) {
                            final AmSlot anc = slots[ancIdx];
                            writeCircleRect(anchorBox, anc.cx[0], anc.cy[0], Math.max(1f, anc.half[0]));
                            writeCircleRect(targetBox, s.restCx, s.restCy, s.restHalf);
                            final float seedHalf = Math.min(anc.half[0], s.restHalf * matchScale);
                            GlassMorphMath.emergeSeedAnchor(anchorBox, targetBox, seedHalf,
                                    GlassMorphMath.SEED_INSET_FACTOR, seedOut);
                            final float denom = s.restCx - seedOut[0];
                            final float rawU = Math.abs(denom) > 1f ? ((s.cx[0] - seedOut[0]) / denom) : -1f;
                            if (rawU > 0f && rawU < 1f) {
                                s.p[0] = 1f - (float) Math.pow(1f - rawU, 1.0 / 1.65);
                                s.p[1] = 0f;
                                s.ghostFullCx = s.restCx;
                                s.ghostFullCy = s.restCy;
                                s.ghostStartAlpha = 1f;
                            } else {
                                s.p[0] = 1f;
                                s.p[1] = 0f;
                                s.ghostFullCx = spawnCx;
                                s.ghostFullCy = spawnCy;
                                s.ghostStartAlpha = oldDrawAlpha;
                            }
                        } else {
                            s.p[0] = 1f;
                            s.p[1] = 0f;
                            s.ghostFullCx = spawnCx;
                            s.ghostFullCy = spawnCy;
                            s.ghostStartAlpha = oldDrawAlpha;
                        }
                    } else {
                        // inPlace or anchor == null: keep current position as rail outer endpoint so Frame 0 never teleports.
                        s.ghostFullCx = spawnCx;
                        s.ghostFullCy = spawnCy;
                        if (chosenAnchor != null) {
                            s.p[0] = 1f;
                            s.p[1] = 0f;
                        }
                        s.ghostStartAlpha = oldDrawAlpha;
                    }
                    // Initialize exact Frame-0 ghost icon alpha & scale (stepGhostSlots is skipped on step(0f)).
                    if (chosenAnchor != null) {
                        final int ancIdx = findSlot(chosenAnchor);
                        if (ancIdx >= 0 && !slots[ancIdx].ghost) {
                            final AmSlot anc = slots[ancIdx];
                            final float dist = (float) Math.hypot(s.cx[0] - anc.cx[0], s.cy[0] - anc.cy[0]);
                            final float diam = Math.max(s.restHalf, anc.restHalf) * 2f;
                            s.drawAlpha = s.ghostStartAlpha * dynamicDropIconAlpha(s.p[0], dist, diam);
                        } else {
                            s.drawAlpha = s.ghostStartAlpha * GlassMorphMath.smoothstep(0.22f, 0.90f, GlassMorphMath.clamp01(s.p[0]));
                        }
                    } else {
                        s.drawAlpha = s.ghostStartAlpha * GlassMorphMath.smoothstep(0.22f, 0.90f, GlassMorphMath.clamp01(s.p[0]));
                    }
                    s.drawScale = s.restHalf > 0f ? Math.min(1f, s.half[0] / s.restHalf) : 1f;
                    writeCircleRect(s.rect, s.cx[0], s.cy[0], Math.max(1f, s.half[0]));
                } else {
                    s.clear();
                }
            }

            // Revalidate existing ghost & emerging anchor keys against surviving live items,
            // and clear replacedFromKey if that outgoing item re-entered slots[] (zero double-draw).
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                final AmSlot s = slots[i];
                if (!s.active) {
                    continue;
                }
                if (s.replacedFromKey != null && findSlot(s.replacedFromKey) >= 0) {
                    s.replacedFromKey = null;
                    s.replacedOutStartAlpha = 0f;
                    s.replacedOutAlpha = 0f;
                    s.replacedOutBlurDp = 0f;
                }
                if (s.ghost) {
                    final int ai = findSlot(s.ghostAnchorKey);
                    if (s.ghostAnchorKey == null || ai < 0 || slots[ai].ghost) {
                        s.ghostAnchorKey = pickGhostAnchorKey(s.cx[0], keys, restCx, safeCount, null);
                    }
                } else if (s.emergeAnchorKey != null) {
                    final int ai = findSlot(s.emergeAnchorKey);
                    if (ai < 0 || slots[ai].ghost) {
                        s.emergeAnchorKey = pickGhostAnchorKey(s.restCx, keys, restCx, safeCount, s.key);
                    }
                }
            }

            // Couple displaced surviving settled slots (e.g. selectBetween shifting left/right when copy appears/hides)
            // to the inserting/absorbing leader's progress so they glide synchronously without holes or ghost collisions.
            if (effectiveDynamicSwaps && !fanActive) {
                for (int i = 0; i < MAX_AM_SLOTS; i++) {
                    final AmSlot s = slots[i];
                    if (!s.active || s.ghost || s.p[0] < 0.99f) {
                        continue;
                    }
                    final float delta = s.restCx - s.cx[0];
                    if (Math.abs(delta) <= s.restHalf * 0.45f) {
                        continue;
                    }
                    if (s.slideLeaderKey != null) {
                        final int li = findSlot(s.slideLeaderKey);
                        if (li >= 0 && slots[li].active) {
                            continue;
                        }
                        s.slideLeaderKey = null;
                    }
                    Object bestLeader = null;
                    float bestDist = Float.MAX_VALUE;
                    if (delta < 0f) {
                        // Shifted left because a new slot inserted to the right: lock to nearest emerging neighbor.
                        for (int j = 0; j < MAX_AM_SLOTS; j++) {
                            if (j == i) continue;
                            final AmSlot e = slots[j];
                            if (e.active && !e.ghost && !e.inPlace && e.p[0] < 0.5f && e.restCx > s.restCx) {
                                final float d = e.restCx - s.restCx;
                                if (d < bestDist) {
                                    bestDist = d;
                                    bestLeader = e.key;
                                }
                            }
                        }
                    } else {
                        // Shifted right because a slot disappeared to the right: lock to nearest absorbing ghost.
                        for (int j = 0; j < MAX_AM_SLOTS; j++) {
                            if (j == i) continue;
                            final AmSlot g = slots[j];
                            if (g.active && g.ghost && g.cx[0] >= s.cx[0] - s.restHalf * 0.5f) {
                                final float d = Math.abs(g.cx[0] - s.restCx);
                                if (d < bestDist) {
                                    bestDist = d;
                                    bestLeader = g.key;
                                }
                            }
                        }
                    }
                    if (bestLeader != null) {
                        s.slideLeaderKey = bestLeader;
                        s.slideStartCx = s.cx[0];
                    }
                }
            }

            // Assign physical right-to-left fanOrder among live slots (0 = rightmost anchor, 1 = next left, ...)
            int liveCount = 0;
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                if (slots[i].active && !slots[i].ghost) {
                    orderBuf[liveCount++] = i;
                }
            }
            for (int a = 0; a < liveCount; a++) {
                for (int b = a + 1; b < liveCount; b++) {
                    if (slots[orderBuf[b]].restCx > slots[orderBuf[a]].restCx) {
                        final int tmp = orderBuf[a];
                        orderBuf[a] = orderBuf[b];
                        orderBuf[b] = tmp;
                    }
                }
            }
            for (int rank = 0; rank < liveCount; rank++) {
                slots[orderBuf[rank]].fanOrder = rank;
            }
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                slots[i].packedInMerge = false;
            }
            return topologyChanged;
        }

        private void retargetReferences(Object oldKey, Object newKey) {
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                final AmSlot s = slots[i];
                if (!s.active) {
                    continue;
                }
                if (s.emergeAnchorKey == oldKey) {
                    s.emergeAnchorKey = newKey;
                }
                if (s.ghostAnchorKey == oldKey) {
                    s.ghostAnchorKey = newKey;
                }
                if (s.slideLeaderKey == oldKey) {
                    s.slideLeaderKey = null;
                }
            }
        }

        private int findNearestSettledVisibleSlot(Object[] keys, float[] restCx, float[] restHalf, int count, int excludeIdx) {
            final float targetX = restCx[excludeIdx];
            final float maxAdjDist = Math.max(1f, restHalf[excludeIdx]) * 3.2f;
            final float maxCascadeDist = Math.max(1f, restHalf[excludeIdx]) * 5.5f;
            int bestRight = -1;
            float bestRightDist = Float.MAX_VALUE;
            int bestAny = -1;
            float bestAnyDist = Float.MAX_VALUE;
            int bestCascadeRight = -1;
            float bestCascadeDist = Float.MAX_VALUE;
            for (int i = 0; i < count; i++) {
                if (i == excludeIdx || keys[i] == null) {
                    continue;
                }
                final int slotIdx = findSlot(keys[i]);
                if (slotIdx < 0) {
                    continue;
                }
                final boolean solidAnchor = preSettledBuf[slotIdx] || slots[slotIdx].replacedSwap;
                if (!solidAnchor) {
                    continue;
                }
                final float dx = restCx[i] - targetX;
                final float absDx = Math.abs(dx);
                if (absDx <= maxAdjDist) {
                    if (dx > 0f && absDx < bestRightDist) {
                        bestRightDist = absDx;
                        bestRight = i;
                    }
                    if (absDx < bestAnyDist) {
                        bestAnyDist = absDx;
                        bestAny = i;
                    }
                } else if (preSettledBuf[slotIdx] && dx > 0f && absDx <= maxCascadeDist && absDx < bestCascadeDist) {
                    // Multi-drop emerge fallback (e.g. 3 -> 5: both ✎ and ↩ bud from settled ↪).
                    bestCascadeDist = absDx;
                    bestCascadeRight = i;
                }
            }
            if (bestRight >= 0) {
                return bestRight;
            }
            return bestAny >= 0 ? bestAny : bestCascadeRight;
        }

        /**
         * Picks nearest surviving solid right-side neighbor based on pre-collapse position (so a left neighbor
         * sliding into the vacated {@code restCx} is never chosen over the true right anchor), preferring solid
         * non-emerging/non-standalone-inPlace pills and falling back to nearest surviving neighbor if none exists.
         */
        private Object pickGhostAnchorKey(float ghostX, Object[] keys, float[] restCx, int count, Object excludeKey) {
            Object bestSolidRight = null;
            float bestSolidRightDist = Float.MAX_VALUE;
            Object bestSolidAny = null;
            float bestSolidAnyDist = Float.MAX_VALUE;
            Object bestRight = null;
            float bestRightDist = Float.MAX_VALUE;
            Object bestAny = null;
            float bestAnyDist = Float.MAX_VALUE;
            for (int i = 0; i < count; i++) {
                if (keys[i] == null || keys[i] == excludeKey) {
                    continue;
                }
                final int si = findSlot(keys[i]);
                final boolean solid = si >= 0 && !slots[si].ghost
                        && !slots[si].emergeFromSeed && (!slots[si].inPlace || slots[si].replacedSwap);
                final float refX = (si >= 0 && !slots[si].ghost && slots[si].hasPrev) ? slots[si].prevCx : restCx[i];
                final float dx = refX - ghostX;
                final float absDx = Math.abs(dx);
                if (solid) {
                    if (dx > 1f && absDx < bestSolidRightDist) {
                        bestSolidRightDist = absDx;
                        bestSolidRight = keys[i];
                    }
                    if (absDx < bestSolidAnyDist) {
                        bestSolidAnyDist = absDx;
                        bestSolidAny = keys[i];
                    }
                }
                if (dx > 1f && absDx < bestRightDist) {
                    bestRightDist = absDx;
                    bestRight = keys[i];
                }
                if (absDx < bestAnyDist) {
                    bestAnyDist = absDx;
                    bestAny = keys[i];
                }
            }
            if (bestSolidRight != null) {
                return bestSolidRight;
            }
            if (bestSolidAny != null) {
                return bestSolidAny;
            }
            return bestRight != null ? bestRight : bestAny;
        }

        /** Result flags returned by {@link #step}. */
        public static final class StepResult {
            public boolean alive;
            public boolean reachedOpen;
            public boolean reachedClose;
            public boolean kickNormalMenuCoalesce;
            public boolean kickNormalBackCoalesce;
        }

        /**
         * Advances Action Mode master fan + dynamic slots + radial recoils by normalized {@code dt}.
         */
        public void step(float dt, float smoothPx, LiquidGlassPreset preset, StepResult out) {
            out.alive = false;
            out.reachedOpen = false;
            out.reachedClose = false;
            out.kickNormalMenuCoalesce = false;
            out.kickNormalBackCoalesce = false;

            if (pendingFanOpen) {
                out.alive = true;
                return;
            }

            final float rk = GlassMorphMath.stiffness(GlassMorphMath.RECOIL_RESPONSE);
            final float rz = GlassMorphMath.dampingRatio(GlassMorphMath.RECOIL_BOUNCE);
            final float openK = GlassMorphMath.fanStiffness(preset.stiffness);
            final float openZ = GlassMorphMath.fanDamping(preset.damping);
            final float closeK = GlassMorphMath.fanCloseStiffness(preset.stiffness);
            final float closeZ = GlassMorphMath.fanCloseDamping(preset.damping);
            final float swapK = Math.max(openK, preset.stiffness * DYNAMIC_SWAP_STIFFNESS_SCALE);
            final float swapZ = Math.max(1f, preset.damping);
            final float ghostK = Math.max(closeK, preset.stiffness * DYNAMIC_GHOST_STIFFNESS_SCALE);
            final float ghostZ = DYNAMIC_GHOST_DAMPING;
            final float matchScale = preset.matchScale;

            // 1. Step master Action Mode fan spring
            if (fanActive) {
                final float prevT = fanState[0];
                final boolean closing = fanTarget < 0.5f;
                final boolean advancing = dt > 0f;
                if (advancing) {
                    GlassMorphMath.springStep(fanState, 0, fanTarget,
                            closing ? closeK : openK, closing ? closeZ : openZ, dt);
                    fanPeakT = Math.max(fanPeakT, fanState[0]);
                    if (closing && fanState[0] <= 0f) {
                        fanState[0] = 0f;
                        fanState[1] = 0f;
                    }
                    if (!closing && fanState[0] >= GlassMorphMath.FAN_COALESCE_MIN_PEAK_T) {
                        fanCoalesceKicked = false;
                    }
                    if (GlassMorphMath.shouldKickFanCoalesce(closing, fanCoalesceKicked, fanPeakT, prevT, fanState[0])) {
                        fanCoalesceKicked = true;
                        if (hasNormalMenuAnchor) {
                            out.kickNormalMenuCoalesce = true;
                        }
                        out.kickNormalBackCoalesce = true;
                    }
                }

                final boolean reachedOpen = advancing && !closing && (GlassMorphMath.atRest(fanState[0], fanState[1], 1f)
                        || (GlassMorphMath.fanProgress(fanState[0], 1f) >= 0.9997f && Math.abs(fanState[1]) <= 0.05f));
                final float t = reachedOpen ? 1f : GlassMorphMath.clamp01(fanState[0]);

                // Apply master fan geometry to all live right-cluster slots
                final int liveCount = collectLiveOrder();
                final int fanMembers = Math.max(0, liveCount - 1);
                AmSlot liveAnchor = null;
                if (liveCount > 0) {
                    final AmSlot anchor = slots[orderBuf[0]];
                    liveAnchor = anchor;
                    final float absentPrevPhase = absentAnchorPhase(prevT, closing);
                    final float absentPhase = absentAnchorPhase(t, closing);
                    final float anchorU = hasNormalMenuAnchor ? t : absentPhase;
                    computeRightAnchorBox(anchor, anchorU, anchorBox);
                    anchor.cx[0] = (anchorBox[0] + anchorBox[2]) * 0.5f;
                    anchor.cy[0] = (anchorBox[1] + anchorBox[3]) * 0.5f;
                    anchor.half[0] = Math.min(anchorBox[2] - anchorBox[0], anchorBox[3] - anchorBox[1]) * 0.5f;
                    anchor.p[0] = anchorU;
                    anchor.rect[0] = anchorBox[0];
                    anchor.rect[1] = anchorBox[1];
                    anchor.rect[2] = anchorBox[2];
                    anchor.rect[3] = anchorBox[3];
                    anchor.drawAlpha = hasNormalMenuAnchor
                            ? actionModeAnchorAlpha(t, true)
                            : GlassMorphMath.smoothstep(0f, 0.85f, absentPhase);
                    anchor.drawScale = hasNormalMenuAnchor ? 1f : absentAnchorScale(absentPhase);

                    final float anchorDiam = Math.max(1f, Math.min(anchorBox[2] - anchorBox[0], anchorBox[3] - anchorBox[1]));
                    for (int m = 0; m < fanMembers; m++) {
                        final AmSlot s = slots[orderBuf[m + 1]];
                        final float th = GlassMorphMath.fanThreshold(m, fanMembers);
                        final float prevPi = hasNormalMenuAnchor
                                ? GlassMorphMath.fanProgress(prevT, th)
                                : (closing ? absentPrevPhase : GlassMorphMath.fanProgress(absentPrevPhase, th));
                        final float pi = hasNormalMenuAnchor
                                ? GlassMorphMath.fanProgress(t, th)
                                : (closing ? absentPhase : GlassMorphMath.fanProgress(absentPhase, th));
                        if (advancing && hasNormalMenuAnchor) {
                            if (!closing) {
                                if (GlassMorphMath.shouldKickFanLand(true, s.landKicked, prevPi, pi)) {
                                    s.landKicked = true;
                                    s.recoil[1] = Math.min(MAX_RECOIL_VELOCITY, s.recoil[1] + GlassMorphMath.RECOIL_LAND_KICK);
                                }
                            } else if (pi < GlassMorphMath.FAN_LAND_TRIGGER_P) {
                                s.landKicked = false;
                            }
                        }

                        if (hasNormalMenuAnchor) {
                            final float seedHalf = Math.min(anchorDiam * 0.5f, s.restHalf * matchScale);
                            writeCircleRect(targetBox, s.restCx, s.restCy, s.restHalf);
                            GlassMorphMath.emergeSeedAnchor(anchorBox, targetBox, seedHalf,
                                    GlassMorphMath.SEED_INSET_FACTOR, seedOut);
                            s.cx[0] = GlassMorphMath.lerp(seedOut[0], s.restCx, pi);
                            s.cy[0] = GlassMorphMath.lerp(seedOut[1], s.restCy, pi);
                            s.half[0] = GlassMorphMath.lerp(seedHalf, s.restHalf, pi);
                            s.p[0] = pi;
                            final float distToAnchor = (float) Math.hypot(s.cx[0] - anchor.cx[0], s.cy[0] - anchor.cy[0]);
                            final float clearance = GlassMorphMath.fanAnchorClearance(distToAnchor, s.restHalf * 2f);
                            s.drawAlpha = GlassMorphMath.contentAlpha(pi, !closing, false) * clearance;
                            s.drawScale = s.restHalf > 0f ? (s.half[0] / s.restHalf) : 1f;
                            writeCircleRect(s.rect, s.cx[0], s.cy[0], s.half[0]);
                        } else {
                            // Absent right menu anchor (e.g. ChatActivity with avatar on right): materialize cleanly in place
                            // on native standalone actionModePills strictly outside the normal-header fade window.
                            final float sc = absentAnchorScale(pi);
                            s.cx[0] = s.restCx;
                            s.cy[0] = s.restCy;
                            s.half[0] = s.restHalf * sc;
                            s.p[0] = pi;
                            s.drawAlpha = GlassMorphMath.smoothstep(0f, 0.85f, pi);
                            s.drawScale = sc;
                            writeCircleRect(s.rect, s.cx[0], s.cy[0], s.half[0]);
                        }
                    }
                }

                // Keep any mid-absorb dynamic ghost slots stepping smoothly during fan close/open!
                if (advancing) {
                    stepGhostSlots(dt, smoothPx, closeK, closeZ, matchScale, liveAnchor, true);
                    stepSlotRecoils(dt, rk, rz);
                }

                final boolean allSubmerged = advancing && closing && allFanMembersSubmerged(smoothPx);
                final boolean reachedClose = advancing && closing && (fanState[0] <= 0f
                        || GlassMorphMath.atRest(fanState[0], fanState[1], 0f)
                        || (fanState[0] <= GlassMorphMath.FAN_CLOSE_SETTLE_T
                                && Math.abs(fanState[1]) <= GlassMorphMath.FAN_CLOSE_SETTLE_V)
                        || allSubmerged);

                if (reachedOpen) {
                    fanActive = false;
                    fanState[0] = 1f;
                    fanState[1] = 0f;
                    out.reachedOpen = true;
                    for (int i = 0; i < MAX_AM_SLOTS; i++) {
                        final AmSlot s = slots[i];
                        if (s.active && !s.ghost) {
                            s.cx[0] = s.restCx;
                            s.cx[1] = 0f;
                            s.cy[0] = s.restCy;
                            s.cy[1] = 0f;
                            s.half[0] = s.restHalf;
                            s.half[1] = 0f;
                            s.p[0] = 1f;
                            s.p[1] = 0f;
                            s.targetP = 1f;
                            s.inPlace = false;
                            s.replacedSwap = false;
                            s.replacedFromKey = null;
                            s.replacedOutStartAlpha = 0f;
                            s.replacedOutAlpha = 0f;
                            s.replacedOutBlurDp = 0f;
                            s.emergeFromSeed = false;
                            s.emergeAnchorKey = null;
                            s.wasBridged = false;
                            s.slideLeaderKey = null;
                            s.drawAlpha = 1f;
                            s.drawScale = 1f;
                            s.drawBlurDp = 0f;
                            writeCircleRect(s.rect, s.restCx, s.restCy, s.restHalf);
                        }
                    }
                } else if (reachedClose) {
                    if (!fanCoalesceKicked && fanPeakT >= GlassMorphMath.FAN_COALESCE_MIN_PEAK_T) {
                        fanCoalesceKicked = true;
                        if (hasNormalMenuAnchor) {
                            out.kickNormalMenuCoalesce = true;
                        }
                        out.kickNormalBackCoalesce = true;
                    }
                    snapClosed();
                    out.reachedClose = true;
                    return;
                } else {
                    out.alive = true;
                }
            } else if (actionModeOpen) {
                // 2. Dynamic in-Action-Mode swaps & slides (live items + absorbing ghosts)
                // Pass 2a: step independent live slots (emerging / sliding without leader) and absorbing ghosts first.
                for (int i = 0; i < MAX_AM_SLOTS; i++) {
                    final AmSlot s = slots[i];
                    if (!s.active || s.ghost || s.slideLeaderKey != null) {
                        continue;
                    }
                    if (dt > 0f) {
                        if (s.emergeFromSeed && !s.inPlace) {
                            final float prevCx = s.cx[0];
                            final float prevCy = s.cy[0];
                            final float prevHalf = s.half[0];
                            GlassMorphMath.springStep(s.p, 0, s.targetP, swapK, swapZ, dt);
                            if (GlassMorphMath.atRest(s.p[0], s.p[1], s.targetP)) {
                                s.p[0] = s.targetP;
                                s.p[1] = 0f;
                            }
                            final float uPos = dropTravelU(s.p[0]);
                            final float sc = dropRadiusScale(s.p[0], s.emergeSeedScale);
                            s.cx[0] = GlassMorphMath.lerp(s.emergeStartCx, s.restCx, uPos);
                            s.cy[0] = GlassMorphMath.lerp(s.emergeStartCy, s.restCy, uPos);
                            s.half[0] = s.restHalf * sc;
                            s.cx[1] = (s.cx[0] - prevCx) / dt;
                            s.cy[1] = (s.cy[0] - prevCy) / dt;
                            s.half[1] = (s.half[0] - prevHalf) / dt;
                        } else {
                            GlassMorphMath.springStep(s.cx, 0, s.restCx, swapK, swapZ, dt);
                            GlassMorphMath.springStep(s.cy, 0, s.restCy, swapK, swapZ, dt);
                            GlassMorphMath.springStep(s.half, 0, s.restHalf, swapK, swapZ, dt);
                            GlassMorphMath.springStep(s.p, 0, s.targetP, swapK, swapZ, dt);
                            if (GlassMorphMath.atRest(s.cx[0], s.cx[1], s.restCx, 300f)) {
                                s.cx[0] = s.restCx;
                                s.cx[1] = 0f;
                            }
                            if (GlassMorphMath.atRest(s.cy[0], s.cy[1], s.restCy, 300f)) {
                                s.cy[0] = s.restCy;
                                s.cy[1] = 0f;
                            }
                            if (GlassMorphMath.atRest(s.half[0], s.half[1], s.restHalf, 50f)) {
                                s.half[0] = s.restHalf;
                                s.half[1] = 0f;
                            }
                            if (GlassMorphMath.atRest(s.p[0], s.p[1], s.targetP)) {
                                s.p[0] = s.targetP;
                                s.p[1] = 0f;
                            }
                        }
                    }
                    if (s.p[0] >= 0.996f) {
                        s.p[0] = 1f;
                        s.p[1] = 0f;
                        s.replacedSwap = false;
                        s.replacedFromKey = null;
                        s.replacedOutStartAlpha = 0f;
                        s.replacedOutAlpha = 0f;
                        s.replacedOutBlurDp = 0f;
                        s.drawBlurDp = 0f;
                        s.emergeAnchorKey = null;
                        s.wasBridged = false;
                        // Only snap cx/cy/half when finishing an emerge or in-place reveal; never snap displaced
                        // settled surviving slots (which must smoothly compensate prevCx -> restCx with 0 px jump!).
                        if (s.emergeFromSeed || s.inPlace) {
                            s.cx[0] = s.restCx;
                            s.cx[1] = 0f;
                            s.cy[0] = s.restCy;
                            s.cy[1] = 0f;
                            s.half[0] = s.restHalf;
                            s.half[1] = 0f;
                            s.inPlace = false;
                            s.emergeFromSeed = false;
                        }
                    }
                }
                if (dt > 0f) {
                    stepGhostSlots(dt, smoothPx, ghostK, ghostZ, matchScale, null, false);
                    stepSlotRecoils(dt, rk, rz);
                }
                // Pass 2b: drive leader-coupled displaced slots synchronously with their emerging/absorbing leader.
                for (int i = 0; i < MAX_AM_SLOTS; i++) {
                    final AmSlot s = slots[i];
                    if (!s.active || s.ghost || s.slideLeaderKey == null) {
                        continue;
                    }
                    final int leaderIdx = findSlot(s.slideLeaderKey);
                    final AmSlot leader = leaderIdx >= 0 ? slots[leaderIdx] : null;
                    if (leader != null && leader.active && !leader.ghost && leader.p[0] < 0.995f) {
                        final float prevCx = s.cx[0];
                        final float u = leader.emergeFromSeed ? dropTravelU(leader.p[0]) : GlassMorphMath.clamp01(leader.p[0]);
                        final float nextCx = GlassMorphMath.lerp(s.slideStartCx, s.restCx, u);
                        s.cx[0] = nextCx;
                        s.cx[1] = dt > 0f ? (nextCx - prevCx) / dt : 0f;
                    } else if (leader != null && leader.active && leader.ghost) {
                        final float u = 1f - dropTravelU(leader.p[0]);
                        final float prevCx = s.cx[0];
                        float nextCx = GlassMorphMath.lerp(s.slideStartCx, s.restCx, u);
                        if (s.restCx > s.slideStartCx) {
                            final float maxSafeCx = leader.cx[0] - leader.half[0] - s.restHalf - 2f;
                            nextCx = Math.max(prevCx, Math.min(nextCx, maxSafeCx));
                        }
                        s.cx[0] = nextCx;
                        s.cx[1] = dt > 0f ? (nextCx - prevCx) / dt : 0f;
                    } else {
                        s.slideLeaderKey = null;
                        final float rem = s.restCx - s.cx[0];
                        final float maxV = (float) Math.sqrt(swapK) * Math.abs(rem);
                        if (rem >= 0f) {
                            s.cx[1] = Math.max(0f, Math.min(s.cx[1], maxV));
                        } else {
                            s.cx[1] = Math.min(0f, Math.max(s.cx[1], -maxV));
                        }
                        if (dt > 0f) {
                            GlassMorphMath.springStep(s.cx, 0, s.restCx, swapK, swapZ, dt);
                            if (GlassMorphMath.atRest(s.cx[0], s.cx[1], s.restCx, 300f)) {
                                s.cx[0] = s.restCx;
                                s.cx[1] = 0f;
                            }
                        }
                    }
                    s.cy[0] = s.restCy;
                    s.cy[1] = 0f;
                    s.half[0] = s.restHalf;
                    s.half[1] = 0f;
                    s.p[0] = 1f;
                    s.p[1] = 0f;
                }
                // Pass 2c: project final drawAlpha, non-bloating drawScale <= 1f, and live circle rects.
                for (int i = 0; i < MAX_AM_SLOTS; i++) {
                    final AmSlot s = slots[i];
                    if (!s.active || s.ghost) {
                        continue;
                    }
                    final float curP = GlassMorphMath.clamp01(s.p[0]);
                    final boolean posRest = GlassMorphMath.atRest(s.cx[0], s.cx[1], s.restCx, 300f)
                            && GlassMorphMath.atRest(s.cy[0], s.cy[1], s.restCy, 300f);
                    if (curP >= 0.996f) {
                        s.drawAlpha = 1f;
                        s.drawScale = s.restHalf > 0f ? Math.min(1f, s.half[0] / s.restHalf) : 1f;
                        s.drawBlurDp = 0f;
                        s.replacedFromKey = null;
                        s.replacedOutStartAlpha = 0f;
                        s.replacedOutAlpha = 0f;
                        s.replacedOutBlurDp = 0f;
                    } else {
                        float clearance = 1f;
                        if (!s.inPlace) {
                            for (int j = 0; j < MAX_AM_SLOTS; j++) {
                                if (j == i) {
                                    continue;
                                }
                                final AmSlot other = slots[j];
                                if (!other.active || other.ghost) {
                                    continue;
                                }
                                final float dist = (float) Math.hypot(s.cx[0] - other.cx[0], s.cy[0] - other.cy[0]);
                                clearance = Math.min(clearance,
                                        GlassMorphMath.fanAnchorClearance(dist, Math.max(s.restHalf, other.restHalf) * 2f));
                            }
                        }
                        final float iconRamp;
                        if (s.replacedSwap) {
                            s.replacedOutAlpha = s.replacedFromKey != null
                                    ? (s.replacedOutStartAlpha * replacedOutgoingIconAlpha(curP)) : 0f;
                            s.replacedOutBlurDp = s.replacedFromKey != null
                                    ? replacedOutgoingIconBlurDp(curP) : 0f;
                            if (s.replacedOutAlpha <= 0.004f) {
                                s.replacedFromKey = null;
                                s.replacedOutStartAlpha = 0f;
                                s.replacedOutAlpha = 0f;
                                s.replacedOutBlurDp = 0f;
                            }
                            iconRamp = replacedIncomingIconAlpha(curP);
                            s.drawBlurDp = replacedIncomingIconBlurDp(curP);
                        } else if (s.inPlace) {
                            s.drawBlurDp = 0f;
                            s.replacedOutBlurDp = 0f;
                            iconRamp = GlassMorphMath.contentAlpha(curP, true, true);
                        } else if (s.emergeAnchorKey != null) {
                            s.drawBlurDp = 0f;
                            s.replacedOutBlurDp = 0f;
                            // Phase-1-matched smooth reveal: clearance already gates dist <= 0.55*diam to 0.
                            iconRamp = GlassMorphMath.smoothstep(0.22f, 0.90f, curP);
                        } else {
                            s.drawBlurDp = 0f;
                            s.replacedOutBlurDp = 0f;
                            iconRamp = GlassMorphMath.smoothstep(0.22f, 0.90f, curP);
                        }
                        s.drawAlpha = (posRest && curP >= 0.996f) ? 1f : (iconRamp * clearance);
                        s.drawScale = s.replacedSwap
                                ? replacedIncomingIconScale(curP)
                                : (s.restHalf > 0f ? Math.min(1f, s.half[0] / s.restHalf) : 1f);
                    }
                    final float recScale = 1f + s.recoil[0];
                    writeCircleRect(s.rect, s.cx[0], s.cy[0], Math.max(1f, s.half[0] * recScale));
                    s.prevCx = s.restCx;
                    s.prevCy = s.restCy;
                    s.prevHalf = s.restHalf;
                    s.hasPrev = true;
                }
            }

            if (isAnimating()) {
                out.alive = true;
            }
        }

        private void stepGhostSlots(float dt, float smoothPx, float closeK, float closeZ,
                                    float matchScale, AmSlot fallbackAnchor, boolean kickAnchorRecoil) {
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                final AmSlot s = slots[i];
                if (!s.active || !s.ghost) {
                    continue;
                }
                final int anchorIdx = s.ghostAnchorKey != null ? findSlot(s.ghostAnchorKey) : -1;
                final AmSlot anchor = (anchorIdx >= 0 && !slots[anchorIdx].ghost)
                        ? slots[anchorIdx] : fallbackAnchor;
                final float prevCx = s.cx[0];
                final float prevCy = s.cy[0];
                final float prevHalf = s.half[0];
                GlassMorphMath.springStep(s.p, 0, 0f, closeK, closeZ, dt);
                if (s.p[0] <= 0f) {
                    s.p[0] = 0f;
                    s.p[1] = 0f;
                }
                final boolean finished;
                if (anchor != null) {
                    writeCircleRect(anchorBox, anchor.cx[0], anchor.cy[0], Math.max(1f, anchor.half[0]));
                    writeCircleRect(targetBox, s.ghostFullCx, s.ghostFullCy, Math.max(1f, s.restHalf));
                    final float targetHalf = Math.min(anchor.half[0], s.restHalf * matchScale);
                    final boolean anchorSlidingOntoGhost = !fanActive
                            && Math.abs(s.ghostFullCx - anchor.restCx) <= 1f
                            && Math.abs(s.ghostFullCy - anchor.restCy) <= 1f;
                    if (anchorSlidingOntoGhost) {
                        // Anchor is sliding directly into this ghost's spot: shrink in place with zero lateral wobble.
                        seedOut[0] = s.ghostFullCx;
                        seedOut[1] = s.ghostFullCy;
                    } else {
                        GlassMorphMath.emergeSeedAnchor(anchorBox, targetBox, targetHalf,
                                GlassMorphMath.SEED_INSET_FACTOR, seedOut);
                    }
                    final float uPos = dropTravelU(s.p[0]);
                    final float effSeedScale = s.restHalf > 0f ? Math.min(1f, targetHalf / s.restHalf) : matchScale;
                    final float sc = dropRadiusScale(s.p[0], effSeedScale);
                    s.cx[0] = GlassMorphMath.lerp(seedOut[0], s.ghostFullCx, uPos);
                    s.cy[0] = GlassMorphMath.lerp(seedOut[1], s.ghostFullCy, uPos);
                    s.half[0] = Math.min(s.restHalf, s.restHalf * sc);
                    if (dt > 0f) {
                        s.cx[1] = (s.cx[0] - prevCx) / dt;
                        s.cy[1] = (s.cy[0] - prevCy) / dt;
                        s.half[1] = (s.half[0] - prevHalf) / dt;
                    }
                    final float distToAnchor = (float) Math.hypot(s.cx[0] - anchor.cx[0], s.cy[0] - anchor.cy[0]);
                    final float diam = Math.max(s.restHalf, anchor.restHalf) * 2f;
                    s.drawAlpha = s.ghostStartAlpha * dynamicDropIconAlpha(s.p[0], distToAnchor, diam);
                    s.drawScale = s.restHalf > 0f ? Math.min(1f, s.half[0] / s.restHalf) : 1f;
                    writeCircleRect(s.rect, s.cx[0], s.cy[0], Math.max(1f, s.half[0]));
                    final float margin = GlassMorphMath.containmentMargin(s.rect, anchorBox);
                    // Once fully contained (margin >= 0.5px), packRightCluster already zeroes pairK = 0 via subPair;
                    // pass 0f so the ghost finishes cleanly on immersion without a dead k=0 merge hold.
                    final float kPx = margin >= 0.5f ? 0f : GlassMorphMath.mergeK(smoothPx, s.p[0]);
                    finished = s.p[0] <= 0.004f
                            || GlassMorphMath.canFinishAbsorb(s.p[0], 0f, margin, kPx, 0.01f);
                    if (finished && kickAnchorRecoil) {
                        anchor.recoil[1] = Math.min(MAX_RECOIL_VELOCITY,
                                anchor.recoil[1] + GlassMorphMath.RECOIL_COALESCE_KICK * 0.7f);
                    }
                } else {
                    s.cx[0] = s.ghostFullCx;
                    s.cy[0] = s.ghostFullCy;
                    s.cx[1] = 0f;
                    s.cy[1] = 0f;
                    s.half[0] = s.restHalf * absentAnchorScale(s.p[0]);
                    if (dt > 0f) {
                        s.half[1] = (s.half[0] - prevHalf) / dt;
                    }
                    s.drawAlpha = s.ghostStartAlpha * GlassMorphMath.smoothstep(0.22f, 0.90f, GlassMorphMath.clamp01(s.p[0]));
                    s.drawScale = s.restHalf > 0f ? Math.min(1f, s.half[0] / s.restHalf) : 1f;
                    writeCircleRect(s.rect, s.cx[0], s.cy[0], Math.max(1f, s.half[0]));
                    finished = s.p[0] <= 0.01f;
                }
                if (finished) {
                    s.clear();
                }
            }
        }

        private void stepSlotRecoils(float dt, float rk, float rz) {
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                final AmSlot s = slots[i];
                if (!s.active) {
                    continue;
                }
                if (s.ghost) {
                    s.recoil[0] = s.recoil[1] = 0f;
                    continue;
                }
                if (GlassMorphMath.atRest(s.recoil[0], s.recoil[1], 0f)) {
                    s.recoil[0] = 0f;
                    s.recoil[1] = 0f;
                    continue;
                }
                GlassMorphMath.springStep(s.recoil, 0, 0f, rk, rz, dt);
                if (GlassMorphMath.atRest(s.recoil[0], s.recoil[1], 0f)) {
                    s.recoil[0] = 0f;
                    s.recoil[1] = 0f;
                }
            }
        }

        private void computeRightAnchorBox(AmSlot anchor, float t, float[] outBox) {
            final float recScale = 1f + anchor.recoil[0];
            final float endHalf = Math.max(1f, anchor.restHalf * recScale);
            if (hasNormalMenuAnchor) {
                final float u = GlassMorphMath.clamp01(t);
                outBox[0] = GlassMorphMath.lerp(normalMenuAnchorRect[0], anchor.restCx - endHalf, u);
                outBox[1] = GlassMorphMath.lerp(normalMenuAnchorRect[1], anchor.restCy - endHalf, u);
                outBox[2] = GlassMorphMath.lerp(normalMenuAnchorRect[2], anchor.restCx + endHalf, u);
                outBox[3] = GlassMorphMath.lerp(normalMenuAnchorRect[3], anchor.restCy + endHalf, u);
            } else {
                final float h = endHalf * absentAnchorScale(t);
                writeCircleRect(outBox, anchor.restCx, anchor.restCy, h);
            }
        }

        private boolean allFanMembersSubmerged(float smoothPx) {
            if (!hasNormalMenuAnchor) {
                return fanState[0] <= 0.04f;
            }
            final int liveCount = collectLiveOrder();
            if (liveCount <= 1) {
                return fanState[0] <= 0.01f;
            }
            final AmSlot anchor = slots[orderBuf[0]];
            anchorBox[0] = anchor.rect[0];
            anchorBox[1] = anchor.rect[1];
            anchorBox[2] = anchor.rect[2];
            anchorBox[3] = anchor.rect[3];
            for (int m = 1; m < liveCount; m++) {
                final AmSlot s = slots[orderBuf[m]];
                final float margin = GlassMorphMath.containmentMargin(s.rect, anchorBox);
                final float absorbK = GlassMorphMath.mergeK(smoothPx, s.p[0]);
                if (!GlassMorphMath.canFinishAbsorb(s.p[0], 0f, margin, absorbK, 0.01f)) {
                    return false;
                }
            }
            return true;
        }

        private int collectLiveOrder() {
            int n = 0;
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                if (slots[i].active && !slots[i].ghost) {
                    orderBuf[n++] = i;
                }
            }
            for (int a = 0; a < n; a++) {
                for (int b = a + 1; b < n; b++) {
                    if (slots[orderBuf[b]].fanOrder < slots[orderBuf[a]].fanOrder) {
                        final int tmp = orderBuf[a];
                        orderBuf[a] = orderBuf[b];
                        orderBuf[b] = tmp;
                    }
                }
            }
            return n;
        }

        /**
         * Packs up to {@link #MERGE_MAX} right-cluster shapes (prioritizing anchor + moving/ghost/nearest slots)
         * into {@link #packRightShapes} with {@link GlassMorphMath#shouldKeepMergeSession} hysteresis.
         * Returns true when {@code mergeGlassRight} should draw this frame.
         */
        public boolean packRightCluster(float smoothPx, float density, float thicknessDp, int role) {
            packRightCount = 0;
            packRightMaxK = 0f;
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                slots[i].packedInMerge = false;
            }
            if (pendingFanOpen || (fanActive && !hasNormalMenuAnchor)) {
                mergeRightLatched = false;
                return false;
            }

            // Collect candidate indices:
            // - During fanActive: full right cluster (anchor + ghosts + moving + nearest resting up to MERGE_MAX).
            // - During local dynamic swaps (!fanActive): ONLY active ghost/emerging non-inPlace slots plus their
            //   immediate merge neighbors within bridge reach, keeping stationary buttons (delete/other) on native [idle]!
            int candCount = 0;
            final int liveCount = collectLiveOrder();
            final AmSlot fanAnchorSlot = (fanActive && liveCount > 0) ? slots[orderBuf[0]] : null;
            if (fanActive) {
                if (liveCount > 0) {
                    orderBuf[candCount++] = orderBuf[0]; // anchor always first
                }
                for (int i = 0; i < MAX_AM_SLOTS && candCount < MERGE_MAX; i++) {
                    if (slots[i].active && slots[i].ghost) {
                        orderBuf[candCount++] = i;
                    }
                }
                for (int r = 1; r < liveCount && candCount < MERGE_MAX; r++) {
                    final int slotIdx = findLiveByFanOrder(r);
                    if (slotIdx < 0 || containsInt(orderBuf, candCount, slotIdx)) {
                        continue;
                    }
                    final AmSlot s = slots[slotIdx];
                    if (s.p[0] < 0.995f || !GlassMorphMath.atRest(s.cx[0], s.cx[1], s.restCx, 300f)) {
                        orderBuf[candCount++] = slotIdx;
                    }
                }
                for (int r = 1; r < liveCount && candCount < MERGE_MAX; r++) {
                    final int slotIdx = findLiveByFanOrder(r);
                    if (slotIdx < 0 || containsInt(orderBuf, candCount, slotIdx)) {
                        continue;
                    }
                    orderBuf[candCount++] = slotIdx;
                }
            } else {
                // Local dynamic swap: gather ghosts and actively emerging (non-inPlace) slots first.
                int activeSeedCount = 0;
                for (int i = 0; i < MAX_AM_SLOTS && candCount < MERGE_MAX; i++) {
                    final AmSlot s = slots[i];
                    if (s.active && (s.ghost || (!s.inPlace && s.p[0] < 0.995f))) {
                        orderBuf[candCount++] = i;
                        activeSeedCount++;
                    }
                }
                if (activeSeedCount == 0) {
                    mergeRightLatched = false;
                    return false;
                }
                // Add only the slot's own merge anchor (or physically overlapping neighbor) so gliding siblings
                // like selectBetween (2-6dp away) stay on native [idle] glass instead of joining [copy forward].
                // Continuous replacedSwap pills (full-size opaque glass at restCx) remain eligible as merge anchors!
                for (int i = 0; i < MAX_AM_SLOTS && candCount < MERGE_MAX; i++) {
                    final AmSlot cand = slots[i];
                    if (!cand.active || cand.ghost || (cand.inPlace && !cand.replacedSwap) || containsInt(orderBuf, candCount, i)) {
                        continue;
                    }
                    boolean involved = false;
                    for (int a = 0; a < activeSeedCount; a++) {
                        final AmSlot act = slots[orderBuf[a]];
                        if ((act.ghost && act.ghostAnchorKey == cand.key)
                                || (!act.ghost && act.emergeAnchorKey == cand.key)
                                || GlassMorphMath.edgeGap(cand.rect, act.rect) <= 0f) {
                            involved = true;
                            break;
                        }
                    }
                    if (involved) {
                        orderBuf[candCount++] = i;
                    }
                }
            }

            if (candCount <= 1) {
                mergeRightLatched = false;
                return false;
            }

            boolean anyUnseparated = false;
            boolean anyActiveTransition = fanActive;
            boolean anyAbsorbing = isClosing();
            boolean hasGhost = false;
            Arrays.fill(packRightK, 0f);

            for (int i = 0; i < candCount; i++) {
                final AmSlot si = slots[orderBuf[i]];
                if (si.ghost) {
                    hasGhost = true;
                    anyAbsorbing = true;
                    anyActiveTransition = true;
                } else if (si.p[0] < 0.995f || !GlassMorphMath.atRest(si.cx[0], si.cx[1], si.restCx, 300f)) {
                    anyActiveTransition = true;
                }
            }

            // Pairwise gap-adaptive bridgeRadius & overlap check
            for (int i = 0; i < candCount; i++) {
                final AmSlot si = slots[orderBuf[i]];
                for (int j = i + 1; j < candCount; j++) {
                    final AmSlot sj = slots[orderBuf[j]];
                    final boolean sharedGhostSiblings = si.ghost && sj.ghost
                            && si.ghostAnchorKey != null && si.ghostAnchorKey == sj.ghostAnchorKey;
                    final boolean sharedEmergeSiblings = !si.ghost && !sj.ghost && !si.inPlace && !sj.inPlace
                            && si.emergeAnchorKey != null && si.emergeAnchorKey == sj.emergeAnchorKey;
                    final boolean pairedDynamic = fanActive
                            || (si.ghost && si.ghostAnchorKey == sj.key)
                            || (sj.ghost && sj.ghostAnchorKey == si.key)
                            || (!si.ghost && !si.inPlace && si.emergeAnchorKey == sj.key)
                            || (!sj.ghost && !sj.inPlace && sj.emergeAnchorKey == si.key)
                            || sharedGhostSiblings
                            || sharedEmergeSiblings;
                    final float gap = GlassMorphMath.edgeGap(si.rect, sj.rect);
                    if (!pairedDynamic && gap > 0f) {
                        continue;
                    }
                    final boolean contained = GlassMorphMath.isContainedIn(si.rect, sj.rect)
                            || GlassMorphMath.isContainedIn(sj.rect, si.rect);
                    boolean bothInAnchor = fanActive && fanAnchorSlot != null
                            && si != fanAnchorSlot && sj != fanAnchorSlot
                            && GlassMorphMath.isContainedIn(si.rect, fanAnchorSlot.rect)
                            && GlassMorphMath.isContainedIn(sj.rect, fanAnchorSlot.rect);
                    if (!bothInAnchor && !fanActive && sharedEmergeSiblings) {
                        final int ancIdx = findSlot(si.emergeAnchorKey);
                        if (ancIdx >= 0) {
                            final AmSlot anc = slots[ancIdx];
                            bothInAnchor = (GlassMorphMath.isContainedIn(si.rect, anc.rect)
                                    && GlassMorphMath.isContainedIn(sj.rect, anc.rect))
                                    || (si.p[0] <= 0.02f && sj.p[0] <= 0.02f);
                        }
                    }
                    final boolean subPair = bothInAnchor
                            || isSubmergedFanPair(fanActive, si.p[0], fanActive, sj.p[0], contained);
                    final float minP = Math.min(glassPresence(si), glassPresence(sj));
                    final float restGap = pairRestGap(si, sj);
                    float pairK = subPair ? 0f : pairBridgeRadius(smoothPx, minP, gap, restGap);
                    if (fanActive && gap <= 0f && !subPair && anyActiveTransition && pairK <= 0.001f) {
                        pairK = Math.max(pairK, pairBridgeRadius(smoothPx, Math.max(minP, 0.5f), gap, restGap));
                    }
                    if (!fanActive) {
                        final boolean neckConnected = gap <= 0f || pairK > gap * 2f;
                        if (!si.ghost && !si.inPlace && si.emergeAnchorKey == sj.key) {
                            if (si.wasBridged && !neckConnected && gap > 0f) {
                                si.recoil[1] = Math.min(MAX_RECOIL_VELOCITY,
                                        si.recoil[1] + GlassMorphMath.RECOIL_PINCH_KICK * 0.65f);
                            }
                            si.wasBridged = neckConnected;
                        } else if (!sj.ghost && !sj.inPlace && sj.emergeAnchorKey == si.key) {
                            if (sj.wasBridged && !neckConnected && gap > 0f) {
                                sj.recoil[1] = Math.min(MAX_RECOIL_VELOCITY,
                                        sj.recoil[1] + GlassMorphMath.RECOIL_PINCH_KICK * 0.65f);
                            }
                            sj.wasBridged = neckConnected;
                        }
                    }
                    if (pairK > 0f) {
                        packRightK[i] = Math.max(packRightK[i], pairK);
                        packRightK[j] = Math.max(packRightK[j], pairK);
                        packRightMaxK = Math.max(packRightMaxK, pairK);
                    }
                    if (GlassMorphMath.shouldMergePair(pairK, gap)) {
                        anyUnseparated = true;
                    }
                }
            }

            // For dynamic in-Action-Mode pair swaps (no fan, no absorbing ghost), release mergeGlassRight
            // immediately once the neck cleanly pinches off (k <= MERGE_EXIT_K_PX && gap > 0) so separated
            // circles never linger in [merge k=0] for ~150 ms while their springs settle.
            if (!fanActive && !hasGhost && !anyUnseparated && packRightMaxK <= GlassMorphMath.MERGE_EXIT_K_PX) {
                mergeRightLatched = false;
                return false;
            }
            final boolean keep = GlassMorphMath.shouldKeepMergeSession(
                    mergeRightLatched, (anyActiveTransition && anyUnseparated) || hasGhost, false, anyAbsorbing, anyActiveTransition, packRightMaxK);
            mergeRightLatched = keep;
            if (!keep) {
                return false;
            }

            packRightCount = candCount;
            for (int i = 0; i < candCount; i++) {
                final AmSlot s = slots[orderBuf[i]];
                s.packedInMerge = true;
                final float l = s.rect[0], t = s.rect[1], r = s.rect[2], b = s.rect[3];
                final float w = Math.max(1f, r - l), h = Math.max(1f, b - t);
                final float rad = Math.min(w, h) * 0.5f;
                final int o = i * MERGE_STRIDE_EXT;
                packRightShapes[o] = l;
                packRightShapes[o + 1] = t;
                packRightShapes[o + 2] = r;
                packRightShapes[o + 3] = b;
                packRightShapes[o + 4] = rad;
                packRightShapes[o + 5] = 0f;
                packRightShapes[o + 6] = 0f;
                packRightShapes[o + 7] = 0f;
                packRightShapes[o + 8] = 0f;
                packRightShapes[o + 9] = 0f;
                packRightShapes[o + 10] = 0f;
                packRightShapes[o + 11] = 0f;
                packRightShapes[o + 12] = 0f;
                packRightShapes[o + 13] = 0f;
                packRightShapes[o + 14] = 0f;
                packRightShapes[o + 15] = role;
                final float refSide = Math.max(1f, s.restHalf * 2f);
                packRightScale[i] = GlassMorphMath.clamp01(Math.min(w, h) / refSide);
                packRightBevel[i] = opticalBevelPx(Math.min(w, h), density, thicknessDp);
                final int ro = i * 4;
                packedRects[ro] = l;
                packedRects[ro + 1] = t;
                packedRects[ro + 2] = r;
                packedRects[ro + 3] = b;
            }
            return true;
        }

        private float glassPresence(AmSlot s) {
            return (!fanActive && s.replacedSwap) ? 1f : s.p[0];
        }

        private float pairRestGap(AmSlot a, AmSlot b) {
            final float ax = a.ghost && a.hasPrev ? a.prevCx : a.restCx;
            final float ay = a.ghost && a.hasPrev ? a.prevCy : a.restCy;
            final float ah = a.ghost && a.hasPrev ? a.prevHalf : a.restHalf;
            final float bx = b.ghost && b.hasPrev ? b.prevCx : b.restCx;
            final float by = b.ghost && b.hasPrev ? b.prevCy : b.restCy;
            final float bh = b.ghost && b.hasPrev ? b.prevHalf : b.restHalf;
            writeCircleRect(anchorBox, ax, ay, ah);
            writeCircleRect(targetBox, bx, by, bh);
            return Math.max(0f, GlassMorphMath.edgeGap(anchorBox, targetBox));
        }

        /**
         * Returns true if an overflow ({@code > MERGE_MAX}) slot overlaps any packed {@code mergeGlassRight} shape
         * and must suppress its standalone {@code actionModePills} draw to prevent Venn double-overdraw.
         */
        public boolean shouldSuppressOverflowSlot(AmSlot slot) {
            if (slot == null || !slot.active) {
                return true;
            }
            if (slot.packedInMerge) {
                return true;
            }
            if (!mergeRightLatched || packRightCount <= 0) {
                return false;
            }
            for (int i = 0; i < packRightCount; i++) {
                final int ro = i * 4;
                anchorBox[0] = packedRects[ro];
                anchorBox[1] = packedRects[ro + 1];
                anchorBox[2] = packedRects[ro + 2];
                anchorBox[3] = packedRects[ro + 3];
                if (GlassMorphMath.edgeGap(slot.rect, anchorBox) <= 0f) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Packs the Left Action Mode cluster (anchor {@code back} or {@code close} + optional emerging
         * {@code counter} / separated {@code close}, {@code <= 3} shapes) into {@link #packLeftShapes}.
         */
        public boolean packLeftCluster(float[] anchorRect, boolean hasAnchor,
                                       float[] counterRestRect, boolean hasCounter,
                                       float[] extraCloseRestRect, boolean hasExtraClose,
                                       float smoothPx, float density, float thicknessDp, int role,
                                       float matchScale, float[] outCounterRect, float[] outExtraCloseRect) {
            packLeftCount = 0;
            packLeftMaxK = 0f;
            leftCompanionsSubmerged = false;
            if (!fanActive || pendingFanOpen || !hasAnchor) {
                mergeLeftLatched = false;
                if (hasCounter && outCounterRect != null) {
                    System.arraycopy(counterRestRect, 0, outCounterRect, 0, 4);
                }
                if (hasExtraClose && outExtraCloseRect != null) {
                    System.arraycopy(extraCloseRestRect, 0, outExtraCloseRect, 0, 4);
                }
                return false;
            }
            final float t = GlassMorphMath.clamp01(fanState[0]);
            final boolean closing = isClosing();
            final float leftT = (!closing && !hasNormalMenuAnchor) ? absentAnchorPhase(t, false) : t;
            final float pi = leftCompanionProgress(leftT, closing);
            final float posU = closing ? pi : dropTravelU(pi);
            final float sizeSc = dropRadiusScale(pi, matchScale);
            final float aH = Math.max(1f, anchorRect[3] - anchorRect[1]);

            int n = 0;
            packLeftRect(n++, anchorRect, 1f, 0f, density, thicknessDp, role);
            boolean counterContained = !hasCounter;
            boolean extraCloseContained = !hasExtraClose;

            if (hasCounter) {
                final float cRestW = Math.max(1f, counterRestRect[2] - counterRestRect[0]);
                final float cRestH = Math.max(1f, counterRestRect[3] - counterRestRect[1]);
                final float seedSide = Math.min(aH, cRestH * matchScale);
                GlassMorphMath.emergeSeedAnchor(anchorRect, counterRestRect, seedSide * 0.5f,
                        GlassMorphMath.SEED_INSET_FACTOR, seedOut);
                final float cRestCx = (counterRestRect[0] + counterRestRect[2]) * 0.5f;
                final float cRestCy = (counterRestRect[1] + counterRestRect[3]) * 0.5f;
                final float curCx = GlassMorphMath.lerp(seedOut[0], cRestCx, posU);
                final float curCy = GlassMorphMath.lerp(seedOut[1], cRestCy, posU);
                final float curH = Math.max(seedSide, cRestH * sizeSc);
                final float curW = Math.max(curH, GlassMorphMath.lerp(seedSide, cRestW, dropRadiusScale(pi, seedSide / cRestW)));
                targetBox[0] = curCx - curW * 0.5f;
                targetBox[1] = curCy - curH * 0.5f;
                targetBox[2] = curCx + curW * 0.5f;
                targetBox[3] = curCy + curH * 0.5f;
                if (outCounterRect != null) {
                    System.arraycopy(targetBox, 0, outCounterRect, 0, 4);
                }
                final float gap = GlassMorphMath.edgeGap(anchorRect, targetBox);
                final float restGap = Math.max(0f, GlassMorphMath.edgeGap(anchorRect, counterRestRect));
                counterContained = pi <= 0.02f || GlassMorphMath.isContainedIn(targetBox, anchorRect);
                final float k = counterContained ? 0f : pairBridgeRadius(smoothPx, pi, gap, restGap);
                packLeftK[0] = Math.max(packLeftK[0], k);
                packLeftK[n] = k;
                packLeftMaxK = Math.max(packLeftMaxK, k);
                packLeftRect(n++, targetBox, GlassMorphMath.clamp01(curH / cRestH), k, density, thicknessDp, role);
            }

            if (hasExtraClose && n < MERGE_MAX) {
                final float eRestW = Math.max(1f, extraCloseRestRect[2] - extraCloseRestRect[0]);
                final float eRestH = Math.max(1f, extraCloseRestRect[3] - extraCloseRestRect[1]);
                final float seedSide = Math.min(aH, eRestH * matchScale);
                GlassMorphMath.emergeSeedAnchor(anchorRect, extraCloseRestRect, seedSide * 0.5f,
                        GlassMorphMath.SEED_INSET_FACTOR, seedOut);
                final float eRestCx = (extraCloseRestRect[0] + extraCloseRestRect[2]) * 0.5f;
                final float eRestCy = (extraCloseRestRect[1] + extraCloseRestRect[3]) * 0.5f;
                final float curCx = GlassMorphMath.lerp(seedOut[0], eRestCx, posU);
                final float curCy = GlassMorphMath.lerp(seedOut[1], eRestCy, posU);
                final float curH = Math.max(seedSide, eRestH * sizeSc);
                final float curW = Math.max(curH, eRestW * sizeSc);
                targetBox[0] = curCx - curW * 0.5f;
                targetBox[1] = curCy - curH * 0.5f;
                targetBox[2] = curCx + curW * 0.5f;
                targetBox[3] = curCy + curH * 0.5f;
                if (outExtraCloseRect != null) {
                    System.arraycopy(targetBox, 0, outExtraCloseRect, 0, 4);
                }
                final float gap = GlassMorphMath.edgeGap(anchorRect, targetBox);
                final float restGap = Math.max(0f, GlassMorphMath.edgeGap(anchorRect, extraCloseRestRect));
                extraCloseContained = pi <= 0.02f || GlassMorphMath.isContainedIn(targetBox, anchorRect);
                final float k = extraCloseContained ? 0f : pairBridgeRadius(smoothPx, pi, gap, restGap);
                packLeftK[0] = Math.max(packLeftK[0], k);
                packLeftK[n] = k;
                packLeftMaxK = Math.max(packLeftMaxK, k);
                packLeftRect(n++, targetBox, GlassMorphMath.clamp01(curH / eRestH), k, density, thicknessDp, role);
            }

            if (n <= 1) {
                mergeLeftLatched = false;
                return false;
            }
            if (closing && counterContained && extraCloseContained
                    && packLeftMaxK <= GlassMorphMath.MERGE_EXIT_K_PX) {
                // Release mergeGlassLeft on the exact closing frame all companions finish submerging into ←
                // so the anchor returns cleanly to [idle] while submerged companions stay suppressed.
                leftCompanionsSubmerged = true;
                mergeLeftLatched = false;
                return false;
            }
            if (!closing && counterContained && extraCloseContained && pi <= 0.02f) {
                // Absent-anchor open stagger (t <= 0.25): keep ← on [idle] while companions stay suppressed inside it.
                leftCompanionsSubmerged = true;
                mergeLeftLatched = false;
                return false;
            }
            final boolean anyUnsep = packLeftMaxK > GlassMorphMath.MERGE_EXIT_K_PX
                    || (hasCounter && outCounterRect != null && GlassMorphMath.edgeGap(anchorRect, outCounterRect) <= 0f)
                    || (hasExtraClose && outExtraCloseRect != null && GlassMorphMath.edgeGap(anchorRect, outExtraCloseRect) <= 0f);
            if (!closing && !anyUnsep && packLeftMaxK <= GlassMorphMath.MERGE_EXIT_K_PX) {
                // Clean post-pinch-off hand-over on open: no dead k=0 merge hold on ← while fan settles.
                mergeLeftLatched = false;
                return false;
            }
            final boolean keep = GlassMorphMath.shouldKeepMergeSession(
                    mergeLeftLatched, anyUnsep, false, closing, fanActive, packLeftMaxK);
            mergeLeftLatched = keep;
            if (!keep) {
                return false;
            }
            packLeftCount = n;
            return true;
        }

        private void packLeftRect(int idx, float[] r, float scale, float k, float density, float thicknessDp, int role) {
            final float w = Math.max(1f, r[2] - r[0]);
            final float h = Math.max(1f, r[3] - r[1]);
            final float rad = Math.min(w, h) * 0.5f;
            final int o = idx * MERGE_STRIDE_EXT;
            packLeftShapes[o] = r[0];
            packLeftShapes[o + 1] = r[1];
            packLeftShapes[o + 2] = r[2];
            packLeftShapes[o + 3] = r[3];
            packLeftShapes[o + 4] = rad;
            packLeftShapes[o + 5] = 0f;
            packLeftShapes[o + 6] = 0f;
            packLeftShapes[o + 7] = 0f;
            packLeftShapes[o + 8] = 0f;
            packLeftShapes[o + 9] = 0f;
            packLeftShapes[o + 10] = 0f;
            packLeftShapes[o + 11] = 0f;
            packLeftShapes[o + 12] = 0f;
            packLeftShapes[o + 13] = 0f;
            packLeftShapes[o + 14] = 0f;
            packLeftShapes[o + 15] = role;
            packLeftK[idx] = k;
            packLeftScale[idx] = scale;
            packLeftBevel[idx] = opticalBevelPx(Math.min(w, h), density, thicknessDp);
        }

        private int findLiveByFanOrder(int rank) {
            for (int i = 0; i < MAX_AM_SLOTS; i++) {
                if (slots[i].active && !slots[i].ghost && slots[i].fanOrder == rank) {
                    return i;
                }
            }
            return -1;
        }

        private static boolean containsInt(int[] arr, int len, int val) {
            for (int i = 0; i < len; i++) {
                if (arr[i] == val) {
                    return true;
                }
            }
            return false;
        }

        public static void writeCircleRect(float[] out, float cx, float cy, float half) {
            final float h = Math.max(0.5f, half);
            out[0] = cx - h;
            out[1] = cy - h;
            out[2] = cx + h;
            out[3] = cy + h;
        }
    }
}
