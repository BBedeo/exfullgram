package app.exteraless.settings;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.RecyclerListView;

import java.util.Collections;
import java.util.List;

import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;
import tw.nekomimi.nekogram.ui.cells.HeaderCell;

/** «О приложении»: версия, ссылки, оригинальный проект, авторы оформления и эксперименты. */
public class OpenExteraSettingsActivity extends BaseNekoSettingsActivity {

    private static final int MENU_RESET_TEST = 3;

    private static final int TYPE_ABOUT = 100;
    private static final int TYPE_UPSTREAM_TOGGLE = 101;
    private static final int UPSTREAM_SUBROW_COUNT = 3;

    private int aboutRow;

    private int versionRow;
    private int aboutAppRow;
    private int versionDividerRow;

    private int linksHeaderRow;
    private int sourceRow;
    private int upstreamRow;
    private boolean upstreamExpanded;
    private int channelRow = -1;
    private int designerRow = -1;
    private int designStudioRow = -1;
    private int linksDividerRow;

    private int designHeaderRow;
    private int exFullDesignRow;
    private int floppiIconsRow;
    private int designDividerRow;

    private int experimentalHeaderRow;
    private int localPremiumRow;
    private int glassSandboxRow;
    private int bottomDividerRow;

    @Override
    protected List<CollapsibleGroup> collapsibleGroups() {
        return Collections.singletonList(
                new CollapsibleGroup(() -> upstreamExpanded, expanded -> upstreamExpanded = expanded));
    }

    @Override
    protected void updateRows() {
        super.updateRows();

        channelRow = -1;
        designerRow = -1;
        designStudioRow = -1;

        aboutRow = addRow("about");

        versionRow = addRow("updates");
        aboutAppRow = addRow("aboutApp");
        versionDividerRow = addRow();

        linksHeaderRow = addRow("linksHeader");
        sourceRow = addRow("source");
        upstreamRow = addRow("upstream");
        if (upstreamExpanded) {
            channelRow = addRow("channel");
            designerRow = addRow("designer");
            designStudioRow = addRow("designStudio");
        }
        linksDividerRow = addRow();

        designHeaderRow = addRow("designHeader");
        exFullDesignRow = addRow("exFullDesign");
        floppiIconsRow = addRow("floppiIcons");
        designDividerRow = addRow();

        experimentalHeaderRow = addRow("experimentalHeader");
        localPremiumRow = addRow("localPremium");
        glassSandboxRow = addRow("glassSandbox");
        bottomDividerRow = addRow();
    }

    /** Заголовок в шапке не рисуем: экран называет логотип AboutHeaderCell. */
    @Override
    public View createView(Context context) {
        View view = super.createView(context);
        if (actionBar != null) {
            actionBar.setTitle(null);
            actionBar.setDrawGlassTitle(false);
            if (actionBar.getTitleTextView() != null) {
                actionBar.getTitleTextView().setAlpha(0f);
                actionBar.getTitleTextView().setVisibility(View.GONE);
            }
            if (app.exteraless.demo.DemoBackend.isDemoAccount(currentAccount)) {
                actionBar.createMenu().addItem(MENU_RESET_TEST, R.drawable.msg_retry_solar, getResourceProvider());
            }
            actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
                @Override
                public void onItemClick(int id) {
                    if (id == -1) {
                        finishFragment();
                    } else if (id == MENU_RESET_TEST) {
                        app.exteraless.demo.DemoBackend.reset(currentAccount);
                        showDialog(new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity())
                                .setTitle(getString(R.string.ExFullGramDemoResetTitle))
                                .setMessage(getString(R.string.ExFullGramDemoResetDone))
                                .setPositiveButton(getString(R.string.OK), null)
                                .create());
                    }
                }
            });
        }
        return view;
    }

    @Override
    protected int getListViewForSimpleGlassTopPadding() {
        return 0;
    }

    @Override
    protected String getActionBarTitle() {
        return getString(R.string.OpenExteraAboutSection);
    }

    @Override
    public int getSearchGuid() {
        return 24000;
    }

    @Override
    public int getSearchIcon() {
        return R.drawable.msg_info;
    }

    @Override
    public String getSearchPrefix() {
        return "OpenExtera";
    }

    @Override
    protected String getKey() {
        return "exteraless";
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new ListAdapter(context);
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (position == localPremiumRow) {
            boolean enabled = NekoConfig.localPremium.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(enabled);
            }
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainUserInfoChanged);
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.reloadInterface);
        } else if (position == glassSandboxRow) {
            presentFragment(new GlassSandboxActivity());
        } else if (position == versionRow) {
            presentFragment(new OpenExteraUpdatesActivity());
        } else if (position == aboutAppRow) {
            presentFragment(new OpenExteraAboutActivity());
        } else if (position == sourceRow) {
            org.telegram.messenger.browser.Browser.openUrl(getParentActivity(),
                    "https://github.com/BBedeo/exfullgram");
        } else if (position == upstreamRow) {
            final int togglePos = upstreamRow;
            upstreamExpanded = !upstreamExpanded;
            updateRows();
            if (view instanceof UpstreamToggleCell) {
                ((UpstreamToggleCell) view).setExpanded(upstreamExpanded, true);
                ((UpstreamToggleCell) view).setNeedDivider(upstreamExpanded);
            }
            if (listAdapter != null) {
                if (upstreamExpanded) {
                    listAdapter.notifyItemRangeInserted(togglePos + 1, UPSTREAM_SUBROW_COUNT);
                } else {
                    listAdapter.notifyItemRangeRemoved(togglePos + 1, UPSTREAM_SUBROW_COUNT);
                }
            }
            if (listView != null) {
                listView.invalidateItemDecorations();
            }
        } else if (position == channelRow) {
            getMessagesController().openByUserName("exteraless", this, 1);
        } else if (position == designerRow) {
            getMessagesController().openByUserName("the8055u", this, 1);
        } else if (position == designStudioRow) {
            getMessagesController().openByUserName("BlueprintDsgn", this, 1);
        } else if (position == exFullDesignRow) {
            getMessagesController().openByUserName("BBedeo", this, 1);
        } else if (position == floppiIconsRow) {
            getMessagesController().openByUserName("myiov", this, 1);
        }
    }

    private class UpstreamToggleCell extends TextCell {

        private final ImageView arrowView;

        UpstreamToggleCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context, resourcesProvider);
            arrowView = new ImageView(context);
            arrowView.setImageResource(R.drawable.arrow_more);
            arrowView.setScaleType(ImageView.ScaleType.CENTER);
            addView(arrowView);
        }

        void bindUpstream(boolean expanded) {
            setTextAndValueAndIcon(getString(R.string.ExFullGramUpstream), "Exteraless", R.drawable.msg_link2, expanded);
            setImageLeft(21);
            setOffsetFromImage(71);
            arrowView.setColorFilter(new PorterDuffColorFilter(
                    getThemedColor(Theme.key_windowBackgroundWhiteGrayIcon), PorterDuff.Mode.MULTIPLY));
            setExpanded(expanded, false);
        }

        void setExpanded(boolean expanded, boolean animated) {
            final float target = expanded ? 90f : 0f;
            arrowView.animate().cancel();
            if (animated) {
                arrowView.animate().rotation(target).setDuration(220)
                        .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();
            } else {
                arrowView.setRotation(target);
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            arrowView.measure(
                    MeasureSpec.makeMeasureSpec(dp(20), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(dp(20), MeasureSpec.EXACTLY));
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            final int width = right - left;
            final int height = bottom - top;
            final int aw = arrowView.getMeasuredWidth();
            final int ah = arrowView.getMeasuredHeight();
            final int arrowTop = (height - ah) / 2 + dp(1);
            final int arrowLeft = LocaleController.isRTL ? dp(16) : width - aw - dp(16);
            arrowView.layout(arrowLeft, arrowTop, arrowLeft + aw, arrowTop + ah);

            final View valueView = getValueTextView();
            if (valueView != null && valueView.getVisibility() == VISIBLE) {
                final int shift = LocaleController.isRTL ? dp(22) : -dp(22);
                final int newLeft = valueView.getLeft() + shift;
                final int newRight = valueView.getRight() + shift;
                valueView.layout(newLeft, valueView.getTop(), newRight, valueView.getBottom());

                final View titleView = getTextView();
                if (titleView != null && titleView.getVisibility() == VISIBLE) {
                    if (!LocaleController.isRTL) {
                        final int maxRight = newLeft - dp(8);
                        if (titleView.getRight() > maxRight && maxRight > titleView.getLeft()) {
                            final int availW = maxRight - titleView.getLeft();
                            titleView.measure(
                                    MeasureSpec.makeMeasureSpec(availW, MeasureSpec.EXACTLY),
                                    MeasureSpec.makeMeasureSpec(titleView.getMeasuredHeight(), MeasureSpec.EXACTLY));
                            titleView.layout(titleView.getLeft(), titleView.getTop(), maxRight, titleView.getBottom());
                        }
                    } else {
                        final int minLeft = newRight + dp(8);
                        if (titleView.getLeft() < minLeft && titleView.getRight() > minLeft) {
                            final int availW = titleView.getRight() - minLeft;
                            titleView.measure(
                                    MeasureSpec.makeMeasureSpec(availW, MeasureSpec.EXACTLY),
                                    MeasureSpec.makeMeasureSpec(titleView.getMeasuredHeight(), MeasureSpec.EXACTLY));
                            titleView.layout(minLeft, titleView.getTop(), titleView.getRight(), titleView.getBottom());
                        }
                    }
                }
            }
        }
    }

    private class ListAdapter extends BaseListAdapter {

        public ListAdapter(Context context) {
            super(context);
        }

        @Override
        protected boolean isSectionContent(int viewType) {
            return viewType == TYPE_UPSTREAM_TOGGLE || super.isSectionContent(viewType);
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            if (viewType == TYPE_ABOUT) {
                AboutHeaderCell view = new AboutHeaderCell(mContext);
                view.setOnLogoClickListener(v -> org.telegram.messenger.browser.Browser.openUrl(
                        getParentActivity(), "https://github.com/BBedeo/exfullgram"));
                // У экстеры шапка лежит на фоне окна, а не в карточке-секции.
                view.setTag(RecyclerListView.TAG_NOT_SECTION);
                view.setLayoutParams(new RecyclerView.LayoutParams(
                        RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
                return new RecyclerListView.Holder(view);
            }
            if (viewType == TYPE_UPSTREAM_TOGGLE) {
                UpstreamToggleCell view = new UpstreamToggleCell(mContext, resourcesProvider);
                view.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
                view.setLayoutParams(new RecyclerView.LayoutParams(
                        RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
                return new RecyclerListView.Holder(view);
            }
            return super.onCreateViewHolder(parent, viewType);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position, boolean partial) {
            switch (holder.getItemViewType()) {
                case TYPE_HEADER: {
                    HeaderCell cell = (HeaderCell) holder.itemView;
                    if (position == designHeaderRow) {
                        cell.setText(getString(R.string.OpenExteraDesignSection));
                    } else if (position == linksHeaderRow) {
                        cell.setText(getString(R.string.OpenExteraLinks));
                    } else if (position == experimentalHeaderRow) {
                        cell.setText(getString(R.string.Experimental));
                    }
                    break;
                }
                case TYPE_UPSTREAM_TOGGLE: {
                    ((UpstreamToggleCell) holder.itemView).bindUpstream(upstreamExpanded);
                    break;
                }
                case TYPE_TEXT: {
                    TextCell cell = (TextCell) holder.itemView;
                    boolean upstreamSubRow = false;
                    if (position == glassSandboxRow) {
                        cell.setTextAndIcon(getString(R.string.OEGeneralGlassSandbox), R.drawable.msg_photo_settings, false);
                    } else if (position == sourceRow) {
                        cell.setTextAndValueAndIcon(getString(R.string.OpenExteraSource),
                                "GitHub", R.drawable.msg_language, true);
                    } else if (position == channelRow) {
                        upstreamSubRow = true;
                        cell.setTextAndValueAndIcon(getString(R.string.ProfileChannel),
                                "@exteraless", R.drawable.msg_channel, true);
                    } else if (position == designerRow) {
                        upstreamSubRow = true;
                        cell.setTextAndValueAndIcon(getString(R.string.OpenExteraDesigner),
                                "@the8055u", R.drawable.msg_theme, true);
                    } else if (position == designStudioRow) {
                        upstreamSubRow = true;
                        cell.setTextAndValueAndIcon(getString(R.string.OpenExteraDesignStudio),
                                "@BlueprintDsgn", R.drawable.msg_groups, false);
                    } else if (position == exFullDesignRow) {
                        cell.setTextAndValueAndIcon(getString(R.string.OpenExteraExFullDesign),
                                "@BBedeo", R.drawable.msg_theme, true);
                    } else if (position == floppiIconsRow) {
                        cell.setTextAndValueAndIcon(getString(R.string.OpenExteraFloppiIcons),
                                "@myiov", R.drawable.msg_photos, false);
                    } else if (position == versionRow) {
                        cell.setTextAndValueAndIcon(getString(R.string.OpenExteraUpdates),
                                org.telegram.messenger.BuildVars.BUILD_VERSION_STRING, R.drawable.msg_download, true);
                    } else if (position == aboutAppRow) {
                        cell.setTextAndIcon(getString(R.string.OpenExteraAboutApp), R.drawable.msg_info, false);
                    }
                    // ВАЖНО: только после setTextAndIcon* — они сбрасывают imageLeft в 16dp.
                    // Метрики сняты с 12.9.0 (420 dpi): иконка 88px от края экрана, текст 219px,
                    // то есть 21dp и 71dp вместо дефолтных 16dp и 58dp. Подпункты Exteraless — с отступом.
                    cell.setImageLeft(upstreamSubRow ? 34 : 21);
                    cell.setOffsetFromImage(upstreamSubRow ? 82 : 71);
                    break;
                }
                case TYPE_CHECK: {
                    TextCheckCell cell = (TextCheckCell) holder.itemView;
                    cell.setTextAndValueAndCheck(getString(R.string.localPremium),
                            getString(R.string.OELocalPremiumInfo), NekoConfig.localPremium.Bool(), true, true);
                    cell.setIcon(R.drawable.menu_feature_premium);
                    break;
                }
                case TYPE_INFO_PRIVACY: {
                    TextInfoPrivacyCell cell = (TextInfoPrivacyCell) holder.itemView;
                    if (position == bottomDividerRow) {
                        cell.setText(null);
                        cell.setBackground(Theme.getThemedDrawable(mContext,
                                R.drawable.greydivider_bottom, Theme.key_windowBackgroundGrayShadow));
                    }
                    break;
                }
            }
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            final int viewType = holder.getItemViewType();
            return viewType == TYPE_TEXT || viewType == TYPE_CHECK || viewType == TYPE_UPSTREAM_TOGGLE;
        }

        @Override
        public int getItemViewType(int position) {
            if (position == aboutRow) {
                return TYPE_ABOUT;
            } else if (position == upstreamRow) {
                return TYPE_UPSTREAM_TOGGLE;
            } else if (position == linksHeaderRow || position == designHeaderRow
                    || position == experimentalHeaderRow) {
                return TYPE_HEADER;
            } else if (position == versionDividerRow || position == linksDividerRow
                    || position == designDividerRow) {
                // Промежуток между секциями — тень фиксированной высоты. TextInfoPrivacyCell
                // здесь держал высоту под подпись, которой нет, и оставлял пустое поле.
                return TYPE_SHADOW;
            } else if (position == bottomDividerRow) {
                return TYPE_INFO_PRIVACY;
            } else if (position == localPremiumRow) {
                return TYPE_CHECK;
            }
            return TYPE_TEXT;
        }
    }
}
