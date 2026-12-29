// Umschalter von iOS für Ansichten, Filter und Einstellungen. Er sieht immer aus wie im installierten System.
import { Host, Picker, Text } from '@expo/ui/swift-ui';
import { accessibilityLabel, controlSize, pickerStyle, tag } from '@expo/ui/swift-ui/modifiers';
import { GlassView } from 'expo-glass-effect';
import { StyleSheet } from 'react-native';
import { GLASS, useTheme } from './anzeige';

/** Die Schriftgröße setzt modules/uhr/ios/LookModule.swift. names = Texte, spoken = Texte für VoiceOver, at = Stelle des gewählten oder -1. big ist die Fassung unter der Titelleiste, sie schwebt auf Glas über dem Inhalt. */
export function Switcher({ names, spoken = names, at, onChange, big }) {
  const { dark } = useTheme();
  const picker = (
    <Host alignment="center" ignoreSafeArea="all" colorScheme={dark ? 'dark' : 'light'} style={{ height: big ? 44 : 40 }}>
      <Picker selection={at < 0 ? null : at} onSelectionChange={onChange} modifiers={[pickerStyle('segmented'), controlSize('large')]}>
        {names.map((name, i) => <Text key={name} modifiers={[tag(i), accessibilityLabel(spoken[i])]}>{name}</Text>)}
      </Picker>
    </Host>
  );
  return big && GLASS ? <GlassView style={styles.glass}>{picker}</GlassView> : picker;
}

const styles = StyleSheet.create({ glass: { borderRadius: 26, padding: 4 } }); // ringsum gleich viel Glas
