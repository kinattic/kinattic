KinAttic kann sich selbst mit einer **Xiaomi-Uhr** verbinden, etwa der **Xiaomi Watch S5**, ohne dass die Mi-Fitness-App
läuft. Du bekommst **Live-Herzfrequenz bei jedem Training**, dazu Schritte, Herzfrequenz, Schlaf, Stress,
Blutsauerstoff, Ruhepuls und die Trainings der Uhr mit ihren GPS-Routen.

Dieses Plugin entstand aus dem Open-Source-Projekt Gadgetbridge und wurde **noch nicht an einer echten Uhr
ausprobiert**. Wenn etwas nicht klappt, schick das **Verbindungsprotokoll** (siehe unten).

## Vor dem Koppeln: der Authentifizierungsschlüssel

Eine Xiaomi-Uhr spricht nur mit einer App, die ihren **Authentifizierungsschlüssel** kennt, ein Geheimnis aus 32
Buchstaben und Ziffern. Die Mi-Fitness-App erzeugt ihn, wenn sie die Uhr koppelt.

1. Koppel die Uhr einmal mit der **Mi-Fitness**-App und einem Xiaomi-Konto, wie es auf der Verpackung steht.
2. Hol dir den Schlüssel. Zwei Wege, für die am Telefon nichts geändert werden muss, beide mit einem Computer:
   - **Das Protokoll von Mi Fitness.** Schließ das Telefon per Kabel an den Computer an und öffne den Ordner
     **Android/data/com.mi.health/files/log** (auf manchen Telefonen **com.xiaomi.wearable** statt com.mi.health).
     Öffne die neueste Protokolldatei mit einem Texteditor und suche nach `encryptKey` oder `authKey`. Der Schlüssel
     sind die 32 Buchstaben und Ziffern danach; gibt es mehrere, nimm den letzten.
   - **Xiaomi Cloud Tokens Extractor**, ein kostenloses Werkzeug (github.com/PiotrMachowski/Xiaomi-cloud-tokens-extractor).
     Du meldest dich mit deinem Xiaomi-Konto an, und es zeigt deine Geräte mit ihren Schlüsseln.

   Die Seite von Gadgetbridge **gadgetbridge.org/basics/pairing/huami-xiaomi-server** beschreibt beide, und einen
   dritten Weg für Telefone mit Root-Zugriff.
3. **Entferne die Uhr danach nie aus Mi Fitness** und setze sie nicht zurück: Beides erzeugt einen neuen Schlüssel, und
   KinAttic braucht dann den neuen.

## Koppeln

1. Die Uhr spricht immer nur mit einer App. Nimm Mi Fitness auf dem Telefon die Berechtigung **Geräte in der Nähe**
   (Android-Einstellungen › Apps › Mi Fitness › Berechtigungen), oder deinstalliere Mi Fitness. Lass die Uhr in den
   **Bluetooth-Einstellungen** des Telefons gekoppelt: KinAttic nutzt diese Kopplung.
2. Öffne die Seite dieses Plugins und tippe auf **Suchen**, während die Uhr neben dem Telefon liegt. Die Uhr steht in
   der Liste als „Xiaomi Watch S5“ mit ihrer Größe.
3. Tippe auf deine Uhr und gib den Authentifizierungsschlüssel ein. Er kann mit `0x` beginnen; Leerzeichen sind egal.
4. Lehnt die Uhr den Schlüssel ab, hol ihn erneut (Schritt 2 oben), tippe auf der Seite des Plugins auf **Entfernen**
   und koppel sie noch einmal.

Die erste Synchronisierung kopiert alles, was die Uhr noch hat, und kann ein paar Minuten dauern. Danach synchronisiert
KinAttic beim Verbinden, nach jedem Training und mit **Jetzt synchronisieren**. Wie bei Gadgetbridge löscht die Uhr, was
kopiert wurde, sodass Mi Fitness es nicht mehr bekommt. Wenn du Mi Fitness noch ab und zu nutzt, schalte in den
Einstellungen des Plugins **Daten auf der Uhr lassen** ein.

## Benachrichtigungen des Handys

KinAttic kann die Benachrichtigungen des Handys auf der Uhr zeigen: Nachrichten (WhatsApp und andere), E-Mails und Anrufe.

1. Schalte auf der Seite der Uhr in KinAttic in der Karte **Benachrichtigungen des Handys** den Schalter **Benachrichtigungen des Handys zeigen** ein.
2. Tippe auf **Benachrichtigungszugriff erlauben** und schalte KinAttic in der Liste von Android ein. Sagt Android, dass die Einstellung eingeschränkt ist (so bei Apps, die aus einer Datei installiert wurden), öffne Android-Einstellungen › Apps › KinAttic, tippe oben rechts auf ⋮, wähle **Eingeschränkte Einstellungen zulassen** und versuche es noch einmal.
3. Apps erscheinen in der Karte nach ihrer ersten Benachrichtigung. Tippe die an, die du willst; mit **Alle** kommen die Benachrichtigungen aller Apps an.

Solange das an ist, bleibt die Uhr verbunden, auch wenn KinAttic geschlossen ist, damit Benachrichtigungen sofort ankommen. Was du auf dem Handy stumm geschaltet hast, bleibt stumm. Ein Anruf klingelt auf der Uhr, bis du ihn annimmst oder er endet. Annehmen, ablehnen oder antworten an der Uhr geht noch nicht. Die Benachrichtigungen wurden noch nicht an einer echten Uhr ausprobiert.

## Gut zu wissen

- **Klassisches Bluetooth.** Anders als die meisten Bänder und Uhren verbindet sich die Watch S5 per klassischem
  Bluetooth. Plugins können es ab Plugin-API 14 nutzen, deshalb braucht dieses Plugin die neueste KinAttic-Version.
- **Live-Herzfrequenz** zählt wie ein Brustgurt: Sie wird mit dem Training gespeichert und für Zonen und Kalorien
  genutzt. Trägst du auch einen Gurt, zählt der Gurt, und die Uhr springt ein, wenn er aussetzt.
- **Auf der Uhr aufgezeichnete Trainings**, auch ohne Telefon, kommen mit der nächsten Synchronisierung: Sportart, Zeit,
  Strecke, Schritte, Kalorien, durchschnittliche und höchste Herzfrequenz und die GPS-Route. Die sekundengenaue
  Herzfrequenz eines Trainings wird noch nicht gelesen; die jeder Minute des Tages schon.
- **Fußball** und andere Sportarten ohne Gegenstück in KinAttic kommen als Training mit ihrem Namen, etwa Fußball oder
  Futsal.
- **Schlaf** kommt mit leichtem, tiefem und REM-Schlaf, so wie die Uhr ihn berechnet hat.
- **Firmware-Updates** kommen weiter über Mi Fitness. Erlaube die App für ein Update wieder, ohne die Uhr dort zu
  entfernen, und nimm ihr die Berechtigung danach wieder weg.
- Wetter und Zifferblätter werden nicht an die Uhr geschickt.
- **Verbindungsprotokoll kopieren** unten auf der Seite hilft herauszufinden, warum etwas nicht klappt.

Der Verbindungscode stammt aus dem Open-Source-Projekt Gadgetbridge (AGPL-3.0).
