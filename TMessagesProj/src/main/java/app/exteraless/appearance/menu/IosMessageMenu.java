package app.exteraless.appearance.menu;

import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.appearance.SheetSurfaceMode;

/** The switch of the iOS message menu and its gestures; read at each gesture, never cached. */
public final class IosMessageMenu {

    private IosMessageMenu() {
    }

    /** Material 3 is a separate design and keeps the ordinary menu. */
    public static boolean enabled() {
        return AppearanceConfig.isIosMessageMenu() && !SheetSurfaceMode.isM3(null);
    }

    public static boolean tapOpens() {
        return IosMessageMenuLayout.tapOpens(enabled(), AppearanceConfig.iosMessageMenuOpenMode());
    }

    public static boolean holdOpens() {
        return IosMessageMenuLayout.holdOpens(enabled(), AppearanceConfig.iosMessageMenuOpenMode());
    }
}
