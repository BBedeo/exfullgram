package org.telegram.ui;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;

public class LauncherIconController {
    public static void tryFixLauncherIconIfNeeded() {
        for (LauncherIcon icon : LauncherIcon.values()) {
            if (isEnabled(icon)) {
                return;
            }
        }

        setIcon(LauncherIcon.EXTERALESS);
    }

    public static boolean isEnabled(LauncherIcon icon) {
        Context ctx = ApplicationLoader.applicationContext;
        int i = ctx.getPackageManager().getComponentEnabledSetting(icon.getComponentName(ctx));
        // Пока пользователь ничего не выбирал, включённой считается наша иконка:
        // именно она стоит у <application> в манифесте, и переключатель должен
        // показывать выбранным то, что человек видит на рабочем столе.
        return i == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                || i == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && icon == LauncherIcon.EXTERALESS;
    }

    public static void setIcon(LauncherIcon icon) {
        Context ctx = ApplicationLoader.applicationContext;
        PackageManager pm = ctx.getPackageManager();
        ComponentName target = icon.getComponentName(ctx);
        if (pm.getComponentEnabledSetting(target) != PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
            pm.setComponentEnabledSetting(target, PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP);
        }
        for (LauncherIcon i : LauncherIcon.values()) {
            if (i == icon) {
                continue;
            }
            ComponentName name = i.getComponentName(ctx);
            if (pm.getComponentEnabledSetting(name) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                pm.setComponentEnabledSetting(name, PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP);
            }
        }
    }

    public enum LauncherIcon {
        EXTERALESS("ExteralessIcon", R.drawable.exteraless_icon_background,
                R.drawable.exteraless_icon_foreground, R.string.AppIconExteraless),
        BLUEPRINT("BlueprintIcon", R.drawable.blueprint_icon_background,
                R.drawable.blueprint_icon_foreground, R.string.AppIconBlueprint),
        RED("RedIcon", R.drawable.red_icon_background,
                R.drawable.red_icon_foreground, R.string.AppIconRed),
        NYA("NyaIcon", R.drawable.nya_icon_background,
                R.drawable.nya_icon_foreground, R.string.AppIconNya),
        AYU("AyuIcon", R.drawable.ayu_icon_background,
                R.drawable.ayu_icon_foreground, R.string.AppIconAyu),
        QUACK("QuackIcon", R.drawable.quack_icon_background,
                R.drawable.quack_icon_foreground, R.string.AppIconQuack),
        GO("GoIcon", R.drawable.go_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconGo),
        HAND("HandIcon", R.drawable.hand_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconHand),
        MONO("MonoIcon", R.drawable.mono_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconMono),
        NOTHING("NothingIcon", R.drawable.nothing_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconNothing),
        PLUS("PlusIcon", R.drawable.plus_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconPlus),
        TELEGRAM("TelegramIcon", R.drawable.icon_background_sa, R.mipmap.icon_foreground_sa, R.string.AppIconTelegramOriginal),
        VINTAGE("VintageIcon", R.drawable.icon_6_background_sa, R.mipmap.icon_6_foreground_sa, R.string.AppIconVintage),
        AQUA("AquaIcon", R.drawable.icon_4_background_sa, R.mipmap.icon_foreground_sa, R.string.AppIconAqua),
        PREMIUM("PremiumIcon", R.drawable.icon_3_background_sa, R.mipmap.icon_3_foreground_sa, R.string.AppIconPremium),
        TURBO("TurboIcon", R.drawable.icon_5_background_sa, R.mipmap.icon_5_foreground_sa, R.string.AppIconTurbo),
        NOX("NoxIcon", R.mipmap.icon_2_background_sa, R.mipmap.icon_foreground_sa, R.string.AppIconNox),
        FLOPPI_CRIMSON("FloppiCrimsonIcon", R.drawable.floppi_crimson_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconFloppiCrimson),
        FLOPPI_EMBER("FloppiEmberIcon", R.drawable.floppi_ember_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconFloppiEmber),
        FLOPPI_VIOLET("FloppiVioletIcon", R.drawable.floppi_violet_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconFloppiViolet),
        FLOPPI_COBALT("FloppiCobaltIcon", R.drawable.floppi_cobalt_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconFloppiCobalt),
        FLOPPI_AMETHYST("FloppiAmethystIcon", R.drawable.floppi_amethyst_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconFloppiAmethyst),
        FLOPPI_CHROME("FloppiChromeIcon", R.drawable.floppi_chrome_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconFloppiChrome),
        FLOPPI_GLACIER("FloppiGlacierIcon", R.drawable.floppi_glacier_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconFloppiGlacier),
        FLOPPI_SUNSET("FloppiSunsetIcon", R.drawable.floppi_sunset_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconFloppiSunset),
        FLOPPI_BERRY("FloppiBerryIcon", R.drawable.floppi_berry_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconFloppiBerry),
        FLOPPI_PRISM("FloppiPrismIcon", R.drawable.floppi_prism_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconFloppiPrism),
        FLOPPI_AURORA("FloppiAuroraIcon", R.drawable.floppi_aurora_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconFloppiAurora),
        FLOPPI_OBSIDIAN("FloppiObsidianIcon", R.drawable.floppi_obsidian_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconFloppiObsidian),
        FLOPPI_RUBY("FloppiRubyIcon", R.drawable.floppi_ruby_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconFloppiRuby),
        FLOPPI_NEON("FloppiNeonIcon", R.drawable.floppi_neon_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconFloppiNeon),
        FLOPPI_SLATE("FloppiSlateIcon", R.drawable.floppi_slate_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconFloppiSlate),
        FLOPPI_SAND("FloppiSandIcon", R.drawable.floppi_sand_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconFloppiSand),
        FLOPPI_PHOENIX("FloppiPhoenixIcon", R.drawable.floppi_phoenix_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconFloppiPhoenix);

        public final String key;
        public final int background;
        public final int foreground;
        public final int title;
        public final boolean premium;

        private ComponentName componentName;

        public ComponentName getComponentName(Context ctx) {
            if (componentName == null) {
                componentName = new ComponentName(ctx.getPackageName(), "org.telegram.messenger." + key);
            }
            return componentName;
        }

        LauncherIcon(String key, int background, int foreground, int title) {
            this(key, background, foreground, title, false);
        }

        LauncherIcon(String key, int background, int foreground, int title, boolean premium) {
            this.key = key;
            this.background = background;
            this.foreground = foreground;
            this.title = title;
            this.premium = premium;
        }

    }
}
