/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.ActionBar;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.find;
import static org.telegram.messenger.AndroidUtilities.lerp;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.VectorDrawable;
import android.text.Layout;
import android.text.SpannableString;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.transition.TransitionValues;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewPropertyAnimator;
import android.view.animation.Interpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;
import androidx.core.graphics.ColorUtils;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.Adapters.FiltersView;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.ChatAvatarContainer;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.EllipsizeSpanAnimator;
import org.telegram.ui.Components.FireworksEffect;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.SectionsScrollView;
import org.telegram.ui.Components.SizeNotifierFrameLayout;
import org.telegram.ui.Components.SnowflakesEffect;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.utils.glass.source.GlassSourceCrossfade;
import org.telegram.ui.MainTabsLayout;

import java.util.ArrayList;

import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.android.animator.ReplaceAnimator;
import java.util.HashSet;

import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.appearance.LiquidGlassTuning;
import app.exteraless.appearance.morph.GlassMorphMath;
import app.exteraless.appearance.morph.LiquidGlassPreset;
import tw.nekomimi.nekogram.NekoConfig;
import xyz.nextalone.nagram.NaConfig;

public class ActionBar extends FrameLayout implements FactorAnimator.Target, Theme.Colorable, MenuOverlayHost {

    public static class ActionBarMenuOnItemClick {
        public void onItemClick(int id) {

        }

        public boolean canOpenMenu() {
            return true;
        }
    }

    private BlurredBackgroundDrawable glassDrawable;
    private boolean drawGlassMiddlePill = true;
    private BlurredBackgroundDrawable glassDrawableBack;
    private BlurredBackgroundDrawable glassDrawableMenu;
    private BlurredBackgroundDrawable glassDrawableActionLeft;
    private BlurredBackgroundDrawable glassDrawableActionRight;
    private float glassShadowAlpha = 1f;
    private boolean lastMenuHugsAvatar;
    private app.exteraless.appearance.morph.HeaderGlassMorphController headerMorph;
    private Runnable pendingMenuJellyRunnable;
    private INavigationLayout.BackButtonState backButtonState = INavigationLayout.BackButtonState.BACK;
    public UnreadImageView backButtonImageView;
    private BackupImageView avatarSearchImageView;
    private Drawable backButtonDrawable;
    private final SimpleTextView[] titleTextView = new SimpleTextView[2];
    private SimpleTextView subtitleTextView;
    private SimpleTextView additionalSubtitleTextView;
    private View actionModeTop;
    private int actionModeColor;
    private int actionBarColor;
    private boolean isMenuOffsetSuppressed;
    public ActionBarMenu menu;
    private ActionBarMenu actionMode;
    private String actionModeTag;
    private boolean ignoreLayoutRequest;
    protected boolean occupyStatusBar = true;
    protected boolean actionModeVisible;
    private boolean addToContainer = true;
    private boolean clipContent;
    private boolean interceptTouches = true;
    private boolean forceSkipTouches;
    private int extraHeight;
    private AnimatorSet actionModeAnimation;
    private View actionModeExtraView;
    private View actionModeTranslationView;
    private View actionModeShowingView;
    private View[] actionModeHidingViews;

    private boolean supportsHolidayImage;
    private SnowflakesEffect snowflakesEffect;
    private FireworksEffect fireworksEffect;
    private Paint.FontMetricsInt fontMetricsInt;
    private boolean manualStart;
    private Rect rect;

    private int titleRightMargin;

    private boolean allowOverlayTitle;
    private CharSequence lastTitle;
    private Drawable lastRightDrawable;
    private OnClickListener rightDrawableOnClickListener;
    private CharSequence lastOverlayTitle;
    private Object[] overlayTitleToSet = new Object[3];
    private Runnable lastRunnable;
    private boolean titleOverlayShown;
    private Runnable titleActionRunnable;
    private boolean castShadows = true;
    private boolean titleScrollNonFitText;
    private int shadowAlpha = 0xFF;

    public boolean menuOccupyBack;
    protected boolean isSearchFieldVisible;
    public float searchFieldVisibleAlpha;
    public int itemsBackgroundColor;
    protected int itemsActionModeBackgroundColor;
    protected int itemsColor;
    protected int itemsActionModeColor;
    private boolean isBackOverlayVisible;
    protected BaseFragment parentFragment;
    public ActionBarMenuOnItemClick actionBarMenuOnItemClick;
    private int titleColorToSet = 0;
    private boolean overlayTitleAnimation;
    private boolean titleAnimationRunning;
    private boolean fromBottom;
    private boolean centerScale;
    private CharSequence subtitle;
    private boolean drawBackButton;
    private boolean attached;
    private boolean resumed;
    private boolean attachState;
    private FrameLayout titlesContainer;
    private boolean useContainerForTitles;
    private boolean centerTitleAndGlass;
    private boolean drawSectionsBackground;

    private View.OnTouchListener interceptTouchEventListener;
    private final Theme.ResourcesProvider resourcesProvider;

    SizeNotifierFrameLayout contentView;
    boolean blurredBackground;
    public Paint blurScrimPaint = new Paint();
    Rect rectTmp = new Rect();

    EllipsizeSpanAnimator ellipsizeSpanAnimator = new EllipsizeSpanAnimator(this);

    public ActionBar(Context context) {
        this(context, null);
    }

    public ActionBar(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        setOnClickListener(v -> {
            if (isSearchFieldVisible()) {
                return;
            }
            if (titleActionRunnable != null) {
                titleActionRunnable.run();
            }
        });
    }

    private boolean glassMode;
    private boolean glassOnlyBack;
    private boolean glassModeIsForum;
    private float glassDrawableLeftRadius;
    private float glassAvatarRadius = dp(23);
    private float glassMenuAppliedOuterRadius = -1;
    private float glassMenuAppliedInnerRadius = -1;
    private float glassAvatarGap = dp(6);

    private ChatAvatarContainer chatAvatarContainer;
    public boolean doNotDrawCenterGlass;

    public void setGlassOnlyBack() {
        glassOnlyBack = true;
    }

    public boolean isGlassMode() {
        return glassMode;
    }

    public void setChatAvatarContainer(ChatAvatarContainer chatAvatarContainer) {
        this.chatAvatarContainer = chatAvatarContainer;
    }

    public void setupGlass(BlurredBackgroundDrawableViewFactory factory, BlurredBackgroundColorProvider colorProvider) {
        setupGlass(factory, colorProvider, false);
    }

    public void setupGlass(BlurredBackgroundDrawableViewFactory factory,
                           BlurredBackgroundColorProvider colorProvider,
                           boolean isForum) {
        setBackground(null);
        setClipChildren(false);
        setClipToPadding(false);
        glassMode = true;
        glassModeIsForum = isForum;
        glassFactory = factory;
        glassColorProvider = colorProvider;
        if (headerMorph == null) {
            headerMorph = new app.exteraless.appearance.morph.HeaderGlassMorphController(headerMorphHost);
        }
        headerMorph.setActionModeMorphEnabled(true);

        glassDrawable = factory.create(this)
                .setColorProvider(colorProvider)
                .setPadding(dp(6));
        final int glassAvatarSizeDp = app.exteraless.appearance.ChatHeaderUiHelper.getChatAvatarSizeDp();
        glassAvatarGap = app.exteraless.appearance.ChatHeaderUiHelper.isMaterial3ChatHeaderStyle()
            ? dp(3.33f)
            : (dp(46) - app.exteraless.appearance.ChatHeaderUiHelper.getAvatarSizePx(glassAvatarSizeDp)) / 2f;
        glassDrawableLeftRadius = Math.min(dp(23),
            app.exteraless.appearance.ChatHeaderUiHelper.getChatAvatarRadius(glassAvatarSizeDp, isForum, false) + glassAvatarGap);
        glassAvatarRadius = glassDrawableLeftRadius;
        glassMenuAppliedOuterRadius = glassMenuAppliedInnerRadius = -1;
        glassDrawable.setRadius(chatAvatarContainer == null ? dp(23) : glassDrawableLeftRadius, dp(23), dp(23), chatAvatarContainer == null ? dp(23) : glassDrawableLeftRadius);
        glassDrawable.setHeaderGlassLens(headerGlassLens);


        glassDrawableBack = factory.create(this)
                .setColorProvider(colorProvider)
                .setRadius(dp(23))
                .setPadding(dp(6));
        glassDrawableBack.setHeaderGlassLens(headerGlassLens);

        glassDrawableMenu = factory.create(this)
                .setColorProvider(colorProvider)
                .setRadius(dp(23))
                .setPadding(dp(6));
        glassDrawableMenu.setHeaderGlassLens(headerGlassLens);

        glassDrawableActionLeft = factory.create(this)
                .setColorProvider(colorProvider)
                .setRadius(dp(23))
                .setPadding(dp(6));
        glassDrawableActionLeft.setHeaderGlassLens(headerGlassLens);

        glassDrawableActionRight = factory.create(this)
                .setColorProvider(colorProvider)
                .setRadius(dp(23))
                .setPadding(dp(6));
        glassDrawableActionRight.setHeaderGlassLens(headerGlassLens);

        if (menu != null) {
            menu.setTranslationX(-dp(10));
            menu.setGlassMode(true);
        }
        if (actionMode != null) {
            actionMode.setTranslationX(0);
            actionMode.setPadding(0, occupyStatusBar ? AndroidUtilities.statusBarHeight : 0, dp(10), 0);
            actionMode.setGlassMode(true);
            actionMode.drawBlur = false;
            if (!isMaterial3OpaqueBar()) {
                actionModeColor = Color.TRANSPARENT;
                actionMode.setBackgroundColor(Color.TRANSPARENT);
            }
        }
        if (backButtonImageView != null) {
            backButtonImageView.setTranslationX(dp(2));
        }
    }

    private ChatAvatarContainer findGlassAvatarContainer() {
        if (chatAvatarContainer != null) {
            return chatAvatarContainer;
        }
        for (int i = 0; i < getChildCount(); i++) {
            final View child = getChildAt(i);
            if (child instanceof ChatAvatarContainer) {
                return (ChatAvatarContainer) child;
            }
        }
        return null;
    }

    public void updateGlassAvatarRadius(int avatarSizeDp, boolean isForum, boolean hasStories) {
        if (!glassMode || glassDrawable == null) {
            return;
        }
        glassModeIsForum = isForum;
        glassAvatarGap = app.exteraless.appearance.ChatHeaderUiHelper.isMaterial3ChatHeaderStyle()
            ? dp(3.33f)
            : (dp(46) - app.exteraless.appearance.ChatHeaderUiHelper.getAvatarSizePx(avatarSizeDp)) / 2f;
        final float radius = Math.min(dp(23),
            app.exteraless.appearance.ChatHeaderUiHelper.getChatAvatarRadius(avatarSizeDp, isForum, hasStories) + glassAvatarGap);
        if (radius == glassDrawableLeftRadius) {
            return;
        }
        glassDrawableLeftRadius = radius;
        glassAvatarRadius = radius;
        glassMenuAppliedOuterRadius = glassMenuAppliedInnerRadius = -1;
        glassDrawable.setRadius(glassDrawableLeftRadius, dp(23), dp(23), glassDrawableLeftRadius);
        invalidate();
    }

    /* Menus in the overlay of the screen (see ActionBarMenuItem#setSubMenuOverlayProvider) */

    private BlurredBackgroundDrawableViewFactory glassFactory;
    private BlurredBackgroundColorProvider glassColorProvider;
    private BlurredBackgroundDrawableViewFactory menuGlassFactory;
    private GlassSourceCrossfade menuGlassSource;
    private int menuRise;
    private SimpleActionBarMenuOverlay openMenuOverlay;
    private Utilities.Callback0Return<SimpleActionBarMenuOverlay> menuOverlayProvider;
    private boolean allowMenuOverlayFallback;
    private ActionBarMenuItem openMenuItem;
    private final RectF menuItemRect = new RectF();
    private boolean headerGlassLens;
    private boolean compactGlassTitlePill;

    public void setHeaderGlassLens(boolean enabled) {
        headerGlassLens = enabled;
        if (glassDrawable != null) {
            glassDrawable.setHeaderGlassLens(enabled);
        }
        if (glassDrawableBack != null) {
            glassDrawableBack.setHeaderGlassLens(enabled);
        }
        if (glassDrawableMenu != null) {
            glassDrawableMenu.setHeaderGlassLens(enabled);
        }
        if (glassDrawableActionLeft != null) {
            glassDrawableActionLeft.setHeaderGlassLens(enabled);
        }
        if (glassDrawableActionRight != null) {
            glassDrawableActionRight.setHeaderGlassLens(enabled);
        }
        for (int i = 0; i < actionModePills.size(); i++) {
            actionModePills.get(i).setHeaderGlassLens(enabled);
        }
        if (!enabled && headerMorph != null) {
            headerMorph.settle();
        }
    }

    public void setCompactGlassTitlePill(boolean enabled) {
        if (compactGlassTitlePill == enabled) {
            return;
        }
        compactGlassTitlePill = enabled;
        if (enabled && glassDrawable != null && chatAvatarContainer == null) {
            glassDrawable.setRadius(dp(23));
        }
        requestLayout();
        invalidate();
    }

    private BlurredBackgroundColorProvider menuGlassColorProvider;

    /**
     * The glass of the menus in the overlay: the glass of the buttons going over to frosted glass by {@code source}'s
     * progress; without a factory the menus are on the glass of the buttons.
     */
    public void setMenuGlass(BlurredBackgroundDrawableViewFactory factory, GlassSourceCrossfade source) {
        menuGlassFactory = factory;
        menuGlassSource = source;
    }

    public void setMenuGlassColorProvider(@Nullable BlurredBackgroundColorProvider provider) {
        menuGlassColorProvider = provider;
    }

    public void setMenuRise(int rise) {
        menuRise = rise;
    }

    public void setMenuOverlayProvider(@Nullable Utilities.Callback0Return<SimpleActionBarMenuOverlay> provider) {
        menuOverlayProvider = provider;
    }

    public void setAllowMenuOverlayFallback(boolean allowed) {
        allowMenuOverlayFallback = allowed;
    }

    boolean isMenuOverlayFallbackAllowed() {
        return allowMenuOverlayFallback && glassMode && menuGlassFactory != null && menuOverlayProvider != null;
    }

    @Nullable
    SimpleActionBarMenuOverlay getMenuOverlay() {
        return menuOverlayProvider != null ? menuOverlayProvider.run() : null;
    }

    @Override
    public int getMenuRise() {
        return menuRise;
    }

    @Override
    public BlurredBackgroundDrawable createMenuGlass(View owner) {
        final BlurredBackgroundDrawableViewFactory factory = menuGlassFactory != null ? menuGlassFactory : glassFactory;
        if (factory == null) {
            return null;
        }
        return factory.create(owner).setColorProvider(glassColorProvider).setRadius(dp(23)).setPadding(dp(6)).setHeaderGlassLens(headerGlassLens);
    }

    @Override
    public boolean isHeaderGlassLensEnabled() {
        return headerGlassLens;
    }

    @Override
    public BlurredBackgroundColorProvider getMenuGlassColorProvider() {
        return menuGlassColorProvider != null ? menuGlassColorProvider : glassColorProvider;
    }

    @Override
    public int getButtonsGlassBackgroundColor() {
        return glassColorProvider != null ? glassColorProvider.getBackgroundColor() : 0;
    }

    @Override
    public BlurredBackgroundColorProvider getButtonsGlassColorProvider() {
        return glassColorProvider;
    }

    @Override
    public boolean hasMenuGlassStroke() {
        return true;
    }

    @Override
    public void setMenuGlassFrostedProgress(float progress) {
        if (menuGlassSource != null) {
            menuGlassSource.setProgress(progress);
        }
    }

    @Override
    public boolean getMenuItemGlassRect(ActionBarMenuItem item, RectF out) {
        final int p = dp(6);
        if (item.getParent() == menu && glassDrawableMenu != null && !doNotDrawGlassMenu && !glassOnlyBack
                && searchFactor == 0 && getActionModeFactor() == 0 && !glassMenuLastRect.isEmpty()) {
            // not the drawable's bounds: the finger that opened the menu has swollen them
            out.set(glassMenuLastRect);
            out.inset(p, p);
            return true;
        }
        final int s = dp(46);
        final int shapeHalfMax = s / 2;
        final int t = getHeight() - extraHeight - (getCurrentActionBarHeight() + s) / 2 - p;
        final int b = t + s + p * 2;
        final View itemMenu = (View) item.getParent();
        final float cx = (itemMenu != null ? itemMenu.getX() : 0) + item.getX() + item.getWidth() / 2f;
        final float cy = (t + b) * 0.5f;
        float half = shapeHalfMax;
        if (itemMenu == actionMode && item.getWidth() > 0) {
            int h = Math.min(shapeHalfMax, Math.max(dp(10), item.getWidth() / 2 - dp(1)));
            if (item.getLayoutParams() instanceof MarginLayoutParams) {
                final MarginLayoutParams lp = (MarginLayoutParams) item.getLayoutParams();
                h = Math.min(h, Math.max(dp(10), (item.getWidth() + lp.leftMargin + lp.rightMargin) / 2 - dp(1)));
            }
            half = h;
        }
        out.set(cx - half, cy - half, cx + half, cy + half);
        return false;
    }

    @Override
    public boolean ownsItemGlassPill(@Nullable ActionBarMenuItem item) {
        return item != null && actionMode != null && item.getParent() == actionMode
                && glassMode && !isMaterial3OpaqueBar()
                && (actionModeVisible || getActionModeFactor() > 0.01f)
                && item.getVisibility() == VISIBLE && item.getAlpha() > 0.05f;
    }

    @Override
    public View getMenuView() {
        return menu;
    }

    @Nullable
    private View getCenteredPillAvatarView() {
        final ChatAvatarContainer avatarContainer = findGlassAvatarContainer();
        if (avatarContainer == null || avatarContainer.getVisibility() != VISIBLE || !avatarContainer.isAvatarCentered()) {
            return null;
        }
        final View avatarView = avatarContainer.getAvatarImageView();
        return avatarView != null && avatarView.getVisibility() == VISIBLE && avatarView.getWidth() > 0 ? avatarView : null;
    }

    @Nullable
    @Override
    public View getMenuPillExtraView() {
        return getCenteredPillAvatarView();
    }

    /** True while the centered avatar pill is being drawn inside the open menu overlay rather than underneath it. */
    public boolean isMenuAvatarInOverlay() {
        return openMenuOverlay != null && isMenuPillInOverlay() && getCenteredPillAvatarView() != null;
    }

    @Override
    public void setMenuOverlay(SimpleActionBarMenuOverlay overlay, ActionBarMenuItem item) {
        openMenuOverlay = overlay;
        openMenuItem = item;
        if (headerMorph != null) {
            if (overlay != null) {
                headerMorph.onOverlayOpened();
            } else {
                headerMorph.onOverlayClosed();
            }
        }
        final ChatAvatarContainer avatarContainer = findGlassAvatarContainer();
        if (avatarContainer != null) {
            avatarContainer.invalidate();
        }
        invalidate();
    }

    @Override
    public SimpleActionBarMenuOverlay getOpenMenuOverlay() {
        return openMenuOverlay;
    }

    @Override
    public Theme.ResourcesProvider getMenuResourcesProvider() {
        return resourcesProvider;
    }

    /** A menu growing out of the pill of the buttons takes over its glass and its buttons. */
    private boolean isMenuPillInOverlay() {
        return openMenuItem != null && openMenuItem.getParent() == menu && getMenuItemGlassRect(openMenuItem, menuItemRect);
    }

    public boolean isMenuOverlayOpened() {
        return openMenuOverlay != null && openMenuOverlay.isOpened();
    }

    public void closeMenuOverlay(boolean animated) {
        if (openMenuOverlay != null) {
            openMenuOverlay.close(animated);
        }
    }

    public INavigationLayout.BackButtonState getBackButtonState() {
        if (backButtonDrawable instanceof INavigationLayout.IBackButtonDrawable) {
            return ((INavigationLayout.IBackButtonDrawable) backButtonDrawable).getBackButtonState();
        }
        return backButtonState;
    }

    private void createBackButtonImage() {
        if (backButtonImageView != null) {
            return;
        }
        backButtonImageView = new UnreadImageView(getContext());
        backButtonImageView.setScaleType(ImageView.ScaleType.CENTER);
        backButtonImageView.setBackgroundDrawable(Theme.createSelectorDrawable(itemsBackgroundColor));
        backButtonImageView.setPadding(dp(1), 0, 0, 0);
        if (glassMode) {
            backButtonImageView.setTranslationX(dp(2));
        }
        addView(backButtonImageView, LayoutHelper.createFrame(54, 54, Gravity.LEFT | Gravity.TOP));

        backButtonImageView.setOnClickListener(v -> {
            if (!actionModeVisible && isSearchFieldVisible) {
                closeSearchField();
                return;
            }
            if (actionBarMenuOnItemClick != null) {
                actionBarMenuOnItemClick.onItemClick(-1);
            }
        });
        backButtonImageView.setContentDescription(LocaleController.getString(R.string.AccDescrGoBack));
    }

    public Drawable getBackButtonDrawable() {
        return backButtonDrawable;
    }

    public void setBackButtonDrawable(Drawable drawable) {
        if (backButtonImageView == null) {
            createBackButtonImage();
        }
        backButtonImageView.setVisibility(drawable == null ? GONE : VISIBLE);
        backButtonImageView.setImageDrawable(backButtonDrawable = drawable);
        if (drawable instanceof BackDrawable) {
            BackDrawable backDrawable = (BackDrawable) drawable;
            backDrawable.setRotation(isActionModeShowed() ? 1 : 0, false);
            backDrawable.setRotatedColor(itemsActionModeColor);
            backDrawable.setColor(itemsColor);
        } else if (drawable instanceof MenuDrawable) {
            MenuDrawable menuDrawable = (MenuDrawable) drawable;
            menuDrawable.setBackColor(actionBarColor);
            menuDrawable.setIconColor(itemsColor);
        } else if (drawable instanceof BitmapDrawable || drawable instanceof VectorDrawable) {
            backButtonImageView.setColorFilter(new PorterDuffColorFilter(itemsColor, PorterDuff.Mode.SRC_IN));
        }
        if (mAlwaysApplyColorFilterToBackButton) {
            backButtonImageView.setColorFilter(new PorterDuffColorFilter(itemsColor, PorterDuff.Mode.SRC_IN));
        }

        checkBackButtonLayerType();
    }

    private void checkBackButtonLayerType() {
        if (backButtonImageView == null) {
            return;
        }

        // BackDrawable is expensive for render thread because it uses PathStencilCoverOp

        final Drawable drawable = backButtonImageView.getDrawable();
        final int layerToSet = (drawable instanceof BackDrawable || drawable instanceof MenuDrawable) ?
                View.LAYER_TYPE_HARDWARE :
                View.LAYER_TYPE_NONE;

        if (backButtonImageView.getLayerType() != layerToSet) {
            backButtonImageView.setLayerType(layerToSet, null);
            backButtonImageView.invalidate();
        }
    }

    public void setBackButtonContentDescription(CharSequence description) {
        if (backButtonImageView != null) {
            backButtonImageView.setContentDescription(description);
        }
    }

    public void setSupportsHolidayImage(boolean value) {
        supportsHolidayImage = value;
        if (supportsHolidayImage) {
            fontMetricsInt = new Paint.FontMetricsInt();
            rect = new Rect();
        }
        invalidate();
    }

    public BackupImageView getSearchAvatarImageView() {
        return avatarSearchImageView;
    }

    public void setSearchAvatarImageView(BackupImageView backupImageView) {
        if (avatarSearchImageView == backupImageView) {
            return;
        }
        if (avatarSearchImageView != null) {
            removeView(avatarSearchImageView);
        }
        avatarSearchImageView = backupImageView;
        if (avatarSearchImageView != null) {
            addView(avatarSearchImageView);
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (supportsHolidayImage && !titleOverlayShown && !LocaleController.isRTL && ev.getAction() == MotionEvent.ACTION_DOWN) {
            Drawable drawable = Theme.getCurrentHolidayDrawable();
            if (drawable != null && drawable.getBounds().contains((int) ev.getX(), (int) ev.getY())) {
                manualStart = true;
                if (snowflakesEffect == null) {
                    fireworksEffect = null;
                    snowflakesEffect = new SnowflakesEffect(0);
                    titleTextView[0].invalidate();
                    invalidate();
                } else {
                    snowflakesEffect = null;
                    fireworksEffect = new FireworksEffect();
                    titleTextView[0].invalidate();
                    invalidate();
                }
            }
        }
        return interceptTouchEventListener != null && interceptTouchEventListener.onTouch(this, ev) || super.onInterceptTouchEvent(ev);
    }

    protected boolean shouldClipChild(View child) {
        return clipContent && (child == titleTextView[0] || child == titleTextView[1] || child == subtitleTextView || child == menu || child == backButtonImageView || child == additionalSubtitleTextView || child == titlesContainer);
    }

    @Override
    protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
        if (parentFragment != null && parentFragment.getParentLayout() != null && parentFragment.getParentLayout().isActionBarInCrossfade()) {
            return false;
        }
        if (drawBackButton && child == backButtonImageView) {
            return true;
        }
        if (child == menu && openMenuItem != null && isMenuPillInOverlay()) {
            return true;
        }
        if (child == menu && !glassMenuRestRect.isEmpty() && hasSearchItemInMenu()
                && ((menuWidthSpring != null && menuWidthSpring.isRunning() && isSearchPill())
                        || (!isSearchFieldVisible && compactGlassTitlePill && glassDrawableMenu != null))) {
            // Поле поиска разложено на всю ширину сразу, а стеклянная пилюля дорастает до неё
            // пружиной. Подрезаем меню по пилюле и (при раскрытии) подтягиваем его так, чтобы левый
            // край поля шёл за левым краем стекла. При закрытии не сдвигаем меню, чтобы иконки
            // оставались на месте, пока затухающий текст поиска скрывается за сжимающейся пилюлей.
            final int shift = isSearchFieldVisible
                    ? Math.max(0, glassMenuRestRect.left - Math.round(child.getX() + menu.getSearchItemLeft()))
                    : 0;
            canvas.save();
            if (shouldClipChild(child)) {
                canvas.clipRect(0, -getTranslationY() + (occupyStatusBar ? AndroidUtilities.statusBarHeight : 0), getMeasuredWidth(), getMeasuredHeight());
            }
            canvas.clipRect(glassMenuRestRect);
            if (shift > 0) {
                canvas.translate(shift, 0);
            }
            final boolean drawn = super.drawChild(canvas, child, drawingTime);
            canvas.restore();
            return drawn;
        }

        boolean clip = shouldClipChild(child);
        if (clip) {
            canvas.save();
            canvas.clipRect(0, -getTranslationY() + (occupyStatusBar ? AndroidUtilities.statusBarHeight : 0), getMeasuredWidth(), getMeasuredHeight());
        }
        float pressScaleX = 1f;
        float pressScaleY = 1f;
        float pressPivotX = 0f;
        float pressPivotY = 0f;
        final float titleJelly = getTitlePillJellyValue();
        if ((child == titlesContainer || child == titleTextView[0] || child == titleTextView[1]
                || child == subtitleTextView || child == additionalSubtitleTextView || child == chatAvatarContainer)
                && !glassTitleRestRect.isEmpty() && Math.abs(titleJelly) > 0.002f) {
            pressScaleX *= 1f + 0.022f * titleJelly;
            pressScaleY *= 1f - 0.014f * titleJelly;
            pressPivotX = glassTitleRestRect.centerX();
            pressPivotY = glassTitleRestRect.centerY();
        }
        if (headerGlassLens && LiquidGlassTuning.motionEnabled()) {
            if (isHeaderGlassMorphActive()) {
                if (child == backButtonImageView && !glassBackRestRect.isEmpty()) {
                    final float sPress = headerMorph.getNormalPressScale(
                            app.exteraless.appearance.morph.HeaderGlassMorphLogic.SLOT_BACK,
                            glassBackRestRect.width(), glassBackRestRect.height());
                    if (sPress > 1.0005f) {
                        pressScaleX = pressScaleY = sPress;
                        pressPivotX = child.getX() + child.getWidth() * 0.5f;
                        pressPivotY = child.getY() + child.getHeight() * 0.5f;
                    }
                } else if (child == menu && !glassMenuRestRect.isEmpty()) {
                    final float sPress = headerMorph.getNormalPressScale(
                            app.exteraless.appearance.morph.HeaderGlassMorphLogic.SLOT_MENU,
                            glassMenuRestRect.width(), glassMenuRestRect.height());
                    if (sPress > 1.0005f) {
                        pressScaleX = pressScaleY = sPress;
                        pressPivotX = glassMenuRestRect.centerX();
                        pressPivotY = glassMenuRestRect.centerY();
                    }
                } else if ((child == titlesContainer || child == titleTextView[0] || child == titleTextView[1]
                        || child == subtitleTextView || child == additionalSubtitleTextView || child == chatAvatarContainer)
                        && !glassTitleRestRect.isEmpty()) {
                    final float sPress = headerMorph.getNormalPressScale(
                            app.exteraless.appearance.morph.HeaderGlassMorphLogic.SLOT_TITLE,
                            glassTitleRestRect.width(), glassTitleRestRect.height());
                    if (sPress > 1.0005f) {
                        pressScaleX *= sPress;
                        pressScaleY *= sPress;
                        pressPivotX = glassTitleRestRect.centerX();
                        pressPivotY = glassTitleRestRect.centerY();
                    }
                }
            } else {
                final boolean jelly = app.exteraless.appearance.AppearanceConfig.isJellyAnimations();
                if (child == backButtonImageView) {
                    float f = animatorBackGlassPressed.getFloatValue();
                    if (f > 0.001f) {
                        if (jelly) {
                            f *= 1f + 0.45f * (float) Math.sin(f * Math.PI);
                        }
                        pressScaleX = pressScaleY = 1f + 0.045f * f;
                        pressPivotX = child.getX() + child.getWidth() * 0.5f;
                        pressPivotY = child.getY() + child.getHeight() * 0.5f;
                    }
                } else if (child == menu && !glassMenuRestRect.isEmpty()) {
                    float f = animatorMenuGlassPressed.getFloatValue();
                    if (f > 0.001f) {
                        if (jelly) {
                            f *= 1f + 0.45f * (float) Math.sin(f * Math.PI);
                        }
                        pressScaleX = pressScaleY = 1f + 0.032f * f;
                        pressPivotX = glassMenuRestRect.centerX();
                        pressPivotY = glassMenuRestRect.centerY();
                    }
                } else if ((child == titlesContainer || child == titleTextView[0] || child == titleTextView[1]
                        || child == subtitleTextView || child == additionalSubtitleTextView || child == chatAvatarContainer)
                        && !glassTitleRestRect.isEmpty()) {
                    float f = animatorTitleGlassPressed.getFloatValue();
                    if (f > 0.001f) {
                        if (jelly) {
                            f *= 1f + 0.45f * (float) Math.sin(f * Math.PI);
                        }
                        final float sPress = 1f + 0.028f * f;
                        pressScaleX *= sPress;
                        pressScaleY *= sPress;
                        pressPivotX = glassTitleRestRect.centerX();
                        pressPivotY = glassTitleRestRect.centerY();
                    }
                }
            }
        }
        final float pressScale = Math.max(pressScaleX, pressScaleY);
        final int pressSave = (Math.abs(pressScaleX - 1f) > 0.0005f || Math.abs(pressScaleY - 1f) > 0.0005f) ? canvas.save() : -1;
        if (pressSave != -1) {
            if (Math.abs(pressScaleX - pressScaleY) <= 0.0005f) {
                canvas.scale(pressScale, pressScale, pressPivotX, pressPivotY);
            } else {
                canvas.scale(pressScaleX, pressScaleY, pressPivotX, pressPivotY);
            }
        }
        boolean result = super.drawChild(canvas, child, drawingTime);
        if (supportsHolidayImage && !titleOverlayShown && !LocaleController.isRTL && (child == titleTextView[0] || child == titleTextView[1] || child == titlesContainer && useContainerForTitles)) {
            Drawable drawable = Theme.getCurrentHolidayDrawable();
            if (drawable != null) {
                SimpleTextView titleView = child == titlesContainer ? titleTextView[0] : (SimpleTextView) child;
                if (titleView != null && titleView.getVisibility() == View.VISIBLE && titleView.getText() instanceof String) {
                    TextPaint textPaint = titleView.getTextPaint();
                    textPaint.getFontMetricsInt(fontMetricsInt);
                    textPaint.getTextBounds((String) titleView.getText(), 0, 1, rect);
                    int x = titleView.getTextStartX() + Theme.getCurrentHolidayDrawableXOffset() + (rect.width() - (drawable.getIntrinsicWidth() + Theme.getCurrentHolidayDrawableXOffset())) / 2;
                    int y = titleView.getTextStartY() + Theme.getCurrentHolidayDrawableYOffset() + (int) Math.ceil((titleView.getTextHeight() - rect.height()) / 2.0f) + (int) (dp(8) * (1f - titlesContainer.getScaleY()));
                    drawable.setBounds(x, y - drawable.getIntrinsicHeight(), x + drawable.getIntrinsicWidth(), y);
                    drawable.setAlpha((int) (255 * titlesContainer.getAlpha() * titleView.getAlpha()));
                    drawable.draw(canvas);
                    if (overlayTitleAnimationInProgress) {
                        child.invalidate();
                        invalidate();
                    }
                }
            }
            if (NekoConfig.actionBarDecoration.Int() == 3) {
                if (snowflakesEffect != null) {
                    snowflakesEffect = null;
                }
                if (fireworksEffect != null) {
                    fireworksEffect = null;
                }
            } else if (NekoConfig.actionBarDecoration.Int() == 2) {
                if (fireworksEffect == null) {
                    fireworksEffect = new FireworksEffect();
                }
            } else if (NekoConfig.actionBarDecoration.Int() == 1 || Theme.canStartHolidayAnimation()) {
                if (snowflakesEffect == null) {
                    snowflakesEffect = new SnowflakesEffect(0);
                }
            } else if (!manualStart) {
                if (snowflakesEffect != null) {
                    snowflakesEffect = null;
                }
                if (fireworksEffect != null) {
                    fireworksEffect = null;
                }
            }
            if (snowflakesEffect != null) {
                snowflakesEffect.onDraw(this, canvas);
            } else if (fireworksEffect != null) {
                fireworksEffect.onDraw(this, canvas);
            }
        }
        if (pressSave != -1) {
            canvas.restoreToCount(pressSave);
        }
        if (clip) {
            canvas.restore();
        }
        return result;
    }

    @Override
    public void setTranslationY(float translationY) {
        super.setTranslationY(translationY);
        if (clipContent) {
            invalidate();
        }
    }

    public void setBackButtonImage(int resource) {
        if (backButtonImageView == null) {
            createBackButtonImage();
        }
        backButtonImageView.setVisibility(resource == 0 ? GONE : VISIBLE);
        backButtonImageView.setImageResource(resource);
        backButtonImageView.setColorFilter(new PorterDuffColorFilter(itemsColor, PorterDuff.Mode.SRC_IN));
        checkBackButtonLayerType();
    }

    private boolean mAlwaysApplyColorFilterToBackButton;

    public void alwaysApplyColorFilterToBackButton() {
        mAlwaysApplyColorFilterToBackButton = true;
    }

    private void createSubtitleTextView() {
        if (subtitleTextView != null) {
            return;
        }
        subtitleTextView = new SimpleTextView(getContext());
        subtitleTextView.setGravity((isCentered() || centerTitleAndGlass) ? Gravity.CENTER : Gravity.LEFT);
        subtitleTextView.setVisibility(GONE);
        ThemeBind.textColor(subtitleTextView, Theme.key_actionBarDefaultSubtitle, resourcesProvider);
        addView(subtitleTextView, 0, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP));
    }

    public void createAdditionalSubtitleTextView() {
        if (additionalSubtitleTextView != null) {
            return;
        }
        additionalSubtitleTextView = new SimpleTextView(getContext());
        additionalSubtitleTextView.setGravity(isCentered() ? Gravity.CENTER : Gravity.LEFT);
        additionalSubtitleTextView.setVisibility(GONE);
        ThemeBind.textColor(additionalSubtitleTextView, Theme.key_actionBarDefaultSubtitle, resourcesProvider);
        addView(additionalSubtitleTextView, 0, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP));
    }

    public SimpleTextView getAdditionalSubtitleTextView() {
        return additionalSubtitleTextView;
    }

    public void setAddToContainer(boolean value) {
        addToContainer = value;
    }

    public boolean shouldAddToContainer() {
        return addToContainer;
    }

    public void setClipContent(boolean value) {
        clipContent = value;
    }

    public void setSubtitle(CharSequence value) {
        if (value != null && subtitleTextView == null) {
            createSubtitleTextView();
        }
        if (subtitleTextView != null) {
            boolean isEmpty = TextUtils.isEmpty(value);
            subtitleTextView.setVisibility(!isEmpty && !isSearchFieldVisible ? VISIBLE : GONE);
            subtitleTextView.setAlpha(1f);
            if (!isEmpty) {
                subtitleTextView.setText(value);
            }
            subtitle = value;
        }
    }

    private void createTitleTextView(int i) {
        if (titleTextView[i] != null) {
            return;
        }
        titleTextView[i] = new SimpleTextView(getContext());
        titleTextView[i].setGravity(/*isCenterTitle*/isCentered() || centerTitleAndGlass ? Gravity.CENTER : Gravity.LEFT | Gravity.CENTER_VERTICAL);
        if (titleColorToSet != 0) {
            titleTextView[i].setTextColor(titleColorToSet);
        } else {
            ThemeBind.textColor(titleTextView[i], Theme.key_actionBarDefaultTitle, resourcesProvider);
        }
        titleTextView[i].setEmojiColor(titleTextView[i].getTextColor());
        titleTextView[i].setTypeface(AndroidUtilities.bold());
        titleTextView[i].setDrawablePadding(dp(4));
        titleTextView[i].setPadding(0, dp(8), 0, dp(8));
        titleTextView[i].setRightDrawableTopPadding(-dp(1));
        if (useContainerForTitles) {
            titlesContainer.addView(titleTextView[i], 0, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP));
        } else {
            addView(titleTextView[i], 0, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP));
        }
        if (AppearanceConfig.titleTextScrolls() && titleScrollNonFitText) {
            titleTextView[i].setScrollNonFitText(true);
        }
    }

    private boolean isCenterTitle;

    public void centerTitle() {
        isCenterTitle = true;
        if (titleTextView != null) {
            for (int a = 0; a < titleTextView.length; a++) {
                if (titleTextView[a] != null) {
                    titleTextView[a].setGravity(Gravity.CENTER);
                }
            }
        }
    }

    public void setSectionsBackground() {
        this.drawSectionsBackground = true;
    }

    public void setCenterTitleAndGlass(boolean value) {
        if (centerTitleAndGlass == value) {
            return;
        }
        centerTitleAndGlass = value;
        for (SimpleTextView title : titleTextView) {
            if (title != null) {
                title.setGravity(isCentered() || value ? Gravity.CENTER : Gravity.LEFT | Gravity.CENTER_VERTICAL);
            }
        }
        if (subtitleTextView != null) {
            subtitleTextView.setGravity(isCentered() || value ? Gravity.CENTER : Gravity.LEFT | Gravity.CENTER_VERTICAL);
        }
        requestLayout();
        invalidate();
    }

    public void setTitleRightMargin(int value) {
        titleRightMargin = value;
    }

    public void setTitle(CharSequence value) {
        setTitle(value, null);
    }

    public void setTitle(CharSequence value, Drawable rightDrawable) {
        if (value != null && titleTextView[0] == null) {
            createTitleTextView(0);
        }
        if (titleTextView[0] != null) {
            titleTextView[0].setVisibility(value != null && !isSearchFieldVisible ? VISIBLE : INVISIBLE);
            titleTextView[0].setText(lastTitle = value);
            if (UserConfig.getInstance(UserConfig.selectedAccount).isPremiumOrLocal() || (NekoConfig.isGhostModeActive() && NekoConfig.showGhostModeStatus.Bool())) {
                if (attached && lastRightDrawable instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) {
                    ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) lastRightDrawable).setParentView(null);
                }
                lastRightDrawable = rightDrawable;
                final Drawable visibleRightDrawable = getVisibleTitleRightDrawable(rightDrawable);
                titleTextView[0].setRightDrawable(visibleRightDrawable);
                if (attached && visibleRightDrawable instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) {
                    ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) visibleRightDrawable).setParentView(titleTextView[0]);
                }
                titleTextView[0].setRightDrawableOnClick(visibleRightDrawable != null ? rightDrawableOnClickListener : null);
            }
        }
        fromBottom = false;
    }

    private Drawable getVisibleTitleRightDrawable(Drawable drawable) {
        return AppearanceConfig.hideActionBarStatus() ? null : drawable;
    }

    public void setRightDrawableOnClick(OnClickListener onClickListener) {
        rightDrawableOnClickListener = onClickListener;
        if (titleTextView[0] != null) {
            titleTextView[0].setRightDrawableOnClick(rightDrawableOnClickListener);
        }
        if (titleTextView[1] != null) {
            titleTextView[1].setRightDrawableOnClick(rightDrawableOnClickListener);
        }
    }

    public void setTitleColor(int color) {
        if (titleTextView[0] == null) {
            createTitleTextView(0);
        }
        titleColorToSet = color;
        // the caller owns the title color now: drop the default key binding so a theme switch does not overwrite it
        ThemeBind.clear(titleTextView[0]);
        titleTextView[0].setTextColor(color);
        titleTextView[0].setEmojiColor(color);
        if (titleTextView[1] != null) {
            ThemeBind.clear(titleTextView[1]);
            titleTextView[1].setTextColor(color);
            titleTextView[1].setEmojiColor(color);
        }
    }

    int getTitleColorToSet() {
        return titleColorToSet;
    }

    int getSubtitleColorInternal() {
        return subtitleTextView != null ? subtitleTextView.getTextColor() : 0;
    }

    public void setSubtitleColor(int color) {
        if (subtitleTextView == null) {
            createSubtitleTextView();
        }
        ThemeBind.clear(subtitleTextView);
        subtitleTextView.setTextColor(color);
    }

    public void setTitleScrollNonFitText(boolean b) {
        if (titleTextView[0] != null) {
            titleTextView[0].setScrollNonFitText(b);
        }
        if (AppearanceConfig.titleTextScrolls()) {
            titleScrollNonFitText = b;
        }
    }

    public void setPopupItemsColor(int color, boolean icon, boolean forActionMode) {
        if (forActionMode && actionMode != null) {
            actionMode.setPopupItemsColor(color, icon);
        } else if (!forActionMode && menu != null) {
            menu.setPopupItemsColor(color, icon);
        }
    }

    public void setPopupItemsSelectorColor(int color, boolean forActionMode) {
        if (forActionMode && actionMode != null) {
            actionMode.setPopupItemsSelectorColor(color);
        } else if (!forActionMode && menu != null) {
            menu.setPopupItemsSelectorColor(color);
        }
    }

    public void setPopupBackgroundColor(int color, boolean forActionMode) {
        if (forActionMode && actionMode != null) {
            actionMode.redrawPopup(color);
        } else if (!forActionMode && menu != null) {
            menu.redrawPopup(color);
        }
    }

    public SimpleTextView getSubtitleTextView() {
        return subtitleTextView;
    }

    public SimpleTextView getTitleTextView() {
        return titleTextView[0];
    }

    public Paint.FontMetricsInt getTitleFontMetricsInt() {
        if (titleTextView[0] == null) {
            TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            paint.setTextSize(dp(!AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 18 : 20));
            return paint.getFontMetricsInt();
        }
        return titleTextView[0].getPaint().getFontMetricsInt();
    }

    public SimpleTextView getTitleTextView2() {
        return titleTextView[1];
    }

    public String getTitle() {
        if (titleTextView[0] == null) {
            return null;
        }
        return titleTextView[0].getText().toString();
    }

    public String getSubtitle() {
        if (subtitleTextView == null || subtitle == null) {
            return null;
        }
        return subtitle.toString();
    }

    public ActionBarMenu createMenu() {
        if (menu != null) {
            return menu;
        }
        menu = new ActionBarMenu(getContext(), this);
        if (glassMode) {
            menu.setTranslationX(-dp(10));
            menu.setGlassMode(true);
        }
        addView(menu, 0, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, Gravity.RIGHT));
        return menu;
    }

    public void setActionBarMenuOnItemClick(ActionBarMenuOnItemClick listener) {
        actionBarMenuOnItemClick = listener;
    }

    public ActionBarMenuOnItemClick getActionBarMenuOnItemClick() {
        return actionBarMenuOnItemClick;
    }

    public ImageView getBackButton() {
        return backButtonImageView;
    }

    public ActionBarMenu createActionMode() {
        return createActionMode(true, null);
    }

    public boolean actionModeIsExist(String tag) {
        if (actionMode != null && ((actionModeTag == null && tag == null) || (actionModeTag != null && actionModeTag.equals(tag)))) {
            return true;
        }
        return false;
    }

    private Runnable doOnActionModeFactorChanged;

    public void setOnActionModeFactorChangeListener(Runnable listener) {
        doOnActionModeFactorChanged = listener;
    }

    public ActionBarMenu getMenu() {
        return menu;
    }

    public float getActionModeFactor() {
        if (headerMorph != null && headerMorph.isActionModeMorphActive()
                && (actionModeVisible || headerMorph.isActionModeTransitionRunning())) {
            return headerMorph.getActionModeFactor();
        }
        return actionMode != null ? actionMode.getAlpha() : 0;
    }

    public ActionBarMenu createActionMode(boolean needTop, String tag) {
        if (actionModeIsExist(tag)) {
            return actionMode;
        }
        if (actionMode != null) {
            if (headerMorph != null) {
                headerMorph.onActionModeRecreated();
            }
            removeView(actionMode);
            actionMode = null;
        }
        actionModeTag = tag;
        actionMode = new ActionBarMenu(getContext(), this) {
            @Override
            public void setBackgroundColor(int color) {
                actionModeColor = color;
                if (!blurredBackground) {
                    super.setBackgroundColor(actionModeColor);
                }
            }

            @Override
            protected void dispatchDraw(Canvas canvas) {
                if (blurredBackground && drawBlur && actionModeColor != 0) {
                    rectTmp.set(0, 0, getMeasuredWidth(), getMeasuredHeight());
                    blurScrimPaint.setColor(actionModeColor);
                    contentView.drawBlurRect(canvas, 0, rectTmp, blurScrimPaint, true);
                }
                super.dispatchDraw(canvas);
            }

            @Override
            public void setAlpha(float alpha) {
                super.setAlpha(alpha);
                ActionBar.this.invalidate();
                if (doOnActionModeFactorChanged != null) {
                    doOnActionModeFactorChanged.run();
                }
            }

            @Override
            protected void onAttachedToWindow() {
                super.onAttachedToWindow();
                if (contentView != null) {
                    contentView.blurBehindViews.add(this);
                }
            }

            @Override
            protected void onDetachedFromWindow() {
                super.onDetachedFromWindow();
                if (contentView != null) {
                    contentView.blurBehindViews.remove(this);
                }
            }
        };
        actionMode.setTranslationX(0);
        actionMode.setGlassMode(glassMode);
        actionMode.isActionMode = true;
        actionMode.setClickable(true);
        if (glassMode) {
            actionMode.drawBlur = false;
            actionModeColor = Color.TRANSPARENT;
            actionMode.setBackgroundColor(Color.TRANSPARENT);
        } else {
            ThemeBind.backgroundColor(actionMode, Theme.key_actionBarActionModeDefault, resourcesProvider);
        }
        addView(actionMode, indexOfChild(backButtonImageView));
        actionMode.setPadding(0, occupyStatusBar ? AndroidUtilities.statusBarHeight : 0, glassMode ? dp(10) : 0, 0);
        FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) actionMode.getLayoutParams();
        layoutParams.height = LayoutHelper.MATCH_PARENT;
        layoutParams.width = LayoutHelper.MATCH_PARENT;
        layoutParams.bottomMargin = extraHeight;
        layoutParams.gravity = Gravity.RIGHT;
        actionMode.setLayoutParams(layoutParams);
        actionMode.setVisibility(INVISIBLE);

//        if (occupyStatusBar && needTop && actionModeTop == null && !blurredBackground) {
//            actionModeTop = new View(getContext());
//            actionModeTop.setBackgroundColor(getThemedColor(Theme.key_actionBarActionModeDefaultTop));
//            addView(actionModeTop);
//            layoutParams = (FrameLayout.LayoutParams) actionModeTop.getLayoutParams();
//            layoutParams.height = AndroidUtilities.statusBarHeight;
//            layoutParams.width = LayoutHelper.MATCH_PARENT;
//            layoutParams.gravity = Gravity.TOP | Gravity.LEFT;
//            actionModeTop.setLayoutParams(layoutParams);
//            actionModeTop.setVisibility(INVISIBLE);
//        }

        return actionMode;
    }

    public void onDrawCrossfadeContent(Canvas canvas, boolean front, boolean hideBackDrawable, float progress) {
        for (int i = 0; i < getChildCount(); i++) {
            View ch = getChildAt(i);
            if ((!hideBackDrawable || ch != backButtonImageView) && ch.getVisibility() == View.VISIBLE && ch instanceof ActionBarMenu) {
                canvas.save();
                canvas.translate(ch.getX(), ch.getY());
                ch.draw(canvas);
                canvas.restore();
            }
        }

        canvas.save();
        canvas.translate(front ? getWidth() * progress * 0.5f : -getWidth() * 0.4f * (1f - progress), 0);
        for (int i = 0; i < getChildCount(); i++) {
            View ch = getChildAt(i);
            if ((!hideBackDrawable || ch != backButtonImageView) && ch.getVisibility() == View.VISIBLE && ch.getAlpha() != 0 && !(ch instanceof ActionBarMenu)) {
                canvas.save();
                canvas.translate(ch.getX(), ch.getY());
                ch.draw(canvas);
                canvas.restore();
            }
        }
        canvas.restore();
    }

    public void showActionMode() {
        showActionMode(true, null, null, null, null, null, 0);
    }

    public void showActionMode(boolean animated) {
        showActionMode(animated, null, null, null, null, null, 0);
    }

    public void showActionMode(boolean animated, View extraView, View showingView, View[] hidingViews, boolean[] hideView, View translationView, int translation) {
        if (actionMode == null || actionModeVisible) {
            return;
        }
        actionModeVisible = true;
        final boolean morphActionMode = headerMorph != null && headerMorph.isActionModeMorphActive();
        checkMenuItemsWidth();
        if (animated) {
            ArrayList<Animator> animators = new ArrayList<>();
            if (!morphActionMode) {
                animators.add(ObjectAnimator.ofFloat(actionMode, View.ALPHA, 0.0f, 1.0f));
            }
            if (hidingViews != null) {
                for (int a = 0; a < hidingViews.length; a++) {
                    if (hidingViews[a] != null) {
                        animators.add(ObjectAnimator.ofFloat(hidingViews[a], View.ALPHA, 1.0f, 0.0f));
                    }
                }
            }
            if (showingView != null) {
                animators.add(ObjectAnimator.ofFloat(showingView, View.ALPHA, 0.0f, 1.0f));
            }
            if (translationView != null) {
                animators.add(ObjectAnimator.ofFloat(translationView, View.TRANSLATION_Y, translation));
                actionModeTranslationView = translationView;
            }
            actionModeExtraView = extraView;
            actionModeShowingView = showingView;
            actionModeHidingViews = hidingViews;
            if (actionModeExtraView != null) {
                animators.add(ObjectAnimator.ofFloat(actionModeExtraView, View.TRANSLATION_Y, 0));
            }
            if (!morphActionMode && actionModeColor == 0) {
                if (!isSearchFieldVisible) {
                    if (titleTextView[0] != null) {
                        animators.add(ObjectAnimator.ofFloat(titleTextView[0], View.ALPHA, 0));
                    }
                    if (subtitleTextView != null && !TextUtils.isEmpty(subtitle)) {
                        animators.add(ObjectAnimator.ofFloat(subtitleTextView, View.ALPHA, 0));
                    }
                }
                if (menu != null) {
                    animators.add(ObjectAnimator.ofFloat(menu, View.ALPHA, 0));
                }
            }
            final int color = actionModeColor == 0 ? actionBarColor : actionModeColor;
            if (color == 0 || glassMode) {
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needCheckSystemBarColors);
            } else if (ColorUtils.calculateLuminance(color) < 0.7f) {
                AndroidUtilities.setLightStatusBar((Activity) getContext(), false);
            } else {
                AndroidUtilities.setLightStatusBar((Activity) getContext(), true);
            }
            if (actionModeAnimation != null) {
                actionModeAnimation.cancel();
                actionModeAnimation = null;
            }
            if (!morphActionMode || !animators.isEmpty()) {
                actionModeAnimation = new AnimatorSet();
                actionModeAnimation.playTogether(animators);
                if (!morphActionMode && backgroundUpdateListener != null) {
                    ValueAnimator alphaUpdate = ValueAnimator.ofFloat(0, 1);
                    alphaUpdate.addUpdateListener(anm -> {
                        if (backgroundUpdateListener != null) {
                            backgroundUpdateListener.run();
                        }
                    });
                    actionModeAnimation.playTogether(alphaUpdate);
                }
                actionModeAnimation.setDuration(200);
                actionModeAnimation.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationStart(Animator animation) {
                        if (!morphActionMode) {
                            actionMode.setVisibility(VISIBLE);
                        }
                    }

                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (actionModeAnimation != null && actionModeAnimation.equals(animation)) {
                            actionModeAnimation = null;
                            if (!morphActionMode) {
                                if (titleTextView[0] != null) {
                                    titleTextView[0].setVisibility(INVISIBLE);
                                }
                                if (subtitleTextView != null && !TextUtils.isEmpty(subtitle)) {
                                    subtitleTextView.setVisibility(INVISIBLE);
                                }
                                if (menu != null) {
                                    menu.setVisibility(INVISIBLE);
                                }
                            }
                            if (actionModeHidingViews != null) {
                                for (int a = 0; a < actionModeHidingViews.length; a++) {
                                    if (actionModeHidingViews[a] != null) {
                                        if (hideView == null || a >= hideView.length || hideView[a]) {
                                            actionModeHidingViews[a].setVisibility(INVISIBLE);
                                        }
                                    }
                                }
                            }
                        }
                    }

                    @Override
                    public void onAnimationCancel(Animator animation) {
                        if (actionModeAnimation != null && actionModeAnimation.equals(animation)) {
                            actionModeAnimation = null;
                        }
                    }
                });
                actionModeAnimation.start();
            }
            if (morphActionMode) {
                headerMorph.onActionModeShow(true);
            }
            if (backButtonImageView != null) {
                Drawable drawable = backButtonImageView.getDrawable();
                if (drawable instanceof BackDrawable) {
                    ((BackDrawable) drawable).setRotation(1, true);
                }
                backButtonImageView.setBackgroundDrawable(Theme.createSelectorDrawable(itemsActionModeBackgroundColor));
            }
        } else {
            if (actionModeAnimation != null) {
                actionModeAnimation.cancel();
                actionModeAnimation = null;
            }
            if (hidingViews != null) {
                for (int a = 0; a < hidingViews.length; a++) {
                    if (hidingViews[a] != null) {
                        hidingViews[a].setAlpha(0.0f);
                    }
                }
            }
            if (showingView != null) {
                showingView.setAlpha(1.0f);
            }
            if (translationView != null) {
                translationView.setTranslationY(translation);
                actionModeTranslationView = translationView;
            }
            actionModeExtraView = extraView;
            if (actionModeExtraView != null) {
                actionModeExtraView.setTranslationY(0);
            }
            actionModeShowingView = showingView;
            actionModeHidingViews = hidingViews;
            final int color = actionModeColor == 0 ? actionBarColor : actionModeColor;
            if (color == 0 || glassMode) {
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needCheckSystemBarColors);
            } else if (ColorUtils.calculateLuminance(color) < 0.7f) {
                AndroidUtilities.setLightStatusBar((Activity) getContext(), false);
            } else {
                AndroidUtilities.setLightStatusBar((Activity) getContext(), true);
            }
            if (morphActionMode) {
                headerMorph.onActionModeShow(false);
            } else {
                actionMode.setAlpha(1.0f);
                actionMode.setVisibility(VISIBLE);
                if (titleTextView[0] != null) {
                    titleTextView[0].setVisibility(INVISIBLE);
                }
                if (subtitleTextView != null && !TextUtils.isEmpty(subtitle)) {
                    subtitleTextView.setVisibility(INVISIBLE);
                }
                if (menu != null) {
                    menu.setVisibility(INVISIBLE);
                }
            }
            if (actionModeHidingViews != null) {
                for (int a = 0; a < actionModeHidingViews.length; a++) {
                    if (actionModeHidingViews[a] != null) {
                        if (hideView == null || a >= hideView.length || hideView[a]) {
                            actionModeHidingViews[a].setVisibility(INVISIBLE);
                        }
                    }
                }
            }
            if (backButtonImageView != null) {
                Drawable drawable = backButtonImageView.getDrawable();
                if (drawable instanceof BackDrawable) {
                    ((BackDrawable) drawable).setRotation(1, false);
                }
                backButtonImageView.setBackgroundDrawable(Theme.createSelectorDrawable(itemsActionModeBackgroundColor));
            }
        }
    }

    public void hideActionMode() {
        if (actionMode == null || !actionModeVisible) {
            return;
        }
        if (openMenuOverlay != null && openMenuItem != null && openMenuItem.getParent() == actionMode) {
            closeMenuOverlay(false);
        }
        actionMode.hideAllPopupMenus();
        actionModeVisible = false;
        final boolean morphActionMode = headerMorph != null && headerMorph.isActionModeMorphActive();
        if (!morphActionMode && headerMorph != null && headerMorph.isActionModeTransitionRunning()) {
            headerMorph.onActionModeHide(false);
        }
        if (pendingMenuJellyRunnable != null) {
            removeCallbacks(pendingMenuJellyRunnable);
            pendingMenuJellyRunnable = null;
        }
        if (glassMode && glassDrawableMenu != null && !isHeaderGlassMorphActive()
                && !app.exteraless.appearance.M3SurfaceHelper.isMaterial3OpaqueChrome()) {
            pendingMenuJellyRunnable = () -> {
                pendingMenuJellyRunnable = null;
                if (!actionModeVisible && !isSearchFieldVisible) {
                    kickMenuPillJelly();
                }
            };
            postDelayed(pendingMenuJellyRunnable, 110);
        }
        checkMenuItemsWidth();
        ArrayList<Animator> animators = new ArrayList<>();
        if (!morphActionMode) {
            animators.add(ObjectAnimator.ofFloat(actionMode, View.ALPHA, 0.0f));
        }
        if (actionModeHidingViews != null) {
            for (int a = 0; a < actionModeHidingViews.length; a++) {
                if (actionModeHidingViews[a] != null) {
                    actionModeHidingViews[a].setVisibility(VISIBLE);
                    animators.add(ObjectAnimator.ofFloat(actionModeHidingViews[a], View.ALPHA, 1.0f));
                }
            }
        }
        if (actionModeTranslationView != null) {
            animators.add(ObjectAnimator.ofFloat(actionModeTranslationView, View.TRANSLATION_Y, 0.0f));
            actionModeTranslationView = null;
        }
        if (actionModeShowingView != null) {
            animators.add(ObjectAnimator.ofFloat(actionModeShowingView, View.ALPHA, 0.0f));
        }
        if (actionModeExtraView != null) {
            animators.add(ObjectAnimator.ofFloat(actionModeExtraView, View.TRANSLATION_Y, actionModeExtraView.getMeasuredHeight()));
        }
        if (!morphActionMode) {
            if (!isSearchFieldVisible) {
                if (titleTextView[0] != null) {
                    animators.add(ObjectAnimator.ofFloat(titleTextView[0], View.ALPHA, 1));
                }
                if (subtitleTextView != null && !TextUtils.isEmpty(subtitle)) {
                    animators.add(ObjectAnimator.ofFloat(subtitleTextView, View.ALPHA, 1));
                }
            }
            if (menu != null) {
                animators.add(ObjectAnimator.ofFloat(menu, View.ALPHA, 1));
            }
        }
        if (actionBarColor == 0 || glassMode) {
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needCheckSystemBarColors);
        } else if (ColorUtils.calculateLuminance(actionBarColor) < 0.7f) {
            AndroidUtilities.setLightStatusBar((Activity) getContext(), false);
        } else {
            AndroidUtilities.setLightStatusBar((Activity) getContext(), true);
        }
        if (actionModeAnimation != null) {
            actionModeAnimation.cancel();
            actionModeAnimation = null;
        }
        if (!morphActionMode || !animators.isEmpty()) {
            actionModeAnimation = new AnimatorSet();
            actionModeAnimation.playTogether(animators);
            if (!morphActionMode && backgroundUpdateListener != null) {
                ValueAnimator alphaUpdate = ValueAnimator.ofFloat(0, 1);
                alphaUpdate.addUpdateListener(anm -> {
                    if (backgroundUpdateListener != null) {
                        backgroundUpdateListener.run();
                    }
                });
                actionModeAnimation.playTogether(alphaUpdate);
            }
            actionModeAnimation.setDuration(200);
            actionModeAnimation.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (actionModeAnimation != null && actionModeAnimation.equals(animation)) {
                        actionModeAnimation = null;
                        if (!morphActionMode) {
                            actionMode.setVisibility(INVISIBLE);
                        }
                        if (actionModeExtraView != null) {
                            actionModeExtraView.setVisibility(INVISIBLE);
                        }
                    }
                }

                @Override
                public void onAnimationCancel(Animator animation) {
                    if (actionModeAnimation != null && actionModeAnimation.equals(animation)) {
                        actionModeAnimation = null;
                    }
                }
            });
            actionModeAnimation.start();
        }
        if (morphActionMode) {
            headerMorph.onActionModeHide(true);
        } else {
            if (!isSearchFieldVisible) {
                if (titleTextView[0] != null) {
                    titleTextView[0].setVisibility(VISIBLE);
                }
                if (subtitleTextView != null && !TextUtils.isEmpty(subtitle)) {
                    subtitleTextView.setVisibility(VISIBLE);
                }
            }
            if (menu != null) {
                menu.setVisibility(VISIBLE);
            }
        }
        if (backButtonImageView != null) {
            Drawable drawable = backButtonImageView.getDrawable();
            if (drawable instanceof BackDrawable) {
                ((BackDrawable) drawable).setRotation(0, true);
            }
            backButtonImageView.setBackgroundDrawable(Theme.createSelectorDrawable(itemsBackgroundColor));
        }
    }

    public void showActionModeTop() {
        if (occupyStatusBar && actionModeTop == null) {
            actionModeTop = new View(getContext());
            ThemeBind.backgroundColor(actionModeTop, Theme.key_actionBarActionModeDefaultTop, resourcesProvider);
            addView(actionModeTop);
            FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) actionModeTop.getLayoutParams();
            layoutParams.height = AndroidUtilities.statusBarHeight;
            layoutParams.width = LayoutHelper.MATCH_PARENT;
            layoutParams.gravity = Gravity.TOP | Gravity.LEFT;
            actionModeTop.setLayoutParams(layoutParams);
        }
    }

    public void setActionModeTopColor(int color) {
        if (actionModeTop != null) {
            ThemeBind.clear(actionModeTop);
            actionModeTop.setBackgroundColor(color);
        }
    }

    public void setSearchTextColor(int color, boolean placeholder) {
        if (menu != null) {
            menu.setSearchTextColor(color, placeholder);
        }
    }

    public void setSearchCursorColor(int color) {
        if (menu != null) {
            menu.setSearchCursorColor(color);
        }
    }

    public void setActionModeColor(int color) {
        if (actionMode != null) {
            ThemeBind.clear(actionMode);
            actionMode.setBackgroundColor(color);
        }
    }

    public void setActionModeOverrideColor(int color) {
        if (glassMode) {
            actionModeColor = Color.TRANSPARENT;
            return;
        }
        actionModeColor = color;
    }

    @Override
    public void setBackgroundColor(int color) {
        actionBarColor = color;
        if (!blurredBackground) {
            super.setBackgroundColor(actionBarColor);
        }
        if (backButtonImageView != null) {
            Drawable drawable = backButtonImageView.getDrawable();
            if (drawable instanceof MenuDrawable) {
                ((MenuDrawable) drawable).setBackColor(color);
            }
        }
    }

    public int getBackgroundColor() {
        return actionBarColor;
    }

    /** ThemeBind: the color an action mode view keeps (it is not a real background while the bar is blurred) */
    int getActionModeColorFor(View view) {
        return actionMode != null && actionMode == view ? actionModeColor : 0;
    }

    boolean isActionModeView(View view) {
        return actionMode != null && actionMode == view;
    }

    public boolean isActionModeShowed() {
        return actionMode != null && actionModeVisible;
    }

    public boolean isActionModeShowed(String tag) {
        return actionMode != null && actionModeVisible && ((actionModeTag == null && tag == null) || (actionModeTag != null && actionModeTag.equals(tag)));
    }

    Runnable backgroundUpdateListener;
    AnimatorSet searchVisibleAnimator;
    private final ArrayList<SpringAnimation> searchRevealSprings = new ArrayList<>();
    private Runnable searchRevealRunnable;

    private void cancelSearchRevealAnimations() {
        if (searchRevealRunnable != null) {
            removeCallbacks(searchRevealRunnable);
            searchRevealRunnable = null;
        }
        for (int i = 0; i < searchRevealSprings.size(); i++) {
            searchRevealSprings.get(i).cancel();
        }
        searchRevealSprings.clear();
    }

    private void updateSearchTitlePivot(View view) {
        final int w = view.getWidth();
        final int h = view.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        if (view instanceof SimpleTextView) {
            final SimpleTextView stv = (SimpleTextView) view;
            final int textWidth = stv.getTextWidth();
            final int hGravity = stv.getGravity() & Gravity.HORIZONTAL_GRAVITY_MASK;
            final boolean isCentered = hGravity == Gravity.CENTER_HORIZONTAL || hGravity == Gravity.CENTER;
            if (!isCentered && textWidth > 0 && textWidth < w) {
                final float half = Math.min(w, textWidth) * 0.5f;
                view.setPivotX(LocaleController.isRTL ? (w - half) : half);
            } else {
                view.setPivotX(w * 0.5f);
            }
        } else {
            view.setPivotX(w * 0.5f);
        }
        view.setPivotY(h * 0.5f);
    }

    public void listenToBackgroundUpdate(Runnable invalidate) {
        backgroundUpdateListener = invalidate;
    }

    protected boolean onSearchChangedIgnoreTitles() {
        return false;
    }

    public void onSearchFieldVisibilityChanged(boolean visible) {
        isSearchFieldVisible = visible;
        checkMenuItemsWidth();
        cancelSearchRevealAnimations();
        if (searchVisibleAnimator != null) {
            searchVisibleAnimator.cancel();
        }
        searchVisibleAnimator = new AnimatorSet();
        final ArrayList<View> viewsToHide = new ArrayList<>();

        final boolean ignoreTitles = onSearchChangedIgnoreTitles();
        if (!ignoreTitles) {
            if (titleTextView[0] != null) {
                viewsToHide.add(titleTextView[0]);
            }

            if (subtitleTextView != null && !TextUtils.isEmpty(subtitle)) {
                viewsToHide.add(subtitleTextView);
                subtitleTextView.setVisibility(visible ? INVISIBLE : VISIBLE);
            }
        }

        final boolean playJellyReveal = canPlayJellySpring() && isAttachedToWindow();

        ValueAnimator alphaUpdate = ValueAnimator.ofFloat(searchFieldVisibleAlpha, visible ? 1f : 0f);
        alphaUpdate.setDuration(150);
        alphaUpdate.addUpdateListener(anm -> {
            searchFieldVisibleAlpha = (float) anm.getAnimatedValue();

            if (glassDrawable != null && glassDrawableLeftRadius != dp(23)) {
                final float r1 = dp(23);
                final float r2 = lerp(glassDrawableLeftRadius, dp(23), searchFieldVisibleAlpha);
                glassDrawable.setRadius(r2, r1, r1, r2);
                invalidate();
            }

            if (glassMode && menu != null) {
                menu.setTranslationX(-lerp((float) dp(10), dp(5), searchFieldVisibleAlpha));
            }
            if (backgroundUpdateListener != null) {
                backgroundUpdateListener.run();
            }
        });
        searchVisibleAnimator.playTogether(alphaUpdate);

        for (int i = 0; i < viewsToHide.size(); i++) {
            View view = viewsToHide.get(i);
            view.animate().cancel();
            updateSearchTitlePivot(view);
            if (!visible) {
                view.setVisibility(View.VISIBLE);
                view.setAlpha(0f);
                if (playJellyReveal) {
                    view.setScaleX(0.35f);
                    view.setScaleY(0.52f);
                } else {
                    view.setScaleX(0.95f);
                    view.setScaleY(0.95f);
                    searchVisibleAnimator.playTogether(
                        ObjectAnimator.ofFloat(view, View.ALPHA, 1f).setDuration(150),
                        ObjectAnimator.ofFloat(view, View.SCALE_Y, 1f).setDuration(150),
                        ObjectAnimator.ofFloat(view, View.SCALE_X, 1f).setDuration(150)
                    );
                }
            } else {
                final long hideDur = playJellyReveal ? 95L : 150L;
                final float endScaleX = playJellyReveal ? 0.62f : 0.95f;
                final float endScaleY = playJellyReveal ? 0.72f : 0.95f;
                ObjectAnimator scaleAnim = ObjectAnimator.ofFloat(view, View.SCALE_X, endScaleX).setDuration(hideDur);
                scaleAnim.addUpdateListener(anm -> invalidate());
                searchVisibleAnimator.playTogether(
                    ObjectAnimator.ofFloat(view, View.ALPHA, 0f).setDuration(hideDur),
                    ObjectAnimator.ofFloat(view, View.SCALE_Y, endScaleY).setDuration(hideDur),
                    scaleAnim
                );
            }
        }
        if (avatarSearchImageView != null) {
            avatarSearchImageView.setVisibility(View.VISIBLE);
            searchVisibleAnimator.playTogether(ObjectAnimator.ofFloat(avatarSearchImageView, View.ALPHA, visible ? 1f : 0f).setDuration(150));
        }
        centerScale = true;
        requestLayout();
        searchVisibleAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                for (int i = 0; i < viewsToHide.size(); i++) {
                    View view = viewsToHide.get(i);
                    if (visible) {
                        view.setVisibility(View.INVISIBLE);
                        view.setAlpha(0);
                        view.setScaleX(1f);
                        view.setScaleY(1f);
                    } else if (!playJellyReveal) {
                        view.setAlpha(1f);
                        view.setScaleX(1f);
                        view.setScaleY(1f);
                    }
                }

                if (visible && !ignoreTitles) {
                    if (titleTextView[0] != null) {
                        titleTextView[0].setVisibility(View.GONE);
                    }
                    if (titleTextView[1] != null) {
                        titleTextView[1].setVisibility(View.GONE);
                    }
                }

                if (avatarSearchImageView != null) {
                    if (!visible) {
                        avatarSearchImageView.setVisibility(View.GONE);
                    }
                }
            }
        });

        searchVisibleAnimator.start();

        if (!visible && playJellyReveal && !viewsToHide.isEmpty()) {
            searchRevealRunnable = () -> {
                searchRevealRunnable = null;
                if (isSearchFieldVisible || !isAttachedToWindow()) {
                    return;
                }
                for (int i = 0; i < viewsToHide.size(); i++) {
                    final View view = viewsToHide.get(i);
                    view.setVisibility(View.VISIBLE);
                    updateSearchTitlePivot(view);
                    view.animate().alpha(1f).setDuration(120).start();
                    final FloatValueHolder revealHolder = new FloatValueHolder(0.35f);
                    final SpringAnimation revealSpring = new SpringAnimation(revealHolder, 1f);
                    revealSpring.setMinimumVisibleChange(SpringAnimation.MIN_VISIBLE_CHANGE_SCALE);
                    revealSpring.setSpring(new SpringForce(1f)
                            .setStiffness(LiquidGlassPreset.IOS_EXACT.stiffness)
                            .setDampingRatio(LiquidGlassPreset.IOS_EXACT.damping));
                    revealSpring.addUpdateListener((animation, value, velocity) -> {
                        view.setScaleX(value);
                        view.setScaleY(lerp(0.52f, 1f, (value - 0.35f) / 0.65f));
                        invalidate();
                    });
                    searchRevealSprings.add(revealSpring);
                    revealSpring.start();
                }
                kickTitlePillJelly(1f);
                kickMenuPillJelly();
            };
            postDelayed(searchRevealRunnable, 110);
        } else if (!visible && playJellyReveal && glassMode && glassDrawableMenu != null
                && !app.exteraless.appearance.M3SurfaceHelper.isMaterial3OpaqueChrome()) {
            searchRevealRunnable = () -> {
                searchRevealRunnable = null;
                if (isSearchFieldVisible || !isAttachedToWindow()) {
                    return;
                }
                kickMenuPillJelly();
            };
            postDelayed(searchRevealRunnable, 110);
        }

        if (backButtonImageView != null) {
            Drawable drawable = backButtonImageView.getDrawable();
            if (drawable instanceof MenuDrawable) {
                MenuDrawable menuDrawable = (MenuDrawable) drawable;
                menuDrawable.setRotateToBack(true);
                menuDrawable.setRotation(visible ? 1 : 0, true);
            }
        }
    }

    public void setInterceptTouches(boolean value) {
        interceptTouches = value;
    }

    public void setInterceptTouchEventListener(View.OnTouchListener listener) {
        interceptTouchEventListener = listener;
    }

    public void setExtraHeight(int value) {
        extraHeight = value;
        if (actionMode != null) {
            FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) actionMode.getLayoutParams();
            layoutParams.bottomMargin = extraHeight;
            actionMode.setLayoutParams(layoutParams);
        }
    }

    public int getExtraHeight() {
        return extraHeight;
    }

    public int getMeasuredHeightNoExtra() {
        return getMeasuredHeight() - extraHeight;
    }

    public void closeSearchField() {
        closeSearchField(true);
    }

    public void closeSearchField(boolean closeKeyboard) {
        if (!isSearchFieldVisible || menu == null) {
            return;
        }
        menu.closeSearchField(closeKeyboard);
    }

    public void openSearchField(String text, boolean animated) {
        if (menu == null || text == null) {
            return;
        }
        menu.openSearchField(!isSearchFieldVisible, !isSearchFieldVisible, text, animated);
    }

    public void openSearchField(boolean animated) {
        if (menu == null) {
            return;
        }
        menu.openSearchField(!isSearchFieldVisible, false, "", animated);
    }

    public void setSearchFilter(FiltersView.MediaFilterData filter) {
        if (menu != null) {
            menu.setFilter(filter);
        }
    }

    public void clearSearchFilters() {
        if (menu != null) {
            menu.clearSearchFilters();
        }
    }

    public void setSearchFieldText(String text) {
        menu.setSearchFieldText(text);
    }

    public void onSearchPressed() {
        menu.onSearchPressed();
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        if (backButtonImageView != null) {
            backButtonImageView.setEnabled(enabled);
        }
        if (menu != null) {
            menu.setEnabled(enabled);
        }
        if (actionMode != null) {
            actionMode.setEnabled(enabled);
        }
    }

    @Override
    public void requestLayout() {
        if (ignoreLayoutRequest) {
            return;
        }
        super.requestLayout();
    }

    @Override
    public void onViewAdded(View child) {
        super.onViewAdded(child);
    }

    private int additionalTextLeft;

    public void setAdditionalTextLeft(int x) {
        additionalTextLeft = x;
    }

    private int centerTitleLeft() {
        final boolean back = backButtonImageView != null && backButtonImageView.getVisibility() != GONE;
        if (glassMode) {
            return dp(back ? 76 : 24);
        }
        return dp(back ? (AndroidUtilities.isTablet() ? 80 : 72) : (AndroidUtilities.isTablet() ? 26 : 18));
    }

    private int centerTitleRightBound(int width) {
        if (menu == null || menu.getVisibility() == GONE) {
            return width - dp(16);
        }
        return width - menu.getVisibleItemsMeasuredWidthForCenterTitle();
    }

    private boolean useAdaptiveCenterTitle() {
        return isCentered() && menu != null && menu.getVisibleItemsCount() > 2;
    }

    private boolean isCompactCenteredTitle() {
        return centerTitleAndGlass || (compactGlassTitlePill && isCentered());
    }

    private int centeredTitleAvailableWidth(int width) {
        final int titleLeft = centerTitleLeft();
        final int rightBound = Math.max(titleLeft, centerTitleRightBound(width));
        if (useAdaptiveCenterTitle()) {
            return Math.max(0, rightBound - titleLeft);
        }
        final int half = width / 2;
        return Math.min(Math.max(0, width - dp(120)), Math.max(0, Math.min(half - titleLeft, rightBound - half)) * 2);
    }

    private int centeredTitleX(int width) {
        if (!useAdaptiveCenterTitle()) {
            return width / 2;
        }
        final int titleLeft = centerTitleLeft();
        return titleLeft + (Math.max(titleLeft, centerTitleRightBound(width)) - titleLeft) / 2;
    }


    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getSize(heightMeasureSpec);
        int actionBarHeight = getCurrentActionBarHeight();
        int actionBarHeightSpec = MeasureSpec.makeMeasureSpec(actionBarHeight, MeasureSpec.EXACTLY);

        ignoreLayoutRequest = true;
        if (actionModeTop != null) {
            FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) actionModeTop.getLayoutParams();
            layoutParams.height = AndroidUtilities.statusBarHeight;
        }
        if (actionMode != null) {
            actionMode.setPadding(0, occupyStatusBar ? AndroidUtilities.statusBarHeight : 0, 0, 0);
        }
        ignoreLayoutRequest = false;

        setMeasuredDimension(width, actionBarHeight + (occupyStatusBar ? AndroidUtilities.statusBarHeight : 0) + extraHeight);

        int textLeft;
        if (backButtonImageView != null && backButtonImageView.getVisibility() != GONE) {
            backButtonImageView.measure(MeasureSpec.makeMeasureSpec(dp(54), MeasureSpec.EXACTLY), actionBarHeightSpec);
            textLeft = glassMode ? dp(76) : dp(AndroidUtilities.isTablet() ? 80 : 72);
        } else {
            textLeft = glassMode ? dp(24) : dp(AndroidUtilities.isTablet() ? 26 : 18);
        }
        // textLeft += additionalTextLeft;

        if (menu != null && menu.getVisibility() != GONE) {
            int menuWidth;
            boolean searchFieldIsVisible = menu.searchFieldVisible();
            if (searchFieldIsVisible && !this.isSearchFieldVisible) {
                menuWidth = MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST);
                menu.measure(menuWidth, actionBarHeightSpec);
                int itemsWidth = menu.getItemsMeasuredWidth(true);
                menuWidth = MeasureSpec.makeMeasureSpec(width - searchMenuStart() + menu.getItemsMeasuredWidth(true), MeasureSpec.EXACTLY);
                if (!isMenuOffsetSuppressed) {
                    menu.translateXItems(-itemsWidth);
                }
            } else if (isSearchFieldVisible) {
                menuWidth = MeasureSpec.makeMeasureSpec(width - searchMenuStart(), MeasureSpec.EXACTLY);
                if (!isMenuOffsetSuppressed) {
                    menu.translateXItems(0);
                }
            } else {
                menuWidth = MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST);
                if (!isMenuOffsetSuppressed) {
                    menu.translateXItems(0);
                }
            }
            menu.measure(menuWidth, actionBarHeightSpec);

        }

        for (int i = 0; i < 2; i++) {
            if (titleTextView[0] != null && titleTextView[0].getVisibility() != GONE || subtitleTextView != null && subtitleTextView.getVisibility() != GONE) {
                int menuWidth = menu != null && menu.getVisibility() != GONE && !menu.searchFieldVisible() ? menu.getMeasuredWidth() : 0;
                int availableWidth;
                final boolean compactCentered = isCompactCenteredTitle();
                if (compactCentered) {
                    if (compactGlassTitlePill) {
                        final int safeLeft = getCompactSafeLeft(false);
                        final int menuReserve = menuWidth > 0 ? Math.max(dp(46), menuWidth + dp(10)) : 0;
                        final int safeRight = getCompactSafeRightForMenuWidth(width, menuReserve, titleRightMargin);
                        int pillMaxW = safeRight - safeLeft;
                        if (!centerTitleAndGlass && isCentered() && width > 0) {
                            final int half = width / 2;
                            final int symmetricMaxW = Math.min(half - safeLeft, safeRight - half) * 2;
                            if (symmetricMaxW >= dp(148)) {
                                pillMaxW = Math.min(pillMaxW, symmetricMaxW);
                            }
                        }
                        availableWidth = Math.min(width - textLeft - menuWidth - dp(24) - titleRightMargin,
                                pillMaxW - dp(12) - dp(28));
                    } else {
                        int sideInset = Math.max(textLeft, menuWidth + dp(16) + titleRightMargin);
                        availableWidth = width - sideInset * 2;
                    }
                } else if (isCentered()) {
                    availableWidth = centeredTitleAvailableWidth(width);
                } else {
                    availableWidth = width - menuWidth - dp(16) - textLeft - titleRightMargin;
                }
                availableWidth = Math.max(availableWidth, 0);

                if (((fromBottom && i == 0) || (!fromBottom && i == 1)) && overlayTitleAnimation && titleAnimationRunning) {
                    titleTextView[i].setTextSize(glassMode ? 17 : !AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 18 : 20);
                } else {
                    if (titleTextView[0] != null && titleTextView[0].getVisibility() != GONE && subtitleTextView != null && subtitleTextView.getVisibility() != GONE) {
                        if (titleTextView[i] != null) {
                            titleTextView[i].setTextSize(glassMode ? 17 : AndroidUtilities.isTablet() ? 20 : 18);
                        }
                        subtitleTextView.setTextSize(AndroidUtilities.isTablet() ? 16 : 14);
                        if (additionalSubtitleTextView != null) {
                            additionalSubtitleTextView.setTextSize(AndroidUtilities.isTablet() ? 16 : 14);
                        }
                    } else {
                        if (titleTextView[i] != null && titleTextView[i].getVisibility() != GONE) {
                            titleTextView[i].setTextSize(glassMode ? 17 : !AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 18 : 20);
                        }
                        if (subtitleTextView != null && subtitleTextView.getVisibility() != GONE) {
                            subtitleTextView.setTextSize(!AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 14 : 16);
                        }
                        if (additionalSubtitleTextView != null) {
                            additionalSubtitleTextView.setTextSize(!AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 14 : 16);
                        }
                    }
                }

                if (titleTextView[i] != null && titleTextView[i].getVisibility() != GONE) {
                    titleTextView[i].measure(MeasureSpec.makeMeasureSpec(availableWidth, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(dp(24) + titleTextView[i].getPaddingTop() + titleTextView[i].getPaddingBottom(), MeasureSpec.AT_MOST));
                    if (centerScale) {
                        CharSequence text = titleTextView[i].getText();
                        titleTextView[i].setPivotX(titleTextView[i].getTextPaint().measureText(text, 0, text.length()) / 2f);
                        titleTextView[i].setPivotY((dp(24) >> 1));
                    } else {
                        titleTextView[i].setPivotX(0);
                        titleTextView[i].setPivotY(0);
                    }
                }
                if (subtitleTextView != null && subtitleTextView.getVisibility() != GONE) {
                    subtitleTextView.measure(MeasureSpec.makeMeasureSpec(availableWidth, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(dp(20), MeasureSpec.AT_MOST));
                }
                if (additionalSubTitleOverlayContainer != null) {
                    additionalSubTitleOverlayContainer.measure(MeasureSpec.makeMeasureSpec(availableWidth, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST));
                }
                if (additionalSubtitleTextView != null && additionalSubtitleTextView.getVisibility() != GONE) {
                    additionalSubtitleTextView.measure(MeasureSpec.makeMeasureSpec(availableWidth, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(dp(20), MeasureSpec.AT_MOST));
                }
            }
        }

        if (avatarSearchImageView != null) {
            avatarSearchImageView.measure(
                    MeasureSpec.makeMeasureSpec(dp(42), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(dp(42), MeasureSpec.EXACTLY)
            );
        }

        int childCount = getChildCount();
        for (int i = 0; i < childCount; i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE || child == titleTextView[0] || child == titleTextView[1] || child == additionalSubTitleOverlayContainer || child == subtitleTextView || child == menu || child == backButtonImageView || child == additionalSubtitleTextView || child == avatarSearchImageView) {
                continue;
            }
            measureChildWithMargins(child, widthMeasureSpec, 0, MeasureSpec.makeMeasureSpec(getMeasuredHeight(), MeasureSpec.EXACTLY), 0);
        }
    }

    public void setMenuOffsetSuppressed(boolean menuOffsetSuppressed) {
        isMenuOffsetSuppressed = menuOffsetSuppressed;
    }

    int prevWidth;

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int additionalTop = occupyStatusBar ? AndroidUtilities.statusBarHeight : 0;
        if (prevWidth != getMeasuredWidth()) {
            prevWidth = getMeasuredWidth();
            checkAvatarContainerWidth((avatarWidthSpring != null && avatarWidthSpring.isRunning()) || animatorAvatarContainerWidth.isAnimating());
        }

        int textLeft;
        if (backButtonImageView != null && backButtonImageView.getVisibility() != GONE) {
            backButtonImageView.layout(0, additionalTop, backButtonImageView.getMeasuredWidth(), additionalTop + backButtonImageView.getMeasuredHeight());
            textLeft = glassMode ? dp(76) : dp(AndroidUtilities.isTablet() ? 80 : 72);
        } else {
            textLeft = glassMode ? dp(24) : dp(AndroidUtilities.isTablet() ? 26 : 18);
        }
        textLeft += additionalTextLeft;
        final int titleCenterX = centeredTitleX(getMeasuredWidth());

        if (menu != null && menu.getVisibility() != GONE) {
            int menuLeft = menu.searchFieldVisible() ? searchMenuStart() : (getMeasuredWidth()) - menu.getMeasuredWidth();
            menu.layout(menuLeft, additionalTop, menuLeft + menu.getMeasuredWidth(), additionalTop + menu.getMeasuredHeight());
        }

        final int menuW = menu != null && menu.getVisibility() != GONE && !menu.searchFieldVisible() ? menu.getMeasuredWidth() : 0;
        final boolean compactCentered = isCompactCenteredTitle();
        final int compactCenterX;
        if (compactCentered && compactGlassTitlePill) {
            final SimpleTextView tv0 = titleTextView[0] != null && titleTextView[0].getVisibility() != GONE ? titleTextView[0]
                    : (titleTextView[1] != null && titleTextView[1].getVisibility() != GONE ? titleTextView[1] : null);
            int contentWidth = tv0 != null ? tv0.getFullContentWidth() : 0;
            if (subtitleTextView != null && subtitleTextView.getVisibility() != GONE) {
                contentWidth = Math.max(contentWidth, subtitleTextView.getFullContentWidth());
            }
            final int safeLeft = getCompactSafeLeft(false);
            int menuPillW = 0;
            if (menuW > 0) {
                final int rawMenuW = Math.max(0, menu.getItemsWidth() - dp(2));
                menuPillW = rawMenuW > 0 ? rawMenuW : (menuW + dp(10));
                if (hasForcedMenuWidth) {
                    menuPillW = forcedMenuWidth;
                } else if (hasForcedMenuMinWidth) {
                    menuPillW = Math.max(forcedMenuMinWidth, menuPillW);
                }
            }
            final int safeRight = getCompactSafeRightForMenuWidth(getMeasuredWidth(), menuPillW, titleRightMargin);
            final int minPillWidth = dp(46) + dp(12);
            final int maxAllowedWidth = Math.max(minPillWidth, safeRight - safeLeft);
            final int pillWidth = Math.min(maxAllowedWidth, Math.max(minPillWidth, contentWidth + dp(12) + dp(28)));
            final int halfPill = pillWidth / 2;
            final int minCenter = safeLeft + halfPill;
            final int maxCenter = safeRight - (pillWidth - halfPill);
            compactCenterX = springTitleCenterX(minCenter > maxCenter
                    ? (safeLeft + safeRight) / 2
                    : Math.max(minCenter, Math.min(maxCenter, getMeasuredWidth() / 2)));
        } else {
            compactCenterX = getMeasuredWidth() / 2;
        }

        for (int i = 0; i < 2; i++) {
            if (titleTextView[i] != null && titleTextView[i].getVisibility() != GONE) {
                int textTop;
                if (((fromBottom && i == 0) || (!fromBottom && i == 1)) && overlayTitleAnimation && titleAnimationRunning) {
                    textTop = (getCurrentActionBarHeight() - titleTextView[i].getTextHeight()) / 2;
                } else {
                    if ((subtitleTextView != null && subtitleTextView.getVisibility() != GONE)) {
                        textTop = (getCurrentActionBarHeight() / 2 - titleTextView[i].getTextHeight()) / 2 + dp(2) + dp(!AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 2 : 3);
                    } else {
                        textTop = (getCurrentActionBarHeight() - titleTextView[i].getTextHeight()) / 2;
                    }
                }

                if (isCentered() && !compactCentered) {
                    titleTextView[i].layout(titleCenterX - titleTextView[i].getMeasuredWidth() / 2, additionalTop + textTop - titleTextView[i].getPaddingTop(), titleCenterX + titleTextView[i].getMeasuredWidth() / 2, additionalTop + textTop + titleTextView[i].getTextHeight() - titleTextView[i].getPaddingTop() + titleTextView[i].getPaddingBottom());
                } else {
                    int titleLeft = compactCentered ? (compactCenterX - titleTextView[i].getMeasuredWidth() / 2) : textLeft;
                    titleTextView[i].layout(titleLeft, additionalTop + textTop - titleTextView[i].getPaddingTop(), titleLeft + titleTextView[i].getMeasuredWidth(), additionalTop + textTop + titleTextView[i].getTextHeight() - titleTextView[i].getPaddingTop() + titleTextView[i].getPaddingBottom());
                }

            }
        }
        if (additionalSubTitleOverlayContainer != null) {
            int textTop = getCurrentActionBarHeight() / 2 + (getCurrentActionBarHeight() / 2 - additionalSubTitleOverlayContainer.getMeasuredHeight()) / 2 - dp(2);
            if (isCentered()) {
                additionalSubTitleOverlayContainer.layout(titleCenterX - additionalSubTitleOverlayContainer.getMeasuredWidth() / 2, additionalTop + textTop, titleCenterX + additionalSubTitleOverlayContainer.getMeasuredWidth() / 2, additionalTop + textTop + additionalSubTitleOverlayContainer.getMeasuredHeight());
            } else {
                additionalSubTitleOverlayContainer.layout(textLeft, additionalTop + textTop, textLeft + additionalSubTitleOverlayContainer.getMeasuredWidth(), additionalTop + textTop + additionalSubTitleOverlayContainer.getMeasuredHeight());
            }
        }
        if (subtitleTextView != null && subtitleTextView.getVisibility() != GONE) {
            int textTop = getCurrentActionBarHeight() / 2 + (getCurrentActionBarHeight() / 2 - subtitleTextView.getTextHeight()) / 2 - dp(2);

            if (isCentered() && !compactCentered) {
                subtitleTextView.layout(titleCenterX - subtitleTextView.getMeasuredWidth() / 2, additionalTop + textTop, titleCenterX + subtitleTextView.getMeasuredWidth() / 2, additionalTop + textTop + subtitleTextView.getTextHeight());
            } else {
                int titleLeft = compactCentered ? (compactCenterX - subtitleTextView.getMeasuredWidth() / 2) : textLeft;
                subtitleTextView.layout(titleLeft, additionalTop + textTop, titleLeft + subtitleTextView.getMeasuredWidth(), additionalTop + textTop + subtitleTextView.getTextHeight());
            }

        }

        if (additionalSubtitleTextView != null && additionalSubtitleTextView.getVisibility() != GONE) {
            int textTop = getCurrentActionBarHeight() / 2 + (getCurrentActionBarHeight() / 2 - additionalSubtitleTextView.getTextHeight()) / 2 - dp(!AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 1 : 1);

            if (isCentered()) {
                additionalSubtitleTextView.layout(titleCenterX - additionalSubtitleTextView.getMeasuredWidth() / 2, additionalTop + textTop, titleCenterX + additionalSubtitleTextView.getMeasuredWidth() / 2, additionalTop + textTop + additionalSubtitleTextView.getTextHeight());
            } else {
                additionalSubtitleTextView.layout(textLeft, additionalTop + textTop, textLeft + additionalSubtitleTextView.getMeasuredWidth(), additionalTop + textTop + additionalSubtitleTextView.getTextHeight());
            }

        }

        if (avatarSearchImageView != null) {
            avatarSearchImageView.layout(
                    dp(56 + 8),
                    additionalTop + (getCurrentActionBarHeight() - avatarSearchImageView.getMeasuredHeight()) / 2,
                    dp(56 + 8) + avatarSearchImageView.getMeasuredWidth(),
                    additionalTop + (getCurrentActionBarHeight() + avatarSearchImageView.getMeasuredHeight()) / 2
            );
        }

        int childCount = getChildCount();
        for (int i = 0; i < childCount; i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE || child == titleTextView[0] || child == titleTextView[1] || child == additionalSubTitleOverlayContainer || child == subtitleTextView || child == menu || child == backButtonImageView || child == additionalSubtitleTextView || child == avatarSearchImageView) {
                continue;
            }

            LayoutParams lp = (LayoutParams) child.getLayoutParams();

            int width = child.getMeasuredWidth();
            int height = child.getMeasuredHeight();
            int childLeft;
            int childTop;

            int gravity = lp.gravity;
            if (gravity == -1) {
                gravity = Gravity.TOP | Gravity.LEFT;
            }

            final int absoluteGravity = gravity & Gravity.HORIZONTAL_GRAVITY_MASK;
            final int verticalGravity = gravity & Gravity.VERTICAL_GRAVITY_MASK;

            switch (absoluteGravity & Gravity.HORIZONTAL_GRAVITY_MASK) {
                case Gravity.CENTER_HORIZONTAL:
                    childLeft = (getMeasuredWidth() - width) / 2 + lp.leftMargin - lp.rightMargin;
                    break;
                case Gravity.RIGHT:
                    childLeft = getMeasuredWidth() - width - lp.rightMargin;
                    break;
                case Gravity.LEFT:
                default:
                    childLeft = lp.leftMargin;
            }

            switch (verticalGravity) {
                case Gravity.CENTER_VERTICAL:
                    childTop = (bottom - top - height) / 2 + lp.topMargin - lp.bottomMargin;
                    break;
                case Gravity.BOTTOM:
                    childTop = (bottom - top) - height - lp.bottomMargin;
                    break;
                default:
                    childTop = lp.topMargin;
            }
            child.layout(childLeft, childTop, childLeft + width, childTop + height);
        }
    }

    public void onMenuButtonPressed() {
        if (isActionModeShowed()) {
            return;
        }
        if (menu != null) {
            menu.onMenuButtonPressed();
        }
    }

    public void onResume() {
        resumed = true;
        updateAttachState();
    }

    public void onPause() {
        resumed = false;
        updateAttachState();
        settleGlassMorph();
        if (menu != null) {
            menu.hideAllPopupMenus();
        }
    }

    public void setAllowOverlayTitle(boolean value) {
        allowOverlayTitle = value;
    }

    public void setTitleActionRunnable(Runnable action) {
        lastRunnable = titleActionRunnable = action;
    }

    boolean overlayTitleAnimationInProgress;

    public void setTitleOverlayText(String title, int titleId, Runnable action) {
        if (!allowOverlayTitle || parentFragment.parentLayout == null) {
            return;
        }
        overlayTitleToSet[0] = title;
        overlayTitleToSet[1] = titleId;
        overlayTitleToSet[2] = action;
        if (overlayTitleAnimationInProgress) {
            return;
        }
        if (lastOverlayTitle == null && title == null || (lastOverlayTitle != null && lastOverlayTitle.equals(title))) {
            return;
        }
        lastOverlayTitle = title;

        if (additionalSubTitleOverlayContainer != null) {
            final CharSequence textToSet;
            if (titleId == R.string.ConnectingToProxyWithDots) {
                textToSet = AndroidUtilities.replaceArrows(getString(R.string.TitleSetupProxy), true, dp(8f / 3f), dp(2));
            } else {
                textToSet = null;
            }
            additionalSubTitleOverlayContainer.setText(textToSet, true);
        }


        CharSequence textToSet = title != null ? LocaleController.getString(title, titleId) : lastTitle;
        Drawable rightDrawableToSet = title != null ? null : getVisibleTitleRightDrawable(lastRightDrawable);
        boolean ellipsize = false;
        if (title != null) {
            int index = TextUtils.indexOf(textToSet, "...");
            if (index >= 0) {
                SpannableString spannableString = SpannableString.valueOf(textToSet);
                ellipsizeSpanAnimator.wrap(spannableString, index);
                textToSet = spannableString;
                ellipsize = true;
            }
        }
        titleOverlayShown = title != null;
        if ((textToSet != null && titleTextView[0] == null) || getMeasuredWidth() == 0 || (titleTextView[0] != null && titleTextView[0].getVisibility() != View.VISIBLE)) {
            createTitleTextView(0);
            if (supportsHolidayImage) {
                titleTextView[0].invalidate();
                invalidate();
            }
            titleTextView[0].setText(textToSet);
            titleTextView[0].setDrawablePadding(dp(4));
            titleTextView[0].setRightDrawable(rightDrawableToSet);
            titleTextView[0].setRightDrawableOnClick(rightDrawableOnClickListener);
            if (rightDrawableToSet instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) {
                ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) rightDrawableToSet).setParentView(titleTextView[0]);
            }
            if (ellipsize) {
                ellipsizeSpanAnimator.addView(titleTextView[0]);
            } else {
                ellipsizeSpanAnimator.removeView(titleTextView[0]);
            }
        } else if (titleTextView[0] != null) {
            titleTextView[0].animate().cancel();
            if (titleTextView[1] != null) {
                titleTextView[1].animate().cancel();
            }
            if (titleTextView[1] == null) {
                createTitleTextView(1);
            }
            titleTextView[1].setText(textToSet);
            titleTextView[1].setDrawablePadding(dp(4));
            titleTextView[1].setRightDrawable(rightDrawableToSet);
            titleTextView[1].setRightDrawableOnClick(rightDrawableOnClickListener);
            if (rightDrawableToSet instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) {
                ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) rightDrawableToSet).setParentView(titleTextView[1]);
            }
            if (ellipsize) {
                ellipsizeSpanAnimator.addView(titleTextView[1]);
            }
            overlayTitleAnimationInProgress = true;
            SimpleTextView tmp = titleTextView[1];
            titleTextView[1] = titleTextView[0];
            titleTextView[0] = tmp;
            titleTextView[0].setAlpha(0);
            titleTextView[0].setTranslationY(-dp(20));
            titleTextView[0].animate()
                    .alpha(adaptiveBackgroundHideTitle ? 1.0f - onTopAnimated : 1f)
                    .translationY(0)
                    .setDuration(220).start();
            ViewPropertyAnimator animator = titleTextView[1].animate()
                    .alpha(0);
            if (subtitleTextView == null) {
                animator.translationY(dp(20));
            } else {
                animator.scaleY(0.7f).scaleX(0.7f);
            }
            requestLayout();
            centerScale = true;
            animator.setDuration(220).setListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (titleTextView[1] != null && titleTextView[1].getParent() != null) {
                        ViewGroup viewGroup = (ViewGroup) titleTextView[1].getParent();
                        viewGroup.removeView(titleTextView[1]);
                    }
                    ellipsizeSpanAnimator.removeView(titleTextView[1]);
                    titleTextView[1] = null;
                    overlayTitleAnimationInProgress = false;
                    setTitleOverlayText((String) overlayTitleToSet[0], (int) overlayTitleToSet[1], (Runnable) overlayTitleToSet[2]);
                }
            }).start();
        }
        titleActionRunnable = action != null ? action : lastRunnable;
    }

    public boolean isSearchFieldVisible() {
        return isSearchFieldVisible;
    }

    public void setOccupyStatusBar(boolean value) {
        occupyStatusBar = value;
        if (actionMode != null) {
            actionMode.setPadding(0, occupyStatusBar ? AndroidUtilities.statusBarHeight : 0, 0, 0);
        }
    }

    public boolean getOccupyStatusBar() {
        return occupyStatusBar;
    }

    public void setItemsBackgroundColor(int color, boolean isActionMode) {
        if (isActionMode) {
            itemsActionModeBackgroundColor = color;
            if (actionModeVisible) {
                if (backButtonImageView != null) {
                    backButtonImageView.setBackgroundDrawable(Theme.createSelectorDrawable(itemsActionModeBackgroundColor));
                }
            }
            if (actionMode != null) {
                actionMode.updateItemsBackgroundColor();
            }
        } else {
            itemsBackgroundColor = color;
            if (backButtonImageView != null) {
                backButtonImageView.setBackgroundDrawable(Theme.createSelectorDrawable(itemsBackgroundColor));
            }
            if (menu != null) {
                menu.updateItemsBackgroundColor();
            }
        }
    }

    public void setItemsColor(int color, boolean isActionMode) {
        if (isActionMode) {
            itemsActionModeColor = color;
            if (actionMode != null) {
                actionMode.updateItemsColor();
            }
            if (backButtonImageView != null) {
                Drawable drawable = backButtonImageView.getDrawable();
                if (drawable instanceof BackDrawable) {
                    ((BackDrawable) drawable).setRotatedColor(color);
                } else if (drawable instanceof BitmapDrawable || drawable instanceof VectorDrawable) {
                    backButtonImageView.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
                }
            }
        } else {
            itemsColor = color;
            if (backButtonImageView != null) {
                if (itemsColor != 0) {
                    Drawable drawable = backButtonImageView.getDrawable();
                    if (drawable instanceof BackDrawable) {
                        ((BackDrawable) drawable).setColor(color);
                    } else if (drawable instanceof MenuDrawable) {
                        ((MenuDrawable) drawable).setIconColor(color);
                    } else if (drawable instanceof BitmapDrawable || drawable instanceof VectorDrawable) {
                        backButtonImageView.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
                    }
                }
            }
            if (menu != null) {
                menu.updateItemsColor();
            }
        }

        if (backButtonImageView != null && mAlwaysApplyColorFilterToBackButton) {
            backButtonImageView.setColorFilter(new PorterDuffColorFilter(itemsColor, PorterDuff.Mode.SRC_IN));
        }
    }

    public void setCastShadows(boolean value) {
        if (castShadows != value && getParent() instanceof View) {
            ((View) getParent()).invalidate();
            invalidate();
        }
        castShadows = value;
    }

    public void setDrawGlassMiddlePill(boolean value) {
        if (drawGlassMiddlePill == value) return;
        drawGlassMiddlePill = value;
        invalidate();
    }

    public void setGlassShadowAlpha(float alpha) {
        glassShadowAlpha = alpha;
        if (glassDrawable != null) glassDrawable.setShadowAlpha(alpha);
        if (glassDrawableBack instanceof BlurredBackgroundDrawable) ((BlurredBackgroundDrawable) glassDrawableBack).setShadowAlpha(alpha);
        if (glassDrawableMenu instanceof BlurredBackgroundDrawable) ((BlurredBackgroundDrawable) glassDrawableMenu).setShadowAlpha(alpha);
        for (int i = 0; i < actionModePills.size(); i++) {
            actionModePills.get(i).setShadowAlpha(alpha);
        }
        if (headerMorph != null) {
            headerMorph.updateShadowAlpha(alpha);
        }
        invalidate();
    }

    public void setShadowAlpha(int alpha) {
        if (this.shadowAlpha == alpha) return;
        if (getParent() instanceof View) {
            ((View) getParent()).invalidate();
            invalidate();
        }
        this.shadowAlpha = alpha;
    }

    public int getShadowAlpha() {
        return shadowAlpha;
    }

    public boolean getCastShadows() {
        return castShadows;
    }

    private static boolean containsRectSlop(Rect r, int x, int y, int slop) {
        return !r.isEmpty()
                && x >= r.left - slop && x <= r.right + slop
                && y >= r.top - slop && y <= r.bottom + slop;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        final boolean useMorphPress = isHeaderGlassMorphActive();
        if (useMorphPress) {
            if (animatorBackGlassPressed.getValue() || animatorMenuGlassPressed.getValue() || animatorTitleGlassPressed.getValue()) {
                backGlassPendingRelease = menuGlassPendingRelease = titleGlassPendingRelease = false;
                animatorBackGlassPressed.setValue(false, false);
                animatorMenuGlassPressed.setValue(false, false);
                animatorTitleGlassPressed.setValue(false, false);
            }
            headerMorph.onTouchEvent(ev);
        } else if (headerGlassLens && LiquidGlassTuning.motionEnabled()) {
            final int action = ev.getActionMasked();
            final int x = (int) ev.getX();
            final int y = (int) ev.getY();
            if (action == MotionEvent.ACTION_DOWN) {
                final Rect backR = !glassBackRestRect.isEmpty() ? glassBackRestRect
                        : (glassDrawableBack != null ? glassDrawableBack.getBounds() : glassBackRestRect);
                final Rect menuR = !glassMenuRestRect.isEmpty() ? glassMenuRestRect
                        : (glassDrawableMenu != null ? glassDrawableMenu.getBounds() : glassMenuRestRect);
                final Rect titleR = !glassTitleRestRect.isEmpty() ? glassTitleRestRect
                        : (glassDrawable != null ? glassDrawable.getBounds() : glassTitleRestRect);
                final boolean backHit = glassDrawableBack != null && glassDrawableBack.getAlpha() > 12 && containsRectSlop(backR, x, y, 0);
                final boolean menuHit = glassDrawableMenu != null && glassDrawableMenu.getAlpha() > 12 && !isMenuPillInOverlay() && containsRectSlop(menuR, x, y, 0);
                final boolean titleHit = !backHit && !menuHit && glassDrawable != null && glassDrawable.getAlpha() > 12
                        && drawGlassMiddlePill && !glassOnlyBack && drawGlassTitle && !doNotDrawCenterGlass
                        && containsRectSlop(titleR, x, y, 0);
                backGlassPendingRelease = false;
                menuGlassPendingRelease = false;
                titleGlassPendingRelease = false;
                animatorBackGlassPressed.setValue(backHit, true);
                animatorMenuGlassPressed.setValue(menuHit, true);
                animatorTitleGlassPressed.setValue(titleHit, true);
            } else if (action == MotionEvent.ACTION_MOVE) {
                final int slop = dp(6);
                if (animatorBackGlassPressed.getValue() && (glassDrawableBack == null || !containsRectSlop(glassBackRestRect, x, y, slop))) {
                    backGlassPendingRelease = false;
                    animatorBackGlassPressed.setValue(false, true);
                }
                if (animatorMenuGlassPressed.getValue() && (glassDrawableMenu == null || isMenuPillInOverlay() || !containsRectSlop(glassMenuRestRect, x, y, slop))) {
                    menuGlassPendingRelease = false;
                    animatorMenuGlassPressed.setValue(false, true);
                }
                if (animatorTitleGlassPressed.getValue() && (glassDrawable == null || !containsRectSlop(glassTitleRestRect, x, y, slop))) {
                    titleGlassPendingRelease = false;
                    animatorTitleGlassPressed.setValue(false, true);
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (animatorBackGlassPressed.getValue() && animatorBackGlassPressed.getFloatValue() < 0.96f) {
                    backGlassPendingRelease = true;
                } else {
                    animatorBackGlassPressed.setValue(false, true);
                }
                if (animatorMenuGlassPressed.getValue() && animatorMenuGlassPressed.getFloatValue() < 0.96f) {
                    menuGlassPendingRelease = true;
                } else {
                    animatorMenuGlassPressed.setValue(false, true);
                }
                if (animatorTitleGlassPressed.getValue() && animatorTitleGlassPressed.getFloatValue() < 0.96f) {
                    titleGlassPendingRelease = true;
                } else {
                    animatorTitleGlassPressed.setValue(false, true);
                }
            }
        } else if (animatorBackGlassPressed.getValue() || animatorMenuGlassPressed.getValue() || animatorTitleGlassPressed.getValue()) {
            animatorBackGlassPressed.setValue(false, true);
            animatorMenuGlassPressed.setValue(false, true);
            animatorTitleGlassPressed.setValue(false, true);
        }
        if (glassMode && (chatAvatarContainer != null || compactGlassTitlePill) && !actionModeVisible && !isSearchFieldVisible) {
            if (ev.getAction() == MotionEvent.ACTION_DOWN) {
                final int x = (int) ev.getX();
                final int y = (int) ev.getY();
                View child = chatAvatarContainer != null ? findChildUnder(this, x, y, chatAvatarContainer) : null;
                if (child == null) {
                    child = findChildUnder(this, x, y, null);
                }

                boolean contains = false;
                contains |= glassDrawable != null && glassDrawable.getAlpha() > 12 && glassDrawable.getBounds().contains(x, y);
                if (child != null && child != chatAvatarContainer) {
                    contains |= glassDrawableBack != null && glassDrawableBack.getAlpha() > 12 && glassDrawableBack.getBounds().contains(x, y);
                    contains |= glassDrawableMenu != null && glassDrawableMenu.getAlpha() > 12 && glassDrawableMenu.getBounds().contains(x, y);
                    if (!contains && compactGlassTitlePill && child.isClickable()
                            && child != titlesContainer && child != titleTextView[0] && child != titleTextView[1]
                            && child != subtitleTextView && child != additionalSubtitleTextView) {
                        contains = true;
                    }
                }

                if (!contains) {
                    if (useMorphPress) {
                        headerMorph.onTouchDispatchResult(false);
                    }
                    return false;
                }
            }
        }

        final boolean handled = super.dispatchTouchEvent(ev);
        if (useMorphPress && ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            headerMorph.onTouchDispatchResult(handled);
        }
        return handled;
    }

    public static View findChildUnder(ViewGroup parent, float x, float y, View exclude) {
        for (int i = parent.getChildCount() - 1; i >= 0; i--) {
            View child = parent.getChildAt(i);

            if (child.getVisibility() != View.VISIBLE || child == exclude) continue;

            if (x >= child.getX() && x <= (child.getX() + child.getWidth())
                    && y >= child.getTop() && y <= child.getBottom()) {
                return child;
            }
        }
        return null;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (forceSkipTouches) {
            return false;
        }
        return super.onTouchEvent(event) || interceptTouches;
    }

    public static int getCurrentActionBarHeight() {
        if (AndroidUtilities.isTablet()) {
            // not lower in the landscape: the glass buttons (46dp) are as far from the top as from the side (6dp)
            return dp(46 + 6 * 2);
        } else if (AndroidUtilities.displaySize.x > AndroidUtilities.displaySize.y) {
            return dp(48);
        } else {
            return dp(56);
        }
    }

    public void setTitleAnimated(CharSequence title, boolean fromBottom, long duration) {
        setTitleAnimated(title, fromBottom, duration, null);
    }

    public void setTitleAnimated(CharSequence title, boolean fromBottom, long duration, Interpolator interpolator) {
        if (titleTextView[0] == null || title == null) {
            setTitle(title);
            return;
        }
        boolean crossfade = overlayTitleAnimation && !TextUtils.isEmpty(subtitle);
        if (crossfade) {
            if (subtitleTextView.getVisibility() != View.VISIBLE) {
                subtitleTextView.setVisibility(View.VISIBLE);
                subtitleTextView.setAlpha(0);
            }
            subtitleTextView.animate().alpha(fromBottom ? 0 : 1f).setDuration(220).start();
        }
        if (titleTextView[1] != null) {
            if (titleTextView[1].getParent() != null) {
                ViewGroup viewGroup = (ViewGroup) titleTextView[1].getParent();
                viewGroup.removeView(titleTextView[1]);
            }
            titleTextView[1] = null;
        }
        titleTextView[1] = titleTextView[0];
        titleTextView[0] = null;
        setTitle(title);
        this.fromBottom = fromBottom;
        titleTextView[0].setAlpha(0);
        if (!crossfade) {
            titleTextView[0].setTranslationY(fromBottom ? dp(20) : -dp(20));
        }
        if (interpolator == null && !crossfade && canPlayJellySpring()) {
            titleTextView[0].animate().alpha(1f).setDuration(duration).start();
            SpringAnimation ty = new SpringAnimation(titleTextView[0], DynamicAnimation.TRANSLATION_Y, 0f);
            ty.getSpring().setStiffness(340f).setDampingRatio(0.54f);
            ty.start();
            titleTextView[0].setScaleX(0.95f);
            titleTextView[0].setScaleY(0.95f);
            SpringAnimation sx = new SpringAnimation(titleTextView[0], DynamicAnimation.SCALE_X, 1f);
            sx.getSpring().setStiffness(360f).setDampingRatio(0.52f);
            sx.start();
            SpringAnimation sy = new SpringAnimation(titleTextView[0], DynamicAnimation.SCALE_Y, 1f);
            sy.getSpring().setStiffness(360f).setDampingRatio(0.52f);
            sy.start();
            kickTitlePillJelly(1f);
        } else {
            ViewPropertyAnimator a1 = titleTextView[0].animate().alpha(1f).translationY(0).setDuration(duration);
            if (interpolator != null) {
                a1.setInterpolator(interpolator);
            }
            a1.start();
        }

        titleAnimationRunning = true;
        ViewPropertyAnimator a = titleTextView[1].animate().alpha(0);
        if (!crossfade) {
            a.translationY(fromBottom ? -dp(20) : dp(20));
        }
        if (interpolator != null) {
            a.setInterpolator(interpolator);
        }
        a.setDuration(duration).setListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (titleTextView[1] != null && titleTextView[1].getParent() != null) {
                    ViewGroup viewGroup = (ViewGroup) titleTextView[1].getParent();
                    viewGroup.removeView(titleTextView[1]);
                }
                titleTextView[1] = null;
                titleAnimationRunning = false;

                if (crossfade && fromBottom) {
                    subtitleTextView.setVisibility(View.GONE);
                }

                requestLayout();
            }
        }).start();
        requestLayout();
    }

    // NagramX: use folder name as title
    public void setTitleAnimatedX(CharSequence title, Drawable rightDrawable, boolean forward, long duration) {
        if (titleTextView[0] == null || title == null) {
            setTitle(title, rightDrawable);
            return;
        }
        if (titleTextView[1] != null) {
            if (titleTextView[1].getParent() != null) {
                ViewGroup viewGroup = (ViewGroup) titleTextView[1].getParent();
                viewGroup.removeView(titleTextView[1]);
            }
            titleTextView[1] = null;
        }
        titleTextView[1] = titleTextView[0];
        titleTextView[0] = null;
        setTitle(title, rightDrawable);
        titleTextView[0].setAlpha(0);
        titleTextView[0].setTranslationX(forward ? AndroidUtilities.dp(20) : -AndroidUtilities.dp(20));
        if (canPlayJellySpring()) {
            titleTextView[0].animate().alpha(1f).setDuration(duration).start();
            SpringAnimation tx = new SpringAnimation(titleTextView[0], DynamicAnimation.TRANSLATION_X, 0f);
            tx.getSpring().setStiffness(340f).setDampingRatio(0.54f);
            tx.start();
            titleTextView[0].setScaleX(0.95f);
            titleTextView[0].setScaleY(0.95f);
            SpringAnimation sx = new SpringAnimation(titleTextView[0], DynamicAnimation.SCALE_X, 1f);
            sx.getSpring().setStiffness(360f).setDampingRatio(0.52f);
            sx.start();
            SpringAnimation sy = new SpringAnimation(titleTextView[0], DynamicAnimation.SCALE_Y, 1f);
            sy.getSpring().setStiffness(360f).setDampingRatio(0.52f);
            sy.start();
            kickTitlePillJelly(forward ? 1f : -1f);
        } else {
            titleTextView[0].animate().alpha(1f).translationX(0).setDuration(duration).start();
        }

        titleAnimationRunning = true;
        ViewPropertyAnimator a = titleTextView[1].animate().alpha(0);
        a.translationX(forward ? -AndroidUtilities.dp(20) : AndroidUtilities.dp(20));
        a.setDuration(duration).setListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (titleTextView[1] != null && titleTextView[1].getParent() != null) {
                    ViewGroup viewGroup = (ViewGroup) titleTextView[1].getParent();
                    viewGroup.removeView(titleTextView[1]);
                }
                titleTextView[1] = null;
                titleAnimationRunning = false;

                requestLayout();
            }
        }).start();
        requestLayout();
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        updateAttachState();
        if (actionModeVisible) {
            final int color = actionModeColor == 0 ? actionBarColor : actionModeColor;
            if (color == 0 || glassMode) {
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needCheckSystemBarColors);
            } else if (ColorUtils.calculateLuminance(color) < 0.7f) {
                AndroidUtilities.setLightStatusBar((Activity) getContext(), false);
            } else {
                AndroidUtilities.setLightStatusBar((Activity) getContext(), true);
            }
        }
        if (lastRightDrawable instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) {
            ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) lastRightDrawable).setParentView(titleTextView[0]);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (headerMorph != null && (w != oldw || h != oldh)) {
            headerMorph.onHostSizeChanged(w, h);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        cancelSearchRevealAnimations();
        settleAllGlassAnimationsOnDetach();
        attached = false;
        updateAttachState();
        if (actionModeVisible) {
            if (actionBarColor == 0 || actionModeColor == 0 || glassMode) {
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needCheckSystemBarColors);
            } else {
                if (ColorUtils.calculateLuminance(actionBarColor) < 0.7f) {
                    AndroidUtilities.setLightStatusBar((Activity) getContext(), false);
                } else {
                    AndroidUtilities.setLightStatusBar((Activity) getContext(), true);
                }
            }
        }
        if (lastRightDrawable instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) {
            ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) lastRightDrawable).setParentView(null);
        }
    }

    private void updateAttachState() {
        boolean attachState = attached && resumed;
        if (this.attachState != attachState) {
            this.attachState = attachState;
            if (attachState) {
                ellipsizeSpanAnimator.onAttachedToWindow();
            } else {
                ellipsizeSpanAnimator.onDetachedFromWindow();
            }
        }
    }

    public ActionBarMenu getActionMode() {
        return actionMode;
    }

    public void setOverlayTitleAnimation(boolean ovelayTitleAnimation) {
        this.overlayTitleAnimation = ovelayTitleAnimation;
    }

    public void beginDelayedTransition() {
        if (!LocaleController.isRTL) {
            TransitionSet transitionSet = new TransitionSet();
            transitionSet.setOrdering(TransitionSet.ORDERING_TOGETHER);
            transitionSet.addTransition(new Fade());
            transitionSet.addTransition(new ChangeBounds() {


                public void captureStartValues(TransitionValues transitionValues) {
                    super.captureStartValues(transitionValues);
                    if (transitionValues.view instanceof SimpleTextView) {
                        float textSize = ((SimpleTextView) transitionValues.view).getTextPaint().getTextSize();
                        transitionValues.values.put("text_size", textSize);
                    }
                }

                public void captureEndValues(TransitionValues transitionValues) {
                    super.captureEndValues(transitionValues);
                    if (transitionValues.view instanceof SimpleTextView) {
                        float textSize = ((SimpleTextView) transitionValues.view).getTextPaint().getTextSize();
                        transitionValues.values.put("text_size", textSize);
                    }
                }

                @Override
                public Animator createAnimator(ViewGroup sceneRoot, TransitionValues startValues, TransitionValues endValues) {
                    if (startValues != null && startValues.view instanceof SimpleTextView) {
                        AnimatorSet animatorSet = new AnimatorSet();
                        if (startValues != null && endValues != null) {
                            Animator animator = super.createAnimator(sceneRoot, startValues, endValues);
                            float s = (float) startValues.values.get("text_size") / (float) endValues.values.get("text_size");
                            startValues.view.setScaleX(s);
                            startValues.view.setScaleY(s);
                            if (animator != null) {
                                animatorSet.playTogether(animator);
                            }
                        }
                        animatorSet.playTogether(ObjectAnimator.ofFloat(startValues.view, SCALE_X, 1f));
                        animatorSet.playTogether(ObjectAnimator.ofFloat(startValues.view, SCALE_Y, 1f));
                        animatorSet.addListener(new AnimatorListenerAdapter() {

                            @Override
                            public void onAnimationStart(Animator animation) {
                                super.onAnimationStart(animation);
                                startValues.view.setLayerType(LAYER_TYPE_HARDWARE, null);
                            }

                            @Override
                            public void onAnimationEnd(Animator animation) {
                                super.onAnimationEnd(animation);
                                startValues.view.setLayerType(LAYER_TYPE_NONE, null);
                            }
                        });
                        return animatorSet;
                    } else {
                        return super.createAnimator(sceneRoot, startValues, endValues);
                    }
                }
            });
            centerScale = false;
            transitionSet.setDuration(220);
            transitionSet.setInterpolator(CubicBezierInterpolator.DEFAULT);
            TransitionManager.beginDelayedTransition(this, transitionSet);
        }
    }

    private int getThemedColor(int key) {
        return Theme.getColor(key, resourcesProvider);
    }

    public void setDrawBlurBackground(SizeNotifierFrameLayout contentView) {
        blurredBackground = true;
        this.contentView = contentView;
        contentView.blurBehindViews.add(this);
        setBackground(null);
    }

    private boolean doNotDrawChild;

    public void setSkipDrawChild(boolean skip) {
        if (doNotDrawChild != skip) {
            doNotDrawChild = skip;
            invalidate();
        }
    }

    private float searchFactor;

    public void setSearchFactor(float factor) {
        if (searchFactor != factor) {
            searchFactor = factor;
            invalidate();
        }
    }

    private static final float PILL_WIDTH_SPRING_STIFFNESS = LiquidGlassPreset.IOS_EXACT.stiffness;
    private static final float PILL_WIDTH_SPRING_DAMPING = LiquidGlassPreset.IOS_EXACT.damping;
    private static final float PILL_JELLY_SPRING_STIFFNESS = GlassMorphMath.stiffness(GlassMorphMath.RECOIL_RESPONSE);
    private static final float PILL_JELLY_SPRING_DAMPING = GlassMorphMath.dampingRatio(GlassMorphMath.RECOIL_BOUNCE);
    private final FloatValueHolder avatarWidthSpringHolder = new FloatValueHolder(0f);
    private SpringAnimation avatarWidthSpring;
    private boolean avatarWidthSpringInitialized;
    private float lastAvatarWidthTarget = -1f;

    private final FloatValueHolder compactPillWidthSpringHolder = new FloatValueHolder(0f);
    private SpringAnimation compactPillWidthSpring;
    private boolean compactPillWidthInitialized;
    private float lastCompactPillTarget = -1f;

    private final FloatValueHolder menuWidthSpringHolder = new FloatValueHolder(0f);
    private SpringAnimation menuWidthSpring;
    private boolean menuWidthSpringInitialized;
    private float lastMenuWidthTarget = -1f;

    private final FloatValueHolder titlePillJellyHolder = new FloatValueHolder(0f);
    private SpringAnimation titlePillJellySpring;

    private final FloatValueHolder menuPillJellyHolder = new FloatValueHolder(0f);
    private SpringAnimation menuPillJellySpring;

    private boolean canPlayJellySpring() {
        if (LiquidGlassTuning.isActive() && !LiquidGlassTuning.motionEnabled()) {
            return false;
        }
        return android.os.Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled();
    }

    private final FloatValueHolder titleCenterSpringHolder = new FloatValueHolder(0f);
    private SpringAnimation titleCenterSpring;
    private int titleCenterLaid;
    private int titleCenterWidth;
    private int lastTitleCenterTarget;

    /** The compact title slides to its new center on the same spring the menu pill widens on. */
    private int springTitleCenterX(int target) {
        if (titleCenterSpring == null) {
            titleCenterSpring = new SpringAnimation(titleCenterSpringHolder, target);
            titleCenterSpring.setSpring(new SpringForce(target)
                    .setStiffness(PILL_WIDTH_SPRING_STIFFNESS)
                    .setDampingRatio(PILL_WIDTH_SPRING_DAMPING));
            titleCenterSpring.addUpdateListener((animation, value, velocity) -> {
                final int dx = Math.round(value) - titleCenterLaid;
                titleCenterLaid += dx;
                for (SimpleTextView title : titleTextView) {
                    if (title != null) {
                        title.offsetLeftAndRight(dx);
                    }
                }
                if (subtitleTextView != null) {
                    subtitleTextView.offsetLeftAndRight(dx);
                }
                invalidate();
            });
        }
        if (titleCenterWidth != getMeasuredWidth() || !isAttachedToWindow() || !canPlayJellySpring()) {
            titleCenterWidth = getMeasuredWidth();
            lastTitleCenterTarget = target;
            titleCenterSpring.cancel();
            titleCenterSpringHolder.setValue(target);
        } else if (lastTitleCenterTarget != target) {
            lastTitleCenterTarget = target;
            titleCenterSpring.animateToFinalPosition(target);
        }
        titleCenterLaid = Math.round(titleCenterSpringHolder.getValue());
        return titleCenterLaid;
    }

    private float getTitlePillJellyValue() {
        return titlePillJellyHolder.getValue();
    }

    private void kickTitlePillJelly(float direction) {
        if (isHeaderGlassMorphActive() || !canPlayJellySpring() || !isAttachedToWindow()) {
            return;
        }
        if (titlePillJellySpring == null) {
            titlePillJellySpring = new SpringAnimation(titlePillJellyHolder, 0f);
            titlePillJellySpring.setMinimumVisibleChange(SpringAnimation.MIN_VISIBLE_CHANGE_SCALE);
            titlePillJellySpring.setSpring(new SpringForce(0f)
                    .setStiffness(PILL_JELLY_SPRING_STIFFNESS)
                    .setDampingRatio(PILL_JELLY_SPRING_DAMPING));
            titlePillJellySpring.addUpdateListener((animation, value, velocity) -> invalidate());
        }
        titlePillJellySpring.cancel();
        titlePillJellySpring.setStartVelocity(direction * 6.2f);
        titlePillJellySpring.animateToFinalPosition(0f);
    }

    private void kickMenuPillJelly() {
        if (isHeaderGlassMorphActive() || !canPlayJellySpring() || !isAttachedToWindow() || glassDrawableMenu == null) {
            return;
        }
        if (menuPillJellySpring == null) {
            menuPillJellySpring = new SpringAnimation(menuPillJellyHolder, 0f);
            menuPillJellySpring.setMinimumVisibleChange(SpringAnimation.MIN_VISIBLE_CHANGE_SCALE);
            menuPillJellySpring.setSpring(new SpringForce(0f)
                    .setStiffness(PILL_JELLY_SPRING_STIFFNESS)
                    .setDampingRatio(PILL_JELLY_SPRING_DAMPING));
            menuPillJellySpring.addUpdateListener((animation, value, velocity) -> invalidate());
        }
        menuPillJellySpring.cancel();
        menuPillJellySpring.setStartVelocity(6.8f);
        menuPillJellySpring.animateToFinalPosition(0f);
    }

    private float getAvatarContainerWidthFactor() {
        return avatarWidthSpringInitialized ? Math.max(0f, avatarWidthSpringHolder.getValue()) : animatorAvatarContainerWidth.getFactor();
    }

    private float getMenuItemsWidthFactor() {
        return menuWidthSpringInitialized ? Math.max(0f, menuWidthSpringHolder.getValue()) : animatorMenuItemsWidth.getFactor();
    }

    public void checkAvatarContainerWidth(boolean animated) {
        if (chatAvatarContainer == null) {
            return;
        }

        final boolean hasAvatar = chatAvatarContainer.hasVisibleAvatar() && !chatAvatarContainer.isAvatarCentered();
        int visualWidth = chatAvatarContainer.getVisualWidth();

        final int width = Math.min(getMeasuredWidth() - dp(6 + 46 + 6 + 6 + 46 + 6), visualWidth);
        if (avatarWidthSpring == null) {
            avatarWidthSpring = new SpringAnimation(avatarWidthSpringHolder, width);
            avatarWidthSpring.setSpring(new SpringForce(width)
                    .setStiffness(PILL_WIDTH_SPRING_STIFFNESS)
                    .setDampingRatio(PILL_WIDTH_SPRING_DAMPING));
            avatarWidthSpring.addUpdateListener((animation, value, velocity) -> invalidate());
        }
        final boolean canAnimate = animated && avatarWidthSpringInitialized && canPlayJellySpring() && getMeasuredWidth() > 0;
        if (canAnimate) {
            if (lastAvatarWidthTarget != width) {
                final float prevTarget = lastAvatarWidthTarget;
                lastAvatarWidthTarget = width;
                avatarWidthSpring.animateToFinalPosition(width);
                if (prevTarget >= 0f && Math.abs(width - prevTarget) > dp(2)) {
                    kickTitlePillJelly(width > prevTarget ? 1f : -1f);
                }
            }
            animatorAvatarContainerWidth.animateTo(width);
        } else {
            avatarWidthSpring.cancel();
            avatarWidthSpringHolder.setValue(width);
            lastAvatarWidthTarget = width;
            avatarWidthSpringInitialized = true;
            animatorAvatarContainerWidth.forceFactor(width);
        }
        animatorAvatarContainerHasAvatar.setValue(hasAvatar, animated);
    }

    private final FactorAnimator animatorAvatarContainerWidth = new FactorAnimator(0, this, CubicBezierInterpolator.EASE_OUT_QUINT, 380);
    private final BoolAnimator animatorAvatarContainerHasAvatar = new BoolAnimator(0, this, CubicBezierInterpolator.EASE_OUT_QUINT, 380);

    private final FactorAnimator animatorMenuItemsWidth = new FactorAnimator(0, this, CubicBezierInterpolator.EASE_OUT_QUINT, 320);
    private final BoolAnimator animatorHasMenuItems = new BoolAnimator(0, this, CubicBezierInterpolator.EASE_OUT_QUINT, 320);
    private final BoolAnimator animatorBackGlassPressed = new BoolAnimator(10, this, CubicBezierInterpolator.EASE_OUT_QUINT, 220, false);
    private final BoolAnimator animatorMenuGlassPressed = new BoolAnimator(11, this, CubicBezierInterpolator.EASE_OUT_QUINT, 220, false);
    private final BoolAnimator animatorTitleGlassPressed = new BoolAnimator(12, this, CubicBezierInterpolator.EASE_OUT_QUINT, 220, false);
    private boolean backGlassPendingRelease;
    private boolean menuGlassPendingRelease;
    private boolean titleGlassPendingRelease;

    private final Rect glassBackRestRect = new Rect();
    private final Rect glassMenuRestRect = new Rect();
    private final Rect glassMenuLastRect = new Rect(); // the pill at rest, kept while a menu has it
    private final Rect glassTitleRestRect = new Rect();

    @Override
    public void onFactorChanged(int id, float factor, float fraction, FactorAnimator callee) {
        if (id == 10 && backGlassPendingRelease && factor >= 0.96f) {
            backGlassPendingRelease = false;
            animatorBackGlassPressed.setValue(false, true);
        } else if (id == 11 && menuGlassPendingRelease && factor >= 0.96f) {
            menuGlassPendingRelease = false;
            animatorMenuGlassPressed.setValue(false, true);
        } else if (id == 12 && titleGlassPendingRelease && factor >= 0.96f) {
            titleGlassPendingRelease = false;
            animatorTitleGlassPressed.setValue(false, true);
        }
        invalidate();
    }

    private int getCompactSafeLeft(boolean requireVisibleAlpha) {
        final int p = dp(6);
        final int s = dp(46);
        final boolean hasBack = backButtonImageView != null && backButtonImageView.getVisibility() == View.VISIBLE
                && (!requireVisibleAlpha || backButtonImageView.getAlpha() > 0.05f);
        return hasBack ? (s + p * 2 - dp(6)) : p;
    }

    private int getCompactSafeRightForMenuWidth(int totalWidth, int menuPillWidth, int rightMargin) {
        final int p = dp(6);
        final int s = dp(46);
        if (menuPillWidth > 0) {
            return totalWidth - Math.max(s, menuPillWidth) - p;
        }
        return totalWidth - p - rightMargin;
    }

    private void drawCompactTitleGlassPill(Canvas canvas, int t, int b, int p, int s,
                                           boolean hasBackButton, float backAlphaFactor,
                                           boolean hasMenuPill, int menuLeft, float normalPillFade) {
        final SimpleTextView tv = (titleTextView[0] != null && titleTextView[0].getVisibility() == View.VISIBLE)
                ? titleTextView[0]
                : (titleTextView[1] != null && titleTextView[1].getVisibility() == View.VISIBLE ? titleTextView[1] : null);
        if (tv == null) {
            return;
        }
        final View container = (useContainerForTitles && titlesContainer != null && tv.getParent() == titlesContainer)
                ? titlesContainer
                : null;
        if (container != null && container.getVisibility() != View.VISIBLE) {
            return;
        }
        final float titleAlpha = tv.getAlpha() * (container != null ? container.getAlpha() : 1f);
        final float fade = isHeaderGlassMorphActive() ? 1f : normalPillFade;
        final int alphaInt = Math.round(255 * Math.max(0f, Math.min(1f, titleAlpha * fade)));
        if (alphaInt <= 0) {
            return;
        }

        int contentWidth = tv.getFullContentWidth();
        if (subtitleTextView != null && subtitleTextView.getVisibility() == View.VISIBLE && subtitleTextView.getAlpha() > 0.05f) {
            contentWidth = Math.max(contentWidth, subtitleTextView.getFullContentWidth());
        }

        final int safeLeft = getCompactSafeLeft(true);
        int safeRight = hasMenuPill ? (menuLeft + dp(6)) : (getWidth() - p - titleRightMargin);
        for (int i = 0, n = getChildCount(); i < n; i++) {
            final View child = getChildAt(i);
            if (child != null && child.getVisibility() == VISIBLE && child.getAlpha() > 0.05f
                    && child.isClickable()
                    && child != backButtonImageView && child != menu && child != actionMode
                    && child != avatarSearchImageView && child != titlesContainer
                    && child != titleTextView[0] && child != titleTextView[1]
                    && child != subtitleTextView && child != additionalSubtitleTextView
                    && child.getLeft() > getWidth() / 2) {
                safeRight = Math.min(safeRight, Math.round(child.getLeft() + child.getTranslationX()) - dp(4));
            }
        }
        if (safeRight <= safeLeft + p * 2) {
            return;
        }

        final int minPillWidth = s + p * 2;
        final int maxAllowedWidth = Math.max(minPillWidth, safeRight - safeLeft);
        final boolean centered = isCentered()
                || centerTitleAndGlass
                || (tv.getGravity() & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.CENTER_HORIZONTAL;
        final float hostOffsetX = container != null ? (container.getLeft() + container.getTranslationX()) : 0f;
        final float tx = hostOffsetX + tv.getLeft() + tv.getTranslationX();
        final int hPad = dp(14);

        int rawTargetWidth;
        if (centered) {
            rawTargetWidth = Math.min(maxAllowedWidth, Math.max(minPillWidth, contentWidth + p * 2 + hPad * 2));
        } else if (LocaleController.isRTL) {
            final int desiredWidth = Math.max(minPillWidth, contentWidth + p * 2 + hPad * 2);
            rawTargetWidth = Math.min(maxAllowedWidth, desiredWidth);
        } else {
            int textLeftX = Math.round(tx);
            for (int i = 0, n = getChildCount(); i < n; i++) {
                final View child = getChildAt(i);
                if (child != null && child.getVisibility() == VISIBLE && child.getAlpha() > 0.05f
                        && child != backButtonImageView && child != menu && child != actionMode
                        && child != avatarSearchImageView && child != titlesContainer
                        && child != titleTextView[0] && child != titleTextView[1]
                        && child != subtitleTextView && child != additionalSubtitleTextView
                        && child.getLeft() >= safeLeft && child.getLeft() < textLeftX) {
                    textLeftX = Math.min(textLeftX, Math.round(child.getLeft() + child.getTranslationX()) - dp(2));
                }
            }
            final int desiredLeft = Math.max(safeLeft, textLeftX - p - hPad);
            final int desiredRight = Math.min(safeRight, Math.max(desiredLeft + minPillWidth, Math.round(tx) + contentWidth + p + hPad));
            rawTargetWidth = Math.min(maxAllowedWidth, desiredRight - desiredLeft);
        }

        if (compactPillWidthSpring == null) {
            compactPillWidthSpring = new SpringAnimation(compactPillWidthSpringHolder, rawTargetWidth);
            compactPillWidthSpring.setSpring(new SpringForce(rawTargetWidth)
                    .setStiffness(PILL_WIDTH_SPRING_STIFFNESS)
                    .setDampingRatio(PILL_WIDTH_SPRING_DAMPING));
            compactPillWidthSpring.addUpdateListener((animation, value, velocity) -> invalidate());
        }
        if (!compactPillWidthInitialized || !isAttachedToWindow() || !canPlayJellySpring() || tv.getScaleX() < 0.85f) {
            compactPillWidthSpring.cancel();
            compactPillWidthSpringHolder.setValue(rawTargetWidth);
            lastCompactPillTarget = rawTargetWidth;
            compactPillWidthInitialized = true;
        } else if (Math.abs(rawTargetWidth - lastCompactPillTarget) > dp(1)) {
            final float prevTarget = lastCompactPillTarget;
            lastCompactPillTarget = rawTargetWidth;
            compactPillWidthSpring.animateToFinalPosition(rawTargetWidth);
            if (prevTarget > 0f && Math.abs(rawTargetWidth - prevTarget) > dp(2)) {
                kickTitlePillJelly(rawTargetWidth > prevTarget ? 1f : -1f);
            }
        }
        final int animatedPillWidth = Math.max(minPillWidth, Math.min(maxAllowedWidth, Math.round(compactPillWidthSpringHolder.getValue())));

        int pillLeft;
        int pillRight;
        if (centered) {
            final float textCenterX = tx + tv.getWidth() / 2f;
            pillLeft = Math.round(textCenterX - animatedPillWidth / 2f);
            if (pillLeft + animatedPillWidth > safeRight) {
                pillLeft = safeRight - animatedPillWidth;
            }
            if (pillLeft < safeLeft) {
                pillLeft = safeLeft;
            }
            pillRight = Math.min(safeRight, pillLeft + animatedPillWidth);
        } else if (LocaleController.isRTL) {
            final int textRightX = Math.round(hostOffsetX + tv.getRight() + tv.getTranslationX());
            pillRight = Math.min(safeRight, textRightX + p + hPad);
            pillLeft = Math.max(safeLeft, pillRight - animatedPillWidth);
        } else {
            int textLeftX = Math.round(tx);
            for (int i = 0, n = getChildCount(); i < n; i++) {
                final View child = getChildAt(i);
                if (child != null && child.getVisibility() == VISIBLE && child.getAlpha() > 0.05f
                        && child != backButtonImageView && child != menu && child != actionMode
                        && child != avatarSearchImageView && child != titlesContainer
                        && child != titleTextView[0] && child != titleTextView[1]
                        && child != subtitleTextView && child != additionalSubtitleTextView
                        && child.getLeft() >= safeLeft && child.getLeft() < textLeftX) {
                    textLeftX = Math.min(textLeftX, Math.round(child.getLeft() + child.getTranslationX()) - dp(2));
                }
            }
            pillLeft = Math.max(safeLeft, textLeftX - p - hPad);
            pillRight = Math.min(safeRight, pillLeft + animatedPillWidth);
        }

        glassTitleRestRect.set(pillLeft, t, pillRight, b);
        final float revealScaleX = Math.max(0.25f, tv.getScaleX());
        final float revealScaleY = Math.max(0.40f, tv.getScaleY());
        final int drawLeft;
        final int drawTop;
        final int drawRight;
        final int drawBottom;
        if (Math.abs(revealScaleX - 1f) > 0.002f || Math.abs(revealScaleY - 1f) > 0.002f) {
            final float cx = (pillLeft + pillRight) * 0.5f;
            final float cy = (t + b) * 0.5f;
            final float hw = (pillRight - pillLeft) * 0.5f * revealScaleX;
            final float hh = (b - t) * 0.5f * revealScaleY;
            drawLeft = Math.round(cx - hw);
            drawTop = Math.round(cy - hh);
            drawRight = Math.round(cx + hw);
            drawBottom = Math.round(cy + hh);
        } else {
            drawLeft = pillLeft;
            drawTop = t;
            drawRight = pillRight;
            drawBottom = b;
        }
        final float titlePress = (headerGlassLens && LiquidGlassTuning.motionEnabled())
                ? (isHeaderGlassMorphActive()
                        ? headerMorph.getNormalPressLevel(app.exteraless.appearance.morph.HeaderGlassMorphLogic.SLOT_TITLE)
                        : animatorTitleGlassPressed.getFloatValue())
                : 0f;
        final float titleJelly = getTitlePillJellyValue();
        final int swell = Math.round(dp(2.2f) * titlePress);
        final int jellyX = Math.round(dp(3.0f) * titleJelly);
        final int jellyY = Math.round(-dp(1.4f) * titleJelly);
        syncPillOutlineClip(glassDrawable);
        glassDrawable.setAlpha(alphaInt);
        glassDrawable.setBounds(drawLeft - swell - jellyX, drawTop - swell - jellyY, drawRight + swell + jellyX, drawBottom + swell + jellyY);
        if (headerGlassLens) {
            glassDrawable.setElasticPressProgress(titlePress * 0.85f);
        }
        if (!doNotDrawCenterGlass && !isMaterial3OpaqueBar()) {
            glassDrawable.draw(canvas);
        } else {
            glassTitleRestRect.setEmpty();
        }
    }

    boolean isMaterial3OpaqueBar() {
        return glassMode && !glassOnlyBack
                && app.exteraless.appearance.M3SurfaceHelper.isMaterial3OpaqueChrome();
    }

    private int forcedMenuWidth;
    private int forcedMenuMinWidth;
    private boolean hasForcedMenuWidth;
    private boolean hasForcedMenuMinWidth;

    public void setForcedMenuWidth(int width) {
        hasForcedMenuWidth = true;
        if (forcedMenuWidth != width) {
            forcedMenuWidth = width;
            invalidate();
        }
    }

    public void setForcedMenuMinWidth(int width) {
        hasForcedMenuMinWidth = true;
        if (forcedMenuMinWidth != width) {
            forcedMenuMinWidth = width;
            invalidate();
        }
    }

    private boolean isAnimationsAllowed;

    /**
     * Пилюля меню отдана полю поиска: стеклянная шапка без аватара (настройки ExFullGram и
     * другие экраны BaseFragmentSimpleGlass). В чатах пилюля принадлежит аватару и заголовку,
     * поэтому поиск её не трогает.
     */
    boolean isSearchPillHost() {
        return glassMode && chatAvatarContainer == null && compactGlassTitlePill;
    }

    private boolean isSearchPill() {
        return glassMode && isSearchFieldVisible && chatAvatarContainer == null
                && compactGlassTitlePill && glassDrawableMenu != null;
    }

    /**
     * Поле поиска лежит в меню — в том числе кадры, пока пилюля дорастает пружиной или
     * сжимается назад. По этой ширине видно, что меню сейчас рисует именно поле.
     */
    private boolean hasSearchItemInMenu() {
        return glassMode && chatAvatarContainer == null && menu != null
                && menu.getSearchItemWidth() > 0;
    }

    private boolean searchHugsBack;

    /** The search pill of a glass header grows to just after the back button instead of leaving an empty stretch of the former title. */
    public void setSearchHugsBack(boolean hugs) {
        searchHugsBack = hugs;
    }

    /** Where the menu starts while the search field is open. */
    private int searchMenuStart() {
        final int normal = dp(menuOccupyBack ? 0 : AndroidUtilities.isTablet() ? 74 : 66);
        if (!searchHugsBack || !glassMode || menuOccupyBack || menu == null) {
            return normal;
        }
        final int[] margins = menu.getSearchItemMargins();
        if (margins == null) {
            return normal;
        }
        // the pill is the field plus 6dp on each side and ends 6dp after the back circle (which ends at 52dp)
        return Math.min(normal, Math.max(dp(54) - margins[0], dp(70) - margins[0] - margins[1]));
    }

    public void checkMenuItemsWidth() {
        int defaultMenuWidth = Math.max(0, (!isSearchFieldVisible && menu != null) ? (int) menu.getItemsWidth() - dp(1) - dp(1) : 0);
        if (!isSearchFieldVisible && (chatAvatarContainer == null || chatAvatarContainer.isAvatarCentered() && chatAvatarContainer.hasVisibleAvatar()) && menu != null && menu.isCenteredTitle()) {
            defaultMenuWidth = Math.max(defaultMenuWidth, dp(46));
        }
        final int actionMenuWidth = Math.max(0, actionMode != null ? actionMode.getItemsWidth() - dp(1) - dp(1) : 0);
        final int searchMenuWidth = dp(46);
        // С открытым поиском меню-иконки скрыты, поэтому getItemsWidth() = 0 и стеклянная
        // пилюля схлопывалась в ничто — поле поиска висело без фона. Пилюля должна обнимать
        // сам контейнер поиска, а до его первого layout — оставаться на текущей ширине,
        // чтобы раскрытие шло пружиной, а не скачком.
        // Только для экранов без аватара в шапке: в чатах поиск раскрывается поверх своего
        // заголовка, и там пилюлю трогать нельзя — иначе она наезжает на аватар.
        final int searchFieldWidth = isSearchFieldVisible && menu != null && chatAvatarContainer == null
                ? menu.getSearchItemWidth() : 0;
        // Первый кадр после тапа: контейнер поиска ещё не измерен и getSearchItemWidth() == 0.
        // Целью пружины в этот момент должна остаться текущая ширина пилюли (иконок поиска и
        // соседей) — иначе пилюля сначала сжимается до одной иконки, а на следующем layout
        // прыгает в ширину поля: раскрытие выглядит как рывок, а не как желе.
        final int searchPillWidth = searchFieldWidth > 0
                ? Math.max(searchFieldWidth, searchMenuWidth)
                : Math.max(Math.round(getMenuItemsWidthFactor()), searchMenuWidth);
        final int width = actionModeVisible
                ? (isHeaderGlassMorphActive() ? defaultMenuWidth : actionMenuWidth)
                : (isSearchFieldVisible
                        ? (chatAvatarContainer == null ? searchPillWidth : 0)
                        : defaultMenuWidth);

        animatorHasMenuItems.setValue(width > 0, isAnimationsAllowed);
        if (menuWidthSpring == null) {
            menuWidthSpring = new SpringAnimation(menuWidthSpringHolder, width);
            menuWidthSpring.setSpring(new SpringForce(width)
                    .setStiffness(PILL_WIDTH_SPRING_STIFFNESS)
                    .setDampingRatio(PILL_WIDTH_SPRING_DAMPING));
            menuWidthSpring.addUpdateListener((animation, value, velocity) -> invalidate());
        }
        if (isAnimationsAllowed && menuWidthSpringInitialized && canPlayJellySpring()) {
            if (lastMenuWidthTarget != width) {
                final float prevTarget = lastMenuWidthTarget;
                lastMenuWidthTarget = width;
                menuWidthSpring.animateToFinalPosition(width);
                if (headerMorph != null && prevTarget > 0f && width > 0) {
                    headerMorph.kickMenuWidthRecoil(prevTarget, width);
                }
            }
        } else {
            menuWidthSpring.cancel();
            menuWidthSpringHolder.setValue(width);
            lastMenuWidthTarget = width;
            menuWidthSpringInitialized = true;
        }
        if (animatorMenuItemsWidth.getToFactor() != width) {
            if (isAnimationsAllowed) {
                animatorMenuItemsWidth.animateTo(width);
            } else {
                animatorMenuItemsWidth.forceFactor(width);
            }
        }
    }

    public boolean doNotDrawGlassMenu;
    private boolean drawGlassTitle = true;

    public void setDrawGlassTitle(boolean draw) {
        if (drawGlassTitle != draw) {
            drawGlassTitle = draw;
            invalidate();
        }
    }

    private final app.exteraless.appearance.M3BarLift m3BarLift = new app.exteraless.appearance.M3BarLift(this);
    private boolean m3BarPaintedByScreen;

    /** The page under the bar: a Material 3 bar has a fill only while it is scrolled. */
    public void setPageUnderBar(View page) {
        m3BarLift.follow(page);
    }

    /** The screen paints the Material 3 bar itself, together with what stands below it. */
    public void setM3BarPaintedByScreen(boolean value) {
        m3BarPaintedByScreen = value;
    }

    private Path sectionsPath;

    @Override
    public void draw(@NonNull Canvas canvas) {


        super.draw(canvas);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        final boolean m3OpaqueBar = isMaterial3OpaqueBar();
        final boolean morphActionMode = headerMorph != null && headerMorph.isActionModeMorphActive();
        final float actionModeAlpha = morphActionMode
                ? getActionModeFactor()
                : ((actionMode != null && actionMode.getVisibility() == View.VISIBLE) ? actionMode.getAlpha() : 0f);
        if (m3OpaqueBar) {
            final float lift = m3BarPaintedByScreen ? 0f : m3BarLift.get();
            final int barBottom = (drawGlassTitle || actionModeAlpha > 0f || m3BarLift.isFollowing())
                    ? Math.max(0, getHeight() - extraHeight)
                    : (occupyStatusBar ? AndroidUtilities.statusBarHeight : 0);
            if (barBottom > 0) {
                int barColor = Theme.multAlpha(app.exteraless.appearance.M3SurfaceHelper.getTopBarColor(resourcesProvider, true), lift);
                if (actionModeAlpha > 0f) {
                    int amColor = app.exteraless.appearance.M3SurfaceHelper.getActionModeBarColor(resourcesProvider);
                    barColor = ColorUtils.blendARGB(barColor, amColor, actionModeAlpha);
                }
                canvas.drawRect(0, 0, getWidth(), barBottom, Theme.fillingPaint(barColor));
            }
        }
        if (drawSectionsBackground && !m3OpaqueBar) {
            final int color = Theme.multAlpha(getThemedColor(Theme.key_windowBackgroundGray), customHeaderAlpha / 255f);

            final int t = getHeight() - extraHeight;
            final int s = dp(12) + dp(16);

            if (sectionsPath == null) {
                sectionsPath = new Path();
                sectionsPath.addRect(-s, -s, s, s, Path.Direction.CW);
                sectionsPath.addCircle(0, 0, dp(16), Path.Direction.CCW);
            }

            canvas.drawRect(0, 0, getWidth(), t, Theme.fillingPaint(color));
            canvas.save();
            canvas.translate(0, t);

            canvas.save();
            canvas.clipRect(0, 0, s, dp(16));
            canvas.translate(s, dp(16));
            canvas.drawPath(sectionsPath, Theme.fillingPaint(color));
            canvas.restore();

            canvas.save();
            canvas.clipRect(getWidth() - s, 0, getWidth(), dp(16));
            canvas.translate(getWidth() - s, dp(16));
            canvas.drawPath(sectionsPath, Theme.fillingPaint(color));
            canvas.restore();

            canvas.restore();
        }

        final int p = dp(6);
        final int s = dp(46);

        final float actionModeFactor = getActionModeFactor();
        final int menuWidthA = hasForcedMenuWidth ? forcedMenuWidth : Math.round(getMenuItemsWidthFactor());
        final int menuWidth = hasForcedMenuMinWidth ? Math.max((int) (forcedMenuMinWidth * (1f - searchFactor)), menuWidthA) : menuWidthA;

        final boolean hasBackButton = backButtonImageView != null && backButtonImageView.getVisibility() == View.VISIBLE;
        final float backAlphaFactor = hasBackButton
                ? (compactGlassTitlePill ? Math.max(0f, Math.min(1f, backButtonImageView.getAlpha())) : 1f)
                : 0f;

        final int t = getHeight() - extraHeight - (getCurrentActionBarHeight() + s) / 2 - p;
        final int b = t + s + p * 2;

        final boolean menuPillInOverlay = isMenuPillInOverlay();
        final boolean hasMenuBounds = glassDrawableMenu != null && menuWidth > 0 && !glassOnlyBack && !doNotDrawGlassMenu;
        final boolean hasMenuPill = hasMenuBounds && !menuPillInOverlay;
        int menuLeft = 0;
        int menuTop = t;
        int menuRight = getWidth();
        int menuBottom = b;
        int menuAlphaInt = 0;
        boolean menuHugsAvatar = false;
        boolean titleEndsAtMenu = false;
        if (hasMenuBounds) {
            menuLeft = getWidth() - Math.max(s, menuWidth) - p * 2;
            final ChatAvatarContainer avatarContainer = findGlassAvatarContainer();
            final View avatarView = getCenteredPillAvatarView();
            if (avatarView != null) {
                final float cx = avatarContainer.getLeft() + avatarContainer.getTranslationX()
                        + avatarView.getLeft() + avatarView.getWidth() / 2f;
                final float cy = avatarContainer.getTop() + avatarContainer.getTranslationY()
                        + avatarView.getTop() + avatarView.getHeight() / 2f;
                final int half = (s + p * 2) / 2;
                boolean menuHasVisibleItems = false;
                if (menu != null && menu.getVisibility() == VISIBLE && menu.getItemsWidth() > 0) {
                    for (int i = 0, n = menu.getChildCount(); i < n; i++) {
                        final View child = menu.getChildAt(i);
                        if (child != null && child.getVisibility() == VISIBLE && child.getAlpha() > 0.05f
                                && child.getWidth() > 0) {
                            menuHasVisibleItems = true;
                            break;
                        }
                    }
                }
                // While the search field is open the menu items are hidden by design: hugging the avatar then snapped
                // the pill to a bare circle and it vanished for a moment before the spring grew it again
                if (!menuHasVisibleItems && !isSearchFieldVisible && searchFactor == 0f) {
                    // Только круглая аватарка без пунктов меню: пилюля строго по размеру иконки,
                    // без лишнего хвоста справа.
                    menuHugsAvatar = true;
                    menuLeft = Math.round(cx) - half;
                    menuRight = Math.round(cx) + half;
                    menuTop = Math.round(cy) - half;
                    menuBottom = Math.round(cy) + half;
                } else {
                    menuLeft = Math.min(menuLeft, Math.round(cx) - half);
                }
                titleEndsAtMenu = !isSearchFieldVisible && searchFactor == 0f;
            }
            if (!menuPillInOverlay) {
                if (avatarContainer != null && avatarContainer.isAvatarCentered()) {
                    final float outer = glassAvatarRadius;
                    final float inner = menuRight - menuLeft <= menuBottom - menuTop ? glassAvatarRadius : dp(23);
                    if (outer != glassMenuAppliedOuterRadius || inner != glassMenuAppliedInnerRadius) {
                        glassMenuAppliedOuterRadius = outer;
                        glassMenuAppliedInnerRadius = inner;
                        glassDrawableMenu.setRadius(inner, outer, outer, inner);
                    }
                }
                if (hasForcedMenuWidth) {
                    menuAlphaInt = 255;
                } else {
                    float menuItemFade = 1f;
                    // С раскрытым полем поиска в меню остаётся один видимый ребёнок — контейнер
                    // поиска, и его alpha идёт 0→1 (ActionBarMenuItem#toggleSearch). Если умножать
                    // на неё альфу пилюли, та гаснет на весь морф: поле висит без стекла, а потом
                    // стекло выскакивает уже растянутым. Пока в меню лежит поле, его поверхностью
                    // служит сама пилюля, и альфой управляет только ширина-пружина.
                    if (compactGlassTitlePill && !hasSearchItemInMenu() && menu != null && menu.getVisibility() == VISIBLE) {
                        float maxChildAlpha = 0f;
                        boolean hasVisibleChild = false;
                        for (int i = 0, n = menu.getChildCount(); i < n; i++) {
                            final View child = menu.getChildAt(i);
                            if (child != null && child.getVisibility() == VISIBLE) {
                                hasVisibleChild = true;
                                if (child.getAlpha() > maxChildAlpha) {
                                    maxChildAlpha = child.getAlpha();
                                }
                            }
                        }
                        if (hasVisibleChild) {
                            menuItemFade = maxChildAlpha;
                        }
                    }
                    menuAlphaInt = Math.round(255 * animatorHasMenuItems.getFloatValue() * menuItemFade);
                }
            } else {
                // the menu draws the pill from this rect: it keeps following the buttons (the search one may come or go
                // as the list scrolls), otherwise it froze and the changes jumped in at once when the menu let go
                glassMenuLastRect.set(menuLeft, menuTop, menuRight, menuBottom);
            }
        }

        lastMenuHugsAvatar = menuHugsAvatar;
        final boolean motionEnabled = LiquidGlassTuning.motionEnabled();
        final float normalPillFade = getNormalHeaderFade();
        final boolean runActionModeMorph = glassMode && !m3OpaqueBar && actionMode != null
                && (actionModeAlpha > 0.01f || (morphActionMode && headerMorph.isActionModeTransitionRunning()));
        if (runActionModeMorph && morphActionMode) {
            prepareActionModeMorph(p, s, t, b);
        }
        glassTitleRestRect.setEmpty();
        if (glassDrawable != null && drawGlassMiddlePill && !glassOnlyBack && drawGlassTitle && normalPillFade > 0.01f) {
            if (compactGlassTitlePill) {
                drawCompactTitleGlassPill(canvas, t, b, p, s, hasBackButton, backAlphaFactor, hasMenuPill && menuAlphaInt > 12, menuLeft, normalPillFade);
            } else if (centerTitleAndGlass && titleTextView[0] != null && titleTextView[0].getVisibility() == View.VISIBLE) {
                int titleWidth = (int) Math.ceil(titleTextView[0].getTextWidth()) + p * 2 + dp(48);
                int titleLeft = (getWidth() - titleWidth) / 2 + Math.round(titleTextView[0].getTranslationX());
                glassTitleRestRect.set(titleLeft, t, titleLeft + titleWidth, b);
                final float revealScaleX = Math.max(0.25f, titleTextView[0].getScaleX());
                final float revealScaleY = Math.max(0.40f, titleTextView[0].getScaleY());
                final int drawLeft;
                final int drawTop;
                final int drawRight;
                final int drawBottom;
                if (Math.abs(revealScaleX - 1f) > 0.002f || Math.abs(revealScaleY - 1f) > 0.002f) {
                    final float cx = titleLeft + titleWidth * 0.5f;
                    final float cy = (t + b) * 0.5f;
                    final float hw = titleWidth * 0.5f * revealScaleX;
                    final float hh = (b - t) * 0.5f * revealScaleY;
                    drawLeft = Math.round(cx - hw);
                    drawTop = Math.round(cy - hh);
                    drawRight = Math.round(cx + hw);
                    drawBottom = Math.round(cy + hh);
                } else {
                    drawLeft = titleLeft;
                    drawTop = t;
                    drawRight = titleLeft + titleWidth;
                    drawBottom = b;
                }
                final float titlePress = (headerGlassLens && motionEnabled)
                        ? (isHeaderGlassMorphActive()
                                ? headerMorph.getNormalPressLevel(app.exteraless.appearance.morph.HeaderGlassMorphLogic.SLOT_TITLE)
                                : animatorTitleGlassPressed.getFloatValue())
                        : 0f;
                final float titleJelly = getTitlePillJellyValue();
                final int swell = Math.round(dp(2.2f) * titlePress);
                final int jellyX = Math.round(dp(3.0f) * titleJelly);
                final int jellyY = Math.round(-dp(1.4f) * titleJelly);
                syncPillOutlineClip(glassDrawable);
                glassDrawable.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, titleTextView[0].getAlpha() * (morphActionMode ? 1f : normalPillFade)))));
                glassDrawable.setBounds(drawLeft - swell - jellyX, drawTop - swell - jellyY, drawRight + swell + jellyX, drawBottom + swell + jellyY);
                if (headerGlassLens) {
                    glassDrawable.setElasticPressProgress(titlePress * 0.85f);
                }
                if (!doNotDrawCenterGlass && !m3OpaqueBar) {
                    glassDrawable.draw(canvas);
                } else {
                    glassTitleRestRect.setEmpty();
                }
            } else {
                final int menuWidthWithPadding = menuWidth + ((hasForcedMenuWidth || hasForcedMenuMinWidth) ? (menuWidth > 0 ? p : 0) : (int) (p * animatorHasMenuItems.getFloatValue()));
                final int rightOffset = lerp(menuWidthWithPadding, Math.max(menuWidthWithPadding, p + s), chatAvatarContainer == null ? 0f : 1f - animatorAvatarContainerHasAvatar.getFloatValue());

                final float titleJelly = getTitlePillJellyValue();
                final int jellyX = Math.round(dp(3.0f) * titleJelly);
                final int jellyY = Math.round(-dp(1.4f) * titleJelly);
                final int leftDefault = lerp(hasBackButton ? s + p : 0, s + p, chatAvatarContainer == null ? 0f : 1f - animatorAvatarContainerHasAvatar.getFloatValue());
                final int rightDefault = titleEndsAtMenu
                        ? Math.min(getWidth() - rightOffset, menuLeft + p)
                        : getWidth() - rightOffset;
                final int widthDefault = rightDefault - leftDefault;
                // the liquid selection header dissolves the title where it stands
                final float titleRoomFactor = morphActionMode ? searchFactor : Math.max(searchFactor, actionModeFactor);
                final int left, right;
                if (chatAvatarContainer != null && chatAvatarContainer.isAvatarCentered()) {
                    final int width = lerp(Math.min(widthDefault, Math.round(getAvatarContainerWidthFactor()) + p * 2), widthDefault, titleRoomFactor);
                    final float titleCenter = chatAvatarContainer.getTitleCenterX();
                    left = Math.max(leftDefault, Math.min(rightDefault - width, Math.round(chatAvatarContainer.getLeft() + titleCenter - width / 2f)));
                    right = left + width;
                    chatAvatarContainer.setTranslationX(0);
                    chatAvatarContainer.setPivotX(titleCenter);
                } else if (chatAvatarContainer != null) {
                    final int width = lerp(Math.min(widthDefault, Math.round(getAvatarContainerWidthFactor()) + p * 2 + Math.round(glassAvatarGap)), widthDefault, titleRoomFactor);
                    left = (rightDefault + leftDefault - width) / 2;
                    right = left + width;

                    final float translationX = left
                            - ((MarginLayoutParams)(chatAvatarContainer.getLayoutParams())).leftMargin
                            - chatAvatarContainer.getLeftPadding()
                            + p + Math.round(glassAvatarGap);
                    chatAvatarContainer.setTranslationX(translationX);
                    chatAvatarContainer.setPivotX((chatAvatarContainer.getMeasuredWidth()) / 2f - translationX );
                } else {
                    left = leftDefault;
                    right = rightDefault;
                }

                glassTitleRestRect.set(left, t, right, b);
                final float titlePress = (headerGlassLens && motionEnabled)
                        ? (isHeaderGlassMorphActive()
                                ? headerMorph.getNormalPressLevel(app.exteraless.appearance.morph.HeaderGlassMorphLogic.SLOT_TITLE)
                                : animatorTitleGlassPressed.getFloatValue())
                        : 0f;
                final int swell = Math.round(dp(2.2f) * titlePress);
                syncPillOutlineClip(glassDrawable);
                glassDrawable.setBounds(left - swell - jellyX, t - swell - jellyY, right + swell + jellyX, b + swell + jellyY);
                if (headerGlassLens) {
                    glassDrawable.setElasticPressProgress(titlePress * 0.85f);
                }
                // In a chat the search field lives in the menu pill and takes the title's room: what is left of the
                // title pill is a stub (the strip between the back pill and the search pill), so it fades out as the
                // search opens. A plain chat never calls setChatAvatarContainer() (only pinned/comments/welcome do), so
                // the container has to be looked up among the children, otherwise the pill was never hidden there.
                // searchFactor is the chat's own search animator (0..1 on open, back to 0 on close): fading by it
                // makes the title pill dissolve while the menu pill springs out of the icon, and the reverse on close.
                final ChatAvatarContainer pillAvatar = findGlassAvatarContainer();
                // the pill backs the avatar container: with nothing left to back (it is hidden while searching) it
                // would shrink to a bare ~30px stub, so it never draws then
                final boolean pillContentGone = pillAvatar != null
                        && (pillAvatar.getVisibility() != VISIBLE || pillAvatar.getAlpha() < 0.05f);
                final float searchHide = pillAvatar != null
                        ? (pillContentGone ? 1f : Math.min(1f, Math.max(0f, searchFactor))) : 0f;
                glassDrawable.setAlpha(Math.round(customHeaderAlpha * (1f - searchHide) * normalPillFade));
                if (!doNotDrawCenterGlass && !m3OpaqueBar && searchHide < 0.99f) {
                    glassDrawable.draw(canvas);
                } else {
                    glassTitleRestRect.setEmpty();
                }
            }
        }
        glassBackRestRect.setEmpty();
        if (glassDrawableBack != null && hasBackButton && normalPillFade > 0.01f) {
            final int backAlphaInt = Math.round((compactGlassTitlePill ? 255 * backAlphaFactor : 255) * normalPillFade);
            if (backAlphaInt > 0) {
                glassBackRestRect.set(0, t, s + p * 2, b);
                final boolean morphActive = isHeaderGlassMorphActive();
                final float backPress = (headerGlassLens && motionEnabled)
                        ? (morphActive
                                ? headerMorph.getNormalPressLevel(app.exteraless.appearance.morph.HeaderGlassMorphLogic.SLOT_BACK)
                                : animatorBackGlassPressed.getFloatValue())
                        : 0f;
                final float backRecoil = morphActive
                        ? headerMorph.getNormalRecoil(app.exteraless.appearance.morph.HeaderGlassMorphLogic.SLOT_BACK)
                        : 0f;
                final int swell = Math.round(dp(2.4f) * backPress + (s * 0.5f) * backRecoil);
                syncPillOutlineClip(glassDrawableBack);
                glassDrawableBack.setBounds(-swell, t - swell, s + p * 2 + swell, b + swell);
                if (headerGlassLens) {
                    glassDrawableBack.setElasticPressProgress(backPress * 0.85f);
                }
                glassDrawableBack.setAlpha(backAlphaInt);
                if (!m3OpaqueBar) {
                    if (!(morphActive && headerMorph.suppressesNormalBackDraw())) {
                        glassDrawableBack.draw(canvas);
                    }
                } else {
                    glassBackRestRect.setEmpty();
                }
            }
        }
        glassMenuRestRect.setEmpty();
        if (hasMenuPill && menuAlphaInt > 0 && normalPillFade > 0.01f) {
            glassMenuRestRect.set(menuLeft, menuTop, menuRight, menuBottom);
            glassMenuLastRect.set(menuLeft, menuTop, menuRight, menuBottom);
            final boolean morphActive = isHeaderGlassMorphActive();
            final float menuPress = (headerGlassLens && motionEnabled)
                    ? (morphActive
                            ? headerMorph.getNormalPressLevel(app.exteraless.appearance.morph.HeaderGlassMorphLogic.SLOT_MENU)
                            : animatorMenuGlassPressed.getFloatValue())
                    : 0f;
            final float menuRecoil = morphActive
                    ? headerMorph.getNormalRecoil(app.exteraless.appearance.morph.HeaderGlassMorphLogic.SLOT_MENU)
                    : 0f;
            final float menuJelly = (motionEnabled && !morphActive) ? menuPillJellyHolder.getValue() : 0f;
            final int swell = Math.round(dp(2.4f) * menuPress + (s * 0.5f) * menuRecoil);
            // Пилюля поля поиска в разы шире кнопки: абсолютные dp(2.8) на ней не читаются,
            // поэтому толчок считается в долях её собственного размера (как в SimpleActionBar).
            final int jellyX = isSearchPill()
                    ? Math.round((menuRight - menuLeft) * 0.045f * menuJelly)
                    : Math.round(dp(2.8f) * menuJelly);
            final int jellyY = isSearchPill()
                    ? Math.round(-(menuBottom - menuTop) * 0.055f * menuJelly)
                    : Math.round(-dp(1.8f) * menuJelly);
            syncPillOutlineClip(glassDrawableMenu);
            glassDrawableMenu.setBounds(menuLeft - swell - jellyX, menuTop - swell - jellyY, menuRight + swell + jellyX, menuBottom + swell + jellyY);
            if (headerGlassLens) {
                glassDrawableMenu.setElasticPressProgress(menuPress * 0.85f);
            }
            glassDrawableMenu.setAlpha(Math.round(menuAlphaInt * normalPillFade));
            if (!m3OpaqueBar) {
                if (!(morphActive && headerMorph.suppressesNormalMenuDraw())) {
                    glassDrawableMenu.draw(canvas);
                }
            } else {
                glassMenuRestRect.setEmpty();
            }
        }
        if (runActionModeMorph) {
            drawActionModeGlassPills(canvas, actionModeAlpha, p, s, t, b);
        } else {
            clearUnusedActionModePills(0);
            if (headerMorph != null) {
                headerMorph.clearActionModePressRects();
            }
        }

        if (blurredBackground && actionBarColor != Color.TRANSPARENT) {
            rectTmp.set(0, 0, getMeasuredWidth(), getMeasuredHeight());
            blurScrimPaint.setColor(actionBarColor);
            if (adaptiveBackground) {
                contentView.drawBlurRect(canvas, getY(), rectTmp, blurScrimPaint, true, 1.0f - adaptive_backgroundFactor());
            } else {
                contentView.drawBlurRect(canvas, getY(), rectTmp, blurScrimPaint, true);
            }
        }

        clipSearchFieldToMenuPill(hasMenuPill ? menuLeft + p : Integer.MIN_VALUE);

        isAnimationsAllowed = true;
        if (doNotDrawChild) {
            return;
        }

        super.dispatchDraw(canvas);
    }

    private View clippedSearchContainer;

    /**
     * The search field of a chat header is laid out at its full width at once while the glass pill under it
     * still springs out of the avatar: the text stood on bare background left of the pill. Clip the field to
     * the pill's left edge while it grows; {@code pillLeft == MIN_VALUE} lifts the clip.
     */
    private void clipSearchFieldToMenuPill(int pillLeft) {
        View container = null;
        if (menu != null && glassMode && chatAvatarContainer == null && pillLeft != Integer.MIN_VALUE && !isSearchPill()) {
            for (int i = 0, n = menu.getChildCount(); i < n && container == null; i++) {
                final View child = menu.getChildAt(i);
                if (child instanceof ActionBarMenuItem) {
                    final View candidate = ((ActionBarMenuItem) child).getSearchContainer();
                    if (candidate != null && candidate.getVisibility() == VISIBLE && candidate.getWidth() > 0) {
                        container = candidate;
                        final View item = child;
                        final float absLeft = menu.getLeft() + menu.getTranslationX() + item.getLeft() + item.getTranslationX()
                                + candidate.getLeft() + candidate.getTranslationX();
                        final int cut = Math.max(0, Math.round(pillLeft - absLeft));
                        candidate.setClipBounds(cut > 0 ? new android.graphics.Rect(cut, 0, candidate.getWidth(), candidate.getHeight()) : null);
                    }
                }
            }
        }
        if (clippedSearchContainer != null && clippedSearchContainer != container) {
            clippedSearchContainer.setClipBounds(null);
        }
        clippedSearchContainer = container;
    }

    private int customHeaderAlpha = 255;

    public void setGlassCenterAlpha(int alpha) {
        if (customHeaderAlpha != alpha) {
            customHeaderAlpha = alpha;
            invalidate();
        }

        if (glassDrawable != null && glassDrawable.getAlpha() != alpha) {
            glassDrawable.setAlpha(alpha);
            invalidate();
        }
    }

    public void setForceSkipTouches(boolean forceSkipTouches) {
        this.forceSkipTouches = forceSkipTouches;
    }

    public void setDrawBackButton(boolean b) {
        this.drawBackButton = b;
        if (backButtonImageView != null) {
            backButtonImageView.invalidate();
        }
    }

    // NekoX Changes

    private StaticLayout countLayout;

    public class UnreadImageView extends AppCompatImageView {
        public UnreadImageView(Context context) {
            super(context);
        }

        @Override
        public void setImageResource(int resId) {
            if (resId == 0) {
                setImageDrawable(null);
                return;
            }
            try {
                setImageDrawable(getContext().getResources().getDrawable(resId, getContext().getTheme()));
            } catch (Throwable t) {
                super.setImageResource(resId);
            }
        }

        private int unreadCount = 0;
        private int pluginUnreadBadgeDepth;

        public void beginPluginUnreadBadge() {
            pluginUnreadBadgeDepth++;
        }

        public void endPluginUnreadBadge() {
            pluginUnreadBadgeDepth = Math.max(0, pluginUnreadBadgeDepth - 1);
        }

        private RectF rect = new RectF();

        @Override
        public void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (countLayout == null || unreadCount == 0 || pluginUnreadBadgeDepth > 0)
                return;

            Paint paint = Theme.dialogs_countPaint;
            String unreadCountString = unreadCount > 99 ? "99+" : Integer.toString(unreadCount);
            int countWidth = Math.max(AndroidUtilities.dp(12), (int) Math.ceil(Theme.dialogs_countTextPaint.measureText(unreadCountString)));
            int countLeft = getMeasuredWidth() - countWidth - AndroidUtilities.dp(20);
            int countTop = 0;

            int x = countLeft - AndroidUtilities.dp(5.5f);
            rect.set(x, countTop, x + countWidth + AndroidUtilities.dp(11), countTop + AndroidUtilities.dp(23));
            canvas.drawRoundRect(rect, 11.5f * AndroidUtilities.density, 11.5f * AndroidUtilities.density, paint);
            canvas.save();
            canvas.translate(countLeft, countTop + AndroidUtilities.dp(4));
            countLayout.draw(canvas);
            canvas.restore();
        }

        public void setUnread(int count) {
            if (count != unreadCount) {
                unreadCount = count;
                String countString = count > 99 ? "99+" : Integer.toString(count);
                int countWidth = count == 0 ? 0 : Math.max(AndroidUtilities.dp(12), (int) Math.ceil(Theme.dialogs_countTextPaint.measureText(countString)));
                countLayout = new StaticLayout(countString, Theme.dialogs_countTextPaint, countWidth, Layout.Alignment.ALIGN_CENTER, 1.0f, 0.0f, false);
                invalidate();
            }
        }
    }

    public void unreadBadgeSetCount(int count) {
        if (backButtonImageView != null && NekoConfig.unreadBadgeOnBackButton.Bool()) {
            backButtonImageView.setUnread(count);
        }
    }

    public void setUseContainerForTitles() {
        this.useContainerForTitles = true;
        if (titlesContainer == null) {
            titlesContainer = new FrameLayout(getContext()) {
                @Override
                protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec));
                }

                @Override
                protected void onLayout(boolean changed, int left, int top, int right, int bottom) {

                }
            };
            addView(titlesContainer);
        }
    }

    public FrameLayout getTitlesContainer() {
        return titlesContainer;
    }

    private Runnable headerColors;
    private int headerColorsTitle;

    /** Colours of a glass header, applied again on a theme change unless the screen has set its own title colour since. */
    public void setHeaderColors(Runnable headerColors) {
        this.headerColors = headerColors;
        headerColorsTitle = titleColorToSet;
    }

    @Override
    public void updateColors() {
        if (headerColors != null && headerColorsTitle == titleColorToSet) {
            headerColors.run();
        }
        adaptive_updateColor();
        if (glassDrawable != null) {
            glassDrawable.updateColors();
        }
        if (glassDrawableMenu != null) {
            glassDrawableMenu.updateColors();
        }
        if (glassDrawableBack != null) {
            glassDrawableBack.updateColors();
        }
        if (glassDrawableActionLeft != null) {
            glassDrawableActionLeft.updateColors();
        }
        if (glassDrawableActionRight != null) {
            glassDrawableActionRight.updateColors();
        }
        for (int i = 0; i < actionModePills.size(); i++) {
            actionModePills.get(i).updateColors();
        }
        if (headerMorph != null) {
            headerMorph.updateColors();
        }
        if (additionalSubTitleOverlayContainer != null) {
            additionalSubTitleOverlayContainer.updateColors();
        }
    }

    private void syncPillOutlineClip(@Nullable BlurredBackgroundDrawable d) {
        if (d == null) {
            return;
        }
        final boolean engineOn = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
                && org.telegram.ui.Components.blur3.LiquidGlassEffect.engineActive();
        final boolean noClip = engineOn && d.isLiquidGlassEffectEnabled();
        d.setClipToOutline(!noClip);
    }

    private void clearUnusedActionModePills(int fromIndex) {
        for (int i = fromIndex; i < actionModePills.size(); i++) {
            final BlurredBackgroundDrawable pill = actionModePills.get(i);
            pill.setAlpha(0);
            pill.setBounds(0, 0, 0, 0);
        }
    }

    public boolean isHeaderGlassMorphActive() {
        return headerMorph != null && headerMorph.isActive();
    }

    /** Visibility of the normal header while the selection bar opens or closes, shared with the avatar of ChatActivity. */
    public float getNormalHeaderFade() {
        if (headerMorph != null && headerMorph.isActionModeMorphActive()) {
            return headerMorph.getNormalHeaderFade();
        }
        return 1f - getActionModeFactor();
    }

    void drawActionModeTransientIcons(@NonNull Canvas canvas, float menuOffsetX, float menuOffsetY) {
        if (headerMorph != null) {
            headerMorph.drawActionModeTransientIcons(canvas, menuOffsetX, menuOffsetY);
        }
    }

    public void settleGlassMorph() {
        if (pendingMenuJellyRunnable != null) {
            removeCallbacks(pendingMenuJellyRunnable);
            pendingMenuJellyRunnable = null;
        }
        if (headerMorph != null) {
            headerMorph.settle();
        }
    }

    float getActionModeChildDrawAlpha(@NonNull View child) {
        return headerMorph != null ? headerMorph.getActionModeChildDrawAlpha(child) : 1f;
    }

    float getActionModeChildDrawScale(@NonNull View child) {
        return headerMorph != null ? headerMorph.getActionModeChildDrawScale(child) : 1f;
    }

    float getActionModeChildTranslateX(@NonNull View child) {
        return headerMorph != null ? headerMorph.getActionModeChildTranslateX(child) : 0f;
    }

    float getActionModeChildPivotX(@NonNull View child, float menuOffsetX) {
        return headerMorph != null ? headerMorph.getActionModeChildPivotX(child, menuOffsetX) : (child.getX() + child.getWidth() * 0.5f);
    }

    float getActionModeChildPivotY(@NonNull View child) {
        return headerMorph != null ? headerMorph.getActionModeChildPivotY(child) : (child.getY() + child.getHeight() * 0.5f);
    }

    boolean getActionModeChildLayerBounds(@NonNull View child, float menuOffsetX, @NonNull float[] outLtrb) {
        return headerMorph != null && headerMorph.getActionModeChildLayerBounds(child, menuOffsetX, outLtrb);
    }

    void onMenuItemVisibilityChanged(@NonNull ActionBarMenu sourceMenu, @NonNull View item, int oldVis, int newVis) {
        if (sourceMenu == actionMode && headerMorph != null) {
            headerMorph.onActionModeItemVisibilityChanged(item, oldVis, newVis);
        }
    }

    void onActionModeLayout() {
        if (glassMode && !isMaterial3OpaqueBar() && actionMode != null && headerMorph != null && headerMorph.isActionModeMorphActive()) {
            final int p = dp(6);
            final int s = dp(46);
            final int t = getHeight() - extraHeight - (getCurrentActionBarHeight() + s) / 2 - p;
            final int b = t + s + p * 2;
            headerMorph.onActionModeLayout(actionMode.getX(), s, (t + b) * 0.5f);
        }
    }

    void onMenuCleared(@NonNull ActionBarMenu sourceMenu) {
        if (headerMorph != null) {
            headerMorph.onMenuCleared(sourceMenu == actionMode);
        }
    }

    private void settleAllGlassAnimationsOnDetach() {
        settleGlassMorph();
        backGlassPendingRelease = menuGlassPendingRelease = titleGlassPendingRelease = false;
        animatorBackGlassPressed.setValue(false, false);
        animatorMenuGlassPressed.setValue(false, false);
        animatorTitleGlassPressed.setValue(false, false);
        if (avatarWidthSpring != null) {
            avatarWidthSpring.cancel();
            if (lastAvatarWidthTarget >= 0f) {
                avatarWidthSpringHolder.setValue(lastAvatarWidthTarget);
            }
        }
        if (compactPillWidthSpring != null) {
            compactPillWidthSpring.cancel();
            if (lastCompactPillTarget >= 0f) {
                compactPillWidthSpringHolder.setValue(lastCompactPillTarget);
            }
        }
        if (menuWidthSpring != null) {
            menuWidthSpring.cancel();
            if (lastMenuWidthTarget >= 0f) {
                menuWidthSpringHolder.setValue(lastMenuWidthTarget);
            }
        }
        if (titleCenterSpring != null) {
            titleCenterSpring.cancel();
            titleCenterSpringHolder.setValue(lastTitleCenterTarget);
        }
        if (titlePillJellySpring != null) {
            titlePillJellySpring.cancel();
            titlePillJellyHolder.setValue(0f);
        }
        if (menuPillJellySpring != null) {
            menuPillJellySpring.cancel();
            menuPillJellyHolder.setValue(0f);
        }
        if (actionModeAnimation != null) {
            actionModeAnimation.cancel();
            actionModeAnimation = null;
            if (actionMode != null) {
                actionMode.setAlpha(actionModeVisible ? 1f : 0f);
                actionMode.setVisibility(actionModeVisible ? VISIBLE : INVISIBLE);
            }
            if (menu != null) {
                menu.setAlpha(actionModeVisible ? 0f : 1f);
                menu.setVisibility(actionModeVisible ? INVISIBLE : VISIBLE);
            }
        }
        if (searchVisibleAnimator != null) {
            searchVisibleAnimator.cancel();
            searchVisibleAnimator = null;
        }
        clearUnusedActionModePills(0);
    }

    private final app.exteraless.appearance.morph.HeaderGlassMorphController.Host headerMorphHost =
            new app.exteraless.appearance.morph.HeaderGlassMorphController.Host() {
                @NonNull @Override public ViewGroup getHostView() { return ActionBar.this; }
                @Nullable @Override public BlurredBackgroundDrawableViewFactory getGlassFactory() { return glassFactory; }
                @Nullable @Override public BlurredBackgroundColorProvider getGlassColorProvider() { return glassColorProvider; }
                @Override public boolean isGlassActive() { return glassMode && headerGlassLens && !isMaterial3OpaqueBar(); }
                @Override public boolean isMenuOverlayActive() { return openMenuOverlay != null; }
                @Override public boolean isActionModeShowing() { return actionModeVisible; }
                @Override public boolean isSearchFieldShowing() { return isSearchFieldVisible; }
                @Nullable @Override public ViewGroup getActionModeContainer() { return actionMode; }
                @Nullable @Override public ViewGroup getNormalMenuContainer() { return menu; }
                @Nullable @Override public View getBackButtonView() { return backButtonImageView; }
                @Nullable @Override public View getTitleView() { return titleTextView[0]; }
                @Nullable @Override public View getSubtitleView() { return subtitleTextView; }
                @Nullable @Override public BlurredBackgroundDrawable getRestingBackDrawable() { return glassDrawableBack; }
                @Nullable @Override public BlurredBackgroundDrawable getRestingMenuDrawable() { return glassDrawableMenu; }
                @NonNull @Override public Rect getBackRestRect() { return glassBackRestRect; }
                @NonNull @Override public Rect getTitleRestRect() { return glassTitleRestRect; }
                @NonNull @Override public Rect getMenuRestRect() { return glassMenuRestRect; }
                @Override public boolean isBackPillHittable() {
                    if (actionModeVisible) {
                        return backButtonImageView != null && backButtonImageView.getVisibility() == VISIBLE && !glassBackRestRect.isEmpty();
                    }
                    return glassDrawableBack != null && glassDrawableBack.getAlpha() > 12;
                }
                @Override public boolean isTitlePillHittable() {
                    return glassDrawable != null && glassDrawable.getAlpha() > 12
                            && drawGlassMiddlePill && !glassOnlyBack && drawGlassTitle && !doNotDrawCenterGlass;
                }
                @Override public boolean isMenuPillHittable() {
                    return glassDrawableMenu != null && glassDrawableMenu.getAlpha() > 12 && !isMenuPillInOverlay();
                }
                @Override public float getMenuPillRadius() {
                    return lastMenuHugsAvatar ? glassAvatarRadius : dp(23);
                }
                @Override public float getPillShadowAlpha() { return glassShadowAlpha; }
                @Override public boolean isDrawableLiquidGlassEnabled(@Nullable BlurredBackgroundDrawable d) {
                    return d != null && d.isLiquidGlassEffectEnabled();
                }
                @Override public void onActionModeMorphFactorChanged(float factor) {
                    if (doOnActionModeFactorChanged != null) {
                        doOnActionModeFactorChanged.run();
                    }
                    if (backgroundUpdateListener != null) {
                        backgroundUpdateListener.run();
                    }
                    invalidate();
                }
                @Override public void onActionModeMorphFinishedOpen() {
                    if (actionMode != null && actionModeVisible) {
                        actionMode.setVisibility(VISIBLE);
                        actionMode.setAlpha(1f);
                        actionMode.invalidate();
                    }
                }
                @Override public void onActionModeMorphFinishedClose() {
                    if (actionMode != null && !actionModeVisible) {
                        actionMode.setAlpha(0f);
                        actionMode.setVisibility(INVISIBLE);
                    }
                    if (actionModeExtraView != null && !actionModeVisible) {
                        actionModeExtraView.setVisibility(INVISIBLE);
                    }
                    if (doOnActionModeFactorChanged != null) {
                        doOnActionModeFactorChanged.run();
                    }
                    if (backgroundUpdateListener != null) {
                        backgroundUpdateListener.run();
                    }
                    invalidate();
                }
            };

    private final ArrayList<BlurredBackgroundDrawable> actionModePills = new ArrayList<>();

    private BlurredBackgroundDrawable actionModePill(int index) {
        while (actionModePills.size() <= index) {
            if (glassFactory == null) {
                return null;
            }
            // Selection mode: every button is its own liquid glass pill, the lens is always on here.
            final BlurredBackgroundDrawable amPill = glassFactory.create(this)
                    .setColorProvider(glassColorProvider)
                    .setRadius(dp(23))
                    .setPadding(dp(6))
                    .setHeaderGlassLens(true);
            amPill.setShadowAlpha(glassShadowAlpha);
            amPill.updateColors();
            actionModePills.add(amPill);
        }
        return actionModePills.get(index);
    }

    private void drawActionModePill(Canvas canvas, int index, int left, int right, int t, int b, int alpha, @Nullable View pressTarget) {
        final BlurredBackgroundDrawable pill = actionModePill(index);
        if (pill == null) {
            return;
        }
        if (alpha <= 0 || right <= left) {
            pill.setAlpha(0);
            pill.setBounds(0, 0, 0, 0);
            return;
        }
        final boolean morphActive = isHeaderGlassMorphActive();
        int swell = 0;
        float elastic = 0f;
        if (morphActive && pressTarget != null) {
            headerMorph.registerActionModePressRect(pressTarget, left, t, right, b);
            final float lvl = headerMorph.getActionModePressLevel(pressTarget);
            if (lvl > 0.001f) {
                swell = Math.round(dp(2.4f) * lvl);
                elastic = headerMorph.getActionModeElasticPress(pressTarget);
            }
        }
        syncPillOutlineClip(pill);
        pill.setBounds(left - swell, t - swell, right + swell, b + swell);
        pill.setElasticPressProgress(elastic);
        pill.setAlpha(alpha);
        pill.draw(canvas);
    }

    private final float[] tmpMorphRect = new float[4];

    private void prepareActionModeMorph(int p, int s, int t, int b) {
        if (headerMorph == null || !headerMorph.isActionModeMorphActive() || actionMode == null) {
            return;
        }
        final float offsetX = actionMode.getX();
        final int shapeHalfMax = s / 2;
        final boolean hasBack = backButtonImageView != null && backButtonImageView.getVisibility() == VISIBLE;
        final int backCx = hasBack
                ? Math.round(backButtonImageView.getX() + backButtonImageView.getWidth() / 2f)
                : -s;
        View counterView = null;
        boolean counterFits = false;
        int counterL = 0;
        int counterR = 0;
        View extraCloseView = null;
        int extraCloseCx = 0;
        for (int i = 0, n = actionMode.getChildCount(); i < n; i++) {
            final View child = actionMode.getChildAt(i);
            if (child == null || child.getVisibility() != VISIBLE || child.getWidth() <= 0) {
                continue;
            }
            if (child instanceof ActionBarMenuItem) {
                continue;
            } else if (child instanceof ImageView) {
                final int cx = Math.round(offsetX + (child.getLeft() + child.getRight()) / 2f + child.getTranslationX());
                if (Math.abs(cx - backCx) >= s && extraCloseView == null) {
                    extraCloseView = child;
                    extraCloseCx = cx;
                }
            } else if (child instanceof org.telegram.ui.Components.NumberTextView) {
                final float tw = ((org.telegram.ui.Components.NumberTextView) child).getTextWidth();
                final int left = Math.round(offsetX + child.getLeft() - dp(6));
                final int width = Math.max(s, Math.round(tw) + dp(20));
                final boolean fits = left + width <= offsetX + child.getRight() + dp(1);
                if (counterView == null) {
                    counterView = child;
                    counterFits = fits;
                    counterL = left;
                    counterR = left + width;
                }
            } else if (child instanceof org.telegram.ui.Components.AnimatedTextView) {
                final org.telegram.ui.Components.AnimatedTextView atv = (org.telegram.ui.Components.AnimatedTextView) child;
                final float tw = atv.getDrawable() != null ? atv.getDrawable().getCurrentWidth() : atv.width();
                final int availW = atv.getWidth();
                final boolean fits = tw > 0 && availW >= dp(28);
                if (counterView == null) {
                    counterView = child;
                    counterFits = fits;
                    final int pillW = fits ? Math.min(availW + dp(12), Math.max(s, Math.round(tw) + dp(20))) : 0;
                    counterL = Math.round(offsetX + child.getLeft() - dp(6));
                    counterR = counterL + pillW;
                }
            }
        }
        headerMorph.prepareActionModeDraw(offsetX, p, s, t, b,
                hasBack, backCx, counterView, counterFits, counterL, counterR, extraCloseView, extraCloseCx);
    }

    /**
     * Selection mode on glass: a separate pill under the back button, under the counter (only while its text
     * fits) and under every visible button, so the pills follow the set of buttons that is shown right now.
     */
    private void drawActionModeGlassPills(Canvas canvas, float amAlpha, int p, int s, int t, int b) {
        if (headerMorph != null) {
            headerMorph.clearActionModePressRects();
        }
        final boolean morphActive = headerMorph != null && headerMorph.isActionModeMorphActive();
        if (morphActive) {
            headerMorph.drawMergedLeft(canvas);
            headerMorph.drawMergedRight(canvas);
        }
        final int alphaInt = Math.round(255 * Math.max(0f, Math.min(1f, amAlpha)));
        if (alphaInt <= 0) {
            clearUnusedActionModePills(0);
            return;
        }
        final float offsetX = actionMode.getX();
        final int shapeHalfMax = s / 2;
        int index = 0;
        int backCx = -s; // no back button: nothing for a close button to stand on

        if (backButtonImageView != null && backButtonImageView.getVisibility() == VISIBLE) {
            backCx = Math.round(backButtonImageView.getX() + backButtonImageView.getWidth() / 2f);
            final int bl = backCx - shapeHalfMax - p;
            final int br = backCx + shapeHalfMax + p;
            glassBackRestRect.set(bl, t, br, b);
            if (!(morphActive && headerMorph.isLeftBackSuppressed())) {
                final float backPress = isHeaderGlassMorphActive()
                        ? headerMorph.getNormalPressLevel(app.exteraless.appearance.morph.HeaderGlassMorphLogic.SLOT_BACK)
                        : 0f;
                final float backRecoil = isHeaderGlassMorphActive()
                        ? headerMorph.getNormalRecoil(app.exteraless.appearance.morph.HeaderGlassMorphLogic.SLOT_BACK)
                        : 0f;
                final int bSwell = Math.round(dp(2.4f) * backPress + (s * 0.5f) * backRecoil);
                final BlurredBackgroundDrawable backPill = actionModePill(index++);
                if (backPill != null) {
                    syncPillOutlineClip(backPill);
                    backPill.setBounds(bl - bSwell, t - bSwell, br + bSwell, b + bSwell);
                    backPill.setElasticPressProgress(backPress * 0.85f);
                    // Persistent back/close pill never dims mid-morph when morphActive owns the single-pass hand-over.
                    final int backPillAlpha = morphActive
                            ? (compactGlassTitlePill ? Math.round(255 * Math.max(0f, Math.min(1f, backButtonImageView.getAlpha()))) : 255)
                            : alphaInt;
                    backPill.setAlpha(backPillAlpha);
                    backPill.draw(canvas);
                }
            }
        }

        for (int i = 0, n = actionMode.getChildCount(); i < n; i++) {
            final View child = actionMode.getChildAt(i);
            if (child == null || child.getVisibility() != VISIBLE || child.getWidth() <= 0) {
                continue;
            }
            if (child instanceof ActionBarMenuItem) {
                if (child.getAlpha() <= 0.05f) {
                    continue;
                }
                if (openMenuOverlay != null && child == openMenuItem) {
                    continue;
                }
                if (morphActive && headerMorph.isRightActionModePillSuppressed(child)) {
                    continue;
                }
                final float baseAlpha = morphActive && (headerMorph.isActionModeFanActive() || headerMorph.isAnimating())
                        ? (255f * headerMorph.getRightActionModePillAlpha(child))
                        : alphaInt;
                final int a = Math.round(baseAlpha * Math.min(1f, child.getAlpha() * 2f));
                if (morphActive && headerMorph.getLiveRightPillRect(child, tmpMorphRect)) {
                    drawActionModePill(canvas, index++,
                            Math.round(tmpMorphRect[0] - p), Math.round(tmpMorphRect[2] + p),
                            Math.round(tmpMorphRect[1] - p), Math.round(tmpMorphRect[3] + p), a, child);
                } else {
                    final float cx = offsetX + (child.getLeft() + child.getRight()) / 2f + child.getTranslationX();
                    int half = Math.min(shapeHalfMax, Math.max(dp(10), child.getWidth() / 2 - dp(1)));
                    if (child.getLayoutParams() instanceof MarginLayoutParams) {
                        // buttons crowded into overlapping margins get smaller pills rather than touching ones
                        final MarginLayoutParams lp = (MarginLayoutParams) child.getLayoutParams();
                        half = Math.min(half, Math.max(dp(10), child.getWidth() / 2 + lp.leftMargin - dp(3)));
                    }
                    final int cut = shapeHalfMax - half; // a smaller pill stays round
                    drawActionModePill(canvas, index++, Math.round(cx - half - p), Math.round(cx + half + p), t + cut, b - cut, a, child);
                }
            } else if (child instanceof ImageView) {
                // the close cross of the chat list and of the search results
                final int cx = Math.round(offsetX + (child.getLeft() + child.getRight()) / 2f + child.getTranslationX());
                if (Math.abs(cx - backCx) >= s) { // never a second pill on the back button's
                    if (morphActive && headerMorph.isLeftCloseSuppressed(child)) {
                        continue;
                    }
                    final int closeBaseAlpha = morphActive ? Math.round(255f * headerMorph.getLeftClosePillAlpha()) : alphaInt;
                    final int a = Math.round(closeBaseAlpha * Math.min(1f, child.getAlpha() * 2f));
                    final float closeScale = morphActive ? headerMorph.getLeftCloseScale() : 1f;
                    final int half = Math.max(dp(4), Math.round(shapeHalfMax * closeScale));
                    final int cut = shapeHalfMax - half;
                    drawActionModePill(canvas, index++, cx - half - p, cx + half + p, t + cut, b - cut, a, child);
                }
            } else if (child instanceof org.telegram.ui.Components.NumberTextView) {
                // the other lists' counter: a pill round for a short number, the digits moved to its middle
                final float tw = ((org.telegram.ui.Components.NumberTextView) child).getTextWidth();
                final int left = Math.round(offsetX + child.getLeft() - dp(6));
                final int width = Math.max(s, Math.round(tw) + dp(20));
                final boolean fits = left + width <= offsetX + child.getRight() + dp(1);
                child.setTranslationX(fits ? (width - tw) / 2f - dp(6) : 0);
                if (fits && !(morphActive && headerMorph.isLeftCounterSuppressed(child))) {
                    final int cAlpha = morphActive ? Math.round(255f * headerMorph.getLeftCounterPillAlpha()) : alphaInt;
                    drawActionModePill(canvas, index++, left - p, left + width + p, t, b, cAlpha, null);
                }
            } else if (child instanceof org.telegram.ui.Components.AnimatedTextView) {
                final org.telegram.ui.Components.AnimatedTextView atv = (org.telegram.ui.Components.AnimatedTextView) child;
                final float tw = atv.getDrawable() != null ? atv.getDrawable().getCurrentWidth() : atv.width();
                final int availW = atv.getWidth();
                final boolean fits = tw > 0 && availW >= dp(28);
                final int pillW = fits ? Math.min(availW + dp(12), Math.max(s, Math.round(tw) + dp(20))) : 0;
                atv.setTranslationX(fits && tw + dp(20) <= pillW ? (pillW - tw) / 2f - dp(6) : 0f);
                // Keep the selection counter visible whenever its slot can host at least a compact glass pill.
                atv.setAlpha(fits ? 1f : 0f);
                if (fits && !(morphActive && headerMorph.isLeftCounterSuppressed(child))) {
                    final int left = Math.round(offsetX + child.getLeft() - dp(6));
                    final int cAlpha = morphActive ? Math.round(255f * headerMorph.getLeftCounterPillAlpha()) : alphaInt;
                    drawActionModePill(canvas, index++, left - p, left + pillW + p, t, b, cAlpha, null);
                }
            }
        }
        clearUnusedActionModePills(index);
    }

    @Override
    public void onDescendantInvalidated(@NonNull View child, @NonNull View target) {
        super.onDescendantInvalidated(child, target);
        // new digits redraw only the counter: its pill and its place follow from here
        if (glassMode && child == actionMode
                && (target instanceof org.telegram.ui.Components.NumberTextView
                || target instanceof org.telegram.ui.Components.AnimatedTextView)) {
            invalidate();
        }
    }

    @Override
    public void addColorKeys(HashSet<Integer> colors) {
        colors.add(adaptive_lowerColorKey);
        colors.add(adaptive_topColorKey);
    }

    private ActionBarAnimatedSubtitleOverlayContainer additionalSubTitleOverlayContainer;
    public FrameLayout createAdditionalSubTitleOverlayContainer() {
        if (additionalSubTitleOverlayContainer == null) {
            additionalSubTitleOverlayContainer = new ActionBarAnimatedSubtitleOverlayContainer(getContext(), resourcesProvider, ellipsizeSpanAnimator) {
                @Override
                public void onItemChanged(ReplaceAnimator<?> animator) {
                    super.onItemChanged(animator);
                    final float overlayVisibility = getTotalVisibility();
                    if (titlesContainer != null) {
                        titlesContainer.setTranslationY(overlayVisibility * dp(-11));
                    }
                }
            };
            additionalSubTitleOverlayContainer.setClipChildren(false);
            addView(additionalSubTitleOverlayContainer);
        }
        return additionalSubTitleOverlayContainer;
    }
    public FrameLayout getAdditionalSubTitleOverlayContainer() {
        return additionalSubTitleOverlayContainer;
    }

    private boolean adaptiveBackground, adaptiveBackgroundHideTitle;
    // on tablets background stays in its top (gray) state regardless of scroll
    private boolean adaptiveBackgroundStatic;
    private float adaptive_backgroundFactor() {
        return adaptiveBackgroundStatic ? 1.0f : onTopAnimated;
    }
    private int adaptive_topColorKey;
    private int adaptive_lowerColorKey;
    private boolean onTop = true;
    private float onTopAnimated = 1.0f;
    private ValueAnimator adaptive_animator;
    public void setAdaptiveBackground(RecyclerView list) {
        setAdaptiveBackground(list, false, Theme.key_windowBackgroundGray, Theme.key_actionBarDefault);
    }
    public void setAdaptiveBackground(RecyclerView list, boolean hideTitle) {
        setAdaptiveBackground(list, hideTitle, Theme.key_windowBackgroundGray, Theme.key_actionBarDefault);
    }
    private void setAdaptiveBackground(RecyclerView list, boolean hideTitle, final int topColorKey, final int lowerColorKey) {
        this.adaptive_topColorKey = topColorKey;
        this.adaptive_lowerColorKey = lowerColorKey;
        this.adaptiveBackgroundStatic = AndroidUtilities.isTablet();
        final Runnable checkScroll = () -> {
            final boolean onTop = !list.canScrollVertically(-1);
            if (ActionBar.this.onTop == onTop) return;
            if (adaptive_animator != null)
                adaptive_animator.cancel();
            adaptive_animator = ValueAnimator.ofFloat(onTopAnimated, (ActionBar.this.onTop = onTop) ? 1.0f : 0.0f);
            adaptive_animator.addUpdateListener(anm -> {
                onTopAnimated = (float) anm.getAnimatedValue();
                adaptive_updateColor();
            });
            adaptive_animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    onTopAnimated = onTop ? 1.0f : 0.0f;
                    adaptive_updateColor();
                }
            });
            adaptive_animator.setDuration(320);
            adaptive_animator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            adaptive_animator.start();
        };
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                checkScroll.run();
            }
        });
        this.adaptiveBackgroundHideTitle = hideTitle;
        if (this.adaptiveBackground) {
            checkScroll.run();
        } else {
            this.adaptiveBackground = true;
            this.onTopAnimated = (this.onTop = !list.canScrollVertically(-1)) ? 1 : 0;
            adaptive_updateColor();
        }
    }

    public void setAdaptiveBackground(SectionsScrollView list) {
        setAdaptiveBackground(list, Theme.key_windowBackgroundGray, Theme.key_actionBarDefault);
    }
    private void setAdaptiveBackground(SectionsScrollView list, final int topColorKey, final int lowerColorKey) {
        this.adaptive_topColorKey = topColorKey;
        this.adaptive_lowerColorKey = lowerColorKey;
        this.adaptiveBackgroundStatic = AndroidUtilities.isTablet();
        adaptive_updateColor();
        final Runnable checkScroll = () -> {
            final boolean onTop = !list.canScrollVertically(-1);
            if (ActionBar.this.onTop == onTop) return;
            if (adaptive_animator != null)
                adaptive_animator.cancel();
            adaptive_animator = ValueAnimator.ofFloat(onTopAnimated, (ActionBar.this.onTop = onTop) ? 1.0f : 0.0f);
            adaptive_animator.addUpdateListener(anm -> {
                onTopAnimated = (float) anm.getAnimatedValue();
                adaptive_updateColor();
            });
            adaptive_animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    onTopAnimated = onTop ? 1.0f : 0.0f;
                    adaptive_updateColor();
                }
            });
            adaptive_animator.setDuration(320);
            adaptive_animator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            adaptive_animator.start();
        };
        list.onScroll(checkScroll);
        if (this.adaptiveBackground) {
            checkScroll.run();
        } else {
            this.adaptiveBackground = true;
            this.onTopAnimated = (this.onTop = !list.canScrollVertically(-1)) ? 1 : 0;
            adaptive_updateColor();
        }
    }
    private void adaptive_updateColor() {
        if (!adaptiveBackground) return;
        if (adaptiveBackgroundHideTitle) {
            if (titlesContainer != null) {
                titlesContainer.setAlpha(1.0f - onTopAnimated);
            } else if (titleTextView[0] != null) {
                titleTextView[0].setAlpha(1.0f - onTopAnimated);
            }
        }

        final float factor = adaptive_backgroundFactor();
        int lowerColor = adaptive_lowerColorKey == -1 ? 0 : Theme.getColor(adaptive_lowerColorKey, resourcesProvider);
        int topColor = adaptive_topColorKey == -1 ? 0 : Theme.getColor(adaptive_topColorKey, resourcesProvider);

        if (topColor == 0) {
            topColor = ColorUtils.setAlphaComponent(lowerColor, 0);
        }
        if (lowerColor == 0) {
            lowerColor = ColorUtils.setAlphaComponent(topColor, 0);
        }

        setBackgroundColor(ColorUtils.blendARGB(lowerColor, topColor, factor));
        setShadowAlpha((int) ((1.0f - factor) * 0xFF));
        if (blurredBackground) {
            invalidate();
        }
    }

    /**
     * Центрировать ли заголовок. Порт {@code ActionBar.shouldCenterTitle()} exteraGram
     * (12.9.0, строка 629): либо экран попросил явно ({@link #centerTitle()}), либо
     * включена настройка exteraGram.
     *
     * Чаты сюда не попадают: там заголовок рисует ChatAvatarContainer, а не
     * titleTextView этого ActionBar. Отдельная центровка заголовка чата — фича
     * NagramX ({@code NaConfig.centerActionBarTitle}), она живёт своей жизнью и
     * этой настройкой не управляется.
     */
    private boolean isCentered() {
        if (forceDisableCenterTitle) {
            return false;
        }
        return isCenterTitle || app.exteraless.appearance.AppearanceConfig.INSTANCE.centerTitle();
    }

    private boolean forceDisableCenterTitle;

    /**
     * Запретить центровку для конкретного ActionBar. У exteraGram так делают
     * AudioPlayerAlert и BottomSheetWithRecyclerListView: там заголовок прижат
     * влево по макету, и центровка его ломает.
     */
    public void setForceDisableCenterTitle(boolean value) {
        if (forceDisableCenterTitle == value) {
            return;
        }
        forceDisableCenterTitle = value;
        if (titleTextView != null) {
            for (int a = 0; a < titleTextView.length; a++) {
                if (titleTextView[a] != null) {
                    titleTextView[a].setGravity((isCentered() || centerTitleAndGlass)
                            ? Gravity.CENTER : Gravity.LEFT | Gravity.CENTER_VERTICAL);
                }
            }
        }
        requestLayout();
    }

    // --- Spring Animation ---
    public void onDrawCrossfadeBackground(Canvas canvas) {
        if (blurredBackground && actionBarColor != Color.TRANSPARENT) {
            rectTmp.set(0, 0, getMeasuredWidth(), getMeasuredHeight());
            blurScrimPaint.setColor(actionBarColor);
            contentView.drawBlurRect(canvas, getY(), rectTmp, blurScrimPaint, true);
        } else {
            Drawable drawable = getBackground();
            if (drawable != null) {
                drawable.setBounds(0, 0, getWidth(), getHeight());
                drawable.draw(canvas);
            }
        }
    }

    public int getItemsColor() {
        return itemsColor;
    }
    // --- Spring Animation ---
}
