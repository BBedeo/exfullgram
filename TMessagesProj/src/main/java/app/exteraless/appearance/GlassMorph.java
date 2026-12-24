package app.exteraless.appearance;

/**
 * Shape math of the liquid glass morph between the chat bottom panels, free of Android.
 * A shape is {@link #STRIDE} floats: left, top, right, bottom, radius, fill (0 clear glass, 1 filled with colour).
 */
public final class GlassMorph {

    public static final int STRIDE = 6;
    public static final int MAX = 6;

    /** The pair moves one shape into the other. */
    public static final int KIND_MATCH = 0;
    /** The "from" shape has no pair and flows into its "to" neighbour. */
    public static final int KIND_COLLAPSE = 1;
    /** The "to" shape has no pair and grows out of its "from" neighbour. */
    public static final int KIND_GROW = 2;

    private static final float FILL_START = 0.66f;
    private static final float DRAIN_END = 0.34f;

    private GlassMorph() {
    }

    private static float centerX(float[] s, int i) {
        return (s[i * STRIDE] + s[i * STRIDE + 2]) / 2f;
    }

    /**
     * Pairs the shapes: one to one by the nearest centre X first, then every unpaired "from" shape collapses into
     * the nearest "to" shape and every unpaired "to" shape grows out of the nearest "from" shape.
     * Returns the pair count, at most {@link #MAX}; matched pairs come first.
     */
    public static int pair(float[] from, int fromCount, float[] to, int toCount, int[] outFromIndex, int[] outToIndex, int[] outKind) {
        final int fc = Math.min(Math.max(fromCount, 0), MAX);
        final int tc = Math.min(Math.max(toCount, 0), MAX);
        int fromUsed = 0, toUsed = 0;
        int count = 0;
        while (count < MAX) {
            int bestFrom = -1, bestTo = -1;
            float best = Float.MAX_VALUE;
            for (int i = 0; i < fc; i++) {
                if ((fromUsed & (1 << i)) != 0) continue;
                for (int j = 0; j < tc; j++) {
                    if ((toUsed & (1 << j)) != 0) continue;
                    final float d = Math.abs(centerX(from, i) - centerX(to, j));
                    if (d < best) {
                        best = d;
                        bestFrom = i;
                        bestTo = j;
                    }
                }
            }
            if (bestFrom < 0) break;
            fromUsed |= 1 << bestFrom;
            toUsed |= 1 << bestTo;
            outFromIndex[count] = bestFrom;
            outToIndex[count] = bestTo;
            outKind[count++] = KIND_MATCH;
        }
        for (int j = 0; j < tc && count < MAX && fc > 0; j++) {
            if ((toUsed & (1 << j)) == 0) {
                outFromIndex[count] = nearest(to, j, from, fc);
                outToIndex[count] = j;
                outKind[count++] = KIND_GROW;
            }
        }
        for (int i = 0; i < fc && count < MAX && tc > 0; i++) {
            if ((fromUsed & (1 << i)) == 0) {
                outFromIndex[count] = i;
                outToIndex[count] = nearest(from, i, to, tc);
                outKind[count++] = KIND_COLLAPSE;
            }
        }
        return count;
    }

    private static int nearest(float[] own, int i, float[] others, int othersCount) {
        int best = 0;
        float bestDistance = Float.MAX_VALUE;
        for (int j = 0; j < othersCount; j++) {
            final float d = Math.abs(centerX(own, i) - centerX(others, j));
            if (d < bestDistance) {
                bestDistance = d;
                best = j;
            }
        }
        return best;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    /**
     * Shapes of the frame at {@code progress} (may overshoot past 1). Progress 0 gives the "from" shapes, 1 the "to"
     * shapes; collapsed and not yet grown shapes are points. Returns the shape count written to {@code out}.
     */
    public static int frame(float[] from, int fromCount, float[] to, int toCount, float progress, float density, float[] out) {
        final int[] fromIndex = new int[MAX], toIndex = new int[MAX], kind = new int[MAX];
        return frame(from, fromCount, to, toCount, progress, density, out, fromIndex, toIndex, kind);
    }

    /**
     * Zero-allocation variant of {@link #frame}: writes the pairing arrays into caller-owned scratch buffers
     * ({@code outFromIndex}, {@code outToIndex}, {@code outKind}, each at least {@link #MAX} ints) in a single pass.
     */
    public static int frame(float[] from, int fromCount, float[] to, int toCount, float progress, float density,
                            float[] out, int[] outFromIndex, int[] outToIndex, int[] outKind) {
        final int count = pair(from, fromCount, to, toCount, outFromIndex, outToIndex, outKind);
        for (int n = 0; n < count; n++) {
            final int f = outFromIndex[n] * STRIDE, t = outToIndex[n] * STRIDE, o = n * STRIDE;
            final float fromFill = outKind[n] == KIND_GROW ? to[t + 5] : from[f + 5];
            final float toFill = outKind[n] == KIND_COLLAPSE ? 0f : to[t + 5];
            if (outKind[n] == KIND_MATCH) {
                for (int k = 0; k < 5; k++) {
                    out[o + k] = lerp(from[f + k], to[t + k], progress);
                }
            } else {
                // the point where the drop leaves its neighbour or enters it: the own centre held inside the neighbour
                final boolean collapse = outKind[n] == KIND_COLLAPSE;
                final float[] own = collapse ? from : to, other = collapse ? to : from;
                final int a = collapse ? f : t, b = collapse ? t : f;
                final float cx = (own[a] + own[a + 2]) / 2f, cy = (own[a + 1] + own[a + 3]) / 2f;
                final float ax = Math.max(other[b], Math.min(other[b + 2], cx));
                final float ay = Math.max(other[b + 1], Math.min(other[b + 3], cy));
                final float s = collapse ? clamp01(progress) : 1f - clamp01(progress);
                final float w = (own[a + 2] - own[a]) * (1f - s);
                final float h = (own[a + 3] - own[a + 1]) * (1f - clamp01(s * 2f - 1f)); // the height goes in the second half
                final float x = lerp(cx, ax, s), y = lerp(cy, ay, s);
                out[o] = x - w / 2f;
                out[o + 1] = y - h / 2f;
                out[o + 2] = x + w / 2f;
                out[o + 3] = y + h / 2f;
                out[o + 4] = own[a + 4];
            }
            if (out[o] > out[o + 2]) out[o] = out[o + 2] = (out[o] + out[o + 2]) / 2f;
            if (out[o + 1] > out[o + 3]) out[o + 1] = out[o + 3] = (out[o + 1] + out[o + 3]) / 2f;
            out[o + 4] = Math.max(0f, Math.min(out[o + 4], Math.min(out[o + 2] - out[o], out[o + 3] - out[o + 1]) / 2f));
            final float g = toFill > fromFill ? fillProgress(progress) : drainProgress(progress);
            out[o + 5] = lerp(fromFill, toFill, g);
        }
        return count;
    }

    /**
     * Smooth union radius: full (14dp) while some two shapes touch or overlap, none from a 12dp gap on.
     * Points (collapsed shapes) are skipped.
     */
    public static float mergeRadius(float[] shapes, int count, float density) {
        final float gap = minGap(shapes, count);
        return gap == Float.MAX_VALUE ? 0f : 14f * density * (1f - clamp01(gap / (12f * density)));
    }

    /** Smooth union radius of drops that pull apart: {@code smoothness} dp while they touch, a neck up to a gap of about 7dp. */
    public static float neckRadius(float[] shapes, int count, float density, float smoothness) {
        final float gap = minGap(shapes, count);
        return gap == Float.MAX_VALUE ? 0f : smoothness * density * (1f - clamp01(gap / (24f * density)));
    }

    /** How much a drop on its way out of another one sticks to it: nothing while still inside and once it is out. */
    public static float neckStrength(float progress) {
        return smooth(progress / 0.25f) * (1f - smooth((progress - 0.75f) / 0.22f));
    }

    /** Eased 0..1 step. */
    public static float smooth(float v) {
        final float t = clamp01(v);
        return t * t * (3f - 2f * t);
    }

    /** {@code current} after {@code dt} seconds on its way to {@code target}, the same at any frame rate. */
    public static float approach(float current, float target, float dt, float tau) {
        return current + (target - current) * (1f - (float) Math.exp(-Math.max(0f, dt) / tau));
    }

    private static float minGap(float[] shapes, int count) {
        float gap = Float.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            if (isPoint(shapes, i)) continue;
            for (int j = i + 1; j < count; j++) {
                if (isPoint(shapes, j)) continue;
                final int a = i * STRIDE, b = j * STRIDE;
                final float dx = Math.max(shapes[b] - shapes[a + 2], shapes[a] - shapes[b + 2]);
                final float dy = Math.max(shapes[b + 1] - shapes[a + 3], shapes[a + 1] - shapes[b + 3]);
                gap = Math.min(gap, Math.max(dx, dy));
            }
        }
        return gap;
    }

    private static boolean isPoint(float[] s, int i) {
        return s[i * STRIDE + 2] - s[i * STRIDE] < 0.5f || s[i * STRIDE + 3] - s[i * STRIDE + 1] < 0.5f;
    }

    /** Colour fill of a shape that gets coloured: none until 0.66, then ease-out to full at 1. */
    public static float fillProgress(float progress) {
        final float t = clamp01((progress - FILL_START) / (1f - FILL_START));
        return 1f - (1f - t) * (1f - t);
    }

    /** Colour of a shape that loses it drains first, on 0..0.34, before the drop starts to stretch. */
    public static float drainProgress(float progress) {
        final float t = clamp01(progress / DRAIN_END);
        return t * t;
    }
}
