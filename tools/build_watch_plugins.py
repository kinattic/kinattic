#!/usr/bin/env python3
"""Makes plugins/examples/<name>.fittrack from each folder of plugins/watches.

A folder has plugin.json (everything but what follows), script.js, guide.<language>.md and tests.json, the
conversations with a pretend watch. They are recorded with

    ./gradlew -PjvmOnly=true :plugins:watches:test --tests '*RecordTest.record' -PrecordWatchTests=true

which needs the files made before. So after a change to a script: run this, record, and run this again.

    python3 tools/build_watch_plugins.py [--check]
"""
import base64
import json
import os
import re
import sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
SOURCE = os.path.join(ROOT, "plugins", "watches")
NAMES = {"garmin": "garmin-watch", "huawei": "huawei-band", "zepp": "amazfit-watch", "xiaomi": "xiaomi-watch"}


def read(*path):
    with open(os.path.join(SOURCE, *path), encoding="utf-8") as f:
        return f.read()


def build(folder):
    pack = json.loads(read(folder, "plugin.json"))
    device = pack["content"]["devices"][0]
    device["code"]["script"] = (read(folder, "script.js").rstrip() + "\n\n" + read("common.js").rstrip()).split("\n")
    path = os.path.join(SOURCE, folder, "tests.json")
    device["code"]["tests"] = json.loads(read(folder, "tests.json")) if os.path.exists(path) else []
    guides = sorted(re.match(r"guide\.(.+)\.md$", f).group(1) for f in os.listdir(os.path.join(SOURCE, folder)) if f.startswith("guide."))
    # A watch app of its own (folder app/, built with app/build.sh into watch-app.zip) goes in as base64.
    app = device["code"].get("app")
    if app is not None:
        with open(os.path.join(SOURCE, folder, "watch-app.zip"), "rb") as f:
            app["file"] = base64.b64encode(f.read()).decode("ascii")
    device["guide"] = {tag: read(folder, f"guide.{tag}.md").rstrip().split("\n") for tag in sorted(guides, key=lambda t: (t != "en", t))}
    return json.dumps(pack, ensure_ascii=False, indent=1) + "\n"


def main():
    wrong = []
    for folder, name in NAMES.items():
        out = os.path.join(ROOT, "plugins", "examples", name + ".fittrack")
        text = build(folder)
        if "--check" in sys.argv:
            if not os.path.exists(out) or open(out, encoding="utf-8").read() != text:
                wrong.append(name)
        else:
            with open(out, "w", encoding="utf-8") as f:
                f.write(text)
    if wrong:
        sys.exit(f"{', '.join(wrong)}: run python3 tools/build_watch_plugins.py")


main()
