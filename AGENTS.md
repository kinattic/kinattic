# AGENTS.md

How to work on KinAttic, for coding agents (and people). Read this before you change anything.
The detailed contract for plugins is [docs/plugin-api.md](docs/plugin-api.md); this file tells you
where things are, which rules the owner has set, and what has to be done for a change to count as finished.

## What the app is

KinAttic is an Android app (Kotlin, Jetpack Compose) that brings fitness data from many independent
sources into one place: workouts (trainer rides, outdoor rides, runs, gym), food, weigh-ins, bands and
watches, heart rate straps, power meters. **Almost everything is a plugin.** The app core only stores
records, draws the shell (tabs, Home, settings) and connects plugins with each other. It never names a
sport or a device.

There are two kinds of plugins:

| Kind | What it is | Where |
| --- | --- | --- |
| **Built-in** | Kotlin modules shipped with the app. Use one when you need live tracking, a proprietary protocol, Android APIs or screens of its own | `plugins/<name>/core` (pure Kotlin) and `plugins/<name>/android` |
| **Installable** | One `.fittrack` JSON file: descriptions, safe formulas and, for a device with its own Bluetooth protocol, sandboxed JavaScript. No signing, installed by opening the file | `plugins/examples/`, watches built from `plugins/watches/` |

Prefer an installable plugin whenever the file format can express what you need. Users can share it,
and it cannot reach their data, the network or the phone.

## Repository map

| Path | What it holds |
| --- | --- |
| `plugin-api/` | The contract only: `SourcePlugin`, `PluginManifest`, measurements, `DataKind`, `tr()` (I18n.kt). Pure Kotlin |
| `plugin-kit/` | Reads and checks `.fittrack` files (`PluginConformance`, `ManifestConformance`), the device script sandbox (`DeviceCode.kt`), the `checkPlugin` task |
| `content/` | Content packs (workouts, exercises, foods, plans, language packs), `.fittrack` sharing files, JSON helpers (`ShareFile.kt`) |
| `shared/core` | Calculations several plugins use: sensor fusion, body composition, free web searches, GPS tracking, zones, GPX, plans (`app.fittrack.plugin.plan`), `PageOrders`, `Favorites`, `Network` |
| `shared/android` | Android helpers for plugins: Bluetooth (`DeviceLink`), `PluginFiles`, `pluginScope`, workout notification, `WeighInPlugin`, `BandLink` |
| `shared/fit` | FIT file reader (Gadgetbridge code, AGPL) |
| `insights/` | Daily totals, energy balance, goals, texts for the AI (`PromptTexts`) |
| `ui/` | The design system: `FitTheme`, `FitColors`, cards, `ReorderableFeed`, `ChipRows`, `SettingsSheet`, `WorkoutCard`, `ThisWeekCard`, `PluginScreens` |
| `plugins/` | Built-in plugins (`smarttrainer`, `bikeride`, `run`, `homegym`, `nutrition`, `scale`, `planner`, `healthconnect`, `phone`, `sensors`), sources of the watch plugin files (`watches`) and the example plugin files (`examples`) |
| `app/` | The core: `FitTrackApp.kt` (creates the plugins), `plugins/BuiltInPlugins.kt`, `shell/` (tabs, pages), `Navigation.kt`, `RecordStore.kt`, backup, update check, docs screen, widgets |
| `app/guide`, `plugins/*/guide` | Sources of the user guide in `en.md`, `es-419.md`, `de.md` |
| `docs/` | User guide (generated), quick start, plugin API, content packs, calories, licenses. Spanish and German copies in `docs/es-419/` and `docs/de/` |
| `external-packs/` | Default content installed on first start |
| `whats-new/` | One note per change a user can notice (see below) |
| `tools/` | Python scripts: user guide, content catalog, watch plugins, language packs, release notes, quick start video |

Every module has its own `src/test`. Most app behaviour is covered by Robolectric tests in
`app/src/test/kotlin/app/fittrack/app/`.

## Build and test

Needs JDK 17+ and the Android SDK (compileSdk 37.2, build-tools 37.0.0). The pure Kotlin modules build
without the SDK:

```
./gradlew -PjvmOnly=true :plugin-kit:test :shared:core:test     # no Android SDK needed
./gradlew :app:testDebugUnitTest                                 # the app's Robolectric tests
./gradlew :app:testDebugUnitTest --tests '*ShowHideCardsTest'    # one test class
./gradlew -PjvmOnly=true :plugin-kit:checkPlugin -Pplugin=plugins/examples/tennis.fittrack
```

**Personal data never goes into the repository.** Turn the hooks on once per clone with
`git config core.hooksPath .githooks` (Claude Code sessions do it by themselves through
`.claude/settings.json`). They run `tools/check_private.py` before each commit, on each commit message
and before each push, and refuse keys and secret files, tokens, email addresses (other than noreply and
example ones), phone numbers, pictures with EXIF data and the owner's private words. Those words are never
in the repository: they live in `.git/info/private-words` of each clone and in the `PRIVATE_WORDS` secret for CI. Commit as a noreply address, never with `--no-verify`. CI runs the same check.

The full list of test tasks and checks CI runs is at the top of `.github/workflows/android-apk.yml`
(`TESTS` and `CHECKS`). Before you push, run the checks locally:

```
python3 tools/check_private.py --all
python3 tools/build_user_guide.py --check
python3 tools/build_content_catalog.py --check
python3 tools/build_watch_plugins.py --check
```

Practical notes:

- If Maven Central answers 429, pass `-PmavenMirror=<url>` (for example
  `https://maven-central.storage-download.googleapis.com/maven2`).
- Build test APKs with `:app:assembleRelease -PversionCode=<N>`; debug builds animate slowly. A release
  build needs `-PfittrackSigning=<path to signing.properties>` and stops on purpose without it. Never
  sign with another key (the APK won't install over the user's) and **never commit a key or keystore**.
- An APK you hand to the user must have a higher version code than the one they have installed, but
  never higher than the next CI release would get.
- After a crashed run, `./gradlew --stop` before the next one. Run one language of the docs screenshot
  tests per Gradle call.
- Test tasks are never cached on purpose: many tests read repository files Gradle doesn't track.
- Tests must not sleep through real timeouts: make timeouts settable. Dialogs with text fields never go
  idle in Robolectric, step the clock by hand (see `EverydayTest.step`). Home cards are computed in the
  background, so wait for them.

## Workflow rules of the owner

- **Finished, tested work goes straight to `main`.** No pull requests, no asking to merge. Then say that
  the release is ready to install. If you work in a branch, merge it into `main` when done.
- After a push, check that the CI `test` job passes (releases come out before their tests). If it fails,
  fix it.
- **Don't update the user guide, its pictures or the video with a task.** Only when the owner asks for it
  explicitly; then bring all three languages up to date with everything since the last update. Edit the
  sources (`app/guide`, `plugins/*/guide`), never `docs/user-guide.md` directly, then run
  `python3 tools/build_user_guide.py` and `python3 tools/build_content_catalog.py`.
- **Every change a user can notice adds one file in `whats-new/`** in the same commit:
  `whats-new/<yyyy-mm-dd>-<hhmm UTC>-<what>.json` with `kind` (`new` or `fixed`), `en`, `es-419`, `de`
  (plain user words, at most 250 characters each). Never rename one. Format:
  [whats-new/README.md](whats-new/README.md). Tests, build changes and clean-ups get none.
- The license is AGPL-3.0-or-later. Never add a closed-source library (no Google Play services, no
  Firebase). Every new library or data source goes into `docs/licenses.md` (text in
  `docs/license-texts.md`). Don't bundle content without a free license.
- The git history was reset on Dec 27 2026. Never push from a clone made before that.

## Rules that apply to every change

### Nothing hard-coded

- No screen may name a plugin, sport or device. Screens read the plugin list and the manifests.
  `PluginIsolationTest` lists the few app files that may name a plugin; don't add to it.
- Settings belong to the sport, not to the device (power, weight and rest steps are sport settings).
  Devices register themselves and workouts ask for **measurements**, not for devices.
- Lists, numbers and texts a person might want to change go into a content pack, not into code.

### Three languages

- All UI text is written in English and wrapped in `tr("English text", args)` (`{0}` placeholders).
  Never build a sentence from pieces.
- Add every new phrase to **both** bundled packs, `content/packs/language-es-419.json` and
  `content/packs/language-de.json` (Latin American Spanish and German), then run
  `python3 tools/build_content_catalog.py`. `I18nCatalogTest` fails otherwise.
- Keep stored data in English and translate when showing it. Format dates and numbers with
  `I18n.locale`, never `Locale.getDefault()`.
- Android's regex engine rejects a bare `}` that the JVM accepts: escape it (`AndroidRegexTest`).

### A consistent interface

The same action sits in the same place on every page. Build new screens from `ui`:

- Page title: `ScreenHeader`, with actions such as **delete** and share in its upper right corner, never
  at the bottom of a page.
- No screen draws a back button. The phone's back closes one step: every page or step with something
  behind it needs a `BackHandler`. Open pages with the navigator in `app/.../Navigation.kt` (`open`, `openTab`), never by setting
  the screen yourself (`BackButtonTest`).
- Pages are `ReorderableFeed`s, not `LazyColumn`s: `fixed {}` for the title, `card(id, tr("Name"))` and
  `section(id, tr("Name"))` for the rest. Every optional card gets a translated name, so it shows up in
  **Show or hide cards**. Page names and card ids are saved: never rename them.
- Text fields inside a card need `Modifier.keepsLongPress()`. Rows, charts and sliders that move sideways
  need `Modifier.keepsSwipes()` before their scroll modifier.
- Rows of chips use `ChipRows`: one row when they fit, otherwise exactly two rows that scroll left and
  right together, never as many rows as the chips need and never one scrolling row. Don't pass another
  `maxRows`. Filter chips allow several selections, with an **All** chip.
- A collapse button ("Show fewer", "Hide details") stays in view while scrolling (`staysInViewWithin`,
  `FeedSection.toggle`); an expand button only shows at the end of its list.
- Every chart reads values under a finger with `readsByFinger` (`ui` ChartScrub.kt), with `reachesOut()` before
  it and `padding(horizontal = CHART_REACH)` after it, and shows the picked value in place of the current one.
  Never write a chart's own tap or drag code.
- Rows of numbers use `StatRow`. Workouts are `WorkoutCard`s; finished workouts open the one page the app
  owns for every sport (`WorkoutPage`, `LocalWorkoutCharts`). Never build another one.
- Sport settings are a `SettingsSheet` (sliders, switches, applied at once). Every new setting is listed
  in its plugin's `options` so **Search all settings** finds it (`OptionSearchTest`).
- Colors come from `FitColors` or a `ColorPair` while drawing, never from a value kept in a top-level
  `val`. No hard-coded white or black. Check new screens in the light and the dark theme.
- Tabs next to the visible one stay composed but stopped: GPS, scanning or wake locks in a tab use
  `LifecycleStartEffect` or `repeatOnLifecycle`, never `LaunchedEffect` alone.
- Bluetooth permission is asked when something is paired, notifications when a workout starts.

### Saved data and compatibility

- Never rename a saved id, key, file name or format: prefs keys, record ids, tab and start `key`s, card
  ids, plan item names, `whats-new` files.
- Plugin files of every older `api` keep working (`plugin-kit/src/test/resources/older/`). A new or
  stricter conformance rule needs a new `api` number; the update check switches off installed plugins
  that fail it.
- Backups carry every plugin's folders through `dataFolders`. A new kind of file needs an entry there.

## Writing a built-in plugin

The full table of `SourcePlugin` members is in
[Built-in plugins in the code](docs/plugin-api.md#built-in-plugins-in-the-code). In short:

1. **Module.** Put pure logic in `plugins/<name>/core` and Android code and screens in
   `plugins/<name>/android`, and include both in `settings.gradle.kts` (core outside, android inside
   the `if (!jvmOnly)` block). A plugin depends on `plugin-api`, `plugin-kit`, `content`, `shared`,
   `insights` and `ui` only, never on `app` or another plugin. If two plugins need the same code,
   move it to `shared/core` or `shared/android`.
2. **`SourcePlugin`.** Implement at least `manifest`, `status`, `attach` and `detach`. The manifest
   gives `id`, names, `roles` (`SPORT`, `SOURCE`, `WEARABLE`, `CONTROLLER`, `TOOL`), `look` with
   light and dark colors, `produces`, `capabilities`, `reads`, and optionally a `tab` and a Home `start`.
   `ManifestTest` checks it.
3. **Register it** in the `plugins` list in `FitTrackApp.onCreate` and in `app/.../plugins/BuiltInPlugins.kt`.
   Nothing else in the app should change.
4. **Screens.** Implement `PluginScreens` (`ui`): tab, page, `workoutDetails` for what only this sport
   shows on the finished-workout page, editors. Ask the app for anything else through `PluginUiHost`.
5. **Assistant.** If the AI assistant can plan it, implement `PlanSupport`. Give `promptInfo` for what
   the person can attach to AI prompts.
6. **Guide.** Write its chapter in `plugins/<name>/guide/en.md`, `es-419.md` and `de.md`, starting with
   a placement line such as `<!-- chapters 10 -->`. (Writing the plugin's own guide is part of the
   plugin; regenerating the whole user guide is not, see the owner's rules.)
7. **Tests.** Logic tests in `core`, and run `PluginIsolationTest`, `PluginHostTest`, `ManifestTest`,
   `OptionSearchTest` and `I18nCatalogTest` in `app`.

Isolation rules the tests enforce:

- Records are signed with the plugin's id. A plugin can only emit and withdraw its own and only read the
  kinds named in `manifest.reads`.
- Files and settings only through `PluginFiles` (declared `dataFolders`, `cache`, `exports`, `settings`,
  `secrets`). Never `filesDir`, `cacheDir` or `getSharedPreferences`.
- Network only through `Network.open(pluginId, url)` and only with the `NETWORK` capability.
- Background work only in `pluginScope(id, context)`, never a `CoroutineScope(` of its own.
- `manifest.capabilities` must match what the code uses (Bluetooth, location, network, Health Connect).
- Devices: `context.sensors.register(id)`, then `offers`, `show`, `give`; measure only what `wanted`
  holds. Bands and watches implement `WearablePlugin`, scales `WeighInPlugin`.

## Writing an installable plugin (`.fittrack`)

1. Copy the closest example from `plugins/examples/` (see its README) and change the `id`, `author`
   and `description`. Set `api` to the lowest number that has what you use; the newest is
   `PluginFile.API` in `plugin-kit`.
2. Fill in what [docs/plugin-api.md](docs/plugin-api.md) asks for its kind: a sport needs inputs, an
   energy formula (0 to 25 MET) and tests; a device needs a measurement or an effect on the energy
   balance, test packets and, for its own protocol, a script with test conversations.
3. Always bring light and dark colors, a `prompt` block for the assistant, and a `guide` in `en`,
   `es-419` and `de` (Markdown, no pictures). Translate the labels too.
4. Check it until it passes:
   `./gradlew -PjvmOnly=true :plugin-kit:checkPlugin -Pplugin=<file or folder>`.
   The same checks run in the app before every install.
5. Watch plugins are built, not hand-edited: change `plugins/watches/<name>/` (script, `plugin.json`,
   guides, tests), raise `version`, then `python3 tools/build_watch_plugins.py`. In their Rhino scripts
   use `let` instead of `const` in functions, and `var` inside generators.
6. A plugin file only changes on the phone when the user installs it again. After changing one, name
   every file the user must reinstall.

## Changing the plugin API itself

- Keep `plugin-api` the contract only; calculations go to `shared/core`.
- Update [docs/plugin-api.md](docs/plugin-api.md) and its copies in `docs/es-419/` and `docs/de/`, then
  run `python3 tools/build_content_catalog.py` (the language packs carry the docs).
- New requirements for plugin files only with a new `api` number, with an older-file test in
  `plugin-kit/src/test/resources/older/`.

## Checklist before you push

- [ ] The relevant tests pass locally, and the three `--check` scripts pass.
- [ ] New UI text is wrapped in `tr()` and translated in both bundled language packs; catalog rebuilt.
- [ ] A user-visible change has its `whats-new/` note in three languages.
- [ ] No plugin, device or value hard-coded in the app; no saved id renamed.
- [ ] New screens follow the shared components and were looked at in light and dark.
- [ ] New libraries or data sources are listed in `docs/licenses.md`. No secrets or personal data in the commit (the hooks are on).
