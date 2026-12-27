import AsyncStorage from '@react-native-async-storage/async-storage';
import { requireOptionalNativeModule } from 'expo';
import { activateKeepAwakeAsync, deactivateKeepAwake } from 'expo-keep-awake';
import { requestForegroundPermissionsAsync } from 'expo-location';
import { useEffect, useMemo, useRef, useState } from 'react';
import {
  Alert, AppState, KeyboardAvoidingView, Modal, Pressable, ScrollView, StatusBar, StyleSheet, Switch, Text, TextInput, View,
} from 'react-native';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';

import { C, Curve, LiveView, gText, tabular } from './anzeige';
import { removeRaw, saveRaw, shareRun } from './export';
import {
  comparison, date, gap, headline, headlineText, headlineUnit, headlineValue, parseSplit, sec, sortSplits, spoken, summary, timings,
} from './laeufe';
import { LiveTracker } from './live';
import { DEFAULT_SPLITS, Measurer, makeSplit } from './messung';
import { announce, cleanUp, startSensors } from './sensoren';

// Die CarPlay-Anzeige gibt es nur im echten Build, nicht in Expo Go.
const carplay = requireOptionalNativeModule('ExpoWidgets') ? require('./carplay') : null;

const MAX_RUNS = 50;
const MIN_SPAN = 10;
const MAX_SPEED = 350;
const IDLE_CHOICES = [2, 5, 10, 20, 30, 0]; // Minuten, 0 = nie

const PHASES = {
  OFF: ['Messung ist aus', 'Handy fest einlegen, dann starten'],
  NO_GPS: ['Warte auf GPS', 'Freie Sicht zum Himmel hilft'],
  WAIT_STOP: ['Anhalten', 'Zeiten ab 0 beginnen im Stillstand'],
  SETTLING: ['Kurz stehen bleiben', 'Der Sensor stellt sich ein'],
  READY: ['Bereit', 'Losfahren startet die Messung'],
  RUNNING: ['Messung läuft', 'Endet, sobald du vom Gas gehst'],
};

/** Während der Fahrt ist die App bereit, wenn der Hauptwert nicht im Stand beginnt. */
function phaseTexts(phase, main) {
  const rolling = phase === 'WAIT_STOP' && main.from > 0;
  const [title, detail] = PHASES[phase];
  return {
    canGo: rolling || phase === 'READY' || phase === 'RUNNING',
    title: rolling ? 'Bereit' : title,
    detail: !rolling ? detail : main.brakes
      ? `Schneller als ${main.from} km/h fahren, dann bremsen`
      : `Etwas unter ${main.from} km/h beginnen, dann Gas geben`,
  };
}

/** Künstliche Fahrt durch dieselbe Messlogik, um Anzeige und Ansage im Stand zu prüfen. */
function startDemo(target) {
  const begin = Date.now();
  let i = 0;
  let v = 0;
  const id = setInterval(() => {
    const now = (Date.now() - begin) / 1000;
    for (; i / 100 <= now; i++) {
      const t = i / 100;
      const s = t - 5;
      let a = 0;
      if (s > 0 && s < 5.2) a = 9 * Math.exp(-s / 6) * Math.min(1, s / 0.15);
      else if (s >= 5.2 && v > 0) a = -8;
      v = Math.max(0, v + a / 100);
      target.onImu({ t, x: 0, y: a, z: 9.81 });
      if (i % 100 === 0) target.onFix({ t, speed: v, sigma: 0.4 });
    }
  }, 50);
  return () => clearInterval(id);
}

function Row({ label, time, extra, selected, onPress }) {
  return (
    <Pressable
      disabled={!onPress} onPress={onPress} accessibilityRole={onPress ? 'button' : 'text'}
      accessibilityState={{ selected: !!selected }}
      style={[styles.row, onPress && { minHeight: 52 }, selected && { backgroundColor: C.panel }]}>
      <Text style={styles.rowLabel}>{label}</Text>
      <Text style={styles.rowTime}>{time}</Text>
      <Text style={styles.rowExtra}>{extra}</Text>
    </Pressable>
  );
}

function TextButton({ label, onPress }) {
  return (
    <Pressable accessibilityRole="button" style={styles.textButton} onPress={onPress}>
      <Text style={styles.textButtonLabel}>{label}</Text>
    </Pressable>
  );
}

function SwitchRow({ label, value, onChange }) {
  return (
    <View style={styles.switchRow}>
      <Text style={styles.switchLabel}>{label}</Text>
      <Switch
        accessibilityLabel={label} value={value} onValueChange={onChange}
        trackColor={{ true: C.coral, false: C.line }} />
    </View>
  );
}

function RangeDialog({ visible, onClose, onAdd }) {
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [error, setError] = useState(false);
  function close() {
    setFrom('');
    setTo('');
    setError(false);
    onClose();
  }
  function save() {
    const a = /^\d+$/.test(from) ? Number(from) : NaN;
    const b = /^\d+$/.test(to) ? Number(to) : NaN;
    if (!(Math.max(a, b) <= MAX_SPEED && Math.abs(a - b) >= MIN_SPAN)) return setError(true);
    onAdd(makeSplit(a, b));
    close();
  }
  const input = (label, value, change, focus) => (
    <View style={{ flex: 1 }}>
      <Text style={styles.detail}>{label}</Text>
      <TextInput
        accessibilityLabel={label} value={value} onChangeText={change} autoFocus={focus}
        keyboardType="number-pad" maxLength={3} style={styles.input} />
    </View>
  );
  return (
    <Modal visible={visible} transparent animationType="fade" onRequestClose={close}>
      <KeyboardAvoidingView behavior="padding" style={styles.backdrop}>
        <View style={styles.dialog} accessibilityViewIsModal>
          <Text style={styles.heading}>Eigener Abschnitt</Text>
          <View style={{ flexDirection: 'row', gap: 16, marginTop: 12 }}>
            {input('Start (km/h)', from, setFrom, true)}
            {input('Ziel (km/h)', to, setTo, false)}
          </View>
          <Text style={[styles.safety, { marginTop: 12 }]}>
            Ist das Ziel kleiner als der Start, misst die App den Bremsweg.
          </Text>
          {error && (
            <Text accessibilityLiveRegion="assertive" style={[styles.safety, { color: C.coral }]}>
              Start und Ziel müssen mindestens {MIN_SPAN} km/h auseinanderliegen und dürfen höchstens {MAX_SPEED} km/h betragen.
            </Text>
          )}
          <View style={{ flexDirection: 'row', justifyContent: 'flex-end', gap: 24, marginTop: 8 }}>
            <TextButton label="Abbrechen" onPress={close} />
            <TextButton label="Anlegen" onPress={save} />
          </View>
        </View>
      </KeyboardAvoidingView>
    </Modal>
  );
}

function Main() {
  const [phase, setPhase] = useState('OFF');
  const [speed, setSpeed] = useState(0);
  const [runs, setRuns] = useState([]);
  const [selected, setSelected] = useState(null);
  const [result, setResult] = useState(null); // Lauf, der im Auto stehen bleibt
  const [snapshot, setSnapshot] = useState(null); // Live-Werte für das Auto
  const [settings, setSettings] = useState({
    splits: DEFAULT_SPLITS, main: makeSplit(0, 100), voice: true, idleMinutes: 10, carLive: false,
  });
  const [loaded, setLoaded] = useState(false);
  const [adding, setAdding] = useState(false);

  // Messung und Sensoren laufen außerhalb von React und brauchen immer den neuesten Stand.
  const now = useRef({});
  now.current = { settings, runs };
  const demo = useRef(false);
  const release = useRef(null);
  const lastUse = useRef(0);
  const shownSince = useRef(0);
  const tracker = useMemo(() => new LiveTracker(), []);

  const measurer = useMemo(() => new Measurer(
    () => now.current.settings.splits,
    (next) => {
      setPhase(next);
      if (next === 'RUNNING') setResult(null);
    },
    (r, recording) => {
      lastUse.current = Date.now();
      shownSince.current = Date.now();
      const run = { ...r, time: Date.now(), demo: demo.current };
      const all = [run, ...now.current.runs];
      all.slice(MAX_RUNS).forEach(removeRaw);
      now.current.runs = all.slice(0, MAX_RUNS);
      setRuns(now.current.runs);
      setSelected(null);
      setResult(run);
      if (!run.demo) saveRaw(run, recording).catch((e) => console.warn('Rohdaten nicht gespeichert', e));
      if (now.current.settings.voice) announce(spoken(run, now.current.runs, now.current.settings));
    }
  ), []);

  const target = useMemo(() => {
    let count = 0;
    return {
      isRunning: () => measurer.phase === 'RUNNING',
      onImu(sample) {
        tracker.onImu(sample);
        measurer.onImu(sample);
        // Auch ohne GPS regelmäßig prüfen, etwa in der Garage
        if (++count % 1000 === 0) checkIdle();
      },
      onFix(fix) {
        tracker.onFix(fix);
        if (fix.speed > 2) lastUse.current = Date.now();
        measurer.onFix(fix);
        setSpeed(Math.round(fix.speed * 3.6));
        if (now.current.settings.carLive) {
          setSnapshot(tracker.current());
          // Ein Ergebnis bleibt zehn Sekunden stehen
          if (Date.now() - shownSince.current > 10000) setResult(null);
        }
      },
    };
  }, []);

  function checkIdle() {
    const { idleMinutes } = now.current.settings;
    if (idleMinutes > 0 && measurer.phase !== 'RUNNING' && Date.now() - lastUse.current > idleMinutes * 60000) stop();
  }

  // Gespeicherte Daten laden und Änderungen sichern
  useEffect(() => {
    cleanUp();
    (async () => {
      try {
        const saved = JSON.parse((await AsyncStorage.getItem('nullhundert')) ?? '{}');
        if (Array.isArray(saved.runs)) setRuns((list) => [...list, ...saved.runs]);
        setSettings((s) => ({
          splits: Array.isArray(saved.splits) && saved.splits.length ? saved.splits.map(parseSplit) : s.splits,
          main: saved.main ? parseSplit(saved.main) : s.main,
          voice: saved.voice ?? s.voice,
          idleMinutes: saved.idleMinutes ?? s.idleMinutes,
          carLive: saved.carLive ?? s.carLive,
        }));
      } catch {
        // Unlesbare Daten: mit Grundeinstellungen weitermachen
      }
      setLoaded(true);
    })();
    return () => release.current?.();
  }, []);

  useEffect(() => {
    if (!loaded) return;
    const data = {
      ...settings, splits: settings.splits.map((s) => s.key), main: settings.main.key, runs: runs.filter((r) => !r.demo),
    };
    AsyncStorage.setItem('nullhundert', JSON.stringify(data))
      .catch(() => Alert.alert('Speichern fehlgeschlagen', 'Der letzte Lauf ist nach dem Schließen vielleicht weg.'));
  }, [runs, settings, loaded]);

  // Eine echte Messung läuft im Hintergrund weiter, die Demo nicht.
  useEffect(() => {
    const sub = AppState.addEventListener('change', (state) => {
      if (state === 'background' && demo.current) stop();
    });
    return () => sub.remove();
  }, []);

  const { main, splits } = settings;
  const texts = phaseTexts(phase, main);
  const running = phase === 'RUNNING';
  const off = phase === 'OFF';

  // Anzeige in CarPlay
  useEffect(() => {
    if (!carplay) return;
    try {
      if (off) return carplay.hide();
      const label = result ? headline(result, settings).label : main.label;
      if (result) {
        carplay.show({
          label,
          title: headlineText(result, settings),
          detail: comparison(result, runs, settings)
            ?? (texts.canGo ? 'Bereit für den nächsten Lauf' : summary(result, settings) || date(result)),
          short: `${headlineValue(result, settings)} ${headlineUnit(result, settings)}`,
          active: texts.canGo,
        });
      } else if (settings.carLive && snapshot) {
        carplay.show({
          label,
          title: `${Math.round(snapshot.kmh)} km/h`,
          detail: snapshot.aligned
            ? `Längs ${gText(snapshot.forward)} g, quer ${gText(snapshot.right)} g · ${texts.title}`
            : 'Einmal geradeaus beschleunigen, dann erscheinen die G-Kräfte',
          short: `${Math.round(snapshot.kmh)}`,
          active: texts.canGo,
        });
      } else {
        carplay.show({
          label,
          title: running ? `${speed} km/h` : texts.title,
          detail: running ? texts.title : texts.detail,
          short: running ? `${speed}` : texts.canGo ? 'Bereit' : '…',
          active: texts.canGo,
        });
      }
    } catch (e) {
      console.warn('CarPlay-Anzeige nicht verfügbar', e); // etwa in den Einstellungen abgeschaltet
    }
  }, [phase, speed, result, snapshot, settings, runs]);

  function stop() {
    release.current?.();
    release.current = null;
    demo.current = false;
    measurer.stop();
    setResult(null);
    setSnapshot(null);
    setSpeed(0);
    deactivateKeepAwake('messung').catch(() => {});
  }

  function begin(isDemo) {
    if (release.current) return;
    demo.current = isDemo;
    lastUse.current = Date.now();
    tracker.reset();
    measurer.begin();
    release.current = isDemo ? startDemo(target) : startSensors(target, () => {
      stop();
      Alert.alert('GPS nicht verfügbar', 'Prüfe, ob die Ortungsdienste eingeschaltet sind, und starte neu.');
    });
    activateKeepAwakeAsync('messung').catch(() => {});
  }

  async function start() {
    try {
      const p = await requestForegroundPermissionsAsync();
      if (!p.granted || p.ios?.accuracy === 'reduced') {
        Alert.alert('Genauer Standort fehlt',
          'Ohne genauen Standort kann die App nicht messen. Erlaube ihn in den iPhone-Einstellungen unter Nullhundert.');
        return;
      }
      begin(false);
    } catch (e) {
      Alert.alert('Start nicht möglich', String(e?.message ?? e));
    }
  }

  const change = (patch) => setSettings((s) => ({ ...s, ...patch }));

  function removeSplit(split) {
    const rest = splits.filter((s) => s.key !== split.key);
    if (!rest.length) return;
    change({ splits: rest, main: main.key === split.key ? rest.find((s) => s.key === '0-100') ?? rest[0] : main });
  }

  const run = runs.find((r) => r.time === selected) ?? runs[0];
  const compared = run && comparison(run, runs, settings);

  function confirmDelete() {
    Alert.alert('Diesen Lauf löschen?', `${headlineText(run, settings)}, ${date(run)}`, [
      { text: 'Abbrechen', style: 'cancel' },
      {
        text: 'Löschen', style: 'destructive',
        onPress: () => {
          removeRaw(run);
          setSelected(null);
          setResult((r) => (r?.time === run.time ? null : r));
          setRuns((all) => all.filter((r) => r.time !== run.time));
        },
      },
    ]);
  }

  return (
    <SafeAreaView style={styles.page}>
      <StatusBar barStyle="light-content" />
      <ScrollView contentContainerStyle={styles.content}>
        <Text accessibilityLiveRegion="polite" style={[styles.phase, texts.canGo && { color: C.coral }]}>{texts.title}</Text>
        <Text style={styles.detail}>{texts.detail}</Text>

        {!off && <LiveView tracker={tracker} />}
        {!off && <TextButton label="Spitzenwerte zurücksetzen" onPress={() => tracker.resetPeaks()} />}

        <View style={styles.heroRow}>
          <Text style={styles.hero} numberOfLines={1} adjustsFontSizeToFit maxFontSizeMultiplier={1.1}>
            {run ? headlineValue(run, settings) : '–'}
          </Text>
          <Text style={styles.heroUnit}>
            {run ? `${headlineUnit(run, settings)}  ${headline(run, settings).label}` : `${main.brakes ? 'm' : 's'}  ${main.label}`}
          </Text>
        </View>
        {!!compared && (
          <Text style={[styles.detail, gap(run, runs, settings) < 0 && { color: C.coral }]}>{compared}</Text>
        )}
        <Curve run={run} runs={runs} cfg={settings} />

        {!run && <Text style={[styles.detail, { marginTop: 12 }]}>Nach dem ersten Lauf steht hier deine Zeit.</Text>}
        {run && (
          <>
            <View style={styles.list}>
              {timings(run, settings).map(([s, t]) => (
                <Row
                  key={s.key} label={`${s.label} km/h`}
                  time={`${s.brakes ? `${t.meters.toFixed(1).replace('.', ',')} m  ` : ''}${sec(t.seconds)} s`}
                  extra={t.sigma === undefined ? '' : `±${sec(t.sigma * 2)}`} />
              ))}
            </View>
            <TextButton
              label="Als CSV teilen"
              onPress={() => shareRun(run).catch((e) => Alert.alert('Teilen nicht möglich', String(e?.message ?? e)))} />
            <TextButton label="Diesen Lauf löschen" onPress={confirmDelete} />
            <Text accessibilityRole="header" style={styles.heading}>Läufe</Text>
            <View style={styles.list}>
              {runs.map((r) => (
                <Row
                  key={r.time} label={date(r)} time={`${headlineValue(r, settings)} ${headlineUnit(r, settings)}`}
                  extra={headline(r, settings).label} selected={r === run} onPress={() => setSelected(r.time)} />
              ))}
            </View>
          </>
        )}

        <Text accessibilityRole="header" style={styles.heading}>Abschnitte</Text>
        <Text style={styles.safety}>Der Hauptwert steht groß auf dem Display und wird angesagt.</Text>
        <View style={styles.list}>
          {splits.map((s) => {
            const isMain = s.key === main.key;
            return (
              <View key={s.key} style={[styles.row, { minHeight: 52 }, isMain && { backgroundColor: C.panel }]}>
                <Pressable
                  accessibilityRole="radio" accessibilityState={{ selected: isMain }} style={styles.range}
                  onPress={() => change({ main: s })}>
                  <Text style={[styles.rowLabel, isMain && { color: C.ink }]}>{s.label} km/h</Text>
                  {isMain && <Text style={{ color: C.coral, fontSize: 14 }}>Hauptwert</Text>}
                </Pressable>
                {splits.length > 1 && (
                  <Pressable
                    accessibilityRole="button" accessibilityLabel={`${s.label} entfernen`} style={styles.remove}
                    onPress={() => removeSplit(s)}>
                    <Text style={{ color: C.soft, fontSize: 16 }}>✕</Text>
                  </Pressable>
                )}
              </View>
            );
          })}
        </View>
        <TextButton label="Eigenen Abschnitt anlegen" onPress={() => setAdding(true)} />

        <SwitchRow label="Zeiten ansagen" value={settings.voice} onChange={(voice) => change({ voice })} />
        <SwitchRow label="Tempo und G-Kräfte in CarPlay" value={settings.carLive} onChange={(carLive) => change({ carLive })} />

        <Text accessibilityRole="header" style={styles.heading}>Nach Stillstand beenden</Text>
        <Text style={styles.safety}>Die Messung läuft auch bei gesperrtem iPhone weiter. Das automatische Ende schont den Akku.</Text>
        <View style={styles.chips}>
          {IDLE_CHOICES.map((m) => {
            const on = m === settings.idleMinutes;
            return (
              <Pressable
                key={m} accessibilityRole="radio" accessibilityState={{ selected: on }}
                style={[styles.chip, on && { backgroundColor: C.coral, borderColor: C.coral }]}
                onPress={() => change({ idleMinutes: m })}>
                <Text style={{ color: on ? C.ground : C.ink, fontSize: 15 }}>{m ? `${m} min` : 'Nie'}</Text>
              </Pressable>
            );
          })}
        </View>

        <Text style={[styles.safety, { marginTop: 16 }]}>Nur dort testen, wo es erlaubt und die Strecke frei ist.</Text>
        {off && <TextButton label="Demo im Stand abspielen" onPress={() => begin(true)} />}
      </ScrollView>

      <Pressable
        accessibilityRole="button" onPress={off ? start : stop}
        style={({ pressed }) => [styles.toggle, { backgroundColor: off ? C.coral : C.panel, opacity: pressed ? 0.8 : 1 }]}>
        <Text style={[styles.toggleLabel, { color: off ? C.ground : C.ink }]}>
          {off ? 'Messung starten' : 'Messung beenden'}
        </Text>
      </Pressable>
      <RangeDialog
        visible={adding} onClose={() => setAdding(false)}
        onAdd={(s) => change({ splits: sortSplits([...splits, s]), main: s })} />
    </SafeAreaView>
  );
}

export default function App() {
  return (
    <SafeAreaProvider>
      <Main />
    </SafeAreaProvider>
  );
}

const styles = StyleSheet.create({
  page: { flex: 1, backgroundColor: C.ground },
  content: { paddingHorizontal: 24, paddingTop: 20, paddingBottom: 16 },
  phase: { color: C.ink, fontSize: 22, fontWeight: '600' },
  detail: { color: C.soft, fontSize: 16, marginTop: 2 },
  heroRow: { flexDirection: 'row', alignItems: 'baseline', marginTop: 20 },
  hero: { color: C.ink, fontSize: 88, fontWeight: '600', flexShrink: 1, ...tabular },
  heroUnit: { color: C.soft, fontSize: 18, marginLeft: 10 },
  list: { marginHorizontal: -12, marginTop: 6 },
  row: { minHeight: 44, flexDirection: 'row', alignItems: 'center', paddingHorizontal: 12, borderRadius: 12 },
  rowLabel: { flex: 1, color: C.soft, fontSize: 16 },
  rowTime: { color: C.ink, fontSize: 18, fontWeight: '600', ...tabular },
  rowExtra: { minWidth: 64, textAlign: 'right', color: C.soft, fontSize: 14, ...tabular },
  range: { flex: 1, flexDirection: 'row', alignItems: 'center', minHeight: 52 },
  remove: { width: 44, height: 44, alignItems: 'center', justifyContent: 'center', marginRight: -8, marginLeft: 8 },
  textButton: { minHeight: 48, justifyContent: 'center', alignSelf: 'flex-start' },
  textButtonLabel: { color: C.soft, fontSize: 15, textDecorationLine: 'underline' },
  heading: { color: C.ink, fontSize: 18, fontWeight: '600', marginTop: 16 },
  switchRow: { flexDirection: 'row', alignItems: 'center', minHeight: 56 },
  switchLabel: { flex: 1, color: C.ink, fontSize: 16 },
  safety: { color: C.soft, fontSize: 14, marginTop: 4 },
  chips: { flexDirection: 'row', flexWrap: 'wrap', gap: 8, marginTop: 12 },
  chip: { minHeight: 44, justifyContent: 'center', paddingHorizontal: 14, borderRadius: 22, borderWidth: 1, borderColor: C.line },
  backdrop: { flex: 1, justifyContent: 'center', padding: 24, backgroundColor: 'rgba(0,0,0,0.6)' },
  dialog: { backgroundColor: C.panel, borderRadius: 20, paddingHorizontal: 20, paddingBottom: 8 },
  input: {
    marginTop: 6, minHeight: 48, borderRadius: 12, borderWidth: 1, borderColor: C.line, backgroundColor: C.ground,
    color: C.ink, fontSize: 20, paddingHorizontal: 12, ...tabular,
  },
  toggle: { minHeight: 64, marginHorizontal: 24, marginTop: 8, marginBottom: 16, borderRadius: 16, alignItems: 'center', justifyContent: 'center' },
  toggleLabel: { fontSize: 19, fontWeight: '600' },
});
