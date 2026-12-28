// Umschalter von iOS für zwei Ansichten einer Seite. Er sieht immer aus wie im installierten System.
import { Host, Picker, Text } from '@expo/ui/swift-ui';
import { controlSize, pickerStyle, tag } from '@expo/ui/swift-ui/modifiers';
import { useTheme } from './anzeige';

/** names = Namen der Ansichten, at = Stelle der gewählten */
export function Switcher({ names, at, onChange }) {
  const { dark } = useTheme();
  return (
    <Host alignment="center" ignoreSafeArea="all" colorScheme={dark ? 'dark' : 'light'} style={{ height: 44 }}>
      <Picker selection={at} onSelectionChange={onChange} modifiers={[pickerStyle('segmented'), controlSize('large')]}>
        {names.map((name, i) => <Text key={name} modifiers={[tag(i)]}>{name}</Text>)}
      </Picker>
    </Host>
  );
}
