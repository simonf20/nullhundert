// Steigung und geschätzte Motorleistung während der Fahrt, gleich wie Hill.kt in der Android-App.
// Nur für die Anzeige. Nach dem Lauf rechnet leistung.js beides genauer aus der ganzen Aufzeichnung.
import { combine, gradeOf, powerNow } from './leistung';

const G = 9.81;
const STANDS = 0.7; // m/s, langsamer ist Rauschen im Stand
const LAST = [120, 300]; // m, so weit zurück zählt die aktuelle Steigung: mit Barometer und mit GPS-Höhe
const LATE = 3; // m, so spät erkennt die App den Beginn höchstens
const AFTER = 2; // s, so lange hinken GPS und Luftdruck dem Ziel hinterher
const REST = 4; // Werte aus dem Stand, mehr braucht es dort nicht
const ROUGH = 0.022; // So ungenau darf die Steigung für die Anzeige sein, nach dem Lauf gilt es strenger
const PAUSE = 0.15; // s, öfter braucht es den Luftdruck nicht
const CALM = 0.4; // s, so träge ist die Leistung, sonst zählten Schaltrucke
const FAST = 40; // km/h, erst ab hier zählt der Höchstwert der Leistung. Darunter ist unbekannt, wie schnell der Motor dreht.

/** Steigung im Messbereich oder, außerhalb, auf den letzten Metern. */
export class Hill {
  constructor() {
    this.reset();
  }

  reset() {
    this.way = 0;
    this.before = null;
    this.air = []; // [m, Höhe in m, Tempo in m/s]
    this.gps = [];
    this.heard = -Infinity;
    this.from = null; // m, hier begann der Messbereich
    this.until = null; // s, bis dahin zählen nach dem Ziel noch Werte
    this.kept = null; // Steigung des fertigen Laufs: { grade }
  }

  /** Der Messbereich beginnt. */
  enter() {
    this.from = this.way - LATE;
    this.until = null;
    this.kept = null;
  }

  /** Der Messbereich ist zu Ende. done = Ziel erreicht, dann bleibt seine Steigung stehen, bis der nächste beginnt. */
  leave(done) {
    if (done && this.before) this.until = this.before.t + AFTER;
    else this.from = null;
  }

  onAir({ t, altitude }) {
    const { before } = this;
    if (altitude === undefined || !before || t - this.heard < PAUSE) return;
    this.heard = t;
    // Im Stand ändert sich der Weg nicht, dort bleiben nur die letzten Werte
    if (this.air[this.air.length - REST]?.[0] === this.way) this.air.splice(-REST, 1);
    this.air.push([this.way + before.speed * Math.min(1.5, Math.max(0, t - before.t)) * (before.speed >= STANDS), altitude, before.speed]);
  }

  onFix(fix) {
    const { before } = this;
    this.before = fix;
    const seconds = before ? fix.t - before.t : 0;
    if (!(seconds > 0 && seconds < 5) || Math.max(fix.speed, before.speed) < STANDS) return;
    this.way += ((fix.speed + before.speed) / 2) * seconds;
    if (fix.altitude !== undefined && !(fix.altitudeSigma > 8)) this.gps.push([this.way, fix.altitude]);
    if (this.from !== null && this.until !== null && fix.t >= this.until) {
      this.kept = { grade: this.since([this.from, this.from]) };
      this.from = null;
    }
    const old = (list, far) => list.findIndex(([way]) => way >= Math.min(this.from ?? Infinity, this.way - far));
    this.air.splice(0, Math.max(0, old(this.air, LAST[0])));
    this.gps.splice(0, Math.max(0, old(this.gps, LAST[1])));
  }

  since([air, gps]) {
    const pressure = this.air.filter(([way]) => way >= air);
    // Der Fahrtwind verändert den Druck im Innenraum mit dem Quadrat des Tempos
    const speeds = pressure.map((p) => p[2]);
    const cabin = speeds.length ? (0.7 * (Math.max(...speeds) ** 2 - Math.min(...speeds) ** 2)) / 900 : 0;
    return combine([gradeOf(pressure, 0.2, cabin), gradeOf(this.gps.filter(([way]) => way >= gps), 1, 0)], ROUGH).grade;
  }

  /** { grade, range }: grade als Anteil, null solange sie zu ungenau ist. range = sie gilt für den Messbereich. */
  view() {
    if (this.kept) return { grade: this.kept.grade, range: true };
    if (this.from !== null) return { grade: this.since([this.from, this.from]), range: true };
    return { grade: this.since(LAST.map((far) => this.way - far)), range: false };
  }
}

/** Leistung in kW aus Tempo, Beschleunigung und Gewicht. Der Sensor spürt auch die Steigung, sie ist damit enthalten. */
export class Effort {
  constructor() {
    this.reset();
  }

  reset() {
    this.at = null;
    this.pull = 0;
    this.now = null;
    this.peak = 0;
  }

  /** kmh und forward (in g) wie im LiveTracker, rpm vom OBD-Adapter, sonst undefined. */
  update(t, { kmh, forward, aligned }, car, load, rpm) {
    const dt = this.at === null ? 0 : Math.min(0.5, Math.max(0, t - this.at));
    this.at = t;
    this.pull += (forward * G - this.pull) * (1 - Math.exp(-dt / CALM));
    this.now = aligned && car ? powerNow(car, load, { speed: kmh / 3.6, pull: this.pull, rpm }) : null;
    if (this.now !== null && kmh >= FAST) this.peak = Math.max(this.peak, this.now);
  }
}
