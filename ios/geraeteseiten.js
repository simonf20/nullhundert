// GPS-Geräte und OBD-Adapter: Abschnitt in den Einstellungen und seine beiden Blätter.
import { useEffect, useRef, useState } from 'react';
import { ActivityIndicator, Alert, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { Icon, LinkRow, SwipeRow, SwitchRow, tabular, useLive, useTheme } from './anzeige';
import { GPS_KINDS } from './geraete';
import { needsPedal, taughtNow } from './pedal';
import { decimal, t } from './sprache';
import { gpsHz, hz } from './takt';
import { sortOut } from './verbindung';

/** Was ein verbundenes Gerät gerade macht. status = null heißt: Die App verbindet es erst, wenn sie es braucht. */
export function stateText(slot, status) {
  switch (status?.state) {
    case 'off': return t('Bluetooth ist aus');
    case 'denied': return t('Bluetooth-Zugriff in den iPhone-Einstellungen nicht freigegeben');
    case 'strange': return t('Dieser Adapter wird nicht unterstützt');
    case 'car': return t('Verbunden, keine Fahrzeugdaten. Zündung prüfen');
    case 'on':
      if (slot === 'obd') return t('Verbunden');
      return status.fix ? t(status.force ? 'Verbunden, {x} Satelliten, misst auch die Beschleunigung' : 'Verbunden, {x} Satelliten', { x: status.satellites }) : t('Verbunden, Satellitensuche läuft');
    default: return t('Nicht verbunden, Suche läuft. Gerät einschalten');
  }
}

const SLOTS = [['gps', 'Externes GPS', 'RaceBox oder dragy für bis zu 25 Hz'], ['obd', 'OBD-Adapter', 'Fahrzeugdaten wie Drehmoment und Ladedruck']];

/** Je eine Zeile für externes GPS, OBD-Adapter und CarPlay. onOpen(slot) öffnet das Blatt eines verbundenen Geräts. */
export function DeviceSettings({ cfg, status, onAdd, onOpen, onRemove, onChange, onCar }) {
  const { C, s } = useTheme();
  return (
    <>
      <Text accessibilityRole="header" style={[s.heading, { marginTop: 20 }]}>{t('Geräte')}</Text>
      <View style={s.list}>
        {SLOTS.map(([slot, title, invite], i) => {
          const device = cfg.devices[slot];
          const on = status[slot]?.state === 'on';
          const untaught = slot === 'obd' && on && needsPedal(cfg);
          return (
            <SwipeRow key={slot} label={device?.name ?? t(title)} disabled={!device} onDelete={() => onRemove(slot)}>
              {(actions, press) => (
                <Pressable {...actions} accessibilityRole="button" onPress={press(() => (device ? onOpen(slot) : onAdd(slot)))} style={[s.row, { minHeight: 64, paddingVertical: 9 }, i > 0 && s.divider]}>
                  <View style={{ flex: 1 }}>
                    <Text style={s.text}>{device ? `${t(title)}: ${device.name}` : t(title)}</Text>
                    <Text style={[s.soft, { fontSize: 15 }, !device && { color: C.blue }]}>{!device ? t(invite) : untaught ? t('Verbunden, Gaspedal noch nicht angelernt') : stateText(slot, status[slot])}</Text>
                  </View>
                  {device && on && <View style={[styles.dot, { backgroundColor: untaught ? C.within : C.live }]} />}
                  <Icon name="next" color={C.soft} size={20} />
                </Pressable>
              )}
            </SwipeRow>
          );
        })}
        {cfg.devices.obd && <SwitchRow label={t('Geschwindigkeit vom OBD-Adapter')} detail={t('Ersetzt das Smartphone-GPS. Externes GPS hat Vorrang.')} value={cfg.obdSpeed} onChange={(obdSpeed) => onChange({ obdSpeed })} />}
        <Pressable accessibilityRole="button" onPress={onCar} style={[s.row, s.divider, { minHeight: 64 }]}>
          <View style={{ flex: 1 }}>
            <Text style={s.text}>CarPlay</Text>
            <Text style={s.soft}>{t('Anzeige und Widget im Fahrzeug')}</Text>
          </View>
          <Icon name="next" color={C.soft} size={20} />
        </Pressable>
      </View>
    </>
  );
}

const Info = ({ label, value, first }) => {
  const { C, s } = useTheme();
  return (
    <View accessible style={[s.row, { paddingVertical: 9 }, !first && s.divider]}>
      <Text style={s.text}>{label}</Text>
      <Text style={[s.text, tabular, { flex: 1, color: C.soft, textAlign: 'right' }]}>{value}</Text>
    </View>
  );
};

/** Blatt eines verbundenen Geräts. pace() liefert die gemessene Abtastrate, onTeach öffnet das Anlernen des Gaspedals. */
export function DevicePage({ slot, cfg, status, live, pace, onTeach, onRemove }) {
  const { s } = useTheme();
  const { status: gps } = useLive(live);
  const device = cfg.devices[slot];
  if (!device) return null;
  const obd = slot === 'obd';
  const on = status?.state === 'on';
  const rate = !on ? null : obd ? pace() : gps.source === device.kind ? gps.rate : null;
  const taught = obd ? taughtNow(cfg) : null;
  const known = !obd || !device.offers || device.offers.includes('pedal');
  const ask = () => Alert.alert(t('{x} entfernen?', { x: device.name }), t('Eine erneute Verbindung ist jederzeit möglich.'), [
    { text: t('Abbrechen'), style: 'cancel' }, { text: t('Entfernen'), style: 'destructive', onPress: onRemove },
  ]);
  return (
    <ScrollView contentInsetAdjustmentBehavior="automatic" contentContainerStyle={styles.page}>
      <View style={s.list}>
        <Info first label={t('Gerät')} value={device.name} />
        <Info label={t('Status')} value={stateText(slot, status)} />
        {rate && <Info label={t(obd ? 'OBD-Abtastrate' : 'GPS-Abtastrate')} value={(obd ? hz : gpsHz)(rate)} />}
      </View>
      <Text style={[s.soft, styles.hint]}>{t(obd ? 'Die Abtastrate hängt vom Adapter, vom Fahrzeug und von der Anzahl der Messwerte ab.' : 'Externes GPS erhöht die Messgenauigkeit und ersetzt das GPS des Smartphones, solange es Werte liefert.')}</Text>
      {obd && (
        <>
          <Text accessibilityRole="header" style={s.heading}>{t('Gaspedal')}</Text>
          <View style={s.list}>
            {known && <Info first label={t('Kennlinie')} value={taught ? `${taught.map((v) => decimal(v, 1)).join(' – ')} %` : t('noch nicht angelernt')} />}
            {known ? <LinkRow label={t(taught ? 'Gaspedal-Kennlinie neu anlernen' : 'Gaspedal-Kennlinie anlernen')} onPress={onTeach} /> : <Info first label={t('Kennlinie')} value={t('nicht verfügbar')} />}
          </View>
          <Text style={[s.soft, styles.hint]}>{t(known ? 'Viele Fahrzeuge melden auch bei voll durchgetretenem Pedal weniger als 100 %. Nach dem Anlernen zeigt die App den tatsächlichen Pedalweg und erkennt Volllast zuverlässig. Gilt für das ausgewählte Fahrzeug.' : 'Dieses Fahrzeug überträgt keine Gaspedalstellung.')}</Text>
        </>
      )}
      <View style={s.list}><LinkRow first danger label={t('Gerät entfernen')} onPress={ask} /></View>
    </ScrollView>
  );
}

const STEPS = ['Fahrzeug sicher abstellen. Zündung ein, Motor aus.', 'Pedal nicht berühren, bis die App weiterschaltet.', 'Pedal langsam ganz durchtreten, bei Automatik über den Druckpunkt hinaus (Kickdown), dann loslassen.'];

/** Blatt zum Anlernen des Gaspedals. teacher bekommt die Werte vom Adapter, siehe PedalTeacher, aber nicht während einer Messung (busy). onDone(range) sichert das Ergebnis. */
export function PedalPage({ teacher, busy, connected, onDone, onClose }) {
  const { C, s } = useTheme();
  const [, redraw] = useState(0);
  const saved = useRef(null);
  const done = useRef(onDone);
  done.current = onDone;
  useEffect(() => {
    const id = setInterval(() => {
      if (teacher.range && saved.current !== teacher.range) {
        saved.current = teacher.range;
        done.current(teacher.range);
      }
      redraw((n) => n + 1);
    }, 100);
    return () => clearInterval(id);
  }, [teacher]);
  const { step, now, range, engine, top } = teacher;
  const at = busy || !connected || engine || now === null ? 0 : { rest: 1, press: 2, done: 3 }[step];
  const hint = busy ? 'Messung beenden, um das Gaspedal anzulernen.' : !connected ? 'Adapter verbinden und Zündung einschalten.' : engine ? 'Motor läuft. Zum Anlernen Motor ausschalten.' : now === null ? 'Warte auf Werte vom Fahrzeug.' : step === 'rest' ? 'Pedal nicht berühren' : step === 'press' ? 'Jetzt ganz durchtreten und loslassen' : 'Gaspedal angelernt';
  const value = now === null || !connected ? null : now;
  return (
    <ScrollView contentInsetAdjustmentBehavior="automatic" contentContainerStyle={styles.page}>
      <View style={s.list}>
        {STEPS.map((text, i) => (
          <View key={text} style={[s.row, { minHeight: 56, paddingVertical: 10 }, i > 0 && s.divider]}>
            <View style={[styles.number, { backgroundColor: i < at ? C.live : i === at ? C.blue : C.inner }]}>
              {i < at ? <Icon name="check" color="#FFFFFF" size={16} /> : <Text style={{ color: i === at ? '#FFFFFF' : C.soft, fontWeight: '600' }}>{i + 1}</Text>}
            </View>
            <Text style={[s.text, { flex: 1 }]}>{t(text)}</Text>
          </View>
        ))}
      </View>
      <View style={[s.card, { gap: 10 }]}>
        <Text accessibilityLiveRegion="polite" style={[s.strong, { color: busy || engine || !connected ? C.within : step === 'done' ? C.good : C.ink }]}>{t(hint)}</Text>
        <Text style={[tabular, { color: C.ink, fontSize: 44, fontWeight: '700', letterSpacing: -1 }]}>{value === null ? '–' : decimal(value, 1)}<Text style={{ color: C.soft, fontSize: 20, letterSpacing: 0 }}> %</Text></Text>
        <View style={[styles.track, { backgroundColor: C.inner }]}>
          {top !== null && <View style={[styles.fill, { width: `${Math.min(100, top)}%`, backgroundColor: C.track }]} />}
          <View style={[styles.fill, { width: `${Math.min(100, value ?? 0)}%`, backgroundColor: C.blue }]} />
        </View>
        <Text style={s.soft}>{t('Wert vom Fahrzeug')}</Text>
      </View>
      {range && (
        <View style={s.list}>
          <Info first label={t('Losgelassen')} value={`${decimal(range[0], 1)} %`} />
          <Info label={t('Durchgetreten')} value={`${decimal(range[1], 1)} %`} />
        </View>
      )}
      {range && <Text style={[s.soft, styles.hint]}>{t('Dieser Bereich gilt ab jetzt als 0 bis 100 % Pedalweg, auch für gespeicherte Fahrten mit diesem Fahrzeug.')}</Text>}
      {range && (
        <View style={s.list}>
          <LinkRow first label={t('Fertig')} onPress={onClose} />
          <LinkRow label={t('Wiederholen')} onPress={() => teacher.restart()} />
        </View>
      )}
    </ScrollView>
  );
}

/** Blatt zum Suchen nach einem Gerät für slot (gps oder obd). radio = null, wenn es in dieser Umgebung kein Bluetooth gibt. */
export function DeviceSearch({ radio, slot, onPick, cfg }) {
  const { C, s } = useTheme();
  const [found, setFound] = useState([]);
  const [state, setState] = useState('wait');
  const [all, setAll] = useState(false);
  useEffect(() => radio?.scan((device) => setFound((list) => (list.some((d) => d.id === device.id) ? list : [...list, device])), setState), [radio]);

  const off = !radio || state === 'missing' ? t('Bluetooth ist nur in der installierten App verfügbar.') : state === 'off' ? t('Bluetooth aktivieren, um die Suche zu starten.')
    : state === 'denied' ? t('Bluetooth-Zugriff in den iPhone-Einstellungen unter Nullhundert freigeben.') : null;
  const list = found.map((device) => ({ ...device, ...sortOut(device), known: !!sortOut(device) }))
    .filter((d) => (all ? !d.known : d.slot === slot) && cfg.devices.gps?.id !== d.id && cfg.devices.obd?.id !== d.id);
  return (
    <ScrollView contentInsetAdjustmentBehavior="automatic" contentContainerStyle={styles.page}>
      {off ? <View style={s.card}><Text style={s.text}>{off}</Text></View> : (
        <>
          <View style={[s.card, { flexDirection: 'row', alignItems: 'center', gap: 12 }]}>
            <ActivityIndicator color={C.soft} />
            <Text style={[s.text, { flex: 1 }]}>
              {t(all ? 'Alle Geräte in Reichweite. OBD-Adapter auswählen.' : slot === 'gps' ? 'Suche nach RaceBox und dragy. Gerät einschalten und in Reichweite bringen.' : 'Suche nach OBD-Adaptern. Adapter einstecken und Zündung einschalten.')}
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
          {!all && slot === 'obd' && <View style={s.list}><LinkRow first label={t('OBD-Adapter nicht gefunden')} onPress={() => setAll(true)} /></View>}
        </>
      )}
      <Text style={[s.soft, styles.info]}>{t(slot === 'gps' ? 'Kompatibel sind z. B. dragy DRG70-C, dragy Pro und RaceBox Mini (S) mit GPS-Daten bis 25 Hz. Die RaceBox erfasst zusätzlich die Beschleunigung und ist dafür fest im Fahrzeug zu montieren. Mit dragy erfolgt dies weiterhin über das Smartphone.' : 'Erforderlich ist ein OBD2-Adapter mit ELM327 und Bluetooth LE ab 4.0, z. B. Veepeak OBDCheck BLE+.')}</Text>
      <Text style={[s.soft, styles.info]}>{t(slot === 'gps' ? 'Eine Kopplung in den iPhone-Einstellungen ist nicht erforderlich. Das Gerät unterstützt nur eine Verbindung, die RaceBox- oder dragy-App ist daher vorher zu beenden.' : 'Eine Kopplung in den iPhone-Einstellungen ist nicht erforderlich. Der Adapter unterstützt nur eine Verbindung, andere OBD-Apps sind daher vorher zu beenden.')}</Text>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  page: { paddingHorizontal: 16, paddingTop: 12, paddingBottom: 20, gap: 12 },
  hint: { paddingHorizontal: 4, fontSize: 13 },
  info: { paddingHorizontal: 4 },
  dot: { width: 9, height: 9, borderRadius: 5 },
  number: { width: 28, height: 28, borderRadius: 14, alignItems: 'center', justifyContent: 'center' },
  track: { height: 12, borderRadius: 6, overflow: 'hidden' },
  fill: { position: 'absolute', left: 0, top: 0, bottom: 0, borderRadius: 6 },
});
