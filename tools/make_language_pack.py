#!/usr/bin/env python3
"""Makes or updates a FitTrack language pack (.fittrack). See docs/content-packs.md, "Languages".

A new pack lists every phrase of the app with an empty translation, ready to fill in:

    python3 tools/make_language_pack.py --tag fr --name "Français" --english-name French \
        --author "Your name" --out fr.fittrack

Run it again with --update fr.fittrack after an app update: phrases you translated are kept,
new phrases are added empty, and phrases the app no longer uses are dropped. Translations can
also come from a two-column TSV (English<TAB>translation) with --tsv, and translated documents
(docs/user-guide.md and docs/quick-start.md, translated) from a folder with --docs; the app shows
the English ones for documents a pack leaves out. --only-translated leaves
out empty phrases for a smaller file; they show in English either way.

Check the result with: ./gradlew -PjvmOnly=true :plugin-kit:checkPlugin -Pplugin=fr.fittrack
"""
import argparse
import json
import os
import re

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PACKS = os.path.join(ROOT, "content/packs")


def unescape(s):
    return s.replace("\\n", "\n").replace("\\t", "\t")


def app_phrases():
    """Every English phrase of the app: the phrases of the language packs inside the app."""
    out = {}
    for name in sorted(os.listdir(PACKS)):
        if not name.startswith("language-") or not name.endswith(".json"):
            continue
        with open(os.path.join(PACKS, name), encoding="utf-8") as f:
            pack = json.load(f)
        for phrases in pack.get("translations", {}).values():
            for en in phrases:
                out[en] = True
    return list(out)


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--tag", help='language tag, e.g. "fr" or "pt-BR" (from --update if left out)')
    p.add_argument("--name", help='name in the language itself, e.g. "Français"')
    p.add_argument("--english-name", help='English name, e.g. "French" (tells AI models which language to reply in)')
    p.add_argument("--locale", help="locale for dates and numbers, when it differs from the tag")
    p.add_argument("--author", default="")
    p.add_argument("--update", help="existing pack to bring up to date")
    p.add_argument("--tsv", help="extra translations: English<TAB>translation per line")
    p.add_argument("--only-translated", action="store_true", help="leave out phrases with no translation")
    p.add_argument("--docs", help="folder of translated documents (user-guide.md, quick-start.md) to put in the pack")
    p.add_argument("--out", required=True)
    a = p.parse_args()

    pack = {}
    old = {}
    if a.update:
        with open(a.update, encoding="utf-8") as f:
            pack = json.load(f)
        lang = (pack.get("content", {}).get("languages") or [{}])[0]
        a.tag = a.tag or lang.get("id")
        a.name = a.name or lang.get("name")
        a.english_name = a.english_name or lang.get("englishName")
        a.locale = a.locale or lang.get("locale")
        old = pack.get("translations", {}).get(a.tag, {})
    if not a.tag or not re.fullmatch(r"[a-z]{2,3}(-[A-Za-z0-9]{2,8}){0,3}", a.tag) or a.tag == "en":
        p.error('--tag must be a language tag such as "fr" or "pt-BR" (not "en")')
    if not a.name:
        p.error("--name is required for a new pack")

    extra = {}
    if a.tsv:
        with open(a.tsv, encoding="utf-8") as f:
            for line in f:
                line = line.rstrip("\n")
                if "\t" in line:
                    en, text = line.split("\t", 1)
                    extra[unescape(en)] = unescape(text)

    phrases = {}
    for en in app_phrases():
        text = extra.get(en, old.get(en, ""))
        if text or not a.only_translated:
            phrases[en] = text
    # Phrases of content packs (exercise names and the like) the translator added by hand stay.
    for en, text in list(old.items()) + list(extra.items()):
        if en not in phrases and text:
            phrases[en] = text

    item = {"id": a.tag, "name": a.name}
    if a.english_name:
        item["englishName"] = a.english_name
    if a.locale:
        item["locale"] = a.locale
    docs = (pack.get("content", {}).get("languages") or [{}])[0].get("docs", {}) if a.update else {}
    if a.docs:
        docs = {n: open(os.path.join(a.docs, n), encoding="utf-8").read() for n in sorted(os.listdir(a.docs)) if n.endswith(".md")}
    if docs:
        item["docs"] = docs
    pack_id = pack.get("id") or "language-" + a.tag.lower()
    out = {
        "format": "fittrack-pack",
        "formatVersion": 1,
        "id": pack_id,
        "version": pack.get("version", 0) + 1 if a.update else 1,
        "name": pack.get("name") or a.name,
        "description": pack.get("description") or f"FitTrack in {a.english_name or a.name}.",
        "author": pack.get("author") or a.author,
        "content": {"languages": [item]},
        "translations": {a.tag: dict(sorted(phrases.items(), key=lambda kv: kv[0].lower()))},
    }
    for k in ("license", "licenseUrl", "attribution"):
        if pack.get(k):
            out[k] = pack[k]
    with open(a.out, "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False, indent=2)
        f.write("\n")
    done = sum(1 for v in phrases.values() if v)
    total = len(app_phrases())
    print(f"{a.out}: {a.tag}, {done} of {total} app phrases translated")


if __name__ == "__main__":
    main()
