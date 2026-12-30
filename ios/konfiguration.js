// Was auf „Messen“ und „Live“ zu sehen ist: Messwerte, Kacheln und die Anzeige beim Messen. Dazu die Blätter in den Einstellungen.
import { Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { FORCES, Icon, LinkRow, SwitchRow, useTheme } from './anzeige';
import { activeCar } from './garage';
import { FAST_VALUES, VALUES, fitting } from './obd';
import { SIGNALS } from './signal';
import { t, unitText } from './sprache';

/** Kacheln, die sich ausblenden lassen, je Seite. Die oberste bleibt immer. */
export const TILES = [
  ['Messen und Live', [['sources', 'GPS, Kalibrierung und OBD']]],
  ['Messen', [['live', 'Live-Werte'], ['circle', 'G-Kreis'], ['last', 'Letzte Fahrt'], ['best', 'Bestwerte']]],
  ['Live', [['values', 'Messwerte']]],
];
const TILE_NAMES = Object.fromEntries(TILES.flatMap(([, tiles]) => tiles));
export const isTile = (key) => key in TILE_NAMES;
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
    ['tiles', 'Kacheln', cfg.hidden.length ? t('Ausgeblendet: {x}', { x: cfg.hidden.map((key) => t(TILE_NAMES[key])).join(', ') }) : t('Alle sichtbar')],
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
      <Text style={[s.soft, styles.hint]}>{t('Die Hauptkachel jeder Seite bleibt immer.')}</Text>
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
  page: { paddingHorizontal: 16, paddingTop: 8, paddingBottom: 20, gap: 12 },
  hint: { paddingHorizontal: 4, fontSize: 13 },
});
