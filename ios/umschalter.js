// Umschalter für Ansichten, Filter und Einstellungen: breite Kapsel, das Gewählte liegt als Fläche darin. Es gleitet beim Wechsel und lässt sich ziehen.
// Ab iOS 26 besteht er aus Glas wie die Reiterleiste: Beim Wechsel hebt sich die Fläche als Linse aus Glas ab. Davor ist er eine graue Kapsel.
import { useEffect, useRef, useState } from 'react';
import { Animated, PanResponder, Pressable, StyleSheet, Text, View } from 'react-native';
import { GlassView } from 'expo-glass-effect';
import { GLASS, useTheme } from './anzeige';
import { Grip } from './griff';

export const SWITCHER = 46;
const EDGE = 4;
const SMALL = 34;

/** names = Texte, spoken = Texte für VoiceOver, at = Stelle des gewählten oder -1, small = niedrig, etwa unter einem Diagramm. */
export function Switcher({ names, spoken = names, at, onChange, small }) {
  const { C, picked, dark } = useTheme();
  const high = small ? SMALL : SWITCHER;
  const lift = useRef(new Animated.Value(0)).current; // 1 = Die Linse ist abgehoben
  const [lens, setLens] = useState(false);
  const rest = useRef(null);
  const [width, setWidth] = useState(0);
  const [over, setOver] = useState(null); // Stelle, über der die Fläche beim Ziehen gerade liegt
  const part = (width - 2 * EDGE) / names.length;
  const x = useRef(new Animated.Value(0)).current;
  const placed = useRef(null); // zuletzt gezeigte Stelle und Breite
  const latest = useRef({ hold: () => {} });
  Object.assign(latest.current, { at, part, count: names.length, onChange });
  const raise = () => {
    if (!GLASS) return;
    clearTimeout(rest.current);
    setLens(true);
    Animated.spring(lift, { toValue: 1, speed: 30, bounciness: 4, useNativeDriver: true }).start();
  };
  const lower = () => {
    if (!GLASS) return;
    Animated.spring(lift, { toValue: 0, speed: 18, bounciness: 6, useNativeDriver: true }).start();
    rest.current = setTimeout(() => setLens(false), 160);
  };
  useEffect(() => () => clearTimeout(rest.current), []);
  const slide = (i) => {
    Animated.spring(x, { toValue: i * latest.current.part, speed: 22, bounciness: 3, useNativeDriver: true }).start();
    clearTimeout(rest.current);
    rest.current = setTimeout(lower, 190);
  };
  useEffect(() => {
    if (!width || at < 0) return;
    // Beim ersten Mal gleich an die richtige Stelle, danach gleiten
    if (!placed.current || placed.current.part !== part) x.setValue(at * part);
    else if (placed.current.at !== at) {
      raise();
      slide(at);
    }
    placed.current = { at, part };
  }, [at, part, width]);
  Object.assign(latest.current, { raise, slide });
  const pan = useRef(null);
  pan.current ??= (() => {
    const place = (g) => Math.max(0, Math.min((latest.current.count - 1) * latest.current.part, latest.current.at * latest.current.part + g.dx));
    const end = (next) => {
      latest.current.hold(false);
      setOver(null);
      latest.current.slide(next);
      if (next === latest.current.at) return;
      placed.current = { at: next, part: latest.current.part }; // gleitet schon dorthin
      latest.current.onChange(next);
    };
    return PanResponder.create({
      onMoveShouldSetPanResponder: (_, g) => latest.current.at >= 0 && Math.abs(g.dx) > 6 && Math.abs(g.dx) > Math.abs(g.dy),
      onPanResponderTerminationRequest: () => false,
      onPanResponderGrant: () => {
        latest.current.hold(true);
        latest.current.raise();
      },
      onPanResponderMove: (_, g) => {
        x.setValue(place(g));
        setOver(Math.round(place(g) / latest.current.part));
      },
      // Ein kurzer Schwung reicht bis zum nächsten
      onPanResponderRelease: (_, g) => end(Math.round(place({ dx: g.dx + g.vx * 90 }) / latest.current.part)),
      onPanResponderTerminate: () => end(latest.current.at),
    });
  })();
  const shown = over ?? at;
  const fill = picked?.[0] ?? (!GLASS ? C.thumb : dark ? '#FFFFFF26' : '#0000001A');
  const move = [{ translateX: x }, { scaleX: lift.interpolate({ inputRange: [0, 1], outputRange: [1, 1.07] }) }, { scaleY: lift.interpolate({ inputRange: [0, 1], outputRange: [1, 1.26] }) }];
  const ink = (on) => (on ? picked?.[1] ?? (GLASS ? C.blue : C.ink) : GLASS ? C.ink : C.faint);
  return (
    <Grip sideways>
      {(hold) => {
        latest.current.hold = hold;
        return (
          <View {...pan.current.panHandlers} accessibilityRole="tablist" onLayout={(e) => setWidth(e.nativeEvent.layout.width)} style={[styles.track, { height: high, borderRadius: high / 2 }, !GLASS && { backgroundColor: C.track }]}>
            {GLASS && <GlassView pointerEvents="none" style={[StyleSheet.absoluteFill, { borderRadius: high / 2 }]} />}
            {width > 0 && at >= 0 && <Animated.View pointerEvents="none" style={[styles.thumb, { width: part, borderRadius: high / 2 - EDGE, backgroundColor: fill, transform: move, opacity: lift.interpolate({ inputRange: [0, 1], outputRange: [1, picked ? 0.85 : 0.25] }) }]} />}
            {/* Die Linse liegt unter dem Text, sonst bricht sie ihn und er wird beim Ziehen unscharf */}
            {GLASS && width > 0 && at >= 0 && (
              <Animated.View pointerEvents="none" style={[styles.thumb, { width: part, transform: move }]}>
                <GlassView glassEffectStyle={{ style: lens ? 'clear' : 'none', animate: true, animationDuration: 0.18 }} style={[StyleSheet.absoluteFill, { borderRadius: high / 2 - EDGE }]} />
              </Animated.View>
            )}
            {names.map((name, i) => (
              <Pressable
                key={name} accessibilityRole="tab" accessibilityLabel={spoken[i]} accessibilityState={{ selected: i === at }} onPress={() => onChange(i)}
                style={styles.part}>
                <Text numberOfLines={1} maxFontSizeMultiplier={1.2} style={{ color: ink(i === shown), fontSize: small ? 14 : 16, fontWeight: '600' }}>{name}</Text>
              </Pressable>
            ))}
          </View>
        );
      }}
    </Grip>
  );
}

const styles = StyleSheet.create({
  track: { padding: EDGE, flexDirection: 'row' },
  thumb: { position: 'absolute', left: EDGE, top: EDGE, bottom: EDGE },
  part: { flex: 1, alignItems: 'center', justifyContent: 'center' },
});
