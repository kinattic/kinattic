<!-- devices 40 -->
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

<!-- compatible 50 -->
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
