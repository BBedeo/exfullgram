package org.telegram.ui.Components.chat.buttons;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.DrawableRes;

import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CounterView;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;


@SuppressLint("ViewConstructor")
public class ChatActivityBlurredRoundPageDownButton extends FrameLayout {
    private final Theme.ResourcesProvider resourcesProvider;

    private ChatActivityBlurredRoundButton buttonView;

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        final boolean handled = super.dispatchTouchEvent(ev);
        if (buttonView != null) {
            buttonView.onWrapperTouch(ev, handled);
        }
        return handled;
    }
    private CounterView counterView;

    public ChatActivityBlurredRoundPageDownButton(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
    }

    public void setHeaderGlassLens() {
        buttonView.setHeaderGlassLens();
    }

    private boolean liquid, liquidDrawing;

    /** The input's glass draws this button for a while: its drop, then {@link #drawLiquidContent} over it. */
    public void setLiquid(boolean liquid) {
        if (this.liquid != liquid) {
            this.liquid = liquid;
            buttonView.setGlassSuppressed(liquid);
            invalidate();
        }
    }

    public boolean isLiquid() {
        return liquid;
    }

    public void drawLiquidContent(Canvas canvas) {
        liquidDrawing = true;
        dispatchDraw(canvas);
        liquidDrawing = false;
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (!liquid || liquidDrawing) {
            super.dispatchDraw(canvas);
        }
    }

    /** The glass circle in this view's coordinates. */
    public void getGlassRect(android.graphics.RectF out) {
        out.set(buttonView.getLeft(), buttonView.getTop(), buttonView.getRight(), buttonView.getBottom());
        out.inset(dp(ChatActivityBlurredRoundButton.CLICK_ZONE_MARGIN), dp(ChatActivityBlurredRoundButton.CLICK_ZONE_MARGIN));
    }

    public void addButtonView(ChatActivityBlurredRoundButton button, int size) {
        this.buttonView = button;
        addView(button, LayoutHelper.createFrame(size, size, Gravity.BOTTOM));
        button.setIconPadding(dp(2));
    }


    private boolean reversedCounter;

    public void reverseCounter() {
        reversedCounter = true;
        if (counterView != null) {
            counterView.setReverse(true);
        }
    }

    public void setCount(int count, boolean animated) {
        if (counterView == null) {
            counterView = new CounterView(getContext(), resourcesProvider);
            counterView.setReverse(reversedCounter);
            addView(counterView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 28, Gravity.TOP));
        }

        counterView.setCount(count, animated);
    }





    public void showLoading(boolean loading, boolean animated) {
        buttonView.showLoading(loading, animated);
    }

    @Override
    public void setEnabled(boolean enabled) {
        setEnabled(enabled, false);
    }

    public void setEnabled(boolean enabled, boolean animated) {
        super.setEnabled(enabled);
        buttonView.setEnabled(enabled, animated);
    }

    public void reverseIconByY() {
        buttonView.reverseIconByY();
    }

    public void updateColors() {
        if (buttonView != null) {
            buttonView.updateColors();
            invalidate();
        }
    }

    public static ChatActivityBlurredRoundPageDownButton create(
        Context context,
        int size, int iconSize,
        Theme.ResourcesProvider resourcesProvider,
        BlurredBackgroundDrawableViewFactory factory,
        BlurredBackgroundColorProvider colorProvider,
        @DrawableRes int res
    ) {
        ChatActivityBlurredRoundPageDownButton button = new ChatActivityBlurredRoundPageDownButton(context, resourcesProvider);
        button.addButtonView(ChatActivityBlurredRoundButton.create(context, factory, colorProvider, resourcesProvider, res, iconSize), size);
        ChatActivityBlurredRoundButton.applyLegacyPress(button, .13f);

        return button;
    }
}
