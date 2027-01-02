// Schätzt die Motorleistung aus einem Beschleunigungslauf. Herleitung und Quellen stehen in der README.
//
//   P_Rad   = v · (m · λ · a + ½ · ρ · cwA · v² + m · g · f(v) + m · g · Steigung)
//   P_Motor = P_Rad / η
//
// Alle Unsicherheiten sind Standardabweichungen. Fehlt eine Angabe, gilt ein üblicher Wert mit größerer Unsicherheit.
import { carOf, current } from './garage';
import { CURVE_STEP, wholeSeconds } from './messung';
import { t } from './sprache';

const G = 9.81;
const MIN_KMH = 60; // darunter begrenzt oft der Grip, nicht der Motor
const HALF = 5; // Fenster für die Beschleunigung: ±0,5 s
const DRIVER = 75; // kg, im fahrbereiten Gewicht enthalten
const FULL_TANK = 0.9; // Füllung, die im fahrbereiten Gewicht enthalten ist
const TANK_KG = 40;
const RANGE = 1.5; // Der wahre Wert liegt in etwa neun von zehn Fällen in diesem Bereich
const PAIR_MS = 45 * 60000;

// Wirkungsgrad bis zur Straße, mit etwas Reifenschlupf: [Wert, Unsicherheit]
export const EFFICIENCY = { F: [0.9, 0.025], R: [0.89, 0.025], A: [0.86, 0.03] };
export const ANY_DRIVE = [0.885, 0.04];
export const ELECTRIC_BONUS = 0.05; // ohne Schaltgetriebe

export const NO_LOAD = { people: 1, extra: 0, tank: null, temperature: null };

/** Geglättetes Tempo in m/s und Beschleunigung in m/s² entlang der Kurve. */
function motion(curve) {
  const v = curve.map((x) => x / 3.6);
  const list = [];
  for (let i = HALF; i < v.length - HALF; i++) {
    let sum = 0;
    let slope = 0;
    for (let k = -HALF; k <= HALF; k++) {
      sum += v[i + k];
      slope += k * v[i + k];
    }
    list.push({ speed: sum / (2 * HALF + 1), a: slope / (110 * CURVE_STEP) }); // 110 = Summe von k² für k = -5 bis 5
  }
  return list;
}

/** Leistung in W an der stärksten Stelle der Kurve, dazu Tempo und Beschleunigung dort. */
function strongest(curve, force) {
  let best = null;
  let span = 0;
  for (const { speed, a } of motion(curve)) {
    if (speed * 3.6 < MIN_KMH) continue;
    span += CURVE_STEP;
    const power = speed * force(speed, a);
    if (!best || power > best.power) best = { power, speed, a };
  }
  return best && span >= 1 ? best : null;
}

const rollRadius = (tyre) => {
  const m = /^(\d{3})\/(\d{2}) R(\d{2})$/.exec(tyre || '');
  return m ? 0.97 * ((m[3] * 25.4) / 2 + (m[1] * m[2]) / 100) / 1000 : null;
};

/** Trägheit der drehenden Teile als Faktor auf die Masse: Räder und Motor, der Motor je nach Übersetzung. */
function rotating({ car, rpm, tyre }, mass, speed) {
  const radius = rollRadius(tyre) ?? 0.32;
  const wheels = 5 / radius ** 2; // vier Räder mit Bremsen, etwa 5 kg m²
  if (car.fuel === 'E') return [1 + (wheels + 0.05 * (9 / radius) ** 2) / mass, 0.02];
  const diesel = car.fuel === 'D';
  const litres = car.ccm ? car.ccm / 1000 : 2;
  const engine = (diesel ? 0.08 + 0.11 * litres : 0.05 + 0.08 * litres) / radius ** 2;
  const ratio = (((rpm ?? (diesel ? 4000 : 6000)) * 2 * Math.PI) / 60) * (radius / speed);
  const factor = 1 + (wheels + engine * ratio ** 2) / mass;
  const known = rpm && rollRadius(tyre);
  return [factor, (known ? 0.25 : 0.4) * (factor - 1)];
}

/** Gegenwind in m/s und seine Unsicherheit. Auf Höhe des Autos weht etwa halb so viel wie an der Wetterstation. */
function headwind(weather, course) {
  if (!weather || weather.wind === null) return [0, 2.5];
  const wind = (weather.wind / 3.6) * 0.55;
  if (course === null || (weather.direction ?? null) === null) return [0, Math.max(1, wind * 0.7)];
  return [wind * Math.cos(((weather.direction - course) * Math.PI) / 180), 1 + 0.4 * wind];
}

/** Dichte trockener Luft in kg/m³, Druck in hPa, Temperatur in °C */
const densityOf = (pressure, temperature) => (pressure * 100) / (287.05 * (273.15 + temperature));
/** Luftdruck vor Ort aus dem auf Meereshöhe */
const pressureAt = (sea, altitude) => sea * Math.exp(-altitude / 8400);

/**
 * Außentemperatur in °C, Luftdichte in kg/m³ und Dichtehöhe in m: So hoch läge ein Ort mit gleich dichter Luft bei Normalwetter.
 * Die Temperatur kommt aus der Eingabe zur Fahrt, vom Wetterdienst oder vom Fahrzeug. Ohne sie null, ohne gemessenen Luftdruck nur die Temperatur.
 */
export function airOf({ load, road, weather, obd }) {
  const temperature = load?.temperature ?? weather?.temperature ?? obd?.outside?.[0]?.[1] ?? null;
  if (temperature === null) return null;
  const pressure = road?.pressure ?? (weather?.pressure && Number.isFinite(road?.altitude) ? pressureAt(weather.pressure, road.altitude) : null);
  if (pressure === null) return { temperature, density: null, height: null };
  const density = densityOf(pressure, temperature);
  return { temperature, density, height: (288.15 / 0.0065) * (1 - (density / 1.225) ** 0.235) };
}

/** Masse, Fahrwiderstand und Wirkungsgrad mit allem, was bekannt ist. */
function forcesOf(run, car) {
  const { load, road, weather } = run;
  const { kg, area, cw } = current(car);
  const loaded = load ?? NO_LOAD;
  const mass = kg + DRIVER * (loaded.people - 1) + loaded.extra
    + (loaded.tank === null || car.fuel === 'E' ? 0 : TANK_KG * (loaded.tank - FULL_TANK));
  const temperature = loaded.temperature ?? weather?.temperature ?? null;
  const pressure = road?.pressure ?? pressureAt(weather?.pressure ?? 1013, road?.altitude ?? 200);
  const density = densityOf(pressure, temperature ?? 12);
  const drag = 0.5 * density * (area ?? 2.2) * (cw ?? 0.32);
  const grade = road?.grade ?? 0;
  const [head, windSigma] = headwind(weather, road?.course ?? null);
  const resist = (v) => drag * (v + head) * Math.abs(v + head) + mass * G * (0.009 + 0.0015 * (v / 27.8) + 0.0003 * (v / 27.8) ** 4 + grade);
  const [eta, etaSigma] = EFFICIENCY[car.drive] ?? ANY_DRIVE;
  return { mass, temperature, drag, head, windSigma, resist, eta: eta + (car.fuel === 'E' ? ELECTRIC_BONUS : 0), etaSigma };
}

const BIN = 5; // km/h

/** Leistung und Drehmoment am Rad über dem Tempo, für Autos ohne Schaltgetriebe: { torque: [[km/h, Nm], …], power: [[km/h, PS], …] }. Zählt vom Losfahren bis zum höchsten Tempo. */
export function overSpeed(run, car) {
  const { mass, resist, eta } = forcesOf(run, car);
  const { tyre } = current(car);
  const radius = rollRadius(tyre) ?? 0.33;
  const points = motion(run.curve);
  const peak = points.reduce((best, p, i) => (p.speed > points[best].speed ? i : best), 0);
  const bins = new Map();
  for (const { speed, a } of points.slice(0, peak + 1)) {
    if (speed * 3.6 < 10) continue;
    const force = mass * rotating({ car, tyre }, mass, speed)[0] * a + resist(speed);
    const key = Math.round((speed * 3.6) / BIN) * BIN;
    if (force > 0) bins.set(key, [...(bins.get(key) ?? []), [force * radius, (force * speed) / eta / 735.5]]);
  }
  const rows = [...bins].sort((a, b) => a[0] - b[0]);
  if (rows.length < 4) return { torque: [], power: [] };
  const curveOf = (n) => {
    const means = rows.map(([, list]) => list.reduce((sum, p) => sum + p[n], 0) / list.length);
    return rows.map(([kmh], i) => [kmh, i > 0 && i < means.length - 1 ? (means[i - 1] + 2 * means[i] + means[i + 1]) / 4 : means[i]]);
  };
  return { torque: curveOf(0), power: curveOf(1) };
}

/** Liefert Leistung in W und relative Unsicherheiten je Ursache. */
function solve(run, car) {
  const { load, road } = run;
  const { rpm, tyre, area, cw } = current(car);
  const { mass, temperature, drag, head, windSigma, resist, eta, etaSigma } = forcesOf(run, car);

  const first = strongest(run.curve, (v, a) => mass * 1.1 * a + resist(v));
  if (!first) return null;
  const { speed, a } = first;
  const [factor, factorSigma] = rotating({ car, rpm, tyre }, mass, speed);
  const wheel = speed * (mass * factor * a + resist(speed));

  const share = (force) => (force * speed) / wheel;
  const inertia = share(mass * factor * a);
  const air = share(drag * (speed + head) ** 2);
  return {
    watt: wheel / eta,
    parts: {
      drive: etaSigma / eta,
      rotating: (inertia * factorSigma) / factor,
      load: (inertia + share(mass * G * 0.01)) * (load ? 0.015 : 0.04),
      shape: air * Math.hypot(area ? 0.04 : 0.1, cw ? 0.04 : 0.1),
      weather: air * (temperature === null ? 0.035 : 0.01),
      road: share(mass * G * (road?.gradeSigma ?? 0.015)),
      wind: share(2 * drag * speed * windSigma),
      measuring: 0.042, // aus simulierten Läufen
    },
  };
}

const total = (parts) => Math.hypot(...Object.values(parts));
const isRise = (run) => !Object.keys(run.timings).some((key) => key.split('-').map(Number).reduce((a, b) => b < a));
const setup = (run) => JSON.stringify([run.car?.id, run.car?.mod]);

/** Fahrt in Gegenrichtung mit demselben Auto kurz davor oder danach. */
function returnTrip(run, runs) {
  const course = run.road?.course;
  if (course === undefined || course === null) return null;
  return runs.filter((r) => {
    const other = r.road?.course;
    if (r.time === run.time || r.demo !== run.demo || other === undefined || other === null || !isRise(r)) return false;
    const turn = Math.abs(((other - course + 540) % 360) - 180);
    return turn > 155 && Math.abs(r.time - run.time) < PAIR_MS && setup(r) === setup(run);
  }).sort((a, b) => Math.abs(a.time - run.time) - Math.abs(b.time - run.time))[0] ?? null;
}

const HINTS = {
  drive: 'Höhere Genauigkeit mit Antriebsart.', rotating: 'Höhere Genauigkeit mit Nenndrehzahl und Reifengröße.',
  load: 'Höhere Genauigkeit mit Beladung.', shape: 'Höhere Genauigkeit mit cw-Wert und Stirnfläche.',
  road: 'Höhere Genauigkeit mit Messfahrt in Gegenrichtung.',
};

/**
 * Ergebnis für die Anzeige: { kw, low, high, hint, paired } oder { reason }, null beim Bremsen.
 * hint nennt die fehlende Angabe, die am meisten bringt.
 */
export function estimate(run, runs, cfg) {
  if (!isRise(run)) return null;
  const car = carOf(run, cfg);
  if (!car) return { reason: t('Für die Leistungsschätzung ist eine Fahrzeugzuordnung erforderlich.') };
  if (!current(car).kg) return { reason: t('Für die Leistungsschätzung ist das Fahrzeuggewicht erforderlich.') };
  const own = solve(run, car);
  if (!own) return { reason: t('Für die Schätzung ist mindestens 1 s Fahrt über 60 km/h erforderlich.') };

  let { watt } = own;
  const parts = { ...own.parts };
  const back = returnTrip(run, runs);
  const other = back && solve(back, carOf(back, cfg));
  if (other) {
    // Steigung und Wind heben sich auf, zufällige Messfehler werden kleiner
    watt = (watt + other.watt) / 2;
    parts.road *= 0.3;
    parts.wind *= 0.3;
    parts.measuring /= Math.SQRT2;
  }
  const { rpm, tyre, area, cw } = current(car);
  const missing = {
    drive: !car.drive, rotating: car.fuel !== 'E' && !(rpm && tyre), load: !run.load, shape: !(area && cw), road: !other,
  };
  const hint = Object.keys(missing).filter((key) => missing[key]).sort((a, b) => parts[b] - parts[a])[0];
  const spread = RANGE * total(parts);
  const kw = watt / 1000;
  return { kw, low: kw * (1 - spread), high: kw * (1 + spread), hint: hint ? t(HINTS[hint]) : null, paired: !!other };
}

const FIRST_GEAR = 14; // Übersetzung im ersten Gang, kürzer geht es nicht

/** Motorleistung in kW in diesem Augenblick. speed in m/s, pull = Beschleunigung in m/s² laut Sensor, samt Steigung. rpm = gemessene Drehzahl. null ohne Gewicht des Autos. */
export function powerNow(car, load, { speed, pull, rpm }) {
  const { kg, tyre, rpm: rated } = current(car);
  if (!kg) return null;
  const { mass, resist, eta } = forcesOf({ load }, car);
  const radius = rollRadius(tyre) ?? 0.32;
  const most = ((FIRST_GEAR * Math.max(1, speed)) / radius) * (30 / Math.PI);
  const [factor] = rotating({ car, rpm: Math.min(most, rpm ?? rated ?? (car.fuel === 'D' ? 4000 : 6000)), tyre }, mass, Math.max(1, speed));
  return Math.max(0, speed * (mass * factor * pull + resist(speed))) / eta / 1000;
}

// --- Strecke ---

/** Steigung der Ausgleichsgeraden durch [Weg, Höhe]. noise ist der Fehler einer Höhe, drift ein Fehler über die ganze Strecke, in m. */
export function gradeOf(points, noise, drift) {
  const n = points.length;
  const length = n ? points[n - 1][0] - points[0][0] : 0;
  if (n < 4 || length < 40) return null;
  const mx = points.reduce((s, p) => s + p[0], 0) / n;
  const my = points.reduce((s, p) => s + p[1], 0) / n;
  const sxx = points.reduce((s, p) => s + (p[0] - mx) ** 2, 0);
  const slope = points.reduce((s, p) => s + (p[0] - mx) * (p[1] - my), 0) / sxx;
  return Math.abs(slope) < 0.15 ? { slope, sigma: Math.hypot(noise / Math.sqrt(sxx), drift / length) } : null;
}

const UNKNOWN_SLOPE = 0.015;

/** Mittel aus Barometer und GPS, das genauere zählt mehr. Ab der Unsicherheit limit gilt die Steigung als unbekannt. */
export function combine(list, limit = UNKNOWN_SLOPE) {
  const known = list.filter(Boolean);
  const weight = known.reduce((s, g) => s + 1 / g.sigma ** 2, 0);
  const sigma = weight ? Math.max(0.003, 1 / Math.sqrt(weight)) : UNKNOWN_SLOPE;
  if (!weight || sigma >= limit) return { grade: null, gradeSigma: UNKNOWN_SLOPE };
  return { grade: known.reduce((s, g) => s + g.slope / g.sigma ** 2, 0) / weight, gradeSigma: sigma };
}

/**
 * Was die Aufzeichnung über die Strecke verrät: Steigung, Luftdruck, Höhe, Fahrtrichtung und wie gut das GPS war.
 * Beim Beschleunigen zählt alles bis zum höchsten Tempo, beim Bremsen die ganze Aufzeichnung. Leere Werte sind null.
 */
export function roadOf({ fixes: every, air }, brakes = false) {
  const fixes = wholeSeconds(every);
  let peak = 0;
  fixes.forEach((f, i) => {
    if (f.speed > fixes[peak].speed) peak = i;
  });
  const drive = brakes ? fixes : fixes.slice(0, peak + 1);
  const way = [0];
  let gap = 0;
  for (let i = 1; i < drive.length; i++) {
    way.push(way[i - 1] + ((drive[i].speed + drive[i - 1].speed) / 2) * (drive[i].t - drive[i - 1].t));
    gap = Math.max(gap, drive[i].t - drive[i - 1].t);
  }
  const wayAt = (time) => {
    const i = drive.findIndex((f) => f.t >= time);
    if (i < 0) return null;
    if (i === 0) return drive[0].t - time < 1 ? 0 : null;
    return way[i - 1] + ((way[i] - way[i - 1]) * (time - drive[i - 1].t)) / (drive[i].t - drive[i - 1].t);
  };
  // Der Fahrtwind verändert den Druck im Innenraum mit dem Quadrat des Tempos
  const cabin = 0.7 * ((fixes[peak]?.speed ?? 0) / 30) ** 2;
  const fromAir = gradeOf(air.filter((a) => a.altitude !== undefined).map((a) => [wayAt(a.t), a.altitude]).filter((p) => p[0] !== null), 0.2, cabin);
  const fromGps = gradeOf(drive.map((f, i) => [way[i], f.altitude, f.altitudeSigma]).filter((p) => p[1] !== undefined && p[2] < 8), 1, 0);
  const mean = (list) => (list.length ? list.reduce((s, x) => s + x, 0) / list.length : null);
  const headings = drive.filter((f) => f.speed > 8 && f.course !== undefined).map((f) => (f.course * Math.PI) / 180);
  const east = headings.reduce((s, h) => s + Math.sin(h), 0);
  const north = headings.reduce((s, h) => s + Math.cos(h), 0);
  // Mal links, mal rechts: Auf kurvigen Strecken gibt es keine klare Richtung
  const straight = headings.length > 1 && Math.hypot(east, north) > 0.95 * headings.length;
  const accuracies = drive.map((f) => f.accuracy).filter((x) => x !== undefined);
  return {
    ...combine([fromAir, fromGps]),
    accuracy: accuracies.length ? Math.max(...accuracies) : null, // m, der schlechteste Wert
    gap, // s, längste Lücke
    pressure: mean(air.map((a) => a.pressure)), altitude: mean(drive.map((f) => f.altitude).filter((x) => x !== undefined)),
    place: drive[peak]?.place ?? null, // nur bis das Wetter geladen ist
    course: straight ? Math.round(((Math.atan2(east, north) * 180) / Math.PI + 360) % 360) : null,
  };
}
