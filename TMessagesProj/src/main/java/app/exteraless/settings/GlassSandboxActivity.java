package app.exteraless.settings;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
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
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.SeekBarView;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.LiquidGlassEffect;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import org.telegram.utils.glass.source.GlassSourceBitmap;

import java.util.ArrayList;
import java.util.Locale;

import app.exteraless.appearance.LiquidGlassTuning;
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

    private BlurredBackgroundDrawableViewFactory factory;
    private GlassMorphScene headerScene, soloScene;
    private FrameLayout stage, backdrop, headerHost, soloHost;

    private ImageView menuBtn, searchBtn, downloadBtn, lockBtn, fabBtn;
    private GlassMorphTextView pulsePill;
    private TextView headerTabBtn, soloTabBtn, statusView;
    private TextCheckCell engineToggleCell, bridgeToggleCell;
    private TextSettingsCell presetCell;

    private boolean soloMode;
    private boolean legacyMode;
    private boolean bridgeAllowed = true;
    private int presetIndex;
    private LiquidGlassPreset currentPreset = LiquidGlassPreset.IOS_EXACT;
    private boolean pulseEdited;

    private boolean clusterVisible = true;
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
        stage.addView(headerHost, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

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
        soloHost.setVisibility(View.GONE);
        stage.addView(soloHost, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        headerScene = new GlassMorphScene(headerHost, factory, colors);
        soloScene = new GlassMorphScene(soloHost, factory, colors);

        menuBtn = makeGlassIcon(context, R.drawable.ic_ab_other);
        searchBtn = makeGlassIcon(context, R.drawable.msg_search);
        downloadBtn = makeGlassIcon(context, R.drawable.msg_download);
        lockBtn = makeGlassIcon(context, R.drawable.msg_secret);

        headerHost.addView(menuBtn, LayoutHelper.createFrame(44, 44, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 14, 0));
        headerHost.addView(searchBtn, LayoutHelper.createFrame(44, 44, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 68, 0));
        headerHost.addView(downloadBtn, LayoutHelper.createFrame(44, 44, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 122, 0));
        headerHost.addView(lockBtn, LayoutHelper.createFrame(44, 44, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 176, 0));

        headerScene.bind(menuBtn, -1f, GlassMorphScene.ROLE_MENU);
        headerScene.bind(searchBtn, -1f, GlassMorphScene.ROLE_HEADER);
        headerScene.bind(downloadBtn, -1f, GlassMorphScene.ROLE_HEADER);
        headerScene.bind(lockBtn, -1f, GlassMorphScene.ROLE_HEADER);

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
            soloScene.setLegacy(legacyMode);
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
            soloScene.setBridgeAllowed(bridgeAllowed);
            refreshStatusText();
        });
        controls.addView(bridgeToggleCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        presetCell = new TextSettingsCell(context, getResourceProvider());
        presetCell.setBackground(Theme.getSelectorDrawable(false));
        presetCell.setTextAndValue(getString(R.string.OEGlassSandboxPreset), currentPreset.name, true);
        presetCell.setOnClickListener(v -> cyclePreset());
        controls.addView(presetCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        timeScaleSlider = addSliderRow(context, controls, getString(R.string.OEGlassSandboxTimeScale),
                0.10f, 1.00f, 0.05f, timeScale, val -> String.format(Locale.US, "%.2fx", val), val -> {
                    timeScale = val;
                    headerScene.setTimeScale(val);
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
        if (soloScene != null) {
            soloScene.invalidateGlass();
        }
    }

    private void addSceneTabs(Context context, LinearLayout parent) {
        final LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(14), dp(12), dp(14), dp(4));

        headerTabBtn = makePillButton(context, getString(R.string.OEGlassSandboxSceneHeader), true);
        soloTabBtn = makePillButton(context, getString(R.string.OEGlassSandboxSceneSolo), false);

        headerTabBtn.setOnClickListener(v -> setSoloMode(false));
        soloTabBtn.setOnClickListener(v -> setSoloMode(true));

        row.addView(headerTabBtn, LayoutHelper.createLinear(0, 36, 1f, 0, 0, 6, 0));
        row.addView(soloTabBtn, LayoutHelper.createLinear(0, 36, 1f, 6, 0, 0, 0));
        parent.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    private void addActionButtons(Context context, LinearLayout parent) {
        final LinearLayout row1 = new LinearLayout(context);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setPadding(dp(14), dp(6), dp(14), dp(4));

        final TextView emergeBtn = makePillButton(context, getString(R.string.OEGlassSandboxActionEmerge), false);
        final TextView cascadeBtn = makePillButton(context, getString(R.string.OEGlassSandboxActionCascade), false);
        final TextView resetBtn = makePillButton(context, getString(R.string.OEGlassSandboxActionReset), false);
        emergeBtn.setOnClickListener(v -> {
            if (soloMode) {
                toggleSoloEmerge();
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
        valueView.setText(formatter.format(initial));
        header.addView(valueView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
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
                binding.value = v;
                valueView.setText(formatter.format(v));
                consumer.onValue(v);
            }
        });
        box.addView(seek, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 38));
        seek.post(() -> binding.setValue(binding.value));
        parent.addView(box, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return binding;
    }

    private void setSoloMode(boolean solo) {
        cancelPending();
        soloMode = solo;
        headerHost.setVisibility(solo ? View.GONE : View.VISIBLE);
        soloHost.setVisibility(solo ? View.VISIBLE : View.GONE);
        stylePillButton(headerTabBtn, !solo);
        stylePillButton(soloTabBtn, solo);
        stage.invalidate();
        refreshStatusText();
    }

    private void toggleClusterEmerge() {
        cancelPending();
        clusterVisible = !clusterVisible;
        materializeVisible = clusterVisible;
        if (clusterVisible) {
            headerScene.emerge(searchBtn, menuBtn, 0f);
            headerScene.emerge(downloadBtn, searchBtn, 0.028f);
            headerScene.emerge(lockBtn, downloadBtn, 0.056f);
        } else {
            headerScene.absorb(lockBtn, downloadBtn, 0f);
            headerScene.absorb(downloadBtn, searchBtn, 0.030f);
            headerScene.absorb(searchBtn, menuBtn, 0.060f);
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
        if (soloMode) {
            setSoloMode(false);
        }
        clusterVisible = !clusterVisible;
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
        if (soloMode) {
            soloVisible = !soloVisible;
            soloScene.materialize(fabBtn, soloVisible);
        } else {
            materializeVisible = !materializeVisible;
            headerScene.materialize(lockBtn, materializeVisible);
        }
    }

    private void runPulse() {
        cancelPending();
        if (soloMode) {
            pulseEdited = !pulseEdited;
            pulsePill.setText(getString(pulseEdited ? R.string.OEGlassSandboxPulseDone : R.string.OEGlassSandboxPulseEdit), !legacyMode);
            soloScene.pulse(pulsePill);
        } else {
            headerScene.pulse(menuBtn);
        }
    }

    private void resetSandbox() {
        cancelPending();
        legacyMode = false;
        bridgeAllowed = true;
        clusterVisible = true;
        soloVisible = true;
        materializeVisible = true;
        pulseEdited = false;
        timeScale = 1f;
        headerScene.setLegacy(false);
        soloScene.setLegacy(false);
        headerScene.setBridgeAllowed(true);
        soloScene.setBridgeAllowed(true);
        headerScene.setTimeScale(1f);
        soloScene.setTimeScale(1f);
        pulsePill.setTimeScale(1f);
        timeScaleSlider.setValue(1f);
        applyPreset(LiquidGlassPreset.IOS_EXACT, 0);
        updateEngineToggleCell();
        updateBridgeToggleState();
        pulsePill.setText(getString(R.string.OEGlassSandboxPulseEdit), false);
        headerScene.emerge(searchBtn, menuBtn, 0f);
        headerScene.emerge(downloadBtn, searchBtn, 0f);
        headerScene.emerge(lockBtn, downloadBtn, 0f);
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
    }

    private void recordDrawTiming(float ms) {
        lastDrawMs = ms;
        final GlassMorphScene active = soloMode ? soloScene : headerScene;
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
        final GlassMorphScene active = soloMode ? soloScene : headerScene;
        lastReportedMerging = active != null && active.isMerging();
        final String text;
        if (legacyMode) {
            text = getString(R.string.OEGlassSandboxStatusLegacy);
        } else if (!LiquidGlassTuning.motionEnabled()) {
            text = getString(R.string.OEGlassSandboxStatusMotionOff);
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            text = getString(R.string.OEGlassSandboxStatusLevelA);
        } else if (active != null && active.bridgeAvailable()) {
            text = LocaleController.formatString(R.string.OEGlassSandboxStatusLevelB, lastDrawMs)
                    + (lastReportedMerging ? " [merge]" : " [idle]");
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
