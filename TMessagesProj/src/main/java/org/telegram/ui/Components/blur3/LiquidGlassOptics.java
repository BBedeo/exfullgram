package org.telegram.ui.Components.blur3;

/**
 * The numbers of the single Liquid Glass lens: the band from the shape's size, one bend for every shape.
 * No Android classes: scripts/check_liquid_glass_engine.py compiles and runs it.
 */
public final class LiquidGlassOptics {

    public static final int PANEL = 0, FLOATING = 1, PILL = 2, MENU = 3;
    public static final int MERGE_ROLES = 4;
    /** Ratio of wide-pill refraction to panel/floating bend, matching {@link #pillBend(float)}. */
    public static final float PILL_BEND_RATIO = 0.28f;

    private LiquidGlassOptics() {
    }

    public static int role(boolean pill, boolean header) {
        return pill ? PILL : header ? FLOATING : PANEL;
    }

    /** Width of the bent band, px. Capped at 15dp for B1 iOS-26 perimeter balance. */
    public static float bevel(float minSidePx, float density, int thicknessSettingDp) {
        final float width = Math.max(6f, Math.min(15f, minSidePx / density * 0.18f * thicknessSettingDp / 11f)) * density;
        return Math.max(Math.min(width, 0.45f * minSidePx), 1f);
    }

    /** Shift at the very edge in widths of the band: 1.75 at default settings (B1 preset). */
    public static float bend(float strengthScale) {
        return Math.max(0f, Math.min(3.5f, 1.75f * strengthScale));
    }

    /** Bottom capsule pill shift scaled proportionally so it stays within meniscus bounds. */
    public static float pillBend(float strengthScale) {
        return PILL_BEND_RATIO * bend(strengthScale);
    }

    /**
     * Fills a 16-float {@code roleOptics} table ({@code 4 roles × (band, refraction, highlight, tint)}) matching
     * {@link #bend(float)} for {@link #PANEL}/{@link #FLOATING}/{@link #MENU} and {@link #pillBend(float)} for
     * {@link #PILL} so mixed circular + wide-pill merges keep wide-pill text undistorted. Homogeneous
     * {@code FLOATING + FLOATING} clusters remain exact 1:1 with {@code rolesOn = 0} ({@code setMergeOptics(null, 0f)}).
     */
    public static float[] fillDefaultRoleOptics(float[] out) {
        return fillRoleOptics(out, 1f, 1f, 1f, 1f);
    }

    /** Composes per-role defaults with preset multipliers ({@code band, refraction, highlight, tint}). */
    public static float[] fillRoleOptics(float[] out, float band, float refraction, float highlight, float tint) {
        if (out == null || out.length < 4) {
            return out;
        }
        final float b = Float.isFinite(band) && band > 0f ? band : 0f;
        final float r = Float.isFinite(refraction) && refraction > 0f ? refraction : 0f;
        final float h = Float.isFinite(highlight) && highlight > 0f ? highlight : 0f;
        final float t = Float.isFinite(tint) && tint > 0f ? tint : 0f;
        final int roles = Math.min(MERGE_ROLES, out.length / 4);
        for (int role = 0; role < roles; role++) {
            final int o = role * 4;
            out[o] = b;
            out[o + 1] = role == PILL ? r * PILL_BEND_RATIO : r;
            out[o + 2] = h;
            out[o + 3] = t;
        }
        return out;
    }

    public static float saturation(int role) {
        return role == PILL ? 1.2f : 1f;
    }

    /** The shader antialiases the edge itself, as the lens of the headers did. */
    public static float coverage(int role) {
        return role == FLOATING ? 1f : 0f;
    }

    /** The tide of the bottom capsule. */
    public static float flow(int role) {
        return role == PILL ? 1f : 0f;
    }
}
