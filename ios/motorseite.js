// Seite „Analyse“: wertet nach einem Lauf aus, was der OBD-Adapter mitgeschrieben hat.
import { useMemo, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import Svg, { Circle, Line, Polyline, Text as SvgText } from 'react-native-svg';
import { Rule, Chips, Icon, LinkRow, SwipeCard, SwitchRow, Tiles, tabular, useTheme } from './anzeige';
import { EngineCharts, RunChips, Slider, scaleOf, sign } from './diagramm';
import { powerName, shown, toPower, toUnit, turnPower, unitName } from './einheit';
import { carOf, current, ownerOf, pedalRange } from './garage';
import { date, headline, headlineUnit, headlineValue, nameOf } from './laeufe';
import { analyse, analyseElectric, hasEngine, heatEffect, isElectric, pedalOf, trendCheck, valueAt, withGears } from './motor';
import { checkText, checkTitle, shiftName } from './motortext';
import { taughtOf } from './pedal';
import { freeKinds, shiftKind } from './schalten';
import { decimal, t, unitText } from './sprache';

const number = (v, digits = 0) => decimal(v, digits).replace('-', '−');
const rpmUnit = () => unitText('U/min');

/** Wertet einen Lauf aus. cfg.learned = gelernte Verhältnisse je Profil. */
export function engineOf(run, cfg, codes) {
  const car = carOf(run, cfg);
  if (isElectric(run, car)) return analyseElectric(run, car, codes);
  const kg = car && current(car).kg ? current(car).kg + 75 * ((run.load?.people ?? 1) - 1) + (run.load?.extra ?? 0) : null;
  // Gemeldet ist das Drehmoment je nach Auto und Alter der Fahrt mit oder ohne die Reibung im Motor
  const ccm = car?.ccm ?? 0;
  const learned = cfg.learned[run.demo ? 'demo' : ownerOf(run)];
  const info = analyse(run, { kg, fuel: car?.fuel ?? null, codes, ccm: cfg.grossCurve ? (run.net ? -ccm : 0) : run.net ? 0 : ccm, size: ccm, air: run.road?.pressure, goalCcm: ccm ? (cfg.grossCurve ? 0 : ccm) : run.net ? null : 0, gears: learned?.gears, pedal: pedalRange(cfg, run), taught: taughtOf(cfg, run) });
  if (!info.measured || !info.torque.length) return info;
  if (!ccm) return { ...info, friction: run.net ? 'without' : 'unknown' };
  return { ...info, friction: cfg.grossCurve ? 'with' : 'without', choice: true };
}

/** Der Lauf mit nachgerechnetem Gang und angelerntem Pedalweg, für die Diagramme */
export const gearedRun = (run, cfg) => {
  const taught = taughtOf(cfg, run);
  const geared = withGears(run, cfg.learned[run?.demo ? 'demo' : run && ownerOf(run)]?.gears);
  return taught && geared?.obd?.pedal ? { ...geared, obd: { ...geared.obd, pedal: pedalOf(geared.obd.pedal, [], taught) } } : geared;
};

export const COLORS = { torque: ['#B35A00', '#FF9F0A'], power: ['#0060DF', '#4C9BFF'] };
const HEIGHT = 230;
const SIDE = 40;

// Untere Achse: Drehzahl, bei Elektroautos ohne Drehzahl das Tempo in der gewählten Einheit
const AXES = {
  rpm: { round: 1000, step: 50, jump: 250, unit: rpmUnit, wide: 6000, ticks: [1000, 2000] },
  speed: { round: 20, step: 1, jump: 5, unit: unitName, wide: 150, ticks: [20, 50] },
};
export const axisOf = (info) => (info.electric ? AXES.speed : AXES.rpm);
/** Bringt die Kurven in die gewählten Einheiten. */
export function inUnit(raw) {
  if (!raw?.torque.length) return raw;
  const info = { ...raw, power: raw.power.map(([x, v]) => [x, toPower(v)]), peakPower: [raw.peakPower[0], toPower(raw.peakPower[1])] };
  if (!info.electric) return info;
  const turn = (rows) => rows.map(([kmh, v]) => [toUnit(kmh), v]);
  return { ...info, torque: turn(info.torque), power: turn(info.power), peakPower: [toUnit(info.peakPower[0]), info.peakPower[1]], plateau: info.plateau.map(toUnit) };
}

/** Bereich der unteren Achse */
export function spanOf(info, other) {
  const all = [...info.torque, ...(other?.torque ?? [])].map((p) => p[0]);
  const { round } = axisOf(info);
  return [info.electric ? 0 : Math.floor(Math.min(...all) / round) * round, Math.ceil(Math.max(...all) / round) * round];
}

/** Leistung und Drehmoment über der Drehzahl. other = die nicht hervorgehobene Fahrt im Vergleich, dashed: Hervorgehoben ist die zweite, sie ist immer gestrichelt. at = Drehzahl, an der der Griff steht. */
function PowerPlot({ info, other, dashed, width, at }) {
  const { C, dark } = useTheme();
  const color = (key) => COLORS[key][dark ? 1 : 0];
  const all = (key) => [...info[key], ...(other?.[key] ?? [])];
  const [from, to] = spanOf(info, other);
  const left = scaleOf(all('torque').map((p) => p[1]), [0, 100]);
  const right = scaleOf(all('power').map((p) => p[1]), [0, 100]);
  const x = (rpm) => SIDE + ((width - 2 * SIDE) * (rpm - from)) / (to - from);
  const y = (v, scale) => HEIGHT - 26 - ((HEIGHT - 40) * (v - scale.min)) / (scale.max - scale.min);
  const line = (rows, scale, key, back) => (
    <Polyline
      key={`${key}${back}`} points={rows.map(([rpm, v]) => `${x(rpm)},${y(v, scale)}`).join(' ')} fill="none" stroke={color(key)} strokeWidth={back ? 2 : 3}
      strokeOpacity={back ? 0.4 : 1} strokeDasharray={!!dashed !== back ? '5 6' : undefined} strokeLinejoin="round" strokeLinecap="round" />
  );
  const { wide, ticks: apart } = axisOf(info);
  const step = apart[to - from > wide ? 1 : 0];
  const ticks = Array.from({ length: Math.floor((to - from) / step) + 1 }, (_, i) => from + i * step);
  return (
    <View style={{ height: HEIGHT }} accessible accessibilityLabel={t(info.electric ? 'Leistung und Drehmoment über der Geschwindigkeit' : 'Leistung und Drehmoment über der Drehzahl')}>
      {width > 0 && (
        <Svg width={width} height={HEIGHT}>
          {ticks.map((r) => <Line key={r} x1={x(r)} x2={x(r)} y1={14} y2={HEIGHT - 26} stroke={C.line} strokeWidth={1} />)}
          {left.marks.map((m) => <Line key={m} x1={SIDE} x2={width - SIDE} y1={y(m, left)} y2={y(m, left)} stroke={C.line} strokeWidth={1} />)}
          {left.marks.map((m) => <SvgText key={m} x={SIDE - 6} y={y(m, left) + 4} fill={color('torque')} fontSize={12} textAnchor="end">{sign(m, 0)}</SvgText>)}
          {right.marks.map((m) => <SvgText key={m} x={width - SIDE + 6} y={y(m, right) + 4} fill={color('power')} fontSize={12}>{sign(m, 0)}</SvgText>)}
          {ticks.map((r) => <SvgText key={r} x={x(r)} y={HEIGHT - 6} fill={C.soft} fontSize={12} textAnchor="middle">{r}</SvgText>)}
          {other && [line(other.torque, left, 'torque', true), line(other.power, right, 'power', true)]}
          {line(info.torque, left, 'torque', false)}
          {line(info.power, right, 'power', false)}
          <Line x1={x(at)} x2={x(at)} y1={14} y2={HEIGHT - 26} stroke={C.ink} strokeWidth={1.5} />
          {[['torque', left], ['power', right]].map(([key, scale]) => {
            const v = valueAt(info[key], at);
            return v !== null && <Circle key={key} cx={x(at)} cy={y(v, scale)} r={5.5} fill={C.card} stroke={color(key)} strokeWidth={3} />;
          })}
        </Svg>
      )}
    </View>
  );
}

/** value = [Wert, Drehzahl, Zusatz] */
function Legend({ name, value, color, right, onPress }) {
  const { C, s } = useTheme();
  return (
    <Pressable disabled={!onPress} onPress={onPress} style={{ flex: 1, gap: 1, alignItems: right ? 'flex-end' : 'flex-start' }}>
      <Text style={{ color, fontSize: 15, fontWeight: '600' }}>{name}</Text>
      <Text numberOfLines={1} adjustsFontSizeToFit style={[tabular, { color: C.ink, fontSize: 20, fontWeight: '600' }]}>{value[0]}</Text>
      <Text style={[s.soft, { fontSize: 15 }]}>{value[1]}</Text>
    </Pressable>
  );
}

/** Diagramm mit Griff: Darüber stehen die Werte an seiner Drehzahl, mit Vergleichsfahrt auch deren Unterschied. */
function PowerChart({ info, other, dashed }) {
  const { C, s, dark } = useTheme();
  const [width, setWidth] = useState(0);
  const [picked, setPicked] = useState(info.peakPower[0]);
  const [from, to] = spanOf(info, other);
  // Nur dort, wo es Werte gibt
  const { step, jump, unit: axisUnit } = axisOf(info);
  const inside = (x) => Math.max(Math.ceil(info.torque[0][0] - 1e-9), Math.min(Math.floor(info.torque[info.torque.length - 1][0] + 1e-9), Math.round(x / step) * step));
  const at = inside(picked);
  const value = (key, unit) => {
    const mine = valueAt(info[key], at);
    const theirs = other ? valueAt(other[key], at) : null;
    const gap = theirs === null ? null : Math.round(mine) - Math.round(theirs);
    return (
      <Text key={key} onPress={key === 'power' ? turnPower : undefined} numberOfLines={1} adjustsFontSizeToFit style={[tabular, { flex: 1, color: COLORS[key][dark ? 1 : 0], fontSize: 17, fontWeight: '600', textAlign: key === 'power' ? 'right' : 'left' }]}>
        {number(mine)} {unit}{gap !== null && <Text style={{ color: C.soft, fontSize: 13, fontWeight: '400' }}> {gap > 0 ? '+' : gap ? '' : '±'}{number(gap)}</Text>}
      </Text>
    );
  };
  return (
    <View onLayout={(e) => setWidth(e.nativeEvent.layout.width)}>
      <View style={[styles.line, styles.point, { backgroundColor: C.inner }]}>
        <Text style={[s.soft, tabular, { flex: 1.1, fontSize: 15 }]}>{at} {axisUnit()}</Text>
        {value('torque', 'Nm')}
        {value('power', powerName())}
      </View>
      <View style={{ height: 14 }} />
      <PowerPlot info={info} other={other} dashed={dashed} width={width} at={at} />
      {width > 0 && (
        <Slider
          width={width} left={SIDE} right={SIDE} share={(at - from) / (to - from)} onShare={(share) => setPicked(inside(from + share * (to - from)))}
          onStep={(by) => setPicked(inside(at + by * jump))} text={`${at} ${axisUnit()}`} />
      )}
    </View>
  );
}

/** Höchste Leistung, nur wenn sie bei Vollgas gemessen ist. Sonst taugt sie nicht für den Vergleich mit anderen Fahrten. */
const fullPower = (info) => (info.full === false ? undefined : info.peakPower?.[1]);

/** Wo ein Höchstwert liegt, etwa „bei 2250–5600 U/min“ */
export const placeText = (info, a, b) => (info.electric ? `${t('bei')} ${[...new Set([Math.round(a), Math.round(b)])].join('–')} ${unitName()}` : t(a === b ? 'bei {x} U/min' : 'bei {x}–{y} U/min', { x: a, y: b }));
/** Woher die Werte der Leistungskurve stammen */
export const originText = (info) => t(info.measured ? (info.friction === 'without' ? 'Angabe des Steuergeräts abzüglich der geschätzten Motorreibung.' : 'Angabe des Steuergeräts einschließlich Motorreibung, daher tendenziell zu hoch.') : info.electric ? 'Berechnet aus Beschleunigung und Gewicht, aufgetragen über der Geschwindigkeit. Bei fester Übersetzung entspricht der Verlauf des Raddrehmoments dem des Motordrehmoments.' : 'Geschätzt aus Beschleunigung und Gewicht.');

/** Mit other der Vergleich zweier Fahrten: front = 0 oder 1 hebt eine hervor, ihre Werte stehen da, onFront wählt sie. */
export function PowerCurve({ info: first, other: second, front = 0, onFront, heat, onNet }) {
  const { s, dark } = useTheme();
  const info = inUnit(front ? second : first);
  const other = second && inUnit(front ? first : second);
  if (!info.torque.length) {
    return <View style={s.card}><Text style={s.strong}>{t('Leistungskurve')}</Text><Text style={s.soft}>{t(info.electric ? 'Geschwindigkeit und Dauer der Fahrt sind dafür zu gering.' : info.weightless ? 'Das Fahrzeug überträgt kein Drehmoment. Mit hinterlegtem Gewicht (Garage) wird es geschätzt.' : 'Zu wenige Fahrzeugdaten für die Auswertung.')}</Text></View>;
  }
  const { peakPower, peakTorque, plateau } = info;
  return (
    <View style={[s.card, { gap: 12 }]}>
      <Text accessibilityRole="header" style={s.strong}>{t('Leistungskurve')}</Text>
      {onFront ? <RunChips front={front} onFront={onFront} /> : <Rule />}
      <View style={{ flexDirection: 'row', gap: 12 }}>
        <Legend name={t(info.electric ? 'Drehmoment am Rad' : 'Drehmoment')} color={COLORS.torque[dark ? 1 : 0]} value={[`${number(peakTorque[1])} Nm`, placeText(info, ...plateau)]} />
        <Legend right onPress={turnPower} name={t(info.measured ? 'Leistung (OBD)' : 'Leistung (geschätzt)')} color={COLORS.power[dark ? 1 : 0]} value={[`${number(peakPower[1])} ${powerName()}`, placeText(info, peakPower[0], peakPower[0])]} />
      </View>
      <PowerChart info={info} other={other} dashed={front === 1} />
      {info.pedal != null && <Text style={[s.soft, { fontSize: 15 }]}>{t('Maximale Gaspedalstellung: {x} %.', { x: number(info.pedal) })}</Text>}
      {(info.full === false || (info.pedal != null && info.pedal < 92)) && <Text style={[s.soft, { fontSize: 15 }]}>{t(info.full === false ? 'Bei Volllast sind höhere Werte möglich.' : 'Dies wird als Volllast gewertet.')}</Text>}
      <Text style={[s.soft, { fontSize: 15 }]}>
        {[originText(info),
          heat && heat.per10 < -1 && t('Leistungsverlust je 10 °C höherer Ansauglufttemperatur: ca. {x} {u} (aus {y} Fahrten).', { x: number(toPower(-heat.per10)), u: powerName(), y: heat.count })].filter(Boolean).join(' ')}
      </Text>
      {info.friction === 'unknown' && <Text style={[s.soft, { fontSize: 15 }]}>{t('Mit hinterlegtem Hubraum (Garage) wird sie abgezogen.')}</Text>}
      {info.choice && onNet && <SwitchRow label={t('Reibung abziehen')} value={info.friction === 'without'} onChange={onNet} />}
    </View>
  );
}

const DOTS = { good: 'good', watch: 'within', bad: 'bad' };
const WORDS = { good: 'Unauffällig', watch: 'Beobachten', bad: 'Prüfen' };

/** Hinweise zum Zustand. Auffälliges steht oben, der Rest klappt auf. */
function Health({ checks }) {
  const { C, s } = useTheme();
  const [open, setOpen] = useState(false);
  const odd = checks.filter((c) => c.state !== 'good').sort((a, b) => (a.state === 'bad' ? 0 : 1) - (b.state === 'bad' ? 0 : 1));
  const fine = checks.filter((c) => c.state === 'good');
  const row = (check, first) => (
    <View key={check.key} accessible accessibilityLabel={`${checkTitle(check)}, ${t(WORDS[check.state])}, ${checkText(check)}`} style={[s.row, { minHeight: 56, alignItems: 'flex-start', paddingVertical: 10 }, !first && s.divider]}>
      <View style={[styles.dot, { backgroundColor: C[DOTS[check.state]] }]} />
      <View style={{ flex: 1 }}>
        <Text style={s.text}>{checkTitle(check)}</Text>
        <Text style={[s.soft, { fontSize: 15 }]}>{checkText(check)}</Text>
      </View>
      {check.state !== 'good' && <Text style={[s.soft, { fontSize: 15, fontWeight: '600' }]}>{t(WORDS[check.state])}</Text>}
    </View>
  );
  return (
    <View style={s.list}>
      <View style={[s.row, { minHeight: 56 }]}>
        <Text accessibilityRole="header" style={[s.strong, { flex: 1 }]}>{t('Zustand')}</Text>
        {!odd.length && fine.length > 0 && <Text style={{ color: C.good, fontSize: 15, fontWeight: '600' }}>{t('Unauffällig')}</Text>}
      </View>
      {!checks.length && <Text style={[s.soft, { paddingBottom: 16 }]}>{t('Zu wenige Fahrzeugdaten für diese Auswertung.')}</Text>}
      {odd.map((c) => row(c, false))}
      {open && fine.map((c) => row(c, false))}
      {fine.length > 0 && <LinkRow label={open ? t('Weniger anzeigen') : t(fine.length === 1 ? '1 Wert unauffällig' : '{x} Werte unauffällig', { x: fine.length })} onPress={() => setOpen(!open)} />}
    </View>
  );
}

function Shifts({ info }) {
  const { C, s, dark } = useTheme();
  const { shifts, shiftTime } = info;
  if (!shifts.length) return null;
  // Alle Balken haben dieselbe Skala, damit sie sich vergleichen lassen
  const all = shifts.flatMap((x) => [x.rpm, ...(x.best ? [x.best.rpm] : [])]);
  const [low, high] = [Math.min(...all) * 0.6, Math.max(...all) * 1.04];
  const place = (rpm) => (rpm - low) / (high - low);
  return (
    <View style={[s.card, { paddingVertical: 16 }]}>
      <View style={{ flexDirection: 'row', alignItems: 'baseline', gap: 8 }}>
        <Text accessibilityRole="header" style={[s.strong, { flex: 1 }]}>{t('Schaltpunkte')}</Text>
        {shiftTime !== null && <Text style={[s.soft, tabular]}>{shiftTime < 0.05 ? t('unter 0,1 s je Gang') : t('ca. {x} s je Gang', { x: number(shiftTime, 1) })}</Text>}
      </View>
      {shifts.map((x, i) => {
        const early = x.best && x.best.rpm - x.rpm > 250;
        const late = x.best && !x.best.late && x.rpm - x.best.rpm > 250;
        const color = !x.best ? C.blue : early || late ? COLORS.torque[dark ? 1 : 0] : C.good;
        return (
          <View key={x.t} accessible style={[{ paddingVertical: 15 }, i > 0 && s.divider]}>
            <View style={styles.line}>
              <Text style={[s.strong, tabular, { flex: 1 }]}>{shiftName(x)}</Text>
              <Text style={s.number}>{number(x.rpm)}<Text style={small(C)}> {rpmUnit()}</Text></Text>
            </View>
            <View style={[styles.gauge, { backgroundColor: C.inner }]}>
              <View style={{ width: `${place(x.rpm) * 100}%`, height: 8, borderRadius: 4, backgroundColor: color }} />
              {x.best && <View style={[styles.mark, { left: `${place(x.best.rpm) * 100}%`, backgroundColor: C.ink }]} />}
            </View>
            <View style={styles.line}>
              {x.best && <Text style={{ color, fontSize: 15, fontWeight: '600' }}>{t(early ? 'später schalten' : late ? 'früher schalten' : 'optimal')}</Text>}
              <Text style={[s.soft, tabular, { flex: 1, fontSize: 15, textAlign: 'right' }]}>{x.best ? t(x.best.late ? 'ab {x}' : 'ideal {x}', { x: number(x.best.rpm) }) : `${shown(x.kmh)} ${unitName()}`}</Text>
            </View>
          </View>
        );
      })}
      <Text style={[s.soft, { fontSize: 13 }]}>{t('Die Markierung zeigt die optimale Schaltdrehzahl. Darüber liefert der nächste Gang mehr Zugkraft.')}</Text>
    </View>
  );
}

/** Schalter für die Empfehlung beim Fahren, darunter ihre Anzeige und woher die Schaltpunkte stammen. shift = { on, tone, table, time, fresh, onOn, onTone, onTake, onKind } */
function ShiftCoach({ shift, cfg, info }) {
  const { s } = useTheme();
  if (!shift || info.electric) return null;
  if (!shift.table.length && !shift.on) {
    return (
      <Text style={[s.soft, styles.hint]}>
        {t(info.full === false && info.torque.length ? 'Die Schaltempfehlung setzt eine Fahrt unter Volllast voraus.' : info.torque.length ? 'Für die Schaltempfehlung sind noch nicht alle Übersetzungen bekannt. Sie werden während der Fahrt mit OBD-Adapter erfasst.' : 'Die Schaltempfehlung setzt eine Leistungskurve voraus. Erforderlich ist das Drehmoment des Fahrzeugs oder das in der Garage hinterlegte Gewicht.')}
      </Text>
    );
  }
  const kinds = freeKinds(cfg.signal);
  return (
    <>
      <View style={s.list}>
        <SwitchRow first label={t('Schaltempfehlung beim Fahren')} value={shift.on} onChange={shift.onOn} />
        {shift.on && <SwitchRow label={t('Akustisches Signal')} value={shift.tone} onChange={shift.onTone} />}
        {shift.on && shift.fresh && <LinkRow label={t('Schaltpunkte dieser Fahrt übernehmen')} onPress={shift.onTake} />}
      </View>
      {shift.on && kinds.length > 1 && <Chips value={shiftKind(cfg)} onChange={shift.onKind} choices={kinds.map(([key, name]) => [key, t(name)])} />}
      <Text style={[s.soft, styles.hint]}>
        {t(shift.on ? 'Blaue Anzeige auf „Messen“ und „Live“, sobald der nächste Gang mehr Zugkraft liefert. Voraussetzung: OBD-Adapter und erkannte Übersetzungen. Antippen zeigt eine Vorschau.' : 'Zeigt auf „Messen“ und „Live“ den optimalen Schaltzeitpunkt, berechnet aus dieser Fahrt.')}
      </Text>
    </>
  );
}

// Welche Hinweise zu welcher Seite gehören
const TOPICS = {
  'Ladedruck': ['boostGoal'], 'Drehmoment gegen Vorgabe': ['torqueGoal'], 'Zündung und Klopfen': ['retard'], 'Gemisch': ['mix', 'mixGoal', 'trim', 'trimFull'], 'Kraftstoff': ['rail'],
  'Gemisch und Kraftstoff': ['mix', 'mixGoal', 'trim', 'trimFull', 'rail'], 'Luft und Last': ['throttle'], 'Temperaturen': ['intake', 'coolant', 'oil'], 'Abgas': ['exhaust', 'cat'], 'Bordspannung': ['volt'], 'Kennwerte': [],
};

/** Bewertung einer Seite: Auffälliges mit Text, sonst ein kurzes „Unauffällig“. */
function Verdict({ checks }) {
  const { C, s } = useTheme();
  if (!checks.length) return null;
  const odd = checks.filter((c) => c.state !== 'good');
  const row = (key, state, name, words) => (
    <View key={key} accessible style={{ flexDirection: 'row', gap: 8, paddingHorizontal: 6 }}>
      <View style={[styles.dot, { backgroundColor: C[DOTS[state]] }]} />
      <Text style={[s.soft, { flex: 1, fontSize: 15 }]}><Text style={{ color: C.ink, fontWeight: '600' }}>{name}</Text>{words && `: ${words}`}</Text>
    </View>
  );
  return odd.length ? odd.map((c) => row(c.key, c.state, checkTitle(c), checkText(c))) : row('good', 'good', t('Unauffällig'));
}

/** Einzelheiten zum Wischen, von Ladedruck bis Bordspannung. Es gibt nur Seiten, zu denen das Auto Werte gemeldet hat. */
function Details({ details, checks, diesel }) {
  const { s } = useTheme();
  if (!details.length) return null;
  return (
    <SwipeCard
      pages={details.map(([name, items, partial]) => [t(name), (
        <View key={name} style={{ gap: 8 }}>
          <Tiles inner columns={2} items={items.map(([label, value, unit, digits], i) => ({ id: `${i}${label}`, label: t(label), value: number(value, digits), unit: unitText(unit) }))} />
          <Verdict checks={checks.filter((c) => TOPICS[name].includes(c.key))} />
          {partial && <Text style={[s.soft, styles.hint, { paddingHorizontal: 6 }]}>{t('Werte bei Teillast, Volllast nicht erreicht.')}</Text>}
          {name === 'Kennwerte' && !partial && !diesel && <Text style={[s.soft, styles.hint, { paddingHorizontal: 6 }]}>{t('Übliche Werte bei Turbobenzinern unter Volllast, ca.: Mitteldruck 18 bis 28 bar, Liefergrad 80 bis 110 %, spez. Verbrauch 260 bis 350 g/kWh.')}</Text>}
          {name === 'Zündung und Klopfen' && <Text style={[s.soft, styles.hint, { paddingHorizontal: 6 }]}>{t('Über OBD kommt nur der Zündwinkel von Zylinder 1. Klopfen an anderen Zylindern und das Signal des Klopfsensors sind nicht sichtbar. Eine kurzzeitige Zündwinkelrücknahme bei Volllast weist meist auf klopfende Verbrennung hin, z. B. durch hohe Temperatur oder geringe Oktanzahl.')}</Text>}
        </View>
      )])} />
  );
}

const GROUPS = [
  ['drive', 'Antrieb', ['rpm', 'gear', 'torque', 'torqueGoal', 'power', 'boost', 'boostGoal', 'turbo', 'wastegate', 'pedal', 'throttle']],
  ['burn', 'Verbrennung', ['timing', 'mix', 'lambda', 'rail', 'railGoal', 'inject', 'trimShort', 'fuel', 'maf', 'load']],
  ['heat', 'Wärme', ['intake', 'coolant', 'oil', 'cooler', 'exhaust', 'turbine', 'catFront', 'catRear']],
];

function Values({ run, wanted }) {
  const { s } = useTheme();
  const groups = GROUPS.map(([key, name, keys]) => [key, name, wanted.filter((k) => run.obd?.[k] && keys.includes(k))]).filter(([, , keys]) => keys.length);
  const [picked, setPicked] = useState('drive');
  const [key, , keys] = groups.find(([k]) => k === picked) ?? groups[0] ?? [];
  if (!key) return null;
  return (
    <>
      <Text accessibilityRole="header" style={s.heading}>{t('Verläufe')}</Text>
      {groups.length > 1 && <Chips value={key} onChange={setPicked} choices={groups.map(([k, name]) => [k, t(name)])} />}
      <View style={[s.card, { paddingTop: 2 }]}><EngineCharts key={`${run.time}${key}${keys.length}`} run={run} keys={keys} /></View>
    </>
  );
}

export const stateName = (run) => (run.car?.mod ? run.car.mod.note || t('Umgebaut') : t('Serie'));

export { hasEngine };

/** run ist schon ausgesucht, null ohne passende Läufe. runs = alle Läufe des Profils. */
export function EngineView({ run, runs, cfg, codes, onOpen, onShare, onDemo, onConnect, onNet, shift }) {
  const { C, s } = useTheme();
  const info = useMemo(() => run && engineOf(run, cfg, run.demo ? [] : codes), [run, codes, cfg.learned, cfg.cars, cfg.grossCurve]);
  const geared = useMemo(() => gearedRun(run, cfg), [run, cfg.learned]);
  // Fahrten mit demselben Umbau, für den Einfluss der Wärme und den Vergleich mit früher
  const alike = useMemo(() => runs.filter((r) => run && hasEngine(r, carOf(r, cfg)) && !r.demo === !run.demo && stateName(r) === stateName(run)).slice(0, 12)
    .map((r) => ({ time: r.time, intake: r.obd?.intake?.[0][1], ps: fullPower(engineOf(r, cfg)) })).filter((e) => e.ps), [runs, run, cfg.grossCurve]);
  const heat = useMemo(() => heatEffect(alike.filter((e) => e.intake !== undefined)), [alike]);
  const trend = run && trendCheck(fullPower(info), alike.filter((e) => e.time < run.time).map((e) => e.ps));
  if (!run) {
    return (
      <>
        <View style={[s.card, { gap: 8 }]}>
          <Text style={s.strong}>{t('Motordaten beim Beschleunigen')}</Text>
          <Text style={s.soft}>{t('Auswertung jeder Fahrt mit OBD-Adapter: Leistungskurve, Schaltpunkte, Ladedruck, Zustand sowie Vergleich vor und nach Umbauten.')}</Text>
          {cfg.devices.obd?.offers && !cfg.devices.obd.offers.includes('rpm') && <Text style={s.soft}>{t('Das Fahrzeug überträgt keine Drehzahl, bei Elektrofahrzeugen ist das üblich. Mit Antrieb „Elektro“ und Gewicht in der Garage werden Leistung und Drehmoment über der Geschwindigkeit dargestellt.')}</Text>}
        </View>
        <View style={s.list}>
          {!cfg.devices.obd && <LinkRow first label={t('OBD-Adapter verbinden')} onPress={onConnect} />}
          <LinkRow first={!!cfg.devices.obd} label={t('Demo anzeigen')} onPress={onDemo} />
        </View>
      </>
    );
  }
  return (
    <>
      <Pressable accessibilityRole="button" onPress={() => onOpen(run)} style={[s.card, { flexDirection: 'row', alignItems: 'center', gap: 8 }]}>
        <View style={{ flex: 1 }}>
          <Text numberOfLines={2} style={s.strong}>{nameOf(run) || headline(run, cfg).title}</Text>
          <Text style={[s.soft, { fontSize: 15 }]}>{nameOf(run) ? `${headline(run, cfg).title}, ` : ''}{date(run)}</Text>
        </View>
        <Text style={s.number}>{headlineValue(run, cfg)} {headlineUnit(run, cfg)}</Text>
        <Icon name="next" color={C.soft} size={20} />
      </Pressable>
      {(!info.electric || info.checks.length > 0 || trend) && <Health checks={trend ? [...info.checks, trend] : info.checks} />}
      <PowerCurve info={info} heat={heat} onNet={onNet} />
      <Shifts info={info} />
      <ShiftCoach shift={shift && shift(run, info)} cfg={cfg} info={info} />
      <Details details={info.details} checks={info.checks} diesel={carOf(run, cfg)?.fuel === 'D'} />
      <Values run={geared} wanted={cfg.obdValues} />
      <View style={s.list}><LinkRow first label={t('Mit KI analysieren')} onPress={() => onShare(info)} /></View>
      <Text style={[s.soft, styles.hint]}>{t('Übergibt Fragestellung und Messwerte als Text, z. B. an die Claude-App. Die Übertragung erfolgt erst nach Auswahl der App.')}</Text>
      <Text style={[s.soft, styles.hint]}>{t('Auswertung von Messwerten, keine Diagnose. Bei Warnleuchten oder auffälligen Geräuschen ist eine Werkstatt aufzusuchen.')}</Text>
    </>
  );
}

const small = (C) => ({ color: C.soft, fontSize: 13, fontWeight: '400' });

const styles = StyleSheet.create({
  hint: { paddingHorizontal: 4, fontSize: 13 },
  dot: { width: 10, height: 10, borderRadius: 5, marginTop: 6 },
  tiled: { gap: 8, paddingHorizontal: 14, paddingVertical: 14 },
  tile: { borderRadius: 16, borderCurve: 'continuous', paddingHorizontal: 12, paddingVertical: 10, gap: 2 },
  point: { borderRadius: 14, borderCurve: 'continuous', paddingHorizontal: 12, paddingVertical: 8 },
  line: { flexDirection: 'row', alignItems: 'baseline', gap: 8 },
  gauge: { height: 8, borderRadius: 4, marginTop: 10, marginBottom: 9 },
  mark: { position: 'absolute', top: -4, width: 3, height: 16, marginLeft: -1.5, borderRadius: 1.5 },
});
