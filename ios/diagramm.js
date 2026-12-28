// Diagramme in den Laufdetails: eine Seite je Größe zum Durchwischen, zuletzt eine mit freier Auswahl.
// Darunter der Griff auf der Zeitachse. Er liegt außerhalb der Diagramme, damit Ziehen und Wischen sich nicht stören.
import { useMemo, useRef, useState } from 'react';
import { PanResponder, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import Svg, { Circle, Line, Polyline, Text as SvgText } from 'react-native-svg';
import { tabular, useTheme } from './anzeige';
import { toUnit, unitName } from './einheit';
import { curveMarks, headlineSpan } from './laeufe';
import { CURVE_STEP } from './messung';
import { VALUES } from './obd';
import { decimal, t, unitText } from './sprache';
import { channels } from './verlauf';

const LEFT = 36;
const RIGHT = 36;
const TOP = 10;
const BOTTOM = 24;
const HEIGHT = 210;
const LONG = 120; // s, ab hier stehen Minuten an der Achse

const KINDS = {
  speed: { name: 'Tempo', unit: () => unitName(), digits: 0, color: ['#0060DF', '#4C9BFF'], least: [0, 50] },
  g: { name: 'g-Kraft', unit: () => 'g', digits: 2, color: ['#B35A00', '#FF9F0A'], least: [0, 0.5] },
  height: { name: 'Höhe', unit: () => 'm', digits: 1, color: ['#1B7A35', '#32D76B'], least: [-2, 2] },
  way: { name: 'Strecke', unit: () => 'm', digits: 0, color: ['#7A3FC2', '#B98CFF'], least: [0, 20] },
};

// Farben der Fahrzeugdaten, der Reihe nach
const OBD_COLORS = [['#C4281C', '#FF7A70'], ['#00707A', '#4FD5E0'], ['#A3195B', '#FF7DB4'], ['#5B5F00', '#D3D84A'], ['#3D4F9E', '#A9B6FF'], ['#6B4A2B', '#D9AE84']];
const kindFor = (key, keys) => KINDS[key] ?? {
  ...VALUES[key], unit: () => unitText(VALUES[key].unit), color: OBD_COLORS[Math.max(0, keys.indexOf(key)) % OBD_COLORS.length],
};

/** Runde Teilung für eine Achse mit etwa vier Strichen. */
function scaleOf(values, [low, high]) {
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

const sign = (v, digits) => decimal(Math.abs(v) < 0.5 * 10 ** -digits ? 0 : v, digits).replace('-', '−');

/** Kurze Zeiten in Sekunden, lange als Minuten:Sekunden. */
function timeText(seconds, long, digits) {
  if (!long) return sign(seconds, digits);
  const whole = Math.round(seconds);
  return `${Math.floor(whole / 60)}:${String(whole % 60).padStart(2, '0')}`;
}

/** series = [{ key, values, ghost }]. Die erste Größe steht an der linken Achse, die zweite an der rechten. */
function Plot({ series, width, zero, step, marker, kind }) {
  const { C, dark } = useTheme();
  const count = series[0]?.values.length ?? 0;
  const x = (i) => LEFT + ((width - LEFT - RIGHT) * i) / Math.max(1, count - 1);
  const bottom = HEIGHT - BOTTOM;
  const drawn = series.map((s) => {
    const scale = scaleOf(s.values, kind(s.key).least);
    return { ...s, scale, color: kind(s.key).color[dark ? 1 : 0], y: (v) => bottom - ((bottom - TOP) * (v - scale.min)) / (scale.max - scale.min) };
  });
  const [first, second] = drawn;
  const seconds = (count - 1) * step;
  const every = [0.5, 1, 2, 5, 10, 20, 30, 60, 120, 300, 600, 1200, 1800].find((s) => seconds / s <= 6) ?? 3600;
  const ticks = [];
  for (let s = Math.ceil((-zero * step) / every) * every; s <= seconds - zero * step + 1e-6; s += every) ticks.push(s);
  return (
    <Svg width={width} height={HEIGHT}>
      {first?.scale.marks.map((m) => (
        <Line key={m} x1={LEFT} x2={width - RIGHT} y1={first.y(m)} y2={first.y(m)} stroke={C.line} strokeWidth={1} />
      ))}
      {first?.scale.marks.map((m) => (
        <SvgText key={m} x={LEFT - 6} y={first.y(m) + 4} fill={drawn.length > 1 ? first.color : C.soft} fontSize={12} textAnchor="end">{sign(m, first.scale.digits)}</SvgText>
      ))}
      {second?.scale.marks.map((m) => (
        <SvgText key={m} x={width - RIGHT + 6} y={second.y(m) + 4} fill={second.color} fontSize={12}>{sign(m, second.scale.digits)}</SvgText>
      ))}
      {ticks.map((s) => (
        <SvgText key={s} x={x(s / step + zero)} y={HEIGHT - 4} fill={C.soft} fontSize={12} textAnchor="middle">{timeText(s, seconds > LONG, every < 1 ? 1 : 0)}</SvgText>
      ))}
      {drawn.map(({ key, ghost, y, scale }) => ghost?.length > 1 && (
        <Polyline
          key={`g${key}`} points={ghost.filter(([i, v]) => i >= 0 && i <= count - 1 && v <= scale.max).map(([i, v]) => `${x(i)},${y(v)}`).join(' ')}
          fill="none" stroke={C.ghost} strokeWidth={2} strokeDasharray="4 5" />
      ))}
      {drawn.map(({ key, values, y, color }) => (
        <Polyline
          key={key} points={values.map((v, i) => `${x(i)},${y(v)}`).join(' ')} fill="none" stroke={color} strokeWidth={3} strokeLinejoin="round"
          strokeLinecap="round" />
      ))}
      <Line x1={x(marker)} x2={x(marker)} y1={TOP} y2={bottom} stroke={C.ink} strokeWidth={1.5} />
      {drawn.map(({ key, values, y, color }) => (
        <Circle key={key} cx={x(marker)} cy={y(values[marker])} r={5.5} fill={C.card} stroke={color} strokeWidth={3} />
      ))}
    </Svg>
  );
}

/** Diagramme zu einem Lauf, ab dem Beginn des Abschnitts gezählt, gestrichelt der bisher beste Lauf. */
export function RunCharts({ run, runs, cfg }) {
  const [zero, finish] = headlineSpan(run, cfg);
  const data = useMemo(() => channels(run, zero), [run, zero]);
  const { ghost, shift } = curveMarks(run, runs, cfg);
  return <Charts data={data} step={CURVE_STEP} zero={zero} start={finish} ghost={ghost.map((v, i) => [i + shift, toUnit(v)])} />;
}

/** data = { speed in km/h, g, height, way } im Abstand step (Sekunden), height darf null sein. start ist die erste Stelle des Griffs. */
export function Charts({ data: raw, step, zero = 0, start = 0, ghost }) {
  const { C, s, dark } = useTheme();
  const [width, setWidth] = useState(0);
  const [page, setPage] = useState(0);
  const [mixed, setMixed] = useState(['speed', 'g']);
  const count = raw.speed.length;
  const [marker, setMarker] = useState(() => Math.min(count - 1, Math.round(start)));
  const pager = useRef(null);
  const data = useMemo(() => ({ ...raw, ...raw.obd, speed: raw.speed.map(toUnit) }), [raw]);
  const extras = Object.keys(raw.obd ?? {});
  const wide = extras.length === 4 ? 4 : 3; // Werte pro Zeile
  const kinds = [...Object.keys(KINDS).filter((key) => data[key]), ...extras];
  const kind = (key) => kindFor(key, extras);
  const valueCell = (key) => cell(t(kind(key).name), sign(data[key][marker], kind(key).digits), kind(key).unit(), kind(key).color[dark ? 1 : 0], key === 'speed' || key === 'rpm' ? 1.35 : 1);
  const single = (key) => ({ key, values: data[key], ghost: key === 'speed' ? ghost : null });
  const long = (count - 1) * step > LONG;

  // Der Griff sitzt genau unter dem Strich im Diagramm
  const place = useRef({});
  place.current = { width, count };
  const drag = useMemo(() => {
    const move = (e) => {
      const { width: w, count: n } = place.current;
      const share = (e.nativeEvent.pageX - place.current.left - LEFT) / (w - LEFT - RIGHT);
      setMarker(Math.max(0, Math.min(n - 1, Math.round(share * (n - 1)))));
    };
    return PanResponder.create({
      onStartShouldSetPanResponder: () => true,
      onMoveShouldSetPanResponder: () => true,
      onPanResponderTerminationRequest: () => false,
      onPanResponderGrant: (e) => {
        place.current.left = e.nativeEvent.pageX - e.nativeEvent.locationX;
        left.current = place.current.left;
        move(e);
      },
      onPanResponderMove: (e) => {
        place.current.left = left.current;
        move(e);
      },
    });
  }, []);
  const left = useRef(0);
  const knob = LEFT + ((width - LEFT - RIGHT) * marker) / Math.max(1, count - 1);
  const time = (marker - zero) * step;
  const nudge = (by) => setMarker((m) => Math.max(0, Math.min(count - 1, m + by)));

  const cell = (label, value, unit, color, share = 1) => (
    <View key={label} style={{ flex: share }}>
      <Text numberOfLines={1} style={{ fontSize: 12, color: color ?? C.soft }}>{label}</Text>
      <Text numberOfLines={1} adjustsFontSizeToFit style={{ color: C.ink, fontSize: 17, fontWeight: '600', ...tabular }}>
        {value}<Text style={{ fontSize: 12, fontWeight: '400', color: C.soft }}> {unit}</Text>
      </Text>
    </View>
  );
  const isMix = page === kinds.length;
  return (
    <View onLayout={(e) => setWidth(e.nativeEvent.layout.width)} style={{ marginTop: 14 }}>
      <View style={styles.cells}>
        {cell(t('Zeit'), timeText(time, long, 1), long ? '' : 's', null, 0.85)}
        {kinds.filter((key) => KINDS[key]).map(valueCell)}
      </View>
      {[0, wide].map((from) => extras.length > from && (
        <View key={from} style={styles.cells}>
          {extras.slice(from, from + wide).map(valueCell)}
          {from > 0 && extras.length < from + wide && <View style={{ flex: from + wide - extras.length }} />}
        </View>
      ))}
      <View style={styles.head}>
        <Text accessibilityRole="header" style={s.strong}>{isMix ? t('Eigene Auswahl') : t(kind(kinds[page]).name)}</Text>
        <View style={{ flexDirection: 'row', gap: 6 }}>
          {[...kinds, 'mix'].map((key, i) => (
            <Pressable
              key={key} accessibilityRole="button" accessibilityLabel={key === 'mix' ? t('Eigene Auswahl') : t(kind(key).name)} hitSlop={{ top: 14, bottom: 14, left: 3, right: 3 }}
              onPress={() => {
                setPage(i);
                pager.current?.scrollTo({ x: i * width, animated: true });
              }}>
              <View style={[styles.dot, { backgroundColor: i === page ? C.blue : C.line }]} />
            </Pressable>
          ))}
        </View>
      </View>
      {width > 0 && (
        <ScrollView
          ref={pager} horizontal pagingEnabled showsHorizontalScrollIndicator={false} scrollEventThrottle={32}
          onScroll={(e) => setPage(Math.max(0, Math.min(kinds.length, Math.round(e.nativeEvent.contentOffset.x / width))))}>
          {kinds.map((key) => <Plot key={key} kind={kind} series={[single(key)]} width={width} step={step} zero={zero} marker={marker} />)}
          <Plot kind={kind} series={kinds.filter((key) => mixed.includes(key)).map((key) => ({ key, values: data[key] }))} width={width} step={step} zero={zero} marker={marker} />
        </ScrollView>
      )}
      <View
        {...drag.panHandlers} style={styles.strip} accessible accessibilityRole="adjustable" accessibilityLabel={t('Zeitpunkt')}
        accessibilityValue={{ text: `${timeText(time, long, 1)} s` }} accessibilityActions={[{ name: 'increment' }, { name: 'decrement' }]}
        onAccessibilityAction={(e) => nudge(e.nativeEvent.actionName === 'increment' ? 5 : -5)}>
        <View pointerEvents="none" style={[styles.track, { backgroundColor: C.line }]} />
        <View pointerEvents="none" style={[styles.knob, { left: knob - 14, backgroundColor: C.button }]} />
      </View>
      {isMix && (
        <View style={styles.choice}>
          {kinds.map((key) => {
            const on = mixed.includes(key);
            const color = kind(key).color[dark ? 1 : 0];
            return (
              <Pressable
                key={key} accessibilityRole="checkbox" accessibilityState={{ checked: on }}
                onPress={() => setMixed((list) => (on ? (list.length > 1 ? list.filter((k) => k !== key) : list) : [...list, key]))}
                style={[styles.pick, { backgroundColor: C.ground, borderColor: on ? color : 'transparent' }]}>
                <Text style={{ color: on ? color : C.soft, fontSize: 14, fontWeight: '600' }} numberOfLines={1}>{t(kind(key).name)}</Text>
              </Pressable>
            );
          })}
        </View>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  cells: { flexDirection: 'row', gap: 6, marginBottom: 14 },
  head: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', marginBottom: 6 },
  dot: { width: 8, height: 8, borderRadius: 4 },
  strip: { height: 44, justifyContent: 'center' },
  track: { position: 'absolute', left: LEFT, right: RIGHT, height: 4, borderRadius: 2 },
  knob: { position: 'absolute', width: 28, height: 28, borderRadius: 14 },
  choice: { flexDirection: 'row', flexWrap: 'wrap', gap: 6, marginTop: 6 },
  pick: { flexGrow: 1, flexBasis: '22%', paddingHorizontal: 6, minHeight: 44, borderRadius: 22, borderWidth: 2, alignItems: 'center', justifyContent: 'center' },
});
