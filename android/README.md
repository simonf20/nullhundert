# Nullhundert

Misst Beschleunigungen zwischen zwei beliebigen Geschwindigkeiten, aus dem Stand oder aus der Fahrt, mit Anzeige in Android Auto.

## Bedienung

1. Handy fest einlegen. Die Lage ist egal, es darf nur nicht rutschen.
2. Am Handy **Messung starten** tippen und den genauen Standort erlauben.
3. Hauptwert wählen oder unter **Abschnitte** einen eigenen anlegen.
4. Ab 0: anhalten und warten, bis **Bereit** erscheint. Aus der Fahrt: ein paar Sekunden gleichmäßig etwas unter der Startgeschwindigkeit fahren.
5. Geradeaus beschleunigen, möglichst etwas über das Ziel hinaus.
6. Vom Gas gehen. Die Zeit wird angesagt und erscheint auf beiden Displays.

Nur dort testen, wo es erlaubt und die Strecke frei ist.

## Starten und beenden

- Am Handy: Knopf unten.
- Im Auto: Play oder ein Eintrag unter **Messen**, wenn der Standort auf „Immer zulassen“ steht.
- Automatisches Ende: nach Stillstand (Standard 10 Minuten) und 30 Sekunden nach dem Trennen von Android Auto.

## Live-Anzeige

Am Handy erscheint sie während der Messung. Im Auto unter **Messen** den Eintrag **Live-Anzeige** wählen.
Oben im Kreis ist Gas, unten Bremse. Die Fahrtrichtung lernt die App beim ersten kräftigen Beschleunigen.

## CSV

Rohdaten mit 100 Hz Sensor, GPS und Barometer: `pandas.read_csv(datei, comment="#")`

## So wird gemessen

Der Beschleunigungssensor (100 Werte pro Sekunde) liefert den Verlauf, das GPS die richtige Geschwindigkeit.
`RunAnalyzer.kt` gleicht beides ab. `±` ist der Bereich, in dem der wahre Wert nach der Rechnung meist liegt.
Aus der Fahrt gewinnt die App Ruhelage und Fahrtrichtung aus dem Vergleich beider Quellen.
Zeiten ab 0 zählen ab der ersten Bewegung. Mit eingeschaltetem 1-ft-Rollout zählen sie erst nach den ersten 30 cm.

## Aufbau

- `Measurer.kt`: erkennt Stillstand, Start und Ende
- `RunAnalyzer.kt`: rechnet die Zeiten
- `LiveTracker.kt`, `LivePainter.kt`: Tempo und G-Kräfte
- `MeasureService.kt`: Sensoren, Hintergrundbetrieb und Android Auto
- `Garage.kt`: Autos, Umbauten und Eingaben
- `PowerEstimate.kt`: schätzt die Motorleistung, gleiche Rechnung wie `leistung.js` beim iPhone
- `Net.kt`: Autoliste und Wetter
- `MainActivity.kt`, `Pages.kt`, `GaragePages.kt`: Handy-Oberfläche

## Selbst bauen

Ordner in Android Studio öffnen und **Run** drücken. Die mitgelieferte APK vorher deinstallieren.
