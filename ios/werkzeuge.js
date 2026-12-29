// Rechnungen für die Werkzeuge unter „Analyse“, gleich wie Tools.kt in der Android-App.
import { EFFICIENCY, ANY_DRIVE, ELECTRIC_BONUS } from './leistung';
import { crossing, headline, timingFor } from './laeufe';

const G = 9.81;
const ROTATING = 1.1; // Räder und Motor drehen mit, das wirkt wie etwa 10 % mehr Masse
const BIN = 10; // km/h

/**
 * Korrigierte Zeit: Steigung g·s bremst jede Stelle um denselben Betrag. Wo das Auto langsamer beschleunigt, macht das mehr aus,
 * darum rechnet die App in Schritten von etwa 10 km/h. bins = [[Tempozuwachs in m/s, Sekunden], …]. Liefert den Faktor auf die Zeit.
 */
function levelFactor(bins, grade) {
  let before = 0;
  let after = 0;
  for (const [dv, dt] of bins) {
    const a = dv / dt + (G * grade) / ROTATING;
    if (a < 0.05) return null; // auf ebener Strecke käme das Auto nicht mehr voran
    before += dt;
    after += dv / a;
  }
  return before ? after / before : null;
}

const edges = (from, to) => {
  const n = Math.max(1, Math.ceil((to - from) / BIN));
  return Array.from({ length: n + 1 }, (_, i) => from + ((to - from) * i) / n);
};

/** Zeit eines Laufs, auf 0 % Steigung umgerechnet: { seconds, sigma }, null ohne bekannte Steigung oder beim Bremsen. */
export function levelTime(run, cfg) {
  const { grade = null, gradeSigma } = run.road ?? {};
  const split = headline(run, cfg);
  if (grade === null || split.brakes || split.meters) return null;
  const speeds = edges(split.from, split.to);
  const at = speeds.map((v) => (v === 0 ? 0 : crossing(run, v)));
  if (at.some((x) => x === null)) return null;
  const bins = speeds.slice(1).map((v, i) => [(v - speeds[i]) / 3.6, Math.max(0.001, at[i + 1] - at[i]) * 0.1]);
  const [factor, low, high] = [0, -gradeSigma, gradeSigma].map((by) => levelFactor(bins, grade + by));
  if (factor === null || low === null || high === null) return null;
  const { seconds } = timingFor(run, split, cfg);
  return { seconds: seconds * factor, sigma: (seconds * Math.abs(high - low)) / 2 };
}

/** Dasselbe für eine eingetippte Zeit. Ohne Kurve gilt ein üblicher Verlauf: gleich starker Zug bis 50 km/h, darüber gleiche Leistung. */
export function levelInput({ from, to, seconds, grade }) {
  const speeds = edges(from, to);
  const parts = speeds.slice(1).map((v, i) => [(v - speeds[i]) / 3.6, (v - speeds[i]) * Math.max(50, (v + speeds[i]) / 2)]);
  const all = parts.reduce((s, [, w]) => s + w, 0);
  const factor = levelFactor(parts.map(([dv, w]) => [dv, (seconds * w) / all]), grade);
  return factor === null ? null : seconds * factor;
}

// --- Leistung aus einer Zeit ---

// An 27 Autos mit bekannten Zeiten geeicht: Aus 100–200 stimmt die Leistung auf etwa 4 %, aus 0–100 auf etwa 12 %.
const USABLE = 0.94; // so viel der Spitzenleistung ist im Mittel über die Gänge da
const GRIP = { F: 0.6, R: 0.94, A: 1.18 };
const ANY_GRIP = 0.9;
const LAUNCH = 0.6; // s für Anfahren und Schalten
const RANGE = 1.5; // wie in leistung.js
const [LOW, HIGH] = [5, 2000]; // kW

/** Zeit von from auf to in s für ein Auto mit dieser Leistung. kg = fahrbereit mit Fahrer. */
function timeWith(kw, { kg, drive, electric, from, to }) {
  const eta = (EFFICIENCY[drive] ?? ANY_DRIVE)[0] + (electric ? ELECTRIC_BONUS : 0);
  const pull = kw * 1000 * eta * USABLE;
  const grip = (GRIP[drive] ?? ANY_GRIP) * G;
  let v = from / 3.6;
  let t = from === 0 ? LAUNCH : 0;
  while (v < to / 3.6) {
    const drag = 0.5 * 1.225 * 0.704 * v * v + kg * G * (0.009 + (0.0015 * v) / 27.8);
    const a = Math.min(grip, (pull / Math.max(v, 1) - drag) / (kg * (1.04 + 0.1 * Math.exp(-v / 9))));
    if (a < 0.02 || t > 300) return Infinity;
    v += a * 0.01;
    t += 0.01;
  }
  return t;
}

/** Leistung in kW mit Bereich: { kw, low, high }, null, wenn die Zeit für kein Auto passt. drive darf fehlen. */
export function powerFromTime(input) {
  const { from, drive, seconds } = input;
  if (timeWith(HIGH, input) > seconds || timeWith(LOW, input) < seconds) return null;
  let [low, high] = [LOW, HIGH];
  for (let i = 0; i < 24; i++) {
    const middle = (low + high) / 2;
    if (timeWith(middle, input) > seconds) low = middle; else high = middle;
  }
  const kw = (low + high) / 2;
  const method = from >= 80 ? 0.05 : from > 0 ? 0.08 : 0.13;
  const spread = RANGE * Math.hypot(method, drive ? 0 : from > 0 ? 0.03 : 0.08);
  return { kw, low: kw * (1 - spread), high: kw * (1 + spread) };
}
