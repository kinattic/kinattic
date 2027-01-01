KinAttic can connect to a **Xiaomi watch** itself, such as the **Xiaomi Watch S5**, without the Mi Fitness app
running. You get **live heart rate during every workout**, plus steps, heart rate, sleep, stress, blood oxygen, resting
heart rate and the watch's workouts with their GPS routes.

This plugin was made from the open-source Gadgetbridge project and has **not been tried on a real watch yet**. If
something doesn't work, send the **connection log** (see below).

## Before you pair: the auth key

A Xiaomi watch only talks to an app that knows its **auth key**, a secret of 32 letters and digits. The Mi Fitness app
makes it when it pairs the watch.

1. Pair the watch once with the **Mi Fitness** app and a Xiaomi account, as the watch's box says.
2. Get the key. Two ways that need no changes to the phone, both with a computer:
   - **Mi Fitness's own log.** Connect the phone to the computer with a cable and open the folder
     **Android/data/com.mi.health/files/log** (on some phones **com.xiaomi.wearable** instead of com.mi.health). Open
     the newest log file with a text editor and search for `encryptKey` or `authKey`. The key is the 32 letters and
     digits after it; if there are several, use the last one.
   - **Xiaomi Cloud Tokens Extractor**, a free tool (github.com/PiotrMachowski/Xiaomi-cloud-tokens-extractor). You sign
     in with your Xiaomi account and it lists your devices with their keys.

   Gadgetbridge's page **gadgetbridge.org/basics/pairing/huami-xiaomi-server** describes both, and a third way for
   phones with root access.
3. **Never remove the watch from Mi Fitness** afterwards, and don't reset it: both make a new key, and KinAttic has to
   get the new one.

## Pairing

1. The watch talks to one app at a time. On the phone, take away Mi Fitness's **Nearby devices** permission (Android
   settings › Apps › Mi Fitness › Permissions), or uninstall Mi Fitness. Leave the watch paired in the phone's
   **Bluetooth settings**: KinAttic uses that pairing.
2. Open this plugin's page and tap **Search** with the watch next to the phone. The watch is in the list as
   "Xiaomi Watch S5" with its size.
3. Tap your watch and type the auth key. It may start with `0x`; spaces don't matter.
4. If the watch refuses the key, get it again (step 2 above), tap **Forget** on the plugin's page and pair again.

The first sync copies everything the watch still has, and can take a few minutes. After that KinAttic syncs when it
connects, after each workout and with **Sync now**. As in Gadgetbridge, the watch forgets what was copied, so Mi Fitness
doesn't get it any more. If you still use Mi Fitness now and then, turn on **Leave the data on the watch** in the
plugin's settings.

## Phone notifications

KinAttic can show your phone's notifications on the watch: messages (WhatsApp and others), e-mails and calls.

1. On the watch's page in KinAttic, turn on **Show phone notifications** in the card **Phone notifications**.
2. Tap **Allow notification access** and turn KinAttic on in Android's list. If Android says the setting is restricted (it does for apps installed from a file), open Android settings › Apps › KinAttic, tap ⋮ at the top right, choose **Allow restricted settings**, and try again.
3. Apps show up in the card after their first notification. Tap the ones you want; with **All**, every app's notifications go to the watch.

While this is on, the watch stays connected, also with KinAttic closed, so that notifications arrive right away. What you silenced on the phone stays silent. A call rings on the watch until you answer it or it ends. Answering, declining or replying from the watch doesn't work yet. Notifications were not yet tried on a real watch.

## Good to know

- **Classic Bluetooth.** Unlike most bands and watches, the Watch S5 connects over classic Bluetooth. Plugins can use it
  from plugin API 14 on, so this plugin needs the newest KinAttic.
- **Live heart rate** counts like a chest strap: it is recorded with the workout and used for zones and calories. If you
  wear a strap too, the strap counts and the watch fills in when it drops out.
- **Workouts recorded on the watch**, also without the phone, come with the next sync: sport, time, distance, steps,
  calories, average and highest heart rate and the GPS route. The watch's second-by-second heart rate of a workout isn't
  read yet; the heart rate of each minute of the day is.
- **Soccer** and other sports without a match in KinAttic come in as a workout with their name, such as Soccer or
  Futsal.
- **Sleep** comes with light, deep and REM sleep as the watch worked them out.
- **Firmware updates** still come through Mi Fitness. Allow it again for an update, without removing the watch there,
  then take the permission away again.
- Weather and watch faces are not sent to the watch.
- **Copy connection log** at the bottom of the page helps to find out why something doesn't work.

The connection code comes from the open-source Gadgetbridge project (AGPL-3.0).
