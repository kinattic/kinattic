# Wie die Kalorien berechnet werden

Alle Kalorienwerte für Training in KinAttic, für jede Art von Aktivität: was gemessen
wird, welche Formel gilt, was die App annimmt und aus welcher Studie es stammt. Ist
eine Zahl eine eigene Festlegung der App und nicht aus einer Studie, steht das dabei.

Die Ergebnisse sind Schätzungen, keine medizinische Beratung. Für eine einzelne Person
und ein einzelnes Training können sie deutlich danebenliegen. Sie taugen besser zum
Vergleich deiner eigenen Wochen als dafür, auf die Kalorie genau zu planen, was du isst.

**Inhalt:** [Kurz gesagt](#kurz-gesagt) · [Aktive Kalorien](#aktive-kalorien-und-met) ·
[Deine Daten](#was-die-app-über-dich-verwendet) · [Herzfrequenz](#kalorien-aus-der-herzfrequenz) ·
[Gym](#gym-training) · [Gym-Übungen und MET](#gym-übungen-und-ihr-met) ·
[Rollentrainer](#fahrten-auf-dem-rollentrainer) · [Draußen](#fahrten-draußen) ·
[Läufe](#läufe-und-laufband) · [Von Hand](#von-hand-eingetragene-aktivitäten) ·
[Sport-Plugins](#sportarten-aus-plugins) · [Band](#trainings-von-band-oder-uhr) ·
[Der ganze Tag](#der-ganze-tag) · [Bekannte Grenzen](#bekannte-grenzen) ·
[Studien](#studien-und-quellen)

## Kurz gesagt

Die App nimmt die besten Daten, die eine Aktivität hat, in dieser Reihenfolge:

| Aktivität | 1. Wahl | 2. Wahl | Sonst |
| --- | --- | --- | --- |
| Gym-Training | Herzfrequenz, für die abgedeckte Zeit | | Intensität der Übung (MET), Gewicht und Zeit |
| Fahrt auf dem Rollentrainer | Leistung | Herzfrequenz | Keine aktiven Kalorien |
| Fahrt draußen | Leistungsmesser | Herzfrequenz | Tempo, Anstieg und Gewicht |
| Lauf oder Laufband | Herzfrequenz | | Tempo, Anstieg und Gewicht |
| Von Hand eingetragen | Die Kalorien, die du eingibst | Die Herzfrequenz eines Bands | MET, Anstrengung, Gewicht und Zeit |
| Sport-Plugin | Die Formel des Plugins, oft zuerst Herzfrequenz | | Oft MET |
| Band oder Uhr | Die gemeldeten aktiven Kalorien | Die durchschnittliche Herzfrequenz | Zählt nicht |

Jedes Training bekommt **einen** Wert. Haben Gurt, Band und Telefon es gemeinsam aufgezeichnet, werden ihre
Daten zuerst zusammengeführt und die Kalorien einmal aus dem Ergebnis berechnet, nie addiert.

Die Herzfrequenz wird nur verwendet, wenn das [Körperprofil](user-guide.md#ziele-und-körper)
ausgefüllt ist, denn die Formel braucht neben dem Gewicht auch Geschlecht, Alter und Größe.

## Aktive Kalorien und MET

Dein Körper verbraucht den ganzen Tag Energie, auch in Ruhe. Das zählt die App getrennt
([der ganze Tag](#der-ganze-tag)), ein Training bekommt also nur die Kalorien **über dem
Ruheverbrauch**, die **aktiven Kalorien**:

```
aktive kcal = gesamte kcal während der Aktivität - Ruhe-kcal in derselben Zeit
```

Ein **MET** sagt, wie viel Mal so viel wie Ruhe eine Aktivität kostet. 1 MET ist ruhiges
Sitzen, angesetzt mit 3,5 ml Sauerstoff pro kg und Minute, oder etwa 1 kcal pro kg
Körpergewicht und Stunde [1]. Also:

```
gesamte kcal = MET x Gewicht (kg) x Stunden
aktive kcal  = (MET - 1) x Gewicht (kg) x Stunden
```

Die MET-Werte stammen aus dem Compendium of Physical Activities [1] [2], einer Liste
gemessener Energiekosten. Laut den Autoren liefert es keinen genauen Wert für eine einzelne Person.

## Was die App über dich verwendet

| Wert | Woher er kommt | Wenn er fehlt |
| --- | --- | --- |
| Gewicht | Deine neueste Wiegung, egal aus welcher Quelle. Ein Gym-Training nimmt das Gewicht zu Beginn | 75 kg im Gym (oder dessen Einstellung) und bei Fahrten draußen; 70 kg bei Läufen, Fahrten auf dem Rollentrainer (oder die Einstellung unter Radfahren) und von Hand eingetragenen Aktivitäten. |
| Geschlecht, Geburtsjahr, Größe | Essen › Ziele und Körper › Körperprofil | Keine Kalorien aus der Herzfrequenz und kein Ruheverbrauch |
| Ruhepuls | Der neueste von Band oder Uhr | 60 bpm |

Läufe, Fahrten draußen und Trainings vom Band brauchen für die Herzfrequenz außerdem
eine Wiegung.

Der **Ruheverbrauch** ist die Gleichung von Mifflin-St Jeor [3], erstellt aus Messungen an
498 gesunden Erwachsenen:

```
Männer: kcal pro Tag = 10 x kg + 6,25 x cm - 5 x Alter + 5
Frauen: kcal pro Tag = 10 x kg + 6,25 x cm - 5 x Alter - 161
```

Die Beispiele auf dieser Seite rechnen mit einem Mann von 80 kg, 180 cm und 35 Jahren mit
einem Ruhepuls von 60 bpm. Sein Ruheverbrauch ist 1.755 kcal am Tag oder 1,22 kcal pro Minute.

## Kalorien aus der Herzfrequenz

Alle Aktivitäten teilen sich diese Rechnung.

**1. Beim Training** gilt die Gleichung von Keytel und anderen [4], erstellt mit 115 Personen,
die regelmäßig trainieren. Die App nimmt die Fassung, die deine VO2max nicht braucht:

```
Männer: kJ pro min = -55,0969 + 0,6309 x bpm + 0,1988 x kg + 0,2017 x Alter
Frauen: kJ pro min = -20,4022 + 0,4472 x bpm - 0,1263 x kg + 0,0740 x Alter
kcal pro min = kJ pro min / 4,184
```

**2. Bei niedriger Herzfrequenz** passt die Gleichung nicht, denn sie wurde beim Training
gemessen. Sie gilt ab 30 % deiner Herzfrequenzreserve und frühestens ab 90 bpm. Darunter
fällt der Verbrauch in gerader Linie, bis er bei deinem Ruhepuls den Ruheverbrauch erreicht.
Dieser Teil ist eine eigene Festlegung der App.

```
höchste Herzfrequenz = 208 - 0,7 x Alter                        [5]
beginnt bei          = Ruhepuls + 0,30 x (höchste - Ruhepuls), mindestens 90 bpm
```

**3. Aktive Kalorien** sind dieser Wert minus deinen Ruheverbrauch. Für die Beispielperson
beginnt die Gleichung bei 97 bpm:

| Herzfrequenz | Gesamte kcal pro Minute | Aktive kcal pro Minute | Aktive kcal pro Stunde |
| --- | --- | --- | --- |
| 60 | 1,2 | 0,0 | 0 |
| 90 | 5,9 | 4,6 | 279 |
| 120 | 10,4 | 9,2 | 552 |
| 140 | 13,4 | 12,2 | 733 |
| 160 | 16,4 | 15,2 | 914 |

**Wie Messwerte zusammengezählt werden.** Jeder Messwert gilt bis zum nächsten. Kommt der
nächste mehr als 10 Sekunden später, zählt die Lücke als "nicht abgedeckt", statt zu raten.
Gekoppelte Sensoren werden alle 5 Sekunden gespeichert, Fahrten auf dem Rollentrainer jede Sekunde.
Bei zwei Gurten nimmt die App den Mittelwert, wenn sie höchstens 10 % auseinanderliegen, sonst den,
der näher am vorherigen Wert liegt; bei drei oder mehr den mittleren.

**Mit einem Band.** Ein Gurt spürt jeden Schlag, darum zählt ein Band nur dort, wo kein Gurt etwas gemeldet hat.
Die beiden werden nie gemittelt. Bänder speichern alle paar Sekunden bis einmal pro Minute einen Wert. Zwei
davon, die höchstens 90 Sekunden auseinanderliegen, werden mit einer geraden Linie verbunden. Das passt, weil auch der Verbrauch
mit der Herzfrequenz in einer geraden Linie steigt. Eine längere Stille bleibt "nicht abgedeckt". Die
90 Sekunden sind eine eigene Festlegung der App.

**Wie gut das ist.** Die Gleichung erklärte in der Studie 73 % der Unterschiede zwischen den
Personen. Hitze, Kaffee, Stress, Müdigkeit und manche Medikamente ändern deine Herzfrequenz, ohne
deinen Verbrauch zu ändern.

## Gym-Training

### Ohne Herzfrequenz

1. Jede Übung hat einen MET ([Liste unten](#gym-übungen-und-ihr-met)). Diese Werte
   beschreiben normales Training, **Pausen zwischen den Sätzen eingeschlossen**.
2. Jeder abgehakte Satz beansprucht **3 Minuten** des Trainings mit seinem MET: der Satz plus
   Pause. Ein Satz auf Zeit, etwa eine Plank oder das Rudergerät, beansprucht seine Dauer plus 1 Minute.
3. Zeit, die kein Satz beansprucht (lange Pausen, Aufbauen), zählt als ruhiges Stehen, 1,3 MET.
4. Ist das Training kürzer als alle Ansprüche zusammen, bekommt jeder Satz denselben Anteil
   seiner Zeit.
5. Der Ruheverbrauch (1 MET für das ganze Training) wird abgezogen.

```
gesamte kcal = kg x (Summe aus MET x beanspruchte Stunden + 1,3 x übrige Stunden)
aktive kcal  = gesamte kcal - kg x Stunden des ganzen Trainings
```

**Kürzere Pausen.** Dieselben Sätze kosten fast gleich viel Energie, wenn du kürzer pausierst,
also muss jede Minute mehr zählen. Bei Haltom und anderen [6] dauerten 16 Sätze mit 20 Sekunden
Pause 13 Minuten und kosteten 242 kcal, mit 60 Sekunden 23 Minuten und 277 kcal, eine Stunde Erholung
eingeschlossen: 57 % der Zeit, 87 % der Energie. Farinatti und Castinheiras Neto [7] fanden bei der
gesamten Energie keinen Unterschied zwischen 1 und 3 Minuten Pause. Braucht ein Satz mit Pause
weniger als 150 Sekunden, hebt die App deshalb seinen MET an:

```
verwendeter MET = 1 + (MET - 1) x (Sekunden pro Satz / 150) ^ -0,75
```

So sinken die aktiven Kalorien eines Satzes nur mit der vierten Wurzel seiner Zeit. Die
Sekunden pro Satz zählen nie als weniger als 60, und der MET wird nie über 7,5 angehoben (hartes
Zirkeltraining [1]). Die Studien geben die Richtung vor; die genaue Kurve, die 150 Sekunden und die
Grenzen sind eigene Festlegungen der App. Sätze auf Zeit bleiben unverändert.

**Beispiel.** 15 Sätze, 80 kg: 3 Bankdrücken (6,0), 6 Rudern und Schulterdrücken (5,0),
6 Curls und Seitheben (3,5).

| Trainingsdauer | Sekunden pro Satz | Aktive Kalorien |
| --- | --- | --- |
| 60 min | 180, dazu 15 min Stehen | **222 kcal** |
| 45 min | 180 | **216 kcal** |
| 35 min | 140 | **177 kcal** |
| 20 min | 80 | **146 kcal** |

**Was die Schätzung nicht ändert:** das bewegte Gewicht, die Zahl der Wiederholungen und
Aufwärmsätze, die du nicht einträgst. Gewicht und Wiederholungen werden für deinen Fortschritt
gespeichert. Die Zeit läuft vom Start bis zum Ende; eine Pausetaste gibt es nicht.

### Mit Herzfrequenz

Hat ein Gurt oder ein Band mindestens 1 Minute abgedeckt, gilt für diese Zeit die
[Herzfrequenz](#kalorien-aus-der-herzfrequenz) und für den Rest die MET-Schätzung:

```
aktive kcal = kcal aus Herzfrequenz + MET-kcal x nicht abgedeckter Anteil des Trainings
```

Wenn du gegen ein Gewicht presst, steigt die Herzfrequenz stärker als der Sauerstoffverbrauch,
bei schwerem Training kann der Wert also zu hoch sein. Eine Studie mit acht leichten Übungen (12 bis 24 % des
Maximalgewichts) fand bei Schätzungen aus der Herzfrequenz einen mittleren Fehler von etwa 0,4 kcal pro
Minute [8]; schwere Sätze und die Gleichung dieser App hat sie nicht geprüft.

## Gym-Übungen und ihr MET

Jede Übung trägt ihren eigenen MET im Übungspaket (`exercises-standard.json`). Die Liste zeigt die
verwendeten Werte und welche Übungen sie haben. Später ergänzte Übungen fehlen hier vielleicht, werden aber
genauso berechnet.

Die kcal pro Minute sind aktive Kalorien für 80 kg, gerechnet auf die Minuten, die ein Satz beansprucht, Pause
eingeschlossen. Für ein anderes Gewicht: mal deine kg, geteilt durch 80.

- **MET 2,3** (1,7 kcal/min): Isometrische Nackenübung, seitlich; Isometrische Nackenübung, vorne und hinten; Nackenstrecken mit Band. *Dehnen (02101) [1], nach Ähnlichkeit.*
- **MET 2,8** (2,4 kcal/min): Adduktoren-Drücken mit Ball, Außenrotation am Kabelzug, Außenrotation in Seitenlage, Außenrotation mit Band, Band Pull-Apart, Bird Dog (Vierfüßlerstand), Clamshells (Muschel), Cuban Press, Dead Bug (Käfer), Donkey Kicks (Beinheben im Vierfüßlerstand), Einbeiniges Wadenheben, Fersentipper, Fingerhantel, Fire Hydrant (seitliches Beinheben kniend), Frog Pumps, Glute Kickback mit Band, Hollow Hold (Schiffchen), Hüftabduktion sitzend mit Band, Hüftheben auf der Stufe (Hip Hike), Innenrotation am Kabelzug, Innenrotation mit Band, Innenschenkelheben in Seitenlage, Kettlebell Arm Bar, Nackenbeugen im Liegen, Nackenmaschine, Nackenstrecken im Liegen, Nackenstrecken mit Kopfgeschirr, Rückenstrecken auf dem Gymnastikball, Scaption mit Kurzhanteln, Scheiben mit den Fingern halten, Schienbeinheben (Tibialis Raise), Schienbeinziehen mit Band, Schulterblatt-Klimmzüge, Schulterblatt-Liegestütz, Seitliches Beinheben im Liegen, Seitstütz, Superman halten, Toter Hang, Umgekehrte Plank, Umgekehrter Schneeengel, Unterarmdrehung mit Kurzhantel, Unterarmstütz, Wadendrücken mit Band, Wadenheben halten, Wadenheben ohne Gewicht, Wandsitzen, Y-Heben am Kabelzug, Y-Heben in Bauchlage. *Leichte Calisthenics, dort ist die Plank genannt (02024) [1]. Die anderen nach Ähnlichkeit.*
- **MET 3,5** (3,3 kcal/min): Adduktorenmaschine, Arnold Press, Aufrechtes Rudern, Aufrechtes Rudern am Kabelzug, Aufrechtes Rudern mit Band, Aufrechtes Rudern mit Kurzhanteln, Bauchmaschine, Beinbeuger, Beinbeuger mit Band, Beinbeuger mit Kurzhantel, Beinbeuger sitzend, Beinbeuger stehend am Kabelzug, Beinbeuger-Maschine stehend, Beinstrecken mit Band, Beinstrecker, Bizepscurl am hohen Kabelzug, Bizepsmaschine, Bottoms-up-Drücken mit Kettlebell, Breiter Latzug, Breites Rudern am Kabelzug, Brustdrücken am Kabelzug im Stehen, Brustdrücken mit Band, Brustgestütztes Rudern mit Kurzhanteln, Brustpresse, Butterfly, Cable Lift (tief nach hoch), Cable Pull-Through (Hüftstrecken am Kabel), Curls mit Band, Dip-Maschine, Donkey-Calf-Raise-Maschine, Drag-Curls, Einarmiger Kabelzug-Crossover, Einarmiger Latzug, Einarmiges Kurzhantelrudern, Einarmiges Rudern am Kabelzug, Einarmiges Schulterdrücken, Einarmiges Trizepsdrücken am Kabelzug, Einarmiges Trizepsstrecken über Kopf, Einbeiniger Beinstrecker, Einbeiniges Wadenheben mit Kurzhantel, Enger Curl mit SZ-Stange, Face Pull, Face Pull mit Band, French Press, Frontheben, Frontheben am Kabelzug, Frontheben mit Band, Frontheben mit Scheibe, Glute Bridge mit Band, Glute-Kickback-Maschine, Good Morning im Sitzen, Good Mornings mit Band, Halo mit Hantelscheibe, Hammer-Curls mit Seil am Kabelzug, Hammercurl, Hammercurl auf der Schrägbank, Hammercurl mit Band, Hammercurl quer zum Körper, Handgelenkcurl, Handgelenkcurl am Kabelzug, Handgelenkcurl hinter dem Rücken, Handgelenkcurl mit Langhantel, Handgelenkroller, Hintere Schulter am Kabelzug, Hip Thrust mit Kurzhantel, Hohe Rudermaschine, Hohes Rudern am Kabelzug im Knien, Holzhacker am Kabelzug, Holzhacker mit Band, Hüftabduktion, Hüftabduktion am Kabelzug, Hüftabduktion stehend mit Band, Hüftadduktion am Kabelzug, Hüftadduktion mit Band, Kabel-Crunch, Kabel-Kickback, Kabelcurl, Kabelcurl hinter dem Körper, Kabelfliegende von unten nach oben, Kabelzug-Crossover, Kettlebell Halo, Kettlebell Pullover, Kettlebell-Curl, Kettlebell-Rudern, Kickback am Kabelzug mit gebeugtem Knie, Kickbacks mit Kurzhantel, Knieheben am Kabelzug, Konzentrationscurl, Kreuzheben mit Band, Kurzhantel-Curl, Kurzhantel-Fliegende, Kurzhantel-Schulterdrücken, Kurzhantel-Shrugs, Kurzhantelrudern auf der Schrägbank, Langhantel-Curl, Latziehen, Latzug im Untergriff, Latzug mit Band, Latzug mit engem Griff, Latzug mit gestreckten Armen, Lenkrad mit Hantelscheibe, Liegendes Trizepsstrecken am Kabelzug, Liegendes Trizepsstrecken mit Kurzhanteln, Monster Walk, Negativ-Brustpresse, Pallof Press, Pallof Press mit Band, Pullover-Maschine, Reverse Butterfly, Reverse Crunch am Kabelzug, Reverse Curl am Kabelzug, Reverse Curl mit Hantelscheibe, Reverse Curl mit Kurzhanteln, Reverse Curl mit SZ-Stange, Reverse Curls, Reverse Fly im Sitzen, Reverse Fly mit Band, Reverse Flys, Rückenstrecker-Maschine, Rudermaschine sitzend (Kraftgerät), Rudern am Kabelzug sitzend, Rudern für die hintere Schulter mit Seil, Rumpfdrehmaschine, Rumpfdrehung am Kabelzug, Schrägbank-Curls mit Kurzhanteln, Schrägbankdrücken an der Maschine, Schrägbankfliegende am Kabelzug, Schräge Fliegende mit Kurzhanteln, Schulterdrücken am Kabelzug, Schulterdrücken an der Maschine, Schulterdrücken mit Band, Schulterheben am Kabelzug, Schulterheben an der Maschine, Schulterheben an der Multipresse, Schulterheben auf der Schrägbank, Schulterheben mit Band, Schulterheben mit Kettlebells, Schulterheben mit Langhantel, Schulterheben mit Langhantel hinter dem Rücken, Schulterheben mit Langhantel über Kopf, Schulterheben mit Trap Bar, Scottcurl, Scottcurl am Kabelzug, Scottcurl mit Kurzhantel, Scottcurl-Maschine, Seitbeugen am Kabelzug, Seitbeugen mit Kurzhantel, Seitheben, Seitheben am Kabelzug, Seitheben an der Maschine, Seitheben mit Band, Seitliche Schritte mit Band, Sitzendes Rudern mit Band, Spider-Curls, Svend Press mit Scheibe, SZ-Curls, T-Bar-Rudern mit Brustpolster, Tate Press, Trizeps-Kickback am Kabelzug, Trizepsdrücken am Kabel, Trizepsdrücken im Untergriff, Trizepsdrücken mit Band, Trizepsdrücken mit Seil, Trizepsdrücken mit V-Griff, Trizepsmaschine, Trizepsstrecken über Kopf, Trizepsstrecken über Kopf am Kabelzug, Trizepsstrecken über Kopf mit Band, Trizepsstrecken über Kopf mit Kettlebell, Trizepsstrecken über Kopf mit SZ-Stange, Überzüge mit Kurzhantel, Umgekehrte Handgelenk-Curls, Umgekehrter Handgelenkcurl mit Langhantel, Wadenheben am Kabelzug, Wadenheben an der Beinpresse, Wadenheben an der Multipresse, Wadenheben im Sitzen mit Langhantel, Wadenheben mit Langhantel, Wadenheben sitzend, Wadenheben stehend, Wadenmaschine stehend, Zottman-Curls. *Krafttraining, mehrere Übungen, 8 bis 15 Wiederholungen (02054) [1].*
- **MET 3,8** (3,7 kcal/min): Ab-Wheel-Rollout, Ausfallschritt ohne Gewicht, Ausfallschritt rückwärts ohne Gewicht, Bankdips, Bären-Plank, Bauchrollen mit Langhantel, Beinbeuger am Schlingentrainer, Beinbeuger mit Gleitern, Beinbeuger mit Gymnastikball, Beinheben im Hang, Beinheben im Liegen, Bizepscurl am Schlingentrainer, Breite Liegestütze, Copenhagen Plank, Crunch, Crunch auf dem Gymnastikball, Diamant-Liegestütz, Einbeinige Glute Bridge, Einbeiniger Hip Thrust, Erhöhte Liegestütze, Fahrrad-Crunches, Flatterkicks, Fliegende am Schlingentrainer, Glute Bridge, Glute Bridge auf dem Gymnastikball, Glute-Ham Raise, Gymnastikball-Übergabe, Hamstring Walkout, Handstand an der Wand halten, Hängen am Handtuch, Kettlebell um den Körper kreisen, Kettlebell Windmill (Windmühle), Klappmesser (V-ups), Klimmzug mit Band, Knicks-Ausfallschritt (Curtsy Lunge), Knieanziehen am Schlingentrainer, Knieanziehen auf dem Gymnastikball, Kniebeuge mit Band, Kniebeuge ohne Gewicht, Knieheben im Hang, Knieheben im Stützgerät, Kosaken-Kniebeuge, L-Sitz, Landmine-Rotation, Liegestütz, Liegestütz mit Band, Liegestütze auf den Knien, Liegestütze mit erhöhten Füßen, Negative Klimmzüge, Nordic Curl, Pike-Liegestütz, Plank auf dem Gymnastikball, Plank hoch und runter, Plank mit Kettlebell-Ziehen, Plank mit Schultertippen, Raupe (Inchworm), Rückenstrecken, Rudern am Schlingentrainer, Rumpfdrehen mit Hantelscheibe, Russian Twist, Russian Twist mit Kettlebell, Russian Twist mit Kurzhantel, Russian Twist mit Medizinball, Scheibenwischer im Liegen, Scherenschlag, Schräger Crunch, Schräges Knieheben im Hang, Seitlicher Ausfallschritt, Seitstütz mit Hüftsenken, Sissy Squat, Sit-up, Sit-ups auf der Negativbank, Split Squat (Kniebeuge in Schrittstellung), Split Squat am Schlingentrainer, Step-ups ohne Gewicht, Stern-Seitstütz, Stir the Pot (Plank-Kreise auf dem Ball), Stütz an Ringen, Trizepsstrecken am Schlingentrainer, Trizepsstrecken mit Körpergewicht, Tuck Crunch, Umgekehrte Crunches, Umgekehrte Hyperextension, Umgekehrtes Rudern, Unterstützte Klimmzüge, Wandkniebeuge mit Gymnastikball, Y-Fly am Schlingentrainer. *Mittlere Calisthenics: Liegestütze, Sit-ups, Ausfallschritte (02022) [1].*
- **MET 5,0** (5,3 kcal/min): Ausfallschritt mit Kettlebell-Durchreichen, Ausfallschritt rückwärts, Bankdrücken an der Multipresse, Beinpresse, Beinpresse mit breitem Stand, Beinpresse mit engem Stand, Belt Squat (Gürtelkniebeuge), Bodendrücken mit Kurzhanteln, Bodendrücken mit Langhantel, Box Step-over, Bulgarische Kniebeuge, Crosstrainer, Curtsy Lunge mit Kurzhanteln, Doppeltes Kettlebell-Drücken, Einarmiges Kurzhantel-Bankdrücken, Einarmiges Landmine-Rudern, Einbeinige Beinpresse, Einbeinige Kniebeuge mit Schlingentrainer, Einbeiniges Kreuzheben mit Kettlebell, Einbeiniges rumänisches Kreuzheben, Einseitiges Tragen (Suitcase Carry), Enges Bankdrücken, Enges Bankdrücken an der Multipresse, Enges Kurzhanteldrücken (Squeeze Press), Entengang, Farmer's Carry mit Kettlebells, Farmer's Walk, Frontkniebeuge mit Kurzhanteln, Frontkniebeuge mit zwei Kettlebells, Gehende Ausfallschritte, Glute Bridge mit Langhantel, Goblet Squat, Good Morning, Hackenschmidt-Maschine, Hip Thrust, Hip Thrust an der Multipresse, Hip-Thrust-Maschine, JM Press, Kettlebell Goblet Squat, Kettlebell Gorilla Row, Kettlebell Rack Carry, Kettlebell Renegade Row, Kettlebell-Acht, Kettlebell-Ausfallschritt, Kettlebell-Bodendrücken, Kettlebell-Drücken, Kettlebell-Drücken im Wechsel, Kniebeuge am Kabelzug, Kniebeuge an der Multipresse, Kniebeuge mit Kurzhanteln, Kniebeuge mit umarmtem Sandsack, Kofferkreuzheben mit Kettlebell, Krebsgang, Kreuzheben mit gestreckten Beinen, Kreuzheben mit Kettlebell, Kreuzheben mit Kurzhanteln, Kurzhantel-Ausfallschritt, Kurzhantel-Bankdrücken, Kurzhantel-Bankdrücken im Neutralgriff, Kurzhantel-Schrägbankdrücken, Landmine-Ausfallschritt rückwärts, Landmine-Drücken, Landmine-Kniebeuge, Langhantelrudern im Untergriff, Liegeergometer, Meadows Row, Negativ-Bankdrücken mit Kurzhanteln, Pendlay-Rudern, Pendulum-Squat-Maschine, Renegade Row, Rudern an der Multipresse, Rudern mit Schlitten, Rumänisches Kreuzheben, Rumänisches Kreuzheben am Kabelzug, Rumänisches Kreuzheben an der Multipresse, Rumänisches Kreuzheben mit Kurzhanteln, Sandsack tragen, Schrägbankdrücken an der Multipresse, Schulterdrücken an der Multipresse, Schulterdrücken mit Langhantel, Schulterdrücken mit Langhantel im Sitzen, Seal Row (Rudern in Bauchlage), Seitlicher Ausfallschritt mit Kettlebell, Seitlicher Ausfallschritt mit Kurzhanteln, Seitlicher Step-up mit Kurzhanteln, Split Squat an der Multipresse, Split Squat mit Kettlebell, Split Squat mit Langhantel, Step-up, Step-up mit Kettlebell, Step-up mit Langhantel, Sumo-Kniebeuge, Sumo-Kniebeuge mit Kettlebell, T-Bar-Rudern, Tragen mit Trap Bar, Tragen über Kopf, Turkish Get-up, Überkopfkniebeuge mit Kettlebell, Vorgebeugtes Rudern, Vorgebeugtes Rudern mit zwei Kurzhanteln, Z-Press. *Kniebeugen und Kreuzheben (02052) [1]. Der Crosstrainer hat einen eigenen Eintrag (02048) [2]. Drücken, Rudern, Ausfallschritte und Tragen nach Ähnlichkeit.*
- **MET 5,3** (5,7 kcal/min): Gehen auf dem Laufband mit Steigung. *Bergauf gehen bei 1 bis 5 % Steigung (17034) [1].*
- **MET 5,8** (6,4 kcal/min): Schattenboxen. *Eine Einschätzung der App.*
- **MET 6,0** (6,7 kcal/min): Ausfallschritt mit Langhantel, Ausfallschritt rückwärts mit Langhantel, Bankdrücken, Baumstammdrücken, Box-Kniebeuge, Breites Bankdrücken, Clean and Press, Doppelter Kettlebell Clean, Frontkniebeuge, Hackenschmidt-Kniebeuge mit Langhantel, High Pull mit Langhantel, Jefferson-Kreuzheben, Kettlebell Clean (Umsetzen), Kettlebell Clean and Press, Kettlebell Dead Clean (vom Boden), Kettlebell Jerk (Stoßen), Kettlebell Push Press, Kettlebell Sumo High Pull, Kettlebell Thruster, Kniebeuge, Kniebeuge mit Pause, Kniebeuge und Drücken mit Medizinball, Kreuzheben, Kreuzheben mit Erhöhung, Kreuzheben mit Hexbar, Kreuzheben mit Reißgriff, Kurzhantel-Snatch, Kurzhantel-Thruster, Landmine Clean and Press, Negativbankdrücken, Power Clean, Push Jerk, Push Press mit Kurzhanteln, Rack Pull (Teilkreuzheben), Reißen aus dem Hang, Reißen mit Langhantel, Schrägbankdrücken, Schwungdrücken (Push Press), Split Jerk (Stoßen im Ausfallschritt), Sumo-Kreuzheben, Thruster mit Langhantel, Überkopfkniebeuge, Umsetzen aus dem Hang, Umsetzen mit Kurzhanteln, Umsetzen und Drücken mit Kurzhanteln, Umsetzen und Stoßen, Zercher-Kniebeuge. *Intensives Hanteltraining, Kraftdreikampf oder Bodybuilding (02050) [1].*
- **MET 6,8** (7,7 kcal/min): Heimtrainer. *Heimtrainer mit 101 bis 125 Watt (01224) [1].*
- **MET 7,5** (8,7 kcal/min): Anfersen, Archer-Liegestütze, Atlasstein heben, Bärengang, Battle Ropes, Box Jump (Kastensprung), Breite Klimmzüge, Brustpass mit Medizinball, Burpee, Commando-Klimmzug, Devil's Press, Dips an Ringen, Dips für die Brust, Dragon Flag, Einarmiger Liegestütz, Einbeinige Kniebeuge mit Kettlebell, Fallout am Schlingentrainer, Froschsprung, Gesprungene Ausfallschritte, Hampelmann, Handstand-Liegestütze, Handtuch-Klimmzug, Hantelscheibe vom Boden über Kopf, Hindu-Liegestütz, Hocksprung, Klatsch-Liegestütze, Klimmzüge, Klimmzüge im neutralen Griff, Klimmzüge im Untergriff, Kniehebelauf auf der Stelle, Koordinationsleiter, Kurzhantel-Swing, L-Sitz-Klimmzug, Laufen auf der Stelle, Liegestütz am Schlingentrainer, Liegestütz an Ringen, Liegestütz auf dem Medizinball, Liegestütz mit Füßen auf dem Gymnastikball, Man Maker, Medizinball-Slams, Mountain Climbers, Muscle-up, Pike am Schlingentrainer, Pike auf dem Gymnastikball, Pistol Squat (einbeinige Kniebeuge), Plank Jacks, Pseudo-Planche-Liegestütz, Reifen umwerfen (Tire Flip), Rotationswurf mit Medizinball, Rückwärtswurf über Kopf mit Medizinball, Rudergerät, Sandsack schultern, Scheibenwischer im Hang, Schlitten rückwärts ziehen, Schlitten schieben, Seilklettern, Seitliche Sprünge, Seitlicher Medizinball-Slam, Shrimp Squat, Skater Jumps (Eisläufersprünge), Ski-Ergometer, Spiderman-Liegestütz, Sprungkniebeuge, Squat Thrusts (Hockstrecksprung ohne Sprung), Standweitsprung, Sternsprung, T-Liegestütz, Tiefsprung, Trizeps-Dips am Barren, Vorschlaghammer schwingen, Wall Balls, Wall Walk, Yoke Walk, Zehen zur Stange (Toes to Bar). *Intensive Calisthenics (02020) und Rudergerät mit 100 bis 149 Watt (02072) [1]. Sprünge, Schlitten, Reifen und Seilklettern nach Ähnlichkeit. Ebenso der Ski-Ergometer: Das Compendium nennt 10,5 für langsamen bis mittleren Doppelstockschub (02082).*
- **MET 8,0** (9,3 kcal/min): Airbike. *Heimtrainer mit 126 bis 150 Watt (01228) [1].*
- **MET 9,3** (11,1 kcal/min): Laufband, Pendellauf, Treppensteiger (Stepper). *Treppensteiger (02065) und Laufen mit 9,7 km/h (12050) [1]. Die übrigen nach Ähnlichkeit.*
- **MET 9,8** (11,7 kcal/min): Doppelter Kettlebell Swing, Einarmiger Kettlebell Swing, Kettlebell Clean and Jerk, Kettlebell High Pull, Kettlebell Snatch (Reißen), Kettlebell Swing, Kettlebell Swing mit Handwechsel, Kettlebell Swing über Kopf, Laufen auf dem Curved Treadmill. *Kettlebell-Swings (02058) [1]. Die übrigen nach Ähnlichkeit.*
- **MET 11,8** (14,4 kcal/min): Double Unders (Doppelsprünge), Seilspringen. *Seilspringen, 100 bis 120 Sprünge pro Minute (15551) [1]. Die übrigen nach Ähnlichkeit.*

Welche Übung zu welchem Eintrag gehört, hat die App selbst festgelegt, denn das Compendium
enthält nur wenige einzelne Übungen.

**Deine eigenen Übungen** bekommen 7,5 bei der Muskelgruppe Cardio, 3,8 bei Wiederholungen mit
Körpergewicht, 2,8 bei Rumpfübungen auf Zeit und sonst 3,5. Eine mit KI erstellte Übung
nimmt den MET, den die KI aus dem Compendium nennt, wenn er zwischen 1,5 und 16 liegt. Eine aus den freien
Übungsdatenbanken kann auch 2,3 (Dehnen), 5,0 (Verbundübungen für Beine, Rücken oder den ganzen Körper), 6,0
(Kraftdreikampf, Gewichtheben, Strongman), 7,5 (Plyometrie) oder 9,8 (Verbundübungen mit Kettlebell)
bekommen. Eine Übung, die du hinzugefügt hast, behält den MET von damals.

## Fahrten auf dem Rollentrainer

**Mit Leistung** (vom Rollentrainer oder einem Leistungsmesser). Die Arbeit an den Pedalen wird
einmal pro Sekunde gemessen:

```
Arbeit in kJ = Summe der Watt, Sekunde für Sekunde / 1000
aktive kcal  = Arbeit in kJ - Ruhe-kcal der Fahrzeit
```

Warum 1 kJ Arbeit als 1 kcal zählt: Etwa 24 % der verbrauchten Energie kommen an den Pedalen an
(Bruttowirkungsgrad), und 1 kcal sind 4,184 kJ, also 1 / 0,24 / 4,184 = 0,996. Die 24 % sind ein
üblicher runder Wert und eher hoch: Studien maßen 18,4 bis 21,4 % bei 150 Watt [9] und 21,1 % bei
Elite-Triathleten [10]. Bei 20 % würdest du insgesamt etwa 20 % mehr verbrauchen, als die App zeigt.

**Beispiel.** Eine Stunde mit 150 Watt sind 540 kJ. Minus 73 kcal Ruheverbrauch: **467 kcal**.

**Ohne Leistung** gilt die Herzfrequenz von Gurt oder Band, wenn sie mindestens 1 Minute abgedeckt hat.
Bei einer Fahrt mit Leistung ergänzt ein Band nur seine Herzfrequenz; die Kalorien bleiben. Nicht
abgedeckte Zeit zählt hier nichts. Ohne Körperprofil wird bei einer Fahrt mit Leistung kein Ruheverbrauch
abgezogen, der Wert ist dann etwas zu hoch. Pausen zählen nicht. Die Kalorien in einer exportierten
TCX-Datei sind die gesamten, nicht die aktiven.

## Fahrten draußen

1. **Leistungsmesser**, wenn er mindestens die Hälfte der Zeit in Bewegung abgedeckt hat: wie auf dem
   Rollentrainer. Lücken werden mit der durchschnittlichen Leistung gefüllt.
2. **Herzfrequenz**, wenn sie mindestens die Hälfte der Zeit in Bewegung abgedeckt hat. Lücken werden
   mit dem durchschnittlichen Verbrauch der Fahrt gefüllt. Liefert dein Band seine Herzfrequenz erst später, werden
   die Kalorien neu berechnet, außer die Fahrt hat Leistung.
3. Sonst **Tempo und Anstieg**, mit dem Durchschnittstempo je 30 Sekunden:

| Tempo | MET |
| --- | --- |
| Unter 3 km/h | 1,0 |
| 3 bis 16 km/h | 4,0 |
| 16,1 bis 19,2 km/h | 6,8 |
| 19,3 bis 22,4 km/h | 8,0 |
| 22,5 bis 25,6 km/h | 10,0 |
| 25,7 bis 30,5 km/h | 12,0 |
| Ab 30,6 km/h | 16,8 |

```
aktive kcal = Summe aus (MET - 1) x kg x Stunden + Anstieg
Anstieg     = (kg + 10) x 9,81 x Höhenmeter / 0,24 / 4184
```

Die MET sind die Werte des Compendiums für Radfahren auf der Straße [1]. Der Anstieg ist die
physikalische Arbeit, dich und ein Rad von 10 kg mit 24 % Wirkungsgrad zu heben. Ihn zu den Tempo-MET zu
addieren, ist eine eigene Festlegung der App.

Die Distanz kommt von einem Radsensor, wenn es einen gibt, sonst vom GPS des Bands, wenn es die Fahrt auch
aufgezeichnet hat, sonst vom Telefon. Es gelten dieselben Regeln wie bei [Läufen](#läufe-und-laufband).

**Beispiel.** Eine Stunde mit 20 km/h und 300 Höhenmetern bei 80 kg: 560 + 264 = **824 kcal**. Das
Tempo sagt bei Wind, in der Gruppe oder bergab wenig über die Anstrengung, darum macht ein Gurt oder
Leistungsmesser hier viel aus.

## Läufe und Laufband

1. **Herzfrequenz**, wenn sie mindestens die Hälfte der Zeit in Bewegung abgedeckt hat. Lücken werden
   mit dem durchschnittlichen Verbrauch des Laufs gefüllt.
2. Sonst **Tempo und Anstieg**, mit den Gleichungen des American College of Sports Medicine
   (ACSM) [11], ohne den Ruheanteil:

```
ab 8 km/h (134 m/min): Sauerstoff = 0,2 x Meter pro Minute
langsamer (Gehen):     Sauerstoff = 0,1 x Meter pro Minute
Anstieg:               Sauerstoff = 0,9 x Höhenmeter
aktive kcal = Sauerstoff (ml pro kg) x kg / 1000 x 5
```

Für Spaziergänge, die im Tab Laufen aufgezeichnet werden, gelten dieselben Regeln.

**Wessen Distanz.** Hat das Band den Lauf mit eigenem GPS aufgezeichnet, geht seine Strecke der des Telefons vor:
Die App nimmt an, dass ein Band am Handgelenk freiere Sicht zum Himmel hat als ein Telefon in der Tasche.
Die des Telefons bleibt, wenn die des Bands

- über 5 % mehr der Zeit auslässt als die des Telefons,
- an mehr als 2 % ihrer Punkte springt oder
- eine Distanz ergibt, die mehr als 15 % von einer lückenlosen Strecke des Telefons abweicht.

Kurze Stücke, die dem Band fehlen, werden mit der Distanz des Telefons gefüllt. Der Anstieg kommt immer vom
Telefon. Diese Grenzen sind eigene Festlegungen der App.

Sauerstoff wird mit 5 kcal pro Liter in Energie umgerechnet. Einfach gesagt: Laufen kostet
**1 kcal pro kg und km**, egal wie schnell, Gehen die Hälfte, und je 100 Höhenmeter kommen 0,45 kcal
pro kg dazu.

**Beispiel.** 10 km in einer Stunde mit 100 Höhenmetern bei 80 kg: 800 + 36 = **836 kcal**.

Am besten passen die Gleichungen über 8 km/h und zwischen 3 und 6 km/h. Langsames Joggen dazwischen
zählt als Gehen, der Wert ist dann zu niedrig. Das ACSM rechnet beim Gehen bergauf mit 1,8; die App nimmt für beides
0,9, also sind auch steile Wanderungen zu niedrig. Die Steigung eines Laufbands ist nicht bekannt und zählt
nicht. Korrigierst du am Ende die Strecke eines Laufband-Laufs, passen sich die Kalorien an. Der Anstieg
kommt aus der GPS-Höhe, geglättet und in Schritten von mindestens 3 m gezählt.

## Von Hand eingetragene Aktivitäten

Gibst du die Kalorien selbst ein, gelten sie unverändert. Sonst:

```
aktive kcal = (MET x Anstrengung - 1) x kg x Stunden
Anstrengung: leicht 0,75, mittel 1,0, hart 1,25
```

Die drei Faktoren für die Anstrengung sind eigene Festlegungen der App.

Hat dein Band während mindestens der Hälfte der Aktivität deine Herzfrequenz gemessen, ersetzt die
[Rechnung aus der Herzfrequenz](#kalorien-aus-der-herzfrequenz) diese Schätzung. Kalorien oder eine Herzfrequenz, die du
eingegeben hast, bleiben.

| Aktivität | MET | Verglichen mit dem Compendium 2024 [1] |
| --- | --- | --- |
| Fußball | 7,0 | Gleich: Freizeit, 7,0 (ein Wettkampfspiel hat 9,5) |
| Futsal | 7,8 | Gleich |
| Basketball | 7,5 | Gleich: allgemein. Ein Spiel hat 8,0 |
| Tennis | 6,8 | Gleich: allgemein. Einzel 8,0, Doppel 4,5 bis 6,0 |
| Padel | 6,0 | Nicht enthalten. Eigene Schätzung der App |
| Volleyball | 4,0 | Gleich. Wettkampf 6,0 |
| Badminton | 5,5 | Gleich: Freizeitspiel. Wettkampf 7,0 |
| Schwimmen | 6,0 | Gleich: gemütlich. Bahnen 5,8 bis 9,8 |
| Wandern | 6,0 | Gleich |
| Gehen | 3,8 | Gleich: bei 4,5 bis 5,5 km/h |
| Radfahren | 7,0 | Gleich: allgemein |
| Tanzen | 5,0 | Wie mittlerer Volkstanz. Andere Arten 3,8 bis 9,8 |
| Yoga | 2,3 | Gleich |
| Kampfsport | 7,5 | Zwischen 5,3 (Anfänger) und 10,3 (mittleres Tempo) |
| Klettern | 7,0 | Zwischen 5,8 (leicht bis mittel) und 7,3 (schwierig) |
| Sonstiges | 5,0 | Eigener Mittelwert der App |

**Beispiel.** Eine Stunde Fußball bei 80 kg: leicht **340 kcal**, mittel **480 kcal**, hart
**620 kcal**.

## Sportarten aus Plugins

Eine installierte Sportart bringt ihre eigene Formel mit. Sie kann Minuten, Anstrengung, Gewicht,
Strecke, deine Antworten und die [Kalorien aus der Herzfrequenz](#kalorien-aus-der-herzfrequenz) der App
verwenden. Die App hält das Ergebnis zwischen 0 und 24 kcal pro kg und Stunde, also 25 MET, mehr als jede
Sportart im Compendium. Wird eine Einheit live verfolgt, müssen Sensoren mindestens die Hälfte der Zeit
abdecken, damit der Herzfrequenzwert für die ganze Einheit gilt.

Hat dein Band mindestens 80 % einer mit dem Telefon verfolgten Einheit abgedeckt, läuft die Formel des Plugins
nach der Synchronisierung noch einmal, mit seiner Herzfrequenz dort, wo kein Gurt gemessen hat. Bei einer von
Hand eingetragenen Einheit reicht die Hälfte.

Das Tennis-Beispiel nimmt die Herzfrequenz, wenn es eine gibt, sonst MET 8,0 für Einzel, 4,5 für Doppel
und 5,0 für Training, ohne die Pausen. Die Formel jedes Plugins steht in seiner Datei; siehe
[Plugin API](plugin-api.md#sport-plugins).

### Fußball

Das [Fußball-Beispiel](../../plugins/examples/soccer.fittrack) berechnet die Energie jeder Sekunde,
denn Stehen, Gehen und Sprinten brauchen sehr unterschiedlich viel. Es nimmt das Erste, was es davon hat:

1. **Herzfrequenz**, mit der [Formel der App](#kalorien-aus-der-herzfrequenz). Sie erfasst auch Anstrengung,
   die man an der Bewegung nicht sieht, etwa Zweikämpfe, Sprünge und die Erholung nach einem Sprint.
2. **Bewegung**, aus dem GPS-Tempo und wie schnell es sich ändert. Das ist das Modell der *metabolischen Leistung* von
   di Prampero und Osgnach [15], mit den Laufkosten von Minetti und Pavei [16]: In der Ebene zu
   beschleunigen kostet so viel wie bergauf zu laufen.
3. **Zeit**, wenn beides nicht gemessen wird: `(MET x Anstrengung - 1) x kg x Stunden`, mit MET 9,5 für ein
   Wettkampfspiel, 7,0 für Freundschaftsspiel oder Training, 7,8 für Futsal und 3,5 für Gehfußball [1].

In den Einstellungen des Plugins kann die Bewegung an erster Stelle stehen.

```
Steigung = (Beschleunigung + 0,0037 x Tempo²) / 9,81
W pro kg = Tempo x Kosten(Steigung) x √(Steigung² + 1)
Laufen   = 4,66 x e^(-4 x Steigung) + 39,5 x Steigung      beim Beschleunigen oder gleichmäßig
           4,66 x e^(13 x Steigung) - 8,34 x Steigung      beim Abbremsen
```

Langsame Bewegung nutzt die Formeln des Modells für das Gehen. Die Formeln werden gegen
**floodlight** geprüft, eine quelloffene Bibliothek für Spieldaten [17]. Sie rechnet mit 3,6 J pro kg und
Meter bei gleichmäßigem Laufen; das Plugin nimmt 4,66, für Laufen auf Rasen [18].

| Phase, bei 80 kg | W pro kg | Aktive kcal pro Minute |
| --- | --- | --- |
| Gehen, 5 km/h | 3,2 | 3,6 |
| Traben, 10 km/h | 13,1 | 15,0 |
| Laufen, 17 km/h | 22,9 | 26,2 |
| Hohes Tempo, 22 km/h | 30,3 | 34,8 |
| Sprinten, 27 km/h | 38,4 | 44,1 |
| Bei 10 km/h, mit 2 m/s² beschleunigt | 29,0 | 33,2 |

- **Bewegung allein liegt zu niedrig.** In einer Studie fehlten ihr 29 % der gemessenen Energie bei Übungen
  mit dem Ball und 85 % in den Pausen dazwischen [19]. Deshalb kommt die Herzfrequenz zuerst.
- Stehen zählt mindestens 0,3 kcal pro kg und Stunde. Auf Sand kostet Laufen das 1,6-Fache und Gehen das
  2,1-Fache, die [üblichen Angaben](https://www.livescience.com/why-is-it-so-hard-to-walk-on-sand)
  (Gehen 2,1 bis 2,7). Die erste Zahl und die Wahl der niedrigeren stammen vom Plugin selbst.
- **In der Halle** gibt es kein GPS, daher kommt das Tempo aus den Schritten: je 0,7 m bis 140 pro Minute, darüber
  die Länge aus den Einstellungen (anfangs 1 m). Beide Längen hat das Plugin selbst gewählt.
- **Mit Band und ohne Handy** kommen die Live-Werte aus der Herzfrequenz und den Schritten des Bands, mit denselben
  Schrittlängen. Sobald das Band synchronisiert ist, wird jede Sekunde mit diesen Formeln aus seiner Aufzeichnung neu
  berechnet. Das Tempo kommt dann aus den Punkten seiner GPS-Route, geglättet mit der Sekunde davor und danach.

## Trainings von Band oder Uhr

Trainings aus Health Connect oder von einem direkt verbundenen Huawei-Band behalten die **aktiven Kalorien,
die das Band oder seine App gemeldet hat**.
KinAttic kennt deren Formel nicht und ändert den Wert nicht. Gibt es keinen, aber eine durchschnittliche
Herzfrequenz, gilt die [Rechnung aus der Herzfrequenz](#kalorien-aus-der-herzfrequenz) für die ganze Dauer.
Beispiel: 45 Minuten mit durchschnittlich 140 bpm ergeben **550 kcal**. Ohne beides zählt das Training als
Zeit, aber ohne Kalorien.

Hat das Band ein Training aufgezeichnet, das du auch in KinAttic verfolgt hast, und überschneiden sich beide
um mindestens die Hälfte des kürzeren, zählt in der gemeinsamen Zeit nur das von KinAttic. Lief das vom
Band mindestens 10 Minuten außerhalb deiner KinAttic-Trainings, kommt der Rest als eigener Eintrag dazu:
die Kalorien des Bands abzüglich der schon gezählten. Beispiel: Das Band zeichnet einen Spaziergang von 63 Minuten mit **200 kcal** auf, und du hast darin einen
Lauf von 10 Minuten mit 82 kcal verfolgt. Der Tag zählt 82 + 118 = 200 kcal. Ein Band-Training, das du
von Hand zugeordnet hast, bringt nichts Eigenes dazu. Der Rest bekommt nie weniger als die Hälfte
dessen, was seinem Anteil an der Zeit entspricht, denn du warst ja noch in Bewegung. Diese Grenze ist eine eigene
Festlegung der App.

Was das Band in der gemeinsamen Zeit gemessen hat, geht nicht verloren: Herzfrequenz und Strecke fließen in dein
KinAttic-Training ein, wie unter [Herzfrequenz](#kalorien-aus-der-herzfrequenz) und [Läufe](#läufe-und-laufband) beschrieben.

## Der ganze Tag

```
Verbrauch = Ruheverbrauch x Alltag + aktive kcal aller Trainings + Geräte-Plugins
Bilanz    = Essen - Verbrauch
```

- **Alltag** ist deine Auswahl im Körperprofil, für alles außerhalb des Trainings: 1,2 (Bürojob), 1,375
  (einen Teil des Tages auf den Beinen) oder 1,55 (aktiver Job). Das sind übliche Werte, die die App selbst
  gewählt hat. Die Aktivitätsniveaus von FAO und WHO sind höher (1,40 bis 1,69 bei sitzender Lebensweise [12]),
  weil sie Training enthalten, das die App getrennt addiert.
- **Schritte werden nicht in Kalorien umgerechnet.** Sie gehören zum Alltag.
- **Geräte-Plugins** können für einen Messwert Energie addieren oder abziehen. Das Thermometer-Beispiel
  addiert 10 % des Ruheverbrauchs pro Grad Fieber, ein runder Wert des Plugins. Die App begrenzt jedes Plugin auf
  die Hälfte deines Ruheverbrauchs.
- **Die Gewichtsprognose** rechnet mit 7.700 kcal pro kg Körpergewicht. Diese übliche Regel vereinfacht zu
  stark: Der wahre Wert hängt vom Körperfett ab und davon, wie viel du abnimmst [13].
  Die Prognose lässt das Tempo außerdem nachlassen, um 24 kcal am Tag für jedes kg, um das sich der Körper
  verändert hat [20], denn ein leichterer Körper verbrennt weniger. Wie weit eine Wiegung (0,5 kg) und ein
  Ernährungstagebuch (250 kcal am Tag) danebenliegen können, ist eine eigene Schätzung der App.

Beispiel: 1.755 x 1,2 = 2.106 kcal, dazu das Gym-Training von 45 Minuten (216) = 2.322 kcal.

**Gespeicherte Trainings.** Eine neue Wiegung ändert die Kalorien früherer Trainings nicht: Jedes
nimmt Gewicht, Alter und Ruhepuls seines eigenen Tages. Trainings vor dieser Wiegung behalten ihren Wert.

**Wenn ein Band Daten nachliefert**, wird das Training neu berechnet. KinAttic prüft nach jeder Synchronisierung
die Trainings der letzten 3 Tage und einmal jedes ältere. Auch der Wert, den das Training vorher hatte, bleibt
erhalten.

Im Dezember 2026 wechselten die Belastungswerte zum Compendium 2024. Wenn du diese Version zum ersten Mal öffnest
oder eine ältere Sicherung darin wiederherstellst, berechnet die App alle gespeicherten Trainings einmal neu, mit
den Formeln auf dieser Seite:

- **Gym-Trainings, Fahrten auf dem Rollentrainer und draußen, Läufe und von Hand eingetragene
  Aktivitäten** bekommen neue Kalorien, wenn das Ergebnis abweicht. Alles andere daran bleibt.
- **Unverändert bleiben:** Kalorien, die du selbst eingetippt hast, Kalorien von deinem Band, live
  aufgezeichnete Einheiten eines Sport-Plugins und Trainings, denen Daten fehlen. Eingetippte Kalorien sind nicht
  markiert; eine von Hand eingetragene Aktivität ändert sich daher nur, wenn ihr Wert genau dem Vorschlag der App entsprach.
- **Die früheren Werte bleiben** in den Daten der App und in Sicherungen erhalten.

## Bekannte Grenzen

- **1 MET ist nicht für alle gleich.** Eine Studie fand, dass 1 kcal pro kg und Stunde etwa 20 % mehr ist, als
  Menschen in Ruhe wirklich verbrauchen [14]. Außerdem sind MET Durchschnittswerte für Erwachsene von 19 bis 59 Jahren [1].
- **Zwei Ruhewerte.** MET-Schätzungen ziehen 1 kcal pro kg und Stunde ab, Herzfrequenz und Leistung deinen
  Ruheverbrauch nach Mifflin-St Jeor. Der Unterschied ist klein: 80 gegen 73 kcal pro Stunde bei der Beispielperson.
- **Eine kleine Überschneidung.** Der Alltagsfaktor läuft auch während des Trainings weiter. Bei der Beispielperson
  sind das 15 kcal pro Trainingsstunde.
- **Nach dem Training.** Der zusätzliche Verbrauch während der Erholung wird nicht addiert.

## Studien und Quellen

1. Herrmann SD und andere. 2024 Adult Compendium of Physical Activities: a third update of the energy costs of human activities. *J Sport Health Sci* 2024;13(1):6-12. [Artikel](https://pmc.ncbi.nlm.nih.gov/articles/PMC10818145/), [Werte](https://pacompendium.com/). Codes wie 02054 sind die Nummern der Einträge.
2. 2011 Compendium of Physical Activities. [Werte](https://fitmum.ku.dk/2011_Compendium_of_Physical_Activities.pdf).
3. Mifflin MD und andere. A new predictive equation for resting energy expenditure in healthy individuals. *Am J Clin Nutr* 1990;51(2):241-7. [Zusammenfassung](https://scilit.com/publications/baea50d2626845fffaf0b891044acad3).
4. Keytel LR und andere. Prediction of energy expenditure from heart rate monitoring during submaximal exercise. *J Sports Sci* 2005;23(3):289-97. [Zusammenfassung](https://pubmed.ncbi.nlm.nih.gov/15966347/).
5. Tanaka H, Monahan KD, Seals DR. Age-predicted maximal heart rate revisited. *J Am Coll Cardiol* 2001;37:153-6. [Zusammenfassung](https://pubmed.ncbi.nlm.nih.gov/11153730/).
6. Haltom RW und andere. Circuit weight training and its effects on excess postexercise oxygen consumption. *Med Sci Sports Exerc* 1999;31(11):1613. [Zusammenfassung](https://journals.lww.com/acsm-msse/Fulltext/1999/11000/Circuit_weight_training_and_its_effects_on_excess.18.aspx).
7. Farinatti PT, Castinheiras Neto AG. The effect of between-set rest intervals on the oxygen uptake during and after resistance exercise sessions performed with large- and small-muscle mass. *J Strength Cond Res* 2011;25(11):3181-90. [Zusammenfassung](https://pubmed.ncbi.nlm.nih.gov/21993043/).
8. Reis VM und andere. Are wearable heart rate measurements accurate to estimate aerobic energy cost during low-intensity resistance exercise? *PLoS ONE* 2019;14(8):e0221284. [Artikel](https://pmc.ncbi.nlm.nih.gov/articles/PMC6705857/).
9. Matomäki P, Linnamo V, Kyröläinen H. A comparison of methodological approaches to measuring cycling mechanical efficiency. *Sports Med Open* 2019;5:23. [Artikel](https://pmc.ncbi.nlm.nih.gov/articles/PMC6557926).
10. Carlsson M und andere. Gross and delta efficiencies during uphill running and cycling among elite triathletes. *Eur J Appl Physiol* 2020;120(5):961-8. [Artikel](https://pmc.ncbi.nlm.nih.gov/articles/PMC7181553/).
11. American College of Sports Medicine metabolic equations for walking and running. [Tabelle](https://www.depts.ttu.edu/ksm/_documents/grad/acsm_comps/6a_Formulas_for_Met_Calucations-Table_7.3.pdf).
12. FAO, WHO und UNU. Human energy requirements, 2001. [Kapitel 5](https://www.fao.org/4/y5686e/y5686e07.htm).
13. Hall KD. What is the required energy deficit per unit weight loss? *Int J Obes* 2008;32(3):573-6. [Artikel](https://pmc.ncbi.nlm.nih.gov/articles/PMC2376744).
14. Byrne NM und andere. Metabolic equivalent: one size does not fit all. *J Appl Physiol* 2005;99(3):1112-9. [Zusammenfassung](https://pubmed.ncbi.nlm.nih.gov/15831804/).
15. di Prampero PE, Osgnach C. Metabolic power in team sports, part 1: an update. *Int J Sports Med* 2018;39(8):581-7. [Zusammenfassung](https://www.thieme-connect.de/products/ejournals/abstract/10.1055/a-0592-7660).
16. Minetti AE, Pavei G. Update and extension of the 'equivalent slope' of speed changing level locomotion in humans. *J Exp Biol* 2018;221:jeb182303. [Artikel](https://journals.biologists.com/jeb/article/221/15/jeb182303/19414/Update-and-extension-of-the-equivalent-slope-of).
17. floodlight, quelloffene Python-Bibliothek (`MetabolicPowerModel`, 1.2.0, MIT). [PyPI](https://pypi.org/project/floodlight/).
18. Savoia C und andere. The validity of an updated metabolic power algorithm based upon di Prampero's theoretical model in elite soccer players. *Int J Environ Res Public Health* 2020;17(24):9554. [Artikel](https://mdpi.com/1660-4601/17/24/9554).
19. Buchheit M und andere. Monitoring locomotor load in soccer: is metabolic power, powerful? [Zusammenfassung](https://www.iat.uni-leipzig.de/datenbanken/iks/ta/Record/4037848).
20. Hall KD und andere. Quantification of the effect of energy imbalance on bodyweight. *Lancet* 2011;378(9793):826-37. [Artikel](https://pmc.ncbi.nlm.nih.gov/articles/PMC3880593/).
