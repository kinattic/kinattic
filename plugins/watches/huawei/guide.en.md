KinAttic can connect to a **Huawei Band 4 Pro** itself, without Huawei Health or Gadgetbridge. You get **live heart rate
during every workout** (runs, walks, rides, gym, and installed sports that use heart rate), plus steps, heart rate,
sleep and workouts with their routes.

A band that was paired before this became a plugin file stays paired: install the file and KinAttic goes on with the
same key and data.

## Pairing

1. The band connects to one app at a time. If it is paired with Gadgetbridge or Huawei Health, sync it there one last
   time, then remove it there or turn that app's Bluetooth connection off.
2. Open this plugin's page and tap **Search** with the band next to the phone. The search takes up to 30 seconds. A band
   that another app or phone holds stays hidden, or is listed with a hint: disconnect it there first.
3. Tap your band. If it shows a question, confirm it on its screen.
4. If the band refuses, reset it (on the band: **Settings › System › Reset**) and pair again. A reset deletes what is
   stored on the band.

KinAttic keeps the band connected while the app is open and during workouts. It syncs when it connects (at most every 10
minutes), after each workout and with **Sync now**. The first sync reads up to 30 days, as far as the band still has
them, and can take a few minutes.

## Phone notifications

KinAttic can show your phone's notifications on the band: messages (WhatsApp and others), e-mails and calls.

1. On the band's page in KinAttic, turn on **Show phone notifications** in the card **Phone notifications**.
2. Tap **Allow notification access** and turn KinAttic on in Android's list. If Android says the setting is restricted (it does for apps installed from a file), open Android settings › Apps › KinAttic, tap ⋮ at the top right, choose **Allow restricted settings**, and try again.
3. Apps show up in the card after their first notification. Tap the ones you want; with **All**, every app's notifications go to the band.

While this is on, the band stays connected, also with KinAttic closed, so that notifications arrive right away. What you silenced on the phone stays silent. A call rings on the band until you answer it or it ends, and so does a ringing alarm or timer until you stop it on the phone. Other notifications stay on the band until you read them there. Answering, declining or replying from the band doesn't work yet.

## Good to know

- **Live heart rate** counts like a chest strap: it is recorded with the workout and used for zones and calories. If you
  wear a strap too, the strap counts and the band fills in when it drops out. When the live values stop, KinAttic asks
  the band again.
- **Heart rate between workouts** is what the band measures by itself: **Every 10 minutes** (it changes to every second
  when you exercise hard), **Every second**, if the band can, which drains the battery much faster, or **Don't
  measure**, which leaves you without a resting heart rate. The band knows only these steps, and they apply while the
  phone is away too. During a KinAttic workout it always measures continuously.
- **Blood oxygen**: bands that can measure it by themselves do so all day. Others, such as the Band 4 Pro, only measure
  when you start a reading on the band (its SpO2 app); tap **Sync now** afterwards to get the value. Measuring heart
  rate every second doesn't measure blood oxygen.
- **Sleep** comes as light and deep sleep. The band's finer sleep analysis needs Huawei Health and is not available
  here.
- **Notifications** from your phone only reach the band when you turn them on (see above); before, Gadgetbridge or Huawei Health did that.
- **GPS** is never sent live. If you also start an outdoor workout on the band, its route comes with the next sync.
  Huawei Health also sends the band satellite data to find its position faster. KinAttic doesn't have it, so the first
  GPS fix on the band can take longer.
- **Copy connection log** at the bottom of the page helps to find out why something doesn't work.
- Data that came in through Health Connect before stays, and days, nights and workouts that both know count once.

The connection code comes from the open-source Gadgetbridge project (AGPL-3.0).
