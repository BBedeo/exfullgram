package app.exteraless.appearance.morph;

/**
 * The math of the Liquid Glass morph engine, without Android: the iOS springs, the union radius of the drops and where
 * a drop comes out of its neighbour. Constants from the iOS 27 navigation bar glass animation (see the RFC
 * docs/designs/liquid-glass-morph-engine.md, kept locally).
 */
public final class GlassMorphMath {

    private GlassMorphMath() {
    }

    /** iOS: how long the matched drops wait before flowing in, and the most they add for the way they go. */
    public static final float MATCHED_MIN_DELAY = 0.083f;
    public static final float MATCHED_MAX_DELAY = 0.166f;
    public static final float MATCHED_DELAY_FACTOR = 0.33f;
    /** iOS: the most a drop grows over its size when it materializes without a neighbour, and the points it adds. */
    public static final float MATERIALIZE_MAX_SCALE = 1.2f;
    public static final float MATERIALIZE_EXTRA = 16f;
    /** Floor (px) for keeping the merge union active across positive gaps before clean Level B hand-over. */
    public static final float MERGE_EXIT_K_PX = 0.05f;
    /** Presence threshold under which a cleanly contained drop can fold into its parent without a pop. */
    public static final float ABSORB_SEAMLESS_PRESENCE = 0.15f;
    /** Remaining fraction of radial slack keeping a budding seed tucked strictly inside its partner's facing edge. */
    public static final float SEED_INSET_FACTOR = 0.38f;
    /** Surface-tension radial micro-impulse spring parameters (+3..4% swell on bud, pinch-off, landing, coalescence). */
    public static final float RECOIL_RESPONSE = 0.28f, RECOIL_BOUNCE = 0.45f;
    public static final float RECOIL_BUD_KICK = 1.45f, RECOIL_PINCH_KICK = 1.60f, RECOIL_COALESCE_KICK = 1.70f;
    public static final float RECOIL_LAND_KICK = 1.35f;
    /** Real-time tactile glass press lift spring (+8% max scale, plush 0.28s / 0.86 damping) and tap latch level. */
    public static final float PRESS_RESPONSE = 0.28f, PRESS_BOUNCE = 0.14f;
    public static final float PRESS_SCALE_DELTA = 0.08f, PRESS_MIN_TAP_LEVEL = 0.28f;
    /** Master-spring fan curve top C1 ease-out knee width and tight anchor-body icon fade multiples. */
    public static final float FAN_TOP_KNEE = 0.22f;
    public static final float FAN_STIFFNESS_SCALE = 0.45f;
    /** Softer underdamped close spring (clamped at t = 0) matching open's visible travel without an asymptotic tail. */
    public static final float FAN_CLOSE_STIFFNESS_SCALE = 0.21f;
    public static final float FAN_CLOSE_DAMPING_SCALE = 0.84f, FAN_CLOSE_MIN_DAMPING = 0.72f;
    public static final float FAN_CLOSE_SETTLE_T = 0.004f, FAN_CLOSE_SETTLE_V = 0.06f;
    /** Master progress {@code t} crossing downward that peaks anchor inhale recoil right at full immersion. */
    public static final float FAN_COALESCE_TRIGGER_T = 0.058f;
    /** Minimum peak master progress {@code t} reached before a close earns the anchor inhale recoil pulse. */
    public static final float FAN_COALESCE_MIN_PEAK_T = 0.25f;
    /** Per-button progress {@code p_i} crossing upward that triggers each drop's radial landing breath on open. */
    public static final float FAN_LAND_TRIGGER_P = 0.90f;
    public static final float FAN_ANCHOR_CLEAR_START = 0.55f, FAN_ANCHOR_CLEAR_END = 0.72f;

    /** The stiffness of an iOS spring of this response (s): {@code (2π / response)²}. */
    public static float stiffness(float response) {
        final double w = 2 * Math.PI / response;
        return (float) (w * w);
    }

    /** The damping ratio of an iOS spring of this bounce. */
    public static float dampingRatio(float bounce) {
        return 1f - bounce;
    }

    /**
     * Moves a damped spring {@code dt} seconds on towards {@code target}, exactly (the closed form, so the frame rate
     * does not change the path). {@code state[o]} is the position, {@code state[o + 1]} the velocity; both carry over,
     * so a new target turns the spring around with its speed.
     */
    public static void springStep(float[] state, int o, float target, float stiffness, float damping, float dt) {
        if (dt <= 0f) {
            return;
        }
        final double x0 = state[o] - target, v0 = state[o + 1];
        final double w = Math.sqrt(Math.max(stiffness, 1e-4f));
        final double z = Math.max(damping, 0f);
        final double x, v;
        if (Math.abs(z - 1.0) < 1e-4) {
            final double b = v0 + w * x0, e = Math.exp(-w * dt);
            x = (x0 + b * dt) * e;
            v = (b - w * (x0 + b * dt)) * e;
        } else if (z < 1.0) {
            final double wd = w * Math.sqrt(1 - z * z);
            final double b = (v0 + z * w * x0) / wd, e = Math.exp(-z * w * dt);
            final double c = Math.cos(wd * dt), s = Math.sin(wd * dt);
            x = e * (x0 * c + b * s);
            v = e * (c * (b * wd - z * w * x0) - s * (x0 * wd + z * w * b));
        } else {
            final double r = w * Math.sqrt(z * z - 1);
            final double r1 = -z * w + r, r2 = -z * w - r;
            final double c2 = (v0 - r1 * x0) / (r2 - r1), c1 = x0 - c2;
            final double e1 = Math.exp(r1 * dt), e2 = Math.exp(r2 * dt);
            x = c1 * e1 + c2 * e2;
            v = r1 * c1 * e1 + r2 * c2 * e2;
        }
        state[o] = (float) (target + x);
        state[o + 1] = (float) v;
    }

    /** Tight rest gate so springs settle asymptotically without a visible last-frame jump. */
    public static boolean atRest(float position, float velocity, float target, float scale) {
        return Math.abs(position - target) <= 0.0005f * scale && Math.abs(velocity) <= 0.003f * scale;
    }

    public static boolean atRest(float position, float velocity, float target) {
        return atRest(position, velocity, target, 1f);
    }

    /**
     * The radius of the union of the drops at morph progress {@code p}: rises immediately from 0 as a drop buds,
     * peaks mid-separation, and pinches cleanly to 0 before final rest. {@code p} is clamped against bounce overshoot.
     */
    public static float mergeK(float smoothness, float p) {
        final float u = clamp01(p);
        if (smoothness <= 0f || u <= 0f || u >= 0.98f) {
            return 0f;
        }
        final float rise = smoothstep(0f, 0.08f, u);
        final float release = smoothstep(0.98f, 0.88f, u);
        return smoothness * rise * release;
    }

    /** Signed gap (px) between two (left, top, right, bottom) rects; negative when overlapping, 0 when touching. */
    public static float edgeGap(float[] a, float[] b) {
        final float dx = Math.max(0f, Math.max(a[0] - b[2], b[0] - a[2]));
        final float dy = Math.max(0f, Math.max(a[1] - b[3], b[1] - a[3]));
        if (dx > 0f || dy > 0f) {
            return (float) Math.hypot(dx, dy);
        }
        final float overlapX = Math.min(a[2], b[2]) - Math.max(a[0], b[0]);
        final float overlapY = Math.min(a[3], b[3]) - Math.max(a[1], b[1]);
        return -Math.min(overlapX, overlapY);
    }

    /**
     * Viscous SDF union radius (px) from progress {@code p} and edge gap {@code edgeGapPx}: forms smoothly as a drop
     * peels off from its neighbour and pinches strictly to 0 well before resting hand-over.
     */
    public static float bridgeRadius(float smoothnessPx, float p, float edgeGapPx) {
        final float u = clamp01(p);
        if (smoothnessPx <= 0f || u <= 0f || u >= 0.98f) {
            return 0f;
        }
        final float rise = smoothstep(0f, 0.08f, u);
        final float release = smoothstep(0.98f, 0.88f, u);
        final float reach = smoothstep(smoothnessPx * 0.45f, smoothnessPx * 0.12f, edgeGapPx);
        return Math.max(0f, smoothnessPx * rise * release * reach);
    }

    /** Excludes hidden/rested blobs ({@code presence <= 0.001}) unless actively emerging toward visible. */
    public static boolean shouldIncludeInMerge(float presence, boolean transitioning, float targetPresence) {
        return presence > 0.001f || (transitioning && targetPresence >= 0.5f);
    }

    /** True while two drops overlap or any visible SDF blend radius remains above {@link #MERGE_EXIT_K_PX}. */
    public static boolean shouldMergePair(float kPx, float edgeGapPx) {
        return edgeGapPx <= 0f || kPx > MERGE_EXIT_K_PX;
    }

    /**
     * Radial containment margin (px) of {@code inner}'s inscribed circle inside {@code outer}'s capsule
     * ({@code >= 0.5f} when cleanly contained; {@code -Float.MAX_VALUE} when either rect is empty).
     */
    public static float containmentMargin(float[] inner, float[] outer) {
        final float iw = inner[2] - inner[0], ih = inner[3] - inner[1];
        final float ow = outer[2] - outer[0], oh = outer[3] - outer[1];
        if (iw <= 0f || ih <= 0f || ow <= 0f || oh <= 0f) {
            return -Float.MAX_VALUE;
        }
        final float icx = (inner[0] + inner[2]) * 0.5f, icy = (inner[1] + inner[3]) * 0.5f;
        final float ocx = (outer[0] + outer[2]) * 0.5f, ocy = (outer[1] + outer[3]) * 0.5f;
        final float ir = Math.min(iw, ih) * 0.5f;
        final float ohw = ow * 0.5f, ohh = oh * 0.5f, or = Math.min(ohw, ohh);
        final float dx = Math.max(0f, Math.abs(icx - ocx) - (ohw - or));
        final float dy = Math.max(0f, Math.abs(icy - ocy) - (ohh - or));
        return or - ir - (float) Math.hypot(dx, dy);
    }

    /** True when the inscribed circle of {@code inner} lies strictly inside the capsule of {@code outer} (0.5 px margin). */
    public static boolean isContainedIn(float[] inner, float[] outer) {
        return containmentMargin(inner, outer) >= 0.5f;
    }

    /** True when an absorbing drop is hidden inside its partner cleanly enough to hide without a pop. */
    public static boolean canFinishAbsorb(float presence, float targetPresence, float marginPx,
                                          float mergeKPx, float finishPresence) {
        if (targetPresence >= 0.5f || marginPx < 0.5f) {
            return false;
        }
        return presence <= finishPresence
                || (presence <= ABSORB_SEAMLESS_PRESENCE && marginPx >= Math.max(0.5f, mergeKPx));
    }

    /** Keeps an absorbing drop visible while still outside its anchor even if spring presence undershoots 0. */
    public static float absorbVisualPresence(float springP, float distToAnchor, float restDist) {
        if (restDist <= 1e-3f) {
            return springP;
        }
        return Math.max(springP, clamp01(distToAnchor / restDist));
    }

    /** Allows absorb() to snap straight to GONE only if the drop is still queued to bud and either never drawn or submerged. */
    public static boolean canHideImmediatelyOnAbsorb(boolean waitingToEmerge, boolean drawnSinceShow,
                                                     float presence, float containmentMarginPx) {
        if (!waitingToEmerge) {
            return false;
        }
        return !drawnSinceShow || (presence <= 0.001f && containmentMarginPx >= 0.5f);
    }

    /**
     * Hysteresis latch keeping Level B active continuously while any overlap/bridge remains ({@code k > MERGE_EXIT_K_PX})
     * or any emerge/absorb transition (including queued wave links) is still alive, exiting to idle only once every neck
     * has fully decayed to 0 and cluster transitions have finished.
     */
    public static boolean shouldKeepMergeSession(boolean wasMerging, boolean anyUnseparated,
                                                 boolean anyPendingWave, boolean anyAbsorbing,
                                                 boolean anyActiveTransition, float maxEffectiveKPx) {
        if (anyUnseparated || maxEffectiveKPx > MERGE_EXIT_K_PX) {
            return true;
        }
        return wasMerging && (anyPendingWave || anyAbsorbing || anyActiveTransition);
    }

    /**
     * Forward-biased seed origin tucked strictly inside {@code partner}'s edge facing {@code target} (at least 0.6 px
     * radial clearance when slack permits) so emerging drops peek out within the first few frames without a frame-0 stub.
     */
    public static void emergeSeedAnchor(float[] partner, float[] target, float seedRadius, float insetFactor, float[] out) {
        chainAnchor(partner, target, out);
        final float pw = Math.max(0f, partner[2] - partner[0]);
        final float ph = Math.max(0f, partner[3] - partner[1]);
        final float slack = Math.max(0f, Math.min(pw, ph) * 0.5f - Math.max(0f, seedRadius));
        if (slack <= 0f) {
            return;
        }
        final float tuck = Math.min(slack, Math.max(0.6f, slack * clamp01(insetFactor)));
        final float offset = Math.max(0f, slack - tuck);
        if (offset <= 0f) {
            return;
        }
        final float tcx = (target[0] + target[2]) * 0.5f;
        final float tcy = (target[1] + target[3]) * 0.5f;
        final float dx = tcx - out[0];
        final float dy = tcy - out[1];
        final float dist = (float) Math.hypot(dx, dy);
        if (dist <= 1e-4f) {
            return;
        }
        final float step = Math.min(offset, dist);
        out[0] += (dx / dist) * step;
        out[1] += (dy / dist) * step;
    }

    /**
     * Concentric anchor on {@code partner}'s inner capsule spine nearest to {@code target}'s centre: exact centre for
     * circles, nearest rounded-cap centre for wide capsules, keeping seeds of diameter {@code <= min(w, h)} submerged.
     */
    public static void chainAnchor(float[] partner, float[] target, float[] out) {
        final float ocx = (partner[0] + partner[2]) * 0.5f;
        final float ocy = (partner[1] + partner[3]) * 0.5f;
        final float ohw = Math.max(0f, (partner[2] - partner[0]) * 0.5f);
        final float ohh = Math.max(0f, (partner[3] - partner[1]) * 0.5f);
        final float or = Math.min(ohw, ohh);
        final float sx = ohw - or;
        final float sy = ohh - or;
        final float tcx = (target[0] + target[2]) * 0.5f;
        final float tcy = (target[1] + target[3]) * 0.5f;
        out[0] = Math.max(ocx - sx, Math.min(ocx + sx, tcx));
        out[1] = Math.max(ocy - sy, Math.min(ocy + sy, tcy));
    }

    /** Content icon/label alpha: stays hidden while sharing a drop with its partner, clears smoothly once separated. */
    public static float contentAlpha(float p, boolean appearing, boolean materialize) {
        final float u = clamp01(p);
        if (materialize) {
            return u;
        }
        return smoothstep(0.22f, 0.78f, u);
    }

    /** Synchronized glass backing alpha: strictly 1:1 with {@link #contentAlpha} on materialize (no empty ghost ring). */
    public static float glassAlpha(float p, boolean appearing, boolean materialize) {
        final float u = clamp01(p);
        if (materialize) {
            return u;
        }
        return smoothstep(0f, 0.35f, u);
    }

    /** Symmetric crossfade alpha for capsule label swaps (incoming uses {@code u}, outgoing uses {@code 1 - u}). */
    public static float crossfadeAlpha(float u) {
        return smoothstep(0.18f, 0.96f, clamp01(u));
    }

    /** iOS: the scale a drop starts from when it materializes without a neighbour; {@code length} in dp. */
    public static float materializeScale(float length) {
        if (length <= 0f) {
            return MATERIALIZE_MAX_SCALE;
        }
        return Math.min(MATERIALIZE_MAX_SCALE, (length + MATERIALIZE_EXTRA) / length);
    }

    /** iOS ScalePulse: the new set rises at once, the old set's height falls after 0.113 s and its width after 0.142 s. */
    public static final float PULSE_UP_RESPONSE = 0.292f, PULSE_UP_BOUNCE = 0.5f;
    public static final float PULSE_DOWN_RESPONSE = 0.416f, PULSE_DOWN_HEIGHT_BOUNCE = 0.416f, PULSE_DOWN_WIDTH_BOUNCE = 0.5f;
    public static final float PULSE_DOWN_HEIGHT_DELAY = 0.113f, PULSE_DOWN_WIDTH_DELAY = 0.142f;

    /** iOS ScalePulse: the factor of one axis of {@code length} dp, so that the peak is {@code min((L + 16) / L, 1.2)}. */
    public static float pulseM(float length) {
        return length > 0f ? (float) Math.sqrt(materializeScale(length)) : 1f;
    }

    /** iOS ScalePulse: the scale of an axis from the rising set and the falling set, 1 at rest, m² at the peak. */
    public static float pulseScale(float rising, float falling, float m) {
        return (1f / m + (m - 1f / m) * rising) * (1f / m + (m - 1f / m) * falling);
    }

    /** iOS: how long (s) a drop waits before flowing in over {@code distance}, against the container's diagonal. */
    public static float matchedDelay(float distance, float diagonal) {
        if (diagonal <= 0f) {
            return MATCHED_MIN_DELAY;
        }
        return MATCHED_MIN_DELAY + Math.min(MATCHED_MAX_DELAY, distance / diagonal * MATCHED_DELAY_FACTOR);
    }

    /**
     * The point a drop comes out of {@code from} at, going to {@code to} (both left, top, right, bottom): where the
     * line between their centres leaves {@code from}. The same centres: the centre.
     */
    public static void transitionAnchor(float[] from, float[] to, float[] out) {
        transitionAnchor(from, to, 0f, out);
    }

    /**
     * {@link #transitionAnchor(float[], float[], float[])} moved {@code inset} back into {@code from}, not past its
     * centre: a seed drop that size sits inside its neighbour, so the union shows nothing of it at the start.
     */
    public static void transitionAnchor(float[] from, float[] to, float inset, float[] out) {
        final float cx = (from[0] + from[2]) / 2f, cy = (from[1] + from[3]) / 2f;
        final float dx = (to[0] + to[2]) / 2f - cx, dy = (to[1] + to[3]) / 2f - cy;
        final float hw = (from[2] - from[0]) / 2f, hh = (from[3] - from[1]) / 2f;
        float t = Float.MAX_VALUE;
        if (Math.abs(dx) > 1e-4f) {
            t = hw / Math.abs(dx);
        }
        if (Math.abs(dy) > 1e-4f) {
            t = Math.min(t, hh / Math.abs(dy));
        }
        if (t == Float.MAX_VALUE) {
            t = 0f;
        }
        final float len = (float) Math.hypot(dx * t, dy * t);
        if (inset > 0f && len > 1e-4f) {
            t *= Math.max(0f, len - inset) / len;
        }
        out[0] = cx + dx * t;
        out[1] = cy + dy * t;
    }

    /** Advances a normalized tactile press spring ({@code target} clamped to {@code [0, 1]}) over unscaled {@code dt}. */
    public static void pressStep(float[] state, int offset, float target, float dt) {
        final float safeTarget = Float.isFinite(target) ? clamp01(target) : 0f;
        springStep(state, offset, safeTarget, stiffness(PRESS_RESPONSE), dampingRatio(PRESS_BOUNCE), dt);
    }

    /** Softened stiffness for the synchronous cluster master spring so open/close glide without premature cutoff. */
    public static float fanStiffness(float presetStiffness) {
        final float scaled = presetStiffness * FAN_STIFFNESS_SCALE;
        return (Float.isFinite(scaled) && scaled > 1f) ? scaled : 1f;
    }

    /** Critically damped (or overdamped when configured higher) damping ratio for the cluster master spring. */
    public static float fanDamping(float presetDamping) {
        return (Float.isFinite(presetDamping) && presetDamping > 1f) ? presetDamping : 1f;
    }

    /** Softer close stiffness so visible fold travel matches open's calm tempo instead of rushing into the anchor. */
    public static float fanCloseStiffness(float presetStiffness) {
        final float scaled = presetStiffness * FAN_CLOSE_STIFFNESS_SCALE;
        return (Float.isFinite(scaled) && scaled > 1f) ? scaled : 1f;
    }

    /** Mildly underdamped close damping (clamped at t = 0) eliminating the hidden asymptotic tail inside the anchor. */
    public static float fanCloseDamping(float presetDamping) {
        if (!Float.isFinite(presetDamping)) {
            return FAN_CLOSE_MIN_DAMPING;
        }
        return Math.max(FAN_CLOSE_MIN_DAMPING, presetDamping * FAN_CLOSE_DAMPING_SCALE);
    }

    /** True on the single downward crossing of {@link #FAN_COALESCE_TRIGGER_T} after opening past {@link #FAN_COALESCE_MIN_PEAK_T}. */
    public static boolean shouldKickFanCoalesce(boolean closing, boolean alreadyKicked,
                                                float peakT, float prevT, float curT) {
        return closing && !alreadyKicked
                && Float.isFinite(peakT) && peakT >= FAN_COALESCE_MIN_PEAK_T
                && Float.isFinite(prevT) && Float.isFinite(curT)
                && prevT > FAN_COALESCE_TRIGGER_T && curT <= FAN_COALESCE_TRIGGER_T;
    }

    /** True on the single upward crossing of {@link #FAN_LAND_TRIGGER_P} when an opening fan drop lands. */
    public static boolean shouldKickFanLand(boolean opening, boolean alreadyLanded, float prevP, float curP) {
        return opening && !alreadyLanded
                && Float.isFinite(prevP) && Float.isFinite(curP)
                && prevP < FAN_LAND_TRIGGER_P && curP >= FAN_LAND_TRIGGER_P;
    }

    /** Saturation threshold {@code b_i} in {@code (0, 1]} from nearest member ({@code 0}) to farthest ({@code count - 1}). */
    public static float fanThreshold(int index, int count) {
        if (count <= 1) {
            return 1f;
        }
        if (count == 3) {
            return index <= 0 ? 0.75f : (index == 1 ? 0.88f : 1f);
        }
        return 0.75f + 0.25f * clamp01((float) index / (count - 1));
    }

    /** Monotonic [0, 1] ramp: linear launch from 0, joining 1 via a C1 quadratic knee of width {@link #FAN_TOP_KNEE}. */
    public static float smoothClamp01(float u) {
        if (u <= 0f) {
            return 0f;
        }
        if (u >= 1f) {
            return 1f;
        }
        final float k = FAN_TOP_KNEE;
        final float m = 1f / (1f - 0.5f * k);
        if (u <= 1f - k) {
            return m * u;
        }
        final float r = (1f - u) / k;
        return 1f - 0.5f * m * k * r * r;
    }

    /** Analytic derivative of {@link #smoothClamp01(float)} for continuous velocity hand-off when detaching a fan. */
    public static float smoothClamp01Deriv(float u) {
        if (u <= 0f || u >= 1f) {
            return 0f;
        }
        final float k = FAN_TOP_KNEE;
        final float m = 1f / (1f - 0.5f * k);
        return u <= 1f - k ? m : m * (1f - u) / k;
    }

    /** Normalized progress {@code p_i(t)} of a fan member given master spring progress {@code t} and saturation {@code threshold}. */
    public static float fanProgress(float masterT, float threshold) {
        if (threshold <= 1e-4f) {
            return masterT > 0f ? 1f : 0f;
        }
        return smoothClamp01(masterT / threshold);
    }

    /** Soft icon fade strictly inside/on the anchor body ({@code dist <= 0.55 * buttonSizePx}); 1 once clear. */
    public static float fanAnchorClearance(float distToAnchorPx, float buttonSizePx) {
        if (buttonSizePx <= 0f) {
            return 1f;
        }
        return smoothstep(FAN_ANCHOR_CLEAR_START * buttonSizePx, FAN_ANCHOR_CLEAR_END * buttonSizePx, distToAnchorPx);
    }

    public static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    public static float smoothstep(float edge0, float edge1, float x) {
        if (edge0 == edge1) {
            return x < edge0 ? 0f : 1f;
        }
        final float t = clamp01((x - edge0) / (edge1 - edge0));
        return t * t * (3f - 2f * t);
    }

    public static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }
}
