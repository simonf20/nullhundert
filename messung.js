// Messlogik aus der Android-App (Measurer.kt und RunAnalyzer.kt).
// Zeiten in Sekunden, Beschleunigung in m/s², Geschwindigkeit in m/s.

export const SPLITS = [[0, 50], [0, 100], [80, 120], [0, 200], [100, 200]].map(([from, to]) => ({
  key: `${from}-${to}`, label: `${from}–${to}`, from, to,
}));

const HISTORY = 4;
const TRIGGER = 1.2;
const ONSET = 0.3;
const FIX_MAX_AGE = 4;

const add = (a, b) => ({ x: a.x + b.x, y: a.y + b.y, z: a.z + b.z });
const sub = (a, b) => ({ x: a.x - b.x, y: a.y - b.y, z: a.z - b.z });
const mul = (a, f) => ({ x: a.x * f, y: a.y * f, z: a.z * f });
const dot = (a, b) => a.x * b.x + a.y * b.y + a.z * b.z;
const len = (a) => Math.sqrt(dot(a, a));
const ZERO = { x: 0, y: 0, z: 0 };
const mean = (list) => mul(list.reduce(add, ZERO), 1 / list.length);

// Anteil quer zur Schwerkraft, also in der Fahrbahnebene
function flatten(v, rest) {
  const d = sub(v, rest);
  const up = mul(rest, 1 / len(rest));
  return sub(d, mul(up, dot(d, up)));
}

/** Erkennt Stillstand, Start und Ende eines Laufs. */
export class Measurer {
  constructor(onPhase, onRun) {
    this.onPhase = onPhase;
    this.onRun = onRun;
    this.phase = 'OFF';
    this.count = 0;
    this.clear();
  }

  clear() {
    this.samples = [];
    this.fixes = [];
    this.gravity = null;
    this.overSince = null;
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
      while (this.samples[0].t < s.t - HISTORY) this.samples.shift();
    }
    if (this.phase === 'READY') this.watchForStart(s);
    else if (this.phase !== 'RUNNING' && ++this.count % 10 === 0) this.checkStanding(s.t);
  }

  onFix(fix) {
    if (this.phase === 'OFF') return;
    this.fixes.push(fix);
    if (this.phase === 'RUNNING') return this.checkEnd(fix);
    while (this.fixes[0].t < fix.t - HISTORY) this.fixes.shift();
    // Weggerollt, ohne dass ein Start erkannt wurde
    if (this.phase === 'READY' && fix.speed > 2 && fix.speed > 3 * fix.sigma) {
      this.gravity = null;
      this.change('WAIT_STOP');
    }
  }

  checkStanding(now) {
    const fix = this.fixes[this.fixes.length - 1];
    if (!fix || now - fix.t > FIX_MAX_AGE || fix.sigma > 2) return this.change('NO_GPS');
    if (fix.speed > 0.8) return this.change('WAIT_STOP');
    if (this.samples[0].t > now - 1.5) return this.change('SETTLING');
    const recent = this.samples.filter((s) => s.t > now - 1.5);
    const blocks = [];
    for (let i = 0; i < recent.length; i += 10) blocks.push(mean(recent.slice(i, i + 10)));
    const m = mean(recent);
    const spread = Math.sqrt(blocks.reduce((a, b) => a + dot(sub(b, m), sub(b, m)), 0) / blocks.length);
    if (spread < 0.2) {
      this.gravity = m;
      this.overSince = null;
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
    if (strength > TRIGGER) {
      if (this.overSince === null) this.overSince = now;
      if (now - this.overSince > 0.25) this.launch(now, rest);
      return;
    }
    this.overSince = null;
    // Im Stand die Ruhelage langsam nachführen, etwa wenn sich das Auto setzt
    if (++this.count % 50 === 0 && strength < 0.15) {
      const older = this.samples.filter((q) => q.t < now - 0.5);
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
      if (dot(flatten(mean(list.slice(Math.max(0, i - 5), i + 1)), rest), direction) < ONSET) break;
      i--;
    }
    this.start = list[Math.max(0, i - 1)].t;
    this.overSince = null;
    this.change('RUNNING');
  }

  checkEnd(fix) {
    const since = this.fixes.filter((f) => f.t > this.start);
    if (!since.length) return;
    const top = Math.max(...since.map((f) => f.speed));
    const elapsed = fix.t - this.start;
    const lifted = fix.speed < top - Math.max(1, 2 * fix.sigma);
    if (elapsed > 3.5 && top < 3) this.finish(false);
    else if (lifted || elapsed > 60 || top > 206 / 3.6) this.finish(true);
  }

  finish(save) {
    const result = save && this.gravity
      ? analyze(this.start, this.gravity, this.samples, this.fixes) : null;
    const last = this.fixes[this.fixes.length - 1];
    this.clear();
    if (last) this.fixes.push(last);
    this.change('WAIT_STOP');
    if (result && isRealRun(result)) this.onRun(result);
  }
}

// Normales Anfahren im Verkehr soll nicht in der Liste landen.
function isRealRun(result) {
  if (result.timings['0-100']) return true;
  const to50 = result.timings['0-50'];
  return !!to50 && to50.seconds < 6;
}

/*
 * Der Sensor liefert den genauen zeitlichen Verlauf, das GPS die richtige Höhe.
 * Ausgeglichen werden: k (Maßstab, etwa durch Neigung), b (konstanter Fehler,
 * etwa Steigung) und d (Verzögerung der GPS-Werte).
 */
const PRIOR = [1, 0, 0.1];
const PRIOR_SIGMA = [0.08, 0.12, 0.2];
const MIN_GPS_SIGMA = 0.2;
const START_SIGMA = 0.03;
const CURVE_STEP = 0.1;

export function analyze(start, gravity, samples, fixes) {
  const used = fixes.filter((f) => f.t > start);
  if (used.length < 2) return null;
  const end = used.reduce((a, b) => (b.speed > a.speed ? b : a)).t;
  const run = samples.filter((s) => s.t >= start && s.t <= end + 0.3);
  if (run.length < 20) return null;

  // Die Fahrtrichtung ergibt sich aus dem Lauf selbst, die Handylage ist egal.
  const flat = run.map((s) => flatten(s, gravity));
  const sum = flat.reduce(add, ZERO);
  if (len(sum) < 1e-6) return null;
  const direction = mul(sum, 1 / len(sum));
  const accel = flat.map((v) => dot(v, direction));
  const times = run.map((s) => s.t - start);
  const integral = [0];
  for (let i = 1; i < run.length; i++) {
    integral[i] = integral[i - 1] + ((accel[i] + accel[i - 1]) / 2) * (times[i] - times[i - 1]);
  }

  // Kleinste Quadrate mit Vorwissen für [k, b, d]
  const n = [[0, 0, 0], [0, 0, 0], [0, 0, 0]];
  const rhs = [0, 0, 0];
  for (let p = 0; p < 3; p++) {
    n[p][p] = 1 / PRIOR_SIGMA[p] ** 2;
    rhs[p] = n[p][p] * PRIOR[p];
  }
  const rows = used.filter((f) => f.t <= end).map((f) => {
    const t = f.t - start;
    const i = indexAt(times, t);
    return { row: [integral[i], t, -slope(times, integral, i)], speed: f.speed, sigma: Math.max(f.sigma, MIN_GPS_SIGMA) };
  });
  for (const { row, speed, sigma } of rows) {
    const w = 1 / sigma ** 2;
    for (let p = 0; p < 3; p++) {
      rhs[p] += w * row[p] * speed;
      for (let q = 0; q < 3; q++) n[p][q] += w * row[p] * row[q];
    }
  }
  const cov = invert(n);
  const x = cov.map((r) => r[0] * rhs[0] + r[1] * rhs[1] + r[2] * rhs[2]);
  const chi2 = rows.reduce((a, { row, speed, sigma }) => {
    const r = (speed - row[0] * x[0] - row[1] * x[1] - row[2] * x[2]) / sigma;
    return a + r * r;
  }, 0);
  const inflate = Math.max(1, chi2 / rows.length);

  const speed = integral.map((v, i) => x[0] * v + x[1] * times[i]);
  const limit = end - start + 0.3;

  function crossing(kmh) {
    if (kmh === 0) return { t: 0, row: [0, 0, 0] };
    const target = kmh / 3.6;
    for (let i = 1; i < speed.length; i++) {
      if (speed[i] >= target && speed[i - 1] < target) {
        const f = (target - speed[i - 1]) / (speed[i] - speed[i - 1]);
        const t = times[i - 1] + f * (times[i] - times[i - 1]);
        if (t > limit) return null;
        const a = Math.max(0.3, slope(times, speed, i));
        return { t, row: [integral[i] / a, times[i] / a, 0] };
      }
    }
    return null;
  }

  const timings = {};
  for (const split of SPLITS) {
    const from = crossing(split.from);
    const to = crossing(split.to);
    if (!from || !to) continue;
    const row = to.row.map((v, i) => v - from.row[i]);
    let variance = 0;
    for (let p = 0; p < 3; p++) for (let q = 0; q < 3; q++) variance += row[p] * cov[p][q] * row[q];
    const startError = split.from === 0 ? START_SIGMA : 0;
    timings[split.key] = { seconds: to.t - from.t, sigma: Math.sqrt(variance * inflate + startError ** 2) };
  }

  const curve = [];
  const last = times[times.length - 1];
  for (let i = 0; i * CURVE_STEP <= last; i++) {
    curve.push(Math.round(Math.max(0, valueAt(times, speed, i * CURVE_STEP)) * 36) / 10);
  }
  return { timings, curve, topSpeed: speed.reduce((a, b) => Math.max(a, b), 0) * 3.6 };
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

function invert(m) {
  const c = (a, b, d, e) => m[a][b] * m[d][e] - m[a][e] * m[d][b];
  const det = m[0][0] * c(1, 1, 2, 2) - m[0][1] * c(1, 0, 2, 2) + m[0][2] * c(1, 0, 2, 1);
  return [
    [c(1, 1, 2, 2) / det, -c(0, 1, 2, 2) / det, c(0, 1, 1, 2) / det],
    [-c(1, 0, 2, 2) / det, c(0, 0, 2, 2) / det, -c(0, 0, 1, 2) / det],
    [c(1, 0, 2, 1) / det, -c(0, 0, 2, 1) / det, c(0, 0, 1, 1) / det],
  ];
}
