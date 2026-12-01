#!/usr/bin/env python3
"""The typing bubble only changes the chat's bottom padding: the layout manager moves the messages with it.

A manual scrollBy on top moved them twice, left the chat scrolled up and hid the incoming message.
"""
import pathlib
import re
import sys

chat = (pathlib.Path(__file__).resolve().parents[1]
        / "TMessagesProj/src/main/java/org/telegram/ui/ChatActivity.java").read_text(encoding="utf-8")
errors = []
for name in ("updateTypingBubblePadding", "releaseTypingBubbleSpaceForMessage"):
    method = re.search(rf"private void {name}\(.*?\n    }}", chat, re.S)
    if not method:
        errors.append(f"ChatActivity: {name} is missing")
    elif "checkUi_chatListViewPaddings();" not in method[0]:
        errors.append(f"ChatActivity: {name} no longer updates the list padding")
    elif "scrollBy(" in method[0]:
        errors.append(f"ChatActivity: {name} must not scroll the list, its padding already moves the messages")

if errors:
    print("Typing bubble space check failed:")
    for error in errors:
        print(" -", error)
    sys.exit(1)
print("Typing bubble space check passed")
