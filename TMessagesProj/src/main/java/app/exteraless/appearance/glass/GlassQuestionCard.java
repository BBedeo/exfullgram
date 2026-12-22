package app.exteraless.appearance.glass;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.DialogInterface;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Cells.RadioColorCell;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.LayoutHelper;

import app.exteraless.appearance.LiquidGlassTuning;

/**
 * With Liquid Glass, a plain confirmation or choice list is shown as a card that grows out of the button or row
 * that was tapped, the way the header menus open, instead of a dialog in the middle of the screen. Inputs, pictures,
 * and progress stay dialogs, and so does a prompt with no tapped anchor still on screen.
 */
public final class GlassQuestionCard {

    private static final int WIDTH_DP = 280;
    // a menu item's tap lands in the menu's window; the button that opened the menu may be this old
    private static final long BUTTON_AGE_MS = 15_000;

    private GlassQuestionCard() {
    }

    /** False: nothing happened, show the dialog. True: the card asks it; the dialog's listeners answer as usual. */
    public static boolean show(BaseFragment fragment, AlertDialog dialog) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return false;
        }
        final View page = fragment.getFragmentView();
        final View root = page == null ? null : page.getRootView();
        return showInternal(fragment, fragment.getParentActivity(), root, dialog);
    }

    /** Intercepts direct {@link AlertDialog#show()} calls (e.g. {@code builder.show()} without a fragment). */
    public static boolean show(AlertDialog dialog) {
        final Activity activity = dialog == null ? null : DialogMorph.findActivity(dialog.getContext());
        if (activity == null) {
            return false;
        }
        final View root = activity.getWindow() != null ? activity.getWindow().getDecorView() : null;
        return showInternal(null, activity, root, dialog);
    }

    private static boolean showInternal(@Nullable BaseFragment fragment, Activity activity, @Nullable View root, AlertDialog dialog) {
        if (!LiquidGlassTuning.motionEnabled() || activity == null || root == null) {
            return false;
        }
        final boolean plain = dialog.isPlainQuestion();
        final boolean selector = !plain && dialog.isItemSelector();
        final boolean choice = !plain && !selector && dialog.isChoiceCustomQuestion();
        if (!plain && !selector && !choice) {
            return false;
        }
        final View rawView = dialog.getQuestionView();
        final View checks = selector ? null : extractRenderableView(rawView);
        if (!selector && rawView != null && checks == null) {
            return false;
        }
        final View button = DialogMorphOrigin.recentButton(BUTTON_AGE_MS, root);
        if (button == null || !(root instanceof ViewGroup)) {
            return false;
        }
        dialog.askedAsCard = true;
        // built on the next pass: callers recolour the dialog's buttons or items right after showDialog/show()
        final boolean[] closed = new boolean[1];
        dialog.glassCardDismiss = () -> closed[0] = true;
        AndroidUtilities.runOnUIThread(() -> {
            if (!closed[0]) {
                build(fragment, activity, (ViewGroup) root, dialog, button, checks, selector);
            }
        });
        return true;
    }

    private static void build(@Nullable BaseFragment fragment, Activity activity, ViewGroup root,
                              AlertDialog dialog, View button, @Nullable View checks, boolean selector) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            dialog.glassCardDismiss = null;
            dialog.cancel();
            return;
        }
        if (!button.isAttachedToWindow()) {
            // the button left the screen meanwhile: the question must still be asked
            dialog.glassCardDismiss = null;
            dialog.askedAsCard = false;
            dialog.show();
            return;
        }
        final ItemOptions options = (fragment != null
                ? ItemOptions.makeOptions(fragment, button)
                : ItemOptions.makeOptions(root, dialog.getResourcesProvider(), button))
                .growFrom(button)
                .setMinWidth(WIDTH_DP)
                .setMaxHeight((int) (AndroidUtilities.displaySize.y * 0.65f));
        final CharSequence title = dialog.getQuestionTitle();
        if (!TextUtils.isEmpty(title)) {
            options.addText(title, 16, AndroidUtilities.bold(), dp(WIDTH_DP));
        }
        final CharSequence message = dialog.getQuestionMessage();
        if (!TextUtils.isEmpty(message)) {
            options.addText(message, 14, dp(WIDTH_DP));
        }
        if (checks != null) {
            AndroidUtilities.removeFromParent(checks);
            options.addView(checks, LayoutHelper.createLinear(WIDTH_DP, LayoutHelper.WRAP_CONTENT));
        }
        final boolean[] answered = new boolean[1];
        if (selector) {
            if (!TextUtils.isEmpty(title) || !TextUtils.isEmpty(message)) {
                options.addGap();
            }
            final CharSequence[] items = dialog.getItems();
            final int[] icons = dialog.getItemIcons();
            if (items != null) {
                for (int i = 0; i < items.length; i++) {
                    if (items[i] == null) {
                        continue;
                    }
                    final int idx = i;
                    final int icon = icons != null && i < icons.length ? icons[i] : 0;
                    options.add(icon, items[i], () -> {
                        answered[0] = true;
                        dialog.clickItem(idx);
                    });
                    final int itemColor = dialog.getItemTextColor(i);
                    final int itemIconColor = dialog.getItemIconColor(i);
                    if (itemColor != 0 || itemIconColor != 0) {
                        final ActionBarMenuSubItem sub = options.getLastSubItem();
                        if (sub != null) {
                            final int tc = itemColor != 0 ? itemColor : itemIconColor;
                            final int ic = itemIconColor != 0 ? itemIconColor : itemColor;
                            sub.setColors(tc, ic);
                        }
                    }
                }
            }
            if (!TextUtils.isEmpty(dialog.getButtonText(DialogInterface.BUTTON_NEUTRAL))
                    || dialog.hasButtonListener(DialogInterface.BUTTON_NEGATIVE)) {
                options.addGap();
                addButton(options, dialog, DialogInterface.BUTTON_NEUTRAL, answered);
                if (dialog.hasButtonListener(DialogInterface.BUTTON_NEGATIVE)) {
                    addButton(options, dialog, DialogInterface.BUTTON_NEGATIVE, answered);
                }
            }
        } else if (!dialog.isChoiceCustomQuestion()) {
            options.addGap();
            addButton(options, dialog, DialogInterface.BUTTON_NEUTRAL, answered);
            if (dialog.hasButtonListener(DialogInterface.BUTTON_NEGATIVE)) {
                addButton(options, dialog, DialogInterface.BUTTON_NEGATIVE, answered); // a second action, not a plain «Cancel»
            }
            addButton(options, dialog, DialogInterface.BUTTON_POSITIVE, answered);
        } else if (dialog.hasButtonListener(DialogInterface.BUTTON_NEGATIVE)) {
            options.addGap();
            addButton(options, dialog, DialogInterface.BUTTON_NEGATIVE, answered);
        }
        options.setOnDismiss(() -> {
            dialog.glassCardDismiss = null;
            if (!answered[0]) {
                dialog.cancel(); // a tap beside the card is the dialog's «Cancel»
            }
        });
        dialog.glassCardDismiss = () -> {
            answered[0] = true; // closed from code: not the user's «Cancel»
            options.dismiss();
        };
        options.show();
        if (!options.isShown()) {
            dialog.glassCardDismiss = null;
            dialog.cancel();
        }
    }

    private static @Nullable View extractRenderableView(@Nullable View raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof ScrollView) {
            final ScrollView sv = (ScrollView) raw;
            if (sv.getChildCount() != 1) {
                return null;
            }
            final View inner = sv.getChildAt(0);
            return onlyTextAndChecks(inner) ? inner : null;
        }
        if (raw.getParent() != null) {
            return null;
        }
        return onlyTextAndChecks(raw) ? raw : null;
    }

    private static void addButton(ItemOptions options, AlertDialog dialog, int which, boolean[] answered) {
        final CharSequence text = dialog.getButtonText(which);
        if (TextUtils.isEmpty(text)) {
            return;
        }
        final boolean red = which != DialogInterface.BUTTON_NEGATIVE && (isDestructive(text) || paintedRed(dialog.getButton(which)));
        options.add(0, text, red, () -> {
            answered[0] = true;
            dialog.clickButton(which);
        });
    }

    /** The caller recoloured the button's stand-in red right after showDialog. */
    private static boolean paintedRed(View stub) {
        if (!(stub instanceof TextView)) {
            return false;
        }
        final int color = ((TextView) stub).getCurrentTextColor();
        return color == Theme.getColor(Theme.key_text_RedBold) || color == Theme.getColor(Theme.key_text_RedRegular)
                || color == Theme.getColor(Theme.key_dialogTextRed);
    }

    /** Red by name too: some callers never recolour, the dialog's style does. */
    private static boolean isDestructive(CharSequence text) {
        final String s = text.toString();
        final int[] red = {R.string.Delete, R.string.DeleteChat, R.string.DeleteChatUser, R.string.DeleteAll,
                R.string.DeleteForAll, R.string.DeleteMega, R.string.DeleteContact, R.string.DeleteAllFrom, R.string.Remove,
                R.string.Block, R.string.BlockContact, R.string.BlockUser, R.string.LeaveMegaMenu, R.string.LeaveChannelMenu,
                R.string.LeaveChannel, R.string.ClearHistory, R.string.ClearHistoryCache, R.string.ClearButton,
                R.string.ReportChat};
        for (int id : red) {
            if (s.equalsIgnoreCase(LocaleController.getString(id))) {
                return true;
            }
        }
        return false;
    }

    /** A dialog view the card can carry: texts, checks, radio cells, avatars and containers, nothing to type in. */
    private static boolean onlyTextAndChecks(View view) {
        if (view instanceof EditText) {
            return false;
        }
        if (view instanceof CheckBoxCell || view instanceof RadioColorCell || view instanceof TextView
                || view instanceof ImageView || view instanceof BackupImageView || view.getClass() == View.class) {
            return true;
        }
        // the clear/delete chat questions lay out their avatar and checks in their own Frame/LinearLayout subclasses
        if ((view instanceof android.widget.FrameLayout || view instanceof android.widget.LinearLayout)
                && !(view instanceof android.widget.ScrollView) && !(view instanceof androidx.core.widget.NestedScrollView)) {
            final ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (!onlyTextAndChecks(group.getChildAt(i))) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }
}
