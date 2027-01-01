// Eine Fahrt zum Weitergeben an Leute ohne App: als PDF oder als Seite zum Ausprobieren. Beides entsteht aus derselben Vorlage (berichtseite.js).
import { deflateSync, strToU8 } from 'fflate';
import { FORCES, single } from './anzeige';
import PAGE from './berichtseite';
import { kindFor } from './diagramm';
import { asMain, obdShown, obdUnit, shown, toUnit, unitName } from './einheit';
import { driveChannels } from './fahrt';
import { carName, carOf, current, specText } from './garage';
import { GPS_KINDS } from './geraete';
import {
  FOOT, date, headline, headlineSide, headlineSpan, headlineUnit, headlineValue, inRuns, marksOf, maximaOf, problem, rolloutOf, sec, steps, timings, topStep, usesRollout, wayOf,
} from './laeufe';
import { VALUES } from './obd';
import { pedalShare, taughtOf } from './pedal';
import { decimal, t, unitText } from './sprache';
import { distanceText } from './strecke';
import { channels, courseOf, finer, placeAt } from './verlauf';
import { gpsHz, hz, obdRates } from './takt';
import { levelTime } from './werkzeuge';
import WORDS from './woerter';

/** Hier steht, woher man die App bekommt. */
const VIEWER = 'https://simonf20.github.io/nullhundert/fahrt.html'; // seite/fahrt.html

/** Text zur Datei für andere, die Nullhundert haben oder ausprobieren wollen */
const shareSteps = () => [
  t('Nullhundert installieren (iPhone oder Android)'),
  t('Datei auf dem Smartphone speichern'),
  t('In der App unter „Fahrten“ die Funktion „Datei importieren“ wählen'),
];
export const shareMessage = (what) => `${what}\n\n${t('Import der Fahrt mit allen Messwerten:')}\n${shareSteps().map((s, i) => `${i + 1}. ${s}`).join('\n')}`;

const signed = (v, digits) => `${v < 0 ? '−' : '+'}${decimal(Math.abs(v), digits)}`;

/** Wertung, GPS und Steigung als [Name, Wert, 'good' oder 'bad', Unsicherheit]. Läufe von früher haben die Angaben nicht, dann ist die Liste leer. */
export function qualityRows(run, cfg) {
  const reason = problem(run);
  if (reason === undefined) return [];
  const { accuracy, grade, gradeSigma, altitude } = run.road;
  const level = levelTime(run, cfg);
  const rate = obdRates(run);
  const split = headline(run, cfg);
  const side = split.brakes ? null : headlineSide(run, cfg);
  return [
    [t('Wertung'), reason ? t('Ungültig') : t('Gültig'), reason ? 'bad' : 'good'],
    side && [t(split.meters ? 'Geschwindigkeit nach {x}' : 'Distanz {x}', { x: split.label }), side.join(' ')],
    // Die Quellen stehen nur da, wenn nicht beide das iPhone sind
    (run.gps || run.boxed) && [t('GPS Quelle'), run.gps === 'obd' ? 'iPhone + OBD' : GPS_KINDS[run.gps]?.label ?? t('intern iPhone')],
    (run.gps || run.boxed) && [t('Gyro Quelle'), run.boxed ? 'RaceBox' : t('intern iPhone')],
    run.gpsRate && [t('GPS-Abtastrate'), gpsHz(run.gpsRate)],
    rate && [t('OBD-Abtastrate'), hz(rate.main)],
    // Die Drehzahl fährt in jeder Abfrage mit und kommt darum öfter
    rate && rate.rpm > rate.main * 1.2 && [t('OBD-Abtastrate Drehzahl'), hz(rate.rpm)],
    [t('Positionsgenauigkeit'), `±${run.gps ? decimal(accuracy, 1) : Math.round(accuracy)} m`],
    [t('Steigung'), grade === null ? t('unbekannt') : `${signed(grade * 100, 1)} %`, undefined, grade === null ? undefined : `±${decimal(gradeSigma * 100, 1)}`],
    level && [t('Korrigierte Zeit'), `${sec(level.seconds)} s`, undefined, `±${sec(level.sigma)}`],
    altitude !== null && [t('Höhe (m ü. NHN)'), `${altitude < -0.5 ? '−' : ''}${Math.abs(Math.round(altitude))}`],
  ].filter(Boolean);
}

/** Höchstwerte als Kacheln, nur was in den Einstellungen gewählt ist */
function peakCards(max, cfg, taught) {
  const forces = single(cfg.seenForces).filter((key) => max[key] > 0)
    .map((key) => (key === 'speed' ? [t(FORCES.speed), `${Math.floor(toUnit(max.speed))}`, unitName()] : [t(FORCES[key]), decimal(max[key], 2), 'g']));
  const obd = cfg.obdValues.filter((key) => VALUES[key] && Number.isFinite(max.obd[key])).map((key) => [key, key === 'pedal' && taught ? pedalShare(taught, max.obd.pedal) : max.obd[key]])
    .map(([key, v]) => [t(VALUES[key].name), decimal(obdShown(key, v), VALUES[key].digits).replace('-', '−'), obdUnit(key, unitText(VALUES[key].unit))]);
  return [{ title: t('Höchstwerte'), items: forces }, { title: t('Fahrzeugdaten, höchste Werte'), items: obd }];
}

function carText(entry, cfg) {
  const car = carOf(entry, cfg);
  return car ? [carName(car), specText(current(car))].filter(Boolean).join(', ') : '';
}

/** Kurven für die Vorlage. data wie in Charts */
function seriesOf(data, cfg) {
  const extras = cfg.obdValues.filter((key) => data.obd?.[key]);
  const one = (key, list) => {
    const kind = kindFor(key, extras);
    const digits = kind.digits;
    return { name: t(kind.name), unit: kind.unit(), digits, light: kind.color[0], dark: kind.color[1], data: list.map((v) => +(key === 'speed' ? toUnit(v) : obdShown(key, v)).toFixed(digits + 1)) };
  };
  return [one('speed', data.speed), one('g', data.g), ...extras.map((key) => one(key, data.obd[key])), ...(data.height ? [one('height', data.height)] : [])];
}

const words = () => ({
  curves: t('Verläufe'), way: t('Streckenverlauf'), slow: t('Farbskala nach Geschwindigkeit. Grüner Punkt: Start, roter Punkt: Ende.'), play: t('Fahrt abspielen'), pause: t('Anhalten'), time: t('Zeitpunkt'),
});
const frame = () => ({ comma: decimal(0.5, 1).includes(','), words: words(), open: { title: t('Gemessen mit Nullhundert'), text: t('Die App misst Beschleunigung und Bremsweg mit iPhone oder Android-Smartphone.') } });
const spots = (track) => track.map(([, lat, lon]) => [+lat.toFixed(6), +lon.toFixed(6)]);

/** Inhalt der Fahrtdetails für die Vorlage */
export const runReport = (run, settings) => asMain(() => runOf(run, settings));
function runOf(run, settings) {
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
      { title: t('Distanzen'), items: ways.map(([label, m]) => [label, decimal(m, 1), 'm']) },
      ...peakCards(maximaOf([run], [], cfg), cfg, taughtOf(cfg, run)),
    ].filter((c) => c.items.length),
    tables: [
      { title: t('Zwischenzeiten und Teildistanzen'), head: ['', t('Zeit'), t('Distanz')], rows: list.length < 3 ? [] : list.map(([label, seconds, meters]) => [label, `${sec(seconds)} s`, `${decimal(meters, 1)} m`]), foot: list.length ? rolled(top, `${sec(whole - rollout)} s`, `${decimal(way - FOOT, 1)} m`) : '' },
      { title: t('Distanzmarken'), head: ['', t('Zeit'), t('Geschw.')], rows: marks.map((x) => [x.name, `${sec(x.seconds)} s`, `${shown(x.kmh)} ${unitName()}`]), foot: mark ? rolled(mark.name, `${sec(mark.seconds - rollout)} s`) : '' },
      { title: t('Einzelheiten'), rows: qualityRows(run, cfg).map(([label, value, , spread]) => [label, [value, spread].filter(Boolean).join(' ')]) },
    ].filter((x) => x.rows.length),
    step: data.step, zero: Math.round(finer(run, zero)), marker: Math.round(finer(run, headlineSpan(run, cfg)[1])), way: data.way.map((m) => +m.toFixed(1)), series: seriesOf(data, cfg),
    track: run.track ? spots(courseOf(run.track, data.way.map((m) => m - data.way[0]), data.step)) : null,
  };
}

/** Dasselbe für eine ganze Aufzeichnung */
export const driveReport = (drive, points, settings) => asMain(() => driveOf(drive, points, settings));
function driveOf(drive, points, settings) {
  const cfg = inRuns(settings);
  const data = driveChannels(points, drive.obd, 1200);
  const [value, unit] = distanceText(drive.meters).split(' ');
  return {
    ...frame(), title: t('Aufzeichnung'), value, unit, side: '', time: date(drive), car: carText(drive, cfg), note: '',
    lead: 0, cards: peakCards(maximaOf([], [drive], cfg), cfg, taughtOf(cfg, drive)).filter((c) => c.items.length),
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
const LONGEST = 1900; // Zeichen, längere Links schneiden manche Messenger ab
const SIZES = [[90, 12], [60, 12], [45, 10], [45, 7], [30, 5], [20, 3]]; // Werte je Verlauf und Zahl der Verläufe, der erste kurze Link zählt

/** Ganze Zahl in Stücken zu 7 Bit, das Vorzeichen steht im letzten Bit */
function push(bytes, value) {
  let rest = Math.abs(value) * 2 + (value < 0 ? 1 : 0);
  while (rest > 127) {
    bytes.push((rest % 128) + 128);
    rest = Math.floor(rest / 128);
  }
  bytes.push(rest);
}

/** Link, der die ganze Fahrt in sich trägt. Der Teil nach dem # bleibt im Browser und geht an keinen Server. Aufbau: 2, dann als Base64 gepackt die Angaben als JSON und dahinter Weg, Ort und Verläufe als Unterschiede. Gelesen wird das in bericht.html. */
export function linkOf(report) {
  const { series: all, track, way, ...head } = report;
  const count = all[0].data.length;
  let link;
  for (const [most, kinds] of SIZES) {
    const series = all.slice(0, kinds);
    const n = Math.min(most, count);
    const apart = (count - 1) / Math.max(1, n - 1);
    const info = { ...head, step: head.step * apart, zero: head.zero / apart, marker: Math.round(head.marker / apart), series: series.map(({ data, ...one }) => one), count: n, track: !!track };
    const text = strToU8(JSON.stringify(info));
    const bytes = [];
    push(bytes, text.length);
    for (const b of text) bytes.push(b);
    const add = (list, factor) => {
      let before = 0;
      for (let i = 0; i < n; i++) {
        const raw = Math.round(list[Math.round(i * apart)] * factor);
        const value = Number.isFinite(raw) ? raw : before; // Lücken behalten den letzten Wert
        push(bytes, value - before);
        before = value;
      }
    };
    add(way, 1);
    if (track) for (const k of [0, 1]) add(track.map((p) => p[k]), 1e6);
    for (const { data, digits } of series) add(data, 10 ** digits);
    const packed = deflateSync(new Uint8Array(bytes), { level: 9, dictionary: strToU8(WORDS) });
    let out = '';
    for (let i = 0; i < packed.length; i += 3) {
      const [a, b = 0, c = 0] = packed.subarray(i, i + 3);
      out += (LETTERS[a >> 2] + LETTERS[((a & 3) << 4) | (b >> 4)] + LETTERS[((b & 15) << 2) | (c >> 6)] + LETTERS[c & 63]).slice(0, Math.min(3, packed.length - i) + 1);
    }
    link = `${VIEWER}#2${out}`;
    if (link.length <= LONGEST) break;
  }
  return link;
}
