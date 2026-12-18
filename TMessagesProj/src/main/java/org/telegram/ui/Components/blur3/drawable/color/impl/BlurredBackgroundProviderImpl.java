package org.telegram.ui.Components.blur3.drawable.color.impl;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Color;
import android.os.Build;

import androidx.core.graphics.ColorUtils;
import androidx.core.math.MathUtils;

import org.telegram.messenger.LiteMode;
import app.exteraless.appearance.LiquidGlassTuning;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProvider;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProviderBuilder;

public class BlurredBackgroundProviderImpl {
    /**
     * Opaque Material Design 3 tonal surface container blended over the active theme surface.
     * Role: 0 = surfaceContainerLow, 1 = surfaceContainer, 2 = surfaceContainerHigh.
     */
    private static int m3Surface(Theme.ResourcesProvider r, boolean isDark, int role) {
        if (role == 0) {
            return app.exteraless.appearance.M3SurfaceHelper.getMenuSurfaceColor(r);
        } else if (role == 2) {
            return app.exteraless.appearance.M3SurfaceHelper.getSearchBarColor(r);
        } else if (role == 3) {
            return app.exteraless.appearance.M3SurfaceHelper.getTopBarColor(r, true);
        }
        return app.exteraless.appearance.M3SurfaceHelper.getNavBarColor(r);
    }

    private static int m3OutlineVariant(Theme.ResourcesProvider r, boolean isDark) {
        return app.exteraless.appearance.M3SurfaceHelper.getOutlineVariantColor(r);
    }

    public static BlurredBackgroundProvider mainTabs(Theme.ResourcesProvider resourcesProvider) {
        final BlurredBackgroundProviderBuilder builder = new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> {
                final int colorBg = Theme.getColor(Theme.key_windowBackgroundWhite, r);
                final int colorTarget = Theme.getColor(Theme.key_glass_targetMainTabs, r);
                if (isHeaderLiquidShaderActive(r)) {
                    final float alpha = LiquidGlassTuning.tintAlpha(isDark, isDark ? 0.16f : 0.28f);
                    final int crystalTarget = isDark
                        ? 0xFF1C1D20
                        : ColorUtils.blendARGB(colorTarget, 0xFFFFFFFF, 0.82f);
                    return ColorUtils.setAlphaComponent(crystalTarget,
                        MathUtils.clamp(Math.round(255f * alpha), isDark ? 18 : 28, isDark ? 95 : 135));
                }
                if (!checkBlurEnabled(r) || app.exteraless.appearance.MainTabsUiHelper.isMaterial3NavigationBar()) {
                    return m3Surface(r, isDark, 1);
                }
                final float alpha = LiquidGlassTuning.tintAlpha(isDark, LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS) ? 0.85f : 0.76f);
                return solveSrcColor(colorBg, colorTarget, alpha);
            })
            .setShadowColor(0x20000000, 0x24000000)
            .setShadowLayer(dpf2(2.667f), 0, dpf2(0.85f));
        return app.exteraless.appearance.MainTabsUiHelper.applyBackgroundStroke(builder)
            .build();
    }

    public static BlurredBackgroundProvider topPanel(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> {
                final int colorBg = Theme.getColor(Theme.key_windowBackgroundWhite, r);
                final int colorTarget = Theme.getColor(Theme.key_glass_targetMainTopPanel, r);
                if (isHeaderLiquidShaderActive(r)) {
                    final float alpha = LiquidGlassTuning.tintAlpha(isDark, isDark ? 0.16f : 0.28f);
                    final int crystalTarget = isDark
                        ? 0xFF1C1D20
                        : ColorUtils.blendARGB(colorTarget, 0xFFFFFFFF, 0.82f);
                    return ColorUtils.setAlphaComponent(crystalTarget,
                        MathUtils.clamp(Math.round(255f * alpha), isDark ? 18 : 28, isDark ? 95 : 135));
                }
                if (!checkBlurEnabled(r)) {
                    return m3Surface(r, isDark, 1);
                }
                final float alpha = LiquidGlassTuning.tintAlpha(isDark, LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS) ? 0.85f : 0.76f);
                return solveSrcColor(colorBg, colorTarget, alpha);
            })
            .setStrokeColorTop(0x11000000, 0)
            .setStrokeColorBottom(0x20000000, 0)
            .setStrokeColorFull(BlurredBackgroundProviderImpl::m3OutlineVariant)
            .setShadowColor(0x20000000, 0x24000000)
            .setShadowLayer(dpf2(2.667f), 0, dpf2(0.85f))
            .setStrokeWidth(dpf2(0.4f), dpf2(0.4f))
            .build();
    }

    private static boolean isHeaderLiquidShaderActive(Theme.ResourcesProvider r) {
        return Build.VERSION.SDK_INT >= 33
            && checkBlurEnabled(r)
            && (LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS) || LiquidGlassTuning.isActive());
    }

    public static BlurredBackgroundProvider dialogsHeaderGlass(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> {
                final int colorTarget = Theme.getColor(Theme.key_glass_targetMainTopPanel, r);
                if (!checkBlurEnabled(r)) {
                    return m3Surface(r, isDark, 1);
                }
                if (isHeaderLiquidShaderActive(r)) {
                    // Crystal-clear floating lens tint: keep the core highly transparent so
                    // scrolling avatars visibly refract through the capsule while preserving contrast.
                    final float baseAlpha = isDark ? 0.14f : 0.22f;
                    final float alpha = LiquidGlassTuning.tintAlphaHeader(isDark, baseAlpha);
                    final int crystalTarget = isDark
                        ? ColorUtils.blendARGB(colorTarget, 0xFFE6ECF2, 0.14f)
                        : ColorUtils.blendARGB(colorTarget, 0xFFFFFFFF, 0.86f);
                    final int a = MathUtils.clamp(Math.round(255f * alpha), isDark ? 18 : 22, isDark ? 84 : 118);
                    return ColorUtils.setAlphaComponent(crystalTarget, a);
                }
                final float fallbackAlpha = LiquidGlassTuning.tintAlpha(isDark, isDark ? 0.56f : 0.68f);
                final int frostedTarget = isDark ? colorTarget : ColorUtils.blendARGB(colorTarget, 0xFFFFFFFF, 0.82f);
                return ColorUtils.setAlphaComponent(frostedTarget,
                    MathUtils.clamp(Math.round(255f * fallbackAlpha), isDark ? 64 : 90, 220));
            })
            .setStrokeColorTop((r, isDark) -> {
                if (isHeaderLiquidShaderActive(r)) {
                    // In dark liquid glass mode let the AGSL Fresnel catchlights handle the rim cleanly.
                    return isDark ? 0 : 0x0D000000;
                }
                return isDark ? 0 : 0x14000000;
            })
            .setStrokeColorBottom((r, isDark) -> {
                if (isHeaderLiquidShaderActive(r)) {
                    return isDark ? 0 : 0x16000000;
                }
                return isDark ? 0 : 0x1E000000;
            })
            .setStrokeColorFull(BlurredBackgroundProviderImpl::m3OutlineVariant)
            .setShadowColor(0x20000000, 0x26000000)
            .setShadowLayer(dpf2(4.0f), 0, dpf2(1.1f))
            .setStrokeWidth(dpf2(0.45f), dpf2(0.45f))
            .build();
    }

    /** Opaque M3 search pill ({@code surfaceContainerHigh}) when blur is disabled, crystal glass otherwise. */
    public static BlurredBackgroundProvider dialogsSearchGlass(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> {
                final int colorTarget = Theme.getColor(Theme.key_glass_targetMainTopPanel, r);
                if (!checkBlurEnabled(r)) {
                    return m3Surface(r, isDark, 2);
                }
                if (isHeaderLiquidShaderActive(r)) {
                    final float baseAlpha = isDark ? 0.14f : 0.22f;
                    final float alpha = LiquidGlassTuning.tintAlphaHeader(isDark, baseAlpha);
                    final int crystalTarget = isDark
                        ? ColorUtils.blendARGB(colorTarget, 0xFFE6ECF2, 0.14f)
                        : ColorUtils.blendARGB(colorTarget, 0xFFFFFFFF, 0.86f);
                    final int a = MathUtils.clamp(Math.round(255f * alpha), isDark ? 18 : 22, isDark ? 84 : 118);
                    return ColorUtils.setAlphaComponent(crystalTarget, a);
                }
                final float fallbackAlpha = LiquidGlassTuning.tintAlpha(isDark, isDark ? 0.56f : 0.68f);
                final int frostedTarget = isDark ? colorTarget : ColorUtils.blendARGB(colorTarget, 0xFFFFFFFF, 0.82f);
                return ColorUtils.setAlphaComponent(frostedTarget,
                    MathUtils.clamp(Math.round(255f * fallbackAlpha), isDark ? 64 : 90, 220));
            })
            .setStrokeColorTop((r, isDark) -> isHeaderLiquidShaderActive(r) ? (isDark ? 0 : 0x0D000000) : (isDark ? 0 : 0x14000000))
            .setStrokeColorBottom((r, isDark) -> isHeaderLiquidShaderActive(r) ? (isDark ? 0 : 0x16000000) : (isDark ? 0 : 0x1E000000))
            .setStrokeColorFull(BlurredBackgroundProviderImpl::m3OutlineVariant)
            .setShadowColor(0x20000000, 0x26000000)
            .setShadowLayer(dpf2(4.0f), 0, dpf2(1.1f))
            .setStrokeWidth(dpf2(0.45f), dpf2(0.45f))
            .build();
    }

    public static BlurredBackgroundProvider dialogsMenuGlass(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> {
                final int colorSubmenu = Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, r);
                if (!checkBlurEnabled(r)) {
                    return m3Surface(r, isDark, 0);
                }
                final boolean crystalMenu = isHeaderLiquidShaderActive(r);
                if (crystalMenu) {
                    final float alpha = LiquidGlassTuning.tintAlphaMenu(isDark, isDark ? 0.22f : 0.30f);
                    final int tinted = isDark
                        ? 0xFF1C1D20
                        : ColorUtils.blendARGB(colorSubmenu, 0xFFFFFFFF, 0.78f);
                    return ColorUtils.setAlphaComponent(tinted, MathUtils.clamp(Math.round(255f * alpha), isDark ? 24 : 34, isDark ? 115 : 145));
                }
                final float baseAlpha = LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS) ? 0.72f : 0.80f;
                final float alpha = LiquidGlassTuning.tintAlphaMenu(isDark, baseAlpha);
                final int tinted = isDark
                    ? ColorUtils.blendARGB(colorSubmenu, 0xFF1A232E, 0.25f)
                    : ColorUtils.blendARGB(colorSubmenu, 0xFFFFFFFF, 0.65f);
                return ColorUtils.setAlphaComponent(tinted, MathUtils.clamp(Math.round(255f * alpha), 90, 235));
            })
            .setStrokeColorTop(0x16000000, 0)
            .setStrokeColorBottom(0x20000000, 0)
            .setStrokeColorFull(BlurredBackgroundProviderImpl::m3OutlineVariant)
            .setShadowColor(0x2A000000, 0x38000000)
            .setShadowLayer(dpf2(9.0f), 0, dpf2(2.6f))
            .setStrokeWidth(dpf2(0.55f), dpf2(0.45f))
            .build();
    }

    public static BlurredBackgroundProvider tabsPanelNoShadow(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) ->
                Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhite, r),
                        LiquidGlassTuning.tintAlpha(isDark, 0.88f)))
            .setStrokeColorTop(0, 0)
            .setStrokeColorBottom(0, 0)
            .setShadowColor(0, 0)
            .build();
    }

    public static BlurredBackgroundProvider emojiViewButton(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> {
                    if (!LiteMode.isEnabled(LiteMode.FLAG_CHAT_BLUR) && !LiquidGlassTuning.isActive()) {
                        return ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_windowBackgroundWhite, r), 255);
                    }

                    final float alpha = LiquidGlassTuning.tintAlpha(isDark, LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS) ? 0.85f : 0.76f);
                    final int colorBg = Theme.getColor(Theme.key_windowBackgroundWhite, r);
                    return Theme.multAlpha(colorBg, alpha);
                })
                .setStrokeColorTop(0xFFFFFFFF, 0)
                .setStrokeColorBottom(0xFFFFFFFF, 0)
                .setShadowColor(0x40000000, 0)
                .setShadowLayer(dpf2(11 / 3f), 0, dpf2(2 / 3f))
                .setStrokeWidth(dpf2(0.5f), dpf2(0.5f))
                .build();
    }

    public static BlurredBackgroundProvider counterMini(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> {
                    final float alpha = 0.075f;
                    final int colorBg = Color.BLACK;
                    return Theme.multAlpha(colorBg, alpha);
                })
                .setStrokeColorTop(0x60FFFFFF, 0)
                .setStrokeColorBottom(0x24000000, 0x24000000)
                .setShadowColor(0, 0)
                .setShadowLayer(0, 0, 0)
                .setStrokeWidth(dpf2(0.43f), dpf2(0.43f))
                .build();
    }

    public static BlurredBackgroundProvider messageMenuReactionsBackground(Theme.ResourcesProvider resourcesProvider) {
        return messageMenuBackground(resourcesProvider);
    }

    public static BlurredBackgroundProvider messageMenuBackground(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> {
                    if (!LiteMode.isEnabled(LiteMode.FLAG_CHAT_BLUR) && !LiquidGlassTuning.isActive()) {
                        return m3Surface(r, isDark, 0);
                    }
                    if (isHeaderLiquidShaderActive(r)) {
                        final int colorSubmenu = Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, r);
                        final float alpha = LiquidGlassTuning.tintAlphaMenu(isDark, isDark ? 0.24f : 0.32f);
                        final int tinted = isDark
                            ? 0xFF1C1D20
                            : ColorUtils.blendARGB(colorSubmenu, 0xFFFFFFFF, 0.78f);
                        return ColorUtils.setAlphaComponent(tinted, MathUtils.clamp(Math.round(255f * alpha), isDark ? 26 : 34, isDark ? 120 : 145));
                    }
                    return Theme.multAlpha(Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground),
                            LiquidGlassTuning.tintAlphaMenu(isDark, isDark ? 0.85f : 0.825f));
                })
                .setStrokeColorTop(0x44FFFFFF, 0)
                .setStrokeColorBottom(0x22FFFFFF, 0)
                .setStrokeColorFull(BlurredBackgroundProviderImpl::m3OutlineVariant)
                .setShadowColor(0x38000000, 0)
                .setShadowLayer(dpf2(3.5f), 0, 0)
                .setStrokeWidth(dpf2(2 / 3f), dpf2(2 / 3f))
                .build();
    }

    public static BlurredBackgroundProvider scrimMenuBackground(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> {
                final int colorSubmenu = Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, r);
                if (!checkBlurEnabled(r)) {
                    return m3Surface(r, isDark, 0);
                }
                if (isHeaderLiquidShaderActive(r)) {
                    final float alpha = LiquidGlassTuning.tintAlphaMenu(isDark, isDark ? 0.24f : 0.32f);
                    final int tinted = isDark
                        ? 0xFF1C1D20
                        : ColorUtils.blendARGB(colorSubmenu, 0xFFFFFFFF, 0.78f);
                    return ColorUtils.setAlphaComponent(tinted, MathUtils.clamp(Math.round(255f * alpha), isDark ? 26 : 34, isDark ? 120 : 145));
                }
                return Theme.multAlpha(colorSubmenu, isDark ? 0.85f : 0.825f);
            })
            .setStrokeColorTop(0x44FFFFFF, 0)
            .setStrokeColorBottom(0x22FFFFFF, 0)
            .setStrokeColorFull(BlurredBackgroundProviderImpl::m3OutlineVariant)
            .setShadowColor(0x26000000, 0)
            .setShadowLayer(dpf2(4f), 0, 0)
            .setStrokeWidth(dpf2(2 / 3f), dpf2(2 / 3f))
            .build();
    }

    public static BlurredBackgroundProvider attachMenuSearch(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> {
                    final float alpha = LiquidGlassTuning.tintAlpha(isDark, LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS) ? 0.85f : 0.76f);
                    final int colorBg = Theme.getColor(Theme.key_windowBackgroundWhite, r);
                    return Theme.multAlpha(colorBg, alpha);
                })
                .setStrokeColorTop(0x17000000, 0)
                .setStrokeColorBottom(0x17000000, 0)
                .setShadowColor(0x11000000, 0x20000000)
                .setShadowLayer(dpf2(2), 0, dpf2(1 / 3f))
                .setStrokeWidth(dpf2(0.4f), dpf2(0.4f))
                .build();
    }

    public static BlurredBackgroundProvider searchFloatingDate(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> 0x33000000)
                .setStrokeColorTop(0x17000000, 0)
                .setStrokeColorBottom(0x17000000, 0)
                .setShadowColor(0, 0)
                .setStrokeWidth(1, 1)
                .build();
    }

    public static BlurredBackgroundProvider bottomPanelChatActivity(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> {
                    if (!checkBlurEnabled(resourcesProvider)) {
                        return ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_chat_messagePanelBackground, r), 255);
                    }
                    if (isHeaderLiquidShaderActive(r)) {
                        final float alpha = LiquidGlassTuning.tintAlpha(isDark, isDark ? 0.20f : 0.28f);
                        final int colorBg = Theme.getColor(Theme.key_chat_messagePanelBackground, r);
                        final int crystal = isDark
                            ? ColorUtils.blendARGB(colorBg, 0xFFE6ECF2, 0.10f)
                            : ColorUtils.blendARGB(colorBg, 0xFFFFFFFF, 0.82f);
                        return ColorUtils.setAlphaComponent(crystal, MathUtils.clamp(Math.round(255f * alpha), 20, 128));
                    }

                    final float alpha = LiquidGlassTuning.tintAlpha(isDark, LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS) ? 0.85f : 0.76f);
                    final int colorBg = Theme.getColor(Theme.key_chat_messagePanelBackground, r);
                    return Theme.multAlpha(colorBg, alpha);
                })
                .setStrokeColorTop(0xFFFFFFFF, 0)
                .setStrokeColorBottom(0xFFFFFFFF, 0)
                .setShadowColor(0x20000000, 0)
                //.setShadowLayer(dpf2(10 / 3f), 0, dpf2(2 / 3f))
                .setStrokeWidth(dpf2(0.5f), dpf2(0.5f))
                .build();
    }

    public static BlurredBackgroundProvider topPanelChatActivity(Theme.ResourcesProvider resourcesProvider) {
        // compact mode's glass follows the design: no white outline, a soft shadow and a tight one as its outline
        return new BlurredBackgroundProviderBuilder(resourcesProvider) {
                @Override
                public int getStrokeColorTop() {
                    return compactGlassStroke(super.getStrokeColorTop(), resourcesProvider);
                }

                @Override
                public int getStrokeColorBottom() {
                    return compactGlassStroke(super.getStrokeColorBottom(), resourcesProvider);
                }

                @Override
                public int getShadowColor() {
                    return Theme.isCompactMode(resourcesProvider) ? Theme.getColor(Theme.key_chat_compact_glassShadow, resourcesProvider) : super.getShadowColor();
                }

                @Override
                public float getShadowRadius() {
                    return Theme.isCompactMode(resourcesProvider) ? dpf2(2.25f) : super.getShadowRadius();
                }

                @Override
                public float getShadowDy() {
                    return Theme.isCompactMode(resourcesProvider) ? dpf2(1) : super.getShadowDy();
                }

                @Override
                public int getOutlineShadowColor() {
                    return Theme.isCompactMode(resourcesProvider) ? Theme.getColor(Theme.key_chat_compact_glassHairline, resourcesProvider) : 0;
                }

                @Override
                public int getOutlineColor() {
                    return Theme.isCompactMode(resourcesProvider) ? Theme.getColor(Theme.key_chat_compact_glassOutline, resourcesProvider) : 0;
                }

                @Override
                public float getOutlineWidth() {
                    return dpf2(0.6f);
                }
            }
                .setBackgroundColor((r, isDark) -> {
                    if (!checkBlurEnabled(resourcesProvider)) {
                        return m3Surface(r, isDark, 1);
                    }
                    if (isHeaderLiquidShaderActive(r)) {
                        final float alpha = LiquidGlassTuning.tintAlpha(isDark, isDark ? 0.28f : 0.34f);
                        final int colorBg = Theme.getColor(Theme.key_chat_topPanelBackground, r);
                        final int crystal = isDark
                            ? ColorUtils.blendARGB(colorBg, 0xFF161B22, 0.60f)
                            : ColorUtils.blendARGB(colorBg, 0xFFFFFFFF, 0.84f);
                        return ColorUtils.setAlphaComponent(crystal, MathUtils.clamp(Math.round(255f * alpha), isDark ? 32 : 42, isDark ? 118 : 140));
                    }

                    final float alpha = LiquidGlassTuning.tintAlpha(isDark, LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS) ? 0.85f : 0.76f);
                    final int colorBg = Theme.getColor(Theme.key_chat_topPanelBackground, r);
                    return Theme.multAlpha(colorBg, alpha);
                })
                .setStrokeColorTop(0xFFFFFFFF, 0)
                .setStrokeColorBottom(0xFFFFFFFF, 0)
                .setStrokeColorFull(BlurredBackgroundProviderImpl::m3OutlineVariant)
                .setShadowColor(0x20000000, 0)
                //.setShadowLayer(dpf2(10 / 3f), 0, dpf2(2 / 3f))
                .setStrokeWidth(dpf2(0.55f), dpf2(0.55f))
                .build();
    }

    /** Accent crystal Liquid Glass for primary circular/squircle floating action buttons over scrolling lists. */
    public static BlurredBackgroundProvider floatingActionButtonGlass(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> {
                final int accent = Theme.getColor(Theme.key_featuredStickers_addButton, r);
                if (!checkBlurEnabled(r)) {
                    return ColorUtils.setAlphaComponent(accent, 255);
                }
                if (isHeaderLiquidShaderActive(r)) {
                    final float alpha = LiquidGlassTuning.tintAlpha(isDark, isDark ? 0.56f : 0.64f);
                    final int a = MathUtils.clamp(Math.round(255f * alpha), isDark ? 105 : 125, isDark ? 178 : 195);
                    return ColorUtils.setAlphaComponent(accent, a);
                }
                final float alpha = LiquidGlassTuning.tintAlpha(isDark, isDark ? 0.72f : 0.76f);
                return Theme.multAlpha(accent, alpha);
            })
            .setStrokeColorTop((r, isDark) -> isHeaderLiquidShaderActive(r) ? (isDark ? 0 : 0x26FFFFFF) : 0x33FFFFFF)
            .setStrokeColorBottom((r, isDark) -> isHeaderLiquidShaderActive(r) ? (isDark ? 0 : 0x18000000) : 0x18000000)
            .setStrokeColorFull(BlurredBackgroundProviderImpl::m3OutlineVariant)
            .setShadowColor((r, isDark) -> isDark ? 0x32000000 : 0x26000000)
            .setShadowLayer(dpf2(4.0f), 0, dpf2(1.5f))
            .setStrokeWidth(dpf2(0.55f), dpf2(0.55f))
            .build();
    }

    // with the design's outline there is no white highlight on the glass
    private static int compactGlassStroke(int color, Theme.ResourcesProvider resourcesProvider) {
        if (!Theme.isCompactMode(resourcesProvider)) return color;
        return Color.alpha(Theme.getColor(Theme.key_chat_compact_glassOutline, resourcesProvider)) != 0 ? 0 : color;
    }

    public static BlurredBackgroundProvider simpleActionBar(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> {
                final int colorBg = Theme.getColor(Theme.key_windowBackgroundGray, r);
                final int colorTarget = Theme.getColor(Theme.key_windowBackgroundWhite, r);
                if (!checkBlurEnabled(r)) {
                    if (app.exteraless.appearance.AppearanceConfig.newChatHeaderStyle()
                            || org.telegram.ui.Components.blur3.GlassOutlineStyle.current() == org.telegram.ui.Components.blur3.GlassOutlineStyle.SOLID) {
                        return m3Surface(r, isDark, 1);
                    }
                    final float fallbackAlpha = LiquidGlassTuning.tintAlpha(isDark, 0.85f);
                    return solveSrcColor(colorBg, colorTarget, fallbackAlpha);
                }
                if (isHeaderLiquidShaderActive(r)) {
                    final float baseAlpha = isDark ? 0.14f : 0.22f;
                    final float alpha = LiquidGlassTuning.tintAlphaHeader(isDark, baseAlpha);
                    final int crystalTarget = isDark
                        ? ColorUtils.blendARGB(colorTarget, 0xFFE6ECF2, 0.14f)
                        : ColorUtils.blendARGB(colorTarget, 0xFFFFFFFF, 0.86f);
                    final int a = MathUtils.clamp(Math.round(255f * alpha), isDark ? 18 : 22, isDark ? 84 : 118);
                    return ColorUtils.setAlphaComponent(crystalTarget, a);
                }
                final float frostedAlpha = LiquidGlassTuning.tintAlpha(isDark, isDark ? 0.56f : 0.68f);
                final int frostedTarget = isDark ? colorTarget : ColorUtils.blendARGB(colorTarget, 0xFFFFFFFF, 0.82f);
                return ColorUtils.setAlphaComponent(frostedTarget,
                    MathUtils.clamp(Math.round(255f * frostedAlpha), isDark ? 64 : 90, 220));
            })
            .setStrokeColorTop((r, isDark) -> {
                if (isHeaderLiquidShaderActive(r)) {
                    return isDark ? 0 : 0x0D000000;
                }
                return isDark ? 0 : 0x14000000;
            })
            .setStrokeColorBottom((r, isDark) -> {
                if (isHeaderLiquidShaderActive(r)) {
                    return isDark ? 0 : 0x16000000;
                }
                return isDark ? 0 : 0x1E000000;
            })
            .setStrokeColorFull(BlurredBackgroundProviderImpl::m3OutlineVariant)
            .setShadowColor((r, isDark) -> isHeaderLiquidShaderActive(r)
                ? (isDark ? 0x26000000 : 0x20000000)
                : (isDark ? 0 : 0x16333333))
            .setShadowLayer(dpf2(4.0f), 0, dpf2(1.1f))
            .setStrokeWidth(dpf2(0.45f), dpf2(0.45f))
            .build();
    }

    /** A frosted sheet over the content, e.g. the list over the map: the content shows through its blur. */
    public static BlurredBackgroundProvider frostedSheet(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> {
                if (!checkBlurEnabled(r)) {
                    return m3Surface(r, isDark, 0);
                }
                return Theme.multAlpha(Theme.getColor(Theme.key_dialogBackground, r),
                    isHeaderLiquidShaderActive(r) ? LiquidGlassTuning.tintAlphaMenu(isDark, 0.34f) : (isDark ? 0.82f : 0.78f));
            })
            .setStrokeColorTop((r, isDark) -> isHeaderLiquidShaderActive(r) ? (isDark ? 0x20FFFFFF : 0xFFFFFFFF) : 0)
            .setStrokeColorBottom(0, 0)
            .setStrokeColorFull(BlurredBackgroundProviderImpl::m3OutlineVariant)
            .setShadowColor(0x16333333, 0)
            .setShadowLayer(dpf2(24 / 3f), 0, -dpf2(2f / 3f))
            .setStrokeWidth(dpf2(0.55f), 0)
            .build();
    }

    public static BlurredBackgroundProvider topPanelChatActivityTags(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> {
                if (!checkBlurEnabled(resourcesProvider)) {
                    return ColorUtils.setAlphaComponent(Theme.getColor(isDark ?
                            Theme.key_actionBarDefault : Theme.key_chat_topPanelBackground, r), 255);
                }

                final float alpha = LiquidGlassTuning.tintAlpha(isDark, LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS) ? 0.85f : 0.76f);
                final int colorBg = Theme.getColor(Theme.key_chat_topPanelBackground, r);
                return Theme.multAlpha(colorBg, alpha);
            })
            .setStrokeColorTop(0, 0)
            .setStrokeColorBottom(0, 0)
            .setStrokeColorFull(0, 0)
            .setShadowColor(0, 0)
            .setShadowLayer(0, 0, 0)
            .setStrokeWidth(0, 0)
            .build();
    }

    public static BlurredBackgroundProvider topPanelChatActivitySearchListBg(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> {
                    if (!checkBlurEnabled(resourcesProvider)) {
                        return ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_windowBackgroundWhite, r), 255);
                    }

                    final float alpha = 0.7f;
                    final int colorBg = Theme.getColor(Theme.key_windowBackgroundWhite, r);
                    return Theme.multAlpha(colorBg, alpha);
                })
                .setStrokeColorTop(0, 0)
                .setStrokeColorBottom(0, 0)
                .setStrokeColorFull(0, 0)
                .setShadowColor(0, 0)
                .setShadowLayer(0, 0, 0)
                .setStrokeWidth(0, 0)
                .build();
    }

    public static BlurredBackgroundProvider bulletin(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> {
                final float alpha = LiquidGlassTuning.tintAlphaOverlay(isDark, LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS) ? 0.85f : 0.76f);
                final int colorBg = Theme.getColor(Theme.key_undo_background, r);
                return Theme.multAlpha(colorBg, alpha);
            })
            //.setStrokeColorTop(0xFFFFFFFF, 0x28FFFFFF)
            //.setStrokeColorBottom(0xFFFFFFFF, 0x14FFFFFF)
            //.setShadowColor(0x20000000, 0)
            //.setShadowLayer(dpf2(10 / 3f), 0, dpf2(2 / 3f))
            .setStrokeWidth(dpf2(0.5f), dpf2(0.5f))
            .build();
    }

    /** A hint (HintView2): dark in both themes for its white text, an even 1px stroke along the edge and the arrow. */
    public static BlurredBackgroundProvider hint(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> {
                final float alpha = LiquidGlassTuning.tintAlphaOverlay(isDark, LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS) ? 0.82f : 0.76f);
                final int colorBg = Theme.getColor(Theme.key_windowBackgroundWhite, r);
                final int colorTarget = 0xFF282828;
                return isDark ? Theme.multAlpha(0xFF111111, 0.9f) : solveSrcColor(colorBg, colorTarget, alpha);
            })
            .setStrokeColorTop(0x33FFFFFF, 0x33FFFFFF)
            .setStrokeColorBottom(0x1AFFFFFF, 0x1AFFFFFF)
            .setShadowColor(0x30333333, 0x30000000)
            .setShadowLayer(dpf2(6f), 0, 0)
            .setStrokeWidth(1, 1)
            .build();
    }

    public static BlurredBackgroundProvider inputFieldDialogActivity(Theme.ResourcesProvider resourcesProvider) {
        return topPanel(resourcesProvider);
    }

    public static BlurredBackgroundProvider inputFieldShareAlert(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> {
                    final float alpha = LiquidGlassTuning.tintAlphaMenu(isDark, LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS) ? 0.85f : 0.76f);
                    final int colorBg = Theme.getColor(Theme.key_windowBackgroundWhite, r);
                    final int colorTarget = Theme.getColor(Theme.key_chat_messagePanelBackground, r);
                    return solveSrcColor(colorBg, colorTarget, alpha);
                })
                .setStrokeColorTop(0x14000000, 0)
                .setStrokeColorBottom(0x1C000000, 0)
                .setShadowColor(0x20000000, 0)
                .setShadowLayer(dpf2(10 / 3f), 0, dpf2(2 / 3f))
                .setStrokeWidth(dpf2(1), dpf2(2 / 3f))
                .build();
    }

    public static BlurredBackgroundProvider photoViewer(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> {
                    final float alpha = LiquidGlassTuning.tintAlphaOverlay(isDark, LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS) ? 0.85f : 0.76f);
                    final int colorBg = 0xFF000000;
                    final int colorTarget = 0xFF1A1A1A;
                    return 0; // solveSrcColor(colorBg, colorTarget, alpha);
                })
                .setStrokeColorTop(0x28FFFFFF, 0x28FFFFFF)
                .setStrokeColorBottom(0x14FFFFFF, 0x14FFFFFF)
                // Цвет сплошного контура (режим SOLID)
                .setStrokeColorFull(0x28FFFFFF, 0x28FFFFFF)
                .setStrokeWidth(dpf2(2 / 3f), dpf2(2 / 3f))
                .build();
    }

    public static BlurredBackgroundProvider photoViewerMenu(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> 0x40000000)
                .setStrokeColorTop(0x28FFFFFF, 0x28FFFFFF)
                .setStrokeColorBottom(0x14FFFFFF, 0x14FFFFFF)
                .setStrokeWidth(dpf2(2 / 3f), dpf2(2 / 3f))
                .build();
    }

    public static BlurredBackgroundProvider premiumButton(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) ->
                Theme.multAlpha(Theme.getColor(Theme.key_dialogBackground, r), 0.78f))
            .setStrokeColorTop(0xFFFFFFFF, 0x20FFFFFF)
            .setStrokeColorBottom(0, 0x20FFFFFF)
            .setShadowColor(0x48000000, 0x04FFFFFF)
            .setShadowLayer(dpf2(2 / 3f), 0, 0)
            .setStrokeWidth(dpf2(0.67f), dpf2(0.67f))
            .build();
    }

    public static BlurredBackgroundProvider shadow(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setStrokeColorTop(0, 0)
            .setStrokeColorBottom(0, 0)
            .setShadowColor(0x30000000, 0x24000000)
            .setShadowLayer(dpf2(12 / 3f), 0, dpf2(1 / 3f))
            .setStrokeWidth(dpf2(0.4f), dpf2(0.4f))
            .build();
    }

    public static int solveSrcColor(int bgColor, int outColor, float alpha) {
        alpha = MathUtils.clamp(alpha, 0, 1);

        // Edge cases
        if (alpha <= 0f) {
            return Color.argb(0, 0, 0, 0);
        }
        if (alpha >= 1f) {
            return Color.argb(255, Color.red(outColor), Color.green(outColor), Color.blue(outColor));
        }

        final int bgR = Color.red(bgColor);
        final int bgG = Color.green(bgColor);
        final int bgB = Color.blue(bgColor);

        final int outR = Color.red(outColor);
        final int outG = Color.green(outColor);
        final int outB = Color.blue(outColor);

        final float invA = 1f - alpha;

        final int srcR = MathUtils.clamp(Math.round((outR - bgR * invA) / alpha), 0, 255);
        final int srcG = MathUtils.clamp(Math.round((outG - bgG * invA) / alpha), 0, 255);
        final int srcB = MathUtils.clamp(Math.round((outB - bgB * invA) / alpha), 0, 255);

        final int a8 = MathUtils.clamp(Math.round(alpha * 255f), 0, 255);

        return Color.argb(a8, srcR, srcG, srcB);
    }

    public static boolean checkBlurEnabled(Theme.ResourcesProvider resourcesProvider) {
        return checkBlurEnabled(UserConfig.selectedAccount, resourcesProvider);
    }

    public static boolean checkBlurEnabled(int currentAccount, Theme.ResourcesProvider resourcesProvider) {
        // ExFullGram's explicit opt-in takes precedence over theme blur defaults.
        if (LiquidGlassTuning.isActive()) return true;
        final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
        final boolean isLight = !isDark;
        boolean blurEnabled = SharedConfig.chatBlurEnabled();
        if (blurEnabled && isLight) {
            if (MessagesController.getInstance(currentAccount).config.disableBlurInLightTheme.get()) {
                blurEnabled = false;
            }
        }
        if (blurEnabled && isDark) {
            if (MessagesController.getInstance(currentAccount).config.disableBlurInDarkTheme.get()) {
                blurEnabled = false;
            }
        }
        return blurEnabled;
    }
}
