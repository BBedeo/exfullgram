package org.telegram.ui.Components.chat;

import android.graphics.RectF;
import android.view.View;

import app.exteraless.appearance.GlassMorph;

/** A chat bottom panel's glass, as shapes the liquid glass morph flows between (see {@link GlassMorphController}). */
public interface GlassShapeSource {

    /**
     * The panel's glass shapes in {@code container}'s coordinates, as it stands when fully shown:
     * {@link GlassMorph#STRIDE} floats each, at most {@link GlassMorph#MAX}. Returns their count.
     */
    int fillGlassShapes(View container, float[] out);

    /** Turns the panel's own glass (and its colour fill) off while the morph draws it; the content stays. */
    void setGlassSuppressed(boolean suppressed);

    /** The colour of the shapes with fill, 0 when there are none. */
    default int getFillColor() {
        return 0;
    }

    /** Where the colour of a filled shape lies inside it: horizontal and vertical inset, corner radius. */
    default void getFillInset(float[] out) {
        out[0] = out[1] = out[2] = 0f;
    }

    /** The view's rect in the container's coordinates, its own and its parents' translations included, inset. */
    static boolean boundsIn(View view, View container, float inset, RectF out) {
        float x = 0, y = 0;
        View v = view;
        while (v != container) {
            if (v == null) {
                return false; // not inside the container
            }
            x += v.getLeft() + v.getTranslationX();
            y += v.getTop() + v.getTranslationY();
            v = v.getParent() instanceof View ? (View) v.getParent() : null;
        }
        out.set(x + inset, y + inset, x + view.getWidth() - inset, y + view.getHeight() - inset);
        return out.width() > 0 && out.height() > 0;
    }

    /** Writes one shape at index {@code i}; returns {@code i + 1}. */
    static int put(float[] out, int i, RectF r, float radius, float fill) {
        final int o = i * GlassMorph.STRIDE;
        out[o] = r.left;
        out[o + 1] = r.top;
        out[o + 2] = r.right;
        out[o + 3] = r.bottom;
        out[o + 4] = Math.min(radius, Math.min(r.width(), r.height()) / 2f);
        out[o + 5] = fill;
        return i + 1;
    }
}
