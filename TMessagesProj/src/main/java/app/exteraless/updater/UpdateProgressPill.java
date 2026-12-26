package app.exteraless.updater;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowInsets;
import android.widget.AbsListView;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import app.exteraless.appearance.SheetSurfaceMode;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

/**
 * A minimal plate that shows the progress of an update downloaded in the background. It uses the
 * dialog colors of the active theme, stays strictly below the system status bar / display cutout
 * inside safe screen bounds, avoids tappable views automatically, and can be dragged freely by the
 * user. A tap on the chip expands it (with the cross that cancels the download) for a few seconds.
 */
final class UpdateProgressPill extends FrameLayout {

    private static final long COLLAPSE_DELAY_MS = 3000;
    private static final long RELOCATE_INTERVAL_MS = 1000;

    private final ViewGroup content;
    private final TextView label;
    private final TextView cancel;
    private final int touchSlop;
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Rect probe = new Rect();
    private final Rect viewRect = new Rect();
    private final Rect safeBounds = new Rect();
    private final int[] location = new int[2];
    private final String version;
    private final Runnable collapseRunnable = () -> setCollapsed(true);
    private final Runnable relocateRunnable = new Runnable() {
        @Override
        public void run() {
            if (removed || !isAttachedToWindow()) {
                return;
            }
            relocate(true);
            postDelayed(this, RELOCATE_INTERVAL_MS);
        }
    };
    private float progress;
    private boolean collapsed;
    private boolean removed;
    private boolean userPositioned;
    private boolean dragging;
    private float downRawX;
    private float downRawY;
    private float dragStartX;
    private float dragStartY;
    private int laidOutWidth;
    private int laidOutHeight;

    private UpdateProgressPill(Context context, ViewGroup content, String version, Runnable onCancel) {
        super(context);
        this.content = content;
        this.version = version;
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setWillNotDraw(false);
        setElevation(dp(6));
        // Same surface rules as the update sheet: classic dialog color, an opaque Material 3 card with an
        // outline, or a translucent liquid glass plate with a hairline rim.
        final int mode = SheetSurfaceMode.of(null);
        final int dialogColor = Theme.getColor(Theme.key_dialogBackground);
        final GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(20));
        if (mode == SheetSurfaceMode.GLASS) {
            background.setColor(Theme.multAlpha(dialogColor, 0.82f));
        } else if (mode == SheetSurfaceMode.M3) {
            background.setColor(SheetSurfaceMode.cardFill(null, dialogColor));
        } else {
            background.setColor(dialogColor);
        }
        final int strokePx = SheetSurfaceMode.cardStrokePx(null);
        if (strokePx > 0) {
            background.setStroke(strokePx, SheetSurfaceMode.cardStroke(null));
        }
        setBackground(background);
        barPaint.setColor(SheetSurfaceMode.accent(null));
        trackPaint.setColor(mode == SheetSurfaceMode.CLASSIC
                ? Theme.multAlpha(Theme.getColor(Theme.key_dialogTextGray2), 0.25f)
                : SheetSurfaceMode.progressTrack(null));

        label = new TextView(context);
        label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        label.setTypeface(AndroidUtilities.bold());
        label.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        label.setSingleLine(true);
        addView(label, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                Gravity.CENTER_VERTICAL | Gravity.LEFT, 16, 0, 44, 0));

        cancel = new TextView(context);
        cancel.setText("✕");
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        cancel.setTextColor(Theme.getColor(Theme.key_dialogTextGray2));
        cancel.setGravity(Gravity.CENTER);
        cancel.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), Theme.RIPPLE_MASK_CIRCLE_20DP));
        cancel.setOnClickListener(v -> onCancel.run());
        addView(cancel, LayoutHelper.createFrame(36, 36, Gravity.CENTER_VERTICAL | Gravity.RIGHT, 0, 0, 4, 0));
        update();
    }

    static UpdateProgressPill show(Activity activity, String version, Runnable onCancel) {
        ViewGroup content = activity.findViewById(android.R.id.content);
        if (content == null) {
            return null;
        }
        UpdateProgressPill pill = new UpdateProgressPill(activity, content, version, onCancel);
        content.addView(pill, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 40, Gravity.TOP | Gravity.LEFT));
        pill.setAlpha(0f);
        pill.animate().alpha(1f).setDuration(220).start();
        pill.postDelayed(pill.relocateRunnable, RELOCATE_INTERVAL_MS);
        pill.scheduleCollapse();
        return pill;
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        final int w = right - left;
        final int h = bottom - top;
        if (w > 0 && h > 0 && (w != laidOutWidth || h != laidOutHeight)) {
            final boolean firstLayout = laidOutWidth == 0 || laidOutHeight == 0;
            laidOutWidth = w;
            laidOutHeight = h;
            relocate(!firstLayout);
        }
    }

    private void scheduleCollapse() {
        removeCallbacks(collapseRunnable);
        postDelayed(collapseRunnable, COLLAPSE_DELAY_MS);
    }

    private void setCollapsed(boolean value) {
        if (collapsed == value) {
            return;
        }
        collapsed = value;
        cancel.setVisibility(value ? View.GONE : View.VISIBLE);
        final FrameLayout.LayoutParams labelParams = (FrameLayout.LayoutParams) label.getLayoutParams();
        labelParams.leftMargin = dp(value ? 12 : 16);
        labelParams.rightMargin = dp(value ? 12 : 44);
        label.setLayoutParams(labelParams);
        label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, value ? 12 : 13);
        final ViewGroup.LayoutParams params = getLayoutParams();
        params.height = dp(value ? 26 : 40);
        setLayoutParams(params);
        update();
        invalidate();
        if (!value) {
            scheduleCollapse();
        }
    }

    void setProgress(long done, long total) {
        if (total > 0) {
            progress = Math.max(0f, Math.min(1f, done / (float) total));
            update();
            invalidate();
        }
    }

    private void update() {
        final int percent = Math.round(progress * 100);
        label.setText(collapsed ? LocaleController.formatString(R.string.OEUpdateBackgroundChip, percent)
                : LocaleController.formatString(R.string.OEUpdateBackgroundPill, version, percent));
    }

    void remove() {
        removed = true;
        removeCallbacks(collapseRunnable);
        removeCallbacks(relocateRunnable);
        final View self = this;
        animate().alpha(0f).setDuration(180).withEndAction(() -> {
            if (self.getParent() instanceof ViewGroup) {
                ((ViewGroup) self.getParent()).removeView(self);
            }
        }).start();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(collapseRunnable);
        removeCallbacks(relocateRunnable);
    }

    // ---- staying below status bar, off tappable views, and draggable ----------------------------

    private static int clampInt(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static float clampFloat(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    /** Computes usable [minX, minY, maxX, maxY] in {@code content} coordinates avoiding system bars, cutouts and IME. */
    private void computeSafeBounds(Rect out, int w, int h) {
        final int cw = content.getWidth();
        final int ch = content.getHeight();
        final WindowInsets rootInsets = content.getRootWindowInsets();
        int winLeft = 0, winTop = 0, winRight = 0, winBottom = 0;
        if (rootInsets != null) {
            if (Build.VERSION.SDK_INT >= 30) {
                final Insets sys = Insets.max(
                        rootInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()),
                        rootInsets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()));
                final Insets ime = rootInsets.getInsets(WindowInsets.Type.ime());
                winLeft = sys.left;
                winTop = sys.top;
                winRight = sys.right;
                winBottom = Math.max(sys.bottom, ime.bottom);
            } else {
                winLeft = rootInsets.getSystemWindowInsetLeft();
                winTop = rootInsets.getSystemWindowInsetTop();
                winRight = rootInsets.getSystemWindowInsetRight();
                winBottom = rootInsets.getSystemWindowInsetBottom();
                if (Build.VERSION.SDK_INT >= 28) {
                    final DisplayCutout cutout = rootInsets.getDisplayCutout();
                    if (cutout != null) {
                        winLeft = Math.max(winLeft, cutout.getSafeInsetLeft());
                        winTop = Math.max(winTop, cutout.getSafeInsetTop());
                        winRight = Math.max(winRight, cutout.getSafeInsetRight());
                        winBottom = Math.max(winBottom, cutout.getSafeInsetBottom());
                    }
                }
            }
            content.getLocationInWindow(location);
            final View root = content.getRootView();
            final int rootW = root != null ? root.getWidth() : 0;
            final int rootH = root != null ? root.getHeight() : 0;
            winLeft = Math.max(0, winLeft - location[0]);
            winTop = Math.max(0, winTop - location[1]);
            if (rootW > 0) {
                winRight = Math.max(0, winRight - Math.max(0, rootW - (location[0] + cw)));
            }
            if (rootH > 0) {
                winBottom = Math.max(0, winBottom - Math.max(0, rootH - (location[1] + ch)));
            }
        } else {
            winTop = AndroidUtilities.statusBarHeight;
            winBottom = AndroidUtilities.navigationBarHeight;
        }
        final int safeLeft = Math.max(content.getPaddingLeft(), winLeft) + dp(8);
        final int safeTop = Math.max(content.getPaddingTop(), Math.max(winTop, AndroidUtilities.statusBarHeight)) + dp(6);
        final int safeRight = Math.max(content.getPaddingRight(), winRight) + dp(8);
        final int navBottom = Build.VERSION.SDK_INT >= 30 ? winBottom : Math.max(winBottom, AndroidUtilities.navigationBarHeight);
        final int safeBottom = Math.max(content.getPaddingBottom(), navBottom) + dp(8);
        final int minX = safeLeft;
        final int minY = safeTop;
        final int maxX = Math.max(minX, cw - w - safeRight);
        final int maxY = Math.max(minY, ch - h - safeBottom);
        out.set(minX, minY, maxX, maxY);
    }

    /** Moves the plate to the first safe spot where nothing tappable is under it (or re-clamps after user drag). */
    private void relocate(boolean animated) {
        if (removed || dragging || getWidth() == 0 || getHeight() == 0 || content.getWidth() == 0 || content.getHeight() == 0) {
            return;
        }
        final int w = getWidth();
        final int h = getHeight();
        computeSafeBounds(safeBounds, w, h);
        final float x;
        final float y;
        if (userPositioned) {
            x = clampFloat(getTranslationX(), safeBounds.left, safeBounds.right);
            y = clampFloat(getTranslationY(), safeBounds.top, safeBounds.bottom);
        } else {
            final int belowBar = clampInt(safeBounds.top + ActionBar.getCurrentActionBarHeight() + dp(4), safeBounds.top, safeBounds.bottom);
            final int centerX = (safeBounds.left + safeBounds.right) / 2;
            final int[][] spots = {
                    {safeBounds.right, belowBar},
                    {centerX, belowBar},
                    {safeBounds.left, belowBar},
                    {safeBounds.right, safeBounds.top},
                    {centerX, safeBounds.top},
                    {safeBounds.left, safeBounds.top},
                    {centerX, safeBounds.bottom},
                    {safeBounds.right, safeBounds.bottom},
                    {safeBounds.left, safeBounds.bottom},
            };
            int[] chosen = spots[0];
            for (int[] spot : spots) {
                if (!coversTappable(spot[0], spot[1], w, h)) {
                    chosen = spot;
                    break;
                }
            }
            x = chosen[0];
            y = chosen[1];
        }
        if (animated && (Math.abs(getTranslationX() - x) > 1 || Math.abs(getTranslationY() - y) > 1)) {
            animate().translationX(x).translationY(y).setDuration(220).start();
        } else if (!animated) {
            setTranslationX(x);
            setTranslationY(y);
        }
    }

    private boolean coversTappable(int x, int y, int w, int h) {
        content.getLocationInWindow(location);
        probe.set(location[0] + x, location[1] + y, location[0] + x + w, location[1] + y + h);
        return hasTappable(content, probe);
    }

    private boolean hasTappable(View view, Rect area) {
        if (view == this || view.getVisibility() != View.VISIBLE || view.getAlpha() < 0.05f) {
            return false;
        }
        view.getLocationInWindow(location);
        viewRect.set(location[0], location[1], location[0] + view.getWidth(), location[1] + view.getHeight());
        if (!Rect.intersects(viewRect, area)) {
            return false;
        }
        if (view instanceof RecyclerView || view instanceof AbsListView
                || view.isClickable() || view.isLongClickable()) {
            return true;
        }
        if (view instanceof ViewGroup) {
            final ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                if (hasTappable(group.getChildAt(i), area)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void beginTouchTracking(MotionEvent event) {
        removeCallbacks(collapseRunnable);
        animate().cancel();
        downRawX = event.getRawX();
        downRawY = event.getRawY();
        dragStartX = getTranslationX();
        dragStartY = getTranslationY();
        dragging = false;
    }

    private void endTouchTracking() {
        dragging = false;
        if (!collapsed && !removed) {
            scheduleCollapse();
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        if (removed) {
            return false;
        }
        final int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            beginTouchTracking(event);
            return false;
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (!dragging && Math.hypot(event.getRawX() - downRawX, event.getRawY() - downRawY) > touchSlop) {
                dragging = true;
                userPositioned = true;
                final ViewParent parent = getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(true);
                }
                return true;
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            endTouchTracking();
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (removed) {
            return false;
        }
        final int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            beginTouchTracking(event);
            return true;
        } else if (action == MotionEvent.ACTION_MOVE) {
            final float dx = event.getRawX() - downRawX;
            final float dy = event.getRawY() - downRawY;
            if (!dragging && Math.hypot(dx, dy) > touchSlop) {
                dragging = true;
                userPositioned = true;
                final ViewParent parent = getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(true);
                }
            }
            if (dragging && getWidth() > 0 && getHeight() > 0 && content.getWidth() > 0) {
                computeSafeBounds(safeBounds, getWidth(), getHeight());
                setTranslationX(clampFloat(dragStartX + dx, safeBounds.left, safeBounds.right));
                setTranslationY(clampFloat(dragStartY + dy, safeBounds.top, safeBounds.bottom));
            }
            return true;
        } else if (action == MotionEvent.ACTION_UP) {
            final boolean wasDragging = dragging;
            endTouchTracking();
            if (!wasDragging) {
                setCollapsed(!collapsed);
                if (!collapsed) {
                    scheduleCollapse();
                }
            }
            return true;
        } else if (action == MotionEvent.ACTION_CANCEL) {
            endTouchTracking();
            return true;
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final float inset = dp(collapsed ? 10 : 16);
        final float left = inset;
        final float right = getWidth() - inset;
        final float y = getHeight() - dp(collapsed ? 4 : 5);
        final float half = dp(collapsed ? 1.25f : 1.5f);
        rect.set(left, y - half, right, y + half);
        canvas.drawRoundRect(rect, dp(2), dp(2), trackPaint);
        rect.set(left, y - half, left + (right - left) * progress, y + half);
        canvas.drawRoundRect(rect, dp(2), dp(2), barPaint);
    }
}
