#!/usr/bin/env python3
"""Guards selection while the chat is zoomed out: a rounded ribbon, and no drag-select from the zoom alone."""
import pathlib
import re
import sys

JAVA = pathlib.Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
errors = []

lv = (JAVA / "Components/RecyclerListView.java").read_text(encoding="utf-8")
touch = lv[lv.index("public boolean onTouchEvent(MotionEvent e)"):lv.index("private boolean chekMultiselect(")]
# the zoom moves the list under a still finger: the drag threshold must use screen coordinates
for needle in ("lastY = e.getRawY();", "Math.abs(e.getRawY() - lastY) > touchSlop"):
    if needle not in touch:
        errors.append(f"RecyclerListView.onTouchEvent: missing {needle!r}")
if "chekMultiselect(e.getX(), e.getY())" not in touch:
    errors.append("RecyclerListView.onTouchEvent: picking the row under the finger must stay in list coordinates")

chat = (JAVA / "ChatActivity.java").read_text(encoding="utf-8")
# corner state follows the message, not the recycled cell
for needle in ("private float selectionZoomRibbonT()", "zoomRibbonCorners", "canvas.clipPath(zoomRibbonPath)",
               "group != null ? group : cell.getMessageObject()"):
    if needle not in chat:
        errors.append(f"ChatActivity: missing {needle!r}")
# the reply-jump flash keeps its full-width square
if "canvas.drawRect(0, cell.getTop(), getMeasuredWidth(), cell.getBottom(), backgroundPaint);" not in chat:
    errors.append("ChatActivity: highlight flash must stay a full-width rectangle")
# at scale 1 the selection is the old full-width clip
if not re.search(r"if \(ribbonT <= 0f\) \{\s*canvas\.clipRect\(0, y, getMeasuredWidth\(\), y \+ height\);", chat):
    errors.append("ChatActivity: without zoom the selection must keep the old clipRect")

if errors:
    print("\n".join(errors))
    sys.exit(1)
print("selection zoom ribbon ok")
