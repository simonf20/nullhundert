// Texte zur Motoranalyse und der Text, den man an Claude oder eine andere KI weitergeben kann.
import { shown, unitName } from './einheit';
import { carName, carOf, current } from './garage';
import { date, headline, headlineUnit, headlineValue, nameOf, sec, steps } from './laeufe';
import { CURVE_STEP } from './messung';
import { VALUES } from './obd';
import { decimal, t, unitText } from './sprache';
import { channels } from './verlauf';

/** Häufige Fehlercodes in Worten. */
const CODES = {
  P0299: 'Ladedruck zu niedrig', P0234: 'Ladedruck zu hoch', P0171: 'Gemisch zu mager', P0172: 'Gemisch zu fett', P0420: 'Katalysatorwirkung zu gering',
  P0300: 'Zündaussetzer', P0301: 'Zündaussetzer Zylinder 1', P0302: 'Zündaussetzer Zylinder 2', P0303: 'Zündaussetzer Zylinder 3', P0304: 'Zündaussetzer Zylinder 4',
  P0305: 'Zündaussetzer Zylinder 5', P0306: 'Zündaussetzer Zylinder 6', P0087: 'Kraftstoffdruck zu niedrig', P0128: 'Kühlmittel erreicht Betriebstemperatur nicht', P0325: 'Klopfsensor',
  P0016: 'Steuerzeiten passen nicht', P0101: 'Luftmassenmesser', P0113: 'Ansaugluftfühler', P0118: 'Kühlwasserfühler', P0131: 'Lambdasonde vor Kat', P0135: 'Heizung der Lambdasonde vor Kat', P0141: 'Heizung der Lambdasonde nach Kat', P0236: 'Ladedrucksensor', P0335: 'Kurbelwellensensor', P0340: 'Nockenwellensensor', P0401: 'Abgasrückführung zu schwach', P0442: 'Kleines Leck in der Tankentlüftung', P0455: 'Großes Leck in der Tankentlüftung', P0500: 'Geschwindigkeitssensor', P0507: 'Leerlauf zu hoch', P0562: 'Bordspannung zu niedrig', P0700: 'Getriebesteuerung',
};
const AREAS = { P: 'Antrieb', C: 'Fahrwerk', B: 'Karosserie', U: 'Datenverbindung' };
/** [Code, was er bedeutet]. Ohne bekannten Text der Bereich, zu dem er gehört. */
export const codeParts = (code) => [code, t(CODES[code] ?? AREAS[code[0]] ?? 'Unbekannt')];
export const codeText = (code) => (CODES[code] ? `${code} (${t(CODES[code])})` : code);

const whole = (v) => decimal(v, 0).replace('-', '−');
const one = (v) => decimal(v, 1).replace('-', '−');
const two = (v) => decimal(v, 2);
const warmth = ({ state, value: x, extra: y }) => (
  state !== 'good' && y < 70 ? t('{x} °C, Betriebstemperatur nicht erreicht', { x: whole(y) }) : t(state === 'good' ? 'Bis {x} °C' : 'Bis {x} °C, überhöht', { x: whole(x) }));

/** Je Hinweis Überschrift und Satz. */
const CHECKS = {
  codes: ['Fehlerspeicher', ({ value, extra }) => (value ? extra.map(codeText).join(', ') : t('Keine Fehler gespeichert'))],
  mix: ['Gemisch bei Volllast', ({ state, value: x }) => t(state === 'good' ? 'Lambda bis {x}' : 'Lambda bis {x}, tendenziell mager', { x: two(x) })],
  mixGoal: ['Gemisch gegen Vorgabe', ({ value: x, extra: y }) => t('Ist {x}, Soll {y}', { x: two(x), y: two(y) })],
  trim: ['Gemischkorrektur', ({ state, value: x }) => t(state === 'good' ? '{x} %' : '{x} %, erhöht', { x: one(x) })],
  retard: ['Zündung', ({ state, value: x, extra: [y, n] }) => (state === 'good' ? t('Kein Abfall bei Volllast')
    : t(n > 1 ? '{n} Rücknahmen, max. {x}° bei {y} U/min. Klopfende Verbrennung möglich' : 'Rücknahme {x}° bei {y} U/min, klopfende Verbrennung möglich', { n, x: whole(x), y: whole(Math.round(y / 50) * 50) }))],
  trimFull: ['Gemischkorrektur bei Volllast', ({ state, value: x }) => t(state === 'good' ? '{x} %' : x > 0 ? '{x} %, Kraftstoffbedarf über Vorsteuerung' : '{x} %, Kraftstoffbedarf unter Vorsteuerung', { x: one(x) })],
  boostGoal: ['Ladedruck gegen Vorgabe', ({ state, value: x, extra: y }) => t(state === 'good' ? 'Ist {x} bar, Soll {y} bar' : 'Ist {x} bar, Soll {y} bar. Mögliche Ursachen: Undichtigkeit oder Ladedruckregelung', { x: two(x), y: two(y) })],
  throttle: ['Drosselklappe', ({ state, value: x, extra: y }) => (state === 'good' ? t('Bei Volllast vollständig geöffnet') : t('Schließt bei Volllast von {y} auf {x} %, Leistungsbegrenzung durch das Steuergerät', { x: whole(x), y: whole(y) }))],
  torqueGoal: ['Drehmoment gegen Vorgabe', ({ state, value: x, extra: y }) => t(state === 'good' ? 'Ist {x} Nm, Soll {y} Nm' : 'Ist {x} Nm, Soll {y} Nm. Drehmoment wird vom Steuergerät begrenzt', { x: whole(x), y: whole(y) })],
  exhaust: ['Abgas', ({ value: x }) => t('Bis {x} °C', { x: whole(x) })],
  trend: ['Leistung gegenüber früher', ({ state, value: x, extra: n }) => t(state === 'good' ? '{x} % zum Mittel aus {n} Fahrten' : '{x} % zum Mittel aus {n} Fahrten. Mögliche Ursache: hohe Ansauglufttemperatur', { x: `${x > 0 ? '+' : ''}${one(x)}`, n })],
  rail: ['Kraftstoffdruck', ({ state, value: x, extra: y }) => t(state === 'good' ? '{x}–{y} bar bei Volllast' : 'Abfall bei Volllast von {y} auf {x} bar', { x: whole(x), y: whole(y) })],
  coolant: ['Kühlwasser', warmth],
  oil: ['Öl', warmth],
  intake: ['Ansaugluft', ({ state, value: x, extra: y }) => t(state === 'good' ? 'Von {y} auf {x} °C' : 'Von {y} auf {x} °C, leistungsmindernd', { x: whole(x), y: whole(y) })],
  cat: ['Katalysator', ({ value: x }) => t('Bis {x} °C', { x: whole(x) })],
  volt: ['Bordspannung', ({ value: x, extra: y }) => t('{x}–{y} V', { x: one(x), y: one(y) })],
};
export const checkTitle = ({ key }) => t(CHECKS[key][0]);
export const checkText = (check) => CHECKS[check.key][1](check);

export const shiftName = ({ from, to }) => `${from ?? '?'} → ${to ?? '?'}`;

const PROMPT = `Du bist Kfz-Meister und Motorentechniker. Unten stehen OBD-Werte aus einem Beschleunigungslauf, aufgezeichnet mit der App Nullhundert.

Bitte beurteile:
1. Wie gesund wirkt der Motor? Nenne Auffälligkeiten bei Zündung, Gemisch, Ladedruck, Kraftstoffdruck und Temperaturen.
2. Sind Schaltpunkte und Leistungsentfaltung stimmig?
3. Was sollte ich prüfen lassen, was ist unbedenklich, und welche Messung würde mehr Klarheit bringen?

Trenne klar zwischen dem, was die Werte belegen, und Vermutungen. Ist eine Angabe für dieses Fahrzeug unbekannt, sag das.`;

const PROMPT_PAIR = `Du bist Kfz-Meister und Motorentechniker. Unten stehen zwei Beschleunigungsläufe zum Vergleich, aufgezeichnet mit der App Nullhundert.

Bitte beurteile:
1. Welche Fahrt war schneller, und in welchem Bereich entsteht der Unterschied?
2. Woran liegt es am ehesten: Start und Traktion, Schalten, Leistung, Ladedruck, Zündung, Temperaturen, Steigung oder Wetter?
3. Wirkt eine der Fahrten auffällig, und welche Messung würde mehr Klarheit bringen?

Trenne klar zwischen dem, was die Werte belegen, und Vermutungen. Ist eine Angabe für dieses Fahrzeug unbekannt, sag das.`;

/** Auto, Kennwerte und Messwerte einer Fahrt als Zeilen. info darf fehlen. most = höchstens so viele Zeilen in der Tabelle */
function linesFor(run, info, car, cfg, most) {
  const lines = [];
  const row = (name, value) => value && lines.push(`${t(name)}: ${value}`);
  if (car) {
    const { kw, nm, kg } = current(car);
    row('Auto', [carName(car), car.year, car.ccm && `${car.ccm} cm³`, kw && `${Math.round(kw)} kW`, nm && `${Math.round(nm)} Nm`, kg && `${kg} kg`, car.mod && (car.mod.note || t('Umgebaut'))].filter(Boolean).join(', '));
  }
  row('Fahrt', `${headline(run, cfg).title}, ${headlineValue(run, cfg)} ${headlineUnit(run, cfg)}`);
  if (run.weather) row('Außentemperatur', `${whole(run.weather.temperature)} °C`);
  if (info) {
    const axis = info.electric ? 'km/h' : unitText('U/min');
    if (info.peakPower) row(info.measured ? 'Leistung laut Steuergerät' : 'Leistung, geschätzt', `${whole(info.peakPower[1])} PS, ${info.peakPower[0]} ${axis}`);
    if (info.peakTorque) row(info.electric ? 'Drehmoment am Rad' : 'Drehmoment', `${whole(info.peakTorque[1])} Nm, ${info.plateau.join('–')} ${axis}`);
    for (const s of info.shifts) row('Schaltvorgang', `${shiftName(s)}, ${shown(s.kmh)} ${unitName()}, ${whole(s.rpm)} ${unitText('U/min')}`);
    for (const c of info.checks) lines.push(`${checkTitle(c)}: ${checkText(c)}`);
  }
  const keys = Object.keys(run.obd ?? {});
  const { obd } = channels(run);
  // Fünf Zeilen pro Sekunde, bei langen Läufen weniger, damit der Text handlich bleibt
  const every = Math.max(2, Math.ceil(run.curve.length / most));
  lines.push('', ['s', 'km/h', ...keys.map((key) => `${t(VALUES[key].name)}${VALUES[key].unit ? ` [${unitText(VALUES[key].unit)}]` : ''}`)].join(';'));
  for (let i = 0; i < run.curve.length; i += every) {
    lines.push([(i * CURVE_STEP).toFixed(1), run.curve[i].toFixed(1), ...keys.map((key) => obd[key][i].toFixed(VALUES[key].digits))].join(';'));
  }
  return lines;
}

/** Der Text zum Teilen: Frage, Auto, Kennwerte und Messwerte als Tabelle. */
export const promptFor = (run, info, car, cfg) => [t(PROMPT), '', ...linesFor(run, info, car, cfg, 160)].join('\n');

/** Dasselbe für zwei Fahrten im Vergleich. infos = [erste, zweite], je null ohne Fahrzeugdaten */
export function promptForPair(runs, infos, settings, cfg) {
  const lines = [t(PROMPT_PAIR)];
  runs.forEach((run, n) => {
    lines.push('', `## ${[t('Fahrt {x}', { x: n + 1 }), nameOf(run), date(run)].filter(Boolean).join(', ')}`);
    const { grade } = run.road ?? {};
    if (grade !== null && grade !== undefined) lines.push(`${t('Steigung')}: ${one(grade * 100)} %`);
    const tens = steps(run);
    if (tens.length) lines.push(`${t('Zeiten in 10er-Schritten')}: ${tens.map(([label, seconds]) => `${label} ${sec(seconds)} s`).join(', ')}`);
    lines.push(...linesFor(run, infos[n], carOf(run, settings), cfg, 100));
  });
  return lines.join('\n');
}
