// Farben, Bausteine, Verlaufskurve und Live-Anzeige
import { useEffect, useState } from 'react';
import { AppState, Pressable, StyleSheet, Text, View, useColorScheme } from 'react-native';
import Svg, { Circle, Line, Path, Polyline, Text as SvgText } from 'react-native-svg';
import { curveMarks, sec } from './laeufe';

const LIGHT = {
  ground: '#F2F2F7', card: '#FFFFFF', bar: '#FBFBFD', line: '#E3E3E8', ink: '#111113', soft: '#66666B',
  blue: '#0060DF', button: '#0060DF', good: '#1B7A35', bad: '#C4281C', ghost: '#A9A9B0', off: '#C9C9D0',
};
const DARK = {
  ground: '#000000', card: '#1C1C1E', bar: '#111113', line: '#38383C', ink: '#FFFFFF', soft: '#A5A5AD',
  blue: '#4C9BFF', button: '#0060DF', good: '#32D76B', bad: '#FF6961', ghost: '#77777F', off: '#48484C',
};
export const tabular = { fontVariant: ['tabular-nums'] };
export const gText = (v) => sec(Math.abs(v));

const makeStyles = (C) => StyleSheet.create({
  title: { color: C.ink, fontSize: 34, fontWeight: '700', letterSpacing: -0.6 },
  heading: { color: C.ink, fontSize: 20, fontWeight: '700', paddingHorizontal: 4, marginTop: 10 },
  card: { backgroundColor: C.card, borderRadius: 24, paddingHorizontal: 20, paddingVertical: 18 },
  list: { backgroundColor: C.card, borderRadius: 24, paddingHorizontal: 20, paddingVertical: 2 },
  row: { minHeight: 52, flexDirection: 'row', alignItems: 'center', gap: 10 },
  divider: { borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: C.line },
  strong: { color: C.ink, fontSize: 17, fontWeight: '600' },
  text: { color: C.ink, fontSize: 17 },
  soft: { color: C.soft, fontSize: 15 },
  number: { color: C.ink, fontSize: 20, fontWeight: '600', ...tabular },
  link: { color: C.blue, fontSize: 17 },
});
const THEMES = { light: { C: LIGHT, s: makeStyles(LIGHT) }, dark: { C: DARK, s: makeStyles(DARK) } };
/** Farben und Stile passend zu Hell oder Dunkel am iPhone. */
export const useTheme = () => THEMES[useColorScheme() === 'dark' ? 'dark' : 'light'];

const ICONS = {
  measure: 'M5 20a10 10 0 1 1 16 0M13 14l4-5',
  runs: 'M9 7h12M9 13h12M9 19h12M4.5 7h.01M4.5 13h.01M4.5 19h.01',
  settings: 'M4 8h9M19 8h3M4 18h3M13 18h9M13.4 8a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0-5.2 0M7.4 18a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0-5.2 0',
  down: 'M7 10.5l6 6 6-6',
  next: 'M10 7l6 6-6 6',
  remove: 'M8 8l10 10M18 8L8 18',
};
export function Icon({ name, color, size = 26 }) {
  return (
    <Svg width={size} height={size} viewBox="0 0 26 26">
      <Path d={ICONS[name]} fill="none" stroke={color} strokeWidth={2.2} strokeLinecap="round" strokeLinejoin="round" />
    </Svg>
  );
}

/** Antippbare Zeile in einer Karte. */
export function LinkRow({ label, onPress, first, danger }) {
  const { C, s } = useTheme();
  return (
    <Pressable
      accessibilityRole="button" onPress={onPress}
      style={({ pressed }) => [s.row, !first && s.divider, pressed && { opacity: 0.5 }]}>
      <Text style={[s.link, danger && { color: C.bad }]}>{label}</Text>
    </Pressable>
  );
}

export function Curve({ run, runs, cfg, height = 160 }) {
  const { C } = useTheme();
  const [width, setWidth] = useState(0);
  const curve = run?.curve ?? [];
  const max = Math.max(110, curve.reduce((a, b) => Math.max(a, b), 0) * 1.08);
  const left = 34;
  const bottom = height - 8;
  const y = (v) => bottom - ((bottom - 8) * v) / max;
  const x = (i) => left + ((width - left - 6) * i) / Math.max(1, curve.length - 1);
  const marks = (max > 160 ? [0, 100, 200, 300] : [0, 50, 100, 150]).filter((m) => m <= max);
  const { dots, ghost, shift } = run ? curveMarks(run, runs, cfg) : { dots: [], ghost: [], shift: 0 };
  const line = (points, color, w, dash) => (
    <Polyline
      points={points} fill="none" stroke={color} strokeWidth={w} strokeLinecap="round" strokeLinejoin="round"
      strokeDasharray={dash} />
  );
  const ghostPoints = ghost.map((v, i) => [i + shift, v])
    .filter(([i, v]) => i >= 0 && i <= curve.length - 1 && v <= max).map(([i, v]) => `${x(i)},${y(v)}`);
  return (
    <View
      accessible onLayout={(e) => setWidth(e.nativeEvent.layout.width)} style={{ height, marginTop: 10 }}
      accessibilityLabel={run ? `Geschwindigkeitsverlauf, Spitze ${Math.floor(Math.max(...curve))} km/h` : 'Noch kein Verlauf'}>
      {width > 0 && (
        <Svg width={width} height={height}>
          {marks.map((m) => (
            <Line key={`l${m}`} x1={left} x2={width} y1={y(m)} y2={y(m)} stroke={C.line} strokeWidth={1} />
          ))}
          {marks.map((m) => (
            <SvgText key={`t${m}`} x={0} y={y(m) + 4.5} fill={C.soft} fontSize={13}>{m}</SvgText>
          ))}
          {ghostPoints.length > 1 && line(ghostPoints.join(' '), C.ghost, 2, '4 5')}
          {curve.length > 1 && line(curve.map((v, i) => `${x(i)},${y(v)}`).join(' '), C.blue, 4)}
          {dots.map((at) => {
            const i = Math.min(Math.floor(at), curve.length - 2);
            return (
              <Circle
                key={at} cx={x(at)} cy={y(curve[i] + (curve[i + 1] - curve[i]) * (at - i))} r={5.5}
                fill={C.card} stroke={C.blue} strokeWidth={3.5} />
            );
          })}
        </Svg>
      )}
    </View>
  );
}

const RANGE = 1.2; // äußerer Ring in g

/** Tempo und G-Kreis. Oben ist Gas, unten Bremse. */
export function LiveView({ tracker }) {
  const { C, s } = useTheme();
  const [live, setLive] = useState(() => tracker.current());
  useEffect(() => {
    const id = setInterval(() => {
      if (AppState.currentState === 'active') setLive(tracker.current());
    }, 100);
    return () => clearInterval(id);
  }, [tracker]);

  const total = Math.hypot(live.forward, live.right);
  const scale = (60 / RANGE) * (total > RANGE ? RANGE / total : 1);
  const px = 64 + live.right * scale;
  const py = 64 - live.forward * scale;
  const peak = (label, value) => (
    <View style={{ flex: 1 }}>
      <Text style={s.soft}>{label}</Text>
      <Text style={s.number}>{gText(value)} g</Text>
    </View>
  );
  return (
    <View style={[s.card, { gap: 12 }]}>
      <View style={{ flexDirection: 'row', alignItems: 'center' }} accessible accessibilityLabel={`Tempo ${Math.round(live.kmh)} km/h`}>
        <View style={{ flex: 1 }}>
          <Text
            style={{ color: C.ink, fontSize: 72, fontWeight: '700', letterSpacing: -2, ...tabular }} numberOfLines={1}
            adjustsFontSizeToFit maxFontSizeMultiplier={1.1}>
            {Math.round(live.kmh)}
          </Text>
          <Text style={s.soft}>km/h{live.aligned ? `   ${gText(total)} g` : ''}</Text>
        </View>
        <Svg width={128} height={128}>
          {[60, 60 / RANGE, 30 / RANGE].map((r) => (
            <Circle key={r} cx={64} cy={64} r={r} fill="none" stroke={C.line} strokeWidth={1.5} />
          ))}
          <Line x1={4} x2={124} y1={64} y2={64} stroke={C.line} strokeWidth={1.5} />
          <Line x1={64} x2={64} y1={4} y2={124} stroke={C.line} strokeWidth={1.5} />
          {live.aligned && <Line x1={64} y1={64} x2={px} y2={py} stroke={C.blue} strokeWidth={4} strokeLinecap="round" />}
          {live.aligned && <Circle cx={px} cy={py} r={8} fill={C.blue} />}
        </Svg>
      </View>
      {live.aligned ? (
        <View style={{ flexDirection: 'row' }}>
          {peak('Max. Gas', live.peakForward)}
          {peak('Max. Bremse', live.peakBrake)}
          {peak('Max. Kurve', live.peakSide)}
        </View>
      ) : (
        <Text style={s.soft}>Einmal geradeaus beschleunigen, dann erscheinen die G-Kräfte</Text>
      )}
      {live.aligned && (
        <Pressable accessibilityRole="button" onPress={() => tracker.resetPeaks()} style={{ minHeight: 44, justifyContent: 'center' }}>
          <Text style={[s.link, { fontSize: 16 }]}>Spitzenwerte zurücksetzen</Text>
        </Pressable>
      )}
    </View>
  );
}
