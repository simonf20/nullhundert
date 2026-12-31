// Verbindet GPS-Gerät und OBD-Adapter über das eigene Bluetooth-Modul (modules/funk) und übersetzt, was sie senden.
// In Expo Go und im Browser gibt es das Modul nicht.
import { requireOptionalNativeModule } from 'expo';
import { GPS_KINDS, GpsStream, kindOf, shakeAnswer } from './geraete';
import { Elm, LINES, VALUES, isObdName, isNet, isOffered } from './obd';

const funk = requireOptionalNativeModule('Funk');
export const hasRadio = !!funk;

const bytesOf = (base64) => Uint8Array.from(atob(base64), (c) => c.charCodeAt(0));
const base64Of = (bytes) => btoa(String.fromCharCode(...bytes));

/** Welche Art Gerät ein Fund ist: { slot, kind } oder null. */
export function sortOut({ name, services }) {
  const kind = kindOf(name);
  if (kind) return { slot: 'gps', kind };
  return isObdName(name) || services.some((s) => s.startsWith('0000fff0')) ? { slot: 'obd' } : null;
}

class GpsLink {
  constructor({ id, kind }, { onFix, onImu, onStatus }) {
    Object.assign(this, { id, kind, onStatus });
    this.stream = new GpsStream(kind, onFix, (status) => onStatus({ state: 'on', ...status }), onImu);
  }

  start(characteristics) {
    const { notify, shake } = GPS_KINDS[this.kind];
    if (!characteristics.includes(notify)) return this.onStatus({ state: 'strange' });
    this.onStatus({ state: 'on', satellites: 0, fix: false });
    if (shake) funk.read(this.id, shake);
    return funk.notify(this.id, notify);
  }

  receive(characteristic, bytes, time) {
    const { notify, shake } = GPS_KINDS[this.kind];
    if (characteristic === shake) funk.write(this.id, shake, base64Of(shakeAnswer(bytes)));
    if (characteristic === notify) this.stream.add(bytes, time);
  }

  end() {}
}

/** OBD-Adapter. Erst wenn das Auto antwortet, ist er bereit. */
class ObdLink {
  constructor({ id }, { onValues, onStatus, wanted }) {
    Object.assign(this, { id, onValues, onStatus, wanted });
  }

  start(characteristics) {
    const line = LINES.find((pair) => pair.every((c) => characteristics.includes(c)));
    if (!line) return this.onStatus({ state: 'strange' });
    [this.answers] = line;
    funk.notify(this.id, this.answers);
    this.onStatus({ state: 'car' });
    this.elm = new Elm(
      (text) => funk.write(this.id, line[1], base64Of(Array.from(text, (c) => c.charCodeAt(0)))), this.wanted, this.onValues,
      (pids, codes) => this.onStatus({ state: 'on', codes, offers: Object.keys(VALUES).filter((key) => isOffered(key, pids)), net: isNet(pids) }),
      (alive) => this.onStatus({ state: alive ? 'on' : 'car' }),
    );
    return this.elm.run().catch(() => {});
  }

  receive(characteristic, bytes) {
    if (characteristic === this.answers) this.elm?.receive(String.fromCharCode(...bytes));
  }

  readCodes() {
    return this.elm?.readAll() ?? Promise.resolve(null);
  }

  clearCodes() {
    return this.elm?.clear() ?? Promise.resolve(null);
  }

  get pace() {
    return this.elm?.pace ?? null;
  }

  end() {
    this.elm?.close();
    this.elm = null;
  }
}

/**
 * handlers = { onFix(fix), onImu(beschleunigung), onValues(werte), onStatus(slot, status), wanted() }
 * status.state: 'search' wird gesucht, 'car' wartet auf das Auto, 'on' liefert Werte, 'strange' unbekannter Adapter, 'off' Bluetooth aus, 'denied' nicht erlaubt.
 */
export class Devices {
  constructor(handlers) {
    this.handlers = handlers;
    this.links = {}; // je Platz (gps, obd) das verbundene Gerät
    this.radio = 'wait';
    this.onFound = null;
    this.opened = false;
  }

  open() {
    if (this.opened) return;
    this.opened = true;
    funk.addListener('state', ({ state }) => {
      this.radio = state;
      for (const slot of Object.keys(this.links)) this.search(slot);
      this.onRadio?.(state);
    });
    funk.addListener('found', (found) => this.onFound?.(found));
    funk.addListener('link', ({ id, connected, characteristics }) => {
      const slot = Object.keys(this.links).find((s) => this.links[s].id === id);
      if (!slot) return;
      const { link } = this.links[slot];
      link?.end();
      this.links[slot].link = null;
      if (!connected) return this.search(slot);
      const { device } = this.links[slot];
      const shared = { ...this.handlers, onStatus: (status) => this.links[slot]?.id === id && this.handlers.onStatus(slot, status) };
      this.links[slot].link = slot === 'gps' ? new GpsLink(device, shared) : new ObdLink(device, shared);
      return this.links[slot].link.start(characteristics);
    });
    funk.addListener('data', ({ id, characteristic, value, time }) => {
      const entry = Object.values(this.links).find((l) => l.id === id);
      entry?.link?.receive(characteristic, bytesOf(value), time);
    });
    funk.open();
  }

  search(slot) {
    this.handlers.onStatus(slot, { state: this.radio === 'off' || this.radio === 'denied' ? this.radio : 'search' });
  }

  /** devices = { gps, obd }, leere Plätze werden getrennt. */
  use(devices) {
    if (!funk) return;
    for (const slot of ['gps', 'obd']) {
      const device = devices[slot];
      const old = this.links[slot];
      if (old?.id === device?.id) continue;
      if (old) {
        old.link?.end();
        delete this.links[slot];
        funk.disconnect(old.id);
        this.handlers.onStatus(slot, null);
      }
      if (device) {
        this.links[slot] = { id: device.id, device, link: null };
        this.open();
        this.search(slot);
        funk.connect(device.id);
      }
    }
  }

  /** Fehlerspeicher auslesen oder löschen, siehe Elm. null ohne verbundenes Auto. */
  readCodes() {
    return this.links.obd?.link?.readCodes() ?? Promise.resolve(null);
  }

  /** Dauer und Größe einer Abfrage, siehe Elm. null ohne verbundenes Auto. */
  pace() {
    return this.links.obd?.link?.pace ?? null;
  }

  clearCodes() {
    return this.links.obd?.link?.clearCodes() ?? Promise.resolve(null);
  }

  /** Sucht Geräte in der Nähe. onFound({ id, name, services }), onRadio(Zustand). Liefert eine Funktion zum Beenden. */
  scan(onFound, onRadio) {
    this.onFound = onFound;
    this.onRadio = onRadio;
    this.open();
    onRadio(this.radio);
    funk.scan(true);
    return () => {
      this.onFound = null;
      this.onRadio = null;
      funk.scan(false);
    };
  }
}
