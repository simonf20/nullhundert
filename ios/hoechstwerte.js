// Höchstwerte je Profil für die Seite „Tempo“, gleich wie Maxima.kt in der Android-App.
// max = { speed in km/h, gas, brake, side in g, obd: { rpm, … }, low: { volt, … } mit den niedrigsten }, side aufgeteilt in left und right: in der Links- und Rechtskurve. Alles außer obd kommt vom GPS. Der Sensor würde auch zählen, wenn jemand das Handy bewegt.
import { wholeSeconds } from './messung';

const G = 9.81;
const MAX_SIGMA = 0.8; // m/s, ungenauere Werte zählen nicht
const MAX_G = 2.5; // mehr schafft kein Straßenauto, dann war es ein Messfehler

export const NO_MAX = { speed: 0, gas: 0, brake: 0, side: 0, left: 0, right: 0 };

/** Nimmt die Werte aus zwei aufeinanderfolgenden GPS-Meldungen auf. Ohne neuen Höchstwert kommt dasselbe Objekt zurück. */
export function raise(max, before, fix) {
  if (!before) return max;
  const seconds = fix.t - before.t;
  if (seconds < 0.5 || seconds > 1.6 || fix.sigma > MAX_SIGMA || before.sigma > MAX_SIGMA) return max;
  const along = (fix.speed - before.speed) / seconds / G;
  let across = 0; // nach rechts positiv
  const mean = (fix.speed + before.speed) / 2;
  if (mean > 5 && fix.course !== undefined && before.course !== undefined) {
    const turn = ((fix.course - before.course + 540) % 360) - 180;
    across = (mean * turn * Math.PI) / 180 / seconds / G;
  }
  const side = Math.abs(across);
  if (Math.abs(along) > MAX_G || side > MAX_G) return max;
  // Der kleinere von beiden, damit ein einzelner Ausreißer nicht zählt
  return merge(max, { speed: Math.min(fix.speed, before.speed) * 3.6, gas: along, brake: -along, side, left: -across, right: across });
}

export function merge(max, other) {
  const next = {};
  for (const key of Object.keys(NO_MAX)) next[key] = Math.max(max[key] ?? 0, other[key] ?? 0); // left und right fehlen vor 1.12
  return Object.keys(next).some((key) => next[key] > (max[key] ?? 0)) ? { ...max, ...next } : max;
}

/** Nimmt Fahrzeugdaten auf, etwa { rpm: 3000 }, und die niedrigsten, etwa { volt: 11.9 }. gross = Drehmoment und Leistung mit der Reibung im Motor */
export function raiseObd(max, values, least = {}, gross = {}) {
  const more = Object.entries(gross).filter(([key, v]) => !(max.gross?.[key] >= v));
  if (more.length) return raiseObd({ ...max, gross: { ...max.gross, ...Object.fromEntries(more) } }, values, least);
  const lower = Object.entries(least).filter(([key, v]) => !(max.low?.[key] <= v));
  if (lower.length) return raiseObd({ ...max, low: { ...max.low, ...Object.fromEntries(lower) } }, values);
  const higher = Object.entries(values).filter(([key, v]) => !(max.obd?.[key] >= v));
  return higher.length ? { ...max, obd: { ...max.obd, ...Object.fromEntries(higher) } } : max;
}

/** Höchste Querbeschleunigung eines Laufs, auch getrennt nach Links- und Rechtskurve: { side, left, right } */
export function sidesOf(fixes) {
  const [{ side, left, right }] = wholeSeconds(fixes).reduce(([max, before], fix) => [raise(max, before, fix), fix], [NO_MAX, null]);
  return { side, left, right };
}
