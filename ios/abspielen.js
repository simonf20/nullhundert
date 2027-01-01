// Eine Fahrt abspielen: Karte, Diagramm und Messwerte teilen sich dieselbe Stelle.
import { useEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react';
import { Animated, PanResponder, Platform, Pressable, StyleSheet, Text, View } from 'react-native';
import { GlassView } from 'expo-glass-effect';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { GLASS, Icon, tabular, useTheme } from './anzeige';
import { PlainChart, Slider, kindFor, sign } from './diagramm';
import { obdShown, toUnit, turnPower } from './einheit';
import { Grip } from './griff';
import { TrackMap } from './karte';
import { SWITCHER, Switcher } from './umschalter';
import { Places } from './orte';
import { decimal, t } from './sprache';
import { placeAt, wayBetween } from './verlauf';

const FRAME = 100; // ms

/**
 * Stelle in einer Fahrt, die sich abspielen lässt. count Werte im Abstand step Sekunden, speeds = wählbare Geschwindigkeiten, start = erste Stelle.
 * at zählt in Werten ab dem Anfang. Am Ende bleibt es stehen, dann beginnt es von vorn. Nur was usePlayer nutzt, zeichnet sich dabei neu.
 */
export class Player {
  constructor(count, step, speeds, start = 0) {
    Object.assign(this, { last: Math.max(0, count - 1), step, speeds, listeners: new Set(), timer: null });
    this.state = { at: Math.max(0, Math.min(this.last, start)), playing: false, rate: speeds[0] };
  }

  set(next) {
    this.state = { ...this.state, ...next };
    this.listeners.forEach((listener) => listener());
  }

  subscribe = (listener) => {
    this.listeners.add(listener);
    return () => {
      this.listeners.delete(listener);
      if (!this.listeners.size) this.stop();
    };
  };

  read = () => this.state;

  seek(at) {
    this.set({ at: Math.max(0, Math.min(this.last, at)) });
  }

  stop() {
    clearInterval(this.timer);
    this.timer = null;
    if (this.state.playing) this.set({ playing: false });
  }

  toggle() {
    if (this.timer) return this.stop();
    if (this.state.at >= this.last) this.seek(0);
    let before = Date.now();
    this.set({ playing: true });
    this.timer = setInterval(() => {
      const now = Date.now();
      this.seek(this.state.at + ((now - before) / 1000 / this.step) * this.state.rate);
      before = now;
      if (this.state.at >= this.last) this.stop();
    }, FRAME);
    return undefined;
  }

  faster() {
    const { speeds, state } = this;
    this.set({ rate: speeds[(speeds.indexOf(state.rate) + 1) % speeds.length] });
  }
}

export const usePlayer = (player) => useSyncExternalStore(player.subscribe, player.read, player.read);

export const RUN_SPEEDS = [1, 0.5, 0.25];
export const DRIVE_SPEEDS = [10, 30, 1];

/** Knopf zum Abspielen und Anhalten, daneben das Tempo. */
export function PlayButton({ player, size = 44, speed = true }) {
  const { C } = useTheme();
  const { playing, rate } = usePlayer(player);
  return (
    <View style={{ flexDirection: 'row', alignItems: 'center', gap: 8 }}>
      <GlassView isInteractive tintColor={C.button} style={[{ borderRadius: size / 2 }, !GLASS && { backgroundColor: C.button }]}>
        <Pressable
          accessibilityRole="button" accessibilityLabel={t(playing ? 'Anhalten' : 'Fahrt abspielen')} hitSlop={6} onPress={() => player.toggle()}
          style={({ pressed }) => [styles.round, { width: size, height: size, opacity: pressed && !GLASS ? 0.7 : 1 }]}>
          <Icon name={playing ? 'pause' : 'play'} color="#FFFFFF" size={size * 0.5} />
        </Pressable>
      </GlassView>
      {speed && <GlassView isInteractive style={[{ borderRadius: 18 }, !GLASS && { backgroundColor: C.inner }]}>
        <Pressable
          accessibilityRole="button" accessibilityLabel={t('Wiedergabegeschwindigkeit: {x}-fach', { x: decimal(rate, rate < 1 ? 2 : 0) })} hitSlop={6} onPress={() => player.faster()}
          style={styles.rate}>
          <Text style={[tabular, { color: C.blue, fontSize: 15, fontWeight: '600' }]}>{rate < 1 ? { 0.5: '½', 0.25: '¼' }[rate] : rate}×</Text>
        </Pressable>
      </GlassView>}
    </View>
  );
}

const clock = (seconds, long) => (long ? `${Math.floor(seconds / 60)}:${String(Math.floor(seconds % 60)).padStart(2, '0')}` : `${decimal(seconds, 1)} s`);

/** Kleine Karte mit Auto und Abspielknopf. Antippen öffnet sie groß. children steht als Zeile darunter in derselben Kachel. */
export function MiniMap({ track: whole, player, height, onOpen, children }) {
  const { C } = useTheme();
  const track = useMemo(() => wayBetween(whole, player.last * player.step), [whole, player]);
  const { at } = usePlayer(player);
  return (
    <View style={styles.mini}>
      <View>
        <Pressable accessibilityRole="button" accessibilityLabel={t('Karte vergrößern')} onPress={onOpen}><TrackMap track={track} height={height} car={placeAt(track, at * player.step)} /></Pressable>
        <View style={styles.corner}><PlayButton player={player} /></View>
      </View>
      {children && <View style={{ backgroundColor: C.card, paddingHorizontal: 20 }}>{children}</View>}
    </View>
  );
}

/**
 * Schublade am unteren Rand: head bleibt immer stehen, darunter liegen Seiten nebeneinander, pages = [[Name, Inhalt], …], first = Seite am Anfang.
 * style = Fläche der Schublade, onWidth meldet ihre Breite, onHeight einmal, wie hoch die Seiten am Anfang sind. Nach unten wischen klappt die Seiten ein, nach oben wieder aus, zur Seite blättert. Alles läuft über eine eigene Geste, sonst zöge iOS das ganze Blatt weg.
 * Die Schublade behält dabei ihre Höhe und schiebt sich nur aus dem Bild, das übernimmt iOS selbst. Änderte sie ihre Höhe, ordnete React Native bei jedem Bild alles neu an, und die Karte dahinter flackerte.
 */
const GRAB = 21; // Griff samt Rand
const LAP = 26; // so weit reicht die Karte hinter die runden Ecken
const ABOVE = SWITCHER + 22; // Umschalter mit Abstand zu den Seiten darunter

const NATIVE = Platform.OS !== 'web';

function Drawer({ head, pages, first, onHeight, onWidth, style }) {
  const { C } = useTheme();
  const [width, setWidth] = useState(0);
  const [page, setPage] = useState(first);
  const [out, setOut] = useState(true);
  const [tall, setTall] = useState({}); // Höhe je Seite
  const at = useRef(new Animated.Value(first)).current;
  const open = useRef(new Animated.Value(1)).current;
  const now = useRef({});
  now.current = { width, page, out, high: (tall[page] ?? 150) + ABOVE, last: pages.length - 1 };
  const go = (n) => {
    setPage(n);
    Animated.spring(at, { toValue: n, speed: 18, bounciness: 3, useNativeDriver: NATIVE }).start();
  };
  const fold = (on) => {
    setOut(on);
    Animated.spring(open, { toValue: on ? 1 : 0, speed: 18, bounciness: 0, useNativeDriver: NATIVE }).start();
  };
  const latest = useRef({});
  latest.current = { go, fold };
  const pan = useMemo(() => {
    let across = false;
    const place = (g) => Math.max(-0.12, Math.min(now.current.last + 0.12, now.current.page - g.dx / Math.max(1, now.current.width)));
    const depth = (g, more = 0) => Math.max(0, Math.min(1, (now.current.out ? 1 : 0) - (g.dy + more) / now.current.high));
    const end = (_, g) => {
      if (across) latest.current.go(Math.max(0, Math.min(now.current.last, now.current.page + Math.max(-1, Math.min(1, Math.round(-(g.dx + g.vx * 160) / Math.max(1, now.current.width)))))));
      else latest.current.fold(depth(g, g.vy * 160) > 0.5);
    };
    return PanResponder.create({
      onMoveShouldSetPanResponder: (_, g) => {
        across = now.current.out && Math.abs(g.dx) > Math.abs(g.dy);
        return Math.hypot(g.dx, g.dy) > 8;
      },
      onPanResponderTerminationRequest: () => false,
      onPanResponderMove: (_, g) => (across ? at.setValue(place(g)) : open.setValue(depth(g))),
      onPanResponderRelease: end,
      onPanResponderTerminate: end,
    });
  }, []);
  const spots = pages.map((_, i) => i);
  const known = width > 0 && spots.every((i) => tall[i] > 0);
  const start = known ? tall[first] + ABOVE : 0;
  useEffect(() => {
    if (start) onHeight(start);
  }, [start > 0]);
  // Erst eine Bewegung übergibt die Werte an iOS. Ohne sie liefe das erste Ziehen noch über React Native.
  useEffect(() => {
    for (const [value, toValue] of [[open, 1], [at, first]]) Animated.timing(value, { toValue, duration: 1, useNativeDriver: NATIVE }).start();
  }, []);
  const highest = known ? Math.max(...spots.map((i) => tall[i])) + ABOVE : undefined;
  const shift = known ? Animated.subtract(highest, Animated.multiply(open, at.interpolate({ inputRange: spots, outputRange: spots.map((i) => tall[i] + ABOVE), extrapolate: 'clamp' }))) : 0;
  return (
    <Animated.View style={[style, { transform: [{ translateY: shift }] }]}>
    <Grip>
      {(hold) => (
        <View
          {...pan.panHandlers} onTouchStart={() => hold(true)} onTouchEnd={() => hold(false)} onTouchCancel={() => hold(false)}
          onLayout={(e) => {
            setWidth(e.nativeEvent.layout.width);
            onWidth(e.nativeEvent.layout.width);
          }}>
          <Pressable accessibilityRole="button" accessibilityLabel={t(out ? 'Werte einklappen' : 'Werte ausklappen')} hitSlop={8} onPress={() => fold(!out)} style={styles.grab}><View style={{ width: 38, height: 5, borderRadius: 3, backgroundColor: C.ghost }} /></Pressable>
          {head}
          <Animated.View pointerEvents={out ? 'auto' : 'none'} style={{ height: highest, overflow: 'hidden', opacity: open }} accessibilityElementsHidden={!out}>
            <View style={{ height: ABOVE, paddingTop: 4 }}><Switcher names={pages.map(([name]) => t(name))} at={page} onChange={go} /></View>
            {width > 0 && (
              <Animated.View style={{ flexDirection: 'row', alignItems: 'flex-start', transform: [{ translateX: Animated.multiply(at, -width) }] }}>
                {pages.map(([name, content], i) => (
                  <View key={name} accessibilityElementsHidden={i !== page} style={{ width }} onLayout={(e) => {
                    const { height: h } = e.nativeEvent.layout;
                    setTall((old) => (Math.abs((old[i] ?? 0) - h) < 1 ? old : { ...old, [i]: h }));
                  }}>
                    {content}
                  </View>
                ))}
              </Animated.View>
            )}
          </Animated.View>
        </View>
      )}
    </Grip>
    </Animated.View>
  );
}

/** Große Karte mit Auto und Zeitleiste, darunter Messwerte, Diagramm und Koordinaten. data wie in Charts, track = [[t, Breite, Länge]], zero = Stelle, an der die Zeit 0 ist, places wie in orte.js. */
export function ReplayMap({ data, step, track: whole, zero = 0, speeds, places }) {
  const { C } = useTheme();
  const { bottom } = useSafeAreaInsets();
  const player = useMemo(() => new Player(data.speed.length, step, speeds), [data, step]);
  const track = useMemo(() => wayBetween(whole, player.last * step), [whole, player]);
  const { at } = usePlayer(player);
  // Die Karte liegt in fester Größe hinter der Schublade. Änderte sie sich beim Ziehen mit, zeichnete iOS sie bei jedem Bild neu und sie flackerte.
  const [area, setArea] = useState(null);
  const [head, setHead] = useState(0); // Höhe der eingeklappten Schublade
  const [pages, setPages] = useState(0); // Höhe der Seiten am Anfang
  const size = useMemo(() => area && head > 0 && pages > 0 ? { width: area.width, height: area.height - head + LAP, hidden: pages } : null, [area, head, pages]);
  const [width, setWidth] = useState(0);
  const i = Math.round(at);
  const extras = Object.keys(data.obd ?? {});
  const value = (key, list) => {
    const kind = kindFor(key, extras);
    return { label: t(kind.brief ?? kind.name), value: sign(key === 'speed' ? toUnit(list[i]) : obdShown(key, list[i]), kind.digits), unit: kind.unit(), turns: key === 'power' };
  };
  const items = [value('speed', data.speed), value('g', data.g), ...(data.height ? [value('height', data.height)] : []), ...extras.map((key) => value(key, data.obd[key]))];
  const long = player.last * step > 90;
  const seconds = (at - zero) * step;
  const meters = Math.abs(data.way[i]) < 10000 ? `${sign(data.way[i], 0)} m` : `${sign(data.way[i] / 1000, 1)} km`;
  // Alle Werte passen ohne Rollen hinein, bei vielen in vier Spalten und etwas kleiner
  const many = items.length > 9;
  return (
    <View
      style={{ flex: 1 }} onLayout={(e) => {
        const { width: wide, height } = e.nativeEvent.layout;
        setArea((old) => (old && old.width === wide && old.height === height ? old : { width: wide, height }));
      }}>
      {size && <View style={{ position: 'absolute', top: 0, left: 0, width: size.width, height: size.height }}><TrackMap track={track} interactive size={size} car={placeAt(track, at * step)} /></View>}
      <Drawer
          first={1} onHeight={setPages} onWidth={setWidth} style={[styles.panel, { backgroundColor: C.card, paddingBottom: Math.max(16, bottom) }]}
          head={(
            <View style={{ gap: 4 }} onLayout={(e) => setHead(Math.round(e.nativeEvent.layout.height) + GRAB + Math.max(16, bottom))}>
              <View style={{ flexDirection: 'row', alignItems: 'center', gap: 12 }}>
                <PlayButton player={player} />
                <View style={{ flex: 1, flexDirection: 'row', justifyContent: 'flex-end', alignItems: 'baseline', gap: 14 }}>
                  <Text accessibilityLabel={`${t('Strecke')} ${meters}`} style={[tabular, { color: C.soft, fontSize: 20, fontWeight: '600' }]}>{meters}</Text>
                  <Text style={[tabular, { color: C.ink, fontSize: 20, fontWeight: '700' }]}>{seconds < 0 ? '−' : ''}{clock(Math.abs(seconds), long)}</Text>
                </View>
              </View>
              {width > 0 && <Slider width={width} share={at / Math.max(1, player.last)} onShare={(share) => player.seek(share * player.last)} onStep={(by) => player.seek(at + by * 5)} text={clock(Math.abs(seconds), long)} />}
            </View>
          )}
          pages={[
            ['Diagramm', <PlainChart key="chart" data={data} step={step} zero={zero} player={player} width={width} />],
            ['Werte', (
              <View key="values" style={[styles.values, many && { rowGap: 5 }]}>
                {items.map((item) => (
                  <Pressable key={item.label} disabled={!item.turns} onPress={turnPower} style={{ width: many ? '25%' : '33.3%', paddingRight: many ? 6 : 8 }}>
                    <Text numberOfLines={1} style={{ color: C.soft, fontSize: many ? 11 : 12 }}>{item.label}</Text>
                    <Text numberOfLines={1} adjustsFontSizeToFit minimumFontScale={0.7} style={[tabular, { color: C.ink, fontSize: many ? 16 : 19, fontWeight: '600' }]}>{item.value}<Text style={{ color: C.soft, fontSize: many ? 11 : 13, fontWeight: '400' }}> {item.unit}</Text></Text>
                  </Pressable>
                ))}
              </View>
            )],
            ...(places ? [['Start/Ende', <Places key="places" places={places} />]] : []),
          ]} />
    </View>
  );
}

const styles = StyleSheet.create({
  mini: { borderRadius: 22, borderCurve: 'continuous', overflow: 'hidden' },
  corner: { position: 'absolute', left: 12, top: 12 },
  round: { alignItems: 'center', justifyContent: 'center' },
  rate: { minWidth: 48, height: 36, paddingHorizontal: 10, alignItems: 'center', justifyContent: 'center' },
  grab: { alignSelf: 'center', paddingTop: 8, paddingBottom: 8, paddingHorizontal: 20 },
  panel: { position: 'absolute', left: 0, right: 0, bottom: 0, paddingHorizontal: 16, borderTopLeftRadius: 26, borderTopRightRadius: 26, borderCurve: 'continuous' },
  values: { flexDirection: 'row', flexWrap: 'wrap', rowGap: 10 },
});
