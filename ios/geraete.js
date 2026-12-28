// Nachrichten externer GPS-Geräte lesen, gleich wie Devices.kt in der Android-App.
// RaceBox: Beschreibung des Herstellers („RaceBox BLE Protocol“). dragy: inoffiziell, aus öffentlichen Projekten.
// Beide verpacken ihre Werte im UBX-Format von u-blox. Eine Bluetooth-Meldung enthält ein Stück davon oder mehrere Nachrichten.

export const GPS_KINDS = {
  racebox: {
    label: 'RaceBox', rate: 25,
    name: /^RaceBox/i, service: '6e400001-b5a3-f393-e0a9-e50e24dcca9e', notify: '6e400003-b5a3-f393-e0a9-e50e24dcca9e',
  },
  dragy: {
    label: 'dragy', rate: 10,
    name: /^(DRG70|DRG71|DRGPR|DRGLT)/i, service: '0000fd00-0000-1000-8000-00805f9b34fb', notify: '0000fd02-0000-1000-8000-00805f9b34fb',
    shake: '0000fd03-0000-1000-8000-00805f9b34fb',
  },
  // Tempo vom OBD-Adapter, Ort vom Handy (autotempo.js). Kein eigenes Gerät.
  obd: { label: 'OBD + GPS', name: /(?!)/ },
};
export const kindOf = (name) => Object.keys(GPS_KINDS).find((k) => GPS_KINDS[k].name.test(name ?? '')) ?? null;

/** dragy sendet erst, wenn die App zwei zufällige Bytes so beantwortet. */
export const shakeAnswer = ([a, b]) => [a, b, a ^ b, a & b];

const MAX_LENGTH = 1024;

/** Setzt Nachrichten aus Bluetooth-Stücken zusammen. onMessage(klasse, id, DataView) */
export class UbxReader {
  constructor(onMessage) {
    this.onMessage = onMessage;
    this.buffer = [];
  }

  add(bytes) {
    this.buffer.push(...bytes);
    const b = this.buffer;
    let at = 0;
    while (b.length - at >= 8) {
      const length = b[at + 4] | (b[at + 5] << 8);
      if (b[at] !== 0xb5 || b[at + 1] !== 0x62 || length > MAX_LENGTH) {
        at++;
        continue;
      }
      if (b.length - at < length + 8) break;
      let ckA = 0;
      let ckB = 0;
      for (let i = at + 2; i < at + 6 + length; i++) {
        ckA = (ckA + b[i]) & 255;
        ckB = (ckB + ckA) & 255;
      }
      if (ckA !== b[at + 6 + length] || ckB !== b[at + 7 + length]) {
        at++;
        continue;
      }
      this.onMessage(b[at + 2], b[at + 3], new DataView(Uint8Array.from(b.slice(at + 6, at + 6 + length)).buffer));
      at += length + 8;
    }
    this.buffer = b.slice(at);
  }
}

const WEEK = 604800; // s

/** Werte einer Nachricht, null ohne brauchbares GPS. clock ist die Uhr des Geräts in Sekunden. */
export function readMessage(type, id, d) {
  // [Tempo, Kurs, Tempofehler, Höhe, Ortsfehler, Höhenfehler]
  let at;
  if (type === 0xff && id === 0x01 && d.byteLength >= 80) at = [48, 52, 56, 36, 40, 44]; // RaceBox
  else if (type === 0x01 && id === 0x07 && d.byteLength >= 92) at = [60, 64, 68, 36, 40, 44]; // u-blox NAV-PVT, dragy
  else return null;
  if (d.getUint8(20) !== 3 || !(d.getUint8(21) & 1)) return { satellites: d.getUint8(23), fix: null };
  const int = (offset) => d.getInt32(offset, true);
  const speed = Math.max(0, int(at[0]) / 1000);
  return {
    satellites: d.getUint8(23),
    fix: {
      clock: d.getUint32(0, true) / 1000, speed, sigma: int(at[2]) / 1000, course: speed > 1 ? (int(at[1]) / 1e5 + 360) % 360 : undefined,
      altitude: int(at[3]) / 1000, accuracy: int(at[4]) / 1000, altitudeSigma: int(at[5]) / 1000, lat: int(28) / 1e7, lon: int(24) / 1e7,
    },
  };
}

/**
 * Rechnet die Uhr des Geräts auf die des Handys um. Der kleinste Abstand zwischen beiden passt am besten, alles darüber ist Wartezeit im Funk.
 * Nur ein Wert pro Sekunde treibt Start- und Stopperkennung an wie beim Handy-GPS, die übrigen (between) machen die Zeiten genauer.
 */
export class DeviceClock {
  constructor() {
    this.lag = null;
    this.last = null;
    this.second = null;
  }

  /** arrived in Sekunden Uhrzeit. null bei doppelten oder veralteten Werten. */
  stamp(fix, arrived) {
    const { clock, ...rest } = fix;
    if (this.last !== null && clock < this.last - WEEK / 2) this.lag = null; // neue GPS-Woche
    else if (this.last !== null && clock <= this.last) return null;
    this.last = clock;
    const lag = arrived - clock;
    // Ein Sprung heißt: Das Gerät hat seine Uhr gestellt
    if (this.lag === null || lag < this.lag || lag > this.lag + 5) this.lag = lag;
    const second = Math.floor(clock + 1e-6);
    const between = second === this.second;
    this.second = second;
    return { ...rest, time: clock + this.lag, external: true, ...(between ? { between } : null) };
  }
}

/** Macht aus Bluetooth-Stücken Fixes mit der Uhrzeit des Handys. onStatus({ satellites, fix }) nur bei einer Änderung. */
export class GpsStream {
  constructor(kind, onFix, onStatus) {
    this.clock = new DeviceClock();
    this.arrived = 0;
    this.told = '';
    this.reader = new UbxReader((type, id, view) => {
      const message = readMessage(type, id, view);
      if (!message) return;
      const { satellites, fix } = message;
      const next = `${satellites} ${!!fix}`;
      if (next !== this.told) onStatus?.({ satellites, fix: !!fix });
      this.told = next;
      const stamped = fix && this.clock.stamp(fix, this.arrived);
      if (stamped) onFix({ ...stamped, source: kind });
    });
  }

  /** time = Ankunft in Sekunden Uhrzeit. */
  add(bytes, time) {
    this.arrived = time;
    this.reader.add(bytes);
  }
}

/** Baut eine Nachricht, wie das Gerät sie sendet, für Demo und Tests. fix = null heißt: noch keine Satelliten. */
export function packMessage(kind, clock, fix) {
  const racebox = kind === 'racebox';
  const d = new DataView(new ArrayBuffer(racebox ? 80 : 92));
  const [speed, course, sigma] = racebox ? [48, 52, 56] : [60, 64, 68];
  const int = (offset, value) => d.setInt32(offset, Math.round(value), true);
  d.setUint32(0, Math.round(clock * 1000), true);
  d.setUint8(20, fix ? 3 : 0);
  d.setUint8(21, fix ? 1 : 0);
  d.setUint8(23, fix ? 17 : 3);
  if (fix) {
    int(24, fix.lon * 1e7);
    int(28, fix.lat * 1e7);
    int(36, fix.altitude * 1000);
    int(40, fix.accuracy * 1000);
    int(44, fix.altitudeSigma * 1000);
    int(speed, fix.speed * 1000);
    int(course, (fix.course ?? 0) * 1e5);
    int(sigma, fix.sigma * 1000);
  }
  const body = [racebox ? 0xff : 0x01, racebox ? 0x01 : 0x07, d.byteLength & 255, d.byteLength >> 8, ...new Uint8Array(d.buffer)];
  let ckA = 0;
  let ckB = 0;
  for (const b of body) {
    ckA = (ckA + b) & 255;
    ckB = (ckB + ckA) & 255;
  }
  return [0xb5, 0x62, ...body, ckA, ckB];
}
