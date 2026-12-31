<!-- chapters 45 -->
## Weigh in

The **Weigh in** tab shows your latest weight and body composition. Type your weight and tap **Log**, or step on a smart
scale. **Your weigh-ins** below lists the latest ones; the trash can deletes one. Every sport takes your body weight
from the newest weigh-in.

### Smart scale

1. On the **Weigh in** tab (or **Settings › Pair a device › Smart scale**), tap **Search for scale**.
2. Step on the scale until it shows your weight. The app pairs with it.
3. From then on, step on it while KinAttic is open and the weigh-in saves itself, with body fat and full body
   composition once your [body profile](#goals--body) is set.

A scale from an [installed plugin](#installing-a-plugin) is on this tab too. With several scales, buttons at the top pick
one; a paired one comes first.

### Weighed with clothes on

<img src="images/weigh-in-clothes.png" width="250" alt="A weigh-in with the clothes taken off">

You can take the clothes off any weigh-in, also an old one or one you typed in:

1. On Home, tap **History** on the **Weight** card and tap the weigh-in. For the newest weigh-in of
   your scale, the same switch is on the **Weigh in** tab.
2. Switch on **Weighed with clothes on**.
3. Set the **Weight of the clothes** with the slider, from 0.1 to 4 kg. It starts at what you used last,
   and the first time at 1.2 kg for men and 0.8 kg for women.

The app then uses the lighter weight everywhere: in the chart, the projection, the body values worked out from
your weight, and the start of a weight goal you set from that weigh-in. The body fat percentage stays
as the scale measured it, and so do the calories of workouts already saved. What the scale showed is kept, so switching it
off brings it back.

<!-- compatible 30 -->
### Smart scales (Weigh in tab, or Settings › Smart scale)

| Device | Status | Notes |
| --- | --- | --- |
| Renpho ES-CS20M (sold as ES-20M too), all three hardware versions | 🟡 | Weight, plus body fat and composition once your body profile is set. The version is detected automatically |
| Other Renpho or QN-based scales using the same protocols | 🟡 may work | Not checked; try **Search for scale** |
| Scales using the standard Bluetooth Weight Scale profile (0x181D) | ❌ | Not built in. An [installed device plugin](plugin-api.md) can read such a scale, or use Health Connect if the scale's app writes there |
| Any scale whose app writes weight to Health Connect (Withings, Eufy, Fitbit Aria…) | 🟡 | Comes in through **Band and watch**; duplicates of scale weigh-ins are skipped |
