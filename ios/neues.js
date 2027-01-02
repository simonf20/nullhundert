// Neuerungen je Version, zu sehen in den Einstellungen. Ausführlich stehen sie in CHANGELOG.md.
import { Text, View } from 'react-native';
import { useTheme } from './anzeige';
import { t } from './sprache';
import app from './app.json';

export const VERSION = app.expo.version;

const NEWS = [
  ['1.28', [
    'Messung: mit dem GPS des iPhone deutlich genauer',
    'Live-Werte: Strecke im Messbereich, Steigung und geschätzte Leistung',
    'Smart-Auswahl: „Messen“ zeigt die Werte, die zum Ziel passen',
    'Fahrten: eigene Bezeichnung für jede Fahrt, auch in Vergleich und Berichten',
    'CarPlay: Werte unter der Geschwindigkeit selbst wählbar, auch während die Zeit läuft',
    'CarPlay: dunkles App-Symbol in der Live-Aktivität, auf Wunsch hell',
    'Apple Watch: eigene Seite mit G-Kreis und Höchstwerten',
    'Teilen: Streckenverlauf nur auf Wunsch im Bericht',
    'Teilen: Vergleichsbericht auf Wunsch mit den Einzelberichten beider Fahrten',
    'Tutorial zum ersten Start und zu PRO, jederzeit in den Einstellungen',
    'Teilen: Vergleichsbericht zu zwei Fahrten, Leistungskurve auch im Bericht einer Fahrt',
    'Garage: alle Fahrten und Statistiken eines Fahrzeugs auf einmal löschen',
    'Umschalter und Regler im Liquid-Glass-Design von iOS',
    'App-Symbol: dunkle Variante mit schwarzem Hintergrund',
    'Gaspedal anlernen: Die App erkennt den tatsächlichen Pedalweg und Volllast zuverlässig, zu finden unter Geräte, OBD-Adapter',
    'Abtastrate von GPS und OBD: gemessen, in der Statusbar und in den Fahrtdetails',
    'Messwerte: Reihenfolge frei wählbar, geschätzte OBD-Abtastrate je nach Auswahl',
    'Geräte: eigene Seite für externes GPS und OBD-Adapter',
    'Kalibrierung: beginnt bei jedem Messstart im Stand neu',
    'Alle Texte der App sachlicher und fachlicher formuliert',
    'Interaktiver Link: deutlich kürzer, damit Messenger ihn nicht mehr abschneiden',
    'Teilen: neu gegliedert in Bericht, Austausch mit Nullhundert und Rohdaten',
    'Kurzanleitung überarbeitet, mit korrektem Abstand zum Kopf',
    'Leistung in PS oder kW: in den Einstellungen wählbar, Antippen eines Werts wechselt die Einheit',
    'Kacheln für Leistung und Drehmoment: Antippen wechselt zwischen Werten mit und ohne Reibung',
    'Vergleich: Antippen der Legende hebt eine Fahrt hervor und zeigt ihre Werte mit Differenz',
    'Leistungskurve im Vergleich: Reibung wahlweise abziehen',
    'Kalibrierung: bleibt auch auf kurvigen Strecken genau',
    'Vergleich: Leistungskurve oben, Fahrt 1 oder 2 hervorheben, neue Tabelle „Teildistanzen“',
    'Analyse: mehr Bereiche zum Wischen, mit Bewertung auf jeder Seite',
    'Demo: Fahrszenario, GPS-Gerät und OBD-Adapter frei kombinierbar',
    'Leuchtrand und Wachsender Rand folgen den runden Ecken des Displays',
    'Optik: Statusbar einstellbar, Kopfleiste ab Werk transparent',
  ]],
  ['1.27', [
    'Tempo: bleibt beim GPS. Bewegst du nur das Handy, läuft es nicht mehr davon',
    'Kalibrierung: geschieht von selbst, sobald das Handy ruhig liegt',
    'Statuszeile: eine Zeile, in der sich GPS, Abweichung und Satelliten ablösen, ebenso OBD und der Name des Adapters',
    'Favoriten: Fahrten mit dem Stern markieren und benennen',
    'Leistung und Drehmoment ohne Reibung im Motor, klein darunter ohne Abzug',
    'G-Kräfte in den Fahrtdetails, geschätzte Motorleistung auch in kW',
    'Teilen als interaktiver Link, der sich auf jedem Handy und Computer öffnet',
    'Vergleich: Fahrt 1, Fahrt 2 oder beide im Diagramm',
    '„Live“ beginnt nach einer Pause von 10 Minuten von vorn',
    'Startklar bleibt die App nur noch, solange CarPlay verbunden ist',
  ]],
  ['1.26', [
    'Status: mittig ausgerichtet. In drei Kacheln steht unter GPS, Kalibrierung und OBD die Abweichung, der Sensor und der Adapter',
    'Automatischer Statuslauf: jede Angabe steht 3 Sekunden',
    'Kacheln zum Wischen sind immer nur so hoch wie die gezeigte Seite',
  ]],
  ['1.25', [
    'Fahrtdetails: Startpunkt direkt unter der Karte. In der großen Karte blätterst du zwischen Diagramm, Werten und Koordinaten und wischst sie nach unten weg',
    'Leistungskurve: entsteht jetzt bei jeder Fahrt mit Drehzahl und Drehmoment, auch ohne Vollgas. Darunter steht das maximale Gaspedal',
    'Der Gang über OBD kommt schneller und öfter',
    'Messwerte mit Minimum, wo es etwas aussagt, etwa Querbeschleunigung, Zündwinkel oder Bordspannung',
  ]],
  ['1.24', [
    'CarPlay: Widget und Live-Aktivität bleiben aktuell, auch wenn die App lange offen ist',
    'Status: GPS, Kalibrierung und OBD zeigen nacheinander Quelle, Abweichung, Satelliten und Adapter. Abschalten unter „Kacheln“',
    'Startpunkt merken stellt gleich das passende Ziel ein, und die Ansage nennt die letzte Messung dort',
    'Umschalter in Grau, Blau oder passend zum gewählten Hintergrund',
    '„Optik“ aufgeräumt, der Strich in 0-100 steht jetzt immer ohne Abstand',
  ]],
  ['1.23', [
    'G-Kräfte als Karte: Die Fläche zeigt den stärksten Wert in jeder Richtung, davor bewegt sich nur noch der Punkt',
    'Status antippen: GPS wechselt zwischen Genauigkeit und Satelliten, OBD zeigt den verbundenen Adapter oder öffnet die Geräte',
    'In der Analyse macht der Umschalter beim schnellen Rollen Platz',
    'Startpunkt merken steht in der Fahrt jetzt weiter oben: „Nächste Messung hier starten“',
  ]],
  ['1.22', [
    'Kacheln auf „Messen“ und „Live“ lassen sich verschieben, auch die Hauptkachel lässt sich ausblenden',
    'Status aus GPS, Kalibrierung und OBD: ruhigere Anzeige an festen Plätzen, auf Wunsch in einer oder drei Kacheln',
    'Vergleich: mit einer KI besprechen und Fahrten in einer übersichtlichen Liste wählen',
    'Variante 1 und 2 des Designs gelten jetzt auch in Einstellungen und Fahrtdetails',
  ]],
  ['1.21', [
    'Bestwerte: Der gewählte Wert bleibt sichtbar, die Fahrt dazu öffnest du darunter. Noch ein Tipp wählt ihn ab',
    'Kalibrieren geht jetzt im Stand und bleibt gespeichert',
    'GPS, Kalibrierung und OBD stehen klein unter der Hauptkachel',
  ]],
  ['1.20', [
    'Zeile mit GPS, Kalibrierung und OBD ist einzeilig, aktualisiert sich auch ohne Messung und lässt sich ausblenden',
    'Die gelernte Fahrtrichtung bleibt beim Starten der Messung erhalten',
    'Schaltpunkte übersichtlicher',
    '1-ft-Rollout steht in den Tabellen nur noch einmal, für den gewählten Abschnitt',
  ]],
  ['1.19', [
    'Teilen: Fahrt als PDF, als interaktive Seite für den Browser oder mit Link und Anleitung für Nullhundert',
    'Nullhundert PRO: CarPlay, Apple Watch, externe Geräte, Analyse und Teilen. Messen bleibt kostenlos',
  ]],
  ['1.18', [
    'Vergleich: neuer Reiter in der Analyse. Zwei beliebige Fahrten nebeneinander, mit allen Zeiten, Höchstwerten und Kurven',
    'Startpunkt merken: Die App führt dich zur selben Stelle wie bei einer früheren Fahrt, mit Anzeige und Ansage',
    'Schmale Zeile ganz oben: GPS mit Rate und Genauigkeit, Gyro und OBD. Antippen von „Gyro“ kalibriert neu',
    'Schaltempfehlung mit Ton',
    'Diagramme mit fünfmal so vielen Werten, die Auswahl darunter lässt sich einklappen',
    'Analyse: Einzelheiten zu Klopfen, Gemisch, Luft und Temperaturen. Elektroautos bekommen Leistung und Drehmoment über der Geschwindigkeit',
    'Messwerte getrennt wählbar: was gemessen wird unter „Messung“, was du nach der Fahrt siehst unter „Anzeige“',
    'Umschalter lassen sich ziehen',
    'Beim Rollen darf der Inhalt oben durchscheinen, wählbar unter „Optik“',
  ]],
  ['1.17', [
    'Fahrten abspielen: Ein Auto fährt auf der Karte, Diagramm und Messwerte laufen mit',
    'Schaltempfehlung beim Fahren, einzuschalten in der Analyse unter „Schaltpunkte“',
    'Leistungskurve mit Griff: Drehmoment und Leistung an jeder Drehzahl ablesen, auch im Vergleich',
    'Analyse: Zustand prüft jetzt auch Ladedruck und Drehmoment gegen die Vorgabe, Drosselklappe, Gemisch bei Vollgas und die Leistung gegenüber früheren Fahrten',
    'Beliebig viele Messwerte und neue wie Füllung, Abgastemperatur oder Akkustand. Für Elektroautos blendet die App Motorwerte aus',
    'Leistung vom Auto auf Wunsch ohne die Reibung im Motor, der Schalter steht unter der Leistungskurve',
  ]],
  ['1.16', [
    'Startklar nach dem Sperren: Geräte bleiben verbunden und das Widget reagiert weiter, die Dauer wählst du unter „CarPlay“',
    'RaceBox misst jetzt auch die Beschleunigung. Dann muss sie fest liegen, das Handy nicht mehr',
    'Eigene Strecken auch in Meilen oder Fuß',
    'Auswahl oben rechts mit Text oder nur als Symbol, dazu ein grauer Hintergrund und der Strich in 0 - 100 mit oder ohne Abstand. Alles zum Aussehen steht in den Einstellungen unter „Optik“',
    'Strecken als Ziel: ⅛ und ¼ Meile sind dabei, eigene legst du unter „Ziel und Abschnitte“ an',
    'Beim Messen stehen immer beide Werte da: zur Zeit die Strecke, zur Strecke die Zeit und die erreichte Geschwindigkeit',
    'Diagramme über Zeit oder Strecke',
    'Fahrtdetails: dritte Tabelle „Nach Strecke“ mit 60 ft, 330 ft, ⅛ Meile, 1000 ft, ¼ Meile und eigenen Strecken',
  ]],
  ['1.15', [
    'Bestwert zweimal antippen öffnet die Fahrt dazu, das erste Tippen zeigt ihr Datum',
    'Live: Strecke mit Höhenprofil als dritte Seite, Tacho und G-Kreis mit mehr Farbe',
    'Diagramme mit deutlich unterscheidbaren Farben',
    'Zeit oder Weg antippen zeigt nur diesen Abschnitt im Diagramm',
    'Hintergrundfarbe wählbar, unter „Optik“',
    '⅛ und ¼ Meile stehen immer in der Tabelle in 10er-Schritten, dazu eine Demo „Viertelmeile“',
    'Einstellungen neu geordnet: Messung, Anzeige, CarPlay und Hilfe, dazu passende Geräte beim Verbinden',
    'Neues Logo',
    'Zweites Widget „Letzte Fahrt“: alle Zeiten mit Datum und Uhrzeit',
    'Im Auto bleibt das Ergebnis länger stehen, danach steht die letzte Zeit klein dabei. Bei Zielen wie 80 - 120 steht da, worauf die App wartet',
    'Variante 2 des Designs zum Ausprobieren: Hintergrund und Kacheln tauschen die Farbe',
    'Klarere Namen: Fahrt, Geschwindigkeit und Querbeschleunigung. Eine ganze mitgeschriebene Strecke heißt Aufzeichnung',
  ]],
  ['1.14', [
    'Moderneres Design: durchscheinende Titelleiste, sanfte Verläufe, im dunklen Design schwarzer Hintergrund mit grauen Kacheln',
    'Fahrtdetails neu geordnet: Werte zuerst, Tabelle in 10er-Schritten mit Zeiten, Wegen, ⅛ und ¼ Meile',
    'Umschalter von iOS für Ansichten, Filter und Einstellungen',
  ]],
  ['1.13', [
    'Werkzeuge unter „Analyse“: korrigierte Zeit, Motorleistung und Fehlerspeicher auslesen und löschen',
    'Fahrtdetails zeigen die korrigierte Zeit, umgerechnet auf 0 % Steigung',
    'Widget: zuverlässiges Starten und Beenden, ein zweiter Knopf wechselt das Ziel',
    'Kurzanleitung und Neuerungen in den Einstellungen',
  ]],
  ['1.12', [
    'Seite „Analyse“: Leistungskurve, Schaltpunkte, Ladedruck, Zustand und Vergleich mit OBD-Adapter',
    'CarPlay zeigt nach dem Start sofort die Geschwindigkeit',
    'Differenzmarke und freie Auswahl im Diagramm, Koordinaten von Start und Ende',
    'Empfindlichkeit beim Anfahren einstellbar',
  ]],
  ['1.11', [
    'Widget für CarPlay und Home-Bildschirm zum Starten und Beenden',
    'Messwerte, Kacheln und Anzeige beim Messen frei wählbar',
    'Design: Automatisch, Hell oder Dunkel',
  ]],
];

export function News() {
  const { s } = useTheme();
  return NEWS.map(([version, points], i) => (
    <View key={version} style={[s.card, { gap: 10 }]}>
      <Text accessibilityRole="header" style={s.strong}>{t('Version {x}', { x: i ? version : VERSION })}</Text>
      {points.map((point) => (
        <View key={point} style={{ flexDirection: 'row', gap: 8 }}>
          <Text style={s.soft}>•</Text>
          <Text style={[s.text, { flex: 1 }]}>{t(point)}</Text>
        </View>
      ))}
    </View>
  ));
}
