<!-- devices 30 -->
### Uhren und Bänder mit einem Plugin

Manche Uhren und Bänder verbinden sich direkt mit KinAttic, ohne die App ihres Herstellers, über ein Plugin, das du aus
einer Datei installierst. Sie liefern **Live-Herzfrequenz in jedem Training**, dazu Schritte, Herzfrequenz, Schlaf und
Trainings mit ihren Strecken.

| Plugin-Datei | Für |
| --- | --- |
| [garmin-watch.fittrack](../../plugins/examples/garmin-watch.fittrack) | Garmin-Uhren und Edge-Radcomputer |
| [amazfit-watch.fittrack](../../plugins/examples/amazfit-watch.fittrack) | Amazfit-Uhren mit Zepp OS, etwa die Active Max |
| [huawei-band.fittrack](../../plugins/examples/huawei-band.fittrack) | Das Huawei Band 4 Pro und Bänder mit derselben Kopplung |

1. Öffne die Datei auf deinem Telefon und tippe auf **Installieren**.
2. Tippe unter **Einstellungen › Gerät koppeln** auf **Suchen**, mit der Uhr oder dem Band neben dem Telefon. Es spricht
   nur mit einer App zugleich, trenne es also vorher von der App seines Herstellers oder von Gadgetbridge.
3. Der Rest, etwa Einstellungen auf der Uhr oder der Auth-Schlüssel einer Amazfit, steht in der Anleitung des Plugins
   selbst: das **?** oben auf seiner Seite, oder [Anleitungen deiner Plugins](#anleitungen-deiner-plugins).

Einmal gekoppelt, hat es eine Karte auf Start und synchronisiert beim Öffnen der App, nach jedem Training und mit **Jetzt
synchronisieren**. Ein Huawei-Band, das vor dem 25. Dezember 2026 gekoppelt wurde, war damals Teil der App: **Gerät
koppeln** fragt nach seiner Datei, und es geht mit derselben Kopplung und denselben Daten weiter.

<!-- compatible 40 -->
### Uhren und Bänder mit einem Plugin (direkt verbunden)

| Gerät | Status | Hinweise |
| --- | --- | --- |
| Garmin-Uhren und Edge-Radcomputer | 🟡 | Nur mit einer simulierten Uhr getestet, noch nicht mit einer echten. Ältere Modelle haben keine Live-Herzfrequenz |
| Amazfit-Uhren mit Zepp OS (etwa die Active Max) | 🟡 | Nur mit einer simulierten Uhr getestet. Braucht den Auth-Key der Uhr |
| Huawei Band 4 Pro | ✅ | Funktioniert mit seinem Plugin: Live-Herzfrequenz, Schritte, Schlaf, Trainings mit ihren Strecken und SpO₂, das du am Band misst. Misst SpO₂ nicht von selbst den ganzen Tag |
| Andere Huawei- und Honor-Bänder aus dieser Zeit (etwa Band 4, Honor Band 4 und 5) | 🟡 | Können funktionieren, wenn sie dieselbe Kopplung nutzen; nicht geprüft |
| Neuere Huawei-Bänder und -Uhren, die Huaweis volle Kopplung brauchen | ❌ | Die App sagt es beim Koppeln; nimm Gadgetbridge und Health Connect |
