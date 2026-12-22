package app.exteraless.chats;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.SeekBarView;

/**
 * Живой круглый предпросмотр перехода между фронтальной и основной камерой в видеокружках
 * и слайдер длительности перехода (250–700 мс).
 */
@SuppressLint("ViewConstructor")
public class RoundVideoFlipPreviewCell extends LinearLayout {

    private final PreviewCircleView previewView;
    private final SeekBarView durationBar;
    private final TextView valueBadge;
    private final Theme.ResourcesProvider resourcesProvider;
    private boolean updatingProgress;

    public RoundVideoFlipPreviewCell(Context context, BaseFragment fragment) {
        super(context);
        this.resourcesProvider = fragment.getResourceProvider();
        setOrientation(VERTICAL);
        setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider));
        setPadding(0, dp(6), 0, dp(8));

        previewView = new PreviewCircleView(context);
        addView(previewView, LayoutHelper.createLinear(148, 148, Gravity.CENTER_HORIZONTAL, 0, 8, 0, 8));

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(context);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader, resourcesProvider));
        title.setText(getString(R.string.OEChatsRoundVideoFlipDuration));
        header.addView(title, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL));

        valueBadge = new TextView(context);
        valueBadge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        valueBadge.setTypeface(AndroidUtilities.bold());
        int accent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader, resourcesProvider);
        valueBadge.setTextColor(accent);
        valueBadge.setPadding(dp(6), dp(2), dp(6), dp(2));
        valueBadge.setBackground(Theme.createRoundRectDrawable(dp(4), Theme.multAlpha(accent, 0.15f)));
        header.addView(valueBadge, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 8, 0, 0, 0));

        addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 21, 6, 21, 0));

        final int min = ChatsConfig.ROUND_FLIP_DURATION_MIN;
        final int max = ChatsConfig.ROUND_FLIP_DURATION_MAX;
        final int step = 10;

        durationBar = new SeekBarView(context);
        durationBar.setReportChanges(true);
        durationBar.setSeparatorsCount((max - min) / step + 1);
        durationBar.setDelegate((stop, progress) -> {
            if (updatingProgress) {
                return;
            }
            int ms = Math.round((min + (max - min) * progress) / (float) step) * step;
            ms = Math.max(min, Math.min(max, ms));
            ChatsConfig.roundVideoFlipDuration.setConfigInt(ms);
            applyDuration(ms, false);
        });
        addView(durationBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 38, 9, 2, 9, 0));

        FrameLayout labels = new FrameLayout(context);
        TextView minLabel = new TextView(context);
        minLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        minLabel.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));
        minLabel.setText(org.telegram.messenger.LocaleController.formatString(R.string.OEChatsMilliseconds, min));
        labels.addView(minLabel, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.CENTER_VERTICAL));

        TextView maxLabel = new TextView(context);
        maxLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        maxLabel.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));
        maxLabel.setText(org.telegram.messenger.LocaleController.formatString(R.string.OEChatsMilliseconds, max));
        labels.addView(maxLabel, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.RIGHT | Gravity.CENTER_VERTICAL));

        addView(labels, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 21, 0, 21, 2));

        updateFromConfig();
    }

    public void updateFromConfig() {
        int mode = ChatsConfig.roundVideoFlipTransitionMode();
        int ms = ChatsConfig.roundVideoFlipDurationMs();
        updatingProgress = true;
        durationBar.setProgress((ms - ChatsConfig.ROUND_FLIP_DURATION_MIN)
                / (float) (ChatsConfig.ROUND_FLIP_DURATION_MAX - ChatsConfig.ROUND_FLIP_DURATION_MIN));
        updatingProgress = false;
        previewView.setMode(mode);
        applyDuration(ms, true);
    }

    private void applyDuration(int ms, boolean updateBar) {
        valueBadge.setText(org.telegram.messenger.LocaleController.formatString(R.string.OEChatsMilliseconds, ms));
        previewView.setDurationMs(ms);
        if (updateBar) {
            durationBar.invalidate();
        }
    }

    private static float easeIosCubicBezier(float x) {
        if (x <= 0f) {
            return 0f;
        }
        if (x >= 1f) {
            return 1f;
        }
        final float x1 = 0.25f, y1 = 0.1f, x2 = 0.25f, y2 = 1.0f;
        float t = x;
        for (int i = 0; i < 8; i++) {
            float cx = 3f * x1;
            float bx = 3f * (x2 - x1) - cx;
            float ax = 1f - cx - bx;
            float xt = ((ax * t + bx) * t + cx) * t;
            float dxt = (3f * ax * t + 2f * bx) * t + cx;
            if (Math.abs(dxt) < 1e-5f) {
                break;
            }
            t = Math.max(0f, Math.min(1f, t - (xt - x) / dxt));
        }
        float cy = 3f * y1;
        float by = 3f * (y2 - y1) - cy;
        float ay = 1f - cy - by;
        return ((ay * t + by) * t + cy) * t;
    }

    private final class PreviewCircleView extends View {

        private static final int HOLD_MS = 1150;

        private final Path clipPath = new Path();
        private final Path hillPath = new Path();
        private final RectF circleRect = new RectF();
        private final RectF ovalRect = new RectF();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint dimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private Bitmap frontBitmap;
        private Bitmap rearBitmap;
        private Bitmap frontBlurBitmap;
        private Bitmap rearBlurBitmap;
        private int renderedSize;

        private int mode = ChatsConfig.ROUND_FLIP_BLUR;
        private int durationMs = ChatsConfig.ROUND_FLIP_DURATION_DEFAULT;
        private long startTimeMs = SystemClock.uptimeMillis();
        private ValueAnimator ticker;

        PreviewCircleView(Context context) {
            super(context);
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeWidth(dp(1.5f));
        }

        void setMode(int mode) {
            if (this.mode != mode) {
                this.mode = mode;
                invalidate();
            }
        }

        void setDurationMs(int durationMs) {
            if (this.durationMs != durationMs) {
                this.durationMs = durationMs;
                invalidate();
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            startTicker();
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            stopTicker();
        }

        private void startTicker() {
            if (ticker != null) {
                return;
            }
            startTimeMs = SystemClock.uptimeMillis();
            ticker = ValueAnimator.ofFloat(0f, 1f);
            ticker.setDuration(1000L);
            ticker.setRepeatCount(ValueAnimator.INFINITE);
            ticker.setInterpolator(new LinearInterpolator());
            ticker.addUpdateListener(a -> invalidate());
            ticker.start();
        }

        private void stopTicker() {
            if (ticker != null) {
                ticker.cancel();
                ticker = null;
            }
        }

        private void ensureBitmaps(int size) {
            if (size <= 0 || renderedSize == size) {
                return;
            }
            renderedSize = size;
            frontBitmap = createFrontBitmap(size);
            rearBitmap = createRearBitmap(size);
            int blurSize = Math.max(16, size / 7);
            Bitmap smallFront = Bitmap.createScaledBitmap(frontBitmap, blurSize, blurSize, true);
            frontBlurBitmap = Bitmap.createScaledBitmap(smallFront, size, size, true);
            if (smallFront != frontBlurBitmap) {
                smallFront.recycle();
            }
            Bitmap smallRear = Bitmap.createScaledBitmap(rearBitmap, blurSize, blurSize, true);
            rearBlurBitmap = Bitmap.createScaledBitmap(smallRear, size, size, true);
            if (smallRear != rearBlurBitmap) {
                smallRear.recycle();
            }
        }

        private Bitmap createFrontBitmap(int size) {
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            paint.reset();
            paint.setAntiAlias(true);
            paint.setShader(new LinearGradient(0f, 0f, size, size, 0xFFFF8A65, 0xFF7E57C2, Shader.TileMode.CLAMP));
            c.drawRect(0f, 0f, size, size, paint);
            paint.setShader(null);

            // Soft bokeh highlight
            paint.setColor(0x33FFFFFF);
            c.drawCircle(size * 0.24f, size * 0.26f, size * 0.16f, paint);
            c.drawCircle(size * 0.78f, size * 0.34f, size * 0.11f, paint);

            // Stylized selfie portrait silhouette
            paint.setColor(0xE6FFF8F4);
            c.drawCircle(size * 0.5f, size * 0.42f, size * 0.155f, paint);
            ovalRect.set(size * 0.23f, size * 0.59f, size * 0.77f, size * 1.06f);
            c.drawOval(ovalRect, paint);

            // Subtle camera label pill
            paint.setColor(0x55000000);
            ovalRect.set(size * 0.27f, size * 0.78f, size * 0.73f, size * 0.91f);
            c.drawRoundRect(ovalRect, size * 0.065f, size * 0.065f, paint);
            paint.setColor(0xFFFFFFFF);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(AndroidUtilities.bold());
            paint.setTextSize(size * 0.085f);
            c.drawText("1x FRONT", size * 0.5f, size * 0.875f, paint);
            return bmp;
        }

        private Bitmap createRearBitmap(int size) {
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            paint.reset();
            paint.setAntiAlias(true);
            paint.setShader(new LinearGradient(0f, 0f, 0f, size, 0xFF1E88E5, 0xFF26A69A, Shader.TileMode.CLAMP));
            c.drawRect(0f, 0f, size, size, paint);
            paint.setShader(null);

            // Sun & glow
            paint.setColor(0x40FFE082);
            c.drawCircle(size * 0.72f, size * 0.28f, size * 0.16f, paint);
            paint.setColor(0xFFFFECB3);
            c.drawCircle(size * 0.72f, size * 0.28f, size * 0.095f, paint);

            // Mountain landscape
            hillPath.reset();
            hillPath.moveTo(0f, size * 0.76f);
            hillPath.lineTo(size * 0.34f, size * 0.45f);
            hillPath.lineTo(size * 0.62f, size * 0.72f);
            hillPath.lineTo(size * 0.82f, size * 0.54f);
            hillPath.lineTo(size, size * 0.74f);
            hillPath.lineTo(size, size);
            hillPath.lineTo(0f, size);
            hillPath.close();
            paint.setColor(0xFF102A43);
            c.drawPath(hillPath, paint);

            paint.setColor(0x55000000);
            ovalRect.set(size * 0.27f, size * 0.78f, size * 0.73f, size * 0.91f);
            c.drawRoundRect(ovalRect, size * 0.065f, size * 0.065f, paint);
            paint.setColor(0xFFFFFFFF);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(AndroidUtilities.bold());
            paint.setTextSize(size * 0.085f);
            c.drawText("1x", size * 0.5f, size * 0.875f, paint);
            return bmp;
        }

        private float computeTransitionProgress() {
            int mix = Math.max(ChatsConfig.ROUND_FLIP_DURATION_MIN, durationMs);
            long cycle = (HOLD_MS + mix) * 2L;
            long pos = (SystemClock.uptimeMillis() - startTimeMs) % cycle;
            if (pos < HOLD_MS) {
                return 0f;
            }
            if (pos < HOLD_MS + mix) {
                float raw = (pos - HOLD_MS) / (float) mix;
                return mode == ChatsConfig.ROUND_FLIP_OFF ? (raw < 0.5f ? 0f : 1f) : easeIosCubicBezier(raw);
            }
            if (pos < HOLD_MS * 2L + mix) {
                return 1f;
            }
            float raw = (pos - (HOLD_MS * 2L + mix)) / (float) mix;
            return mode == ChatsConfig.ROUND_FLIP_OFF ? (raw < 0.5f ? 1f : 0f) : (1f - easeIosCubicBezier(raw));
        }

        private void drawSceneScaled(@NonNull Canvas canvas, Bitmap sharp, Bitmap blurred, float scale, float alpha, float blurWeight, int size) {
            if (alpha <= 0.002f || sharp == null) {
                return;
            }
            float half = size * 0.5f;
            canvas.save();
            if (Math.abs(scale - 1f) > 0.0005f) {
                canvas.scale(scale, scale, half, half);
            }
            float sharpAlpha = alpha * (1f - blurWeight);
            if (sharpAlpha > 0.002f) {
                bitmapPaint.setAlpha(Math.min(255, Math.max(0, Math.round(sharpAlpha * 255f))));
                canvas.drawBitmap(sharp, 0f, 0f, bitmapPaint);
            }
            float blurAlpha = alpha * blurWeight;
            if (blurAlpha > 0.002f && blurred != null) {
                bitmapPaint.setAlpha(Math.min(255, Math.max(0, Math.round(blurAlpha * 255f))));
                canvas.drawBitmap(blurred, 0f, 0f, bitmapPaint);
            }
            canvas.restore();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            int size = Math.min(getWidth(), getHeight());
            if (size <= 0) {
                return;
            }
            ensureBitmaps(size);

            circleRect.set(dp(1), dp(1), size - dp(1), size - dp(1));
            clipPath.reset();
            clipPath.addOval(circleRect, Path.Direction.CW);

            float p = computeTransitionProgress();
            float peak = 4f * p * (1f - p);

            canvas.save();
            canvas.clipPath(clipPath);
            if (p <= 0.001f) {
                bitmapPaint.setAlpha(255);
                canvas.drawBitmap(frontBitmap, 0f, 0f, bitmapPaint);
            } else if (p >= 0.999f) {
                bitmapPaint.setAlpha(255);
                canvas.drawBitmap(rearBitmap, 0f, 0f, bitmapPaint);
            } else if (mode == ChatsConfig.ROUND_FLIP_ZOOM) {
                float outScale = 1f + 0.35f * p * p;
                float u = 1f - p;
                float inScale = 0.65f + 0.35f * (1f - u * u);
                float blurW = 0.72f * peak;
                drawSceneScaled(canvas, frontBitmap, frontBlurBitmap, outScale, 1f - p, blurW, size);
                drawSceneScaled(canvas, rearBitmap, rearBlurBitmap, inScale, p, blurW, size);
                if (peak > 0.002f) {
                    dimPaint.setColor(0xFF000000);
                    dimPaint.setAlpha(Math.round(255f * 0.14f * peak));
                    canvas.drawRect(0f, 0f, size, size, dimPaint);
                }
            } else if (mode == ChatsConfig.ROUND_FLIP_BLUR) {
                float scale = 1f + 0.04f * peak;
                float blurW = 0.85f * peak;
                drawSceneScaled(canvas, frontBitmap, frontBlurBitmap, scale, 1f - p, blurW, size);
                drawSceneScaled(canvas, rearBitmap, rearBlurBitmap, scale, p, blurW, size);
                if (peak > 0.002f) {
                    dimPaint.setColor(0xFF000000);
                    dimPaint.setAlpha(Math.round(255f * 0.18f * peak));
                    canvas.drawRect(0f, 0f, size, size, dimPaint);
                }
            } else {
                drawSceneScaled(canvas, frontBitmap, frontBlurBitmap, 1f, 1f - p, 0f, size);
                drawSceneScaled(canvas, rearBitmap, rearBlurBitmap, 1f, p, 0f, size);
            }
            canvas.restore();

            int accent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader, resourcesProvider);
            ringPaint.setColor(Theme.multAlpha(accent, 0.35f));
            canvas.drawOval(circleRect, ringPaint);
        }
    }
}
