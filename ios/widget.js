// Widget für CarPlay und Home-Bildschirm: letztes Ergebnis oder Bestzeit, dazu Ziel wechseln, Starten und Beenden.
// Der Tipp landet erst im Speicher des Widgets. Die App liest ihn dort, solange sie wach ist (fern.js).
import { Button, HStack, Image, Spacer, Text, VStack, ZStack } from '@expo/ui/swift-ui';
import {
  accessibilityHidden, accessibilityLabel, buttonBorderShape, buttonStyle, containerBackground, font, foregroundStyle, frame, lineLimit, minimumScaleFactor, monospacedDigit, opacity, tint,
} from '@expo/ui/swift-ui/modifiers';
import { createWidget } from 'expo-widgets';

const Steuerung = (props) => {
  'widget';
  const ink = '#FFFFFF';
  const soft = '#A5A5AD';
  const idle = props.idle ?? []; // Vor 1.13 gespeicherte Stände haben das noch nicht
  const dot = { running: '#FF9F0A', ready: '#32D76B', best: '#F2C037' }[props.mode] ?? '#4C9BFF';
  const small = (text, color) => (
    <Text modifiers={[font({ size: 13, weight: 'semibold' }), foregroundStyle(color), lineLimit(props.asleep ? 3 : 1), minimumScaleFactor(0.7)]}>{text}</Text>
  );
  // iOS zeichnet ein Widget im Hintergrund verspätet neu. Ein Tipp gilt darum immer dem Knopf, den man sieht, und nicht dem Zustand
  // im Speicher: Beide Knöpfe sind immer da, der gerade falsche ohne Größe. Nach dem Tipp steht gleich der neue Zustand da.
  const press = (wish) => (
    <Button
      key={wish} target={wish}
      onPress={() => ({ wish, at: Date.now(), on: wish === 'start', ...(wish === 'start' ? { mode: 'running', title: props.titleOn, note: props.noteOn } : { mode: 'off', title: props.titleOff, note: '', ...idle[props.goal] }) })}
      modifiers={[
        buttonStyle('borderedProminent'), buttonBorderShape('capsule'), tint(wish === 'stop' ? '#48484A' : '#0060DF'),
        ...((wish === 'stop') === !!props.on ? [] : [frame({ width: 0, height: 0 }), opacity(0), accessibilityHidden(true)]),
      ]}>
      <Text modifiers={[font({ size: 16, weight: 'semibold' }), foregroundStyle(ink), lineLimit(1), minimumScaleFactor(0.7), frame({ maxWidth: 9999 })]}>
        {wish === 'stop' ? props.stop ?? 'Beenden' : props.start ?? 'Starten'}
      </Text>
    </Button>
  );
  return (
    <VStack alignment="leading" spacing={2} modifiers={[containerBackground('#1C1C1E', 'widget')]}>
      {small(props.title, dot)}
      {props.note ? <Text modifiers={[font({ size: 11 }), foregroundStyle(soft), lineLimit(1), minimumScaleFactor(0.7)]}>{props.note}</Text> : null}
      <HStack alignment="firstTextBaseline" spacing={4}>
        <Text modifiers={[font({ size: props.note ? 32 : 38, weight: 'bold' }), foregroundStyle(ink), monospacedDigit(), lineLimit(1), minimumScaleFactor(0.5)]}>
          {props.value}
        </Text>
        <Text modifiers={[font({ size: 16, weight: 'semibold' }), foregroundStyle(soft)]}>{props.unit}</Text>
      </HStack>
      {small(props.label, soft)}
      <Spacer />
      {props.asleep ? small(props.hint, ink) : (
        <HStack spacing={6}>
          <ZStack>
            {(props.on ? ['start', 'stop'] : ['stop', 'start']).map(press)}
          </ZStack>
          {idle.length > 1 ? (
            <Button
              target="ziel"
              onPress={() => {
                const goal = (props.goal + 1) % idle.length;
                return { wish: 'goal', goal, at: Date.now(), ...(props.on ? { mode: 'running', title: props.titleOn, note: props.noteOn } : { mode: 'off', title: props.titleOff, note: '' }), ...idle[goal] };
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
  mode: 'off', title: 'Nullhundert', value: '–', unit: 's', label: '0-100 km/h', asleep: true, on: false, idle: [], goal: 0, start: 'Starten', stop: 'Beenden', titleOn: '', noteOn: '', note: '', titleOff: '', change: 'Ziel wechseln', hint: 'Nullhundert auf dem iPhone öffnen',
});
