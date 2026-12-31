# KinAttic user guide

<img src="images/kinattic-logo.png" width="220" alt="KinAttic">

**Your fitness, from every device. Kept by you, shared with your kin.**

**New here? Start with the [quick start](quick-start.md):** five minutes from
install to your first logged day.

KinAttic puts everything you track in one place: food, weigh-ins and body
composition, indoor and outdoor rides, runs, home gym sessions, anything you log
by hand, and what your band or watch
records. Each kind of data comes from a **plugin**, and the dashboard and history
combine them all.

The name says what it is for: **kin**, the people you pass workouts, exercises and plugins around with, and an
**attic**, your own place at home where everything you record is kept. What you record stays on your phone: there is
no account and no server of ours, nothing is uploaded unless you send it yourself, and the app is free, with no ads and
no tracking. see [Privacy](#2-privacy) for the few times it goes online.

There is also a [quick start video](video/fittrack-quick-start.mp4). To understand
how the app is put together, read [How plugins work](#16-how-plugins-work) first.

> Screenshots use made-up sample data.

**Contents**

- [Quick start](quick-start.md)

1. [Getting around](#1-getting-around)
2. [Privacy](#2-privacy)
3. [Home dashboard](#3-home-dashboard)
4. [Gym](#4-gym)
5. [Ride (indoor and outdoor)](#5-ride-indoor-and-outdoor)
6. [Run](#6-run)
7. [Food](#7-food)
8. [Weigh in](#8-weigh-in)
9. [AI assistant](#9-ai-assistant)
10. [History](#10-history)
11. [Devices and data](#11-devices-and-data)
12. [Backup, restore and reset](#12-backup-restore-and-reset)
13. [Widgets and the Galaxy Z Flip cover screen](#13-widgets-and-the-galaxy-z-flip-cover-screen)
14. [How the numbers are worked out](#14-how-the-numbers-are-worked-out)
15. [Troubleshooting](#15-troubleshooting)
16. [How plugins work](#16-how-plugins-work)
17. [Plugins, content packs and sharing](#17-plugins-content-packs-and-sharing)
18. [Compatible devices](#18-compatible-devices)
19. [Licenses](#19-licenses)
20. [Guides of your plugins](#20-guides-of-your-plugins)

---

## 1. Getting around

### Tabs and pages

The bottom bar has a tab for each activity, minus those of [plugins you turned off](#17-plugins-content-packs-and-sharing).
The tabs show only icons; each page has its name at the top. [Plugins you install](#installing-a-plugin) can add a tab.

| Icon | Tab | What it's for |
| --- | --- | --- |
| House | **Home** | Today at a glance, the week, weight trend |
| Dumbbell | **Gym** | Routines and strength workouts |
| Bike | **Ride** | Smart trainer rides indoors, GPS rides outdoors |
| Runner | **Run** | Outdoor GPS and treadmill runs, and walks |
| Apple | **Food** | Food diary, goals and body profile |
| Scale | **Weigh in** | Smart scale or typed weight, body composition |
| Clock | **History** | Lifetime totals and trends |
| Sparkle | **Assistant** | An AI assistant for workouts, meals and plans (needs your own AI account) |

- **Swipe** left or right to go to the next or previous tab; past the last one you come round to the first. Charts,
  sliders and rows of cards keep sideways swipes for themselves.
- **Long press a tab** until the phone buzzes and drag it to change the tab order.
- **Hold a card** on Home or any sport or plugin page and drag it up or down to change the order of the page. Hold a
  section title (Favorites, Routines, Recent …) to move the whole section. Lists by date stay in order of date.
- **Show or hide cards**, the last button of every page, has a switch per card of that page.
- **Back** is the phone's own back button or gesture: pages have none. It closes one step at a time and, on a tab, goes
  to Home; on Home it leaves the app.
- **Delete** is the trash can at the top right of a page, next to share and the star; in lists it is at the end of the
  row. The app asks first or offers **Undo**.
- **Plus and minus** repeat while you hold them. **Details** opens a longer explanation, **Hide details** folds it.
- **Charts** all read the same way: slide a finger over one to read each value and its date.
- **Filter chips** sit in up to two rows that scroll sideways together, and can be combined; **All** clears them.

The app remembers tab and page orders and hidden cards, and backups include them.

<img src="images/home-drag.png" width="250" alt="Dragging a card on Home">

### Settings and help

The **cog** at the top right of Home opens the **Settings**. Its **magnifying glass** finds any setting in the app,
such as `pounds` or `dark`: tap a result and the app opens that page and lights the setting up.

| Part | What is there |
| --- | --- |
| **Activities** | Gym, Ride, Run, Food and the sports you installed: one tap opens their settings |
| **Devices** | Each paired device, with a green dot while connected; **Pair a device** adds [another one](#11-devices-and-data) |
| **Look and language** | Color theme, app language, [street maps](#street-maps), [Home cards](#home-cards) |
| **Assistant** | Your AI provider, model and limits for the [assistant](#9-ai-assistant) |
| **All data** | [What your devices and activities recorded](#collected-data) |
| **Plugins** | Turn sports and devices on or off, [add new ones](#17-plugins-content-packs-and-sharing), content packs |
| **Backup** | [Save everything to a file, restore it, or start over](#12-backup-restore-and-reset) |
| **User guide** | This guide and the quick start |

<img src="images/settings.png" width="250" alt="Settings"> <img src="images/settings-more.png" width="250" alt="The rest of the settings">

- **Help:** the **question mark** next to the cog opens this guide, offline and in the app's language when its language
  pack brings it. The **magnifying glass** searches the guide, the quick start and the other help pages.
- **Color theme** (**Look and language**): **Same as phone**, **Light theme** or **Dark theme**. The widgets are always
  dark.
- **App language** (**Look and language**): **Phone default**, **English** and every language pack that is on (Spanish
  and German come with the app). **Add a language pack** opens a pack file, such as
  [Português (Brasil)](examples/portugues-brasil.fittrack). Missing phrases show in English; names you typed stay as
  you wrote them.

<img src="images/guide-in-app.png" width="250" alt="The user guide in the app"> <img src="images/settings-theme.png" width="250" alt="Choosing the color theme">

### Every sport works the same way

Gym, Ride, Run and every sport you install share the same page, cards and settings. Their own chapters only add what
is different.

**The page of a sport**, as it starts out:

- **Start card** at the top: pick how (for example indoors or outdoors) and a goal, then **Start**. It opens on what
  you started last. The GPS only comes on when you pick an outdoor workout or start, and goes off when you leave the tab.
- **Favorites**, then the workouts, routines or plans to choose from. **+ Add** imports a file, searches free open
  collections ([you choose which](#search-sources)) or asks your AI provider.
- **This week**: the week's workouts, time, calories and what matters for the sport, such as volume or distance.
- **Devices**: pair a trainer, strap or sensor ([how](#11-devices-and-data)).
- **Recent** workouts at the end; the clock at the top lists them all.

**Workout cards** look and work the same everywhere: the **star** makes a favorite, the **share button** sends it
([Sharing](#sharing)), the **play button** starts it at once, and tapping the card shows what is in it.

**During a workout** it keeps going while you use other pages or apps, or lock the phone; only its own **Finish**
stops it. A bar above the tabs shows its time: tap it to go back. Every paired sensor is used by itself:

- **Heart rate** from a Bluetooth strap is live. A watch or band [connected directly](#watches-and-bands-with-a-plugin)
  sends it every few seconds; one that comes through Health Connect is filled in after the workout
  ([details](#one-workout-several-devices)).
- **Calories** come from power or heart rate when there is one, otherwise from the activity's effort (MET) and your
  weight ([how](#14-how-the-numbers-are-worked-out)).
- **A controller**, such as the Zwift Click, can do what you link its buttons to ([how](#controller-buttons)).

**Sport settings**: the cog at the top of a sport opens a sheet of sliders and switches. Changes apply at once; swipe
the sheet down to close it. The same settings come back in every sport that needs them:

- **Body weight**: follows your latest weigh-in; moving the slider offers **Log … as a weigh-in**.
- **Show miles** or **Show pounds**: the units of that sport.
- **Controller buttons**: what each button of a controller does in that sport.
- **Search sources**: where **+ Add** searches.
- **Your own workouts** (rides, runs, plans): tap one to change it, or create a new one. The trash can at the top right of
  the editor deletes it. Each is also listed under **Settings › Plugins** to share or turn off, and backups include it.
- The switch at the end turns the plugin off.

### Search sources

<img src="images/search-sources.png" width="250" alt="Search sources of the gym">

The free searches behind **+ Add** look in open databases, and you choose which under **Search sources** in the settings
of each plugin that has a search (Gym, Ride, Run, Food):

| Search | On at first | You can add |
| --- | --- | --- |
| Foods | Open Food Facts, USDA | Your country's Open Food Facts site, a server that answers like the USDA, a `.fittrack` file with foods |
| Exercises | Free Exercise DB, wger | A list of exercises in a file, a wger server of your own |
| Rides, runs | Workout collections on GitHub | Any public GitHub repository with Zwift workouts (`.zwo`) |

The switch next to a source turns it on or off. **Add a source** takes a name and an address, and **Try it** checks it
at once. Tap a source to change, share or delete it. **USDA** answers only a few searches a day without a free key of
your own. Your sources and keys are in your backups; a key is never in a file you share.

### The page of a finished workout

<img src="images/workout-charts.png" width="250" alt="The page of a trainer ride"> <img src="images/workout-charts-together.png" width="250" alt="All values in one chart">

Every finished workout has the same page, whatever the sport, including those your band recorded. It opens by itself
when you finish (with **Done** at the end), and when you tap a workout on Home, in History or on its tab. From the top:

- **Share** and the **trash can** at the top right. Share sends a trainer ride as a TCX file (Strava, Garmin Connect,
  intervals.icu), a workout with a route as GPX ([what a route gives away](#sharing)), a gym workout as a
  `.fittrack` file.
- **The numbers**: time, active calories and heart rate, then the sport's own, such as distance, pace, power or volume.
- **How this was measured**: what the calories rest on, and which devices took part.
- **The route** of a GPS workout, on a [street map](#street-maps) if you turned that on.
- **The charts** of everything recorded: power, heart rate, cadence, speed, altitude, distance.
- **Heart rate zones**, then **what only this sport has**: exercises and rests, splits, best efforts.
- **One button** to make something new from it: **Save as routine** (gym) or **Save as workout** (trainer ride).

**The charts:** each value has its own chart on the same clock, with a line per device that measured it. Tap a name to
hide or show its line. **One chart** puts all lines together to compare their shapes; **Separate** goes back. Slide a
finger to read every value at one moment, and drag the ends of the slider below to zoom. A gap is a pause or a lost
sensor. The app remembers what you hid and chose.

### Deleting workouts

<img src="images/home-pick.png" width="250" alt="Two workouts selected on Home">

Delete one workout with the trash can next to it or at the top right of its page. For several, in any list of finished
workouts: **hold** one until the phone buzzes, **tap** the others (or **Select all**), then tap the **trash can** and
confirm.

What was saved with it goes too: heart rate, power, route and your band's copy, which doesn't come back on the next sync.
It leaves History and your totals. Steps, sleep and the heart rate of your days stay. Deleting can't be undone.

### Sharing

The share button (on workouts, routines, runs, plans, exercises, foods and packs) makes a small `.fittrack` file and
opens Android's share menu. The other person taps the file in KinAttic, sees what is inside and chooses **Add**; if
tapping doesn't offer KinAttic, they save it and use **Add from a .fittrack file**. Routines keep their weights and
reps; AI plans leave out the request you typed.

A finished workout with GPS (run, walk, outdoor ride) is sent as a **GPX** file for Strava, Garmin Connect or map apps.
The app first tells you what it gives away: **the whole route with times, also where you started and finished, which
may be your home**. Trainer rides go as **TCX**.

<img src="images/run-recent.png" width="250" alt="Recent runs and walks"> <img src="images/share-route.png" width="250" alt="Question before sharing a route">

To write your own files, see [Content packs and `.fittrack` files](content-packs.md).

## 2. Privacy

- Your data lives in the app's private storage on your phone. There's no
  KinAttic account or server.
- No ads, no analytics, no tracking.
- The app only goes online when you ask it to:
  - Free searches go to the [search sources](#search-sources) you left on, also those you added. Open Food Facts, the
    USDA and wger get the words you typed, and the USDA your key if you entered one. Lists of exercises or foods and the
    workout collections on GitHub are downloaded and searched on the phone, so they never see what you look for.
  - Street maps, if you switch them on ([street maps](#street-maps)), ask OpenFreeMap, or EOX for satellite pictures, for the area on
    screen. Like any website it sees your internet address, but it gets no route, name
    or other data. Switching them off also deletes the map pieces kept on the phone,
    and backups leave them out.
  - AI requests go to the provider you connected, with your own key, and carry
    only the items you left on under [What to send](#what-to-send), plus what you
    typed and the photos and files you attached to that request.
  - **Copy prompt** and **Share prompt** send nothing themselves. The text holds the same items and goes
    only where you paste or share it.
- Voice input is turned into text on the phone. Recordings go to the AI provider
  you selected only if you switch on **Use your AI provider for voice input** ([how](#speak-instead-of-typing)), and
  the app never keeps them.
- Plugins you install can't reach your data, the internet or the rest of the
  phone ([how](#16-how-plugins-work)).
- The steps your phone counts stay on it. Android writes them down in Health Connect, without an account and without
  GPS, and KinAttic only reads them. The switch on [their page](#phone-steps-and-walks) stops that.
- Health Connect access is read-only. **Disconnect** on its page stops KinAttic from reading it, and you can remove the
  access itself at any time in Health Connect settings.
- A watch or band connected through its plugin talks only to this phone. Nothing goes to its maker.

## 3. Home dashboard

<img src="images/home.png" width="250" alt="Home"> <img src="images/home-week.png" width="250" alt="Your week"> <img src="images/home-weight.png" width="250" alt="Weight">

This is the order at the start, from top to bottom. Hold any card below the greeting and
drag it to [change it](#1-getting-around):

- **What to do next**: the workout to start with, and one button, **Start workout**. It is the first of these that
  there is: today's workout from a plan of the [Assistant](#9-ai-assistant), the next run of the training plan you
  follow, or a favorite you haven't done today. Tap the card to look at it first. With none of them, the card says so:
  star a workout or start a plan, and it waits here for you. Below it are **Log food**, which opens the search for the
  meal of this time of day, and **Log activity**.
- **Finish setting up**: only while something is missing. Tap a line to do it: **Choose your sports** (the others leave
  the app until you bring them back), your body profile, a weigh-in, a weight goal and a calorie goal. **Hide this card**
  puts it away.
- **Today**: the ring shows calories left against your daily goal. Next to it:
  eaten, burnt by workouts, and the balance against your estimated total burn
  (resting plus daily life plus workouts). Protein, carbs and fat bars sit below.
- **Cards of your plugins**, the ones you chose under [Home cards](#home-cards),
  for example gym sessions this week or your latest temperature. Tap one to open
  the plugin.
- **From your band**: steps (also those your [phone counted](#phone-steps-and-walks) while you were without it), resting heart rate and last night's sleep, with a
  week of step bars. It is there once a band is paired with KinAttic or a device
  sends its data through Health Connect. With both you get a card for each. It is
  the only kind of plugin card that is on from the start.
- **Quick cards**: jump to an activity, a sport you installed, food, the
  scale. They start in the order of the bottom bar; swipe for more. Hold one and drag
  it sideways to sort them, or up or down to move the whole row.
- **Your week**: workouts, active time and calories burnt in the last 7 days,
  split by activity.
- **Eaten vs burnt**: a bar pair per day, with your goal as a dashed line.
- **Weight**: current weight, goal, and what's left (**History** opens every
  weigh-in), and a chart of your weigh-ins. With a goal, a dashed curve shows where your
  weight is heading, up to where it meets the goal, and the shaded band around it where it will probably be. Below are
  the date you are likely to reach the goal, the earliest and latest probable date, and whether that
  is in time for your deadline. **Details** shows your pace and where it comes from. The projection needs 3 weigh-ins over a week, or 3 days of food
  logging plus a body profile. A weigh-in was done with clothes on?
  [Take them off](#weighed-with-clothes-on). [How it is worked out](#14-how-the-numbers-are-worked-out).
- **Body composition**: weight, body fat and muscle of the latest full scale reading; **Details** adds the rest (BMI,
  water, visceral fat, bone mass, BMR …). Tap **History** to see each
  measurement over time; swipe left or right to go from one measurement to the
  next, or tap its chip.
- **Recent activity**: your latest workouts from any plugin. Tap one for
  [its page](#the-page-of-a-finished-workout); the trash can next to it [deletes it](#deleting-workouts).
- **Log activity**: not a card of its own but the button at the top. For anything you did without a
  device or your band, like indoor soccer or a swim: tap it, pick
  the sport (or name your own), when it started, how long it took and how hard it
  was. The app estimates the calories from your weight (you can change the
  number) and the activity counts in your totals. Soccer, futsal and basketball
  count as running. What you logged is under **Recent activity** and in History, where you can delete it like any workout. Sports from
  [plugins you installed](#installing-a-plugin) are in the same list and ask
  their own questions, such as singles or doubles.

### Home cards

<img src="images/home-cards.png" width="250" alt="Choosing Home cards"> <img src="images/plugin-home.png" width="250" alt="Plugin cards on Home">

Every plugin, built in or installed, has a small card for Home. All but the
band's start switched off. Open **Settings › Look and language › Home cards** and switch on the ones you want. Hold and drag to change their order,
in that list or right on Home. The quick cards that start an activity are
separate: they have [their own order](#3-home-dashboard). The band has no start card: open it from **Settings › Devices**.

A watch or band with [a plugin of its own](#watches-and-bands-with-a-plugin) is in the list once it is paired, and
**Band and watch (Health Connect)** once a device sends data through Health Connect. While one is
paired, that takes heart rate, blood oxygen, sleep or a workout with heart rate from
another device in the last 7 days: older data from the same device and the steps your
phone counts don't bring the card back.

## 4. Gym

<img src="images/train.png" width="250" alt="Gym"> <img src="images/train-routines.png" width="250" alt="Routines">

Gym is for strength workouts, with or without a routine. The page, cards and settings work
[like those of every sport](#every-sport-works-the-same-way); this chapter is what only Gym has.

**Starting a workout**: **Empty workout** starts without a routine, and you add exercises as you go. Or start a routine
with its play button or **Start workout**.

**Routines and exercises**:

- **New routine**: tap **+ Add**, name it, **+ Add exercises** from the catalog of 560, and set the planned sets and
  rest per exercise. **+ New** makes an exercise of your own.
- **Open a routine** to see every exercise with its sets, weights and rest. Tap the arrow on one to change it, or its
  name for how to do it; hold and drag to reorder. The button at the bottom is **Start workout**, or **Save** after a
  change.
- **Find an exercise**: type a name, a muscle or a piece of equipment in everyday words, such as `traps kettlebell`. The
  **filter button** next to the search holds the muscles and the equipment. Exercises that train the muscle most come
  first, those that only help under **Also train**. **How to** shows the steps.
- **Exercise library**: a card to look through every exercise, with the same search.

<img src="images/train-routine.png" width="250" alt="An open routine"> <img src="images/train-exercises.png" width="250" alt="Exercises found by muscle and equipment">

**During a workout**: log weight × reps, or a time (type only the digits: 130 becomes 1:30). Logging a set starts the
rest timer; **− / +** changes the rest. The clock and rest timer run on in the notification, and the phone beeps and
vibrates when rest ends, also with the screen off. An exercise folds up after its last set. Changing the reps or time of
a set also changes the sets still to do of that exercise.

**After the workout**: **Finish** saves it with volume, sets, reps and calories, and opens its
[page](#the-page-of-a-finished-workout). **Rest between exercises** there lists how long you rested before each exercise
and between sets (counted from one ticked set to the next, less about 3 seconds per repetition). **Save as routine**
keeps a workout that didn't follow one. **Discard workout** throws it away.

**Gym settings** (cog at the top of the Gym tab):

- **Default rest**: for new exercises, off to 5 minutes.
- **Body weight**: for the calorie estimate.
- **Show pounds**.
- **Weight step** and **Rest step**: how far the weight and rest buttons go, also from a controller (2.5 kg or 5 lb,
  and 15 s at first).
- **Rest countdown sound**: beeps at 3, 2, 1 and a longer tone at media volume, over your music.
- **Controller buttons**: tick off sets, change reps or weight, skip or lengthen the rest.
- **Search sources**.

<img src="images/train-rest.png" width="250" alt="Rest between exercises on the page of the workout"> <img src="images/settings-gym.png" width="250" alt="Gym settings">

## 5. Ride (indoor and outdoor)

<img src="images/ride.png" width="250" alt="Ride"> <img src="images/ride-workouts.png" width="250" alt="Ride workouts"> <img src="images/settings-ride.png" width="250" alt="Ride settings">

Ride is for the smart trainer indoors and the bike outdoors with the phone's GPS. The page, cards and settings work
[like those of every sport](#every-sport-works-the-same-way); this chapter is what only Ride has.

**Starting a ride**: the start card offers **Trainer** or **Outdoor**.

- **Trainer**: any Bluetooth **FTMS** smart trainer (Wahoo KICKR, Tacx, Elite, Saris and most trainers since 2019).
  The badge says whether it is connected; if it says **Trainer offline**, pedal a few turns to wake it up.
  - **Just ride**: you set the power (ERG mode) with **− / +**, starting at 50 W.
  - **Workout**: pick one from the list below.
- **Outdoor**: a road or gravel ride with the phone's GPS: **Just ride**, or a **Distance** or **Time** goal.

**Workouts**: nine structured workouts and the ones you add, grouped by intensity (Recovery, Endurance, Tempo,
Threshold, HIIT) and filtered by kind and length.

- Targets are a share of your **FTP**, the power you can hold for about an hour. **TSS** says how hard a ride is: one
  hour at your FTP counts 100.
- Tap one to preview its profile; slide a finger over it to read each level's watts, share of FTP and length.
- **Time to ride**: in the preview, choose how long you have (20 to 120 minutes with a tap, 5 to 240 with **−** and
  **+**). Every interval gets longer or shorter by the same factor, at the same power. **Original** goes back.
- **+ Add** also imports a workout file: a small JSON file that lists the workout's intervals, when each one starts and
  its power as a share of your FTP.

<img src="images/ride-time.png" width="250" alt="A workout set to 45 minutes"> <img src="images/ride-levels.png" width="250" alt="Reading one level of a workout">

**During a trainer ride**: live power, cadence, heart rate, speed and distance, a power chart, the current interval with
a countdown, and the next steps. Beeps sound at 2 s, 1 s and each new interval. In a workout, **− / +** shifts the whole
workout's FTP. The ride pauses if the trainer drops out and goes on when it is back. Cadence shows a dash when neither
the trainer nor a sensor measures it.

**During an outdoor ride**: speed, distance, time, climbing, heart rate and power, the route drawn as you go, and 5 km
(or 5 mi) splits. It pauses by itself when you stop; **Pause** also turns the GPS off until you go on.

**After the ride**: its [page](#the-page-of-a-finished-workout), with the route and splits of an outdoor ride. A trainer
ride is shared as **TCX**, an outdoor ride as **GPX**.

**Riding a finished ride again:** **Save as workout**, at the end of the page of any trainer ride with power, turns it
into a workout. You see the power levels you rode (pauses left out), as shares of today's FTP. Name it and tap **Save**,
or **Change the steps first** to open it in the ride editor. It goes first in the workout list.

<img src="images/ride-save.png" width="250" alt="Saving a finished ride as a workout">

**Ride settings** (cog at the top of the Ride tab):

- **FTP**: your functional threshold power. Every workout's targets scale with it.
- **Power step**: how far **+** and **−** go, on the screen and from a controller (10 W at first).
- **Body weight**: for speed, distance and calories.
- **Show miles**: indoors and out.
- **Trainer ride on the cover screen**: **Power and next level** or **Training levels**
  ([cover screen](#13-widgets-and-the-galaxy-z-flip-cover-screen)).
- **Outdoor rides**: **Auto-pause when you stop**, **Voice cues every 5 km / 5 mi**, **Keep the screen on while riding**.
- **Controller buttons: Trainer rides** and **Controller buttons: Outdoor rides**.
- **Your rides** and **Search sources**.

**Making your own ride** (**Ride settings › Create a ride**, or **Edit ride** on a workout):

<img src="images/ride-editor.png" width="250" alt="Ride editor"> <img src="images/ride-editor-step.png" width="250" alt="Intervals step in the ride editor">

1. Give it a name. A new ride starts with a warm-up, intervals and a cool-down to change.
2. Add steps: **Steady** holds one power, **Intervals** repeats a hard and an easy part, **Ramp** climbs or drops one
   minute at a time.
3. Tap a step to set its times and its power as a share of your FTP. Hold and drag to move it. **Duplicate** and
   **Remove** are at the bottom of the step.
4. **Save ride** puts it in the workout list.

## 6. Run

<img src="images/run.png" width="250" alt="Run"> <img src="images/run-plans.png" width="250" alt="Run plans"> <img src="images/run-walk.png" width="250" alt="Start a walk">

Run is for runs outdoors with GPS, on the treadmill, and walks. The page, cards and settings work
[like those of every sport](#every-sport-works-the-same-way); this chapter is what only Run has.

**Starting a run**: the start card offers **Run** (outdoors with GPS), **Treadmill** (the phone's step counter or a
foot pod) or **Walk**, each with **Free training**, a **Distance** or a **Time** goal.

- **Walks** follow the GPS like an outdoor run and pause only when you really stand still. They count as walking on Home
  and in History, stay out of your records, target paces and weekly goal, and get a line of their own in **This week**.
- **Treadmill**: correct the distance at the end, and the app calibrates your stride for next time.

**Workouts and plans**:

- **Training plans**: *Start running: 5K* (10 weeks, beginner) and *Run a faster 10K* (8 weeks). Target paces come from
  your recent 5K. Open one and tap **Start this plan**; starting another ends the one you follow.
- **All workouts**: easy, recovery, long, progression, tempo, intervals and more.

**During a run**: distance, time, current and average pace, heart rate, splits per km or mile, and laps. Auto-pause stops
the clock when you stop; **Pause** also turns the GPS off. A voice coach reads out splits and workout steps.

**After the run**: its [page](#the-page-of-a-finished-workout), with the route, pace, splits, best efforts and personal
records. Distance and route come from the phone, or from your band if it recorded the run with GPS too; the page says
which ([details](#one-workout-several-devices)).

<img src="images/settings-run.png" width="250" alt="Run settings">

**Run settings** (cog at the top of the Run tab):

- **Weekly goal**: the distance **This week** measures you against.
- **Treadmill stride**: adjusts itself each time you correct a treadmill run's distance.
- **Show miles**.
- **Voice feedback**: splits, workout steps and goals spoken aloud.
- **Auto-pause**: for outdoor runs and walks.
- **Controller buttons**: for runs and walks, such as pause, lap or next step.
- **Your runs**, **Your training plans** and **Search sources**.

**Making your own run** (**Run settings › Create a run**, or **Edit run** on a run):

<img src="images/run-editor.png" width="250" alt="Run editor"> <img src="images/run-editor-step.png" width="250" alt="Intervals step in the run editor">

1. Give it a name. A new run starts with a warm-up, intervals and a cool-down to change.
2. Add steps: **Run**, **Walk**, **Warm up**, **Cool down**, or **Intervals**, a fast part repeated with an easy part
   between.
3. Tap a step to set it: it ends after a **Time** or a **Distance**, at an effort from Easy to Fast, which becomes your
   own pace once the app knows a recent run of 1 km or more. Hold and drag to move it.
4. **Save run** puts it at the top of the workout list.

Its time and distance are estimates from your recent 5K, or from a 5K in 30 minutes until there is one.

**Making your own training plan** (**Run settings › Create a training plan**):

<img src="images/plan-editor.png" width="250" alt="Training plan editor"> <img src="images/plan-editor-pick.png" width="250" alt="Picking a run for a week">

1. Give it a name and, if you like, a level.
2. **+ Add a run** in a week: one of yours, one that comes with the app, or **Write a new run** for this plan only.
3. Tap a run to change it. The plan has its own copy, so the original stays as it is.
4. **Duplicate** repeats a week, **Add a week** starts an empty one; a week without runs is a rest week. Hold and drag
   moves a run within its week.
5. **Save training plan** lists it on the Run tab. Changing a plan you follow keeps the runs you already did.

## 7. Food

<img src="images/food.png" width="250" alt="Food diary"> <img src="images/food-goals.png" width="250" alt="Goals and body"> <img src="images/food-goals-more.png" width="250" alt="Body profile"> <img src="images/settings-food.png" width="250" alt="Food settings">

### Diary

- Use the arrows next to **Today** to move between days.
- The green card shows calories left and macros for the day.
- Each meal (Breakfast, Lunch, Dinner, Snacks) has **+ Add**. Tap an
  entry to change its amount, or the trash can to delete it. **Undo** brings it back for a few seconds.
- **Log again** lists what you ate lately. Tap one and pick the meal to log it to; the meal of this time of day stands out.

**+ Add** gives you:

- **Search foods**: the built-in catalog (USDA-based, per 100 g) plus your own
  foods. Pick one, set the grams, **Add**.
- **Recent**: one tap to log something you've had before.
- **Search the web (free)**: looks the food up on Open Food Facts and USDA, or
  wherever [you choose](#search-sources). No account or AI needed.
- **Quick add**: just a name and calories (macros optional), for restaurant
  meals.
- **Create**: save a food of your own from its label (per 100 g, serving size).
- **AI quick import** (if an AI provider is connected): describe a meal or a
  label and the form fills in for you to check. Nothing saves until you tap Save.
  You can also [attach a photo or file](#attach-photos-and-files), such as a
  picture of the nutrition label or of your plate.

**Food settings** (cog at the top of the Food tab):

- **Goals & body**: opens the part below.
- **Search sources**: where the [free food search](#search-sources) looks.

### Goals & body

- **Weigh-in**: log your weight by hand, here or on the **Weigh in** tab. A paired scale does this for you.
- **Weight goal**: target weight and optional deadline. Progress starts from
  your latest weigh-in.
- **Daily calorie goal**: your own number, or **Use suggestion**, worked out from
  your profile, latest weight, workouts and the deadline (capped at a loss of
  1 kg a week).
- **Body profile**: sex, birth year, height and activity outside workouts. Every
  calorie estimate in the app depends on it, so fill it in first.

## 8. Weigh in

The **Weigh in** tab shows your latest weight and body composition. Type your weight and tap **Log**, or step on a smart
scale. **Your weigh-ins** below lists the latest ones; the trash can deletes one. Every sport takes your body weight
from the newest weigh-in.

### Smart scale

1. On the **Weigh in** tab (or **Settings › Pair a device › Smart scale**), tap **Search for scale**.
2. Step on the scale until it shows your weight. The app pairs with it.
3. From then on, step on it while KinAttic is open and the weigh-in saves itself, with body fat and full body
   composition once your [body profile](#goals--body) is set.

A scale from an [installed plugin](#installing-a-plugin) is on this tab too. With several scales, buttons at the top pick
one; a paired one comes first.

### Weighed with clothes on

<img src="images/weigh-in-clothes.png" width="250" alt="A weigh-in with the clothes taken off">

You can take the clothes off any weigh-in, also an old one or one you typed in:

1. On Home, tap **History** on the **Weight** card and tap the weigh-in. For the newest weigh-in of
   your scale, the same switch is on the **Weigh in** tab.
2. Switch on **Weighed with clothes on**.
3. Set the **Weight of the clothes** with the slider, from 0.1 to 4 kg. It starts at what you used last,
   and the first time at 1.2 kg for men and 0.8 kg for women.

The app then uses the lighter weight everywhere: in the chart, the projection, the body values worked out from
your weight, and the start of a weight goal you set from that weigh-in. The body fat percentage stays
as the scale measured it, and so do the calories of workouts already saved. What the scale showed is kept, so switching it
off brings it back.

## 9. AI assistant

<img src="images/plan.png" width="250" alt="Assistant">

The assistant reads your profile, weight trend, goals, last 4 weeks of workouts
and 2 weeks of food, and suggests today's workout or a plan for 3 days up to 4
weeks, built from what your plugins can do.

**Set up** (once):

1. Tap **Set up** (or the cog) to open **Assistant settings**.
2. Choose a provider: **Anthropic (Claude)**, **OpenAI**, **Google Gemini** or
   **OpenRouter**. Tap **Get a key ›**, create an API key on the provider's site
   and paste it.
3. Pick a model (or **Load my models**). The list shows what each one costs per million
   tokens in and out, as far as the app knows it, and free models come first. Then check the spending **limits**.
   Defaults: about $5 a month, 20 requests a day, 12k output tokens per request.
   The app checks the worst-case cost before every request.

<img src="images/settings-planner.png" width="250" alt="Assistant settings"> <img src="images/settings-planner-2.png" width="250" alt="Voice input">

**Use it**: type what you want (e.g. "Lose 3 kg by March with 3 rides and 2 gym
sessions a week, vegetarian meals"), pick a horizon (**Today**, **3 days**,
**1 week** …) and tap **Ask the assistant**. The answer is a plan for that time. Each plan card has actions: ride a planned workout now
or save it to the Ride list, start or save a gym routine, or log a planned meal. A plan can include sports from
[plugins you installed](#installing-a-plugin) too: **Start** opens the sport, **Log as done** enters it without tracking.
Today's workout also waits on [Home](#3-home-dashboard). Share and delete a plan with the icons at the top right of its card.
Plans that bring their own workouts and meals have **Add all to my lists**, which
puts them on the Ride, Run, Gym and Food tabs. Meals from plans and shared files
also appear on the Food tab under **Meals to log**, one tap per meal,
with the names of the foods in each. **Unknown food** is a food you have deleted since.

**Use another AI chat instead**: **Copy prompt** and **Share prompt** under **Ask the assistant** give you
the whole request as one text to paste into another chat, such as Gemini or ChatGPT. It works without a provider,
a key or the internet. The text holds what you typed, the instructions and the items switched on under
[What to send](#what-to-send), so whoever you give it to can read them. Attached files are only named in it, so attach
them in the other chat yourself. The app can't read the other chat's answer back in.

### Speak instead of typing

Tap the **microphone** in the request box and say what you want. Your words appear
after anything already typed, so you can correct them; nothing goes to the AI until
you send the request. Tap the microphone again when you are done, or just stop
talking. The same microphone is in every **AI quick import** box (Food, Gym and
Ride) and in the search for runs, where the free searches use your words too.

<img src="images/voice-input.png" width="250" alt="Dictating a request">

- The phone itself turns your voice into text: no AI key, no cost, and no recording
  leaves the phone. This needs Android 12 or later and a phone that offers offline
  speech recognition to apps. If yours doesn't, the app says so, and the microphone
  on your keyboard still works in these boxes.
- Speak the language the app is set to. If Android doesn't have that language for
  speech yet, the app offers to **Download** it once.
- The first time, Android asks whether KinAttic may use the microphone. It only
  listens while the microphone is lit, for up to 2 minutes, and stops when you leave
  the screen.

**With your AI provider instead**: **Assistant settings › Voice input › Use your AI
provider for voice input** sends the recording to the provider you selected, which
writes it out. Try it if the phone misunderstands you often, or can't do your language. It is
off until you switch it on, and works with **OpenAI**, **Google Gemini** and **OpenRouter**.
Anthropic (Claude) doesn't take recordings, so with it your voice stays on the phone. A
recording usually costs under a cent and counts as one request in your limits. The app
deletes the recording as soon as it is sent. On Gemini's free tier, Google may use
what you send to improve its products.

### Attach photos and files

Tap **Attach photo or file** under the request box. The app asks what you want to
attach:

- **Take a photo**: opens the camera app.
- **Choose photos**: pictures and screenshots on the phone.
- **Choose a file**: PDF, text, CSV, GPX, JSON and similar. For Word or Excel,
  save the file as PDF or CSV first.

<img src="images/attach-menu.png" width="250" alt="What do you want to attach?">

For example, attach your coach's training plan as a PDF, a photo of the equipment
at your hotel gym or a screenshot of a race result, and say what to do with it.
The request text can stay empty. The same button is on every **AI quick import**
box (Food, Gym and Ride): photograph a nutrition label, a plate, a gym machine or
a workout written on a whiteboard, then tap **✦ Ask AI** (**Search and fill** on a
new routine).

- Up to 5 files per request. PDFs can have up to 50 pages and 10 MB.
- Tap the **×** next to a file to take it out before sending.
- Files add to the cost of a request, PDFs most of all. The cost shown under the
  button on the Assistant tab includes them, and your spending limits apply.
- Photos are scaled down and sent without the location the camera saved in them.
  PDFs and text files are sent as they are.
- The app doesn't keep the files. After a plan arrives they leave the request box;
  if the request fails they stay, so you can try again.
- The model has to be able to read pictures or PDFs. If yours can't, the
  provider's error is shown and you can pick another model.

### What to send

Under the request box, the **What to send** card lists everything the plugins
that are on can tell the AI (your profile and weight, body composition, runs,
gym workouts and best sets, rides, sleep and vitals, activities logged by hand,
plugins you installed …), with the size of each. Tap it to open the list:

- Switch an item off to leave it out. Plugins you installed start switched off.
- Hold an item and drag it to change the order; the AI reads them top to bottom,
  so put what matters most first.
- Tap an item to see exactly the text that would be sent. Items with nothing
  recorded yet are greyed out.

Your choice and order are kept for the next request. Fewer items make requests
cheaper and help when a provider limits request size.

**Recent prompts**: the last 20 requests you sent, including ones that failed or
were cancelled, with why they failed. The card is collapsed; tap it to open the
list, tap a prompt to put it back in the request box, or **Open** the plan it made.
Attached files are listed by name only; attach them again to resend them.

API keys are stored encrypted on the phone and are not included in backups.
The same provider powers the AI quick import boxes on Food, Gym and Ride.

## 10. History

<img src="images/history.png" width="250" alt="History"> <img src="images/history-more.png" width="250" alt="Week by week">

- **All time**: workouts, active hours, calories burnt, active days, meals
  logged, distance and kilograms lifted since you started.
- **Trends**: by week or month, for burnt calories, active time, workouts,
  eaten calories and more, with this period, the average and your best.
- **Week by week**: a one-line summary of each week.
- **Body**: weight from start to now, with body fat change.
- **Timeline**: everything you logged, newest first. The chips above it show workouts, meals, weigh-ins or sleep, one
  or several at once. Tap a workout to open [its page](#the-page-of-a-finished-workout).

## 11. Devices and data

<img src="images/sources.png" width="250" alt="Pair a device"> <img src="images/devices.png" width="250" alt="Devices">

Everything that measures you is a device: a trainer, a strap, a scale, your phone, a watch or band. In the **Settings**,
**Devices** lists what you paired (tap one to see, sync or forget it) and **Pair a device** what is not paired yet.
**Install a plugin** there adds a device that is not in the list.

- **Paired once, connected by itself**: devices connect whenever the app is open, and again when they drop out. Just
  wake them up; you never need to pair again.
- **Every device works for every activity**: a strap you paired gives heart rate to rides, runs, gym sessions and the
  sports you installed alike.
- **Turn a device off** at the end of its page or under **Settings › Plugins**. It collects nothing more; what it
  recorded stays. A device that is off waits under **Pair a device**, where a tap turns it on again.
- Android asks for **Nearby devices** the first time you pair something.

The [Weigh in](#8-weigh-in) chapter has the smart scale. Not sure your gear will work? See
[compatible devices](#18-compatible-devices).

### Trainer and sensors

Open the **Devices** card on Gym, Ride or Run, or tap a paired trainer or sensor under **Settings › Devices**. It shows
live power, cadence and heart rate.

- **Smart trainer** at the top: **Pair** finds it, **Change trainer** picks another and **Forget** removes it. If a
  trainer makes trouble, **Copy connection log** gives you something to send to whoever helps you.
- **Sensors**: tap **+ Pair device**, wake the sensor (put the strap on, spin the crank) and pick it. Pair as many as
  you like: heart rate straps, power meters, speed and cadence sensors. A power meter or cadence sensor wins over the
  trainer's own readings.

### Phone steps and walks

<img src="images/phone-steps.png" width="250" alt="Phone steps and walks">

Out without your watch? The phone counts your steps and finds your walks, also with the app closed. It needs no account and
shows no notification.

1. Open it under **Settings › Pair a device**, tap **Allow** and let KinAttic read your **steps** in Health Connect. If
   your band already comes in through Health Connect, it is usually allowed already. From then on it is under
   **Settings › Devices**.
2. Take the phone along. It writes your steps down in Health Connect all the time, and they come in when you open KinAttic.
3. A walk of **ten minutes or more** goes into your workouts by itself, with its time, steps, distance and calories. A walk
   with quicker steps counts as a run. Distance and calories are estimates from your steps, height and weight.

**Nothing counts twice.** When your watch, or a workout you started in KinAttic, covers the same time, that one counts and the
phone's walk does not, also when the watch syncs later. The steps of a day are those of your watch plus those the phone counted
while you were without it.

The page shows the last 7 days and the walks the phone found. No GPS is used: for a walk with a route, start
**Walk** on the **Run** tab.

**Before Android 14**, or without its latest updates, the phone can't write its steps down by itself. Android then asks for
your physical activity instead, and KinAttic looks at the step counter about every 15 minutes. Walks are less exact that
way; the page says so.

**Don't want it?** Turn it off with the switch on its page. What it counted before stays.

### Watches and bands with a plugin

Some watches and bands connect straight to KinAttic, without their maker's app, through a plugin you install from a file.
They give **live heart rate in every workout**, plus steps, heart rate, sleep and workouts with their routes.

| Plugin file | For |
| --- | --- |
| [garmin-watch.fittrack](../plugins/examples/garmin-watch.fittrack) | Garmin watches and Edge bike computers |
| [amazfit-watch.fittrack](../plugins/examples/amazfit-watch.fittrack) | Amazfit watches with Zepp OS, such as the Active Max |
| [huawei-band.fittrack](../plugins/examples/huawei-band.fittrack) | The Huawei Band 4 Pro and bands with the same pairing |

1. Open the file on your phone and tap **Install**.
2. Under **Settings › Pair a device**, tap **Search** with the watch or band next to the phone. It talks to one app at a
   time, so disconnect it from its maker's app or Gadgetbridge first.
3. The rest, such as settings on the watch or an Amazfit auth key, is in the plugin's own guide: the **?** at the top of
   its page, or [Guides of your plugins](#20-guides-of-your-plugins).

Once paired, it has a card on Home and syncs when the app opens, after each workout and with **Sync now**. A Huawei band
paired before December 25, 2026 was built into the app then: **Pair a device** asks for its file, and it goes on with the
same pairing and data.

### Band or watch (Health Connect)

Any band or watch whose app writes to Android's **Health Connect** works, such as Samsung Health, Fitbit or Gadgetbridge.
One that has [a plugin](#watches-and-bands-with-a-plugin) is better connected directly.

1. **Settings › Pair a device › Band and watch › Connect**, and allow access.
2. KinAttic syncs when you open it (at most every 15 minutes) and with **Sync now**. The first sync reads the last 30
   days.
3. **Disconnect** on its page stops reading Health Connect; what came in stays.

**With Gadgetbridge** (free, F-Droid), for bands without a plugin: pair the band in Gadgetbridge, then under
**Settings › External Integrations › Health Connect** turn on the export, allow the data types, select the band and turn
on **Sync after device sync**. Under **Settings › Developer options › Intent API** turn on **Allow activity sync
trigger** and **Broadcast on activity sync finish**, so KinAttic can ask for new data.

**Heart rate during a workout** can't come live this way. KinAttic asks for a sync every 30 seconds and shows the newest
value for up to 3 minutes (a dash means nothing new). After a workout without a strap it adds the band's heart rate
within about 5 minutes; if it isn't there yet, tap **Get band heart rate** on the workout's page.

### One workout, several devices

A strap, a band and the phone often record the same workout. KinAttic makes **one result**
out of them, for runs, walks, rides, gym sessions, installed sports and activities you
logged by hand. Nothing is added up twice, and you don't have to do anything. A walk your phone noticed by itself only
counts where nothing else recorded (see [Phone steps and walks](#phone-steps-and-walks)).

| Value | Where it comes from |
| --- | --- |
| Heart rate | The strap. Where it has gaps, or without one, the band |
| Distance, pace and route (runs, walks and outdoor rides) | The band's GPS if you started an outdoor workout on the band too, otherwise the phone's. The phone's also stays when the band's is clearly worse: parts missing, jumps, or a distance more than 15 % off a phone route without gaps. A wheel sensor goes before both |
| Calories | Worked out once from the result: from power on rides that have it, otherwise from heart rate, otherwise from pace, speed or intensity. Calories you typed stay |

- **It updates by itself.** Each time the band syncs, KinAttic goes over the workouts of the
  last 3 days again, so distance, heart rate and calories can still change a little after
  a workout. Older workouts are combined once.
- **Values a minute apart are enough** for calories from heart rate. Longer gaps than 90
  seconds don't count, so a band that measures every 10 minutes adds little.
- **An installed sport** you tracked with the phone keeps the phone's distance. It takes the
  band's heart rate if that covers at least 80 % of the time.
- **See what was used** under **How this was measured** on the
  [page](#the-page-of-a-finished-workout).

#### Workouts the band recorded too

If the band also logged a workout you recorded in KinAttic, the dashboard
counts it once. A band workout belongs to a KinAttic workout when they ran
together for at least half of the shorter one. It then adds no calories of its
own, its heart rate shows in that workout's charts (also the average, when no
strap was paired), and the workout's page lists it under **Recorded by the band at
the same time**, once, even when it came in both from the band and through Health
Connect. On the page of your band (your watch's plugin or **Band and watch**) its row
says which workout it is part of.

**An activity you logged by hand** with a band workout attached (by time or with **Choose workout**, below) gets more
from it: if the band recorded for longer, the activity stretches to the band's whole time, so nothing the band measured
is left out. Sports that move, such as soccer, running or walking, also get their statistics from the band workout:
distance, speed, sprints and more. A band route that came in incomplete, at the wrong place or time, is left out
instead of showing an empty map; the band's steps and speeds still count.

If the band's workout went on for at least 10 minutes outside your KinAttic workouts, such as an
hour's walk with a 10 minute run in it, the rest counts as a workout of its own: that
time, and the band's calories less those your KinAttic workouts already count. It gets at
least half of what its share of the time would give.

To choose by hand, for example when the times didn't match because you started the band well before the ride,
open the band workout on that page and tap **Choose workout** on the
**Workout in KinAttic** card. Pick a KinAttic workout from the 12 hours around
it, **Keep it on its own** to count it separately and leave its route out, or **Match by time
(automatic)**. Your choice stays after later syncs.

### Collected data

<img src="images/data-all.png" width="250" alt="All data"> <img src="images/data-all-chart.png" width="250" alt="Heart rate of several sources in one chart"> <img src="images/data-day.png" width="250" alt="One day of heart rate"> <img src="images/data-reading.png" width="250" alt="One recording with its workout">

See everything a source measured, whether or not it has a card on Home:

- **All sources together:** open the **cog** on Home, then **All data**.
- **One source:** tap its name there under **By source**. A source you turned off or a plugin
  you deleted is in the list too: what they collected stays.

Both pages work the same way:

1. The card at the top says when the source last synced or measured something, how
   many readings there are and since when. **Latest values** lists the newest value
   of each type; tap one to see its chart.
2. **By type of data** shows heart rate, steps, sleep, weight, power and whatever else
   there is. Tap one type or several, and each gets its own chart. The chart covers a week, a month, a year or everything.
   Slide a finger over it to read a day. With several sources, each has its own color;
   tap a name to hide or show it, for example to compare your band with a chest strap.
3. **Day by day** goes back to the first reading. Tap a day for its chart by the clock
   and every reading in it. A day of a watch or band with a plugin of its own is shown by the minute for about the
   last four months, older days by their average, lowest and highest.
4. Tap a reading to see when it was measured, by what, and each single value. If it
   belongs to a workout, tap the workout to open [its page](#the-page-of-a-finished-workout).

Sources are never added together here: if your band and your trainer both saw a ride,
both numbers are listed. The totals on Home and in History count it once. What a strap
or band measured during a workout appears under the strap or band, and also on the page
of the sport. Meals, goals and settings of the body profile are changed where you
entered them; these pages only show data.

Plugins you installed get the same page by themselves. For a source that is off, the page has a **Turn on again**
button.

### Street maps

Outdoor rides, runs and band workouts with GPS show their route, also while you are
recording. By default it is drawn on a plain background, on the phone alone.

Turn on **Street maps** (**Settings › Look and language**) to see it on a real map. Tap the map to
open it large, then move and zoom it. The same map is on the
[page](#the-page-of-a-finished-workout) of the workout. Without a connection you see the
parts of the map you looked at before, or the drawn route.

**Satellite or streets:** the button at the top left of every map says **Satellite**. Tap it to see satellite pictures
instead of streets, and **Streets** to go back. Your choice holds for every map with a route.

The street maps come from [OpenFreeMap](https://openfreemap.org) and the satellite pictures from
[Sentinel-2 cloudless by EOX](https://s2maps.eu) (2016), both free and without an
account. The switch starts off because the map service sees which area you look at;
see [Privacy](#2-privacy).

## 12. Backup, restore and reset

<img src="images/sources-backup.png" width="250" alt="Backup">

All data stays on your phone. Open the **cog** on Home, then **Backup**:

- **Export backup** saves one `.zip` file with every record, ride, run, gym
  session, plan and setting (rides and runs also as TCX and GPX). Everything
  you installed goes in too: content packs, sport and device plugins, language
  packs, and the rides, runs and training plans you made, each with its version. Save it to Drive or a
  computer.
- **Restore** first reads the whole file and checks every item in it, with a bar
  that shows how far it is. Then it lists what the file holds: what comes back,
  where the app already has a newer version, and what this version of the app
  can't use (for example a plugin or data made by a newer app). **Replace and
  restart** then replaces everything on the phone, which is quick as all is
  checked by then.
- **What can't be used is named.** Files this version can't read are kept for when
  you update the app. Settings made by a newer version of KinAttic are left out,
  and the phone keeps its own; update the app and restore again to bring them
  back. **View report** shows the list of the last restore.
- **Older backups** restore too. Very old ones don't hold the language, theme, Home cards
  and their order, so the phone's own stay as they are.

AI provider keys are not in backups; paste them again after a restore.

**Reset the app › Erase everything** deletes every record, workout, plan and setting, paired devices, AI keys and
everything you installed or made, as if the app were newly installed. The app shows when you last made a backup and asks
you to tick **Yes, delete all my data**. This can't be undone; only a backup file brings your data back. Backup files
you saved and data in other apps, such as Health Connect, stay. A workout in progress is lost. The app closes when it is
done: open it again to start over.

## 13. Widgets and the Galaxy Z Flip cover screen

- **Home screen widget**: long-press the home screen › **Widgets** ›
  **KinAttic**. It shows today's calories against your goal, burn, weight trend
  and the week's workouts, with Food, Gym and Ride shortcuts.
- **Cover screen widget (Galaxy Z Flip)**: **Settings › Cover screen › Widgets ›
  KinAttic**.
- **The app on the cover screen**: install Samsung **Good Lock**, then
  **MultiStar › Launcher widget**, and add KinAttic. On the cover screen the app
  uses a compact layout with an icon-only tab bar, and folding or unfolding keeps
  your workout going. If a workout is in progress, opening the app (on
  either screen) goes straight to it.
- **Workouts and settings on the cover screen**: tapping a workout, in any sport, opens it as a page with its summary
  and **Start** at the bottom. Settings open as a page too.
- **Trainer rides on the cover screen**: choose what you see under **Ride settings › Trainer ride on the cover
  screen**. Both have live power, cadence and heart rate, and **Pause / Resume** and **Finish**.
  - **Power and next level**: the current target, large, with **Raise target / Lower target**, the next interval and a
    countdown. On the last level the countdown runs to the end of the workout (**ends in**). The distance, the level and
    the time to the next level are large too. A ride without a workout always looks like this.
  - **Training levels**: the whole workout as a chart with an arrow at where you are, and the target small in the top
    right corner.
- **Gym workouts on the cover screen**: one set at a time. Use the steppers to
  set the weight and reps (or time), then log the set; **Logged ✓ · Undo** lets
  you take it back, and the rest timer runs between sets with **Skip**.
  - **‹ ›** move between sets and exercises. Pressing **›** past an exercise's
    last set shows a **Sets** stop where **−** and **+** remove or add sets
    (only a set you haven't logged can be removed).
  - **Summary** lists the whole session, set by set; tap a set to jump to it.
  - **Finish** asks before saving and says if any planned sets were left open.

## 14. How the numbers are worked out

- **Resting burn**: Mifflin-St Jeor from your profile and latest weight, times
  your activity level for daily life outside workouts.
- **Workout calories**: from power when a power reading exists (rides), from
  heart rate when a strap or band covered enough of the workout (Keytel formula), otherwise
  from exercise intensity (MET for gym, the ACSM running equation for runs).
  Only calories above resting count, so nothing is counted twice.
- **Gym calories without heart rate**: they depend on your sets, body weight and
  time. When you do the same sets with shorter rests, each minute counts for more,
  so a faster session keeps most of its calories. The weight and reps you lift
  don't change the estimate.
- **Sports from plugins**: the plugin's own formula, usually intensity (MET)
  times weight and time. Some also use your heart rate or other sensors, second by
  second while you track them. Only calories above resting count.
- **Two sensors for the same thing**: the mean when they are within 10 %. If not,
  the one closer to the value just before. With three or more, the middle one.
- **Strap, band and phone**: never averaged with each other. For heart rate the strap goes
  before the band; for GPS the band goes before the phone, unless its route is worse. See
  [One workout, several devices](#one-workout-several-devices).
- **Readings from device plugins**: a plugin can add to or take from the day's
  burn, for example 10 % of resting burn per degree of fever. The app limits this
  to half your resting burn, and it needs a body profile and a weigh-in. The
  readings are saved either way.
- **Weight projection**:
  - It starts from the middle of your weigh-ins of the last 10 days, newer ones counting
    more, so one weigh-in after a big meal, or with clothes on that you
    didn't [take off](#weighed-with-clothes-on), changes little.
  - The pace comes from your weigh-ins of the last 4 weeks and from calories eaten and burnt in the
    last 2 weeks (7,700 kcal per kg) together. The surer one counts more. Days that look half
    logged are left out.
  - The pace slows down with time, because a lighter body burns less.
  - The range covers about 8 in 10 cases. It gets narrower the more you weigh in and log.
- **Body composition**: the scale measures weight and impedance; the rest comes
  from those and your profile.

Every formula, the MET of every exercise, worked examples and the studies behind
them: [How calories are calculated](calories.md).

These are estimates, not medical advice.

## 15. Troubleshooting

| Problem | Try |
| --- | --- |
| Trainer or sensor not found | Allow **Nearby devices** in Android settings › Apps › KinAttic › Permissions. Wake the device. Close Zwift or other apps that may hold the connection. |
| **Trainer offline**, although it is paired | Pedal a few turns to wake it up, and close other apps that may hold it, such as Zwift. It connects by itself while KinAttic is open; you don't have to pair it again. Before version 0.1.316 it often didn't: update the app. If it stays offline, tap **Copy connection log** under **Devices › Smart trainer** and send it to whoever helps you. |
| Trainer doesn't change resistance, or **+ / −** do nothing | Look for a message under the target on the ride screen. Close other apps connected to the trainer. Up to version 0.1.254 the target only worked on the first ride after connecting: update the app. Check the trainer supports FTMS control (most trainers since 2019). Update its firmware in the maker's app. If it still doesn't follow, tap **Copy connection log** under **Devices › Smart trainer** right after a ride and send it to whoever helps you. |
| No calories or projection on Home | Fill in **Food › Goals & body › Body profile** and log a weigh-in. |
| Scale weigh-in not saved | Keep KinAttic open on screen while weighing; the scale is only listened for while the app is visible. |
| No heart rate from the band in a run, walk or ride | Check the two Gadgetbridge pages in [Band or watch](#band-or-watch-health-connect), above all **Sync after device sync**. Then open the workout and tap **Get band heart rate**. |
| A watch or band isn't found or doesn't connect | It talks to one app at a time: make sure Garmin Connect, Gadgetbridge or Huawei Health no longer connects to it, keep it next to the phone and tap **Try again**. The plugin's own guide says more: tap the **?** at the top of its page. |
| Your Huawei band is under **Pair a device** and asks you to install its file | It is now a plugin of its own. Install [huawei-band.fittrack](../plugins/examples/huawei-band.fittrack). The pairing and everything recorded are still there (see [Garmin watches and Huawei bands](#watches-and-bands-with-a-plugin)). |
| Distance, heart rate or calories of a workout changed later | Your band synced and KinAttic [combined it](#one-workout-several-devices) with the workout. **How this was measured** on [its page](#the-page-of-a-finished-workout) says what was used. |
| The phone counts no steps | Open **Settings › Devices › Phone steps and walks**, or find it under **Pair a device** and tap **Allow**. If nobody asks any more: allow **Steps** for KinAttic in the Health Connect settings, or, before Android 14, **Physical activity** in Android settings › Apps › KinAttic › Permissions. New steps come in when you open the app. |
| A free search finds little or says a source is missing | Check the internet connection, then open [Search sources](#search-sources) in the settings of that activity: turn on more of them, or tap one and **Try it**. |
| Band data missing | Check Gadgetbridge exports to Health Connect, then **Band and watch › Sync now**. Some data types depend on what Gadgetbridge supports for your band. |
| The badge on the start card says **GPS off**, or no route is recorded | Choose **Outdoor**, **Run** or **Walk**, tap **Start** and allow the **precise** location. If Android no longer asks: Android settings › Apps › KinAttic › Permissions › Location, allow it and turn on **Use precise location**. Also check that location is turned on for the phone. Versions before 0.1.222 couldn't get the precise location on Android 12 and newer: update the app. |
| Run distance looks off | Outdoors, wait until the badge on the start card says **GPS ready**. On a treadmill, correct the distance at the end to calibrate. |
| The assistant fails to answer | Open **Assistant settings**: check the key, the model, and that you're under the monthly and daily limits. |
| The microphone in an AI box doesn't work | Allow **Microphone** in Android settings › Apps › KinAttic › Permissions. If the phone has no offline speech recognition or not your language, use the microphone on your keyboard or [your AI provider](#speak-instead-of-typing). |
| A plugin was not installed | The message lists the checks it failed. Send that to whoever made the plugin; [the plugin guide](plugin-api.md#conformance-checks) explains each check. |
| A plugin's device isn't found | Allow **Nearby devices**, wake the device and keep KinAttic open. You can always use **Add a reading** instead. |
| Moving to a new phone | **Export backup** on the old phone, install KinAttic on the new one, **Restore**. |
| A restore left something out | **View report** under **Settings › Backup** names each item and why. Update the app, then restore the same file again. |
| A plugin or language is switched off after an app update | It didn't pass the checks of the new version. The reason is on its card under **Settings › Plugins**. Install a newer file of it; what it recorded stays (see [after an app update](#after-an-app-update)). |

## 16. How plugins work

KinAttic is a small core with **plugins** around it. The core keeps your
records, works out the calorie balance, draws Home and History, and talks to the
AI assistant. Everything else comes from a plugin, and every plugin speaks the
same language to the core, so Home, History, goals and plans treat a tennis
match the same way as a ride.

**Built-in plugins** come with the app: trainer rides, outdoor rides,
running, gym, food and weight, the AI assistant, activities logged by hand,
steps and walks counted by the phone, Bluetooth sensors, the smart scale, and bands and watches through Health
Connect. You can turn any of them off.

**Installed plugins** are `.fittrack` files you add yourself. They are of these kinds:

- **Sport plugins** add an activity, with its own questions (singles or
  doubles?), its calorie formula and its own results.
- **Device plugins** add a measuring device, such as a Bluetooth thermometer or
  a scale, with its own pairing when it needs one. Its readings can be used by
  other plugins.
- **Watches and bands** are device plugins too. They bring live heart rate into every workout and copy what the watch
  recorded by itself: days, sleep and workouts with their routes.
- **Controllers** are device plugins with buttons, on the handlebar for example. A controller only says which button
  you pressed; each sport decides what that button does (see [Controller buttons](#controller-buttons)).

**What a plugin can do**

| It can | For example |
| --- | --- |
| Say which data it accepts | Heart rate, power, cadence, speed, GPS, or a reading from another plugin. While you track it, the app asks only the devices that measure this and feeds it their data every second (two sensors for the same thing are combined into one value) |
| Give calculations back | Calories, and results of its own such as tennis "Hard minutes" |
| Show up in the app | A big start card on Home, a Home card, a page and a tab of its own, settings, entries in **Log activity** |
| Act on controller buttons | Each sport lists its own actions, such as more power, a lap or ticking off a set, and you link the buttons to them |
| Bring its own guide | Under [Guides of your plugins](#20-guides-of-your-plugins) while it is on |
| Bring its own colors | One for the light and one for the dark theme, for its icon, numbers and bars |
| Work with the AI assistant | It tells the assistant what it recorded (you choose what is sent under [What to send](#9-ai-assistant)), and the assistant can put the sport in a plan |
| Count toward goals | Its sessions count in your totals, the week and History |

**Content packs** hold things to use rather than features: ride and run
workouts, running plans, exercises, foods, activities and AI plans. **Language
packs** translate the app. Packs, plugins and single shared items all use the
same `.fittrack` file, so the same tap installs any of them.

**Safety**: before anything is installed the app checks the file and shows you
what it adds. That includes whether its colors can be seen in both themes; plugins you
installed before this check keep working. A plugin is descriptions and formulas: the app draws its cards
and forms and does the Bluetooth for it. The few device plugins that bring code
run it locked up, able to talk to their one device only. No plugin can reach
your other data, the internet or the rest of the phone, and turning one off or
deleting it never deletes what it recorded.

**An example: tennis.** Open [tennis.fittrack](../plugins/examples/tennis.fittrack)
on your phone and choose **Install**. Tennis gets a start card on Home and
appears in **Log activity**. Tap **Start**, choose singles or doubles, and play:
your heart rate strap or watch is used by itself, and tennis works out the
calories and your hard minutes from it. The match lands in Home, your week and
History like any other workout, and the AI assistant can include tennis in your plans. Turn on
its Home card for a weekly summary.

To build your own: [plugin guide](plugin-api.md) for plugins,
[content packs](content-packs.md) for packs.

### Controller buttons

A controller only reports which of its buttons you pressed. What a button does is up to each sport: open the sport's
settings (the cog on its tab) and tap **Controller buttons**, above the switch at the end. Tap an action, then press the
button you want on the controller (**Press it now**), or choose the **Controller**, the **Button** and **How** in the
lists and tap **Add**. An action can have several buttons, on several controllers; **Remove** takes one off. One button
can do three things: one on a **Press**, one on a **Long press** and one on a **Double press**. A button you add to a new
action leaves the one it had in the same sport. How far Power up and down, Weight up and down and Rest longer go is a setting of the sport
itself: **Power step** in the Ride settings, **Weight step** and **Rest step** in the Gym settings. The buttons on the
workout screens use the same steps.

You can have as many controllers as you like, for different sports or the same one. Two of the same kind, such as two
Zwift Clicks, pair on the plugin's page with **Pair another**; **Rename** gives each a name, such as "Click left". A button
you press then links on that controller only, and the lists offer each one, or all of them together.

| Sport | Actions |
| --- | --- |
| Trainer rides | Power up, Power down (10 W at first, or 10 W of FTP in a workout), Pause and go on |
| Outdoor rides | Pause and go on |
| Runs and walks | Pause and go on, Lap, Skip the step of the plan |
| Gym | Tick off the next set, Undo the last tick, One rep more, One rep less, Weight up, Weight down (2.5 kg at first), Skip the rest, Rest longer (15 s at first) |
| A sport from a plugin that can pause | Pause and go on |

When a button only has a press linked, the action happens as soon as it goes down. With a long or double press linked
as well, the app waits until it knows which one it was, less than a second. The gym's actions work on the next set still
to do.

## 17. Plugins, content packs and sharing

<img src="images/plugins.png" width="250" alt="Plugins"> <img src="images/plugins-packs.png" width="250" alt="Content packs"> <img src="images/open-shared-file.png" width="250" alt="Opening a shared workout">

Open the **cog** on Home, then **Plugins**. Installed plugins and content packs are listed one line each, with their
switch. **Tap one** to see its details: what it holds, who made it, and its share and delete buttons. Tap it again to
fold it up.

<img src="images/plugins-pack-open.png" width="250" alt="A content pack opened for its details">

**Plugins.** Turn off what you don't use: its tab and Home cards disappear, and
it stops looking for devices or syncing. The same switch is at the end of each plugin's own settings. Everything it recorded stays in your
history and backups, and comes back when you turn it on again. A plugin can't be
turned off while it is recording.

**Content packs.** All the workouts, runs, exercises, foods and activities the app
comes with are separate files, installed for you on first start. You can change
every one of them:

- **Turn off** a pack to take its items out of the lists, or **delete** it with
  the trash can.
- **Change** it: share the pack to a file, edit the file and add it again. App
  updates never replace your version.
- **Add your own** with **Add from a .fittrack file**, for example a list of
  exercises. [My exercises](examples/My%20exercises.fittrack) is an example to
  start from.
- **Fine-tune how the app works** the same way. *Training rules* holds the heart rate
  zones, the auto-pause and split length of runs and rides, and the distances your
  records are kept for. *AI assistant* holds the AI models with their prices and the
  example requests. *Workout sources* holds the collections the free search looks in.
- **Put back** the original of a pack you deleted or changed, under **Original
  content** at the end of the page.

Your own items, your history, and routines or plans that use a pack are not
affected. Backups include your changes. Each ride you made in the
[ride editor](#5-ride-indoor-and-outdoor), and each run and training plan you
made in the [run settings](#6-run), is listed here as a pack of its own,
so you can share, turn off or delete it like any other. The file format is
described in [Content packs and `.fittrack` files](content-packs.md).

### After an app update

<img src="images/app-updated.png" width="250" alt="What was installed with the new version">

The first time you open a new version, the app shows **What's new**: what was added or improved and what was fixed
since the version you had, also when you skipped versions in between. Every release on GitHub lists the same.

Meanwhile it tries out every plugin, language pack and file you installed, and then shows what is installed:

- **Installed**: works with the new version. The plugins and content that come with the app are listed
  too, with what is new or updated.
- **Partly installed**: works, but some of its items can't be used by this version.
- **Not installed**: doesn't work with this version, with the reason. The app switches it off. It
  stays on the phone, and so does everything it recorded. It comes back by itself once a later version of
  the app, or a newer file you install, works.

Content you changed or deleted is left as you have it. You can hide the check while it runs, and
the result comes when it is done. If you close the app before closing the list, it shows again next time.

### Installing a plugin

<img src="images/plugin-install.png" width="250" alt="Installing a plugin"> <img src="images/plugin-home.png" width="250" alt="Plugin cards on Home"> <img src="images/plugin-tennis.png" width="250" alt="A plugin's own page">

A plugin adds a sport (such as tennis), a measuring device (such as a
Bluetooth thermometer), a watch or band, or a controller (such as the Zwift Click v2). It is one `.fittrack` file: tap it on the phone, also in My Files, or use
**Install a plugin** on this screen. The app checks the file first, and
a bar shows how far it is. If the file passes, you see what it adds and, under **What it gets**, what it may use:
which of your data it reads (your weight for its calories, for example), the one Bluetooth device it connects to and
what it saves. No plugin gets the internet, your files or what other plugins recorded. Choose
**Install**, then **Open** to go to its page. If not, nothing is installed and the
app lists what is wrong.

An installed plugin can have a Home card, a tab, a page of its own, and
settings. The Home card starts switched off; turn it on under
[Home cards](#home-cards) or with the cog on its page, where you can also hide
its tab. Turn it off or delete
it under **Plugins you installed**; what it recorded stays in your history.

Plugins to try: [tennis](../plugins/examples/tennis.fittrack),
[soccer](../plugins/examples/soccer.fittrack),
[Garmin watch](../plugins/examples/garmin-watch.fittrack),
[Huawei band](../plugins/examples/huawei-band.fittrack),
[Zwift Click v2](../plugins/examples/zwift-click.fittrack),
[Bluetooth thermometer](../plugins/examples/thermometer.fittrack) and
[Renpho scale](../plugins/examples/renpho-scale.fittrack) (turn the built-in
**Smart scale** off first, as a scale talks to one at a time; the **Weigh in** tab stays). To make one, see
the [plugin guide](plugin-api.md).

Some devices pair in their own way. The app may then ask you for something, such
as the code on the device's screen. If pairing fails, the plugin's page says why
and has a **Try again** button.

### Tracking a sport from a plugin

<img src="images/plugin-live.png" width="250" alt="Tennis in progress">

Open the sport and tap **Start**, answer its questions, and play. The page shows
the time, calories, and the data the sport accepts: heart rate, power, cadence,
or distance and speed. **Pause** stops the clock. **Finish** saves the session,
**Discard** drops it. It goes on with the screen off and shows as a notification.
Outdoors with the phone's GPS, the finished workout keeps its route, on its page and in backups. Its page, cards and
settings work [like those of every sport](#every-sport-works-the-same-way).

## 18. Compatible devices

This list is a **best effort**. KinAttic talks to devices through open
standards (Bluetooth profiles published by the Bluetooth SIG, and Android's
Health Connect), so anything that follows the standard should work, whatever
the brand. The models named below are examples that, to our knowledge, follow
those standards. Those marked ✅ were tried with KinAttic on real hardware: a Van Rysel trainer, a Garmin HRM 200
chest strap, a Huawei Band 4 Pro and the right controller of a Zwift Click v2. Everything else is checked by automated
tests against the published specifications (and, for the scale, against recorded data from real scales). If you try a
device, tell us how it went so this list can say "tested".

**Status used below:** ✅ tested on a real device · 🟡 expected to work (follows
the standard, not tested) · ❌ not supported.

### Smart trainers (Ride › Trainer)

Needs **Bluetooth FTMS** (Fitness Machine Service, indoor bike) for live data and
ERG mode. Most trainers sold since about 2020 have it, sometimes after a firmware
update in the maker's app.

| Device | Status | Notes |
| --- | --- | --- |
| Van Rysel D100 (shows up as `VANRYSEL-HT`) | ✅ | Tried with KinAttic. It connects to one app at a time and doesn't report cadence; add a cadence sensor for it |
| Wahoo KICKR, KICKR CORE, KICKR SNAP (recent firmware) | 🟡 | FTMS was added by firmware; update in the Wahoo app first |
| Elite Suito, Direto, Justo, Zumo | 🟡 | |
| Tacx NEO 2T / NEO 3M, Flux S, Flux 2 | 🟡 | Update firmware in Tacx Utility so FTMS is on |
| Saris H3, JetBlack Victory, Zwift Hub, Van Rysel D500, Magene, Thinkrider | 🟡 | |
| Wattbike Atom (newer firmware) | 🟡 | |
| Trainers that only speak ANT+ FE-C or a maker's private Bluetooth protocol | ❌ | Older models; no FTMS means no connection |

### Heart rate, power, speed and cadence sensors (Devices › + Pair device)

Any number of sensors can be paired; they are used on rides, runs and gym
sessions.

| Kind | Bluetooth profile | Examples | Status |
| --- | --- | --- | --- |
| Heart rate straps | Heart Rate (0x180D) | Garmin HRM 200 | ✅ |
| Heart rate straps | Heart Rate (0x180D) | Polar H9, H10; Garmin HRM-Dual, HRM-Pro; Wahoo TICKR; Coospo, Magene straps | 🟡 |
| Arm bands | Heart Rate (0x180D) | Polar Verity Sense, Scosche Rhythm, Coospo HW807 | 🟡 |
| Watches that broadcast heart rate | Heart Rate (0x180D) | Garmin watches with **Broadcast heart rate** on (Bluetooth on recent models), Polar, Coros, Suunto watches with HR broadcast | 🟡 |
| Power meters | Cycling Power (0x1818) | Favero Assioma, Garmin Rally, 4iiii, Stages, Quarq, Wahoo POWRLINK | 🟡 |
| Speed and cadence sensors | Cycling Speed and Cadence (0x1816) | Wahoo RPM, Garmin Speed/Cadence Sensor 2, Magene S3+, Coospo BK467 | 🟡 |
| ANT+-only sensors | ANT+ | Older sensors without Bluetooth | ❌ |
| Running foot pods, Bluetooth treadmills and rowers | RSC, FTMS treadmill/rower | Stryd, Zwift RunPod, smart treadmills | ❌ not yet. Treadmill runs use the phone's step counter |

### Smart scales (Weigh in tab, or Settings › Smart scale)

| Device | Status | Notes |
| --- | --- | --- |
| Renpho ES-CS20M (sold as ES-20M too), all three hardware versions | 🟡 | Weight, plus body fat and composition once your body profile is set. The version is detected automatically |
| Other Renpho or QN-based scales using the same protocols | 🟡 may work | Not checked; try **Search for scale** |
| Scales using the standard Bluetooth Weight Scale profile (0x181D) | ❌ | Not built in. An [installed device plugin](plugin-api.md) can read such a scale, or use Health Connect if the scale's app writes there |
| Any scale whose app writes weight to Health Connect (Withings, Eufy, Fitbit Aria…) | 🟡 | Comes in through **Band and watch**; duplicates of scale weigh-ins are skipped |

### Watches and bands with a plugin (connected directly)

| Device | Status | Notes |
| --- | --- | --- |
| Garmin watches and Edge bike computers | 🟡 | Tested with a simulated watch only, not a real one yet. Older models have no live heart rate |
| Amazfit watches with Zepp OS (such as the Active Max) | 🟡 | Tested with a simulated watch only. Needs the watch's auth key |
| Huawei Band 4 Pro | ✅ | Works with its plugin: live heart rate, steps, sleep, workouts with their routes, and SpO₂ you measure on the band. It doesn't measure SpO₂ all day by itself |
| Other Huawei and Honor bands of that time (such as Band 4, Honor Band 4 and 5) | 🟡 | May work if they use the same pairing; not checked |
| Newer Huawei bands and watches that need Huawei's full pairing | ❌ | The app says so when you pair; use Gadgetbridge and Health Connect |

### Bands and watches (Settings › Band and watch, via Health Connect)

KinAttic reads steps, distance, heart rate, resting heart rate, SpO₂, sleep,
workouts, weight and body fat from **Health Connect**. A band works if its
companion app writes those to Health Connect; what you get depends on that app.

| Device and app | Status | Notes |
| --- | --- | --- |
| Other bands Gadgetbridge supports (Amazfit, Xiaomi Mi Band, Pebble, many Huawei and Honor bands) | 🟡 | Export from Gadgetbridge to Health Connect; data types depend on Gadgetbridge's support for the model |
| Samsung Galaxy Watch (Samsung Health) | 🟡 | Turn on Health Connect sharing in Samsung Health |
| Google Pixel Watch, Fitbit (Fitbit app) | 🟡 | |
| Amazfit (Zepp app), Withings, Oura, Polar (Flow app) | 🟡 | Each app has its own Health Connect switch |
| Huawei Health app | ❌ | Doesn't share with Health Connect reliably; use Gadgetbridge |
| Garmin watches (Garmin Connect app) | 🟡 | The [Garmin plugin](#watches-and-bands-with-a-plugin) reads more, without Garmin Connect. Since mid 2025 Garmin Connect writes steps, distance, heart rate, sleep, calories, weight, body fat and finished workouts to Health Connect. Body Battery, HRV, VO2 max, training load and intensity minutes are not shared ([details](https://www.androidcentral.com/wearables/garmin/heres-everything-garmin-will-and-wont-share-with-google-health-connect)). For live heart rate during a workout, turn on the watch's **Broadcast heart rate** |
| Apple Watch | ❌ | iPhone only; KinAttic is Android |

### Controllers (installed from a file)

| Device | Status | Notes |
| --- | --- | --- |
| Zwift Click v2, right controller | ✅ | Its buttons do what you choose under [Controller buttons](#controller-buttons). Install [its plugin](../plugins/examples/zwift-click.fittrack) first |
| Zwift Click v2, left controller | 🟡 | Same plugin; pair it with **Pair another**. Not tried on a real one yet |

### On the phone

| What | Used for | Status |
| --- | --- | --- |
| GPS | Outdoor runs and rides | 🟡 any Android phone with GPS |
| Step counter | Treadmill runs, cadence | 🟡 most phones |
| Galaxy Z Flip cover screen | Cover screen layouts and widget | 🟡 built for the Z Flip 6; needs Good Lock ([cover screen](#13-widgets-and-the-galaxy-z-flip-cover-screen)) |

## 19. Licenses

KinAttic is free software under the [GNU Affero General Public License](license-texts.md#gnu-affero-general-public-license-30),
version 3 or later (AGPL). You may use, study, change and share it. Whoever passes it on, changed or not, has to
offer its source code under the same license. It comes without any warranty, and it is not a medical device.

Copyright (C) 2026 Juan Fernando Eusse and the KinAttic contributors. The source code is on
[GitHub](https://github.com/kinattic/kinattic).

KinAttic is built with work that others made public:

| From | What for | License |
| --- | --- | --- |
| [Gadgetbridge](https://gadgetbridge.org) | Reading the files of sports watches, and the Garmin and Huawei plugins | AGPL 3.0 or later |
| [JoyoFit](https://github.com/dzulfikar08/joyofit) | Live heart rate in the Huawei plugin | AGPL 3.0 or later |
| [renpho-escs20m](https://github.com/ronnnnnnnnnnnnn/renpho-escs20m) | Renpho scales | MIT |
| [AndroidX and Jetpack Compose](https://developer.android.com/jetpack/androidx), [Kotlin](https://kotlinlang.org), [Reorderable](https://github.com/Calvin-LL/Reorderable) | Screens and the app itself | Apache 2.0 |
| [MapLibre](https://maplibre.org) | Drawing street maps | BSD 2-Clause |
| [Mozilla Rhino](https://github.com/mozilla/rhino) | Running the code of device plugins | MPL 2.0 |
| [USDA FoodData Central](https://fdc.nal.usda.gov), [Free Exercise DB](https://github.com/yuhonas/free-exercise-db) | Common foods, choice of exercises | Public domain |
| [Compendium of Physical Activities](https://pacompendium.com) | Effort of each activity | Published research |

What a search or a street map brings in belongs to its source: Open Food Facts and OpenStreetMap (Open Database
License), wger (Creative Commons) and the workout collections on GitHub. If you share it, name the source.

The complete list, with the smaller libraries and the terms of each source, is in
[What KinAttic is made of](licenses.md), and the [license texts](license-texts.md) are there in full. Both are in
English.

Garmin, Huawei, Renpho, Zwift and other product names belong to their owners, who neither made nor endorse KinAttic.

## 20. Guides of your plugins

A plugin you install brings its own guide, which then shows up here, in the contents at the top and in the
search. It goes away when you turn the plugin off or delete it. The **?** at the top of a plugin's page opens it too.
