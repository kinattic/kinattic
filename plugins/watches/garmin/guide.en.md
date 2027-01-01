This plugin copies what a Garmin watch or Edge bike computer recorded straight to KinAttic over Bluetooth. It needs
neither Garmin Connect nor a Garmin account, and nothing leaves your phone.

It is based on Gadgetbridge, which supports many Garmin models this way. It was tested with a simulated watch only, not
yet with a real one.

## What comes in

- **Workouts** with their GPS route, heart rate, speed, distance, climb, calories, steps, and power and cadence when the
  watch has them.
- **Through the day:** steps, distance, heart rate, blood oxygen, stress, Body Battery and breathing.
- **For the day:** resting heart rate, heart rate variability and VO₂ max.
- **Sleep** with its stages, and naps.
- **Live heart rate and steps** in every workout you start in KinAttic.

What your model does not measure is left out. Older watches have no live values.

## Pairing

1. Close Garmin Connect, or turn off Bluetooth on the phone that uses it. The watch talks to one app at a time.
2. On the watch, open the settings and choose to pair a phone.
3. Open the plugin's page, tap **Search**, tap your watch, and confirm the code.

The first sync brings in the last 30 days and can take some minutes. Keep the watch near the phone.

## Afterwards

- KinAttic syncs when you open it, when the watch reports a finished workout, and when you tap **Sync now**.
- Copying changes nothing on the watch, so you can go back to Garmin Connect at any time.
- When the same workout also comes from KinAttic itself, it counts once.

## Phone notifications

KinAttic can show your phone's notifications on the watch: messages (WhatsApp and others), e-mails and calls.

1. On the watch's page in KinAttic, turn on **Show phone notifications** in the card **Phone notifications**.
2. Tap **Allow notification access** and turn KinAttic on in Android's list. If Android says the setting is restricted (it does for apps installed from a file), open Android settings › Apps › KinAttic, tap ⋮ at the top right, choose **Allow restricted settings**, and try again.
3. Apps show up in the card after their first notification. Tap the ones you want; with **All**, every app's notifications go to the watch.

While this is on, the watch stays connected, also with KinAttic closed, so that notifications arrive right away. What you silenced on the phone stays silent. A call rings on the watch until you answer it or it ends. Answering, declining or replying from the watch doesn't work yet. Notifications were not yet tried on a real watch.

## When something doesn't work

- **The watch isn't found:** it stays hidden while Garmin Connect holds it. Remove the phone on the watch and pair anew.
- **Nothing is copied:** set **How files are copied** to **As the newest watches do**.
- **Still nothing:** use **Copy connection log** on the plugin's page and send it to whoever helps you. It holds what the
  watch and the phone said to each other, no health data.

Weather, music and watch faces are not part of it.
