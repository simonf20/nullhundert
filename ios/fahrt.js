// Zeichnet die ganze Fahrt auf, solange die Messung an ist, unabhängig von einzelnen Läufen.
// Eine Fahrt besteht aus Eckdaten (in den Einstellungen gespeichert) und Punkten in einer eigenen Ablage:
// Punkt = [Sekunden seit dem Start, Breite, Länge, km/h, Höhe in m oder null, g längs, dann Fahrzeugdaten in der Reihenfolge von drive.obd]
import { LOW_VALUES } from './obd';
import AsyncStorage from '@react-native-async-storage/async-storage';
import { NO_MAX, raise } from './hoechstwerte';

const MIN_METERS = 100; // kürzer ist keine Fahrt
const STANDS = 0.7; // m/s
const HILL = 2; // m, kleinere Höhenwechsel sind Rauschen

const key = (time) => `fahrt:${time}`;
export const loadPoints = async (time) => JSON.parse((await AsyncStorage.getItem(key(time))) ?? '[]');
export const savePoints = (time, points) => AsyncStorage.setItem(key(time), JSON.stringify(points));
export const dropPoints = (time) => AsyncStorage.removeItem(key(time)).catch(() => {});

export class DriveRecorder {
  constructor(clock = Date.now) {
    this.clock = clock;
    this.time = clock();
    this.points = [];
    this.meters = 0;
    this.max = NO_MAX;
    this.climb = 0;
    this.low = null; // tiefste Höhe seit dem letzten Anstieg
    this.air = null;
    this.ground = null; // GPS-Höhe am Anfang, über dem Meer
    this.before = null;
    this.begin = null;
    this.keys = []; // Fahrzeugdaten in der Reihenfolge, in der sie zuerst kamen
    this.obd = {};
    this.high = {};
    this.lowest = {};
    this.gross = {};
  }

  /** keys = Werte, die angezeigt werden. Nur sie kommen in die Fahrt. */
  onObd(values, keys, gross) {
    for (const [key, v] of Object.entries(gross ?? {})) if (keys.includes(key)) this.gross[key] = Math.max(this.gross[key] ?? 0, v);
    for (const [key, v] of Object.entries(values)) {
      if (!keys.includes(key)) continue;
      if (!this.keys.includes(key)) this.keys.push(key);
      this.obd[key] = v;
      this.high[key] = Math.max(this.high[key] ?? -Infinity, v);
      if (LOW_VALUES.includes(key)) this.lowest[key] = Math.min(this.lowest[key] ?? Infinity, v);
    }
  }

  onAir(air) {
    if (air.altitude !== undefined) this.air = air.altitude;
  }

  onFix(fix) {
    const { before } = this;
    this.before = fix;
    if (this.begin === null) {
      this.begin = fix.t;
      this.time = this.clock(); // Die Fahrt zählt ab dem ersten GPS-Wert
    }
    this.max = raise(this.max, before, fix);
    const seconds = before ? fix.t - before.t : 0;
    if (seconds > 0 && seconds < 5) this.meters += ((fix.speed + before.speed) / 2) * seconds;
    let height = this.air;
    if (fix.altitude !== undefined && fix.altitudeSigma < 8) {
      this.ground ??= fix.altitude;
      height ??= fix.altitude - this.ground;
    }
    if (height !== null) {
      if (this.low === null || height < this.low) this.low = height;
      if (height > this.low + HILL) {
        this.climb += height - this.low;
        this.low = height;
      }
    }
    if (fix.lat === undefined) return;
    const along = seconds > 0.5 && seconds < 1.6 ? (fix.speed - before.speed) / seconds / 9.81 : 0;
    const point = [
      Math.round((fix.t - this.begin) * 10) / 10, Math.round(fix.lat * 1e6) / 1e6, Math.round(fix.lon * 1e6) / 1e6,
      Math.round(fix.speed * 36) / 10, height === null ? null : Math.round(height * 10) / 10, Math.round(along * 100) / 100,
      ...this.keys.map((k) => Math.round(this.obd[k] * 100) / 100),
    ];
    // Im Stau und an der Ampel reichen Anfang und Ende des Halts
    const n = this.points.length;
    const stood = (i) => this.points[i]?.[3] < STANDS * 3.6;
    if (fix.speed < STANDS && stood(n - 1) && stood(n - 2)) this.points[n - 1] = point;
    else this.points.push(point);
  }

  /** Eckdaten der Fahrt, null solange sie kürzer als least Meter ist. */
  summary(least = MIN_METERS) {
    if (this.meters < least || this.points.length < 5) return null;
    return {
      time: this.time, seconds: this.points[this.points.length - 1][0], meters: Math.round(this.meters), max: this.keys.length ? { ...this.max, obd: { ...this.high }, low: { ...this.lowest }, ...(Object.keys(this.gross).length ? { gross: { ...this.gross } } : null) } : this.max, climb: Math.round(this.climb),
      altitude: this.ground === null ? null : Math.round(this.ground),
      ...(this.keys.length ? { obd: [...this.keys] } : null),
    };
  }

  save() {
    return savePoints(this.time, this.points);
  }
}

/** Werte in gleichen Abständen für die Diagramme: { step in s, speed, g, height, way, obd }. keys = Namen der Fahrzeugdaten in den Punkten. */
export function driveChannels(points, keys = [], most = 400) {
  const end = points[points.length - 1][0];
  const count = Math.min(most, Math.ceil(end) + 1);
  const step = end / (count - 1);
  const ways = [0];
  for (let i = 1; i < points.length; i++) ways.push(ways[i - 1] + ((points[i][3] + points[i - 1][3]) / 7.2) * Math.min(5, points[i][0] - points[i - 1][0]));
  const speed = [];
  const g = [];
  const height = [];
  const way = [];
  const obd = Object.fromEntries(keys.map((k) => [k, []]));
  let i = 0;
  for (let n = 0; n < count; n++) {
    const t = n * step;
    while (i < points.length - 2 && points[i + 1][0] < t) i++;
    const [a, b] = [points[i], points[i + 1]];
    const share = Math.min(1, Math.max(0, (t - a[0]) / Math.max(0.1, b[0] - a[0])));
    const mix = (x, y) => x + (y - x) * share;
    speed.push(mix(a[3], b[3]));
    g.push(mix(a[5], b[5]));
    height.push(a[4] === null || b[4] === null ? null : mix(a[4], b[4]));
    way.push(mix(ways[i], ways[i + 1]));
    keys.forEach((k, j) => obd[k].push(mix(a[6 + j] ?? b[6 + j] ?? 0, b[6 + j] ?? a[6 + j] ?? 0)));
  }
  return { step, speed, g, height: height.includes(null) ? null : height.map((h) => h - height[0]), way, obd };
}
