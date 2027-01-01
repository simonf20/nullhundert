// Autos, Umbauten und die Autoliste aus dem Netz.
// auto = { id, make, model, year, ccm, fuel, kw, zero, drive, engineKw, electricKw, ...VALUES, tyre, mod }
// mod = null oder { kw, ...VALUES, tyre, note } mit allem, was von der Serie abweicht. Leere Werte sind null.
import AsyncStorage from '@react-native-async-storage/async-storage';
import { inKw, powerName } from './einheit';
import { decimal, t } from './sprache';

const LIST = 'https://simonf20.github.io/nullhundert/';
const FRESH = 14 * 86400000; // danach fragt die App nach einer neuen Liste
const PS_PER_KW = 1.35962;
const FUELS = { B: 'Benzin', D: 'Diesel', E: 'Elektro', G: 'Gas', H: 'Hybrid', W: 'Wasserstoff' };

// Zahlenfelder: Name im Formular, kleinster und größter erlaubter Wert
const STOCK = {
  nm: ['Drehmoment', 10, 20000], rpm: ['Nenndrehzahl', 500, 25000], kg: ['Gewicht', 100, 10000],
  width: ['Breite', 100, 300], height: ['Höhe', 80, 400], area: ['Stirnfläche', 0.3, 12], cw: ['cw-Wert', 0.1, 1.5],
  zero: ['0 - 100 laut Hersteller', 1, 60], year: ['Baujahr', 1885, 2100],
};
/** Was sich durch einen Umbau ändern kann, dazu Leistung und Reifen. */
const MOD = ['nm', 'rpm', 'kg', 'area', 'cw'];
const FILL = 0.84; // So viel von Breite mal Höhe nimmt ein Pkw von vorn üblicherweise ein

/** Farben für Profilbilder, alle mit gut lesbarem Weiß darauf. */
export const COLORS = ['#0060DF', '#C4281C', '#1B7A35', '#8A4FC7', '#B35A00', '#48484C'];

export const DRIVES = [['F', 'Front'], ['R', 'Heck'], ['A', 'Allrad']];

export const toPs = (kw) => kw * PS_PER_KW;
export const fromPs = (ps) => ps / PS_PER_KW;

export const carName = (car) => [car.make, car.model].filter(Boolean).join(' ');

/** Werte, mit denen das Auto gerade fährt: Serie, darüber die Abweichungen. */
export function current(car) {
  const { mod } = car;
  const values = { kw: mod?.kw ?? car.kw, tyre: mod?.tyre || car.tyre };
  for (const key of MOD) values[key] = mod?.[key] ?? car[key];
  return { ...values, area: mod?.area ?? frontalArea(car) };
}

/** Stirnfläche in m², eingetragen oder aus Breite und Höhe geschätzt. */
export function frontalArea({ area, width, height }) {
  return area ?? (width && height ? (width * height * FILL) / 10000 : null);
}

export const powerText = (kw) => (inKw() ? `${Math.round(kw)} kW (${Math.round(toPs(kw))} PS)` : `${Math.round(toPs(kw))} PS (${Math.round(kw)} kW)`);
export const engineText = ({ ccm, fuel }) => [ccm ? `${decimal(ccm / 1000, 1)} l` : null, FUELS[fuel] && t(FUELS[fuel])].filter(Boolean).join(' ');

/** Leistung, Gewicht und Leistungsgewicht in einer Zeile, nur was bekannt ist. */
export function specText({ kw, nm, kg }) {
  return [
    kw && powerText(kw), nm && `${Math.round(nm)} Nm`, kg && `${Math.round(kg)} kg`, kw && kg && `${decimal(kg / (inKw() ? kw : toPs(kw)), 1)} kg/${powerName()}`,
  ].filter(Boolean).map((x) => x.replaceAll(' ', '\u00a0')).join(' · '); // Zahl und Einheit bleiben in einer Zeile
}

/** Ein Lauf behält eine Kopie seines Autos, falls es später umgebaut oder gelöscht wird. */
export const stamp = (car) => (car ? { ...car } : undefined);

/** Das Auto eines Laufs: berichtigte Serienwerte gelten auch für alte Läufe, der Umbau bleibt der von damals. */
export function carOf(run, cfg) {
  if (!run.car) return null;
  const known = cfg.cars.find((c) => c.id === run.car.id);
  return known ? { ...known, mod: run.car.mod } : run.car;
}

export const activeCar = (cfg) => cfg.cars.find((c) => c.id === cfg.car) ?? null;

/** Zu wem ein Lauf gehört. Jeder Gast zählt für sich, ab dem Moment, in dem „Gast“ gewählt wurde. */
/** Kleinste und größte Pedalstellung, die das Auto des Laufs je gemeldet hat. run darf auch { car, guest } sein. */
export const pedalRange = (cfg, run) => {
  const owner = run.demo ? 'demo' : ownerOf(run);
  const highest = run.demo ? undefined : cfg.maxima?.[owner]?.obd?.pedal;
  return [...(cfg.learned[owner]?.pedal ?? []), ...(highest === undefined ? [] : [highest])];
};
export const ownerOf = (run) => run.car?.id ?? `guest${run.guest ?? ''}`;

/** Läufe des gewählten Profils. */
export function runsOf(runs, cfg) {
  const owner = ownerOf({ car: activeCar(cfg), guest: cfg.guest });
  return runs.filter((r) => ownerOf(r) === owner);
}

// --- Beladung ---

/** Beladung eines Laufs als Eingabe. */
export const toLoadForm = (load) => ({
  people: load?.people ?? 1, extra: load?.extra ? text(load.extra) : '', tank: load?.tank ?? null, temperature: text(load?.temperature), error: null,
});

/** Prüft die Beladung. Liefert { load } oder { error }. */
export function readLoad({ people, extra, tank, temperature }) {
  const kg = parse(extra) ?? 0;
  if (!(kg >= 0 && kg <= 2000)) return { error: t('Ungültiger Wert bei „{x}“.', { x: t('Gepäck') }) };
  const cold = temperature.trim().startsWith('-');
  const degrees = parse(temperature.trim().replace(/^-/, ''));
  const value = degrees === null ? null : cold ? -degrees : degrees;
  if (value !== null && !(value >= -40 && value <= 60)) return { error: t('Ungültiger Wert bei „{x}“.', { x: t('Außentemperatur') }) };
  return { load: { people, extra: kg, tank, temperature: value } };
}

// --- Eingabe ---

const text = (v) => {
  if (v === null || v === undefined) return '';
  const plain = String(Math.round(v * 1000) / 1000);
  return decimal(v, plain.split('.')[1]?.length ?? 0);
};
const whole = (v) => text(v === null || v === undefined ? v : Math.round(v));
const power = (kw) => ({ kw: whole(kw), ps: kw ? whole(toPs(kw)) : '', exactKw: kw ?? null });
const fields = (from, keys) => Object.fromEntries(keys.map((key) => [key, text(from[key])]));

/** Felder des Formulars. exactKw merkt sich die ungerundete Leistung, damit 450 PS auch 450 PS bleiben. */
export function toForm(car) {
  const mod = car.mod ?? {};
  return {
    ...car, ...power(car.kw), ...fields(car, Object.keys(STOCK)), tyre: car.tyre ?? '', drive: car.drive ?? null, tuned: !!car.mod,
    newPhoto: null, more: false,
    mod: { ...power(mod.kw), ...fields(mod, MOD), tyre: mod.tyre ?? '', note: mod.note ?? '' },
  };
}

/** Geschätzte Stirnfläche zu den eingetippten Maßen, als Vorschlag im leeren Feld. */
export function suggestedArea(form) {
  const area = frontalArea({ area: null, width: parse(form.width), height: parse(form.height) });
  return area ? decimal(area, 2) : '';
}

/** kW und PS gehören zusammen: Wer das eine ändert, ändert das andere mit. */
export function editPower(form, key, value) {
  const number = parse(value);
  const kw = Number.isFinite(number) ? (key === 'kw' ? number : fromPs(number)) : null;
  const other = key === 'kw' ? 'ps' : 'kw';
  return { ...form, [key]: value, [other]: kw === null ? '' : whole(key === 'kw' ? toPs(kw) : kw), exactKw: kw };
}

/** Zahl aus einer Eingabe mit Komma oder Punkt: null, wenn leer, NaN, wenn unlesbar. */
export function parse(value) {
  const clean = value.trim().replace(',', '.');
  if (!clean) return null;
  return /^\d+(\.\d+)?$/.test(clean) ? Number(clean) : NaN;
}

/** Reifengröße wie 225/45 R17 einheitlich geschrieben, null bei unlesbarer Eingabe. */
function readTyre(value) {
  const m = /^(\d{3})\s*\/\s*(\d{2})\s*[-/ ]?\s*(?:Z?R)?\s*(\d{2})\b/i.exec(value.trim());
  return m ? `${m[1]}/${m[2]} R${m[3]}` : null;
}

/** Liest Leistung, Zahlen und Reifen. Bei einem Fehler nennt error das Feld. */
function readValues(form, keys) {
  const kw = form.kw.trim() || form.ps.trim() ? form.exactKw ?? NaN : null;
  if (kw !== null && !(kw >= 3 && kw <= 3000)) return { error: t('Leistung') };
  const values = { kw };
  for (const key of keys) {
    const [label, min, max] = STOCK[key];
    const v = parse(form[key]);
    if (v !== null && !(v >= min && v <= max)) return { error: t(label) };
    values[key] = v;
  }
  const tyre = form.tyre.trim() ? readTyre(form.tyre) : '';
  if (tyre === null) return { error: t('Reifen') };
  return { values: { ...values, tyre } };
}

/** Prüft das Formular. Liefert { car } oder { error }. */
export function readForm(form) {
  const make = form.make.trim();
  const model = form.model.trim();
  if (!make && !model) return { error: t('Marke oder Modell ist erforderlich.') };
  const stock = readValues(form, Object.keys(STOCK));
  if (stock.error) return { error: t('Ungültiger Wert bei „{x}“.', { x: stock.error }) };
  let mod = null;
  if (form.tuned) {
    const own = readValues(form.mod, MOD);
    if (own.error) return { error: t('Ungültiger abweichender Wert bei „{x}“.', { x: own.error }) };
    mod = { ...own.values, note: form.mod.note.trim() };
    if (Object.values(mod).every((v) => v === null || v === '')) mod = null;
  }
  const { id, ccm, fuel, drive, engineKw, electricKw, color, photo } = form;
  return { car: { id, make, model, color, photo, ccm, fuel, drive, engineKw, electricKw, ...stock.values, mod } };
}

export const emptyCar = () => ({
  id: String(Date.now()), color: null, photo: null, make: '', model: '', ccm: 0, fuel: null, drive: null, engineKw: null, electricKw: null, kw: null, tyre: '',
  ...Object.fromEntries(Object.keys(STOCK).map((key) => [key, null])), mod: null,
});

/** Zeile der Liste [Baujahr, Antrieb, Hubraum, kW, kW elektrisch, kg, Breite, Höhe] als Auto. */
export function fromList(make, model, [year, fuel, ccm, kw, electric, kg, width, height]) {
  const car = { ...emptyCar(), make, model, year, fuel, ccm, kw, kg, width: width || null, height: height || null };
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
