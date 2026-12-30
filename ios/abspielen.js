// Eine Fahrt abspielen: Karte, Diagramm und Messwerte teilen sich dieselbe Stelle.
import { useMemo, useState, useSyncExternalStore } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Icon, tabular, useTheme } from './anzeige';
import { Slider, kindFor, sign } from './diagramm';
import { toUnit } from './einheit';
import { TrackMap } from './karte';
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
      <Pressable
        accessibilityRole="button" accessibilityLabel={t(playing ? 'Anhalten' : 'Fahrt abspielen')} hitSlop={6} onPress={() => player.toggle()}
        style={({ pressed }) => [styles.round, { width: size, height: size, borderRadius: size / 2, backgroundColor: C.button, opacity: pressed ? 0.7 : 1 }]}>
        <Icon name={playing ? 'pause' : 'play'} color="#FFFFFF" size={size * 0.5} />
      </Pressable>
      {speed && <Pressable
        accessibilityRole="button" accessibilityLabel={t('Tempo beim Abspielen: {x}-fach', { x: decimal(rate, rate < 1 ? 2 : 0) })} hitSlop={6} onPress={() => player.faster()}
        style={[styles.rate, { backgroundColor: C.inner }]}>
        <Text style={[tabular, { color: C.blue, fontSize: 15, fontWeight: '600' }]}>{rate < 1 ? { 0.5: '½', 0.25: '¼' }[rate] : rate}×</Text>
      </Pressable>}
    </View>
  );
}

const clock = (seconds, long) => (long ? `${Math.floor(seconds / 60)}:${String(Math.floor(seconds % 60)).padStart(2, '0')}` : `${decimal(seconds, 1)} s`);

/** Kleine Karte mit Auto und Abspielknopf. Antippen öffnet sie groß. */
export function MiniMap({ track: whole, player, height, onOpen }) {
  const track = useMemo(() => wayBetween(whole, player.last * player.step), [whole, player]);
  const { at } = usePlayer(player);
  return (
    <View style={styles.mini}>
      <Pressable accessibilityRole="button" accessibilityLabel={t('Karte groß öffnen')} onPress={onOpen}><TrackMap track={track} height={height} car={placeAt(track, at * player.step)} /></Pressable>
      <View style={styles.corner}><PlayButton player={player} /></View>
    </View>
  );
}

/** Große Karte mit Auto, Zeitleiste und Messwerten. data wie in Charts, track = [[t, Breite, Länge]], zero = Stelle, an der die Zeit 0 ist. */
export function ReplayMap({ data, step, track: whole, zero = 0, speeds }) {
  const { C } = useTheme();
  const { bottom } = useSafeAreaInsets();
  const player = useMemo(() => new Player(data.speed.length, step, speeds), [data, step]);
  const track = useMemo(() => wayBetween(whole, player.last * step), [whole, player]);
  const { at } = usePlayer(player);
  const [size, setSize] = useState(null);
  const [width, setWidth] = useState(0);
  const i = Math.round(at);
  const extras = Object.keys(data.obd ?? {});
  const value = (key, list) => {
    const kind = kindFor(key, extras);
    return { label: t(kind.brief ?? kind.name), value: sign(key === 'speed' ? toUnit(list[i]) : list[i], kind.digits), unit: kind.unit() };
  };
  const items = [value('speed', data.speed), value('g', data.g), ...(data.height ? [value('height', data.height)] : []), ...extras.map((key) => value(key, data.obd[key]))];
  const long = player.last * step > 90;
  const seconds = (at - zero) * step;
  const meters = Math.abs(data.way[i]) < 10000 ? `${sign(data.way[i], 0)} m` : `${sign(data.way[i] / 1000, 1)} km`;
  // Alle Werte passen ohne Rollen hinein, bei vielen in vier Spalten und etwas kleiner
  const many = items.length > 9;
  return (
    <View style={{ flex: 1 }}>
      <View style={{ flex: 1 }} onLayout={(e) => setSize(e.nativeEvent.layout.height)}>
        {size && <TrackMap track={track} interactive room={size} car={placeAt(track, at * step)} />}
      </View>
      <View style={[styles.panel, { backgroundColor: C.card, paddingBottom: Math.max(16, bottom) }]} onLayout={(e) => setWidth(e.nativeEvent.layout.width - 32)}>
        <View style={{ flexDirection: 'row', alignItems: 'center', gap: 12 }}>
          <PlayButton player={player} />
          <View style={{ flex: 1, flexDirection: 'row', justifyContent: 'flex-end', alignItems: 'baseline', gap: 14 }}>
            <Text accessibilityLabel={`${t('Strecke')} ${meters}`} style={[tabular, { color: C.soft, fontSize: 20, fontWeight: '600' }]}>{meters}</Text>
            <Text style={[tabular, { color: C.ink, fontSize: 20, fontWeight: '700' }]}>{seconds < 0 ? '−' : ''}{clock(Math.abs(seconds), long)}</Text>
          </View>
        </View>
        {width > 0 && <Slider width={width} share={at / Math.max(1, player.last)} onShare={(share) => player.seek(share * player.last)} onStep={(by) => player.seek(at + by * 5)} text={clock(Math.abs(seconds), long)} />}
        <View style={[styles.values, many && { rowGap: 5 }]}>
          {items.map((item) => (
            <View key={item.label} style={{ width: many ? '25%' : '33.3%', paddingRight: many ? 6 : 8 }}>
              <Text numberOfLines={1} style={{ color: C.soft, fontSize: many ? 11 : 12 }}>{item.label}</Text>
              <Text numberOfLines={1} adjustsFontSizeToFit minimumFontScale={0.7} style={[tabular, { color: C.ink, fontSize: many ? 16 : 19, fontWeight: '600' }]}>{item.value}<Text style={{ color: C.soft, fontSize: many ? 11 : 13, fontWeight: '400' }}> {item.unit}</Text></Text>
            </View>
          ))}
        </View>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  mini: { borderRadius: 22, borderCurve: 'continuous', overflow: 'hidden' },
  corner: { position: 'absolute', left: 12, bottom: 12 },
  round: { alignItems: 'center', justifyContent: 'center' },
  rate: { minWidth: 44, height: 32, borderRadius: 16, paddingHorizontal: 10, alignItems: 'center', justifyContent: 'center' },
  panel: { marginTop: -26, paddingHorizontal: 16, paddingTop: 14, gap: 4, borderTopLeftRadius: 26, borderTopRightRadius: 26, borderCurve: 'continuous' },
  values: { flexDirection: 'row', flexWrap: 'wrap', rowGap: 10 },
});
