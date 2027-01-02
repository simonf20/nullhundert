// Fahrzeugdaten über einen OBD-Adapter mit ELM327-Befehlen, gleich wie Obd.kt in der Android-App.
// Die App liest nur (Dienste 01, 03, 07 und 0A). Einzige Ausnahme: Auf ausdrücklichen Wunsch löscht sie den Fehlerspeicher (Dienst 04).

const word = (b, i = 0) => b[i] * 256 + b[i + 1];
const temp = (b) => b[0] - 40;
const percent = (b) => (b[0] * 100) / 255;
const trim = (b) => (b[0] * 100) / 128 - 100;
const ratio = (b) => word(b) / 32768;
const hot = (b) => word(b) / 10 - 40;
/** Erst sagt ein Byte, welche Fühler es gibt. NaN heißt: Den ersten gibt es nicht. */
const first = (b, change) => (b[0] & 1 ? change(word(b, 1)) : NaN);

/** Einzelwerte des Autos: [Länge in Bytes, Umrechnung]. */
const PIDS = {
  0x04: [1, percent], 0x05: [1, temp], 0x06: [1, trim], 0x07: [1, trim], 0x0b: [1, (b) => b[0]], 0x0c: [2, (b) => word(b) / 4], 0x0d: [1, (b) => b[0]],
  0x0e: [1, (b) => b[0] / 2 - 64], 0x0f: [1, temp], 0x10: [2, (b) => word(b) / 100], 0x11: [1, percent], 0x23: [2, (b) => word(b) / 10], 0x24: [4, ratio], 0x2f: [1, percent],
  0x33: [1, (b) => b[0]], 0x34: [4, ratio], 0x3c: [2, hot], 0x3e: [2, hot], 0x42: [2, (b) => word(b) / 1000], 0x43: [2, (b) => (word(b) * 100) / 255], 0x44: [2, ratio], 0x46: [1, temp], 0x49: [1, percent],
  0x4f: [4, (b) => b[3] * 10], 0x52: [1, percent], 0x5b: [1, percent], 0x59: [2, (b) => word(b) / 10], 0x5c: [1, temp], 0x5d: [2, (b) => word(b) / 128 - 210], 0x5e: [2, (b) => word(b) / 20],
  0x61: [1, (b) => b[0] - 125], 0x62: [1, (b) => b[0] - 125], 0x63: [2, (b) => word(b)], 0x70: [10, (b) => first(b, (v) => v / 32)], 0x78: [9, (b) => first(b, (v) => v / 10 - 40)],
  0x6d: [11, (b) => first(b, (v) => v / 10)], 0x72: [5, (b) => (b[0] & 2 ? percent([b[2]]) : first(b, () => percent([b[1]])))], 0x74: [5, (b) => first(b, (v) => v * 10)], 0x75: [7, (b) => (b[0] & 4 ? word(b, 3) / 10 - 40 : NaN)],
  0x77: [5, (b) => first(b, () => b[1] - 40)], 0x87: [5, (b) => word(b, 1) / 32], 0x8e: [1, (b) => b[0] - 125], 0xa4: [4, (b) => (b[0] & 1 && b[1] >> 4) || NaN],
};

/**
 * Was sich anzeigen lässt. from = benötigte Einzelwerte, once = davon reicht einer am Anfang, also = die kommen seltener, or = andere Wege, falls dem Auto Einzelwerte fehlen.
 * Ohne Angabe kommt der Wert so oft wie möglich, mit pace 'mid' seltener und mit 'slow' alle paar Sekunden.
 * least ist der Bereich, den die Achse im Diagramm immer zeigt.
 */
const same = (a) => a;
const bar = (kpa, air) => (kpa - air) / 100;
export const VALUES = {
  rpm: { name: 'Drehzahl', unit: 'U/min', digits: 0, from: [0x0c], calc: same, least: [0, 3000] },
  // 0x62 enthält nach der Norm auch das Drehmoment, das der Motor für seine eigene Reibung braucht. Nennt das Auto sie (0x8e), zieht die App sie ab.
  torque: {
    name: 'Drehmoment', unit: 'Nm', digits: 0, from: [0x62], once: [0x63], also: [0x8e], calc: (a, ref, own) => ((a - Math.abs(own)) / 100) * ref, least: [0, 200],
    or: [{ from: [0x62], once: [0x63], calc: (a, ref) => (a / 100) * ref }],
  },
  power: {
    name: 'Leistung (OBD)', brief: 'Leistung', unit: 'PS', digits: 0, from: [0x62, 0x0c], once: [0x63], also: [0x8e], calc: (a, rpm, ref, own) => (((a - Math.abs(own)) / 100) * ref * rpm) / 7023.5, least: [0, 100],
    or: [{ from: [0x62, 0x0c], once: [0x63], calc: (a, rpm, ref) => ((a / 100) * ref * rpm) / 7023.5 }],
  },
  torqueGoal: { name: 'Drehmoment (Soll)', unit: 'Nm', digits: 0, from: [0x61], once: [0x63], calc: (a, ref) => (a / 100) * ref, pace: 'mid', least: [0, 200] },
  // Erst seit 2019 in der Norm, kaum ein Auto nennt ihn. Sonst rechnet die App ihn aus Drehzahl und Tempo aus (gaenge.js)
  gear: { name: 'Gang', unit: '', digits: 0, from: [0xa4], calc: same, least: [0, 7], or: [{ from: [0x0c, 0x0d], calc: () => undefined }] },
  boost: {
    name: 'Ladedruck', unit: 'bar', digits: 2, from: [0x87], once: [0x33], calc: bar, least: [0, 1],
    // 0x0b endet bei 2,55 bar absolut. Autos mit mehr Druck nennen in 0x4f, wofür der höchste Wert steht.
    or: [{ from: [0x0b], once: [0x33, 0x4f], calc: (map, air, top) => bar(top ? (map * top) / 255 : map, air) }, { from: [0x0b], once: [0x33], calc: bar }],
  },
  boostGoal: { name: 'Ladedruck (Soll)', unit: 'bar', digits: 2, from: [0x70], once: [0x33], calc: bar, pace: 'mid', least: [0, 1] },
  turbo: { name: 'Turbodrehzahl', unit: 'U/min', digits: 0, from: [0x74], calc: same, pace: 'mid', least: [0, 100000] },
  wastegate: { name: 'Wastegate', unit: '%', digits: 0, from: [0x72], calc: same, pace: 'mid', least: [0, 100] },
  pedal: { name: 'Gaspedal', unit: '%', digits: 0, from: [0x49], calc: same, least: [0, 100] },
  throttle: { name: 'Drosselklappe', unit: '%', digits: 0, from: [0x11], calc: same, pace: 'mid', least: [0, 100] },
  load: { name: 'Motorlast', unit: '%', digits: 0, from: [0x04], calc: same, pace: 'mid', least: [0, 100] },
  fill: { name: 'Füllung', unit: '%', digits: 0, from: [0x43], calc: same, pace: 'mid', least: [0, 100] },
  car: { name: 'Geschwindigkeit von OBD', brief: 'Geschw. OBD', unit: 'km/h', digits: 0, from: [0x0d], calc: same, least: [0, 50] },
  timing: { name: 'Zündwinkel', unit: '°', digits: 1, from: [0x0e], calc: same, least: [0, 20] },
  inject: { name: 'Einspritzbeginn', unit: '°', digits: 1, from: [0x5d], calc: same, pace: 'mid', least: [0, 20] },
  rail: { name: 'Kraftstoffdruck', unit: 'bar', digits: 0, from: [0x23], calc: same, pace: 'mid', least: [0, 200], or: [{ from: [0x59], calc: same }] },
  railGoal: { name: 'Kraftstoffdruck (Soll)', unit: 'bar', digits: 0, from: [0x6d], calc: same, pace: 'mid', least: [0, 200] },
  fuel: { name: 'Verbrauch', unit: 'l/h', digits: 1, from: [0x5e], calc: same, pace: 'mid', least: [0, 20] },
  maf: { name: 'Luftmasse', unit: 'g/s', digits: 0, from: [0x10], calc: same, pace: 'mid', least: [0, 100] },
  mix: { name: 'Lambda', unit: 'λ', digits: 2, from: [0x34], calc: same, pace: 'mid', least: [0.8, 1.2], or: [{ from: [0x24], calc: same }] },
  lambda: { name: 'Lambda (Soll)', unit: 'λ', digits: 2, from: [0x44], calc: same, pace: 'mid', least: [0.8, 1.2] },
  trimShort: { name: 'Gemischkorrektur kurz', unit: '%', digits: 1, from: [0x06], calc: same, pace: 'mid', least: [-10, 10] },
  trimLong: { name: 'Gemischkorrektur lang', unit: '%', digits: 1, from: [0x07], calc: same, pace: 'slow', least: [-10, 10] },
  intake: { name: 'Ansaugluft', unit: '°C', digits: 0, from: [0x0f], calc: same, pace: 'slow', least: [0, 60] },
  coolant: { name: 'Kühlwasser', unit: '°C', digits: 0, from: [0x05], calc: same, pace: 'slow', least: [20, 110] },
  oil: { name: 'Öltemperatur', unit: '°C', digits: 0, from: [0x5c], calc: same, pace: 'slow', least: [20, 120] },
  catFront: { name: 'Kat vorn', unit: '°C', digits: 0, from: [0x3c], calc: same, pace: 'slow', least: [200, 800] },
  catRear: { name: 'Kat hinten', unit: '°C', digits: 0, from: [0x3e], calc: same, pace: 'slow', least: [200, 800] },
  exhaust: { name: 'Abgastemperatur', unit: '°C', digits: 0, from: [0x78], calc: same, pace: 'slow', least: [200, 800] },
  turbine: { name: 'Abgas vor Turbo', unit: '°C', digits: 0, from: [0x75], calc: same, pace: 'slow', least: [200, 800] },
  cooler: { name: 'Ladeluftkühler', unit: '°C', digits: 0, from: [0x77], calc: same, pace: 'slow', least: [0, 60] },
  outside: { name: 'Außentemperatur', unit: '°C', digits: 0, from: [0x46], calc: same, pace: 'slow', least: [0, 30] },
  volt: { name: 'Bordspannung', unit: 'V', digits: 1, from: [0x42], calc: same, pace: 'slow', least: [11, 15] },
  tank: { name: 'Tankfüllung', unit: '%', digits: 0, from: [0x2f], calc: same, pace: 'slow', least: [0, 100] },
  ethanol: { name: 'Ethanolanteil', unit: '%', digits: 0, from: [0x52], calc: same, pace: 'slow', least: [0, 100] },
  battery: { name: 'Akkustand', unit: '%', digits: 0, from: [0x5b], calc: same, pace: 'slow', least: [0, 100] },
};
/** Bei diesen zählt auch der niedrigste Wert: zurückgenommene Zündung, zu wenig Kraftstoffdruck, schwache Batterie oder mageres und fettes Gemisch. */
export const LOW_VALUES = ['timing', 'mix', 'lambda', 'trimShort', 'trimLong', 'rail', 'volt', 'battery'];
export const DEFAULT_VALUES = ['rpm', 'torque', 'power', 'boost'];
/** Was nach der Fahrt am Anfang zu sehen ist */
export const SEEN_VALUES = ['rpm', 'gear', 'torque', 'power', 'boost', 'pedal', 'timing', 'mix', 'intake', 'coolant', 'oil'];
/** Diese kommen so oft wie möglich. Alle anderen füllen nur freie Plätze und bremsen darum nicht. */
export const FAST_VALUES = Object.keys(VALUES).filter((key) => !VALUES[key].pace);
/** Was es nur mit Verbrennungsmotor gibt. Für Elektroautos blendet die App es aus. */
const ENGINE_ONLY = ['gear', 'boost', 'boostGoal', 'turbo', 'wastegate', 'turbine', 'cooler', 'throttle', 'fill', 'timing', 'inject', 'rail', 'railGoal', 'fuel', 'maf', 'mix', 'lambda', 'trimShort', 'trimLong', 'intake', 'oil', 'catFront', 'catRear', 'exhaust', 'tank', 'ethanol'];
/** Werte, die zum Auto passen: nach dem ersten Verbinden, was es liefert, davor nach dem Antrieb. device = gemerkter Adapter, car = Auto des Profils. */
export const fitting = (device, car) => Object.keys(VALUES).filter((key) => (device?.offers ? device.offers.includes(key) : !(car?.fuel === 'E' && ENGINE_ONLY.includes(key))));
/** Das braucht die Motoranalyse. Während der Messung fragt die App diese Werte immer mit ab. */
export const ANALYSIS = Object.keys(VALUES).filter((key) => !['gear', 'fill', 'tank', 'ethanol', 'battery'].includes(key));

// Bluetooth-Merkmale gängiger Adapter: [Antworten, Befehle]. Der Veepeak nutzt das erste Paar.
const uuid = (short) => `0000${short}-0000-1000-8000-00805f9b34fb`;
export const LINES = [
  [uuid('fff1'), uuid('fff2')], [uuid('ffe1'), uuid('ffe1')], [uuid('2af0'), uuid('2af1')],
  ['bef8d6c9-9c21-4c9e-b632-bd58c1009f9f', 'bef8d6c9-9c21-4c9e-b632-bd58c1009f9f'],
];
const OBD_NAME = /obd|elm|vee?peak|v-?link|vgate|icar|carista|kiwi/i;
export const isObdName = (name) => OBD_NAME.test(name ?? '');

/** Alle Einzelwerte eines Wegs in der Reihenfolge für calc. */
const partsOf = ({ from, once = [], also = [] }) => [...from, ...once, ...also];
const has = (way, pids) => partsOf(way).every((p) => pids.has(p));
/** Der erste Weg zum Wert, für den das Auto alles liefert: { from, once, calc }, sonst undefined. */
const wayTo = (key, pids) => [VALUES[key], ...(VALUES[key].or ?? [])].find((way) => has(way, pids));
/** Ob das Auto alles liefert, was der Wert braucht. pids = null heißt: noch unbekannt. */
export const isOffered = (key, pids) => !pids || !!wayTo(key, pids);
/** Ob das gemeldete Drehmoment die eigene Reibung schon nicht mehr enthält. */
export const isNet = (pids) => pids.has(0x8e);

/** Eigene Reibung des Motors in Nm, grob aus Hubraum (cm³) und Drehzahl. */
export const frictionOf = (ccm, rpm) => (ccm / 1000) * (6 + rpm / 450);
/** Drehmoment und Leistung ohne die Reibung. Nur positive Werte ändern sich. */
export function withoutFriction(values, ccm, rpm) {
  if (!ccm || !rpm || !(values.torque > 0)) return values;
  const torque = Math.max(0, values.torque - frictionOf(ccm, rpm));
  return { ...values, torque, ...(values.power === undefined ? null : { power: (torque * rpm) / 7023.5 }) };
}

/** Drehmoment und Leistung ohne und mit Reibung: { net, gross }. own = Das Auto hat sie schon abgezogen. Ohne Hubraum fehlt gross. */
export function bothWays(values, ccm, rpm, own) {
  if (!ccm || !rpm || !(values.torque > 0)) return { net: values, gross: null };
  const other = withoutFriction(values, own ? -ccm : ccm, rpm);
  const [net, full] = own ? [values, other] : [other, values];
  return { net, gross: { torque: full.torque, ...(full.power === undefined ? null : { power: full.power }) } };
}

/**
 * Höchstwerte von vor 1.27 ohne eigene Angabe mit Reibung: max = { obd, gross, … }. Die Drehzahl am höchsten Punkt fehlt, darum zählt eine übliche.
 * own = Die Werte sind schon ohne Reibung.
 */
export function splitMax(max, ccm, own) {
  if (max.gross || !ccm || !(max.obd?.torque > 0 || max.obd?.power > 0)) return max;
  const top = max.obd.rpm ?? 6000;
  const gross = {};
  const net = {};
  for (const [key, rpm] of [['torque', 0.55 * top], ['power', 0.92 * top]]) {
    const v = max.obd[key];
    if (!(v > 0)) continue;
    const loss = key === 'torque' ? frictionOf(ccm, rpm) : (frictionOf(ccm, rpm) * rpm) / 7023.5;
    net[key] = own ? v : Math.max(0, v - loss);
    gross[key] = own ? v + loss : v;
  }
  return { ...max, obd: { ...max.obd, ...net }, gross };
}

/**
 * Fehlercodes aus der Antwort auf „03“, „07“ oder „0A“, etwa ['P0299']. head ist der Anfang der Antwort („43“, „47“, „4A“).
 * can = nach dem Anfang steht erst die Anzahl. null, wenn das Auto nicht geantwortet hat.
 */
export function readCodes(text, can, head = '43') {
  const lines = text.split(/[\r\n]+/).map((l) => l.replace(/\s/g, '').toUpperCase()).filter(Boolean);
  const long = lines.filter((l) => /^[0-9A-F]:[0-9A-F]+$/.test(l)).map((l) => l.slice(2)).join('');
  const parts = [...lines.filter((l) => l.startsWith(head) && /^[0-9A-F]+$/.test(l)), ...(long.startsWith(head) ? [long] : [])];
  if (!parts.length) return null;
  const codes = new Set();
  for (const part of parts) {
    const body = part.slice(can ? 4 : 2);
    const most = can ? parseInt(part.slice(2, 4) || '0', 16) : 99;
    for (const code of (body.match(/.{4}/g) ?? []).slice(0, most)) {
      if (code === '0000') continue;
      const first = parseInt(code[0], 16);
      codes.add(`${'PCBU'[first >> 2]}${first & 3}${code.slice(1)}`);
    }
  }
  return [...codes];
}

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
const GEAR = [0x0c, 0x0d]; // Drehzahl und Tempo, daraus wird der Gang

/**
 * Fragt reihum die gewünschten Werte ab. write(text) schickt an den Adapter, seine Antworten kommen über receive(text) zurück.
 * onValues({ rpm: 3000, … }) bekommt jede neue Runde, onReady(pids, codes) einmal die Liste der Werte, die das Auto kennt, und die gespeicherten Fehler.
 */
export class Elm {
  /** onAlive(false) meldet, dass das Auto nicht mehr antwortet, etwa mit Zündung aus, onAlive(true), dass es wieder da ist. */
  constructor(write, wanted, onValues, onReady, onAlive = () => {}) {
    Object.assign(this, { write, wanted, onValues, onReady, onAlive });
    this.alive = true;
    this.buffer = '';
    this.open = null;
    this.closed = false;
    this.known = new Map(); // letzte Einzelwerte
    this.jobs = []; // Aufträge zwischen zwei Runden, etwa Fehler auslesen
    this.ready = false;
    this.lap = null; // ms, so lange dauert eine Abfrage im Mittel
  }

  /** Für die Schätzung der Abtastrate, siehe takt.js. null, solange nichts gemessen ist. */
  get pace() {
    return this.lap && { lap: Math.round(this.lap), batch: this.batch };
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
    this.jobs.splice(0).forEach((job) => job());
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
    for (const base of [0x20, 0x40, 0x60, 0x80, 0xa0]) {
      if (!pids?.has(base)) break;
      supported(answerBytes(await this.ask(`01${hex(base)}`)), base).forEach((p) => pids.add(p));
    }
    if (this.closed) return;
    // Nur CAN-Autos beantworten mehrere Werte auf einmal
    this.can = /[6-9]/.test((await this.ask('ATDPN')).replace(/^\s*A?/, ''));
    this.batch = this.can ? 6 : 1;
    this.onReady(pids, readCodes(await this.ask('03', 3000), this.can));
    this.ready = true;
    if (this.closed) return;
    await this.poll(pids);
  }

  /** Führt job zwischen zwei Runden aus. null, wenn die Verbindung fehlt oder abreißt. */
  between(job) {
    if (this.closed || !this.ready) return Promise.resolve(null);
    return new Promise((done) => {
      this.jobs.push(() => job().catch(() => null).then(done));
    });
  }

  async allCodes() {
    const [stored, pending, permanent] = [
      readCodes(await this.ask('03', 3000), this.can), readCodes(await this.ask('07', 3000), this.can, '47'), readCodes(await this.ask('0A', 3000), this.can, '4A'),
    ];
    return stored && { stored, pending: pending ?? [], permanent: permanent ?? [] };
  }

  /** Alle Fehler: { stored, pending, permanent }, null ohne Antwort. */
  readAll() {
    return this.between(() => this.allCodes());
  }

  /** Löscht den Fehlerspeicher. Liefert { state: 'ok' | 'running' | 'refused' | 'silent', codes }. Bei laufendem Motor schickt die App nichts. */
  clear() {
    return this.between(async () => {
      const rpm = readPids(answerBytes(await this.ask('010C'))).get(0x0c);
      if (rpm === undefined) return { state: 'silent' };
      if (rpm > 0) return { state: 'running' };
      const lines = (await this.ask('04', 6000)).split(/[\r\n]+/).map((l) => l.replace(/\s/g, '').toUpperCase());
      if (!lines.some((l) => l.startsWith('44'))) return { state: lines.some((l) => l.startsWith('7F04')) ? 'refused' : 'silent' };
      await wait(1000);
      return { state: 'ok', codes: await this.allCodes() };
    });
  }

  /** Fragt nach, ob das Auto noch da ist, und meldet eine Änderung. */
  async check() {
    this.tell(supported(answerBytes(await this.ask('0100')), 0).length > 0);
  }

  tell(alive) {
    if (alive === this.alive || this.closed) return;
    this.alive = alive;
    this.onAlive(alive);
  }

  async poll(pids) {
    let slowAt = 0;
    let slowNext = 0;
    let midNext = 0;
    let count = 0;
    let misses = 0;
    while (!this.closed) {
      while (this.jobs.length) await this.jobs.shift()();
      if (this.closed) return;
      const ways = this.wanted().filter((k) => isOffered(k, pids)).map((key) => ({ key, pace: VALUES[key].pace, ...wayTo(key, pids) }));
      const lists = { fast: new Set(), mid: new Set(), slow: new Set() };
      for (const { from, once = [], also = [], pace = 'fast' } of ways) {
        also.forEach((p) => lists.mid.add(p));
        from.forEach((p) => lists[pace].add(p));
        once.filter((p) => !this.known.has(p)).forEach((p) => lists.fast.add(p));
      }
      const { fast } = lists;
      const mid = [...lists.mid].filter((p) => !fast.has(p));
      const slow = [...lists.slow].filter((p) => !fast.has(p));
      const round = [...fast];
      if (slow.length && Date.now() - slowAt > (SLOW * 1000) / slow.length) {
        round.push(slow[slowNext++ % slow.length]);
        slowAt = Date.now();
      }
      // Seltenere Werte füllen freie Plätze der Sammelanfrage, sonst bekommen sie jede dritte Runde eine eigene
      // Drehzahl und Tempo fahren in jeder Sammelanfrage mit, damit der Gang so oft wie möglich kommt
      const core = this.batch >= 4 && GEAR.every((p) => fast.has(p)) ? GEAR : [];
      const size = this.batch - core.length;
      const used = round.length - core.length;
      const free = (size - (used % size)) % size;
      const room = Math.min(mid.length, free || (count % 3 === 0 || !fast.size ? size : 0));
      for (let i = 0; i < room; i++) round.push(mid[midNext++ % mid.length]);
      count++;
      if (!round.length) {
        await wait(300);
        if (count % 10 === 0) await this.check();
        continue;
      }
      const rest = round.filter((p) => !core.includes(p));
      let heard = false;
      for (let i = 0; i === 0 || i < rest.length; i += size) {
        const part = [...core, ...rest.slice(i, i + size)];
        const asked = Date.now();
        const fresh = readPids(answerBytes(await this.ask(`01${part.map(hex).join('')}`)));
        if (fresh.size) this.lap = (this.lap ?? Date.now() - asked) * 0.9 + (Date.now() - asked) * 0.1;
        fresh.forEach((v, p) => this.known.set(p, v));
        if (fresh.size) heard = true;
        this.report(ways, fresh);
      }
      misses = heard ? 0 : misses + 1;
      // Manche Adapter können keine Sammelanfragen
      if (misses === 3 && this.batch > 1) this.batch = 1;
      if (heard) this.tell(true);
      if (misses > 3) await wait(500);
      if (misses > 5) await this.check();
    }
  }

  /** Rechnet aus einer Antwort die Werte aus. fresh = die neuen Einzelwerte, der erste eines Wegs muss dabei sein. */
  report(ways, fresh) {
    const values = {};
    for (const way of ways) {
      const { key, from, calc } = way;
      const all = partsOf(way);
      if (!fresh.has(from[0]) || !all.every((p) => this.known.has(p))) continue;
      const value = calc(...all.map((p) => this.known.get(p)));
      if (value !== undefined && !Number.isNaN(value)) values[key] = value;
    }
    if (Object.keys(values).length && !this.closed) this.onValues(values);
  }
}

const QUIET = 5000; // ms ohne neue Werte, dann verschwinden die Kacheln
const KEEP = 320; // s, länger als der längste Lauf

/** Verlauf der letzten Minuten, dazu aktueller Wert und Maximum seit dem Beginn des Laufs. */
export class ObdLog {
  constructor() {
    this.pedal = null; // kleinste und größte Pedalstellung dieses Autos, bleibt über die Läufe erhalten
    this.reset();
  }

  reset() {
    this.rows = []; // [t, Werte]
    this.now = {};
    this.at = {};
    this.max = {};
    this.gross = {}; // höchstes Drehmoment und höchste Leistung mit Reibung
    this.full = {}; // dasselbe jetzt gerade
    this.min = {}; // nur LOW_VALUES
    this.t = 0;
    this.heard = 0; // Uhrzeit der letzten Werte, in ms
  }

  /** Ob der Adapter gerade Werte liefert. Nur ausgewählt oder verbunden zu sein reicht nicht. */
  get active() {
    return Date.now() - this.heard < QUIET;
  }

  add(t, values, gross) {
    this.t = t;
    this.full = gross ?? {};
    for (const [key, v] of Object.entries(gross ?? {})) this.gross[key] = Math.max(this.gross[key] ?? 0, v);
    if (values.pedal !== undefined) this.pedal = [Math.min(this.pedal?.[0] ?? 100, values.pedal), Math.max(this.pedal?.[1] ?? 0, values.pedal)];
    this.heard = Date.now();
    this.rows.push([t, values]);
    if (this.rows[0][0] < t - KEEP - 10) this.rows = this.rows.filter(([x]) => x >= t - KEEP);
    for (const [key, v] of Object.entries(values)) {
      this.now[key] = v;
      this.at[key] = t;
      this.max[key] = Math.max(this.max[key] ?? -Infinity, v);
      if (LOW_VALUES.includes(key)) this.min[key] = Math.min(this.min[key] ?? Infinity, v);
    }
  }

  resetPeaks() {
    this.max = { ...this.now };
    this.gross = {};
    this.min = Object.fromEntries(Object.entries(this.now).filter(([key]) => LOW_VALUES.includes(key)));
  }

  /** Für die Kacheln: aktuelle Werte und Maxima der gewünschten keys. t ist die Zeit des Sensors. */
  view(keys, t) {
    return { keys, now: Object.fromEntries(keys.filter((k) => t - this.at[k] < 5).map((k) => [k, this.now[k]])), max: { ...this.max }, min: { ...this.min }, gross: { ...this.gross }, full: this.full };
  }

  /** Werte eines Laufs als { rpm: [[Sekunden ab dem Anfang der Kurve, Wert], …] }, undefined ohne Daten. */
  during(begin, seconds) {
    const found = {};
    for (const [t, values] of this.rows) {
      if (t < begin - 1 || t > begin + seconds + 1) continue;
      for (const [key, v] of Object.entries(values)) {
        const fine = 10 ** Math.min(2, VALUES[key].digits + (VALUES[key].digits ? 1 : 0));
        const row = [Math.round((t - begin) * 100) / 100, Math.round(v * fine) / fine];
        const list = (found[key] ??= []);
        const n = list.length;
        // Bleibt ein Wert gleich, reichen Anfang und Ende
        if (n > 1 && list[n - 1][1] === row[1] && list[n - 2][1] === row[1]) list[n - 1] = row;
        else list.push(row);
      }
    }
    for (const key of Object.keys(found)) if (found[key].length < 2) delete found[key];
    return Object.keys(found).length ? found : undefined;
  }
}
