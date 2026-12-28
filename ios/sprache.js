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
  'Nach dem ersten Lauf steht hier deine Zeit mit der Kurve.': 'Your time and curve appear here after the first run.',
  'Geschwindigkeitsverlauf, Spitze {x} {u}': 'Speed curve, peak {x} {u}',
  'Noch kein Verlauf': 'No curve yet',
  'Tempo {x} {u}': 'Speed {x} {u}',
  'Max. Gas': 'Max. accel.',
  'Max. Bremse': 'Max. brake',
  'Max. Kurve': 'Max. corner',
  'Spitzenwerte zurücksetzen': 'Reset peak values',
  'Einmal geradeaus beschleunigen, dann erscheinen die G-Kräfte': 'Accelerate once in a straight line to show g-forces',
  'Neuer Bestwert, {x} besser': 'New best, {x} better',
  '{x} hinter deinem Bestwert': '{x} behind your best',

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
  'Tippe auf einen Abschnitt, um ihn zum Hauptwert zu machen. Er steht groß im Display und wird angesagt. Zum Löschen nach links wischen.':
    'Tap a range to make it the main one. It is shown large and read aloud. Swipe left to delete.',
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
  'Die Messung läuft auch bei gesperrtem iPhone weiter. Das automatische Ende schont den Akku.':
    'Measuring continues while your iPhone is locked. Stopping automatically saves battery.',
  Einheit: 'Unit',
  'Gilt für alle Anzeigen, CarPlay und die Ansage. Deine Läufe bleiben gleich.':
    'Applies to every display, CarPlay and spoken times. Your runs stay the same.',
  '1-ft-Rollout': '1 ft rollout',
  'Zeiten ab 0 beginnen erst nach dem ersten Fuß Weg (30 cm), wie auf dem Dragstrip üblich. Gilt auch für gespeicherte Läufe.':
    'Times from 0 start after the first foot of travel (30 cm), as on a drag strip. Also applies to saved runs.',
  'Zeiten ab 0 mit 1-ft-Rollout': 'Times from 0 with 1 ft rollout',
  Garage: 'Garage',
  'Auto hinzufügen': 'Add a car',
  'Noch keine Werte': 'No values yet',
  Ausgewählt: 'Selected',
  Umgebaut: 'Modified',
  '{x} bearbeiten': 'Edit {x}',
  'Neue Läufe gehören zum ausgewählten Auto. Bestwerte zählen für jedes Auto getrennt.': 'New runs belong to the selected car. Best values are kept separately for each car.',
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
  'Für Tuning, leichtere Felgen oder andere Umbauten. Die Serienwerte bleiben erhalten.': 'For tuning, lighter wheels or other changes. The stock values are kept.',
  'Gib mindestens Marke oder Modell ein.': 'Enter at least a make or a model.',
  Benzin: 'Petrol',
  Diesel: 'Diesel',
  Elektro: 'Electric',
  Gas: 'Gas',
  Hybrid: 'Hybrid',
  Wasserstoff: 'Hydrogen',
  'Auto {x}, Garage öffnen': 'Car {x}, open garage',
  'Bestwerte, {x}': 'Best values, {x}',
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
  'Leere Felder bleiben wie in der Serie. Änderungen hier gelten nur für neue Läufe, alte behalten den Stand von damals.': 'Empty fields stay as stock. Changes here only apply to new runs, older ones keep the state from back then.',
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
  'Gewicht fahrbereit, also mit Fahrer und vollem Tank. Berichtigst du hier etwas, gilt es auch für gespeicherte Läufe.': 'Weight ready to drive, so with driver and a full tank. Corrections here also apply to saved runs.',
  'Alles freiwillig. Mit jedem Wert wird die Schätzung nach einem Lauf genauer. Breite ohne Spiegel.': 'All optional. Every value makes the estimate after a run more precise. Width without mirrors.',
  Gepäck: 'Luggage',
  Außentemperatur: 'Outside temperature',
  Leer: 'Empty',
  Voll: 'Full',
  'Personen im Auto': 'People in the car',
  '{x} Personen': '{x} people',
  Tankfüllung: 'Fuel level',
  Beladung: 'Load',
  'Die App rechnet mit 75 kg je Person. Neue Läufe in den nächsten drei Stunden übernehmen diese Angaben.': 'The app assumes 75 kg per person. New runs within the next three hours reuse these values.',
  'Geschätzte Motorleistung': 'Estimated engine power',
  'Wahrscheinlich {x} bis {y} PS': 'Probably {x} to {y} PS',
  'Aus Hin- und Rückfahrt.': 'From runs in both directions.',
  'Gilt nur, wenn du Vollgas gegeben hast.': 'Only valid at full throttle.',
  'Beladung und Temperatur ändern': 'Change load and temperature',
  'Beladung und Temperatur angeben': 'Enter load and temperature',
  'Leistung, geschätzt': 'Power, estimated',
  'Mit der Antriebsart wird es genauer.': 'Adding the drive type makes it more precise.',
  'Mit Nenndrehzahl und Reifengröße wird es genauer.': 'Adding peak power rpm and tire size makes it more precise.',
  'Mit der Beladung wird es genauer.': 'Adding the load makes it more precise.',
  'Mit cw-Wert und Stirnfläche wird es genauer.': 'Adding drag coefficient and frontal area makes it more precise.',
  'Mit einer Fahrt in Gegenrichtung wird es genauer.': 'A run in the opposite direction makes it more precise.',
  'Ordne dem Lauf ein Auto zu, dann schätzt die App die Motorleistung.': 'Assign a car to this run and the app estimates the engine power.',
  'Trage beim Auto das Gewicht ein, dann schätzt die App die Motorleistung.': 'Enter the weight of the car and the app estimates the engine power.',
  'Für eine Schätzung muss der Lauf mindestens eine Sekunde lang schneller als 60 km/h sein.': 'For an estimate, the run must be faster than 60 km/h for at least one second.',
  'Ohne eigene Angabe gilt die Temperatur der Wetterstation.': 'Without your own value, the weather station temperature is used.',
  'Wind {x} {u}': 'wind {x} {u}',
  '{x} (Station {y}, DWD)': '{x} ({y} station, DWD)',
  'Wetter zum Lauf laden': 'Load weather for each run',
  'Temperatur und Wind vom Deutschen Wetterdienst machen die Leistungsschätzung genauer. Dafür geht der auf etwa 10 km gerundete Ort an den Dienst Bright Sky.': 'Temperature and wind from the German weather service (DWD) make the power estimate more precise. For this, your location rounded to about 10 km is sent to the Bright Sky service.',
  Sprache: 'Language',
  Automatisch: 'Automatic',
  'Automatisch richtet sich nach der Sprache deines iPhones.': 'Automatic follows the language of your iPhone.',
  'Demo im Stand abspielen': 'Play demo while parked',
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
