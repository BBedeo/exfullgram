package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RawRes;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.Utilities;
import app.exteraless.appearance.LiquidGlassTuning;
import app.exteraless.appearance.morph.GlassPressDriver;
import app.exteraless.appearance.morph.HeaderGlassMorphLogic;
import org.telegram.messenger.utils.ViewOutlineProviderImpl;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProviderThemed;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import org.telegram.utils.glass.source.GlassSourceColor;

import java.util.ArrayList;

import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;

@SuppressLint("ViewConstructor")
public class FragmentFloatingButton extends FrameLayout implements FactorAnimator.Target, Theme.Colorable {
    private final int ANIMATOR_ID_BUTTON_VISIBLE = 0;
    private final int ANIMATOR_ID_PROGRESS_VISIBLE = 1;

    private final BoolAnimator animatorButtonVisible = new BoolAnimator(ANIMATOR_ID_BUTTON_VISIBLE, this,
        CubicBezierInterpolator.EASE_OUT_QUINT, 380, true);

    private final BoolAnimator animatorProgressVisible = new BoolAnimator(ANIMATOR_ID_PROGRESS_VISIBLE, this,
        CubicBezierInterpolator.EASE_OUT_QUINT, 380);

    private boolean buttonVisibleTarget = true;
    private float buttonVisibilityScale = 1f;
    private boolean usingGlassPressAnimator;
    private final FloatValueHolder buttonVisibleHolder = new FloatValueHolder(1f);
    private @Nullable SpringAnimation buttonVisibleSpring;
    private @Nullable BlurredBackgroundDrawable fabGlassDrawable;
    private final GlassPressDriver glassPressDriver = new GlassPressDriver(this, (level, elastic) -> {
        if (fabGlassDrawable != null) {
            fabGlassDrawable.setElasticPressProgress(elastic);
        }
        applyCombinedScale();
    });


    public final RLottieImageView imageView;
    public final RadialProgressView progressView;
    private final Theme.ResourcesProvider resourcesProvider;
    private ArrayList<View> additionalContentViews;
    private final boolean isSubButton;

    public FragmentFloatingButton(@NonNull Context context, Theme.ResourcesProvider resourcesProvider) {
        this(context, resourcesProvider, false);
    }

    public FragmentFloatingButton(@NonNull Context context, Theme.ResourcesProvider resourcesProvider, boolean isSubButton) {
        super(context);

        this.resourcesProvider = resourcesProvider;
        this.isSubButton = isSubButton;

        imageView = new RLottieImageView(context);
        imageView.setScaleType(ImageView.ScaleType.CENTER);
        addView(imageView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        progressView = new RadialProgressView(context);
        progressView.setSize(dp(18));
        progressView.setStrokeWidth(2);
        addView(progressView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        setAnimatedVisibility(progressView, 0);

        ScaleStateListAnimator.apply(this);
        if (!isSubButton) {
            // exteraGram 12.9.0, FragmentFloatingButton.java:67 — squircle вместо круга.
            setOutlineProvider(app.exteraless.appearance.AppearanceConfig.squareFab()
                    ? ViewOutlineProviderImpl.boundsWithPaddingRoundRect(0, dp(14))
                    : ViewOutlineProviderImpl.BOUNDS_OVAL);
            setTranslationZ(dpf2(0.5f));
        }

        if (isSubButton) {
            iBlur3ColorProviderTabs = new BlurredBackgroundColorProviderThemed(null, Theme.key_dialogBackground) {
                @Override
                public int getStrokeColorTop() {
                    return isDark() ? 0x06FFFFFF : 0x11000000;
                }

                @Override
                public int getStrokeColorBottom() {
                    return isDark() ? 0x11FFFFFF : 0x20000000;
                }

                @Override
                public int getShadowColor() {
                    return isDark() ? 0x04FFFFFF : 0x20000000;
                }
            };
            iBlur3SourceColor = new GlassSourceColor();
            iBlur3Background = new BlurredBackgroundDrawable(iBlur3SourceColor);
            iBlur3Background.setColorProvider(iBlur3ColorProviderTabs);
            iBlur3Background.setStrokeWidth(dpf2(0.4f), dpf2(0.4f));
            iBlur3Background.setRadius(dp(app.exteraless.appearance.AppearanceConfig.squareFab() ? 10 : 18));
            iBlur3Background.setPadding(dp(5.66f));
        }

        updateColors();
    }

    public void setProgressVisible(boolean visible, boolean animated) {
        animatorProgressVisible.setValue(visible, animated);
    }

    private boolean isLiquidGlassMotionActive() {
        return fabGlassDrawable != null && LiquidGlassTuning.isActive() && LiquidGlassTuning.motionEnabled();
    }

    private void syncPressAnimator() {
        final boolean wantGlassPress = isLiquidGlassMotionActive();
        if (usingGlassPressAnimator == wantGlassPress) {
            return;
        }
        usingGlassPressAnimator = wantGlassPress;
        if (wantGlassPress) {
            setStateListAnimator(null);
        } else {
            glassPressDriver.settle();
            if (fabGlassDrawable != null) {
                fabGlassDrawable.setElasticPressProgress(0f);
            }
            ScaleStateListAnimator.apply(this);
        }
        applyCombinedScale();
    }

    private void applyCombinedScale() {
        final float pressScale = isLiquidGlassMotionActive()
                ? HeaderGlassMorphLogic.scaleForPill(glassPressDriver.getLevel(), getWidth(), getHeight(), HeaderGlassMorphLogic.WIDE_PILL_MAX_DELTA)
                : 1f;
        final float combined = buttonVisibilityScale * pressScale;
        setScaleX(combined);
        setScaleY(combined);
    }

    private void applySpringButtonVisibility(float p) {
        final float clamped = Utilities.clamp01(p);
        final float alpha = Utilities.clamp01(clamped * 1.15f);
        buttonVisibilityScale = lerp(0.58f, 1f, Math.max(0f, p));
        setAlpha(alpha);
        applyCombinedScale();
        setVisibility(clamped > 0.005f ? VISIBLE : GONE);
        setClickable(buttonVisibleTarget && clamped >= 0.65f);
        setAdditionalTranslationY(dp(isSubButton ? 36 : 24) * (1f - clamped));
    }

    private void ensureButtonVisibleSpring() {
        if (buttonVisibleSpring != null) {
            return;
        }
        buttonVisibleSpring = new SpringAnimation(buttonVisibleHolder, buttonVisibleTarget ? 1f : 0f);
        buttonVisibleSpring.setMinimumVisibleChange(SpringAnimation.MIN_VISIBLE_CHANGE_SCALE);
        buttonVisibleSpring.setSpring(new SpringForce(buttonVisibleTarget ? 1f : 0f)
                .setStiffness(300f)
                .setDampingRatio(0.82f));
        buttonVisibleSpring.addUpdateListener((animation, value, velocity) -> applySpringButtonVisibility(value));
    }

    public void setButtonVisible(boolean visible, boolean animated) {
        if (!isLiquidGlassMotionActive()) {
            buttonVisibleTarget = visible;
            if (buttonVisibleSpring != null && buttonVisibleSpring.isRunning()) {
                buttonVisibleSpring.cancel();
            }
            buttonVisibleHolder.setValue(visible ? 1f : 0f);
            animatorButtonVisible.setValue(visible, animated);
            return;
        }
        if (buttonVisibleTarget == visible && animated) {
            return;
        }
        buttonVisibleTarget = visible;
        animatorButtonVisible.setValue(visible, false);
        ensureButtonVisibleSpring();
        if (!animated || !isAttachedToWindow()) {
            buttonVisibleSpring.cancel();
            final float target = visible ? 1f : 0f;
            buttonVisibleHolder.setValue(target);
            applySpringButtonVisibility(target);
            if (!visible) {
                glassPressDriver.settle();
            }
            return;
        }
        buttonVisibleSpring.getSpring()
                .setStiffness(visible ? 300f : 360f)
                .setDampingRatio(visible ? 0.82f : 0.90f);
        buttonVisibleSpring.animateToFinalPosition(visible ? 1f : 0f);
    }

    public boolean getButtonVisible() {
        return buttonVisibleTarget;
    }

    public boolean getProgressVisible() {
        return animatorProgressVisible.getValue();
    }

    @Override
    public void onFactorChanged(int id, float factor, float fraction, FactorAnimator callee) {
        if (id == ANIMATOR_ID_BUTTON_VISIBLE) {
            buttonVisibilityScale = lerp(0.4f, 1f, factor);
            setAlpha(factor);
            applyCombinedScale();
            setVisibility(factor > 0 ? VISIBLE : GONE);
            setClickable(factor >= 0.99f);
            setAdditionalTranslationY(dp(isSubButton ? 64 : 40) * (1f - factor));
        } else if (id == ANIMATOR_ID_PROGRESS_VISIBLE) {
            setAnimatedVisibility(progressView, factor);
            setAnimatedVisibility(imageView, 1f - factor);
            if (additionalContentViews != null) {
                for (View v : additionalContentViews) {
                    setAnimatedVisibility(v, 1f - factor);
                }
            }
        }
    }

    public void setAnimation(@RawRes int animation, int size) {
        imageView.setAnimation(animation, size, size);
    }

    public void setImageResource(@DrawableRes int drawable) {
        imageView.setImageResource(drawable);
    }

    private GlassSourceColor iBlur3SourceColor;
    private BlurredBackgroundDrawable iBlur3Background;
    private BlurredBackgroundColorProviderThemed iBlur3ColorProviderTabs;

    private Drawable themedBackground;
    private int themedIconColor;
    private boolean themedIconColorSet;
    private int themedBackgroundColor, themedBackgroundPressedColor;

    public void setupGlass(@Nullable BlurredBackgroundDrawableViewFactory factory) {
        setupGlass(factory, null);
    }

    public void setupGlass(@Nullable BlurredBackgroundDrawableViewFactory factory,
                           @Nullable BlurredBackgroundColorProvider provider) {
        if (factory == null) {
            return;
        }
        final BlurredBackgroundColorProvider resolvedProvider = provider != null
                ? provider
                : (isSubButton
                        ? BlurredBackgroundProviderImpl.dialogsHeaderGlass(resourcesProvider)
                        : BlurredBackgroundProviderImpl.floatingActionButtonGlass(resourcesProvider));
        fabGlassDrawable = factory.create(this, resolvedProvider);
        fabGlassDrawable.setHeaderGlassLens(true);
        fabGlassDrawable.setPadding(isSubButton ? dp(5.66f) : 0);
        fabGlassDrawable.setRadius(getFabGlassRadius(getWidth(), getHeight()));
        if (isSubButton) {
            iBlur3Background = fabGlassDrawable;
            iBlur3SourceColor = null;
            iBlur3ColorProviderTabs = null;
        }
        if (getWidth() > 0 && getHeight() > 0) {
            fabGlassDrawable.setBounds(0, 0, getWidth(), getHeight());
        }
        updateColors();
        syncPressAnimator();
        invalidate();
    }

    private float getFabGlassRadius(int w, int h) {
        if (app.exteraless.appearance.AppearanceConfig.squareFab()) {
            return dp(isSubButton ? 10 : 14);
        }
        if (isSubButton) {
            return dp(18);
        }
        return (w > 0 && h > 0) ? Math.min(w, h) / 2f : dp(24);
    }

    @Override
    public void updateColors() {
        if (imageView == null || progressView == null) {
            return;
        }
        final boolean recolorBackground = themedBackground != null && getBackground() == themedBackground;
        if (isSubButton) {
            final int iconColor = Theme.getColor(Theme.key_actionBarDefaultIcon, resourcesProvider);
            if (iconColor != themedIconColor || !themedIconColorSet) {
                themedIconColor = iconColor;
                themedIconColorSet = true;
                imageView.setColorFilter(iconColor, PorterDuff.Mode.SRC_IN);
            }
            progressView.setProgressColor(Theme.getColor(Theme.key_actionBarDefaultIcon, resourcesProvider));

            if (fabGlassDrawable != null) {
                fabGlassDrawable.setRadius(getFabGlassRadius(getWidth(), getHeight()));
            }
            if (iBlur3SourceColor != null) {
                iBlur3SourceColor.setColor(Theme.getColor(Theme.key_windowBackgroundWhite));
            }
            if (iBlur3ColorProviderTabs != null) {
                iBlur3ColorProviderTabs.updateColors();
            }
            if (iBlur3Background != null) {
                iBlur3Background.updateColors();
            }
            invalidate();

            int rad = dp(app.exteraless.appearance.AppearanceConfig.squareFab() ? 10 : 18);
            int pressedColor = Theme.getColor(Theme.key_listSelector, resourcesProvider);
            if (recolorBackground) {
                if (pressedColor != themedBackgroundPressedColor) {
                    themedBackgroundPressedColor = pressedColor;
                    Theme.setSelectorDrawableColor(themedBackground, pressedColor, true);
                }
            } else {
                setBackground(themedBackground = Theme.createInsetRoundRectDrawable(themedBackgroundPressedColor = pressedColor, rad, dp(6)));
            }
        } else {
            final int iconColor = Theme.getColor(Theme.key_chats_actionIcon, resourcesProvider);
            if (iconColor != themedIconColor || !themedIconColorSet) {
                themedIconColor = iconColor;
                themedIconColorSet = true;
                imageView.setColorFilter(iconColor, PorterDuff.Mode.SRC_IN);
            }
            progressView.setProgressColor(Theme.getColor(Theme.key_chats_actionIcon, resourcesProvider));
            final int color = Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider);
            final int pressedColor = Theme.getColor(Theme.key_featuredStickers_addButtonPressed, resourcesProvider);
            if (fabGlassDrawable != null && LiquidGlassTuning.isActive()) {
                fabGlassDrawable.setRadius(getFabGlassRadius(getWidth(), getHeight()));
                fabGlassDrawable.updateColors();
                if (getBackground() != fabGlassDrawable) {
                    setBackground(fabGlassDrawable);
                }
                themedBackgroundColor = color;
                themedBackgroundPressedColor = pressedColor;
                invalidate();
            } else if (recolorBackground) {
                if (color != themedBackgroundColor || pressedColor != themedBackgroundPressedColor) {
                    themedBackgroundColor = color;
                    themedBackgroundPressedColor = pressedColor;
                    Theme.setSelectorDrawableColor(themedBackground, color, false);
                    Theme.setSelectorDrawableColor(themedBackground, pressedColor, true);
                    themedBackground.invalidateSelf();
                }
            } else {
                themedBackgroundColor = color;
                themedBackgroundPressedColor = pressedColor;
                setBackground(themedBackground = app.exteraless.utils.UIUtil.createFabSelectorDrawable(48, color, pressedColor));
            }
        }
        syncPressAnimator();
    }

    public static final int SIZE = 48;

    public static FrameLayout.LayoutParams createSubButtonLayoutParams() {
        return LayoutHelper.createFrame(48, 48,
                (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.BOTTOM,
                20, 0, 20, 14);
    }

    public static FrameLayout.LayoutParams createDefaultLayoutParams() {
        return LayoutHelper.createFrame(48, 48,
                (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.BOTTOM,
                20, 0, 20, 14);
    }


    public static FrameLayout.LayoutParams createDefaultLayoutParamsBig() {
        return LayoutHelper.createFrame(56, 56,
                (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.BOTTOM,
                20 /*24*/, 0, 20 /*24*/, 14 /*16*/);
    }

    private float additionalTranslationY;
    private float internalTranslationY;
    private boolean setTranslationInternal;

    private void setAdditionalTranslationY(float translationY) {
        if (additionalTranslationY != translationY) {
            setTranslationInternal = true;
            super.setTranslationY(internalTranslationY + translationY);
            setTranslationInternal = false;
            additionalTranslationY = translationY;
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (iBlur3Background != null) {
            iBlur3Background.setBounds(0, 0, w, h);
        }
        if (fabGlassDrawable != null) {
            fabGlassDrawable.setRadius(getFabGlassRadius(w, h));
            fabGlassDrawable.setBounds(0, 0, w, h);
        }
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        if (fabGlassDrawable != null && isSubButton) {
            fabGlassDrawable.setState(getDrawableState());
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        syncPressAnimator();
        final boolean eligible = isLiquidGlassMotionActive() && buttonVisibleTarget && getVisibility() == VISIBLE && getAlpha() > 0.05f;
        glassPressDriver.onTouchEvent(ev, eligible, dp(6));
        final boolean handled = super.dispatchTouchEvent(ev);
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            glassPressDriver.onTouchDispatchResult(handled);
        }
        return handled;
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (changedView == this && visibility != VISIBLE) {
            glassPressDriver.settle();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        glassPressDriver.settle();
        if (buttonVisibleSpring != null) {
            buttonVisibleSpring.cancel();
        }
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (iBlur3Background != null) {
            iBlur3Background.draw(canvas);
        }
        super.draw(canvas);
    }

    @Override
    public void setTranslationY(float translationY) {
        if (internalTranslationY != translationY) {
            setTranslationInternal = true;
            super.setTranslationY(translationY + additionalTranslationY);
            setTranslationInternal = false;
            internalTranslationY = translationY;
        }
    }

    @Override
    public float getTranslationY() {
        if (setTranslationInternal) {
            return super.getTranslationY();
        }

        return internalTranslationY;
    }

    public void addAdditionalView(View view) {
        if (additionalContentViews == null) {
            additionalContentViews = new ArrayList<>();
        }
        additionalContentViews.add(view);
        setAnimatedVisibility(view, 1f - animatorProgressVisible.getFloatValue());
    }

    public static void setAnimatedVisibility(@Nullable View v, float f) {
        if (v == null) {
            return;
        }

        v.setAlpha(f);
        v.setScaleX(lerp(0.4f, 1f, f));
        v.setScaleY(lerp(0.4f, 1f, f));
        v.setVisibility(f > 0 ? VISIBLE : GONE);
    }
}
