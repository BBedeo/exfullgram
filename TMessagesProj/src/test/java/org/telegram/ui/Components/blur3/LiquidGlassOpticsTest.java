package org.telegram.ui.Components.blur3;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public class LiquidGlassOpticsTest {

    @Test
    public void defaultRoleOpticsMatchesEngineBendAndPillBendRatios() {
        final float[] out = new float[LiquidGlassOptics.MERGE_ROLES * 4];
        assertSame(out, LiquidGlassOptics.fillDefaultRoleOptics(out));

        for (int role : new int[]{LiquidGlassOptics.PANEL, LiquidGlassOptics.FLOATING, LiquidGlassOptics.MENU}) {
            final int o = role * 4;
            assertEquals("band for role " + role, 1f, out[o], 1e-6f);
            assertEquals("refraction for role " + role, 1f, out[o + 1], 1e-6f);
            assertEquals("highlight for role " + role, 1f, out[o + 2], 1e-6f);
            assertEquals("tint for role " + role, 1f, out[o + 3], 1e-6f);
        }

        final int po = LiquidGlassOptics.PILL * 4;
        assertEquals(1f, out[po], 1e-6f);
        assertEquals(LiquidGlassOptics.PILL_BEND_RATIO, out[po + 1], 1e-6f);
        assertEquals(1f, out[po + 2], 1e-6f);
        assertEquals(1f, out[po + 3], 1e-6f);

        for (float s : new float[]{0.5f, 1.0f, 1.6f, 2.0f}) {
            assertEquals(LiquidGlassOptics.pillBend(s), LiquidGlassOptics.bend(s) * out[po + 1], 1e-5f);
        }
    }

    @Test
    public void fillRoleOpticsComposesMultipliersAndGuardsBadInputs() {
        assertNull(LiquidGlassOptics.fillDefaultRoleOptics(null));
        final float[] shortBuf = new float[2];
        assertSame(shortBuf, LiquidGlassOptics.fillDefaultRoleOptics(shortBuf));

        final float[] out = new float[16];
        LiquidGlassOptics.fillRoleOptics(out, 1.2f, 0.9f, 1.1f, 0.8f);
        assertEquals(1.2f, out[LiquidGlassOptics.FLOATING * 4], 1e-6f);
        assertEquals(0.9f, out[LiquidGlassOptics.FLOATING * 4 + 1], 1e-6f);
        assertEquals(0.9f * LiquidGlassOptics.PILL_BEND_RATIO, out[LiquidGlassOptics.PILL * 4 + 1], 1e-6f);
        assertEquals(1.1f, out[LiquidGlassOptics.PILL * 4 + 2], 1e-6f);
        assertEquals(0.8f, out[LiquidGlassOptics.PILL * 4 + 3], 1e-6f);

        LiquidGlassOptics.fillRoleOptics(out, Float.NaN, -2f, Float.POSITIVE_INFINITY, 0f);
        for (float v : out) {
            assertEquals(0f, v, 1e-6f);
        }
    }
}
