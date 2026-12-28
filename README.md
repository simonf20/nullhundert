# Nullhundert

Misst Beschleunigungen und Bremswege mit Sensor und GPS, mit Anzeige im Auto.
Nur dort testen, wo es erlaubt und die Strecke frei ist.

| | iPhone | Android |
|---|---|---|
| Ordner | `ios/` | `android/` |
| Technik | Expo, JavaScript | Kotlin |
| Im Auto | CarPlay, Live-Aktivität ab iOS 26 | Android Auto |
| Version steht in | `ios/app.json`, `ios/package.json` | `android/app/build.gradle.kts` |

## Versionen

- **1.7**.x: Die ersten beiden Zahlen sind auf beiden Plattformen gleich und stehen für den Funktionsstand.
- 1.7.**x**: Fehlerbehebungen, darf je Plattform abweichen.
- Build-Nummern laufen getrennt: `versionCode` bei Android, automatisch durch Expo beim iPhone.
- Jede Änderung kommt in `CHANGELOG.md`.

## Messlogik

Beide Apps rechnen gleich. Wer hier etwas ändert, ändert es auf beiden Seiten:

| iPhone | Android |
|---|---|
| `messung.js` | `Measurer.kt`, `RunAnalyzer.kt` |
| `live.js` | `LiveTracker.kt` |
| `einheit.js` (km/h, mph) | `Units.kt` |
| `garage.js` | noch nicht |
| `sensoren.js` | `MotionSensors.kt`, `Announcer.kt` |
| `laeufe.js`, `export.js` | `Runs.kt`, `CsvExport.kt` |

## Oberfläche

| iPhone | Android |
|---|---|
| `App.js`, `seiten.js`, `rahmen.ios.js` | `MainActivity.kt`, `Pages.kt` |
| `anzeige.js` (Farben, Kurve, G-Kreis) | `Theme.kt`, `CurvePainter.kt`, `LivePainter.kt` |
| `carplay.js` | `MeasureService.kt` |

Texte der iPhone-App: im Code deutsch, englisch in `sprache.js`, Abfragen von iOS in `sprachen/`.
Texte der Android-App: englisch in `res/values/strings.xml`, deutsch in `res/values-de/strings.xml`.

## Android bauen

Jede Änderung in `android/` baut auf GitHub eine APK, zu finden unter **Actions** beim jeweiligen Lauf.

## iPhone bauen

Jeder Push auf `main`, der etwas in `ios/` ändert, baut über `ios/.eas/workflows/testflight.yml` und lädt zu TestFlight hoch.
Änderungen an `.md`-Dateien lösen keinen Build aus.

Bei Expo muss in den GitHub-Einstellungen des Projekts als **Base directory** `ios` stehen. Den Unterordner `ios/ios/` erzeugt Expo beim Bauen selbst, er gehört nicht ins Repo.

## Autoliste

`daten/autoliste.py` baut aus dem offenen niederländischen Zulassungsregister (RDW, CC0) eine Liste mit Marke, Modell,
Baujahr, Motor, Leistung und Gewicht. Der Ablauf **Autoliste** läuft jeden Monat und veröffentlicht sie über GitHub Pages:
`https://simonf20.github.io/nullhundert/marken.json` und eine Datei je Marke. Die Apps laden sie nur, wenn man ein Auto auswählt.
Schaltet GitHub den Zeitplan nach 60 Tagen ohne Änderung im Repo ab, lässt er sich unter **Actions** wieder einschalten.
