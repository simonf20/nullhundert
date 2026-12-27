import AsyncStorage from '@react-native-async-storage/async-storage';
import { requireOptionalNativeModule } from 'expo';
import { activateKeepAwakeAsync, deactivateKeepAwake } from 'expo-keep-awake';
import { requestForegroundPermissionsAsync } from 'expo-location';
import { useEffect, useMemo, useRef, useState } from 'react';
import { Alert, AppState, Pressable, StatusBar, StyleSheet, Text, View } from 'react-native';
import { SafeAreaProvider, SafeAreaView, useSafeAreaInsets } from 'react-native-safe-area-context';

import { Icon, gText, useTheme } from './anzeige';
import { removeRaw, saveRaw } from './export';
import {
  bestRun, comparison, date, headline, headlineText, headlineUnit, headlineValue, parseSplit, spoken, summary, thin,
} from './laeufe';
import { LiveTracker } from './live';
import { DEFAULT_SPLITS, Measurer, makeSplit } from './messung';
import { MeasurePage, RunSheet, RunsPage, SettingsPage } from './seiten';
import { announce, cleanUp, startSensors } from './sensoren';

// Die CarPlay-Anzeige gibt es nur im echten Build, nicht in Expo Go.
const carplay = requireOptionalNativeModule('ExpoWidgets') ? require('./carplay') : null;

const MAX_RUNS = 50;
const TABS = [['measure', 'Messen'], ['runs', 'Läufe'], ['settings', 'Einstellungen']];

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

function Main() {
  const { C } = useTheme();
  const insets = useSafeAreaInsets();
  const [phase, setPhase] = useState('OFF');
  const [speed, setSpeed] = useState(0);
  const [runs, setRuns] = useState([]);
  const [tab, setTab] = useState('measure');
  const [opened, setOpened] = useState(null); // Lauf, dessen Einzelheiten offen sind
  const [result, setResult] = useState(null); // Lauf, der im Auto stehen bleibt
  const [snapshot, setSnapshot] = useState(null); // Live-Werte für das Auto
  const [settings, setSettings] = useState({
    splits: DEFAULT_SPLITS, main: makeSplit(0, 100), voice: true, idleMinutes: 10, carLive: false,
  });
  const [loaded, setLoaded] = useState(false);

  // Messung und Sensoren laufen außerhalb von React und brauchen immer den neuesten Stand.
  const now = useRef({});
  now.current = { settings, runs };
  const demo = useRef(false);
  const release = useRef(null);
  const lastUse = useRef(0);
  const shownSince = useRef(0);
  const course = useRef([]); // Tempo seit Beginn des Laufs, für die Kurve im Auto
  const tracker = useMemo(() => new LiveTracker(), []);

  const measurer = useMemo(() => new Measurer(
    () => now.current.settings.splits,
    (next) => {
      setPhase(next);
      if (next === 'RUNNING') {
        setResult(null);
        course.current = [];
      }
    },
    (r, recording) => {
      lastUse.current = Date.now();
      shownSince.current = Date.now();
      const run = { ...r, time: Date.now(), demo: demo.current };
      const all = [run, ...now.current.runs];
      all.slice(MAX_RUNS).forEach(removeRaw);
      now.current.runs = all.slice(0, MAX_RUNS);
      setRuns(now.current.runs);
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
        if (measurer.phase === 'RUNNING') course.current.push(fix.speed * 3.6);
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
      const split = result ? headline(result, settings) : main;
      const { label } = split;
      // Grau der bisher beste Lauf, orange der laufende oder gerade beendete
      const reference = bestRun(main, runs);
      const curve = thin(result?.curve ?? (running ? course.current : reference?.curve ?? []));
      const look = { curve, fresh: !!result || running, goal: split.brakes ? split.from : split.to, active: texts.canGo };
      if (result) {
        carplay.show({
          ...look,
          label,
          title: `${headlineValue(result, settings)} ${headlineUnit(result, settings)}`,
          detail: `${label} · ${comparison(result, runs, settings)
            ?? (texts.canGo ? 'Bereit für den nächsten Lauf' : summary(result, settings) || date(result))}`,
          short: `${headlineValue(result, settings)} ${headlineUnit(result, settings)}`,
        });
      } else if (settings.carLive && snapshot) {
        carplay.show({
          ...look,
          label,
          title: `${Math.round(snapshot.kmh)} km/h`,
          detail: snapshot.aligned
            ? `Längs ${gText(snapshot.forward)} g, quer ${gText(snapshot.right)} g · ${texts.title}`
            : 'Einmal geradeaus beschleunigen, dann erscheinen die G-Kräfte',
          short: `${Math.round(snapshot.kmh)}`,
        });
      } else {
        carplay.show({
          ...look,
          label,
          title: running ? `${speed} km/h` : texts.title,
          detail: running ? texts.title : texts.detail,
          short: running ? `${speed}` : texts.canGo ? 'Bereit' : '…',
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

  function confirmDelete(run) {
    Alert.alert('Diesen Lauf löschen?', `${headlineText(run, settings)}, ${date(run)}`, [
      { text: 'Abbrechen', style: 'cancel' },
      {
        text: 'Löschen', style: 'destructive',
        onPress: () => {
          removeRaw(run);
          setOpened(null);
          setResult((r) => (r?.time === run.time ? null : r));
          setRuns((all) => all.filter((r) => r.time !== run.time));
        },
      },
    ]);
  }

  return (
    <View style={{ flex: 1, backgroundColor: C.ground }}>
      <StatusBar barStyle="default" />
      <SafeAreaView edges={['top']} style={{ flex: 1 }}>
        {tab === 'measure' && (
          <MeasurePage
            texts={texts} off={off} running={running} tracker={tracker} runs={runs} cfg={settings}
            onMain={(split) => change({ main: split })} onOpen={(r) => setOpened(r.time)} />
        )}
        {tab === 'runs' && <RunsPage runs={runs} cfg={settings} onOpen={(r) => setOpened(r.time)} />}
        {tab === 'settings' && (
          <SettingsPage
            cfg={settings} onChange={change} off={off}
            onDemo={() => {
              setTab('measure');
              begin(true);
            }} />
        )}
      </SafeAreaView>
      {tab === 'measure' && (
        <Pressable
          accessibilityRole="button" onPress={off ? start : stop}
          style={({ pressed }) => [styles.toggle, { backgroundColor: off ? C.button : C.card, opacity: pressed ? 0.8 : 1 }]}>
          <Text style={[styles.toggleLabel, { color: off ? '#FFFFFF' : C.ink }]}>{off ? 'Messung starten' : 'Messung beenden'}</Text>
        </Pressable>
      )}
      <View
        accessibilityRole="tablist"
        style={[styles.tabs, { backgroundColor: C.bar, borderTopColor: C.line, paddingBottom: Math.max(insets.bottom - 8, 6) }]}>
        {TABS.map(([key, label]) => {
          const color = key === tab ? C.blue : C.soft;
          return (
            <Pressable
              key={key} accessibilityRole="tab" accessibilityState={{ selected: key === tab }} style={styles.tab}
              onPress={() => setTab(key)}>
              <Icon name={key} color={color} />
              <Text maxFontSizeMultiplier={1.3} style={{ color, fontSize: 12, fontWeight: key === tab ? '600' : '500' }}>{label}</Text>
            </Pressable>
          );
        })}
      </View>
      <RunSheet
        run={runs.find((r) => r.time === opened)} runs={runs} cfg={settings} onClose={() => setOpened(null)}
        onDelete={confirmDelete} />
    </View>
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
  toggle: { minHeight: 54, marginHorizontal: 16, marginVertical: 10, borderRadius: 27, alignItems: 'center', justifyContent: 'center' },
  toggleLabel: { fontSize: 18, fontWeight: '600' },
  tabs: { flexDirection: 'row', borderTopWidth: StyleSheet.hairlineWidth, paddingTop: 6 },
  tab: { flex: 1, minHeight: 48, alignItems: 'center', gap: 2 },
});
