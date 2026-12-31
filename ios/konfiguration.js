// Was auf „Messen“ und „Live“ zu sehen ist: Messwerte, Kacheln und die Anzeige beim Messen. Dazu die Blätter in den Einstellungen.
import { useEffect, useMemo, useRef, useState } from 'react';
import { Animated, PanResponder, Pressable, ScrollView, StyleSheet, Switch, Text, View } from 'react-native';
import { Chips, FORCES, Icon, LinkRow, STATUS_LOOKS, SwitchRow, tabular, useTheme } from './anzeige';
import { activeCar } from './garage';
import { Grip, LockProvider } from './griff';
import { FAST_VALUES, VALUES, fitting } from './obd';
import { SIGNALS } from './signal';
import { t, unitText } from './sprache';

/** Kacheln je Seite in der Reihenfolge ab Werk. */
const TILES = {
  measure: ['Messen', [['main', 'Hauptkachel'], ['sources', 'Status (GPS, Kalibrierung, OBD)'], ['live', 'Live-Werte'], ['last', 'Letzte Fahrt'], ['best', 'Bestwerte']]],
  speed: ['Live', [['dial', 'Hauptkachel'], ['sourcesLive', 'Status (GPS, Kalibrierung, OBD)'], ['values', 'Messwerte']]],
};
const TILE_NAMES = { ...Object.fromEntries(Object.values(TILES).flatMap(([, tiles]) => tiles)), circle: 'G-Kreis' };
export const isTile = (key) => key in TILE_NAMES;
/** Schlüssel der Kacheln einer Seite in der gewählten Reihenfolge. page ist 'measure' oder 'speed'. */
export function tilesOf(cfg, page) {
  const all = TILES[page][1].map(([key]) => key);
  const own = (cfg.order?.[page] ?? []).filter((key) => all.includes(key));
  return [...new Set([...own, ...all])];
}
/** Bis 1.21 galt die Statuszeile für beide Seiten zusammen. */
export const oldHidden = (hidden, order) => (!order && hidden.includes('sources') ? [...hidden, 'sourcesLive'] : hidden);
/** Beim Messen zählt der Platz für die Werte. */
export const HIDDEN = ['circle'];

/** Fahrzeugdaten, die zum Auto passen. */
const offered = (cfg) => fitting(cfg.devices.obd, activeCar(cfg));

/** Namen der gewählten Werte in einer Zeile */
export const valueNames = (forces, keys) => [...forces.map((key) => FORCES[key]), ...keys.map((key) => VALUES[key].name)].map((name) => t(name)).join(', ') || t('Keine');

/** Zeilen für die Einstellungen: [Blatt, Name, was gerade gilt] */
export function configRows(cfg) {
  return [
    ['values', 'Messwerte', valueNames(cfg.seenForces, cfg.obdValues)],
    ['tiles', 'Kacheln', cfg.hidden.length ? t('Ausgeblendet: {x}', { x: [...new Set(cfg.hidden.map((key) => t(TILE_NAMES[key])))].join(', ') }) : t('Alle sichtbar')],
  ];
}

const Sheet = ({ children }) => (
  <ScrollView contentInsetAdjustmentBehavior="automatic" contentContainerStyle={styles.page}>{children}</ScrollView>
);

function CheckRow({ label, detail, on, locked, first, role = 'checkbox', onPress }) {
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

const toggle = (list, key) => (list.includes(key) ? list.filter((k) => k !== key) : [...list, key]);

/** Zwei Listen zum Anhaken: Fahrdynamik und Fahrzeugdaten. onForces und onKeys bekommen die neue Auswahl. */
function ValueLists({ forces, keys, chosen, onForces, onKeys, hint }) {
  const { s } = useTheme();
  const all = keys.every((key) => chosen.includes(key));
  return (
    <>
      <Text accessibilityRole="header" style={s.heading}>{t('Fahrdynamik')}</Text>
      <View style={s.list}>
        {Object.entries(FORCES).map(([key, name], i) => (
          <CheckRow key={key} first={!i} label={t(name)} on={forces.includes(key)} onPress={() => onForces(toggle(forces, key))} />
        ))}
      </View>
      <Text accessibilityRole="header" style={s.heading}>{t('Fahrzeugdaten')}</Text>
      {hint}
      <View style={s.list}>
        <LinkRow first label={t(all ? 'Keine auswählen' : 'Alle auswählen')} onPress={() => onKeys(all ? [] : keys)} />
        {keys.map((key) => (
          <CheckRow key={key} label={t(VALUES[key].name)} detail={unitText(VALUES[key].unit)} on={chosen.includes(key)} onPress={() => onKeys(toggle(chosen, key))} />
        ))}
      </View>
    </>
  );
}

/** Blatt „Messung – Messwerte“: was der Adapter abfragt und was auf „Messen“ und „Live“ steht. Kennt die App das Auto schon, stehen nur die Fahrzeugdaten da, die es liefert. */
export function MeasuredPicker({ cfg, onChange }) {
  const { s } = useTheme();
  const { devices } = cfg;
  const keys = offered(cfg);
  const chosen = cfg.measured.filter((key) => keys.includes(key));
  const fast = keys.filter((key) => FAST_VALUES.includes(key) && !['power', 'gear'].includes(key)).map((key) => t(VALUES[key].name)).join(', ');
  return (
    <Sheet>
      <Text style={[s.soft, styles.hint]}>{t('Angehakte Werte misst die App, und sie stehen als Kacheln auf „Messen“ und „Live“. Was du nach der Fahrt siehst, wählst du unter „Anzeige“.')}</Text>
      <ValueLists
        forces={cfg.forces} keys={keys} chosen={chosen} onForces={(forces) => onChange({ forces })} onKeys={(measured) => onChange({ measured })}
        hint={(
          <>
            <View style={s.list}><SwitchRow first label={t('Übrige für die Analyse mitschreiben')} value={cfg.recordAll} onChange={(recordAll) => onChange({ recordAll })} /></View>
            <Text style={[s.soft, styles.hint]}>{t(cfg.recordAll ? 'Beim Messen fragt die App auch die nicht angehakten Werte ab, ohne Kachel. Die Analyse braucht sie.' : 'Die App fragt nur die angehakten Werte ab, dafür öfter. Der Analyse fehlen dann Angaben, etwa zu Zustand und Schaltpunkten.')}</Text>
          </>
        )} />
      <Text style={[s.soft, styles.hint]}>
        {[
          !devices.obd && t('Zu sehen, sobald ein OBD-Adapter verbunden ist.'), t('{x} fragt die App so oft wie möglich ab, die übrigen in den Lücken dazwischen.', { x: fast }),
          t(devices.obd?.offers ? 'Hier stehen nur Werte, die dein Auto liefert.' : 'Nicht jedes Auto liefert alles. Nach dem ersten Verbinden stehen hier nur noch die Werte deines Autos.'),
        ].filter(Boolean).join(' ')}
      </Text>
    </Sheet>
  );
}

/** Blatt „Anzeige – Messwerte“: was nach der Fahrt zu sehen ist. */
export function ValuePicker({ cfg, onChange }) {
  const { s } = useTheme();
  return (
    <Sheet>
      <Text style={[s.soft, styles.hint]}>{t('Gilt für alles nach der Fahrt: Bestwerte, Fahrtdetails, Diagramme, Karte, Verläufe und Vergleich. Zu sehen ist nur, was bei der Fahrt aufgezeichnet wurde. Was die App misst, wählst du unter „Messung“.')}</Text>
      <ValueLists
        forces={cfg.seenForces} keys={Object.keys(VALUES)} chosen={cfg.obdValues} onForces={(seenForces) => onChange({ seenForces })} onKeys={(obdValues) => onChange({ obdValues })} />
    </Sheet>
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

/** Die Kacheln einer Seite zum Ausblenden und Verschieben. */
function TileList({ page, cfg, onChange }) {
  const { s } = useTheme();
  const saved = tilesOf(cfg, page);
  const [moving, setMoving] = useState(null); // Reihenfolge, solange gezogen wird
  const latest = useRef(null);
  const list = moving ?? saved;
  latest.current = list;
  const move = (key, place) => {
    const next = latest.current.filter((k) => k !== key);
    next.splice(place, 0, key);
    latest.current = next;
    setMoving(next);
  };
  const drop = () => {
    onChange({ order: { ...cfg.order, [page]: latest.current } });
    setMoving(null);
  };
  return (
    <View style={[s.list, { paddingVertical: 0, paddingRight: 0, height: list.length * ROW }]}>
      {/* Immer in derselben Folge gezeichnet, sonst bricht das Ziehen ab */}
      {TILES[page][1].map(([key, name]) => (
        <DragRow
          key={key} id={key} label={t(name)} index={list.indexOf(key)} count={list.length} on={!cfg.hidden.includes(key)} onMove={move} onDrop={drop}
          onSwitch={(on) => onChange({ hidden: on ? cfg.hidden.filter((k) => k !== key) : [...cfg.hidden, key] })} />
      ))}
    </View>
  );
}

/** Blatt für die Kacheln auf „Messen“ und „Live“: ausblenden, verschieben und wie der Status aussieht. */
export function TilePicker({ cfg, onChange }) {
  const { s } = useTheme();
  const [held, setHeld] = useState(false);
  const changed = Object.keys(TILES).some((page) => tilesOf(cfg, page).join() !== TILES[page][1].map(([key]) => key).join());
  return (
    <ScrollView scrollEnabled={!held} contentInsetAdjustmentBehavior="automatic" contentContainerStyle={styles.page}>
      <LockProvider value={setHeld}>
        <Text accessibilityRole="header" style={[s.heading, { marginTop: 0 }]}>{t('Messen')}</Text>
        <TileList page="measure" cfg={cfg} onChange={onChange} />
        <View style={s.list}>
          <SwitchRow first label={t('G-Kreis in den Live-Werten')} value={!cfg.hidden.includes('circle')} onChange={(on) => onChange({ hidden: on ? cfg.hidden.filter((k) => k !== 'circle') : [...cfg.hidden, 'circle'] })} />
        </View>
        <Text accessibilityRole="header" style={s.heading}>{t('Live')}</Text>
        <TileList page="speed" cfg={cfg} onChange={onChange} />
        <Text style={[s.soft, styles.hint]}>{t('Zum Verschieben rechts am Griff ziehen.')}</Text>
        {changed && <View style={s.list}><LinkRow first label={t('Reihenfolge zurücksetzen')} onPress={() => onChange({ order: {} })} /></View>}
        <Text accessibilityRole="header" style={s.heading}>{t('Status')}</Text>
        <Chips value={cfg.statusLook} onChange={(statusLook) => onChange({ statusLook })} choices={STATUS_LOOKS.map(([key, name]) => [key, t(name)])} />
        <View style={s.list}><SwitchRow first label={t('Automatischer Statuslauf')} value={cfg.statusTurns} onChange={(statusTurns) => onChange({ statusTurns })} /></View>
        <Text style={[s.soft, styles.hint]}>{t('Zeigt nacheinander Quelle, Abweichung, Satelliten und den OBD-Adapter. Ausgeschaltet wechselst du mit einem Tipp.')}</Text>
      </LockProvider>
    </ScrollView>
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
  page: { paddingHorizontal: 16, paddingTop: 18, paddingBottom: 20, gap: 12 },
  hint: { paddingHorizontal: 4, fontSize: 13 },
  drag: { position: 'absolute', left: 0, right: 0, height: ROW, flexDirection: 'row', alignItems: 'center', gap: 10, paddingLeft: 20 },
  lifted: { zIndex: 1, elevation: 6, boxShadow: '0 3px 12px rgba(0, 0, 0, 0.28)' },
  handle: { width: 56, height: ROW, alignItems: 'center', justifyContent: 'center', gap: 4 },
  name: { flex: 1, flexDirection: 'row', alignItems: 'baseline', gap: 5 },
  under: { position: 'absolute', left: 20, right: 0, bottom: 0, height: StyleSheet.hairlineWidth },
});
