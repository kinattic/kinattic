<!-- devices 40 -->
### Band oder Uhr (Health Connect)

Jedes Band und jede Uhr, deren App in **Health Connect** von Android schreibt, funktioniert, etwa Samsung Health, Fitbit
oder Gadgetbridge. Eines mit [eigenem Plugin](#uhren-und-bänder-mit-einem-plugin) verbindest du besser direkt.

1. **Einstellungen › Gerät koppeln › Band und Uhr › Verbinden**, und erlaube den Zugriff.
2. KinAttic synchronisiert beim Öffnen (höchstens alle 15 Minuten) und mit **Jetzt synchronisieren**. Die erste
   Synchronisierung liest die letzten 30 Tage.
3. **Trennen** auf seiner Seite beendet das Lesen von Health Connect; was gekommen ist, bleibt.

**Mit Gadgetbridge** (kostenlos, F-Droid), für Bänder ohne Plugin: Koppel das Band in Gadgetbridge, dann schalte unter
**Settings › External Integrations › Health Connect** den Export ein, erlaube die Datentypen, wähle das Band und schalte
**Sync after device sync** ein. Unter **Settings › Developer options › Intent API** schalte **Allow activity sync trigger**
und **Broadcast on activity sync finish** ein, damit KinAttic neue Daten anfordern kann.

**Herzfrequenz während eines Trainings** kommt auf diesem Weg nicht live. KinAttic fordert alle 30 Sekunden eine
Synchronisierung an und zeigt den neuesten Wert bis zu 3 Minuten lang (ein Strich heißt, nichts Neues kam). Nach einem
Training ohne Gurt ergänzt es die Herzfrequenz des Bands innerhalb von etwa 5 Minuten; ist sie noch nicht da, tippe auf
der Seite des Trainings auf **Herzfrequenz vom Band holen**.

<!-- compatible 50 -->
### Bänder und Uhren (Einstellungen › Band und Uhr, über Health Connect)

KinAttic liest Schritte, Distanz, Herzfrequenz, Ruhepuls, SpO₂, Schlaf, Trainings,
Gewicht und Körperfett aus **Health Connect**. Ein Band funktioniert, wenn seine
Begleit-App diese Daten in Health Connect schreibt; was du bekommst, hängt von
dieser App ab.

| Gerät und App | Status | Hinweise |
| --- | --- | --- |
| Andere Bänder, die Gadgetbridge unterstützt (Amazfit, Xiaomi Mi Band, Pebble, viele Huawei- und Honor-Bänder) | 🟡 | Export von Gadgetbridge nach Health Connect; die Datenarten hängen davon ab, was Gadgetbridge für das Modell unterstützt |
| Samsung Galaxy Watch (Samsung Health) | 🟡 | Schalte in Samsung Health das Teilen mit Health Connect ein |
| Google Pixel Watch, Fitbit (Fitbit-App) | 🟡 | |
| Amazfit (Zepp-App), Withings, Oura, Polar (Flow-App) | 🟡 | Jede App hat ihren eigenen Health-Connect-Schalter |
| Huawei-Health-App | ❌ | Teilt nicht zuverlässig mit Health Connect; nimm Gadgetbridge |
| Garmin-Uhren (Garmin-Connect-App) | 🟡 | Das [Garmin-Plugin](#uhren-und-bänder-mit-einem-plugin) liest mehr, ohne Garmin Connect. Seit Mitte 2025 schreibt Garmin Connect Schritte, Distanz, Herzfrequenz, Schlaf, Kalorien, Gewicht, Körperfett und abgeschlossene Trainings in Health Connect. Body Battery, HFV, VO2max, Trainingsbelastung und Intensitätsminuten werden nicht geteilt ([Details](https://www.androidcentral.com/wearables/garmin/heres-everything-garmin-will-and-wont-share-with-google-health-connect)). Für Live-Herzfrequenz während eines Trainings aktiviere auf der Uhr **Herzfrequenz übertragen** |
| Apple Watch | ❌ | Nur iPhone; KinAttic ist für Android |
