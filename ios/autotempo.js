// Tempo aus dem Auto statt vom Handy-GPS, gleich wie CarSpeed.kt in der Android-App. Es kommt öfter, ist aber auf ganze km/h gerundet,
// etwas verspätet und hängt vom Reifenumfang ab. Das GPS des Handys gleicht Faktor und Verspätung ab:
//   Tempo = faktor · Autotempo + verspätung · Beschleunigung

const FRESH = 1.5; // s
const SIGMA = 0.2; // m/s
const START = { factor: 1, delay: 0.15 };
const SURE = { factor: 0.02, delay: 0.08 }; // so weit liegen Autos üblicherweise daneben

export class CarSpeed {
  constructor(known = START) {
    this.factor = known.factor;
    this.delay = known.delay;
    this.rows = []; // [t, m/s] der letzten Sekunden
    // Ausgleichsrechnung, beginnt mit dem Bekannten
    this.sums = { vv: 0, va: 0, aa: 0, yv: 0, ya: 0 };
    this.base = { ...START, ...known };
    this.external = -9;
    this.waiting = []; // GPS-Werte, für die noch spätere Autotempi fehlen
    this.sent = -9;
  }

  /** Autotempo in m/s zur Zeit t, dazu die Beschleunigung. null ohne frische Werte. */
  at(t) {
    const { rows } = this;
    const last = rows[rows.length - 1];
    if (rows.length < 3 || t - last[0] > FRESH || t < rows[0][0]) return null;
    const near = rows.filter((r) => Math.abs(r[0] - t) <= 0.45);
    if (near.length < 2) return { v: last[1], a: 0 };
    // Gerade durch die Nachbarn, das glättet die Rundung auf ganze km/h
    const mt = near.reduce((s, r) => s + r[0], 0) / near.length;
    const mv = near.reduce((s, r) => s + r[1], 0) / near.length;
    const spread = near.reduce((s, r) => s + (r[0] - mt) ** 2, 0);
    const a = spread > 1e-6 ? near.reduce((s, r) => s + (r[0] - mt) * (r[1] - mv), 0) / spread : 0;
    return { v: Math.max(0, mv + a * (t - mt)), a };
  }

  corrected({ v, a }) {
    return v < 0.3 ? 0 : Math.max(0, this.factor * v + this.delay * a);
  }

  /** Neuer Wert vom Adapter. Liefert einen Messwert wie vom GPS, null solange ein externes GPS misst. */
  onObd(t, kmh) {
    this.rows = [...this.rows.filter((r) => t - r[0] < 5), [t, kmh / 3.6]];
    const ripe = this.waiting.filter((w) => w.t < t - 0.5);
    this.waiting = this.waiting.filter((w) => w.t >= t - 0.5);
    for (const { t: at, speed } of ripe) {
      const car = this.at(at);
      if (car) this.learn(speed, car);
    }
    // Der Wert gilt für den Moment, in dem ihn das Auto gemessen hat
    const at = t - this.delay;
    if (t - this.external < 2 || this.rows.length < 3 || at <= this.sent) return null;
    this.sent = at;
    return { t: at, speed: this.factor * (kmh / 3.6), sigma: SIGMA, external: true, between: true, source: 'obd' };
  }

  /** Messwert vom GPS. Mit frischem Autotempo bekommt er dessen Tempo, Ort und Höhe bleiben. */
  onFix(fix) {
    if (fix.source) {
      this.external = fix.t;
      return fix;
    }
    const car = this.at(fix.t);
    if (!car) return fix;
    if (fix.speed > 8 && fix.sigma <= 0.5) this.waiting.push({ t: fix.t, speed: fix.speed });
    this.sent = fix.t;
    return { ...fix, speed: this.corrected(car), sigma: SIGMA, external: true, source: 'obd' };
  }

  learn(speed, { v, a }) {
    const { sums, base } = this;
    const keep = 0.995;
    for (const [key, x] of [['vv', v * v], ['va', v * a], ['aa', a * a], ['yv', speed * v], ['ya', speed * a]]) sums[key] = sums[key] * keep + x;
    // Vorwissen zählt wie Messwerte mit dem Fehler des GPS
    const noise = 0.4 ** 2;
    const [pf, pd] = [noise / SURE.factor ** 2, noise / SURE.delay ** 2];
    const [A, B, D] = [sums.vv + pf, sums.va, sums.aa + pd];
    const [E, F] = [sums.yv + pf * base.factor, sums.ya + pd * base.delay];
    const det = A * D - B * B;
    this.factor = Math.min(1.1, Math.max(0.9, (E * D - B * F) / det));
    this.delay = Math.min(0.6, Math.max(0, (A * F - B * E) / det));
  }

  get known() {
    return { factor: Math.round(this.factor * 1e4) / 1e4, delay: Math.round(this.delay * 1e3) / 1e3 };
  }
}
