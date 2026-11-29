package app.exteraless.chats;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BackgroundGradientDrawable;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.MotionBackgroundDrawable;
import org.telegram.ui.Components.SeekBarView;

/**
 * Живой предпросмотр и слайдер масштаба ленты при выделении сообщений.
 * При уменьшении масштаба видно, как на том же экране помещается больше пузырей и выделенных строк.
 */
@SuppressLint("ViewConstructor")
public class SelectionZoomPreviewCell extends LinearLayout {

    private final PreviewCanvasView previewView;
    private final SeekBarView sizeBar;
    private final TextView valueBadge;
    private final Theme.ResourcesProvider resourcesProvider;
    private boolean updatingProgress;

    public SelectionZoomPreviewCell(Context context, BaseFragment fragment) {
        super(context);
        this.resourcesProvider = fragment.getResourceProvider();
        setOrientation(VERTICAL);
        setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider));
        setPadding(0, dp(4), 0, dp(8));

        previewView = new PreviewCanvasView(context);
        addView(previewView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 192, 12, 8, 12, 6));

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(context);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader, resourcesProvider));
        title.setText(getString(R.string.OEChatsSelectionZoomScale));
        header.addView(title, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL));

        valueBadge = new TextView(context);
        valueBadge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        valueBadge.setTypeface(AndroidUtilities.bold());
        int accent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader, resourcesProvider);
        valueBadge.setTextColor(accent);
        valueBadge.setPadding(dp(6), dp(2), dp(6), dp(2));
        valueBadge.setBackground(Theme.createRoundRectDrawable(dp(4), Theme.multAlpha(accent, 0.15f)));
        header.addView(valueBadge, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 8, 0, 0, 0));

        addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 21, 8, 21, 0));

        sizeBar = new SeekBarView(context);
        sizeBar.setReportChanges(true);
        sizeBar.setSeparatorsCount(ChatsConfig.SELECTION_ZOOM_MAX - ChatsConfig.SELECTION_ZOOM_MIN + 1);
        sizeBar.setDelegate((stop, progress) -> {
            if (updatingProgress) {
                return;
            }
            int pct = Math.round(ChatsConfig.SELECTION_ZOOM_MIN
                    + (ChatsConfig.SELECTION_ZOOM_MAX - ChatsConfig.SELECTION_ZOOM_MIN) * progress);
            pct = Math.max(ChatsConfig.SELECTION_ZOOM_MIN, Math.min(ChatsConfig.SELECTION_ZOOM_MAX, pct));
            ChatsConfig.selectionZoomScale.setConfigInt(pct);
            applyPercent(pct, false);
        });
        addView(sizeBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 38, 9, 2, 9, 0));

        FrameLayout labels = new FrameLayout(context);
        TextView minLabel = new TextView(context);
        minLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        minLabel.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));
        minLabel.setText(ChatsConfig.SELECTION_ZOOM_MIN + "%");
        labels.addView(minLabel, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.CENTER_VERTICAL));

        TextView maxLabel = new TextView(context);
        maxLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        maxLabel.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));
        maxLabel.setText(ChatsConfig.SELECTION_ZOOM_MAX + "%");
        labels.addView(maxLabel, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.RIGHT | Gravity.CENTER_VERTICAL));

        addView(labels, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 21, 0, 21, 2));

        updateFromConfig();
    }

    public void updateFromConfig() {
        int pct = ChatsConfig.selectionZoomScale.Int();
        pct = Math.max(ChatsConfig.SELECTION_ZOOM_MIN, Math.min(ChatsConfig.SELECTION_ZOOM_MAX, pct));
        updatingProgress = true;
        sizeBar.setProgress((pct - ChatsConfig.SELECTION_ZOOM_MIN)
                / (float) (ChatsConfig.SELECTION_ZOOM_MAX - ChatsConfig.SELECTION_ZOOM_MIN));
        updatingProgress = false;
        applyPercent(pct, true);
    }

    private void applyPercent(int pct, boolean updateBar) {
        valueBadge.setText(pct + "%");
        previewView.setScalePercent(pct);
        if (updateBar) {
            sizeBar.invalidate();
        }
    }

    private final class PreviewCanvasView extends View {

        private final Path clipPath = new Path();
        private final RectF cardRect = new RectF();
        private final RectF bubbleRect = new RectF();
        private final RectF lineRect = new RectF();
        private final RectF badgeRect = new RectF();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint checkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private BackgroundGradientDrawable.Disposable backgroundGradientDisposable;
        private int scalePercent = ChatsConfig.SELECTION_ZOOM_DEFAULT;

        PreviewCanvasView(Context context) {
            super(context);
            textPaint.setTextSize(dp(11));
            textPaint.setTypeface(AndroidUtilities.bold());
            textPaint.setTextAlign(Paint.Align.CENTER);
        }

        void setScalePercent(int pct) {
            if (scalePercent != pct) {
                scalePercent = pct;
                invalidate();
            }
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            int w = getMeasuredWidth();
            int h = getMeasuredHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            cardRect.set(0, 0, w, h);
            clipPath.rewind();
            clipPath.addRoundRect(cardRect, dp(12), dp(12), Path.Direction.CW);

            canvas.save();
            canvas.clipPath(clipPath);

            drawWallpaper(canvas, w, h);
            drawMessages(canvas, w, h);
            drawScaleBadge(canvas, w);

            // Тонкая рамка карточки, чтобы предпросмотр отделялся от белого фона.
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(Theme.multAlpha(Theme.getColor(Theme.key_divider, resourcesProvider), 0.5f));
            canvas.drawRoundRect(cardRect, dp(12), dp(12), paint);
            paint.setStyle(Paint.Style.FILL);

            canvas.restore();
        }

        private void drawWallpaper(Canvas canvas, int w, int h) {
            Drawable drawable = Theme.getCachedWallpaperNonBlocking();
            if (drawable == null) {
                canvas.drawColor(Theme.getColor(Theme.key_windowBackgroundGray, resourcesProvider));
                return;
            }
            drawable.setAlpha(255);
            if (drawable instanceof ColorDrawable || drawable instanceof GradientDrawable || drawable instanceof MotionBackgroundDrawable) {
                drawable.setBounds(0, 0, w, h);
                if (drawable instanceof BackgroundGradientDrawable backgroundGradientDrawable) {
                    backgroundGradientDisposable = backgroundGradientDrawable.drawExactBoundsSize(canvas, this);
                } else {
                    drawable.draw(canvas);
                }
            } else if (drawable instanceof BitmapDrawable bitmapDrawable) {
                if (bitmapDrawable.getTileModeX() == Shader.TileMode.REPEAT) {
                    canvas.save();
                    float s = 2f / AndroidUtilities.density;
                    canvas.scale(s, s);
                    drawable.setBounds(0, 0, (int) Math.ceil(w / s), (int) Math.ceil(h / s));
                } else {
                    float s = Math.max(w / (float) drawable.getIntrinsicWidth(), h / (float) drawable.getIntrinsicHeight());
                    int bw = (int) Math.ceil(drawable.getIntrinsicWidth() * s);
                    int bh = (int) Math.ceil(drawable.getIntrinsicHeight() * s);
                    int x = (w - bw) / 2;
                    int y = (h - bh) / 2;
                    canvas.save();
                    drawable.setBounds(x, y, x + bw, y + bh);
                }
                drawable.draw(canvas);
                canvas.restore();
            }
        }

        private void drawMessages(Canvas canvas, int w, int h) {
            float scale = scalePercent / 100f;
            float virtualW = w / scale;
            float virtualH = h / scale;

            int inBubble = Theme.getColor(Theme.key_chat_inBubble, resourcesProvider);
            int outBubble = Theme.getColor(Theme.key_chat_outBubble, resourcesProvider);
            int inText = Theme.multAlpha(Theme.getColor(Theme.key_chat_messageTextIn, resourcesProvider), 0.55f);
            int outText = Theme.multAlpha(Theme.getColor(Theme.key_chat_messageTextOut, resourcesProvider), 0.55f);
            int selectedRowBg = Theme.getColor(Theme.key_chat_selectedBackground, resourcesProvider);
            if (Color.alpha(selectedRowBg) == 0) {
                selectedRowBg = Theme.multAlpha(Theme.getColor(Theme.key_chat_inBubbleSelected, resourcesProvider), 0.35f);
            }
            int checkBg = Theme.getColor(Theme.key_checkbox, resourcesProvider);
            int checkIcon = Theme.getColor(Theme.key_checkboxCheck, resourcesProvider);

            // (outgoing, widthFraction, heightDp, selected)
            Object[][] rows = new Object[][]{
                    {false, 0.52f, 34, false},
                    {true,  0.46f, 30, false},
                    {false, 0.62f, 44, true},
                    {true,  0.54f, 32, true},
                    {false, 0.44f, 30, true},
                    {true,  0.60f, 42, false},
                    {false, 0.48f, 30, false},
                    {true,  0.38f, 28, false},
            };

            canvas.save();
            canvas.scale(scale, scale, w / 2f, h / 2f);
            float originX = (w - virtualW) / 2f;
            float originY = (h - virtualH) / 2f;
            canvas.translate(originX, originY);

            float y = virtualH - dp(10);
            float padX = dp(12);
            float checkSize = dp(16);
            float gap = dp(6);

            for (int i = rows.length - 1; i >= 0 && y > -dp(50); i--) {
                boolean out = (boolean) rows[i][0];
                float wFrac = (float) rows[i][1];
                int bh = dp((int) rows[i][2]);
                boolean selected = (boolean) rows[i][3];

                float rowTop = y - bh;
                if (selected) {
                    paint.setColor(selectedRowBg);
                    canvas.drawRect(0, rowTop - dp(3), virtualW, y + dp(3), paint);
                }

                float bw = (virtualW - padX * 2 - checkSize - dp(10)) * wFrac;
                float bx = out ? (virtualW - padX - bw) : (padX + checkSize + dp(8));
                bubbleRect.set(bx, rowTop, bx + bw, y);
                paint.setColor(out ? outBubble : inBubble);
                canvas.drawRoundRect(bubbleRect, dp(12), dp(12), paint);

                // Линии текста внутри пузыря.
                paint.setColor(out ? outText : inText);
                float lineTop = rowTop + dp(9);
                float lw1 = bw - dp(20);
                lineRect.set(bx + dp(10), lineTop, bx + dp(10) + lw1, lineTop + dp(5));
                canvas.drawRoundRect(lineRect, dp(2.5f), dp(2.5f), paint);
                if (bh >= dp(36)) {
                    float lw2 = lw1 * 0.62f;
                    lineRect.set(bx + dp(10), lineTop + dp(10), bx + dp(10) + lw2, lineTop + dp(15));
                    canvas.drawRoundRect(lineRect, dp(2.5f), dp(2.5f), paint);
                }

                // Галочка выделения слева.
                if (selected) {
                    float cx = padX + checkSize / 2f;
                    float cy = rowTop + bh / 2f;
                    paint.setColor(checkBg);
                    canvas.drawCircle(cx, cy, checkSize / 2f, paint);

                    checkPaint.setStyle(Paint.Style.STROKE);
                    checkPaint.setStrokeWidth(dp(1.8f));
                    checkPaint.setStrokeCap(Paint.Cap.ROUND);
                    checkPaint.setStrokeJoin(Paint.Join.ROUND);
                    checkPaint.setColor(checkIcon);
                    canvas.drawLine(cx - dp(3.5f), cy + dp(0.2f), cx - dp(1.0f), cy + dp(2.8f), checkPaint);
                    canvas.drawLine(cx - dp(1.0f), cy + dp(2.8f), cx + dp(3.8f), cy - dp(2.5f), checkPaint);
                }

                y = rowTop - gap;
            }
            canvas.restore();
        }

        private void drawScaleBadge(Canvas canvas, int w) {
            String text = scalePercent + "%";
            float bw = textPaint.measureText(text) + dp(14);
            float bh = dp(20);
            float right = w - dp(8);
            float top = dp(8);
            badgeRect.set(right - bw, top, right, top + bh);
            paint.setColor(ColorUtils.setAlphaComponent(Color.BLACK, 115));
            canvas.drawRoundRect(badgeRect, bh / 2f, bh / 2f, paint);
            textPaint.setColor(Color.WHITE);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float baseline = badgeRect.centerY() - (fm.ascent + fm.descent) / 2f;
            canvas.drawText(text, badgeRect.centerX(), baseline, textPaint);
        }

        @Override
        protected void onDetachedFromWindow() {
            if (backgroundGradientDisposable != null) {
                backgroundGradientDisposable.dispose();
                backgroundGradientDisposable = null;
            }
            super.onDetachedFromWindow();
        }
    }
}
