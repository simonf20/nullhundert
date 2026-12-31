// Einheiten für Tempo und Leistung. Gemessen und gespeichert wird immer in km/h und PS, umgerechnet wird nur die Anzeige.
import { useSyncExternalStore } from 'react';

export const UNITS = [['kmh', 'km/h'], ['mph', 'mph']];
const KMH_PER_MPH = 1.609344;

let unit = 'kmh';

export function setUnit(next) {
  unit = next === 'mph' ? 'mph' : 'kmh';
}

/** Schlüssel der gewählten Einheit */
export const unitKey = () => unit;
export const unitName = () => (unit === 'mph' ? 'mph' : 'km/h');
export const toUnit = (kmh) => (unit === 'mph' ? kmh / KMH_PER_MPH : kmh);
/** Auf 0,01 km/h gerundet, damit die Zahl als Schlüssel taugt. */
export const fromUnit = (value, from = unit) => {
  if (from !== 'mph') return value;
  const kmh = Math.round(value * KMH_PER_MPH * 100) / 100;
  // 64 mph sind gerundet genau 103 km/h. Um 0,01 daneben bleibt erkennbar, woher die Zahl stammt.
  return value && Number.isInteger(kmh) ? kmh - 0.01 : kmh;
};
/** Zahlen und Einheit so, wie jemand sie eingegeben hat: glatt in km/h oder glatt in mph. Sonst in der gewählten Einheit. */
export function asEntered(...speeds) {
  const own = speeds.every(Number.isInteger) ? 'kmh' : speeds.every((v) => Math.abs(v / KMH_PER_MPH - Math.round(v / KMH_PER_MPH)) < 0.008) ? 'mph' : unit;
  return { numbers: speeds.map((v) => Math.round(own === 'mph' ? v / KMH_PER_MPH : v)), unit: UNITS.find(([key]) => key === own)[1], foreign: own !== unit };
}
export const limitIn = (kmh, of) => Math.floor(of === 'mph' ? kmh / KMH_PER_MPH : kmh);
/** Ganze Zahl in der gewählten Einheit, 100 km/h ergibt 62 mph. */
export const shown = (kmh) => Math.round(toUnit(kmh));

// Leistung: main ist die Einheit aus den Einstellungen. Ein Tipp auf einen Wert wechselt überall zur anderen, bis zum nächsten Tipp oder Neustart.
export const POWERS = [['PS', 'PS'], ['kW', 'kW']];
const PS_PER_KW = 1.35962;
let main = 'PS';
let turned = false;
let friction = false; // Kacheln für Drehmoment und Leistung zeigen die Werte samt der Reibung im Motor
const listeners = new Set();

export function setPower(next) {
  if ((next === 'kW') === (main === 'kW')) return;
  main = next === 'kW' ? 'kW' : 'PS';
  turned = false;
}

const show = (kw, gross) => {
  turned = kw;
  friction = gross;
  listeners.forEach((listener) => listener());
};
const subscribe = (listener) => {
  listeners.add(listener);
  return () => listeners.delete(listener);
};
const state = () => `${turned}${friction}`;
/** Zeichnet neu, wenn ein Tipp die Darstellung wechselt. */
export const usePower = () => useSyncExternalStore(subscribe, state, state);

export const inKw = () => (main === 'kW') !== turned;
export const powerName = () => (inKw() ? 'kW' : 'PS');
export const toPower = (ps) => (inKw() ? ps / PS_PER_KW : ps);
export const withFriction = () => friction;
export const turnPower = () => show(!turned, friction);
/** Berichte zeigen immer die Einheit aus den Einstellungen. */
export function asMain(make) {
  const before = turned;
  turned = false;
  try {
    return make();
  } finally {
    turned = before;
  }
}

/** Fahrzeugdaten in der gewählten Einheit, umgerechnet wird nur die Leistung. */
export const obdShown = (key, value) => (key === 'power' ? toPower(value) : value);
export const obdUnit = (key, unit) => (key === 'power' ? powerName() : unit);
/** Was ein Tipp auf die Kachel nacheinander zeigt: Leistung in beiden Einheiten, mit gross dazu alles samt Reibung. undefined ohne Auswahl. */
export function turnsOf(key, gross) {
  if (key === 'torque' && gross) return { at: friction ? 1 : 0, count: 2, next: () => show(turned, !friction) };
  if (key !== 'power') return undefined;
  const at = (turned ? 1 : 0) + (friction && gross ? 2 : 0);
  const count = gross ? 4 : 2;
  const next = (at + 1) % count;
  return { at, count, next: () => show(next % 2 === 1, gross ? next > 1 : friction) };
}
