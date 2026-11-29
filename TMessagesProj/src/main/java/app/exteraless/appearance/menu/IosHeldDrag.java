package app.exteraless.appearance.menu;

import android.view.MotionEvent;
import android.view.ViewConfiguration;

import org.telegram.ui.ActionBar.ActionBarPopupWindow;

/**
 * The finger that held a message open slides onto a menu item. The gesture still belongs to the chat's window, so the
 * activity hands it to the menu, whose own drag selection does the rest.
 */
public final class IosHeldDrag {
    private static ActionBarPopupWindow.ActionBarPopupWindowLayout menu;
    private static float x, y, startX, startY;
    private static boolean down, dragging;

    private IosHeldDrag() {
    }

    /** Call as the held menu shows; does nothing when the finger is already up. */
    public static void arm(ActionBarPopupWindow.ActionBarPopupWindowLayout layout) {
        if (down) {
            menu = layout;
            startX = x;
            startY = y;
            dragging = false;
        }
    }

    /**
     * Sees every touch of the activity before its views do.
     *
     * @return true when the event is the menu's alone; the first dragged one goes on to the views as a cancel
     */
    public static boolean onActivityTouch(MotionEvent ev) {
        final int action = ev.getActionMasked();
        final boolean lifted = action == MotionEvent.ACTION_POINTER_UP && ev.getActionIndex() == 0;
        final boolean end = lifted || action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
        x = ev.getRawX();
        y = ev.getRawY();
        if (action == MotionEvent.ACTION_DOWN) {
            menu = null;
            down = true;
        } else if (end) {
            down = false;
        }
        if (menu == null) {
            return false;
        }
        final ActionBarPopupWindow.ActionBarPopupWindowLayout target = menu;
        if (end) {
            menu = null;
        }
        boolean first = false;
        if (!dragging) {
            final float slop = ViewConfiguration.get(target.getContext()).getScaledTouchSlop();
            // until the finger really moves, letting go chooses nothing
            if (action != MotionEvent.ACTION_MOVE || !target.isAttachedToWindow() || Math.hypot(x - startX, y - startY) <= slop) {
                return false;
            }
            dragging = first = true;
            send(target, ev, MotionEvent.ACTION_DOWN, startX, startY);
        }
        if (target.isAttachedToWindow()) {
            if (action == MotionEvent.ACTION_MOVE) {
                send(target, ev, MotionEvent.ACTION_MOVE, x, y);
            } else if (end) {
                // a cancel clears the highlight and leaves the menu open
                final boolean choose = action == MotionEvent.ACTION_UP && isInside(target, x, y);
                send(target, ev, choose ? MotionEvent.ACTION_UP : MotionEvent.ACTION_CANCEL, x, y);
            }
        }
        if (first) {
            ev.setAction(MotionEvent.ACTION_CANCEL); // the chat lets go: no scroll, reply swipe or back gesture
            return false;
        }
        return true;
    }

    private static boolean isInside(ActionBarPopupWindow.ActionBarPopupWindowLayout view, float rawX, float rawY) {
        final int[] location = new int[2];
        view.getLocationOnScreen(location);
        return rawX >= location[0] && rawX < location[0] + view.getWidth() * view.getScaleX()
                && rawY >= location[1] && rawY < location[1] + view.getHeight() * view.getScaleY();
    }

    private static void send(ActionBarPopupWindow.ActionBarPopupWindowLayout view, MotionEvent source, int action, float rawX, float rawY) {
        final int[] location = new int[2];
        view.getLocationOnScreen(location);
        // built in screen coordinates, then moved to the menu's: the raw position stays on the screen
        final MotionEvent event = MotionEvent.obtain(source.getDownTime(), source.getEventTime(), action, rawX, rawY, 0);
        event.offsetLocation(-location[0], -location[1]);
        view.dispatchTouchEvent(event);
        event.recycle();
    }
}
