#!/bin/sh
# Builds the watch app with Zepp's zeus tool and writes ../watch-app.zip, the file the watch installs.
# Needs Node.js. Run from anywhere; see README.md.
set -e
cd "$(dirname "$0")"
ZEUS="${ZEUS:-npx --yes @zeppos/zeus-cli@1.10.3}"

# zeus asks Zepp for its list of devices first. Where that is blocked, give it one with the watches this app is for.
if [ ! -f "$HOME/.zepp/.zeus_devices" ]; then
  mkdir -p "$HOME/.zepp"
  printf '1.10.3' > "$HOME/.zepp/.zeus_version"
  python3 - <<'PY'
import json, os
def dev(name, code, source, pid, ver):
    return {"productName": name, "code": code, "deviceSource": source, "value": {
        "code": code, "productId": pid, "productVersion": ver, "shape": "round",
        "screen": {"size": "480*480", "previewSize": "480*480", "iconSize": 248}, "pixelDensity": 326,
        "chip": {"manufacturer": "bes"}, "os": {"version": "5.0", "apiLevel": "4.2", "apiLevelLimitMin": "3.0.0"}}}
devices = [dev("Amazfit Balance 2", "balancetwo%d" % i, s, 37377, v) for i, (s, v) in enumerate([(9568512, 0), (9568513, 1), (9568515, 3)])]
devices += [dev("Amazfit Balance 2 XT", "balancetwoxt%d" % i, s, 40961, v) for i, (s, v) in enumerate([(10486016, 0), (10486017, 1), (10486019, 3)])]
devices += [dev("Amazfit Active Max", "activemax%d" % i, s, 42241, v) for i, (s, v) in enumerate([(10813697, 1), (10813699, 3)])]
json.dump({"version": "1.10.3", "expiredTime": 4102444800000, "devices": devices}, open(os.path.expanduser("~/.zepp/.zeus_devices"), "w"))
PY
fi

rm -rf dist
$ZEUS build
# The .zab holds a .zpk, which holds device.zip: the part for the watch.
work=$(mktemp -d)
unzip -q -o dist/*.zab -d "$work"
unzip -q -o "$work"/*.zpk -d "$work/zpk"
cp "$work/zpk/device.zip" ../watch-app.zip
rm -rf "$work"
echo "wrote ../watch-app.zip ($(wc -c < ../watch-app.zip) bytes)"
