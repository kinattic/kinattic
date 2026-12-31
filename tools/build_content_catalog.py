#!/usr/bin/env python3
"""Checks every content pack in content/packs and external-packs, and writes content/catalog.json.

Run it after adding or changing a pack, or a translated document in docs/<tag>/ (it copies
those into the language pack for <tag>):

    python3 tools/build_content_catalog.py            # write the catalog
    python3 tools/build_content_catalog.py --check    # only report problems (exit code 1)

Format description: docs/content-packs.md
"""
import hashlib
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / "content"
SECTIONS = ["foods", "exercises", "routines", "rideWorkouts", "runWorkouts", "runPlans", "activities", "plans", "meals", "languages",
            "trackingRules", "heartRateZones", "recordDistances", "aiModels", "planIdeas", "workoutSources", "foodSources", "exerciseSources"]
# Order the app lists packs (and their items) in; packs not named here follow alphabetically.
ORDER = ["rides-starter", "rides-short", "runs-standard", "run-plans-standard",
         "exercises-standard", "foods-common", "activities-standard",
         "training-rules-standard", "ai-planner-standard", "workout-sources-standard", "food-sources-standard", "exercise-sources-standard"]


def check(path, pack):
    problems = []
    if pack.get("format") != "fittrack-pack" or pack.get("formatVersion") != 1:
        problems.append('needs "format": "fittrack-pack" and "formatVersion": 1')
    if not re.fullmatch(r"[a-z0-9][a-z0-9._-]{0,79}", pack.get("id", "")):
        problems.append("id must be lower case letters, digits, dots, dashes or underscores")
    if pack.get("id") != path.stem:
        problems.append("file name must be the pack id")
    if not isinstance(pack.get("version"), int) or pack["version"] < 1:
        problems.append("version must be a whole number from 1")
    if not pack.get("name"):
        problems.append("name is missing")
    for section, items in pack.get("content", {}).items():
        if section not in SECTIONS:
            problems.append(f"unknown section {section}")
            continue
        key = "name" if section == "activities" else "id"
        ids = [i.get(key) for i in items]
        if None in ids:
            problems.append(f"{section}: every item needs {key}")
        for i in sorted({i for i in ids if i and ids.count(i) > 1}):
            problems.append(f"{section}: {i} appears twice")
    return problems


def embed_docs(path, write=True):
    """Copies docs/<tag>/*.md (the translated user guide and quick start) into the language
    pack for <tag>, so the pack file the app ships carries its own documents."""
    pack = json.loads(path.read_bytes())
    changed = False
    for item in pack.get("content", {}).get("languages", []):
        folder = ROOT.parent / "docs" / item.get("id", "")
        if not item.get("id") or not folder.is_dir():
            continue
        docs = {md.name: md.read_text(encoding="utf-8") for md in sorted(folder.glob("*.md"))}
        if item.get("docs") != docs:
            item["docs"] = docs
            changed = True
    if changed and not write:
        print(f"{path.name}: documents in docs/ changed: run tools/build_content_catalog.py")
        return True
    if changed:
        path.write_text(json.dumps(pack, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
        print(f"{path.name}: documents updated from docs/")
    return False


def main():
    entries, failed, seen = [], False, {}
    external = sorted((ROOT.parent / "external-packs").glob("*/*.json"))
    for path in sorted((ROOT / "packs").glob("*.json")) + external:
        failed |= embed_docs(path, write="--check" not in sys.argv)
        raw = path.read_bytes()
        pack = json.loads(raw)
        problems = check(path, pack)
        for section, items in pack.get("content", {}).items():
            for i in items:
                k = (section, i.get("name" if section == "activities" else "id"))
                if k in seen:
                    problems.append(f"{section}: {k[1]} is also in {seen[k]}")
                seen[k] = path.name
        for p in problems:
            print(f"{path.name}: {p}")
        failed |= bool(problems)
        entry = {
            "id": pack["id"], "version": pack["version"], "file": f"external/{path.parent.name}/{path.name}" if path in external else f"packs/{path.name}",
            "sha256": hashlib.sha256(raw).hexdigest(),
            "contents": {s: len(i) for s, i in pack["content"].items()},
        }
        if path in external:
            entry["external"] = True  # installed as a file on first start
        entries.append(entry)
    entries.sort(key=lambda e: (ORDER.index(e["id"]) if e["id"] in ORDER else len(ORDER), e["id"]))
    text = json.dumps({"format": "fittrack-catalog", "formatVersion": 1, "packs": entries}, indent=2) + "\n"
    out = ROOT / "catalog.json"
    if failed:
        sys.exit(1)
    if "--check" in sys.argv:
        if not out.exists() or out.read_text() != text:
            print("catalog.json is out of date: run tools/build_content_catalog.py")
            sys.exit(1)
        return
    out.write_text(text)
    print(f"{len(entries)} packs, " + ", ".join(f"{e['id']} v{e['version']}" for e in entries))


if __name__ == "__main__":
    main()
