// Zeigt auf jeder Seite, dass gemessen wird. Vorübergehend mehrere Varianten zur Auswahl in den Einstellungen.
import { useEffect, useRef, useState } from 'react';
import { AccessibilityInfo, Animated, Easing, Platform, StyleSheet, View } from 'react-native';
import { SafeAreaProvider, useSafeAreaInsets } from 'react-native-safe-area-context';
import Svg, { Path } from 'react-native-svg';
import { useLive, useTheme } from './anzeige';
import { t } from './sprache';

export const SIGNALS = [
  ['dot', 'Punkt'], ['line', 'Pulsierende Linie'], ['sweep', 'Lauflicht'], ['speed', 'Tempolinie'], ['heart', 'Herzschlag'], ['glow', 'Leuchtrand'],
];

const NATIVE = Platform.OS !== 'web';
const HEART = 15; // Höhe der Herzschlaglinie, passt zwischen Titel und Inhalt
const BEAT = 180; // Breite eines Schlags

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

/** Neben dem Seitennamen. */
export function Dot() {
  const { C } = useTheme();
  const opacity = useLoop(700, { back: true }).interpolate({ inputRange: [0, 1], outputRange: [0.25, 1] });
  return <Animated.View accessible accessibilityLabel={t('Messung ist an')} style={[styles.dot, { backgroundColor: C.record, opacity }]} />;
}

function Line() {
  const { C } = useTheme();
  const pulse = useLoop(800, { back: true });
  return (
    <Animated.View
      style={[styles.line, {
        backgroundColor: C.record, opacity: pulse.interpolate({ inputRange: [0, 1], outputRange: [0.25, 1] }),
        transform: [{ scaleX: pulse.interpolate({ inputRange: [0, 1], outputRange: [0.55, 1] }) }],
      }]} />
  );
}

/** Ein Licht mit Schweif wandert von links nach rechts. */
function Sweep({ width }) {
  const { C } = useTheme();
  const way = useLoop(1500, { rest: 0.5 });
  const tail = width * 0.5;
  return (
    <View style={[styles.line, { backgroundColor: `${C.record}2E`, overflow: 'hidden' }]}>
      <Animated.View style={{ flexDirection: 'row', width: tail, height: 4, transform: [{ translateX: way.interpolate({ inputRange: [0, 1], outputRange: [-tail, width] }) }] }}>
        {Array.from({ length: 24 }, (_, i) => <View key={i} style={{ flex: 1, backgroundColor: C.record, opacity: ((i + 1) / 24) ** 2 }} />)}
      </Animated.View>
    </View>
  );
}

/** Wächst mit dem Tempo, voll beim Höchsttempo des Profils. */
function SpeedLine({ live, max, preview, width }) {
  const { C } = useTheme();
  const { kmh } = useLive(live);
  const [begin] = useState(Date.now);
  const share = preview ? Math.sin((Math.min(1, (Date.now() - begin) / PREVIEW) * Math.PI)) : kmh / Math.max(max, kmh, 30);
  const shown = useRef(new Animated.Value(0)).current;
  useEffect(() => {
    Animated.timing(shown, { toValue: share, duration: 140, easing: Easing.linear, useNativeDriver: NATIVE }).start();
  }, [share]);
  return (
    <View style={[styles.line, { backgroundColor: `${C.record}2E`, overflow: 'hidden' }]}>
      <Animated.View
        style={{ width, height: 4, borderRadius: 2, backgroundColor: C.record, transform: [{ translateX: shown.interpolate({ inputRange: [0, 1], outputRange: [8 - width, 0] }) }] }} />
    </View>
  );
}

function Heart({ width }) {
  const { C } = useTheme();
  const way = useLoop(1100, { rest: 0 });
  const beats = Math.ceil(width / BEAT) + 1;
  const path = Array.from({ length: beats }, (_, i) => `h70l6 -4l6 4h8l5 4l7 -20l8 22l5 -6h12l7 -5l8 5h${BEAT - 142}`).join('');
  return (
    <View style={{ height: HEART, marginTop: -4, overflow: 'hidden' }}>
      <Animated.View style={{ transform: [{ translateX: way.interpolate({ inputRange: [0, 1], outputRange: [0, -BEAT] }) }] }}>
        <Svg width={beats * BEAT} height={HEART} viewBox={`0 0 ${beats * BEAT} 24`} preserveAspectRatio="none">
          <Path d={`M0 18${path}`} fill="none" stroke={C.record} strokeWidth={3} strokeLinejoin="round" strokeLinecap="round" />
        </Svg>
      </Animated.View>
    </View>
  );
}

const LINES = { line: Line, sweep: Sweep, speed: SpeedLine, heart: Heart };
export const PREVIEW = 4000; // ms

function Below({ kind, ...rest }) {
  // In einem eigenen Provider schließt der obere Rand die Titelleiste ein
  const { top } = useSafeAreaInsets();
  const [width, setWidth] = useState(0);
  const Shown = LINES[kind];
  return (
    <View style={{ marginTop: top }} onLayout={(e) => setWidth(e.nativeEvent.layout.width)} accessible accessibilityLabel={t('Messung ist an')}>
      {width > 0 && <Shown width={width} {...rest} />}
    </View>
  );
}

/** Linie direkt unter der Titelleiste, über dem Inhalt. signal = { kind, live, max, preview } */
export function SignalLine({ signal }) {
  if (!signal || !LINES[signal.kind]) return null;
  return <SafeAreaProvider pointerEvents="none" style={StyleSheet.absoluteFill}><Below {...signal} /></SafeAreaProvider>;
}

/** Der ganze Bildschirmrand leuchtet. */
export function SignalFrame({ signal }) {
  return signal?.kind === 'glow' ? <Frame /> : null;
}

function Frame() {
  const { C } = useTheme();
  const opacity = useLoop(1100, { back: true }).interpolate({ inputRange: [0, 1], outputRange: [0.35, 1] });
  return (
    <Animated.View
      pointerEvents="none" accessible accessibilityLabel={t('Messung ist an')}
      style={[StyleSheet.absoluteFill, styles.frame, { borderColor: C.record, boxShadow: `inset 0px 0px 26px 2px ${C.record}`, opacity }]} />
  );
}

const styles = StyleSheet.create({
  dot: { width: 12, height: 12, borderRadius: 6 },
  line: { height: 4, borderRadius: 2 },
  frame: { borderWidth: 3, borderRadius: 55, zIndex: 10 },
});
