// Live-Aktivität: erscheint auf dem Sperrbildschirm, in der Dynamic Island
// und ab iOS 26 auf dem CarPlay-Dashboard (bannerSmall).
import { HStack, Spacer, Text, VStack } from '@expo/ui/swift-ui';
import {
  activityBackgroundTint, font, foregroundStyle, lineLimit, minimumScaleFactor, monospacedDigit, padding,
} from '@expo/ui/swift-ui/modifiers';
import { createLiveActivity } from 'expo-widgets';

const Anzeige = (props) => {
  'widget';
  const ink = '#F6F2EA';
  const soft = '#AEB9DC';
  const accent = props.active ? '#FF7A59' : ink;
  const title = (size) => (
    <Text modifiers={[
      font({ size, weight: 'bold' }), foregroundStyle(accent), monospacedDigit(), lineLimit(1), minimumScaleFactor(0.5),
    ]}>
      {props.title}
    </Text>
  );
  const detail = (
    <Text modifiers={[font({ size: 14 }), foregroundStyle(soft), lineLimit(2), minimumScaleFactor(0.7)]}>
      {props.detail}
    </Text>
  );
  const block = (size) => (
    <HStack modifiers={[padding({ all: 14 }), activityBackgroundTint('#111A3A')]}>
      <VStack alignment="leading" spacing={3}>
        {title(size)}
        {detail}
      </VStack>
      <Spacer />
    </HStack>
  );
  const short = (
    <Text modifiers={[font({ size: 14, weight: 'bold' }), foregroundStyle(accent), monospacedDigit()]}>
      {props.short}
    </Text>
  );
  return {
    banner: block(28),
    bannerSmall: block(24),
    compactLeading: <Text modifiers={[font({ size: 13 }), foregroundStyle(soft)]}>{props.label}</Text>,
    compactTrailing: short,
    minimal: short,
    expandedCenter: title(26),
    expandedBottom: detail,
  };
};

const factory = createLiveActivity('Nullhundert', Anzeige);
let current = null;
let lastKey = '';

export function show(props) {
  const key = JSON.stringify(props);
  if (key === lastKey) return;
  lastKey = key;
  if (current) {
    Promise.resolve(current.update(props)).catch(() => {});
  } else {
    endAll(); // Reste eines früheren Starts
    current = factory.start(props);
  }
}

export function hide() {
  current = null;
  lastKey = '';
  endAll();
}

function endAll() {
  for (const old of factory.getInstances()) Promise.resolve(old.end('immediate')).catch(() => {});
}
