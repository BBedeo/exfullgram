package app.exteraless.appearance.morph;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GlassMorphMathTest {

    private static final float DT = 1f / 120f;
    private static final float K = 228f, Z = 0.75f;

    @Test
    public void iosSpringConvertsToStiffnessAndDamping() {
        assertEquals(228.1f, GlassMorphMath.stiffness(0.416f), 0.2f);
        assertEquals(246.7f, GlassMorphMath.stiffness(0.4f), 0.2f);
        assertEquals(0.75f, GlassMorphMath.dampingRatio(0.25f), 1e-6f);
    }

    @Test
    public void bouncySpringOvershootsOneAndSettles() {
        final float[] s = {0f, 0f};
        float max = 0f;
        for (int i = 0; i < 180; i++) {
            GlassMorphMath.springStep(s, 0, 1f, K, Z, DT);
            max = Math.max(max, s[0]);
        }
        assertTrue("overshoot " + max, max > 1.01f);
        assertEquals(1f, s[0], 1e-3f);
    }

    @Test
    public void criticalSpringDoesNotOvershoot() {
        final float[] s = {0f, 0f};
        for (int i = 0; i < 180; i++) {
            GlassMorphMath.springStep(s, 0, 1f, K, 1f, DT);
            assertTrue(s[0] <= 1f + 1e-4f);
        }
        assertEquals(1f, s[0], 1e-2f);
    }

    @Test
    public void overdampedSpringReachesTargetWithoutOvershoot() {
        final float[] s = {0f, 0f};
        for (int i = 0; i < 600; i++) {
            GlassMorphMath.springStep(s, 0, 1f, K, 1.4f, DT);
            assertTrue(s[0] <= 1f + 1e-4f);
        }
        assertEquals(1f, s[0], 1e-2f);
    }

    @Test
    public void stepIsExactWhateverTheFrameRate() {
        final float[] a = {0.2f, 3f}, b = {0.2f, 3f};
        GlassMorphMath.springStep(a, 0, 1f, K, Z, 0.1f);
        for (int i = 0; i < 10; i++) {
            GlassMorphMath.springStep(b, 0, 1f, K, Z, 0.01f);
        }
        assertEquals(a[0], b[0], 1e-4f);
        assertEquals(a[1], b[1], 1e-3f);
    }

    @Test
    public void mergeRadiusIsZeroAtBothEndsAndPastThem() {
        assertEquals(0f, GlassMorphMath.mergeK(12f, 0f), 1e-6f);
        assertEquals(0f, GlassMorphMath.mergeK(12f, 1f), 1e-4f);
        assertEquals(0f, GlassMorphMath.mergeK(12f, 1.08f), 1e-6f);
        assertEquals(0f, GlassMorphMath.mergeK(12f, -0.05f), 1e-6f);
        assertTrue(GlassMorphMath.mergeK(12f, 0.38f) > 12f * 0.9f);
    }

    @Test
    public void mergeRadiusStaysNonNegativeThroughOvershootBothWays() {
        final float[] s = {0f, 0f};
        boolean above = false;
        for (int i = 0; i < 180; i++) {
            GlassMorphMath.springStep(s, 0, 1f, K, Z, DT);
            above |= s[0] > 1f;
            assertTrue(GlassMorphMath.mergeK(12f, s[0]) >= 0f);
        }
        boolean below = false;
        for (int i = 0; i < 180; i++) {
            GlassMorphMath.springStep(s, 0, 0f, K, Z, DT);
            below |= s[0] < 0f;
            assertTrue(GlassMorphMath.mergeK(12f, s[0]) >= 0f);
        }
        assertTrue(above && below);
    }

    @Test
    public void reversalMidwayKeepsPositionAndVelocity() {
        final float[] s = {0f, 0f};
        for (int i = 0; i < 18; i++) {
            GlassMorphMath.springStep(s, 0, 1f, K, Z, DT);
        }
        final float x = s[0], v = s[1];
        assertTrue(v > 0f);
        GlassMorphMath.springStep(s, 0, 0f, K, Z, 1e-4f);
        assertEquals(x, s[0], 1e-3f);
        assertTrue("the drop keeps flying out for a moment", s[1] > 0f);
        for (int i = 0; i < 240; i++) {
            GlassMorphMath.springStep(s, 0, 0f, K, Z, DT);
            assertTrue(GlassMorphMath.mergeK(12f, s[0]) >= 0f);
        }
        assertEquals(0f, s[0], 1e-3f);
    }

    @Test
    public void atRestOnlyWhenCloseAndSlow() {
        assertTrue(GlassMorphMath.atRest(1f, 0f, 1f));
        assertTrue(!GlassMorphMath.atRest(1f, 0.5f, 1f));
        assertTrue(!GlassMorphMath.atRest(0.9f, 0f, 1f));
    }

    @Test
    public void materializeScaleFollowsIos() {
        assertEquals(1.2f, GlassMorphMath.materializeScale(44f), 1e-6f);
        assertEquals(1.08f, GlassMorphMath.materializeScale(200f), 1e-5f);
        assertEquals(1.2f, GlassMorphMath.materializeScale(0f), 1e-6f);
    }

    @Test
    public void matchedDelayIsBounded() {
        assertEquals(0.083f, GlassMorphMath.matchedDelay(0f, 100f), 1e-6f);
        assertEquals(0.083f + 0.033f, GlassMorphMath.matchedDelay(10f, 100f), 1e-5f);
        assertEquals(0.249f, GlassMorphMath.matchedDelay(1000f, 100f), 1e-6f);
        assertEquals(0.083f, GlassMorphMath.matchedDelay(10f, 0f), 1e-6f);
    }

    @Test
    public void anchorIsOnTheEdgeFacingTheTarget() {
        final float[] out = new float[2];
        GlassMorphMath.transitionAnchor(new float[] {0, 0, 100, 40}, new float[] {120, 0, 160, 40}, out);
        assertEquals(100f, out[0], 1e-4f);
        assertEquals(20f, out[1], 1e-4f);
        GlassMorphMath.transitionAnchor(new float[] {0, 40, 40, 80}, new float[] {0, 0, 40, 30}, out);
        assertEquals(20f, out[0], 1e-4f);
        assertEquals(40f, out[1], 1e-4f);
        // the same centre: the centre itself
        GlassMorphMath.transitionAnchor(new float[] {0, 0, 40, 40}, new float[] {10, 10, 30, 30}, out);
        assertEquals(20f, out[0], 1e-4f);
        assertEquals(20f, out[1], 1e-4f);
    }

    @Test
    public void pulseIsOneAtRestAndPeaksAtTheCap() {
        final float m = GlassMorphMath.pulseM(44f);
        assertEquals((float) Math.sqrt(1.2), m, 1e-5f);
        assertEquals(1f, GlassMorphMath.pulseScale(0f, 1f, m), 1e-5f);
        assertEquals(1f, GlassMorphMath.pulseScale(1f, 0f, m), 1e-5f);
        assertEquals(1.2f, GlassMorphMath.pulseScale(1f, 1f, m), 1e-4f);
        // a long capsule pulses less: +16 of its length
        assertEquals(216f / 200f, GlassMorphMath.pulseScale(1f, 1f, GlassMorphMath.pulseM(200f)), 1e-4f);
        assertEquals(1f, GlassMorphMath.pulseM(0f), 1e-6f);
    }

    @Test
    public void insetAnchorHidesTheSeedInsideTheNeighbourButNotPastItsCentre() {
        final float[] out = new float[2];
        GlassMorphMath.transitionAnchor(new float[] {0, 0, 100, 40}, new float[] {120, 0, 160, 40}, 8f, out);
        assertEquals(92f, out[0], 1e-4f);
        assertEquals(20f, out[1], 1e-4f);
        GlassMorphMath.transitionAnchor(new float[] {0, 0, 100, 40}, new float[] {120, 0, 160, 40}, 80f, out);
        assertEquals(50f, out[0], 1e-4f);
        assertEquals(20f, out[1], 1e-4f);
    }

    @Test
    public void gapAwareBridgePullsAcrossTenDpAndPinchesAtEnds() {
        final float[] partner = {100f, 0f, 144f, 44f};
        final float[] clearDrop = {46f, 0f, 90f, 44f};
        final float[] overlapDrop = {80f, 0f, 124f, 44f};
        assertEquals(10f, GlassMorphMath.edgeGap(clearDrop, partner), 1e-4f);
        assertEquals(-24f, GlassMorphMath.edgeGap(overlapDrop, partner), 1e-4f);
        // smin requires k > 2 * gap to show a real liquid neck across a 10 dp gap
        final float k = GlassMorphMath.bridgeRadius(26f, 0.45f, 10f);
        assertTrue("bridge k=" + k, k > 20f);
        assertEquals(0f, GlassMorphMath.bridgeRadius(26f, 0f, 10f), 1e-6f);
        assertEquals(0f, GlassMorphMath.bridgeRadius(26f, 1f, 10f), 1e-6f);
        assertEquals(0f, GlassMorphMath.bridgeRadius(26f, 1.1f, 10f), 1e-6f);
        assertEquals(0f, GlassMorphMath.bridgeRadius(26f, 0.5f, 30f), 1e-6f);
    }

    @Test
    public void bulgeVelocityAndChoreographedAlphasBehaveCleanly() {
        assertEquals(0f, GlassMorphMath.bulgeFactor(0f), 1e-6f);
        assertTrue(GlassMorphMath.bulgeFactor(0.22f) > 0.5f);
        assertEquals(0f, GlassMorphMath.bulgeFactor(1f), 1e-6f);

        assertEquals(1f, GlassMorphMath.velocityStretch(500f, 44f, 0f), 1e-6f);
        assertEquals(1f, GlassMorphMath.velocityStretch(500f, 44f, 1f), 1e-6f);
        final float st = GlassMorphMath.velocityStretch(1200f, 44f, 0.4f);
        assertTrue(st > 1.02f && st <= 1.28f);

        // emerged icon stays hidden while peeling out of parent
        assertEquals(0f, GlassMorphMath.contentAlpha(0.28f, true, false), 1e-6f);
        assertEquals(1f, GlassMorphMath.contentAlpha(0.82f, true, false), 1e-6f);
        // absorbed icon fades out before re-entering parent
        assertEquals(0f, GlassMorphMath.contentAlpha(0.42f, false, false), 1e-6f);
        // materialize icon and glass vanish together cleanly
        assertEquals(0f, GlassMorphMath.contentAlpha(0.12f, false, true), 1e-6f);
        assertEquals(0f, GlassMorphMath.glassAlpha(0.12f, false, true), 1e-6f);
    }
}
