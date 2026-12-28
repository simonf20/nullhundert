// Fahrzeugdaten über einen OBD-Adapter mit ELM327-Befehlen, gleich wie Obd.kt in der Android-App.
// Die App liest nur (Dienst 01), sie ändert nichts am Auto.

const word = (b, i = 0) => b[i] * 256 + b[i + 1];
const temp = (b) => b[0] - 40;
const percent = (b) => (b[0] * 100) / 255;

/** Einzelwerte des Autos: [Länge in Bytes, Umrechnung]. */
const PIDS = {
  0x04: [1, percent], 0x05: [1, temp], 0x0b: [1, (b) => b[0]], 0x0c: [2, (b) => word(b) / 4], 0x0d: [1, (b) => b[0]], 0x0e: [1, (b) => b[0] / 2 - 64],
  0x0f: [1, temp], 0x10: [2, (b) => word(b) / 100], 0x11: [1, percent], 0x33: [1, (b) => b[0]], 0x42: [2, (b) => word(b) / 1000],
  0x44: [2, (b) => word(b) / 32768], 0x46: [1, temp], 0x49: [1, percent], 0x5c: [1, temp], 0x62: [1, (b) => b[0] - 125], 0x63: [2, (b) => word(b)],
};

/**
 * Was sich anzeigen lässt. from = benötigte Einzelwerte, once = davon reicht einer am Anfang, slow = ändert sich langsam.
 * least ist der Bereich, den die Achse im Diagramm immer zeigt.
 */
export const VALUES = {
  rpm: { name: 'Drehzahl', unit: 'U/min', digits: 0, from: [0x0c], calc: (a) => a, least: [0, 3000] },
  torque: { name: 'Drehmoment', unit: 'Nm', digits: 0, from: [0x62], once: [0x63], calc: (a, ref) => (a / 100) * ref, least: [0, 200] },
  power: { name: 'Leistung', unit: 'PS', digits: 0, from: [0x62, 0x0c], once: [0x63], calc: (a, rpm, ref) => ((a / 100) * ref * rpm) / 7023.5, least: [0, 100] },
  boost: { name: 'Ladedruck', unit: 'bar', digits: 2, from: [0x0b], once: [0x33], calc: (map, air) => (map - air) / 100, least: [0, 1] },
  pedal: { name: 'Gaspedal', unit: '%', digits: 0, from: [0x49], calc: (a) => a, least: [0, 100] },
  throttle: { name: 'Drosselklappe', unit: '%', digits: 0, from: [0x11], calc: (a) => a, least: [0, 100] },
  load: { name: 'Motorlast', unit: '%', digits: 0, from: [0x04], calc: (a) => a, least: [0, 100] },
  car: { name: 'Tempo laut Auto', unit: 'km/h', digits: 0, from: [0x0d], calc: (a) => a, least: [0, 50] },
  maf: { name: 'Luftmasse', unit: 'g/s', digits: 0, from: [0x10], calc: (a) => a, least: [0, 100] },
  timing: { name: 'Zündwinkel', unit: '°', digits: 1, from: [0x0e], calc: (a) => a, least: [0, 20] },
  lambda: { name: 'Lambda (Soll)', unit: 'λ', digits: 2, from: [0x44], calc: (a) => a, least: [0.8, 1.2] },
  oil: { name: 'Öltemperatur', unit: '°C', digits: 0, from: [0x5c], calc: (a) => a, slow: true, least: [20, 120] },
  coolant: { name: 'Kühlwasser', unit: '°C', digits: 0, from: [0x05], calc: (a) => a, slow: true, least: [20, 110] },
  intake: { name: 'Ansaugluft', unit: '°C', digits: 0, from: [0x0f], calc: (a) => a, slow: true, least: [0, 60] },
  outside: { name: 'Außentemperatur', unit: '°C', digits: 0, from: [0x46], calc: (a) => a, slow: true, least: [0, 30] },
  volt: { name: 'Bordspannung', unit: 'V', digits: 1, from: [0x42], calc: (a) => a, slow: true, least: [11, 15] },
};
export const DEFAULT_VALUES = ['rpm', 'torque', 'power', 'boost'];
export const MOST_VALUES = 6;

// Bluetooth-Merkmale gängiger Adapter: [Antworten, Befehle]. Der Veepeak nutzt das erste Paar.
const uuid = (short) => `0000${short}-0000-1000-8000-00805f9b34fb`;
export const LINES = [
  [uuid('fff1'), uuid('fff2')], [uuid('ffe1'), uuid('ffe1')], [uuid('2af0'), uuid('2af1')],
  ['bef8d6c9-9c21-4c9e-b632-bd58c1009f9f', 'bef8d6c9-9c21-4c9e-b632-bd58c1009f9f'],
];
const OBD_NAME = /obd|elm|vee?peak|v-?link|vgate|icar|carista|kiwi/i;
export const isObdName = (name) => OBD_NAME.test(name ?? '');

/** Ob das Auto alles liefert, was der Wert braucht. pids = null heißt: noch unbekannt. */
export const isOffered = (key, pids) => !pids || [...VALUES[key].from, ...(VALUES[key].once ?? [])].every((p) => pids.has(p));

/** Datenbytes aus der Antwort des Adapters, auch über mehrere Zeilen. null bei Fehlern wie „NO DATA“. */
export function answerBytes(text) {
  const lines = text.split(/[\r\n]+/).map((l) => l.replace(/\s/g, '').toUpperCase()).filter(Boolean);
  const parts = lines.filter((l) => /^[0-9A-F]:[0-9A-F]+$/.test(l));
  let hex;
  if (parts.length) {
    // Erst die Gesamtlänge, dann nummerierte Zeilen, am Ende mit Nullen aufgefüllt
    const length = lines.find((l) => /^[0-9A-F]{3}$/.test(l));
    hex = parts.map((l) => l.slice(2)).join('');
    if (length) hex = hex.slice(0, parseInt(length, 16) * 2);
  } else {
    hex = lines.find((l) => /^41[0-9A-F]+$/.test(l) && l.length % 2 === 0);
  }
  if (!hex || !hex.startsWith('41')) return null;
  return hex.slice(2).match(/../g)?.map((x) => parseInt(x, 16)) ?? null;
}

/** Zerlegt „0C 1A F8 0B 63“ in Einzelwerte. */
export function readPids(bytes) {
  const found = new Map();
  for (let i = 0; bytes && i < bytes.length;) {
    const pid = PIDS[bytes[i]];
    if (!pid || i + 1 + pid[0] > bytes.length) break;
    found.set(bytes[i], pid[1](bytes.slice(i + 1, i + 1 + pid[0])));
    i += 1 + pid[0];
  }
  return found;
}

/** Bitmaske, welche der 32 Werte ab base + 1 das Auto kennt. */
export function supported(bytes, base) {
  const found = [];
  if (!bytes || bytes[0] !== base || bytes.length < 5) return found;
  for (let i = 0; i < 32; i++) if (bytes[1 + (i >> 3)] & (128 >> (i & 7))) found.push(base + 1 + i);
  return found;
}

const hex = (n) => n.toString(16).toUpperCase().padStart(2, '0');
const wait = (ms) => new Promise((done) => setTimeout(done, ms));
const SLOW = 3; // s zwischen langsamen Werten

/**
 * Fragt reihum die gewünschten Werte ab. write(text) schickt an den Adapter, seine Antworten kommen über receive(text) zurück.
 * onValues({ rpm: 3000, … }) bekommt jede neue Runde, onReady(pids) einmal die Liste der Werte, die das Auto kennt.
 */
export class Elm {
  constructor(write, wanted, onValues, onReady) {
    Object.assign(this, { write, wanted, onValues, onReady });
    this.buffer = '';
    this.open = null;
    this.closed = false;
    this.known = new Map(); // letzte Einzelwerte
  }

  receive(text) {
    this.buffer += text.replace(/\0/g, '');
    const end = this.buffer.indexOf('>');
    if (end < 0) return;
    const answer = this.buffer.slice(0, end);
    this.buffer = this.buffer.slice(end + 1);
    this.open?.(answer);
    this.open = null;
  }

  close() {
    this.closed = true;
    this.open?.('');
    this.open = null;
  }

  async ask(command, timeout = 1500) {
    if (this.closed) throw new Error('closed');
    const answer = new Promise((done) => {
      this.open = done;
    });
    await this.write(`${command}\r`);
    const text = await Promise.race([answer, wait(timeout).then(() => null)]);
    if (text === null) this.open = null;
    return text ?? '';
  }

  async run() {
    await this.ask('ATZ', 3000);
    // Echo, Zeilenvorschub, Leerzeichen und Kopfzeilen aus, Protokoll selbst suchen, kurze Wartezeiten
    for (const command of ['ATE0', 'ATL0', 'ATS0', 'ATH0', 'ATSP0', 'ATAT2']) await this.ask(command);
    let pids = null;
    while (!this.closed && !pids) {
      const first = supported(answerBytes(await this.ask('0100', 12000)), 0); // die Suche nach dem Protokoll dauert
      if (first.length) pids = new Set(first);
      else await wait(2000); // Zündung noch aus
    }
    for (const base of [0x20, 0x40, 0x60]) {
      if (!pids?.has(base)) break;
      supported(answerBytes(await this.ask(`01${hex(base)}`)), base).forEach((p) => pids.add(p));
    }
    if (this.closed) return;
    // Nur CAN-Autos beantworten mehrere Werte auf einmal
    this.batch = /[6-9]/.test((await this.ask('ATDPN')).replace(/^\s*A?/, '')) ? 6 : 1;
    this.onReady(pids);
    await this.poll(pids);
  }

  async poll(pids) {
    let slowAt = 0;
    let slowNext = 0;
    let misses = 0;
    while (!this.closed) {
      const keys = this.wanted().filter((k) => isOffered(k, pids));
      const fast = new Set();
      const slow = new Set();
      for (const key of keys) {
        const { from, once = [], slow: lazy } = VALUES[key];
        from.forEach((p) => (lazy ? slow : fast).add(p));
        once.filter((p) => !this.known.has(p)).forEach((p) => fast.add(p));
      }
      const round = [...fast];
      if (slow.size && Date.now() - slowAt > (SLOW * 1000) / slow.size) {
        round.push([...slow][slowNext++ % slow.size]);
        slowAt = Date.now();
      }
      if (!round.length) {
        await wait(300);
        continue;
      }
      const fresh = new Set();
      for (let i = 0; i < round.length; i += this.batch) {
        const part = round.slice(i, i + this.batch);
        const found = readPids(answerBytes(await this.ask(`01${part.map(hex).join('')}`)));
        found.forEach((v, p) => {
          this.known.set(p, v);
          fresh.add(p);
        });
      }
      misses = fresh.size ? 0 : misses + 1;
      // Manche Adapter können keine Sammelanfragen
      if (misses === 3 && this.batch > 1) this.batch = 1;
      if (misses > 3) await wait(500);
      const values = {};
      for (const key of keys) {
        const { from, once = [], calc } = VALUES[key];
        const all = [...from, ...once];
        if (from.some((p) => fresh.has(p)) && all.every((p) => this.known.has(p))) values[key] = calc(...all.map((p) => this.known.get(p)));
      }
      if (Object.keys(values).length && !this.closed) this.onValues(values);
    }
  }
}

const KEEP = 320; // s, länger als der längste Lauf

/** Verlauf der letzten Minuten, dazu aktueller Wert und Maximum seit dem Beginn des Laufs. */
export class ObdLog {
  constructor() {
    this.reset();
  }

  reset() {
    this.rows = []; // [t, Werte]
    this.now = {};
    this.at = {};
    this.max = {};
    this.t = 0;
  }

  add(t, values) {
    this.t = t;
    this.rows.push([t, values]);
    if (this.rows[0][0] < t - KEEP - 10) this.rows = this.rows.filter(([x]) => x >= t - KEEP);
    for (const [key, v] of Object.entries(values)) {
      this.now[key] = v;
      this.at[key] = t;
      this.max[key] = Math.max(this.max[key] ?? -Infinity, v);
    }
  }

  resetPeaks() {
    this.max = { ...this.now };
  }

  /** Für die Kacheln: aktuelle Werte und Maxima der gewünschten keys. t ist die Zeit des Sensors. */
  view(keys, t) {
    return { keys, now: Object.fromEntries(keys.filter((k) => t - this.at[k] < 5).map((k) => [k, this.now[k]])), max: { ...this.max } };
  }

  /** Werte eines Laufs als { rpm: [[Sekunden ab dem Anfang der Kurve, Wert], …] }, undefined ohne Daten. */
  during(begin, seconds) {
    const found = {};
    for (const [t, values] of this.rows) {
      if (t < begin - 1 || t > begin + seconds + 1) continue;
      for (const [key, v] of Object.entries(values)) (found[key] ??= []).push([Math.round((t - begin) * 100) / 100, Math.round(v * 100) / 100]);
    }
    for (const key of Object.keys(found)) if (found[key].length < 2) delete found[key];
    return Object.keys(found).length ? found : undefined;
  }
}
