// Gemerkter Startpunkt einer Fahrt: Die nächste Messung soll an derselben Stelle beginnen, damit sich beide gut vergleichen lassen.
import { decimal, t } from './sprache';
import { channels, placeAt } from './verlauf';
import { CURVE_STEP } from './messung';

const HERE = 12; // m, so genau trifft man den Punkt mit GPS
const ASIDE = 40; // m neben der Linie, dahinter ist es eine andere Straße
const NEAR = 1500; // m, ab hier zählt die Fahrtrichtung
const CALLS = [500, 200, 100, 50]; // m, bei diesen Abständen sagt die App Bescheid
const RAD = Math.PI / 180;

/** Von a nach b in m als [nach Osten, nach Norden] */
const between = (a, b) => [(b.lon - a.lon) * 111320 * Math.cos(a.lat * RAD), (b.lat - a.lat) * 111320];

/** Stelle in der Kurve, an der das Beschleunigen begann: aus dem Stand der Anfang, sonst das niedrigste Tempo vor dem Abschnitt. */
function beginOf({ curve }) {
  if (curve[0] < 3) return 0;
  const top = curve.indexOf(Math.max(...curve));
  let low = 0;
  for (let i = 1; i < top; i++) if (curve[i] <= curve[low]) low = i;
  return low;
}

const known = new WeakMap();
/** Wo eine Fahrt begann und in welche Richtung: { time, lat, lon, course, rolling }, null ohne Weg oder beim Bremsen. */
export function startOf(run) {
  if (!run) return null;
  if (!known.has(run)) known.set(run, find(run));
  return known.get(run);
}

function find(run) {
  if (!run?.track || run.track.length < 2 || Object.keys(run.timings).some((key) => key.split('-').map(Number).reduce((a, b) => b < a))) return null;
  const { way } = channels(run);
  const at = beginOf(run);
  const [lat, lon] = placeAt(run.track, at * CURVE_STEP);
  // Richtung aus den ersten 60 m, davor ist sie im Stand zu ungenau
  const far = way.findIndex((m) => m > way[at] + 60);
  const [lat2, lon2] = placeAt(run.track, (far < 0 ? way.length - 1 : far) * CURVE_STEP);
  const [east, north] = between({ lat, lon }, { lat: lat2, lon: lon2 });
  if (Math.hypot(east, north) < 15) return null;
  return { time: run.time, lat, lon, course: Math.round((Math.atan2(east, north) / RAD + 360) % 360), rolling: at > 0 };
}

/** Wie gut zwei Fahrten zusammenpassen: { meters, same }, same = gleiche Richtung. null, wenn ein Ort fehlt. */
export function apart(a, b) {
  const [x, y] = [startOf(a), startOf(b)];
  if (!x || !y) return null;
  return { meters: Math.round(Math.hypot(...between(x, y))), same: Math.abs(((x.course - y.course + 540) % 360) - 180) < 30 };
}
/** Ob beide Fahrten an derselben Stelle in dieselbe Richtung begannen. */
export const alike = (a, b) => {
  const gap = apart(a, b);
  return !!gap && gap.same && gap.meters <= 50;
};

/**
 * Wo das Auto gerade ist, vom Startpunkt aus gesehen: { state, meters }.
 * 'ahead' = er kommt noch, 'here' = erreicht, 'past' = daran vorbei, 'against' = Gegenrichtung, 'far' = noch weit weg
 */
export function approach(spot, fix) {
  if (!spot || fix?.lat === undefined) return null;
  const [east, north] = between(fix, spot);
  const meters = Math.hypot(east, north);
  const ahead = east * Math.sin(spot.course * RAD) + north * Math.cos(spot.course * RAD); // in Fahrtrichtung bis zum Punkt
  const aside = Math.sqrt(Math.max(0, meters ** 2 - ahead ** 2));
  // Bei Fahrt etwas früher, denn bis zum nächsten GPS-Wert und zum Gasgeben vergeht Zeit
  if (ahead >= -HERE && ahead <= Math.max(HERE, fix.speed * 0.8) && aside <= ASIDE) return { state: 'here', meters: Math.round(Math.abs(ahead)) };
  if (meters > NEAR) return { state: 'far', meters };
  const turned = fix.speed > 2 && fix.course !== undefined && fix.course !== null && Math.abs(((fix.course - spot.course + 540) % 360) - 180) > 90;
  if (turned) return { state: 'against', meters };
  if (aside > ASIDE) return { state: 'far', meters };
  return { state: ahead > 0 ? 'ahead' : 'past', meters: Math.abs(ahead) };
}

const rounded = (m) => (m >= 1000 ? `${decimal(m / 1000, 1)} km` : `${m >= 100 ? Math.round(m / 10) * 10 : Math.round(m)} m`);

/** Der Satz dazu, für Karte, CarPlay und Uhr. */
export function approachText(near, rolling) {
  const x = rounded(near.meters);
  switch (near.state) {
    case 'here': return t(rolling ? 'Startpunkt erreicht, jetzt beschleunigen' : 'Startpunkt erreicht, hier anhalten');
    case 'ahead': return t(rolling ? 'Beschleunigen in {x}' : 'Startpunkt in {x}', { x });
    case 'past': return t('Startpunkt {x} zurückliegend', { x });
    case 'against': return t('Startpunkt {x} entfernt, andere Fahrtrichtung', { x });
    default: return t('Startpunkt {x} entfernt', { x });
  }
}

/** Sagt beim Näherkommen Bescheid, jeden Abstand nur einmal. */
export class SpotCaller {
  constructor() {
    this.last = Infinity;
  }

  /** Text zum Vorlesen oder null. */
  next(near, rolling) {
    if (!near || near.state === 'against' || near.state === 'past' || near.state === 'far') {
      this.last = Infinity;
      return null;
    }
    const { last } = this;
    if (near.state === 'here') {
      this.last = 0;
      return last > 0 && last < Infinity ? t(rolling ? 'Jetzt' : 'Startpunkt') : null;
    }
    this.last = near.meters;
    const call = CALLS.find((m) => near.meters <= m && last > m);
    // Nur der kleinste erreichte Abstand zählt, sonst redet die App nach einem Tunnel mehrmals
    const least = [...CALLS].reverse().find((m) => near.meters <= m);
    return call !== undefined && last < Infinity && last > least ? t('Noch {x} Meter', { x: least }) : null;
  }
}
