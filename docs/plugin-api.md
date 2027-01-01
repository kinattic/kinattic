# Plugin API

A plugin teaches KinAttic something new. There are two kinds:

| Kind | What it is | Example |
| --- | --- | --- |
| **Sport** (a source of information) | Describes a sport and works out the energy it takes | [tennis.fittrack](../plugins/examples/tennis.fittrack), and with everything a sport can measure [soccer.fittrack](../plugins/examples/soccer.fittrack) |
| **Device** (a data source) | Describes hardware, the biological marker it measures, and what that marker does to the energy balance | [thermometer.fittrack](../plugins/examples/thermometer.fittrack), and with code of its own [renpho-scale.fittrack](../plugins/examples/renpho-scale.fittrack), [paired-sensor.fittrack](../plugins/examples/paired-sensor.fittrack), for the buttons of a controller [zwift-click.fittrack](../plugins/examples/zwift-click.fittrack), and for a watch [garmin-watch.fittrack](../plugins/examples/garmin-watch.fittrack) |

A plugin is **one `.fittrack` file** you can write in a text editor. It holds
descriptions and formulas. Only a device with a Bluetooth protocol of its own
also needs [code](#code-for-a-devices-own-protocol), which runs locked up: it can
talk to that one device and nothing else, so no plugin can reach your data, the
network or the phone, and none needs signing. The app does the rest: it draws the
cards and forms, does the Bluetooth, tracks sessions, stores the results and updates your goals.

**Contents:** [What a plugin must provide](#what-a-plugin-must-provide-for-goal-progress) ·
[What it adds to the screens](#what-a-plugin-adds-to-the-screens) · [Parts and requirements](#what-each-kind-has-to-bring) · [Measurements](#measurements) · [How they connect](#how-sports-and-devices-connect) · [Install](#installing-a-plugin) · [The file](#the-file) · [Sports](#sport-plugins) ·
[Live tracking](#tracking-a-sport-live) · [Devices](#device-plugins) · [Device code](#code-for-a-devices-own-protocol) · [Bands and watches](#bands-and-watches) · [Controllers](#controllers-and-sport-actions) · [Its guide](#the-guide-a-plugin-brings) · [Formulas](#formulas) · [Conformance checks](#conformance-checks) ·
[Limits](#limits) · [Built-in plugins](#built-in-plugins-in-the-code)

## What a plugin must provide for goal progress

This is the calculation the app does for every day:

```
burn     = resting burn x daily life factor     from the body profile and weight
         + active kcal of every workout          <- SPORT plugins
         + effect of every device's readings     <- DEVICE plugins
balance  = food eaten - burn
kg/week  = average daily balance x 7 / 7700
```

The balance appears on Home and in History. `kg/week`, the average of the last 14 days (3 or more
with food logged), is one of the two sources of the weight projection. The other is the trend of
3 or more weigh-ins spread over at least 7 days in the last 4 weeks. With both, the surer one counts more.

So each kind of plugin owes the app **one number**:

| | A sport must provide | A device must provide |
| --- | --- | --- |
| **The number** | `energy.activeKcal`: kcal burnt **on top of resting** for the whole session | `effect.kcalPerDay`: kcal the day's readings add to (or, if negative, take off) that **day's** burn |
| **Must not include** | Resting burn. The app adds it already, so counting it here would count it twice. With MET values, use `met - 1` | The normal case. A `normal` reading must give 0 |
| **Limits** | From 0 to 25 MET (`24 x kg x hours`) | At most half the day's resting burn, up or down |
| **Also required** | `countsAs`, so the session lands in the right weekly total | `marker` with `unit`, `min`, `max` and `normal`, so wrong readings are thrown away |
| **Your settings** | Can be used in the formula by their `key` | Can be used in the formula by their `key` |
| **Proof** | One or more `tests` with the expected kcal | One or more `tests` with the expected kcal |

**The one exception:** a device that measures something the goals already read
can name it in `marker.measurement` **(10)** and leave `effect` out. The app then uses the
reading directly:

| `measurement` | Unit | What it moves |
| --- | --- | --- |
| `BODY_WEIGHT` | kg | Weight goal progress and trend, resting burn, calories of sports. The device is a scale, see below |
| `RESTING_HEART_RATE` | bpm | Calories worked out from heart rate |

Files for `api` 9 and older call this field `metric`.

A device with `"measurement": "BODY_WEIGHT"` is treated like the built-in scale: it has a place on the
**Weigh in** tab, keeps the weight cards on Home, and each reading shows the **Weigh-in saved** notice.

**What the app provides to the plugin**, so you never have to ask for it:

| Value | For | Where it comes from | If it is missing |
| --- | --- | --- | --- |
| `minutes` | sports | The log form, or the time tracked live | The session can't be saved |
| `effort` | sports | The log form: light 0.75, moderate 1, hard 1.25 | Moderate |
| `weightKg` | both | Newest weigh-in (for a device, the newest one on that day) | Sports: 70 kg. Devices: no effect is counted |
| `heartRateAvg` | sports | Typed in the log form or measured live, bpm | 0 |
| `distanceKm` | sports | The log form, GPS or a speed sensor | 0 |
| `heartRateKcal` | sports | Active kcal from the app's heart rate formula, for the average heart rate and the body profile | 0 |
| `restingKcalPerDay` | devices | Body profile and weight (Mifflin-St Jeor) | No effect is counted |
| `average`, `lowest`, `highest`, `latest`, `count` | devices | That day's readings | No readings, no effect |
| `normal` | devices | Your own `marker.normal` | Required |

## What each kind has to bring

Every plugin has one of these parts, and the app asks for what the part needs. The number in brackets is the `api` version
that brought a field.

| Part | What it does | Required | Optional |
| --- | --- | --- | --- |
| **Sport** | Records workouts | `name`, `countsAs`, `energy`, `ui` with icon and colors, `prompt`, `guide` **(8)**, `tests` | `inputs`, `live` (data it accepts, results, pause), `plan` **(10)**, Home card, tab, settings |
| **Measuring device** | Gives readings, and live values to workouts | `name`, `marker` with a `measurement` **(10)**, a way in (`bluetooth`, `code` or `manualEntry`), `effect` or a measurement the goals use, `ui`, `prompt`, `guide` | Live values from its code, Home card, tab, settings |
| **Band or watch** **(9)** | Hands over days, nights and workouts | `name`, `watch` with pairing steps, `code`, `ui`, `guide` | Live values from its code, settings |
| **Controller** **(7)** | Has buttons for a workout | `name`, `code` with `controls`, `ui`, `guide` | Settings |

What nobody has to bring, because the app does it for every plugin: its page, the log form, live tracking, the map and route of a
sport that accepts `GPS`, the GPX file of a route, charts, History, **Collected data**, backups and sharing.

## Measurements

Every kind of value has one id and one unit in the app, whoever measures it. That is how a device and a sport understand each
other without knowing about each other.

- **What the app knows** has an id in capitals: `HEART_RATE` (bpm), `POWER` (W), `CADENCE` (per minute), `SPEED` (km/h) and
  `STEPS` while a workout runs, `BODY_WEIGHT` (kg) and `RESTING_HEART_RATE` (bpm) as readings for the goals. A watch
  fills [more of them](#bands-and-watches).
- **Anything else** gets an id in lower case with dots, in `marker.measurement` **(10)**. Use the agreed one if it is in this
  table, in this unit. Otherwise make up one the same way, such as `grip.strength`.

| Id | Unit |
| --- | --- |
| `body.temperature`, `skin.temperature` | °C |
| `blood.glucose`, `blood.ketones`, `blood.lactate` | mmol/L |
| `blood.pressure.systolic`, `blood.pressure.diastolic` | mmHg |
| `muscle.oxygen` | % |

Two plugins with the same id and unit measure the same thing: they share one entry in **Collected data** and one line in the
charts, a sport that accepts the id gets the newest reading of either, and if both have an `effect`, the mean of the two counts for
the day, not the sum.

## How sports and devices connect

A sport and a device never name each other. Each says what it has or needs, by measurement, and the app is the exchange in between:

| When | A device says | A sport says | What the app does |
| --- | --- | --- | --- |
| **Live** | `gives` in its [code](#code-for-a-devices-own-protocol) | `accepts` in [`live`](#tracking-a-sport-live) | Connects only what is needed, makes one value of several devices, and hands it to the formulas every second |
| **A reading**, such as a temperature | `marker.measurement` | The same id in `accepts` | Hands over the newest one of the last 12 hours |
| **Afterwards**, once a band has synced | [What it saved](#bands-and-watches): beats, steps, speed, route | The same `accepts` | Finds the workout by its time, fills what was missing and works the calories out once. A second recording is never added on top |
| **Buttons** | `controls` in its code | `controls` in `live` | Passes on the [commands](#controllers-and-sport-actions) the workout takes |

## What a plugin adds to the screens

The plugin says **what** to show, in its `ui` block, and the app draws it. That
way every plugin fits the app's look, language, text size and the Flip's cover
screen.

| Element | Field | Needed | What you provide |
| --- | --- | --- | --- |
| Icon | `ui.icon` or `ui.iconPath` | **yes** | A name from the list below, or your own drawing |
| Colors | `ui.colors` | **yes** | One color for the light and one for the dark theme, see [Colors](#colors) |
| Card on Home | `ui.homeCard` | no | 1 to 3 numbers, and a progress bar if you like. Starts switched off; without it the app offers a plain card |
| Button in the bottom bar | `ui.tab` | no | A label of up to 12 characters, and up to 6 numbers for the top of the page |
| Settings | `ui.settings` | no | Up to 8 questions. Formulas can use the answers |

<img src="images/plugin-home.png" width="200" alt="Home cards"> <img src="images/plugin-tennis.png" width="200" alt="Tennis tab and page"> <img src="images/plugin-settings.png" width="200" alt="Settings"> <img src="images/plugin-thermometer.png" width="200" alt="Thermometer page">

Without asking, every plugin also gets:

- **its own page**, with its numbers, a **Log activity** or **Add a reading**
  button, everything recorded so far, pairing for Bluetooth devices, and its
  settings behind the cog. The Home card, the bottom bar button and the
  **Settings** open it.
- **a place in the Home cards list**, where the person switches its card on and
  drags it into order. Every card starts switched off, so installing a plugin
  never changes someone's Home. If you leave out `homeCard`, the card shows the
  sport's last 7 days, or the device's latest, 7-day and 30-day readings.
- **switches in its settings** for its Home card and its bottom bar button.
  The bottom bar already holds eight buttons, so ask for a tab only when people
  will open the page often.
- **sports:** a big start card on Home, a place in **Log activity**, and a
  **Start** button to [track it live](#tracking-a-sport-live).

```
"ui": {
  "icon": "star",
  "colors": { "light": "#44700B", "dark": "#A3E635" },
  "homeCard": {
    "stats": [
      { "label": "This week", "value": "weekSessions", "unit": "x" },
      { "label": "Burnt", "value": "weekKcal", "unit": "kcal" }
    ],
    "progress": "weekSessions / weeklyGoal"
  },
  "tab": { "label": "Squash", "stats": [{ "label": "Last 30 days", "value": "monthSessions" }] },
  "settings": [
    { "key": "weeklyGoal", "label": "Sessions per week to aim for", "min": 1, "max": 14, "default": "2" }
  ]
}
```

**Icons:** `bike`, `dumbbell`, `food`, `flame`, `scale`, `heart`, `bolt`, `moon`,
`steps`, `watch`, `clock`, `sparkle`, `run`, `route`, `star`. For your own, put
SVG path data in `iconPath`: a 24 x 24 grid, drawn as lines 2 wide, with a space
or comma between all numbers.

### Colors

The app has a light and a dark theme, and the person chooses one or lets the
phone decide. Every plugin has to bring its color for both:

```
"colors": { "light": "#44700B", "dark": "#A3E635" }
```

| Field | Needed | Meaning |
| --- | --- | --- |
| `colors.light` | **yes** | Used on the white cards (`#FFFFFF`) of the light theme |
| `colors.dark` | **yes** | Used on the near-black cards (`#16161B`) of the dark theme |

Each is written as `#RRGGBB`. The app uses it for your icon, first number,
progress bar, tag and buttons, and picks black or white for the text on a button.

- **The contrast with the card must be at least 3 to 1** (WCAG 2), or the plugin
  is not installed. From 4.5 to 1 small text is easy to read too; below that
  `checkPlugin` prints a note.
- One color rarely works for both. A bright one that glows on black is too pale
  on white: take the same hue, but deeper, for `light`. White, black or the
  color of the cards can't pass in both.
- `colors` needs `"api": 3`.

These are the app's own pairs, if you want your plugin to match an area of it:

| Used for | `light` | `dark` |
| --- | --- | --- |
| The app itself | `#2B5BE0` | `#4F7CFF` |
| Activities, burn | `#B83E14` | `#FF6B3D` |
| Rides | `#4350DB` | `#5B6CFF` |
| Strength | `#C8234F` | `#FF4D7E` |
| Food | `#0B7541` | `#2FD27A` |
| Weight | `#0A6C8C` | `#3CC8F0` |
| Notices | `#875900` | `#FFC145` |
| Assistant | `#7436D1` | `#B07CFF` |
| Band and watch | `#9B1FB0` | `#E879F9` |
| Runs | `#44700B` | `#A3E635` |

**Plugins from before API 3** named one color, such as `"color": "lime"`. Those
already installed go on working, in the app's own pair for that name, and come
back from a backup. To install or share such a file again, replace `color` with
`colors`, set `"api": 3` and raise `version`.

### Numbers and settings

**Numbers** (`stats`) have a `label`, a `value` [formula](#formulas), and if you
like a `unit` and `decimals` (0 to 3). `progress` is a formula from 0 to 1. Both
can use your settings and:

| Sports | Meaning |
| --- | --- |
| `todayMinutes`, `todayKcal` | Today |
| `weekSessions`, `weekMinutes`, `weekKcal` | The last 7 days |
| `monthSessions`, `monthMinutes`, `monthKcal` | The last 30 days |
| `totalSessions` | Ever |
| `lastMinutes`, `lastKcal`, `daysSinceLast` | The newest session |

| Devices | Meaning |
| --- | --- |
| `latest`, `hoursSinceLatest` | The newest reading |
| `todayAverage`, `todayLowest`, `todayHighest`, `todayCount` | Today's readings |
| `weekAverage`, `monthAverage` | The last 7 and 30 days |
| `todayKcal` | The effect on today's burn |
| `normal` | Your `marker.normal` |

A number that doesn't exist yet, such as `latest` before the first reading,
shows as a dash.

**Settings** are written like the [inputs of a sport](#sport-plugins), as a
choice or a number. The difference: an input is asked every time, a setting is
asked once. The thermometer uses one for the temperature at which a fever
starts. When a setting changes, a device's effect is worked out again for past
days too, while logged sessions keep their calories.

## What a plugin tells the AI assistant

In the Assistant tab, the person chooses which information goes with a request to the
AI. Every installed plugin is one entry in that choice, and **starts switched
off**: nothing it recorded is sent until the person adds it.

The plugin provides `prompt`:

| Field | Needed | What you provide |
| --- | --- | --- |
| `prompt.label` | **yes** | The name in the list, up to 40 characters, also translated |
| `prompt.about` | **yes** | What the data is and what it means for a plan, for the AI: English, one line, 20 to 300 characters |
| `prompt.stats` | no | Up to 6 numbers, written like those of the [screens](#what-a-plugin-adds-to-the-screens), with the same values |

```
"prompt": {
  "label": "Squash sessions",
  "about": "Squash the person played. It is hard interval work for the legs, so plan leg training around it.",
  "stats": [{ "label": "Sessions in 7 days", "value": "weekSessions" }]
}
```

The app adds the data itself:

- **sports:** each session of the last 4 weeks (at most 20) with date, minutes,
  kcal, heart rate, effort and the answers to your inputs.
- **devices:** the average, lowest and highest reading of each of the last 14
  days, with the unit and your `normal`.

For the tennis example, the AI gets:

```
Tennis: Tennis the person played, logged by hand. Singles is hard interval work ...
Sessions in 7 days 2, Weekly goal 2 sessions, Active energy in 7 days 910 kcal
Sessions in the last 4 weeks: 4
- 2026-12-16 75 min, 303 kcal, effort moderate, How you played: Doubles, Breaks: 0 min
```

A plugin with nothing recorded sends nothing. No entry is longer than 4,000
characters (about 1,000 tokens), because every token counts towards the person's
AI limits.

**Built-in Kotlin plugins** override `SourcePlugin.promptInfo` and return any
number of `PromptInfo` items, each with a fixed `key`, a translated `title` and
`description`, and a function that writes the text. `PromptTexts` in `insights`
has the usual ones, such as the workouts of one plugin.

## Installing a plugin

1. Get the `.fittrack` file onto the phone (WhatsApp, mail, a download).
2. Tap it, or open **cog on Home › Plugins › Install a plugin**.
3. The app runs the [conformance checks](#conformance-checks). It tries the plugin out, which can take
   some seconds, so a bar shows which check is running. If all pass, you
   see what the plugin does and an **Install** button. If one fails, you see
   which and why, and nothing is installed.
4. Once it is installed, **Open** goes to the plugin's page, **Close** stays where you are.

<img src="images/plugin-install.png" width="200" alt="Checks passed"> <img src="images/plugin-refused.png" width="200" alt="Checks failed">

Then:

- Its bottom bar button appears, if it has one. Its Home card waits in the
  **Home cards** list until the person switches it on.
- A **sport** is in **Log activity** on Home, with its own
  questions. It replaces a built-in sport of the same name.
- A **device** that pairs is under **Settings › Pair a device**, and once paired under **Settings › Devices**, where one
  with typed-in readings is from the start. Its page adds and deletes readings.
- Everything the plugin saved gets a **Collected data** page by itself: open **Settings › All data**
  and tap its name. Nothing in the file is needed for it.

Installed plugins can be turned off, shared and deleted under **Plugins and
content**, and backups include them with their version. A plugin that this version
of the app can't use is left out on restore and named in the restore report.
Sessions keep the calories they were
logged with, whatever happens to the plugin. Device readings are kept too, but
their effect is worked out again each time: turning a plugin off keeps it,
deleting the plugin removes it until you install it again.

## The file

The outside is the same as for [content packs](content-packs.md#the-file):

| Field | Needed | Meaning |
| --- | --- | --- |
| `format`, `formatVersion` | yes | `fittrack-pack` and `1` |
| `id` | yes | Lower case letters, digits, `.`, `-`, `_`. Never change it: the stored data belongs to it |
| `version` | no (1) | Raise it with every change. Older versions are refused |
| `name`, `description`, `author` | yes | Shown before installing |
| `attribution`, `license`, `licenseUrl` | no | Say where your numbers come from |
| `content` | yes | `{ "sports": [ one ] }` or `{ "devices": [ one ] }`, nothing else |
| `translations` | no | Spanish (`es-419`) and German (`de`) for any text in the file |

Inside the plugin, a field the app does not know is an error. That catches
typing mistakes.

## Sport plugins

A complete, installable file:

```json
{
  "format": "fittrack-pack",
  "formatVersion": 1,
  "id": "my-squash",
  "version": 1,
  "name": "Squash",
  "description": "Squash, friendly or as a match.",
  "author": "Your name",
  "content": {
    "sports": [
      {
        "api": 10,
        "name": "Squash",
        "countsAs": "OTHER",
        "inputs": [
          {
            "key": "met",
            "label": "How you played",
            "options": [
              { "id": "friendly", "label": "Friendly", "value": 7.3 },
              { "id": "match", "label": "Match", "value": 12 }
            ],
            "default": "friendly"
          }
        ],
        "energy": { "activeKcal": "(met * effort - 1) * weightKg * minutes / 60" },
        "ui": {
          "icon": "bolt",
          "colors": { "light": "#875900", "dark": "#FFC145" },
          "homeCard": { "stats": [{ "label": "This week", "value": "weekKcal", "unit": "kcal" }] }
        },
        "guide": {
          "en": [
            "This plugin tracks squash, friendly or as a match. Tap **Start**, say how you play, and tap **Finish** at the end.",
            "Calories come from your weight, the effort and the time."
          ]
        },
        "prompt": {
          "label": "Squash sessions",
          "about": "Squash the person played. It is hard interval work for the legs, so plan leg training around it.",
          "stats": [{ "label": "Sessions in 7 days", "value": "weekSessions" }]
        },
        "tests": [
          { "minutes": 60, "weightKg": 70, "expectKcal": 441 },
          { "minutes": 30, "weightKg": 70, "inputs": { "met": "match" }, "expectKcal": 385 }
        ]
      }
    ]
  }
}
```

| Field | Needed | Meaning |
| --- | --- | --- |
| `api` | yes | `3`, the version that brought `colors`, `4` for anything marked **(4)** below, `5` for anything marked **(5)**, `6` for anything marked **(6)**, `8` for anything marked **(8)**, or `10` for anything marked **(10)**. Take `10` for a new plugin. An app too old for it says so |
| `name` | yes | The sport |
| `countsAs` | yes | `RUNNING`, `CYCLING`, `WALKING`, `STRENGTH`, `SWIMMING`, `HIKING` or `OTHER` |
| `inputs` | no | Up to 8 questions on top of duration, effort and heart rate |
| `energy.activeKcal` | yes | [Formula](#formulas) for kcal on top of resting. Can use `minutes`, `effort`, `weightKg`, `heartRateAvg`, `heartRateKcal`, `distanceKm` and the `key` of each input |
| `live` | no | [Which data it accepts while played, and what it works out](#tracking-a-sport-live) |
| `plan` **(10)** | no | [Lets the AI assistant plan it](#putting-a-sport-into-plans) |
| `ui` | yes | [Icon, color, Home card, tab and settings](#what-a-plugin-adds-to-the-screens) |
| `prompt` | yes | [What the AI assistant gets](#what-a-plugin-tells-the-ai-assistant) when the person attaches it |
| `guide` **(8)** | from `api` 8 on | [Its part of the user guide](#the-guide-a-plugin-brings) |
| `tests` | yes | Sessions and the kcal they must give, to within 1 |

An **input** has a `key` (its name in the formula), a `label`, a `default`, and
one of:

- `options`: a choice. Each has an `id`, a `label` and the number (`value`) the
  formula gets. `default` is an `id`.
- `min` and `max`, and `unit` if you like: a number to type. `default` is a
  number in quotes, such as `"0"`.

`"live": false` leaves a question out when a session is tracked live, for things
known only afterwards, such as breaks. The default is used then. `"logged": false` **(4)**
leaves it out of **Log activity**, for things that only matter live, such as where the phone is.

A **test** has `minutes`, `weightKg` and `expectKcal`, and if needed `effort`
(`LIGHT`, `MODERATE`, `HARD`), `inputs`, `settings`, `heartRateAvg`, `heartRateKcal` and `distanceKm`.

**To follow a heart rate**, use `if(heartRateKcal > 0, heartRateKcal, <your formula>)`,
as the tennis example does. MET values for hundreds of sports are in the
[Compendium of Physical Activities](https://pacompendium.com/).

## Putting a sport into plans

With `plan` **(10)**, the AI assistant can put your sport into its plans, next to rides, runs and strength:

```
"plan": {
  "about": "Tennis on a court. Singles is hard interval work for legs, shoulders and endurance; doubles and practice are lighter.",
  "minutes": 60
}
```

| Field | Needed | Meaning |
| --- | --- | --- |
| `about` | yes | One line for the AI, 20 to 300 characters in English: what it trains, how hard it is, what to keep apart from it |
| `minutes` | no (60) | How long a usual session is, from 5 to 600 |

The assistant also gets your questions with their options and answers them for each day. In the plan, **Start** opens the
sport's page with the answers filled in, and **Log as done** saves the session with the calories of your formula. A plan that reaches
someone without the plugin still shows the entry, without the buttons.

## Tracking a sport live

Every sport has a **Start** button. The app keeps the time, goes on with the
screen off, survives being closed, and saves the session with its calories. A
sport without a `live` block accepts a heart rate and uses its `activeKcal`
formula for the session so far.

With a `live` block, a sport says **which data it accepts** and **what it gives
back**:

```
connected devices -> app: one value per kind of data -> your formulas, every second
history, goals, screen <- app: totals, limits        <- calories and results
```

```
"live": {
  "accepts": ["HEART_RATE"],
  "kcalPerMinute": "if(heartRateKcalPerMinute > 0, heartRateKcalPerMinute, (met * effort - 1) * weightKg / 60)",
  "results": [
    { "key": "hardMinutes", "label": "Hard minutes", "value": "heartRate >= hardFrom", "total": "sum", "unit": "min" }
  ],
  "stats": [{ "label": "Highest", "value": "heartRateMax", "unit": "bpm" }],
  "tests": [
    { "minutes": 60, "weightKg": 70, "expectKcal": 490, "expect": { "hardMinutes": 0 } }
  ]
}
```

| Field | Needed | Meaning |
| --- | --- | --- |
| `accepts` | no (`HEART_RATE`) | The kinds of data it can use, see below. Anything else is neither passed on nor stored with the session |
| `controls` **(8)** | no | [Commands](#controllers-and-sport-actions) of a controller it takes: `PAUSE` |
| `phone` **(5)** | no | When the phone's own sensors take part, see [Without the phone](#without-the-phone) |
| `values` **(4)** | no | Up to 32 named steps, `{ "key": ..., "value": formula }`, worked out in order every second. Later ones and all other live formulas can use them |
| `speedKmh` **(4)** | no | Formula for the speed as your sport sees it, for example without GPS noise or from steps. The app adds up the distance from it and keeps it for the charts. Needs `GPS` or `SPEED` |
| `kcalPerMinute` | no | Formula for kcal on top of resting, per minute, right now. The app adds it up. A single second may go up to 4 times 25 MET, for a sprint, but the session so far never above 25 MET. Without it, `activeKcal` is used |
| `results` | no | Up to 6 things, or 24 **(4)**, worked out every second and kept with the session, shown on its page and in the list of sessions, and given to the AI assistant |
| `stats` | no | Up to 4 more numbers for the live screen |
| `tests` | with `kcalPerMinute` or `results` | Stretches with steady data and what must come out |

**What it can accept**, and the names the formulas get:

| In `accepts` | Names | Comes from |
| --- | --- | --- |
| `HEART_RATE` | `heartRate` (bpm), `heartRateKcalPerMinute` (from the app's heart rate formula, needs the body profile) | Straps, watches that share it, device plugins with [code](#code-for-a-devices-own-protocol) |
| `POWER` | `power` (W) | Power meters, device plugins |
| `CADENCE` | `cadence` (per minute) | Cadence sensors, power meters, device plugins |
| `SPEED` | `speedKmh`, `distanceKm` | Speed sensors, device plugins |
| `GPS` | `speedKmh`, `distanceKm` | The phone, which asks for the location when the session starts, or a band **(5)** |
| `ACCELERATION` **(4)** | `acceleration` (m/s², below 0 when slowing down), `speedMeasured` (1 while something measures the speed, so standing still can be told from no GPS) | Worked out from the speed of `GPS` or `SPEED`, one of which has to be accepted too |
| `STEPS` **(4)** | `stepsPerMinute` (over the last 8 seconds), `steps` (so far) | The phone's step counter, which asks for the physical activity permission when the session starts, or a band **(5)** |
| A [measurement](#measurements) of a device plugin, such as `body.temperature` **(10)** | The id written as one word: `bodyTemperature` | Its newest reading of the last 12 hours |

An older file names the `marker.key` of the device instead, which only works with that device. Both reach a formula under the same kind of name.

Formulas can also use `minutes` (so far), `effort`, `weightKg`,
`restingKcalPerMinute`, your inputs and your settings. Data that nobody measures
right now is **0**, so write `if(heartRate > 0, ..., ...)`. `stats` can use all
of that, your results by their `key`, `kcal`, `heartRateAvg` and `heartRateMax`,
and show a dash for missing data.

**Several devices for the same data** become one value before your formula sees
it, in the app's own activities too:

- Two that agree within 10 %: the mean.
- Two that do not: the one closer to the value just before, as a slipped strap jumps.
- Three or more: the middle one.
- A device that was silent for 5 seconds does not count. A band that reports less often gets longer.
- A band's heart rate only counts while no strap has one.
- With `GPS` and `SPEED`, a speed sensor also carries the distance while GPS is out.

What each device measured is stored on its own.

**Sports and devices never name each other.** A sport says what it `accepts`, a device says what it
`gives`, and the app brings them together. While a session runs, only devices that measure something
the sport accepts are connected and asked to. A sport without `HEART_RATE` never makes a band measure it.

**Heart rate afterwards.** If a session was tracked with the phone and a band's heart rate covers at least 80 % of it,
the app runs your formulas again once the band has synced, with its heart rate where no strap measured. That needs
`HEART_RATE` in `accepts`. It updates the calories and the average and highest heart rate; your other results stay. An entry
in **Log activity** gets the same from half the time on, through `heartRateKcal` in `activeKcal`. You don't have to do
anything for it.

#### Without the phone

In many sports nobody carries the phone. `phone` **(5)** says when it does:

```json
"phone": { "gps": "phone == 1", "steps": "phone > 0" }
```

Both are formulas with your inputs and settings; here `phone` is an input that asks where it is. When `gps` gives 0, the
phone's GPS stays off and the app does not ask for the location; the same goes for `steps` and the step counter. Without the
field, a sport that accepts them always uses the phone's.

When both are off, `GPS` and `STEPS` come from a band connected to KinAttic:

- While it is in reach, `steps` and `stepsPerMinute` come live, as the band counts them. There is no live speed.
- Once it has synced, the app goes through the session again, second by second, with everything the band recorded: the
  speed from the GPS of a workout on the band, or the steps it saves every minute, and its heart rate. Your formulas then work out
  the calories and results anew, and the stored session is updated.

You don't have to do anything for it, as long as your formulas cope with data that is missing: check
`speedMeasured` and fall back to steps, as in [soccer.fittrack](../plugins/examples/soccer.fittrack).

**A result** has a `key`, `label`, `value` (formula), `unit`, `decimals` and a
`total`: `sum` (the value is per minute; a test such as `heartRate >= 150` adds up
to minutes), `average`, `highest` or `latest`. New in **(4)**:

- `count`: how many times the value went from 0 to something else, such as sprints with `speedKmh >= 25.2`.
- `changes`: how many times it became another value, such as changes of pace with a speed zone from 0 to 5.
- `minSeconds` (1 to 60): how long a value has to last to count for these two, so a flicker does not.
- `on`: a formula; the result skips every second in which it is 0, and is left out when there were no others.
  With `"on": "heartRate > 0"` nobody gets "0 hard minutes" just because they wore no strap.
- `group`: a heading. The first group is the summary shown in the list of sessions and given to the AI assistant; the page of the
  session shows all of them.
- The formula can use `kcalPerMinute`, for example to split the energy by phase: `(zone == 1) * kcalPerMinute` with `sum`.

**A live test** has `minutes`, `weightKg`, `expectKcal`, and if needed `data`
(such as `{ "HEART_RATE": 155 }`; for `GPS` a speed in km/h), `expect` (result
keys and totals), `effort`, `inputs` and `settings`. Instead of steady `data`, `pattern` **(4)** gives stretches that repeat
until the time is over: `[{ "seconds": 20, "data": { "GPS": 5 } }, { "seconds": 5, "data": { "GPS": 27 } }]`. Heart rate calories are
worked out for a man of 40 who is 1.75 m tall. Results may be 0.5 % off, as the
app works second by second.

## Device plugins

A complete, installable file, for a scale whose readings are typed in or come
from the standard Bluetooth Weight Scale service:

```json
{
  "format": "fittrack-pack",
  "formatVersion": 1,
  "id": "my-scale",
  "version": 1,
  "name": "Standard Bluetooth scale",
  "description": "Weigh-ins from a scale with the Bluetooth Weight Scale service.",
  "author": "Your name",
  "content": {
    "devices": [
      {
        "api": 10,
        "name": "Standard Bluetooth scale",
        "models": ["Scales with the Weight Scale service (0x181D)"],
        "marker": { "key": "weight", "name": "Weight", "unit": "kg", "min": 20, "max": 300, "normal": 70, "decimals": 1, "measurement": "BODY_WEIGHT" },
        "bluetooth": {
          "service": "181D",
          "characteristic": "2A9D",
          "mode": "indicate",
          "fields": {
            "flags": { "offset": 0, "type": "uint8" },
            "raw": { "offset": 1, "type": "uint16" }
          },
          "value": "if(bit(flags, 0), raw * 0.01 * 0.45359237, raw * 0.005)",
          "tests": [{ "hex": "00 80 3E", "expect": 80 }]
        },
        "ui": { "icon": "scale", "colors": { "light": "#0A6C8C", "dark": "#3CC8F0" } },
        "guide": {
          "en": [
            "This plugin saves your weight from a scale with the Bluetooth Weight Scale service, or typed in.",
            "Tap **Pair a device** once. After that, open KinAttic and step on the scale."
          ]
        },
        "prompt": { "label": "Scale weigh-ins", "about": "Body weight from the person's scale. Use the trend over days, not single readings." }
      }
    ]
  }
}
```

| Field | Needed | Meaning |
| --- | --- | --- |
| `api` | yes | `3`, the version that brought `colors`, `6` for anything marked **(6)** below, `7` for anything marked **(7)**, `8` for anything marked **(8)**, `9` for anything marked **(9)**, `10` for anything marked **(10)**, `11` for anything marked **(11)**, `12` for anything marked **(12)**, `13` for anything marked **(13)**, `14` for anything marked **(14)**, `15` for anything marked **(15)**, or `16` for anything marked **(16)**. Take `16` for a new plugin |
| `name`, `models` | `name` | The device, and which models work |
| `marker` | yes, except for a controller **(7)** or a watch **(9)** | What it measures, see below. A device whose code has `controls` can go without, and then has no `effect`, `prompt`, Home card or tab |
| `bluetooth` | one of these | How to read it over Bluetooth |
| `manualEntry` | one of these | `true` (the default) lets readings be typed in |
| `code` | instead of `bluetooth` | [Code for its own protocol](#code-for-a-devices-own-protocol) |
| `watch` **(9)** | no | Makes it a [band or watch](#bands-and-watches) that hands over days, nights and workouts |
| `effect` | yes, unless `marker.measurement` is one the goals use or its code gives a live heart rate or power | What the readings do to the day's burn |
| `ui` | yes | [Icon, color, Home card, tab and settings](#what-a-plugin-adds-to-the-screens) |
| `prompt` | with a `marker` | [What the AI assistant gets](#what-a-plugin-tells-the-ai-assistant) when the person attaches it |
| `guide` **(8)** | from `api` 8 on | [Its part of the user guide](#the-guide-a-plugin-brings) |

**`marker`**: `key`, `name`, `unit`, `min` and `max` (readings outside are
thrown away), `normal`, `decimals` (0 to 3) and
`measurement` **(10)**, [the id every plugin uses](#measurements) for the same thing. From `api` 10 on it is needed.

**`effect`**:

- `kcalPerDay`: a [formula](#formulas) for the kcal to add to that day's burn.
  It can use `average`, `lowest`, `highest`, `latest`, `count`, `normal`,
  `weightKg` and `restingKcalPerDay`.
  It can also use your settings.
- `explanation`: one sentence for the person, shown with the readings.
- `tests`: `readings`, `restingKcalPerDay`, `weightKg` (70 if left out),
  `settings` and `expectKcal`.

From the thermometer example, where each degree of fever adds 10 % to the
resting burn. `feverFrom` is one of its settings:

```
"kcalPerDay": "restingKcalPerDay * clamp((average - feverFrom) * 0.10, 0, 0.40)"
```

**`bluetooth`**: for devices that send readings in a GATT characteristic.

| Field | Meaning |
| --- | --- |
| `service`, `characteristic` | 4 hex digits for standard ones, or the full UUID. The device must advertise the service |
| `mode` | `notify` (default) or `indicate` |
| `fields` | The parts of a packet: `offset` in bytes, `type`, and `"bigEndian": true` if needed |
| `value` | Formula that turns the fields into a reading in the marker's unit |
| `accept` | Optional formula. A packet is ignored when it gives 0, for example until a reading is stable |
| `tests` | Packets in `hex` and the reading to `expect`, or `null` for a packet to ignore |

Field types: `uint8`, `int8`, `uint16`, `int16`, `uint32`, `int32`, `float32`,
and `medfloat32` and `medfloat16` for the FLOAT and SFLOAT numbers of standard
health devices (IEEE 11073). A packet too short for its fields is ignored.

The app connects while it is open, and keeps at most one reading every 30
seconds.

## Code for a device's own protocol

Many devices don't just send their reading. They want to be paired in their own
way, answer questions, or encrypt. For those, `code` takes the place of
`bluetooth`. It holds a small JavaScript program that does
the talking and **translates what it learns into data every plugin understands**:

- `device.reading(value)`: a reading of your `marker`. It is stored and counts
  through `effect` or `marker.measurement`, and sports can accept it by its key.
- `device.sensor(name, value)`: a live `HEART_RATE`, `POWER`, `CADENCE` or
  `SPEED`, or `STEPS` **(6)**, the device's total of the day so far. It goes to every
  workout that uses it, built in or from a plugin, like that of any
  paired sensor, and is combined with the others. Steps are not combined: one device counts.
- `device.press(name)` **(7)**: a button that does something in a workout: it sends one of the
  [commands](#controllers-and-sport-actions), such as `POWER_UP`.
- `device.button(key, down)` **(12)**: one of its `buttons` went down (`true`) or came up (`false`). Each sport decides
  what it does, see [Controllers and sport actions](#controllers-and-sport-actions). `device.button(key)` **(11)** is a press.

```
"code": {
  "find": { "names": ["QN-Scale"], "services": ["FFF0"] },
  "characteristics": {
    "notify":  { "service": "FFF0", "characteristic": "FFF1" },
    "command": { "service": "FFF0", "characteristic": "FFF2" }
  },
  "gives": ["HEART_RATE"],
  "script": [
    "function onConnect() { device.subscribe(\"notify\"); }",
    "function onNotify(from, p) { if (p.length > 1) device.reading(p[1]); }"
  ],
  "tests": [ ... ]
}
```

| Field | Needed | Meaning |
| --- | --- | --- |
| `find` | yes | Which devices are offered when pairing: with one of these `services`, or a name that starts with one of `names`. With `manufacturer` **(7)**, `{ "id": 2378, "startsWith": "0A" }`, it must also advertise data of that maker that begins this way. That can stand alone too |
| `characteristics` | yes, unless `classic` | Those the code uses, each under a name of your choice |
| `classic` **(14)** | no | Only for a [watch](#bands-and-watches) that talks over classic Bluetooth instead of GATT: the service of its serial port, such as `"1101"`. The code then has no `characteristics` or `mtu`: it subscribes to, and writes to, the one channel `"socket"`, and bytes arrive in pieces of any size, so the script puts its frames together itself. Searching finds such watches among the devices the phone knows and with the phone's own Bluetooth search |
| `gives` | no | The live values it sends with `device.sensor` |
| `controls` **(7)** | no, and refused from `api` 12 | The [commands](#controllers-and-sport-actions) its buttons send with `device.press`: `POWER_UP`, `POWER_DOWN`, `PAUSE` **(8)** |
| `buttons` **(11)** | no | Its buttons, up to 16: `{ "key": "Y", "label": "Y" }`. `key` (1 to 12 letters, digits, `+` or `-`) is its name in the code and in the links the sports keep, `label` what the person sees. `default`, one of the older commands, is a hint for the sports' first links. From `api` 12 a controller has `buttons` and no `controls` |
| `wrist` **(6)** | no | `true` for a band or watch. Its heart rate only counts while no strap has one |
| `freshSeconds` **(6)** | no | How long a live value counts, 1 to 600, for a device that reports less often than every 5 seconds |
| `mtu` | no | For packets of more than 20 bytes: the longest one plus 3 |
| `notifications` **(15)** | no | `true` for a [band or watch](#bands-and-watches) that shows the phone's notifications |
| `workouts` **(16)** | no | `true` for a [watch](#bands-and-watches) that shows the phone's workouts and takes taps on their actions |
| `app` **(16)** | no | An app for the watch itself, which the script installs: `name`, `version` and `file` (base64, up to 1 MB) |
| `script` | yes | The program, one line per entry, up to 40,000 characters (100,000 for a [watch](#bands-and-watches)). Plain JavaScript with `let`, `const` and arrow functions, without classes or promises |
| `tests` | yes | Conversations with a pretend device |

**The app calls these functions**, if the script has them. A packet is a list of
numbers from 0 to 255.

| Function | Called when |
| --- | --- |
| `onPair()` | The device is connected for the first time. Do the device's own pairing here and finish with `device.paired()` |
| `onConnect()` | The device is connected and paired. Needed |
| `onNotify(from, packet)` | A packet came from a characteristic you subscribed to |
| `onRead(from, packet)` | A `device.read` has its answer |
| `onTimer()` | The time set with `device.timer` is over |
| `onAnswer(text)` | The person answered `device.ask` |
| `onBonded()` | Android's own pairing after `device.bond` worked |
| `onWanted(list)` **(6)** | A workout started, changed or ended. `list` has the names from `gives` that are wanted now, such as `["HEART_RATE"]`, and from `controls` those the workout reacts to, and is empty when none is. Start and stop measuring here, to save the device's battery |

**The script can call:**

| Function | What it does |
| --- | --- |
| `device.subscribe(name, indicate)` | Get packets from a characteristic. `indicate` is `true` or left out |
| `device.write(name, packet, withResponse)` | Send up to 512 bytes. Leave `withResponse` out to use what the device supports |
| `device.read(name)` | Ask for the value of a characteristic |
| `device.has(name)` | Whether this device has the characteristic |
| `device.timer(ms)` | Call `onTimer` once, in 100 to 60,000 ms. A new one replaces the old one |
| `device.ask(question)` | Ask the person, for example for the code on the device's screen |
| `device.bond()` | Pair the usual Android way as well |
| `device.paired()` | The device's own pairing worked. `onConnect` follows |
| `device.fail(reason)` | Give up and show the reason, until the person taps **Try again** |
| `device.remember(key, text)`, `device.recall(key)` | Keep up to 20 texts for later connections, such as a key. Gone when the person forgets the device |
| `device.reading(value)`, `device.sensor(name, value)` | Hand over data, see above. Values outside the limits are dropped |
| `device.press(name)` **(7)** | A button was pressed, see above. Call it once per press |
| `device.button(key, down)` **(12)** | One of its `buttons` went down or came up, see above. `device.button(key)` **(11)** is a press |
| `device.now()` | Milliseconds since 1970 |
| `device.log(text)` | A line in the phone's log |
| `bytes.from(hex)`, `bytes.hex(packet)`, `bytes.text(text)` | Convert between hex, text and packets |
| `bytes.random(n)` | Random bytes |
| `bytes.sha256(packet)`, `bytes.hmacSha256(key, packet)` | Hashes |
| `bytes.aesEncrypt(key, packet)`, `bytes.aesDecrypt(key, packet)` | AES on whole blocks of 16 bytes, each on its own (ECB). Build other modes from it |

The answers to your settings are in `settings`, such as `settings.unit`. Texts
in `device.ask` and `device.fail` can be translated.

**What the code cannot do:** open files or web pages, see your data or other
plugins, use the phone's functions, or talk to another device. It runs on a thread of
its own. A call that takes too long (never more than 3 seconds), asks for more than 50
actions, or makes a list or text of more than 100,000 entries or characters is stopped, and
so is the connection. The app, the other devices and a workout in progress go on.

**A test** is a conversation, step by step. `on` is something that happens:
`pair`, `connect`, `notify`, `read`, `timer`, `answer`, `bonded` or
`wanted` **(6)**. `expect` is the next thing the code must do: `subscribe`, `write`, `read`, `timer`,
`reading`, `sensor`, `press`, `bond`, `ask`, `paired` or `fail`. Everything it does must be
expected, in order.

```
{ "name": "a weigh-in", "steps": [
  { "on": "connect" },
  { "expect": "subscribe", "at": "notify" },
  { "on": "notify", "at": "notify", "hex": "10 4C" },
  { "expect": "reading", "value": 76 }
] }
```

Steps have `at` (a characteristic), `hex`, `text` (an answer, the name for `press`, or for `wanted` the names, as in
`{ "on": "wanted", "text": "HEART_RATE, STEPS" }`; without it nothing is wanted), `value`, `metric`
and `ms` where they apply. A test can also have `settings`, `buttons` **(11)** (what each button sends instead of its default, `""` for nothing; up to `api` 11), `expect` `button` **(12)** with `text` (the key) and `value` (1 down, 0 up), `remembered` (what was
kept from earlier) and `missing` (characteristics this device lacks). In tests it
is always 1 January 2026, 00:00 UTC, and random bytes are 1, 2, 3 and so on.

Three examples to start from: [renpho-scale.fittrack](../plugins/examples/renpho-scale.fittrack)
answers the requests of a real scale,
[paired-sensor.fittrack](../plugins/examples/paired-sensor.fittrack) pairs a made-up
sensor with a code on its screen, a key and encrypted packets, and
[zwift-click.fittrack](../plugins/examples/zwift-click.fittrack) turns the buttons of a controller into more or less power.

The app is connected while it is open. A device that `gives` live values or has `controls` also
stays connected during a workout with the screen off.

## Bands and watches

A band or watch does more than send one number: it saves days, nights and workouts, and hands them over when asked. From
`api` 9 on, a file can bring one **(9)**. It has a `watch` block, and `code` that does the talking. It has no `marker`,
`effect` or `prompt`, because what it measures goes into the app's **own** records: steps, heart rate, sleep and workouts
with their routes show on Home, in **History**, on the maps and in the charts, count towards goals and reach the AI
assistant like those of any other band. The app draws its page and its card, so `ui` has no `homeCard` and no `tab`, only the look and
`settings`.

```
"api": 9,
"name": "My watch",
"watch": {
  "pairing": ["Turn on Bluetooth on the watch.", "Search here and tap it."],
  "note": "It measures by itself every 10 minutes."
},
"code": {
  "find": { "names": ["MyWatch"] },
  "characteristics": {
    "in":  { "service": "FFF0", "characteristic": "FFF1" },
    "out": { "service": "FFF0", "characteristic": "FFF2" }
  },
  "gives": ["HEART_RATE"],
  "wrist": true,
  "script": [
    "function onConnect() { device.subscribe('in'); device.write('out', [1]); }",
    "function onSync(since) { device.write('out', [2]); }",
    "function onNotify(from, p) {",
    "  if (p[0] === 1) watch.ready({ model: 'My watch', battery: p[1] });",
    "  if (p[0] === 2) { watch.minutes([{ time: device.now() / 1000 - 60, steps: p[1] }]); watch.synced(); }",
    "}"
  ],
  "tests": [ ... ]
}
```

| Field of `watch` | Needed | Meaning |
| --- | --- | --- |
| `pairing` | yes | 1 to 8 steps, shown before the search: what to do on the device and in its maker's app |
| `note` | no | Something to know, at the end of its page. Up to 400 characters |

Everything about [`code`](#code-for-a-devices-own-protocol) above holds here too. A few limits are wider: the script may
have 100,000 characters, and one call may do 200 things.

**Two more functions the app calls**

| Function | Called when |
| --- | --- |
| `onSync(since)` | Copy what is new. `since` is where the last sync got to, in seconds since 1970, and `0` the first time |
| `onSettings()` | The person changed a setting while the device is connected. `settings` already has the new answers |

**The script can also call**

| Function | What it does |
| --- | --- |
| `watch.ready({ model, software, battery })` | It let us in. Call it once per connection, before anything else counts. Everything in it can be left out |
| `watch.battery(percent)` | Its battery now |
| `watch.news()` | It has something new; the app then syncs soon |
| `watch.progress(part)` | How far the sync is, 0 to 1 |
| `watch.synced()`, `watch.syncFailed(reason)` | How the sync ended. One of them has to follow every `onSync` |
| `watch.isCopied(key)`, `watch.copied(key)` | Whether something was copied before, and that it now is, by a name of up to 100 characters, such as that of a file. Kept in backups |
| `watch.minutes(list)` | Measurements by the minute, see below |
| `watch.sleep(list)` | Stretches of sleep |
| `watch.day(values)` | Values that stand for a whole day |
| `watch.workout(workout)` | A workout with its route |
| `watch.fit(name, key)` | Reads one of the `files` as a FIT file, which many watches save. The app takes the minutes, nights, days and workouts out of it, then marks `key` as copied and lets go of the file |
| `files.begin(name)`, `files.add(name, packet)`, `files.size(name)` | Put a file together outside of the script. Up to 4 at a time, 16 MB in all |
| `files.part(name, from, count)` | Up to 65,536 bytes of it |
| `files.rows(name, from, size, most, fields, bigEndian)` | Numbers from rows of the same length, as `[[place, type], ...]` with the [field types](#device-plugins) above. Much faster than reading them in the script |
| `files.inflate(name)` | Unpacks a file compressed with zlib. `false` when it isn't one |
| `device.reconnect(reason)` | This connection is of no use: make a new one after a while. For what the person can't fix; else use `device.fail` |
| `device.address()`, `device.packetSize()` | Its Bluetooth address, and how many bytes fit in one write |
| `device.phone()` | `maker` and `model` of the phone |
| `device.person()` | `heightCm`, `weightKg`, `birthYear` and `male`, for a watch that works out energy or distance with them. `null` until the body profile is filled in |
| `device.position(seconds)` | **(13)** The phone's newest position: `lat`, `lon`, `altitude` (or `null`), `accuracy` in meters and `time` in ms. Keeps the phone's GPS on for `seconds` more, at most 120, so a watch that starts its GPS gets a head start. `null` without permission, with location off or before a fix |
| `device.clock(seconds)` | `offset`: seconds to add to universal time at that moment (now if left out); `changes`: when that is next different, or `null` |
| `bytes.encrypt(mode, key, iv, packet)`, `bytes.decrypt(mode, key, iv, packet)` | AES as `"CBC"` (with PKCS padding), `"GCM"` (with a tag of 16 bytes) or `"CTR"` **(14)** (counter mode, `iv` is the first counter) |
| `bytes.pbkdf2(text, salt, rounds)` | A key of 32 bytes from a text, with SHA-256 and up to 10,000 rounds |
| `bytes.crc16(kind, packet, start)` | Checksum of the kind `"arc"` or `"xmodem"`. `start` goes on from an earlier one |
| `bytes.double(number)` | **(13)** 8 bytes, most significant first |
| `bytes.cobs(packet)`, `bytes.uncobs(packet)` | Packs a message so that it has no zero in it (COBS), and back |

**What it hands over.** Times are seconds since 1970, in universal time. Leave out whatever was not measured: a `0` counts as a
measurement. Except for the times, everything can be left out.

| Call | Gets | Fields |
| --- | --- | --- |
| `watch.minutes` | a list | `time` (when the minute began), `steps`, `distanceM`, `heartRate`, `restingHeartRate`, `oxygen` (%), `stress` (0 – 100), `bodyBattery` (0 – 100), `respiration` |
| `watch.sleep` | a list | `start`, `end`, `stage`: `AWAKE`, `OUT_OF_BED`, `LIGHT`, `DEEP`, `REM`, `SLEEPING` |
| `watch.day` | one | `time`, `restingHeartRate`, `hrv` (ms), `vo2Max` |
| `watch.workout` | one | `start`, `end`, `sport`: `RUNNING`, `CYCLING`, `CYCLING_INDOOR`, `WALKING`, `HIKING`, `SWIMMING`, `STRENGTH`, `OTHER`; `name`, `treadmill`, `activeS`, `kcal`, `distanceM`, `steps`, `climbM`, `heartRateAvg`, `heartRateMax`, `powerAvg`, `powerMax`, `cadenceAvg`, `route`: `[time, lat, lon, m]`, `heartRate`: `[time, bpm]`, `speed`: `[time, m/s]` |

A `name` is in English. It is translated if the app knows it. `kcal` is on top of resting. `speed` can be left out when there is a
`route`: the app then works it out from that. The same minute, night or workout may come again, and a newer report completes the older
one, so when in doubt ask for a little more than what is new.

**How a connection goes**

1. `onPair()` at the first time, if there is one, up to `device.paired()`.
2. `onConnect()`, up to `watch.ready(...)`. A device that never gets there counts as not connected, and the app tries again later.
3. `onWanted` when a workout or the open page wants live heart rate, sent on with `device.sensor`.
4. `onSync` when the app opens, after a workout, after `watch.news()`, and when the person asks for it. The app stays connected
   until the sync has ended. If the script does nothing more for a while, the app ends the sync.

**Phone notifications (15).** A band or watch that can show the phone's notifications says so with `"notifications": true`
in its `code`. Its page then has a **Phone notifications** card: the person turns it on, gives KinAttic Android's notification
access and picks the apps. While it is on, the app keeps the device connected, also with KinAttic closed, and calls:

| Function | Called when |
| --- | --- |
| `onNotification(n)` | The phone shows a notification of one of the chosen apps, or the app changed it (the same `id` again) |
| `onNotificationGone(id)` | It is gone from the phone: read, swiped away, or for a call answered or over |

`n` has `id` (a number that stays the same while the notification does), `app` (the app's package name, such as
`com.whatsapp`), `appName`, `title` (often the sender), `text`, `time` (when it was posted, seconds since 1970) and `kind`:
`call` (someone is calling), `missedCall`, `alarm` (an alarm or timer ringing now, gone once stopped), `message`, `email`, `event` (a reminder) or `other`. Titles have up to 200
characters, texts up to 1,000. Only the device sees them: the code can't keep them or send them anywhere else. Notifications
of KinAttic itself, ongoing ones (music, navigation, downloads) and silent summaries never come.

**Workouts and an app on the watch (16).** A watch that follows the phone's workouts says so with `"workouts": true` in
its `code`. While a workout runs on the phone, of any sport, the app calls:

| Function | Called when |
| --- | --- |
| `onWorkout(w)` | The workout changed what it shows, about once a second, and `onWorkout(null)` when it is over |
| `onInstallApp()` | The person tapped **Install the watch app again** on the watch's page |

`w` has `sport` (the plugin's id), `title`, `paused`, `seconds` (time so far), `values` (up to 12, each with `label`, `value`,
`unit` and `target`, which can be `null`), `step` (or `null`: the step of a planned workout, with `label`, `secondsLeft`,
`part` from 0 to 1 and `next`) and `actions` (up to 12 `{ id, label }`: what the sport can do now). Texts are already in
the person's language. When the person taps one of the actions on the watch, the script calls `watch.act(id)`; the sport
does it as if a controller button linked to it had been pressed, and drops it when no workout of that sport runs.

A file can also bring an app for the watch itself, in `code.app`: `{ "name": "...", "version": 1, "file": "<base64>" }`,
up to 1 MB. The script reads it as the file `"app"` and sends it to the watch in the watch's own way. Raise `version` with
every change of the app: the script remembers which one the watch has.

| The script can also call | What it does |
| --- | --- |
| `watch.act(id)` | The person tapped the action `id` of the workout on the watch |
| `watch.app()` | `name`, `version` and `size` of the app in the file, or `null` without one |
| `watch.appProgress(part)`, `watch.appInstalled(version)`, `watch.appFailed(reason)` | How sending the app goes; the watch's page shows it |

**In tests**, `on` can also be `sync` (with `value` as `since`), `settings`, `notification` (with the notification in `data`; what is left out is made up) and `notificationGone` (`value`: the `id`), `workout` **(16)** (what it shows in `data`, none when it is over) and `installApp`, and `expect` can be `act` (`text`: the id), `app` (`value`: the part sent or the version installed, `text`: why it failed), `ready` (`text`: the model),
`battery` (`value`), `news`, `progress`, `synced`, `syncFailed`, `reconnect`, `copied` (`text`: the key), `fit` (`hex`: the file, `text`: the key), and
`minutes`, `sleep`, `day` or `workout` with what was handed over in `data`. At least one test has to end in something the watch
saved. When a timer rings, the clock of the test moves on by its time. The address is `AA:BB:CC:DD:EE:FF`, 100 bytes fit in a packet, the phone is a `Model` by
`Maker`, the time zone is UTC, and the person is a man of 175 cm and 70 kg, born in 1986.

**Things the interpreter does differently** from a browser, found while writing the two examples:

- A `const` in a function or loop keeps its first value. Use `let` there.
- Generators (`function*`) are the handiest way to write a conversation with many steps. In them, use `var`: a `let` in a block is
  lost while the generator waits. End a statement after a `yield`, because a comma after it counts as part of it.
  `yield*` works, but an error does not pass through it.

Two examples to start from: [garmin-watch.fittrack](../plugins/examples/garmin-watch.fittrack), which copies FIT files, and
[huawei-band.fittrack](../plugins/examples/huawei-band.fittrack), which pairs, encrypts and hands over minutes, nights and
workouts itself. Their sources, with comments, tests and a pretend watch, are in `plugins/watches`, and
`python3 tools/build_watch_plugins.py` puts the files together. They are ported from Gadgetbridge, so they are under the AGPL-3.0.

## Controllers and sport actions

A controller and a sport are two plugins that know nothing of each other. From `api` 12 on, a controller only says which
**buttons** it has and when one goes down and comes up. Each sport lists its own **actions**. The person links the two in
that sport's settings, under **Controller buttons**, so the same button can do something else in every sport.

```
controller plugin                    app                                  sport
"buttons": [...]        ->   press, long press, double press   <-   its own actions
device.button(key, down) ->  the person's link in the sport    ->   does the action, within its limits
```

**The controller's side**, in a device's `code`:

- `buttons` **(11)** names its buttons, up to 16: `{ "key": "Y", "label": "Y" }`. `default` is a hint for the sports'
  first links, written as one of the older commands below. From `api` 12 on, `controls` is refused.
- `device.button(key, down)` **(12)**: call it with `true` when a button goes down and `false` when it comes up, once each.
  A device that cannot tell when a button comes up calls `device.button(key)`: that is a press.
- The app tells the gestures apart: a **press**, a **long press** (held for 600 ms) and a **double press** (a second
  press within 350 ms). A button with only a press linked fires as it goes down, without waiting.
- `onWanted(list)` is not empty while a workout listens to buttons. Keep the device awake then; when it is empty it can rest.
- A controller can pair **several devices**, such as two Clicks, each with a name the person gives it. Each runs its own copy
  of the code; nothing in the file changes for that.

**The sport's side.** A built-in sport lists its actions in `controllerActions` and listens while it records. A sport from
a file with `"controls": ["PAUSE"]` **(8)** in its `live` block has one action, `pause`.

| Sport | Its actions |
| --- | --- |
| Trainer rides | `power_up`, `power_down` (by the power step of the ride settings, 10 W at first; in a workout the FTP), `pause`, `next_step` (skips to the next interval of a workout) |
| Runs and walks | `pause`, `lap`, `skip_step` |
| Outdoor rides | `pause` |
| Gym | `tick_set`, `untick_set`, `reps_up`, `reps_down`, `weight_up`, `weight_down` and `rest_longer` (by the weight and rest steps of the gym settings), `skip_rest`. They change the next set to do |
| Sport from a file | `pause`, if it says so in `live.controls` |

**What the app guarantees**

1. An action only arrives while a workout of its sport listens, also with the screen off. Otherwise it is dropped.
2. It is never kept for later, repeated or answered. The controller does not learn what came of it.
3. The sport decides how far an action goes, and its own limits hold. That is a setting of the sport, the same its own
   screen uses (such as the power step of the ride settings), never of the controller.
4. A button does one action per sport. Linking it to another one takes it off the first. One action can have any number
   of buttons, of any controllers.
5. A link names a button of every device of a controller, or of one device only, when the person has more than one.
6. Before the person links anything, a sport starts from the older commands: a button whose command (its `default`, the
   person's choice in 0.1.352, or the name of a button of an older controller) has an action of the same id: `power_up`,
   `power_down` or `pause`.

**Older files.** A controller of `api` 7 to 10 lists `controls` and calls `device.press(name)`; each command is then a
button of that name. One of `api` 11 calls `device.button(key)`, which is a press. Their commands, still accepted in files:

| Command | Since | Meaning |
| --- | --- | --- |
| `POWER_UP` | **(7)** | One step more target power |
| `POWER_DOWN` | **(7)** | One step less target power |
| `PAUSE` | **(8)** | Pause the workout. When it is paused, go on |

**In Kotlin**, for plugins that come with the app, the contract is in `Controllers.kt` and `Monitors.kt` of `plugin-api`:

| Interface | Side | What for |
| --- | --- | --- |
| `DeviceRegistration.button(address, key, down)` | controller | A button went down, came up, or (null) was pressed |
| `SourcePlugin.controllerActions` | sport | `SportActions`: its actions, with ids that never change and names to show. |
| `SensorHub.listen(owner, sport)` | sport | Wants its actions from now until `release(owner)` |
| `SensorHub.actions` | sport | `ActionPress`: the sport and the action. Act only on your own sport |
| `SensorHub.buttons` | app | Every button event, for **Press it now** in the settings |

```
hub.listen("my-workout", "my-sport")
scope.launch { hub.actions.collect { if (it.sport == "my-sport" && it.action == CommonActions.PAUSE) togglePause() } }
```

**A new action** only needs a new id in the sport's list: it shows up in its **Controller buttons** right away, for every
controller.

## The guide a plugin brings

From `api` 8 on, a plugin has to bring its own user guide in `guide` **(8)**. While the plugin is on, the app shows it in
the last chapter of its user guide, *Guides of your plugins*, lists it in the contents, finds it in the search and opens it
from the **?** on the plugin's page. So the app's own guide never has to know a plugin.

```
"guide": {
  "en": [
    "This plugin tracks tennis: singles, doubles or practice.",
    "",
    "## Before a match",
    "",
    "1. Put on your strap or band.",
    "2. Tap **Start** and say how you play."
  ],
  "es-419": [ "..." ],
  "de": [ "..." ]
}
```

| Rule | |
| --- | --- |
| Languages | `en` is needed. The app takes its own language, else `en` |
| Text | Markdown, one line of text per item: paragraphs, lists, tables, quotes, code, **bold**, *italic*. From 80 to 20,000 characters per language |
| Headings | `##` and `###`. The app puts the plugin's name above them |
| Links | `https://`, a heading of the same guide (`#before-a-match`), or a document of the app such as `calories.md` or `user-guide.md#9-ai-assistant` |
| Pictures | None |

Say what the plugin is for, how to set it up, what its questions, settings and numbers mean, and what it cannot do.

## Formulas

Numbers, names, `+ - * / ( )`, and `< <= > >= == !=`, which give 1 or 0.

| Function | Gives |
| --- | --- |
| `min(a, b)`, `max(a, b)` | The smallest or largest, of 2 to 8 values |
| `clamp(x, low, high)` | `x`, kept between the two |
| `if(test, a, b)` | `a` when `test` is not 0, else `b` |
| `and(a, b)`, `or(a, b)`, `not(a)` | 1 or 0 |
| `abs(x)`, `sqrt(x)`, `pow(x, y)`, `exp(x)`, `ln(x)` | The usual maths |
| `bit(x, n)` | Bit `n` of `x`, 0 being the lowest. For flags in packets |

A formula has at most 1000 characters and always has to give a number. Dividing
by something that can be 0 fails the checks.

## Conformance checks

The same checks run **in the app before every install**, on your computer, and
in the project's CI for the examples. They try the plugin with many body
weights, durations, answers, settings and readings. When questions, settings and kinds of data have
very many combinations, they try every answer and a fixed selection of the combinations, so
the result is the same every time.

```
./gradlew -PjvmOnly=true :plugin-kit:checkPlugin -Pplugin=path/to/my-sport.fittrack
```

It needs JDK 17 or newer, no Android SDK. `-Pplugin` can also be a folder.

| Check | Passes when |
| --- | --- |
| `one-plugin` | The file holds one sport or one device and nothing else |
| `identity` | The `id` is not one of the app's own packs, and `author` and `description` are filled in |
| `readable` | Every field is known, has the right type, and every formula can be read |
| `guide` | It brings a [guide](#the-guide-a-plugin-brings) in English that can be shown, with links that lead somewhere. Asked from `api` 8 on |
| `look` | There is an icon that can be drawn |
| `color-scheme` | There is a color for the light and one for the dark theme, each with a contrast of at least 3 to 1 on that theme's cards |
| `settings` | Every setting has a label, limits or options, and an allowed default |
| `screens` | Card and tab labels fit, also translated, and their formulas only use values that exist |
| `prompt` | There is a label and an explanation for the AI, and its numbers only use values that exist |
| **Sports** | |
| `sport-description` | Names, inputs, options and defaults are complete and make sense |
| `plan` | With a `plan` block: it explains the sport to the AI in one line, and its minutes are 5 to 600 |
| `formula-values` | The formula only uses values that exist |
| `energy-range` | Calories are a number from 0 to 25 MET, for 35 to 180 kg and 1 minute to 24 hours, with every kind of answer |
| `energy-grows` | An hour burns something, and more minutes or effort never burn less |
| `sport-tests` | There is a test, and all of them give what they promise |
| `live` | With a `live` block: the data it accepts exists, and formulas only use that data |
| `live-range` | Its live formulas always give a number, and calories are not negative, with and without each kind of data |
| `live-tests` | All live tests give what they promise |
| **Devices** | |
| `device-description` | Name, unit, limits and `normal` make sense, and a [measurement](#measurements) from the table has its unit. For a watch: there are pairing steps, and no card or tab of its own |
| `device-input` | Readings can arrive by Bluetooth, by code or by hand |
| `packets` | There is a test packet with a reading, and all test packets give what they promise |
| `code` | The code does exactly what its test conversations say, and one of them ends in a reading, a live value or a press, for a watch in something it saved |
| `code-safe` | The code does not break with cut, changed or random packets |
| `goal-link` | There is an `effect`, a `measurement` the goals use, or a live heart rate or power, which count through the calories of workouts. A watch always has it |
| `effect-range` | The effect is a number of at most half the resting burn, for every reading from `min` to `max` |
| `normal-is-neutral` | A `normal` reading has no effect |
| `effect-tests` | There is a test, and all of them give what they promise |

`checkPlugin` also prints notes, such as a missing translation. Notes don't stop
a plugin from being installed. Passing the checks means that a plugin works and
stays within possible limits, not that its numbers are right: say where they
come from in `attribution`.

**After an update of the app**, the checks run again on every plugin the person installed. One that no
longer passes is switched off until a newer file or a newer app passes, and its card in **Plugins and
content** says why. What it recorded stays.

## Limits

- Code speaks Bluetooth Low Energy, and a band or watch also classic Bluetooth (`classic`, **(14)**). A device
  that needs its maker's cloud, a cable, or classic Bluetooth without being a watch can't be a plugin.
- Controlling a device during a workout, as the app does with smart trainers,
  still takes a built-in Kotlin plugin (`SourcePlugin` in `plugin-api`). Buttons that ask a workout for
  something don't: see `controls`.
- A sport's formulas know the current values, not the course of the last minutes. What needs it, the app
  works out: `acceleration`, `stepsPerMinute` and the totals of results.
- One sport is tracked at a time. Turning its plugin off or deleting it while it
  is tracked ends the session and saves it.
- What code remembers, such as a key, is part of the app's backup file.
- A plugin can't bring screens of its own design, or change the app's other
  screens.
- An effect is an estimate for calorie tracking, not medical advice.

For people working on the app: the code is in `plugin-kit`
(`PluginFile.kt` and `PluginUi.kt` are the format, `LiveSport.kt` live tracking,
`DeviceCode.kt` runs device code, `PluginConformance.kt` has the checks). In `app`, the screens are `InstalledPluginScreen.kt` and `LiveSportCards.kt`,
`LiveSports.kt` tracks a session, `InstalledDevices.kt`, `Watch.kt` and `DeviceConversation.kt` do the Bluetooth, `WatchScreen.kt` is the page of a watch, and `UpdateCheck.kt` checks again after an update. `SensorFusion` in `shared/core` combines devices, and
`MarkerEffects.kt` in `insights` adds the effects to each day.

People have plugins installed that were made for an earlier `api`, and the update check runs the same rules on them.
So a new or stricter rule must only apply from a new `api` number on, or it switches off plugins that worked.

## Built-in plugins in the code

The plugins that come with the app (rides, runs, gym, food, scale...) are Kotlin
modules under `plugins/`. Each one implements `SourcePlugin` from `plugin-api`:

| Member | What the app uses it for |
| --- | --- |
| `manifest` | Everything the app shows of it, see [The manifest](#the-manifest) |
| `status` | How far it is set up, for its entry in the settings: a state, one line and the button to its page |
| `attach`, `detach` | The plugin gets its settings, the records, the sensors and the AI |
| `ongoing` | What it is recording now: the bar above the tabs, going back to it, and not letting it be turned off meanwhile |
| `onHostState` | It was turned on or off, or the app came to the front: start or stop scanning and syncing |
| `deleteSession` | Deletes a workout with the files behind it |
| `recalculations` | Works out calories of saved workouts again when the formulas change |
| `addRecording` | A device recorded the same workout and handed its data over later, as a `DeviceRecording`: combine it and work the calories out once. Never add the two up. Answers `Unchanged`, `StoredAgain` or `Figures` with the workout's new numbers |
| `lacks` | What a finished workout has no values of yet. The app asks the devices for it a few times. Without it: the heart rate, when there is none |
| `routeOf` | The GPS route: the map of a workout and the altitude line in its charts |
| `promptInfo` | What it can tell the AI assistant |
| `options` | What can be set in it, for **Search all settings**: each setting's name exactly as on its page, and other words to find it by |
| `readings` | Finer values than the saved records, for the day the person opens in **Collected data** |
| `dataFolders` | The folders with files of its own, and how each kind of file is read, so that backups take them along and a restore checks them first |
| `exports` | Its workouts in formats other apps read, such as TCX and GPX, for every backup |
| `showsMiles` | Whether the person wants an activity in miles, if the plugin has a setting for it |
| `homeNumbers` | Up to three numbers and a bar for its Home card. Left out, a sport shows its last 7 days |
| `changes` | Anything that makes `status` or `homeNumbers` answer differently without a new record, such as a device that connects |
| `lastSyncEpochMs` | When it last fetched saved data, for **Collected data** |

### The manifest

The app says nothing about a plugin itself. Home, the bottom bar, the settings, the search and the widget are built from
its `PluginManifest`:

| Field | What it is |
| --- | --- |
| `id`, `name`, `title`, `version`, `description` | Who it is. `title` is its name in the settings, if that says more than what it recorded |
| `roles` | What it is in the app, at least one: `SPORT` records workouts, `SOURCE` measures or fetches something, `WEARABLE` hands over days and nights, `CONTROLLER` has buttons for a workout, `TOOL` works with what the others recorded |
| `look` | The name of an icon and its colors for the light and the dark theme |
| `produces`, `capabilities` | What it records, and what it needs from the phone |
| `brings` | What the person misses when it is off |
| `collects` | What comes in, for the search of the settings. Only a tool can leave it out |
| `tab` | Its button in the bottom bar. Plugins that name the same tab share it |
| `start` | Its button on Home, and on the widget |
| `usedByWorkouts` | Every workout uses it, so it stays on during any of them |
| `reads` | What it may read of what others recorded, as `DataKind`s: `WORKOUTS`, `FOOD`, `BODY`, `HEART_RATE`, `DAILY_ACTIVITY`, `SLEEP`, `DEVICE_READINGS`, `GOALS`. It always sees its own records |

`ManifestConformance` (`plugin-kit`) checks all of it, by the same rules for icons and colors as for a plugin from a file.
`ManifestTest` runs it on the app's plugins, so the build fails when something is missing. The `key` of a tab
and of a start button is saved: never change it.

A plugin that keeps items people can add and share, such as routines or foods, also implements `BringsContent` (`content`)
and names its sections there.

### The page of a finished workout

It belongs to the app and is the same for every sport, built in or installed (`FinishedWorkout` in `app`,
`WorkoutChartsScreen.kt`): the date and title with share and delete, one card with the numbers, how they were measured, the
route, the charts and the heart rate zones. All of it is drawn from the session record and its series, so a sport gets the
page without doing anything. Never build another one:

- A tab that lists finished workouts opens it with `LocalWorkoutCharts`, or shows it in its own place with `WorkoutPage`
  (`ui`), also for the workout that was just completed (`finished = true` adds the Done button).
- What only this sport has, such as the rests of a gym workout or the splits of a run, it hands over as `WorkoutDetails`: more
  numbers, a file to share, and cards that follow the charts. The plugin hands it over with `PluginScreens.workoutDetails`.

### Its part of the user guide

A built-in plugin brings its own chapter and its devices in `guide/en.md`, `guide/es-419.md` and `guide/de.md` in its folder. Each
part starts with a line that says where it goes and in what order, such as `<!-- chapters 10 -->`: `chapters` for a chapter,
`devices` for a page in the chapter **Devices and data**, `compatible` for **Compatible devices**. Write chapters and links
to them without their number. `python3 tools/build_user_guide.py` puts the guide together and numbers it; with `--check`,
which every release runs, it fails when a language is missing. The pictures are in `docs/images`.

A sport page starts in one order, which the person can change by dragging: start card, devices, week, Favorites, plans and workouts to
choose from, and finished ones last. Workouts are `WorkoutCard`s from `:ui` (star in the corner,
share, play; a tap opens it), starred ids go in `Favorites` (`:shared:core`), cards are
`FeedSpacing` apart. Build the page with `ReorderableFeed` from `:ui` instead of a `LazyColumn`:
`fixed {}` for the title, `card(id) {}` and `section(id) { … }` for the rest, `sortable(…)` for a list
people may sort. The page name and the ids are saved, so never rename them. A text field in a card needs
`Modifier.keepsLongPress()`, or holding it would move the card.

**Devices register themselves, and workouts ask by measurement.** Nothing else in the app names a band,
a watch or a scale:

- A plugin connected to a device calls `context.sensors.register(id)`. On the `DeviceRegistration` it gets,
  `offers(metrics, precision)` says what its devices can measure, `show(devices)` which are there, and
  `give(address, metric, value)` passes a value on. `wanted` holds what workouts need right now: measure
  that, and nothing when it is empty. For buttons, see [Commands](#controllers-and-sport-actions).
- The precision is `EXACT` for a strap or power meter, `WRIST` for a band or watch, and `LATE` for saved
  values that arrive minutes later. The best one with something to say counts. A `LATE` device is only
  asked for what no `WRIST` device offers.
- A workout calls `acquire(owner, wants)`. Built-in sports want `SensorHub.FOR_WORKOUTS` (heart rate, power,
  cadence and speed), a sport from a file what it accepts. A workout
  can also take [commands](#controllers-and-sport-actions) from a controller.
- A band, watch or ring implements `WearablePlugin` (`plugin-api`), a scale `WeighInPlugin` (`shared/android`). Home,
  the workouts and the **Weigh in** tab work with every plugin that does.
- What a device saved by itself takes one way to every sport. Its `RecordingSource` says what it has between two times, by
  kind of value and in the units of `Measurements`, and what came with its own workouts. The app makes one
  `DeviceRecording` of it (values by kind, and the route) and hands it to the plugin that owns the workout with
  `addRecording`. For a sport from a file the app does the plugin's part. Neither side learns who the other is.
- A button that asks for it right away calls `context.recordings?.look(id)` and shows `context.recordings?.message`.
- The search opens the plugin's page and lights the setting up. Give the setting `Modifier.findable(name)` (the
  sliders, switches and headings of `SettingsSheet` have it), open the sheet it is on in `OnSettingWanted(id) { … }`,
  and on a scrolling page call `ScrollToWanted(id, list)`. All are in `:ui`.

Everything but `manifest`, `status`, `attach` and `detach` can be left out. To add a built-in plugin:

1. Write the module. Sports that move can build on `MovementTracker` (`shared/core`)
   and `MovementController` (`shared/android`), Bluetooth devices on `DeviceLink`.
2. Create it in the `plugins` list in `FitTrackApp.onCreate`.
3. Hand over its screens: implement `PluginScreens` (`ui`) with its tab, its page, its part of finished workouts and its
   editors. Each gets a `PluginUiHost` for what only the app does, such as opening another page or the paired devices.
   Only the few tabs that several plugins share are put together in `shell/PluginTabs.kt`. The rest comes from its manifest.
4. If it carries out items the assistant plans, implement `PlanSupport` (`shared/core`, package `app.fittrack.plugin.plan`):
   what to tell the assistant, how a planned item is filled in, and its buttons. The `PlanHost` it gets adds the plan's own
   content to the lists and opens tabs. The saved names of plan items do not change.
5. Write its part of the user guide.

### What keeps plugins apart

- **Modules.** A plugin is built with `plugin-api`, `plugin-kit`, `content`, `shared`, `insights` and `ui`, never with
  `app` or another plugin, and none of those knows a plugin. What it needs from others comes through its
  `PluginContext`. `PluginIsolationTest` fails when this is broken, or when one more file of the app names a plugin.
- **Shared code.** `plugin-api` holds the contract. What several plugins work out alike (sensor fusion, body composition,
  the free web searches, paired devices and live readings) is in `shared/core`. `insights` sees installed plugins
  only through `InstalledPluginList` in `plugin-api`.
- **Records.** Every record is signed with the plugin's id. The app refuses a record in the name of another plugin, and a
  plugin can only withdraw its own. A plugin sees its own records and the kinds its `reads` names, nothing else: in its
  `PluginContext`, its status and Home numbers, its screens (`PluginUiHost.records`) and its part of finished workouts.
- **Network.** A plugin goes online only through `Network.open(pluginId, url)` (`shared/core`). It opens web addresses only,
  never files, and only for plugins whose manifest has the `NETWORK` capability. The assistant, which carries the person's
  data and AI keys, may only reach the AI providers. `PluginIsolationTest` refuses connections of a plugin's own.
- **Files and settings.** Each plugin has folders and settings of its own. The app knows what is in them
  only through `dataFolders`. A plugin reaches them only through `PluginFiles` (`shared/android`): `folder` must be one
  of its `dataFolders`, and `cache`, `exports`, `settings` and `secrets` are its own. It never opens `filesDir`, `cacheDir`
  or `getSharedPreferences` itself.
- **Capabilities.** `manifest.capabilities` names everything its code uses from the phone, such as Bluetooth, location,
  the network or Health Connect. `PluginIsolationTest` compares the two.
- **Failures.** When a call from the table above fails, the app writes it to the log and goes on without the answer
  (`PluginHost.kt`). A plugin whose `attach` fails stays off until the app is opened again: its page does not open,
  and **Settings › Plugins** says that it could not start. The other plugins and all records are not affected. `PluginHostTest`
  opens every page with each plugin missing in turn. Background work runs in `pluginScope(id, context)` (`shared/android`),
  never in a `CoroutineScope` of its own: when it fails, the app stops only that plugin, as after a failed `attach`.

This has a limit: built-in plugins run in the app's own process, so an error in a plugin's own screen can
still close the app. Installed plugins have neither. They are formulas, and code that runs locked up: `DeviceCodeTest` lists
everything a script can call, so a new way out has to be added on purpose. Before one is installed, its page lists what it
gets. No code is loaded from outside the app (`PluginIsolationTest`).

The app names plugins on purpose in a few places, listed in `PluginIsolationTest`: where they are created and
described (`FitTrackApp.kt`, `BuiltInPlugins.kt`, `SourceStatus.kt`), where their pages are put in the tabs, in the **Cycling** tab,
where indoor and outdoor rides meet, Home's next workout, and content packs. The assistant's link to the plugins (`PlannerBridge.kt`)
names only the assistant: the other plugins answer it through `PlanSupport`.

### Pages and data

Its **Collected data** page comes by itself from the records it saves. Two things are
optional: `synced` in its status gives the time of the last sync, and
`SourcePlugin.readings(fromMs, toMs)` hands over finer values than the saved records
(bands and watches do this for heart rate by the minute), for the day the person opens.

Its screens take every color from `FitColors` or a `ColorPair` while drawing, never from a
value kept at the start, so they follow the theme. `HeroCard` is for deep gradients, with white
text in both themes.

Settings, Pair a device, Home cards, the tab bar and the assistant read that list, so
no screen has to be changed. Lists, numbers and texts a person may want to change go
into a [content pack](content-packs.md), not into the code.
