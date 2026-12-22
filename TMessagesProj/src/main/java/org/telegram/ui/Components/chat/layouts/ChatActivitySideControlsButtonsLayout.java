package org.telegram.ui.Components.chat.layouts;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.ui.Components.chat.ChatInputViewsContainer;
import org.telegram.ui.Components.chat.GlassShapeSource;
import org.telegram.ui.Components.chat.buttons.ChatActivityBlurredRoundPageDownButton;

import app.exteraless.appearance.GlassMorph;
import app.exteraless.appearance.LiquidGlassTuning;
import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;

@SuppressLint("ViewConstructor")
public class ChatActivitySideControlsButtonsLayout extends FrameLayout implements FactorAnimator.Target, ChatInputViewsContainer.LiquidSideButtons {
    public static final int BUTTON_ATTACH = 0;
    public static final int BUTTON_PAGE_DOWN = 1;
    public static final int BUTTON_MENTION = 2;
    public static final int BUTTON_REACTIONS = 3;
    public static final int BUTTON_POLL_VOTES = 4;
    public static final int BUTTON_SEARCH_DOWN = 5;
    public static final int BUTTON_SEARCH_UP = 6;

    private static final int BUTTONS_COUNT = 7;

    private static final int ANIMATOR_ID_VISIBILITY = 1;
    private static final int ANIMATOR_ID_COUNTER_VISIBILITY = 2;

    private static final @DrawableRes int[] buttonIcons = new int[] {
        R.drawable.msg_input_attach2,
        R.drawable.pagedown,
        R.drawable.mentionbutton,
        R.drawable.reactionbutton,
        R.drawable.menu_poll_notify,
        R.drawable.pagedown,
        R.drawable.pagedown
    };

    private final String[] buttonDescriptions = new String[] {
        LocaleController.getString(R.string.AttachMenu),
        LocaleController.getString(R.string.AccDescrPageDown),
        LocaleController.getString(R.string.AccDescrMentionDown),
        LocaleController.getString(R.string.AccDescrReactionMentionDown),
        LocaleController.getString(R.string.AccDescrPollVotesMentionDown),
        LocaleController.getString(R.string.AccDescrSearchPrev),
        LocaleController.getString(R.string.AccDescrSearchNext)
    };

    private final Theme.ResourcesProvider resourcesProvider;
    private final BlurredBackgroundColorProvider colorProvider;
    private final BlurredBackgroundDrawableViewFactory blurredBackgroundDrawableViewFactory;
    private final ButtonHolder[] buttonHolders = new ButtonHolder[BUTTONS_COUNT];
    private final ButtonPendingState[] pendingStates = new ButtonPendingState[BUTTONS_COUNT];

    private ButtonOnClickListener onClickListener;
    private ButtonOnLongClickListener onLongClickListener;

    public ChatActivitySideControlsButtonsLayout(@NonNull Context context,
                                            Theme.ResourcesProvider resourcesProvider,
                                            BlurredBackgroundColorProvider colorProvider,
                                            BlurredBackgroundDrawableViewFactory blurredBackgroundDrawableViewFactory) {
        super(context);
        this.blurredBackgroundDrawableViewFactory = blurredBackgroundDrawableViewFactory;
        this.colorProvider = colorProvider;
        this.resourcesProvider = resourcesProvider;
        setClipChildren(false);
        setClipToPadding(false);
    }

    private boolean headerGlassLens;

    /** For the buttons created after this call. */
    public void setHeaderGlassLens(boolean headerGlassLens) {
        this.headerGlassLens = headerGlassLens;
    }

    private int gravity = Gravity.LEFT | Gravity.BOTTOM;
    public void setGravity(int gravity) {
        this.gravity = gravity;
    }

    public void setOnClickListener(ButtonOnClickListener onClickListener) {
        this.onClickListener = onClickListener;
    }

    public void setOnLongClickListener(ButtonOnLongClickListener onLongClickListener) {
        this.onLongClickListener = onLongClickListener;
    }

    public boolean getButtonLocationInWindow(final int buttonId, int[] loc) {
        final ButtonHolder holder = buttonHolders[buttonId];
        if (holder != null) {
            holder.button.getLocationInWindow(loc);
            return true;
        }
        return false;
    }

    public void updateColors() {
        for (ButtonHolder holder : buttonHolders) {
            if (holder != null) {
                holder.button.updateColors();
            }
        }
    }

    public void showButton(final int buttonId, boolean show, boolean animated) {
        if (buttonHolders[buttonId] == null && !show) {
            return;
        }

        final ButtonHolder holder = getOrCreateButtonHolder(buttonId);
        holder.visibilityAnimator.setValue(show, animated);
    }

    public void setButtonCount(final int buttonId, int count, boolean animated) {
        getOrCreatePendingState(buttonId).count = count;
        final ButtonHolder holder = buttonHolders[buttonId];
        if (holder != null) {
            holder.button.setCount(count, animated);
            holder.counterVisibilityAnimator.setValue(count > 0, animated);
        }
    }

    public void setButtonLoading(final int buttonId, boolean loading, boolean animated) {
        getOrCreatePendingState(buttonId).loading = loading;
        final ButtonHolder holder = buttonHolders[buttonId];
        if (holder != null) {
            holder.button.showLoading(loading, animated);
        }
    }

    public boolean isButtonVisible(final int buttonId) {
        final ButtonHolder holder = getButtonHolder(buttonId);

        return holder != null && holder.visibilityAnimator.getValue();
    }

    public void setButtonEnabled(final int buttonId, boolean enabled, boolean animated) {
        getOrCreatePendingState(buttonId).enabled = enabled;
        final ButtonHolder holder = buttonHolders[buttonId];
        if (holder != null) {
            holder.button.setEnabled(enabled, animated);
        }
    }


    @Override
    public void onFactorChanged(int id, float factor, float fraction, FactorAnimator callee) {
        final int buttonId = id >> 16;
        final int animatorId = id & 0xFFFF;
        if (buttonId < 0 || buttonId >= buttonHolders.length || buttonHolders[buttonId] == null) {
            return;
        }

        if (animatorId == ANIMATOR_ID_VISIBILITY || animatorId == ANIMATOR_ID_COUNTER_VISIBILITY) {
            checkButtonsPositionsAndVisibility();
        }
    }

    private float attachDrop;

    /** Moves the attach button down from above the input bar, to sit right over the send button of a tall glass field. */
    public void setAttachDrop(float drop) {
        if (attachDrop != drop) {
            attachDrop = drop;
            checkButtonsPositionsAndVisibility();
        }
    }

    /** Past this a button stands on its own: the spring's overshoot stays with its own glass. */
    private static final float LIQUID_OUT = 0.985f;
    private final RectF liquidRect = new RectF();
    private float liquidStrength;

    @Override
    public int fillLiquidShapes(View container, float[] out, int count) {
        liquidStrength = 0f;
        final boolean shown = getVisibility() == VISIBLE && getAlpha() >= 1f && container.getParent() == getParent();
        for (int buttonId = 0; buttonId < buttonHolders.length; buttonId++) {
            final ButtonHolder holder = buttonHolders[buttonId];
            if (holder == null || buttonId == BUTTON_ATTACH) {
                continue;
            }
            final float visibility = holder.visibilityAnimator.getFloatValue();
            final boolean liquid = shown && visibility > 0f && visibility < LIQUID_OUT && holder.button.getWidth() > 0 && count < GlassMorph.MAX;
            holder.button.setLiquid(liquid);
            if (liquid) {
                holder.button.getGlassRect(liquidRect);
                holder.button.getMatrix().mapRect(liquidRect);
                liquidRect.offset(holder.button.getLeft(), holder.button.getTop());
                getMatrix().mapRect(liquidRect);
                liquidRect.offset(getLeft() - container.getX(), getTop() - container.getY());
                count = GlassShapeSource.put(out, count, liquidRect, liquidRect.height() / 2f, 0f);
                liquidStrength = Math.max(liquidStrength, GlassMorph.neckStrength(visibility));
            }
        }
        return count;
    }

    @Override
    public float getLiquidStrength() {
        return liquidStrength;
    }

    @Override
    public void drawLiquidContent(View container, Canvas canvas) {
        for (int buttonId = 0; buttonId < buttonHolders.length; buttonId++) {
            final ButtonHolder holder = buttonHolders[buttonId];
            if (holder == null || !holder.button.isLiquid()) {
                continue;
            }
            final int alpha = (int) (255 * GlassMorph.smooth((holder.visibilityAnimator.getFloatValue() - 0.3f) / 0.5f));
            if (alpha <= 0) {
                continue;
            }
            final int save = canvas.save();
            canvas.translate(getLeft() - container.getX(), getTop() - container.getY());
            canvas.concat(getMatrix());
            canvas.translate(holder.button.getLeft(), holder.button.getTop());
            canvas.concat(holder.button.getMatrix());
            canvas.saveLayerAlpha(0, 0, holder.button.getWidth(), holder.button.getHeight(), alpha);
            holder.button.drawLiquidContent(canvas);
            canvas.restoreToCount(save);
        }
    }

    @Override
    public void endLiquid() {
        for (ButtonHolder holder : buttonHolders) {
            if (holder != null) {
                holder.button.setLiquid(false);
            }
        }
    }

    private void checkButtonsPositionsAndVisibility() {
        final boolean liquidTravel = LiquidGlassTuning.motionEnabled();
        float totalHeight = 0;

        for (int buttonId = 0; buttonId < buttonHolders.length; buttonId++) {
            ButtonHolder holder = buttonHolders[buttonId];

            if (holder == null) {
                continue;
            }

            final float visibility = holder.visibilityAnimator.getFloatValue();
            final float counterVisibility = holder.counterVisibilityAnimator.getFloatValue();

            holder.button.setVisibility(visibility > 0 ? VISIBLE : GONE);
            holder.button.setAlpha(visibility);
            holder.button.setScaleX(lerp(0.7f, 1f, visibility));
            holder.button.setScaleY(lerp(0.7f, 1f, visibility));
            if (buttonId != BUTTON_ATTACH) {
                // glass: out of the button below, the lowest one out of the input's round button
                final float travel = !liquidTravel ? dp(80) : dp(55) + (totalHeight > 0f ? 0f : attachDrop);
                holder.button.setTranslationY(travel * (1f - visibility) - totalHeight - attachDrop);
            } else {
                holder.button.setTranslationY(0f);
            }

            final int height = dp(44);
            final int gap = dp(10 + 10 * counterVisibility);

            if (buttonId == BUTTON_ATTACH && attachDrop > 0f) {
                // it sits down by the send button; on a short field it still reaches above the bar, so the others stack over it
                totalHeight += Math.max(0f, (height + gap) * visibility - attachDrop);
                continue;
            }
            totalHeight += (height + gap) * visibility;
        }
    }



    private ButtonPendingState getOrCreatePendingState(final int buttonId) {
        if (pendingStates[buttonId] == null) {
            pendingStates[buttonId] = new ButtonPendingState();
        }
        return pendingStates[buttonId];
    }

    @Nullable
    private ButtonHolder getButtonHolder(final int buttonId) {
        if (buttonId < 0 || buttonId >= buttonHolders.length) {
            return null;
        }

        return buttonHolders[buttonId];
    }

    private ButtonHolder getOrCreateButtonHolder(final int buttonId) {
        if (buttonHolders[buttonId] == null) {

            final boolean glassSpring = buttonId != BUTTON_ATTACH && LiquidGlassTuning.motionEnabled();
            final BoolAnimator visibilityAnimator = new BoolAnimator(
                (buttonId << 16) | ANIMATOR_ID_VISIBILITY, this,
                glassSpring ? app.exteraless.appearance.glass.GlassMotion.SPRING
                    : buttonId == BUTTON_ATTACH ? CubicBezierInterpolator.EASE_OUT_QUINT : AnimatorUtils.DECELERATE_INTERPOLATOR,
                glassSpring ? 420 : buttonId == BUTTON_ATTACH ? 300 : 280
            );

            final BoolAnimator counterVisibilityAnimator = new BoolAnimator(
                (buttonId << 16) | ANIMATOR_ID_COUNTER_VISIBILITY, this,
                buttonId == BUTTON_ATTACH ? CubicBezierInterpolator.EASE_OUT_QUINT : AnimatorUtils.DECELERATE_INTERPOLATOR,
                buttonId == BUTTON_ATTACH ? 300 : 280);

            int size = 56, iconSize = 48;
            if (buttonId == BUTTON_ATTACH) {
                size = 50;
                iconSize = 32;
            }
            final ChatActivityBlurredRoundPageDownButton button = ChatActivityBlurredRoundPageDownButton.create(
                getContext(),
                size, iconSize,
                resourcesProvider,
                blurredBackgroundDrawableViewFactory,
                colorProvider,
                buttonIcons[buttonId]
            );

            if (headerGlassLens) {
                button.setHeaderGlassLens();
            }
            button.setPivotX(dp(size / 2f));
            button.setPivotY(dp(size / 2f + 8));
            button.setVisibility(GONE);
            button.setContentDescription(buttonDescriptions[buttonId]);
            button.setOnClickListener(v -> {
                if (onClickListener != null) {
                    onClickListener.onClick(buttonId, v);
                }
            });
            button.setOnLongClickListener(v -> {
                if (onLongClickListener != null) {
                    return onLongClickListener.onLongClick(buttonId, v);
                }
                return false;
            });

            if (buttonId == BUTTON_SEARCH_UP) {
                button.reverseIconByY();
            }
            if (buttonId == BUTTON_PAGE_DOWN) {
                button.reverseCounter();
            }

            addView(button, LayoutHelper.createFrame(size, size + 8, gravity));

            buttonHolders[buttonId] = new ButtonHolder(button, visibilityAnimator, counterVisibilityAnimator);

            final ButtonPendingState pending = pendingStates[buttonId];
            if (pending != null) {
                button.setCount(pending.count, false);
                visibilityAnimator.setValue(false, false);
                counterVisibilityAnimator.setValue(pending.count > 0, false);
                button.showLoading(pending.loading, false);
                button.setEnabled(pending.enabled, false);
            }

            checkButtonsPositionsAndVisibility();
        }

        return buttonHolders[buttonId];
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    private static class ButtonHolder {
        public final ChatActivityBlurredRoundPageDownButton button;
        public final BoolAnimator visibilityAnimator;
        public final BoolAnimator counterVisibilityAnimator;

        private ButtonHolder(ChatActivityBlurredRoundPageDownButton button, BoolAnimator visibilityAnimator, BoolAnimator counterVisibilityAnimator) {
            this.button = button;
            this.visibilityAnimator = visibilityAnimator;
            this.counterVisibilityAnimator = counterVisibilityAnimator;
        }
    }

    private static class ButtonPendingState {
        public int count = 0;
        public boolean loading = false;
        public boolean enabled = true;
    }
}