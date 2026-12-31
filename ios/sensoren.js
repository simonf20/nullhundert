// Beschleunigungssensor, GPS und Ansage. Läuft auch weiter, wenn eine andere App offen
// oder das iPhone gesperrt ist: Die Hintergrund-Ortung hält Nullhundert wach.
import { createAudioPlayer, setAudioModeAsync, setIsAudioActiveAsync } from 'expo-audio';
import * as Location from 'expo-location';
import { Accelerometer, Barometer } from 'expo-sensors';
import * as Speech from 'expo-speech';
import * as TaskManager from 'expo-task-manager';
import { voiceLanguage } from './sprache';

const TASK = 'nullhundert-gps';
const G = 9.80665;

let onLocation = null;

// Muss beim Laden der App definiert sein, nicht erst beim Start der Messung.
TaskManager.defineTask(TASK, async ({ data, error }) => {
  // Fehler sind meist kurz (Tunnel, App-Wechsel). Ohne neue Werte zeigt die App „Warte auf GPS“.
  if (error) return;
  for (const location of data?.locations ?? []) onLocation?.(location);
});

let standby = false;
/** Startklar bleiben: Eine sparsame Ortung hält die App im Hintergrund wach. Beginnen darf sie nur, solange die App zu sehen ist. */
export const setStandby = (on) => {
  if (on === standby) return;
  standby = on;
  enqueue(() => (onLocation ? undefined : stopGps())).catch(() => {});
};

async function stopGps() {
  if (standby) {
    await Location.startLocationUpdatesAsync(TASK, { accuracy: Location.Accuracy.Balanced, pausesUpdatesAutomatically: false, showsBackgroundLocationIndicator: true }); // gröber als 100 m hält iOS die App seit 16.4 trotzdem an
  } else if (await Location.hasStartedLocationUpdatesAsync(TASK)) await Location.stopLocationUpdatesAsync(TASK);
}

// GPS-Befehle nacheinander ausführen, damit schnelles Aus- und Einschalten nichts durcheinanderbringt.
let queue = Promise.resolve();
function enqueue(job) {
  const next = queue.then(job);
  queue = next.catch(() => {});
  return next;
}

// Externe Geräte: Ihr GPS ersetzt das vom Handy, solange es Werte liefert. Fahrzeugdaten bekommen die Uhr des Sensors.
let bridge = null;
let externalAt = 0;
const EXTERNAL_HOLDS = 2000; // ms
/** fix.time ist die Uhrzeit in Sekunden. */
export function deviceFix({ time, ...fix }) {
  externalAt = Date.now();
  bridge?.onFix(fix, time);
}
/** Beschleunigung der RaceBox. Sie ersetzt den Sensor im Handy, solange Werte kommen. */
export const deviceForce = ({ time, ...force }) => bridge?.onImu(force, time);
export const deviceValues = (values) => bridge?.onObd(values);

/** Beendet eine Ortung, die nach einem Absturz übrig geblieben ist. */
export const cleanUp = () => enqueue(stopGps).catch(() => {});

// iOS meldet die Tempo-Genauigkeit hier nicht, darum grob aus der Ortsgenauigkeit.
const sigmaFrom = (accuracy) =>
  (accuracy == null || accuracy < 0 || accuracy > 35 ? 3 : accuracy > 12 ? 0.8 : 0.4);

const roughly = (lat, lon) => [lat, lon].map((x) => Math.round(x * 10) / 10);

/**
 * target bekommt onImu(sample), onFix(fix), onAir(air) und mit OBD-Adapter onObd(t, Werte), isRunning() meldet, ob gerade ein Lauf gemessen wird.
 * onWeak(fix) meldet während eines Laufs, dass das GPS zwar da ist, aber kein Tempo kennt.
 * onSensor(extern) meldet, dass ab jetzt ein anderer Sensor die Beschleunigung misst. Seine Achsen liegen anders, darum zählt nichts von vorher.
 * Mit background = false endet das GPS, sobald die App nicht mehr zu sehen ist. wasBoxed = Zuletzt maß die RaceBox, dann wartet die App kurz auf sie.
 */
export function startSensors(target, onError, background = true, wasBoxed = false) {
  let closed = false;
  // Der Sensor zählt ab dem Einschalten, das GPS nach Uhrzeit. Der kleinste Abstand passt am besten.
  let offset = null;
  let boxed = wasBoxed; // Die RaceBox misst die Beschleunigung
  let boxAt = Date.now();
  const receive = ({ coords, timestamp }) => {
    if (closed || offset === null || Date.now() - externalAt < EXTERNAL_HOLDS) return;
    const valid = coords.speed != null && coords.speed >= 0;
    if (!valid && target.isRunning()) return void target.onWeak?.({ speed: 0, accuracy: coords.accuracy >= 0 ? coords.accuracy : undefined });
    const speed = valid ? coords.speed : 0;
    const fix = { t: timestamp / 1000 - offset, speed, sigma: sigmaFrom(coords.accuracy) };
    if (!valid) fix.guess = true; // Tempo unbekannt
    if (coords.accuracy != null && coords.accuracy >= 0) fix.accuracy = coords.accuracy;
    // Negative Genauigkeit heißt bei iOS: Höhe unbekannt
    if (coords.altitude != null && coords.altitudeAccuracy > 0) Object.assign(fix, { altitude: coords.altitude, altitudeSigma: coords.altitudeAccuracy });
    if (coords.heading != null && coords.heading >= 0) fix.course = coords.heading;
    // Der genaue Ort bleibt auf dem iPhone, für das Wetter reichen etwa 10 km
    fix.lat = coords.latitude;
    fix.lon = coords.longitude;
    fix.place = roughly(coords.latitude, coords.longitude);
    target.onFix(fix);
  };
  const own = {
    onFix: (fix, time) => offset !== null && target.onFix({ ...fix, t: time - offset, place: roughly(fix.lat, fix.lon) }),
    onImu: (force, time) => {
      if (offset === null) return;
      boxAt = Date.now();
      if (!boxed) {
        boxed = true;
        target.onSensor?.(true);
      }
      target.onImu({ ...force, t: time - offset });
    },
    onObd: (values) => offset !== null && target.onObd?.(Date.now() / 1000 - offset, values),
  };
  bridge = own;
  const release = () => {
    closed = true;
    if (bridge === own) bridge = null;
  };
  if (background) onLocation = receive;
  Accelerometer.setUpdateInterval(10);
  const imu = Accelerometer.addListener((a) => {
    const diff = Date.now() / 1000 - a.timestamp;
    if (offset === null || diff < offset) offset = diff;
    if (boxed) {
      if (Date.now() - boxAt < EXTERNAL_HOLDS) return;
      boxed = false;
      target.onSensor?.(false);
    }
    // iOS zählt umgekehrt zu Android. Mit dem Minus passen Rohdaten und Richtungen beider Apps zusammen.
    target.onImu({ t: a.timestamp, x: -a.x * G, y: -a.y * G, z: -a.z * G });
  });
  const failed = (e) => {
    if (!closed) onError(e);
  };
  // Luftdruck und Höhe sind eine Zugabe. Ohne Sensor oder Erlaubnis misst die App normal weiter.
  let air = null;
  Barometer.isAvailableAsync().then((there) => {
    if (!there || closed) return;
    air = Barometer.addListener((b) => target.onAir({ t: b.timestamp, pressure: b.pressure, altitude: b.relativeAltitude }));
  }).catch((e) => console.warn('Barometer nicht verfügbar', e));
  if (!background) {
    let heard = Date.now();
    const listen = () => Location.watchPositionAsync({ accuracy: Location.Accuracy.BestForNavigation }, (location) => {
      heard = Date.now();
      receive(location);
    });
    let watch = listen();
    watch.catch(failed);
    // Im Stand hält iOS die Ortung manchmal von selbst an, dann neu anstoßen
    const nudge = setInterval(() => {
      if (Date.now() - heard < 10000 || Date.now() - externalAt < EXTERNAL_HOLDS) return;
      heard = Date.now();
      const old = watch;
      watch = listen();
      watch.catch(() => {});
      old.then((w) => w.remove()).catch(() => {});
    }, 2000);
    return () => {
      release();
      imu.remove();
      air?.remove();
      clearInterval(nudge);
      watch.then((w) => w.remove()).catch(() => {});
    };
  }
  enqueue(() => (closed ? undefined : Location.startLocationUpdatesAsync(TASK, {
    accuracy: Location.Accuracy.BestForNavigation,
    activityType: Location.ActivityType.AutomotiveNavigation,
    pausesUpdatesAutomatically: false,
    showsBackgroundLocationIndicator: true,
  }))).catch(failed);
  return () => {
    release();
    onLocation = null;
    imu.remove();
    air?.remove();
    enqueue(stopGps).catch(() => {});
  };
}

let speaking = 0;

const MODE = { playsInSilentMode: true, shouldPlayInBackground: true, allowsRecording: false };
let beeper = null;
/** Lädt den Ton zur Schaltempfehlung, damit er später ohne Verzögerung kommt. */
export function readyBeep() {
  if (beeper) return;
  try {
    beeper = createAudioPlayer(require('./schaltton.wav'));
  } catch (e) {
    console.warn('Ton nicht verfügbar', e);
  }
}
/** Kurzer Ton, auch im Hintergrund und bei Stummschaltung. Musik läuft normal weiter. */
export async function beep() {
  readyBeep();
  try {
    if (!speaking) await setAudioModeAsync({ ...MODE, interruptionMode: 'mixWithOthers' });
    await setIsAudioActiveAsync(true);
    await beeper?.seekTo(0);
    beeper?.play();
  } catch (e) {
    console.warn('Ton nicht abgespielt', e);
  }
}

/** Spricht auch im Hintergrund und bei Stummschaltung. Musik wird dabei nur leiser. */
export async function announce(text) {
  let open = true;
  const release = () => {
    if (!open) return;
    open = false;
    // Erst nach der letzten Ansage freigeben, sonst bricht die nächste ab
    if (--speaking === 0) setIsAudioActiveAsync(false).catch(() => {});
  };
  speaking++;
  try {
    await setAudioModeAsync({ ...MODE, interruptionMode: 'duckOthers' });
    await setIsAudioActiveAsync(true);
  } catch (e) {
    console.warn('Tonausgabe nicht umgestellt', e); // trotzdem versuchen
  }
  Speech.speak(text, { language: voiceLanguage(), onDone: release, onStopped: release, onError: release });
}
