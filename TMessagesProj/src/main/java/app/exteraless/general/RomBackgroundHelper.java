package app.exteraless.general;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;

import java.util.Locale;

/**
 * Helper for aggressive Chinese OEM ROMs (HyperOS/MIUI, ColorOS/RealmeUI, OriginOS, EMUI/MagicOS)
 * that freeze background processes or suppress FCM delivery until the user enables OEM autostart.
 */
public final class RomBackgroundHelper {

    private static final String[] CHINESE_OEMS = {
            "xiaomi", "redmi", "poco", "blackshark",
            "oppo", "oneplus", "realme",
            "vivo", "iqoo",
            "huawei", "honor",
            "meizu",
            "tecno", "infinix", "itel",
            "nubia", "zte", "lenovo"
    };

    private static final ComponentName[] AUTOSTART_ACTIVITIES = {
            // Xiaomi HyperOS / MIUI
            new ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            new ComponentName("com.miui.securitycenter", "com.miui.powerkeeper.ui.HiddenAppsContainerManagementActivity"),
            // OPPO / OnePlus / Realme (ColorOS / OPlus)
            new ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            new ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            new ComponentName("com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity"),
            new ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
            new ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
            // Vivo / iQOO (OriginOS / FuntouchOS)
            new ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
            new ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
            new ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            // Huawei / Honor (EMUI / MagicOS)
            new ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            new ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"),
            new ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
            // Meizu (Flyme)
            new ComponentName("com.meizu.safe", "com.meizu.safe.permission.SmartBGActivity"),
            // Transsion (Tecno / Infinix / Itel)
            new ComponentName("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"),
    };

    private RomBackgroundHelper() {
    }

    public static boolean isChineseOem() {
        String manufacturer = normalizedDeviceTag(Build.MANUFACTURER);
        String brand = normalizedDeviceTag(Build.BRAND);
        for (String oem : CHINESE_OEMS) {
            if (manufacturer.contains(oem) || brand.contains(oem)) {
                return true;
            }
        }
        return false;
    }

    public static String oemDisplayName() {
        String combined = normalizedDeviceTag(Build.MANUFACTURER) + " " + normalizedDeviceTag(Build.BRAND);
        if (combined.contains("xiaomi") || combined.contains("redmi") || combined.contains("poco") || combined.contains("blackshark")) {
            return "Xiaomi / HyperOS";
        }
        if (combined.contains("oppo") || combined.contains("oneplus") || combined.contains("realme")) {
            return "OPPO / OnePlus";
        }
        if (combined.contains("vivo") || combined.contains("iqoo")) {
            return "Vivo / OriginOS";
        }
        if (combined.contains("huawei") || combined.contains("honor")) {
            return "Huawei / Honor";
        }
        if (combined.contains("meizu")) {
            return "Meizu";
        }
        if (combined.contains("tecno") || combined.contains("infinix") || combined.contains("itel")) {
            return "Transsion";
        }
        return TextUtils.isEmpty(Build.MANUFACTURER) ? "Android" : Build.MANUFACTURER;
    }

    public static boolean openAutostartSettings(Activity activity) {
        if (activity == null) {
            return false;
        }
        PackageManager pm = activity.getPackageManager();
        for (ComponentName component : AUTOSTART_ACTIVITIES) {
            try {
                Intent intent = new Intent();
                intent.setComponent(component);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (pm.resolveActivity(intent, 0) != null) {
                    activity.startActivity(intent);
                    return true;
                }
            } catch (Throwable ignored) {
                // Permission-gated or unexported OEM activities on newer firmware fall through cleanly.
            }
        }
        try {
            Intent detailsIntent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + activity.getPackageName()));
            detailsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(detailsIntent);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String normalizedDeviceTag(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }
}
