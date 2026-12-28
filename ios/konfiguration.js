// Was auf „Messen“ und „Live“ zu sehen ist: Messwerte, Kacheln und die Anzeige beim Messen. Dazu die drei Blätter in den Einstellungen.
import { useRef } from 'react';
import { Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { BAND, FORCES, Icon, SwitchRow, useTheme } from './anzeige';
import { MOST_VALUES, VALUES } from './obd';
import { choose } from './rahmen';
import { SIGNALS } from './signal';
import { t, unitText } from './sprache';

/** Kacheln, die sich ausblenden lassen, je Seite. Die oberste bleibt immer. */
export const TILES = [
  ['Messen', [['live', 'Live-Werte'], ['last', 'Letzter Lauf'], ['best', 'Bestwerte']]],
  ['Live', [['values', 'Messwerte']]],
];
const TILE_NAMES = Object.fromEntries(TILES.flatMap(([, tiles]) => tiles));
export const isTile = (key) => key in TILE_NAMES;

/** Kachel, die nach langem Druck das Ausblenden anbietet. onValues öffnet die Auswahl der Messwerte. */
export function Hideable({ tile, cfg, onChange, onValues, onPress, label, style, children }) {
  const open = useRef(false); // Ein zweiter Druck öffnet die Auswahl nicht doppelt
  if (cfg.hidden.includes(tile)) return null;
  const menu = () => {
    if (open.current) return;
    open.current = true;
    setTimeout(() => {
      open.current = false;
    }, 800);
    choose(t(TILE_NAMES[tile]), [
      ...(onValues ? [{ title: t('Messwerte auswählen'), onPress: onValues }] : []),
      { title: t('Ausblenden'), onPress: () => onChange({ hidden: [...cfg.hidden, tile] }) },
    ], t('Wieder einblenden unter Einstellungen → Kacheln'));
  };
  return (
    <Pressable
      accessible={!!onPress} accessibilityRole={onPress && 'button'} accessibilityLabel={label} style={style}
      accessibilityActions={[{ name: 'hide', label: t('Ausblenden') }]} onAccessibilityAction={menu}
      onPress={onPress} onLongPress={menu} delayLongPress={450}>
      {children}
    </Pressable>
  );
}

/** Fahrzeugdaten, die das Auto liefert. Ohne Verbindung sind es alle. */
const offered = ({ devices }) => Object.keys(VALUES).filter((key) => !devices.obd?.offers || devices.obd.offers.includes(key));

/** Abschnitt in den Einstellungen. onOpen bekommt 'values', 'tiles' oder 'signal'. */
export function ConfigSettings({ cfg, onOpen }) {
  const { C, s } = useTheme();
  const names = [...cfg.forces.map((key) => FORCES[key]), ...cfg.obdValues.map((key) => VALUES[key].name)].map((name) => t(name));
  const rows = [
    ['values', 'Messwerte', names.join(', ') || t('Keine')],
    ['tiles', 'Kacheln', cfg.hidden.length ? t('Ausgeblendet: {x}', { x: cfg.hidden.map((key) => t(TILE_NAMES[key])).join(', ') }) : t('Alle sichtbar')],
    ['signal', 'Anzeige beim Messen', t(SIGNALS.find(([key]) => key === cfg.signal)[1])],
  ];
  return (
    <>
      <Text accessibilityRole="header" style={s.heading}>{t('Konfiguration')}</Text>
      <View style={s.list}>
        {rows.map(([key, name, detail], i) => (
          <Pressable key={key} accessibilityRole="button" onPress={() => onOpen(key)} style={[s.row, { minHeight: 60 }, i > 0 && s.divider]}>
            <View style={{ flex: 1 }}>
              <Text style={s.text}>{t(name)}</Text>
              <Text numberOfLines={1} style={[s.soft, { fontSize: 14 }]}>{detail}</Text>
            </View>
            <Icon name="next" color={C.soft} size={20} />
          </Pressable>
        ))}
      </View>
    </>
  );
}

const Sheet = ({ children, band }) => (
  <ScrollView contentInsetAdjustmentBehavior="automatic" contentContainerStyle={[styles.page, band && { paddingTop: BAND + 8 }]}>{children}</ScrollView>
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

/** Blatt mit allen Messwerten. Kennt die App das Auto schon, stehen nur die Fahrzeugdaten da, die es liefert. */
export function ValuePicker({ cfg, onChange }) {
  const { s } = useTheme();
  const { forces, obdValues, devices } = cfg;
  const keys = offered(cfg);
  const chosen = obdValues.filter((key) => keys.includes(key));
  const full = chosen.length >= MOST_VALUES;
  const toggle = (list, key) => (list.includes(key) ? list.filter((k) => k !== key) : [...list, key]);
  return (
    <Sheet>
      <Text accessibilityRole="header" style={[s.heading, { marginTop: 0 }]}>{t('Fahrwerte')}</Text>
      <View style={s.list}>
        {Object.entries(FORCES).map(([key, name], i) => (
          <CheckRow key={key} first={!i} label={t(name)} on={forces.includes(key)} onPress={() => onChange({ forces: toggle(forces, key) })} />
        ))}
      </View>
      <Text style={[s.soft, styles.hint]}>{t('Kommen vom Handy oder vom externen GPS.')}</Text>
      <Text accessibilityRole="header" style={s.heading}>{t('Fahrzeugdaten')}</Text>
      <View style={s.list}>
        {keys.map((key, i) => (
          <CheckRow
            key={key} first={!i} label={t(VALUES[key].name)} detail={unitText(VALUES[key].unit)} on={chosen.includes(key)} locked={full && !chosen.includes(key)}
            onPress={() => onChange({ obdValues: toggle(chosen, key) })} />
        ))}
      </View>
      <Text style={[s.soft, styles.hint]}>
        {[
          !devices.obd && t('Zu sehen, sobald ein OBD-Adapter verbunden ist.'), t('Bis zu {x} Werte. Je weniger, desto schneller kommen sie.', { x: MOST_VALUES }),
          t(devices.obd?.offers ? 'Hier stehen nur Werte, die dein Auto liefert.' : 'Nicht jedes Auto liefert alles. Nach dem ersten Verbinden stehen hier nur noch die Werte deines Autos.'),
        ].filter(Boolean).join(' ')}
      </Text>
    </Sheet>
  );
}

/** Blatt zum Ein- und Ausblenden der Kacheln. */
export function TilePicker({ cfg, onChange }) {
  const { s } = useTheme();
  return (
    <Sheet>
      {TILES.map(([page, tiles], n) => (
        <View key={page} style={{ gap: 12 }}>
          <Text accessibilityRole="header" style={[s.heading, !n && { marginTop: 0 }]}>{t(page)}</Text>
          <View style={s.list}>
            {tiles.map(([key, name], i) => (
              <SwitchRow
                key={key} first={!i} label={t(name)} value={!cfg.hidden.includes(key)}
                onChange={(on) => onChange({ hidden: on ? cfg.hidden.filter((k) => k !== key) : [...cfg.hidden, key] })} />
            ))}
          </View>
        </View>
      ))}
      <Text style={[s.soft, styles.hint]}>{t('Die oberste Kachel bleibt immer. Ausblenden geht auch direkt auf der Seite: Kachel lange drücken.')}</Text>
    </Sheet>
  );
}

/** Blatt mit den Anzeigen beim Messen. Oben im Blatt läuft die Probe. */
export function SignalPicker({ cfg, onPick }) {
  const { s } = useTheme();
  return (
    <Sheet band>
      <View style={s.list}>
        {SIGNALS.map(([key, name], i) => (
          <CheckRow key={key} role="radio" first={!i} label={t(name)} on={cfg.signal === key} onPress={() => onPick(key)} />
        ))}
      </View>
      <Text style={[s.soft, styles.hint]}>{t('Rot heißt außerhalb des Messbereichs, orange darin, grün Ziel erreicht. Antippen zeigt eine Probe.')}</Text>
    </Sheet>
  );
}

const styles = StyleSheet.create({
  page: { paddingHorizontal: 16, paddingTop: 8, paddingBottom: 20, gap: 12 },
  hint: { paddingHorizontal: 4, fontSize: 14 },
});
