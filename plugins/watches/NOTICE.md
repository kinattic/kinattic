# Garmin, Huawei, Amazfit and Xiaomi plugins: origin and license

Everything in this folder, and the files made of it (`plugins/examples/garmin-watch.fittrack`,
`plugins/examples/huawei-band.fittrack`, `plugins/examples/amazfit-watch.fittrack` and `plugins/examples/xiaomi-watch.fittrack`), is licensed under the GNU Affero General Public License, version 3 or
(at your option) any later version. The full text is in [LICENSE-AGPL-3.0](LICENSE-AGPL-3.0).

## Gadgetbridge

How the watches and bands talk is ported from [Gadgetbridge](https://gadgetbridge.org), commit
`12a4b1c20fe6447e42e5a04deb59c263950d6b63` of `gitlab.com/rfc_2324/Gadgetbridge` (August 25, 2026),
AGPL-3.0-or-later:

- `garmin`: the messages of Garmin watches, their streams (multi-link), protocol buffers and copying files.
  Copyright (C) 2020-2026 Daniele Gobbetti, José Rebelo, Thomas Kuehne, Arjan Schrijver, Petr Kadlec and the other
  Gadgetbridge contributors.
- `huawei`: the messages of Huawei bands, encryption, pairing and login, daily data, sleep, workouts, file transfer and
  GPS files. Copyright (C) 2022-2026 Damien Gaignon, Martin.JM, Me7c7, Vitalii Tomin, Ilya Nikitenkov, José Rebelo,
  Guido Jäkel and the other Gadgetbridge contributors.

- `zepp`: Amazfit watches with Zepp OS: the chunked and encrypted messages, login with the auth key (the key exchange
  on curve B-163 of `ECDH_B163.java`), fetching activity, stress, blood oxygen, resting heart rate and workouts, the
  workout summary and details, and live heart rate. Ported from commit `a0948ee1cbc2a870f91d313f8e37df5f524465f7`
  (December 22, 2024) of `github.com/Freeyourgadget/Gadgetbridge`. Copyright (C) 2017-2024 Andreas Shimokawa,
  José Rebelo, Carsten Pfeiffer and the other Gadgetbridge contributors. `src/test/java/.../ECDH_B163.java` is
  Gadgetbridge's file as it is, used by the pretend watch in the tests.
- `xiaomi`: Xiaomi watches on classic Bluetooth (such as the Watch S5): the older and newer serial frames, login with the
  auth key and the encryption of each connection, the protocol buffers of the commands, fetching the files of the day,
  sleep and workouts and reading them (`DailyDetailsParser`, `DailySummaryParser`, `SleepStagesParser`,
  `SleepDetailsParser`, the layouts of `WorkoutSummaryParser`, `WorkoutGpsParser`), and live heart rate. Ported from
  commit `edbea98cbe1377001c0b8154ac20cb930e1db7f6` (October 30, 2026) of `github.com/mrsid18/Gadgetbridge`, a copy of
  Gadgetbridge's current code. Copyright (C) 2023-2026 José Rebelo, Andreas Shimokawa, Yoran Vulker and the other
  Gadgetbridge contributors.

Changed for KinAttic, December 2026: rewritten in JavaScript for KinAttic's plugin files; reduced to copying what was
measured and to live heart rate and steps. The pretend band and watch in the tests are new.

## JoyoFit

How live heart rate of a Huawei band is switched on and read (service 0x19, commands 0x01 and 0x03) follows
[JoyoFit](https://github.com/dzulfikar08/joyofit) by Dzulfikar Ats Tsauri, AGPL-3.0, commit
`152d16cd3106fd171ecfbc3cb0cca4a874c874dc`. It was written anew.

## Not affiliated

Garmin, Forerunner and the names of its other products are trademarks of Garmin; Huawei and Huawei Band are trademarks
of Huawei; Amazfit and Zepp are trademarks of Zepp Health; Xiaomi and Mi Fitness are trademarks of Xiaomi; Honor is a trademark of Honor. These plugins are not made or endorsed by any of them.
