/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.ActionBar;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.view.animation.AnimationUtils;
import android.view.animation.DecelerateInterpolator;
import android.widget.AbsSeekBar;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import app.exteraless.components.ActionRow;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.AnimationNotificationsLocker;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.utils.ViewOutlineProviderImpl;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.PopupSwipeBackLayout;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;

public class ActionBarPopupWindow extends PopupWindow {

    private static Method layoutInScreenMethod;
    private static final Field superListenerField;
    private static DecelerateInterpolator decelerateInterpolator = new DecelerateInterpolator();
    private AnimatorSet windowAnimatorSet;
    private boolean animationEnabled = true;
    private int dismissAnimationDuration = 150;
    private boolean isClosingAnimated;
    private int currentAccount = UserConfig.selectedAccount;
    private boolean pauseNotifications;
    private long outEmptyTime = -1;
    private boolean scaleOut;

    static {
        Field f = null;
        try {
            f = PopupWindow.class.getDeclaredField("mOnScrollChangedListener");
            f.setAccessible(true);
        } catch (NoSuchFieldException e) {
            /* ignored */
        }
        superListenerField = f;
    }

    private static final ViewTreeObserver.OnScrollChangedListener NOP = () -> {
        /* do nothing */
    };

    private ViewTreeObserver.OnScrollChangedListener mSuperScrollListener;
    private ViewTreeObserver mViewTreeObserver;
    private AnimationNotificationsLocker notificationsLocker = new AnimationNotificationsLocker();

    public void setScaleOut(boolean b) {
        scaleOut = b;
    }

    public interface OnDispatchKeyEventListener {
        void onDispatchKeyEvent(KeyEvent keyEvent);
    }

    public static class ActionBarPopupWindowLayout extends FrameLayout {
        public final static int FLAG_USE_SWIPEBACK = 1;
        public final static int FLAG_SHOWN_FROM_BOTTOM = 2;
        public final static int FLAG_DONT_USE_SCROLLVIEW = 4;
        public boolean updateAnimation;
        public boolean clipChildren;
        public boolean swipeBackGravityRight;
        public boolean swipeBackGravityBottom;

        private OnDispatchKeyEventListener mOnDispatchKeyEventListener;
        private float backScaleX = 1;
        private float backScaleY = 1;
        private boolean startAnimationPending = false;
        private int backAlpha = 255;
        private int lastStartedChild = 0;
        public boolean shownFromBottom;
        private boolean animationEnabled = true;
        private ArrayList<AnimatorSet> itemAnimators;
        private HashMap<View, Integer> positions = new HashMap<>();
        private int gapStartY = -1000000;
        private int gapEndY = -1000000;
        private final Rect bgPaddings = new Rect();
        private onSizeChangedListener onSizeChangedListener;
        private float reactionsEnterProgress = 1f;
        private float topCut;
        private float itemsAlpha = 1f;
        private View bottomCard;

        private PopupSwipeBackLayout swipeBackLayout;
        @Nullable
        private ScrollView scrollView;
        protected LinearLayout linearLayout;

        private int backgroundColor = Color.WHITE;
        protected Drawable backgroundDrawable;

        private boolean fitItems;
        private final Theme.ResourcesProvider resourcesProvider;
        private View topView;
        protected ActionBarPopupWindow window;

        public int subtractBackgroundHeight;
        Rect rect;

        @Nullable
        private View dragHoverView;
        @Nullable
        private View dragHoverScaledView;
        private float dragHoverAlpha;
        private boolean dragHoverHasRect;
        private long dragHoverLastTime;
        private float dragHoverVelX;
        private float dragHoverVelY;
        private float dragHoverSizeW;
        private float dragHoverSizeH;
        private final RectF dragHoverCurrentRect = new RectF();
        private final RectF dragHoverTargetRect = new RectF();
        private final RectF dragHoverDrawRect = new RectF();
        private final Paint dragHoverFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dragHoverStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] dragHoverFillColors = new int[3];
        private final float[] dragHoverFillPos = new float[]{0f, 0.45f, 1f};
        private final int[] dragHoverStrokeColors = new int[4];
        private final float[] dragHoverStrokePos = new float[]{0f, 0.36f, 0.72f, 1f};
        private final RectF dragHoverClipRect = new RectF();
        private final Path dragHoverClipPath = new Path();
        private boolean dragSelectEnabled;
        private boolean intraDragActive;
        private boolean intraDragBlocked;
        private boolean intraSwipeBackGesture;
        private int intraDragPointerId = -1;
        private float intraDownRawX;
        private float intraDownRawY;
        @Nullable
        private View intraDownView;
        @Nullable
        private View intraHoveredView;
        @Nullable
        private View intraLastHapticView;
        private final int[] intraLocation = new int[2];
        private final Paint scrollDownHintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path scrollDownHintPath = new Path();
        private float scrollDownHintAlpha;
        private long scrollDownHintLastTime;
        @Nullable
        private ScrollView observedSubScrollView;
        private final ViewTreeObserver.OnScrollChangedListener subScrollListener = this::invalidate;

        public Rect getPadding() {
            return bgPaddings;
        }

        public ActionBarPopupWindowLayout(Context context) {
            this(context, null);
        }

        public ActionBarPopupWindowLayout(Context context, Theme.ResourcesProvider resourcesProvider) {
            this(context, R.drawable.popup_fixed_alert2, resourcesProvider);
        }

        public ActionBarPopupWindowLayout(Context context, int resId, Theme.ResourcesProvider resourcesProvider) {
            this(context, resId, resourcesProvider, 0);
        }

        public ActionBarPopupWindowLayout(Context context, int resId, Theme.ResourcesProvider resourcesProvider, int flags) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            dragHoverStrokePaint.setStyle(Paint.Style.STROKE);
            dragHoverStrokePaint.setStrokeWidth(AndroidUtilities.dpf2(1f));
            scrollDownHintPaint.setStyle(Paint.Style.STROKE);
            scrollDownHintPaint.setStrokeCap(Paint.Cap.ROUND);
            scrollDownHintPaint.setStrokeJoin(Paint.Join.ROUND);
            scrollDownHintPaint.setStrokeWidth(AndroidUtilities.dpf2(1.8f));

            if (resId != 0) {
                backgroundDrawable = getResources().getDrawable(resId).mutate();
                defaultBackground = true;
                setPadding(dp(8), dp(8), dp(8), dp(8));
            }
            if (backgroundDrawable != null) {
                backgroundDrawable.getPadding(bgPaddings);
                ThemeBind.backgroundColor(this, Theme.key_actionBarDefaultSubmenuBackground, resourcesProvider);
            }


            setWillNotDraw(false);

            if ((flags & FLAG_SHOWN_FROM_BOTTOM) > 0) {
                shownFromBottom = true;
            }

            if ((flags & FLAG_USE_SWIPEBACK) > 0) {
                swipeBackLayout = new PopupSwipeBackLayout(context, resourcesProvider);
                addView(swipeBackLayout, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
            }

            if ((flags & FLAG_DONT_USE_SCROLLVIEW) == 0) {
                try {
                    scrollView = new ScrollView(context);
                    scrollView.getViewTreeObserver().addOnScrollChangedListener(new ViewTreeObserver.OnScrollChangedListener() {
                        @Override
                        public void onScrollChanged() {
                            invalidate();
                        }
                    });
                    scrollView.setVerticalScrollBarEnabled(false);
                    if (swipeBackLayout != null) {
                        swipeBackLayout.addView(scrollView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, shownFromBottom ? Gravity.BOTTOM : Gravity.TOP));
                    } else {
                        addView(scrollView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
                    }
                } catch (Throwable e) {
                    FileLog.e(e);
                }
            }

            linearLayout = new LinearLayout(context) {
                @Override
                protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    if (fitItems) {
                        int maxWidth = 0;
                        int fixWidth = 0;
                        gapStartY = -1000000;
                        gapEndY = -1000000;
                        ArrayList<View> viewsToFix = null;
                        for (int a = 0, N = getChildCount(); a < N; a++) {
                            View view = getChildAt(a);
                            if (view.getVisibility() == GONE) {
                                continue;
                            }
                            if (view instanceof GapView && ((GapView) view).isCollapsedForGlass()) {
                                view.getLayoutParams().width = LayoutHelper.MATCH_PARENT;
                                continue;
                            }
                            Object tag = view.getTag(R.id.width_tag);
                            Object tag2 = view.getTag(R.id.object_tag);
                            Object fitToWidth = view.getTag(R.id.fit_width_tag);
                            if (tag != null) {
                                view.getLayoutParams().width = LayoutHelper.WRAP_CONTENT;
                            }
                            measureChildWithMargins(view, widthMeasureSpec, 0, heightMeasureSpec, 0);
                            if (fitToWidth != null) {

                            } else if (!(tag instanceof Integer) && tag2 == null) {
                                maxWidth = Math.max(maxWidth, view.getMeasuredWidth());
                                continue;
                            } else if (tag instanceof Integer) {
                                fixWidth = Math.max((Integer) tag, view.getMeasuredWidth());
                                gapStartY = view.getMeasuredHeight();
                                gapEndY = gapStartY + dp(6);
                            }
                            if (viewsToFix == null) {
                                viewsToFix = new ArrayList<>();
                            }
                            viewsToFix.add(view);
                        }
                        if (viewsToFix != null) {
                            for (int a = 0, N = viewsToFix.size(); a < N; a++) {
                                viewsToFix.get(a).getLayoutParams().width = Math.max(maxWidth, fixWidth);
                            }
                        }
                    }
                    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                }

                @Override
                public void onViewAdded(View child) {
                    super.onViewAdded(child);
                    if (dragSelectEnabled) {
                        applyCustomGlassHoverToTree(child, true);
                    }
                }

                @Override
                protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
                    if (child instanceof GapView && backgroundDrawable != null) {
                        return false;
                    }
                    return super.drawChild(canvas, child, drawingTime);
                }
            };
            linearLayout.setOrientation(LinearLayout.VERTICAL);
            if (scrollView != null) {
                scrollView.addView(linearLayout, new ScrollView.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            } else if (swipeBackLayout != null) {
                swipeBackLayout.addView(linearLayout, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, shownFromBottom ? Gravity.BOTTOM : Gravity.TOP));
            } else {
                addView(linearLayout, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
            }
        }

        @Nullable
        public PopupSwipeBackLayout getSwipeBack() {
            return swipeBackLayout;
        }

        public int addViewToSwipeBack(View v) {
            swipeBackLayout.addView(v, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, shownFromBottom ? Gravity.BOTTOM : Gravity.TOP));
            if (dragSelectEnabled) {
                applyCustomGlassHoverToTree(v, true);
            }
            return swipeBackLayout.getChildCount() - 1;
        }

        public void setFitItems(boolean value) {
            fitItems = value;
        }

        public void setShownFromBottom(boolean value) {
            shownFromBottom = value;
        }

        public void setDispatchKeyEventListener(OnDispatchKeyEventListener listener) {
            mOnDispatchKeyEventListener = listener;
        }

        public int getBackgroundColor() {
            return backgroundColor;
        }

        // Legacy popups only set a plain colour; with Liquid Glass on they get the house static glass instead of a flat plate.
        private boolean defaultBackground;
        private app.exteraless.appearance.glass.GlassSurfaceDrawable glassFill;

        public void setBackgroundColor(int color) {
            if (backgroundDrawable != null && defaultBackground && color != Color.TRANSPARENT
                    && app.exteraless.appearance.LiquidGlassTuning.isActive()) {
                if (glassFill == null) {
                    glassFill = new app.exteraless.appearance.glass.GlassSurfaceDrawable(color,
                            app.exteraless.appearance.glass.GlassTokens.TIER_THICK, 20f);
                    // the 8dp inset keeps the shadow room the 9-patch had
                    backgroundDrawable = new android.graphics.drawable.InsetDrawable(glassFill, dp(8));
                    backgroundDrawable.getPadding(bgPaddings);
                } else {
                    glassFill.setBaseColor(color);
                }
                backgroundColor = color;
                return;
            }
            if (backgroundDrawable != null) {
                int resolved = color;
                if (app.exteraless.appearance.LiquidGlassTuning.isActive()
                        && !(backgroundDrawable instanceof org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable)
                        && color != Color.TRANSPARENT
                        && AndroidUtilities.computePerceivedBrightness(color) < 0.35f) {
                    resolved = 0xD81C1D20;
                }
                if (backgroundColor != resolved) {
                    backgroundDrawable.setColorFilter(new PorterDuffColorFilter(backgroundColor = resolved, PorterDuff.Mode.MULTIPLY));
                }
            }
        }

        @Keep
        public void setBackAlpha(int value) {
            if (backAlpha != value) {
                invalidate();
            }
            backAlpha = value;
        }

        @Keep
        public int getBackAlpha() {
            return backAlpha;
        }

        @Keep
        public void setBackScaleX(float value) {
            if (backScaleX != value) {
                backScaleX = value;
                invalidate();
                if (onSizeChangedListener != null) {
                    onSizeChangedListener.onSizeChanged();
                }
            }
        }

        @Keep
        public void setBackScaleY(float value) {
            if (backScaleY != value) {
                backScaleY = value;
                if (animationEnabled && updateAnimation) {
                    int height = getMeasuredHeight() - dp(16);
                    if (shownFromBottom) {
                        for (int a = lastStartedChild; a >= 0; a--) {
                            View child = getItemAt(a);
                            if (child == null || child.getVisibility() != VISIBLE || child instanceof GapView) {
                                continue;
                            }
                            Integer position = positions.get(child);
                            if (position != null && height - (position * dp(48) + dp(32)) > value * height) {
                                break;
                            }
                            lastStartedChild = a - 1;
                            startChildAnimation(child);
                        }
                    } else {
                        int count = getItemsCount();
                        int h = 0;
                        for (int a = 0; a < count; a++) {
                            View child = getItemAt(a);
                            if (child.getVisibility() != VISIBLE || (child instanceof GapView && ((GapView) child).isCollapsedForGlass())) {
                                continue;
                            }
                            h += child.getMeasuredHeight();
                            if (a < lastStartedChild) {
                                continue;
                            }
                            Integer position = positions.get(child);
                            if (position != null && h - dp(24) > value * height) {
                                break;
                            }
                            lastStartedChild = a + 1;
                            startChildAnimation(child);
                        }
                    }
                }
                invalidate();
                if (onSizeChangedListener != null) {
                    onSizeChangedListener.onSizeChanged();
                }
            }
        }

        @Override
        public void setBackgroundDrawable(Drawable drawable) {
            backgroundColor = Color.WHITE;
            defaultBackground = false;
            glassFill = null;
            backgroundDrawable = drawable;
            if (backgroundDrawable != null) {
                backgroundDrawable.getPadding(bgPaddings);
            } else {
                bgPaddings.setEmpty();
            }
        }

        private void startChildAnimation(View child) {
            if (animationEnabled) {
                AnimatorSet animatorSet = new AnimatorSet();
                animatorSet.playTogether(
                        ObjectAnimator.ofFloat(child, View.ALPHA, 0f, child.isEnabled() ? 1f : 0.5f),
                        ObjectAnimator.ofFloat(child, View.TRANSLATION_Y, dp(shownFromBottom ? 6 : -6), 0));
                animatorSet.setDuration(180);
                animatorSet.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        itemAnimators.remove(animatorSet);

                        if (child instanceof ActionBarMenuSubItem) {
                            ((ActionBarMenuSubItem) child).onItemShown();
                        }
                    }
                });
                animatorSet.setInterpolator(decelerateInterpolator);
                animatorSet.start();
                if (itemAnimators == null) {
                    itemAnimators = new ArrayList<>();
                }
                itemAnimators.add(animatorSet);
            }
        }

        public void setAnimationEnabled(boolean value) {
            animationEnabled = value;
        }

        @Override
        public void addView(View child) {
            linearLayout.addView(child);
            if (dragSelectEnabled) {
                applyCustomGlassHoverToTree(child, true);
            }
        }

        public void addView(View child, LinearLayout.LayoutParams layoutParams) {
            linearLayout.addView(child, layoutParams);
            if (dragSelectEnabled) {
                applyCustomGlassHoverToTree(child, true);
            }
        }

        public int getViewsCount() {
            return linearLayout.getChildCount();
        }

        /**
         * Lays {@code card} over the bottom of the menu and returns how many px the menu has to lose at the top to hold
         * only it; -1, with nothing added, when it can't.
         */
        public int addBottomCard(View card) {
            // as wide as the background is drawn: a wider swipe-back page makes the layout wider than the menu shown
            final int width = (int) (getMeasuredWidth() * backScaleX) - getPaddingLeft() - getPaddingRight();
            if (width <= 0 || gapStartY != -1000000) {
                return -1;
            }
            card.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            final int cut = bottomCardRoom() - card.getMeasuredHeight();
            if (cut < 0) {
                return -1;
            }
            super.addView(card, new FrameLayout.LayoutParams(width, cardBottom() - getPaddingTop() - getPaddingBottom()));
            bottomCard = card;
            return cut;
        }

        /** How tall a bottom card may be in the menu as it is measured now. */
        public int bottomCardRoom() {
            return cardBottom() - shownTop() - getPaddingTop() - getPaddingBottom();
        }

        private int cardBottom() {
            return shownFromBottom ? getMeasuredHeight() : (int) (getMeasuredHeight() * backScaleY) - subtractBackgroundHeight;
        }

        public boolean hasBottomCard() {
            return bottomCard != null && bottomCard.getParent() == this;
        }

        private int shownTop() {
            return shownFromBottom ? (int) (getMeasuredHeight() * (1f - backScaleY)) : 0;
        }

        /** The menu shrinks to its bottom edge: {@code cut} px are gone at the top, the items fade to {@code alpha}. */
        public void setTopCut(float cut, float alpha) {
            topCut = cut;
            itemsAlpha = alpha;
            final View items = swipeBackLayout != null ? swipeBackLayout : scrollView != null ? scrollView : linearLayout;
            items.setAlpha(alpha);
            items.setVisibility(alpha > 0 ? VISIBLE : INVISIBLE);
            invalidate();
        }

        public boolean isDragSelectEnabled() {
            return dragSelectEnabled;
        }

        public int precalculateHeight() {
            int MOST_SPEC = View.MeasureSpec.makeMeasureSpec(dp(1000), View.MeasureSpec.AT_MOST);
            linearLayout.measure(MOST_SPEC, MOST_SPEC);
            return linearLayout.getMeasuredHeight();
        }

        public void removeInnerViews() {
            linearLayout.removeAllViews();
        }

        public float getBackScaleX() {
            return backScaleX;
        }

        public float getBackScaleY() {
            return backScaleY;
        }

        @Override
        public boolean dispatchKeyEvent(KeyEvent event) {
            if (mOnDispatchKeyEventListener != null) {
                mOnDispatchKeyEventListener.onDispatchKeyEvent(event);
            }
            return super.dispatchKeyEvent(event);
        }

        Path path;

        @Override
        protected void dispatchDraw(Canvas canvas) {
            if (swipeBackGravityRight) {
                setTranslationX(getMeasuredWidth() * (1f - backScaleX));
                if (topView != null) {
                    topView.setTranslationX(getMeasuredWidth() * (1f - backScaleX));
                    topView.setAlpha(1f - swipeBackLayout.transitionProgress);
                    float h = topView.getMeasuredHeight() - dp(16);
                    float yOffset = -h * swipeBackLayout.transitionProgress;
                    topView.setTranslationY(yOffset);
                    setTranslationY(yOffset);
                }
            }
            if (swipeBackGravityBottom) {
                setTranslationY(getMeasuredHeight() * (1f - backScaleY));
            }
            if (backgroundDrawable != null) {
                int start = gapStartY - (scrollView == null ? 0 : scrollView.getScrollY());
                int end = gapEndY - (scrollView == null ? 0 : scrollView.getScrollY());
                boolean hasGap = false;
                for (int i = 0; i < linearLayout.getChildCount(); i++) {
                    if (linearLayout.getChildAt(i) instanceof GapView && linearLayout.getChildAt(i).getVisibility() == View.VISIBLE) {
                        hasGap = true;
                        break;
                    }
                }
                for (int a = 0; a < 2; a++) {
                    if (a == 1 && start < -dp(16)) {
                        break;
                    }
                    int saveCount = canvas.getSaveCount();
                    boolean applyAlpha = true;
                    if (hasGap && backAlpha != 255) {
                        canvas.saveLayerAlpha(0, bgPaddings.top, getMeasuredWidth(), getMeasuredHeight(), backAlpha, Canvas.ALL_SAVE_FLAG);
                        applyAlpha = false;
                    }  else if (gapStartY != -1000000) {
                        canvas.save();
                        canvas.clipRect(0, bgPaddings.top, getMeasuredWidth(), getMeasuredHeight());
                    }
                    backgroundDrawable.setAlpha(applyAlpha ? backAlpha : 255);
                    if (shownFromBottom) {
                        final int height = getMeasuredHeight();
                        AndroidUtilities.rectTmp2.set(0, (int) (height * (1.0f - backScaleY)), (int) (getMeasuredWidth() * backScaleX), height);
                    } else {
                        if (start > -dp(16)) {
                            int h = (int) (getMeasuredHeight() * backScaleY);
                            if (a == 0) {
                                if (swipeBackLayout != null && swipeBackLayout.stickToRight) {
                                    AndroidUtilities.rectTmp2.set(getMeasuredWidth() - (int) (getMeasuredWidth() * backScaleX), (scrollView == null ? 0 : -scrollView.getScrollY()) + (gapStartY != -1000000 ? dp(1) : 0), getMeasuredWidth(), (gapStartY != -1000000 ? Math.min(h, start + dp(16)) : h) - subtractBackgroundHeight);
                                } else {
                                    AndroidUtilities.rectTmp2.set(0, (scrollView == null ? 0 : -scrollView.getScrollY()) + (gapStartY != -1000000 ? dp(1) : 0), (int) (getMeasuredWidth() * backScaleX), (gapStartY != -1000000 ? Math.min(h, start + dp(16)) : h) - subtractBackgroundHeight);
                                }
                            } else {
                                if (h < end) {
                                    if (gapStartY != -1000000) {
                                        canvas.restore();
                                    }
                                    continue;
                                }
                                if (swipeBackLayout != null && swipeBackLayout.stickToRight) {
                                    AndroidUtilities.rectTmp2.set(getMeasuredWidth() - (int) (getMeasuredWidth() * backScaleX), end, getMeasuredWidth(), h - subtractBackgroundHeight);
                                } else {
                                    AndroidUtilities.rectTmp2.set(0, end, (int) (getMeasuredWidth() * backScaleX), h - subtractBackgroundHeight);
                                }
                            }
                        } else {
                            if (swipeBackLayout != null && swipeBackLayout.stickToRight) {
                                AndroidUtilities.rectTmp2.set(getMeasuredWidth() - (int) (getMeasuredWidth() * backScaleX), (gapStartY < 0 ? 0 : -dp(16)), getMeasuredWidth(), (int) (getMeasuredHeight() * backScaleY) - subtractBackgroundHeight);
                            } else {
                                AndroidUtilities.rectTmp2.set(0, (gapStartY < 0 ? 0 : -dp(16)), (int) (getMeasuredWidth() * backScaleX), (int) (getMeasuredHeight() * backScaleY) - subtractBackgroundHeight);
                            }
                        }
                    }
                    if (reactionsEnterProgress != 1f) {
                        if (rect == null) {
                            rect = new Rect();
                        }
                        rect.set(AndroidUtilities.rectTmp2.right, AndroidUtilities.rectTmp2.top, AndroidUtilities.rectTmp2.right, AndroidUtilities.rectTmp2.top);
                        AndroidUtilities.lerp(rect, AndroidUtilities.rectTmp2, reactionsEnterProgress, AndroidUtilities.rectTmp2);
                    }
                    if (topCut > 0) {
                        AndroidUtilities.rectTmp2.top += (int) topCut;
                    }
                    backgroundDrawable.setBounds(AndroidUtilities.rectTmp2);
                    backgroundDrawable.draw(canvas);
                    if (clipChildren) {
                        AndroidUtilities.rectTmp2.left += bgPaddings.left;
                        AndroidUtilities.rectTmp2.top += bgPaddings.top;
                        AndroidUtilities.rectTmp2.right -= bgPaddings.right;
                        AndroidUtilities.rectTmp2.bottom -= bgPaddings.bottom;
                        canvas.clipRect(AndroidUtilities.rectTmp2);
                    }
                    if (hasGap && itemsAlpha > 0) {
                        // the separators are drawn here by hand, so they fade with the items here too
                        if (itemsAlpha < 1f) {
                            canvas.saveLayerAlpha(0, 0, getMeasuredWidth(), getMeasuredHeight(), (int) (255 * itemsAlpha), Canvas.ALL_SAVE_FLAG);
                        } else {
                            canvas.save();
                        }
                        AndroidUtilities.rectTmp.set(backgroundDrawable.getBounds());
                        AndroidUtilities.rectTmp.inset(dp(8), dp(8));
                        if (path == null) {
                            path = new Path();
                        } else {
                            path.rewind();
                        }
                        path.addRoundRect(AndroidUtilities.rectTmp, dp(12), dp(12), Path.Direction.CW);
                        canvas.clipPath(path);
                        for (int i = 0; i < linearLayout.getChildCount(); i++) {
                            if (linearLayout.getChildAt(i) instanceof GapView && linearLayout.getChildAt(i).getVisibility() == View.VISIBLE) {
                                canvas.save();
                                float x = 0, y = 0;
                                GapView child = (GapView) linearLayout.getChildAt(i);
                                View view = child;
                                while (view != this) {
                                    x += view.getX();
                                    y += view.getY();
                                    view = (View) view.getParent();
                                    if (view == null) {
                                        break;
                                    }
                                }
                                canvas.translate(x, y * (scrollView == null ? 1f : scrollView.getScaleY()) - (scrollView == null ? 0 : scrollView.getScrollY()));
                                child.draw(canvas);
                                canvas.restore();
                            }
                        }
                        canvas.restore();
                    }
                    canvas.restoreToCount(saveCount);
                }
            }
            final boolean cutting = topCut > 0;
            if (cutting) {
                canvas.save();
                canvas.clipRect(0, shownTop() + (int) topCut + getPaddingTop(), getMeasuredWidth(), getMeasuredHeight());
            }
            if (reactionsEnterProgress != 1f) {
                canvas.saveLayerAlpha((float) AndroidUtilities.rectTmp2.left, (float) AndroidUtilities.rectTmp2.top, AndroidUtilities.rectTmp2.right, AndroidUtilities.rectTmp2.bottom, (int) (255 * reactionsEnterProgress), Canvas.ALL_SAVE_FLAG);
                float scale = 0.5f + reactionsEnterProgress * 0.5f;
                canvas.scale(scale, scale, AndroidUtilities.rectTmp2.right, AndroidUtilities.rectTmp2.top);
                drawDragHoverHighlight(canvas);
                super.dispatchDraw(canvas);
                canvas.restore();
            } else {
                drawDragHoverHighlight(canvas);
                super.dispatchDraw(canvas);
            }
            if (cutting) {
                canvas.restore();
            }
            drawScrollDownHint(canvas);
        }

        private void drawScrollDownHint(Canvas canvas) {
            if (!app.exteraless.appearance.LiquidGlassTuning.isActive()
                    || bottomCard != null || itemsAlpha <= 0.05f || backScaleX <= 0.1f || backScaleY <= 0.1f
                    || getMeasuredWidth() <= 0 || getMeasuredHeight() <= 0) {
                scrollDownHintAlpha = 0f;
                scrollDownHintLastTime = 0L;
                return;
            }
            final ScrollView activeScroll = findFirstScrollView(getVisiblePageRoot());
            final ScrollView sv = activeScroll != null ? activeScroll : scrollView;
            if (sv != scrollView && sv != observedSubScrollView) {
                if (observedSubScrollView != null && observedSubScrollView.getViewTreeObserver().isAlive()) {
                    observedSubScrollView.getViewTreeObserver().removeOnScrollChangedListener(subScrollListener);
                }
                observedSubScrollView = sv;
                if (sv != null && sv.getViewTreeObserver().isAlive()) {
                    sv.getViewTreeObserver().addOnScrollChangedListener(subScrollListener);
                }
            }
            final boolean canScrollDown = sv != null && sv.canScrollVertically(1);
            final float target = canScrollDown ? 1f : 0f;
            final long now = android.os.SystemClock.uptimeMillis();
            final float dt = scrollDownHintLastTime == 0L ? 0.016f : Math.min(0.05f, (now - scrollDownHintLastTime) / 1000f);
            scrollDownHintLastTime = now;
            final float step = dt / 0.16f;
            if (scrollDownHintAlpha < target) {
                scrollDownHintAlpha = Math.min(target, scrollDownHintAlpha + step);
            } else if (scrollDownHintAlpha > target) {
                scrollDownHintAlpha = Math.max(target, scrollDownHintAlpha - step);
            }
            if (Math.abs(target - scrollDownHintAlpha) > 0.004f) {
                postInvalidateOnAnimation();
            } else {
                scrollDownHintLastTime = 0L;
            }
            if (scrollDownHintAlpha <= 0.004f) {
                return;
            }
            final boolean rtl = org.telegram.messenger.LocaleController.isRTL;
            final float visibleW = getMeasuredWidth() * backScaleX;
            final float visibleBottom = shownFromBottom ? getMeasuredHeight() : getMeasuredHeight() * backScaleY - subtractBackgroundHeight;
            final float cx = rtl ? (getPaddingLeft() + dp(15)) : (visibleW - getPaddingRight() - dp(15));
            final float cy = visibleBottom - getPaddingBottom() - dp(10);
            final float hw = AndroidUtilities.dpf2(4.2f);
            final float hh = AndroidUtilities.dpf2(2.3f);
            scrollDownHintPath.rewind();
            scrollDownHintPath.moveTo(cx - hw, cy - hh);
            scrollDownHintPath.lineTo(cx, cy + hh);
            scrollDownHintPath.lineTo(cx + hw, cy - hh);

            int color = Theme.getColor(Theme.key_actionBarDefaultSubmenuItemIcon, resourcesProvider);
            if (Color.alpha(color) == 0) {
                color = Theme.getColor(Theme.key_actionBarDefaultSubmenuItem, resourcesProvider);
            }
            final int alpha = Math.round(scrollDownHintAlpha * itemsAlpha * 165);
            if (alpha <= 0) {
                return;
            }
            scrollDownHintPaint.setColor(ColorUtils.setAlphaComponent(color, alpha));
            canvas.drawPath(scrollDownHintPath, scrollDownHintPaint);
        }

        /**
         * Sets the currently dragged-over menu item view so an animated glass pill glides to it.
         */
        public void setDragHoverView(@Nullable View target) {
            if (dragHoverView == target) {
                return;
            }
            updateDragHoverItemLift(dragHoverView, false);
            dragHoverView = target;
            updateDragHoverItemLift(target, true);
            if (target != null && computeDescendantRect(target, dragHoverTargetRect) && !dragHoverHasRect) {
                dragHoverCurrentRect.set(dragHoverTargetRect);
                dragHoverSizeW = dragHoverTargetRect.width();
                dragHoverSizeH = dragHoverTargetRect.height();
                dragHoverVelX = 0f;
                dragHoverVelY = 0f;
                dragHoverHasRect = true;
            }
            dragHoverLastTime = 0;
            invalidateDragHover();
        }

        private void updateDragHoverItemLift(@Nullable View view, boolean selected) {
            if (view == null) {
                return;
            }
            if (selected) {
                dragHoverScaledView = view;
                view.setPivotX(view.getWidth() * 0.5f);
                view.setPivotY(view.getHeight() * 0.5f);
                view.animate()
                        .scaleX(1.035f)
                        .scaleY(1.035f)
                        .translationY(-dp(1.5f))
                        .setDuration(160)
                        .setInterpolator(org.telegram.ui.Components.CubicBezierInterpolator.EASE_OUT_QUINT)
                        .start();
            } else {
                if (dragHoverScaledView == view) {
                    dragHoverScaledView = null;
                }
                view.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .translationY(0f)
                        .setDuration(180)
                        .setInterpolator(org.telegram.ui.Components.CubicBezierInterpolator.EASE_OUT_QUINT)
                        .start();
            }
        }

        /** Enables sliding finger across open menu items to glide the hover pill and select on release. */
        public void setDragSelectEnabled(boolean enabled) {
            dragSelectEnabled = enabled;
            applyCustomGlassHoverToTree(this, enabled);
        }

        private static final java.util.WeakHashMap<View, Drawable> savedGlassHoverBackgrounds = new java.util.WeakHashMap<>();
        private static final java.util.WeakHashMap<View, Drawable> savedGlassHoverForegrounds = new java.util.WeakHashMap<>();

        private static boolean isSelectorRippleDrawable(@Nullable Drawable d) {
            return d instanceof android.graphics.drawable.RippleDrawable
                    || d instanceof android.graphics.drawable.StateListDrawable;
        }

        private static void applyCustomGlassHoverToTree(@Nullable View root, boolean enabled) {
            if (root instanceof ActionBarMenuSubItem) {
                ((ActionBarMenuSubItem) root).setUseCustomGlassHover(enabled);
                return;
            }
            if (root != null && !(root instanceof ActionBarPopupWindowLayout) && !(root instanceof GapView)
                    && (root.hasOnClickListeners() || root.isClickable())) {
                if (enabled) {
                    final Drawable bg = root.getBackground();
                    if (isSelectorRippleDrawable(bg)) {
                        savedGlassHoverBackgrounds.put(root, bg);
                        root.setBackground(null);
                        root.setWillNotDraw(false); // a row that draws its own text goes blank without a background
                    }
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                        final Drawable fg = root.getForeground();
                        if (isSelectorRippleDrawable(fg)) {
                            savedGlassHoverForegrounds.put(root, fg);
                            root.setForeground(null);
                        }
                    }
                } else {
                    if (savedGlassHoverBackgrounds.containsKey(root)) {
                        root.setBackground(savedGlassHoverBackgrounds.remove(root));
                    }
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M && savedGlassHoverForegrounds.containsKey(root)) {
                        root.setForeground(savedGlassHoverForegrounds.remove(root));
                    }
                }
            }
            if (root instanceof ViewGroup) {
                final ViewGroup vg = (ViewGroup) root;
                for (int i = 0, count = vg.getChildCount(); i < count; i++) {
                    applyCustomGlassHoverToTree(vg.getChildAt(i), enabled);
                }
            }
        }

        /** Clears any active drag-hover highlight immediately without fading out. */
        public void resetDragHover() {
            updateDragHoverItemLift(dragHoverView, false);
            if (dragHoverScaledView != null) {
                dragHoverScaledView.animate().cancel();
                dragHoverScaledView.setScaleX(1f);
                dragHoverScaledView.setScaleY(1f);
                dragHoverScaledView.setTranslationY(0f);
                dragHoverScaledView = null;
            }
            dragHoverView = null;
            dragHoverAlpha = 0f;
            dragHoverHasRect = false;
            dragHoverLastTime = 0;
            dragHoverVelX = 0f;
            dragHoverVelY = 0f;
            resetIntraDrag(false);
            invalidateDragHover();
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            if (!dragSelectEnabled || getParent() instanceof PopupSwipeBackLayout) {
                return super.dispatchTouchEvent(ev);
            }
            final int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                resetIntraDrag(false);
                intraDragPointerId = ev.getPointerId(0);
                intraDownRawX = ev.getRawX();
                intraDownRawY = ev.getRawY();
                if (hasInteractiveTouchTarget(getVisiblePageRoot(), intraDownRawX, intraDownRawY)) {
                    intraDragBlocked = true;
                    return super.dispatchTouchEvent(ev);
                }
                final View pageRoot = getVisiblePageRoot();
                intraDownView = ActionBarMenuItem.findHoveredMenuChild(pageRoot, pageRoot, intraDownRawX, intraDownRawY, intraLocation);
                intraLastHapticView = intraDownView;
                if (intraDownView != null) {
                    setDragHoverView(intraDownView);
                }
                final boolean handled = super.dispatchTouchEvent(ev);
                return handled || isPointInsidePopupContent(ev.getX(), ev.getY());
            }
            if (intraDragBlocked) {
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    resetIntraDrag(false);
                }
                return super.dispatchTouchEvent(ev);
            }
            if (action == MotionEvent.ACTION_POINTER_UP && intraDragPointerId == ev.getPointerId(ev.getActionIndex())) {
                if (intraDragActive) {
                    resetIntraDrag(true);
                    return true;
                }
                resetIntraDrag(true);
                return super.dispatchTouchEvent(ev);
            }
            final int ptrIndex = intraDragPointerId != -1 ? ev.findPointerIndex(intraDragPointerId) : 0;
            final int safeIdx = ptrIndex >= 0 ? ptrIndex : 0;
            final float rawX = ev.getRawX() + (safeIdx > 0 ? ev.getX(safeIdx) - ev.getX(0) : 0f);
            final float rawY = ev.getRawY() + (safeIdx > 0 ? ev.getY(safeIdx) - ev.getY(0) : 0f);
            if (action == MotionEvent.ACTION_MOVE) {
                if (intraSwipeBackGesture) {
                    return super.dispatchTouchEvent(ev);
                }
                if (!intraDragActive) {
                    final float dx = rawX - intraDownRawX;
                    final float dy = rawY - intraDownRawY;
                    final float slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                    final boolean swipeBackForegroundOpen = swipeBackLayout != null && swipeBackLayout.isForegroundOpen();
                    if (swipeBackForegroundOpen && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.25f) {
                        intraSwipeBackGesture = true;
                        setDragHoverView(null);
                        return super.dispatchTouchEvent(ev);
                    }
                    if (canActivePageScrollVertically() && ev.getEventTime() - ev.getDownTime() < 220L) {
                        if (Math.abs(dy) > slop) {
                            intraDragBlocked = true;
                            setDragHoverView(null);
                        }
                        return super.dispatchTouchEvent(ev);
                    }
                    final View pageRoot = getVisiblePageRoot();
                    final View hit = ActionBarMenuItem.findHoveredMenuChild(pageRoot, pageRoot, rawX, rawY, intraLocation);
                    final boolean movedToAnotherRow = hit != null && hit != intraDownView;
                    final boolean movedPastSlop = Math.abs(dy) > slop * 0.6f
                            || (!swipeBackForegroundOpen && (dx * dx + dy * dy) > (slop * 0.75f) * (slop * 0.75f));
                    if (movedToAnotherRow || movedPastSlop) {
                        intraDragActive = true;
                        final ViewParent parent = getParent();
                        if (parent != null) {
                            parent.requestDisallowInterceptTouchEvent(true);
                        }
                        sendCancelToChildren(ev);
                        updateIntraDragHover(rawX, rawY, true);
                        return true;
                    }
                    return super.dispatchTouchEvent(ev);
                }
                updateIntraDragHover(rawX, rawY, true);
                return true;
            }
            if (action == MotionEvent.ACTION_UP) {
                if (intraSwipeBackGesture) {
                    resetIntraDrag(false);
                    return super.dispatchTouchEvent(ev);
                }
                if (intraDragActive) {
                    updateIntraDragHover(rawX, rawY, false);
                    final View selected = intraHoveredView;
                    resetIntraDrag(true);
                    if (selected != null) {
                        selected.performClick();
                        if (selected.getTag() instanceof ActionRow.ActionItem) {
                            dismissOwnerMenu();
                        }
                    } else if (app.exteraless.chats.ChatsConfig.dismissMenuOnDragOut()
                            && !isPointInsideVisiblePage(rawX, rawY)) {
                        dismissOwnerMenu();
                    }
                    return true;
                }
                setDragHoverView(null);
                resetIntraDrag(false);
                return super.dispatchTouchEvent(ev);
            }
            if (action == MotionEvent.ACTION_CANCEL) {
                resetIntraDrag(true);
            }
            return super.dispatchTouchEvent(ev);
        }

        private void resetIntraDrag(boolean clearVisualHover) {
            intraDragActive = false;
            intraDragBlocked = false;
            intraSwipeBackGesture = false;
            intraDragPointerId = -1;
            intraDownView = null;
            intraLastHapticView = null;
            ActionBarMenuItem.clearHoverSelection(intraHoveredView);
            intraHoveredView = null;
            if (clearVisualHover) {
                setDragHoverView(null);
            }
        }

        private void updateIntraDragHover(float screenX, float screenY, boolean allowHaptic) {
            final View pageRoot = getVisiblePageRoot();
            final View hit = ActionBarMenuItem.findHoveredMenuChild(pageRoot, pageRoot, screenX, screenY, intraLocation);
            final View oldSelected = intraHoveredView;
            intraHoveredView = hit;
            ActionBarMenuItem.applyHoverSelection(oldSelected, hit, screenX, screenY, intraLocation);
            if (allowHaptic && hit != null && hit != intraLastHapticView) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            if (hit != null) {
                intraLastHapticView = hit;
            }
            setDragHoverView(hit);
        }

        private void sendCancelToChildren(MotionEvent source) {
            final MotionEvent cancel = MotionEvent.obtain(source);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
        }

        private void dismissOwnerMenu() {
            if (getParent() instanceof SimpleActionBarMenuOverlay) {
                ((SimpleActionBarMenuOverlay) getParent()).close(true);
            } else if (window != null) {
                window.dismiss(true);
            }
        }

        private boolean isPointInsideVisiblePage(float screenX, float screenY) {
            final View pageRoot = getVisiblePageRoot();
            if (pageRoot == null || !pageRoot.isShown()) {
                return false;
            }
            pageRoot.getLocationOnScreen(intraLocation);
            return screenX >= intraLocation[0] && screenX < intraLocation[0] + pageRoot.getWidth()
                    && screenY >= intraLocation[1] && screenY < intraLocation[1] + pageRoot.getHeight();
        }

        private boolean canActivePageScrollVertically() {
            final ScrollView activeScroll = findFirstScrollView(getVisiblePageRoot());
            if (activeScroll != null) {
                return activeScroll.canScrollVertically(-1) || activeScroll.canScrollVertically(1);
            }
            return scrollView != null && (scrollView.canScrollVertically(-1) || scrollView.canScrollVertically(1));
        }

        @Nullable
        private static ScrollView findFirstScrollView(@Nullable View root) {
            if (root instanceof ScrollView) {
                return (ScrollView) root;
            }
            if (root instanceof ViewGroup) {
                final ViewGroup vg = (ViewGroup) root;
                for (int i = 0, count = vg.getChildCount(); i < count; i++) {
                    final ScrollView found = findFirstScrollView(vg.getChildAt(i));
                    if (found != null) {
                        return found;
                    }
                }
            }
            return null;
        }

        private boolean hasInteractiveTouchTarget(@Nullable View root, float screenX, float screenY) {
            if (root == null || root.getVisibility() != VISIBLE || !root.isShown()) {
                return false;
            }
            root.getLocationOnScreen(intraLocation);
            if (screenX < intraLocation[0] || screenX >= intraLocation[0] + root.getWidth()
                    || screenY < intraLocation[1] || screenY >= intraLocation[1] + root.getHeight()) {
                return false;
            }
            if (root instanceof PopupSwipeBackLayout) {
                return hasInteractiveTouchTarget(((PopupSwipeBackLayout) root).getVisiblePageView(), screenX, screenY);
            }
            if (root instanceof AbsSeekBar || root instanceof EditText || root instanceof HorizontalScrollView
                    || root.canScrollHorizontally(-1) || root.canScrollHorizontally(1)
                    || root.getClass().getSimpleName().contains("SeekBar")) {
                return true;
            }
            if (root instanceof ViewGroup) {
                final ViewGroup vg = (ViewGroup) root;
                for (int i = vg.getChildCount() - 1; i >= 0; i--) {
                    if (hasInteractiveTouchTarget(vg.getChildAt(i), screenX, screenY)) {
                        return true;
                    }
                }
            }
            return false;
        }

        private boolean isPointInsidePopupContent(float x, float y) {
            if (backgroundDrawable != null && !backgroundDrawable.getBounds().isEmpty()) {
                return backgroundDrawable.getBounds().contains((int) x, (int) y);
            }
            return x >= 0f && x < getWidth() * backScaleX && y >= 0f && y < getHeight() * backScaleY;
        }

        /**
         * Returns the active root page view inside this popup (foreground swipe-back page if open).
         */
        public View getVisiblePageRoot() {
            if (swipeBackLayout != null) {
                return swipeBackLayout.getVisiblePageView();
            }
            return this;
        }

        private void invalidateDragHover() {
            invalidate();
            if (getParent() instanceof View) {
                ((View) getParent()).invalidate();
            }
        }

        private boolean computeDescendantRect(@Nullable View child, @NonNull RectF out) {
            if (child == null || child.getWidth() <= 0 || child.getHeight() <= 0 || !child.isShown()) {
                return false;
            }
            float x = 0f;
            float y = 0f;
            View cur = child;
            while (cur != null && cur != this) {
                x += cur.getX();
                y += cur.getY();
                if (cur.getParent() instanceof View) {
                    final View p = (View) cur.getParent();
                    x -= p.getScrollX();
                    y -= p.getScrollY();
                    cur = p;
                } else {
                    return false;
                }
            }
            if (cur != this) {
                return false;
            }
            out.set(x, y, x + child.getWidth(), y + child.getHeight());
            return true;
        }

        private void drawDragHoverHighlight(@NonNull Canvas canvas) {
            final boolean hasTarget = dragHoverView != null && computeDescendantRect(dragHoverView, dragHoverTargetRect);
            final float targetAlpha = hasTarget ? 1f : 0f;
            final long now = AnimationUtils.currentAnimationTimeMillis();
            final float dt = dragHoverLastTime == 0 ? 0.016f : Math.min(0.05f, Math.max(0.001f, (now - dragHoverLastTime) / 1000f));
            dragHoverLastTime = now;

            boolean needMore = false;
            if (Math.abs(targetAlpha - dragHoverAlpha) > 0.004f) {
                final float kAlpha = Math.min(1f, dt * 20f);
                dragHoverAlpha += (targetAlpha - dragHoverAlpha) * kAlpha;
                needMore = true;
            } else {
                dragHoverAlpha = targetAlpha;
            }

            if (hasTarget) {
                if (!dragHoverHasRect) {
                    dragHoverCurrentRect.set(dragHoverTargetRect);
                    dragHoverSizeW = dragHoverTargetRect.width();
                    dragHoverSizeH = dragHoverTargetRect.height();
                    dragHoverVelX = 0f;
                    dragHoverVelY = 0f;
                    dragHoverHasRect = true;
                } else {
                    final float targetCx = dragHoverTargetRect.centerX();
                    final float targetCy = dragHoverTargetRect.centerY();
                    final float targetW = dragHoverTargetRect.width();
                    final float targetH = dragHoverTargetRect.height();
                    final float currentCx = dragHoverCurrentRect.centerX();
                    final float currentCy = dragHoverCurrentRect.centerY();

                    final float stiffness = 380f;
                    final float damping = 24f;
                    final float ax = (targetCx - currentCx) * stiffness - dragHoverVelX * damping;
                    final float ay = (targetCy - currentCy) * stiffness - dragHoverVelY * damping;
                    dragHoverVelX += ax * dt;
                    dragHoverVelY += ay * dt;
                    float newCx = currentCx + dragHoverVelX * dt;
                    float newCy = currentCy + dragHoverVelY * dt;

                    final float kSize = Math.min(1f, dt * 22f);
                    dragHoverSizeW += (targetW - dragHoverSizeW) * kSize;
                    dragHoverSizeH += (targetH - dragHoverSizeH) * kSize;

                    final boolean settled = Math.abs(targetCx - newCx) < 0.4f
                            && Math.abs(targetCy - newCy) < 0.4f
                            && Math.abs(dragHoverVelX) < 8f
                            && Math.abs(dragHoverVelY) < 8f
                            && Math.abs(targetW - dragHoverSizeW) < 0.5f
                            && Math.abs(targetH - dragHoverSizeH) < 0.5f;
                    if (settled) {
                        dragHoverCurrentRect.set(dragHoverTargetRect);
                        dragHoverSizeW = targetW;
                        dragHoverSizeH = targetH;
                        dragHoverVelX = 0f;
                        dragHoverVelY = 0f;
                    } else {
                        dragHoverCurrentRect.set(
                                newCx - dragHoverSizeW * 0.5f,
                                newCy - dragHoverSizeH * 0.5f,
                                newCx + dragHoverSizeW * 0.5f,
                                newCy + dragHoverSizeH * 0.5f);
                        needMore = true;
                    }
                }
            }

            if (dragHoverAlpha <= 0.004f || !dragHoverHasRect) {
                if (dragHoverAlpha <= 0.004f && !hasTarget) {
                    dragHoverHasRect = false;
                    dragHoverVelX = 0f;
                    dragHoverVelY = 0f;
                }
                if (needMore) {
                    invalidateDragHover();
                }
                return;
            }

            final boolean compact = dragHoverCurrentRect.width() < getWidth() * 0.55f;
            final float hInset = compact ? -dp(3) : dp(6);
            final float vInset = compact ? -dp(2) : dp(1.5f);
            dragHoverDrawRect.set(
                    dragHoverCurrentRect.left + hInset,
                    dragHoverCurrentRect.top + vInset,
                    dragHoverCurrentRect.right - hInset,
                    dragHoverCurrentRect.bottom - vInset
            );
            final float glideDeltaY = dragHoverView != null
                    ? Math.abs(dragHoverTargetRect.centerY() - dragHoverCurrentRect.centerY()) : 0f;
            final float normVelY = Math.max(-1f, Math.min(1f, dragHoverVelY / Math.max(dp(900), 1f)));
            final float normVelX = Math.max(-1f, Math.min(1f, dragHoverVelX / Math.max(dp(900), 1f)));
            final float stretchY = Math.min(0.20f, Math.abs(normVelY) * 0.16f + glideDeltaY / Math.max(dp(150), 1f) * 0.08f);
            final float stretchX = Math.min(0.16f, Math.abs(normVelX) * 0.14f);
            final float scale = 0.94f + 0.06f * dragHoverAlpha;
            final float cx = dragHoverDrawRect.centerX();
            final float cy = dragHoverDrawRect.centerY();
            final float hw = dragHoverDrawRect.width() * 0.5f * scale * (1f + stretchX - stretchY * 0.22f);
            final float hh = dragHoverDrawRect.height() * 0.5f * scale * (1f + stretchY - stretchX * 0.22f);
            dragHoverDrawRect.set(cx - hw, cy - hh, cx + hw, cy + hh);
            final float radius = compact
                    ? Math.min(dragHoverDrawRect.width(), dragHoverDrawRect.height()) * 0.5f
                    : Math.min(backgroundDrawable == null ? dp(17) : dp(14), dragHoverDrawRect.height() * 0.5f);

            final int textColor = Theme.getColor(Theme.key_actionBarDefaultSubmenuItem, resourcesProvider);
            final boolean isDark = ColorUtils.calculateLuminance(textColor) > 0.45;
            if (isDark) {
                dragHoverFillColors[0] = ColorUtils.setAlphaComponent(0xFFFFFFFF, Math.round(0x2E * dragHoverAlpha));
                dragHoverFillColors[1] = ColorUtils.setAlphaComponent(0xFFFFFFFF, Math.round(0x1B * dragHoverAlpha));
                dragHoverFillColors[2] = ColorUtils.setAlphaComponent(0xFFFFFFFF, Math.round(0x10 * dragHoverAlpha));
                dragHoverStrokeColors[0] = ColorUtils.setAlphaComponent(0xFFFFFFFF, Math.round(0x4A * dragHoverAlpha));
                dragHoverStrokeColors[1] = ColorUtils.setAlphaComponent(0xFFFFFFFF, Math.round(0x16 * dragHoverAlpha));
                dragHoverStrokeColors[2] = ColorUtils.setAlphaComponent(0xFFFFFFFF, Math.round(0x06 * dragHoverAlpha));
                dragHoverStrokeColors[3] = ColorUtils.setAlphaComponent(0xFFFFFFFF, Math.round(0x22 * dragHoverAlpha));
            } else {
                dragHoverFillColors[0] = ColorUtils.setAlphaComponent(0xFFFFFFFF, Math.round(0x40 * dragHoverAlpha));
                dragHoverFillColors[1] = ColorUtils.setAlphaComponent(0xFF000000, Math.round(0x0D * dragHoverAlpha));
                dragHoverFillColors[2] = ColorUtils.setAlphaComponent(0xFF000000, Math.round(0x13 * dragHoverAlpha));
                dragHoverStrokeColors[0] = ColorUtils.setAlphaComponent(0xFFFFFFFF, Math.round(0x88 * dragHoverAlpha));
                dragHoverStrokeColors[1] = ColorUtils.setAlphaComponent(0xFF000000, Math.round(0x12 * dragHoverAlpha));
                dragHoverStrokeColors[2] = ColorUtils.setAlphaComponent(0xFF000000, Math.round(0x07 * dragHoverAlpha));
                dragHoverStrokeColors[3] = ColorUtils.setAlphaComponent(0xFFFFFFFF, Math.round(0x38 * dragHoverAlpha));
            }
            dragHoverFillPaint.setColor(0xFFFFFFFF);
            dragHoverFillPaint.setShader(new LinearGradient(
                    dragHoverDrawRect.left, dragHoverDrawRect.top,
                    dragHoverDrawRect.right, dragHoverDrawRect.bottom,
                    dragHoverFillColors, dragHoverFillPos, Shader.TileMode.CLAMP));
            dragHoverStrokePaint.setColor(0xFFFFFFFF);
            dragHoverStrokePaint.setShader(new LinearGradient(
                    dragHoverDrawRect.left, dragHoverDrawRect.top,
                    dragHoverDrawRect.right, dragHoverDrawRect.bottom,
                    dragHoverStrokeColors, dragHoverStrokePos, Shader.TileMode.CLAMP));

            final int save = canvas.save();
            final float clipLeft = backgroundDrawable != null ? getPaddingLeft() : 0f;
            final float clipTop = backgroundDrawable != null ? getPaddingTop() : 0f;
            final float clipRight = getWidth() * backScaleX - (backgroundDrawable != null ? getPaddingRight() : 0f);
            final float clipBottom = getHeight() * backScaleY - (backgroundDrawable != null ? getPaddingBottom() : 0f);
            dragHoverClipRect.set(clipLeft, clipTop, Math.max(clipLeft, clipRight), Math.max(clipTop, clipBottom));
            dragHoverClipPath.rewind();
            final float clipRadius = backgroundDrawable == null ? dp(22) : dp(12);
            dragHoverClipPath.addRoundRect(dragHoverClipRect, clipRadius, clipRadius, Path.Direction.CW);
            canvas.clipPath(dragHoverClipPath);
            canvas.drawRoundRect(dragHoverDrawRect, radius, radius, dragHoverFillPaint);
            canvas.drawRoundRect(dragHoverDrawRect, radius, radius, dragHoverStrokePaint);
            canvas.restoreToCount(save);

            if (needMore) {
                invalidateDragHover();
            }
        }

        public Drawable getBackgroundDrawable() {
            return backgroundDrawable;
        }

        public int getItemsCount() {
            return linearLayout.getChildCount();
        }

        public View getItemAt(int index) {
            return linearLayout.getChildAt(index);
        }

        public void scrollToTop() {
            if (scrollView != null) {
                scrollView.scrollTo(0, 0);
            }
        }

        public void setupRadialSelectors(int color) {
            int count = linearLayout.getChildCount();
            for (int a = 0; a < count; a++) {
                View child = linearLayout.getChildAt(a);
                child.setBackground(Theme.createRadSelectorDrawable(color, a == 0 ? 6 : 0, a == count - 1 ? 6 : 0));
            }
        }

        public void updateRadialSelectors() {
            int count = linearLayout.getChildCount();
            View firstVisible = null;
            View lastVisible = null;
            for (int a = 0; a < count; a++) {
                View child = linearLayout.getChildAt(a);
                if (child.getVisibility() != View.VISIBLE || (child instanceof GapView && ((GapView) child).isCollapsedForGlass())) {
                    continue;
                }
                if (firstVisible == null) {
                    firstVisible = child;
                }
                lastVisible = child;
            }

            boolean prevGap = false;
            for (int a = 0; a < count; a++) {
                View child = linearLayout.getChildAt(a);
                if (child.getVisibility() != View.VISIBLE || (child instanceof GapView && ((GapView) child).isCollapsedForGlass())) {
                    continue;
                }
                Object tag = child.getTag(R.id.object_tag);
                if (child instanceof ActionBarMenuSubItem) {
                    ((ActionBarMenuSubItem) child).updateSelectorBackground(child == firstVisible || prevGap, child == lastVisible);
                }
                if (tag != null) {
                    prevGap = true;
                } else {
                    prevGap = false;
                }
            }
        }

        protected int getThemedColor(int key) {
            return Theme.getColor(key, resourcesProvider);
        }

        public void setOnSizeChangedListener(ActionBarPopupWindow.onSizeChangedListener onSizeChangedListener) {
            this.onSizeChangedListener = onSizeChangedListener;
        }

        public int getVisibleHeight() {
            return (int) (getMeasuredHeight() * backScaleY);
        }

        public void setTopView(View topView) {
            this.topView = topView;
        }

        public void setSwipeBackForegroundColor(int color) {
            getSwipeBack().setForegroundColor(color);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            if (swipeBackLayout != null) {
                swipeBackLayout.invalidateTransforms(!startAnimationPending);
            }
        }

        public void setParentWindow(ActionBarPopupWindow popupWindow) {
            window = popupWindow;
        }

        public void setReactionsTransitionProgress(float transitionEnterProgress) {
            this.reactionsEnterProgress = transitionEnterProgress;
            invalidate();
        }

        @Override
        protected void onDetachedFromWindow() {
            resetDragHover();
            if (observedSubScrollView != null && observedSubScrollView.getViewTreeObserver().isAlive()) {
                observedSubScrollView.getViewTreeObserver().removeOnScrollChangedListener(subScrollListener);
            }
            observedSubScrollView = null;
            super.onDetachedFromWindow();
        }
    }

    public ActionBarPopupWindow() {
        super();
        init();
    }

    public ActionBarPopupWindow(Context context) {
        super(context);
        init();
    }

    public ActionBarPopupWindow(int width, int height) {
        super(width, height);
        init();
    }

    public ActionBarPopupWindow(View contentView) {
        super(contentView);
        init();
    }

    public ActionBarPopupWindow(View contentView, int width, int height, boolean focusable) {
        super(contentView, width, height, focusable);
        init();
    }

    public ActionBarPopupWindow(View contentView, int width, int height) {
        super(contentView, width, height);
        init();
    }

    public void setAnimationEnabled(boolean value) {
        animationEnabled = value;
    }

    @SuppressWarnings("PrivateAPI")
    public void setLayoutInScreen(boolean value) {
        try {
            if (layoutInScreenMethod == null) {
                layoutInScreenMethod = PopupWindow.class.getDeclaredMethod("setLayoutInScreenEnabled", boolean.class);
                layoutInScreenMethod.setAccessible(true);
            }
            layoutInScreenMethod.invoke(this, true);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private void init() {
        View contentView = getContentView();
        if (contentView instanceof ActionBarPopupWindowLayout && ((ActionBarPopupWindowLayout) contentView).getSwipeBack() != null) {
            setTouchInterceptor((v, e) -> {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    Drawable backgroundDrawable = ((ActionBarPopupWindowLayout) contentView).getBackgroundDrawable();
                    AndroidUtilities.rectTmp.set(backgroundDrawable.getBounds());
                    AndroidUtilities.rectTmp.offset(contentView.getX(), contentView.getY());
                    if (!AndroidUtilities.rectTmp.contains(e.getX(), e.getY())) {
                        dismiss();
                        return true;
                    }
                }
                return false;
            });
        }
        if (superListenerField != null) {
            try {
                mSuperScrollListener = (ViewTreeObserver.OnScrollChangedListener) superListenerField.get(this);
                superListenerField.set(this, NOP);
            } catch (Exception e) {
                mSuperScrollListener = null;
            }
        }
    }

    public void setDismissAnimationDuration(int value) {
        dismissAnimationDuration = value;
    }

    private void unregisterListener() {
        if (mSuperScrollListener != null && mViewTreeObserver != null) {
            if (mViewTreeObserver.isAlive()) {
                mViewTreeObserver.removeOnScrollChangedListener(mSuperScrollListener);
            }
            mViewTreeObserver = null;
        }
    }

    private void registerListener(View anchor) {
        if (mSuperScrollListener != null) {
            ViewTreeObserver vto = (anchor.getWindowToken() != null) ? anchor.getViewTreeObserver() : null;
            if (vto != mViewTreeObserver) {
                if (mViewTreeObserver != null && mViewTreeObserver.isAlive()) {
                    mViewTreeObserver.removeOnScrollChangedListener(mSuperScrollListener);
                }
                if ((mViewTreeObserver = vto) != null) {
                    vto.addOnScrollChangedListener(mSuperScrollListener);
                }
            }
        }
    }

    public void dimBehind() {
        dimBehind(0.2f);
    }

    public void dimBehind(float amount) {
        View container = getContentView().getRootView();
        Context context = getContentView().getContext();
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        WindowManager.LayoutParams p = (WindowManager.LayoutParams) container.getLayoutParams();
        p.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
        p.dimAmount = amount;
        wm.updateViewLayout(container, p);
    }

    public void setFocusableFlag(boolean enable) {
        View container = getContentView().getRootView();
        Context context = getContentView().getContext();
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        WindowManager.LayoutParams p = (WindowManager.LayoutParams) container.getLayoutParams();

        if (p != null) {
            if (enable) {
                p.flags |= WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
            } else {
                p.flags &= ~WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
            }
            wm.updateViewLayout(container, p);
        }
    }

    private void dismissDim() {
        View container = getContentView().getRootView();
        Context context = getContentView().getContext();
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);

        if (container.getLayoutParams() == null || !(container.getLayoutParams() instanceof WindowManager.LayoutParams)) {
            return;
        }
        WindowManager.LayoutParams p = (WindowManager.LayoutParams) container.getLayoutParams();
        try {
            if ((p.flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND) != 0) {
                p.flags &= ~WindowManager.LayoutParams.FLAG_DIM_BEHIND;
                p.dimAmount = 0.0f;
                wm.updateViewLayout(container, p);
            }
        } catch (Exception e) {

        }
    }

    @Override
    public void showAsDropDown(View anchor, int xoff, int yoff) {
        try {
            super.showAsDropDown(anchor, xoff, yoff);
            registerListener(anchor);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static float iosMenuSpring(float t) {
        if (t >= 1f) {
            return 1f;
        }
        t = Math.max(0f, t);
        return (float) (1.0 - Math.exp(-4.6 * t) * (Math.cos(6.0 * t) + 0.25 * Math.sin(6.0 * t)));
    }

    private static ValueAnimator createGlassMenuSpringAnimator(ActionBarPopupWindowLayout content) {
        ValueAnimator glassAnim = ValueAnimator.ofFloat(0f, 1f);
        glassAnim.setInterpolator(new android.view.animation.LinearInterpolator());
        glassAnim.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            float s = iosMenuSpring(t);
            content.setScaleX(0.48f + 0.52f * s);
            content.setScaleY(0.42f + 0.58f * s);
            float alpha = Math.min(1f, t * t * 1.35f);
            content.setAlpha(alpha);
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                float blur = dp(14) * (1f - t) * (1f - t);
                content.setRenderEffect(blur > 0.5f
                        ? android.graphics.RenderEffect.createBlurEffect(blur, blur, android.graphics.Shader.TileMode.CLAMP)
                        : null);
            }
        });
        AnimatorListenerAdapter reset = new AnimatorListenerAdapter() {
            private void clear() {
                content.setScaleX(1f);
                content.setScaleY(1f);
                content.setAlpha(1f);
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    content.setRenderEffect(null);
                }
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                clear();
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                clear();
            }
        };
        glassAnim.addListener(reset);
        return glassAnim;
    }

    public static AnimatorSet startAnimation(ActionBarPopupWindowLayout content) {
        content.startAnimationPending = true;
        content.setTranslationY(0);
        final boolean glassMotion = app.exteraless.appearance.LiquidGlassTuning.motionEnabled();
        content.setAlpha(glassMotion ? 0.0f : 1.0f);
        content.setPivotX(org.telegram.messenger.LocaleController.isRTL ? 0 : content.getMeasuredWidth());
        content.setPivotY(content.shownFromBottom ? content.getMeasuredHeight() : 0);
        final int count = content.getItemsCount();
        content.positions.clear();
        int visibleCount = 0;
        for (int a = 0; a < count; a++) {
            View child = content.getItemAt(a);
            if (child instanceof GapView) {
                continue;
            }
            child.setAlpha(0.0f);
            if (child.getVisibility() != View.VISIBLE) {
                continue;
            }
            content.positions.put(child, visibleCount);
            visibleCount++;
        }
        if (content.shownFromBottom) {
            content.lastStartedChild = count - 1;
        } else {
            content.lastStartedChild = 0;
        }
        float finalScaleY = 1f;
        if (content.getSwipeBack() != null) {
            content.getSwipeBack().invalidateTransforms();
            finalScaleY = content.backScaleY;
        }
        AnimatorSet windowAnimatorSet = new AnimatorSet();
        ValueAnimator childtranslations = ValueAnimator.ofFloat(0, 1);
        childtranslations.addUpdateListener(anm -> {
            final int count2 = content.getItemsCount();
            final float t = (float) anm.getAnimatedValue();
            for (int a = 0; a < count2; a++) {
                View child = content.getItemAt(a);
                if (child instanceof GapView) {
                    continue;
                }
                float at = AndroidUtilities.cascade(t, content.shownFromBottom ? count2 - 1 - a : a, count2, 4);
                child.setTranslationY((1f - at) * dp(-6));
                child.setAlpha(at * (child.isEnabled() ? 1f : 0.5f));
            }
        });
        content.updateAnimation = false;
        content.clipChildren = true;
        ObjectAnimator backScaleAnim = ObjectAnimator.ofFloat(content, "backScaleY", 0.0f, finalScaleY);
        ObjectAnimator backAlphaAnim = ObjectAnimator.ofInt(content, "backAlpha", 0, 255);
        if (glassMotion) {
            backScaleAnim.setInterpolator(org.telegram.ui.Components.CubicBezierInterpolator.EASE_OUT_QUINT);
            backAlphaAnim.setInterpolator(org.telegram.ui.Components.CubicBezierInterpolator.EASE_OUT_QUINT);
            childtranslations.setInterpolator(org.telegram.ui.Components.CubicBezierInterpolator.EASE_OUT_QUINT);
            windowAnimatorSet.playTogether(
                    backScaleAnim,
                    backAlphaAnim,
                    childtranslations,
                    createGlassMenuSpringAnimator(content)
            );
            windowAnimatorSet.setDuration(Math.max(430, 300 + 22 * visibleCount));
        } else {
            windowAnimatorSet.playTogether(
                    backScaleAnim,
                    backAlphaAnim,
                    childtranslations
            );
            windowAnimatorSet.setDuration(220 + 22 * visibleCount);
            windowAnimatorSet.setInterpolator(org.telegram.ui.Components.CubicBezierInterpolator.EASE_OUT_QUINT);
        }
        windowAnimatorSet.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                content.startAnimationPending = false;
                int count = content.getItemsCount();
                for (int a = 0; a < count; a++) {
                    View child = content.getItemAt(a);
                    if (child instanceof GapView) {
                        continue;
                    }
                    child.setTranslationY(0);
                    child.setAlpha(child.isEnabled() ? 1f : 0.5f);
                }
            }
        });
        windowAnimatorSet.start();
        return windowAnimatorSet;
    }

    public void startAnimation() {
        startAnimation(false);
    }

    public void startAnimation(boolean fromStickersAlert) {
        if (animationEnabled) {
            if (windowAnimatorSet != null) {
                return;
            }

            ViewGroup viewGroup = (ViewGroup) getContentView();
            ActionBarPopupWindowLayout content = null;
            if (viewGroup instanceof ActionBarPopupWindowLayout) {
                content = (ActionBarPopupWindowLayout) viewGroup;
                content.startAnimationPending = true;
            } else {
                for (int i = 0; i < viewGroup.getChildCount(); i++) {
                    if (viewGroup.getChildAt(i) instanceof ActionBarPopupWindowLayout) {
                        content = (ActionBarPopupWindowLayout) viewGroup.getChildAt(i);
                        content.startAnimationPending = true;
                    }
                }
            }
            final boolean glassMotion = app.exteraless.appearance.LiquidGlassTuning.motionEnabled();
            content.setTranslationY(0);
            content.setAlpha(glassMotion ? 0.0f : 1.0f);
            content.setPivotX(org.telegram.messenger.LocaleController.isRTL ? 0 : content.getMeasuredWidth());
            content.setPivotY(content.shownFromBottom ? content.getMeasuredHeight() : 0);
            int count = content.getItemsCount();
            if (count > 100) {
                int height = AndroidUtilities.displayMetrics.heightPixels;
                int item = content.getItemAt(0).getMeasuredHeight();
                if (item > 0) {
                    int maxItems = height / item;
                    if (count > maxItems) {
                        count = maxItems;
                    }
                }
            }
            content.positions.clear();
            int visibleCount = 0;
            for (int a = 0; a < count; a++) {
                View child = content.getItemAt(a);
                child.setAlpha(0.0f);
                if (child.getVisibility() != View.VISIBLE) {
                    continue;
                }
                content.positions.put(child, visibleCount);
                visibleCount++;
            }
            if (content.shownFromBottom) {
                content.lastStartedChild = count - 1;
            } else {
                content.lastStartedChild = 0;
            }
            float finalScaleY = 1f;
            if (content.getSwipeBack() != null) {
                content.getSwipeBack().invalidateTransforms();
                if (!fromStickersAlert) {
                    finalScaleY = content.backScaleY;
                }
            }
            windowAnimatorSet = new AnimatorSet();
            ObjectAnimator backScaleAnim = ObjectAnimator.ofFloat(content, "backScaleY", 0.0f, finalScaleY);
            ObjectAnimator backAlphaAnim = ObjectAnimator.ofInt(content, "backAlpha", 0, 255);
            if (glassMotion) {
                backScaleAnim.setInterpolator(org.telegram.ui.Components.CubicBezierInterpolator.EASE_OUT_QUINT);
                backAlphaAnim.setInterpolator(org.telegram.ui.Components.CubicBezierInterpolator.EASE_OUT_QUINT);
                windowAnimatorSet.playTogether(
                        backScaleAnim,
                        backAlphaAnim,
                        createGlassMenuSpringAnimator(content)
                );
                windowAnimatorSet.setDuration(Math.max(430, 300 + 22 * visibleCount));
            } else {
                windowAnimatorSet.playTogether(backScaleAnim, backAlphaAnim);
                windowAnimatorSet.setDuration(220 + 22 * visibleCount);
                windowAnimatorSet.setInterpolator(org.telegram.ui.Components.CubicBezierInterpolator.EASE_OUT_QUINT);
            }
            windowAnimatorSet.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    windowAnimatorSet = null;
                    ViewGroup viewGroup = (ViewGroup) getContentView();
                    ActionBarPopupWindowLayout content = null;
                    if (viewGroup instanceof ActionBarPopupWindowLayout) {
                        content = (ActionBarPopupWindowLayout) viewGroup;
                        content.startAnimationPending = false;
                    } else {
                        for (int i = 0; i < viewGroup.getChildCount(); i++) {
                            if (viewGroup.getChildAt(i) instanceof ActionBarPopupWindowLayout) {
                                content = (ActionBarPopupWindowLayout) viewGroup.getChildAt(i);
                                content.startAnimationPending = false;
                            }
                        }
                    }
                    int count = content.getItemsCount();
                    for (int a = 0; a < count; a++) {
                        View child = content.getItemAt(a);
                        if (child instanceof GapView) {
                            continue;
                        }
                        child.setAlpha(child.isEnabled() ? 1f : 0.5f);
                    }
                }
            });
            windowAnimatorSet.start();
        }
    }

    @Override
    public void update(View anchor, int xoff, int yoff, int width, int height) {
        super.update(anchor, xoff, yoff, width, height);
        registerListener(anchor);
    }

    @Override
    public void update(View anchor, int width, int height) {
        super.update(anchor, width, height);
        registerListener(anchor);
    }

    @Override
    public void showAtLocation(View parent, int gravity, int x, int y) {
        super.showAtLocation(parent, gravity, x, y);
        unregisterListener();
    }

    @Override
    public void dismiss() {
        dismiss(true);
    }

    public void setPauseNotifications(boolean value) {
        pauseNotifications = value;
    }

    public void dismiss(boolean animated) {
        setFocusable(false);
        dismissDim();
        if (windowAnimatorSet != null) {
            if (animated && isClosingAnimated) {
                return;
            }
            windowAnimatorSet.cancel();
            windowAnimatorSet = null;
        }
        isClosingAnimated = false;
        if (animationEnabled && animated) {
            isClosingAnimated = true;
            ViewGroup viewGroup = (ViewGroup) getContentView();
            ActionBarPopupWindowLayout content = null;
            for (int i = 0; i < viewGroup.getChildCount(); i++) {
                if (viewGroup.getChildAt(i) instanceof ActionBarPopupWindowLayout) {
                    content = (ActionBarPopupWindowLayout) viewGroup.getChildAt(i);
                }
            }
            if (content != null) {
                if (content.itemAnimators != null && !content.itemAnimators.isEmpty()) {
                    for (int a = 0, N = content.itemAnimators.size(); a < N; a++) {
                        AnimatorSet animatorSet = content.itemAnimators.get(a);
                        animatorSet.removeAllListeners();
                        animatorSet.cancel();
                    }
                    content.itemAnimators.clear();
                }
            }
            windowAnimatorSet = new AnimatorSet();
            final boolean iosMotion = app.exteraless.appearance.LiquidGlassTuning.motionEnabled();
            final boolean jellyDismiss = app.exteraless.appearance.AppearanceConfig.isJellyAnimations()
                    && !app.exteraless.appearance.M3SurfaceHelper.isMaterial3OpaqueChrome();
            if (outEmptyTime > 0) {
                windowAnimatorSet.playTogether(ValueAnimator.ofFloat(0, 1f));
                windowAnimatorSet.setDuration(outEmptyTime);
            } else if (iosMotion) {
                final boolean composite = content != null && content != viewGroup;
                if (composite) {
                    windowAnimatorSet.playTogether(
                            ObjectAnimator.ofFloat(content, View.SCALE_X, 0.84f),
                            ObjectAnimator.ofFloat(content, View.SCALE_Y, 0.80f),
                            ObjectAnimator.ofFloat(content, View.ALPHA, 0.0f),
                            ObjectAnimator.ofFloat(viewGroup, View.ALPHA, 0.0f));
                } else {
                    if (!scaleOut && viewGroup.getHeight() > 0 && viewGroup.getPivotX() == 0f && viewGroup.getPivotY() == 0f) {
                        viewGroup.setPivotX(viewGroup.getWidth() * (org.telegram.messenger.LocaleController.isRTL ? 0.15f : 0.85f));
                        viewGroup.setPivotY(content != null && content.shownFromBottom ? viewGroup.getHeight() : 0f);
                    }
                    if (android.os.Build.VERSION.SDK_INT >= 31) {
                        ValueAnimator blurOut = ValueAnimator.ofFloat(0f, 1f);
                        blurOut.addUpdateListener(a -> {
                            float v = (float) a.getAnimatedValue();
                            float r = dp(5) * v * v;
                            viewGroup.setRenderEffect(r > 0.5f
                                    ? android.graphics.RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP)
                                    : null);
                        });
                        windowAnimatorSet.playTogether(
                                ObjectAnimator.ofFloat(viewGroup, View.SCALE_X, 0.82f),
                                ObjectAnimator.ofFloat(viewGroup, View.SCALE_Y, 0.78f),
                                ObjectAnimator.ofFloat(viewGroup, View.ALPHA, 0.0f),
                                blurOut);
                    } else {
                        windowAnimatorSet.playTogether(
                                ObjectAnimator.ofFloat(viewGroup, View.SCALE_X, 0.82f),
                                ObjectAnimator.ofFloat(viewGroup, View.SCALE_Y, 0.78f),
                                ObjectAnimator.ofFloat(viewGroup, View.ALPHA, 0.0f));
                    }
                }
                windowAnimatorSet.setInterpolator(org.telegram.ui.Components.CubicBezierInterpolator.EASE_OUT_QUINT);
                windowAnimatorSet.setDuration(190);
            } else if (scaleOut) {
                if (jellyDismiss) {
                    windowAnimatorSet.playTogether(
                            ObjectAnimator.ofFloat(viewGroup, View.SCALE_Y, 0.84f),
                            ObjectAnimator.ofFloat(viewGroup, View.SCALE_X, 0.78f),
                            ObjectAnimator.ofFloat(viewGroup, View.ALPHA, 0.0f));
                    windowAnimatorSet.setInterpolator(new android.view.animation.AnticipateInterpolator(0.45f));
                } else {
                    windowAnimatorSet.playTogether(
                            ObjectAnimator.ofFloat(viewGroup, View.SCALE_Y, 0.8f),
                            ObjectAnimator.ofFloat(viewGroup, View.SCALE_X, 0.8f),
                            ObjectAnimator.ofFloat(viewGroup, View.ALPHA, 0.0f));
                }
                windowAnimatorSet.setDuration(dismissAnimationDuration);
            } else {
                if (jellyDismiss) {
                    if (viewGroup.getHeight() > 0) {
                        viewGroup.setPivotX(viewGroup.getWidth() * 0.5f);
                        viewGroup.setPivotY(content != null && content.shownFromBottom ? viewGroup.getHeight() : 0f);
                    }
                    windowAnimatorSet.playTogether(
                            ObjectAnimator.ofFloat(viewGroup, View.TRANSLATION_Y, viewGroup.getTranslationY() + dp((content != null && content.shownFromBottom) ? 5 : -5)),
                            ObjectAnimator.ofFloat(viewGroup, View.SCALE_X, 0.90f),
                            ObjectAnimator.ofFloat(viewGroup, View.SCALE_Y, 0.84f),
                            ObjectAnimator.ofFloat(viewGroup, View.ALPHA, 0.0f));
                    windowAnimatorSet.setInterpolator(new android.view.animation.AnticipateInterpolator(0.4f));
                } else {
                    windowAnimatorSet.playTogether(
                            ObjectAnimator.ofFloat(viewGroup, View.TRANSLATION_Y, viewGroup.getTranslationY() + dp((content != null && content.shownFromBottom) ? 5 : -5)),
                            ObjectAnimator.ofFloat(viewGroup, View.ALPHA, 0.0f));
                }
                windowAnimatorSet.setDuration(dismissAnimationDuration);
            }

            windowAnimatorSet.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationCancel(Animator animation) {
                    if (android.os.Build.VERSION.SDK_INT >= 31) {
                        viewGroup.setRenderEffect(null);
                    }
                }

                @Override
                public void onAnimationEnd(Animator animation) {
                    if (android.os.Build.VERSION.SDK_INT >= 31) {
                        viewGroup.setRenderEffect(null);
                    }
                    windowAnimatorSet = null;
                    isClosingAnimated = false;
                    setFocusable(false);
                    try {
                        ActionBarPopupWindow.super.dismiss();
                    } catch (Exception ignore) {

                    }
                    unregisterListener();
                    if (pauseNotifications) {
                        notificationsLocker.unlock();
                    }
                }
            });
            if (pauseNotifications) {
                notificationsLocker.lock();
            }
            windowAnimatorSet.start();
        } else {
            try {
                super.dismiss();
            } catch (Exception ignore) {

            }
            unregisterListener();
        }
    }

    public void setEmptyOutAnimation(long time) {
        outEmptyTime = time;
    }

    public interface onSizeChangedListener {
        void onSizeChanged();
    }

    public static class GapView extends FrameLayout {

        Drawable shadowDrawable;
        // По умолчанию true, т.е. как было
        boolean dividerVisible = true;
        boolean collapsedForGlass;

        public GapView(Context context, Theme.ResourcesProvider resourcesProvider) {
            this(context, resourcesProvider, Theme.key_actionBarDefaultSubmenuSeparator);
        }

        public GapView(Context context, int color, int shadowColor) {
            super(context);
            this.shadowDrawable = Theme.getThemedDrawable(getContext(), R.drawable.greydivider, shadowColor);
            setBackgroundColor(color);
        }

        public GapView(Context context, Theme.ResourcesProvider resourcesProvider, int colorKey) {
            this(context, Theme.getColor(colorKey, resourcesProvider), Theme.getColor(Theme.key_windowBackgroundGrayShadow, resourcesProvider));
        }

        public void setColor(int color) {
            setBackgroundColor(color);
        }

        /** На стекле разделитель гасится. */
        public void setDividerVisible(boolean dividerVisible) {
            this.dividerVisible = dividerVisible;
            invalidate();
        }

        /** На стеклянных и оверлейных меню разделитель полностью скрывается и схлопывается по высоте. */
        public void setCollapsedForGlass(boolean collapsed) {
            if (this.collapsedForGlass == collapsed) {
                return;
            }
            this.collapsedForGlass = collapsed;
            requestLayout();
            invalidate();
        }

        public boolean isCollapsedForGlass() {
            return collapsedForGlass;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            if (collapsedForGlass) {
                final int w = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY
                        ? MeasureSpec.getSize(widthMeasureSpec)
                        : 0;
                setMeasuredDimension(w, 0);
                return;
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }

        @Override
        public void draw(Canvas canvas) {
            if (collapsedForGlass) {
                return;
            }
            super.draw(canvas);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (dividerVisible && shadowDrawable != null) {
                shadowDrawable.setBounds(0, 0, getWidth(), getHeight());
                shadowDrawable.draw(canvas);
            }
        }
    }
}
