package org.telegram.ui.Components.blur3;

import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.os.Build;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;

import java.util.Arrays;

import app.exteraless.appearance.LiquidGlassTuning;

@RequiresApi(api = 33)
public class LiquidGlassEffect {

    private final RenderNode node;
    // the arrow costs the shader a lot: a shape without it keeps the plain one
    private final RuntimeShader plainShader;
    private final boolean plainSoft;
    private RuntimeShader arrowShader;
    private RuntimeShader engineShader;
    private RuntimeShader shader;
    private final int role;
    private static Boolean engineCompiles;
    private RenderEffect effect;

    /** The effects by the phase of the node on the grid of the downsample, they keep the uniforms they were made with. */
    private RenderEffect[] effectPool;
    private float[] effectPoolCenterX;
    private float[] effectPoolCenterY;

    public LiquidGlassEffect(RenderNode node) {
        this(node, false);
    }

    /**
     * The moving navigation lens needs its own stronger optical profile.
     * Keep the original shared AGSL shader completely unchanged for every
     * other Telegram surface, including menus and chat controls.
     */
    public LiquidGlassEffect(RenderNode node, boolean elasticPillLens) {
        this(node, elasticPillLens, false);
    }

    public LiquidGlassEffect(RenderNode node, boolean elasticPillLens, boolean headerGlassLens) {
        this.node = node;
        role = LiquidGlassOptics.role(elasticPillLens, headerGlassLens);
        final int shaderRes = elasticPillLens
                ? R.raw.liquid_glass_pill_shader
                : (headerGlassLens ? R.raw.liquid_glass_header_shader : R.raw.liquid_glass_shader);
        // the plain lens has no glint to soften
        plainSoft = shaderRes != R.raw.liquid_glass_shader;
        final String code = AndroidUtilities.readRes(shaderRes);
        shader = plainShader = new RuntimeShader(code);
        node.setRenderEffect(effect = RenderEffect.createRuntimeShaderEffect(shader, "img"));
    }

    /**
     * The single lens replaces every older lens while Liquid Glass is on, unless the driver rejects its shader.
     * Whoever calls {@link #update} asks this too, so the numbers always fit the shader.
     */
    public static boolean engineActive() {
        if (Build.VERSION.SDK_INT < 33 || !LiquidGlassTuning.isActive()) {
            return false;
        }
        if (engineCompiles == null) {
            try {
                new RuntimeShader(AndroidUtilities.readRes(R.raw.liquid_glass_engine_shader));
                engineCompiles = true;
            } catch (RuntimeException e) {
                FileLog.e(e);
                engineCompiles = false;
            }
        }
        return engineCompiles;
    }

    private static Boolean mergeCompiles;
    private static String mergeError;
    private RuntimeShader mergeShader;
    private boolean merge, mergeChanged;
    private int mergeCount, mergeFillColor;
    private float mergeK;
    private final float[] mergeRects = new float[MERGE_MAX * 4];
    private final float[] mergeExtra = new float[MERGE_MAX * 4];
    private final float[] mergeFill = new float[MERGE_MAX * 4];
    private final float[] mergeRadii = new float[MERGE_MAX * 4];
    private final float[] mergeRoles = new float[MERGE_MAX * 4];
    private final float[] mergeRoleOptics = new float[MERGE_ROLES * 4];
    private final float[] mergeShapeK = new float[MERGE_MAX];
    private final float[] mergeShapeScale = new float[MERGE_MAX];
    private final float[] mergeShapeBevel = new float[MERGE_MAX];
    {
        Arrays.fill(mergeRoleOptics, 1f);
        Arrays.fill(mergeShapeScale, 1f);
        for (int i = 0; i < MERGE_MAX; i++) {
            mergeRoles[i * 4 + 1] = -1f;
            mergeRoles[i * 4 + 2] = 1f;
            mergeRoles[i * 4 + 3] = 0f;
        }
    }
    private boolean mergeRolesOn;
    private boolean hasMergeShapeK;
    private boolean hasMergeShapeMetrics;
    private float mergeChroma;

    /** The most shapes {@link #setMergeShapes} takes, as the merge shader's arrays. */
    public static final int MERGE_MAX = 6;
    /**
     * Floats per shape in {@link #setMergeShapes}: left, top, right, bottom, radius, fill, fill entry x, y,
     * then the coloured rect inside the shape: its horizontal and vertical inset and its radius.
     */
    public static final int MERGE_STRIDE = 11;
    /**
     * Floats per shape of the extended layout: the {@link #MERGE_STRIDE} ones, then the four corner radii (left top,
     * right top, right bottom, left bottom; all 0 for the shape's one radius) and the optical role, see
     * {@link #setMergeOptics}.
     */
    public static final int MERGE_STRIDE_EXT = 16;
    /** The optical roles {@link #setMergeOptics} takes. */
    public static final int MERGE_ROLES = 4;

    /** The engine's optics over several shapes flowing into each other: the chat's bottom panels morph with it. */
    public static boolean mergeActive() {
        if (!engineActive()) {
            return false;
        }
        if (mergeCompiles == null) {
            try {
                new RuntimeShader(AndroidUtilities.readRes(R.raw.liquid_glass_merge_shader));
                mergeError = null;
                mergeCompiles = true;
            } catch (RuntimeException e) {
                FileLog.e(e);
                mergeError = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                mergeCompiles = false;
            }
        }
        return mergeCompiles;
    }

    @Nullable
    public static String mergeFailureReason() {
        return mergeError;
    }

    /**
     * Draws a smooth union of the shapes instead of the one rounded rect, in the pixels of the node:
     * {@link #MERGE_STRIDE} floats each. {@code mergeK} is the radius of the union, 0 for apart drops;
     * filled shapes get {@code fillColor} poured in from their entry point.
     */
    public void setMergeShapes(float[] shapes, int count, float mergeK, int fillColor) {
        setMergeShapes(shapes, count, mergeK, fillColor, MERGE_STRIDE);
    }

    /** {@link #setMergeShapes(float[], int, float, int)} with {@code stride} floats per shape: {@link #MERGE_STRIDE} or {@link #MERGE_STRIDE_EXT}. */
    public void setMergeShapes(float[] shapes, int count, float mergeK, int fillColor, int stride) {
        count = Math.min(count, MERGE_MAX);
        Arrays.fill(mergeRects, 0f);
        Arrays.fill(mergeExtra, 0f);
        Arrays.fill(mergeFill, 0f);
        Arrays.fill(mergeRadii, 0f);
        Arrays.fill(mergeRoles, 0f);
        if (stride < MERGE_STRIDE_EXT) {
            hasMergeShapeK = false;
            hasMergeShapeMetrics = false;
        }
        for (int i = 0; i < MERGE_MAX; i++) {
            final boolean ext = stride >= MERGE_STRIDE_EXT && i < count;
            mergeRoles[i * 4 + 1] = (hasMergeShapeK && ext) ? mergeShapeK[i] : -1f;
            mergeRoles[i * 4 + 2] = (hasMergeShapeMetrics && ext) ? mergeShapeScale[i] : 1f;
            mergeRoles[i * 4 + 3] = (hasMergeShapeMetrics && ext) ? mergeShapeBevel[i] : 0f;
        }
        for (int i = 0; i < count; i++) {
            final int o = i * stride;
            System.arraycopy(shapes, o, mergeRects, i * 4, 4);
            System.arraycopy(shapes, o + 4, mergeExtra, i * 4, 4);
            System.arraycopy(shapes, o + 8, mergeFill, i * 4, 3);
            if (stride >= MERGE_STRIDE_EXT) {
                System.arraycopy(shapes, o + 11, mergeRadii, i * 4, 4);
                mergeRoles[i * 4] = shapes[o + 15];
            }
        }
        merge = true;
        mergeChanged = true;
        mergeCount = count;
        this.mergeK = mergeK;
        mergeFillColor = fillColor;
    }

    /**
     * The optics of each role against the drawable's own, {@link #MERGE_ROLES} × (lens band, refraction, highlight,
     * tint), 1 for as is; null for the engine's optics as they are. {@code chroma}: the chromatic aberration at the
     * bending rim, 0 for none.
     */
    public void setMergeOptics(float[] roleOptics, float chroma) {
        final boolean on = roleOptics != null;
        final float clampedChroma = Math.max(0f, chroma);
        boolean changed = mergeRolesOn != on || mergeChroma != clampedChroma;
        if (on) {
            final int n = Math.min(roleOptics.length, MERGE_ROLES * 4);
            for (int i = 0; i < MERGE_ROLES * 4; i++) {
                final float v = i < n ? Math.max(0f, roleOptics[i]) : 1f;
                if (mergeRoleOptics[i] != v) {
                    mergeRoleOptics[i] = v;
                    changed = true;
                }
            }
        } else {
            for (int i = 0; i < MERGE_ROLES * 4; i++) {
                if (mergeRoleOptics[i] != 1f) {
                    mergeRoleOptics[i] = 1f;
                    changed = true;
                }
            }
        }
        mergeRolesOn = on;
        mergeChroma = clampedChroma;
        if (changed) {
            mergeChanged = true;
        }
    }

    /** Optional per-shape smooth-union radius (px); pass null to use the single global {@code mergeK}. */
    public void setMergeShapeSmoothness(float[] shapeK, int count) {
        final boolean on = shapeK != null;
        final int n = on ? Math.min(count, MERGE_MAX) : 0;
        boolean changed = hasMergeShapeK != on;
        for (int i = 0; i < MERGE_MAX; i++) {
            final float next = (on && i < n) ? Math.max(0f, shapeK[i]) : 0f;
            if (mergeShapeK[i] != next) {
                mergeShapeK[i] = next;
                changed = true;
            }
            final float roleY = (on && i < n) ? next : -1f;
            if (mergeRoles[i * 4 + 1] != roleY) {
                mergeRoles[i * 4 + 1] = roleY;
                changed = true;
            }
        }
        hasMergeShapeK = on;
        if (changed) {
            mergeChanged = true;
        }
    }

    /** Optional per-shape scale ratio (0..1) and bevel width (px) pushed via {@code shapeRole.zw}. */
    public void setMergeShapeMetrics(float[] shapeScale, float[] shapeBevel, int count) {
        final boolean on = shapeScale != null || shapeBevel != null;
        final int n = on ? Math.min(count, MERGE_MAX) : 0;
        boolean changed = hasMergeShapeMetrics != on;
        for (int i = 0; i < MERGE_MAX; i++) {
            final float nextScale = (on && shapeScale != null && i < n)
                    ? Math.max(0f, Math.min(1f, shapeScale[i])) : 1f;
            final float nextBevel = (on && shapeBevel != null && i < n)
                    ? Math.max(0f, shapeBevel[i]) : 0f;
            if (mergeShapeScale[i] != nextScale) {
                mergeShapeScale[i] = nextScale;
                changed = true;
            }
            if (mergeShapeBevel[i] != nextBevel) {
                mergeShapeBevel[i] = nextBevel;
                changed = true;
            }
            if (mergeRoles[i * 4 + 2] != nextScale) {
                mergeRoles[i * 4 + 2] = nextScale;
                changed = true;
            }
            if (mergeRoles[i * 4 + 3] != nextBevel) {
                mergeRoles[i * 4 + 3] = nextBevel;
                changed = true;
            }
        }
        hasMergeShapeMetrics = on;
        if (changed) {
            mergeChanged = true;
        }
    }

    public void clearMergeShapes() {
        if (merge || mergeRolesOn || hasMergeShapeK || hasMergeShapeMetrics || mergeChroma != 0f) {
            merge = false;
            mergeRolesOn = false;
            hasMergeShapeK = false;
            hasMergeShapeMetrics = false;
            mergeChroma = 0f;
            Arrays.fill(mergeRoleOptics, 1f);
            Arrays.fill(mergeShapeK, 0f);
            Arrays.fill(mergeShapeScale, 1f);
            Arrays.fill(mergeShapeBevel, 0f);
            for (int i = 0; i < MERGE_MAX; i++) {
                mergeRoles[i * 4 + 1] = -1f;
                mergeRoles[i * 4 + 2] = 1f;
                mergeRoles[i * 4 + 3] = 0f;
            }
            mergeChanged = true;
        }
    }

    private int downsample;
    private float width, height;
    private float radiusLeftTop;
    private float radiusRightTop;
    private float radiusRightBottom;
    private float radiusLeftBottom;
    private float thickness;
    private float intensity;
    private float index;
    private float glassPress, glassHighlight, glassLightAngle, glassMotion, glassAdaptive, glassSoft;
    private int foregroundColor;

    private float arrowHeight, arrowTipRadius, arrowFilletRadius, arrowStripe;
    private float arrowAxisX, arrowAxisY, arrowDirX, arrowDirY;
    private boolean arrowChanged;

    /**
     * An arrow on a side of the shape (a hint), see {@link org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable#setArrow}.
     * In the pixels of the screen: the point of the edge on the arrow's axis from the shape's center, the direction out of
     * it, the half width of the stripe of the edge the arrow changes.
     */
    public void setArrow(float axisX, float axisY, float dirX, float dirY, float height, float tipRadius, float filletRadius, float stripe) {
        if (arrowAxisX != axisX || arrowAxisY != axisY || arrowDirX != dirX || arrowDirY != dirY
                || arrowHeight != height || arrowTipRadius != tipRadius || arrowFilletRadius != filletRadius || arrowStripe != stripe) {
            arrowAxisX = axisX;
            arrowAxisY = axisY;
            arrowDirX = dirX;
            arrowDirY = dirY;
            arrowHeight = height;
            arrowTipRadius = tipRadius;
            arrowFilletRadius = filletRadius;
            arrowStripe = stripe;
            arrowChanged = true;
        }
    }

    public void clearArrow() {
        setArrow(0, 0, 0, 0, 0, 0, 0, 0);
    }

    /**
     * Sizes are of the shape on the screen, its rect {@code bodyX, bodyY} from the shape's origin (the arrow is out of it).
     * The node may be downsampled: {@code downsample} pixels of the screen in a pixel of it, its origin {@code nodeOffset}
     * away from the shape's. The shader works in the pixels of the node.
     */
    public void update(
        float width, float height,
        float bodyX, float bodyY,
        float radiusLeftTop, float radiusRightTop, float radiusRightBottom, float radiusLeftBottom,

        float thickness,
        float intensity,
        float index,
        int foregroundColor,
        float press, float highlight, float lightAngle, float motion, float adaptive,

        float nodeOffsetX, float nodeOffsetY,
        int downsample
    ) {
        if (radiusLeftTop + radiusLeftBottom > height) {
            float a = radiusLeftTop / (radiusLeftTop + radiusLeftBottom);
            radiusLeftTop = height * a;
            radiusLeftBottom = height * (1.0f - a);
        }
        if (radiusRightTop + radiusRightBottom > height) {
            float a = radiusRightTop / (radiusRightTop + radiusRightBottom);
            radiusRightTop = height * a;
            radiusRightBottom = height * (1.0f - a);
        }

        final boolean engine = engineActive();
        final boolean merging = merge && engine && mergeActive();
        final float soft = app.exteraless.appearance.LiquidGlassTuning.glintSoftness();

        if (
            Math.abs(this.glassSoft - soft) > .015f ||
            mergeChanged ||
            engine != (shader == engineShader || shader == mergeShader) ||
            this.downsample != downsample ||
            Math.abs(this.width - width) > 0.1f ||
            Math.abs(this.height - height) > 0.1f ||
            Math.abs(this.radiusLeftTop - radiusLeftTop) > 0.1f ||
            Math.abs(this.radiusRightTop - radiusRightTop) > 0.1f ||
            Math.abs(this.radiusRightBottom - radiusRightBottom) > 0.1f ||
            Math.abs(this.radiusLeftBottom - radiusLeftBottom) > 0.1f ||
            Math.abs(this.thickness - thickness) > 0.1f ||
            Math.abs(this.intensity - intensity) > (engine ? 0.01f : 0.1f) ||
            Math.abs(this.index - index) > 0.1f ||
            Math.abs(this.glassPress - press) > .015f ||
            Math.abs(this.glassHighlight - highlight) > .015f ||
            Math.abs(this.glassLightAngle - lightAngle) > .015f ||
            Math.abs(this.glassMotion - motion) > .015f ||
            Math.abs(this.glassAdaptive - adaptive) > .015f ||
            this.foregroundColor != foregroundColor ||
            arrowChanged
        ) {
            arrowChanged = false;
            mergeChanged = false;
            if (merging) {
                if (mergeShader == null) {
                    mergeShader = new RuntimeShader(AndroidUtilities.readRes(R.raw.liquid_glass_merge_shader));
                }
                shader = mergeShader;
            } else if (engine) {
                if (engineShader == null) {
                    engineShader = new RuntimeShader(AndroidUtilities.readRes(R.raw.liquid_glass_engine_shader));
                }
                shader = engineShader;
            } else if (arrowHeight > 0) {
                if (arrowShader == null) {
                    arrowShader = new RuntimeShader(AndroidUtilities.readRes(R.raw.liquid_glass_arrow_shader));
                }
                shader = arrowShader;
            } else {
                shader = plainShader;
            }
            this.foregroundColor = foregroundColor;

            final float a = Color.alpha(foregroundColor) / 255f;
            final float r = Color.red(foregroundColor) / 255f * a;
            final float g = Color.green(foregroundColor) / 255f * a;
            final float b = Color.blue(foregroundColor) / 255f * a;
            final float scale = 1f / downsample;

            this.downsample = downsample;
            this.width = width;
            this.height = height;
            this.radiusRightBottom = radiusRightBottom;
            this.radiusRightTop = radiusRightTop;
            this.radiusLeftBottom = radiusLeftBottom;
            this.radiusLeftTop = radiusLeftTop;
            this.thickness = thickness;

            shader.setFloatUniform("size", width / 2 * scale, height / 2 * scale);
            shader.setFloatUniform("radius", radiusRightBottom * scale, radiusRightTop * scale, radiusLeftBottom * scale, radiusLeftTop * scale);
            shader.setFloatUniform("thickness", thickness * scale);
            shader.setFloatUniform("refract_intensity", this.intensity = intensity);
            this.index = index;
            if (engine) {
                shader.setFloatUniform("optics", AndroidUtilities.density * scale, LiquidGlassOptics.saturation(role));
                shader.setFloatUniform("shape", LiquidGlassOptics.coverage(role), LiquidGlassOptics.flow(role));
            } else {
                shader.setFloatUniform("refract_index", index);
            }
            shader.setFloatUniform("glass_press", this.glassPress = press);
            shader.setFloatUniform("glass_highlight", this.glassHighlight = highlight);
            this.glassSoft = soft;
            if (shader == engineShader || shader == mergeShader || (shader == plainShader && plainSoft)) {
                shader.setFloatUniform("glass_soft", soft);
            }
            shader.setFloatUniform("glass_light_angle", this.glassLightAngle = lightAngle);
            shader.setFloatUniform("glass_motion", this.glassMotion = motion);
            shader.setFloatUniform("glass_adaptive", this.glassAdaptive = adaptive);
            shader.setFloatUniform("foreground_color_premultiplied", r, g, b, a);
            if (engine || shader == arrowShader) {
                shader.setFloatUniform("arrow", arrowHeight * scale, arrowTipRadius * scale, arrowFilletRadius * scale, arrowStripe * scale);
                shader.setFloatUniform("arrow_axis", arrowAxisX * scale, arrowAxisY * scale, arrowDirX, arrowDirY);
            }
            if (merging) {
                final float fa = Color.alpha(mergeFillColor) / 255f;
                shader.setFloatUniform("shapes", mergeRects);
                shader.setFloatUniform("shapeExtra", mergeExtra);
                shader.setFloatUniform("fillShape", mergeFill);
                shader.setFloatUniform("shapeCount", mergeCount);
                shader.setFloatUniform("mergeK", mergeK);
                shader.setFloatUniform("shapeRadii", mergeRadii);
                shader.setFloatUniform("shapeRole", mergeRoles);
                shader.setFloatUniform("roleOptics", mergeRoleOptics);
                shader.setFloatUniform("rolesOn", mergeRolesOn ? 1f : 0f);
                shader.setFloatUniform("mergeChroma", mergeChroma);
                shader.setFloatUniform("fillColor",
                    Color.red(mergeFillColor) / 255f * fa, Color.green(mergeFillColor) / 255f * fa, Color.blue(mergeFillColor) / 255f * fa, fa);
            }

            // and the last one for a node off the grid of the screen, e.g. a view on its way
            final int poolSize = downsample * downsample + 1;
            if (effectPool == null || effectPool.length != poolSize) {
                effectPool = new RenderEffect[poolSize];
                effectPoolCenterX = new float[poolSize];
                effectPoolCenterY = new float[poolSize];
            } else {
                Arrays.fill(effectPool, null);
            }
        }

        final float centerX = (bodyX + width / 2 - nodeOffsetX) / downsample;
        final float centerY = (bodyY + height / 2 - nodeOffsetY) / downsample;
        final boolean onGrid = nodeOffsetX == (int) nodeOffsetX && nodeOffsetY == (int) nodeOffsetY;
        final int effectIndex = onGrid
            ? Math.floorMod((int) -nodeOffsetY, downsample) * downsample + Math.floorMod((int) -nodeOffsetX, downsample)
            : effectPool.length - 1;
        RenderEffect phaseEffect = effectPool[effectIndex];
        if (phaseEffect == null || effectPoolCenterX[effectIndex] != centerX || effectPoolCenterY[effectIndex] != centerY) {
            shader.setFloatUniform("center", centerX, centerY);
            phaseEffect = RenderEffect.createRuntimeShaderEffect(shader, "img");
            effectPool[effectIndex] = phaseEffect;
            effectPoolCenterX[effectIndex] = centerX;
            effectPoolCenterY[effectIndex] = centerY;
        }
        if (effect != phaseEffect) {
            node.setRenderEffect(effect = phaseEffect);
        }
    }

}
