// Mitlaufende Zeit für das Ziel, gleich wie Stopwatch.kt in der Android-App.
// Nur für die Anzeige während der Fahrt. Die genaue Zeit rechnet danach messung.js aus der ganzen Aufzeichnung.
const FIRST_FOOT = 0.35; // s, so lange dauert der erste Fuß etwa
const SURE = 2; // km/h über dem Startwert, erst dann gilt er als durchfahren
const STALL = 1.5; // s ohne Fortschritt, dann war es kein Lauf
const SHOW_END = 10; // s, so lange gilt das Ziel danach als erreicht
const FAST = 150; // km/h, darüber geht es langsamer voran und STALL gilt doppelt

export class Stopwatch {
  constructor() {
    this.reset();
  }

  reset() {
    this.begin = null;
    this.end = null;
    this.before = null; // Tempo beim letzten Aufruf
    this.changed = 0; // wann es sich zuletzt geändert hat
    this.peak = 0; // bisher schnellstes Tempo, beim Bremsen das langsamste
    this.peakTime = 0;
    this.crossed = null; // Startwert gerade durchfahren, noch nicht sicher
    this.now = 0;
    this.way = 0; // m seit dem Beginn
  }

  get active() {
    return this.begin !== null && this.end === null;
  }

  /** Sekunden seit dem Start, null ohne Lauf. Nach dem Ziel bleibt die Zeit stehen. */
  get seconds() {
    return this.begin === null ? null : Math.max(0, (this.end ?? this.now) - this.begin);
  }

  /** Meter seit dem Start, null ohne Lauf. */
  get meters() {
    return this.begin === null ? null : this.way;
  }

  /** Für die Messanzeige: 'out' außerhalb des Messbereichs, 'in' darin, 'done' kurz nach dem Ziel. */
  get zone() {
    if (this.active) return 'in';
    return this.end !== null && this.now - this.end < SHOW_END ? 'done' : 'out';
  }

  /** launched ist der erkannte Start aus dem Stand auf der Uhr von t, sonst null. */
  update(t, kmh, launched, main, rollout) {
    const before = this.before;
    const { changed } = this;
    if (kmh !== before) this.changed = t;
    this.before = kmh;
    if (this.active) this.way += (kmh / 3.6) * Math.min(1, Math.max(0, t - this.now));
    this.now = t;
    if (before === null) return;
    if (main.from === 0 && !main.brakes) {
      if (launched === null) {
        if (this.active) this.begin = null;
        return;
      }
      if (this.begin === null || (this.end !== null && launched > this.end)) {
        this.begin = launched + (rollout ? FIRST_FOOT : 0);
        this.end = null;
        this.way = 0;
      }
      if (this.end === null && (main.meters ? this.way >= main.meters : kmh >= main.to)) this.end = t;
      return;
    }
    const sign = main.brakes ? -1 : 1;
    const ahead = (a, b) => sign * (a - b) > 0;
    if (!this.active) {
      if (!ahead(before, main.from) && ahead(kmh, main.from)) {
        // Kommt das Tempo nur vom GPS, springt es einmal pro Sekunde. Dann lag der Start dazwischen.
        this.crossed = t - ((kmh - main.from) / (kmh - before)) * Math.min(1.5, t - changed);
      }
      if (!ahead(kmh, main.from)) this.crossed = null;
      // Beim Rollen um den Startwert herum soll die Uhr nicht anspringen
      if (this.crossed !== null && sign * (kmh - main.from) > SURE) {
        this.begin = this.crossed;
        this.crossed = null;
        this.end = null;
        this.way = 0;
        this.peak = kmh;
        this.peakTime = t;
      }
      return;
    }
    if (sign * (kmh - this.peak) > 0.5) {
      this.peak = kmh;
      this.peakTime = t;
    }
    if (sign * (kmh - (main.brakes ? Math.max(main.to, 0.5) : main.to)) >= 0) this.end = t;
    else if (t - this.peakTime > (kmh > FAST ? 2 : 1) * STALL || sign * (kmh - this.peak) < (main.brakes ? -6 : -3)) this.begin = null; // Beim Bremsen springt das GPS stärker
  }
}
