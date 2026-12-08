#!/usr/bin/env python3
"""Guard: release notes come in Russian and English, and the app shows the part for its language.

A release body holds Russian text, then the hidden marker ``<!-- exfullgram:en -->``, then
English text (see docs/updates.md). ``GitHubUpdater.pickLanguage`` gives a Russian UI the first
part and any other UI the English part; a body without the marker is shown whole, and when
one part is empty the other one is shown. Both places that show notes (the update sheets and the version history)
must go through ``notesOf``: showing ``release.body`` directly prints both languages and the
markers. The history's "Translate" button must translate from the language actually shown.
"""

from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/app/exteraless"
UPDATER = JAVA / "updater/GitHubUpdater.java"
UPDATER_SHEET = JAVA / "updater/UpdaterSheet.java"
HISTORY = JAVA / "settings/OpenExteraReleaseHistoryActivity.java"
DOCS = ROOT / "docs/updates.md"
MARKER = "<!-- exfullgram:en -->"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8", errors="ignore")


def pick_language(body: str, language: str) -> str:
    """Python twin of GitHubUpdater.pickLanguage, used to pin the expected behaviour."""
    at = body.find(MARKER)
    if at < 0:
        return body
    english = body[at + len(MARKER):]
    want_english = language != "ru" or not strip(body[:at])
    return english if want_english and strip(english) else body[:at]


def strip(text: str) -> str:
    return re.sub(r"(?s)<!--.*?(-->|$)", "", text).strip()


def main() -> int:
    errors = []
    updater = read(UPDATER)
    if f'EN_MARKER = "{MARKER}"' not in updater:
        errors.append("GitHubUpdater: EN_MARKER must be " + MARKER)
    if not re.search(r"public static String notesOf\(Release release\)\s*\{\s*String body = visibleBody\(release\);", updater):
        errors.append("GitHubUpdater.notesOf must use visibleBody (language part, no markers)")
    if "pickLanguage(release.body, uiLanguage())" not in updater:
        errors.append("GitHubUpdater.visibleBody must pick the part for the UI language")
    if "boolean wantEnglish = !\"ru\".equals(language) || stripMarkers(body.substring(0, at)).isEmpty();" not in updater:
        errors.append("GitHubUpdater: a Russian UI must read the Russian part")
    if re.search(r"format\(release\.body\)", read(UPDATER_SHEET)):
        errors.append("UpdaterSheet shows release.body raw; use GitHubUpdater.notesOf(release)")
    history = read(HISTORY)
    if "GitHubUpdater.notesOf(release)" not in history:
        errors.append("History must show GitHubUpdater.notesOf(release)")
    if "translate(notes, source," not in history or "GitHubUpdater.notesLanguage(release)" not in history:
        errors.append("History 'Translate' must use the language of the shown part as source")
    if MARKER not in read(DOCS):
        errors.append("docs/updates.md must document the " + MARKER + " format")

    both = "Русский\n\n" + MARKER + "\nEnglish"
    cases = [
        (both, "ru", "Русский\n\n"),
        (both, "en", "\nEnglish"),
        (both, "de", "\nEnglish"),
        ("Только русский", "en", "Только русский"),
        ("Русский\n" + MARKER + "\n<!-- exfullgram:backup -->\n", "en", "Русский\n"),
        (MARKER + "\nEnglish", "ru", "\nEnglish"),
    ]
    for body, language, expected in cases:
        got = pick_language(body, language)
        if got != expected:
            errors.append(f"pick_language({body!r}, {language!r}) = {got!r}, expected {expected!r}")

    if errors:
        print("Release notes language check failed:")
        for error in errors:
            print(" - " + error)
        return 1
    print("Release notes language check passed.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
