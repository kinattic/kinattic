# Plugin-API

Ein Plugin bringt KinAttic etwas Neues bei. Es gibt zwei Arten:

| Art | Was es ist | Beispiel |
| --- | --- | --- |
| **Sport** (eine Informationsquelle) | Beschreibt einen Sport und berechnet, wie viel Energie er braucht | [tennis.fittrack](../../plugins/examples/tennis.fittrack), und mit allem, was ein Sport messen kann, [soccer.fittrack](../../plugins/examples/soccer.fittrack) |
| **Gerät** (eine Datenquelle) | Beschreibt die Hardware, den Körperwert, den sie misst, und was dieser Wert mit der Energiebilanz macht | [thermometer.fittrack](../../plugins/examples/thermometer.fittrack), und mit eigenem Code [renpho-scale.fittrack](../../plugins/examples/renpho-scale.fittrack), [paired-sensor.fittrack](../../plugins/examples/paired-sensor.fittrack), für die Tasten eines Controllers [zwift-click.fittrack](../../plugins/examples/zwift-click.fittrack) und für eine Uhr [garmin-watch.fittrack](../../plugins/examples/garmin-watch.fittrack) |

Ein Plugin ist **eine einzige `.fittrack`-Datei**, die du in einem Texteditor schreiben kannst.
Sie enthält Beschreibungen und Formeln. Nur ein Gerät mit einem eigenen Bluetooth-Protokoll
braucht zusätzlich [Code](#code-für-das-eigene-protokoll-eines-geräts), der abgeschottet läuft: Er
kann mit diesem einen Gerät sprechen und mit nichts sonst. Kein Plugin erreicht also deine Daten,
das Netz oder das Telefon, und keines braucht eine Signatur. Den Rest macht die App: Sie zeichnet
die Karten und Formulare, erledigt das Bluetooth, verfolgt Einheiten, speichert die Ergebnisse und
aktualisiert deine Ziele.

**Inhalt:** [Was ein Plugin liefern muss](#was-ein-plugin-für-deine-ziele-liefern-muss) ·
[Was es auf den Bildschirmen ergänzt](#was-ein-plugin-auf-den-bildschirmen-ergänzt) · [Rollen und Pflichten](#was-jede-art-mitbringen-muss) · [Messgrößen](#messgrößen) · [Wie sie zusammenkommen](#wie-sportarten-und-geräte-zusammenkommen) · [Installieren](#ein-plugin-installieren) · [Die Datei](#die-datei) · [Sport](#sport-plugins) ·
[Live verfolgen](#einen-sport-live-verfolgen) · [Geräte](#geräte-plugins) · [Gerätecode](#code-für-das-eigene-protokoll-eines-geräts) · [Bänder und Uhren](#bänder-und-uhren) · [Controller](#controller-und-aktionen-der-sportarten) · [Seine Anleitung](#die-anleitung-die-ein-plugin-mitbringt) · [Formeln](#formeln) · [Prüfungen](#prüfungen) ·
[Grenzen](#grenzen) · [Eingebaute Plugins](#eingebaute-plugins-im-code)

Die Namen der Felder und die Beispiele sind auf Englisch, denn so stehen sie in der Datei.

## Was ein Plugin für deine Ziele liefern muss

So rechnet die App für jeden Tag:

```
Verbrauch = Ruheverbrauch x Alltagsfaktor      aus Körperprofil und Gewicht
          + aktive kcal jedes Trainings         <- SPORT-Plugins
          + Wirkung der Messwerte jedes Geräts  <- GERÄTE-Plugins
Bilanz    = gegessen - Verbrauch
kg/Woche  = mittlere Tagesbilanz x 7 / 7700
```

Die Bilanz steht auf Start und im Verlauf. `kg/Woche`, der Durchschnitt der letzten
14 Tage (3 oder mehr mit eingetragenem Essen), ist eine der zwei Quellen der Gewichtsprognose. Die
andere ist der Trend von 3 oder mehr Wiegungen über mindestens 7 Tage in den letzten 4 Wochen. Gibt es
beide, zählt die sicherere mehr.

Jede Art von Plugin schuldet der App also **eine Zahl**:

| | Ein Sport muss liefern | Ein Gerät muss liefern |
| --- | --- | --- |
| **Die Zahl** | `energy.activeKcal`: kcal, die **zusätzlich zum Ruheverbrauch** in der ganzen Einheit verbrannt werden | `effect.kcalPerDay`: kcal, die die Messwerte des Tages zum Verbrauch dieses **Tages** hinzufügen (oder, wenn negativ, abziehen) |
| **Darf nicht enthalten** | Den Ruheverbrauch. Den zählt die App schon, hier würde er doppelt zählen. Mit MET-Werten nimm `met - 1` | Den Normalfall. Ein Messwert von `normal` muss 0 ergeben |
| **Grenzen** | Von 0 bis 25 MET (`24 x kg x Stunden`) | Höchstens die Hälfte des Ruheverbrauchs des Tages, nach oben oder unten |
| **Außerdem nötig** | `countsAs`, damit die Einheit in der richtigen Wochensumme landet | `marker` mit `unit`, `min`, `max` und `normal`, damit falsche Messwerte verworfen werden |
| **Deine Einstellungen** | Können mit ihrem `key` in der Formel stehen | Können mit ihrem `key` in der Formel stehen |
| **Nachweis** | Ein oder mehrere `tests` mit den erwarteten kcal | Ein oder mehrere `tests` mit den erwarteten kcal |

**Die eine Ausnahme:** Ein Gerät, das etwas misst, was die Ziele schon lesen, kann es in
`marker.measurement` **(10)** nennen und `effect` weglassen. Die App nutzt den Messwert dann direkt:

| `measurement` | Einheit | Was es bewegt |
| --- | --- | --- |
| `BODY_WEIGHT` | kg | Fortschritt und Trend des Gewichtsziels, Ruheverbrauch, Kalorien von Sportarten. Das Gerät ist eine Waage, siehe unten |
| `RESTING_HEART_RATE` | bpm | Kalorien, die aus der Herzfrequenz berechnet werden |

Dateien für `api` 9 und älter nennen dieses Feld `metric`.

Ein Gerät mit `"measurement": "BODY_WEIGHT"` wird wie die eingebaute Waage behandelt: Es hat einen Platz auf
dem Tab **Wiegen**, behält die Gewichtskarten auf Start, und jeder Messwert zeigt den Hinweis **Wiegung gespeichert**.

**Was die App dem Plugin gibt**, damit du nie danach fragen musst:

| Wert | Für | Woher er kommt | Wenn er fehlt |
| --- | --- | --- | --- |
| `minutes` | Sport | Das Formular zum Eintragen oder die live verfolgte Zeit | Die Einheit lässt sich nicht speichern |
| `effort` | Sport | Das Formular zum Eintragen: leicht 0.75, mittel 1, hart 1.25 | Mittel |
| `weightKg` | beide | Neueste Wiegung (bei einem Gerät die neueste an diesem Tag) | Sport: 70 kg. Geräte: Es wird keine Wirkung gezählt |
| `heartRateAvg` | Sport | Im Formular getippt oder live gemessen, bpm | 0 |
| `distanceKm` | Sport | Das Formular, GPS oder ein Geschwindigkeitssensor | 0 |
| `heartRateKcal` | Sport | Aktive kcal aus der Herzfrequenzformel der App, für die mittlere Herzfrequenz und das Körperprofil | 0 |
| `restingKcalPerDay` | Geräte | Körperprofil und Gewicht (Mifflin-St Jeor) | Es wird keine Wirkung gezählt |
| `average`, `lowest`, `highest`, `latest`, `count` | Geräte | Die Messwerte dieses Tages | Keine Messwerte, keine Wirkung |
| `normal` | Geräte | Dein eigenes `marker.normal` | Pflicht |

## Was jede Art mitbringen muss

Jedes Plugin hat eine dieser Rollen, und die App verlangt, was die Rolle braucht. Die Zahl in Klammern ist die `api`-Version, die
ein Feld gebracht hat.

| Rolle | Was sie tut | Pflicht | Freiwillig |
| --- | --- | --- | --- |
| **Sport** | Zeichnet Trainings auf | `name`, `countsAs`, `energy`, `ui` mit Symbol und Farben, `prompt`, `guide` **(8)**, `tests` | `inputs`, `live` (Daten, die er annimmt, Ergebnisse, Pause), `plan` **(10)**, Karte auf Start, Tab, Einstellungen |
| **Messgerät** | Liefert Messwerte, und Trainings live Werte | `name`, `marker` mit einer `measurement` **(10)**, ein Weg hinein (`bluetooth`, `code` oder `manualEntry`), `effect` oder eine Messgröße, die die Ziele nutzen, `ui`, `prompt`, `guide` | Live-Werte aus seinem Code, Karte auf Start, Tab, Einstellungen |
| **Band oder Uhr** **(9)** | Übergibt Tage, Nächte und Trainings | `name`, `watch` mit den Schritten zum Koppeln, `code`, `ui`, `guide` | Live-Werte aus seinem Code, Einstellungen |
| **Controller** **(7)** | Hat Tasten für ein Training | `name`, `code` mit `controls`, `ui`, `guide` | Einstellungen |

Was niemand mitbringen muss, weil die App es für jedes Plugin macht: seine Seite, das Formular zum Eintragen, das Verfolgen live,
Karte und Route eines Sports, der `GPS` annimmt, die GPX-Datei einer Route, Diagramme, den Verlauf, **Gesammelte Daten**,
Sicherungen und das Teilen.

## Messgrößen

Jede Art von Wert hat in der App eine Kennung und eine Einheit, egal wer ihn misst. So verstehen sich ein Gerät und ein Sport,
ohne voneinander zu wissen.

- **Was die App kennt**, hat eine Kennung in Großbuchstaben: `HEART_RATE` (bpm), `POWER` (W), `CADENCE` (pro Minute), `SPEED`
  (km/h) und `STEPS` während eines Trainings, `BODY_WEIGHT` (kg) und `RESTING_HEART_RATE` (bpm) als Messwerte für die Ziele. Eine
  Uhr füllt [mehr davon](#bänder-und-uhren).
- **Alles andere** bekommt eine Kennung in Kleinbuchstaben mit Punkten, in `marker.measurement` **(10)**. Nimm die vereinbarte,
  wenn sie in dieser Tabelle steht, mit dieser Einheit. Sonst denk dir eine nach demselben Muster aus, etwa `grip.strength`.

| Kennung | Einheit |
| --- | --- |
| `body.temperature`, `skin.temperature` | °C |
| `blood.glucose`, `blood.ketones`, `blood.lactate` | mmol/L |
| `blood.pressure.systolic`, `blood.pressure.diastolic` | mmHg |
| `muscle.oxygen` | % |

Zwei Plugins mit derselben Kennung und Einheit messen dasselbe: Sie teilen sich einen Eintrag in **Gesammelte Daten** und eine
Linie in den Diagrammen, ein Sport, der die Kennung annimmt, bekommt den neuesten Messwert von beiden, und haben beide einen
`effect`, zählt für den Tag ihr Mittelwert, nicht die Summe.

## Wie Sportarten und Geräte zusammenkommen

Ein Sport und ein Gerät nennen einander nie. Jeder sagt, was er hat oder braucht, nach Messgröße, und die App ist die Vermittlung
dazwischen:

| Wann | Ein Gerät sagt | Ein Sport sagt | Was die App macht |
| --- | --- | --- | --- |
| **Live** | `gives` in seinem [Code](#code-für-das-eigene-protokoll-eines-geräts) | `accepts` in [`live`](#einen-sport-live-verfolgen) | Verbindet nur, was gebraucht wird, macht aus mehreren Geräten einen Wert und gibt ihn jede Sekunde an die Formeln |
| **Ein Messwert**, etwa eine Temperatur | `marker.measurement` | Dieselbe Kennung in `accepts` | Übergibt den neuesten der letzten 12 Stunden |
| **Danach**, wenn ein Band synchronisiert hat | [Was es gespeichert hat](#bänder-und-uhren): Herzschläge, Schritte, Tempo, Route | Dieselben `accepts` | Findet das Training über seine Zeit, füllt Fehlendes auf und berechnet die Kalorien einmal. Eine zweite Aufzeichnung kommt nie obendrauf |
| **Tasten** | `controls` in seinem Code | `controls` in `live` | Gibt die [Befehle](#controller-und-aktionen-der-sportarten) weiter, die das Training annimmt |

## Was ein Plugin auf den Bildschirmen ergänzt

Das Plugin sagt in seinem Block `ui`, **was** zu sehen ist, und die App zeichnet es. So passt jedes
Plugin zu Aussehen, Sprache und Textgröße der App und zum Außendisplay des Flip.

| Element | Feld | Nötig | Was du lieferst |
| --- | --- | --- | --- |
| Symbol | `ui.icon` oder `ui.iconPath` | **ja** | Einen Namen aus der Liste unten oder deine eigene Zeichnung |
| Farben | `ui.colors` | **ja** | Eine Farbe für das helle und eine für das dunkle Design, siehe [Farben](#farben) |
| Karte auf Start | `ui.homeCard` | nein | 1 bis 3 Zahlen und, wenn du willst, einen Fortschrittsbalken. Anfangs ausgeschaltet; ohne das Feld bietet die App eine einfache Karte an |
| Knopf in der unteren Leiste | `ui.tab` | nein | Eine Beschriftung von höchstens 12 Zeichen und bis zu 6 Zahlen für den oberen Teil der Seite |
| Einstellungen | `ui.settings` | nein | Bis zu 8 Fragen. Formeln können die Antworten nutzen |

<img src="images/plugin-home.png" width="200" alt="Karten auf Start"> <img src="images/plugin-tennis.png" width="200" alt="Tab und Seite von Tennis"> <img src="images/plugin-settings.png" width="200" alt="Einstellungen"> <img src="images/plugin-thermometer.png" width="200" alt="Seite des Thermometers">

Ungefragt bekommt jedes Plugin außerdem:

- **eine eigene Seite** mit seinen Zahlen, einem Knopf **Aktivität eintragen** oder **Messwert
  hinzufügen**, allem bisher Aufgezeichneten, der Kopplung für Bluetooth-Geräte und seinen
  Einstellungen hinter dem Zahnrad. Die Karte auf Start, der Knopf in der unteren Leiste und
  die **Einstellungen** öffnen sie.
- **einen Platz in der Liste der Karten auf Start**, wo man seine Karte einschaltet und an ihren
  Platz zieht. Jede Karte ist anfangs aus, ein Plugin zu installieren verändert also nie, wie
  jemandes Start aussieht. Lässt du `homeCard` weg, zeigt die Karte die letzten 7 Tage des Sports
  oder den neuesten Messwert des Geräts und die Werte von 7 und 30 Tagen.
- **Schalter in seinen Einstellungen** für seine Karte auf Start und seinen Knopf in der unteren
  Leiste. Dort sind schon acht Knöpfe, bitte also nur um einen Tab, wenn die Leute die Seite oft
  öffnen werden.
- **Sport:** eine große Startkarte auf Start, einen Platz in **Aktivität eintragen** und einen Knopf
  **Starten**, um ihn [live zu verfolgen](#einen-sport-live-verfolgen).

```
"ui": {
  "icon": "star",
  "colors": { "light": "#44700B", "dark": "#A3E635" },
  "homeCard": {
    "stats": [
      { "label": "This week", "value": "weekSessions", "unit": "x" },
      { "label": "Burnt", "value": "weekKcal", "unit": "kcal" }
    ],
    "progress": "weekSessions / weeklyGoal"
  },
  "tab": { "label": "Squash", "stats": [{ "label": "Last 30 days", "value": "monthSessions" }] },
  "settings": [
    { "key": "weeklyGoal", "label": "Sessions per week to aim for", "min": 1, "max": 14, "default": "2" }
  ]
}
```

**Symbole:** `bike`, `dumbbell`, `food`, `flame`, `scale`, `heart`, `bolt`, `moon`,
`steps`, `watch`, `clock`, `sparkle`, `run`, `route`, `star`. Für ein eigenes schreib
SVG-Pfaddaten in `iconPath`: ein Raster von 24 x 24, gezeichnet als 2 breite Linien, mit einem
Leerzeichen oder Komma zwischen allen Zahlen.

### Farben

Die App hat ein helles und ein dunkles Design, und man wählt eines oder überlässt es dem Telefon.
Jedes Plugin muss seine Farbe für beide mitbringen:

```
"colors": { "light": "#44700B", "dark": "#A3E635" }
```

| Feld | Nötig | Bedeutung |
| --- | --- | --- |
| `colors.light` | **ja** | Auf den weißen Karten (`#FFFFFF`) des hellen Designs |
| `colors.dark` | **ja** | Auf den fast schwarzen Karten (`#16161B`) des dunklen Designs |

Beide werden als `#RRGGBB` geschrieben. Die App nutzt sie für dein Symbol, die erste Zahl, den
Fortschrittsbalken, das Etikett und die Knöpfe und wählt für den Text auf einem Knopf Schwarz oder
Weiß.

- **Der Kontrast zur Karte muss mindestens 3 zu 1 sein** (WCAG 2), sonst wird das Plugin nicht
  installiert. Ab 4,5 zu 1 ist auch kleiner Text gut zu lesen; darunter gibt `checkPlugin` einen
  Hinweis aus.
- Eine Farbe passt selten für beide. Eine helle, die auf Schwarz leuchtet, ist auf Weiß zu blass:
  Nimm für `light` denselben Farbton, aber dunkler. Weiß, Schwarz oder die Farbe der Karten können
  nicht in beiden bestehen.
- `colors` braucht `"api": 3`.

Das sind die Farbpaare der App selbst, falls dein Plugin zu einem ihrer Bereiche passen soll:

| Benutzt für | `light` | `dark` |
| --- | --- | --- |
| Die App selbst | `#2B5BE0` | `#4F7CFF` |
| Aktivitäten, Verbrauch | `#B83E14` | `#FF6B3D` |
| Radfahren | `#4350DB` | `#5B6CFF` |
| Kraft | `#C8234F` | `#FF4D7E` |
| Essen | `#0B7541` | `#2FD27A` |
| Gewicht | `#0A6C8C` | `#3CC8F0` |
| Hinweise | `#875900` | `#FFC145` |
| Assistent | `#7436D1` | `#B07CFF` |
| Band und Uhr | `#9B1FB0` | `#E879F9` |
| Laufen | `#44700B` | `#A3E635` |

**Plugins aus der Zeit vor API 3** nannten eine einzige Farbe, etwa `"color": "lime"`. Schon
installierte funktionieren weiter, mit dem Farbpaar der App für diesen Namen, und kommen aus einer
Sicherung zurück. Um so eine Datei wieder zu installieren oder zu teilen, ersetze `color` durch
`colors`, setze `"api": 3` und erhöhe `version`.

### Zahlen und Einstellungen

**Zahlen** (`stats`) haben ein `label`, eine [Formel](#formeln) als `value` und, wenn du willst,
`unit` und `decimals` (0 bis 3). `progress` ist eine Formel von 0 bis 1. Beide können deine
Einstellungen nutzen und dazu:

| Sport | Bedeutung |
| --- | --- |
| `todayMinutes`, `todayKcal` | Heute |
| `weekSessions`, `weekMinutes`, `weekKcal` | Die letzten 7 Tage |
| `monthSessions`, `monthMinutes`, `monthKcal` | Die letzten 30 Tage |
| `totalSessions` | Insgesamt |
| `lastMinutes`, `lastKcal`, `daysSinceLast` | Die neueste Einheit |

| Geräte | Bedeutung |
| --- | --- |
| `latest`, `hoursSinceLatest` | Der neueste Messwert |
| `todayAverage`, `todayLowest`, `todayHighest`, `todayCount` | Die Messwerte von heute |
| `weekAverage`, `monthAverage` | Die letzten 7 und 30 Tage |
| `todayKcal` | Die Wirkung auf den heutigen Verbrauch |
| `normal` | Dein `marker.normal` |

Eine Zahl, die es noch nicht gibt, etwa `latest` vor dem ersten Messwert, erscheint als Strich.

**Einstellungen** werden wie die [Fragen eines Sports](#sport-plugins) geschrieben, als Auswahl oder
Zahl. Der Unterschied: Eine Frage kommt jedes Mal, eine Einstellung nur einmal. Das Thermometer
nutzt eine für die Temperatur, ab der Fieber beginnt. Ändert sich eine Einstellung, wird die Wirkung
eines Geräts auch für vergangene Tage neu berechnet, während eingetragene Einheiten ihre Kalorien
behalten.

## Was ein Plugin dem KI-Assistenten erzählt

Im Tab Assistent wählt man, welche Informationen mit einer Anfrage an die KI gehen. Jedes installierte
Plugin ist ein Eintrag in dieser Auswahl und **anfangs ausgeschaltet**: Nichts, was es aufgezeichnet
hat, wird gesendet, bis man es hinzufügt.

Das Plugin liefert `prompt`:

| Feld | Nötig | Was du lieferst |
| --- | --- | --- |
| `prompt.label` | **ja** | Der Name in der Liste, bis zu 40 Zeichen, auch übersetzt |
| `prompt.about` | **ja** | Was die Daten sind und was sie für einen Plan bedeuten, für die KI: auf Englisch, eine Zeile, 20 bis 300 Zeichen |
| `prompt.stats` | nein | Bis zu 6 Zahlen, geschrieben wie die der [Bildschirme](#was-ein-plugin-auf-den-bildschirmen-ergänzt), mit denselben Werten |

```
"prompt": {
  "label": "Squash sessions",
  "about": "Squash the person played. It is hard interval work for the legs, so plan leg training around it.",
  "stats": [{ "label": "Sessions in 7 days", "value": "weekSessions" }]
}
```

Die Daten selbst fügt die App hinzu:

- **Sport:** jede Einheit der letzten 4 Wochen (höchstens 20) mit Datum, Minuten, kcal,
  Herzfrequenz, Anstrengung und den Antworten auf deine Fragen.
- **Geräte:** der mittlere, niedrigste und höchste Messwert jedes der letzten 14 Tage, mit der
  Einheit und deinem `normal`.

Beim Beispiel Tennis bekommt die KI das hier:

```
Tennis: Tennis the person played, logged by hand. Singles is hard interval work ...
Sessions in 7 days 2, Weekly goal 2 sessions, Active energy in 7 days 910 kcal
Sessions in the last 4 weeks: 4
- 2026-12-16 75 min, 303 kcal, effort moderate, How you played: Doubles, Breaks: 0 min
```

Ein Plugin, das nichts aufgezeichnet hat, sendet nichts. Kein Eintrag ist länger als 4.000 Zeichen
(etwa 1.000 Tokens), denn jedes Token zählt für die KI-Limits.

**Eingebaute Kotlin-Plugins** überschreiben `SourcePlugin.promptInfo` und geben beliebig viele
`PromptInfo` zurück, jede mit einem festen `key`, übersetztem `title` und `description` und einer
Funktion, die den Text schreibt. `PromptTexts` in `insights` hat die üblichen, etwa die Trainings
eines Plugins.

## Ein Plugin installieren

1. Bring die `.fittrack`-Datei aufs Telefon (WhatsApp, Mail, ein Download).
2. Tippe sie an, oder öffne **Zahnrad auf Start › Plugins › Plugin installieren**.
3. Die App führt die [Prüfungen](#prüfungen) durch. Sie probiert das Plugin dabei aus, das kann
   einige Sekunden dauern, und ein Balken zeigt, welche Prüfung läuft. Werden alle bestanden, siehst
   du, was das Plugin macht, und einen Knopf **Installieren**. Schlägt eine fehl, siehst du, welche
   und warum, und nichts wird installiert.
4. Ist es installiert, führt **Öffnen** zur Seite des Plugins, mit **Schließen** bleibst du, wo du bist.

<img src="images/plugin-install.png" width="200" alt="Prüfungen bestanden"> <img src="images/plugin-refused.png" width="200" alt="Prüfungen nicht bestanden">

Danach:

- Sein Knopf in der unteren Leiste erscheint, falls es einen hat. Seine Karte auf Start wartet in der
  Liste **Karten auf Start**, bis man sie einschaltet.
- Ein **Sport** steht in **Aktivität eintragen** auf Start, mit seinen eigenen Fragen. Er
  ersetzt einen eingebauten Sport mit demselben Namen.
- Ein **Gerät** zum Koppeln steht unter **Einstellungen › Gerät koppeln** und danach unter **Einstellungen › Geräte**, wo eines
  mit getippten Messwerten von Anfang an steht. Auf seiner Seite fügt man Messwerte hinzu oder löscht sie.
- Alles, was das Plugin gespeichert hat, bekommt von selbst eine Seite **Gesammelte Daten**: Öffne
  **Einstellungen › Alle Daten** und tippe auf seinen Namen. In der Datei ist dafür nichts
  nötig.

Installierte Plugins lassen sich unter **Plugins** ausschalten, teilen und löschen, und
Sicherungen enthalten sie mit ihrer Version. Ein Plugin, das diese Version der App nicht nutzen kann,
wird beim Wiederherstellen ausgelassen und im Bericht genannt. Einheiten behalten die Kalorien, mit
denen sie eingetragen wurden, egal was mit dem Plugin passiert. Auch Messwerte von Geräten bleiben,
aber ihre Wirkung wird jedes Mal neu berechnet: Schaltest du ein Plugin aus, bleibt sie, löschst du
es, fällt sie weg, bis du es wieder installierst.

## Die Datei

Die Hülle ist dieselbe wie bei [Inhaltspaketen](content-packs.md#die-datei):

| Feld | Nötig | Bedeutung |
| --- | --- | --- |
| `format`, `formatVersion` | ja | `fittrack-pack` und `1` |
| `id` | ja | Kleinbuchstaben, Ziffern, `.`, `-`, `_`. Ändere sie nie: Die gespeicherten Daten gehören zu ihr |
| `version` | nein (1) | Erhöhe sie bei jeder Änderung. Ältere Versionen werden abgelehnt |
| `name`, `description`, `author` | ja | Stehen vor dem Installieren |
| `attribution`, `license`, `licenseUrl` | nein | Sag, woher deine Zahlen stammen |
| `content` | ja | `{ "sports": [ einer ] }` oder `{ "devices": [ eines ] }`, sonst nichts |
| `translations` | nein | Spanisch (`es-419`) und Deutsch (`de`) für jeden Text in der Datei |

Innerhalb des Plugins ist ein Feld, das die App nicht kennt, ein Fehler. So fallen Tippfehler auf.

## Sport-Plugins

Eine vollständige Datei, die sich installieren lässt:

```json
{
  "format": "fittrack-pack",
  "formatVersion": 1,
  "id": "my-squash",
  "version": 1,
  "name": "Squash",
  "description": "Squash, friendly or as a match.",
  "author": "Your name",
  "content": {
    "sports": [
      {
        "api": 10,
        "name": "Squash",
        "countsAs": "OTHER",
        "inputs": [
          {
            "key": "met",
            "label": "How you played",
            "options": [
              { "id": "friendly", "label": "Friendly", "value": 7.3 },
              { "id": "match", "label": "Match", "value": 12 }
            ],
            "default": "friendly"
          }
        ],
        "energy": { "activeKcal": "(met * effort - 1) * weightKg * minutes / 60" },
        "ui": {
          "icon": "bolt",
          "colors": { "light": "#875900", "dark": "#FFC145" },
          "homeCard": { "stats": [{ "label": "This week", "value": "weekKcal", "unit": "kcal" }] }
        },
        "guide": {
          "en": [
            "This plugin tracks squash, friendly or as a match. Tap **Start**, say how you play, and tap **Finish** at the end.",
            "Calories come from your weight, the effort and the time."
          ]
        },
        "prompt": {
          "label": "Squash sessions",
          "about": "Squash the person played. It is hard interval work for the legs, so plan leg training around it.",
          "stats": [{ "label": "Sessions in 7 days", "value": "weekSessions" }]
        },
        "tests": [
          { "minutes": 60, "weightKg": 70, "expectKcal": 441 },
          { "minutes": 30, "weightKg": 70, "inputs": { "met": "match" }, "expectKcal": 385 }
        ]
      }
    ]
  }
}
```

| Feld | Nötig | Bedeutung |
| --- | --- | --- |
| `api` | ja | `3`, die Version, die `colors` gebracht hat, `4` für alles, was unten mit **(4)** markiert ist, `5` für alles mit **(5)**, `6` für alles mit **(6)**, `8` für alles mit **(8)** oder `10` für alles mit **(10)**. Nimm `10` für ein neues Plugin. Eine App, die dafür zu alt ist, sagt das |
| `name` | ja | Der Sport |
| `countsAs` | ja | `RUNNING`, `CYCLING`, `WALKING`, `STRENGTH`, `SWIMMING`, `HIKING` oder `OTHER` |
| `inputs` | nein | Bis zu 8 Fragen zusätzlich zu Dauer, Anstrengung und Herzfrequenz |
| `energy.activeKcal` | ja | [Formel](#formeln) für kcal zusätzlich zum Ruheverbrauch. Kann `minutes`, `effort`, `weightKg`, `heartRateAvg`, `heartRateKcal`, `distanceKm` und den `key` jeder Frage nutzen |
| `live` | nein | [Welche Daten er beim Spielen annimmt und was er berechnet](#einen-sport-live-verfolgen) |
| `plan` **(10)** | nein | [Lässt den KI-Assistenten ihn einplanen](#einen-sport-in-pläne-aufnehmen) |
| `ui` | ja | [Symbol, Farben, Karte auf Start, Tab und Einstellungen](#was-ein-plugin-auf-den-bildschirmen-ergänzt) |
| `prompt` | ja | [Was der KI-Assistent bekommt](#was-ein-plugin-dem-ki-assistenten-erzählt), wenn man es anhängt |
| `guide` **(8)** | ab `api` 8 | [Sein Teil des Handbuchs](#die-anleitung-die-ein-plugin-mitbringt) |
| `tests` | ja | Einheiten und die kcal, die sie ergeben müssen, auf 1 genau |

Eine **Frage** (`inputs`) hat einen `key` (ihr Name in der Formel), ein `label`, einen `default` und
eines davon:

- `options`: eine Auswahl. Jede Möglichkeit hat eine `id`, ein `label` und die Zahl (`value`), die
  die Formel bekommt. `default` ist eine `id`.
- `min` und `max`, dazu `unit`, wenn du willst: eine Zahl zum Tippen. `default` ist eine Zahl in
  Anführungszeichen, etwa `"0"`.

`"live": false` lässt eine Frage weg, wenn eine Einheit live verfolgt wird, für Dinge, die man erst
danach weiß, etwa Pausen. Dann gilt der `default`. `"logged": false` **(4)** lässt sie in **Aktivität
eintragen** weg, für Dinge, die nur live zählen, etwa wo das Telefon ist.

Ein **Test** hat `minutes`, `weightKg` und `expectKcal`, und bei Bedarf `effort`
(`LIGHT`, `MODERATE`, `HARD`), `inputs`, `settings`, `heartRateAvg`, `heartRateKcal` und `distanceKm`.

**Um einer Herzfrequenz zu folgen**, nimm `if(heartRateKcal > 0, heartRateKcal, <deine Formel>)`, wie
im Beispiel Tennis. MET-Werte für Hunderte von Sportarten stehen im
[Compendium of Physical Activities](https://pacompendium.com/).

## Einen Sport in Pläne aufnehmen

Mit `plan` **(10)** kann der KI-Assistent deinen Sport in seine Pläne aufnehmen, neben Fahrten, Läufen und Krafttraining:

```
"plan": {
  "about": "Tennis on a court. Singles is hard interval work for legs, shoulders and endurance; doubles and practice are lighter.",
  "minutes": 60
}
```

| Feld | Nötig | Bedeutung |
| --- | --- | --- |
| `about` | ja | Eine Zeile für die KI, 20 bis 300 Zeichen auf Englisch: was er trainiert, wie hart er ist, wovon man ihn trennen sollte |
| `minutes` | nein (60) | Wie lang eine übliche Einheit ist, von 5 bis 600 |

Der Assistent bekommt auch deine Fragen mit ihren Antworten zur Auswahl und beantwortet sie für jeden Tag. Im Plan öffnet
**Starten** die Seite des Sports mit den ausgefüllten Antworten, und **Als erledigt eintragen** speichert die Einheit mit den Kalorien
deiner Formel. Kommt ein Plan bei jemandem ohne das Plugin an, steht der Eintrag trotzdem da, nur ohne die Knöpfe.

## Einen Sport live verfolgen

Jeder Sport hat einen Knopf **Starten**. Die App misst die Zeit, läuft bei ausgeschaltetem
Bildschirm weiter, übersteht, dass man sie schließt, und speichert die Einheit mit ihren Kalorien. Ein
Sport ohne Block `live` nimmt eine Herzfrequenz an und wendet seine Formel `activeKcal` auf die
bisherige Einheit an.

Mit einem Block `live` sagt ein Sport, **welche Daten er annimmt** und **was er zurückgibt**:

```
verbundene Geräte -> App: ein Wert je Datenart -> deine Formeln, jede Sekunde
Verlauf, Ziele, Bildschirm <- App: Summen, Grenzen <- Kalorien und Ergebnisse
```

```
"live": {
  "accepts": ["HEART_RATE"],
  "kcalPerMinute": "if(heartRateKcalPerMinute > 0, heartRateKcalPerMinute, (met * effort - 1) * weightKg / 60)",
  "results": [
    { "key": "hardMinutes", "label": "Hard minutes", "value": "heartRate >= hardFrom", "total": "sum", "unit": "min" }
  ],
  "stats": [{ "label": "Highest", "value": "heartRateMax", "unit": "bpm" }],
  "tests": [
    { "minutes": 60, "weightKg": 70, "expectKcal": 490, "expect": { "hardMinutes": 0 } }
  ]
}
```

| Feld | Nötig | Bedeutung |
| --- | --- | --- |
| `accepts` | nein (`HEART_RATE`) | Die Datenarten, die er nutzen kann, siehe unten. Alles andere wird weder weitergegeben noch mit der Einheit gespeichert |
| `controls` **(8)** | nein | [Befehle](#controller-und-aktionen-der-sportarten) eines Controllers, die er annimmt: `PAUSE` |
| `phone` **(5)** | nein | Wann die Sensoren des Telefons mitmachen, siehe [Ohne das Telefon](#ohne-das-telefon) |
| `values` **(4)** | nein | Bis zu 32 benannte Zwischenschritte, `{ "key": ..., "value": Formel }`, die jede Sekunde der Reihe nach berechnet werden. Spätere und alle anderen Live-Formeln können sie nutzen |
| `speedKmh` **(4)** | nein | Formel für die Geschwindigkeit, wie dein Sport sie sieht, etwa ohne GPS-Rauschen oder aus Schritten. Die App zählt daraus die Distanz zusammen und behält sie für die Diagramme. Braucht `GPS` oder `SPEED` |
| `kcalPerMinute` | nein | Formel für kcal zusätzlich zum Ruheverbrauch, pro Minute, in diesem Moment. Die App zählt sie zusammen. Eine einzelne Sekunde darf für einen Sprint bis zum 4-Fachen von 25 MET gehen, die bisherige Einheit aber nie über 25 MET. Ohne das Feld gilt `activeKcal` |
| `results` | nein | Bis zu 6 Dinge, oder 24 **(4)**, die jede Sekunde berechnet und mit der Einheit gespeichert werden, auf ihrer Seite und in der Liste der Einheiten stehen und an den KI-Assistenten gehen |
| `stats` | nein | Bis zu 4 weitere Zahlen für den Live-Bildschirm |
| `tests` | mit `kcalPerMinute` oder `results` | Abschnitte mit gleichbleibenden Daten und was dabei herauskommen muss |

**Was er annehmen kann**, und welche Namen die Formeln bekommen:

| In `accepts` | Namen | Kommt von |
| --- | --- | --- |
| `HEART_RATE` | `heartRate` (bpm), `heartRateKcalPerMinute` (aus der Herzfrequenzformel der App, braucht das Körperprofil) | Gurte, Uhren, die sie übertragen, Geräte-Plugins mit [Code](#code-für-das-eigene-protokoll-eines-geräts) |
| `POWER` | `power` (W) | Powermeter, Geräte-Plugins |
| `CADENCE` | `cadence` (pro Minute) | Trittfrequenzsensoren, Powermeter, Geräte-Plugins |
| `SPEED` | `speedKmh`, `distanceKm` | Geschwindigkeitssensoren, Geräte-Plugins |
| `GPS` | `speedKmh`, `distanceKm` | Das Telefon, das beim Start der Einheit nach dem Standort fragt, oder ein Band **(5)** |
| `ACCELERATION` **(4)** | `acceleration` (m/s², unter 0 beim Abbremsen), `speedMeasured` (1, solange etwas die Geschwindigkeit misst, damit sich Stillstand von fehlendem GPS unterscheiden lässt) | Berechnet aus der Geschwindigkeit von `GPS` oder `SPEED`; eines davon muss ebenfalls angenommen werden |
| `STEPS` **(4)** | `stepsPerMinute` (über die letzten 8 Sekunden), `steps` (bisher) | Der Schrittzähler des Telefons, das beim Start der Einheit um die Erlaubnis für körperliche Aktivität bittet, oder ein Band **(5)** |
| Eine [Messgröße](#messgrößen) eines Geräte-Plugins, etwa `body.temperature` **(10)** | Die Kennung als ein Wort: `bodyTemperature` | Sein neuester Messwert der letzten 12 Stunden |

Eine ältere Datei nennt stattdessen den `marker.key` des Geräts, und das geht nur mit diesem Gerät.

Formeln können außerdem `minutes` (bisher), `effort`, `weightKg`, `restingKcalPerMinute`, deine Fragen
und deine Einstellungen nutzen. Daten, die gerade niemand misst, sind **0**, schreib also
`if(heartRate > 0, ..., ...)`. `stats` können all das nutzen, dazu deine Ergebnisse mit ihrem `key`,
`kcal`, `heartRateAvg` und `heartRateMax`, und zeigen bei fehlenden Daten einen Strich.

**Mehrere Geräte für dieselben Daten** werden zu einem Wert, bevor deine Formel ihn sieht, auch in
den eigenen Aktivitäten der App:

- Zwei, die auf 10 % übereinstimmen: der Mittelwert.
- Zwei, die es nicht tun: der, der näher am Wert kurz davor liegt, denn ein verrutschter Gurt springt.
- Drei oder mehr: der mittlere.
- Ein Gerät, das 5 Sekunden still war, zählt nicht. Ein Band, das seltener meldet, bekommt länger.
- Die Herzfrequenz eines Bands zählt nur, solange kein Gurt eine hat.
- Mit `GPS` und `SPEED` führt ein Geschwindigkeitssensor auch die Distanz weiter, wenn GPS ausfällt.

Was jedes Gerät gemessen hat, wird für sich gespeichert.

**Sportarten und Geräte nennen einander nie.** Eine Sportart sagt, was sie annimmt (`accepts`), ein Gerät,
was es liefert (`gives`), und die App bringt beide zusammen. Während einer Einheit werden nur Geräte
verbunden und gefragt, die etwas messen, das die Sportart annimmt. Eine Sportart ohne `HEART_RATE` lässt
ein Band sie also nie messen.

**Herzfrequenz im Nachhinein.** Wurde eine Einheit mit dem Telefon verfolgt und deckt die Herzfrequenz
eines Bands mindestens 80 % davon ab, wendet die App deine Formeln nach der Synchronisierung des Bands
noch einmal an, mit seiner Herzfrequenz dort, wo kein Gurt gemessen hat. Dafür muss `HEART_RATE` in
`accepts` stehen. Das aktualisiert die Kalorien und die mittlere und höchste Herzfrequenz; deine
anderen Ergebnisse bleiben. Ein Eintrag über **Aktivität eintragen** bekommt dasselbe schon ab der
Hälfte der Zeit, über `heartRateKcal` in `activeKcal`. Du musst dafür nichts tun.

#### Ohne das Telefon

Bei vielen Sportarten trägt niemand das Telefon bei sich. `phone` **(5)** sagt, wann doch:

```json
"phone": { "gps": "phone == 1", "steps": "phone > 0" }
```

Beides sind Formeln mit deinen Fragen und Einstellungen; hier ist `phone` eine Frage danach, wo es ist.
Ergibt `gps` 0, bleibt das GPS des Telefons aus und die App fragt nicht nach dem Standort; dasselbe gilt
für `steps` und den Schrittzähler. Ohne das Feld nutzt ein Sport, der sie annimmt, immer die des
Telefons.

Sind beide aus, kommen `GPS` und `STEPS` von einem Band, das mit KinAttic verbunden ist:

- Solange es in Reichweite ist, kommen `steps` und `stepsPerMinute` live, so wie das Band sie zählt. Eine
  Live-Geschwindigkeit gibt es nicht.
- Sobald es synchronisiert ist, geht die App die Einheit noch einmal durch, Sekunde für Sekunde, mit
  allem, was das Band aufgezeichnet hat: der Geschwindigkeit aus dem GPS eines Trainings auf dem Band
  oder den Schritten, die es jede Minute speichert, und seiner Herzfrequenz. Deine Formeln berechnen
  Kalorien und Ergebnisse dann neu, und die gespeicherte Einheit wird aktualisiert.

Du musst dafür nichts tun, solange deine Formeln mit fehlenden Daten zurechtkommen: Prüfe
`speedMeasured` und weiche auf Schritte aus, wie in [soccer.fittrack](../../plugins/examples/soccer.fittrack).

**Ein Ergebnis** hat `key`, `label`, `value` (Formel), `unit`, `decimals` und ein
`total`: `sum` (der Wert gilt pro Minute; ein Test wie `heartRate >= 150` ergibt zusammengezählt
Minuten), `average`, `highest` oder `latest`. Neu in **(4)**:

- `count`: wie oft der Wert von 0 zu etwas anderem wurde, etwa Sprints mit `speedKmh >= 25.2`.
- `changes`: wie oft er zu einem anderen Wert wurde, etwa Tempowechsel mit einer Geschwindigkeitszone von 0 bis 5.
- `minSeconds` (1 bis 60): wie lange ein Wert anhalten muss, um für diese beiden zu zählen, damit ein Flackern nicht zählt.
- `on`: eine Formel; das Ergebnis überspringt jede Sekunde, in der sie 0 ist, und entfällt, wenn es keine anderen gab.
  Mit `"on": "heartRate > 0"` bekommt niemand „0 intensive Minuten“, nur weil kein Gurt getragen wurde.
- `group`: eine Überschrift. Die erste Gruppe ist die Zusammenfassung in der Liste der Einheiten und für den KI-Assistenten; die
  Seite der Einheit zeigt alle.
- Die Formel kann `kcalPerMinute` nutzen, etwa um die Energie nach Phasen aufzuteilen: `(zone == 1) * kcalPerMinute` mit `sum`.

**Ein Live-Test** hat `minutes`, `weightKg`, `expectKcal`, und bei Bedarf `data`
(etwa `{ "HEART_RATE": 155 }`; für `GPS` eine Geschwindigkeit in km/h), `expect` (Schlüssel und Summen der
Ergebnisse), `effort`, `inputs` und `settings`. Statt gleichbleibender `data` gibt `pattern` **(4)** Abschnitte an, die sich
wiederholen, bis die Zeit um ist: `[{ "seconds": 20, "data": { "GPS": 5 } }, { "seconds": 5, "data": { "GPS": 27 } }]`. Kalorien
aus der Herzfrequenz werden für einen 40-jährigen Mann von 1,75 m berechnet. Ergebnisse dürfen um 0,5 % abweichen, weil die App
Sekunde für Sekunde rechnet.

## Geräte-Plugins

Eine vollständige Datei, die sich installieren lässt, für eine Waage, deren Messwerte getippt werden oder
vom Standard-Bluetooth-Dienst Weight Scale kommen:

```json
{
  "format": "fittrack-pack",
  "formatVersion": 1,
  "id": "my-scale",
  "version": 1,
  "name": "Standard Bluetooth scale",
  "description": "Weigh-ins from a scale with the Bluetooth Weight Scale service.",
  "author": "Your name",
  "content": {
    "devices": [
      {
        "api": 10,
        "name": "Standard Bluetooth scale",
        "models": ["Scales with the Weight Scale service (0x181D)"],
        "marker": { "key": "weight", "name": "Weight", "unit": "kg", "min": 20, "max": 300, "normal": 70, "decimals": 1, "measurement": "BODY_WEIGHT" },
        "bluetooth": {
          "service": "181D",
          "characteristic": "2A9D",
          "mode": "indicate",
          "fields": {
            "flags": { "offset": 0, "type": "uint8" },
            "raw": { "offset": 1, "type": "uint16" }
          },
          "value": "if(bit(flags, 0), raw * 0.01 * 0.45359237, raw * 0.005)",
          "tests": [{ "hex": "00 80 3E", "expect": 80 }]
        },
        "ui": { "icon": "scale", "colors": { "light": "#0A6C8C", "dark": "#3CC8F0" } },
        "guide": {
          "en": [
            "This plugin saves your weight from a scale with the Bluetooth Weight Scale service, or typed in.",
            "Tap **Pair a device** once. After that, open KinAttic and step on the scale."
          ]
        },
        "prompt": { "label": "Scale weigh-ins", "about": "Body weight from the person's scale. Use the trend over days, not single readings." }
      }
    ]
  }
}
```

| Feld | Nötig | Bedeutung |
| --- | --- | --- |
| `api` | ja | `3`, die Version, die `colors` gebracht hat, `6` für alles, was unten mit **(6)** markiert ist, `7` für alles mit **(7)**, `8` für alles mit **(8)**, `9` für alles mit **(9)**, `10` für alles mit **(10)**, `11` für alles mit **(11)**, `12` für alles mit **(12)**, `13` für alles mit **(13)**, `14` für alles mit **(14)**, `15` für alles mit **(15)** oder `16` für alles mit **(16)**. Nimm `16` für ein neues Plugin |
| `name`, `models` | `name` | Das Gerät, und welche Modelle funktionieren |
| `marker` | ja, außer bei einem Controller **(7)** oder einer Uhr **(9)** | Was es misst, siehe unten. Ein Gerät, dessen Code `controls` hat, kommt ohne aus und hat dann weder `effect` und `prompt` noch eine Karte auf Start oder einen Tab |
| `bluetooth` | eines davon | Wie es über Bluetooth gelesen wird |
| `manualEntry` | eines davon | Mit `true` (dem Standard) lassen sich Messwerte tippen |
| `code` | statt `bluetooth` | [Code für sein eigenes Protokoll](#code-für-das-eigene-protokoll-eines-geräts) |
| `watch` **(9)** | nein | Macht daraus ein [Band oder eine Uhr](#bänder-und-uhren), die Tage, Nächte und Trainings übergibt |
| `effect` | ja, außer `marker.measurement` ist eine, die die Ziele nutzen, oder sein Code liefert live Herzfrequenz oder Leistung | Was die Messwerte mit dem Verbrauch des Tages machen |
| `ui` | ja | [Symbol, Farben, Karte auf Start, Tab und Einstellungen](#was-ein-plugin-auf-den-bildschirmen-ergänzt) |
| `prompt` | mit einem `marker` | [Was der KI-Assistent bekommt](#was-ein-plugin-dem-ki-assistenten-erzählt), wenn man es anhängt |
| `guide` **(8)** | ab `api` 8 | [Sein Teil des Handbuchs](#die-anleitung-die-ein-plugin-mitbringt) |

**`marker`**: `key`, `name`, `unit`, `min` und `max` (Messwerte außerhalb werden verworfen),
`normal`, `decimals` (0 bis 3) und `measurement` **(10)**, [die Kennung, die jedes Plugin](#messgrößen) für dasselbe nutzt.
Ab `api` 10 ist sie nötig.

**`effect`**:

- `kcalPerDay`: eine [Formel](#formeln) für die kcal, die zum Verbrauch dieses Tages hinzukommen.
  Sie kann `average`, `lowest`, `highest`, `latest`, `count`, `normal`,
  `weightKg` und `restingKcalPerDay` nutzen, außerdem deine Einstellungen.
- `explanation`: ein Satz für die Person, der bei den Messwerten steht.
- `tests`: `readings`, `restingKcalPerDay`, `weightKg` (70, wenn es fehlt),
  `settings` und `expectKcal`.

Aus dem Beispiel Thermometer, wo jedes Grad Fieber 10 % zum Ruheverbrauch hinzufügt.
`feverFrom` ist eine seiner Einstellungen:

```
"kcalPerDay": "restingKcalPerDay * clamp((average - feverFrom) * 0.10, 0, 0.40)"
```

**`bluetooth`**: für Geräte, die Messwerte in einer GATT-Characteristic senden.

| Feld | Bedeutung |
| --- | --- |
| `service`, `characteristic` | 4 Hexziffern für die Standardkennungen oder die volle UUID. Das Gerät muss den Dienst bekannt geben |
| `mode` | `notify` (Standard) oder `indicate` |
| `fields` | Die Teile eines Pakets: `offset` in Bytes, `type` und bei Bedarf `"bigEndian": true` |
| `value` | Formel, die aus den Feldern einen Messwert in der Einheit des `marker` macht |
| `accept` | Freiwillige Formel. Ein Paket wird ignoriert, wenn sie 0 ergibt, etwa bis ein Messwert stabil ist |
| `tests` | Pakete in `hex` und der Messwert, der herauskommen soll (`expect`), oder `null` für ein Paket, das ignoriert wird |

Feldtypen: `uint8`, `int8`, `uint16`, `int16`, `uint32`, `int32`, `float32`,
und `medfloat32` und `medfloat16` für die FLOAT- und SFLOAT-Zahlen der üblichen
Gesundheitsgeräte (IEEE 11073). Ein Paket, das für seine Felder zu kurz ist, wird ignoriert.

Die App verbindet sich, solange sie offen ist, und behält höchstens einen Messwert alle 30
Sekunden.

## Code für das eigene Protokoll eines Geräts

Viele Geräte senden nicht einfach ihren Messwert. Sie wollen auf ihre eigene Art gekoppelt werden,
Fragen beantworten oder verschlüsseln. Für solche tritt `code` an die Stelle von
`bluetooth`. Er enthält ein kleines JavaScript-Programm, das das Gespräch führt und **das Erfahrene
in Daten übersetzt, die jedes Plugin versteht**:

- `device.reading(value)`: ein Messwert deines `marker`. Er wird gespeichert und zählt über
  `effect` oder `marker.measurement`, und Sportarten können ihn über seinen Schlüssel annehmen.
- `device.sensor(name, value)`: ein Live-Wert von `HEART_RATE`, `POWER`, `CADENCE` oder
  `SPEED`, oder `STEPS` **(6)**, die bisherige Tagessumme des Geräts. Er geht an jedes Training, das ihn
  nutzt, eingebaut oder aus einem Plugin, wie der eines beliebigen gekoppelten Sensors, und wird mit den
  anderen zusammengeführt. Schritte werden nicht zusammengeführt: Ein Gerät zählt.
- `device.press(name)` **(7)**: eine Taste, die in einem Training etwas tut: sie sendet einen der
  [Befehle](#controller-und-aktionen-der-sportarten), etwa `POWER_UP`.
- `device.button(key, down)` **(12)**: eine seiner `buttons` wurde gedrückt (`true`) oder losgelassen (`false`). Jede
  Sportart entscheidet, was sie tut, siehe [Controller und Aktionen der Sportarten](#controller-und-aktionen-der-sportarten). `device.button(key)` **(11)** ist ein Druck.

```
"code": {
  "find": { "names": ["QN-Scale"], "services": ["FFF0"] },
  "characteristics": {
    "notify":  { "service": "FFF0", "characteristic": "FFF1" },
    "command": { "service": "FFF0", "characteristic": "FFF2" }
  },
  "gives": ["HEART_RATE"],
  "script": [
    "function onConnect() { device.subscribe(\"notify\"); }",
    "function onNotify(from, p) { if (p.length > 1) device.reading(p[1]); }"
  ],
  "tests": [ ... ]
}
```

| Feld | Nötig | Bedeutung |
| --- | --- | --- |
| `find` | ja | Welche Geräte beim Koppeln angeboten werden: solche mit einem dieser `services` oder mit einem Namen, der mit einem der `names` beginnt. Mit `manufacturer` **(7)**, `{ "id": 2378, "startsWith": "0A" }`, muss es außerdem Daten dieses Herstellers senden, die so beginnen. Das geht auch allein |
| `characteristics` | ja, außer mit `classic` | Die, die der Code nutzt, jede unter einem Namen deiner Wahl |
| `classic` **(14)** | nein | Nur für eine [Uhr](#bänder-und-uhren), die über klassisches Bluetooth statt GATT spricht: der Dienst ihrer seriellen Schnittstelle, etwa `"1101"`. Der Code hat dann keine `characteristics` und kein `mtu`: Er abonniert und beschreibt den einen Kanal `"socket"`, und die Bytes kommen in Stücken beliebiger Größe, also setzt das Skript seine Rahmen selbst zusammen. Die Suche findet solche Uhren unter den Geräten, die das Telefon kennt, und mit der Bluetooth-Suche des Telefons |
| `gives` | nein | Die Live-Werte, die er mit `device.sensor` sendet |
| `controls` **(7)** | nein, und ab `api` 12 abgelehnt | Die [Befehle](#controller-und-aktionen-der-sportarten), die seine Tasten mit `device.press` senden: `POWER_UP`, `POWER_DOWN`, `PAUSE` **(8)** |
| `buttons` **(11)** | nein | Seine Tasten, bis zu 16: `{ "key": "Y", "label": "Y" }`. `key` (1 bis 12 Buchstaben, Ziffern, `+` oder `-`) ist ihr Name im Code und in den Verbindungen, die die Sportarten speichern, `label` das, was die Person sieht. `default`, einer der älteren Befehle, ist ein Hinweis für die ersten Verbindungen der Sportarten. Ab `api` 12 hat ein Controller `buttons` und kein `controls` |
| `wrist` **(6)** | nein | `true` für ein Band oder eine Uhr. Die Herzfrequenz zählt dann nur, solange kein Gurt eine hat |
| `freshSeconds` **(6)** | nein | Wie lange ein Live-Wert zählt, 1 bis 600, für ein Gerät, das seltener als alle 5 Sekunden meldet |
| `mtu` | nein | Für Pakete über 20 Bytes: das längste plus 3 |
| `notifications` **(15)** | nein | `true` für ein [Band oder eine Uhr](#bänder-und-uhren), die die Benachrichtigungen des Handys zeigt |
| `workouts` **(16)** | nein | `true` für eine [Uhr](#bänder-und-uhren), die die Trainings des Handys zeigt und Tipps auf ihre Aktionen annimmt |
| `app` **(16)** | nein | Eine App für die Uhr selbst, die das Skript installiert: `name`, `version` und `file` (base64, bis zu 1 MB) |
| `script` | ja | Das Programm, eine Zeile je Eintrag, bis zu 40.000 Zeichen (100.000 bei einer [Uhr](#bänder-und-uhren)). Einfaches JavaScript mit `let`, `const` und Pfeilfunktionen, ohne Klassen oder Promises |
| `tests` | ja | Gespräche mit einem vorgetäuschten Gerät |

**Die App ruft diese Funktionen auf**, wenn das Skript sie hat. Ein Paket ist eine Liste von Zahlen
von 0 bis 255.

| Funktion | Aufgerufen, wenn |
| --- | --- |
| `onPair()` | Das Gerät zum ersten Mal verbunden ist. Erledige hier die eigene Kopplung des Geräts und schließe mit `device.paired()` ab |
| `onConnect()` | Das Gerät verbunden und gekoppelt ist. Pflicht |
| `onNotify(from, packet)` | Ein Paket von einer Characteristic kam, die du abonniert hast |
| `onRead(from, packet)` | Ein `device.read` seine Antwort hat |
| `onTimer()` | Die mit `device.timer` gesetzte Zeit um ist |
| `onAnswer(text)` | Jemand `device.ask` beantwortet hat |
| `onBonded()` | Die Android-eigene Kopplung nach `device.bond` geklappt hat |
| `onWanted(list)` **(6)** | Ein Training begonnen, sich geändert oder geendet hat. `list` enthält die Namen aus `gives`, die jetzt gebraucht werden, etwa `["HEART_RATE"]`, und aus `controls` die, auf die das Training reagiert, und ist leer, wenn es keine gibt. Starte und beende das Messen hier, um den Akku des Geräts zu schonen |

**Das Skript kann aufrufen:**

| Funktion | Was sie tut |
| --- | --- |
| `device.subscribe(name, indicate)` | Pakete von einer Characteristic bekommen. `indicate` ist `true` oder fehlt |
| `device.write(name, packet, withResponse)` | Bis zu 512 Bytes senden. Lass `withResponse` weg, um zu nehmen, was das Gerät unterstützt |
| `device.read(name)` | Nach dem Wert einer Characteristic fragen |
| `device.has(name)` | Ob dieses Gerät die Characteristic hat |
| `device.timer(ms)` | `onTimer` einmal aufrufen, in 100 bis 60.000 ms. Ein neuer ersetzt den alten |
| `device.ask(question)` | Die Person fragen, etwa nach dem Code auf dem Display des Geräts |
| `device.bond()` | Zusätzlich auf die übliche Android-Art koppeln |
| `device.paired()` | Die eigene Kopplung des Geräts hat geklappt. `onConnect` folgt |
| `device.fail(reason)` | Aufgeben und den Grund zeigen, bis man auf **Erneut versuchen** tippt |
| `device.remember(key, text)`, `device.recall(key)` | Bis zu 20 Texte für spätere Verbindungen behalten, etwa einen Schlüssel. Weg, sobald man das Gerät entfernt |
| `device.reading(value)`, `device.sensor(name, value)` | Daten übergeben, siehe oben. Werte außerhalb der Grenzen fallen weg |
| `device.press(name)` **(7)** | Eine Taste wurde gedrückt, siehe oben. Einmal pro Druck aufrufen |
| `device.button(key, down)` **(12)** | Eine seiner `buttons` wurde gedrückt oder losgelassen, siehe oben. `device.button(key)` **(11)** ist ein Druck |
| `device.now()` | Millisekunden seit 1970 |
| `device.log(text)` | Eine Zeile im Protokoll des Telefons |
| `bytes.from(hex)`, `bytes.hex(packet)`, `bytes.text(text)` | Zwischen Hex, Text und Paketen umwandeln |
| `bytes.random(n)` | Zufällige Bytes |
| `bytes.sha256(packet)`, `bytes.hmacSha256(key, packet)` | Hashes |
| `bytes.aesEncrypt(key, packet)`, `bytes.aesDecrypt(key, packet)` | AES auf ganzen Blöcken von 16 Bytes, jeder für sich (ECB). Andere Betriebsarten baust du daraus |

Die Antworten auf deine Einstellungen stehen in `settings`, etwa `settings.unit`. Texte in
`device.ask` und `device.fail` lassen sich übersetzen.

**Was der Code nicht kann:** Dateien oder Webseiten öffnen, deine Daten oder andere Plugins sehen, die
Funktionen des Telefons nutzen oder mit einem anderen Gerät sprechen. Er läuft in einem eigenen Thread. Ein Aufruf,
der zu lange dauert (nie mehr als 3 Sekunden), mehr als 50 Aktionen verlangt oder eine Liste oder einen Text mit mehr als
100.000 Einträgen oder Zeichen anlegt, wird abgebrochen, und die Verbindung auch. Die App, die anderen Geräte und ein
laufendes Training machen weiter.

**Ein Test** ist ein Gespräch, Schritt für Schritt. `on` ist etwas, das passiert:
`pair`, `connect`, `notify`, `read`, `timer`, `answer`, `bonded` oder
`wanted` **(6)**. `expect` ist das Nächste, was der Code tun muss: `subscribe`, `write`, `read`, `timer`,
`reading`, `sensor`, `press`, `bond`, `ask`, `paired` oder `fail`. Alles, was er tut, muss erwartet werden, in
dieser Reihenfolge.

```
{ "name": "a weigh-in", "steps": [
  { "on": "connect" },
  { "expect": "subscribe", "at": "notify" },
  { "on": "notify", "at": "notify", "hex": "10 4C" },
  { "expect": "reading", "value": 76 }
] }
```

Schritte haben `at` (eine Characteristic), `hex`, `text` (eine Antwort, bei `press` der Name, oder bei `wanted` die Namen, wie in
`{ "on": "wanted", "text": "HEART_RATE, STEPS" }`; ohne ihn wird nichts gebraucht), `value`, `metric`
und `ms`, wo sie passen. Ein Test kann auch `settings`, `buttons` **(11)** (was jede Taste statt ihres Standards sendet, `""` für nichts; bis `api` 11), `expect` `button` **(12)** mit `text` (der Schlüssel) und `value` (1 gedrückt, 0 losgelassen), `remembered` (was von früher behalten wurde)
und `missing` (Characteristics, die diesem Gerät fehlen) haben. In Tests ist es immer der 1. Januar
2026, 00:00 UTC, und zufällige Bytes sind 1, 2, 3 und so weiter.

Drei Beispiele für den Anfang: [renpho-scale.fittrack](../../plugins/examples/renpho-scale.fittrack)
beantwortet die Anfragen einer echten Waage,
[paired-sensor.fittrack](../../plugins/examples/paired-sensor.fittrack) koppelt einen erfundenen
Sensor mit einem Code auf seinem Display, einem Schlüssel und verschlüsselten Paketen, und
[zwift-click.fittrack](../../plugins/examples/zwift-click.fittrack) macht aus den Tasten eines Controllers mehr oder weniger Leistung.

Die App ist verbunden, solange sie offen ist. Ein Gerät mit Live-Werten (`gives`) oder `controls` bleibt auch während
eines Trainings bei ausgeschaltetem Bildschirm verbunden.

## Bänder und Uhren

Ein Band oder eine Uhr schickt mehr als eine Zahl: Es speichert Tage, Nächte und Trainings und gibt sie auf Nachfrage heraus. Ab
`api` 9 kann eine Datei so etwas mitbringen **(9)**. Sie hat einen Block `watch` und `code`, der das Gespräch führt. Sie hat weder
`marker` noch `effect` oder `prompt`, denn was das Gerät misst, kommt in die **eigenen** Einträge der App: Schritte, Herzfrequenz, Schlaf und
Trainings mit ihren Strecken stehen auf Start, im **Verlauf**, auf den Karten und in den Diagrammen, zählen für die Ziele und
erreichen den KI-Assistenten wie bei jedem anderen Band. Die App zeichnet Seite und Karte selbst, daher hat `ui` weder `homeCard` noch
`tab`, nur das Aussehen und `settings`.

```
"api": 9,
"name": "My watch",
"watch": {
  "pairing": ["Schalte Bluetooth an der Uhr ein.", "Suche hier und tippe sie an."],
  "note": "Sie misst von selbst alle 10 Minuten."
},
"code": {
  "find": { "names": ["MyWatch"] },
  "characteristics": {
    "in":  { "service": "FFF0", "characteristic": "FFF1" },
    "out": { "service": "FFF0", "characteristic": "FFF2" }
  },
  "gives": ["HEART_RATE"],
  "wrist": true,
  "script": [
    "function onConnect() { device.subscribe('in'); device.write('out', [1]); }",
    "function onSync(since) { device.write('out', [2]); }",
    "function onNotify(from, p) {",
    "  if (p[0] === 1) watch.ready({ model: 'My watch', battery: p[1] });",
    "  if (p[0] === 2) { watch.minutes([{ time: device.now() / 1000 - 60, steps: p[1] }]); watch.synced(); }",
    "}"
  ],
  "tests": [ ... ]
}
```

| Feld von `watch` | Nötig | Bedeutung |
| --- | --- | --- |
| `pairing` | ja | 1 bis 8 Schritte, die vor der Suche stehen: was am Gerät und in der App des Herstellers zu tun ist |
| `note` | nein | Etwas Wissenswertes am Ende der Seite. Bis zu 400 Zeichen |

Alles, was oben über [`code`](#code-für-das-eigene-protokoll-eines-geräts) steht, gilt auch hier. Einige Grenzen sind weiter: Das Skript
darf 100.000 Zeichen haben, und ein Aufruf darf 200 Dinge tun.

**Zwei weitere Funktionen, die die App aufruft**

| Funktion | Wird aufgerufen, wenn |
| --- | --- |
| `onSync(since)` | Neues kopiert werden soll. `since` sagt, wie weit die letzte Synchronisierung kam, in Sekunden seit 1970, beim ersten Mal `0` |
| `onSettings()` | Jemand eine Einstellung geändert hat, während das Gerät verbunden ist. `settings` hat schon die neuen Antworten |

**Das Skript kann außerdem aufrufen**

| Funktion | Was sie tut |
| --- | --- |
| `watch.ready({ model, software, battery })` | Es hat uns eingelassen. Einmal je Verbindung aufrufen, vorher zählt nichts. Alles darin kann fehlen |
| `watch.battery(percent)` | Sein Akkustand jetzt |
| `watch.news()` | Es hat etwas Neues; die App synchronisiert dann bald |
| `watch.progress(part)` | Wie weit die Synchronisierung ist, 0 bis 1 |
| `watch.synced()`, `watch.syncFailed(reason)` | Wie die Synchronisierung ausging. Eines davon muss auf jedes `onSync` folgen |
| `watch.isCopied(key)`, `watch.copied(key)` | Ob etwas schon kopiert wurde und dass es das jetzt ist, mit einem Namen von bis zu 100 Zeichen, etwa dem einer Datei. Steht auch in Sicherungen |
| `watch.minutes(list)` | Messungen je Minute, siehe unten |
| `watch.sleep(list)` | Abschnitte des Schlafs |
| `watch.day(values)` | Werte, die für einen ganzen Tag stehen |
| `watch.workout(workout)` | Ein Training mit seiner Strecke |
| `watch.fit(name, key)` | Liest eine der `files` als FIT-Datei, wie viele Uhren sie speichern. Die App holt Minuten, Nächte, Tage und Trainings heraus, merkt sich `key` als kopiert und gibt die Datei frei |
| `files.begin(name)`, `files.add(name, packet)`, `files.size(name)` | Eine Datei außerhalb des Skripts zusammensetzen. Bis zu 4 zugleich, 16 MB insgesamt |
| `files.part(name, from, count)` | Bis zu 65.536 Bytes daraus |
| `files.rows(name, from, size, most, fields, bigEndian)` | Zahlen aus gleich langen Zeilen, als `[[Stelle, Typ], ...]` mit den [Feldtypen](#geräte-plugins) von oben. Viel schneller, als sie im Skript zu lesen |
| `files.inflate(name)` | Entpackt eine mit zlib komprimierte Datei. `false`, wenn es keine ist |
| `device.reconnect(reason)` | Diese Verbindung taugt nichts: nach einer Weile eine neue aufbauen. Für alles, was die Person nicht beheben kann; sonst `device.fail` |
| `device.address()`, `device.packetSize()` | Seine Bluetooth-Adresse und wie viele Bytes auf einmal hineinpassen |
| `device.phone()` | `maker` und `model` des Telefons |
| `device.person()` | `heightCm`, `weightKg`, `birthYear` und `male`, für eine Uhr, die damit Energie oder Strecke berechnet. `null`, bis das Körperprofil ausgefüllt ist |
| `device.position(seconds)` | **(13)** Die neueste Position des Handys: `lat`, `lon`, `altitude` (oder `null`), `accuracy` in Metern und `time` in ms. Hält das GPS des Handys noch `seconds` länger an, höchstens 120, damit eine Uhr, die ihr GPS startet, schneller eine Position findet. `null` ohne Berechtigung, bei ausgeschaltetem Standort oder vor der ersten Position |
| `device.clock(seconds)` | `offset`: Sekunden, die man zu dieser Zeit zur Weltzeit zählt (jetzt, wenn sie fehlt); `changes`: wann sich das als Nächstes ändert, oder `null` |
| `bytes.encrypt(mode, key, iv, packet)`, `bytes.decrypt(mode, key, iv, packet)` | AES als `"CBC"` (mit PKCS-Auffüllung), `"GCM"` (mit 16 Bytes Prüfwert) oder `"CTR"` **(14)** (Zählermodus, `iv` ist der erste Zähler) |
| `bytes.pbkdf2(text, salt, rounds)` | Ein Schlüssel von 32 Bytes aus einem Text, mit SHA-256 und bis zu 10.000 Runden |
| `bytes.crc16(kind, packet, start)` | Prüfsumme der Art `"arc"` oder `"xmodem"`. `start` setzt eine frühere fort |
| `bytes.double(number)` | **(13)** 8 Bytes, das höchstwertige zuerst |
| `bytes.cobs(packet)`, `bytes.uncobs(packet)` | Verpackt eine Nachricht so, dass keine Null darin vorkommt (COBS), und zurück |

**Was es übergibt.** Zeiten sind Sekunden seit 1970 in Weltzeit. Lass weg, was nicht gemessen wurde: Eine `0` zählt als Messung. Bis
auf die Zeiten kann alles fehlen.

| Aufruf | Bekommt | Felder |
| --- | --- | --- |
| `watch.minutes` | eine Liste | `time` (when the minute began), `steps`, `distanceM`, `heartRate`, `restingHeartRate`, `oxygen` (%), `stress` (0 – 100), `bodyBattery` (0 – 100), `respiration` |
| `watch.sleep` | eine Liste | `start`, `end`, `stage`: `AWAKE`, `OUT_OF_BED`, `LIGHT`, `DEEP`, `REM`, `SLEEPING` |
| `watch.day` | eins | `time`, `restingHeartRate`, `hrv` (ms), `vo2Max` |
| `watch.workout` | eins | `start`, `end`, `sport`: `RUNNING`, `CYCLING`, `CYCLING_INDOOR`, `WALKING`, `HIKING`, `SWIMMING`, `STRENGTH`, `OTHER`; `name`, `treadmill`, `activeS`, `kcal`, `distanceM`, `steps`, `climbM`, `heartRateAvg`, `heartRateMax`, `powerAvg`, `powerMax`, `cadenceAvg`, `route`: `[time, lat, lon, m]`, `heartRate`: `[time, bpm]`, `speed`: `[time, m/s]` |

Ein `name` ist auf Englisch. Er wird übersetzt, wenn die App ihn kennt. `kcal` kommt zum Ruheverbrauch dazu. `speed` kann fehlen, wenn es eine
`route` gibt: Die App rechnet sie dann daraus aus. Dieselbe Minute, Nacht oder dasselbe Training darf noch einmal kommen, und ein
neuerer Bericht ergänzt den älteren. Frag also im Zweifel nach etwas mehr als nur dem Neuen.

**Wie eine Verbindung abläuft**

1. `onPair()` beim ersten Mal, falls es das gibt, bis `device.paired()`.
2. `onConnect()`, bis `watch.ready(...)`. Ein Gerät, das nie so weit kommt, gilt als nicht verbunden, und die App versucht es später noch einmal.
3. `onWanted`, wenn ein Training oder die offene Seite die Herzfrequenz live braucht. Sie kommt mit `device.sensor`.
4. `onSync`, wenn die App geöffnet wird, nach einem Training, nach `watch.news()` und auf Wunsch. Die App bleibt verbunden, bis die
   Synchronisierung zu Ende ist. Tut das Skript eine Weile nichts mehr, beendet die App sie.

**Benachrichtigungen des Handys (15).** Ein Band oder eine Uhr, die die Benachrichtigungen des Handys zeigen kann, sagt
das mit `"notifications": true` in ihrem `code`. Ihre Seite hat dann eine Karte **Benachrichtigungen des Handys**: Man schaltet
sie ein, gibt KinAttic den Benachrichtigungszugriff von Android und wählt die Apps. Solange sie an ist, hält die App das Gerät
verbunden, auch wenn KinAttic geschlossen ist, und ruft auf:

| Funktion | Aufgerufen, wenn |
| --- | --- |
| `onNotification(n)` | Das Handy eine Benachrichtigung einer der gewählten Apps zeigt oder die App sie geändert hat (wieder dieselbe `id`) |
| `onNotificationGone(id)` | Sie vom Handy verschwunden ist: gelesen, weggewischt oder bei einem Anruf angenommen oder beendet |

`n` hat `id` (eine Zahl, die gleich bleibt, solange es die Benachrichtigung gibt), `app` (der Paketname der App, etwa
`com.whatsapp`), `appName`, `title` (oft der Absender), `text`, `time` (wann sie kam, in Sekunden seit 1970) und `kind`:
`call` (jemand ruft an), `missedCall`, `alarm` (ein Wecker oder Timer, der gerade klingelt, verschwindet beim Ausschalten), `message`, `email`, `event` (eine Erinnerung) oder `other`. Titel haben
bis zu 200 Zeichen, Texte bis zu 1000. Nur das Gerät sieht sie: Der Code kann sie weder behalten noch woandershin schicken.
Benachrichtigungen von KinAttic selbst, dauerhafte (Musik, Navigation, Downloads) und stumme Zusammenfassungen kommen nie.

**Trainings und eine App auf der Uhr (16).** Eine Uhr, die den Trainings des Handys folgt, sagt das mit
`"workouts": true` in ihrem `code`. Während auf dem Handy ein Training läuft, egal welcher Sportart, ruft die App:

| Funktion | Aufgerufen, wenn |
| --- | --- |
| `onWorkout(w)` | Das Training zeigt etwas anderes, etwa jede Sekunde, und `onWorkout(null)`, wenn es vorbei ist |
| `onInstallApp()` | Die Person auf der Seite der Uhr auf **Uhren-App neu installieren** getippt hat |

`w` hat `sport` (die id des Plugins), `title`, `paused`, `seconds` (Zeit bisher), `values` (bis zu 12, jeweils mit `label`,
`value`, `unit` und `target`, das `null` sein kann), `step` (oder `null`: der Schritt eines geplanten Trainings, mit `label`,
`secondsLeft`, `part` von 0 bis 1 und `next`) und `actions` (bis zu 12 `{ id, label }`: was die Sportart jetzt tun kann).
Die Texte sind schon in der Sprache der Person. Tippt die Person auf der Uhr auf eine der Aktionen, ruft das Skript
`watch.act(id)`; die Sportart führt sie aus, als wäre eine damit verknüpfte Controller-Taste gedrückt worden, und verwirft
sie, wenn kein Training dieser Sportart läuft.

Eine Datei kann auch eine App für die Uhr selbst mitbringen, in `code.app`: `{ "name": "...", "version": 1, "file": "<base64>" }`,
bis zu 1 MB. Das Skript liest sie als Datei `"app"` und schickt sie auf die Art der Uhr. Erhöhe `version` bei jeder Änderung
der App: das Skript merkt sich, welche die Uhr hat.

| Das Skript kann auch aufrufen | Was es tut |
| --- | --- |
| `watch.act(id)` | Die Person hat auf der Uhr auf die Aktion `id` des Trainings getippt |
| `watch.app()` | `name`, `version` und `size` der App in der Datei, oder `null` ohne |
| `watch.appProgress(part)`, `watch.appInstalled(version)`, `watch.appFailed(reason)` | Wie das Senden der App läuft; die Seite der Uhr zeigt es |

**In Tests** kann `on` auch `sync` (mit `value` als `since`), `settings`, `notification` (mit der Benachrichtigung in `data`; was fehlt, wird erfunden) `notificationGone` (`value`: die `id`), `workout` **(16)** (was es zeigt in `data`, nichts, wenn es vorbei ist) und `installApp` sein, und `expect` auch `act` (`text`: die id), `app` (`value`: der gesendete Teil oder die installierte Version, `text`: warum es fehlschlug), `ready` (`text`: das Modell),
`battery` (`value`), `news`, `progress`, `synced`, `syncFailed`, `reconnect`, `copied` (`text`: der Schlüssel), `fit` (`hex`: die Datei, `text`: der Schlüssel) und
`minutes`, `sleep`, `day` oder `workout` mit dem Übergebenen in `data`. Mindestens ein Test muss mit etwas enden, was die Uhr
gespeichert hat. Klingelt ein Timer, geht die Uhr des Tests um seine Zeit weiter. Die Adresse ist `AA:BB:CC:DD:EE:FF`, in ein Paket passen 100
Bytes, das Telefon ist ein `Model` von `Maker`, die Zeitzone ist UTC, und die Person ist ein Mann mit 175 cm und 70 kg, geboren 1986.

**Was der Interpreter anders macht** als ein Browser, aufgefallen beim Schreiben der beiden Beispiele:

- Ein `const` in einer Funktion oder Schleife behält seinen ersten Wert. Nimm dort `let`.
- Generatoren (`function*`) sind der bequemste Weg für ein Gespräch mit vielen Schritten. Nimm darin `var`: Ein `let` in einem Block
  geht verloren, während der Generator wartet. Beende die Anweisung nach einem `yield`, denn ein Komma dahinter zählt noch dazu.
  `yield*` funktioniert, aber ein Fehler kommt nicht hindurch.

Zwei Beispiele für den Anfang: [garmin-watch.fittrack](../../plugins/examples/garmin-watch.fittrack) kopiert FIT-Dateien, und
[huawei-band.fittrack](../../plugins/examples/huawei-band.fittrack) koppelt, verschlüsselt und übergibt Minuten, Nächte und
Trainings selbst. Ihre Quellen mit Kommentaren, Tests und einer nachgebauten Uhr liegen in `plugins/watches`, und
`python3 tools/build_watch_plugins.py` baut die Dateien daraus. Sie sind von Gadgetbridge portiert und stehen deshalb unter der AGPL-3.0.

## Controller und Aktionen der Sportarten

Ein Controller und ein Sport sind zwei Plugins, die nichts voneinander wissen. Ab `api` 12 sagt ein Controller nur, welche
**Tasten** er hat und wann eine gedrückt und losgelassen wird. Jede Sportart nennt ihre eigenen **Aktionen**. Die Person
verbindet beides in den Einstellungen dieser Sportart unter **Controller-Tasten**, dieselbe Taste kann also in jeder Sportart
etwas anderes tun.

```
controller plugin                    app                                  sport
"buttons": [...]        ->   press, long press, double press   <-   its own actions
device.button(key, down) ->  the person's link in the sport    ->   does the action, within its limits
```

**Die Seite des Controllers**, im `code` eines Geräts:

- `buttons` **(11)** nennt seine Tasten, bis zu 16: `{ "key": "Y", "label": "Y" }`. `default` ist ein Hinweis für die ersten
  Verbindungen der Sportarten, geschrieben als einer der älteren Befehle unten. Ab `api` 12 wird `controls` abgelehnt.
- `device.button(key, down)` **(12)**: mit `true` aufrufen, wenn eine Taste gedrückt wird, und mit `false`, wenn sie
  losgelassen wird, je einmal. Ein Gerät, das nicht weiß, wann eine Taste losgelassen wird, ruft `device.button(key)` auf:
  Das ist ein Druck.
- Die App unterscheidet die Gesten: **Drücken**, **langes Drücken** (600 ms gehalten) und **Doppeldruck** (ein zweiter
  Druck innerhalb von 350 ms). Eine Taste, mit der nur das Drücken verbunden ist, wirkt sofort beim Drücken.
- `onWanted(list)` ist nicht leer, solange ein Training auf Tasten hört. Halte das Gerät dann wach; ist sie leer, kann es ruhen.
- Ein Controller kann **mehrere Geräte** koppeln, etwa zwei Clicks, jedes mit dem Namen, den die Person ihm gibt. Jedes
  führt seine eigene Kopie des Codes aus; an der Datei ändert sich dafür nichts.

**Die Seite des Sports.** Eine eingebaute Sportart nennt ihre Aktionen in `controllerActions` und hört zu, während sie
aufzeichnet. Eine Sportart aus einer Datei mit `"controls": ["PAUSE"]` **(8)** in ihrem Block `live` hat eine Aktion, `pause`.

| Sportart | Ihre Aktionen |
| --- | --- |
| Fahrten auf dem Rollentrainer | `power_up`, `power_down` (um den Leistungsschritt der Rad-Einstellungen, anfangs 10 W; im Training die FTP), `pause`, `next_step` (springt zum nächsten Intervall eines Trainings) |
| Läufe und Spaziergänge | `pause`, `lap`, `skip_step` |
| Fahrten draußen | `pause` |
| Gym | `tick_set`, `untick_set`, `reps_up`, `reps_down`, `weight_up`, `weight_down` und `rest_longer` (um den Gewichts- und Pausenschritt der Gym-Einstellungen), `skip_rest`. Sie ändern den nächsten offenen Satz |
| Sportart aus einer Datei | `pause`, wenn sie es in `live.controls` sagt |

**Was die App garantiert**

1. Eine Aktion kommt nur an, solange ein Training ihrer Sportart zuhört, auch bei ausgeschaltetem Bildschirm. Sonst wird sie verworfen.
2. Sie wird nie für später aufgehoben, wiederholt oder beantwortet. Der Controller erfährt nicht, was daraus wurde.
3. Die Sportart entscheidet, wie weit eine Aktion geht, und ihre eigenen Grenzen gelten. Das ist eine Einstellung der
   Sportart, dieselbe, die ihr eigener Bildschirm nutzt (etwa der Leistungsschritt der Rad-Einstellungen), nie des Controllers.
4. Eine Taste tut eine Aktion je Sportart. Wird sie mit einer anderen verbunden, verliert die erste sie. Eine Aktion kann
   beliebig viele Tasten haben, von beliebigen Controllern.
5. Eine Verbindung nennt eine Taste aller Geräte eines Controllers oder nur eines Geräts, wenn die Person mehrere hat.
6. Bevor die Person etwas verbindet, beginnt eine Sportart mit den älteren Befehlen: eine Taste, deren Befehl (ihr `default`,
   die Wahl der Person in 0.1.352 oder der Name einer Taste eines älteren Controllers) eine Aktion mit derselben id hat:
   `power_up`, `power_down` oder `pause`.

**Ältere Dateien.** Ein Controller mit `api` 7 bis 10 nennt `controls` und ruft `device.press(name)` auf; jeder Befehl ist
dann eine Taste mit diesem Namen. Einer mit `api` 11 ruft `device.button(key)` auf, das ist ein Druck. Ihre Befehle, die
Dateien weiter benutzen dürfen:

| Befehl | Seit | Bedeutung |
| --- | --- | --- |
| `POWER_UP` | **(7)** | Ein Schritt mehr Zielleistung |
| `POWER_DOWN` | **(7)** | Ein Schritt weniger Zielleistung |
| `PAUSE` | **(8)** | Das Training pausieren. Ist es pausiert, weiter |

**In Kotlin**, für Plugins, die mit der App kommen, steht der Vertrag in `Controllers.kt` und `Monitors.kt` von `plugin-api`:

| Schnittstelle | Seite | Wofür |
| --- | --- | --- |
| `DeviceRegistration.button(address, key, down)` | Controller | Eine Taste wurde gedrückt, losgelassen oder (null) einmal gedrückt |
| `SourcePlugin.controllerActions` | Sport | `SportActions`: ihre Aktionen, mit ids, die sich nie ändern, und Namen zum Anzeigen. |
| `SensorHub.listen(owner, sport)` | Sport | Will ihre Aktionen ab jetzt bis `release(owner)` |
| `SensorHub.actions` | Sport | `ActionPress`: die Sportart und die Aktion. Reagiere nur auf deine eigene Sportart |
| `SensorHub.buttons` | App | Jedes Tastenereignis, für **Jetzt drücken** in den Einstellungen |

```
hub.listen("my-workout", "my-sport")
scope.launch { hub.actions.collect { if (it.sport == "my-sport" && it.action == CommonActions.PAUSE) togglePause() } }
```

**Eine neue Aktion** braucht nur eine neue id in der Liste der Sportart: Sie erscheint sofort in ihren **Controller-Tasten**,
für jeden Controller.

## Die Anleitung, die ein Plugin mitbringt

Ab `api` 8 muss ein Plugin in `guide` **(8)** seine eigene Anleitung mitbringen. Solange das Plugin an ist, zeigt die App sie im
letzten Kapitel ihres Handbuchs, *Anleitungen deiner Plugins*, führt sie im Inhaltsverzeichnis auf, findet sie in der Suche und
öffnet sie über das **?** auf der Seite des Plugins. So muss das Handbuch der App nie ein Plugin kennen.

```
"guide": {
  "en": [
    "This plugin tracks tennis: singles, doubles or practice.",
    "",
    "## Before a match",
    "",
    "1. Put on your strap or band.",
    "2. Tap **Start** and say how you play."
  ],
  "es-419": [ "..." ],
  "de": [ "..." ]
}
```

| Regel | |
| --- | --- |
| Sprachen | `en` muss da sein. Die App nimmt ihre eigene Sprache, sonst `en` |
| Text | Markdown, eine Textzeile pro Eintrag: Absätze, Listen, Tabellen, Zitate, Code, **fett**, *kursiv*. 80 bis 20.000 Zeichen pro Sprache |
| Überschriften | `##` und `###`. Die App setzt den Namen des Plugins darüber |
| Links | `https://`, eine Überschrift derselben Anleitung (`#before-a-match`) oder ein Dokument der App wie `calories.md` oder `user-guide.md#9-ki-assistent` |
| Bilder | Keine |

Sag, wofür das Plugin da ist, wie man es einrichtet, was seine Fragen, Einstellungen und Zahlen bedeuten und was es nicht kann.

## Formeln

Zahlen, Namen, `+ - * / ( )` und `< <= > >= == !=`, die 1 oder 0 ergeben. Dezimalstellen stehen nach
einem Punkt.

| Funktion | Ergibt |
| --- | --- |
| `min(a, b)`, `max(a, b)` | Den kleinsten oder größten von 2 bis 8 Werten |
| `clamp(x, low, high)` | `x`, zwischen den beiden gehalten |
| `if(test, a, b)` | `a`, wenn `test` nicht 0 ist, sonst `b` |
| `and(a, b)`, `or(a, b)`, `not(a)` | 1 oder 0 |
| `abs(x)`, `sqrt(x)`, `pow(x, y)`, `exp(x)`, `ln(x)` | Die übliche Mathematik |
| `bit(x, n)` | Bit `n` von `x`, 0 ist das niedrigste. Für Schalter in Paketen |

Eine Formel hat höchstens 1000 Zeichen und muss immer eine Zahl ergeben. Durch etwas zu teilen, das 0
sein kann, fällt durch die Prüfungen.

## Prüfungen

Dieselben Prüfungen laufen **in der App vor jeder Installation**, auf deinem Computer und für die
Beispiele in der CI des Projekts. Sie probieren das Plugin mit vielen Körpergewichten, Dauern, Antworten,
Einstellungen und Messwerten aus. Wenn Fragen, Einstellungen und Datenarten sehr viele Kombinationen
ergeben, probieren sie jede Antwort und eine feste Auswahl der Kombinationen, das Ergebnis ist also jedes
Mal dasselbe.

```
./gradlew -PjvmOnly=true :plugin-kit:checkPlugin -Pplugin=path/to/my-sport.fittrack
```

Das braucht JDK 17 oder neuer, aber kein Android SDK. `-Pplugin` kann auch ein Ordner sein.

| Prüfung | Bestanden, wenn |
| --- | --- |
| `one-plugin` | Die Datei einen Sport oder ein Gerät enthält und sonst nichts |
| `identity` | Die `id` nicht zu einem Paket der App gehört und `author` und `description` ausgefüllt sind |
| `readable` | Jedes Feld bekannt ist, den richtigen Typ hat und sich jede Formel lesen lässt |
| `guide` | Es eine [Anleitung](#die-anleitung-die-ein-plugin-mitbringt) auf Englisch mitbringt, die sich zeigen lässt und deren Links irgendwohin führen. Verlangt ab `api` 8 |
| `look` | Es ein Symbol gibt, das sich zeichnen lässt |
| `color-scheme` | Es eine Farbe für das helle und eine für das dunkle Design gibt, jede mit einem Kontrast von mindestens 3 zu 1 auf den Karten dieses Designs |
| `settings` | Jede Einstellung eine Beschriftung, Grenzen oder Möglichkeiten und einen erlaubten `default` hat |
| `screens` | Die Beschriftungen von Karte und Tab passen, auch übersetzt, und ihre Formeln nur Werte nutzen, die es gibt |
| `prompt` | Es einen Namen und eine Erklärung für die KI gibt und ihre Zahlen nur Werte nutzen, die es gibt |
| **Sport** | |
| `sport-description` | Namen, Fragen, Möglichkeiten und Vorgaben vollständig sind und Sinn ergeben |
| `plan` | Mit einem `plan`-Block: Er erklärt der KI den Sport in einer Zeile, und die Minuten liegen zwischen 5 und 600 |
| `formula-values` | Die Formel nur Werte nutzt, die es gibt |
| `energy-range` | Die Kalorien eine Zahl von 0 bis 25 MET sind, für 35 bis 180 kg und 1 Minute bis 24 Stunden, mit jeder Art von Antwort |
| `energy-grows` | Eine Stunde etwas verbrennt und mehr Minuten oder Anstrengung nie weniger verbrennen |
| `sport-tests` | Es einen Test gibt und alle ergeben, was sie versprechen |
| `live` | Mit einem Block `live`: es die Daten gibt, die er annimmt, und die Formeln nur diese nutzen |
| `live-range` | Seine Live-Formeln immer eine Zahl ergeben und die Kalorien nicht negativ sind, mit und ohne jede Datenart |
| `live-tests` | Alle Live-Tests ergeben, was sie versprechen |
| **Geräte** | |
| `device-description` | Name, Einheit, Grenzen und `normal` Sinn ergeben und eine [Messgröße](#messgrößen) aus der Tabelle ihre Einheit hat. Bei einer Uhr: es Schritte zum Koppeln gibt und keine eigene Karte oder Tab |
| `device-input` | Messwerte per Bluetooth, per Code oder von Hand ankommen können |
| `packets` | Es ein Testpaket mit einem Messwert gibt und alle Testpakete ergeben, was sie versprechen |
| `code` | Der Code genau das tut, was seine Testgespräche sagen, und eines davon mit einem Messwert, einem Live-Wert oder einem Tastendruck endet, bei einer Uhr mit etwas, was sie gespeichert hat |
| `code-safe` | Der Code an abgeschnittenen, veränderten oder zufälligen Paketen nicht scheitert |
| `goal-link` | Es einen `effect` gibt, eine `measurement`, die die Ziele nutzen, oder live Herzfrequenz oder Leistung, die über die Kalorien von Trainings zählen. Eine Uhr erfüllt das immer |
| `effect-range` | Die Wirkung für jeden Messwert von `min` bis `max` eine Zahl von höchstens der Hälfte des Ruheverbrauchs ist |
| `normal-is-neutral` | Ein Messwert von `normal` keine Wirkung hat |
| `effect-tests` | Es einen Test gibt und alle ergeben, was sie versprechen |

`checkPlugin` gibt auch Hinweise aus, etwa auf eine fehlende Übersetzung. Hinweise halten ein Plugin
nicht vom Installieren ab. Die Prüfungen zu bestehen heißt, dass ein Plugin funktioniert und in möglichen
Grenzen bleibt, nicht, dass seine Zahlen stimmen: Sag in `attribution`, woher sie kommen.

**Nach einem Update der App** laufen die Prüfungen noch einmal für jedes Plugin, das jemand installiert hat. Eines, das sie nicht mehr
besteht, wird ausgeschaltet, bis eine neuere Datei oder eine neuere App sie besteht, und seine Karte unter **Plugins und
Inhalte** sagt, warum. Was es aufgezeichnet hat, bleibt.

## Grenzen

- Code spricht Bluetooth Low Energy, ein Band oder eine Uhr auch klassisches Bluetooth (`classic`, **(14)**). Ein
  Gerät, das die Cloud seines Herstellers, ein Kabel oder klassisches Bluetooth braucht, ohne Uhr zu sein, kann kein Plugin sein.
- Ein Gerät während eines Trainings zu steuern, wie es die App mit Smart-Trainern macht, geht weiterhin
  nur mit einem eingebauten Kotlin-Plugin (`SourcePlugin` in `plugin-api`). Tasten, die ein Training um etwas
  bitten, brauchen das nicht: siehe `controls`.
- Die Formeln eines Sports kennen die aktuellen Werte, nicht den Verlauf der letzten Minuten. Was ihn
  braucht, berechnet die App: `acceleration`, `stepsPerMinute` und die Summen der Ergebnisse.
- Es wird immer nur ein Sport verfolgt. Schaltet man sein Plugin dabei aus oder löscht es, endet die
  Einheit und wird gespeichert.
- Was Code sich merkt, etwa ein Schlüssel, ist Teil der Sicherungsdatei der App.
- Ein Plugin kann keine selbst gestalteten Bildschirme mitbringen und die anderen Bildschirme der App
  nicht ändern.
- Eine Wirkung ist eine Schätzung fürs Kalorienzählen, kein medizinischer Rat.

Für Leute, die an der App arbeiten: Der Code steht in `plugin-kit`
(`PluginFile.kt` und `PluginUi.kt` sind das Format, `LiveSport.kt` das Live-Verfolgen,
`DeviceCode.kt` führt Gerätecode aus, `PluginConformance.kt` hat die Prüfungen). In `app` sind die Bildschirme
`InstalledPluginScreen.kt` und `LiveSportCards.kt`, `LiveSports.kt` verfolgt eine Einheit, `InstalledDevices.kt`, `Watch.kt` und
`DeviceConversation.kt` machen das Bluetooth, `WatchScreen.kt` ist die Seite einer Uhr, und `UpdateCheck.kt` prüft nach einem Update noch einmal. `SensorFusion` in `shared/core` führt Geräte zusammen, und
`MarkerEffects.kt` in `insights` rechnet die Wirkungen zu jedem Tag dazu.

Viele haben Plugins installiert, die für eine frühere `api` gemacht sind, und die Prüfung nach einem Update wendet dieselben Regeln
auf sie an. Eine neue oder strengere Regel darf deshalb erst ab einer neuen `api`-Nummer gelten, sonst schaltet sie Plugins aus, die funktioniert haben.

## Eingebaute Plugins im Code

Die Plugins, die mit der App kommen (Fahrten, Läufe, Gym, Essen, Waage...), sind Kotlin-Module unter
`plugins/`. Jedes implementiert `SourcePlugin` aus `plugin-api`:

| Element | Wofür die App es nutzt |
| --- | --- |
| `manifest` | Alles, was die App von ihm zeigt, siehe [Das Manifest](#das-manifest) |
| `status` | Wie weit es eingerichtet ist, für seinen Eintrag in den Einstellungen: ein Zustand, eine Zeile und der Knopf zu seiner Seite |
| `attach`, `detach` | Das Plugin bekommt seine Einstellungen, die Aufzeichnungen, die Sensoren und die KI |
| `ongoing` | Was es gerade aufzeichnet: für die Leiste über den Tabs, den Weg dorthin zurück und damit es solange nicht ausgeschaltet wird |
| `onHostState` | Es wurde ein- oder ausgeschaltet, oder die App kam in den Vordergrund: Suchen und Synchronisieren starten oder beenden |
| `deleteSession` | Löscht ein Training mit den Dateien dahinter |
| `recalculations` | Berechnet die Kalorien gespeicherter Trainings neu, wenn sich die Formeln ändern |
| `addRecording` | Ein Gerät hat dasselbe Training aufgezeichnet und seine Daten später übergeben, als `DeviceRecording`: zusammenführen und die Kalorien einmal berechnen. Zähl die beiden nie zusammen. Antwortet mit `Unchanged`, `StoredAgain` oder `Figures` mit den neuen Zahlen des Trainings |
| `lacks` | Wovon ein beendetes Training noch keine Werte hat. Die App fragt die Geräte ein paar Mal danach. Ohne Angabe: die Herzfrequenz, wenn es keine gibt |
| `routeOf` | Die GPS-Strecke: die Karte eines Trainings und die Höhenlinie in seinen Diagrammen |
| `promptInfo` | Was es dem KI-Assistenten sagen kann |
| `options` | Was man darin einstellen kann, für **Alle Einstellungen durchsuchen**: der Name jeder Einstellung genau wie auf ihrer Seite, und weitere Suchwörter |
| `readings` | Feinere Werte als die gespeicherten, für den Tag, den man in **Gesammelte Daten** öffnet |
| `dataFolders` | Die Ordner mit eigenen Dateien und wie jede Art von Datei gelesen wird, damit Sicherungen sie mitnehmen und eine Wiederherstellung sie vorher prüft |
| `exports` | Seine Trainings in Formaten, die andere Apps lesen, etwa TCX und GPX, für jede Sicherung |
| `showsMiles` | Ob jemand eine Aktivität in Meilen sehen möchte, wenn das Plugin eine Einstellung dafür hat |
| `homeNumbers` | Bis zu drei Zahlen und ein Balken für seine Karte auf der Startseite. Ohne sie zeigt eine Sportart ihre letzten 7 Tage |
| `changes` | Alles, was `status` oder `homeNumbers` ohne neue Aufzeichnung anders antworten lässt, etwa ein Gerät, das sich verbindet |
| `lastSyncEpochMs` | Wann es zuletzt gespeicherte Daten geholt hat, für **Gesammelte Daten** |

### Das Manifest

Die App selbst sagt nichts über ein Plugin. Startseite, untere Leiste, Einstellungen, Suche und Widget entstehen aus
seinem `PluginManifest`:

| Feld | Was es ist |
| --- | --- |
| `id`, `name`, `title`, `version`, `description` | Wer es ist. `title` ist sein Name in den Einstellungen, wenn der mehr sagt als das, was es aufzeichnet |
| `roles` | Was es in der App ist, mindestens eines: `SPORT` zeichnet Trainings auf, `SOURCE` misst oder holt etwas, `WEARABLE` übergibt Tage und Nächte, `CONTROLLER` hat Tasten für ein Training, `TOOL` arbeitet mit dem, was die anderen aufgezeichnet haben |
| `look` | Der Name eines Symbols und seine Farben für das helle und das dunkle Design |
| `produces`, `capabilities` | Was es aufzeichnet und was es vom Telefon braucht |
| `brings` | Was fehlt, wenn es ausgeschaltet ist |
| `collects` | Was hereinkommt, für die Suche in den Einstellungen. Nur ein Werkzeug kann es weglassen |
| `tab` | Sein Knopf in der unteren Leiste. Plugins, die denselben Tab nennen, teilen ihn sich |
| `start` | Sein Knopf auf der Startseite und im Widget |
| `usedByWorkouts` | Jedes Training nutzt es, deshalb bleibt es währenddessen an |
| `reads` | Was es von den Aufzeichnungen anderer lesen darf, als `DataKind`: `WORKOUTS`, `FOOD`, `BODY`, `HEART_RATE`, `DAILY_ACTIVITY`, `SLEEP`, `DEVICE_READINGS`, `GOALS`. Seine eigenen sieht es immer |

`ManifestConformance` (`plugin-kit`) prüft das alles, mit denselben Regeln für Symbole und Farben wie bei einem Plugin aus
einer Datei. `ManifestTest` wendet sie auf die Plugins der App an, der Build schlägt also fehl, wenn etwas fehlt. Der
`key` eines Tabs und eines Startknopfs wird gespeichert: Ändere ihn nie.

Ein Plugin mit Einträgen, die man hinzufügen und teilen kann, etwa Routinen oder Lebensmittel, implementiert auch
`BringsContent` (`content`) und benennt dort seine Bereiche.

### Die Seite eines beendeten Trainings

Sie gehört der App und ist für jede Sportart gleich, eingebaut oder installiert (`FinishedWorkout` in `app`,
`WorkoutChartsScreen.kt`): Datum und Titel mit Teilen und Löschen, eine Karte mit den Zahlen, wie sie gemessen wurden, die
Strecke, die Diagramme und die Herzfrequenzzonen. Alles kommt aus der Aufzeichnung der Einheit und ihren Reihen, eine Sportart
bekommt die Seite also, ohne etwas zu tun. Bau nie eine andere:

- Ein Tab, der beendete Trainings auflistet, öffnet sie mit `LocalWorkoutCharts` oder zeigt sie an eigener Stelle mit
  `WorkoutPage` (`ui`), auch für das gerade abgeschlossene Training (`finished = true` fügt den Knopf Fertig hinzu).
- Was nur diese Sportart hat, etwa die Pausen eines Krafttrainings oder die Zwischenzeiten eines Laufs, gibt sie als
  `WorkoutDetails` ab: weitere Zahlen, eine Datei zum Teilen und Karten nach den Diagrammen. Das Plugin gibt sie mit
  `PluginScreens.workoutDetails` ab.

### Sein Teil des Handbuchs

Ein eingebautes Plugin bringt sein eigenes Kapitel und seine Geräte mit, in `guide/en.md`, `guide/es-419.md` und
`guide/de.md` in seinem Ordner. Jeder Teil beginnt mit einer Zeile, die sagt, wohin er gehört und an welcher Stelle, etwa
`<!-- chapters 10 -->`: `chapters` für ein Kapitel, `devices` für eine Seite im Kapitel **Geräte und Daten**, `compatible`
für **Kompatible Geräte**. Schreib Kapitel und Links darauf ohne ihre Nummer. `python3 tools/build_user_guide.py` setzt das
Handbuch zusammen und nummeriert es; mit `--check`, das bei jeder Version läuft, schlägt es fehl, wenn eine Sprache fehlt.
Die Bilder liegen in `docs/images`.

Eine Sportseite hat anfangs diese Reihenfolge, die man durch Ziehen ändern kann: Startkarte, Geräte,
Woche, Favoriten, Pläne und Trainings zur Auswahl und die beendeten zuletzt. Trainings sind
`WorkoutCard`s aus `:ui` (Stern in der Ecke, Teilen, Starten; ein Tipp öffnet sie), markierte ids
kommen in `Favorites` (`:shared:core`), Karten haben `FeedSpacing` Abstand. Bau die Seite mit
`ReorderableFeed` aus `:ui` statt mit einer `LazyColumn`: `fixed {}` für den Titel, `card(id) {}` und
`section(id) { … }` für den Rest, `sortable(…)` für eine Liste, die man sortieren darf. Der Name der
Seite und die ids werden gespeichert, benenne sie also nie um. Ein Textfeld in einer Karte braucht
`Modifier.keepsLongPress()`, sonst würde Halten die Karte verschieben.

**Geräte melden sich selbst an, und Trainings fragen nach Messwerten.** Sonst nennt nichts in der App ein
Band, eine Uhr oder eine Waage:

- Ein Plugin, das mit einem Gerät verbunden ist, ruft `context.sensors.register(id)` auf. Bei der
  `DeviceRegistration`, die es bekommt, sagt `offers(metrics, precision)`, was seine Geräte messen können,
  `show(devices)`, welche da sind, und `give(address, metric, value)` gibt einen Wert weiter. `wanted`
  enthält, was Trainings gerade brauchen: Miss das, und nichts, wenn es leer ist. Für Tasten
  siehe [Befehle](#controller-und-aktionen-der-sportarten).
- Die Genauigkeit ist `EXACT` für einen Gurt oder Powermeter, `WRIST` für ein Band oder eine Uhr und `LATE`
  für gespeicherte Werte, die Minuten später ankommen. Es zählt das genaueste, das etwas zu melden hat. Ein
  `LATE`-Gerät wird nur nach dem gefragt, was kein `WRIST`-Gerät anbietet.
- Ein Training ruft `acquire(owner, wants)` auf. Eingebaute Sportarten wollen `SensorHub.FOR_WORKOUTS`
  (Herzfrequenz, Leistung, Trittfrequenz und Geschwindigkeit), eine Sportart aus einer Datei das, was sie annimmt.
  Ein Training kann auch [Befehle](#controller-und-aktionen-der-sportarten) von einem Controller annehmen.
- Ein Band, eine Uhr oder ein Ring implementiert `WearablePlugin` (`plugin-api`), eine Waage `WeighInPlugin`
  (`shared/android`). Start, die Trainings und der Tab **Wiegen** arbeiten mit jedem Plugin, das das tut.
- Was ein Gerät selbst gespeichert hat, kommt auf einem einzigen Weg zu jeder Sportart. Seine `RecordingSource` sagt, was
  es zwischen zwei Zeitpunkten hat, nach Art des Werts und in den Einheiten von `Measurements`, und was zu seinen eigenen
  Trainings gehört. Die App macht daraus eine `DeviceRecording` (Werte nach Art, und die Route) und übergibt sie mit
  `addRecording` dem Plugin, dem das Training gehört. Bei einer Sportart aus einer Datei übernimmt die App den Teil des
  Plugins. Keine Seite erfährt, wer die andere ist.
- Ein Knopf, der sofort danach fragt, ruft `context.recordings?.look(id)` auf und zeigt `context.recordings?.message`.
- Die Suche öffnet die Seite des Plugins und hebt die Einstellung hervor. Gib der Einstellung
  `Modifier.findable(name)` (Regler, Schalter und Überschriften im `SettingsSheet` haben es schon), öffne das Blatt,
  auf dem sie ist, in `OnSettingWanted(id) { … }`, und rufe auf einer scrollenden Seite `ScrollToWanted(id, list)` auf.
  Alles liegt in `:ui`.

Alles außer `manifest`, `status`, `attach` und `detach` kann wegbleiben. So kommt ein eingebautes Plugin dazu:

1. Schreib das Modul. Sportarten mit Bewegung können auf `MovementTracker` (`shared/core`)
   und `MovementController` (`shared/android`) aufbauen, Bluetooth-Geräte auf `DeviceLink`.
2. Leg es in der Liste `plugins` in `FitTrackApp.onCreate` an.
3. Gib seine Bildschirme ab: Implementiere `PluginScreens` (`ui`) mit seinem Tab, seiner Seite, seinem Teil beendeter
   Trainings und seinen Editoren. Jeder bekommt einen `PluginUiHost` für das, was nur die App kann, etwa eine andere Seite
   oder die gekoppelten Geräte öffnen. Nur die wenigen Tabs, die sich mehrere Plugins teilen, setzt `shell/PluginTabs.kt`
   zusammen. Der Rest kommt aus seinem Manifest.
4. Führt es Einträge aus, die der Assistent plant, implementiere `PlanSupport` (`shared/core`, Paket
   `app.fittrack.plugin.plan`): was der Assistent erfährt, wie ein geplanter Eintrag ergänzt wird, und seine Knöpfe. Der
   `PlanHost`, den es bekommt, nimmt die eigenen Inhalte des Plans in die Listen auf und öffnet Tabs. Die gespeicherten
   Namen der Planeinträge ändern sich nicht.
5. Schreib seinen Teil des Handbuchs.

### Was Plugins voneinander trennt

- **Module.** Ein Plugin wird mit `plugin-api`, `plugin-kit`, `content`, `shared`, `insights` und `ui` gebaut, nie mit
  `app` oder einem anderen Plugin, und keines dieser Module kennt ein Plugin. Was es von anderen braucht, kommt über seinen
  `PluginContext`. `PluginIsolationTest` schlägt fehl, wenn das verletzt wird oder eine weitere Datei der App ein Plugin nennt.
- **Gemeinsamer Code.** `plugin-api` enthält den Vertrag. Was mehrere Plugins gleich berechnen (Zusammenführen der Sensoren,
  Körperzusammensetzung, kostenlose Suchen im Netz, gekoppelte Geräte und Live-Werte), liegt in `shared/core`.
  `insights` sieht installierte Plugins nur über `InstalledPluginList` in `plugin-api`.
- **Aufzeichnungen.** Jede ist mit der id des Plugins gezeichnet. Die App lehnt eine im Namen eines anderen Plugins ab, und ein
  Plugin kann nur seine eigenen zurückziehen. Ein Plugin sieht seine eigenen Aufzeichnungen und die Arten, die sein `reads`
  nennt, sonst nichts: in seinem `PluginContext`, seinem Status und seinen Zahlen auf Start, seinen Bildschirmen
  (`PluginUiHost.records`) und seinem Teil beendeter Trainings.
- **Netz.** Ein Plugin geht nur über `Network.open(pluginId, url)` (`shared/core`) ins Internet. Es öffnet nur Webadressen,
  nie Dateien, und nur für Plugins, deren Manifest die Berechtigung `NETWORK` hat. Der Assistent, der die Daten der Person
  und die KI-Schlüssel trägt, erreicht nur die KI-Anbieter. `PluginIsolationTest` lehnt eigene Verbindungen eines Plugins ab.
- **Dateien und Einstellungen.** Jedes Plugin hat eigene Ordner und Einstellungen. Was darin ist, weiß die App nur
  durch `dataFolders`. Ein Plugin erreicht sie nur über `PluginFiles` (`shared/android`): `folder` muss einer seiner
  `dataFolders` sein, und `cache`, `exports`, `settings` und `secrets` gehören ihm. `filesDir`, `cacheDir` oder
  `getSharedPreferences` öffnet es nie selbst.
- **Berechtigungen.** `manifest.capabilities` nennt alles, was sein Code vom Telefon nutzt, etwa Bluetooth, Standort, das
  Netz oder Health Connect. `PluginIsolationTest` vergleicht beides.
- **Fehler.** Scheitert ein Aufruf aus der Tabelle oben, schreibt die App das ins Protokoll und macht ohne die Antwort weiter
  (`PluginHost.kt`). Ein Plugin, dessen `attach` scheitert, bleibt aus, bis die App wieder geöffnet wird: Seine Seite öffnet sich nicht,
  und **Einstellungen › Plugins** sagt, dass es nicht gestartet werden konnte. Die anderen Plugins und alle Aufzeichnungen sind nicht betroffen.
  `PluginHostTest` öffnet jede Seite, während reihum jedes Plugin fehlt. Hintergrundarbeit läuft in `pluginScope(id, context)`
  (`shared/android`), nie in einem eigenen `CoroutineScope`: Scheitert sie, hält die App nur dieses Plugin an, wie nach einem
  gescheiterten `attach`.

Das hat eine Grenze: Eingebaute Plugins laufen im selben Prozess wie die App, ein Fehler in einem Bildschirm
eines Plugins kann sie also weiterhin schließen. Installierte Plugins haben beides nicht. Sie sind Formeln, und Code, der eingesperrt läuft: `DeviceCodeTest` zählt alles
auf, was ein Skript aufrufen kann, ein neuer Weg nach draußen kommt also nur mit Absicht dazu. Vor der Installation zeigt seine
Seite, was es bekommt. Code von außerhalb der App wird nie geladen (`PluginIsolationTest`).

An wenigen Stellen nennt die App Plugins mit Absicht, aufgezählt in `PluginIsolationTest`: wo sie angelegt und beschrieben
werden (`FitTrackApp.kt`, `BuiltInPlugins.kt`, `SourceStatus.kt`), wo ihre Seiten in die Tabs kommen, im Tab **Radfahren**, wo sich
Fahrten drinnen und draußen treffen, beim nächsten Training auf Start und bei den Inhaltspaketen. Die Verbindung des Assistenten zu
den Plugins (`PlannerBridge.kt`) nennt nur den Assistenten: Die anderen Plugins antworten ihm über `PlanSupport`.

### Seiten und Daten

Seine Seite **Gesammelte Daten** entsteht von selbst aus dem, was es speichert. Zwei Dinge sind
freiwillig: `synced` in seinem Status gibt die Zeit der letzten Synchronisierung
an, und `SourcePlugin.readings(fromMs, toMs)` übergibt feinere Werte als die gespeicherten (Bänder
und Uhren machen das für die Herzfrequenz je Minute), für den Tag, den man öffnet.

Seine Bildschirme nehmen jede Farbe beim Zeichnen aus `FitColors` oder einem `ColorPair`, nie aus einem
am Anfang gemerkten Wert, damit sie dem Design folgen. `HeroCard` ist für kräftige Farbverläufe, mit
weißem Text in beiden Designs.

Einstellungen, Gerät koppeln, Karten auf Start, die Tab-Leiste und der Assistent lesen diese Liste, es muss
also kein Bildschirm geändert werden. Listen, Zahlen und Texte, die jemand ändern möchte, gehören in ein
[Inhaltspaket](content-packs.md), nicht in den Code.
