#!/usr/bin/env python3
"""Puts the user guide together from the app's own chapters and the parts the built-in plugins bring.

    python3 tools/build_user_guide.py            # write docs/user-guide.md and docs/<tag>/user-guide.md
    python3 tools/build_user_guide.py --check    # only report problems (exit code 1)

Run tools/build_content_catalog.py afterwards: it copies the translations into the language packs.

The app's part is app/guide/<tag>.md. Where plugins come in it has a line

    <!-- plugins: chapters -->

and the parts of plugins/<plugin>/guide/<tag>.md for that place follow there. Such a file is one or more parts, each
after a line with the place and a number, which puts the parts of all plugins in order:

    <!-- chapters 10 -->
    ## Food
    ...

Chapters (##) are written without a number, and links to them without it too: [Food](#food). The numbers and the
list at <!-- contents --> are made here. Plugins people install bring their guide inside their file instead, see
docs/plugin-api.md.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TAGS = {"en": ROOT / "docs", "es-419": ROOT / "docs/es-419", "de": ROOT / "docs/de"}
SLOT = re.compile(r"<!-- plugins: ([a-z]+) -->\n")
PART = re.compile(r"^<!-- ([a-z]+) (\d+) -->\n", re.M)
CONTENTS = "<!-- contents -->\n"


def anchor(heading):
    """As shared/core's Markdown and GitHub make it."""
    return re.sub(r"[^\w\- ]", "", heading.lower()).strip().replace(" ", "-")


def parts(tag, problems):
    """Every part the plugins bring: place, number, text."""
    found = []
    for folder in sorted((ROOT / "plugins").glob("*/guide")):
        name = f"plugins/{folder.parent.name}/guide/{tag}.md"
        file = ROOT / name
        if not file.exists():
            problems.append(f"{name} is missing")
            continue
        pieces = PART.split(file.read_text(encoding="utf-8"))
        if pieces[0].strip() or len(pieces) < 4:
            problems.append(f"{name} has to begin with a line like <!-- chapters 10 -->")
        for slot, number, text in zip(pieces[1::3], pieces[2::3], pieces[3::3]):
            found.append((slot, int(number), name, text.strip("\n") + "\n"))
    for (slot, number) in {(s, n) for s, n, _, _ in found}:
        names = [f for s, n, f, _ in found if (s, n) == (slot, number)]
        if len(names) > 1:
            problems.append(f"{' and '.join(names)} both want to be at \"{slot} {number}\"")
    return sorted(found)


def build(tag, problems):
    name = f"app/guide/{tag}.md"
    brought = parts(tag, problems)
    text = (ROOT / name).read_text(encoding="utf-8")
    slots = SLOT.findall(text)
    problems += [f"{file}: {name} has no place for \"{slot}\"" for slot, _, file, _ in brought if slot not in slots]
    text = SLOT.sub(lambda m: "\n".join(t for slot, _, _, t in brought if slot == m[1]), text)

    # Blocks of code may hold lines that look like headings.
    out, chapters, code = [], [], False
    for line in text.split("\n"):
        if line.startswith("```"):
            code = not code
        if line.startswith("## ") and not code:
            chapters.append(line[3:])
            line = f"## {len(chapters)}. {line[3:]}"
        out.append(line)
    text = "\n".join(out)
    numbered = {anchor(c): anchor(f"{i}. {c}") for i, c in enumerate(chapters, 1)}
    if len(numbered) < len(chapters):
        problems.append(f"{tag}: two chapters have the same name")
    text = re.sub(r"\]\(#([^)]+)\)", lambda m: f"](#{numbered.get(m[1], m[1])})", text)
    return text.replace(CONTENTS, "".join(f"{i}. [{c}](#{anchor(f'{i}. {c}')})\n" for i, c in enumerate(chapters, 1)))


def main():
    problems = []
    for tag, folder in TAGS.items():
        text = build(tag, problems)
        file = folder / "user-guide.md"
        if "--check" in sys.argv:
            if file.read_text(encoding="utf-8") != text:
                problems.append(f"{file.relative_to(ROOT)} is not what its parts make: change those and run tools/build_user_guide.py")
        elif not problems:
            file.write_text(text, encoding="utf-8")
    for p in problems:
        print(p)
    sys.exit(1 if problems else 0)


if __name__ == "__main__":
    main()
