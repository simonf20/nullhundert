// Eine Fahrt zum Weitergeben an Leute ohne App: als PDF oder als Seite zum Ausprobieren. Beides entsteht aus derselben Vorlage (berichtseite.js).
import { FORCES } from './anzeige';
import PAGE from './berichtseite';
import { kindFor } from './diagramm';
import { shown, toUnit, unitName } from './einheit';
import { driveChannels } from './fahrt';
import { carName, carOf, current, specText } from './garage';
import { GPS_KINDS } from './geraete';
import {
  FOOT, date, headline, headlineSide, headlineSpan, headlineUnit, headlineValue, inRuns, marksOf, maximaOf, problem, rolloutOf, sec, steps, timings, topStep, usesRollout, wayOf,
} from './laeufe';
import { VALUES } from './obd';
import { decimal, t, unitText } from './sprache';
import { distanceText } from './strecke';
import { channels, courseOf, finer, placeAt, stepOf } from './verlauf';
import { levelTime } from './werkzeuge';

/** Hier steht, woher man die App bekommt. */
const VIEWER = 'https://simonf20.github.io/nullhundert/fahrt.html'; // seite/fahrt.html

/** Text zur Datei für andere, die Nullhundert haben oder ausprobieren wollen */
const shareSteps = () => [
  t('Nullhundert laden, für iPhone oder Android'),
  t('Datei auf dem Handy sichern'),
  t('In der App unter „Fahrten“ ganz unten „Datei einlesen“ antippen und die Datei wählen'),
];
export const shareMessage = (what) => `${what}\n\n${t('So siehst du die Fahrt mit allen Messwerten:')}\n${shareSteps().map((s, i) => `${i + 1}. ${s}`).join('\n')}`;

const signed = (v, digits) => `${v < 0 ? '−' : '+'}${decimal(Math.abs(v), digits)}`;

/** Wertung, GPS und Steigung als [Name, Wert, 'good' oder 'bad']. Läufe von früher haben die Angaben nicht, dann ist die Liste leer. */
export function qualityRows(run, cfg) {
  const reason = problem(run);
  if (reason === undefined) return [];
  const { accuracy, grade, gradeSigma, altitude } = run.road;
  const level = levelTime(run, cfg);
  const split = headline(run, cfg);
  const side = split.brakes ? null : headlineSide(run, cfg);
  return [
    [t('Wertung'), reason ? t('Ungültig') : t('Gültig'), reason ? 'bad' : 'good'],
    side && [t(split.meters ? 'Geschwindigkeit nach {x}' : 'Strecke {x}', { x: split.label }), side.join(' ')],
    // Die Quellen stehen nur da, wenn nicht beide das iPhone sind
    (run.gps || run.boxed) && [t('GPS Quelle'), run.gps === 'obd' ? 'iPhone + OBD' : GPS_KINDS[run.gps]?.label ?? 'iPhone'],
    (run.gps || run.boxed) && [t('Gyro Quelle'), run.boxed ? 'RaceBox' : 'iPhone'],
    [t('Positionsgenauigkeit'), `±${run.gps ? decimal(accuracy, 1) : Math.round(accuracy)} m`],
    [t('Steigung'), grade === null ? t('unbekannt') : `${signed(grade * 100, 1)} % ±${decimal(gradeSigma * 100, 1)}`],
    level && [t('Korrigierte Zeit'), `${sec(level.seconds)} s ±${sec(level.sigma)}`],
    altitude !== null && [t('Höhe (ü.d.M.)'), `${altitude < -0.5 ? '−' : ''}${Math.abs(Math.round(altitude))} m`],
  ].filter(Boolean);
}

/** Höchstwerte als Kacheln, nur was in den Einstellungen gewählt ist */
function peakCards(max, cfg) {
  const forces = Object.keys(FORCES).filter((key) => cfg.seenForces.includes(key) && max[key] > 0)
    .map((key) => (key === 'speed' ? [t(FORCES.speed), `${Math.floor(toUnit(max.speed))}`, unitName()] : [t(FORCES[key]), decimal(max[key], 2), 'g']));
  const obd = Object.entries(max.obd).filter(([key, v]) => cfg.obdValues.includes(key) && VALUES[key] && Number.isFinite(v))
    .map(([key, v]) => [t(VALUES[key].name), decimal(v, VALUES[key].digits).replace('-', '−'), unitText(VALUES[key].unit)]);
  return [{ title: t('Höchstwerte'), items: forces }, { title: t('Fahrzeugdaten, höchste Werte'), items: obd }];
}

function carText(entry, cfg) {
  const car = carOf(entry, cfg);
  return car ? [carName(car), specText(current(car))].filter(Boolean).join(', ') : '';
}

/** Kurven für die Vorlage. data wie in Charts */
function seriesOf(data, cfg) {
  const extras = Object.keys(data.obd ?? {}).filter((key) => cfg.obdValues.includes(key));
  const one = (key, list) => {
    const kind = kindFor(key, extras);
    const digits = kind.digits;
    return { name: t(kind.name), unit: kind.unit(), digits, light: kind.color[0], dark: kind.color[1], data: list.map((v) => +(key === 'speed' ? toUnit(v) : v).toFixed(digits + 1)) };
  };
  return [one('speed', data.speed), one('g', data.g), ...extras.map((key) => one(key, data.obd[key])), ...(data.height ? [one('height', data.height)] : [])];
}

const words = () => ({
  curves: t('Verläufe'), way: t('Gefahrener Weg'), slow: t('Je röter, desto schneller. Der grüne Punkt ist der Start, der rote das Ende.'), play: t('Fahrt abspielen'), pause: t('Anhalten'), time: t('Zeitpunkt'),
});
const frame = () => ({ comma: decimal(0.5, 1).includes(','), words: words(), open: { title: t('Gemessen mit Nullhundert'), text: t('Die App misst Beschleunigung und Bremsweg mit iPhone oder Android-Handy.') } });
const spots = (track) => track.map(([, lat, lon]) => [+lat.toFixed(6), +lon.toFixed(6)]);

/** Inhalt der Fahrtdetails für die Vorlage */
export function runReport(run, settings) {
  const cfg = inRuns(settings);
  const [zero] = headlineSpan(run, cfg);
  const data = channels(run, zero, true);
  const list = steps(run);
  const rollout = rolloutOf(run);
  const { weather } = run;
  const all = timings(run, cfg);
  const ways = all.filter(([x]) => !x.meters && !x.brakes).map(([x]) => [x.label, wayOf(run, x, cfg)]).filter(([, m]) => m !== null);
  const marks = marksOf(run, cfg);
  // Mit 1-ft-Rollout nur eine Zeile, für das Ende des gewählten Abschnitts
  const [top, whole, way] = list.length ? topStep(run, cfg, list) : [];
  const rolled = (label, ...values) => `${label} (1 ft): ${values.join(', ')}`;
  const mark = marks.find((x) => cfg.main.meters && Math.abs(x.meters - cfg.main.meters) < 0.5) ?? marks.at(-1);
  return {
    ...frame(), title: headline(run, cfg).title, value: headlineValue(run, cfg), unit: headlineUnit(run, cfg), side: headlineSide(run, cfg)?.join(' ') ?? '', time: date(run), car: carText(run, cfg),
    note: [weather && `${decimal(weather.temperature, 0)} °C`, weather && weather.wind !== null && t('Wind {x} {u}', { x: shown(weather.wind) }), all.some(([x]) => usesRollout(x, cfg)) && t('Zeiten ab 0 mit 1-ft-Rollout')].filter(Boolean).join(', '),
    lead: (all.length > 0) + (ways.length > 0),
    cards: [
      { title: t('Zeiten'), items: all.map(([x, timing]) => [x.label, x.brakes ? decimal(timing.meters, 1) : sec(timing.seconds), x.brakes ? 'm' : 's']) },
      { title: t('Wege'), items: ways.map(([label, m]) => [label, decimal(m, 1), 'm']) },
      ...peakCards(maximaOf([run], [], cfg), cfg),
    ].filter((c) => c.items.length),
    tables: [
      { title: t('Zeiten und Wege Detail'), head: ['', t('Zeit'), t('Weg')], rows: list.length < 3 ? [] : list.map(([label, seconds, meters]) => [label, `${sec(seconds)} s`, `${decimal(meters, 1)} m`]), foot: list.length ? rolled(top, `${sec(whole - rollout)} s`, `${decimal(way - FOOT, 1)} m`) : '' },
      { title: t('Nach Strecke'), head: ['', t('Zeit'), t('Geschw.')], rows: marks.map((x) => [x.name, `${sec(x.seconds)} s`, `${shown(x.kmh)} ${unitName()}`]), foot: mark ? rolled(mark.name, `${sec(mark.seconds - rollout)} s`) : '' },
      { title: t('Einzelheiten'), rows: qualityRows(run, cfg).map(([label, value]) => [label, value]) },
    ].filter((x) => x.rows.length),
    step: data.step, zero: Math.round(finer(run, zero)), marker: Math.round(finer(run, headlineSpan(run, cfg)[1])), way: data.way.map((m) => +m.toFixed(1)), series: seriesOf(data, cfg),
    track: run.track ? spots(courseOf(run.track, data.way.map((m) => m - data.way[0]), data.step)) : null,
  };
}

/** Dasselbe für eine ganze Aufzeichnung */
export function driveReport(drive, points, settings) {
  const cfg = inRuns(settings);
  const data = driveChannels(points, drive.obd, 1200);
  const [value, unit] = distanceText(drive.meters).split(' ');
  return {
    ...frame(), title: t('Aufzeichnung'), value, unit, side: '', time: date(drive), car: carText(drive, cfg), note: '',
    lead: 0, cards: peakCards(maximaOf([], [drive], cfg), cfg).filter((c) => c.items.length),
    tables: [{ title: t('Einzelheiten'), rows: [
      [t('Dauer'), `${decimal(drive.seconds / 60, 1)} min`], [t('Durchschnitt'), `${shown((drive.meters / Math.max(1, drive.seconds)) * 3.6)} ${unitName()}`], [t('Bergauf'), `${drive.climb} m`],
    ] }],
    step: data.step, zero: 0, marker: 0, speed: Math.max(1, Math.round((data.speed.length * data.step) / 60)), way: data.way.map((m) => Math.round(m)), series: seriesOf(data, cfg),
    track: spots(data.speed.map((_, i) => [0, ...placeAt(points, i * data.step)])),
  };
}

/** Fertige Seite. print = schlicht und ohne Knöpfe, für das PDF */
export function pageOf(report, print = false) {
  const json = JSON.stringify({ ...report, print }).replace(/</g, '\\u003c').replace(/\u2028|\u2029/g, ' ');
  return PAGE.replace('__SPRACHE__', () => (report.comma ? 'de' : 'en')).replace('"__DATEN__"', () => json);
}

const LETTERS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_';
const MOST = 100; // Werte je Verlauf, dazu höchstens zwölf Verläufe, so bleibt der Link kurz genug für jeden Messenger

/** Ganze Zahlen als Unterschiede, je 5 Bit ein Zeichen. Gelesen wird das in bericht.html. */
function pack(list) {
  let text = '';
  let before = 0;
  for (const v of list) {
    let rest = Math.abs(v - before) * 2 + (v < before ? 1 : 0);
    before = v;
    do {
      const part = rest % 32;
      rest = Math.floor(rest / 32);
      text += LETTERS[part + (rest ? 32 : 0)];
    } while (rest);
  }
  return text;
}

/** Text als Base64 für Adressen, Umlaute in UTF-8 */
function wrap(text) {
  const bytes = unescape(encodeURIComponent(text));
  let out = '';
  for (let i = 0; i < bytes.length; i += 3) {
    const [a, b, c] = [bytes.charCodeAt(i), bytes.charCodeAt(i + 1), bytes.charCodeAt(i + 2)];
    out += LETTERS[a >> 2] + LETTERS[((a & 3) << 4) | (b >> 4)] + (i + 1 < bytes.length ? LETTERS[((b & 15) << 2) | (c >> 6)] : '') + (i + 2 < bytes.length ? LETTERS[c & 63] : '');
  }
  return out;
}

/** Link, der die ganze Fahrt in sich trägt. Der Teil nach dem # bleibt im Browser und geht an keinen Server. */
export function linkOf(report) {
  const { series: all, track, way, ...head } = report;
  const series = all.slice(0, 12);
  const count = series[0].data.length;
  const n = Math.min(MOST, count);
  const apart = (count - 1) / Math.max(1, n - 1);
  const thin = (list) => Array.from({ length: n }, (_, i) => list[Math.round(i * apart)]);
  const info = { ...head, step: head.step * apart, zero: head.zero / apart, marker: Math.round(head.marker / apart), series: series.map(({ data, ...one }) => one) };
  const parts = [pack(thin(way).map(Math.round)), ...(track ? [0, 1].map((k) => pack(thin(track).map((p) => Math.round(p[k] * 1e6)))) : ['', '']), ...series.map(({ data, digits }) => pack(thin(data).map((v) => Math.round(v * 10 ** digits))))];
  return `${VIEWER}#${[wrap(JSON.stringify(info)), ...parts].join('.')}`;
}
