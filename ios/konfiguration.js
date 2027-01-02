// Was auf „Messen“ und „Live“ zu sehen ist: Messwerte, Kacheln und die Anzeige beim Messen. Dazu die Blätter in den Einstellungen.
import { useEffect, useMemo, useRef, useState } from 'react';
import { Animated, Image, PanResponder, Pressable, ScrollView, StyleSheet, Switch, Text, View } from 'react-native';
import { Chips, FORCES, Icon, LIVE, SEEN, LinkRow, SwitchRow, tabular, useTheme } from './anzeige';
import { MOST, USUAL, carChoice, carName, sampleLine } from './autowerte';
import { activeCar, current } from './garage';
import { Grip, LockProvider } from './griff';
import { VALUES, fitting } from './obd';
import { LOGO_LOOKS, logoSource } from './logobild';
import { SIGNALS } from './signal';
import { unitName } from './einheit';
import { t, unitText } from './sprache';
import { hz } from './takt';

/** Kacheln je Seite in der Reihenfolge ab Werk. */
const TILES = {
  measure: ['Messen', [['sources', 'Statusbar'], ['main', 'Hauptkachel'], ['live', 'Live-Werte'], ['last', 'Letzte Fahrt'], ['best', 'Bestwerte']]],
  speed: ['Live', [['sourcesLive', 'Statusbar'], ['dial', 'Hauptkachel'], ['values', 'Messwerte']]],
};
const TILE_NAMES = Object.fromEntries(Object.values(TILES).flatMap(([, tiles]) => tiles));
export const isTile = (key) => key in TILE_NAMES;
/** Schlüssel der Kacheln einer Seite in der gewählten Reihenfolge. page ist 'measure' oder 'speed'. */
export function tilesOf(cfg, page) {
  const all = TILES[page][1].map(([key]) => key);
  const own = (cfg.order?.[page] ?? []).filter((key) => all.includes(key));
  return [...new Set([...own, ...all])];
}
/** Bis 1.28.1 stand der Status an zweiter Stelle. Wer nichts verschoben hat, bekommt die neue Reihenfolge. */
export function newOrder(order) {
  const old = { measure: 'main,sources,live,last,best', speed: 'dial,sourcesLive,values' };
  return Object.fromEntries(Object.entries(order).filter(([page, list]) => list.join() !== old[page]));
}
/** Bis 1.21 galt die Statuszeile für beide Seiten zusammen. */
export const oldHidden = (hidden, order) => (!order && hidden.includes('sources') ? [...hidden, 'sourcesLive'] : hidden);

/** Bis 1.28.3 galt eine feste Reihenfolge, und die Auswahl stand gespeichert, wie sie angetippt wurde. */
export const oldOrder = (list, all) => all.filter((key) => list.includes(key));

/** Fahrzeugdaten, die zum Auto passen. */
const offered = (cfg) => fitting(cfg.devices.obd, activeCar(cfg));

/**
 * Was auf „Messen“ zu sehen ist: { forces, obd }. Ohne Smart-Auswahl gilt die eigene Liste.
 * Sonst zählt das Ziel: beim Beschleunigen der Schub und die Leistung, beim Bremsen die Verzögerung und der Weg, bei einer Strecke zuerst die Geschwindigkeit.
 */
export function liveChoice(cfg) {
  const { main, smart, forces } = cfg;
  if (!smart) return { forces, obd: true };
  const car = activeCar(cfg);
  if (main.brakes) return { forces: ['gas', 'way', 'speed', 'slope'], obd: false };
  if (main.meters) return { forces: ['speed', 'gas', 'way', 'slope'], obd: true };
  return { forces: ['gas', car && current(car).kg ? 'power' : 'speed', 'way', 'slope'], obd: true };
}

/** Namen der gewählten Werte in einer Zeile */
export const valueNames = (forces, keys) => [...forces.map((key) => LIVE[key]), ...keys.map((key) => VALUES[key].name)].map((name) => t(name)).join(', ') || t('Keine');

/** Zeilen für die Einstellungen: [Blatt, Name, was gerade gilt] */
export function configRows(cfg) {
  return [
    ['values', 'Messwerte nach der Fahrt', valueNames(cfg.seenForces, cfg.obdValues)],
    ['tiles', 'Kacheln', cfg.hidden.length ? t('Ausgeblendet: {x}', { x: [...new Set(cfg.hidden.map((key) => t(TILE_NAMES[key])))].join(', ') }) : t('Alle sichtbar')],
  ];
}

const Sheet = ({ children }) => (
  <ScrollView contentInsetAdjustmentBehavior="automatic" contentContainerStyle={styles.page}>{children}</ScrollView>
);

export function CheckRow({ label, detail, on, locked, first, role = 'checkbox', onPress }) {
  const { C, s } = useTheme();
  return (
    <Pressable
      accessibilityRole={role} accessibilityState={role === 'radio' ? { selected: on } : { checked: on, disabled: locked }} disabled={locked} onPress={onPress}
      style={[s.row, !first && s.divider, locked && { opacity: 0.4 }]}>
      <Text style={[s.text, { flex: 1 }, on && { fontWeight: '600' }]}>{label}</Text>
      {detail ? <Text style={s.soft}>{detail}</Text> : null}
      <View style={{ width: 24 }}>{on && <Icon name="check" color={C.blue} size={22} />}</View>
    </Pressable>
  );
}

/** Gewählte Werte zum Verschieben und Abwählen, darunter die übrigen zum Dazunehmen. all = [Schlüssel], chosen die gewählten in ihrer Reihenfolge, names(key) = [Name, Einheit], most = so viele höchstens. */
function PickList({ all, chosen, names, onChange, quick, most = Infinity }) {
  const { s } = useTheme();
  const list = chosen.filter((key) => all.includes(key));
  const rest = all.filter((key) => !list.includes(key));
  // Was das Auto gerade nicht liefert, bleibt gemerkt
  const change = (next) => onChange([...next, ...chosen.filter((key) => !all.includes(key))]);
  return (
    <>
      {list.length > 0 && <DragList keys={list} rows={list} names={(key) => names(key)[0]} isOn={() => true} onSwitch={(key) => change(list.filter((k) => k !== key))} onOrder={change} />}
      {(rest.length > 0 || quick) && (
        <View style={s.list}>
          {quick && <LinkRow first label={t(rest.length ? 'Alle auswählen' : 'Keine auswählen')} onPress={() => change(rest.length ? [...list, ...rest] : [])} />}
          {rest.map((key, i) => <CheckRow key={key} first={!quick && !i} label={names(key)[0]} detail={names(key)[1]} on={false} locked={list.length >= most} onPress={() => change([...list, key])} />)}
        </View>
      )}
    </>
  );
}

/** Zwei Listen: Fahrdynamik aus all und Fahrzeugdaten. onForces und onKeys bekommen die neue Auswahl samt Reihenfolge. */
function ValueLists({ all, forces, keys, chosen, onForces, onKeys, hint }) {
  const { s } = useTheme();
  return (
    <>
      <Text accessibilityRole="header" style={s.heading}>{t('Fahrdynamik')}</Text>
      <PickList all={Object.keys(all)} chosen={forces} names={(key) => [t(all[key])]} onChange={onForces} />
      <Text accessibilityRole="header" style={s.heading}>{t('Fahrzeugdaten (OBD)')}</Text>
      {hint}
      <PickList quick all={keys} chosen={chosen} names={(key) => [t(VALUES[key].name), unitText(VALUES[key].unit)]} onChange={onKeys} />
    </>
  );
}

/** Blatt, dessen Zeilen sich verschieben lassen. Solange gezogen wird, rollt es nicht. */
export function DragSheet({ children }) {
  const [held, setHeld] = useState(false);
  return (
    <ScrollView scrollEnabled={!held} contentInsetAdjustmentBehavior="automatic" contentContainerStyle={styles.page}>
      <LockProvider value={setHeld}>{children}</LockProvider>
    </ScrollView>
  );
}

/**
 * Blatt „Messung – Messwerte“: was der Adapter abfragt und was auf „Messen“ und „Live“ steht. Kennt die App das Auto schon, stehen nur die Fahrzeugdaten da, die es liefert.
 * expect(cfg) schätzt die Abtastrate mit dieser Auswahl, siehe expectedRate.
 */
export function MeasuredPicker({ cfg, onChange, expect }) {
  const { C, s } = useTheme();
  const { devices } = cfg;
  const keys = offered(cfg);
  const rate = expect(cfg);
  const smart = liveChoice({ ...cfg, smart: true });
  return (
    <DragSheet>
      <Text style={[s.soft, styles.hint]}>{t('Diese Werte werden aufgezeichnet und in den Tabs „Messen“ und „Live“ als Kacheln angezeigt.')}</Text>
      <View style={s.list}>
        <SwitchRow first label={t('Smart-Auswahl für „Messen“')} detail={t('Fahrdynamik passend zum Ziel {x}', { x: cfg.main.label })} value={cfg.smart} onChange={(smart) => onChange({ smart })} />
      </View>
      {cfg.smart && (
        <Text style={[s.soft, styles.hint]}>
          {[t('„Messen“ zeigt: {x}.', { x: smart.forces.map((key) => t(key === 'gas' ? FORCES[cfg.main.brakes ? 'brake' : 'gas'] : LIVE[key])).join(', ') }), !smart.obd && t('Fahrzeugdaten entfallen beim Bremsen.'), t('Die Auswahl unter „Fahrdynamik“ gilt dann nur für „Live“.')].filter(Boolean).join(' ')}
        </Text>
      )}
      <ValueLists
        all={LIVE} forces={cfg.forces} keys={keys} chosen={cfg.measured} onForces={(forces) => onChange({ forces })} onKeys={(measured) => onChange({ measured })}
        hint={(
          <>
            <View style={s.list}>
              <SwitchRow first label={t('Alle Werte für die Analyse erfassen')} value={cfg.recordAll} onChange={(recordAll) => onChange({ recordAll })} />
              {rate && (
                <View accessible style={[s.row, s.divider]}>
                  <Text style={[s.text, { flex: 1 }]}>{t('OBD-Abtastrate, geschätzt')}</Text>
                  <Text style={[s.text, tabular, { color: C.soft }]}>{t('ca. {x}', { x: hz(rate.main) })}</Text>
                </View>
              )}
            </View>
            <Text style={[s.soft, styles.hint]}>
              {[t(cfg.recordAll ? 'Nicht ausgewählte Werte werden für die Analyse mit erfasst, jedoch nicht als Kachel im Tab „Messen“ und „Live“ angezeigt.' : 'Nur ausgewählte Werte werden abgefragt, dafür mit höherer Abtastrate. Die Analyse ist dann eingeschränkt, z. B. bei Zustand und Schaltpunkten.'),
                rate && rate.rpm > rate.main * 1.2 && t('Drehzahl und Geschwindigkeit werden mit ca. {x} abgefragt.', { x: hz(rate.rpm) })].filter(Boolean).join(' ')}
            </Text>
          </>
        )} />
      <Text style={[s.soft, styles.hint]}>
        {[
          !devices.obd && t('Verfügbar bei verbundenem OBD-Adapter.'),
          t(devices.obd?.offers ? 'Es werden nur vom Fahrzeug unterstützte Werte aufgeführt.' : 'Der Umfang ist fahrzeugabhängig. Nach der ersten Verbindung werden nur unterstützte Werte aufgeführt.'),
          t('Reihenfolge über den Griff rechts ändern.'),
        ].filter(Boolean).join(' ')}
      </Text>
    </DragSheet>
  );
}

/** Werte unter der großen Zahl in CarPlay, mit einer Vorschau der Kachel. Gehört in ein DragSheet. */
export function CarPicker({ cfg, onChange }) {
  const { s } = useTheme();
  return (
    <>
      <Text accessibilityRole="header" style={s.heading}>{t('Werte in CarPlay')}</Text>
      <View accessible style={styles.tile}>
        <Text allowFontScaling={false} numberOfLines={1} style={[tabular, { color: '#FFFFFF', fontSize: 29, fontWeight: '700' }]}>{`74 ${unitName()}`}</Text>
        <Text allowFontScaling={false} numberOfLines={2} adjustsFontSizeToFit minimumFontScale={0.75} style={[tabular, { color: '#FFFFFF', fontSize: 14, fontWeight: '500' }]}>{sampleLine(cfg.carValues)}</Text>
      </View>
      <PickList all={carChoice(cfg.devices.obd, activeCar(cfg))} chosen={cfg.carValues} most={MOST} names={(key) => [carName(key)]} onChange={(carValues) => onChange({ carValues })} />
      <Text style={[s.soft, styles.hint]}>{t('Höchstens {x} Werte. Zeit und Strecke erscheinen nur, solange die Zeit läuft, Fahrzeugdaten nur mit OBD-Adapter.', { x: MOST })}</Text>
      {cfg.carValues.join() !== USUAL.join() && <View style={s.list}><LinkRow first label={t('Auswahl zurücksetzen')} onPress={() => onChange({ carValues: USUAL })} /></View>}
    </>
  );
}

/** Symbol der App in der Live-Kachel, solange sie auf den Start wartet */
export function LogoPicker({ value, onChange }) {
  const { s } = useTheme();
  return (
    <>
      <Text accessibilityRole="header" style={s.heading}>{t('App-Symbol in CarPlay')}</Text>
      <View accessible style={[styles.tile, styles.ready]}>
        <Image source={logoSource(value)} style={styles.logo} />
        <Text allowFontScaling={false} numberOfLines={1} style={{ color: '#FFFFFF', fontSize: 21, fontWeight: '700' }}>Nullhundert</Text>
      </View>
      <Chips value={value} onChange={onChange} choices={LOGO_LOOKS.map(([key, name]) => [key, t(name)])} />
      <Text style={[s.soft, styles.hint]}>{t('Gilt für die Live-Aktivität in Bereitschaft. Der Symbolstil aus den CarPlay-Einstellungen lässt sich nicht automatisch übernehmen.')}</Text>
    </>
  );
}

/** Blatt „Anzeige – Messwerte“: was nach der Fahrt zu sehen ist. */
export function ValuePicker({ cfg, onChange }) {
  const { s } = useTheme();
  return (
    <DragSheet>
      <Text style={[s.soft, styles.hint]}>{t('Diese Werte werden in Bestwerten, Fahrtdetails, Diagrammen, Karte und Vergleich angezeigt, sofern sie aufgezeichnet wurden.')}</Text>
      <ValueLists
        all={SEEN} forces={cfg.seenForces} keys={Object.keys(VALUES)} chosen={cfg.obdValues} onForces={(seenForces) => onChange({ seenForces })} onKeys={(obdValues) => onChange({ obdValues })} />
      <Text style={[s.soft, styles.hint]}>{t('Reihenfolge über den Griff rechts ändern.')}</Text>
    </DragSheet>
  );
}

const ROW = 58; // Höhe einer Zeile zum Verschieben

/** Eine Zeile, die sich am Griff verschieben lässt. onMove(key, Stelle) meldet jede neue Stelle, onDrop das Ende. */
function DragRow({ id, label, index, count, on, onSwitch, onMove, onDrop }) {
  const { C, s } = useTheme();
  const top = useRef(new Animated.Value(index * ROW)).current;
  const [dragged, setDragged] = useState(false);
  const now = useRef({});
  now.current = { index, count, onMove, onDrop };
  useEffect(() => {
    if (!dragged) Animated.spring(top, { toValue: index * ROW, useNativeDriver: false, speed: 24, bounciness: 3 }).start();
  }, [index, dragged]);
  const drag = useMemo(() => {
    let start = 0;
    const end = () => {
      setDragged(false);
      now.current.onDrop();
    };
    return PanResponder.create({
      onStartShouldSetPanResponder: () => true,
      onMoveShouldSetPanResponder: () => true,
      onPanResponderTerminationRequest: () => false,
      onPanResponderGrant: () => {
        start = now.current.index * ROW;
        top.stopAnimation();
        setDragged(true);
      },
      onPanResponderMove: (_, { dy }) => {
        const y = Math.max(0, Math.min((now.current.count - 1) * ROW, start + dy));
        top.setValue(y);
        const place = Math.round(y / ROW);
        if (place !== now.current.index) now.current.onMove(id, place);
      },
      onPanResponderRelease: end,
      onPanResponderTerminate: end,
    });
  }, [id]);
  const step = (by) => {
    const place = Math.max(0, Math.min(count - 1, index + by));
    if (place === index) return;
    onMove(id, place);
    onDrop();
  };
  const [name, rest] = label.split(' ('); // Der Zusatz in Klammern steht kleiner dahinter
  return (
    <Animated.View style={[styles.drag, { top, backgroundColor: C.card }, dragged && styles.lifted]}>
      <View accessible accessibilityLabel={label} style={styles.name}>
        <Text numberOfLines={1} style={[s.text, !on && { color: C.soft }]}>{name}</Text>
        {rest && <Text numberOfLines={1} adjustsFontSizeToFit minimumFontScale={0.7} style={[s.soft, { flex: 1, fontSize: 13 }]}>({rest}</Text>}
      </View>
      <Switch accessibilityLabel={label} value={on} onValueChange={onSwitch} style={{ alignSelf: 'center' }} trackColor={{ true: C.button, false: C.off }} />
      <Grip>
        {(hold) => (
          <View
            {...drag.panHandlers} onTouchStart={() => hold(true)} onTouchEnd={() => hold(false)} onTouchCancel={() => hold(false)} style={styles.handle}
            accessible accessibilityRole="adjustable" accessibilityLabel={t('{x} verschieben', { x: label })} accessibilityValue={{ text: t('Platz {x} von {y}', { x: index + 1, y: count }) }}
            accessibilityActions={[{ name: 'increment' }, { name: 'decrement' }]} onAccessibilityAction={(e) => step(e.nativeEvent.actionName === 'increment' ? 1 : -1)}>
            {[0, 1, 2].map((i) => <View key={i} pointerEvents="none" style={{ width: 20, height: 2, borderRadius: 1, backgroundColor: C.soft }} />)}
          </View>
        )}
      </Grip>
      {!dragged && index < count - 1 && <View pointerEvents="none" style={[styles.under, { backgroundColor: C.line }]} />}
    </Animated.View>
  );
}

/** Zeilen zum Verschieben, jede mit Schalter. keys = Reihenfolge, rows = dieselben Schlüssel in fester Folge, onOrder bekommt die neue Reihenfolge. */
function DragList({ keys, rows, names, isOn, onSwitch, onOrder }) {
  const { s } = useTheme();
  const [moving, setMoving] = useState(null); // Reihenfolge, solange gezogen wird
  const latest = useRef(null);
  const list = moving ?? keys;
  latest.current = list;
  const move = (key, place) => {
    const next = latest.current.filter((k) => k !== key);
    next.splice(place, 0, key);
    latest.current = next;
    setMoving(next);
  };
  const drop = () => {
    onOrder(latest.current);
    setMoving(null);
  };
  return (
    <View style={[s.list, { paddingVertical: 0, paddingRight: 0, height: list.length * ROW }]}>
      {/* Immer in derselben Folge gezeichnet, sonst bricht das Ziehen ab */}
      {[...rows].sort().map((key) => (
        <DragRow key={key} id={key} label={names(key)} index={list.indexOf(key)} count={list.length} on={isOn(key)} onMove={move} onDrop={drop} onSwitch={(on) => onSwitch(key, on)} />
      ))}
    </View>
  );
}

/** Die Kacheln einer Seite zum Ausblenden und Verschieben. */
const TileList = ({ page, cfg, onChange }) => (
  <DragList
    keys={tilesOf(cfg, page)} rows={TILES[page][1].map(([key]) => key)} names={(key) => t(TILE_NAMES[key])} isOn={(key) => !cfg.hidden.includes(key)} onOrder={(list) => onChange({ order: { ...cfg.order, [page]: list } })}
    onSwitch={(key, on) => onChange({ hidden: on ? cfg.hidden.filter((k) => k !== key) : [...cfg.hidden, key] })} />
);

/** Blatt für die Kacheln auf „Messen“ und „Live“: ausblenden und verschieben. */
export function TilePicker({ cfg, onChange }) {
  const { s } = useTheme();
  const changed = Object.keys(TILES).some((page) => tilesOf(cfg, page).join() !== TILES[page][1].map(([key]) => key).join());
  return (
    <DragSheet>
      <Text accessibilityRole="header" style={[s.heading, { marginTop: 0 }]}>{t('Messen')}</Text>
      <TileList page="measure" cfg={cfg} onChange={onChange} />
      <Text accessibilityRole="header" style={s.heading}>{t('Live')}</Text>
      <TileList page="speed" cfg={cfg} onChange={onChange} />
      <Text style={[s.soft, styles.hint]}>{t('Reihenfolge über den Griff rechts ändern.')}</Text>
      {changed && <View style={s.list}><LinkRow first label={t('Reihenfolge zurücksetzen')} onPress={() => onChange({ order: {} })} /></View>}
    </DragSheet>
  );
}

/** Blatt mit einer langen Auswahl, wofür das Menü von iOS zu klein ist. options = [{ title, detail, selected, onPress }] */
export function OptionList({ options, onDone }) {
  const { C, s } = useTheme();
  return (
    <Sheet>
      <View style={s.list}>
        {options.map((o, i) => (
          <Pressable
            key={i} accessibilityRole="radio" accessibilityState={{ selected: !!o.selected }} style={[s.row, { minHeight: 60 }, i > 0 && s.divider]}
            onPress={() => {
              onDone();
              o.onPress();
            }}>
            <View style={{ flex: 1 }}>
              <Text numberOfLines={1} style={[s.text, tabular, { fontWeight: o.selected || o.detail ? '600' : '400' }]}>{o.title}</Text>
              {o.detail && <Text numberOfLines={2} style={[s.soft, tabular, { fontSize: 14 }]}>{o.detail}</Text>}
            </View>
            <View style={{ width: 24 }}>{o.selected && <Icon name="check" color={C.blue} size={22} />}</View>
          </Pressable>
        ))}
      </View>
    </Sheet>
  );
}

/** Blatt mit den Anzeigen beim Messen. Oben im Blatt läuft die Probe. */
export function SignalPicker({ cfg, onPick }) {
  const { s } = useTheme();
  return (
    <>
      <View style={s.list}>
        {SIGNALS.map(([key, name], i) => (
          <CheckRow key={key} role="radio" first={!i} label={t(name)} on={cfg.signal === key} onPress={() => onPick(key)} />
        ))}
      </View>
      <Text style={[s.soft, styles.hint]}>{t('Rot heißt außerhalb des Messbereichs, orange darin, grün Ziel erreicht. Antippen zeigt eine Probe.')}</Text>
    </>
  );
}

const styles = StyleSheet.create({
  // So groß wie auf dem Dashboard, in der Farbe der laufenden Messung
  ready: { flexDirection: 'row', alignItems: 'center', justifyContent: 'flex-start', minHeight: 56, gap: 8, marginBottom: 12, backgroundColor: '#1C1C1E', borderWidth: StyleSheet.hairlineWidth, borderColor: '#48484C' },
  logo: { width: 26, height: 26, borderRadius: 6 },
  tile: { alignSelf: 'center', width: 210, minHeight: 95, borderRadius: 20, paddingHorizontal: 14, paddingVertical: 7, justifyContent: 'center', gap: 2, backgroundColor: '#B35400' },
  page: { paddingHorizontal: 16, paddingTop: 12, paddingBottom: 20, gap: 12 },
  hint: { paddingHorizontal: 4, fontSize: 13 },
  drag: { position: 'absolute', left: 0, right: 0, height: ROW, flexDirection: 'row', alignItems: 'center', gap: 10, paddingLeft: 20 },
  lifted: { zIndex: 1, elevation: 6, boxShadow: '0 3px 12px rgba(0, 0, 0, 0.28)' },
  handle: { width: 56, height: ROW, alignItems: 'center', justifyContent: 'center', gap: 4 },
  name: { flex: 1, flexDirection: 'row', alignItems: 'baseline', gap: 5 },
  under: { position: 'absolute', left: 20, right: 0, bottom: 0, height: StyleSheet.hairlineWidth },
});
