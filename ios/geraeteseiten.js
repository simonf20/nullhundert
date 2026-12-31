// GPS-Geräte und OBD-Adapter: Abschnitt in den Einstellungen und seine beiden Blätter.
import { useEffect, useState } from 'react';
import { ActivityIndicator, Alert, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { Icon, LinkRow, SwipeRow, SwitchRow, useTheme } from './anzeige';
import { GPS_KINDS } from './geraete';
import { t } from './sprache';
import { sortOut } from './verbindung';

/** Was ein verbundenes Gerät gerade macht. status = null heißt: Die App verbindet es erst, wenn sie es braucht. */
export function stateText(slot, status) {
  switch (status?.state) {
    case 'off': return t('Bluetooth ist aus');
    case 'denied': return t('Bluetooth ist in den iPhone-Einstellungen nicht erlaubt');
    case 'strange': return t('Dieser Adapter wird nicht unterstützt');
    case 'car': return t('Verbunden, wartet auf das Auto. Ist die Zündung an?');
    case 'on':
      if (slot === 'obd') return t('Verbunden');
      return status.fix ? t(status.force ? 'Verbunden, {x} Satelliten, misst auch die Beschleunigung' : 'Verbunden, {x} Satelliten', { x: status.satellites }) : t('Verbunden, sucht noch Satelliten');
    default: return t('Nicht verbunden, wird gesucht. Ist es eingeschaltet?');
  }
}

const SLOTS = [['gps', 'Externes GPS', 'RaceBox oder dragy für bis zu 25 Hz'], ['obd', 'OBD-Adapter', 'Adapter verbinden']];

/** Je eine Zeile für externes GPS und OBD-Adapter: verbundenes Gerät oder Einladung zum Verbinden. */
export function DeviceSettings({ cfg, status, onAdd, onRemove, onChange, onCar }) {
  const { C, s } = useTheme();
  const ask = (slot) => Alert.alert(t('{x} entfernen?', { x: cfg.devices[slot].name }), t('Du kannst es jederzeit wieder verbinden.'), [
    { text: t('Abbrechen'), style: 'cancel' }, { text: t('Entfernen'), style: 'destructive', onPress: () => onRemove(slot) },
  ]);
  return (
    <>
      <Text accessibilityRole="header" style={[s.heading, { marginTop: 20 }]}>{t('Geräte')}</Text>
      <View style={s.list}>
        {SLOTS.map(([slot, title, invite], i) => {
          const device = cfg.devices[slot];
          return (
            <SwipeRow key={slot} label={device?.name ?? t(title)} disabled={!device} onDelete={() => onRemove(slot)}>
              {(actions, press) => (
                <Pressable {...actions} accessibilityRole="button" onPress={press(() => (device ? ask(slot) : onAdd(slot)))} style={[s.row, { minHeight: 64 }, i > 0 && s.divider]}>
                  <View style={{ flex: 1 }}>
                    <Text style={s.text}>{device ? `${t(title)}: ${device.name}` : t(title)}</Text>
                    <Text style={[s.soft, { fontSize: 15 }, !device && { color: C.blue }]}>{device ? stateText(slot, status[slot]) : t(invite)}</Text>
                  </View>
                  {device ? status[slot]?.state === 'on' && <Icon name="check" color={C.good} size={22} /> : <Icon name="next" color={C.soft} size={20} />}
                </Pressable>
              )}
            </SwipeRow>
          );
        })}
        {cfg.devices.obd && <SwitchRow label={t('Geschwindigkeit vom OBD-Adapter')} value={cfg.obdSpeed} onChange={(obdSpeed) => onChange({ obdSpeed })} />}
        <Pressable accessibilityRole="button" onPress={onCar} style={[s.row, s.divider, { minHeight: 64 }]}>
          <View style={{ flex: 1 }}>
            <Text style={s.text}>CarPlay</Text>
            <Text style={s.soft}>{t('Anzeige und Widget im Auto')}</Text>
          </View>
          <Icon name="next" color={C.soft} size={20} />
        </Pressable>
      </View>
      {cfg.devices.obd && <Text style={[s.soft, styles.hint]}>{t('Ersetzt die Geschwindigkeit vom Handy-GPS, solange der Adapter verbunden ist. Sie kommt öfter und auch im Tunnel, das GPS gleicht sie ab. Externes GPS geht immer vor.')}</Text>}
      <Text style={[s.soft, styles.hint]}>
        {t('Externes GPS macht die Zeiten genauer. Ein OBD-Adapter liest Werte wie Drehmoment und Ladedruck aus dem Auto. Beide funktionieren gleichzeitig.')}
      </Text>
    </>
  );
}

/** Blatt zum Suchen nach einem Gerät für slot (gps oder obd). radio = null, wenn es in dieser Umgebung kein Bluetooth gibt. */
export function DeviceSearch({ radio, slot, onPick, cfg }) {
  const { C, s } = useTheme();
  const [found, setFound] = useState([]);
  const [state, setState] = useState('wait');
  const [all, setAll] = useState(false);
  useEffect(() => radio?.scan((device) => setFound((list) => (list.some((d) => d.id === device.id) ? list : [...list, device])), setState), [radio]);

  const off = !radio || state === 'missing' ? t('Bluetooth gibt es hier nicht, nur in der installierten App.') : state === 'off' ? t('Schalte Bluetooth ein, dann beginnt die Suche.')
    : state === 'denied' ? t('Erlaube Bluetooth in den iPhone-Einstellungen unter Nullhundert.') : null;
  const list = found.map((device) => ({ ...device, ...sortOut(device), known: !!sortOut(device) }))
    .filter((d) => (all ? !d.known : d.slot === slot) && cfg.devices.gps?.id !== d.id && cfg.devices.obd?.id !== d.id);
  return (
    <ScrollView contentInsetAdjustmentBehavior="automatic" contentContainerStyle={styles.page}>
      {off ? <View style={s.card}><Text style={s.text}>{off}</Text></View> : (
        <>
          <View style={[s.card, { flexDirection: 'row', alignItems: 'center', gap: 12 }]}>
            <ActivityIndicator color={C.soft} />
            <Text style={[s.text, { flex: 1 }]}>
              {t(all ? 'Alle Geräte in der Nähe. Tippe deinen OBD-Adapter an.' : slot === 'gps' ? 'Suche nach RaceBox und dragy. Schalte das Gerät ein und halte es in die Nähe.' : 'Suche nach OBD-Adaptern. Stecke den Adapter ins Auto und schalte die Zündung ein.')}
            </Text>
          </View>
          {list.length > 0 && (
            <View style={s.list}>
              {list.map((d, i) => (
                <Pressable key={d.id} accessibilityRole="button" onPress={() => onPick({ ...d, slot })} style={[s.row, { minHeight: 60 }, i > 0 && s.divider]}>
                  <View style={{ flex: 1 }}>
                    <Text style={s.strong}>{d.name}</Text>
                    {!all && slot === 'gps' && <Text style={[s.soft, { fontSize: 15 }]}>{GPS_KINDS[d.kind].label}</Text>}
                  </View>
                  <Text style={s.link}>{t('Verbinden')}</Text>
                </Pressable>
              ))}
            </View>
          )}
          {!all && slot === 'obd' && <View style={s.list}><LinkRow first label={t('Mein OBD-Adapter fehlt')} onPress={() => setAll(true)} /></View>}
        </>
      )}
      <Text style={[s.soft, styles.info]}>{t(slot === 'gps' ? 'Passende Geräte sind zum Beispiel dragy DRG70-C, dragy Pro und RaceBox Mini (S). Sie liefern die GPS-Daten mit bis zu 25 Hz. RaceBox misst auch die Beschleunigung und muss dafür fest im Auto liegen. Bei dragy misst sie weiterhin das Handy.' : 'Nötig ist ein OBD2-Adapter mit ELM327 und Bluetooth LE ab 4.0, zum Beispiel der Veepeak OBDCheck BLE+.')}</Text>
      <Text style={[s.soft, styles.info]}>{t(slot === 'gps' ? 'Koppeln in den iPhone-Einstellungen ist nicht nötig. Schließe vorher die RaceBox- oder dragy-App, das Gerät verbindet sich immer nur mit einer App.' : 'Koppeln in den iPhone-Einstellungen ist nicht nötig. Schließe vorher andere OBD-Apps wie Car Scanner, der Adapter verbindet sich immer nur mit einer App.')}</Text>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  page: { paddingHorizontal: 16, paddingTop: 18, paddingBottom: 20, gap: 12 },
  hint: { paddingHorizontal: 4, fontSize: 13 },
  info: { paddingHorizontal: 4 },
});
