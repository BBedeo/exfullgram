package app.exteraless.appearance.morph;

/**
 * The physics and optics of a {@link GlassMorphScene}, immutable: the sandbox makes a new one for its sliders.
 * The optics are multipliers of the glass's own (1 = as the glass draws without the engine), so the centre stays the
 * glass the user already knows; refraction and the glint live at the rim only, as in the shader.
 */
public final class LiquidGlassPreset {

    public final String name;
    /** The transition spring: stiffness, damping ratio. */
    public final float stiffness, damping;
    /** The union radius of the drops halfway through a morph, dp; 0 keeps them apart. */
    public final float smoothness;
    /** The size a matched drop starts from and goes back to, of its own. */
    public final float matchScale;
    /** Lens band, refraction, glint and tint against the glass's own. */
    public final float band, refraction, specular, tint;
    /** Chromatic aberration at the bending rim, 0 for none. */
    public final float chroma;
    /** The blur the content materializes from, dp. */
    public final float blur;

    public LiquidGlassPreset(String name, float stiffness, float damping, float smoothness, float matchScale,
                             float band, float refraction, float specular, float tint, float chroma, float blur) {
        this.name = name;
        this.stiffness = stiffness;
        this.damping = damping;
        this.smoothness = smoothness;
        this.matchScale = matchScale;
        this.band = band;
        this.refraction = refraction;
        this.specular = specular;
        this.tint = tint;
        this.chroma = chroma;
        this.blur = blur;
    }

    /** iOS 27: spring 0.416 s with bounce 0.25, platter smoothness 12, matched scale 0.2, blur 10; the glass as is. */
    public static final LiquidGlassPreset IOS_EXACT = new LiquidGlassPreset("iOS Exact",
            GlassMorphMath.stiffness(0.416f), GlassMorphMath.dampingRatio(0.25f), 12f, 0.2f,
            1f, 1f, 1f, 1f, 0f, 10f);
    /** Wobblier and stickier: the bridge holds longer. */
    public static final LiquidGlassPreset LIQUID_SOAP = new LiquidGlassPreset("Liquid Soap",
            GlassMorphMath.stiffness(0.5f), GlassMorphMath.dampingRatio(0.4f), 18f, 0.2f,
            1f, 1f, 1f, 1f, 0f, 10f);
    /** Slower, without a bounce. */
    public static final LiquidGlassPreset SOFT = new LiquidGlassPreset("Soft",
            GlassMorphMath.stiffness(0.55f), GlassMorphMath.dampingRatio(0.1f), 14f, 0.3f,
            1f, 1f, 1f, 1f, 0f, 8f);
    /** Quick and short: a small bridge. */
    public static final LiquidGlassPreset TIGHT = new LiquidGlassPreset("Tight",
            GlassMorphMath.stiffness(0.33f), GlassMorphMath.dampingRatio(0.18f), 8f, 0.2f,
            1f, 1f, 1f, 1f, 0f, 10f);

    public static final LiquidGlassPreset DEFAULT = IOS_EXACT;

    public static final LiquidGlassPreset[] ALL = {IOS_EXACT, LIQUID_SOAP, SOFT, TIGHT};

    /** The optics for the shader: the same multipliers for each role, see {@code LiquidGlassEffect.setMergeOptics}. */
    public float[] roleOptics(float[] out) {
        for (int i = 0; i < out.length / 4; i++) {
            out[i * 4] = band;
            out[i * 4 + 1] = refraction;
            out[i * 4 + 2] = specular;
            out[i * 4 + 3] = tint;
        }
        return out;
    }

    /** The glass draws as without the engine: the shader can skip the roles. */
    public boolean opticsAsIs() {
        return band == 1f && refraction == 1f && specular == 1f && tint == 1f;
    }
}
