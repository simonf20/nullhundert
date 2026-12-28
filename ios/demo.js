// Simulierte Fahrten durch dieselbe Messlogik, um alles im Stand zu prüfen. Gleich wie Demo.kt in der Android-App.
// Neue Funktionen der App sollen auch hier zu sehen sein: Die Demo liefert alles, was Sensor, GPS und Barometer liefern.
import { current } from './garage';
import { GPS_KINDS, GpsStream, packMessage } from './geraete';
import { NO_LOAD } from './leistung';

export const DEMOS = [
  ['launch', 'Aus dem Stand'], ['back', 'Aus dem Stand, Gegenrichtung'], ['rolling', 'Aus der Fahrt'],
  ['brake', 'Vollbremsung'], ['curves', 'Kurvige Strecke'], ['poor', 'Schlechtes GPS'], ['racebox', 'Aus dem Stand mit RaceBox'], ['dragy', 'Aus dem Stand mit dragy'],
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
  if (kind === 'launch' || ['back', 'poor', 'racebox', 'dragy'].includes(kind)) {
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

const GEARS = [58, 98, 145, 190, 240, 330]; // km/h bei Höchstdrehzahl
const REV_LIMIT = 6900;

/** Fahrzeugdaten wie von einem OBD-Adapter, passend zu Tempo und Gas. */
function engine(v, a, car) {
  const own = car ? current(car) : {};
  const speed = v * 3.6;
  const gear = GEARS.find((top) => speed < top * 0.97) ?? GEARS[GEARS.length - 1];
  const rpm = Math.max(850, (speed / gear) * REV_LIMIT);
  const pedal = a > 2 ? 100 : a > 0.3 ? 35 : 0;
  const most = (own.kw ?? 294) * 1.35962 * Math.min(1, rpm / 5600);
  const power = pedal === 100 ? most * Math.min(1, a / 2) : pedal ? most * 0.25 : 5;
  return {
    rpm, power, torque: (power * 7023.5) / rpm, boost: pedal === 100 ? 1.45 * Math.min(1, rpm / 2600) : pedal ? 0.2 : -0.5, pedal, throttle: pedal,
    load: pedal || 18, car: speed, maf: power * 0.75, timing: pedal === 100 ? 8 : 25, lambda: pedal === 100 ? 0.86 : 1, oil: 92, coolant: 88, intake: 24,
    outside: 8, volt: 14.2,
  };
}

/**
 * Spielt eine Fahrt in Echtzeit ab. Liegt die App im Hintergrund, macht die Demo dort Pause und danach weiter.
 * onEnd kommt ein paar Sekunden nach dem Ende. Liefert eine Funktion zum Abbrechen.
 */
export function startDemo(kind, { main, car, load, wanted = [] }, target, onEnd) {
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
  // RaceBox und dragy: Die Demo packt ihre Werte wie das Gerät in Bluetooth-Stücke und liest sie wieder aus
  const device = GPS_KINDS[kind];
  const stream = device && new GpsStream(kind, ({ time, ...fix }) => target.onFix({ ...fix, t: time, place: [48.7, 11.5] }));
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
      target.onImu({ t, x: side + noise(0.1), y: a + G * grade + noise(0.1), z: G + noise(0.1) });
      if (step % 12 === 0 && wanted.length) {
        const all = engine(v, a, car);
        target.onObd(t, Object.fromEntries(wanted.map((k) => [k, all[k]])));
      }
      if (device && step % (100 / device.rate) === 0) {
        const bytes = packMessage(kind, 200000 + t, {
          speed: Math.max(0, v + (v > 0 ? noise(0.03) : 0)), sigma: 0.05, accuracy: 0.4, altitude: 370 + height, altitudeSigma: 0.7, course, lat, lon,
        });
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
