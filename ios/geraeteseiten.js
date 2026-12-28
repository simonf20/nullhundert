// GPS-Geräte und OBD-Adapter: Abschnitt in den Einstellungen und seine beiden Blätter.
import { useEffect, useState } from 'react';
import { ActivityIndicator, Alert, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { Icon, LinkRow, SwipeRow, useTheme } from './anzeige';
import { GPS_KINDS } from './geraete';
import { MOST_VALUES, VALUES } from './obd';
import { t, unitText } from './sprache';
import { sortOut } from './verbindung';

/** Was ein verbundenes Gerät gerade macht. status = null heißt: Die App verbindet es erst, wenn sie es braucht. */
function stateText(slot, status) {
  switch (status?.state) {
    case 'off': return t('Bluetooth ist aus');
    case 'denied': return t('Bluetooth ist in den iPhone-Einstellungen nicht erlaubt');
    case 'strange': return t('Dieser Adapter wird nicht unterstützt');
    case 'car': return t('Verbunden, wartet auf das Auto. Ist die Zündung an?');
    case 'on':
      if (slot === 'obd') return t('Verbunden');
      return status.fix ? t('Verbunden, {x} Satelliten', { x: status.satellites }) : t('Verbunden, sucht noch Satelliten');
    default: return t('Wird gesucht. Ist es eingeschaltet?');
  }
}

const names = (keys) => keys.map((key) => t(VALUES[key].name)).join(', ');

export function DeviceSettings({ cfg, status, onAdd, onRemove, onValues }) {
  const { C, s } = useTheme();
  const list = ['gps', 'obd'].filter((slot) => cfg.devices[slot]);
  const ask = (slot) => Alert.alert(t('{x} entfernen?', { x: cfg.devices[slot].name }), t('Du kannst es jederzeit wieder verbinden.'), [
    { text: t('Abbrechen'), style: 'cancel' }, { text: t('Entfernen'), style: 'destructive', onPress: () => onRemove(slot) },
  ]);
  return (
    <>
      <Text accessibilityRole="header" style={s.heading}>{t('Geräte')}</Text>
      <View style={s.list}>
        {list.map((slot, i) => (
          <SwipeRow key={slot} label={cfg.devices[slot].name} onDelete={() => onRemove(slot)}>
            {(actions, press) => (
              <Pressable {...actions} accessibilityRole="button" onPress={press(() => ask(slot))} style={[s.row, { minHeight: 60 }, i > 0 && s.divider]}>
                <View style={{ flex: 1 }}>
                  <Text style={s.strong}>{cfg.devices[slot].name}</Text>
                  <Text style={[s.soft, { fontSize: 14 }]}>{stateText(slot, status[slot])}</Text>
                </View>
                {status[slot]?.state === 'on' && <Icon name="check" color={C.good} size={22} />}
              </Pressable>
            )}
          </SwipeRow>
        ))}
        {list.length < 2 && <LinkRow first={!list.length} label={t(list.length ? 'Weiteres Gerät verbinden' : 'Gerät verbinden')} onPress={onAdd} />}
        <Pressable accessibilityRole="button" onPress={onValues} style={[s.row, { minHeight: 60 }, s.divider]}>
          <View style={{ flex: 1 }}>
            <Text style={s.text}>{t('Fahrzeugdaten auswählen')}</Text>
            <Text numberOfLines={1} style={[s.soft, { fontSize: 14 }]}>{names(cfg.obdValues) || t('Keine')}</Text>
          </View>
          <Icon name="next" color={C.soft} size={20} />
        </Pressable>
      </View>
      <Text style={[s.soft, styles.hint]}>
        {t('RaceBox oder dragy machen die Zeiten genauer. Ein OBD-Adapter mit Bluetooth LE liest Werte wie Drehmoment und Ladedruck aus dem Auto.')}
      </Text>
    </>
  );
}

/** Blatt zum Suchen. radio = null, wenn es in dieser Umgebung kein Bluetooth gibt. */
export function DeviceSearch({ radio, onPick, cfg }) {
  const { C, s } = useTheme();
  const [found, setFound] = useState([]);
  const [state, setState] = useState('wait');
  const [all, setAll] = useState(false);
  useEffect(() => radio?.scan((device) => setFound((list) => (list.some((d) => d.id === device.id) ? list : [...list, device])), setState), [radio]);

  const off = !radio || state === 'missing' ? t('Bluetooth gibt es hier nicht, nur in der installierten App.') : state === 'off' ? t('Schalte Bluetooth ein, dann beginnt die Suche.')
    : state === 'denied' ? t('Erlaube Bluetooth in den iPhone-Einstellungen unter Nullhundert.') : null;
  const list = found.map((device) => ({ ...device, ...sortOut(device), known: !!sortOut(device) }))
    .filter((d) => (all ? !d.known : d.known) && cfg.devices.gps?.id !== d.id && cfg.devices.obd?.id !== d.id);
  const kindText = (d) => (d.slot === 'gps' ? t('{x}, genaues GPS', { x: GPS_KINDS[d.kind].label }) : t('OBD-Adapter'));
  return (
    <ScrollView contentInsetAdjustmentBehavior="automatic" contentContainerStyle={styles.page}>
      {off ? <View style={s.card}><Text style={s.text}>{off}</Text></View> : (
        <>
          <View style={[s.card, { flexDirection: 'row', alignItems: 'center', gap: 12 }]}>
            <ActivityIndicator color={C.soft} />
            <Text style={[s.text, { flex: 1 }]}>
              {t(all ? 'Alle Geräte in der Nähe. Tippe deinen OBD-Adapter an.' : 'Suche läuft. Schalte das Gerät ein und halte es in die Nähe. Einen OBD-Adapter ins Auto stecken und die Zündung einschalten.')}
            </Text>
          </View>
          {list.length > 0 && (
            <View style={s.list}>
              {list.map((d, i) => (
                <Pressable key={d.id} accessibilityRole="button" onPress={() => onPick({ slot: 'obd', ...d })} style={[s.row, { minHeight: 60 }, i > 0 && s.divider]}>
                  <View style={{ flex: 1 }}>
                    <Text style={s.strong}>{d.name}</Text>
                    {!all && <Text style={[s.soft, { fontSize: 14 }]}>{kindText(d)}</Text>}
                  </View>
                  <Text style={s.link}>{t('Verbinden')}</Text>
                </Pressable>
              ))}
            </View>
          )}
          {!all && <View style={s.list}><LinkRow first label={t('Mein OBD-Adapter fehlt')} onPress={() => setAll(true)} /></View>}
          <Text style={[s.soft, styles.hint]}>
            {t('Koppeln in den iPhone-Einstellungen ist nicht nötig. Andere Apps wie Car Scanner vorher schließen, das Gerät verbindet sich immer nur mit einer.')}
          </Text>
        </>
      )}
    </ScrollView>
  );
}

/** Blatt mit den Fahrzeugdaten. Kennt die App das Auto schon, stehen nur die Werte da, die es liefert. */
export function ValuePicker({ cfg, onChange }) {
  const { C, s } = useTheme();
  const { obdValues: chosen, devices } = cfg;
  const offers = devices.obd?.offers;
  const keys = Object.keys(VALUES).filter((key) => !offers || offers.includes(key));
  const full = chosen.filter((key) => keys.includes(key)).length >= MOST_VALUES;
  const toggle = (key) => onChange(chosen.includes(key) ? chosen.filter((k) => k !== key)
    : [...chosen.filter((k) => keys.includes(k)), key]);
  return (
    <ScrollView contentInsetAdjustmentBehavior="automatic" contentContainerStyle={styles.page}>
      <View style={s.list}>
        {keys.map((key, i) => {
          const on = chosen.includes(key);
          const locked = !on && full;
          return (
            <Pressable
              key={key} accessibilityRole="checkbox" accessibilityState={{ checked: on, disabled: locked }} disabled={locked} onPress={() => toggle(key)}
              style={[s.row, i > 0 && s.divider, locked && { opacity: 0.4 }]}>
              <Text style={[s.text, { flex: 1 }, on && { fontWeight: '600' }]}>{t(VALUES[key].name)}</Text>
              <Text style={s.soft}>{unitText(VALUES[key].unit)}</Text>
              <View style={{ width: 24 }}>{on && <Icon name="check" color={C.blue} size={22} />}</View>
            </Pressable>
          );
        })}
      </View>
      <Text style={[s.soft, styles.hint]}>
        {t('Bis zu {x} Werte. Je weniger, desto schneller kommen sie.', { x: MOST_VALUES })}
        {' '}
        {t(offers ? 'Hier stehen nur Werte, die dein Auto liefert.' : 'Nicht jedes Auto liefert alles. Nach dem ersten Verbinden stehen hier nur noch die Werte deines Autos.')}
      </Text>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  page: { paddingHorizontal: 16, paddingTop: 8, paddingBottom: 20, gap: 12 },
  hint: { paddingHorizontal: 4, fontSize: 14 },
});
