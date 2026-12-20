package app.exteraless.appicons;

import static org.telegram.messenger.LocaleController.getString;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AppIconBulletinLayout;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Premium.PremiumFeatureBottomSheet;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import org.telegram.utils.glass.source.GlassSourceColor;
import org.telegram.ui.LauncherIconController.LauncherIcon;
import org.telegram.ui.PremiumPreviewFragment;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;

import java.util.ArrayList;

public class AppIconsActivity extends BaseFragment {

    private static final int VIEW_TYPE_ICON = 0;
    private static final int VIEW_TYPE_FLOPPI_HEADER = 1;
    private static final int VIEW_TYPE_FLOPPI_CREDIT = 2;

    private final ArrayList<LauncherIcon> standardIcons = new ArrayList<>();
    private final ArrayList<LauncherIcon> floppiIcons = new ArrayList<>();
    private boolean floppiExpanded;
    private LauncherIcon appliedIcon;
    private LauncherIcon previewIcon;

    private ContentView contentView;
    private AppIconHeroView heroView;
    private RecyclerListView listView;
    private GridLayoutManager layoutManager;
    private Adapter adapter;
    private FrameLayout buttonContainer;
    private ButtonWithCounterView button;

    private int tint;
    private ValueAnimator tintAnimator;
    private GlassSourceColor glassSource;
    private int heroHeight;
    private int bottomInset;
    private float collapse;
    private float topFade;

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public View createView(Context context) {
        standardIcons.clear();
        standardIcons.addAll(AppIcons.standard(currentAccount));
        floppiIcons.clear();
        floppiIcons.addAll(AppIcons.floppi());
        appliedIcon = previewIcon = AppIcons.current();
        floppiExpanded = AppIcons.isFloppi(appliedIcon);
        tint = AppIcons.tint(AppIcons.accent(context, previewIcon));

        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(false);
        actionBar.setCastShadows(false);
        actionBar.setAddToContainer(false);
        actionBar.setItemsColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText), false);
        actionBar.setItemsBackgroundColor(getThemedColor(Theme.key_listSelector), false);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        contentView = new ContentView(context);

        glassSource = new GlassSourceColor();
        glassSource.setColor(topColor());
        actionBar.setupGlass(new BlurredBackgroundDrawableViewFactory(glassSource),
                BlurredBackgroundProviderImpl.topPanelChatActivity(getResourceProvider()));
        actionBar.setHeaderGlassLens(app.exteraless.appearance.LiquidGlassTuning.isActive());
        actionBar.setGlassOnlyBack();

        heroView = new AppIconHeroView(context, getResourceProvider());
        heroView.set(previewIcon);
        contentView.addView(heroView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP));

        listView = new RecyclerListView(context, getResourceProvider());
        layoutManager = new GridLayoutManager(context, 4);
        layoutManager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                return adapter != null && adapter.getItemViewType(position) != VIEW_TYPE_ICON
                        ? layoutManager.getSpanCount() : 1;
            }
        });
        listView.setLayoutManager(layoutManager);
        listView.setAdapter(adapter = new Adapter());
        listView.setClipToPadding(false);
        listView.setVerticalScrollBarEnabled(false);
        listView.setSelectorDrawableColor(Color.TRANSPARENT);
        listView.setOnItemClickListener((view, position) -> {
            if (adapter == null) {
                return;
            }
            int type = adapter.getItemViewType(position);
            if (type == VIEW_TYPE_FLOPPI_HEADER) {
                toggleFloppiSection(view);
            } else if (type == VIEW_TYPE_FLOPPI_CREDIT) {
                getMessagesController().openByUserName("myiov", AppIconsActivity.this, 1);
            } else {
                LauncherIcon icon = adapter.iconAt(position);
                if (icon != null) {
                    preview(icon);
                }
            }
        });
        listView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                updateCollapse();
            }
        });
        contentView.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        button = new ButtonWithCounterView(context, true, getResourceProvider());
        button.setRoundRadius(24);
        button.setOnClickListener(v -> apply());
        updateButton(false);
        buttonContainer = new FrameLayout(context);
        buttonContainer.addView(button, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 48, Gravity.BOTTOM, 16, 12, 16, 12));
        buttonContainer.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> updateListPadding());
        contentView.addView(buttonContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));

        contentView.addView(actionBar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP));
        updateButtonFade();
        fragmentView = contentView;
        return contentView;
    }

    @Override
    public void onFragmentDestroy() {
        cancelTintAnimation();
        super.onFragmentDestroy();
    }

    private void cancelTintAnimation() {
        if (tintAnimator != null) {
            tintAnimator.removeAllListeners();
            tintAnimator.removeAllUpdateListeners();
            tintAnimator.cancel();
            tintAnimator = null;
        }
    }

    @Override
    public void onInsets(int left, int top, int right, int bottom) {
        bottomInset = bottom;
        if (contentView != null) {
            contentView.requestLayout();
        }
        updateListPadding();
    }

    @Override
    public boolean isLightStatusBar() {
        return AndroidUtilities.computePerceivedBrightness(topColor()) > 0.6f;
    }

    private void toggleFloppiSection(View headerView) {
        if (adapter == null || floppiIcons.isEmpty()) {
            return;
        }
        floppiExpanded = !floppiExpanded;
        if (headerView instanceof FloppiHeaderCell) {
            ((FloppiHeaderCell) headerView).setExpanded(floppiExpanded, true);
        }
        int start = standardIcons.size() + 1;
        int count = 1 + floppiIcons.size();
        if (floppiExpanded) {
            adapter.notifyItemRangeInserted(start, count);
            listView.post(() -> {
                if (listView != null && floppiExpanded) {
                    listView.smoothScrollToPosition(Math.min(adapter.getItemCount() - 1, start + 3));
                }
            });
        } else {
            adapter.notifyItemRangeRemoved(start, count);
        }
    }

    private void preview(LauncherIcon icon) {
        if (icon == previewIcon) {
            return;
        }
        previewIcon = icon;
        heroView.set(icon);
        animateTint(AppIcons.tint(AppIcons.accent(getContext(), icon)));
        updateButton(true);
        for (int i = 0; i < listView.getChildCount(); i++) {
            View child = listView.getChildAt(i);
            if (child instanceof AppIconCell) {
                AppIconCell cell = (AppIconCell) child;
                cell.set(cell.getIcon(), cell.getIcon() == previewIcon, true);
            }
        }
    }

    private void apply() {
        if (previewIcon == null) {
            return;
        }
        if (previewIcon == appliedIcon) {
            finishFragment();
            return;
        }
        if (AppIcons.locked(previewIcon)) {
            showDialog(new PremiumFeatureBottomSheet(this, PremiumPreviewFragment.PREMIUM_FEATURE_APPLICATION_ICONS, true));
            return;
        }
        AppIcons.apply(previewIcon);
        appliedIcon = previewIcon;
        updateButton(true);
        Bulletin.make(this, new AppIconBulletinLayout(getContext(), appliedIcon, getResourceProvider()), Bulletin.DURATION_SHORT).show();
    }

    private void updateButton(boolean animated) {
        if (button != null) {
            button.setText(getString(previewIcon == appliedIcon ? R.string.AppIconsKeep : R.string.AppIconsSelect), animated);
        }
    }

    private int baseColor() {
        int gray = getThemedColor(Theme.key_windowBackgroundGray);
        return tint == 0 ? gray : ColorUtils.blendARGB(gray, tint, 0.25f);
    }

    private int topColor() {
        return tint == 0 ? baseColor() : ColorUtils.blendARGB(baseColor(), tint, 0.7f);
    }

    private void animateTint(int to) {
        cancelTintAnimation();
        if (tint == to) {
            return;
        }
        int from = tint;
        if (from == 0 || to == 0) {
            tint = to;
            invalidateTop();
            updateStatusBar();
            return;
        }
        tintAnimator = ValueAnimator.ofFloat(0f, 1f).setDuration(280);
        tintAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        tintAnimator.addUpdateListener(a -> {
            tint = ColorUtils.blendARGB(from, to, (float) a.getAnimatedValue());
            invalidateTop();
        });
        tintAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                tint = to;
                updateStatusBar();
            }
        });
        tintAnimator.start();
    }

    private void invalidateTop() {
        contentView.invalidate();
        if (glassSource != null) {
            glassSource.setColor(topColor());
            actionBar.invalidate();
        }
    }

    private void updateStatusBar() {
        if (getParentActivity() != null) {
            AndroidUtilities.setLightStatusBar(getParentActivity().getWindow(), isLightStatusBar());
        }
    }

    private void updateButtonFade() {
        int color = getThemedColor(Theme.key_windowBackgroundWhite);
        buttonContainer.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{ColorUtils.setAlphaComponent(color, 0), color, color}));
    }

    private void updateListPadding() {
        if (listView == null) {
            return;
        }
        int side = AndroidUtilities.dp(8);
        int top = heroHeight + AndroidUtilities.dp(10);
        int bottom = buttonContainer != null && buttonContainer.getHeight() > 0
                ? buttonContainer.getHeight() : bottomInset + AndroidUtilities.dp(72);
        if (listView.getPaddingTop() != top || listView.getPaddingBottom() != bottom || listView.getPaddingLeft() != side) {
            listView.setPadding(side, top, side, bottom);
        }
        updateCollapse();
    }

    private int collapseRange() {
        return Math.max(0, heroHeight - ActionBar.getCurrentActionBarHeight() - AndroidUtilities.statusBarHeight);
    }

    private void updateCollapse() {
        if (listView == null || heroView == null) {
            return;
        }
        int scrolled = listView.getChildCount() > 0 ? Integer.MAX_VALUE / 2 : 0;
        for (int i = 0; i < listView.getChildCount(); i++) {
            View child = listView.getChildAt(i);
            if (listView.getChildAdapterPosition(child) == 0) {
                scrolled = listView.getPaddingTop() - child.getTop();
                break;
            }
        }
        scrolled = Math.max(0, scrolled);
        int range = collapseRange();
        float newCollapse = range <= 0 ? 0f : Math.min(1f, scrolled / (float) range);
        float newFade = Math.min(1f, scrolled / (float) AndroidUtilities.dp(16));
        if (Math.abs(newCollapse - collapse) > 0.0005f || Math.abs(newFade - topFade) > 0.0005f) {
            collapse = newCollapse;
            topFade = newFade;
            heroView.setCollapse(collapse);
            contentView.invalidate();
        }
    }

    private int spanCount(int width) {
        float available = width - AndroidUtilities.dp(8) * 2;
        int count = Math.max(3, Math.min(8, Math.round(available / AndroidUtilities.dp(100))));
        return count < 8 && available / count > AndroidUtilities.dp(112) ? count + 1 : count;
    }

    private class ContentView extends FrameLayout {

        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint panelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path panelPath = new Path();
        private final float[] radii = new float[8];
        private int glowColor;
        private float glowCy;
        private int glowWidth;
        private GradientDrawable topFadeDrawable;
        private int topFadeColor;

        ContentView(Context context) {
            super(context);
            setWillNotDraw(false);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            heroView.setPadding(0, AndroidUtilities.statusBarHeight + AndroidUtilities.dp(28), 0, AndroidUtilities.dp(40));
            int available = (int) (MeasureSpec.getSize(heightMeasureSpec) * 0.45f) - AndroidUtilities.statusBarHeight
                    - AndroidUtilities.dp(68) - heroView.getTextBlockHeight();
            heroView.setPreviewSizeDp(Math.max(64, Math.min(AppIconHeroView.PREVIEW_DP, (int) (available / AndroidUtilities.density))));
            buttonContainer.setPadding(0, 0, 0, bottomInset);
            int span = spanCount(MeasureSpec.getSize(widthMeasureSpec));
            if (layoutManager.getSpanCount() != span) {
                layoutManager.setSpanCount(span);
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            int height = heroView.getMeasuredHeight();
            if (height > 0 && height != heroHeight) {
                heroHeight = height;
                AndroidUtilities.runOnUIThread(AppIconsActivity.this::updateListPadding);
            }
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            updateCollapse();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawColor(baseColor());
            if (tint == 0 || collapse >= 1f || heroHeight <= 0) {
                return;
            }
            float cy = heroView.previewCenterY();
            if (glowColor != tint || glowWidth != getWidth() || glowCy != cy) {
                glowColor = tint;
                glowWidth = getWidth();
                glowCy = cy;
                float radius = Math.max(getWidth(), heroHeight) * 0.9f;
                glowPaint.setShader(new RadialGradient(getWidth() / 2f, cy, radius,
                        new int[]{ColorUtils.setAlphaComponent(tint, 200), ColorUtils.setAlphaComponent(tint, 0)},
                        new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            }
            glowPaint.setAlpha((int) ((1f - collapse) * 255));
            canvas.drawRect(0, 0, getWidth(), getHeight(), glowPaint);
        }

        @Override
        protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
            if (child != listView) {
                return super.drawChild(canvas, child, drawingTime);
            }
            float radius = AndroidUtilities.dp(20);
            radii[0] = radii[1] = radii[2] = radii[3] = radius;
            float top = listView.getY() + heroHeight - collapseRange() * collapse;
            AndroidUtilities.rectTmp.set(0, top, getWidth(), getHeight());
            panelPath.rewind();
            panelPath.addRoundRect(AndroidUtilities.rectTmp, radii, Path.Direction.CW);
            int white = getThemedColor(Theme.key_windowBackgroundWhite);
            panelPaint.setColor(white);
            canvas.drawPath(panelPath, panelPaint);
            canvas.save();
            canvas.clipPath(panelPath);
            boolean result = super.drawChild(canvas, child, drawingTime);
            if (topFade > 0f) {
                if (topFadeDrawable == null || topFadeColor != white) {
                    topFadeColor = white;
                    topFadeDrawable = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                            new int[]{white, ColorUtils.setAlphaComponent(white, 0)});
                }
                topFadeDrawable.setBounds(0, (int) top, getWidth(), (int) top + AndroidUtilities.dp(24));
                topFadeDrawable.setAlpha((int) (topFade * 255));
                topFadeDrawable.draw(canvas);
            }
            canvas.restore();
            return result;
        }
    }

    private class FloppiHeaderCell extends FrameLayout {

        private final LinearLayout card;
        private final ImageView arrowView;

        FloppiHeaderCell(Context context) {
            super(context);
            card = new LinearLayout(context);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(AndroidUtilities.dp(14), 0, AndroidUtilities.dp(12), 0);
            int bg = ColorUtils.blendARGB(
                    getThemedColor(Theme.key_windowBackgroundWhite),
                    getThemedColor(Theme.key_featuredStickers_addButton),
                    0.07f);
            card.setBackground(Theme.createSelectorWithBackgroundDrawable(bg, getThemedColor(Theme.key_listSelector)));
            card.setClipToOutline(true);
            card.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), AndroidUtilities.dp(14));
                }
            });

            TextView titleView = new TextView(context);
            titleView.setText(getString(R.string.AppIconsFloppiSection));
            titleView.setTypeface(AndroidUtilities.bold());
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            titleView.setSingleLine(true);
            titleView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
            card.addView(titleView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL));

            TextView countView = new TextView(context);
            countView.setText(String.valueOf(floppiIcons.size()));
            countView.setTypeface(AndroidUtilities.bold());
            countView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            countView.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(2), AndroidUtilities.dp(8), AndroidUtilities.dp(2));
            int accent = getThemedColor(Theme.key_featuredStickers_addButton);
            countView.setTextColor(accent);
            countView.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(10), ColorUtils.setAlphaComponent(accent, 32)));
            card.addView(countView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 0, 0, 8, 0));

            arrowView = new ImageView(context);
            arrowView.setImageResource(R.drawable.arrow_more);
            arrowView.setScaleType(ImageView.ScaleType.CENTER);
            arrowView.setColorFilter(new PorterDuffColorFilter(
                    getThemedColor(Theme.key_windowBackgroundWhiteGrayIcon), PorterDuff.Mode.MULTIPLY));
            card.addView(arrowView, LayoutHelper.createLinear(20, 20, Gravity.CENTER_VERTICAL));

            addView(card, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 46, Gravity.CENTER_VERTICAL, 8, 12, 8, 4));
            setExpanded(floppiExpanded, false);
        }

        void setExpanded(boolean expanded, boolean animated) {
            float target = expanded ? 90f : 0f;
            arrowView.animate().cancel();
            if (animated) {
                arrowView.animate().rotation(target).setDuration(220)
                        .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();
            } else {
                arrowView.setRotation(target);
            }
        }
    }

    private class FloppiCreditCell extends FrameLayout {

        FloppiCreditCell(Context context) {
            super(context);
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(AndroidUtilities.dp(14), 0, AndroidUtilities.dp(12), 0);
            row.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ROUNDRECT_6DP));

            String raw = getString(R.string.AppIconsFloppiAuthor);
            SpannableStringBuilder text = new SpannableStringBuilder(raw);
            int idx = raw.indexOf("@myiov");
            if (idx >= 0) {
                int linkColor = getThemedColor(Theme.key_windowBackgroundWhiteBlueText4);
                text.setSpan(new ForegroundColorSpan(linkColor), idx, idx + 6, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                text.setSpan(new org.telegram.ui.Components.TypefaceSpan(AndroidUtilities.bold()), idx, idx + 6, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }

            TextView label = new TextView(context);
            label.setText(text);
            label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
            label.setSingleLine(true);
            label.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText2));
            row.addView(label, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL));

            ImageView arrow = new ImageView(context);
            arrow.setImageResource(R.drawable.arrow_more);
            arrow.setScaleType(ImageView.ScaleType.CENTER);
            arrow.setColorFilter(new PorterDuffColorFilter(
                    getThemedColor(Theme.key_windowBackgroundWhiteBlueText4), PorterDuff.Mode.MULTIPLY));
            row.addView(arrow, LayoutHelper.createLinear(18, 18, Gravity.CENTER_VERTICAL));

            addView(row, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 36, Gravity.CENTER_VERTICAL, 8, 0, 8, 6));
        }
    }

    private class Adapter extends RecyclerListView.SelectionAdapter {

        LauncherIcon iconAt(int position) {
            if (position < 0) {
                return null;
            }
            if (position < standardIcons.size()) {
                return standardIcons.get(position);
            }
            if (floppiExpanded) {
                int fi = position - standardIcons.size() - 2;
                if (fi >= 0 && fi < floppiIcons.size()) {
                    return floppiIcons.get(fi);
                }
            }
            return null;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return true;
        }

        @Override
        public int getItemViewType(int position) {
            if (floppiIcons.isEmpty() || position < standardIcons.size()) {
                return VIEW_TYPE_ICON;
            }
            if (position == standardIcons.size()) {
                return VIEW_TYPE_FLOPPI_HEADER;
            }
            if (floppiExpanded && position == standardIcons.size() + 1) {
                return VIEW_TYPE_FLOPPI_CREDIT;
            }
            return VIEW_TYPE_ICON;
        }

        @Override
        public int getItemCount() {
            if (floppiIcons.isEmpty()) {
                return standardIcons.size();
            }
            return standardIcons.size() + 1 + (floppiExpanded ? 1 + floppiIcons.size() : 0);
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view;
            if (viewType == VIEW_TYPE_FLOPPI_HEADER) {
                view = new FloppiHeaderCell(parent.getContext());
            } else if (viewType == VIEW_TYPE_FLOPPI_CREDIT) {
                view = new FloppiCreditCell(parent.getContext());
            } else {
                view = new AppIconCell(parent.getContext(), getResourceProvider());
            }
            view.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            int type = holder.getItemViewType();
            if (type == VIEW_TYPE_FLOPPI_HEADER) {
                ((FloppiHeaderCell) holder.itemView).setExpanded(floppiExpanded, false);
            } else if (type == VIEW_TYPE_ICON) {
                LauncherIcon icon = iconAt(position);
                if (icon != null) {
                    ((AppIconCell) holder.itemView).set(icon, icon == previewIcon, false);
                }
            }
        }
    }
}
