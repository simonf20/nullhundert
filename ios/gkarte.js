// Karte der G-Kräfte: der stärkste Wert in jeder Richtung, gleich wie GMap.kt in der Android-App.
import AsyncStorage from '@react-native-async-storage/async-storage';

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

/** Höchstwerte der Karte je Richtung in g */
export const reach = (points) => ({
  gas: Math.max(0, ...points.map((p) => p[1])), brake: Math.max(0, ...points.map((p) => -p[1])),
  right: Math.max(0, ...points.map((p) => p[0])), left: Math.max(0, ...points.map((p) => -p[0])),
});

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
