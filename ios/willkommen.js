// Startkarten beim ersten Öffnen, später in den Einstellungen unter „Kurzanleitung“.
import { useRef, useState } from 'react';
import { ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaProvider, useSafeAreaInsets } from 'react-native-safe-area-context';
import Svg, { Circle, Line, Path, Rect, Text as SvgText } from 'react-native-svg';
import { GlassButton, useTheme } from './anzeige';
import { t } from './sprache';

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

function Level({ C }) {
  return (
    <>
      <Circle cx={130} cy={95} r={66} fill={C.inner} stroke={C.line} strokeWidth={4} />
      <Circle cx={130} cy={95} r={32} fill="none" stroke={C.line} strokeWidth={4} />
      <Path d="M130 78V22M112 40l18-20l18 20" stroke={C.blue} strokeWidth={8} strokeLinecap="round" strokeLinejoin="round" fill="none" />
      <Circle cx={130} cy={95} r={11} fill={ORANGE} />
      <Circle cx={190} cy={146} r={20} fill={GREEN} />
      <Path d="M181 147l7 7l12-14" stroke="#FFFFFF" strokeWidth={5} strokeLinecap="round" strokeLinejoin="round" fill="none" />
    </>
  );
}

function After({ C }) {
  return (
    <>
      <Path d="M36 24v132h192" stroke={C.line} strokeWidth={6} strokeLinecap="round" strokeLinejoin="round" fill="none" />
      <Path d="M44 148C84 96 134 62 220 44" stroke={C.blue} strokeWidth={9} strokeLinecap="round" fill="none" />
      <Path d="M44 150C92 110 142 84 220 72" stroke={ORANGE} strokeWidth={7} strokeLinecap="round" strokeDasharray="4 14" fill="none" />
      <SvgText x={176} y={134} fill={C.ink} fontSize={26} fontWeight="700" textAnchor="middle">−0,12 s</SvgText>
    </>
  );
}

function Ready() {
  return (
    <>
      <Rect x={30} y={34} width={200} height={122} rx={22} fill={GREEN} />
      <Circle cx={54} cy={62} r={6} fill="#FFFFFF" />
      <SvgText x={70} y={69} fill="#FFFFFF" fontSize={20} fontWeight="600">{t('Bereit')}</SvgText>
      <SvgText x={50} y={130} fill="#FFFFFF" fontSize={52} fontWeight="700">0</SvgText>
      <SvgText x={90} y={130} fill="#FFFFFF" fontSize={20} fontWeight="600">km/h</SvgText>
    </>
  );
}

function Drive({ C }) {
  return (
    <>
      <Path d="M36 58h188" stroke={C.soft} strokeWidth={4} strokeDasharray="2 12" strokeLinecap="round" />
      <Path d="M36 160C84 112 132 76 224 44" stroke={ORANGE} strokeWidth={12} strokeLinecap="round" fill="none" />
      <Circle cx={184} cy={58} r={11} fill={C.card} stroke={C.blue} strokeWidth={6} />
      <SvgText x={196} y={102} fill={C.ink} fontSize={30} fontWeight="700" textAnchor="middle">4,03 s</SvgText>
    </>
  );
}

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

const CARDS = [
  [Phone, 'Smartphone fixieren', 'Das Smartphone rutschfest befestigen, vorzugsweise in einer Halterung. Eigenbewegungen verfälschen die Messung.'],
  [Level, 'Kalibrierung', 'Die Ausrichtung wird im Stillstand automatisch bestimmt und beim Beschleunigen verfeinert. Manuell erfolgt sie über „Kalibrierung“ in der Statuszeile.'],
  [Ready, 'Messung starten', 'Das Smartphone nicht mehr bewegen und im Stillstand warten, bis „Bereit“ erscheint.'],
  [Drive, 'Messfahrt', 'Die Zeitmessung startet und endet automatisch. Messfahrten nur auf dafür zugelassenen und freien Strecken durchführen.'],
  [After, 'Auswertung', '„Fahrten“ enthält Zeiten und Diagramme, „Analyse“ den Vergleich zweier Fahrten und die Motordaten. Auswahl und Reihenfolge der Kacheln werden in den Einstellungen festgelegt.'],
  [Gear, 'Externe Geräte', 'Externes GPS (RaceBox, dragy) erhöht die Messgenauigkeit. Ein OBD-Adapter mit Bluetooth LE liefert Drehmoment, Ladedruck und Fehlercodes. Beides ist optional und wird unter „Geräte“ verbunden.'],
];

const HEAD = 64; // Kopf des Blatts, er liegt über dem Inhalt

/** sheet = als Blatt mit Kopf, sonst beim ersten Start über die ganze Seite */
function Cards({ onDone, sheet }) {
  const { C, s } = useTheme();
  const { bottom } = useSafeAreaInsets();
  const [width, setWidth] = useState(0);
  const [page, setPage] = useState(0);
  const pager = useRef(null);
  const last = page === CARDS.length - 1;
  return (
    <View style={{ flex: 1, paddingBottom: bottom + 12, paddingTop: sheet ? HEAD : 0 }} onLayout={(e) => setWidth(e.nativeEvent.layout.width)}>
      <ScrollView
        ref={pager} horizontal pagingEnabled showsHorizontalScrollIndicator={false} style={{ flex: 1 }}
        onScroll={(e) => width && setPage(Math.max(0, Math.min(CARDS.length - 1, Math.round(e.nativeEvent.contentOffset.x / width))))} scrollEventThrottle={32}>
        {width > 0 && CARDS.map(([Picture, title, detail], i) => (
          <ScrollView key={title} style={{ width }} contentContainerStyle={[styles.card, sheet && { paddingTop: 28 }]} accessibilityElementsHidden={i !== page} importantForAccessibility={i === page ? 'auto' : 'no-hide-descendants'}>
            <View style={[styles.picture, { backgroundColor: C.card }]}><Svg width={260} height={190}><Picture C={C} /></Svg></View>
            <Text accessibilityRole="header" style={[styles.title, { color: C.ink }]}>{t(title)}</Text>
            <Text style={[s.text, { textAlign: 'center', color: C.soft }]}>{t(detail)}</Text>
          </ScrollView>
        ))}
      </ScrollView>
      <View accessible accessibilityLabel={t('Seite {x} von {y}', { x: page + 1, y: CARDS.length })} style={styles.dots}>
        {CARDS.map((card, i) => <View key={card[1]} style={[styles.dot, { backgroundColor: i === page ? C.blue : C.line }]} />)}
      </View>
      <View style={{ paddingHorizontal: 16 }}>
        <GlassButton primary label={t(last ? 'Fertig' : 'Weiter')} onPress={() => (last ? onDone() : pager.current?.scrollTo({ x: width * (page + 1) }))} />
      </View>
    </View>
  );
}

export const Welcome = (props) => <SafeAreaProvider style={{ flex: 1 }}><Cards {...props} /></SafeAreaProvider>;

const styles = StyleSheet.create({
  card: { flexGrow: 1, alignItems: 'center', paddingHorizontal: 28, paddingTop: '14%', paddingBottom: 24, gap: 14 },
  picture: { borderRadius: 28, paddingVertical: 24, paddingHorizontal: 20, marginBottom: 10 },
  title: { fontSize: 28, fontWeight: '700', textAlign: 'center' },
  dots: { flexDirection: 'row', justifyContent: 'center', gap: 8, paddingVertical: 18 },
  dot: { width: 8, height: 8, borderRadius: 4 },
});
