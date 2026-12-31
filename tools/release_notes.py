#!/usr/bin/env python3
"""The "What's new" part of a GitHub release, in Markdown, from the files in whats-new/.

    python3 tools/release_notes.py <commit of the release before>

Lists what was added since that commit, then the latest changes before it. When nothing with a note came in, it
lists the commits instead. Needs the git history. Without a known commit it only lists the latest changes.
"""
import json
import pathlib
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
EARLIER = 10


def git(*args):
    r = subprocess.run(["git", "-C", str(ROOT), *args], capture_output=True, text=True)
    return r.stdout.splitlines() if r.returncode == 0 else None


def bullet(path):
    note = json.loads(path.read_text(encoding="utf-8"))
    return f"- {'**Fixed:** ' if note['kind'] == 'fixed' else ''}{note['en']}"


def main():
    before = sys.argv[1] if len(sys.argv) > 1 else ""
    files = sorted((ROOT / "whats-new").glob("*.json"), reverse=True)
    added = git("diff", "--no-renames", "--diff-filter=A", "--name-only", before, "HEAD", "--", "whats-new") if before else None
    names = {pathlib.PurePosixPath(p).name for p in added or []}
    new = [bullet(f) for f in files if f.name in names]
    if not new and before:
        new = [f"- {s}" for s in git("log", "--no-merges", "--format=%s", f"{before}..HEAD") or []]
    earlier = [bullet(f) for f in files if f.name not in names][:EARLIER]
    if new:
        print("### What's new\n" + "\n".join(new))
    if earlier:
        print(("\n" if new else "") + "### Earlier changes\n" + "\n".join(earlier))


if __name__ == "__main__":
    main()
