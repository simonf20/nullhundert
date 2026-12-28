// Höchstwerte je Profil für die Seite „Tempo“, gleich wie Maxima.kt in der Android-App.
// max = { speed in km/h, gas, brake, side in g, obd: { rpm, … } }. Alles außer obd kommt vom GPS. Der Sensor würde auch zählen, wenn jemand das Handy bewegt.
const G = 9.81;
const MAX_SIGMA = 0.8; // m/s, ungenauere Werte zählen nicht
const MAX_G = 2.5; // mehr schafft kein Straßenauto, dann war es ein Messfehler

export const NO_MAX = { speed: 0, gas: 0, brake: 0, side: 0 };

/** Nimmt die Werte aus zwei aufeinanderfolgenden GPS-Meldungen auf. Ohne neuen Höchstwert kommt dasselbe Objekt zurück. */
export function raise(max, before, fix) {
  if (!before) return max;
  const seconds = fix.t - before.t;
  if (seconds < 0.5 || seconds > 1.6 || fix.sigma > MAX_SIGMA || before.sigma > MAX_SIGMA) return max;
  const along = (fix.speed - before.speed) / seconds / G;
  let side = 0;
  const mean = (fix.speed + before.speed) / 2;
  if (mean > 5 && fix.course !== undefined && before.course !== undefined) {
    const turn = ((fix.course - before.course + 540) % 360) - 180;
    side = (Math.abs(mean * turn) * Math.PI) / 180 / seconds / G;
  }
  if (Math.abs(along) > MAX_G || side > MAX_G) return max;
  // Der kleinere von beiden, damit ein einzelner Ausreißer nicht zählt
  return merge(max, { speed: Math.min(fix.speed, before.speed) * 3.6, gas: along, brake: -along, side });
}

export function merge(max, other) {
  const next = {};
  for (const key of Object.keys(NO_MAX)) next[key] = Math.max(max[key], other[key] ?? 0);
  return Object.keys(next).some((key) => next[key] > max[key]) ? { ...max, ...next } : max;
}

/** Nimmt Fahrzeugdaten auf, etwa { rpm: 3000 }. */
export function raiseObd(max, values) {
  const higher = Object.entries(values).filter(([key, v]) => !(max.obd?.[key] >= v));
  return higher.length ? { ...max, obd: { ...max.obd, ...Object.fromEntries(higher) } } : max;
}
