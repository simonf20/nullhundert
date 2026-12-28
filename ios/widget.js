// Widget für CarPlay und Home-Bildschirm: letztes Ergebnis oder Bestzeit, dazu Ziel wechseln, Starten und Beenden.
// Der Tipp landet erst im Speicher des Widgets. Die App liest ihn dort, solange sie wach ist (fern.js).
import { Button, HStack, Image, Spacer, Text, VStack } from '@expo/ui/swift-ui';
import {
  accessibilityLabel, buttonBorderShape, buttonStyle, containerBackground, font, foregroundStyle, frame, lineLimit, minimumScaleFactor, monospacedDigit, tint,
} from '@expo/ui/swift-ui/modifiers';
import { createWidget } from 'expo-widgets';

const Steuerung = (props) => {
  'widget';
  const ink = '#FFFFFF';
  const soft = '#A5A5AD';
  const dot = { running: '#FF9F0A', ready: '#32D76B', best: '#F2C037' }[props.mode] ?? '#4C9BFF';
  const small = (text, color) => (
    <Text modifiers={[font({ size: 13, weight: 'semibold' }), foregroundStyle(color), lineLimit(props.asleep ? 3 : 1), minimumScaleFactor(0.7)]}>{text}</Text>
  );
  return (
    <VStack alignment="leading" spacing={2} modifiers={[containerBackground('#1C1C1E', 'widget')]}>
      {small(props.title, dot)}
      <HStack alignment="firstTextBaseline" spacing={4}>
        <Text modifiers={[font({ size: 38, weight: 'bold' }), foregroundStyle(ink), monospacedDigit(), lineLimit(1), minimumScaleFactor(0.5)]}>
          {props.value}
        </Text>
        <Text modifiers={[font({ size: 16, weight: 'semibold' }), foregroundStyle(soft)]}>{props.unit}</Text>
      </HStack>
      {small(props.label, soft)}
      <Spacer />
      {props.asleep ? small(props.hint, ink) : (
        <HStack spacing={6}>
          <Button
            target="umschalten" onPress={() => ({ wish: props.on ? 'stop' : 'start', at: Date.now(), button: props.wait })}
            modifiers={[buttonStyle('borderedProminent'), buttonBorderShape('capsule'), tint(props.on ? '#48484A' : '#0060DF')]}>
            <Text modifiers={[font({ size: 16, weight: 'semibold' }), foregroundStyle(ink), lineLimit(1), minimumScaleFactor(0.7), frame({ maxWidth: 9999 })]}>
              {props.button}
            </Text>
          </Button>
          {props.goals && props.goals.length > 1 ? (
            <Button
              target="ziel"
              onPress={() => {
                const goal = (props.goal + 1) % props.goals.length;
                // Die Bestzeit zum neuen Ziel kommt gleich von der App
                return { wish: 'goal', goal, at: Date.now(), mode: 'off', value: '–', unit: '', label: props.goals[goal] };
              }}
              modifiers={[buttonStyle('borderedProminent'), buttonBorderShape('capsule'), tint('#48484A'), accessibilityLabel(props.change)]}>
              <Image systemName="arrow.left.arrow.right" size={15} color={ink} />
            </Button>
          ) : null}
        </HStack>
      )}
    </VStack>
  );
};

export default createWidget('Steuerung', Steuerung, {
  mode: 'off', title: 'Nullhundert', value: '–', unit: 's', label: '0–100 km/h', asleep: true, goals: [], goal: 0, change: 'Ziel wechseln', hint: 'Nullhundert auf dem iPhone öffnen',
});
