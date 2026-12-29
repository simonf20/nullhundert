// Umschalter für die Vorschau im Browser. Auf dem iPhone gilt umschalter.ios.js.
import { Pressable, Text, View } from 'react-native';
import { useTheme } from './anzeige';

export const SWITCHER = 50;

export function Switcher({ names, spoken = names, at, onChange, big }) {
  const { C, dark } = useTheme();
  return (
    <View accessibilityRole="tablist" style={{ height: SWITCHER, padding: big ? 5 : 3, borderRadius: 26, flexDirection: 'row', backgroundColor: C.track }}>
      {names.map((name, i) => (
        <Pressable
          key={name} accessibilityRole="tab" accessibilityLabel={spoken[i]} accessibilityState={{ selected: i === at }} onPress={() => onChange(i)}
          style={{ flex: 1, borderRadius: 22, alignItems: 'center', justifyContent: 'center', backgroundColor: i !== at ? 'transparent' : dark ? '#6C6C72' : '#FFFFFF' }}>
          <Text style={{ color: C.ink, fontSize: 17, fontWeight: i === at ? '600' : '500' }}>{name}</Text>
        </Pressable>
      ))}
    </View>
  );
}
