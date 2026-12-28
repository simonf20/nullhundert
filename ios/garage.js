// Autos, Umbauten und die Autoliste aus dem Netz.
// auto = { id, make, model, year, ccm, fuel, kw, nm, kg, zero, engineKw, electricKw, mod: null | { kw, nm, kg, note } }
// Leere Werte sind null. mod enthält nur, was von der Serie abweicht.
import AsyncStorage from '@react-native-async-storage/async-storage';
import { decimal, t } from './sprache';

const LIST = 'https://simonf20.github.io/nullhundert/';
const FRESH = 14 * 86400000; // danach fragt die App nach einer neuen Liste
const PS_PER_KW = 1.35962;
const FUELS = { B: 'Benzin', D: 'Diesel', E: 'Elektro', G: 'Gas', H: 'Hybrid', W: 'Wasserstoff' };

export const toPs = (kw) => kw * PS_PER_KW;
export const fromPs = (ps) => ps / PS_PER_KW;

export const carName = (car) => [car.make, car.model].filter(Boolean).join(' ');

/** Werte, mit denen das Auto gerade fährt: Serie, darüber die Abweichungen. */
export function current(car) {
  const { mod } = car;
  return { kw: mod?.kw ?? car.kw, nm: mod?.nm ?? car.nm, kg: mod?.kg ?? car.kg };
}

export const powerText = (kw) => `${Math.round(kw)} kW (${Math.round(toPs(kw))} PS)`;
export const engineText = ({ ccm, fuel }) => [ccm ? `${decimal(ccm / 1000, 1)} l` : null, FUELS[fuel] && t(FUELS[fuel])].filter(Boolean).join(' ');

/** Leistung, Gewicht und Leistungsgewicht in einer Zeile, nur was bekannt ist. */
export function specText({ kw, nm, kg }) {
  return [
    kw && powerText(kw), nm && `${Math.round(nm)} Nm`, kg && `${Math.round(kg)} kg`, kw && kg && `${decimal(kg / toPs(kw), 1)} kg/PS`,
  ].filter(Boolean).join(' · ');
}

/** Was ein Lauf über sein Auto behält, auch wenn es später umgebaut oder gelöscht wird. */
export function stamp(car) {
  return car ? { id: car.id, name: carName(car), ...current(car), tuned: !!car.mod } : undefined;
}

export const activeCar = (cfg) => cfg.cars.find((c) => c.id === cfg.car) ?? null;

/** Läufe des gewählten Autos. Ohne Garage gehören alle zusammen. */
export const runsOf = (runs, cfg) => (activeCar(cfg) ? runs.filter((r) => r.car?.id === cfg.car) : runs);

// --- Eingabe ---

const text = (v, digits = 0) => (v === null || v === undefined ? '' : decimal(v, digits));
const power = (kw) => ({ kw: text(kw), ps: kw ? text(toPs(kw)) : '', exactKw: kw ?? null });

/** Felder des Formulars. exactKw merkt sich die ungerundete Leistung, damit 450 PS auch 450 PS bleiben. */
export function toForm(car) {
  const mod = car.mod ?? {};
  return {
    ...car, year: text(car.year), ...power(car.kw), nm: text(car.nm), kg: text(car.kg), zero: text(car.zero, 1), tuned: !!car.mod,
    mod: { ...power(mod.kw), nm: text(mod.nm), kg: text(mod.kg), note: mod.note ?? '' },
  };
}

/** kW und PS gehören zusammen: Wer das eine ändert, ändert das andere mit. */
export function editPower(form, key, value) {
  const number = parse(value);
  const kw = Number.isFinite(number) ? (key === 'kw' ? number : fromPs(number)) : null;
  const other = key === 'kw' ? 'ps' : 'kw';
  return { ...form, [key]: value, [other]: kw === null ? '' : text(key === 'kw' ? toPs(kw) : kw), exactKw: kw };
}

function parse(value) {
  const clean = value.trim().replace(',', '.');
  if (!clean) return null;
  return /^\d+(\.\d+)?$/.test(clean) ? Number(clean) : NaN;
}

const inRange = (v, min, max) => v === null || (v >= min && v <= max);

/** Prüft das Formular. Liefert { car } oder { error }. */
export function readForm(form) {
  const make = form.make.trim();
  const model = form.model.trim();
  if (!make && !model) return { error: t('Gib mindestens Marke oder Modell ein.') };
  const read = (f) => ({ kw: f.kw.trim() || f.ps.trim() ? f.exactKw ?? NaN : null, nm: parse(f.nm), kg: parse(f.kg) });
  const okay = (v) => inRange(v.kw, 3, 3000) && inRange(v.nm, 10, 20000) && inRange(v.kg, 100, 10000);
  const stock = read(form);
  const year = parse(form.year);
  const zero = parse(form.zero);
  if (!okay(stock) || !inRange(year, 1885, 2100) || !inRange(zero, 1, 60)) return { error: t('Prüfe die Serienwerte. Mindestens eine Zahl passt nicht.') };
  let mod = null;
  if (form.tuned) {
    const own = read(form.mod);
    if (!okay(own)) return { error: t('Prüfe die abweichenden Werte. Mindestens eine Zahl passt nicht.') };
    mod = { ...own, note: form.mod.note.trim() };
    if (own.kw === null && own.nm === null && own.kg === null && !mod.note) mod = null;
  }
  const { id, ccm, fuel, engineKw, electricKw } = form;
  return { car: { id, make, model, year, ccm, fuel, ...stock, zero, engineKw, electricKw, mod } };
}

export const emptyCar = () => ({
  id: String(Date.now()), make: '', model: '', year: null, ccm: 0, fuel: null, kw: null, nm: null, kg: null, zero: null,
  engineKw: null, electricKw: null, mod: null,
});

/** Zeile der Liste [Baujahr, Antrieb, Hubraum, kW, kW elektrisch, kg] als Auto. */
export function fromList(make, model, [year, fuel, ccm, kw, electric, kg]) {
  const car = { ...emptyCar(), make, model, year, fuel, ccm, kw, kg };
  // Das Register kennt bei Hybriden nur die einzelnen Motoren, nicht die gemeinsame Leistung
  return electric ? { ...car, engineKw: kw, electricKw: electric } : car;
}

// --- Autoliste ---

/** Holt eine Datei der Liste. Ohne Netz gilt der letzte geladene Stand. */
async function load(name) {
  const key = `autos:${name}`;
  let saved = null;
  try {
    saved = JSON.parse(await AsyncStorage.getItem(key));
  } catch {
    // Unlesbar: neu laden
  }
  if (saved && Date.now() - saved.time < FRESH) return saved.data;
  const stopper = new AbortController();
  const timer = setTimeout(() => stopper.abort(), 15000);
  try {
    const answer = await fetch(`${LIST}${name}.json`, { signal: stopper.signal });
    if (!answer.ok) throw new Error(`HTTP ${answer.status}`);
    const data = await answer.json();
    AsyncStorage.setItem(key, JSON.stringify({ time: Date.now(), data })).catch(() => {});
    return data;
  } catch (e) {
    if (saved) return saved.data;
    throw e;
  } finally {
    clearTimeout(timer);
  }
}

/** Alle Marken als [Datei, Name]. */
export const loadMakes = async () => (await load('marken')).marken;
/** Modelle einer Marke als [Name, Zeilen]. */
export const loadModels = (file) => load(file);
