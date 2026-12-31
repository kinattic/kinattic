# Inhaltspakete und `.fittrack`-Dateien

Alles, was die App zum Trainieren, Essen und Eintragen anbietet, kommt aus
**Inhaltspaketen**: einfachen JSON-Dateien mit Trainings, Übungen, Lebensmitteln und
so weiter. Dasselbe Format wird an diesen Stellen benutzt:

| Wo | Was |
| --- | --- |
| [`external-packs/`](../../external-packs) | Die Standardinhalte: Übungen, Lebensmittel, Fahrten, Läufe, Laufpläne, Aktivitäten, Trainingsregeln, KI-Modelle und Trainingsquellen. Die App bringt diese Dateien mit und installiert sie beim ersten Start, ohne Internet. Ab dann gehören sie dir: Du kannst sie ändern, ausschalten oder löschen. |
| [`content/packs/`](../../content/packs) | Das spanische und das deutsche Sprachpaket, die einzigen Pakete, die Teil der App sind. |
| **Aus einer .fittrack-Datei hinzufügen** (Plugins) | Pakete, die du oder jemand anderes gemacht hat. |
| Die **Teilen**-Knöpfe in der App | Ein Training, eine Routine, ein Lauf, ein Plan, eine Übung oder ein Lebensmittel, mit allem, was dazugehört. |

Eine `.fittrack`-Datei ist ein Paket: UTF-8-JSON, höchstens 5 MB. Nichts wird aus dem
Internet geladen; neue Standardpakete kommen mit App-Updates.

Ein vollständiges Beispiel zum Ausprobieren: [Back and triceps.fittrack](../examples/Back%20and%20triceps.fittrack).
Neue Sprachen für die App kommen auf demselben Weg, als Sprachpakete: siehe [`languages`](#languages).

Plugins, die einen Sport oder ein Messgerät hinzufügen, nutzen dieselbe Hülle, mit einem
Abschnitt `sports` oder `devices`, und werden vor dem Installieren geprüft. Siehe den
[Plugin-Leitfaden](plugin-api.md).

## Die Standarddateien

Nichts von diesen Inhalten steckt im Code der App. Jede Datei hier unten wird beim ersten
Start so installiert, als hättest du sie selbst hinzugefügt:

| Datei | Inhalt |
| --- | --- |
| `standard/exercises-standard.json` | 560 Gym-Übungen mit Anleitung Schritt für Schritt |
| `standard/foods-common.json` | 78 Lebensmittel |
| `standard/rides-starter.json` | 4 Radtrainings |
| `standard/rides-short.json` | 5 Radtrainings mit höchstens 30 Minuten |
| `standard/runs-standard.json` | 11 Läufe |
| `standard/run-plans-standard.json` | 2 Laufpläne (5 km, 10 km) |
| `standard/activities-standard.json` | 16 Aktivitäten zum Eintragen von Hand |
| `standard/training-rules-standard.json` | Wie Läufe und Fahrten gemessen werden, die fünf Herzfrequenzzonen und die Distanzen, für die Rekorde geführt werden |
| `standard/ai-planner-standard.json` | Die KI-Modelle mit ihren Preisen und die Beispielanfragen im Tab Assistent |
| `standard/workout-sources-standard.json` | Die kostenlosen GitHub-Sammlungen, in denen die Trainingssuche sucht |
| `standard/food-sources-standard.json` | Die kostenlosen Datenbanken, in denen die Lebensmittelsuche sucht |
| `standard/exercise-sources-standard.json` | Die kostenlosen Datenbanken, in denen die Übungssuche sucht |

`language-es-419.json` und `language-de.json` enthalten jeden Text der App in
lateinamerikanischem Spanisch und Deutsch. Sie sind Sprachpakete wie alle anderen (siehe
[`languages`](#languages)): anfangs an, und sie lassen sich ausschalten, aber nicht löschen.
Englisch ist die einzige Sprache im Code.

## Die Standardinhalte ändern

Alles passiert unter **Plugins › Verwalten**.

| Du willst | So geht es |
| --- | --- |
| Eigene Übungen, Lebensmittel, Trainings... hinzufügen | Schreib eine Datei mit eigener `id` und nur deinen Elementen und füge sie hinzu. Sie steht neben den Standarddateien. Fang mit [My exercises.fittrack](../examples/My%20exercises.fittrack) an. |
| Eine Standarddatei ändern | Teile sie über ihre Karte und speichere sie, bearbeite den Text und füge sie wieder hinzu. Behalte ihre `id`. Die `version` darf gleich bleiben oder steigen, nicht sinken. |
| Ein Element aus einer Liste nehmen | Lösche es in der Liste oder entferne es aus der Datei. |
| Eine ganze Datei ausblenden | Schalte sie aus. |
| Eine Datei entfernen | Lösche sie mit dem Papierkorb. |
| Das Original zurückbekommen | **Zurückholen**, unter **Originalinhalte** am Ende der Seite. Dort stehen die Standarddateien, die du gelöscht oder ersetzt hast. |

- **App-Updates** bringen neue Versionen der Standarddateien. Sie ersetzen nie eine Datei,
  die du geändert hast, und holen nie eine zurück, die du gelöscht hast.
- **Routinen, Pläne und Verlauf funktionieren weiter.** Eine Übung, die du geändert oder
  gelöscht hast, wird von allem, was sie nutzt, weiterhin gefunden. Behalte dafür die `id`
  eines Elements, wenn du es änderst.
- **Sicherungen** enthalten jede Datei so, wie du sie hast: geändert, ausgeschaltet oder
  gelöscht. Beim Wiederherstellen bekommst du genau das zurück.

## Übungen mit einer Datei hinzufügen

Das ist eine vollständige Datei. Kopiere sie, ändere die Elemente, speichere sie mit der
Endung `.fittrack` (oder `.json`) und öffne sie mit **Aus einer .fittrack-Datei hinzufügen**:

```
{
  "format": "fittrack-pack",
  "formatVersion": 1,
  "id": "my-exercises",
  "version": 1,
  "name": "My exercises",
  "content": {
    "exercises": [
      {
        "id": "my-towel-row",
        "name": "Towel Row",
        "muscle": "BACK",
        "equipment": "BODYWEIGHT",
        "kind": "BODYWEIGHT_REPS",
        "met": 3.8,
        "steps": [
          "Loop a towel around a sturdy post and lean back.",
          "Pull your chest to the post.",
          "Lower yourself slowly."
        ]
      }
    ]
  }
}
```

Um später mehr hinzuzufügen, erweitere die Liste, setze `version` auf 2 und füge die Datei
wieder hinzu. Die Felder stehen unter [`exercises`](#exercises). Lebensmittel, Fahrten, Läufe
und der Rest funktionieren genauso, jeweils mit ihrem eigenen Abschnittsnamen.

## Die Datei

```
{
  "format": "fittrack-pack",
  "formatVersion": 1,
  "id": "my-pack",
  "version": 1,
  "name": "My pack",
  "description": "What is in it.",
  "author": "Who made it",
  "license": "", "licenseUrl": "", "attribution": "",
  "content": { "foods": [ ... ], "rideWorkouts": [ ... ] },
  "translations": { "es-419": { "My pack": "Mi paquete" }, "de": { "My pack": "Mein Paket" } }
}
```

| Feld | Nötig | Bedeutung |
| --- | --- | --- |
| `format`, `formatVersion` | ja | Immer `fittrack-pack` und `1`. Eine Datei mit einer höheren Zahl wird abgelehnt, mit dem Hinweis, zuerst die App zu aktualisieren. |
| `id` | ja | Kleinbuchstaben, Ziffern, `.`, `-`, `_`; höchstens 80 Zeichen. Zwei Dateien mit derselben id sind Versionen desselben Pakets. |
| `version` | nein (1) | Ganze Zahl. Eine höhere ersetzt das installierte Paket, eine niedrigere wird abgelehnt. |
| `name` | ja | Steht in der App. |
| `description`, `author` | nein | Stehen vor dem Hinzufügen und in der Liste der Pakete. |
| `license`, `licenseUrl`, `attribution` | nein | Für Inhalte, die von anderswo stammen. Werden in jede Datei übernommen, die aus dem Paket geteilt wird, wenn `license` gesetzt ist. |
| `content` | ja | Abschnittsname zu einer Liste von Elementen, siehe unten. |
| `translations` | nein | Je Sprache (`es-419`, `de` oder eine Sprache, die das Paket hinzufügt) englischer Text zu Übersetzung, für jeden Text im Paket. |

Unbekannte Felder und Abschnitte werden ignoriert, und ein Element, das die App nicht lesen
kann, wird übersprungen. So zeigt eine neuere Datei trotzdem, was eine ältere App versteht.

**Regeln, die die Daten der Leute heil lassen**

- Ändere die `id` eines Elements nie und vergib sie nie neu, sobald ein Paket
  veröffentlicht ist. Routinen, Pläne und der Verlauf verweisen darauf.
- Um ein Paket zu ändern, erhöhe seine `version`.
- Texte wie Namen werden auf Englisch geschrieben, andere Sprachen stehen in
  `translations`. Was nicht übersetzt ist, erscheint so, wie es dasteht.

## Abschnitte

Jedes Beispiel ist ein Element der Liste.

### `rideWorkouts`

Ein Rollentrainer-Training ist einfach eine JSON-Beschreibung seiner Intervalle: ein Name, die Gesamtdauer und eine
Liste von Phasen, jede mit der Sekunde, in der sie beginnt, und ihrer Zielleistung.

```json
{
  "id": "tempo-20",
  "training_name": "Tempo 20",
  "description": "A short tempo block.",
  "duration": 1200,
  "phases": [
    { "start": 0, "ftp_ratio": 0.5, "notes": "Warm up" },
    { "start": 300, "ftp_ratio": 0.85 },
    { "start": 900, "ftp_ratio": 0.5 }
  ]
}
```

`duration` und `start` sind Sekunden, `start` zählt vom Anfang und muss ansteigen.
`ftp_ratio` ist das Ziel als Anteil der FTP (0 bis 10; 0.85 = 85 %).

### `runWorkouts`

```json
{
  "id": "four-times-1k",
  "name": "4 x 1 km",
  "description": "Fast kilometres with jogging in between.",
  "category": "Intervals",
  "steps": [
    { "kind": "WARMUP", "effort": "EASY", "durationS": 600 },
    { "kind": "RUN", "effort": "INTERVAL", "distanceM": 1000 },
    { "kind": "RECOVER", "effort": "RECOVERY", "durationS": 120 },
    { "kind": "COOLDOWN", "effort": "EASY", "durationS": 300 }
  ]
}
```

- `kind`: `WARMUP`, `RUN`, `RECOVER`, `WALK`, `COOLDOWN`.
- `effort`: `EASY`, `STEADY`, `TEMPO`, `THRESHOLD`, `INTERVAL`, `REPS`,
  `RECOVERY`, `WALK`. Die App macht daraus dein eigenes Tempo.
- Ein Schritt endet nach `durationS` Sekunden oder `distanceM` Metern; jeder Schritt braucht
  eines von beiden.

### `runPlans`

```json
{
  "id": "two-week-start",
  "name": "Two week start",
  "description": "Two easy runs a week.",
  "level": "Beginner",
  "weeks": [
    [
      { "id": "two-week-start-w1d1", "name": "Week 1 · Run 1", "category": "Plan", "steps": [{ "kind": "RUN", "effort": "EASY", "durationS": 1200 }] }
    ],
    [
      { "id": "two-week-start-w2d1", "name": "Week 2 · Run 1", "category": "Plan", "steps": [{ "kind": "RUN", "effort": "EASY", "durationS": 1500 }] }
    ]
  ]
}
```

`weeks` ist eine Liste von Wochen, jede davon eine Liste von Läufen wie in `runWorkouts`. Jeder
Lauf braucht eine eigene id: Daran hängt der Fortschritt. Höchstens 104 Wochen mit 14 Läufen;
eine leere Liste ist eine Ruhewoche. `level` ist freiwillig; `Beginner`, `Intermediate` und
`Advanced` erscheinen in der Sprache der App.

### `exercises`

```json
{
  "id": "band-pulldown-straight-arm",
  "name": "Straight-arm Band Pulldown",
  "muscle": "BACK",
  "equipment": "BAND",
  "kind": "BODYWEIGHT_REPS",
  "met": 3.5,
  "steps": ["Fix a band above head height.", "Pull your hands down to your thighs with straight arms."]
}
```

- `muscle`: `CHEST`, `BACK`, `SHOULDERS`, `BICEPS`, `TRICEPS`, `FOREARMS`,
  `CORE`, `QUADS`, `HAMSTRINGS`, `GLUTES`, `CALVES`, `LOWER_BACK`, `TRAPS`, `NECK`,
  `OBLIQUES`, `ABDUCTORS`, `ADDUCTORS`, `FULL_BODY`, `CARDIO`.
- `equipment`: `BARBELL`, `DUMBBELL`, `KETTLEBELL`, `MACHINE`, `CABLE`,
  `BAND`, `PLATE`, `SUSPENSION`, `MEDICINE_BALL`, `EXERCISE_BALL`, `BODYWEIGHT`,
  `CARDIO_MACHINE`, `MACE`, `OTHER`.
- `kind`: was ein Satz festhält. `WEIGHT_REPS`, `BODYWEIGHT_REPS` (Zusatzgewicht ist
  freiwillig) oder `DURATION`.
- `met`: die Anstrengung für die Kalorienschätzung, 1 bis 25. Freiwillig.
- `secondary`: eine Liste der Muskeln, die sie auch trainiert, mit denselben Namen wie bei `muscle`. Freiwillig.
- `keywords`: eine Liste anderer Namen, unter denen die Suche sie findet. Sie lassen sich übersetzen. Freiwillig.
- `steps`: die Anleitung, ein Text je Schritt. Freiwillig.

### `routines`

```json
{
  "id": "pull-day",
  "name": "Pull day",
  "notes": "Leave 1 to 2 reps in reserve.",
  "exercises": [
    { "exerciseId": "bent_over_row_bb", "restSeconds": 120, "sets": [{ "reps": 8, "weightKg": 40 }, { "reps": 8 }] },
    { "exerciseId": "pull_up", "restSeconds": 90, "sets": [{ "reps": 6 }] }
  ]
}
```

`exerciseId` ist eine id aus den Standardübungen oder aus `exercises` in derselben Datei. Ein
Satz hat `reps` oder `durationS` (Sekunden), und `weightKg`, wenn du ein Gewicht vorschlagen
willst.

### `foods`

```json
{ "id": "my.lentil-soup", "name": "Lentil soup", "category": "Meals", "kcal": 72, "proteinG": 4.6, "carbsG": 10.2, "fatG": 1.3, "servingG": 300, "servingLabel": "1 bowl (300 g)" }
```

`kcal`, `proteinG`, `carbsG` und `fatG` gelten je 100 g. `servingG` ist die übliche Portion.

### `activities`

```json
{ "name": "Padel", "countsAs": "OTHER", "met": 6 }
```

Was **Aktivität eintragen** auf Start anbietet. Der `name` ist das Kennzeichen, eine id gibt es
nicht. `countsAs`: `RUNNING`, `CYCLING`, `WALKING`, `STRENGTH`, `SWIMMING`, `HIKING`,
`OTHER`. `met` ist die Anstrengung bei mittlerem Tempo, über 1 und bis 25.

### `plans`

```json
{
  "id": "easy-start",
  "title": "Easy start",
  "summary": "One ride and one strength day.",
  "horizon": "THREE_DAYS",
  "days": [
    { "day": 1, "focus": "Ride", "items": [{ "type": "ride", "title": "Easy spin", "durationMin": 30, "phases": [{ "minutes": 30, "ftpPercent": 60 }] }] },
    { "day": 3, "focus": "Strength", "items": [
      { "type": "strength", "title": "Pull", "exercises": [{ "exerciseId": "pull_up", "name": "Pull-up", "sets": 3, "reps": 6, "restSeconds": 90 }] },
      { "type": "meal", "title": "Dinner", "meal": "dinner", "foods": [{ "foodId": "builtin.chicken_breast", "name": "Chicken breast", "grams": 150 }] }
    ] }
  ],
  "tips": ["Drink enough."]
}
```

`type` ist `ride`, `run`, `strength`, `sport`, `cardio`, `meal`, `rest` oder `note`. `horizon` ist
`TODAY`, `THREE_DAYS`, `WEEK`, `TWO_WEEKS` oder `MONTH`. Tag 1 ist der Tag, an dem die Datei
hinzugefügt wird.

Statt ein Training oder eine Mahlzeit direkt auszuschreiben, kann ein Eintrag mit
`"ref": "<id>"` darauf verweisen: auf ein Element aus `rideWorkouts`, `runWorkouts`, `routines`
oder `meals` in derselben Datei oder in den schon hinzugefügten Paketen. Ein geteilter Plan legt
die Trainings und Mahlzeiten, die er nutzt, in dieselbe Datei und verweist so darauf. Beim
Hinzufügen landen sie deshalb auch in den Tabs Radfahren, Laufen, Gym und Essen.

Bei `sport` ist `ref` die `id` eines installierten [Sport-Plugins](plugin-api.md#einen-sport-in-pläne-aufnehmen), `effort` ist
`LIGHT`, `MODERATE` oder `HARD`, und `inputs` sind Antworten auf seine Fragen, etwa `{ "met": "doubles" }`.

### `meals`

```json
{ "id": "my.chicken-rice", "name": "Chicken and rice", "meal": "lunch", "day": 1, "foods": [{ "foodId": "builtin.chicken_breast", "grams": 150 }, { "name": "Cooked rice", "grams": 200, "kcal": 260, "proteinG": 5.4, "carbsG": 56, "fatG": 0.6 }] }
```

Eine Mahlzeit, die du im Tab Essen mit einem Tipp eintragen kannst, oder mit „Als gegessen
eintragen“ in einem Plan. `meal` ist `breakfast`, `lunch`, `dinner` oder `snack`; `day`
(freiwillig) ist der Tag im Plan, zu dem sie gehört. Jedes Lebensmittel hat `grams` (bis 5000)
und entweder eine `foodId` (Standardlebensmittel oder `foods` in derselben Datei) oder eigene
`kcal` für diese Menge, mit `proteinG`, `carbsG` und `fatG`, falls bekannt. Lebensmittel ohne
beides werden übersprungen.

### `trackingRules`

```json
{ "id": "run", "name": "Run", "maxAccuracyM": 25, "maxSpeedMps": 11, "pauseBelowMps": 0.6, "resumeAboveMps": 1.2, "pauseAfterS": 8, "climbStepM": 3, "splitUnits": 0.5 }
```

Wie GPS-Aktivitäten gemessen werden. Es gibt ein Element fürs Laufen (`run`), eines für
Spaziergänge (`walk`) und eines für Outdoor-Fahrten (`ride`); deines ersetzt das mit derselben `id`.

| Feld | Bedeutung |
| --- | --- |
| `maxAccuracyM` | GPS-Positionen, die ungenauer sind als so viele Meter, zählen nicht (5 bis 200) |
| `maxSpeedMps` | Schneller als das, in Metern pro Sekunde, ist ein GPS-Sprung (1 bis 100) |
| `pauseBelowMps`, `pauseAfterS` | Auto-Pause: so viele Sekunden lang langsamer als das |
| `resumeAboveMps` | Über diesem Tempo endet die Auto-Pause |
| `climbStepM` | Anstieg zählt in Stufen von so vielen Metern (0.5 bis 50) |
| `splitUnits` | Kilometer oder Meilen in einem Abschnitt (0.1 bis 100) |

Eine Änderung gilt ab der nächsten Aktivität.

### `heartRateZones`

```json
{ "id": "threshold", "name": "Threshold", "fromPercent": 85, "color": "#FFC145" }
```

Eine Zone beginnt bei `fromPercent` deiner höchsten Herzfrequenz und endet, wo die nächste
beginnt. Eigene Zonen **ersetzen** die fünf der App, leg also alle in eine Datei. Die Anzahl
ist frei.

### `recordDistances`

```json
{ "id": "15k", "name": "15K", "meters": 15000 }
```

Eine Laufdistanz, für die persönliche Rekorde geführt werden, ab 50 m. Gesucht wird sie in den
Läufen, die du ab dann aufzeichnest.

### `aiModels`

```json
{ "id": "claude-sonnet-5-5", "provider": "ANTHROPIC", "label": "Claude Sonnet 5.5", "inputPerMTok": 2.0, "outputPerMTok": 10.0 }
```

Ein Modell, das du in den KI-Einstellungen wählen kannst. `provider` ist `ANTHROPIC`, `OPENAI`,
`GEMINI` oder `OPENROUTER`, und `id` ist der Name, den der Anbieter selbst für das Modell
benutzt. Die Preise sind US-Dollar je Million Tokens: Damit wird dein Ausgabenlimit berechnet.
`"default": true` kennzeichnet das Modell, das gilt, bis du ein anderes wählst. Wohin Anfragen
gehen, lässt sich mit einer Datei nicht ändern, also kann keine geteilte Datei deinen Schlüssel
woandershin schicken.

### `planIdeas`

```json
{ "id": "race", "text": "Get me ready for a 10K in two weeks", "horizon": "TWO_WEEKS" }
```

Eine Beispielanfrage im Tab Assistent. `horizon` sagt, wie weit im Voraus geplant wird, mit denselben
Werten wie bei [`plans`](#plans).

### `workoutSources`

```json
{ "id": "our-club", "name": "Our club", "owner": "our-club", "repository": "zwift-workouts", "sport": "BIKE" }
```

Ein öffentliches GitHub-Repository mit Zwift-Dateien (`.zwo`) für die kostenlose
Trainingssuche. `sport` ist `BIKE` oder `RUN`; lass es weg, wenn das Repository beides hat. `"startsOff": true` lässt es
aus, bis die Person es einschaltet, zum Beispiel für ein Repository ohne Lizenzangabe.

### `foodSources`

```json
{ "id": "my-foods", "name": "My food list", "kind": "FILE", "address": "https://example.org/my-foods.fittrack" }
```

Ein Ort, an dem die kostenlose Lebensmittelsuche nachschaut. `address` beginnt mit `https://`. `kind` sagt, wie er gefragt wird:

| `kind` | `address` |
| --- | --- |
| `OPEN_FOOD_FACTS` | Eine Seite von Open Food Facts, etwa `https://world.openfoodfacts.org` |
| `USDA` | USDA FoodData Central, `https://api.nal.usda.gov/fdc/v1`, oder ein Server, der genauso antwortet |
| `FILE` | Eine `.fittrack`-Datei mit [`foods`](#foods) |

Der Schlüssel für eine Quelle wird in der App eingetragen und steht nie in einer Datei.

### `exerciseSources`

```json
{ "id": "my-server", "name": "My wger", "kind": "WGER", "address": "https://wger.example.org" }
```

Ein Ort, an dem die kostenlose Übungssuche nachschaut, geschrieben wie [`foodSources`](#foodsources).

| `kind` | `address` |
| --- | --- |
| `LIST` | Eine `.fittrack`-Datei mit [`exercises`](#exercises) oder eine Liste im Format der Free Exercise DB |
| `WGER` | Ein wger-Server, etwa `https://wger.de` |

### `languages`

```json
{
  "format": "fittrack-pack", "formatVersion": 1,
  "id": "language-fr", "version": 1, "name": "Français",
  "description": "KinAttic in French.", "author": "Your name",
  "content": { "languages": [ { "id": "fr", "name": "Français", "englishName": "French" } ] },
  "translations": { "fr": { "Settings": "Réglages", "Your week": "Votre semaine", "{0} sets": "{0} séries" } }
}
```

Ein **Sprachpaket** fügt der App eine Sprache hinzu. Anders als bei den übrigen Abschnitten ist
dieses Beispiel eine ganze Datei, weil die Texte in `translations` stehen. Jedes Element nennt
eine Sprache; ihre Texte sind `translations[<id>]`, englischer Text zu Übersetzung, genau so
geschrieben, wie das Englische in der App steht.

| Feld | Nötig | Bedeutung |
| --- | --- | --- |
| `id` | ja | Sprachkürzel: `fr`, `pt-BR`, `zh-Hant`. `en` ist die Ausgangssprache und lässt sich nicht ersetzen. |
| `name` | ja | Der Name in der Sprache selbst, wie er in der Sprachauswahl steht. Höchstens 40 Zeichen. |
| `englishName` | nein | Der englische Name („French“). Der Tab Assistent bittet die KI, in dieser Sprache zu antworten. |
| `locale` | nein | Die Region für Datum und Zahlen, wenn sie von `id` abweicht, z. B. `fr-CA`. |
| `docs` | nein | Die Hilfe der App in dieser Sprache: Dateiname des englischen Dokuments, das ersetzt wird (`user-guide.md`, `quick-start.md`, `calories.md`, `content-packs.md`, `plugin-api.md`), zu Markdown-Text. |

- **Texte, die ein Paket auslässt,** erscheinen auf Englisch. Ein Paket für eine andere Variante
  einer installierten Sprache (`es-ES`, `de-AT`) greift zuerst auf diese Sprache zurück
  (lateinamerikanisches Spanisch, Deutsch). Eine leere Übersetzung gilt als ausgelassen, ein halb
  fertiges Paket ist also in Ordnung.
- **Spanisch und Deutsch** sind `content/packs/language-es-419.json` und
  `language-de.json`, zum Nachschlagen und als Vorlage. Eine Datei mit derselben `id` und einer
  höheren `version` aktualisiert sie. Sie enthalten jeden Text, den die App zeigt, und
  `I18nCatalogTest` schlägt fehl, wenn einer aus dem Code in einem von beiden fehlt. Ein neuer
  Text in der App braucht dort also sein Spanisch und Deutsch (danach
  `python3 tools/build_content_catalog.py` ausführen).
- Texte mit `{0}`, `{1}` müssen dieselben Platzhalter behalten; dort kommen Zahlen oder Namen
  hinein. Datumsmuster wie `EEEE, d MMMM` lassen sich auch übersetzen (Muster von Javas
  `DateTimeFormatter`).
- Dieselben `translations` übersetzen auch Texte anderer Pakete (Namen von Übungen, Schritte,
  Lebensmittel), denn das sind ebenfalls englische Texte.
- **Vor dem Installieren** prüft die App die Datei (dieselben Prüfungen laufen mit
  `./gradlew -PjvmOnly=true :plugin-kit:checkPlugin -Pplugin=<Datei>`): ein gültiges Kürzel, das
  nur einmal vorkommt; ein Name; mindestens ein übersetzter Text; jedes `{0}` erhalten; ein
  `author`, eine `description` und eine eigene id (oder die id des spanischen oder deutschen
  Pakets, um es zu aktualisieren); Dokumente mit einfachen `.md`-Namen und etwas Text. Die
  Vorschau zeigt, wie viele Texte der App es abdeckt und ob es das Benutzerhandbuch mitbringt.
  Eine Datei, die durchfällt, wird mit den Gründen abgelehnt.
- **Die Hilfe in der App** (Einstellungen › Hilfe) zeigt die `docs` eines Pakets anstelle der
  englischen Dokumente, wenn die App in seiner Sprache läuft. Ein Dokument, das das Paket
  auslässt, erscheint auf Englisch, und eine Variante ohne eigenes (`es-ES`) nutzt das ihrer
  Sprache (lateinamerikanisches Spanisch). Die Dokumente eines neueren Pakets ersetzen die des
  Pakets, das es aktualisiert, ein Sprachpaket kann also das mitgelieferte spanische oder deutsche
  Handbuch ersetzen. Links zwischen den Dokumenten funktionieren wie im Englischen; Sprungziele
  sind die übersetzten Überschriften (`user-guide.md#16-cómo-funcionan-los-plugins`). Bilder
  sind die Screenshots der App in dieser Sprache, wenn es sie gibt, sonst die englischen.
- Die spanischen und deutschen Dokumente werden in `docs/es-419/` und `docs/de/` geschrieben (mit
  ihren Screenshots dort in `images/`), und `python3 tools/build_content_catalog.py` kopiert sie
  in die zwei Pakete; `--check` schlägt fehl, wenn ein Paket nicht mehr dazu passt. Ihr `user-guide.md` entsteht aus
  den Teilen in `app/guide/` und `plugins/<plugin>/guide/`, mit `python3 tools/build_user_guide.py`.
- **Auf dem Telefon** steht ein Sprachpaket bei den anderen Paketen unter Einstellungen ›
  Plugins, wo du es ausschalten oder löschen kannst (das spanische und das deutsche
  Paket der App lassen sich ausschalten). Seine Sprache erscheint sofort unter Einstellungen ›
  Sprache; sie zu wählen startet die App neu. Wird das Paket der gewählten Sprache entfernt, kehrt
  die App beim nächsten Start zur Sprache des Telefons zurück.

**Eines erstellen.** `tools/make_language_pack.py` schreibt eine Datei mit jedem Text der App
(aus dem spanischen und dem deutschen Paket) und einer leeren Übersetzung zum Ausfüllen, und
bringt ein vorhandenes Paket nach einem App-Update auf den neuesten Stand (neue Texte kommen leer
hinzu, übersetzte bleiben):

```
python3 tools/make_language_pack.py --tag fr --name "Français" --english-name French --author "Your name" --out fr.fittrack
python3 tools/make_language_pack.py --update fr.fittrack --out fr.fittrack
python3 tools/make_language_pack.py --update fr.fittrack --docs my-fr-docs/ --out fr.fittrack
```

`--docs` legt jede `.md`-Datei eines Ordners (Übersetzungen der Dokumente in `docs/`, mit
denselben Dateinamen) in das Paket; `--update` behält die Dokumente, die ein Paket schon hat.

Ein teilweise übersetztes Beispiel zum Ausprobieren: [portugues-brasil.fittrack](../examples/portugues-brasil.fittrack)
(brasilianisches Portugiesisch für die untere Leiste und die Tabs Start und Radfahren; der Rest erscheint auf Englisch).

## KI-Pläne

Der Tab Assistent schickt mit jeder Anfrage eine kurze Fassung dieser Formate mit
(`plugins/planner/core/src/main/resources/app/fittrack/planner/plan-formats.md`, nur die Teile für
eingeschaltete Plugins). Die KI antwortet mit
`{"plan": {...}, "content": {"rideWorkouts": [...], "meals": [...], ...}}`: Die Einträge des Plans
verweisen mit `ref` auf den Inhalt. Die App benennt diese ids in `ai-<plan>-<id>` um, damit sich
zwei Pläne nie in die Quere kommen. Trainings kannst du danach auf einmal in deine Listen übernehmen
(„Alles zu meinen Listen hinzufügen“) und Mahlzeiten sofort eintragen.

## Was eine geteilte Datei enthält

- Das Element und dazu deine eigenen Übungen und Lebensmittel, die es nutzt.
- Bei Inhalten aus einem Paket mit Lizenz: Autor, Lizenz und Quelle.
- Routinen enthalten die darin gespeicherten **Gewichte und Wiederholungen**.
- Pläne lassen die Anfrage, die du getippt hast, Daten, KI-Modell und Kosten weg.
- Dein Name, dein Verlauf, deine Körperdaten und deine Einstellungen stehen nie in der Datei.

Was du selbst gemacht hast, bekommt eine id, die aus dem Inhalt berechnet wird (`s-…`). Dasselbe
Training zweimal zu teilen ergibt dieselbe Datei, und ein geändertes kommt als neues Element an,
statt etwas zu überschreiben.

## Auf dem Telefon

Deine eigenen Lebensmittel, Routinen, Übungen, Trainings und dein Verlauf werden genau wie vorher
gespeichert, in ihren eigenen Dateien. Pakete ergänzen nur die Listen:

- `files/content/state.json`: welche Pakete aus sind, welche Elemente entfernt wurden, welche
  Standarddateien schon installiert waren und welche Dateien deine eigene Version sind
- `files/content/packs/<id>.json`: jede installierte Datei, die Standarddateien ebenso wie die von
  dir hinzugefügten, und die Fahrten, Läufe und Trainingspläne aus den Editoren der Rad- und
  Lauf-Einstellungen (je ein Paket, id `my-ride-<Zahl>`, `my-run-<Zahl>` oder `my-plan-<Zahl>`;
  `version` steigt mit jeder Bearbeitung)

Sicherungen enthalten beides und nennen `id`, `version` und `formatVersion` jedes Pakets. Beim
Wiederherstellen wird jedes Paket erneut geprüft: Eines, das diese Version der App nicht lesen kann
oder das durch die Prüfungen fällt, wird ausgelassen und im Bericht genannt. Eine Standarddatei,
von der die App eine neuere Version hat, wird aktualisiert, außer es ist deine eigene Version. Eine
Sicherung aus der Zeit vor den Inhaltspaketen lässt sich wie gewohnt wiederherstellen, mit allen
Standarddateien. Ein ausgeschaltetes Paket oder ein aus einer Liste entferntes Element finden die
Routinen und Pläne, die es nutzen, trotzdem.

## Die Standarddateien im Repository ändern

1. Bearbeite `external-packs/standard/<id>.json` oder füge eine Datei hinzu (der Dateiname ist die
   id). Erhöhe `version`, wenn sich eine veröffentlichte Datei ändert, sonst übernehmen Telefone sie
   nicht. Benenne die `id` eines Elements nie um und vergib sie nie neu: Routinen und der Verlauf
   beziehen sich darauf.
2. Ergänze Spanisch und Deutsch in `translations`.
3. Führe `python3 tools/build_content_catalog.py` aus. Das prüft die Dateien und schreibt
   `content/catalog.json`, die Liste, nach der die App installiert.
4. Führe `./gradlew :content:test` aus.

Inhalte von anderen bekommen einen eigenen Ordner in `external-packs/`, mit dem Paket, seiner
Lizenz und einem Hinweis auf die Quelle. Fülle die Lizenzfelder des Pakets aus; der Rest ist gleich.
Die Übungsliste wurde mit der gemeinfreien
[Free Exercise DB](https://github.com/yuhonas/free-exercise-db) auf Lücken geprüft; die Anleitungen
wurden für KinAttic geschrieben.
