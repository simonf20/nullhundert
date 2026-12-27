// Farben, Verlaufskurve und Live-Anzeige
import { useEffect, useState } from 'react';
import { AppState, StyleSheet, Text, View, useWindowDimensions } from 'react-native';
import Svg, { Circle, Line, Polyline, Text as SvgText } from 'react-native-svg';
import { curveMarks, sec } from './laeufe';

export const C = {
  ground: '#111A3A', panel: '#1B2750', line: '#33427A', ink: '#F6F2EA', soft: '#AEB9DC', coral: '#FF7A59',
};
export const tabular = { fontVariant: ['tabular-nums'] };
export const gText = (v) => sec(Math.abs(v));

export function Curve({ run, runs, cfg }) {
  const width = useWindowDimensions().width - 48;
  const height = 200;
  const curve = run?.curve ?? [];
  const max = Math.max(110, curve.reduce((a, b) => Math.max(a, b), 0) * 1.08);
  const left = 34;
  const bottom = height - 10;
  const y = (v) => bottom - ((bottom - 8) * v) / max;
  const x = (i) => left + ((width - left - 6) * i) / Math.max(1, curve.length - 1);
  const marks = (max > 160 ? [0, 100, 200, 300] : [0, 50, 100, 150]).filter((m) => m <= max);
  const { dots, ghost, shift } = run ? curveMarks(run, runs, cfg) : { dots: [], ghost: [], shift: 0 };
  const line = (points, color, w) => (
    <Polyline points={points} fill="none" stroke={color} strokeWidth={w} strokeLinecap="round" strokeLinejoin="round" />
  );
  const ghostPoints = ghost.map((v, i) => [i + shift, v])
    .filter(([i, v]) => i >= 0 && i <= curve.length - 1 && v <= max).map(([i, v]) => `${x(i)},${y(v)}`);
  return (
    <View
      accessible style={{ marginTop: 8 }}
      accessibilityLabel={run ? `Geschwindigkeitsverlauf, Spitze ${Math.floor(Math.max(...curve))} km/h` : 'Noch kein Verlauf'}>
      <Svg width={width} height={height}>
        {marks.map((m) => (
          <Line key={`l${m}`} x1={left} x2={width} y1={y(m)} y2={y(m)} stroke={C.line} strokeWidth={1} />
        ))}
        {marks.map((m) => (
          <SvgText key={`t${m}`} x={0} y={y(m) + 4.5} fill={C.soft} fontSize={13}>{m}</SvgText>
        ))}
        {ghostPoints.length > 1 && line(ghostPoints.join(' '), '#6C7BB4', 2)}
        {curve.length > 1 && line(curve.map((v, i) => `${x(i)},${y(v)}`).join(' '), C.coral, 4)}
        {dots.map((at) => {
          const i = Math.min(Math.floor(at), curve.length - 2);
          return <Circle key={at} cx={x(at)} cy={y(curve[i] + (curve[i + 1] - curve[i]) * (at - i))} r={5} fill={C.ink} />;
        })}
      </Svg>
    </View>
  );
}

const RANGE = 1.2; // äußerer Ring in g

/** Tempo und G-Kreis. Oben ist Gas, unten Bremse. */
export function LiveView({ tracker }) {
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
  return (
    <View style={{ marginTop: 16 }}>
      <View style={styles.liveRow} accessible accessibilityLabel={`Tempo ${Math.round(live.kmh)} km/h`}>
        <View style={{ flex: 1 }}>
          <Text style={styles.liveSpeed} numberOfLines={1} adjustsFontSizeToFit maxFontSizeMultiplier={1.1}>
            {Math.round(live.kmh)}
          </Text>
          <Text style={styles.soft}>km/h{live.aligned ? `   ${gText(total)} g` : ''}</Text>
        </View>
        <Svg width={128} height={128}>
          {[60, 60 / RANGE, 30 / RANGE].map((r) => (
            <Circle key={r} cx={64} cy={64} r={r} fill="none" stroke={C.line} strokeWidth={1.5} />
          ))}
          <Line x1={4} x2={124} y1={64} y2={64} stroke={C.line} strokeWidth={1.5} />
          <Line x1={64} x2={64} y1={4} y2={124} stroke={C.line} strokeWidth={1.5} />
          {live.aligned && <Line x1={64} y1={64} x2={px} y2={py} stroke={C.coral} strokeWidth={4} strokeLinecap="round" />}
          {live.aligned && <Circle cx={px} cy={py} r={8} fill={C.coral} />}
        </Svg>
      </View>
      <Text style={styles.soft}>
        {live.aligned
          ? `Spitze: Gas ${gText(live.peakForward)} g, Bremse ${gText(live.peakBrake)} g, Kurve ${gText(live.peakSide)} g`
          : 'Einmal geradeaus beschleunigen, dann erscheinen die G-Kräfte'}
      </Text>
    </View>
  );
}

const styles = StyleSheet.create({
  liveRow: { flexDirection: 'row', alignItems: 'center', marginBottom: 8 },
  liveSpeed: { color: C.ink, fontSize: 72, fontWeight: '600', ...tabular },
  soft: { color: C.soft, fontSize: 15 },
});
