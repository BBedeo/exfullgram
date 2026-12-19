package app.exteraless.settings;

import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.messenger.LocaleController.formatString;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.LiteMode;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextDetailSettingsCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.LiteModeSettingsActivity;
import org.telegram.ui.MainTabsLayout;

import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.appearance.CustomFonts;
import app.exteraless.appearance.AppearancePresets;
import app.exteraless.appearance.AvatarCornersPreviewCell;
import app.exteraless.appearance.AvatarCornersSeekBar;
import app.exteraless.appearance.ChatListPreviewCell;
import app.exteraless.appearance.FabShapeCell;
import app.exteraless.appearance.FoldersPreviewCell;
import app.exteraless.appearance.LiquidGlassTuning;
import app.exteraless.appearance.SheetSurfaceMode;
import app.exteraless.appearance.UserAppearancePresets;
import app.exteraless.icons.IconPacksActivity;
import app.exteraless.pillstack.PillStackSettingsActivity;
import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.config.ConfigItem;
import tw.nekomimi.nekogram.helpers.AppRestartHelper;
import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;
import tw.nekomimi.nekogram.settings.NekoEmojiSettingsActivity;
import tw.nekomimi.nekogram.ui.cells.HeaderCell;
import xyz.nextalone.nagram.NaConfig;

import app.exteraless.chats.StartupFolder;
import tw.nekomimi.nekogram.folder.FolderIconHelper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Экран «Оформление» раздела openExtera — визуальный порт AppearancePreferencesActivity
 * из exteraGram. Живые превью (аватарки, список чатов, папки) портированы 1:1 из
 * exteraGram 10.10.1 в пакет {@link app.exteraless.appearance}.
 *
 * Настройки, у которых в NagramX уже есть аналог, привязаны к существующим ConfigItem
 * (NaConfig / NekoConfig). Чисто визуальные настройки, которых в NagramX нет,
 * хранятся в {@link AppearanceConfig} и помечены в отчёте как «только UI».
 */
public class OpenExteraAppearanceActivity extends BaseNekoSettingsActivity {

    private static final int TYPE_AVATAR_CORNERS = 100;
    private static final int TYPE_CHAT_LIST = 101;
    private static final int TYPE_FOLDERS = 102;
    private static final int TYPE_SECTION_SLIDER = 103;
    /** Сворачиваемая группа со счётчиком и шевроном. */
    private static final int TYPE_EXPANDABLE_SWITCH = 104;
    /** Круглая галочка внутри группы. */
    private static final int TYPE_ROUND_CHECK = 105;
    /** Две карточки-превью формы плавающей кнопки. */
    private static final int TYPE_FAB_SHAPE = 106;
    private static final int TYPE_GLASS_SLIDER_BASE = 107;
    private static final int GLASS_SLIDER_COUNT = 7;

    // Design presets
    private int presetsHeaderRow;
    private int designPresetRow;
    private int saveUserPresetRow;
    private int importUserPresetRow;
    private int presetsDividerRow;
    private boolean applyingPreset;

    // Appearance
    private int appearanceHeaderRow;
    private int fabShapeRow;
    private int useSystemFontsRow;
    private int customFontRow;
    private int gooeyAvatarRow;
    private int elasticDragPillsRow;
    private int customThemesRow;
    private int appearanceDividerRow;

    // Sections (UI only)
    private int sectionsHeaderRow;
    private int sectionRadiusRow;
    private int separateHeadersRow;
    private int dividerStyleRow;
    private int segmentedDialogsRow;
    private int segmentGapRow;
    private int segmentedGroupHeadersRow;
    private int jellyRow;
    private int animatedNumbersRow;
    private int typingBubbleRow;
    private int detailedSettingsRow;
    private int sectionsDividerRow;

    // Blur
    private int blurHeaderRow;
    private int universalLiquidGlassRow;
    private int liquidGlassMaterialRow;
    private int liquidGlassPowerSaverRow;
    private int glassAdvancedRow;
    private final int[] liquidGlassSliderRows = new int[GLASS_SLIDER_COUNT];
    private int glassMotionRow;
    private int glassAdaptiveRow;
    private int glassOutlineRow;
    private int glassMessageMenuRow;
    private int iosMessageMenuRow;
    private int iosMessageMenuOpenRow;
    private int forceBlurRow;
    private int disableAvatarBlurRow;
    private int blurDividerRow;

    private int glassTouchHeaderRow;
    private int glassTouchPressRow;
    private int glassTouchSelectionRow;
    private int glassTouchBackRow;
    private int glassTouchPagesRow;
    private int glassTouchDividerRow;

    // Calls — independent of the glass master switch
    private int callsHeaderRow;
    private int hideVoIPLabelsRow;
    private int callsDividerRow;

    // Avatar corners
    private int avatarCornersPreviewRow;
    private int singleCornerRadiusRow;
    private int avatarsDividerRow;

    // Chat list
    private int chatListHeaderRow;
    private int chatListPreviewRow;
    private int forceSnowRow;
    private int centerTitleRow;
    // Material Design 3: сворачиваемая группа и пять вложенных стилей.
    private int md3GroupRow;
    private int md3LoadingRow;
    private int md3SliderRow;
    private int md3SwitchRow;
    private int md3ChatHeaderRow;
    private int md3NavBarRow;
    private int md3ListItemsRow;
    private int md3PlayerRow;
    private int md3MiniPlayerRow;
    private int md3ProfileCardRow;
    private int md3ProfileAuraRow;
    private boolean md3Expanded;
    private int iosGroupRow;
    private int iosLoadingRow;
    private int iosSliderRow;
    private int iosSwitchRow;
    private int iosChatHeaderRow;
    private int iosProfileCardRow;
    private int iosProfileAuraRow;
    private int iosNavBarRow;
    private int iosListItemsRow;
    private int iosPlayerRow;
    private int iosMiniPlayerRow;
    private boolean iosExpanded;
    private int senderMiniAvatarsRow;
    private int titleTextRow;
    private int chatListDividerRow;

    // Folders
    private int foldersHeaderRow;
    private int foldersPreviewRow;
    private int tabTitleStyleRow;
    private int startupFolderRow;
    private int tabCounterRow;
    private int foldersDividerRow;

    // Links
    private int linksHeaderRow;
    private int appNavigationRow;
    private int iconPacksRow;
    private int emojiSetsRow;
    private int pillStackRow;
    private int playerStyleRow;
    private int hidingRow;
    private int linksDividerRow;

    private AvatarCornersPreviewCell avatarCornersPreviewCell;
    private ChatListPreviewCell chatListPreviewCell;
    private FoldersPreviewCell foldersPreviewCell;
    private FabShapeCell fabShapeCell;

    /**
     * Отложенный rebuild после слайдера радиуса секций. exteraGram
     * (handleSectionRadiusChange :335-343) зовёт rebuildFragments на каждое изменение,
     * но у него слайдер — Material-виджет с редкими колбэками; наш SeekBarView отдаёт
     * значение на каждый dp, и пересборка всех фрагментов на каждом шаге даёт рывки.
     */
    private final Runnable sectionRadiusRebuild = this::rebuildAll;
    /** Debounced visual refresh: do not rebuild the fragment on every slider tick. */
    private final Runnable glassPrecisionRebuild = () -> {
        org.telegram.utils.glass.GlassEngine.getCurrentGlassSettings();
        rebuildAll();
    };
    private final org.telegram.messenger.Utilities.Callback<Boolean> powerSaverListener = applied -> notifyRow(liquidGlassPowerSaverRow);
    private boolean powerSaverListenerRegistered;

    public OpenExteraAppearanceActivity() {
        super();
        AppearanceConfig.init();
    }

    @Override
    protected List<CollapsibleGroup> collapsibleGroups() {
        return Arrays.asList(
                new CollapsibleGroup(() -> md3Expanded, expanded -> md3Expanded = expanded),
                new CollapsibleGroup(() -> iosExpanded, expanded -> iosExpanded = expanded));
    }

    @Override
    protected void updateRows() {
        super.updateRows();

        presetsHeaderRow = addRow("presetsHeader");
        designPresetRow = addRow("designPreset");
        saveUserPresetRow = addRow("saveUserPreset");
        importUserPresetRow = addRow("importUserPreset");
        presetsDividerRow = addRow();

        avatarCornersPreviewRow = addRow("avatarCorners");
        singleCornerRadiusRow = addRow("singleCornerRadius");
        avatarsDividerRow = addRow();

        chatListHeaderRow = addRow("chatListHeader");
        chatListPreviewRow = addRow("chatListPreview");
        forceSnowRow = addRow("forceSnow");
        centerTitleRow = addRow("centerTitle");
        senderMiniAvatarsRow = addRow("senderMiniAvatars");
        titleTextRow = addRow("titleText");
        chatListDividerRow = addRow();

        foldersHeaderRow = addRow("foldersHeader");
        foldersPreviewRow = addRow("foldersPreview");
        tabTitleStyleRow = addRow("tabTitleStyle");
        startupFolderRow = getMessagesController().getDialogFilters().size() > 1 ? addRow("startupFolder") : -1;
        tabCounterRow = addRow("tabCounter");
        foldersDividerRow = addRow();

        // Порядок как в 12.9.0: строки-переходы идут сразу после «Chat Folders»,
        // до секции общего вида.
        linksHeaderRow = addRow("linksHeader");
        appNavigationRow = addRow("appNavigation");
        iconPacksRow = addRow("iconPacks");
        emojiSetsRow = addRow("emojiSets", "EmojiSets");
        pillStackRow = addRow("pillStack");
        playerStyleRow = addRow("playerStyle");
        hidingRow = addRow("hiding");
        linksDividerRow = addRow();

        appearanceHeaderRow = addRow("appearanceHeader");
        fabShapeRow = addRow("fabShape");
        useSystemFontsRow = addRow("useSystemFonts");
        customFontRow = addRow("customFont");
        // Material Design 3 — сворачиваемая группа, как у exteraGram
        // (AppearancePreferencesActivity: asExteraExpandableSwitch + пять asRoundCheckbox).
        // Прежние отдельные селекторы «стиль переключателей» и «стиль слайдеров»
        // стали двумя галочками внутри неё.
        md3GroupRow = addRow("md3Styles");
        if (md3Expanded) {
            md3LoadingRow = addRow("md3Loading");
            md3SliderRow = addRow("md3Slider");
            md3SwitchRow = addRow("md3Switch");
            md3ChatHeaderRow = addRow("md3ChatHeader");
            md3ProfileCardRow = addRow("md3ProfileCard");
            md3ProfileAuraRow = addRow("md3ProfileAura");
            md3NavBarRow = addRow("md3NavBar");
            md3ListItemsRow = addRow("md3ListItems");
            md3PlayerRow = addRow("md3Player");
            md3MiniPlayerRow = addRow("md3MiniPlayer");
        } else {
            md3LoadingRow = md3SliderRow = md3SwitchRow = md3ChatHeaderRow = md3NavBarRow = md3ListItemsRow = -1;
            md3PlayerRow = md3MiniPlayerRow = md3ProfileCardRow = md3ProfileAuraRow = -1;
        }
        iosGroupRow = addRow("iosStyles");
        if (iosExpanded) {
            iosLoadingRow = addRow("iosLoading");
            iosSliderRow = addRow("iosSlider");
            iosSwitchRow = addRow("iosSwitch");
            iosChatHeaderRow = addRow("iosChatHeader");
            iosProfileCardRow = addRow("iosProfileCard");
            iosProfileAuraRow = addRow("iosProfileAura");
            iosNavBarRow = addRow("iosNavBar");
            iosListItemsRow = addRow("iosListItems");
            iosPlayerRow = addRow("iosPlayer");
            iosMiniPlayerRow = addRow("iosMiniPlayer");
        } else {
            iosLoadingRow = iosSliderRow = iosSwitchRow = iosChatHeaderRow = iosProfileCardRow = iosProfileAuraRow = -1;
            iosNavBarRow = iosListItemsRow = iosPlayerRow = iosMiniPlayerRow = -1;
        }
        gooeyAvatarRow = addRow("gooeyAvatar");
        elasticDragPillsRow = addRow("elasticDragPills");
        jellyRow = addRow("jellyAnimations");
        animatedNumbersRow = addRow("animatedNumbers");
        typingBubbleRow = addRow("typingBubbleAtBottom");
        customThemesRow = addRow("customThemes");
        appearanceDividerRow = addRow();

        final boolean detailed = AppearanceConfig.detailedSettings.Bool();
        detailedSettingsRow = addRow("detailedSettings");
        sectionsHeaderRow = addRow("sectionsHeader");
        sectionRadiusRow = addRow("sectionRadius");
        separateHeadersRow = detailed ? addRow("separateHeaders") : -1;
        dividerStyleRow = addRow("dividerStyle");
        segmentedDialogsRow = AppearanceConfig.dividerStyle.Int() == AppearanceConfig.DIVIDER_SEGMENTS
                ? addRow("segmentedDialogs") : -1;
        segmentGapRow = (segmentedDialogsRow >= 0 && detailed) ? addRow("segmentGap") : -1;
        segmentedGroupHeadersRow = (segmentedDialogsRow >= 0 && detailed) ? addRow("segmentedGroupHeaders") : -1;
        sectionsDividerRow = addRow();

        blurHeaderRow = addRow("blurHeader");
        universalLiquidGlassRow = addRow("universalLiquidGlass");
        liquidGlassMaterialRow = AppearanceConfig.universalLiquidGlass() ? addRow("liquidGlassMaterial") : -1;
        liquidGlassPowerSaverRow = AppearanceConfig.universalLiquidGlass() ? addRow("liquidGlassPowerSaver") : -1;
        glassAdvancedRow = (AppearanceConfig.universalLiquidGlass() && detailed) ? addRow("glassAdvanced") : -1;
        for (int i = 0; i < GLASS_SLIDER_COUNT; i++) liquidGlassSliderRows[i] = -1;
        glassMotionRow = glassAdaptiveRow = -1;
        if (detailed && AppearanceConfig.universalLiquidGlass() && AppearanceConfig.liquidGlassAdvanced.Bool()) {
            for (int i = 0; i < GLASS_SLIDER_COUNT; i++) {
                liquidGlassSliderRows[i] = addRow("glassPrecision" + i);
            }
            glassMotionRow = addRow("glassMotion");
            glassAdaptiveRow = addRow("glassAdaptive");
        }
        glassOutlineRow = addRow("glassOutline");
        glassMessageMenuRow = detailed ? addRow("glassMessageMenu") : -1;
        final boolean m3 = SheetSurfaceMode.isM3(null);
        iosMessageMenuRow = m3 ? -1 : addRow("iosMessageMenu");
        iosMessageMenuOpenRow = !m3 && AppearanceConfig.isIosMessageMenu() ? addRow("iosMessageMenuOpen") : -1;
        forceBlurRow = addRow("forceBlur");
        disableAvatarBlurRow = detailed ? addRow("disableAvatarBlur") : -1;
        blurDividerRow = addRow();

        glassTouchHeaderRow = addRow("glassTouchHeader");
        glassTouchPressRow = addRow("glassTouchPress");
        glassTouchSelectionRow = addRow("glassTouchSelection");
        glassTouchBackRow = addRow("glassTouchBack");
        glassTouchPagesRow = addRow("glassTouchPages");
        glassTouchDividerRow = addRow();

        callsHeaderRow = addRow("callsHeader");
        hideVoIPLabelsRow = addRow("hideVoIPControlLabels");
        callsDividerRow = addRow();

    }

    @Override
    protected String getActionBarTitle() {
        return getString(R.string.OEAppearanceTitle);
    }

    @Override
    public int getSearchGuid() {
        return 21000;
    }

    @Override
    public int getSearchIcon() {
        return R.drawable.msg_theme;
    }

    @Override
    public String getSearchPrefix() {
        return "OEAppearance";
    }

    @Override
    protected String getKey() {
        return "exteraless_appearance";
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new ListAdapter(context);
    }

    /**
     * Пересобрать список строк. Нужен там, где меняется их состав: базовый класс
     * зовёт updateRows() только в onFragmentCreate, поэтому одного
     * notifyDataSetChanged недостаточно.
     */
    private void rebuildRowsAndNotify() {
        updateRows();
        if (listAdapter != null) {
            listAdapter.notifyDataSetChanged();
        }
    }

    private void rebuildAll() {
        if (parentLayout != null) {
            parentLayout.rebuildAllFragmentViews(false, false);
        }
        notifyPresetRows();
    }

    private void notifyPresetRows() {
        if (applyingPreset || listView == null || listView.isComputingLayout()) {
            return;
        }
        notifyRow(designPresetRow);
    }

    private CharSequence presetTitle(int presetId) {
        switch (presetId) {
            case AppearancePresets.PRESET_MAX_IOS_GLASS:
                return getString(R.string.OEAppearancePresetMaxIosGlass);
            case AppearancePresets.PRESET_BALANCED_IOS_GLASS:
                return getString(R.string.OEAppearancePresetBalancedIosGlass);
            case AppearancePresets.PRESET_MATERIAL3:
                return getString(R.string.OEAppearancePresetMaterial3);
            case AppearancePresets.PRESET_CLASSIC:
                return getString(R.string.OEAppearancePresetClassic);
            default:
                return getString(R.string.OEAppearancePresetCustom);
        }
    }

    private void showDesignPresetDialog() {
        RecyclerView.ViewHolder holder = listView != null
                ? listView.findViewHolderForAdapterPosition(designPresetRow)
                : null;
        showDesignPresetDialog(holder != null ? holder.itemView : fragmentView);
    }

    private void showDesignPresetDialog(View anchorView) {
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        final int[] ids = {
                AppearancePresets.PRESET_MAX_IOS_GLASS,
                AppearancePresets.PRESET_BALANCED_IOS_GLASS,
                AppearancePresets.PRESET_MATERIAL3,
                AppearancePresets.PRESET_CLASSIC
        };
        final CharSequence[] titles = {
                getString(R.string.OEAppearancePresetMaxIosGlass),
                getString(R.string.OEAppearancePresetBalancedIosGlass),
                getString(R.string.OEAppearancePresetMaterial3),
                getString(R.string.OEAppearancePresetClassic)
        };
        final CharSequence[] infos = {
                getString(R.string.OEAppearancePresetMaxIosGlassInfo),
                getString(R.string.OEAppearancePresetBalancedIosGlassInfo),
                getString(R.string.OEAppearancePresetMaterial3Info),
                getString(R.string.OEAppearancePresetClassicInfo)
        };
        final int current = AppearancePresets.currentPreset();
        final String currentUser = current == AppearancePresets.PRESET_CUSTOM ? UserAppearancePresets.currentName() : null;
        final View anchor = anchorView != null ? anchorView : fragmentView;
        if (anchor == null) {
            return;
        }
        final java.util.List<UserAppearancePresets.UserPreset> userPresets = UserAppearancePresets.list();
        final ItemOptions options = ItemOptions.makeOptions(this, anchor, !userPresets.isEmpty(), false)
                .growFrom(anchor)
                .setMinWidth(300)
                .setMaxHeight((int) (AndroidUtilities.displaySize.y * 0.65f));
        options.addText(getString(R.string.OEAppearancePreset), 16, AndroidUtilities.bold(), AndroidUtilities.dp(300));
        options.addGap();
        for (int i = 0; i < ids.length; i++) {
            final int presetId = ids[i];
            options.addChecked(presetId == current, titles[i], infos[i], () -> applyDesignPreset(presetId), null);
        }
        for (UserAppearancePresets.UserPreset preset : userPresets) {
            final ItemOptions actions = options.makeSwipeback();
            actions.add(R.drawable.msg_arrow_back, getString(R.string.Back), () -> options.closeSwipeback());
            actions.addGap();
            actions.add(R.drawable.msg_edit, getString(R.string.Rename), () -> showPresetNameDialog(
                    getString(R.string.Rename), preset.getName(), name -> {
                        if (UserAppearancePresets.rename(preset.getName(), name) != null) {
                            notifyPresetRows();
                        }
                    }));
            actions.add(R.drawable.msg_share, getString(R.string.ShareFile),
                    () -> UserAppearancePresets.share(activity, preset));
            actions.add(R.drawable.msg_delete, getString(R.string.Delete), true,
                    () -> confirmDeleteUserPreset(preset));
            options.addChecked(preset.getName().equals(currentUser), preset.getName(),
                    getString(R.string.OEAppearanceUserPresetInfo),
                    () -> applyUserPreset(preset),
                    () -> options.openSwipeback(actions));
            final ActionBarMenuSubItem rowItem = options.getLastSubItem();
            if (rowItem != null) {
                rowItem.setRightIcon(R.drawable.msg_arrowright, v -> rowItem.performLongClick());
            }
        }
        options.show();
    }

    private void applyDesignPreset(int presetId) {
        if (!AppearancePresets.applyPreset(presetId, getParentActivity())) {
            return;
        }
        afterPresetApplied(presetTitle(presetId));
    }

    /** Подпись строки «Выбранный пресет»: встроенный, свой или «Пользовательский». */
    private CharSequence currentPresetLabel() {
        int builtIn = AppearancePresets.currentPreset();
        if (builtIn == AppearancePresets.PRESET_CUSTOM) {
            String user = UserAppearancePresets.currentName();
            if (user != null) {
                return user;
            }
        }
        return presetTitle(builtIn);
    }

    private void applyUserPreset(UserAppearancePresets.UserPreset preset) {
        if (UserAppearancePresets.apply(preset, getParentActivity())) {
            afterPresetApplied(preset.getName());
        }
    }

    private void confirmDeleteUserPreset(UserAppearancePresets.UserPreset preset) {
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(activity, resourcesProvider);
        builder.setTitle(getString(R.string.Delete));
        builder.setMessage(formatString(R.string.OEAppearanceUserPresetDeleteConfirm, preset.getName()));
        builder.setPositiveButton(getString(R.string.Delete), (d, w) -> {
            UserAppearancePresets.delete(preset.getName());
            notifyPresetRows();
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        AlertDialog dialog = builder.create();
        showDialog(dialog);
        android.widget.TextView button = (android.widget.TextView) dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE);
        if (button != null) {
            button.setTextColor(getThemedColor(Theme.key_text_RedBold));
        }
    }

    private void showSaveUserPresetDialog() {
        String suggested = UserAppearancePresets.uniqueName(
                formatString(R.string.OEAppearanceUserPresetDefaultName, UserAppearancePresets.list().size() + 1));
        showPresetNameDialog(getString(R.string.OEAppearanceSaveUserPreset), suggested, name -> {
            UserAppearancePresets.UserPreset saved = UserAppearancePresets.saveCurrent(name);
            if (saved == null) {
                return;
            }
            notifyPresetRows();
            BulletinFactory.of(this)
                    .createSimpleBulletin(R.raw.done,
                            formatString(R.string.OEAppearanceUserPresetSaved, saved.getName()))
                    .show();
        });
    }

    /** Поле имени пресета; тот же вид, что у диалога собственного заголовка. Пустое имя не принимается. */
    private void showPresetNameDialog(String title, String initial, java.util.function.Consumer<String> onDone) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        EditTextBoldCursor editText = new EditTextBoldCursor(context);
        editText.lineYFix = true;
        editText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        editText.setText(initial);
        editText.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        editText.setHintColor(getThemedColor(Theme.key_groupcreate_hintText));
        editText.setHintText(getString(R.string.OEAppearanceUserPresetName));
        editText.setFocusable(true);
        editText.setSingleLine(true);
        editText.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        editText.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(64)});
        editText.setBackground(null);
        editText.setLineColors(getThemedColor(Theme.key_windowBackgroundWhiteInputField),
                getThemedColor(Theme.key_windowBackgroundWhiteInputFieldActivated),
                getThemedColor(Theme.key_text_RedRegular));
        editText.setCursorColor(getThemedColor(Theme.key_windowBackgroundWhiteInputFieldActivated));
        editText.setPadding(0, AndroidUtilities.dp(6), 0, AndroidUtilities.dp(6));

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.addView(editText, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT,
                LayoutHelper.WRAP_CONTENT, 24f, 0f, 24f, 10f));

        AlertDialog.Builder builder = new AlertDialog.Builder(context, resourcesProvider);
        builder.setTitle(title);
        builder.makeCustomMaxHeight();
        builder.setView(container);
        builder.setWidth(AndroidUtilities.dp(292));
        builder.setPositiveButton(getString(R.string.Save), (dialog, which) -> {
            String value = editText.getText() == null ? "" : editText.getText().toString().trim();
            if (!TextUtils.isEmpty(value)) {
                onDone.accept(value);
            }
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> {
            editText.requestFocus();
            editText.selectAll();
            AndroidUtilities.showKeyboard(editText);
        });
        showDialog(dialog, d -> AndroidUtilities.hideKeyboard(editText));
    }

    private static final int REQUEST_CODE_IMPORT_PRESET = 7422;

    private void pickUserPresetFile() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQUEST_CODE_IMPORT_PRESET);
        } catch (Exception e) {
            org.telegram.messenger.FileLog.e(e);
        }
    }

    private void importUserPreset(android.net.Uri uri) {
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        UserAppearancePresets.UserPreset parsed = UserAppearancePresets.readImport(activity, uri);
        if (parsed == null) {
            BulletinFactory.of(this).createErrorBulletin(getString(R.string.OEAppearanceUserPresetInvalid)).show();
            return;
        }
        UserAppearancePresets.UserPreset added = UserAppearancePresets.addImported(parsed);
        notifyPresetRows();
        BulletinFactory.of(this)
                .createSimpleBulletin(R.raw.done,
                        formatString(R.string.OEAppearanceUserPresetImported, added.getName()))
                .show();
    }

    /** Обновить экран после любого пресета и показать, какой применён. */
    private void afterPresetApplied(CharSequence title) {
        applyingPreset = true;
        try {
            if (listView != null) {
                listView.setSections(
                        AndroidUtilities.dp(12),
                        AndroidUtilities.dp(AppearanceConfig.sectionRadius()),
                        true);
                listView.invalidate();
                listView.invalidateItemDecorations();
            }
            if (fragmentView != null) {
                fragmentView.setBackgroundColor(app.exteraless.appearance.M3SurfaceHelper.getCanvasColor(resourcesProvider));
            }
            if (actionBar != null) {
                actionBar.invalidate();
            }
            if (fabShapeCell != null) {
                fabShapeCell.updateSelection(true);
            }
            if (chatListPreviewCell != null) {
                chatListPreviewCell.updateCentered(true);
            }
            invalidatePreviews();
            getNotificationCenter().postNotificationName(NotificationCenter.mainUserInfoChanged);
            rebuildRowsAndNotify();
            rebuildAll();
        } finally {
            applyingPreset = false;
        }
        if (getParentActivity() != null) {
            BulletinFactory.of(this)
                    .createSimpleBulletin(R.raw.info,
                            formatString(R.string.OEAppearancePresetApplied, title))
                    .show();
        }
        if (AppearanceConfig.universalLiquidGlass()) {
            showPowerSaverNotice();
        }
    }

    private void showPowerSaverNotice() {
        if (!LiquidGlassTuning.isPowerSaverBlocking() || getParentActivity() == null) {
            return;
        }
        BulletinFactory.of(this)
                .createSimpleBulletin(R.raw.info,
                        formatString(R.string.OEAppearancePowerSaverActive, LiteMode.getPowerSaverLevel()),
                        getString(R.string.OEAppearancePowerSaverSettings),
                        () -> presentFragment(new LiteModeSettingsActivity()))
                .show();
    }

    private String powerSaverGlassSubtitle() {
        if (!LiteMode.isPowerSaverApplied()) {
            return getString(R.string.OEAppearanceLiquidGlassPowerSaverInfo);
        }
        final int level = LiteMode.getBatteryLevel();
        final boolean paused = AppearanceConfig.liquidGlassRespectsPowerSaver();
        if (level >= 0) {
            return formatString(paused
                    ? R.string.OEAppearanceLiquidGlassPowerSaverActivePaused
                    : R.string.OEAppearanceLiquidGlassPowerSaverActiveKept, level);
        }
        return getString(paused
                ? R.string.OEAppearanceLiquidGlassPowerSaverOnPaused
                : R.string.OEAppearanceLiquidGlassPowerSaverOnKept);
    }

    /**
     * Пересобрать чужие экраны и обновить этот.
     *
     * rebuildAllFragmentViews(false, ...) намеренно пропускает последний фрагмент
     * стека — то есть ровно тот, который открыт. Свои строки поэтому обновляем
     * сами: галочки внутри группы и счётчик «N/8» ставятся при привязке, а стиль
     * переключателей и слайдеров читается при отрисовке.
     */
    private void notifyRow(int row) {
        if (listAdapter != null && row >= 0) {
            listAdapter.notifyItemChanged(row);
        }
    }

    private void rebuildAllAndSelf(View clicked, boolean checked) {
        if (clicked instanceof org.telegram.ui.Cells.CheckBoxCell) {
            ((org.telegram.ui.Cells.CheckBoxCell) clicked).setChecked(checked, true);
        }
        if (listAdapter != null && md3GroupRow >= 0) {
            listAdapter.notifyItemChanged(md3GroupRow);
        }
        if (listAdapter != null && iosGroupRow >= 0) {
            listAdapter.notifyItemChanged(iosGroupRow);
        }
        if (listView != null) {
            for (int i = 0; i < listView.getChildCount(); i++) {
                listView.getChildAt(i).invalidate();
            }
        }
        rebuildAll();
    }

    private static final int REQUEST_CODE_IMPORT_FONT = 7421;

    private void showCustomFontDialog() {
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        java.util.List<String> fonts = CustomFonts.list();
        java.util.List<CharSequence> items = new java.util.ArrayList<>();
        items.add(getString(R.string.OEAppearanceCustomFontDefault));
        items.addAll(fonts);
        items.add(getString(R.string.OEAppearanceCustomFontImport));
        String active = CustomFonts.active();
        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setTitle(getString(R.string.OEAppearanceCustomFont))
                .setItems(items.toArray(new CharSequence[0]), (d, which) -> {
                    if (which == items.size() - 1) {
                        pickFontFile();
                    } else {
                        CustomFonts.select(which == 0 ? "" : fonts.get(which - 1));
                        notifyRow(customFontRow);
                        showRestartHint();
                    }
                })
                .setNegativeButton(getString(R.string.Cancel), null);
        if (!active.isEmpty()) {
            builder.setNeutralButton(getString(R.string.OEAppearanceCustomFontDelete), (d, w) -> {
                CustomFonts.delete(active);
                notifyRow(customFontRow);
                showRestartHint();
            });
        }
        showDialog(builder.create());
    }

    private void pickFontFile() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQUEST_CODE_IMPORT_FONT);
        } catch (Exception e) {
            org.telegram.messenger.FileLog.e(e);
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQUEST_CODE_IMPORT_PRESET) {
            if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
                importUserPreset(data.getData());
            }
            return;
        }
        if (requestCode != REQUEST_CODE_IMPORT_FONT || resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        android.net.Uri uri = data.getData();
        String name = null;
        try (android.database.Cursor c = activity.getContentResolver().query(uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                name = c.getString(0);
            }
        } catch (Exception ignore) {
        }
        String stored = null;
        try (java.io.InputStream in = activity.getContentResolver().openInputStream(uri)) {
            if (in != null) {
                stored = CustomFonts.importFont(in, name);
            }
        } catch (Exception e) {
            org.telegram.messenger.FileLog.e(e);
        }
        if (stored == null) {
            BulletinFactory.of(this).createErrorBulletin(getString(R.string.OEAppearanceCustomFontInvalid)).show();
            return;
        }
        CustomFonts.select(stored);
        notifyRow(customFontRow);
        showRestartHint();
    }

    private void showRestartHint() {
        if (getParentActivity() == null) {
            return;
        }
        BulletinFactory.of(this)
                .createSimpleBulletin(R.raw.info, getString(R.string.OEAppearanceNeedRestart),
                        getString(R.string.OEAppearanceRestartNow),
                        () -> {
                            Activity activity = getParentActivity();
                            if (activity != null) {
                                AppRestartHelper.triggerRebirth(activity,
                                        new Intent(activity, LaunchActivity.class));
                            }
                        })
                .show();
    }

    private void showSelector(int position, String title, CharSequence[] items, ConfigItem item, Runnable after) {
        if (getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle(title);
        builder.setItems(items, (dialog, which) -> {
            item.setConfigInt(which);
            if (listAdapter != null) {
                listAdapter.notifyItemChanged(position);
            }
            if (after != null) {
                after.run();
            }
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        showDialog(builder.create());
    }

    private CharSequence[] iosMessageMenuOpenOptions() {
        return new CharSequence[]{
                getString(R.string.OEAppearanceIosMessageMenuOpenTap),
                getString(R.string.OEAppearanceIosMessageMenuOpenHold),
                getString(R.string.OEAppearanceIosMessageMenuOpenBoth)
        };
    }

    private CharSequence[] titleTextOptions() {
        return new CharSequence[]{
                getString(R.string.OEAppearanceTitleTextApp),
                getString(R.string.OEAppearanceTitleTextUsername),
                getString(R.string.OEAppearanceTitleTextName),
                getString(R.string.FilterChats),
                getString(R.string.OEAppearanceTitleTextCustom)
        };
    }

    private void showTitleTextSelector(Runnable onChanged) {
        if (getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle(getString(R.string.OEAppearanceTitleText));
        builder.setItems(titleTextOptions(), (dialog, which) -> {
            if (which == AppearanceConfig.TITLE_TEXT_CUSTOM) {
                showCustomTitleDialog(onChanged);
            } else {
                setTitleText(which, onChanged);
            }
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        showDialog(builder.create());
    }

    private void setTitleText(int value, Runnable onChanged) {
        AppearanceConfig.titleText.setConfigInt(value);
        if (listAdapter != null) {
            listAdapter.notifyItemChanged(titleTextRow);
        }
        onChanged.run();
    }

    private void showCustomTitleDialog(Runnable onChanged) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        ConfigItem customTitle = NaConfig.INSTANCE.getCustomTitle();

        EditTextBoldCursor editText = new EditTextBoldCursor(context);
        editText.lineYFix = true;
        editText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        if (!customTitle.defaultValue.equals(customTitle.String())) {
            editText.setText(customTitle.String());
        }
        editText.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        editText.setHintColor(getThemedColor(Theme.key_groupcreate_hintText));
        editText.setHintText(getString(R.string.OEAppearanceTitleTextApp));
        editText.setFocusable(true);
        editText.setSingleLine(true);
        editText.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        editText.setBackground(null);
        editText.setLineColors(getThemedColor(Theme.key_windowBackgroundWhiteInputField),
                getThemedColor(Theme.key_windowBackgroundWhiteInputFieldActivated),
                getThemedColor(Theme.key_text_RedRegular));
        editText.setCursorColor(getThemedColor(Theme.key_windowBackgroundWhiteInputFieldActivated));
        editText.setPadding(0, AndroidUtilities.dp(6), 0, AndroidUtilities.dp(6));

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.addView(editText, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT,
                LayoutHelper.WRAP_CONTENT, 24f, 0f, 24f, 10f));

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(getString(R.string.OEAppearanceTitleText));
        builder.makeCustomMaxHeight();
        builder.setView(container);
        builder.setWidth(AndroidUtilities.dp(292));
        builder.setPositiveButton(getString(R.string.Done), (dialog, which) -> {
            String value = editText.getText() == null ? "" : editText.getText().toString().trim();
            if (TextUtils.isEmpty(value)) {
                customTitle.setConfigString((String) customTitle.defaultValue);
                setTitleText(0, onChanged);
            } else {
                customTitle.setConfigString(value);
                setTitleText(AppearanceConfig.TITLE_TEXT_CUSTOM, onChanged);
            }
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);

        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> {
            editText.requestFocus();
            editText.setSelection(editText.length());
            AndroidUtilities.showKeyboard(editText);
        });
        showDialog(dialog, d -> AndroidUtilities.hideKeyboard(editText));
    }

    /**
     * Порядок пунктов «Folder Title» — «Names with Icons», «Names only», «Icons only»;
     * у NekoConfig.tabsTitleType значения 0 TEXT, 1 ICON, 2 MIX.
     * Массив переводит индекс диалога в значение конфига.
     */
    private static final int[] TAB_TITLE_ORDER = {2, 0, 1};

    private CharSequence startupFolderName(MessagesController.DialogFilter filter) {
        return filter.isDefault() ? getString(R.string.FilterAllChats) : filter.name;
    }

    private CharSequence startupFolderValue() {
        int mode = StartupFolder.getMode(currentAccount);
        if (mode == StartupFolder.MODE_LAST) {
            return getString(R.string.OEStartupFolderLast);
        }
        ArrayList<MessagesController.DialogFilter> filters = getMessagesController().getDialogFilters();
        int index = StartupFolder.targetIndex(currentAccount, filters);
        return index >= 0 ? startupFolderName(filters.get(index)) : getString(R.string.OEStartupFolderFirst);
    }

    private void showStartupFolderDialog(int position) {
        if (getParentActivity() == null) {
            return;
        }
        ArrayList<Integer> modes = new ArrayList<>();
        ArrayList<CharSequence> titles = new ArrayList<>();
        ArrayList<Integer> icons = new ArrayList<>();
        modes.add(StartupFolder.MODE_FIRST);
        titles.add(getString(R.string.OEStartupFolderFirst));
        icons.add(R.drawable.msg_folders);
        modes.add(StartupFolder.MODE_LAST);
        titles.add(getString(R.string.OEStartupFolderLast));
        icons.add(R.drawable.msg_recent);
        for (MessagesController.DialogFilter filter : getMessagesController().getDialogFilters()) {
            if (filter.isDefault() && NekoConfig.hideAllTab.Bool()) {
                continue;
            }
            modes.add(filter.id);
            titles.add(startupFolderName(filter));
            icons.add(filter.isDefault() ? R.drawable.filter_all : FolderIconHelper.getTabIcon(filter.emoticon));
        }
        int[] iconIds = new int[icons.size()];
        for (int i = 0; i < iconIds.length; i++) {
            iconIds[i] = icons.get(i);
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle(getString(R.string.OEStartupFolder));
        builder.setItems(titles.toArray(new CharSequence[0]), iconIds, (dialog, which) -> {
            StartupFolder.setMode(currentAccount, modes.get(which));
            if (listAdapter != null) {
                listAdapter.notifyItemChanged(position);
            }
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        AlertDialog dialog = builder.create();
        showDialog(dialog);
        int selected = modes.indexOf(StartupFolder.getMode(currentAccount));
        if (selected >= 0) {
            int accent = getThemedColor(Theme.key_windowBackgroundWhiteBlueText);
            dialog.setItemColor(selected, accent, accent);
        }
    }

    private CharSequence[] tabTitleOptions() {
        return new CharSequence[]{
                getString(R.string.OEAppearanceTabTitleStyleTextWithIcons),
                getString(R.string.OEAppearanceTabTitleStyleTextOnly),
                getString(R.string.OEAppearanceTabTitleStyleIconsOnly)
        };
    }

    /** Значение конфига -> индекс в {@link #tabTitleOptions()}. */
    private static int tabTitleIndex(int configValue) {
        for (int i = 0; i < TAB_TITLE_ORDER.length; i++) {
            if (TAB_TITLE_ORDER[i] == configValue) {
                return i;
            }
        }
        return 0;
    }

    private void onDividerStyleChanged() {
        // 0 — скрыт, 1 — линия, 2 — сегменты. Скрытый привязываем к реальному NaConfig.hideDividers,
        // чтобы не разъезжался экран NekoGeneralSettingsActivity.
        NaConfig.INSTANCE.getHideDividers().setConfigBool(AppearanceConfig.dividerStyle.Int() == 0);
        // Theme.getColor читает закешированное значение — сбросить кэш обязательно.
        AppearanceConfig.invalidateDividerStyle();
        // «Сегменты» рисуются раздельными карточками, и заголовок обязан быть своей карточкой,
        // иначе секция склеивается — настройка дожимается принудительно.
        if (AppearanceConfig.dividerStyle.Int() == AppearanceConfig.DIVIDER_SEGMENTS
                && !AppearanceConfig.separateHeaders.Bool()) {
            AppearanceConfig.separateHeaders.setConfigBool(true);
        }
        if (listAdapter != null && separateHeadersRow >= 0) {
            listAdapter.notifyItemChanged(separateHeadersRow);
        }
        rebuildRowsAndNotify();
        // Цвет разделителя лежит в общей теме,
        // без applyCommonTheme новые значения не подхватят уже созданные ячейки.
        Theme.applyCommonTheme();
        if (listView != null) {
            listView.invalidate();
            listView.invalidateItemDecorations();
        }
        invalidatePreviews();
        rebuildAll();
    }

    /**
     * Новый радиус надо занести в декоратор
     * списка и перерисовать его, иначе на текущем экране ничего не меняется.
     */
    private void onSectionRadiusChanged(int value) {
        AppearanceConfig.sectionRadius.setConfigInt(value);
        if (listView != null) {
            listView.setSections(AndroidUtilities.dp(12), AndroidUtilities.dp(value), true);
            listView.invalidate();
            listView.invalidateItemDecorations();
        }
        AndroidUtilities.cancelRunOnUIThread(sectionRadiusRebuild);
        AndroidUtilities.runOnUIThread(sectionRadiusRebuild, 350);
    }

    /** Все живые превью экрана — их надо дёргать на смене темы и стиля разделителя. */
    private void invalidatePreviews() {
        if (avatarCornersPreviewCell != null) avatarCornersPreviewCell.invalidate();
        if (chatListPreviewCell != null) chatListPreviewCell.invalidate();
        if (foldersPreviewCell != null) foldersPreviewCell.invalidate();
        if (fabShapeCell != null) fabShapeCell.invalidate();
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (position == designPresetRow) {
            showDesignPresetDialog(view);
            return;
        } else if (position == saveUserPresetRow) {
            showSaveUserPresetDialog();
            return;
        } else if (position == importUserPresetRow) {
            pickUserPresetFile();
            return;
        } else if (position == iconPacksRow) {
            presentFragment(new IconPacksActivity());
            return;
        } else if (position == pillStackRow) {
            presentFragment(new PillStackSettingsActivity());
            return;
        } else if (position == playerStyleRow) {
            app.exteraless.player.PlayerSheet.openStyleEditor(this);
            return;
        } else if (position == appNavigationRow) {
            presentFragment(new OpenExteraAppNavigationActivity());
            return;
        } else if (position == emojiSetsRow) {
            presentFragment(new NekoEmojiSettingsActivity());
            return;
        } else if (position == hidingRow) {
            presentFragment(new OpenExteraChatsActivity(OpenExteraChatsActivity.SCREEN_HIDING));
            return;
        } else if (position == md3GroupRow) {
            md3Expanded = !md3Expanded;
            rebuildRowsAndNotify();
            return;
        } else if (position == md3LoadingRow) {
            boolean enable = !AppearanceConfig.newLoadingStyle.Bool();
            AppearanceConfig.newLoadingStyle.setConfigBool(enable);
            if (enable) {
                AppearanceConfig.iosLoadingStyle.setConfigBool(false);
                notifyRow(iosLoadingRow);
            }
            rebuildAllAndSelf(view, enable);
            return;
        } else if (position == md3SliderRow) {
            // Стиль слайдера читается в SeekBarView.getEffectiveSliderStyle() на каждой отрисовке,
            // стиль переключателя — в Switch на каждой; перезапуск не нужен, хватает пересборки
            // вьюх — так же делает NekoGeneralSettingsActivity.
            boolean enable = !isMd3(NaConfig.INSTANCE.getSliderStyle().Int());
            NaConfig.INSTANCE.getSliderStyle().setConfigInt(enable ? STYLE_MD3 : 0);
            if (avatarCornersPreviewCell != null) {
                avatarCornersPreviewCell.invalidate();
            }
            notifyRow(iosSliderRow);
            rebuildAllAndSelf(view, enable);
            return;
        } else if (position == md3SwitchRow) {
            boolean enable = !isMd3Switch(NaConfig.INSTANCE.getSwitchStyle().Int());
            NaConfig.INSTANCE.getSwitchStyle().setConfigInt(enable ? SWITCH_STYLE_M3 : 0);
            notifyRow(iosSwitchRow);
            rebuildAllAndSelf(view, enable);
            return;
        } else if (position == md3ChatHeaderRow) {
            boolean enable = !AppearanceConfig.newChatHeaderStyle.Bool();
            AppearanceConfig.newChatHeaderStyle.setConfigBool(enable);
            if (enable) {
                AppearanceConfig.iosChatHeader.setConfigBool(false);
                notifyRow(iosChatHeaderRow);
            }
            rebuildAllAndSelf(view, enable);
            return;
        } else if (position == md3NavBarRow) {
            boolean enable = !AppearanceConfig.newNavigationBarStyle.Bool();
            AppearanceConfig.newNavigationBarStyle.setConfigBool(enable);
            if (enable) {
                AppearanceConfig.iosNavigationBarStyle.setConfigBool(false);
                notifyRow(iosNavBarRow);
                leaveFloatingBottomNavigation();
            }
            rebuildAllAndSelf(view, enable);
            return;
        } else if (position == md3ListItemsRow) {
            boolean enable = !AppearanceConfig.m3ListItems.Bool();
            AppearanceConfig.m3ListItems.setConfigBool(enable);
            if (enable) {
                AppearanceConfig.iosListItems.setConfigBool(false);
                notifyRow(iosListItemsRow);
            }
            onM3ListItemsChanged();
            rebuildAllAndSelf(view, enable);
            return;
        } else if (position == md3PlayerRow) {
            boolean enable = !AppearanceConfig.md3Player.Bool();
            AppearanceConfig.md3Player.setConfigBool(enable);
            if (enable) {
                AppearanceConfig.iosPlayer.setConfigBool(false);
                notifyRow(iosPlayerRow);
            }
            rebuildAllAndSelf(view, enable);
            return;
        } else if (position == md3ProfileCardRow) {
            boolean enable = !AppearanceConfig.md3ProfileCard.Bool();
            AppearanceConfig.md3ProfileCard.setConfigBool(enable);
            if (enable) {
                AppearanceConfig.profileGroupedCard.setConfigBool(false);
                notifyRow(iosProfileCardRow);
            }
            notifyRow(md3ProfileCardRow);
            return;
        } else if (position == md3ProfileAuraRow) {
            boolean enable = !AppearanceConfig.md3ProfileAura.Bool();
            AppearanceConfig.md3ProfileAura.setConfigBool(enable);
            if (enable) {
                AppearanceConfig.profileAura.setConfigBool(false);
                notifyRow(iosProfileAuraRow);
            }
            notifyRow(md3ProfileAuraRow);
            return;
        } else if (position == md3MiniPlayerRow) {
            boolean enable = !AppearanceConfig.md3MiniPlayer.Bool();
            AppearanceConfig.md3MiniPlayer.setConfigBool(enable);
            if (enable) {
                AppearanceConfig.iosMiniPlayer.setConfigBool(false);
                notifyRow(iosMiniPlayerRow);
            }
            rebuildAllAndSelf(view, enable);
            return;
        } else if (position == iosGroupRow) {
            iosExpanded = !iosExpanded;
            rebuildRowsAndNotify();
            return;
        } else if (position == iosLoadingRow) {
            boolean enable = !AppearanceConfig.iosLoadingStyle.Bool();
            AppearanceConfig.iosLoadingStyle.setConfigBool(enable);
            if (enable) {
                AppearanceConfig.newLoadingStyle.setConfigBool(false);
                notifyRow(md3LoadingRow);
            }
            rebuildAllAndSelf(view, enable);
            return;
        } else if (position == iosSliderRow) {
            boolean enable = !isIosSlider(NaConfig.INSTANCE.getSliderStyle().Int());
            NaConfig.INSTANCE.getSliderStyle().setConfigInt(enable ? SLIDER_STYLE_IOS : 0);
            if (avatarCornersPreviewCell != null) {
                avatarCornersPreviewCell.invalidate();
            }
            notifyRow(md3SliderRow);
            rebuildAllAndSelf(view, enable);
            return;
        } else if (position == iosSwitchRow) {
            boolean enable = !isIosSwitch(NaConfig.INSTANCE.getSwitchStyle().Int());
            NaConfig.INSTANCE.getSwitchStyle().setConfigInt(enable ? SWITCH_STYLE_IOS : 0);
            notifyRow(md3SwitchRow);
            rebuildAllAndSelf(view, enable);
            return;
        } else if (position == iosChatHeaderRow) {
            boolean enable = !AppearanceConfig.iosChatHeader.Bool();
            AppearanceConfig.iosChatHeader.setConfigBool(enable);
            if (enable) {
                AppearanceConfig.newChatHeaderStyle.setConfigBool(false);
                notifyRow(md3ChatHeaderRow);
            }
            rebuildAllAndSelf(view, enable);
            return;
        } else if (position == iosProfileCardRow) {
            boolean enable = !AppearanceConfig.profileGroupedCard.Bool();
            AppearanceConfig.profileGroupedCard.setConfigBool(enable);
            if (enable) {
                AppearanceConfig.md3ProfileCard.setConfigBool(false);
                notifyRow(md3ProfileCardRow);
            }
            notifyRow(iosProfileCardRow);
            return;
        } else if (position == iosProfileAuraRow) {
            boolean enable = !AppearanceConfig.profileAura.Bool();
            AppearanceConfig.profileAura.setConfigBool(enable);
            if (enable) {
                AppearanceConfig.md3ProfileAura.setConfigBool(false);
                notifyRow(md3ProfileAuraRow);
            }
            notifyRow(iosProfileAuraRow);
            return;
        } else if (position == iosNavBarRow) {
            boolean enable = !AppearanceConfig.iosNavigationBarStyle.Bool();
            AppearanceConfig.iosNavigationBarStyle.setConfigBool(enable);
            if (enable) {
                AppearanceConfig.newNavigationBarStyle.setConfigBool(false);
                notifyRow(md3NavBarRow);
            }
            rebuildAllAndSelf(view, enable);
            return;
        } else if (position == iosListItemsRow) {
            boolean enable = !AppearanceConfig.iosListItems.Bool();
            AppearanceConfig.iosListItems.setConfigBool(enable);
            if (enable) {
                AppearanceConfig.m3ListItems.setConfigBool(false);
                notifyRow(md3ListItemsRow);
            }
            onM3ListItemsChanged();
            rebuildAllAndSelf(view, enable);
            return;
        } else if (position == iosPlayerRow) {
            boolean enable = !AppearanceConfig.iosPlayer.Bool();
            AppearanceConfig.iosPlayer.setConfigBool(enable);
            if (enable) {
                AppearanceConfig.md3Player.setConfigBool(false);
                notifyRow(md3PlayerRow);
            }
            rebuildAllAndSelf(view, enable);
            return;
        } else if (position == iosMiniPlayerRow) {
            boolean enable = !AppearanceConfig.iosMiniPlayer.Bool();
            AppearanceConfig.iosMiniPlayer.setConfigBool(enable);
            if (enable) {
                AppearanceConfig.md3MiniPlayer.setConfigBool(false);
                notifyRow(md3MiniPlayerRow);
            }
            rebuildAllAndSelf(view, enable);
            return;
        } else if (position == dividerStyleRow) {
            showSelector(position, getString(R.string.OEAppearanceDividerStyle), new CharSequence[]{
                    getString(R.string.OEAppearanceDividerHidden),
                    getString(R.string.OEAppearanceDividerLine),
                    getString(R.string.OEAppearanceDividerSegments)
            }, AppearanceConfig.dividerStyle, this::onDividerStyleChanged);
            return;
        } else if (position == segmentGapRow && segmentGapRow >= 0) {
            showSelector(position, getString(R.string.OEAppearanceSegmentGap), new CharSequence[]{
                    getString(R.string.OEAppearanceSegmentGapCompact),
                    getString(R.string.OEAppearanceSegmentGapNormal),
                    getString(R.string.OEAppearanceSegmentGapSpacious)
            }, AppearanceConfig.segmentGap, this::rebuildAll);
            return;
        } else if (position == universalLiquidGlassRow) {
            boolean enabled = AppearanceConfig.universalLiquidGlass.toggleConfigBool();
            if (enabled) {
                LiteMode.toggleFlag(LiteMode.FLAG_CHAT_BLUR, true);
                LiteMode.toggleFlag(LiteMode.FLAG_LIQUID_GLASS, true);
            } else {
                LiteMode.toggleFlag(LiteMode.FLAG_LIQUID_GLASS, false);
            }
            org.telegram.utils.glass.GlassEngine.getCurrentGlassSettings();
            rebuildRowsAndNotify();
            rebuildAll();
            if (enabled) showPowerSaverNotice();
            return;
        } else if (position == hideVoIPLabelsRow) {
            final boolean hidden = AppearanceConfig.hideVoIPControlLabels.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(hidden);
            }
            return;
        } else if (position == liquidGlassPowerSaverRow) {
            final boolean respect = AppearanceConfig.liquidGlassPowerSaver.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setTextAndValueAndCheck(
                        getString(R.string.OEAppearanceLiquidGlassPowerSaver),
                        powerSaverGlassSubtitle(),
                        respect, true, true);
            }
            org.telegram.utils.glass.GlassEngine.getCurrentGlassSettings();
            rebuildAll();
            if (respect) showPowerSaverNotice();
            return;
        } else if (position == glassAdvancedRow) {
            AppearanceConfig.liquidGlassAdvanced.toggleConfigBool();
            rebuildRowsAndNotify();
            return;
        } else if (position == glassMotionRow) {
            AppearanceConfig.liquidGlassMotion.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(AppearanceConfig.liquidGlassMotion.Bool());
            }
            notifyPresetRows();
            glassPrecisionRebuild.run();
            return;
        } else if (position == glassAdaptiveRow) {
            AppearanceConfig.liquidGlassAdaptive.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(AppearanceConfig.liquidGlassAdaptive.Bool());
            }
            notifyPresetRows();
            glassPrecisionRebuild.run();
            return;
        } else if (position == liquidGlassMaterialRow) {
            showSelector(position, getString(R.string.OEAppearanceLiquidGlassMaterial), new CharSequence[]{
                    getString(R.string.OEAppearanceLiquidGlassClear),
                    getString(R.string.OEAppearanceLiquidGlassBalanced),
                    getString(R.string.OEAppearanceLiquidGlassExpressive)
            }, AppearanceConfig.liquidGlassMaterial, () -> {
                org.telegram.utils.glass.GlassEngine.getCurrentGlassSettings();
                rebuildAll();
            });
            return;
        } else if (position == glassOutlineRow) {
            showSelector(position, getString(R.string.OEAppearanceGlassOutline), new CharSequence[]{
                    getString(R.string.OEAppearanceGlassOutlineGlare),
                    getString(R.string.OEAppearanceGlassOutlineSolid),
                    getString(R.string.OEAppearanceGlassOutlineHidden)
            }, AppearanceConfig.glassOutlineStyle, this::notifyPresetRows);
            return;
        } else if (position == iosMessageMenuOpenRow) {
            showSelector(position, getString(R.string.OEAppearanceIosMessageMenuOpen), iosMessageMenuOpenOptions(),
                    AppearanceConfig.iosMessageMenuOpen, null);
            return;
        } else if (position == customFontRow) {
            showCustomFontDialog();
            return;
        } else if (position == startupFolderRow) {
            showStartupFolderDialog(position);
            return;
        } else if (position == tabTitleStyleRow) {
            if (getParentActivity() == null) {
                return;
            }
            // Порядок пунктов диалога свой, значения NekoConfig.tabsTitleType тоже
            // (0 TEXT, 1 ICON, 2 MIX),
            // поэтому индекс диалога отображается через TAB_TITLE_ORDER.
            AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
            builder.setTitle(getString(R.string.OEAppearanceTabTitleStyle));
            builder.setItems(tabTitleOptions(), (dialog, which) -> {
                NekoConfig.tabsTitleType.setConfigInt(TAB_TITLE_ORDER[clamp(which, TAB_TITLE_ORDER.length)]);
                if (listAdapter != null) {
                    listAdapter.notifyItemChanged(position);
                }
                if (foldersPreviewCell != null) {
                    foldersPreviewCell.updateTabTitle(true);
                    foldersPreviewCell.updateTabIcons(true);
                }
                getNotificationCenter().postNotificationName(NotificationCenter.dialogFiltersUpdated);
            });
            builder.setNegativeButton(getString(R.string.Cancel), null);
            showDialog(builder.create());
            return;
        } else if (position == tabCounterRow) {
            showSelector(position, getString(R.string.OEAppearanceTabCounter), new CharSequence[]{
                    getString(R.string.OEAppearanceTabCounterAll),
                    getString(R.string.OEAppearanceTabCounterUnmuted),
                    getString(R.string.OEAppearanceTabCounterOff)
            }, NaConfig.INSTANCE.getIgnoreUnreadCount(), () -> {
                if (foldersPreviewCell != null) {
                    foldersPreviewCell.updateTabCounter(true);
                }
                showRestartHint();
            });
            return;
        } else if (position == centerTitleRow) {
            // Обычный переключатель, а не селектор из четырёх пунктов:
            // центровка либо есть, либо нет.
            AppearanceConfig.setCenterTitle(!AppearanceConfig.centerTitle());
            if (view instanceof org.telegram.ui.Cells.TextCheckCell) {
                ((org.telegram.ui.Cells.TextCheckCell) view)
                        .setChecked(AppearanceConfig.INSTANCE.centerTitle());
            }
            if (chatListPreviewCell != null) {
                chatListPreviewCell.updateCentered(true);
            }
            rebuildAll();
            return;
        } else if (position == titleTextRow) {
            Runnable onTitleTextChanged = () -> {
                if (chatListPreviewCell != null) {
                    chatListPreviewCell.updateTitle(true);
                    // Эмодзи-статус стоит вплотную к заголовку, и его позиция зависит от длины
                    // текста.
                    chatListPreviewCell.updateStatus(true);
                }
                getNotificationCenter().postNotificationName(
                        NotificationCenter.currentUserPremiumStatusChanged);
                // Сам заголовок списка чатов ставится один раз в DialogsActivity.createView
                // (:3645), по уведомлению он не переустанавливается — нужна пересборка вьюх.
                rebuildAll();
            };
            showTitleTextSelector(onTitleTextChanged);
            return;
        } else if (position == forceSnowRow) {
            boolean enabled = NekoConfig.actionBarDecoration.Int() != 1;
            NekoConfig.actionBarDecoration.setConfigInt(enabled ? 1 : 0);
            NaConfig.INSTANCE.getChatDecoration().setConfigInt(enabled ? 1 : 0);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(enabled);
            }
            rebuildAll();
            if (enabled) {
                showPowerSaverNotice();
            }
            return;
        } else if (position == forceBlurRow) {
            boolean enabled = !LiteMode.isEnabledSetting(LiteMode.FLAG_CHAT_BLUR);
            LiteMode.toggleFlag(LiteMode.FLAG_CHAT_BLUR, enabled);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(enabled);
            }
            rebuildAll();
            if (enabled) {
                showPowerSaverNotice();
            }
            return;
        } else if (position == glassMessageMenuRow) {
            boolean enabled = AppearanceConfig.glassMessageMenu.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(enabled);
            }
            // Стеклянное меню рисуется поверх
            // блюра, и без него настройка не даёт ничего видимого, поэтому предлагаем включить.
            if (enabled && !LiteMode.isEnabledSetting(LiteMode.FLAG_CHAT_BLUR) && getParentActivity() != null) {
                BulletinFactory.of(this)
                        .createSimpleBulletin(R.raw.info,
                                getString(R.string.OEAppearanceGlassMessageMenuBlurOff),
                                getString(R.string.Enable),
                                () -> {
                                    LiteMode.toggleFlag(LiteMode.FLAG_CHAT_BLUR, true);
                                    notifyRow(forceBlurRow);
                                    rebuildAll();
                                    showPowerSaverNotice();
                                })
                        .show();
            } else if (enabled) {
                showPowerSaverNotice();
            }
            notifyPresetRows();
            return;
        } else if (position == separateHeadersRow
                && AppearanceConfig.sectionsSeparatedHeadersForced()) {
            // При «Сегментах» строка нарисована выключенной,
            // клик по ней ничего не меняет.
            return;
        }

        ConfigItem item = null;
        boolean rebuild = false;
        boolean restart = false;
        boolean clearTypefaces = false;

        if (position == useSystemFontsRow) {
            item = NekoConfig.typeface;
            restart = true;
            clearTypefaces = true;
        } else if (position == gooeyAvatarRow) {
            item = AppearanceConfig.gooeyAvatarAnimation;
        } else if (position == elasticDragPillsRow) {
            item = AppearanceConfig.elasticDragPills;
            // Apply the indicator geometry to all already-open screens.
            rebuild = true;
        } else if (position == customThemesRow) {
            item = AppearanceConfig.customThemes;
        } else if (position == separateHeadersRow) {
            item = AppearanceConfig.separateHeaders;
        } else if (position == segmentedDialogsRow) {
            item = AppearanceConfig.segmentedDialogs;
            rebuild = true;
        } else if (position == segmentedGroupHeadersRow) {
            item = AppearanceConfig.segmentedGroupHeaders;
            rebuild = true;
        } else if (position == jellyRow) {
            item = AppearanceConfig.jellyAnimations;
        } else if (position == animatedNumbersRow) {
            item = AppearanceConfig.animatedNumbers;
        } else if (position == typingBubbleRow) {
            item = AppearanceConfig.typingBubbleAtBottom;
        } else if (position == glassTouchPressRow) {
            item = AppearanceConfig.glassTouchPress;
        } else if (position == glassTouchSelectionRow) {
            item = AppearanceConfig.glassTouchSelection;
        } else if (position == glassTouchBackRow) {
            item = AppearanceConfig.glassTouchBack;
        } else if (position == glassTouchPagesRow) {
            item = AppearanceConfig.glassTouchPages;
        } else if (position == iosMessageMenuRow) {
            item = AppearanceConfig.iosMessageMenu;
        } else if (position == detailedSettingsRow) {
            item = AppearanceConfig.detailedSettings;
        } else if (position == disableAvatarBlurRow) {
            item = NaConfig.INSTANCE.getDisableAvatarBlur();
            rebuild = true;
        } else if (position == singleCornerRadiusRow) {
            item = AppearanceConfig.singleCornerRadius;
            rebuild = true;
        } else if (position == senderMiniAvatarsRow) {
            item = AppearanceConfig.senderMiniAvatars;
        }

        if (item == null) {
            return;
        }

        boolean value = item.toggleConfigBool();
        if (clearTypefaces) {
            AndroidUtilities.clearTypefaceCache();
        }
        if (view instanceof TextCheckCell) {
            ((TextCheckCell) view).setChecked(value);
        }
        if (position == iosMessageMenuRow || position == detailedSettingsRow || position == segmentedDialogsRow) {
            rebuildRowsAndNotify();
        }
        if (rebuild) {
            rebuildAll();
        } else {
            notifyPresetRows();
        }
        if (restart) {
            showRestartHint();
        }
    }

    private static final int[] GLASS_SLIDER_LABELS = {
            R.string.OEAppearanceGlassStrength,
            R.string.OEAppearanceGlassBlur,
            R.string.OEAppearanceGlassTransparency,
            R.string.OEAppearanceGlassThickness,
            R.string.OEAppearanceGlassHighlight,
            R.string.OEAppearanceGlassLightAngle,
            R.string.OEAppearanceGlassSoftness
    };
    private static final int[] GLASS_SLIDER_MAX = {150, 100, 100, 24, 100, 360, 100};
    private static final int[] GLASS_SLIDER_MIN = {0, 0, 0, 3, 0, 0, 0};

    private ConfigItem glassSliderConfig(int i) {
        switch (i) {
            case 0: return AppearanceConfig.liquidGlassStrength;
            case 1: return AppearanceConfig.liquidGlassBlur;
            case 2: return AppearanceConfig.liquidGlassTransparency;
            case 3: return AppearanceConfig.liquidGlassThickness;
            case 4: return AppearanceConfig.liquidGlassHighlight;
            case 5: return AppearanceConfig.liquidGlassLightAngle;
            default: return AppearanceConfig.liquidGlassSoftness;
        }
    }

    private void onGlassSliderChanged(int id, int value) {
        final ConfigItem item = glassSliderConfig(id);
        if (item.Int() == value) return;
        item.setConfigInt(value);
        AndroidUtilities.cancelRunOnUIThread(glassPrecisionRebuild);
        AndroidUtilities.runOnUIThread(glassPrecisionRebuild, 600);
    }

    private class ListAdapter extends BaseListAdapter {

        public ListAdapter(Context context) {
            super(context);
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view;
            switch (viewType) {
                case TYPE_EXPANDABLE_SWITCH:
                    view = new org.telegram.ui.Cells.TextCheckCell2(mContext);
                    view.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
                    break;
                case TYPE_ROUND_CHECK: {
                    // Тип 4 — круглая галочка с отступом под вложенный пункт,
                    // ровно как у exteraGram в UniversalAdapter (view type 35).
                    org.telegram.ui.Cells.CheckBoxCell checkBoxCell =
                            new org.telegram.ui.Cells.CheckBoxCell(mContext, 4, 21, resourcesProvider);
                    checkBoxCell.getCheckBoxRound().setColor(Theme.key_switch2TrackChecked,
                            Theme.key_radioBackground, Theme.key_checkboxCheck);
                    checkBoxCell.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
                    view = checkBoxCell;
                    break;
                }
                case TYPE_AVATAR_CORNERS:
                    avatarCornersPreviewCell = new AvatarCornersPreviewCell(mContext,
                            OpenExteraAppearanceActivity.this::rebuildAll);
                    avatarCornersPreviewCell.setNeedDivider(true);
                    view = avatarCornersPreviewCell;
                    break;
                case TYPE_CHAT_LIST:
                    chatListPreviewCell = new ChatListPreviewCell(mContext);
                    view = chatListPreviewCell;
                    break;
                case TYPE_FOLDERS:
                    foldersPreviewCell = new FoldersPreviewCell(mContext, resourcesProvider);
                    view = foldersPreviewCell;
                    break;
                case TYPE_FAB_SHAPE:
                    fabShapeCell = new FabShapeCell(mContext,
                            OpenExteraAppearanceActivity.this::rebuildAll);
                    fabShapeCell.setNeedDivider(true);
                    view = fabShapeCell;
                    break;
                case TYPE_DETAIL_SETTINGS: {
                    // Базовый класс делает такую же ячейку, но многострочной; exteraGram
                    // (asButtonWithSubtext(..., 64, 60) :456-458) держит ровно 64 dp.
                    TextDetailSettingsCell detailCell = new TextDetailSettingsCell(mContext);
                    detailCell.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
                    detailCell.setMultilineDetail(false);
                    view = detailCell;
                    break;
                }
                case TYPE_GLASS_SLIDER_BASE:
                case TYPE_GLASS_SLIDER_BASE + 1:
                case TYPE_GLASS_SLIDER_BASE + 2:
                case TYPE_GLASS_SLIDER_BASE + 3:
                case TYPE_GLASS_SLIDER_BASE + 4:
                case TYPE_GLASS_SLIDER_BASE + 5:
                case TYPE_GLASS_SLIDER_BASE + 6: {
                    final int which = viewType - TYPE_GLASS_SLIDER_BASE;
                    final AvatarCornersSeekBar slider = new AvatarCornersSeekBar(
                            mContext, value -> onGlassSliderChanged(which, value),
                            GLASS_SLIDER_MIN[which], GLASS_SLIDER_MAX[which],
                            getString(GLASS_SLIDER_LABELS[which]),
                            getString(R.string.OEAppearanceGlassMin),
                            getString(R.string.OEAppearanceGlassMax));
                    slider.setValueSuffix(which == 3 ? "dp" : which == 5 ? "°" : "%");
                    slider.setValue(glassSliderConfig(which).Int());
                    slider.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
                    view = slider;
                    break;
                }
                case TYPE_SECTION_SLIDER:
                    AvatarCornersSeekBar slider = new AvatarCornersSeekBar(mContext,
                            OpenExteraAppearanceActivity.this::onSectionRadiusChanged,
                            0, AppearanceConfig.AVATAR_CORNERS_MAX,
                            getString(R.string.OEAppearanceSectionRadius),
                            getString(R.string.OEAppearanceSectionRadiusOff),
                            getString(R.string.OEAppearanceSectionRadiusMax));
                    slider.setValueSuffix("dp");
                    slider.setValue(AppearanceConfig.sectionRadius.Int());
                    slider.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
                    view = slider;
                    break;
                default:
                    return super.onCreateViewHolder(parent, viewType);
            }
            view.setLayoutParams(new RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(view);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position, boolean partial) {
            switch (holder.getItemViewType()) {
                case TYPE_HEADER: {
                    HeaderCell cell = (HeaderCell) holder.itemView;
                    if (position == presetsHeaderRow) {
                        cell.setText(getString(R.string.OEAppearancePresets));
                    } else if (position == appearanceHeaderRow) {
                        cell.setText(getString(R.string.OEAppearanceGeneral));
                    } else if (position == sectionsHeaderRow) {
                        cell.setText(getString(R.string.OEAppearanceSections));
                    } else if (position == blurHeaderRow) {
                        cell.setText(getString(R.string.OEAppearanceBlur));
                    } else if (position == callsHeaderRow) {
                        cell.setText(getString(R.string.OEAppearanceCalls));
                    } else if (position == chatListHeaderRow) {
                        cell.setText(getString(R.string.OEAppearanceChatList));
                    } else if (position == foldersHeaderRow) {
                        cell.setText(getString(R.string.OEAppearanceFolders));
                    } else if (position == linksHeaderRow) {
                        cell.setText(getString(R.string.OEAppearanceInterface));
                    } else if (position == glassTouchHeaderRow) {
                        cell.setText(getString(R.string.OEAppearanceGlassTouchHeader));
                    }
                    break;
                }
                case TYPE_CHECK: {
                    TextCheckCell cell = (TextCheckCell) holder.itemView;
                    // Ячейки переиспользуются, поэтому «включённость» надо возвращать явно:
                    // иначе строка, побывавшая заблокированной, останется полупрозрачной.
                    cell.setEnabled(position != separateHeadersRow
                            || !AppearanceConfig.sectionsSeparatedHeadersForced(), null);
                    if (position == centerTitleRow) {
                        cell.setTextAndCheck(getString(R.string.OEAppearanceCenterTitle),
                                AppearanceConfig.INSTANCE.centerTitle(), true);
                    } else if (position == useSystemFontsRow) {
                        cell.setTextAndCheck(getString(R.string.OEAppearanceUseSystemFonts), NekoConfig.typeface.Bool(), true);
                    } else if (position == gooeyAvatarRow) {
                        cell.setTextAndCheck(getString(R.string.OEAppearanceGooeyAvatar), AppearanceConfig.gooeyAvatarAnimation.Bool(), true);
                    } else if (position == elasticDragPillsRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.OEAppearanceElasticDragPills),
                                getString(R.string.OEAppearanceElasticDragPillsInfo),
                                AppearanceConfig.elasticDragPills.Bool(), true, true);
                    } else if (position == jellyRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.OEAppearanceJellyAnimations),
                                getString(R.string.OEAppearanceJellyAnimationsSub),
                                AppearanceConfig.jellyAnimations.Bool(), true, true);
                    } else if (position == animatedNumbersRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.OEAppearanceAnimatedNumbers),
                                getString(R.string.OEAppearanceAnimatedNumbersSub),
                                AppearanceConfig.animatedNumbers.Bool(), true, true);
                    } else if (position == typingBubbleRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.OEAppearanceTypingBubbleAtBottom),
                                getString(R.string.OEAppearanceTypingBubbleAtBottomSub),
                                AppearanceConfig.typingBubbleAtBottom.Bool(), true, true);
                    } else if (position == glassTouchPressRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.OEAppearanceGlassTouchPress),
                                getString(R.string.OEAppearanceGlassTouchPressSub),
                                AppearanceConfig.glassTouchPress.Bool(), true, true);
                    } else if (position == glassTouchSelectionRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.OEAppearanceGlassTouchSelection),
                                getString(R.string.OEAppearanceGlassTouchSelectionSub),
                                AppearanceConfig.glassTouchSelection.Bool(), true, true);
                    } else if (position == glassTouchBackRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.OEAppearanceGlassTouchBack),
                                getString(R.string.OEAppearanceGlassTouchBackSub),
                                AppearanceConfig.glassTouchBack.Bool(), true, true);
                    } else if (position == glassTouchPagesRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.OEAppearanceGlassTouchPages),
                                getString(R.string.OEAppearanceGlassTouchPagesSub),
                                AppearanceConfig.glassTouchPages.Bool(), true, false);
                    } else if (position == customThemesRow) {
                        cell.setTextAndCheck(getString(R.string.OEAppearanceCustomThemes), AppearanceConfig.customThemes.Bool(), false);
                    } else if (position == detailedSettingsRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.OEAppearanceDetailedSettings),
                                getString(R.string.OEAppearanceDetailedSettingsSub),
                                AppearanceConfig.detailedSettings.Bool(), true, true);
                    } else if (position == hideVoIPLabelsRow) {
                        cell.setTextAndCheck(getString(R.string.OEAppearanceHideVoIPControlLabels),
                                AppearanceConfig.hideVoIPControlLabels.Bool(), false);
                    } else if (position == separateHeadersRow) {
                        cell.setTextAndCheck(getString(R.string.OEAppearanceSeparateHeaders), AppearanceConfig.sectionsSeparatedHeaders(), true);
                    } else if (position == segmentedDialogsRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.OEAppearanceSegmentedDialogs),
                                getString(R.string.OEAppearanceSegmentedDialogsSub),
                                AppearanceConfig.segmentedDialogs.Bool(), true, segmentedGroupHeadersRow >= 0 || segmentGapRow >= 0);
                    } else if (position == segmentedGroupHeadersRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.OEAppearanceSegmentedGroupHeaders),
                                getString(R.string.OEAppearanceSegmentedGroupHeadersSub),
                                AppearanceConfig.segmentedGroupHeaders.Bool(), true, false);
                    } else if (position == glassAdvancedRow) {
                        cell.setTextAndCheck(getString(R.string.OEAppearanceGlassAdvanced),
                                AppearanceConfig.liquidGlassAdvanced.Bool(), true);
                    } else if (position == glassMotionRow) {
                        cell.setTextAndCheck(getString(R.string.OEAppearanceGlassMotion),
                                AppearanceConfig.liquidGlassMotion.Bool(), true);
                    } else if (position == glassAdaptiveRow) {
                        cell.setTextAndCheck(getString(R.string.OEAppearanceGlassAdaptive),
                                AppearanceConfig.liquidGlassAdaptive.Bool(), true);
                    } else if (position == universalLiquidGlassRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.OEAppearanceUniversalLiquidGlass),
                                getString(R.string.OEAppearanceUniversalLiquidGlassInfo),
                                AppearanceConfig.universalLiquidGlass.Bool(), true, true);
                    } else if (position == liquidGlassPowerSaverRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.OEAppearanceLiquidGlassPowerSaver),
                                powerSaverGlassSubtitle(),
                                AppearanceConfig.liquidGlassPowerSaver.Bool(), true, true);
                    } else if (position == glassMessageMenuRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.OEAppearanceGlassMessageMenu), getString(R.string.OEAppearanceGlassMessageMenuInfo), AppearanceConfig.glassMessageMenu.Bool(), true, true);
                    } else if (position == iosMessageMenuRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.OEAppearanceIosMessageMenu),
                                getString(R.string.OEAppearanceIosMessageMenuSub),
                                AppearanceConfig.iosMessageMenu.Bool(), true, true);
                    } else if (position == forceBlurRow) {
                        cell.setTextAndCheck(getString(R.string.OEAppearanceForceBlur), LiteMode.isEnabledSetting(LiteMode.FLAG_CHAT_BLUR), true);
                    } else if (position == disableAvatarBlurRow) {
                        cell.setTextAndCheck(getString(R.string.OEAppearanceDisableAvatarBlur), NaConfig.INSTANCE.getDisableAvatarBlur().Bool(), false);
                    } else if (position == singleCornerRadiusRow) {
                        cell.setTextAndCheck(getString(R.string.OEAppearanceSingleCornerRadius), AppearanceConfig.singleCornerRadius.Bool(), false);
                    } else if (position == forceSnowRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.OEAppearanceForceSnow), getString(R.string.OEAppearanceForceSnowInfo), NekoConfig.actionBarDecoration.Int() == 1, true, true);
                    } else if (position == senderMiniAvatarsRow) {
                        cell.setTextAndCheck(getString(R.string.OEAppearanceSenderMiniAvatars), AppearanceConfig.senderMiniAvatars.Bool(), false);
                    }
                    break;
                }
                case TYPE_EXPANDABLE_SWITCH: {
                    org.telegram.ui.Cells.TextCheckCell2 cell =
                            (org.telegram.ui.Cells.TextCheckCell2) holder.itemView;
                    // Иначе выключенная группа горит красным: Switch по умолчанию
                    // идёт в «разрешительных» цветах экрана прав участника.
                    cell.useStandardSwitchColors();
                    if (position == iosGroupRow) {
                        cell.setTextAndCheck(getString(R.string.OEAppearanceIosDesign),
                                iosSelectedCount() > 0, true);
                        cell.setCollapseArrow(iosSelectedCount() + "/" + iosStyles().size(), !iosExpanded,
                                OpenExteraAppearanceActivity.this::toggleAllIosStyles);
                        break;
                    }
                    cell.setTextAndCheck(getString(R.string.OEAppearanceMaterialDesign3),
                            md3SelectedCount() > 0, true);
                    // Правая зона (76 dp за разделителем) — сам переключатель, как у exteraGram:
                    // туда уходит клик по мастер-тумблеру. Тело строки сворачивает группу.
                    cell.setCollapseArrow(md3SelectedCount() + "/" + md3Styles().size(), !md3Expanded,
                            OpenExteraAppearanceActivity.this::toggleAllMd3StylesFromCell);
                    break;
                }
                case TYPE_ROUND_CHECK: {
                    org.telegram.ui.Cells.CheckBoxCell cell =
                            (org.telegram.ui.Cells.CheckBoxCell) holder.itemView;
                    if (position == md3LoadingRow) {
                        cell.setText(getString(R.string.OEAppearanceNewLoadingStyle), "",
                                AppearanceConfig.newLoadingStyle.Bool(), true, true);
                    } else if (position == md3SliderRow) {
                        cell.setText(getString(R.string.OEAppearanceSliderStyle), "",
                                isMd3(NaConfig.INSTANCE.getSliderStyle().Int()), true, true);
                    } else if (position == md3SwitchRow) {
                        cell.setText(getString(R.string.OEAppearanceSwitchStyle), "",
                                isMd3Switch(NaConfig.INSTANCE.getSwitchStyle().Int()), true, true);
                    } else if (position == md3ChatHeaderRow) {
                        cell.setText(getString(R.string.OEAppearanceNewChatHeaderStyle), "",
                                AppearanceConfig.newChatHeaderStyle.Bool(), true, true);
                    } else if (position == md3ProfileCardRow) {
                        cell.setText(getString(R.string.OEAppearanceProfileGroupedCard), "",
                                AppearanceConfig.md3ProfileCard.Bool(), true, true);
                    } else if (position == md3ProfileAuraRow) {
                        cell.setText(getString(R.string.OEAppearanceProfileAura), "",
                                AppearanceConfig.md3ProfileAura.Bool(), true, true);
                    } else if (position == md3NavBarRow) {
                        cell.setText(getString(R.string.OEAppearanceNewNavigationBarStyle), "",
                                AppearanceConfig.newNavigationBarStyle.Bool(), true, true);
                    } else if (position == md3ListItemsRow) {
                        cell.setText(getString(R.string.OEAppearanceM3ListItems), "",
                                AppearanceConfig.m3ListItems.Bool(), true, true);
                    } else if (position == md3PlayerRow) {
                        cell.setText(getString(R.string.OEAppearanceMd3Player), "",
                                AppearanceConfig.md3Player.Bool(), true, true);
                    } else if (position == md3MiniPlayerRow) {
                        cell.setText(getString(R.string.OEAppearanceMd3MiniPlayer), "",
                                AppearanceConfig.md3MiniPlayer.Bool(), false, true);
                    } else if (position == iosLoadingRow) {
                        cell.setText(getString(R.string.OEAppearanceNewLoadingStyle), "",
                                AppearanceConfig.iosLoadingStyle.Bool(), true, true);
                    } else if (position == iosSliderRow) {
                        cell.setText(getString(R.string.OEAppearanceSliderStyle), "",
                                isIosSlider(NaConfig.INSTANCE.getSliderStyle().Int()), true, true);
                    } else if (position == iosSwitchRow) {
                        cell.setText(getString(R.string.OEAppearanceSwitchStyle), "",
                                isIosSwitch(NaConfig.INSTANCE.getSwitchStyle().Int()), true, true);
                    } else if (position == iosChatHeaderRow) {
                        cell.setText(getString(R.string.OEAppearanceNewChatHeaderStyle), "",
                                AppearanceConfig.iosChatHeader.Bool(), true, true);
                    } else if (position == iosProfileCardRow) {
                        cell.setText(getString(R.string.OEAppearanceProfileGroupedCard), "",
                                AppearanceConfig.profileGroupedCard.Bool(), true, true);
                    } else if (position == iosProfileAuraRow) {
                        cell.setText(getString(R.string.OEAppearanceProfileAura), "",
                                AppearanceConfig.profileAura.Bool(), true, true);
                    } else if (position == iosNavBarRow) {
                        cell.setText(getString(R.string.OEAppearanceIosNavigationBarStyle), "",
                                AppearanceConfig.iosNavigationBarStyle.Bool(), true, true);
                    } else if (position == iosListItemsRow) {
                        cell.setText(getString(R.string.OEAppearanceM3ListItems), "",
                                AppearanceConfig.iosListItems.Bool(), true, true);
                    } else if (position == iosPlayerRow) {
                        cell.setText(getString(R.string.OEAppearanceMd3Player), "",
                                AppearanceConfig.iosPlayer.Bool(), true, true);
                    } else if (position == iosMiniPlayerRow) {
                        cell.setText(getString(R.string.OEAppearanceMd3MiniPlayer), "",
                                AppearanceConfig.iosMiniPlayer.Bool(), false, true);
                    }
                    cell.setPad(1);
                    // По умолчанию ячейка этого типа красит текст серым; у exteraGram
                    // вложенные пункты того же цвета, что и обычные строки.
                    cell.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
                    break;
                }
                case TYPE_SETTINGS: {
                    TextSettingsCell cell = (TextSettingsCell) holder.itemView;
                    if (position == designPresetRow) {
                        cell.setTextAndValue(
                                getString(R.string.OEAppearancePreset),
                                currentPresetLabel(),
                                true);
                    } else if (position == saveUserPresetRow) {
                        cell.setText(getString(R.string.OEAppearanceSaveUserPreset), true);
                    } else if (position == importUserPresetRow) {
                        cell.setText(getString(R.string.OEAppearanceImportUserPreset), true);
                    } else if (position == dividerStyleRow) {
                        String[] v = {getString(R.string.OEAppearanceDividerHidden), getString(R.string.OEAppearanceDividerLine), getString(R.string.OEAppearanceDividerSegments)};
                        cell.setTextAndValue(getString(R.string.OEAppearanceDividerStyle), v[clamp(AppearanceConfig.dividerStyle.Int(), v.length)], segmentedDialogsRow >= 0);
                    } else if (position == segmentGapRow && segmentGapRow >= 0) {
                        String[] v = {getString(R.string.OEAppearanceSegmentGapCompact), getString(R.string.OEAppearanceSegmentGapNormal), getString(R.string.OEAppearanceSegmentGapSpacious)};
                        cell.setTextAndValue(getString(R.string.OEAppearanceSegmentGap), v[clamp(AppearanceConfig.segmentGap.Int(), v.length)], false);
                    } else if (position == liquidGlassMaterialRow) {
                        String[] v = {getString(R.string.OEAppearanceLiquidGlassClear),
                                getString(R.string.OEAppearanceLiquidGlassBalanced),
                                getString(R.string.OEAppearanceLiquidGlassExpressive)};
                        cell.setTextAndValue(getString(R.string.OEAppearanceLiquidGlassMaterial),
                                v[AppearanceConfig.liquidGlassMaterial()], true);
                    } else if (position == glassOutlineRow) {
                        String[] v = {getString(R.string.OEAppearanceGlassOutlineGlare), getString(R.string.OEAppearanceGlassOutlineSolid), getString(R.string.OEAppearanceGlassOutlineHidden)};
                        cell.setTextAndValue(getString(R.string.OEAppearanceGlassOutline), v[clamp(AppearanceConfig.glassOutlineStyle.Int(), v.length)], true);
                    } else if (position == customFontRow) {
                        String font = CustomFonts.active();
                        cell.setTextAndValue(getString(R.string.OEAppearanceCustomFont),
                                font.isEmpty() ? getString(R.string.OEAppearanceCustomFontDefault) : font, true);
                    } else if (position == iosMessageMenuOpenRow) {
                        CharSequence[] v = iosMessageMenuOpenOptions();
                        cell.setTextAndValue(getString(R.string.OEAppearanceIosMessageMenuOpen),
                                v[clamp(AppearanceConfig.iosMessageMenuOpenMode(), v.length)], true);
                    } else if (position == startupFolderRow) {
                        cell.setTextAndValue(getString(R.string.OEStartupFolder), startupFolderValue(), true);
                    } else if (position == tabTitleStyleRow) {
                        CharSequence[] v = tabTitleOptions();
                        cell.setTextAndValue(getString(R.string.OEAppearanceTabTitleStyle), v[tabTitleIndex(NekoConfig.tabsTitleType.Int())], true);
                    } else if (position == tabCounterRow) {
                        String[] v = {getString(R.string.OEAppearanceTabCounterAll),
                                getString(R.string.OEAppearanceTabCounterUnmuted),
                                getString(R.string.OEAppearanceTabCounterOff)};
                        cell.setTextAndValue(getString(R.string.OEAppearanceTabCounter), v[clamp(NaConfig.INSTANCE.getIgnoreUnreadCount().Int(), v.length)], false);
                    } else if (position == titleTextRow) {
                        CharSequence[] v = titleTextOptions();
                        int titleText = clamp(AppearanceConfig.titleText.Int(), v.length);
                        cell.setTextAndValue(getString(R.string.OEAppearanceTitleText),
                                titleText == AppearanceConfig.TITLE_TEXT_CUSTOM ? NaConfig.INSTANCE.getCustomTitle().String() : v[titleText], false);
                    }
                    break;
                }
                case TYPE_DETAIL_SETTINGS: {
                    // Иконка слева, подпись под заголовком.
                    TextDetailSettingsCell cell = (TextDetailSettingsCell) holder.itemView;
                    if (position == appNavigationRow) {
                        cell.setTextAndValueAndIcon(getString(R.string.OEAppearanceNavigation), getString(R.string.OEAppearanceNavigationSub), R.drawable.msg_newphone, true);
                    } else if (position == iconPacksRow) {
                        cell.setTextAndValueAndIcon(getString(R.string.OEAppearanceIconPacks), getString(R.string.OEAppearanceIconPacksInfo), R.drawable.msg_sticker, true);
                    } else if (position == emojiSetsRow) {
                        cell.setTextAndValueAndIcon(getString(R.string.EmojiSets), getString(NekoConfig.useSystemEmoji.Bool()
                                ? R.string.OEAppearanceUseSystemEmoji : R.string.OEAppearanceEmojiSetsInfo), R.drawable.msg_emoji_smiles, true);
                    } else if (position == pillStackRow) {
                        cell.setTextAndValueAndIcon(getString(R.string.OEAppearancePillStack), getString(R.string.OEAppearancePillStackInfo), R.drawable.outline_header_search, true);
                    } else if (position == playerStyleRow) {
                        cell.setTextAndValueAndIcon(getString(R.string.OEPlayerStyleTitle), getString(R.string.OEPlayerStyleInfo), R.drawable.msg_filled_data_music, true);
                    } else if (position == hidingRow) {
                        cell.setTextAndValueAndIcon(getString(R.string.OEAppearanceHiding), getString(R.string.OEAppearanceHidingInfo), R.drawable.msg_archive_hide, false);
                    }
                    break;
                }
                case TYPE_GLASS_SLIDER_BASE:
                case TYPE_GLASS_SLIDER_BASE + 1:
                case TYPE_GLASS_SLIDER_BASE + 2:
                case TYPE_GLASS_SLIDER_BASE + 3:
                case TYPE_GLASS_SLIDER_BASE + 4:
                case TYPE_GLASS_SLIDER_BASE + 5:
                case TYPE_GLASS_SLIDER_BASE + 6: {
                    int which = holder.getItemViewType() - TYPE_GLASS_SLIDER_BASE;
                    ((AvatarCornersSeekBar) holder.itemView).setValue(glassSliderConfig(which).Int());
                    break;
                }
                case TYPE_SECTION_SLIDER: {
                    ((AvatarCornersSeekBar) holder.itemView).setValue(AppearanceConfig.sectionRadius.Int());
                    break;
                }
                case TYPE_INFO_PRIVACY: {
                    TextInfoPrivacyCell cell = (TextInfoPrivacyCell) holder.itemView;
                    // Скруглённый «хвост» списка положен последней тени, а она у нас после блока
                    // Blur, а не после строк-переходов.
                    boolean bottom = position == blurDividerRow;
                    if (position == appearanceDividerRow) {
                        cell.setText(getString(R.string.OEAppearanceCustomThemesInfo));
                    } else if (position == blurDividerRow) {
                        cell.setText(getString(R.string.OEAppearanceBlurInfo));
                    } else if (position == glassTouchDividerRow) {
                        cell.setText(getString(R.string.OEAppearanceGlassTouchInfo));
                    } else if (position == callsDividerRow) {
                        cell.setText(getString(R.string.OEAppearanceHideVoIPControlLabelsInfo));
                    } else if (position == avatarsDividerRow) {
                        cell.setText(getString(R.string.OEAppearanceSingleCornerRadiusInfo));
                    } else if (position == chatListDividerRow) {
                        cell.setText(getString(R.string.OEAppearanceChatListInfo));
                    } else if (position == foldersDividerRow) {
                        cell.setText(getString(R.string.OEAppearanceFoldersInfo));
                    } else {
                        cell.setText(null);
                    }
                    cell.setBackground(Theme.getThemedDrawable(mContext,
                            bottom ? R.drawable.greydivider_bottom : R.drawable.greydivider,
                            Theme.key_windowBackgroundGrayShadow));
                    break;
                }
            }
        }

        /**
         * Свои типы ячеек базовый адаптер считает некликабельными.
         *
         * Для превью это верно, а группа Material Design 3 и галочки внутри неё
         * обработчики имеют: RecyclerListView не только не доводил до них клик,
         * но и звал setEnabled(false) на строке (onChildAttachedToWindow) — из-за
         * чего вся группа выглядела погашенной.
         */
        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            final int type = holder.getItemViewType();
            if (type == TYPE_EXPANDABLE_SWITCH || type == TYPE_ROUND_CHECK) {
                return true;
            }
            return super.isEnabled(holder);
        }

        @Override
        public int getItemViewType(int position) {
            if (position == avatarCornersPreviewRow) {
                return TYPE_AVATAR_CORNERS;
            } else if (position == chatListPreviewRow) {
                return TYPE_CHAT_LIST;
            } else if (position == foldersPreviewRow) {
                return TYPE_FOLDERS;
            } else if (position == sectionRadiusRow) {
                return TYPE_SECTION_SLIDER;
            }
            for (int i = 0; i < GLASS_SLIDER_COUNT; i++) {
                if (position == liquidGlassSliderRows[i]) {
                    return TYPE_GLASS_SLIDER_BASE + i;
                }
            }
            if (position == presetsHeaderRow || position == appearanceHeaderRow || position == sectionsHeaderRow
                    || position == blurHeaderRow || position == callsHeaderRow || position == chatListHeaderRow
                    || position == foldersHeaderRow || position == linksHeaderRow || position == glassTouchHeaderRow) {
                return TYPE_HEADER;
            } else if (position == presetsDividerRow || position == appearanceDividerRow || position == sectionsDividerRow
                    || position == blurDividerRow || position == callsDividerRow || position == avatarsDividerRow
                    || position == chatListDividerRow || position == foldersDividerRow
                    || position == linksDividerRow || position == glassTouchDividerRow) {
                return TYPE_INFO_PRIVACY;
            } else if (position == fabShapeRow) {
                return TYPE_FAB_SHAPE;
            } else if (position == appNavigationRow || position == iconPacksRow
                    || position == emojiSetsRow || position == pillStackRow || position == playerStyleRow || position == hidingRow) {
                return TYPE_DETAIL_SETTINGS;
            } else if (position == md3GroupRow || position == iosGroupRow) {
                return TYPE_EXPANDABLE_SWITCH;
            } else if (position == md3LoadingRow || position == md3SliderRow
                    || position == md3SwitchRow || position == md3ChatHeaderRow
                    || position == md3NavBarRow || position == md3ListItemsRow
                    || position == md3PlayerRow || position == md3MiniPlayerRow
                    || position == md3ProfileCardRow || position == md3ProfileAuraRow
                    || position == iosLoadingRow || position == iosSliderRow
                    || position == iosSwitchRow || position == iosChatHeaderRow
                    || position == iosProfileCardRow || position == iosProfileAuraRow
                    || position == iosNavBarRow || position == iosListItemsRow
                    || position == iosPlayerRow || position == iosMiniPlayerRow) {
                return TYPE_ROUND_CHECK;
            } else if (position == designPresetRow || position == saveUserPresetRow
                    || position == importUserPresetRow
                    || position == dividerStyleRow || position == glassOutlineRow
                    || (position == segmentGapRow && segmentGapRow >= 0)
                    || position == liquidGlassMaterialRow || position == tabTitleStyleRow
                    || position == startupFolderRow || position == customFontRow
                    || position == iosMessageMenuOpenRow
                    || position == tabCounterRow || position == titleTextRow) {
                return TYPE_SETTINGS;
            }
            return TYPE_CHECK;
        }
    }

    /** Значение селектора NagramX, соответствующее Material Design 3. */
    private static final int STYLE_MD3 = 2;

    private static final int SWITCH_STYLE_M3 = org.telegram.ui.Components.Switch.SWITCH_STYLE_M3;

    private static boolean isMd3(int styleValue) {
        return styleValue == STYLE_MD3;
    }

    private static boolean isMd3Switch(int styleValue) {
        return styleValue == STYLE_MD3 || styleValue == SWITCH_STYLE_M3;
    }

    /** One entry per style row of the group: the counter "N/total" follows this list, so a new row only needs adding here. */
    private java.util.List<java.util.function.BooleanSupplier> md3Styles() {
        return java.util.Arrays.asList(
                AppearanceConfig.newLoadingStyle::Bool,
                () -> isMd3(NaConfig.INSTANCE.getSliderStyle().Int()),
                () -> isMd3Switch(NaConfig.INSTANCE.getSwitchStyle().Int()),
                AppearanceConfig.newChatHeaderStyle::Bool,
                AppearanceConfig.md3ProfileCard::Bool,
                AppearanceConfig.md3ProfileAura::Bool,
                AppearanceConfig.newNavigationBarStyle::Bool,
                AppearanceConfig.m3ListItems::Bool,
                AppearanceConfig.md3Player::Bool,
                AppearanceConfig.md3MiniPlayer::Bool
        );
    }

    private int md3SelectedCount() {
        int n = 0;
        for (java.util.function.BooleanSupplier style : md3Styles()) if (style.getAsBoolean()) n++;
        return n;
    }

    private void onM3ListItemsChanged() {
        AppearanceConfig.invalidateDividerStyle();
        Theme.applyCommonTheme();
        if (listAdapter != null && separateHeadersRow >= 0) {
            listAdapter.notifyItemChanged(separateHeadersRow);
        }
        if (listView != null) {
            listView.invalidateItemDecorations();
        }
    }

    /**
     * Клик по мастер-переключателю группы: если включено хоть что-то — гасим всё,
     * иначе включаем всё. Так же ведёт себя handleMD3StylesSwitchClick exteraGram.
     */
    private void toggleAllMd3StylesFromCell() {
        toggleAllMd3Styles();
    }

    private static void leaveFloatingBottomNavigation() {
        if (MainTabsLayout.isBottomNavigationFloating()) {
            MainTabsLayout.setBottomNavigationMode(MainTabsLayout.BOTTOM_NAVIGATION_MODE_SHOW);
        }
    }

    private static final int SLIDER_STYLE_IOS = org.telegram.ui.Components.SeekBarView.SLIDER_STYLE_IOS;
    private static final int SWITCH_STYLE_IOS = org.telegram.ui.Components.Switch.SWITCH_STYLE_IOS;

    private static boolean isIosSlider(int styleValue) {
        return styleValue == SLIDER_STYLE_IOS;
    }

    private static boolean isIosSwitch(int styleValue) {
        return styleValue == SWITCH_STYLE_IOS;
    }

    private java.util.List<java.util.function.BooleanSupplier> iosStyles() {
        return java.util.Arrays.asList(
                AppearanceConfig.iosLoadingStyle::Bool,
                () -> isIosSlider(NaConfig.INSTANCE.getSliderStyle().Int()),
                () -> isIosSwitch(NaConfig.INSTANCE.getSwitchStyle().Int()),
                AppearanceConfig.iosChatHeader::Bool,
                AppearanceConfig.profileGroupedCard::Bool,
                AppearanceConfig.profileAura::Bool,
                AppearanceConfig.iosNavigationBarStyle::Bool,
                AppearanceConfig.iosListItems::Bool,
                AppearanceConfig.iosPlayer::Bool,
                AppearanceConfig.iosMiniPlayer::Bool
        );
    }

    private int iosSelectedCount() {
        int n = 0;
        for (java.util.function.BooleanSupplier style : iosStyles()) if (style.getAsBoolean()) n++;
        return n;
    }

    private void toggleAllIosStyles() {
        boolean enable = iosSelectedCount() == 0;
        AppearanceConfig.iosLoadingStyle.setConfigBool(enable);
        AppearanceConfig.iosChatHeader.setConfigBool(enable);
        AppearanceConfig.profileGroupedCard.setConfigBool(enable);
        AppearanceConfig.profileAura.setConfigBool(enable);
        AppearanceConfig.iosNavigationBarStyle.setConfigBool(enable);
        AppearanceConfig.iosListItems.setConfigBool(enable);
        AppearanceConfig.iosPlayer.setConfigBool(enable);
        AppearanceConfig.iosMiniPlayer.setConfigBool(enable);
        if (enable) {
            AppearanceConfig.newLoadingStyle.setConfigBool(false);
            AppearanceConfig.newChatHeaderStyle.setConfigBool(false);
            AppearanceConfig.md3ProfileCard.setConfigBool(false);
            AppearanceConfig.md3ProfileAura.setConfigBool(false);
            AppearanceConfig.newNavigationBarStyle.setConfigBool(false);
            AppearanceConfig.m3ListItems.setConfigBool(false);
            AppearanceConfig.md3Player.setConfigBool(false);
            AppearanceConfig.md3MiniPlayer.setConfigBool(false);
            NaConfig.INSTANCE.getSliderStyle().setConfigInt(SLIDER_STYLE_IOS);
            NaConfig.INSTANCE.getSwitchStyle().setConfigInt(SWITCH_STYLE_IOS);
        } else {
            if (isIosSlider(NaConfig.INSTANCE.getSliderStyle().Int())) {
                NaConfig.INSTANCE.getSliderStyle().setConfigInt(0);
            }
            if (isIosSwitch(NaConfig.INSTANCE.getSwitchStyle().Int())) {
                NaConfig.INSTANCE.getSwitchStyle().setConfigInt(0);
            }
        }
        onM3ListItemsChanged();
        if (avatarCornersPreviewCell != null) {
            avatarCornersPreviewCell.invalidate();
        }
        rebuildAll();
        rebuildRowsAndNotify();
    }

    private void toggleAllMd3Styles() {
        boolean enable = md3SelectedCount() == 0;
        AppearanceConfig.newLoadingStyle.setConfigBool(enable);
        AppearanceConfig.newChatHeaderStyle.setConfigBool(enable);
        AppearanceConfig.md3ProfileCard.setConfigBool(enable);
        AppearanceConfig.md3ProfileAura.setConfigBool(enable);
        AppearanceConfig.newNavigationBarStyle.setConfigBool(enable);
        AppearanceConfig.m3ListItems.setConfigBool(enable);
        AppearanceConfig.md3Player.setConfigBool(enable);
        AppearanceConfig.md3MiniPlayer.setConfigBool(enable);
        if (enable) {
            AppearanceConfig.iosLoadingStyle.setConfigBool(false);
            AppearanceConfig.iosChatHeader.setConfigBool(false);
            AppearanceConfig.profileGroupedCard.setConfigBool(false);
            AppearanceConfig.profileAura.setConfigBool(false);
            AppearanceConfig.iosNavigationBarStyle.setConfigBool(false);
            AppearanceConfig.iosListItems.setConfigBool(false);
            AppearanceConfig.iosPlayer.setConfigBool(false);
            AppearanceConfig.iosMiniPlayer.setConfigBool(false);
            leaveFloatingBottomNavigation();
        }
        onM3ListItemsChanged();
        NaConfig.INSTANCE.getSliderStyle().setConfigInt(enable ? STYLE_MD3 : 0);
        NaConfig.INSTANCE.getSwitchStyle().setConfigInt(enable ? SWITCH_STYLE_M3 : 0);
        if (avatarCornersPreviewCell != null) {
            avatarCornersPreviewCell.invalidate();
        }
        // Перезапуск не нужен: все восемь стилей читаются при отрисовке или при создании вьюх.
        rebuildAll();
        rebuildRowsAndNotify();
    }

    private static int clamp(int value, int size) {
        if (value < 0) return 0;
        if (value >= size) return size - 1;
        return value;
    }

    @Override
    public void onResume() {
        super.onResume();
        AndroidUtilities.runOnUIThread(this::invalidatePreviews);
        if (foldersPreviewCell != null) {
            foldersPreviewCell.updateAllChatsTabName(false);
        }
        if (listAdapter != null && emojiSetsRow >= 0) {
            listAdapter.notifyItemChanged(emojiSetsRow);
        }
        notifyRow(liquidGlassPowerSaverRow);
        notifyPresetRows();
        if (!powerSaverListenerRegistered) {
            LiteMode.addOnPowerSaverAppliedListener(powerSaverListener);
            powerSaverListenerRegistered = true;
        }
    }

    @Override
    public void onFragmentDestroy() {
        if (powerSaverListenerRegistered) {
            LiteMode.removeOnPowerSaverAppliedListener(powerSaverListener);
            powerSaverListenerRegistered = false;
        }
        // Отложенная пересборка после слайдера радиуса переживёт закрытие экрана, если её не снять.
        AndroidUtilities.cancelRunOnUIThread(sectionRadiusRebuild);
        super.onFragmentDestroy();
    }
}
