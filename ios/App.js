import AsyncStorage from '@react-native-async-storage/async-storage';
import { requireOptionalNativeModule } from 'expo';
import { activateKeepAwakeAsync, deactivateKeepAwake } from 'expo-keep-awake';
import { useLocales } from 'expo-localization';
import { getForegroundPermissionsAsync, requestForegroundPermissionsAsync } from 'expo-location';
import { useEffect, useMemo, useRef, useState } from 'react';
import { Alert, AppState, Share, StatusBar, View } from 'react-native';
import { SafeAreaProvider } from 'react-native-safe-area-context';

import { DESIGNS, FORCES, GROUNDS, LIVE, SEEN, gText, setDesign, setFlat, useTheme, STATUS_LOOKS, SWITCHERS } from './anzeige';
import { CarSpeed } from './autotempo';
import { dropPhoto, keepPhoto } from './bilder';
import { setExact, setPower, setUnit, shown, unitName, usePower } from './einheit';
import { GearBox } from './gaenge';
import { COLORS, activeCar, carName, carOf, current, ownerOf, readForm, readLoad, runsOf, stamp, toForm, toLoadForm, pedalRange } from './garage';
import { CarForm, CarPicker, LoadForm, pickerTitle, startPicker } from './garageseiten';
import { DevicePage, DeviceSearch, PedalPage } from './geraeteseiten';
import { pickFile, removeRaw, saveRaw, shareDrive, sharePair, shareRun } from './export';
import { driveReport, linkOf, pairReport, placed, runReport, shareMessage } from './bericht';
import { ProPage } from './kaufseite';
import { usePro, withoutPro } from './pro';
import { SharePage } from './teilen';
import { Effort, Hill } from './fahrwerte';
import { DriveRecorder, dropPoints, loadPoints, savePoints } from './fahrt';
import {
  bestRun, clock, comparison, counted, date, isBest, headline, headlineText, headlineSide, headlineUnit, headlineValue, inRuns, nameOf, parseSplit, peaks, sortSplits, spoken, spokenResult, summary, thin, timingFor, lastTimes, wayOf,
} from './laeufe';
import { ReplayMap } from './abspielen';
import { startDemo } from './demo';
import { AWAKE, Remote, hasPartner } from './fern';
import { NO_MAX, merge, raise, raiseObd, sidesOf } from './hoechstwerte';
import { News } from './neues';
import { Welcome } from './willkommen';
import { CodesTool, LevelTool, PowerTool, TOOLS } from './werkzeugseite';
import { USUAL, carLine, carObd, validCar } from './autowerte';
import { MeasuredPicker, OptionList, TilePicker, ValuePicker, isTile, newOrder, oldHidden, oldOrder } from './konfiguration';
import { roadOf } from './leistung';
import { Trip } from './strecke';
import { LiveTracker } from './live';
import { CURVE_STEP, DEFAULT_DISTANCES, DEFAULT_SPLITS, LAUNCH, Measurer, NEW_SPLITS, gpsLimits, makeSplit, measured } from './messung';
import { hasEngine, partnerFor, pedalKnown, shiftTable } from './motor';
import { gearedRun } from './motorseite';
import { PedalTeacher, needsPedal, pedalShare, taughtNow } from './pedal';
import { ObdPace, expectedRate } from './takt';
import { SpotCaller, alike, approach, approachText, startOf } from './startpunkt';
import { promptFor, promptForPair } from './motortext';
import { GMap, GMaps, forcesOf, wristForces } from './gkarte';
import { Rahmen, choose, setLongList } from './rahmen';
import {
  CarSettings, DriveDetails, EnginePage, GoalSettings, LanguageSettings, DemoSettings, LookSettings, MeasurePage, NewSplit, Page, PowerCard, RunDetails, RunsPage, SettingsPage, SpeedPage, StartSettings, driveTitle, mainCard,
  readSplit,
} from './seiten';
import { ANALYSIS, DEFAULT_VALUES, SEEN_VALUES, ObdLog, VALUES, bothWays, fitting, splitMax } from './obd';
import { ShiftHint, shiftAdvice, shiftKind, ShiftTone, TONE_AT } from './schalten';
import { PREVIEW, SIGNALS } from './signal';
import { Stopwatch } from './stoppuhr';
import { announce, cleanUp, deviceFix, deviceForce, deviceValues, setStandby, startSensors, beep, readyBeep } from './sensoren';
import { decimal, setLanguage, t } from './sprache';
import { readFile } from './tausch';
import { Devices, hasRadio } from './verbindung';
import { pathOf } from './verlauf';
import { loadWeather } from './wetter';

// Die CarPlay-Anzeige gibt es nur im echten Build, nicht in Expo Go.
const carplay = requireOptionalNativeModule('ExpoWidgets') ? require('./carplay') : null;

const GAP = 120000; // ms, so lange darf CarPlay kurz weg sein, etwa bei Funk
const MAX_RUNS = 50;
const PAUSE = 10 * 60000; // ms ohne Fahrt, dann beginnt „Live“ von vorn
const MAX_DEMOS = 10;
const MAX_DRIVES = 40;
const MAX_DEMO_DRIVES = 3;
const SAVE_DRIVE = 60000; // So oft wird die laufende Fahrt gesichert, falls die App beendet wird
const SHOW_RESULT = 20000; // So lange steht ein fertiger Lauf mindestens groß da
const WEATHER_PAUSE = 5 * 60000; // Abstand zwischen zwei Versuchen
const WEATHER_DAYS = 3 * 86400000;
const LOAD_FRESH = 3 * 3600000; // so lange gilt die letzte Beladung für neue Läufe

const PHASES = {
  OFF: ['Messung ist aus', 'iPhone fixieren und nach dem Start nicht mehr bewegen'],
  NO_GPS: ['Warte auf GPS', 'Freie Sicht zum Himmel erforderlich'],
  WAIT_STOP: ['Anhalten', 'Zeiten ab 0 erfordern Stillstand'],
  SETTLING: ['Im Stillstand warten', 'iPhone nicht bewegen, Sensor wird initialisiert'],
  READY: ['Bereit', 'iPhone nicht bewegen, Zeitmessung startet beim Anfahren'],
  RUNNING: ['Messung läuft', 'Endet beim Loslassen des Gaspedals'],
};

/** Misst die RaceBox auch die Beschleunigung, muss sie still liegen und nicht das Handy. */
const onBox = (hint) => hint.replace('iPhone', 'RaceBox');

/** Während der Fahrt ist die App bereit, wenn das Ziel nicht im Stand beginnt. */
function phaseTexts(phase, main, weak, timing, boxed) {
  const rolling = (phase === 'WAIT_STOP' || phase === 'READY') && main.from > 0;
  const early = phase === 'RUNNING' && !timing && main.from > 0; // Losgefahren, die Zeit für das Ziel beginnt erst
  const [title, hint] = PHASES[phase];
  const detail = boxed ? onBox(hint) : hint;
  const poor = weak && phase !== 'OFF';
  const words = {
    canGo: rolling || phase === 'READY' || phase === 'RUNNING',
    title: t(rolling ? 'Bereit' : title),
    detail: poor ? t('GPS-Genauigkeit unzureichend, Messung wird nicht gewertet') : !rolling && !early ? t(detail) : main.brakes
      ? t('Über {x} {u} beschleunigen, dann bremsen', { x: shown(main.from) })
      : t(early ? 'Die Zeit beginnt bei {x} {u}' : 'Knapp unter {x} {u} beginnen, dann beschleunigen', { x: shown(main.from) }),
  };
  // Im Auto und auf der Uhr ist nur Platz für kurze Hinweise
  const brief = poor ? 'GPS zu ungenau, keine Wertung' : rolling ? null : phase === 'READY' ? 'Zeitmessung startet beim Anfahren' : phase === 'SETTLING' ? (boxed ? 'RaceBox nicht bewegen' : 'iPhone nicht bewegen') : null;
  return { ...words, brief: brief ? t(brief) : words.detail };
}

/** Fahrwerte für Auto und Uhr, leer im Stand oder solange die Richtung nicht bekannt ist. */
const gLine = ({ aligned, kmh, forward, right }) => (aligned && kmh > 3 ? t('Längs {x} g, quer {y} g', { x: gText(forward), y: gText(right) }) : '');

/** Für Widget und Uhr steht der zweite Wert mit in der Beschriftung. */
const withSide = ({ side, ...card }) => (side ? { ...card, label: `${card.label}, ${side.join(' ')}` } : card);

const freshLoad = (last) => (last && Date.now() - last.time < LOAD_FRESH ? last.load : undefined);

/** Demos verdrängen keine echten Läufe, Favoriten und benannte Fahrten bleiben immer. */
function keep(list, most = MAX_RUNS, mostDemos = MAX_DEMOS) {
  let real = 0;
  let demos = 0;
  return list.filter((r) => r.fav || r.name || (r.demo ? ++demos <= mostDemos : ++real <= most));
}

/** Fahrzeugdaten, die gerade angezeigt werden. Die Demo zeigt sie auch ohne Adapter. */
function shownValues(cfg, isDemo) {
  if (isDemo) return cfg.measured;
  const known = cfg.devices.obd ? fitting(cfg.devices.obd, activeCar(cfg)) : [];
  return cfg.measured.filter((key) => known.includes(key));
}

/** Was der Adapter abfragt: das Angehakte, beim Messen auf Wunsch alles für die Motoranalyse. Der Gang entsteht aus Drehzahl und Tempo. */
const askedValues = (cfg, measuring, teaching) => {
  const shownOnes = shownValues(cfg, false);
  if (teaching) return ['pedal', 'rpm'];
  const known = cfg.devices.obd ? fitting(cfg.devices.obd, activeCar(cfg)) : [];
  const inCar = cfg.carLive ? carObd(cfg.carValues).filter((key) => known.includes(key)) : [];
  const extra = [...inCar, ...(measuring && cfg.recordAll ? ANALYSIS : []), ...(shownOnes.includes('gear') || inCar.includes('gear') ? ['rpm', 'car'] : []), ...(cfg.obdSpeed ? ['car'] : []), ...(cfg.shiftOn ? ['rpm', 'car', 'pedal'] : []),
    ...(taughtNow(cfg) || pedalKnown(pedalRange(cfg, { car: activeCar(cfg), guest: cfg.guest })) ? [] : ['pedal'])];
  return [...new Set([...shownOnes, ...extra])];
};

function Main() {
  const { C } = useTheme();
  const jump = useRef(null); // wechselt den Reiter
  const [phase, setPhase] = useState('OFF');
  const [speed, setSpeed] = useState(0);
  const [runs, setRuns] = useState([]);
  const [opened, setOpened] = useState(null); // Lauf, dessen Einzelheiten offen sind
  const [draft, setDraft] = useState(null); // Eingaben für einen eigenen Abschnitt
  const [map, setMap] = useState(null); // Fahrt, die gerade groß auf der Karte steht, siehe ReplayMap
  const [openedDrive, setOpenedDrive] = useState(null);
  const [picker, setPicker] = useState(null); // Auswahl aus der Autoliste
  const [form, setForm] = useState(null); // Eingaben für ein Auto
  const [loadForm, setLoadForm] = useState(null); // Beladung eines Laufs, mit dessen time
  const [result, setResult] = useState(null); // Lauf, der im Auto stehen bleibt
  const [weak, setWeak] = useState(false); // GPS so ungenau, dass eine Fahrt nicht zählt
  const [boxed, setBoxed] = useState(false); // Die RaceBox misst gerade auch die Beschleunigung
  const boxedNow = useRef(false);
  const [status, setStatus] = useState({}); // je Platz (gps, obd), was das Gerät gerade macht
  const [device, setDevice] = useState(null); // 'gps' oder 'obd', solange das Blatt des Geräts offen ist
  const [teach, setTeach] = useState(false); // Gaspedal anlernen
  const [search, setSearch] = useState(null); // 'gps' oder 'obd', solange nach einem Gerät gesucht wird
  const [options, setOptions] = useState(null); // lange Auswahl als Blatt: { title, options }
  setLongList(setOptions);
  const [setup, setSetup] = useState(false); // Einstellungen offen
  const [view, setView] = useState('run'); // Ansicht der Seite „Analyse“: 'run', 'compare' oder 'tools'
  const [pair, setPair] = useState([null, null]); // gewählte Läufe im Vergleich
  const [tool, setTool] = useState(null); // offenes Werkzeug: 'level', 'power' oder 'codes'
  const [guide, setGuide] = useState(null); // offenes Tutorial: start oder pro
  const firstTime = useRef(false); // Diese Sitzung ist die erste nach dem Laden der App
  const [config, setConfig] = useState(null); // offenes Blatt der Konfiguration: 'goal', 'start', 'carplay', 'look', 'language', 'values', 'tiles' oder 'news'
  const [demoMax, setDemoMax] = useState(NO_MAX); // Höchstwerte der laufenden Demo, die echten bleiben unberührt
  const [engineOfRun, setEngine] = useState(null); // gewählter Lauf der Seite „Analyse“
  const [finished, setFinished] = useState(null); // Lauf, der gerade fertig wurde und groß in der Hauptkarte steht
  const [near, setNear] = useState(null); // wo das Auto vom gemerkten Startpunkt aus ist, siehe startpunkt.js
  const caller = useRef(new SpotCaller());
  const [timing, setTiming] = useState(false); // Die Uhr läuft, auch bei Zeiten aus der Fahrt
  const [shiftPreview, setShiftPreview] = useState(0); // dasselbe für die Schaltempfehlung
  const [preview, setPreview] = useState(0); // Zeitpunkt, seit dem eine Messanzeige zur Probe läuft
  const [snapshot, setSnapshot] = useState(null); // Live-Werte für das Auto
  const { pro, known: proKnown } = usePro();
  const [paywall, setPaywall] = useState(false); // Blatt „Nullhundert PRO“ offen
  const [sharing, setSharing] = useState(null); // { time, drive } oder { pair: true }, solange das Blatt „Teilen“ offen ist
  const [stored, setSettings] = useState({
    splits: DEFAULT_SPLITS, main: makeSplit(0, 100), range: null, voice: true, idleMinutes: 10, carLive: true, carLogo: 'dark', carValues: USUAL, // unter der großen Zahl in CarPlay, siehe autowerte.js
    stay: true /* mit CarPlay nach dem Verlassen startklar */, language: 'auto', unit: 'kmh', exactSpeed: false, power: 'PS', rollout: false,
    cars: [], car: null, // Garage und Nummer des ausgewählten Autos, null = Gast
    guest: null, // seit wann der aktuelle Gast fährt
    spot: null, // gemerkter Startpunkt, siehe startpunkt.js
    lastLoad: null, // { load, time }
    devices: {}, // { gps: { id, name, kind }, obd: { id, name, offers } }
    measured: DEFAULT_VALUES, recordAll: true, // Kacheln beim Messen, und ob die übrigen Werte mitgeschrieben werden
    obdValues: SEEN_VALUES, seenForces: Object.keys(SEEN), // was nach der Fahrt zu sehen ist
    obdSpeed: false, // Tempo vom OBD-Adapter statt vom Handy-GPS
    droveAt: 0, // wann das Auto zuletzt fuhr, für „Live“. -1 = schon zurückgesetzt
    netTorque: false, // vor 1.27: Reibung vom gemeldeten Drehmoment abziehen. Zählt nur noch für alte Höchstwerte.
    grossCurve: false, // Leistungskurve samt der Reibung im Motor
    shiftOn: false, shiftTone: true, shiftKind: 'arrow', shifts: {}, // Schaltempfehlung, je Profil: { time, rows: [{ gear, rpm, kmh }] }
    axes: {}, // Kalibrierung je Sensor, siehe LiveTracker
    learned: {}, // je Profil gelernt: { gears: [[Verhältnis, Anzahl]], speed: { factor, delay } }
    forces: ['speed', 'way', 'gas', 'slope'], // Fahrwerte beim Messen und auf „Live“, aus LIVE
    smart: false, // Auf „Messen“ bestimmt das Ziel, welche Fahrwerte zu sehen sind, siehe liveChoice
    demo: { kind: 'launch', gps: null, obd: true }, // zuletzt gewählte Demo, siehe startDemo
    looks: 5, // Stand der Voreinstellungen für die Optik, siehe Laden
    hidden: [], // ausgeblendete Kacheln
    order: {}, // Reihenfolge der Kacheln je Seite, siehe tilesOf
    statusTurns: true, // Status zeigt nacheinander Bezeichnung und Werte
    statusLook: 'one', // Aussehen des Status, siehe STATUS_LOOKS
    launch: 'normal', // Empfindlichkeit beim Anfahren, siehe LAUNCH
    design: 'auto', // hell, dunkel oder wie das iPhone
    symbols: true, // Auswahl oben nur als Symbol statt mit Text
    switcher: 'gray', // Farbe der Umschalter, siehe SWITCHERS
    swapped: false, // Variante 2: Hintergrund und Kacheln getauscht
    ground: '', // Hintergrund aus GROUNDS, leer = Standard
    clearTop: true, // Beim Rollen scheint der Inhalt hinter Titel und Knöpfen durch
    groundWhole: false, // färbt die ganze Seite statt nur den Kopf
    signal: 'glow', // Anzeige auf jeder Seite, solange gemessen wird
    maxima: {}, // Höchstwerte je Profil
    drives: [], // Eckdaten der Fahrten, neueste zuerst
  });
  // Was ohne Pro gilt. Gespeichert wird immer die eigene Wahl.
  const settings = useMemo(() => (pro ? stored : withoutPro(stored)), [pro, stored]);
  const locales = useLocales();
  // Vor allen Texten dieses Durchlaufs
  setLanguage(settings.language, locales[0]?.languageCode);
  setUnit(settings.unit);
  setPower(settings.power);
  setExact(settings.exactSpeed);
  usePower();
  const [tab, setTab] = useState('measure');
  const [inFront, setInFront] = useState(true);
  const [loaded, setLoaded] = useState(false);

  // Messung und Sensoren laufen außerhalb von React und brauchen immer den neuesten Stand.
  const now = useRef({});
  now.current = { settings, runs };
  const demo = useRef(false);
  const release = useRef(null);
  const lastUse = useRef(0);
  const shownSince = useRef(0);
  const startedAt = useRef(0); // Beginn der Messung, für das letzte Ergebnis im Auto
  const course = useRef([]); // Tempo seit Beginn des Laufs, für die Kurve im Auto
  const tracker = useMemo(() => new LiveTracker(), []);
  tracker.onSaved = (axes) => setSettings((s) => ({ ...s, axes }));
  // Strecke und Höhenprofil seit dem Zurücksetzen. Die Demo hat eine eigene.
  const trips = useMemo(() => ({ own: new Trip(), demo: new Trip() }), []);
  const trip = () => (demo.current ? trips.demo : trips.own);
  // Karte der G-Kräfte: Gezeichnet wird wie bei den Höchstwerten beim Messen und auf „Live“
  const maps = useMemo(() => ({ own: new GMaps(), demo: new GMap() }), []);
  tracker.shownMap = () => (demo.current ? maps.demo : maps.own.of(ownerOf({ car: activeCar(now.current.settings), guest: now.current.settings.guest })));
  tracker.map = () => (measurer.phase !== 'OFF' || liveNow.current ? tracker.shownMap() : null);
  const saveMap = () => maps.own.save(now.current.settings.cars.map((c) => c.id));
  const watch = useMemo(() => new Stopwatch(), []);
  const hill = useMemo(() => new Hill(), []); // Steigung
  const effort = useMemo(() => new Effort(), []); // geschätzte Leistung
  /** Bei jedem fünften Wert des Sensors, also etwa 20-mal pro Sekunde */
  const checkEffort = (at) => {
    const { settings: cfg } = now.current;
    const car = activeCar(cfg);
    effort.update(at, tracker.current(), demo.current && !(car && current(car).kg) ? { kg: 1640, fuel: 'B', mod: null } : car, freshLoad(cfg.lastLoad), at - log.at.rpm < 1 ? log.now.rpm : undefined);
  };
  const log = useMemo(() => new ObdLog(), []); // Fahrzeugdaten
  const obdPace = useMemo(() => new ObdPace(), []);
  const teacher = useMemo(() => new PedalTeacher(), []);
  const teaching = useRef(false); // Das Blatt zum Anlernen des Gaspedals ist offen
  const box = useRef(new GearBox());
  const carSpeed = useRef(new CarSpeed());
  /** Ob es Zeit zum Hochschalten ist, siehe schalten.js. */
  const advice = () => {
    const { settings: cfg } = now.current;
    const { t: at } = tracker.last ?? {};
    if (!cfg.shiftOn || !(at - log.at.rpm < 1)) return null;
    const { kmh, forward } = tracker.current();
    const taught = cfg.learned[learnedKey()]?.taught;
    const pedal = at - log.at.pedal < 1 ? log.now.pedal : undefined;
    return shiftAdvice(cfg.shifts[learnedKey()]?.rows, { kmh, forward, gear: box.current.gear, pedal: taught && pedal !== undefined ? pedalShare(taught, pedal) : pedal });
  };
  const tone = useMemo(() => new ShiftTone(beep), []);
  /** Etwa 20-mal pro Sekunde, auch bei gesperrtem Handy */
  const checkShift = () => {
    const { shiftOn, shiftTone } = now.current.settings;
    if (shiftOn && shiftTone) tone.update(advice());
  };
  /** Strecke im Messbereich. Nach dem Ziel gilt die genaue aus dem fertigen Lauf. */
  const covered = () => {
    const { settings: cfg, runs: all } = now.current;
    const run = all[0];
    const done = !watch.active && watch.meters !== null && run?.time > startedAt.current && headline(run, cfg).key === cfg.main.key;
    return (done && (cfg.main.meters ?? wayOf(run, cfg.main, cfg))) || watch.meters;
  };
  /** Alles, was die Seite „Messen“ laufend neu liest. */
  const live = useMemo(() => ({ current: () => ({
    ...tracker.current(), shift: advice(), trip: trip().view(), seconds: watch.seconds, meters: watch.meters, covered: covered(), zone: watch.zone, measuring: measurer.phase !== 'OFF', hill: hill.view(), effort: { now: effort.now, peak: effort.peak }, obd: { ...log.view(log.active ? shownValues(now.current.settings, demo.current) : [], tracker.last?.t ?? 0), taught: now.current.settings.learned[learnedKey()]?.taught },
  }) }), []);

  /** Gemessene Abtastrate des GPS, für die Fahrtdetails */
  const gpsRateNow = () => {
    const rate = tracker.current().status.rate;
    return rate ? Math.round(rate * 10) / 10 : undefined;
  };

  /** Ein neuer Lauf beginnt: altes Ergebnis weg, Spitzenwerte von vorn. */
  function fresh() {
    setResult(null);
    setFinished(null);
    tracker.resetPeaks();
    effort.peak = 0;
    log.resetPeaks();
    course.current = [];
  }

  const measurer = useMemo(() => new Measurer(
    () => measured(now.current.settings.splits),
    (next) => {
      setPhase(next);
      if (next === 'RUNNING') {
        fresh();
        tracker.launch(measurer.start);
      }
    },
    ({ begin, ...r }, recording) => {
      lastUse.current = Date.now();
      shownSince.current = Date.now();
      const { lastLoad } = now.current.settings;
      const run = {
        ...r, ...pathOf(recording, begin, r.curve.length), time: Date.now(), demo: demo.current, car: stamp(activeCar(now.current.settings)), guest: now.current.settings.guest ?? undefined, road: roadOf(recording, Object.keys(r.timings).some((key) => parseSplit(key).brakes)),
        load: freshLoad(lastLoad), obd: log.during(begin, (r.curve.length - 1) * CURVE_STEP), gps: recording.fixes[recording.fixes.length - 1]?.source, boxed: boxedNow.current || undefined, gpsRate: gpsRateNow(), sats: tracker.current().status.satellites || undefined,
        // Drehmoment schon ohne die Reibung im Motor
        net: !!activeCar(now.current.settings)?.ccm || (!demo.current && now.current.settings.devices.obd?.net) || undefined,
        ...sidesOf(recording.fixes), forces: forcesOf(recording.samples, tracker.axes, begin, begin + (r.curve.length - 1) * CURVE_STEP) ?? undefined,
      };
      const all = [run, ...now.current.runs];
      now.current.runs = keep(all);
      all.filter((r) => !now.current.runs.includes(r)).forEach(removeRaw);
      setRuns(now.current.runs);
      setResult(run);
      // Eine Bremsung direkt danach verdrängt die Zeit für das Ziel nicht
      setFinished((old) => (old && Date.now() - old.time < SHOW_RESULT && headline(old, now.current.settings).key === now.current.settings.main.key
        && headline(run, now.current.settings).key !== now.current.settings.main.key ? old : run));
      saveMax((max) => merge(max, peaks([run])));
      saveRaw(run, recording).catch((e) => console.warn('Rohdaten nicht gespeichert', e));
      if (now.current.settings.voice) announce(spoken(run, now.current.runs, now.current.settings));
    },
    () => LAUNCH[now.current.settings.launch],
  ), []);

  /** Höchstwerte des gewählten Profils. Solange es keine gibt, gelten die aus seinen Läufen. */
  const maxOf = (cfg, all) => splitMax(cfg.maxima[ownerOf({ car: activeCar(cfg), guest: cfg.guest })] ?? { ...NO_MAX, ...peaks(runsOf(all, cfg).filter((r) => !r.demo)) }, activeCar(cfg)?.ccm, cfg.netTorque || !!cfg.devices.obd?.net);
  const saveMax = (update) => {
    if (demo.current) return setDemoMax(update);
    const old = maxOf(now.current.settings, now.current.runs);
    const next = update(old);
    if (next === old) return undefined;
    const put = (s) => ({ ...s, maxima: { ...s.maxima, [ownerOf({ car: activeCar(s), guest: s.guest })]: next } });
    now.current.settings = put(now.current.settings); // für den nächsten Wert noch vor dem Neuzeichnen
    return setSettings(put);
  };
  const lastFix = useRef(null);
  const drove = useRef(0); // So oft wird die Zeit der letzten Fahrt höchstens gesichert
  /** Setzt „Live“ auf null: Strecke, G-Kräfte und Höchstwerte */
  function clearLive() {
    log.resetPeaks();
    tracker.resetPeaks();
    effort.peak = 0;
    trips.own.reset();
    trips.own.save();
    tracker.shownMap().reset();
    saveMap();
    saveMax(() => ({ ...NO_MAX }));
  }
  /** Nach einer Pause gehören die Werte auf „Live“ zur vorigen Fahrt und fallen weg. Fahrten und Bestwerte bleiben. */
  function freshLive() {
    const { droveAt } = now.current.settings;
    if (demo.current || droveAt === -1 || Date.now() - droveAt < PAUSE) return;
    setSettings((s) => ({ ...s, droveAt: -1 }));
    now.current.settings = { ...now.current.settings, droveAt: -1 };
    clearLive();
  }
  const noteDriving = (fix) => {
    if (demo.current || fix.guess || fix.speed < 2.5 || Date.now() - drove.current < 30000) return;
    drove.current = Date.now();
    now.current.settings = { ...now.current.settings, droveAt: drove.current };
    setSettings((s) => ({ ...s, droveAt: drove.current }));
  };
  const watchMax = (fix) => {
    noteDriving(fix);
    const before = lastFix.current;
    lastFix.current = fix;
    saveMax((max) => raiseObd(raise(max, before, fix), log.max, log.min, log.gross));
  };

  /** Gelerntes über das Auto: Gänge und wie genau sein Tempo ist. Die Demo hat ihr eigenes Auto. */
  const learnedKey = () => (demo.current ? 'demo' : ownerOf({ car: activeCar(now.current.settings), guest: now.current.settings.guest }));
  function recall() {
    const known = now.current.settings.learned[learnedKey()];
    box.current = new GearBox(known?.gears);
    carSpeed.current = new CarSpeed(known?.speed);
    log.pedal = known?.pedal ?? null;
  }
  function remember() {
    const key = learnedKey();
    const gears = box.current.table;
    const { pedal } = log;
    if (gears.length || pedal) setSettings((s) => ({ ...s, learned: { ...s.learned, [key]: { ...s.learned[key], gears, speed: carSpeed.current.known, ...(pedal && { pedal }) } } }));
    const pace = radio?.pace();
    if (pace) setSettings((s) => (s.devices.obd ? { ...s, devices: { ...s.devices, obd: { ...s.devices.obd, pace } } } : s));
  }
  /** Ergänzt den Gang und merkt sich die Werte. Liefert das Tempo als Messwert, wenn es vom Adapter kommen soll. */
  function takeObd(t, raw) {
    // Ohne die eigene Reibung des Motors. Manche Autos nennen das Drehmoment schon so.
    const { net: values, gross } = bothWays(raw, activeCar(now.current.settings)?.ccm, raw.rpm ?? log.now.rpm, !demo.current && !!now.current.settings.devices.obd?.net);
    const gear = values.rpm !== undefined && values.car !== undefined ? box.current.add(t, values.rpm, values.car) : undefined;
    // Nennt das Auto den Gang selbst, gilt seine Angabe
    const all = gear === undefined || values.gear !== undefined ? values : { ...values, gear };
    log.add(t, all, gross);
    const fix = values.car === undefined ? null : carSpeed.current.onObd(t, values.car);
    return { all, gross, fix: now.current.settings.obdSpeed ? fix : null };
  }
  const takeFix = (fix) => {
    const mixed = carSpeed.current.onFix(fix);
    return now.current.settings.obdSpeed ? mixed : fix;
  };

  const recorder = useRef(null); // Aufzeichnung der ganzen Fahrt
  const savedDrive = useRef(0);
  function saveDrive() {
    const info = recorder.current?.summary();
    savedDrive.current = Date.now();
    if (!info) return;
    trips.own.save();
    saveMap();
    recorder.current.save().catch((e) => console.warn('Fahrt nicht gespeichert', e));
    const { settings: cfg } = now.current;
    const drive = { ...info, demo: demo.current, car: stamp(activeCar(cfg)), guest: cfg.guest ?? undefined };
    setSettings((s) => {
      const all = [drive, ...s.drives.filter((d) => d.time !== drive.time)];
      const drives = keep(all, MAX_DRIVES, MAX_DEMO_DRIVES);
      all.filter((d) => !drives.includes(d)).forEach((d) => dropPoints(d.time));
      return { ...s, drives };
    });
  }

  /** Wie weit es noch bis zum gemerkten Startpunkt ist, mit Ansage beim Näherkommen. */
  function watchSpot(fix) {
    const { spot, voice } = now.current.settings;
    if (!spot || measurer.phase === 'RUNNING' || watch.active) return;
    const next = approach(spot, fix);
    if (!next) return;
    setNear((old) => (old && approachText(old, spot.rolling) === approachText(next, spot.rolling) ? old : next));
    let words = caller.current.next(next, spot.rolling);
    if (!words) return;
    // Beim ersten Mal auch, was dort zuletzt gemessen wurde
    const before = next.state === 'here' || caller.current.told ? null : now.current.runs.find((r) => r.time === spot.time);
    if (before) words += `. ${t('Zuletzt hier: {x}', { x: spokenResult(before, now.current.settings) })}`;
    caller.current.told = true;
    if (voice) announce(words);
  }

  const target = useMemo(() => {
    let count = 0;
    return {
      isRunning: () => measurer.phase === 'RUNNING',
      onSensor(on) {
        boxedNow.current = on;
        setBoxed(on);
        tracker.moved(on);
        if (measurer.phase !== 'OFF') measurer.begin();
      },
      onImu(sample) {
        tracker.onImu(sample);
        measurer.onImu(sample);
        const was = watch.active;
        const { main: goal, rollout } = now.current.settings;
        watch.update(sample.t, tracker.speed * 3.6, measurer.phase === 'RUNNING' ? measurer.start : null, goal, rollout);
        if (watch.active !== was) {
          if (watch.active) hill.enter(); else hill.leave(watch.seconds !== null);
          setTiming(watch.active);
          if (watch.active && measurer.phase !== 'RUNNING') fresh();
        }
        // Auch ohne GPS regelmäßig prüfen, etwa in der Garage
        if (++count % 1000 === 0) checkIdle();
        if (count % 5 === 0) {
          checkShift();
          checkEffort(sample.t);
        }
        if (count % 100 === 0 && !tracker.current().gps) {
          setWeak(false);
          setSnapshot((old) => (old?.gps ? tracker.current() : old)); // sonst bliebe in CarPlay die letzte Geschwindigkeit stehen
        }
      },
      onWeak: (fix) => tracker.note(fix, Date.now()),
      onAir(air) {
        measurer.onAir(air);
        trip().onAir(air);
        hill.onAir(air);
        recorder.current?.onAir(air);
      },
      onObd(t, values) {
        if (demo.current) obdPace.add(Date.now() / 1000, values);
        const { all, gross, fix } = takeObd(t, values);
        recorder.current?.onObd(all, shownValues(now.current.settings, demo.current), gross);
        if (fix) measurer.onFix(fix);
      },
      onFix(raw) {
        if (raw.between) {
          tracker.quick(raw);
          watchSpot(raw);
          return measurer.onFix(raw);
        }
        const fix = takeFix(raw);
        tracker.onFix(fix);
        watchSpot(fix);
        trip().onFix(fix);
        hill.onFix(fix);
        watchMax(fix);
        recorder.current?.onFix(fix);
        if (Date.now() - savedDrive.current > SAVE_DRIVE) saveDrive();
        // War es im Lauf einmal zu ungenau, bleibt der Hinweis bis zum Ende stehen
        setWeak((old) => (measurer.phase === 'RUNNING' && old) || fix.accuracy > gpsLimits(fix.source)[1]);
        if (fix.speed > 2) lastUse.current = Date.now();
        measurer.onFix(fix);
        if (measurer.phase === 'RUNNING' || watch.active) course.current.push(fix.speed * 3.6);
        setSpeed(shown(fix.speed * 3.6));
        if (now.current.settings.carLive) {
          setSnapshot(tracker.current());
          // Ein Ergebnis bleibt eine Weile stehen und danach, solange das Auto steht. Die Zeit steht dann noch klein dabei.
          if (Date.now() - shownSince.current > SHOW_RESULT && fix.speed > 1) setResult(null);
        }
        return undefined;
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
    trips.own.load();
    maps.own.load();
    (async () => {
      try {
        const stored = await AsyncStorage.getItem('nullhundert');
        if (!stored) {
          firstTime.current = true;
          setGuide('start');
        }
        const saved = JSON.parse(stored ?? '{}');
        const fresh = !(saved.looks >= 2); // Vor 1.28.2 waren andere Werte voreingestellt und standen auch ohne eigene Wahl im Speicher
        // Seit 1.28.4 lassen sich die Messwerte ordnen, vorher galt die Reihenfolge ab Werk
        const sorted = (list, known) => (saved.looks >= 4 ? list.filter((key) => known[key]) : oldOrder(list, Object.keys(known)));
        // Seit dem 2.1.2027 teilen sich Beschleunigung und Verzögerung eine Kachel. Strecke und Steigung kamen dazu, quer ist ab Werk aus. Wer alles gewählt hatte, also nichts geändert, bekommt die neue Auswahl.
        const merged = (list) => [...new Set(list.map((key) => (key === 'brake' ? 'gas' : key)))];
        tracker.saved = saved.axes ?? {};
        if (Array.isArray(saved.runs)) setRuns((list) => [...list, ...saved.runs]);
        setSettings((s) => ({
          looks: s.looks, proGuide: saved.proGuide, demo: saved.demo ?? s.demo,
          // Seit 1.16 gibt es Strecken als Ziel. Wer vorher eigene Abschnitte hatte, bekommt sie einmal dazu.
          splits: Array.isArray(saved.splits) && saved.splits.length ? sortSplits([...saved.splits.map(parseSplit), ...(saved.distances ? [] : DEFAULT_DISTANCES), ...(fresh ? NEW_SPLITS : [])]) : s.splits,
          main: saved.main ? parseSplit(saved.main) : s.main,
          range: saved.range ? parseSplit(saved.range) : s.range,
          voice: saved.voice ?? s.voice,
          idleMinutes: saved.idleMinutes ?? s.idleMinutes,
          // Bis 1.28.2 konnte beides ohne eigene Wahl aus sein, darum einmal alles an
          carLive: saved.looks >= 3 ? saved.carLive ?? s.carLive : s.carLive, carValues: validCar(saved.carValues), carLogo: saved.carLogo === 'light' ? 'light' : 'dark',
          stay: saved.looks >= 3 ? saved.stay ?? s.stay : s.stay,
          language: saved.language ?? s.language,
          unit: saved.unit ?? s.unit, exactSpeed: saved.exactSpeed === true, power: saved.power === 'kW' ? 'kW' : 'PS',
          rollout: saved.rollout ?? s.rollout,
          cars: Array.isArray(saved.cars) ? saved.cars : s.cars,
          car: saved.car ?? s.car,
          guest: saved.guest ?? s.guest,
          lastLoad: saved.lastLoad ?? s.lastLoad,
          devices: saved.devices ?? s.devices,
          obdSpeed: saved.obdSpeed ?? s.obdSpeed,
          netTorque: saved.netTorque === true, droveAt: saved.droveAt ?? 0, grossCurve: saved.grossCurve === true, shiftOn: saved.shiftOn === true, shiftTone: saved.shiftTone !== false, spot: saved.spot ?? null, shiftKind: saved.shiftKind ?? s.shiftKind,
          axes: saved.axes ?? s.axes, 
          // Bis 1.28.2 zählte die App mit schnellen Adaptern Gänge doppelt, darum lernt sie sie einmal neu
          learned: saved.looks >= 3 ? saved.learned ?? s.learned : Object.fromEntries(Object.entries(saved.learned ?? {}).map(([key, x]) => [key, { ...x, gears: [] }])),
          shifts: saved.looks >= 3 ? saved.shifts ?? s.shifts : s.shifts,
          obdValues: Array.isArray(saved.obdValues) ? sorted(saved.obdValues, VALUES) : s.obdValues,
          // Bis 1.17 gab es nur eine Auswahl für beides
          measured: Array.isArray(saved.measured ?? saved.obdValues) ? sorted(saved.measured ?? saved.obdValues, VALUES) : s.measured, recordAll: saved.recordAll !== false,
          seenForces: Array.isArray(saved.seenForces ?? saved.forces) ? merged(sorted(saved.seenForces ?? saved.forces, FORCES)) : s.seenForces,
          forces: Array.isArray(saved.forces) ? (saved.looks >= 5 ? saved.forces.filter((key) => LIVE[key]) : Object.keys(FORCES).every((key) => saved.forces.includes(key)) ? s.forces : [...merged(sorted(saved.forces, FORCES)), 'way', 'slope']) : s.forces, smart: saved.smart === true,
          // Den G-Kreis kann man seit 1.12 ausblenden, und so fängt er auch an
          hidden: Array.isArray(saved.hidden) ? oldHidden(saved.hidden, saved.order).filter(isTile) : s.hidden,
          order: saved.order ? newOrder(saved.order) : s.order, statusTurns: saved.statusTurns !== false, statusLook: STATUS_LOOKS.some(([key]) => key === saved.statusLook) && !(fresh && saved.statusLook === 'none') ? saved.statusLook : s.statusLook,
          launch: LAUNCH[saved.launch] ? saved.launch : s.launch,
          design: DESIGNS.some(([key]) => key === saved.design) ? saved.design : s.design,
          switcher: SWITCHERS.some(([key]) => key === saved.switcher) ? saved.switcher : saved.blueSwitch === true ? 'blue' : s.switcher, // blueSwitch gab es bis 1.23
          swapped: saved.swapped === true,
          symbols: fresh || saved.symbols === true,
          ground: GROUNDS.some(([key]) => key === saved.ground) ? saved.ground : s.ground,
          groundWhole: saved.groundWhole === true, clearTop: fresh || saved.clearTop === true,
          // Bis 1.11 war „Pulsierende Linie“ die Voreinstellung und stand auch ohne eigene Wahl im Speicher
          signal: SIGNALS.some(([key]) => key === saved.signal) && !(saved.signal === 'line' && !saved.design) ? saved.signal : s.signal,
          maxima: saved.maxima ?? s.maxima,
          drives: Array.isArray(saved.drives) ? saved.drives : s.drives,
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
      ...stored, distances: true, splits: stored.splits.map((s) => s.key), main: stored.main.key, range: stored.range?.key ?? null, runs,
    };
    AsyncStorage.setItem('nullhundert', JSON.stringify(data))
      .catch(() => Alert.alert(t('Speichern fehlgeschlagen'), t('Die letzte Fahrt geht beim Beenden der App möglicherweise verloren.')));
  }, [runs, stored, loaded]);

  // Wetter zu neuen Läufen nachladen. Ohne Netz klappt es beim nächsten Öffnen der App.
  const weatherTries = useRef(new Map());
  useEffect(() => {
    if (!loaded) return;
    for (const run of runs) {
      const { place } = run.road ?? {};
      const age = Date.now() - run.time;
      if (!place || age > WEATHER_DAYS || Date.now() - (weatherTries.current.get(run.time) ?? 0) < WEATHER_PAUSE) continue;
      weatherTries.current.set(run.time, Date.now());
      loadWeather(place, run.time).then((weather) => {
        // Der Ort wird danach nicht mehr gebraucht
        setRuns((all) => all.map((r) => (r.time === run.time ? { ...r, weather, road: { ...r.road, place: null } } : r)));
      }).catch(() => {});
    }
  }, [runs, inFront, loaded]);

  useEffect(() => {
    const sub = AppState.addEventListener('change', (state) => setInFront(state !== 'background'));
    return () => sub.remove();
  }, []);

  const radio = useMemo(() => (hasRadio ? new Devices({
    onFix: deviceFix,
    onImu: deviceForce,
    onValues(values) {
      const at = Date.now() / 1000;
      if (teaching.current && measurer.phase === 'OFF') return teacher.add(at, values);
      obdPace.add(at, values);
      return deviceValues(values);
    },
    // Läuft eine Messung, etwa in CarPlay gestartet, geht sie vor
    wanted: () => askedValues(now.current.settings, measurer.phase !== 'OFF', teaching.current && measurer.phase === 'OFF'),
    onStatus(slot, next) {
      setStatus((old) => {
        if (slot !== 'obd') return { ...old, [slot]: next };
        // lost = seit wann das Auto nicht mehr antwortet
        const lost = !next || next.state === 'on' ? 0 : old.obd?.state === 'on' ? Date.now() : old.lost;
        return { ...old, obd: next, lost };
      });
      const { obd } = now.current.settings.devices;
      if (next?.offers && obd) setSettings((s) => ({ ...s, devices: { ...s.devices, obd: { ...obd, offers: next.offers, net: next.net || undefined, codes: next.codes ?? undefined, codesAt: next.codes ? Date.now() : undefined, pending: undefined, permanent: undefined } } }));
    },
  }) : null), []);
  useEffect(() => {
    if (!loaded) return;
    setDesign(settings.design);
    setFlat(settings.swapped, settings.ground, settings.switcher, settings.groundWhole, settings.clearTop);
  }, [loaded, settings.design, settings.swapped, settings.ground, settings.switcher, settings.groundWhole, settings.clearTop]);

  const { devices } = settings;

  const { main, splits } = settings;
  const running = phase === 'RUNNING' || timing;
  const off = phase === 'OFF';
  const onDevice = off ? !!status.gps?.force : boxed;
  const texts = phaseTexts(timing ? 'RUNNING' : phase, main, weak, timing, onDevice);
  const { spot } = settings;
  // Am Startpunkt und startbereit zählt wieder der normale Hinweis
  const nearText = spot && near && !off && !running && !(near.state === 'here' && phase === 'READY') ? approachText(near, spot.rolling) : '';

  useEffect(() => {
    if (!preview) return undefined;
    const id = setTimeout(() => setPreview(0), PREVIEW);
    return () => clearTimeout(id);
  }, [preview]);

  // Ein fertiger Lauf bleibt groß stehen, bis die App für den nächsten bereit ist
  useEffect(() => {
    if (!finished || running || !(off || texts.canGo)) return undefined;
    const id = setTimeout(() => setFinished(null), Math.max(0, finished.time + SHOW_RESULT - Date.now()));
    return () => clearTimeout(id);
  }, [finished, running, off, texts.canGo]);

  // Startklar bleiben: Ist CarPlay verbunden oder die App auf der Uhr offen, hält eine sparsame Ortung die App nach dem Verlassen oder Sperren wach. Sonst läuft nichts weiter.
  const [ready, setReady] = useState(false);
  const partnerAt = useRef(0); // zuletzt mit dem Auto oder der Uhr verbunden
  useEffect(() => {
    const check = () => {
      if (hasPartner()) partnerAt.current = Date.now();
      const stay = loaded && settings.stay && Date.now() - partnerAt.current < GAP;
      // Einschalten geht nur, solange die App zu sehen ist, und ohne nach dem Standort zu fragen
      if (!stay || ready) return stay ? undefined : setReady(false);
      return (inFront || !off) && getForegroundPermissionsAsync().then((p) => p.granted && setReady(true)).catch(() => {});
    };
    check();
    const id = setInterval(check, 5000);
    return () => clearInterval(id);
  }, [inFront, off, ready, loaded, settings.stay]);
  useEffect(() => setStandby(ready), [ready]);

  // Geräte verbinden, solange die App zu sehen ist, misst oder startklar ist. Sonst bleiben sie für andere Apps frei.
  const needed = loaded && (inFront || !off || ready);
  useEffect(() => radio?.use(needed ? devices : {}), [needed, devices.gps?.id, devices.obd?.id]);

  // Widget und Apple Watch
  const [tick, setTick] = useState(0); // zählt jede Minute hoch, damit Widget und Live-Kachel frisch bleiben
  useEffect(() => {
    if (loaded && inFront) freshLive();
  }, [tick, loaded, inFront, phase]);
  const remote = useRef(null);
  const control = useRef(null);
  const noPro = t('Nullhundert PRO in der iPhone-App freischalten');
  control.current = async (command, index) => {
    if (!pro && !demo.current) return publish(noPro);
    if (command === 'goal' && splits[index]) return change({ main: splits[index] });
    if (command === 'stop' && !off) return stop();
    if (command !== 'start' || !off) return undefined;
    if (inFront || ready) return begin();
    // iOS erlaubt den Start der Ortung nur aus der offenen App
    return publish(t('Nullhundert auf dem iPhone öffnen'));
  };
  const publish = (hint) => remote.current?.publish(withSide(mainCard({ texts: { ...texts, detail: texts.brief }, off, running, finished, runs: runsOf(runs, settings), cfg: settings })), {
    locked: pro || demo.current ? null : noPro, boxed: onDevice, on: !off, until: inFront || (ready && hasPartner()) ? Date.now() + AWAKE : ready ? partnerAt.current + GAP : 0, hint,
    goals: splits.map((x) => x.title), goal: splits.findIndex((x) => x.key === main.key),
    // Was das Widget zeigt, wenn die Messung aus ist, je Ziel
    idle: splits.map((x) => mainCard({ texts: { ...texts, title: t('Messung ist aus') }, off: true, runs: runsOf(runs, settings), cfg: { ...settings, main: x } })).map(({ value, unit, label }) => ({ value: value || '–', unit, label })),
  });
  useEffect(() => {
    remote.current = new Remote((command, index) => control.current(command, index));
    return () => remote.current.close();
  }, []);
  useEffect(() => {
    if (loaded) publish();
  // Das Widget weiß sonst nach einer Weile nicht mehr, dass die App noch wach ist
  }, [tick, loaded, phase, timing, finished, runs, settings, inFront, ready, weak, pro]);
  useEffect(() => {
    if (!loaded || !inFront) return;
    remote.current?.refresh();
    if (off) carplay?.renew();
    setTick((n) => n + 1);
  }, [loaded, inFront]);
  useEffect(() => {
    const id = setInterval(() => setTick((n) => n + 1), 60000);
    return () => clearInterval(id);
  }, []);
  useEffect(() => {
    if (loaded) remote.current?.publishTimes(pro ? lastTimes(runsOf(runs, settings), settings) : { title: 'Nullhundert PRO', date: noPro, rows: [] });
  }, [loaded, runs, settings, pro]);
  /** Status für CarPlay und Apple Watch: 1 = grün, 2 = orange, -1 = rot, 0 = nicht vorhanden. Reihenfolge GPS, Kalibrierung, OBD */
  const dotsNow = useRef(null);
  dotsNow.current = () => {
    const { status: gps, aligned, settling } = tracker.current();
    return [!gps.on ? -1 : gps.good ? 1 : gps.fair ? 2 : -1, aligned ? 1 : settling ? 2 : -1, onObd.on ? (onObd.untaught ? 2 : 1) : onObd.lost && Date.now() - onObd.lost < 600000 ? -1 : 0];
  };
  const dotNames = ['GPS', t('Kalib.'), 'OBD'];
  const maxNow = useRef(null);
  maxNow.current = () => (demo.current ? demoMax : maxOf(settings, runs));
  const nearNow = useRef('');
  nearNow.current = nearText;
  useEffect(() => {
    if (off || (!pro && !demo.current)) return undefined; // Die Demo zeigt auch, was zu Pro gehört
    const id = setInterval(() => {
      const now = tracker.current();
      const { kmh, gps } = now;
      const byWay = settings.main.meters && watch.active;
      remote.current?.live({
        dots: dotsNow.current().join(), dotNames: dotNames.join(), ...wristForces(now, maxNow.current(), gText),
        // Bei einer Strecke als Ziel zählt zuerst der Weg
        speed: byWay ? `${Math.round(watch.meters)}` : gps ? `${shown(kmh)}` : '–', speedUnit: byWay ? 'm' : unitName(), forces: nearNow.current ? nearNow.current : byWay ? `${shown(kmh)} ${unitName()}` : gps ? gLine(now) : '', seconds: watch.seconds === null ? '' : `${decimal(Math.floor(watch.seconds * 10) / 10, 1)} s`,
      });
    }, 250);
    return () => clearInterval(id);
  }, [off, settings.main.key, pro]);

  // Anzeige in CarPlay
  useEffect(() => {
    if (!carplay) return;
    try {
      if (off && ready) return carplay.show({ mode: 'ready', curve: [], fresh: false, goal: 0, active: true, label: main.label, app: settings.carLogo, title: 'Nullhundert', detail: t('Messung starten über CarPlay Widget, iPhone oder Apple Watch App'), short: t('Bereit') });
      if (off || (!pro && !demo.current)) return carplay.hide(); // Die Demo zeigt auch, was zu Pro gehört
      const split = result ? headline(result, settings) : main;
      const { label } = split;
      // Grau der bisher beste Lauf, orange der laufende oder gerade beendete
      const reference = bestRun(main, counted(runsOf(runs, settings)), settings);
      const curve = thin(result?.curve ?? (running ? course.current : reference?.curve ?? []));
      // Bei Zielen aus der Fahrt sieht man sonst nicht, worauf die App wartet
      const state = running && (timing || !main.from) ? t('{x} läuft', { x: main.label }) : texts.canGo && !running ? t('Bereit für {x}', { x: main.label }) : texts.title;
      const last = runs.find((r) => r.time >= startedAt.current);
      const look = { mode: result ? (isBest(result, runs, settings) ? 'best' : 'done') : running ? 'running' : texts.canGo ? 'ready' : 'wait', ...(!result && !running && { dots: dotsNow.current().map((x, i) => [dotNames[i], x]) }), curve, fresh: !!result || running, goal: split.brakes ? split.from : split.to, active: texts.canGo };
      if (result) {
        carplay.show({
          ...look,
          label,
          title: `${headlineValue(result, settings)} ${headlineUnit(result, settings)}`,
          detail: `${label}${headlineSide(result, settings) ? `, ${headlineSide(result, settings).join(' ')}` : ''} · ${texts.canGo && Date.now() - shownSince.current > SHOW_RESULT ? t('Bereit für die nächste Fahrt') : comparison(result, runs, settings)
            ?? (summary(result, settings) || date(result))}`,
          short: `${headlineValue(result, settings)} ${headlineUnit(result, settings)}`,
        });
      } else if (settings.carLive && snapshot?.gps) {
        // Bei einer Strecke als Ziel steht sie groß da, darunter dann die Geschwindigkeit
        const values = carLine(settings.carValues, {
          seconds: timing ? watch.seconds : null, way: !timing ? null : main.meters ? `${shown(snapshot.kmh)} ${unitName()}` : `${Math.round(watch.meters)} m`,
          live: snapshot, grade: hill.view().grade, obd: log.active ? log.view(carObd(settings.carValues), tracker.last?.t ?? 0).now : {},
        });
        carplay.show({
          ...look,
          label,
          title: main.meters && timing ? `${Math.round(watch.meters)} m` : `${shown(snapshot.kmh)} ${unitName()}`,
          // Im Stand zählt der Hinweis, in Fahrt die G-Kräfte. „Anhalten“ wäre dann eine falsche Anweisung.
          detail: [
            nearText || ((texts.canGo || snapshot.kmh <= 3) && state),
            weak ? texts.brief
              : timing ? values || label
              : running && !timing && main.from > 0 ? texts.brief : last && !running && (texts.canGo || snapshot.kmh <= 3) ? t('Zuletzt {x}', { x: `${headlineValue(last, settings)} ${headlineUnit(last, settings)}` })
                : values || texts.brief,
          ].filter(Boolean).join(' · '),
          short: `${shown(snapshot.kmh)}`,
        });
      } else {
        carplay.show({
          ...look,
          label,
          title: running ? `${speed} ${unitName()}` : texts.title,
          detail: running && !weak ? state : nearText || texts.brief,
          short: running ? `${speed}` : texts.canGo ? t('Bereit') : '…',
        });
      }
    } catch (e) {
      console.warn('CarPlay-Anzeige nicht verfügbar', e); // etwa in den Einstellungen abgeschaltet
    }
  }, [tick, phase, timing, speed, result, snapshot, settings, runs, weak, ready, nearText, pro]);

  function stop() {
    release.current?.();
    release.current = null;
    tracker.keeps = true;
    if (demo.current) tracker.signal = { at: 0 };
    if (demo.current) tracker.reset(); // Was die Demo gelernt hat, gilt nicht für das Handy
    saveDrive();
    remember();
    recorder.current = null;
    demo.current = false;
    lastFix.current = null;
    measurer.stop();
    setResult(null);
    setSnapshot(null);
    setSpeed(0);
    setWeak(false);
    setTiming(false);
    log.reset();
    hill.reset();
    effort.reset();
    deactivateKeepAwake('messung').catch(() => {});
  }

  /** setup ist eine Demo, siehe startDemo. Ohne wird echt gemessen. */
  function begin(setup) {
    if (release.current) return;
    if (inFront) carplay?.renew();
    demo.current = !!setup;
    recall();
    lastFix.current = null;
    startedAt.current = Date.now();
    setDemoMax(NO_MAX);
    lastUse.current = Date.now();
    tracker.keeps = !setup;
    if (setup) tracker.signal = { at: 0 };
    if (setup) tracker.reset(); else tracker.restart(true);
    boxedNow.current = tracker.boxed;
    setBoxed(tracker.boxed);
    trips.demo.reset();
    maps.demo.reset();
    trips.own.begin();
    hill.reset();
    effort.reset();
    log.reset();
    watch.reset();
    setTiming(false);
    setFinished(null);
    measurer.begin();
    caller.current = new SpotCaller();
    setNear(null);
    if (settings.shiftOn && settings.shiftTone) readyBeep();
    recorder.current = new DriveRecorder();
    savedDrive.current = Date.now();
    const { main: goal, lastLoad } = settings;
    const load = freshLoad(lastLoad);
    release.current = setup ? startDemo(setup, { main: goal, car: activeCar(settings), load }, target, stop) : startSensors(target, () => {
      stop();
      Alert.alert(t('GPS nicht verfügbar'), t('Ortungsdienste aktivieren und Messung erneut starten.'));
    }, true, tracker.boxed);
    activateKeepAwakeAsync('messung').catch(() => {});
  }

  /** Fragt nach dem genauen Standort und erklärt, wenn er fehlt. */
  async function mayLocate() {
    try {
      const p = await requestForegroundPermissionsAsync();
      if (p.granted && p.ios?.accuracy !== 'reduced') return true;
      Alert.alert(t('Genauer Standort fehlt'),
        t('Ohne genauen Standort kann die App nicht messen. Erlaube ihn in den iPhone-Einstellungen unter Nullhundert.'));
    } catch (e) {
      Alert.alert(t('Start nicht möglich'), String(e?.message ?? e));
    }
    return false;
  }

  async function start() {
    if (await mayLocate()) begin();
  }

  // „Messen“ und „Live“ zeigen GPS und Sensor auch ohne Messung, aber nur, solange sie zu sehen sind.
  // „Messen“ fragt dafür nicht nach dem Standort, das macht erst der Start.
  const onLive = tab === 'speed';
  const liveNow = useRef(false);
  liveNow.current = onLive;
  const watching = loaded && (onLive || tab === 'measure') && off && inFront;
  const [located, setLocated] = useState(false);
  useEffect(() => {
    if (!watching) return undefined;
    let closed = false;
    const ask = onLive ? mayLocate() : getForegroundPermissionsAsync().then((p) => p.granted && p.ios?.accuracy !== 'reduced');
    ask.then((ok) => !closed && setLocated(ok)).catch(() => {});
    return () => {
      closed = true;
    };
  }, [watching, onLive]);
  useEffect(() => {
    if (!watching || !located) return undefined;
    tracker.restart();
    let samples = 0;
    const viewer = { isRunning: () => false, onSensor: (on) => tracker.moved(on), onImu(s) {
      tracker.onImu(s);
      if (++samples % 5 || !liveNow.current) return;
      checkShift();
      checkEffort(s.t);
    }, onObd: (at, values) => liveNow.current && takeObd(at, values), onFix(raw) {
      if (raw.between) return tracker.quick(raw);
      const fix = liveNow.current ? takeFix(raw) : raw;
      tracker.onFix(fix);
      if (!liveNow.current) return undefined;
      trips.own.onFix(fix);
      hill.onFix(fix);
      return watchMax(fix);
    }, onAir(air) {
      if (!liveNow.current) return;
      trips.own.onAir(air);
      hill.onAir(air);
    } };
    return startSensors(viewer, () => liveNow.current
      && Alert.alert(t('GPS nicht verfügbar'), t('Ortungsdienste aktivieren und Messung erneut starten.')), false, tracker.boxed);
  }, [watching, located]);
  // Strecke, Höchstwerte und Gänge zählen nur auf „Live“
  const counting = watching && located && onLive;
  useEffect(() => {
    if (!counting) return undefined;
    tracker.resetPeaks();
    lastFix.current = null;
    trips.own.begin();
    hill.reset();
    effort.reset();
    log.reset();
    recall();
    activateKeepAwakeAsync('tempo').catch(() => {});
    return () => {
      trips.own.save();
      saveMap();
      remember();
      deactivateKeepAwake('tempo').catch(() => {});
    };
  }, [counting]);

  const change = (patch) => setSettings((s) => ({ ...s, ...patch }));
  // Das Tutorial zu PRO kommt einmal von selbst: nach dem Freischalten, bei einer neuen Installation mit PRO nach dem ersten. proGuide: open = war ohne PRO, done = erledigt
  useEffect(() => {
    if (!loaded || !proKnown || settings.proGuide === 'done') return;
    if (!pro) {
      if (!settings.proGuide) change({ proGuide: 'open' });
    } else if (!settings.proGuide && !firstTime.current) change({ proGuide: 'done' });
    else if (off && !guide && !paywall) {
      change({ proGuide: 'done' });
      setGuide('pro');
    }
  }, [loaded, proKnown, pro, settings.proGuide, off, guide, paywall]);

  function confirmDelete(run) {
    Alert.alert(t('Diese Fahrt löschen?'), `${headlineText(run, inRuns(settings))}, ${date(run)}`, [
      { text: t('Abbrechen'), style: 'cancel' },
      {
        text: t('Löschen'), style: 'destructive',
        onPress: () => {
          removeRaw(run);
          setOpened(null);
          setResult((r) => (r?.time === run.time ? null : r));
          setFinished((r) => (r?.time === run.time ? null : r));
          setRuns((all) => all.filter((r) => r.time !== run.time));
        },
      },
    ]);
  }

  function confirmDeleteDrive(drive) {
    Alert.alert(t('Diese Aufzeichnung löschen?'), t('Die enthaltenen Fahrten bleiben erhalten.'), [
      { text: t('Abbrechen'), style: 'cancel' },
      {
        text: t('Löschen'), style: 'destructive',
        onPress: () => {
          setOpenedDrive(null);
          dropPoints(drive.time);
          setSettings((s) => ({ ...s, drives: s.drives.filter((d) => d.time !== drive.time) }));
        },
      },
    ]);
  }

  /** Öffnet, was zu Pro gehört, sonst das Blatt dazu. Mit der Demo lässt sich alles ansehen. */
  const withPro = (action, free = false) => (...args) => (pro || free ? action(...args) : setPaywall(true));
  const shareButton = (what, free) => ({ symbol: 'square.and.arrow.up', label: t('Teilen'), onPress: withPro(() => setSharing(what), free) });

  /** Fahrt oder Aufzeichnung teilen, kind und place wie im Blatt „Teilen“ */
  async function shareAs(entry, isDrive, kind, place) {
    try {
      const name = `${nameOf(entry) ? `${nameOf(entry)}: ` : ''}${isDrive ? `${t('Aufzeichnung')} ${date(entry)}` : `${headlineText(entry, inRuns(settings))}, ${date(entry)}`}`;
      if (kind === 'link') {
        const link = linkOf(placed(isDrive ? driveReport(entry, await loadPoints(entry.time), settings) : runReport(entry, settings), place));
        return await Share.share({ url: link }, { subject: name }); // nur die Adresse, sonst landet beim Kopieren auch der Name im Browser
      }
      const send = kind === 'send' ? { message: shareMessage(name) } : {};
      const file = kind === 'send' ? 'csv' : kind;
      if (!isDrive) return await shareRun(entry, file, { name, ...send, report: () => placed(runReport(entry, settings), place) });
      const points = await loadPoints(entry.time);
      return await shareDrive(entry, points, file, { name, ...send, report: () => placed(driveReport(entry, points, settings), place) });
    } catch (e) {
      return Alert.alert(t('Teilen nicht möglich'), String(e?.message ?? e));
    }
  }

  async function sharePairAs(pairOfRuns, kind, place) {
    try {
      return await sharePair(pairOfRuns[0], kind.replace('Full', ''), pairReport(pairOfRuns, runs, settings, kind.endsWith('Full'), place));
    } catch (e) {
      return Alert.alert(t('Teilen nicht möglich'), String(e?.message ?? e));
    }
  }

  async function importFile() {
    try {
      const content = await pickFile();
      if (content === null) return;
      const found = readFile(content);
      if (!found) return Alert.alert(t('Datei nicht lesbar'), t('Unterstützte Formate: CSV-Export aus Nullhundert und GPX.'));
      const { run, drive, points } = found;
      const known = run ? runs.some((r) => r.time === run.time) : settings.drives.some((d) => d.time === drive.time);
      if (run && !known) setRuns((all) => [...all, run].sort((a, b) => b.time - a.time));
      if (drive && !known) {
        await savePoints(drive.time, points);
        setSettings((s) => ({ ...s, drives: [...s.drives, drive].sort((a, b) => b.time - a.time) }));
      }
      if (known) Alert.alert(t('Bereits vorhanden'), t('Diese Aufzeichnung ist bereits vorhanden.'));
      if (run) open(run);
      else setOpenedDrive(drive.time);
    } catch (e) {
      Alert.alert(t('Datei nicht lesbar'), String(e?.message ?? e));
    }
  }

  // --- Garage ---

  const closeCar = () => {
    setPicker(null);
    setForm(null);
  };
  const assign = (matches, car) => setRuns((all) => all.map((r) => (matches(r) ? { ...r, car: stamp(car) } : r)));

  async function saveCar() {
    const { car, error } = readForm(form);
    if (error) return setForm({ ...form, error });
    const old = settings.cars.find((c) => c.id === car.id);
    if (form.newPhoto) {
      try {
        car.photo = await keepPhoto(form.newPhoto, car.id);
      } catch (e) {
        return setForm({ ...form, error: t('Foto konnte nicht gespeichert werden.') });
      }
    }
    if (old?.photo && old.photo !== car.photo) dropPhoto(old.photo);
    const known = !!old;
    change(known ? { cars: settings.cars.map((c) => (c.id === car.id ? car : c)) } : { cars: [...settings.cars, car], car: car.id });
    closeCar();
    const loose = (r) => !r.car && !r.demo;
    if (known || settings.cars.length || !runs.some(loose)) return;
    Alert.alert(t('Vorhandene Fahrten zuordnen?'), t('Gespeicherte Fahrten {x} zuordnen?', { x: carName(car) }), [
      { text: t('Nein'), style: 'cancel' },
      ...(car.mod ? [{ text: t('Ja, im Serienzustand'), onPress: () => assign(loose, { ...car, mod: null }) }] : []),
      { text: t(car.mod ? 'Ja, mit dem Umbau' : 'Zuordnen'), onPress: () => assign(loose, car) },
    ]);
  }

  function deleteCar(car) {
    Alert.alert(t('{x} aus der Garage löschen?', { x: carName(car) }), t('Die Fahrten mit diesem Fahrzeug bleiben erhalten.'), [
      { text: t('Abbrechen'), style: 'cancel' },
      {
        text: t('Löschen'), style: 'destructive',
        onPress: () => {
          if (car.photo) dropPhoto(car.photo);
          setSettings((s) => {
            const cars = s.cars.filter((c) => c.id !== car.id);
            const { [car.id]: _, ...maxima } = s.maxima;
            const { [car.id]: __, ...learned } = s.learned;
            return { ...s, cars, maxima, learned, car: s.car === car.id ? cars[0]?.id ?? null : s.car };
          });
        },
      },
    ]);
  }

  /** Alles, was zu einem Auto gespeichert ist: Fahrten, Aufzeichnungen und ob es Höchstwerte gibt. */
  const storedFor = (car) => {
    const mine = (x) => x.car?.id === car.id;
    return { runs: runs.filter(mine), drives: settings.drives.filter(mine), max: !!settings.maxima[car.id] };
  };

  /** Löscht Fahrten, Aufzeichnungen, Best- und Höchstwerte eines Autos. Das Auto bleibt samt Gelerntem, etwa dem Gaspedal. */
  function clearCar(car) {
    const stored = storedFor(car);
    Alert.alert(
      t('Alle Fahrten und Statistiken löschen?'),
      `${carName(car)}: ${t('Fahrten: {x}, Aufzeichnungen: {y}', { x: stored.runs.length, y: stored.drives.length })}\n\n${t('Bestzeiten, Höchstwerte und Favoriten werden mit gelöscht. Das Fahrzeug bleibt in der Garage. Der Vorgang lässt sich nicht rückgängig machen.')}`, [
        { text: t('Abbrechen'), style: 'cancel' },
        {
          text: t('Alles löschen'), style: 'destructive',
          onPress: () => {
            const { runs: gone, drives } = stored;
            const times = new Set(gone.map((r) => r.time));
            const trips = new Set(drives.map((d) => d.time));
            gone.forEach(removeRaw);
            drives.forEach((d) => dropPoints(d.time));
            setOpened(null);
            setOpenedDrive(null);
            setResult((r) => (times.has(r?.time) ? null : r));
            setFinished((r) => (times.has(r?.time) ? null : r));
            setRuns((all) => all.filter((r) => !times.has(r.time)));
            setSettings((s) => {
              const { [car.id]: _, ...maxima } = s.maxima;
              return { ...s, maxima, drives: s.drives.filter((d) => !trips.has(d.time)) };
            });
          },
        },
      ]);
  }

  function chooseCarFor(entry, isDrive = false) {
    Alert.alert(t('Fahrzeug zuordnen'), t('Übernommen werden die aktuellen Werte des Fahrzeugs.'), [
      ...settings.cars.map((car) => ({ text: carName(car), onPress() {
        if (!isDrive) return assign((r) => r.time === entry.time, car);
        return setSettings((s) => ({ ...s, drives: s.drives.map((d) => (d.time === entry.time ? { ...d, car: stamp(car) } : d)) }));
      } })),
      { text: t('Abbrechen'), style: 'cancel' },
    ]);
  }

  function saveLoad() {
    const { load, error } = readLoad(loadForm);
    if (error) return setLoadForm({ ...loadForm, error });
    setRuns((all) => all.map((r) => (r.time === loadForm.time ? { ...r, load } : r)));
    change({ lastLoad: { load, time: Date.now() } });
    setLoadForm(null);
  }

  /** Fängt ohne Bestwerte an. Höchstwerte früherer Gäste zeigt keine Seite mehr. */
  const withoutGuests = (o) => Object.fromEntries(Object.entries(o).filter(([key]) => !key.startsWith('guest')));
  const calibrate = () => {
    if (measurer.phase === 'RUNNING') return;
    tracker.calibrate();
    if (measurer.phase !== 'OFF') measurer.begin();
  };
  // Verbunden heißt: Das Auto antwortet. Die Demo bringt ihr eigenes mit.
  const onObd = {
    on: !off && demo.current ? settings.demo.obd : status.obd?.state === 'on', lost: status.lost,
    name: !off && demo.current ? t('Demo') : devices.obd?.name,
    untaught: !(!off && demo.current) && needsPedal(settings),
    rate: () => obdPace.rate(Date.now() / 1000),
    // Zum verbundenen Gerät kommt man auch über die Einstellungen, darum liegen sie darunter
    onOpen: () => {
      if (!devices.obd) return withPro(() => setSearch('obd'))();
      setSetup('devices');
      return setDevice('obd');
    },
  };
  const newGuest = () => setSettings((s) => ({ ...s, car: null, guest: Date.now(), maxima: withoutGuests(s.maxima), learned: withoutGuests(s.learned) }));

  const resetMax = () => Alert.alert(t('Werte zurücksetzen?'), t('Höchstwerte und Strecke werden zurückgesetzt. Gespeicherte Fahrten bleiben erhalten.'), [
    { text: t('Abbrechen'), style: 'cancel' },
    { text: t('Zurücksetzen'), style: 'destructive', onPress: clearLive },
  ]);

  const open = (run) => {
    setMap(null);
    setOpened(run.time);
  };
  const chosen = activeCar(settings);
  const profile = {
    car: chosen,
    name: chosen ? carName(chosen) : t('Gast'),
    hint: t('Fahrzeug auswählen'),
    options: [
      ...settings.cars.map((car) => ({ title: carName(car), selected: car.id === chosen?.id, onPress: () => change({ car: car.id }) })),
      // Ein neuer Gast fängt ohne Bestwerte an
      { title: t('Gast'), selected: !chosen, onPress: () => chosen && newGuest() },
      { title: t(settings.cars.length ? 'Garage öffnen' : 'Fahrzeug hinzufügen'), onPress: () => (settings.cars.length ? setSetup('garage') : setPicker(startPicker())) },
    ],
  };
  // Eigene Auswahl für die Seite „Läufe“. Das Ziel von „Messen“ bleibt davon unberührt.
  const { range } = settings;
  const rangeMenu = {
    title: t('Fahrten anzeigen'),
    label: range?.label ?? t('Min-Max'),
    icon: range ? 'line.3.horizontal.decrease.circle.fill' : 'line.3.horizontal.decrease',
    hint: t('Bereich {x}, ändern', { x: range?.label ?? t('Min-Max') }),
    items: [null, ...splits].map((x) => ({
      title: x ? x.title : t('Min-Max'), selected: x?.key === range?.key, onPress: () => change({ range: x }),
    })),
  };
  // Motoranalyse: der gewählte Lauf, sonst der neueste, und der Lauf zum Vergleichen
  // Ohne Pro nur mit Demos
  const seenRuns = runsOf(runs, settings).filter((r) => pro || r.demo);
  const engineRuns = seenRuns.filter((r) => hasEngine(r, carOf(r, settings)));
  const engineRun = engineRuns.find((r) => r.time === engineOfRun) ?? engineRuns[0] ?? null;
  const about = (r) => `${r.fav ? '★ ' : ''}${nameOf(r) ? `${nameOf(r)}: ` : ''}${headline(r, inRuns(settings)).label}, ${headlineValue(r, inRuns(settings))} ${headlineUnit(r, inRuns(settings))}`;
  // Vergleich: zwei beliebige Fahrten des Profils. Ohne Wahl die der Analyse, sonst die neueste, und dazu die passendste andere.
  const allRuns = seenRuns;
  const keepSpot = (r) => {
    if (spot?.time === r.time) return change({ spot: null });
    setNear(null);
    // Dasselbe Ziel wie damals, sonst ließen sich die Fahrten nicht vergleichen
    const goal = splits.find((x) => x.key === headline(r, settings).key);
    change({ spot: startOf(r), ...(goal ? { main: goal } : null) });
    return Alert.alert(t('Startpunkt gespeichert'), t('Ziel: {x}\nNach dem Start der Messung wird die Restentfernung auf iPhone, in CarPlay und auf Apple Watch angezeigt und angesagt.', { x: (goal ?? main).title }));
  };
  const first = allRuns.find((r) => r.time === pair[0]) ?? engineRun ?? allRuns[0] ?? null;
  const rating = (r) => {
    const split = headline(first, inRuns(settings));
    return bestRun(split, [r], settings) ? timingFor(r, split, settings).seconds : null;
  };
  const second = first && (allRuns.find((r) => r.time === pair[1] && r !== first) ?? allRuns.find((r) => r !== first && !r.demo === !first.demo && alike(first, r)) ?? partnerFor(first, allRuns, rating) ?? allRuns.find((r) => r !== first) ?? null);
  const shareText = (message) => Share.share({ message }).catch((e) => Alert.alert(t('Teilen nicht möglich'), String(e?.message ?? e)));
  const compare = {
    pair: [first, second], about,
    onPick: (n) => choose(t(n ? 'Zweite Fahrt' : 'Erste Fahrt'), allRuns.slice(0, 30).map((r) => ({
      title: about(r), detail: `${date(r)}${n && r !== first && alike(first, r) ? `, ${t('gleicher Startpunkt')}` : ''}`, selected: r.time === [first, second][n]?.time,
      // Wer die andere Fahrt wählt, tauscht beide
      onPress: () => setPair(r === [second, first][n] ? [second.time, first.time] : n ? [first.time, r.time] : [r.time, second?.time ?? null]),
    }))),
    onShare: (infos) => shareText(promptForPair([first, second].map((r) => gearedRun(r, settings)), infos, settings, inRuns(settings))),
    onSwap: () => setPair([second.time, first.time]),
  };
  const engineMenu = engineRuns.length > 1 ? {
    title: t('Fahrt auswerten'), icon: 'clock.arrow.circlepath', label: clock(engineRun), hint: t('Fahrt {x}, ändern', { x: date(engineRun) }),
    items: engineRuns.slice(0, 20).map((r) => ({ title: `${date(r)}: ${about(r)}`, selected: r.time === engineRun.time, onPress: () => setEngine(r.time) })),
  } : undefined;
  const openDemo = () => setConfig('demo');
  const playDemo = () => {
    setConfig(null);
    setSetup(false);
    jump.current?.(settings.demo.kind === 'curves' ? 'speed' : 'measure');
    begin(settings.demo);
  };
  const shownDrives = settings.drives.filter((d) => d.time !== recorder.current?.time);
  /** Schaltempfehlung zur Fahrt auf der Seite „Analyse“ */
  const shiftFor = (r, info) => {
    const key = r.demo ? 'demo' : ownerOf(r);
    const table = shiftTable(info, settings.learned[key]?.gears);
    const saved = settings.shifts[key];
    const take = () => ({ shifts: { ...settings.shifts, [key]: { time: r.time, rows: table } } });
    const tryOut = (sound = settings.shiftTone) => {
      setShiftPreview(Date.now());
      if (sound) setTimeout(beep, TONE_AT);
    };
    return {
      table, on: settings.shiftOn && !!saved, fresh: table.length > 0 && saved?.time !== r.time,
      onOn: (on) => {
        if (!pro) return setPaywall(true);
        change({ shiftOn: on, ...(on ? take() : null) });
        return on ? tryOut() : undefined;
      },
      tone: settings.shiftTone,
      onTone: (shiftTone) => {
        change({ shiftTone });
        if (shiftTone) tryOut(true);
      },
      onTake: () => change(take()),
      onKind: (kind) => {
        change({ shiftKind: kind });
        tryOut();
      },
    };
  };
  /** Stern und Bezeichnung einer Fahrt oder Aufzeichnung. Der Stern trug bis 1.28.3 auch den Namen, darum wandert der hier mit. */
  const star = (x, fav) => ({ ...x, fav, name: nameOf(x) || undefined });
  const label = (x, name) => ({ ...x, fav: x.fav && { name: '' }, name: name || undefined });
  const changeRun = (change) => (r, value) => setRuns((all) => all.map((x) => (x.time === r.time ? change(x, value) : x)));
  const changeDrive = (change) => (d, value) => setSettings((s) => ({ ...s, drives: s.drives.map((x) => (x.time === d.time ? change(x, value) : x)) }));
  const pages = [
    {
      key: 'measure',
      title: t('Messen'),
      profile,
      menu: {
        title: t('Ziel beim Messen'),
        label: main.label,
        icon: 'flag.checkered',
        hint: t('Ziel {x}, ändern', { x: main.label }),
        items: splits.map((x) => ({ title: x.title, selected: x.key === main.key, onPress: () => change({ main: x }) })),
      },
      content: (
        <MeasurePage
          texts={texts} obd={onObd} onCalibrate={calibrate} idle={off && !located} off={off} running={running} live={live} finished={finished} runs={runs} drives={shownDrives} cfg={settings} onOpen={open} onOpenDrive={(d) => setOpenedDrive(d.time)}
          onToggle={off ? start : stop} spot={spot} near={near} spotRun={runs.find((r) => r.time === spot?.time)} onSpot={() => change({ spot: null })} />
      ),
    },
    { key: 'speed', title: t('Live'), profile, content: <SpeedPage cfg={settings} idle={off && !located} obd={onObd} onCalibrate={calibrate} live={live} measuring={!off} demo={!off && demo.current} max={!off && demo.current ? demoMax : maxOf(settings, runs)} onReset={resetMax} /> },
    {
      key: 'engine',
      title: t('Analyse'),
      profile,
      menu: view === 'run' ? engineMenu : undefined,
      action: view === 'compare' && second ? shareButton({ pair: true }, first.demo && second.demo) : undefined,
      content: (
        <EnginePage
          view={view} onView={setView} onTool={withPro(setTool)} compare={compare} locked={!pro} onPro={() => setPaywall(true)}
          run={engineRun} runs={seenRuns} cfg={{ ...settings, main: inRuns(settings).main }} codes={settings.devices.obd?.codes} onOpen={open}
          onShare={(info) => shareText(promptFor(gearedRun(engineRun, settings), info, carOf(engineRun, settings), inRuns(settings)))}
          onDemo={openDemo} onConnect={withPro(() => setSearch('obd'))}
          onNet={(on) => change({ grossCurve: !on })} shift={shiftFor} />
      ),
    },
    { key: 'runs', title: t('Fahrten'), profile, menu: rangeMenu, content: <RunsPage runs={runs} cfg={settings} onOpen={open} onDelete={confirmDelete}
        drives={shownDrives} onOpenDrive={(d) => setOpenedDrive(d.time)} onDeleteDrive={confirmDeleteDrive} onImport={importFile} /> },
  ];

  const removeDevice = (slot) => setSettings((s) => ({ ...s, devices: { ...s.devices, [slot]: undefined } }));
  /** Angelernte Stellungen des Gaspedals, für das ausgewählte Fahrzeug */
  const saveTaught = (taught) => {
    const key = ownerOf({ car: activeCar(settings), guest: settings.guest });
    setSettings((s) => ({ ...s, learned: { ...s.learned, [key]: { ...s.learned[key], taught, pedal: taught } } }));
    if (!demo.current) log.pedal = taught;
  };
  const openLoad = (r) => setLoadForm({ ...toLoadForm(r.load ?? settings.lastLoad?.load), time: r.time, measured: r.weather ? r.weather.temperature : null });
  const signal = (off && !preview) || settings.signal === 'off' ? null : {
    kind: settings.signal, live, goal: main, preview: off,
  };
  const run = runs.find((r) => r.time === opened);
  const sheets = [];
  if (tool) {
    const saveCodes = (next) => setSettings((s) => (s.devices.obd ? { ...s, devices: { ...s.devices, obd: { ...s.devices.obd, ...next } } } : s));
    sheets.push({
      key: 'tool',
      title: t(TOOLS[tool][0]),
      onClose: () => setTool(null),
      content: (
        <Page keyboardShouldPersistTaps="handled">
          {tool === 'level' && <LevelTool cfg={settings} />}
          {tool === 'power' && <PowerTool cfg={inRuns(settings)} runs={runsOf(runs, settings)} card={(r) => <PowerCard run={r} runs={runs} cfg={settings} onLoad={openLoad} />} />}
          {tool === 'codes' && <CodesTool device={devices.obd} status={status.obd} radio={radio} off={off} onSave={saveCodes} onConnect={() => setSearch('obd')} />}
        </Page>
      ),
    });
  }
  if (setup) {
    sheets.push({
      key: 'settings',
      title: t('Einstellungen'),
      onClose: () => setSetup(false),
      content: (
        <SettingsPage
          to={setup} cfg={settings} onChange={change} off={off}
          onConfig={(key) => (key === 'carplay' && !pro ? setPaywall(true) : setConfig(key))} onPro={() => setPaywall(true)}
          onGuide={setGuide}
          garage={{
            onEdit: (car) => setForm(toForm(car)),
            onDelete: deleteCar,
            onAdd: () => setPicker(startPicker()),
          }}
          devices={{
            status,
            onAdd: withPro(setSearch),
            onOpen: setDevice,
            onRemove: removeDevice,
          }}
          onDemo={openDemo} />
      ),
    });
  }
  if (device && devices[device]) {
    sheets.push({
      key: 'device',
      title: t(device === 'gps' ? 'Externes GPS' : 'OBD-Adapter'),
      onClose: () => setDevice(null),
      content: <DevicePage slot={device} cfg={settings} status={status[device]} live={live} pace={onObd.rate} onTeach={withPro(() => {
        teacher.restart();
        teaching.current = true;
        setTeach(true);
      })} onRemove={() => {
        setDevice(null);
        removeDevice(device);
      }} />,
    });
  }
  if (teach) {
    const close = () => {
      teaching.current = false;
      setTeach(false);
    };
    sheets.push({ key: 'pedal', title: t('Gaspedal anlernen'), onClose: close, content: <PedalPage teacher={teacher} busy={!off} connected={status.obd?.state === 'on'} onClose={close} onDone={saveTaught} /> });
  }
  const drive = settings.drives.find((d) => d.time === openedDrive);
  if (drive) {
    sheets.push({
      key: 'drive',
      title: driveTitle(drive),
      onClose: () => setOpenedDrive(null),
      action: shareButton({ time: drive.time, drive: true }, drive.demo),
      content: <DriveDetails drive={drive} runs={runs} cfg={settings} onFavorite={changeDrive(star)} onName={changeDrive(label)} onMap={withPro(setMap, drive.demo)} onOpen={open} onDelete={confirmDeleteDrive} onCar={(d) => chooseCarFor(d, true)} />,
    });
  }
  if (run) {
    sheets.push({
      key: 'run',
      title: date(run),
      onClose: () => setOpened(null),
      action: shareButton({ time: run.time }, run.demo),
      content: <RunDetails run={run} runs={runs} cfg={settings} onFavorite={changeRun(star)} onName={changeRun(label)} onDelete={confirmDelete} onSpot={!run.demo && startOf(run) ? keepSpot : undefined} onCar={chooseCarFor} onMap={withPro(setMap, run.demo)}
          onEngine={hasEngine(run, carOf(run, settings)) && !openedDrive ? withPro(() => {
            setOpened(null);
            setEngine(run.time);
            setView('run');
            jump.current?.('engine');
          }, run.demo) : undefined}
          onLoad={openLoad} />,
    });
  }
  if (map && (run || drive)) {
    sheets.push({ key: 'map', title: t('Karte'), over: true, onClose: () => setMap(null), content: <ReplayMap {...map} /> });
  }
  const shared = sharing?.drive ? drive : run;
  if (sharing?.time && shared?.time === sharing.time) {
    sheets.push({
      key: 'share', title: t('Teilen'), onClose: () => setSharing(null),
      content: <SharePage hasTrack={sharing.drive || !!shared.track} onShare={(kind, place) => shareAs(shared, !!sharing.drive, kind, place)} />,
    });
  }
  if (sharing?.pair && second) {
    sheets.push({ key: 'share', title: t('Teilen'), onClose: () => setSharing(null), content: <SharePage pair hasTrack={!!(first.track || second.track)} onShare={(kind, place) => sharePairAs([first, second], kind, place)} /> });
  }
  if (loadForm) {
    sheets.push({
      key: 'load',
      title: t('Beladung'),
      onClose: () => setLoadForm(null),
      action: { symbol: 'checkmark', label: t('Sichern'), prominent: true, onPress: saveLoad },
      content: <LoadForm form={loadForm} onChange={setLoadForm} />,
    });
  }
  if (form) {
    const known = settings.cars.find((c) => c.id === form.id);
    sheets.push({
      key: 'car',
      title: t(known ? 'Fahrzeug ändern' : 'Neues Fahrzeug'),
      onClose: closeCar,
      action: { symbol: 'checkmark', label: t('Sichern'), prominent: true, onPress: saveCar },
      content: <CarForm form={form} onChange={setForm} stored={off && known ? storedFor(known) : null} onClear={() => clearCar(known)} />,
    });
  } else if (picker) {
    sheets.push({
      key: 'car',
      title: pickerTitle(picker),
      onClose: closeCar,
      content: <CarPicker picker={picker} onChange={setPicker} onDone={(car) => setForm(toForm({ ...car, color: COLORS[settings.cars.length % COLORS.length] }))} />,
    });
  }
  if (search) {
    sheets.push({
      key: 'search',
      title: t(search === 'gps' ? 'Externes GPS' : 'OBD-Adapter'),
      onClose: () => setSearch(null),
      content: <DeviceSearch radio={radio} slot={search} cfg={settings} onPick={({ slot, id, name, kind }) => {
        setSettings((s) => ({ ...s, devices: { ...s.devices, [slot]: { id, name, kind } } }));
        setSearch(null);
      }} />,
    });
  }
  if (config) {
    const pick = (kind) => {
      change({ signal: kind });
      setPreview(Date.now());
    };
    const [title, content] = {
      goal: ['Ziel und Abschnitte', <GoalSettings cfg={settings} onChange={change} onNew={() => setDraft({ kind: 'speed', from: '', to: '', meters: '', error: false })} />],
      start: ['Start und Ende', <StartSettings cfg={settings} onChange={change} />],
      carplay: ['CarPlay', <CarSettings cfg={settings} onChange={change} />],
      look: ['Optik', <LookSettings cfg={settings} onChange={change} onSignal={pick} />],
      language: ['Sprache und Einheiten', <LanguageSettings cfg={settings} onChange={change} />],
      measured: ['Messwerte während der Fahrt', <MeasuredPicker cfg={settings} onChange={change} expect={(cfg) => expectedRate(askedValues(cfg.devices.obd ? cfg : { ...cfg, devices: { ...cfg.devices, obd: {} } }, true).filter((key) => !cfg.devices.obd?.offers || cfg.devices.obd.offers.includes(key)), radio?.pace() ?? cfg.devices.obd?.pace)} />],
      values: ['Messwerte nach der Fahrt', <ValuePicker cfg={settings} onChange={change} />],
      demo: ['Demo', <DemoSettings cfg={settings} onChange={change} onStart={playDemo} />],
      tiles: ['Kacheln', <TilePicker cfg={settings} onChange={change} />],
      news: ['Neu in dieser Version', <Page><News /></Page>],
    }[config];
    sheets.push({ key: config, title: t(title), onClose: () => setConfig(null), content, band: config === 'look' });
  }
  if (options) {
    sheets.push({ key: 'options', title: options.title, onClose: () => setOptions(null), content: <OptionList options={options.options} onDone={() => setOptions(null)} /> });
  }
  if (paywall) {
    sheets.push({ key: 'pro', title: 'Nullhundert PRO', onClose: () => setPaywall(false), content: <ProPage onDone={() => setPaywall(false)} /> });
  }
  if (guide) {
    sheets.push({ key: 'guide', title: guide === 'pro' ? 'Tutorial PRO' : 'Tutorial', onClose: () => setGuide(null), content: <Welcome pro={guide === 'pro'} onDone={() => setGuide(null)} /> });
  }
  if (draft) {
    sheets.push({
      key: 'split',
      title: t('Eigener Abschnitt'),
      onClose: () => setDraft(null),
      action: {
        symbol: 'checkmark',
        label: t('Anlegen'),
        prominent: true,
        onPress: () => {
          const split = readSplit(draft);
          if (!split) return setDraft({ ...draft, error: true });
          // Gleicher Name, etwa 0–100 km/h und 0–62 mph: den vorhandenen nehmen
          const same = splits.find((x) => x.label === split.label);
          change(same ? { main: same } : { splits: sortSplits([...splits, split]), main: split });
          setDraft(null);
        },
      },
      content: <NewSplit draft={draft} onChange={setDraft} />,
    });
  }

  return (
    <View style={{ flex: 1, backgroundColor: C.ground }}>
      <StatusBar barStyle="default" />
      <Rahmen symbols={settings.symbols} pages={pages} sheets={sheets} signal={signal} colors={C} onReady={jump} onSelect={setTab} onSettings={() => setSetup(true)} />
      {settings.shiftOn && !sheets.length && ((!off && ['measure', 'speed'].includes(tab)) || Date.now() - shiftPreview < 4000) && (
        <ShiftHint key={shiftPreview} kind={shiftKind(settings)} live={live} preview={shiftPreview} />
      )}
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
