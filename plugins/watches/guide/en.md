<!-- devices 30 -->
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
   its page, or [Guides of your plugins](#guides-of-your-plugins).

Once paired, it has a card on Home and syncs when the app opens, after each workout and with **Sync now**. A Huawei band
paired before December 25, 2026 was built into the app then: **Pair a device** asks for its file, and it goes on with the
same pairing and data.

<!-- compatible 40 -->
### Watches and bands with a plugin (connected directly)

| Device | Status | Notes |
| --- | --- | --- |
| Garmin watches and Edge bike computers | 🟡 | Tested with a simulated watch only, not a real one yet. Older models have no live heart rate |
| Amazfit watches with Zepp OS (such as the Active Max) | 🟡 | Tested with a simulated watch only. Needs the watch's auth key |
| Huawei Band 4 Pro | ✅ | Works with its plugin: live heart rate, steps, sleep, workouts with their routes, and SpO₂ you measure on the band. It doesn't measure SpO₂ all day by itself |
| Other Huawei and Honor bands of that time (such as Band 4, Honor Band 4 and 5) | 🟡 | May work if they use the same pairing; not checked |
| Newer Huawei bands and watches that need Huawei's full pairing | ❌ | The app says so when you pair; use Gadgetbridge and Health Connect |
