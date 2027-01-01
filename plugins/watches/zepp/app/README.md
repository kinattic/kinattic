# KinAttic watch app for Zepp OS

The training screen that the Amazfit plugin (`amazfit-watch.fittrack`) installs on the watch. It shows the workout
running in KinAttic on the phone (any sport: its numbers, the current step and what comes next) and has a button for
each action the sport offers, such as pause, next interval, or tick the set.

- `app.json`, `app.js`, `page/index.js`: the app. No images besides the icon, so that it fits every Zepp OS chip.
- The phone side is in `../script.js` (look for "the watch app").

## How it talks to the phone

Each message is one Zepp OS app message: the 16-byte header that every mini program uses (flag 1, version 1, type,
device port, side port, app id, 0, all little endian) and, for type 4, one JSON object in UTF-8. Type 1 is the
handshake: the watch sends it with side port 0 until the phone answers with one of its own.

| From | Message |
| --- | --- |
| watch | `{"m":"hello"}` once the phone answered the handshake; the phone answers with the workout |
| phone | `{"m":"workout","w":{...}}` at every change, `"w": null` when none runs |
| watch | `{"m":"act","id":"next_step"}` when the person taps a button |

`w` holds `t` (title), `p` (paused), `s` (seconds so far), `v` (values as `[label, value, unit, target]`), `st` (step:
`l` label, `r` seconds left, `f` part done, `n` next) and `a` (actions as `[id, label]`).

## Building it

Needs Node.js and the Zepp OS tool `@zeppos/zeus-cli` (Apache-2.0). It downloads a list of devices from Zepp the first
time; where that is blocked, `build.sh` writes one for the Balance 2 and the Active Max.

```
./build.sh          # builds dist/*.zab and writes ../watch-app.zip (what the watch installs)
python3 ../../../../tools/build_watch_plugins.py
```

Raise `version.code` in `app.json` and `appVersion` in `../plugin.json` with every change, so that the plugin sends it
to watches that have an older one.
