// Einheit für alle Tempo-Angaben. Gemessen und gespeichert wird immer in km/h, umgerechnet wird nur die Anzeige.
export const UNITS = [['kmh', 'km/h'], ['mph', 'mph']];
const KMH_PER_MPH = 1.609344;

let unit = 'kmh';

export function setUnit(next) {
  unit = next === 'mph' ? 'mph' : 'kmh';
}

export const unitName = () => (unit === 'mph' ? 'mph' : 'km/h');
export const toUnit = (kmh) => (unit === 'mph' ? kmh / KMH_PER_MPH : kmh);
/** Auf 0,01 km/h gerundet, damit die Zahl als Schlüssel taugt. */
export const fromUnit = (value) => (unit === 'mph' ? Math.round(value * KMH_PER_MPH * 100) / 100 : value);
/** Ganze Zahl in der gewählten Einheit, 100 km/h ergibt 62 mph. */
export const shown = (kmh) => Math.round(toUnit(kmh));
