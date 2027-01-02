// Tutorial in Karten: eines beim allerersten Öffnen, eines nach dem Freischalten von PRO. Beide stehen auch in den Einstellungen.
import { useRef, useState } from 'react';
import { Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaProvider, useSafeAreaInsets } from 'react-native-safe-area-context';
import Svg, { Circle, G, Line, Path, Rect, Text as SvgText } from 'react-native-svg';
import { GlassButton, ICONS, useTheme } from './anzeige';
import { decimal, t } from './sprache';

const ORANGE = '#FF9F0A';
const GREEN = '#1B7A35';

/** Kleine Zeichnungen, 260 mal 190. */
function Phone({ C }) {
  return (
    <>
      <Line x1={40} x2={220} y1={164} y2={164} stroke={C.line} strokeWidth={8} strokeLinecap="round" />
      <Path d="M108 164v-20h44v20" stroke={C.soft} strokeWidth={8} fill="none" strokeLinejoin="round" />
      <Rect x={92} y={22} width={76} height={126} rx={14} fill={C.inner} stroke={C.blue} strokeWidth={6} />
      <Path d="M106 118C116 90 132 72 154 60" stroke={ORANGE} strokeWidth={7} strokeLinecap="round" fill="none" />
      <Path d="M80 128v26M180 128v26" stroke={C.soft} strokeWidth={8} strokeLinecap="round" />
    </>
  );
}

/** Ein Zeichen der App, x und y sind seine Mitte */
const Sign = ({ name, x, y, color }) => (
  <G transform={`translate(${x - 13} ${y - 13})`}><Path d={ICONS[name]} stroke={color} strokeWidth={2.2} strokeLinecap="round" strokeLinejoin="round" fill="none" /></G>
);

// Zahnrad wie oben rechts in der App, dort kommt es von iOS
const COG = 'M6.4 13a6.6 6.6 0 1 0 13.2 0a6.6 6.6 0 1 0-13.2 0M10.6 13a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0-4.8 0M19.6 13L22.4 13M17.7 17.7L19.6 19.6M13 19.6L13 22.4M8.3 17.7L6.4 19.6M6.4 13L3.6 13M8.3 8.3L6.4 6.4M13 6.4L13 3.6M17.7 8.3L19.6 6.4';

const TABS = ['measure', 'speed', 'engine', 'runs'];

/** Unterer Rand der App mit den vier Reitern, tab ist hervorgehoben. Darüber liegt der Inhalt, 260 mal 130. */
function Screen({ C, tab, children }) {
  return (
    <>
      {children}
      <Rect x={10} y={142} width={240} height={46} rx={23} fill={C.inner} />
      {TABS.map((name, i) => (
        <G key={name}>
          {name === tab && <Rect x={18 + i * 57} y={146} width={53} height={38} rx={19} fill={C.button} />}
          <Sign name={name} x={44.5 + i * 57} y={165} color={name === tab ? '#FFFFFF' : C.soft} />
        </G>
      ))}
    </>
  );
}

const Ready = ({ C }) => (
  <Screen C={C} tab="measure">
    <Rect x={10} y={4} width={240} height={126} rx={22} fill={GREEN} />
    <Circle cx={36} cy={34} r={6} fill="#FFFFFF" />
    <SvgText x={50} y={41} fill="#FFFFFF" fontSize={20} fontWeight="600">{t('Bereit')}</SvgText>
    <SvgText x={30} y={106} fill="#FFFFFF" fontSize={56} fontWeight="700">0</SvgText>
    <SvgText x={72} y={106} fill="#FFFFFF" fontSize={20} fontWeight="600">km/h</SvgText>
  </Screen>
);

const Live = ({ C }) => (
  <Screen C={C} tab="speed">
    <Path d="M34 112a50 50 0 1 1 76 0" stroke={C.line} strokeWidth={9} strokeLinecap="round" fill="none" />
    <Path d="M34 112a50 50 0 0 1 56-79" stroke={ORANGE} strokeWidth={9} strokeLinecap="round" fill="none" />
    <SvgText x={72} y={90} fill={C.ink} fontSize={36} fontWeight="700" textAnchor="middle">86</SvgText>
    <SvgText x={72} y={110} fill={C.soft} fontSize={14} textAnchor="middle">km/h</SvgText>
    <Circle cx={188} cy={74} r={48} fill="none" stroke={C.line} strokeWidth={4} />
    <Circle cx={188} cy={74} r={24} fill="none" stroke={C.line} strokeWidth={4} />
    <Path d="M188 74v32" stroke={ORANGE} strokeWidth={6} strokeLinecap="round" />
    <Circle cx={188} cy={106} r={9} fill={ORANGE} />
  </Screen>
);

const Runs = ({ C }) => (
  <Screen C={C} tab="runs">
    {[['0-100 km/h', 4.03], ['80-120 km/h', 2.71], ['0-200 km/h', 14.66]].map(([name, v], i) => (
      <G key={name}>
        <Rect x={10} y={4 + i * 43} width={240} height={38} rx={12} fill={C.inner} />
        <SvgText x={24} y={28.5 + i * 43} fill={C.ink} fontSize={15}>{name}</SvgText>
        <SvgText x={236} y={29 + i * 43} fill={C.ink} fontSize={17} fontWeight="700" textAnchor="end">{`${decimal(v, 2)} s`}</SvgText>
      </G>
    ))}
  </Screen>
);

const Settings = ({ C }) => (
  <Screen C={C}>
    <Circle cx={28} cy={24} r={16} fill={C.blue} />
    <G transform="translate(18 14) scale(0.77)"><Path d={ICONS.car} stroke={C.card} strokeWidth={2.4} strokeLinecap="round" strokeLinejoin="round" fill="none" /></G>
    <Rect x={54} y={17} width={84} height={14} rx={7} fill={C.line} />
    <Circle cx={228} cy={24} r={22} fill={C.button} />
    <G transform="translate(215 11)"><Path d={COG} stroke="#FFFFFF" strokeWidth={2.4} strokeLinecap="round" fill="none" /></G>
    {[62, 98].map((y, i) => (
      <G key={y}>
        <Rect x={10} y={y} width={240} height={30} rx={11} fill={C.inner} />
        <Rect x={24} y={y + 10} width={i ? 74 : 104} height={10} rx={5} fill={C.line} />
        <Path d={`M230 ${y + 9}l6 6-6 6`} stroke={C.soft} strokeWidth={3} strokeLinecap="round" strokeLinejoin="round" fill="none" />
      </G>
    ))}
  </Screen>
);

function Gear({ C }) {
  return (
    <>
      <Rect x={24} y={76} width={92} height={74} rx={16} fill={C.inner} stroke={C.blue} strokeWidth={6} />
      <Path d="M52 58a26 26 0 0 1 36 0M40 42a44 44 0 0 1 60 0" stroke={C.blue} strokeWidth={6} strokeLinecap="round" fill="none" />
      <SvgText x={70} y={121} fill={C.ink} fontSize={22} fontWeight="700" textAnchor="middle">GPS</SvgText>
      <Path d="M150 76h86l-12 74h-62z" fill={C.inner} stroke={ORANGE} strokeWidth={6} strokeLinejoin="round" />
      <SvgText x={193} y={121} fill={C.ink} fontSize={22} fontWeight="700" textAnchor="middle">OBD</SvgText>
    </>
  );
}

const Car = ({ C }) => (
  <>
    <Rect x={14} y={38} width={160} height={108} rx={16} fill={C.inner} stroke={C.soft} strokeWidth={6} />
    <Rect x={28} y={52} width={132} height={80} rx={10} fill={C.button} />
    <SvgText x={94} y={84} fill="#FFFFFF" fontSize={14} textAnchor="middle">0-100 km/h</SvgText>
    <SvgText x={94} y={114} fill="#FFFFFF" fontSize={28} fontWeight="700" textAnchor="middle">{`${decimal(4.03, 2)} s`}</SvgText>
    <Path d="M204 66v-26h28v26M204 122v26h28v-26" stroke={C.soft} strokeWidth={6} strokeLinejoin="round" fill={C.line} />
    <Rect x={192} y={62} width={52} height={64} rx={16} fill={C.inner} stroke={C.blue} strokeWidth={6} />
    <SvgText x={218} y={101} fill={C.ink} fontSize={17} fontWeight="700" textAnchor="middle">{decimal(4, 1)}</SvgText>
  </>
);

const Engine = ({ C }) => (
  <Screen C={C} tab="engine">
    <Path d="M20 10v112h222" stroke={C.line} strokeWidth={5} strokeLinecap="round" strokeLinejoin="round" fill="none" />
    <Path d="M36 84C54 40 82 34 124 34S204 42 232 64" stroke={ORANGE} strokeWidth={7} strokeLinecap="round" fill="none" />
    <Path d="M36 110C86 92 136 44 186 24C204 17 220 20 232 28" stroke={C.blue} strokeWidth={7} strokeLinecap="round" fill="none" />
  </Screen>
);

const Report = ({ C }) => (
  <>
    <Rect x={66} y={10} width={120} height={170} rx={12} fill={C.inner} stroke={C.line} strokeWidth={4} />
    <Rect x={78} y={22} width={96} height={40} rx={8} fill={C.button} />
    <SvgText x={126} y={49} fill="#FFFFFF" fontSize={19} fontWeight="700" textAnchor="middle">{`${decimal(4.03, 2)} s`}</SvgText>
    <Path d="M82 108C104 84 134 76 170 72" stroke={ORANGE} strokeWidth={5} strokeLinecap="round" fill="none" />
    <Path d="M82 128h88M82 144h88M82 160h56" stroke={C.line} strokeWidth={6} strokeLinecap="round" />
    <Circle cx={196} cy={146} r={27} fill={C.button} />
    <Path d="M189 142h-5v17h24v-17h-5M196 151v-23M190 133l6-6 6 6" stroke="#FFFFFF" strokeWidth={3} strokeLinecap="round" strokeLinejoin="round" fill="none" />
  </>
);

const CARDS = {
  start: [
    [Phone, 'Vorbereiten', 'Das Smartphone rutschfest fixieren. Unter „Messen“ oben rechts das Ziel wählen, zum Beispiel 0-100 km/h.'],
    [Ready, 'Messen', '„Messung starten“ antippen und im Stand warten, bis „Bereit“ erscheint. Die Zeit startet beim Losfahren und endet am Ziel von selbst. Nur auf dafür zugelassenen und freien Strecken.'],
    [Live, 'Live', 'Geschwindigkeit, g-Kräfte und Höchstwerte in Echtzeit, auch ohne Messung.'],
    [Runs, 'Fahrten', 'Jede Messung wird gespeichert. Antippen zeigt Zeiten, Diagramme und Karte. Dort lässt sich auch eine Bezeichnung vergeben.'],
    [Settings, 'Einstellungen', 'Das Symbol oben rechts öffnet Fahrzeuge, Kacheln, Optik und dieses Tutorial. „Demo starten“ zeigt alle Funktionen ohne Fahrt.'],
  ],
  pro: [
    [Gear, 'Externe Geräte', 'In den Einstellungen unter „Geräte“ verbinden: RaceBox oder dragy für genaueres GPS, OBD-Adapter (Bluetooth LE) für Drehmoment, Ladedruck und Fehlercodes.'],
    [Car, 'CarPlay und Apple Watch', 'Nullhundert in CarPlay oder auf der Uhr öffnen: Messung starten und beenden, Ziel wechseln, Ergebnisse ansehen. Das iPhone bleibt fixiert.'],
    [Engine, 'Analyse', '„Fahrt“ zeigt Leistungskurve, Motorzustand und Schaltpunkte (mit OBD-Adapter), „Vergleich“ zwei Fahrten übereinander, „Tools“ Berechnungen und Fehlercodes.'],
    [Report, 'Teilen', 'Das Symbol steht oben rechts in jeder Fahrt und im Vergleich: Bericht als PDF oder interaktiver Link, Messwerte als CSV.'],
  ],
};

const HEAD = 64; // Kopf des Blatts, er liegt über dem Inhalt

/** pro = Karten zu den Funktionen von PRO. onDone kommt nach der letzten Karte und beim Überspringen. */
function Cards({ pro, onDone }) {
  const cards = CARDS[pro ? 'pro' : 'start'];
  const { C, s } = useTheme();
  const { bottom } = useSafeAreaInsets();
  const [width, setWidth] = useState(0);
  const [page, setPage] = useState(0);
  const pager = useRef(null);
  const last = page === cards.length - 1;
  return (
    <View style={{ flex: 1, paddingBottom: bottom + 12, paddingTop: HEAD }} onLayout={(e) => setWidth(e.nativeEvent.layout.width)}>
      <ScrollView
        ref={pager} horizontal pagingEnabled showsHorizontalScrollIndicator={false} style={{ flex: 1 }}
        onScroll={(e) => width && setPage(Math.max(0, Math.min(cards.length - 1, Math.round(e.nativeEvent.contentOffset.x / width))))} scrollEventThrottle={32}>
        {width > 0 && cards.map(([Picture, title, detail], i) => (
          <ScrollView key={title} style={{ width }} contentContainerStyle={styles.card} accessibilityElementsHidden={i !== page} importantForAccessibility={i === page ? 'auto' : 'no-hide-descendants'}>
            <View style={[styles.picture, { backgroundColor: C.card }]}><Svg width={260} height={190}><Picture C={C} /></Svg></View>
            <Text accessibilityRole="header" style={[styles.title, { color: C.ink }]}>{t(title)}</Text>
            <Text style={[s.text, { textAlign: 'center', color: C.soft }]}>{t(detail)}</Text>
          </ScrollView>
        ))}
      </ScrollView>
      <View accessible accessibilityLabel={t('Seite {x} von {y}', { x: page + 1, y: cards.length })} style={styles.dots}>
        {cards.map((card, i) => <View key={card[1]} style={[styles.dot, { backgroundColor: i === page ? C.blue : C.line }]} />)}
      </View>
      <View style={{ paddingHorizontal: 16 }}>
        <GlassButton primary label={t(last ? 'Fertig' : 'Weiter')} onPress={() => (last ? onDone() : pager.current?.scrollTo({ x: width * (page + 1) }))} />
      </View>
      {/* Auf der letzten Karte bleibt der Platz frei, damit „Fertig“ nicht springt */}
      <Pressable accessibilityRole="button" disabled={last} onPress={onDone} accessibilityElementsHidden={last} importantForAccessibility={last ? 'no-hide-descendants' : 'auto'} style={({ pressed }) => [styles.skip, { opacity: last ? 0 : pressed ? 0.5 : 1 }]}>
        <Text style={s.link}>{t('Überspringen')}</Text>
      </Pressable>
    </View>
  );
}

export const Welcome = (props) => <SafeAreaProvider style={{ flex: 1 }}><Cards {...props} /></SafeAreaProvider>;

const styles = StyleSheet.create({
  card: { flexGrow: 1, alignItems: 'center', paddingHorizontal: 28, paddingTop: 28, paddingBottom: 24, gap: 14 },
  picture: { borderRadius: 28, paddingVertical: 24, paddingHorizontal: 20, marginBottom: 10 },
  title: { fontSize: 28, fontWeight: '700', textAlign: 'center' },
  dots: { flexDirection: 'row', justifyContent: 'center', gap: 8, paddingVertical: 18 },
  skip: { alignItems: 'center', justifyContent: 'center', minHeight: 44, marginTop: 6 },
  dot: { width: 8, height: 8, borderRadius: 4 },
});
