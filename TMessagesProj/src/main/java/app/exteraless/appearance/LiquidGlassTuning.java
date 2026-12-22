package app.exteraless.appearance;

import android.os.Build;
import android.graphics.Color;
import org.telegram.messenger.LiteMode;

/** Central opt-in policy for Telegram's native glass renderer, never a fake overlay. */
public final class LiquidGlassTuning {
    private LiquidGlassTuning() {}

    /** True only when pausing Liquid Glass in Power Saving is enabled and Power Saving is active. */
    public static boolean isPowerSaverBlocking() {
        return AppearanceConfig.liquidGlassRespectsPowerSaver() && LiteMode.isPowerSaverApplied();
    }

    /** Blurred fallback from Android 12; shader refraction on Android 13+. */
    public static boolean isActive() {
        return AppearanceConfig.universalLiquidGlass()
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && !isPowerSaverBlocking();
    }

    /** Any glass, Telegram's own or ours: ours may stay on while Power Saving masks the LiteMode flag. */
    public static boolean isGlassOn() {
        return LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS) || isActive();
    }

    /** The effective style participates in GlassEngine's invalidation state. */
    public static int material() {
        return isActive() ? AppearanceConfig.liquidGlassMaterial() : -1;
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(v, hi));
    }

    public static boolean motionEnabled() {
        return isActive() && AppearanceConfig.liquidGlassMotion.Bool()
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !systemReduceMotion();
    }

    /** Android has no Reduce Motion flag; animator scale 0 is the system "remove animations" switch. */
    private static boolean systemReduceMotion() {
        try {
            return android.provider.Settings.Global.getFloat(
                    org.telegram.messenger.ApplicationLoader.applicationContext.getContentResolver(),
                    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (Throwable ignore) {
            return false;
        }
    }

    public static boolean adaptiveLightEnabled() {
        return isActive() && AppearanceConfig.liquidGlassAdaptive.Bool();
    }

    public static float blurScale() {
        return isActive() ? clamp(AppearanceConfig.liquidGlassBlur.Int() / 60f, 0f, 1.7f) : 1f;
    }

    public static int thicknessDp() {
        return Math.max(3, Math.min(24, AppearanceConfig.liquidGlassThickness.Int()));
    }

    /** Floating header pills need deeper bevel profiles than flat list chrome. */
    public static int thicknessDp(boolean headerLens) {
        final int base = thicknessDp();
        if (!headerLens) {
            return base;
        }
        final int bonus;
        switch (AppearanceConfig.liquidGlassMaterial()) {
            case 0: bonus = 2; break;
            case 2: bonus = 6; break;
            default: bonus = 4; break;
        }
        return Math.min(24, base + bonus);
    }

    public static float shine() {
        if (!isActive()) return 0f;
        return clamp(AppearanceConfig.liquidGlassHighlight.Int() / 100f, 0f, 1f);
    }

    /** How much wider the rim glint is than stock: 0.45 at 0, 1 at 50, 2.2 at 100. */
    public static float glintSoftness() {
        if (!isActive()) return 1f;
        final int v = Math.max(0, Math.min(100, AppearanceConfig.liquidGlassSoftness.Int()));
        return (float) Math.pow(2.2, (v - 50) / 50.0);
    }

    /** Stronger passive rim specular for floating header pills, scaling with material and Highlight. */
    public static float headerShine() {
        if (!isActive()) return 0.72f;
        final float h = shine();
        if (h <= 0.001f) return 0f;
        final float presetBias;
        switch (AppearanceConfig.liquidGlassMaterial()) {
            case 0: presetBias = 0.08f; break;
            case 2: presetBias = 0.28f; break;
            default: presetBias = 0.18f; break;
        }
        return clamp(h * (0.95f + presetBias) + presetBias * 0.65f, 0f, 1.25f);
    }

    public static float lightAngleRadians() {
        if (!isActive()) return 0f;
        float degrees = AppearanceConfig.liquidGlassLightAngle.Int();
        if (adaptiveLightEnabled()) degrees += 9f;
        return (float) Math.toRadians(degrees);
    }

    /**
     * Tint-aware adaptive material. We do not read pixels synchronously from
     * the GPU; the known theme tint is a cheap and stable lighting estimate.
     */
    public static int adaptTint(int color) {
        if (!adaptiveLightEnabled()) return color;
        float luma = (Color.red(color) * .2126f + Color.green(color) * .7152f
                + Color.blue(color) * .0722f) / 255f;
        float density = .97f + (luma - .5f) * .08f;
        return Color.argb(Math.round(clamp(Color.alpha(color) * density, 0, 255)),
                Color.red(color), Color.green(color), Color.blue(color));
    }

    public static int adaptHighlight(int color) {
        if (!isActive() || color == 0) return color;
        final int r = Color.red(color);
        final int g = Color.green(color);
        final int b = Color.blue(color);
        // Never boost bright white 2D stroke rims into chalky wireframe outlines.
        if (r > 205 && g > 205 && b > 205) {
            return 0;
        }
        float gain = clamp(.72f + shine() * .28f, 0.5f, 1.0f);
        return Color.argb(Math.round(clamp(Color.alpha(color) * gain, 0, 255)), r, g, b);
    }

    /**
     * Sanitizes 2D rim stroke colors when GPU Liquid Glass shader is driving optical edge glint:
     * preserves subtle dark shadow hairlines in light themes while eliminating white wireframe strokes.
     */
    public static int sanitizeRimStroke(int color, boolean hasGpuGlass, boolean isDark) {
        if (color == 0) return 0;
        // optional effect off: the provider's own strokes stay exactly as upstream draws them
        if (!isActive()) return color;
        final int r = Color.red(color);
        final int g = Color.green(color);
        final int b = Color.blue(color);
        final boolean isWhiteStroke = r > 205 && g > 205 && b > 205;
        if (isWhiteStroke && (isDark || hasGpuGlass)) {
            return 0;
        }
        return adaptHighlight(color);
    }

    private static float tuneTransparency(float base, float min) {
        final float factor = 1.45f - clamp(AppearanceConfig.liquidGlassTransparency.Int(), 0, 100) * .009f;
        return clamp(base * factor, min, .94f);
    }

    /** Fast bit-packed identity of the user-visible precision controls. */
    public static long settingsSignature() {
        if (!isActive()) return 0L;
        long v = AppearanceConfig.liquidGlassStrength.Int() & 255L;
        v |= (AppearanceConfig.liquidGlassBlur.Int() & 127L) << 8;
        v |= (AppearanceConfig.liquidGlassTransparency.Int() & 127L) << 15;
        v |= (AppearanceConfig.liquidGlassThickness.Int() & 31L) << 22;
        v |= (AppearanceConfig.liquidGlassHighlight.Int() & 127L) << 27;
        v |= (AppearanceConfig.liquidGlassLightAngle.Int() & 511L) << 34;
        v |= (AppearanceConfig.liquidGlassMotion.Bool() ? 1L : 0L) << 43;
        v |= (AppearanceConfig.liquidGlassAdaptive.Bool() ? 1L : 0L) << 44;
        v |= (AppearanceConfig.liquidGlassSoftness.Int() & 127L) << 45;
        return v;
    }

    /** Preserve all prior theme colors when the optional effect is disabled. */
    public static float tintAlpha(boolean dark, float original) {
        if (!isActive()) return original;
        final float base;
        switch (AppearanceConfig.liquidGlassMaterial()) {
            case 0: base = dark ? .18f : .24f; break;
            case 2: base = dark ? .34f : .40f; break;
            default: base = dark ? .26f : .32f; break;
        }
        return tuneTransparency(base, dark ? .10f : .14f);
    }

    /** Crystal-clear floating header pill tint scaled by material and Transparency slider. */
    public static float tintAlphaHeader(boolean dark, float original) {
        if (!isActive()) return original;
        final float base;
        switch (AppearanceConfig.liquidGlassMaterial()) {
            case 0: base = dark ? .10f : .16f; break;
            case 2: base = dark ? .20f : .28f; break;
            default: base = dark ? .14f : .22f; break;
        }
        return tuneTransparency(base, dark ? .06f : .12f);
    }

    /** Crystal-transparent floating menu tint matching the bottom navigation pill. */
    public static float tintAlphaMenu(boolean dark, float original) {
        if (!isActive()) return original;
        final float base;
        switch (AppearanceConfig.liquidGlassMaterial()) {
            case 0: base = dark ? .22f : .28f; break;
            case 2: base = dark ? .36f : .42f; break;
            default: base = dark ? .28f : .34f; break;
        }
        return tuneTransparency(base, dark ? .14f : .20f);
    }

    /** Translucent overlays and hints that keep text crisp over arbitrary imagery. */
    public static float tintAlphaOverlay(boolean dark, float original) {
        if (!isActive()) return original;
        return tuneTransparency(dark ? .42f : .48f, .24f);
    }

    /** Per-material multiplier for Telegram's existing refraction intensity. */
    public static float refractionScale() {
        if (!isActive()) return 1.0f;
        float preset;
        switch (AppearanceConfig.liquidGlassMaterial()) {
            case 0: preset = .72f; break;
            case 2: preset = 1.20f; break;
            default: preset = 1f; break;
        }
        return clamp(preset * AppearanceConfig.liquidGlassStrength.Int() / 75f, 0f, 2.2f);
    }

    /** Boosted Snell lens multiplier for compact floating header pills so settings are distinct. */
    public static float headerRefractionScale() {
        if (!isActive()) return 1.0f;
        final float preset;
        switch (AppearanceConfig.liquidGlassMaterial()) {
            case 0: preset = 1.25f; break;
            case 2: preset = 2.25f; break;
            default: preset = 1.72f; break;
        }
        final float s = AppearanceConfig.liquidGlassStrength.Int() / 75f;
        final float curved = s <= 1f ? s : (1f + (s - 1f) * 1.45f);
        return clamp(preset * curved, 0f, 3.6f);
    }
}
