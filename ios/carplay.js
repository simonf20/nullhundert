// Live-Aktivität: erscheint auf dem Sperrbildschirm, in der Dynamic Island
// und ab iOS 26 auf dem CarPlay-Dashboard (bannerSmall).
import { Chart, HStack, Spacer, Text, VStack } from '@expo/ui/swift-ui';
import {
  activityBackgroundTint, font, foregroundStyle, frame, lineLimit, minimumScaleFactor, monospacedDigit, padding,
} from '@expo/ui/swift-ui/modifiers';
import { createLiveActivity } from 'expo-widgets';

const Anzeige = (props) => {
  'widget';
  // CarPlay färbt den Hintergrund nicht mit, darum immer helle Schrift
  const ink = '#FFFFFF';
  const soft = '#A5A5AD';
  const accent = props.active ? '#FF9F0A' : soft;
  const title = (size) => (
    <Text modifiers={[
      font({ size, weight: 'bold' }), foregroundStyle(ink), monospacedDigit(), lineLimit(1), minimumScaleFactor(0.5),
    ]}>
      {props.title}
    </Text>
  );
  const detail = (
    <Text modifiers={[font({ size: 14 }), foregroundStyle(soft), lineLimit(2), minimumScaleFactor(0.7)]}>
      {props.detail}
    </Text>
  );
  // Kleine Kurve wie im Handy, gestrichelt das Ziel des Abschnitts
  const curve = props.curve && props.curve.length > 1 ? (
    <Chart
      type="line" showGrid={false} animate={false}
      data={props.curve.map((y, x) => ({ x, y }))}
      lineStyle={{ color: props.fresh ? '#FF9F0A' : '#77777F', width: 4, pointSize: 0 }}
      referenceLines={props.goal ? [{ x: 'Ziel', y: props.goal }] : []}
      ruleStyle={{ color: '#77777F', lineWidth: 1.5, dashArray: [3, 4] }}
      modifiers={[frame({ width: 76, height: 48 })]} />
  ) : null;
  const block = (size) => (
    <HStack modifiers={[padding({ all: 14 }), activityBackgroundTint('#1C1C1E')]}>
      <VStack alignment="leading" spacing={3}>
        {title(size)}
        {detail}
      </VStack>
      <Spacer />
      {curve}
    </HStack>
  );
  const short = (
    <Text modifiers={[font({ size: 14, weight: 'bold' }), foregroundStyle(accent), monospacedDigit()]}>
      {props.short}
    </Text>
  );
  return {
    banner: block(32),
    bannerSmall: block(30),
    compactLeading: <Text modifiers={[font({ size: 13 }), foregroundStyle(soft)]}>{props.label}</Text>,
    compactTrailing: short,
    minimal: short,
    expandedCenter: title(26),
    expandedBottom: detail,
  };
};

const factory = createLiveActivity('Nullhundert', Anzeige);
const OLD = 3600000; // ms, ältere Kacheln macht die App bei Gelegenheit neu. iOS beendet jede nach 8 Stunden
const AGAIN = 20000; // ms zwischen zwei Versuchen, wenn iOS keine neue Kachel zulässt
let current = null;
let since = 0; // seit wann es die Kachel gibt
let failed = 0;
let lastKey = '';

/** Ob es die Kachel noch gibt. iOS beendet sie nach 8 Stunden, und man kann sie wegwischen. Eine Meldung bekommt die App davon nicht. */
const alive = () => !!current && factory.getInstances().some((x) => x.getId() === current.getId());

/** Eine neue Kachel erlaubt iOS nur, solange die App zu sehen ist. Vor einer Messung gibt es darum gleich eine frische, wenn die alte schon länger läuft. */
export function renew() {
  if (current && Date.now() - since < OLD && alive()) return;
  current = null;
  lastKey = '';
  failed = 0;
}

export function show(props) {
  const key = JSON.stringify(props);
  if (current && !alive()) {
    current = null;
    lastKey = '';
  }
  if (key === lastKey) return;
  if (current) {
    lastKey = key;
    Promise.resolve(current.update(props)).catch(() => {
      lastKey = '';
    });
    return;
  }
  if (Date.now() - failed < AGAIN) return;
  const old = factory.getInstances(); // Reste eines früheren Starts
  failed = Date.now(); // gilt, falls der Start gleich einen Fehler wirft
  try {
    current = factory.start(props);
    since = Date.now();
    end(old);
  } catch (e) {
    if (!old.length) throw e;
    // Im Hintergrund lässt iOS keine neue zu, dann die alte weiter benutzen
    [current] = old;
    since = 0;
    Promise.resolve(current.update(props)).catch(() => {});
  }
  failed = 0;
  lastKey = key;
}

export function hide() {
  current = null;
  lastKey = '';
  end(factory.getInstances());
}

function end(list) {
  for (const x of list) Promise.resolve(x.end('immediate')).catch(() => {});
}
