// Simulierte Fahrten durch dieselbe Messlogik, um alles im Stand zu prüfen. Gleich wie Demo.kt in der Android-App.
// Neue Funktionen der App sollen auch hier zu sehen sein: Die Demo liefert alles, was Sensor, GPS und Barometer liefern.
import { current } from './garage';
import { GPS_KINDS, GpsStream, packMessage } from './geraete';
import { NO_LOAD } from './leistung';

export const DEMOS = [
  ['launch', 'Aus dem Stand'], ['quarter', 'Viertelmeile'], ['back', 'Aus dem Stand, Gegenrichtung'], ['rolling', 'Aus der Fahrt'],
  ['brake', 'Vollbremsung'], ['curves', 'Kurvige Strecke'], ['poor', 'Eingeschränkte GPS-Genauigkeit'],
];

const G = 9.81;
const STEP = 0.01;
const STAND = 5; // s im Stand vor dem Start
const CRUISE = 8; // s gleichmäßige Fahrt vor Gas oder Bremse
const TAIL = 6; // s nach dem Ende, bis die Messung ausgeht
const GRIP = { F: 0.55, R: 0.75, A: 1 }; // g beim Beschleunigen
const START = [48.7118, 11.5165]; // Flugplatz Manching, dort steht der Demo niemand im Weg
const kmh = (v) => v / 3.6;
const noise = (size) => (Math.random() - 0.5) * 2 * size;

/** Beschleunigung mit Vollgas in m/s², aus Leistung, Gewicht und Luftwiderstand des Autos. */
function fullThrottle(car, load) {
  const own = car ? current(car) : {};
  const { people, extra } = load ?? NO_LOAD;
  const mass = (own.kg ?? 1640) + 75 * (people - 1) + extra;
  const watt = (own.kw ?? 294) * 1000 * ({ F: 0.9, R: 0.89, A: 0.86 }[car?.drive] ?? 0.885);
  const grip = (GRIP[car?.drive] ?? 0.9) * G;
  const drag = 0.6 * (own.area ?? 2.2) * (own.cw ?? 0.32);
  return (v, grade) => Math.min(watt / Math.max(v, 1) / mass, grip) * 0.9 - (drag * v * v) / mass - 0.012 * G - G * grade;
}

/** Fahrplan: accel(t, v) in m/s², null heißt fertig. turn ist die Querbeschleunigung in m/s². */
function plan(kind, main, pull, grade) {
  const rises = !main.brakes;
  if (kind === 'quarter' || (kind === 'launch' && main.meters)) {
    const goal = kind === 'quarter' ? 402 : main.meters;
    let way = 0;
    return {
      v: 0,
      accel(t, v) {
        way += v * STEP;
        if (t < STAND) return 0;
        if (way < goal + 43 && t < STAND + 55) return Math.min(1, (t - STAND) / 0.15) * pull(v, grade);
        return v > 0 ? -4 : null;
      },
    };
  }
  if (kind === 'launch' || ['back', 'poor'].includes(kind)) {
    const top = kmh(Math.min(215, Math.max(rises ? main.to : 0, 100) * 1.06));
    let lifted = false;
    return {
      v: 0,
      accel(t, v) {
        if (t < STAND) return 0;
        if (v >= top || t > STAND + 55) lifted = true;
        if (!lifted) return Math.min(1, (t - STAND) / 0.15) * pull(v, grade);
        return v > 0 ? -3 : null;
      },
    };
  }
  if (kind === 'rolling') {
    const [from, to] = rises && main.from > 0 ? [main.from, main.to] : [80, 120];
    const end = kmh(Math.min(215, to * 1.05));
    let lifted = false;
    return {
      v: kmh(Math.max(5, from - 8)),
      accel(t, v) {
        if (t < CRUISE) return 0;
        if (v >= end || t > CRUISE + 50) lifted = true;
        if (!lifted) return Math.min(1, (t - CRUISE) / 0.3) * pull(v, grade);
        return v > kmh(from) ? -1.5 : null;
      },
    };
  }
  if (kind === 'brake') {
    const [from, to] = rises ? [100, 0] : [main.from, main.to];
    return {
      v: kmh(from + 12),
      accel: (t, v) => (t < CRUISE ? 0 : v > Math.max(0, kmh(to - 4)) ? -Math.min(1, (t - CRUISE) / 0.2) * 1.02 * G : null),
    };
  }
  return {
    v: kmh(70),
    accel: (t) => (t < 3 ? 0 : t < 36 ? 3 * Math.sin(t / 2) : null),
    turn: (t) => (t < 3 ? 0 : 6.5 * Math.sin(t / 3.2)),
  };
}

const RATIOS = [119, 81, 55, 41, 32.5, 27, 22.5]; // U/min je km/h
const SHIFT = 0.15; // s

/** Motor mit Turbo und Doppelkupplungsgetriebe. next(t, v, a) liefert Fahrzeugdaten wie ein OBD-Adapter, passend zu Tempo und Gas. */
class Engine {
  constructor(car) {
    const own = car ? current(car) : {};
    this.ps = (own.kw ?? 294) * 1.35962;
    this.nm = own.nm ?? this.ps * 1.25;
    this.electric = car?.fuel === 'E';
    this.gear = null;
    this.shifted = { t: -9, rpm: 0 };
    this.pushed = null; // seit wann Vollgas
    this.heat = 0;
    this.last = 0;
  }

  /** Volllast-Drehmoment */
  most(rpm) {
    const rise = Math.min(1, 0.4 + (0.6 * Math.max(0, rpm - 1500)) / 1400);
    return Math.min(this.nm * rise, ((this.ps * 7023.5) / rpm) * (rpm > 6400 ? 1 - (rpm - 6400) / 4500 : 1));
  }

  next(t, v, a) {
    const speed = v * 3.6;
    const full = a > 2 || (a > 0.5 && speed > 120);
    const pedal = full ? 100 : a > 0.3 ? 35 : 0;
    // Elektroautos melden meist weder Drehzahl noch Drehmoment
    if (this.electric) return { car: Math.round(speed), pedal, volt: 14.1, battery: 78 - t / 60, outside: 8, load: pedal };
    const sync = () => speed * RATIOS[this.gear];
    if (this.gear === null) this.gear = Math.max(0, RATIOS.findIndex((r) => speed * r < 4500));
    if (sync() > 6750 && a > 0 && this.gear < RATIOS.length - 1) {
      this.shifted = { t, rpm: sync() };
      this.gear++;
    } else if (this.gear > 0 && sync() < 1500) this.gear--;
    const part = (t - this.shifted.t) / SHIFT;
    const slip = full && this.gear === 0 ? 2600 : 850;
    const rpm = part < 1 ? this.shifted.rpm + (sync() - this.shifted.rpm) * part : Math.max(slip, sync());
    if (!full) this.pushed = null;
    else this.pushed ??= t;
    const spool = full ? Math.min(1, (t - this.pushed) / 0.9) * Math.min(1, rpm / 2500) : 0;
    const torque = full ? this.most(rpm) * (0.4 + 0.6 * spool) * (part < 1 ? 0.75 : 1) : pedal ? this.most(rpm) * 0.3 : 12;
    const power = (torque * rpm) / 7023.5;
    this.heat = Math.max(0, this.heat + (t - this.last) * (full ? 0.7 : -0.1));
    this.last = t;
    // Im dritten Gang nimmt der Motor kurz Zündung zurück, damit die Analyse etwas zu melden hat
    const knock = full && this.gear === 2 && rpm > 5600 && rpm < 6000;
    return {
      rpm, torque, power, boost: full ? -0.5 + 1.95 * spool : pedal ? 0.2 : -0.5, pedal, throttle: full ? 98 : pedal, load: pedal || 18, car: Math.round(speed),
      timing: full ? 5 + rpm / 1400 - (knock ? 5.5 : 0) : 25, inject: full ? 292 : 280, rail: full ? 245 : 90, railGoal: full ? 250 : 90, fuel: power * 0.24 + 1, maf: power * 0.75,
      torqueGoal: full ? this.most(rpm) * 1.02 : torque, boostGoal: full ? 1.5 : 0, fill: pedal ? 40 + 130 * spool : 20, exhaust: 700 + this.heat * 14, turbo: full ? 45000 + 105000 * spool : 30000, wastegate: full ? 35 : 90, turbine: 760 + this.heat * 15, cooler: 28 + this.heat, tank: 62, ethanol: 5, battery: 80,
      mix: full ? 0.86 : 1, lambda: full ? 0.85 : 1, trimShort: 1.6, trimLong: 2.3, intake: 24 + this.heat, coolant: 88, oil: 94 + this.heat / 2,
      catFront: 640 + this.heat * 12, catRear: 590 + this.heat * 8, outside: 8, volt: 14.2,
    };
  }
}

/**
 * Spielt eine Fahrt in Echtzeit ab. Liegt die App im Hintergrund, macht die Demo dort Pause und danach weiter.
 * setup = { kind aus DEMOS, gps: 'racebox', 'dragy' oder null für den Sensor im iPhone, obd: mit OBD-Adapter }
 * onEnd kommt ein paar Sekunden nach dem Ende. Liefert eine Funktion zum Abbrechen.
 */
export function startDemo({ kind, gps = null, obd = true }, { main, car, load }, target, onEnd) {
  const grade = kind === 'back' ? -0.025 : 0.005; // bergab zählt der Lauf nicht
  const drive = plan(kind, main, fullThrottle(car, load), grade);
  let { v } = drive;
  let course = kind === 'back' ? 249 : 69;
  let height = 0;
  let [lat, lon] = START;
  let ended = null;
  let step = 0;
  let clock = 0;
  let last = Date.now();
  const engine = new Engine(car);
  // RaceBox und dragy: Die Demo packt ihre Werte wie das Gerät in Bluetooth-Stücke und liest sie wieder aus
  const device = GPS_KINDS[gps];
  const stream = device && new GpsStream(gps, ({ time, ...fix }) => target.onFix({ ...fix, t: time, place: [48.7, 11.5] }), null, ({ time, ...force }) => target.onImu({ ...force, t: time }));
  const boxed = gps === 'racebox'; // Dann kommt auch die Beschleunigung vom Gerät
  if (boxed) target.onSensor?.(true);
  let sum = [0, 0, 0];
  const id = setInterval(() => {
    const now = Date.now();
    clock += Math.min(0.2, (now - last) / 1000);
    last = now;
    for (; step * STEP <= clock; step++) {
      const t = step * STEP;
      let a = ended === null ? drive.accel(t, v) : 0;
      if (a === null) {
        ended = t;
        a = 0;
      }
      const side = ended === null ? drive.turn?.(t) ?? 0 : 0;
      v = Math.max(0, v + a * STEP);
      height += v * grade * STEP;
      lat += (v * STEP * Math.cos((course * Math.PI) / 180)) / 111320;
      lon += (v * STEP * Math.sin((course * Math.PI) / 180)) / (111320 * Math.cos((lat * Math.PI) / 180));
      if (v > 1) course = (course + ((side / v) * STEP * 180) / Math.PI + 360) % 360;
      const force = [side + noise(0.1), a + G * grade + noise(0.1), G + noise(0.1)];
      // Bei der RaceBox zeigt x nach vorn und y nach links, beim flach liegenden Handy y nach vorn und x nach rechts
      if (boxed) sum = [sum[0] + force[1], sum[1] - force[0], sum[2] + force[2]];
      else target.onImu({ t, x: force[0], y: force[1], z: force[2] });
      if (obd && step % 10 === 0) target.onObd(t, engine.next(t, v, a));
      if (device && step % (100 / device.rate) === 0) {
        const bytes = packMessage(gps, 200000 + t, {
          speed: Math.max(0, v + (v > 0 ? noise(0.03) : 0)), sigma: 0.05, accuracy: kind === 'poor' && t > STAND + 1 ? 22 : 0.4, altitude: 370 + height, altitudeSigma: 0.7, course, lat, lon,
        }, boxed ? Object.fromEntries(['x', 'y', 'z'].map((key, i) => [key, sum[i] / (step ? 100 / device.rate : 1)])) : undefined);
        sum = [0, 0, 0];
        const arrived = t + 0.03 + Math.random() * 0.03;
        for (let i = 0; i < bytes.length; i += 20) stream.add(bytes.slice(i, i + 20), arrived);
      }
      if (step % 100 === 0) {
        const speed = Math.max(0, v + (v > 0 ? noise(0.05) : 0));
        target.onAir({ t, pressure: 970 - height / 8.3, altitude: height });
        if (!device) target.onFix({ t, speed, sigma: 0.4, accuracy: (kind === 'poor' && t > STAND + 1 ? 22 : 4) + Math.random() * 2, altitude: 370 + height, altitudeSigma: 3, course, lat, lon, place: [48.7, 11.5] });
      }
      if (ended !== null && t > ended + TAIL) {
        clearInterval(id);
        onEnd();
        return;
      }
    }
  }, 50);
  return () => clearInterval(id);
}
