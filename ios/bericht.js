// Eine Fahrt oder der Vergleich zweier Fahrten zum Weitergeben an Leute ohne App: als PDF oder als Seite zum Ausprobieren. Beides entsteht aus derselben Vorlage (berichtseite.js).
import { deflateSync, strToU8 } from 'fflate';
import { FORCES, single } from './anzeige';
import PAGE from './berichtseite';
import { kindFor } from './diagramm';
import { airOf } from './leistung';
import { asMain, obdShown, obdUnit, powerName, shown, toUnit, unitName } from './einheit';
import { driveChannels } from './fahrt';
import { carName, carOf, current, specText } from './garage';
import { GPS_KINDS } from './geraete';
import {
  FOOT, date, headline, headlineSide, headlineSpan, headlineUnit, headlineValue, inRuns, marksOf, maximaOf, nameOf, problem, rolloutOf, sec, steps, timingFor, timings, topStep, usesRollout, wayOf,
} from './laeufe';
import { hasEngine } from './motor';
import { COLORS, axisOf, engineOf, gearedRun, inUnit, originText, placeText, spanOf, stateName } from './motorseite';
import { VALUES } from './obd';
import { pedalShare, taughtOf } from './pedal';
import { decimal, t, unitText } from './sprache';
import { distanceText } from './strecke';
import { cellsOf, modified, pairTables, placeNote, sharedValues } from './vergleich';
import { channels, courseOf, finer, placeAt, stepOf } from './verlauf';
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
  const air = airOf(run);
  const whole = (v) => `${v < -0.5 ? '−' : ''}${Math.abs(Math.round(v))}`;
  const split = headline(run, cfg);
  const side = split.brakes ? null : headlineSide(run, cfg);
  return [
    [t('Wertung'), reason ? t('Ungültig') : t('Gültig'), reason ? 'bad' : 'good'],
    reason && [t('Auslöser'), reason, 'bad'],
    side && [t(split.meters ? 'Geschwindigkeit nach {x}' : 'Distanz {x}', { x: split.label }), side.join(' ')],
    // Die Quellen stehen nur da, wenn nicht beide das iPhone sind
    (run.gps || run.boxed) && [t('GPS Quelle'), run.gps === 'obd' ? 'iPhone + OBD' : GPS_KINDS[run.gps]?.label ?? t('intern iPhone')],
    (run.gps || run.boxed) && [t('Gyro Quelle'), run.boxed ? 'RaceBox' : t('intern iPhone')],
    run.sats && [t('Satelliten'), `${run.sats}`],
    run.gpsRate && [t('GPS-Abtastrate'), gpsHz(run.gpsRate)],
    rate && [t('OBD-Abtastrate'), hz(rate.main)],
    // Die Drehzahl fährt in jeder Abfrage mit und kommt darum öfter
    rate && rate.rpm > rate.main * 1.2 && [t('OBD-Abtastrate Drehzahl'), hz(rate.rpm)],
    [t('Positionsgenauigkeit'), `±${run.gps ? decimal(accuracy, 1) : Math.round(accuracy)} m`],
    [t('Steigung'), grade === null ? t('unbekannt') : `${signed(grade * 100, 1)} %`, undefined, grade === null ? undefined : `±${decimal(gradeSigma * 100, 1)}`],
    level && [t('Korrigierte Zeit'), `${sec(level.seconds)} s`, undefined, `±${sec(level.sigma)}`],
    altitude !== null && [t('Höhe (m ü. NHN)'), whole(altitude)],
    air && [t('Außentemperatur'), `${whole(air.temperature)} °C`, undefined, air.density === null ? undefined : `(${decimal(air.density, 2)} kg/m³)`],
    air && air.height !== null && [t('Dichtehöhe'), `${whole(Math.round(air.height / 10) * 10)} m`],
  ].filter(Boolean);
}

/** Wie genau die Zeit ist, in der App steht das unter jeder Zeit */
function uncertainty(run, cfg) {
  const sigma = timingFor(run, headline(run, cfg), cfg)?.sigma;
  return Number.isFinite(sigma) ? [[t('Messunsicherheit der Zeit'), `±${sec(sigma * 2)} s`]] : [];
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

/** Etwa „6 °C, Wind 12 km/h“, mit dense steht die Luftdichte dahinter */
function weatherText(run, dense) {
  const air = airOf(run);
  const wind = run.weather?.wind ?? null;
  return air && [`${decimal(air.temperature, 0)} °C${dense && air.density !== null ? ` (${decimal(air.density, 2)} kg/m³)` : ''}`, wind !== null && t('Wind {x} {u}', { x: shown(wind) })].filter(Boolean).join(', ');
}

const engineFor = (run, cfg) => (hasEngine(run, carOf(run, cfg)) ? engineOf(run, cfg) : null);

/** Leistungskurve einer oder zweier Fahrten für die Vorlage, null ohne Fahrzeugdaten */
function powerOf(raw) {
  if (raw.some((x) => !x?.torque.length) || !raw[0].electric !== !raw[raw.length - 1].electric) return null;
  const infos = raw.map(inUnit);
  const [first, second] = infos;
  const { ticks, wide, step, unit } = axisOf(first);
  const [from, to] = spanOf(first, second);
  const curve = (key, name, label, peak) => ({
    name, unit: label, light: COLORS[key][0], dark: COLORS[key][1], runs: infos.map((x) => x[key].map(([at, v]) => [+at.toFixed(1), +v.toFixed(1)])), peaks: infos.map(peak),
  });
  const notes = infos.map((x) => [originText(x), x.full === false && t('Bei Volllast sind höhere Werte möglich.')].filter(Boolean).join(' '));
  const measured = infos.every((x) => x.measured) ? 'Leistung (OBD)' : infos.some((x) => x.measured) ? 'Leistung' : 'Leistung (geschätzt)';
  return {
    title: t('Leistungskurve'), label: t(first.electric ? 'Leistung und Drehmoment über der Geschwindigkeit' : 'Leistung und Drehmoment über der Drehzahl'),
    from, to, step: ticks[to - from > wide ? 1 : 0], grid: step, unit: unit(), at: first.peakPower[0],
    curves: [
      curve('torque', t(first.electric ? 'Drehmoment am Rad' : 'Drehmoment'), 'Nm', (x) => [`${Math.round(x.peakTorque[1])} Nm`, placeText(x, ...x.plateau)]),
      curve('power', t(measured), powerName(), (x) => [`${Math.round(x.peakPower[1])} ${powerName()}`, placeText(x, x.peakPower[0], x.peakPower[0])]),
    ],
    notes: notes.length > 1 && notes[0] !== notes[1] ? notes.map((x, i) => `${t('Fahrt {x}', { x: i + 1 })}: ${x}`) : [notes[0]],
  };
}

/** Inhalt der Fahrtdetails für die Vorlage */
export const runReport = (run, settings) => asMain(() => runOf(run, settings));
function runOf(run, settings) {
  const cfg = inRuns(settings);
  const [zero] = headlineSpan(run, cfg);
  const data = channels(run, zero, true);
  const list = steps(run);
  const rollout = rolloutOf(run);
  const all = timings(run, cfg);
  const ways = all.filter(([x]) => !x.meters && !x.brakes).map(([x]) => [x.label, wayOf(run, x, cfg)]).filter(([, m]) => m !== null);
  const marks = marksOf(run, cfg);
  // Mit 1-ft-Rollout nur eine Zeile, für das Ende des gewählten Abschnitts
  const [top, whole, way] = list.length ? topStep(run, cfg, list) : [];
  const rolled = (label, ...values) => `${label} (1 ft): ${values.join(', ')}`;
  const mark = marks.find((x) => cfg.main.meters && Math.abs(x.meters - cfg.main.meters) < 0.5) ?? marks.at(-1);
  return {
    ...frame(), title: [headline(run, cfg).title, nameOf(run)].filter(Boolean).join(' · '), value: headlineValue(run, cfg), unit: headlineUnit(run, cfg), side: headlineSide(run, cfg)?.join(' ') ?? '', time: date(run), car: carText(run, cfg),
    note: [weatherText(run), all.some(([x]) => usesRollout(x, cfg)) && t('Zeiten ab 0 mit 1-ft-Rollout')].filter(Boolean).join(', '),
    lead: (all.length > 0) + (ways.length > 0), power: powerOf([engineFor(run, cfg)]),
    cards: [
      { title: t('Zeiten'), items: all.map(([x, timing]) => [x.label, x.brakes ? decimal(timing.meters, 1) : sec(timing.seconds), x.brakes ? 'm' : 's']) },
      { title: t('Distanzen'), items: ways.map(([label, m]) => [label, decimal(m, 1), 'm']) },
      ...peakCards(maximaOf([run], [], cfg), cfg, taughtOf(cfg, run)),
    ].filter((c) => c.items.length),
    tables: [
      { title: t('Zwischenzeiten und Teildistanzen'), head: ['', t('Zeit'), t('Distanz')], rows: list.length < 3 ? [] : list.map(([label, seconds, meters]) => [label, `${sec(seconds)} s`, `${decimal(meters, 1)} m`]), foot: list.length ? rolled(top, `${sec(whole - rollout)} s`, `${decimal(way - FOOT, 1)} m`) : '' },
      { title: t('Distanzmarken'), head: ['', t('Zeit'), t('Geschw.')], rows: marks.map((x) => [x.name, `${sec(x.seconds)} s`, `${shown(x.kmh)} ${unitName()}`]), foot: mark ? rolled(mark.name, `${sec(mark.seconds - rollout)} s`) : '' },
      { title: t('Einzelheiten'), rows: [...qualityRows(run, cfg).map(([label, value, , spread]) => [label, [value, spread].filter(Boolean).join(' ')]), ...uncertainty(run, cfg)] },
    ].filter((x) => x.rows.length),
    step: data.step, zero: Math.round(finer(run, zero)), marker: Math.round(finer(run, headlineSpan(run, cfg)[1])), way: data.way.map((m) => +m.toFixed(1)), series: seriesOf(data, cfg),
    track: run.track ? spots(courseOf(run.track, data.way.map((m) => m - data.way[0]), data.step)) : null,
  };
}

/** Nimmt den Streckenverlauf aus einem Bericht, wenn er nicht mitsoll */
export const placed = (report, place) => (place ? report : { ...report, track: null });

/** Zwei Fahrten im Vergleich, die zweite ist gestrichelt. runs = alle Fahrten, für die geschätzte Leistung, full = mit den Berichten zu beiden, place = darin auch der Streckenverlauf */
export const pairReport = (pair, runs, settings, full, place) => asMain(() => {
  const report = pairOf(pair, runs, settings);
  if (!full) return report;
  const details = pair.map((r, i) => {
    const one = placed(runOf(r, settings), place);
    return { ...one, title: `${report.pair.runs[i].name}: ${one.title}` };
  });
  return { ...report, details, overview: t('Vergleich') };
});
function pairOf(pair, runs, settings) {
  const cfg = inRuns(settings);
  const geared = pair.map((r) => gearedRun(r, cfg));
  const infos = pair.map((r) => engineFor(r, cfg));
  const motor = infos.every(Boolean);
  const changed = modified(...pair);
  const splits = pair.map((r) => headline(r, cfg));
  const same = splits[0].key === splits[1].key;
  const tables = pairTables(pair, geared, motor ? infos : [null, null], runs, cfg);
  const first = ['times', 'engine'].map((key) => tables.find((x) => x.key === key)).filter(Boolean);
  const names = [1, 2].map((x) => t('Fahrt {x}', { x }));
  const gap = () => {
    const down = splits[0].brakes;
    const [x, y] = pair.map((r, i) => timings(r, cfg).find(([split]) => split.key === splits[i].key)?.[1]);
    return x && y && `Δ ${cellsOf(['', down ? x.meters : x.seconds, down ? y.meters : y.seconds, '', down ? 1 : 2, false]).values[2]} ${down ? 'm' : 's'}`;
  };
  // Gemeinsames Raster: 0 ist der Anfang des Abschnitts, außerhalb einer Fahrt fehlen ihre Werte
  const all = geared.map((r, i) => channels({ ...r, obd: Object.fromEntries(sharedValues(...pair, cfg).map((key) => [key, r.obd[key]])) }, headlineSpan(pair[i], cfg)[0], true));
  const starts = pair.map((r) => finer(r, headlineSpan(r, cfg)[0]));
  const step = Math.min(...pair.map(stepOf));
  const before = Math.max(...all.map((x, i) => starts[i] * x.step));
  const after = Math.max(...all.map((x, i) => (x.speed.length - 1 - starts[i]) * x.step));
  const count = Math.round((before + after) / step) + 1;
  const spread = (list, n) => Array.from({ length: count }, (_, i) => {
    const at = (i * step - before) / all[n].step + starts[n];
    if (at < -0.01 || at > list.length - 0.99) return null;
    const low = Math.max(0, Math.min(list.length - 1, Math.floor(at)));
    return list[low] + ((list[Math.min(list.length - 1, low + 1)] ?? 0) - list[low]) * Math.max(0, at - low);
  });
  const [one, two] = all.map((data) => seriesOf(all.every((x) => x.height) ? data : { ...data, height: null }, cfg));
  return {
    ...frame(), title: same ? `${t('Vergleich')}: ${splits[0].title}` : t('Vergleich'), value: '', unit: '', note: placeNote(...pair) ?? '',
    pair: {
      gap: same ? gap() : '', hint: t('Fahrt 1 minus Fahrt 2'),
      runs: pair.map((r, i) => ({
        name: names[i], label: nameOf(r), value: headlineValue(r, cfg), unit: headlineUnit(r, cfg), side: [!same && splits[i].title, headlineSide(r, cfg)?.join(' ')].filter(Boolean).join(', '), time: date(r),
        car: [carText(r, cfg), changed && stateName(r)].filter(Boolean).join(', '),
        note: [weatherText(r, true), r.road && Number.isFinite(r.road.grade) && `${t('Steigung')} ${signed(r.road.grade * 100, 1)} %`].filter(Boolean).join(', '),
      })),
    },
    lead: 0, cards: [], power: motor ? powerOf(infos) : null, early: first.length,
    tables: [...first, ...tables.filter((x) => !first.includes(x))].map(({ title, unit, rows, note }) => ({
      title, head: ['', ...names, 'Δ'].map((x) => (x && unit ? `${x} [${unit}]` : x)), foot: note ?? '',
      rows: rows.map((row) => {
        const { values, tone } = cellsOf(row);
        return [row[3] && row[3] !== unit ? `${row[0]} [${row[3]}]` : row[0], values[0], values[1], tone ? [values[2], tone] : values[2]];
      }),
    })),
    step, zero: Math.round(before / step), marker: Math.round((before + Math.min(...pair.map((r, i) => finer(r, headlineSpan(r, cfg)[1]) * all[i].step - starts[i] * all[i].step))) / step),
    series: one.map((x, i) => {
      const at = (list, n) => spread(list, n).map((v) => (v === null ? null : +v.toFixed(x.digits + 1)));
      return { ...x, data: at(x.data, 0), other: at(two[i].data, 1) };
    }),
  };
}

/** Dasselbe für eine ganze Aufzeichnung */
export const driveReport = (drive, points, settings) => asMain(() => driveOf(drive, points, settings));
function driveOf(drive, points, settings) {
  const cfg = inRuns(settings);
  const data = driveChannels(points, drive.obd, 1200);
  const [value, unit] = distanceText(drive.meters).split(' ');
  return {
    ...frame(), title: [t('Aufzeichnung'), nameOf(drive)].filter(Boolean).join(' · '), value, unit, side: '', time: date(drive), car: carText(drive, cfg), note: '',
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
  const { series: all, track, way, power, ...head } = report; // Die Leistungskurve macht den Link zu lang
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
