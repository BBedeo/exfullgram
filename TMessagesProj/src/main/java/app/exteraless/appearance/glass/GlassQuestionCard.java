package app.exteraless.appearance.glass;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.DialogInterface;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.LayoutHelper;

import app.exteraless.appearance.LiquidGlassTuning;

/**
 * With Liquid Glass, a plain confirmation is asked as a card that grows out of the button that was tapped, the way
 * the header menus open, instead of a dialog in the middle of the screen. Anything more than a question (lists,
 * inputs, pictures, progress) stays a dialog, and so does a question with no tapped button still on screen.
 */
public final class GlassQuestionCard {

    private static final int WIDTH_DP = 280;
    // a menu item's tap lands in the menu's window; the button that opened the menu may be this old
    private static final long BUTTON_AGE_MS = 15_000;

    private GlassQuestionCard() {
    }

    /** False: nothing happened, show the dialog. True: the card asks it; the dialog's listeners answer as usual. */
    public static boolean show(BaseFragment fragment, AlertDialog dialog) {
        if (!LiquidGlassTuning.motionEnabled() || fragment.getParentActivity() == null || !dialog.isPlainQuestion()) {
            return false;
        }
        final View checks = dialog.getQuestionView();
        if (checks != null && (checks.getParent() != null || !onlyTextAndChecks(checks))) {
            return false;
        }
        final View page = fragment.getFragmentView();
        final View button = page == null ? null : DialogMorphOrigin.recentButton(BUTTON_AGE_MS, page.getRootView());
        if (button == null) {
            return false;
        }
        dialog.askedAsCard = true;
        // built on the next pass: callers recolour the dialog's buttons right after showDialog, and the card wants that red
        final boolean[] closed = new boolean[1];
        dialog.glassCardDismiss = () -> closed[0] = true;
        AndroidUtilities.runOnUIThread(() -> {
            if (!closed[0]) {
                build(fragment, dialog, button, checks);
            }
        });
        return true;
    }

    private static void build(BaseFragment fragment, AlertDialog dialog, View button, View checks) {
        if (fragment.getParentActivity() == null || !button.isAttachedToWindow()) {
            dialog.glassCardDismiss = null;
            dialog.cancel();
            return;
        }
        final ItemOptions options = ItemOptions.makeOptions(fragment, button).growFrom(button).setMinWidth(WIDTH_DP);
        final CharSequence title = dialog.getQuestionTitle();
        if (!TextUtils.isEmpty(title)) {
            options.addText(title, 16, AndroidUtilities.bold(), dp(WIDTH_DP));
        }
        final CharSequence message = dialog.getQuestionMessage();
        if (!TextUtils.isEmpty(message)) {
            options.addText(message, 14, dp(WIDTH_DP));
        }
        if (checks != null) {
            options.addView(checks, LayoutHelper.createLinear(WIDTH_DP, LayoutHelper.WRAP_CONTENT));
        }
        options.addGap();
        final boolean[] answered = new boolean[1];
        addButton(options, dialog, DialogInterface.BUTTON_NEUTRAL, answered);
        if (dialog.hasButtonListener(DialogInterface.BUTTON_NEGATIVE)) {
            addButton(options, dialog, DialogInterface.BUTTON_NEGATIVE, answered); // a second action, not a plain «Cancel»
        }
        addButton(options, dialog, DialogInterface.BUTTON_POSITIVE, answered);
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

    /** A dialog view the card can carry: texts, checks, avatars and the layouts around them, nothing to type in. */
    private static boolean onlyTextAndChecks(View view) {
        if (view instanceof EditText) {
            return false;
        }
        if (view instanceof CheckBoxCell || view instanceof TextView || view instanceof ImageView
                || view instanceof BackupImageView || view.getClass() == View.class) {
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
