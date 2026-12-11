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
        assertEquals(0f, GlassMorphMath.mergeK(20f, 0f), 1e-6f);
        assertEquals(0f, GlassMorphMath.mergeK(20f, 0.98f), 1e-6f);
        assertEquals(0f, GlassMorphMath.mergeK(20f, 1f), 1e-4f);
        assertEquals(0f, GlassMorphMath.mergeK(20f, 1.08f), 1e-6f);
        assertEquals(0f, GlassMorphMath.mergeK(20f, -0.05f), 1e-6f);
        assertTrue("immediate swell on bud start", GlassMorphMath.mergeK(20f, 0.05f) > 9f);
        assertTrue(GlassMorphMath.mergeK(20f, 0.45f) > 19f);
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
    public void gapAwareBridgePullsOnlyDuringSeparationAndPinchesBeforeHandover() {
        final float[] partner = {100f, 0f, 144f, 44f};
        final float[] clearDrop = {46f, 0f, 90f, 44f};
        final float[] overlapDrop = {80f, 0f, 124f, 44f};
        assertEquals(10f, GlassMorphMath.edgeGap(clearDrop, partner), 1e-4f);
        assertEquals(-24f, GlassMorphMath.edgeGap(overlapDrop, partner), 1e-4f);
        // sustained concave hourglass bridge (k > 2 * gap) across real separation gap, pinching cleanly to 0 before rest
        assertTrue("immediate bud swell", GlassMorphMath.bridgeRadius(20f, 0.04f, -5f) > 6f);
        final float[] sepProbes = {0.80f, 0.86f, 0.89f};
        for (float p : sepProbes) {
            final float gap = 44.76f * p - 34.76f;
            final float bk = GlassMorphMath.bridgeRadius(20f, p, gap);
            assertTrue("hourglass neck at p=" + p + " gap=" + gap + " bk=" + bk, bk > 2f * gap);
        }
        assertEquals(0f, GlassMorphMath.bridgeRadius(20f, 0f, 2f), 1e-6f);
        assertEquals(0f, GlassMorphMath.bridgeRadius(20f, 0.98f, 2f), 1e-6f);
        assertEquals(0f, GlassMorphMath.bridgeRadius(20f, 1f, 2f), 1e-6f);
        assertEquals(0f, GlassMorphMath.bridgeRadius(20f, 1.1f, 2f), 1e-6f);
        assertEquals(0f, GlassMorphMath.bridgeRadius(20f, 0.5f, 10f), 1e-6f);
    }

    @Test
    public void hiddenBlobsExcludedAndLevelBExitsEarly() {
        assertTrue(!GlassMorphMath.shouldIncludeInMerge(0f, false, 0f));
        assertTrue(!GlassMorphMath.shouldIncludeInMerge(0.001f, true, 0f));
        assertTrue(GlassMorphMath.shouldIncludeInMerge(0f, true, 1f));
        assertTrue(GlassMorphMath.shouldIncludeInMerge(0.5f, false, 1f));

        assertTrue(GlassMorphMath.shouldMergePair(0f, -2f));
        assertTrue(!GlassMorphMath.shouldMergePair(GlassMorphMath.MERGE_EXIT_K_PX, 2f));
        assertTrue(GlassMorphMath.shouldMergePair(0.10f, 2f));
        assertTrue(GlassMorphMath.shouldMergePair(2.6f, 2f));
    }

    @Test
    public void containmentAndSynchronizedAlphasPreventGhostAndStub() {
        final float[] parent = {100f, 0f, 144f, 44f};
        final float[] strictlyInside = {115f, 15f, 129f, 29f};
        assertTrue(GlassMorphMath.isContainedIn(strictlyInside, parent));
        final float[] protrudingOldInset = {97.8f, 14.5f, 112.8f, 29.5f};
        assertTrue(!GlassMorphMath.isContainedIn(protrudingOldInset, parent));
        // wide horizontal pill contains a seed placed near its capsule arc
        final float[] widePill = {20f, 20f, 160f, 64f};
        assertTrue(GlassMorphMath.isContainedIn(new float[] {35f, 35f, 49f, 49f}, widePill));

        // symmetric icon fade stays readable until entering neighbour and recovers promptly on reversal
        assertEquals(0f, GlassMorphMath.contentAlpha(0.22f, true, false), 1e-6f);
        assertEquals(1f, GlassMorphMath.contentAlpha(0.78f, true, false), 1e-6f);
        final float[] symProbes = {0f, 0.22f, 0.35f, 0.5f, 0.61f, 0.78f, 1f};
        for (float sp : symProbes) {
            assertEquals(GlassMorphMath.contentAlpha(sp, true, false),
                    GlassMorphMath.contentAlpha(sp, false, false), 1e-6f);
        }
        assertTrue(GlassMorphMath.contentAlpha(0.61f, false, false) > 0.7f);

        // materialize icon and glass share identical 1:1 linear mapping in both directions
        final float[] probes = {0f, 0.12f, 0.35f, 0.5f, 0.85f, 1f};
        for (float p : probes) {
            assertEquals(p, GlassMorphMath.contentAlpha(p, true, true), 1e-6f);
            assertEquals(p, GlassMorphMath.contentAlpha(p, false, true), 1e-6f);
            assertEquals(p, GlassMorphMath.glassAlpha(p, true, true), 1e-6f);
            assertEquals(p, GlassMorphMath.glassAlpha(p, false, true), 1e-6f);
        }
    }

    @Test
    public void tightAtRestAndPulseSettleWithoutFinalJump() {
        assertTrue(!GlassMorphMath.atRest(1f - 0.002f, 0f, 1f));
        assertTrue(!GlassMorphMath.atRest(1f, 0.01f, 1f));
        assertTrue(GlassMorphMath.atRest(1f - 0.0004f, 0.002f, 1f));

        final float m = GlassMorphMath.pulseM(44f);
        final float[] rise = {0f, 0f}, fh = {1f, 0f}, fw = {1f, 0f};
        final float upK = GlassMorphMath.stiffness(GlassMorphMath.PULSE_UP_RESPONSE);
        final float upZ = GlassMorphMath.dampingRatio(GlassMorphMath.PULSE_UP_BOUNCE);
        final float dnK = GlassMorphMath.stiffness(GlassMorphMath.PULSE_DOWN_RESPONSE);
        final float dnHz = GlassMorphMath.dampingRatio(GlassMorphMath.PULSE_DOWN_HEIGHT_BOUNCE);
        final float dnWz = GlassMorphMath.dampingRatio(GlassMorphMath.PULSE_DOWN_WIDTH_BOUNCE);

        float t = 0f, prevSy = 1f, lastDelta = 0f;
        boolean settled = false;
        for (int i = 0; i < 360; i++) {
            t += DT;
            GlassMorphMath.springStep(rise, 0, 1f, upK, upZ, DT);
            if (t >= GlassMorphMath.PULSE_DOWN_HEIGHT_DELAY) {
                GlassMorphMath.springStep(fh, 0, 0f, dnK, dnHz, DT);
            }
            if (t >= GlassMorphMath.PULSE_DOWN_WIDTH_DELAY) {
                GlassMorphMath.springStep(fw, 0, 0f, dnK, dnWz, DT);
            }
            final float sy = GlassMorphMath.pulseScale(rise[0], fh[0], m);
            final float sx = GlassMorphMath.pulseScale(rise[0], fw[0], m);
            lastDelta = Math.abs(sy - prevSy);
            prevSy = sy;
            if (t >= GlassMorphMath.PULSE_DOWN_WIDTH_DELAY
                    && GlassMorphMath.atRest(rise[0], rise[1], 1f)
                    && GlassMorphMath.atRest(fw[0], fw[1], 0f)
                    && GlassMorphMath.atRest(fh[0], fh[1], 0f)
                    && Math.abs(sx - 1f) <= 0.0005f
                    && Math.abs(sy - 1f) <= 0.0005f) {
                assertTrue("pulse settle step delta=" + lastDelta, lastDelta <= 0.0005f);
                settled = true;
                break;
            }
        }
        assertTrue("pulse did not settle cleanly within 3s", settled);
    }

    @Test
    public void chainAnchorKeepsSeedSubmergedForCirclesAndCapsules() {
        final float[] out = new float[2];
        final float[] circle = {100f, 10f, 144f, 54f};
        GlassMorphMath.chainAnchor(circle, new float[] {46f, 10f, 90f, 54f}, out);
        assertEquals(122f, out[0], 1e-4f);
        assertEquals(32f, out[1], 1e-4f);
        final float seedHalf = 44f * 0.60f * 0.5f;
        assertTrue(GlassMorphMath.isContainedIn(
                new float[] {out[0] - seedHalf, out[1] - seedHalf, out[0] + seedHalf, out[1] + seedHalf}, circle));

        final float[] widePill = {20f, 20f, 160f, 64f};
        GlassMorphMath.chainAnchor(widePill, new float[] {200f, 20f, 244f, 64f}, out);
        assertEquals(138f, out[0], 1e-4f);
        assertEquals(42f, out[1], 1e-4f);
        assertTrue(GlassMorphMath.isContainedIn(
                new float[] {out[0] - seedHalf, out[1] - seedHalf, out[0] + seedHalf, out[1] + seedHalf}, widePill));

        final float[] tallPill = {20f, 20f, 64f, 160f};
        GlassMorphMath.chainAnchor(tallPill, new float[] {20f, -40f, 64f, 4f}, out);
        assertEquals(42f, out[0], 1e-4f);
        assertEquals(42f, out[1], 1e-4f);
    }

    @Test
    public void crossfadeAlphaIsSymmetricAndBounded() {
        assertEquals(0f, GlassMorphMath.crossfadeAlpha(0f), 1e-6f);
        assertEquals(1f, GlassMorphMath.crossfadeAlpha(1f), 1e-6f);
        assertEquals(0f, GlassMorphMath.crossfadeAlpha(-0.2f), 1e-6f);
        assertEquals(1f, GlassMorphMath.crossfadeAlpha(1.2f), 1e-6f);
        float prev = 0f;
        for (int i = 1; i <= 10; i++) {
            final float cur = GlassMorphMath.crossfadeAlpha(i / 10f);
            assertTrue(cur >= prev);
            prev = cur;
        }
        assertEquals(GlassMorphMath.crossfadeAlpha(0.37f), GlassMorphMath.crossfadeAlpha(1f - 0.63f), 1e-5f);
    }

    @Test
    public void absorbInterruptedNearZeroReachesFullPresenceWithoutRollback() {
        final float[] samples = {0.15f, 0.08f, 0.02f, -0.02f};
        for (float sampleP : samples) {
            final float[] p = {sampleP, -1.4f};
            assertTrue(!GlassMorphMath.canFinishAbsorb(p[0], 1f, 10f, 0f, 0.01f));
            if (p[0] < 0f) {
                p[0] = 0f;
            }
            for (int i = 0; i < 360; i++) {
                GlassMorphMath.springStep(p, 0, 1f, K, Z, DT);
                assertTrue(GlassMorphMath.shouldIncludeInMerge(p[0], true, 1f));
                assertTrue(!GlassMorphMath.canFinishAbsorb(p[0], 1f, 10f, 0f, 0.01f));
            }
            assertEquals(1f, p[0], 1e-3f);
            assertEquals(1f, GlassMorphMath.contentAlpha(p[0], true, false), 1e-6f);
        }
    }

    @Test
    public void containmentMarginSeamlessAbsorbAndVisualPresence() {
        final float[] outer = {100f, 0f, 144f, 44f};
        final float[] inside = {111f, 11f, 133f, 33f};
        final float margin = GlassMorphMath.containmentMargin(inside, outer);
        assertEquals(11f, margin, 1e-4f);
        assertEquals(margin >= 0.5f, GlassMorphMath.isContainedIn(inside, outer));
        assertTrue(GlassMorphMath.containmentMargin(new float[4], outer) < 0f);
        assertTrue(!GlassMorphMath.canFinishAbsorb(0.10f, 0f, 3f, 5f, 0.01f));
        assertTrue(GlassMorphMath.canFinishAbsorb(0.10f, 0f, 6f, 5f, 0.01f));
        assertTrue(GlassMorphMath.canFinishAbsorb(0.008f, 0f, 0.5f, 0f, 0.01f));
        assertTrue(!GlassMorphMath.canFinishAbsorb(0.008f, 0f, 0.4f, 0f, 0.01f));
        assertTrue(GlassMorphMath.absorbVisualPresence(-0.02f, 27f, 54f) > 0.45f);
        assertEquals(0f, GlassMorphMath.absorbVisualPresence(-0.02f, 0f, 54f), 1e-6f);
        assertEquals(0.25f, GlassMorphMath.absorbVisualPresence(0.25f, 0f, 54f), 1e-6f);
        assertEquals(-0.02f, GlassMorphMath.absorbVisualPresence(-0.02f, 10f, 0f), 1e-6f);
    }

    @Test
    public void pinchOffAndCoalescenceRecoilPeaksInRangeAndSettlesCleanly() {
        final float k = GlassMorphMath.stiffness(GlassMorphMath.RECOIL_RESPONSE);
        final float z = GlassMorphMath.dampingRatio(GlassMorphMath.RECOIL_BOUNCE);
        final float[] kicks = {
                GlassMorphMath.RECOIL_BUD_KICK,
                GlassMorphMath.RECOIL_PINCH_KICK,
                GlassMorphMath.RECOIL_COALESCE_KICK
        };
        for (float kick : kicks) {
            final float[] s = {0f, kick};
            float peak = 0f;
            boolean settled = false;
            for (int i = 0; i < 360; i++) {
                GlassMorphMath.springStep(s, 0, 0f, k, z, DT);
                peak = Math.max(peak, s[0]);
                if (GlassMorphMath.atRest(s[0], s[1], 0f)) {
                    settled = true;
                    break;
                }
            }
            assertTrue("recoil peak out of range: " + peak, peak >= 0.025f && peak <= 0.055f);
            assertTrue("recoil did not settle cleanly", settled);
        }
    }

    @Test
    public void rapidReversalKeepsSymmetricIconVisibilityAndPositiveBridge() {
        final float[] p = {1f, 0f};
        final float[] targets = {0f, 1f, 0f, 1f};
        for (int seg = 0; seg < targets.length; seg++) {
            final float target = targets[seg];
            final int steps = seg < 3 ? 16 : 360;
            for (int i = 0; i < steps; i++) {
                GlassMorphMath.springStep(p, 0, target, K, Z, DT);
                final float aIn = GlassMorphMath.contentAlpha(p[0], true, false);
                final float aOut = GlassMorphMath.contentAlpha(p[0], false, false);
                assertEquals(aIn, aOut, 1e-6f);
                if (p[0] >= 0.45f) {
                    assertTrue("icon alpha too low at p=" + p[0], aIn > 0.3f);
                }
                final float gap = 44.76f * GlassMorphMath.clamp01(p[0]) - 34.76f;
                if (gap <= 0f) {
                    assertTrue(GlassMorphMath.shouldMergePair(0f, gap));
                }
            }
        }
        assertEquals(1f, p[0], 1e-3f);
        assertEquals(1f, GlassMorphMath.contentAlpha(p[0], true, false), 1e-6f);
    }

    @Test
    public void emergeReversedMidwayNeverHidesImmediatelyAndSeedPeeksCloseToEdge() {
        final float[] midSamples = {0.5f, 0.65f, 0.8f, 0.9f};
        for (float p : midSamples) {
            assertTrue(!GlassMorphMath.canHideImmediatelyOnAbsorb(false, true, p, -12f));
            assertTrue(!GlassMorphMath.canFinishAbsorb(p, 0f, -12f, 15f, 0.01f));
        }
        assertTrue(!GlassMorphMath.canHideImmediatelyOnAbsorb(true, true, 0f, -2f));
        assertTrue(GlassMorphMath.canHideImmediatelyOnAbsorb(true, false, 0f, -2f));
        assertTrue(GlassMorphMath.canHideImmediatelyOnAbsorb(true, true, 0f, 3f));

        final float[] partner = {100f, 0f, 144f, 44f};
        final float[] target = {46f, 0f, 90f, 44f};
        final float[] centerSeed = new float[2];
        final float[] forwardSeed = new float[2];
        final float seedRadius = 44f * 0.58f * 0.5f;
        GlassMorphMath.chainAnchor(partner, target, centerSeed);
        GlassMorphMath.emergeSeedAnchor(partner, target, seedRadius, GlassMorphMath.SEED_INSET_FACTOR, forwardSeed);
        assertTrue("forward seed must move toward target", forwardSeed[0] < centerSeed[0]);
        assertTrue("forward seed must stay strictly contained inside partner", GlassMorphMath.isContainedIn(
                new float[] {forwardSeed[0] - seedRadius, forwardSeed[1] - seedRadius,
                        forwardSeed[0] + seedRadius, forwardSeed[1] + seedRadius}, partner));
    }

    @Test
    public void mergeSessionLatchHoldsBetweenWaveLinksAndReleasesOnce() {
        assertTrue(!GlassMorphMath.shouldKeepMergeSession(false, false, true, false, false, 0f));
        assertTrue(GlassMorphMath.shouldKeepMergeSession(false, true, false, false, false, 0f));
        assertTrue(GlassMorphMath.shouldKeepMergeSession(false, false, false, false, false, 0.1f));
        assertTrue(GlassMorphMath.shouldKeepMergeSession(true, false, true, false, false, 0f));
        assertTrue(GlassMorphMath.shouldKeepMergeSession(true, false, false, true, false, 0f));
        assertTrue(GlassMorphMath.shouldKeepMergeSession(true, false, false, false, true, 0f));
        assertTrue(!GlassMorphMath.shouldKeepMergeSession(true, false, false, false, false, GlassMorphMath.MERGE_EXIT_K_PX));
    }

    @Test
    public void spamTapReversalsAndRepeatedHiddenAbsorbNeverLockCluster() {
        final float dtScaled = (1f / 60f) * 0.40f;
        final float[] anchor = {100f, 0f, 144f, 44f};
        final float[][] layouts = {
                {46f, 0f, 90f, 44f},
                {-8f, 0f, 36f, 44f},
                {-62f, 0f, -18f, 44f},
        };
        final float[] emergeDelays = {0f, 0.025f, 0.050f};
        final float[] absorbDelays = {0f, 0.015f, 0.030f};

        final boolean[] visible = {true, true, true};
        final boolean[] transition = {false, false, false};
        final boolean[] needsSeedSnap = {false, false, false};
        final boolean[] waitingToAbsorb = {false, false, false};
        final boolean[] hideAtRest = {false, false, false};
        final boolean[] drawnSinceShow = {true, true, true};
        final float[] targetP = {1f, 1f, 1f};
        final float[] delay = {0f, 0f, 0f};
        final float[][] p = {{1f, 0f}, {1f, 0f}, {1f, 0f}};
        final float[][] cx = {{68f, 0f}, {14f, 0f}, {-40f, 0f}};
        final float[][] size = {{44f, 0f}, {44f, 0f}, {44f, 0f}};
        final float[] out = new float[2];

        // 6 rapid emerge <-> absorb reversals at 0.40x time scale, stopping on absorb to fold into the anchor.
        for (int tap = 0; tap < 6; tap++) {
            final boolean show = (tap % 2) == 1;
            boolean clusterAtRest = true;
            for (int idx = 0; idx < 3; idx++) {
                if (transition[idx] || (visible[idx] && (p[idx][0] < 0.999f || Math.abs(p[idx][1]) >= 0.01f))) {
                    clusterAtRest = false;
                    break;
                }
            }
            for (int idx = 0; idx < 3; idx++) {
                if (show) {
                    final boolean wasHidden = !visible[idx];
                    if (wasHidden) {
                        drawnSinceShow[idx] = false;
                    }
                    visible[idx] = true;
                    waitingToAbsorb[idx] = false;
                    hideAtRest[idx] = false;
                    transition[idx] = true;
                    targetP[idx] = 1f;
                    if (wasHidden) {
                        final float reqDelay = clusterAtRest ? emergeDelays[idx] : 0f;
                        p[idx][0] = 0f;
                        p[idx][1] = 0f;
                        delay[idx] = GlassMorphMath.effectiveWaveDelay(reqDelay, true);
                        needsSeedSnap[idx] = true;
                        if (delay[idx] <= 0f) {
                            needsSeedSnap[idx] = false;
                            final float sw = 44f * 0.56f;
                            GlassMorphMath.emergeSeedAnchor(anchor, layouts[idx], sw * 0.5f, GlassMorphMath.SEED_INSET_FACTOR, out);
                            cx[idx][0] = out[0];
                            cx[idx][1] = 0f;
                            size[idx][0] = sw;
                            size[idx][1] = 0f;
                        }
                    } else {
                        p[idx][0] = GlassMorphMath.clamp01(p[idx][0]);
                        delay[idx] = 0f;
                        needsSeedSnap[idx] = false;
                    }
                } else if (visible[idx]) {
                    final boolean wte = transition[idx] && targetP[idx] == 1f && (needsSeedSnap[idx] || delay[idx] > 0f);
                    final float sw = size[idx][0];
                    final float[] curRect = {cx[idx][0] - sw * 0.5f, 22f - sw * 0.5f, cx[idx][0] + sw * 0.5f, 22f + sw * 0.5f};
                    final float margin = GlassMorphMath.containmentMargin(curRect, anchor);
                    if (GlassMorphMath.canHideImmediatelyOnAbsorb(wte, drawnSinceShow[idx], p[idx][0], margin)) {
                        visible[idx] = false;
                        drawnSinceShow[idx] = false;
                        transition[idx] = false;
                        hideAtRest[idx] = false;
                        needsSeedSnap[idx] = false;
                        waitingToAbsorb[idx] = false;
                        delay[idx] = 0f;
                        targetP[idx] = 0f;
                        p[idx][0] = 0f;
                        p[idx][1] = 0f;
                    } else {
                        final boolean fromRest = clusterAtRest && !transition[idx]
                                && p[idx][0] >= 0.999f && Math.abs(p[idx][1]) < 0.01f;
                        needsSeedSnap[idx] = false;
                        hideAtRest[idx] = true;
                        transition[idx] = true;
                        targetP[idx] = 0f;
                        delay[idx] = GlassMorphMath.effectiveWaveDelay(absorbDelays[idx], fromRest);
                        waitingToAbsorb[idx] = delay[idx] > 0f;
                    }
                }
            }
            for (int f = 0; f < 5; f++) {
                for (int idx = 0; idx < 3; idx++) {
                    if (!visible[idx]) {
                        continue;
                    }
                    if (!(transition[idx] && targetP[idx] == 1f && (needsSeedSnap[idx] || delay[idx] > 0f))) {
                        drawnSinceShow[idx] = true;
                    }
                    if (needsSeedSnap[idx]) {
                        delay[idx] = Math.max(0f, delay[idx] - dtScaled);
                        if (delay[idx] <= 0f) {
                            needsSeedSnap[idx] = false;
                            final float sw = 44f * 0.56f;
                            GlassMorphMath.emergeSeedAnchor(anchor, layouts[idx], sw * 0.5f, GlassMorphMath.SEED_INSET_FACTOR, out);
                            cx[idx][0] = out[0];
                            cx[idx][1] = 0f;
                            size[idx][0] = sw;
                            size[idx][1] = 0f;
                        }
                        continue;
                    }
                    if (waitingToAbsorb[idx]) {
                        delay[idx] = Math.max(0f, delay[idx] - dtScaled);
                        if (delay[idx] <= 0f) {
                            waitingToAbsorb[idx] = false;
                        }
                        continue;
                    }
                    final float tcx = targetP[idx] >= 0.5f ? (layouts[idx][0] + layouts[idx][2]) * 0.5f : 122f;
                    final float tw = targetP[idx] >= 0.5f ? 44f : 44f * 0.56f;
                    GlassMorphMath.springStep(cx[idx], 0, tcx, K, Z, dtScaled);
                    GlassMorphMath.springStep(size[idx], 0, tw, K, Z, dtScaled);
                    GlassMorphMath.springStep(p[idx], 0, targetP[idx], K, Z, dtScaled);
                    if (hideAtRest[idx] && targetP[idx] == 0f) {
                        final float sw = size[idx][0];
                        final float[] curRect = {cx[idx][0] - sw * 0.5f, 22f - sw * 0.5f, cx[idx][0] + sw * 0.5f, 22f + sw * 0.5f};
                        final float margin = GlassMorphMath.containmentMargin(curRect, anchor);
                        final float ak = GlassMorphMath.mergeK(20f, p[idx][0]);
                        if (GlassMorphMath.canFinishAbsorb(p[idx][0], 0f, margin, ak, 0.01f)) {
                            visible[idx] = false;
                            drawnSinceShow[idx] = false;
                            transition[idx] = false;
                            hideAtRest[idx] = false;
                            p[idx][0] = 0f;
                            p[idx][1] = 0f;
                        }
                    }
                }
            }
        }

        // Let the cluster finish folding into the stationary anchor.
        for (int f = 0; f < 400; f++) {
            for (int idx = 0; idx < 3; idx++) {
                if (!visible[idx]) {
                    continue;
                }
                if (waitingToAbsorb[idx]) {
                    delay[idx] = Math.max(0f, delay[idx] - dtScaled);
                    if (delay[idx] <= 0f) {
                        waitingToAbsorb[idx] = false;
                    }
                    continue;
                }
                GlassMorphMath.springStep(cx[idx], 0, 122f, K, Z, dtScaled);
                GlassMorphMath.springStep(size[idx], 0, 44f * 0.56f, K, Z, dtScaled);
                GlassMorphMath.springStep(p[idx], 0, 0f, K, Z, dtScaled);
                final float sw = size[idx][0];
                final float[] curRect = {cx[idx][0] - sw * 0.5f, 22f - sw * 0.5f, cx[idx][0] + sw * 0.5f, 22f + sw * 0.5f};
                final float margin = GlassMorphMath.containmentMargin(curRect, anchor);
                final float ak = GlassMorphMath.mergeK(20f, p[idx][0]);
                if (GlassMorphMath.canFinishAbsorb(p[idx][0], 0f, margin, ak, 0.01f)) {
                    visible[idx] = false;
                    drawnSinceShow[idx] = false;
                    transition[idx] = false;
                    hideAtRest[idx] = false;
                    p[idx][0] = 0f;
                    p[idx][1] = 0f;
                }
            }
        }
        for (int idx = 0; idx < 3; idx++) {
            assertTrue("blob must settle hidden after spam-taps idx=" + idx, !visible[idx]);
            assertEquals(0f, p[idx][0], 1e-6f);
            assertTrue(!GlassMorphMath.shouldIncludeInMerge(p[idx][0], false, 0f));
        }

        // Repeated absorb() on already-hidden cluster must remain a pure no-op (no bump, no merge session).
        assertTrue(!GlassMorphMath.shouldKeepMergeSession(false, false, false, false, false, 0f));

        // Single subsequent emerge() must unconditionally reach full p = 1.0 for every button without rollback.
        for (int idx = 0; idx < 3; idx++) {
            visible[idx] = true;
            drawnSinceShow[idx] = false;
            transition[idx] = true;
            hideAtRest[idx] = false;
            waitingToAbsorb[idx] = false;
            targetP[idx] = 1f;
            delay[idx] = emergeDelays[idx];
            needsSeedSnap[idx] = delay[idx] > 0f;
            p[idx][0] = 0f;
            p[idx][1] = 0f;
            final float sw = 44f * 0.56f;
            GlassMorphMath.emergeSeedAnchor(anchor, layouts[idx], sw * 0.5f, GlassMorphMath.SEED_INSET_FACTOR, out);
            cx[idx][0] = out[0];
            cx[idx][1] = 0f;
            size[idx][0] = sw;
            size[idx][1] = 0f;
        }
        for (int f = 0; f < 400; f++) {
            for (int idx = 0; idx < 3; idx++) {
                if (needsSeedSnap[idx]) {
                    delay[idx] = Math.max(0f, delay[idx] - dtScaled);
                    if (delay[idx] > 0f) {
                        continue;
                    }
                    needsSeedSnap[idx] = false;
                }
                GlassMorphMath.springStep(cx[idx], 0, (layouts[idx][0] + layouts[idx][2]) * 0.5f, K, Z, dtScaled);
                GlassMorphMath.springStep(size[idx], 0, 44f, K, Z, dtScaled);
                GlassMorphMath.springStep(p[idx], 0, 1f, K, Z, dtScaled);
            }
        }
        for (int idx = 0; idx < 3; idx++) {
            assertTrue("blob must stay visible idx=" + idx, visible[idx]);
            assertEquals("blob must reach full presence idx=" + idx, 1f, p[idx][0], 1e-3f);
            assertEquals(1f, GlassMorphMath.contentAlpha(p[idx][0], true, false), 1e-6f);
        }
    }

    @Test
    public void noOvertakingOnAbsorb() {
        final float density = 3f;
        final float btn = 44f * density;
        final float halfBtn = btn * 0.5f;
        final float xMenu = 0f;
        final float[] restX = {-54f * density, -108f * density, -162f * density};
        final float[] emergeDelays = {0f, 0.025f, 0.050f};
        final float[] absorbDelays = {0f, 0.015f, 0.030f};
        final float[] rates = {60f, 120f};
        final float[] scales = {0.25f, 1f};
        for (LiquidGlassPreset preset : LiquidGlassPreset.ALL) {
            final float smoothPx = preset.smoothness * density;
            for (float fps : rates) {
                for (float ts : scales) {
                    final float dt = (1f / fps) * ts;
                    final float[][] cx = {{restX[0], 0f}, {restX[1], 0f}, {restX[2], 0f}};
                    final float[][] sz = {{btn, 0f}, {btn, 0f}, {btn, 0f}};
                    final float[][] pr = {{1f, 0f}, {1f, 0f}, {1f, 0f}};
                    final float[] rem = {absorbDelays[0], absorbDelays[1], absorbDelays[2]};
                    final boolean[] vis = {true, true, true};
                    final float[] hideT = {-1f, -1f, -1f};
                    float maxGapAfterSearch = -Float.MAX_VALUE;
                    float maxGapAfterDownload = -Float.MAX_VALUE;
                    float t = 0f;
                    for (int f = 0; f < 1600; f++) {
                        t += dt;
                        for (int i = 0; i < 3; i++) {
                            if (!vis[i]) {
                                continue;
                            }
                            float sdt = dt;
                            if (rem[i] > 0f) {
                                final float remDt = Math.max(0f, dt - rem[i]);
                                rem[i] = Math.max(0f, rem[i] - dt);
                                if (rem[i] > 0f || remDt <= 1e-5f) {
                                    continue;
                                }
                                sdt = remDt;
                            }
                            GlassMorphMath.springStep(cx[i], 0, xMenu, preset.stiffness, preset.damping, sdt);
                            GlassMorphMath.springStep(sz[i], 0, btn * preset.matchScale, preset.stiffness, preset.damping, sdt);
                            GlassMorphMath.springStep(pr[i], 0, 0f, preset.stiffness, preset.damping, sdt);
                            final float margin = halfBtn - sz[i][0] * 0.5f - Math.abs(cx[i][0] - xMenu);
                            final float ak = GlassMorphMath.mergeK(smoothPx, pr[i][0]);
                            if (pr[i][0] <= GlassMorphMath.ABSORB_SEAMLESS_PRESENCE
                                    && GlassMorphMath.canFinishAbsorb(pr[i][0], 0f, margin, ak, 0.01f)) {
                                vis[i] = false;
                                hideT[i] = t;
                            }
                        }
                        for (int i = 0; i < 3; i++) {
                            if (vis[i]) {
                                assertTrue(preset.name + " overshot menu at t=" + t, cx[i][0] <= xMenu);
                            }
                        }
                        if (vis[0] && vis[1]) {
                            assertTrue(preset.name + " down overtook search", cx[1][0] < cx[0][0]);
                        }
                        if (vis[1] && vis[2]) {
                            assertTrue(preset.name + " lock overtook down", cx[2][0] < cx[1][0]);
                        }
                        if (vis[0] && vis[2]) {
                            assertTrue(preset.name + " lock overtook search", cx[2][0] < cx[0][0]);
                        }
                        if (!vis[0] && vis[1]) {
                            maxGapAfterSearch = Math.max(maxGapAfterSearch, (xMenu - halfBtn) - (cx[1][0] + sz[1][0] * 0.5f));
                        }
                        if (!vis[1] && vis[2]) {
                            maxGapAfterDownload = Math.max(maxGapAfterDownload, (xMenu - halfBtn) - (cx[2][0] + sz[2][0] * 0.5f));
                        }
                    }
                    assertTrue(preset.name + " sequential hide order violated",
                            hideT[0] > 0f && hideT[0] <= hideT[1] && hideT[1] <= hideT[2]);
                    assertTrue(preset.name + " gap after search hide=" + maxGapAfterSearch, maxGapAfterSearch < 0f);
                    assertTrue(preset.name + " gap after download hide=" + maxGapAfterDownload, maxGapAfterDownload < 0f);
                }
            }

            // Interrupt emerge inside the tail [settle_t(download), settle_t(lock)): uniform 0/0/0 delays avoid overtaking.
            final float dt = (1f / 120f) * 0.25f;
            final float[] anchorRect = {-halfBtn, -halfBtn, halfBtn, halfBtn};
            final float seedW = btn * preset.matchScale;
            final float[][] cx = new float[3][2];
            final float[][] sz = {{seedW, 0f}, {seedW, 0f}, {seedW, 0f}};
            final float[][] pr = new float[3][2];
            final float[] rem = {emergeDelays[0], emergeDelays[1], emergeDelays[2]};
            final boolean[] trans = {true, true, true};
            final float[] pt = new float[2];
            for (int i = 0; i < 3; i++) {
                GlassMorphMath.emergeSeedAnchor(anchorRect,
                        new float[] {restX[i] - halfBtn, -halfBtn, restX[i] + halfBtn, halfBtn},
                        seedW * 0.5f, GlassMorphMath.SEED_INSET_FACTOR, pt);
                cx[i][0] = pt[0];
            }
            boolean triggeredTail = false;
            for (int f = 0; f < 1600; f++) {
                for (int i = 0; i < 3; i++) {
                    if (!trans[i]) {
                        continue;
                    }
                    float sdt = dt;
                    if (rem[i] > 0f) {
                        final float remDt = Math.max(0f, dt - rem[i]);
                        rem[i] = Math.max(0f, rem[i] - dt);
                        if (rem[i] > 0f || remDt <= 1e-5f) {
                            continue;
                        }
                        sdt = remDt;
                    }
                    GlassMorphMath.springStep(cx[i], 0, restX[i], preset.stiffness, preset.damping, sdt);
                    GlassMorphMath.springStep(sz[i], 0, btn, preset.stiffness, preset.damping, sdt);
                    GlassMorphMath.springStep(pr[i], 0, 1f, preset.stiffness, preset.damping, sdt);
                    if (Math.abs(cx[i][0] - restX[i]) <= 0.15f && Math.abs(cx[i][1]) <= 1f
                            && Math.abs(sz[i][0] - btn) <= 0.15f && Math.abs(sz[i][1]) <= 1f
                            && GlassMorphMath.atRest(pr[i][0], pr[i][1], 1f)) {
                        cx[i][0] = restX[i];
                        cx[i][1] = 0f;
                        sz[i][0] = btn;
                        sz[i][1] = 0f;
                        pr[i][0] = 1f;
                        pr[i][1] = 0f;
                        trans[i] = false;
                    }
                }
                if (!trans[0] && !trans[1] && trans[2]) {
                    triggeredTail = true;
                    break;
                }
            }
            assertTrue(preset.name + " expected emerge settle-tail window", triggeredTail);
            final boolean clusterAtRest = !trans[0] && !trans[1] && !trans[2];
            assertTrue(!clusterAtRest);
            final boolean[] vis = {true, true, true};
            final float[] tailRem = {
                    GlassMorphMath.effectiveWaveDelay(absorbDelays[0], clusterAtRest),
                    GlassMorphMath.effectiveWaveDelay(absorbDelays[1], clusterAtRest),
                    GlassMorphMath.effectiveWaveDelay(absorbDelays[2], clusterAtRest)
            };
            assertEquals(0f, tailRem[0], 1e-6f);
            assertEquals(0f, tailRem[1], 1e-6f);
            assertEquals(0f, tailRem[2], 1e-6f);
            final float[] tailHideT = {-1f, -1f, -1f};
            float tailT = 0f;
            for (int f = 0; f < 1600; f++) {
                tailT += dt;
                for (int i = 0; i < 3; i++) {
                    if (!vis[i]) {
                        continue;
                    }
                    float sdt = dt;
                    if (tailRem[i] > 0f) {
                        final float remDt = Math.max(0f, dt - tailRem[i]);
                        tailRem[i] = Math.max(0f, tailRem[i] - dt);
                        if (tailRem[i] > 0f || remDt <= 1e-5f) {
                            continue;
                        }
                        sdt = remDt;
                    }
                    GlassMorphMath.springStep(cx[i], 0, xMenu, preset.stiffness, preset.damping, sdt);
                    GlassMorphMath.springStep(sz[i], 0, seedW, preset.stiffness, preset.damping, sdt);
                    GlassMorphMath.springStep(pr[i], 0, 0f, preset.stiffness, preset.damping, sdt);
                    final float margin = halfBtn - sz[i][0] * 0.5f - Math.abs(cx[i][0] - xMenu);
                    final float ak = GlassMorphMath.mergeK(smoothPx, pr[i][0]);
                    if (pr[i][0] <= GlassMorphMath.ABSORB_SEAMLESS_PRESENCE
                            && GlassMorphMath.canFinishAbsorb(pr[i][0], 0f, margin, ak, 0.01f)) {
                        vis[i] = false;
                        tailHideT[i] = tailT;
                    }
                }
                for (int i = 0; i < 3; i++) {
                    if (vis[i]) {
                        assertTrue(preset.name + " tail overshot menu", cx[i][0] <= xMenu);
                    }
                }
                if (vis[0] && vis[1]) {
                    assertTrue(preset.name + " tail down overtook search", cx[1][0] < cx[0][0]);
                }
                if (vis[1] && vis[2]) {
                    assertTrue(preset.name + " tail lock overtook down", cx[2][0] < cx[1][0]);
                }
            }
            assertTrue(preset.name + " tail sequential hide order violated",
                    tailHideT[0] > 0f && tailHideT[0] <= tailHideT[1] && tailHideT[1] <= tailHideT[2]);
        }
    }

    @Test
    public void effectiveWaveDelayIsZeroForInFlightReversals() {
        assertEquals(0.030f, GlassMorphMath.effectiveWaveDelay(0.030f, true), 1e-6f);
        assertEquals(0f, GlassMorphMath.effectiveWaveDelay(0.030f, false), 1e-6f);
        assertEquals(0f, GlassMorphMath.effectiveWaveDelay(0.015f, false), 1e-6f);
        assertEquals(0f, GlassMorphMath.effectiveWaveDelay(-0.02f, true), 1e-6f);
        assertEquals(0f, GlassMorphMath.effectiveWaveDelay(0f, true), 1e-6f);
    }

    @Test
    public void spatialClearanceSuppressesIconOverlapWithoutHidePop() {
        final float btn = 44f;
        // Guard zero/negative size
        assertEquals(1f, GlassMorphMath.anchorClearance(0f, 0f, btn), 1e-6f);
        assertEquals(1f, GlassMorphMath.neighborClearance(0f, 0f, 1f), 1e-6f);

        // Anchor clearance at rest (33..46.2 dp) and during 1.20x pulse (39.6..46.2 dp, still 1.0 at 54 dp pitch)
        assertEquals(0f, GlassMorphMath.anchorClearance(0f, btn, btn), 1e-6f);
        assertEquals(0f, GlassMorphMath.anchorClearance(0.75f * btn, btn, btn), 1e-6f);
        assertEquals(1f, GlassMorphMath.anchorClearance(1.05f * btn, btn, btn), 1e-6f);
        final float pulsed = btn * 1.2f;
        assertEquals(0f, GlassMorphMath.anchorClearance(0.75f * pulsed, btn, pulsed), 1e-6f);
        assertEquals(1f, GlassMorphMath.anchorClearance(54f, btn, pulsed), 1e-6f);

        // Neighbor clearance suppresses overlapping lower-priority icons when mask = 1, releases when mask = 0
        assertEquals(0f, GlassMorphMath.neighborClearance(0.70f * btn, btn, 1f), 1e-6f);
        assertEquals(1f, GlassMorphMath.neighborClearance(1.00f * btn, btn, 1f), 1e-6f);
        assertEquals(1f, GlassMorphMath.neighborClearance(0f, btn, 0f), 1e-6f);

        // Dual-receiver hide continuity across matchScale {0.05, 0.58}, rootLive {44, 52.8, 56}, fractional mRoot, and denom == 0
        final float[] matchScales = {0.05f, 0.58f};
        final float[] rootLives = {btn, pulsed, 56f};
        int nonzeroRelinkChecks = 0;
        for (float ms : matchScales) {
            final float primLive = btn * ms;
            for (float rootLive : rootLives) {
                final float pStart = Math.max(0f, 0.5f * (rootLive - primLive));
                final float pEnd = Math.max(pStart + 1e-3f, GlassMorphMath.ANCHOR_CLEAR_START * Math.max(btn, rootLive));
                final float primDistInside = Math.max(0f, pStart - 0.5f);
                final float pMask = GlassMorphMath.smoothstep(pStart, pEnd, primDistInside);
                assertEquals(0f, pMask, 1e-6f);
                final float rootStart = GlassMorphMath.NEIGHBOR_MASK_START * rootLive;
                final float rootEnd = Math.max(rootStart + 1e-3f, GlassMorphMath.ANCHOR_CLEAR_START * Math.max(btn, rootLive));
                // Place download halfway through root's mask ramp so 0 < mRoot < 1 (non-degenerate fractional check)
                final float downDistFromRoot = 0.5f * (rootStart + rootEnd);
                final float downDistFromPrim = Math.abs(downDistFromRoot - primDistInside);
                final float mPrim = GlassMorphMath.smoothstep(
                        GlassMorphMath.NEIGHBOR_MASK_START * primLive,
                        Math.max(GlassMorphMath.NEIGHBOR_MASK_START * primLive + 1e-3f,
                                GlassMorphMath.NEIGHBOR_CLEAR_START * Math.max(btn, primLive)),
                        downDistFromPrim);
                final float mRoot = GlassMorphMath.smoothstep(rootStart, rootEnd, downDistFromRoot);
                assertTrue(mRoot > 0.4f && mRoot < 0.6f);
                assertTrue(mPrim > 0f);
                assertEquals(mRoot, GlassMorphMath.blendReceiverMask(mPrim, mRoot, pMask), 1e-6f);
                // Counterfactual lock clearance immediately before vs after intermediate search hides (relink download -> root)
                final float scBefore = GlassMorphMath.neighborClearance(0.5f * btn, btn,
                        GlassMorphMath.blendReceiverMask(mPrim, mRoot, pMask));
                final float scAfter = GlassMorphMath.neighborClearance(0.5f * btn, btn, mRoot);
                assertTrue(scBefore > 0f && scBefore < 1f);
                assertEquals("chained relink clearance jump", scBefore, scAfter, 1e-6f);
                nonzeroRelinkChecks++;
            }
        }
        assertEquals(6, nonzeroRelinkChecks);
        assertEquals(0f, GlassMorphMath.blendReceiverMask(0f, 0.4f, 0f), 1e-6f);
        assertEquals(0f, GlassMorphMath.blendReceiverMask(0f, 0.5f, 1f), 1e-6f);
        assertEquals(0f, GlassMorphMath.blendReceiverMask(0.6f, 0f, 1f), 1e-6f);
        assertEquals(0.6f, GlassMorphMath.blendReceiverMask(0.6f, 1f, 1f), 1e-6f);

        // Counterfactual frozen-coordinate check: hiding search inside a 1.20x pulsed menu while down is visible at -48 dp
        final float downX = -48f;
        final float searchXAtHide = -(0.5f * (pulsed - btn * 0.05f) - 0.2f);
        final float maskAtHide = GlassMorphMath.smoothstep(
                GlassMorphMath.NEIGHBOR_MASK_START * pulsed,
                GlassMorphMath.ANCHOR_CLEAR_START * pulsed, Math.abs(searchXAtHide));
        final float scWithSearch = GlassMorphMath.anchorClearance(Math.abs(downX), btn, pulsed)
                * GlassMorphMath.neighborClearance(Math.abs(downX - searchXAtHide), btn, maskAtHide);
        final float scWithoutSearch = GlassMorphMath.anchorClearance(Math.abs(downX), btn, pulsed);
        assertTrue(scWithoutSearch > 0.99f);
        assertEquals("pulsed hide clearance pop", scWithoutSearch, scWithSearch, 1e-6f);

        // 100 rapid spam-tap trials at 0.25x with wave delays & emergeSeedAnchor: zero anchor/sibling overlap and zero counterfactual hide jump
        final LiquidGlassPreset preset = LiquidGlassPreset.IOS_EXACT;
        final float dt = (1f / 60f) * 0.25f;
        final float[] restX = {-54f, -108f, -162f};
        final float[] emergeDelays = {0f, 0.025f, 0.050f};
        final float[] absorbDelays = {0f, 0.015f, 0.030f};
        final float[] anchorRect = {-btn * 0.5f, -btn * 0.5f, btn * 0.5f, btn * 0.5f};
        final float[] pt = new float[2];
        final java.util.Random rng = new java.util.Random(11L);
        int hideEventsChecked = 0;
        for (int trial = 0; trial < 100; trial++) {
            final float[][] cx = {{restX[0], 0f}, {restX[1], 0f}, {restX[2], 0f}};
            final float[][] sz = {{btn, 0f}, {btn, 0f}, {btn, 0f}};
            final float[][] pr = {{1f, 0f}, {1f, 0f}, {1f, 0f}};
            final float[] rem = {0f, 0f, 0f};
            final boolean[] vis = {true, true, true};
            final boolean[] trans = {false, false, false};
            final float[] taps = new float[12];
            for (int k = 0; k < taps.length; k++) {
                taps[k] = rng.nextFloat() * 1.4f;
            }
            java.util.Arrays.sort(taps);
            int ti = 0;
            float tgt = 1f;
            float t = 0f;
            for (int f = 0; f < 420; f++) {
                t += dt;
                while (ti < taps.length && t >= taps[ti]) {
                    tgt = tgt > 0.5f ? 0f : 1f;
                    final boolean atRest = !trans[0] && !trans[1] && !trans[2];
                    for (int i = 0; i < 3; i++) {
                        if (tgt > 0.5f) {
                            if (!vis[i]) {
                                vis[i] = true;
                                final float sw = btn * preset.matchScale;
                                GlassMorphMath.emergeSeedAnchor(anchorRect,
                                        new float[] {restX[i] - btn * 0.5f, -btn * 0.5f, restX[i] + btn * 0.5f, btn * 0.5f},
                                        sw * 0.5f, GlassMorphMath.SEED_INSET_FACTOR, pt);
                                cx[i][0] = pt[0];
                                cx[i][1] = 0f;
                                sz[i][0] = sw;
                                sz[i][1] = 0f;
                                pr[i][0] = 0f;
                                pr[i][1] = 0f;
                                rem[i] = GlassMorphMath.effectiveWaveDelay(emergeDelays[i], atRest);
                            } else {
                                rem[i] = 0f;
                            }
                            trans[i] = true;
                        } else if (vis[i]) {
                            rem[i] = GlassMorphMath.effectiveWaveDelay(absorbDelays[i], atRest);
                            trans[i] = true;
                        }
                    }
                    ti++;
                }
                final boolean[] willHide = {false, false, false};
                boolean anyHide = false;
                for (int i = 0; i < 3; i++) {
                    if (!vis[i]) {
                        continue;
                    }
                    float sdt = dt;
                    if (rem[i] > 0f) {
                        final float remDt = Math.max(0f, dt - rem[i]);
                        rem[i] = Math.max(0f, rem[i] - dt);
                        if (rem[i] > 0f || remDt <= 1e-5f) {
                            continue;
                        }
                        sdt = remDt;
                    }
                    GlassMorphMath.springStep(cx[i], 0, tgt > 0.5f ? restX[i] : 0f, preset.stiffness, preset.damping, sdt);
                    GlassMorphMath.springStep(sz[i], 0, tgt > 0.5f ? btn : btn * preset.matchScale, preset.stiffness, preset.damping, sdt);
                    GlassMorphMath.springStep(pr[i], 0, tgt, preset.stiffness, preset.damping, sdt);
                    if (tgt < 0.5f) {
                        final float margin = btn * 0.5f - sz[i][0] * 0.5f - Math.abs(cx[i][0]);
                        final float ak = GlassMorphMath.mergeK(preset.smoothness * 3f, pr[i][0]);
                        if (pr[i][0] <= GlassMorphMath.ABSORB_SEAMLESS_PRESENCE
                                && GlassMorphMath.canFinishAbsorb(pr[i][0], 0f, margin * 3f, ak, 0.01f)) {
                            willHide[i] = true;
                            anyHide = true;
                        }
                    } else if (Math.abs(cx[i][0] - restX[i]) <= 0.05f && Math.abs(cx[i][1]) <= 0.33f
                            && GlassMorphMath.atRest(pr[i][0], pr[i][1], 1f)) {
                        trans[i] = false;
                    }
                }
                if (anyHide) {
                    final float[] ncBefore = new float[3];
                    final boolean[] hasHidingHigher = {false, false, false};
                    for (int i = 0; i < 3; i++) {
                        if (!vis[i] || willHide[i]) {
                            continue;
                        }
                        for (int h = 0; h < i; h++) {
                            if (willHide[h]) {
                                hasHidingHigher[i] = true;
                                break;
                            }
                        }
                        ncBefore[i] = computeNeighborClearance(i, cx, vis, rem, tgt, btn);
                    }
                    for (int i = 0; i < 3; i++) {
                        if (willHide[i]) {
                            vis[i] = false;
                            trans[i] = false;
                        }
                    }
                    for (int i = 0; i < 3; i++) {
                        if (!vis[i]) {
                            continue;
                        }
                        final float ncAfter = computeNeighborClearance(i, cx, vis, rem, tgt, btn);
                        assertEquals("counterfactual hide neighbor clearance jump", ncBefore[i], ncAfter, 1e-6f);
                        if (hasHidingHigher[i] && ncBefore[i] > 0f) {
                            hideEventsChecked++;
                        }
                    }
                }
                final float[] alphas = new float[3];
                for (int i = 0; i < 3; i++) {
                    if (!vis[i] || (tgt > 0.5f && rem[i] > 0f)) {
                        continue;
                    }
                    final float vp = tgt > 0.5f
                            ? pr[i][0] : GlassMorphMath.absorbVisualPresence(pr[i][0], Math.abs(cx[i][0]), Math.abs(restX[i]));
                    alphas[i] = GlassMorphMath.contentAlpha(vp, tgt > 0.5f, false)
                            * computeFlatClearance(i, cx, vis, rem, tgt, btn);
                }
                for (int i = 0; i < 3; i++) {
                    if (vis[i] && Math.abs(cx[i][0]) < GlassMorphMath.ANCHOR_CLEAR_START * btn) {
                        assertEquals("icon visible inside anchor zone", 0f, alphas[i], 1e-6f);
                    }
                    for (int j = 0; j < i; j++) {
                        if (vis[i] && vis[j] && Math.abs(cx[i][0] - cx[j][0]) < GlassMorphMath.NEIGHBOR_CLEAR_START * btn) {
                            assertEquals("overlapping sibling icons visible", 0f, Math.min(alphas[i], alphas[j]), 1e-6f);
                        }
                    }
                }
            }
        }
        assertTrue("expected hide transitions during spam sweep", hideEventsChecked > 50);
    }

    private static float computeFlatClearance(int idx, float[][] cx, boolean[] vis, float[] rem, float tgt, float btn) {
        return GlassMorphMath.anchorClearance(Math.abs(cx[idx][0]), btn, btn)
                * computeNeighborClearance(idx, cx, vis, rem, tgt, btn);
    }

    private static float computeNeighborClearance(int idx, float[][] cx, boolean[] vis, float[] rem, float tgt, float btn) {
        float nc = 1f;
        for (int j = 0; j < idx; j++) {
            if (!vis[j] || (tgt > 0.5f && rem[j] > 0f)) {
                continue;
            }
            final float mask = GlassMorphMath.smoothstep(
                    GlassMorphMath.NEIGHBOR_MASK_START * btn,
                    GlassMorphMath.ANCHOR_CLEAR_START * btn, Math.abs(cx[j][0]));
            nc = Math.min(nc, GlassMorphMath.neighborClearance(Math.abs(cx[idx][0] - cx[j][0]), btn, mask));
        }
        return nc;
    }
}
