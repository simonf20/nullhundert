// Alles, was sich zu einem Lauf über die Zeit zeigen lässt: Tempo, G-Kraft, Höhe, Strecke und Ort.
import { CURVE_STEP, FINE_STEP, wholeSeconds } from './messung';

const G = 9.81;

/** Höhe und Weg eines Laufs, Zeiten ab dem Anfang der Kurve. Jeweils ein Wert pro Sekunde, leer ohne Daten. */
export function pathOf({ fixes: every, air }, begin, count) {
  const fixes = wholeSeconds(every);
  const end = (count - 1) * CURVE_STEP;
  const inside = (list) => {
    const rel = list.map(([t, ...rest]) => [Math.round((t - begin) * 100) / 100, ...rest]);
    // Je ein Wert davor und danach, damit sich die Ränder ausrechnen lassen
    return rel.filter(([t], i) => (rel[i + 1]?.[0] ?? t) >= 0 && (rel[i - 1]?.[0] ?? t) <= end);
  };
  const fromAir = air.filter((a) => a.altitude !== undefined).map((a) => [a.t, a.altitude]);
  const fromGps = fixes.filter((f) => f.altitude !== undefined && f.altitudeSigma < 8).map((f) => [f.t, f.altitude]);
  const heights = inside(fromAir.length >= 4 ? fromAir : fromGps).map(([t, h]) => [t, Math.round(h * 100) / 100]);
  const track = inside(fixes.filter((f) => f.lat !== undefined).map((f) => [f.t, f.lat, f.lon]))
    .map(([t, lat, lon]) => [t, Math.round(lat * 1e6) / 1e6, Math.round(lon * 1e6) / 1e6]);
  return { heights: heights.length > 1 ? heights : undefined, track: track.length > 1 ? track : undefined };
}

function interpolate(points, t) {
  const i = points.findIndex((p) => p[0] >= t);
  if (i < 0) return points[points.length - 1][1];
  if (i === 0) return points[0][1];
  const [[t0, a], [t1, b]] = [points[i - 1], points[i]];
  return a + ((b - a) * (t - t0)) / (t1 - t0);
}

/** Werte einer Reihe [[t, v], …] an count Stellen im Abstand step. */
function resample(points, count, step) {
  const list = [];
  let i = 1;
  for (let n = 0; n < count; n++) {
    const t = n * step;
    while (i < points.length - 1 && points[i][0] < t) i++;
    if (points.length < 2 || t <= points[0][0]) list.push(points[0][1]);
    else if (t >= points[i][0]) list.push(points[i][1]);
    else {
      const [[t0, a], [t1, b]] = [points[i - 1], points[i]];
      list.push(a + ((b - a) * (t - t0)) / (t1 - t0));
    }
  }
  return list;
}

/** Wie oft pro Sekunde der OBD-Adapter Werte geliefert hat, gemessen an der Drehzahl. null ohne genügend Werte. */
export function obdRate(run) {
  const gaps = (run.obd?.rpm ?? []).slice(1).map(([t], i) => t - run.obd.rpm[i][0]).filter((x) => x > 0).sort((a, b) => a - b);
  return gaps.length < 5 ? null : 1 / gaps[Math.floor(gaps.length / 2)];
}
/** Abstand der Werte in den Diagrammen. Fahrten seit 1.18 haben dafür eine feinere Kurve. */
export const stepOf = (run) => (run.fine ? FINE_STEP : CURVE_STEP);
/** Rechnet eine Stelle der Kurve in eine der Diagramme um. */
export const finer = (run, at) => (at * CURVE_STEP) / stepOf(run);

/**
 * Werte im Raster der Kurve oder mit detail im feineren der Diagramme: speed in km/h, g, height und way in m. zero ist die Stelle der Kurve,
 * an der der Abschnitt beginnt, dort sind Höhe und Strecke 0. height ist null ohne Höhendaten.
 */
export function channels(run, zero = 0, detail = false) {
  const { heights, obd } = run;
  const speed = (detail && run.fine) || run.curve;
  const step = detail ? stepOf(run) : CURVE_STEP;
  const last = speed.length - 1;
  const half = Math.round((step < CURVE_STEP ? 0.12 : 0.3) / step); // Fenster für die Beschleunigung
  const g = speed.map((_, i) => {
    const a = Math.max(0, i - half);
    const b = Math.min(last, i + half);
    return b > a ? (speed[b] - speed[a]) / 3.6 / ((b - a) * step) / G : 0;
  });
  const way = [0];
  for (let i = 1; i <= last; i++) way.push(way[i - 1] + ((speed[i] + speed[i - 1]) / 7.2) * step);
  const from = Math.min(last, Math.round((zero * CURVE_STEP) / step));
  const level = heights && interpolate(heights, from * step);
  return {
    step, speed, g, way: way.map((w) => w - way[from]),
    // Fahrzeugdaten kommen mehrmals pro Sekunde und werden aufs Raster gebracht
    obd: Object.fromEntries(Object.entries(obd ?? {}).map(([key, list]) => [key, resample(list, speed.length, step)])),
    height: heights ? resample(heights, speed.length, step).map((h) => h - level) : null,
  };
}

/** Ort zur Zeit t in Sekunden als [Breite, Länge]. track = [[t, Breite, Länge], …] */
export const placeAt = (track, t) => [1, 2].map((i) => interpolate(track.map((p) => [p[0], p[i]]), t));

/** Nur der Weg von 0 bis end Sekunden. Gespeichert ist davor und danach noch je ein Ort. */
export function wayBetween(track, end) {
  const inside = track.filter(([t]) => t > 0.05 && t < end - 0.05);
  return [[0, ...placeAt(track, 0)], ...inside, [end, ...placeAt(track, end)]];
}

/**
 * Ort zu jedem Wert der Kurve, für das Abspielen eines Laufs. Das GPS meldet Orte nur einmal pro Sekunde und etwas verspätet,
 * darum fährt das Auto auf dem gemeldeten Weg so weit, wie die gemessene Strecke way in m sagt. step ist der Abstand der Werte von way.
 */
export function courseOf(track, way, step = CURVE_STEP) {
  const points = wayBetween(track, track[track.length - 1][0]);
  const shrink = Math.cos((points[0][1] * Math.PI) / 180);
  const apart = (a, b) => Math.hypot((b[1] - a[1]) * 111320, (b[2] - a[2]) * 111320 * shrink);
  let i = 1;
  let done = 0; // m bis zum Punkt i - 1
  return way.map((m, n) => {
    const goal = m - way[0];
    while (i < points.length - 1 && done + apart(points[i - 1], points[i]) < goal) done += apart(points[i - 1], points[i++]);
    const [a, b] = [points[i - 1], points[i]];
    const share = (goal - done) / Math.max(0.01, apart(a, b));
    // Reicht der gemeldete Weg nicht ganz, geht es geradeaus weiter, aber nicht weit
    const part = Math.min(share, i === points.length - 1 ? 1.5 : 1);
    return [n * step, a[1] + (b[1] - a[1]) * part, a[2] + (b[2] - a[2]) * part];
  });
}

/**
 * Ausschnitt für die große Karte: Unten verdeckt die Schublade hidden Punkte, die Strecke liegt mittig im sichtbaren Teil.
 * Apple Karten passt ein Quadrat in Grad ein. zoom ist so gerechnet, dass der Maßstab trotzdem stimmt.
 */
export function cameraAbove(track, width, height, hidden) {
  const { lat, lon, metersPerPoint } = cameraFor(track, width - 32, height - hidden);
  const shrink = Math.cos((lat * Math.PI) / 180);
  const degrees = (metersPerPoint / 111320) * Math.min(width / shrink, height);
  return { lat: lat - ((hidden / 2) * metersPerPoint) / 111320, lon, metersPerPoint, zoom: Math.log2(360 / degrees) };
}

/** Kartenausschnitt, in den die ganze Strecke mit etwas Rand passt. */
export function cameraFor(track, width, height) {
  const lats = track.map((p) => p[1]);
  const lons = track.map((p) => p[2]);
  const [south, north, west, east] = [Math.min(...lats), Math.max(...lats), Math.min(...lons), Math.max(...lons)];
  const lat = (south + north) / 2;
  const shrink = Math.cos((lat * Math.PI) / 180);
  const metersPerPoint = Math.max(((east - west) * 111320 * shrink) / width, ((north - south) * 111320) / height, 0.15) * 1.5;
  return { lat, lon: (west + east) / 2, metersPerPoint, zoom: Math.min(19, Math.log2((156543 * shrink) / metersPerPoint)) };
}
