package app.exteraless.wizard;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.view.Choreographer;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;

import app.exteraless.appearance.morph.GlassMorphMath;

/**
 * Single persistent, reactive mini-phone preview shared across all ExFullGram Setup Wizard steps.
 *
 * Drives 20 independent visual channels through frozen Phase 1 closed-form springs
 * ({@link GlassMorphMath#springStep}) with zero per-frame allocations, API 24–37 Canvas parity,
 * and automatic Choreographer pause/resume across detach, background, and window focus changes.
 */
public final class SetupWizardPreviewView extends View implements Choreographer.FrameCallback {

    private static final float SPRING_STIFFNESS = GlassMorphMath.stiffness(0.36f);
    private static final float SPRING_DAMPING = GlassMorphMath.dampingRatio(0.14f);
    private static final float SCENE_STIFFNESS = GlassMorphMath.stiffness(0.32f);
    private static final float SCENE_DAMPING = 0.96f;

    private final float[] springState = new float[SetupWizardLogic.SPRING_COUNT * 2];
    private final float[] springTarget = new float[SetupWizardLogic.SPRING_COUNT];
    private boolean initialized;
    private boolean framePosted;
    private boolean pausedByLifecycle;
    private long lastFrameNanos;
    private float cachedDurationScale = 1f;

    // Pre-allocated drawing tools (zero allocations in onDraw/doFrame)
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glassBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint accentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF phoneRect = new RectF();
    private final RectF screenRect = new RectF();
    private final RectF tmpRect = new RectF();
    private final RectF tmpRect2 = new RectF();
    private final Path screenClipPath = new Path();
    private final Path starPath = new Path();

    private int lastGradW = -1;
    private int lastGradH = -1;
    private boolean lastGradDark;

    // Theme-derived palette (updated via updateThemeColors)
    private boolean isDarkTheme;
    private int colorBezel;
    private int colorBezelStroke;
    private int colorScreenBg;
    private int colorCardBg;
    private int colorSurfaceSubtle;
    private int colorPrimaryText;
    private int colorSecondaryText;
    private int colorDivider;
    private int colorAccent;
    private int colorGlassFill;
    private int colorGlassRim;
    private int colorBubbleOut;
    private int colorBubbleIn;
    private int colorDanger;
    private int colorSuccess;

    public SetupWizardPreviewView(Context context) {
        super(context);
        strokePaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStyle(Paint.Style.STROKE);
        updateThemeColors();
    }

    public void updateThemeColors() {
        int bg = Theme.getColor(Theme.key_windowBackgroundWhite);
        isDarkTheme = ColorUtils.calculateLuminance(bg) <= 0.5;
        colorAccent = Theme.getColor(Theme.key_featuredStickers_addButton);
        if (colorAccent == 0) {
            colorAccent = 0xFF3390EC;
        }
        colorScreenBg = isDarkTheme ? blendColor(bg, 0xFF0E131A, 0.35f) : blendColor(bg, 0xFFF2F5FA, 0.45f);
        colorBezel = isDarkTheme ? 0xFF171E28 : 0xFFFFFFFF;
        colorBezelStroke = isDarkTheme ? 0x38FFFFFF : 0x1F000000;
        colorCardBg = isDarkTheme ? 0xFF1F2937 : 0xFFFFFFFF;
        colorSurfaceSubtle = isDarkTheme ? 0xFF283444 : 0xFFE5ECF5;
        colorPrimaryText = isDarkTheme ? 0xFFEFF4FA : 0xFF18222F;
        colorSecondaryText = isDarkTheme ? 0xFF94A3B8 : 0xFF64748B;
        colorDivider = isDarkTheme ? 0x22FFFFFF : 0x18000000;
        colorGlassFill = isDarkTheme ? 0xCC1E2B3B : 0xD8FFFFFF;
        colorGlassRim = isDarkTheme ? 0x99FFFFFF : 0xE6FFFFFF;
        colorBubbleOut = isDarkTheme
                ? blendColor(colorAccent, 0xFF1D3557, 0.38f)
                : blendColor(colorAccent, 0xFFFFFFFF, 0.72f);
        colorBubbleIn = isDarkTheme ? 0xFF222E3C : 0xFFFFFFFF;
        colorDanger = 0xFFE55353;
        colorSuccess = 0xFF2ECC71;
        lastGradW = -1;
        invalidate();
    }

    public void setState(SetupWizardState draft, int step, boolean animated) {
        if (draft == null) {
            return;
        }
        SetupWizardLogic.computeSpringTargets(draft, step, springTarget);
        if (!initialized || !animated || currentDurationScale() <= 0f) {
            snapAllToTargets();
            initialized = true;
            invalidate();
            return;
        }
        ensureRunning();
    }

    public void pauseMotion() {
        pausedByLifecycle = true;
        stopFrameLoop();
    }

    public void resumeMotion() {
        pausedByLifecycle = false;
        refreshCachedDurationScale();
        if (initialized && isAttachedToWindow() && getVisibility() == VISIBLE
                && getWindowVisibility() == VISIBLE && !allAtRest()) {
            ensureRunning();
        }
    }

    private void refreshCachedDurationScale() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            try {
                cachedDurationScale = AndroidUtilities.getAnimatorDurationScale();
            } catch (Throwable ignore) {
                cachedDurationScale = 1f;
            }
        }
    }

    private float currentDurationScale() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ValueAnimator.getDurationScale();
        }
        return cachedDurationScale;
    }

    private void snapAllToTargets() {
        for (int i = 0; i < SetupWizardLogic.SPRING_COUNT; i++) {
            springState[i * 2] = springTarget[i];
            springState[i * 2 + 1] = 0f;
        }
        stopFrameLoop();
    }

    private boolean allAtRest() {
        for (int i = 0; i < SetupWizardLogic.SPRING_COUNT; i++) {
            if (!GlassMorphMath.atRest(springState[i * 2], springState[i * 2 + 1], springTarget[i])) {
                return false;
            }
        }
        return true;
    }

    private void ensureRunning() {
        if (pausedByLifecycle || !isAttachedToWindow() || getVisibility() != VISIBLE
                || getWindowVisibility() != VISIBLE) {
            return;
        }
        if (currentDurationScale() <= 0f) {
            snapAllToTargets();
            invalidate();
            return;
        }
        if (!framePosted) {
            framePosted = true;
            lastFrameNanos = 0L;
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    private void stopFrameLoop() {
        if (framePosted) {
            framePosted = false;
            Choreographer.getInstance().removeFrameCallback(this);
        }
        lastFrameNanos = 0L;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refreshCachedDurationScale();
        if (!pausedByLifecycle && initialized && getVisibility() == VISIBLE
                && getWindowVisibility() == VISIBLE && !allAtRest()) {
            ensureRunning();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopFrameLoop();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility != VISIBLE) {
            stopFrameLoop();
        } else if (!pausedByLifecycle && initialized && getWindowVisibility() == VISIBLE && !allAtRest()) {
            ensureRunning();
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility != VISIBLE) {
            stopFrameLoop();
        } else if (!pausedByLifecycle && initialized && getVisibility() == VISIBLE && !allAtRest()) {
            refreshCachedDurationScale();
            ensureRunning();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus) {
            refreshCachedDurationScale();
            if (!pausedByLifecycle && initialized && getVisibility() == VISIBLE
                    && getWindowVisibility() == VISIBLE && !allAtRest()) {
                ensureRunning();
            }
        }
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        framePosted = false;
        if (pausedByLifecycle || !isAttachedToWindow() || getVisibility() != VISIBLE
                || getWindowVisibility() != VISIBLE) {
            lastFrameNanos = 0L;
            return;
        }
        final float scale = currentDurationScale();
        if (scale <= 0f) {
            snapAllToTargets();
            invalidate();
            return;
        }
        // Revert Guard e4491f279: apply durationScale strictly BEFORE clamping dt.
        final float rawDt = (lastFrameNanos == 0L)
                ? (1f / 120f)
                : Math.max(0f, (frameTimeNanos - lastFrameNanos) / 1_000_000_000f);
        lastFrameNanos = frameTimeNanos;
        final float dt = Math.max(0.001f, Math.min(0.05f, rawDt / scale));

        boolean anyMoving = false;
        for (int i = 0; i < SetupWizardLogic.SPRING_COUNT; i++) {
            final int o = i * 2;
            final float target = springTarget[i];
            if (!Float.isFinite(springState[o]) || !Float.isFinite(springState[o + 1])) {
                springState[o] = target;
                springState[o + 1] = 0f;
            }
            final boolean isScene = i == SetupWizardLogic.SP_SCENE_CHAT_ROOM
                    || i == SetupWizardLogic.SP_SUMMARY_LIFT;
            GlassMorphMath.springStep(
                    springState, o, target,
                    isScene ? SCENE_STIFFNESS : SPRING_STIFFNESS,
                    isScene ? SCENE_DAMPING : SPRING_DAMPING,
                    dt);
            if (!Float.isFinite(springState[o]) || !Float.isFinite(springState[o + 1])) {
                springState[o] = target;
                springState[o + 1] = 0f;
            } else if (GlassMorphMath.atRest(springState[o], springState[o + 1], target)) {
                springState[o] = target;
                springState[o + 1] = 0f;
            } else {
                anyMoving = true;
            }
        }
        invalidate();
        if (anyMoving) {
            framePosted = true;
            Choreographer.getInstance().postFrameCallback(this);
        } else {
            lastFrameNanos = 0L;
        }
    }

    private float val(int index) {
        return springState[index * 2];
    }

    private float val01(int index) {
        return GlassMorphMath.clamp01(springState[index * 2]);
    }

    private void ensureBackdropShader(float left, float top, float right, float bottom) {
        int w = (int) (right - left);
        int h = (int) (bottom - top);
        if (w <= 0 || h <= 0) {
            return;
        }
        if (w == lastGradW && h == lastGradH && isDarkTheme == lastGradDark) {
            return;
        }
        lastGradW = w;
        lastGradH = h;
        lastGradDark = isDarkTheme;
        int topColor = isDarkTheme
                ? blendColor(colorScreenBg, colorAccent, 0.24f)
                : blendColor(colorScreenBg, colorAccent, 0.14f);
        int midColor = colorScreenBg;
        int botColor = isDarkTheme
                ? blendColor(colorScreenBg, 0xFF3B2C59, 0.22f)
                : blendColor(colorScreenBg, colorAccent, 0.08f);
        glassBgPaint.setShader(new LinearGradient(
                left, top, right, bottom,
                new int[]{topColor, midColor, botColor},
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        final int vw = getWidth();
        final int vh = getHeight();
        if (vw <= dp(60) || vh <= dp(60)) {
            return;
        }

        final float summaryLift = val01(SetupWizardLogic.SP_SUMMARY_LIFT);
        final float glassMix = val01(SetupWizardLogic.SP_GLASS_MIX);
        final float glassMat = val01(SetupWizardLogic.SP_GLASS_MATERIAL);
        final float sceneChat = val01(SetupWizardLogic.SP_SCENE_CHAT_ROOM);

        // Fit centered mini-phone frame with clean aspect ratio (~0.72..1.05 depending on available space)
        final float padY = dp(6);
        final float availH = Math.max(dp(80), vh - padY * 2f);
        final float availW = Math.max(dp(120), vw - dp(16));
        final float phoneW = Math.min(availW, Math.max(dp(196), availH * 1.18f));
        final float phoneH = availH;
        final float cx = vw * 0.5f;
        final float cy = vh * 0.5f;

        canvas.save();
        if (summaryLift > 0.001f) {
            final float s = 1f + 0.025f * summaryLift;
            canvas.scale(s, s, cx, cy);
        }

        phoneRect.set(cx - phoneW * 0.5f, cy - phoneH * 0.5f, cx + phoneW * 0.5f, cy + phoneH * 0.5f);
        final float outerR = dp(24);
        final float bezelPad = dp(5);
        final float innerR = Math.max(dp(8), outerR - bezelPad);

        // Subtle shadow halo behind phone frame
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(isDarkTheme ? 0x44000000 : 0x18000000);
        tmpRect.set(phoneRect.left, phoneRect.top + dp(2), phoneRect.right, phoneRect.bottom + dp(3));
        canvas.drawRoundRect(tmpRect, outerR, outerR, fillPaint);

        // Outer bezel
        fillPaint.setColor(colorBezel);
        canvas.drawRoundRect(phoneRect, outerR, outerR, fillPaint);
        strokePaint.setStrokeWidth(dpf2(1f));
        strokePaint.setColor(colorBezelStroke);
        canvas.drawRoundRect(phoneRect, outerR, outerR, strokePaint);

        // Inner screen clipped concentrically
        screenRect.set(
                phoneRect.left + bezelPad,
                phoneRect.top + bezelPad,
                phoneRect.right - bezelPad,
                phoneRect.bottom - bezelPad);
        screenClipPath.rewind();
        screenClipPath.addRoundRect(screenRect, innerR, innerR, Path.Direction.CW);

        canvas.save();
        canvas.clipPath(screenClipPath);

        // Base screen fill
        fillPaint.setColor(colorScreenBg);
        canvas.drawRect(screenRect, fillPaint);

        // Ambient tinted backdrop when Liquid Glass is active (scales with glassMaterialMix)
        if (glassMix > 0.01f) {
            ensureBackdropShader(screenRect.left, screenRect.top, screenRect.right, screenRect.bottom);
            glassBgPaint.setAlpha(alphaInt(glassMix * (0.55f + 0.45f * glassMat)));
            canvas.drawRect(screenRect, glassBgPaint);
        }

        final float sw = screenRect.width();
        final float sh = screenRect.height();
        final float headerH = Math.min(dp(36), sh * 0.20f);
        final float contentTop = screenRect.top + headerH + dp(4);

        // Scene 1: Chat List (Steps 0..3 & 6)
        if (sceneChat < 0.99f) {
            final float listAlpha = GlassMorphMath.clamp01(1f - sceneChat);
            final float slideX = -dp(14) * sceneChat;
            canvas.save();
            canvas.translate(slideX, 0f);
            drawChatListScene(canvas, screenRect, contentTop, sw, sh, listAlpha, glassMix, glassMat);
            canvas.restore();
        }

        // Scene 2: Chat Room (Steps 4..5)
        if (sceneChat > 0.01f) {
            final float roomAlpha = sceneChat;
            final float slideX = dp(14) * (1f - sceneChat);
            canvas.save();
            canvas.translate(slideX, 0f);
            drawChatRoomScene(canvas, screenRect, contentTop, sw, sh, roomAlpha, glassMix, glassMat);
            canvas.restore();
        }

        // Persistent Top Header (morphs smoothly across every step!)
        drawHeader(canvas, screenRect, headerH, glassMix, glassMat, sceneChat);

        // Summary checkmark badge
        if (summaryLift > 0.02f) {
            drawSummaryBadge(canvas, screenRect, summaryLift);
        }

        canvas.restore(); // unclip screen
        canvas.restore(); // unscale
    }

    private void drawHeader(Canvas canvas, RectF screen, float headerH, float glassMix, float glassMat, float sceneChat) {
        final float centerMix = val01(SetupWizardLogic.SP_CENTER_TITLE);
        final float drawerMix = val01(SetupWizardLogic.SP_DRAWER_MIX);
        final float ghostMix = val01(SetupWizardLogic.SP_GHOST_MIX);
        final float localPrem = val01(SetupWizardLogic.SP_LOCAL_PREM_MIX);
        final float pluginsMix = val01(SetupWizardLogic.SP_PLUGINS_MIX);

        // Flat bar background fades out as Liquid Glass turns on
        if (glassMix < 0.98f) {
            fillPaint.setColor(withAlpha(colorCardBg, 1f - glassMix));
            canvas.drawRect(screen.left, screen.top, screen.right, screen.top + headerH, fillPaint);
            fillPaint.setColor(withAlpha(colorDivider, 1f - glassMix));
            canvas.drawRect(screen.left, screen.top + headerH - dpf2(0.8f), screen.right, screen.top + headerH, fillPaint);
        }

        final float padX = dp(8);
        final float pillH = Math.min(dp(24), headerH - dp(8));
        final float pillCy = screen.top + headerH * 0.5f;
        final float btnSize = pillH;

        // Left button: Drawer hamburger (chat list) OR back arrow (chat room)
        final float leftBtnVisible = Math.max(drawerMix * (1f - sceneChat), sceneChat);
        if (leftBtnVisible > 0.02f) {
            final float bx = screen.left + padX;
            tmpRect.set(bx, pillCy - btnSize * 0.5f, bx + btnSize, pillCy + btnSize * 0.5f);
            if (glassMix > 0.02f) {
                drawGlassPill(canvas, tmpRect, btnSize * 0.5f, glassMix * leftBtnVisible, glassMat);
            }
            strokePaint.setStrokeWidth(dpf2(1.4f));
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setColor(withAlpha(colorPrimaryText, leftBtnVisible * 0.85f));
            final float icx = tmpRect.centerX();
            final float icy = tmpRect.centerY();
            if (sceneChat > 0.5f) {
                // Back chevron
                canvas.drawLine(icx + dp(2), icy - dp(3.5f), icx - dp(2), icy, strokePaint);
                canvas.drawLine(icx - dp(2), icy, icx + dp(2), icy + dp(3.5f), strokePaint);
            } else {
                // Drawer 3-bar icon
                float half = dp(4);
                canvas.drawLine(icx - half, icy - dp(3), icx + half, icy - dp(3), strokePaint);
                canvas.drawLine(icx - half, icy, icx + half, icy, strokePaint);
                canvas.drawLine(icx - half, icy + dp(3), icx + half, icy + dp(3), strokePaint);
            }
        }

        // Right circle button (menu/search pill)
        final float rx = screen.right - padX - btnSize;
        tmpRect.set(rx, pillCy - btnSize * 0.5f, rx + btnSize, pillCy + btnSize * 0.5f);
        if (glassMix > 0.02f) {
            drawGlassPill(canvas, tmpRect, btnSize * 0.5f, glassMix, glassMat);
        }
        fillPaint.setColor(withAlpha(colorPrimaryText, 0.72f));
        final float rcx = tmpRect.centerX();
        final float rcy = tmpRect.centerY();
        canvas.drawCircle(rcx, rcy - dp(3), dpf2(1.2f), fillPaint);
        canvas.drawCircle(rcx, rcy, dpf2(1.2f), fillPaint);
        canvas.drawCircle(rcx, rcy + dp(3), dpf2(1.2f), fillPaint);

        // Title pill (slides smoothly left <-> center)
        final float titleW = Math.min(dp(84), screen.width() * 0.44f);
        final float leftStart = screen.left + padX + (leftBtnVisible > 0.05f ? (btnSize + dp(6)) * leftBtnVisible : dp(2));
        final float centerStart = screen.centerX() - titleW * 0.5f;
        final float titleLeft = lerp(leftStart, centerStart, centerMix * (1f - sceneChat * 0.5f));
        tmpRect.set(titleLeft, pillCy - pillH * 0.5f, titleLeft + titleW, pillCy + pillH * 0.5f);
        if (glassMix > 0.02f) {
            drawGlassPill(canvas, tmpRect, pillH * 0.5f, glassMix, glassMat);
        }

        // Title bar glyph inside pill
        final float textBarW = titleW * 0.52f;
        final float textBarH = dp(4.5f);
        final float textBarX = lerp(tmpRect.left + dp(8), tmpRect.centerX() - textBarW * 0.5f, centerMix);
        fillPaint.setColor(withAlpha(colorPrimaryText, 0.85f));
        tmpRect2.set(textBarX, pillCy - textBarH * 0.5f, textBarX + textBarW, pillCy + textBarH * 0.5f);
        canvas.drawRoundRect(tmpRect2, textBarH * 0.5f, textBarH * 0.5f, fillPaint);

        // Local Premium star next to title
        if (localPrem > 0.03f) {
            drawMiniStar(canvas, tmpRect2.right + dp(6), pillCy, dp(3.5f) * localPrem,
                    withAlpha(colorAccent, localPrem));
        }

        // Ghost privacy indicator dot next to header in chat room (or subtle badge)
        if (ghostMix > 0.03f) {
            final float gx = rx - dp(10);
            final float gr = dp(4.5f) * (0.6f + 0.4f * ghostMix);
            fillPaint.setColor(withAlpha(colorAccent, ghostMix * 0.25f));
            canvas.drawCircle(gx, pillCy, gr + dp(2), fillPaint);
            fillPaint.setColor(withAlpha(colorAccent, ghostMix));
            canvas.drawCircle(gx, pillCy, gr * 0.65f, fillPaint);
        }

        // Plugins chip dot
        if (pluginsMix > 0.03f && sceneChat > 0.1f) {
            final float px = rx - dp(ghostMix > 0.1f ? 24 : 10);
            fillPaint.setColor(withAlpha(colorSuccess, pluginsMix * sceneChat));
            canvas.drawCircle(px, pillCy, dp(3.2f) * pluginsMix, fillPaint);
        }
    }

    private void drawChatListScene(Canvas canvas, RectF screen, float top, float sw, float sh,
                                   float alpha, float glassMix, float glassMat) {
        final float avatarNorm = val01(SetupWizardLogic.SP_AVATAR_CORNER);
        final float segMix = val01(SetupWizardLogic.SP_SEGMENT_CARDS);
        final float lineMix = val01(SetupWizardLogic.SP_DIVIDER_LINE);
        final float dockVis = val01(SetupWizardLogic.SP_DOCK_VISIBLE);
        final float dockFloat = val01(SetupWizardLogic.SP_DOCK_FLOAT);
        final float sqFab = val01(SetupWizardLogic.SP_SQUARE_FAB);

        final float dockH = dp(28);
        final float dockSpace = (dockH + dp(8) * dockFloat) * dockVis;
        final float listBottom = screen.bottom - dockSpace - dp(4);
        final float rowAvail = Math.max(dp(40), listBottom - top);
        final int rows = 3;
        final float gap = dp(4) * segMix;
        final float rowH = Math.min(dp(38), (rowAvail - gap * (rows - 1)) / rows);
        final float sidePad = dp(8);

        for (int i = 0; i < rows; i++) {
            final float ry = top + i * (rowH + gap);
            if (ry + rowH * 0.5f > listBottom) {
                break;
            }
            tmpRect.set(screen.left + sidePad * segMix, ry, screen.right - sidePad * segMix, ry + rowH);

            // Segmented card backdrop
            if (segMix > 0.02f) {
                final float cardR = dp(11) * segMix;
                fillPaint.setColor(withAlpha(colorCardBg, alpha * segMix));
                canvas.drawRoundRect(tmpRect, cardR, cardR, fillPaint);
            }

            // Hairline divider
            if (lineMix > 0.02f && i < rows - 1) {
                fillPaint.setColor(withAlpha(colorDivider, alpha * lineMix * (1f - segMix)));
                canvas.drawRect(
                        screen.left + dp(44), ry + rowH - dpf2(0.75f),
                        screen.right - dp(8), ry + rowH, fillPaint);
            }

            // Avatar with morphing corner radius (square -> squircle -> circle)
            final float avSize = Math.min(dp(24), rowH - dp(8));
            final float avLeft = screen.left + dp(10) + dp(4) * segMix;
            final float avTop = ry + (rowH - avSize) * 0.5f;
            final float avRadius = lerp(dp(4), avSize * 0.5f, avatarNorm);
            tmpRect2.set(avLeft, avTop, avLeft + avSize, avTop + avSize);
            int avColor = i == 0
                    ? colorAccent
                    : (i == 1 ? blendColor(colorAccent, 0xFF8B5CF6, 0.55f) : blendColor(colorAccent, 0xFF10B981, 0.55f));
            fillPaint.setColor(withAlpha(avColor, alpha * 0.88f));
            canvas.drawRoundRect(tmpRect2, avRadius, avRadius, fillPaint);

            // Title & preview lines
            final float tx = avLeft + avSize + dp(8);
            final float titleW = (sw - dp(68)) * (i == 0 ? 0.58f : (i == 1 ? 0.72f : 0.48f));
            final float subW = (sw - dp(68)) * (i == 0 ? 0.82f : (i == 1 ? 0.65f : 0.74f));
            fillPaint.setColor(withAlpha(colorPrimaryText, alpha * 0.78f));
            tmpRect2.set(tx, ry + rowH * 0.30f - dp(2.2f), tx + titleW, ry + rowH * 0.30f + dp(2.2f));
            canvas.drawRoundRect(tmpRect2, dp(2.2f), dp(2.2f), fillPaint);

            fillPaint.setColor(withAlpha(colorSecondaryText, alpha * 0.55f));
            tmpRect2.set(tx, ry + rowH * 0.66f - dp(1.8f), tx + subW, ry + rowH * 0.66f + dp(1.8f));
            canvas.drawRoundRect(tmpRect2, dp(1.8f), dp(1.8f), fillPaint);

            // Unread badge pill on row 0
            if (i == 0) {
                final float br = dp(5);
                fillPaint.setColor(withAlpha(colorAccent, alpha * 0.92f));
                canvas.drawCircle(screen.right - dp(16), ry + rowH * 0.5f, br, fillPaint);
            }
        }

        // Floating Action Button (morphs circle <-> squircle + lifts above dock)
        final float fabSize = dp(24);
        final float fabRight = screen.right - dp(10);
        final float fabBottom = screen.bottom - dockSpace - dp(8);
        tmpRect.set(fabRight - fabSize, fabBottom - fabSize, fabRight, fabBottom);
        final float fabR = lerp(fabSize * 0.5f, fabSize * 0.29f, sqFab);
        fillPaint.setColor(withAlpha(colorAccent, alpha * (glassMix > 0.5f ? 0.86f : 1f)));
        canvas.drawRoundRect(tmpRect, fabR, fabR, fillPaint);
        if (glassMix > 0.05f) {
            rimPaint.setStrokeWidth(dpf2(1.0f));
            rimPaint.setColor(withAlpha(colorGlassRim, alpha * glassMix * 0.75f));
            canvas.drawRoundRect(tmpRect, fabR, fabR, rimPaint);
        }
        // Plus glyph inside FAB
        strokePaint.setStrokeWidth(dpf2(1.5f));
        strokePaint.setColor(withAlpha(0xFFFFFFFF, alpha));
        final float fcx = tmpRect.centerX();
        final float fcy = tmpRect.centerY();
        canvas.drawLine(fcx - dp(4), fcy, fcx + dp(4), fcy, strokePaint);
        canvas.drawLine(fcx, fcy - dp(4), fcx, fcy + dp(4), strokePaint);

        // Bottom Navigation Bar (hidden / docked / floating Liquid Glass capsule)
        if (dockVis > 0.02f) {
            final float slideY = (dockH + dp(12)) * (1f - dockVis);
            final float insetX = dp(12) * dockFloat;
            final float insetBottom = dp(6) * dockFloat;
            final float barTop = screen.bottom - dockH - insetBottom + slideY;
            final float barBottom = screen.bottom - insetBottom + slideY;
            final float barR = (dockH * 0.5f) * dockFloat;
            tmpRect.set(screen.left + insetX, barTop, screen.right - insetX, barBottom);

            if (glassMix > 0.05f && dockFloat > 0.05f) {
                drawGlassPill(canvas, tmpRect, barR, alpha * dockVis * Math.max(glassMix, dockFloat * 0.7f), glassMat);
            } else {
                fillPaint.setColor(withAlpha(colorCardBg, alpha * dockVis));
                canvas.drawRoundRect(tmpRect, barR, barR, fillPaint);
                if (dockFloat < 0.5f) {
                    fillPaint.setColor(withAlpha(colorDivider, alpha * dockVis * (1f - dockFloat)));
                    canvas.drawRect(tmpRect.left, tmpRect.top, tmpRect.right, tmpRect.top + dpf2(0.8f), fillPaint);
                }
            }

            // 4 tab indicators with active pill highlight on tab 0
            final float tabW = tmpRect.width() / 4f;
            tmpRect2.set(tmpRect.left + dp(4), tmpRect.top + dp(3), tmpRect.left + tabW - dp(2), tmpRect.bottom - dp(3));
            fillPaint.setColor(withAlpha(colorAccent, alpha * dockVis * (0.18f + 0.12f * glassMix)));
            canvas.drawRoundRect(tmpRect2, tmpRect2.height() * 0.5f, tmpRect2.height() * 0.5f, fillPaint);
            for (int t = 0; t < 4; t++) {
                final float tcx = tmpRect.left + tabW * (t + 0.5f);
                final float tcy = tmpRect.centerY();
                fillPaint.setColor(withAlpha(t == 0 ? colorAccent : colorSecondaryText, alpha * dockVis * (t == 0 ? 0.95f : 0.6f)));
                canvas.drawCircle(tcx, tcy, dp(3.3f), fillPaint);
            }
        }
    }

    private void drawChatRoomScene(Canvas canvas, RectF screen, float top, float sw, float sh,
                                   float alpha, float glassMix, float glassMat) {
        final float deletedMix = val01(SetupWizardLogic.SP_DELETED_MIX);
        final float editedMix = val01(SetupWizardLogic.SP_EDITED_MIX);
        final float iosMenuMix = val01(SetupWizardLogic.SP_IOS_MENU_MIX);
        final float keepAttachMix = val01(SetupWizardLogic.SP_KEEP_ATTACH_MIX);
        final float aiSummaryMix = val01(SetupWizardLogic.SP_AI_SUMMARY_MIX);
        final float avatarNorm = val01(SetupWizardLogic.SP_AVATAR_CORNER);

        final float pad = dp(8);
        final float composerH = dp(24);
        final float composerTop = screen.bottom - composerH - dp(6);

        // Incoming bubble 1 (with optional translucent deleted style & badge)
        final float avSize = dp(18);
        final float avR = lerp(dp(3), avSize * 0.5f, avatarNorm);
        final float b1Top = top + dp(2);
        final float b1H = dp(24);
        final float b1W = sw * 0.62f;
        tmpRect2.set(screen.left + pad, b1Top + b1H - avSize, screen.left + pad + avSize, b1Top + b1H);
        fillPaint.setColor(withAlpha(colorAccent, alpha * 0.85f));
        canvas.drawRoundRect(tmpRect2, avR, avR, fillPaint);

        tmpRect.set(tmpRect2.right + dp(5), b1Top, tmpRect2.right + dp(5) + b1W, b1Top + b1H);
        final float b1Alpha = alpha * lerp(1f, 0.58f, deletedMix);
        fillPaint.setColor(withAlpha(colorBubbleIn, b1Alpha));
        canvas.drawRoundRect(tmpRect, dp(10), dp(10), fillPaint);
        fillPaint.setColor(withAlpha(colorPrimaryText, b1Alpha * 0.72f));
        tmpRect2.set(tmpRect.left + dp(8), tmpRect.top + dp(7), tmpRect.right - dp(18), tmpRect.top + dp(11));
        canvas.drawRoundRect(tmpRect2, dp(2), dp(2), fillPaint);
        fillPaint.setColor(withAlpha(colorSecondaryText, b1Alpha * 0.55f));
        tmpRect2.set(tmpRect.left + dp(8), tmpRect.top + dp(14), tmpRect.left + b1W * 0.55f, tmpRect.top + dp(17.5f));
        canvas.drawRoundRect(tmpRect2, dp(1.8f), dp(1.8f), fillPaint);

        if (deletedMix > 0.03f) {
            // Deleted badge pill in bottom-right of incoming bubble
            final float tagW = dp(20) * deletedMix;
            tmpRect2.set(tmpRect.right - tagW - dp(5), tmpRect.bottom - dp(9), tmpRect.right - dp(5), tmpRect.bottom - dp(3));
            fillPaint.setColor(withAlpha(colorDanger, alpha * deletedMix * 0.88f));
            canvas.drawRoundRect(tmpRect2, dp(3), dp(3), fillPaint);
        }

        // Free on-device AI summary chip expanding smoothly below incoming bubble
        float nextY = b1Top + b1H + dp(5);
        if (aiSummaryMix > 0.03f) {
            final float sumH = dp(18) * aiSummaryMix;
            final float sumLeft = screen.left + pad + avSize + dp(5);
            tmpRect.set(sumLeft, nextY, sumLeft + sw * 0.64f, nextY + sumH);
            fillPaint.setColor(withAlpha(colorAccent, alpha * aiSummaryMix * 0.16f));
            canvas.drawRoundRect(tmpRect, dp(8), dp(8), fillPaint);
            strokePaint.setStrokeWidth(dpf2(0.8f));
            strokePaint.setColor(withAlpha(colorAccent, alpha * aiSummaryMix * 0.45f));
            canvas.drawRoundRect(tmpRect, dp(8), dp(8), strokePaint);
            drawMiniStar(canvas, tmpRect.left + dp(9), tmpRect.centerY(), dp(3.2f) * aiSummaryMix,
                    withAlpha(colorAccent, alpha * aiSummaryMix));
            fillPaint.setColor(withAlpha(colorPrimaryText, alpha * aiSummaryMix * 0.72f));
            tmpRect2.set(tmpRect.left + dp(16), tmpRect.centerY() - dp(1.8f), tmpRect.right - dp(10), tmpRect.centerY() + dp(1.8f));
            canvas.drawRoundRect(tmpRect2, dp(1.8f), dp(1.8f), fillPaint);
            nextY += sumH + dp(5);
        }

        // Outgoing bubble 2 (with optional edit history pill)
        if (nextY + dp(20) < composerTop) {
            final float b2H = dp(22);
            final float b2W = sw * 0.56f;
            tmpRect.set(screen.right - pad - b2W, nextY, screen.right - pad, nextY + b2H);
            fillPaint.setColor(withAlpha(colorBubbleOut, alpha));
            canvas.drawRoundRect(tmpRect, dp(10), dp(10), fillPaint);
            fillPaint.setColor(withAlpha(colorPrimaryText, alpha * 0.82f));
            tmpRect2.set(tmpRect.left + dp(8), tmpRect.top + dp(6), tmpRect.right - dp(12), tmpRect.top + dp(10));
            canvas.drawRoundRect(tmpRect2, dp(2), dp(2), fillPaint);
            if (editedMix > 0.03f) {
                final float eW = dp(18) * editedMix;
                tmpRect2.set(tmpRect.right - eW - dp(6), tmpRect.bottom - dp(8), tmpRect.right - dp(6), tmpRect.bottom - dp(3));
                fillPaint.setColor(withAlpha(colorAccent, alpha * editedMix * 0.85f));
                canvas.drawRoundRect(tmpRect2, dp(2.5f), dp(2.5f), fillPaint);
            }
        }

        // Floating iOS glass message context menu pill (Step 5, hidden under M3)
        if (iosMenuMix > 0.03f) {
            final float mW = dp(74);
            final float mH = dp(34);
            final float mLeft = screen.left + dp(14);
            final float mTop = Math.min(composerTop - mH - dp(6), top + dp(26));
            canvas.save();
            final float s = 0.88f + 0.12f * iosMenuMix;
            canvas.scale(s, s, mLeft + mW * 0.5f, mTop + mH * 0.5f);
            tmpRect.set(mLeft, mTop, mLeft + mW, mTop + mH);
            drawGlassPill(canvas, tmpRect, dp(10), alpha * iosMenuMix, Math.max(glassMat, 0.5f));
            fillPaint.setColor(withAlpha(colorPrimaryText, alpha * iosMenuMix * 0.78f));
            for (int row = 0; row < 3; row++) {
                float ry = mTop + dp(7) + row * dp(9);
                tmpRect2.set(mLeft + dp(9), ry, mLeft + mW - dp(row == 1 ? 18 : 12), ry + dp(3));
                canvas.drawRoundRect(tmpRect2, dp(1.5f), dp(1.5f), fillPaint);
            }
            canvas.restore();
        }

        // Composer bar + split attach capsule (keepAttachMix)
        final float sendSize = composerH;
        final float attachSlotW = (sendSize + dp(4)) * keepAttachMix;
        final float sendLeft = screen.right - pad - sendSize;
        final float inputRight = sendLeft - dp(5) - attachSlotW;

        tmpRect.set(screen.left + pad, composerTop, Math.max(screen.left + pad + dp(40), inputRight), composerTop + composerH);
        if (glassMix > 0.05f) {
            drawGlassPill(canvas, tmpRect, composerH * 0.5f, alpha * glassMix, glassMat);
        } else {
            fillPaint.setColor(withAlpha(colorCardBg, alpha));
            canvas.drawRoundRect(tmpRect, composerH * 0.5f, composerH * 0.5f, fillPaint);
        }

        // Split attach pill sliding smoothly into composer row when keepAttachMix rises
        if (keepAttachMix > 0.03f) {
            final float aLeft = sendLeft - dp(4) - sendSize * keepAttachMix;
            tmpRect.set(aLeft, composerTop, aLeft + sendSize * keepAttachMix, composerTop + composerH);
            drawGlassPill(canvas, tmpRect, composerH * 0.5f, alpha * keepAttachMix, glassMat);
            fillPaint.setColor(withAlpha(colorSecondaryText, alpha * keepAttachMix * 0.85f));
            canvas.drawCircle(tmpRect.centerX(), tmpRect.centerY(), dp(3.2f) * keepAttachMix, fillPaint);
        }

        // Send button circle
        tmpRect.set(sendLeft, composerTop, sendLeft + sendSize, composerTop + composerH);
        fillPaint.setColor(withAlpha(colorAccent, alpha));
        canvas.drawRoundRect(tmpRect, sendSize * 0.5f, sendSize * 0.5f, fillPaint);
    }

    private void drawGlassPill(Canvas canvas, RectF rect, float radius, float alpha, float material) {
        final float a = GlassMorphMath.clamp01(alpha);
        if (a <= 0.01f) {
            return;
        }
        final float fillAlpha = lerp(0.58f, 0.84f, material) * a;
        fillPaint.setColor(withAlpha(colorGlassFill, fillAlpha));
        canvas.drawRoundRect(rect, radius, radius, fillPaint);

        rimPaint.setStrokeWidth(dpf2(0.9f + 0.4f * material));
        rimPaint.setColor(withAlpha(colorGlassRim, a * (0.45f + 0.35f * material)));
        canvas.drawRoundRect(rect, radius, radius, rimPaint);
    }

    private void drawSummaryBadge(Canvas canvas, RectF screen, float lift) {
        final float r = dp(10) * lift;
        final float cx = screen.right - dp(16);
        final float cy = screen.bottom - dp(16);
        fillPaint.setColor(withAlpha(colorSuccess, lift));
        canvas.drawCircle(cx, cy, r, fillPaint);
        strokePaint.setStrokeWidth(dpf2(1.8f));
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setColor(withAlpha(0xFFFFFFFF, lift));
        canvas.drawLine(cx - dp(3.5f) * lift, cy, cx - dp(1f) * lift, cy + dp(2.8f) * lift, strokePaint);
        canvas.drawLine(cx - dp(1f) * lift, cy + dp(2.8f) * lift, cx + dp(4f) * lift, cy - dp(2.8f) * lift, strokePaint);
    }

    private void drawMiniStar(Canvas canvas, float cx, float cy, float r, int color) {
        if (r <= 0.5f) {
            return;
        }
        starPath.rewind();
        starPath.moveTo(cx, cy - r);
        starPath.lineTo(cx + r * 0.35f, cy - r * 0.35f);
        starPath.lineTo(cx + r, cy);
        starPath.lineTo(cx + r * 0.35f, cy + r * 0.35f);
        starPath.lineTo(cx, cy + r);
        starPath.lineTo(cx - r * 0.35f, cy + r * 0.35f);
        starPath.lineTo(cx - r, cy);
        starPath.lineTo(cx - r * 0.35f, cy - r * 0.35f);
        starPath.close();
        accentPaint.setColor(color);
        canvas.drawPath(starPath, accentPaint);
    }

    private static int withAlpha(int color, float alpha) {
        return ColorUtils.setAlphaComponent(color, alphaInt(alpha));
    }

    private static int alphaInt(float alpha) {
        return Math.max(0, Math.min(255, Math.round(GlassMorphMath.clamp01(alpha) * 255f)));
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * GlassMorphMath.clamp01(t);
    }

    private static int blendColor(int c1, int c2, float ratio) {
        float t = GlassMorphMath.clamp01(ratio);
        float inv = 1f - t;
        int r = Math.round(Color.red(c1) * inv + Color.red(c2) * t);
        int g = Math.round(Color.green(c1) * inv + Color.green(c2) * t);
        int b = Math.round(Color.blue(c1) * inv + Color.blue(c2) * t);
        return Color.argb(255, r, g, b);
    }
}
