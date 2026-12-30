// Seite „Analyse“: wertet nach einem Lauf aus, was der OBD-Adapter mitgeschrieben hat.
import { useMemo, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import Svg, { Circle, Line, Polyline, Text as SvgText } from 'react-native-svg';
import { Rule, Chips, Icon, LinkRow, SwitchRow, Tiles, columnsFor, tabular, useTheme } from './anzeige';
import { EngineCharts, Slider, scaleOf, sign } from './diagramm';
import { shown, unitName } from './einheit';
import { carOf, current, ownerOf, toPs } from './garage';
import { date, headline, headlineUnit, headlineValue, quarterOf, timingFor } from './laeufe';
import { estimate } from './leistung';
import { analyse, hasEngine, headFigures, heatEffect, trendCheck, valueAt } from './motor';
import { checkText, checkTitle, shiftName } from './motortext';
import { freeKinds, shiftKind } from './schalten';
import { decimal, t, unitText } from './sprache';

const number = (v, digits = 0) => decimal(v, digits).replace('-', '−');
const rpmUnit = () => unitText('U/min');
const round50 = (rpm) => Math.round(rpm / 50) * 50;

/** Wertet einen Lauf aus. cfg.learned = gelernte Verhältnisse je Profil. */
export function engineOf(run, cfg, codes) {
  const car = carOf(run, cfg);
  const kg = car && current(car).kg ? current(car).kg + 75 * ((run.load?.people ?? 1) - 1) + (run.load?.extra ?? 0) : null;
  return analyse(run, { kg, fuel: car?.fuel ?? null, codes, ccm: cfg.netTorque && !run.net ? car?.ccm : null, gears: cfg.learned[run.demo ? 'demo' : ownerOf(run)]?.gears });
}

const COLORS = { torque: ['#B35A00', '#FF9F0A'], power: ['#0060DF', '#4C9BFF'] };
const HEIGHT = 230;
const SIDE = 40;

/** Drehzahlbereich des Diagramms */
function spanOf(info, other) {
  const rpms = [...info.torque, ...(other?.torque ?? [])].map((p) => p[0]);
  return [Math.floor(Math.min(...rpms) / 1000) * 1000, Math.ceil(Math.max(...rpms) / 1000) * 1000];
}

/** Leistung und Drehmoment über der Drehzahl, gestrichelt der Vergleichslauf. at = Drehzahl, an der der Griff steht. */
function PowerPlot({ info, other, width, at }) {
  const { C, dark } = useTheme();
  const color = (key) => COLORS[key][dark ? 1 : 0];
  const all = (key) => [...info[key], ...(other?.[key] ?? [])];
  const [from, to] = spanOf(info, other);
  const left = scaleOf(all('torque').map((p) => p[1]), [0, 100]);
  const right = scaleOf(all('power').map((p) => p[1]), [0, 100]);
  const x = (rpm) => SIDE + ((width - 2 * SIDE) * (rpm - from)) / (to - from);
  const y = (v, scale) => HEIGHT - 26 - ((HEIGHT - 40) * (v - scale.min)) / (scale.max - scale.min);
  const line = (rows, scale, key, dashed) => (
    <Polyline
      key={`${key}${dashed}`} points={rows.map(([rpm, v]) => `${x(rpm)},${y(v, scale)}`).join(' ')} fill="none" stroke={color(key)} strokeWidth={dashed ? 2 : 3}
      strokeOpacity={dashed ? 0.7 : 1} strokeDasharray={dashed ? '4 5' : undefined} strokeLinejoin="round" strokeLinecap="round" />
  );
  const step = to - from > 6000 ? 2000 : 1000;
  const ticks = Array.from({ length: Math.floor((to - from) / step) + 1 }, (_, i) => from + i * step);
  return (
    <View style={{ height: HEIGHT }} accessible accessibilityLabel={t('Leistung und Drehmoment über der Drehzahl')}>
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

function Legend({ name, value, color }) {
  const { C, s } = useTheme();
  return (
    <View style={{ flex: 1, gap: 1 }}>
      <Text style={{ color, fontSize: 15, fontWeight: '600' }}>{name}</Text>
      <Text numberOfLines={1} adjustsFontSizeToFit style={[tabular, { color: C.ink, fontSize: 20, fontWeight: '600' }]}>{value[0]}</Text>
      <Text style={[s.soft, { fontSize: 15 }]}>{value[1]}</Text>
    </View>
  );
}

/** Diagramm mit Griff: Darüber stehen die Werte an seiner Drehzahl, mit Vergleichsfahrt auch deren Unterschied. */
function PowerChart({ info, other }) {
  const { C, s, dark } = useTheme();
  const [width, setWidth] = useState(0);
  const [picked, setPicked] = useState(info.peakPower[0]);
  const [from, to] = spanOf(info, other);
  // Nur dort, wo es Werte gibt
  const inside = (rpm) => Math.max(info.torque[0][0], Math.min(info.torque[info.torque.length - 1][0], Math.round(rpm / 50) * 50));
  const at = inside(picked);
  const value = (key, unit) => {
    const mine = valueAt(info[key], at);
    const theirs = other ? valueAt(other[key], at) : null;
    const gap = theirs === null ? null : Math.round(mine) - Math.round(theirs);
    return (
      <Text key={key} numberOfLines={1} adjustsFontSizeToFit style={[tabular, { flex: 1, color: COLORS[key][dark ? 1 : 0], fontSize: 17, fontWeight: '600' }]}>
        {number(mine)} {unit}{gap !== null && <Text style={{ color: C.soft, fontSize: 13, fontWeight: '400' }}> {gap > 0 ? '+' : gap ? '' : '±'}{number(gap)}</Text>}
      </Text>
    );
  };
  return (
    <View onLayout={(e) => setWidth(e.nativeEvent.layout.width)}>
      <View style={[styles.line, styles.point, { backgroundColor: C.inner }]}>
        <Text style={[s.soft, tabular, { flex: 1.1, fontSize: 15 }]}>{at} {rpmUnit()}</Text>
        {value('torque', 'Nm')}
        {value('power', 'PS')}
      </View>
      <PowerPlot info={info} other={other} width={width} at={at} />
      {width > 0 && (
        <Slider
          width={width} left={SIDE} right={SIDE} share={(at - from) / (to - from)} onShare={(share) => setPicked(inside(from + share * (to - from)))}
          onStep={(by) => setPicked(inside(at + by * 250))} text={`${at} ${rpmUnit()}`} />
      )}
    </View>
  );
}

function PowerCurve({ info, other, heat, net, onNet }) {
  const { s, dark } = useTheme();
  if (!info.torque.length) {
    return <View style={s.card}><Text style={s.strong}>{t('Leistungskurve')}</Text><Text style={s.soft}>{t('Dafür fehlen Werte bei Vollgas. Ohne Drehmoment vom Auto braucht die App das Gewicht in der Garage.')}</Text></View>;
  }
  const { peakPower, peakTorque, plateau } = info;
  const at = (a, b) => t(a === b ? 'bei {x} U/min' : 'bei {x}–{y} U/min', { x: a, y: b });
  return (
    <View style={[s.card, { gap: 12 }]}>
      <Text accessibilityRole="header" style={s.strong}>{t('Leistungskurve')}</Text>
      <Rule />
      <View style={{ flexDirection: 'row', gap: 12 }}>
        <Legend name={t('Drehmoment')} color={COLORS.torque[dark ? 1 : 0]} value={[`${number(peakTorque[1])} Nm`, at(...plateau)]} />
        <Legend name={t('Leistung')} color={COLORS.power[dark ? 1 : 0]} value={[`${number(peakPower[1])} PS`, at(peakPower[0], peakPower[0])]} />
      </View>
      <PowerChart info={info} other={other} />
      <Text style={[s.soft, { fontSize: 15 }]}>
        {[t(info.measured ? (net === undefined ? 'So meldet es das Steuergerät, die Reibung des Motors ist schon abgezogen.' : net ? 'Vom Steuergerät, abzüglich der geschätzten Reibung im Motor.' : 'So meldet es das Steuergerät, samt der Reibung im Motor. Darum wirkt es oft zu hoch.') : 'Geschätzt aus Beschleunigung und Gewicht.'), other && t('Gestrichelt die Vergleichsfahrt.'),
          heat && heat.per10 < -1 && t('Je 10 °C wärmerer Ansaugluft fehlen etwa {x} PS (aus {y} Fahrten).', { x: number(-heat.per10), y: heat.count })].filter(Boolean).join(' ')}
      </Text>
      {info.measured && net === false && !onNet && <Text style={[s.soft, { fontSize: 15 }]}>{t('Mit dem Hubraum in der Garage kann die App sie abziehen.')}</Text>}
      {info.measured && net !== undefined && onNet && <SwitchRow label={t('Reibung abziehen')} value={net} onChange={onNet} />}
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
      {!checks.length && <Text style={[s.soft, { paddingBottom: 16 }]}>{t('Dein Auto hat dafür zu wenig Werte geliefert.')}</Text>}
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
    <View style={[s.card, styles.tiled]}>
      <View style={{ flexDirection: 'row', alignItems: 'baseline', gap: 8, paddingHorizontal: 6 }}>
        <Text accessibilityRole="header" style={[s.strong, { flex: 1 }]}>{t('Schaltpunkte')}</Text>
        {shiftTime !== null && <Text style={[s.soft, tabular]}>{shiftTime < 0.05 ? t('unter 0,1 s je Gang') : t('etwa {x} s je Gang', { x: number(shiftTime, 1) })}</Text>}
      </View>
      {shifts.map((x) => {
        const early = x.best && x.best.rpm - x.rpm > 250;
        const late = x.best && !x.best.late && x.rpm - x.best.rpm > 250;
        const color = !x.best ? C.blue : early || late ? COLORS.torque[dark ? 1 : 0] : C.good;
        return (
          <View key={x.t} accessible style={[styles.tile, { backgroundColor: C.inner }]}>
            <View style={styles.line}>
              <Text style={[s.text, tabular, { fontWeight: '600', width: 58 }]}>{shiftName(x)}</Text>
              <Text style={[s.number, { flex: 1 }]}>{number(x.rpm)}<Text style={small(C)}> {rpmUnit()}</Text></Text>
              {x.best && <Text style={{ color, fontSize: 15, fontWeight: '600' }}>{t(early ? 'später schalten' : late ? 'früher schalten' : 'passt')}</Text>}
            </View>
            <View style={[styles.gauge, { backgroundColor: C.line }]}>
              <View style={{ width: `${place(x.rpm) * 100}%`, height: 6, borderRadius: 3, backgroundColor: color }} />
              {x.best && <View style={[styles.mark, { left: `${place(x.best.rpm) * 100}%`, backgroundColor: C.ink }]} />}
            </View>
            <View style={styles.line}>
              <Text style={[s.soft, tabular, { flex: 1, fontSize: 13 }]}>{shown(x.kmh)} {unitName()}{x.load !== null ? `, ${t('Last {x} %', { x: number(x.load) })}` : ''}</Text>
              {x.best && <Text style={[s.soft, tabular, { fontSize: 13 }]}>{t(x.best.late ? 'ab {x}' : 'ideal {x}', { x: x.best.rpm })}</Text>}
            </View>
          </View>
        );
      })}
      <Text style={[s.soft, { paddingHorizontal: 6 }]}>{t('Der Strich markiert die ideale Drehzahl. Ab dort bringt der nächste Gang mehr Zug.')}</Text>
    </View>
  );
}

/** Schalter für die Empfehlung beim Fahren, darunter ihre Anzeige und woher die Schaltpunkte stammen. shift = { on, table, time, fresh, onOn, onTake, onKind } */
function ShiftCoach({ shift, cfg }) {
  const { s } = useTheme();
  if (!shift || (!shift.table.length && !shift.on)) return null;
  const kinds = freeKinds(cfg.signal);
  return (
    <>
      <View style={s.list}>
        <SwitchRow first label={t('Schaltempfehlung beim Fahren')} value={shift.on} onChange={shift.onOn} />
        {shift.on && shift.fresh && <LinkRow label={t('Schaltpunkte dieser Fahrt übernehmen')} onPress={shift.onTake} />}
      </View>
      {shift.on && kinds.length > 1 && <Chips value={shiftKind(cfg)} onChange={shift.onKind} choices={kinds.map(([key, name]) => [key, t(name)])} />}
      <Text style={[s.soft, styles.hint]}>
        {t(shift.on ? 'Blau auf „Messen“ und „Live“, sobald der nächste Gang mehr Zug bringt. Braucht den OBD-Adapter und die gelernten Gänge. Antippen zeigt eine Probe.' : 'Zeigt auf „Messen“ und „Live“, wann der nächste Gang mehr Zug bringt, berechnet aus dieser Fahrt.')}
      </Text>
    </>
  );
}

function Boost({ boost }) {
  const { s } = useTheme();
  if (!boost) return null;
  const items = [
    { label: t('Höchster Druck'), value: number(boost.max, 2), unit: 'bar' }, { label: t('bei Drehzahl'), value: number(round50(boost.rpm)), unit: rpmUnit() },
    ...(boost.build === null ? [] : [{ label: t('Aufbau bis 90 %'), value: number(boost.build, 1), unit: 's' }, { label: t('Voll da ab'), value: number(round50(boost.buildRpm)), unit: rpmUnit() }]),
  ];
  return (
    <View style={[s.card, styles.tiled]}>
      <Text accessibilityRole="header" style={[s.strong, { paddingHorizontal: 6 }]}>{t('Ladedruck')}</Text>
      <Tiles inner columns={columnsFor(items.length)} items={items} />
    </View>
  );
}

const GROUPS = [
  ['drive', 'Antrieb', ['rpm', 'gear', 'torque', 'torqueGoal', 'power', 'boost', 'boostGoal', 'pedal', 'throttle']],
  ['burn', 'Verbrennung', ['timing', 'mix', 'lambda', 'rail', 'inject', 'trimShort', 'fuel', 'maf', 'load']],
  ['heat', 'Wärme', ['intake', 'coolant', 'oil', 'exhaust', 'catFront', 'catRear']],
];

function Values({ run }) {
  const { s } = useTheme();
  const groups = GROUPS.map(([key, name, keys]) => [key, name, keys.filter((k) => run.obd[k])]).filter(([, , keys]) => keys.length);
  const [picked, setPicked] = useState('drive');
  const [key, , keys] = groups.find(([k]) => k === picked) ?? groups[0];
  return (
    <>
      <Text accessibilityRole="header" style={s.heading}>{t('Verläufe')}</Text>
      {groups.length > 1 && <Chips value={key} onChange={setPicked} choices={groups.map(([k, name]) => [k, t(name)])} />}
      <View style={s.card}><EngineCharts key={`${run.time}${key}`} run={run} keys={keys} /></View>
    </>
  );
}

const stateName = (run) => (run.car?.mod ? run.car.mod.note || t('Umgebaut') : t('Serie'));

function Compare({ run, info, partner, other, runs, cfg, onChoose }) {
  const { C, s, dark } = useTheme();
  if (!partner) {
    return <View style={s.card}><Text style={s.strong}>{t('Vergleich')}</Text><Text style={s.soft}>{t('Mit einer zweiten Fahrt mit OBD-Werten siehst du hier den Unterschied, etwa vor und nach einem Umbau.')}</Text></View>;
  }
  const [a, b] = [headFigures(run, info), headFigures(partner, other)];
  const split = headline(run, cfg);
  const [qa, qb] = [quarterOf(run, cfg), quarterOf(partner, cfg)];
  const driven = (r) => {
    const found = estimate(r, runs, cfg);
    return found?.kw ? toPs(found.kw) : null;
  };
  const changed = JSON.stringify(run.car?.mod ?? null) !== JSON.stringify(partner.car?.mod ?? null);
  // [Name, dieser Lauf, der andere, Einheit, Nachkommastellen, mehr ist besser, ab diesem Unterschied zählt es]
  const rows = [
    [`${split.label}`, timingFor(run, split, cfg)?.seconds, timingFor(partner, split, cfg)?.seconds, 's', 2, false, 0.05],
    ...(split.label === t('¼ Meile') ? [] : [[t('¼ Meile'), qa?.seconds, qb?.seconds, 's', 2, false, 0.05]]),
    [t('Leistung'), a.ps, b.ps, 'PS', 0, true, 5], [t('Leistung aus der Fahrt'), driven(run), driven(partner), 'PS', 0, true, 10], [t('Drehmoment'), a.nm, b.nm, 'Nm', 0, true, 8],
    [t('Ladedruck'), a.boost, b.boost, 'bar', 2, null], [t('Druckaufbau'), a.build, b.build, 's', 1, false, 0.15], [t('Ansaugluft'), a.intake, b.intake, '°C', 0, null],
  ].filter(([, x, y]) => x !== null && x !== undefined && y !== null && y !== undefined);
  const names = changed ? [stateName(run), stateName(partner)] : [t('Diese Fahrt'), t('Andere Fahrt')];
  const against = t('Gegenüber {x}', { x: `${date(partner)}${changed ? `, ${stateName(partner)}` : ''}` });
  return (
    <View style={[s.card, styles.tiled]}>
      <Pressable accessibilityRole="button" onPress={onChoose} style={{ flexDirection: 'row', alignItems: 'center', gap: 10, paddingHorizontal: 6 }}>
        <View style={{ flex: 1 }}>
          <Text style={s.strong}>{t('Vergleich')}</Text>
          <Text numberOfLines={2} style={[s.soft, { fontSize: 15 }]}>{against}</Text>
        </View>
        <Text style={s.link}>{t('Ändern')}</Text>
      </Pressable>
      <View style={[styles.line, { paddingHorizontal: 12 }]}>
        {[...names, t('Differenz')].map((name, i) => <Text key={i} numberOfLines={1} style={[s.soft, { flex: 1, fontSize: 13 }]}>{name}</Text>)}
      </View>
      {rows.map(([label, x, y, unit, digits, more, least]) => {
        const difference = +x.toFixed(digits) - +y.toFixed(digits); // aus den gezeigten Werten, sonst passt sie manchmal nicht dazu
        const level = Math.abs(difference) < 0.5 * 10 ** -digits;
        const counts = more !== null && Math.abs(difference) >= least;
        const values = [number(x, digits), number(y, digits), level ? '±0' : `${difference > 0 ? '+' : ''}${number(difference, digits)}`];
        return (
          <View key={label} accessible style={[styles.tile, { backgroundColor: C.inner }]}>
            <Text style={[s.soft, { fontSize: 13 }]}>{label}</Text>
            <View style={styles.line}>
              {values.map((value, i) => (
                <Text
                  key={i} numberOfLines={1} adjustsFontSizeToFit minimumFontScale={0.7}
                  style={[s.number, { flex: 1, fontSize: 19 }, i === 2 && { color: counts ? (difference > 0 === more ? C.good : COLORS.torque[dark ? 1 : 0]) : C.soft }]}>
                  {value}<Text style={small(C)}> {unit}</Text>
                </Text>
              ))}
            </View>
          </View>
        );
      })}
      {changed && <Text style={[s.soft, { fontSize: 15, paddingHorizontal: 6 }]}>{t('Nach einer neuen Motorsoftware kann das gemeldete Drehmoment falsch sein. „Leistung aus der Fahrt“ ist davon unabhängig.')}</Text>}
    </View>
  );
}

export { hasEngine };

/** run und partner sind schon ausgesucht, null ohne passende Läufe. runs = alle Läufe des Profils. */
export function EngineView({ run, partner, runs, cfg, codes, onOpen, onChoose, onShare, onDemo, onConnect, onNet, shift }) {
  const { C, s } = useTheme();
  const info = useMemo(() => run && engineOf(run, cfg, run.demo ? [] : codes), [run, codes, cfg.learned, cfg.cars, cfg.netTorque]);
  const other = useMemo(() => partner && engineOf(partner, cfg), [partner, cfg.learned, cfg.cars, cfg.netTorque]);
  // Fahrten mit demselben Umbau, für den Einfluss der Wärme und den Vergleich mit früher
  const alike = useMemo(() => runs.filter((r) => run && hasEngine(r) && !r.demo === !run.demo && stateName(r) === stateName(run)).slice(0, 12)
    .map((r) => ({ time: r.time, intake: r.obd.intake?.[0][1], ps: engineOf(r, cfg).peakPower?.[1] })).filter((e) => e.ps), [runs, run, cfg.netTorque]);
  const heat = useMemo(() => heatEffect(alike.filter((e) => e.intake !== undefined)), [alike]);
  const trend = run && trendCheck(info.peakPower?.[1], alike.filter((e) => e.time < run.time).map((e) => e.ps));
  if (!run) {
    return (
      <>
        <View style={[s.card, { gap: 8 }]}>
          <Text style={s.strong}>{t('Was macht der Motor beim Beschleunigen?')}</Text>
          <Text style={s.soft}>{t('Mit einem OBD-Adapter wertet die App hier jede Fahrt aus: Leistungskurve, Schaltpunkte, Ladedruck, Zustand und den Vergleich vor und nach einem Umbau.')}</Text>
          {cfg.devices.obd?.offers && !cfg.devices.obd.offers.includes('rpm') && <Text style={s.soft}>{t('Dein Auto meldet keine Drehzahl, das ist bei Elektroautos üblich. Dafür kann die App keine Leistungskurve zeichnen. „Leistung aus der Fahrt“ in den Fahrtdetails geht trotzdem.')}</Text>}
        </View>
        <View style={s.list}>
          {!cfg.devices.obd && <LinkRow first label={t('OBD-Adapter verbinden')} onPress={onConnect} />}
          <LinkRow first={!!cfg.devices.obd} label={t('Mit einer Demo ansehen')} onPress={onDemo} />
        </View>
      </>
    );
  }
  return (
    <>
      <Pressable accessibilityRole="button" onPress={() => onOpen(run)} style={[s.card, { flexDirection: 'row', alignItems: 'center', gap: 8 }]}>
        <View style={{ flex: 1 }}>
          <Text style={s.strong}>{headline(run, cfg).title}</Text>
          <Text style={[s.soft, { fontSize: 15 }]}>{date(run)}</Text>
        </View>
        <Text style={s.number}>{headlineValue(run, cfg)} {headlineUnit(run, cfg)}</Text>
        <Icon name="next" color={C.soft} size={20} />
      </Pressable>
      <Health checks={trend ? [...info.checks, trend] : info.checks} />
      <PowerCurve info={info} other={other?.torque.length ? other : null} heat={heat} net={run.net ? undefined : !!cfg.netTorque && !!carOf(run, cfg)?.ccm} onNet={carOf(run, cfg)?.ccm ? onNet : null} />
      <Shifts info={info} />
      <ShiftCoach shift={shift && shift(run, info)} cfg={cfg} />
      <Boost boost={info.boost} />
      <Compare run={run} info={info} partner={partner} other={other} runs={runs} cfg={cfg} onChoose={onChoose} />
      <Values run={run} />
      <View style={s.list}><LinkRow first label={t('Mit einer KI besprechen')} onPress={() => onShare(info)} /></View>
      <Text style={[s.soft, styles.hint]}>{t('Teilt Frage und Messwerte als Text, etwa an die Claude-App. Vorher geht nichts ins Netz.')}</Text>
      <Text style={[s.soft, styles.hint]}>{t('Hinweise aus Messwerten, keine Diagnose. Bei Warnleuchten oder ungewohnten Geräuschen in die Werkstatt.')}</Text>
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
  gauge: { height: 6, borderRadius: 3, marginVertical: 7 },
  mark: { position: 'absolute', top: -3, width: 2, height: 12, marginLeft: -1, borderRadius: 1 },
});
