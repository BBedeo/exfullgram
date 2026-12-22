package app.exteraless.appearance.morph;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Unit invariants for {@link HeaderGlassMorphLogic}: tactile press ramp/latch/unscaled dt, circular vs wide pill scale,
 * Action Mode single master-spring fan open/close pacing, mid-close reversal, absent-anchor materialize, dynamic
 * ghost-slot absorb & revival, >6 tablet overflow suppression, pre-clamp durationScale, and zero-spin rest cleanup.
 */
public class HeaderGlassMorphLogicTest {

    @Test
    public void pressStateLiftsQuickTapSettlesCleanlyAndRespectsWidePillCap() {
        assertEquals(1f, HeaderGlassMorphLogic.scaleForPill(Float.NaN, 100f, 100f, 0.032f), 1e-6f);
        assertEquals(1f, HeaderGlassMorphLogic.scaleForPill(1f, 0f, 100f, 0.032f), 1e-6f);
        assertEquals(1f, HeaderGlassMorphLogic.scaleForPill(1f, 100f, -5f, 0.032f), 1e-6f);

        // Circular 46dp button gets full +8% PRESS_SCALE_DELTA; 346dp search bar stays <= +1.5%.
        assertEquals(1f + GlassMorphMath.PRESS_SCALE_DELTA,
                HeaderGlassMorphLogic.scaleForPill(1f, 138f, 138f, HeaderGlassMorphLogic.WIDE_PILL_MAX_DELTA), 1e-5f);
        final float searchScale = HeaderGlassMorphLogic.scaleForPill(
                1f, 1038f, 120f, HeaderGlassMorphLogic.SEARCH_FIELD_MAX_DELTA);
        assertTrue("wide search scale overflowed cap: " + searchScale, searchScale > 1.005f && searchScale <= 1.0151f);
        assertEquals(0.85f, HeaderGlassMorphLogic.elasticPressProgress(1f), 1e-6f);
        assertEquals(0f, HeaderGlassMorphLogic.elasticPressProgress(Float.NaN), 1e-6f);

        // Quick same-vsync tap latches until PRESS_MIN_TAP_LEVEL, then releases and settles to exact 0.
        final HeaderGlassMorphLogic.PressState ps = new HeaderGlassMorphLogic.PressState(HeaderGlassMorphLogic.TOTAL_PRESS_SLOTS);
        ps.setPressed(HeaderGlassMorphLogic.SLOT_MENU, true);
        ps.setPressed(HeaderGlassMorphLogic.SLOT_MENU, false);
        float peak = 0f;
        boolean settled = false;
        final float dt = 1f / 120f;
        for (int f = 1; f <= 300; f++) {
            final boolean alive = ps.step(dt);
            peak = Math.max(peak, ps.level(HeaderGlassMorphLogic.SLOT_MENU));
            if (!alive) {
                settled = true;
                break;
            }
        }
        assertTrue("quick tap must reach PRESS_MIN_TAP_LEVEL: " + peak, peak >= GlassMorphMath.PRESS_MIN_TAP_LEVEL);
        assertTrue("quick tap must settle cleanly without vsync spin", settled);
        assertEquals(0f, ps.level(HeaderGlassMorphLogic.SLOT_MENU), 1e-6f);

        // releaseImmediate (pass-through dispatchTouchEvent == false) does not hold latch.
        ps.setPressed(HeaderGlassMorphLogic.SLOT_BACK, true);
        ps.step(dt);
        ps.releaseImmediate(HeaderGlassMorphLogic.SLOT_BACK);
        float immediatePeak = ps.level(HeaderGlassMorphLogic.SLOT_BACK);
        for (int f = 1; f <= 200; f++) {
            ps.step(dt);
            immediatePeak = Math.max(immediatePeak, ps.level(HeaderGlassMorphLogic.SLOT_BACK));
        }
        assertTrue("immediate release should stay tiny: " + immediatePeak, immediatePeak < GlassMorphMath.PRESS_MIN_TAP_LEVEL);
        assertFalse("press state must be completely idle after release", ps.isAnimating());
    }

    @Test
    public void normalizeMorphDtDividesBeforeClamping() {
        // 1/60s at 0.25x duration scale -> 1/15s -> clamped to 1/30s (NOT 1/30s / 0.25 = 4/30s!)
        final float dtSlow = HeaderGlassMorphLogic.normalizeMorphDt(1f / 60f, 0.25f);
        assertEquals(HeaderGlassMorphLogic.MAX_STEP_DT, dtSlow, 1e-6f);
        final float dtFast = HeaderGlassMorphLogic.normalizeMorphDt(1f / 120f, 1f);
        assertEquals(1f / 120f, dtFast, 1e-6f);
        assertEquals(0f, HeaderGlassMorphLogic.normalizeMorphDt(Float.NaN, 1f), 1e-6f);
        assertEquals(HeaderGlassMorphLogic.MAX_STEP_DT, HeaderGlassMorphLogic.normalizeMorphDt(0.1f, 0f), 1e-6f);
    }

    @Test
    public void actionModeFanOpenCloseSymmetryZeroReboundAndCoalesceTiming() {
        final float density = 3f;
        final float half = 22f * density;
        final float cy = 28f * density;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final Object[] keys = {"pin", "mute", "archive", "delete", "other"};
        // Physical X coordinates left -> right (rightmost "other" becomes fanOrder 0 anchor)
        final float[] restCx = {120f * density, 174f * density, 228f * density, 282f * density, 336f * density};
        final float[] restCy = {cy, cy, cy, cy, cy};
        final float[] restHalf = {half, half, half, half, half};

        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res = new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

        // Request open from closed -> arms pendingFanOpen until first post-layout sync
        assertTrue(eng.requestOpen(true, true, true, 336f * density - half, cy - half, 336f * density + half, cy + half));
        assertTrue(eng.pendingFanOpen);

        // First post-layout sync resolves pendingFanOpen & assigns physical right-to-left fanOrder
        eng.syncRightItems(keys, restCx, restCy, restHalf, keys.length, false, LiquidGlassPreset.IOS_EXACT.matchScale);
        assertFalse(eng.pendingFanOpen);
        assertEquals(0, eng.slots[eng.findSlot("other")].fanOrder);
        assertEquals(4, eng.slots[eng.findSlot("pin")].fanOrder);

        final float dt = 1f / 120f;
        float open08 = -1f, open96 = -1f, openEnd = -1f;
        boolean sawMergeOpen = false;
        for (int f = 1; f <= 300; f++) {
            final float sec = f * dt;
            eng.step(dt, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            if (eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER)) {
                sawMergeOpen = true;
            }
            if (open08 < 0f && eng.factor() >= 0.08f) {
                open08 = sec;
            }
            if (open96 < 0f && eng.factor() >= 0.96f) {
                open96 = sec;
            }
            if (res.reachedOpen) {
                openEnd = sec;
                break;
            }
        }
        assertTrue("Action Mode open must engage Level B merge", sawMergeOpen);
        assertTrue("Action Mode open did not settle: " + openEnd, openEnd > 0f && openEnd < 1.0f);

        // Close outside-in: verify zero rebound, comparable visible flight, crisp tail, and single coalesce kick
        assertTrue(eng.requestClose(true));
        float prevT = 1f;
        float close08 = -1f, closeEnd = -1f, kickSec = -1f;
        int coalesceKicks = 0;
        for (int f = 1; f <= 300; f++) {
            final float sec = f * dt;
            eng.step(dt, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            assertTrue("Action Mode close rebounded upward", eng.factor() <= prevT + 1e-6f);
            prevT = eng.factor();
            if (res.kickNormalMenuCoalesce) {
                coalesceKicks++;
                kickSec = sec;
            }
            if (close08 < 0f && eng.factor() <= 0.08f) {
                close08 = sec;
            }
            if (res.reachedClose) {
                closeEnd = sec;
                break;
            }
        }
        final float openVisible = open96 - open08;
        final float ratio = close08 / openVisible;
        assertEquals("must fire coalesce recoil onto normal menu exactly once", 1, coalesceKicks);
        assertTrue("open/close ratio out of [0.75, 1.25]: " + ratio, ratio >= 0.75f && ratio <= 1.25f);
        assertTrue("close invisible tail too long: " + (closeEnd - close08), (closeEnd - close08) <= 0.10f);
        assertTrue("coalesce kick must align just before close exit", kickSec > 0f && kickSec <= closeEnd);
        assertFalse("engine must be completely idle after close", eng.isAnimating());
    }

    @Test
    public void midCloseReversalPreservesVelocityWithoutArmingPendingOpen() {
        final float density = 3f, half = 22f * density, cy = 28f * density;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final Object[] keys = {"copy", "forward", "delete", "other"};
        final float[] restCx = {174f * density, 228f * density, 282f * density, 336f * density};
        final float[] restCy = {cy, cy, cy, cy};
        final float[] restHalf = {half, half, half, half};

        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res = new HeaderGlassMorphLogic.ActionModeEngine.StepResult();
        eng.requestOpen(false, true, true, 314f * density, cy - half, 358f * density, cy + half);
        eng.syncRightItems(keys, restCx, restCy, restHalf, keys.length, false, LiquidGlassPreset.IOS_EXACT.matchScale);
        assertEquals(1f, eng.factor(), 1e-6f);

        // Close halfway (~200ms), then reverse back to open
        eng.requestClose(true);
        final float dt = 1f / 120f;
        for (int f = 0; f < 24; f++) {
            eng.step(dt, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
        }
        final float midT = eng.fanState[0];
        final float midV = eng.fanState[1];
        assertTrue("expected mid-close t in (0.15, 0.85): " + midT, midT > 0.15f && midT < 0.85f);
        assertTrue("expected negative velocity mid-close: " + midV, midV < -0.5f);

        assertFalse("mid-close reversal must NOT arm pendingFanOpen",
                eng.requestOpen(true, true, true, 314f * density, cy - half, 358f * density, cy + half));
        assertFalse(eng.pendingFanOpen);
        assertEquals(midT, eng.fanState[0], 1e-6f);
        assertEquals(midV, eng.fanState[1], 1e-6f);

        boolean reachedOpen = false;
        for (int f = 0; f < 300; f++) {
            eng.step(dt, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            if (res.reachedOpen) {
                reachedOpen = true;
                break;
            }
        }
        assertTrue("mid-close reversal must smoothly reach open", reachedOpen);
        assertEquals(1f, eng.factor(), 1e-6f);
    }

    @Test
    public void absentRightAnchorMaterializesInPlaceAndSkipsMenuCoalesce() {
        final float density = 3f, half = 22f * density, cy = 28f * density;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final Object[] keys = {"pin", "delete"};
        final float[] restCx = {282f * density, 336f * density};
        final float[] restCy = {cy, cy};
        final float[] restHalf = {half, half};

        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res = new HeaderGlassMorphLogic.ActionModeEngine.StepResult();
        // Empty normal menu rect (e.g. navigationDrawer on + no downloads/passcode)
        eng.requestOpen(true, true, false, 0f, 0f, 0f, 0f);
        eng.syncRightItems(keys, restCx, restCy, restHalf, 2, false, LiquidGlassPreset.IOS_EXACT.matchScale);
        eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);

        final HeaderGlassMorphLogic.AmSlot anchor = eng.slots[eng.findSlot("delete")];
        assertEquals("absent-anchor must materialize in place, never at (0,0)", 336f * density, anchor.cx[0], 1f);

        // Finish open then close: coalesce onto non-existent normal menu pill must stay false
        for (int f = 0; f < 250 && !res.reachedOpen; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
        }
        eng.requestClose(true);
        boolean menuKicked = false;
        for (int f = 0; f < 250 && !res.reachedClose; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            menuKicked |= res.kickNormalMenuCoalesce;
        }
        assertFalse("must not kick coalesce recoil onto absent normal menu pill", menuKicked);
    }

    @Test
    public void dynamicGhostSlotAbsorbRevivalAndRightmostFallback() {
        final float density = 3f, half = 22f * density, cy = 28f * density;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final Object[] initKeys = {"reply", "edit", "copy", "delete", "other"};
        final float[] initCx = {120f * density, 174f * density, 228f * density, 282f * density, 336f * density};
        final float[] initCy = {cy, cy, cy, cy, cy};
        final float[] initHalf = {half, half, half, half, half};

        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res = new HeaderGlassMorphLogic.ActionModeEngine.StepResult();
        eng.requestOpen(false, true, true, 314f * density, cy - half, 358f * density, cy + half);
        eng.syncRightItems(initKeys, initCx, initCy, initHalf, initKeys.length, false, LiquidGlassPreset.IOS_EXACT.matchScale);

        // Hide "reply" and rightmost "other" (simulating 1->2 selection + onlyTranslate)
        final Object[] shrunkKeys = {"edit", "copy", "delete"};
        final float[] shrunkCx = {228f * density, 282f * density, 336f * density};
        final float[] shrunkCy = {cy, cy, cy};
        final float[] shrunkHalf = {half, half, half};
        eng.syncRightItems(shrunkKeys, shrunkCx, shrunkCy, shrunkHalf, shrunkKeys.length, true, LiquidGlassPreset.IOS_EXACT.matchScale);

        final int replyIdx = eng.findSlot("reply");
        final int otherIdx = eng.findSlot("other");
        assertTrue("hidden reply must become absorbing ghost", replyIdx >= 0 && eng.slots[replyIdx].ghost);
        assertTrue("hidden rightmost other must become absorbing ghost with left fallback anchor",
                otherIdx >= 0 && eng.slots[otherIdx].ghost && eng.slots[otherIdx].ghostAnchorKey != null);

        // Step 12 frames (~100ms), then revive "reply" mid-absorb!
        for (int f = 0; f < 12; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
        }
        assertTrue("reply ghost should still be mid-absorb", eng.findSlot("reply") >= 0);
        final float midP = eng.slots[eng.findSlot("reply")].p[0];
        final Object[] revivedKeys = {"reply", "edit", "copy", "delete"};
        final float[] revivedCx = {174f * density, 228f * density, 282f * density, 336f * density};
        final float[] revivedCy = {cy, cy, cy, cy};
        final float[] revivedHalf = {half, half, half, half};
        eng.syncRightItems(revivedKeys, revivedCx, revivedCy, revivedHalf, revivedKeys.length, true, LiquidGlassPreset.IOS_EXACT.matchScale);

        final HeaderGlassMorphLogic.AmSlot revived = eng.slots[eng.findSlot("reply")];
        assertFalse("revived slot must no longer be ghost", revived.ghost);
        assertEquals("revival must continue smoothly from mid-absorb presence", midP, revived.p[0], 1e-4f);

        // Step until all dynamic swaps & recoils settle cleanly
        for (int f = 0; f < 400; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            if (!res.alive) {
                break;
            }
        }
        assertFalse("all ghosts and recoils must settle to zero-spin idle", eng.isAnimating());
        assertEquals(-1, eng.findSlot("other"));
        assertEquals(1f, eng.slots[eng.findSlot("reply")].p[0], 1e-3f);
    }

    @Test
    public void overSixTabletItemsCapMergeAtSixAndSuppressOverlappingOverflow() {
        final float density = 3f, half = 22f * density, cy = 28f * density;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final int n = 8;
        final Object[] keys = new Object[n];
        final float[] restCx = new float[n];
        final float[] restCy = new float[n];
        final float[] restHalf = new float[n];
        for (int i = 0; i < n; i++) {
            keys[i] = "btn" + i;
            restCx[i] = (100f + i * 54f) * density;
            restCy[i] = cy;
            restHalf[i] = half;
        }
        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res = new HeaderGlassMorphLogic.ActionModeEngine.StepResult();
        eng.requestOpen(true, true, true, restCx[n - 1] - half, cy - half, restCx[n - 1] + half, cy + half);
        eng.syncRightItems(keys, restCx, restCy, restHalf, n, false, LiquidGlassPreset.IOS_EXACT.matchScale);

        // Early in fan open (t ~ 0.15): overflow items overlap anchor -> must be suppressed from standalone draw
        for (int f = 0; f < 8; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
        }
        assertTrue(eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER));
        assertTrue("packed merge count must never exceed MERGE_MAX=6",
                eng.packRightCount <= HeaderGlassMorphLogic.MERGE_MAX);
        final HeaderGlassMorphLogic.AmSlot farOverflow = eng.slots[eng.findSlot(keys[0])];
        assertFalse("far overflow slot is outside 6-shape pack", farOverflow.packedInMerge);
        assertTrue("overlapping overflow slot must suppress standalone pill to prevent Venn overdraw",
                eng.shouldSuppressOverflowSlot(farOverflow));
    }

    @Test
    public void recoilBankZeroesAtRestWithNoVsyncSpin() {
        final HeaderGlassMorphLogic.RecoilBank bank = new HeaderGlassMorphLogic.RecoilBank(HeaderGlassMorphLogic.NORMAL_SLOTS);
        bank.kick(HeaderGlassMorphLogic.SLOT_MENU, HeaderGlassMorphLogic.MENU_WIDTH_RECOIL_KICK);
        assertTrue(bank.isAnimating());
        float peak = 0f;
        boolean settled = false;
        for (int f = 0; f < 300; f++) {
            final boolean alive = bank.step(1f / 120f);
            peak = Math.max(peak, bank.offset(HeaderGlassMorphLogic.SLOT_MENU));
            if (!alive) {
                settled = true;
                break;
            }
        }
        assertTrue("menu width recoil peak should be gentle (+2..3.5%): " + peak, peak >= 0.018f && peak <= 0.036f);
        assertTrue("recoil bank must settle to exact 0", settled);
        assertEquals(0f, bank.offset(HeaderGlassMorphLogic.SLOT_MENU), 1e-6f);
    }

    @Test
    public void midCloseReversalPreservesSavedNormalMenuAnchorEvenIfMenuRectIsEmpty() {
        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();
        final Object a = new Object();
        final Object b = new Object();

        eng.requestOpen(true, true, true, 900f, 30f, 1020f, 168f);
        eng.syncRightItems(new Object[]{a, b}, new float[]{951f, 789f}, new float[]{99f, 99f},
                new float[]{69f, 69f}, 2, false, LiquidGlassPreset.IOS_EXACT.matchScale);
        for (int f = 0; f < 30; f++) {
            eng.step(1f / 120f, 45f, LiquidGlassPreset.IOS_EXACT, res);
        }
        eng.requestClose(true);
        for (int f = 0; f < 10; f++) {
            eng.step(1f / 120f, 45f, LiquidGlassPreset.IOS_EXACT, res);
        }
        assertTrue(eng.fanActive && eng.fanState[0] > 0f);
        // Simulate reversal while normal menu pill was faded out (hasNormalMenu = false, empty rect)
        eng.requestOpen(true, true, false, 0f, 0f, 0f, 0f);
        assertTrue("mid-close reversal must keep saved hasNormalMenuAnchor", eng.hasNormalMenuAnchor);
        assertEquals(900f, eng.normalMenuAnchorRect[0], 1e-4f);
        assertEquals(1020f, eng.normalMenuAnchorRect[2], 1e-4f);
        assertFalse("mid-close reversal must not arm pendingFanOpen", eng.pendingFanOpen);
    }

    @Test
    public void instantSnapOpenSnapsInitialItemsToRestWithValidRectsAndZeroVsyncSpin() {
        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final Object a = new Object();
        final Object b = new Object();

        eng.requestOpen(false, true, true, 900f, 30f, 1020f, 168f);
        assertTrue(eng.needsSnapSync);
        assertFalse(eng.pendingFanOpen);
        assertFalse(eng.fanActive);

        // First post-layout sync after showActionMode(false) must snap directly to rest, not seed at p=0 / {0,0,0,0}
        eng.syncRightItems(new Object[]{a, b}, new float[]{951f, 789f}, new float[]{99f, 99f},
                new float[]{69f, 69f}, 2, true, LiquidGlassPreset.IOS_EXACT.matchScale);
        assertFalse(eng.needsSnapSync);
        assertFalse("snapped open slots must not stay animating", eng.isAnimating());
        final HeaderGlassMorphLogic.AmSlot sa = eng.slots[eng.findSlot(a)];
        final HeaderGlassMorphLogic.AmSlot sb = eng.slots[eng.findSlot(b)];
        assertEquals(951f, sa.cx[0], 1e-3f);
        assertEquals(789f, sb.cx[0], 1e-3f);
        assertEquals(1f, sa.drawAlpha, 1e-4f);
        assertEquals(1f, sb.drawAlpha, 1e-4f);
        assertTrue("rest rect must be non-empty", sa.rect[2] > sa.rect[0] && sb.rect[2] > sb.rect[0]);
    }

    @Test
    public void zeroRightItemsClearsPendingFanOpenAndSettlesWithoutSpin() {
        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

        eng.requestOpen(true, true, false, 0f, 0f, 0f, 0f);
        assertTrue(eng.pendingFanOpen);
        eng.syncRightItems(new Object[0], new float[0], new float[0], new float[0],
                0, false, LiquidGlassPreset.IOS_EXACT.matchScale);
        assertFalse("0-item Action Mode must clear pendingFanOpen", eng.pendingFanOpen);

        boolean reachedOpen = false;
        for (int f = 0; f < 300; f++) {
            eng.step(1f / 120f, 45f, LiquidGlassPreset.IOS_EXACT, res);
            if (res.reachedOpen) {
                reachedOpen = true;
                break;
            }
        }
        assertTrue("0-item Action Mode must reach open cleanly", reachedOpen);
        assertFalse("0-item Action Mode must settle with 0 vsync spin", eng.isAnimating());
    }

    @Test
    public void submergedFanSiblingsEmitZeroBridgeAndCrowdedIdleBarReleasesMerge() {
        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();
        final Object a = new Object();
        final Object b = new Object();
        final Object c = new Object();

        // 1. Crowded resting bar where pills overlap slightly (gap <= 0) must stay [idle], not lock [merge]
        eng.requestOpen(false, true, true, 900f, 30f, 1020f, 168f);
        eng.syncRightItems(new Object[]{a, b, c}, new float[]{951f, 830f, 709f}, new float[]{99f, 99f, 99f},
                new float[]{69f, 69f, 69f}, 3, true, LiquidGlassPreset.IOS_EXACT.matchScale);
        assertFalse("crowded resting bar must not lock Level B merge",
                eng.packRightCluster(60f, 3f, 11f, HeaderGlassMorphLogic.ROLE_HEADER));

        // 2. Early frames of fan open: two siblings completely inside anchor must emit zero pairK between themselves
        eng.snapClosed();
        eng.requestOpen(true, true, true, 882f, 30f, 1020f, 168f);
        eng.syncRightItems(new Object[]{a, b, c}, new float[]{951f, 789f, 627f}, new float[]{99f, 99f, 99f},
                new float[]{69f, 69f, 69f}, 3, false, LiquidGlassPreset.IOS_EXACT.matchScale);
        eng.step(1f / 120f, 60f, LiquidGlassPreset.IOS_EXACT, res);
        eng.packRightCluster(60f, 3f, 11f, HeaderGlassMorphLogic.ROLE_HEADER);
        assertTrue("submerged sibling pair inside anchor must not produce 20dp stub, got " + eng.packRightMaxK,
                eng.packRightMaxK < 3f);
    }

    @Test
    public void ghostSlotContinuesAbsorbingDuringActionModeClose() {
        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();
        final Object a = new Object();
        final Object b = new Object();
        final Object c = new Object();

        eng.requestOpen(false, true, true, 882f, 30f, 1020f, 168f);
        eng.syncRightItems(new Object[]{a, b, c}, new float[]{951f, 789f, 627f}, new float[]{99f, 99f, 99f},
                new float[]{69f, 69f, 69f}, 3, true, LiquidGlassPreset.IOS_EXACT.matchScale);
        // Hide c -> ghost spawns
        eng.syncRightItems(new Object[]{a, b}, new float[]{951f, 789f}, new float[]{99f, 99f},
                new float[]{69f, 69f}, 2, true, LiquidGlassPreset.IOS_EXACT.matchScale);
        final int ghostIdx = eng.findSlot(c);
        assertTrue(ghostIdx >= 0 && eng.slots[ghostIdx].ghost);
        assertTrue("newly spawned ghost must immediately engage merge on Frame 0 (zero blink)",
                eng.packRightCluster(45f, 3f, 11f, HeaderGlassMorphLogic.ROLE_HEADER));
        assertEquals(0f, eng.packRightMaxK, 1e-4f);
        final float startGhostCx = eng.slots[ghostIdx].cx[0];

        // Close Action Mode immediately while ghost is mid-absorb
        eng.requestClose(true);
        for (int f = 0; f < 10; f++) {
            eng.step(1f / 120f, 45f, LiquidGlassPreset.IOS_EXACT, res);
        }
        assertTrue("ghost must move toward anchor during fan close instead of freezing",
                !eng.slots[ghostIdx].active || eng.slots[ghostIdx].cx[0] > startGhostCx + 1f);
    }

    @Test
    public void absentAnchorNeverEngagesMergeAndSettlesEverySlotToFullAlpha() {
        final float density = 3f, half = 22f * density, cy = 28f * density;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final Object[] keys = {"reply", "forward", "delete", "other"};
        final float[] restCx = {174f * density, 228f * density, 282f * density, 336f * density};
        final float[] restCy = {cy, cy, cy, cy};
        final float[] restHalf = {half, half, half, half};

        // Normal header fade clears out well before absent-anchor pills reach full visibility.
        assertEquals(1f, HeaderGlassMorphLogic.normalHeaderFadeOut(0f), 1e-6f);
        assertEquals(0f, HeaderGlassMorphLogic.normalHeaderFadeOut(0.35f), 1e-6f);
        assertEquals(0f, HeaderGlassMorphLogic.normalHeaderFadeOut(1f), 1e-6f);

        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

        // Simulate ChatActivity where normal right slot is chat avatar (hasNormalMenu = false)
        eng.requestOpen(true, true, false, 0f, 0f, 0f, 0f);
        eng.syncRightItems(keys, restCx, restCy, restHalf, keys.length, false, LiquidGlassPreset.IOS_EXACT.matchScale);

        boolean reachedOpen = false;
        for (int f = 1; f <= 300; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            assertFalse("absent-anchor open must never engage Level B merge",
                    eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER));
            if (res.reachedOpen) {
                reachedOpen = true;
                break;
            }
        }
        assertTrue("absent-anchor open must settle cleanly", reachedOpen);
        assertFalse("engine must be completely idle after absent-anchor open", eng.isAnimating());
        for (int i = 0; i < keys.length; i++) {
            final HeaderGlassMorphLogic.AmSlot s = eng.slots[eng.findSlot(keys[i])];
            assertEquals("slot drawAlpha must settle strictly to 1.0", 1f, s.drawAlpha, 1e-5f);
            assertEquals("slot drawScale must settle strictly to 1.0", 1f, s.drawScale, 1e-5f);
            assertEquals("slot cx must stay at restCx", restCx[i], s.cx[0], 1e-3f);
        }
    }

    @Test
    public void opticalBevelMatchesLiquidGlassOpticsFormulaForHeaderPills() {
        final float density = 3f;
        final float pillSidePx = 46f * density; // 138px
        // LiquidGlassOptics.bevel(138, 3, 11): min(138 * 0.18, clamp(11*3, 12, 72)) = min(24.84, 33) = 24.84px (~8.28dp)
        final float bevel11 = HeaderGlassMorphLogic.opticalBevelPx(pillSidePx, density, 11f);
        assertEquals(pillSidePx * 0.18f, bevel11, 1e-4f);
        assertTrue("header pill bevel must stay ~8.3dp, never 15-24dp", bevel11 < 9f * density);
        // Smaller thickness setting (e.g. 6dp = 18px < 24.84px) wins over 0.18 * side
        final float bevel6 = HeaderGlassMorphLogic.opticalBevelPx(pillSidePx, density, 6f);
        assertEquals(6f * density, bevel6, 1e-4f);
        // NaN/non-positive guard
        assertTrue(HeaderGlassMorphLogic.opticalBevelPx(0f, density, 11f) >= 0f);
        assertTrue(HeaderGlassMorphLogic.opticalBevelPx(Float.NaN, density, 11f) >= 0f);
    }

    @Test
    public void overlaySnapOpenWithNeedsSnapSyncPreventsSwapsAndMergeOnClose() {
        final float density = 3f, half = 22f * density, cy = 28f * density;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final Object[] keys = {"reply", "forward", "delete", "other"};
        final float[] restCx = {174f * density, 228f * density, 282f * density, 336f * density};
        final float[] restCy = {cy, cy, cy, cy};
        final float[] restHalf = {half, half, half, half};

        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        eng.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
        eng.syncRightItems(keys, restCx, restCy, restHalf, keys.length, false, LiquidGlassPreset.IOS_EXACT.matchScale);

        // Simulate HeaderGlassMorphController.onOverlayClosed(): snapOpen() + needsSnapSync = true
        eng.snapOpen();
        eng.needsSnapSync = true;

        // Even with slight layout jitter (+3px) and allowDynamicSwaps=true, first post-overlay sync snaps silently to idle
        final float[] jitterCx = {174f * density + 3f, 228f * density + 3f, 282f * density + 3f, 336f * density + 3f};
        eng.syncRightItems(keys, jitterCx, restCy, restHalf, keys.length, true, LiquidGlassPreset.IOS_EXACT.matchScale);
        assertFalse("needsSnapSync must clear on first sync", eng.needsSnapSync);
        assertFalse("closing submenu overlay must never trigger animations", eng.isAnimating());
        assertFalse("closing submenu overlay must never trigger Level B merge",
                eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER));
        for (Object key : keys) {
            final HeaderGlassMorphLogic.AmSlot s = eng.slots[eng.findSlot(key)];
            assertEquals("every slot must remain strictly alpha=1 after overlay close", 1f, s.drawAlpha, 1e-5f);
        }
    }

    @Test
    public void oneToTwoSelectionSwapReplacesInPlaceAndDynamicEmergeNeverOverlapsNeighborIcon() {
        final float density = 3f, half = 22f * density, cy = 28f * density;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final float[] restCy = {cy, cy, cy, cy};
        final float[] restHalf = {half, half, half, half};

        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

        // Part A: 1 -> 2 selection in ChatActivity: "reply" GONE + "copy" VISIBLE at same slot left of "forward"
        final Object[] oneKeys = {"reply", "forward", "delete", "other"};
        final float[] fourCx = {174f * density, 228f * density, 282f * density, 336f * density};
        eng.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
        eng.syncRightItems(oneKeys, fourCx, restCy, restHalf, 4, false, LiquidGlassPreset.IOS_EXACT.matchScale);

        final Object[] twoKeys = {"copy", "forward", "delete", "other"};
        eng.syncRightItems(twoKeys, fourCx, restCy, restHalf, 4, true, LiquidGlassPreset.IOS_EXACT.matchScale);

        assertEquals("replaced reply slot must clear immediately (no colliding ghost over copy)", -1, eng.findSlot("reply"));
        final HeaderGlassMorphLogic.AmSlot copy = eng.slots[eng.findSlot("copy")];
        assertEquals("copy must materialize in place at restCx, never spawning inside forward",
                fourCx[0], copy.cx[0], 1e-3f);
        for (int f = 1; f <= 300; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            assertEquals("copy must stay at restCx throughout replacement", fourCx[0], copy.cx[0], 1e-3f);
            if (!res.alive) {
                break;
            }
        }
        assertEquals("copy must settle to full alpha", 1f, copy.drawAlpha, 1e-5f);
        assertFalse("replacement swap must settle cleanly", eng.isAnimating());

        // Part B: Genuine brand-new 5th item ("edit") emerging from nearest live neighbor ("copy")
        final Object[] fiveKeys = {"edit", "copy", "forward", "delete", "other"};
        final float[] fiveCx = {120f * density, 174f * density, 228f * density, 282f * density, 336f * density};
        final float[] fiveCy = {cy, cy, cy, cy, cy};
        final float[] fiveHalf = {half, half, half, half, half};
        eng.syncRightItems(fiveKeys, fiveCx, fiveCy, fiveHalf, 5, true, LiquidGlassPreset.IOS_EXACT.matchScale);

        final HeaderGlassMorphLogic.AmSlot edit = eng.slots[eng.findSlot("edit")];
        final HeaderGlassMorphLogic.AmSlot neighborCopy = eng.slots[eng.findSlot("copy")];
        final float diam = half * 2f;
        boolean sawOverlap = false;
        for (int f = 1; f <= 300; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            final float dist = (float) Math.hypot(edit.cx[0] - neighborCopy.cx[0], edit.cy[0] - neighborCopy.cy[0]);
            assertEquals("the icon follows its drop", GlassMorphMath.contentAlpha(edit.p[0], true, false), edit.drawAlpha, 1e-5f);
            if (dist < diam * 0.55f) {
                sawOverlap = true;
                assertTrue("the icon must be faint over the neighbour, got " + edit.drawAlpha, edit.drawAlpha <= 0.25f);
            }
            if (!res.alive) {
                break;
            }
        }
        assertTrue("test must exercise overlapping region during dynamic emerge", sawOverlap);
        assertEquals("emerging dynamic item must settle strictly to alpha=1", 1f, edit.drawAlpha, 1e-5f);
    }

    @Test
    public void displacedNeighborHasZeroFrameZeroTeleportAndGlidesSynchronouslyWithInsertedAndRemovedSlot() {
        final float density = 3f, half = 22f * density, cy = 28f * density;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;

        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

        // Settled 4-button bar: [selectBetween (174), forward (228), delete (282), other (336)]
        final Object[] beforeKeys = {"selectBetween", "forward", "delete", "other"};
        final float[] beforeCx = {174f * density, 228f * density, 282f * density, 336f * density};
        final float[] fourCy = {cy, cy, cy, cy};
        final float[] fourHalf = {half, half, half, half};
        eng.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
        eng.syncRightItems(beforeKeys, beforeCx, fourCy, fourHalf, 4, false, LiquidGlassPreset.IOS_EXACT.matchScale);

        // Insert "copy" at 174 (pushes "selectBetween" left to 120)
        final Object[] afterKeys = {"selectBetween", "copy", "forward", "delete", "other"};
        final float[] afterCx = {120f * density, 174f * density, 228f * density, 282f * density, 336f * density};
        final float[] fiveCy = {cy, cy, cy, cy, cy};
        final float[] fiveHalf = {half, half, half, half, half};
        assertTrue(eng.syncRightItems(afterKeys, afterCx, fiveCy, fiveHalf, 5, true, LiquidGlassPreset.IOS_EXACT.matchScale));
        eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);

        final HeaderGlassMorphLogic.AmSlot sel = eng.slots[eng.findSlot("selectBetween")];
        final HeaderGlassMorphLogic.AmSlot copy = eng.slots[eng.findSlot("copy")];
        final HeaderGlassMorphLogic.AmSlot fwd = eng.slots[eng.findSlot("forward")];
        // Frame 0: zero teleport! Visual X stays at exact pre-layout 174dp (compensating dx = +54dp)
        assertEquals("Frame 0 must hold displaced selectBetween at exact previous cx", 174f * density, sel.cx[0], 1e-3f);
        assertEquals("displaced surviving slot must never bloat > 1.0x", 1f, sel.drawScale, 1e-5f);

        for (int f = 1; f <= 300; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            assertEquals("selectBetween must never bloat > 1.0x during emerge", 1f, sel.drawScale, 1e-5f);
            assertEquals("selectBetween must glide in lockstep with copy emergence",
                    GlassMorphMath.lerp(174f * density, 120f * density, copy.p[0]), sel.cx[0], 0.3f);
            if (!res.alive) {
                break;
            }
        }
        assertEquals(120f * density, sel.cx[0], 1e-2f);
        assertFalse(eng.isAnimating());

        // Remove "copy" (4 -> 3): selectBetween glides smoothly back 120 -> 174 without colliding with copy ghost or kicking forward
        assertTrue(eng.syncRightItems(beforeKeys, beforeCx, fourCy, fourHalf, 4, true, LiquidGlassPreset.IOS_EXACT.matchScale));
        eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
        assertEquals("Frame 0 on remove must hold selectBetween at 120dp", 120f * density, sel.cx[0], 1e-3f);

        for (int f = 1; f <= 300; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            assertTrue("selectBetween must not overshoot by more than its spring, at " + sel.cx[0] / density,
                    sel.cx[0] <= (174f + 0.05f * 54f) * density);
            assertTrue("forward must only breathe, got " + fwd.recoil[0], fwd.recoil[0] < 0.06f);
            final int ghostIdx = eng.findSlot("copy");
            if (ghostIdx >= 0 && eng.slots[ghostIdx].ghost) {
                final float gap = GlassMorphMath.edgeGap(sel.rect, eng.slots[ghostIdx].rect);
                assertTrue("selectBetween must never collide/clump with absorbing copy ghost: gap=" + gap, gap > -1f);
            }
            if (!res.alive) {
                break;
            }
        }
        assertEquals(174f * density, sel.cx[0], 1e-2f);
        assertFalse(eng.isAnimating());
    }

    @Test
    public void sameFrameVisibilityChurnAndSimultaneousInsertNeverBloatOrClumpSelectBetween() {
        final float density = 3f, half23 = 23f * density, half22 = 22f * density, cy = 28f * density;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;

        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

        // Part A: Same-frame GONE -> VISIBLE leaves committed post-layout visible set unchanged -> strict zero-diff no-op
        final Object[] fiveKeys = {"selectBetween", "copy", "forward", "delete", "other"};
        final float[] fiveCx = {120f * density, 174f * density, 228f * density, 282f * density, 336f * density};
        final float[] fiveCy = {cy, cy, cy, cy, cy};
        final float[] fiveHalf = {half23, half23, half23, half23, half23};
        eng.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
        eng.syncRightItems(fiveKeys, fiveCx, fiveCy, fiveHalf, 5, false, LiquidGlassPreset.IOS_EXACT.matchScale);

        assertFalse("identical post-layout visible set must report topologyChanged=false",
                eng.syncRightItems(fiveKeys, fiveCx, fiveCy, fiveHalf, 5, true, LiquidGlassPreset.IOS_EXACT.matchScale));
        assertFalse("same-frame churn no-op must not start animations", eng.isAnimating());
        assertFalse("same-frame churn no-op must not engage merge",
                eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER));
        assertEquals(1f, eng.slots[eng.findSlot("selectBetween")].drawScale, 1e-5f);

        // Margin tightening (23dp -> 22dp) on settled surviving bar must never spike drawScale > 1.0x
        final float[] tightHalf = {half22, half22, half22, half22, half22};
        eng.syncRightItems(fiveKeys, fiveCx, fiveCy, tightHalf, 5, true, LiquidGlassPreset.IOS_EXACT.matchScale);
        eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
        assertEquals("tightened restHalf must never bloat settled selectBetween > 1.0x",
                1f, eng.slots[eng.findSlot("selectBetween")].drawScale, 1e-5f);

        // Part B: Simultaneous 1 -> 2 swap where "reply" (174) is replaced by "copy" (174) AND "selectBetween" (120) appears
        eng.snapClosed();
        final Object[] oneKeys = {"reply", "forward", "delete", "other"};
        final float[] fourCx = {174f * density, 228f * density, 282f * density, 336f * density};
        final float[] fourCy = {cy, cy, cy, cy};
        final float[] fourHalf = {half23, half23, half23, half23};
        eng.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
        eng.syncRightItems(oneKeys, fourCx, fourCy, fourHalf, 4, false, LiquidGlassPreset.IOS_EXACT.matchScale);

        eng.syncRightItems(fiveKeys, fiveCx, fiveCy, fiveHalf, 5, true, LiquidGlassPreset.IOS_EXACT.matchScale);
        eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);

        final HeaderGlassMorphLogic.AmSlot sel = eng.slots[eng.findSlot("selectBetween")];
        final HeaderGlassMorphLogic.AmSlot copy = eng.slots[eng.findSlot("copy")];
        final HeaderGlassMorphLogic.AmSlot fwd = eng.slots[eng.findSlot("forward")];
        final HeaderGlassMorphLogic.AmSlot del = eng.slots[eng.findSlot("delete")];
        final HeaderGlassMorphLogic.AmSlot other = eng.slots[eng.findSlot("other")];
        assertTrue("copy replaces reply with continuous full-glass pill", copy.inPlace && copy.replacedSwap);
        assertEquals("continuous replacedSwap copy must keep full restHalf from Frame 0",
                half23, copy.half[0], 1e-3f);
        assertTrue("selectBetween buds smoothly from continuous full-glass copy",
                sel.emergeFromSeed && "copy".equals(sel.emergeAnchorKey));
        boolean sawSelCopyMerge = false;
        for (int f = 1; f <= 300; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            if (eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER)) {
                sawSelCopyMerge = true;
                assertEquals("only [selectBetween, copy] should merge", 2, eng.packRightCount);
                assertFalse("stationary forward must stay isolated in [idle]", fwd.packedInMerge);
                assertFalse("stationary delete must stay isolated in [idle]", del.packedInMerge);
                assertFalse("stationary other must stay isolated in [idle]", other.packedInMerge);
            }
            assertEquals("the icon follows its drop", GlassMorphMath.contentAlpha(sel.p[0], true, false), sel.drawAlpha, 1e-5f);
            assertTrue("selectBetween must not overshoot by more than its spring", sel.drawScale <= 1.03f);
            assertTrue("copy drawScale must stay <= 1.0f", copy.drawScale <= 1.0001f);
            if (!res.alive) {
                break;
            }
        }
        assertTrue("selectBetween budding from continuous replacedSwap copy must engage local merge", sawSelCopyMerge);
        assertEquals(1f, sel.drawAlpha, 1e-5f);
        assertEquals(1f, copy.drawAlpha, 1e-5f);
    }

    @Test
    public void localDynamicSwapIsolatesStationaryButtonsFromMerge() {
        final float density = 3f, half = 22f * density, cy = 28f * density;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;

        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

        final Object[] beforeKeys = {"selectBetween", "forward", "delete", "other"};
        final float[] beforeCx = {174f * density, 228f * density, 282f * density, 336f * density};
        final float[] fourCy = {cy, cy, cy, cy};
        final float[] fourHalf = {half, half, half, half};
        eng.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
        eng.syncRightItems(beforeKeys, beforeCx, fourCy, fourHalf, 4, false, LiquidGlassPreset.IOS_EXACT.matchScale);

        // Insert "copy" at 174 (emerging from settled "forward" at 228)
        final Object[] afterKeys = {"selectBetween", "copy", "forward", "delete", "other"};
        final float[] afterCx = {120f * density, 174f * density, 228f * density, 282f * density, 336f * density};
        final float[] fiveCy = {cy, cy, cy, cy, cy};
        final float[] fiveHalf = {half, half, half, half, half};
        eng.syncRightItems(afterKeys, afterCx, fiveCy, fiveHalf, 5, true, LiquidGlassPreset.IOS_EXACT.matchScale);

        final HeaderGlassMorphLogic.AmSlot del = eng.slots[eng.findSlot("delete")];
        final HeaderGlassMorphLogic.AmSlot other = eng.slots[eng.findSlot("other")];
        boolean sawLocalMerge = false;
        for (int f = 1; f <= 300; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            if (eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER)) {
                sawLocalMerge = true;
                assertFalse("stationary delete must NEVER be pulled into local merge", del.packedInMerge);
                assertFalse("stationary other must NEVER be pulled into local merge", other.packedInMerge);
                assertFalse("stationary delete must keep native [idle] pill", eng.shouldSuppressOverflowSlot(del));
                assertFalse("stationary other must keep native [idle] pill", eng.shouldSuppressOverflowSlot(other));
            }
            if (!res.alive) {
                break;
            }
        }
        assertTrue("local dynamic emerge must still engage Level B merge for its active pair", sawLocalMerge);
    }

    @Test
    public void singleDropKeepsTheSandboxNeckOnTightRows() {
        final float density = 3f;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density; // 60px (20dp)

        // Real 5-button ChatActivity row on tight phone (W=360dp -> 46dp pitch, half=20dp -> 6dp gap):
        // [copy] emerging from [forward] must pull a real concave neck early, pinch off cleanly BEFORE rest,
        // isolate gliding [selectBetween] & stationary [delete/other] (only 2 shapes),
        // and keep packRightShapes[o+5..14] == 0f (exact GlassMorphScene parity).
        final float half = 20f * density, cy = 28f * density;
        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

        final Object[] beforeKeys = {"selectBetween", "forward", "delete", "other"};
        final float[] beforeCx = {196f * density, 242f * density, 288f * density, 334f * density};
        final float[] fourCy = {cy, cy, cy, cy};
        final float[] fourHalf = {half, half, half, half};
        eng.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
        eng.syncRightItems(beforeKeys, beforeCx, fourCy, fourHalf, 4, false, LiquidGlassPreset.IOS_EXACT.matchScale);

        final Object[] afterKeys = {"selectBetween", "copy", "forward", "delete", "other"};
        final float[] afterCx = {150f * density, 196f * density, 242f * density, 288f * density, 334f * density};
        final float[] fiveCy = {cy, cy, cy, cy, cy};
        final float[] fiveHalf = {half, half, half, half, half};
        eng.syncRightItems(afterKeys, afterCx, fiveCy, fiveHalf, 5, true, LiquidGlassPreset.IOS_EXACT.matchScale);

        final HeaderGlassMorphLogic.AmSlot sel = eng.slots[eng.findSlot("selectBetween")];
        final HeaderGlassMorphLogic.AmSlot copy = eng.slots[eng.findSlot("copy")];
        final HeaderGlassMorphLogic.AmSlot fwd = eng.slots[eng.findSlot("forward")];
        assertEquals("copy must bind emergeAnchorKey to settled forward", "forward", copy.emergeAnchorKey);

        float maxEarlyK = 0f;
        boolean sawPinchRecoil = false;
        boolean exitedMergeBeforeRest = false;
        boolean everMerged = false;
        for (int f = 1; f <= 300; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            final boolean merged = eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER);
            if (merged) {
                everMerged = true;
                assertEquals("only [copy, forward] should be packed (selectBetween/delete/other stay native [idle])",
                        2, eng.packRightCount);
                assertFalse("gliding selectBetween must NEVER be pulled into [copy forward] merge", sel.packedInMerge);
                assertTrue("copy must be packed", copy.packedInMerge);
                assertTrue("forward must be packed", fwd.packedInMerge);
                for (int s = 0; s < eng.packRightCount; s++) {
                    final int o = s * HeaderGlassMorphLogic.MERGE_STRIDE_EXT;
                    for (int idx = 5; idx <= 14; idx++) {
                        assertEquals("packRightShapes[o+" + idx + "] must stay 0f for GlassMorphScene parity",
                                0f, eng.packRightShapes[o + idx], 1e-6f);
                    }
                }
                if (copy.p[0] >= 0.15f && copy.p[0] <= 0.45f) {
                    maxEarlyK = Math.max(maxEarlyK, eng.packRightMaxK);
                }
                assertTrue("the union must end with the neck, p=" + copy.p[0], copy.p[0] < 0.98f);
            } else if (everMerged && res.alive) {
                exitedMergeBeforeRest = true;
            }
            if (copy.recoil[1] > 0.05f || copy.recoil[0] > 0.005f) {
                sawPinchRecoil = true;
            }
            if (!res.alive) {
                break;
            }
        }
        assertTrue("tight row must have strong early concave bridge, got " + maxEarlyK, maxEarlyK > 19f * density);
        assertTrue("tight row must pinch off cleanly before rest", exitedMergeBeforeRest);
        assertTrue("pinch-off must trigger subtle recoil on emerging copy", sawPinchRecoil);
    }

    @Test
    public void leftClusterMatchesSwelledAnchorDiameterZeroesExtSlotsAndReleasesImmediatelyOnSubmerge() {
        final float density = 3f;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

        // Simulate swelled back anchor (23dp + 2.4dp press swell = 25.4dp half -> 50.8dp diam) + counter 8dp to right
        final float swelledHalf = 25.4f * density;
        final float[] anchorRect = {6f * density, 5f * density, 6f * density + swelledHalf * 2f, 5f * density + swelledHalf * 2f};
        final float[] counterRest = {60f * density, 5f * density, 106f * density, 51f * density};
        final float[] counterCur = new float[4];

        // Open first (absent right menu anchor, ChatActivity layout)
        eng.requestOpen(true, true, false, 0f, 0f, 0f, 0f);
        final Object[] keys = {"reply", "forward", "delete", "other"};
        final float[] cx = {174f * density, 228f * density, 282f * density, 336f * density};
        final float[] cy = {28f * density, 28f * density, 28f * density, 28f * density};
        final float[] half = {23f * density, 23f * density, 23f * density, 23f * density};
        eng.syncRightItems(keys, cx, cy, half, 4, false, LiquidGlassPreset.IOS_EXACT.matchScale);

        boolean sawLeftMerge = false;
        for (int f = 1; f <= 300; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            if (eng.packLeftCluster(anchorRect, true, counterRest, true, null, false,
                    smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER,
                    LiquidGlassPreset.IOS_EXACT.matchScale, counterCur, null)) {
                sawLeftMerge = true;
                assertEquals("packed left anchor width must match swelled anchor diameter 1:1",
                        swelledHalf * 2f, eng.packLeftShapes[2] - eng.packLeftShapes[0], 1e-3f);
                for (int s = 0; s < eng.packLeftCount; s++) {
                    final int o = s * HeaderGlassMorphLogic.MERGE_STRIDE_EXT;
                    for (int idx = 5; idx <= 14; idx++) {
                        assertEquals("packLeftShapes[o+" + idx + "] must stay 0f",
                                0f, eng.packLeftShapes[o + idx], 1e-6f);
                    }
                }
            }
            if (res.reachedOpen) {
                break;
            }
        }
        assertTrue("left cluster must engage merge during open", sawLeftMerge);

        // Now close: verify mergeLeft releases IMMEDIATELY upon counter immersion and flags leftCompanionsSubmerged,
        // and absent-anchor close completes cleanly once t <= 0.04f without lingering over the chat title.
        assertTrue(eng.requestClose(true));
        boolean releasedEarlyOnSubmerge = false;
        int closeFrames = 0;
        for (int f = 1; f <= 300; f++) {
            closeFrames = f;
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            if (res.reachedClose) {
                break;
            }
            final boolean merged = eng.packLeftCluster(anchorRect, true, counterRest, true, null, false,
                    smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER,
                    LiquidGlassPreset.IOS_EXACT.matchScale, counterCur, null);
            final boolean contained = GlassMorphMath.isContainedIn(counterCur, anchorRect);
            if (contained && !merged && eng.leftCompanionsSubmerged) {
                releasedEarlyOnSubmerge = true;
                assertFalse("mergeLeftLatched must be cleared immediately once submerged", eng.mergeLeftLatched);
            }
            if (contained && eng.packLeftMaxK <= GlassMorphMath.MERGE_EXIT_K_PX) {
                assertFalse("mergeLeft must NOT linger after counter is submerged on close", merged);
            }
        }
        assertTrue("close must finish cleanly", !eng.fanActive && eng.factor() == 0f);
        assertTrue("absent-anchor close should complete cleanly within 90 frames at 120fps, took " + closeFrames,
                closeFrames <= 90);
        assertTrue("left cluster should release merge immediately upon counter immersion", releasedEarlyOnSubmerge);
    }

    @Test
    public void dynamicDropStartsSmallerFormsConcaveWaistPinchesOffEarlyAndGatesIconUntilDaylight() {
        final float density = 3f;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final float half = 23f * density;
        final float cy = 28f * density;

        for (float restGapDp : new float[]{4f, 5f, 6f}) {
            final float pitch = (46f + restGapDp) * density;
            final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
            final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                    new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

            final Object[] beforeKeys = {"selectBetween", "forward", "delete", "other"};
            final float[] beforeCx = {100f * density + pitch, 100f * density + pitch * 2f,
                    100f * density + pitch * 3f, 100f * density + pitch * 4f};
            final float[] fourCy = {cy, cy, cy, cy};
            final float[] fourHalf = {half, half, half, half};
            eng.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
            eng.syncRightItems(beforeKeys, beforeCx, fourCy, fourHalf, 4, false, LiquidGlassPreset.IOS_EXACT.matchScale);

            final Object[] afterKeys = {"selectBetween", "copy", "forward", "delete", "other"};
            final float[] afterCx = {100f * density, 100f * density + pitch, 100f * density + pitch * 2f,
                    100f * density + pitch * 3f, 100f * density + pitch * 4f};
            final float[] fiveCy = {cy, cy, cy, cy, cy};
            final float[] fiveHalf = {half, half, half, half, half};
            eng.syncRightItems(afterKeys, afterCx, fiveCy, fiveHalf, 5, true, LiquidGlassPreset.IOS_EXACT.matchScale);
            eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);

            final HeaderGlassMorphLogic.AmSlot copy = eng.slots[eng.findSlot("copy")];
            final HeaderGlassMorphLogic.AmSlot fwd = eng.slots[eng.findSlot("forward")];
            assertTrue("emerging copy must start visibly smaller (~0.58-0.60x) on gap=" + restGapDp + "dp, got " + (copy.half[0] / half),
                    copy.half[0] / half <= 0.62f);

            boolean sawConcaveDaylightNeck = false;
            float exitP = -1f;
            boolean everMerged = false;
            int deadZeroKMergeFrames = 0;
            for (int f = 1; f <= 300; f++) {
                eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
                final boolean merged = eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER);
                final float gap = GlassMorphMath.edgeGap(copy.rect, fwd.rect);
                assertEquals("the icon follows its drop", GlassMorphMath.contentAlpha(copy.p[0], true, false), copy.drawAlpha, 1e-5f);
                if (merged) {
                    everMerged = true;
                    if (gap > 0f && eng.packRightMaxK > 2f * gap) {
                        sawConcaveDaylightNeck = true;
                    }
                    if (gap > 0f && eng.packRightMaxK <= GlassMorphMath.MERGE_EXIT_K_PX) {
                        deadZeroKMergeFrames++;
                    }
                } else if (everMerged && exitP < 0f) {
                    exitP = copy.p[0];
                }
                if (!res.alive) {
                    break;
                }
            }
            assertTrue("must form concave hourglass neck over open daylight on gap=" + restGapDp + "dp",
                    sawConcaveDaylightNeck);
            assertTrue("must exit merge once the neck is gone on gap=" + restGapDp + "dp, got exitP=" + exitP,
                    exitP > 0.60f && exitP <= 1.01f);
            assertEquals("zero dead k=0 merge hold frames allowed after separation on gap=" + restGapDp + "dp",
                    0, deadZeroKMergeFrames);
            assertEquals(1f, copy.drawAlpha, 1e-5f);
        }
    }

    @Test
    public void leftCloseReleasesMergeLeftImmediatelyWhenCounterVanishesWithZeroLinger() {
        final float density = 3f;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

        final float[] anchorRect = {6f * density, 5f * density, 52f * density, 51f * density};
        final float[] counterRest = {58f * density, 5f * density, 104f * density, 51f * density};
        final float[] counterCur = new float[4];

        // Snap open (Action Mode active in ChatActivity) then trigger animated close (tap ×)
        eng.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
        final Object[] keys = {"reply", "forward", "delete", "other"};
        final float[] cx = {174f * density, 228f * density, 282f * density, 336f * density};
        final float[] cy = {28f * density, 28f * density, 28f * density, 28f * density};
        final float[] half = {23f * density, 23f * density, 23f * density, 23f * density};
        eng.syncRightItems(keys, cx, cy, half, 4, false, LiquidGlassPreset.IOS_EXACT.matchScale);
        assertTrue(eng.requestClose(true));

        int vanishFrame = -1;
        int mergeReleaseFrame = -1;
        boolean everMerged = false;
        for (int f = 1; f <= 300; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            if (res.reachedClose) {
                break;
            }
            final boolean merged = eng.packLeftCluster(anchorRect, true, counterRest, true, null, false,
                    smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER,
                    LiquidGlassPreset.IOS_EXACT.matchScale, counterCur, null);
            final float leftPi = eng.leftProgress();
            final float cAlpha = eng.leftCompanionsSubmerged
                    ? 0f
                    : GlassMorphMath.contentAlpha(leftPi, false, false);
            if (merged) {
                everMerged = true;
            } else if (everMerged && mergeReleaseFrame < 0) {
                mergeReleaseFrame = f;
            }
            if (vanishFrame < 0 && cAlpha <= 0.01f) {
                vanishFrame = f;
            }
            if (mergeReleaseFrame >= 0) {
                assertFalse("mergeLeft must never re-enter after counter submerged on close", merged);
            }
        }
        assertTrue("left close must engage merge while counter retracts", everMerged);
        assertTrue("counter label must fade out during close", vanishFrame > 0);
        assertTrue("mergeLeft must release before close ends", mergeReleaseFrame > 0);
        final int lingerFrames = mergeReleaseFrame - vanishFrame;
        assertTrue("mergeLeft must release as soon as the counter is inside, lingered " + lingerFrames + " frames",
                lingerFrames <= 10);
    }

    @Test
    public void leftOpenPinchesOffEarlyAndReleasesMergeWithoutDeadZeroKTail() {
        final float density = 3f;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

        final float[] anchorRect = {6f * density, 5f * density, 52f * density, 51f * density};
        final float[] counterRest = {58f * density, 5f * density, 104f * density, 51f * density};
        final float[] counterCur = new float[4];

        eng.requestOpen(true, true, false, 0f, 0f, 0f, 0f);
        final Object[] keys = {"reply", "forward", "delete", "other"};
        final float[] cx = {174f * density, 228f * density, 282f * density, 336f * density};
        final float[] cy = {28f * density, 28f * density, 28f * density, 28f * density};
        final float[] half = {23f * density, 23f * density, 23f * density, 23f * density};
        eng.syncRightItems(keys, cx, cy, half, 4, false, LiquidGlassPreset.IOS_EXACT.matchScale);

        boolean everMerged = false;
        float exitFactor = -1f;
        for (int f = 1; f <= 300; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            final boolean merged = eng.packLeftCluster(anchorRect, true, counterRest, true, null, false,
                    smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER,
                    LiquidGlassPreset.IOS_EXACT.matchScale, counterCur, null);
            if (merged) {
                everMerged = true;
            } else if (everMerged && exitFactor < 0f && !res.reachedOpen) {
                exitFactor = eng.factor();
            }
            if (res.reachedOpen) {
                break;
            }
        }
        assertTrue("left open must engage merge", everMerged);
        assertTrue("left open must exit merge before the fan settles, got " + exitFactor,
                exitFactor > 0.55f && exitFactor <= 0.96f);
    }

    @Test
    public void actionModeMarginStaysConstantForOneToFiveButtonsAndZeroJumpOnNarrowSqueeze() {
        // 1. Exact Δmargin == 0 px across 1..5 uniform items on 320, 360, 390, 393, 412 dp for both 54dp (Chat) and 48dp (Dialogs)
        final float[] densities = {2.625f, 2.75f, 3.0f};
        final float[] widthsDp = {320f, 360f, 390f, 393f, 412f};
        final float[] itemWidthsDp = {54f, 48f};
        for (float d : densities) {
            for (float wDp : widthsDp) {
                final int wPx = (int) Math.ceil(wDp * d);
                for (float iwDp : itemWidthsDp) {
                    final int iwPx = (int) Math.ceil(iwDp * d);
                    final int m5 = HeaderGlassMorphLogic.actionModeItemMarginPx(wPx, 5, 5 * iwPx, d);
                    for (int n = 1; n <= 4; n++) {
                        final int mn = HeaderGlassMorphLogic.actionModeItemMarginPx(wPx, n, n * iwPx, d);
                        assertEquals("margin must stay identical for n=" + n + " vs 5 on w=" + wDp + "dp iw=" + iwDp + "dp d=" + d,
                                m5, mn);
                    }
                }
            }
            // DialogsActivity 360dp (5x48dp + 72dp leftMargin + 5dp spacer + 10dp paddingRight) must keep NumberTextView fits (availW >= 39dp)
            final int w360 = (int) Math.ceil(360f * d);
            final int iw48 = (int) Math.ceil(48f * d);
            final int mDialogs = HeaderGlassMorphLogic.actionModeItemMarginPx(w360, 5, 5 * iw48, d);
            final int rightTotalDialogs = 5 * (iw48 + 2 * mDialogs) + (int) Math.ceil(15f * d);
            final int availDialogs = w360 - (int) Math.ceil(72f * d) - rightTotalDialogs;
            assertTrue("DialogsActivity 360dp counter availW must stay >= 39dp (got " + (availDialogs / d) + "dp)",
                    availDialogs >= (int) Math.ceil(39f * d) - 1);

            // SearchViewPager 390dp (5x54dp + 72dp leftMargin + 10dp paddingRight) must keep NumberTextView fits (availW >= 39dp)
            final int w390 = (int) Math.ceil(390f * d);
            final int iw54 = (int) Math.ceil(54f * d);
            final int mSearch = HeaderGlassMorphLogic.actionModeItemMarginPx(w390, 5, 5 * iw54, d);
            final int rightTotalSearch = 5 * (iw54 + 2 * mSearch) + (int) Math.ceil(10f * d);
            final int availSearch = w390 - (int) Math.ceil(72f * d) - rightTotalSearch;
            assertTrue("SearchViewPager 390dp counter availW must stay >= 39dp (got " + (availSearch / d) + "dp)",
                    availSearch >= (int) Math.ceil(39f * d) - 1);
        }

        // 2. When 6 <-> 5 on a narrow screen legitimately compresses margins, settled surviving slots (forward/delete/other)
        //    must NEVER snap on Frame 0 (step(0f)) and must smoothly compensate prevCx -> restCx!
        final float density = 3f, half = 22f * density, cy = 28f * density;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();
        final Object[] k5 = {"reply", "edit", "forward", "delete", "other"};
        final float[] x5 = {150f * density, 202f * density, 254f * density, 306f * density, 358f * density};
        final float[] y5 = {cy, cy, cy, cy, cy};
        final float[] h5 = {half, half, half, half, half};
        eng.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
        eng.syncRightItems(k5, x5, y5, h5, 5, false, LiquidGlassPreset.IOS_EXACT.matchScale);

        // Compress to 6 items shifting forward/delete/other by +6/+4/+2 dp
        final Object[] k6 = {"extra", "reply", "edit", "forward", "delete", "other"};
        final float[] x6 = {112f * density, 160f * density, 208f * density, 260f * density, 310f * density, 360f * density};
        final float[] y6 = {cy, cy, cy, cy, cy, cy};
        final float[] h6 = {half, half, half, half, half, half};
        assertTrue(eng.syncRightItems(k6, x6, y6, h6, 6, true, LiquidGlassPreset.IOS_EXACT.matchScale));
        eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);

        final HeaderGlassMorphLogic.AmSlot fwd = eng.slots[eng.findSlot("forward")];
        final HeaderGlassMorphLogic.AmSlot del = eng.slots[eng.findSlot("delete")];
        final HeaderGlassMorphLogic.AmSlot oth = eng.slots[eng.findSlot("other")];
        assertEquals("Frame 0 must preserve forward pre-layout cx (zero 1-frame snap)", 254f * density, fwd.cx[0], 1e-3f);
        assertEquals("Frame 0 must preserve delete pre-layout cx (zero 1-frame snap)", 306f * density, del.cx[0], 1e-3f);
        assertEquals("Frame 0 must preserve other pre-layout cx (zero 1-frame snap)", 358f * density, oth.cx[0], 1e-3f);

        float prevFwd = fwd.cx[0];
        for (int f = 1; f <= 200; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            assertTrue("forward must glide without snapping", Math.abs(fwd.cx[0] - prevFwd) <= 0.6f * density);
            prevFwd = fwd.cx[0];
            if (!res.alive) {
                break;
            }
        }
        assertEquals(260f * density, fwd.cx[0], 1e-2f);
        assertEquals(310f * density, del.cx[0], 1e-2f);
        assertEquals(360f * density, oth.cx[0], 1e-2f);
        assertFalse(eng.isAnimating());
    }

    @Test
    public void chatOneToTwoAndTwoToOneCyclesHaveZeroJumpLiquidMotionAndImmediateStart() {
        final float density = 2.75f;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final int wPx = (int) Math.ceil(393f * density);
        final int iwPx = (int) Math.ceil(54f * density);
        final int margin = HeaderGlassMorphLogic.actionModeItemMarginPx(wPx, 5, 5 * iwPx, density);
        final float pitch = iwPx + 2f * margin;
        final float half = Math.min((int) Math.ceil(23f * density), (iwPx + 2 * margin) / 2f - (int) Math.ceil(3f * density));
        final float cy = 28f * density;
        final float rightEdge = wPx - (int) Math.ceil(10f * density);
        final float cx4 = rightEdge - pitch * 0.5f; // other ⋮
        final float cx3 = cx4 - pitch;              // delete 🗑
        final float cx2 = cx3 - pitch;              // forward ↪
        final float cx1 = cx2 - pitch;              // edit ✎ / copy ❐ / selectBetween ✔
        final float cx0 = cx1 - pitch;              // reply ↩

        final String[] secondMsgButtons = {"copy", "selectBetween"};
        for (String swapBtn : secondMsgButtons) {
            final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
            final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                    new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

            // Settled 1 selected message: [↩, ✎, ↪, 🗑, ⋮]
            final Object[] k1 = {"reply", "edit", "forward", "delete", "other"};
            final float[] x1 = {cx0, cx1, cx2, cx3, cx4};
            final float[] y5 = {cy, cy, cy, cy, cy};
            final float[] h5 = {half, half, half, half, half};
            eng.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
            eng.syncRightItems(k1, x1, y5, h5, 5, false, LiquidGlassPreset.IOS_EXACT.matchScale);

            // --- 1 -> 2: [↩, ✎, ↪, 🗑, ⋮] -> [❐/✔, ↪, 🗑, ⋮] ---
            final Object[] k2 = {swapBtn, "forward", "delete", "other"};
            final float[] x2 = {cx1, cx2, cx3, cx4};
            final float[] y4 = {cy, cy, cy, cy};
            final float[] h4 = {half, half, half, half};
            assertTrue(eng.syncRightItems(k2, x2, y4, h4, 4, true, LiquidGlassPreset.IOS_EXACT.matchScale));
            eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);

            final HeaderGlassMorphLogic.AmSlot swap = eng.slots[eng.findSlot(swapBtn)];
            final HeaderGlassMorphLogic.AmSlot replyGhost = eng.slots[eng.findSlot("reply")];
            final HeaderGlassMorphLogic.AmSlot fwd = eng.slots[eng.findSlot("forward")];
            final HeaderGlassMorphLogic.AmSlot del = eng.slots[eng.findSlot("delete")];
            final HeaderGlassMorphLogic.AmSlot oth = eng.slots[eng.findSlot("other")];

            assertTrue(swapBtn + " must use continuous replacedSwap glass (no 250ms empty hole)", swap.replacedSwap);
            assertEquals(swapBtn + " glass must stay full restHalf from Frame 0", half, swap.half[0], 1e-3f);
            assertTrue("reply must become an absorbing ghost (no 1-frame vanish)", replyGhost.ghost);
            assertEquals("reply ghost must anchor to " + swapBtn, swapBtn, replyGhost.ghostAnchorKey);
            assertTrue("mergeGlassRight must engage immediately on Frame 0 for [reply(G), " + swapBtn + "]",
                    eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER));
            assertEquals("only [reply(G), " + swapBtn + "] should merge on 1->2", 2, eng.packRightCount);

            float maxBridgeK = 0f;
            float iconAlphaAt83ms = 0f;
            int deadZeroKHoldFramesAfterSubmerge = 0;
            for (int f = 1; f <= 300; f++) {
                eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
                final boolean merged = eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER);
                // Stationary buttons must NEVER move by even 0.01px or enter merge!
                assertEquals("forward must have 0px jump on 1->2", cx2, fwd.cx[0], 1e-3f);
                assertEquals("delete must have 0px jump on 1->2", cx3, del.cx[0], 1e-3f);
                assertEquals("other must have 0px jump on 1->2", cx4, oth.cx[0], 1e-3f);
                assertFalse("forward must stay [idle] on 1->2", fwd.packedInMerge);
                assertFalse("delete must stay [idle] on 1->2", del.packedInMerge);
                assertFalse("other must stay [idle] on 1->2", oth.packedInMerge);
                if (merged) {
                    maxBridgeK = Math.max(maxBridgeK, eng.packRightMaxK);
                    if (replyGhost.active && replyGhost.ghost
                            && GlassMorphMath.isContainedIn(replyGhost.rect, swap.rect)
                            && eng.packRightMaxK <= GlassMorphMath.MERGE_EXIT_K_PX) {
                        deadZeroKHoldFramesAfterSubmerge++;
                    }
                }
                if (f == 10) { // 83ms at 120fps
                    iconAlphaAt83ms = swap.drawAlpha;
                }
                if (!res.alive) {
                    break;
                }
            }
            assertTrue("1->2 reply ghost must pull a real concave liquid bridge into " + swapBtn + ", got " + maxBridgeK,
                    maxBridgeK > 8f * density);
            assertTrue(swapBtn + " icon must already be visibly revealing by 83ms (no 250ms hole), got " + iconAlphaAt83ms,
                    iconAlphaAt83ms >= 0.35f);
            assertEquals("reply ghost must exit merge immediately upon immersion (0 dead k=0 hold frames)",
                    0, deadZeroKHoldFramesAfterSubmerge);
            assertEquals("reply ghost must clear cleanly after absorption", -1, eng.findSlot("reply"));
            assertEquals(1f, swap.drawAlpha, 1e-5f);
            assertFalse(swap.replacedSwap);

            // --- 2 -> 1: [❐/✔, ↪, 🗑, ⋮] -> [↩, ✎, ↪, 🗑, ⋮] ---
            assertTrue(eng.syncRightItems(k1, x1, y5, h5, 5, true, LiquidGlassPreset.IOS_EXACT.matchScale));
            eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);

            final HeaderGlassMorphLogic.AmSlot edit = eng.slots[eng.findSlot("edit")];
            final HeaderGlassMorphLogic.AmSlot reply = eng.slots[eng.findSlot("reply")];
            assertTrue("edit must replace " + swapBtn + " with continuous glass", edit.replacedSwap);
            assertTrue("reply must emerge as liquid drop from edit (no 1-frame teleport)",
                    reply.emergeFromSeed && "edit".equals(reply.emergeAnchorKey));

            final float replyStart = reply.cx[0];
            float maxEmergeK = 0f;
            float replyTravelAt50ms = 0f;
            for (int f = 1; f <= 300; f++) {
                eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
                final boolean merged = eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER);
                assertEquals("forward must have 0px jump on 2->1", cx2, fwd.cx[0], 1e-3f);
                assertEquals("delete must have 0px jump on 2->1", cx3, del.cx[0], 1e-3f);
                assertEquals("other must have 0px jump on 2->1", cx4, oth.cx[0], 1e-3f);
                assertFalse("forward must stay [idle] on 2->1", fwd.packedInMerge);
                assertFalse("delete must stay [idle] on 2->1", del.packedInMerge);
                assertFalse("other must stay [idle] on 2->1", oth.packedInMerge);
                if (merged) {
                    assertEquals("only [reply, edit] should merge on 2->1", 2, eng.packRightCount);
                    maxEmergeK = Math.max(maxEmergeK, eng.packRightMaxK);
                }
                if (f == 6) { // 50ms at 120fps
                    replyTravelAt50ms = replyStart - reply.cx[0];
                }
                if (!res.alive) {
                    break;
                }
            }
            assertTrue("2->1 reply must actively emerge by 50ms (Frame-1 start), moved " + (replyTravelAt50ms / density) + "dp",
                    replyTravelAt50ms > 5f * density);
            assertTrue("2->1 reply must pull a real concave neck from edit, got " + maxEmergeK,
                    maxEmergeK > 8f * density);
            assertEquals(1f, reply.drawAlpha, 1e-5f);
            assertEquals(1f, edit.drawAlpha, 1e-5f);

            // --- Rapid mid-flight 1 -> 2 -> 1 spam-tap + requestClose cleanup ---
            eng.syncRightItems(k2, x2, y4, h4, 4, true, LiquidGlassPreset.IOS_EXACT.matchScale);
            for (int f = 0; f < 10; f++) {
                eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
                eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER);
            }
            // Reverse mid-flight while reply is still an absorbing ghost anchored to swapBtn!
            eng.syncRightItems(k1, x1, y5, h5, 5, true, LiquidGlassPreset.IOS_EXACT.matchScale);
            eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            final HeaderGlassMorphLogic.AmSlot revivedReply = eng.slots[eng.findSlot("reply")];
            assertFalse("revived reply must exit ghost state", revivedReply.ghost);
            assertEquals("revived reply emergeAnchorKey must retarget from cleared " + swapBtn + " to live edit",
                    "edit", revivedReply.emergeAnchorKey);
            assertTrue("requestClose mid-swap must clear replacedSwap on all live slots", eng.requestClose(true));
            for (int i = 0; i < HeaderGlassMorphLogic.MAX_AM_SLOTS; i++) {
                if (eng.slots[i].active && !eng.slots[i].ghost) {
                    assertFalse("replacedSwap must clear on requestClose", eng.slots[i].replacedSwap);
                }
            }
        }
    }

    @Test
    public void threeToFiveDualEmergeAndFiveToThreeAbsorbAvoidSubmergedStubAndReachExplosion() {
        final float density = 3f, half = 23f * density, cy = 28f * density;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final float pitch = 54f * density;
        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

        // Settled 3-button bar: [↪, 🗑, ⋮]
        final Object[] k3 = {"forward", "delete", "other"};
        final float[] x3 = {258f * density, 258f * density + pitch, 258f * density + 2f * pitch};
        final float[] y3 = {cy, cy, cy};
        final float[] h3 = {half, half, half};
        eng.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
        eng.syncRightItems(k3, x3, y3, h3, 3, false, LiquidGlassPreset.IOS_EXACT.matchScale);

        // 3 -> 5: [↪, 🗑, ⋮] -> [↩, ✎, ↪, 🗑, ⋮]
        final Object[] k5 = {"reply", "edit", "forward", "delete", "other"};
        final float[] x5 = {258f * density - 2f * pitch, 258f * density - pitch,
                258f * density, 258f * density + pitch, 258f * density + 2f * pitch};
        final float[] y5 = {cy, cy, cy, cy, cy};
        final float[] h5 = {half, half, half, half, half};
        eng.syncRightItems(k5, x5, y5, h5, 5, true, LiquidGlassPreset.IOS_EXACT.matchScale);
        eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);

        final HeaderGlassMorphLogic.AmSlot reply = eng.slots[eng.findSlot("reply")];
        final HeaderGlassMorphLogic.AmSlot edit = eng.slots[eng.findSlot("edit")];
        final HeaderGlassMorphLogic.AmSlot del = eng.slots[eng.findSlot("delete")];
        final HeaderGlassMorphLogic.AmSlot oth = eng.slots[eng.findSlot("other")];
        assertTrue("edit must bud from forward", edit.emergeFromSeed && "forward".equals(edit.emergeAnchorKey));
        assertTrue("reply must bud from forward on 3->5 (never teleport in place)",
                reply.emergeFromSeed && "forward".equals(reply.emergeAnchorKey));

        // Frame 0 / submerged check: zero submerged sibling stub!
        eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER);
        assertEquals("Frame 0 submerged dual seeds must have packRightMaxK == 0 (no submerged stub)",
                0f, eng.packRightMaxK, 1e-5f);

        float maxBridgeK = 0f;
        for (int f = 1; f <= 300; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            final boolean merged = eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER);
            if (merged) {
                assertEquals("only [reply, edit, forward] should merge on 3->5", 3, eng.packRightCount);
                assertFalse("delete must stay [idle]", del.packedInMerge);
                assertFalse("other must stay [idle]", oth.packedInMerge);
                maxBridgeK = Math.max(maxBridgeK, eng.packRightMaxK);
            }
            if (!res.alive) {
                break;
            }
        }
        assertTrue("3->5 dual emerge must pull a real bridge", maxBridgeK > 8f * density);
        assertEquals(1f, reply.drawAlpha, 1e-5f);
        assertEquals(1f, edit.drawAlpha, 1e-5f);

        // 5 -> 3: [↩, ✎, ↪, 🗑, ⋮] -> [↪, 🗑, ⋮] (both ghosts absorb into forward)
        eng.syncRightItems(k3, x3, y3, h3, 3, true, LiquidGlassPreset.IOS_EXACT.matchScale);
        eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
        assertTrue("5->3 must engage merge for [reply(G), edit(G), forward]",
                eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER));
        assertEquals(3, eng.packRightCount);
        for (int f = 1; f <= 300; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER);
            if (!res.alive) {
                break;
            }
        }
        assertEquals(-1, eng.findSlot("reply"));
        assertEquals(-1, eng.findSlot("edit"));
        assertFalse(eng.isAnimating());

        // Regression: slots[0] free + slots[1] settled replaced in Pass A + 2 Pass B inserts must NEVER reuse
        // stale preSettledBuf[1] == true to spawn itemA mid-air at itemB.restCx!
        eng.snapClosed();
        eng.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
        // Pass B allocates right-to-left: slots[0] = "other", slots[1] = "copy"
        final Object[] kInit = {"copy", "other"};
        final float[] xInit = {258f * density, 258f * density + pitch};
        final float[] yInit = {cy, cy};
        final float[] hInit = {half, half};
        eng.syncRightItems(kInit, xInit, yInit, hInit, 2, false, LiquidGlassPreset.IOS_EXACT.matchScale);
        assertEquals(0, eng.findSlot("other"));
        assertEquals(1, eng.findSlot("copy"));
        // Remove "other" and settle -> slots[0] is genuinely FREE, slots[1] is settled "copy"
        final Object[] kOne = {"copy"};
        final float[] xOne = {258f * density};
        final float[] yOne = {cy};
        final float[] hOne = {half};
        eng.syncRightItems(kOne, xOne, yOne, hOne, 1, true, LiquidGlassPreset.IOS_EXACT.matchScale);
        for (int f = 0; f < 300; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            if (!res.alive) {
                break;
            }
        }
        assertFalse("slots[0] must actually be free", eng.slots[0].active);
        assertEquals("slots[1] must hold settled copy", 1, eng.findSlot("copy"));
        // Replace "copy" (slots[1]) with "edit" (allocSlot -> slots[0]) AND insert 2 Pass B items ("itemB" -> slots[1], "itemA" -> slots[2])
        final Object[] kRepl = {"itemA", "itemB", "edit"};
        final float[] xRepl = {258f * density - 2f * pitch, 258f * density - pitch, 258f * density};
        final float[] yRepl = {cy, cy, cy};
        final float[] hRepl = {half, half, half};
        eng.syncRightItems(kRepl, xRepl, yRepl, hRepl, 3, true, LiquidGlassPreset.IOS_EXACT.matchScale);
        eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
        assertEquals("edit must take freed slots[0]", 0, eng.findSlot("edit"));
        assertEquals("itemB must reuse cleared slots[1]", 1, eng.findSlot("itemB"));
        final HeaderGlassMorphLogic.AmSlot itemA = eng.slots[eng.findSlot("itemA")];
        final HeaderGlassMorphLogic.AmSlot itemB = eng.slots[eng.findSlot("itemB")];
        assertEquals("itemB must anchor to continuous replacedSwap edit", "edit", itemB.emergeAnchorKey);
        assertFalse("itemA must NEVER anchor to brand-new p==0 itemB via stale preSettledBuf!",
                "itemB".equals(itemA.emergeAnchorKey));
    }

    @Test
    public void replacedSwapCrossfadesOutgoingAndIncomingIconsWithZeroEmptyFrameAndCleansUpOnRevival() {
        final float density = 3f, half = 23f * density, cy = 28f * density;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final float pitch = 54f * density;
        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

        final Object[] k1 = {"edit", "forward", "delete", "other"};
        final float[] x1 = {174f * density, 174f * density + pitch, 174f * density + 2f * pitch, 174f * density + 3f * pitch};
        final float[] y4 = {cy, cy, cy, cy};
        final float[] h4 = {half, half, half, half};
        eng.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
        eng.syncRightItems(k1, x1, y4, h4, 4, false, LiquidGlassPreset.IOS_EXACT.matchScale);

        // 1. Single replacedSwap (edit -> copy): combined outgoing + incoming alpha must NEVER drop below 0.60 (no empty circle!)
        final Object[] k2 = {"copy", "forward", "delete", "other"};
        assertTrue(eng.syncRightItems(k2, x1, y4, h4, 4, true, LiquidGlassPreset.IOS_EXACT.matchScale));
        eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
        final HeaderGlassMorphLogic.AmSlot copy = eng.slots[eng.findSlot("copy")];
        assertTrue(copy.replacedSwap);
        assertEquals("edit", copy.replacedFromKey);
        assertEquals("Frame 0 outgoing alpha must start at 1.0", 1f, copy.replacedOutAlpha, 1e-5f);

        float minCombinedAlpha = 999f;
        for (int f = 0; f <= 200; f++) {
            final float combined = copy.replacedOutAlpha + copy.drawAlpha;
            minCombinedAlpha = Math.min(minCombinedAlpha, combined);
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            if (!res.alive) {
                break;
            }
        }
        assertTrue("replacedSwap must never produce an empty glass circle (min out+in=" + minCombinedAlpha + ")",
                minCombinedAlpha >= 0.60f);
        assertNull("replacedFromKey must clear at rest", copy.replacedFromKey);
        assertEquals(0f, copy.replacedOutAlpha, 1e-5f);
        assertEquals(1f, copy.drawAlpha, 1e-5f);

        // 2. Rapid double-replace (copy -> selectBetween -> reply after 2 frames) must NOT pop selectBetween to 1.0
        final Object[] k3 = {"selectBetween", "forward", "delete", "other"};
        eng.syncRightItems(k3, x1, y4, h4, 4, true, LiquidGlassPreset.IOS_EXACT.matchScale);
        eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
        final float sbAlphaBefore = eng.slots[eng.findSlot("selectBetween")].drawAlpha;
        final Object[] k4 = {"reply", "forward", "delete", "other"};
        eng.syncRightItems(k4, x1, y4, h4, 4, true, LiquidGlassPreset.IOS_EXACT.matchScale);
        eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
        final HeaderGlassMorphLogic.AmSlot rep = eng.slots[eng.findSlot("reply")];
        assertTrue("double-replace while intermediate alpha < 0.05 must inherit copy rather than popping intermediate to 1.0",
                sbAlphaBefore < 0.05f ? "copy".equals(rep.replacedFromKey) : rep.replacedOutStartAlpha <= sbAlphaBefore + 1e-4f);

        // 3. Reviving outgoing key ("copy") while it is still stored as replacedFromKey clears replacedFromKey (0 double-draw)
        final Object[] k5 = {"copy", "reply", "forward", "delete", "other"};
        final float[] x5 = {174f * density - pitch, 174f * density, 174f * density + pitch,
                174f * density + 2f * pitch, 174f * density + 3f * pitch};
        final float[] y5 = {cy, cy, cy, cy, cy};
        final float[] h5 = {half, half, half, half, half};
        eng.syncRightItems(k5, x5, y5, h5, 5, true, LiquidGlassPreset.IOS_EXACT.matchScale);
        assertNull("reviving outgoing item must clear replacedFromKey to prevent double-draw", rep.replacedFromKey);
        assertEquals(0f, rep.replacedOutAlpha, 1e-5f);
    }

    @Test
    public void dynamicEmergeAndGhostMatchVisibleDurationOneToOneAndFadeIconsSmoothly() {
        final float density = 2.75f;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final float half = 23f * density;
        final float cy = 28f * density;
        final float dt60 = 1f / 60f;
        final float dt120 = 1f / 120f;

        for (float gapDp : new float[]{4f, 6f, 8f}) {
            final float pitch = (46f + gapDp) * density;
            final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
            final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                    new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

            final Object[] beforeKeys = {"selectBetween", "forward", "delete", "other"};
            final float[] beforeCx = {100f * density + pitch, 100f * density + 2f * pitch,
                    100f * density + 3f * pitch, 100f * density + 4f * pitch};
            final float[] y4 = {cy, cy, cy, cy};
            final float[] h4 = {half, half, half, half};
            eng.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
            eng.syncRightItems(beforeKeys, beforeCx, y4, h4, 4, false, LiquidGlassPreset.IOS_EXACT.matchScale);

            final float anchorLeft = (100f * density + 2f * pitch) - half;
            final float copyRestCx = 100f * density + pitch;
            final float restProt = anchorLeft - (copyRestCx - half);

            // --- Emerge copy (86 -> 87) ---
            final Object[] afterKeys = {"selectBetween", "copy", "forward", "delete", "other"};
            final float[] afterCx = {100f * density, copyRestCx, 100f * density + 2f * pitch,
                    100f * density + 3f * pitch, 100f * density + 4f * pitch};
            final float[] y5 = {cy, cy, cy, cy, cy};
            final float[] h5 = {half, half, half, half, half};
            eng.syncRightItems(afterKeys, afterCx, y5, h5, 5, true, LiquidGlassPreset.IOS_EXACT.matchScale);
            eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            final HeaderGlassMorphLogic.AmSlot copy = eng.slots[eng.findSlot("copy")];

            float emergeVis95Ms = -1f;
            float emergeIc10Ms = -1f, emergeIc90Ms = -1f;
            float prevAlpha = copy.drawAlpha;
            float maxEmergeStep60 = 0f;
            for (int f = 1; f <= 120; f++) {
                final float tMs = f * dt60 * 1000f;
                eng.step(dt60, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
                final float prot = anchorLeft - (copy.cx[0] - copy.half[0]);
                if (emergeVis95Ms < 0f && prot >= 0.95f * restProt) {
                    emergeVis95Ms = tMs;
                }
                if (emergeIc10Ms < 0f && copy.drawAlpha >= 0.10f) {
                    emergeIc10Ms = tMs;
                }
                if (emergeIc90Ms < 0f && copy.drawAlpha >= 0.90f) {
                    emergeIc90Ms = tMs;
                }
                maxEmergeStep60 = Math.max(maxEmergeStep60, Math.abs(copy.drawAlpha - prevAlpha));
                prevAlpha = copy.drawAlpha;
                if (!res.alive) {
                    break;
                }
            }
            assertTrue("emerge icon reveal must be smooth on gap=" + gapDp + "dp (max60fpsStep=" + maxEmergeStep60 + ")",
                    maxEmergeStep60 <= 0.36f);
            assertTrue("emerge icon 10%->90% must span >= 45ms on gap=" + gapDp + "dp (got " + (emergeIc90Ms - emergeIc10Ms) + "ms)",
                    emergeIc90Ms - emergeIc10Ms >= 45f);

            // --- Ghost hide copy (87 -> 86) ---
            eng.syncRightItems(beforeKeys, beforeCx, y4, h4, 4, true, LiquidGlassPreset.IOS_EXACT.matchScale);
            eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            final int gIdx = eng.findSlot("copy");
            assertTrue("copy must become ghost", gIdx >= 0 && eng.slots[gIdx].ghost);
            final HeaderGlassMorphLogic.AmSlot ghost = eng.slots[gIdx];
            assertEquals("Frame 0 after GONE must keep ghost icon at 1.000 (zero Frame-0 drop!)",
                    1f, ghost.drawAlpha, 1e-4f);

            float ghostVis05Ms = -1f;
            float ghostFinishMs = -1f;
            prevAlpha = ghost.drawAlpha;
            float maxGhostStep60 = 0f;
            for (int f = 1; f <= 120; f++) {
                final float tMs = f * dt60 * 1000f;
                eng.step(dt60, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
                if (!ghost.active) {
                    if (ghostVis05Ms < 0f) {
                        ghostVis05Ms = tMs;
                    }
                    ghostFinishMs = tMs;
                    break;
                }
                final float prot = anchorLeft - (ghost.cx[0] - ghost.half[0]);
                if (ghostVis05Ms < 0f && prot <= 0.05f * restProt) {
                    ghostVis05Ms = tMs;
                }
                assertTrue("ghost icon must fade monotonically (prev=" + prevAlpha + ", cur=" + ghost.drawAlpha + ")",
                        ghost.drawAlpha <= prevAlpha + 1e-4f);
                maxGhostStep60 = Math.max(maxGhostStep60, prevAlpha - ghost.drawAlpha);
                prevAlpha = ghost.drawAlpha;
            }
            assertTrue("ghost must finish cleanly on gap=" + gapDp + "dp", ghostFinishMs > 0f);
            assertTrue("ghost icon fade must be smooth (max60fpsStep=" + maxGhostStep60 + ")", maxGhostStep60 <= 0.36f);
            final float ratio = ghostVis05Ms / emergeVis95Ms;
            assertTrue("emerge (" + emergeVis95Ms + "ms) vs ghost (" + ghostVis05Ms + "ms) ratio must be in [0.70, 1.25] on gap="
                    + gapDp + "dp, got " + ratio, ratio >= 0.70f && ratio <= 1.25f);

            // --- Mid-flight 86 -> 87 -> 86 -> 87 reversal on exact same rail: < 1px jump! ---
            eng.syncRightItems(afterKeys, afterCx, y5, h5, 5, true, LiquidGlassPreset.IOS_EXACT.matchScale);
            for (int f = 0; f < 12; f++) {
                eng.step(dt120, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            }
            final float cxBeforeReverse = eng.slots[eng.findSlot("copy")].cx[0];
            eng.syncRightItems(beforeKeys, beforeCx, y4, h4, 4, true, LiquidGlassPreset.IOS_EXACT.matchScale);
            eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            assertEquals("emerge->ghost reversal must preserve cx with 0px jump",
                    cxBeforeReverse, eng.slots[eng.findSlot("copy")].cx[0], 1.0f);
            for (int f = 0; f < 6; f++) {
                eng.step(dt120, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            }
            final float cxBeforeRevive = eng.slots[eng.findSlot("copy")].cx[0];
            eng.syncRightItems(afterKeys, afterCx, y5, h5, 5, true, LiquidGlassPreset.IOS_EXACT.matchScale);
            eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            assertEquals("ghost->live same-rail revival must preserve cx with 0px jump",
                    cxBeforeRevive, eng.slots[eng.findSlot("copy")].cx[0], 1.0f);
        }

        // --- Zero-survivor ghost (anchor == null) must materialize out cleanly to completion ---
        final HeaderGlassMorphLogic.ActionModeEngine engNull = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult resNull =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();
        engNull.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
        engNull.syncRightItems(new Object[]{"solo"}, new float[]{200f * density}, new float[]{cy},
                new float[]{half}, 1, false, LiquidGlassPreset.IOS_EXACT.matchScale);
        engNull.syncRightItems(new Object[0], new float[0], new float[0], new float[0],
                0, true, LiquidGlassPreset.IOS_EXACT.matchScale);
        assertTrue(engNull.slots[engNull.findSlot("solo")].ghost);
        assertNull(engNull.slots[engNull.findSlot("solo")].ghostAnchorKey);
        for (int f = 0; f < 180; f++) {
            engNull.step(dt120, smoothPx, LiquidGlassPreset.IOS_EXACT, resNull);
            if (!resNull.alive) {
                break;
            }
        }
        assertEquals("anchor==null ghost must clear cleanly", -1, engNull.findSlot("solo"));
        assertFalse(engNull.isAnimating());
    }

    @Test
    public void absentAnchorStaggerSeparatesNormalHeaderAndRightButtonsOnOpenAndClose() {
        final float density = 3f, half = 23f * density, cy = 28f * density;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

        // 1. The header is gone before the buttons start, the same way both ways
        assertEquals(1f, HeaderGlassMorphLogic.normalHeaderFadeOut(0f), 1e-5f);
        assertEquals(0.5f, HeaderGlassMorphLogic.normalHeaderFadeOut(0.15f), 1e-5f);
        assertEquals(0f, HeaderGlassMorphLogic.normalHeaderFadeOut(0.30f), 1e-5f);
        assertEquals(0f, HeaderGlassMorphLogic.absentAnchorPhase(0.30f), 1e-5f);
        assertEquals(0.5f, HeaderGlassMorphLogic.absentAnchorPhase(0.65f), 1e-5f);
        assertEquals(1f, HeaderGlassMorphLogic.absentAnchorPhase(1f), 1e-5f);

        // 2. Full absent-anchor Action Mode open + close simulation (ChatActivity 5 buttons)
        eng.requestOpen(true, true, false, 0f, 0f, 0f, 0f);
        final Object[] keys = {"reply", "edit", "forward", "delete", "other"};
        final float[] cx = {120f * density, 174f * density, 228f * density, 282f * density, 336f * density};
        final float[] y5 = {cy, cy, cy, cy, cy};
        final float[] h5 = {half, half, half, half, half};
        eng.syncRightItems(keys, cx, y5, h5, 5, false, LiquidGlassPreset.IOS_EXACT.matchScale);

        for (int f = 1; f <= 300; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            final float t = eng.factor();
            if (eng.fanActive && t <= 0.30f) {
                for (Object k : keys) {
                    final HeaderGlassMorphLogic.AmSlot s = eng.slots[eng.findSlot(k)];
                    assertEquals("open t<=0.30 must keep button " + k + " hidden while header clears", 0f, s.p[0], 1e-5f);
                    assertEquals("open t<=0.30 must keep icon " + k + " at 0 alpha", 0f, s.drawAlpha, 1e-5f);
                }
            }
            if (res.reachedOpen) {
                break;
            }
        }
        assertFalse(eng.fanActive);
        for (Object k : keys) {
            assertEquals(1f, eng.slots[eng.findSlot(k)].drawAlpha, 1e-5f);
        }

        // Close: ZERO overlap between right buttons (1.0 -> 0.30) and returning header (0.30 -> 0.0)!
        assertTrue(eng.requestClose(true));
        for (int f = 1; f <= 300; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            if (res.reachedClose) {
                break;
            }
            final float t = eng.factor();
            final float hdrAlpha = HeaderGlassMorphLogic.normalHeaderFadeOut(t);
            float maxBtnAlpha = 0f;
            float maxBtnP = 0f;
            for (Object k : keys) {
                final int idx = eng.findSlot(k);
                if (idx >= 0) {
                    maxBtnAlpha = Math.max(maxBtnAlpha, eng.slots[idx].drawAlpha);
                    maxBtnP = Math.max(maxBtnP, eng.slots[idx].p[0]);
                }
            }
            assertTrue("close must NEVER overlap returning header (hdr=" + hdrAlpha + ") with right buttons (btn="
                    + maxBtnAlpha + ", p=" + maxBtnP + ") at t=" + t,
                    hdrAlpha <= 1e-5f || (maxBtnAlpha <= 1e-5f && maxBtnP <= 1e-5f));
        }
        assertFalse(eng.fanActive);
        assertEquals(0f, eng.factor(), 1e-5f);
    }

    @Test
    public void replacedSwapBreathesGlassAppliesOpposingIconScaleAndOpticalBlurAndSettlesToZeroBlur() {
        final float density = 3f, half = 23f * density, cy = 28f * density;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final float pitch = 54f * density;
        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

        final Object[] k1 = {"reply", "edit", "forward", "delete", "other"};
        final float[] x1 = {120f * density, 120f * density + pitch, 120f * density + 2f * pitch,
                120f * density + 3f * pitch, 120f * density + 4f * pitch};
        final float[] y5 = {cy, cy, cy, cy, cy};
        final float[] h5 = {half, half, half, half, half};
        eng.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
        eng.syncRightItems(k1, x1, y5, h5, 5, false, LiquidGlassPreset.IOS_EXACT.matchScale);

        // Simultaneous dual replacedSwap: [reply, edit] -> [selectBetween, copy]
        final Object[] k2 = {"selectBetween", "copy", "forward", "delete", "other"};
        assertTrue(eng.syncRightItems(k2, x1, y5, h5, 5, true, LiquidGlassPreset.IOS_EXACT.matchScale));
        eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);

        final HeaderGlassMorphLogic.AmSlot sb = eng.slots[eng.findSlot("selectBetween")];
        final HeaderGlassMorphLogic.AmSlot copy = eng.slots[eng.findSlot("copy")];
        assertTrue(sb.replacedSwap && copy.replacedSwap);
        assertEquals("Frame 0 incoming icon scale starts at MIN_SCALE",
                HeaderGlassMorphLogic.REPLACED_ICON_MIN_SCALE, copy.drawScale, 1e-5f);
        assertEquals("Frame 0 incoming blur starts at MAX_BLUR_DP",
                HeaderGlassMorphLogic.REPLACED_ICON_MAX_BLUR_DP, copy.drawBlurDp, 1e-5f);
        assertEquals("Frame 0 outgoing blur starts razor-sharp at 0 dp",
                0f, copy.replacedOutBlurDp, 1e-5f);
        assertTrue("replacedSwap must kick subtle radial glass breath", copy.recoil[1] >= 0.8f);

        float peakRecoil = 0f;
        float peakOutBlur = 0f;
        float midInScale = -1f;
        float midOutScale = -1f;
        for (int f = 1; f <= 300; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            peakRecoil = Math.max(peakRecoil, copy.recoil[0]);
            peakOutBlur = Math.max(peakOutBlur, copy.replacedOutBlurDp);
            if (midInScale < 0f && copy.p[0] >= 0.25f) {
                midInScale = copy.drawScale;
                midOutScale = HeaderGlassMorphLogic.replacedOutgoingIconScale(copy.p[0]);
            }
            if (!res.alive) {
                break;
            }
        }
        assertTrue("glass pill breath peak must be subtle (+1.5%..+3.2%), got +" + (peakRecoil * 100f) + "%",
                peakRecoil >= 0.015f && peakRecoil <= 0.032f);
        assertTrue("outgoing icon must optically defocus (>= 2.0 dp) before vanishing, got " + peakOutBlur,
                peakOutBlur >= 2.0f);
        assertTrue("mid-crossover scales must meet smoothly between MIN_SCALE and 1.0 (in=" + midInScale
                + ", out=" + midOutScale + ")", midInScale > 0.83f && midInScale < 0.96f
                && midOutScale > 0.83f && midOutScale < 0.96f);
        assertEquals("incoming blur must settle to exact 0 dp", 0f, copy.drawBlurDp, 1e-5f);
        assertEquals("outgoing blur must settle to exact 0 dp", 0f, copy.replacedOutBlurDp, 1e-5f);
        assertEquals("incoming scale must settle to exact 1.0", 1f, copy.drawScale, 1e-5f);
        assertEquals("glass breath recoil must settle to exact 0 with zero vsync spin", 0f, copy.recoil[0], 1e-5f);
        assertFalse(eng.isAnimating());
    }

    @Test
    public void sandboxMatchedDynamicTempoGivesReadableLiquidWaistAndSymmetricDuration() {
        final float density = 2.75f;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final float half = 23f * density, cy = 28f * density;
        final float dt120 = 1f / 120f;
        final float pitch = (46f + 6f) * density;

        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

        final Object[] beforeKeys = {"selectBetween", "forward", "delete", "other"};
        final float[] beforeCx = {100f * density + pitch, 100f * density + 2f * pitch,
                100f * density + 3f * pitch, 100f * density + 4f * pitch};
        final float[] y4 = {cy, cy, cy, cy};
        final float[] h4 = {half, half, half, half};
        eng.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
        eng.syncRightItems(beforeKeys, beforeCx, y4, h4, 4, false, LiquidGlassPreset.IOS_EXACT.matchScale);

        final float anchorLeft = (100f * density + 2f * pitch) - half;
        final float copyRestCx = 100f * density + pitch;
        final float restProt = anchorLeft - (copyRestCx - half);

        final Object[] afterKeys = {"selectBetween", "copy", "forward", "delete", "other"};
        final float[] afterCx = {100f * density, copyRestCx, 100f * density + 2f * pitch,
                100f * density + 3f * pitch, 100f * density + 4f * pitch};
        final float[] y5 = {cy, cy, cy, cy, cy};
        final float[] h5 = {half, half, half, half, half};
        eng.syncRightItems(afterKeys, afterCx, y5, h5, 5, true, LiquidGlassPreset.IOS_EXACT.matchScale);
        eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);

        final HeaderGlassMorphLogic.AmSlot copy = eng.slots[eng.findSlot("copy")];
        final HeaderGlassMorphLogic.AmSlot fwd = eng.slots[eng.findSlot("forward")];
        float emerge95Ms = -1f;
        int daylightNeckFrames = 0;
        for (int f = 1; f <= 300; f++) {
            final float tMs = f * dt120 * 1000f;
            eng.step(dt120, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            final boolean merged = eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER);
            final float prot = anchorLeft - (copy.cx[0] - copy.half[0]);
            if (emerge95Ms < 0f && prot >= 0.95f * restProt) {
                emerge95Ms = tMs;
            }
            if (merged && GlassMorphMath.edgeGap(copy.rect, fwd.rect) > 0f && eng.packRightMaxK > GlassMorphMath.MERGE_EXIT_K_PX) {
                daylightNeckFrames++;
            }
            if (!res.alive) {
                break;
            }
        }
        final float daylightNeckMs = daylightNeckFrames * dt120 * 1000f;
        assertTrue("emerge must take the 170 ms of the preset spring, got " + emerge95Ms + " ms",
                emerge95Ms >= 140f && emerge95Ms <= 200f);
        assertTrue("open-daylight concave neck must remain legible >= 33 ms on 6dp row, got " + daylightNeckMs + " ms",
                daylightNeckMs >= 33f);
    }

    @Test
    public void simultaneousMiddleSlotHideAndOuterAddKeepsMonotonicOrderWithoutCrossOrWobble() {
        final float density = 3f, half = 23f * density, cy = 28f * density;
        final float pitch = 54f * density;
        final float smoothPx = LiquidGlassPreset.IOS_EXACT.smoothness * density;
        final float[] x5 = {120f * density, 120f * density + pitch, 120f * density + 2f * pitch,
                120f * density + 3f * pitch, 120f * density + 4f * pitch};
        final float[] y5 = {cy, cy, cy, cy, cy};
        final float[] h5 = {half, half, half, half, half};

        final Object[] onePhoto = {"copy", "snapshot", "forward", "delete", "translate"};
        final Object[] twoMsgs = {"selectBetween", "copy", "forward", "delete", "translate"};

        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res =
                new HeaderGlassMorphLogic.ActionModeEngine.StepResult();

        eng.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
        eng.syncRightItems(onePhoto, x5, y5, h5, 5, false, LiquidGlassPreset.IOS_EXACT.matchScale);

        // Case A (1 -> 2): snapshot hides between copy and forward while selectBetween emerges on the left
        assertTrue(eng.syncRightItems(twoMsgs, x5, y5, h5, 5, true, LiquidGlassPreset.IOS_EXACT.matchScale));
        eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);

        final HeaderGlassMorphLogic.AmSlot sel = eng.slots[eng.findSlot("selectBetween")];
        final HeaderGlassMorphLogic.AmSlot copy = eng.slots[eng.findSlot("copy")];
        final HeaderGlassMorphLogic.AmSlot snap = eng.slots[eng.findSlot("snapshot")];
        final HeaderGlassMorphLogic.AmSlot fwd = eng.slots[eng.findSlot("forward")];
        assertTrue("snapshot must become absorbing ghost", snap.ghost);
        assertEquals("copy must hold exact pre-layout x0 on Frame 0", x5[0], copy.cx[0], 1e-2f);
        assertEquals("selectBetween must seed at live copy x0, NOT inside snapshot x1", x5[0], sel.cx[0], 1e-2f);
        assertEquals("copy", sel.emergeAnchorKey);

        for (int f = 1; f <= 240; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER);
            assertTrue("copy must not overshoot by more than its spring (f=" + f + ")", copy.cx[0] <= x5[1] + 0.05f * pitch);
            assertTrue("selectBetween must never cross right of copy (f=" + f + ": sel=" + sel.cx[0]
                    + ", copy=" + copy.cx[0] + ")", sel.cx[0] <= copy.cx[0] + 0.5f);
            if (snap.active && snap.ghost) {
                assertTrue("copy must stay left of absorbing snapshot ghost (f=" + f + ")",
                        copy.cx[0] < snap.cx[0]);
            }
            assertTrue("selectBetween must stay left of forward", sel.cx[0] < fwd.cx[0]);
            if (!res.alive) {
                break;
            }
        }
        assertEquals(x5[0], sel.cx[0], 1e-2f);
        assertEquals(x5[1], copy.cx[0], 1e-2f);
        assertEquals(-1, eng.findSlot("snapshot"));
        assertFalse(eng.isAnimating());

        // Case B (2 -> 1): selectBetween hides while snapshot re-emerges between copy and forward
        assertTrue(eng.syncRightItems(onePhoto, x5, y5, h5, 5, true, LiquidGlassPreset.IOS_EXACT.matchScale));
        eng.step(0f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);

        final HeaderGlassMorphLogic.AmSlot selGhost = eng.slots[eng.findSlot("selectBetween")];
        final HeaderGlassMorphLogic.AmSlot snapNew = eng.slots[eng.findSlot("snapshot")];
        assertTrue("selectBetween must become absorbing ghost", selGhost.ghost);
        assertEquals("copy must hold exact pre-layout x1 on Frame 0", x5[1], copy.cx[0], 1e-2f);
        assertEquals("selectBetween ghost must start at x0", x5[0], selGhost.cx[0], 1e-2f);

        for (int f = 1; f <= 240; f++) {
            eng.step(1f / 120f, smoothPx, LiquidGlassPreset.IOS_EXACT, res);
            assertTrue("copy must not overshoot by more than its spring (f=" + f + ")", copy.cx[0] >= x5[0] - 0.05f * pitch);
            if (selGhost.active && selGhost.ghost) {
                assertEquals("ghost shrinking under sliding copy must stay at x0 (zero lateral wobble)",
                        x5[0], selGhost.cx[0], 0.5f);
            }
            assertTrue("snapshot must stay between copy and forward",
                    snapNew.cx[0] >= copy.cx[0] - 1f && snapNew.cx[0] <= fwd.cx[0] + 1f);
            if (!res.alive) {
                break;
            }
        }
        assertEquals(x5[0], copy.cx[0], 1e-2f);
        assertEquals(x5[1], snapNew.cx[0], 1e-2f);
        assertEquals(-1, eng.findSlot("selectBetween"));
        assertFalse(eng.isAnimating());
    }

    private static final LiquidGlassPreset PRESET = LiquidGlassPreset.IOS_EXACT;

    private static float[] packedRect(HeaderGlassMorphLogic.ActionModeEngine eng, int i) {
        final int o = i * HeaderGlassMorphLogic.MERGE_STRIDE_EXT;
        return new float[]{eng.packRightShapes[o], eng.packRightShapes[o + 1], eng.packRightShapes[o + 2], eng.packRightShapes[o + 3]};
    }

    private static boolean overlapInSight(float[] a, float[] b, float[] anchor) {
        return GlassMorphMath.edgeGap(a, b) <= 0f
                && !GlassMorphMath.isContainedIn(a, b) && !GlassMorphMath.isContainedIn(b, a)
                && !(GlassMorphMath.isContainedIn(a, anchor) && GlassMorphMath.isContainedIn(b, anchor));
    }

    /** A settled bar of {@code n} buttons, 56dp apart, the last one at 500dp. */
    private static HeaderGlassMorphLogic.ActionModeEngine settledBar(Object[] keys, float[] cx, float[] cy, float[] half) {
        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        eng.requestOpen(false, true, false, 0f, 0f, 0f, 0f);
        eng.syncRightItems(keys, cx, cy, half, keys.length, false, PRESET.matchScale);
        return eng;
    }

    private static float[] filled(int n, float value) {
        final float[] out = new float[n];
        java.util.Arrays.fill(out, value);
        return out;
    }

    private static float[] row(int n, float density) {
        final float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            out[i] = (500f - 56f * (n - 1 - i)) * density;
        }
        return out;
    }

    @Test
    public void fanNeckNeverBreaksWhileNeighboursOverlap() {
        final float density = 2.9125f, half = 23f * density, cy = 28f * density, smoothPx = PRESET.smoothness * density;
        final Object[] keys = {"a", "b", "c", "d", "e", "f"};
        final int n = keys.length;
        final float[] cx = row(n, density);
        final float ax = cx[n - 1];
        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res = new HeaderGlassMorphLogic.ActionModeEngine.StepResult();
        eng.requestOpen(true, true, true, ax - half, cy - half, ax + half, cy + half);
        eng.syncRightItems(keys, cx, filled(n, cy), filled(n, half), n, false, PRESET.matchScale);
        for (int phase = 0; phase < 2; phase++) {
            float minNeck = Float.MAX_VALUE;
            for (int f = 0; f < 300; f++) {
                eng.step(1f / 120f, smoothPx, PRESET, res);
                if (res.reachedOpen || res.reachedClose) {
                    break;
                }
                final boolean merged = eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER);
                final float[] anchor = eng.slots[eng.findSlot("f")].rect;
                for (int i = 0; i < n; i++) {
                    for (int j = i + 1; j < n; j++) {
                        if (overlapInSight(eng.slots[eng.findSlot(keys[i])].rect, eng.slots[eng.findSlot(keys[j])].rect, anchor)) {
                            assertTrue("overlapping drops must share one glass", merged);
                        }
                        // about to part, or just met: a notch between two circles shows most here
                        if (merged && overlapInSight(packedRect(eng, i), packedRect(eng, j), anchor)
                                && GlassMorphMath.edgeGap(packedRect(eng, i), packedRect(eng, j)) > -8f * density) {
                            minNeck = Math.min(minNeck, Math.min(eng.packRightK[i], eng.packRightK[j]));
                        }
                    }
                }
            }
            assertTrue((phase == 0 ? "open" : "close") + ": touching drops need a neck, lowest radius " + minNeck / density + "dp",
                    minNeck >= 3f * density && minNeck < Float.MAX_VALUE);
            if (phase == 0) {
                assertTrue(res.reachedOpen);
                assertTrue(eng.requestClose(true));
            }
        }
        assertTrue(res.reachedClose);
    }

    @Test
    public void singleDropRunsOnThePresetSpring() {
        final float density = 3f, half = 23f * density, cy = 28f * density, smoothPx = PRESET.smoothness * density, dt = 1f / 120f;
        final float[] cx = row(4, density);
        final HeaderGlassMorphLogic.ActionModeEngine eng = settledBar(new Object[]{"forward", "delete", "other"},
                new float[]{cx[1], cx[2], cx[3]}, filled(3, cy), filled(3, half));
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res = new HeaderGlassMorphLogic.ActionModeEngine.StepResult();
        eng.syncRightItems(new Object[]{"copy", "forward", "delete", "other"}, cx, filled(4, cy), filled(4, half), 4, true, PRESET.matchScale);
        final HeaderGlassMorphLogic.AmSlot copy = eng.slots[eng.findSlot("copy")];
        final HeaderGlassMorphLogic.AmSlot forward = eng.slots[eng.findSlot("forward")];
        assertEquals("the neighbour swells as the drop buds", GlassMorphMath.RECOIL_BUD_KICK, forward.recoil[1], 1e-4f);
        final float seedCx = copy.cx[0], seedHalf = copy.half[0];
        assertEquals(half * PRESET.matchScale, seedHalf, 1e-3f);

        final float[] p = new float[2];
        float peak = 0f;
        boolean pinched = false;
        for (int f = 0; f < 300; f++) {
            eng.step(dt, smoothPx, PRESET, res);
            GlassMorphMath.springStep(p, 0, 1f, PRESET.stiffness, PRESET.damping, dt);
            assertEquals("centre at frame " + f, GlassMorphMath.lerp(seedCx, cx[0], p[0]), copy.cx[0], 0.3f);
            assertEquals("size at frame " + f, GlassMorphMath.lerp(seedHalf, half, p[0]), copy.half[0], 0.3f);
            peak = Math.max(peak, copy.half[0] / half);
            final float before = copy.recoil[1];
            eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER);
            if (copy.recoil[1] != before) {
                assertFalse("the neck breaks once", pinched);
                assertEquals(GlassMorphMath.RECOIL_PINCH_KICK, copy.recoil[1] - before, 1e-3f);
                pinched = true;
            }
            if (!res.alive) {
                break;
            }
        }
        assertFalse(eng.isAnimating());
        assertTrue("the drop must overshoot like in the sandbox, peak " + peak, peak > 1.015f);
        assertTrue("the neck must break with a kick", pinched);
    }

    @Test
    public void ghostRunsOnThePresetSpringAndKicksItsNeighbour() {
        final float density = 3f, half = 23f * density, cy = 28f * density, smoothPx = PRESET.smoothness * density, dt = 1f / 120f;
        final float[] cx = row(4, density);
        final HeaderGlassMorphLogic.ActionModeEngine eng = settledBar(new Object[]{"copy", "forward", "delete", "other"},
                cx, filled(4, cy), filled(4, half));
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res = new HeaderGlassMorphLogic.ActionModeEngine.StepResult();
        eng.syncRightItems(new Object[]{"forward", "delete", "other"},
                new float[]{cx[1], cx[2], cx[3]}, filled(3, cy), filled(3, half), 3, true, PRESET.matchScale);
        final HeaderGlassMorphLogic.AmSlot copy = eng.slots[eng.findSlot("copy")];
        final HeaderGlassMorphLogic.AmSlot forward = eng.slots[eng.findSlot("forward")];
        final float[] p = {1f, 0f};
        int frames = 0;
        while (copy.active && frames++ < 60) {
            eng.step(dt, smoothPx, PRESET, res);
            eng.packRightCluster(smoothPx, density, 11f, HeaderGlassMorphLogic.ROLE_HEADER);
            GlassMorphMath.springStep(p, 0, 0f, PRESET.stiffness, PRESET.damping, dt);
            if (copy.active) {
                assertEquals("centre at frame " + frames, GlassMorphMath.lerp(cx[1], cx[0], p[0]), copy.cx[0], 0.5f);
                assertEquals("size at frame " + frames, GlassMorphMath.lerp(half * PRESET.matchScale, half, p[0]), copy.half[0], 0.5f);
            }
        }
        assertTrue("the drop must be gone within 0.2 s, took " + frames + " frames", frames <= 24);
        assertEquals("the neighbour swallows it with a kick", GlassMorphMath.RECOIL_COALESCE_KICK, forward.recoil[1], 1e-4f);
    }

    @Test
    public void fanAnchorBudsAndItsGlassBreathes() {
        final float density = 3f, half = 23f * density, cy = 28f * density, smoothPx = PRESET.smoothness * density;
        final float[] cx = row(3, density);
        final HeaderGlassMorphLogic.ActionModeEngine eng = new HeaderGlassMorphLogic.ActionModeEngine();
        final HeaderGlassMorphLogic.ActionModeEngine.StepResult res = new HeaderGlassMorphLogic.ActionModeEngine.StepResult();
        eng.requestOpen(true, true, true, cx[2] - half, cy - half, cx[2] + half, cy + half);
        eng.syncRightItems(new Object[]{"a", "b", "other"}, cx, filled(3, cy), filled(3, half), 3, false, PRESET.matchScale);
        final HeaderGlassMorphLogic.AmSlot anchor = eng.slots[eng.findSlot("other")];
        assertEquals(GlassMorphMath.RECOIL_BUD_KICK, anchor.recoil[1], 1e-4f);
        float widest = 0f;
        for (int f = 0; f < 300 && !res.reachedOpen; f++) {
            eng.step(1f / 120f, smoothPx, PRESET, res);
            widest = Math.max(widest, (anchor.rect[2] - anchor.rect[0]) / (2f * half));
        }
        assertTrue("the anchor must swell by 3..4 %, got " + widest, widest > 1.02f && widest < 1.06f);
    }

    private static float pitchDp(float widthDp, int items, float itemDp, float density) {
        final int item = (int) Math.ceil(itemDp * density);
        return (item + 2 * HeaderGlassMorphLogic.actionModeItemMarginPx(
                (int) Math.ceil(widthDp * density), items, items * item, density)) / density;
    }

    @Test
    public void buttonPitchLeavesTheSandboxGap() {
        for (float density : new float[]{2.625f, 2.9125f, 3f}) {
            for (float itemDp : new float[]{48f, 54f}) {
                assertEquals("phone, " + itemDp, 56f, pitchDp(411f, 5, itemDp, density), 1f);
                assertEquals("tablet, " + itemDp, 56f, pitchDp(549f, 6, itemDp, density), 1f);
                assertTrue("393dp, " + itemDp, pitchDp(393f, 5, itemDp, density) >= 51.5f);
                assertTrue("360dp, " + itemDp, pitchDp(360f, 5, itemDp, density) >= 44.5f);
            }
        }
    }
}
