<!-- chapters 50 -->
## KI-Assistent

<img src="images/plan.png" width="250" alt="Assistent">

Der Assistent liest dein Profil, deinen Gewichtsverlauf, deine Ziele, die letzten 4
Wochen Training und 2 Wochen Essen und schlägt das heutige Training oder einen
Plan von 3 Tagen bis 4 Wochen vor, aufgebaut aus dem, was deine Plugins können.

**Einrichtung** (einmalig):

1. Tippe auf **Einrichten** (oder das Zahnrad), um die **Einstellungen des Assistenten** zu öffnen.
2. Wähle einen Anbieter: **Anthropic (Claude)**, **OpenAI**, **Google Gemini** oder
   **OpenRouter**. Tippe auf **Schlüssel holen ›**, erstelle auf der Seite des
   Anbieters einen API-Schlüssel und füge ihn ein.
3. Wähle ein Modell (oder **Meine Modelle laden**). Die Liste zeigt, was jedes pro Million
   Tokens hinein und heraus kostet, soweit die App es weiß, und kostenlose Modelle stehen
   zuerst. Prüfe dann die
   Ausgaben-**Limits**. Standard: etwa 5 US$ im Monat, 20 Anfragen am Tag und 12k
   Ausgabe-Tokens pro Anfrage. Die App prüft vor jeder Anfrage die Kosten im
   ungünstigsten Fall.

<img src="images/settings-planner.png" width="250" alt="Einstellungen des Assistenten"> <img src="images/settings-planner-2.png" width="250" alt="Spracheingabe">

**Benutzen**: Schreib, was du willst (z. B. „Bis März 3 kg abnehmen mit 3 Fahrten
und 2 Gym-Einheiten pro Woche, vegetarisch essen"), wähle einen Zeitraum
(**Heute**, **3 Tage**, **1 Woche**…) und tippe auf **Assistenten fragen**. Die Antwort ist ein Plan für diese Zeit. Jede Plan-Karte hat Aktionen: ein
geplantes Training jetzt fahren oder in der Rad-Liste speichern, eine Gym-Routine
starten oder speichern, oder eine geplante Mahlzeit eintragen. Ein Plan kann auch Sportarten aus
[Plugins, die du installiert hast](#ein-plugin-installieren), enthalten: **Starten** öffnet den Sport, **Als erledigt
eintragen** trägt ihn ohne Aufzeichnung ein. Das heutige Training wartet auch auf [Start](#start-dashboard). Teilen und
löschen kannst du einen Plan mit den Symbolen oben rechts auf seiner Karte. Pläne mit eigenen
Trainings und Mahlzeiten haben **Alles zu meinen Listen hinzufügen**, das sie in
die Tabs Rad, Laufen, Gym und Essen bringt. Mahlzeiten aus Plänen und geteilten
Dateien erscheinen auch im Tab Essen unter **Mahlzeiten zum Eintragen**, ein Tipp
pro Mahlzeit, mit den Namen der enthaltenen Lebensmittel. **Unbekanntes Lebensmittel**
ist eines, das du inzwischen gelöscht hast.

**Stattdessen einen anderen KI-Chat nutzen**: **Anfrage kopieren** und **Anfrage teilen** unter **Assistenten
fragen** geben dir die ganze Anfrage als einen Text, den du in einen anderen Chat einfügst, etwa Gemini oder ChatGPT.
Das geht ohne Anbieter, ohne Schlüssel und ohne Internet. Der Text enthält, was du geschrieben hast, die Anweisungen
und alles, was unter [Was gesendet wird](#was-gesendet-wird) eingeschaltet ist; wer ihn bekommt, kann das also lesen.
Angehängte Dateien stehen nur mit Namen darin, häng sie im anderen Chat selbst an. Die Antwort des anderen Chats kann
die App nicht einlesen.

### Sprechen statt tippen

Tippe im Eingabefeld auf das **Mikrofon** und sag, was du willst. Deine Worte
erscheinen hinter dem, was schon dasteht, und du kannst sie korrigieren; an die KI
geht nichts, bis du die Anfrage sendest. Tippe noch einmal auf das Mikrofon, wenn du
fertig bist, oder hör einfach auf zu sprechen. Dasselbe Mikrofon gibt es in jedem
**KI-Schnellimport**-Feld (Essen, Gym und Rad) und in der Suche nach Läufen, wo auch
die kostenlosen Suchen deine Worte nutzen.

<img src="images/voice-input.png" width="250" alt="Eine Anfrage diktieren">

- Das Telefon selbst macht aus deiner Stimme Text: ohne KI-Schlüssel, ohne Kosten,
  und keine Aufnahme verlässt das Telefon. Dafür braucht es Android 12 oder neuer und
  ein Telefon, das Apps eine Offline-Spracherkennung anbietet. Hat deins keine, sagt
  dir die App das, und das Mikrofon deiner Tastatur funktioniert in diesen Feldern
  weiterhin.
- Sprich in der Sprache, auf die die App eingestellt ist. Hat Android diese Sprache
  noch nicht für die Spracherkennung, bietet die App mit **Herunterladen** an, sie einmal zu laden.
- Beim ersten Mal fragt Android, ob KinAttic das Mikrofon nutzen darf. Es hört nur
  zu, solange das Mikrofon leuchtet, höchstens 2 Minuten, und hört auf, wenn du den
  Bildschirm verlässt.

**Stattdessen mit deinem KI-Anbieter**: **Einstellungen des Assistenten › Spracheingabe ›
Deinen KI-Anbieter für die Spracheingabe nutzen** sendet die Aufnahme an den gewählten
Anbieter, der sie in Text umwandelt.
Probier es, wenn das Telefon dich oft falsch versteht oder deine Sprache nicht kann.
Es ist aus, bis du es einschaltest, und funktioniert mit **OpenAI**, **Google Gemini** und
**OpenRouter**. Anthropic (Claude) nimmt keine Aufnahmen an, deine Stimme bleibt damit also auf
dem Telefon. Eine Aufnahme kostet meist weniger als einen
Cent und zählt als eine Anfrage in deinen Limits. Die App löscht die Aufnahme, sobald
sie gesendet ist. In der kostenlosen Stufe von Gemini darf Google das Gesendete
nutzen, um seine Produkte zu verbessern.

### Fotos und Dateien anhängen

Tippe unter dem Eingabefeld auf **Foto oder Datei anhängen**. Die App fragt, was du
anhängen möchtest:

- **Foto aufnehmen**: öffnet die Kamera-App.
- **Fotos auswählen**: Bilder und Screenshots auf dem Telefon.
- **Datei auswählen**: PDF, Text, CSV, GPX, JSON und Ähnliches. Word- oder
  Excel-Dateien vorher als PDF oder CSV speichern.

<img src="images/attach-menu.png" width="250" alt="Was möchtest du anhängen?">

Häng zum Beispiel den Trainingsplan deines Coaches als PDF an, ein Foto der Geräte
im Hotel-Gym oder einen Screenshot eines Wettkampfergebnisses, und schreib dazu, was
damit passieren soll. Der Text darf auch leer bleiben. Dieselbe Schaltfläche gibt es
in jedem **KI-Schnellimport**-Feld (Essen, Gym und Rad): Fotografiere eine
Nährwerttabelle, einen Teller, ein Gym-Gerät oder ein Training auf einer Tafel und
tippe auf **✦ KI fragen** (**Suchen und ausfüllen** bei einer neuen Routine).

- Bis zu 5 Dateien pro Anfrage. PDFs dürfen bis zu 50 Seiten und 10 MB haben.
- Tippe auf das **×** neben einer Datei, um sie vor dem Senden zu entfernen.
- Dateien machen eine Anfrage teurer, PDFs am meisten. Die Kosten unter der
  Schaltfläche im Tab Assistent enthalten sie schon, und deine Ausgabenlimits gelten.
- Fotos werden verkleinert und ohne den Ort gesendet, den die Kamera darin
  gespeichert hat. PDFs und Textdateien werden unverändert gesendet.
- Die App bewahrt die Dateien nicht auf. Ist der Plan da, verschwinden sie aus dem
  Eingabefeld; schlägt die Anfrage fehl, bleiben sie für einen neuen Versuch.
- Das Modell muss Bilder oder PDFs lesen können. Kann deins das nicht, siehst du die
  Fehlermeldung des Anbieters und kannst ein anderes Modell wählen.

### Was gesendet wird

Unter dem Eingabefeld zählt die Karte **Was gesendet wird** alles auf, was die
eingeschalteten Plugins der KI erzählen können (dein Profil und Gewicht,
Körperzusammensetzung, Läufe, Gym-Trainings und beste Sätze, Fahrten, Schlaf und
Vitalwerte, von Hand eingetragene Aktivitäten, von dir installierte Plugins…),
jeweils mit Größe. Tippe darauf, um die Liste zu öffnen:

- Schalte einen Eintrag aus, um ihn wegzulassen. Von dir installierte Plugins sind
  anfangs aus.
- Halte einen Eintrag gedrückt und zieh ihn, um die Reihenfolge zu ändern; die KI
  liest von oben nach unten, also stell das Wichtigste nach oben.
- Tippe auf einen Eintrag, um genau den Text zu sehen, der gesendet würde.
  Einträge ohne bisherige Aufzeichnungen sind grau.

Deine Auswahl und Reihenfolge bleiben für die nächste Anfrage gespeichert. Weniger
Einträge machen Anfragen billiger und helfen, wenn ein Anbieter die Größe einer
Anfrage begrenzt.

**Letzte Anfragen**: die letzten 20 Anfragen, die du gesendet hast, auch
fehlgeschlagene oder abgebrochene, mit dem Grund des Fehlers. Die Karte ist
eingeklappt; tippe darauf, um die Liste zu öffnen, tippe auf eine Anfrage, um sie
wieder ins Eingabefeld zu holen, oder **Öffnen** den Plan, den sie erzeugt hat.
Von angehängten Dateien bleibt nur der Name; häng sie zum erneuten Senden wieder an.

API-Schlüssel werden verschlüsselt auf dem Telefon gespeichert und sind nicht in
Sicherungen enthalten. Derselbe Anbieter steckt hinter den KI-Schnellimport-Feldern
in Essen, Gym und Rad.
