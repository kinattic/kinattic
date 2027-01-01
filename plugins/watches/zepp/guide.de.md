KinAttic kann sich selbst mit einer **Amazfit-Uhr mit Zepp OS** verbinden, etwa der **Active Max** oder der **Balance 2**, ohne dass die
Zepp-App läuft. Du bekommst **Live-Herzfrequenz in jedem Training**, dazu Schritte, Herzfrequenz, Schlaf, Stress,
Blutsauerstoff, Ruhepuls und die Trainings der Uhr mit ihren GPS-Routen und ihrer Herzfrequenz.

Dieses Plugin entstand aus dem Open-Source-Projekt Gadgetbridge und wurde **noch nicht an einer echten Uhr
ausprobiert**. Wenn etwas nicht klappt, schick das **Verbindungsprotokoll** (siehe unten).

## Vor dem Koppeln: der Authentifizierungsschlüssel

Eine Uhr mit Zepp OS spricht nur mit einer App, die ihren **Authentifizierungsschlüssel** kennt, ein Geheimnis aus 32
Buchstaben und Ziffern. Die Zepp-App erzeugt ihn beim Koppeln und speichert ihn in deinem Amazfit-Konto.

1. Koppel die Uhr einmal mit der **Zepp**-App und einem Amazfit-Konto, wie es in der Verpackung der Uhr steht.
2. Hol den Schlüssel aus deinem Konto. Am einfachsten geht es mit einem Computer: Folge den Schritten auf der Seite von
   Gadgetbridge **gadgetbridge.org/basics/pairing/huami-xiaomi-server**. Dort meldest du dich mit demselben Konto bei
   **watchface.zepp.com** an und führst ein kurzes Skript aus, das deine Uhren auflistet; der Schlüssel steht bei
   `auth_key`. Die kostenlosen Werkzeuge **huami-token** und **huafetcher** holen ihn auch.
3. **Entferne die Uhr danach nie aus Zepp** und setz sie nicht zurück: Beides erzeugt einen neuen Schlüssel, und
   KinAttic braucht dann den neuen.

## Koppeln

1. Die Uhr spricht immer nur mit einer App. Nimm auf dem Telefon der Zepp-App die Berechtigung für **Geräte in der
   Nähe** (Android-Einstellungen › Apps › Zepp › Berechtigungen), oder deinstalliere Zepp. Die App zu entfernen ändert
   den Schlüssel nicht; die Uhr in ihr zu entfernen schon.
2. Öffne die Seite dieses Plugins und tippe auf **Suchen**, mit der Uhr neben dem Telefon.
3. Tippe auf deine Uhr und gib den Authentifizierungsschlüssel ein. Er darf mit `0x` beginnen; Leerzeichen sind egal. Die erste Verbindung dauert bis zu einer
   halben Minute, weil KinAttic einen eigenen Schlüssel für die Uhr erzeugt; spätere nur ein paar Sekunden.
4. Lehnt die Uhr den Schlüssel ab, hol ihn erneut aus deinem Konto (Schritt 2 oben), tippe auf der Seite des Plugins auf
   **Vergessen** und koppel neu.

Die erste Synchronisierung liest bis zu den letzten 7 Tagen, soweit die Uhr sie noch hat, und kann ein paar Minuten
dauern. Danach synchronisiert KinAttic beim Verbinden, nach jedem Training und mit **Jetzt synchronisieren**. Was
kopiert wurde, ist auf der Uhr als gespeichert markiert, wie bei Gadgetbridge.

## Benachrichtigungen des Handys

KinAttic kann die Benachrichtigungen des Handys auf der Uhr zeigen: Nachrichten (WhatsApp und andere), E-Mails und Anrufe.

1. Schalte auf der Seite der Uhr in KinAttic in der Karte **Benachrichtigungen des Handys** den Schalter **Benachrichtigungen des Handys zeigen** ein.
2. Tippe auf **Benachrichtigungszugriff erlauben** und schalte KinAttic in der Liste von Android ein. Sagt Android, dass die Einstellung eingeschränkt ist (so bei Apps, die aus einer Datei installiert wurden), öffne Android-Einstellungen › Apps › KinAttic, tippe oben rechts auf ⋮, wähle **Eingeschränkte Einstellungen zulassen** und versuche es noch einmal.
3. Apps erscheinen in der Karte nach ihrer ersten Benachrichtigung. Tippe die an, die du willst; mit **Alle** kommen die Benachrichtigungen aller Apps an.

Solange das an ist, bleibt die Uhr verbunden, auch wenn KinAttic geschlossen ist, damit Benachrichtigungen sofort ankommen. Was du auf dem Handy stumm geschaltet hast, bleibt stumm. Ein Anruf klingelt auf der Uhr, bis du ihn annimmst oder er endet, ebenso ein Wecker oder Timer, bis du ihn am Handy ausschaltest. Annehmen, ablehnen oder antworten an der Uhr geht noch nicht, und die Uhr zeigt ein allgemeines Symbol statt dem der App. Noch nicht an einer echten Uhr ausprobiert.

## Trainingsanzeige auf der Uhr

KinAttic installiert beim ersten Verbinden eine kleine eigene App auf der Uhr, die **KinAttic** heißt. Die Seite der Uhr in
KinAttic zeigt das in der Karte **Uhren-App**, mit einer Taste, um sie erneut zu schicken.

1. Starte ein Training auf dem Handy, egal welche Sportart: eine Fahrt auf dem Rollentrainer, eine Radtour draußen, einen
   Lauf, eine Einheit im Studio oder eine Sportart aus einem Plugin.
2. Öffne auf der Uhr **KinAttic** aus der App-Liste.
3. Die Uhr zeigt die Zeit, die Hauptzahl mit ihrem Ziel, zwei weitere Zahlen, den aktuellen Schritt mit Countdown und dem
   Ring, wie weit er ist, und was als Nächstes kommt. Scrolle nach unten zu den Tasten: dieselben Aktionen, die die
   Sportart für Controller-Tasten anbietet, etwa **Pause**, **Nächstes Intervall**, Leistung hoch und runter oder einen
   Satz abhaken.

Die Uhr bleibt verbunden, solange ein Training läuft, damit die Anzeige mithält. Das Senden der App dauert eine Minute;
lass die Uhr nah am Handy. Noch nicht an einer echten Uhr ausprobiert: Wenn die App nicht ankommt oder bei "Warte auf
KinAttic am Handy" stehen bleibt, schick das Verbindungsprotokoll.

## Gut zu wissen

- **Live-Herzfrequenz** zählt wie ein Brustgurt: Sie wird mit dem Training aufgezeichnet und für Zonen und Kalorien
  genutzt. Trägst du auch einen Gurt, zählt der Gurt, und die Uhr springt ein, wenn er aussetzt.
- **Auf der Uhr aufgezeichnete Trainings**, auch ohne Telefon, kommen mit der nächsten Synchronisierung: Sportart, Zeit,
  Strecke, Schritte, Kalorien, Herzfrequenz und die GPS-Route. Koppelst du einen Brustgurt mit der Uhr selbst, speichert
  die Uhr die Herzfrequenz des Gurts im Training, und die bekommt KinAttic.
- **Fußball** und andere Sportarten ohne Gegenstück in KinAttic kommen als Training mit ihrem Namen, etwa Fußball oder
  Futsal.
- **Schlaf** kommt als leichter, tiefer und REM-Schlaf, aus den Minuten der Uhr geschätzt, wie es Gadgetbridge macht.
  Der Schlafwert der Zepp-App ist nicht verfügbar.
- **Firmware-Updates** kommen weiter über die Zepp-App. Gib ihr für ein Update die Berechtigung zurück, ohne die Uhr
  dort zu entfernen, und nimm sie danach wieder weg.
- Wetter und Zifferblätter werden nicht an die Uhr geschickt.
- **Balance 2 und neue Firmware:** Laut Gadgetbridge verbindet sich eine Balance 2 mit Firmware 3.30.2.1 oder neuer
  manchmal nur über klassisches Bluetooth, das Plugins nicht nutzen können. Verbindet sich deine nicht, schick das Verbindungsprotokoll.
- **Verbindungsprotokoll kopieren** unten auf der Seite hilft herauszufinden, warum etwas nicht klappt.

Der Verbindungscode stammt aus dem Open-Source-Projekt Gadgetbridge (AGPL-3.0).
