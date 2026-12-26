package app.exteraless.settings;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Components.RecyclerListView;

import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;
import tw.nekomimi.nekogram.ui.cells.HeaderCell;

/** «О приложении»: версия, ссылки, авторы оформления и эксперименты. */
public class OpenExteraSettingsActivity extends BaseNekoSettingsActivity {

    private static final int MENU_RESET_TEST = 3;

    private static final int TYPE_ABOUT = 100;

    private int aboutRow;

    private int versionRow;
    private int aboutAppRow;
    private int versionDividerRow;

    private int linksHeaderRow;
    private int sourceRow;
    private int issuesRow;
    private int upstreamRow;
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
    protected void updateRows() {
        super.updateRows();

        aboutRow = addRow("about");

        versionRow = addRow("updates");
        aboutAppRow = addRow("aboutApp");
        versionDividerRow = addRow();

        linksHeaderRow = addRow("linksHeader");
        sourceRow = addRow("source");
        issuesRow = addRow("issues");
        upstreamRow = addRow("upstream");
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
        } else if (position == issuesRow) {
            org.telegram.messenger.browser.Browser.openUrl(getParentActivity(),
                    "https://github.com/BBedeo/exfullgram/issues");
        } else if (position == upstreamRow) {
            presentFragment(new OpenExteraAboutActivity());
        } else if (position == exFullDesignRow) {
            getMessagesController().openByUserName("BBedeo", this, 1);
        } else if (position == floppiIconsRow) {
            getMessagesController().openByUserName("myiov", this, 1);
        }
    }

    private class ListAdapter extends BaseListAdapter {

        public ListAdapter(Context context) {
            super(context);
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
                case TYPE_TEXT: {
                    TextCell cell = (TextCell) holder.itemView;
                    if (position == glassSandboxRow) {
                        cell.setTextAndIcon(getString(R.string.OEGeneralGlassSandbox), R.drawable.msg_photo_settings, false);
                    } else if (position == sourceRow) {
                        cell.setTextAndValueAndIcon(getString(R.string.OpenExteraSource),
                                "GitHub", R.drawable.msg_language, true);
                    } else if (position == issuesRow) {
                        cell.setTextAndValueAndIcon(getString(R.string.OpenExteraIssues),
                                "GitHub Issues", R.drawable.msg_report, true);
                    } else if (position == upstreamRow) {
                        cell.setTextAndIcon(getString(R.string.ExFullGramUpstream), R.drawable.msg_link2, false);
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
                    // то есть 21dp и 71dp вместо дефолтных 16dp и 58dp.
                    cell.setImageLeft(21);
                    cell.setOffsetFromImage(71);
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
            return viewType == TYPE_TEXT || viewType == TYPE_CHECK;
        }

        @Override
        public int getItemViewType(int position) {
            if (position == aboutRow) {
                return TYPE_ABOUT;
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
