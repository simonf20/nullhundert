// Zeigt auf jeder Seite, dass gemessen wird. Welche Anzeige, steht in den Einstellungen.
// Die Farbe sagt bei allen dasselbe: rot außerhalb des Messbereichs, orange darin, grün mit erreichtem Ziel.
import { useEffect, useRef, useState } from 'react';
import { AccessibilityInfo, Animated, AppState, Easing, Platform, StyleSheet, View } from 'react-native';
import { SafeAreaProvider, useSafeAreaInsets } from 'react-native-safe-area-context';
import Svg, { Defs, LinearGradient, Path, Rect, Stop } from 'react-native-svg';
import { BAND, GLASS, useTheme } from './anzeige';
import { displayRadius, halfLength, halfPath } from './rand';
import { t } from './sprache';

export const SIGNALS = [
  ['glow', 'Leuchtrand'], ['line', 'Pulsierende Linie'], ['sweep', 'Lauflicht'], ['speed', 'Geschwindigkeitslinie'], ['middle', 'Geschwindigkeitslinie aus der Mitte'], ['leds', 'Schaltblitz'],
  ['grow', 'Wachsender Rand'], ['sides', 'Seitenbalken'], ['haze', 'Farbverlauf'], ['off', 'Keine'],
];

export const PREVIEW = 5000; // ms
const NATIVE = Platform.OS !== 'web';

/** Läuft endlos von 0 bis 1. Mit „Bewegung reduzieren“ steht der Wert still auf rest. back = true pendelt hin und zurück. */
function useLoop(duration, { back = false, rest = 1 } = {}) {
  const value = useRef(new Animated.Value(rest)).current;
  useEffect(() => {
    let loop = null;
    let closed = false;
    AccessibilityInfo.isReduceMotionEnabled().catch(() => false).then((still) => {
      if (closed || still) return;
      value.setValue(0);
      const go = (toValue) => Animated.timing(value, {
        toValue, duration, easing: back ? Easing.inOut(Easing.quad) : Easing.linear, useNativeDriver: NATIVE,
      });
      loop = Animated.loop(back ? Animated.sequence([go(1), go(0)]) : go(1));
      loop.start();
    });
    return () => {
      closed = true;
      loop?.stop();
    };
  }, [value]);
  return value;
}

/** Farbe und Füllstand (0 bis 1, voll beim Ziel). Eine Probe spielt alle drei Farben einmal durch. */
function useSignal({ live, goal, preview }) {
  const { C } = useTheme();
  const [begin] = useState(Date.now);
  const read = () => {
    if (preview) {
      const part = Math.min(1, (Date.now() - begin) / PREVIEW);
      return { zone: part < 0.3 ? 'out' : part < 0.7 ? 'in' : 'done', share: Math.min(1, part / 0.7) };
    }
    const { kmh, zone, meters } = live.current();
    // Beim Bremsen schrumpft er mit dem Tempo
    return { zone, share: zone === 'done' ? 1 : Math.min(1, goal.meters ? (meters ?? 0) / goal.meters : kmh / (goal.brakes ? goal.from : goal.to)) };
  };
  const [now, setNow] = useState(read);
  const latest = useRef(read);
  latest.current = read;
  useEffect(() => {
    const id = setInterval(() => AppState.currentState === 'active' && setNow(latest.current()), 100);
    return () => clearInterval(id);
  }, []);
  return { color: { out: C.record, in: C.within, done: C.reached }[now.zone], share: now.share, done: now.zone === 'done' };
}

function Line({ color }) {
  const pulse = useLoop(800, { back: true });
  return (
    <Animated.View
      style={[styles.line, {
        backgroundColor: color, opacity: pulse.interpolate({ inputRange: [0, 1], outputRange: [0.3, 1] }),
        transform: [{ scaleX: pulse.interpolate({ inputRange: [0, 1], outputRange: [0.55, 1] }) }],
      }]} />
  );
}

/** Ein Licht mit Schweif wandert von links nach rechts. */
function Sweep({ width, color }) {
  const way = useLoop(1500, { rest: 0.5 });
  const tail = width * 0.5;
  return (
    <View style={[styles.line, { backgroundColor: `${color}2E`, overflow: 'hidden' }]}>
      <Animated.View style={{ flexDirection: 'row', width: tail, height: 4, transform: [{ translateX: way.interpolate({ inputRange: [0, 1], outputRange: [-tail, width] }) }] }}>
        {Array.from({ length: 24 }, (_, i) => <View key={i} style={{ flex: 1, backgroundColor: color, opacity: ((i + 1) / 24) ** 2 }} />)}
      </Animated.View>
    </View>
  );
}

/** Gleitet zum neuen Füllstand, statt zu springen. */
function useSmooth(share, native) {
  const shown = useRef(new Animated.Value(0)).current;
  useEffect(() => {
    Animated.timing(shown, { toValue: share, duration: 140, easing: Easing.linear, useNativeDriver: native }).start();
  }, [share]);
  return shown;
}

/** Wächst mit dem Tempo, voll beim Ziel. */
function SpeedLine({ width, color, share }) {
  const shown = useSmooth(share, NATIVE);
  return (
    <View style={[styles.line, { backgroundColor: `${color}2E`, overflow: 'hidden' }]}>
      <Animated.View
        style={{ width, height: 4, borderRadius: 2, backgroundColor: color, transform: [{ translateX: shown.interpolate({ inputRange: [0, 1], outputRange: [8 - width, 0] }) }] }} />
    </View>
  );
}

/** Wächst mit dem Tempo von der Mitte nach außen. */
function MiddleLine({ color, share }) {
  const shown = useSmooth(share, NATIVE);
  return (
    <View style={[styles.line, { backgroundColor: `${color}2E`, overflow: 'hidden' }]}>
      <Animated.View style={{ height: 4, backgroundColor: color, transform: [{ scaleX: shown.interpolate({ inputRange: [0, 1], outputRange: [0.02, 1] }) }] }} />
    </View>
  );
}

const LEDS = 6; // je Seite

/** Leuchten wie im Rennlenkrad: gehen von außen nach innen an und blinken beim Ziel. */
function Leds({ color, share, done }) {
  const blink = useLoop(140, { back: true });
  const lit = Math.round(share * LEDS);
  return (
    <Animated.View style={[styles.leds, done && { opacity: blink.interpolate({ inputRange: [0, 1], outputRange: [0.15, 1] }) }]}>
      {Array.from({ length: 2 * LEDS }, (_, i) => (
        <View key={i} style={[styles.led, { backgroundColor: color, opacity: Math.min(i, 2 * LEDS - 1 - i) < lit ? 1 : 0.18 }]} />
      ))}
    </Animated.View>
  );
}

const LINES = { line: Line, sweep: Sweep, speed: SpeedLine, middle: MiddleLine, leds: Leds };

function Below({ signal }) {
  // In einem eigenen Provider schließt der obere Rand die Titelleiste ein
  const { top } = useSafeAreaInsets();
  const { C } = useTheme();
  const [width, setWidth] = useState(0);
  const state = useSignal(signal);
  const Shown = LINES[signal.kind];
  return (
    <View
      style={[styles.band, { marginTop: top, backgroundColor: GLASS ? 'transparent' : C.ground }]} onLayout={(e) => setWidth(e.nativeEvent.layout.width)}
      accessible accessibilityLabel={t('Messung ist an')}>
      {width > 0 && <Shown width={width} {...state} />}
    </View>
  );
}

/** Linie oder Leuchten im Streifen unter der Titelleiste. signal = { kind, live, goal, preview } */
export function SignalLine({ signal }) {
  if (!signal || !LINES[signal.kind]) return null;
  return <SafeAreaProvider pointerEvents="none" style={StyleSheet.absoluteFill}><Below key={signal.kind} signal={signal} /></SafeAreaProvider>;
}

/** Anzeigen über dem ganzen Bildschirm, Berührungen gehen hindurch. */
export function SignalFrame({ signal }) {
  const Shown = { glow: Glow, grow: Grow, sides: Sides, haze: Haze }[signal?.kind];
  return Shown ? <Shown signal={signal} /> : null;
}

/** Balken links und rechts, die mit dem Tempo steigen. */
function Sides({ signal }) {
  const { color, share } = useSignal(signal);
  const [height, setHeight] = useState(0);
  const shown = useSmooth(share, NATIVE);
  const long = height * 0.76; // die runden Ecken bleiben frei
  const y = shown.interpolate({ inputRange: [0, 1], outputRange: [long * 0.97, 0] });
  return (
    <View
      pointerEvents="none" style={[StyleSheet.absoluteFill, { zIndex: 10 }]} onLayout={(e) => setHeight(e.nativeEvent.layout.height)}
      accessible accessibilityLabel={t('Messung ist an')}>
      {[{ left: 0 }, { right: 0 }].map((edge, i) => (
        <View key={i} style={[styles.side, edge, { top: height * 0.12, height: long, backgroundColor: `${color}2E` }]}>
          <Animated.View style={{ height: long, borderRadius: 3, backgroundColor: color, transform: [{ translateY: y }] }} />
        </View>
      ))}
    </View>
  );
}

/** Weicher Schein in der Farbe des Zustands, oben und unten. */
function Haze({ signal }) {
  const { color } = useSignal(signal);
  const opacity = useLoop(1400, { back: true }).interpolate({ inputRange: [0, 1], outputRange: [0.45, 1] });
  return (
    <Animated.View pointerEvents="none" style={[StyleSheet.absoluteFill, { zIndex: 10, opacity }]} accessible accessibilityLabel={t('Messung ist an')}>
      <Svg width="100%" height="100%">
        <Defs>
          <LinearGradient id="haze" x1="0" y1="0" x2="0" y2="1">
            {[[0, 0.6], [0.22, 0], [0.78, 0], [1, 0.6]].map(([at, strength]) => <Stop key={at} offset={at} stopColor={color} stopOpacity={strength} />)}
          </LinearGradient>
        </Defs>
        <Rect width="100%" height="100%" fill="url(#haze)" />
      </Svg>
    </Animated.View>
  );
}

/** Rahmen entlang des Displays. layers = [[Breite, Deckkraft], …], die äußere Hälfte jeder Linie liegt außerhalb. */
export function Edge({ color, layers, label, style }) {
  const [{ width, height }, setSize] = useState({ width: 0, height: 0 });
  const paths = width > 0 ? [true, false].map((right) => halfPath(width, height, displayRadius(), right)) : [];
  return (
    <Animated.View pointerEvents="none" accessible accessibilityLabel={label} style={[StyleSheet.absoluteFill, { zIndex: 10 }, style]} onLayout={(e) => setSize(e.nativeEvent.layout)}>
      {width > 0 && (
        <Svg width={width} height={height}>
          {layers.map(([w, opacity]) => <Path key={w} d={paths.join('')} fill="none" stroke={color} strokeWidth={w} strokeOpacity={opacity} />)}
        </Svg>
      )}
    </Animated.View>
  );
}

const SHINE = [[54, 0.07], [44, 0.08], [35, 0.09], [27, 0.11], [20, 0.13], [13, 0.18], [6, 1]];

function Glow({ signal }) {
  const { color } = useSignal(signal);
  const opacity = useLoop(1100, { back: true }).interpolate({ inputRange: [0, 1], outputRange: [0.35, 1] });
  return <Edge color={color} layers={SHINE} label={t('Messung ist an')} style={{ opacity }} />;
}

const AnimatedPath = Animated.createAnimatedComponent(Path);

/** Beginnt unten in der Mitte und wächst auf beiden Seiten nach oben, bis er sich oben schließt. */
function Grow({ signal }) {
  const { color, share } = useSignal(signal);
  const [{ width, height }, setSize] = useState({ width: 0, height: 0 });
  const shown = useSmooth(share, false);
  const radius = displayRadius();
  const length = width > 0 ? halfLength(width, height, radius) : 1;
  return (
    <View
      pointerEvents="none" style={[StyleSheet.absoluteFill, { zIndex: 10 }]} onLayout={(e) => setSize(e.nativeEvent.layout)}
      accessible accessibilityLabel={t('Messung ist an')}>
      {width > 0 && (
        <Svg width={width} height={height}>
          {[true, false].map((right) => halfPath(width, height, radius, right)).map((d) => [[30, 0.12], [18, 0.22], [8, 1]].map(([w, opacity]) => (
            <AnimatedPath
              key={`${d}${w}`} d={d} fill="none" stroke={color} strokeWidth={w} strokeOpacity={opacity} strokeDasharray={[length, length]}
              strokeDashoffset={shown.interpolate({ inputRange: [0, 1], outputRange: [length * 0.98, 0] })} />
          )))}
        </Svg>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  band: { height: BAND, justifyContent: 'center' },
  leds: { flexDirection: 'row', gap: 6, paddingHorizontal: 16 },
  led: { flex: 1, height: 8, borderRadius: 4 },
  side: { position: 'absolute', width: 7, borderRadius: 3.5, overflow: 'hidden' },
  line: { height: 4, borderRadius: 2 },
});
