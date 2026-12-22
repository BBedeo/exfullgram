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
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.ShapeDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.method.LinkMovementMethod;
import android.transition.ChangeBounds;
import android.transition.Transition;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.transition.TransitionValues;
import android.transition.Visibility;
import android.util.TypedValue;
import android.view.ActionMode;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.WindowInsetsCompat;

import app.exteraless.components.ActionRow;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.AnimationNotificationsLocker;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.utils.GradientProtectionDrawable;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Adapters.FiltersView;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.CloseProgressDrawable2;
import org.telegram.ui.Components.CombinedDrawable;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.LinkSpanDrawable;
import org.telegram.ui.Components.RLottieDrawable;
import org.telegram.ui.Components.RLottieImageView;
import org.telegram.ui.Components.Reactions.ReactionsLayoutInBubble;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProvider;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;

import java.util.ArrayList;
import java.util.HashMap;

import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;

public class ActionBarMenuItem extends FrameLayout {

    /** The glass pill of the menu counts this item by its alpha: set for items that fade in and out in place. */
    public boolean pillWidthFollowsAlpha;

    private FrameLayout wrappedSearchFrameLayout;

    public static void addText(ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout, String text, Theme.ResourcesProvider resourcesProvider) {
        final TextView textView = new TextView(popupLayout.getContext());
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        ThemeBind.textColor(textView, Theme.key_dialogTextBlack, resourcesProvider);
        textView.setPadding(AndroidUtilities.dp(13), AndroidUtilities.dp(8), AndroidUtilities.dp(13), AndroidUtilities.dp(8));
        textView.setText(text);
        textView.setTag(R.id.fit_width_tag, 1);
        textView.setMaxWidth(AndroidUtilities.dp(200));
        popupLayout.addView(textView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    public void setSearchPaddingStart(int padding) {
        searchItemPaddingStart = padding;
        if (searchContainer != null) {
            ((MarginLayoutParams) searchContainer.getLayoutParams()).leftMargin = AndroidUtilities.dp(padding);
            searchContainer.setClipChildren(searchItemPaddingStart != 0);
            searchContainer.setLayoutParams(searchContainer.getLayoutParams());
        }
    }

    public static class ActionBarMenuItemSearchListener {
        public void onPreToggleSearch() {}

        public void onSearchExpand() {
        }

        public boolean canCollapseSearch() {
            return true;
        }

        public void onSearchCollapse() {

        }

        public void onTextChanged(EditText editText) {
        }

        public void onSearchPressed(EditText editText) {
        }

        public boolean canClearCaption() {
            return true;
        }

        public void onCaptionCleared() {
        }

        public boolean forceShowClear() {
            return false;
        }

        public boolean showClearForCaption() {
            return true;
        }

        public Animator getCustomToggleTransition() {
            return null;
        }

        public void onLayout(int l, int t, int r, int b) {

        }

        public void onSearchFilterCleared(FiltersView.MediaFilterData filterData) {

        }

        public boolean canToggleSearch() {
            return true;
        }
    }

    public interface ActionBarSubMenuItemDelegate {
        void onShowSubMenu();
        void onHideSubMenu();
    }

    public interface ActionBarMenuItemDelegate {
        void onItemClick(int id);
    }

    private ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout;
    private ActionBarMenu parentMenu;
    private ActionBarPopupWindow popupWindow;
    private EditTextBoldCursor searchField;
    private LinearLayout searchFilterLayout;
    private ArrayList<SearchFilterView> searchFilterViews = new ArrayList<>();
    private TextView searchFieldCaption;
    private CharSequence searchFieldHint;
    private CharSequence searchFieldText;
    private ImageView clearButton;
    private AnimatorSet clearButtonAnimator;
    private View searchAdditionalButton;
    protected RLottieImageView iconView;
    private int iconViewResId;
    protected TextView textView;
    private FrameLayout searchContainer;
    private final ArrayList<View> hiddenSearchSiblingItems = new ArrayList<>();
    private boolean isSearchField;
    private boolean wrapSearchInScrollView;
    protected ActionBarMenuItemSearchListener listener;
    private Rect rect;
    private final int[] location = new int[2];
    private View selectedMenuView;
    private Runnable showMenuRunnable;
    private int subMenuOpenSide;
    private int yOffset;
    private int xOffset;
    private ActionBarMenuItemDelegate delegate;
    ActionBarSubMenuItemDelegate subMenuDelegate;
    private boolean allowCloseAnimation = true;
    private boolean fullWidthAnchorDropdown;

    public void setFullWidthAnchorDropdown(boolean enabled) {
        fullWidthAnchorDropdown = enabled;
    }
    protected boolean overrideMenuClick;
    boolean processedPopupClick;
    private boolean layoutInScreen;
    private boolean animationEnabled = true;
    private boolean ignoreOnTextChange;
    private CloseProgressDrawable2 progressDrawable;
    private int additionalYOffset;
    private int additionalXOffset;
    private boolean longClickEnabled = true;
    private boolean animateClear = true;
    private boolean measurePopup = true;
    private boolean forceSmoothKeyboard;
    private boolean showSubmenuByMove = true;
    private boolean dragOpenMenu;
    private boolean dragOpenMenuExplicitlySet;
    private float touchDownX;
    private float touchDownY;
    private float lastDragRawX;
    private float lastDragRawY;
    private boolean draggedPastButton;
    private boolean dragHoverEnteredMenu;
    private boolean pendingInitialHoverSync;
    @Nullable
    private ActionBarPopupWindow.ActionBarPopupWindowLayout externalPopupLayout;
    @Nullable
    private ActionBarPopupWindow externalPopupWindow;
    @Nullable
    private ActionBarPopupWindow.ActionBarPopupWindowLayout lastDragLayout;
    private ArrayList<FiltersView.MediaFilterData> currentSearchFilters = new ArrayList<>();
    private int selectedFilterIndex = -1;
    private final AnimationNotificationsLocker notificationsLocker = new AnimationNotificationsLocker();
    private float dimMenu;
    public int searchRightMargin;

    private float transitionOffset;
    private View showSubMenuFrom;
    private final Theme.ResourcesProvider resourcesProvider;
    public int searchItemPaddingStart;

    private OnClickListener onClickListener;

    private boolean fixBackground;
    private boolean forceHidden;
    /**
     * Учитывать ли пункт в раскладке центрированного заголовка, пока его альфа между 0 и 1.
     */
    private boolean centerTitleVisibleForPartialAlpha = true;

    public ActionBarMenuItem(Context context, ActionBarMenu menu, int backgroundColor, int iconColor) {
        this(context, menu, backgroundColor, iconColor, false);
    }

    public ActionBarMenuItem(Context context, ActionBarMenu menu, int backgroundColor, int iconColor, Theme.ResourcesProvider resourcesProvider) {
        this(context, menu, backgroundColor, iconColor, false, resourcesProvider);
    }

    public ActionBarMenuItem(Context context, ActionBarMenu menu, int backgroundColor, int iconColor, boolean text) {
        this(context, menu, backgroundColor, iconColor, text, null);
    }

    public ActionBarMenuItem(Context context, ActionBarMenu menu, int backgroundColor, int iconColor, boolean text, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        if (backgroundColor != 0) {
            setBackgroundDrawable(Theme.createSelectorDrawable(backgroundColor, text ? 5 : 1));
        }
        parentMenu = menu;

        if (text) {
            textView = new TextView(context);
            textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            textView.setTypeface(AndroidUtilities.bold());
            textView.setGravity(Gravity.CENTER);
            textView.setPadding(AndroidUtilities.dp(4), 0, AndroidUtilities.dp(4), 0);
            textView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            if (iconColor != 0) {
                textView.setTextColor(iconColor);
            }
            addView(textView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT));
        } else {
            iconView = new RLottieImageView(context);
            iconView.setScaleType(ImageView.ScaleType.CENTER);
            iconView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(iconView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            if (iconColor != 0) {
                iconView.setColorFilter(new PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN));
            }
        }
        if (app.exteraless.appearance.LiquidGlassTuning.motionEnabled() && (menu == null || !menu.isGlassMode())) {
            org.telegram.ui.Components.ScaleStateListAnimator.apply(this, 0.14f, 1.5f);
        }
    }

    @Override
    public void setTranslationX(float translationX) {
        super.setTranslationX(translationX + transitionOffset);
    }

    public void setLongClickEnabled(boolean value) {
        longClickEnabled = value;
    }

    /**
     * Enables hold-and-pull-down gesture opening even when the menu is populated dynamically on click
     * (for example via {@link ItemOptions#openInOverlay}).
     */
    public ActionBarMenuItem setDragOpenMenu(boolean value) {
        dragOpenMenu = value;
        dragOpenMenuExplicitlySet = true;
        return this;
    }

    /** Enables hold/pull-down selection automatically for standard overflow ("three-dots") buttons unless overridden. */
    public void setDefaultDragOpenForMoreIcon(boolean isMoreIcon) {
        if (!dragOpenMenuExplicitlySet && isMoreIcon) {
            dragOpenMenu = true;
        }
    }

    public void cancelDragOpenPending() {
        if (showMenuRunnable != null) {
            AndroidUtilities.cancelRunOnUIThread(showMenuRunnable);
            showMenuRunnable = null;
        }
    }

    public boolean isDragOpenMenuEnabled() {
        return dragOpenMenu;
    }

    public void setExternalPopupMenu(@Nullable ActionBarPopupWindow.ActionBarPopupWindowLayout layout, @Nullable ActionBarPopupWindow window) {
        if (layout == null) {
            clearLastDragHighlight();
        }
        externalPopupLayout = layout;
        externalPopupWindow = window;
    }

    public void setFixBackground(boolean fixBackground) {
        this.fixBackground = fixBackground;
        invalidate();
    }

    public void setForceHidden(boolean value) {
        if (forceHidden != value) {
            forceHidden = value;
            if (forceHidden) {
                super.setVisibility(GONE);
            }
        }
    }

    public void setVisibility(boolean visibility) {
        this.setVisibility(visibility ? VISIBLE : GONE);
    }

    @Override
    public void setVisibility(int visibility) {
        final int oldVis = getVisibility();
        super.setVisibility(forceHidden ? GONE : visibility);
        final int newVis = getVisibility();
        if (newVis != VISIBLE) {
            cancelDragOpenPending();
        }
        if (oldVis != newVis && parentMenu != null) {
            parentMenu.onMenuItemVisibilityChanged(this, oldVis, newVis);
        }
    }

    @Override
    public void draw(Canvas canvas) {
        if (fixBackground) {
            getBackground().draw(canvas);
        }

        super.draw(canvas);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return handleDragTouchEvent(this, event, false);
    }

    /**
     * Handles press-hold / pull-down submenu opening and continuous drag-hover selection on behalf of {@code anchorView}.
     * Used directly by this item and by external anchor views (such as the centered chat header avatar).
     */
    public boolean handleExternalDragTouchEvent(@NonNull View anchorView, @NonNull MotionEvent event) {
        return handleDragTouchEvent(anchorView, event, true);
    }

    private boolean handleDragTouchEvent(@NonNull View anchorView, @NonNull MotionEvent event, boolean externalAnchor) {
        if (!externalAnchor && parentMenu != null && !isSearchField() && parentMenu.searchFieldVisible()) {
            setPressed(false);
            return true;
        }
        // Any submenu or drag-enabled menu item opens on short hold (200ms) or downward pull
        // and continuously tracks the hovered row with an animated pill until finger release.
        final SimpleActionBarMenuOverlay overlay = getShownSubMenuOverlay();
        final boolean overlayShown = overlay != null && overlay.isOpened();
        final boolean overlayMenu = getSubMenuOverlayHost() != null;
        final boolean ownPopupShown = popupWindow != null && popupWindow.isShowing();
        final boolean extPopupShown = externalPopupWindow != null && externalPopupWindow.isShowing();
        final boolean popupShown = ownPopupShown || extPopupShown;
        final boolean canOpenByGesture = !popupShown && !overlayShown
                && ((dragOpenMenu && (dragOpenMenuExplicitlySet || longClickEnabled))
                        || ((longClickEnabled || overlayMenu || externalAnchor) && hasSubMenu()));
        final int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            touchDownX = event.getX();
            touchDownY = event.getY();
            lastDragRawX = event.getRawX();
            lastDragRawY = event.getRawY();
            draggedPastButton = false;
            dragHoverEnteredMenu = false;
            subMenuOpenedByGesture = false;
            pendingInitialHoverSync = false;
            if (canOpenByGesture) {
                if (anchorView.getParent() != null) {
                    anchorView.getParent().requestDisallowInterceptTouchEvent(true);
                }
                cancelShowMenuByLongPress();
                showMenuRunnable = () -> {
                    showMenuRunnable = null;
                    if (anchorView.getParent() != null) {
                        anchorView.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    anchorView.cancelLongPress();
                    if (openSubMenuForDragGesture()) {
                        anchorView.setPressed(false);
                        anchorView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                        subMenuOpenedByGesture = true;
                        final SimpleActionBarMenuOverlay openedOverlay = getShownSubMenuOverlay();
                        selectMenuViewUnder(lastDragRawX, lastDragRawY, openedOverlay, openedOverlay != null && openedOverlay.isOpened());
                    }
                };
                AndroidUtilities.runOnUIThread(showMenuRunnable, 200);
            }
        } else if (action == MotionEvent.ACTION_MOVE) {
            final float slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
            final float dx = event.getX() - touchDownX;
            final float dy = event.getY() - touchDownY;
            lastDragRawX = event.getRawX();
            lastDragRawY = event.getRawY();
            if (!isInside(anchorView, event, slop)) {
                draggedPastButton = true;
            }
            if (showMenuRunnable != null) {
                final boolean pulledUp = dy < -slop;
                final boolean pulledSideways = Math.abs(dx) > slop * 1.6f && dy <= slop * 0.55f;
                if (pulledUp || pulledSideways) {
                    cancelShowMenuByLongPress();
                }
            }
            // Top-right "..." menus expand below and to the left, so diagonal down-left pulls are intentional.
            final boolean pullDownIntent = dy > slop * 0.7f && Math.abs(dx) <= Math.max(dy * 2.1f, slop * 2.5f);
            if ((showSubmenuByMove || dragOpenMenu || externalAnchor) && canOpenByGesture && (event.getY() > anchorView.getHeight() || pullDownIntent)) {
                cancelShowMenuByLongPress();
                anchorView.cancelLongPress();
                if (anchorView.getParent() != null) {
                    anchorView.getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (openSubMenuForDragGesture()) {
                    anchorView.setPressed(false);
                    anchorView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    subMenuOpenedByGesture = true;
                    draggedPastButton = true;
                    final SimpleActionBarMenuOverlay openedOverlay = getShownSubMenuOverlay();
                    selectMenuViewUnder(lastDragRawX, lastDragRawY, openedOverlay, openedOverlay != null && openedOverlay.isOpened());
                    return true;
                }
            } else if ((showSubmenuByMove || dragOpenMenu || subMenuOpenedByGesture || externalAnchor) && (popupShown || overlayShown)) {
                if (anchorView.getParent() != null) {
                    anchorView.getParent().requestDisallowInterceptTouchEvent(true);
                }
                anchorView.setPressed(false);
                selectMenuViewUnder(lastDragRawX, lastDragRawY, overlay, overlayShown);
                if (externalAnchor) {
                    return true;
                }
            }
        } else if (action == MotionEvent.ACTION_UP && (popupShown || overlayShown)) {
            cancelShowMenuByLongPress();
            anchorView.cancelLongPress();
            anchorView.setPressed(false);
            pendingInitialHoverSync = false;
            lastDragRawX = event.getRawX();
            lastDragRawY = event.getRawY();
            selectMenuViewUnder(lastDragRawX, lastDragRawY, overlay, overlayShown);
            clearLastDragHighlight();
            if (selectedMenuView != null) {
                final View selected = selectedMenuView;
                clearHoverSelection(selected);
                final Object tag = selected.getTag();
                selectedMenuView = null;
                if (tag instanceof ActionRow.ActionItem) {
                    ActionRow.ActionItem item = (ActionRow.ActionItem) tag;
                    if (processedPopupClick) {
                        return externalAnchor || super.onTouchEvent(event);
                    }
                    processedPopupClick = true;
                    if (item.enabled && item.action != null) {
                        AndroidUtilities.runOnUIThread(() -> item.action.onClick(selected));
                    }
                    dismissSubMenuOnClick();
                } else if (selected instanceof ActionBarMenuSubItem || !(tag instanceof Integer)) {
                    // Handles ActionBarMenuSubItem (dismiss / custom click / swipeback), ItemOptions, and nested triggers uniformly.
                    selected.performClick();
                } else {
                    if (parentMenu != null) {
                        parentMenu.onItemClick((Integer) tag);
                    } else if (delegate != null) {
                        delegate.onItemClick((Integer) tag);
                    }
                    if (overlayShown) {
                        overlay.close(true);
                    } else if (popupWindow != null) {
                        popupWindow.dismiss(allowCloseAnimation);
                    }
                }
            } else if (app.exteraless.chats.ChatsConfig.dismissMenuOnDragOut()
                    && !isInside(anchorView, event, ViewConfiguration.get(getContext()).getScaledTouchSlop())
                    && (dragHoverEnteredMenu || draggedPastButton)
                    && !isPointInsideActiveMenu(lastDragRawX, lastDragRawY, overlay, overlayShown)) {
                dismissSubMenuOnClick();
            } else if (!app.exteraless.chats.ChatsConfig.dismissMenuOnDragOut()
                    && showSubmenuByMove && !overlayShown && draggedPastButton
                    && !isInside(anchorView, event, ViewConfiguration.get(getContext()).getScaledTouchSlop())) {
                if (externalPopupWindow != null) {
                    externalPopupWindow.dismiss();
                } else if (popupWindow != null) {
                    popupWindow.dismiss();
                }
            }
            // released past the items on an overlay menu: keep the menu open for direct tapping
            if (subMenuOpenedByGesture) {
                // the release of the gesture that opened the menu is not a click on the button, which would close it
                subMenuOpenedByGesture = false;
                if (!externalAnchor) {
                    final MotionEvent cancel = MotionEvent.obtain(event);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.onTouchEvent(cancel);
                    cancel.recycle();
                }
                return true;
            }
            if (externalAnchor) {
                return true;
            }
        } else {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                cancelShowMenuByLongPress();
                anchorView.cancelLongPress();
                pendingInitialHoverSync = false;
                clearLastDragHighlight();
                if (action == MotionEvent.ACTION_CANCEL) {
                    subMenuOpenedByGesture = false;
                }
            }
            clearHoverSelection(selectedMenuView);
            selectedMenuView = null;
        }
        return !externalAnchor && super.onTouchEvent(event);
    }

    private boolean openSubMenuForDragGesture() {
        // Custom click listeners (e.g. SharedMediaLayout tabs, StickersAlert, GroupCallActivity) rebuild or style items on open.
        if (customClickListener && !isSubMenuShowing()) {
            performClick();
            return isSubMenuShowing();
        }
        if (hasSubMenu()) {
            toggleSubMenu();
            return isSubMenuShowing();
        }
        if (dragOpenMenu && !isSubMenuShowing()) {
            performClick();
            return isSubMenuShowing();
        }
        return false;
    }

    @Nullable
    private ActionBarPopupWindow.ActionBarPopupWindowLayout getActivePopupLayout(
            @Nullable SimpleActionBarMenuOverlay overlay, boolean overlayShown) {
        if (overlayShown && overlay != null && overlay.getContent() != null) {
            return overlay.getContent();
        }
        if (externalPopupLayout != null && externalPopupWindow != null && externalPopupWindow.isShowing()) {
            return externalPopupLayout;
        }
        return popupLayout;
    }

    private void clearLastDragHighlight() {
        if (lastDragLayout != null) {
            lastDragLayout.setDragHoverView(null);
            lastDragLayout = null;
        }
    }

    static void clearHoverSelection(@Nullable View view) {
        if (view == null) {
            return;
        }
        view.setPressed(false);
        view.setSelected(false);
        if (Build.VERSION.SDK_INT == 21 && view.getBackground() != null) {
            view.getBackground().setVisible(false, false);
        }
    }

    private void cancelShowMenuByLongPress() {
        if (showMenuRunnable != null) {
            AndroidUtilities.cancelRunOnUIThread(showMenuRunnable);
            showMenuRunnable = null;
        }
    }

    private static boolean isInside(View view, MotionEvent event, float slop) {
        return event.getX() >= -slop && event.getY() >= -slop && event.getX() < view.getWidth() + slop && event.getY() < view.getHeight() + slop;
    }

    /** Was the open sub menu opened by the current gesture (a long press or a move down), its release chooses an item. */
    private boolean subMenuOpenedByGesture;

    @Nullable
    static View findHoveredMenuChild(
            @Nullable View root,
            @Nullable View pageRoot,
            float screenX,
            float screenY,
            @NonNull int[] location) {
        if (root == null || root.getVisibility() != VISIBLE || !root.isShown()
                || root instanceof ActionBarPopupWindow.GapView
                || root.getTag(R.id.object_tag) != null) {
            return null;
        }
        if (root instanceof org.telegram.ui.Components.PopupSwipeBackLayout) {
            return findHoveredMenuChild(
                    ((org.telegram.ui.Components.PopupSwipeBackLayout) root).getVisiblePageView(),
                    pageRoot, screenX, screenY, location);
        }
        if (root instanceof ActionRow) {
            final ActionRow actionRow = (ActionRow) root;
            final ViewGroup buttons = actionRow.getChildCount() > 0 && actionRow.getChildAt(0) instanceof ViewGroup
                    ? (ViewGroup) actionRow.getChildAt(0) : null;
            if (buttons == null) {
                return null;
            }
            actionRow.getLocationOnScreen(location);
            if (screenX < location[0] || screenX >= location[0] + actionRow.getWidth()
                    || screenY < location[1] || screenY >= location[1] + actionRow.getHeight()) {
                return null;
            }
            for (int a = buttons.getChildCount() - 1; a >= 0; a--) {
                final View button = buttons.getChildAt(a);
                if (button.getVisibility() != VISIBLE || !button.isEnabled()) {
                    continue;
                }
                button.getLocationOnScreen(location);
                if (screenX >= location[0] && screenX < location[0] + button.getWidth()
                        && screenY >= location[1] && screenY < location[1] + button.getHeight()) {
                    return button;
                }
            }
            return null;
        }
        final boolean isContainer = root == pageRoot
                || root instanceof android.widget.ScrollView
                || root instanceof HorizontalScrollView
                || root instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout;
        if (root instanceof ViewGroup && !(root instanceof ActionBarMenuSubItem)) {
            final ViewGroup vg = (ViewGroup) root;
            if (vg.getClipChildren() && (root instanceof android.widget.ScrollView || root instanceof HorizontalScrollView)) {
                // rows scrolled out of view are not there to be picked
                vg.getLocationOnScreen(location);
                if (screenX < location[0] || screenX >= location[0] + vg.getWidth()
                        || screenY < location[1] || screenY >= location[1] + vg.getHeight()) {
                    return null;
                }
            }
            for (int i = vg.getChildCount() - 1; i >= 0; i--) {
                final View hit = findHoveredMenuChild(vg.getChildAt(i), pageRoot, screenX, screenY, location);
                if (hit != null) {
                    return hit;
                }
            }
        }
        if (!isContainer && root.isEnabled() && (root instanceof ActionBarMenuSubItem
                || root.hasOnClickListeners()
                || (root.isClickable() && !(root instanceof ViewGroup)))) {
            if (root instanceof ActionBarMenuSubItem) {
                final ImageView rightIcon = ((ActionBarMenuSubItem) root).getRightIcon();
                if (rightIcon != null && rightIcon.getVisibility() == VISIBLE && rightIcon.isEnabled() && rightIcon.hasOnClickListeners()) {
                    rightIcon.getLocationOnScreen(location);
                    if (screenX >= location[0] && screenX < location[0] + rightIcon.getWidth()
                            && screenY >= location[1] && screenY < location[1] + rightIcon.getHeight()) {
                        return rightIcon;
                    }
                }
            }
            root.getLocationOnScreen(location);
            if (screenX >= location[0] && screenX < location[0] + root.getWidth()
                    && screenY >= location[1] && screenY < location[1] + root.getHeight()) {
                return root;
            }
        }
        return null;
    }

    static boolean applyHoverSelection(
            @Nullable View oldSelected,
            @Nullable View newSelected,
            float screenX,
            float screenY,
            @NonNull int[] location) {
        if (oldSelected != null && oldSelected != newSelected) {
            clearHoverSelection(oldSelected);
        }
        if (newSelected != null) {
            newSelected.setSelected(true);
            return newSelected != oldSelected;
        }
        return false;
    }

    private boolean isPointInsideActiveMenu(
            float screenX,
            float screenY,
            @Nullable SimpleActionBarMenuOverlay overlay,
            boolean overlayShown) {
        final ActionBarPopupWindow.ActionBarPopupWindowLayout activeLayout = getActivePopupLayout(overlay, overlayShown);
        if (activeLayout == null || !activeLayout.isShown()) {
            return false;
        }
        final View pageRoot = activeLayout.getVisiblePageRoot();
        final View boundsView = pageRoot != null && pageRoot.isShown() ? pageRoot : activeLayout;
        boundsView.getLocationOnScreen(location);
        return screenX >= location[0] && screenX < location[0] + boundsView.getWidth()
                && screenY >= location[1] && screenY < location[1] + boundsView.getHeight();
    }

    /** Presses and animates the item of the open sub menu under the finger of a gesture on this button. */
    private void selectMenuViewUnder(float screenX, float screenY, @Nullable SimpleActionBarMenuOverlay overlay, boolean overlayShown) {
        final ActionBarPopupWindow.ActionBarPopupWindowLayout activeLayout = getActivePopupLayout(overlay, overlayShown);
        if (activeLayout == null) {
            return;
        }
        if (activeLayout.getWidth() <= 0 || activeLayout.getHeight() <= 0) {
            if (!pendingInitialHoverSync) {
                pendingInitialHoverSync = true;
                activeLayout.post(() -> {
                    pendingInitialHoverSync = false;
                    if (!subMenuOpenedByGesture) {
                        return;
                    }
                    final SimpleActionBarMenuOverlay currentOverlay = getShownSubMenuOverlay();
                    selectMenuViewUnder(lastDragRawX, lastDragRawY, currentOverlay, currentOverlay != null && currentOverlay.isOpened());
                });
            }
            return;
        }
        final View oldSelected = selectedMenuView;
        final View pageRoot = activeLayout.getVisiblePageRoot();
        final View hit = findHoveredMenuChild(pageRoot, pageRoot, screenX, screenY, location);
        if (hit != null) {
            dragHoverEnteredMenu = true;
        }
        selectedMenuView = hit;
        if (applyHoverSelection(oldSelected, hit, screenX, screenY, location)) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        if (lastDragLayout != null && lastDragLayout != activeLayout) {
            lastDragLayout.setDragHoverView(null);
        }
        activeLayout.setDragHoverView(hit);
        lastDragLayout = activeLayout;
    }

    public void setDelegate(ActionBarMenuItemDelegate actionBarMenuItemDelegate) {
        delegate = actionBarMenuItemDelegate;
    }

    public void setSubMenuDelegate(ActionBarSubMenuItemDelegate actionBarSubMenuItemDelegate) {
        subMenuDelegate = actionBarSubMenuItemDelegate;
    }

    public void setShowSubmenuByMove(boolean value) {
        showSubmenuByMove = value;
    }

    // one immutable filter per color, shared by the icon and the clear button: called on every theme frame, allocates
    // only when the color changes
    private PorterDuffColorFilter iconColorFilter;
    private int iconColorFilterColor;

    public void setIconColor(int color) {
        if (iconColorFilter == null || iconColorFilterColor != color) {
            iconColorFilter = new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN);
            iconColorFilterColor = color;
        }
        if (iconView != null && iconView.getColorFilter() != iconColorFilter) {
            iconView.setColorFilter(iconColorFilter);
        }
        if (textView != null) {
            textView.setTextColor(color);
        }
        if (clearButton != null && clearButton.getColorFilter() != iconColorFilter) {
            clearButton.setColorFilter(iconColorFilter);
        }
    }

    public void setSubMenuOpenSide(int side) {
        subMenuOpenSide = side;
    }

    public void setLayoutInScreen(boolean value) {
        layoutInScreen = value;
    }

    public void setForceSmoothKeyboard(boolean value) {
        forceSmoothKeyboard = value;
    }

    private void createPopupLayout() {
        if (popupLayout != null) {
            return;
        }
        rect = new Rect();
        popupLayout = new ActionBarPopupWindow.ActionBarPopupWindowLayout(getContext(), R.drawable.popup_fixed_alert4, resourcesProvider, ActionBarPopupWindow.ActionBarPopupWindowLayout.FLAG_USE_SWIPEBACK);
        popupLayout.setDragSelectEnabled(true);

        if (subMenuFactory != null) {
            popupLayout.setBackground(subMenuFactory.create(popupLayout, true)
                    .setColorProvider(subMenuProvider)
                    .setRadius(dp(12))
                    .setPadding(dp(8)));
        }

        popupLayout.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                if (popupWindow != null && popupWindow.isShowing()) {
                    v.getHitRect(rect);
                    if (!rect.contains((int) event.getX(), (int) event.getY())) {
                        popupWindow.dismiss();
                    }
                }
            }
            return false;
        });
        popupLayout.setDispatchKeyEventListener(keyEvent -> {
            if (keyEvent.getKeyCode() == KeyEvent.KEYCODE_BACK && keyEvent.getRepeatCount() == 0 && popupWindow != null && popupWindow.isShowing()) {
                popupWindow.dismiss();
            }
        });
    }

    public void removeAllSubItems() {
        if (popupLayout == null) {
            return;
        }
        popupLayout.removeInnerViews();
    }

    public void setShowedFromBottom(boolean value) {
        if (popupLayout == null) {
            return;
        }
        popupLayout.setShownFromBottom(value);
    }

    public void setFitSubItems(boolean fit) {
        popupLayout.setFitItems(fit);
    }

    public void addSubItem(View view, int width, int height) {
        createPopupLayout();
        popupLayout.addView(view, new LinearLayout.LayoutParams(width, height));
    }

    public void addSubItem(int id, View view, int width, int height) {
        createPopupLayout();
        view.setLayoutParams(new LinearLayout.LayoutParams(width, height));
        popupLayout.addView(view);
        view.setTag(id);
        view.setOnClickListener(view1 -> {
            if (isSubMenuShowing()) {
                if (processedPopupClick) {
                    return;
                }
                processedPopupClick = true;
                dismissSubMenuOnClick();
            }
            if (parentMenu != null) {
                parentMenu.onItemClick((Integer) view1.getTag());
            } else if (delegate != null) {
                delegate.onItemClick((Integer) view1.getTag());
            }
        });
        view.setBackgroundDrawable(Theme.getSelectorDrawable(false));
    }

    public TextView addSubItem(int id, CharSequence text) {
        createPopupLayout();
        TextView textView = new TextView(getContext());
        ThemeBind.textColor(textView, Theme.key_actionBarDefaultSubmenuItem, resourcesProvider);
        textView.setBackgroundDrawable(Theme.getSelectorDrawable(false));
        if (!LocaleController.isRTL) {
            textView.setGravity(Gravity.CENTER_VERTICAL);
        } else {
            textView.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        }
        textView.setPadding(AndroidUtilities.dp(16), 0, AndroidUtilities.dp(16), 0);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        textView.setMinWidth(AndroidUtilities.dp(196));
        textView.setSingleLine(true);
        textView.setEllipsize(TextUtils.TruncateAt.END);
        textView.setTag(id);
        textView.setText(text);
        popupLayout.addView(textView);
        LinearLayout.LayoutParams layoutParams = (LinearLayout.LayoutParams) textView.getLayoutParams();
        if (LocaleController.isRTL) {
            layoutParams.gravity = Gravity.RIGHT;
        }
        layoutParams.width = LayoutHelper.MATCH_PARENT;
        layoutParams.height = AndroidUtilities.dp(48);
        textView.setLayoutParams(layoutParams);

        textView.setOnClickListener(view -> {
            if (isSubMenuShowing()) {
                if (processedPopupClick) {
                    return;
                }
                processedPopupClick = true;
                if (!allowCloseAnimation && popupWindow != null) {
                    popupWindow.setAnimationStyle(R.style.PopupAnimation);
                }
                dismissSubMenuOnClick();
            }
            if (parentMenu != null) {
                parentMenu.onItemClick((Integer) view.getTag());
            } else if (delegate != null) {
                delegate.onItemClick((Integer) view.getTag());
            }
        });
        return textView;
    }

    public ActionBarMenuSubItem addSubItem(int id, int icon, CharSequence text) {
        return addSubItem(id, icon, null, text, true, false);
    }

    public ActionBarMenuSubItem addSubItem(int id, int icon, CharSequence text, Theme.ResourcesProvider resourcesProvider) {
        return addSubItem(id, icon, null, text, true, false, resourcesProvider);
    }

    public ActionBarMenuSubItem addSubItem(int id, Drawable icon, CharSequence text, Theme.ResourcesProvider resourcesProvider) {
        return addSubItem(id, 0, icon, text, true, false, resourcesProvider);
    }

    public ActionBarMenuSubItem addSubItem(int id, int icon, CharSequence text, boolean needCheck) {
        return addSubItem(id, icon, null, text, true, needCheck);
    }

    public View addGap(int id) {
        createPopupLayout();

        View cell = new View(getContext());
        cell.setMinimumWidth(AndroidUtilities.dp(196));
        cell.setTag(id);
        cell.setTag(R.id.object_tag, 1);
        popupLayout.addView(cell);
        LinearLayout.LayoutParams layoutParams = (LinearLayout.LayoutParams) cell.getLayoutParams();
        if (LocaleController.isRTL) {
            layoutParams.gravity = Gravity.RIGHT;
        }
        layoutParams.width = LayoutHelper.MATCH_PARENT;
        layoutParams.height = AndroidUtilities.dp(6);
        cell.setLayoutParams(layoutParams);
        return cell;
    }

    public static View addGap(int id, ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout) {
        View cell = new View(popupLayout.getContext());
        cell.setTag(id);
        cell.setTag(R.id.object_tag, 1);
        cell.setTag(R.id.fit_width_tag, 1);
        popupLayout.addView(cell);
        LinearLayout.LayoutParams layoutParams = (LinearLayout.LayoutParams) cell.getLayoutParams();
        if (LocaleController.isRTL) {
            layoutParams.gravity = Gravity.RIGHT;
        }
        layoutParams.width = LayoutHelper.MATCH_PARENT;
        layoutParams.height = AndroidUtilities.dp(6);
        cell.setLayoutParams(layoutParams);
        return cell;
    }

    public ActionBarMenuSubItem addSubItem(int id, int icon, Drawable iconDrawable, CharSequence text, boolean dismiss, boolean needCheck) {
        return addSubItem(id, icon, iconDrawable, text, dismiss, needCheck, resourcesProvider);
    }

    public ActionBarMenuSubItem addSubItem(int id, int icon, Drawable iconDrawable, CharSequence text, boolean dismiss, boolean needCheck, Theme.ResourcesProvider resourcesProvider) {
        createPopupLayout();

        ActionBarMenuSubItem cell = new ActionBarMenuSubItem(getContext(), needCheck, false, false, resourcesProvider);
        cell.setTextAndIcon(text, icon, iconDrawable);
        cell.setMinimumWidth(AndroidUtilities.dp(196));
        cell.setTag(id);
        popupLayout.addView(cell);
        LinearLayout.LayoutParams layoutParams = (LinearLayout.LayoutParams) cell.getLayoutParams();
        if (LocaleController.isRTL) {
            layoutParams.gravity = Gravity.RIGHT;
        }
        layoutParams.width = LayoutHelper.MATCH_PARENT;
        layoutParams.height = AndroidUtilities.dp(48);
        cell.setLayoutParams(layoutParams);
        cell.setOnClickListener(view -> {
            if (isSubMenuShowing()) {
                if (dismiss) {
                    if (processedPopupClick) {
                        return;
                    }
                    processedPopupClick = true;
                    dismissSubMenuOnClick();
                }
            }
            if (parentMenu != null) {
                parentMenu.onItemClick((Integer) view.getTag());
            } else if (delegate != null) {
                delegate.onItemClick((Integer) view.getTag());
            }
        });
        return cell;
    }

    public View addSubItem(int id, View cell) {
        createPopupLayout();

        cell.setMinimumWidth(AndroidUtilities.dp(196));
        cell.setTag(id);
        popupLayout.addView(cell);
        LinearLayout.LayoutParams layoutParams = (LinearLayout.LayoutParams) cell.getLayoutParams();
        if (LocaleController.isRTL) {
            layoutParams.gravity = Gravity.RIGHT;
        }
        layoutParams.width = LayoutHelper.MATCH_PARENT;
        layoutParams.height = AndroidUtilities.dp(48);
        cell.setLayoutParams(layoutParams);
        cell.setOnClickListener(view -> {
            if (parentMenu != null) {
                parentMenu.onItemClick((Integer) view.getTag());
            } else if (delegate != null) {
                delegate.onItemClick((Integer) view.getTag());
            }
        });
        return cell;
    }

    public ActionBarMenuSubItem addSwipeBackItem(int icon, Drawable iconDrawable, String text, View viewToSwipeBack) {
        createPopupLayout();

        ActionBarMenuSubItem cell = new ActionBarMenuSubItem(getContext(), false, false, false, resourcesProvider);
        cell.setTextAndIcon(text, icon, iconDrawable);
        cell.setMinimumWidth(AndroidUtilities.dp(196));
        cell.setRightIcon(R.drawable.msg_arrowright);
        popupLayout.addView(cell);
        LinearLayout.LayoutParams layoutParams = (LinearLayout.LayoutParams) cell.getLayoutParams();
        if (LocaleController.isRTL) {
            layoutParams.gravity = Gravity.RIGHT;
        }
        layoutParams.width = LayoutHelper.MATCH_PARENT;
        layoutParams.height = AndroidUtilities.dp(48);
        cell.setLayoutParams(layoutParams);
        int swipeBackIndex = popupLayout.addViewToSwipeBack(viewToSwipeBack);
        cell.openSwipeBackLayout = () -> {
            if (popupLayout.getSwipeBack() != null) {
                popupLayout.getSwipeBack().openForeground(swipeBackIndex);
            }
        };
        cell.setOnClickListener(view -> {
            cell.openSwipeBack();
        });

        popupLayout.swipeBackGravityRight = true;
        return cell;
    }

    public View addDivider(int color) {
        createPopupLayout();

        TextView cell = new TextView(getContext());
        cell.setBackgroundColor(color);
        cell.setMinimumWidth(AndroidUtilities.dp(196));
        popupLayout.addView(cell);
        LinearLayout.LayoutParams layoutParams = (LinearLayout.LayoutParams) cell.getLayoutParams();
        layoutParams.width = LayoutHelper.MATCH_PARENT;
        layoutParams.height = 1;
        layoutParams.topMargin = layoutParams.bottomMargin = AndroidUtilities.dp(3);
        cell.setLayoutParams(layoutParams);

        return cell;
    }

    public void redrawPopup(int color) {
        if (popupLayout != null && popupLayout.getBackgroundColor() != color) {
            popupLayout.setBackgroundColor(color);
            if (popupWindow != null && popupWindow.isShowing()) {
                popupLayout.invalidate();
            }
        }
    }

    public void setPopupItemsColor(int color, boolean icon) {
        if (popupLayout == null) {
            return;
        }
        final LinearLayout layout = popupLayout.linearLayout;
        for (int a = 0, count = layout.getChildCount(); a < count; a++) {
            final View child = layout.getChildAt(a);
            if (child instanceof TextView) {
                ((TextView) child).setTextColor(color);
            } else if (child instanceof ActionBarMenuSubItem) {
                if (icon) {
                    ((ActionBarMenuSubItem) child).setIconColor(color);
                } else {
                    ((ActionBarMenuSubItem) child).setTextColor(color);
                }
            }
        }
    }

    public void setPopupItemsSelectorColor(int color) {
        if (popupLayout == null) {
            return;
        }
        final LinearLayout layout = popupLayout.linearLayout;
        for (int a = 0, count = layout.getChildCount(); a < count; a++) {
            final View child = layout.getChildAt(a);
            if (child instanceof ActionBarMenuSubItem) {
                ((ActionBarMenuSubItem) child).setSelectorColor(color);
            }
        }
    }

    public void setupPopupRadialSelectors(int color) {
        if (popupLayout != null) {
            popupLayout.setupRadialSelectors(color);
        }
    }

    public boolean hasSubMenu() {
        return popupLayout != null || lazyList != null && !lazyList.isEmpty();
    }

    public ActionBarPopupWindow.ActionBarPopupWindowLayout getPopupLayout() {
        if (popupLayout == null) {
            createPopupLayout();
        }
        return popupLayout;
    }

    public void setMenuYOffset(int offset) {
        yOffset = offset;
    }

    private View anchor;

    public View getAnchor() {
        return anchor;
    }

    public void setAnchor(View anchor) {
        this.anchor = anchor;
    }

    public boolean isShowOnTop() {
        return showOnTop;
    }

    public void setShowOnTop(boolean showOnTop) {
        this.showOnTop = showOnTop;
    }

    private boolean showOnTop;

    public void setMenuXOffset(int offset) {
        xOffset = offset;
    }

    private BlurredBackgroundDrawableViewFactory subMenuFactory;
    private BlurredBackgroundProvider subMenuProvider;

    public void setBlurredBackgroundFactory(BlurredBackgroundDrawableViewFactory subMenuFactory, BlurredBackgroundProvider subMenuProvider) {
        this.subMenuFactory = subMenuFactory;
        this.subMenuProvider = subMenuProvider;
        if (popupLayout != null && subMenuFactory != null) {
            popupLayout.setBackground(subMenuFactory.create(popupLayout, true)
                    .setColorProvider(subMenuProvider)
                    .setRadius(dp(12))
                    .setPadding(dp(8)));
        }
    }

    /* Sub menu in the overlay of the screen, growing out of the glass of the header */

    @Nullable
    private Utilities.Callback0Return<SimpleActionBarMenuOverlay> subMenuOverlayProvider;
    @Nullable
    private View overlayTopView;
    @Nullable
    private ActionBarMenuItem overlayAnchorItem;
    private boolean suppressOverlayClosed;

    private void clearOverlayTopView() {
        if (overlayTopView != null) {
            AndroidUtilities.removeFromParent(overlayTopView);
            overlayTopView = null;
        }
    }

    /**
     * Brings the sub items up to date, as before the menu is shown: for a copy of them in a menu of another button
     * (the topics sidebar's).
     */
    public void prepareSubMenu() {
        layoutLazyItems();
        if (subMenuDelegate != null) {
            subMenuDelegate.onShowSubMenu();
        }
    }

    /**
     * The sub menu opens in the overlay of the screen and grows out of the glass of the header, as the menus of the
     * simple headers, instead of a popup window (a sub menu with a view on top of it stays a popup window).
     */
    public void setSubMenuOverlayProvider(@Nullable Utilities.Callback0Return<SimpleActionBarMenuOverlay> provider) {
        subMenuOverlayProvider = provider;
    }

    @Nullable
    SimpleActionBarMenuOverlay getSubMenuOverlay() {
        if (subMenuOverlayProvider != null) {
            return subMenuOverlayProvider.run();
        }
        if (parentMenu != null && parentMenu.parentActionBar != null && parentMenu.parentActionBar.isMenuOverlayFallbackAllowed()) {
            return parentMenu.parentActionBar.getMenuOverlay();
        }
        return null;
    }

    @Nullable
    MenuOverlayHost getSubMenuOverlayHost() {
        if (parentMenu != null && parentMenu.parentActionBar != null
                && (subMenuOverlayProvider != null || parentMenu.parentActionBar.isMenuOverlayFallbackAllowed())) {
            return parentMenu.parentActionBar;
        }
        return null;
    }

    public void setSearchFieldColors(int textColor, int hintColor) {
        if (searchField != null) {
            searchField.setTextColor(textColor);
            searchField.setCursorColor(textColor);
            searchField.setHintTextColor(hintColor);
        }
        if (searchFieldCaption != null) {
            searchFieldCaption.setTextColor(textColor);
        }
    }

    boolean canOpenSubMenuOverlay() {
        return !(parentMenu != null && parentMenu.isActionMode && parentMenu.parentActionBar != null && !parentMenu.parentActionBar.isActionModeShowed());
    }

    /** Opens or closes the sub menu in the overlay; false when it has none, then the popup window is used. */
    private boolean toggleSubMenuInOverlay(@Nullable View topView, @Nullable View fromView) {
        if (topView != null && !(topView instanceof ActionBarMenuSubItem)) {
            return false;
        }
        final MenuOverlayHost host = getSubMenuOverlayHost();
        final SimpleActionBarMenuOverlay overlay = host != null ? getSubMenuOverlay() : null;
        if (overlay == null || popupWindow != null && popupWindow.isShowing()) {
            return false;
        }
        layoutLazyItems();
        if (!hasSubMenu() || !canOpenSubMenuOverlay()) {
            return true;
        }
        final ActionBarMenuItem anchor = fromView instanceof ActionBarMenuItem ? (ActionBarMenuItem) fromView : this;
        if ((overlay.isShown(this) || (anchor != this && overlay.isShown(anchor))) && overlay.isOpened()) {
            overlay.close(true);
            return true;
        }
        clearOverlayTopView();
        processedPopupClick = false;
        if (subMenuDelegate != null) {
            subMenuDelegate.onShowSubMenu();
        }
        final ActionBarPopupWindow.ActionBarPopupWindowLayout layout = getPopupLayout();
        if (layout != null) {
            layout.setTopView(null);
            if (topView != null && layout.linearLayout != null) {
                AndroidUtilities.removeFromParent(topView);
                layout.linearLayout.addView(topView, 0, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
                overlayTopView = topView;
            }
        }
        overlayAnchorItem = anchor != this ? anchor : null;
        suppressOverlayClosed = true;
        try {
            overlay.open(host, anchor, layout);
        } finally {
            suppressOverlayClosed = false;
        }
        overlay.setOnClosed(anchor != this ? this::onOverlayMenuClosed : null);
        return true;
    }

    @Nullable
    private SimpleActionBarMenuOverlay getShownSubMenuOverlay() {
        final MenuOverlayHost host = getSubMenuOverlayHost();
        SimpleActionBarMenuOverlay overlay = host != null ? host.getOpenMenuOverlay() : null;
        if (overlay == null && parentMenu != null && parentMenu.parentActionBar != null) {
            overlay = parentMenu.parentActionBar.getOpenMenuOverlay();
        }
        if (overlay == null) {
            return null;
        }
        return (overlay.isShown(this) || (overlayAnchorItem != null && overlay.isShown(overlayAnchorItem))) ? overlay : null;
    }

    void onOverlayMenuClosed() {
        if (suppressOverlayClosed) {
            return;
        }
        clearOverlayTopView();
        overlayAnchorItem = null;
        pendingInitialHoverSync = false;
        clearLastDragHighlight();
        clearHoverSelection(selectedMenuView);
        selectedMenuView = null;
        onDismiss();
        if (subMenuDelegate != null) {
            subMenuDelegate.onHideSubMenu();
        }
    }

    public void toggleSubMenu(View topView, View fromView) {
        toggleSubMenu(topView, fromView, false);
    }

    public void toggleSubMenu(View topView, View fromView, boolean fromStickersAlert) {
        if (toggleSubMenuInOverlay(topView, fromView)) {
            return;
        }
        clearOverlayTopView();
        if (popupWindow == null || !popupWindow.isShowing()) {
            layoutLazyItems();
        }
        if (popupLayout == null || parentMenu != null && parentMenu.isActionMode && parentMenu.parentActionBar != null && !parentMenu.parentActionBar.isActionModeShowed()) {
            return;
        }
        if (showMenuRunnable != null) {
            AndroidUtilities.cancelRunOnUIThread(showMenuRunnable);
            showMenuRunnable = null;
        }
        if (popupWindow != null && popupWindow.isShowing()) {
            popupWindow.dismiss();
            return;
        }

        showSubMenuFrom = fromView;
        popupLayout.setDragSelectEnabled(true);

        if (subMenuDelegate != null) {
            subMenuDelegate.onShowSubMenu();
        }
        if (popupLayout.getParent() != null) {
            ((ViewGroup) popupLayout.getParent()).removeView(popupLayout);
        }
        ViewGroup container = popupLayout;
        View setMinWidth = null;
        if (topView != null) {
            LinearLayout linearLayout = new LinearLayout(getContext()) {
                @Override
                protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    popupLayout.measure(widthMeasureSpec, heightMeasureSpec);
                    if (popupLayout.getSwipeBack() != null) {
                        topView.getLayoutParams().width = popupLayout.getSwipeBack().getChildAt(0).getMeasuredWidth();
                    } else {
                        topView.getLayoutParams().width = popupLayout.getMeasuredWidth() - AndroidUtilities.dp(16);
                    }
                    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                }
            };
            linearLayout.setOrientation(LinearLayout.VERTICAL);
            FrameLayout frameLayout = new FrameLayout(getContext());
            setMinWidth = frameLayout;
            frameLayout.setAlpha(0f);
            frameLayout.animate().alpha(1f).setDuration(100).setStartDelay(popupLayout.shownFromBottom ? 165 : 0).start();
            if (topView.getParent() instanceof ViewGroup) {
                ((ViewGroup) topView.getParent()).removeView(topView);
            }
            if (topView instanceof ActionBarMenuSubItem || topView instanceof LinearLayout) {
                if (subMenuFactory != null) {
                    frameLayout.setBackground(subMenuFactory.create(popupLayout, true)
                        .setColorProvider(subMenuProvider)
                        .setRadius(dp(12))
                        .setPadding(dp(8))
                        .setHasPadding(true));
                } else {
                    Drawable drawable = ContextCompat.getDrawable(getContext(), R.drawable.popup_fixed_alert4).mutate();
                    drawable.setColorFilter(new PorterDuffColorFilter(popupLayout.getBackgroundColor(), PorterDuff.Mode.MULTIPLY));
                    frameLayout.setBackground(drawable);
                }
            }
            frameLayout.addView(topView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            linearLayout.addView(frameLayout, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            linearLayout.addView(popupLayout, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, -10, 0, 0));
            container = linearLayout;
            popupLayout.setTopView(frameLayout);
        } else {
            popupLayout.setTopView(null);
        }

        if (subMenuFactory != null && app.exteraless.appearance.LiquidGlassTuning.isActive()) {
            ItemOptions.setGapCollapsedForGlass(popupLayout, true);
        } else {
            ItemOptions.setGapCollapsedForGlass(popupLayout, false);
            if (subMenuFactory != null) {
                ItemOptions.setGapBackgroundColor(popupLayout, Theme.multAlpha(getThemedColor(Theme.key_actionBarDefaultSubmenuItem), 0.06f));
            }
        }

        popupWindow = new ActionBarPopupWindow(container, LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT);
        if (animationEnabled) {
            popupWindow.setAnimationStyle(0);
        } else {
            popupWindow.setAnimationStyle(R.style.PopupAnimation);
        }
        if (!animationEnabled) {
            popupWindow.setAnimationEnabled(animationEnabled);
        }
        popupWindow.setOutsideTouchable(true);
        popupWindow.setClippingEnabled(true);
        if (layoutInScreen) {
            popupWindow.setLayoutInScreen(true);
        }
        popupWindow.setInputMethodMode(ActionBarPopupWindow.INPUT_METHOD_NOT_NEEDED);
        popupWindow.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED);
        container.setFocusableInTouchMode(true);
        container.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_MENU && event.getRepeatCount() == 0 && event.getAction() == KeyEvent.ACTION_UP && popupWindow != null && popupWindow.isShowing()) {
                popupWindow.dismiss();
                return true;
            }
            return false;
        });
        popupWindow.setOnDismissListener(() -> {
            onDismiss();
            if (subMenuDelegate != null) {
                subMenuDelegate.onHideSubMenu();
            }
        });

       // if (measurePopup) {
            if (fullWidthAnchorDropdown && anchor != null && anchor.getMeasuredWidth() > 0) {
                final int targetW = anchor.getMeasuredWidth();
                popupLayout.setMinimumWidth(targetW);
                popupWindow.setWidth(targetW);
                container.measure(MeasureSpec.makeMeasureSpec(targetW, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(AndroidUtilities.displaySize.y, MeasureSpec.AT_MOST));
            } else {
                container.measure(MeasureSpec.makeMeasureSpec(AndroidUtilities.displaySize.x - AndroidUtilities.dp(40), MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(AndroidUtilities.displaySize.y, MeasureSpec.AT_MOST));
            }
            if (setMinWidth != null && setMinWidth.getLayoutParams() != null && popupLayout.getSwipeBack() != null) {
                View mainScrollView = popupLayout.getSwipeBack().getChildAt(0);
                if (mainScrollView != null && mainScrollView.getMeasuredWidth() > 0) {
                    setMinWidth.getLayoutParams().width = mainScrollView.getMeasuredWidth() + AndroidUtilities.dp(16);
                }
            }
            measurePopup = false;
        //}
        processedPopupClick = false;
        popupWindow.setFocusable(true);
        updateOrShowPopup(true, container.getMeasuredWidth() == 0);
        popupLayout.updateRadialSelectors();
        if (popupLayout.getSwipeBack() != null) {
            popupLayout.getSwipeBack().closeForeground(false);
        }
        popupWindow.startAnimation(fromStickersAlert);
        if (dimMenu > 0) {
            popupWindow.dimBehind(dimMenu);
        }
    }

    public void setDimMenu(float dimAmount) {
        dimMenu = dimAmount;
    }

    public void toggleSubMenu() {
        toggleSubMenu(null, null);
    }

    public void setOnMenuDismiss(Utilities.Callback<Boolean> onMenuDismiss) {
        if (popupWindow != null) {
            popupWindow.setOnDismissListener(() -> {
                if (onMenuDismiss != null) {
                    onMenuDismiss.run(processedPopupClick);
                }
            });
        }
    }

    public void openSearch(boolean openKeyboard) {
        checkCreateSearchField();
        if (searchContainer == null || searchContainer.getVisibility() == VISIBLE || parentMenu == null) {
            return;
        }
        parentMenu.parentActionBar.onSearchFieldVisibilityChanged(toggleSearch(openKeyboard));
    }

    protected void onDismiss() {

    }

    public boolean isSearchFieldVisible() {
        return searchContainer != null && searchContainer.getVisibility() == VISIBLE;
    }

    public boolean isSearchFieldVisible2() {
        return searchContainer != null && searchContainer.getTag() != null;
    }

    AnimatorSet searchContainerAnimator;

    public boolean toggleSearch(boolean openKeyboard) {
        checkCreateSearchField();
        if (listener != null) {
            listener.onPreToggleSearch();
        }
        if (searchContainer == null || (listener != null && !listener.canToggleSearch())) {
            return false;
        }
        if (listener != null) {
            Animator animator = listener.getCustomToggleTransition();
            if (animator != null) {
                animator.start();
                return true;
            }
        }
        ArrayList<View> menuIcons = new ArrayList<>();
        for (int i = 0; i < parentMenu.getChildCount(); i++) {
            View view = parentMenu.getChildAt(i);
            if (view instanceof ActionBarMenuItem) {
                View iconView = ((ActionBarMenuItem) view).getIconView();
                if (iconView != null) {
                    menuIcons.add(iconView);
                }
            }
        }

        if (searchContainer.getTag() != null) {
            searchContainer.setTag(null);
            for (int i = 0; i < hiddenSearchSiblingItems.size(); i++) {
                View sibling = hiddenSearchSiblingItems.get(i);
                if (sibling.getParent() == parentMenu) {
                    sibling.setVisibility(VISIBLE);
                }
            }
            hiddenSearchSiblingItems.clear();
            if (searchContainerAnimator != null) {
                searchContainerAnimator.removeAllListeners();
                searchContainerAnimator.cancel();
            }
            final boolean iosMotion = app.exteraless.appearance.LiquidGlassTuning.motionEnabled();
            searchContainerAnimator = new AnimatorSet();
            searchContainerAnimator.playTogether(ObjectAnimator.ofFloat(searchContainer, View.ALPHA, searchContainer.getAlpha(), 0f));
            if (iosMotion) {
                searchContainer.setPivotX(LocaleController.isRTL ? 0f : (searchContainer.getWidth() > 0 ? searchContainer.getWidth() : searchContainer.getMeasuredWidth()));
                searchContainer.setPivotY((searchContainer.getHeight() > 0 ? searchContainer.getHeight() : AndroidUtilities.dp(48)) * 0.5f);
                searchContainerAnimator.playTogether(
                        ObjectAnimator.ofFloat(searchContainer, View.SCALE_X, 0.86f),
                        ObjectAnimator.ofFloat(searchContainer, View.SCALE_Y, 0.92f),
                        ObjectAnimator.ofFloat(searchContainer, View.TRANSLATION_X, AndroidUtilities.dp(LocaleController.isRTL ? -10 : 10)));
            }
            for (int i = 0; i < menuIcons.size(); i++) {
                menuIcons.get(i).setAlpha(0f);
                searchContainerAnimator.playTogether(ObjectAnimator.ofFloat(menuIcons.get(i), View.ALPHA, menuIcons.get(i).getAlpha(), 1f));
            }
            searchContainerAnimator.setDuration(iosMotion ? 200 : 150);
            if (iosMotion) {
                searchContainerAnimator.setInterpolator(CubicBezierInterpolator.EASE_BOTH);
            }
            searchContainerAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    searchContainer.setAlpha(0);
                    searchContainer.setScaleX(1f);
                    searchContainer.setScaleY(1f);
                    searchContainer.setTranslationX(0f);
                    for (int i = 0; i < menuIcons.size(); i++) {
                        menuIcons.get(i).setAlpha(1f);
                    }
                    searchContainer.setVisibility(View.GONE);
                }
            });
            searchContainerAnimator.start();

            searchField.clearFocus();
            setVisibility(VISIBLE);
            if (!currentSearchFilters.isEmpty()) {
                if (listener != null) {
                    for (int i = 0; i < currentSearchFilters.size(); i++) {
                        if (currentSearchFilters.get(i).removable) {
                            listener.onSearchFilterCleared(currentSearchFilters.get(i));
                        }
                    }
                }
//                clearSearchFilters();
            }
            if (listener != null) {
                listener.onSearchCollapse();
            }
            if (openKeyboard) {
                AndroidUtilities.hideKeyboard(searchField);
            }
            parentMenu.requestLayout();
            requestLayout();
            return false;
        } else {
            final boolean iosMotion = app.exteraless.appearance.LiquidGlassTuning.motionEnabled();
            searchContainer.setVisibility(VISIBLE);
            searchContainer.setAlpha(0);
            if (iosMotion) {
                float pivotX = LocaleController.isRTL ? 0f : (searchContainer.getWidth() > 0 ? searchContainer.getWidth() : (searchContainer.getMeasuredWidth() > 0 ? searchContainer.getMeasuredWidth() : AndroidUtilities.displaySize.x));
                float pivotY = (searchContainer.getHeight() > 0 ? searchContainer.getHeight() : AndroidUtilities.dp(48)) * 0.5f;
                searchContainer.setPivotX(pivotX);
                searchContainer.setPivotY(pivotY);
                searchContainer.setScaleX(0.82f);
                searchContainer.setScaleY(0.90f);
                searchContainer.setTranslationX(AndroidUtilities.dp(LocaleController.isRTL ? -14 : 14));
            } else {
                searchContainer.setScaleX(1f);
                searchContainer.setScaleY(1f);
                searchContainer.setTranslationX(0f);
            }
            if (searchContainerAnimator != null) {
                searchContainerAnimator.removeAllListeners();
                searchContainerAnimator.cancel();
            }
            searchContainerAnimator = new AnimatorSet();
            searchContainerAnimator.playTogether(ObjectAnimator.ofFloat(searchContainer, View.ALPHA, searchContainer.getAlpha(), 1f));
            if (iosMotion) {
                searchContainerAnimator.playTogether(
                        ObjectAnimator.ofFloat(searchContainer, View.SCALE_X, 1f),
                        ObjectAnimator.ofFloat(searchContainer, View.SCALE_Y, 1f),
                        ObjectAnimator.ofFloat(searchContainer, View.TRANSLATION_X, 0f));
            }
            for (int i = 0; i < menuIcons.size(); i++) {
                searchContainerAnimator.playTogether(ObjectAnimator.ofFloat(menuIcons.get(i), View.ALPHA, menuIcons.get(i).getAlpha(), 0f));
            }
            searchContainerAnimator.setDuration(iosMotion ? 280 : 150);
            if (iosMotion) {
                searchContainerAnimator.setInterpolator(new CubicBezierInterpolator(0.22, 1.04, 0.36, 1.0));
            }
            searchContainerAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    searchContainer.setAlpha(1f);
                    searchContainer.setScaleX(1f);
                    searchContainer.setScaleY(1f);
                    searchContainer.setTranslationX(0f);
                    for (int i = 0; i < menuIcons.size(); i++) {
                        menuIcons.get(i).setAlpha(0f);
                    }
                }
            });
            searchContainerAnimator.start();
            hiddenSearchSiblingItems.clear();
            for (int i = 0; i < parentMenu.getChildCount(); i++) {
                View view = parentMenu.getChildAt(i);
                if (view != this && view instanceof ActionBarMenuItem && view.getVisibility() == VISIBLE) {
                    hiddenSearchSiblingItems.add(view);
                    view.setVisibility(GONE);
                }
            }
            setVisibility(GONE);
            clearSearchFilters();
            searchField.setText("");
            searchField.requestFocus();
            if (openKeyboard) {
                AndroidUtilities.showKeyboard(searchField);
            }
            searchContainer.setTag(1);
            if (listener != null) {
                listener.onSearchExpand();
            }
            return true;
        }
    }

    public void removeSearchFilter(FiltersView.MediaFilterData filter) {
        if (!filter.removable) {
            return;
        }
        currentSearchFilters.remove(filter);
        if (selectedFilterIndex < 0 || selectedFilterIndex > currentSearchFilters.size() - 1) {
            selectedFilterIndex = currentSearchFilters.size() - 1;
        }
        onFiltersChanged();
        searchField.hideActionMode();
    }
    public void addSearchFilter(FiltersView.MediaFilterData filter) {
        currentSearchFilters.add(filter);
        if (searchContainer.getTag() != null) {
            selectedFilterIndex = currentSearchFilters.size() - 1;
        }
        onFiltersChanged();
    }

    public void clearSearchFilters() {
        for (int i = 0; i < currentSearchFilters.size(); i++) {
            if (currentSearchFilters.get(i).removable) {
                currentSearchFilters.remove(i);
                i--;
            }
        }
        onFiltersChanged();
    }

    private void onFiltersChanged() {
        boolean visible = !currentSearchFilters.isEmpty();
        ArrayList<FiltersView.MediaFilterData> localFilters = new ArrayList<>(currentSearchFilters);

        if (searchContainer != null && searchContainer.getTag() != null) {
            TransitionSet transition = new TransitionSet();
            ChangeBounds changeBounds = new ChangeBounds();
            changeBounds.setDuration(150);
            transition.addTransition(new Visibility() {
                        @Override
                        public Animator onAppear(ViewGroup sceneRoot, View view, TransitionValues startValues, TransitionValues endValues) {
                            if (view instanceof SearchFilterView) {
                                AnimatorSet set = new AnimatorSet();
                                set.playTogether(
                                        ObjectAnimator.ofFloat(view, View.ALPHA, 0, 1f),
                                        ObjectAnimator.ofFloat(view, View.SCALE_X, 0.5f, 1f),
                                        ObjectAnimator.ofFloat(view, View.SCALE_Y, 0.5f, 1f)
                                );
                                set.setInterpolator(CubicBezierInterpolator.DEFAULT);
                                return set;
                            }
                            return ObjectAnimator.ofFloat(view, View.ALPHA, 0, 1f);
                        }
                        @Override
                        public Animator onDisappear(ViewGroup sceneRoot, View view, TransitionValues startValues, TransitionValues endValues) {
                            if (view instanceof SearchFilterView) {
                                AnimatorSet set = new AnimatorSet();
                                set.playTogether(
                                        ObjectAnimator.ofFloat(view, View.ALPHA, view.getAlpha(), 0f),
                                        ObjectAnimator.ofFloat(view, View.SCALE_X,  view.getScaleX(), 0.5f),
                                        ObjectAnimator.ofFloat(view, View.SCALE_Y,  view.getScaleX(), 0.5f)
                                );
                                set.setInterpolator(CubicBezierInterpolator.DEFAULT);
                                return set;
                            }
                            return ObjectAnimator.ofFloat(view, View.ALPHA, 1f, 0);
                        }
                    }.setDuration(150)).addTransition(changeBounds);
            transition.setOrdering(TransitionSet.ORDERING_TOGETHER);
            transition.setInterpolator(CubicBezierInterpolator.EASE_OUT);
            transition.addListener(new Transition.TransitionListener() {
                @Override
                public void onTransitionStart(Transition transition) {
                    notificationsLocker.lock();
                }

                @Override
                public void onTransitionEnd(Transition transition) {
                    notificationsLocker.unlock();
                }

                @Override
                public void onTransitionCancel(Transition transition) {
                    notificationsLocker.unlock();
                }

                @Override
                public void onTransitionPause(Transition transition) {

                }

                @Override
                public void onTransitionResume(Transition transition) {

                }
            });
            TransitionManager.beginDelayedTransition(searchFilterLayout, transition);
        }

        if (searchFilterLayout != null) {
            for (int i = 0; i < searchFilterLayout.getChildCount(); i++) {
                boolean removed = localFilters.remove(((SearchFilterView) searchFilterLayout.getChildAt(i)).getFilter());
                if (!removed) {
                    searchFilterLayout.removeViewAt(i);
                    i--;
                }
            }
        }

        for (int i = 0; i < localFilters.size(); i++) {
            FiltersView.MediaFilterData filter = localFilters.get(i);
            SearchFilterView searchFilterView;
            if (filter.reaction != null) {
                searchFilterView = new ReactionFilterView(getContext(), resourcesProvider, false);
            } else {
                searchFilterView = new SearchFilterView(getContext(), resourcesProvider, false);
            }
            searchFilterView.setData(filter);
            searchFilterView.setOnClickListener(view -> {
                int index = currentSearchFilters.indexOf(searchFilterView.getFilter());
                if (selectedFilterIndex != index) {
                    selectedFilterIndex = index;
                    onFiltersChanged();
                    return;
                }
                if (searchFilterView.getFilter().removable) {
                    if (!searchFilterView.isSelectedForDelete()) {
                        searchFilterView.setSelectedForDelete(true);
                    } else {
                        FiltersView.MediaFilterData filterToRemove = searchFilterView.getFilter();
                        removeSearchFilter(filterToRemove);
                        if (listener != null) {
                            listener.onSearchFilterCleared(filterToRemove);
                            listener.onTextChanged(searchField);
                        }
                    }
                }
            });
            searchFilterLayout.addView(searchFilterView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, 0, 0, 0, 6, 0));
        }

        if (searchFilterLayout != null) {
            for (int i = 0; i < searchFilterLayout.getChildCount(); i++) {
                ((SearchFilterView) searchFilterLayout.getChildAt(i)).setExpanded(i == selectedFilterIndex);
            }
        }

        if (searchFilterLayout != null) {
            searchFilterLayout.setTag(visible ? 1 : null);
        }

        float oldX = searchField.getX();
        if (searchContainer.getTag() != null) {
            searchField.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    searchField.getViewTreeObserver().removeOnPreDrawListener(this);
                    if (searchField.getX() != oldX) {
                        searchField.setTranslationX(oldX - searchField.getX());
                    }
                    searchField.animate().translationX(0).setDuration(250).setStartDelay(0).setInterpolator(CubicBezierInterpolator.DEFAULT).start();
                    return true;
                }
            });
        }
        checkClearButton();
    }

    public static boolean checkRtl(String string) {
        if (TextUtils.isEmpty(string)) {
            return false;
        }
        char c = string.charAt(0);
        return c >= 0x590 && c <= 0x6ff;
    }

    public boolean isSubMenuShowing() {
        final SimpleActionBarMenuOverlay overlay = getShownSubMenuOverlay();
        if (overlay != null) {
            return overlay.isOpened();
        }
        return (popupWindow != null && popupWindow.isShowing())
                || (externalPopupWindow != null && externalPopupWindow.isShowing());
    }

    /**
     * Занимает ли пункт место при центрированном заголовке.
     * Наполовину прозрачный пункт считается видимым, только если он проявляется,
     * а не гаснет — иначе заголовок прыгает туда-обратно за время анимации.
     */
    public boolean isVisibleForCenterTitle() {
        if (getVisibility() != View.VISIBLE) {
            return false;
        }
        final float alpha = getAlpha();
        if (alpha >= 1.0f) {
            return true;
        }
        if (alpha <= 0.0f) {
            return false;
        }
        return centerTitleVisibleForPartialAlpha;
    }

    /**
     * Центрирование заголовка включается либо нашим ключом (порт exteraGram), либо
     * флагом NagramX, который читает ActionBar.isCentered(). Проверка нужна только чтобы
     * не дёргать лишний requestLayout при выключенной фиче.
     * (там ключ один — ExteraConfig.getCenterTitle()).
     */
    private static boolean isCenterTitleEnabled() {
        return app.exteraless.appearance.AppearanceConfig.centerTitle()
                || xyz.nextalone.nagram.NaConfig.INSTANCE.getCenterActionBarTitle().Bool();
    }

    @Override
    public void setAlpha(float alpha) {
        final boolean wasVisibleForCenterTitle = isVisibleForCenterTitle();
        final float oldAlpha = getAlpha();
        super.setAlpha(alpha);
        // Направление изменения альфы решает, считать ли полупрозрачный пункт видимым.
        if (alpha > oldAlpha) {
            centerTitleVisibleForPartialAlpha = true;
        } else if (alpha < oldAlpha) {
            centerTitleVisibleForPartialAlpha = false;
        }
        if (!isCenterTitleEnabled() || wasVisibleForCenterTitle == isVisibleForCenterTitle()) {
            return;
        }
        // Состав меню для раскладки изменился — пусть ActionBar пересчитает центр заголовка.
        final ViewParent parent = getParent();
        if (parent instanceof ActionBarMenu) {
            final ViewParent grandParent = parent.getParent();
            if (grandParent instanceof View) {
                ((View) grandParent).requestLayout();
            }
        }
    }

    /** Closes the open sub menu after a click on one of its items. */
    protected void dismissSubMenuOnClick() {
        final SimpleActionBarMenuOverlay overlay = getShownSubMenuOverlay();
        if (overlay != null) {
            overlay.close(true);
            return;
        }
        if (externalPopupWindow != null && externalPopupWindow.isShowing()) {
            externalPopupWindow.dismiss(allowCloseAnimation);
            return;
        }
        if (popupWindow != null) {
            popupWindow.dismiss(allowCloseAnimation);
        }
    }

    public void closeSubMenu() {
        final SimpleActionBarMenuOverlay overlay = getShownSubMenuOverlay();
        if (overlay != null) {
            overlay.close(true);
            return;
        }
        if (externalPopupWindow != null && externalPopupWindow.isShowing()) {
            externalPopupWindow.dismiss();
            return;
        }
        if (popupWindow != null && popupWindow.isShowing()) {
            popupWindow.dismiss();
        }
    }

    public void setIcon(Drawable drawable) {
        if (iconView == null) {
            return;
        }
        if (drawable instanceof RLottieDrawable) {
            iconView.setAnimation((RLottieDrawable) drawable);
        } else {
            iconView.setImageDrawable(drawable);
        }
        iconViewResId = 0;
    }

    public RLottieImageView getIconView() {
        return iconView;
    }

    public TextView getTextView() {
        return textView;
    }

    public void setIcon(int resId) {
        if (iconView == null) {
            return;
        }
        iconView.setImageResource(iconViewResId = resId);
        setDefaultDragOpenForMoreIcon(resId == R.drawable.ic_ab_other);
    }

    public void setIcon(int resId, boolean animated) {
        if (iconView == null || iconViewResId == resId) {
            return;
        }
        if (animated) {
            AndroidUtilities.updateImageViewImageAnimated(iconView, iconViewResId = resId);
        } else {
            iconView.setImageResource(iconViewResId = resId);
        }
        setDefaultDragOpenForMoreIcon(resId == R.drawable.ic_ab_other);
    }

    public void setText(CharSequence text) {
        if (textView == null) {
            return;
        }
        textView.setText(text);
    }

    public View getContentView() {
        return iconView != null ? iconView : textView;
    }

    public void setSearchFieldHint(CharSequence hint) {
        searchFieldHint = hint;
        if (searchFieldCaption == null) {
            return;
        }
        searchField.setHint(hint);
        setContentDescription(hint);
    }

    public void setSearchFieldText(CharSequence text, boolean animated) {
        searchFieldText = text;
        if (searchFieldCaption == null) {
            return;
        }
        animateClear = animated;
        searchField.setText(text);
        if (!TextUtils.isEmpty(text)) {
            searchField.setSelection(text.length());
        }
    }

    public void onSearchPressed() {
        if (listener != null) {
            listener.onSearchPressed(searchField);
        }
    }

    public EditTextBoldCursor getSearchField() {
        checkCreateSearchField();
        return searchField;
    }

    public ActionBarMenuItem setOverrideMenuClick(boolean value) {
        overrideMenuClick = value;
        return this;
    }

    public ActionBarMenuItem setIsSearchField(boolean value) {
        return setIsSearchField(value, false);
    }

    public void setSearchAdditionalButton(View searchAdditionalButton) {
        this.searchAdditionalButton = searchAdditionalButton;
    }

    public ActionBarMenuItem setIsSearchField(boolean value, boolean wrapInScrollView) {
        if (parentMenu == null) {
            return this;
        }
        isSearchField = value;
        wrapSearchInScrollView = wrapInScrollView;
        return this;
    }

    private void checkCreateSearchField() {
        if (searchContainer == null && isSearchField) {
            searchContainer = new FrameLayout(getContext()) {

                private boolean ignoreRequestLayout;

                @Override
                public void setVisibility(int visibility) {
                    super.setVisibility(visibility);
                    if (clearButton != null) {
                        clearButton.setVisibility(visibility);
                    }
                    if (searchAdditionalButton != null) {
                        searchAdditionalButton.setVisibility(visibility);
                    }
                    if (wrappedSearchFrameLayout != null) {
                        wrappedSearchFrameLayout.setVisibility(visibility);
                    }
                }

                @Override
                public void setAlpha(float alpha) {
                    super.setAlpha(alpha);
                    if (clearButton != null && clearButton.getTag() != null) {
                        clearButton.setAlpha(alpha);
                        clearButton.setScaleX(alpha);
                        clearButton.setScaleY(alpha);
                    }
                }

                @Override
                protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    if (!wrapSearchInScrollView) {
                        measureChildWithMargins(clearButton, widthMeasureSpec, 0, heightMeasureSpec, 0);
                        if (searchAdditionalButton != null) {
                            measureChildWithMargins(searchAdditionalButton, widthMeasureSpec, 0, heightMeasureSpec, 0);
                        }
                    }
                    int width;
                    if (!LocaleController.isRTL) {
                        final int pillInset = (parentMenu != null && parentMenu.parentActionBar != null
                                && parentMenu.parentActionBar.isSearchPillHost()) ? AndroidUtilities.dp(12) : 0;
                        if (searchFieldCaption.getVisibility() == VISIBLE) {
                            measureChildWithMargins(searchFieldCaption, widthMeasureSpec, MeasureSpec.getSize(widthMeasureSpec) / 2, heightMeasureSpec, 0);
                            width = pillInset + searchFieldCaption.getMeasuredWidth() + AndroidUtilities.dp(4);
                        } else {
                            width = pillInset;
                        }
                        int minWidth = MeasureSpec.getSize(widthMeasureSpec);
                        ignoreRequestLayout = true;
                        measureChildWithMargins(searchFilterLayout, widthMeasureSpec, width, heightMeasureSpec, 0);
                        int filterWidth = searchFilterLayout.getVisibility() == View.VISIBLE ? searchFilterLayout.getMeasuredWidth() : 0;
                        measureChildWithMargins(searchField, widthMeasureSpec, width + filterWidth + (searchAdditionalButton != null ? searchAdditionalButton.getMeasuredWidth() : 0), heightMeasureSpec, 0);
                        ignoreRequestLayout = false;
                        setMeasuredDimension(Math.max(filterWidth + searchField.getMeasuredWidth(), minWidth), MeasureSpec.getSize(heightMeasureSpec));
                    } else {
                        if (searchFieldCaption.getVisibility() == VISIBLE) {
                            measureChildWithMargins(searchFieldCaption, widthMeasureSpec, MeasureSpec.getSize(widthMeasureSpec) / 2, heightMeasureSpec, 0);
                            width = searchFieldCaption.getMeasuredWidth() + AndroidUtilities.dp(4);
                        } else {
                            width = 0;
                        }
                        int minWidth = MeasureSpec.getSize(widthMeasureSpec);
                        ignoreRequestLayout = true;
                        measureChildWithMargins(searchFilterLayout, widthMeasureSpec, width, heightMeasureSpec, 0);
                        int filterWidth = searchFilterLayout.getVisibility() == View.VISIBLE ? searchFilterLayout.getMeasuredWidth() : 0;
                        measureChildWithMargins(searchField, MeasureSpec.makeMeasureSpec(minWidth - AndroidUtilities.dp(12), MeasureSpec.UNSPECIFIED), width + filterWidth, heightMeasureSpec, 0);
                        ignoreRequestLayout = false;
                        setMeasuredDimension(Math.max(filterWidth + searchField.getMeasuredWidth(), minWidth), MeasureSpec.getSize(heightMeasureSpec));
                    }
                }

                @Override
                public void requestLayout() {
                    if (ignoreRequestLayout) {
                        return;
                    }
                    super.requestLayout();
                }

                @Override
                protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                    super.onLayout(changed, left, top, right, bottom);
                    int x;
                    if (LocaleController.isRTL) {
                        x = 0;
                    } else {
                        final int pillInset = (parentMenu != null && parentMenu.parentActionBar != null
                                && parentMenu.parentActionBar.isSearchPillHost()) ? AndroidUtilities.dp(18) : 0;
                        if (searchFieldCaption.getVisibility() == VISIBLE) {
                            if (pillInset > 0) {
                                searchFieldCaption.layout(pillInset, searchFieldCaption.getTop(),
                                        pillInset + searchFieldCaption.getMeasuredWidth(), searchFieldCaption.getBottom());
                            }
                            x = pillInset + searchFieldCaption.getMeasuredWidth() + AndroidUtilities.dp(4);
                        } else {
                            x = pillInset;
                        }
                    }
                    if (searchFilterLayout.getVisibility() == VISIBLE) {
                        x += searchFilterLayout.getMeasuredWidth();
                    }
                    searchField.layout(x, searchField.getTop(), x + searchField.getMeasuredWidth(), searchField.getBottom());
                }
            };
            searchContainer.setClipChildren(searchItemPaddingStart != 0);
            searchContainer.setClickable(true);
            wrappedSearchFrameLayout = null;
            if (wrapSearchInScrollView) {
                wrappedSearchFrameLayout = new FrameLayout(getContext());
                HorizontalScrollView horizontalScrollView = new HorizontalScrollView(getContext()) {

                    boolean isDragging;

                    @Override
                    public boolean onInterceptTouchEvent(MotionEvent ev) {
                        checkDragg(ev);
                        return super.onInterceptTouchEvent(ev);
                    }

                    @Override
                    public boolean onTouchEvent(MotionEvent ev) {
                        checkDragg(ev);
                        return super.onTouchEvent(ev);
                    }

                    private void checkDragg(MotionEvent ev) {
                        if (ev.getAction() == MotionEvent.ACTION_DOWN) {
                            isDragging = true;
                        } else if (ev.getAction() == MotionEvent.ACTION_UP || ev.getAction() == MotionEvent.ACTION_CANCEL) {
                            isDragging = false;
                        }
                    }

                    @Override
                    protected void onOverScrolled(int scrollX, int scrollY, boolean clampedX, boolean clampedY) {
                        if (!isDragging) {
                            return;
                        }
                        super.onOverScrolled(scrollX, scrollY, clampedX, clampedY);
                    }
                };
                horizontalScrollView.addView(searchContainer, LayoutHelper.createScroll(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, 0));
                horizontalScrollView.setHorizontalScrollBarEnabled(false);
                horizontalScrollView.setClipChildren(searchItemPaddingStart != 0);
                wrappedSearchFrameLayout.addView(horizontalScrollView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, 0, 0, 0, 48, 0));
                parentMenu.addView(wrappedSearchFrameLayout, 0, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1.0f, searchItemPaddingStart, 0, 0, 0));
            } else {
                parentMenu.addView(searchContainer, 0, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1.0f, searchItemPaddingStart + 6, 0, searchRightMargin, 0));
            }
            searchContainer.setVisibility(GONE);

            searchFieldCaption = new TextView(getContext());
            searchFieldCaption.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
            ThemeBind.textColor(searchFieldCaption, Theme.key_actionBarDefaultSearch, resourcesProvider);
            searchFieldCaption.setSingleLine(true);
            searchFieldCaption.setEllipsize(TextUtils.TruncateAt.END);
            searchFieldCaption.setVisibility(GONE);
            searchFieldCaption.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);

            searchField = new EditTextBoldCursor(getContext()) {

                @Override
                protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                    int minWidth = MeasureSpec.getSize(widthMeasureSpec);
                    setMeasuredDimension(Math.max(minWidth, getMeasuredWidth()) + AndroidUtilities.dp(3), getMeasuredHeight());
                }

                @Override
                protected void onSelectionChanged(int selStart, int selEnd) {
                    super.onSelectionChanged(selStart, selEnd);
                }

                @Override
                public boolean onKeyDown(int keyCode, KeyEvent event) {
                    if (keyCode == KeyEvent.KEYCODE_DEL && searchField.length() == 0 && ((searchFieldCaption.getVisibility() == VISIBLE && searchFieldCaption.length() > 0) || hasRemovableFilters())) {
                        if (hasRemovableFilters()) {
                            FiltersView.MediaFilterData filterToRemove = currentSearchFilters.get(currentSearchFilters.size() - 1);
                            if (listener != null) {
                                listener.onSearchFilterCleared(filterToRemove);
                            }
                            removeSearchFilter(filterToRemove);
                        } else {
                            clearButton.callOnClick();
                        }
                        return true;
                    }
                    return super.onKeyDown(keyCode, event);
                }

                @Override
                public boolean onTouchEvent(MotionEvent event) {
                    boolean result = super.onTouchEvent(event);
                    if (event.getAction() == MotionEvent.ACTION_UP) { //hack to fix android bug with not opening keyboard
                        if (!AndroidUtilities.showKeyboard(this)) {
                            clearFocus();
                            requestFocus();
                        }
                    }
                    return result;
                }
            };
            searchField.setScrollContainer(false);
            searchField.setCursorWidth(1.5f);
            ThemeBind.cursorColor(searchField, Theme.key_actionBarDefaultSearch, resourcesProvider);
            searchField.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
            ThemeBind.hintTextColor(searchField, Theme.key_actionBarDefaultSearchPlaceholder, resourcesProvider);
            ThemeBind.textColor(searchField, Theme.key_actionBarDefaultSearch, resourcesProvider);
            searchField.setSingleLine(true);
            searchField.setBackgroundResource(0);
            searchField.setPadding(0, 0, 0, 0);
            int inputType = searchField.getInputType() | EditorInfo.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
            searchField.setInputType(inputType);
            if (Build.VERSION.SDK_INT < 23) {
                searchField.setCustomSelectionActionModeCallback(new ActionMode.Callback() {
                    public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
                        return false;
                    }

                    public void onDestroyActionMode(ActionMode mode) {

                    }

                    public boolean onCreateActionMode(ActionMode mode, Menu menu) {
                        return false;
                    }

                    public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
                        return false;
                    }
                });
            }
            searchField.setOnEditorActionListener((v, actionId, event) -> {
                if (event != null && (event.getAction() == KeyEvent.ACTION_UP && event.getKeyCode() == KeyEvent.KEYCODE_SEARCH || event.getAction() == KeyEvent.ACTION_DOWN && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                    AndroidUtilities.hideKeyboard(searchField);
                    if (listener != null) {
                        listener.onSearchPressed(searchField);
                    }
                }
                return false;
            });
            searchField.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {

                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (ignoreOnTextChange) {
                        ignoreOnTextChange = false;
                        return;
                    }
                    if (listener != null) {
                        listener.onTextChanged(searchField);
                    }
                    checkClearButton();
                    if (!currentSearchFilters.isEmpty()) {
                        if (!TextUtils.isEmpty(searchField.getText()) && selectedFilterIndex >= 0) {
                            selectedFilterIndex = -1;
                            onFiltersChanged();
                        }
                    }
                }

                @Override
                public void afterTextChanged(Editable s) {

                }
            });

            searchField.setImeOptions(EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NAVIGATE_PREVIOUS | EditorInfo.IME_FLAG_NAVIGATE_NEXT);
            searchField.setTextIsSelectable(false);
            ThemeBind.highlightColor(searchField, Theme.key_chat_inTextSelectionHighlight, resourcesProvider);
            ThemeBind.editHandlesColor(searchField, Theme.key_chat_TextSelectionCursor, resourcesProvider);

            if (searchFieldHint != null) {
                searchField.setHint(searchFieldHint);
                setContentDescription(searchFieldHint);
            }
            if (searchFieldText != null) {
                searchField.setText(searchFieldText);
            }

            searchFilterLayout = new LinearLayout(getContext());
            searchFilterLayout.setOrientation(LinearLayout.HORIZONTAL);
            searchFilterLayout.setVisibility(View.VISIBLE);
            if (!LocaleController.isRTL) {
                searchContainer.addView(searchFieldCaption, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 36, Gravity.CENTER_VERTICAL | Gravity.LEFT, 0, 5.5f, 0, 0));
                searchContainer.addView(searchField, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 36, Gravity.CENTER_VERTICAL, 6, 0, wrapSearchInScrollView ? 0 : 48, 0));
                searchContainer.addView(searchFilterLayout, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 32, Gravity.CENTER_VERTICAL, 0, 0, 48, 0));
            } else {
                searchContainer.addView(searchFilterLayout, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 32, Gravity.CENTER_VERTICAL, 0, 0, 48, 0));
                searchContainer.addView(searchField, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 36, Gravity.CENTER_VERTICAL, 0, 0, wrapSearchInScrollView ? 0 : 48, 0));
                searchContainer.addView(searchFieldCaption, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 36, Gravity.CENTER_VERTICAL | Gravity.RIGHT, 0, 5.5f, 48, 0));
            }
            searchFilterLayout.setClipChildren(false);

            clearButton = new ImageView(getContext()) {
                @Override
                protected void onDetachedFromWindow() {
                    super.onDetachedFromWindow();
                    clearAnimation();
                    if (getTag() == null) {
                        clearButton.setVisibility(INVISIBLE);
                        clearButton.setAlpha(0.0f);
                        clearButton.setRotation(45);
                        clearButton.setScaleX(0.0f);
                        clearButton.setScaleY(0.0f);
                    } else {
                        clearButton.setAlpha(1.0f);
                        clearButton.setRotation(0);
                        clearButton.setScaleX(1.0f);
                        clearButton.setScaleY(1.0f);
                    }
                }

                @Override
                public void draw(Canvas canvas) {
                    getBackground().draw(canvas);
                    super.draw(canvas);
                }
            };
            clearButton.setImageDrawable(progressDrawable = new CloseProgressDrawable2() {
                @Override
                public int getCurrentColor() {
                    return parentMenu.parentActionBar.itemsColor;
                }
            });
            clearButton.setBackground(Theme.createSelectorDrawable(parentMenu.parentActionBar.itemsActionModeBackgroundColor, 1));
            clearButton.setScaleType(ImageView.ScaleType.CENTER);
            clearButton.setAlpha(0.0f);
            clearButton.setRotation(45);
            clearButton.setScaleX(0.0f);
            clearButton.setScaleY(0.0f);
            clearButton.setOnClickListener(v -> {
                if (searchField.length() != 0) {
                    searchField.setText("");
                } else if (hasRemovableFilters()) {
                    searchField.hideActionMode();
                    for (int i = 0; i < currentSearchFilters.size(); i++) {
                        if (listener != null && currentSearchFilters.get(i).removable) {
                            listener.onSearchFilterCleared(currentSearchFilters.get(i));
                        }
                    }
                    clearSearchFilters();
                } else if (searchFieldCaption != null && searchFieldCaption.getVisibility() == VISIBLE && (listener == null || listener.canClearCaption())) {
                    searchFieldCaption.setVisibility(GONE);
                    if (listener != null) {
                        listener.onCaptionCleared();
                    }
                }
                searchField.requestFocus();
                AndroidUtilities.showKeyboard(searchField);
            });
            clearButton.setContentDescription(LocaleController.getString(R.string.ClearButton));
            if (wrapSearchInScrollView) {
                wrappedSearchFrameLayout.addView(clearButton, LayoutHelper.createFrame(48, LayoutHelper.MATCH_PARENT, Gravity.CENTER_VERTICAL | Gravity.RIGHT));
            } else {
                searchContainer.addView(clearButton, LayoutHelper.createFrame(48, LayoutHelper.MATCH_PARENT, Gravity.CENTER_VERTICAL | Gravity.RIGHT));
            }
        }
    }

    private boolean customClickListener;

    void setDefaultMenuClickListener(@Nullable OnClickListener l) {
        super.setOnClickListener(onClickListener = l);
        customClickListener = false;
    }

    public OnClickListener getOnClickListener() {
        return onClickListener;
    }

    @Override
    public void setOnClickListener(@Nullable OnClickListener l) {
        super.setOnClickListener(onClickListener = l);
        customClickListener = l != null;
    }

    private void checkClearButton() {
        if (clearButton != null) {
            if (!hasRemovableFilters() && TextUtils.isEmpty(searchField.getText()) &&
                    (listener == null || !listener.forceShowClear()) &&
                    (searchFieldCaption == null || searchFieldCaption.getVisibility() != VISIBLE || listener != null && !listener.showClearForCaption())) {
                if (clearButton.getTag() != null) {
                    clearButton.setTag(null);
                    if (clearButtonAnimator != null) {
                        clearButtonAnimator.cancel();
                    }
                    if (animateClear) {
                        AnimatorSet animator = new AnimatorSet().setDuration(180);
                        animator.setInterpolator(new DecelerateInterpolator());
                        ValueAnimator progressAnimator = ValueAnimator.ofFloat(0, 1);
                        progressAnimator.addUpdateListener(animation -> {
                            float val = (float) animation.getAnimatedValue();
                            if (searchAdditionalButton != null) {
                                searchAdditionalButton.setTranslationX(AndroidUtilities.dp(32) * val);
                            }
                        });
                        animator.playTogether(
                                ObjectAnimator.ofFloat(clearButton, View.ALPHA, 0f),
                                ObjectAnimator.ofFloat(clearButton, View.SCALE_X, 0f),
                                ObjectAnimator.ofFloat(clearButton, View.SCALE_Y, 0f),
                                ObjectAnimator.ofFloat(clearButton, View.ROTATION, 45),
                                progressAnimator
                        );
                        animator.addListener(new AnimatorListenerAdapter() {
                            @Override
                            public void onAnimationEnd(Animator animation) {
                                clearButton.setVisibility(INVISIBLE);

                                clearButtonAnimator = null;
                            }
                        });
                        animator.start();

                        clearButtonAnimator = animator;
                    } else {
                        clearButton.setAlpha(0.0f);
                        clearButton.setRotation(45);
                        clearButton.setScaleX(0.0f);
                        clearButton.setScaleY(0.0f);
                        clearButton.setVisibility(INVISIBLE);
                        animateClear = true;
                    }
                }
            } else {
                if (clearButton.getTag() == null) {
                    clearButton.setTag(1);
                    if (clearButtonAnimator != null) {
                        clearButtonAnimator.cancel();
                    }
                    clearButton.setVisibility(VISIBLE);
                    if (animateClear) {
                        AnimatorSet animator = new AnimatorSet().setDuration(180);
                        animator.setInterpolator(new DecelerateInterpolator());
                        ValueAnimator progressAnimator = ValueAnimator.ofFloat(1, 0);
                        progressAnimator.addUpdateListener(animation -> {
                            float val = (float) animation.getAnimatedValue();
                            if (searchAdditionalButton != null) {
                                searchAdditionalButton.setTranslationX(AndroidUtilities.dp(32) * val);
                            }
                        });
                        animator.playTogether(
                                ObjectAnimator.ofFloat(clearButton, View.ALPHA, 1f),
                                ObjectAnimator.ofFloat(clearButton, View.SCALE_X, 1f),
                                ObjectAnimator.ofFloat(clearButton, View.SCALE_Y, 1f),
                                ObjectAnimator.ofFloat(clearButton, View.ROTATION, 0),
                                progressAnimator
                        );
                        animator.addListener(new AnimatorListenerAdapter() {
                            @Override
                            public void onAnimationEnd(Animator animation) {
                                clearButtonAnimator = null;
                            }
                        });
                        animator.start();

                        clearButtonAnimator = animator;
                    } else {
                        clearButton.setAlpha(1.0f);
                        clearButton.setRotation(0);
                        clearButton.setScaleX(1.0f);
                        clearButton.setScaleY(1.0f);
                        if (searchAdditionalButton != null) {
                            searchAdditionalButton.setTranslationX(0);
                        }
                        animateClear = true;
                    }
                }
            }
        }
    }

    private boolean hasRemovableFilters() {
        if (currentSearchFilters.isEmpty()) {
            return false;
        }
        for (int i = 0; i < currentSearchFilters.size(); i++) {
            if (currentSearchFilters.get(i).removable) {
                return true;
            }
        }
        return false;
    }

    public void setShowSearchProgress(boolean show) {
        if (progressDrawable == null) {
            return;
        }
        if (show) {
            progressDrawable.startAnimation();
        } else {
            progressDrawable.stopAnimation();
        }
    }

    public void setSearchFieldCaption(CharSequence caption) {
        if (searchFieldCaption == null) {
            return;
        }
        if (TextUtils.isEmpty(caption)) {
            searchFieldCaption.setVisibility(GONE);
        } else {
            searchFieldCaption.setVisibility(VISIBLE);
            searchFieldCaption.setText(caption);
        }
    }

    public void setIgnoreOnTextChange() {
        ignoreOnTextChange = true;
    }

    public boolean isSearchField() {
        return isSearchField;
    }

    public void clearSearchText() {
        searchFieldText = null;
        if (searchField == null) {
            return;
        }
        searchField.setText("");
    }

    public ActionBarMenuItem setActionBarMenuItemSearchListener(ActionBarMenuItemSearchListener actionBarMenuItemSearchListener) {
        listener = actionBarMenuItemSearchListener;
        return this;
    }

    public ActionBarMenuItem setAllowCloseAnimation(boolean value) {
        allowCloseAnimation = value;
        return this;
    }

    public void setPopupAnimationEnabled(boolean value) {
        if (popupWindow != null) {
            popupWindow.setAnimationEnabled(value);
        }
        animationEnabled = value;
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (popupWindow != null && popupWindow.isShowing()) {
            updateOrShowPopup(false, true);
        }
        if (listener != null) {
            listener.onLayout(left, top, right, bottom);
        }
    }

    public void setAdditionalYOffset(int value) {
        additionalYOffset = value;
    }

    public void setAdditionalXOffset(int value) {
        additionalXOffset = value;
    }

    public void forceUpdatePopupPosition() {
        if (popupWindow == null || !popupWindow.isShowing()) {
            return;
        }
        popupLayout.measure(MeasureSpec.makeMeasureSpec(AndroidUtilities.displaySize.x - AndroidUtilities.dp(40), MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(AndroidUtilities.displaySize.y, MeasureSpec.AT_MOST));
        updateOrShowPopup(true, true);
    }

    private View resolveSubWindowFallbackToken(View anchorView) {
        if (anchorView == null) {
            return null;
        }
        View root = anchorView.getRootView();
        if (root != null && root.getLayoutParams() instanceof android.view.WindowManager.LayoutParams) {
            int type = ((android.view.WindowManager.LayoutParams) root.getLayoutParams()).type;
            if (type >= android.view.WindowManager.LayoutParams.FIRST_SUB_WINDOW) {
                android.app.Activity act = AndroidUtilities.findActivity(anchorView.getContext());
                if (act != null && act.getWindow() != null) {
                    return act.getWindow().getDecorView();
                }
            }
        }
        return null;
    }

    private void updateOrShowPopup(boolean show, boolean update) {
        int offsetY;

        if (anchor != null) {
            if (fullWidthAnchorDropdown) {
                int[] location = new int[2];
                anchor.getLocationOnScreen(location);
                int anchorBottom = location[1] + anchor.getMeasuredHeight();
                int screenH = AndroidUtilities.displayMetrics.heightPixels;
                int popH = popupLayout.getMeasuredHeight();
                boolean showAbove = (anchorBottom + popH > screenH - AndroidUtilities.dp(24)) && (location[1] - popH > AndroidUtilities.dp(24));
                offsetY = showAbove
                        ? (-anchor.getMeasuredHeight() - popH + dp(4) + yOffset)
                        : (-dp(4) + additionalYOffset + yOffset);
                popupLayout.setShownFromBottom(showAbove);
                View fallbackToken = resolveSubWindowFallbackToken(anchor);
                if (fallbackToken != null) {
                    int screenX = Math.max(AndroidUtilities.dp(8), Math.min(location[0], AndroidUtilities.displayMetrics.widthPixels - popupLayout.getMeasuredWidth() - AndroidUtilities.dp(8)));
                    int screenY = Math.max(AndroidUtilities.dp(24), Math.min(anchorBottom + offsetY, screenH - popH - AndroidUtilities.dp(24)));
                    if (show) {
                        popupLayout.scrollToTop();
                        popupWindow.showAtLocation(fallbackToken, Gravity.TOP | Gravity.LEFT, screenX, screenY);
                    }
                    if (update) {
                        popupWindow.update(screenX, screenY, -1, -1);
                    }
                    return;
                }
                if (show) {
                    popupLayout.scrollToTop();
                    popupWindow.showAsDropDown(anchor, 0, offsetY);
                }
                if (update) {
                    popupWindow.update(anchor, 0, offsetY, -1, -1);
                }
                return;
            }
            float scaleY = anchor.getScaleY();
            offsetY = -(int) (anchor.getMeasuredHeight() * scaleY - anchor.getTranslationY() / scaleY) + additionalYOffset;
            int height = AndroidUtilities.displayMetrics.heightPixels;
            int[] location = new int[2];
            anchor.getLocationOnScreen(location);
            int y = location[1];
            if (showOnTop) {
                offsetY -= popupLayout.getMeasuredHeight();
            } else if (height - y < popupLayout.getMeasuredHeight() + offsetY) {
                if (height - (height - y) >= popupLayout.getMeasuredHeight()) {
                    offsetY -= popupLayout.getMeasuredHeight();
                } else if (popupLayout.getMeasuredHeight() > height) {
                    offsetY -= scaleY;
                } else {
                    offsetY -= popupLayout.getMeasuredHeight() / 2;
                }
            }
        } else if (parentMenu != null) {
            offsetY = -parentMenu.parentActionBar.getMeasuredHeight() + parentMenu.getTop() + parentMenu.getPaddingTop()/* - (int) parentMenu.parentActionBar.getTranslationY()*/;
        } else {
            float scaleY = getScaleY();
            offsetY = -(int) (getMeasuredHeight() * scaleY - (subMenuOpenSide != 2 ? getTranslationY() : 0) / scaleY) + additionalYOffset;
        }
        offsetY += yOffset;

        if (show) {
            popupLayout.scrollToTop();
        }

        if (anchor != null) {
            View fallbackToken = resolveSubWindowFallbackToken(anchor);
            if (fallbackToken != null) {
                int[] loc = new int[2];
                anchor.getLocationOnScreen(loc);
                int xOff;
                if (subMenuOpenSide == 0) {
                    xOff = anchor.getLeft() + anchor.getMeasuredWidth() - popupLayout.getMeasuredWidth() + additionalXOffset;
                } else if (subMenuOpenSide == 1) {
                    xOff = -AndroidUtilities.dp(8) + additionalXOffset;
                } else {
                    xOff = anchor.getMeasuredWidth() - popupLayout.getMeasuredWidth() + additionalXOffset;
                }
                int popW = popupLayout.getMeasuredWidth();
                int popH = popupLayout.getMeasuredHeight();
                int screenX = Math.max(AndroidUtilities.dp(8), Math.min(loc[0] + xOff, AndroidUtilities.displayMetrics.widthPixels - popW - AndroidUtilities.dp(8)));
                int screenY = Math.max(AndroidUtilities.dp(24), Math.min(loc[1] + anchor.getMeasuredHeight() + offsetY, AndroidUtilities.displayMetrics.heightPixels - popH - AndroidUtilities.dp(24)));
                if (show) {
                    popupWindow.showAtLocation(fallbackToken, Gravity.TOP | Gravity.LEFT, screenX, screenY);
                }
                if (update) {
                    popupWindow.update(screenX, screenY, -1, -1);
                }
            } else if (subMenuOpenSide == 0) {
                //if (anchor.getParent() != null) {
                //View parent = (View) anchor.getParent();
                if (show) {
                    popupWindow.showAsDropDown(anchor, anchor.getLeft() + anchor.getMeasuredWidth() - popupLayout.getMeasuredWidth() + additionalXOffset, offsetY);
                }
                if (update) {
                    popupWindow.update(anchor, anchor.getLeft() + anchor.getMeasuredWidth() - popupLayout.getMeasuredWidth() + additionalXOffset, offsetY, -1, -1);
                }
                //}
            } else if (subMenuOpenSide == 1) {
                if (show) {
                    popupWindow.showAsDropDown(anchor, -AndroidUtilities.dp(8) + additionalXOffset, offsetY);
                }
                if (update) {
                    popupWindow.update(anchor, -AndroidUtilities.dp(8) + additionalXOffset, offsetY, -1, -1);
                }
            } else {
                if (show) {
                    popupWindow.showAsDropDown(anchor, anchor.getMeasuredWidth() - popupLayout.getMeasuredWidth() + additionalXOffset, offsetY);
                }
                if (update) {
                    popupWindow.update(anchor, anchor.getMeasuredWidth() - popupLayout.getMeasuredWidth() + additionalXOffset, offsetY, -1, -1);
                }
            }
        } else if (parentMenu != null) {
            View fromView = showSubMenuFrom == null ? this : showSubMenuFrom;
            View parent = parentMenu.parentActionBar;
            if (subMenuOpenSide == 0) {
                if (show) {
                    popupWindow.showAsDropDown(parent, fromView.getLeft() + parentMenu.getLeft() + fromView.getMeasuredWidth() - popupWindow.getContentView().getMeasuredWidth() + (int) getTranslationX() + xOffset, offsetY);
                }
                if (update) {
                    popupWindow.update(parent, fromView.getLeft() + parentMenu.getLeft() + fromView.getMeasuredWidth() - popupWindow.getContentView().getMeasuredWidth() + (int) getTranslationX() + xOffset, offsetY, -1, -1);
                }
            } else {
                if (show) {
                    if (forceSmoothKeyboard) {
                        popupWindow.showAtLocation(parent, Gravity.LEFT | Gravity.TOP, getLeft() - AndroidUtilities.dp(8) + (int) getTranslationX() + xOffset, offsetY);
                    } else {
                        popupWindow.showAsDropDown(parent, getLeft() - AndroidUtilities.dp(8) + (int) getTranslationX() + xOffset, offsetY);
                    }
                }
                if (update) {
                    popupWindow.update(parent, getLeft() - AndroidUtilities.dp(8) + (int) getTranslationX() + xOffset, offsetY, -1, -1);
                }
            }
        } else {
            if (subMenuOpenSide == 0) {
                if (getParent() != null) {
                    View parent = (View) getParent();
                    if (show) {
                        popupWindow.showAsDropDown(parent, getLeft() + getMeasuredWidth() - popupWindow.getContentView().getMeasuredWidth() + additionalXOffset + xOffset, offsetY);
                    }
                    if (update) {
                        popupWindow.update(parent, getLeft() + getMeasuredWidth() - popupWindow.getContentView().getMeasuredWidth() + additionalXOffset + xOffset, offsetY, -1, -1);
                    }
                }
            } else if (subMenuOpenSide == 1) {
                if (show) {
                    popupWindow.showAsDropDown(this, -AndroidUtilities.dp(8) + additionalXOffset + xOffset, offsetY);
                }
                if (update) {
                    popupWindow.update(this, -AndroidUtilities.dp(8) + additionalXOffset + xOffset, offsetY, -1, -1);
                }
            } else {
                if (show) {
                    popupWindow.showAsDropDown(this, getMeasuredWidth() - popupWindow.getContentView().getMeasuredWidth() + additionalXOffset + xOffset, offsetY);
                }
                if (update) {
                    popupWindow.update(this, getMeasuredWidth() - popupWindow.getContentView().getMeasuredWidth() + additionalXOffset + xOffset, offsetY, -1, -1);
                }
            }
        }
    }

    public void hideSubItem(int id) {
        Item lazyItem = findLazyItem(id);
        if (lazyItem != null) {
            lazyItem.setVisibility(GONE);
        }
        if (popupLayout == null) {
            return;
        }
        View view = popupLayout.findViewWithTag(id);
        if (view != null && view.getVisibility() != GONE) {
            view.setVisibility(GONE);
            measurePopup = true;
        }
    }

    public boolean hasSubItem(int id) {
        Item lazyItem = findLazyItem(id);
        if (lazyItem != null) {
            return true;
        }
        if (popupLayout == null) {
            return false;
        }
        return popupLayout.findViewWithTag(id) != null;
    }

    /**
     * Hides this menu item if no subitems are available
     */
    public void checkHideMenuItem() {
        boolean isVisible = false;
        for (int i = 0; i < popupLayout.getItemsCount(); i++) {
            if (popupLayout.getItemAt(i).getVisibility() == VISIBLE) {
                isVisible = true;
                break;
            }
        }
        int v = isVisible ? VISIBLE : GONE;
        if (v != getVisibility()) {
            setVisibility(v);
        }
    }

    public void hideAllSubItems() {
        if (popupLayout == null) {
            return;
        }
        for (int a = 0, N = popupLayout.getItemsCount(); a < N; a++) {
            popupLayout.getItemAt(a).setVisibility(GONE);
        }
        measurePopup = true;
        checkHideMenuItem();
    }

    public boolean isSubItemVisible(int id) {
        if (popupLayout == null) {
            return false;
        }
        View view = popupLayout.findViewWithTag(id);
        return view != null && view.getVisibility() == VISIBLE;
    }

    public void setSubItemVisibility(int id, boolean show) {
        if (show) showSubItem(id);
        else hideSubItem(id);
    }

    public ActionBarMenuSubItem getSubItem(int id) {
        if (popupLayout == null) {
            return null;
        }
        return popupLayout.findViewWithTag(id);
    }

    public void showSubItem(int id) {
        showSubItem(id, false);
    }

    public void showSubItem(int id, boolean animated) {
        Item lazyItem = findLazyItem(id);
        if (lazyItem != null) {
            lazyItem.setVisibility(VISIBLE);
        }
        if (popupLayout == null) {
            return;
        }
        View view = popupLayout.findViewWithTag(id);
        if (view != null && view.getVisibility() != VISIBLE) {
            view.setAlpha(0);
            view.animate().alpha(1f).setInterpolator(CubicBezierInterpolator.DEFAULT).setDuration(150).start();
            view.setVisibility(VISIBLE);
            measurePopup = true;
        }
    }

    public void setSubItemShown(int id, boolean show) {
        if (show)
            showSubItem(id);
        else
            hideSubItem(id);
    }

    public int getVisibleSubItemsCount() {
        int count = 0;
        for (int i = 0; i < popupLayout.getItemsCount(); ++i) {
            View item = popupLayout.getItemAt(i);
            if (item != null && item.getVisibility() == View.VISIBLE) {
                count++;
            }
        }
        return count;
    }

    public void requestFocusOnSearchView() {
        if (searchContainer.getWidth() != 0 && !searchField.isFocused()) {
            searchField.requestFocus();
            AndroidUtilities.showKeyboard(searchField);
        }
    }

    public void clearFocusOnSearchView() {
        searchField.clearFocus();
        AndroidUtilities.hideKeyboard(searchField);
    }

    public FrameLayout getSearchContainer() {
        return searchContainer;
    }

    public ImageView getSearchClearButton() {
        return clearButton;
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (iconView != null) {
            info.setClassName("android.widget.ImageButton");
        } else if (textView != null) {
            info.setClassName("android.widget.Button");
            if (TextUtils.isEmpty(info.getText())) {
                info.setText(textView.getText());
            }
        }
    }

    public void updateColor() {
        if (searchFilterLayout != null) {
            for (int i = 0; i < searchFilterLayout.getChildCount(); i++) {
                if (searchFilterLayout.getChildAt(i) instanceof SearchFilterView) {
                    ((SearchFilterView) searchFilterLayout.getChildAt(i)).updateColors();
                }
            }
        }
        if (popupLayout != null) {
            for (int i = 0; i < popupLayout.getItemsCount(); ++i) {
                if (popupLayout.getItemAt(i) instanceof ActionBarMenuSubItem) {
                    ((ActionBarMenuSubItem) popupLayout.getItemAt(i)).setSelectorColor(getThemedColor(Theme.key_dialogButtonSelector));
                }
            }
        }
        if (searchField != null) {
            ThemeBind.cursorColor(searchField, Theme.key_actionBarDefaultSearch, resourcesProvider);
            ThemeBind.hintTextColor(searchField, Theme.key_actionBarDefaultSearchPlaceholder, resourcesProvider);
            ThemeBind.textColor(searchField, Theme.key_actionBarDefaultSearch, resourcesProvider);
            ThemeBind.highlightColor(searchField, Theme.key_chat_inTextSelectionHighlight, resourcesProvider);
            ThemeBind.editHandlesColor(searchField, Theme.key_chat_TextSelectionCursor, resourcesProvider);
        }
    }

    public void collapseSearchFilters() {
        selectedFilterIndex = -1;
        onFiltersChanged();
    }

    public void setTransitionOffset(float offset) {
        this.transitionOffset = offset;
        setTranslationX(0);
    }

    private int getThemedColor(int key) {
        return Theme.getColor(key, resourcesProvider);
    }

    @SuppressLint("ViewConstructor")
    public static class ReactionFilterView extends SearchFilterView {

        private ReactionsLayoutInBubble.ReactionButton reactionButton;

        public ReactionFilterView(Context context, Theme.ResourcesProvider resourcesProvider, boolean whiteBg) {
            super(context, resourcesProvider, whiteBg);
            removeAllViews();
            setBackground(null);

            setWillNotDraw(false);
        }

        public void setData(FiltersView.MediaFilterData data) {
            TLRPC.TL_reactionCount reactionCount = new TLRPC.TL_reactionCount();
            reactionCount.count = 1;
            reactionCount.reaction = data.reaction.toTLReaction();

            reactionButton = new ReactionsLayoutInBubble.ReactionButton(null, UserConfig.selectedAccount, this, reactionCount, false, true, resourcesProvider) {
                @Override
                protected void updateColors(float progress) {
                    lastDrawnBackgroundColor = ColorUtils.blendARGB(fromBackgroundColor, Theme.getColor(Theme.key_chat_inReactionButtonBackground, resourcesProvider), progress);
                    lastDrawnTagDotColor = ColorUtils.blendARGB(fromTagDotColor, 0x5affffff, progress);
                }

                @Override
                protected int getCacheType() {
                    return AnimatedEmojiDrawable.CACHE_TYPE_ALERT_EMOJI_STATUS;
                }
            };
            reactionButton.isTag = true;
            reactionButton.width = dp(44.33f);
            reactionButton.height = dp(28);
            reactionButton.choosen = true;
            if (attached) {
                reactionButton.attach();
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(dp(45 + 4), dp(32));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (reactionButton != null) {
                reactionButton.draw(canvas, (getWidth() - dp(4) - reactionButton.width) / 2f, (getHeight() - reactionButton.height) / 2f, 1f, 1f, false, false, 0.0f);
            }
        }

        private boolean attached;
        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (!attached) {
                if (reactionButton != null) {
                    reactionButton.attach();
                }
                attached = true;
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            if (attached) {
                if (reactionButton != null) {
                    reactionButton.detach();
                }
                attached = false;
            }
        }
    }

    @SuppressLint("ViewConstructor")
    public static class SearchFilterView extends FrameLayout implements FactorAnimator.Target, Theme.Colorable {
        private final BoolAnimator animatorIsSelected = new BoolAnimator(0, this, CubicBezierInterpolator.EASE_OUT_QUINT, 380);

        Drawable thumbDrawable;
        BackupImageView avatarImageView;
        ImageView closeIconView;
        TextView titleView;
        FiltersView.MediaFilterData data;

        Runnable removeSelectionRunnable = () -> setSelectedForDelete(false);

        protected final Theme.ResourcesProvider resourcesProvider;
        private final boolean whiteBg;
        private boolean glass;
        private boolean isCommunity;

        public SearchFilterView(Context context, Theme.ResourcesProvider resourcesProvider, boolean whiteBg) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            this.whiteBg = whiteBg;
            avatarImageView = new BackupImageView(context);
            addView(avatarImageView, LayoutHelper.createFrame(32, 32));

            closeIconView = new ImageView(context);
            closeIconView.setImageResource(R.drawable.ic_close_white);
            addView(closeIconView, LayoutHelper.createFrame(24, 24, Gravity.CENTER_VERTICAL, 8, 0, 0, 0));

            titleView = new TextView(context);
            titleView.setSingleLine();
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            addView(titleView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 38, 0, 12, 0));
            mBackgroundRadius = dp(28);

            updateColors();
        }

        public void setGlass() {
            this.glass = true;
            updateColors();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            if (isCommunity) {
                //titleView.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), heightMeasureSpec);
                //final int titleWidth = titleView.getMeasuredWidth();
                super.onMeasure(MeasureSpec.makeMeasureSpec(dp(135), MeasureSpec.AT_MOST), heightMeasureSpec);
                //mDrawGradient = titleWidth > titleView.getMeasuredWidth();
            } else {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            }
        }

        private int mBackgroundColor;
        private int mBackgroundRadius;
        private boolean mDrawGradient;
        private GradientProtectionDrawable mGradientProtectionDrawable;

        @Override
        protected void dispatchDraw(@NonNull Canvas canvas) {
            canvas.drawRoundRect(0, 0, getWidth(), getHeight(), mBackgroundRadius, mBackgroundRadius, Theme.fillingPaint(mBackgroundColor));
            super.dispatchDraw(canvas);
            /*if (isCommunity && mDrawGradient) {
                if (mGradientProtectionDrawable == null) {
                    mGradientProtectionDrawable = new GradientProtectionDrawable(WindowInsetsCompat.Side.RIGHT);
                }
                mGradientProtectionDrawable.setColor(mBackgroundColor);
                mGradientProtectionDrawable.setBounds(getWidth() - dp(18), dp(3), getWidth() - dp(8), getHeight() - dp(3));
                mGradientProtectionDrawable.draw(canvas);
            }*/
        }

        @Override
        public void updateColors() {
            final float selectedProgress = animatorIsSelected.getFloatValue();

            int defaultBackgroundColor = glass ? Theme.multAlpha(getThemedColor(Theme.key_windowBackgroundWhiteBlackText), 0.075f) :
                    getThemedColor(whiteBg ? Theme.key_windowBackgroundWhite : Theme.key_groupcreate_spanBackground);
            int selectedBackgroundColor = getThemedColor(Theme.key_featuredStickers_addButton);
            int textDefaultColor = getThemedColor(Theme.key_windowBackgroundWhiteBlackText);
            int textSelectedColor = getThemedColor(Theme.key_featuredStickers_buttonText);

            mBackgroundColor = ColorUtils.blendARGB(defaultBackgroundColor, selectedBackgroundColor, selectedProgress);
            titleView.setTextColor(ColorUtils.blendARGB(textDefaultColor, textSelectedColor, selectedProgress));
            if (closeIconView.getColorFilter() != appliedCloseIconFilter || closeIconColor != textSelectedColor) {
                closeIconView.setColorFilter(textSelectedColor);
                appliedCloseIconFilter = closeIconView.getColorFilter();
                closeIconColor = textSelectedColor;
            }

            closeIconView.setAlpha(selectedProgress);
            closeIconView.setScaleX(0.82f * selectedProgress);
            closeIconView.setScaleY(0.82f * selectedProgress);

            final int accentColor = getThemedColor(Theme.key_featuredStickers_addButton);
            final int buttonTextColor = getThemedColor(Theme.key_featuredStickers_buttonText);
            if (thumbDrawable != null && (thumbDrawable != coloredThumbDrawable || accentColor != thumbAccentColor || buttonTextColor != thumbButtonTextColor)) {
                Theme.setCombinedDrawableColor(thumbDrawable, accentColor, false);
                Theme.setCombinedDrawableColor(thumbDrawable, buttonTextColor, true);
                coloredThumbDrawable = thumbDrawable;
                thumbAccentColor = accentColor;
                thumbButtonTextColor = buttonTextColor;
            }
            avatarImageView.setAlpha(1f - selectedProgress);

            if (data != null && (data.filterType == FiltersView.FILTER_TYPE_ARCHIVE)) {
                if (archiveDrawable != null) {
                    // recolor in place (same colors setData would apply)
                    if (accentColor != archiveAccentColor || buttonTextColor != archiveButtonTextColor) {
                        Theme.setCombinedDrawableColor(archiveDrawable, accentColor, false);
                        Theme.setCombinedDrawableColor(archiveDrawable, buttonTextColor, true);
                        archiveAccentColor = accentColor;
                        archiveButtonTextColor = buttonTextColor;
                        avatarImageView.invalidate();
                    }
                } else {
                    setData(data);
                }
            }
            invalidate();
        }

        private CombinedDrawable archiveDrawable;
        private int archiveAccentColor, archiveButtonTextColor;
        private Drawable coloredThumbDrawable;
        private int thumbAccentColor, thumbButtonTextColor;
        private android.graphics.ColorFilter appliedCloseIconFilter;
        private int closeIconColor;

        public boolean isSelectedForDelete() {
            return animatorIsSelected.getValue();
        }

        public void setData(FiltersView.MediaFilterData data) {
            this.data = data;
            this.isCommunity = false;

            titleView.setText(data.getTitle());
            thumbDrawable = Theme.createCircleDrawableWithIcon(AndroidUtilities.dp(32), data.iconResFilled);
            Theme.setCombinedDrawableColor(thumbDrawable, getThemedColor(Theme.key_featuredStickers_addButton), false);
            Theme.setCombinedDrawableColor(thumbDrawable, getThemedColor(Theme.key_featuredStickers_buttonText), true);
            if (data.filterType == FiltersView.FILTER_TYPE_CHAT) {
                if (data.chat instanceof TLRPC.User) {
                    TLRPC.User user = (TLRPC.User) data.chat;
                    if (UserConfig.getInstance(UserConfig.selectedAccount).getCurrentUser().id == user.id) {
                        CombinedDrawable combinedDrawable = Theme.createCircleDrawableWithIcon(AndroidUtilities.dp(32), R.drawable.chats_saved);
                        combinedDrawable.setIconSize(AndroidUtilities.dp(16), AndroidUtilities.dp(16));
                        Theme.setCombinedDrawableColor(combinedDrawable, getThemedColor(Theme.key_featuredStickers_addButton), false);
                        Theme.setCombinedDrawableColor(combinedDrawable, getThemedColor(Theme.key_featuredStickers_buttonText), true);
                        avatarImageView.setImageDrawable(combinedDrawable);
                    } else {
                        avatarImageView.getImageReceiver().setRoundRadius(AndroidUtilities.dp(16));
                        avatarImageView.getImageReceiver().setForUserOrChat(user, thumbDrawable);
                    }
                } else if (data.chat instanceof TLRPC.Chat) {
                    TLRPC.Chat chat = (TLRPC.Chat) data.chat;
                    isCommunity = ChatObject.isCommunity(chat);
                    avatarImageView.getImageReceiver().setRoundRadius(mBackgroundRadius = AndroidUtilities.dp(isCommunity ? 10 : 16));
                    avatarImageView.getImageReceiver().setForUserOrChat(chat, thumbDrawable);
                }
            } else if (data.filterType == FiltersView.FILTER_TYPE_ARCHIVE) {
                CombinedDrawable combinedDrawable = Theme.createCircleDrawableWithIcon(AndroidUtilities.dp(32), R.drawable.chats_archive);
                combinedDrawable.setIconSize(AndroidUtilities.dp(16), AndroidUtilities.dp(16));
                Theme.setCombinedDrawableColor(combinedDrawable, getThemedColor(Theme.key_featuredStickers_addButton), false);
                Theme.setCombinedDrawableColor(combinedDrawable, getThemedColor(Theme.key_featuredStickers_buttonText), true);
                avatarImageView.setImageDrawable(combinedDrawable);
                archiveDrawable = combinedDrawable;
                archiveAccentColor = getThemedColor(Theme.key_featuredStickers_addButton);
                archiveButtonTextColor = getThemedColor(Theme.key_featuredStickers_buttonText);
            } else {
                avatarImageView.setImageDrawable(thumbDrawable);
            }
        }

        public void setExpanded(boolean expanded) {
            if (expanded) {
                titleView.setVisibility(View.VISIBLE);
            } else {
                titleView.setVisibility(View.GONE);
                setSelectedForDelete(false);
            }
        }

        public void setSelectedForDelete(boolean select) {
            if (animatorIsSelected.getValue() == select) {
                return;
            }
            AndroidUtilities.cancelRunOnUIThread(removeSelectionRunnable);
            animatorIsSelected.setValue(select, true);
            if (select) {
                AndroidUtilities.runOnUIThread(removeSelectionRunnable, 2000);
            }
        }

        public FiltersView.MediaFilterData getFilter() {
            return data;
        }

        protected int getThemedColor(int key) {
            return Theme.getColor(key, resourcesProvider);
        }

        @Override
        public void onFactorChanged(int id, float factor, float fraction, FactorAnimator callee) {
            if (id == 0) {
                updateColors();
                invalidate();
            }
        }
    }

    public ActionBarPopupWindow.GapView addColoredGap() {
        return addColoredGap(-1);
    }

    public ActionBarPopupWindow.GapView addColoredGap(int id) {
        createPopupLayout();
        ActionBarPopupWindow.GapView gap = new ActionBarPopupWindow.GapView(getContext(), resourcesProvider, Theme.key_actionBarDefaultSubmenuSeparator);
        if (id != -1) {
            gap.setTag(id);
        }
        gap.setTag(R.id.fit_width_tag, 1);
        popupLayout.addView(gap, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 8));
        return gap;
    }

    // lazy layout to create menu only when needed
    // planned to at some point to override the current logic above
    public static final int VIEW_TYPE_SUBITEM = 0;
    public static final int VIEW_TYPE_COLORED_GAP = 1;
    public static final int VIEW_TYPE_SWIPEBACKITEM = 2;
    public static final int VIEW_TYPE_TEXT = 3;
    public static final int VIEW_TYPE_CUSTOM = 4;

    private ArrayList<Item> lazyList;
    private HashMap<Integer, Item> lazyMap;

    public static class Item {
        public int viewType;

        public int id;
        public int icon;
        public Drawable iconDrawable;
        public CharSequence text;
        public boolean dismiss, needCheck;
        public View viewToSwipeBack;
        private Utilities.Callback0Return<View> swipeBackViewFactory;
        public int textSizeDp;
        public View customView;
        public LinearLayout.LayoutParams customLayoutParams;

        private View view;
        private View.OnClickListener overrideClickListener;
        private int visibility = VISIBLE, rightIconVisibility = VISIBLE;

        private Integer textColor, iconColor;

        private Item(int viewType) {
            this.viewType = viewType;
        }

        private static Item asSubItem(int id, int icon, Drawable iconDrawable, CharSequence text, boolean dismiss, boolean needCheck) {
            Item item = new Item(VIEW_TYPE_SUBITEM);
            item.id = id;
            item.icon = icon;
            item.iconDrawable = iconDrawable;
            item.text = text;
            item.dismiss = dismiss;
            item.needCheck = needCheck;
            return item;
        }
        private static Item asColoredGap() {
            return new Item(VIEW_TYPE_COLORED_GAP);
        }
        private static Item asSwipeBackItem(int icon, Drawable iconDrawable, String text, View viewToSwipeBack) {
            Item item = new Item(VIEW_TYPE_SWIPEBACKITEM);
            item.icon = icon;
            item.iconDrawable = iconDrawable;
            item.text = text;
            item.viewToSwipeBack = viewToSwipeBack;
            return item;
        }
        private static Item asText(CharSequence text, int textSizeDp) {
            Item item = new Item(VIEW_TYPE_TEXT);
            item.text = text;
            item.textSizeDp = textSizeDp;
            return item;
        }
        private static Item asCustom(View customView, LinearLayout.LayoutParams customLayoutParams) {
            Item item = new Item(VIEW_TYPE_CUSTOM);
            item.customView = customView;
            item.customLayoutParams = customLayoutParams;
            return item;
        }

        private View add(ActionBarMenuItem parent) {
            parent.createPopupLayout();
            if (view != null) {
                parent.popupLayout.addView(view);
            } else if (viewType == VIEW_TYPE_SUBITEM) {
                ActionBarMenuSubItem cell = new ActionBarMenuSubItem(parent.getContext(), needCheck, false, false, parent.resourcesProvider);
                cell.setTextAndIcon(text, icon, iconDrawable);
                cell.setMinimumWidth(AndroidUtilities.dp(196));
                cell.setTag(id);
                parent.popupLayout.addView(cell);
                LinearLayout.LayoutParams layoutParams = (LinearLayout.LayoutParams) cell.getLayoutParams();
                if (LocaleController.isRTL) {
                    layoutParams.gravity = Gravity.RIGHT;
                }
                layoutParams.width = LayoutHelper.MATCH_PARENT;
                layoutParams.height = AndroidUtilities.dp(48);
                cell.setLayoutParams(layoutParams);
                cell.setOnClickListener(view -> {
                    if (parent.isSubMenuShowing()) {
                        if (dismiss) {
                            if (parent.processedPopupClick) {
                                return;
                            }
                            parent.processedPopupClick = true;
                            parent.dismissSubMenuOnClick();
                        }
                    }
                    if (parent.parentMenu != null) {
                        parent.parentMenu.onItemClick((Integer) view.getTag());
                    } else if (parent.delegate != null) {
                        parent.delegate.onItemClick((Integer) view.getTag());
                    }
                });
                if (textColor != null && iconColor != null) {
                    cell.setColors(textColor, iconColor);
                }
                view = cell;
            } else if (viewType == VIEW_TYPE_COLORED_GAP) {
                ActionBarPopupWindow.GapView gap = new ActionBarPopupWindow.GapView(parent.getContext(), parent.resourcesProvider, Theme.key_actionBarDefaultSubmenuSeparator);
                gap.setTag(R.id.fit_width_tag, 1);
                parent.popupLayout.addView(gap, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 8));
                view = gap;
            } else if (viewType == VIEW_TYPE_SWIPEBACKITEM) {
                ActionBarMenuSubItem cell = new ActionBarMenuSubItem(parent.getContext(), false, false, false, parent.resourcesProvider);
                cell.setTextAndIcon(text, icon, iconDrawable);
                cell.setMinimumWidth(AndroidUtilities.dp(196));
                cell.setRightIcon(R.drawable.msg_arrowright);
                cell.getRightIcon().setVisibility(rightIconVisibility);
                parent.popupLayout.addView(cell);
                LinearLayout.LayoutParams layoutParams = (LinearLayout.LayoutParams) cell.getLayoutParams();
                if (LocaleController.isRTL) {
                    layoutParams.gravity = Gravity.RIGHT;
                }
                layoutParams.width = LayoutHelper.MATCH_PARENT;
                layoutParams.height = AndroidUtilities.dp(48);
                cell.setLayoutParams(layoutParams);
                if (swipeBackViewFactory != null) {
                    viewToSwipeBack = swipeBackViewFactory.run();
                    swipeBackViewFactory = null;
                }
                int swipeBackIndex = parent.popupLayout.addViewToSwipeBack(viewToSwipeBack);
                cell.openSwipeBackLayout = () -> {
                    if (parent.popupLayout.getSwipeBack() != null) {
                        parent.popupLayout.getSwipeBack().openForeground(swipeBackIndex);
                    }
                };
                cell.setOnClickListener(view -> {
                    cell.openSwipeBack();
                });
                parent.popupLayout.swipeBackGravityRight = true;
                if (textColor != null && iconColor != null) {
                    cell.setColors(textColor, iconColor);
                }
                view = cell;
            } else if (viewType == VIEW_TYPE_TEXT) {
                LinkSpanDrawable.LinksTextView textView = new LinkSpanDrawable.LinksTextView(parent.getContext());
                textView.setTag(R.id.fit_width_tag, 1);
                textView.setPadding(AndroidUtilities.dp(13), 0, AndroidUtilities.dp(13), AndroidUtilities.dp(8));
                textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, textSizeDp);
                ThemeBind.textColor(textView, Theme.key_actionBarDefaultSubmenuItem);
                textView.setMovementMethod(LinkMovementMethod.getInstance());
                ThemeBind.linkTextColor(textView, Theme.key_windowBackgroundWhiteLinkText);
                textView.setText(text);
                textView.setMaxWidth(dp(200));
                parent.popupLayout.addView(textView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8, 0, 0));
                view = textView;
            } else if (viewType == VIEW_TYPE_CUSTOM) {
                parent.popupLayout.addView(customView, customLayoutParams);
                view = customView;
            }
            if (view != null) {
                view.setVisibility(visibility);
                if (overrideClickListener != null) {
                    view.setOnClickListener(overrideClickListener);
                }
            }
            return view;
        }

        public void setVisibility(int visibility) {
            this.visibility = visibility;
            if (view != null) {
                view.setVisibility(visibility);
            }
        }

        public void setVisibility(boolean bvisibility) {
            int visibility = bvisibility ? View.VISIBLE : View.GONE;
            this.visibility = visibility;
            if (view != null) {
                view.setVisibility(visibility);
            }
        }

        public void setOnClickListener(View.OnClickListener onClickListener) {
            overrideClickListener = onClickListener;
            if (view != null) {
                view.setOnClickListener(overrideClickListener);
            }
        }

        /** The sub item, once the lazy items are laid out (null before). */
        @Nullable
        public View getView() {
            return view;
        }

        public void openSwipeBack() {
            if (view instanceof ActionBarMenuSubItem) {
                ((ActionBarMenuSubItem) view).openSwipeBack();
            }
        }

        public void setText(CharSequence text) {
            this.text = text;
            if (view instanceof ActionBarMenuSubItem) {
                ((ActionBarMenuSubItem) view).setText(text);
            } else if (view instanceof TextView) {
                ((TextView) view).setText(text);
            }
        }

        public void setIcon(int icon) {
            if (icon != this.icon) {
                this.icon = icon;
                if (view instanceof ActionBarMenuSubItem) {
                    ((ActionBarMenuSubItem) view).setIcon(icon);
                }
            }
        }

        public void setRightIconVisibility(int visibility) {
            if (rightIconVisibility != visibility) {
                rightIconVisibility = visibility;
                if (view instanceof ActionBarMenuSubItem) {
                    ((ActionBarMenuSubItem) view).getRightIcon().setVisibility(rightIconVisibility);
                }
            }
        }

        public void setColors(int textColor, int iconColor) {
            if (this.textColor == null || this.iconColor == null || this.textColor != textColor || this.iconColor != iconColor) {
                this.textColor = textColor;
                this.iconColor = iconColor;
                if (view instanceof ActionBarMenuSubItem) {
                    ((ActionBarMenuSubItem) view).setColors(textColor, iconColor);
                }
            }
        }
    }
    public Item lazilyAddSwipeBackItem(int icon, Drawable iconDrawable, String text, View viewToSwipeBack) {
        return putLazyItem(Item.asSwipeBackItem(icon, iconDrawable, text, viewToSwipeBack));
    }

    public Item lazilyReuseItem(Item item) {
        if (item == null) {
            return null;
        }
        if (lazyList != null && lazyList.contains(item)) {
            return item;
        }
        AndroidUtilities.removeFromParent(item.view);
        if (item.view == null) {
            AndroidUtilities.removeFromParent(item.viewToSwipeBack);
        }
        return putLazyItem(item);
    }

    public Item lazilyAddSwipeBackItem(int icon, Drawable iconDrawable, String text, Utilities.Callback0Return<View> viewFactory) {
        Item item = Item.asSwipeBackItem(icon, iconDrawable, text, null);
        item.swipeBackViewFactory = viewFactory;
        return putLazyItem(item);
    }
    public Item lazilyAddSubItem(int id, int icon, CharSequence text) {
        return lazilyAddSubItem(id, icon, null, text, true, false);
    }
    public Item lazilyAddSubItem(int id, Drawable iconDrawable, CharSequence text) {
        return lazilyAddSubItem(id, 0, iconDrawable, text, true, false);
    }
    public Item lazilyAddSubItem(int id, int icon, Drawable iconDrawable, CharSequence text, boolean dismiss, boolean needCheck) {
        return putLazyItem(Item.asSubItem(id, icon, iconDrawable, text, dismiss, needCheck));
    }
    public Item lazilyAddColoredGap() {
        return putLazyItem(Item.asColoredGap());
    }
    public Item lazilyAddText(CharSequence text, int textSizeDp) {
        return putLazyItem(Item.asText(text, textSizeDp));
    }
    public Item lazilyAddView(View view, LinearLayout.LayoutParams layoutParams) {
        return putLazyItem(Item.asCustom(view, layoutParams));
    }

    private Item putLazyItem(Item item) {
        if (item == null) {
            return item;
        }
        if (lazyList == null) {
            lazyList = new ArrayList<>();
        }
        lazyList.add(item);
        if (lazyMap == null) {
            lazyMap = new HashMap<>();
        }
        lazyMap.put(item.id, item);
        return item;
    }

    private Item findLazyItem(int id) {
        if (lazyMap == null) {
            return null;
        }
        return lazyMap.get(id);
    }

    void layoutLazyItems() {
        if (lazyList == null) {
            return;
        }
        for (int i = 0; i < lazyList.size(); ++i) {
            lazyList.get(i).add(this);
        }
        lazyList.clear();
    }

    public static FrameLayout addColoredGap(ActionBarPopupWindow.ActionBarPopupWindowLayout windowLayout, Theme.ResourcesProvider resourcesProvider) {
        ActionBarPopupWindow.GapView gap = new ActionBarPopupWindow.GapView(windowLayout.getContext(), resourcesProvider, Theme.key_actionBarDefaultSubmenuSeparator);
        gap.setTag(R.id.fit_width_tag, 1);
        windowLayout.addView(gap, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 8));
        return gap;
    }

    public static ActionBarMenuSubItem addItem(ViewGroup windowLayout, int icon, CharSequence text, boolean needCheck, Theme.ResourcesProvider resourcesProvider) {
        return addItem(false, false, windowLayout, icon, text, needCheck, resourcesProvider);
    }

    public static ActionBarMenuSubItem addItem(boolean first, boolean last, ViewGroup windowLayout, int icon, CharSequence text, boolean needCheck, Theme.ResourcesProvider resourcesProvider) {
        return addItem(first, last, windowLayout, icon, null, text, needCheck, resourcesProvider);
    }

    public static ActionBarMenuSubItem addItem(boolean first, boolean last, ViewGroup windowLayout, int icon, Drawable iconDrawable, CharSequence text, boolean needCheck, Theme.ResourcesProvider resourcesProvider) {
        ActionBarMenuSubItem cell = new ActionBarMenuSubItem(windowLayout.getContext(), needCheck, first, last, resourcesProvider);
        cell.setTextAndIcon(text, icon, iconDrawable);
        cell.setMinimumWidth(AndroidUtilities.dp(196));
        windowLayout.addView(cell);
        LinearLayout.LayoutParams layoutParams = (LinearLayout.LayoutParams) cell.getLayoutParams();
        if (LocaleController.isRTL) {
            layoutParams.gravity = Gravity.RIGHT;
        }
        layoutParams.width = LayoutHelper.MATCH_PARENT;
        layoutParams.height = AndroidUtilities.dp(48);
        cell.setLayoutParams(layoutParams);
        return cell;
    }
}
