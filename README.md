# Nullhundert

Misst Beschleunigungen und Bremswege mit Sensor und GPS, mit Anzeige im Auto.
Nur dort testen, wo es erlaubt und die Strecke frei ist.

## Eine Fahrt bekommen?

1. Nullhundert laden. Die App ist noch nicht im App Store und bei Google Play, bis dahin gibt es sie als Testversion.
2. Die Datei auf dem Handy sichern.
3. In der App unter „Fahrten“ ganz unten „Datei einlesen“ antippen und die Datei wählen.

PDF und interaktive Seite brauchen keine App.

## Aufbau

| | iPhone | Android |
|---|---|---|
| Ordner | `ios/` | `android/` |
| Technik | Expo, JavaScript | Kotlin |
| Im Auto | CarPlay, Live-Aktivität ab iOS 26 | Android Auto |
| Version steht in | `ios/app.json`, `ios/package.json` | `android/app/build.gradle.kts` |

## Versionen

- **1.23**.x: Die ersten beiden Zahlen sind auf beiden Plattformen gleich und stehen für den Funktionsstand.
- 1.23.**x**: Fehlerbehebungen, darf je Plattform abweichen.
- Build-Nummern laufen getrennt: `versionCode` bei Android, automatisch durch Expo beim iPhone.
- Jede Änderung kommt in `CHANGELOG.md`.

## Messlogik

Beide Apps rechnen gleich. Wer hier etwas ändert, ändert es auf beiden Seiten:

| iPhone | Android |
|---|---|
| `messung.js` | `Measurer.kt`, `RunAnalyzer.kt` |
| `live.js` | `LiveTracker.kt` |
| `einheit.js` (km/h, mph) | `Units.kt` |
| `garage.js`, `leistung.js` | noch nicht |
| `sensoren.js` | `MotionSensors.kt`, `Announcer.kt` |
| `obd.js` | `Obd.kt` |
| `motor.js` (Motoranalyse) | `Motor.kt` |
| `werkzeuge.js` (korrigierte Zeit, Leistung aus einer Zeit) | `Tools.kt` |
| `gaenge.js`, `autotempo.js` | `Gears.kt`, `CarData.kt` |
| `laeufe.js`, `export.js` | `Runs.kt`, `CsvExport.kt` |

## Oberfläche

| iPhone | Android |
|---|---|
| `App.js`, `seiten.js`, `rahmen.ios.js` | `MainActivity.kt`, `Pages.kt` |
| `anzeige.js` (Farben, Kurve, G-Kreis) | `Theme.kt`, `CurvePainter.kt`, `LivePainter.kt` |
| `motorseite.js`, `motortext.js` | `MotorPage.kt` |
| `werkzeugseite.js`, `willkommen.js`, `neues.js` | `ToolPages.kt` |
| `diagramm.js`, `griff.js`, `modules/griff` | `Charts.kt` |
| `konfiguration.js` | `ConfigPages.kt` |
| `carplay.js` | `MeasureService.kt` |
| `widget.js`, `fern.js` | – |
| `modules/uhr`, `targets/uhr` (Apple Watch) | `WatchLink.kt`, `wear/` (Wear OS) |
| `geraete.js`, `verbindung.js`, `modules/funk` | `Devices.kt`, `Radio.kt` |
| `pro.js`, `kaufseite.js`, `modules/kauf` | `Pro.kt`, `ProPages.kt` |
| `teilen.js`, `bericht.js`, `berichtseite.js` | `Sharing.kt`, `Report.kt`, `assets/bericht.html`, daraus auch `seite/fahrt.html` |

Texte der iPhone-App: im Code deutsch, englisch in `sprache.js`, Abfragen von iOS in `sprachen/`.
Texte der Android-App: englisch in `res/values/strings.xml`, deutsch in `res/values-de/strings.xml`.

Die Vorlage für PDF und interaktive Seite liegt in `android/app/src/main/assets/bericht.html`. Nach einer Änderung `node werkzeug/bericht.mjs` ausführen, dann stimmt auch das iPhone.

## Android bauen

Jede Änderung in `android/` baut auf GitHub eine APK, zu finden unter **Actions** beim jeweiligen Lauf.
Es gibt zwei Dateien: `Nullhundert-Android` fürs Handy und `Nullhundert-WearOS` für die Android Smartwatch. Beide müssen aus demselben Lauf stammen, sonst erkennen sie sich nicht.
Diese APK kommt per `adb` über WLAN auf die Uhr oder mit einer App wie Wear Installer 2.

## iPhone bauen

Jeder Push auf `main`, der etwas in `ios/` ändert, baut über `ios/.eas/workflows/testflight.yml` und lädt zu TestFlight hoch.
Änderungen an `.md`-Dateien lösen keinen Build aus.

Bei Expo muss in den GitHub-Einstellungen des Projekts als **Base directory** `ios` stehen. Den Unterordner `ios/ios/` erzeugt Expo beim Bauen selbst, er gehört nicht ins Repo.

## Autoliste

`daten/autoliste.py` baut aus dem offenen niederländischen Zulassungsregister (RDW, CC0) eine Liste mit Marke, Modell,
Baujahr, Motor, Leistung und Gewicht. Der Ablauf **Autoliste** läuft jeden Monat und veröffentlicht sie über GitHub Pages:
`https://simonf20.github.io/nullhundert/marken.json` und eine Datei je Marke. Die Apps laden sie nur, wenn man ein Auto auswählt.
Schaltet GitHub den Zeitplan nach 60 Tagen ohne Änderung im Repo ab, lässt er sich unter **Actions** wieder einschalten.

## Leistungsschätzung

`leistung.js` sucht im Lauf oberhalb von 60 km/h die Stelle mit der höchsten Leistung am Rad:

    P_Rad   = v · (m · λ · a + ½ · ρ · cwA · v² + m · g · f(v) + m · g · Steigung)
    P_Motor = P_Rad / η

- m: fahrbereites Gewicht (mit Fahrer und 90 % Tankfüllung, so steht es im RDW-Register) plus Beladung
- λ: drehende Teile, 1 + (J_Räder + J_Motor · Übersetzung²) / (r² · m). J_Motor wird aus dem Hubraum geschätzt,
  die Übersetzung aus Nenndrehzahl, Reifen und Tempo. Die ältere Faustformel 1,04 + 0,0025 · Übersetzung² liegt höher.
- f(v) = 0,009 + 0,0015 · (v/100) + 0,0003 · (v/100)⁴, Bereich nach Honda R&D Technical Review 31-1
- Stirnfläche ohne Angabe: Breite · Höhe · 0,84
- η: Front 0,90, Heck 0,89, Allrad 0,86, E-Auto 0,05 mehr. Das sind Annahmen und die größte Unsicherheit.
- Temperatur, Luftdruck und Wind vom DWD über Bright Sky (`wetter.js`). Der Wind wird auf 55 % gesenkt (Autohöhe statt 10 m)
  und mit der Fahrtrichtung verrechnet. Eine eigene Temperatur hat Vorrang.
- Steigung aus Barometer oder GPS-Höhe. Eine Fahrt in Gegenrichtung binnen 45 Minuten wird gemittelt.

Der angezeigte Bereich fasst alle Unsicherheiten zusammen (1,5 Standardabweichungen).
Eine Umrechnung auf Normbedingungen (DIN, SAE) gibt es nicht, weil sie für Turbomotoren nicht passt.
