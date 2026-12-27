// Auswertung und Texte zu gespeicherten Läufen, gleich wie Runs.kt und CsvExport.kt in der Android-App.
// cfg = { splits, main }: gewünschte Abschnitte und Hauptwert.
import { CURVE_STEP, makeSplit } from './messung';

export const sec = (v) => v.toFixed(2).replace('.', ',');
const pad = (n) => String(n).padStart(2, '0');
export const parseSplit = (key) => makeSplit(...key.split('-').map(Number));
const splitsOf = (run) => Object.keys(run.timings).map(parseSplit);
const brakes = (run) => splitsOf(run).some((s) => s.brakes);

export function sortSplits(list) {
  const rank = (s) => (s.brakes ? 1e6 : 0) + s.from * 1000 + s.to;
  return [...new Map(list.map((s) => [s.key, s])).values()].sort((a, b) => rank(a) - rank(b));
}

/** Stelle in der Kurve, an der das Tempo erreicht wird. */
function crossing(run, kmh) {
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

const timingOf = (run, split) => run.timings[split.key] ?? fromCurve(run, split);
const measure = (split, t) => (split.brakes ? t.meters : t.seconds);
const valueText = (split, t) => (split.brakes ? t.meters.toFixed(1).replace('.', ',') : sec(t.seconds));

/** Der Hauptwert, wenn der Lauf ihn enthält, sonst 0–100, sonst der größte gemessene Abschnitt. */
export function headline(run, cfg) {
  if (timingOf(run, cfg.main)) return cfg.main;
  if (run.timings['0-100']) return makeSplit(0, 100);
  return splitsOf(run).reduce((a, b) => (Math.abs(b.to - b.from) > Math.abs(a.to - a.from) ? b : a));
}

export const headlineValue = (run, cfg) => valueText(headline(run, cfg), timingOf(run, headline(run, cfg)));
export const headlineUnit = (run, cfg) => (headline(run, cfg).brakes ? 'm' : 's');
export const headlineText = (run, cfg) =>
  `${headline(run, cfg).label} in ${headlineValue(run, cfg)} ${headlineUnit(run, cfg)}`;

/** Alle aktuellen Abschnitte, die dieser Lauf enthält, als [split, timing]. */
export function timings(run, cfg) {
  const current = cfg.splits.map((s) => [s, timingOf(run, s)]).filter(([, t]) => t);
  return current.length ? current : splitsOf(run).map((s) => [s, run.timings[s.key]]);
}

/** Der beste Lauf in einem Abschnitt. Demos zählen nicht. */
export function bestRun(split, runs) {
  let found = null;
  for (const run of runs) {
    const t = !run.demo && timingOf(run, split);
    if (t && (!found || measure(split, t) < measure(split, timingOf(found, split)))) found = run;
  }
  return found;
}

/** Der beste andere Lauf im selben Abschnitt. */
export function best(run, runs, cfg) {
  return run.demo ? null : bestRun(headline(run, cfg), runs.filter((r) => r.time !== run.time));
}

/** Unterschied zum besten anderen Lauf. Negativ heißt besser, null heißt kein Vergleich. */
export function gap(run, runs, cfg) {
  const other = best(run, runs, cfg);
  if (!other) return null;
  const split = headline(run, cfg);
  return measure(split, timingOf(run, split)) - measure(split, timingOf(other, split));
}

export function comparison(run, runs, cfg) {
  const g = gap(run, runs, cfg);
  if (g === null) return null;
  const amount = headline(run, cfg).brakes
    ? `${Math.abs(g).toFixed(1).replace('.', ',')} m` : `${sec(Math.abs(g))} s`;
  return g < 0 ? `Neuer Bestwert, ${amount} besser` : `${amount} hinter deinem Bestwert`;
}

export function summary(run, cfg) {
  const main = headline(run, cfg);
  const parts = main.brakes ? [`${sec(timingOf(run, main).seconds)} s`] : [];
  for (const [s, t] of timings(run, cfg)) {
    if (s.key !== main.key) parts.push(`${s.label}: ${valueText(s, t)} ${s.brakes ? 'm' : 's'}`);
  }
  return parts.join('  ');
}

export function spoken(run, runs, cfg) {
  const s = headline(run, cfg);
  const news = (gap(run, runs, cfg) ?? 0) < 0 ? '. Neuer Bestwert.' : '';
  return `${s.from} auf ${s.to} in ${headlineValue(run, cfg)} ${s.brakes ? 'Metern' : 'Sekunden'}${news}`;
}

/** Bester Wert je Abschnitt als [split, timing]. */
export function bestValues(runs, cfg) {
  return cfg.splits.map((s) => [s, bestRun(s, runs)]).filter(([, r]) => r).map(([s, r]) => [s, timingOf(r, s)]);
}

export function isBest(run, runs, cfg) {
  return !run.demo && (gap(run, runs, cfg) ?? -1) < 0;
}

/** Läufe nach Tagen, neueste zuerst, als [Tag, Läufe]. */
export function byDay(runs, now = new Date()) {
  const start = (d) => new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime();
  const days = new Map();
  for (const run of runs) {
    const d = new Date(run.time);
    const ago = Math.round((start(now) - start(d)) / 86400000);
    const name = ago === 0 ? 'Heute' : ago === 1 ? 'Gestern'
      : `${['So', 'Mo', 'Di', 'Mi', 'Do', 'Fr', 'Sa'][d.getDay()]}, ${pad(d.getDate())}.${pad(d.getMonth() + 1)}.${d.getFullYear()}`;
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
    dots: [s.from, s.to].filter((v) => v > 0).map((v) => crossing(run, v)).filter((v) => v !== null),
    ghost: other?.curve ?? [],
    shift: other ? start(run) - start(other) : 0,
  };
}

export function date(run) {
  const d = new Date(run.time);
  const text = `${pad(d.getDate())}.${pad(d.getMonth() + 1)}.${pad(d.getFullYear() % 100)}, ${pad(d.getHours())}:${pad(d.getMinutes())}`;
  return run.demo ? `Demo, ${text}` : text;
}

export function fileName(run) {
  const d = new Date(run.time);
  const day = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
  return `nullhundert_${day}_${pad(d.getHours())}-${pad(d.getMinutes())}-${pad(d.getSeconds())}.csv`;
}

// --- CSV, lesbar mit pandas.read_csv(datei, comment="#") ---

const n = (v) => v.toFixed(4);

function csvHeader(run) {
  const lines = [`# Nullhundert, ${date(run)}`];
  for (const s of splitsOf(run)) {
    const t = run.timings[s.key];
    lines.push(`# ${s.key} km/h: ${n(t.seconds)} s, sigma ${n(t.sigma)} s${t.meters === undefined ? '' : `, ${n(t.meters)} m`}`);
  }
  return lines;
}

/** Jede Zeile ist ein Messwert, t in Sekunden seit Beginn der Aufzeichnung. */
export function rawCsv(run, { samples, fixes }) {
  const begin = Math.min(samples[0]?.t ?? Infinity, fixes[0]?.t ?? Infinity);
  const rows = [
    ...samples.map((s) => [s.t, `imu,${n(s.t - begin)},${n(s.x)},${n(s.y)},${n(s.z)},,`]),
    ...fixes.map((f) => [f.t, `gps,${n(f.t - begin)},,,,${n(f.speed)},${n(f.sigma)}`]),
  ].sort((a, b) => a[0] - b[0]);
  return [...csvHeader(run), 'type,t_s,ax_ms2,ay_ms2,az_ms2,speed_ms,speed_sigma_ms', ...rows.map((r) => r[1]), ''].join('\n');
}

/** Ohne Rohdaten gibt es nur die berechnete Kurve. */
export function curveCsv(run) {
  return [...csvHeader(run), 't_s,speed_kmh', ...run.curve.map((v, i) => `${n(i * CURVE_STEP)},${n(v)}`), ''].join('\n');
}
