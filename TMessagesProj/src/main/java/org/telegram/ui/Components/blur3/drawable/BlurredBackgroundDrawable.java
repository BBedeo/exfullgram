package org.telegram.ui.Components.blur3.drawable;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.NinePatchDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewOutlineProvider;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.graphics.ColorUtils;
import androidx.core.math.MathUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.utils.RadiiUtils;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.Blur3HashImpl;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.GlassOutlineStyle;
import org.telegram.ui.Components.blur3.LiquidGlassEffect;
import org.telegram.ui.Components.blur3.LiquidGlassOptics;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProviderThemed;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProvider;
import org.telegram.ui.Components.blur3.utils.NinePatchBuilder;
import org.telegram.utils.glass.GlassDrawable;
import org.telegram.utils.glass.GlassEngine;
import org.telegram.utils.glass.GlassSettings;
import app.exteraless.appearance.LiquidGlassTuning;
import org.telegram.utils.glass.fade.GlassFadeBlurredDrawable;
import org.telegram.utils.glass.source.GlassSource;
import org.telegram.utils.glass.source.GlassSourceBitmap;
import org.telegram.utils.glass.source.GlassSourceColor;
import org.telegram.utils.glass.source.GlassSourceRenderNode;
import org.telegram.utils.glass.source.GlassSourceWrapped;

import java.lang.ref.WeakReference;
import java.util.Arrays;

/**
 * The glass: a rounded rect of a {@link GlassSource} under a tint, with a shadow and a {@link GlassRim}.
 * <p>
 * How it is drawn depends on the source and changes on the fly, as {@link org.telegram.utils.glass.fade.GlassFadeBlurredDrawable}
 * does it ({@link #resolveImpl}):
 * <ul>
 * <li>an opaque tint or a color source: a nine-patch of the fill and the shadow, baked once per color;</li>
 * <li>a bitmap source: its shader in the shape;</li>
 * <li>a source that keeps track of its drawables ({@link BlurredBackgroundDrawableViewFactory.DrawableOwner}), Android 10+:
 * a render node recorded again when the source tells so, with the liquid glass effect where it is allowed and enabled;</li>
 * <li>anything else, a software canvas, before Android 10: the source drawn into the shape on every draw.</li>
 * </ul>
 * The source is picked by the glass settings out of three: the glass under the liquid glass, the frosted one with the
 * blur only, the static one, without a capture, with no blur. A drawable of one source just has it in all three.
 * <p>
 * The rim is always a nine-patch over the result ({@link GlassRimRenderer}).
 */
public class BlurredBackgroundDrawable extends GlassDrawable implements Theme.Colorable, GlassOutlineStyle.Listener {
    private ValueAnimator pressAnimator;
    private boolean pressTarget;
    private boolean pressAnimatingUp;
    private float pressProgress;

    @Override
    public boolean isStateful() {
        // When used as a View background, Android dispatches pressed states
        // automatically. No replacement touch listeners or click interception.
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean pressed = false;
        for (int s : state) {
            if (s == android.R.attr.state_pressed) {
                pressed = true;
                break;
            }
        }
        if (pressTarget == pressed) return false;
        pressTarget = pressed;
        if (!LiquidGlassTuning.motionEnabled()
                || (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())) {
            if (pressAnimator != null) {
                pressAnimator.cancel();
                pressAnimator = null;
            }
            pressAnimatingUp = false;
            pressProgress = 0f;
            invalidateDisplayList();
            invalidateSelf();
            return true;
        }
        // On a quick tap, let the lift animation finish to peak (1.0f) before springing back (0.0f).
        if (!pressed && pressAnimator != null && pressAnimator.isRunning() && pressAnimatingUp && pressProgress < 0.99f) {
            return true;
        }
        startPressAnimator(pressed);
        return true;
    }

    private void startPressAnimator(boolean up) {
        if (pressAnimator != null) {
            pressAnimator.cancel();
            pressAnimator = null;
        }
        pressAnimatingUp = up;
        final boolean jelly = app.exteraless.appearance.AppearanceConfig.isJellyAnimations();
        pressAnimator = ValueAnimator.ofFloat(pressProgress, up ? 1f : 0f);
        pressAnimator.setDuration(jelly ? (up ? 260 : 620) : (up ? 165 : 250));
        if (jelly) {
            if (up) {
                // Перелёт выше пика и мягкая посадка — «желе».
                pressAnimator.setInterpolator(new android.view.animation.OvershootInterpolator(2.4f));
            } else {
                // Затухающая пружина: возврат с небольшим переходом через ноль.
                pressAnimator.setInterpolator(t -> (float) (1.0 - Math.exp(-5.5 * t) * Math.cos(2.6 * Math.PI * t)));
            }
        }
        pressAnimator.addUpdateListener(a -> {
            float next = (float) a.getAnimatedValue();
            if (jelly) {
                next = Math.max(-0.2f, Math.min(1.25f, next));
            }
            // No continuous redraw while idle; press animation only.
            if (Math.abs(next - pressProgress) >= .025f || next == 0f || next == 1f) {
                pressProgress = next;
                invalidateDisplayList();
                invalidateSelf();
            }
        });
        pressAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (pressAnimator == animation) {
                    pressAnimator = null;
                    if (pressAnimatingUp && !pressTarget) {
                        startPressAnimator(false);
                    }
                }
            }
        });
        pressAnimator.start();
    }

    private final GlassSource glassSource;
    private final GlassSource frostedSource;
    private final GlassSource staticSource;
    private GlassSource source;

    public BlurredBackgroundDrawable(@NonNull GlassSource source) {
        this(source, source, source);
    }

    public BlurredBackgroundDrawable(@NonNull GlassSource glassSource, @NonNull GlassSource frostedSource, @NonNull GlassSource staticSource) {
        this.glassSource = glassSource;
        this.frostedSource = frostedSource;
        this.staticSource = staticSource;
        source = pickSource();

        boundProps.strokeWidthTop = dpf2(1);
        boundProps.strokeWidthBottom = dpf2(2 / 3f);
        // Сплошной контур в пикселях, не в dp
        boundProps.strokeWidthFull = 1.0f;

        shadowLayerRadius = dpf2(1);
        shadowLayerDx = 0;
        shadowLayerDy = dpf2(1 / 3f);
    }

    @Override
    public void getBoundsWithPaddingInset(@NonNull Rect rect) {
        rect.set(boundProps.boundsWithPadding);
    }

    private boolean clipToOutline = true;

    public BlurredBackgroundDrawable setClipToOutline(boolean clipToOutline) {
        if (this.clipToOutline == clipToOutline) {
            return this;
        }
        this.clipToOutline = clipToOutline;
        if (renderNodeImpl != null) {
            renderNodeImpl.setClipToOutline(clipToOutline);
        }
        return this;
    }

    public BlurredBackgroundDrawable setPadding(int padding) {
        if (boundProps.padding != padding) {
            boundProps.padding = padding;
            boundProps.build();

            onBoundPropsChanged();
        }
        return this;
    }

    public BlurredBackgroundDrawable setHasPadding(boolean hasPadding) {
        boundProps.hasPadding = hasPadding;
        return this;
    }

    @Override
    public boolean getPadding(@NonNull Rect padding) {
        padding.set(boundProps.padding, boundProps.padding, boundProps.padding, boundProps.padding);
        return boundProps.hasPadding;
    }

    public BlurredBackgroundDrawable setRadius(float radius) {
        boolean changed = false;
        for (int i = 0; i < boundProps.radii.length; i++) {
            if (boundProps.radii[i] != radius || boundProps.shaderRadii[i] != radius) {
                changed = true;
                break;
            }
        }
        if (!changed) {
            return this;
        }
        Arrays.fill(boundProps.radii, radius);
        Arrays.fill(boundProps.shaderRadii, radius);
        boundProps.build();

        onBoundPropsChanged();
        return this;
    }

    public BlurredBackgroundDrawable setRadius(float topLeft, float topRight, float bottomRight, float bottomLeft) {
        setRadius(topLeft, topRight, bottomRight, bottomLeft, false);
        return this;
    }

    public void setRadius(float topLeft, float topRight, float bottomRight, float bottomLeft, boolean forceBottomZero) {
        boundProps.radii[0] = boundProps.radii[1] = topLeft;
        boundProps.radii[2] = boundProps.radii[3] = topRight;
        boundProps.radii[4] = boundProps.radii[5] = forceBottomZero ? 0 : bottomRight;
        boundProps.radii[6] = boundProps.radii[7] = forceBottomZero ? 0 : bottomLeft;
        boundProps.shaderRadii[0] = boundProps.shaderRadii[1] = topLeft;
        boundProps.shaderRadii[2] = boundProps.shaderRadii[3] = topRight;
        boundProps.shaderRadii[4] = boundProps.shaderRadii[5] = bottomRight;
        boundProps.shaderRadii[6] = boundProps.shaderRadii[7] = bottomLeft;
        boundProps.build();

        onBoundPropsChanged();
    }

    public BlurredBackgroundDrawable setThickness(int thickness) {
        boundProps.liquidThickness = thickness;
        onBoundPropsChanged();
        return this;
    }

    public void setIntensity(float intensity) {
        boundProps.liquidIntensity = intensity;
        onBoundPropsChanged();
    }

    private float liquidShineOverride = Float.NaN;
    private float liquidLightAngleOverride = Float.NaN;
    private float liquidMotionPhaseOverride = Float.NaN;
    private float elasticPressOverride = Float.NaN;
    private boolean elasticPillLens;
    private boolean headerGlassLens;

    /** Animated optical pressure for the manually drawn selected pill. */
    public void setElasticPressProgress(float amount) {
        final float press = Math.max(0f, Math.min(1f, amount));
        if (elasticPressOverride != press) {
            elasticPressOverride = press;
            if (renderNodeImpl != null) renderNodeImpl.invalidate();
            invalidateSelf();
        }
    }

    private void resetLiquidLensShader() {
        if (renderNodeImpl != null) {
            renderNodeImpl.setLiquidGlassEnabled(false);
            renderNodeImpl.invalidate();
        }
        implInvalidated = true;
        invalidateSelf();
    }

    /**
     * Select a distinct AGSL material for the travelling navbar pill only.
     * Leave the shared Telegram renderer and every other glass untouched.
     */
    public BlurredBackgroundDrawable setElasticPillLens(boolean enabled) {
        if (elasticPillLens != enabled) {
            elasticPillLens = enabled;
            resetLiquidLensShader();
        }
        return this;
    }

    /**
     * Select the iOS 26 header glass AGSL profile for floating top bubbles
     * without disturbing the shared default shader or elastic pill lens.
     */
    public BlurredBackgroundDrawable setHeaderGlassLens(boolean enabled) {
        if (headerGlassLens != enabled) {
            headerGlassLens = enabled;
            resetLiquidLensShader();
        }
        return this;
    }

    /**
     * Optional per-surface optics for forced liquid lenses. This lets an
     * isolated control (for example the elastic tab pill) keep a real Fresnel
     * highlight and motion even when the global Liquid Glass appearance mode
     * is disabled.
     */
    public BlurredBackgroundDrawable setLiquidOptics(float shine, float lightAngleRadians, float motionPhase) {
        final float clampedShine = Math.max(0f, Math.min(1f, shine));
        final boolean changed = liquidShineOverride != clampedShine
                || liquidLightAngleOverride != lightAngleRadians
                || liquidMotionPhaseOverride != motionPhase;
        liquidShineOverride = clampedShine;
        liquidLightAngleOverride = lightAngleRadians;
        liquidMotionPhaseOverride = motionPhase;
        if (changed && renderNodeImpl != null) {
            renderNodeImpl.invalidate();
        }
        if (changed) invalidateSelf();
        return this;
    }

    public static final int ARROW_NONE = -1;
    public static final int ARROW_LEFT = 0;
    public static final int ARROW_TOP = 1;
    public static final int ARROW_RIGHT = 2;
    public static final int ARROW_BOTTOM = 3;

    /**
     * An arrow out of a side (a hint): the bounds hold it, the rect is {@code height} smaller on that side. The arrow is a
     * rounded square turned by 45°: its tip is rounded by {@code tipRadius}, it meets the edge with fillets of
     * {@code filletRadius}. {@code position} is where its axis is along the side (x for the top and the bottom), in the
     * coordinates of the bounds; it stays clear of the corners. For the liquid glass, the thickness of the lens should
     * not be over the radius of the tip, nor over the corners', or the lens breaks at their axes.
     */
    public BlurredBackgroundDrawable setArrow(int side, float position, float height, float tipRadius, float filletRadius) {
        final Props p = boundProps;
        if (p.arrowSide != side || p.arrowPosition != position || p.arrowHeight != height || p.arrowTipRadius != tipRadius || p.arrowFilletRadius != filletRadius) {
            p.arrowSide = side;
            p.arrowPosition = position;
            p.arrowHeight = height;
            p.arrowTipRadius = tipRadius;
            p.arrowFilletRadius = filletRadius;
            p.build();

            onBoundPropsChanged();
            invalidateSelf();
        }
        return this;
    }

    public BlurredBackgroundDrawable clearArrow() {
        return setArrow(ARROW_NONE, 0, 0, 0, 0);
    }

    public Rect getPaddedBounds() {
        return boundProps.boundsWithPadding;
    }

    public Path getPath() {
        return boundProps.path;
    }

    @Override
    protected final void onBoundsChange(@NonNull Rect bounds) {
        super.onBoundsChange(bounds);
        boundProps.bounds.set(bounds);
        boundProps.build();

        onBoundPropsChanged();
    }

    private void onBoundPropsChanged() {
        if (renderNodeImpl != null) {
            renderNodeImpl.onBoundPropsChanged();
        }
    }

    /* Several shapes flowing into each other (the chat's bottom panels morphing), Android 13+ liquid glass only */

    private boolean merging;
    private float[] mergeShapes = new float[0];
    private int mergeCount, mergeFillColor, mergeStride = LiquidGlassEffect.MERGE_STRIDE;
    private float mergeK, mergeMinSide;
    private final float[] mergeRoleOptics = new float[LiquidGlassEffect.MERGE_ROLES * 4];
    private final float[] mergeShapeK = new float[LiquidGlassEffect.MERGE_MAX];
    private final float[] mergeShapeScale = new float[LiquidGlassEffect.MERGE_MAX];
    private final float[] mergeShapeBevel = new float[LiquidGlassEffect.MERGE_MAX];
    private boolean hasMergeRoleOptics, hasMergeShapeK, hasMergeShapeMetrics;
    {
        Arrays.fill(mergeShapeScale, 1f);
    }
    private float mergeChroma;
    private final float[] mergeCorners = new float[8];
    private final Path mergePath = new Path();
    private final RectF mergeRect = new RectF();

    /**
     * Draws the smooth union of the shapes instead of the rounded rect, in the canvas' coordinates:
     * {@link LiquidGlassEffect#MERGE_STRIDE} floats each. The bounds follow the shapes; the shader draws the
     * outline, the rim and the colour, no outline clips it.
     */
    public BlurredBackgroundDrawable setMergeShapes(float[] shapes, int count, float mergeK, int fillColor) {
        return setMergeShapes(shapes, count, mergeK, fillColor, LiquidGlassEffect.MERGE_STRIDE);
    }

    /**
     * {@link #setMergeShapes(float[], int, float, int)} with {@code stride} floats per shape:
     * {@link LiquidGlassEffect#MERGE_STRIDE} or {@link LiquidGlassEffect#MERGE_STRIDE_EXT} (corner radii and roles).
     */
    public BlurredBackgroundDrawable setMergeShapes(float[] shapes, int count, float mergeK, int fillColor, int stride) {
        count = Math.min(count, LiquidGlassEffect.MERGE_MAX);
        final boolean ext = stride >= LiquidGlassEffect.MERGE_STRIDE_EXT;
        if (mergeShapes.length < LiquidGlassEffect.MERGE_MAX * stride) {
            mergeShapes = new float[LiquidGlassEffect.MERGE_MAX * stride];
        }
        System.arraycopy(shapes, 0, mergeShapes, 0, count * stride);
        mergeStride = stride;
        if (!ext) {
            hasMergeRoleOptics = false;
            hasMergeShapeK = false;
            hasMergeShapeMetrics = false;
            mergeChroma = 0f;
        }
        mergeCount = count;
        this.mergeK = mergeK;
        mergeFillColor = fillColor;

        mergePath.rewind();
        float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        // shortcut: one band for all drops, from the smallest (the circles and buttons); a tall field gets their band
        float minSide = Float.MAX_VALUE;
        float maxMinSide = 0f;
        int activeCount = 0;
        float effectiveMaxK = 0f;
        final float globalK = Math.max(0f, mergeK);
        for (int i = 0; i < count; i++) {
            final int o = i * stride;
            if (shapes[o + 2] - shapes[o] < 0.5f || shapes[o + 3] - shapes[o + 1] < 0.5f) {
                continue;
            }
            final float ki = hasMergeShapeK ? mergeShapeK[i] : globalK;
            if (ki > 0.001f) {
                activeCount++;
                effectiveMaxK = Math.max(effectiveMaxK, ki);
            }
            left = Math.min(left, shapes[o]);
            top = Math.min(top, shapes[o + 1]);
            right = Math.max(right, shapes[o + 2]);
            bottom = Math.max(bottom, shapes[o + 3]);
            final float shapeMinSide = Math.min(shapes[o + 2] - shapes[o], shapes[o + 3] - shapes[o + 1]);
            minSide = Math.min(minSide, shapeMinSide);
            maxMinSide = Math.max(maxMinSide, shapeMinSide);
            if (!ext) {
                mergeRect.set(shapes[o], shapes[o + 1], shapes[o + 2], shapes[o + 3]);
                if (stride >= LiquidGlassEffect.MERGE_STRIDE_EXT && shapes[o + 11] + shapes[o + 12] + shapes[o + 13] + shapes[o + 14] > 0) {
                    for (int c = 0; c < 4; c++) {
                        mergeCorners[c * 2] = mergeCorners[c * 2 + 1] = shapes[o + 11 + c];
                    }
                    mergePath.addRoundRect(mergeRect, mergeCorners, Path.Direction.CW);
                } else {
                    mergePath.addRoundRect(mergeRect, shapes[o + 4], shapes[o + 4], Path.Direction.CW);
                }
            }
        }
        final boolean hasShapes = left <= right;
        if (!hasShapes) {
            left = right = top = bottom = 0;
            minSide = 1f;
            maxMinSide = 1f;
        }
        mergeMinSide = ext ? maxMinSide : minSide;
        final boolean wasMerging = merging;
        merging = true;
        if (!wasMerging && renderNodeImpl != null) {
            renderNodeImpl.setClipToOutline(clipToOutline);
        }
        final int padding = boundProps.padding;
        float bulge = 0f;
        for (int i = 1; i < activeCount; i++) {
            final float h = Math.max(0f, 1f - bulge);
            bulge += h * h * 0.25f;
        }
        final int extPad = (ext && hasShapes) ? (int) Math.ceil(effectiveMaxK * bulge) + Math.max(4, dp(3)) : 0;
        int bLeft = (int) Math.floor(left) - extPad;
        int bTop = (int) Math.floor(top) - extPad;
        if (ext && hasShapes) {
            // Keep screen-interior shapes from expanding renderNodeFill into negative off-screen coordinates
            // where the glass source has alpha = 0 (which dims left-edge refraction on header back pills).
            if (left >= 0f && bLeft < 0) {
                bLeft = 0;
            }
            if (top >= 0f && bTop < 0) {
                bTop = 0;
            }
        }
        setBounds(bLeft - padding, bTop - padding,
            (int) Math.ceil(right) + extPad + padding, (int) Math.ceil(bottom) + extPad + padding);
        invalidateDisplayList();
        return this;
    }

    /** The optics of the roles of the extended shapes, see {@link LiquidGlassEffect#setMergeOptics}; null for as is. */
    public BlurredBackgroundDrawable setMergeOptics(float[] roleOptics, float chroma) {
        final boolean on = roleOptics != null;
        final float clampedChroma = Math.max(0f, chroma);
        boolean changed = hasMergeRoleOptics != on || mergeChroma != clampedChroma;
        if (on) {
            final int n = Math.min(roleOptics.length, mergeRoleOptics.length);
            for (int i = 0; i < mergeRoleOptics.length; i++) {
                final float v = i < n ? Math.max(0f, roleOptics[i]) : 1f;
                if (mergeRoleOptics[i] != v) {
                    mergeRoleOptics[i] = v;
                    changed = true;
                }
            }
        }
        hasMergeRoleOptics = on;
        mergeChroma = clampedChroma;
        if (merging && changed) {
            invalidateDisplayList();
        }
        return this;
    }

    /**
     * Optional per-shape smooth-union radius (px) for extended shapes, see {@link LiquidGlassEffect#setMergeShapeSmoothness}.
     * Call before {@link #setMergeShapes(float[], int, float, int, int)} so union bounds include per-shape {@code k}.
     */
    public BlurredBackgroundDrawable setMergeShapeSmoothness(float[] shapeK, int count) {
        final boolean on = shapeK != null;
        final int n = on ? Math.min(count, mergeShapeK.length) : 0;
        boolean changed = hasMergeShapeK != on;
        for (int i = 0; i < mergeShapeK.length; i++) {
            final float v = (on && i < n) ? Math.max(0f, shapeK[i]) : 0f;
            if (mergeShapeK[i] != v) {
                mergeShapeK[i] = v;
                changed = true;
            }
        }
        hasMergeShapeK = on;
        if (merging && changed) {
            invalidateDisplayList();
        }
        return this;
    }

    /** Optional per-shape scale ratio (0..1) and bevel width (px) for extended shapes. */
    public BlurredBackgroundDrawable setMergeShapeMetrics(float[] shapeScale, float[] shapeBevel, int count) {
        final boolean on = shapeScale != null || shapeBevel != null;
        final int n = on ? Math.min(count, mergeShapeScale.length) : 0;
        boolean changed = hasMergeShapeMetrics != on;
        for (int i = 0; i < mergeShapeScale.length; i++) {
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
        }
        hasMergeShapeMetrics = on;
        if (merging && changed) {
            invalidateDisplayList();
        }
        return this;
    }

    public void clearMergeShapes() {
        final boolean wasMerging = merging;
        if (wasMerging || hasMergeRoleOptics || hasMergeShapeK || hasMergeShapeMetrics || mergeChroma != 0f) {
            merging = false;
            mergeCount = 0;
            hasMergeRoleOptics = false;
            hasMergeShapeK = false;
            hasMergeShapeMetrics = false;
            mergeChroma = 0f;
            if (wasMerging && renderNodeImpl != null) {
                renderNodeImpl.setClipToOutline(clipToOutline);
            }
            if (wasMerging) {
                invalidateDisplayList();
            }
        }
    }

    @Override
    protected void onSourceOffsetChange(float sourceOffsetX, float sourceOffsetY) {
        if (renderNodeImpl != null) {
            renderNodeImpl.invalidate();
        }
    }

    public GlassSource getSource() {
        return source;
    }

    public GlassSource getUnwrappedSource() {
        return unwrap(source);
    }

    private static GlassSource unwrap(GlassSource source) {
        while (source instanceof GlassSourceWrapped) {
            source = ((GlassSourceWrapped) source).getSource();
        }
        return source;
    }



    /* Colors */

    private BlurredBackgroundColorProvider colorProvider;
    private int shadowColor, backgroundColor, strokeColorTop, strokeColorBottom, outlineShadowColor, outlineColor;
    private int strokeColorFull;
    private float outlineWidth;
    // the drawable's own shadow, back when a theme no longer overrides it
    private float defaultShadowRadius = -1, defaultShadowDx, defaultShadowDy;

    public BlurredBackgroundDrawable setColorProvider(BlurredBackgroundColorProvider colorProvider) {
        GlassOutlineStyle.addListener(this);
        this.colorProvider = colorProvider;
        if (defaultShadowRadius < 0) {
            defaultShadowRadius = shadowLayerRadius;
            defaultShadowDx = shadowLayerDx;
            defaultShadowDy = shadowLayerDy;
        }
        updateColors();

        if (colorProvider instanceof BlurredBackgroundProvider) {
            BlurredBackgroundProvider provider = (BlurredBackgroundProvider) colorProvider;
            setStrokeWidth(provider.getStrokeWidthTop(), provider.getStrokeWidthBottom());
            // параметры тени выставляет updateColors()
        }
        return this;
    }

    private int outsetX, outsetY;

    public BlurredBackgroundDrawable setOutset(int dx, int dy) {
        this.outsetX = dx;
        this.outsetY = dy;

        return this;
    }

    public int getOutsetX() {
        return outsetX;
    }

    public int getOutsetY() {
        return outsetY;
    }

    @Override
    public void onGlassOutlineStyleChanged() {
        updateColors();
    }

    private int themeGeneration = org.telegram.ui.ActionBar.ThemeBind.generation();

    /**
     * Called at the start of draw: drawables held in fields and drawn manually (not a view background) are not reached by
     * the theme dispatcher, so they refresh their colors themselves once per theme update.
     */
    private void checkThemeColors() {
        final int generation = org.telegram.ui.ActionBar.ThemeBind.generation();
        if (themeGeneration != generation) {
            themeGeneration = generation;
            try {
                updateColors();
            } catch (Exception e) {
                org.telegram.messenger.FileLog.e(e);
            }
        }
    }

    /**
     * При GLARE (дефолт) — ровно прежнее поведение; SOLID гасит блик и тень и включает
     * сплошную обводку, HIDDEN гасит и обводку, и тень.
     */
    @Override
    public void updateColors() {
        themeGeneration = org.telegram.ui.ActionBar.ThemeBind.generation();
        if (colorProvider == null) return;
        if (colorProvider instanceof BlurredBackgroundColorProviderThemed) {
            ((BlurredBackgroundColorProviderThemed) colorProvider).updateColors();
        }

        final GlassOutlineStyle outlineStyle = GlassOutlineStyle.current();
        final boolean glare = outlineStyle == GlassOutlineStyle.GLARE;
        final boolean solid = outlineStyle == GlassOutlineStyle.SOLID;

        final boolean hasGpuGlass = isLiquidGlassEffectEnabled();
        final boolean darkTheme = Theme.isCurrentThemeDark();
        backgroundColor = LiquidGlassTuning.adaptTint(colorProvider.getBackgroundColor());
        shadowColor = glare ? colorProvider.getShadowColor() : 0;
        strokeColorTop = glare ? LiquidGlassTuning.sanitizeRimStroke(colorProvider.getStrokeColorTop(), hasGpuGlass, darkTheme) : 0;
        strokeColorBottom = glare ? LiquidGlassTuning.sanitizeRimStroke(colorProvider.getStrokeColorBottom(), hasGpuGlass, darkTheme) : 0;
        strokeColorFull = solid ? colorProvider.getStrokeColorFull() : 0;
        if (solid && strokeColorFull != 0) {
            boundProps.strokeWidthFull = Math.max(dpf2(1.0f), boundProps.strokeWidthFull);
        }
        // the outline and the shadow may follow the theme too (e.g. compact mode's glass)
        outlineShadowColor = glare ? colorProvider.getOutlineShadowColor() : 0;
        outlineColor = glare ? colorProvider.getOutlineColor() : 0;
        outlineWidth = colorProvider.getOutlineWidth();
        if (!glare) {
            setShadowParams(0, 0, 0);
        } else if (colorProvider instanceof BlurredBackgroundProvider) {
            final BlurredBackgroundProvider provider = (BlurredBackgroundProvider) colorProvider;
            setShadowParams(provider.getShadowRadius(), provider.getShadowDx(), provider.getShadowDy());
        } else if (colorProvider.getShadowRadiusOverride() >= 0) {
            setShadowParams(colorProvider.getShadowRadiusOverride(), 0, colorProvider.getShadowDyOverride());
        } else if (defaultShadowRadius >= 0) {
            setShadowParams(defaultShadowRadius, defaultShadowDx, defaultShadowDy);
        }
        rimFromColors = null;
        if (renderNodeImpl != null) {
            renderNodeImpl.onColorsChanged();
        }

        invalidateSelf();
    }



    /* Rim */

    private final GlassRimRenderer rimRenderer = new GlassRimRenderer();
    @Nullable private GlassRim rim;
    @Nullable private GlassRim rimFromColors;
    private float lightAngle = GlassRim.LIGHT_TOP;

    /** A rim of its own (e.g. {@link GlassRim#qrBig()}); null for the crescents and the outline of the color provider. */
    public BlurredBackgroundDrawable setRim(@Nullable GlassRim rim) {
        this.rim = rim;
        invalidateSelf();
        return this;
    }

    /** Where the light of the color provider's rim comes from, see {@link GlassRim#lightAngle}. */
    public BlurredBackgroundDrawable setLightAngle(float lightAngle) {
        if (this.lightAngle != lightAngle) {
            this.lightAngle = lightAngle;
            rimFromColors = null;
            invalidateSelf();
        }
        return this;
    }

    private boolean evenRim;

    /** The stroke colors as an even stroke along the whole edge, not the crescents (a hint: its arrow has no top). */
    public BlurredBackgroundDrawable setEvenRim(boolean evenRim) {
        if (this.evenRim != evenRim) {
            this.evenRim = evenRim;
            rimFromColors = null;
            invalidateSelf();
        }
        return this;
    }

    private GlassRim getRim() {
        if (rim != null) {
            return rim;
        }
        if (rimFromColors == null && strokeColorFull != 0) {
            rimFromColors = GlassRim.evenOf(
                boundProps.strokeWidthFull, strokeColorFull,
                boundProps.strokeWidthFull, strokeColorFull,
                0, 0);
        }
        if (rimFromColors == null) {
            rimFromColors = evenRim
                ? GlassRim.evenOf(
                    boundProps.strokeWidthTop, strokeColorTop,
                    boundProps.strokeWidthBottom, strokeColorBottom,
                    outlineWidth, outlineColor)
                : GlassRim.of(lightAngle,
                    boundProps.strokeWidthTop, strokeColorTop,
                    boundProps.strokeWidthBottom, strokeColorBottom,
                    outlineWidth, outlineColor);
        }
        return rimFromColors;
    }

    private void drawRim(Canvas canvas, float alpha) {
        final Rect r = boundProps.boundsWithPadding;
        if (boundProps.hasArrow()) {
            rimRenderer.drawPath(canvas, boundProps.path, boundProps.shapeKey, r.left, r.top, r.right, r.bottom, getRim(), alpha);
        } else {
            rimRenderer.draw(canvas, r.left, r.top, r.right, r.bottom, boundProps.radii, getRim(), alpha);
        }
    }



    /* Bound Props */

    private final Props boundProps = new Props();

    private static class Props {
        final Rect bounds = new Rect();
        final float[] radii = new float[8];
        final float[] shaderRadii = new float[8];
        int padding;
        boolean hasPadding;

        int liquidThickness;
        float liquidIntensity = 0.75f;
        float liquidIndex = 1.5f;

        float strokeWidthTop;
        float strokeWidthBottom;
        float strokeWidthFull;

        final Path path = new Path();
        boolean radiiAreSame = true;
        final Rect boundsWithPadding = new Rect();

        int arrowSide = ARROW_NONE;
        float arrowPosition, arrowHeight, arrowTipRadius, arrowFilletRadius;
        /** The rect without the arrow. */
        final RectF body = new RectF();
        /** The arrow along its side, from the side's start (see {@link #buildArrowPath}); half its width at the edge. */
        float arrowAxis, arrowHalfBase;
        /** The space along the side from the arrow to the corners. */
        float arrowFreeStart, arrowFreeEnd;
        /** What the shape with the arrow depends on, for the baked rim. */
        long shapeKey;
        private final Matrix arrowMatrix = new Matrix();
        private final RectF arrowOval = new RectF();
        private final float[] arrowRadii = new float[4];

        boolean hasArrow() {
            return arrowSide != ARROW_NONE && arrowHeight > 0;
        }

        void build() {
            radiiAreSame = RadiiUtils.radiiAreSame(radii);

            boundsWithPadding.set(bounds);
            boundsWithPadding.inset(padding, padding);
            body.set(boundsWithPadding);

            path.rewind();
            if (hasArrow()) {
                buildArrowPath();
            } else {
                path.addRoundRect(
                    boundsWithPadding.left,
                    boundsWithPadding.top,
                    boundsWithPadding.right,
                    boundsWithPadding.bottom,
                    radii, Path.Direction.CW);
            }
            path.close();
        }

        /**
         * The rect with the arrow, built with its side on top (the side along x, the arrow up) and turned into place.
         * The geometry is the shader's one (liquid_glass_shader.agsl, sdArrowEdge).
         */
        private void buildArrowPath() {
            final boolean vertical = arrowSide == ARROW_LEFT || arrowSide == ARROW_RIGHT;
            switch (arrowSide) {
                case ARROW_LEFT: body.left += arrowHeight; break;
                case ARROW_TOP: body.top += arrowHeight; break;
                case ARROW_RIGHT: body.right -= arrowHeight; break;
                default: body.bottom -= arrowHeight; break;
            }
            final float w = vertical ? body.height() : body.width();
            final float h = vertical ? body.width() : body.height();
            // the corners as they are with the side on top: top-left, top-right, bottom-right, bottom-left
            final int first;
            switch (arrowSide) {
                case ARROW_LEFT: first = 3; break;
                case ARROW_TOP: first = 0; break;
                case ARROW_RIGHT: first = 1; break;
                default: first = 2; break;
            }
            final float maxRadius = Math.max(0, Math.min(w, h) / 2f);
            for (int i = 0; i < 4; i++) {
                arrowRadii[i] = Math.min(radii[((first + i) % 4) * 2], maxRadius);
            }
            final float rTL = arrowRadii[0], rTR = arrowRadii[1], rBR = arrowRadii[2], rBL = arrowRadii[3];
            final float ah = arrowHeight;
            final float rt = Math.min(arrowTipRadius, ah);
            final float rf = arrowFilletRadius;
            final float S = (float) Math.sqrt(0.5);
            final float SQ2m1 = (float) Math.sqrt(2) - 1;
            arrowHalfBase = ah + (rt + rf) * SQ2m1;

            float ax;
            switch (arrowSide) {
                case ARROW_LEFT: ax = body.bottom - arrowPosition; break;
                case ARROW_TOP: ax = arrowPosition - body.left; break;
                case ARROW_RIGHT: ax = arrowPosition - body.top; break;
                default: ax = body.right - arrowPosition; break;
            }
            final float minAx = rTL + arrowHalfBase, maxAx = w - rTR - arrowHalfBase;
            ax = minAx <= maxAx ? MathUtils.clamp(ax, minAx, maxAx) : w / 2f;
            arrowAxis = ax;
            arrowFreeStart = ax - rTL;
            arrowFreeEnd = w - rTR - ax;

            path.moveTo(rTL, 0);
            // the fillet, the side up to the tip, the tip, the side down, the fillet
            final float cf = arrowHalfBase;
            arrowOval.set(ax - cf - rf, -2 * rf, ax - cf + rf, 0);
            path.arcTo(arrowOval, 90, -45, false);
            arrowOval.set(ax - rt, -ah, ax + rt, -ah + 2 * rt);
            path.arcTo(arrowOval, 225, 90, false);
            arrowOval.set(ax + cf - rf, -2 * rf, ax + cf + rf, 0);
            path.arcTo(arrowOval, 135, -45, false);
            corner(w - rTR * 2, 0, rTR, 270);
            corner(w - rBR * 2, h - rBR * 2, rBR, 0);
            corner(0, h - rBL * 2, rBL, 90);
            corner(0, 0, rTL, 180);

            switch (arrowSide) {
                case ARROW_LEFT: arrowMatrix.setRotate(-90); arrowMatrix.postTranslate(body.left, body.bottom); break;
                case ARROW_TOP: arrowMatrix.setTranslate(body.left, body.top); break;
                case ARROW_RIGHT: arrowMatrix.setRotate(90); arrowMatrix.postTranslate(body.right, body.top); break;
                default: arrowMatrix.setRotate(180); arrowMatrix.postTranslate(body.right, body.bottom); break;
            }
            path.transform(arrowMatrix);

            long k = 0xcbf29ce484222325L;
            k = mix(k, arrowSide);
            k = mix(k, Math.round(w * 4));
            k = mix(k, Math.round(h * 4));
            k = mix(k, Math.round(ax * 4));
            k = mix(k, Math.round(ah * 4));
            k = mix(k, Math.round(rt * 4));
            k = mix(k, Math.round(rf * 4));
            for (float r : arrowRadii) {
                k = mix(k, Math.round(r * 4));
            }
            // the subpixel position of the body in the bounds
            k = mix(k, Math.round((body.left - boundsWithPadding.left) * 4));
            k = mix(k, Math.round((body.top - boundsWithPadding.top) * 4));
            shapeKey = k;
        }

        private void corner(float left, float top, float r, float startAngle) {
            if (r <= 0) {
                // a sharp corner is the corner of its oval
                path.lineTo(left, top);
                return;
            }
            arrowOval.set(left, top, left + r * 2, top + r * 2);
            path.arcTo(arrowOval, startAngle, 90, false);
        }

        private static long mix(long k, int v) {
            k ^= v;
            return k * 0x100000001b3L;
        }

        /** The direction out of the body on the arrow's side, x and y. */
        float arrowDirX() {
            return arrowSide == ARROW_LEFT ? -1 : arrowSide == ARROW_RIGHT ? 1 : 0;
        }

        float arrowDirY() {
            return arrowSide == ARROW_TOP ? -1 : arrowSide == ARROW_BOTTOM ? 1 : 0;
        }

        /** The point of the edge on the arrow's axis, in the coordinates of the bounds. */
        float arrowAxisX() {
            switch (arrowSide) {
                case ARROW_LEFT: return body.left;
                case ARROW_RIGHT: return body.right;
                case ARROW_TOP: return body.left + arrowAxis;
                default: return body.right - arrowAxis;
            }
        }

        float arrowAxisY() {
            switch (arrowSide) {
                case ARROW_TOP: return body.top;
                case ARROW_BOTTOM: return body.bottom;
                case ARROW_RIGHT: return body.top + arrowAxis;
                default: return body.bottom - arrowAxis;
            }
        }

        void drawShadows(Canvas canvas, Paint paint, boolean useInAppKeyboardOptimization) {
            if (useInAppKeyboardOptimization && !hasArrow()) {
                final float bottom = MathUtils.clamp(boundsWithPadding.top + radii[0] * 2,
                        boundsWithPadding.top, boundsWithPadding.bottom);

                canvas.save();
                canvas.clipRect(bounds.left, bounds.top, bounds.right, bottom);
                canvas.drawRoundRect(boundsWithPadding.left, boundsWithPadding.top,
                        boundsWithPadding.right, bottom, radii[0], radii[0], paint);
                canvas.restore();
            } else {
                draw(canvas, paint);
            }
        }

        void draw(Canvas canvas, Paint paint) {
            if (radiiAreSame && !hasArrow()) {
                canvas.drawRoundRect(
                    boundsWithPadding.left,
                    boundsWithPadding.top,
                    boundsWithPadding.right,
                    boundsWithPadding.bottom,
                    radii[0], radii[0], paint);
            } else {
                canvas.drawPath(path, paint);
            }
        }
    }



    /* Outline */

    private ViewOutlineProvider viewOutlineProvider;

    public ViewOutlineProvider getViewOutlineProvider() {
        if (viewOutlineProvider == null) {
            viewOutlineProvider = new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    BlurredBackgroundDrawable.this.getOutline(outline);
                }
            };
        }
        return viewOutlineProvider;
    }

    @Override
    public void getOutline(@NonNull Outline outline) {
        if (boundProps.hasArrow()) {
            // a path with the fillets is not convex: before Android 11 the outline is the rect alone
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                outline.setPath(boundProps.path);
            } else {
                final RectF body = boundProps.body;
                outline.setRoundRect((int) body.left, (int) body.top, (int) body.right, (int) body.bottom, boundProps.radii[0]);
            }
            return;
        }
        BlurredBackgroundDrawable.getOutline(outline, boundProps.boundsWithPadding, boundProps.radii);
    }

    private static Path tmpPath = new Path();
    private static void getOutline(Outline outline, Rect rect, float[] radii) {
        final boolean radiiAreSame = RadiiUtils.radiiAreSame(radii);
        if (radiiAreSame) {
            outline.setRoundRect(rect, Math.min(radii[0], Math.min(rect.width(), rect.height()) / 2f));
        } else {
            if (tmpPath == null) {
                tmpPath = new Path();
            } else {
                tmpPath.rewind();
            }
            tmpPath.addRoundRect(
                rect.left, rect.top,
                rect.right, rect.bottom,
                radii, Path.Direction.CW
            );
            outline.setConvexPath(tmpPath);
        }
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {

    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }



    /* Shadow and stroke params */

    private boolean inAppKeyboardOptimization;

    public void enableInAppKeyboardOptimization() {
        inAppKeyboardOptimization = true;
    }

    private float shadowLayerRadius;
    private float shadowLayerDx;
    private float shadowLayerDy;
    private float shadowAlpha = 1.0f;

    public void setShadowParams(float radius, float dx, float dy) {
        shadowLayerRadius = radius;
        shadowLayerDx = dx;
        shadowLayerDy = dy;
    }

    public void setShadowAlpha(float alpha) {
        shadowAlpha = alpha;
    }

    public void setStrokeWidth(float strokeWidthTop, float strokeWidthBottom) {
        boundProps.strokeWidthTop = strokeWidthTop;
        boundProps.strokeWidthBottom = strokeWidthBottom;
        rimFromColors = null;
    }



    /* Liquid glass and the glass settings */

    private boolean liquidGlassEffectAllowed;
    private int glassSettingsGeneration = GlassEngine.getGlassSettingsGenerationId();

    /** The screen wants the liquid glass here: it is drawn while the glass settings have it on (Android 13+). */
    public void setLiquidGlassEffectAllowed() {
        if (!liquidGlassEffectAllowed) {
            liquidGlassEffectAllowed = true;
            implInvalidated = true;
        }
    }

    public boolean isLiquidGlassEffectEnabled() {
        checkGlassSettings();
        return liquidGlassEffectAllowed && getGlassSettings().isLiquidGlassEnabled && Build.VERSION.SDK_INT >= 33;
    }

    private GlassSource pickSource() {
        if (!getGlassSettings().isBlurEnabled) {
            return staticSource;
        }
        return isLiquidGlassEffectEnabled() ? glassSource : frostedSource;
    }

    @Override
    protected void onGlassSettingsChanged(GlassSettings glassSettings) {
        implInvalidated = true;
        // Switching an ExFullGram material does not necessarily swap the
        // LiquidGlassEffect instance, but it DOES change its shader uniforms.
        // Force a real GPU re-record so refraction and the new tint take effect
        // on reused views, including after switching live/Test identities.
        if (renderNodeImpl != null) {
            renderNodeImpl.invalidate();
        }
        // the tint depends on them too
        updateColors();
        invalidateSelf();
    }

    /** Drawables drawn by hand are not reached by the engine: they see a change of the settings when drawn. */
    private void checkGlassSettings() {
        final int generation = GlassEngine.getGlassSettingsGenerationId();
        if (glassSettingsGeneration != generation) {
            glassSettingsGeneration = generation;
            GlassSettings settings = GlassEngine.getCurrentGlassSettings();
            if (elasticPillLens && Build.VERSION.SDK_INT >= 33
                    && !LiquidGlassTuning.isPowerSaverBlocking()) {
                // Preserve the pill's independently enabled real glass lens
                // across theme/material changes. Every other drawable keeps
                // the engine settings, and power saving still wins.
                settings = new GlassSettings(true, true,
                        settings.liquidMaterial, settings.liquidControls);
            }
            setGlassSettings(settings);
        }
    }



    /* Display list (the render node implementation records, the others draw directly) */

    @Override
    public boolean shouldHaveDisplayList() {
        return resolveImpl() == renderNodeImpl && renderNodeImpl != null;
    }

    @Override
    public void buildDisplayList() {
        updateDisplayList();
    }

    @Override
    public boolean hasDisplayList() {
        return resolveImpl() != renderNodeImpl || renderNodeImpl == null || renderNodeImpl.hasDisplayList();
    }

    public void updateDisplayList() {
        if (resolveImpl() == renderNodeImpl && renderNodeImpl != null) {
            renderNodeImpl.record();
        }
    }

    /** Records the glass again on its next draw, e.g. when what is behind it changed without a scroll. */
    public void invalidateDisplayList() {
        if (renderNodeImpl != null) {
            renderNodeImpl.invalidate();
        }
    }

    @Override
    protected void onAlphaChanged(int oldAlpha, int alpha) {
        if (renderNodeImpl != null) {
            renderNodeImpl.setAlpha(alpha / 255f);
        }
    }



    /* Drawing */

    @Override
    public void draw(@NonNull Canvas canvas) {
        checkThemeColors();
        checkGlassSettings();
        if (boundProps.boundsWithPadding.isEmpty()) {
            return;
        }

        Impl impl = resolveImpl();
        GlassSource drawn = source;
        if (impl == renderNodeImpl && !canvas.isHardwareAccelerated()) {
            // a capture into a bitmap: the source's own fallback, drawn as such a source is drawn
            drawn = softwareSource(getUnwrappedSource());
            impl = directImpl(drawn);
        }
        if (merging && (impl != renderNodeImpl || !isLiquidGlassEffectEnabled())) {
            // shortcut: a software capture skips the merged drop for the few frames of a morph, draw the shapes there if it shows
            return;
        }
        impl.draw(canvas, drawn);
        if (!merging) {
            if (!(elasticPillLens || headerGlassLens) || !isLiquidGlassEffectEnabled()) {
                drawRim(canvas, getAlpha() / 255f);
            }
        }
    }

    private static GlassSource softwareSource(GlassSource source) {
        source = unwrap(source);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && source instanceof GlassSourceRenderNode) {
            final GlassSource fallback = ((GlassSourceRenderNode) source).getFallbackSource();
            return fallback != null ? unwrap(fallback) : source;
        }
        return source;
    }

    private Impl impl;
    private boolean implInvalidated = true;
    private GlassSource resolvedFor;
    private boolean resolvedOpaque;

    private final ImplColor colorImpl = new ImplColor();
    private ImplBitmap bitmapImpl;
    private ImplCanvas canvasImpl;
    // typed as Impl: the render node one is only loaded on Android 10+
    private Impl renderNodeImpl;

    /**
     * The implementation for the source as it is now: a wrapped source may change, a tint may become opaque (the glass
     * without blur), the liquid glass may be switched on or off.
     */
    private Impl resolveImpl() {
        if (implInvalidated) {
            final GlassSource picked = pickSource();
            if (source != picked) {
                source = picked;
                invalidateDisplayList();
            }
        }
        final GlassSource unwrapped = getUnwrappedSource();
        final boolean opaque = Color.alpha(backgroundColor) == 255;
        if (impl == null || implInvalidated || resolvedFor != unwrapped || resolvedOpaque != opaque) {
            implInvalidated = false;
            resolvedFor = unwrapped;
            resolvedOpaque = opaque;

            final Impl newImpl;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && source instanceof BlurredBackgroundDrawableViewFactory.DrawableOwner
                    && !(unwrapped instanceof GlassSourceColor) && !(unwrapped instanceof GlassSourceBitmap)) {
                // the source records into its drawables and tells them when to record again
                if (renderNodeImpl == null) {
                    renderNodeImpl = createRenderNodeImpl();
                }
                newImpl = renderNodeImpl;
            } else {
                newImpl = directImpl(unwrapped);
            }
            if (renderNodeImpl != null) {
                renderNodeImpl.setLiquidGlassEnabled(newImpl == renderNodeImpl && isLiquidGlassEffectEnabled());
            }
            if (impl != newImpl && impl != null) {
                impl.discard();
            }
            impl = newImpl;
        }
        return impl;
    }

    /** The implementation drawing the source directly. */
    private Impl directImpl(GlassSource source) {
        source = unwrap(source);
        if (Color.alpha(backgroundColor) == 255 || source instanceof GlassSourceColor) {
            return colorImpl;
        }
        if (source instanceof GlassSourceBitmap) {
            if (bitmapImpl == null) {
                bitmapImpl = new ImplBitmap();
            }
            return bitmapImpl;
        }
        if (canvasImpl == null) {
            canvasImpl = new ImplCanvas();
        }
        return canvasImpl;
    }

    @RequiresApi(api = Build.VERSION_CODES.Q)
    private Impl createRenderNodeImpl() {
        final Impl impl = new ImplRenderNode();
        impl.setClipToOutline(clipToOutline);
        impl.setAlpha(getAlpha() / 255f);
        impl.onBoundPropsChanged();
        return impl;
    }

    private abstract static class Impl {
        abstract void draw(Canvas canvas, GlassSource source);

        void discard() {

        }

        /* The render node implementation's own */

        void setClipToOutline(boolean clipToOutline) {

        }

        void setAlpha(float alpha) {

        }

        void invalidate() {

        }

        boolean hasDisplayList() {
            return true;
        }

        void record() {

        }

        void setLiquidGlassEnabled(boolean enabled) {

        }

        void onBoundPropsChanged() {

        }

        void onColorsChanged() {

        }
    }

    /** An opaque tint or a color source: the fill and the shadow as a nine-patch, baked once per color. */
    private final class ImplColor extends Impl {
        private final Blur3HashImpl hashBuilder = new Blur3HashImpl();
        private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect ninePatchPadding = new Rect();
        private NinePatchDrawable ninePatch;
        private long ninePatchHash;
        private final Bitmap[] ninePatchRef = new Bitmap[1];

        @Override
        void draw(Canvas canvas, GlassSource source) {
            final GlassSource unwrapped = unwrap(source);
            final int sourceColor = Color.alpha(backgroundColor) != 255 && unwrapped instanceof GlassSourceColor
                ? ((GlassSourceColor) unwrapped).getColor() : 0;
            drawFill(canvas, ColorUtils.compositeColors(backgroundColor, sourceColor));
        }

        /** The fill (may be transparent: the shadow alone) in the shape. */
        void drawFill(Canvas canvas, int fillColor) {
            if (Color.alpha(fillColor) == 0 && Color.alpha(shadowColor) == 0) {
                return;
            }
            if (boundProps.hasArrow()) {
                // not sliceable: the path with its shadow
                final float alpha = getAlpha() / 255f;
                arrowPaint.setColor(Theme.multAlpha(fillColor, alpha));
                final int shadow = Theme.multAlpha(shadowColor, alpha * shadowAlpha);
                if (Color.alpha(shadow) != 0) {
                    arrowPaint.setShadowLayer(shadowLayerRadius, shadowLayerDx, shadowLayerDy, shadow);
                } else {
                    arrowPaint.clearShadowLayer();
                }
                canvas.drawPath(boundProps.path, arrowPaint);
                return;
            }
            final NinePatchDrawable ninePatch = check(fillColor);
            final Rect b = boundProps.boundsWithPadding;
            ninePatch.setBounds(
                b.left - ninePatchPadding.left,
                b.top - ninePatchPadding.top,
                b.right + ninePatchPadding.right,
                b.bottom + ninePatchPadding.bottom
            );
            ninePatch.setAlpha(getAlpha());
            ninePatch.draw(canvas);
        }

        /** The fill (may be transparent) with the shadow, for the current radii and shadow. */
        NinePatchDrawable check(int fillColor) {
            hashBuilder.start();
            hashBuilder.add(fillColor);
            hashBuilder.add(shadowColor);
            hashBuilder.add(boundProps.radii);
            hashBuilder.addF(shadowLayerRadius);
            hashBuilder.addF(shadowLayerDx);
            hashBuilder.addF(shadowLayerDy);
            final long hash = hashBuilder.get();

            if (ninePatch == null || ninePatchHash != hash) {
                ninePatchHash = hash;
                final int colorHint = Color.alpha(fillColor) == 255 ? fillColor : NinePatchBuilder.NO_COLOR;
                ninePatch = NinePatchBuilder.createNinePatch(
                    ninePatchRef,
                    fillColor,
                    boundProps.radii,
                    shadowLayerRadius,
                    shadowColor,
                    shadowLayerDx,
                    shadowLayerDy,
                    colorHint
                );
                ninePatch.getPadding(ninePatchPadding);
            }
            return ninePatch;
        }
    }

    /** A bitmap source: its shader in the shape, over the shadow of a transparent nine-patch. */
    private final class ImplBitmap extends Impl {
        private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix shaderMatrix = new Matrix();
        private WeakReference<Bitmap> bitmapInShader = new WeakReference<>(null);
        private @Nullable BitmapShader bitmapShader;

        {
            bitmapPaint.setFilterBitmap(true);
        }

        @Override
        void draw(Canvas canvas, GlassSource s) {
            final GlassSourceBitmap source = (GlassSourceBitmap) unwrap(s);
            final int alpha = getAlpha();
            final Bitmap newBitmap = source.getBitmap();
            if (newBitmap != bitmapInShader.get()) {
                bitmapInShader = new WeakReference<>(newBitmap);
                if (newBitmap != null && !newBitmap.isRecycled()) {
                    bitmapShader = new BitmapShader(newBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                    bitmapPaint.setShader(bitmapShader);
                } else {
                    bitmapShader = null;
                    bitmapPaint.setShader(null);
                }
            }

            if (Color.alpha(shadowColor) > 0) {
                colorImpl.drawFill(canvas, 0);
            }

            if (bitmapShader != null && newBitmap != null && !newBitmap.isRecycled() && alpha > 0) {
                shaderMatrix.set(source.getMatrix());
                shaderMatrix.postTranslate(-getSourceOffsetX(), -getSourceOffsetY());
                bitmapShader.setLocalMatrix(shaderMatrix);
                bitmapPaint.setAlpha(alpha);
                boundProps.draw(canvas, bitmapPaint);
            }

            final int backgroundColor = Theme.multAlpha(BlurredBackgroundDrawable.this.backgroundColor, alpha / 255f);
            if (Color.alpha(backgroundColor) > 0) {
                fillPaint.setColor(backgroundColor);
                boundProps.draw(canvas, fillPaint);
            }
        }
    }

    /** Any source: drawn into the shape on every draw, under the tint. */
    private final class ImplCanvas extends Impl {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        {
            shadowPaint.setColor(0);
        }

        @Override
        void draw(Canvas canvas, GlassSource source) {
            final int alpha = getAlpha();
            if (alpha == 0) {
                return;
            }

            final int backgroundColor = Theme.multAlpha(BlurredBackgroundDrawable.this.backgroundColor, alpha / 255f);
            if (Color.alpha(shadowColor) > 0 && alpha == 255 && shadowAlpha > 0) {
                shadowPaint.setShadowLayer(shadowLayerRadius, shadowLayerDx, shadowLayerDy, Theme.multAlpha(shadowColor, shadowAlpha));
                boundProps.drawShadows(canvas, shadowPaint, inAppKeyboardOptimization);
            }

            final Rect b = boundProps.boundsWithPadding;
            final float sL = b.left + getSourceOffsetX();
            final float sT = b.top + getSourceOffsetY();
            final float sR = b.right + getSourceOffsetX();
            final float sB = b.bottom + getSourceOffsetY();

            final boolean needSaveLayer = alpha != 255;
            if (needSaveLayer) {
                canvas.saveLayerAlpha(b.left, b.top, b.right, b.bottom, alpha);
            }

            canvas.save();
            canvas.clipPath(boundProps.path);
            canvas.translate(b.left, b.top);
            canvas.translate(-sL, -sT);
            source.draw(canvas, sL, sT, sR, sB);
            canvas.restore();

            if (Color.alpha(backgroundColor) > 0) {
                fillPaint.setColor(backgroundColor);
                boundProps.draw(canvas, fillPaint);
            }

            if (needSaveLayer) {
                canvas.restore();
            }
        }
    }

    /**
     * A source that keeps track of its drawables (Android 10+): recorded into a render node, recorded again when the
     * source, the bounds, the position or the colors change. The liquid glass effect works on the recorded source.
     */
    @RequiresApi(api = Build.VERSION_CODES.Q)
    private final class ImplRenderNode extends Impl {
        // a 1dp blur in the design
        private final float OUTLINE_SHADOW_RADIUS = dpf2(0.55f);

        private final Outline outline = new Outline();
        private final Rect outlineRect = new Rect();
        private final RenderNode renderNode = new RenderNode("BlurredNode");
        private final RenderNode renderNodeFill = new RenderNode("BlurredFill");
        private final Paint paintShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private LiquidGlassEffect liquidGlassEffect;
        private boolean invalidated = true;
        private boolean clipToOutline = true;
        private int lastAaPad;
        private final RectF sourceBounds = new RectF();
        private float[] nodeShapes = new float[0];

        private int floatingAaPad() {
            return !merging && !clipToOutline && liquidGlassEffect != null
                    && headerGlassLens && !elasticPillLens
                    && !boundProps.hasArrow() && !boundProps.boundsWithPadding.isEmpty()
                    && Color.alpha(backgroundColor) < 255
                    && Build.VERSION.SDK_INT >= 33 && LiquidGlassEffect.engineActive()
                    ? Math.max(2, dp(1)) : 0;
        }

        /** How much the lens is downsampled: as the source is. */
        private int getLensDownsample() {
            if (liquidGlassEffect == null || Build.VERSION.SDK_INT < 33 || !(source instanceof GlassFadeBlurredDrawable.GlassFadeDownsampledSource)) {
                return 1;
            }
            // The engine's hairline rim and the header glass's edge fall under one pixel of the source grid and are
            // blown up into blocks, so the lens runs in screen pixels over the already smooth blur.
            if (LiquidGlassEffect.engineActive() || (headerGlassLens && !elasticPillLens)) {
                return 1;
            }
            final GlassFadeBlurredDrawable.GlassFadeDownsampledSource downsampled = (GlassFadeBlurredDrawable.GlassFadeDownsampledSource) source;
            if (!downsampled.isDownsampledSourceSupported()) {
                return 1;
            }
            return Math.max(downsampled.getDownsample(), 1);
        }

        ImplRenderNode() {
            renderNode.setClipToOutline(true);
            renderNode.setClipToBounds(true);
            paintShadow.setColor(0);
        }

        @Override
        void setClipToOutline(boolean clipToOutline) {
            this.clipToOutline = clipToOutline;
            // the arrow's path is not an outline every Android clips by: the canvas clips it; merged shapes cut themselves
            renderNode.setClipToOutline(clipToOutline && !boundProps.hasArrow() && !merging);
            if (floatingAaPad() != lastAaPad) {
                invalidated = true;
            }
        }

        @Override
        void setAlpha(float alpha) {
            renderNode.setAlpha(alpha);
        }

        @Override
        void invalidate() {
            invalidated = true;
        }

        @Override
        boolean hasDisplayList() {
            return renderNode.hasDisplayList();
        }

        @Override
        void setLiquidGlassEnabled(boolean enabled) {
            if (enabled == (liquidGlassEffect != null) || Build.VERSION.SDK_INT < 33) {
                return;
            }
            if (enabled) {
                liquidGlassEffect = headerGlassLens && !elasticPillLens
                        ? new LiquidGlassEffect(renderNodeFill, false, true)
                        : new LiquidGlassEffect(renderNodeFill, elasticPillLens);
            } else {
                liquidGlassEffect = null;
                renderNodeFill.setRenderEffect(null);
            }
            invalidated = true;
        }

        @Override
        void onBoundPropsChanged() {
            final Rect b = boundProps.boundsWithPadding;
            outlineRect.set(0, 0, b.width(), b.height());
            getOutline(outline, outlineRect, boundProps.radii);
            outline.setAlpha(1);

            if (!b.isEmpty()) {
                final int aa = floatingAaPad();
                lastAaPad = aa;
                renderNodeFill.setPosition(0, 0, b.width() + aa * 2, b.height() + aa * 2);
                renderNode.setPosition(0, 0, b.width() + aa * 2, b.height() + aa * 2);
                renderNode.setOutline(outline);
                renderNode.setClipToOutline(clipToOutline && !boundProps.hasArrow() && !merging);
                invalidated = true;
            }
        }

        @Override
        void onColorsChanged() {
            invalidated = true;
        }

        @Override
        void record() {
            invalidated = false;
            final int aa = floatingAaPad();
            lastAaPad = aa;
            final Rect b = boundProps.boundsWithPadding;
            final float sL = b.left - aa + getSourceOffsetX();
            final float sT = b.top - aa + getSourceOffsetY();
            final float sR = b.right + aa + getSourceOffsetX();
            final float sB = b.bottom + aa + getSourceOffsetY();

            // the lens works in the pixels of the source, on their grid, as a progressive blur does
            final int downsample = getLensDownsample();
            final float originX, originY;
            if (downsample > 1) {
                final GlassFadeBlurredDrawable.GlassFadeDownsampledSource downsampled = (GlassFadeBlurredDrawable.GlassFadeDownsampledSource) source;
                originX = GlassFadeBlurredDrawable.alignDownsampleOrigin(sL, downsampled.getDownsampleOffsetX(), downsample) - downsample;
                originY = GlassFadeBlurredDrawable.alignDownsampleOrigin(sT, downsampled.getDownsampleOffsetY(), downsample) - downsample;
                renderNodeFill.setPosition(0, 0,
                    (int) Math.ceil((sR - originX) / downsample) + 1,
                    (int) Math.ceil((sB - originY) / downsample) + 1);
            } else {
                originX = sL;
                originY = sT;
                renderNodeFill.setPosition(0, 0, b.width() + aa * 2, b.height() + aa * 2);
            }
            renderNode.setPosition(0, 0, b.width() + aa * 2, b.height() + aa * 2);
            renderNodeFill.setPivotX(0f);
            renderNodeFill.setPivotY(0f);
            renderNodeFill.setScaleX(downsample);
            renderNodeFill.setScaleY(downsample);
            renderNodeFill.setTranslationX(originX - sL);
            renderNodeFill.setTranslationY(originY - sT);

            if (liquidGlassEffect != null && Build.VERSION.SDK_INT >= 33) {
                final RectF body = boundProps.body;
                final float thicknessFactor = elasticPillLens ? 0.44f : (headerGlassLens ? 0.40f : 0.20f);
                final int defaultThicknessDp = LiquidGlassTuning.isActive()
                        ? LiquidGlassTuning.thicknessDp(headerGlassLens)
                        : (headerGlassLens ? 15 : 11);
                final int thickness = Math.max(Math.min(
                    boundProps.liquidThickness <= 0
                            ? dp(defaultThicknessDp)
                            : boundProps.liquidThickness,
                    (int) (Math.min(body.width(), body.height()) * thicknessFactor)), 1);

                // the single lens takes its numbers from the shape's size, the same for every call site
                final boolean engine = LiquidGlassEffect.engineActive();
                final float lensThickness = engine
                        // merged: the drops' own size, as each panel's glass takes it, not the box around them
                        ? LiquidGlassOptics.bevel(merging ? mergeMinSide : Math.min(body.width(), body.height()), AndroidUtilities.density,
                                LiquidGlassTuning.thicknessDp())
                        : thickness;

                if (boundProps.hasArrow()) {
                    // the stripe the arrow changes, with the lens' band past its fillets, but clear of the corners
                    final float stripe = Math.max(boundProps.arrowHalfBase, Math.min(boundProps.arrowHalfBase + lensThickness + 1,
                        Math.min(boundProps.arrowFreeStart, boundProps.arrowFreeEnd)));
                    liquidGlassEffect.setArrow(
                        boundProps.arrowAxisX() - body.centerX(), boundProps.arrowAxisY() - body.centerY(),
                        boundProps.arrowDirX(), boundProps.arrowDirY(),
                        boundProps.arrowHeight, Math.min(boundProps.arrowTipRadius, boundProps.arrowHeight), boundProps.arrowFilletRadius,
                        stripe);
                } else {
                    liquidGlassEffect.clearArrow();
                }
                if (merging) {
                    // the shapes into the node's pixels: it starts at the padded bounds, the engine does not downsample it
                    final int stride = mergeStride;
                    if (nodeShapes.length < LiquidGlassEffect.MERGE_MAX * stride) {
                        nodeShapes = new float[LiquidGlassEffect.MERGE_MAX * stride];
                    }
                    for (int i = 0; i < mergeCount; i++) {
                        final int o = i * stride;
                        System.arraycopy(mergeShapes, o, nodeShapes, o, stride);
                        nodeShapes[o] -= b.left;
                        nodeShapes[o + 1] -= b.top;
                        nodeShapes[o + 2] -= b.left;
                        nodeShapes[o + 3] -= b.top;
                        nodeShapes[o + 6] -= b.left;
                        nodeShapes[o + 7] -= b.top;
                    }
                    liquidGlassEffect.setMergeShapes(nodeShapes, mergeCount, mergeK, mergeFillColor, stride);
                    liquidGlassEffect.setMergeOptics(hasMergeRoleOptics ? mergeRoleOptics : null, mergeChroma);
                    liquidGlassEffect.setMergeShapeSmoothness(hasMergeShapeK ? mergeShapeK : null, mergeCount);
                    liquidGlassEffect.setMergeShapeMetrics(
                        hasMergeShapeMetrics ? mergeShapeScale : null,
                        hasMergeShapeMetrics ? mergeShapeBevel : null,
                        mergeCount);
                } else {
                    liquidGlassEffect.clearMergeShapes();
                }
                final float refractionMult = headerGlassLens
                        ? LiquidGlassTuning.headerRefractionScale()
                        : LiquidGlassTuning.refractionScale();
                final float lensIntensity = !engine ? boundProps.liquidIntensity * refractionMult
                        : elasticPillLens ? LiquidGlassOptics.pillBend(LiquidGlassTuning.refractionScale())
                        : LiquidGlassOptics.bend(LiquidGlassTuning.refractionScale());
                liquidGlassEffect.update(
                    body.width(), body.height(),
                    body.left - (b.left - aa), body.top - (b.top - aa),
                    boundProps.shaderRadii[0], boundProps.shaderRadii[2], boundProps.shaderRadii[4], boundProps.shaderRadii[6],
                    lensThickness,
                    lensIntensity,
                    boundProps.liquidIndex,
                    backgroundColor,
                    Float.isNaN(elasticPressOverride)
                            ? (LiquidGlassTuning.motionEnabled() ? pressProgress : 0f)
                            : elasticPressOverride,
                    Float.isNaN(liquidShineOverride)
                            ? (headerGlassLens && !engine ? LiquidGlassTuning.headerShine() : LiquidGlassTuning.shine())
                            : liquidShineOverride,
                    Float.isNaN(liquidLightAngleOverride)
                            ? LiquidGlassTuning.lightAngleRadians() : liquidLightAngleOverride,
                    Float.isNaN(liquidMotionPhaseOverride)
                            // only the moving pill turns its light with its place: still glass keeps the 45deg rim
                            // (turned by its place on screen, a long pill showed two flat lines instead of lit corners)
                            ? (LiquidGlassTuning.motionEnabled()
                                    ? pressProgress * .5f + (elasticPillLens ? (getSourceOffsetX() + getSourceOffsetY()) * .0015f : 0f) : 0f)
                            : liquidMotionPhaseOverride,
                    LiquidGlassTuning.adaptiveLightEnabled() ? 1f : 0f,
                    originX - sL, originY - sT,
                    downsample
                );
            }

            Canvas c = renderNodeFill.beginRecording();
            if (downsample > 1) {
                sourceBounds.set(sL, sT, sR, sB);
                ((GlassFadeBlurredDrawable.GlassFadeDownsampledSource) source).drawDownsampled(c, sourceBounds, downsample, originX, originY);
            } else {
                c.save();
                c.translate(-sL, -sT);
                source.draw(c, sL, sT, sR, sB);
                c.restore();
            }
            renderNodeFill.endRecording();

            c = renderNode.beginRecording();
            if (Color.alpha(backgroundColor) == 255) {
                // nothing shows through an opaque tint (the glass without blur)
                c.drawColor(backgroundColor);
            } else {
                c.drawRenderNode(renderNodeFill);
                if (liquidGlassEffect == null && Color.alpha(backgroundColor) != 0) {
                    c.drawColor(backgroundColor);
                }
            }
            renderNode.endRecording();
        }

        @Override
        void draw(Canvas canvas, GlassSource source) {
            if (floatingAaPad() != lastAaPad || !renderNode.hasDisplayList() || invalidated) {
                record();
            }

            if (!(merging && mergeStride >= LiquidGlassEffect.MERGE_STRIDE_EXT)) {
                final int color = Theme.multAlpha(shadowColor, renderNode.getAlpha() * shadowAlpha);
                if (Color.alpha(color) != 0) {
                    paintShadow.setShadowLayer(shadowLayerRadius, shadowLayerDx, shadowLayerDy, color);
                    drawShadows(canvas);
                }
                final int outlineShadow = Theme.multAlpha(outlineShadowColor, renderNode.getAlpha() * shadowAlpha);
                if (Color.alpha(outlineShadow) != 0) {
                    paintShadow.setShadowLayer(OUTLINE_SHADOW_RADIUS, 0, 0, outlineShadow);
                    drawShadows(canvas);
                }
            }

            final Rect b = boundProps.boundsWithPadding;
            canvas.save();
            if (boundProps.hasArrow()) {
                canvas.clipPath(boundProps.path);
            }
            canvas.translate(b.left - lastAaPad, b.top - lastAaPad);
            canvas.drawRenderNode(renderNode);
            canvas.restore();
        }

        /** The shadow of the shape, or of every merged shape at once, so their overlap does not darken twice. */
        private void drawShadows(Canvas canvas) {
            if (merging) {
                if (mergeStride < LiquidGlassEffect.MERGE_STRIDE_EXT) {
                    canvas.drawPath(mergePath, paintShadow);
                }
            } else {
                boundProps.drawShadows(canvas, paintShadow, inAppKeyboardOptimization);
            }
        }

        @Override
        void discard() {
            renderNode.discardDisplayList();
            renderNodeFill.discardDisplayList();
            invalidated = true;
        }
    }
}
