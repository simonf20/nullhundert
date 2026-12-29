// Zweites Widget für CarPlay und Home-Bildschirm: die Zeiten der letzten Fahrt mit Datum und Uhrzeit
import { HStack, Spacer, Text, VStack } from '@expo/ui/swift-ui';
import { containerBackground, font, foregroundStyle, lineLimit, minimumScaleFactor, monospacedDigit } from '@expo/ui/swift-ui/modifiers';
import { createWidget } from 'expo-widgets';

const Zeiten = (props, environment) => {
  'widget';
  const ink = '#FFFFFF';
  const soft = '#A5A5AD';
  const wide = environment.widgetFamily === 'systemMedium';
  const rows = (props.rows ?? []).slice(0, wide ? 8 : 4);
  const row = ([label, value, best]) => (
    <HStack key={label} spacing={4}>
      <Text modifiers={[font({ size: 15 }), foregroundStyle(soft), lineLimit(1), minimumScaleFactor(0.7)]}>{label}</Text>
      <Spacer />
      <Text modifiers={[font({ size: 17, weight: 'semibold' }), foregroundStyle(best ? '#F2C037' : ink), monospacedDigit(), lineLimit(1), minimumScaleFactor(0.7)]}>{value}</Text>
    </HStack>
  );
  const column = (list) => <VStack spacing={4}>{list.map(row)}<Spacer /></VStack>;
  return (
    <VStack alignment="leading" spacing={1} modifiers={[containerBackground('#1C1C1E', 'widget')]}>
      <Text modifiers={[font({ size: 13, weight: 'semibold' }), foregroundStyle('#4C9BFF'), lineLimit(1)]}>{props.title}</Text>
      <Text modifiers={[font({ size: 13 }), foregroundStyle(soft), monospacedDigit(), lineLimit(1), minimumScaleFactor(0.7)]}>{props.date}</Text>
      <Spacer />
      {wide && rows.length > 4 ? <HStack alignment="top" spacing={24}>{column(rows.slice(0, 4))}{column(rows.slice(4))}</HStack> : column(rows)}
    </VStack>
  );
};

export default createWidget('Zeiten', Zeiten, { title: 'Nullhundert', date: '', rows: [] });
