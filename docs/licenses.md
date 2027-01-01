# What KinAttic is made of

## KinAttic's own license

KinAttic, Copyright (C) 2026 Juan Fernando Eusse and the KinAttic contributors.

This program is free software: you can redistribute it and/or modify it under the terms of the GNU Affero General
Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any
later version.

This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied
warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License for more
details.

The [full text](license-texts.md#gnu-affero-general-public-license-30) comes with the app. The source code is at
[github.com/kinattic/kinattic](https://github.com/kinattic/kinattic).

KinAttic is not a medical device. What it measures and works out are estimates, not medical advice.

## Code from other projects

| Project | What KinAttic has of it | License |
| --- | --- | --- |
| [Gadgetbridge](https://gadgetbridge.org), Copyright (C) 2017-2026 Andreas Shimokawa, Carsten Pfeiffer, Daniele Gobbetti, José Rebelo, Thomas Kuehne, Damien Gaignon, Martin.JM, Me7c7, Vitalii Tomin and other contributors | How FIT files are read (in the app), and how Garmin watches, Huawei bands, Amazfit (Zepp OS) and Xiaomi watches talk (in their plugin files). Rewritten and changed for KinAttic in December 2026 | AGPL-3.0-or-later |
| [JoyoFit](https://github.com/dzulfikar08/joyofit), Copyright (C) 2026 dzulfikar08 | How the live heart rate of a Huawei band is switched on (in its plugin file), written anew | AGPL-3.0-or-later |
| [renpho-escs20m](https://github.com/ronnnnnnnnnnnnn/renpho-escs20m), Copyright (c) 2026 Ron | How Renpho scales talk, the body fat formula and recorded packets for the tests | [MIT](license-texts.md#renpho-escs20m) |

The trainer ride behaves like [Bullwatt](https://github.com/canssens/bullwatt) (AGPL-3.0): same start power, steps, cues
and speed formula, in code of our own. None of its workouts are included. The Zwift Click plugin uses what the
[BikeControl](https://github.com/OpenBikeControl/bikecontrol) and Swift Click projects found out, and none of their code.

The Amazfit plugin brings a small app for the watch, written for KinAttic (AGPL-3.0-or-later) and built with Zepp's
[zeus tool](https://www.npmjs.com/package/@zeppos/zeus-cli) (Apache 2.0), none of which is in the file. How it is
installed comes from Gadgetbridge (above).

## Libraries in the app

Used unchanged, as their authors publish them.

| Library | What for | License |
| --- | --- | --- |
| [AndroidX, Jetpack Compose and Health Connect](https://developer.android.com/jetpack/androidx) | Screens, and reading Health Connect | [Apache 2.0](license-texts.md#apache-license-20) |
| [Kotlin, coroutines and serialization](https://github.com/JetBrains/kotlin) | The language KinAttic is written in | [Apache 2.0](license-texts.md#apache-license-20) |
| [Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform) | Needed by Reorderable | [Apache 2.0](license-texts.md#apache-license-20) |
| [Reorderable](https://github.com/Calvin-LL/Reorderable) | Moving exercises by dragging | [Apache 2.0](license-texts.md#apache-license-20) |
| [MapLibre Native](https://github.com/maplibre/maplibre-native) and its gestures library | Street maps | [BSD 2-Clause](license-texts.md#maplibre-native); [the code inside it](license-texts.md#code-inside-maplibre-native) |
| [MapLibre Java](https://github.com/maplibre/maplibre-java) (GeoJSON, Turf) | Needed by MapLibre | [Apache 2.0](license-texts.md#apache-license-20) |
| [OkHttp and Okio](https://square.github.io/okhttp/), [Timber](https://github.com/JakeWharton/timber), [Gson](https://github.com/google/gson) | Needed by MapLibre | [Apache 2.0](license-texts.md#apache-license-20) |
| [Mozilla Rhino](https://github.com/mozilla/rhino) 1.7.15.1 | Runs the code of device plugins | [MPL 2.0](license-texts.md#mozilla-public-license-20), [notices](license-texts.md#rhino-notices) |
| [Guava](https://github.com/google/guava), JSpecify, Error Prone, J2ObjC and FindBugs annotations | Needed by Health Connect | [Apache 2.0](license-texts.md#apache-license-20) |
| [Protocol Buffers](https://github.com/protocolbuffers/protobuf) | Needed by Health Connect | [BSD 3-Clause](license-texts.md#protocol-buffers) |
| [Checker Framework qualifiers](https://checkerframework.org) | Needed by Guava | [MIT](license-texts.md#checker-framework-qualifiers) |

Icons and the app's logo were drawn for KinAttic. Text is in the phone's own font.

## Data that comes with the app

| Source | What KinAttic has of it | Terms |
| --- | --- | --- |
| [USDA FoodData Central](https://fdc.nal.usda.gov) | Rounded values of the common foods | Public domain |
| [Free Exercise DB](https://github.com/yuhonas/free-exercise-db) | Which exercises to list; the how-tos were written for KinAttic | Public domain (Unlicense) |
| [2024 Adult Compendium of Physical Activities](https://pacompendium.com) | Effort values (MET), quoted with their source | Published research |

The studies behind the formulas are listed in [How calories are calculated](calories.md).

## Data the app looks up

Nothing of these is part of KinAttic. The app asks them only when you search or switch on street maps, and what you save from them stays under
their terms, also when you share it.

| Source | What for | Terms |
| --- | --- | --- |
| [Open Food Facts](https://world.openfoodfacts.org) | Food search | [Open Database License (ODbL)](https://opendatacommons.org/licenses/odbl/1-0/): name the source |
| [USDA FoodData Central](https://fdc.nal.usda.gov) | Food search | Public domain |
| [Free Exercise DB](https://github.com/yuhonas/free-exercise-db) | Exercise search | Public domain (Unlicense) |
| [wger](https://wger.de) | Exercise search | Creative Commons, stated for each exercise |
| [Domestique](https://github.com/platypus45/domestique) | Ride search | Apache 2.0 |
| [macgrrl/zwift-workouts](https://github.com/macgrrl/zwift-workouts) | Ride and run search | Public domain (Unlicense) |
| [bdcheung/zwift_workouts](https://github.com/bdcheung/zwift_workouts), [rkorecki68/Zwift-Running-Workouts](https://github.com/rkorecki68/Zwift-Running-Workouts) | Ride and run search | No license given: off at first, for your own use, not for passing on |
| [OpenFreeMap](https://openfreemap.org), © [OpenMapTiles](https://www.openmaptiles.org), data from [OpenStreetMap](https://www.openstreetmap.org/copyright) | Street maps | ODbL; the credit stays on every map |
| [Sentinel-2 cloudless](https://s2maps.eu) by EOX IT Services GmbH, contains modified Copernicus Sentinel data 2016 & 2017 | Satellite pictures behind maps | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/); the credit stays on every map |

## Names

Zwift, Garmin, Huawei, Honor, Amazfit, Zepp, Xiaomi, Renpho, TRX, Samsung, Galaxy, Android, Health Connect and other product names belong to their
owners. KinAttic is not made, endorsed or supported by any of them. The names only say what KinAttic works with.
