KinAttic can connect to an **Amazfit watch with Zepp OS** itself, such as the **Active Max** or the **Balance 2**, without the Zepp app
running. You get **live heart rate during every workout**, plus steps, heart rate, sleep, stress, blood oxygen, resting
heart rate and the watch's workouts with their GPS routes and heart rate.

This plugin was made from the open-source Gadgetbridge project and has **not been tried on a real watch yet**. If
something doesn't work, send the **connection log** (see below).

## Before you pair: the auth key

A Zepp OS watch only talks to an app that knows its **auth key**, a secret of 32 letters and digits. The Zepp app
makes it when it pairs the watch, and keeps it in your Amazfit account.

1. Pair the watch once with the **Zepp** app and an Amazfit account, as the watch's box says.
2. Get the key from your account. The easiest way takes a computer: follow the steps on Gadgetbridge's page
   **gadgetbridge.org/basics/pairing/huami-xiaomi-server**. It has you sign in at **watchface.zepp.com** with the same
   account and run a short script that lists your watches; the key is shown as `auth_key`. The free tools
   **huami-token** and **huafetcher** get it too.
3. **Never remove the watch from Zepp** afterwards, and don't reset it: both make a new key, and KinAttic has to get
   the new one.

## Pairing

1. The watch talks to one app at a time. On the phone, take away the Zepp app's **Nearby devices** permission (Android
   settings › Apps › Zepp › Permissions), or uninstall Zepp. Removing the app doesn't change the key; removing the
   watch in it does.
2. Open this plugin's page and tap **Search** with the watch next to the phone.
3. Tap your watch and type the auth key. It may start with `0x`; spaces don't matter. The first connection takes up to half a minute,
   because KinAttic makes its own key for the watch; later ones take a few seconds.
4. If the watch refuses the key, get it again from your account (step 2 above), tap **Forget** on the plugin's page and
   pair again.

The first sync reads up to the last 7 days, as far as the watch still has them, and can take a few minutes. After that
KinAttic syncs when it connects, after each workout and with **Sync now**. What was copied is marked on the watch as
saved, as Gadgetbridge does.

## Phone notifications

KinAttic can show your phone's notifications on the watch: messages (WhatsApp and others), e-mails and calls.

1. On the watch's page in KinAttic, turn on **Show phone notifications** in the card **Phone notifications**.
2. Tap **Allow notification access** and turn KinAttic on in Android's list. If Android says the setting is restricted (it does for apps installed from a file), open Android settings › Apps › KinAttic, tap ⋮ at the top right, choose **Allow restricted settings**, and try again.
3. Apps show up in the card after their first notification. Tap the ones you want; with **All**, every app's notifications go to the watch.

While this is on, the watch stays connected, also with KinAttic closed, so that notifications arrive right away. What you silenced on the phone stays silent. A call rings on the watch until you answer it or it ends, and so does a ringing alarm or timer until you stop it on the phone. Answering, declining or replying from the watch doesn't work yet, and the watch shows a general icon instead of the app's. Not yet tried on a real watch.

## Training screen on the watch

KinAttic puts a small app of its own on the watch, called **KinAttic**, the first time the watch connects. Its page in
KinAttic shows this in the card **Watch app**, with a button to send it again.

1. Start a workout on the phone, of any sport: a trainer ride, an outdoor ride, a run, a gym session or a sport from a
   plugin.
2. On the watch, open **KinAttic** from the app list.
3. The watch shows the time, the main number with its target, two more numbers, the current step with its countdown and
   the ring of how far it is, and what comes next. Scroll down for the buttons: the same actions the sport offers for
   controller buttons, such as **Pause**, **Next interval**, power up and down, or ticking off a set.

The watch stays connected while a workout runs, so that the screen keeps up. Sending the app takes a minute; keep the
watch near the phone. Not yet tried on a real watch: if the app doesn't arrive or stays on "Waiting for KinAttic on the
phone", send the connection log.

## Good to know

- **Live heart rate** counts like a chest strap: it is recorded with the workout and used for zones and calories. If you
  wear a strap too, the strap counts and the watch fills in when it drops out.
- **Workouts recorded on the watch**, also without the phone, come with the next sync: sport, time, distance, steps,
  calories, heart rate and the GPS route. If you pair a chest strap with the watch itself, the watch records the strap's
  heart rate in the workout, and that is what KinAttic gets.
- **Soccer** and other sports without a match in KinAttic come in as a workout with their name, such as Soccer or
  Futsal.
- **Sleep** comes as light, deep and REM sleep, guessed from the watch's minutes the way Gadgetbridge does. The Zepp
  app's sleep score is not available.
- **Firmware updates** still come through the Zepp app. Allow it again for an update, without removing the watch there,
  then take the permission away again.
- Weather and watch faces are not sent to the watch.
- **Balance 2 and newer firmware:** Gadgetbridge reports that a Balance 2 with firmware 3.30.2.1 or newer sometimes only
  connects over classic Bluetooth, which plugins can't use. If yours doesn't connect, send the connection log.
- **Copy connection log** at the bottom of the page helps to find out why something doesn't work.

The connection code comes from the open-source Gadgetbridge project (AGPL-3.0).
