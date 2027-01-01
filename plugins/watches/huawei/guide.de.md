KinAttic kann sich selbst mit einem **Huawei Band 4 Pro** verbinden, ohne Huawei Health oder Gadgetbridge. Du bekommst
**Live-Herzfrequenz bei jedem Training** (Läufe, Spaziergänge, Fahrten, Gym und installierte Sportarten, die sie
nutzen), dazu Schritte, Herzfrequenz, Schlaf und Trainings mit ihren Routen.

Ein Band, das gekoppelt war, bevor daraus eine Plugin-Datei wurde, bleibt gekoppelt: Installiere die Datei, und KinAttic
macht mit demselben Schlüssel und denselben Daten weiter.

## Koppeln

1. Das Band verbindet sich immer nur mit einer App. Ist es mit Gadgetbridge oder Huawei Health gekoppelt, synchronisiere
   es dort ein letztes Mal, entferne es dann dort oder schalte die Bluetooth-Verbindung dieser App aus.
2. Öffne die Seite dieses Plugins und tippe auf **Suchen**, das Band liegt dabei neben dem Telefon. Die Suche dauert bis
   zu 30 Sekunden. Ein Band, mit dem eine andere App oder ein anderes Telefon verbunden ist, bleibt verborgen oder steht
   mit einem Hinweis in der Liste: Trenne es zuerst dort.
3. Tippe auf dein Band. Zeigt es eine Frage, bestätige sie auf seinem Bildschirm.
4. Lehnt das Band ab, setz es zurück (am Band: **Einstellungen › System › Zurücksetzen**) und koppel es erneut. Dabei
   wird gelöscht, was auf dem Band gespeichert ist.

KinAttic hält das Band verbunden, solange die App offen ist und während jedes Trainings. Es synchronisiert beim
Verbinden (höchstens alle 10 Minuten), nach jedem Training und mit **Jetzt synchronisieren**. Die erste Synchronisierung
liest bis zu 30 Tage, soweit das Band sie noch hat, und kann ein paar Minuten dauern.

## Benachrichtigungen des Handys

KinAttic kann die Benachrichtigungen des Handys auf dem Band zeigen: Nachrichten (WhatsApp und andere), E-Mails und Anrufe.

1. Schalte auf der Seite des Bands in KinAttic in der Karte **Benachrichtigungen des Handys** den Schalter **Benachrichtigungen des Handys zeigen** ein.
2. Tippe auf **Benachrichtigungszugriff erlauben** und schalte KinAttic in der Liste von Android ein. Sagt Android, dass die Einstellung eingeschränkt ist (so bei Apps, die aus einer Datei installiert wurden), öffne Android-Einstellungen › Apps › KinAttic, tippe oben rechts auf ⋮, wähle **Eingeschränkte Einstellungen zulassen** und versuche es noch einmal.
3. Apps erscheinen in der Karte nach ihrer ersten Benachrichtigung. Tippe die an, die du willst; mit **Alle** kommen die Benachrichtigungen aller Apps an.

Solange das an ist, bleibt das Band verbunden, auch wenn KinAttic geschlossen ist, damit Benachrichtigungen sofort ankommen. Was du auf dem Handy stumm geschaltet hast, bleibt stumm. Ein Anruf klingelt auf dem Band, bis du ihn annimmst oder er endet. Andere Benachrichtigungen bleiben auf dem Band, bis du sie dort liest. Annehmen, ablehnen oder antworten am Band geht noch nicht. Die Benachrichtigungen wurden noch nicht an einem echten Band ausprobiert.

## Gut zu wissen

- **Die Live-Herzfrequenz** zählt wie ein Brustgurt: Sie wird mit dem Training aufgezeichnet und für Zonen und Kalorien
  genutzt. Trägst du auch einen Gurt, zählt der Gurt, und das Band springt ein, wenn er aussetzt. Bleiben die Live-Werte
  aus, fragt KinAttic das Band erneut.
- **Herzfrequenz zwischen den Trainings** ist das, was das Band von selbst misst: **Alle 10 Minuten** (bei intensiver
  Anstrengung wechselt es auf jede Sekunde), **Jede Sekunde**, wenn das Band es anbietet, was den Akku viel schneller
  leert, oder **Nicht messen**, dann gibt es keinen Ruhepuls. Das Band kennt nur diese Stufen, und sie gelten auch, wenn
  das Telefon nicht in der Nähe ist. Während eines Trainings mit KinAttic misst es immer durchgehend.
- **Blutsauerstoff**: Bänder, die ihn von selbst messen können, tun das den ganzen Tag. Andere, wie das Band 4 Pro,
  messen nur, wenn du am Band eine Messung startest (seine SpO2-App); tippe danach auf **Jetzt synchronisieren**, um
  den Wert zu holen. Die Herzfrequenz jede Sekunde zu messen misst keinen Blutsauerstoff.
- **Der Schlaf** kommt als leichter und tiefer Schlaf. Die feinere Schlafanalyse des Bands braucht Huawei Health und ist
  hier nicht verfügbar.
- **Benachrichtigungen** vom Telefon kommen nur auf das Band, wenn du sie einschaltest (siehe oben); vorher haben das Gadgetbridge oder Huawei Health erledigt.
- **GPS** wird nie live gesendet. Startest du auch am Band ein Training im Freien, kommt dessen Strecke mit der nächsten
  Synchronisierung. Huawei Health schickt dem Band außerdem Satellitendaten, damit es seine Position schneller findet.
  KinAttic hat sie nicht, deshalb kann das erste GPS-Signal am Band länger dauern.
- **Verbindungsprotokoll kopieren** unten auf der Seite hilft herauszufinden, warum etwas nicht funktioniert.
- Was vorher über Health Connect kam, bleibt, und Tage, Nächte und Trainings, die beide kennen, zählen einmal.

Der Code für die Verbindung stammt aus dem Open-Source-Projekt Gadgetbridge (AGPL-3.0).
