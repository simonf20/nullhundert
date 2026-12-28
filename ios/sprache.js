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
