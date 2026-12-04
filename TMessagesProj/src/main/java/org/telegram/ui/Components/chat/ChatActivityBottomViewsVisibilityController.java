package org.telegram.ui.Components.chat;

import java.util.Arrays;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.ListAnimator;
import me.vkryl.android.animator.ReplaceAnimator;
import me.vkryl.core.BitwiseUtils;

public class ChatActivityBottomViewsVisibilityController implements ReplaceAnimator.Callback {
    private final float[] visibilityValues = new float[32];
    private final Runnable onValuesChanged;

    private final ReplaceAnimator<Integer> replaceAnimator;

    public ChatActivityBottomViewsVisibilityController(Runnable onValuesChanged) {
        this.replaceAnimator = new ReplaceAnimator<>(this, AnimatorUtils.DECELERATE_INTERPOLATOR, 240);
        this.onValuesChanged = onValuesChanged;
    }



    public float getVisibility(int containerId) {
        return visibilityValues[containerId];
    }

    private int visibilityFlags = 1;

    public void setViewVisible(int containerId, boolean isVisible, boolean animated) {
        final int oldPriorityContainerId = getCurrentPriorityContainerId();
        visibilityFlags = BitwiseUtils.setFlag(visibilityFlags, 1 << containerId, isVisible);

        final int newPriorityContainerId = getCurrentPriorityContainerId();
        if (oldPriorityContainerId != newPriorityContainerId) {
            if (onPriorityChanged != null) {
                onPriorityChanged.onPriorityChanged(oldPriorityContainerId, newPriorityContainerId, animated);
            }
            replaceAnimator.replace(newPriorityContainerId, animated);
        }
    }

    public interface OnPriorityChanged {
        /** The panel shown at the bottom changes from one container to another. */
        void onPriorityChanged(int fromContainerId, int toContainerId, boolean animated);
    }

    private OnPriorityChanged onPriorityChanged;

    public void setOnPriorityChangedListener(OnPriorityChanged listener) {
        onPriorityChanged = listener;
    }

    public int getCurrentPriorityContainerId() {
        return 31 - Integer.numberOfLeadingZeros(visibilityFlags);
    }


    @Override
    public void onItemChanged(ReplaceAnimator<?> animator) {
        onItemChanged();
    }

    @Override
    public void onForceApplyChanges(ReplaceAnimator<?> animator) {
        onItemChanged();
    }

    private void onItemChanged () {
        Arrays.fill(visibilityValues, 0);
        for (ListAnimator.Entry<Integer> entry: replaceAnimator) {
            final int containerId = entry.item;
            visibilityValues[containerId] = entry.getVisibility();
        }
        onValuesChanged.run();
    }
}
