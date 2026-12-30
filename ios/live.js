// Tempo und G-Kräfte während der Messung, gleich wie LiveTracker.kt in der Android-App.
import { add, dot, len, mul, sub } from './messung';

const G = 9.81;
const ZERO = { x: 0, y: 0, z: 0 };

/**
 * Die Fahrtrichtung lernt die App beim Fahren: Sie vergleicht die GPS-Beschleunigung mit dem Sensor.
 * Neuere Werte zählen mehr, darum passt sie sich an, wenn das Handy umgelegt wird.
 */
export class LiveTracker {
  constructor() {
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
    this.latest = null;
    this.gap = null; // mittlerer Abstand der GPS-Werte in s
    this.forget();
    this.resetPeaks();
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
    if (!this.axes) return;

    const { rest, ahead, side } = this.axes;
    const d = sub(this.smooth, rest);
    const along = dot(d, ahead);
    this.speed = Math.max(0, this.speed + along * dt);
    this.peakForward = Math.max(this.peakForward, along / G);
    this.peakBrake = Math.max(this.peakBrake, -along / G);
    this.peakSide = Math.max(this.peakSide, Math.abs(dot(d, side)) / G);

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

  /** Abstand der GPS-Werte, mit den Zwischenwerten externer Geräte */
  pace(fix) {
    const { latest } = this;
    this.latest = fix;
    if (latest?.source !== fix.source) this.gap = null;
    const apart = latest && latest.source === fix.source ? fix.t - latest.t : 0;
    if (apart > 0 && apart < 3) this.gap = this.gap === null ? apart : this.gap + (apart - this.gap) * 0.1;
  }

  /** Zwischenwert eines externen GPS: Das Tempo ist damit immer frisch, gelernt wird weiter nur einmal pro Sekunde. */
  quick(fix) {
    if (fix.source === 'obd') return;
    this.pace(fix);
    this.speed = fix.speed < 0.4 ? 0 : fix.speed;
    this.peakSpeed = Math.max(this.peakSpeed, this.speed * 3.6);
  }

  onFix(fix) {
    const before = this.lastFix;
    this.lastFix = fix;
    this.pace(fix);
    if (fix.speed < 0.4) this.speed = 0;
    else if (!this.axes) this.speed = fix.speed;
    else this.speed += (fix.speed - this.speed) * 0.5;
    const seconds = before ? fix.t - before.t : 0;
    if (before && seconds > 0 && seconds < 2.5 && this.count >= 5) {
      this.learn(mul(this.sum, 1 / this.count), (fix.speed - before.speed) / seconds, seconds);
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
    // Fahrtrichtung waagerecht ausrichten
    const up = mul(rest, 1 / len(rest));
    const flat = sub(raw, mul(up, dot(raw, up)));
    if (len(flat) < 0.5) return;
    const ahead = mul(flat, 1 / len(flat));
    const side = {
      x: ahead.y * up.z - ahead.z * up.y,
      y: ahead.z * up.x - ahead.x * up.z,
      z: ahead.x * up.y - ahead.y * up.x,
    };
    this.axes = { rest, ahead, side };
  }

  /** forward und right in g, right nach rechts positiv. aligned: Fahrtrichtung ist bekannt. */
  current() {
    // Ohne frisches GPS, etwa im Tunnel, ist das Tempo nicht verlässlich
    const gps = !!this.lastFix && (this.last?.t ?? this.lastFix.t) - this.lastFix.t < 4;
    const base = { source: this.lastFix?.source ?? null, accuracy: this.lastFix?.accuracy, rate: this.gap && 1 / this.gap, boxed: this.boxed, kmh: this.speed * 3.6, gps, aligned: !!this.axes, forward: 0, right: 0 };
    if (this.axes) {
      const d = sub(this.smooth, this.axes.rest);
      base.forward = dot(d, this.axes.ahead) / G;
      base.right = dot(d, this.axes.side) / G;
    }
    return { ...base, peakForward: this.peakForward, peakBrake: this.peakBrake, peakSide: this.peakSide, peakSpeed: this.peakSpeed };
  }
}
