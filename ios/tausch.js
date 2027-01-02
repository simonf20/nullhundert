// Dateien zum Teilen und Einlesen, gleich wie Exchange.kt in der Android-App.
// CSV: Messwerte, dazu in einer Kommentarzeile alles, was die App zum Wiederherstellen braucht (JSON nach MARK_RUN oder MARK_DRIVE).
// GPX: der Weg mit Höhe, Zeit und Tempo für Karten-Apps. Fremde GPX-Dateien lassen sich als Fahrt einlesen.
import { DriveRecorder } from './fahrt';
import { GPS_KINDS } from './geraete';
import { nameOf } from './laeufe';
import { CURVE_STEP, FINE_STEP } from './messung';
import { VALUES } from './obd';

const MARK_RUN = '# nullhundert-run: ';
const MARK_DRIVE = '# nullhundert-drive: ';
const VERSION = 1;
const MAX_POINTS = 100000;
const MAX_CURVE = 3000;
const FINER = Math.round(CURVE_STEP / FINE_STEP);

const line = (mark, data) => `${mark}${JSON.stringify({ version: VERSION, ...data })}`;
// Fotos liegen nur auf dem eigenen Gerät
const plainCar = (car) => (car ? { ...car, photo: null } : undefined);

/** Kommentarzeile für die CSV eines Laufs. */
export const runLine = (run) => line(MARK_RUN, { ...run, car: plainCar(run.car), road: run.road && { ...run.road, place: null } });

export function driveCsv(drive, points) {
  return [
    line(MARK_DRIVE, { ...drive, car: plainCar(drive.car) }),
    ['t_s,lat,lon,speed_kmh,height_m,accel_g', ...(drive.obd ?? [])].join(','), ...points.map((p) => p.map((v) => v ?? '').join(',')), '',
  ].join('\n');
}

// --- GPX ---

const escape = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');

/** points = [[Sekunden, Breite, Länge, km/h, Höhe über dem Meer oder null]], time ist der Zeitpunkt von Sekunde 0. */
function gpx(name, time, points) {
  const rows = points.map(([t, lat, lon, kmh, ele]) => `<trkpt lat="${lat}" lon="${lon}">${ele === null ? '' : `<ele>${ele.toFixed(1)}</ele>`}`
    + `<time>${new Date(time + t * 1000).toISOString()}</time><extensions><speed>${(kmh / 3.6).toFixed(2)}</speed></extensions></trkpt>`);
  return `<?xml version="1.0" encoding="UTF-8"?>\n<gpx version="1.1" creator="Nullhundert" xmlns="http://www.topografix.com/GPX/1/1">\n`
    + `<trk><name>${escape(name)}</name><trkseg>\n${rows.join('\n')}\n</trkseg></trk>\n</gpx>\n`;
}

export function driveGpx(drive, points, name) {
  const base = drive.altitude ?? 0;
  return gpx(name, drive.time, points.map(([t, lat, lon, kmh, h]) => [t, lat, lon, kmh, h === null ? null : h + base]));
}

function heightAt(heights, t) {
  const i = heights.findIndex((h) => h[0] >= t);
  if (i < 0) return heights[heights.length - 1][1];
  if (i === 0) return heights[0][1];
  const [[t0, a], [t1, b]] = [heights[i - 1], heights[i]];
  return a + ((b - a) * (t - t0)) / (t1 - t0);
}

/** null ohne aufgezeichneten Weg. Ein Lauf ist nach seinem Ende benannt, darum zählt die Zeit rückwärts. */
export function runGpx(run, name) {
  if (!run.track) return null;
  const { curve, heights, track } = run;
  const begin = run.time - (curve.length - 1) * CURVE_STEP * 1000;
  const base = run.road?.altitude ?? 0;
  return gpx(name, begin, track.map(([t, lat, lon]) => {
    const i = Math.max(0, Math.min(curve.length - 1, Math.round(t / CURVE_STEP)));
    return [t, lat, lon, curve[i], heights ? heightAt(heights, t) - heights[0][1] + base : null];
  }));
}

// --- Einlesen ---
// Die Datei kann von überall kommen. Übernommen werden nur bekannte Felder mit sinnvollen Werten.

class Bad extends Error {}
const fail = () => {
  throw new Bad('unreadable');
};
const num = (v, min = -1e12, max = 1e12) => (typeof v === 'number' && v >= min && v <= max ? v : fail());
const opt = (v, min, max) => (v === null || v === undefined ? null : num(v, min, max));
const text = (v, most = 80) => (typeof v === 'string' ? v.slice(0, most) : '');
const list = (v, most) => (Array.isArray(v) && v.length <= most ? v : fail());
const time = (v) => Math.round(num(v, 1e12, 5e12));

function readSpecs(o) {
  const values = {};
  for (const key of ['kw', 'nm', 'rpm', 'kg', 'area', 'cw']) values[key] = opt(o[key], 0, 1e5);
  return { ...values, tyre: text(o.tyre, 20) };
}

function readCar(o) {
  if (!o) return undefined;
  return {
    ...readSpecs(o), id: text(o.id) || fail(), make: text(o.make), model: text(o.model), photo: null,
    color: /^#[0-9a-f]{6}$/i.test(o.color) ? o.color : null, year: opt(o.year, 1885, 2100), ccm: opt(o.ccm, 0, 1e5) ?? 0,
    fuel: ['B', 'D', 'E', 'G', 'H', 'W'].includes(o.fuel) ? o.fuel : null, drive: ['F', 'R', 'A'].includes(o.drive) ? o.drive : null,
    engineKw: opt(o.engineKw, 0, 1e5), electricKw: opt(o.electricKw, 0, 1e5), width: opt(o.width, 0, 1000), height: opt(o.height, 0, 1000),
    zero: opt(o.zero, 0, 100), mod: o.mod ? { ...readSpecs(o.mod), note: text(o.mod.note) } : null,
  };
}

function readRun(o) {
  const timings = {};
  for (const [key, t] of Object.entries(o.timings ?? {}).slice(0, 60)) {
    if (!/^\d+(\.\d+)?-\d+(\.\d+)?$/.test(key)) fail();
    timings[key] = { seconds: num(t.seconds, 0, 1000) };
    if (t.sigma !== undefined && t.sigma !== null) timings[key].sigma = num(t.sigma, 0, 1000);
    if (t.meters !== undefined && t.meters !== null) timings[key].meters = num(t.meters, 0, 1e5);
  }
  const curve = list(o.curve, MAX_CURVE).map((v) => num(v, 0, 1000));
  if (!Object.keys(timings).length || curve.length < 2) fail();
  const run = { time: time(o.time), demo: !!o.demo, timings, curve, topSpeed: num(o.topSpeed, 0, 1000), car: readCar(o.car) };
  if (Array.isArray(o.fine) && o.fine.length === (curve.length - 1) * FINER + 1) run.fine = list(o.fine, MAX_CURVE * FINER).map((v) => num(v, 0, 1000));
  if (o.rollout !== undefined && o.rollout !== null) run.rollout = num(o.rollout, 0, 60);
  if (typeof o.guest === 'number') run.guest = o.guest;
  if (o.road) {
    const { grade, gradeSigma, accuracy, gap, pressure, altitude, course } = o.road;
    run.road = {
      grade: opt(grade, -1, 1), gradeSigma: num(gradeSigma, 0, 1), accuracy: opt(accuracy, 0, 1e5), gap: opt(gap, 0, 1e5) ?? 0,
      pressure: opt(pressure, 300, 1200), altitude: opt(altitude, -1000, 10000), course: opt(course, 0, 360), place: null,
    };
  }
  if (o.load) run.load = { people: num(o.load.people, 1, 9), extra: num(o.load.extra, 0, 2000), tank: opt(o.load.tank, 0, 1), temperature: opt(o.load.temperature, -90, 90) };
  if (o.weather) {
    run.weather = {
      temperature: num(o.weather.temperature, -90, 90), wind: opt(o.weather.wind, 0, 500), direction: opt(o.weather.direction, 0, 360),
      pressure: opt(o.weather.pressure, 800, 1200), station: text(o.weather.station) || null,
    };
  }
  if (o.heights) run.heights = list(o.heights, MAX_CURVE).map(([t, h]) => [num(t), num(h, -10000, 10000)]);
  if (o.track) run.track = list(o.track, MAX_CURVE).map(([t, lat, lon]) => [num(t), num(lat, -90, 90), num(lon, -180, 180)]);
  if (o.gps in GPS_KINDS) run.gps = o.gps;
  if (o.boxed === true) run.boxed = true;
  if (o.gpsRate !== undefined && o.gpsRate !== null) run.gpsRate = num(o.gpsRate, 0, 100);
  if (o.net === true) run.net = true;
  if (o.sats !== undefined && o.sats !== null) run.sats = Math.round(num(o.sats, 0, 200));
  if (nameOf(o)) run.name = text(nameOf(o)).slice(0, 60);
  if (o.side !== undefined && o.side !== null) run.side = num(o.side, 0, 10);
  const obd = Object.entries(o.obd ?? {}).filter(([key]) => VALUES[key]);
  if (obd.length) run.obd = Object.fromEntries(obd.map(([key, rows]) => [key, list(rows, 20000).map(([t, v]) => [num(t), num(v, -1e6, 1e6)])]));
  return run;
}

function readDrive(o, rows) {
  const keys = Array.isArray(o.obd) ? o.obd.slice(0, 40) : [];
  if (!keys.every((k) => VALUES[k])) fail();
  const points = rows.map((row) => {
    const p = row.split(',').map((v) => (v.trim() === '' ? null : Number(v)));
    return [num(p[0], 0, 1e7), num(p[1], -90, 90), num(p[2], -180, 180), num(p[3], 0, 1000), opt(p[4], -10000, 10000), opt(p[5], -10, 10) ?? 0, ...keys.map((_, i) => opt(p[6 + i], -1e6, 1e6) ?? 0)];
  });
  if (points.length < 2 || points.length > MAX_POINTS) fail();
  const drive = {
    time: time(o.time), seconds: num(o.seconds, 0, 1e7), meters: num(o.meters, 0, 1e8), climb: num(o.climb, 0, 1e5), demo: !!o.demo, car: readCar(o.car),
    altitude: opt(o.altitude, -1000, 10000),
    max: { speed: num(o.max.speed, 0, 1000), gas: num(o.max.gas, 0, 10), brake: num(o.max.brake, 0, 10), side: num(o.max.side, 0, 10) },
  };
  if (typeof o.guest === 'number') drive.guest = o.guest;
  if (nameOf(o)) drive.name = text(nameOf(o)).slice(0, 60);
  if (keys.length) {
    drive.obd = keys;
    drive.max.obd = Object.fromEntries(Object.entries(o.max.obd ?? {}).filter(([key]) => VALUES[key]).map(([key, v]) => [key, num(v, -1e6, 1e6)]));
  }
  return { drive, points };
}

/** GPX als Fahrt, auch aus anderen Apps. Tempo und Beschleunigung ergeben sich aus Ort und Zeit, wenn sie fehlen. */
function readGpx(content) {
  const found = [];
  for (const [, head, body] of content.matchAll(/<trkpt\b([^>]*)>([\s\S]*?)<\/trkpt>/g)) {
    const attribute = (name) => Number(new RegExp(`\\b${name}\\s*=\\s*["']([^"']+)["']`).exec(head)?.[1]);
    const inner = (name) => new RegExp(`<(?:\\w+:)?${name}>\\s*([^<]+?)\\s*<`).exec(body)?.[1];
    const at = Date.parse(inner('time') ?? '');
    const lat = attribute('lat');
    const lon = attribute('lon');
    if (!Number.isFinite(at) || !(Math.abs(lat) <= 90) || !(Math.abs(lon) <= 180)) continue;
    const ele = Number(inner('ele') ?? NaN);
    const speed = Number(inner('speed') ?? NaN);
    found.push({ at, lat, lon, ele: Number.isFinite(ele) ? ele : null, speed: speed >= 0 && speed < 150 ? speed : null });
    if (found.length > MAX_POINTS) fail();
  }
  found.sort((a, b) => a.at - b.at);
  if (found.length < 5) fail();
  const recorder = new DriveRecorder(() => found[0].at);
  let before = null;
  for (const p of found) {
    const t = (p.at - found[0].at) / 1000;
    let { speed } = p;
    if (before && t <= before.t) continue;
    if (speed === null && before) {
      const north = (p.lat - before.lat) * 111320;
      const east = (p.lon - before.lon) * 111320 * Math.cos((p.lat * Math.PI) / 180);
      speed = Math.min(150, Math.hypot(north, east) / (t - before.t));
    }
    before = { t, lat: p.lat, lon: p.lon, speed: speed ?? 0, sigma: 0.5 };
    if (p.ele !== null) Object.assign(before, { altitude: p.ele, altitudeSigma: 3 });
    recorder.onFix(before);
  }
  const drive = recorder.summary(1) ?? fail();
  return { drive: { ...drive, demo: false }, points: recorder.points };
}

/** Liefert { run } oder { drive, points }. null heißt: keine lesbare Datei von Nullhundert und kein GPX. */
export function readFile(content) {
  try {
    if (/<gpx\b/.test(content.slice(0, 2000))) return readGpx(content);
    const lines = content.split(/\r?\n/);
    const marked = lines.find((l) => l.startsWith(MARK_RUN) || l.startsWith(MARK_DRIVE)) ?? fail();
    const run = marked.startsWith(MARK_RUN);
    const data = JSON.parse(marked.slice((run ? MARK_RUN : MARK_DRIVE).length));
    if (run) return { run: readRun(data) };
    return readDrive(data, lines.filter((l) => /^[\d.]/.test(l)));
  } catch (e) {
    if (e instanceof Bad || e instanceof SyntaxError || e instanceof TypeError) return null;
    throw e;
  }
}
