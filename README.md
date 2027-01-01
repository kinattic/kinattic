# KinAttic (Android)

<img src="docs/images/kinattic-logo.png" width="220" alt="KinAttic">

**Your fitness, from every device. Kept by you, shared with your kin.**

One app for everything you track: food, weigh-ins and body composition, smart
trainer and outdoor rides, runs, home gym sessions, anything you log by hand,
and what your band or watch records. In English, Latin American Spanish and German. Every data source is a plugin, and the dashboard combines them all.

**Kin** are the people you pass workouts, exercises and plugins around with; the **attic** is your own place at home
where everything you record is kept. Your data stays on your phone: no account, no server, no ads, no tracking, and
the app is free.

## Support the app

KinAttic is free, with no ads and no tracking, and I build it in my spare time. If it is useful to you and you would
like to support it, you can donate with PayPal at [paypal.me/gabeusse](https://paypal.me/gabeusse) or send to **kinattic.fitness@gmail.com**. I will use the money to buy <!-- private-ok: public donation page -->
more equipment to test the app on (trainers, sensors, scales, bands and watches) and to pay for my Claude
subscription, which is what the app is written with. Thank you!

## Contributions

KinAttic was coded entirely with AI. It is a personal project that I build for my own use.

This repository is not open for contributions. I don't have time to review, discuss or maintain changes from others,
so pull requests will most likely go unanswered. This holds most of all for the core of the app (`app/`,
`plugin-api/`, `plugin-kit/`, `shared/`, `ui/`), which I keep small and change as my own needs change, without notice.

Feature requests are welcome, but I will only answer them sporadically, and any feature I take on will be developed
with AI as well.

Everyone is free to fork it and change it as they like, within the terms of the
[AGPL-3.0-or-later license](#license): build your own version, add plugins, take it in another direction. Plugin
files (`.fittrack`) and content packs need no change to the app at all, so you can write and share your own without a
fork.

## Using the app

A narrated quick start video (US English, with captions, about five minutes) starts with what KinAttic stands
for: your data stays on your phone, what you share goes straight to your friends, and the app is free, with no ads
and no tracking. Then it shows how the small core and its plugins work, the built-in plugins, and tennis as an
example of a plugin you install from a file:

[![Quick start video](docs/video/poster-en.jpg)](docs/video/fittrack-quick-start.mp4)

[Watch](docs/video/fittrack-quick-start.mp4) · [captions](docs/video/fittrack-quick-start.srt)

- **[Quick start guide](docs/quick-start.md)**: install, set up, first day in five minutes (also in [Español](docs/es-419/quick-start.md) and [Deutsch](docs/de/quick-start.md))
- **[How plugins work](docs/user-guide.md#16-how-plugins-work)**: what the core does, built-in and installed plugins, content and language packs, with tennis as the example
- **[User guide](docs/user-guide.md)**: every tab, device and setting (including the [ride editor](docs/user-guide.md#5-ride-indoor-and-outdoor), the [run and training plan editors](docs/user-guide.md#6-run) and [backups](docs/user-guide.md#12-backup-restore-and-reset)), how the numbers are worked out, troubleshooting. Also in [Español](docs/es-419/user-guide.md) and [Deutsch](docs/de/user-guide.md); the app shows the guide in its own language under Settings › User guide
- **[Content packs and `.fittrack` files](docs/content-packs.md)**: share workouts, routines, plans and foods, or write your own packs ([example file](docs/examples/Back%20and%20triceps.fittrack)), also in [Español](docs/es-419/content-packs.md) and [Deutsch](docs/de/content-packs.md)
- **[Plugin guide](docs/plugin-api.md)**: add a sport or a measuring device with one file, what it must provide, and the checks it has to pass ([examples](plugins/examples)), also in [Español](docs/es-419/plugin-api.md) and [Deutsch](docs/de/plugin-api.md)
- **[How calories are calculated](docs/calories.md)**: every formula and MET value by activity, worked examples and the studies behind them (also in [Español](docs/es-419/calories.md) and [Deutsch](docs/de/calories.md))
- **[Compatible devices](docs/user-guide.md#18-compatible-devices)**: trainers, sensors, scales, bands and watches, and what has been tested

Get the app: open **Releases › Latest build** on your Android phone and tap the APK.

<p>
<img src="docs/images/home.png" width="180" alt="Home">
<img src="docs/images/food.png" width="180" alt="Food">
<img src="docs/images/ride.png" width="180" alt="Ride">
<img src="docs/images/history.png" width="180" alt="History">
</p>

The docs screenshots are rendered from the real app with sample data by
`app/src/test/.../DocsScreenshots.kt`;
`tools/make_quick_start_video.py` turns them into the video. To refresh both after UI changes, see
[Updating the docs media](#updating-the-docs-media).

---

## Modules

How they fit together: a plugin is built on the shared modules and never knows the app or another plugin, and the shared
modules know no plugin. `PluginIsolationTest` in `app` checks this on every push. What plugins and the app
owe each other is in [Built-in plugins in the code](docs/plugin-api.md#built-in-plugins-in-the-code), and what keeps them
apart in [What keeps plugins apart](docs/plugin-api.md#what-keeps-plugins-apart).

- `content` — pure Kotlin. Workouts, exercises, foods, plans and activities as
  JSON files (`external-packs/`, installed on first start and the user's to
  change; language packs in `content/packs/`), installing them, and the `.fittrack`
  share files. Format: [docs/content-packs.md](docs/content-packs.md).
- `plugin-kit` — pure Kotlin. Plugins people install as a file: the sport and
  device formats, their formulas, live tracking, the locked-up JavaScript of devices
  with their own Bluetooth protocol, and the conformance checks, which the app runs
  on every install. Check a file with
  `./gradlew -PjvmOnly=true :plugin-kit:checkPlugin -Pplugin=plugins/examples`.
  Guide: [docs/plugin-api.md](docs/plugin-api.md), examples: `plugins/examples`.
- `plugin-api` — pure Kotlin. `SourcePlugin`, `PluginManifest`, and the record
  envelope (`SampleRecord`, `SeriesRecord`, `SessionRecord`, with `Provenance`)
  that every plugin writes. `SensorHub` brings devices and workouts together, and `DataFolder`
  says what a plugin keeps in files. A plugin also says here what it is recording, deletes and recalculates
  its own sessions, and hears when it is turned off. The app's list of built-in plugins is
  `app/plugins/BuiltInPlugins.kt`: see
  [Built-in plugins](docs/plugin-api.md#built-in-plugins-in-the-code).
- `shared/core` — pure Kotlin. What several sports need, once: GPS distance with
  auto-pause and splits (`MovementTracker`), its rules, units and formats, heart rate
  zones, GPX, JSON files on disk, Bluetooth packet reading, the workout search sources.
- `shared/android` — the same for Android: Bluetooth links (`GattClient`, `DeviceLink`,
  `BleScanner`), the GPS source, the recorder behind runs and rides
  (`MovementController`), the notification that keeps a workout going, the voice coach.
- `plugins/smarttrainer/core` — pure Kotlin, no Android. BLE decoders/encoders
  (FTMS, Cycling Power, CSC, Heart Rate), ride engine, workouts, TCX, mapping a
  ride to records. Unit tested.
- `plugins/smarttrainer/android` — `SmartTrainerController`,
  `RideService` (foreground), `SmartTrainerPlugin`, the workout library, and the ride screens,
  charts and ride editor.
- `plugins/bikeride/core` and `plugins/bikeride/android` — outdoor bike rides with GPS on the Ride tab, next to trainer rides:
  distance, climbing, energy, the ride store, GPX export and `BikeRideService`.
- `plugins/sensors/android` — heart rate straps, power meters, and speed and cadence sensors, shared by every
  workout (`BleSensorHub`).
- `plugins/phone/android` — the phone itself as a source: it counts steps and finds walks on days the band or watch
  stayed at home, without counting anything twice.
- `plugins/nutrition/core` — pure Kotlin nutrition source plugin: built-in
  food catalog (USDA-based, per 100 g), custom foods, food log, quick add,
  weigh-ins, body profile, weight and calorie goals, suggested calorie target.
  Everything except custom foods is stored as records in the shared store
  (meals are `SessionRecord(activity = MEAL)` with `DIETARY_ENERGY` and macros).
- `plugins/nutrition/android` — the plugin's Compose screen (food diary, goals & body).
- `plugins/homegym/core` — pure Kotlin home gym plugin: exercise catalog
  (560 exercises from the content packs, plus custom ones), routines with planned sets and per-exercise rest,
  the workout engine (weight, reps or time per set, rest timer, workout clock),
  MET-based energy estimate (2024 Compendium of Physical Activities, body
  weight from the newest weigh-in), and the STRENGTH session record with
  ACTIVE_ENERGY_BURNED, STRENGTH_VOLUME, SETS and REPETITIONS. Unit tested.
- `plugins/homegym/android` — the Gym tab: routines, exercise picker, live
  workout screen, summary and history, plus `WorkoutService`, a foreground
  service that keeps the clock in the notification and beeps and vibrates
  when a rest ends, also with the screen off.
- `plugins/run/core` — pure Kotlin running plugin: GPS distance with accuracy,
  jump and jitter filtering, auto-pause, moving time, live and average pace,
  per km/mile splits, laps, filtered elevation gain, step cadence, treadmill
  distance (foot pod or steps x calibrated stride), structured workouts and two
  training plans (Start running 5K, faster 10K) with target paces from an
  equivalent 5K (Riegel), best efforts and personal records, heart rate zones,
  energy (heart rate, else ACSM running equation), GPX export and the RUNNING
  session record. Unit tested.
- `plugins/run/android` — the Run tab: start card (outdoor/treadmill/walk, free,
  distance or time goal), weekly distance goal, plans, workouts, records, live run
  screen, run summary with route, splits, pace, heart rate and zones; plus
  `RunService` (location foreground service) and a text to speech voice coach.
- `plugins/scale/core` — pure Kotlin Renpho smart scale plugin (ES-CS20M
  family: sold as ES-20M / ES-CS20M, ES-26M, ES-30M, ES-32MD, Elis 1, R-A012 ...).
  Speaks all three protocols those scales ship with, picked per unit from the
  advertisement and GATT services: QN (service FFF0/FFE0, request/reply
  handshake, guest profile so on-device body fat works without touching the
  Renpho app's users), `55 AA` (service 1A10) and broadcast-only (weight in the
  advertisement). Weigh-ins become `BODY_WEIGHT` samples, plus `BODY_FAT` when
  the scale measured impedance and a body profile exists. Frame layouts and the
  body fat formula follow the MIT-licensed
  [renpho-escs20m](https://github.com/ronnnnnnnnnnnnn/renpho-escs20m) library;
  its published captures are the unit test vectors.
- `plugins/scale/android` — scanning (while the app is visible, filtered to the
  paired scale), pairing, the GATT session, and the "Weigh in" screen. Uses
  the Bluetooth link of `shared/android`.
- `plugins/planner/core` — pure Kotlin AI assistant ("plan plugin"): turns the
  shared store into a compact summary of the person (profile, weight trend,
  goals, last 4 weeks of workouts, 2-week food log), builds the prompt from the
  installed plugins' capabilities (trainer FTP, gym exercise ids, food catalog
  ids), calls Anthropic, OpenAI, Gemini or OpenRouter over plain HTTPS, parses
  the JSON plan, and enforces spending limits (monthly USD budget, requests per
  day, output tokens per request; checked against the worst-case cost before
  each call). Photos, PDFs and text files attached to a request (`AiAttachment` in
  `plugin-api`, picked with `ui/AttachmentPicker.kt`) go out in each provider's own
  format and count towards that cost. Speech is written out by Android's on-device
  recognizer (`ui/VoiceInput.kt`), or by the selected AI provider when that is switched on (`VoiceNote.kt`). Unit tested with a fake
  transport.
- `plugins/planner/android` — Assistant tab (the last tab): request box, horizon
  (today, 3 days, 1/2/4 weeks), plan cards with actions, saved plans, settings
  (provider keys encrypted with the Android Keystore, model picker, limits,
  usage). `app/PlannerBridge.kt` turns planned rides into trainer workouts,
  strength days into gym routines and meals into food log entries.
- `shared/core` package `health` — pure Kotlin import rules for what a band or
  Health Connect holds, used by Health Connect and by watch plugins: daily steps, distance, heart
  rate (avg/min/max), resting heart rate and SpO2 become `SampleRecord`s; sleep
  becomes a `SLEEP` session with stage minutes; workouts become sessions with
  active kcal, distance and heart rate; weight and body fat become samples
  (skipping weigh-ins the scale plugin already saved). Each sync is idempotent: ids
  are `<source>-<kind>-<key>~<stamp>`, changed values retract the old record, and
  deletes at the source carry over within the span read. Unit tested.
- `plugins/watches` — the sources of four plugins that people install from a file and that are not part of the
  app: `plugins/examples/garmin-watch.fittrack` (Garmin watches and Edge bike computers),
  `huawei-band.fittrack`, `amazfit-watch.fittrack` (Amazfit watches with Zepp OS) and `xiaomi-watch.fittrack` (Xiaomi
  watches on classic Bluetooth, such as the Watch S5); the last two not yet tried on a real one). `script.js` (with `common.js`) does the talking, `plugin.json` and `guide.*.md` are the rest
  of the file, and `python3 tools/build_watch_plugins.py` puts it together. Ported from Gadgetbridge, **AGPL-3.0**, see
  `plugins/watches/NOTICE.md`. Tested against simulated watches and a band.
  In the app, `plugins/Watch.kt` keeps a paired watch connected while the app is open or a workout runs, syncs it and
  feeds live heart rate into every workout, `ui/WatchScreen.kt` is its page, and `WatchStore` (`shared/core`)
  keeps what was read. None of them knows a watch by name.
- `shared/fit` — pure Kotlin reader of FIT files (workouts, daily data, sleep), which many watches save. What the
  messages mean follows Gadgetbridge, so it is AGPL-3.0 too.
- `plugins/healthconnect/android` — Health Connect reader (read-only
  permissions, aggregates per day and per workout), sync on app open (at most
  every 15 min; first sync covers 30 days), and the "Band and watch (Health Connect)" page with
  Gadgetbridge setup steps for bands KinAttic doesn't connect to itself. Health Connect copies are
  marked `deviceKind = "aggregator"`, and the dashboard counts a copied workout
  that overlaps a direct one only for the time left over (e.g. the band also logged a trainer ride).
  What the band measured meanwhile goes into the direct workout: `app/WorkoutFusion.kt`.
- `ui` — shared look and feel (card-based light and dark theme, `Theme.kt`, cards, stats, rings, line
  icons). The app and every plugin screen use it so they look like one app.
- `insights` — pure Kotlin dashboard logic over the shared store: daily
  intake / burn / balance, 7-day history, workouts from any plugin, weight
  progress and projections with a probable range (`WeightProjection.kt`: weigh-in trend and energy balance;
  resting burn by Mifflin-St Jeor). Unit tested.
- `app` — Compose host app. `FitTrackApp` creates the plugins, `plugins/PluginHost.kt` stands between them and
  the app (each only touches its own records, and one that fails leaves the rest running), `shell/` holds the
  bottom bar, the tabs and the pages, and `Navigation.kt` where back goes. All plugins
  write to one `RecordStore` (`records.jsonl`, append-only, retractions for
  deletes) that plugins and the dashboard observe via `PluginContext.records`.

## Build

Needs JDK 17+ and the Android SDK (compileSdk 37.2, build-tools 37.0.0). [AGENTS.md](AGENTS.md) has the rules and checks
for working on the code.

```
./gradlew :plugins:smarttrainer:core:test      # protocol + ride logic tests
./gradlew :plugins:watches:test :shared:fit:test   # Garmin and Huawei plugins, simulated watches
./gradlew :plugins:nutrition:core:test :insights:test   # nutrition + dashboard tests
./gradlew :app:assembleDebug                   # APK in app/build/outputs/apk/debug
./gradlew -PjvmOnly=true :plugins:smarttrainer:core:test   # no Android SDK needed
```

`-PmavenMirror=<url>` swaps Maven Central for a mirror if you're rate-limited.

## License

KinAttic, Copyright (C) 2026 Juan Fernando Eusse and the KinAttic contributors.

This program is free software: you can redistribute it and/or modify it under the terms of the GNU Affero General
Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any
later version. It comes without any warranty. See [LICENSE](LICENSE) for the full text.

[What KinAttic is made of](docs/licenses.md) lists the code, libraries and data of others and their licenses, and
[License texts](docs/license-texts.md) has those in full. Both come with the app. Whoever adds a library or a data
source adds it there, and only takes what may be combined with the AGPL.

- `shared/fit/` and `plugins/watches/` are based on [Gadgetbridge](https://gadgetbridge.org) (AGPL-3.0-or-later, see
  `NOTICE.md` in each). The app contains `shared/fit/`, which is why all of it is under the AGPL. Closed-source
  libraries, such as Google Play services, can't be part of it.
- The Bluetooth code was written from the Bluetooth SIG specifications. The trainer ride was ported to Kotlin from
  the ideas of [Bullwatt](https://github.com/canssens/bullwatt) (AGPL-3.0), in code of its own and without any of its
  workouts (see [What KinAttic is made of](docs/licenses.md)).

KinAttic is not a medical device. What it measures and works out are estimates, not medical advice. Zwift, Garmin,
Huawei, Renpho and other product names belong to their owners, who neither made nor endorse KinAttic.

## Publishing APKs (GitHub Actions)

`.github/workflows/android-apk.yml` builds the APK on every push to `main` and
replaces the rolling **latest** pre-release with it. The tests run after that, on
a second machine: the release is already out, and its title and notes say if they
failed. The notes also list what's new since the release before, from the files in
[`whats-new/`](whats-new/README.md): a change that users can notice brings one. The app shows the same list after an
update. Pushing a tag like `v0.2.0` creates a versioned release, which does wait for the tests. Each build's
versionCode is the run number plus 400, and its version name is `0.1.<versionCode>`.

Every APK that is passed on is signed with the same key, so a new one installs over the previous one and keeps the
data. The key is not in this repository. On GitHub it comes from four secrets of the repository (`SIGNING_KEYSTORE_BASE64`,
`SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`); elsewhere `-PfittrackSigning=<file>` names a
properties file with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Without it, debug builds get the
machine's own debug key and a release build stops. If you fork KinAttic, make a key of your own:
`keytool -genkeypair -keystore my.keystore -alias my -keyalg RSA -keysize 2048 -validity 10000`.

## Tested on real devices

Confirmed working with KinAttic on real hardware:

| Device | What it does in KinAttic |
| --- | --- |
| Van Rysel D100 smart trainer (`VANRYSEL-HT`) | Trainer rides over Bluetooth FTMS: power and target power (ERG). It reports no cadence |
| Garmin HRM 200 chest strap | Live heart rate in every workout (Bluetooth Heart Rate profile) |
| Huawei Band 4 Pro | Paired straight with KinAttic through its installable plugin: live heart rate, steps, sleep, workouts, SpO₂ measured on the band |
| Zwift Click v2, right controller | Its buttons do what each sport links them to, such as power up and down or pause (installable plugin) |

The other devices are covered by tests with recorded or simulated devices;
[Compatible devices](docs/user-guide.md#18-compatible-devices) says what is known about each.

## Widgets

`app/.../widget/FitWidgets.kt` draws a widget with today's calories (ring against the daily goal), burn, weight trend and the week's workouts, plus shortcuts to the first three tabs whose plugins offer one and are on (Food, Gym and Ride by default). It refreshes whenever the record store changes and every 30 minutes.

- Home screen: long-press the home screen > Widgets > KinAttic (4x2, resizable).
- Galaxy Z Flip cover screen: Settings > Cover screen > Widgets > KinAttic. `CoverScreenWidget` carries Samsung's `com.samsung.android.appwidget.provider` meta-data (`display="sub_screen"`), and its taps open the app on the cover screen.

## Updating the docs media

```
# 1. Render the screenshots (Robolectric, sample data) at full size
./gradlew :app:testDebugUnitTest --tests 'app.fittrack.app.DocsScreenshots' -Pscreenshots=/tmp/shots

# 2. Build the video (see the script's header for the voice model it needs)
python3 tools/make_quick_start_video.py en docs/video/fittrack-quick-start.mp4

# 3. Copy the screenshots to docs/images at 540 px wide, and grab a new poster:
ffmpeg -ss 25 -i docs/video/fittrack-quick-start.mp4 -frames:v 1 -vf scale=640:-1 docs/video/poster-en.jpg
```

The user guide is put together from its parts: the app's own chapters are in `app/guide/`, those of each
built-in plugin in `plugins/<plugin>/guide/`, one file per language. Change them there and run
`python3 tools/build_user_guide.py`, which writes `user-guide.md` in `docs/`, `docs/es-419/` and `docs/de/`.

The Spanish and German guides live in `docs/es-419/` and `docs/de/` and travel
inside the two language packs. After changing the English guide, change both
translations too, then:

```
# Their screenshots (one language per Gradle call), copied at 540 px wide to docs/<tag>/images
./gradlew :app:testDebugUnitTest --tests '*.DocsScreenshotsSpanish' -Pscreenshots=/tmp/shots   # /tmp/shots/es
./gradlew :app:testDebugUnitTest --tests '*.DocsScreenshotsGerman' -Pscreenshots=/tmp/shots    # /tmp/shots/de
# Copy the documents into the language packs
python3 tools/build_content_catalog.py
```

The screenshot tests are skipped in normal test runs and CI; they only run when
`-Pscreenshots` is given. Settings sheets and dialogs are captured by stepping the
Compose clock by hand (their text fields never go idle in Robolectric).

The scenes, on-screen text and narration of the video are in
`tools/quick_start_scenes.py`; scenes stretch to fit the narration, and captions
(burnt in, plus an `.srt` next to the video) follow the spoken sentences. The voice
is generated offline with Kokoro (`af_heart`, US English). `SPOKEN` in the scenes
file respells names the voice would misread (OpenAI, APK…) without changing the
captions. The script can still make Spanish and German versions (Piper voices),
but they are no longer published.
