// Tempo und G-Kräfte während der Messung, gleich wie LiveTracker.kt in der Android-App.
import { add, dot, len, mul, sub } from './messung';

const G = 9.81;
const HOLD = 15000; // ms, so lange gilt im Stand der letzte GPS-Wert
const DRIVING = 1.4; // m/s, ab dann zählen die G-Kräfte für die Karte
const EXACT = 15; // m, wie MAX_ACCURACY in laeufe.js
const ZERO = { x: 0, y: 0, z: 0 };
const angle = (a, b) => (Math.acos(Math.min(1, Math.max(-1, dot(a, b) / len(a) / len(b)))) * 180) / Math.PI;

/** Achsen des Autos aus der Lage im Stand (rest) und einer ungefähren Richtung nach vorn. null, wenn die nach oben zeigt. */
function axesOf(rest, front) {
  const up = mul(rest, 1 / len(rest));
  const flat = sub(front, mul(up, dot(front, up)));
  if (len(flat) < 0.5) return null;
  const ahead = mul(flat, 1 / len(flat));
  const side = {
    x: ahead.y * up.z - ahead.z * up.y,
    y: ahead.z * up.x - ahead.x * up.z,
    z: ahead.x * up.y - ahead.y * up.x,
  };
  return { rest, ahead, side };
}

/**
 * Die Fahrtrichtung lernt die App beim Fahren: Sie vergleicht die GPS-Beschleunigung mit dem Sensor.
 * Neuere Werte zählen mehr, darum passt sie sich an, wenn das Handy umgelegt wird.
 * Das Gelernte bleibt gespeichert und gilt wieder, sobald das Gerät gleich geneigt liegt. Von Hand geht es im Stand, siehe calibrate.
 */
export class LiveTracker {
  constructor() {
    this.signal = { at: 0 }; // GPS für die Statusanzeige, siehe note
    this.map = () => null; // Karte der G-Kräfte, in die gerade gezeichnet wird, sonst null
    this.shownMap = () => null;
    this.saved = {}; // Zuletzt gelernte Achsen, je Sensor: { phone, box }
    this.onSaved = null;
    this.keeps = true; // false in der Demo: Ihre Werte gelten nicht für das Handy
    this.reset();
  }

  reset() {
    this.last = null;
    this.lastFix = null;
    this.smooth = ZERO;
    this.slow = ZERO;
    this.speed = 0;
    this.sum = ZERO;
    this.count = 0;
    this.boxed = false; // Die RaceBox misst die Beschleunigung
    this.seen = 0; // Uhrzeit des letzten GPS-Werts
    this.forget();
    this.resetPeaks();
  }

  /** Von vorn, etwa beim Start der Messung. War gerade noch GPS da, liegt das Handy noch gleich und die gelernte Fahrtrichtung gilt weiter. */
  restart() {
    const { w, wa, waa, wm, wam, axes, boxed } = this;
    const same = Date.now() - this.seen < 60000;
    this.reset();
    if (same) Object.assign(this, { w, wa, waa, wm, wam, axes, boxed });
  }

  resetPeaks() {
    this.peakForward = 0;
    this.peakBrake = 0;
    this.peakSide = 0;
    this.peakSpeed = this.speed * 3.6; // km/h
  }

  /** Ab jetzt misst ein anderer Sensor. Die Fahrtrichtung wird neu gelernt, die Höchstwerte bleiben. */
  moved(boxed = false) {
    this.boxed = boxed;
    this.last = null;
    this.sum = ZERO;
    this.count = 0;
    this.forget();
  }

  forget() {
    this.w = 0;
    this.wa = 0;
    this.waa = 0;
    this.wm = ZERO;
    this.wam = ZERO;
    this.axes = null; // rest, ahead, side
    this.offSince = null;
    this.wanted = false; // Im Stand kalibrieren, sobald das Gerät ruhig liegt
    this.calmSince = null;
  }

  /** Von Hand kalibrieren: vergisst das Gelernte und richtet sich im Stand neu aus. In Fahrt lernt die App beim nächsten Beschleunigen. */
  calibrate() {
    this.moved(this.boxed);
    if (this.keeps) this.saved = { ...this.saved, [this.boxed ? 'box' : 'phone']: undefined };
    this.wanted = true;
  }

  /** Liegt das Gerät ruhig, gilt die gespeicherte Richtung wieder, wenn die Neigung passt, oder auf Wunsch die übliche Lage. */
  settle(s) {
    const calm = len(sub(this.smooth, this.slow)) < 0.3 && Math.abs(len(this.slow) - G) < 0.6;
    if (!calm) this.calmSince = null;
    else if (this.calmSince === null) this.calmSince = s.t;
    if (!calm || s.t - this.calmSince < 1.5) return;
    const known = this.keeps && this.saved[this.boxed ? 'box' : 'phone'];
    if (known && angle(known.rest, this.slow) < 10) this.axes = axesOf(this.slow, known.ahead);
    else if (this.wanted && this.speed === 0) {
      // RaceBox: x zeigt nach vorn. Handy in der Halterung: Der Rücken zeigt nach vorn, flach liegend die Oberkante.
      const front = this.boxed ? { x: 1, y: 0, z: 0 } : Math.abs(this.slow.z) < 0.8 * len(this.slow) ? { x: 0, y: 0, z: -1 } : { x: 0, y: 1, z: 0 };
      this.axes = axesOf(this.slow, front);
      this.keep();
    }
    if (this.axes) this.wanted = false;
  }

  /** Speichert die Achsen, wenn sie sich spürbar geändert haben. */
  keep() {
    if (!this.keeps || !this.axes) return;
    const key = this.boxed ? 'box' : 'phone';
    const old = this.saved[key];
    if (old && angle(old.rest, this.axes.rest) < 4 && angle(old.ahead, this.axes.ahead) < 4) return;
    this.saved = { ...this.saved, [key]: { rest: this.axes.rest, ahead: this.axes.ahead } };
    this.onSaved?.(this.saved);
  }

  onImu(s) {
    const before = this.last;
    this.last = s;
    if (!before) {
      this.smooth = s;
      this.slow = s;
      return;
    }
    const dt = Math.min(0.1, Math.max(0, s.t - before.t));
    this.smooth = add(this.smooth, mul(sub(s, this.smooth), 1 - Math.exp(-dt / 0.15)));
    this.slow = add(this.slow, mul(sub(s, this.slow), 1 - Math.exp(-dt / 2)));
    this.sum = add(this.sum, s);
    this.count++;
    if (!this.axes) this.settle(s);
    if (!this.axes) return;

    const { rest, ahead, side } = this.axes;
    const d = sub(this.smooth, rest);
    const along = dot(d, ahead);
    this.speed = Math.max(0, this.speed + along * dt);
    this.peakForward = Math.max(this.peakForward, along / G);
    this.peakBrake = Math.max(this.peakBrake, -along / G);
    this.peakSide = Math.max(this.peakSide, Math.abs(dot(d, side)) / G);
    // Starke Kräfte nach oben oder unten kommen nicht vom Fahren, dann bewegt jemand das Handy
    if (this.offSince === null && Math.abs(dot(d, rest)) / len(rest) < 0.4 * G) this.map()?.add(dot(d, side) / G, along / G, this.lastFix?.speed > DRIVING);

    // Handy umgelegt: neu lernen. Beim Beschleunigen wirkt mehr als nur die Schwerkraft, dann liegt es noch richtig.
    if (len(sub(this.slow, rest)) > 5 && Math.abs(len(this.slow) - len(rest)) < 1) {
      if (this.offSince === null) this.offSince = s.t;
      if (s.t - this.offSince > 2) {
        this.forget();
        this.resetPeaks();
      }
    } else {
      this.offSince = null;
    }
  }

  /** Zwischenwert eines externen GPS: Das Tempo ist damit immer frisch, gelernt wird weiter nur einmal pro Sekunde. */
  quick(fix) {
    if (fix.source === 'obd') return;
    this.seen = Date.now();
    this.speed = fix.speed < 0.4 ? 0 : fix.speed;
    this.peakSpeed = Math.max(this.peakSpeed, this.speed * 3.6);
  }

  onFix(fix) {
    this.note(fix, Date.now());
    this.map()?.confirm(!fix.guess && fix.speed > DRIVING);
    const before = this.lastFix;
    this.lastFix = fix;
    this.seen = Date.now();
    if (fix.speed < 0.4) this.speed = 0;
    else if (!this.axes) this.speed = fix.speed;
    else this.speed += (fix.speed - this.speed) * 0.5;
    const seconds = before ? fix.t - before.t : 0;
    const rate = (fix.speed - (before?.speed ?? 0)) / seconds;
    // Ohne gültiges Tempo oder mit einem Sprung im GPS stimmt der Vergleich nicht
    if (before && !before.guess && !fix.guess && seconds > 0 && seconds < 2.5 && this.count >= 5 && Math.abs(rate) < 15) {
      this.learn(mul(this.sum, 1 / this.count), rate, seconds);
    }
    if (this.speed * 3.6 > this.peakSpeed) this.peakSpeed = Math.min(this.speed, fix.speed + 1) * 3.6;
    this.sum = ZERO;
    this.count = 0;
  }

  learn(mean, rate, seconds) {
    const keep = Math.exp(-seconds / 120);
    this.w = this.w * keep + seconds;
    this.wa = this.wa * keep + rate * seconds;
    this.waa = this.waa * keep + rate * rate * seconds;
    this.wm = add(mul(this.wm, keep), mul(mean, seconds));
    this.wam = add(mul(this.wam, keep), mul(mean, rate * seconds));

    const spread = this.waa - (this.wa * this.wa) / this.w;
    if (spread < 8) return;
    const slope = mul(sub(this.wam, mul(this.wm, this.wa / this.w)), 1 / spread);
    if (len(slope) < 0.4 || len(slope) > 1.8) return;
    const raw = mul(slope, 1 / len(slope));
    const rest = sub(mul(this.wm, 1 / this.w), mul(raw, this.wa / this.w));
    const axes = axesOf(rest, raw);
    if (!axes) return;
    if (!this.axes) this.map()?.mark();
    else if (angle(this.axes.ahead, axes.ahead) > 25) this.map()?.back(); // Bis hierher war die Richtung nur angenommen
    this.axes = axes;
    this.wanted = false;
    this.keep();
  }

  /** Merkt sich einen GPS-Wert für die Statusanzeige. Ein Wechsel von Genauigkeit oder Quelle zählt erst, wenn er ein paar Sekunden anhält. */
  note(fix, now) {
    const s = this.signal;
    const fine = fix.accuracy === undefined || fix.accuracy <= EXACT;
    const source = fix.source === 'obd' ? null : fix.source ?? null;
    if (!this.status(now).on) this.signal = { at: now, still: fix.speed < 0.5, good: fine, source, accuracy: fix.accuracy, satellites: fix.satellites, t: fix.t };
    else {
      s.satellites = fix.satellites;
      const gap = fix.t - s.t;
      if (gap > 0) s.gap = s.gap ? s.gap * 0.8 + gap * 0.2 : gap; // s zwischen zwei Werten
      s.t = fix.t;
      s.at = now;
      s.still = fix.speed < 0.5;
      s.accuracy = fix.accuracy === undefined || s.accuracy === undefined || source !== s.source ? fix.accuracy : s.accuracy * 0.7 + fix.accuracy * 0.3;
      if (fine === s.good) s.goodSince = undefined;
      else if (now - (s.goodSince ??= now) >= (s.good ? 5000 : 2000)) {
        s.good = fine;
        s.goodSince = undefined;
      }
      if (source === s.source) s.sourceSince = undefined;
      else if (now - (s.sourceSince ??= now) >= 3000) {
        s.source = source;
        s.sourceSince = undefined;
      }
    }
  }

  /** GPS für die Statusanzeige, entprellt: { on, good, source, accuracy, satellites, rate }. satellites kennt nur ein externes GPS, rate ist die Zahl der Werte pro Sekunde. Im Stand meldet sich das GPS seltener, dann gilt der letzte Wert länger. */
  status(now = Date.now()) {
    const { at, still, good, source, accuracy, satellites, gap } = this.signal;
    const on = at > 0 && now - at < (still ? HOLD : 6000);
    return on ? { on, good, source, accuracy, satellites, rate: gap && Math.max(1, Math.round(1 / gap)) } : { on: false, good: false, source: null };
  }

  /** forward und right in g, right nach rechts positiv. aligned: Fahrtrichtung ist bekannt. */
  current() {
    // Ohne frisches GPS, etwa im Tunnel, ist das Tempo nicht verlässlich. Im Stand kommen die Werte seltener.
    const gps = !!this.lastFix && (this.last?.t ?? this.lastFix.t) - this.lastFix.t < (this.speed < 0.5 ? HOLD / 1000 : 4);
    const base = { status: this.status(), source: this.lastFix?.source ?? null, accuracy: this.lastFix?.accuracy, boxed: this.boxed, kmh: this.speed * 3.6, gps, aligned: !!this.axes, forward: 0, right: 0 };
    if (this.axes) {
      const d = sub(this.smooth, this.axes.rest);
      base.forward = dot(d, this.axes.ahead) / G;
      base.right = dot(d, this.axes.side) / G;
    }
    return { ...base, peakForward: this.peakForward, peakBrake: this.peakBrake, peakSide: this.peakSide, peakSpeed: this.peakSpeed, map: this.shownMap()?.points ?? [] };
  }
}
