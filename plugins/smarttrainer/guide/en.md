<!-- chapters 20 -->
## Ride (indoor and outdoor)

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
  ([cover screen](#widgets-and-the-galaxy-z-flip-cover-screen)).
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

<!-- compatible 10 -->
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
