package org.telegram.utils.glass.source;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.capture.IBlur3Capture;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.utils.glass.fade.GlassFadeBlurredDrawable;

import me.vkryl.core.reference.ReferenceList;

/**
 * One source going over to another by alpha, e.g. a menu growing out of a glass button into frosted glass.
 * Its drawables record it into their display lists: they are recorded again as the progress changes.
 */
public final class GlassSourceCrossfade implements GlassSource, BlurredBackgroundDrawableViewFactory.DrawableOwner, GlassFadeBlurredDrawable.GlassFadeDownsampledSource {
    private final GlassSource from;
    private final GlassSource to;
    private final ReferenceList<BlurredBackgroundDrawable> drawables = new ReferenceList<>();
    private float progress;

    public GlassSourceCrossfade(@NonNull GlassSource from, @NonNull GlassSource to) {
        this.from = from;
        this.to = to;
    }

    /** 0 is the first source, 1 the second one. */
    public void setProgress(float progress) {
        if (this.progress != progress) {
            this.progress = progress;
            for (BlurredBackgroundDrawable drawable : drawables) {
                drawable.updateColors();
                drawable.invalidateSelf();
            }
        }
    }

    public float getProgress() {
        return progress;
    }

    /* The header under an open menu */

    @Nullable
    private IBlur3Capture header;
    private RenderNode headerNode;
    private final RectF headerPosition = new RectF();

    /**
     * What is on the screen over the content of both sources and under this glass: the header, the panels below it.
     * The sources have only the content, so a menu over the header erased it. Drawn in the coordinates of the sources,
     * blurred; only for the menus: the glass of the header itself must not see it.
     */
    public void setHeader(@Nullable IBlur3Capture header) {
        this.header = header;
    }

    private boolean hasHeader(Canvas canvas) {
        // without the blur (before Android 12, a software capture) its sharp texts would mix with the rows of the menu
        return header != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canvas.isHardwareAccelerated();
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    private void drawHeader(Canvas canvas, float left, float top, float right, float bottom) {
        if (right <= left || bottom <= top) {
            return;
        }
        if (headerNode == null) {
            headerNode = new RenderNode("MenuGlassHeader");
            headerNode.setRenderEffect(RenderEffect.createBlurEffect(dpf2(8), dpf2(8), Shader.TileMode.CLAMP));
        }
        // with the reach of the blur, so the edges of the glass have what is just outside of them
        final int reach = dp(16);
        headerNode.setPosition((int) left - reach, (int) top - reach, (int) right + reach, (int) bottom + reach);
        headerPosition.set(headerNode.getLeft(), headerNode.getTop(), headerNode.getRight(), headerNode.getBottom());
        final Canvas c = headerNode.beginRecording();
        try {
            c.translate(-headerPosition.left, -headerPosition.top);
            header.capture(c, headerPosition);
        } finally {
            headerNode.endRecording();
        }
        canvas.drawRenderNode(headerNode);
    }

    @Override
    public void draw(@NonNull Canvas canvas, float left, float top, float right, float bottom) {
        if (progress < 1f) {
            from.draw(canvas, left, top, right, bottom);
        }
        if (progress > 0f) {
            if (progress < 1f) {
                canvas.saveLayerAlpha(left, top, right, bottom, (int) (0xFF * progress));
            }
            to.draw(canvas, left, top, right, bottom);
            if (progress < 1f) {
                canvas.restore();
            }
        }
        if (hasHeader(canvas)) {
            drawHeader(canvas, left, top, right, bottom);
        }
    }

    /* Downsampled, for the lens: the finer of the two, the other one is on its grid */

    @Nullable
    private static GlassFadeBlurredDrawable.GlassFadeDownsampledSource downsampled(GlassSource source) {
        if (source instanceof GlassFadeBlurredDrawable.GlassFadeDownsampledSource) {
            final GlassFadeBlurredDrawable.GlassFadeDownsampledSource d = (GlassFadeBlurredDrawable.GlassFadeDownsampledSource) source;
            return d.isDownsampledSourceSupported() ? d : null;
        }
        return null;
    }

    @Override
    public boolean isDownsampledSourceSupported() {
        return downsampled(from) != null && downsampled(to) != null;
    }

    private GlassFadeBlurredDrawable.GlassFadeDownsampledSource finer() {
        final GlassFadeBlurredDrawable.GlassFadeDownsampledSource a = downsampled(from), b = downsampled(to);
        return a.getDownsample() <= b.getDownsample() ? a : b;
    }

    @Override
    public int getDownsample() {
        return finer().getDownsample();
    }

    @Override
    public int getDownsampleOffsetX() {
        return finer().getDownsampleOffsetX();
    }

    @Override
    public int getDownsampleOffsetY() {
        return finer().getDownsampleOffsetY();
    }

    @Override
    public void drawDownsampled(@NonNull Canvas canvas, @NonNull RectF boundsRelativeRoot, int targetDownsample, float targetOriginX, float targetOriginY) {
        if (progress < 1f) {
            downsampled(from).drawDownsampled(canvas, boundsRelativeRoot, targetDownsample, targetOriginX, targetOriginY);
        }
        if (progress > 0f) {
            if (progress < 1f) {
                canvas.saveLayerAlpha(null, (int) (0xFF * progress));
            }
            downsampled(to).drawDownsampled(canvas, boundsRelativeRoot, targetDownsample, targetOriginX, targetOriginY);
            if (progress < 1f) {
                canvas.restore();
            }
        }
        if (hasHeader(canvas)) {
            canvas.save();
            canvas.scale(1f / targetDownsample, 1f / targetDownsample);
            canvas.translate(-targetOriginX, -targetOriginY);
            drawHeader(canvas, boundsRelativeRoot.left, boundsRelativeRoot.top, boundsRelativeRoot.right, boundsRelativeRoot.bottom);
            canvas.restore();
        }
    }

    @Override
    public BlurredBackgroundDrawable createDrawable() {
        final BlurredBackgroundDrawable drawable = new BlurredBackgroundDrawable(this);
        attachDrawable(drawable);
        return drawable;
    }

    @Override
    public void attachDrawable(BlurredBackgroundDrawable drawable) {
        drawables.add(drawable);
    }
}
