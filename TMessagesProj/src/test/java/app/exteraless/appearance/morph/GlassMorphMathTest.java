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
        final float[] absorbDelays = {0.070f, 0.035f, 0f};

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
                        p[idx][0] = 0f;
                        p[idx][1] = 0f;
                        delay[idx] = emergeDelays[idx];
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
                        final boolean fromRest = p[idx][0] >= 0.999f && Math.abs(p[idx][1]) < 0.01f;
                        needsSeedSnap[idx] = false;
                        hideAtRest[idx] = true;
                        transition[idx] = true;
                        targetP[idx] = 0f;
                        delay[idx] = fromRest ? absorbDelays[idx] : 0f;
                        waitingToAbsorb[idx] = fromRest && delay[idx] > 0f;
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
    public void fanClusterOrderOutsideInGapAndReversibleIcons() {
        final float btn = 44f, halfBtn = btn * 0.5f, restGap = 10f;
        final float[] restX = {-54f, -108f, -162f};
        final float[] anchorRect = {-halfBtn, -halfBtn, halfBtn, halfBtn};
        assertEquals(0.75f, GlassMorphMath.fanThreshold(0, 3), 1e-6f);
        assertEquals(0.88f, GlassMorphMath.fanThreshold(1, 3), 1e-6f);
        assertEquals(1.00f, GlassMorphMath.fanThreshold(2, 3), 1e-6f);
        assertEquals(1.00f, GlassMorphMath.fanThreshold(0, 1), 1e-6f);
        assertEquals(0f, GlassMorphMath.fanProgress(0f, 0.75f), 1e-6f);
        assertEquals(1f, GlassMorphMath.fanProgress(0.75f, 0.75f), 1e-6f);
        assertEquals(0f, GlassMorphMath.smoothClamp01Deriv(1f), 1e-6f);
        final float eps = 1e-4f;
        final float[] derivProbes = {0.2f, 0.5f, 1f - GlassMorphMath.FAN_TOP_KNEE, 0.89f, 0.96f};
        for (float u : derivProbes) {
            final float fd = (GlassMorphMath.smoothClamp01(u + eps) - GlassMorphMath.smoothClamp01(u - eps)) / (2f * eps);
            assertEquals("smoothClamp01Deriv mismatch at u=" + u, fd, GlassMorphMath.smoothClamp01Deriv(u), 2e-2f);
        }
        assertEquals(0f, GlassMorphMath.fanAnchorClearance(GlassMorphMath.FAN_ANCHOR_CLEAR_START * btn, btn), 1e-6f);
        assertEquals(1f, GlassMorphMath.fanAnchorClearance(GlassMorphMath.FAN_ANCHOR_CLEAR_END * btn, btn), 1e-6f);
        assertEquals(1f, GlassMorphMath.fanAnchorClearance(0f, 0f), 1e-6f);

        // Strict monotonicity x_lock < x_down < x_search < x_menu and edge gap <= resting gap for all t in (0, 1].
        final float[] matchScales = {0.05f, 0.30f, 0.58f, 0.80f};
        final float[] seed = new float[2];
        for (float ms : matchScales) {
            final float sw = btn * ms;
            GlassMorphMath.emergeSeedAnchor(anchorRect, new float[] {-54f - halfBtn, -halfBtn, -54f + halfBtn, halfBtn},
                    sw * 0.5f, GlassMorphMath.SEED_INSET_FACTOR, seed);
            final float sx = seed[0];
            for (int step = 1; step <= 1000; step++) {
                final float t = step / 1000f;
                final float[] x = new float[3];
                final float[] r = new float[3];
                for (int i = 0; i < 3; i++) {
                    final float pi = GlassMorphMath.fanProgress(t, GlassMorphMath.fanThreshold(i, 3));
                    x[i] = GlassMorphMath.lerp(sx, restX[i], pi);
                    r[i] = 0.5f * GlassMorphMath.lerp(sw, btn, pi);
                }
                assertTrue("order violated ms=" + ms + " t=" + t, x[2] < x[1] && x[1] < x[0] && x[0] < 0f);
                assertTrue("menu-search gap > restGap", (0f - halfBtn) - (x[0] + r[0]) <= restGap + 1e-4f);
                assertTrue("search-down gap > restGap", (x[0] - r[0]) - (x[1] + r[1]) <= restGap + 1e-4f);
                assertTrue("down-lock gap > restGap", (x[1] - r[1]) - (x[2] + r[2]) <= restGap + 1e-4f);
            }
        }

        // Absorb (t: 1 -> 0) moves lock strictly before down and search (outside-in) with edge gap <= restGap across all presets.
        final float dt = (1f / 120f) * 0.25f;
        for (LiquidGlassPreset preset : LiquidGlassPreset.ALL) {
            final float sw = btn * preset.matchScale;
            GlassMorphMath.emergeSeedAnchor(anchorRect, new float[] {-54f - halfBtn, -halfBtn, -54f + halfBtn, halfBtn},
                    sw * 0.5f, GlassMorphMath.SEED_INSET_FACTOR, seed);
            final float sx = seed[0];
            final float[] master = {1f, 0f};
            final int[] firstMove = {-1, -1, -1};
            final float fanK = GlassMorphMath.fanCloseStiffness(preset.stiffness);
            final float fanZ = GlassMorphMath.fanCloseDamping(preset.damping);
            for (int f = 1; f <= 2000; f++) {
                GlassMorphMath.springStep(master, 0, 0f, fanK, fanZ, dt);
                if (master[0] <= 0f) {
                    master[0] = 0f;
                    master[1] = 0f;
                }
                final float t = Math.max(0f, Math.min(1f, master[0]));
                if (master[0] <= 0f || GlassMorphMath.atRest(master[0], master[1], 0f)
                        || (master[0] <= GlassMorphMath.FAN_CLOSE_SETTLE_T
                                && Math.abs(master[1]) <= GlassMorphMath.FAN_CLOSE_SETTLE_V)) {
                    break;
                }
                final float[] x = new float[3];
                final float[] r = new float[3];
                for (int i = 0; i < 3; i++) {
                    final float pi = GlassMorphMath.fanProgress(t, GlassMorphMath.fanThreshold(i, 3));
                    x[i] = GlassMorphMath.lerp(sx, restX[i], pi);
                    r[i] = 0.5f * GlassMorphMath.lerp(sw, btn, pi);
                    if (firstMove[i] < 0 && x[i] > restX[i] + 0.05f) {
                        firstMove[i] = f;
                    }
                }
                assertTrue(preset.name + " order violated on absorb", x[2] < x[1] && x[1] < x[0] && x[0] < 0f);
                assertTrue(preset.name + " menu-search gap > restGap", (0f - halfBtn) - (x[0] + r[0]) <= restGap + 1e-4f);
                assertTrue(preset.name + " search-down gap > restGap", (x[0] - r[0]) - (x[1] + r[1]) <= restGap + 1e-4f);
                assertTrue(preset.name + " down-lock gap > restGap", (x[1] - r[1]) - (x[2] + r[2]) <= restGap + 1e-4f);
            }
            assertTrue(preset.name + " must fold outside-in (lock -> down -> search): "
                    + java.util.Arrays.toString(firstMove),
                    firstMove[2] > 0 && firstMove[2] < firstMove[1] && firstMove[1] < firstMove[0]);
        }

        // 10 random mid-flight reversals of master spring t preserve velocity, exact reversibility, and vivid icons for t > 0.5.
        final LiquidGlassPreset ios = LiquidGlassPreset.IOS_EXACT;
        final float sw = btn * ios.matchScale;
        GlassMorphMath.emergeSeedAnchor(anchorRect, new float[] {-54f - halfBtn, -halfBtn, -54f + halfBtn, halfBtn},
                sw * 0.5f, GlassMorphMath.SEED_INSET_FACTOR, seed);
        final float sx = seed[0];
        final float[] master = {0f, 0f};
        float target = 1f;
        final java.util.Random rng = new java.util.Random(42L);
        int aboveHalfSamples = 0;
        final float iosOpenK = GlassMorphMath.fanStiffness(ios.stiffness);
        final float iosOpenZ = GlassMorphMath.fanDamping(ios.damping);
        final float iosCloseK = GlassMorphMath.fanCloseStiffness(ios.stiffness);
        final float iosCloseZ = GlassMorphMath.fanCloseDamping(ios.damping);
        for (int rev = 0; rev < 10; rev++) {
            final int frames = 12 + rng.nextInt(45);
            for (int f = 0; f < frames; f++) {
                final boolean closing = target < 0.5f;
                GlassMorphMath.springStep(master, 0, target,
                        closing ? iosCloseK : iosOpenK, closing ? iosCloseZ : iosOpenZ, dt);
                if (closing && master[0] <= 0f) {
                    master[0] = 0f;
                    master[1] = 0f;
                }
                final float t = Math.max(0f, Math.min(1f, master[0]));
                if (t > 0.5f) {
                    aboveHalfSamples++;
                    for (int i = 0; i < 3; i++) {
                        final float pi = GlassMorphMath.fanProgress(t, GlassMorphMath.fanThreshold(i, 3));
                        final float xi = GlassMorphMath.lerp(sx, restX[i], pi);
                        final float alphaIn = GlassMorphMath.contentAlpha(pi, true, false)
                                * GlassMorphMath.fanAnchorClearance(Math.abs(xi), btn);
                        final float alphaOut = GlassMorphMath.contentAlpha(pi, false, false)
                                * GlassMorphMath.fanAnchorClearance(Math.abs(xi), btn);
                        assertEquals("reversible alpha mismatch", alphaIn, alphaOut, 1e-6f);
                        assertTrue("icon faded too hard at t=" + t + " idx=" + i + " alpha=" + alphaIn, alphaIn > 0.5f);
                    }
                }
            }
            final float posBefore = master[0], velBefore = master[1];
            target = target > 0.5f ? 0f : 1f;
            final boolean closingNow = target < 0.5f;
            GlassMorphMath.springStep(master, 0, target,
                    closingNow ? iosCloseK : iosOpenK, closingNow ? iosCloseZ : iosOpenZ, 1e-4f);
            assertEquals("position jump on reversal", posBefore, master[0], 1e-3f);
            assertEquals("velocity jump on reversal", velBefore, master[1], 0.1f);
        }
        assertTrue("expected reversal samples with t > 0.5", aboveHalfSamples > 20);
    }

    @Test
    public void fanClusterPacingTakesFullCriticallyDampedDuration() {
        assertEquals(1f, GlassMorphMath.fanStiffness(Float.NaN), 1e-6f);
        assertEquals(1f, GlassMorphMath.fanStiffness(0f), 1e-6f);
        assertEquals(1f, GlassMorphMath.fanStiffness(1.5f), 1e-6f);
        assertEquals(1f, GlassMorphMath.fanDamping(Float.NaN), 1e-6f);
        assertEquals(1f, GlassMorphMath.fanDamping(0.25f), 1e-6f);
        assertEquals(1.30f, GlassMorphMath.fanDamping(1.30f), 1e-6f);
        assertEquals(1f, GlassMorphMath.fanCloseStiffness(Float.NaN), 1e-6f);
        assertEquals(1f, GlassMorphMath.fanCloseStiffness(0f), 1e-6f);
        assertEquals(1f, GlassMorphMath.fanCloseStiffness(3f), 1e-6f);
        assertEquals(GlassMorphMath.FAN_CLOSE_MIN_DAMPING, GlassMorphMath.fanCloseDamping(Float.NaN), 1e-6f);
        assertEquals(GlassMorphMath.FAN_CLOSE_MIN_DAMPING, GlassMorphMath.fanCloseDamping(0.70f), 1e-6f);
        assertEquals(1.30f * GlassMorphMath.FAN_CLOSE_DAMPING_SCALE, GlassMorphMath.fanCloseDamping(1.30f), 1e-6f);

        final float dt = 1f / 120f;
        final LiquidGlassPreset ios = LiquidGlassPreset.IOS_EXACT;
        final float iosK = GlassMorphMath.fanStiffness(ios.stiffness);
        final float iosZ = GlassMorphMath.fanDamping(ios.damping);
        final float iosCloseK = GlassMorphMath.fanCloseStiffness(ios.stiffness);
        final float iosCloseZ = GlassMorphMath.fanCloseDamping(ios.damping);
        final float[] open = {0f, 0f};
        float open08 = -1f, open95 = -1f, open96 = -1f, openEnd = -1f;
        for (int f = 1; f <= 300; f++) {
            final float sec = f * dt;
            GlassMorphMath.springStep(open, 0, 1f, iosK, iosZ, dt);
            if (open08 < 0f && open[0] >= 0.08f) {
                open08 = sec;
            }
            if (open95 < 0f && open[0] >= 0.95f) {
                open95 = sec;
            }
            if (open96 < 0f && open[0] >= 0.96f) {
                open96 = sec;
            }
            if (GlassMorphMath.atRest(open[0], open[1], 1f)
                    || (GlassMorphMath.fanProgress(open[0], 1f) >= 0.9997f && Math.abs(open[1]) <= 0.05f)) {
                openEnd = sec;
                break;
            }
        }
        assertTrue("iOS Exact fan open 95% too fast/slow: " + open95, open95 >= 0.35f && open95 <= 0.55f);
        assertTrue("iOS Exact fan open failed to settle smoothly: " + openEnd, openEnd > open95 && openEnd < 1.0f);

        final float[] close = {1f, 0f};
        float close10 = -1f, close08 = -1f, close05 = -1f, closeEnd = -1f;
        for (int f = 1; f <= 300; f++) {
            final float sec = f * dt;
            GlassMorphMath.springStep(close, 0, 0f, iosCloseK, iosCloseZ, dt);
            if (close[0] <= 0f) {
                close[0] = 0f;
                close[1] = 0f;
            }
            if (close10 < 0f && close[0] <= 0.10f) {
                close10 = sec;
            }
            if (close08 < 0f && close[0] <= 0.08f) {
                close08 = sec;
            }
            if (close05 < 0f && close[0] <= 0.05f) {
                close05 = sec;
            }
            if (close[0] <= 0f || GlassMorphMath.atRest(close[0], close[1], 0f)
                    || (close[0] <= GlassMorphMath.FAN_CLOSE_SETTLE_T
                            && Math.abs(close[1]) <= GlassMorphMath.FAN_CLOSE_SETTLE_V)) {
                closeEnd = sec;
                break;
            }
        }
        final float openVisible = open96 - open08;
        final float closeRatio = close08 / openVisible;
        final float closeTail = closeEnd - close08;
        assertTrue("iOS Exact fan close 10% out of 300..370ms: " + close10, close10 >= 0.30f && close10 <= 0.37f);
        assertTrue("iOS Exact fan close 5% too fast/slow: " + close05, close05 >= 0.35f && close05 <= 0.50f);
        assertTrue("open/close visible ratio out of [0.75, 1.25]: " + closeRatio, closeRatio >= 0.75f && closeRatio <= 1.25f);
        assertTrue("close invisible tail must be crisp (<= 100 ms): " + closeTail, closeTail > 0f && closeTail <= 0.10f);
        assertTrue("iOS Exact fan close failed to settle smoothly: " + closeEnd, closeEnd > close05 && closeEnd < 0.60f);

        // Every built-in preset and overdamped damping = 1.30 settles cleanly in both directions.
        final float[][] configs = new float[LiquidGlassPreset.ALL.length + 1][4];
        for (int i = 0; i < LiquidGlassPreset.ALL.length; i++) {
            configs[i][0] = GlassMorphMath.fanStiffness(LiquidGlassPreset.ALL[i].stiffness);
            configs[i][1] = GlassMorphMath.fanDamping(LiquidGlassPreset.ALL[i].damping);
            configs[i][2] = GlassMorphMath.fanCloseStiffness(LiquidGlassPreset.ALL[i].stiffness);
            configs[i][3] = GlassMorphMath.fanCloseDamping(LiquidGlassPreset.ALL[i].damping);
        }
        configs[LiquidGlassPreset.ALL.length][0] = iosK;
        configs[LiquidGlassPreset.ALL.length][1] = GlassMorphMath.fanDamping(1.30f);
        configs[LiquidGlassPreset.ALL.length][2] = iosCloseK;
        configs[LiquidGlassPreset.ALL.length][3] = GlassMorphMath.fanCloseDamping(1.30f);
        for (float[] cfg : configs) {
            final float[] sOpen = {0f, 0f}, sClose = {1f, 0f};
            boolean doneOpen = false, doneClose = false;
            for (int f = 1; f <= 400 && (!doneOpen || !doneClose); f++) {
                if (!doneOpen) {
                    GlassMorphMath.springStep(sOpen, 0, 1f, cfg[0], cfg[1], dt);
                    doneOpen = GlassMorphMath.atRest(sOpen[0], sOpen[1], 1f)
                            || (GlassMorphMath.fanProgress(sOpen[0], 1f) >= 0.9997f && Math.abs(sOpen[1]) <= 0.05f);
                }
                if (!doneClose) {
                    GlassMorphMath.springStep(sClose, 0, 0f, cfg[2], cfg[3], dt);
                    if (sClose[0] <= 0f) {
                        sClose[0] = 0f;
                        sClose[1] = 0f;
                    }
                    doneClose = sClose[0] <= 0f || GlassMorphMath.atRest(sClose[0], sClose[1], 0f)
                            || (sClose[0] <= GlassMorphMath.FAN_CLOSE_SETTLE_T
                                    && Math.abs(sClose[1]) <= GlassMorphMath.FAN_CLOSE_SETTLE_V);
                }
            }
            assertTrue("fan open did not settle for k=" + cfg[0] + " z=" + cfg[1], doneOpen);
            assertTrue("fan close did not settle for k=" + cfg[2] + " z=" + cfg[3], doneClose);
        }

        // At FAN_CLOSE_SETTLE_T even at max matchScale = 0.80, the farthest circle stays submerged inside anchor.
        final float btn = 44f, half = btn * 0.5f, sw = btn * 0.80f;
        final float[] anchor = {-half, -half, half, half};
        final float[] seed = new float[2];
        GlassMorphMath.emergeSeedAnchor(anchor, new float[] {-162f - half, -half, -162f + half, half},
                sw * 0.5f, GlassMorphMath.SEED_INSET_FACTOR, seed);
        final float pi = GlassMorphMath.fanProgress(GlassMorphMath.FAN_CLOSE_SETTLE_T, 1f);
        final float cx = GlassMorphMath.lerp(seed[0], -162f, pi);
        final float rad = 0.5f * GlassMorphMath.lerp(sw, btn, pi);
        final float margin = GlassMorphMath.containmentMargin(new float[] {cx - rad, -rad, cx + rad, rad}, anchor);
        assertTrue("farthest drop must stay submerged at close settle t, margin=" + margin, margin >= 0.5f);
    }

    @Test
    public void pressSpringLiftsQuickTapSettlesCleanlyAndIsIndependentOfFanState() {
        final float dt = 1f / 120f;
        // Plush ramp: first 2 frames (16.7 ms) rise smoothly instead of snapping straight to full scale.
        final float[] ramp = {0f, 0f};
        GlassMorphMath.pressStep(ramp, 0, 1f, dt);
        GlassMorphMath.pressStep(ramp, 0, 1f, dt);
        assertTrue("press rose too aggressively in first 2 frames: " + ramp[0], ramp[0] > 0.02f && ramp[0] < 0.15f);

        final float[] holds = {0.05f, 0.12f, 0.25f};
        for (float hold : holds) {
            final float[] press = {0f, 0f};
            float peak = 0f;
            boolean settled = false;
            for (int f = 1; f <= 300; f++) {
                final float sec = f * dt;
                final float target = sec <= hold ? 1f : 0f;
                GlassMorphMath.pressStep(press, 0, target, dt);
                peak = Math.max(peak, press[0]);
                if (target == 0f && GlassMorphMath.atRest(press[0], press[1], 0f)) {
                    press[0] = 0f;
                    press[1] = 0f;
                    settled = true;
                    break;
                }
            }
            assertTrue("press peak too weak for hold=" + hold + ": " + peak,
                    peak * GlassMorphMath.PRESS_SCALE_DELTA >= 0.025f);
            assertTrue("press peak overshot harshly for hold=" + hold + ": " + peak, peak <= 1.02f);
            assertTrue("press did not settle for hold=" + hold, settled);
        }

        // Same-vsync tap latched via PRESS_MIN_TAP_LEVEL must still swell noticeably and settle back to 0.
        final float[] latched = {0f, 0f};
        float latchedTarget = 1f;
        boolean pendingRelease = true;
        float latchedPeak = 0f;
        boolean latchedSettled = false;
        for (int f = 1; f <= 300; f++) {
            GlassMorphMath.pressStep(latched, 0, latchedTarget, dt);
            latchedPeak = Math.max(latchedPeak, latched[0]);
            if (pendingRelease && latched[0] >= GlassMorphMath.PRESS_MIN_TAP_LEVEL) {
                pendingRelease = false;
                latchedTarget = 0f;
            } else if (!pendingRelease && GlassMorphMath.atRest(latched[0], latched[1], 0f)) {
                latchedSettled = true;
                break;
            }
        }
        assertTrue("same-vsync latched tap must reach PRESS_MIN_TAP_LEVEL: " + latchedPeak,
                latchedPeak >= GlassMorphMath.PRESS_MIN_TAP_LEVEL);
        assertTrue("same-vsync latched tap must settle back to 0", latchedSettled);

        // NaN target sanitizes cleanly to 0 without tainting the spring.
        final float[] nanPress = {0.5f, 0.2f};
        GlassMorphMath.pressStep(nanPress, 0, Float.NaN, dt);
        assertTrue("NaN press target must remain finite", Float.isFinite(nanPress[0]) && Float.isFinite(nanPress[1]));

        // Stepping cluster master fan spring across reversals leaves anchor press state untouched and rising.
        final float[] anchorPress = {0f, 0f};
        final float[] fan = {0f, 0f};
        final float fanK = GlassMorphMath.fanStiffness(LiquidGlassPreset.IOS_EXACT.stiffness);
        final float fanZ = GlassMorphMath.fanDamping(LiquidGlassPreset.IOS_EXACT.damping);
        for (int f = 0; f < 10; f++) {
            GlassMorphMath.pressStep(anchorPress, 0, 1f, dt);
            GlassMorphMath.springStep(fan, 0, (f % 3 == 0) ? 0f : 1f, fanK, fanZ, dt * 0.25f);
        }
        assertTrue("anchor press must remain lifted across fanCluster reversals: " + anchorPress[0], anchorPress[0] > 0.5f);
    }

    @Test
    public void fanClusterCloseNeverReboundsAndKicksCoalesceAtEntry() {
        assertTrue(!GlassMorphMath.shouldKickFanCoalesce(true, false, 1f, Float.NaN, 0.04f));
        assertTrue(!GlassMorphMath.shouldKickFanCoalesce(true, false, 1f, 0.08f, Float.NaN));
        assertTrue(!GlassMorphMath.shouldKickFanCoalesce(true, false, Float.NaN, 0.08f, 0.04f));
        assertTrue(!GlassMorphMath.shouldKickFanCoalesce(false, false, 1f, 0.08f, 0.04f));
        assertTrue(!GlassMorphMath.shouldKickFanCoalesce(true, true, 1f, 0.08f, 0.04f));
        // Micro-open below FAN_COALESCE_MIN_PEAK_T (0.25) must stay silent on close.
        assertTrue(!GlassMorphMath.shouldKickFanCoalesce(true, false, 0.20f, 0.08f, 0.04f));
        assertTrue(GlassMorphMath.shouldKickFanCoalesce(true, false, 0.25f, 0.07f, 0.058f));

        final float btn = 44f, half = btn * 0.5f, density = 3f;
        final float[] restX = {-54f, -108f, -162f};
        final float[] anchor = {-half, -half, half, half};
        final float[] seed = new float[2];
        final float rk = GlassMorphMath.stiffness(GlassMorphMath.RECOIL_RESPONSE);
        final float rz = GlassMorphMath.dampingRatio(GlassMorphMath.RECOIL_BOUNCE);
        final float[] scales = {1f, 0.25f};
        for (LiquidGlassPreset preset : LiquidGlassPreset.ALL) {
            final float fanK = GlassMorphMath.fanCloseStiffness(preset.stiffness);
            final float fanZ = GlassMorphMath.fanCloseDamping(preset.damping);
            final float sw = btn * preset.matchScale;
            GlassMorphMath.emergeSeedAnchor(anchor, new float[] {-54f - half, -half, -54f + half, half},
                    sw * 0.5f, GlassMorphMath.SEED_INSET_FACTOR, seed);
            for (float timeScale : scales) {
                final float dt = (1f / 120f) * timeScale;
                final float[] master = {1f, 0f};
                final float[] anchorRecoil = {0f, 0f};
                final float peakT = 1f;
                boolean kicked = false;
                int kickCount = 0, kickFrame = -1, submergedFrame = -1;
                float prevClamped = 1f, recoilAtMergeExit = 0f;
                for (int f = 1; f <= 1200; f++) {
                    final float prevT = master[0];
                    GlassMorphMath.springStep(master, 0, 0f, fanK, fanZ, dt);
                    if (master[0] <= 0f) {
                        master[0] = 0f;
                        master[1] = 0f;
                    }
                    assertTrue(preset.name + " rebounded upward on close at frame " + f, master[0] <= prevClamped + 1e-6f);
                    prevClamped = master[0];
                    if (GlassMorphMath.shouldKickFanCoalesce(true, kicked, peakT, prevT, master[0])) {
                        kicked = true;
                        kickCount++;
                        kickFrame = f;
                        anchorRecoil[1] = Math.min(2.2f, anchorRecoil[1] + GlassMorphMath.RECOIL_COALESCE_KICK);
                    }
                    GlassMorphMath.springStep(anchorRecoil, 0, 0f, rk, rz, dt);
                    final float ah = half * (1f + anchorRecoil[0]);
                    final float[] liveAnchor = {-ah, -ah, ah, ah};
                    boolean allSubmerged = true;
                    for (int i = 0; i < 3; i++) {
                        final float pi = GlassMorphMath.fanProgress(master[0], GlassMorphMath.fanThreshold(i, 3));
                        final float cx = GlassMorphMath.lerp(seed[0], restX[i], pi);
                        final float rad = 0.5f * GlassMorphMath.lerp(sw, btn, pi);
                        final float marginPx = GlassMorphMath.containmentMargin(
                                new float[] {cx - rad, -rad, cx + rad, rad}, liveAnchor) * density;
                        final float absorbK = GlassMorphMath.mergeK(preset.smoothness * density, pi);
                        if (!GlassMorphMath.canFinishAbsorb(pi, 0f, marginPx, absorbK, 0.01f)) {
                            allSubmerged = false;
                            break;
                        }
                    }
                    if (allSubmerged) {
                        submergedFrame = f;
                        recoilAtMergeExit = anchorRecoil[0];
                        break;
                    }
                }
                assertEquals(preset.name + " must kick coalesce exactly once", 1, kickCount);
                assertTrue(preset.name + " did not reach submerged finish", submergedFrame > 0);
                assertTrue(preset.name + " kick must align near immersion (" + kickFrame + " vs " + submergedFrame + ")",
                        kickFrame > 0 && kickFrame <= submergedFrame);
                assertTrue(preset.name + " anchor must carry positive radial inhale at [merge]->[idle] hand-over: "
                        + recoilAtMergeExit, recoilAtMergeExit >= 0.025f && recoilAtMergeExit <= 0.045f);

                // Anchor finishes exhaling strictly in [idle] and settles cleanly to 0 (no vsync loop).
                boolean recoilSettled = false;
                for (int f = 1; f <= 800; f++) {
                    GlassMorphMath.springStep(anchorRecoil, 0, 0f, rk, rz, dt);
                    if (GlassMorphMath.atRest(anchorRecoil[0], anchorRecoil[1], 0f)) {
                        anchorRecoil[0] = 0f;
                        anchorRecoil[1] = 0f;
                        recoilSettled = true;
                        break;
                    }
                }
                assertTrue(preset.name + " anchor inhale recoil must settle cleanly in [idle]", recoilSettled);
            }
        }

        // Shallow open->close (< FAN_COALESCE_MIN_PEAK_T) stays silent; deep re-open re-arms one kick on next close.
        boolean kicked = false;
        assertTrue(!GlassMorphMath.shouldKickFanCoalesce(true, kicked, 0.18f, 0.08f, 0.04f));
        assertTrue(GlassMorphMath.shouldKickFanCoalesce(true, kicked, 0.45f, 0.08f, 0.04f));
        kicked = true;
        assertTrue(!GlassMorphMath.shouldKickFanCoalesce(true, kicked, 0.45f, 0.07f, 0.04f));
        kicked = false; // re-armed only once fanState[0] >= FAN_COALESCE_MIN_PEAK_T on open
        assertTrue(GlassMorphMath.shouldKickFanCoalesce(true, kicked, 0.30f, 0.07f, 0.04f));

        // Large negative velocity crossing 0 stays clamped at 0 with zero rebound.
        final float[] fastClose = {0.02f, -10f};
        GlassMorphMath.springStep(fastClose, 0, 0f,
                GlassMorphMath.fanCloseStiffness(LiquidGlassPreset.IOS_EXACT.stiffness),
                GlassMorphMath.fanCloseDamping(LiquidGlassPreset.IOS_EXACT.damping), 1f / 60f);
        if (fastClose[0] <= 0f) {
            fastClose[0] = 0f;
            fastClose[1] = 0f;
        }
        assertEquals(0f, fastClose[0], 1e-6f);
        assertEquals(0f, fastClose[1], 1e-6f);
    }

    @Test
    public void fanClusterOpenLandingRecoilWavesInOrderAndSettlesToZero() {
        assertTrue(!GlassMorphMath.shouldKickFanLand(true, false, Float.NaN, 0.95f));
        assertTrue(!GlassMorphMath.shouldKickFanLand(true, false, 0.85f, Float.NaN));
        assertTrue(!GlassMorphMath.shouldKickFanLand(false, false, 0.85f, 0.95f));
        assertTrue(!GlassMorphMath.shouldKickFanLand(true, true, 0.85f, 0.95f));
        assertTrue(GlassMorphMath.shouldKickFanLand(true, false, 0.88f, 0.90f));

        final float dt = 1f / 120f;
        final float rk = GlassMorphMath.stiffness(GlassMorphMath.RECOIL_RESPONSE);
        final float rz = GlassMorphMath.dampingRatio(GlassMorphMath.RECOIL_BOUNCE);
        for (LiquidGlassPreset preset : LiquidGlassPreset.ALL) {
            final float fanK = GlassMorphMath.fanStiffness(preset.stiffness);
            final float fanZ = GlassMorphMath.fanDamping(preset.damping);
            final float[] master = {0f, 0f};
            final float[][] recoils = new float[3][2];
            final boolean[] landed = new boolean[3];
            final int[] landCount = new int[3];
            final int[] landFrame = {-1, -1, -1};
            final float[] peaks = new float[3];
            for (int f = 1; f <= 400; f++) {
                final float prevT = master[0];
                GlassMorphMath.springStep(master, 0, 1f, fanK, fanZ, dt);
                final float t = GlassMorphMath.clamp01(master[0]);
                for (int i = 0; i < 3; i++) {
                    final float th = GlassMorphMath.fanThreshold(i, 3);
                    final float prevPi = GlassMorphMath.fanProgress(prevT, th);
                    final float curPi = GlassMorphMath.fanProgress(t, th);
                    if (GlassMorphMath.shouldKickFanLand(true, landed[i], prevPi, curPi)) {
                        landed[i] = true;
                        landCount[i]++;
                        landFrame[i] = f;
                        recoils[i][1] = Math.min(2.2f, recoils[i][1] + GlassMorphMath.RECOIL_LAND_KICK);
                    }
                    GlassMorphMath.springStep(recoils[i], 0, 0f, rk, rz, dt);
                    peaks[i] = Math.max(peaks[i], recoils[i][0]);
                }
            }
            for (int i = 0; i < 3; i++) {
                assertEquals(preset.name + " drop " + i + " must fire landing recoil once", 1, landCount[i]);
                assertTrue(preset.name + " drop " + i + " landing peak out of +2.5%..+3.5%: " + peaks[i],
                        peaks[i] >= 0.025f && peaks[i] <= 0.036f);
                assertTrue(preset.name + " drop " + i + " landing recoil must settle cleanly to 0",
                        GlassMorphMath.atRest(recoils[i][0], recoils[i][1], 0f));
            }
            assertTrue(preset.name + " landing wave must fire strictly in order search -> down -> lock: "
                    + java.util.Arrays.toString(landFrame),
                    landFrame[0] > 0 && landFrame[0] < landFrame[1] && landFrame[1] < landFrame[2]);
        }
    }
}
