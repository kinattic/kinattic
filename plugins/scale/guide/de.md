<!-- chapters 45 -->
## Wiegen

Der Tab **Wiegen** zeigt dein letztes Gewicht und deine Körperzusammensetzung. Tippe dein Gewicht ein und tippe auf
**Eintragen**, oder steig auf eine smarte Waage. **Deine Wiegungen** darunter listet die letzten; der Papierkorb löscht
eine. Jede Sportart nimmt dein Körpergewicht aus der neuesten Wiegung.

### Smarte Waage

1. Tippe im Tab **Wiegen** (oder unter **Einstellungen › Gerät koppeln › Smarte Waage**) auf **Waage suchen**.
2. Steig auf die Waage, bis sie dein Gewicht zeigt. Die App koppelt sich mit ihr.
3. Danach steigst du bei geöffnetem KinAttic darauf, und die Wiegung speichert sich selbst, mit Körperfett und
   vollständiger Körperzusammensetzung, sobald dein [Körperprofil](#ziele-und-körper) eingerichtet ist.

Eine Waage aus einem [installierten Plugin](#ein-plugin-installieren) steht auch in diesem Tab. Mit mehreren Waagen wählen
Knöpfe oben eine aus; eine gekoppelte kommt zuerst.

### Mit Kleidung gewogen

<img src="images/weigh-in-clothes.png" width="250" alt="Eine Wiegung, von der die Kleidung abgezogen ist">

Du kannst die Kleidung von jeder Wiegung abziehen, auch von einer alten oder von einer, die du getippt hast:

1. Tippe auf Start in der Karte **Gewicht** auf **Verlauf** und dann auf die Wiegung. Für die neueste Wiegung
   deiner Waage gibt es denselben Schalter auf dem Tab **Wiegen**.
2. Schalte **Mit Kleidung gewogen** ein.
3. Stell das **Gewicht der Kleidung** mit dem Regler ein, von 0,1 bis 4 kg. Er beginnt bei dem Wert vom letzten
   Mal, beim ersten Mal bei 1,2 kg für Männer und 0,8 kg für Frauen.

Die App rechnet dann überall mit dem leichteren Gewicht: in der Kurve, in der Prognose, bei den Körperwerten, die
sich aus deinem Gewicht ergeben, und beim Start eines Gewichtsziels, das du von dieser Wiegung aus gesetzt hast. Der
Körperfettanteil bleibt, wie ihn die Waage gemessen hat, und die Kalorien schon gespeicherter Trainings bleiben auch. Was
die Waage gezeigt hat, bleibt gespeichert; ausgeschaltet gilt es wieder.

<!-- compatible 30 -->
### Smarte Waagen (Tab Wiegen, oder Einstellungen › Smarte Waage)

| Gerät | Status | Hinweise |
| --- | --- | --- |
| Renpho ES-CS20M (auch als ES-20M verkauft), alle drei Hardware-Versionen | 🟡 | Gewicht, dazu Körperfett und Zusammensetzung, sobald du dein Körperprofil eingerichtet hast. Die Version wird automatisch erkannt |
| Andere Renpho- oder QN-basierte Waagen mit denselben Protokollen | 🟡 könnte funktionieren | Ungeprüft; probier **Waage suchen** |
| Waagen mit dem Standard-Bluetooth-Profil Weight Scale (0x181D) | ❌ | Nicht eingebaut. Ein [installiertes Geräte-Plugin](plugin-api.md) kann so eine Waage lesen, oder nimm Health Connect, wenn die App der Waage dorthin schreibt |
| Jede Waage, deren App das Gewicht in Health Connect schreibt (Withings, Eufy, Fitbit Aria…) | 🟡 | Kommt über **Band und Uhr**; doppelte Wiegungen der Waage werden übersprungen |
