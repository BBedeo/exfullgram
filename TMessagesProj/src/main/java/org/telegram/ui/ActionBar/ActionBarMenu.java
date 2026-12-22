/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.ActionBar;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.find;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.Adapters.FiltersView;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.RLottieDrawable;

import java.util.ArrayList;
import java.util.Map;

import me.vkryl.android.animator.FactorAnimator;

public class ActionBarMenu extends LinearLayout {

    public boolean drawBlur = true;
    protected ActionBar parentActionBar;
    protected boolean isActionMode;
    private boolean glassMode;

    private boolean isCenteredTitle = false;

    private ArrayList<Integer> ids;

    public ActionBarMenu(Context context, ActionBar layer) {
        super(context);
        setOrientation(LinearLayout.HORIZONTAL);
        parentActionBar = layer;
    }

    public ActionBarMenu(Context context) {
        super(context);
    }

    protected void updateItemsBackgroundColor() {
        int count = getChildCount();
        for (int a = 0; a < count; a++) {
            View view = getChildAt(a);
            if (view instanceof ActionBarMenuItem) {
                view.setBackgroundDrawable(Theme.createSelectorDrawable(isActionMode ? parentActionBar.itemsActionModeBackgroundColor : parentActionBar.itemsBackgroundColor));
            }
        }
    }

    protected void updateItemsColor() {
        int count = getChildCount();
        for (int a = 0; a < count; a++) {
            View view = getChildAt(a);
            if (view instanceof ActionBarMenuItem) {
                ((ActionBarMenuItem) view).setIconColor(isActionMode ? parentActionBar.itemsActionModeColor : parentActionBar.itemsColor);
            }
        }
    }

    public void setCenteredTitle(boolean centeredTitle) {
        isCenteredTitle = centeredTitle;
    }

    public boolean isCenteredTitle() {
        return isCenteredTitle;
    }

    public ActionBarMenuItem addItem(int id, Drawable drawable) {
        return addItem(id, 0, null, isActionMode ? parentActionBar.itemsActionModeBackgroundColor : parentActionBar.itemsBackgroundColor, drawable, dp(48), null);
    }

    public ActionBarMenuItem addItem(int id, int icon) {
        return addItem(id, icon, isActionMode ? parentActionBar.itemsActionModeBackgroundColor : parentActionBar.itemsBackgroundColor, null);
    }

    public ActionBarMenuItem addItem(int id, int icon, Theme.ResourcesProvider resourcesProvider) {
        return addItem(id, icon, isActionMode ? parentActionBar.itemsActionModeBackgroundColor : parentActionBar.itemsBackgroundColor, resourcesProvider);
    }

    public ActionBarMenuItem addItem(int id, CharSequence text) {
        return addItem(id, 0, text, isActionMode ? parentActionBar.itemsActionModeBackgroundColor : parentActionBar.itemsBackgroundColor, null, 0, text);
    }

    public ActionBarMenuItem addItem(int id, int icon, int backgroundColor) {
        return addItem(id, icon, backgroundColor, null);
    }

    public ActionBarMenuItem addItem(int id, int icon, int backgroundColor, Theme.ResourcesProvider resourcesProvider) {
        return addItem(id, icon, null, backgroundColor, null, dp(48), null, resourcesProvider);
    }

    public ActionBarMenuItem addItemWithWidth(int id, int icon, int width) {
        return addItem(id, icon, null, isActionMode ? parentActionBar.itemsActionModeBackgroundColor : parentActionBar.itemsBackgroundColor, null, width, null);
    }

    public ActionBarMenuItem addItemWithWidth(int id, Drawable drawable, int width, CharSequence title) {
        return addItem(id, 0, null, isActionMode ? parentActionBar.itemsActionModeBackgroundColor : parentActionBar.itemsBackgroundColor, drawable, width, title);
    }

    public ActionBarMenuItem addItemWithWidth(int id, int icon, int width, CharSequence title) {
        return addItem(id, icon, null, isActionMode ? parentActionBar.itemsActionModeBackgroundColor : parentActionBar.itemsBackgroundColor, null, width, title);
    }

    public ActionBarMenuItem addItem(int id, int icon, CharSequence text, int backgroundColor, Drawable drawable, int width, CharSequence title) {
        return addItem(id, icon, text, backgroundColor, drawable, width, title, null);
    }

    public ActionBarMenuItem addItem(int id, int icon, CharSequence text, int backgroundColor, Drawable drawable, int width, CharSequence title, Theme.ResourcesProvider resourcesProvider) {
        if (ids == null) {
            ids = new ArrayList<>();
        }
        ids.add(id);
        return addItemAt(-1, id, icon, text, backgroundColor, drawable, width, title, resourcesProvider);
    }

    public ActionBarMenuItem addItemAt(int index, int id, int icon, CharSequence text, int backgroundColor, Drawable drawable, int width, CharSequence title, Theme.ResourcesProvider resourcesProvider) {
        ActionBarMenuItem menuItem = new ActionBarMenuItem(getContext(), this, backgroundColor, isActionMode ? parentActionBar.itemsActionModeColor : parentActionBar.itemsColor, text != null, resourcesProvider);
        menuItem.setTag(id);

        if (isCenteredTitle) {
            menuItem.setAlpha(0f);
            menuItem.setVisibility(GONE);
            menuItem.setClickable(false);
            menuItem.setEnabled(false);
        }

        if (text != null) {
            menuItem.textView.setText(text);
            LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(width != 0 ? width : ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
            layoutParams.leftMargin = layoutParams.rightMargin = dp(14);
            addView(menuItem, index, layoutParams);
        } else {
            if (drawable != null) {
                if (drawable instanceof RLottieDrawable) {
                    menuItem.iconView.setAnimation((RLottieDrawable) drawable);
                } else {
                    menuItem.iconView.setImageDrawable(drawable);
                }
            } else if (icon != 0) {
                menuItem.iconView.setImageResource(icon);
                menuItem.setDefaultDragOpenForMoreIcon(icon == R.drawable.ic_ab_other);
            }
            addView(menuItem, index, new LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        menuItem.setDefaultMenuClickListener(view -> {
            ActionBarMenuItem item = (ActionBarMenuItem) view;
            if (!item.isSearchField() && searchFieldVisible()) {
                return;
            }
            if (item.hasSubMenu()) {
                if (parentActionBar.actionBarMenuOnItemClick.canOpenMenu()) {
                    item.toggleSubMenu();
                }
            } else if (item.isSearchField()) {
                parentActionBar.onSearchFieldVisibilityChanged(item.toggleSearch(true));
            } else {
                onItemClick((Integer) view.getTag());
            }
        });
        if (title != null) {
            menuItem.setContentDescription(title);
        }
        if (glassMode) {
            org.telegram.ui.Components.ScaleStateListAnimator.reset(menuItem);
            menuItem.setScaleX(1f);
            menuItem.setScaleY(1f);
        }
        return menuItem;
    }

    public LazyItem lazilyAddItem(int id, int icon, Theme.ResourcesProvider resourcesProvider) {
        return lazilyAddItem(id, icon, null, isActionMode ? parentActionBar.itemsActionModeBackgroundColor : parentActionBar.itemsBackgroundColor, null, dp(48), null, resourcesProvider);
    }

    public LazyItem lazilyAddItem(int id, Drawable drawable, Theme.ResourcesProvider resourcesProvider) {
        return lazilyAddItem(id, 0, null, isActionMode ? parentActionBar.itemsActionModeBackgroundColor : parentActionBar.itemsBackgroundColor, drawable, dp(48), null, resourcesProvider);
    }

    public LazyItem lazilyAddItem(int id, int icon, CharSequence text, int backgroundColor, Drawable drawable, int width, CharSequence title, Theme.ResourcesProvider resourcesProvider) {
        if (ids == null) {
            ids = new ArrayList<>();
        }
        ids.add(id);
        return new LazyItem(this, id, icon, text, backgroundColor, drawable, width, title, resourcesProvider);
    }

    public static class LazyItem {
        ActionBarMenu parent;

        int id;
        int icon;
        CharSequence text;
        CharSequence contentDescription;
        int backgroundColor;
        Drawable drawable;
        int width;
        CharSequence title;
        Theme.ResourcesProvider resourcesProvider;

        float alpha = 1;
        Boolean overrideMenuClick;
        Boolean allowCloseAnimation;
        Boolean isSearchField;
        ActionBarMenuItem.ActionBarMenuItemSearchListener searchListener;
        CharSequence searchFieldHint;

        public LazyItem(ActionBarMenu parent, int id, int icon, CharSequence text, int backgroundColor, Drawable drawable, int width, CharSequence title, Theme.ResourcesProvider resourcesProvider) {
            this.parent = parent;
            this.id = id;
            this.icon = icon;
            this.text = text;
            this.backgroundColor = backgroundColor;
            this.drawable = drawable;
            this.width = width;
            this.title = title;
            this.resourcesProvider = resourcesProvider;
        }

        int visibility = GONE;
        ActionBarMenuItem cell;
        ArrayList<Utilities.Callback<ActionBarMenuItem>> onViews;

        public void setVisibility(int visibility) {
            if (this.visibility != visibility) {
                this.visibility = visibility;
                if (visibility == VISIBLE) {
                    add();
                }
                if (cell != null) {
                    cell.setVisibility(visibility);
                }
            }
        }

        public int getVisibility() {
            return visibility;
        }

        Object tag;
        public Object getTag() {
            return tag;
        }
        public void setTag(Object tag) {
            this.tag = tag;
        }

        @Nullable
        public ActionBarMenuItem getView() {
            return cell;
        }

        public ActionBarMenuItem createView() {
            add();
            return cell;
        }

        public void setContentDescription(CharSequence contentDescription) {
            this.contentDescription = contentDescription;
            if (cell != null) {
                cell.setContentDescription(contentDescription);
            }
        }

        public void setOverrideMenuClick(boolean value) {
            overrideMenuClick = value;
            if (cell != null) {
                cell.setOverrideMenuClick(value);
            }
        }

        public void setAllowCloseAnimation(boolean value) {
            allowCloseAnimation = value;
            if (cell != null) {
                cell.setAllowCloseAnimation(allowCloseAnimation);
            }
        }

        public void setIsSearchField(boolean value) {
            isSearchField = value;
            if (cell != null) {
                cell.setIsSearchField(isSearchField);
            }
        }

        public void setActionBarMenuItemSearchListener(ActionBarMenuItem.ActionBarMenuItemSearchListener listener) {
            this.searchListener = listener;
            if (cell != null) {
                cell.setActionBarMenuItemSearchListener(listener);
            }
        }

        public void setSearchFieldHint(CharSequence searchFieldHint) {
            this.searchFieldHint = searchFieldHint;
            if (cell != null) {
                cell.setSearchFieldHint(searchFieldHint);
            }
        }

        public void setAlpha(float alpha) {
            this.alpha = alpha;
            if (cell != null) {
                cell.setAlpha(alpha);
            }
        }

        public void add() {
            if (cell != null) {
                return;
            }

            int index = parent.getChildCount();
            if (parent.ids != null) {
                int myIndex = parent.ids.indexOf(this.id);
                for (int i = 0; i < parent.getChildCount(); ++i) {
                    View child = parent.getChildAt(i);
                    Object tag = child.getTag();
                    if (tag instanceof Integer) {
                        int thisId = (Integer) tag;
                        int thisIndex = parent.ids.indexOf(thisId);
                        if (thisIndex > myIndex) {
                            index = i;
                            break;
                        }
                    }
                }
            }
            cell = parent.addItemAt(index, id, icon, text, backgroundColor, drawable, width, title, resourcesProvider);
            cell.setVisibility(visibility);
            if (contentDescription != null) {
                cell.setContentDescription(contentDescription);
            }
            if (allowCloseAnimation != null) {
                cell.setAllowCloseAnimation(allowCloseAnimation);
            }
            if (overrideMenuClick != null) {
                cell.setOverrideMenuClick(overrideMenuClick);
            }
            if (isSearchField != null) {
                cell.setIsSearchField(isSearchField);
            }
            if (searchListener != null) {
                cell.setActionBarMenuItemSearchListener(searchListener);
            }
            if (searchFieldHint != null) {
                cell.setSearchFieldHint(searchFieldHint);
            }
            cell.setAlpha(alpha);

            if (onViews != null) {
                for (Utilities.Callback<ActionBarMenuItem> onView : onViews)
                    onView.run(cell);
                onViews = null;
            }
        }

        public void onView(Utilities.Callback<ActionBarMenuItem> onView) {
            if (cell != null) {
                onView.run(cell);
                return;
            }
            if (onViews == null) onViews = new ArrayList<>();
            onViews.add(onView);
        }
    }

    public void hideAllPopupMenus() {
        int count = getChildCount();
        for (int a = 0; a < count; a++) {
            View view = getChildAt(a);
            if (view instanceof ActionBarMenuItem) {
                ((ActionBarMenuItem) view).closeSubMenu();
            }
        }
    }

    protected void setPopupItemsColor(int color, boolean icon) {
        for (int a = 0, count = getChildCount(); a < count; a++) {
            final View view = getChildAt(a);
            if (view instanceof ActionBarMenuItem) {
                ((ActionBarMenuItem) view).setPopupItemsColor(color, icon);
            }
        }
    }

    protected void setPopupItemsSelectorColor(int color) {
        for (int a = 0, count = getChildCount(); a < count; a++) {
            final View view = getChildAt(a);
            if (view instanceof ActionBarMenuItem) {
                ((ActionBarMenuItem) view).setPopupItemsSelectorColor(color);
            }
        }
    }

    protected void redrawPopup(int color) {
        for (int a = 0, count = getChildCount(); a < count; a++) {
            final View view = getChildAt(a);
            if (view instanceof ActionBarMenuItem) {
                ((ActionBarMenuItem) view).redrawPopup(color);
            }
        }
    }

    public void onItemClick(int id) {
        if (parentActionBar.actionBarMenuOnItemClick != null) {
            parentActionBar.actionBarMenuOnItemClick.onItemClick(id);
        }
    }

    public void clearItems() {
        if (ids != null) {
            ids.clear();
        }
        removeAllViews();
        if (parentActionBar != null) {
            parentActionBar.onMenuCleared(this);
        }
    }

    void onMenuItemVisibilityChanged(View item, int oldVis, int newVis) {
        if (parentActionBar != null) {
            parentActionBar.onMenuItemVisibilityChanged(this, item, oldVis, newVis);
        }
    }

    public void onMenuButtonPressed() {
        int count = getChildCount();
        for (int a = 0; a < count; a++) {
            View view = getChildAt(a);
            if (view instanceof ActionBarMenuItem) {
                ActionBarMenuItem item = (ActionBarMenuItem) view;
                if (item.getVisibility() != VISIBLE) {
                    continue;
                }
                if (item.hasSubMenu()) {
                    item.toggleSubMenu();
                    break;
                } else if (item.overrideMenuClick) {
                    onItemClick((Integer) item.getTag());
                    break;
                }
            }
        }
    }

    public void closeSearchField(boolean closeKeyboard) {
        int count = getChildCount();
        for (int a = 0; a < count; a++) {
            View view = getChildAt(a);
            if (view instanceof ActionBarMenuItem) {
                ActionBarMenuItem item = (ActionBarMenuItem) view;
                if (item.isSearchField() && item.isSearchFieldVisible()) {
                    if (item.listener == null || item.listener.canCollapseSearch()) {
                        parentActionBar.onSearchFieldVisibilityChanged(false);
                        item.toggleSearch(closeKeyboard);
                    }
                    break;
                }
            }
        }
    }

    public void setSearchCursorColor(int color) {
        int count = getChildCount();
        for (int a = 0; a < count; a++) {
            View view = getChildAt(a);
            if (view instanceof ActionBarMenuItem) {
                ActionBarMenuItem item = (ActionBarMenuItem) view;
                if (item.isSearchField()) {
                    item.getSearchField().setCursorColor(color);
                    break;
                }
            }
        }
    }

    public void setSearchTextColor(int color, boolean placeholder) {
        int count = getChildCount();
        for (int a = 0; a < count; a++) {
            View view = getChildAt(a);
            if (view instanceof ActionBarMenuItem) {
                ActionBarMenuItem item = (ActionBarMenuItem) view;
                if (item.isSearchField()) {
                    if (placeholder) {
                        item.getSearchField().setHintTextColor(color);
                    } else {
                        item.getSearchField().setTextColor(color);
                    }
                    break;
                }
            }
        }
    }

    public void setSearchFieldText(String text) {
        int count = getChildCount();
        for (int a = 0; a < count; a++) {
            View view = getChildAt(a);
            if (view instanceof ActionBarMenuItem) {
                ActionBarMenuItem item = (ActionBarMenuItem) view;
                if (item.isSearchField()) {
                    item.setSearchFieldText(text, false);
                    item.getSearchField().setSelection(text.length());
                }
            }
        }
    }

    public void onSearchPressed() {
        int count = getChildCount();
        for (int a = 0; a < count; a++) {
            View view = getChildAt(a);
            if (view instanceof ActionBarMenuItem) {
                ActionBarMenuItem item = (ActionBarMenuItem) view;
                if (item.isSearchField()) {
                    item.onSearchPressed();
                }
            }
        }
    }

    public void openSearchField(boolean toggle, boolean showKeyboard, String text, boolean animated) {
        int count = getChildCount();
        for (int a = 0; a < count; a++) {
            View view = getChildAt(a);
            if (view instanceof ActionBarMenuItem) {
                ActionBarMenuItem item = (ActionBarMenuItem) view;
                if (item.isSearchField()) {
                    if (toggle) {
                        parentActionBar.onSearchFieldVisibilityChanged(item.toggleSearch(showKeyboard));
                    }
                    item.setSearchFieldText(text, animated);
                    item.getSearchField().setSelection(text.length());
                    break;
                }
            }
        }
    }

    public void setFilter(FiltersView.MediaFilterData filter) {
        int count = getChildCount();
        for (int a = 0; a < count; a++) {
            View view = getChildAt(a);
            if (view instanceof ActionBarMenuItem) {
                ActionBarMenuItem item = (ActionBarMenuItem) view;
                if (item.isSearchField()) {
                    item.addSearchFilter(filter);
                    break;
                }
            }
        }
    }

    public ActionBarMenuItem getItem(int id) {
        View v = findViewWithTag(id);
        if (v instanceof ActionBarMenuItem) {
            return (ActionBarMenuItem) v;
        }
        return null;
    }

    public void setItemVisibility(int id, int visibility) {
        View item = getItem(id);
        if (item != null) {
            item.setVisibility(visibility);
        }
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        int count = getChildCount();
        for (int a = 0; a < count; a++) {
            View view = getChildAt(a);
            view.setEnabled(enabled);
        }
    }

    public int getItemsMeasuredWidth(boolean ignoreAlpha) {
        int w = 0;
        int count = getChildCount();
        for (int a = 0; a < count; a++) {
            View view = getChildAt(a);
            if (!ignoreAlpha && (view.getAlpha() == 0 || view.getVisibility() != View.VISIBLE)) {
                continue;
            }
            if (view instanceof ActionBarMenuItem) {
                w += view.getMeasuredWidth();
            }
        }
        return w;
    }

    public int getVisibleItemsMeasuredWidth() {
        int w = 0;
        for (int i = 0, count = getChildCount(); i < count; i++) {
            View view = getChildAt(i);
            if (view instanceof ActionBarMenuItem && view.getVisibility() != View.GONE) {
                w += view.getMeasuredWidth();
            }
        }
        return w;
    }

    /**
     * Ширина ребёнка вместе с его горизонтальными отступами.
     */
    private int getMeasuredWidthWithMargins(View view) {
        final int width = view.getMeasuredWidth();
        final ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (!(lp instanceof ViewGroup.MarginLayoutParams)) {
            return width;
        }
        final ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
        return width + mlp.leftMargin + mlp.rightMargin;
    }

    /**
     * Сколько пунктов меню реально занимают место при центрированном заголовке.
     * В отличие от {@link #getVisibleItemsMeasuredWidth()} учитывает альфу: пункт,
     * который сейчас проявляется, считается уже видимым, а исчезающий — уже нет,
     * иначе заголовок дёргается на каждой анимации.
     */
    public int getVisibleItemsCount() {
        int count = 0;
        for (int i = 0, n = getChildCount(); i < n; i++) {
            final View view = getChildAt(i);
            if (view instanceof ActionBarMenuItem && ((ActionBarMenuItem) view).isVisibleForCenterTitle()) {
                count++;
            }
        }
        return count;
    }

    /**
     * Суммарная ширина видимых детей (с отступами) для расчёта центра заголовка.
     * Не-ActionBarMenuItem дети (разделители, кастомные вьюхи) учитываются просто
     * по видимости.
     */
    public int getVisibleItemsMeasuredWidthForCenterTitle() {
        int w = 0;
        for (int i = 0, n = getChildCount(); i < n; i++) {
            final View view = getChildAt(i);
            if (view.getVisibility() == View.VISIBLE
                    && (!(view instanceof ActionBarMenuItem) || ((ActionBarMenuItem) view).isVisibleForCenterTitle())) {
                w += getMeasuredWidthWithMargins(view);
            }
        }
        return w;
    }

    public int getVisibleItemsMeasuredWidthWithAlpha() {
        float w = 0;
        for (int i = 0, count = getChildCount(); i < count; i++) {
            View view = getChildAt(i);
            if (view instanceof ActionBarMenuItem && view.getVisibility() == View.VISIBLE) {
                w += view.getMeasuredWidth() * view.getAlpha();
            }
        }
        return (int) w;
    }

    public boolean searchFieldVisible() {
        int count = getChildCount();
        for (int a = 0; a < count; a++) {
            View view = getChildAt(a);
            if (view instanceof ActionBarMenuItem && ((ActionBarMenuItem) view).getSearchContainer() != null && ((ActionBarMenuItem) view).getSearchContainer().getVisibility() == View.VISIBLE) {
                return true;
            }
        }
        return false;
    }

    public void translateXItems(float offset) {
        int count = getChildCount();
        for (int a = 0; a < count; a++) {
            View view = getChildAt(a);
            if (view instanceof ActionBarMenuItem) {
                ((ActionBarMenuItem) view).setTransitionOffset(offset);
            }
        }
    }

    public void clearSearchFilters() {
        int count = getChildCount();
        for (int a = 0; a < count; a++) {
            View view = getChildAt(a);
            if (view instanceof ActionBarMenuItem) {
                ActionBarMenuItem item = (ActionBarMenuItem) view;
                if (item.isSearchField()) {
                    item.clearSearchFilters();
                    break;
                }
            }
        }
    }

    private Runnable onLayoutListener;
    public void setOnLayoutListener(Runnable listener) {
        this.onLayoutListener = listener;
    }

    public boolean isGlassMode() {
        return glassMode;
    }

    public void setGlassMode(boolean glassMode) {
        this.glassMode = glassMode;
        setClipChildren(!glassMode);
        setClipToPadding(!glassMode);
        if (glassMode) {
            for (int a = 0, N = getChildCount(); a < N; a++) {
                final View child = getChildAt(a);
                if (child instanceof ActionBarMenuItem) {
                    org.telegram.ui.Components.ScaleStateListAnimator.reset(child);
                    child.setScaleX(1f);
                    child.setScaleY(1f);
                }
            }
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (glassMode) {
            final boolean ownPills = isActionMode && parentActionBar != null && !parentActionBar.isMaterial3OpaqueBar();
            int margin = isActionMode ? actionModeItemMargin(MeasureSpec.getSize(widthMeasureSpec)) : -dp(5);
            if (!ownPills) {
                margin = Math.min(margin, 0);
            }
            MarginLayoutParams last = null;
            int tail = getPaddingRight();
            for (int a = 0, N = getChildCount(); a < N; a++) {
                final View view = getChildAt(a);
                final ViewGroup.LayoutParams lp = view.getLayoutParams();
                if (!(lp instanceof MarginLayoutParams)) {
                    continue;
                }
                final MarginLayoutParams mlp = (MarginLayoutParams) lp;
                if (view instanceof ActionBarMenuItem) {
                    mlp.leftMargin = margin;
                    mlp.rightMargin = margin;
                }
                if (view.getVisibility() == GONE) {
                    continue;
                }
                if (view instanceof ActionBarMenuItem) {
                    last = mlp;
                    tail = getPaddingRight();
                } else {
                    tail += Math.max(0, mlp.width) + mlp.leftMargin + mlp.rightMargin;
                }
            }
            if (ownPills && last != null) {
                // the last button takes the place of the menu pill it grows out of
                last.rightMargin = dp(29) - tail - (last.width > 0 ? last.width : dp(48)) / 2;
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    /**
     * Selection mode on glass: every button has a pill of its own, so they are spread apart as far as the width allows
     * (10dp between the pills, as in the glass sandbox), leaving room for the back button and the counter.
     */
    private int actionModeItemMargin(int width) {
        int items = 0, itemsWidth = 0;
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View view = getChildAt(a);
            if (view instanceof ActionBarMenuItem && view.getVisibility() != GONE) {
                final ViewGroup.LayoutParams lp = view.getLayoutParams();
                items++;
                itemsWidth += (lp != null && lp.width > 0) ? lp.width : dp(48);
            }
        }
        return app.exteraless.appearance.morph.HeaderGlassMorphLogic.actionModeItemMarginPx(
                width, items, itemsWidth, AndroidUtilities.density);
    }

    // Width the search field still occupies while it fades out after closing.
    public int getClosingSearchFieldWidth() {
        int width = 0;
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View view = getChildAt(a);
            if (!(view instanceof ActionBarMenuItem)) continue;
            final ActionBarMenuItem item = (ActionBarMenuItem) view;
            if (!item.isSearchField() || !item.isSearchFieldVisible() || item.isSearchFieldVisible2()) continue;
            View child = item.getSearchContainer();
            while (child != null && child.getParent() != this) {
                child = child.getParent() instanceof View ? (View) child.getParent() : null;
            }
            if (child == null || child.getVisibility() == GONE) continue;
            width += child.getMeasuredWidth();
            if (child.getLayoutParams() instanceof MarginLayoutParams) {
                final MarginLayoutParams lp = (MarginLayoutParams) child.getLayoutParams();
                width += lp.leftMargin + lp.rightMargin;
            }
        }
        return width;
    }

    /**
     * Ширина раскрытого поля поиска: контейнер поиска добавляется в меню с weight = 1,
     * поэтому его ширина и есть та ширина, которую должен обнимать glass-пилюля.
     */
    public int getSearchItemWidth() {
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (child instanceof ActionBarMenuItem) {
                final View searchContainer = ((ActionBarMenuItem) child).getSearchContainer();
                if (searchContainer != null && searchContainer.getVisibility() == View.VISIBLE && searchContainer.getWidth() > 0) {
                    return searchContainer.getWidth();
                }
            }
        }
        return 0;
    }

    /** Left and right margins of the search container in the menu, null without one. */
    public int[] getSearchItemMargins() {
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (child instanceof ActionBarMenuItem) {
                final View searchContainer = ((ActionBarMenuItem) child).getSearchContainer();
                if (searchContainer != null && searchContainer.getLayoutParams() instanceof MarginLayoutParams) {
                    final MarginLayoutParams lp = (MarginLayoutParams) searchContainer.getLayoutParams();
                    return new int[]{lp.leftMargin, lp.rightMargin};
                }
            }
        }
        return null;
    }

    /**
     * Левый край раскрытого поля поиска в координатах меню. По нему ActionBar подтягивает
     * пилюлю, пока та растёт пружиной: поле раскрывается вместе со стеклом.
     */
    public int getSearchItemLeft() {
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (child instanceof ActionBarMenuItem) {
                final View searchContainer = ((ActionBarMenuItem) child).getSearchContainer();
                if (searchContainer != null && searchContainer.getVisibility() == View.VISIBLE
                        && searchContainer.getWidth() > 0) {
                    return searchContainer.getLeft();
                }
            }
        }
        return 0;
    }

    public int getItemsWidth() {
        float mLeft = Float.POSITIVE_INFINITY;
        float mRight = Float.NEGATIVE_INFINITY;
        boolean found = false;
        View leftmost = null;

        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View view = getChildAt(a);
            if (view instanceof ActionBarMenuItem && view.getVisibility() == View.VISIBLE) {
                final float left = view.getX();
                final float right = left + view.getWidth();
                if (left < mLeft) {
                    leftmost = view;
                }
                mLeft = Math.min(mLeft, left);
                mRight = Math.max(mRight, right);
                found = true;
            }
        }
        // the outer item fading at the pill's free edge gives its room back as it fades, so the pill shrinks with it
        // instead of after it; an item between others keeps its slot until it is gone, or the pill would cut a neighbour
        if (leftmost != null && ((ActionBarMenuItem) leftmost).pillWidthFollowsAlpha) {
            mLeft = Math.min(mRight, mLeft + leftmost.getWidth() * (1f - leftmost.getAlpha()));
        }

        return found ? (int)(mRight - mLeft) : 0;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (isActionMode && parentActionBar != null) {
            parentActionBar.onActionModeLayout();
        }
        if (onLayoutListener != null) {
            onLayoutListener.run();
        }
        if (parentActionBar != null) {
            parentActionBar.checkMenuItemsWidth();
        }
    }

    private final float[] morphLayerBounds = new float[4];

    @Override
    protected void dispatchDraw(android.graphics.Canvas canvas) {
        if (isActionMode && parentActionBar != null && parentActionBar.isHeaderGlassMorphActive()) {
            parentActionBar.drawActionModeTransientIcons(canvas, getX(), getY());
        }
        super.dispatchDraw(canvas);
    }

    @Override
    protected boolean drawChild(android.graphics.Canvas canvas, View child, long drawingTime) {
        if (isActionMode && parentActionBar != null && parentActionBar.isHeaderGlassMorphActive() && child != null) {
            final float morphAlpha = parentActionBar.getActionModeChildDrawAlpha(child);
            if (morphAlpha <= 0.004f) {
                return false;
            }
            final float scale = parentActionBar.getActionModeChildDrawScale(child);
            final float tx = parentActionBar.getActionModeChildTranslateX(child);
            final boolean scaled = Math.abs(scale - 1f) > 0.0005f;
            final boolean shifted = Math.abs(tx) > 0.05f;
            if (morphAlpha >= 0.996f) {
                if (!scaled && !shifted) {
                    return super.drawChild(canvas, child, drawingTime);
                }
                final int save = canvas.save();
                if (shifted) {
                    canvas.translate(tx, 0f);
                }
                if (scaled) {
                    final float px = parentActionBar.getActionModeChildPivotX(child, getX());
                    final float py = parentActionBar.getActionModeChildPivotY(child);
                    canvas.scale(scale, scale, px, py);
                }
                final boolean drawn = super.drawChild(canvas, child, drawingTime);
                canvas.restoreToCount(save);
                return drawn;
            }
            final float px = parentActionBar.getActionModeChildPivotX(child, getX());
            final float py = parentActionBar.getActionModeChildPivotY(child);
            final float l, t, r, b;
            if (parentActionBar.getActionModeChildLayerBounds(child, getX(), morphLayerBounds)) {
                l = morphLayerBounds[0];
                t = morphLayerBounds[1];
                r = morphLayerBounds[2];
                b = morphLayerBounds[3];
            } else {
                final float pad = dp(8) + Math.max(0f, (scale - 1f) * Math.max(child.getWidth(), child.getHeight()));
                l = child.getX() + tx - pad;
                t = child.getY() - pad;
                r = child.getX() + child.getWidth() + tx + pad;
                b = child.getY() + child.getHeight() + pad;
            }
            final int save = canvas.saveLayerAlpha(l, t, r, b, Math.round(255f * morphAlpha));
            if (shifted) {
                canvas.translate(tx, 0f);
            }
            if (scaled) {
                canvas.scale(scale, scale, px, py);
            }
            final boolean drawn = super.drawChild(canvas, child, drawingTime);
            canvas.restoreToCount(save);
            return drawn;
        }
        return super.drawChild(canvas, child, drawingTime);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (!isActionMode && parentActionBar != null && parentActionBar.isActionModeShowed()) {
            return false;
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return super.onTouchEvent(event);
    }
}
