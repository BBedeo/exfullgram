package app.exteraless.settings;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.SeekBarView;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.LiquidGlassEffect;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import org.telegram.utils.glass.source.GlassSourceBitmap;

import java.util.ArrayList;
import java.util.Locale;

import app.exteraless.appearance.LiquidGlassTuning;
import app.exteraless.appearance.morph.GlassMorphMath;
import app.exteraless.appearance.morph.GlassMorphScene;
import app.exteraless.appearance.morph.GlassMorphTextView;
import app.exteraless.appearance.morph.LiquidGlassPreset;

/**
 * Interactive debug sandbox for the Liquid Glass morph engine: runs real AGSL merge shaders over a chat wallpaper +
 * fake message bubbles with presets, live parameter sliders, slow motion, and Legacy vs New Engine comparison.
 */
public class GlassSandboxActivity extends BaseFragment {

    private interface SliderConsumer {
        void onValue(float value);
    }

    private interface SliderFormatter {
        String format(float value);
    }

    private static final class SliderBinding {
        SeekBarView seekBar;
        TextView valueView;
        float min, max, step;
        SliderFormatter formatter;
        float value;

        void setValue(float newValue) {
            value = newValue;
            final float p = max > min ? (newValue - min) / (max - min) : 0f;
            seekBar.setProgress(Math.max(0f, Math.min(1f, p)), false);
            valueView.setText(formatter.format(newValue));
        }
    }

    private final GlassSourceBitmap glassSource = new GlassSourceBitmap();
    private final Matrix identityMatrix = new Matrix();
    private final ArrayList<Runnable> pendingCallbacks = new ArrayList<>();

    private Bitmap snapshot;
    private int snapshotW, snapshotH;
    private boolean backdropDirty = true;

    private static final int MODE_HEADER = 0, MODE_PAIR = 1, MODE_TOOLBAR = 2, MODE_SOLO = 3;
    private static final int TOOLBAR_SLOT_DP = 44;
    private static final int TOOLBAR_PITCH_DP = 46;
    private static final int TOOLBAR_OUTER_PAD_DP = 6;
    private static final int TOOLBAR_RIGHT_MARGIN_DP = 14;
    private static final int TOOLBAR_PAD_DP = 12;
    private static final int TOOLBAR_COLLAPSED_W_DP = TOOLBAR_SLOT_DP;
    private static final int TOOLBAR_EXPANDED_W_DP = TOOLBAR_OUTER_PAD_DP * 2 + TOOLBAR_SLOT_DP + 3 * TOOLBAR_PITCH_DP;

    private final RectF toolbarClipRect = new RectF();
    private final Path toolbarClipPath = new Path();
    private boolean toolbarClipValid;

    private BlurredBackgroundDrawableViewFactory factory;
    private GlassMorphScene headerScene, pairScene, soloScene;
    private FrameLayout stage, backdrop, headerHost, pairHost, toolbarHost, soloHost;

    private ImageView menuBtn, searchBtn, downloadBtn, lockBtn, pairMenuBtn, pairSearchBtn, toolbarMenuBtn, fabBtn;
    private final ImageView[] toolbarItems = new ImageView[3];
    private final float[] toolbarBlurs = {-1f, -1f, -1f};
    private final float[] toolbarSpring = {1f, 0f};
    private BlurredBackgroundDrawable toolbarGlass;
    private boolean toolbarExpanded = true;
    private boolean toolbarRunning;
    private long toolbarLastNanos;
    private float toolbarLegacyTime = -1f;
    private boolean toolbarLegacyIn;
    private final Choreographer.FrameCallback toolbarFrame = this::onToolbarFrame;

    private GlassMorphTextView pulsePill;
    private TextView headerTabBtn, pairTabBtn, toolbarTabBtn, soloTabBtn, statusView;
    private TextCheckCell engineToggleCell, bridgeToggleCell, forceMergeToggleCell;
    private TextSettingsCell presetCell;

    private int sceneMode = MODE_HEADER;
    private boolean legacyMode;
    private boolean bridgeAllowed = true;
    private boolean forceMergeZeroK;
    private int presetIndex;
    private LiquidGlassPreset currentPreset = LiquidGlassPreset.IOS_EXACT;
    private boolean pulseEdited;

    private boolean clusterVisible = true;
    private boolean pairVisible = true;
    private boolean soloVisible = true;
    private boolean materializeVisible = true;

    private float timeScale = 1f;
    private float stiffness = LiquidGlassPreset.IOS_EXACT.stiffness;
    private float damping = LiquidGlassPreset.IOS_EXACT.damping;
    private float smoothness = LiquidGlassPreset.IOS_EXACT.smoothness;
    private float matchScale = LiquidGlassPreset.IOS_EXACT.matchScale;
    private float band = LiquidGlassPreset.IOS_EXACT.band;
    private float refraction = LiquidGlassPreset.IOS_EXACT.refraction;
    private float specular = LiquidGlassPreset.IOS_EXACT.specular;
    private float tint = LiquidGlassPreset.IOS_EXACT.tint;
    private float chroma = LiquidGlassPreset.IOS_EXACT.chroma;
    private float blur = LiquidGlassPreset.IOS_EXACT.blur;

    private SliderBinding timeScaleSlider, stiffnessSlider, dampingSlider, smoothnessSlider, matchScaleSlider;
    private SliderBinding bandSlider, refractionSlider, specularSlider, tintSlider, chromaSlider, blurSlider;

    private float lastDrawMs;
    private boolean lastReportedMerging;
    private long lastStatusUpdateMs;
    private boolean statusScheduled;
    private final Runnable statusUpdater = this::refreshStatusText;

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(R.string.OEGeneralGlassSandbox));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        final BlurredBackgroundColorProvider colors = BlurredBackgroundProviderImpl.topPanelChatActivity(getResourceProvider());
        factory = new BlurredBackgroundDrawableViewFactory(glassSource);

        final LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundGray));
        fragmentView = root;

        stage = new FrameLayout(context) {
            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);
                final int w = right - left, h = bottom - top;
                if (w > 0 && h > 0 && (backdropDirty || w != snapshotW || h != snapshotH)) {
                    captureBackdrop(w, h);
                }
            }
        };
        stage.setClipChildren(false);
        stage.setClipToPadding(false);
        root.addView(stage, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 240));

        backdrop = createBackdrop(context);
        stage.addView(backdrop, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        headerHost = new FrameLayout(context) {
            @Override
            protected void dispatchDraw(@NonNull Canvas canvas) {
                final long t0 = System.nanoTime();
                if (headerScene != null) {
                    headerScene.draw(canvas);
                }
                recordDrawTiming((System.nanoTime() - t0) / 1e6f);
                super.dispatchDraw(canvas);
            }
        };
        headerHost.setClipChildren(false);
        headerHost.setClipToPadding(false);
        stage.addView(headerHost, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        pairHost = new FrameLayout(context) {
            @Override
            protected void dispatchDraw(@NonNull Canvas canvas) {
                final long t0 = System.nanoTime();
                if (pairScene != null) {
                    pairScene.draw(canvas);
                }
                recordDrawTiming((System.nanoTime() - t0) / 1e6f);
                super.dispatchDraw(canvas);
            }
        };
        pairHost.setClipChildren(false);
        pairHost.setClipToPadding(false);
        pairHost.setVisibility(View.GONE);
        stage.addView(pairHost, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        toolbarHost = new FrameLayout(context) {
            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);
                applyToolbarState();
            }

            @Override
            protected void dispatchDraw(@NonNull Canvas canvas) {
                final long t0 = System.nanoTime();
                drawToolbarGlass(canvas);
                recordDrawTiming((System.nanoTime() - t0) / 1e6f);
                super.dispatchDraw(canvas);
            }

            @Override
            protected boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
                if (child != toolbarMenuBtn && toolbarClipValid) {
                    final int save = canvas.save();
                    canvas.clipPath(toolbarClipPath);
                    final boolean more = super.drawChild(canvas, child, drawingTime);
                    canvas.restoreToCount(save);
                    return more;
                }
                return super.drawChild(canvas, child, drawingTime);
            }
        };
        toolbarHost.setClipChildren(false);
        toolbarHost.setClipToPadding(false);
        toolbarHost.setVisibility(View.GONE);
        toolbarHost.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull View v) {
            }

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {
                stopToolbarLoop();
            }
        });
        stage.addView(toolbarHost, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        soloHost = new FrameLayout(context) {
            @Override
            protected void dispatchDraw(@NonNull Canvas canvas) {
                final long t0 = System.nanoTime();
                if (soloScene != null) {
                    soloScene.draw(canvas);
                }
                recordDrawTiming((System.nanoTime() - t0) / 1e6f);
                super.dispatchDraw(canvas);
            }
        };
        soloHost.setClipChildren(false);
        soloHost.setClipToPadding(false);
        soloHost.setVisibility(View.GONE);
        stage.addView(soloHost, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        headerScene = new GlassMorphScene(headerHost, factory, colors);
        pairScene = new GlassMorphScene(pairHost, factory, colors);
        soloScene = new GlassMorphScene(soloHost, factory, colors);

        toolbarGlass = factory.create(toolbarHost, colors);
        toolbarGlass.setLiquidGlassEffectAllowed();
        toolbarGlass.setElasticPillLens(true);
        toolbarGlass.setPadding(dp(TOOLBAR_PAD_DP));
        toolbarGlass.setClipToOutline(true);
        toolbarGlass.setRadius(dp(TOOLBAR_SLOT_DP) * 0.5f);
        toolbarGlass.updateColors();

        menuBtn = makeGlassIcon(context, R.drawable.ic_ab_other);
        searchBtn = makeGlassIcon(context, R.drawable.msg_search);
        downloadBtn = makeGlassIcon(context, R.drawable.msg_download);
        lockBtn = makeGlassIcon(context, R.drawable.msg_secret);

        headerHost.addView(menuBtn, LayoutHelper.createFrame(44, 44, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 14, 0));
        headerHost.addView(searchBtn, LayoutHelper.createFrame(44, 44, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 68, 0));
        headerHost.addView(downloadBtn, LayoutHelper.createFrame(44, 44, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 122, 0));
        headerHost.addView(lockBtn, LayoutHelper.createFrame(44, 44, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 176, 0));
        menuBtn.bringToFront();

        headerScene.bind(menuBtn, -1f, GlassMorphScene.ROLE_MENU);
        headerScene.bind(searchBtn, -1f, GlassMorphScene.ROLE_HEADER);
        headerScene.bind(downloadBtn, -1f, GlassMorphScene.ROLE_HEADER);
        headerScene.bind(lockBtn, -1f, GlassMorphScene.ROLE_HEADER);
        attachPress(headerScene, menuBtn);
        attachPress(headerScene, searchBtn);
        attachPress(headerScene, downloadBtn);
        attachPress(headerScene, lockBtn);

        menuBtn.setOnClickListener(v -> toggleClusterEmerge());
        searchBtn.setOnClickListener(v -> {
            if (headerScene.isInteractive(v)) {
                headerScene.pulse(menuBtn);
            }
        });
        downloadBtn.setOnClickListener(v -> {
            if (headerScene.isInteractive(v)) {
                runCascade();
            }
        });
        lockBtn.setOnClickListener(v -> {
            if (headerScene.isInteractive(v)) {
                toggleMaterialize();
            }
        });

        pairMenuBtn = makeGlassIcon(context, R.drawable.ic_ab_other);
        pairSearchBtn = makeGlassIcon(context, R.drawable.msg_search);
        pairHost.addView(pairMenuBtn, LayoutHelper.createFrame(44, 44, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 14, 0));
        pairHost.addView(pairSearchBtn, LayoutHelper.createFrame(44, 44, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 68, 0));
        pairMenuBtn.bringToFront();
        pairScene.bind(pairMenuBtn, -1f, GlassMorphScene.ROLE_MENU);
        pairScene.bind(pairSearchBtn, -1f, GlassMorphScene.ROLE_HEADER);
        attachPress(pairScene, pairMenuBtn);
        attachPress(pairScene, pairSearchBtn);
        pairMenuBtn.setOnClickListener(v -> togglePairEmerge());
        pairSearchBtn.setOnClickListener(v -> {
            if (pairScene.isInteractive(v)) {
                pairScene.pulse(pairMenuBtn);
            }
        });

        toolbarMenuBtn = makeGlassIcon(context, R.drawable.ic_ab_other);
        toolbarItems[0] = makeGlassIcon(context, R.drawable.msg_search);
        toolbarItems[1] = makeGlassIcon(context, R.drawable.msg_download);
        toolbarItems[2] = makeGlassIcon(context, R.drawable.msg_secret);
        toolbarHost.addView(toolbarMenuBtn, LayoutHelper.createFrame(TOOLBAR_SLOT_DP, TOOLBAR_SLOT_DP,
                Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, TOOLBAR_RIGHT_MARGIN_DP, 0));
        for (int idx = 0; idx < toolbarItems.length; idx++) {
            final int rm = TOOLBAR_RIGHT_MARGIN_DP + TOOLBAR_OUTER_PAD_DP + (idx + 1) * TOOLBAR_PITCH_DP;
            toolbarHost.addView(toolbarItems[idx], LayoutHelper.createFrame(TOOLBAR_SLOT_DP, TOOLBAR_SLOT_DP,
                    Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, rm, 0));
        }
        toolbarMenuBtn.bringToFront();
        toolbarMenuBtn.setOnClickListener(v -> toggleToolbarExpand());
        for (ImageView item : toolbarItems) {
            item.setOnClickListener(v -> toggleToolbarExpand());
        }

        fabBtn = makeGlassIcon(context, R.drawable.msg_add);
        soloHost.addView(fabBtn, LayoutHelper.createFrame(56, 56, Gravity.RIGHT | Gravity.BOTTOM, 0, 0, 18, 22));

        pulsePill = new GlassMorphTextView(context);
        pulsePill.setTextColor(getThemedColor(Theme.key_glass_defaultIcon));
        pulsePill.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        pulsePill.setTypeface(AndroidUtilities.bold());
        pulsePill.setGravity(Gravity.CENTER);
        pulsePill.setMinWidth(dp(92));
        pulsePill.setPadding(dp(20), 0, dp(20), 0);
        pulsePill.setText(getString(R.string.OEGlassSandboxPulseEdit), false);
        soloHost.addView(pulsePill, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 44, Gravity.LEFT | Gravity.CENTER_VERTICAL, 20, 0, 0, 0));

        soloScene.bind(fabBtn, -1f, GlassMorphScene.ROLE_ENGINE);
        soloScene.bind(pulsePill, -1f, GlassMorphScene.ROLE_PILL);
        attachPress(soloScene, fabBtn);
        attachPress(soloScene, pulsePill);

        fabBtn.setOnClickListener(v -> {
            if (soloScene.isInteractive(v)) {
                runPulse();
            }
        });
        pulsePill.setOnClickListener(v -> runPulse());

        statusView = new TextView(context);
        statusView.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
        statusView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        statusView.setPadding(dp(16), dp(8), dp(16), dp(8));
        statusView.setSingleLine(true);
        statusView.setEllipsize(TextUtils.TruncateAt.END);
        root.addView(statusView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        refreshStatusText();

        final ScrollView scrollView = new ScrollView(context);
        scrollView.setClipToPadding(false);
        ViewCompat.setOnApplyWindowInsetsListener(scrollView, (v, insets) -> {
            final int navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
            v.setPadding(0, 0, 0, navBottom + dp(16));
            return insets;
        });
        root.addView(scrollView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        final LinearLayout controls = new LinearLayout(context);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
        scrollView.addView(controls, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        addSceneTabs(context, controls);
        addActionButtons(context, controls);

        engineToggleCell = new TextCheckCell(context, getResourceProvider());
        engineToggleCell.setBackground(Theme.getSelectorDrawable(false));
        updateEngineToggleCell();
        engineToggleCell.setOnClickListener(v -> {
            legacyMode = !legacyMode;
            headerScene.setLegacy(legacyMode);
            pairScene.setLegacy(legacyMode);
            soloScene.setLegacy(legacyMode);
            if (toolbarRunning) {
                stopToolbarLoop();
                toolbarLegacyTime = -1f;
                toolbarSpring[0] = toolbarExpanded ? 1f : 0f;
                toolbarSpring[1] = 0f;
                applyToolbarState();
                toolbarHost.invalidate();
            }
            updateEngineToggleCell();
            updateBridgeToggleState();
            refreshStatusText();
        });
        controls.addView(engineToggleCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        bridgeToggleCell = new TextCheckCell(context, getResourceProvider());
        bridgeToggleCell.setBackground(Theme.getSelectorDrawable(false));
        bridgeToggleCell.setTextAndCheck(getString(R.string.OEGlassSandboxBridge), bridgeAllowed, true);
        bridgeToggleCell.setOnClickListener(v -> {
            if (legacyMode) {
                return;
            }
            bridgeAllowed = !bridgeAllowed;
            bridgeToggleCell.setChecked(bridgeAllowed);
            headerScene.setBridgeAllowed(bridgeAllowed);
            pairScene.setBridgeAllowed(bridgeAllowed);
            soloScene.setBridgeAllowed(bridgeAllowed);
            refreshStatusText();
        });
        controls.addView(bridgeToggleCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        forceMergeToggleCell = new TextCheckCell(context, getResourceProvider());
        forceMergeToggleCell.setBackground(Theme.getSelectorDrawable(false));
        forceMergeToggleCell.setTextAndCheck(getString(R.string.OEGlassSandboxForceMerge), forceMergeZeroK, true);
        forceMergeToggleCell.setOnClickListener(v -> {
            if (legacyMode) {
                return;
            }
            forceMergeZeroK = !forceMergeZeroK;
            forceMergeToggleCell.setChecked(forceMergeZeroK);
            headerScene.setForceMergeZeroK(forceMergeZeroK);
            pairScene.setForceMergeZeroK(forceMergeZeroK);
            soloScene.setForceMergeZeroK(forceMergeZeroK);
            refreshStatusText();
        });
        controls.addView(forceMergeToggleCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        presetCell = new TextSettingsCell(context, getResourceProvider());
        presetCell.setBackground(Theme.getSelectorDrawable(false));
        presetCell.setTextAndValue(getString(R.string.OEGlassSandboxPreset), currentPreset.name, true);
        presetCell.setOnClickListener(v -> cyclePreset());
        controls.addView(presetCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        timeScaleSlider = addSliderRow(context, controls, getString(R.string.OEGlassSandboxTimeScale),
                0.10f, 1.00f, 0.05f, timeScale, val -> String.format(Locale.US, "%.2fx", val), val -> {
                    timeScale = val;
                    headerScene.setTimeScale(val);
                    pairScene.setTimeScale(val);
                    soloScene.setTimeScale(val);
                    pulsePill.setTimeScale(val);
                });
        stiffnessSlider = addSliderRow(context, controls, getString(R.string.OEGlassSandboxStiffness),
                80f, 600f, 1f, stiffness, val -> String.format(Locale.US, "%.0f", val), val -> {
                    stiffness = val;
                    applyCustomPreset();
                });
        dampingSlider = addSliderRow(context, controls, getString(R.string.OEGlassSandboxDamping),
                0.25f, 1.30f, 0.01f, damping, val -> String.format(Locale.US, "%.2f", val), val -> {
                    damping = val;
                    applyCustomPreset();
                });
        smoothnessSlider = addSliderRow(context, controls, getString(R.string.OEGlassSandboxSmoothness),
                0f, 44f, 0.5f, smoothness, val -> String.format(Locale.US, "%.1f dp", val), val -> {
                    smoothness = val;
                    applyCustomPreset();
                });
        matchScaleSlider = addSliderRow(context, controls, getString(R.string.OEGlassSandboxMatchScale),
                0.05f, 0.80f, 0.01f, matchScale, val -> String.format(Locale.US, "%.2f", val), val -> {
                    matchScale = val;
                    applyCustomPreset();
                });
        bandSlider = addSliderRow(context, controls, getString(R.string.OEGlassSandboxBand),
                0.30f, 2.20f, 0.02f, band, val -> String.format(Locale.US, "%.2f", val), val -> {
                    band = val;
                    applyCustomPreset();
                });
        refractionSlider = addSliderRow(context, controls, getString(R.string.OEGlassSandboxRefraction),
                0f, 2.50f, 0.05f, refraction, val -> String.format(Locale.US, "%.2f", val), val -> {
                    refraction = val;
                    applyCustomPreset();
                });
        specularSlider = addSliderRow(context, controls, getString(R.string.OEGlassSandboxSpecular),
                0f, 2.50f, 0.05f, specular, val -> String.format(Locale.US, "%.2f", val), val -> {
                    specular = val;
                    applyCustomPreset();
                });
        tintSlider = addSliderRow(context, controls, getString(R.string.OEGlassSandboxTint),
                0f, 2.50f, 0.05f, tint, val -> String.format(Locale.US, "%.2f", val), val -> {
                    tint = val;
                    applyCustomPreset();
                });
        chromaSlider = addSliderRow(context, controls, getString(R.string.OEGlassSandboxChroma),
                0f, 0.80f, 0.01f, chroma, val -> String.format(Locale.US, "%.2f", val), val -> {
                    chroma = val;
                    applyCustomPreset();
                });
        blurSlider = addSliderRow(context, controls, getString(R.string.OEGlassSandboxBlur),
                0f, 24f, 0.5f, blur, val -> String.format(Locale.US, "%.1f dp", val), val -> {
                    blur = val;
                    applyCustomPreset();
                });

        return fragmentView;
    }

    private FrameLayout createBackdrop(Context context) {
        final FrameLayout view = new FrameLayout(context) {
            private final Rect savedBounds = new Rect();
            private GradientDrawable fallbackBg;

            @Override
            protected void onDraw(@NonNull Canvas canvas) {
                super.onDraw(canvas);
                final int w = getWidth(), h = getHeight();
                if (w <= 0 || h <= 0) {
                    return;
                }
                final Drawable wp = Theme.getCachedWallpaper();
                if (wp != null) {
                    savedBounds.set(wp.getBounds());
                    final int iw = wp.getIntrinsicWidth(), ih = wp.getIntrinsicHeight();
                    if (iw > 0 && ih > 0) {
                        final float scale = Math.max((float) w / iw, (float) h / ih);
                        final int sw = Math.round(iw * scale), sh = Math.round(ih * scale);
                        final int left = (w - sw) / 2, top = (h - sh) / 2;
                        wp.setBounds(left, top, left + sw, top + sh);
                    } else {
                        wp.setBounds(0, 0, w, h);
                    }
                    wp.draw(canvas);
                    wp.setBounds(savedBounds);
                } else {
                    if (fallbackBg == null) {
                        final int[] colors = Theme.isCurrentThemeDark()
                                ? new int[]{0xFF192736, 0xFF283A4E, 0xFF1C2331}
                                : new int[]{0xFFD4E6D3, 0xFFBBD7E8, 0xFFE3D8EC};
                        fallbackBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
                    }
                    fallbackBg.setBounds(0, 0, w, h);
                    fallbackBg.draw(canvas);
                }
            }
        };
        view.setWillNotDraw(false);

        final TextView in1 = makeBubble(context, false, "iOS 27 GlassEffectContainer morph check");
        final TextView out1 = makeBubble(context, true, "Refraction & liquid bridge test over chat bubbles");
        final TextView in2 = makeBubble(context, false, "Tap buttons or sliders below to inspect curves");
        view.addView(in1, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP, 16, 22, 72, 0));
        view.addView(out1, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 72, 0, 16, 0));
        view.addView(in2, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.BOTTOM, 16, 0, 72, 20));
        return view;
    }

    private TextView makeBubble(Context context, boolean outgoing, String text) {
        final TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        tv.setTextColor(getThemedColor(outgoing ? Theme.key_chat_messageTextOut : Theme.key_chat_messageTextIn));
        tv.setPadding(dp(14), dp(8), dp(14), dp(8));
        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(getThemedColor(outgoing ? Theme.key_chat_outBubble : Theme.key_chat_inBubble));
        tv.setBackground(bg);
        return tv;
    }

    private static void attachPress(GlassMorphScene scene, View view) {
        final float slop = ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
        final float slopSq = slop * slop;
        final int[] activePointer = {MotionEvent.INVALID_POINTER_ID};
        final float[] downRaw = new float[2];
        final boolean[] tracking = new boolean[1];
        view.setOnTouchListener((v, e) -> {
            final int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                activePointer[0] = e.getPointerId(0);
                downRaw[0] = e.getRawX();
                downRaw[1] = e.getRawY();
                tracking[0] = true;
                scene.setPressed(v, true);
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (tracking[0]) {
                    final int idx = e.findPointerIndex(activePointer[0]);
                    if (idx < 0) {
                        tracking[0] = false;
                        activePointer[0] = MotionEvent.INVALID_POINTER_ID;
                        scene.setPressed(v, false);
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q || idx == 0) {
                        final float rx = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? e.getRawX(idx) : e.getRawX();
                        final float ry = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? e.getRawY(idx) : e.getRawY();
                        final float dx = rx - downRaw[0], dy = ry - downRaw[1];
                        if (dx * dx + dy * dy > slopSq) {
                            tracking[0] = false;
                            activePointer[0] = MotionEvent.INVALID_POINTER_ID;
                            scene.setPressed(v, false);
                        }
                    }
                }
            } else if (action == MotionEvent.ACTION_POINTER_UP) {
                if (tracking[0] && e.getPointerId(e.getActionIndex()) == activePointer[0]) {
                    tracking[0] = false;
                    activePointer[0] = MotionEvent.INVALID_POINTER_ID;
                    scene.setPressed(v, false);
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (tracking[0]) {
                    tracking[0] = false;
                    activePointer[0] = MotionEvent.INVALID_POINTER_ID;
                    scene.setPressed(v, false);
                }
            }
            return false;
        });
    }

    private void clearSandboxPress() {
        headerScene.setPressed(menuBtn, false);
        headerScene.setPressed(searchBtn, false);
        headerScene.setPressed(downloadBtn, false);
        headerScene.setPressed(lockBtn, false);
        pairScene.setPressed(pairMenuBtn, false);
        pairScene.setPressed(pairSearchBtn, false);
        soloScene.setPressed(fabBtn, false);
        soloScene.setPressed(pulsePill, false);
    }

    private ImageView makeGlassIcon(Context context, int resId) {
        final ImageView iv = new ImageView(context);
        iv.setScaleType(ImageView.ScaleType.CENTER);
        iv.setImageResource(resId);
        iv.setColorFilter(getThemedColor(Theme.key_glass_defaultIcon));
        return iv;
    }

    private void captureBackdrop(int w, int h) {
        backdropDirty = false;
        snapshotW = w;
        snapshotH = h;
        final Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        final Canvas c = new Canvas(bmp);
        backdrop.draw(c);
        final Bitmap prev = snapshot;
        snapshot = bmp;
        glassSource.setBitmap(bmp);
        identityMatrix.reset();
        glassSource.setMatrix(identityMatrix);
        if (prev != null && prev != bmp && !prev.isRecycled()) {
            prev.recycle();
        }
        if (factory != null) {
            factory.invalidateAllLinkedViews();
        }
        if (headerScene != null) {
            headerScene.invalidateGlass();
        }
        if (pairScene != null) {
            pairScene.invalidateGlass();
        }
        if (toolbarGlass != null) {
            toolbarGlass.invalidateDisplayList();
        }
        if (soloScene != null) {
            soloScene.invalidateGlass();
        }
    }

    private void addSceneTabs(Context context, LinearLayout parent) {
        final LinearLayout row1 = new LinearLayout(context);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setPadding(dp(14), dp(12), dp(14), dp(3));

        headerTabBtn = makePillButton(context, getString(R.string.OEGlassSandboxSceneHeader), true);
        pairTabBtn = makePillButton(context, getString(R.string.OEGlassSandboxScenePair), false);

        headerTabBtn.setOnClickListener(v -> setSceneMode(MODE_HEADER));
        pairTabBtn.setOnClickListener(v -> setSceneMode(MODE_PAIR));

        row1.addView(headerTabBtn, LayoutHelper.createLinear(0, 36, 1f, 0, 0, 6, 0));
        row1.addView(pairTabBtn, LayoutHelper.createLinear(0, 36, 1f, 6, 0, 0, 0));
        parent.addView(row1, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        final LinearLayout row2 = new LinearLayout(context);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setPadding(dp(14), dp(3), dp(14), dp(4));

        toolbarTabBtn = makePillButton(context, getString(R.string.OEGlassSandboxSceneToolbar), false);
        soloTabBtn = makePillButton(context, getString(R.string.OEGlassSandboxSceneSolo), false);

        toolbarTabBtn.setOnClickListener(v -> setSceneMode(MODE_TOOLBAR));
        soloTabBtn.setOnClickListener(v -> setSceneMode(MODE_SOLO));

        row2.addView(toolbarTabBtn, LayoutHelper.createLinear(0, 36, 1f, 0, 0, 6, 0));
        row2.addView(soloTabBtn, LayoutHelper.createLinear(0, 36, 1f, 6, 0, 0, 0));
        parent.addView(row2, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    private void addActionButtons(Context context, LinearLayout parent) {
        final LinearLayout row1 = new LinearLayout(context);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setPadding(dp(14), dp(6), dp(14), dp(4));

        final TextView emergeBtn = makePillButton(context, getString(R.string.OEGlassSandboxActionEmerge), false);
        final TextView cascadeBtn = makePillButton(context, getString(R.string.OEGlassSandboxActionCascade), false);
        final TextView resetBtn = makePillButton(context, getString(R.string.OEGlassSandboxActionReset), false);
        emergeBtn.setOnClickListener(v -> {
            if (sceneMode == MODE_SOLO) {
                toggleSoloEmerge();
            } else if (sceneMode == MODE_PAIR) {
                togglePairEmerge();
            } else if (sceneMode == MODE_TOOLBAR) {
                toggleToolbarExpand();
            } else {
                toggleClusterEmerge();
            }
        });
        cascadeBtn.setOnClickListener(v -> runCascade());
        resetBtn.setOnClickListener(v -> resetSandbox());

        row1.addView(emergeBtn, LayoutHelper.createLinear(0, 36, 1f, 0, 0, 4, 0));
        row1.addView(cascadeBtn, LayoutHelper.createLinear(0, 36, 1f, 4, 0, 4, 0));
        row1.addView(resetBtn, LayoutHelper.createLinear(0, 36, 1f, 4, 0, 0, 0));
        parent.addView(row1, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        final LinearLayout row2 = new LinearLayout(context);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setPadding(dp(14), dp(2), dp(14), dp(10));

        final TextView materializeBtn = makePillButton(context, getString(R.string.OEGlassSandboxActionMaterialize), false);
        final TextView pulseBtn = makePillButton(context, getString(R.string.OEGlassSandboxActionPulse), false);
        materializeBtn.setOnClickListener(v -> toggleMaterialize());
        pulseBtn.setOnClickListener(v -> runPulse());

        row2.addView(materializeBtn, LayoutHelper.createLinear(0, 36, 1f, 0, 0, 6, 0));
        row2.addView(pulseBtn, LayoutHelper.createLinear(0, 36, 1f, 6, 0, 0, 0));
        parent.addView(row2, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    private TextView makePillButton(Context context, String label, boolean selected) {
        final TextView btn = new TextView(context);
        btn.setText(label);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        btn.setTypeface(AndroidUtilities.bold());
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setPadding(dp(10), 0, dp(10), 0);
        stylePillButton(btn, selected);
        return btn;
    }

    private void stylePillButton(TextView btn, boolean selected) {
        final int accent = getThemedColor(Theme.key_windowBackgroundWhiteBlueText);
        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(18));
        if (selected) {
            bg.setColor(accent);
            btn.setTextColor(Color.WHITE);
        } else {
            bg.setColor(Color.argb(28, Color.red(accent), Color.green(accent), Color.blue(accent)));
            btn.setTextColor(accent);
        }
        btn.setBackground(bg);
    }

    private SliderBinding addSliderRow(Context context, LinearLayout parent, String title,
                                       float min, float max, float step, float initial,
                                       SliderFormatter formatter, SliderConsumer consumer) {
        final LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(8), dp(18), dp(4));

        final LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        final TextView titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        titleView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        header.addView(titleView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        final TextView valueView = new TextView(context);
        valueView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        valueView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        valueView.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        valueView.setSingleLine(true);
        valueView.setText(formatter.format(initial));
        header.addView(valueView, LayoutHelper.createLinear(68, LayoutHelper.WRAP_CONTENT));
        box.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        final SeekBarView seek = new SeekBarView(context, getResourceProvider());
        seek.setReportChanges(true);
        final SliderBinding binding = new SliderBinding();
        binding.seekBar = seek;
        binding.valueView = valueView;
        binding.min = min;
        binding.max = max;
        binding.step = step;
        binding.formatter = formatter;
        binding.value = initial;
        seek.setDelegate(new SeekBarView.SeekBarViewDelegate() {
            @Override
            public void onSeekBarDrag(boolean stop, float progress) {
                float v = min + (max - min) * Math.max(0f, Math.min(1f, progress));
                if (step > 0f) {
                    v = Math.round(v / step) * step;
                }
                v = Math.max(min, Math.min(max, v));
                if (Math.abs(v - binding.value) <= 1e-4f) {
                    return;
                }
                binding.value = v;
                final String formatted = formatter.format(v);
                if (!TextUtils.equals(valueView.getText(), formatted)) {
                    valueView.setText(formatted);
                }
                consumer.onValue(v);
            }
        });
        box.addView(seek, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 38));
        seek.post(() -> binding.setValue(binding.value));
        parent.addView(box, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return binding;
    }

    private void setSceneMode(int mode) {
        cancelPending();
        sceneMode = mode;
        headerHost.setVisibility(mode == MODE_HEADER ? View.VISIBLE : View.GONE);
        pairHost.setVisibility(mode == MODE_PAIR ? View.VISIBLE : View.GONE);
        toolbarHost.setVisibility(mode == MODE_TOOLBAR ? View.VISIBLE : View.GONE);
        soloHost.setVisibility(mode == MODE_SOLO ? View.VISIBLE : View.GONE);
        clearSandboxPress();
        stylePillButton(headerTabBtn, mode == MODE_HEADER);
        stylePillButton(pairTabBtn, mode == MODE_PAIR);
        stylePillButton(toolbarTabBtn, mode == MODE_TOOLBAR);
        stylePillButton(soloTabBtn, mode == MODE_SOLO);
        stage.invalidate();
        refreshStatusText();
    }

    private void toggleClusterEmerge() {
        cancelPending();
        clusterVisible = !headerScene.isClusterExpanded(menuBtn, searchBtn, downloadBtn, lockBtn);
        materializeVisible = clusterVisible;
        headerScene.fanCluster(menuBtn, clusterVisible, searchBtn, downloadBtn, lockBtn);
    }

    private void togglePairEmerge() {
        cancelPending();
        pairVisible = !pairVisible;
        if (pairVisible) {
            pairScene.emerge(pairSearchBtn, pairMenuBtn, 0f);
        } else {
            pairScene.absorb(pairSearchBtn, pairMenuBtn, 0f);
        }
    }

    private void toggleToolbarExpand() {
        cancelPending();
        toolbarExpanded = !toolbarExpanded;
        if (!LiquidGlassTuning.motionEnabled() || toolbarHost.getWidth() <= 0 || toolbarHost.getHeight() <= 0) {
            stopToolbarLoop();
            toolbarLegacyTime = -1f;
            toolbarSpring[0] = toolbarExpanded ? 1f : 0f;
            toolbarSpring[1] = 0f;
            applyToolbarState();
            toolbarHost.invalidate();
            return;
        }
        if (legacyMode) {
            toolbarLegacyIn = toolbarExpanded;
            toolbarLegacyTime = 0f;
        } else {
            toolbarLegacyTime = -1f;
        }
        if (toolbarExpanded) {
            for (ImageView item : toolbarItems) {
                item.setVisibility(View.VISIBLE);
            }
        }
        startToolbarLoop();
    }

    private void startToolbarLoop() {
        if (!toolbarRunning) {
            toolbarRunning = true;
            toolbarLastNanos = 0;
            Choreographer.getInstance().postFrameCallback(toolbarFrame);
        }
        toolbarHost.invalidate();
    }

    private void stopToolbarLoop() {
        toolbarRunning = false;
        Choreographer.getInstance().removeFrameCallback(toolbarFrame);
    }

    private void onToolbarFrame(long frameTimeNanos) {
        if (!toolbarRunning) {
            return;
        }
        float dt = toolbarLastNanos == 0 ? 1f / 120f : (frameTimeNanos - toolbarLastNanos) / 1e9f;
        toolbarLastNanos = frameTimeNanos;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            final float scale = ValueAnimator.getDurationScale();
            if (scale > 0f) {
                dt /= scale;
            }
        }
        dt = Math.max(0f, Math.min(dt, 1f / 30f)) * timeScale;
        final float target = toolbarExpanded ? 1f : 0f;
        final boolean moving;
        if (toolbarLegacyTime >= 0f) {
            toolbarLegacyTime += dt / 0.35f;
            final float t = Math.min(1f, toolbarLegacyTime);
            final float e = CubicBezierInterpolator.EASE_OUT_QUINT.getInterpolation(t);
            toolbarSpring[0] = toolbarLegacyIn ? e : 1f - e;
            toolbarSpring[1] = 0f;
            moving = t < 1f;
            if (!moving) {
                toolbarLegacyTime = -1f;
            }
        } else {
            GlassMorphMath.springStep(toolbarSpring, 0, target, currentPreset.stiffness, currentPreset.damping, dt);
            moving = !GlassMorphMath.atRest(toolbarSpring[0], toolbarSpring[1], target);
            if (!moving) {
                toolbarSpring[0] = target;
                toolbarSpring[1] = 0f;
            }
        }
        if (!moving) {
            toolbarRunning = false;
        }
        applyToolbarState();
        toolbarHost.invalidate();
        if (moving) {
            Choreographer.getInstance().postFrameCallback(toolbarFrame);
        }
    }

    private void applyToolbarState() {
        if (toolbarHost == null || toolbarHost.getWidth() <= 0) {
            return;
        }
        final float d = AndroidUtilities.density;
        final float collapsedW = dp(TOOLBAR_COLLAPSED_W_DP), expandedW = dp(TOOLBAR_EXPANDED_W_DP);
        final float curW = Math.max(collapsedW, GlassMorphMath.lerp(collapsedW, expandedW, toolbarSpring[0]));
        toolbarMenuBtn.setTranslationX(-dp(TOOLBAR_OUTER_PAD_DP) * GlassMorphMath.clamp01(toolbarSpring[0]));
        final boolean keepVisible = toolbarExpanded || toolbarRunning;
        for (int idx = 0; idx < toolbarItems.length; idx++) {
            final ImageView item = toolbarItems[idx];
            if (!keepVisible) {
                item.setVisibility(View.GONE);
                item.setAlpha(0f);
                item.setTranslationX(0f);
                item.setEnabled(false);
                item.setClickable(false);
                setToolbarItemBlur(idx, item, 0f);
                continue;
            }
            if (item.getVisibility() != View.VISIBLE) {
                item.setVisibility(View.VISIBLE);
            }
            final float centerFromR = TOOLBAR_OUTER_PAD_DP + TOOLBAR_SLOT_DP * 0.5f + (idx + 1) * TOOLBAR_PITCH_DP;
            final float revealStart = (centerFromR + 15f) * d;
            final float revealEnd = Math.min((centerFromR + 28f) * d, expandedW);
            final float localU = GlassMorphMath.clamp01((curW - revealStart) / Math.max(1f, revealEnd - revealStart));
            final float alpha = GlassMorphMath.smoothstep(0f, 1f, localU);
            final float sc = GlassMorphMath.lerp(0.85f, 1f, alpha);
            item.setAlpha(alpha);
            item.setScaleX(sc);
            item.setScaleY(sc);
            item.setTranslationX(0f);
            setToolbarItemBlur(idx, item,
                    alpha > 0.001f ? currentPreset.blur * 0.30f * d * (1f - alpha) : 0f);
            final boolean interactive = toolbarExpanded && alpha >= 0.65f;
            item.setEnabled(interactive);
            item.setClickable(interactive);
        }
    }

    private void setToolbarItemBlur(int idx, ImageView item, float radius) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return;
        }
        if (radius < 0.1f) {
            radius = 0f;
        }
        final float step = radius < 2f ? 0.05f : 0.2f;
        if (Math.abs(toolbarBlurs[idx] - radius) < step && (radius == 0f) == (toolbarBlurs[idx] == 0f)) {
            return;
        }
        toolbarBlurs[idx] = radius;
        item.setRenderEffect(radius == 0f ? null : RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL));
    }

    private void drawToolbarGlass(Canvas canvas) {
        if (toolbarGlass == null || toolbarHost.getWidth() <= 0 || toolbarHost.getHeight() <= 0) {
            toolbarClipValid = false;
            return;
        }
        final int pad = dp(TOOLBAR_PAD_DP);
        final float collapsedW = dp(TOOLBAR_COLLAPSED_W_DP), expandedW = dp(TOOLBAR_EXPANDED_W_DP);
        final float w = Math.max(collapsedW, GlassMorphMath.lerp(collapsedW, expandedW, toolbarSpring[0]));
        final float h = dp(TOOLBAR_SLOT_DP);
        final float r = toolbarHost.getWidth() - dp(TOOLBAR_RIGHT_MARGIN_DP);
        final float l = r - w;
        final float cy = toolbarHost.getHeight() * 0.5f;
        final float t = cy - h * 0.5f, b = cy + h * 0.5f;
        final float clipInset = dp(2);
        toolbarClipRect.set(l + clipInset, t, Math.max(l + clipInset, r - clipInset), b);
        toolbarClipPath.rewind();
        final float clipR = h * 0.5f;
        toolbarClipPath.addRoundRect(toolbarClipRect, clipR, clipR, Path.Direction.CW);
        toolbarClipValid = true;
        final int il = Math.round(l), it = Math.round(t);
        final int ir = Math.max(il + 1, Math.round(r)), ib = Math.max(it + 1, Math.round(b));
        final float bw = ir - il, bh = ib - it;
        final float sx = bw > 0f ? w / bw : 1f, sy = bh > 0f ? h / bh : 1f;
        final float dx = (l + r) * 0.5f - (il + ir) * 0.5f;
        final float dy = (t + b) * 0.5f - (it + ib) * 0.5f;
        toolbarGlass.setBounds(il - pad, it - pad, ir + pad, ib + pad);
        toolbarGlass.setAlpha(255);
        if (Math.abs(dx) > 1e-4f || Math.abs(dy) > 1e-4f || Math.abs(sx - 1f) > 1e-3f || Math.abs(sy - 1f) > 1e-3f) {
            canvas.save();
            canvas.translate(dx, dy);
            canvas.scale(sx, sy, (il + ir) * 0.5f, (it + ib) * 0.5f);
            toolbarGlass.draw(canvas);
            canvas.restore();
        } else {
            toolbarGlass.draw(canvas);
        }
    }

    private void toggleSoloEmerge() {
        cancelPending();
        soloVisible = !soloVisible;
        if (soloVisible) {
            soloScene.emerge(fabBtn, pulsePill, 0f);
        } else {
            soloScene.absorb(fabBtn, pulsePill, 0f);
        }
    }

    private void runCascade() {
        cancelPending();
        if (sceneMode != MODE_HEADER) {
            setSceneMode(MODE_HEADER);
        }
        clusterVisible = !headerScene.isClusterExpanded(menuBtn, searchBtn, downloadBtn, lockBtn);
        materializeVisible = clusterVisible;
        final boolean show = clusterVisible;
        if (show) {
            headerScene.emerge(searchBtn, menuBtn, 0f, true);
            headerScene.emerge(downloadBtn, searchBtn, 0.090f, true);
            headerScene.emerge(lockBtn, downloadBtn, 0.180f, true);
        } else {
            headerScene.absorb(lockBtn, downloadBtn, 0f, true);
            headerScene.absorb(downloadBtn, searchBtn, 0.180f, true);
            headerScene.absorb(searchBtn, menuBtn, 0.360f, true);
        }
    }

    private void toggleMaterialize() {
        cancelPending();
        if (sceneMode == MODE_SOLO) {
            soloVisible = !soloVisible;
            soloScene.materialize(fabBtn, soloVisible);
        } else {
            if (sceneMode != MODE_HEADER) {
                setSceneMode(MODE_HEADER);
            }
            materializeVisible = !materializeVisible;
            headerScene.materialize(lockBtn, materializeVisible);
        }
    }

    private void runPulse() {
        cancelPending();
        if (sceneMode == MODE_SOLO) {
            pulseEdited = !pulseEdited;
            pulsePill.setText(getString(pulseEdited ? R.string.OEGlassSandboxPulseDone : R.string.OEGlassSandboxPulseEdit), !legacyMode);
            soloScene.pulse(pulsePill);
        } else if (sceneMode == MODE_PAIR) {
            pairScene.pulse(pairMenuBtn);
        } else {
            if (sceneMode != MODE_HEADER) {
                setSceneMode(MODE_HEADER);
            }
            headerScene.pulse(menuBtn);
        }
    }

    private void resetSandbox() {
        cancelPending();
        clearSandboxPress();
        legacyMode = false;
        bridgeAllowed = true;
        forceMergeZeroK = false;
        clusterVisible = true;
        pairVisible = true;
        toolbarExpanded = true;
        soloVisible = true;
        materializeVisible = true;
        pulseEdited = false;
        timeScale = 1f;
        headerScene.setLegacy(false);
        pairScene.setLegacy(false);
        soloScene.setLegacy(false);
        headerScene.setBridgeAllowed(true);
        pairScene.setBridgeAllowed(true);
        soloScene.setBridgeAllowed(true);
        headerScene.setForceMergeZeroK(false);
        pairScene.setForceMergeZeroK(false);
        soloScene.setForceMergeZeroK(false);
        headerScene.setTimeScale(1f);
        pairScene.setTimeScale(1f);
        soloScene.setTimeScale(1f);
        pulsePill.setTimeScale(1f);
        timeScaleSlider.setValue(1f);
        applyPreset(LiquidGlassPreset.IOS_EXACT, 0);
        updateEngineToggleCell();
        updateBridgeToggleState();
        forceMergeToggleCell.setChecked(false);
        pulsePill.setText(getString(R.string.OEGlassSandboxPulseEdit), false);
        headerScene.emerge(searchBtn, menuBtn, 0f);
        headerScene.emerge(downloadBtn, menuBtn, 0f);
        headerScene.emerge(lockBtn, menuBtn, 0f);
        pairScene.emerge(pairSearchBtn, pairMenuBtn, 0f);
        stopToolbarLoop();
        toolbarLegacyTime = -1f;
        toolbarSpring[0] = 1f;
        toolbarSpring[1] = 0f;
        applyToolbarState();
        toolbarHost.invalidate();
        soloScene.emerge(fabBtn, pulsePill, 0f);
        refreshStatusText();
    }

    private void cyclePreset() {
        presetIndex = (presetIndex + 1) % LiquidGlassPreset.ALL.length;
        applyPreset(LiquidGlassPreset.ALL[presetIndex], presetIndex);
    }

    private void applyPreset(LiquidGlassPreset preset, int index) {
        presetIndex = index;
        currentPreset = preset;
        stiffness = preset.stiffness;
        damping = preset.damping;
        smoothness = preset.smoothness;
        matchScale = preset.matchScale;
        band = preset.band;
        refraction = preset.refraction;
        specular = preset.specular;
        tint = preset.tint;
        chroma = preset.chroma;
        blur = preset.blur;

        stiffnessSlider.setValue(stiffness);
        dampingSlider.setValue(damping);
        smoothnessSlider.setValue(smoothness);
        matchScaleSlider.setValue(matchScale);
        bandSlider.setValue(band);
        refractionSlider.setValue(refraction);
        specularSlider.setValue(specular);
        tintSlider.setValue(tint);
        chromaSlider.setValue(chroma);
        blurSlider.setValue(blur);

        presetCell.setTextAndValue(getString(R.string.OEGlassSandboxPreset), preset.name, true);
        headerScene.setPreset(preset);
        pairScene.setPreset(preset);
        soloScene.setPreset(preset);
        refreshStatusText();
    }

    private void applyCustomPreset() {
        currentPreset = new LiquidGlassPreset(
                getString(R.string.OEGlassSandboxPresetCustom),
                stiffness, damping, smoothness, matchScale,
                band, refraction, specular, tint, chroma, blur);
        presetCell.setTextAndValue(getString(R.string.OEGlassSandboxPreset), currentPreset.name, true);
        headerScene.setPreset(currentPreset);
        pairScene.setPreset(currentPreset);
        soloScene.setPreset(currentPreset);
        refreshStatusText();
    }

    private void updateEngineToggleCell() {
        engineToggleCell.setTextAndValueAndCheck(
                getString(R.string.OEGlassSandboxNewEngine),
                getString(legacyMode ? R.string.OEGlassSandboxLegacyInfo : R.string.OEGlassSandboxNewEngineInfo),
                !legacyMode, false, true);
    }

    private void updateBridgeToggleState() {
        bridgeToggleCell.setEnabled(!legacyMode, null);
        forceMergeToggleCell.setEnabled(!legacyMode, null);
    }

    @Nullable
    private GlassMorphScene activeScene() {
        switch (sceneMode) {
            case MODE_PAIR:
                return pairScene;
            case MODE_TOOLBAR:
                return null;
            case MODE_SOLO:
                return soloScene;
            default:
                return headerScene;
        }
    }

    private void recordDrawTiming(float ms) {
        lastDrawMs = ms;
        final GlassMorphScene active = activeScene();
        final boolean nowMerging = active != null && active.isMerging();
        final long now = SystemClock.uptimeMillis();
        if (nowMerging != lastReportedMerging && statusView != null && !statusScheduled) {
            statusScheduled = true;
            statusView.post(statusUpdater);
        } else if (!statusScheduled && now - lastStatusUpdateMs >= 120L && statusView != null) {
            statusScheduled = true;
            statusView.postDelayed(statusUpdater, 120L);
        }
    }

    private void refreshStatusText() {
        statusScheduled = false;
        lastStatusUpdateMs = SystemClock.uptimeMillis();
        if (statusView == null) {
            return;
        }
        final GlassMorphScene active = activeScene();
        lastReportedMerging = active != null && active.isMerging();
        final String text;
        if (legacyMode) {
            text = getString(R.string.OEGlassSandboxStatusLegacy);
        } else if (!LiquidGlassTuning.motionEnabled()) {
            text = getString(R.string.OEGlassSandboxStatusMotionOff);
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            text = getString(R.string.OEGlassSandboxStatusLevelA);
        } else if (sceneMode == MODE_TOOLBAR) {
            text = LocaleController.formatString(R.string.OEGlassSandboxStatusLevelB, lastDrawMs) + " [pill]";
        } else if (active != null && active.bridgeAvailable()) {
            final String tag = (active.isForceMergeZeroK() && lastReportedMerging)
                    ? " [merge k=0]"
                    : (lastReportedMerging ? " [merge]" : " [idle]");
            text = LocaleController.formatString(R.string.OEGlassSandboxStatusLevelB, lastDrawMs) + tag;
        } else {
            String suffix = "";
            if (bridgeAllowed) {
                if (!LiquidGlassEffect.engineActive()) {
                    suffix = " (engine=0)";
                } else {
                    final String err = LiquidGlassEffect.mergeFailureReason();
                    if (err != null) {
                        suffix = " (" + err.substring(0, Math.min(err.length(), 48)) + ")";
                    }
                }
            }
            text = LocaleController.formatString(R.string.OEGlassSandboxStatusBridgeOff, lastDrawMs) + suffix;
        }
        if (!TextUtils.equals(statusView.getText(), text)) {
            statusView.setText(text);
        }
    }

    private void postDelayed(Runnable action, long delayMs) {
        final Runnable wrapped = new Runnable() {
            @Override
            public void run() {
                pendingCallbacks.remove(this);
                action.run();
            }
        };
        pendingCallbacks.add(wrapped);
        AndroidUtilities.runOnUIThread(wrapped, delayMs);
    }

    private void cancelPending() {
        for (int i = 0; i < pendingCallbacks.size(); i++) {
            AndroidUtilities.cancelRunOnUIThread(pendingCallbacks.get(i));
        }
        pendingCallbacks.clear();
    }

    @Override
    public void onFragmentDestroy() {
        cancelPending();
        stopToolbarLoop();
        if (statusView != null) {
            statusView.removeCallbacks(statusUpdater);
        }
        glassSource.setBitmap(null);
        if (snapshot != null && !snapshot.isRecycled()) {
            snapshot.recycle();
            snapshot = null;
        }
        super.onFragmentDestroy();
    }
}
