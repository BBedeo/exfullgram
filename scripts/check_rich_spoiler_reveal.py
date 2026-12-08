#!/usr/bin/env python3
"""Guards a revealed spoiler in a rich (article) message: a rebuilt layout must not bring the particles back."""
import pathlib
import sys

path = pathlib.Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/messenger/RichMessageLayout.java"
text = path.read_text(encoding="utf-8")
needle = ("if (root.messageObject == null || !root.messageObject.isSpoilersRevealed) {\n"
          "                SpoilerEffect.addSpoilers(null, layout, spoilersPool, spoilers);")
if needle not in text:
    print("RichMessageLayout.Text: spoilers must honour MessageObject.isSpoilersRevealed, like MessageObject.generateLayout")
    sys.exit(1)
print("rich spoiler reveal ok")
