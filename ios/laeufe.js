// Auswertung und Texte zu gespeicherten Läufen, gleich wie Runs.kt und CsvExport.kt in der Android-App.
// cfg = { splits, main, rollout }: gewünschte Abschnitte, der Abschnitt, um den es gerade geht, und ob der erste Fuß bei Zeiten ab 0 wegfällt.
import { LOW_VALUES, VALUES, frictionOf, splitMax } from './obd';
import { fine, fromUnit, shown, unitName } from './einheit';
import { carName, carOf, current, ownerOf } from './garage';
import { sidesOfRun } from './gkarte';
import { CURVE_STEP, ONE_FOOT, gpsLimits, makeDistance, makeSplit } from './messung';
import { QUARTER_MILE, distanceTime, valueAt } from './motor';
import { decimal, longDate, shortDate, t as text } from './sprache';

export const sec = (v) => decimal(v, 2);
const pad = (n) => String(n).padStart(2, '0');
export const parseSplit = (key) => (key[0] === 'm' ? makeDistance(Number(key.slice(1))) : makeSplit(...key.split('-').map(Number)));
const splitsOf = (run) => Object.keys(run.timings).map(parseSplit);
const brakes = (run) => splitsOf(run).some((s) => s.brakes);

export function sortSplits(list) {
  const rank = (s) => (s.brakes ? 2e6 : s.meters ? 1e6 + s.meters : 0) + s.from * 1000 + s.to;
  return [...new Map(list.map((s) => [s.key, s])).values()].sort((a, b) => rank(a) - rank(b));
}

/** Stelle in der Kurve, an der das Tempo erreicht wird. */
export function crossing(run, kmh) {
  const { curve } = run;
  const down = brakes(run);
  for (let i = 1; i < curve.length; i++) {
    if (down ? curve[i] < kmh && curve[i - 1] >= kmh : curve[i] >= kmh && curve[i - 1] < kmh) {
      return i - 1 + (kmh - curve[i - 1]) / (curve[i] - curve[i - 1]);
    }
  }
  return null;
}

/** Für Abschnitte, die erst nach dem Lauf angelegt wurden. Ohne Angabe der Abweichung. */
function fromCurve(run, split) {
  if (split.brakes !== brakes(run)) return null;
  const { curve } = run;
  const from = split.from === 0 ? (curve[0] < 3 ? 0 : null) : crossing(run, split.from);
  let to = split.to === 0 ? curve.findIndex((v) => v < 1) : crossing(run, split.to);
  if (split.to === 0 && to <= 0) to = null; // unter 1 km/h ist die Kurve zu ungenau
  if (from === null || to === null || to <= from) return null;
  const timing = { seconds: (to - from) * CURVE_STEP };
  if (split.brakes) {
    timing.meters = 0;
    for (let i = Math.floor(from) + 1; i <= Math.floor(to); i++) timing.meters += (curve[i] / 3.6) * CURVE_STEP;
  }
  return timing;
}

/** Sekunden für den ersten Fuß. Läufe vor Version 1.6 haben den Wert nicht, dort hilft die Kurve. */
export function rolloutOf(run) {
  if (run.rollout !== undefined) return run.rollout;
  const { curve } = run;
  for (let i = 1, way = 0; i < curve.length; i++) {
    const step = ((curve[i] + curve[i - 1]) / 7.2) * CURVE_STEP;
    if (way + step >= ONE_FOOT) return (i - 1 + (ONE_FOOT - way) / step) * CURVE_STEP;
    way += step;
  }
  return 0;
}

export const usesRollout = (split, cfg) => !!cfg.rollout && split.from === 0 && !split.brakes;

function timingOf(run, split, cfg) {
  const timing = split.meters ? distanceTime(run, split.meters) : run.timings[split.key] ?? fromCurve(run, split);
  return timing && usesRollout(split, cfg) ? { ...timing, seconds: timing.seconds - rolloutOf(run) } : timing;
}
export const timingFor = timingOf;

/** Anfang und Ende dieses Abschnitts als Stellen in der Kurve. */
export function headlineSpan(run, cfg) {
  const { from, to, brakes: down, meters } = headline(run, cfg);
  if (meters) return [0, distanceTime(run, meters).seconds / CURVE_STEP];
  const start = from === 0 ? 0 : crossing(run, from) ?? 0;
  const stop = down && to === 0 ? run.curve.findIndex((v) => v < 1) : crossing(run, to);
  return [start, stop === null || stop < 0 ? run.curve.length - 1 : stop];
}

/** Zeiten und Wege in 10er-Schritten ab 0 als [Name, Sekunden, Meter], leer bei Läufen aus der Fahrt. Ohne 1-ft-Rollout. */
export function steps(run) {
  if (brakes(run) || run.curve[0] >= 3) return [];
  const list = [];
  for (let v = 10; fromUnit(v) <= run.topSpeed; v += 10) {
    const split = makeSplit(0, fromUnit(v));
    const timing = timingOf(run, split, {});
    if (timing) list.push([split.label, timing.seconds, wayOf(run, split, {})]);
  }
  return list;
}

/** Der Schritt am Ende des gewählten Abschnitts, etwa 0-100, sonst der letzte. list wie aus steps. */
export function topStep(run, cfg, list) {
  const { to, brakes: down, meters } = headline(run, cfg);
  const { label } = makeSplit(0, down || meters ? 0 : to);
  return list.find(([name]) => name === label) ?? list[list.length - 1];
}

/** Zeiten der letzten Fahrt für das Widget, das Ziel zuerst: { title, date, rows: [[Name, Wert, Bestwert]] }. */
export function lastTimes(runs, cfg) {
  const run = runs[0];
  if (!run) return { title: text('Letzte Fahrt'), date: text('Keine Fahrt vorhanden'), rows: [] };
  const good = counted(runs);
  const first = ([x]) => (x.key === cfg.main.key ? 0 : 1);
  const rows = [...timings(run, cfg)].sort((a, b) => first(a) - first(b))
    .map(([x, timing]) => [x.label, `${valueText(x, timing)} ${x.brakes ? 'm' : 's'}`, !run.demo && bestRun(x, good, cfg)?.time === run.time]);
  return { title: text(run.demo ? 'Demo' : 'Letzte Fahrt'), date: date(run), rows };
}

export const FOOT = 0.3048; // m
/** Zeit und Tempo an den üblichen Marken eines Dragstrips und an eigenen Strecken, als { name, seconds, kmh }. Nur, was der Lauf erreicht. Ohne 1-ft-Rollout. */
export function marksOf(run, cfg) {
  if (brakes(run) || run.curve[0] > 5) return [];
  const own = cfg.splits.filter((s) => s.meters).map((s) => [`${s.label}${/ m$/.test(s.label) ? '' : ` (${Math.round(s.meters)} m)`}`, s.meters]);
  const usual = [[60, '60 ft'], [330, '330 ft'], [660, text('⅛ Meile')], [1000, '1000 ft'], [1320, text('¼ Meile')]].map(([feet, name]) => [`${name} (${Math.round(feet * FOOT)} m)`, feet * FOOT]);
  const all = [...own, ...usual].sort((a, b) => a[1] - b[1]).filter(([, m], i, list) => !i || m - list[i - 1][1] > 0.5);
  return all.map(([name, meters]) => ({ name, meters, ...distanceTime(run, meters) })).filter((x) => x.seconds);
}

const measure = (split, t) => (split.brakes ? t.meters : t.seconds);
const valueText = (split, t) => (split.brakes ? decimal(t.meters, 1) : sec(t.seconds));

/** cfg.main, wenn der Lauf ihn enthält, sonst 0–100, sonst der größte gemessene Abschnitt. */
export function headline(run, cfg) {
  if (timingOf(run, cfg.main, cfg)) return cfg.main;
  if (run.timings['0-100']) return makeSplit(0, 100);
  return splitsOf(run).reduce((a, b) => (Math.abs(b.to - b.from) > Math.abs(a.to - a.from) ? b : a));
}

export const headlineValue = (run, cfg) => valueText(headline(run, cfg), timingOf(run, headline(run, cfg), cfg));
export const headlineUnit = (run, cfg) => (headline(run, cfg).brakes ? 'm' : 's');
/** Der zweite wichtige Wert als [Wert, Einheit]: der Weg zu einer Zeit, das erreichte Tempo zu einer Strecke, die Dauer zu einem Bremsweg. null, wenn unbekannt. */
export function headlineSide(run, cfg) {
  const split = headline(run, cfg);
  const timing = timingOf(run, split, cfg);
  if (split.meters) return [fine(timing.kmh), unitName()];
  if (split.brakes) return [sec(timing.seconds), 's'];
  const way = wayOf(run, split, cfg);
  return way === null ? null : [decimal(way, way < 100 ? 1 : 0), 'm'];
}
export const headlineText = (run, cfg) =>
  text('{x} in {y}', { x: headline(run, cfg).label, y: `${headlineValue(run, cfg)} ${headlineUnit(run, cfg)}` });

/**
 * Einstellungen für die Seite „Läufe“ und alles, was sich von dort öffnet. Dort zählt die eigene Auswahl und nicht das Ziel von „Messen“.
 * Bei „Min–Max“ (cfg.range = null) geht es um 0–100 oder den größten Abschnitt des Laufs.
 */
export const inRuns = (cfg) => ({ ...cfg, main: cfg.range ?? makeSplit(0, 100) });

/** Gefahrener Tempobereich, etwa „0–127“. */
export function reach(run) {
  const { curve } = run;
  const top = Math.max(...curve);
  if (brakes(run)) return `${shown(top)}-${shown(Math.min(...curve))}`;
  return `${shown(Math.min(...curve.slice(0, curve.indexOf(top) + 1)))}-${shown(top)}`;
}

/** Ob der Lauf in irgendeinem Abschnitt der beste ist. */
export const isBestAnywhere = (run, runs, cfg) => cfg.splits.some((main) => timingOf(run, main, cfg) && isBest(run, runs, { ...cfg, main }));

/** Alle aktuellen Abschnitte, die dieser Lauf enthält, als [split, timing]. */
export function timings(run, cfg) {
  const current = cfg.splits.map((s) => [s, timingOf(run, s, cfg)]).filter(([, t]) => t);
  return current.length ? current : splitsOf(run).map((s) => [s, timingOf(run, s, cfg)]);
}

const MAX_SLOPE = 0.01;
const MAX_GAP = 2.5; // s ohne GPS

/**
 * Warum ein Lauf nicht als Bestwert zählt, null bei gültigen Läufen, undefined ohne Angaben (vor Version 1.8).
 * Beim Beschleunigen hilft Gefälle, beim Bremsen Steigung. Es zählt nur, was auch mit der Messunsicherheit über der Grenze liegt.
 */
export function problem(run) {
  const { grade, gradeSigma, accuracy, gap: hole } = run.road ?? {};
  if (accuracy === undefined || accuracy === null) return undefined;
  if (hole > MAX_GAP) return text('GPS-Aussetzer von {x} s (max. {y} s)', { x: decimal(hole, 1), y: decimal(MAX_GAP, 1) });
  const [, most] = gpsLimits(run.gps);
  if (accuracy > most) return text('GPS-Abweichung ±{x} m (max. {y} m)', { x: Math.ceil(accuracy), y: most });
  if (grade !== null && (brakes(run) ? grade : -grade) - gradeSigma > MAX_SLOPE) return `${slopeText(grade)} (max. ${MAX_SLOPE * 100} %)`;
  return null;
}

/** Etwa „1,2 % Gefälle“. */
export const slopeText = (grade) => text(grade < 0 ? '{x} % Gefälle' : '{x} % Steigung', { x: decimal(Math.abs(grade) * 100, 1) });

/** Demos zählen nie gegen echte Läufe. Solange es nur Demos gibt, stehen deren Werte da. */
export function counted(runs) {
  const real = runs.filter((r) => !r.demo);
  return real.length ? real : runs;
}

/** Der beste Lauf in einem Abschnitt. */
export function bestRun(split, runs, cfg) {
  let found = null;
  for (const run of runs) {
    const t = !problem(run) && timingOf(run, split, cfg);
    if (t && (!found || measure(split, t) < measure(split, timingOf(found, split, cfg)))) found = run;
  }
  return found;
}

/** Der beste andere Lauf mit demselben Auto im selben Abschnitt. */
export function best(run, runs, cfg) {
  return bestRun(headline(run, cfg), runs.filter((r) => r.time !== run.time && !r.demo === !run.demo && ownerOf(r) === ownerOf(run)), cfg);
}

/** Unterschied zum besten anderen Lauf. Negativ heißt besser, null heißt kein Vergleich. */
export function gap(run, runs, cfg) {
  const other = best(run, runs, cfg);
  if (!other) return null;
  const split = headline(run, cfg);
  return measure(split, timingOf(run, split, cfg)) - measure(split, timingOf(other, split, cfg));
}

export function comparison(run, runs, cfg) {
  const reason = problem(run);
  if (reason) return text('Nicht gewertet: {x}', { x: reason });
  const g = gap(run, runs, cfg);
  if (g === null) return null;
  const amount = headline(run, cfg).brakes
    ? `${decimal(Math.abs(g), 1)} m` : `${sec(Math.abs(g))} s`;
  // Ist der Unterschied kleiner als die Anzeige, steht keine Null da
  if (!/[1-9]/.test(amount)) return text(g < 0 ? 'Neuer Bestwert' : 'Identisch mit Bestwert');
  return g < 0 ? text('Neuer Bestwert – {x} besser', { x: amount }) : text('{x} über Bestwert', { x: amount });
}

export function summary(run, cfg) {
  const main = headline(run, cfg);
  const parts = main.brakes ? [`${sec(timingOf(run, main, cfg).seconds)} s`] : [];
  for (const [s, t] of timings(run, cfg)) {
    if (s.key !== main.key) parts.push(`${s.label}: ${valueText(s, t)} ${s.brakes ? 'm' : 's'}`);
  }
  return parts.join('  ');
}

/** Ergebnis zum Vorlesen, dazu, ob es ein neuer Bestwert ist. */
export function spoken(run, runs, cfg) {
  const news = problem(run) ? `. ${text('Nicht als Bestwert gewertet.')}` : (gap(run, runs, cfg) ?? 0) < 0 ? `. ${text('Neuer Bestwert.')}` : '';
  return spokenResult(run, cfg) + news;
}

/** Etwa „0 auf 100 in 3,31 Sekunden“ */
export function spokenResult(run, cfg) {
  const s = headline(run, cfg);
  const values = { x: shown(s.from), y: shown(s.to), z: headlineValue(run, cfg) };
  if (s.meters) return text('{x} in {z} Sekunden mit {y}', { x: s.label.replace('¼ Meile', 'Viertelmeile').replace('⅛ Meile', 'Achtelmeile').replace(/ m$/, text(' Meter')).replace(/ ft$/, text(' Fuß')), y: headlineSide(run, cfg).join(' '), z: values.z });
  return text(s.brakes ? '{x} auf {y} in {z} Metern' : '{x} auf {y} in {z} Sekunden', values);
}

/** Höchste Werte über alle Läufe: Tempo in km/h, Beschleunigung und Verzögerung in g. */
export function peaks(runs) {
  let gas = 0;
  let brake = 0;
  for (const { curve } of runs) {
    // Über 0,6 s gemittelt, damit einzelne Ausreißer nicht zählen
    for (let i = 6; i < curve.length; i++) {
      const g = (curve[i] - curve[i - 6]) / 3.6 / (6 * CURVE_STEP) / 9.81;
      gas = Math.max(gas, g);
      brake = Math.max(brake, -g);
    }
  }
  return { speed: Math.max(0, ...runs.map((r) => r.topSpeed)), gas, brake };
}

/** Strecke für einen Abschnitt in m, null, wenn der Lauf ihn nicht enthält. */
export function wayOf(run, split, cfg) {
  const timing = timingFor(run, split, cfg);
  if (!timing) return null;
  if (split.brakes) return timing.meters;
  if (split.meters) return split.meters;
  const at = (kmh) => (kmh === 0 ? 0 : crossing(run, kmh));
  const [a, b] = [at(split.from), at(split.to)];
  if (a === null || b === null) return null;
  let meters = 0;
  // Trapeze über die Kurve, mit angebrochenen Schritten am Rand
  for (let i = Math.floor(a); i < b; i++) {
    const [from, to] = [Math.max(a, i), Math.min(b, i + 1)];
    const v = (x) => run.curve[i] + ((run.curve[i + 1] ?? run.curve[i]) - run.curve[i]) * (x - i);
    meters += ((v(from) + v(to)) / 7.2) * (to - from) * CURVE_STEP;
  }
  return meters;
}

/** Höchstes Drehmoment und höchste Leistung eines Laufs ohne und mit Reibung: { net, gross }, je { torque, power }. ccm = Hubraum */
export function enginePeaks({ obd, net: own }, ccm) {
  const found = { net: {}, gross: {} };
  for (const key of ['torque', 'power']) {
    for (const [t, v] of obd?.[key] ?? []) {
      const rpm = ccm && obd.rpm?.length ? valueAt(obd.rpm, t) : null;
      const loss = rpm ? (frictionOf(ccm, rpm) * (key === 'power' ? rpm / 7023.5 : 1)) : 0;
      const both = own ? [v, v + loss] : [Math.max(0, v - loss), v];
      found.net[key] = Math.max(found.net[key] ?? 0, both[0]);
      if (loss) found.gross[key] = Math.max(found.gross[key] ?? 0, both[1]);
    }
  }
  return found;
}

/** Höchstwerte aus Läufen und Fahrten. Läufe von vor 1.11 kennen keine Querkraft. cfg kennt die heutigen Werte der Autos. */
export function maximaOf(runs, drives, cfg) {
  const ccm = (x) => (cfg ? carOf(x, cfg) : x.car)?.ccm;
  const max = { ...peaks(runs), side: 0, left: 0, right: 0, obd: {}, low: {}, gross: {} };
  for (const run of runs) for (const [key, v] of Object.entries({ side: run.side ?? 0, ...sidesOfRun(run) })) max[key] = Math.max(max[key], v);
  const engines = [...runs.map((r) => enginePeaks(r, ccm(r))), ...drives.map((d) => splitMax(d.max, ccm(d), cfg?.netTorque)).map(({ obd = {}, gross = {} }) => ({ net: { torque: obd.torque, power: obd.power }, gross }))];
  for (const { max: m } of drives) for (const key of ['speed', 'gas', 'brake', 'side', 'left', 'right']) max[key] = Math.max(max[key], m[key] ?? 0);
  for (const obd of [...runs.map(obdPeaks), ...drives.map((d) => d.max.obd ?? {})]) {
    for (const [key, v] of Object.entries(obd)) if (key !== 'torque' && key !== 'power') max.obd[key] = Math.max(max.obd[key] ?? -Infinity, v);
  }
  for (const { net, gross } of engines) {
    for (const [key, v] of Object.entries(net)) if (v !== undefined) max.obd[key] = Math.max(max.obd[key] ?? 0, v);
    for (const [key, v] of Object.entries(gross)) max.gross[key] = Math.max(max.gross[key] ?? 0, v);
  }
  max.obd = Object.fromEntries(Object.keys(VALUES).filter((key) => max.obd[key] !== undefined).map((key) => [key, max.obd[key]]));
  for (const low of [...runs.map(obdLows), ...drives.map((d) => d.max.low ?? {})]) {
    for (const [key, v] of Object.entries(low)) max.low[key] = Math.min(max.low[key] ?? Infinity, v);
  }
  return max;
}

/** Höchste Fahrzeugdaten eines Laufs als { rpm: 6800, … }. */
export const obdPeaks = ({ obd }) => Object.fromEntries(Object.entries(obd ?? {}).map(([key, rows]) => [key, rows.reduce((a, [, v]) => Math.max(a, v), -Infinity)]));

/** Die niedrigsten, soweit sie etwas aussagen, siehe LOW_VALUES. */
const obdLows = ({ obd }) => Object.fromEntries(Object.entries(obd ?? {}).filter(([key]) => LOW_VALUES.includes(key)).map(([key, rows]) => [key, rows.reduce((a, [, v]) => Math.min(a, v), Infinity)]));

/** Viertelmeile aus dem Stand: { seconds, kmh }, null, wenn der Lauf kürzer ist. */
export function quarterOf(run, cfg) {
  const found = brakes(run) ? null : distanceTime(run);
  return found && cfg.rollout ? { ...found, seconds: found.seconds - rolloutOf(run) } : found;
}

/** Bester Wert je Abschnitt als [split, timing]. */
export function bestValues(runs, cfg) {
  return cfg.splits.map((s) => [s, bestRun(s, runs, cfg)]).filter(([, r]) => r).map(([s, r]) => [s, timingOf(r, s, cfg)]);
}

export function isBest(run, runs, cfg) {
  return !problem(run) && (gap(run, runs, cfg) ?? -1) < 0;
}

/** Läufe nach Tagen, neueste zuerst, als [Tag, Läufe]. */
export function byDay(runs, now = new Date()) {
  const start = (d) => new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime();
  const days = new Map();
  for (const run of runs) {
    const d = new Date(run.time);
    const ago = Math.round((start(now) - start(d)) / 86400000);
    const name = ago === 0 ? text('Heute') : ago === 1 ? text('Gestern') : longDate(d);
    days.set(name, [...(days.get(name) ?? []), run]);
  }
  return [...days];
}

export function clock(run) {
  const d = new Date(run.time);
  return `${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

/** Höchstens 24 Punkte für die kleine Kurve im Auto, damit die Live-Aktivität klein bleibt. */
export function thin(curve, count = 24) {
  if (curve.length <= count) return curve.map(Math.round);
  return Array.from({ length: count }, (_, i) => Math.round(curve[Math.round((i * (curve.length - 1)) / (count - 1))]));
}

/** Marken und Vergleichskurve für die Zeichnung. */
export function curveMarks(run, runs, cfg) {
  const s = headline(run, cfg);
  const start = (r) => (s.from === 0 ? 0 : crossing(r, s.from) ?? 0);
  const other = best(run, runs, cfg);
  return {
    dots: s.meters ? [headlineSpan(run, cfg)[1]] : [s.from, s.to].filter((v) => v > 0).map((v) => crossing(run, v)).filter((v) => v !== null),
    other, otherStart: other ? start(other) : 0, ghost: other?.curve ?? [],
    shift: other ? start(run) - start(other) : 0,
  };
}

export function date(run) {
  const full = `${shortDate(new Date(run.time))}, ${clock(run)}`;
  return run.demo ? `${text('Demo')}, ${full}` : full;
}

/** Datum und Uhrzeit ohne Zusatz, für Kacheln */
export const moment = (run) => `${shortDate(new Date(run.time))}, ${clock(run)}`;

/** Eigene Bezeichnung einer Fahrt oder Aufzeichnung, leer ohne. Bis 1.28.3 gab es sie nur bei Favoriten. */
export const nameOf = (entry) => entry.name || entry.fav?.name || '';

export function fileName(run) {
  const d = new Date(run.time);
  const day = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
  return `nullhundert_${day}_${pad(d.getHours())}-${pad(d.getMinutes())}-${pad(d.getSeconds())}.csv`;
}

// --- CSV, lesbar mit pandas.read_csv(datei, comment="#") ---

const n = (v) => v.toFixed(4);
const opt = (v) => (v === undefined ? '' : n(v));

function csvHeader(run) {
  const lines = [`# Nullhundert, ${date(run)}`];
  for (const s of splitsOf(run)) {
    const t = run.timings[s.key];
    lines.push(`# ${s.key} km/h: ${n(t.seconds)} s, sigma ${n(t.sigma)} s${t.meters === undefined ? '' : `, ${n(t.meters)} m`}`);
  }
  if (run.car) {
    const { kw, kg } = current(run.car);
    lines.push(`# car: ${carName(run.car)}${run.car.mod ? ', modified' : ''}, ${kw ? Math.round(kw) : '?'} kW, ${kg ?? '?'} kg`);
  }
  if (run.rollout !== undefined) lines.push(`# 1 ft rollout: ${n(run.rollout)} s, not subtracted`);
  return lines;
}

/**
 * Jede Zeile ist ein Messwert, t in Sekunden seit Beginn der Aufzeichnung.
 * alt_m ist beim GPS die Höhe über dem Meer, beim Barometer (air) die Änderung seit dem Start der Messung.
 */
export function rawCsv(run, { samples, fixes, air }) {
  const begin = Math.min(samples[0]?.t ?? Infinity, fixes[0]?.t ?? Infinity);
  const rows = [
    ...samples.map((s) => [s.t, `imu,${n(s.t - begin)},${n(s.x)},${n(s.y)},${n(s.z)},,,,,`]),
    ...fixes.map((f) => [f.t, `gps,${n(f.t - begin)},,,,${n(f.speed)},${n(f.sigma)},,${opt(f.altitude)},${opt(f.altitudeSigma)}`]),
    ...air.map((a) => [a.t, `air,${n(a.t - begin)},,,,,,${n(a.pressure)},${opt(a.altitude)},`]),
  ].sort((a, b) => a[0] - b[0]);
  return [...csvHeader(run), 'type,t_s,ax_ms2,ay_ms2,az_ms2,speed_ms,speed_sigma_ms,pressure_hpa,alt_m,alt_sigma_m', ...rows.map((r) => r[1]), ''].join('\n');
}

/** Ohne Rohdaten gibt es nur die berechnete Kurve. */
export function curveCsv(run) {
  return [...csvHeader(run), 't_s,speed_kmh', ...run.curve.map((v, i) => `${n(i * CURVE_STEP)},${n(v)}`), ''].join('\n');
}
