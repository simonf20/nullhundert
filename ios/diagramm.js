// Diagramm in den Laufdetails mit freier Auswahl der Größen, darunter der Griff auf der Zeitachse.
import { useEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react';
import { Animated, PanResponder, Pressable, StyleSheet, Text, View } from 'react-native';
import Svg, { Circle, Line, Path, Polyline, Rect, Text as SvgText } from 'react-native-svg';
import AsyncStorage from '@react-native-async-storage/async-storage';
import { GlassView } from 'expo-glass-effect';
import { Player, usePlayer } from './abspielen';
import { GLASS, Icon, Rule, Shade, tabular, useTheme } from './anzeige';
import { inKw, obdUnit, speedDigits, toPower, toUnit, turnPower, unitName } from './einheit';
import { Grip } from './griff';
import { curveMarks, date, headline, headlineSpan } from './laeufe';
import { VALUES } from './obd';
import { decimal, t, unitText } from './sprache';
import { Switcher } from './umschalter';
import { channels, finer, stepOf } from './verlauf';

const LEFT = 36;
const RIGHT = 36;
const TOP = 10;
const BOTTOM = 24;
const TALL = 210;
const LONG = 120; // s, ab hier stehen Minuten an der Achse

const KINDS = {
  speed: { name: 'Geschwindigkeit', brief: 'Geschw.', unit: () => unitName(), get digits() { return speedDigits(); }, color: ['#0060DF', '#4C9BFF'], least: [0, 50] },
  g: { name: 'g-Kraft', unit: () => 'g', digits: 2, color: ['#C86400', '#FF9F0A'], least: [0, 0.5] },
  height: { name: 'Höhe', unit: () => 'm', digits: 1, color: ['#2E9E6B', '#3F9A70'], least: [-2, 2] },
  way: { name: 'Strecke', unit: () => 'm', digits: 0, color: ['#A86FCB', '#C65BC4'], least: [0, 20] },
};

// Fahrzeugdaten: Die wichtigsten haben feste Farben, die übrigen nehmen, was davon frei ist. Alle zusammen sind auch bei Rot-Grün-Schwäche zu unterscheiden.
const OBD_COLORS = { rpm: ['#D3121F', '#FF3B3B'], torque: ['#1F7F86', '#4EEDFA'], power: ['#4A4600', '#ADF535'], boost: ['#76007E', '#E29AC3'] };
const MORE_COLORS = [['#7A5230', '#FEE5B3'], ['#7C7C84', '#C9C9D0'], ['#2E9E6B', '#3F9A70'], ['#A86FCB', '#C65BC4']];
function obdColor(key, keys) {
  if (OBD_COLORS[key]) return OBD_COLORS[key];
  const free = [...Object.keys(OBD_COLORS).filter((k) => !keys.includes(k)).map((k) => OBD_COLORS[k]), ...MORE_COLORS];
  return free[Math.max(0, keys.filter((k) => !OBD_COLORS[k]).indexOf(key)) % free.length];
}
export const kindFor = (key, keys) => KINDS[key] ?? { ...VALUES[key], unit: () => obdUnit(key, unitText(VALUES[key].unit)), color: obdColor(key, keys) };

/** Runde Teilung für eine Achse mit etwa vier Strichen. */
export function scaleOf(values, [low, high]) {
  const min = Math.min(low, ...values);
  const max = Math.max(high, ...values);
  const raw = (max - min) / 4;
  const power = 10 ** Math.floor(Math.log10(raw));
  const step = [1, 2, 2.5, 5, 10].map((f) => f * power).find((s) => s >= raw * 0.999);
  const from = Math.floor(min / step + 1e-9) * step;
  const marks = [];
  for (let v = from; v < max + step * 0.999; v += step) marks.push(Math.round(v / step) * step);
  return { min: from, max: marks[marks.length - 1], marks, digits: [0, 1].find((d) => Math.abs(step * 10 ** d - Math.round(step * 10 ** d)) < 1e-6) ?? 2 };
}

export const sign = (v, digits) => decimal(Math.abs(v) < 0.5 * 10 ** -digits ? 0 : v, digits).replace('-', '−');

/** Unterschied zur Differenzmarke, immer mit Vorzeichen. */
const change = (v, digits) => (Math.abs(v) < 0.5 * 10 ** -digits ? `±${decimal(0, digits)}` : `${v > 0 ? '+' : ''}${sign(v, digits)}`);

/** Kurze Zeiten in Sekunden, lange als Minuten:Sekunden. */
function timeText(seconds, long, digits) {
  if (!long) return sign(seconds, digits);
  const whole = Math.round(seconds);
  return `${Math.floor(whole / 60)}:${String(whole % 60).padStart(2, '0')}`;
}

/** series = [{ key, values, ghost, own }]. ghost = [[Stelle, Wert, Meter], …] ist die gestrichelte Vergleichskurve, mit own in der Farbe der Größe. Die erste Größe steht an der linken Achse, die zweite an der rechten. mark ist die Stelle der Differenzmarke oder null. front = 1 hebt die eigenen Vergleichskurven hervor. */
function Plot({ series, front = 0, width, zero, step, marker, mark, kind, way, here, high: HEIGHT = TALL }) {
  const { C, dark } = useTheme();
  const count = series[0]?.values.length ?? 0;
  const at = (share) => LEFT + (width - LEFT - RIGHT) * share;
  const x = (i) => at(way ? (way[Math.round(i)] - way[0]) / Math.max(1, way[count - 1] - way[0]) : i / Math.max(1, count - 1));
  const bottom = HEIGHT - BOTTOM;
  const drawn = series.map((s) => {
    const scale = scaleOf(s.own ? [...s.values, ...s.ghost.map((p) => p[1])] : s.values, kind(s.key).least);
    return { ...s, scale, color: kind(s.key).color[dark ? 1 : 0], y: (v) => bottom - ((bottom - TOP) * (v - scale.min)) / (scale.max - scale.min) };
  });
  const [first, second] = drawn;
  const seconds = (count - 1) * step;
  const meters = way ? way[count - 1] - way[0] : 0;
  const every = [0.5, 1, 2, 5, 10, 20, 30, 60, 120, 300, 600, 1200, 1800].find((s) => seconds / s <= 6) ?? 3600;
  const ticks = [];
  // Teilung der unteren Achse als [Stelle, Text], über der Zeit oder über der Strecke
  if (way) {
    const apart = [2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000, 5000].find((m) => meters / m <= 6) ?? 10000;
    for (let m = Math.ceil(way[0] / apart) * apart; m <= way[count - 1] + 1e-6; m += apart) ticks.push([at((m - way[0]) / Math.max(1, meters)), `${m}`]);
  } else for (let s = Math.ceil((-zero * step) / every) * every; s <= seconds - zero * step + 1e-6; s += every) ticks.push([x(s / step + zero), timeText(s, seconds > LONG, every < 1 ? 1 : 0)]);
  return (
    <Svg width={width} height={HEIGHT}>
      {mark !== null && (
        <Rect x={Math.min(x(mark), x(marker))} width={Math.abs(x(marker) - x(mark))} y={TOP} height={bottom - TOP} fill={C.blue} opacity={0.12} />
      )}
      {ticks.map(([px, name]) => (
        <Line key={name} x1={px} x2={px} y1={TOP} y2={bottom} stroke={C.line} strokeWidth={1} />
      ))}
      {first?.scale.marks.map((m) => (
        <Line key={m} x1={LEFT} x2={width - RIGHT} y1={first.y(m)} y2={first.y(m)} stroke={C.line} strokeWidth={1} />
      ))}
      {first?.scale.marks.map((m) => (
        <SvgText key={m} x={LEFT - 6} y={first.y(m) + 4} fill={drawn.length > 1 ? first.color : C.soft} fontSize={12} textAnchor="end">{sign(m, first.scale.digits)}</SvgText>
      ))}
      {second?.scale.marks.map((m) => (
        <SvgText key={m} x={width - RIGHT + 6} y={second.y(m) + 4} fill={second.color} fontSize={12}>{sign(m, second.scale.digits)}</SvgText>
      ))}
      {ticks.map(([px, name]) => (
        <SvgText key={name} x={px} y={HEIGHT - 4} fill={C.soft} fontSize={12} textAnchor="middle">{name}</SvgText>
      ))}
      {drawn.map(({ key, ghost, own, color, y, scale }) => ghost?.length > 1 && (
        <Polyline
          key={`g${key}`} points={ghost.map(([i, v, m]) => [way ? (m - way[0]) / Math.max(1, meters) : i / Math.max(1, count - 1), v]).filter(([share, v]) => share >= 0 && share <= 1 && v <= scale.max).map(([share, v]) => `${at(share)},${y(v)}`).join(' ')}
          fill="none" stroke={own ? color : C.ghost} strokeOpacity={!own || front ? 1 : 0.5} strokeWidth={own && front ? 3 : 2} strokeDasharray={own && front ? '7 5' : '4 5'} />
      ))}
      {/* Fläche nur bei einer einzelnen Größe, sonst verdecken sie sich */}
      {drawn.length === 1 && first.scale.min === 0 && <Shade id={`plot-${first.key}`} color={first.color} />}
      {drawn.length === 1 && !front && first.scale.min === 0 && (
        <Path d={`M${x(0)} ${bottom}L${first.values.map((v, i) => `${x(i)} ${first.y(v)}`).join('L')}L${x(count - 1)} ${bottom}z`} fill={`url(#plot-${first.key})`} />
      )}
      {drawn.map(({ key, values, y, color }) => (
        <Polyline
          key={key} points={values.map((v, i) => `${x(i)},${y(v)}`).join(' ')} fill="none" stroke={color} strokeWidth={front ? 2 : 3} strokeOpacity={front ? 0.5 : 1} strokeLinejoin="round"
          strokeLinecap="round" />
      ))}
      {mark !== null && <Line x1={x(mark)} x2={x(mark)} y1={TOP} y2={bottom} stroke={C.blue} strokeWidth={2} strokeDasharray="5 4" />}
      {mark !== null && !front && drawn.map(({ key, values, y }) => <Circle key={key} cx={x(mark)} cy={y(values[mark])} r={4} fill={C.blue} />)}
      <Line x1={x(marker)} x2={x(marker)} y1={TOP} y2={bottom} stroke={C.ink} strokeWidth={1.5} />
      {drawn.map(({ key, values, y, color }) => (
        <Circle key={key} cx={x(marker)} cy={y(here?.(key) ?? values[marker])} r={5.5} fill={C.card} stroke={color} strokeWidth={3} />
      ))}
    </Svg>
  );
}

/** Diagramm eines Laufs, ab dem Beginn des Abschnitts gezählt, gestrichelt der bisher beste Lauf. Von den Fahrzeugdaten nur die ausgewählten. Mit only zeigt es nur den Abschnitt, mit etwas Rand. jump = { at, key } setzt den Griff an eine Stelle und zeigt diese Größe dazu. */
export function RunCharts({ run, runs, cfg, only: part, jump, player }) {
  const [start, finish] = headlineSpan(run, cfg).map((at) => finer(run, at));
  const zero = start;
  const step = stepOf(run);
  const data = useMemo(() => channels({ ...run, obd: only(run.obd, cfg.obdValues) }, headlineSpan(run, cfg)[0], true), [run, zero, cfg.obdValues]);
  const { other, otherStart } = curveMarks(run, runs, cfg);
  // Vergleichsfahrt mit Weg ab derselben Stelle
  const ghost = useMemo(() => (other ? ghostOf(channels({ curve: other.curve, fine: other.fine }, otherStart, true), finer(other, otherStart), zero, step).speed : []), [other, otherStart, zero, step]);
  const pad = Math.max(2, Math.round((finish - zero) * 0.08));
  const from = part ? Math.max(0, Math.floor(zero) - pad) : 0;
  const to = part ? Math.ceil(finish) + pad + 1 : undefined;
  const seen = useMemo(() => {
    const cut = (list) => list && list.slice(from, to);
    return { speed: cut(data.speed), g: cut(data.g), way: cut(data.way), height: cut(data.height), obd: Object.fromEntries(Object.entries(data.obd).map(([key, list]) => [key, cut(list)])) };
  }, [data, from, to]);
  // Ein angetippter Abschnitt oder Höchstwert setzt den Griff an seine Stelle
  useEffect(() => player?.seek(jump?.at ?? finish), []);
  return <Charts player={player} offset={from} data={seen} step={step} zero={zero - from} start={(jump?.at ?? finish) - from} picked={[...new Set(['speed', jump?.key ?? 'speed'])]} ghosts={{ speed: ghost.map(([i, v, m]) => [i - from, v, m]) }} ghostName={other && t('Bisherige Bestfahrt, {x}', { x: date(other) })} axis byDistance={!!headline(run, cfg).meters} />;
}

const only = (obd, keys) => obd && Object.fromEntries(keys.filter((key) => obd[key]).map((key) => [key, obd[key]]));

/** Fahrzeugdaten mit der Leistung in der gewählten Einheit */
const inPower = (obd) => (obd?.power ? { ...obd, power: obd.power.map(toPower) } : obd);

/** Alle Größen einer zweiten Fahrt als [[Stelle, Wert, Meter], …] im Raster der ersten. start und zero sind die Stellen, an denen beide beginnen, step ist der Abstand der ersten. */
export const ghostOf = ({ step: own, obd, height, way, speed, g }, start, zero, step) => Object.fromEntries(
  Object.entries({ speed: speed.map(toUnit), g, way, ...(height && { height }), ...inPower(obd) }).map(([key, list]) => [key, list.map((v, i) => [((i - start) * own) / step + zero, v, way[i]])]));

/** Strich wie in den Diagrammen */
export const Mark = ({ dashed, color }) => (
  <View style={{ width: 22, flexDirection: 'row', gap: 3 }}>
    {(dashed ? [6, 6, 4] : [22]).map((width, i) => <View key={i} style={{ width, height: 3, borderRadius: 2, backgroundColor: color }} />)}
  </View>
);

/** Legende im Vergleich: Antippen hebt eine der beiden Fahrten hervor. front = 0 oder 1 */
export function RunChips({ front, onFront }) {
  const { C, s } = useTheme();
  return (
    <View accessibilityRole="radiogroup" style={{ flexDirection: 'row', gap: 6, marginHorizontal: -6 }}>
      {[0, 1].map((n) => (
        <Pressable
          key={n} accessibilityRole="radio" accessibilityState={{ selected: front === n }} hitSlop={6} onPress={() => onFront(n)}
          style={[styles.legend, front === n && { backgroundColor: C.inner }]}>
          <Mark dashed={n > 0} color={front === n ? C.blue : C.soft} />
          <Text style={[s.soft, { fontSize: 14 }, front === n && { color: C.ink, fontWeight: '600' }]}>{t('Fahrt {x}', { x: n + 1 })}</Text>
        </Pressable>
      ))}
    </View>
  );
}

/** Zwei Fahrten in einem Diagramm, die zweite gestrichelt. front = 0 oder 1 hebt eine hervor, ihre Werte stehen darüber. Beide beginnen am Anfang ihres Abschnitts bei 0. */
export function PairCharts({ run, other, cfg, keys, front }) {
  const [zero, finish] = headlineSpan(run, cfg);
  const step = stepOf(run);
  const [data, ghosts] = useMemo(() => {
    const [mine, theirs] = [run, other].map((r) => channels({ ...r, obd: only(r.obd, keys) }, headlineSpan(r, cfg)[0], true));
    return [mine, ghostOf(theirs, finer(other, headlineSpan(other, cfg)[0]), finer(run, zero), step)];
  }, [run, other, zero, keys.join(), inKw()]);
  return <Charts data={data} step={step} zero={finer(run, zero)} start={finer(run, finish)} ghosts={ghosts} pair front={front} axis byDistance={!!headline(run, cfg).meters} />;
}

/** Fahrzeugdaten eines Laufs mit Tempo, für die Motoranalyse. */
export function EngineCharts({ run, keys }) {
  // Vorausgewählt ist die wichtigste Größe der Gruppe, das Tempo dazu
  const data = useMemo(() => {
    const { speed, obd } = channels({ ...run, obd: only(run.obd, keys) }, 0, true);
    return { speed, obd };
  }, [run, keys]);
  return <Charts data={data} step={stepOf(run)} start={(data.speed.length - 1) / 2} picked={[keys[0], 'speed']} />;
}

const wide = 3; // Werte pro Zeile, alle Spalten gleich breit

const KNOB = 36; // Breite des Griffs

/** Griff auf einer Linie. share = Stelle von 0 bis 1, onShare meldet sie beim Ziehen, onStep(±1) einen Schritt für VoiceOver. */
export function Slider({ width, left = 14, right = 14, share, onShare, onStep, text }) {
  const { C } = useTheme();
  const latest = useRef({});
  latest.current = { width, onShare };
  const edge = useRef(0);
  const [held, setHeld] = useState(false);
  const lift = useRef(new Animated.Value(0)).current;
  const grab = (on) => {
    setHeld(on);
    Animated.spring(lift, { toValue: on ? 1 : 0, speed: 24, bounciness: 5, useNativeDriver: true }).start();
  };
  const spot = left + (width - left - right) * share;
  const drag = useMemo(() => {
    const move = (e) => latest.current.onShare(Math.max(0, Math.min(1, (e.nativeEvent.pageX - edge.current - left) / (latest.current.width - left - right))));
    return PanResponder.create({
      onStartShouldSetPanResponder: () => true,
      onMoveShouldSetPanResponder: () => true,
      onPanResponderTerminationRequest: () => false,
      onPanResponderGrant: (e) => {
        edge.current = e.nativeEvent.pageX - e.nativeEvent.locationX;
        move(e);
      },
      onPanResponderMove: move,
    });
  }, [left, right]);
  return (
    <Grip>
      {(hold) => (
        <View
          {...drag.panHandlers} onTouchStart={() => { hold(true); grab(true); }} onTouchEnd={() => { hold(false); grab(false); }} onTouchCancel={() => { hold(false); grab(false); }}
          style={styles.strip} accessible accessibilityRole="adjustable" accessibilityLabel={t('Zeitpunkt')} accessibilityValue={{ text }}
          accessibilityActions={[{ name: 'increment' }, { name: 'decrement' }]} onAccessibilityAction={(e) => onStep(e.nativeEvent.actionName === 'increment' ? 1 : -1)}>
          <View pointerEvents="none" style={[styles.track, { left, right, backgroundColor: C.line }]} />
          <View pointerEvents="none" style={[styles.track, { left, width: Math.max(0, spot - left), backgroundColor: C.button }]} />
          {/* Wie der Regler von iOS: weißer Griff, beim Ziehen wird er zu Glas */}
          <Animated.View pointerEvents="none" style={[styles.knob, { left: spot - KNOB / 2, transform: [{ scale: lift.interpolate({ inputRange: [0, 1], outputRange: [1, GLASS ? 1.4 : 1.1] }) }] }]}>
            <Animated.View style={[StyleSheet.absoluteFill, styles.knobFill, { opacity: GLASS ? lift.interpolate({ inputRange: [0, 1], outputRange: [1, 0.15] }) : 1 }]} />
            {GLASS && <GlassView glassEffectStyle={{ style: held ? 'clear' : 'none', animate: true, animationDuration: 0.15 }} style={[StyleSheet.absoluteFill, { borderRadius: 12 }]} />}
          </Animated.View>
        </View>
      )}
    </Grip>
  );
}

/** Nur die Kurven mit dem Strich an der Stelle des Players, für die große Karte. Antippen wählt die Größen. */
export function PlainChart({ data: raw, step, zero, player, width }) {
  const { C, dark } = useTheme();
  const { at } = usePlayer(player);
  const [mixed, setMixed] = useState(['speed']);
  const closed = useClosed();
  const data = useMemo(() => ({ ...raw, ...inPower(raw.obd), speed: raw.speed.map(toUnit) }), [raw, inKw()]);
  const extras = Object.keys(raw.obd ?? {});
  const kind = (key) => kindFor(key, extras);
  const kinds = [...Object.keys(KINDS).filter((key) => data[key]), ...extras];
  if (!width) return null;
  const spot = Math.max(0, Math.min(raw.speed.length - 1, Math.round(at)));
  return (
    <View style={{ gap: 6 }}>
      {/* Eine Zeile mit den Werten im Diagramm, bei mehr als vier die zuletzt gewählten */}
      <View style={{ flexDirection: 'row', gap: 10 }}>
        {mixed.slice(-4).map((key) => (
          <Pressable key={key} disabled={key !== 'power'} onPress={turnPower} accessible style={{ flex: 1, maxWidth: '33%' }}>
            <Text numberOfLines={1} style={{ color: kind(key).color[dark ? 1 : 0], fontSize: 11, fontWeight: '600' }}>{t(kind(key).brief ?? kind(key).name)}</Text>
            <Text numberOfLines={1} adjustsFontSizeToFit minimumFontScale={0.7} style={[tabular, { color: C.ink, fontSize: 16, fontWeight: '600' }]}>{sign(data[key][spot], kind(key).digits)}<Text style={{ color: C.soft, fontSize: 11, fontWeight: '400' }}> {kind(key).unit()}</Text></Text>
          </Pressable>
        ))}
      </View>
      <Plot high={150} kind={kind} width={width} step={step} zero={zero} way={null} marker={spot} mark={null} series={mixed.map((key) => ({ key, values: data[key] }))} />
      <FoldRow />
      {!closed && <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 6 }}>
        {kinds.map((key) => {
          const on = mixed.includes(key);
          const color = kind(key).color[dark ? 1 : 0];
          return (
            <Pressable
              key={key} accessibilityRole="checkbox" accessibilityState={{ checked: on }} onPress={() => setMixed(on ? (mixed.length > 1 ? mixed.filter((k) => k !== key) : mixed) : [...mixed, key])}
              style={{ minHeight: 30, borderRadius: 15, paddingHorizontal: 11, justifyContent: 'center', borderWidth: 1.5, borderColor: on ? color : 'transparent', backgroundColor: C.inner }}>
              <Text style={{ color: on ? color : C.soft, fontSize: 13, fontWeight: '600' }}>{t(kind(key).brief ?? kind(key).name)}</Text>
            </Pressable>
          );
        })}
      </View>}
    </View>
  );
}

/** Ein eigener Player nur für dieses Diagramm, wenn keiner mitgegeben ist. */
const still = (count, step, at) => new Player(count, step, [1], at);

/** Ob die Auswahl unter den Diagrammen eingeklappt ist. Gilt für alle und bleibt gespeichert. */
let folded = false;
const folders = new Set();
AsyncStorage.getItem('diagramm').then((saved) => saved === 'zu' && fold(true)).catch(() => {});
function fold(on) {
  folded = on;
  folders.forEach((f) => f());
}
const onFold = (f) => {
  folders.add(f);
  return () => folders.delete(f);
};

const useClosed = () => useSyncExternalStore(onFold, () => folded, () => folded);

/** Zeile, die die Auswahl der Werte ein- und ausklappt */
function FoldRow() {
  const { C } = useTheme();
  const closed = useClosed();
  return (
    <Pressable
      accessibilityRole="button" accessibilityState={{ expanded: !closed }} style={styles.fold}
      onPress={() => {
        fold(!closed);
        AsyncStorage.setItem('diagramm', closed ? 'auf' : 'zu').catch(() => {});
      }}>
      <Text style={{ flex: 1, color: C.soft, fontSize: 13, fontWeight: '600' }}>{t('Werte im Diagramm')}</Text>
      <View style={{ transform: [{ rotate: closed ? '90deg' : '-90deg' }] }}><Icon name="next" color={C.soft} size={16} /></View>
    </Pressable>
  );
}

/** player = Stelle, die sich das Diagramm mit der Karte teilt, offset = um so viele Werte beginnt das Diagramm später. data = { speed in km/h, g, height, way } im Abstand step (Sekunden), height darf null sein. start ist die erste Stelle des Griffs, picked die Vorauswahl. ghosts = Vergleichskurven je Größe, mit pair gehören sie zu einer zweiten Fahrt. front = 0 oder 1 ist dann die hervorgehobene, darüber stehen ihre Werte und der Unterschied zur anderen. axis erlaubt die Strecke als untere Achse, byDistance beginnt damit. */
export function Charts({ data: raw, step, zero = 0, start = 0, ghosts, ghostName, pair, front = 0, picked = ['speed'], axis, byDistance, player: shared, offset = 0 }) {
  const { C, dark } = useTheme();
  const [width, setWidth] = useState(0);
  const [mixed, setMixed] = useState(picked);
  const count = raw.speed.length;
  const [own] = useState(() => still(count, step, Math.round(start)));
  const player = shared ?? own;
  const { at } = usePlayer(player);
  const inside = (i) => Math.max(0, Math.min(count - 1, Math.round(i)));
  const marker = inside(at - offset);
  const setMarker = (i) => player.seek(inside(i) + offset);
  const [marked, setMarked] = useState(null); // Differenzmarke
  const [byWay, setByWay] = useState(!!byDistance);
  const way = axis && byWay ? raw.way : null;
  const mark = marked === null ? null : Math.min(marked, count - 1);
  const data = useMemo(() => ({ ...raw, ...inPower(raw.obd), speed: raw.speed.map(toUnit) }), [raw, inKw()]);
  const extras = Object.keys(raw.obd ?? {});
  const kinds = [...Object.keys(KINDS).filter((key) => data[key]), ...extras];
  const kind = (key) => kindFor(key, extras);
  const closed = useClosed();
  /** Wert der zweiten Fahrt zur selben Zeit oder nach derselben Strecke. */
  const twin = (key, spot = marker) => {
    const list = pair && ghosts[key];
    if (!list) return null;
    const goal = way ? way[spot] : spot;
    const n = list.findIndex((p) => p[way ? 2 : 0] >= goal);
    return n < 0 || (n === 0 && list[0][way ? 2 : 0] > goal + 1) ? null : list[n][1];
  };
  const valueCell = (key) => {
    const { name, brief, digits, unit, color } = kind(key);
    const back = pair && front === 1; // Die zweite Fahrt steht vorn
    const [now, rest] = back ? [twin(key), data[key][marker]] : [data[key][marker], twin(key)];
    const before = mark === null ? null : back ? twin(key, mark) : data[key][mark];
    const both = now !== null && rest !== null;
    return cell(t(brief ?? name), now === null ? '–' : sign(now, digits), unit(), color[dark ? 1 : 0], now === null || before === null ? null : change(now - before, digits), kinds.length > 1 && mixed.includes(key), pair && (both ? change(now - rest, digits) : '–'), key === 'power');
  };
  const long = (count - 1) * step > LONG;

  const share = way ? (way[marker] - way[0]) / Math.max(1, way[count - 1] - way[0]) : marker / Math.max(1, count - 1);
  const onShare = (next) => {
    if (!way) return setMarker(Math.round(next * (count - 1)));
    const found = way.findIndex((m) => m >= way[0] + next * (way[count - 1] - way[0]));
    return setMarker(found < 0 ? count - 1 : found);
  };
  const time = (marker - zero) * step;
  // Die Zeile über den Werten zählt wie die untere Achse: in Sekunden oder in Metern
  const exact = step < 0.05 ? 2 : 1; // Nachkommastellen der Zeit, so fein wie die Kurve
  const place = way ? `${sign(way[marker], 0)} m` : `${timeText(time, long, long ? 1 : exact)}${long ? '' : ' s'}`;
  const [placeText, placeUnit] = way || !long ? place.split(' ') : [place];
  const apart = mark === null ? '' : way ? `${change(way[marker] - way[mark], 0)} m`
    : long ? `${marker < mark ? '−' : '+'}${timeText(Math.abs(marker - mark) * step, true, 1)}` : `${change((marker - mark) * step, exact)} s`;

  /** on = Die Größe steht gerade im Diagramm, dann liegt sie auf einer Fläche in ihrer Farbe. */
  const cell = (label, value, unit, color, difference, on, second, turns) => (
    <Pressable key={label} disabled={!turns} onPress={turnPower} accessible accessibilityLabel={`${label} ${value} ${unit}`} style={[styles.cell, on && { backgroundColor: `${color}${dark ? '33' : '1F'}` }]}>
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: 5 }}>
        {color && <View style={{ width: 8, height: 8, borderRadius: 4, backgroundColor: color }} />}
        <Text numberOfLines={1} adjustsFontSizeToFit minimumFontScale={0.8} style={{ flex: 1, fontSize: 12, color: on ? C.ink : C.soft }}>{label}</Text>
      </View>
      <Text numberOfLines={1} adjustsFontSizeToFit style={{ color: C.ink, fontSize: 17, fontWeight: '600', ...tabular }}>
        {value}<Text style={{ fontSize: 12, fontWeight: '400', color: C.soft }}> {unit}</Text>
      </Text>
      {second && <Text numberOfLines={1} style={{ color: C.soft, fontSize: 13, fontWeight: '500', ...tabular }}>Δ {second}</Text>}
      {difference && <Text numberOfLines={1} adjustsFontSizeToFit style={{ color: C.blue, fontSize: 13, fontWeight: '600', ...tabular }}>{difference}</Text>}
    </Pressable>
  );
  return (
    <View onLayout={(e) => setWidth(e.nativeEvent.layout.width)} style={{ marginTop: 14 }}>
      <View style={styles.moment}>
        <Text accessibilityLabel={`${t(way ? 'Strecke' : 'Zeitpunkt')} ${place}`} style={{ color: C.ink, fontSize: 20, fontWeight: '700', ...tabular }}>
          <Text style={{ fontSize: 15, fontWeight: '400', color: C.soft }}>{t('bei')} </Text>{placeText}{placeUnit && <Text style={{ fontSize: 15, fontWeight: '600' }}> {placeUnit}</Text>}
        </Text>
        <Text numberOfLines={1} style={{ flex: 1, color: C.blue, fontSize: 17, fontWeight: '600', ...tabular }}>
          {apart}
        </Text>
        <GlassView isInteractive style={[{ borderRadius: 18 }, !GLASS && { backgroundColor: C.inner }]}>
          <Pressable accessibilityRole="button" hitSlop={5} onPress={() => setMarked(mark === null ? marker : null)} style={styles.button}>
            <Text style={{ color: C.blue, fontSize: 15, fontWeight: '600' }}>{t(mark === null ? 'Differenz ab hier' : 'Marke entfernen')}</Text>
          </Pressable>
        </GlassView>
      </View>
      <Rule style={{ marginBottom: 12 }} />
      <View style={styles.values}>
        {Array.from({ length: Math.ceil(kinds.length / wide) }, (_, i) => kinds.slice(i * wide, (i + 1) * wide)).map((row) => (
          <View key={row[0]} style={styles.cells}>
            {row.map(valueCell)}
            {row.length < wide && <View style={{ flex: wide - row.length, marginLeft: 4 * (wide - row.length - 1) }} />}
          </View>
        ))}
      </View>
      {ghostName && mixed.includes('speed') && <Text style={{ color: C.soft, fontSize: 13, marginBottom: 12 }}>┄ {ghostName}</Text>}
      {width > 0 && (
        <Plot
          kind={kind} width={width} step={step} zero={zero} way={way} marker={marker} mark={mark} front={pair ? front : 0} here={(key) => (pair && front ? twin(key) : null)}
          series={mixed.filter((key) => data[key]).map((key) => ({ key, values: data[key], ghost: ghosts?.[key], own: pair && !!ghosts[key] }))} />
      )}
      {/* Der Griff sitzt genau unter dem Strich im Diagramm */}
      <Slider width={width} left={LEFT} right={RIGHT} share={share} onShare={onShare} onStep={(by) => setMarker(marker + Math.round((0.5 / step) * by) || marker + by)} text={place} />
      {axis && (
        <View style={styles.axis}>
          <View style={{ width: 190 }}><Switcher small names={[t('Zeit'), t('Strecke')]} at={byWay ? 1 : 0} onChange={(n) => setByWay(n === 1)} /></View>
        </View>
      )}
      {kinds.length > 1 && <Rule style={{ marginTop: 4 }} />}
      {kinds.length > 1 && <FoldRow />}
      {kinds.length > 1 && !closed && (
        <View style={styles.choice}>
          {kinds.map((key) => {
            const on = mixed.includes(key);
            const color = kind(key).color[dark ? 1 : 0];
            return (
              <Pressable
                key={key} hitSlop={{ top: 4, bottom: 4 }} accessibilityRole="checkbox" accessibilityLabel={t(kind(key).name)} accessibilityState={{ checked: on }}
                onPress={() => setMixed((list) => (on ? (list.length > 1 ? list.filter((k) => k !== key) : list) : [...list, key]))}
                style={[styles.pick, { backgroundColor: C.inner, borderColor: on ? color : 'transparent' }]}>
                <Text style={{ color: on ? color : C.soft, fontSize: 13, fontWeight: '600' }} numberOfLines={1} adjustsFontSizeToFit minimumFontScale={0.75}>{t(kind(key).brief ?? kind(key).name)}</Text>
              </Pressable>
            );
          })}
        </View>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  legend: { flexDirection: 'row', alignItems: 'center', gap: 8, minHeight: 34, paddingHorizontal: 12, borderRadius: 17 },
  values: { gap: 4, marginBottom: 12, marginHorizontal: -8 },
  cells: { flexDirection: 'row', gap: 4 },
  cell: { flex: 1, borderRadius: 12, borderCurve: 'continuous', paddingHorizontal: 8, paddingVertical: 5 },
  moment: { flexDirection: 'row', alignItems: 'center', gap: 10, minHeight: 44, marginBottom: 10 },
  strip: { height: 44, justifyContent: 'center' },
  track: { position: 'absolute', height: 4, borderRadius: 2 },
  knob: { position: 'absolute', width: KNOB, height: 24 },
  knobFill: { borderRadius: 12, backgroundColor: '#FFFFFF', shadowColor: '#000000', shadowOpacity: 0.22, shadowRadius: 4, shadowOffset: { width: 0, height: 1 } },
  axis: { flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 4, marginBottom: 6 },
  fold: { minHeight: 40, flexDirection: 'row', alignItems: 'center' },
  choice: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  button: { minHeight: 36, paddingHorizontal: 14, justifyContent: 'center' },
  pick: { flexGrow: 1, flexBasis: '30%', paddingHorizontal: 6, minHeight: 34, borderRadius: 17, borderWidth: 1.5, alignItems: 'center', justifyContent: 'center' },
});
