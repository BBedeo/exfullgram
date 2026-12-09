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

    /** A spring of a 0..1 channel at rest: close to its target and slow. Pixel channels pass a larger {@code scale}. */
    public static boolean atRest(float position, float velocity, float target, float scale) {
        return Math.abs(position - target) < 0.002f * scale && Math.abs(velocity) < 0.01f * scale;
    }

    public static boolean atRest(float position, float velocity, float target) {
        return atRest(position, velocity, target, 1f);
    }

    /**
     * The radius of the union of the drops at morph progress {@code p}: none at the ends, where the drops are the
     * glass drawn the usual way, the most halfway. {@code p} is clamped: a bouncy spring flies past 0 and 1, and
     * {@code sin} would turn the radius negative there.
     */
    public static float mergeK(float smoothness, float p) {
        return smoothness * (float) Math.sin(Math.PI * clamp01(p));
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

    public static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    public static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }
}
