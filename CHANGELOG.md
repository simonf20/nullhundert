# Änderungen

## 1.28

### Android 1.28.4

- Gaspedal anlernen: unter Einstellungen, Geräte, OBD-Adapter. Zündung ein, Motor aus, Pedal loslassen, ganz durchtreten (mit Kickdown), fertig. Danach zeigt die App den Pedalweg von 0 bis 100 %, auch bei gespeicherten Fahrten. Antippen der Kachel wechselt zum Wert über OBD
- Status: Der Punkt bei OBD ist orange, bis das Gaspedal angelernt ist, dann grün. Der Hinweis dazu läuft in der Statuszeile mit. Ein Tipp öffnet die Seite des Adapters
- Abtastrate: Für GPS und OBD misst die App sie laufend, statt sie anzunehmen. Die Fahrtdetails nennen beide, die Drehzahl getrennt, wenn sie öfter kommt
- Status: Zuerst stehen GPS, Kalibrierung und OBD da, danach im selben Takt je ein Wert: Quelle (RaceBox, dragy oder OBD), Abweichung, Satelliten und Abtastrate, daneben Adapter und OBD-Abtastrate. Ist das Gaspedal nicht angelernt, wechselt OBD nur mit diesem Hinweis. Während der Messung steht je 6 Sekunden die Abweichung da, dann je 3 Sekunden Quelle und Abtastrate, bei OBD die OBD-Abtastrate
- Status: Beim Wechsel gleitet der alte Wert sanft weg und der neue nach
- Status: Orange auch bei Kalibrierung (läuft gerade im Stand) und GPS. Rot heißt: kein GPS, GPS zu ungenau für eine Wertung oder in Fahrt nicht kalibriert. Gilt auch im Fahrzeug und auf der Uhr
- GPS-Grenzen: Smartphone grün bis 10 m, orange bis 15 m, darüber rot. RaceBox und dragy grün bis 3 m, orange bis 8 m, darüber rot. Bei Rot zählt die Fahrt nicht als Bestwert
- Wertung: Bei „Ungültig“ nennen Fahrtdetails und Bericht den Auslöser mit Grenzwert, der Bericht dazu die Messunsicherheit der Zeit
- Genauigkeit: Mit dem GPS des Smartphones gleicht die App dessen Verspätung jetzt genau aus, auch eine von über einer Sekunde. In der Simulation sinkt der Fehler bei 0-100 (Auto mit 3,4 s) von etwa 0,09 auf 0,03 Sekunden. Beim Bremsen bis zum Stand entfällt ein Fehler von etwa 0,05 Sekunden, auch mit RaceBox und dragy
- Teilen: Das PDF nutzt auf Android die ganze Seite, die Ränder waren viermal so breit wie gedacht
- Kalibrierung: beginnt bei jedem Messstart im Stand neu. Bisher blieb sie gültig, wenn in der Minute davor GPS da war
- Gaspedal anlernen: Startet währenddessen eine Messung, etwa im Fahrzeug, geht sie vor und bekommt die Fahrzeugdaten
- Höchstwerte der Beschleunigung: Stellt sich beim Anfahren heraus, dass das Gerät anders herum liegt, beginnen sie neu. Bisher blieb ein falscher Wert stehen, etwa bei der Verzögerung
- Fahrtdetails: OBD-Abtastrate nicht mehr zu niedrig, wenn Werte wie Drehmoment oder Ladedruck eine Weile gleich bleiben
- Auto und Uhr: kürzere Hinweise, damit sie ganz zu lesen sind
- Demo mit RaceBox: Kalibrierung ist schon vor dem Anfahren grün
- Englisch: einheitliche Schreibweise
- Große Schrift: Reiter in der Analyse brechen nicht mehr mitten im Wort um
- Android Auto: Nach dem Beenden im Fahrzeug bleiben externes GPS und OBD-Adapter verbunden. Ohne GPS bleibt die letzte Geschwindigkeit nicht mehr stehen
- Smartwatch: Nach dem Beenden bleiben keine laufenden Werte mehr stehen
- Messwerte: Reihenfolge über den Griff rechts ändern, sie gilt für Kacheln, Diagramme, Bestwerte und Vergleich. Die Seite „Messwerte während der Fahrt“ steht oben unter „Messung“ und schätzt die OBD-Abtastrate mit der Auswahl
- Geräte: Externes GPS und OBD-Adapter haben je eine eigene Seite. „Geschwindigkeit vom OBD-Adapter“ steht direkt darunter, die Erklärungen sind entfallen
- Live-Werte: ab Werk Geschwindigkeit, Strecke, Beschleunigung längs und Steigung. Auf Wunsch auch ohne OBD-Adapter Beschleunigung quer und geschätzte Leistung (Antippen wechselt zwischen PS und kW). Auf „Live“ zählt die Strecke ohne Messung seit dem Zurücksetzen
- Leistung: „Leistung (OBD)“ stammt vom Fahrzeug, „Leistung (geschätzt)“ aus Beschleunigung und Gewicht
- Geschwindigkeit: reagiert schneller. Beim Anfahren und Anhalten rechnet der Sensor dem GPS voraus, im Stand steht schneller 0 da. Die Verspätung des GPS lernt die App beim Fahren je Gerät und gleicht sie aus. In der Simulation liegt die Anzeige beim Beschleunigen danach meist 1 bis 2 km/h neben der echten Geschwindigkeit, vorher 10 bis 20
- Kalibrierung: gelingt auch, wenn die Messung erst während der Fahrt beginnt, nach etwa 3 Sekunden gleichmäßiger Fahrt geradeaus. Beim nächsten Beschleunigen oder Bremsen prüft und verfeinert die App sie
- Tacho auf „Live“: Die Zahl steht genau in der Mitte und hat dreistellig mehr Abstand zum Bogen
- Laufende Zeit: bricht bei Messungen aus der Fahrt und beim Bremsen nicht mehr ab, wenn das GPS springt
- Geschwindigkeit: auf Wunsch mit einer Nachkommastelle (Einstellungen, Sprache und Einheiten), ab Werk aus
- Smart-Auswahl (Einstellungen, Messwerte während der Fahrt): „Messen“ zeigt die Werte, die zum Ziel passen, also andere beim Beschleunigen, Bremsen und bei einer Strecke
- Beschleunigung und Verzögerung längs teilen sich eine Kachel, Antippen wechselt. Zuerst steht, was zum Ziel passt. Bei der Beschleunigung quer wechselt Antippen zwischen links und rechts, die Seite mit dem höheren Wert steht zuerst. Die Punkte umschaltbarer Kacheln stehen unten rechts
- Tutorial: fünf Karten zeigen beim allerersten Start, was wo zu finden ist, überspringbar. Nach dem Freischalten von PRO kommen einmal vier Karten zu dessen Funktionen. Beide stehen in den Einstellungen unter „Hilfe“
- Android Auto: Die Zeile unter der Geschwindigkeit lässt sich in den Einstellungen unter „Geräte“ selbst zusammenstellen, bis zu vier Werte mit Vorschau. Ab Werk stehen dort Zeit, Strecke und g-Kraft, auch während die Zeit läuft
- Smartwatch: eigene Seite mit G-Kreis, aktuellem Wert und Höchstwerten je Richtung, zu sehen während der Messung
- Teilen: Der Streckenverlauf steht nur noch in Bericht und Link, wenn „Streckenverlauf mitsenden“ an ist. Der Schalter ist bei jedem Teilen erst einmal aus und gilt auch für die Einzelberichte zum Vergleich
- Teilen: Der Vergleichsbericht lässt sich mit den Einzelberichten beider Fahrten teilen, als PDF nacheinander, als Seite zum Umschalten
- Fahrtdetails und Bericht: Außentemperatur mit Luftdichte in Klammern, Dichtehöhe und Zahl der Satelliten, im Vergleichsbericht steht die Luftdichte bei jeder Fahrt
- Fahrten: Jede Fahrt und Aufzeichnung kann eine eigene Bezeichnung bekommen, oben in den Details. Sie steht in der Liste, im Vergleich und in Berichten, Datum und Uhrzeit bleiben dabei. Ein Favorit ist dafür nicht mehr nötig
- Hauptkachel: Die Geschwindigkeit steht immer da, auch ohne Messung und neben dem Ergebnis
- Fahrtdetails: Die Unsicherheit bei Steigung und korrigierter Zeit steht kleiner und blasser
- Leistungskurve: Maximale Gaspedalstellung, Volllast und Reibung stehen in eigenen Absätzen
- Vergleich: „Δ“ statt „Differenz“, der Satz zu den Farben entfällt
- Vergleich teilen: Bericht zu zwei Fahrten als PDF oder interaktive Seite (Knopf oben im Tab „Vergleich“), mit übereinanderliegender Leistungskurve, allen Verläufen und Tabellen mit Unterschied. Standortdaten sind nicht enthalten
- Bericht einer Fahrt: PDF und interaktive Seite zeigen jetzt auch die Leistungskurve
- Hauptkachel: Ein feiner Strich trennt die Hinweise ab. Neben der Kurve sind sie etwas kleiner
- Android Auto und Benachrichtigung: „Smartphone nicht bewegen“ während der Messung, vor dem Start steht dort „Nullhundert“ und wie sich die Messung starten lässt
- Garage: In den Angaben eines Fahrzeugs lassen sich alle seine Fahrten, Aufzeichnungen und Höchstwerte auf einmal löschen. Das Fahrzeug und das angelernte Gaspedal bleiben
- Diagramme: Regler, Chips und „Zeit, Strecke“ sind jetzt Bausteine von Material 3 Expressive

### iPhone 1.28.4

- App-Symbol: eigene Varianten für die iOS-Darstellungen „Dunkel“ (schwarzer Hintergrund) und „Getönt“
- Gaspedal anlernen: unter Einstellungen, Geräte, OBD-Adapter. Zündung ein, Motor aus, Pedal loslassen, ganz durchtreten (mit Kickdown), fertig. Danach zeigt die App den Pedalweg von 0 bis 100 %, auch bei gespeicherten Fahrten. Antippen der Kachel wechselt zum Wert über OBD
- Status: Der Punkt bei OBD ist orange, bis das Gaspedal angelernt ist, dann grün. Der Hinweis dazu läuft in der Statuszeile mit. Ein Tipp öffnet die Seite des Adapters
- Abtastrate: Für GPS und OBD misst die App sie laufend, statt sie anzunehmen. Die Fahrtdetails nennen beide, die Drehzahl getrennt, wenn sie öfter kommt
- Status: Zuerst stehen GPS, Kalibrierung und OBD da, danach im selben Takt je ein Wert: Quelle (RaceBox, dragy oder OBD), Abweichung, Satelliten und Abtastrate, daneben Adapter und OBD-Abtastrate. Ist das Gaspedal nicht angelernt, wechselt OBD nur mit diesem Hinweis. Während der Messung steht je 6 Sekunden die Abweichung da, dann je 3 Sekunden Quelle und Abtastrate, bei OBD die OBD-Abtastrate
- Status: Beim Wechsel gleitet der alte Wert sanft weg und der neue nach
- Status: Orange auch bei Kalibrierung (läuft gerade im Stand) und GPS. Rot heißt: kein GPS, GPS zu ungenau für eine Wertung oder in Fahrt nicht kalibriert. Gilt auch im Fahrzeug und auf der Uhr
- GPS-Grenzen: Smartphone grün bis 10 m, orange bis 15 m, darüber rot. RaceBox und dragy grün bis 3 m, orange bis 8 m, darüber rot. Bei Rot zählt die Fahrt nicht als Bestwert
- Wertung: Bei „Ungültig“ nennen Fahrtdetails und Bericht den Auslöser mit Grenzwert, der Bericht dazu die Messunsicherheit der Zeit
- Genauigkeit: Mit dem GPS des Smartphones gleicht die App dessen Verspätung jetzt genau aus, auch eine von über einer Sekunde. In der Simulation sinkt der Fehler bei 0-100 (Auto mit 3,4 s) von etwa 0,09 auf 0,03 Sekunden. Beim Bremsen bis zum Stand entfällt ein Fehler von etwa 0,05 Sekunden, auch mit RaceBox und dragy
- Kalibrierung: beginnt bei jedem Messstart im Stand neu. Bisher blieb sie gültig, wenn in der Minute davor GPS da war
- Gaspedal anlernen: Startet währenddessen eine Messung, etwa im Fahrzeug, geht sie vor und bekommt die Fahrzeugdaten
- Höchstwerte der Beschleunigung: Stellt sich beim Anfahren heraus, dass das Gerät anders herum liegt, beginnen sie neu. Bisher blieb ein falscher Wert stehen, etwa bei der Verzögerung
- Fahrtdetails: OBD-Abtastrate nicht mehr zu niedrig, wenn Werte wie Drehmoment oder Ladedruck eine Weile gleich bleiben
- Auto und Uhr: kürzere Hinweise, damit sie ganz zu lesen sind
- Demo mit RaceBox: Kalibrierung ist schon vor dem Anfahren grün
- Englisch: einheitliche Schreibweise
- CarPlay: Ohne GPS, etwa im Tunnel, bleibt die letzte Geschwindigkeit nicht mehr stehen
- CarPlay: Die Live-Aktivität füllt die Kachel mit einer deckenden Farbe, grün bereit, orange im Lauf, blau danach und gold bei neuem Bestwert
- Apple Watch und Widget: Die Demo ist auch ohne Pro zu sehen, wie in CarPlay
- Messwerte: Reihenfolge über den Griff rechts ändern, sie gilt für Kacheln, Diagramme, Bestwerte und Vergleich. Die Seite „Messwerte während der Fahrt“ steht oben unter „Messung“ und schätzt die OBD-Abtastrate mit der Auswahl
- Geräte: Externes GPS und OBD-Adapter haben je eine eigene Seite. „Geschwindigkeit vom OBD-Adapter“ steht direkt darunter, die Erklärungen sind entfallen
- Live-Werte: ab Werk Geschwindigkeit, Strecke, Beschleunigung längs und Steigung. Auf Wunsch auch ohne OBD-Adapter Beschleunigung quer und geschätzte Leistung (Antippen wechselt zwischen PS und kW). Auf „Live“ zählt die Strecke ohne Messung seit dem Zurücksetzen
- Leistung: „Leistung (OBD)“ stammt vom Fahrzeug, „Leistung (geschätzt)“ aus Beschleunigung und Gewicht
- Geschwindigkeit: reagiert schneller. Beim Anfahren und Anhalten rechnet der Sensor dem GPS voraus, im Stand steht schneller 0 da. Die Verspätung des GPS lernt die App beim Fahren je Gerät und gleicht sie aus. In der Simulation liegt die Anzeige beim Beschleunigen danach meist 1 bis 2 km/h neben der echten Geschwindigkeit, vorher 10 bis 20
- Kalibrierung: gelingt auch, wenn die Messung erst während der Fahrt beginnt, nach etwa 3 Sekunden gleichmäßiger Fahrt geradeaus. Beim nächsten Beschleunigen oder Bremsen prüft und verfeinert die App sie
- Tacho auf „Live“: Die Zahl steht genau in der Mitte und hat dreistellig mehr Abstand zum Bogen
- Laufende Zeit: bricht bei Messungen aus der Fahrt und beim Bremsen nicht mehr ab, wenn das GPS springt
- Geschwindigkeit: auf Wunsch mit einer Nachkommastelle (Einstellungen, Sprache und Einheiten), ab Werk aus
- Smart-Auswahl (Einstellungen, Messwerte während der Fahrt): „Messen“ zeigt die Werte, die zum Ziel passen, also andere beim Beschleunigen, Bremsen und bei einer Strecke
- Beschleunigung und Verzögerung längs teilen sich eine Kachel, Antippen wechselt. Zuerst steht, was zum Ziel passt. Bei der Beschleunigung quer wechselt Antippen zwischen links und rechts, die Seite mit dem höheren Wert steht zuerst. Die Punkte umschaltbarer Kacheln stehen unten rechts
- Tutorial: fünf Karten zeigen beim allerersten Start, was wo zu finden ist, überspringbar. Nach dem Freischalten von PRO kommen einmal vier Karten zu dessen Funktionen. Beide stehen in den Einstellungen unter „Hilfe“
- CarPlay: Die Zeile unter der Geschwindigkeit lässt sich in den Einstellungen unter „Geräte“ selbst zusammenstellen, bis zu vier Werte mit Vorschau. Ab Werk stehen dort Zeit, Strecke und g-Kraft, auch während die Zeit läuft
- Apple Watch: eigene Seite mit G-Kreis, aktuellem Wert und Höchstwerten je Richtung, zu sehen während der Messung
- Teilen: Der Streckenverlauf steht nur noch in Bericht und Link, wenn „Streckenverlauf mitsenden“ an ist. Der Schalter ist bei jedem Teilen erst einmal aus und gilt auch für die Einzelberichte zum Vergleich
- Teilen: Der Vergleichsbericht lässt sich mit den Einzelberichten beider Fahrten teilen, als PDF nacheinander, als Seite zum Umschalten
- Fahrtdetails und Bericht: Außentemperatur mit Luftdichte in Klammern, Dichtehöhe und Zahl der Satelliten, im Vergleichsbericht steht die Luftdichte bei jeder Fahrt
- Fahrten: Jede Fahrt und Aufzeichnung kann eine eigene Bezeichnung bekommen, oben in den Details. Sie steht in der Liste, im Vergleich und in Berichten, Datum und Uhrzeit bleiben dabei. Ein Favorit ist dafür nicht mehr nötig
- Hauptkachel: Die Geschwindigkeit steht immer da, auch ohne Messung und neben dem Ergebnis
- Fahrtdetails: Die Unsicherheit bei Steigung und korrigierter Zeit steht kleiner und blasser
- Leistungskurve: Maximale Gaspedalstellung, Volllast und Reibung stehen in eigenen Absätzen
- Vergleich: „Δ“ statt „Differenz“, der Satz zu den Farben entfällt
- Vergleich teilen: Bericht zu zwei Fahrten als PDF oder interaktive Seite (Knopf oben im Tab „Vergleich“), mit übereinanderliegender Leistungskurve, allen Verläufen und Tabellen mit Unterschied. Standortdaten sind nicht enthalten
- Bericht einer Fahrt: PDF und interaktive Seite zeigen jetzt auch die Leistungskurve
- Hauptkachel: Ein feiner Strich trennt die Hinweise ab. Neben der Kurve sind sie etwas kleiner
- CarPlay: Das Widget zeigt „Messung läuft“ und kleiner darunter „iPhone nicht bewegen“ oder „RaceBox nicht bewegen“
- CarPlay: Die Live-Aktivität zeigt den Hinweistext größer und vollständig, Kurve und Statuszeile kleiner. Vor dem Start steht dort das Logo mit „Nullhundert“ und wie sich die Messung starten lässt
- Garage: In den Angaben eines Fahrzeugs lassen sich alle seine Fahrten, Aufzeichnungen und Höchstwerte auf einmal löschen. Das Fahrzeug und das angelernte Gaspedal bleiben
- Umschalter wie „Fahrt, Vergleich, Tools“ bestehen ab iOS 26 aus Liquid Glass wie die Tab-Leiste, mit Linse beim Wechseln und Ziehen. Regler, Abspielknopf und „Differenz ab hier“ passen dazu

### Android 1.28.3

- Karte: Google Maps vorbereitet. Sobald beim Bauen ein Schlüssel hinterlegt ist, ersetzt sie die Karte von OpenStreetMap
- Smartwatch: Erneutes Wählen desselben Ziels meldet nicht mehr fälschlich, man solle die App auf dem Handy öffnen
- „Zündung und Klopfen“ nennt, dass der Zündwinkel über OBD nur für Zylinder 1 gilt
- Diagramme zeigen die Zeit am Griff mit zwei Nachkommastellen. Die Fahrtdetails nennen die Abtastrate des OBD-Adapters
- Gang: Nennt das Fahrzeug den Gang selbst über OBD (Norm seit 2019), zeigt die App seine Angabe, sonst rechnet sie wie bisher
- Analyse: neue Seite „Kennwerte“ mit Mitteldruck, Liefergrad und spezifischem Verbrauch samt üblichen Bereichen, dazu Kraftstoffdruck gegen Vorgabe
- Volllast: Die App merkt sich je Fahrzeug die kleinste und größte Pedalstellung. Meldet das Auto auch voll durchgetreten nur etwa 85 %, gilt das als Anschlag. Volllast zählt ab 85 % dieses Pedalwegs. Kennt die App den Anschlag noch nicht, steht unter „Geräte“ und in der Analyse, wie man das Pedal anlernt
- Gang: Diagramme rechnen ihn nach der Fahrt aus Drehzahl und Geschwindigkeit nach, auch bei bestehenden Fahrten
- Fahrtdetails: Die Erklärung zur bisherigen Bestfahrt steht über dem Diagramm. Beim Merken des Startpunkts steht das Ziel mit Einheit in einer eigenen Zeile
- Gang: Mit schnellen OBD-Adaptern lernte die App beim Anfahren mit schleifender Kupplung falsche Übersetzungen und zählte die Gänge zu hoch. Sie lernt sie jetzt einmal neu
- Analyse: Seiten wie Gemisch, Kraftstoff sowie Luft und Last gibt es auch für Fahrten ohne Volllast, mit Hinweis. Neu sind Turbodrehzahl, Wastegate, Druck bei höchster Drehzahl, Ladeluftkühler, Abgas vor Turbo und der Abstand der Ansaugluft zur Außenluft, soweit das Fahrzeug sie meldet
- „Zündung und Klopfen“ meldet ohne genügend Werte bei Volllast nicht mehr „Unauffällig“
- Fahrtdetails: „Höhe (m ü. NHN)“. Das GPS im Handy lieferte die Höhe über dem Ellipsoid, in Deutschland knapp 50 m zu viel. Ab Android 14 rechnet die App sie um
- „Reibung abziehen“ gilt für die ganze Leistungskurve: Kurve, Drehmoment und Leistung zeigen nur noch den gewählten Wert. Im Vergleich folgen auch die Höchstwerte und die Werte über OBD dem Schalter
- Vergleich: „Geschätzte Leistung aus Beschleunigung“ statt „Leistung aus der Fahrt“
- Geschätzte Motorleistung nur noch in einer Einheit, Antippen wechselt zwischen PS und kW
- Android Auto: Alle Schalter sind voreingestellt an. Bestehende Einstellungen werden einmal umgestellt
- Optik: „Farbschema iPhone“ übernimmt Flächen und Akzentfarben der iPhone-App, hell und dunkel. Das bisherige Schema bleibt voreingestellt
- Smartwatch und Android Auto zeigen vor der Fahrt, ob GPS, Kalibrierung und OBD bereit sind
- Android Auto: Bilder mit denselben Farbverläufen wie die Hauptkarte in der App

### iPhone 1.28.3

- Apple Watch: Erneutes Wählen desselben Ziels meldet nicht mehr fälschlich, man solle die App auf dem iPhone öffnen. Verspätete Nachrichten überschreiben keinen neueren Stand mehr
- Apple-Watch-App: jetzt im TestFlight-Build enthalten
- CarPlay: Live-Aktivität mit Statuszeile passt in die flache Kachel auf dem Dashboard
- „Zündung und Klopfen“ nennt, dass der Zündwinkel über OBD nur für Zylinder 1 gilt
- Diagramme zeigen die Zeit am Griff mit zwei Nachkommastellen. Die Fahrtdetails nennen die Abtastrate des OBD-Adapters
- Gang: Nennt das Fahrzeug den Gang selbst über OBD (Norm seit 2019), zeigt die App seine Angabe, sonst rechnet sie wie bisher
- Analyse: neue Seite „Kennwerte“ mit Mitteldruck, Liefergrad und spezifischem Verbrauch samt üblichen Bereichen, dazu Kraftstoffdruck gegen Vorgabe
- Volllast: Die App merkt sich je Fahrzeug die kleinste und größte Pedalstellung. Meldet das Auto auch voll durchgetreten nur etwa 85 %, gilt das als Anschlag. Volllast zählt ab 85 % dieses Pedalwegs. Kennt die App den Anschlag noch nicht, steht unter „Geräte“ und in der Analyse, wie man das Pedal anlernt
- Gang: Diagramme rechnen ihn nach der Fahrt aus Drehzahl und Geschwindigkeit nach, auch bei bestehenden Fahrten
- Analyse: Der Leistungsverlust durch warme Ansaugluft steht in PS oder kW statt in km/h
- Fahrtdetails: Die Erklärung zur bisherigen Bestfahrt steht über dem Diagramm. Beim Merken des Startpunkts steht das Ziel mit Einheit in einer eigenen Zeile
- Gang: Mit schnellen OBD-Adaptern lernte die App beim Anfahren mit schleifender Kupplung falsche Übersetzungen und zählte die Gänge zu hoch. Sie lernt sie jetzt einmal neu
- Analyse: Seiten wie Gemisch, Kraftstoff sowie Luft und Last gibt es auch für Fahrten ohne Volllast, mit Hinweis. Neu sind Turbodrehzahl, Wastegate, Druck bei höchster Drehzahl, Ladeluftkühler, Abgas vor Turbo und der Abstand der Ansaugluft zur Außenluft, soweit das Fahrzeug sie meldet
- „Zündung und Klopfen“ meldet ohne genügend Werte bei Volllast nicht mehr „Unauffällig“
- Fahrtdetails: „Höhe (m ü. NHN)“
- „Reibung abziehen“ gilt für die ganze Leistungskurve: Kurve, Drehmoment und Leistung zeigen nur noch den gewählten Wert. Im Vergleich folgen auch die Höchstwerte und die Werte über OBD dem Schalter
- Vergleich: „Geschätzte Leistung aus Beschleunigung“ statt „Leistung aus der Fahrt“
- Geschätzte Motorleistung nur noch in einer Einheit, Antippen wechselt zwischen PS und kW
- CarPlay: Alle Schalter sind voreingestellt an. Bestehende Einstellungen werden einmal umgestellt
- CarPlay (Live-Aktivität) und Apple Watch zeigen vor der Fahrt, ob GPS, Kalibrierung und OBD bereit sind
- Live-Aktivität in der Farbe des Zustands: grün bereit, orange im Lauf, blau fertig, gold Bestwert
- Apple Watch: Karte mit denselben Farbverläufen und derselben Schrift wie in der App

### Android 1.28.2

- Transparente Kopfleiste: Hinter dem Titel liegt ein weicher Verlauf, damit er über dem Inhalt lesbar bleibt
- Optik: „Kopfleiste“, „Switch Elemente“ und „Visualisierung Messmodus“ statt „App Head“, „Switch“ und „Anzeige beim Messen“. „Statusbar“ steht jetzt hier statt bei den Kacheln
- Vergleich: Die Leistungskurve steht ganz oben und hebt wie der Verlauf wahlweise Fahrt 1 oder Fahrt 2 hervor. Neu ist die Tabelle „Teildistanzen“. Bei Leistung und Drehmoment steht dabei, ob die Reibung enthalten ist. Der Startpunkt lässt sich nur noch in den Fahrtdetails merken
- Analyse: Die Einzelheiten haben eigene Seiten für Drehmoment gegen Vorgabe, Kraftstoff, Abgas und Bordspannung, je nachdem, was das Fahrzeug meldet. Auf jeder Seite steht, ob etwas auffällig ist
- „Drehmoment gegen Vorgabe“ rechnet Istwert und Vorgabe auf derselben Grundlage. Bisher war nur der Istwert ohne Reibung, das meldete fälschlich eine Begrenzung
- Kalibrieren nennt die „Quelle Gyrosensor“: RaceBox oder „intern Android“
- Fahrtdetails: „Max. Beschleunigung quer“ wechselt beim Antippen zwischen höchstem Wert, links und rechts. Abspielknopf und Geschwindigkeit sitzen auf der kleinen Karte oben links
- Große Karte: Über dem Diagramm stehen in einer Zeile die Werte der gewählten Größen, höchstens vier
- Unterseiten: Der Abstand vom Kopf zur ersten Kachel ist so groß wie der zwischen den Kacheln
- Demo: Fahrszenario, GPS (intern, RaceBox oder dragy) und OBD-Adapter sind frei kombinierbar, die Auswahl bleibt gespeichert
- Ziel und Abschnitte: 60–100 km/h ist neu vorkonfiguriert, 0–200 und 60–100 kommen in bestehende Listen einmal dazu
- „Garage öffnen“ im Profilmenü führt direkt zur Garage. Bezeichnungen: auf dem iPhone CarPlay und Apple Watch, auf Android Android Auto und Smartwatch
- Voreinstellungen: Kopfleiste transparent, Filter Button nur als Symbol, Statusbar in einer Kachel und ganz oben auf „Messen“ und „Live“. Der voreingestellte Wert steht in der Optik immer zuerst
- Leuchtrand, Wachsender Rand und Schaltempfehlung am Rand folgen den runden Ecken des jeweiligen Displays. Der Radius kommt vom System, je Ecke einzeln

### iPhone 1.28.2

- Optik: „Kopfleiste“, „Switch Elemente“ und „Visualisierung Messmodus“ statt „App Head“, „Switch“ und „Anzeige beim Messen“. „Statusbar“ steht jetzt hier statt bei den Kacheln
- Vergleich: Die Leistungskurve steht ganz oben und hebt wie der Verlauf wahlweise Fahrt 1 oder Fahrt 2 hervor. Neu ist die Tabelle „Teildistanzen“. Bei Leistung und Drehmoment steht dabei, ob die Reibung enthalten ist. Der Startpunkt lässt sich nur noch in den Fahrtdetails merken
- Analyse: Die Einzelheiten haben eigene Seiten für Drehmoment gegen Vorgabe, Kraftstoff, Abgas und Bordspannung, je nachdem, was das Fahrzeug meldet. Auf jeder Seite steht, ob etwas auffällig ist
- „Drehmoment gegen Vorgabe“ rechnet Istwert und Vorgabe auf derselben Grundlage. Bisher war nur der Istwert ohne Reibung, das meldete fälschlich eine Begrenzung
- Kalibrieren nennt die „Quelle Gyrosensor“: RaceBox oder „intern iPhone“
- Fahrtdetails: „Max. Beschleunigung quer“ wechselt beim Antippen zwischen höchstem Wert, links und rechts. Abspielknopf und Geschwindigkeit sitzen auf der kleinen Karte oben links
- Große Karte: Über dem Diagramm stehen in einer Zeile die Werte der gewählten Größen, höchstens vier
- Große Karte: Beim Einklappen schiebt sich der untere Bereich aus dem Bild, statt seine Höhe zu ändern. Die Karte dahinter bleibt damit ruhig
- Unterseiten: Der Abstand vom Kopf zur ersten Kachel ist so groß wie der zwischen den Kacheln
- Demo: Fahrszenario, GPS (intern, RaceBox oder dragy) und OBD-Adapter sind frei kombinierbar, die Auswahl bleibt gespeichert
- Ziel und Abschnitte: 60–100 km/h ist neu vorkonfiguriert, 0–200 und 60–100 kommen in bestehende Listen einmal dazu
- „Garage öffnen“ im Profilmenü führt direkt zur Garage. Bezeichnungen: auf dem iPhone CarPlay und Apple Watch, auf Android Android Auto und Smartwatch
- Voreinstellungen: Kopfleiste transparent, Filter Button nur als Symbol, Statusbar in einer Kachel und ganz oben auf „Messen“ und „Live“. Der voreingestellte Wert steht in der Optik immer zuerst
- Leuchtrand, Wachsender Rand und Schaltempfehlung am Rand folgen den runden Ecken des jeweiligen Displays, mit dem weichen Verlauf von Apple. Der Radius kommt aus der Größe des Displays, iOS nennt ihn nicht
- Bestehende Einstellungen: Alte Voreinstellungen wechseln einmal auf die neuen

### Android 1.28.1

- Beschleunigung quer: „max.“ steht auch beim Messen dabei. In den Fahrtdetails stehen immer beide Richtungen, bei Fahrten von vor 1.27 ist die Richtung aus dem GPS geschätzt
- Fahrzeugdaten: Der Titel nennt einmal, dass es Höchstwerte sind
- Kalibrierung: Auf kurvigen Strecken verdreht sich die gelernte Fahrtrichtung nicht mehr und die Kalibrierung geht nicht mehr verloren. Werte aus Kurven zählen beim Lernen nicht mit. Auch gleichmäßiges Bremsen bis zum Stand löscht sie nicht mehr
- Messen: Der G-Kreis in den Live-Werten ist entfernt, auf „Live“ bleibt er
- Nullhundert PRO: „Externe GPS- und OBD-Geräte“ statt „Support von externen …“
- Bezeichnungen: „Distanz“ steht für Messergebnisse (Beste Distanzen, Teildistanzen, Distanzmarken), „Strecke“ nur noch für den gefahrenen Weg

### iPhone 1.28.1

- Beschleunigung quer: „max.“ steht auch beim Messen dabei. In den Fahrtdetails stehen immer beide Richtungen, bei Fahrten von vor 1.27 ist die Richtung aus dem GPS geschätzt
- Fahrzeugdaten: Der Titel nennt einmal, dass es Höchstwerte sind
- Kalibrierung: Auf kurvigen Strecken verdreht sich die gelernte Fahrtrichtung nicht mehr und die Kalibrierung geht nicht mehr verloren. Werte aus Kurven zählen beim Lernen nicht mit. Auch gleichmäßiges Bremsen bis zum Stand löscht sie nicht mehr
- Messen: Der G-Kreis in den Live-Werten ist entfernt, auf „Live“ bleibt er
- Nullhundert PRO: „Externe GPS- und OBD-Geräte“ statt „Support von externen …“
- Bezeichnungen: „Distanz“ steht für Messergebnisse (Beste Distanzen, Teildistanzen, Distanzmarken), „Strecke“ nur noch für den gefahrenen Weg

### Android 1.28.0

- Texte: durchgehend sachlich und fachlich formuliert, ohne direkte Anrede, etwa „Volllast“ statt „Vollgas“ und „Fahrzeug“ statt „Auto“
- Interaktiver Link: Angaben und Verläufe sind mit einem gemeinsamen Wörterbuch gepackt (woerter.txt). Der Link hat höchstens 1900 statt rund 7000 Zeichen, je nach Umfang mit weniger Stützstellen. Lücken in den Messwerten machen ihn nicht mehr unlesbar. Links aus 1.27 zeigt die Seite nicht mehr an
- „Kat vorn“ und „Kat hinten“ heißen wieder so
- Bezeichnungen: „Zwischenzeiten“ und „Teilstrecken“ für die Tabellen je 10 km/h, „Distanzmarken“ für Zeiten nach fester Strecke wie ¼ Meile. „Strecke“ ersetzt überall „Weg“
- Leistung in PS oder kW, Wahl unter „Sprache und Einheiten“. Antippen eines Leistungswerts wechselt vorübergehend überall die Einheit
- Kacheln für Leistung und Drehmoment: Antippen wechselt Einheit und Reibung, Punkte zeigen die Auswahl. In den Fahrtdetails wählt der erste Tipp weiterhin die Stelle im Diagramm, die weiteren wechseln die Darstellung
- Vergleich: Im Verlauf stehen immer beide Fahrten, die Legende hebt eine hervor. Darüber stehen ihre Werte und der Unterschied zur anderen. „Reibung abziehen“ gibt es auch hier, die Erklärung der Farben steht unter den Tabellen
- Teilen: Gruppen „Bericht“, „Austausch mit Nullhundert“ und „Rohdaten“, Beschreibungen höchstens zwei Zeilen

### iPhone 1.28.0

- Texte: durchgehend sachlich und fachlich formuliert, ohne direkte Anrede, etwa „Volllast“ statt „Vollgas“ und „Fahrzeug“ statt „Auto“
- Interaktiver Link: Angaben und Verläufe sind mit einem gemeinsamen Wörterbuch gepackt (woerter.txt). Der Link hat höchstens 1900 statt rund 7000 Zeichen, je nach Umfang mit weniger Stützstellen. Lücken in den Messwerten machen ihn nicht mehr unlesbar. Links aus 1.27 zeigt die Seite nicht mehr an
- „Kat vorn“ und „Kat hinten“ heißen wieder so
- Bezeichnungen: „Zwischenzeiten“ und „Teilstrecken“ für die Tabellen je 10 km/h, „Distanzmarken“ für Zeiten nach fester Strecke wie ¼ Meile. „Strecke“ ersetzt überall „Weg“
- Leistung in PS oder kW, Wahl unter „Sprache und Einheiten“. Antippen eines Leistungswerts wechselt vorübergehend überall die Einheit
- Kacheln für Leistung und Drehmoment: Antippen wechselt Einheit und Reibung, Punkte zeigen die Auswahl. In den Fahrtdetails wählt der erste Tipp weiterhin die Stelle im Diagramm, die weiteren wechseln die Darstellung
- Vergleich: Im Verlauf stehen immer beide Fahrten, die Legende hebt eine hervor. Darüber stehen ihre Werte und der Unterschied zur anderen. „Reibung abziehen“ gibt es auch hier, die Erklärung der Farben steht unter den Tabellen
- Teilen: Gruppen „Bericht“, „Austausch mit Nullhundert“ und „Rohdaten“, Beschreibungen höchstens zwei Zeilen
- Kurzanleitung in den Einstellungen: Titel und Abstand zum Kopf

## 1.27

### Android 1.27.1

- Statuszeile: wieder nur eine Zeile. Vor der Messung lösen sich GPS, Abweichung und Satelliten alle 5 Sekunden ab, im selben Takt Kalibrierung und RaceBox Gyro sowie OBD und der Name des Adapters. Während der Messung steht die Abweichung, alle 8 Sekunden kurz die Satelliten
- Große Karte: Sie bleibt beim Ziehen an der Schublade ruhig stehen, statt sich ständig neu zu zeichnen. Die Auswahl der Werte unter dem Diagramm lässt sich einklappen
- Geschätzte Motorleistung: kW deutlich kleiner
- „Kat vorn“ und „Kat hinten“ heißen jetzt „Vor Kat“ und „Nach Kat“
- Favorit: Der Knopf steht am Ende der Fahrt, oben zeigt eine Zeile Stern und Name. Zwei Hinweistexte in den Fahrtdetails sind weg

### iPhone 1.27.1

- Statuszeile: wieder nur eine Zeile. Vor der Messung lösen sich GPS, Abweichung und Satelliten alle 5 Sekunden ab, im selben Takt Kalibrierung und RaceBox Gyro sowie OBD und der Name des Adapters. Während der Messung steht die Abweichung, alle 8 Sekunden kurz die Satelliten
- Große Karte: Sie bleibt beim Ziehen an der Schublade ruhig stehen, statt sich ständig neu zu zeichnen. Die Auswahl der Werte unter dem Diagramm lässt sich einklappen
- Geschätzte Motorleistung: kW deutlich kleiner
- „Kat vorn“ und „Kat hinten“ heißen jetzt „Vor Kat“ und „Nach Kat“
- Favorit: Der Knopf steht am Ende der Fahrt, oben zeigt eine Zeile Stern und Name. Zwei Hinweistexte in den Fahrtdetails sind weg
- Titel über der großen Karte: im dunklen Design weiß auf dunkler Kapsel, im hellen umgekehrt
- Fahrtdetails und Einstellungen: Der Kopf scheint durch, der Inhalt rollt sichtbar darunter

### Android 1.27.0

- Tempo: Es kommt vom GPS. Der Sensor füllt nur ab 9 km/h die Zeit bis zum nächsten Wert und darf sich nur begrenzt davon entfernen. Vorher lief es davon, wenn das GPS kein Tempo kannte und jemand das Handy bewegte
- Lauf ohne GPS: endet nach 6 Sekunden, statt endlos weiterzulaufen. Höchstwerte der G-Kräfte zählen erst in Fahrt
- Kalibrierung: Die App nimmt von selbst die übliche Lage an, sobald das Handy im Stand 1,5 Sekunden ruhig liegt. Passt der Sensor nicht zum GPS, lernt sie neu
- „Warte auf GPS“ erscheint im Stand erst nach 20 statt 4 Sekunden ohne neuen Wert
- Statuszeile: Namen stehen bei jeder Kachelart fest, Einzelheiten darunter, während der Messung nur beim GPS
- Leistung und Drehmoment: überall ohne die Reibung im Motor (mit Hubraum in der Garage), der Wert ohne Abzug steht klein darunter. Der Schalter unter der Leistungskurve ist immer da und ändert nur die Kurve
- „Beschleunigung quer“: ein Betrag, darunter links und rechts
- Favoriten mit Stern und Name, eigener Filter unter „Fahrten“. Sie werden nie automatisch gelöscht
- Fahrtdetails: Karte der G-Kräfte, geschätzte Motorleistung auch in kW, Erklärung der gestrichelten Linie
- Vergleich: beide Fahrten oder nur eine im Diagramm
- Große Karte: Umschalter für Diagramm, Werte und Start/Ende
- Teilen: interaktiver Link, der die Fahrt in sich trägt. Kein Link mehr zum Repo
- „Live“ beginnt nach 10 Minuten ohne Fahrt von vorn
- Startklar nach dem Verlassen: nur noch, solange Android Auto verbunden ist, statt für eine feste Zeit
- Neue Bezeichnungen, etwa „Zeiten Detail“, „Tools“, „Höhe (ü.d.M.)“ und in den Texten zu PRO

### iPhone 1.27.0

- Tempo: Es kommt vom GPS. Der Sensor füllt nur ab 9 km/h die Zeit bis zum nächsten Wert und darf sich nur begrenzt davon entfernen. Vorher lief es davon, wenn das GPS kein Tempo kannte und jemand das Handy bewegte
- Lauf ohne GPS: endet nach 6 Sekunden, statt endlos weiterzulaufen. Höchstwerte der G-Kräfte zählen erst in Fahrt
- Kalibrierung: Die App nimmt von selbst die übliche Lage an, sobald das Handy im Stand 1,5 Sekunden ruhig liegt. Passt der Sensor nicht zum GPS, lernt sie neu
- „Warte auf GPS“ erscheint im Stand erst nach 20 statt 4 Sekunden ohne neuen Wert
- Statuszeile: Namen stehen bei jeder Kachelart fest, Einzelheiten darunter, während der Messung nur beim GPS
- Leistung und Drehmoment: überall ohne die Reibung im Motor (mit Hubraum in der Garage), der Wert ohne Abzug steht klein darunter. Der Schalter unter der Leistungskurve ist immer da und ändert nur die Kurve
- „Beschleunigung quer“: ein Betrag, darunter links und rechts
- Favoriten mit Stern und Name, eigener Filter unter „Fahrten“. Sie werden nie automatisch gelöscht
- Fahrtdetails: Karte der G-Kräfte, geschätzte Motorleistung auch in kW, Erklärung der gestrichelten Linie
- Vergleich: beide Fahrten oder nur eine im Diagramm
- Große Karte: Umschalter für Diagramm, Werte und Start/Ende
- Teilen: interaktiver Link, der die Fahrt in sich trägt. Kein Link mehr zum Repo
- „Live“ beginnt nach 10 Minuten ohne Fahrt von vorn
- Startklar nach dem Verlassen: nur noch, solange CarPlay verbunden oder die App auf der Uhr offen ist, statt für eine feste Zeit
- Blätter im dunklen Design wieder in den Farben der Seiten, der Kopf durchscheinend grau. Der Titel über der großen Karte steht auf einer Kapsel
- Neue Bezeichnungen, etwa „Zeiten Detail“, „Tools“, „Höhe (ü.d.M.)“ und in den Texten zu PRO

## 1.26

### Android 1.26.0

- Status: Punkt und Name stehen mittig, bei jeder Kachelart
- Status in drei Kacheln: Der Name bleibt stehen, darunter Abweichung und Satelliten, der Sensor der Kalibrierung und der Name des OBD-Adapters. Fehlt etwas, steht dort „Kein Signal“, „Noch offen“, „Getrennt“ oder „Verbinden“
- Automatischer Statuslauf: Jede Angabe steht 3 statt 2,5 Sekunden

### iPhone 1.26.0

- Status: Punkt und Name stehen mittig, bei jeder Kachelart
- Status in drei Kacheln: Der Name bleibt stehen, darunter Abweichung und Satelliten, der Sensor der Kalibrierung und der Name des OBD-Adapters. Fehlt etwas, steht dort „Kein Signal“, „Noch offen“, „Getrennt“ oder „Verbinden“
- Automatischer Statuslauf: Jede Angabe steht 3 statt 2,5 Sekunden
- Kacheln zum Wischen (Zeiten, Wege, Fahrdynamik, Fahrzeugdaten): Die Karte richtet sich nur noch nach der gezeigten Seite, auch solange die anderen noch nicht gemessen sind

## 1.25

### Android 1.25.0

- Fahrtdetails: „Nächste Messung hier starten“ sitzt direkt unter der kleinen Karte, die Koordinaten von Start und Ende stehen in der großen Karte
- Große Karte: Diagramm, Werte und Koordinaten zum Blättern, nach unten wischen klappt sie ein
- 10er-Schritte und Vergleich: Die Einheiten stehen über den Spalten oder in eckigen Klammern hinter dem Namen, Abschnitte heißen etwa „0-100 km/h“
- Leistungskurve: Die App sucht zusammenhängende Anstiege der Drehzahl, ein Abfall heißt geschaltet. Den Gang braucht sie dafür nicht mehr. Meldet ein Auto bei Vollgas nur rund 80 % Gaspedal, zählt das als Vollgas. Die Kurve entsteht jetzt immer, darunter steht das maximale Gaspedal. Ohne Vollgas zählt sie nicht für Trend und Schaltempfehlung. Frühere Fahrten rechnet die App damit neu
- Gang über OBD: Drehzahl und Tempo stecken in jeder Abfrage, die App lernt die Gänge schneller und zählt auch, solange nur der zweite Gang bekannt ist
- Messwerte mit Minimum: Querbeschleunigung (Linkskurve negativ), Zündwinkel, Lambda, Gemischkorrektur, Kraftstoffdruck, Bordspannung und Akkustand
- Beschleunigung und Verzögerung heißen „längs“

### iPhone 1.25.0

- Fahrtdetails: „Nächste Messung hier starten“ sitzt direkt unter der kleinen Karte, die Koordinaten von Start und Ende stehen in der großen Karte
- Große Karte: Diagramm, Werte und Koordinaten zum Blättern, nach unten wischen klappt sie ein
- 10er-Schritte und Vergleich: Die Einheiten stehen über den Spalten oder in eckigen Klammern hinter dem Namen, Abschnitte heißen etwa „0-100 km/h“
- Leistungskurve: Die App sucht zusammenhängende Anstiege der Drehzahl, ein Abfall heißt geschaltet. Den Gang braucht sie dafür nicht mehr. Meldet ein Auto bei Vollgas nur rund 80 % Gaspedal, zählt das als Vollgas. Die Kurve entsteht jetzt immer, darunter steht das maximale Gaspedal. Ohne Vollgas zählt sie nicht für Trend und Schaltempfehlung. Frühere Fahrten rechnet die App damit neu
- Gang über OBD: Drehzahl und Tempo stecken in jeder Abfrage, die App lernt die Gänge schneller und zählt auch, solange nur der zweite Gang bekannt ist
- Messwerte mit Minimum: Querbeschleunigung (Linkskurve negativ), Zündwinkel, Lambda, Gemischkorrektur, Kraftstoffdruck, Bordspannung und Akkustand
- Beschleunigung und Verzögerung heißen „längs“

## 1.24

### Android 1.24.0

- Einstellungen, Kacheln: „Status“ steht so groß da wie die übrigen Namen, „(GPS, Kalibrierung, OBD)“ kleiner dahinter
- „Umschalter“: in Grau, Blau oder passend zum gewählten Hintergrund, neu auch auf Android
- Status: GPS, Kalibrierung und OBD laufen durch und zeigen alle 2,5 Sekunden Quelle, Abweichung, Satelliten und den Namen des Adapters. Abschalten lässt sich das unter „Kacheln“, dann wechselt ein Tipp. „Kalibrieren?“ nennt die Quelle
- „Nächste Messung hier starten“ stellt das Ziel der gewählten Fahrt ein, die erste Ansage nennt ihr Ergebnis
- „Optik“: „Leiste oben“ heißt „Kopf“, „Auswahl oben rechts“ heißt „Knopf für Ziel und Filter“
- Der Strich in Abschnitten steht immer ohne Abstand, 0-100. Die Einstellung dafür entfällt
- Neu eingerichtet zeigt die App beim Messen den Leuchtrand

### iPhone 1.24.0

- Einstellungen, Kacheln: „Status“ steht so groß da wie die übrigen Namen, „(GPS, Kalibrierung, OBD)“ kleiner dahinter
- Behoben: Das Widget bat nach einer Weile darum, die App zu öffnen, obwohl sie offen oder mit CarPlay verbunden war. Es erfährt jetzt laufend, dass die App noch wach ist, und zeichnet sich beim Öffnen immer neu
- Behoben: Hatte iOS die Live-Aktivität beendet (nach 8 Stunden) oder war sie weggewischt, kam sie beim Starten nicht wieder. Die App merkt das jetzt und legt beim Start in der geöffneten App eine neue an
- „Umschalter“: neben Grau und Blau auch passend zum gewählten Hintergrund
- Status: GPS, Kalibrierung und OBD laufen durch und zeigen alle 2,5 Sekunden Quelle, Abweichung, Satelliten und den Namen des Adapters. Abschalten lässt sich das unter „Kacheln“, dann wechselt ein Tipp. „Kalibrieren?“ nennt die Quelle
- „Nächste Messung hier starten“ stellt das Ziel der gewählten Fahrt ein, die erste Ansage nennt ihr Ergebnis
- „Optik“: „Leiste oben“ heißt „Kopf“, „Auswahl oben rechts“ heißt „Knopf für Ziel und Filter“
- Der Strich in Abschnitten steht immer ohne Abstand, 0-100. Die Einstellung dafür entfällt
- Neu eingerichtet zeigt die App beim Messen den Leuchtrand

## 1.23

### Android 1.23.0

- G-Kräfte als Karte: Eine Fläche zeigt den stärksten Wert in jeder Richtung, alle 15 Grad mit einem Punkt. Davor bewegt sich nur noch der orange Punkt, der Strich dorthin ist weg. Jedes Profil hat seine Karte, sie bleibt gespeichert und beginnt mit „Werte zurücksetzen“ von vorn. Bewegungen des Handys im Stand zählen nicht
- 1-ft-Zeile in den 10er-Schritten: „0-100 (1 ft)“ in der Größe der übrigen Zeiten
- Teilen: Die Gruppen heißen „Dokument“, „Für App-Import“ und „Daten“
- Status antippen: GPS wechselt zwischen Genauigkeit und Zahl der Satelliten, auch beim GPS im Handy. OBD zeigt den Namen des Adapters, ohne Verbindung öffnet es die Geräte
- Analyse: Fahrt, Vergleich und Werkzeuge verschwinden beim schnellen Rollen nach unten und kommen beim Rollen nach oben wieder
- „Nächste Messung hier starten“ steht in der Fahrt weiter oben, unter „Analyse öffnen“
- Gedeckte Leiste oben scheint nur noch minimal durch, Kacheln im dunklen Design minimal heller

### iPhone 1.23.0

- G-Kräfte als Karte: Eine Fläche zeigt den stärksten Wert in jeder Richtung, alle 15 Grad mit einem Punkt. Davor bewegt sich nur noch der orange Punkt, der Strich dorthin ist weg. Jedes Profil hat seine Karte, sie bleibt gespeichert und beginnt mit „Werte zurücksetzen“ von vorn. Bewegungen des Handys im Stand zählen nicht
- 1-ft-Zeile in den 10er-Schritten: „0-100 (1 ft)“ in der Größe der übrigen Zeiten
- Teilen: Die Gruppen heißen „Dokument“, „Für App-Import“ und „Daten“
- Status antippen: Bei RaceBox und dragy wechselt die Genauigkeit zur Zahl der Satelliten. iOS nennt sie für das eigene GPS nicht, dort steht die Zahl der Werte pro Sekunde. OBD zeigt den Namen des Adapters, ohne Verbindung öffnet es die Geräte
- Analyse: Fahrt, Vergleich und Werkzeuge verschwinden beim schnellen Rollen nach unten und kommen beim Rollen nach oben wieder
- „Nächste Messung hier starten“ steht in der Fahrt weiter oben, unter „Analyse öffnen“
- Hintergrund „Nur Kopf“ mit gedeckter Leiste: Der Inhalt läuft unter der Leiste weich aus
- Dunkles Design: Hintergrund in Einstellungen und Fahrtdetails schwarz wie auf den übrigen Seiten, die Kacheln bleiben heller

## 1.22

### Android 1.22.0

- Kacheln auf „Messen“ und „Live“ lassen sich in den Einstellungen unter „Kacheln“ am Griff verschieben. Auch die Hauptkachel lässt sich ausblenden
- Status (GPS, Kalibrierung, OBD): Die Anzeige ist entprellt, jeder Wert hat seinen festen Platz, und sie steht auf Wunsch in einer oder in drei Kacheln
- Im Stand gilt der letzte GPS-Wert länger, statt zwischen „Warte auf GPS“ und dem Tempo zu wechseln
- „Mit einer KI besprechen“ auch im Vergleich, mit den Werten beider Fahrten
- GPS- und Gyro-Quelle stehen nur noch in den Fahrtdetails, wenn nicht beide das Handy sind
- Zeiten in 10er-Schritten: mehr Abstand, die Differenz zum vorigen Schritt ist kleiner
- Einstellungen neu geordnet: Messung, Anzeige, Geräte, Garage. „Nullhundert PRO“ steht nur ganz oben, solange es nicht freigeschaltet ist
- Kurzanleitung mit zwei neuen Karten: Kalibrieren und was nach der Fahrt kommt

### iPhone 1.22.0

- Kacheln auf „Messen“ und „Live“ lassen sich in den Einstellungen unter „Kacheln“ am Griff verschieben. Auch die Hauptkachel lässt sich ausblenden
- Status (GPS, Kalibrierung, OBD): Die Anzeige ist entprellt, jeder Wert hat seinen festen Platz, und sie steht auf Wunsch in einer oder in drei Kacheln
- Im Stand gilt der letzte GPS-Wert länger, statt zwischen „Warte auf GPS“ und dem Tempo zu wechseln
- „Mit einer KI besprechen“ auch im Vergleich, mit den Werten beider Fahrten
- GPS- und Gyro-Quelle stehen nur noch in den Fahrtdetails, wenn nicht beide das Handy sind
- Zeiten in 10er-Schritten: mehr Abstand, die Differenz zum vorigen Schritt ist kleiner
- Einstellungen neu geordnet: Messung, Anzeige, Geräte, Garage. „Nullhundert PRO“ steht nur ganz oben, solange es nicht freigeschaltet ist
- Kurzanleitung mit zwei neuen Karten: Kalibrieren und was nach der Fahrt kommt
- Variante 1 und 2 des Designs gelten auch in den Einstellungen und Fahrtdetails
- Lange Auswahllisten, etwa die zweite Fahrt im Vergleich, öffnen sich als eigenes Blatt
- Hält iOS die Ortung im Stand an, stößt die App sie neu an

## 1.21

### Android 1.21.0

- Kalibrieren geht im Stand und dauert zwei Sekunden, beim nächsten Beschleunigen wird die Richtung genauer. Die Kalibrierung bleibt gespeichert und gilt wieder, sobald Handy oder RaceBox gleich geneigt liegen. Ungültige GPS-Werte stören das Lernen nicht mehr
- GPS, Kalibrierung und OBD stehen klein mit kleineren Punkten unter der Hauptkachel statt in einer eigenen Kachel ganz oben. Mit RaceBox heißt es „Kalibrierung RaceBox“
- Bestwerte: Der gewählte Wert bleibt sichtbar, darunter stehen Zeitpunkt und „Fahrt öffnen“. Noch ein Tipp wählt ihn ab, auch in den Fahrtdetails
- 1-ft-Rollout steht klein unten rechts in der Tabelle
- Leistungskurve: „Leistung“ und die Werte darunter bilden einen Block am rechten Rand

### iPhone 1.21.0

- Kalibrieren geht im Stand und dauert zwei Sekunden, beim nächsten Beschleunigen wird die Richtung genauer. Die Kalibrierung bleibt gespeichert und gilt wieder, sobald Handy oder RaceBox gleich geneigt liegen. Ungültige GPS-Werte stören das Lernen nicht mehr
- GPS, Kalibrierung und OBD stehen klein mit kleineren Punkten unter der Hauptkachel statt in einer eigenen Kachel ganz oben. Mit RaceBox heißt es „Kalibrierung RaceBox“
- Bestwerte: Der gewählte Wert bleibt sichtbar, darunter stehen Zeitpunkt und „Fahrt öffnen“. Noch ein Tipp wählt ihn ab, auch in den Fahrtdetails
- 1-ft-Rollout steht klein unten rechts in der Tabelle
- Leistungskurve: „Leistung“ und die Werte darunter bilden einen Block am rechten Rand

## 1.20

### Android 1.20.0

- Zeile mit GPS, Kalibrierung und OBD: immer einzeilig, ohne Rate, mit kräftigerem Grün und Rot. „OBD“ ist grau ohne Verbindung, grün mit Verbindung und zehn Minuten lang rot, wenn sie gerade abgerissen ist
- Die Zeile aktualisiert sich auf „Messen“ auch ohne laufende Messung und lässt sich unter „Kacheln“ ausblenden
- Die gelernte Fahrtrichtung bleibt beim Starten der Messung erhalten
- Schaltpunkte übersichtlicher
- Leistungskurve: Leistung steht rechtsbündig über ihrer Achse, mehr Abstand über dem Diagramm
- 1-ft-Rollout steht in den Tabellen und im Bericht nur noch einmal, für das Ende des gewählten Abschnitts

### iPhone 1.20.0

- Zeile mit GPS, Kalibrierung und OBD: immer einzeilig, ohne Rate, mit kräftigerem Grün und Rot. „OBD“ ist grau ohne Verbindung, grün mit Verbindung und zehn Minuten lang rot, wenn sie gerade abgerissen ist
- Die Zeile aktualisiert sich auf „Messen“ auch ohne laufende Messung und lässt sich unter „Kacheln“ ausblenden
- Die gelernte Fahrtrichtung bleibt beim Starten der Messung erhalten
- Schaltpunkte übersichtlicher
- Leistungskurve: Leistung steht rechtsbündig über ihrer Achse, mehr Abstand über dem Diagramm
- 1-ft-Rollout steht in den Tabellen und im Bericht nur noch einmal, für das Ende des gewählten Abschnitts

## 1.19

### Android 1.19.0

- Teilen: Fahrt oder Aufzeichnung als PDF, als interaktive Seite für den Browser oder als CSV mit Link und Anleitung. CSV und GPX gibt es weiter einzeln
- Nullhundert Pro als Einmalkauf oder Monatsabo. Dazu gehören Android Auto, Uhr, externe Geräte, Analyse, Schaltempfehlung, große Karte und Teilen. Messen, eigene Abschnitte, Fahrten und Live bleiben kostenlos, Demos zeigen alles
- Testversionen haben Pro immer. Mit „App ohne Pro ansehen“ zeigt die App sich wie ohne Kauf
- Baut für Android 16, wie es Google Play verlangt. Signierte Dateien für die Play Console entstehen über `.github/workflows/play.yml`

### iPhone 1.19.0

- Teilen: Fahrt oder Aufzeichnung als PDF, als interaktive Seite für den Browser oder als CSV mit Link und Anleitung. CSV und GPX gibt es weiter einzeln
- Nullhundert Pro als Einmalkauf oder Monatsabo. Dazu gehören CarPlay, Apple Watch, externe Geräte, Analyse, Schaltempfehlung, große Karte und Teilen. Messen, eigene Abschnitte, Fahrten und Live bleiben kostenlos, Demos zeigen alles
- Testversionen haben Pro immer. Mit „App ohne Pro ansehen“ zeigt die App sich wie ohne Kauf

## 1.18

### Android 1.18.0

- Vergleich: neuer Reiter in der Analyse. Zwei beliebige Fahrten nebeneinander, mit allen Zeiten, Höchstwerten und Kurven
- Startpunkt merken: Die App führt dich zur selben Stelle wie bei einer früheren Fahrt, mit Anzeige und Ansage
- Schmale Zeile ganz oben: GPS mit Rate und Genauigkeit, Gyro und OBD. Antippen von „Gyro“ kalibriert neu
- Schaltempfehlung mit Ton
- Diagramme mit fünfmal so vielen Werten, die Auswahl darunter lässt sich einklappen
- Analyse: Einzelheiten zu Klopfen, Gemisch, Luft und Temperaturen. Elektroautos bekommen Leistung und Drehmoment über der Geschwindigkeit
- Messwerte getrennt wählbar: was gemessen wird unter „Messung“, was du nach der Fahrt siehst unter „Anzeige“
- Umschalter lassen sich ziehen
- Startklar nach dem Sperren: Geräte bleiben verbunden, und Android Auto und die Uhr können weiter starten
- OBD zeigt nur noch „verbunden“ und Kacheln, wenn das Auto wirklich Werte liefert
- Fahrtdetails: GPS-Quelle, Gyro-Quelle und Positionsgenauigkeit als eigene Zeilen, alle Tabellen auch mit 1-ft-Rollout
- Große Karte: zurückgelegte Strecke neben der Zeit, alle Messwerte ohne Rollen
- Karten zum Wischen passen ihre Höhe an
- Hinweis, wenn für die Schaltempfehlung die Leistungskurve oder die Gänge fehlen
- Gesperrtes Handy: Der Sensor misst jetzt durchgehend weiter

### iPhone 1.18.0

- Vergleich: neuer Reiter in der Analyse. Zwei beliebige Fahrten nebeneinander, mit allen Zeiten, Höchstwerten und Kurven
- Startpunkt merken: Die App führt dich zur selben Stelle wie bei einer früheren Fahrt, mit Anzeige und Ansage
- Schmale Zeile ganz oben: GPS mit Rate und Genauigkeit, Gyro und OBD. Antippen von „Gyro“ kalibriert neu
- Schaltempfehlung mit Ton
- Diagramme mit fünfmal so vielen Werten, die Auswahl darunter lässt sich einklappen
- Analyse: Einzelheiten zu Klopfen, Gemisch, Luft und Temperaturen. Elektroautos bekommen Leistung und Drehmoment über der Geschwindigkeit
- Messwerte getrennt wählbar: was gemessen wird unter „Messung“, was du nach der Fahrt siehst unter „Anzeige“
- Umschalter lassen sich ziehen
- Beim Rollen darf der Inhalt oben durchscheinen, wählbar unter „Optik“
- OBD zeigt nur noch „verbunden“ und Kacheln, wenn das Auto wirklich Werte liefert
- Fahrtdetails: GPS-Quelle, Gyro-Quelle und Positionsgenauigkeit als eigene Zeilen, alle Tabellen auch mit 1-ft-Rollout
- Große Karte: zurückgelegte Strecke neben der Zeit, alle Messwerte ohne Rollen
- Karten zum Wischen passen ihre Höhe an
- Hinweis, wenn für die Schaltempfehlung die Leistungskurve oder die Gänge fehlen
- Löschen durch Wischen in „Ziel und Abschnitte“ bricht nicht mehr ab, gewählter Antrieb im hellen Design wieder sichtbar

## 1.17

### Android 1.17.0

- Fahrten abspielen: Ein Auto fährt auf der Karte, Diagramm und Messwerte laufen mit
- Schaltempfehlung beim Fahren, einzuschalten in der Analyse unter „Schaltpunkte“
- Leistungskurve mit Griff: Drehmoment und Leistung an jeder Drehzahl ablesen, auch im Vergleich
- Analyse: Zustand prüft jetzt auch Ladedruck und Drehmoment gegen die Vorgabe, Drosselklappe, Gemisch bei Vollgas und die Leistung gegenüber früheren Fahrten
- Beliebig viele Messwerte und neue wie Füllung, Abgastemperatur oder Akkustand. Für Elektroautos blendet die App Motorwerte aus
- Leistung vom Auto auf Wunsch ohne die Reibung im Motor, der Schalter steht unter der Leistungskurve

### iPhone 1.17.0

- Fahrten abspielen: Ein Auto fährt auf der Karte, Diagramm und Messwerte laufen mit
- Schaltempfehlung beim Fahren, einzuschalten in der Analyse unter „Schaltpunkte“
- Leistungskurve mit Griff: Drehmoment und Leistung an jeder Drehzahl ablesen, auch im Vergleich
- Analyse: Zustand prüft jetzt auch Ladedruck und Drehmoment gegen die Vorgabe, Drosselklappe, Gemisch bei Vollgas und die Leistung gegenüber früheren Fahrten
- Beliebig viele Messwerte und neue wie Füllung, Abgastemperatur oder Akkustand. Für Elektroautos blendet die App Motorwerte aus
- Leistung vom Auto auf Wunsch ohne die Reibung im Motor, der Schalter steht unter der Leistungskurve

## 1.16

### Android 1.16.0

- RaceBox: Die Beschleunigung kommt jetzt vom Gerät statt vom Handy, 25-mal pro Sekunde und unabhängig von der Einbaulage. Reißt die Verbindung ab, übernimmt nach 2 Sekunden wieder das Handy. In den Fahrtdetails steht, was gemessen hat
- Strecken als Ziel: ⅛ und ¼ Meile sind voreingestellt, eigene von 15 bis 3000 m unter „Ziel und Abschnitte“, einzugeben in Metern, Meilen oder Fuß
- Kürzerer Strich mit etwas Abstand in Abschnitten wie 0 - 100
- Diagramme und Leistungskurve: feine Trennlinien zwischen Kopf und Werten, auch bei den 10er-Schritten und der geschätzten Motorleistung
- Analyse: Schaltpunkte mit Balken und Marke für die ideale Drehzahl. Im Vergleich stehen beide Werte und die Differenz gleich groß nebeneinander, Besseres grün
- Einstellungen kürzer: Alles fürs Auto liegt auf einer eigenen Seite unter „Geräte“, die Geschwindigkeit vom OBD-Adapter erscheint erst mit Adapter
- Hauptkarte: Kleinere Werte sind mit einem feinen Strich abgetrennt, die große Zahl lässt ihnen mehr Platz
- Einstellungen: neue Seite „Optik“ mit Design, Hintergrund und Anzeige beim Messen. Neu darin: Auswahl oben rechts mit Text oder nur als Symbol, Hintergrund Grau, Strich in Abschnitten mit oder ohne Abstand. Sprache und Einheit haben eine eigene Seite
- Tabelle in 10er-Schritten: Klein neben jeder Zeit steht, wie lange die letzten 10 km/h gedauert haben. ⅛ und ¼ Meile stehen nur noch unter „Nach Strecke“
- Kacheln der Livewerte etwas kleiner
- Mit externem GPS erneuert sich die Geschwindigkeit in der Anzeige bis zu 20-mal pro Sekunde
- Live: Unter dem Tacho steht, ob GPS und Beschleunigung vom Handy oder von einem externen Gerät kommen, beim GPS mit der gemessenen Rate
- Die Hintergrundfarbe färbt nur noch den Kopf der Seiten, unter „Optik“ auf Wunsch wieder die ganze Seite
- Dunkles Design mit dunkleren Grautönen
- Messen: Zu einer Zeit steht auch die Strecke, zu einer Strecke auch die erreichte Geschwindigkeit, live und im Ergebnis. Bei einer Strecke als Ziel steht sie im Lauf groß da
- Diagramm in den Fahrtdetails über Zeit oder Strecke, bei einer Strecke als Ziel zuerst über der Strecke
- Fahrtdetails: dritte Tabelle „Nach Strecke“ mit Zeit und Geschwindigkeit bei 60 ft, 330 ft, ⅛ Meile, 1000 ft, ¼ Meile und eigenen Strecken
- Android Auto und Wear OS: im Lauf Zeit und zweiter Wert

### iPhone 1.16.0

- Startklar nach dem Sperren, einstellbar unter CarPlay: Externe Geräte bleiben verbunden, und das Widget startet die Messung auch bei gesperrtem iPhone. Mit CarPlay gilt das während der ganzen Fahrt
- RaceBox: Die Beschleunigung kommt jetzt vom Gerät statt vom Handy, 25-mal pro Sekunde und unabhängig von der Einbaulage. Reißt die Verbindung ab, übernimmt nach 2 Sekunden wieder das Handy. In den Fahrtdetails steht, was gemessen hat
- Strecken als Ziel: ⅛ und ¼ Meile sind voreingestellt, eigene von 15 bis 3000 m unter „Ziel und Abschnitte“, einzugeben in Metern, Meilen oder Fuß
- Kürzerer Strich mit etwas Abstand in Abschnitten wie 0 - 100
- Diagramme und Leistungskurve: feine Trennlinien zwischen Kopf und Werten, auch bei den 10er-Schritten und der geschätzten Motorleistung
- Analyse: Schaltpunkte mit Balken und Marke für die ideale Drehzahl. Im Vergleich stehen beide Werte und die Differenz gleich groß nebeneinander, Besseres grün
- Einstellungen kürzer: Alles fürs Auto liegt auf einer eigenen Seite unter „Geräte“, die Geschwindigkeit vom OBD-Adapter erscheint erst mit Adapter
- Hauptkarte: Kleinere Werte sind mit einem feinen Strich abgetrennt, die große Zahl lässt ihnen mehr Platz
- Einstellungen: neue Seite „Optik“ mit Design, Hintergrund und Anzeige beim Messen. Neu darin: Auswahl oben rechts mit Text oder nur als Symbol, Hintergrund Grau, Strich in Abschnitten mit oder ohne Abstand. Sprache und Einheit haben eine eigene Seite
- Tabelle in 10er-Schritten: Klein neben jeder Zeit steht, wie lange die letzten 10 km/h gedauert haben. ⅛ und ¼ Meile stehen nur noch unter „Nach Strecke“
- Kacheln der Livewerte etwas kleiner
- Mit externem GPS erneuert sich die Geschwindigkeit in der Anzeige bis zu 20-mal pro Sekunde
- Live: Unter dem Tacho steht, ob GPS und Beschleunigung vom Handy oder von einem externen Gerät kommen, beim GPS mit der gemessenen Rate
- Die Hintergrundfarbe färbt nur noch den Kopf der Seiten, unter „Optik“ auf Wunsch wieder die ganze Seite
- Dunkles Design mit den Grautönen von Apple
- Messen: Zu einer Zeit steht auch die Strecke, zu einer Strecke auch die erreichte Geschwindigkeit, live und im Ergebnis. Bei einer Strecke als Ziel steht sie im Lauf groß da
- Diagramm in den Fahrtdetails über Zeit oder Strecke, bei einer Strecke als Ziel zuerst über der Strecke
- Fahrtdetails: dritte Tabelle „Nach Strecke“ mit Zeit und Geschwindigkeit bei 60 ft, 330 ft, ⅛ Meile, 1000 ft, ¼ Meile und eigenen Strecken
- CarPlay: im Lauf Zeit und zweiter Wert
- Umschalter in Grau oder Blau, wählbar unter „Optik“
- Neuer Umschalter als breite Kapsel, Ziel und Filter wieder mit Text in der Titelleiste, kleineres Profilbild mit Rand aus Glas
- Helles Design mit weißem Hintergrund und grauen Kacheln. Einstellungen und andere Blätter liegen sichtbar eine Ebene höher: hellgrau mit weißen Kacheln, im dunklen Design dunkelgrau

## 1.15

### Android 1.15.0

- Bestwerte: Zweimal antippen öffnet die Fahrt oder Aufzeichnung dazu, der erste Tipp zeigt Datum und Uhrzeit
- Fahrtdetails: Ein angetippter Höchstwert setzt den Griff im Diagramm an seine Stelle
- Live: dritte Seite „Strecke“ mit zurückgelegter Strecke, Höhenmetern und Höhenprofil seit dem Zurücksetzen
- Diagramme: Jede Größe hat eine deutlich andere Farbe, auch bei Rot-Grün-Schwäche
- Fahrtdetails: Zeit oder Weg antippen zeigt nur diesen Abschnitt im Diagramm. Die Strecke steht wieder in der Tabelle, die Höhe ohne Zusatz
- Hintergrund in sechs festen Farben wählbar
- ⅛ und ¼ Meile stehen immer in der Tabelle in 10er-Schritten, die ¼ Meile auch bei den Bestzeiten. Neue Demo „Viertelmeile“
- Live: Tacho und G-Kreis mit blauem Rand und orangem Akzent, die Größe richtet sich nach der Zahl der Messwerte
- Diagramm in den Fahrtdetails mit Linie abgesetzt, Gast-Profil in Blau
- Neues Logo mit Verlauf und weichem Schatten
- Einstellungen neu geordnet: Garage, Geräte, Messung, Anzeige, Android Auto und Hilfe. Die Sprachausgabe steht jetzt unter „Messung“
- Beim Verbinden steht, welche GPS-Geräte und OBD-Adapter passen
- Einheitlich Google Sans Flex, auch in Diagrammen und Android Auto
- Hinweis überall: Nach dem Start darf sich das Handy nicht mehr bewegen
- Im Auto bleibt das Ergebnis 20 Sekunden groß stehen und danach, solange das Auto steht. Danach steht es klein als „Zuletzt 4,03 s“ dabei, sobald die App wieder bereit ist
- Im Auto steht jetzt „Bereit für 80–120“ und „80–120 läuft“, wichtig bei Zielen aus der Fahrt. Vorher steht dort „Die Zeit beginnt bei 80 km/h“
- Android Auto: Unter „Fahrten“ stehen auch die übrigen Zeiten
- Wear OS: Geschwindigkeit, G-Kräfte und Hinweise auch vor der Fahrt, Zielwechsel auch bei laufender Messung
- Einstellung „Variante 2“ zum Ausprobieren: Hintergrund und Kacheln tauschen die Farbe, in Hell und Dunkel
- Messwerte in größeren Kacheln, höchstens zwei nebeneinander
- Neue Namen: „Lauf“ heißt „Fahrt“, „Tempo“ „Geschwindigkeit“, „Querkraft“ „Querbeschleunigung“. Die mitgeschriebene ganze Strecke heißt jetzt „Aufzeichnung“
- Dunkles Design: Kacheln eine Spur heller
- Überschriften und große Werte in Google Sans Flex, Titelleiste niedriger
- Dunkles Design: Titelleiste und Leiste unten im Grau der Kacheln, beide durchscheinend
- „Messung starten“ niedriger und ruhiger in der Farbe, Profilbild größer
- Laufdetails: Abschnitt größer, Vergleich kleiner und als „Neuer Bestwert – 0,20 s besser“, Zeit oben bündig
- Laufdetails: Werte über dem Diagramm in gleich breiten Spalten, kleinere Knöpfe für die Größen
- Laufdetails: Reihenfolge jetzt Diagramm, Wertung, „Analyse öffnen“, 10er-Schritte, dort mit Einheit
- Ist der Unterschied zum Bestwert kleiner als die Anzeige, steht nicht mehr „0,00 s besser“ da

### iPhone 1.15.0

- Bestwerte: Zweimal antippen öffnet die Fahrt oder Aufzeichnung dazu, der erste Tipp zeigt Datum und Uhrzeit
- Fahrtdetails: Ein angetippter Höchstwert setzt den Griff im Diagramm an seine Stelle
- Live: dritte Seite „Strecke“ mit zurückgelegter Strecke, Höhenmetern und Höhenprofil seit dem Zurücksetzen
- Diagramme: Jede Größe hat eine deutlich andere Farbe, auch bei Rot-Grün-Schwäche
- Abstände: Auf jedem Reiter beginnt der Inhalt an derselben Stelle, unter den Umschaltern ist mehr Platz
- Fahrtdetails: Zeit oder Weg antippen zeigt nur diesen Abschnitt im Diagramm. Die Strecke steht wieder in der Tabelle, die Höhe ohne Zusatz
- Hintergrund in sechs festen Farben wählbar
- ⅛ und ¼ Meile stehen immer in der Tabelle in 10er-Schritten, die ¼ Meile auch bei den Bestzeiten. Neue Demo „Viertelmeile“
- Live: Tacho und G-Kreis mit blauem Rand und orangem Akzent, die Größe richtet sich nach der Zahl der Messwerte
- Diagramm in den Fahrtdetails mit Linie abgesetzt, Gast-Profil in Blau
- Auswahl oben rechts als runder Knopf ohne Text
- Neues Logo mit Verlauf und weichem Schatten
- Einstellungen neu geordnet: Garage, Geräte, Messung, Anzeige, CarPlay und Hilfe. Die Sprachausgabe steht jetzt unter „Messung“
- Beim Verbinden steht, welche GPS-Geräte und OBD-Adapter passen
- Schriftgrößen einheitlich in den Stufen von Apple
- Zweites Widget „Letzte Fahrt“ mit allen Zeiten, Datum und Uhrzeit, klein und mittel
- Hinweis überall: Nach dem Start darf sich das Handy nicht mehr bewegen
- Im Auto bleibt das Ergebnis 20 Sekunden groß stehen und danach, solange das Auto steht. Danach steht es klein als „Zuletzt 4,03 s“ dabei, sobald die App wieder bereit ist
- Im Auto steht jetzt „Bereit für 80–120“ und „80–120 läuft“, wichtig bei Zielen aus der Fahrt. Vorher steht dort „Die Zeit beginnt bei 80 km/h“
- Apple Watch: Geschwindigkeit, G-Kräfte und Hinweise auch vor der Fahrt
- Hauptkarte: Farbverlauf ohne Kante, auch wenn die Karte ihre Größe ändert
- Profilbild so groß wie der Knopf für die Einstellungen
- „Analyse“: Umschalter etwas tiefer und mit größerer Schrift
- Helles Design: Hintergrund eine Spur dunkler
- Einstellung „Variante 2“ zum Ausprobieren: Hintergrund und Kacheln tauschen die Farbe, in Hell und Dunkel
- Messwerte in größeren Kacheln, höchstens zwei nebeneinander
- Neue Namen: „Lauf“ heißt „Fahrt“, „Tempo“ „Geschwindigkeit“, „Querkraft“ „Querbeschleunigung“. Die mitgeschriebene ganze Strecke heißt jetzt „Aufzeichnung“
- Dunkles Design: Kacheln eine Spur heller
- Laufdetails: Abschnitt größer, Vergleich kleiner und als „Neuer Bestwert – 0,20 s besser“, Zeit oben bündig
- Laufdetails: Werte über dem Diagramm in gleich breiten Spalten, kleinere Knöpfe für die Größen
- Laufdetails: Reihenfolge jetzt Diagramm, Wertung, „Analyse öffnen“, 10er-Schritte, dort mit Einheit
- Ist der Unterschied zum Bestwert kleiner als die Anzeige, steht nicht mehr „0,00 s besser“ da

## 1.14

### Android 1.14.0

- Moderneres Design: Titelleiste aus Milchglas (ab Android 12), sanfte Verläufe in Hauptkarte und Kurven
- Dunkles Design in den Stufen von iOS: Hintergrund schwarz, Kacheln grau, Kacheln darin heller
- Laufdetails neu geordnet: Zeiten, Wege, Fahrdynamik und Fahrzeugdaten stehen ganz oben, darunter das Diagramm mit kleinerer Zeit
- Tabelle in 10er-Schritten direkt unter dem Diagramm, immer offen. Wischen wechselt zwischen Zeiten und Wegen, dazu ⅛ und ¼ Meile
- „Analyse“: „Lauf“ und „Werkzeuge“ sind jetzt Reiter unter der Titelleiste und bleiben beim Rollen stehen
- „Maxima“ heißt jetzt „Fahrdynamik“ und steht nach den Wegen, auch in den Einstellungen und bei den Bestwerten auf „Messen“
- Die Dichtehöhe steht als Erklärung bei der Höhe über dem Meer, die doppelte „Strecke für 0–100“ entfällt

### iPhone 1.14.0

- Moderneres Design: Der Inhalt scheint unter der Titelleiste durch, sanfte Verläufe in Hauptkarte und Kurven
- Dunkles Design in den Stufen von iOS: Hintergrund schwarz, Kacheln grau, Kacheln darin heller
- Umschalter und Symbole von iOS selbst für Ansichten, Filter und Einstellungen
- Laufdetails neu geordnet: Zeiten, Wege, Fahrdynamik und Fahrzeugdaten stehen ganz oben, darunter das Diagramm mit kleinerer Zeit
- Tabelle in 10er-Schritten direkt unter dem Diagramm, immer offen. Wischen wechselt zwischen Zeiten und Wegen, dazu ⅛ und ¼ Meile
- „Analyse“: „Lauf“ und „Werkzeuge“ stehen im Umschalter von iOS unter der Titelleiste und bleiben beim Rollen stehen
- „Maxima“ heißt jetzt „Fahrdynamik“ und steht nach den Wegen, auch in den Einstellungen und bei den Bestwerten auf „Messen“
- Die Dichtehöhe steht als Erklärung bei der Höhe über dem Meer, die doppelte „Strecke für 0–100“ entfällt

## 1.13

### Android 1.13.1

- Bereich „Werkzeuge“ unter „Analyse“: korrigierte Zeit berechnen, Motorleistung aus einem Lauf oder einer Zeit, Fehlerspeicher
- Fehlerspeicher mit OBD-Adapter auslesen und auf Wunsch löschen, nur bei stehendem Motor
- Laufdetails: „Korrigierte Zeit (auf 0 % Steigung umgerechnet)“, sobald die Steigung bekannt ist
- Android Auto: Vor und Zurück wechseln das Ziel
- Dunkles Design: grauer Hintergrund, schwarze Kacheln
- Kurzanleitung beim ersten Öffnen, später in den Einstellungen. Dort stehen auch Version und Neuerungen

### iPhone 1.13.1

- Bereich „Werkzeuge“ unter „Analyse“: korrigierte Zeit berechnen, Motorleistung aus einem Lauf oder einer Zeit, Fehlerspeicher
- Fehlerspeicher mit OBD-Adapter auslesen und auf Wunsch löschen, nur bei stehendem Motor
- Laufdetails: „Korrigierte Zeit (auf 0 % Steigung umgerechnet)“, sobald die Steigung bekannt ist
- Widget für CarPlay und Home-Bildschirm: zweiter Knopf wechselt das Ziel
- Fehler behoben: Starten und Beenden im Widget lief verkehrt herum, wenn iOS das Widget verspätet neu gezeichnet hatte
- Live-Kachel in CarPlay wieder mit weißer Schrift, der farbige Hintergrund kam dort nicht an
- Dunkles Design: grauer Hintergrund, schwarze Kacheln
- Kurzanleitung beim ersten Öffnen, später in den Einstellungen. Dort stehen auch Version und Neuerungen

## 1.12

### Android 1.12.0

- Neue Seite „Analyse“ mit OBD-Adapter: Leistungskurve, Schaltpunkte mit bester Schaltdrehzahl, Schaltzeit, Ladedruckaufbau, Zustand, Fehlerspeicher (nur lesen) und Vergleich vor und nach einem Umbau
- „Mit einer KI besprechen“ teilt Frage und Messwerte als Text
- Mehr OBD-Werte: Gang, Lambda, Gemischkorrektur, Kraftstoffdruck, Einspritzbeginn, Kat-Temperaturen, Verbrauch
- „Tempo vom OBD-Adapter“ ersetzt auf Wunsch das Tempo vom Handy-GPS
- ¼ Meile in den Läufen
- Koordinaten von Start und Ende kopieren oder in einer Karten-App öffnen
- Diagramme zeigen eine freie Auswahl und beginnen mit Tempo. Beim Ziehen des Reglers rollt die Seite nicht mehr mit
- Differenzmarke im Diagramm: Marke setzen, Regler ziehen, und alle Werte zeigen den Unterschied. Gitter jetzt auch senkrecht, die Zeit steht groß darüber
- Android Auto zeigt nach dem Start sofort das Tempo, das Bild hat die Farbe der Hauptkarte: grün bereit, orange im Lauf, gold bei neuem Bestwert
- Einstellungen stehen jetzt oben rechts auf jeder Seite
- „Empfindlichkeit beim Anfahren“ einstellbar, Voreinstellung weniger empfindlich als bisher
- Der G-Kreis auf „Messen“ ist ausgeblendet, einschalten unter „Kacheln“
- Kacheln lassen sich nur noch in den Einstellungen ausblenden, damit das Wischen wieder zuverlässig geht

### iPhone 1.12.0

- Neue Seite „Analyse“ mit OBD-Adapter: Leistungskurve, Schaltpunkte mit bester Schaltdrehzahl, Schaltzeit, Ladedruckaufbau, Zustand, Fehlerspeicher (nur lesen) und Vergleich vor und nach einem Umbau
- „Mit einer KI besprechen“ teilt Frage und Messwerte als Text
- Mehr OBD-Werte: Gang, Lambda, Gemischkorrektur, Kraftstoffdruck, Einspritzbeginn, Kat-Temperaturen, Verbrauch
- „Tempo vom OBD-Adapter“ ersetzt auf Wunsch das Tempo vom Handy-GPS
- ¼ Meile in den Läufen
- Koordinaten von Start und Ende kopieren oder in einer Karten-App öffnen
- Diagramme zeigen eine freie Auswahl und beginnen mit Tempo. Beim Ziehen des Reglers rollt die Seite nicht mehr mit
- Differenzmarke im Diagramm: Marke setzen, Regler ziehen, und alle Werte zeigen den Unterschied. Gitter jetzt auch senkrecht, die Zeit steht groß darüber
- CarPlay zeigt nach dem Start sofort das Tempo, die Live-Kachel hat die Farbe der Hauptkarte: grün bereit, orange im Lauf, gold bei neuem Bestwert
- Einstellungen stehen jetzt oben rechts auf jeder Seite
- „Empfindlichkeit beim Anfahren“ einstellbar, Voreinstellung weniger empfindlich als bisher
- Der G-Kreis auf „Messen“ ist ausgeblendet, einschalten unter „Kacheln“
- Kacheln lassen sich nur noch in den Einstellungen ausblenden, damit das Wischen wieder zuverlässig geht

## 1.11

### Android 1.11.1

- „Live“ aufgeräumt: Tempo und G-Kräfte sind kleiner, das höchste Tempo steht am Ende des Bogens, die höchsten G-Kräfte rund um den Kreis, links und rechts getrennt. Alle Werte darunter liegen in einer Kachel
- Neuer Bereich „Konfiguration“: Messwerte auswählen (auch Tempo und G-Kräfte), Kacheln ein- und ausblenden, Anzeige beim Messen
- Kacheln auf „Messen“ und „Live“ lange drücken, um sie auszublenden. Die oberste bleibt
- Externes GPS und OBD-Adapter werden getrennt verbunden
- Design wählbar: Automatisch, Hell oder Dunkel
- „Lauflicht“ ist die neue Voreinstellung beim Messen

### iPhone 1.11.1

- „Live“ aufgeräumt: Tempo und G-Kräfte sind kleiner, das höchste Tempo steht am Ende des Bogens, die höchsten G-Kräfte rund um den Kreis, links und rechts getrennt. Alle Werte darunter liegen in einer Kachel
- Neuer Bereich „Konfiguration“: Messwerte auswählen (auch Tempo und G-Kräfte), Kacheln ein- und ausblenden, Anzeige beim Messen
- Kacheln auf „Messen“ und „Live“ lange drücken, um sie auszublenden. Die oberste bleibt
- Externes GPS und OBD-Adapter werden getrennt verbunden
- Design wählbar: Automatisch, Hell oder Dunkel
- „Lauflicht“ ist die neue Voreinstellung beim Messen

### Android 1.11.0

- RaceBox und dragy geprüft: Mit nachgebildeten Geräten nutzt die App nur deren GPS und keinen Wert vom Handy. Fällt das Gerät im Lauf aus, übernimmt das Handy
- Neue Demos „Aus dem Stand mit RaceBox“ und „mit dragy“ über den echten Leseweg der Geräte
- Details von Läufen und Fahrten: Zeiten, Maxima, Wege und Fahrzeugdaten in einer Kachel zum Wischen. Eine Zeit antippen zeigt sie oben und im Diagramm
- Neue Läufe speichern ihre höchste Querkraft
- App für Wear OS: Starten, Beenden, Ziel wählen, laufendes Tempo und Ergebnis mit Vibration. Gemessen wird auf dem Handy
- Android Auto: neue Liste mit Bestwerten, Ansage im Auto ein- und ausschalten

### iPhone 1.11.0

- RaceBox und dragy geprüft: Mit nachgebildeten Geräten nutzt die App nur deren GPS und keinen Wert vom Handy. Fällt das Gerät im Lauf aus, übernimmt das Handy
- Neue Demos „Aus dem Stand mit RaceBox“ und „mit dragy“ über den echten Leseweg der Geräte
- Details von Läufen und Fahrten: Zeiten, Maxima, Wege und Fahrzeugdaten in einer Kachel zum Wischen. Eine Zeit antippen zeigt sie oben und im Diagramm
- Neue Läufe speichern ihre höchste Querkraft
- Widget für CarPlay und Home-Bildschirm: letzte Zeit sehen, Messung starten und beenden
- „Startklar bleiben“: Mit CarPlay hält sich die App nach dem Verlassen noch 30 Minuten bereit, danach muss sie am iPhone geöffnet werden

## 1.10

### Android 1.10.0

- RaceBox und dragy: Das genaue GPS ersetzt das vom Handy, sobald das Gerät verbunden ist. Die Zeiten werden dadurch deutlich genauer
- OBD-Adapter mit Bluetooth LE, etwa Veepeak: Drehzahl, Drehmoment, Leistung, Ladedruck und zwölf weitere Werte, soweit das Auto sie liefert. Die App liest nur, sie ändert nichts am Auto
- Neuer Abschnitt „Geräte“ in den Einstellungen. Einmal verbinden, danach findet die App das Gerät von selbst. Bis zu sechs Fahrzeugdaten lassen sich auswählen
- Auf „Messen“ und „Live“ steht der aktuelle Wert groß und das Maximum klein darunter, auch bei den G-Kräften
- Läufe und Fahrten speichern die Fahrzeugdaten: in den Diagrammen, als Maximum und in der CSV
- Die Demo zeigt die gewählten Fahrzeugdaten auch ohne Adapter
- Seite „Live“ ganz in Kacheln. Nach dem Wischen wird aus dem Tacho der G-Kreis
- Bestwerte zum Wischen: Bestzeiten, Maxima mit Querkraft, kürzeste Wege und Fahrzeugdaten
- Beschleunigung, Verzögerung und Querkraft statt Gas, Bremse und Kurve, überall „Max. Tempo“
- Fünf neue Anzeigen beim Messen: Tempolinie aus der Mitte, Schaltblitz, Seitenbalken, Farbschein und keine. „Punkt“ entfällt

### iPhone 1.10.0

- RaceBox und dragy: Das genaue GPS ersetzt das vom Handy, sobald das Gerät verbunden ist. Die Zeiten werden dadurch deutlich genauer
- OBD-Adapter mit Bluetooth LE, etwa Veepeak: Drehzahl, Drehmoment, Leistung, Ladedruck und zwölf weitere Werte, soweit das Auto sie liefert. Die App liest nur, sie ändert nichts am Auto
- Neuer Abschnitt „Geräte“ in den Einstellungen. Einmal verbinden, danach findet die App das Gerät von selbst. Bis zu sechs Fahrzeugdaten lassen sich auswählen
- Auf „Messen“ und „Live“ steht der aktuelle Wert groß und das Maximum klein darunter, auch bei den G-Kräften
- Läufe und Fahrten speichern die Fahrzeugdaten: in den Diagrammen, als Maximum und in der CSV
- Die Demo zeigt die gewählten Fahrzeugdaten auch ohne Adapter
- Seite „Live“ ganz in Kacheln. Nach dem Wischen wird aus dem Tacho der G-Kreis
- Bestwerte zum Wischen: Bestzeiten, Maxima mit Querkraft, kürzeste Wege und Fahrzeugdaten
- Beschleunigung, Verzögerung und Querkraft statt Gas, Bremse und Kurve, überall „Max. Tempo“
- Fünf neue Anzeigen beim Messen: Tempolinie aus der Mitte, Schaltblitz, Seitenbalken, Farbschein und keine. „Punkt“ entfällt

## 1.9

### Android 1.9.0

- Beschleunigen über 200 km/h: Die Grenze bei 206 km/h ist weg, ein Lauf darf jetzt bis zu 4 Minuten dauern. Damit gehen auch 0–250, 200–280 und eigene Abschnitte bis 350 km/h
- Lange Läufe sind genauer, weil sich die Steigung unterwegs ändern darf
- „Hauptwert“ heißt jetzt „Ziel“ und gilt nur für die Seite „Messen“
- Die Seite „Läufe“ hat eine eigene Auswahl. „Min–Max“ zeigt bei jedem Lauf den gefahrenen Bereich, ein fester Abschnitt nur Läufe, die ihn enthalten, mit Zeit
- In einem Lauf bestimmt der angetippte Abschnitt die große Zahl und die Diagramme
- Messanzeige in drei Farben: rot außerhalb des Messbereichs, orange darin, grün mit erreichtem Ziel. Sie läuft in einem eigenen Streifen unter der Titelleiste, der Punkt steht auf jeder Seite mittig
- Tempolinie ist voll, wenn das Ziel erreicht ist. Neu ist der wachsende Rand, der Herzschlag entfällt
- Höchstwerte und Bestwerte stehen in einzelnen Kacheln, der Tacho sitzt tiefer
- Ein neuer Bestwert leuchtet golden
- „Bisherige Bestzeit“ statt „Zu schlagen“ in der Hauptkarte
- Behoben: Kurz nach dem Anhalten konnte die App einen Start erkennen, obwohl das Auto stand

### iPhone 1.9.0

- Beschleunigen über 200 km/h: Die Grenze bei 206 km/h ist weg, ein Lauf darf jetzt bis zu 4 Minuten dauern. Damit gehen auch 0–250, 200–280 und eigene Abschnitte bis 350 km/h
- Lange Läufe sind genauer, weil sich die Steigung unterwegs ändern darf
- „Hauptwert“ heißt jetzt „Ziel“ und gilt nur für die Seite „Messen“
- Die Seite „Läufe“ hat eine eigene Auswahl. „Min–Max“ zeigt bei jedem Lauf den gefahrenen Bereich, ein fester Abschnitt nur Läufe, die ihn enthalten, mit Zeit
- In einem Lauf bestimmt der angetippte Abschnitt die große Zahl und die Diagramme
- Messanzeige in drei Farben: rot außerhalb des Messbereichs, orange darin, grün mit erreichtem Ziel. Sie läuft in einem eigenen Streifen unter der Titelleiste, der Punkt steht auf jeder Seite mittig
- Tempolinie ist voll, wenn das Ziel erreicht ist. Neu ist der wachsende Rand, der Herzschlag entfällt
- Höchstwerte und Bestwerte stehen in einzelnen Kacheln, der Tacho sitzt tiefer
- Ein neuer Bestwert leuchtet golden
- „Bisherige Bestzeit“ statt „Zu schlagen“ in der Hauptkarte
- Behoben: Kurz nach dem Anhalten konnte die App einen Start erkennen, obwohl das Auto stand

## 1.8

### Android 1.8.0

- Läufe und Fahrten lassen sich als CSV oder GPX speichern und wieder einlesen, auch zwischen Android und iPhone
- Solange die Messung an ist, zeichnet die App die ganze Fahrt auf: mit Karte, Diagrammen, Dauer, Höchstwerten und den Läufen darin. Fahrten stehen unter „Läufe“
- Laufdetails mit Diagrammen für Tempo, g-Kraft, Höhe und Strecke zum Durchwischen, dazu eine freie Kombination. Ein Griff auf der Zeitachse zeigt alle Werte zu jedem Zeitpunkt
- Gefahrene Strecke auf einer Karte von OpenFreeMap. Aufgezeichnete Wege bleiben auf dem Handy
- Zurückgelegte Strecke, Höhe über dem Meer, Dichtehöhe und Zeiten in 10er-Schritten
- Seite „Messen“ neu geordnet: Die Hauptkarte zeigt immer Tempo und Zeit, während des Laufs das Tempo groß und darunter die Zeit, die es zu schlagen gilt
- Ein fertiger Lauf ist klar zu erkennen, ein neuer Bestwert leuchtet lila
- G-Anzeige zeigt, wohin es einen drückt: beim Gasgeben nach hinten. Daneben die Spitzenwerte des Laufs mit Höchsttempo
- Auf jeder Seite ist zu sehen, dass gemessen wird. Zum Ausprobieren stehen sechs Varianten in den Einstellungen
- Hauptkarte zeigt während der Messung die GPS-Genauigkeit und warnt, wenn der Lauf so nicht zählt
- Jeder Lauf ist gültig oder ungültig. Ungültig sind Läufe mit eindeutig mehr als 1 % Gefälle (beim Bremsen Steigung), GPS schlechter als 15 m oder einer Lücke im GPS. Sie bleiben gespeichert, zählen aber nicht als Bestwert
- Steigung aus Barometer und GPS zusammen, mit Unsicherheit, auch auf kurzen Strecken
- Seite „Tempo“ heißt jetzt „Live“: Tempo im Tacho, der beim Höchsttempo des Profils voll ist, darunter die Höchstwerte
- Sechs Demofahrten wie beim iPhone, zu finden in den Einstellungen
- Garage, Autoliste, Umbauten, Leistungsschätzung, Wetter und Profilbild wie beim iPhone
- Luftdruck und Höhe werden aufgezeichnet, wenn das Handy ein Barometer hat, und stehen im CSV-Export
- Android Auto zeigt unter „Läufe“ die des gewählten Autos
- Höchsttempo, stärkste Beschleunigung und Bremsung bei den Bestwerten
- Weniger Hinweistexte in den Einstellungen

### iPhone 1.8.0

- Läufe und Fahrten lassen sich als CSV oder GPX teilen und wieder einlesen, auch zwischen iPhone und Android
- Solange die Messung an ist, zeichnet die App die ganze Fahrt auf: mit Karte, Diagrammen, Dauer, Höchstwerten und den Läufen darin. Fahrten stehen unter „Läufe“
- Laufdetails mit Diagrammen für Tempo, g-Kraft, Höhe und Strecke zum Durchwischen, dazu eine freie Kombination. Ein Griff auf der Zeitachse zeigt alle Werte zu jedem Zeitpunkt
- Gefahrene Strecke auf Apple Karten. Der genaue Ort bleibt auf dem iPhone
- Zurückgelegte Strecke, Höhe über dem Meer, Dichtehöhe und Zeiten in 10er-Schritten
- Seite „Messen“ neu geordnet: Die Hauptkarte zeigt immer Tempo und Zeit, während des Laufs das Tempo groß und darunter die Zeit, die es zu schlagen gilt
- Ein fertiger Lauf ist klar zu erkennen, ein neuer Bestwert leuchtet lila
- G-Anzeige zeigt, wohin es einen drückt: beim Gasgeben nach hinten. Daneben die Spitzenwerte des Laufs mit Höchsttempo
- Unten stehen alle Bestwerte samt Höchsttempo und G-Kräften
- G-Anzeige fällt bei langem, starkem Beschleunigen nicht mehr aus
- Hauptkarte zeigt während der Messung die GPS-Genauigkeit und warnt, wenn der Lauf so nicht zählt
- Jeder Lauf ist gültig oder ungültig. Ungültig sind Läufe mit eindeutig mehr als 1 % Gefälle (beim Bremsen Steigung), GPS schlechter als 15 m oder einer Lücke im GPS. Sie bleiben gespeichert, zählen aber nicht als Bestwert
- Steigung aus Barometer und GPS zusammen, mit Unsicherheit, auch auf kurzen Strecken
- Seite „Tempo“ heißt jetzt „Live“: Tempo im Tacho, der beim Höchsttempo des Profils voll ist, darunter die Höchstwerte
- Auf jeder Seite ist zu sehen, dass gemessen wird. Zum Ausprobieren stehen sechs Varianten in den Einstellungen
- Profilbild auf allen Seiten außer den Einstellungen, und kleiner
- „Alle Läufe“ lässt sich auf der Seite „Läufe“ immer wählen
- Schalter in den Einstellungen stehen wieder mittig
- Sechs Demofahrten: aus dem Stand, Gegenrichtung, aus der Fahrt, Vollbremsung, kurvige Strecke und schlechtes GPS. Sie nutzen Auto, Beladung und Hauptwert und zeigen auch Wetter, Leistung und Höchstwerte
- Demoläufe bleiben gespeichert, zählen aber nicht gegen echte Bestwerte. Sie brechen nicht mehr ab, wenn man die Mitteilungen öffnet
- Wetter lädt immer, der Schalter dafür entfällt

## 1.7

### iPhone 1.7.0

- Garage in den Einstellungen: mehrere Autos, Auswahl nach Marke, Modell, Baujahr und Motor oder selbst eingetragen
- Autoliste aus dem Netz, monatlich neu, der letzte Stand bleibt ohne Verbindung nutzbar
- Umbauten abweichend von der Serie, mit Notiz. Sie gelten nur für neue Läufe, berichtigte Serienwerte auch für alte
- Schätzung der Motorleistung nach jedem Beschleunigungslauf, als Wert mit Bereich
- Angaben, die sie genauer machen: Beladung, Temperatur, Antrieb, Drehzahl, Reifen, Maße, Stirnfläche und cw-Wert
- Luftdruck und Höhe werden aufgezeichnet und stehen im CSV-Export
- Temperatur und Wind zum Lauf vom Deutschen Wetterdienst, abschaltbar
- Rundes Profilbild oben links, als Farbe oder eigenes Foto: Auto aus der Garage oder Gast. Letzter Lauf und Bestwerte richten sich danach, „Alle Läufe“ zeigt alles
- Höchsttempo, stärkste Beschleunigung und Bremsung bei den Bestwerten

## 1.6

### Android 1.6.0

- Neue Seite „Tempo“, die nur die Geschwindigkeit zeigt, auch ohne laufende Messung
- Einheit wählbar: km/h oder mph, auch für Android Auto und Ansage
- 1-ft-Rollout für Zeiten ab 0, auch für gespeicherte Läufe
- Hauptkarte in der Farbe des Zustands: blau aus, grau warten, grün bereit, orange während der Messung

### iPhone 1.6.0

- Neue Seite „Tempo“, die nur die Geschwindigkeit zeigt, auch ohne laufende Messung
- Einheit wählbar: km/h oder mph, auch für CarPlay und Ansage
- 1-ft-Rollout für Zeiten ab 0, auch für gespeicherte Läufe
- Die Seite „Messen“ hat jetzt eine Stoppuhr als Symbol

## 1.5

### iPhone 1.5.2

- Hauptkarte in der Farbe des Zustands: blau aus, grau warten, grün bereit, orange während der Messung
- Während der Messung steht das Tempo groß in der Hauptkarte, darunter die G-Kräfte
- Ruhiger Kopf mit großem Seitennamen ohne farbige Leiste

### iPhone 1.5.1

- Farbiger Kopf mit großem Seitennamen, blau in Hell und grau in Dunkel
- Dunkel wieder mit schwarzem Hintergrund und grauen Karten

### Android 1.5.0

- Sprache wählbar: Automatisch, Deutsch oder Englisch, auch für Ansage und Android Auto
- Oberfläche mit Material 3 Expressive, auf Wunsch in den Farben des Hintergrundbilds
- Gebaut für Android 17

### iPhone 1.5.0

- Sprache wählbar: Automatisch, Deutsch oder Englisch, auch für Ansage und CarPlay
- Enthält die Designkorrekturen aus 1.4.1

## 1.4

### iPhone 1.4.1

- Kompakter Titel oben, von Anfang an sichtbar, ohne leeren Platz
- Obere Leiste in der Farbe des Hintergrunds
- Dunkel: grauer Hintergrund mit schwarzen Karten

### iPhone 1.4.0 und Android 1.4.0

- Neues Design in Hell und Dunkel, folgt der Einstellung am Handy
- Drei Seiten statt einer langen: Messen, Läufe, Einstellungen
- Läufe nach Tagen sortiert, mit Bestwerten je Abschnitt
- Eigene Ansicht für jeden Lauf mit Kurve, Zeiten, CSV und Löschen
- Neues App-Icon: Tacho mit Beschleunigungskurve

Nur iPhone: Reiterleiste, Titelleisten, Menü und Blätter kommen direkt von iOS und haben dessen Glas-Design. Läufe und Abschnitte löscht man durch Wischen. Die CarPlay-Karte zeigt eine kleine Kurve, vor dem Lauf den Bestlauf, danach den eigenen.
Nur Android: Die Bilder in Android Auto haben die neuen Farben.

## 1.3

### iPhone 1.3.0

Zieht mit Android 1.3 gleich.

- Eigene Abschnitte und wählbarer Hauptwert
- Messung aus der Fahrt, zum Beispiel 80–120
- Bremsweg, zum Beispiel 100–0
- Vergleich mit dem Bestwert, auch als Kurve
- Live-Anzeige mit Tempo und G-Kräften, auf Wunsch als Zahlen in CarPlay
- Rohdaten als CSV teilen
- Automatisches Ende nach Stillstand einstellbar

Noch anders als auf Android: Bedienung im Auto, Ende beim Trennen vom Auto und der G-Kreis im Auto-Display.

### Android 1.3.1

Aktueller Stand, siehe `android/README.md`.

## iPhone 1.1.0

- Messung und Ansage laufen im Hintergrund weiter

## iPhone 1.0.0

- Erste Version mit CarPlay-Anzeige
