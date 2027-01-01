// Wie oft GPS und OBD-Adapter Werte liefern, gleich wie Takt.kt in der Android-App.
import { FAST_VALUES, VALUES } from './obd';
import { decimal } from './sprache';

/** Zählt Werte in den letzten Sekunden. at = Zeit des Werts in s. */
export class Pace {
  constructor(span = 5) {
    this.span = span;
    this.list = [];
  }

  add(at) {
    const { list } = this;
    const last = list[list.length - 1];
    if (at < last || at - last > this.span) list.length = 0; // Uhr gestellt oder lange nichts gehört
    list.push(at);
    while (at - list[0] > this.span) list.shift();
  }

  /** Werte pro Sekunde, null mit zu wenigen. now = jetzige Zeit derselben Uhr, dann verfällt die Angabe, sobald nichts mehr kommt. */
  rate(now) {
    const { list, span } = this;
    const last = list[list.length - 1];
    if (list.length < 3 || last - list[0] < 1 || now - last > span) return null;
    return (list.length - 1) / (last - list[0]);
  }
}

// Diese fahren in jeder Abfrage mit oder entstehen aus anderen Werten. Der Takt der übrigen sagt mehr.
const EVERY = ['rpm', 'car', 'gear', 'power'];
const MAIN = FAST_VALUES.filter((key) => !EVERY.includes(key));
const middle = (list) => (list.length ? [...list].sort((a, b) => a - b)[Math.floor(list.length / 2)] : null);

/** Laufender Takt des OBD-Adapters */
export class ObdPace {
  constructor() {
    this.keys = {};
    this.last = { at: -9, value: null };
  }

  add(at, values) {
    for (const key of Object.keys(values)) (this.keys[key] ??= new Pace()).add(at);
  }

  /** Alle 2 s ein neuer Wert, damit die Anzeige ruhig bleibt */
  rate(now) {
    if (Math.abs(now - this.last.at) >= 2 || this.last.value === null) this.last = { at: now, value: this.count(now) };
    return this.last.value;
  }

  count(now) {
    const of = (list) => middle(list.map((key) => this.keys[key]?.rate(now)).filter(Boolean));
    return of(MAIN) ?? of(Object.keys(this.keys));
  }
}

/** Takt eines Laufs als { main, rpm }: main für Drehmoment, Ladedruck und Ähnliches, rpm für die Drehzahl. null ohne genügend Werte. */
export function obdRates({ obd }) {
  const rate = (key) => {
    // Von gleichen Werten sind nur Anfang und Ende gespeichert, dieser Abstand sagt nichts über den Takt
    const rows = obd?.[key] ?? [];
    const gaps = rows.slice(1).map(([t, v], i) => (v === rows[i][1] ? 0 : t - rows[i][0])).filter((x) => x > 0);
    return gaps.length < 5 ? null : 1 / middle(gaps);
  };
  const rpm = rate('rpm');
  const main = middle(MAIN.map(rate).filter(Boolean)) ?? rpm;
  return main === null ? null : { main, rpm: rpm ?? main };
}

const CORE = [0x0c, 0x0d]; // Drehzahl und Tempo, siehe Elm.poll
/**
 * Welcher Takt mit diesen Werten zu erwarten ist, als { main, rpm }. null ohne häufige Werte.
 * lap = Dauer einer Abfrage in ms und batch = Werte je Abfrage, beides vom Adapter gemessen. Vorher gilt, was üblich ist.
 */
export function expectedRate(keys, { lap = 85, batch = 6 } = {}) {
  const lists = { fast: new Set(), mid: new Set(), slow: new Set() };
  for (const key of keys) {
    // Kaum ein Auto nennt den Gang selbst, darum zählt sein zweiter Weg
    const { from, also = [] } = key === 'gear' ? VALUES.gear.or[0] : VALUES[key];
    from.forEach((p) => lists[VALUES[key].pace ?? 'fast'].add(p));
    also.forEach((p) => lists.mid.add(p));
  }
  const { fast } = lists;
  if (!fast.size) return null;
  const mid = [...lists.mid].filter((p) => !fast.has(p)).length;
  const core = batch >= 4 && CORE.every((p) => fast.has(p)) ? CORE.length : 0;
  const size = batch - core;
  const parts = Math.max(1, Math.ceil((fast.size - core) / size));
  const free = parts * size - (fast.size - core);
  const all = parts + (mid && !free ? Math.ceil(Math.min(mid, size) / size) / 3 : 0);
  const main = 1000 / lap / all;
  return { main, rpm: core ? 1000 / lap : main };
}

/** „12 Hz“, unter 10 mit einer Nachkommastelle */
export const hz = (rate) => `${rate < 9.95 ? decimal(rate, 1) : Math.round(rate)}\u00a0Hz`;
/** Gemessener Takt des GPS als runder Wert, wenn er dicht an einem üblichen liegt, sonst so, wie er ist. */
export const gpsHz = (rate) => {
  const usual = [1, 2, 5, 10, 20, 25].find((x) => Math.abs(rate / x - 1) < 0.15);
  return usual ? `${usual}\u00a0Hz` : hz(rate);
};
