// Live-Aktivität: erscheint auf dem Sperrbildschirm, in der Dynamic Island
// und ab iOS 26 auf dem CarPlay-Dashboard (bannerSmall).
import { Chart, HStack, Image, Spacer, Text, VStack } from '@expo/ui/swift-ui';
import {
  activityBackgroundTint, background, cornerRadius, font, foregroundStyle, frame, layoutPriority, lineLimit, minimumScaleFactor, monospacedDigit, padding, resizable,
} from '@expo/ui/swift-ui/modifiers';
import { createLiveActivity } from 'expo-widgets';
import { logoUri } from './logo';

const Anzeige = (props) => {
  'widget';
  // CarPlay beachtet activityBackgroundTint nicht und zeigt sonst seine eigene, durchscheinende Kachel. Darum füllt der Inhalt dort die ganze Fläche
  // mit einer deckenden Farbe. Die Farben sind so dunkel, dass helle Schrift passt. So bleibt alles lesbar, falls ein Auto die Füllung doch weglässt.
  const ink = '#FFFFFF';
  const fill = props.app ? '#1C1C1E' : { wait: '#48484C', ready: '#135C28', running: '#B35400', done: '#0055C8', best: '#8A6500' }[props.mode] ?? '#1C1C1E';
  const soft = '#A5A5AD';
  // Dieselben Farben wie die Hauptkarte in der App
  const accent = { running: '#FF9F0A', ready: '#32D76B', done: '#4C9BFF', best: '#F2C037' }[props.mode] ?? soft;
  const title = (size) => (
    <Text modifiers={[
      font({ size, weight: 'bold' }), foregroundStyle(ink), monospacedDigit(), lineLimit(1), minimumScaleFactor(0.5),
    ]}>
      {props.title}
    </Text>
  );
  const detail = <Text modifiers={[font({ size: 14, weight: 'medium' }), foregroundStyle(ink), lineLimit(2), minimumScaleFactor(0.75)]}>{props.detail}</Text>;
  // In Bereitschaft sagt das Symbol, zu welcher App die Kachel gehört
  const logo = !props.app ? null : props.logo
    ? <Image uiImage={props.logo} modifiers={[resizable(), frame({ width: 26, height: 26 }), cornerRadius(6)]} />
    : <Image systemName="gauge.with.needle" size={22} color="#FF9F0A" />;
  // Vor der Fahrt: ob GPS, Kalibrierung und OBD bereit sind
  const status = (size, gap, small) => (props.dots ? (
    <HStack spacing={gap}>
      {props.dots.map(([name, state]) => (
        <HStack key={name} spacing={3}>
          <Text modifiers={[font({ size: size * 0.75 }), foregroundStyle(state > 1 ? (small ? '#FFB340' : '#FF9F0A') : state > 0 ? (small ? '#5CF08F' : '#1FE066') : state < 0 ? (small ? '#FF8A80' : '#FF3B30') : small ? '#C8C8CE' : '#77777F')]}>●</Text>
          <Text modifiers={[font({ size, weight: 'medium' }), foregroundStyle(ink), lineLimit(1), minimumScaleFactor(0.7)]}>{name}</Text>
        </HStack>
      ))}
    </HStack>
  ) : null);
  // Kleine Kurve wie im Handy, gestrichelt das Ziel des Abschnitts
  const curve = (width, height, line, small) => (props.curve && props.curve.length > 1 ? (
    <Chart
      type="line" showGrid={false} animate={false}
      data={props.curve.map((y, x) => ({ x, y }))}
      lineStyle={{ color: small ? (props.fresh ? '#FFFFFF' : '#C8C8CE') : props.fresh ? '#FF9F0A' : '#77777F', width: line, pointSize: 0 }}
      referenceLines={props.goal ? [{ x: 'Ziel', y: props.goal }] : []}
      ruleStyle={{ color: small ? '#C8C8CE' : '#77777F', lineWidth: 1, dashArray: [3, 4] }}
      modifiers={[frame({ width, height })]} />
  ) : null);
  // Auf dem Dashboard ist die Kachel nur etwa 210 x 95 Punkte groß. Kurve und Zahl teilen sich die erste Zeile, der Text darunter hat die ganze Breite.
  const rows = (small) => (small ? (
    <VStack alignment="leading" spacing={2}>
      <HStack spacing={7}>
        {logo}
        {title(props.app ? 21 : props.dots ? 24 : 29)}
        <Spacer />
        {curve(42, 24, 2.5, true)}
      </HStack>
      {detail}
      {status(9, 7, true)}
    </VStack>
  ) : (
    <HStack spacing={10}>
      <VStack alignment="leading" spacing={3} modifiers={[layoutPriority(1)]}>
        <HStack spacing={8}>{logo}{title(props.app ? 24 : 32)}</HStack>
        {detail}
        {status(11, 8)}
      </VStack>
      <Spacer />
      {curve(60, 38, 3.5)}
    </HStack>
  ));
  const short = (
    <Text modifiers={[font({ size: 14, weight: 'bold' }), foregroundStyle(accent), monospacedDigit()]}>
      {props.short}
    </Text>
  );
  return {
    banner: <HStack modifiers={[padding({ all: 14 }), activityBackgroundTint('#1C1C1E')]}>{rows(false)}</HStack>,
    bannerSmall: <HStack modifiers={[padding({ horizontal: 14, vertical: 7 }), frame({ maxWidth: 9999, maxHeight: 9999 }), background(fill), activityBackgroundTint(fill)]}>{rows(true)}</HStack>,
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

/** Mit app zeigt die Kachel das Symbol der App: 'dark' oder 'light'. */
export function show(wish) {
  const props = wish.app ? { ...wish, logo: logoUri(wish.app) } : wish;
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
