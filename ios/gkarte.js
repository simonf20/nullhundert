// Karte der G-Kräfte: der stärkste Wert in jeder Richtung, gleich wie GMap.kt in der Android-App.
import AsyncStorage from '@react-native-async-storage/async-storage';
import { CURVE_STEP } from './messung';

const SECTORS = 24; // alle 15 Grad ein Punkt
const LEAST = 0.05; // g, darunter ist es nur Zittern
const MOST = 1.8; // g, darüber war es ein Stoß oder jemand hat das Handy bewegt
const KEY = 'gkarten';

/** Punkte [quer, längs] in g, nach Richtung sortiert, quer nach rechts und längs nach vorn positiv. */
export class GMap {
  constructor() {
    this.reset();
  }

  reset() {
    this.load([]);
  }

  load(points) {
    this.spots = Array(SECTORS).fill(null);
    this.waiting = [];
    for (const [right, forward] of points) this.put(right, forward);
    this.sort();
    this.mark();
  }

  put(right, forward) {
    const force = Math.hypot(right, forward);
    if (force < LEAST || force > MOST) return false;
    // Die Achsen liegen in der Mitte ihres Abschnitts
    const i = (Math.round((Math.atan2(forward, right) / (2 * Math.PI)) * SECTORS) + SECTORS) % SECTORS;
    if (this.spots[i] && Math.hypot(...this.spots[i]) >= force) return false;
    this.spots[i] = [right, forward];
    return true;
  }

  sort() {
    this.points = this.spots.filter(Boolean).sort((a, b) => Math.atan2(a[1], a[0]) - Math.atan2(b[1], b[0]));
  }

  /** Ein Wert vom Sensor. Ohne driving wartet er, bis das GPS die Fahrt bestätigt: Beim Anfahren weiß die App es erst kurz danach. */
  add(right, forward, driving) {
    if (!driving) {
      if (this.waiting.length < 400) this.waiting.push([right, forward]);
    } else if (this.put(right, forward)) this.sort();
  }

  /** Das GPS sagt, ob das Auto fährt. Im Stand bewegt nur jemand das Handy. */
  confirm(driving) {
    if (driving) {
      for (const [right, forward] of this.waiting) this.put(right, forward);
      this.sort();
    }
    this.waiting = [];
  }

  /** Merkt sich den Stand für back. */
  mark() {
    this.marked = [...this.spots];
  }

  /** Die Fahrtrichtung war falsch angenommen: zurück zum gemerkten Stand. */
  back() {
    this.spots = [...this.marked];
    this.waiting = [];
    this.sort();
  }
}

const G = 9.81;
/** Karte eines Laufs aus den Rohdaten des Sensors, null ohne bekannte Fahrtrichtung. axes wie in live.js */
export function forcesOf(samples, axes, from, to) {
  if (!axes) return null;
  const map = new GMap();
  const { rest, ahead, side } = axes;
  const dot = (a, b) => a.x * b.x + a.y * b.y + a.z * b.z;
  let mean = null;
  let before = null;
  for (const s of samples) {
    if (s.t < from - 0.5 || s.t > to) continue;
    const part = before === null ? 1 : 1 - Math.exp(-Math.min(0.1, Math.max(0, s.t - before)) / 0.15);
    before = s.t;
    mean = mean ? { x: mean.x + (s.x - mean.x) * part, y: mean.y + (s.y - mean.y) * part, z: mean.z + (s.z - mean.z) * part } : s;
    if (s.t < from) continue;
    const d = { x: mean.x - rest.x, y: mean.y - rest.y, z: mean.z - rest.z };
    if (Math.abs(dot(d, rest)) / Math.sqrt(dot(rest, rest)) < 0.4 * G) map.put(dot(d, side) / G, dot(d, ahead) / G);
  }
  map.sort();
  return map.points.map((p) => p.map((v) => Math.round(v * 1000) / 1000));
}

/** Dasselbe geschätzt aus dem GPS, für ältere Läufe und ganze Aufzeichnungen. rows = [[Sekunden, Breite, Länge, km/h], …] */
export function forcesFromWay(rows) {
  const map = new GMap();
  const course = (a, b) => Math.atan2((b[2] - a[2]) * Math.cos((a[1] * Math.PI) / 180), b[1] - a[1]);
  for (let i = 2; i < rows.length - 2; i++) {
    const [a, b, c] = [rows[i - 2], rows[i], rows[i + 2]];
    const seconds = c[0] - a[0];
    if (seconds <= 0 || seconds > 6 || Math.min(a[3], b[3], c[3]) < 20) continue;
    const turn = ((course(b, c) - course(a, b) + 3 * Math.PI) % (2 * Math.PI)) - Math.PI;
    map.put((b[3] / 3.6) * (turn / (seconds / 2)) / G, (c[3] - a[3]) / 3.6 / seconds / G);
  }
  map.sort();
  return map.points;
}

/** Höchstwerte der Karte je Richtung in g */
export const reach = (points) => ({
  gas: Math.max(0, ...points.map((p) => p[1])), brake: Math.max(0, ...points.map((p) => -p[1])),
  right: Math.max(0, ...points.map((p) => p[0])), left: Math.max(0, ...points.map((p) => -p[0])),
});

/**
 * G-Kreis für die Uhr, als Text: push = was gerade wirkt, leer ohne Fahrtrichtung, pushText = dasselbe als Zahl, reach = Umriss der Karte, spots = ihre Punkte, alles quer,längs in g.
 * peaks = Höchstwerte in der Reihenfolge oben, links, rechts, unten wie neben dem großen Kreis. max = gespeicherte Höchstwerte
 */
export function wristForces({ aligned, forward, right, map }, max, format) {
  const mapped = reach(map);
  const high = (key, now) => {
    const value = Math.max(max[key] ?? 0, mapped[key], aligned ? now : 0);
    return value > 0.005 ? format(value) : '–';
  };
  const pair = ([x, y]) => `${x.toFixed(2)},${y.toFixed(2)}`;
  return {
    push: aligned ? pair([right, forward]) : '', pushText: aligned ? format(Math.hypot(right, forward)) : '', reach: map.length ? hull(map).map(pair).join(';') : '', spots: map.map(pair).join(';'),
    peaks: [high('brake', -forward), high('right', right), high('left', -right), high('gas', forward)].join(';'),
  };
}

const known = new WeakMap();
/** Karte der G-Kräfte eines Laufs, bei älteren geschätzt aus dem GPS. Leer ohne Strecke. */
export function forcesOfRun(run) {
  if (run.forces) return run.forces;
  if (!known.has(run)) known.set(run, run.track ? forcesFromWay(run.track.map(([t, lat, lon]) => [t, lat, lon, run.curve[Math.max(0, Math.min(run.curve.length - 1, Math.round(t / CURVE_STEP)))]])) : []);
  return known.get(run);
}

/** Höchste Querbeschleunigung eines Laufs nach links und rechts. Vor 1.27 fehlt die Richtung, dann kommt sie aus dem GPS, der höhere Wert bleibt der gemessene. */
export function sidesOfRun(run) {
  if (run.left !== undefined || !(run.side > 0)) return { left: run.left ?? 0, right: run.right ?? 0 };
  const points = forcesOfRun(run);
  if (!points.length) return { left: 0, right: 0 };
  const { left, right } = reach(points);
  return left > right ? { left: run.side, right: Math.min(right, run.side) } : { left: Math.min(left, run.side), right: run.side };
}

const CORE = 0.07; // g, so weit reicht die Fläche rundum mindestens. Sonst wäre sie nach reinem Gasgeben nur ein Strich.
/** Umriss um alle Punkte und die Mitte, ohne Dellen und gegen den Uhrzeigersinn */
function hull(points) {
  const ring = Array.from({ length: 16 }, (_, i) => [CORE * Math.cos((i * Math.PI) / 8), CORE * Math.sin((i * Math.PI) / 8)]);
  const all = [...points, ...ring].sort((p, q) => p[0] - q[0] || p[1] - q[1]);
  const half = (list) => {
    const out = [];
    for (const p of list) {
      while (out.length > 1) {
        const [a, b] = out.slice(-2);
        if ((b[0] - a[0]) * (p[1] - a[1]) - (b[1] - a[1]) * (p[0] - a[0]) > 0) break;
        out.pop();
      }
      out.push(p);
    }
    return out.slice(0, -1);
  };
  return [...half(all), ...half(all.reverse())];
}

/** Weiche geschlossene Linie um die Punkte als SVG-Pfad. place macht aus einem Punkt [x, y] im Bild. */
export function outline(points, place) {
  if (!points.length) return '';
  const all = hull(points).map(place);
  const n = all.length;
  const at = (i) => all[(i + n) % n];
  const f = (v) => v.toFixed(1);
  // Griff der Kurve am Punkt p in Richtung seiner Nachbarn, höchstens ein Drittel so lang wie das Stück bis zum nächsten Punkt
  const grip = (before, p, after, part, sign) => {
    const [dx, dy] = [after[0] - before[0], after[1] - before[1]];
    const long = Math.hypot(dx, dy) || 1;
    const reach = (sign * Math.min(long / 8, part / 3)) / long;
    return `${f(p[0] + dx * reach)} ${f(p[1] + dy * reach)}`;
  };
  let path = `M${f(all[0][0])} ${f(all[0][1])}`;
  for (let i = 0; i < n; i++) {
    const [a, b, c, d] = [at(i - 1), at(i), at(i + 1), at(i + 2)];
    const part = Math.hypot(c[0] - b[0], c[1] - b[1]);
    path += `C${grip(a, b, c, part, 1)} ${grip(b, c, d, part, -1)} ${f(c[0])} ${f(c[1])}`;
  }
  return `${path}Z`;
}

/** Je Profil eine Karte, gespeichert unabhängig von den Einstellungen. */
export class GMaps {
  constructor() {
    this.all = {};
    this.owner = null;
    this.map = new GMap();
  }

  async load() {
    try {
      this.all = JSON.parse((await AsyncStorage.getItem(KEY)) ?? '{}') ?? {};
    } catch {
      this.all = {};
    }
    this.owner = null;
  }

  /** Karte des Profils, beim Wechsel wird die alte gesichert. */
  of(owner) {
    if (owner !== this.owner) {
      this.keep();
      this.owner = owner;
      this.map.load(this.all[owner] ?? []);
    }
    return this.map;
  }

  keep() {
    if (this.owner !== null) this.all[this.owner] = this.map.points.map((p) => p.map((v) => Math.round(v * 1000) / 1000));
  }

  /** cars sind die Schlüssel der Autos in der Garage. Karten gelöschter Autos und früherer Gäste fallen weg. */
  save(cars) {
    this.keep();
    this.all = Object.fromEntries(Object.entries(this.all).filter(([key]) => key === this.owner || cars.includes(key)));
    return AsyncStorage.setItem(KEY, JSON.stringify(this.all)).catch(() => {});
  }
}
