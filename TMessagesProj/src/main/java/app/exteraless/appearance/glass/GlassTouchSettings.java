package app.exteraless.appearance.glass;

import org.telegram.messenger.AndroidUtilities;

import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.appearance.LiquidGlassTuning;

/** The switches of Glass Touch and the one gate they share; read at the start of each effect, never cached. */
public final class GlassTouchSettings {

    private GlassTouchSettings() {
    }

    /** Part of Liquid Glass: off with it, in power saver and with the system animations disabled. */
    public static boolean allowed() {
        return LiquidGlassTuning.isActive()
                && AndroidUtilities.getAnimatorDurationScale() > 0f;
    }

    public static boolean press() {
        return AppearanceConfig.isGlassTouchPress() && allowed();
    }

    public static boolean selection() {
        return AppearanceConfig.isGlassTouchSelection() && allowed();
    }

    public static boolean back() {
        return AppearanceConfig.isGlassTouchBack() && allowed();
    }

    public static boolean pages() {
        return AppearanceConfig.isGlassTouchPages() && allowed();
    }
}
