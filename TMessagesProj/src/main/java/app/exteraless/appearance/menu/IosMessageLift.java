package app.exteraless.appearance.menu;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.view.View;
import android.view.animation.LinearInterpolator;

import org.telegram.messenger.LiteMode;
import org.telegram.messenger.MessageObject;
import org.telegram.ui.Cells.ChatMessageCell;

/**
 * The lifted message of the iOS message menu: which cells it takes, and one matrix per frame that the chat applies
 * around each of their drawing passes. The cells themselves never move.
 */
public final class IosMessageLift {
    private static final int DURATION = 320;

    public interface Listener {
        void onProgress(float progress);
    }

    private final View cell;
    private final MessageObject.GroupedMessages group;
    private final IosMessageMenuLayout layout;
    private final float pivotX, areaTop, areaBottom;
    private final Matrix matrix = new Matrix();
    private ValueAnimator animator;
    private float progress;

    public IosMessageLift(ChatMessageCell cell, IosMessageMenuLayout layout, float pivotX, float areaTop, float areaBottom) {
        this.cell = cell;
        group = cell.getCurrentMessagesGroup();
        this.layout = layout;
        this.pivotX = pivotX;
        this.areaTop = areaTop;
        this.areaBottom = areaBottom;
    }

    public boolean covers(View view) {
        return view == cell || group != null && view instanceof ChatMessageCell
                && ((ChatMessageCell) view).getCurrentMessagesGroup() == group;
    }

    public boolean covers(MessageObject.GroupedMessages other) {
        return group != null && group == other;
    }

    /** Call once per frame with where the message is now: it lands on its place even if the list has shifted. */
    public void frame(float messageTop) {
        final float scale = 1 + (layout.scale - 1) * progress;
        matrix.setScale(scale, scale, pivotX, messageTop);
        matrix.postTranslate(0, (layout.drawnTop - messageTop) * progress);
    }

    /** Clips in the chat's own coordinates, then moves the canvas: draw the message as usual after this. */
    public void apply(Canvas canvas, float left, float right, float restingBottom) {
        canvas.clipRect(left, clipTop(), right, clipBottom(restingBottom));
        canvas.concat(matrix);
    }

    public float clipTop() {
        return layout.clipTop(areaTop, progress);
    }

    public float clipBottom(float restingBottom) {
        return restingBottom + (areaBottom - restingBottom) * Math.max(0, Math.min(1, progress));
    }

    public void open(View chat, Listener listener) {
        animate(chat, listener, 0, true);
    }

    public void close(View chat) {
        animate(chat, null, progress, false);
    }

    private void animate(View chat, Listener listener, float from, boolean opening) {
        if (animator != null) {
            animator.removeAllListeners();
            animator.cancel();
        }
        animator = ValueAnimator.ofFloat(0, 1);
        animator.setInterpolator(new LinearInterpolator());
        animator.setDuration(LiteMode.isPowerSaverApplied() ? 0 : DURATION);
        animator.addUpdateListener(a -> {
            final float t = (float) a.getAnimatedValue();
            progress = opening ? IosMessageMenuLayout.spring(t) : IosMessageMenuLayout.close(from, t);
            if (listener != null) {
                listener.onProgress(progress);
            }
            chat.invalidate();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                animator = null;
            }
        });
        if (listener != null) {
            listener.onProgress(from);
        }
        animator.start();
    }
}
