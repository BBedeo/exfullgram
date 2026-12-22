package org.telegram.ui.Components.chat;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.RoundedCorner;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import app.exteraless.appearance.GlassMorph;
import app.exteraless.appearance.LiquidGlassTuning;
import app.exteraless.appearance.morph.LiquidGlassPreset;

import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.blur3.BlurredBackgroundWithFadeDrawable;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.inset.InAppKeyboardInsetView;
import org.telegram.ui.Components.inset.WindowInsetsProvider;

public class ChatInputViewsContainer extends FrameLayout implements Theme.Colorable {
    public static final int INPUT_BUBBLE_RADIUS = 22;
    public static final int INPUT_KEYBOARD_RADIUS = 29;

    public static final int INPUT_BUBBLE_BOTTOM = 9;

    private WindowInsetsProvider windowInsetsProvider;

    private final View fadeView;
    private final FrameLayout inputIslandBubbleContainer;
    private final FrameLayout inAppKeyboardBubbleContainer;

    public ChatInputViewsContainer(@NonNull Context context) {
        super(context);

        inputIslandBubbleContainer = new FrameLayout(context);
        addView(inputIslandBubbleContainer,
            LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));

        inAppKeyboardBubbleContainer = new FrameLayout(context) {
            @Override
            public void addView(View child, int width, int height) {
                super.addView(child, width, height);
                checkViewsPositions();
            }
        };
        addView(inAppKeyboardBubbleContainer,
            LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));

        fadeView = new View(context) {
            @Override
            protected void dispatchDraw(@NonNull Canvas canvas) {
                if (backgroundWithFadeDrawable != null) {
                    backgroundWithFadeDrawable.draw(canvas);
                }
                super.dispatchDraw(canvas);
            }
        };
    }

    public View getFadeView() {
        return fadeView;
    }

    public void setWindowInsetsProvider(WindowInsetsProvider windowInsetsProvider) {
        this.windowInsetsProvider = windowInsetsProvider;
    }



    public boolean drawInputBackground = true;
    public BlurredBackgroundDrawable blurredBackgroundDrawable;
    private BlurredBackgroundDrawable underKeyboardBackgroundDrawable;
    public void setInputIslandBubbleDrawable(BlurredBackgroundDrawable drawable) {
        blurredBackgroundDrawable = drawable;
        blurredBackgroundDrawable.setPadding(dp(7));
        blurredBackgroundDrawable.setRadius(dp(INPUT_BUBBLE_RADIUS));
    }

    public void setUnderKeyboardBackgroundDrawable(BlurredBackgroundDrawable drawable) {
        underKeyboardBackgroundDrawable = drawable;
        underKeyboardBackgroundDrawable.enableInAppKeyboardOptimization();
        underKeyboardBackgroundDrawable.setRadius(dp(INPUT_KEYBOARD_RADIUS), dp(INPUT_KEYBOARD_RADIUS), 0, 0);
        underKeyboardBackgroundDrawable.setThickness(dp(32));
        underKeyboardBackgroundDrawable.setIntensity(0.4f);
    }

    /** also called on every theme update (Theme.Colorable) */
    @Override
    public void updateColors() {
        if (blurredBackgroundDrawable != null) {
            blurredBackgroundDrawable.updateColors();
        }
        if (underKeyboardBackgroundDrawable != null) {
            underKeyboardBackgroundDrawable.updateColors();
        }
        if (attachGlass != null) {
            attachGlass.updateColors();
        }
        if (slotGlass != null) {
            slotGlass.updateColors();
        }
        if (glassMorph != null) {
            glassMorph.updateColors();
        }
        invalidate();
    }

    /* Liquid Glass: the field pill and separate glass circles for the buttons right of it */

    public static final class SplitButtons {
        /** The circles' bounds in this container's coordinates. */
        public final RectF attach = new RectF();
        public final RectF slot = new RectF();
        public float attachAlpha, slotAlpha;
        public float attachRestAlpha, slotRestAlpha;
        public float attachFullLeft;
        public boolean attachPressed, slotPressed;
        public boolean slotScaled;
        /** Where the field pill ends, in this container's coordinates. */
        public float pillRight;
    }

    public interface SplitButtonsSource {
        /** Returns false when the input bar is not split right now. */
        boolean fillLiquidSplit(View container, SplitButtons out);
    }

    private static final int SPLIT_VALUES = 17;

    private SplitButtonsSource splitSource;
    private BlurredBackgroundDrawable attachGlass, slotGlass;
    private float attachGlassRadius, slotGlassRadius;
    private final SplitButtons split = new SplitButtons();
    private final float[] splitValues = new float[SPLIT_VALUES];
    private boolean splitActive;
    private final AnimatedFloat attachPress = new AnimatedFloat(this, 0, 220, CubicBezierInterpolator.EASE_OUT_QUINT);
    private final AnimatedFloat slotPress = new AnimatedFloat(this, 0, 220, CubicBezierInterpolator.EASE_OUT_QUINT);
    private final FloatValueHolder pillRightHolder = new FloatValueHolder(0f);
    private SpringAnimation pillRightSpring;
    private boolean pillRightSet;
    private final ViewTreeObserver.OnPreDrawListener splitPreDraw = () -> {
        if (checkSplit() | updateLiquid()) {
            invalidate();
        }
        return true;
    };

    /* While they move, the pill, the buttons' capsule and the side buttons are drops of one glass with necks between them */

    /** The round buttons above the input that come out of it. */
    public interface LiquidSideButtons {
        /** Puts the glass of the buttons on their way in or out, in the container's coordinates; returns the new count. */
        int fillLiquidShapes(View container, float[] out, int count);
        /** How much the last filled buttons stick to the input. */
        float getLiquidStrength();
        /** The icons and counters of the filled buttons, over the drop. */
        void drawLiquidContent(View container, Canvas canvas);
        /** The buttons draw their own glass again. */
        void endLiquid();
    }

    private LiquidSideButtons sideButtons;
    private final float[] liquidShapes = new float[GlassMorph.MAX * GlassMorph.STRIDE];
    private int liquidCount;
    private boolean liquidPill, liquidSide;
    private float liquidK, pillNeck;
    private long liquidNanos;

    public void setLiquidSideButtons(LiquidSideButtons sideButtons) {
        this.sideButtons = sideButtons;
    }

    /** Before every frame: which drops move now. At rest there are none and each glass draws itself. */
    private boolean updateLiquid() {
        final boolean was = liquidCount > 0;
        final long now = System.nanoTime();
        final float dt = Math.min(0.05f, (now - liquidNanos) / 1e9f);
        liquidNanos = now;

        if (!splitActive || !drawInputBackground || inputBubbleHeight <= 0 || glassMorph == null || glassMorph.isRunning()
                || !GlassMorphController.available() || blurredBackgroundDrawable.getAlpha() < 255) {
            endLiquid();
            return was;
        }

        final float behind = Math.abs(split.pillRight - pillRightHolder.getValue());
        pillNeck = GlassMorph.approach(pillNeck, clamp01(behind / dp(16)), dt, 0.05f);
        if (pillNeck < 0.02f && behind < 1f) {
            pillNeck = 0f;
        }
        liquidPill = pillNeck > 0f;

        int count = 0;
        if (liquidPill) {
            final float top = getMeasuredHeight() - currentBlurredHeight + (int) bubbleInputTranlationY;
            tmpRectF.set(Math.round(inputBubbleOffsetLeft) + dp(7), top,
                    Math.min(getMeasuredWidth() - Math.round(inputBubbleOffsetRight) - dp(7), pillRightHolder.getValue()), top + inputBubbleHeightRound);
            count = GlassShapeSource.put(liquidShapes, count, tmpRectF, dp(INPUT_BUBBLE_RADIUS), 0f);
        }
        final int firstButton = count;
        final float ap = attachPress.set(split.attachPressed), sp = slotPress.set(split.slotPressed);
        final float joinedAlpha = computeJoinedCapsule(tmpRectF, split.attachAlpha, split.slotAlpha);
        if (joinedAlpha > 0f) {
            count = putButton(count, tmpRectF, joinedAlpha, Math.max(ap, sp));
        } else {
            count = putButton(count, split.attach, split.attachAlpha, ap);
            count = putButton(count, split.slot, split.slotAlpha, sp);
        }

        final int firstSide = count;
        if (sideButtons != null) {
            // nothing to come out of while the blue send button holds the place
            if (firstSide > firstButton && split.slotAlpha > 0.5f && !split.slotScaled) {
                count = sideButtons.fillLiquidShapes(this, liquidShapes, count);
            } else {
                sideButtons.endLiquid();
            }
        }
        liquidSide = count > firstSide;

        if (!liquidPill && !liquidSide) {
            endLiquid();
            return was;
        }
        liquidCount = count;
        liquidK = GlassMorph.neckRadius(liquidShapes, count, org.telegram.messenger.AndroidUtilities.density, LiquidGlassPreset.DEFAULT.smoothness)
                * Math.max(pillNeck, liquidSide ? sideButtons.getLiquidStrength() : 0f);
        return true;
    }

    /** A fading button shrinks instead: one drop has one alpha. */
    private int putButton(int count, RectF r, float alpha, float press) {
        if (alpha <= 0.02f || r.width() <= 0f || r.height() <= 0f || count >= GlassMorph.MAX) {
            return count;
        }
        final float gone = (1f - Math.min(1f, alpha)) / 2f, swell = dp(2.4f) * press;
        final float insetX = gone * r.width() - swell, insetY = gone * r.height() - swell;
        final float radius = r.height() / 2f - insetY;
        if (r != tmpRectF) {
            tmpRectF.set(r);
        }
        tmpRectF.inset(insetX, insetY);
        return GlassShapeSource.put(liquidShapes, count, tmpRectF, radius, 0f);
    }

    private void endLiquid() {
        pillNeck = 0f;
        liquidPill = liquidSide = false;
        if (liquidCount > 0) {
            liquidCount = 0;
            if (glassMorph != null) {
                glassMorph.endLiquid();
            }
        }
        if (sideButtons != null) {
            sideButtons.endLiquid();
        }
    }

    public void setSplitButtons(SplitButtonsSource source, BlurredBackgroundDrawable attachGlass, BlurredBackgroundDrawable slotGlass) {
        if (splitSource == null && isAttachedToWindow()) {
            getViewTreeObserver().addOnPreDrawListener(splitPreDraw);
        }
        splitSource = source;
        this.attachGlass = attachGlass.setPadding(dp(7));
        this.slotGlass = slotGlass.setPadding(dp(7));
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (splitSource != null) {
            getViewTreeObserver().addOnPreDrawListener(splitPreDraw);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        getViewTreeObserver().removeOnPreDrawListener(splitPreDraw);
        if (glassMorph != null) {
            glassMorph.cancel();
        }
        if (pillRightSpring != null) {
            pillRightSpring.cancel();
        }
        pillRightSet = false;
        endLiquid();
    }

    /** Child animations don't redraw this container, so compare the buttons every frame. */
    private boolean checkSplit() {
        final boolean active = splitSource != null && splitSource.fillLiquidSplit(this, split);
        final SplitButtons s = split;
        boolean changed = active != splitActive;
        splitActive = active;
        if (!active) {
            pillRightSet = false;
            return changed;
        }
        changed |= putSplit(0, s.attach.left) | putSplit(1, s.attach.top) | putSplit(2, s.attach.right) | putSplit(3, s.attach.bottom)
            | putSplit(4, s.slot.left) | putSplit(5, s.slot.top) | putSplit(6, s.slot.right) | putSplit(7, s.slot.bottom)
            | putSplit(8, s.attachAlpha) | putSplit(9, s.slotAlpha) | putSplit(10, s.pillRight)
            | putSplit(11, s.attachPressed ? 1 : 0) | putSplit(12, s.slotPressed ? 1 : 0)
            | putSplit(13, s.attachFullLeft) | putSplit(14, s.attachRestAlpha) | putSplit(15, s.slotRestAlpha)
            | putSplit(16, s.slotScaled ? 1 : 0);
        animatePillRight(s.pillRight);
        return changed;
    }

    private boolean putSplit(int i, float value) {
        if (splitValues[i] == value) {
            return false;
        }
        splitValues[i] = value;
        return true;
    }

    private void animatePillRight(float target) {
        final float current = pillRightHolder.getValue();
        if (!pillRightSet || !LiquidGlassTuning.motionEnabled() || Math.abs(target - current) > dp(140)) {
            if (pillRightSpring != null) {
                pillRightSpring.cancel();
            }
            pillRightHolder.setValue(target);
            pillRightSet = true;
            return;
        }
        if (pillRightSpring == null) {
            pillRightSpring = new SpringAnimation(pillRightHolder);
            pillRightSpring.setSpring(new SpringForce(target)
                    .setStiffness(LiquidGlassPreset.DEFAULT.stiffness).setDampingRatio(LiquidGlassPreset.DEFAULT.damping));
            pillRightSpring.addUpdateListener((animation, value, velocity) -> invalidate());
        }
        if (target != current && (pillRightSpring.getSpring().getFinalPosition() != target || !pillRightSpring.isRunning())) {
            pillRightSpring.animateToFinalPosition(target);
        }
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private float computeJoinedCapsule(RectF out, float attachAlpha, float slotAlpha) {
        if (split.slotScaled || attachAlpha <= 0f || slotAlpha <= 0f || split.slot.width() <= 0f || split.slot.height() <= 0f) {
            return 0f;
        }
        final float capsuleUnit = split.slot.height();
        final float restLeft = Math.min(split.attachFullLeft, split.slot.left);
        final float left, right, alpha;
        if (attachAlpha <= slotAlpha) {
            final float ratio = clamp01(attachAlpha / slotAlpha);
            left = split.slot.left + (restLeft - split.slot.left) * ratio;
            right = split.slot.right;
            alpha = slotAlpha;
        } else {
            final float ratio = clamp01(slotAlpha / attachAlpha);
            left = restLeft;
            right = (restLeft + capsuleUnit) + (split.slot.right - (restLeft + capsuleUnit)) * ratio;
            alpha = attachAlpha;
        }
        out.set(left, split.slot.top, right, split.slot.bottom);
        return alpha;
    }

    private void drawSplitGlass(Canvas canvas, BlurredBackgroundDrawable glass, RectF r, float alpha, float press, boolean attach) {
        if (glass == null || alpha <= 0f || r.width() <= 0f || r.height() <= 0f) {
            return;
        }
        final float swell = dp(2.4f) * press;
        final float radius = r.height() / 2f + swell;
        if (Math.abs(radius - (attach ? attachGlassRadius : slotGlassRadius)) > 0.5f) {
            glass.setRadius(radius);
            if (attach) attachGlassRadius = radius; else slotGlassRadius = radius;
        }
        final int p = dp(7);
        glass.setBounds((int) (r.left - swell) - p, (int) (r.top - swell) - p, (int) (r.right + swell) + p, (int) (r.bottom + swell) + p);
        glass.setElasticPressProgress(press * 0.88f);
        glass.setAlpha((int) (255 * alpha));
        glass.draw(canvas);
    }


    @NonNull
    public FrameLayout getInputIslandBubbleContainer() {
        return inputIslandBubbleContainer;
    }

    @NonNull
    public FrameLayout getInAppKeyboardBubbleContainer() {
        return inAppKeyboardBubbleContainer;
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        checkViewsPositions();
        checkInAppKeyboardChild();
    }



    private void checkInAppKeyboardViewHeight() {
        LayoutParams lp = (LayoutParams) inAppKeyboardBubbleContainer.getLayoutParams();

        final int oldHeight = lp.height;
        final int newHeight = windowInsetsProvider.getInAppKeyboardRecommendedViewHeight();

        if (oldHeight != newHeight) {
            lp.height = newHeight;
            requestLayout();
        }
    }

    private final Path underKeyboardPath = new Path();

    private int currentBlurredHeight;
    private void checkBlurredHeight(boolean force) {
        checkViewsPositions();

        final int blurredHeight = inputBubbleHeightRound + dp(INPUT_BUBBLE_BOTTOM) + Math.round(maxBottomInset);
        if (currentBlurredHeight != blurredHeight || force) {
            currentBlurredHeight = blurredHeight;

            final int r = dp(INPUT_KEYBOARD_RADIUS);
            tmpRectF.set(0, getMeasuredHeight() - imeBottomInset, getMeasuredWidth(), getMeasuredHeight());
            underKeyboardPath.rewind();
            underKeyboardPath.addRoundRect(tmpRectF, new float[] {r, r, r, r, 0, 0, 0, 0}, Path.Direction.CW);
            underKeyboardPath.close();
            invalidate();
        }
    }

    private float maxBottomInset;
    private float imeBottomInset;
    private boolean needDrawInAppKeyboard;

    public void checkInsets() {
        maxBottomInset = windowInsetsProvider.getAnimatedMaxBottomInset();
        imeBottomInset = windowInsetsProvider.getAnimatedImeBottomInset();

        needDrawInAppKeyboard = windowInsetsProvider.inAppViewIsVisible();

        if ((inAppKeyboardBubbleContainer.getVisibility() == VISIBLE) != needDrawInAppKeyboard) {
            inAppKeyboardBubbleContainer.setVisibility(needDrawInAppKeyboard ? VISIBLE : GONE);
        }

        checkInAppKeyboardViewHeight();
        checkBlurredHeight(false);
        checkInAppKeyboardChild();

        if (underKeyboardBackgroundDrawable != null) {
            int leftBottomRadius = 0;
            int rightBottomRadius = 0;
            if (Build.VERSION.SDK_INT >= 31) {
                final WindowInsets insets = getRootWindowInsets();
                if (insets != null) {
                    final RoundedCorner bottomLeft = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT);
                    final RoundedCorner bottomRight = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT);
                    leftBottomRadius = bottomLeft == null ? 0 : bottomLeft.getRadius();
                    rightBottomRadius = bottomRight == null ? 0 : bottomRight.getRadius();
                }
            }
            underKeyboardBackgroundDrawable.setRadius(dp(INPUT_KEYBOARD_RADIUS), dp(INPUT_KEYBOARD_RADIUS), rightBottomRadius, leftBottomRadius, true);
        }
    }

    private void checkViewsPositions() {
        inputIslandBubbleContainer.setTranslationY(-maxBottomInset - dp(INPUT_BUBBLE_BOTTOM));
        inAppKeyboardBubbleContainer.setTranslationY(inAppKeyboardBubbleContainer.getMeasuredHeight() - imeBottomInset);
    }


    private void checkInAppKeyboardChild() {
        final int navbarHeight = windowInsetsProvider.getCurrentNavigationBarInset();
        final float keyboardHeight = windowInsetsProvider.getAnimatedImeBottomInset();

        for (int a = 0, N = inAppKeyboardBubbleContainer.getChildCount(); a < N; a++) {
            final View child = inAppKeyboardBubbleContainer.getChildAt(a);
            if (child instanceof InAppKeyboardInsetView) {
                InAppKeyboardInsetView insetView = (InAppKeyboardInsetView) child;
                insetView.applyNavigationBarHeight(navbarHeight);
                insetView.applyInAppKeyboardAnimatedHeight(keyboardHeight);
            }
        }
    }



    /* */

    private float inputBubbleOffsetLeft;
    private float inputBubbleOffsetRight;

    private float inputBubbleHeight;
    private int inputBubbleHeightRound;
    public void setInputBubbleHeight(float height) {
        inputBubbleHeight = height;
        inputBubbleHeightRound = Math.round(inputBubbleHeight);
        checkBlurredHeight(false);
    }

    public void setInputBubbleOffsets(float left, float right) {
        inputBubbleOffsetLeft = left;
        inputBubbleOffsetRight = right;
        invalidate();
    }

    public float getInputBubbleHeight() {
        return inputBubbleHeight;
    }

    public float getInputBubbleTop() {
        return getInputBubbleBottom() - getInputBubbleHeight();
    }

    public float getInputBubbleBottom() {
        return getMeasuredHeight() - maxBottomInset - dp(INPUT_BUBBLE_BOTTOM);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        checkBlurredHeight(true);
        checkDrawableBounds();
        checkViewsPositions();
        checkInAppKeyboardChild();
    }

    /* Render */

    private final Rect tmpRect = new Rect();
    private final RectF tmpRectF = new RectF();

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        underKeyboardBackgroundDrawable.setBounds(
            0,
            getMeasuredHeight() - (int) imeBottomInset,
            getMeasuredWidth(),
            Math.max(getMeasuredHeight(), getMeasuredHeight() - (int) imeBottomInset + dp(INPUT_KEYBOARD_RADIUS * 2))
        );

        final int blurTop = getMeasuredHeight() - currentBlurredHeight;

        int bubbleRight = getMeasuredWidth() - Math.round(inputBubbleOffsetRight);
        if (splitActive) {
            // the drawable's padding (7dp) is outside the pill
            bubbleRight = Math.min(bubbleRight, Math.round(pillRightHolder.getValue()) + dp(7));
        }
        tmpRect.set(
            Math.round(inputBubbleOffsetLeft),
            0,
            bubbleRight,
            inputBubbleHeightRound
        );
        tmpRect.inset(0, -dp(7));
        tmpRect.offset(0, blurTop + (int) bubbleInputTranlationY);

        blurredBackgroundDrawable.setBounds(tmpRect);
        final boolean morphing = glassMorph != null && glassMorph.isRunning();
        if (morphing) {
            // the bottom panels flow into each other: one drop instead of the bubble, the circles and the panels' glass
            glassMorph.draw(canvas);
        } else if (drawInputBackground && !(liquidCount > 0 && liquidPill))
            blurredBackgroundDrawable.draw(canvas);

        if (liquidCount > 0 && !morphing) {
            glassMorph.drawLiquid(canvas, liquidShapes, liquidCount, liquidK);
            if (liquidSide) {
                sideButtons.drawLiquidContent(this, canvas);
            }
        } else if (splitActive && drawInputBackground && !morphing) {
            final float bubbleAlpha = blurredBackgroundDrawable.getAlpha() / 255f;
            final boolean motion = LiquidGlassTuning.motionEnabled();
            final float ap = attachPress.set(motion && split.attachPressed);
            final float sp = slotPress.set(motion && split.slotPressed);
            final float joinedAlpha = computeJoinedCapsule(tmpRectF, split.attachAlpha, split.slotAlpha);
            if (joinedAlpha > 0f) {
                drawSplitGlass(canvas, slotGlass, tmpRectF, joinedAlpha * bubbleAlpha, Math.max(ap, sp), false);
            } else {
                drawSplitGlass(canvas, attachGlass, split.attach, split.attachAlpha * bubbleAlpha, ap, true);
                drawSplitGlass(canvas, slotGlass, split.slot, split.slotAlpha * bubbleAlpha, sp, false);
            }
        }

        if (needDrawInAppKeyboard) {
            underKeyboardBackgroundDrawable.draw(canvas);
        }

        super.dispatchDraw(canvas);
    }

    /* The liquid glass morph of the bottom panels */

    private GlassMorphController glassMorph;

    public void setGlassMorph(GlassMorphController glassMorph) {
        this.glassMorph = glassMorph;
    }

    /**
     * The input bubble's glass as shapes, at rest (no slide down), in this container's coordinates; with
     * {@code circles}, the split glass circles too. Writes from shape {@code count} on, returns the new count.
     */
    public int fillBubbleShapes(float[] out, int count, boolean circles, float fill) {
        if (blurredBackgroundDrawable == null || !drawInputBackground || inputBubbleHeight <= 0) {
            return count;
        }
        final float top = getMeasuredHeight() - currentBlurredHeight;
        float right = getMeasuredWidth() - Math.round(inputBubbleOffsetRight) - dp(7);
        if (circles && splitActive) {
            right = Math.min(right, pillRightHolder.getValue());
        }
        tmpRectF.set(Math.round(inputBubbleOffsetLeft) + dp(7), top, right, top + inputBubbleHeightRound);
        if (tmpRectF.width() <= 0 || count >= app.exteraless.appearance.GlassMorph.MAX) {
            return count;
        }
        count = GlassShapeSource.put(out, count, tmpRectF, dp(INPUT_BUBBLE_RADIUS), fill);
        if (circles && splitActive && count < app.exteraless.appearance.GlassMorph.MAX) {
            final float joinedRest = split.attachRestAlpha > 0.5f && split.slotRestAlpha > 0.5f
                    ? computeJoinedCapsule(tmpRectF, split.attachRestAlpha, split.slotRestAlpha) : 0f;
            if (joinedRest > 0.5f) {
                count = GlassShapeSource.put(out, count, tmpRectF, tmpRectF.height() / 2f, 0f);
            } else {
                if (split.attachRestAlpha > 0.5f && count < app.exteraless.appearance.GlassMorph.MAX) {
                    count = GlassShapeSource.put(out, count, split.attach, split.attach.height() / 2f, 0f);
                }
                if (split.slotRestAlpha > 0.5f && count < app.exteraless.appearance.GlassMorph.MAX) {
                    count = GlassShapeSource.put(out, count, split.slot, split.slot.height() / 2f, 0f);
                }
            }
        }
        return count;
    }

    /** The bubble as a panel's glass (the input, the search and the bottom text share it); the morph draws in its place. */
    public GlassShapeSource bubbleGlassSource(boolean circles) {
        return new GlassShapeSource() {
            @Override
            public int fillGlassShapes(View container, float[] out) {
                return fillBubbleShapes(out, 0, circles, 0f);
            }

            @Override
            public void setGlassSuppressed(boolean suppressed) {
                // dispatchDraw skips the bubble and the circles while the morph runs
            }
        };
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (glassMorph != null && glassMorph.blocksTouch(ev)) {
            return true; // the old panel no longer takes touches, the new one not yet
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
        final boolean needClip = child == inAppKeyboardBubbleContainer;
        if (needClip) {
            canvas.save();
            canvas.clipPath(underKeyboardBackgroundDrawable.getPath());
        }

        final boolean result = super.drawChild(canvas, child, drawingTime);
        if (needClip) {
            canvas.restore();
        }

        return result;
    }





    private BlurredBackgroundWithFadeDrawable backgroundWithFadeDrawable;

    public void setBackgroundWithFadeDrawable(BlurredBackgroundWithFadeDrawable backgroundWithFadeDrawable) {
        this.backgroundWithFadeDrawable = backgroundWithFadeDrawable;
    }

    private float blurredBottomHeight;
    public void setBlurredBottomHeight(float height) {
        if (blurredBottomHeight != height) {
            blurredBottomHeight = height;
            checkDrawableBounds();
        }
    }

    private float bubbleInputTranlationY;
    public void setInputBubbleTranslationY(float translationY) {
        this.bubbleInputTranlationY = translationY;
        invalidate();
    }

    public void setInputBubbleAlpha(int alpha) {
        if (blurredBackgroundDrawable != null) {
            blurredBackgroundDrawable.setAlpha(alpha);
        }

    }

    private void checkDrawableBounds() {
        if (backgroundWithFadeDrawable == null) {
            return;
        }

        final int oldBound = backgroundWithFadeDrawable.getBounds().top;
        final int newBound = getMeasuredHeight() - Math.round(blurredBottomHeight);

        if (oldBound != newBound) {
            backgroundWithFadeDrawable.setBounds(0, newBound, getMeasuredWidth(), getMeasuredHeight());
            fadeView.invalidate(0, Math.max(0, Math.min(oldBound, newBound)), getMeasuredWidth(), getMeasuredHeight());
            invalidate(0, Math.max(0, Math.min(oldBound, newBound)), getMeasuredWidth(), getMeasuredHeight());
        }
    }


    private boolean captured;

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        final int action = event.getAction();

        if (action == MotionEvent.ACTION_DOWN) {
            final int x = (int) event.getX();
            final int y = (int) event.getY();

            captured = blurredBackgroundDrawable != null && blurredBackgroundDrawable.getAlpha() == 255 && blurredBackgroundDrawable.getBounds().contains(x, y)
                || underKeyboardBackgroundDrawable != null && underKeyboardBackgroundDrawable.getBounds().contains(x, y);

        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            captured = false;
        }

        return captured;
    }
}
