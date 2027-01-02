// Messlogik, gleich wie in der Android-App (Measurer.kt und RunAnalyzer.kt).
// Änderungen bitte immer in beiden Apps machen.
// Zeiten in Sekunden, Beschleunigung in m/s², Geschwindigkeit in m/s.
import { shown, unitName } from './einheit';
import { decimal, t as text } from './sprache';

/** Abschnitt in km/h. from = 0 heißt: ab Stillstand. Ist to kleiner als from, geht es ums Bremsen. */
export function makeSplit(from, to) {
  return {
    key: `${from}-${to}`, from, to, brakes: to < from,
    /** Name in der gewählten Einheit */
    get label() {
      return `${shown(from)}-${shown(to)}`;
    },
    /** Name mit Einheit */
    get title() {
      return `${this.label} ${unitName()}`;
    },
  };
}

const MILE = 1609.344; // m
const FOOT = 0.3048; // m
export const WAY_UNITS = { m: 1, mi: MILE, ft: FOOT };
const NAMES = [[MILE / 8, '⅛ Meile'], [MILE / 4, '¼ Meile'], [MILE / 2, '½ Meile'], [MILE, '1 Meile']];

/** Strecken heißen so, wie sie eingegeben wurden: in Metern, Meilen oder Fuß. Woran man das erkennt: Nur dort ist die Zahl rund. */
function wayName(meters) {
  const name = NAMES.find(([m]) => Math.abs(m - meters) < 0.5);
  if (name) return text(name[1]);
  const round = (value) => Math.abs(value - Math.round(value)) < 1e-4;
  if (round(meters)) return `${Math.round(meters)} m`;
  if (round((meters / MILE) * 100)) return `${decimal(meters / MILE, 2).replace(/0$/, '')} ${text('Meilen')}`;
  return round(meters / FOOT) ? `${Math.round(meters / FOOT)} ft` : `${Math.round(meters)} m`;
}

/** Strecke aus dem Stand als Ziel. Gemessen wird sie nicht eigens, Zeit und Tempo ergeben sich aus der Kurve des Laufs. */
export function makeDistance(meters) {
  return {
    key: `m${meters}`, meters, from: 0, to: 0, brakes: false,
    get label() {
      return wayName(meters);
    },
    get title() {
      return this.label;
    },
  };
}
export const DEFAULT_DISTANCES = [MILE / 8, MILE / 4].map(makeDistance);

const SPEEDS = [[0, 50], [0, 100], [0, 200], [60, 100], [80, 120], [100, 200], [100, 0]].map(([from, to]) => makeSplit(from, to));
export const DEFAULT_SPLITS = [...SPEEDS.filter((s) => !s.brakes), ...DEFAULT_DISTANCES, ...SPEEDS.filter((s) => s.brakes)];
/** Seit 1.28.2 in jeder Liste, auch in bestehenden */
export const NEW_SPLITS = [makeSplit(0, 200), makeSplit(60, 100)];

/** Was die Messung selbst auswertet: nur Tempo. Daran erkennt sie einen Lauf, darum gehört immer eine Zeit ab 0 dazu. */
export function measured(splits) {
  const speeds = splits.filter((s) => !s.meters);
  return speeds.some((s) => s.from === 0 && !s.brakes) ? speeds : [...speeds, ...SPEEDS.slice(0, 2)];
}

/** Abweichung des GPS in m, je nach Quelle: bis zum ersten Wert ist sie gut, bis zum zweiten wird noch gewertet. Handys erreichen unter freiem Himmel etwa 5 m, externe Geräte etwa 1 m. */
export const gpsLimits = (source) => (source && source !== 'obd' ? [3, 8] : [10, 15]);

const STANDING_HISTORY = 4;
const DRIVING_HISTORY = 180;
const AIR_HISTORY = 300;
const LONGEST = 240; // s, Notbremse, falls das Ende eines Laufs nicht erkannt wird
const LEAD = 5; // so viele Sekunden vor dem Gasgeben fließen mit ein
const MIN_CHANGE = 1.5;
const STILL = 0.8;
const SILENT = 6; // s, so lange darf das GPS nach dem Start oder im Lauf schweigen
/** Ab welcher Beschleunigung in m/s² das Anfahren erkannt wird. Die Zeit zählt davon unabhängig ab dem ersten Anrollen. */
export const LAUNCH = { high: 1.2, normal: 2, low: 3 };
const ONSET = 0.3;

const ZERO = { x: 0, y: 0, z: 0 };
export const add = (a, b) => ({ x: a.x + b.x, y: a.y + b.y, z: a.z + b.z });
export const sub = (a, b) => ({ x: a.x - b.x, y: a.y - b.y, z: a.z - b.z });
export const mul = (a, f) => ({ x: a.x * f, y: a.y * f, z: a.z * f });
export const dot = (a, b) => a.x * b.x + a.y * b.y + a.z * b.z;
export const len = (a) => Math.sqrt(dot(a, a));

function mean(list, from = 0, to = list.length) {
  let x = 0;
  let y = 0;
  let z = 0;
  for (let i = from; i < to; i++) {
    x += list[i].x;
    y += list[i].y;
    z += list[i].z;
  }
  return { x: x / (to - from), y: y / (to - from), z: z / (to - from) };
}

// Anteil quer zur Schwerkraft, also in der Fahrbahnebene
function flatten(v, rest) {
  const d = sub(v, rest);
  const up = mul(rest, 1 / len(rest));
  return sub(d, mul(up, dot(d, up)));
}

/** Verfolgt, wie das Tempo steigt (sign = 1) oder fällt (sign = -1), und meldet das Ende. */
class Trend {
  constructor(sign, onDone) {
    this.sign = sign;
    this.onDone = onDone;
    this.reset();
  }

  reset(fix = null) {
    this.from = fix;
    this.peak = fix;
    this.still = 0;
  }

  get active() {
    return !!this.from && this.sign * (this.peak.speed - this.from.speed) > MIN_CHANGE;
  }

  add(fix) {
    const { sign, from: first, peak: last } = this;
    if (!first) return this.reset(fix);
    // Gleichmäßige Fahrt: Beginn mitschieben
    if (!this.active && sign * (fix.speed - first.speed) < 0.5) return this.reset(fix);
    if (sign * (fix.speed - last.speed) > 0) this.peak = fix;
    this.still = sign < 0 && fix.speed < STILL ? this.still + 1 : 0;

    const turned = sign * (last.speed - fix.speed) > Math.max(1, 2 * fix.sigma);
    if (turned || this.still >= 2 || fix.t - first.t > DRIVING_HISTORY - LEAD - 2) {
      const end = this.peak;
      const done = this.active;
      this.reset(fix);
      if (done) this.onDone(first, end);
    }
  }
}

/** Mittlere Beschleunigung in m/s². */
const meanAccel = (split, timing) => (split.to - split.from) / 3.6 / timing.seconds;

/** Erkennt Stillstand, Start und Ende eines Laufs. splits() liefert die gewünschten Abschnitte, trigger() einen Wert aus LAUNCH. */
export class Measurer {
  constructor(splits, onPhase, onRun, trigger = () => LAUNCH.normal) {
    this.splits = splits;
    this.trigger = trigger;
    this.onPhase = onPhase;
    this.onRun = onRun;
    this.phase = 'OFF';
    this.count = 0;
    this.rise = new Trend(1, (from, peak) => this.evaluateRise(from, peak));
    this.fall = new Trend(-1, (from, bottom) => this.evaluateFall(from, bottom));
    this.clear();
  }

  clear() {
    this.samples = [];
    this.fixes = [];
    this.air = []; // Luftdruck und Höhe, nur für die Aufzeichnung
    this.gravity = null;
    this.overSince = null;
    this.rise.reset();
    this.fall.reset();
  }

  change(next) {
    if (next === this.phase) return;
    this.phase = next;
    this.onPhase(next);
  }

  begin() {
    this.clear();
    this.change('NO_GPS');
  }

  stop() {
    this.clear();
    this.change('OFF');
  }

  onImu(s) {
    if (this.phase === 'OFF') return;
    this.samples.push(s);
    if (this.phase !== 'RUNNING') {
      const limit = s.t - (this.phase === 'READY' ? STANDING_HISTORY : DRIVING_HISTORY);
      // Blockweise kürzen, das ist schneller als bei jedem Wert
      if (this.samples[0].t < limit - 1) this.samples.splice(0, this.samples.findIndex((q) => q.t >= limit));
    }
    if (this.phase === 'READY') this.watchForStart(s);
    else if (this.phase === 'RUNNING') this.checkSilence(s.t);
    else if (this.phase !== 'RUNNING' && ++this.count % 10 === 0) this.checkStanding(s.t);
  }

  onAir(air) {
    if (this.phase === 'OFF') return;
    this.air.push(air);
    while (this.air[0].t < air.t - AIR_HISTORY) this.air.shift();
  }

  onFix(fix) {
    if (this.phase === 'OFF') return;
    this.fixes.push(fix);
    if (fix.between) return; // Zwischenwerte externer Geräte zählen nur bei der Auswertung
    if (this.phase === 'RUNNING') {
      this.fall.add(fix);
      this.checkEnd(fix);
      return;
    }
    while (this.fixes[0].t < fix.t - DRIVING_HISTORY) this.fixes.shift();
    if (this.phase === 'READY') {
      // Weggerollt, ohne dass ein Start erkannt wurde
      if (fix.speed > 2 && fix.speed > 3 * fix.sigma) {
        this.gravity = null;
        this.change('WAIT_STOP');
      }
    } else {
      this.rise.add(fix);
      this.fall.add(fix);
    }
  }

  evaluateRise(from, peak) {
    const covered = this.splits().some((s) =>
      !s.brakes && s.from > 0 && from.speed * 3.6 < s.from + 1 && peak.speed * 3.6 > s.to - 2);
    if (!covered) return;
    const begin = from.t - LEAD;
    const result = rolling(begin, this.samples, this.fixes, this.splits());
    if (result && someSplit(result, (s, t) => meanAccel(s, t) > (s.from >= 200 ? 0.3 : s.from >= 100 ? 0.7 : 1))) {
      this.onRun(result, this.record(begin));
    }
  }

  /** Nur kräftige Bremsungen zählen, normales Anhalten nicht. */
  evaluateFall(from, bottom) {
    const covered = this.splits().some((s) =>
      s.brakes && from.speed * 3.6 > s.from - 10 && bottom.speed * 3.6 < s.to + 2);
    if (!covered) return;
    const begin = from.t - LEAD;
    const result = braking(begin, from.t, this.samples, this.fixes, this.splits());
    if (result && someSplit(result, (s, t) => meanAccel(s, t) < -4)) this.onRun(result, this.record(begin));
  }

  /** Rohdaten für den Export. */
  record(begin) {
    const since = (list) => list.filter((x) => x.t >= begin);
    return { samples: since(this.samples), fixes: since(this.fixes), air: since(this.air) };
  }

  checkStanding(now) {
    const fix = this.fixes[this.fixes.length - 1];
    if (!fix || now - fix.t > (fix.speed < STILL ? 20 : 4) || fix.sigma > 2) return this.change('NO_GPS');
    // Zwei Werte, sonst gilt gleichmäßiges Ausrollen kurz vor dem Halt schon als Stillstand
    const last = this.fixes[this.fixes.length - 2] ?? fix;
    if (Math.max(fix.speed, last.speed) > STILL || this.fall.active) return this.change('WAIT_STOP');
    if (this.samples[0].t > now - 1.5) return this.change('SETTLING');
    const recent = this.tail(now, 1.5);
    const blocks = [];
    for (let i = 0; i < recent.length; i += 10) blocks.push(mean(recent, i, Math.min(i + 10, recent.length)));
    const m = mean(recent);
    const spread = Math.sqrt(blocks.reduce((a, b) => a + dot(sub(b, m), sub(b, m)), 0) / blocks.length);
    if (spread < 0.2) {
      this.gravity = m;
      this.stillSince = now - 1.5;
      this.overSince = null;
      this.rise.reset();
      this.fall.reset();
      this.change('READY');
    } else {
      this.change('SETTLING');
    }
  }

  tail(now, seconds) {
    let i = this.samples.length;
    while (i > 0 && this.samples[i - 1].t > now - seconds) i--;
    return this.samples.slice(i);
  }

  watchForStart(s) {
    const rest = this.gravity;
    if (!rest) return;
    const now = s.t;
    const strength = len(flatten(mean(this.tail(now, 0.06)), rest));
    if (strength > this.trigger()) {
      if (this.overSince === null) this.overSince = now;
      if (now - this.overSince > 0.25) this.launch(now, rest);
      return;
    }
    this.overSince = null;
    // Im Stand die Ruhelage langsam nachführen, etwa wenn sich das Auto setzt. Das Bremsen davor darf nicht einfließen.
    if (++this.count % 50 === 0 && strength < 0.15) {
      const older = this.samples.filter((q) => q.t < now - 0.5 && q.t >= Math.max(this.stillSince, now - STANDING_HISTORY));
      if (older.length) this.gravity = mean(older);
    }
  }

  launch(now, rest) {
    // Vom Auslösen zurückgehen bis dorthin, wo die Beschleunigung begann
    const f = flatten(mean(this.tail(now, 0.2)), rest);
    const direction = mul(f, 1 / len(f));
    const list = this.samples;
    let i = list.length - 1;
    while (i > 3) {
      if (dot(flatten(mean(list, Math.max(0, i - 5), i + 1), rest), direction) < ONSET) break;
      i--;
    }
    this.start = list[Math.max(0, i - 1)].t;
    this.overSince = null;
    this.change('RUNNING');
  }

  /** Ohne GPS-Werte war es kein Lauf, etwa wenn jemand das Handy nur in der Hand bewegt. */
  checkSilence(now) {
    if (++this.count % 50) return;
    const last = this.fixes[this.fixes.length - 1];
    if (now - Math.max(this.start, last?.t ?? 0) > SILENT) this.finish(last?.t > this.start);
  }

  checkEnd(fix) {
    let top = -1;
    for (const f of this.fixes) if (f.t > this.start) top = Math.max(top, f.speed);
    if (top < 0) return;
    const elapsed = fix.t - this.start;
    const lifted = fix.speed < top - Math.max(1, 2 * fix.sigma);
    if (elapsed > 3.5 && top < 3) this.finish(false);
    else if (lifted || elapsed > LONGEST) this.finish(true);
  }

  finish(save) {
    const result = save && this.gravity
      ? standing(this.start, this.gravity, this.samples, this.fixes, this.splits()) : null;
    const recording = this.record(this.start - LEAD);
    // Die Daten bleiben, denn direkt danach kann eine Bremsung folgen.
    this.gravity = null;
    this.rise.reset();
    this.change('WAIT_STOP');
    // Normales Anfahren im Verkehr soll nicht in der Liste landen.
    if (result && someSplit(result, (s, t) => meanAccel(s, t) > (s.to >= 100 ? 1.2 : 2.3))) {
      this.onRun(result, recording);
    }
  }
}

function someSplit(result, test) {
  return Object.entries(result.timings).some(([key, timing]) => test(makeSplit(...key.split('-').map(Number)), timing));
}

/*
 * Der Sensor liefert den genauen zeitlichen Verlauf, das GPS die richtige Höhe. Ausgeglichen werden:
 * k: Maßstab, etwa durch Neigung, b: konstanter Fehler, etwa Steigung,
 * d: Verzögerung der GPS-Werte, v: Anfangsgeschwindigkeit (nur aus der Fahrt)
 * Bei langen Läufen ändert sich die Steigung unterwegs. Dann darf sich b in Abständen etwas ändern.
 */
const PRIOR = [1, 0, 0.25, 0];
const STANDING_SIGMA = [0.08, 0.12, 0.3, 0.001];
const ROLLING_SIGMA = [0.12, 0.5, 0.3, 1000];
// s, so lange nach dem Höchsttempo zählen die GPS-Werte vom Handy noch mit. Dort zieht das Auto nicht mehr, darum zeigt sich, wie weit sie hinterherhinken. Ein externes GPS braucht das nicht.
const AFTER = 4;
// Alle wie viele Sekunden sich b ändern darf, und ab welcher Dauer. Externes GPS ist dicht genug für engere Abstände.
const BENDS = { phone: [10, 20], external: [3, 6] };
const BEND_SIGMA = 0.15; // m/s², etwa 1,5 % Steigung
const MIN_GPS_SIGMA = 0.2;
// Externe Geräte melden bis zu 25 Werte pro Sekunde. Nachbarwerte haben fast den gleichen Fehler, darum zählt jeder einzelne weniger.
const EXTERNAL_FACTOR = 10;
const sigmaOf = (fix) => (fix.external ? Math.max(fix.sigma, 0.03) * EXTERNAL_FACTOR : Math.max(fix.sigma, MIN_GPS_SIGMA));
export const wholeSeconds = (fixes) => fixes.filter((f) => !f.between);
const START_SIGMA = 0.03;
export const CURVE_STEP = 0.1;
export const FINE_STEP = 0.02; // s, für die Diagramme
export const ONE_FOOT = 0.3048; // Meter
const CURVE_LEAD = 3.5; // so viel vom Vorlauf bleibt aus der Kurve draußen

/** Lauf aus dem Stand. Die Ruhelage ist bekannt. */
export function standing(start, gravity, samples, fixes, splits) {
  const used = fixes.filter((f) => f.t > start);
  if (used.length < 2) return null;
  const end = used.reduce((a, b) => (b.speed > a.speed ? b : a)).t;
  return solve(start, end, start, used, samples, splits.filter((s) => !s.brakes), false, (run) => forward(run, gravity, end + 0.3));
}

/** Lauf aus der Fahrt. Ruhelage und Fahrtrichtung ergeben sich aus dem Vergleich von Sensor und GPS. */
export function rolling(from, samples, fixes, splits) {
  const used = fixes.filter((f) => f.t >= from);
  if (used.length < 4) return null;
  const top = used.reduce((a, b) => (b.speed > a.speed ? b : a));
  return solve(used[0].t, top.t, from + CURVE_LEAD, used, samples, splits.filter((s) => !s.brakes), true,
    (run) => forwardFromGps(run, wholeSeconds(used.filter((f) => f.t <= top.t + AFTER))));
}

/** Bremsung. high ist der Zeitpunkt, an dem das Tempo zu fallen beginnt. */
export function braking(from, high, samples, fixes, splits) {
  const used = fixes.filter((f) => f.t >= from);
  if (used.length < 4) return null;
  return solve(used[0].t, used[used.length - 1].t, high - 1, used, samples, splits.filter((s) => s.brakes), true,
    (run) => forwardFromGps(run, wholeSeconds(used)));
}

function solve(start, end, curveFrom, used, samples, splits, isRolling, accelerationOf) {
  const external = used.some((f) => f.external);
  const seen = used.filter((f) => f.t <= (external ? end : end + AFTER));
  const run = samples.filter((s) => s.t >= start && s.t <= Math.max(end, seen[seen.length - 1].t) + 0.3);
  if (run.length < 20) return null;
  const accel = accelerationOf(run);
  if (!accel) return null;
  const times = run.map((s) => s.t - start);
  const integral = [0];
  for (let i = 1; i < run.length; i++) {
    integral[i] = integral[i - 1] + ((accel[i] + accel[i - 1]) / 2) * (times[i] - times[i - 1]);
  }

  const bends = [];
  const [gapTime, least] = external ? BENDS.external : BENDS.phone;
  for (let t = gapTime; end - start > least && t <= end - start - gapTime / 2; t += gapTime) bends.push(t);
  const PARAMS = [...PRIOR, ...bends].map((_, i) => i);
  const prior = [...PRIOR, ...bends.map(() => 0)];
  const priorSigma = [...(isRolling ? ROLLING_SIGMA : STANDING_SIGMA), ...bends.map(() => BEND_SIGMA)];
  /** Wie stark jeder Wert das Tempo an der Stelle i beeinflusst. */
  const rowAt = (i, delay = 0) => [integral[i], times[i], delay, 1, ...bends.map((t) => Math.max(0, times[i] - t))];

  // Beim Bremsen bis zum Stand zeigt der Sensor genau, wann das Auto steht. Dort ist das Tempo sicher 0.
  const stop = used[used.length - 1].speed < 0.8 && splits.some((s) => s.brakes)
    ? stopIndex(times, accel, integral) : null;
  /** Kleinste Quadrate mit Vorwissen für [k, b, d, v] und die Änderungen von b. delay ist die angenommene Verzögerung, gerechnet wird mit der Abweichung davon. */
  const fit = (delay) => {
    const n = PARAMS.map((p) => PARAMS.map((q) => (p === q ? 1 / priorSigma[p] ** 2 : 0)));
    const rhs = PARAMS.map((p) => n[p][p] * prior[p]);
    const rows = seen.filter((f) => !isRolling || f.t - start >= delay).map((f) => {
      const at = f.t - start - delay;
      const i = indexAt(times, at);
      const pull = at < 0 ? 0 : slope(times, integral, i);
      return { row: rowAt(i, -pull), speed: f.speed - pull * delay, sigma: sigmaOf(f) };
    });
    if (stop !== null) rows.push({ row: rowAt(stop), speed: 0, sigma: 0.1 });
    for (const { row, speed, sigma } of rows) {
      const w = 1 / sigma ** 2;
      for (const p of PARAMS) {
        rhs[p] += w * row[p] * speed;
        for (const q of PARAMS) n[p][q] += w * row[p] * row[q];
      }
    }
    const cov = invert(n);
    return { rows, cov, x: PARAMS.map((p) => PARAMS.reduce((a, q) => a + cov[p][q] * rhs[q], 0)) };
  };
  // Die Verzögerung wirkt nicht linear, weil sich die Beschleunigung ändert. Darum mehrmals rechnen, jeweils um den letzten Wert.
  let delay = prior[2];
  let found = fit(delay);
  for (let round = 0; round < 4 && Math.abs(found.x[2] - delay) > 0.003; round++) {
    delay = Math.max(-0.5, Math.min(1.5, found.x[2]));
    found = fit(delay);
  }
  const { rows, cov, x } = found;
  const chi2 = rows.reduce((a, { row, speed, sigma }) => {
    const r = (speed - PARAMS.reduce((b, p) => b + row[p] * x[p], 0)) / sigma;
    return a + r * r;
  }, 0);
  const inflate = Math.max(1, chi2 / rows.length);
  const varianceOf = (row) => {
    let v = 0;
    for (const p of PARAMS) for (const q of PARAMS) v += row[p] * cov[p][q] * row[q];
    return v * inflate;
  };

  const speed = integral.map((v, i) => x[0] * v + x[1] * times[i] + x[3] + bends.reduce((a, t, k) => a + x[4 + k] * Math.max(0, times[i] - t), 0));
  const limit = end - start + 0.3;

  function crossing(kmh) {
    if (kmh === 0) return isRolling ? null : { t: 0, row: PARAMS.map(() => 0) };
    const target = kmh / 3.6;
    for (let i = 1; i < speed.length; i++) {
      if (speed[i] >= target && speed[i - 1] < target) {
        const f = (target - speed[i - 1]) / (speed[i] - speed[i - 1]);
        const t = times[i - 1] + f * (times[i] - times[i - 1]);
        if (t > limit) return null;
        const a = Math.max(0.3, slope(times, speed, i));
        return { t, row: rowAt(i).map((v) => v / a) };
      }
    }
    return null;
  }

  function braked(split) {
    const fromSpeed = split.from / 3.6;
    // Ganz am Ende rauscht der Wert, darum die letzten 0,5 m/s verlängern
    const toSpeed = split.to === 0 ? 0.5 : split.to / 3.6;
    const stands = split.to === 0 && stop !== null;
    let i = stands ? stop : Math.max(1, indexAt(times, curveFrom - start));
    while (!stands && i < speed.length && !(speed[i] < toSpeed && speed[i - 1] >= toSpeed)) i++;
    if (i >= speed.length) return null;
    let j = i;
    while (j > 0 && !(speed[j] < fromSpeed && speed[j - 1] >= fromSpeed)) j--;
    if (j === 0) return null;
    const at = (k, v) => times[k - 1] + ((speed[k - 1] - v) / (speed[k - 1] - speed[k])) * (times[k] - times[k - 1]);
    const t1 = at(j, fromSpeed);
    let t2 = stands ? times[i] : at(i, toSpeed);
    let meters = 0;
    for (let k = j; k < i; k++) meters += ((speed[k] + speed[k + 1]) / 2) * (times[k + 1] - times[k]);
    const a1 = Math.min(-0.5, slope(times, speed, j));
    const a2 = Math.min(-0.5, slope(times, speed, indexAt(times, t2 - 0.3)));
    if (split.to === 0 && !stands) {
      t2 += toSpeed / -a2;
      meters += (toSpeed * toSpeed) / 2 / -a2;
    }
    // Der Stillstand hat eine feste Zeit, dort wirkt sich ein Tempofehler nicht aus.
    const e2 = stands ? 0 : 1 / a2;
    const first = rowAt(j);
    const row = rowAt(i).map((v, k) => v * e2 - first[k] / a1);
    return { seconds: t2 - t1, sigma: Math.sqrt(varianceOf(row) + START_SIGMA ** 2), meters };
  }

  const timings = {};
  for (const split of splits) {
    if (split.brakes) {
      const timing = braked(split);
      if (timing) timings[split.key] = timing;
      continue;
    }
    const from = crossing(split.from);
    const to = crossing(split.to);
    if (!from || !to) continue;
    const startError = split.from === 0 ? START_SIGMA : 0;
    timings[split.key] = {
      seconds: to.t - from.t,
      sigma: Math.sqrt(varianceOf(to.row.map((v, i) => v - from.row[i])) + startError ** 2),
    };
  }

  // Zeit für den ersten Fuß Weg, nur aus dem Stand
  let rollout;
  for (let i = 1, way = 0; !isRolling && i < speed.length && rollout === undefined; i++) {
    const step = Math.max(0, (speed[i] + speed[i - 1]) / 2) * (times[i] - times[i - 1]);
    if (way + step >= ONE_FOOT) rollout = times[i - 1] + ((ONE_FOOT - way) / step) * (times[i] - times[i - 1]);
    way += step;
  }

  const curve = [];
  const last = Math.min(times[times.length - 1], limit);
  const first = Math.max(0, curveFrom - start);
  for (let i = 0; first + i * CURVE_STEP <= last; i++) {
    curve.push(Math.round(Math.max(0, valueAt(times, speed, first + i * CURVE_STEP)) * 36) / 10);
  }
  // Dieselbe Kurve fünfmal so fein, nur für die Diagramme. Der Sensor liefert 100 Werte pro Sekunde.
  const fine = [];
  for (let i = 0; i <= (curve.length - 1) * Math.round(CURVE_STEP / FINE_STEP); i++) {
    fine.push(Math.round(Math.max(0, valueAt(times, speed, first + i * FINE_STEP)) * 360) / 100);
  }
  // begin gehört zur Uhr der Sensoren und verbindet die Kurve mit Höhe und Ort
  return { begin: start + first, timings, rollout, curve, fine, topSpeed: speed.reduce((a, b, i) => (times[i] > limit ? a : Math.max(a, b)), 0) * 3.6 };
}

/** Beschleunigung in Fahrtrichtung. Die Richtung ergibt sich aus dem Lauf selbst, die Handylage ist egal. Nach until zählt dafür nichts mehr, ein kräftiges Bremsen danach würde sie aufheben. */
function forward(run, gravity, until) {
  const flat = run.map((s) => flatten(s, gravity));
  const sum = flat.filter((_, i) => run[i].t <= until).reduce(add, ZERO);
  if (len(sum) < 1e-6) return null;
  const direction = mul(sum, 1 / len(sum));
  return flat.map((v) => dot(v, direction));
}

/**
 * Zwischen zwei GPS-Werten gilt: mittlerer Sensorwert = Ruhelage + Richtung * Beschleunigung.
 * Eine Ausgleichsgerade über alle Intervalle liefert beides.
 */
function forwardFromGps(run, fixes) {
  const means = [];
  const rates = [];
  let i = 0;
  for (let k = 1; k < fixes.length; k++) {
    const a = fixes[k - 1];
    const b = fixes[k];
    while (i < run.length && run[i].t < a.t) i++;
    const begin = i;
    while (i < run.length && run[i].t < b.t) i++;
    if (i - begin < 5) continue;
    means.push(mean(run, begin, i));
    rates.push((b.speed - a.speed) / (b.t - a.t));
  }
  if (means.length < 3) return null;
  const meanRate = rates.reduce((a, b) => a + b, 0) / rates.length;
  const center = mean(means);
  const spread = rates.reduce((a, r) => a + (r - meanRate) ** 2, 0);
  if (spread < 0.5) return null;
  let s = ZERO;
  means.forEach((m, k) => { s = add(s, mul(sub(m, center), (rates[k] - meanRate) / spread)); });
  // Ist die Richtung unplausibel, saß das Handy nicht fest
  if (len(s) < 0.4 || len(s) > 1.8) return null;
  const direction = mul(s, 1 / len(s));
  const rest = sub(center, mul(direction, meanRate));
  return run.map((q) => dot(sub(q, rest), direction));
}

/** Letzter Moment mit deutlicher Verzögerung, also der Augenblick, in dem das Auto zum Stehen kommt. */
function stopIndex(times, accel, integral) {
  const floor = integral[integral.length - 1];
  for (let i = accel.length - 6; i >= 6; i--) {
    let sum = 0;
    for (let k = i - 5; k <= i; k++) sum += accel[k];
    // Das Nachwippen danach ändert das Tempo kaum, das Bremsen davor schon.
    if (sum / 6 < -1.5 && integral[Math.max(0, i - 40)] - floor > 0.4) {
      // i ist das Ende des Fensters. Das Auto steht dort, wo die Verzögerung auf die Hälfte gefallen ist.
      let level = 0;
      for (let k = i - 15; k < i - 5; k++) level += accel[Math.max(0, k)] / 10;
      let k = i;
      while (k > i - 6 && (accel[k] + accel[k - 1]) / 2 > level / 2) k--;
      return k;
    }
  }
  return null;
}

function lowerBound(times, t) {
  let lo = 0;
  let hi = times.length;
  while (lo < hi) {
    const mid = (lo + hi) >> 1;
    if (times[mid] < t) lo = mid + 1;
    else hi = mid;
  }
  return lo;
}

function indexAt(times, t) {
  const next = lowerBound(times, t);
  if (next <= 0) return 0;
  if (next >= times.length) return times.length - 1;
  return Math.abs(times[next] - t) < Math.abs(times[next - 1] - t) ? next : next - 1;
}

// Mittlere Steigung über etwa ±0,2 s, glättet Vibrationen
function slope(times, values, i) {
  const a = indexAt(times, times[i] - 0.2);
  const b = indexAt(times, times[i] + 0.2);
  return b > a ? (values[b] - values[a]) / (times[b] - times[a]) : 0;
}

function valueAt(times, values, t) {
  const next = lowerBound(times, t);
  if (next <= 0) return values[0];
  if (next >= times.length) return values[values.length - 1];
  const f = (t - times[next - 1]) / (times[next] - times[next - 1]);
  return values[next - 1] + f * (values[next] - values[next - 1]);
}

// Gauß-Jordan mit Zeilentausch
function invert(source) {
  const size = source.length;
  const m = source.map((row, r) => [...row, ...row.map((_, c) => (c === r ? 1 : 0))]);
  for (let col = 0; col < size; col++) {
    let pivot = col;
    for (let r = col + 1; r < size; r++) if (Math.abs(m[r][col]) > Math.abs(m[pivot][col])) pivot = r;
    [m[col], m[pivot]] = [m[pivot], m[col]];
    const f = m[col][col];
    for (let c = 0; c < 2 * size; c++) m[col][c] /= f;
    for (let r = 0; r < size; r++) {
      if (r === col) continue;
      const g = m[r][col];
      for (let c = 0; c < 2 * size; c++) m[r][c] -= g * m[col][c];
    }
  }
  return m.map((row) => row.slice(size));
}
