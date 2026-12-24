package app.exteraless.appearance;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GlassMorphTest {

    private static final int S = GlassMorph.STRIDE;
    private static final float EPS = 0.01f;

    private static float[] shapes(float[]... rows) {
        final float[] out = new float[rows.length * S];
        for (int i = 0; i < rows.length; i++) {
            System.arraycopy(rows[i], 0, out, i * S, S);
        }
        return out;
    }

    private static float[] field() {
        return shapes(
            new float[] {16, 0, 300, 48, 24, 0},
            new float[] {306, 0, 354, 48, 24, 0},
            new float[] {360, 0, 408, 48, 24, 0}
        );
    }

    private static float[] capsules() {
        return shapes(
            new float[] {16, 0, 208, 56, 28, 0},
            new float[] {216, 0, 408, 56, 28, 0}
        );
    }

    private static float width(float[] s, int i) { return s[i * S + 2] - s[i * S]; }
    private static float height(float[] s, int i) { return s[i * S + 3] - s[i * S + 1]; }

    private static boolean sameShape(float[] a, int i, float[] b, int j) {
        for (int k = 0; k < 5; k++) {
            if (Math.abs(a[i * S + k] - b[j * S + k]) > EPS) {
                return false;
            }
        }
        return true;
    }

    private static boolean isPoint(float[] s, int i) {
        return width(s, i) < EPS && height(s, i) < EPS;
    }

    /** Every shape of {@code expected} is in {@code actual}; the other shapes of {@code actual} are points. */
    private static void assertSameSet(float[] expected, int expectedCount, float[] actual, int actualCount) {
        final boolean[] used = new boolean[actualCount];
        for (int i = 0; i < expectedCount; i++) {
            boolean found = false;
            for (int j = 0; j < actualCount && !found; j++) {
                if (!used[j] && sameShape(expected, i, actual, j)) {
                    used[j] = found = true;
                }
            }
            assertTrue("shape " + i + " missing", found);
        }
        for (int j = 0; j < actualCount; j++) {
            assertTrue("extra shape " + j + " is not a point", used[j] || isPoint(actual, j));
        }
    }

    @Test
    public void inputSplitsIntoTwoCapsules() {
        final float[] from = field(), to = capsules(), out = new float[GlassMorph.MAX * S];

        final int end = GlassMorph.frame(from, 3, to, 2, 1f, 1f, out);
        assertSameSet(to, 2, out, end);

        final int start = GlassMorph.frame(from, 3, to, 2, 0f, 1f, out);
        assertSameSet(from, 3, out, start);
    }

    @Test
    public void extraShapesCollapseIntoNeighbour() {
        final float[] from = field(), to = capsules(), out = new float[GlassMorph.MAX * S];

        final int mid = GlassMorph.frame(from, 3, to, 2, 0.5f, 1f, out);
        for (int i = 0; i < mid; i++) {
            assertTrue(width(out, i) <= 408 - 16 + EPS);
        }

        final int end = GlassMorph.frame(from, 3, to, 2, 1f, 1f, out);
        int points = 0;
        for (int i = 0; i < end; i++) {
            if (isPoint(out, i)) {
                points++;
                final float cx = out[i * S], cy = out[i * S + 1];
                assertTrue("collapsed into the right capsule", cx >= 216 - EPS && cx <= 408 + EPS && cy >= -EPS && cy <= 56 + EPS);
            }
        }
        assertEquals(1, points);
    }

    @Test
    public void growingShapeStartsInsideSource() {
        final float[] from = shapes(new float[] {16, 0, 408, 48, 24, 0});
        final float[] to = shapes(
            new float[] {16, 0, 106, 56, 28, 0},
            new float[] {114, 0, 204, 56, 28, 1},
            new float[] {212, 0, 302, 56, 28, 0},
            new float[] {310, 0, 408, 56, 28, 0}
        );
        final float[] out = new float[GlassMorph.MAX * S];

        final int count = GlassMorph.frame(from, 1, to, 4, 0f, 1f, out);
        assertEquals(4, count);
        for (int i = 0; i < count; i++) {
            assertTrue(out[i * S] >= 16 - EPS && out[i * S + 2] <= 408 + EPS);
            assertTrue(out[i * S + 1] >= -EPS && out[i * S + 3] <= 48 + EPS);
        }
    }

    @Test
    public void tallToShortKeepsOrder() {
        final float[] from = shapes(new float[] {16, 0, 408, 120, 24, 0});
        final float[] to = capsules(), out = new float[GlassMorph.MAX * S];

        for (float p : new float[] {0f, 0.3f, 0.6f, 1f, 1.04f}) {
            final int count = GlassMorph.frame(from, 1, to, 2, p, 1f, out);
            for (int i = 0; i < count; i++) {
                assertTrue("left <= right at " + p, out[i * S] <= out[i * S + 2]);
                assertTrue("top <= bottom at " + p, out[i * S + 1] <= out[i * S + 3]);
                assertTrue("radius fits at " + p, out[i * S + 4] <= Math.min(width(out, i), height(out, i)) / 2f + EPS);
            }
        }
    }

    @Test
    public void retargetFromCurrentShapes() {
        final float[] from = field(), to = capsules(), snapshot = new float[GlassMorph.MAX * S];
        final int snapshotCount = GlassMorph.frame(from, 3, to, 2, 0.4f, 1f, snapshot);

        final float[] out = new float[GlassMorph.MAX * S];
        final int count = GlassMorph.frame(snapshot, snapshotCount, from, 3, 0f, 1f, out);
        assertSameSet(snapshot, snapshotCount, out, count);
    }

    @Test
    public void mergeRadiusFallsWithGap() {
        final float d = 2f;
        final float[] touching = shapes(new float[] {0, 0, 100, 50, 25, 0}, new float[] {100, 0, 200, 50, 25, 0});
        final float[] far = shapes(new float[] {0, 0, 100, 50, 25, 0}, new float[] {100 + 12 * d, 0, 200, 50, 25, 0});
        final float[] half = shapes(new float[] {0, 0, 100, 50, 25, 0}, new float[] {100 + 6 * d, 0, 200, 50, 25, 0});

        assertEquals(14 * d, GlassMorph.mergeRadius(touching, 2, d), EPS);
        assertEquals(0f, GlassMorph.mergeRadius(far, 2, d), EPS);
        final float k = GlassMorph.mergeRadius(half, 2, d);
        assertTrue(k > 0 && k < 14 * d);
    }

    @Test
    public void fillStartsLate() {
        assertEquals(0f, GlassMorph.fillProgress(0.5f), EPS);
        assertEquals(1f, GlassMorph.fillProgress(1f), EPS);
        float last = 0f;
        for (float p = 0.66f; p <= 1f; p += 0.02f) {
            final float f = GlassMorph.fillProgress(p);
            assertTrue(f >= last);
            last = f;
        }
    }

    @Test
    public void neckHoldsWhileDropsAreCloseAndBreaksBeforeTheyRest() {
        for (float density : new float[] {1f, 2.9f}) {
            final float[] close = shapes(new float[] {0, 0, 44 * density, 44 * density, 22, 0},
                    new float[] {0, -48 * density, 44 * density, -4 * density, 22, 0});
            final float[] rest = shapes(new float[] {0, 0, 44 * density, 44 * density, 22, 0},
                    new float[] {0, -55 * density, 44 * density, -11 * density, 22, 0});
            // the shader's union bridges a gap of up to half of its radius
            assertTrue(GlassMorph.neckRadius(close, 2, density, 20f) / 2f > 4 * density);
            assertTrue(GlassMorph.neckRadius(rest, 2, density, 20f) / 2f < 11 * density);
        }
        assertEquals(0f, GlassMorph.neckRadius(field(), 1, 1f, 20f), 0f);
    }

    @Test
    public void neckStrengthIsGoneAtBothEnds() {
        assertEquals(0f, GlassMorph.neckStrength(0f), 0f);
        assertEquals(1f, GlassMorph.neckStrength(0.5f), EPS);
        assertEquals(0f, GlassMorph.neckStrength(0.985f), 0f);
        assertEquals(0f, GlassMorph.neckStrength(1.03f), 0f);
        assertEquals(0f, GlassMorph.neckStrength(-0.02f), 0f);
    }

    @Test
    public void approachDoesNotDependOnTheFrameRate() {
        float slow = 0f, fast = 0f;
        for (int i = 0; i < 6; i++) slow = GlassMorph.approach(slow, 1f, 1f / 60f, 0.05f);
        for (int i = 0; i < 12; i++) fast = GlassMorph.approach(fast, 1f, 1f / 120f, 0.05f);
        assertEquals(slow, fast, 0.001f);
        assertTrue(slow > 0.8f && slow < 1f);
    }

    @Test
    public void joinedInputCapsulesMorphCleanly() {
        final float[] joinedField = shapes(
            new float[] {16, 0, 314, 44, 22, 0},
            new float[] {320, 0, 408, 44, 22, 0}
        );
        final float[] actions = capsules();
        final float[] out = new float[GlassMorph.MAX * S];

        assertTrue(GlassMorph.mergeRadius(joinedField, 2, 1f) > 0f);
        assertEquals(2, GlassMorph.frame(joinedField, 2, actions, 2, 0.5f, 1f, out));
        assertSameSet(actions, 2, out, GlassMorph.frame(joinedField, 2, actions, 2, 1f, 1f, out));
        assertSameSet(joinedField, 2, out, GlassMorph.frame(actions, 2, joinedField, 2, 1f, 1f, out));
    }

    @Test
    public void zeroAllocFrameMatchesConvenienceFrameAndFillsPairing() {
        final float[] from = field(), to = capsules();
        final float[] outPlain = new float[GlassMorph.MAX * S];
        final float[] outZero = new float[GlassMorph.MAX * S];
        final int[] fromIdx = new int[GlassMorph.MAX];
        final int[] toIdx = new int[GlassMorph.MAX];
        final int[] kind = new int[GlassMorph.MAX];

        for (float p : new float[] {0f, 0.35f, 0.7f, 1f, 1.03f}) {
            final int c1 = GlassMorph.frame(from, 3, to, 2, p, 2f, outPlain);
            final int c2 = GlassMorph.frame(from, 3, to, 2, p, 2f, outZero, fromIdx, toIdx, kind);
            assertEquals(c1, c2);
            for (int i = 0; i < c1 * S; i++) {
                assertEquals(outPlain[i], outZero[i], 0f);
            }
            assertEquals(GlassMorph.KIND_MATCH, kind[0]);
            assertEquals(GlassMorph.KIND_MATCH, kind[1]);
            assertEquals(GlassMorph.KIND_COLLAPSE, kind[2]);
            assertTrue(fromIdx[2] >= 0 && fromIdx[2] < 3);
            assertTrue(toIdx[2] >= 0 && toIdx[2] < 2);
        }

        // Reverse direction: 2 -> 3 exercises KIND_GROW with bitmask pairing
        final int gc = GlassMorph.frame(to, 2, from, 3, 0.5f, 2f, outZero, fromIdx, toIdx, kind);
        assertEquals(3, gc);
        assertEquals(GlassMorph.KIND_MATCH, kind[0]);
        assertEquals(GlassMorph.KIND_MATCH, kind[1]);
        assertEquals(GlassMorph.KIND_GROW, kind[2]);
    }
}
