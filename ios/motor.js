// Motoranalyse nach einem Lauf, gleich wie Motor.kt in der Android-App. Rechnet nur mit gespeicherten Werten, nie live.
// run.obd = { rpm: [[Sekunden ab dem Anfang der Kurve, Wert], …], … }
import { FIRST, JUMP, numbers, surely } from './gaenge';
import { current } from './garage';
import { overSpeed } from './leistung';
import { CURVE_STEP } from './messung';
import { withoutFriction } from './obd';
import { pedalShare } from './pedal';

const PS = 7023.5; // Nm · U/min je PS
const FULL = 85; // % vom Weg des Gaspedals, ab hier gilt Vollgas
// So weit schwankt das Verhältnis innerhalb eines Gangs. Bei wenig Tempo wiegt der Messfehler mehr.
const within = (kmh) => 0.04 + 1.2 / kmh;
const BIN = 250; // U/min
const RETARD = 4; // °, so weit nimmt ein gesunder Motor bei Vollgas nichts zurück
const G = 9.81;
export const QUARTER_MILE = 402.336; // m

const sureOf = (gears) => surely(gears.map(([r, n]) => ({ r, n })), 3).map((g) => g.r);
const sum = (list) => list.reduce((a, b) => a + b, 0);
const mean = (list) => sum(list) / list.length;
const median = (list) => [...list].sort((a, b) => a - b)[Math.floor(list.length / 2)];
const least = (list, by) => list.reduce((a, b) => (by(b) < by(a) ? b : a));

/** Wert einer Reihe [[x, y], …] an der Stelle x, null außerhalb. */
export function valueAt(rows, x) {
  if (!rows?.length || x < rows[0][0] || x > rows[rows.length - 1][0]) return null;
  let i = 1;
  while (i < rows.length - 1 && rows[i][0] < x) i++;
  if (rows.length === 1) return rows[0][1];
  const [[a, y], [b, z]] = [rows[i - 1], rows[i]];
  return b > a ? y + ((z - y) * (x - a)) / (b - a) : z;
}

/** Gleichbleibende Werte sind nur mit Anfang und Ende gespeichert. Hier stehen sie wieder zu jeder gemeldeten Drehzahl. */
const dense = (rows, obd) => obd.rpm.map(([t]) => [t, valueAt(rows, t)]).filter(([, v]) => v !== null);

/** Der zuletzt gemeldete Wert, für seltene Messwerte. */
function lastBefore(rows, t) {
  let found = null;
  for (const [x, v] of rows ?? []) if (x <= t || found === null) found = v;
  return found;
}

/** Tempo in km/h zur Zeit t aus der gemessenen Kurve. */
function speedAt(curve, t) {
  const i = t / CURVE_STEP;
  const low = Math.floor(i);
  if (i < 0 || low >= curve.length - 1) return null;
  return curve[low] + (curve[low + 1] - curve[low]) * (i - low);
}

/** Um wie viele Sekunden die Fahrzeugdaten nachgehen. Das Autotempo muss zur gemessenen Kurve passen. */
export function lagOf({ curve, obd }) {
  const rows = (obd.car ?? []).filter(([, v]) => v > 10);
  let best = null;
  for (let step = 0; step <= 25; step++) {
    const lag = step * 0.02;
    const pairs = rows.map(([t, c]) => [c, speedAt(curve, t - lag)]).filter(([, v]) => v !== null && v > 10);
    if (pairs.length < 8) continue;
    // Ausgleichsgerade, denn Autos runden das Tempo ab und zählen den Reifenumfang anders
    const [mc, mv] = [mean(pairs.map((p) => p[0])), mean(pairs.map((p) => p[1]))];
    const factor = sum(pairs.map(([c, v]) => (c - mc) * (v - mv))) / Math.max(1e-6, sum(pairs.map(([, v]) => (v - mv) ** 2)));
    const error = mean(pairs.map(([c, v]) => (c - mc - factor * (v - mv)) ** 2));
    if (!best || error < best.error) best = { lag, error, span: Math.max(...pairs.map((p) => p[1])) - Math.min(...pairs.map((p) => p[1])) };
  }
  return best && best.span > 20 ? best.lag : 0.1;
}

/**
 * Viele Autos melden am Gaspedal die Spannung des Fühlers, etwa 15 % ohne und 80 % mit Vollgas. Dann rechnet die App auf 0 bis 100 % um.
 * range = kleinster und größter Wert, den das Auto je gemeldet hat. Daran zeigt sich, wo bei ihm der Anschlag liegt.
 * Wer nie richtig Gas gab, soll dabei nicht auf Vollgas kommen. Sind die Stellungen angelernt (taught), gelten nur sie, siehe pedal.js.
 */
export function pedalOf(rows, range = [], taught = null) {
  if (!rows?.length) return rows;
  if (taught) return rows.map(([t, v]) => [t, pedalShare(taught, v)]);
  const values = [...rows.map((r) => r[1]), ...range];
  const [low, high] = [Math.min(...values), Math.max(...values)];
  const offset = low >= 5 && low < 30;
  if (high >= 92 || high < (offset ? 65 : 75)) return rows;
  const zero = offset ? low : 0;
  return rows.map(([t, v]) => [t, Math.max(0, ((v - zero) / (high - zero)) * 100)]);
}

/** Ob sich an den Werten der Anschlag des Pedals erkennen lässt, siehe pedalOf. */
export const pedalKnown = (range) => range.length > 0 && Math.max(...range) >= (Math.min(...range) >= 5 && Math.min(...range) < 30 ? 65 : 75);

/** Zusammenhängende Anstiege der Drehzahl: [{ from, to }]. Fällt sie, hat das Getriebe geschaltet oder der Fuß ist vom Gas. Den Gang braucht es dafür nicht. */
export function risesOf(rows) {
  const list = [];
  let open = [];
  const close = () => {
    if (open.length >= 3 && open[open.length - 1][1] - open[0][1] >= 700) list.push({ from: open[0][0], to: open[open.length - 1][0] });
    open = [];
  };
  for (const row of rows) {
    const before = open[open.length - 1];
    if (row[1] < 1200 || (before && (row[1] < before[1] - Math.max(80, before[1] * 0.03) || row[0] - before[0] > 2))) close();
    if (row[1] >= 1200) open.push(row);
  }
  close();
  return list;
}

/** Zeitabschnitte mit festem Verhältnis von Drehzahl zu Tempo: [{ ratio, from, to, first, last, gear }], Drehzahlen am Anfang und Ende. gears = gelernte Verhältnisse. */
function gearParts({ curve, obd }, lag, gears) {
  const points = obd.rpm.map(([t, rpm]) => ({ t, rpm, kmh: speedAt(curve, t - lag) })).filter((p) => p.kmh !== null && p.kmh > 8 && p.rpm > 1000);
  const parts = [];
  let open = [];
  const close = () => {
    if (open.length >= 3) {
      const ratio = sum(open.map((p) => p.rpm)) / sum(open.map((p) => p.kmh));
      const before = parts[parts.length - 1];
      const part = { ratio, from: open[0].t, to: open[open.length - 1].t, first: open[0].rpm, last: open[open.length - 1].rpm };
      if (before && Math.abs(ratio / before.ratio - 1) < 0.08) Object.assign(before, { to: part.to, last: part.last });
      else parts.push(part);
    }
    open = [];
  };
  for (const p of points) {
    if (open.length && Math.abs((p.rpm / p.kmh / sum(open.map((q) => q.rpm))) * sum(open.map((q) => q.kmh)) - 1) > within(p.kmh)) close();
    open.push(p);
  }
  close();
  // Nummern aus den gelernten Verhältnissen, ersatzweise beginnt ein Lauf aus dem Stand im ersten Gang
  const sure = sureOf(gears);
  const names = numbers(sure);
  let before = null;
  for (const part of parts) {
    const near = sure.findIndex((r) => Math.abs(part.ratio / r - 1) < 0.07);
    part.gear = near >= 0 ? names[near] : null;
    if (part.gear === null && before) {
      const step = before.ratio / part.ratio;
      if (before.gear !== null && step < JUMP && step > 1 / JUMP) part.gear = before.gear + (step > 1 ? 1 : -1);
    } else if (part.gear === null && curve[0] < 3 && part.ratio >= FIRST) {
      part.gear = 1;
    }
    before = part;
  }
  return parts;
}

/**
 * Der Lauf mit nachgerechnetem Gang. Während der Fahrt kennt die App die Übersetzungen womöglich noch nicht.
 * Hinterher zeigt jeder Sprung von Drehzahl zu Tempo einen Gangwechsel, gezählt wird ab dem Anfahren oder nach den gelernten Verhältnissen.
 */
export function withGears(run, gears = []) {
  if (!((run?.obd?.rpm?.length ?? 0) > 5) || run.car?.fuel === 'E') return run;
  const parts = gearParts(run, lagOf(run), gears).filter((p) => p.gear);
  return parts.length ? { ...run, obd: { ...run.obd, gear: parts.flatMap((p) => [[p.from, p.gear], [p.to, p.gear]]) } } : run;
}

/** Drehmoment ohne Angabe des Autos: aus Beschleunigung und Gewicht, grob. */
function torqueFromDriving({ curve }, kg, rpm, kmh, t) {
  const [a, b] = [speedAt(curve, t - 0.3), speedAt(curve, t + 0.3)];
  if (!kg || a === null || b === null || kmh < 20) return null;
  const v = kmh / 3.6;
  const force = kg * 1.08 * ((b - a) / 3.6 / 0.6) + 0.42 * v * v + 0.012 * kg * G;
  return (((force * v) / 0.88) / (rpm * Math.PI / 30));
}

/**
 * Drehmoment über der Drehzahl aus allen Anstiegen der Drehzahl: { rows: [[U/min, Nm], …], full }.
 * Zuerst zählt nur Vollgas. Reicht das nicht, nimmt die App alle Anstiege, dann ist full false und die Kurve womöglich zu niedrig.
 * Ohne brauchbaren Anstieg zählt jeder Messwert, denn eine Kurve soll es immer geben.
 */
function torqueCurve(run, lag, kg) {
  const { obd } = run;
  const wide = (t) => {
    if (obd.pedal) return (valueAt(obd.pedal, t) ?? 0) >= FULL;
    return obd.load ? (lastBefore(obd.load, t) ?? 0) >= 80 : true;
  };
  const rises = risesOf(obd.rpm);
  const collect = (all, spans = rises, fewest = 4) => {
    const bins = new Map();
    const pulling = obd.torque || all; // die Schätzung schwankt, bei Vollgas zählt darum ihr Mittel
    for (const { from, to } of spans) {
      let last = null;
      const inside = obd.rpm.filter(([t]) => t >= from && t <= to);
      for (const [t, rpm] of inside) {
        if (!all && !wide(t)) continue;
        const nm = obd.torque ? valueAt(obd.torque, t) : torqueFromDriving(run, kg, rpm, speedAt(run.curve, t - lag), t - lag);
        // Kurz vor dem Schalten nimmt das Getriebe Drehmoment weg
        if (nm === null || nm <= 0 || (t === to && last !== null && nm < 0.8 * last)) continue;
        last = nm;
        const key = Math.round(rpm / BIN) * BIN;
        bins.set(key, [...(bins.get(key) ?? []), nm]);
      }
    }
    // Mehrere Gänge kommen an derselben Drehzahl vorbei. Es zählen die, in denen der Motor zieht. Ganz wenig Drehmoment gehört noch zum Gasgeben oder Schalten.
    const top = Math.max(0, ...[...bins.values()].flat());
    const rows = [...bins].sort((a, b) => a[0] - b[0]).map(([rpm, list]) => [rpm, mean(pulling ? list.filter((nm) => nm >= 0.85 * Math.max(...list)) : list)]).filter(([, nm]) => !pulling || nm > 0.3 * top);
    const near = (a, b) => b && Math.abs(a[0] - b[0]) <= 2 * BIN;
    return rows.length < fewest ? [] : rows.map((row, i) => [row[0], near(row, rows[i - 1]) && near(row, rows[i + 1]) ? (rows[i - 1][1] + 2 * row[1] + rows[i + 1][1]) / 4 : row[1]]);
  };
  const best = collect(false);
  if (best.length) return { rows: best, full: true };
  const some = collect(true);
  return { rows: some.length ? some : collect(true, [{ from: -Infinity, to: Infinity }], 2), full: false };
}

/** Die Drehzahl, ab der der nächste Gang mehr Zug bringt. late heißt: Das tritt im gemessenen Bereich nicht ein. */
export function bestShift(curve, from, to) {
  const top = curve[curve.length - 1][0];
  const peak = curve.reduce((a, b) => (b[1] > a[1] ? b : a))[0];
  for (let rpm = Math.max(2000, peak); rpm <= top; rpm += 50) {
    const after = valueAt(curve, (rpm * to) / from);
    if (after !== null && after * to >= valueAt(curve, rpm) * from) return { rpm, kmh: rpm / from, late: false };
  }
  return { rpm: top, kmh: top / from, late: true };
}

/** Schaltvorgänge nach oben mit Tempo, Drehzahl, Last und ungefährer Dauer. */
function shiftsOf(run, parts, lag) {
  const { rpm, pedal, load } = run.obd;
  const spacing = median(rpm.slice(1).map(([t], i) => t - rpm[i][0]));
  const list = [];
  for (let i = 1; i < parts.length; i++) {
    const [a, b] = [parts[i - 1], parts[i]];
    if (b.ratio > a.ratio) continue;
    list.push({
      from: a.gear, to: b.gear, ratios: [a.ratio, b.ratio], t: a.to - lag, kmh: speedAt(run.curve, a.to - lag), rpm: a.last, after: b.first,
      load: load ? lastBefore(load, a.to) : pedal ? valueAt(pedal, a.to) : null, seconds: Math.max(0, b.from - a.to - spacing), spacing,
    });
  }
  return list;
}

/** Wie schnell der Ladedruck nach dem Gasgeben da ist: bis 90 % des höchsten Werts. */
function boostOf({ obd }) {
  const { boost, pedal, rpm } = obd;
  if (!boost) return null;
  const top = boost.reduce((a, b) => (b[1] > a[1] ? b : a));
  const result = { max: top[1], rpm: valueAt(rpm, top[0]), build: null };
  if (top[1] < 0.2) return null;
  const go = pedal?.find(([, v]) => v >= FULL)?.[0];
  if (go === undefined) return result;
  const before = valueAt(boost, go) ?? boost[0][1];
  const there = boost.find(([t, v]) => t >= go && v >= 0.9 * top[1]);
  if (before < 0.5 * top[1] && there) Object.assign(result, { build: there[0] - go, buildRpm: valueAt(rpm, there[0]) });
  return result;
}

/** Stelle bei Vollgas, an der der Zündwinkel kurz einbricht. Beim Schalten ist das normal, sonst nimmt der Motor Zündung zurück. */
function retardOf({ obd }, parts) {
  if (!obd.timing) return null;
  const all = dense(obd.timing, obd);
  let worst = { drop: 0, rpm: null };
  let count = 0;
  let last = -9;
  let seen = 0;
  for (const part of parts) {
    const rows = all.filter(([t]) => t > part.from + 0.4 && t < part.to - 0.15 && (!obd.pedal || (valueAt(obd.pedal, t) ?? 0) >= FULL));
    seen += rows.length;
    for (const [t, v] of rows) {
      const high = (from, to) => Math.max(-99, ...rows.filter(([x]) => x >= from && x <= to).map((r) => r[1]));
      const drop = Math.min(high(t - 1, t), high(t, t + 1)) - v;
      if (drop > worst.drop) worst = { drop, rpm: valueAt(obd.rpm, t) };
      // Einbrüche kurz hintereinander zählen als einer
      if (drop >= RETARD) {
        if (t - last > 0.5) count++;
        last = t;
      }
    }
  }
  return seen < ENOUGH ? null : { ...worst, count };
}

const range = (rows) => rows && { first: rows[0][1], last: rows[rows.length - 1][1], min: Math.min(...rows.map((r) => r[1])), max: Math.max(...rows.map((r) => r[1])), mean: mean(rows.map((r) => r[1])) };

const ENOUGH = 3; // so viele Werte braucht ein Mittel oder ein kleinster Wert

/** Werte bei Vollgas und nicht beim Schalten. */
const fullRows = (rows, { obd }, parts) => (rows ? dense(rows, obd) : []).filter(([t]) => (obd.pedal ? (valueAt(obd.pedal, t) ?? 0) >= FULL : true) && parts.some((p) => t > p.from + 0.5 && t < p.to));
function fullRange(rows, run, parts) {
  const inside = fullRows(rows, run, parts);
  return inside.length >= ENOUGH ? range(inside) : null;
}
/** Dasselbe ohne Vollgas, für Fahrten bei Teillast. */
function partRange(rows, run, parts) {
  const inside = (rows ? dense(rows, run.obd) : []).filter(([t]) => parts.some((p) => t > p.from + 0.3 && t < p.to));
  return inside.length >= ENOUGH ? range(inside) : null;
}

/** Wie weit der Istwert bei Vollgas im Mittel unter der Vorgabe bleibt: { gap, goal }. Der Aufbau am Anfang zählt nicht. */
function shortfall(goal, real, run, parts) {
  if (!goal || !real) return null;
  const go = run.obd.pedal?.find(([, v]) => v >= FULL)?.[0] ?? 0;
  const pairs = fullRows(goal, run, parts).filter(([t]) => t > go + 1.5).map(([t, g]) => [g, valueAt(real, t)]).filter(([, v]) => v !== null);
  return pairs.length < 3 ? null : { gap: mean(pairs.map(([g, v]) => g - v)), goal: mean(pairs.map(([g]) => g)) };
}

const grade = (v, watch, bad) => (v >= bad ? 'bad' : v >= watch ? 'watch' : 'good');

const voltCheck = ({ min, max }) => ({ key: 'volt', state: min < 11.5 || max > 15.5 ? 'bad' : min < 12.2 || max > 15.1 ? 'watch' : 'good', value: min, extra: max });

/**
 * Einzelheiten neben Leistung und Ladedruck: [[Name, [[Name, Wert, Einheit, Nachkommastellen], …]], …]. Nur was das Auto gemeldet hat.
 * Einen Klopfsensor gibt keine OBD-Norm aus. Kurze Einbrüche im Zündwinkel bei Vollgas sind das, was davon zu sehen ist.
 */
function detailsOf(run, parts, fuel, { size, air: outer, nm }) {
  const { obd } = run;
  // Kam die Fahrt nicht auf Volllast, zählt die ganze Beschleunigung. Die Seite nennt das dann.
  const some = new Set();
  const full = (key) => {
    const found = fullRange(obd[key], run, parts);
    if (found || !obd[key]) return found;
    some.add(key);
    return partRange(obd[key], run, parts);
  };
  const turn = (rpm) => Math.round(rpm / 50) * 50;
  const boost = boostOf(run);
  const push = shortfall(obd.boostGoal, obd.boost, run, parts);
  const [timing, retard] = [full('timing'), fuel !== 'D' ? retardOf(run, parts) : null];
  const [mix, goal, rail, burn, short, long, inject] = [full('mix'), full('lambda'), full('rail'), full('fuel'), full('trimShort'), range(obd.trimLong), full('inject')];
  const [air, fill, load, plate, gate] = [full('maf'), full('fill'), full('load'), fullRange(obd.throttle, run, parts), full('wastegate')];
  const [intake, coolant, oil, exhaust, front, rear, turbo, turbine, cooler, outside] = ['intake', 'coolant', 'oil', 'exhaust', 'catFront', 'catRear', 'turbo', 'turbine', 'cooler', 'outside'].map((key) => range(obd[key]));
  const row = (on, item) => (on ? [item()] : []);
  const wish = shortfall(obd.torqueGoal, obd.torque, run, parts);
  const aim = shortfall(obd.railGoal, obd.rail, run, parts);
  const volt = range(obd.volt);
  // Kennwerte wie auf dem Prüfstand. Rechnen mit den Rohwerten zur selben Zeit, bei Volllast oder sonst in der ganzen Beschleunigung.
  const during = (key) => {
    const rows = fullRows(obd[key], run, parts);
    if (rows.length >= ENOUGH || !obd[key]) return rows;
    some.add(key);
    return dense(obd[key], obd).filter(([t]) => parts.some((p) => t > p.from + 0.3 && t < p.to));
  };
  const ratioOf = (rows, by) => {
    const list = rows.map(([t, v]) => by(t, v)).filter((v) => Number.isFinite(v) && v > 0);
    return list.length >= ENOUGH ? mean(list) : null;
  };
  const litres = size / 1000;
  const kwAt = (t) => ((valueAt(obd.torque, t) ?? NaN) * valueAt(obd.rpm, t)) / 9549;
  // g/kWh aus l/h und kW, Dichte von Benzin oder Diesel
  const thirst = ratioOf(during('fuel'), (t, v) => (v * (fuel === 'D' ? 835 : 745)) / kwAt(t));
  // Angesaugte Luft gegenüber der, die bei Ladedruck und Ladelufttemperatur in den Hubraum passt
  const breath = size && obd.boost && obd.intake ? ratioOf(during('maf'), (t, v) => {
    const kelvin = 273 + lastBefore(obd.intake, t);
    const density = (((outer ?? 1000) / 1000 + (valueAt(obd.boost, t) ?? NaN)) * 1e5) / (287 * kelvin); // kg/m³
    return (100 * v) / ((density * litres * valueAt(obd.rpm, t)) / 120);
  }) : null;
  const mixture = [
    ...row(mix, () => ['Lambda, Mittel', mix.mean, '', 2]), ...row(mix, () => ['Lambda, max.', mix.max, '', 2]), ...row(goal, () => ['Lambda (Soll)', goal.mean, '', 2]),
    ...row(short || long, () => ['Korrektur gesamt', (short?.mean ?? 0) + (long?.mean ?? 0), '%', 1]),
  ];
  const supply = [
    ...row(rail, () => ['Kraftstoffdruck, min.', rail.min, 'bar', 0]), ...row(rail, () => ['Kraftstoffdruck, max.', rail.max, 'bar', 0]),
    ...row(aim, () => ['Vorgabe', aim.goal, 'bar', 0]), ...row(aim, () => ['Abweichung', -aim.gap, 'bar', 0]), ...row(burn, () => ['Verbrauch, max.', burn.max, 'l/h', 0]),
    ...row(obd.fuel?.length > 1, () => ['Verbrauch der Fahrt', amountOf(obd.fuel), 'ml', 0]), ...row(inject, () => ['Einspritzbeginn', inject.mean, '°', 0]),
  ];
  const fumes = [
    ...row(turbine, () => ['Abgas vor Turbo, max.', turbine.max, '°C', 0]), ...row(exhaust, () => ['Abgas, max.', exhaust.max, '°C', 0]), ...row(front, () => ['Kat vorn, max.', front.max, '°C', 0]), ...row(rear, () => ['Kat hinten, max.', rear.max, '°C', 0]),
  ];
  // Fällt der Druck bei hoher Drehzahl deutlich ab, ist der Lader an seiner Grenze
  const end = boost ? valueAt(obd.boost, obd.rpm.reduce((a, b) => (b[1] > a[1] ? b : a))[0] - 0.2) : null;
  const partly = (...keys) => keys.some((key) => some.has(key));
  return [
    ['Ladedruck', [
      ...row(boost, () => ['Höchster Druck', boost.max, 'bar', 2]), ...row(boost, () => ['bei Drehzahl', turn(boost.rpm), 'U/min', 0]),
      ...row(boost?.build != null, () => ['Aufbau bis 90 %', boost.build, 's', 1]), ...row(boost?.build != null, () => ['Volles Drehmoment ab', turn(boost.buildRpm), 'U/min', 0]),
      ...row(boost && push?.goal > 0.2, () => ['Vorgabe', push.goal, 'bar', 2]), ...row(boost && push?.goal > 0.2, () => ['Abweichung', -push.gap, 'bar', 2]),
      ...row(end > 0.2, () => ['Druck bei max. U/min', end, 'bar', 2]), ...row(turbo, () => ['Turbodrehzahl, max.', turbo.max, 'U/min', 0]), ...row(gate, () => ['Wastegate, Mittel', gate.mean, '%', 0]),
    ], partly('wastegate')],
    ['Drehmoment gegen Vorgabe', wish?.goal > 0 ? [['Ist, Mittel', wish.goal - wish.gap, 'Nm', 0], ['Vorgabe', wish.goal, 'Nm', 0], ['Abweichung', -wish.gap, 'Nm', 0], ['Abweichung', (-100 * wish.gap) / wish.goal, '%', 1]] : []],
    ['Zündung und Klopfen', [
      ...row(retard, () => ['Stärkste Rücknahme', retard.drop, '°', 1]), ...row(retard?.drop >= RETARD && retard.rpm, () => ['bei Drehzahl', turn(retard.rpm), 'U/min', 0]),
      ...row(retard, () => ['Rücknahmen ab 4°', retard.count, '', 0]), ...row(timing, () => ['Zündwinkel, Mittel', timing.mean, '°', 1]), ...row(timing, () => ['Zündwinkel, min.', timing.min, '°', 1]),
    ], partly('timing')],
    // Allein lohnt ein einzelner Wert keine Seite
    ...(mixture.length > 1 && supply.length > 1 ? [['Gemisch', mixture, partly('mix', 'lambda', 'trimShort')], ['Kraftstoff', supply, partly('rail', 'fuel', 'inject')]] : [['Gemisch und Kraftstoff', [...mixture, ...supply], partly('mix', 'lambda', 'trimShort', 'rail', 'fuel', 'inject')]]),
    ['Luft und Last', [
      ...row(air, () => ['Luftmasse, max.', air.max, 'g/s', 0]), ...row(fill, () => ['Füllung, max.', fill.max, '%', 0]), ...row(load, () => ['Motorlast, max.', load.max, '%', 0]),
      ...row(plate, () => ['Drosselklappe, min.', plate.min, '%', 0]),
    ], partly('maf', 'fill', 'load')],
    ['Temperaturen', [
      ...row(intake, () => ['Ansaugluft am Start', intake.first, '°C', 0]), ...row(intake, () => ['Ansaugluft, Anstieg', intake.max - intake.first, '°C', 0]),
      ...row(intake && outside, () => ['Über Außenluft', intake.max - outside.mean, '°C', 0]), ...row(cooler, () => ['Ladeluftkühler, max.', cooler.max, '°C', 0]),
      ...row(coolant, () => ['Kühlwasser, max.', coolant.max, '°C', 0]), ...row(oil, () => ['Öl, max.', oil.max, '°C', 0]), ...(fumes.length > 1 ? [] : fumes),
    ]],
    ['Abgas', fumes],
    ['Kennwerte', [
      ...row(size && nm, () => ['Mitteldruck', (0.12566 * nm) / litres, 'bar', 1]), ...row(breath, () => ['Liefergrad', breath, '%', 0]), ...row(thirst, () => ['Spez. Verbrauch', thirst, 'g/kWh', 0]),
    ], partly('maf', 'fuel')],
    ['Bordspannung', volt ? [['Spannung, min.', volt.min, 'V', 1], ['Spannung, max.', volt.max, 'V', 1]] : []],
  ].filter(([, items]) => items.length > 1);
}

/** Verbrauchte Menge in ml aus dem Verbrauch in l/h */
const amountOf = (rows) => rows.slice(1).reduce((all, [t, v], i) => all + (((v + rows[i][1]) / 2) * (t - rows[i][0])) / 3.6, 0);

/** Hinweise zum Zustand: [{ key, state: 'good' | 'watch' | 'bad', value, extra }]. Nur was sich messen ließ. */
function checksOf(run, parts, fuel, codes) {
  const { obd } = run;
  const list = [];
  const add = (key, state, value, extra) => list.push({ key, state, value, extra });
  if (codes) add('codes', codes.length ? 'bad' : 'good', codes.length, codes);
  const petrol = fuel !== 'D';
  const mix = fullRange(obd.mix, run, parts);
  if (mix && petrol) add('mix', grade(mix.max, 1.03, 1.1), mix.max);
  const goal = fullRange(obd.lambda, run, parts);
  if (mix && goal) add('mixGoal', grade(Math.abs(mix.mean - goal.mean), 0.05, 0.1), mix.mean, goal.mean);
  const trim = range(obd.trimLong);
  if (trim) add('trim', grade(Math.abs(trim.mean), 10, 18), trim.mean);
  const quick = fullRange(obd.trimShort, run, parts);
  if (quick && petrol) add('trimFull', grade(Math.abs(quick.mean + (trim?.mean ?? 0)), 10, 18), quick.mean + (trim?.mean ?? 0));
  const retard = petrol ? retardOf(run, parts) : null;
  if (retard) add('retard', grade(retard.drop, RETARD, 9), retard.drop, [retard.rpm, retard.count]);
  const push = shortfall(obd.boostGoal, obd.boost, run, parts);
  if (push && push.goal > 0.2) add('boostGoal', grade(push.gap, 0.12, 0.3), push.goal - push.gap, push.goal);
  const plate = petrol ? fullRange(obd.throttle, run, parts) : null;
  if (plate) add('throttle', grade(plate.max - plate.min, 20, 45), plate.min, plate.max);
  const wish = shortfall(obd.torqueGoal, obd.torque, run, parts);
  if (wish && wish.goal > 0) add('torqueGoal', grade(wish.gap / wish.goal, 0.12, 9), wish.goal - wish.gap, wish.goal);
  const rail = fullRange(obd.rail, run, parts);
  if (rail) add('rail', grade(1 - rail.min / Math.max(1, rail.max), 0.35, 0.6), rail.min, rail.max);
  const coolant = range(obd.coolant);
  if (coolant) add('coolant', coolant.max >= 118 ? 'bad' : coolant.max >= 108 || coolant.min < 70 ? 'watch' : 'good', coolant.max, coolant.min);
  const oil = range(obd.oil);
  if (oil) add('oil', oil.max >= 145 ? 'bad' : oil.max >= 130 || oil.min < 70 ? 'watch' : 'good', oil.max, oil.min);
  const intake = range(obd.intake);
  if (intake) add('intake', grade(intake.max, 55, 75), intake.max, intake.first);
  const cat = Math.max(range(obd.catFront)?.max ?? 0, range(obd.catRear)?.max ?? 0);
  if (cat) add('cat', grade(cat, 930, 1000), cat);
  const exhaust = range(obd.exhaust);
  if (exhaust) add('exhaust', grade(exhaust.max, 950, 1050), exhaust.max);
  const volt = range(obd.volt);
  if (volt) list.push(voltCheck(volt));
  return list;
}

/** Elektroauto, das keine Drehzahl meldet. Dort zeigt die Analyse Leistung und Drehmoment über dem Tempo. */
export const isElectric = (run, car) => car?.fuel === 'E' && !!current(car).kg && !((run.obd?.rpm?.length ?? 0) > 5) && Math.max(...run.curve) > 40;

/** Ob sich der Lauf auswerten lässt. car = Auto des Laufs. */
export const hasEngine = (run, car) => ((run.obd?.rpm?.length ?? 0) > 5 || isElectric(run, car)) && !Object.keys(run.timings).some((key) => key.split('-').map(Number).reduce((a, b) => b < a));

/** kg = Gewicht mit Fahrer, fuel = Kraftstoff des Autos, codes = gespeicherte Fehler oder undefined, gears = gelernte Verhältnisse des Autos (gaenge.js). ccm = Hubraum, dann zieht die App die eigene Reibung des Motors vom gemeldeten Drehmoment ab. Negativ rechnet sie sie dazu. goalCcm = dasselbe für das vorgegebene Drehmoment, null = nicht vergleichbar. */
export function analyse(raw, { kg = null, fuel = null, codes, gears = [], pedal = [], taught = null, size = 0, air, ccm = null, goalCcm = 0 } = {}) {
  const run = { ...raw, obd: { ...raw.obd } };
  // Die Vorgabe meldet das Auto immer mit der Reibung. Zum Vergleich braucht sie dieselbe Grundlage wie der Istwert, sonst fehlt sie.
  if (goalCcm === null) delete run.obd.torqueGoal;
  else if (goalCcm && raw.obd.torqueGoal) run.obd.torqueGoal = raw.obd.torqueGoal.map(([t, nm]) => [t, withoutFriction({ torque: nm }, goalCcm, valueAt(raw.obd.rpm, t)).torque]);
  if (ccm && raw.obd.torque) run.obd.torque = raw.obd.torque.map(([t, nm]) => [t, withoutFriction({ torque: nm }, ccm, valueAt(raw.obd.rpm, t)).torque]);
  if (raw.obd.pedal) run.obd.pedal = pedalOf(raw.obd.pedal, pedal, taught);
  const lag = lagOf(run);
  const parts = gearParts(run, lag, gears);
  const { rows: torque, full } = torqueCurve(run, lag, kg);
  const pulls = parts.length ? parts : risesOf(run.obd.rpm); // ohne brauchbares Tempo zählen die Anstiege der Drehzahl
  const power = torque.map(([rpm, nm]) => [rpm, (nm * rpm) / PS]);
  const top = (rows) => (rows.length ? rows.reduce((a, b) => (b[1] > a[1] ? b : a)) : null);
  // Drehzahlbereich mit fast vollem Drehmoment
  const most = top(torque)?.[1];
  const wide = torque.filter(([, nm]) => nm >= 0.97 * most).map(([rpm]) => rpm);
  const shifts = shiftsOf(run, parts, lag).map((shift) => ({ ...shift, best: torque.length ? bestShift(torque, ...shift.ratios) : null }));
  return {
    lag, parts, torque, power, peakTorque: top(torque), plateau: wide.length ? [Math.min(...wide), Math.max(...wide)] : null, peakPower: top(power), measured: !!run.obd.torque, full, weightless: !run.obd.torque && !kg, pedal: raw.obd.pedal ? Math.max(...(taught ? run : raw).obd.pedal.map((p) => p[1])) : null, shifts, shiftTime: shifts.length ? mean(shifts.map((s) => s.seconds)) : null, boost: boostOf(run),
    details: detailsOf(run, pulls, fuel, { size, air, nm: run.obd.torque ? top(torque)?.[1] : null }), checks: checksOf(run, pulls, fuel, codes),
  };
}

/** Zeit und Tempo nach einer Strecke aus dem Stand, null, wenn der Lauf kürzer ist oder rollend begann. */
export function distanceTime({ curve }, meters = QUARTER_MILE) {
  if (curve[0] >= 3) return null;
  let way = 0;
  for (let i = 1; i < curve.length; i++) {
    const step = ((curve[i] + curve[i - 1]) / 7.2) * CURVE_STEP;
    if (way + step >= meters) {
      const share = (meters - way) / step;
      return { seconds: (i - 1 + share) * CURVE_STEP, kmh: curve[i - 1] + (curve[i] - curve[i - 1]) * share };
    }
    way += step;
  }
  return null;
}

/** Wie die Leistung mit wärmerer Ansaugluft nachlässt. entries = [{ intake, ps }]. Liefert PS je 10 °C oder null bei zu wenig Auswahl. */
export function heatEffect(entries) {
  if (entries.length < 3) return null;
  const mx = mean(entries.map((e) => e.intake));
  const my = mean(entries.map((e) => e.ps));
  const spread = Math.max(...entries.map((e) => e.intake)) - Math.min(...entries.map((e) => e.intake));
  if (spread < 6) return null;
  const slope = sum(entries.map((e) => (e.intake - mx) * (e.ps - my))) / sum(entries.map((e) => (e.intake - mx) ** 2));
  return { per10: slope * 10, spread, count: entries.length };
}

/** Leistung gegenüber den Fahrten davor mit demselben Umbau, als Hinweis zum Zustand. earlier = ihre PS. null bei weniger als drei. */
export function trendCheck(ps, earlier) {
  if (!ps || earlier.length < 3) return null;
  const change = ps / median(earlier) - 1;
  return { key: 'trend', state: grade(-change, 0.06, 0.12), value: change * 100, extra: earlier.length };
}

/**
 * Schaltpunkte für die Empfehlung während der Fahrt: [{ gear, rpm, kmh }], kmh ist das Tempo, ab dem der nächste Gang mehr Zug bringt.
 * Aus den gelernten Gängen, ergänzt um die Schaltvorgänge der Fahrt.
 */
export function shiftTable(info, gears = []) {
  if (!info.torque.length || info.full === false) return [];
  const sure = sureOf(gears);
  const names = numbers(sure);
  const found = new Map();
  for (const { from, to, ratios } of info.shifts) if (from !== null && to === from + 1) found.set(from, ratios);
  for (let i = 1; i < sure.length; i++) if (names[i - 1] !== null && names[i] !== null) found.set(names[i - 1], [sure[i - 1], sure[i]]);
  return [...found].sort((a, b) => a[0] - b[0]).map(([gear, ratios]) => {
    const { rpm, kmh } = bestShift(info.torque, ...ratios);
    return { gear, rpm, kmh: Math.round(kmh * 10) / 10 };
  });
}

/** Wie analyse, für Elektroautos ohne Drehzahl. Die Kurven stehen über dem Tempo in km/h, das Drehmoment ist das am Rad. */
export function analyseElectric(run, car, codes) {
  const { torque, power } = overSpeed(run, car);
  const top = (rows) => (rows.length ? rows.reduce((a, b) => (b[1] > a[1] ? b : a)) : null);
  const most = top(torque)?.[1];
  const wide = torque.filter(([, nm]) => nm >= 0.95 * most).map(([kmh]) => kmh);
  const volt = range(run.obd?.volt);
  const checks = codes ? [{ key: 'codes', state: codes.length ? 'bad' : 'good', value: codes.length, extra: codes }] : [];
  if (volt) checks.push(voltCheck(volt));
  return {
    electric: true, lag: 0, parts: [], torque, power, peakTorque: top(torque), plateau: wide.length ? [Math.min(...wide), Math.max(...wide)] : null, peakPower: top(power),
    measured: false, shifts: [], shiftTime: null, boost: null, details: [], checks,
  };
}

/** Höchste Werte eines Laufs für Vergleiche: Leistung, Drehmoment, Ladedruck, Ansaugluft am Anfang. */
export const headFigures = (run, info) => ({
  ps: info.peakPower?.[1] ?? null, nm: info.peakTorque?.[1] ?? null, boost: info.boost?.max ?? null, build: info.boost?.build ?? null,
  intake: run.obd?.intake ? run.obd.intake[0][1] : null,
});

/** Vorschlag für den Vergleich: der beste Lauf mit anderem Umbau, sonst der beste andere. runs sind auswertbare Läufe, value(run) ist kleiner bei besseren. */
export function partnerFor(run, runs, value) {
  const others = runs.filter((r) => r.time !== run.time && !r.demo === !run.demo && value(r) !== null);
  if (!others.length) return null;
  const state = (r) => JSON.stringify(r.car?.mod ?? null);
  const changed = others.filter((r) => state(r) !== state(run));
  return least(changed.length ? changed : others, value);
}
