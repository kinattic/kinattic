<!-- chapters 20 -->
## Rad (Rollentrainer und draußen)

<img src="images/ride.png" width="250" alt="Rad"> <img src="images/ride-workouts.png" width="250" alt="Rad-Trainings"> <img src="images/settings-ride.png" width="250" alt="Rad-Einstellungen">

Rad ist für den smarten Rollentrainer drinnen und das Fahrrad draußen mit dem GPS des Telefons. Seite, Karten und
Einstellungen funktionieren [wie die jeder Sportart](#alle-sportarten-funktionieren-gleich); dieses Kapitel ist, was nur
Rad hat.

**Eine Fahrt starten**: Die Startkarte bietet **Rollentrainer** oder **Draußen**.

- **Rollentrainer**: jeder smarte Bluetooth-Rollentrainer mit **FTMS** (Wahoo KICKR, Tacx, Elite, Saris und die meisten
  Rollentrainer seit 2019). Das Abzeichen sagt, ob er verbunden ist; steht dort **Trainer offline**, tritt ein paar
  Umdrehungen, um ihn aufzuwecken.
  - **Einfach fahren**: Du legst die Leistung (ERG-Modus) mit **− / +** fest, ab 50 W.
  - **Training**: Wähle eines aus der Liste unten.
- **Draußen**: eine Straßen- oder Gravelfahrt mit dem GPS des Telefons: **Einfach fahren**, oder ein **Distanz**- oder
  **Zeit**-Ziel.

**Trainings**: neun strukturierte Trainings und deine eigenen, gruppiert nach Intensität (Erholung, Ausdauer, Tempo,
Schwelle, HIIT) und gefiltert nach Art und Dauer.

- Die Ziele sind ein Anteil deiner **FTP**, der Leistung, die du etwa eine Stunde halten kannst. **TSS** sagt, wie hart
  eine Fahrt ist: Eine Stunde mit deiner FTP zählt 100.
- Tippe auf eines, um sein Profil zu sehen; fahre mit dem Finger darüber, um Watt, FTP-Anteil und Dauer jeder Stufe
  abzulesen.
- **Dauer der Fahrt**: Wähle in der Vorschau, wie viel Zeit du hast (20 bis 120 Minuten mit einem Tipp, 5 bis 240 mit
  **−** und **+**). Jedes Intervall wird um denselben Faktor länger oder kürzer, bei gleicher Leistung. **Original** geht
  zurück.
- **+ Hinzufügen** importiert auch eine Trainingsdatei: eine kleine JSON-Datei, die die Intervalle des Trainings
  auflistet, wann jedes beginnt und seine Leistung als Anteil deiner FTP.

<img src="images/ride-time.png" width="250" alt="Ein Training auf 45 Minuten eingestellt"> <img src="images/ride-levels.png" width="250" alt="Eine Stufe eines Trainings ablesen">

**Während einer Fahrt auf dem Rollentrainer**: Leistung, Trittfrequenz, Herzfrequenz, Geschwindigkeit und Distanz live,
ein Leistungsdiagramm, das aktuelle Intervall mit Countdown und die nächsten Schritte. Pieptöne kommen bei 2 s, 1 s und
jedem neuen Intervall. Im Training verschiebt **− / +** die FTP des ganzen Trainings. Die Fahrt pausiert, wenn der
Trainer die Verbindung verliert, und geht weiter, wenn er zurück ist. Die Trittfrequenz zeigt einen Strich, wenn weder
Trainer noch Sensor sie messen.

**Während einer Fahrt draußen**: Geschwindigkeit, Distanz, Zeit, Höhenmeter, Herzfrequenz und Leistung, die Strecke, wie
sie entsteht, und Splits alle 5 km (oder 5 mi). Sie pausiert von selbst, wenn du anhältst; **Pause** schaltet auch das GPS
aus, bis du weiterfährst.

**Nach der Fahrt**: ihre [Seite](#die-seite-eines-beendeten-trainings), bei einer Fahrt draußen mit Strecke und Splits.
Eine Rollentrainer-Fahrt wird als **TCX** geteilt, eine Fahrt draußen als **GPX**.

**Eine beendete Fahrt noch einmal fahren:** **Als Training speichern**, am Ende der Seite jeder Rollentrainer-Fahrt mit
Leistung, macht daraus ein Training. Du siehst die gefahrenen Leistungsstufen (ohne Pausen), als Anteile deiner heutigen
FTP. Gib ihm einen Namen und tippe auf **Speichern**, oder **Erst die Schritte ändern**, um es im Fahrt-Editor zu öffnen.
Es steht als erstes in der Trainingsliste.

<img src="images/ride-save.png" width="250" alt="Eine beendete Fahrt als Training speichern">

**Rad-Einstellungen** (Zahnrad oben im Tab Rad):

- **FTP**: deine funktionelle Schwellenleistung. Die Ziele jedes Trainings richten sich danach.
- **Leistungsschritt**: wie weit **+** und **−** gehen, auf dem Bildschirm und vom Controller (anfangs 10 W).
- **Körpergewicht**: für Geschwindigkeit, Distanz und Kalorien.
- **Meilen anzeigen**: drinnen und draußen.
- **Trainerfahrt auf dem Außendisplay**: **Leistung und nächste Stufe** oder **Trainingsstufen**
  ([Außendisplay](#widgets-und-das-außendisplay-des-galaxy-z-flip)).
- **Fahrten draußen**: **Auto-Pause, wenn du anhältst**, **Sprachansagen alle 5 km / 5 mi**, **Bildschirm während der
  Fahrt anlassen**.
- **Controller-Tasten: Trainer-Fahrten** und **Controller-Tasten: Outdoor-Fahrten**.
- **Deine Fahrten** und **Suchquellen**.

**Eine eigene Fahrt erstellen** (**Rad-Einstellungen › Fahrt erstellen**, oder **Fahrt bearbeiten** bei einem Training):

<img src="images/ride-editor.png" width="250" alt="Fahrt-Editor"> <img src="images/ride-editor-step.png" width="250" alt="Intervall-Schritt im Fahrt-Editor">

1. Gib ihr einen Namen. Eine neue Fahrt beginnt mit Aufwärmen, Intervallen und Ausfahren zum Ändern.
2. Füge Schritte hinzu: **Gleichmäßig** hält eine Leistung, **Intervalle** wiederholt einen harten und einen leichten
   Teil, **Rampe** steigt oder fällt Minute für Minute.
3. Tippe auf einen Schritt, um seine Zeiten und seine Leistung als Anteil deiner FTP festzulegen. Halte und zieh ihn, um
   ihn zu verschieben. **Duplizieren** und **Entfernen** stehen unten im Schritt.
4. **Fahrt speichern** stellt sie in die Trainingsliste.

<!-- compatible 10 -->
### Smarte Rollentrainer (Rad › Rollentrainer)

Braucht **Bluetooth FTMS** (Fitness Machine Service, Indoor-Bike) für Livedaten und
ERG-Modus. Die meisten Rollentrainer, die seit etwa 2020 verkauft werden, haben es,
manchmal erst nach einem Firmware-Update in der App des Herstellers.

| Gerät | Status | Hinweise |
| --- | --- | --- |
| Van Rysel D100 (erscheint als `VANRYSEL-HT`) | ✅ | Mit KinAttic ausprobiert. Verbindet sich nur mit einer App gleichzeitig und meldet keine Trittfrequenz; dafür brauchst du einen Trittfrequenzsensor |
| Wahoo KICKR, KICKR CORE, KICKR SNAP (aktuelle Firmware) | 🟡 | FTMS kam mit der Firmware; zuerst in der Wahoo-App aktualisieren |
| Elite Suito, Direto, Justo, Zumo | 🟡 | |
| Tacx NEO 2T / NEO 3M, Flux S, Flux 2 | 🟡 | Firmware in Tacx Utility aktualisieren, damit FTMS aktiv ist |
| Saris H3, JetBlack Victory, Zwift Hub, Van Rysel D500, Magene, Thinkrider | 🟡 | |
| Wattbike Atom (neuere Firmware) | 🟡 | |
| Rollentrainer, die nur ANT+ FE-C oder ein privates Bluetooth-Protokoll des Herstellers sprechen | ❌ | Ältere Modelle; ohne FTMS keine Verbindung |
