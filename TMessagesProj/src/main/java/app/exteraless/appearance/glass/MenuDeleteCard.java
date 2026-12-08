package app.exteraless.appearance.glass;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Components.ChatScrimPopupContainerLayout;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ScaleStateListAnimator;

import java.util.ArrayList;

/**
 * The message menu's own delete question: the same window shrinks to its bottom edge, the items and whatever surrounds
 * the menu dissolve, and the dialog's warning and checks with «Cancel» and the red action come out of a light blur.
 * «Cancel» unfolds the menu again; a tap beside the card closes everything.
 */
public final class MenuDeleteCard {

    private static final long MOVE_MS = 340;
    private static final float BLUR_DP = 6;

    private final ActionBarPopupWindow.ActionBarPopupWindowLayout popup;
    private final FrameLayout card;
    private final LinearLayout panel;
    @Nullable private TextView titleView;
    @Nullable private TextView warningView;
    private LinearLayout buttons;
    private final ArrayList<View> around = new ArrayList<>();
    private final boolean dragSelect;
    private int cut;
    @Nullable private View spacer;
    private boolean moving;
    private boolean answered;

    /** False when the menu cannot hold the question; nothing has changed then and the caller shows the dialog. */
    public static boolean show(ChatScrimPopupContainerLayout menu, @Nullable CharSequence title, @Nullable CharSequence warning, @Nullable View checks,
                               CharSequence action, Theme.ResourcesProvider resourcesProvider, Runnable onOutside,
                               Runnable onDelete) {
        final ActionBarPopupWindow.ActionBarPopupWindowLayout popup = menu.getPopupWindowLayout();
        if (popup == null) {
            return false;
        }
        if (popup.hasBottomCard()) {
            return true; // two fingers pressed two ways to delete: the question is already there
        }
        final MenuDeleteCard question = new MenuDeleteCard(menu.getContext(), popup, title, warning, checks, action, resourcesProvider,
                onOutside, onDelete);
        question.cut = popup.addBottomCard(question.card);
        if (question.cut < 0 && question.compact()) {
            // a short menu (someone else's message has fewer items): the title alone says what the question asked
            question.cut = popup.addBottomCard(question.card);
        }
        if (question.cut < 0) {
            question.cut = question.growFor();
        }
        if (question.cut < 0) {
            FileLog.d("MenuDeleteCard: the menu is too short for the question and has no room to grow, showing the dialog");
            question.panel.removeAllViews(); // the dialog takes the checks
            return false;
        }
        for (int i = 0; i < menu.getChildCount(); i++) {
            final View child = menu.getChildAt(i);
            if (child != popup && child.getVisibility() == View.VISIBLE) {
                question.around.add(child);
            }
        }
        if (checks != null) {
            fitChecks(checks);
        }
        popup.resetDragHover();
        popup.setDragSelectEnabled(false);
        question.move(true);
        return true;
    }

    private MenuDeleteCard(Context context, ActionBarPopupWindow.ActionBarPopupWindowLayout popup, @Nullable CharSequence title, @Nullable CharSequence warning,
                           @Nullable View checks, CharSequence action, Theme.ResourcesProvider resourcesProvider,
                           Runnable onOutside, Runnable onDelete) {
        this.popup = popup;
        this.dragSelect = popup.isDragSelectEnabled();

        card = new FrameLayout(context);
        card.setOnClickListener(v -> {
            if (!moving) {
                onOutside.run();
            }
        });
        panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setClickable(true);
        card.addView(panel, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));

        // the dialog's title and question, as the dialog asks them
        if (title != null) {
            titleView = warning(context, title, resourcesProvider);
            titleView.setTypeface(AndroidUtilities.bold());
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            titleView.setPadding(dp(18), dp(14), dp(18), 0);
            panel.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
        if (warning != null) {
            warningView = warning(context, warning, resourcesProvider);
            panel.addView(warningView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
        if (checks != null && anyShown(checks)) {
            panel.addView(checks, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        buttons = new LinearLayout(context);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(dp(12), dp(8), dp(12), dp(12));
        buttons.setClipToPadding(false);
        buttons.setClipChildren(false);
        final TextView cancel = button(context, LocaleController.getString(R.string.Cancel),
                Theme.getColor(Theme.key_actionBarDefaultSubmenuItem, resourcesProvider), false);
        cancel.setOnClickListener(v -> {
            if (!moving && !answered) {
                move(false);
            }
        });
        final TextView delete = button(context, action, Theme.getColor(Theme.key_text_RedRegular, resourcesProvider), true);
        delete.setOnClickListener(v -> {
            if (!moving && !answered) {
                answered = true;
                onDelete.run();
            }
        });
        final LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        cancelLp.setMarginEnd(dp(4));
        final LinearLayout.LayoutParams deleteLp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        deleteLp.setMarginStart(dp(4));
        buttons.addView(cancel, cancelLp);
        buttons.addView(delete, deleteLp);
        panel.addView(buttons, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    /** Drops the question under the title and tightens the buttons; false when there is nothing left to drop. */
    private boolean compact() {
        if (titleView == null || warningView == null) {
            return false;
        }
        panel.removeView(warningView);
        warningView = null;
        titleView.setPadding(dp(18), dp(12), dp(18), dp(6));
        buttons.setPadding(dp(12), dp(4), dp(12), dp(10));
        return true;
    }

    /** The dialog hides every check for messages already deleted by their author. */
    private static boolean anyShown(View checks) {
        if (!(checks instanceof ViewGroup)) {
            return true;
        }
        final ViewGroup group = (ViewGroup) checks;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (group.getChildAt(i).getVisibility() == View.VISIBLE) {
                return true;
            }
        }
        return false;
    }

    /** The menu is narrower than the dialog the checks were made for: their labels get a second line. */
    private static void fitChecks(View checks) {
        if (!(checks instanceof ViewGroup)) {
            return;
        }
        final ViewGroup group = (ViewGroup) checks;
        for (int i = 0; i < group.getChildCount(); i++) {
            final View child = group.getChildAt(i);
            if (child instanceof CheckBoxCell && ((CheckBoxCell) child).getTextView() != null) {
                final TextView label = ((CheckBoxCell) child).getTextView();
                label.setSingleLine(false);
                label.setMaxLines(2);
                label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
                child.setBackground(null);
                ScaleStateListAnimator.apply(child);
            }
        }
    }

    private static TextView warning(Context context, CharSequence text, Theme.ResourcesProvider resourcesProvider) {
        final TextView view = new TextView(context);
        view.setText(text);
        view.setTextColor(Theme.getColor(Theme.key_actionBarDefaultSubmenuItem, resourcesProvider));
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        view.setPadding(dp(18), dp(6), dp(18), dp(10));
        return view;
    }

    private static TextView button(Context context, CharSequence text, int color, boolean destructive) {
        final TextView view = new TextView(context);
        view.setText(text);
        view.setTextColor(color);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        if (destructive) {
            view.setTypeface(AndroidUtilities.bold());
        }
        view.setGravity(Gravity.CENTER);
        view.setSingleLine(true);
        view.setPadding(dp(10), 0, dp(10), 0);
        view.setBackground(Theme.createSimpleSelectorRoundRectDrawable(
                dp(21),
                Theme.multAlpha(color, destructive ? 0.18f : 0.11f),
                Theme.multAlpha(color, destructive ? 0.30f : 0.20f)
        ));
        ScaleStateListAnimator.apply(view);
        return view;
    }

    /**
     * A menu with two items is shorter than even the compact question: it grows down by the difference, when the screen
     * has room below it, and the card covers the new space. The window wraps its content and follows on the next frame.
     */
    private int growFor() {
        final int need = card.getMeasuredHeight() - popup.bottomCardRoom();
        if (card.getMeasuredHeight() <= 0 || need <= 0) {
            return -1;
        }
        final int[] at = new int[2];
        popup.getLocationOnScreen(at);
        if (at[1] + popup.getMeasuredHeight() + need > AndroidUtilities.displaySize.y) {
            return -1;
        }
        spacer = new View(popup.getContext());
        popup.addView(spacer, new LinearLayout.LayoutParams(LayoutHelper.MATCH_PARENT, need));
        popup.measure(View.MeasureSpec.makeMeasureSpec(popup.getMeasuredWidth(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        final int cut = popup.addBottomCard(card);
        if (cut < 0) {
            removeSpacer(); // a scrolling menu does not grow
        }
        return cut;
    }

    private void removeSpacer() {
        if (spacer != null && spacer.getParent() instanceof ViewGroup) {
            ((ViewGroup) spacer.getParent()).removeView(spacer);
        }
        spacer = null;
    }

    private void move(boolean toQuestion) {
        moving = true;
        final ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(MOVE_MS);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> frame(toQuestion, (float) a.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator a) {
                moving = false;
                if (!toQuestion) {
                    popup.removeView(card);
                    removeSpacer(); // «Cancel»: the menu is back to its own height
                    popup.setDragSelectEnabled(dragSelect);
                }
            }
        });
        frame(toQuestion, 0f);
        animator.start();
    }

    /** What leaves is gone by 40% of the time, what arrives starts at 15% and is whole at 70%. */
    private void frame(boolean toQuestion, float time) {
        final float shape = CubicBezierInterpolator.EASE_OUT_QUINT.getInterpolation(time);
        final float leaving = 1f - Math.min(1f, time / 0.4f);
        final float arriving = Math.max(0f, Math.min(1f, (time - 0.15f) / 0.55f));
        final float menuAlpha = toQuestion ? leaving : arriving;
        final float cardAlpha = toQuestion ? arriving : leaving;
        popup.setTopCut(cut * (toQuestion ? shape : 1f - shape), menuAlpha);
        for (int i = 0; i < around.size(); i++) {
            final View view = around.get(i);
            view.setAlpha(menuAlpha);
            view.setVisibility(menuAlpha > 0 ? View.VISIBLE : View.INVISIBLE);
        }
        panel.setAlpha(cardAlpha);
        if (Build.VERSION.SDK_INT >= 31) {
            final float blur = dp(BLUR_DP) * (1f - cardAlpha) * (1f - cardAlpha);
            panel.setRenderEffect(blur > 0.5f ? RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP) : null);
        }
    }
}
