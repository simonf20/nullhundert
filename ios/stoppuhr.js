// Mitlaufende Zeit für den Hauptwert, gleich wie Stopwatch.kt in der Android-App.
// Nur für die Anzeige während der Fahrt. Die genaue Zeit rechnet danach messung.js aus der ganzen Aufzeichnung.
import { ONE_FOOT } from './messung';

const STALL = 1.5; // s ohne Fortschritt, dann war es kein Lauf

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
    this.way = 0;
    this.now = 0;
  }

  get active() {
    return this.begin !== null && this.end === null;
  }

  /** Sekunden seit dem Start, null ohne Lauf. Nach dem Ziel bleibt die Zeit stehen. */
  get seconds() {
    return this.begin === null ? null : Math.max(0, (this.end ?? this.now) - this.begin);
  }

  /** launched ist der erkannte Start aus dem Stand auf der Uhr von t, sonst null. */
  update(t, kmh, launched, main, rollout) {
    const before = this.before;
    const step = t - this.now;
    const { changed } = this;
    if (kmh !== before) this.changed = t;
    this.before = kmh;
    this.now = t;
    if (before === null) return;
    if (main.from === 0 && !main.brakes) {
      if (launched === null) {
        if (this.active) this.begin = null;
        return;
      }
      if (this.begin === null || (this.end !== null && launched > this.end)) {
        this.begin = launched;
        this.end = null;
        this.way = 0;
      }
      // Mit Rollout beginnt die Zeit erst nach dem ersten Fuß
      if (rollout && this.way < ONE_FOOT) {
        this.way += (kmh / 3.6) * step;
        this.begin = t;
      }
      if (this.end === null && kmh >= main.to) this.end = t;
      return;
    }
    const sign = main.brakes ? -1 : 1;
    const ahead = (a, b) => sign * (a - b) > 0;
    if (!this.active) {
      if (!ahead(before, main.from) && ahead(kmh, main.from)) {
        // Kommt das Tempo nur vom GPS, springt es einmal pro Sekunde. Dann lag der Start dazwischen.
        this.begin = t - ((kmh - main.from) / (kmh - before)) * Math.min(1.5, t - changed);
        this.end = null;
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
    else if (t - this.peakTime > STALL || sign * (kmh - this.peak) < -3) this.begin = null;
  }
}
