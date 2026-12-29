// Umschalter für Ansichten, Filter und Einstellungen: breite Kapsel, das Gewählte liegt als dunkle (in Hell weiße), auf Wunsch blaue Fläche darin und gleitet beim Wechsel.
import { useEffect, useRef, useState } from 'react';
import { Animated, Pressable, StyleSheet, Text, View } from 'react-native';
import { useTheme } from './anzeige';

export const SWITCHER = 46;
const EDGE = 4;

/** names = Texte, spoken = Texte für VoiceOver, at = Stelle des gewählten oder -1. */
export function Switcher({ names, spoken = names, at, onChange }) {
  const { C, picked } = useTheme();
  const [width, setWidth] = useState(0);
  const part = (width - 2 * EDGE) / names.length;
  const x = useRef(new Animated.Value(0)).current;
  const placed = useRef(false);
  useEffect(() => {
    if (!width || at < 0) return;
    // Beim ersten Mal gleich an die richtige Stelle, danach gleiten
    if (placed.current) Animated.spring(x, { toValue: at * part, speed: 22, bounciness: 3, useNativeDriver: true }).start();
    else x.setValue(at * part);
    placed.current = true;
  }, [at, part, width]);
  return (
    <View accessibilityRole="tablist" onLayout={(e) => setWidth(e.nativeEvent.layout.width)} style={[styles.track, { backgroundColor: C.track }]}>
      {width > 0 && at >= 0 && <Animated.View style={[styles.thumb, { width: part, backgroundColor: picked?.[0] ?? C.thumb, transform: [{ translateX: x }] }]} />}
      {names.map((name, i) => (
        <Pressable
          key={name} accessibilityRole="tab" accessibilityLabel={spoken[i]} accessibilityState={{ selected: i === at }} onPress={() => onChange(i)}
          style={styles.part}>
          <Text numberOfLines={1} maxFontSizeMultiplier={1.2} style={{ color: i === at ? picked?.[1] ?? C.ink : C.faint, fontSize: 16, fontWeight: '600' }}>{name}</Text>
        </Pressable>
      ))}
    </View>
  );
}

const styles = StyleSheet.create({
  track: { height: SWITCHER, padding: EDGE, borderRadius: SWITCHER / 2, flexDirection: 'row' },
  thumb: { position: 'absolute', left: EDGE, top: EDGE, bottom: EDGE, borderRadius: SWITCHER / 2 - EDGE },
  part: { flex: 1, alignItems: 'center', justifyContent: 'center' },
});
