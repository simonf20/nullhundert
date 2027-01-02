// Was in CarPlay unter der großen Zahl steht, wählbar in den Einstellungen. Gegenstück zu CarValue.kt in der Android-App.
import { gText } from './anzeige';
import { obdShown, obdUnit } from './einheit';
import { VALUES, fitting } from './obd';
import { decimal, t, unitText } from './sprache';

const MOVES = { time: 'Zeit', way: 'Strecke', gas: 'Beschl./Verzög. längs', side: 'Beschleunigung quer', slope: 'Steigung' };
const FROM_OBD = ['rpm', 'gear', 'torque', 'power', 'boost', 'oil', 'coolant'];
export const USUAL = ['time', 'way', 'gas'];
export const MOST = 4; // mehr passt nicht auf die Kachel

export const carName = (key) => t(MOVES[key] ?? VALUES[key].name);
/** Alles, was zur Wahl steht, mit den Fahrzeugdaten, die das Auto liefert */
export const carChoice = (device, car) => [...Object.keys(MOVES), ...FROM_OBD.filter((key) => fitting(device, car).includes(key))];
/** Gespeicherte Auswahl ohne das, was es nicht mehr gibt */
export const validCar = (keys) => (Array.isArray(keys) ? [...new Set(keys)].filter((key) => MOVES[key] || FROM_OBD.includes(key)).slice(0, MOST) : USUAL);
/** Fahrzeugdaten darin, die der Adapter abfragen muss */
export const carObd = (keys) => keys.filter((key) => FROM_OBD.includes(key));

/**
 * Die gewählten Werte in einer Zeile, etwa „3,4 s, 41 m, 0,82 g“. Was es gerade nicht gibt, fehlt: Zeit und Strecke ohne laufende Zeit, g-Kräfte im Stand oder ohne Fahrtrichtung.
 * way = fertiger Text, denn bei einer Strecke als Ziel steht sie schon groß da und hier die Geschwindigkeit. grade = Steigung als Anteil, obd = aktuelle Fahrzeugdaten
 */
export function carLine(keys, { seconds, way, live, grade, obd = {} }) {
  const pulls = live.aligned && live.kmh > 3;
  const both = keys.includes('gas') && keys.includes('side');
  const car = (key) => `${decimal(obdShown(key, obd[key]), VALUES[key].digits).replace('-', '−')} ${obdUnit(key, unitText(VALUES[key].unit))}`.trim();
  const make = {
    time: () => seconds !== null && `${decimal(seconds, 1)} s`, way: () => way,
    gas: () => pulls && (both ? t('längs {x} g', { x: gText(live.forward) }) : `${gText(live.forward)} g`), side: () => pulls && t('quer {x} g', { x: gText(live.right) }),
    slope: () => live.kmh > 3 && grade !== null && `${grade <= -0.0005 ? '−' : '+'}${decimal(Math.abs(grade) * 100, 1)} %`,
    gear: () => t('{x}. Gang', { x: Math.round(obd.gear) }), oil: () => t('Öl {x}', { x: car('oil') }), coolant: () => t('Wasser {x}', { x: car('coolant') }),
  };
  return keys.map((key) => (FROM_OBD.includes(key) && obd[key] === undefined ? null : make[key] ? make[key]() : car(key))).filter(Boolean).join(', ');
}

/** Beispiel für die Vorschau */
export const sampleLine = (keys) => carLine(keys, {
  seconds: 3.4, way: '41 m', live: { aligned: true, kmh: 74, forward: 0.82, right: 0.04 }, grade: 0.012, obd: { rpm: 5530, gear: 3, torque: 440, power: 360, boost: 1.45, oil: 98, coolant: 90 },
});
