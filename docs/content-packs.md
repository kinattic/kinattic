# Content packs and `.fittrack` files

Everything the app offers to train, eat or log comes from **content packs**:
plain JSON files with workouts, exercises, foods and so on. The same format is
used in these places:

| Where | What |
| --- | --- |
| [`external-packs/`](../external-packs) | The default content: exercises, foods, rides, runs, running plans, activities, training rules, AI models and workout sources. The app carries these files and installs them on first start, offline. From then on they are yours to change, turn off or delete. |
| [`content/packs/`](../content/packs) | The Spanish and German language packs, the only packs that are part of the app. |
| **Add from a .fittrack file** (Plugins) | Packs you or someone else made. |
| The **share** buttons in the app | One workout, routine, run, plan, exercise or food, with whatever it needs. |

A `.fittrack` file is one pack: UTF-8 JSON, at most 5 MB. Nothing is installed
from the internet; new standard packs arrive with app updates.

A complete example to try: [Back and triceps.fittrack](examples/Back%20and%20triceps.fittrack).
New app languages come the same way, as language packs: see [`languages`](#languages).

Plugins that add a sport or a measuring device use the same envelope, with a
`sports` or `devices` section, and are checked before they install. See the
[plugin guide](plugin-api.md).

## The default files

None of this content is in the app's code. Every file below is installed on
first start as if you had added it:

| File | Contents |
| --- | --- |
| `standard/exercises-standard.json` | 560 gym exercises with step-by-step instructions |
| `standard/foods-common.json` | 78 foods |
| `standard/rides-starter.json` | 4 ride workouts |
| `standard/rides-short.json` | 5 ride workouts of 30 minutes or less |
| `standard/runs-standard.json` | 11 runs |
| `standard/run-plans-standard.json` | 2 running plans (5K, 10K) |
| `standard/activities-standard.json` | 16 activities for logging by hand |
| `standard/training-rules-standard.json` | How runs and rides are measured, the five heart rate zones and the distances records are kept for |
| `standard/ai-planner-standard.json` | The AI models with their prices, and the example requests on the Assistant tab |
| `standard/workout-sources-standard.json` | The free GitHub collections the workout search looks in |
| `standard/food-sources-standard.json` | The free food databases the food search looks in |
| `standard/exercise-sources-standard.json` | The free exercise databases the exercise search looks in |

`language-es-419.json` and `language-de.json` hold every phrase of the app in
Latin American Spanish and German. They are language packs like any other (see
[`languages`](#languages)): on by default, and they can be turned off, but not
deleted. English is the only language in the code.

## Changing the default content

Everything happens under **Plugins › Manage**.

| You want to | Do this |
| --- | --- |
| Add your own exercises, foods, workouts... | Write a file with its own `id` and only your items, and add it. It sits next to the default files. Start from [My exercises.fittrack](examples/My%20exercises.fittrack). |
| Change a default file | Share it from its card and save it, edit the text, and add it again. Keep its `id`. The `version` can stay or go up, not down. |
| Take one item off a list | Delete it in the list, or remove it from the file. |
| Hide a whole file | Turn it off. |
| Remove a file | Delete it with the trash can. |
| Get the original back | **Put back**, under **Original content** at the end of the page. It lists the default files you deleted or replaced. |

- **App updates** bring new versions of the default files. They never replace a
  file you changed, and never bring back one you deleted.
- **Routines, plans and history keep working.** An exercise that you changed or
  deleted is still found by what uses it. For this, keep the `id` of an item when
  you change the item.
- **Backups** hold every file as you have it: changed, turned off or deleted. A
  restore brings back exactly that.

## Adding exercises with a file

This is a complete file. Copy it, change the items, save it with the ending
`.fittrack` (or `.json`) and open it with **Add from a .fittrack file**:

```
{
  "format": "fittrack-pack",
  "formatVersion": 1,
  "id": "my-exercises",
  "version": 1,
  "name": "My exercises",
  "content": {
    "exercises": [
      {
        "id": "my-towel-row",
        "name": "Towel Row",
        "muscle": "BACK",
        "equipment": "BODYWEIGHT",
        "kind": "BODYWEIGHT_REPS",
        "met": 3.8,
        "steps": [
          "Loop a towel around a sturdy post and lean back.",
          "Pull your chest to the post.",
          "Lower yourself slowly."
        ]
      }
    ]
  }
}
```

To add more later, extend the list, raise `version` to 2 and add the file again.
The fields are described under [`exercises`](#exercises). Foods, rides, runs and
the rest work the same way, with their own section name.

## The file

```
{
  "format": "fittrack-pack",
  "formatVersion": 1,
  "id": "my-pack",
  "version": 1,
  "name": "My pack",
  "description": "What is in it.",
  "author": "Who made it",
  "license": "", "licenseUrl": "", "attribution": "",
  "content": { "foods": [ ... ], "rideWorkouts": [ ... ] },
  "translations": { "es-419": { "My pack": "Mi paquete" }, "de": { "My pack": "Mein Paket" } }
}
```

| Field | Needed | Meaning |
| --- | --- | --- |
| `format`, `formatVersion` | yes | Always `fittrack-pack` and `1`. A file with a higher number is refused with "update the app first". |
| `id` | yes | Lower case letters, digits, `.`, `-`, `_`; at most 80. Two files with the same id are versions of the same pack. |
| `version` | no (1) | Whole number. A higher one replaces the installed pack, a lower one is refused. |
| `name` | yes | Shown in the app. |
| `description`, `author` | no | Shown before adding and in the list of packs. |
| `license`, `licenseUrl`, `attribution` | no | For content taken from elsewhere. Copied into every file shared from the pack when `license` is set. |
| `content` | yes | Section name to a list of items, see below. |
| `translations` | no | Per language (`es-419`, `de`, or a language the pack adds), English text to translation, for any text in the pack. |

Unknown fields and sections are ignored, and an item the app cannot read is
skipped, so a newer file still shows what an older app understands.

**Rules that keep people's data intact**

- Never change or reuse an item's `id` once a pack is out. Routines, plans and
  history point to it.
- To change a pack, raise its `version`.
- Texts such as names are written in English, with other languages in
  `translations`. Anything not translated is shown as written.

## Sections

Each example is one item of the list.

### `rideWorkouts`

A trainer workout is just a JSON description of its intervals: a name, the total length and a list of phases, each
with the second it starts at and its target power.

```json
{
  "id": "tempo-20",
  "training_name": "Tempo 20",
  "description": "A short tempo block.",
  "duration": 1200,
  "phases": [
    { "start": 0, "ftp_ratio": 0.5, "notes": "Warm up" },
    { "start": 300, "ftp_ratio": 0.85 },
    { "start": 900, "ftp_ratio": 0.5 }
  ]
}
```

`duration` and `start` are seconds, `start` counts from the beginning and must
increase. `ftp_ratio` is the target as a share of FTP (0 to 10; 0.85 = 85 %).

### `runWorkouts`

```json
{
  "id": "four-times-1k",
  "name": "4 x 1 km",
  "description": "Fast kilometres with jogging in between.",
  "category": "Intervals",
  "steps": [
    { "kind": "WARMUP", "effort": "EASY", "durationS": 600 },
    { "kind": "RUN", "effort": "INTERVAL", "distanceM": 1000 },
    { "kind": "RECOVER", "effort": "RECOVERY", "durationS": 120 },
    { "kind": "COOLDOWN", "effort": "EASY", "durationS": 300 }
  ]
}
```

- `kind`: `WARMUP`, `RUN`, `RECOVER`, `WALK`, `COOLDOWN`.
- `effort`: `EASY`, `STEADY`, `TEMPO`, `THRESHOLD`, `INTERVAL`, `REPS`,
  `RECOVERY`, `WALK`. The app turns it into your own pace.
- A step ends after `durationS` seconds or `distanceM` metres; every step needs
  one of the two.

### `runPlans`

```json
{
  "id": "two-week-start",
  "name": "Two week start",
  "description": "Two easy runs a week.",
  "level": "Beginner",
  "weeks": [
    [
      { "id": "two-week-start-w1d1", "name": "Week 1 · Run 1", "category": "Plan", "steps": [{ "kind": "RUN", "effort": "EASY", "durationS": 1200 }] }
    ],
    [
      { "id": "two-week-start-w2d1", "name": "Week 2 · Run 1", "category": "Plan", "steps": [{ "kind": "RUN", "effort": "EASY", "durationS": 1500 }] }
    ]
  ]
}
```

`weeks` is a list of weeks, each a list of runs as in `runWorkouts`. Every run
needs its own id: progress is kept by it. At most 104 weeks of 14 runs; an empty
list is a rest week. `level` is optional; `Beginner`, `Intermediate` and `Advanced`
are shown in the app's language.

### `exercises`

```json
{
  "id": "band-pulldown-straight-arm",
  "name": "Straight-arm Band Pulldown",
  "muscle": "BACK",
  "equipment": "BAND",
  "kind": "BODYWEIGHT_REPS",
  "met": 3.5,
  "steps": ["Fix a band above head height.", "Pull your hands down to your thighs with straight arms."]
}
```

- `muscle`: `CHEST`, `BACK`, `SHOULDERS`, `BICEPS`, `TRICEPS`, `FOREARMS`,
  `CORE`, `QUADS`, `HAMSTRINGS`, `GLUTES`, `CALVES`, `LOWER_BACK`, `TRAPS`, `NECK`,
  `OBLIQUES`, `ABDUCTORS`, `ADDUCTORS`, `FULL_BODY`, `CARDIO`.
- `equipment`: `BARBELL`, `DUMBBELL`, `KETTLEBELL`, `MACHINE`, `CABLE`,
  `BAND`, `PLATE`, `SUSPENSION`, `MEDICINE_BALL`, `EXERCISE_BALL`, `BODYWEIGHT`,
  `CARDIO_MACHINE`, `MACE`, `OTHER`.
- `kind`: what a set records. `WEIGHT_REPS`, `BODYWEIGHT_REPS` (added weight is
  optional) or `DURATION`.
- `met`: effort for the calorie estimate, 1 to 25. Optional.
- `secondary`: a list of the muscles it also trains, with the same names as in `muscle`. Optional.
- `keywords`: a list of other names the search finds it by. They can be translated. Optional.
- `steps`: the how-to, one step per text. Optional.

### `routines`

```json
{
  "id": "pull-day",
  "name": "Pull day",
  "notes": "Leave 1 to 2 reps in reserve.",
  "exercises": [
    { "exerciseId": "bent_over_row_bb", "restSeconds": 120, "sets": [{ "reps": 8, "weightKg": 40 }, { "reps": 8 }] },
    { "exerciseId": "pull_up", "restSeconds": 90, "sets": [{ "reps": 6 }] }
  ]
}
```

`exerciseId` is an id from the standard exercises or from `exercises` in the
same file. A set has `reps` or `durationS` (seconds), and `weightKg` if you want
to suggest a weight.

### `foods`

```json
{ "id": "my.lentil-soup", "name": "Lentil soup", "category": "Meals", "kcal": 72, "proteinG": 4.6, "carbsG": 10.2, "fatG": 1.3, "servingG": 300, "servingLabel": "1 bowl (300 g)" }
```

`kcal`, `proteinG`, `carbsG` and `fatG` are per 100 g. `servingG` is the usual
portion.

### `activities`

```json
{ "name": "Padel", "countsAs": "OTHER", "met": 6 }
```

What **Log activity** on Home offers. Known by `name`, there is no id.
`countsAs`: `RUNNING`, `CYCLING`, `WALKING`, `STRENGTH`, `SWIMMING`, `HIKING`,
`OTHER`. `met` is the effort at a moderate pace, above 1 and up to 25.

### `plans`

```json
{
  "id": "easy-start",
  "title": "Easy start",
  "summary": "One ride and one strength day.",
  "horizon": "THREE_DAYS",
  "days": [
    { "day": 1, "focus": "Ride", "items": [{ "type": "ride", "title": "Easy spin", "durationMin": 30, "phases": [{ "minutes": 30, "ftpPercent": 60 }] }] },
    { "day": 3, "focus": "Strength", "items": [
      { "type": "strength", "title": "Pull", "exercises": [{ "exerciseId": "pull_up", "name": "Pull-up", "sets": 3, "reps": 6, "restSeconds": 90 }] },
      { "type": "meal", "title": "Dinner", "meal": "dinner", "foods": [{ "foodId": "builtin.chicken_breast", "name": "Chicken breast", "grams": 150 }] }
    ] }
  ],
  "tips": ["Drink enough."]
}
```

`type` is `ride`, `run`, `strength`, `sport`, `cardio`, `meal`, `rest` or `note`. `horizon` is
`TODAY`, `THREE_DAYS`, `WEEK`, `TWO_WEEKS` or `MONTH`. Day 1 is the day the file
is added.

Instead of spelling a workout or meal out inline, an item can point at one with
`"ref": "<id>"`: a `rideWorkouts`, `runWorkouts`, `routines` or `meals` item from
the same file or from the packs already added. A shared plan puts the workouts
and meals it uses in the same file and points at them this way, so adding the
file puts them on the Ride, Run, Train and Food tabs too.

For a `sport`, `ref` is the `id` of an installed [sport plugin](plugin-api.md#putting-a-sport-into-plans), `effort` is `LIGHT`,
`MODERATE` or `HARD`, and `inputs` are answers to its questions, such as `{ "met": "doubles" }`.

### `meals`

```json
{ "id": "my.chicken-rice", "name": "Chicken and rice", "meal": "lunch", "day": 1, "foods": [{ "foodId": "builtin.chicken_breast", "grams": 150 }, { "name": "Cooked rice", "grams": 200, "kcal": 260, "proteinG": 5.4, "carbsG": 56, "fatG": 0.6 }] }
```

A meal you can log in one tap from the Food tab, or with "Log as eaten" in a
plan. `meal` is `breakfast`, `lunch`, `dinner` or `snack`; `day` (optional) is the
plan day it belongs to. Each food has `grams` (up to 5000) and either a `foodId`
(standard foods or `foods` in the same file) or its own `kcal` for that amount,
with `proteinG`, `carbsG` and `fatG` if known. Foods with neither are skipped.

### `trackingRules`

```json
{ "id": "run", "name": "Run", "maxAccuracyM": 25, "maxSpeedMps": 11, "pauseBelowMps": 0.6, "resumeAboveMps": 1.2, "pauseAfterS": 8, "climbStepM": 3, "splitUnits": 0.5 }
```

How GPS activities are measured. There is one item for running (`run`), one for
walks (`walk`) and one for outdoor rides (`ride`); yours replaces the one with the same `id`.

| Field | Meaning |
| --- | --- |
| `maxAccuracyM` | GPS positions less accurate than this many metres don't count (5 to 200) |
| `maxSpeedMps` | Faster than this, in metres per second, is a GPS jump (1 to 100) |
| `pauseBelowMps`, `pauseAfterS` | Auto-pause: slower than this for that many seconds |
| `resumeAboveMps` | Auto-pause ends above this speed |
| `climbStepM` | Climbing counts in steps of this many metres (0.5 to 50) |
| `splitUnits` | Kilometres, or miles, in one split (0.1 to 100) |

A change counts from the next activity on.

### `heartRateZones`

```json
{ "id": "threshold", "name": "Threshold", "fromPercent": 85, "color": "#FFC145" }
```

A zone starts at `fromPercent` of your highest heart rate and ends where the next
one begins. Zones of your own **replace** the five of the app, so put all of them
in one file, in any number.

### `recordDistances`

```json
{ "id": "15k", "name": "15K", "meters": 15000 }
```

A running distance personal records are kept for, from 50 m up. It is looked for in
the runs you record from then on.

### `aiModels`

```json
{ "id": "claude-sonnet-5-5", "provider": "ANTHROPIC", "label": "Claude Sonnet 5.5", "inputPerMTok": 2.0, "outputPerMTok": 10.0 }
```

A model you can pick in the AI settings. `provider` is `ANTHROPIC`, `OPENAI`,
`GEMINI` or `OPENROUTER`, and `id` is the provider's own name for the model. The
prices are US dollars per million tokens: your spending limit is worked out with
them. `"default": true` marks the one used until you pick another. Where requests go
can't be changed with a file, so no shared file can send your key elsewhere.

### `planIdeas`

```json
{ "id": "race", "text": "Get me ready for a 10K in two weeks", "horizon": "TWO_WEEKS" }
```

An example request on the Assistant tab. `horizon` is how far ahead to plan, with the
same values as in [`plans`](#plans).

### `workoutSources`

```json
{ "id": "our-club", "name": "Our club", "owner": "our-club", "repository": "zwift-workouts", "sport": "BIKE" }
```

A public GitHub repository with Zwift `.zwo` files for the free workout search.
`sport` is `BIKE` or `RUN`; leave it out for a repository with both. `"startsOff": true` keeps it off until the
person turns it on, for example for a repository that gives no license.

### `foodSources`

```json
{ "id": "my-foods", "name": "My food list", "kind": "FILE", "address": "https://example.org/my-foods.fittrack" }
```

A place the free food search looks in. `address` starts with `https://`. `kind` says how it is asked:

| `kind` | `address` |
| --- | --- |
| `OPEN_FOOD_FACTS` | A site of Open Food Facts, such as `https://world.openfoodfacts.org` |
| `USDA` | USDA FoodData Central, `https://api.nal.usda.gov/fdc/v1`, or a server that answers the same way |
| `FILE` | A `.fittrack` file with [`foods`](#foods) |

A key for a source is set in the app, under **Search sources** in the settings of that activity, and is never part of a file.

### `exerciseSources`

```json
{ "id": "my-server", "name": "My wger", "kind": "WGER", "address": "https://wger.example.org" }
```

A place the free exercise search looks in, written like [`foodSources`](#foodsources).

| `kind` | `address` |
| --- | --- |
| `LIST` | A `.fittrack` file with [`exercises`](#exercises), or a list in the format of the Free Exercise DB |
| `WGER` | A wger server, such as `https://wger.de` |

### `languages`

```json
{
  "format": "fittrack-pack", "formatVersion": 1,
  "id": "language-fr", "version": 1, "name": "Français",
  "description": "KinAttic in French.", "author": "Your name",
  "content": { "languages": [ { "id": "fr", "name": "Français", "englishName": "French" } ] },
  "translations": { "fr": { "Settings": "Réglages", "Your week": "Votre semaine", "{0} sets": "{0} séries" } }
}
```

A **language pack** adds an app language. Unlike the other sections this
example is a whole file, because the phrases live in `translations`. Each item
names one language; its phrases are `translations[<id>]`, English phrase to
translation, exactly as the English appears in the app.

| Field | Needed | Meaning |
| --- | --- | --- |
| `id` | yes | Language tag: `fr`, `pt-BR`, `zh-Hant`. `en` is the source language and cannot be replaced. |
| `name` | yes | The name in the language itself, as the language picker shows it. At most 40 characters. |
| `englishName` | no | The English name ("French"). The Assistant tab asks the AI to answer in it. |
| `locale` | no | Locale for dates and numbers when it differs from `id`, e.g. `fr-CA`. |
| `docs` | no | The in-app help in this language: file name of the English document it replaces (`user-guide.md`, `quick-start.md`, `calories.md`, `content-packs.md`, `plugin-api.md`) to Markdown text. |

- **Phrases a pack leaves out** show in English. A pack for another variety of an
  installed language (`es-ES`, `de-AT`) falls back to that language first
  (Latin American Spanish, German). An empty translation counts as left out, so
  a half-done pack is fine.
- **Spanish and German** are `content/packs/language-es-419.json` and
  `language-de.json`, for reference and as a model. A file with the same `id` and
  a higher `version` updates them. They list every phrase the app shows, and
  `I18nCatalogTest` fails when a phrase in the code is missing from either, so a
  new phrase in the app needs its Spanish and German there (then run
  `python3 tools/build_content_catalog.py`).
- Phrases with `{0}`, `{1}` must keep the same placeholders; the numbers or
  names go there. Date patterns such as `EEEE, d MMMM` can be translated too
  (Java `DateTimeFormatter` patterns).
- The same `translations` also translate texts of other packs (exercise names,
  steps, foods), since those are English phrases as well.
- **Before installing**, the app checks the file (the same checks run with
  `./gradlew -PjvmOnly=true :plugin-kit:checkPlugin -Pplugin=<file>`):
  a valid, unique tag; a name; at least one translated phrase; every `{0}` kept;
  an `author`, a `description` and an id of its own (or the id of the Spanish or
  German pack, to update it); documents with plain `.md` names and some text.
  The preview shows how many app phrases it covers and whether it brings the
  user guide. A file that fails is refused with the reasons.
- **The help in the app** (Settings › Help: the user guide and the quick start)
  shows a pack's `docs` when the app is in its language, in place of the English
  documents. A document the pack leaves out shows in English, and a variety
  without its own (`es-ES`) uses the one of its language (Latin American
  Spanish). A newer pack's documents replace those of the pack it updates, so a
  language pack can override the bundled Spanish or German guide. Links between
  the documents work as in English; anchors are the translated headings
  (`user-guide.md#16-cómo-funcionan-los-plugins`). Pictures come from the
  app's own screenshots in that language when it has them, otherwise from the
  English ones.
- The Spanish and German documents are written in `docs/es-419/` and `docs/de/`
  (with their screenshots in `images/` there) and copied into the two packs by
  `python3 tools/build_content_catalog.py`; `--check` fails when a pack is out of
  date with them. Their `user-guide.md` is put together from `app/guide/` and `plugins/<plugin>/guide/` by
  `python3 tools/build_user_guide.py`.
- **On the phone** a language pack is listed with the other packs under
  Settings › Plugins, where it can be turned off or deleted (the
  Spanish and German packs inside the app can be turned off). Its
  language appears in Settings › Language right away; choosing it restarts the
  app. If the chosen language's pack is removed, the app goes back to the
  phone's language at the next start.

**Making one.** `tools/make_language_pack.py` writes a file with every app
phrase (taken from the Spanish and German packs) and an empty translation to fill in, and brings an existing pack up to
date after an app update (new phrases added empty, translated ones kept):

```
python3 tools/make_language_pack.py --tag fr --name "Français" --english-name French --author "Your name" --out fr.fittrack
python3 tools/make_language_pack.py --update fr.fittrack --out fr.fittrack
python3 tools/make_language_pack.py --update fr.fittrack --docs my-fr-docs/ --out fr.fittrack
```

`--docs` puts every `.md` file of a folder (translations of the documents in `docs/`,
with the same file names) into the pack; `--update` keeps the
documents a pack already has.

A partial example to try: [portugues-brasil.fittrack](examples/portugues-brasil.fittrack)
(Brazilian Portuguese for the bottom bar, Home and Ride tabs; the rest shows in English).

## AI plans

The Assistant tab sends a short version of these formats with every request
(`plugins/planner/core/src/main/resources/app/fittrack/planner/plan-formats.md`,
only the parts for plugins that are on). The AI answers with
`{"plan": {...}, "content": {"rideWorkouts": [...], "meals": [...], ...}}`: the
plan's items point at the content with `ref`. The app renames those ids to
`ai-<plan>-<id>` so two plans never clash. Workouts can then be added to your
lists in one go ("Add all to my lists"), and meals logged straight away.

## What a shared file contains

- The item, plus your own exercises and foods it uses.
- For content from a pack with a license: author, license and source.
- Routines include the **weights and reps** saved in them.
- Plans leave out the request you typed, dates, AI model and cost.
- Your name, history, body data and settings are never in the file.

Things you made get an id worked out from their content (`s-…`). Sharing the
same workout twice gives the same file, and a changed one arrives as a new item
instead of overwriting anything.

## On the phone

Your own foods, routines, exercises, workouts and history are stored exactly as
before, in their own files. Packs only add to the lists:

- `files/content/state.json`: which packs are off, which items were removed, which
  default files were already installed and which files are your own version
- `files/content/packs/<id>.json`: every installed file, the default ones as
  well as those you added, and the rides, runs and training plans you made in
  the editors of the ride and run settings (one pack each, id `my-ride-<number>`,
  `my-run-<number>` or `my-plan-<number>`, `version` raised on every edit)

Backups include both, and list each pack's `id`, `version` and `formatVersion`.
Restoring checks every pack again: one this version of the app can't read, or
that fails its checks, is left out and named in the restore report. A default file
of which the app has a newer version is updated, unless it is your own version. A
backup from before content packs restores as usual, with every default file
installed. A pack that is off, or an item removed from a list, can
still be found by the routines and plans that use it.

## Changing the default files in the repository

1. Edit or add `external-packs/standard/<id>.json` (the file name is the id).
   Raise `version` when a published file changes, or phones won't pick it up.
   Never rename or reuse the `id` of an item: routines and history refer to it.
2. Add Spanish and German to `translations`.
3. Run `python3 tools/build_content_catalog.py`, which checks the files and
   writes `content/catalog.json`, the list the app installs from.
4. Run `./gradlew :content:test`.

Content made by others gets its own folder in `external-packs/` with the pack, its
license and a notice on the source. Fill in the license fields of the pack; the
rest is the same. The exercise list was checked for gaps against the public domain
[Free Exercise DB](https://github.com/yuhonas/free-exercise-db); the instructions
were written for KinAttic.
