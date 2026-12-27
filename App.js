import AsyncStorage from '@react-native-async-storage/async-storage';
import { requireOptionalNativeModule } from 'expo';
import { activateKeepAwakeAsync, deactivateKeepAwake } from 'expo-keep-awake';
import * as Location from 'expo-location';
import { Accelerometer } from 'expo-sensors';
import * as Speech from 'expo-speech';
import { useEffect, useMemo, useRef, useState } from 'react';
import {
  Alert, AppState, Pressable, ScrollView, StatusBar, StyleSheet, Switch, Text, View, useWindowDimensions,
} from 'react-native';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';
import Svg, { Circle, Line, Polyline, Text as SvgText } from 'react-native-svg';

import { Measurer, SPLITS } from './messung';

// Die CarPlay-Anzeige gibt es nur im echten Build, nicht in Expo Go.
const carplay = requireOptionalNativeModule('ExpoWidgets') ? require('./carplay') : null;

const C = {
  ground: '#111A3A', panel: '#1B2750', line: '#33427A', ink: '#F6F2EA', soft: '#AEB9DC', coral: '#FF7A59',
};
const G = 9.80665;
const MAX_RUNS = 50;

const PHASES = {
  OFF: ['Messung ist aus', 'Handy fest einlegen, dann starten'],
  NO_GPS: ['Warte auf GPS', 'Freie Sicht zum Himmel hilft'],
  WAIT_STOP: ['Anhalten', 'Die Messung beginnt im Stillstand'],
  SETTLING: ['Kurz stehen bleiben', 'Der Sensor stellt sich ein'],
  READY: ['Bereit', 'Losfahren startet die Messung'],
  RUNNING: ['Messung läuft', 'Endet, sobald du vom Gas gehst'],
};

const sec = (v) => v.toFixed(2).replace('.', ',');
const headline = (run) => SPLITS[run.timings['0-100'] ? 1 : 0];
const headlineTime = (run) => sec(run.timings[headline(run).key].seconds);
const pad = (n) => String(n).padStart(2, '0');
function date(run) {
  const d = new Date(run.time);
  const text = `${pad(d.getDate())}.${pad(d.getMonth() + 1)}.${pad(d.getFullYear() % 100)}, ${pad(d.getHours())}:${pad(d.getMinutes())}`;
  return run.demo ? `Demo, ${text}` : text;
}
const summary = (run) => SPLITS.filter((s) => run.timings[s.key] && s !== headline(run))
  .map((s) => `${s.label}: ${sec(run.timings[s.key].seconds)} s`).join('  ');

// iOS meldet die Tempo-Genauigkeit hier nicht, darum grob aus der Ortsgenauigkeit.
const sigmaFrom = (accuracy) => (accuracy == null || accuracy > 35 ? 3 : accuracy > 12 ? 0.8 : 0.4);

/** Sensoren laufen ab dem Einschalten, GPS nach Uhrzeit. Der kleinste Abstand beider Uhren passt am besten. */
class Clock {
  constructor() {
    this.offset = null;
  }
  sensor(t) {
    const diff = Date.now() / 1000 - t;
    if (this.offset === null || diff < this.offset) this.offset = diff;
  }
  toSensor(ms) {
    return ms / 1000 - this.offset;
  }
}

function startSensors(measurer, onSpeed, onError) {
  const clock = new Clock();
  let closed = false;
  let gps = null;
  Accelerometer.setUpdateInterval(10);
  const imu = Accelerometer.addListener((a) => {
    clock.sensor(a.timestamp);
    measurer.onImu({ t: a.timestamp, x: a.x * G, y: a.y * G, z: a.z * G });
  });
  Location.watchPositionAsync(
    { accuracy: Location.Accuracy.BestForNavigation, distanceInterval: 0 },
    ({ coords, timestamp }) => {
      if (closed || clock.offset === null) return;
      const valid = coords.speed != null && coords.speed >= 0;
      if (!valid && measurer.phase === 'RUNNING') return;
      const speed = valid ? coords.speed : 0;
      onSpeed(Math.round(speed * 3.6));
      measurer.onFix({ t: clock.toSensor(timestamp), speed, sigma: sigmaFrom(coords.accuracy) });
    }
  ).then((sub) => {
    if (closed) sub.remove();
    else gps = sub;
  }).catch(onError);
  return () => {
    closed = true;
    imu.remove();
    gps?.remove();
  };
}

/** Künstliche Fahrt durch dieselbe Messlogik, um Anzeige und Ansage im Stand zu prüfen. */
function startDemo(measurer, onSpeed) {
  const begin = Date.now();
  const go = 5;
  const lift = 5.2;
  let i = 0;
  let v = 0;
  const id = setInterval(() => {
    const now = (Date.now() - begin) / 1000;
    for (; i / 100 <= now; i++) {
      const t = i / 100;
      const s = t - go;
      let a = 0;
      if (s > 0 && s < lift) a = 9 * Math.exp(-s / 6) * Math.min(1, s / 0.15);
      else if (s >= lift && v > 0) a = -6;
      v = Math.max(0, v + a / 100);
      measurer.onImu({ t, x: 0, y: a, z: -G });
      if (i % 100 === 0) {
        onSpeed(Math.round(v * 3.6));
        measurer.onFix({ t, speed: v, sigma: 0.4 });
      }
    }
  }, 50);
  return () => clearInterval(id);
}

function Curve({ run }) {
  const width = useWindowDimensions().width - 48;
  const height = 200;
  const curve = run?.curve ?? [];
  const max = Math.max(110, Math.max(0, ...curve) * 1.08);
  const left = 34;
  const bottom = height - 10;
  const y = (v) => bottom - ((bottom - 8) * v) / max;
  const x = (i) => left + ((width - left - 6) * i) / Math.max(1, curve.length - 1);
  const marks = (max > 160 ? [0, 100, 200] : [0, 50, 100]).filter((m) => m <= max);
  return (
    <View
      accessible
      accessibilityLabel={run ? `Geschwindigkeitsverlauf, Spitze ${Math.floor(run.topSpeed)} km/h` : 'Noch kein Verlauf'}
      style={{ marginTop: 8 }}>
      <Svg width={width} height={height}>
        {marks.map((m) => (
          <Line key={`l${m}`} x1={left} x2={width} y1={y(m)} y2={y(m)} stroke={C.line} strokeWidth={1} />
        ))}
        {marks.map((m) => (
          <SvgText key={`t${m}`} x={0} y={y(m) + 4.5} fill={C.soft} fontSize={13}>{m}</SvgText>
        ))}
        {curve.length > 1 && (
          <Polyline
            points={curve.map((v, i) => `${x(i)},${y(v)}`).join(' ')}
            fill="none" stroke={C.coral} strokeWidth={4} strokeLinecap="round" strokeLinejoin="round" />
        )}
        {marks.map((m) => {
          const i = m ? curve.findIndex((v) => v >= m) : -1;
          if (i < 1) return null;
          const f = (m - curve[i - 1]) / Math.max(0.01, curve[i] - curve[i - 1]);
          return <Circle key={`c${m}`} cx={x(i - 1 + f)} cy={y(m)} r={5} fill={C.ink} />;
        })}
      </Svg>
    </View>
  );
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

function Main() {
  const [phase, setPhase] = useState('OFF');
  const [speed, setSpeed] = useState(0);
  const [runs, setRuns] = useState([]);
  const [selected, setSelected] = useState(null);
  const [result, setResult] = useState(null); // Lauf, der im Auto stehen bleibt
  const [voice, setVoice] = useState(true);
  const [loaded, setLoaded] = useState(false);
  const [paused, setPaused] = useState(false);
  const voiceRef = useRef(true);
  const demo = useRef(false);
  const release = useRef(null);

  const measurer = useMemo(() => new Measurer(
    (next) => {
      setPhase(next);
      if (next === 'RUNNING') setResult(null);
    },
    (r) => {
      const run = { ...r, time: Date.now(), demo: demo.current };
      setRuns((all) => [run, ...all].slice(0, MAX_RUNS));
      setSelected(null);
      setResult(run);
      if (voiceRef.current) {
        const s = headline(run);
        Speech.speak(`${s.from} auf ${s.to} in ${headlineTime(run)} Sekunden`, { language: 'de-DE' });
      }
    }
  ), []);

  // Gespeicherte Läufe laden und Änderungen sichern
  useEffect(() => {
    (async () => {
      try {
        const saved = JSON.parse((await AsyncStorage.getItem('nullhundert')) ?? '{}');
        if (Array.isArray(saved.runs)) setRuns((now) => [...now, ...saved.runs]);
        if (saved.voice === false) {
          setVoice(false);
          voiceRef.current = false;
        }
      } catch {
        // Unlesbare Daten: mit leerer Liste weitermachen
      }
      setLoaded(true);
    })();
    return () => release.current?.();
  }, []);

  useEffect(() => {
    if (!loaded) return;
    AsyncStorage.setItem('nullhundert', JSON.stringify({ runs: runs.filter((r) => !r.demo), voice }))
      .catch(() => Alert.alert('Speichern fehlgeschlagen', 'Der letzte Lauf ist nach dem Schließen vielleicht weg.'));
  }, [runs, voice, loaded]);

  // Im Hintergrund liefert iOS keine Sensorwerte. Danach beginnt die Messung neu.
  useEffect(() => {
    let away = false;
    const sub = AppState.addEventListener('change', (state) => {
      if (state === 'background') {
        away = true;
        setPaused(true);
      } else if (state === 'active' && away) {
        away = false;
        setPaused(false);
        if (release.current && !demo.current) measurer.begin();
      }
    });
    return () => sub.remove();
  }, [measurer]);

  // Anzeige in CarPlay
  useEffect(() => {
    if (!carplay) return;
    try {
      if (phase === 'OFF') return carplay.hide();
      if (paused) {
        carplay.show({ title: 'Pausiert', detail: 'Nullhundert am iPhone öffnen', short: '–', active: false });
      } else if (result) {
        carplay.show({
          title: `${headline(result).label} in ${headlineTime(result)} s`,
          detail: phase === 'READY' ? 'Bereit für den nächsten Lauf' : summary(result) || date(result),
          short: `${headlineTime(result)} s`,
          active: phase === 'READY',
        });
      } else {
        const [title, detail] = PHASES[phase];
        const running = phase === 'RUNNING';
        carplay.show({
          title: running ? `${speed} km/h` : title,
          detail: running ? 'Messung läuft' : detail,
          short: running ? `${speed}` : phase === 'READY' ? 'Bereit' : '…',
          active: running || phase === 'READY',
        });
      }
    } catch (e) {
      console.warn('CarPlay-Anzeige nicht verfügbar', e); // etwa in den Einstellungen abgeschaltet
    }
  }, [phase, speed, result, paused]);

  function stop() {
    release.current?.();
    release.current = null;
    demo.current = false;
    measurer.stop();
    setResult(null);
    setSpeed(0);
    deactivateKeepAwake('messung').catch(() => {});
  }

  function begin(isDemo) {
    if (release.current) return;
    demo.current = isDemo;
    measurer.begin();
    release.current = isDemo
      ? startDemo(measurer, setSpeed)
      : startSensors(measurer, setSpeed, () => {
        stop();
        Alert.alert('GPS nicht verfügbar', 'Prüfe, ob die Ortungsdienste eingeschaltet sind, und starte neu.');
      });
    activateKeepAwakeAsync('messung').catch(() => {});
  }

  async function start() {
    try {
      const p = await Location.requestForegroundPermissionsAsync();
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

  const off = phase === 'OFF';
  const run = runs.find((r) => r.time === selected) ?? runs[0];
  const running = phase === 'RUNNING';
  const [title, detail] = PHASES[phase];

  function confirmDelete() {
    Alert.alert('Diesen Lauf löschen?', `${headline(run).label} in ${headlineTime(run)} s, ${date(run)}`, [
      { text: 'Abbrechen', style: 'cancel' },
      {
        text: 'Löschen', style: 'destructive',
        onPress: () => {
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
        <Text accessibilityLiveRegion="polite" style={[styles.phase, (running || phase === 'READY') && { color: C.coral }]}>
          {title}
        </Text>
        <Text style={styles.detail}>{detail}</Text>

        <View style={styles.heroRow}>
          <Text style={styles.hero} numberOfLines={1} adjustsFontSizeToFit maxFontSizeMultiplier={1.1}>
            {running ? speed : run ? headlineTime(run) : '–'}
          </Text>
          <Text style={styles.heroUnit}>{running ? 'km/h' : `s  ${run ? headline(run).label : '0–100'}`}</Text>
        </View>
        <Curve run={run} />

        {!run && <Text style={[styles.detail, { marginTop: 12 }]}>Nach dem ersten Lauf steht hier deine Zeit.</Text>}
        {run && (
          <>
            <View style={styles.list}>
              {SPLITS.filter((s) => run.timings[s.key]).map((s) => (
                <Row
                  key={s.key} label={`${s.label} km/h`} time={`${sec(run.timings[s.key].seconds)} s`}
                  extra={`±${sec(run.timings[s.key].sigma * 2)}`} />
              ))}
            </View>
            <Pressable accessibilityRole="button" style={styles.textButton} onPress={confirmDelete}>
              <Text style={styles.textButtonLabel}>Diesen Lauf löschen</Text>
            </Pressable>
            <Text accessibilityRole="header" style={styles.heading}>Läufe</Text>
            <View style={styles.list}>
              {runs.map((r) => (
                <Row
                  key={r.time} label={date(r)} time={`${headlineTime(r)} s`} extra={headline(r).label}
                  selected={r === run} onPress={() => setSelected(r.time)} />
              ))}
            </View>
          </>
        )}

        <View style={styles.switchRow}>
          <Text style={styles.switchLabel}>Zeiten ansagen</Text>
          <Switch
            accessibilityLabel="Zeiten ansagen" value={voice} trackColor={{ true: C.coral, false: C.line }}
            onValueChange={(on) => {
              setVoice(on);
              voiceRef.current = on;
            }} />
        </View>
        <Text style={styles.safety}>Nur dort testen, wo es erlaubt und die Strecke frei ist.</Text>
        {off && (
          <Pressable accessibilityRole="button" style={styles.textButton} onPress={() => begin(true)}>
            <Text style={styles.textButtonLabel}>Demo im Stand abspielen</Text>
          </Pressable>
        )}
      </ScrollView>

      <Pressable
        accessibilityRole="button" onPress={off ? start : stop}
        style={({ pressed }) => [styles.toggle, { backgroundColor: off ? C.coral : C.panel, opacity: pressed ? 0.8 : 1 }]}>
        <Text style={[styles.toggleLabel, { color: off ? C.ground : C.ink }]}>
          {off ? 'Messung starten' : 'Messung beenden'}
        </Text>
      </Pressable>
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

const tabular = { fontVariant: ['tabular-nums'] };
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
  textButton: { minHeight: 48, justifyContent: 'center', alignSelf: 'flex-start' },
  textButtonLabel: { color: C.soft, fontSize: 15, textDecorationLine: 'underline' },
  heading: { color: C.ink, fontSize: 18, fontWeight: '600', marginTop: 16 },
  switchRow: { flexDirection: 'row', alignItems: 'center', minHeight: 56, marginTop: 8 },
  switchLabel: { flex: 1, color: C.ink, fontSize: 16 },
  safety: { color: C.soft, fontSize: 14, marginTop: 4 },
  toggle: { minHeight: 64, marginHorizontal: 24, marginTop: 8, marginBottom: 16, borderRadius: 16, alignItems: 'center', justifyContent: 'center' },
  toggleLabel: { fontSize: 19, fontWeight: '600' },
});
