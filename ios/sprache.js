// Texte auf Deutsch und Englisch. Im Code steht der deutsche Text, t() liefert ihn in der gewählten Sprache.
// {u} wird immer durch die Einheit ersetzt.
import { unitName } from './einheit';

export const LANGUAGES = [['auto', 'Automatisch'], ['de', 'Deutsch'], ['en', 'English']];

const EN = {
  // Seiten und Knöpfe
  Messen: 'Measure',
  Tempo: 'Speed',
  'Läufe': 'Runs',
  Einstellungen: 'Settings',
  'Messung starten': 'Start measuring',
  'Messung beenden': 'Stop measuring',
  Abbrechen: 'Cancel',
  'Löschen': 'Delete',
  '{x} löschen': 'Delete {x}',
  'Schließen': 'Close',
  Anlegen: 'Add',
  'Als CSV teilen': 'Share as CSV',

  // Zustände
  'Messung ist aus': 'Measuring is off',
  'Handy fest einlegen, dann starten': 'Secure your phone, then start',
  'Warte auf GPS': 'Waiting for GPS',
  'Freie Sicht zum Himmel hilft': 'A clear view of the sky helps',
  Anhalten: 'Stop the car',
  'Zeiten ab 0 beginnen im Stillstand': 'Times from 0 begin at a standstill',
  'Kurz stehen bleiben': 'Stay still briefly',
  'Der Sensor stellt sich ein': 'The sensor is calibrating',
  Bereit: 'Ready',
  'Losfahren startet die Messung': 'Drive off to start the run',
  'Messung läuft': 'Measuring',
  'Endet, sobald du vom Gas gehst': 'Ends when you lift off the throttle',
  'Schneller als {x} {u} fahren, dann bremsen': 'Go faster than {x} {u}, then brake',
  'Etwas unter {x} {u} beginnen, dann Gas geben': 'Start just below {x} {u}, then accelerate',

  // Messen
  Hauptwert: 'Main range',
  'Hauptwert {x}, ändern': 'Main range {x}, change',
  Demo: 'Demo',
  'Letzter Lauf': 'Last run',
  'Letzter Lauf, Einzelheiten öffnen': 'Last run, open details',
  'Nach dem ersten Lauf stehen hier Kurve und Bestwerte.': 'Your curve and best values appear here after the first run.',
  'Lauf fertig': 'Run finished',
  'Neuer Bestwert': 'New best',
  '{x} besser als bisher': '{x} better than before',
  'Zu schlagen: {x}': 'To beat: {x}',
  'Zu schlagen, {x}': 'To beat, {x}',
  'Geschwindigkeitsverlauf, Spitze {x} {u}': 'Speed curve, peak {x} {u}',
  'Noch kein Verlauf': 'No curve yet',
  'Tempo {x} {u}': 'Speed {x} {u}',
  Live: 'Live',
  'max. {x}': 'max. {x}',
  'Messung ist an': 'Measuring is on',
  'Max. Tempo': 'Max. speed',
  'Max. Gas': 'Max. accel.',
  'Max. Bremse': 'Max. brake',
  'Max. Kurve': 'Max. corner',
  'Einmal geradeaus beschleunigen, dann erscheinen die G-Kräfte': 'Accelerate once in a straight line to show g-forces',
  'Neuer Bestwert, {x} besser': 'New best, {x} better',
  '{x} hinter deinem Bestwert': '{x} behind your best',
  'GPS ±{x} m': 'GPS ±{x} m',
  'GPS zu ungenau, so zählt der Lauf nicht': 'GPS too inaccurate, this run will not count',
  'Schlechtes GPS': 'Poor GPS',
  'GPS-Aussetzer': 'GPS dropout',
  'GPS nur auf {x} m genau': 'GPS only accurate to {x} m',
  '{x} % Gefälle': '{x}% downhill',
  '{x} % Steigung': '{x}% uphill',
  'Zählt nicht: {x}': 'Does not count: {x}',
  'Zählt nicht als Bestwert.': 'Does not count as a best.',
  Wertung: 'Result',
  'Gültig': 'Valid',
  'Ungültig': 'Invalid',
  Strecke: 'Distance',
  Steigung: 'Slope',
  unbekannt: 'unknown',
  'Strecke für {x}': 'Distance for {x}',
  'Höhe über dem Meer': 'Altitude',
  Dichtehöhe: 'Density altitude',
  Zeit: 'Time',
  'g-Kraft': 'g-force',
  'Eigene Auswahl': 'Your selection',
  Zeitpunkt: 'Point in time',
  Karte: 'Map',
  'Karte groß öffnen': 'Open large map',
  'Zeiten in 10er-Schritten': 'Times in steps of 10',

  // Läufe
  Bestwerte: 'Best values',
  Bestwert: 'Best',
  'Noch keine Läufe. Starte auf der Seite „Messen“.': 'No runs yet. Start on the “Measure” tab.',
  Heute: 'Today',
  Gestern: 'Yesterday',
  '{x} Uhr': '{x}',
  'Lauf {x}': 'Run {x}',
  'Diesen Lauf löschen': 'Delete this run',
  'Diesen Lauf löschen?': 'Delete this run?',
  '{x} in {y}': '{x} in {y}',

  // Einstellungen
  Abschnitte: 'Ranges',
  'Eigenen Abschnitt anlegen': 'Add your own range',
  'Eigener Abschnitt': 'Custom range',
  Start: 'Start',
  Ziel: 'Target',
  '{x} in {u}': '{x} in {u}',
  'Start und Ziel müssen mindestens {x} {u} auseinanderliegen und dürfen höchstens {y} {u} betragen.':
    'Start and target must be at least {x} {u} apart and no higher than {y} {u}.',
  'Ist das Ziel kleiner als der Start, misst die App den Bremsweg.':
    'If the target is lower than the start, the app measures the braking distance.',
  'Im Auto': 'In the car',
  'Zeiten ansagen': 'Read times aloud',
  'Tempo und G-Kräfte in CarPlay': 'Speed and g-forces in CarPlay',
  'Im Stand beenden nach Minuten': 'Stop when parked, after minutes',
  '{x} Minuten': '{x} minutes',
  Nie: 'Never',
  Einheit: 'Unit',
  '1-ft-Rollout': '1 ft rollout',
  'Zeiten ab 0 mit 1-ft-Rollout': 'Times from 0 with 1 ft rollout',
  Garage: 'Garage',
  'Auto hinzufügen': 'Add a car',
  'Noch keine Werte': 'No values yet',
  Umgebaut: 'Modified',
  Marke: 'Make',
  Modell: 'Model',
  Baujahr: 'Year',
  Motor: 'Engine',
  'Zurück, gewählt ist {x}': 'Back, {x} is selected',
  'Ohne Liste selbst eintragen': 'Enter it yourself without the list',
  Suchen: 'Search',
  'Die Autoliste ließ sich nicht laden. Prüfe die Verbindung oder trage das Auto selbst ein.': 'The car list could not be loaded. Check your connection or enter the car yourself.',
  'Erneut versuchen': 'Try again',
  'Nichts gefunden. Du kannst das Auto selbst eintragen.': 'Nothing found. You can enter the car yourself.',
  'Daten: niederländisches Zulassungsregister (RDW)': 'Data: Dutch vehicle register (RDW)',
  Leistung: 'Power',
  Serie: 'Stock',
  Drehmoment: 'Torque',
  Gewicht: 'Weight',
  '0–100 laut Hersteller': '0–100 per maker',
  'Hybrid: Im Register stehen {x} kW Verbrenner und {y} kW E-Motor. Trage als Leistung die Systemleistung ein.': 'Hybrid: the register lists {x} kW engine and {y} kW motor. Enter the combined system power.',
  'Weicht von der Serie ab': 'Differs from stock',
  'Gib mindestens Marke oder Modell ein.': 'Enter at least a make or a model.',
  Benzin: 'Petrol',
  Diesel: 'Diesel',
  Elektro: 'Electric',
  Gas: 'Gas',
  Hybrid: 'Hybrid',
  Wasserstoff: 'Hydrogen',
  '0–100 laut Hersteller: {x} s': '0–100 per maker: {x} s',
  'Auto zuordnen': 'Assign a car',
  'Bisherige Läufe übernehmen?': 'Keep earlier runs with this car?',
  'Sollen deine gespeicherten Läufe zu {x} gehören?': 'Should your saved runs belong to {x}?',
  Nein: 'No',
  'Ja, übernehmen': 'Yes, assign them',
  '{x} aus der Garage löschen?': 'Remove {x} from the garage?',
  'Die Läufe mit diesem Auto bleiben erhalten.': 'The runs with this car are kept.',
  'Mit welchem Auto war der Lauf?': 'Which car was this run with?',
  'Auto bearbeiten': 'Edit car',
  'Neues Auto': 'New car',
  Sichern: 'Save',
  'Der Wert bei „{x}“ passt nicht.': 'The value for “{x}” is not valid.',
  'Der abweichende Wert bei „{x}“ passt nicht.': 'The modified value for “{x}” is not valid.',
  'z. B. {x}': 'e.g. {x}',
  'Auto neu zuordnen': 'Reassign car',
  'Nenndrehzahl': 'Peak power at',
  Breite: 'Width',
  Höhe: 'Height',
  Stirnfläche: 'Frontal area',
  'cw-Wert': 'Drag coefficient',
  Reifen: 'Tires',
  Antrieb: 'Drive',
  Front: 'Front',
  Heck: 'Rear',
  Allrad: 'All',
  Notiz: 'Note',
  'Für die Leistungsschätzung': 'For the power estimate',
  'Ja, im Serienzustand': 'Yes, as stock',
  'Ja, mit dem Umbau': 'Yes, with the modification',
  'Der Lauf bekommt die aktuellen Werte des Autos.': 'The run gets the current values of the car.',
  Gepäck: 'Luggage',
  Außentemperatur: 'Outside temperature',
  Leer: 'Empty',
  Voll: 'Full',
  'Personen im Auto': 'People in the car',
  '{x} Personen': '{x} people',
  Tankfüllung: 'Fuel level',
  Beladung: 'Load',
  'Geschätzte Motorleistung': 'Estimated engine power',
  'Ordne dem Lauf ein Auto zu, dann schätzt die App die Motorleistung.': 'Assign a car to this run and the app estimates the engine power.',
  'Trage beim Auto das Gewicht ein, dann schätzt die App die Motorleistung.': 'Enter the weight of the car and the app estimates the engine power.',
  'Für eine Schätzung muss der Lauf mindestens eine Sekunde lang schneller als 60 km/h sein.': 'For an estimate, the run must be faster than 60 km/h for at least one second.',
  'Wind {x} {u}': 'wind {x} {u}',
  '{x} (Station {y}, DWD)': '{x} ({y} station, DWD)',
  'Öffnet die Angaben': 'Opens the details',
  'Alle Läufe': 'All runs',
  'Höchsttempo': 'Top speed',
  'Höchstwerte zurücksetzen?': 'Reset maximum values?',
  'Deine Läufe bleiben erhalten.': 'Your runs are kept.',
  Zurücksetzen: 'Reset',
  'Gast': 'Guest',
  'Wer fährt?': 'Which car?',
  'Garage öffnen': 'Open garage',
  'Antippen macht zum Hauptwert, nach links wischen löscht.': 'Tap to make it the main range, swipe left to delete.',
  'Zeiten ab 0 zählen erst nach den ersten 30 cm.': 'Times from 0 start after the first 30 cm.',
  'Wetter vom DWD. Dafür geht der auf 10 km gerundete Ort an Bright Sky.': 'Weather from the German weather service. Your location, rounded to 10 km, is sent to Bright Sky.',
  'Gewicht mit Fahrer und vollem Tank.': 'Weight with driver and a full tank.',
  'Alles freiwillig. Breite ohne Spiegel.': 'All optional. Width without mirrors.',
  'Angaben für genauere Leistung': 'Details for a better power estimate',
  'Gilt nur für neue Läufe. Leere Felder bleiben wie in der Serie.': 'Only applies to new runs. Empty fields stay as stock.',
  '75 kg je Person. Gilt auch für neue Läufe in den nächsten drei Stunden.': '75 kg per person. Also used for new runs within the next three hours.',
  'Bei Vollgas.': 'At full throttle.',
  'Bei Vollgas, aus Hin- und Rückfahrt.': 'At full throttle, from both directions.',
  'Beladung und Temperatur': 'Load and temperature',
  'Dieses Auto': 'This car',
  'Genauer mit Antriebsart.': 'Better with the drive type.',
  'Genauer mit Nenndrehzahl und Reifen.': 'Better with peak power rpm and tires.',
  'Genauer mit Beladung.': 'Better with the load.',
  'Genauer mit cw-Wert und Stirnfläche.': 'Better with drag coefficient and frontal area.',
  'Genauer mit einer Fahrt in Gegenrichtung.': 'Better with a run in the opposite direction.',
  'Foto wählen': 'Choose photo',
  'Foto nicht verfügbar': 'Photo not available',
  'Farbe {x}': 'Color {x}',
  'Das Foto ließ sich nicht sichern.': 'The photo could not be saved.',
  Sprache: 'Language',
  Automatisch: 'Automatic',
  'Demo im Stand abspielen': 'Play demo while parked',
  'Welche Demo?': 'Which demo?',
  'Aus dem Stand': 'From a standstill',
  'Aus dem Stand, Gegenrichtung': 'From a standstill, opposite direction',
  'Aus der Fahrt': 'Rolling start',
  Vollbremsung: 'Full braking',
  'Kurvige Strecke': 'Winding road',
  'Nur dort testen, wo es erlaubt und die Strecke frei ist.': 'Only test where it is allowed and the road is clear.',

  // Meldungen
  'Speichern fehlgeschlagen': 'Could not save',
  'Der letzte Lauf ist nach dem Schließen vielleicht weg.': 'The last run may be gone after you close the app.',
  'GPS nicht verfügbar': 'GPS not available',
  'Prüfe, ob die Ortungsdienste eingeschaltet sind, und starte neu.': 'Check that Location Services are on, then start again.',
  'Genauer Standort fehlt': 'Precise location is off',
  'Ohne genauen Standort kann die App nicht messen. Erlaube ihn in den iPhone-Einstellungen unter Nullhundert.':
    'The app needs your precise location to measure. Allow it for Nullhundert in the iPhone settings.',
  'Start nicht möglich': 'Could not start',
  'Teilen nicht möglich': 'Could not share',

  // CarPlay und Ansage
  'Bereit für den nächsten Lauf': 'Ready for the next run',
  'Längs {x} g, quer {y} g': 'Long. {x} g, lat. {y} g',
  '{x} auf {y} in {z} Sekunden': '{x} to {y} in {z} seconds',
  '{x} auf {y} in {z} Metern': '{x} to {y} in {z} meters',
  'Neuer Bestwert.': 'New best.',
};

const DAYS = { de: ['So', 'Mo', 'Di', 'Mi', 'Do', 'Fr', 'Sa'], en: ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'] };
const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
const pad = (n) => String(n).padStart(2, '0');

let language = 'de';

/** choice = 'auto', 'de' oder 'en'. Andere Gerätesprachen als Deutsch bekommen Englisch. */
export function setLanguage(choice, device) {
  language = choice === 'de' || choice === 'en' ? choice : device === 'de' ? 'de' : 'en';
}

export function t(text, values = {}) {
  const found = language === 'de' ? text : EN[text];
  if (found === undefined) console.warn('Übersetzung fehlt:', text);
  return (found ?? text).replace(/\{(\w)\}/g, (_, key) => (key === 'u' ? unitName() : values[key]));
}

/** Zahl mit Komma oder Punkt. */
export const decimal = (value, digits) => (language === 'de' ? value.toFixed(digits).replace('.', ',') : value.toFixed(digits));

export const voiceLanguage = () => (language === 'de' ? 'de-DE' : 'en-US');

export function shortDate(d) {
  return language === 'de'
    ? `${pad(d.getDate())}.${pad(d.getMonth() + 1)}.${pad(d.getFullYear() % 100)}`
    : `${d.getDate()} ${MONTHS[d.getMonth()]} ${d.getFullYear()}`;
}

export function longDate(d) {
  const day = DAYS[language][d.getDay()];
  return language === 'de'
    ? `${day}, ${pad(d.getDate())}.${pad(d.getMonth() + 1)}.${d.getFullYear()}`
    : `${day}, ${d.getDate()} ${MONTHS[d.getMonth()]} ${d.getFullYear()}`;
}
