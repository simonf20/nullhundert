// Inhalte der Seiten und der beiden Blätter. Titel und Leisten liefert rahmen.ios.js.
import { Fragment, useEffect, useMemo, useRef, useState } from 'react';
import { Alert, Animated, Linking, Pressable, ScrollView, StyleSheet, Text, TextInput, View } from 'react-native';
import { SafeAreaProvider, initialWindowMetrics, useSafeAreaInsets } from 'react-native-safe-area-context';
import {
  Avatar, BAND, Chips, Curve, DESIGNS, DialCard, FORCES, GLASS, GlassButton, GroundPicker, Icon, LinkRow, LiveView, Rule, SourceBar, STATUS_LOOKS, StateCard, SWITCHERS, THIN, Veil, SwipeCard, SwipeRow, SwitchRow, Tiles, ForceCard, ValuesCard, columnsFor, forceTiles, sidesFirst, obdPeakTiles, obdTiles,
  tabular, useLive, useTheme,
} from './anzeige';
import { activeCar, carName, carOf, current, runsOf, specText, toPs } from './garage';
import { Garage } from './garageseiten';
import { DeviceSettings } from './geraeteseiten';
import { DRIVE_SPEEDS, MiniMap, Player, RUN_SPEEDS } from './abspielen';
import { Charts, RunCharts } from './diagramm';
import { ProCard } from './kaufseite';
import { EngineView, gearedRun } from './motorseite';
import { VERSION } from './neues';
import { qualityRows } from './bericht';
import { ToolList } from './werkzeugseite';
import { CompareView } from './vergleich';
import { approachText } from './startpunkt';
import { distanceText } from './strecke';
import { usePro } from './pro';
import { Hiding } from './rollen';
import { SWITCHER, Switcher } from './umschalter';
import { POWERS, UNITS, fine, fineTop, fromUnit, powerName, shown, toPower, toUnit, turnPower, unitName } from './einheit';
import { DEMOS } from './demo';
import { forcesFromWay, forcesOfRun } from './gkarte';
import {
  FOOT, bestRun, bestValues, byDay, clock, comparison, counted, date, gap, headline, headlineSide, headlineSpan, headlineUnit, headlineValue, inRuns, isBest, isBestAnywhere, marksOf, maximaOf, moment, nameOf, problem, reach, sec, steps, timingFor, timings, topStep, rolloutOf, usesRollout, wayOf,
} from './laeufe';
import { driveChannels, loadPoints } from './fahrt';
import { LockProvider } from './griff';
import { estimate } from './leistung';
import { CarPicker, CheckRow, DragSheet, LogoPicker, SignalPicker, configRows, liveChoice, tilesOf, valueNames } from './konfiguration';
import { pedalShare, taughtOf } from './pedal';
import { CURVE_STEP, WAY_UNITS, makeDistance, makeSplit } from './messung';
import { SIGNALS } from './signal';
import { LANGUAGES, decimal, t as text } from './sprache';
import { channels, courseOf, finer, placeAt, stepOf } from './verlauf';

const FIRST = BAND + 8; // Dort beginnt auf jedem Reiter das erste Element unter der Titelleiste
const MIN_SPAN = 10; // in der gewählten Einheit
const MAX_SPEED = 350; // km/h
const MIN_WAY = 15; // m
const MAX_WAY = 3000;
const IDLE_CHOICES = [2, 5, 10, 20, 30, 0]; // Minuten, 0 = nie

/** tab = true für die Seiten der Reiter: Dort bleibt oben ein Streifen für die Messanzeige frei, dazu extra Punkte. Die ScrollView muss ganz außen stehen, damit iOS die Ränder für Titel und Reiter selbst setzt. */
export function Page({ children, bottom = 20, tab, extra = 0, list, ...rest }) {
  const [held, setHeld] = useState(false); // Ein Regler wird gerade gezogen
  return (
    <ScrollView ref={list} scrollEnabled={!held} contentInsetAdjustmentBehavior="automatic" contentContainerStyle={[styles.page, tab && { paddingTop: FIRST + extra }, { paddingBottom: bottom }]} {...rest}>
      <LockProvider value={setHeld}>{children}</LockProvider>
    </ScrollView>
  );
}

function Footer({ children }) {
  const { bottom } = useSafeAreaInsets();
  return <View style={{ paddingHorizontal: 16, paddingBottom: bottom + 12 }}>{children}</View>;
}

const splitText = (split, t) => `${split.brakes ? `${decimal(t.meters, 1)} m` : `${sec(t.seconds)} s`}`;

function Comparison({ run, runs, cfg }) {
  const { C, s } = useTheme();
  const result = comparison(run, runs, cfg);
  if (!result) return null;
  return <Text style={[s.soft, { fontSize: 15 }, isBest(run, runs, cfg) && { color: C.good, fontWeight: '600' }]}>{result}</Text>;
}

/** Wetter beim Lauf, etwa „5 °C, Wind 18 km/h“. */
function Weather({ run }) {
  const { s } = useTheme();
  const { weather } = run;
  if (!weather) return null;
  const { temperature, wind, station } = weather;
  const values = [`${decimal(temperature, 0)} °C`, wind !== null && text('Wind {x} {u}', { x: shown(wind) })].filter(Boolean).join(', ');
  return <Text style={[s.soft, { marginTop: 10 }]}>{station ? text('{x} (Station {y}, DWD)', { x: values, y: placeName(station) }) : `${values} (DWD)`}</Text>;
}

/** Stationen heißen beim DWD teils „KOESCHING“. */
const placeName = (name) => (name === name.toUpperCase() ? name.toLowerCase().replace(/(^|[\s/(-])\p{L}/gu, (c) => c.toUpperCase()) : name);

/** Auf 5 gerundet, genauer ist die Schätzung nicht. */
const round5 = (x) => Math.round(x / 5) * 5;

/** Geschätzte Motorleistung eines Laufs mit Bereich, oder der Grund, warum es keine gibt. */
export function PowerCard({ run, runs, cfg, onLoad }) {
  const { C, s } = useTheme();
  const result = estimate(run, runs, cfg);
  if (!result) return null;
  if (result.reason) {
    return (
      <View style={[s.card, { gap: 8 }]}>
        <Text style={s.strong}>{text('Geschätzte Motorleistung')}</Text>
        <Text style={s.soft}>{result.reason}</Text>
      </View>
    );
  }
  const { kw, low, high, hint, paired } = result;
  const span = (...x) => `${x.map((v) => round5(toPower(toPs(v)))).join('–')} ${powerName()}`;
  return (
    <View style={s.list}>
      <View style={{ paddingTop: 16, paddingBottom: 14, gap: 3 }}>
        <Text style={s.strong}>{text('Geschätzte Motorleistung')}</Text>
        <Rule style={{ marginTop: 9, marginBottom: 7 }} />
        <Pressable accessibilityRole="button" onPress={turnPower}>
          <Text numberOfLines={1} adjustsFontSizeToFit style={[styles.power, { color: C.ink }]}>{span(kw)}</Text>
          <Text style={s.text}>{span(low, high)}</Text>
        </Pressable>
        <Text style={[s.soft, { marginTop: 10 }]}>{[text(paired ? 'Bei Volllast, Mittelwert aus Hin- und Rückfahrt.' : 'Bei Volllast.'), hint].filter(Boolean).join(' ')}</Text>
      </View>
      <LinkRow label={text('Beladung und Temperatur')} onPress={() => onLoad(run)} />
    </View>
  );
}

/** Ob der Lauf zählt, dazu GPS und Steigung. Läufe von früher haben die Angaben nicht. */
function Quality({ run, cfg }) {
  const { C, s } = useTheme();
  const rows = qualityRows(run, cfg);
  if (!rows.length) return null;
  return (
    <View style={s.list}>
      {rows.map(([label, value, rating, spread], i) => (
        <View key={label} style={[s.row, i > 0 && s.divider]}>
          <Text style={[s.text, { flex: 1 }]}>{label}</Text>
          <Text style={[s.text, tabular, { flexShrink: 1, textAlign: 'right' }, rating && { color: C[rating], fontWeight: '600' }]}>
            {value}{spread && <Text style={{ color: C.soft, fontSize: 13 }}> {spread}</Text>}
          </Text>
        </View>
      ))}
    </View>
  );
}

function Big({ value, unit }) {
  const { C } = useTheme();
  return (
    <View style={styles.bigRow}>
      <Text style={[styles.big, { color: C.ink }]} numberOfLines={1} adjustsFontSizeToFit maxFontSizeMultiplier={1.1}>{value}</Text>
      <Text style={{ color: C.soft, fontSize: 22, fontWeight: '600' }}>{unit}</Text>
    </View>
  );
}

/** Seiten zum Wischen: Zeiten, Wege, höchste Werte der Fahrdynamik und Fahrzeugdaten. Leere Seiten fehlen. runs und drives sind schon ausgesucht, forces und obdValues die gewünschten Messwerte in ihrer Reihenfolge, taught das angelernte Gaspedal. act(id) liefert, was beim Antippen passiert. */
function ValueCard({ runs, drives, cfg, times, names, act = () => null, mark = '', forces, obdValues, taught }) {
  const max = maximaOf(runs, drives, cfg);
  const ways = cfg.splits.filter((x) => !x.meters).map((x) => [x, Math.min(...runs.map((r) => wayOf(r, x, cfg)).filter((w) => w !== null))]).filter(([, w]) => Number.isFinite(w));
  const [turned, setTurned] = useState({ gas: 0, side: 0 });
  const force = (key) => {
    if (key === 'speed') return { label: text('Max. Geschwindigkeit'), value: fineTop(max.speed), unit: unitName(), ...(max.speed > 0 && act(key)) };
    const one = (id) => ({ label: text('Max. {x}', { x: text(FORCES[id] ?? FORCES.side) }), value: max[id] > 0 ? decimal(max[id], 2) : '–', unit: max[id] > 0 ? 'g' : '', ...(max[id] > 0 && act(id)) });
    // Läufe von früher kennen die Seite nicht immer
    if (key === 'side' && !(max.side > 0 && Math.max(max.left, max.right) > max.side - 0.005)) return one('side');
    const order = sidesFirst(key, max, runs.length === 1 && !drives.length ? headline(runs[0], cfg) : cfg.main);
    const at = turned[key];
    const now = one(order[at]);
    return {
      ...now, ...(key === 'side' && { sub: text(order[at] === 'left' ? 'links' : 'rechts') }),
      turns: { at, count: 2, next: () => {
        setTurned({ ...turned, [key]: 1 - at });
        // Ist der Wert gewählt, wandert die Auswahl mit
        if (now.selected && at === 0 && max[order[1]] > 0) act(order[1])?.onPress();
      } },
    };
  };
  const pages = [
    [names[0], times],
    [names[1], ways.map(([x, w]) => ({ label: x.label, value: decimal(w, 1), unit: 'm', id: `w${x.key}`, ...act(`w${x.key}`) }))],
    ['Fahrdynamik', forces.filter((key) => FORCES[key]).map((key) => ({ id: key, ...force(key) }))],
    ['Fahrzeugdaten (max.)', obdPeakTiles(Object.fromEntries(obdValues.filter((key) => max.obd[key] !== undefined).map((key) => [key, max.obd[key]])), max.low, max.gross, taught).map((item) => ({ ...item, ...act(item.id) }))],
  ].filter(([, items]) => items.length);
  if (!pages.length) return null;
  const picked = pages.flatMap(([, items]) => items).find((x) => x.from);
  return (
    <SwipeCard
      pages={pages.map(([name, items]) => [`${text(name)}${mark}`, <Tiles key={name} inner columns={columnsFor(items.length)} items={items} />])}
      footer={picked && <Origin {...picked} />} />
  );
}

/** Zeile unter den Bestwerten: aus welcher Fahrt der gewählte Wert stammt. */
function Origin({ label, value, unit, from, onShow }) {
  const { C, s } = useTheme();
  return (
    <Pressable accessibilityRole={onShow ? 'button' : 'text'} disabled={!onShow} onPress={onShow} style={({ pressed }) => [styles.origin, { borderColor: C.line }, pressed && { opacity: 0.5 }]}>
      <View style={{ flex: 1 }}>
        <Text numberOfLines={1} style={[s.text, tabular, { fontSize: 15, fontWeight: '600' }]}>{label}: {value} {unit}</Text>
        <Text numberOfLines={1} style={[s.soft, tabular, { fontSize: 13 }]}>{moment(from)}</Text>
      </View>
      {onShow && <Text style={{ color: C.blue, fontSize: 15 }}>{text('Fahrt öffnen')}</Text>}
      {onShow && <Icon name="next" color={C.blue} size={18} />}
    </Pressable>
  );
}

/** Tempo am Ende einer Strecke, für die Zeile unter der Zeit. */
const speedAt = (x, t) => (x.meters ? { sub: `${fine(t.kmh)} ${unitName()}` } : null);

/** Der Eintrag mit dem höchsten Wert */
const highest = (list, value) => list.reduce((best, x) => (best === null || value(x) > value(best) ? x : best), null);

/** Bestwerte aus mehreren Läufen und Fahrten. Ein Tipp auf einen Wert zeigt unten, wann er gefallen ist, und führt von dort zur Fahrt oder Aufzeichnung. Ein zweiter wählt ihn wieder ab. */
function BestCard({ runs: allRuns, drives: allDrives, cfg, onOpen, onOpenDrive }) {
  const [chosen, setChosen] = useState(null);
  const all = [...allRuns, ...allDrives];
  if (!all.length) return null;
  // Demos zählen nur, solange es nichts anderes gibt
  const demo = all.every((x) => x.demo);
  const fits = (x) => !x.demo === !demo;
  const runs = allRuns.filter((r) => fits(r) && !problem(r));
  const drives = allDrives.filter(fits);
  /** Fahrt oder Aufzeichnung, aus der ein Wert stammt. id wie in ValueCard. */
  const sourceOf = (id) => {
    const split = cfg.splits.find((x) => id === `t${x.key}` || id === `w${x.key}`);
    if (split) return id[0] === 't' ? bestRun(split, runs, cfg) : highest(runs.filter((r) => wayOf(r, split, cfg) !== null), (r) => -wayOf(r, split, cfg));
    const own = (x) => (x.meters === undefined ? maximaOf([x], [], cfg) : maximaOf([], [x], cfg));
    return highest([...runs, ...drives], (x) => (['left', 'right'].includes(id) || id in FORCES ? own(x)[id] : own(x).obd[id] ?? -Infinity));
  };
  const act = (id) => {
    const source = chosen === id ? sourceOf(id) : null;
    const show = source && (source.meters === undefined ? onOpen : onOpenDrive);
    return { selected: chosen === id, onPress: () => setChosen(chosen === id ? null : id), ...(source && { from: source, onShow: show && (() => show(source)) }) };
  };
  const times = [...bestValues(runs, cfg).filter(([x]) => !x.brakes).map(([x, t]) => ({ id: `t${x.key}`, label: x.label, value: sec(t.seconds), unit: 's', ...speedAt(x, t), ...act(`t${x.key}`) }))];
  return <ValueCard runs={runs} drives={drives} cfg={cfg} times={times} act={act} names={['Bestzeiten', 'Beste Distanzen']} forces={cfg.seenForces} obdValues={cfg.obdValues} taught={taughtOf(cfg, all[0])} mark={demo ? ` (${text('Demo')})` : ''} />;
}

/** Stelle im Lauf, an der ein Höchstwert steht, als { id, at, key }: at auf dem Raster der Kurve, key die Größe im Diagramm. */
function placeOf(id, run) {
  const { speed, g, obd } = channels(run, 0, true);
  const list = { speed, gas: g, brake: g.map((v) => -v) }[id] ?? obd[id];
  return { id, at: list.indexOf(Math.max(...list)), key: { gas: 'g', brake: 'g' }[id] ?? id };
}

const LONGEST_NAME = 60; // Zeichen

/** Zeile über den Kacheln: Stern eines Favoriten und die eigene Bezeichnung. Antippen ändert sie. onName meldet die neue, leer = keine. */
function NameLine({ entry, onName }) {
  const { C, s } = useTheme();
  const name = nameOf(entry);
  const ask = () => Alert.prompt(text('Bezeichnung'), text('Erscheint in der Liste, im Vergleich und im Bericht. Datum und Uhrzeit bleiben erhalten.'), [
    { text: text('Abbrechen'), style: 'cancel' }, { text: text('Sichern'), onPress: (next) => onName((next ?? '').trim().slice(0, LONGEST_NAME)) },
  ], 'plain-text', name);
  return (
    <Pressable accessibilityRole="button" accessibilityHint={text('Bezeichnung ändern')} hitSlop={6} onPress={ask} style={({ pressed }) => [{ flexDirection: 'row', alignItems: 'center', gap: 8, paddingHorizontal: 4, minHeight: 28 }, pressed && { opacity: 0.5 }]}>
      {entry.fav && <Icon name="star" color={C.within} filled size={20} />}
      <Text numberOfLines={2} style={[name ? s.strong : s.text, { flexShrink: 1 }, !name && { color: C.blue }]}>{name || text('Bezeichnung hinzufügen')}</Text>
      {!!name && <Icon name="edit" color={C.blue} size={18} />}
    </Pressable>
  );
}

/** Knopf am Ende der Seite, der eine Fahrt zum Favoriten macht. fav = { name } oder undefined, onChange meldet das Neue. */
function FavoriteCard({ fav, onChange }) {
  const { C, s } = useTheme();
  return (
    <View style={s.list}>
      <Pressable accessibilityRole="button" onPress={() => onChange(fav ? undefined : { name: '' })} style={[s.row, { gap: 10 }]}>
        <Icon name="star" color={fav ? C.within : C.blue} filled={!!fav} size={22} />
        <Text style={[s.text, { flex: 1, color: C.blue }]}>{text(fav ? 'Favorit entfernen' : 'Als Favorit markieren')}</Text>
      </Pressable>
    </View>
  );
}

/** Werte eines Laufs, raw mit dem Gaspedal, wie das Auto es meldet. Zeit und Weg bestimmen den Abschnitt im Diagramm darunter, Höchstwerte die Stelle. Die Querbeschleunigung hat dort keine Kurve. */
function RunValues({ run, raw, cfg, picked, onPick, jump, onJump }) {
  const pick = (x) => ({ selected: x.key === picked?.key, onPress: () => onPick(x) });
  const act = (id) => {
    const split = cfg.splits.find((x) => id === `w${x.key}`);
    if (split) return pick(split);
    return ['side', 'left', 'right'].includes(id) ? null : { selected: jump?.id === id, onPress: () => onJump(jump?.id === id ? null : placeOf(id, run)) };
  };
  const times = [...timings(run, cfg).map(([x, t]) => ({
    label: x.label, value: sec(t.seconds), unit: 's', sub: t.sigma === undefined ? undefined : `±${sec(t.sigma * 2)} s`, ...speedAt(x, t), ...pick(x),
  }))];
  const own = run.obd?.pedal ? { ...run, obd: { ...run.obd, pedal: raw.obd.pedal } } : run;
  return <ValueCard runs={[own]} drives={[]} cfg={cfg} times={times} act={act} names={['Zeiten', 'Distanzen']} forces={cfg.seenForces} obdValues={cfg.obdValues} taught={taughtOf(cfg, run)} />;
}

/**
 * Was in der Hauptkarte steht: der fertige Lauf, die laufende Zeit oder die Zeit, die es zu schlagen gilt.
 * Widget und Uhr zeigen dasselbe. Liefert { state, title, value, unit, label, detail }.
 */
export function mainCard({ texts, off, running, finished, runs, cfg }) {
  if (finished && !running) {
    const difference = gap(finished, runs, cfg);
    const record = isBest(finished, runs, cfg) && difference !== null;
    const split = headline(finished, cfg);
    const amount = record && (split.brakes ? `${decimal(-difference, 1)} m` : `${sec(-difference)} s`);
    return {
      state: record ? 'best' : 'done', title: text(record ? 'Neuer Bestwert' : 'Messung abgeschlossen'), value: headlineValue(finished, cfg),
      unit: headlineUnit(finished, cfg), side: headlineSide(finished, cfg), label: split.title,
      // „0,00 s besser“ sagt nichts
      detail: record && /[1-9]/.test(amount) ? text('{x} besser als bisheriger Bestwert', { x: amount }) : comparison(finished, runs, cfg),
    };
  }
  const { main } = cfg;
  const target = bestRun(main, counted(runs), cfg);
  const value = target && splitText(main, timingFor(target, main, cfg));
  const known = text(main.brakes ? 'Kürzester Bremsweg' : 'Bisherige Bestzeit');
  if (running) return { state: 'running', title: texts.title, detail: texts.detail, label: value ? `${known}: ${value}` : main.title };
  const [number, unit] = value ? value.split(' ') : ['–', main.brakes ? 'm' : 's'];
  return {
    state: off ? 'off' : texts.canGo ? 'ready' : 'wait', title: texts.title, detail: texts.detail, value: number, unit,
    label: value ? `${known}, ${main.label}` : main.title,
  };
}

export function MeasurePage({ texts, obd, onCalibrate, idle, off, running, live, finished, runs: all, drives, cfg, onOpen, onOpenDrive, onToggle, spot, near, spotRun, onSpot }) {
  const { C, s } = useTheme();
  const runs = runsOf(all, cfg);
  const run = runs[0];
  const seen = (tile) => !cfg.hidden.includes(tile);
  // Der gemerkte Startpunkt gehört zur Hauptkachel
  const spotCard = spot && !running && <SpotCard spot={spot} near={off ? null : near} run={spotRun} cfg={cfg} onRemove={onSpot} />;
  const empty = <View style={s.card}><Text style={s.soft}>{text('Diagramm und Bestwerte erscheinen nach der ersten Messfahrt.')}</Text></View>;
  // Während des Laufs zählt nur, was gerade passiert
  const tiles = {
    main: <><StateCard {...mainCard({ texts, off, running, finished, runs, cfg })} goal={cfg.main} live={live} />{spotCard}</>,
    sources: <SourceBar live={live} look={cfg.statusLook} turning={cfg.statusTurns} measuring={!off} idle={idle} obd={obd} onCalibrate={onCalibrate} />,
    live: !off && <LiveView live={live} {...liveChoice(cfg)} main={cfg.main} />,
    last: !running && (run ? (
      <Pressable accessibilityRole="button" accessibilityLabel={text('Letzte Fahrt, Einzelheiten öffnen')} onPress={() => onOpen(run)} style={s.card}>
        <View style={styles.between}>
          <Text style={[s.strong, { flex: 1 }]}>{text(run.demo ? 'Demo' : 'Letzte Fahrt')}, {headline(run, cfg).label}</Text>
          <Text style={s.number}>{headlineValue(run, cfg)} {headlineUnit(run, cfg)}</Text>
          <Icon name="next" color={C.soft} size={20} />
        </View>
        {/* Steht sonst schon in der Hauptkarte */}
        {(finished?.time !== run.time || !seen('main')) && <Comparison run={run} runs={runs} cfg={cfg} />}
        <Curve run={run} runs={runs} cfg={cfg} />
      </Pressable>
    ) : empty),
    best: !running && (run || !seen('last') ? (run ? <BestCard runs={runs} drives={runsOf(drives, cfg)} cfg={cfg} onOpen={onOpen} onOpenDrive={onOpenDrive} /> : empty) : null),
  };
  return (
    <>
      <Page tab bottom={90}>
        {!seen('main') && spotCard}
        {tilesOf(cfg, 'measure').filter(seen).map((key) => <Fragment key={key}>{tiles[key]}</Fragment>)}
      </Page>
      {/* Eigener Provider: Sein unterer Rand schließt die Reiterleiste ein */}
      <SafeAreaProvider style={styles.footer} pointerEvents="box-none">
        <Footer><GlassButton primary={off} label={text(off ? 'Messung starten' : 'Messung beenden')} onPress={onToggle} /></Footer>
      </SafeAreaProvider>
    </>
  );
}

const SPOT = { here: 'reached', ahead: 'blue', past: 'within', against: 'within' };

/** Der gemerkte Startpunkt: wie weit es noch ist, groß genug für einen kurzen Blick. */
function SpotCard({ spot, near, run, cfg, onRemove }) {
  const { C, s } = useTheme();
  const color = C[SPOT[near?.state] ?? 'soft'];
  const [value, unit] = !near ? [] : near.state === 'here' ? [text(spot.rolling ? 'Jetzt' : 'Hier')] : near.meters >= 1000 ? [decimal(near.meters / 1000, 1), 'km'] : [`${Math.round(near.meters)}`, 'm'];
  const at = `${spot.lat},${spot.lon}`;
  return (
    <View style={[s.card, { paddingVertical: 14, gap: 4 }]}>
      <View style={styles.between}>
        <View style={{ flex: 1 }}>
          <Text style={s.strong}>{text('Startpunkt')}</Text>
          {run && <Text numberOfLines={1} style={[s.soft, { fontSize: 14 }]}>{text('wie bei {x}', { x: `${headline(run, cfg).label}, ${headlineValue(run, cfg)} ${headlineUnit(run, cfg)}` })}</Text>}
        </View>
        {value && <Text accessibilityLiveRegion="polite" style={[tabular, { color, fontSize: 34, fontWeight: '700', letterSpacing: -1 }]}>{value}{unit && <Text style={{ fontSize: 17, letterSpacing: 0 }}> {unit}</Text>}</Text>}
      </View>
      {near && <Text style={[s.text, { fontSize: 15 }]}>{approachText(near, spot.rolling)}</Text>}
      {near && ['ahead', 'here'].includes(near.state) && <View style={[styles.bar, { backgroundColor: C.inner }]}><View style={{ width: `${100 * (near.state === 'here' ? 1 : Math.max(0.03, 1 - near.meters / 500))}%`, height: '100%', borderRadius: 4, backgroundColor: color }} /></View>}
      <View style={{ flexDirection: 'row', gap: 22, marginTop: 2 }}>
        <Pressable accessibilityRole="button" hitSlop={8} onPress={() => Linking.openURL(`https://maps.apple.com/?daddr=${at}&dirflg=d`)}><Text style={[s.link, { fontSize: 15 }]}>{text('Navigation starten')}</Text></Pressable>
        <Pressable accessibilityRole="button" hitSlop={8} onPress={onRemove}><Text style={[s.link, { fontSize: 15 }]}>{text('Entfernen')}</Text></Pressable>
      </View>
    </View>
  );
}

/** Oben Tacho oder G-Kreis, darunter eine Kachel mit den ausgewählten Messwerten und dem Maximum des Profils. */
export function SpeedPage(props) {
  return <SafeAreaProvider style={{ flex: 1 }}><Speed {...props} /></SafeAreaProvider>;
}

function Speed({ live: source, max, demo, measuring, idle, cfg, obd, onCalibrate, onReset }) {
  const { s } = useTheme();
  // Mit eigenem Provider sind das Titelleiste und Reiterleiste. iOS rückt den Inhalt selbst dazwischen.
  const { top, bottom } = useSafeAreaInsets();
  const live = useLive(source);
  const extra = obdTiles(live, max.obd ?? {}, max.low ?? {}, max.gross ?? {});
  const forces = forceTiles(live, max, cfg.forces, cfg.main);
  const shown = tilesOf(cfg, 'speed').filter((key) => !cfg.hidden.includes(key) && (key !== 'values' || forces.length + extra.length > 0));
  // Der Tacho nimmt, was die übrigen Kacheln frei lassen
  const [room, setRoom] = useState(0);
  const [heights, setHeights] = useState({});
  const measure = (key) => (e) => {
    const { height } = e.nativeEvent.layout;
    setHeights((old) => (Math.abs((old[key] ?? 0) - height) < 0.5 ? old : { ...old, [key]: height }));
  };
  const others = [...shown.filter((key) => key !== 'dial'), 'end'];
  const rest = others.every((key) => heights[key]) && others.reduce((sum, key) => sum + heights[key] + 12, 0);
  const dial = room && rest ? Math.max(236, Math.min(room - top - Math.max(bottom, TABS) - FIRST - rest, 440)) : 236;
  const tiles = {
    dial: <DialCard live={live} max={max} height={dial} />,
    sourcesLive: <SourceBar live={source} look={cfg.statusLook} turning={cfg.statusTurns} measuring={measuring} idle={idle} obd={obd} onCalibrate={onCalibrate} />,
    values: <ValuesCard live={live} forces={forces} extra={extra} />,
  };
  // Rollt nur, wenn auf kleinen iPhones viele Fahrzeugdaten gewählt sind
  return (
    <ScrollView
      contentContainerStyle={{ paddingTop: FIRST, paddingHorizontal: 16, gap: 12 }} contentInsetAdjustmentBehavior="automatic"
      alwaysBounceVertical={false} onLayout={(e) => setRoom(e.nativeEvent.layout.height)}>
      {shown.map((key) => <View key={key} onLayout={measure(key)}>{tiles[key]}</View>)}
      <View onLayout={measure('end')}>
        {demo
          ? <View style={styles.reset}><Text style={s.soft}>{text('Demo')}</Text></View>
          : <Pressable accessibilityRole="button" onPress={onReset} style={styles.reset}><Text style={s.link}>{text('Werte zurücksetzen')}</Text></Pressable>}
      </View>
    </ScrollView>
  );
}

const BELOW = 16; // Abstand unter einem Umschalter, der die ganze Seite betrifft

/** Umschalter fest unter der Titelleiste, der Inhalt rollt darunter durch. Der eigene Provider kennt die Höhe der Titelleiste. */
function Fixed({ children, hidden }) {
  const { top } = useSafeAreaInsets();
  const away = useRef(new Animated.Value(0)).current;
  useEffect(() => {
    Animated.timing(away, { toValue: hidden ? 1 : 0, duration: 220, useNativeDriver: true }).start();
  }, [hidden]);
  const height = top + FIRST + SWITCHER + BELOW;
  return (
    <Animated.View
      pointerEvents={hidden ? 'none' : 'box-none'} accessibilityElementsHidden={hidden}
      style={{ paddingTop: top + FIRST, height, paddingHorizontal: 16, opacity: away.interpolate({ inputRange: [0, 1], outputRange: [1, 0] }), transform: [{ translateY: away.interpolate({ inputRange: [0, 1], outputRange: [0, -SWITCHER] }) }] }}>
      <Veil height={height} solid={(top + FIRST + SWITCHER * 0.6) / height} />
      {children}
    </Animated.View>
  );
}

/** Analyse mit drei Ansichten: eine Fahrt, zwei Fahrten im Vergleich oder die Werkzeuge. */
export const ENGINE_VIEWS = ['run', 'compare', 'tools'];
/** Mit locked fehlen eigene Fahrten, weil Pro nicht freigeschaltet ist. */
export function EnginePage({ view, onView, onTool, compare, locked, onPro, ...props }) {
  // Der Umschalter macht beim schnellen Rollen nach unten Platz
  const hiding = useRef(new Hiding()).current;
  const [hidden, setHidden] = useState(false);
  const onScroll = ({ nativeEvent: { contentOffset, contentSize, layoutMeasurement } }) => setHidden(hiding.scrolled(contentOffset.y, contentSize.height - layoutMeasurement.height, Date.now()));
  const show = (next) => {
    hiding.reset();
    setHidden(false);
    onView(next);
  };
  return (
    <>
      <Page key={view} tab extra={SWITCHER + BELOW} onScroll={onScroll} scrollEventThrottle={16}>
        {locked && <ProCard title={text('Fahrten auswerten')} text={text('Analyse, Vergleich und Tools sind Bestandteil von Nullhundert PRO. Eine Demo zeigt den vollen Funktionsumfang.')} onOpen={onPro} />}
        {view === 'tools' ? <ToolList onOpen={onTool} /> : view === 'compare' ? <CompareView {...compare} runs={props.runs} cfg={props.cfg} onDemo={props.onDemo} onNet={props.onNet} /> : <EngineView {...props} />}
      </Page>
      <SafeAreaProvider style={styles.fixed} pointerEvents="box-none">
        <Fixed hidden={hidden}><Switcher names={[text('Fahrt'), text('Vergleich'), text('Tools')]} at={ENGINE_VIEWS.indexOf(view)} onChange={(i) => show(ENGINE_VIEWS[i])} /></Fixed>
      </SafeAreaProvider>
    </>
  );
}

/** Höhe der Reiterleiste, falls iOS sie nicht im Rand meldet. */
const TABS = (initialWindowMetrics?.insets.bottom ?? 0) + (GLASS ? 66 : 49);

const endOf = (entry) => entry.time + (entry.seconds ?? 0) * 1000;
const span = (drive) => text('{x} Uhr', { x: [...new Set([clock(drive), clock({ time: endOf(drive) })])].join('–') });
export const driveTitle = (drive) => date(drive);

function DriveRow({ drive, first, cfg, avatar, onPress, onDelete }) {
  const { C, s } = useTheme();
  const car = carOf(drive, cfg);
  return (
    <SwipeRow label={text('Aufzeichnung')} onDelete={onDelete}>
      {(actions, press) => (
        <Pressable
          {...actions} accessibilityRole="button" onPress={press(onPress)}
          style={({ pressed }) => [s.row, { minHeight: 60 }, !first && s.divider, pressed && { opacity: 0.5 }]}>
          {avatar && <View accessible accessibilityLabel={car ? carName(car) : text('Gast')}><Avatar car={car} size={34} /></View>}
          <View style={{ flex: 1 }}>
            <View style={{ flexDirection: 'row', alignItems: 'center', gap: 6 }}>
              <Icon name="route" color={C.blue} size={18} />
              {drive.fav && <Icon name="star" filled color={C.within} size={17} />}
              <Text numberOfLines={1} style={[s.strong, { flexShrink: 1 }]}>{nameOf(drive) || text('Aufzeichnung')}</Text>
            </View>
            <Text numberOfLines={1} style={[s.soft, { fontSize: 15 }]}>{nameOf(drive) ? `${text('Aufzeichnung')}, ` : ''}{span(drive)}{drive.demo ? `, ${text('Demo')}` : ''}</Text>
          </View>
          <Text style={s.number}>{distanceText(drive.meters)}</Text>
        </Pressable>
      )}
    </SwipeRow>
  );
}

const duration = (seconds) => {
  const m = Math.floor(seconds / 60);
  const pad = (n) => String(n).padStart(2, '0');
  return m >= 60 ? `${Math.floor(m / 60)}:${pad(m % 60)} h` : `${m}:${pad(Math.floor(seconds % 60))} min`;
};

/** Blatt mit einer ganzen Fahrt. */
export function DriveDetails({ drive, runs, cfg: settings, onFavorite, onName, onMap, onOpen, onDelete, onCar }) {
  const { C, s } = useTheme();
  const cfg = inRuns(settings);
  const [points, setPoints] = useState(null);
  useEffect(() => {
    let closed = false;
    loadPoints(drive.time).catch(() => []).then((list) => closed || setPoints(list));
    return () => {
      closed = true;
    };
  }, [drive.time]);
  const data = useMemo(() => {
    if (!(points?.length > 1)) return null;
    const all = driveChannels(points, drive.obd);
    const taught = taughtOf(cfg, drive);
    return taught && all.obd?.pedal ? { ...all, obd: { ...all.obd, pedal: all.obd.pedal.map((v) => pedalShare(taught, v)) } } : all;
  }, [points, settings.learned]);
  const player = useMemo(() => data && new Player(data.speed.length, data.step, DRIVE_SPEEDS), [data]);
  const forces = useMemo(() => forcesFromWay(points ?? []), [points]);
  const { seconds, meters, climb } = drive;
  const car = carOf(drive, cfg);
  const inside = runs.filter((r) => !r.demo === !drive.demo && r.time >= drive.time && r.time <= endOf(drive) + 2000);
  const row = (label, value, first) => (
    <View key={label} style={[s.row, !first && s.divider]}>
      <Text style={[s.text, { flex: 1 }]}>{label}</Text>
      <Text style={[s.text, tabular]}>{value}</Text>
    </View>
  );
  const [big, unit] = distanceText(meters).split(' ');
  return (
    <Page automaticallyAdjustKeyboardInsets>
      <NameLine entry={drive} onName={(name) => onName(drive, name)} />
      <View style={s.card}>
        <Text style={s.strong}>{text('Aufzeichnung')}, {span(drive)}</Text>
        <Big value={big} unit={unit} />
        {data && <Rule style={{ marginTop: 8 }} />}
        {data && <Charts data={data} step={data.step} player={player} />}
      </View>
      {data && (
        <MiniMap track={points} player={player} height={220} onOpen={() => onMap({ track: points, data, step: data.step, speeds: DRIVE_SPEEDS, places: [['Start', ...points[0].slice(1, 3)], ['Ende', ...points[points.length - 1].slice(1, 3)]] })} />
      )}
      <BestCard runs={inside} drives={[drive]} cfg={cfg} onOpen={onOpen} />
      <ForceCard points={forces} />
      {inside.length > 0 && (
        <View style={s.list}>
          {inside.map((r, i) => (
            <Pressable key={r.time} accessibilityRole="button" onPress={() => onOpen(r)} style={[s.row, i > 0 && s.divider]}>
              <Text style={[s.text, { flex: 1 }]}>{headline(r, cfg).title}</Text>
              <Text style={s.number}>{headlineValue(r, cfg)} {headlineUnit(r, cfg)}</Text>
              <Icon name="next" color={C.soft} size={20} />
            </Pressable>
          ))}
        </View>
      )}
      <View style={s.list}>
        {row(text('Dauer'), duration(seconds), true)}
        {row(text('Durchschnitt'), `${fine((meters / Math.max(1, seconds)) * 3.6)} ${unitName()}`)}
        {row(text('Bergauf'), `${climb} m`)}
      </View>
      {(car || cfg.cars.length > 0) && (
        <View style={s.list}>
          {car && <View style={[s.row, { minHeight: 56 }]}><Avatar car={car} size={34} /><Text style={[s.strong, { flex: 1 }]}>{carName(car)}</Text></View>}
          {cfg.cars.length > 0 && <LinkRow first={!car} label={text(car ? 'Fahrzeug neu zuordnen' : 'Fahrzeug zuordnen')} onPress={() => onCar(drive)} />}
        </View>
      )}
      <FavoriteCard key={drive.time} fav={drive.fav} onChange={(fav) => onFavorite(drive, fav)} />
      <View style={s.list}><LinkRow first danger label={text('Diese Aufzeichnung löschen')} onPress={() => onDelete(drive)} /></View>
    </Page>
  );
}

export function RunsPage({ runs: all, drives: allDrives, cfg: settings, onOpen, onDelete, onOpenDrive, onDeleteDrive, onImport }) {
  const { C, s } = useTheme();
  const [group, setGroup] = useState('own'); // eigene, alle oder Favoriten
  const everything = group !== 'own';
  const fits = (x) => group !== 'fav' || !!x.fav;
  const { range } = settings;
  const cfg = inRuns(settings);
  const mine = (everything ? all : runsOf(all, cfg)).filter(fits);
  // Mit festem Bereich nur Läufe, die ihn enthalten. Fahrten haben keinen Bereich und stehen nur bei „Min–Max“.
  const runs = range ? mine.filter((r) => timingFor(r, range, cfg)) : mine;
  const drives = (range ? [] : allDrives).filter(fits);
  // Fahrten und Läufe zusammen, neueste zuerst. Ein Lauf steht über der Fahrt, zu der er gehört.
  const entries = [...runs, ...(everything ? drives : runsOf(drives, cfg)).map((d) => ({ ...d, drive: d }))]
    .sort((a, b) => endOf(b) - endOf(a) || (a.drive ? 1 : 0) - (b.drive ? 1 : 0));
  return (
    <Page tab>
      <View style={{ marginBottom: BELOW - 12 }}>
        <Chips value={group} onChange={setGroup} choices={[['own', text(activeCar(cfg) ? 'Fahrzeug' : 'Gast')], ['all', text('Alle Fahrten')], ['fav', text('Favoriten')]]} />
      </View>
      <BestCard runs={mine} drives={(everything ? allDrives : runsOf(allDrives, cfg)).filter(fits)} cfg={cfg} onOpen={onOpen} onOpenDrive={onOpenDrive} />
      {!entries.length && (
        <View style={s.card}>
          <Text style={s.soft}>
            {mine.length && range ? text('Keine Fahrt enthält {x}.', { x: range.title }) : group === 'fav' ? text('Keine Favoriten vorhanden. Die Markierung erfolgt am Ende der Fahrtdetails.') : text('Keine Fahrten vorhanden. Messungen werden auf der Seite „Messen“ gestartet.')}
          </Text>
        </View>
      )}
      {byDay(entries).map(([day, list]) => (
        <View key={day} style={{ gap: 8 }}>
          <Text accessibilityRole="header" style={s.heading}>{day}</Text>
          <View style={s.list}>
            {list.map((r, i) => (r.drive ? (
              <DriveRow
                key={`f${r.time}`} drive={r.drive} first={!i} cfg={cfg} avatar={everything} onPress={() => onOpenDrive(r.drive)}
                onDelete={() => onDeleteDrive(r.drive)} />
            ) : (
              <SwipeRow key={r.time} label={text('Fahrt {x}', { x: range?.label ?? reach(r) })} onDelete={() => onDelete(r)}>
                {(actions, press) => (
                  <Pressable
                    {...actions} accessibilityRole="button" onPress={press(() => onOpen(r))}
                    style={({ pressed }) => [s.row, { minHeight: 60 }, i > 0 && s.divider, pressed && { opacity: 0.5 }]}>
                    {everything && (
                      <View accessible accessibilityLabel={r.car ? carName(carOf(r, cfg)) : text('Gast')}><Avatar car={carOf(r, cfg)} size={34} /></View>
                    )}
                    <View style={{ flex: 1 }}>
                      <View style={{ flexDirection: 'row', alignItems: 'center', gap: 6 }}>
                        {r.fav && <Icon name="star" filled color={C.within} size={17} />}
                        <Text numberOfLines={1} style={[s.strong, { flexShrink: 1 }]}>{nameOf(r) || (range ? range.label : `${reach(r)} ${unitName()}`)}</Text>
                      </View>
                      <Text numberOfLines={1} style={[s.soft, { fontSize: 15 }]}>{nameOf(r) ? `${range ? range.label : `${reach(r)} ${unitName()}`}, ` : ''}{text('{x} Uhr', { x: clock(r) })}{r.demo ? `, ${text('Demo')}` : ''}</Text>
                    </View>
                    {(range ? isBest(r, all, cfg) : isBestAnywhere(r, all, cfg)) && <Text style={{ color: C.good, fontSize: 15, fontWeight: '600' }}>{text('Bestwert')}</Text>}
                    {problem(r) && <Text style={[s.soft, { fontSize: 15 }]}>{text('Ungültig')}</Text>}
                    {range
                      ? <Text style={[s.number, { minWidth: 74, textAlign: 'right' }]}>{headlineValue(r, cfg)} {headlineUnit(r, cfg)}</Text>
                      : <Icon name="next" color={C.soft} size={20} />}
                  </Pressable>
                )}
              </SwipeRow>
            )))}
          </View>
        </View>
      ))}
      <View style={[s.list, { marginTop: 10 }]}><LinkRow first label={text('Datei importieren')} onPress={onImport} /></View>
      <Text style={[s.soft, styles.hint]}>{text('CSV aus App Export (Nullhundert)')}</Text>
    </Page>
  );
}

/** Zeiten und Wege in 10er-Schritten, dazu Zeit und Geschwindigkeit nach festen Strecken. */
function Steps({ run, cfg }) {
  const { C, s } = useTheme();
  const list = steps(run);
  if (list.length < 3) return null;
  const rollout = rolloutOf(run);
  const marks = marksOf(run, cfg);
  const gains = (at) => list.map((x, i) => x[at] - (i ? list[i - 1][at] : 0));
  const taken = gains(1);
  const cell = (label, gain, value) => (
    <View key={label} accessible>
      <View style={styles.step}>
        <Text style={[s.soft, tabular]}>{label}</Text>
        <Text numberOfLines={1} adjustsFontSizeToFit minimumFontScale={0.7} style={[s.soft, tabular, { flex: 1, textAlign: 'right', fontSize: 9.5 }]}>{gain}</Text>
        <Text style={[s.text, tabular, styles.stepValue]}>{value}</Text>
      </View>
      <Rule />
    </View>
  );
  // Mit 1-ft-Rollout nur einmal, für das Ende des gewählten Abschnitts: Zeit und Weg zählen erst nach dem ersten Fuß
  const rolled = (label, value) => (
    <View key="1ft" accessible style={styles.rolled}>
      <Text numberOfLines={1} style={[s.soft, tabular, { flexShrink: 1 }]}>{label}<Text style={{ fontSize: 11 }}> (1 ft)</Text></Text>
      <Text style={[s.text, tabular]}>{value}</Text>
    </View>
  );
  const [name, whole, way] = topStep(run, cfg, list);
  const mark = marks.find((x) => cfg.main.meters && Math.abs(x.meters - cfg.main.meters) < 0.5) ?? marks.at(-1);
  const units = (unit) => (
    <View style={{ flexDirection: 'row', justifyContent: 'space-between', paddingTop: 4 }}>
      {[unitName(), unit].map((x) => <Text key={x} style={[s.soft, { fontSize: 13 }]}>[{x}]</Text>)}
    </View>
  );
  const page = (cells, last, unit) => {
    const half = Math.ceil(cells.length / 2);
    return (
      <View style={{ paddingHorizontal: 6 }}>
        <Rule style={{ marginTop: 3, marginBottom: 6 }} />
        <View style={{ flexDirection: 'row', gap: 16 }}>
          <View style={{ flex: 1 }}>{units(unit)}{cells.slice(0, half)}</View>
          <View style={{ width: THIN, marginVertical: 8, backgroundColor: C.line }} />
          <View style={{ flex: 1 }}>{units(unit)}{[...cells.slice(half), last]}</View>
        </View>
      </View>
    );
  };
  const line = (label, value, second) => (
    <View key={label} accessible>
      <View style={{ flexDirection: 'row', alignItems: 'center', paddingVertical: 11 }}>
        <Text style={[s.soft, { flex: 1 }]}>{label}</Text>
        <Text style={[s.text, tabular]}>{value}</Text>
        <View style={{ width: 1, height: 18, marginHorizontal: 12, backgroundColor: C.line }} />
        <Text style={[s.text, tabular, { minWidth: 78, textAlign: 'right' }]}>{second}</Text>
      </View>
      <Rule />
    </View>
  );
  const ways = gains(2);
  // Klein daneben die Zeit für die letzten 10
  const times = list.map(([label, seconds], i) => cell(label, i ? `+${sec(taken[i])}` : '', sec(seconds)));
  return (
    <SwipeCard
      pages={[
        [text('Zwischenzeiten'), page(times, rolled(name, sec(whole - rollout)), 's')],
        [text('Teildistanzen'), page(list.map(([label, , meters], i) => cell(label, i ? `+${decimal(ways[i], 1)}` : '', decimal(meters, 1))), rolled(name, decimal(way - FOOT, 1)), 'm')],
        ...(marks.length ? [[text('Distanzmarken'), (
          <View key="marks" style={{ paddingHorizontal: 6 }}>
            <Rule style={{ marginTop: 3, marginBottom: 6 }} />
            {marks.map((x) => line(x.name, `${sec(x.seconds)} s`, `${fine(x.kmh)} ${unitName()}`))}
            <View style={{ alignSelf: 'flex-end' }}>{rolled(mark.name, `${sec(mark.seconds - rollout)} s`)}</View>
          </View>
        )]] : []),
      ]}
      footer={<Text style={[s.soft, styles.hint, { paddingHorizontal: 0 }]}>{text('1 ft: mit 1-ft-Rollout, Zeitmessung ab 30 cm Fahrstrecke.')}</Text>} />
  );
}

/** Blatt mit den Einzelheiten eines Laufs. */
export function RunDetails({ run: opened, runs, cfg: settings, onFavorite, onName, onDelete, onCar, onLoad, onMap, onEngine, onSpot }) {
  const { C, s } = useTheme();
  const run = useMemo(() => gearedRun(opened, settings), [opened, settings.learned]);
  const [picked, setPicked] = useState(null); // angetippter Abschnitt, er bestimmt die große Zahl und den Ausschnitt im Diagramm
  const [jump, setJump] = useState(null); // angetippter Höchstwert, siehe placeOf
  const player = useMemo(() => new Player(finer(run, run.curve.length - 1) + 1, stepOf(run), RUN_SPEEDS), [run]);
  const course = useMemo(() => run.track && courseOf(run.track, channels(run, 0, true).way, stepOf(run)), [run]);
  const forces = useMemo(() => forcesOfRun(run), [run]);
  const cfg = picked ? { ...settings, main: picked } : inRuns(settings);
  const shownKey = headline(run, cfg).key;
  const car = carOf(run, cfg);
  return (
    <Page automaticallyAdjustKeyboardInsets>
      <NameLine entry={run} onName={(name) => onName(run, name)} />
      <RunValues run={run} raw={opened} cfg={cfg} picked={picked} jump={jump}
        onPick={(x) => {
          setPicked((old) => (old?.key === x.key ? null : x));
          setJump(null);
        }}
        onJump={(place) => {
          setPicked(null);
          setJump(place);
        }} />
      {timings(run, cfg).some(([x]) => usesRollout(x, cfg)) && (
        <Text style={[s.soft, styles.hint]}>{text('Zeiten ab 0 mit 1-ft-Rollout')}</Text>
      )}
      <View style={s.card}>
        <View style={{ flexDirection: 'row', gap: 12 }}>
          <View style={{ flex: 1, gap: 2 }}>
            <Text style={[s.strong, { fontSize: 22 }]}>{headline(run, cfg).title}</Text>
            <Comparison run={run} runs={runs} cfg={cfg} />
          </View>
          <View style={{ alignItems: 'flex-end' }}>
            <Text style={[styles.runTime, { color: C.ink }]}>{headlineValue(run, cfg)}<Text style={{ fontSize: 16, color: C.soft }}> {headlineUnit(run, cfg)}</Text></Text>
            {headlineSide(run, cfg) && <Text style={[s.soft, tabular, { fontSize: 15, fontWeight: '600' }]}>{headlineSide(run, cfg).join(' ')}</Text>}
          </View>
        </View>
        <Weather run={run} />
        <Rule style={{ marginTop: 14 }} />
        <RunCharts key={`${run.time} ${shownKey} ${!!picked} ${jump?.id}`} run={run} runs={runs} cfg={cfg} only={!!picked} jump={jump} player={player} />
      </View>
      {run.track && (
        <MiniMap track={course} player={player} height={190} onOpen={() => {
          const [zero] = headlineSpan(run, cfg);
          const seen = cfg.obdValues.filter((key) => run.obd?.[key]).map((key) => [key, run.obd[key]]);
          onMap({ track: course, data: channels({ ...run, obd: Object.fromEntries(seen) }, zero, true), step: stepOf(run), zero: finer(run, zero), speeds: RUN_SPEEDS, places: headlineSpan(run, cfg).map((i, n) => [n ? 'Ende' : 'Start', ...placeAt(run.track, i * CURVE_STEP)]) });
        }}>
          {onSpot && <LinkRow first label={text(cfg.spot?.time === run.time ? 'Startpunkt löschen' : 'Nächste Messung hier starten')} onPress={() => onSpot(run)} />}
        </MiniMap>
      )}
      <Quality run={run} cfg={cfg} />
      {onEngine && <View style={s.list}><LinkRow first label={text('Analyse öffnen')} onPress={onEngine} /></View>}
      <Steps run={run} cfg={cfg} />
      <ForceCard points={forces} estimated={!run.forces} />
      <PowerCard run={run} runs={runs} cfg={cfg} onLoad={onLoad} />
      {(car || cfg.cars.length > 0) && (
        <View style={s.list}>
          {car && (
            <View style={{ paddingVertical: 14, gap: 2 }}>
              <Text style={s.strong}>{carName(car)}</Text>
              <Text style={s.soft}>{[specText(current(car)), car.mod && (car.mod.note || text('Umgebaut'))].filter(Boolean).join(' · ')}</Text>
              {car.zero ? <Text style={s.soft}>{text('0 - 100 laut Hersteller: {x} s', { x: decimal(car.zero, 1) })}</Text> : null}
            </View>
          )}
          {cfg.cars.length > 0 && <LinkRow first={!car} label={text(car ? 'Fahrzeug neu zuordnen' : 'Fahrzeug zuordnen')} onPress={() => onCar(run)} />}
        </View>
      )}
      <FavoriteCard key={run.time} fav={run.fav} onChange={(fav) => onFavorite(run, fav)} />
      <View style={s.list}><LinkRow first danger label={text('Diese Fahrt löschen')} onPress={() => onDelete(run)} /></View>
    </Page>
  );
}

const maxSpeed = () => Math.floor(toUnit(MAX_SPEED));

/** Prüft die Eingabe für einen eigenen Abschnitt, null heißt ungültig. */
export function readSplit({ kind, from, to, meters, unit = 'm' }) {
  if (kind === 'way') {
    if (!/^\d+([.,]\d+)?$/.test(meters)) return null;
    const way = Math.round(Number(meters.replace(',', '.')) * WAY_UNITS[unit] * 1e6) / 1e6;
    return way >= MIN_WAY && way <= MAX_WAY ? makeDistance(way) : null;
  }
  const a = /^\d+$/.test(from) ? Number(from) : NaN;
  const b = /^\d+$/.test(to) ? Number(to) : NaN;
  return Math.max(a, b) <= maxSpeed() && Math.abs(a - b) >= MIN_SPAN ? makeSplit(fromUnit(a), fromUnit(b)) : null;
}

// Name, Zeichen, Beispiel, kleinste und größte Strecke
const WAYS = { m: ['Meter', 'm', '300', '15', '3000 m'], mi: ['Meilen', 'mi', '0,5', '0,01', '1,8 mi'], ft: ['Fuß', 'ft', '1000', '50', '9800 ft'] };

/** Blatt für einen eigenen Abschnitt. draft = { kind: 'speed' oder 'way', from, to, meters, unit, error }, meters ist die Zahl in unit */
export function NewSplit({ draft, onChange }) {
  const { C, s } = useTheme();
  const way = draft.kind === 'way';
  const measure = draft.unit ?? 'm';
  const [, sign, ...numbers] = WAYS[measure];
  const [example, least, most] = numbers.map((x) => x.replace(',', decimal(0.5, 1)[1]));
  const field = (label, key, first, unit = unitName()) => (
    <View style={[s.row, { minHeight: 56 }, !first && s.divider]}>
      <Text style={[s.text, { flex: 1 }]}>{label}</Text>
      <TextInput
        accessibilityLabel={text('{x} in {u}', { x: label, u: unit })} value={draft[key]} autoFocus={first} keyboardType={way ? 'decimal-pad' : 'number-pad'} maxLength={way ? 6 : 4}
        onChangeText={(value) => onChange({ ...draft, [key]: value, error: false })}
        placeholder={way ? example : first ? '0' : '100'} placeholderTextColor={C.soft} style={[styles.input, { color: C.ink }]} />
      <Text style={s.soft}>{unit}</Text>
    </View>
  );
  return (
    <Page keyboardShouldPersistTaps="handled">
      <Switcher names={[text('Geschwindigkeit'), text('Strecke')]} at={way ? 1 : 0} onChange={(i) => onChange({ ...draft, kind: i ? 'way' : 'speed', error: false })} />
      <View key={draft.kind} style={s.list}>
        {way ? field(text('Strecke ab dem Stand'), 'meters', true, sign) : (
          <>
            {field(text('Start'), 'from', true)}
            {field(text('Ziel'), 'to', false)}
          </>
        )}
      </View>
      {way && <Chips value={measure} onChange={(unit) => onChange({ ...draft, unit, error: false })} choices={Object.entries(WAYS).map(([key, [name]]) => [key, text(name)])} />}
      {draft.error && (
        <Text accessibilityLiveRegion="assertive" style={[s.soft, styles.hint, { color: C.bad }]}>
          {way ? text('Die Strecke muss zwischen {x} und {y} liegen.', { x: least, y: most }) : text('Start und Ziel müssen mindestens {x} {u} auseinanderliegen und dürfen höchstens {y} {u} betragen.', { x: MIN_SPAN, y: maxSpeed() })}
        </Text>
      )}
      <Text style={[s.soft, styles.hint]}>{text(way ? 'Gemessen werden Zeit und Endgeschwindigkeit.' : 'Liegt der Zielwert unter dem Startwert, wird der Bremsweg gemessen.')}</Text>
    </Page>
  );
}

const SENSE = [['low', 'Niedrig'], ['normal', 'Normal'], ['high', 'Hoch']];

/** Blatt „Ziel und Abschnitte“ */
export function GoalSettings({ cfg, onChange, onNew }) {
  const { C, s } = useTheme();
  const { splits, main } = cfg;

  function remove(split) {
    const rest = splits.filter((x) => x.key !== split.key);
    if (!rest.length) return;
    onChange({
      splits: rest, main: main.key === split.key ? rest.find((x) => x.key === '0-100') ?? rest[0] : main,
      range: cfg.range?.key === split.key ? null : cfg.range,
    });
  }

  return (
    <Page>
      <View style={s.list}>
        {splits.map((x, i) => {
          const isMain = x.key === main.key;
          return (
            <SwipeRow key={x.key} label={x.label} disabled={splits.length < 2} onDelete={() => remove(x)}>
              {(actions, press) => (
                <Pressable
                  {...actions} accessibilityRole="radio" accessibilityState={{ selected: isMain }} onPress={press(() => onChange({ main: x }))}
                  style={[s.row, i > 0 && s.divider]}>
                  <Text style={[s.text, { flex: 1 }, isMain && { fontWeight: '600' }]}>{x.title}</Text>
                  {isMain && <Text style={{ color: C.blue, fontSize: 15, fontWeight: '600' }}>{text('Ziel beim Messen')}</Text>}
                </Pressable>
              )}
            </SwipeRow>
          );
        })}
        <LinkRow label={text('Abschnitt anlegen')} onPress={onNew} />
      </View>
      <Text style={[s.soft, styles.hint]}>{text('Alle Abschnitte werden stets gemessen. Der ausgewählte wird bei der Messung hervorgehoben. Wischen nach links löscht einen Abschnitt.')}</Text>
    </Page>
  );
}

/** Blatt „Start und Ende“ */
export function StartSettings({ cfg, onChange }) {
  const { s } = useTheme();
  return (
    <Page>
      <Text accessibilityRole="header" style={[s.heading, { marginTop: 0 }]}>{text('Empfindlichkeit beim Anfahren')}</Text>
      <Chips choices={SENSE.map(([key, name]) => [key, text(name)])} value={cfg.launch} onChange={(launch) => onChange({ launch })} />
      <Text style={[s.soft, styles.hint]}>{text('Bei „Niedrig“ wird der Start erst bei starker Beschleunigung erkannt. Die Zeit wird dennoch ab dem ersten Anrollen gemessen.')}</Text>

      <View style={s.list}>
        <SwitchRow first label={text('1-ft-Rollout')} value={cfg.rollout} onChange={(rollout) => onChange({ rollout })} />
      </View>
      <Text style={[s.soft, styles.hint]}>{text('Zeiten ab 0 werden erst ab 30 cm Fahrstrecke gemessen.')}</Text>

      <Text accessibilityRole="header" style={s.heading}>{text('Im Stand beenden nach Minuten')}</Text>
      <Chips
        value={cfg.idleMinutes} onChange={(idleMinutes) => onChange({ idleMinutes })}
        choices={IDLE_CHOICES.map((m) => (m ? [m, `${m}`, text('{x} Minuten', { x: m })] : [m, text('Nie')]))} />
    </Page>
  );
}

/** Blatt „Optik“. Oben läuft die Probe der Anzeige beim Messen, onSignal wählt sie. */
export function LookSettings({ cfg, onChange, onSignal }) {
  const { s } = useTheme();
  return (
    <Page tab>
      <Text accessibilityRole="header" style={[s.heading, { marginTop: 0 }]}>{text('Design')}</Text>
      <Chips value={cfg.design} onChange={(design) => onChange({ design })} choices={DESIGNS.map(([key, name]) => [key, text(name)])} />
      <Chips value={cfg.swapped} onChange={(swapped) => onChange({ swapped })} choices={[[false, text('Variante 1')], [true, text('Variante 2')]]} />
      <Text style={[s.soft, styles.hint]}>{text('Variante 2 vertauscht die Farben von Hintergrund und Kacheln im hellen und dunklen Design.')}</Text>

      <Text accessibilityRole="header" style={s.heading}>{text('Hintergrund')}</Text>
      <GroundPicker value={cfg.ground} onChange={(ground) => onChange({ ground })} />
      <Chips value={cfg.groundWhole} onChange={(groundWhole) => onChange({ groundWhole })} choices={[[false, text('Kopfleiste')], [true, text('Ganze Seite')]]} />

      <Text accessibilityRole="header" style={s.heading}>{text('Switch Elemente')}</Text>
      <Chips value={cfg.switcher} onChange={(switcher) => onChange({ switcher })} choices={SWITCHERS.map(([key, name]) => [key, text(name)])} />

      <Text accessibilityRole="header" style={s.heading}>{text('Kopfleiste')}</Text>
      <Chips value={cfg.clearTop} onChange={(clearTop) => onChange({ clearTop })} choices={[[true, text('Transparent')], [false, text('Deckend')]]} />
      <Text style={[s.soft, styles.hint]}>{text('Transparent: Beim Scrollen bleibt der Inhalt hinter Titel und Schaltflächen sichtbar.')}</Text>

      <Text accessibilityRole="header" style={s.heading}>{text('Filter Button')}</Text>
      <Chips value={cfg.symbols} onChange={(symbols) => onChange({ symbols })} choices={[[true, text('Nur Symbol')], [false, text('Mit Text')]]} />
      <Text style={[s.soft, styles.hint]}>{text('Schaltfläche neben den Einstellungen: Anzeige des gewählten Werts oder nur als Symbol.')}</Text>

      <Text accessibilityRole="header" style={s.heading}>{text('Statusbar')}</Text>
      <Chips value={cfg.statusLook} onChange={(statusLook) => onChange({ statusLook })} choices={STATUS_LOOKS.map(([key, name]) => [key, text(name)])} />
      <View style={s.list}><SwitchRow first label={text('Automatischer Statuslauf')} value={cfg.statusTurns} onChange={(statusTurns) => onChange({ statusTurns })} /></View>
      <Text style={[s.soft, styles.hint]}>{text('Bezeichnung, Gerät und Werte werden nacheinander angezeigt. Ohne Automatik erfolgt der Wechsel durch Antippen von GPS.')}</Text>

      <Text accessibilityRole="header" style={s.heading}>{text('Visualisierung Messmodus')}</Text>
      <SignalPicker cfg={cfg} onPick={onSignal} />
    </Page>
  );
}

/** Blatt „Demo“: Fahrt und Geräte wählen. RaceBox und dragy schließen sich aus, der OBD-Adapter geht mit jedem GPS zusammen. */
export function DemoSettings({ cfg, onChange, onStart }) {
  const { s } = useTheme();
  const { demo } = cfg;
  const set = (next) => onChange({ demo: { ...demo, ...next } });
  return (
    <Page>
      <Text accessibilityRole="header" style={[s.heading, { marginTop: 0 }]}>{text('Fahrszenario')}</Text>
      <View style={s.list}>
        {DEMOS.map(([kind, name], i) => <CheckRow key={kind} role="radio" first={!i} label={text(name)} on={demo.kind === kind} onPress={() => set({ kind })} />)}
      </View>
      <Text accessibilityRole="header" style={s.heading}>GPS</Text>
      <Chips value={demo.gps} onChange={(gps) => set({ gps })} choices={[[null, text('intern')], ['racebox', 'RaceBox'], ['dragy', 'dragy']]} />
      <Text accessibilityRole="header" style={s.heading}>{text('Fahrzeugdaten')}</Text>
      <View style={s.list}><SwitchRow first label={text('OBD-Adapter')} value={demo.obd} onChange={(obd) => set({ obd })} /></View>
      <View style={{ marginTop: 8 }}><GlassButton primary label={text('Demo starten')} onPress={onStart} /></View>
    </Page>
  );
}

/** Blatt „Sprache und Einheiten“ */
export function LanguageSettings({ cfg, onChange }) {
  const { s } = useTheme();
  return (
    <Page>
      <Text accessibilityRole="header" style={[s.heading, { marginTop: 0 }]}>{text('Sprache')}</Text>
      <Chips
        value={cfg.language} onChange={(language) => onChange({ language })}
        choices={LANGUAGES.map(([key, name]) => [key, key === 'auto' ? text(name) : name])} />

      <Text accessibilityRole="header" style={s.heading}>{text('Geschwindigkeit')}</Text>
      <Chips choices={UNITS} value={cfg.unit} onChange={(unit) => onChange({ unit })} />
      <View style={s.list}><SwitchRow first label={text('Nachkommastelle anzeigen')} value={cfg.exactSpeed} onChange={(exactSpeed) => onChange({ exactSpeed })} /></View>

      <Text accessibilityRole="header" style={s.heading}>{text('Leistung')}</Text>
      <Chips choices={POWERS} value={cfg.power} onChange={(power) => onChange({ power })} />
      <Text style={[s.soft, styles.hint]}>{text('Antippen eines Leistungswerts wechselt vorübergehend zur anderen Einheit.')}</Text>
    </Page>
  );
}

/** Blatt mit allem für die Anzeige im Auto. */
export function CarSettings({ cfg, onChange }) {
  const { s } = useTheme();
  return (
    <DragSheet>
      <View style={s.list}>
        <SwitchRow first label={text('Live-Werte in CarPlay')} value={cfg.carLive} onChange={(carLive) => onChange({ carLive })} />
        <SwitchRow label={text('Bereitschaft bei verbundenem CarPlay')} value={cfg.stay} onChange={(stay) => onChange({ stay })} />
      </View>
      <Text style={[s.soft, styles.hint]}>{text('Das Widget „Messung“ dient in CarPlay zum Starten, Beenden und Wechseln des Messziels. Die Live-Aktivität zeigt den aktuellen Status und das Ergebnis.')}</Text>
      <Text style={[s.soft, styles.hint]}>{text('Bei verbundenem CarPlay bleibt die Messung auch bei gesperrtem iPhone über das Widget startbar, Geräte bleiben verbunden. Voraussetzung: App einmal bei verbundenem CarPlay öffnen und nicht beenden. Ohne CarPlay wird nur eine laufende Messung fortgesetzt.')}</Text>
      {cfg.carLive && <CarPicker cfg={cfg} onChange={onChange} />}
      {cfg.stay && <LogoPicker value={cfg.carLogo} onChange={(carLogo) => onChange({ carLogo })} />}
    </DragSheet>
  );
}

/** Zeile, die ein Blatt öffnet, mit dem Stand darunter */
export function OpenRow({ label, detail, onPress, first }) {
  const { C, s } = useTheme();
  return (
    <Pressable accessibilityRole="button" onPress={onPress} style={[s.row, { minHeight: 60 }, !first && s.divider]}>
      <View style={{ flex: 1 }}>
        <Text style={s.text}>{label}</Text>
        <Text numberOfLines={1} style={[s.soft, { fontSize: 15 }]}>{detail}</Text>
      </View>
      <Icon name="next" color={C.soft} size={20} />
    </Pressable>
  );
}

/** Einstellungen. onConfig öffnet ein Blatt: 'goal', 'start', 'carplay', 'look', 'language', 'measured', 'values', 'tiles' oder 'news'. */
/** to = 'devices' oder 'garage' rollt die Seite gleich dorthin. */
export function SettingsPage({ to, cfg, onChange, off, onDemo, onConfig, onPro, onGuide, garage, devices }) {
  const { s } = useTheme();
  const { pro, owned } = usePro();
  const nameOf = (list, key) => text(list.find(([k]) => k === key)[1]);
  const sense = nameOf(SENSE, cfg.launch);
  const start = cfg.idleMinutes ? text('{x}, Ende nach {y} min im Stand', { x: sense, y: cfg.idleMinutes }) : text('{x}, kein automatisches Ende', { x: sense });
  const list = useRef(null);
  const reach = (part) => (to === part ? (e) => list.current?.scrollTo({ y: Math.max(0, e.nativeEvent.layout.y - 80), animated: false }) : undefined);
  const proRow = (
    <View style={s.list}>
      <OpenRow first label="Nullhundert PRO" detail={text(!pro ? 'CarPlay, Apple Watch, Analyse und mehr' : owned.length ? 'Freigeschaltet' : 'Freigeschaltet, Testversion')} onPress={onPro} />
    </View>
  );
  return (
    <Page list={list}>
      {/* Freigeschaltet steht es weiter unten */}
      {!pro && proRow}

      <Text accessibilityRole="header" style={[s.heading, styles.group]}>{text('Messung')}</Text>
      <View style={s.list}>
        <OpenRow first label={text('Messwerte während der Fahrt')} detail={valueNames(cfg.forces, cfg.measured)} onPress={() => onConfig('measured')} />
        <OpenRow label={text('Ziel und Abschnitte')} detail={cfg.main.title} onPress={() => onConfig('goal')} />
        <OpenRow label={text('Start und Ende')} detail={start} onPress={() => onConfig('start')} />
        <SwitchRow label={text('Zeiten ansagen')} value={cfg.voice} onChange={(voice) => onChange({ voice })} />
      </View>
      <Text style={[s.soft, styles.hint]}>{text('Sprachausgabe nach jeder Messung über Smartphone oder Fahrzeug.')}</Text>

      <Text accessibilityRole="header" style={[s.heading, styles.group]}>{text('Anzeige')}</Text>
      <View style={s.list}>
        {configRows(cfg).map(([key, name, detail], i) => <OpenRow key={key} first={!i} label={text(name)} detail={detail} onPress={() => onConfig(key)} />)}
        <OpenRow label={text('Optik')} detail={`${nameOf(DESIGNS, cfg.design)}, ${text(SIGNALS.find(([key]) => key === cfg.signal)[1])}`} onPress={() => onConfig('look')} />
        <OpenRow label={text('Sprache und Einheiten')} detail={`${nameOf(LANGUAGES, cfg.language)}, ${unitName()}, ${cfg.power}`} onPress={() => onConfig('language')} />
      </View>

      <View style={{ gap: 12 }} onLayout={reach('devices')}>
        <DeviceSettings cfg={cfg} onChange={onChange} onCar={() => onConfig('carplay')} {...devices} />
      </View>

      <View style={{ gap: 12 }} onLayout={reach('garage')}>
        <Text accessibilityRole="header" style={[s.heading, styles.group]}>{text('Garage')}</Text>
        <Garage cfg={cfg} {...garage} />
      </View>

      {pro && <View style={{ marginTop: 20 }}>{proRow}</View>}

      <Text accessibilityRole="header" style={[s.heading, styles.group]}>{text('Hilfe')}</Text>
      <View style={s.list}>
        {off && <LinkRow first label={text('Demo starten')} onPress={onDemo} />}
        <LinkRow first={!off} label="Tutorial" onPress={() => onGuide('start')} />
        <LinkRow label="Tutorial PRO" onPress={() => onGuide('pro')} />
        <Pressable accessibilityRole="button" onPress={() => onConfig('news')} style={[s.row, s.divider, { minHeight: 56 }]}>
          <Text style={[s.link, { flex: 1 }]}>{text('Neu in dieser Version')}</Text>
          <Text style={[s.soft, tabular]}>{VERSION}</Text>
        </Pressable>
      </View>
      <Text style={[s.soft, styles.hint]}>{text('Messfahrten nur auf dafür zugelassenen und freien Strecken durchführen.')}</Text>
      <Text style={[s.soft, styles.hint]}>{text('Wetterdaten: DWD. Hierfür wird der auf 10 km gerundete Standort an Bright Sky übermittelt.')}</Text>
    </Page>
  );
}

const styles = StyleSheet.create({
  page: { paddingHorizontal: 16, paddingTop: 12, gap: 12 },
  bigRow: { flexDirection: 'row', alignItems: 'baseline', gap: 8 },
  big: { fontSize: 88, fontWeight: '700', letterSpacing: -3.5, flexShrink: 1, ...tabular },
  runTime: { fontSize: 30, marginTop: -2, fontWeight: '700', letterSpacing: -0.8, ...tabular },
  power: { fontSize: 28, fontWeight: '700', letterSpacing: -0.6, ...tabular },
  between: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  hint: { paddingHorizontal: 4, fontSize: 13 },
  group: { marginTop: 20 },
  step: { flexDirection: 'row', alignItems: 'baseline', gap: 5, paddingVertical: 11 },
  stepValue: { minWidth: 46, textAlign: 'right' },
  bar: { height: 8, borderRadius: 4, overflow: 'hidden', marginVertical: 4 },
  origin: { flexDirection: 'row', alignItems: 'center', gap: 4, borderTopWidth: THIN, paddingTop: 10 },
  rolled: { flexDirection: 'row', alignItems: 'baseline', justifyContent: 'space-between', gap: 6, paddingVertical: 11 },
  reset: { minHeight: 44, justifyContent: 'center', alignSelf: 'center' },
  input: { width: 90, minHeight: 48, fontSize: 20, textAlign: 'right', ...tabular },
  fixed: { position: 'absolute', top: 0, left: 0, right: 0, height: 220 }, // reicht für Titelleiste und Umschalter
  footer: { position: 'absolute', left: 0, right: 0, bottom: 0, height: 190, justifyContent: 'flex-end' },
});
