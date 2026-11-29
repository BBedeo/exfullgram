package app.exteraless.appearance.menu;

/**
 * Geometry, motion and gestures of the iOS message menu: reactions, the lifted message under them, the menu under it.
 * Plain Java: {@code scripts/check_ios_message_menu.py} runs it alone.
 */
public final class IosMessageMenuLayout {
    public static final int MODE_TAP = 0;
    public static final int MODE_HOLD = 1;
    public static final int MODE_BOTH = 2;
    public static final float MIN_SCALE = 0.6f;

    public final float menuHeight;
    public final float scale;
    /** How much of the scaled message fits: a longer one loses its top. */
    public final float visibleHeight;
    public final float visibleTop;
    /** Top of the whole scaled message: above {@link #visibleTop} when it is clipped. */
    public final float drawnTop;
    public final float popupY;
    /** The transparent gap in the popup between the reactions and the menu. */
    public final float spacer;
    private final boolean clipped;

    private IosMessageMenuLayout(float menuHeight, float scale, float visibleHeight, float visibleTop,
                                 float messageHeight, float reactionsHeight, float gap) {
        this.menuHeight = menuHeight;
        this.scale = scale;
        this.visibleHeight = visibleHeight;
        this.visibleTop = visibleTop;
        drawnTop = visibleTop + visibleHeight - messageHeight * scale;
        popupY = visibleTop - (reactionsHeight > 0 ? reactionsHeight + gap : 0);
        spacer = visibleHeight + gap + (reactionsHeight > 0 ? gap : 0);
        clipped = visibleHeight < messageHeight * scale - 0.5f;
    }

    /**
     * The message keeps its place when the block around it fits there. When it cannot fit, the menu shrinks to no less
     * than half of the area, then the message shrinks to {@link #MIN_SCALE}, then its top is cut.
     */
    public static IosMessageMenuLayout compute(float areaTop, float areaBottom, float reactionsHeight,
                                               float messageTop, float messageHeight, float menuHeight, float gap) {
        final float area = areaBottom - areaTop;
        final float extra = reactionsHeight > 0 ? reactionsHeight + gap : 0;
        final float room = area - extra - gap;
        float menu = menuHeight, scale = 1, visible = messageHeight;
        if (messageHeight + menuHeight > room) {
            final float minMessage = Math.min(messageHeight * MIN_SCALE, Math.max(0, room * 0.28f));
            menu = Math.max(0, Math.min(room, Math.min(menuHeight, Math.max(area / 2, room - minMessage))));
            final float space = room - menu;
            if (messageHeight > 0) {
                scale = Math.max(MIN_SCALE, Math.min(1, space / messageHeight));
            }
            visible = Math.max(0, Math.min(messageHeight * scale, space));
        }
        final float top = Math.max(areaTop + extra, Math.min(areaBottom - menu - gap - visible, messageTop));
        return new IosMessageMenuLayout(menu, scale, visible, top, messageHeight, reactionsHeight, gap);
    }

    /** Top edge of the message's clip, from the list's own edge to the visible top as it lifts. */
    public float clipTop(float areaTop, float progress) {
        return clipped ? areaTop + (visibleTop - areaTop) * Math.min(1, progress) : areaTop;
    }

    /** Opening curve over linear time 0..1: gentle launch with ~3% overshoot and smooth settle. */
    public static float spring(float t) {
        if (t >= 1) {
            return 1;
        }
        t = Math.max(0, t);
        return (float) (1 - Math.exp(-5.2 * t) * (Math.cos(4.6 * t) + 0.55 * Math.sin(4.6 * t)));
    }

    /** Closing curve: from the reached progress back to zero, easing out. */
    public static float close(float from, float t) {
        final float left = 1 - Math.max(0, Math.min(1, t));
        return from * left * left * left;
    }

    /** A tap on a message opens its menu. */
    public static boolean tapOpens(boolean enabled, int mode) {
        return !enabled || mode != MODE_HOLD;
    }

    /** A hold on a message bubble opens its menu instead of selecting. */
    public static boolean holdOpens(boolean enabled, int mode) {
        return enabled && mode != MODE_TAP;
    }
}
