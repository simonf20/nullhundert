// Tempo und G-Kräfte während der Messung, gleich wie LiveTracker.kt in der Android-App.
import { add, dot, gpsLimits, len, mul, sub } from './messung';
import { Pace } from './takt';

const G = 9.81;
const HOLD = 30000; // ms, so lange gilt im Stand der letzte GPS-Wert
const DRIVING = 1.4; // m/s, ab dann zählen die G-Kräfte für die Karte
const CURVE = 1; // m/s², ab dieser Querbeschleunigung laut GPS lernt die App die Fahrtrichtung nicht weiter
const MOVING = 2.5; // m/s, erst ab dann schreibt der Sensor das GPS-Tempo fort
const STEADY = 3; // s, so lange muss das Gerät in gleichmäßiger Fahrt ruhig liegen, dann nimmt die App die übliche Lage an
const CREEP = 1.2; // m/s, langsamer und die Bremse lässt nach: Das Auto steht
const LAG = 0.8; // s, so weit hinkt das Tempo vom GPS beim Bremsen etwa hinterher
const START = 2.5; // s, so lange rechnet der Sensor beim Start aus dem Stand dem GPS voraus
const AHEAD = 2; // s, höchstens so lange nach dem letzten GPS-Wert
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
 * Das Tempo kommt vom GPS. Der Sensor füllt nur in Fahrt die Zeit bis zum nächsten Wert und darf sich nie weit davon entfernen.
 * Die Fahrtrichtung lernt die App beim Fahren: Sie vergleicht die GPS-Beschleunigung mit dem Sensor.
 * Neuere Werte zählen mehr, darum passt sie sich an, wenn das Handy umgelegt wird.
 * Vorher nimmt sie die übliche Lage an, sobald das Gerät ruhig liegt, in Fahrt erst bei gleichmäßigem Tempo geradeaus. Das Gelernte bleibt gespeichert und gilt wieder, sobald es gleich geneigt liegt.
 */
export class LiveTracker {
  constructor() {
    this.signal = { at: 0 }; // GPS für die Statusanzeige, siehe note
    this.pace = new Pace(); // wie oft das GPS Werte liefert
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
    this.base = null; // Letztes gültiges GPS-Tempo: { t, speed, rate }
    this.waiting = null; // Höchste G-Kräfte, seit das GPS zuletzt Fahrt gemeldet hat
    this.smooth = ZERO;
    this.slow = ZERO;
    this.speed = 0;
    this.gain = 0; // Tempogewinn laut Sensor in m/s, gains = [[t, gain]] der letzten Sekunden
    this.gains = [];
    this.braked = -Infinity; // wann es zuletzt spürbar bremste
    this.brake = 0; // m/s², wie stark es zuletzt bremste
    this.pressed = -Infinity; // und bis wann
    this.held = 0; // m/s², so stark bremste es davor
    this.halted = -Infinity; // wann das Auto laut Sensor zum Stehen kam
    this.dense = -Infinity; // letzter Zwischenwert eines externen GPS, das braucht keine Nachhilfe
    this.started = null; // Start aus dem Stand, solange das GPS hinterherhinkt
    this.sum = ZERO;
    this.count = 0;
    this.boxed = false; // Die RaceBox misst die Beschleunigung
    this.seen = 0; // Uhrzeit des letzten GPS-Werts
    this.refuted = false; // Die angenommene Richtung war in Fahrt falsch, dann hilft nur Lernen
    this.straight = true; // zuletzt keine Kurve
    this.forget();
    this.resetPeaks();
  }

  /**
   * Von vorn. War gerade noch GPS da, liegt das Handy noch gleich und die gelernte Fahrtrichtung gilt weiter.
   * Mit renew, also beim Start der Messung, bestimmt die App im Stand die Ruhelage immer neu. In Fahrt ginge das nicht, dort bleibt sie.
   */
  restart(renew) {
    const { w, wa, waa, wm, wam, axes, guessed, refuted, boxed, speed } = this;
    const same = Date.now() - this.seen < 60000;
    this.reset();
    if (!same) return;
    this.boxed = boxed;
    // Auch die alte Ausgleichsgerade zählt dann nicht mehr, sonst gälte die alte Richtung gleich wieder
    if (!(renew && speed < MOVING)) Object.assign(this, { w, wa, waa, wm, wam, axes, guessed, refuted });
  }

  dropForces() {
    this.waiting = null;
    this.peakForward = 0;
    this.peakBrake = 0;
    this.peakSide = 0;
    this.peakLeft = 0;
    this.peakRight = 0;
  }

  resetPeaks() {
    this.dropForces();
    this.peakSpeed = this.speed * 3.6; // km/h
  }

  /** Ab jetzt misst ein anderer Sensor. Die Fahrtrichtung wird neu gelernt, die Höchstwerte bleiben. */
  moved(boxed = false) {
    this.boxed = boxed;
    this.refuted = false;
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
    this.wanted = false; // Von Hand gewünscht, dann bleibt auch die angenommene Richtung gespeichert
    this.missed = 0; // So oft passte der Sensor zuletzt nicht zum GPS
    this.calmSince = null;
    this.guessed = false; // Die Richtung ist in Fahrt nur angenommen
  }

  /** Von Hand kalibrieren: vergisst das Gelernte und richtet sich im Stand neu aus. In Fahrt lernt die App beim nächsten Beschleunigen. */
  calibrate() {
    this.moved(this.boxed);
    if (this.keeps) this.saved = { ...this.saved, [this.boxed ? 'box' : 'phone']: undefined };
    this.wanted = true;
  }

  /** Gleichmäßige Fahrt geradeaus: Dann wirkt nur die Schwerkraft, und die Ruhelage lässt sich auch ohne Stillstand bestimmen. */
  steady(s) {
    return !this.refuted && this.base && s.t - this.base.t < 2 && Math.abs(this.base.rate) < 0.6 && this.straight && s.t - this.calmSince >= STEADY;
  }

  /** Liegt das Gerät ruhig, gilt die gespeicherte Richtung wieder, wenn die Neigung passt, sonst die übliche Lage. */
  settle(s) {
    if (!this.calm(s)) return;
    const known = this.keeps && this.saved[this.boxed ? 'box' : 'phone'];
    if (known && angle(known.rest, this.slow) < 10) this.axes = axesOf(this.slow, known.ahead);
    else if (this.speed < MOVING || !this.keeps || this.steady(s)) { // Manche Demo beginnt in Fahrt
      this.guessed = this.keeps && this.speed >= MOVING;
      // RaceBox: x zeigt nach vorn. Handy in der Halterung: Der Rücken zeigt nach vorn, flach liegend die Oberkante.
      const front = this.boxed ? { x: 1, y: 0, z: 0 } : Math.abs(this.slow.z) < 0.8 * len(this.slow) ? { x: 0, y: 0, z: -1 } : { x: 0, y: 1, z: 0 };
      this.axes = axesOf(this.slow, front);
      Object.assign(this, { w: 0, wa: 0, waa: 0, wm: ZERO, wam: ZERO }); // Aus einer anderen Lage gelernt
      if (this.wanted && !this.guessed) this.keep();
    }
    if (!this.axes) return;
    this.map()?.mark();
    this.wanted = false;
  }

  /** Ob das Gerät seit 1,5 s ruhig liegt. Etwas Zittern in der Hand ist erlaubt. Gleichmäßiges Bremsen oder Beschleunigen sieht für den Sensor auch ruhig aus, das verrät das GPS. */
  calm(s) {
    const pulls = this.base && s.t - this.base.t < 3 && Math.abs(this.base.rate) > 1;
    const calm = !pulls && len(sub(this.smooth, this.slow)) < 0.5 && Math.abs(len(this.slow) - G) < 0.6;
    if (!calm) this.calmSince = null;
    else if (this.calmSince === null) this.calmSince = s.t;
    return calm && s.t - this.calmSince >= 1.5;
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
    // Im Stand anders hingelegt oder in die Hand genommen: Die alte Ruhelage stimmt nicht mehr
    if (this.calm(s) && this.speed < MOVING && angle(this.axes.rest, this.slow) > 10) return this.forget();

    const { rest, ahead, side } = this.axes;
    const d = sub(this.smooth, rest);
    const along = dot(d, ahead);
    this.predict(s.t, along, dt);
    const across = dot(d, side) / G;
    this.waiting ??= { t: s.t, gas: 0, brake: 0, left: 0, right: 0 };
    const w = this.waiting;
    w.gas = Math.max(w.gas, along / G);
    w.brake = Math.max(w.brake, -along / G);
    w.left = Math.max(w.left, -across);
    w.right = Math.max(w.right, across);
    if (this.base?.speed > MOVING && s.t - this.base.t < 4) this.countPeaks();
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
    return undefined;
  }

  /** Höchstwerte zählen erst, wenn das GPS bestätigt, dass das Auto fährt. */
  countPeaks() {
    const w = this.waiting;
    this.waiting = null;
    if (!w) return;
    this.peakForward = Math.max(this.peakForward, w.gas);
    this.peakBrake = Math.max(this.peakBrake, w.brake);
    this.peakLeft = Math.max(this.peakLeft, w.left);
    this.peakRight = Math.max(this.peakRight, w.right);
    this.peakSide = Math.max(this.peakSide, w.left, w.right);
  }

  /** Die Messung hat einen Start aus dem Stand erkannt. Der Sensor merkt ihn rund eine Sekunde vor dem GPS. */
  launch(t) {
    if (!this.axes || this.speed > MOVING) return;
    this.started = t;
    this.speed = Math.max(0, this.since(t));
  }

  /** Tempogewinn in m/s laut Sensor seit t */
  since(t) {
    const from = this.gains.find(([at]) => at >= t);
    return from ? this.gain - from[1] : 0;
  }

  /** Schreibt das Tempo bis zum nächsten GPS-Wert fort. Je stärker es zuletzt im GPS stieg oder fiel, desto weiter darf es sich entfernen. */
  predict(t, along, dt) {
    const change = along * dt;
    this.gain += change;
    this.gains.push([t, this.gain]);
    if (this.gains[0][0] < t - 6) this.gains.splice(0, this.gains.findIndex(([at]) => at >= t - 5));
    if (along < -0.5) this.braked = t;
    this.brake = Math.max(-along, this.brake * Math.exp(-dt));
    if (along < -0.6 * this.brake) this.pressed = t;
    const { base } = this;
    if (!base) return;
    const age = t - base.t;
    if (this.started !== null && t - this.started < START && base.speed < MOVING) {
      this.speed = Math.max(0, this.speed + change);
      return;
    }
    if (age > AHEAD || (base.speed < MOVING && t - this.dense < 0.5)) return;
    // Anhalten: Das GPS meldet den Stillstand erst bis zu zwei Sekunden später und nennt bis dahin ein zu hohes Tempo.
    // Im Stillstand endet die Verzögerung schlagartig. Löst jemand nur die Bremse, dauert das länger.
    const sudden = this.brake > 0.8 && t - this.pressed < 0.15 * Math.log(2.4 * this.brake) + 0.12 && this.speed < CREEP + LAG * this.brake;
    if (this.speed > 0 && along > -0.25 && t - this.braked < 0.5 && (this.speed < CREEP || sudden)) {
      this.speed = 0;
      this.halted = t;
      this.held = this.brake;
    }
    if (t - this.halted < 2) return;
    if (base.speed < MOVING) {
      // So langsam darf der Sensor das Tempo nur senken, sonst liefe es in der Hand davon
      if (change < 0) this.speed = Math.max(0, this.speed + change);
      return;
    }
    const reach = (Math.max(0, age) + 0.5) * (2 + 1.8 * Math.abs(base.rate));
    this.speed = Math.max(0, base.speed - reach, Math.min(base.speed + reach, this.speed + change));
  }

  /** Zwischenwert eines externen GPS: Das Tempo ist damit immer frisch, gelernt wird weiter nur einmal pro Sekunde. */
  quick(fix) {
    if (fix.source === 'obd') return;
    this.started = null;
    this.halted = -Infinity;
    this.dense = fix.t;
    this.pace.add(fix.t);
    this.seen = Date.now();
    this.speed = fix.speed < 0.4 ? 0 : fix.speed;
    this.base = { t: fix.t, speed: fix.speed, rate: this.base?.rate ?? 0 };
    this.peakSpeed = Math.max(this.peakSpeed, this.speed * 3.6);
  }

  onFix(fix) {
    this.pace.add(fix.t);
    this.note(fix, Date.now());
    this.map()?.confirm(!fix.guess && fix.speed > DRIVING);
    const before = this.lastFix;
    this.lastFix = fix;
    this.seen = Date.now();
    const seconds = before ? fix.t - before.t : 0;
    const rate = (fix.speed - (before?.speed ?? 0)) / seconds;
    if (!fix.guess) {
      this.speed = this.blend(fix);
      this.base = { t: fix.t, speed: fix.speed, rate: before && !before.guess && seconds > 0 && seconds < 2.5 ? rate : 0 };
      if (fix.speed > MOVING) this.countPeaks();
      else if (fix.speed < 0.4 || fix.t - this.waiting?.t > 3) this.waiting = null; // Im Stand oder in der Hand bewegt
    } else if (!this.base || fix.t - this.base.t > 4) this.speed = 0; // Tempo unbekannt
    // Ohne gültiges Tempo oder mit einem Sprung im GPS stimmt der Vergleich nicht
    if (before && !before.guess && !fix.guess && seconds > 0 && seconds < 2.5 && this.count >= 5 && Math.abs(rate) < 15) {
      const mean = mul(this.sum, 1 / this.count);
      // In Kurven zieht es zur Seite. Fällt das mit Gas oder Bremse zusammen, würde sich die gelernte Richtung verdrehen
      const turn = before.course === undefined || fix.course === undefined ? 0 : ((fix.course - before.course + 540) % 360) - 180;
      this.straight = !(((Math.abs(turn) * Math.PI) / 180 / seconds) * fix.speed > CURVE);
      if (this.straight) this.learn(mean, rate, seconds);
      this.check(mean, rate);
    }
    if (this.speed * 3.6 > this.peakSpeed) this.peakSpeed = Math.min(this.speed, fix.speed + 1) * 3.6;
    this.sum = ZERO;
    this.count = 0;
  }

  /** Tempo nach einem neuen GPS-Wert. Er kommt etwas verspätet, der Sensor kennt, was seitdem geschah. */
  blend(fix) {
    if (fix.speed < 0.4 && !(this.started !== null && fix.t - this.started < 1.5)) {
      this.started = null;
      return 0;
    }
    if (!this.axes) return fix.speed;
    const { t } = this.last;
    const late = Math.min(1.5, Math.max(0, t - fix.t));
    const since = late > 0.02 ? Math.max(-12 * late, Math.min(12 * late, this.since(fix.t))) : 0;
    if (this.started !== null && t - this.started < START && fix.speed < this.speed && fix.speed < MOVING) return this.speed;
    this.started = null;
    // Gerade laut Sensor angehalten, das GPS hinkt noch nach
    if (t - this.halted < 2 && fix.speed < CREEP + Math.max(0, 1.5 - (t - this.halted)) * this.held) return 0;
    if (fix.speed < MOVING) {
      return Math.max(0, fix.speed + Math.min(0, since));
    }
    this.halted = -Infinity;
    const now = Math.max(0, fix.speed + since);
    return this.base?.speed >= MOVING ? (this.speed + now) / 2 : now;
  }

  /** Passt der Sensor mehrmals nacheinander nicht zum GPS, liegt das Gerät anders als gedacht. */
  check(mean, rate) {
    if (!this.axes) return;
    // Eine nur angenommene Richtung muss sich schon bei mäßigem Gas oder Bremsen bewähren
    const off = Math.abs(dot(sub(mean, this.axes.rest), this.axes.ahead) - rate) > (this.guessed ? 1.5 : 3);
    this.missed = off ? this.missed + 1 : 0;
    if (this.missed < (this.guessed ? 2 : 4)) return;
    this.refuted = this.guessed;
    this.forget();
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
    else if (angle(this.axes.ahead, axes.ahead) > 25) {
      // Bis hierher war die Richtung nur angenommen, auch die Höchstwerte stimmen nicht
      this.map()?.back();
      this.dropForces();
    }
    this.axes = axes;
    this.guessed = false;
    this.refuted = false;
    this.wanted = false;
    this.keep();
  }

  /** Merkt sich einen GPS-Wert für die Statusanzeige. Ein Wechsel von Genauigkeit oder Quelle zählt erst, wenn er ein paar Sekunden anhält. */
  note(fix, now) {
    const s = this.signal;
    const source = fix.source ?? null;
    const level = fix.accuracy === undefined ? 0 : gpsLimits(source).filter((limit) => fix.accuracy > limit).length; // 0 = gut, 1 = ungenau, 2 = zählt nicht
    if (!this.status(now).on) this.signal = { at: now, still: fix.speed < 0.5, level, source, accuracy: fix.accuracy, satellites: fix.satellites };
    else {
      s.satellites = fix.satellites;

      s.at = now;
      s.still = fix.speed < 0.5;
      s.accuracy = fix.accuracy === undefined || s.accuracy === undefined || source !== s.source ? fix.accuracy : s.accuracy * 0.7 + fix.accuracy * 0.3;
      if (level === s.level) s.levelSince = undefined;
      else if (now - (s.levelSince ??= now) >= (level > s.level ? 5000 : 2000)) {
        s.level = level;
        s.levelSince = undefined;
      }
      if (source === s.source) s.sourceSince = undefined;
      else if (now - (s.sourceSince ??= now) >= 3000) {
        s.source = source;
        s.sourceSince = undefined;
      }
    }
  }

  /** GPS für die Statusanzeige, entprellt: { on, good, fair, source, accuracy, satellites }. fair = ungenau, wird aber noch gewertet. satellites kennt nur ein externes GPS. Im Stand meldet sich das GPS seltener, dann gilt der letzte Wert länger. */
  status(now = Date.now()) {
    const { at, still, level, source, accuracy, satellites } = this.signal;
    const on = at > 0 && now - at < (still ? HOLD : 6000);
    return on ? { on, good: level === 0, fair: level === 1, source, accuracy, satellites } : { on: false, good: false, fair: false, source: null };
  }

  /** forward und right in g, right nach rechts positiv. aligned: Fahrtrichtung ist bekannt. settling: Die App bestimmt sie gerade, in Fahrt nur, bis eine angenommene Richtung widerlegt ist. */
  current() {
    // Ohne frisches GPS, etwa im Tunnel, ist das Tempo nicht verlässlich. Im Stand kommen die Werte seltener.
    const gps = !!this.lastFix && (this.last?.t ?? this.lastFix.t) - this.lastFix.t < (this.speed < 0.5 ? HOLD / 1000 : 4);
    const status = this.status();
    const base = { status: status.on ? { ...status, rate: this.pace.rate(this.last?.t ?? this.lastFix?.t) } : status, source: this.lastFix?.source ?? null, accuracy: this.lastFix?.accuracy, boxed: this.boxed, kmh: this.speed * 3.6, gps, aligned: !!this.axes, settling: !this.axes && !!this.last && (this.speed < MOVING || !this.refuted), forward: 0, right: 0 };
    if (this.axes) {
      const d = sub(this.smooth, this.axes.rest);
      base.forward = dot(d, this.axes.ahead) / G;
      base.right = dot(d, this.axes.side) / G;
    }
    return { ...base, peakForward: this.peakForward, peakBrake: this.peakBrake, peakSide: this.peakSide, peakLeft: this.peakLeft, peakRight: this.peakRight, peakSpeed: this.peakSpeed, map: this.shownMap()?.points ?? [] };
  }
}
