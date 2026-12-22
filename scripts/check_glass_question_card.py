#!/usr/bin/env python3
"""Guards plain confirmations asked as a glass card growing out of the tapped button instead of a centred dialog."""
import pathlib
import sys

JAVA = pathlib.Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
errors = []


def need(name, *needles):
    path = JAVA / name
    if not path.exists():
        errors.append(f"{path.name}: file is missing")
        return ""
    text = path.read_text(encoding="utf-8")
    errors.extend(f"{path.name}: missing {needle!r}" for needle in needles if needle not in text)
    return text


base = need("org/telegram/ui/ActionBar/BaseFragment.java",
            "GlassQuestionCard.show(this, (AlertDialog) dialog)")
# the card is tried after the dismiss listener is wired and before the dialog would show
if base and not base.find("visibleDialog.setOnDismissListener(") < base.find("GlassQuestionCard.show(") < base.find("visibleDialog.show();"):
    errors.append("BaseFragment.showDialog: the card goes between the dismiss listener and show()")

need("org/telegram/ui/ActionBar/AlertDialog.java",
     "public boolean isPlainQuestion()", "items == null && progressViewStyle == 0", "&& !hasShowListener",
     "negative2ButtonText == null && dismissDialogByButtons",
     # closing the dialog closes the card, and recolouring a button finds a stand-in instead of null
     "final Runnable card = glassCardDismiss;", "glassButtonStubs[index] = new TextView(getContext());",
     # ...but only for a button the question has: a shown dialog answers null for the others, callers rely on it
     "glassCardDismiss != null && !TextUtils.isEmpty(getButtonText(type))",
     # a dialog that never showed sends no dismiss message: the card's close answers the dismiss listener itself
     "if (askedAsCard && dismissListener != null)",
     # a dialog that must not be cancelled, or carries links, stays a dialog
     "&& cancelable", "ClickableSpan.class")

card = need("app/exteraless/appearance/glass/GlassQuestionCard.java",
            "LiquidGlassTuning.motionEnabled()", "DialogMorphOrigin.recentButton(", ".growFrom(button)",
            "if (view instanceof EditText) {", "dialog.cancel(); // a tap beside the card", "dialog.clickButton(which);",
            "paintedRed(dialog.getButton(which))", "dialog.askedAsCard = true;",
            # the tapped button may be gone by the next pass: the question is asked as a dialog, not dropped
            "dialog.askedAsCard = false;\n            dialog.show();",
            # closing the dialog from code is not the user's «Cancel»
            "dialog.glassCardDismiss = () -> {\n            answered[0] = true;")

need("org/telegram/ui/Components/AlertsCreator.java", "if (dialog.getButtonsLayout() != null) {")

need("app/exteraless/appearance/glass/DialogMorphOrigin.java",
     "public static @Nullable View recentButton(long maxAgeMs, View root)",
     # a button in another window (a sheet, an open popup) would put the card behind it
     "v.getRootView() == root")

if errors:
    print("\n".join(errors))
    sys.exit(1)
print("glass question card ok")
