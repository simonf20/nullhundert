// Umschalter für Ansichten, Filter und Einstellungen: breite Kapsel, das Gewählte liegt als dunkle (in Hell weiße), auf Wunsch blaue Fläche darin.
// Es gleitet beim Wechsel und lässt sich ziehen.
import { useEffect, useRef, useState } from 'react';
import { Animated, PanResponder, Pressable, StyleSheet, Text, View } from 'react-native';
import { useTheme } from './anzeige';
import { Grip } from './griff';

export const SWITCHER = 46;
const EDGE = 4;

/** names = Texte, spoken = Texte für VoiceOver, at = Stelle des gewählten oder -1. */
export function Switcher({ names, spoken = names, at, onChange }) {
  const { C, picked } = useTheme();
  const [width, setWidth] = useState(0);
  const [over, setOver] = useState(null); // Stelle, über der die Fläche beim Ziehen gerade liegt
  const part = (width - 2 * EDGE) / names.length;
  const x = useRef(new Animated.Value(0)).current;
  const placed = useRef(false);
  const latest = useRef({ hold: () => {} });
  Object.assign(latest.current, { at, part, count: names.length, onChange });
  const slide = (i) => Animated.spring(x, { toValue: i * latest.current.part, speed: 22, bounciness: 3, useNativeDriver: true }).start();
  useEffect(() => {
    if (!width || at < 0) return;
    // Beim ersten Mal gleich an die richtige Stelle, danach gleiten
    if (placed.current) slide(at);
    else x.setValue(at * part);
    placed.current = true;
  }, [at, part, width]);
  const pan = useRef(null);
  pan.current ??= (() => {
    const place = (g) => Math.max(0, Math.min((latest.current.count - 1) * latest.current.part, latest.current.at * latest.current.part + g.dx));
    const end = (next) => {
      latest.current.hold(false);
      setOver(null);
      slide(next);
      if (next !== latest.current.at) latest.current.onChange(next);
    };
    return PanResponder.create({
      onMoveShouldSetPanResponder: (_, g) => latest.current.at >= 0 && Math.abs(g.dx) > 6 && Math.abs(g.dx) > Math.abs(g.dy),
      onPanResponderTerminationRequest: () => false,
      onPanResponderGrant: () => latest.current.hold(true),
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
  return (
    <Grip sideways>
      {(hold) => {
        latest.current.hold = hold;
        return (
          <View {...pan.current.panHandlers} accessibilityRole="tablist" onLayout={(e) => setWidth(e.nativeEvent.layout.width)} style={[styles.track, { backgroundColor: C.track }]}>
            {width > 0 && at >= 0 && <Animated.View pointerEvents="none" style={[styles.thumb, { width: part, backgroundColor: picked?.[0] ?? C.thumb, transform: [{ translateX: x }] }]} />}
            {names.map((name, i) => (
              <Pressable
                key={name} accessibilityRole="tab" accessibilityLabel={spoken[i]} accessibilityState={{ selected: i === at }} onPress={() => onChange(i)}
                style={styles.part}>
                <Text numberOfLines={1} maxFontSizeMultiplier={1.2} style={{ color: i === shown ? picked?.[1] ?? C.ink : C.faint, fontSize: 16, fontWeight: '600' }}>{name}</Text>
              </Pressable>
            ))}
          </View>
        );
      }}
    </Grip>
  );
}

const styles = StyleSheet.create({
  track: { height: SWITCHER, padding: EDGE, borderRadius: SWITCHER / 2, flexDirection: 'row' },
  thumb: { position: 'absolute', left: EDGE, top: EDGE, bottom: EDGE, borderRadius: SWITCHER / 2 - EDGE },
  part: { flex: 1, alignItems: 'center', justifyContent: 'center' },
});
