#!/usr/bin/env python3
"""Guards the iOS message menu: runs the real layout formulas and reads the wiring."""
import os
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile

MAIN = pathlib.Path(__file__).resolve().parents[1] / "TMessagesProj/src/main"
JAVA = MAIN / "java"
MENU = JAVA / "app/exteraless/appearance/menu"
errors = []


def need(path, *needles):
    if not path.exists():
        errors.append(f"{path.name}: file is missing")
        return
    text = path.read_text(encoding="utf-8")
    errors.extend(f"{path.name}: missing {needle}" for needle in needles if needle not in text)


PROBE = """
import app.exteraless.appearance.menu.IosMessageMenuLayout;

public class Probe {
    static void eq(String what, float actual, float expected) {
        if (!(Math.abs(actual - expected) < 0.01f)) System.out.println(what + ": " + actual + " instead of " + expected);
    }

    static void is(String what, boolean ok) {
        if (!ok) System.out.println(what);
    }

    static IosMessageMenuLayout of(float reactions, float top, float message, float menu) {
        return IosMessageMenuLayout.compute(100, 900, reactions, top, message, menu, 8);
    }

    static void block(String what, IosMessageMenuLayout l, float menu, float scale, float visible, float top, float popup, float spacer) {
        eq(what + " menu", l.menuHeight, menu);
        eq(what + " scale", l.scale, scale);
        eq(what + " visible", l.visibleHeight, visible);
        eq(what + " top", l.visibleTop, top);
        eq(what + " popup", l.popupY, popup);
        eq(what + " spacer", l.spacer, spacer);
    }

    public static void main(String[] args) {
        block("fits, stays", of(60, 400, 100, 300), 300, 1, 100, 400, 332, 116);
        block("at the bottom", of(60, 800, 100, 300), 300, 1, 100, 492, 424, 116);
        block("at the top", of(60, 50, 100, 300), 300, 1, 100, 168, 100, 116);
        block("no reactions", of(0, 400, 100, 300), 300, 1, 100, 400, 400, 108);
        block("scaled", of(60, 400, 500, 300), 300, 0.848f, 424, 168, 100, 440);
        block("tall menu fits by scaling message", of(60, 400, 300, 500), 500, 224f / 300f, 224, 168, 100, 240);
        block("menu compressed", of(60, 400, 200, 700), 604, 0.6f, 120, 168, 100, 136);
        IosMessageMenuLayout longest = of(60, 400, 2000, 700);
        block("very long", longest, 521.28f, 0.6f, 202.72f, 168, 100, 218.72f);
        eq("very long drawn top", longest.drawnTop, -829.28f);
        eq("clip at rest", longest.clipTop(100, 0), 100);
        eq("clip lifted", longest.clipTop(100, 1), 168);
        eq("whole message is not clipped", of(60, 400, 100, 300).clipTop(100, 1), 100);
        IosMessageMenuLayout none = IosMessageMenuLayout.compute(100, 150, 60, 120, 100, 300, 8);
        block("no room", none, 0, 0.6f, 0, 168, 100, 16);
        is("empty message", of(60, 400, 0, 300).scale == 1);

        eq("spring start", IosMessageMenuLayout.spring(0), 0);
        eq("spring end", IosMessageMenuLayout.spring(1), 1);
        float peak = 0;
        for (int i = 0; i <= 100; i++) peak = Math.max(peak, IosMessageMenuLayout.spring(i / 100f));
        is("spring must overshoot a little, peak " + peak, peak > 1.01f && peak < 1.12f);
        eq("close start", IosMessageMenuLayout.close(0.5f, 0), 0.5f);
        eq("close end", IosMessageMenuLayout.close(0.5f, 1), 0);

        for (int mode = 0; mode < 3; mode++) {
            is("off: tap opens, mode " + mode, IosMessageMenuLayout.tapOpens(false, mode));
            is("off: hold selects, mode " + mode, !IosMessageMenuLayout.holdOpens(false, mode));
            is("tap, mode " + mode, IosMessageMenuLayout.tapOpens(true, mode) == (mode != 1));
            is("hold, mode " + mode, IosMessageMenuLayout.holdOpens(true, mode) == (mode != 0));
        }
    }
}
"""


def run_probe():
    source = MENU / "IosMessageMenuLayout.java"
    if not source.exists():
        errors.append(f"{source.name}: file is missing")
        return
    homes = [os.environ.get("JAVA_HOME"), r"C:\Program Files\Android\Android Studio\jbr"]
    javac = shutil.which("javac") or next(
        (str(p) for h in homes if h for p in [pathlib.Path(h) / "bin/javac.exe"] if p.exists()), None)
    if not javac:
        print("check_ios_message_menu: javac not found, formulas not run")
        return
    java = str(pathlib.Path(javac).with_name("java" + pathlib.Path(javac).suffix))
    with tempfile.TemporaryDirectory() as tmp:
        probe = pathlib.Path(tmp) / "Probe.java"
        probe.write_text(PROBE, encoding="utf-8")
        built = subprocess.run([javac, "-encoding", "utf-8", "-d", tmp, str(source), str(probe)],
                               capture_output=True, text=True)
        if built.returncode:
            errors.append("IosMessageMenuLayout does not compile alone:\n" + built.stderr)
            return
        ran = subprocess.run([java, "-cp", tmp, "Probe"], capture_output=True, text=True)
        if ran.returncode:
            errors.append("probe crashed:\n" + ran.stderr)
        errors.extend(line for line in ran.stdout.splitlines() if line)


run_probe()

config = (MAIN / "kotlin/app/exteraless/appearance/AppearanceConfig.kt").read_text(encoding="utf-8")
for key, kind, default in (("", "Bool", "false"), ("Open", "Int", "2")):
    if not re.search(rf'addConfig\("OEAppearanceIosMessageMenu{key}",\s*ConfigItem\.configType{kind},\s*{default}\)', config):
        errors.append(f"AppearanceConfig: OEAppearanceIosMessageMenu{key} must exist and default to {default}")

SETTINGS = JAVA / "app/exteraless/settings/OpenExteraAppearanceActivity.java"
# both rows leave the Material 3 design; the second one follows the first
need(SETTINGS, 'addRow("iosMessageMenu")', 'addRow("iosMessageMenuOpen")', "SheetSurfaceMode.isM3(null)",
     "position == iosMessageMenuRow || ")
for strings in ("values/strings_oe_appearance.xml", "values-ru/strings_oe_liquid_glass.xml",
                "values-uk/strings_oe_liquid_glass.xml"):
    need(MAIN / "res" / strings, *(f'name="OEAppearanceIosMessageMenu{key}"'
                                   for key in ("", "Sub", "Open", "OpenTap", "OpenHold", "OpenBoth")))

need(MENU / "IosMessageMenu.java", "AppearanceConfig.isIosMessageMenu()", "SheetSurfaceMode.isM3(null)",
     "IosMessageMenuLayout.tapOpens(enabled(),", "IosMessageMenuLayout.holdOpens(enabled(),")

CHAT = JAVA / "org/telegram/ui/ChatActivity.java"
need(CHAT,
     # service rows, bubbles, previews and embedded chats keep the ordinary menu and gestures
     "private boolean useIosMessageMenu(View v) {", "makeGlobalBlurBitmaps(AndroidUtilities.isTablet() ? contentView : null,", "!inBubbleMode",
     "if (useIosMessageMenu(view) && !IosMessageMenu.tapOpens()) {",
     # a held menu is the tap's menu, "Select" first in both, and it never starts the drag selection
     "IosMessageMenu.holdOpens() && ((ChatMessageCell) view).isInsideBackground(x, y)",
     "return true; // the held menu takes the place of the selection",
     "options.add(0, OPTION_IOS_MENU_SELECT);", "if (option == OPTION_IOS_MENU_SELECT) {")

need(CHAT,
     # the popup takes its place around the message; the blur is taken before it shows, without the lifted cells
     "placeIosMessageMenu(", "dimBehindView(v, true, true);", "scrimPopupWindow.setAnimationStyle(0);",
     "AndroidUtilities.makingGlobalBlurBitmap",
     # every drawing pass of a lifted cell goes through the same matrix, and the list leaves the originals out
     "iosLift.frame(", "iosLift.apply(canvas,", "iosLift.covers(child)", "iosLift.covers(group)", "iosLift.close(fragmentView)")
if CHAT.read_text(encoding="utf-8").count("iosLift.apply(canvas,") != 3:
    errors.append("ChatActivity.java: group background, cell and element passes must each apply the lift")
need(JAVA / "org/telegram/ui/Components/ChatScrimPopupContainerLayout.java", "setSideAligned()")

# a sponsored post or a thread's first message cannot be selected: no "Select" there
need(CHAT, "(iosMenuByHold || useIosMessageMenu(v) && !isReport()) && !message.isSponsored() && !isThreadHead")

# the finger that held the message slides onto an item: the menu's own drag selection does the rest
need(CHAT, "popupLayout.setDragSelectEnabled(true);", "IosHeldDrag.arm(popupLayout);",
     "popupLayout.setHapticFeedbackEnabled(!NekoConfig.disableVibration.Bool());")
need(JAVA / "org/telegram/ui/LaunchActivity.java", "IosHeldDrag.onActivityTouch(ev)")
need(MENU / "IosHeldDrag.java", "getScaledTouchSlop()", "MotionEvent.ACTION_DOWN",
     # a release outside the menu cancels instead of lifting, so the menu stays
     "MotionEvent.ACTION_CANCEL", "ev.setAction(MotionEvent.ACTION_CANCEL);")

if errors:
    print("iOS message menu check failed:")
    for error in errors:
        print(" -", error)
    sys.exit(1)
print("iOS message menu check passed")
