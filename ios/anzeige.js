// Farben, Bausteine, Verlaufskurve und Live-Anzeige
import { GlassView, isGlassEffectAPIAvailable, isLiquidGlassAvailable } from 'expo-glass-effect';
import { createContext, useContext, useEffect, useLayoutEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react';
import {
  Alert, Animated, Easing, AppState, Appearance, Image, PanResponder, Pressable, ScrollView, StyleSheet, Switch, Text, View, useColorScheme, useWindowDimensions,
} from 'react-native';
import { SafeAreaProvider, useSafeAreaInsets } from 'react-native-safe-area-context';
import Svg, { Circle, Defs, G, Line, LinearGradient, Path, Polyline, Rect, Stop, Text as SvgText } from 'react-native-svg';
import { photoUri } from './bilder';
import { PS_PER_KW, directPedal, fine, fromUnit, speedDigits, powerName, toPower, obdShown, obdUnit, shown, toUnit, turnsOf, unitName, withFriction } from './einheit';
import { COLORS } from './garage';
import { NO_MAX } from './hoechstwerte';
import { LOW_VALUES, VALUES } from './obd';
import { curveMarks, sec } from './laeufe';
import { GPS_KINDS } from './geraete';
import { SystemIcon } from './symbol';
import { pedalShare } from './pedal';
import { distanceText } from './strecke';
import { gpsHz, hz } from './takt';
import { outline, reach } from './gkarte';
import { Grip } from './griff';
import { Switcher } from './umschalter';
import { decimal, t, unitText } from './sprache';

/** Höhe des Streifens unter der Titelleiste, in dem die Messanzeige läuft. Die Kacheln beginnen erst darunter. */
export const BAND = 14;

// Blätter haben im dunklen Design dieselben Farben wie die Seiten. bar ist ihr Kopf, im hellen Design sind sie leicht grau mit weißen Kacheln.
const SHEET = { ground: '#000000', card: '#1C1C1E', inner: '#2C2C2E', line: '#38383A', track: '#3A3A3C', bar: '#1C1C1E' };
// In Variante 2 ist der Hintergrund das Grau und die Kachel dunkler
const SHEET2 = { ...SHEET, ground: '#1C1C1E', card: '#000000', inner: '#1C1C1E', bar: '#2C2C2E' };
const SHEET_LIGHT = '#F4F4F8';
export const THIN = StyleSheet.hairlineWidth * 2; // alle Trennlinien
/** Mischt zu einer Farbe wie #1E1F21 einen Anteil Weiß. */
const lighter = (color, share) => `#${[1, 3, 5].map((i) => Math.round(parseInt(color.slice(i, i + 2), 16) * (1 - share) + 255 * share).toString(16).padStart(2, '0')).join('')}`;
export const Layer = createContext(false);

// Flächen in Stufen wie auf gruppierten Seiten von iOS: ground = Hintergrund, card = Kachel, inner = Kachel in der Kachel
const LIGHT = {
  ground: '#EEEEF3', card: '#FFFFFF', inner: '#EEEEF3', bar: '#FBFBFD', line: '#DADAE0', ink: '#111113', soft: '#66666B',
  blue: '#0060DF', button: '#0060DF', good: '#1B7A35', bad: '#C4281C', delete: '#D92D20', ghost: '#A9A9B0', track: '#DADAE0', thumb: '#FFFFFF', faint: '#5C5C62', record: '#E0281C', within: '#F28A00', reached: '#1B9E3F', off: '#C9C9D0', live: '#00B341', lost: '#FF1A12',
};
const DARK = {
  ground: '#000000', card: '#1C1C1E', inner: '#2C2C2E', bar: '#111113', line: '#38383A', ink: '#FFFFFF', soft: '#A5A5AD',
  blue: '#4C9BFF', button: '#0060DF', good: '#32D76B', bad: '#FF6961', delete: '#D92D20', ghost: '#77777F', track: '#3A3A3C', thumb: '#17171A', faint: '#B9B9C0', record: '#FF453A', within: '#FF9F0A', reached: '#32D76B', off: '#48484C', live: '#1FE066', lost: '#FF3B30',
};
// Variante 1 wie in den Apps von Apple: weißer oder schwarzer Hintergrund mit grauen Kacheln. Variante 2 tauscht beides.
const WHITE = { ...LIGHT, ground: LIGHT.card, card: LIGHT.ground, inner: LIGHT.card, line: '#CCCCD4', track: '#D0D0D7' };
const DARK2 = { ...DARK, ground: DARK.card, card: DARK.ground, inner: DARK.card, line: '#2C2C2E' };
export const tabular = { fontVariant: ['tabular-nums'] };
export const gText = (v) => sec(Math.abs(v));

const makeStyles = (C) => StyleSheet.create({
  heading: { color: C.ink, fontSize: 20, fontWeight: '700', paddingHorizontal: 4, marginTop: 10 },
  card: { backgroundColor: C.card, borderRadius: 26, borderCurve: 'continuous', paddingHorizontal: 20, paddingVertical: 18 },
  list: { backgroundColor: C.card, borderRadius: 26, borderCurve: 'continuous', paddingHorizontal: 20, paddingVertical: 2, overflow: 'hidden' },
  row: { minHeight: 52, flexDirection: 'row', alignItems: 'center', gap: 10 },
  divider: { borderTopWidth: THIN, borderTopColor: C.line },
  strong: { color: C.ink, fontSize: 17, fontWeight: '600' },
  text: { color: C.ink, fontSize: 17 },
  soft: { color: C.soft, fontSize: 15 },
  number: { color: C.ink, fontSize: 20, fontWeight: '600', ...tabular },
  link: { color: C.blue, fontSize: 17 },
});
const theme = (C) => ({ C, s: makeStyles(C) });
// Hintergrundfarben zur Auswahl als [Schlüssel, Name, hell, dunkel, Farben der Kacheln dazu im dunklen Design]. Sonst bleiben Kacheln und Schrift gleich.
export const GROUNDS = [
  ['', 'Standard'],
  ['gray', 'Grau', '#DEDFE3', '#1C1C1E', { card: '#2C2C2E', inner: '#3A3A3C', bar: '#1C1C1E', line: '#404043', track: '#48484A' }],
  ['blue', 'Blau', '#DCE6F7', '#0A1932'],
  ['green', 'Grün', '#DCEBE0', '#0B2316'],
  ['violet', 'Violett', '#E7E0F4', '#1B1232'],
  ['red', 'Rot', '#F6E0DD', '#2C1013'],
  ['sand', 'Sand', '#F0E7D6', '#261D0F'],
];
const themes = new Map();
function themeFor(dark, second, chosen, up, whole) {
  const ground = whole ? chosen : ''; // sonst färbt die Wahl nur den Kopf der Seiten
  const key = `${dark}${second}${ground}${up}`;
  if (!themes.has(key)) {
    const [, , light, night, tiles] = GROUNDS.find(([k]) => k === ground) ?? [];
    const own = dark ? night : light;
    // Auf farbigem Grund sind die Kacheln im hellen Design weiß
    const base = dark ? (second && !up ? DARK2 : DARK) : (own ? !second : second) ? LIGHT : WHITE;
    // Blätter liegen eine Stufe höher, Variante 1 und 2 unterscheiden sich dort genauso
    const tint = (steps) => (own ? Object.fromEntries(Object.entries(steps).map(([name, share]) => [name, lighter(own, share)])) : null);
    if (!up) themes.set(key, theme(own ? { ...base, ground: own, ...(dark ? tiles : null) } : base));
    else if (!dark) themes.set(key, theme({ ...base, ground: own ? lighter(own, 0.25) : second ? SHEET_LIGHT : base.ground }));
    else if (second) themes.set(key, theme({ ...base, ...SHEET2, ...tint({ ground: 0.14, card: 0.05, inner: 0.14, line: 0.25, track: 0.31, bar: 0.18 }) }));
    else themes.set(key, theme({ ...base, ...SHEET, ...tint({ ground: 0, card: 0.11, inner: 0.18, line: 0.25, track: 0.25, bar: 0.11 }) }));
  }
  return themes.get(key);
}
/** Farbe der Umschalter: Grau, Blau oder passend zum gewählten Hintergrund */
export const SWITCHERS = [['gray', 'Grau'], ['blue', 'Blau'], ['ground', 'Hintergrund']];
/** Fläche und Schrift des Gewählten im Umschalter, hell und dunkel. Ohne eigene Farbe bleibt er grau. */
const PICKED = {
  blue: [['#D3E4FD', '#004FC0'], ['#0B3F8F', '#FFFFFF']],
  green: [['#CDEBD6', '#14602B'], ['#1B5A33', '#FFFFFF']],
  violet: [['#E0D5F6', '#5B34A8'], ['#4A348F', '#FFFFFF']],
  red: [['#F9D8D3', '#9E281C'], ['#7A2A30', '#FFFFFF']],
  sand: [['#F1E0BC', '#6E4A00'], ['#685020', '#FFFFFF']],
};
export const DESIGNS = [['auto', 'Automatisch'], ['light', 'Hell'], ['dark', 'Dunkel']];
/** Gilt auch für Leisten, Menüs und Karten von iOS. auto folgt dem iPhone. */
export const setDesign = (design) => Appearance.setColorScheme(design);
let flat = '    '; // Variante, Hintergrund und Farbe der Umschalter, dazu, ob der Hintergrund ganz gefärbt ist, etwa "2 sand blue whole"
const waiting = new Set();
/** Variante 1 oder 2, siehe WHITE, Hintergrund aus GROUNDS, switcher aus SWITCHERS. whole färbt die ganze Seite, sonst nur den Kopf. Mit clear scheint der Inhalt oben durch. */
export function setFlat(second, ground, switcher, whole, clear) {
  const next = `${second ? 2 : ''} ${ground} ${switcher === 'ground' ? ground : switcher} ${whole ? 'whole' : ''} ${clear ? 'clear' : ''}`;
  if (next === flat) return;
  flat = next;
  waiting.forEach((f) => f());
}
const onSwap = (f) => {
  waiting.add(f);
  return () => waiting.delete(f);
};
/** Farben und Stile passend zu Hell oder Dunkel und zur Ebene, siehe Layer. */
export function useTheme() {
  const dark = useColorScheme() === 'dark';
  const [second, ground, tone, whole, clear] = useSyncExternalStore(onSwap, () => flat, () => flat).split(' ');
  const own = GROUNDS.find(([k]) => k === ground);
  // head = Farbe für den Kopf der Seiten, null ohne eigene
  return { ...themeFor(dark, !!second, ground, useContext(Layer), !!whole), dark, picked: PICKED[tone]?.[dark ? 1 : 0] ?? null, head: (!whole && own?.[dark ? 3 : 2]) || null, clear: !!clear };
}

export const ICONS = {
  edit: 'M5 21l1.2-4.8L17.5 4.9a2.1 2.1 0 0 1 3 0l.6.6a2.1 2.1 0 0 1 0 3L9.8 19.8zM15.5 7l3.5 3.5',
  star: 'M13 3.5l2.9 6.1 6.6.9-4.8 4.6 1.2 6.6-5.9-3.2-5.9 3.2 1.2-6.6L3.5 10.5l6.6-.9z',
  measure: 'M4.5 15a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0M13 15v-4.5M10.5 3h5M13 3v3.5',
  check: 'M5 13.5l5.5 5.5l11-12',
  speed: 'M5 20a10 10 0 1 1 16 0M13 14l4-5',
  engine: 'M8 9V6.5h7V9M11.5 6.5V4M9 4h5M6.5 9h9l2.5 3h2.5v-2h2v9h-2v-2H18l-2.5 3H9l-2.5-3zM6.5 14h-3M3.5 11v6',
  runs: 'M9 7h12M9 13h12M9 19h12M4.5 7h.01M4.5 13h.01M4.5 19h.01',
  settings: 'M4 8h9M19 8h3M4 18h3M13 18h9M13.4 8a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0-5.2 0M7.4 18a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0-5.2 0',
  route: 'M7 20.5a2.5 2.5 0 1 0 0-5a2.5 2.5 0 0 0 0 5M19 10.5a2.5 2.5 0 1 0 0-5a2.5 2.5 0 0 0 0 5M9.5 18h7a3.5 3.5 0 0 0 0-7h-7a3 3 0 0 1 0-6H16',
  next: 'M10 7l6 6-6 6',
  back: 'M16 7l-6 6 6 6',
  play: 'M8 5v16l12-8z',
  pause: 'M9 6v14M17 6v14',
  car: 'M4 17.5v-4.5l2.4-5.5h13.2L22 13v4.5zM4 13h18M7 17.5v2.5M19 17.5v2.5',
  guest: 'M13 12.5a4.2 4.2 0 1 0 0-8.4a4.2 4.2 0 0 0 0 8.4M5 21.5c.8-4 3.8-6 8-6s7.2 2 8 6',
};
export function Icon({ name, color, size = 26, filled }) {
  if (SystemIcon && SystemIcon.has(name)) return <SystemIcon name={name} color={color} size={size} />;
  return (
    <Svg width={size} height={size} viewBox="0 0 26 26">
      <Path d={ICONS[name]} fill={filled ? color : 'none'} stroke={color} strokeWidth={2.2} strokeLinecap="round" strokeLinejoin="round" />
    </Svg>
  );
}

/** Rundes Profilbild: eigenes Foto, sonst ein Auto auf der gewählten Farbe. Ohne Auto ein Gast. uri zeigt ein noch nicht gesichertes Foto. */
export function Avatar({ car, size, uri }) {
  const { C } = useTheme();
  const photo = uri ?? (car?.photo ? photoUri(car.photo) : null);
  const [broken, setBroken] = useState(null);
  const round = { width: size, height: size, borderRadius: size / 2 };
  if (photo && photo !== broken) return <Image source={{ uri: photo }} onError={() => setBroken(photo)} style={round} />;
  return (
    <View style={[round, styles.avatar, { backgroundColor: car?.color ?? COLORS[0] }]}>
      <Icon name={car ? 'car' : 'guest'} color="#FFFFFF" size={size * 0.6} />
    </View>
  );
}

/** Rand um das Profilbild, ab iOS 26 aus Glas wie bei den Knöpfen daneben. */
function Ring({ children }) {
  const { C } = useTheme();
  return GLASS ? <GlassView style={styles.ring}>{children}</GlassView> : <View style={[styles.ring, { borderWidth: 1, borderColor: C.line, backgroundColor: C.card }]}>{children}</View>;
}

/** Kopf einer Seite: Name, davor auf Wunsch das Profilbild zum Umschalten. Mit dem Ring ist es so groß wie die Knöpfe rechts. profile = { car, name, hint } */
export function PageTitle({ title, profile, onPress }) {
  const { C } = useTheme();
  return (
    <View style={styles.head}>
      {profile && (
        <Pressable accessibilityRole="button" accessibilityLabel={`${profile.hint} ${profile.name}`} onPress={onPress} hitSlop={4}>
          <Ring><Avatar car={profile.car} size={37} /></Ring>
        </Pressable>
      )}
      <Text accessibilityRole="header" numberOfLines={1} maxFontSizeMultiplier={1.15} style={[styles.title, { color: C.ink }]}>{title}</Text>
    </View>
  );
}

/** Hintergrund in der Farbe der Seite, der bei solid (0 bis 1) anfängt auszulaufen. Darunter rollt der Inhalt weg. top = Abstand von oben, soft = Stelle, ab der fast nichts mehr deckt */
export function Veil({ height, solid, top = 0, soft }) {
  const { C, clear } = useTheme();
  if (clear) return null;
  return (
    <View pointerEvents="none" style={{ position: 'absolute', top, left: 0, right: 0, height }}>
      <Svg width="100%" height={height}>
        <Defs>
          <LinearGradient id="veil" x1="0" y1="0" x2="0" y2="1">
            {/* react-native-svg verträgt hier keinen leeren Eintrag */}
            {[[solid, 1], [soft ?? solid, soft ? 0.15 : 1], [1, 0]].map(([at, cover], i) => <Stop key={i} offset={at} stopColor={C.ground} stopOpacity={cover} />)}
          </LinearGradient>
        </Defs>
        <Rect width="100%" height={height} fill="url(#veil)" />
      </Svg>
    </View>
  );
}

const SOFT = 14; // So weit läuft der Inhalt unter einem gefärbten Kopf aus

/** Kopf einer Seite hinter Titelleiste und Messanzeige, darunter rollt der Inhalt weg: gefärbt oder in der Farbe der Seite mit weicher Kante. */
export function Head() {
  return <SafeAreaProvider pointerEvents="none" style={styles.headRoom}><HeadFill /></SafeAreaProvider>;
}
function HeadFill() {
  const { head, clear } = useTheme();
  const { top } = useSafeAreaInsets(); // mit Titelleiste, dafür der eigene Provider
  const height = top + BAND;
  if (!head) return <Veil height={height} solid={(top - 6) / height} />;
  // Der Inhalt läuft unter der Kante aus, statt hart abgeschnitten zu werden. Gedeckt scheint er nur minimal durch.
  return (
    <>
      <View style={{ height, backgroundColor: head, opacity: clear ? 0.45 : 0.97 }} />
      <Veil top={height} height={SOFT} solid={0.1} soft={0.6} />
    </>
  );
}

/** Feine Trennlinie in einer Karte. */
export function Rule({ style }) {
  const { C } = useTheme();
  return <View style={[{ height: THIN, backgroundColor: C.line }, style]} />;
}

/** Kleine Kachel mit einem Wert, auf Wunsch mit dem Maximum oder einem Zusatz (sub) darunter und noch einem (more). Mit onPress lässt sie sich auswählen. turns = { at, count, next } wechselt per Tipp die Darstellung, die Punkte zeigen die Auswahl. Lässt sie sich auch auswählen, wählt der erste Tipp, die weiteren wechseln und der letzte wählt wieder ab. */
export function Tile({ label, value, unit, min, max, sub, more, selected, onPress: choose, turns, big, size = big ? 25 : 20, inner }) {
  const small = big ? 14 : 12;
  const { C, s } = useTheme();
  const below = sub ?? (max === undefined ? undefined : [min !== undefined && t('min. {x}', { x: min }), t('max. {x}', { x: max })].filter(Boolean).join(' · '));
  const onPress = !turns ? choose : !choose ? turns.next : () => {
    if (!selected || turns.at === turns.count - 1) choose();
    if (selected) turns.next();
  };
  const Frame = onPress ? Pressable : View;
  // Die Punkte stehen unten rechts in der letzten Zeile, so hat die Zahl die ganze Breite
  const last = more !== undefined ? 'more' : below !== undefined ? 'below' : 'value';
  const line = (key, content) => (turns && key === last ? (
    <View style={{ flexDirection: 'row', alignItems: 'flex-end', gap: 6 }}>
      <View style={{ flex: 1 }}>{content}</View>
      <View style={{ flexDirection: 'row', gap: 3, paddingBottom: 5 }}>
        {Array.from({ length: turns.count }, (_, i) => <View key={i} style={{ width: 5, height: 5, borderRadius: 3, backgroundColor: i === turns.at ? C.blue : C.ghost }} />)}
      </View>
    </View>
  ) : content);
  const note = (text) => <Text numberOfLines={1} adjustsFontSizeToFit minimumFontScale={0.75} style={[tabular, { color: C.soft, fontSize: inner ? small : 15 }]}>{text}</Text>;
  return (
    <Frame
      {...(choose ? { onPress, accessibilityRole: 'radio', accessibilityState: { selected: !!selected } } : onPress ? { onPress, accessibilityRole: 'button' } : null)}
      style={[
        styles.tile, inner ? { backgroundColor: C.inner } : { backgroundColor: C.card, borderRadius: 20, padding: 14 },
        big && styles.tileBig, choose && { borderWidth: 2, borderColor: selected ? C.blue : 'transparent', paddingHorizontal: 8, paddingVertical: 7 },
      ]}>
      <Text numberOfLines={1} adjustsFontSizeToFit minimumFontScale={0.75} style={[s.soft, { fontSize: inner ? small : 15 }, selected && { color: C.blue, fontWeight: '600' }]}>{label}</Text>
      {line('value', (
        <Text numberOfLines={1} adjustsFontSizeToFit style={{ color: C.ink, fontSize: size, fontWeight: '600', ...tabular }}>
          {value}{unit ? <Text style={{ fontSize: big ? 14 : 13, fontWeight: '400', color: C.soft }}> {unit}</Text> : null}
        </Text>
      ))}
      {below !== undefined && line('below', note(below))}
      {more !== undefined && line('more', note(more))}
    </Frame>
  );
}

/** Kacheln in gleich breiten Spalten. items = [{ label, value, unit }] */
export function Tiles({ items, columns = 2, ...rest }) {
  const rows = [];
  for (let i = 0; i < items.length; i += columns) rows.push(items.slice(i, i + columns));
  return (
    <View style={{ gap: 8 }}>
      {rows.map((row) => (
        <View key={row[0].id ?? row[0].label} style={{ flexDirection: 'row', gap: 8 }}>
          {row.map(({ id, ...item }) => <Tile key={id ?? item.label} {...item} {...rest} />)}
          {Array.from({ length: columns - row.length }, (_, i) => <View key={i} style={styles.tile} />)}
        </View>
      ))}
    </View>
  );
}

/** Fahrwerte vom Handy oder dem GPS-Gerät */
export const FORCES = { speed: 'Geschwindigkeit', gas: 'Beschleunigung längs', brake: 'Verzögerung längs', side: 'Beschleunigung quer' };
/** Was sich davon auswählen lässt: nach der Fahrt (SEEN) und beim Messen (LIVE). Beschleunigung und Verzögerung teilen sich eine Kachel, ebenso links und rechts. */
export const SEEN = { speed: 'Geschwindigkeit', gas: 'Beschl./Verzög. längs', side: 'Beschleunigung quer' };
export const LIVE = { ...SEEN, way: 'Strecke', slope: 'Steigung', power: 'Leistung (geschätzt)' };
/** Gewählte Werte einzeln, für Listen und Tabellen */
export const single = (keys) => keys.flatMap((key) => (key === 'gas' ? ['gas', 'brake'] : [key])).filter((key) => FORCES[key]);

/** Was die Kachel nacheinander zeigt: längs zuerst, was zum Ziel passt, quer zuerst die Seite mit dem höheren Wert. */
export const sidesFirst = (key, max, main) => (key === 'gas' ? (main?.brakes ? ['brake', 'gas'] : ['gas', 'brake']) : (max.right ?? 0) > (max.left ?? 0) ? ['right', 'left'] : ['left', 'right']);

const turned = { gas: 0, side: 0 }; // so oft angetippt, gilt für „Messen“ und „Live“

/** Die gewünschten Fahrwerte in der Reihenfolge von keys: groß der aktuelle Wert, darunter das Maximum aus max = { speed in km/h, gas, brake, left, right }. main = Ziel der Messung. */
export function forceTiles(live, max, keys, main) {
  // Der Sensor ist schneller als das GPS, von dem die Maxima kommen. Darum liegt das Maximum nie unter dem aktuellen Wert.
  const pulls = { gas: live.forward, brake: -live.forward, left: -live.right, right: live.right };
  const force = (key) => {
    const order = sidesFirst(key, max, main);
    const shownKey = order[turned[key]];
    const now = Math.max(0, pulls[shownKey]);
    const high = Math.max(max[shownKey] ?? 0, live.aligned ? now : 0);
    const most = t('max. {x}', { x: high > 0.005 ? gText(high) : '–' });
    return {
      id: key, label: t(FORCES[shownKey] ?? FORCES.side), value: live.aligned ? gText(now) : '–', unit: 'g', sub: key === 'side' ? `${t(shownKey === 'left' ? 'links' : 'rechts')}, ${most}` : most,
      turns: { at: turned[key], count: 2, next: () => { turned[key] = 1 - turned[key]; } }, // Die Seite liest ohnehin laufend neu
    };
  };
  const speed = Math.max(max.speed, live.gps ? live.kmh : 0);
  const make = {
    speed: () => ({ label: t(FORCES.speed), value: live.gps ? fine(live.kmh) : '–', unit: unitName(), max: speed > 0 ? fine(speed) : '–' }),
    gas: () => force('gas'), side: () => force('side'),
    way: () => {
      // Beim Messen zählt die Strecke ab Beginn des Messbereichs, sonst seit dem Zurücksetzen
      const [value, unit] = live.measuring ? (live.covered === null ? ['–', 'm'] : distanceText(live.covered).split(' ')) : distanceText(live.trip.meters).split(' ');
      return { label: t(LIVE.way), value, unit, sub: t(live.measuring ? 'im Messbereich' : 'seit Zurücksetzen') };
    },
    slope: () => {
      const { grade, range } = live.hill;
      return { label: t(LIVE.slope), value: grade === null ? '–' : `${grade <= -0.0005 ? '−' : ''}${decimal(Math.abs(grade) * 100, 1)}`, unit: '%', sub: t(range ? 'im Messbereich' : 'aktuell') };
    },
    power: () => {
      const { now, peak } = live.effort;
      return now === null && !peak ? { label: t(LIVE.power), value: '–', unit: powerName(), sub: t(live.aligned ? 'Fahrzeuggewicht fehlt' : 'Kalibrierung fehlt') }
        : { label: t(LIVE.power), value: now === null ? '–' : `${Math.round(toPower(now * PS_PER_KW))}`, unit: powerName(), max: peak ? `${Math.round(toPower(peak * PS_PER_KW))}` : '–', turns: turnsOf('power', false) };
    },
  };
  return keys.filter((key) => make[key]).map((key) => make[key]());
}

const higher = (a, b) => (a === undefined || b > a ? b : a);
/** Fahrzeugdaten des OBD-Adapters, leer ohne. Was gerade fehlt, steht als Strich. */
const lower = (a, b) => (a === undefined || b < a ? b : a);
export const obdTiles = ({ obd }, max = obd?.max ?? {}, min = obd?.min ?? {}, gross = obd?.gross ?? {}) => (obd?.keys ?? []).map((key) => {
  const { name, unit, digits } = VALUES[key];
  // Beim angelernten Gaspedal der Pedalweg, nach dem Antippen der Wert vom Auto
  const taught = key === 'pedal' ? obd.taught : null;
  const share = (v) => (taught && v !== undefined && !directPedal() ? pedalShare(taught, v) : v);
  const text = (v) => (v === undefined ? '–' : decimal(obdShown(key, share(v)), digits).replace('-', '−'));
  const full = higher(gross[key], obd.gross?.[key] ?? -Infinity);
  const whole = full > 0 && withFriction();
  return { label: t(name), value: text(whole ? obd.full?.[key] ?? obd.now[key] : obd.now[key]), unit: obdUnit(key, unitText(unit)), max: text(whole ? full : higher(max[key], obd.max[key])), more: taught ? pedalLine() : frictionLine(full), turns: turnsOf(key, full > 0, taught), ...(LOW_VALUES.includes(key) ? { min: text(lower(min[key], obd.min?.[key])) } : null) };
});

const pedalLine = () => t(directPedal() ? 'Wert über OBD' : 'Pedalweg');

/** Ob der Wert die Reibung im Motor enthält. gross = Wert samt Reibung, ohne ihn gibt es keine Wahl. */
const frictionLine = (gross) => (gross > 0 ? t(withFriction() ? 'inkl. Reibung' : 'abzgl. Reibung') : undefined);

/** Höchste Fahrzeugdaten eines Laufs oder einer Fahrt, bei manchen mit dem niedrigsten Wert darunter. Drehmoment und Leistung lassen sich umschalten, siehe turnsOf. */
export const obdPeakTiles = (high, low = {}, gross = {}, taught = null) => Object.entries(high).map(([key, v]) => (
  { id: key, label: t(VALUES[key].name), value: decimal(obdShown(key, key === 'pedal' && taught && !directPedal() ? pedalShare(taught, v) : gross[key] > 0 && withFriction() ? gross[key] : v), VALUES[key].digits).replace('-', '−'), unit: obdUnit(key, unitText(VALUES[key].unit)), turns: turnsOf(key, gross[key] > 0, taught), ...(low[key] === undefined ? null : { sub: t('min. {x}', { x: decimal(low[key], VALUES[key].digits).replace('-', '−') }) }), ...(gross[key] > 0 ? { sub: frictionLine(gross[key]) } : null), ...(key === 'pedal' && taught ? { sub: pedalLine() } : null) }
));

/** Zwei oder vier Kacheln stehen zu zweit, eine allein, sonst zu dritt. */
export const columnsFor = (count) => (count === 1 ? 1 : 2);

/** Antippbare Zeile in einer Karte. */
export function LinkRow({ label, onPress, first, danger }) {
  const { C, s } = useTheme();
  return (
    <Pressable
      accessibilityRole="button" onPress={onPress}
      style={({ pressed }) => [s.row, !first && s.divider, pressed && { opacity: 0.5 }]}>
      <Text style={[s.link, { flexShrink: 1 }, danger && { color: C.bad }]}>{label}</Text>
    </Pressable>
  );
}

export function SwitchRow({ label, detail, value, onChange, first }) {
  const { C, s } = useTheme();
  return (
    <View style={[s.row, { minHeight: 56 }, !first && s.divider]}>
      {detail ? (
        <View style={{ flex: 1, paddingVertical: 10 }}>
          <Text style={s.text}>{label}</Text>
          <Text style={[s.soft, { fontSize: 15 }]}>{detail}</Text>
        </View>
      ) : <Text style={[s.text, { flex: 1 }]}>{label}</Text>}
      <Switch
        accessibilityLabel={label} value={value} onValueChange={onChange} style={{ alignSelf: 'center' } /* React Native setzt sonst flex-start */}
        trackColor={{ true: C.button, false: C.off }} />
    </View>
  );
}

/** Glas gibt es ab iOS 26. Dann sind auch die Leisten durchsichtig. */
export const GLASS = isLiquidGlassAvailable() && isGlassEffectAPIAvailable();

/** Großer Knopf aus Glas, vor iOS 26 als normale Fläche. */
export function GlassButton({ label, onPress, primary }) {
  const { C } = useTheme();
  return (
    <GlassView
      isInteractive tintColor={primary ? C.button : undefined}
      style={[styles.glass, !GLASS && [styles.flat, { backgroundColor: primary ? C.button : C.card }]]}>
      <Pressable accessibilityRole="button" onPress={onPress} style={styles.glassInner}>
        <Text style={{ color: primary ? '#FFFFFF' : C.ink, fontSize: 17, fontWeight: '600' }}>{label}</Text>
      </Pressable>
    </GlassView>
  );
}

const REVEAL = 104; // Breite des roten Knopfs

/** Zeile, die beim Wischen nach links „Löschen“ zeigt. children(actions, press) liefert den Inhalt, in einer Karte mit s.list. */
export function SwipeRow({ label, onDelete, disabled, children }) {
  const { C } = useTheme();
  const x = useRef(new Animated.Value(0)).current;
  const open = useRef(false);
  const moved = useRef(0);
  const state = useRef({});
  state.current.disabled = disabled;
  function settle(next) {
    open.current = next;
    moved.current = Date.now();
    Animated.spring(x, { toValue: next ? -REVEAL : 0, useNativeDriver: false, bounciness: 0 }).start();
  }
  const pan = useRef(PanResponder.create({
    onMoveShouldSetPanResponder: (_, g) =>
      !state.current.disabled && Math.abs(g.dx) > 8 && Math.abs(g.dx) > Math.abs(g.dy) && (g.dx < 0 || open.current),
    onPanResponderGrant: () => state.current.hold(true),
    onPanResponderTerminationRequest: () => false,
    onPanResponderMove: (_, g) => x.setValue(Math.min(0, Math.max(-REVEAL * 1.3, (open.current ? -REVEAL : 0) + g.dx))),
    onPanResponderRelease: (_, g) => {
      state.current.hold(false);
      settle((open.current ? -REVEAL : 0) + g.dx + g.vx * 80 < -REVEAL / 2);
    },
    onPanResponderTerminate: () => {
      state.current.hold(false);
      settle(false);
    },
  })).current;
  const remove = () => {
    settle(false);
    onDelete();
  };
  // Ein Tipp auf die offene Zeile schließt sie nur
  const press = (action) => () => {
    if (Date.now() - moved.current < 250) return;
    if (open.current) settle(false);
    else action();
  };
  // VoiceOver kann nicht wischen und bekommt das Löschen als Aktion
  const spoken = disabled ? {} : {
    accessibilityActions: [{ name: 'delete', label: t('{x} löschen', { x: label }) }],
    onAccessibilityAction: (e) => e.nativeEvent.actionName === 'delete' && remove(),
  };
  return (
    <Grip sideways>
      {(hold) => {
        state.current.hold = hold;
        return (
          <View style={styles.swipe} {...pan.panHandlers}>
            {!disabled && (
              <Pressable
                accessibilityElementsHidden importantForAccessibility="no-hide-descendants" onPress={remove}
                style={[styles.swipeDelete, { backgroundColor: C.delete }]}>
                <Text style={{ color: '#FFFFFF', fontSize: 17, fontWeight: '600' }}>{t('Löschen')}</Text>
              </Pressable>
            )}
            <Animated.View style={[styles.swipeFront, { backgroundColor: C.card, transform: [{ translateX: x }] }]}>
              {children(spoken, press)}
            </Animated.View>
          </View>
        );
      }}
    </Grip>
  );
}

/** Auswahl mit dem Umschalter von iOS, bei langen Texten als Reihe von Knöpfen. choices = [[Wert, Text, Text für VoiceOver]] */
export function Chips({ choices, value, onChange }) {
  const { C, s } = useTheme();
  if (choices.length < 7 && choices.every(([, label]) => label.length * 8.3 + 14 < 350 / choices.length)) {
    return <Switcher names={choices.map(([, label]) => label)} spoken={choices.map(([, label, spoken]) => spoken ?? label)} at={choices.findIndex(([key]) => key === value)} onChange={(i) => onChange(choices[i][0])} />;
  }
  return (
    <View style={[s.card, styles.chips]}>
      {choices.map(([key, label, spoken]) => {
        const on = key === value;
        return (
          <Pressable
            key={key} accessibilityRole="radio" accessibilityState={{ selected: on }} accessibilityLabel={spoken ?? label}
            onPress={() => onChange(key)} style={[styles.chip, { backgroundColor: on ? C.button : C.inner }]}>
            <Text numberOfLines={1} adjustsFontSizeToFit style={{ color: on ? '#FFFFFF' : C.ink, fontSize: 17, fontWeight: '600' }}>
              {label}
            </Text>
          </Pressable>
        );
      })}
    </View>
  );
}

/** Runde Farbfelder zur Auswahl des Hintergrunds */
export function GroundPicker({ value, onChange }) {
  const { C, s, dark } = useTheme();
  return (
    <View style={[s.card, styles.grounds]}>
      {GROUNDS.map(([key, name, light, night]) => (
        <Pressable
          key={key} accessibilityRole="radio" accessibilityLabel={t(name)} accessibilityState={{ selected: key === value }} onPress={() => onChange(key)}
          style={[styles.ground, { borderColor: key === value ? C.blue : 'transparent' }]}>
          <View style={[styles.groundFill, { borderColor: C.line, backgroundColor: (dark ? night : light) ?? (dark ? DARK : WHITE).ground }]} />
        </Pressable>
      ))}
    </View>
  );
}

/** Verlauf für die Fläche unter einer Kurve, zu benutzen mit fill="url(#id)" */
export const Shade = ({ id, color }) => (
  <Defs>
    <LinearGradient id={id} x1="0" y1="0" x2="0" y2="1">
      <Stop offset="0" stopColor={color} stopOpacity={0.34} />
      <Stop offset="1" stopColor={color} stopOpacity={0.02} />
    </LinearGradient>
  </Defs>
);

export function Curve({ run, runs, cfg, height = 160 }) {
  const { C } = useTheme();
  const [width, setWidth] = useState(0);
  const curve = run?.curve ?? [];
  const max = Math.max(110, curve.reduce((a, b) => Math.max(a, b), 0) * 1.08);
  const left = 34;
  const bottom = height - 8;
  const y = (v) => bottom - ((bottom - 8) * v) / max;
  const x = (i) => left + ((width - left - 6) * i) / Math.max(1, curve.length - 1);
  // Runde Werte in der gewählten Einheit
  const top = toUnit(max);
  const step = top > 160 ? 100 : top > 100 ? 50 : 30;
  const marks = [0, 1, 2, 3, 4].map((i) => i * step).filter((m) => m <= top);
  const { dots, ghost, shift } = run ? curveMarks(run, runs, cfg) : { dots: [], ghost: [], shift: 0 };
  const line = (points, color, w, dash) => (
    <Polyline
      points={points} fill="none" stroke={color} strokeWidth={w} strokeLinecap="round" strokeLinejoin="round"
      strokeDasharray={dash} />
  );
  const ghostPoints = ghost.map((v, i) => [i + shift, v])
    .filter(([i, v]) => i >= 0 && i <= curve.length - 1 && v <= max).map(([i, v]) => `${x(i)},${y(v)}`);
  return (
    <View
      accessible onLayout={(e) => setWidth(e.nativeEvent.layout.width)} style={{ height, marginTop: 10 }}
      accessibilityLabel={run ? t('Geschwindigkeitsverlauf, Spitze {x} {u}', { x: Math.floor(toUnit(Math.max(...curve))) }) : t('Kein Verlauf vorhanden')}>
      {width > 0 && (
        <Svg width={width} height={height}>
          {marks.map((m) => (
            <Line key={`l${m}`} x1={left} x2={width} y1={y(fromUnit(m))} y2={y(fromUnit(m))} stroke={C.line} strokeWidth={1} />
          ))}
          {marks.map((m) => (
            <SvgText key={`t${m}`} x={0} y={y(fromUnit(m)) + 4.5} fill={C.soft} fontSize={13}>{m}</SvgText>
          ))}
          {ghostPoints.length > 1 && line(ghostPoints.join(' '), C.ghost, 2, '4 5')}
          <Shade id="curve" color={C.blue} />
          {curve.length > 1 && <Path d={`M${x(0)} ${bottom}L${curve.map((v, i) => `${x(i)} ${y(v)}`).join('L')}L${x(curve.length - 1)} ${bottom}z`} fill="url(#curve)" />}
          {curve.length > 1 && line(curve.map((v, i) => `${x(i)},${y(v)}`).join(' '), C.blue, 4)}
          {dots.map((at) => {
            const i = Math.min(Math.floor(at), curve.length - 2);
            return (
              <Circle
                key={at} cx={x(at)} cy={y(curve[i] + (curve[i + 1] - curve[i]) * (at - i))} r={5.5}
                fill={C.card} stroke={C.blue} strokeWidth={3.5} />
            );
          })}
        </Svg>
      )}
    </View>
  );
}

const RANGE = 1.2; // äußerer Ring in g

// Hauptkarte in der Farbe des Zustands, in Hell und Dunkel gleich
const STATES = {
  off: { back: '#0060DF', from: '#1A72EA', to: '#004FC0', ink: '#FFFFFF', curve: '#FF9F0A' },
  wait: { back: '#48484C', from: '#5C5C62', to: '#3A3A3E', ink: '#FFFFFF', curve: '#FF9F0A' },
  ready: { back: '#1B7A35', from: '#238842', to: '#14662B', ink: '#FFFFFF', curve: '#FF9F0A' },
  running: { back: '#FF9F0A', from: '#FFB340', to: '#FF9500', ink: '#1A0F00', curve: '#C97800' },
  done: { back: '#0060DF', from: '#1A72EA', to: '#004FC0', ink: '#FFFFFF', curve: '#FF9F0A' },
  best: { back: '#E8BC3C', ink: '#2A1D00', curve: '#9A7400', shine: '#FBE79A' }, // Gold
};

/** Liest die Live-Werte zwanzigmal pro Sekunde, solange die App zu sehen ist. */
export function useLive(tracker) {
  const [live, setLive] = useState(() => tracker.current());
  useEffect(() => {
    const id = setInterval(() => {
      if (AppState.currentState === 'active') setLive(tracker.current());
    }, 50);
    return () => clearInterval(id);
  }, [tracker]);
  return live;
}

/**
 * Hauptkarte: Zustand, große Zahl, darunter was sie bedeutet, und ein Hinweis. Dahinter die Kurve aus dem Logo.
 * state = Schlüssel aus STATES. Mit live steht rechts das Tempo, während des Laufs Zeit und zweiter Wert. side ist der zweite Wert eines fertigen Laufs.
 */
export function StateCard({ side, goal, state, title, label, detail, value, unit, live }) {
  const { back, from = back, to = back, ink, curve, shine } = STATES[state];
  const [box, setBox] = useState(null); // Größe der Karte, denn ein Verlauf in Prozent wächst auf iOS nicht mit
  const text = { color: ink };
  const plain = state === 'off' || (!live && !side); // mit der Kurve aus dem Logo
  return (
    <View style={[styles.state, { backgroundColor: back }]}>
      <View style={StyleSheet.absoluteFill} onLayout={(e) => setBox(e.nativeEvent.layout)}>
        {box && <Svg key={`${box.width}x${box.height}`} width={box.width} height={box.height}>
        <Defs>
          <LinearGradient id={`state-${state}`} x1="0" y1="0" x2="1" y2="1">
            {/* Als Liste, denn einen leeren Eintrag verträgt der Verlauf auf iOS nicht */}
            {(shine ? [[0, from], [0.45, shine], [1, to]] : [[0, from], [1, to]]).map(([at, color]) => <Stop key={at} offset={at} stopColor={color} />)}
          </LinearGradient>
        </Defs>
        <Rect width={box.width} height={box.height} fill={`url(#state-${state})`} />
        </Svg>}
      </View>
      {plain && (
        <Svg width={150} height={120} viewBox="0 0 150 120" style={styles.stateCurve}>
          <Defs>
            <LinearGradient id="logo" x1="0" y1="0" x2="0" y2="1">
              <Stop offset="0.2" stopColor={curve} stopOpacity={0.32} />
              <Stop offset="1" stopColor={curve} stopOpacity={0} />
            </LinearGradient>
          </Defs>
          <Path d="M8 116C30 72 72 44 156 28V120H6z" fill="url(#logo)" />
          <Path d="M8 116C30 72 72 44 156 28" fill="none" stroke={curve} strokeWidth={7} strokeLinecap="round" />
        </Svg>
      )}
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: 8 }}>
        {state === 'done' || state === 'best'
          ? <Icon name="check" color={ink} size={20} />
          : <View style={{ width: 10, height: 10, borderRadius: 5, backgroundColor: ink }} />}
        <Text accessibilityLiveRegion="polite" style={[text, { fontSize: 17, fontWeight: '600', flex: 1 }]}>{title}</Text>
      </View>
      {live && state === 'running' ? <LiveNumbers live={live} goal={goal} style={text} /> : (
        <View style={styles.numbers}>
          <Big value={value} unit={unit} style={text} narrow={!!side || !!live} />
          {live ? <LiveSpeed live={live} side={side} style={text} /> : side && <Beside values={[side]} style={text} />}
        </View>
      )}
      <Text style={[text, { fontSize: 17, fontWeight: '600' }]}>{label}</Text>
      {/* Ein feiner Strich hebt den Hinweis ab. Neben der Kurve ist er nur so breit wie der Text. */}
      {detail ? (
        <View style={plain && { width: '62%' }}>
          <View style={[styles.rule, { backgroundColor: ink }]} />
          <Text style={[text, plain ? { fontSize: 13, lineHeight: 17 } : { fontSize: 15 }]}>{detail}</Text>
        </View>
      ) : null}
    </View>
  );
}

/** Die große Zahl mit Einheit. narrow lässt rechts Platz für kleinere Werte. */
const Big = ({ value, unit, style, narrow }) => (
  <View style={styles.big}>
    <Text style={[style, styles.stateNumber, narrow && { fontSize: `${value}`.length > 4 ? 58 : 74, lineHeight: 92, letterSpacing: -3 }]} numberOfLines={1} adjustsFontSizeToFit maxFontSizeMultiplier={1.1}>{value}</Text>
    <Text style={[style, styles.stateUnit, narrow && { fontSize: 20 }]}>{unit}</Text>
  </View>
);

/** Ein oder zwei kleinere Werte rechts neben der großen Zahl, mit einem feinen Strich abgetrennt. values = [[Zahl, Einheit]] */
const Beside = ({ values, label, style }) => (
  <View style={styles.beside} accessible accessibilityLabel={label ?? values.map((x) => x.join(' ')).join(', ')}>
    <View style={[styles.parting, { backgroundColor: style.color }]} />
    {values.map(([value, unit]) => (
      <Text key={unit} numberOfLines={1} maxFontSizeMultiplier={1.1} style={[style, tabular, { fontSize: 28, fontWeight: '700', letterSpacing: -0.6 }]}>
        {value}<Text style={{ fontSize: 16, fontWeight: '600', letterSpacing: 0 }}> {unit}</Text>
      </Text>
    ))}
  </View>
);

function LiveSpeed({ live, side, style }) {
  const { kmh, gps } = useLive(live);
  const speed = gps ? fine(kmh) : '–';
  return <Beside values={[...(side ? [side] : []), [speed, unitName()]]} label={[side?.join(' '), t('Geschwindigkeit {x} {u}', { x: speed })].filter(Boolean).join(', ')} style={style} />;
}

/**
 * Während des Laufs: groß das Tempo, daneben Zeit und Weg. Ist das Ziel eine Strecke, steht sie groß da und das Tempo daneben.
 * Zehntel reichen bei der Zeit, die Hundertstel kommen mit dem Ergebnis.
 */
function LiveNumbers({ live, goal, style }) {
  const { kmh, seconds, meters } = useLive(live);
  const way = meters === null ? '–' : `${Math.round(meters)}`;
  const time = seconds === null ? '–' : decimal(Math.floor(seconds * 10) / 10, 1);
  const pace = [fine(kmh), unitName()];
  const [first, second] = goal?.meters ? [[way, 'm'], pace] : [pace, [way, 'm']];
  return (
    <View style={styles.numbers}>
      <Big value={first[0]} unit={first[1]} style={style} narrow />
      <Beside values={[[time, 's'], second]} style={style} />
    </View>
  );
}

const RECENT = 10 * 60000; // So lange bleibt ein verlorener OBD-Adapter rot

/** Wie der Status aussieht: als Zeile ohne Kachel, in einer oder in drei Kacheln */
export const STATUS_LOOKS = [['one', 'Eine Kachel'], ['three', 'Drei Kacheln'], ['none', 'Ohne Kachel']];

const TURN = 4000; // ms, so lange steht jede Angabe im Statuslauf
const BRIEF = [6000, 3000, 3000]; // ms, während der Messung: wichtigster Wert, dann kurz die Quelle und die Abtastrate
/** Kurzer Name des OBD-Adapters für die Statuszeile */
const shortName = (name) => name.split(/[\s_]+/)[0].slice(0, 9);

const SWAP = { duration: 420, easing: Easing.inOut(Easing.cubic), useNativeDriver: true };
/**
 * Punkt und Text eines Felds der Statuszeile. Wechselt der Text, gleitet der alte etwas nach oben und blendet aus, während der neue von unten nachkommt.
 * Der Punkt rückt dabei sanft an seinen neuen Platz. Ändert sich nur eine Zahl, bewegt sich nichts.
 */
function Turning({ text, color, style }) {
  const word = text.replace(/[\d,.]+/g, '');
  const [now, setNow] = useState({ word, text, past: null });
  if (now.word !== word) setNow({ word, text, past: now.text });
  else if (now.text !== text) setNow({ ...now, text });
  const show = useMemo(() => new Animated.Value(now.past === null ? 1 : 0), [now.word]);
  const slide = useRef(new Animated.Value(0)).current;
  const field = useRef(null);
  const line = useRef(null);
  const words = useRef(null);
  const before = useRef({ word }); // Platz und Breite des vorigen Texts
  useLayoutEffect(() => {
    const [outer, inner, box] = [field, line, words].map((x) => x.current?.getBoundingClientRect?.());
    const old = before.current;
    before.current = { word: now.word, x: inner && inner.x - outer.x, width: box?.width };
    if (old.word === now.word) return;
    if (old.x !== undefined && inner) slide.setValue(old.x - before.current.x);
    Animated.parallel([Animated.timing(show, { toValue: 1, ...SWAP }), Animated.timing(slide, { toValue: 0, ...SWAP })])
      .start(({ finished }) => finished && setNow((x) => (x.word === now.word ? { ...x, past: null } : x)));
  });
  const wide = useRef(0);
  if (before.current.word !== now.word) wide.current = before.current.width;
  const label = (content, extra) => (
    <Animated.Text numberOfLines={1} adjustsFontSizeToFit minimumFontScale={0.7} maxFontSizeMultiplier={1.2} style={[style, extra]}>{content}</Animated.Text>
  );
  return (
    <View ref={field}>
      <View ref={line} style={styles.sourceName}>
        <Animated.View style={{ width: 6, height: 6, borderRadius: 3, backgroundColor: color, transform: [{ translateX: slide }] }} />
        <Animated.View ref={words} style={{ flexShrink: 1, transform: [{ translateX: slide }] }}>
          {label(now.text, { opacity: show.interpolate({ inputRange: [0.3, 1], outputRange: [0, 1], extrapolate: 'clamp' }), transform: [{ translateY: show.interpolate({ inputRange: [0, 1], outputRange: [7, 0] }) }] })}
          {now.past !== null && wide.current > 0 && (
            <View accessibilityElementsHidden importantForAccessibility="no-hide-descendants" pointerEvents="none" style={{ position: 'absolute', left: 0, top: 0, width: Math.ceil(wide.current) + 1 }}>
              {label(now.past, { opacity: show.interpolate({ inputRange: [0, 0.5], outputRange: [1, 0], extrapolate: 'clamp' }), transform: [{ translateY: show.interpolate({ inputRange: [0, 1], outputRange: [0, -7] }) }] })}
            </View>
          )}
        </Animated.View>
      </View>
    </View>
  );
}

/**
 * Status auf „Messen“ und „Live“: GPS, Kalibrierung und OBD in einer Zeile. Der Punkt bleibt stehen, der Text daneben wechselt. look = Schlüssel aus STATUS_LOOKS.
 * Vor der Messung stehen zuerst alle drei Bezeichnungen da, danach im selben Takt je ein Wert: GPS mit Quelle, Abweichung, Satelliten und Abtastrate, Kalibrierung mit RaceBox, OBD mit Adapter und Abtastrate. Was nicht bekannt ist, fällt weg. Ist das Gaspedal nicht angelernt, wechselt OBD nur mit diesem Hinweis.
 * Während der Messung steht der wichtigste Wert da, bei GPS die Abweichung, kurz dazwischen die Quelle und die Abtastrate, bei OBD die Abtastrate, kurz dazwischen „OBD“. Ohne turning wechselt ein Tipp auf GPS.
 * Orange heißt: GPS ungenau, Kalibrierung läuft gerade oder Gaspedal nicht angelernt. Rot heißt: kein GPS oder so ungenau, dass die Fahrt nicht zählt, in Fahrt nicht kalibriert oder Adapter verloren.
 * idle = Es ist kein Sensor an, etwa ohne Erlaubnis für den Standort. obd = { on, untaught, lost, name, rate(), onOpen }, untaught = das Gaspedal ist noch nicht angelernt, dann orange, lost = wann die Verbindung abbrach. onCalibrate richtet den Sensor neu aus.
 */
export function SourceBar({ live: source, look, turning, measuring, idle, obd, onCalibrate }) {
  const { C, s } = useTheme();
  const { status, boxed, aligned, settling } = useLive(source);
  const { on, good, fair, accuracy, satellites, rate } = status;
  const [taps, setTaps] = useState(0);
  const asleep = idle && !on;
  const three = look === 'three';
  const lost = obd.lost && Date.now() - obd.lost < RECENT;
  // iOS nennt die Satelliten nur für ein externes GPS
  const spread = on && accuracy !== undefined && `±${decimal(accuracy, 1)} m`;
  const count = on && satellites !== undefined && t('{x} Sat.', { x: satellites });
  // Woher das Tempo kommt: externes GPS oder OBD-Adapter, sonst das iPhone selbst
  const origin = on && (status.source === 'obd' ? 'GPS OBD' : GPS_KINDS[status.source]?.label);
  // Beim Tempo vom Adapter zählt dessen Abtastrate, sie steht bei OBD
  const beat = on && rate && status.source !== 'obd' && gpsHz(rate);
  const adapter = obd.on && obd.name ? shortName(obd.name) : null;
  const pace = obd.on ? obd.rate() : null;
  const teach = obd.on && obd.untaught && t('Gaspedal anlernen');
  const known = (...list) => list.filter(Boolean);
  // Vorn steht immer die Bezeichnung oder während der Messung der wichtigste Wert, danach je ein Wert
  const gpsSteps = measuring ? known(spread, origin || 'GPS', beat) : known('GPS', origin, spread, count, beat);
  const levelSteps = known(t('Kalibrierung'), !measuring && boxed && 'RaceBox');
  const obdSteps = measuring ? known(pace && hz(pace), 'OBD') : teach ? ['OBD', teach] : known('OBD', adapter, pace && hz(pace));
  const length = Math.max(gpsSteps.length, levelSteps.length, obdSteps.length);
  // Jede Messung beginnt mit dem wichtigsten Wert
  const phase = useRef({ measuring, at: 0 });
  if (phase.current.measuring !== measuring) phase.current = { measuring, at: Date.now() };
  const time = Date.now() - phase.current.at;
  const into = time % (BRIEF[0] + BRIEF[1] + BRIEF[2]);
  const turn = !turning ? taps : measuring ? (into < BRIEF[0] ? 0 : into < BRIEF[0] + BRIEF[1] ? 1 : 2) : Math.floor(time / TURN);
  // Alle drei beginnen gemeinsam. Wer weniger zu sagen hat, zeigt danach wieder das Erste.
  const pick = (steps) => steps[turn % length] ?? steps[0];
  const item = (name, color) => (
    <View style={[styles.source, three && { backgroundColor: C.card, borderRadius: 18, borderCurve: 'continuous', paddingVertical: 8, paddingHorizontal: 5 }]}>
      <Turning text={name} color={color} style={[s.soft, tabular, { color: C.ink, fontSize: 14 }]} />
    </View>
  );
  return (
    <View style={[styles.sources, three ? { gap: 8, paddingHorizontal: 0 } : look === 'one' && { backgroundColor: C.card, borderRadius: 20, borderCurve: 'continuous', paddingVertical: 8, paddingHorizontal: 12 }]}>
      <Pressable
        accessibilityRole="button" accessibilityLabel={`${known('GPS', origin, spread, count).join(', ')}, ${t(good ? 'gut' : fair ? 'ungenau' : on ? 'zu ungenau' : 'kein Signal')}`} disabled={length < 2}
        onPress={() => setTaps(taps + 1)} style={styles.third}>
        {item(pick(gpsSteps), good ? C.live : fair ? C.within : asleep ? C.off : C.lost)}
      </Pressable>
      <Pressable
        accessibilityRole="button" accessibilityLabel={[t('Kalibrierung'), boxed && 'RaceBox', t(aligned ? 'Ja' : settling ? 'läuft' : 'Nein')].filter(Boolean).join(', ')} disabled={asleep} style={three ? styles.third : styles.narrow}
        onPress={() => Alert.alert(t('Kalibrieren?'), `${t('Gyrosensor: {x}', { x: boxed ? 'RaceBox' : t('intern iPhone') })}\n\n${t(boxed ? 'Voraussetzung: Stillstand auf ebener Fläche, RaceBox fest montiert und in Fahrtrichtung ausgerichtet. Beim nächsten Beschleunigen wird die Ausrichtung verfeinert.' : 'Voraussetzung: Stillstand auf ebener Fläche, Smartphone in der Halterung mit Display zum Fahrer oder flach liegend mit der Oberkante in Fahrtrichtung. Beim nächsten Beschleunigen wird die Ausrichtung verfeinert.')}`, [
          { text: t('Abbrechen'), style: 'cancel' }, { text: t('Kalibrieren'), onPress: onCalibrate },
        ])}>
        {item(pick(levelSteps), aligned ? C.live : asleep ? C.off : settling ? C.within : C.lost)}
      </Pressable>
      <Pressable
        accessibilityRole="button" accessibilityLabel={[t(obd.on ? 'OBD verbunden' : 'OBD nicht verbunden'), adapter, pace && hz(pace), teach].filter(Boolean).join(', ')} accessibilityHint={t('Öffnet die Geräte')}
        onPress={obd.onOpen} style={styles.third}>
        {item(!measuring && teach ? obdSteps[turn % 2] : pick(obdSteps), obd.on ? (obd.untaught ? C.within : C.live) : lost ? C.lost : C.off)}
      </Pressable>
    </View>
  );
}

const AMBER = '#FF9F0A';
const SWEEP = 270; // Grad, unten bleibt der Bogen offen wie beim Tacho im Logo

/** Bogen vom Anfang des Tachos bis share (0 bis 1). */
function arc(center, radius, share) {
  const at = (deg) => {
    const rad = ((deg + 90 + (360 - SWEEP) / 2) * Math.PI) / 180;
    return `${center + radius * Math.cos(rad)} ${center + radius * Math.sin(rad)}`;
  };
  const deg = SWEEP * Math.min(1, share);
  return `M${at(0)}A${radius} ${radius} 0 ${deg > 180 ? 1 : 0} 1 ${at(deg)}`;
}

/**
 * Karte mit mehreren Seiten zum Wischen. Links steht der Name der Seite, rechts ein Punkt je Seite.
 * pages = [[Name, Inhalt], …], bei fill bekommt der Inhalt { width, height } und füllt die Karte.
 */
export function SwipeCard({ pages, fill, style, footer }) {
  const { C, s } = useTheme();
  const [size, setSize] = useState({ width: 0, height: 0 });
  const [page, setPage] = useState(0);
  const pager = useRef(null);
  const at = Math.min(page, pages.length - 1);
  // Beim Wischen wächst oder schrumpft die Karte von einer Seite zur nächsten
  const [tall, setTall] = useState({}); // Höhe je Seite
  const scroll = useRef(new Animated.Value(0)).current;
  const many = pages.length > 6; // dann rücken die Punkte zusammen, damit der Titel Platz hat
  // Eine noch nicht gemessene Seite zählt so hoch wie die sichtbare. Nie bestimmt die höchste Seite die Karte.
  const heights = pages.map((_, i) => tall[i] ?? tall[at]);
  const known = !fill && size.width > 0 && tall[at] > 0;
  const height = !known ? undefined : pages.length < 2 ? heights[0]
    : scroll.interpolate({ inputRange: pages.map((_, i) => i * size.width), outputRange: heights, extrapolate: 'clamp' });
  return (
    <View style={[s.card, { gap: 10, paddingHorizontal: 0, paddingVertical: 14 }, style]}>
      <View style={styles.swipeHead}>
        <Text accessibilityRole="header" numberOfLines={1} style={[s.strong, { flex: 1 }]}>{pages[at][0]}</Text>
        {pages.length > 1 && pages.map(([name], i) => (
          <Pressable
            key={name} accessibilityRole="button" accessibilityLabel={name} accessibilityState={{ selected: i === at }} hitSlop={{ top: 12, bottom: 12 }}
            onPress={() => pager.current?.scrollTo({ x: i * size.width, animated: true })} style={{ paddingVertical: 6, paddingHorizontal: many ? 2.5 : 6 }}>
            <View style={{ width: many ? 7 : 8, height: many ? 7 : 8, borderRadius: 4, backgroundColor: i === at ? C.blue : C.line }} />
          </Pressable>
        ))}
      </View>
      <Animated.View style={fill ? { flex: 1 } : { height, overflow: 'hidden' }}>
      <ScrollView
        ref={pager} horizontal pagingEnabled showsHorizontalScrollIndicator={false} scrollEventThrottle={16} style={fill && { flex: 1 }}
        contentContainerStyle={!fill && { alignItems: 'flex-start' }} onLayout={(e) => {
          const next = e.nativeEvent.layout;
          if (next.width > 0 && (fill || next.width !== size.width)) setSize(next); // verdeckt meldet iOS manchmal 0
        }}
        onMomentumScrollEnd={(e) => scroll.setValue(e.nativeEvent.contentOffset.x)}
        onScroll={(e) => {
          scroll.setValue(e.nativeEvent.contentOffset.x);
          if (size.width > 0) setPage(Math.round(e.nativeEvent.contentOffset.x / size.width));
        }}>
        {size.width > 0 && pages.map(([name, content], i) => (
          <View
            key={name} style={[{ width: size.width, paddingHorizontal: 14 }, !fill && !known && i !== at && { height: 0, overflow: 'hidden' }]}
            onLayout={(e) => {
              const next = e.nativeEvent.layout.height;
              if (next > 0) setTall((old) => (old[i] === next ? old : { ...old, [i]: next }));
            }}>
            {fill ? content({ width: size.width - 28, height: size.height }) : content}
          </View>
        ))}
      </ScrollView>
      </Animated.View>
      {footer && <View style={{ paddingHorizontal: 20 }}>{footer}</View>}
    </View>
  );
}

/** Tempo im Tacho. Voll ist er bei max, dem höchsten Tempo des Profils in km/h. Es steht rechts am Ende des Bogens. */
function Dial({ live, max, size }) {
  const { C } = useTheme();
  const kmh = live.gps ? live.kmh : 0;
  const top = Math.max(max, kmh);
  const share = top > 0 ? kmh / top : 0;
  const center = size / 2;
  const radius = center - 9; // 1 Punkt Luft, sonst schneidet der Rand den Bogen an
  const end = center + radius * Math.SQRT1_2; // Ende des Bogens, waagerecht wie senkrecht
  return (
    <View
      style={{ width: size, height: size, alignItems: 'center', justifyContent: 'center' }}
      accessible accessibilityLabel={live.gps ? t('Geschwindigkeit {x} {u}', { x: shown(live.kmh) }) : t('Warte auf GPS')}>
      <Svg width={size} height={size} style={StyleSheet.absoluteFill}>
        <Defs>
          <LinearGradient id="tacho" x1={0} y1={size} x2={size} y2={0} gradientUnits="userSpaceOnUse">
            <Stop offset={0} stopColor={C.button} />
            <Stop offset={1} stopColor="#4C9BFF" />
          </LinearGradient>
        </Defs>
        <Path d={arc(center, radius, 1)} fill="none" stroke={C.blue} strokeOpacity={0.24} strokeWidth={16} strokeLinecap="round" />
        {/* Der Höchstwert am Ende des Bogens, orange wie die Nadel im Logo */}
        {top > 0 && <Circle cx={end} cy={end} r={4} fill={AMBER} />}
        {share > 0.005 && <Path d={arc(center, radius, share)} fill="none" stroke="url(#tacho)" strokeWidth={16} strokeLinecap="round" />}
      </Svg>
      <Text
        style={[styles.speedNumber, { color: C.ink, fontSize: size * (speedDigits() ? 0.24 : 0.34), lineHeight: size * 0.4, letterSpacing: 0, paddingHorizontal: 6 }]} numberOfLines={1}
        adjustsFontSizeToFit allowFontScaling={false}>
        {live.gps ? fine(live.kmh) : '–'}
      </Text>
      <Text style={{ color: C.soft, fontSize: live.gps ? 20 : 17, fontWeight: '600' }}>{live.gps ? unitName() : t('Warte auf GPS')}</Text>
      {top > 0 && <MaxText value={fine(top)} style={{ position: 'absolute', left: end + 24, top: end - 12, width: 72 }} />}
    </View>
  );
}

/** Höchstwert neben Tacho oder G-Kreis: klein „max.“, darunter die Zahl. */
function MaxText({ value, style, align = 'left' }) {
  const { C } = useTheme();
  return (
    <View style={style} accessible accessibilityLabel={t('max. {x}', { x: value })}>
      <Text allowFontScaling={false} style={{ color: C.soft, fontSize: 12, textAlign: align }}>{t('max.')}</Text>
      <Text allowFontScaling={false} numberOfLines={1} style={[tabular, { color: C.ink, fontSize: 20, fontWeight: '600', textAlign: align }]}>{value}</Text>
    </View>
  );
}

/**
 * G-Kreis. Der Punkt zeigt, wohin es einen drückt: beim Gasgeben nach hinten (unten), beim Bremsen nach vorn, in der Rechtskurve nach links.
 * Die Fläche dahinter ist die Karte der Höchstwerte: der stärkste Wert in jeder Richtung.
 */
function GCircle({ live, size }) {
  const { C } = useTheme();
  const place = ([right, forward]) => {
    const scale = 54 / Math.max(RANGE, Math.hypot(right, forward));
    return [58 - right * scale, 58 + forward * scale];
  };
  const [px, py] = place([live.right, live.forward]);
  const map = useMemo(() => outline(live.map, place), [live.map]);
  const grid = { fill: 'none', stroke: C.blue, strokeOpacity: 0.25, strokeWidth: 1.5, vectorEffect: 'non-scaling-stroke' };
  return (
    <Svg width={size} height={size} viewBox="0 0 116 116" accessible accessibilityLabel={live.aligned ? `${gText(Math.hypot(live.forward, live.right))} g` : '–'}>
      <Circle cx={58} cy={58} r={54} fill={C.blue} fillOpacity={0.07} stroke={C.blue} strokeOpacity={0.55} strokeWidth={3} vectorEffect="non-scaling-stroke" />
      {[54 / RANGE, 27 / RANGE].map((r) => <Circle key={r} cx={58} cy={58} r={r} {...grid} />)}
      <Line x1={4} x2={112} y1={58} y2={58} {...grid} />
      <Line x1={58} x2={58} y1={4} y2={112} {...grid} />
      {!!map && <Path d={map} fill={C.blue} fillOpacity={0.22} stroke={C.blue} strokeWidth={2.5} strokeLinejoin="round" vectorEffect="non-scaling-stroke" />}
      {live.map.map((p, i) => {
        const [x, y] = place(p);
        return <Circle key={i} cx={x} cy={y} r={1.7} fill={C.blue} />;
      })}
      {live.aligned && <Circle cx={px} cy={py} r={5} fill={AMBER} stroke={C.card} strokeWidth={2} vectorEffect="non-scaling-stroke" />}
    </Svg>
  );
}

const SIDE = 56; // Platz neben dem G-Kreis für die Höchstwerte

/** Großer G-Kreis, außen die Höchstwerte in der Richtung, in die der Punkt dann zeigt. */
function GDial({ live, max, width, height }) {
  const size = Math.min(width - 2 * SIDE, height - 40, 340);
  const mapped = reach(live.map);
  const high = (key, now) => {
    const value = Math.max(max[key] ?? 0, mapped[key], live.aligned ? now : 0);
    return value > 0.005 ? gText(value) : '–';
  };
  const { C } = useTheme();
  const line = (key, now) => (
    <Text allowFontScaling={false} style={[tabular, { color: C.ink, fontSize: 17, lineHeight: 20, fontWeight: '600' }]} accessibilityLabel={`${t(FORCES[key])} ${t('max. {x}', { x: high(key, now) })}`}>
      <Text style={{ color: C.soft, fontSize: 12, fontWeight: '400' }}>{t('max.')} </Text>{high(key, now)}
    </Text>
  );
  return (
    <View style={{ alignItems: 'center' }}>
      {line('brake', -live.forward)}
      <View style={{ flexDirection: 'row', alignItems: 'center' }}>
        {/* In der Rechtskurve drückt es nach links */}
        <MaxText align="right" value={high('right', live.right)} style={{ width: SIDE - 8, marginRight: 8 }} />
        <GCircle live={live} size={size} />
        <MaxText value={high('left', -live.right)} style={{ width: SIDE - 8, marginLeft: 8 }} />
      </View>
      {line('gas', live.forward)}
    </View>
  );
}

/** Karte mit den höchsten G-Kräften einer Fahrt je Richtung, points wie in GMap. estimated = aus dem GPS berechnet */
export function ForceCard({ points, estimated }) {
  const { s } = useTheme();
  const [width, setWidth] = useState(0);
  const live = useMemo(() => ({ map: points, aligned: false, forward: 0, right: 0 }), [points]);
  if (!points.length) return null;
  return (
    <View style={s.card}>
      <Text accessibilityRole="header" style={s.strong}>{t('G-Kräfte')}</Text>
      <Rule style={{ marginTop: 10, marginBottom: 12 }} />
      <View onLayout={(e) => setWidth(e.nativeEvent.layout.width)}>{width > 0 && <GDial live={live} max={{}} width={width} height={290} />}</View>
      {estimated && <Text style={[s.soft, { fontSize: 13, marginTop: 10 }]}>{t('Berechnet aus GPS-Daten. Bei neuen Messungen werden Sensorwerte verwendet.')}</Text>}
    </View>
  );
}

/** Zurückgelegte Strecke, darunter das Höhenprofil über der Strecke. */
function TripView({ trip, width, height }) {
  const { C, s } = useTheme();
  const { points } = trip;
  const [number, unit] = distanceText(trip.meters).split(' ');
  const whole = (m) => `${m < -0.5 ? '−' : ''}${Math.abs(Math.round(m))} m`;
  const left = 44;
  const chart = Math.max(60, height - 92);
  const bottom = chart - 20;
  const all = trip.height === null || !points.length ? points : [...points, [trip.meters, trip.height]];
  const heights = all.map((p) => p[1]);
  const middle = (Math.max(...heights) + Math.min(...heights)) / 2;
  const span = Math.max(20, (Math.max(...heights) - Math.min(...heights)) * 1.15); // flache Strecken bleiben flach
  const start = all[0]?.[0] ?? 0;
  const x = (m) => left + ((width - left - 6) * (m - start)) / Math.max(1, trip.meters - start);
  const y = (h) => 8 + ((bottom - 8) * (middle + span / 2 - h)) / span;
  const line = all.map(([m, h], i) => `${i ? 'L' : 'M'}${x(m).toFixed(1)} ${y(h).toFixed(1)}`).join('');
  return (
    <View style={{ width, height }}>
      <View accessible style={{ flexDirection: 'row', alignItems: 'baseline', justifyContent: 'center', gap: 6 }}>
        <Text allowFontScaling={false} style={[tabular, { color: C.ink, fontSize: 40, fontWeight: '700', letterSpacing: -1 }]}>{number}</Text>
        <Text allowFontScaling={false} style={{ color: C.soft, fontSize: 20, fontWeight: '600' }}>{unit}</Text>
      </View>
      <Text numberOfLines={1} style={[s.soft, tabular, { textAlign: 'center', marginBottom: 8 }]}>
        {trip.height === null ? t('Höhe noch unbekannt') : t('Höhe {x}, ↑ {y}, ↓ {z}', { x: whole(trip.height), y: whole(trip.up), z: whole(trip.down) })}
      </Text>
      {all.length > 2 ? (
        <Svg width={width} height={chart} accessible accessibilityLabel={t('Höhenprofil')}>
          <Shade id="profil" color={C.blue} />
          {[middle + span / 2, middle, middle - span / 2].map((h) => (
            <G key={h}>
              <Line x1={left} x2={width - 6} y1={y(h)} y2={y(h)} stroke={C.line} strokeWidth={1} />
              <SvgText x={left - 8} y={y(h) + 4} fill={C.soft} fontSize={12} textAnchor="end">{Math.round(h)}</SvgText>
            </G>
          ))}
          <Path d={`${line}L${x(trip.meters).toFixed(1)} ${bottom}L${left} ${bottom}Z`} fill="url(#profil)" />
          <Path d={line} fill="none" stroke={C.blue} strokeWidth={3} strokeLinecap="round" strokeLinejoin="round" />
          <Circle cx={x(trip.meters)} cy={y(all[all.length - 1][1])} r={5} fill={AMBER} />
          <SvgText x={left} y={chart - 3} fill={C.soft} fontSize={12}>{distanceText(start)}</SvgText>
          <SvgText x={width - 6} y={chart - 3} fill={C.soft} fontSize={12} textAnchor="end">{distanceText(trip.meters)}</SvgText>
        </Svg>
      ) : <Text style={[s.soft, { textAlign: 'center', marginTop: 16 }]}>{t('Das Höhenprofil wird während der Fahrt aufgezeichnet.')}</Text>}
    </View>
  );
}

/** Oberste Kachel der Seite „Live“: Tacho, nach dem Wischen der G-Kreis, dann Strecke mit Höhenprofil. height gibt die Seite vor. */
export function DialCard({ live, max = NO_MAX, height: whole }) {
  const centered = (content) => ({ width, height }) => (
    <View style={{ height, alignItems: 'center', justifyContent: 'center' }}>{height > 0 && content(width, height)}</View>
  );
  const { s } = useTheme();
  return (
    <SwipeCard
      fill style={{ height: whole }}
      pages={[
        [t('Geschwindigkeit'), centered((width, height) => <Dial live={live} max={max.speed} size={Math.min(width, height, (width / 2 - 54) / 0.354 /* rechts bleibt Platz für das Maximum */, 380)} />)],
        [t('G-Kräfte'), centered((width, height) => (live.aligned ? <GDial live={live} max={max} width={width} height={height} />
          : <Text style={[s.soft, { textAlign: 'center' }]}>{t('Zur Kalibrierung einmal geradeaus beschleunigen')}</Text>))],
        ...(live.trip ? [[t('Strecke'), centered((width, height) => <TripView trip={live.trip} width={width} height={height} />)]] : []),
      ]} />
  );
}

/** Eine Karte mit den ausgewählten Messwerten. hint sagt, wie die G-Kräfte erscheinen. */
export function ValuesCard({ live, forces, extra, hint }) {
  const { s } = useTheme();
  if (!forces.length && !extra.length) return null;
  const learning = hint && forces.length > 0 && !live.aligned;
  return (
    <View style={[s.card, { gap: 8, paddingHorizontal: 14, paddingVertical: 14 }]}>
      {forces.length > 0 && <Tiles inner big columns={columnsFor(forces.length)} items={forces} />}
      {extra.length > 0 && <Tiles inner big columns={columnsFor(extra.length)} items={extra} />}
      {learning && <Text style={s.soft}>{t('Zur Kalibrierung einmal geradeaus beschleunigen')}</Text>}
    </View>
  );
}

/** Messwerte während der Messung, mit den Maxima seit dem Beginn des Laufs. */
export function LiveView({ live: source, forces, main, obd = true }) {
  const live = useLive(source);
  const peaks = { speed: live.peakSpeed, gas: live.peakForward, brake: live.peakBrake, side: live.peakSide, left: live.peakLeft, right: live.peakRight };
  return <ValuesCard hint live={live} forces={forceTiles(live, peaks, forces, main)} extra={obd ? obdTiles(live) : []} />;
}

const styles = StyleSheet.create({
  grounds: { flexDirection: 'row', justifyContent: 'space-between', paddingVertical: 14, paddingHorizontal: 14 },
  ground: { width: 42, height: 42, borderRadius: 21, borderWidth: 2.5, padding: 2.5 },
  groundFill: { flex: 1, borderRadius: 20, borderWidth: 1 },
  state: { borderRadius: 30, borderCurve: 'continuous', padding: 20, minHeight: 190, overflow: 'hidden' },
  rule: { height: 1, opacity: 0.35, marginTop: 8, marginBottom: 7 },
  stateCurve: { position: 'absolute', right: -6, bottom: 0 },
  numbers: { flexDirection: 'row', alignItems: 'center', gap: 14 },
  big: { flex: 1, flexDirection: 'row', alignItems: 'baseline', gap: 7 },
  beside: { minWidth: 96, paddingLeft: 14, paddingVertical: 5, gap: 1 },
  parting: { position: 'absolute', left: 0, top: 0, bottom: 0, width: 1.5, borderRadius: 1, opacity: 0.3 },
  stateUnit: { fontSize: 22, fontWeight: '600' },
  stateNumber: { fontSize: 88, fontWeight: '700', letterSpacing: -3.5, flexShrink: 1, ...tabular },
  headRoom: { position: 'absolute', top: 0, left: 0, right: 0, height: 220 }, // reicht für die Titelleiste
  tile: { flex: 1, borderRadius: 16, borderCurve: 'continuous', paddingHorizontal: 10, paddingVertical: 9, gap: 1 },
  source: { paddingHorizontal: 3, gap: 1, minHeight: 30, justifyContent: 'center' },
  third: { flex: 1 },
  narrow: { flex: 0.86 }, // „Kalibrierung“ ist kürzer als die Angaben daneben
  sourceName: { flexDirection: 'row', alignItems: 'center', alignSelf: 'center', maxWidth: '100%', gap: 5 },
  sources: { flexDirection: 'row', alignItems: 'stretch', paddingHorizontal: 8 },
  tileBig: { paddingHorizontal: 12, paddingVertical: 10, gap: 2 },
  swipeHead: { flexDirection: 'row', alignItems: 'center', paddingLeft: 20, paddingRight: 14 },
  speedNumber: { fontWeight: '700', textAlign: 'center', ...tabular },
  title: { fontSize: 28, fontWeight: '700', letterSpacing: -0.4 },
  head: { flexDirection: 'row', alignItems: 'center', gap: 10, minHeight: 44 },
  ring: { width: 44, height: 44, borderRadius: 22, alignItems: 'center', justifyContent: 'center' },
  avatar: { alignItems: 'center', justifyContent: 'center' },
  chips: { flexDirection: 'row', gap: 6, paddingHorizontal: 14, paddingVertical: 14 },
  chip: { flex: 1, minHeight: 44, borderRadius: 22, alignItems: 'center', justifyContent: 'center' },
  glass: { borderRadius: 27 },
  flat: { shadowColor: '#000000', shadowOpacity: 0.25, shadowRadius: 12, shadowOffset: { width: 0, height: 3 } },
  glassInner: { minHeight: 54, alignItems: 'center', justifyContent: 'center' },
  swipe: { marginHorizontal: -20 },
  swipeDelete: { position: 'absolute', top: 7, bottom: 7, right: 8, width: REVEAL - 14, borderRadius: 30, borderCurve: 'continuous', alignItems: 'center', justifyContent: 'center' },
  swipeFront: { paddingHorizontal: 20 },
});
