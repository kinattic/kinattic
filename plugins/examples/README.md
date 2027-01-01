# Example plugins

| File | Kind | Shows |
| --- | --- | --- |
| [tennis.fittrack](tennis.fittrack) | Sport | A choice and a number as inputs, breaks, calories from MET or heart rate, live tracking with a result of its own, a place in plans of the AI assistant |
| [soccer.fittrack](soccer.fittrack) | Sport | Soccer from 11 v 11 to futsal: speed zones, sprints, changes of pace, accelerations and the energy of each phase, from the GPS, steps and heart rate of a band, or of the phone. Not installed by default |
| [thermometer.fittrack](thermometer.fittrack) | Device | A standard Bluetooth health device, readings by hand, and a fever's effect on the day's burn |
| [renpho-scale.fittrack](renpho-scale.fittrack) | Device with code | Answers a real scale's own protocol; its weight counts towards the weight goal |
| [paired-sensor.fittrack](paired-sensor.fittrack) | Device with code | A made-up sensor to copy from: own pairing with a code on its screen, a key, encrypted packets, live heart rate for every workout |
| [zwift-click.fittrack](zwift-click.fittrack) | Controller | The right Zwift Click v2, without the Zwift app: it only reports its five buttons (`api` 12), and each sport links them to its own actions in its settings |
| [garmin-watch.fittrack](garmin-watch.fittrack) | Watch | Garmin watches and Edge bike computers: workouts with their GPS route, steps, heart rate, sleep, stress and more, and live heart rate. Built from `plugins/watches`, AGPL-3.0. Not tried on a real watch yet |
| [huawei-band.fittrack](huawei-band.fittrack) | Watch | The Huawei Band 4 Pro and bands with the same pairing, without Huawei Health or Gadgetbridge. Built from `plugins/watches`, AGPL-3.0 |
| [amazfit-watch.fittrack](amazfit-watch.fittrack) | Watch | Amazfit watches with Zepp OS (such as the Active Max), with the watch's auth key: steps, heart rate, sleep stages, stress, blood oxygen, workouts with their GPS route, and live heart rate. Built from `plugins/watches`, AGPL-3.0. Not tried on a real watch yet |
| [xiaomi-watch.fittrack](xiaomi-watch.fittrack) | Watch | Xiaomi watches on classic Bluetooth (such as the Watch S5), with the watch's auth key: steps, heart rate, sleep stages, stress, blood oxygen, resting heart rate, workouts with their GPS route, and live heart rate. Needs plugin API 14. Built from `plugins/watches`, AGPL-3.0. Not tried on a real watch yet |

None of them is installed by default. Install one by opening it on the phone, or copy it to start your own. Change the
`id`, then check it. Each brings its own user guide, which every plugin from `api` 8 on needs. The watches and
the Zwift Click stay at the lowest `api` that has what they use, so older versions of the app take them too:

```
./gradlew -PjvmOnly=true :plugin-kit:checkPlugin -Pplugin=plugins/examples/tennis.fittrack
```

How it all works: [Plugin API](../../docs/plugin-api.md).

Looking for gym trainings? They are in [trainings](trainings).
