// Inhalte der Seiten und der beiden Blätter. Titel und Leisten liefert rahmen.ios.js.
import { useEffect, useMemo, useState } from 'react';
import {
  Pressable, ScrollView, StyleSheet, Switch, Text, TextInput, View,
} from 'react-native';
import { SafeAreaProvider, useSafeAreaInsets } from 'react-native-safe-area-context';
import { Avatar, BAND, Chips, Curve, DialCard, GlassButton, Icon, LinkRow, LiveView, StateCard, SwipeCard, SwipeRow, Tiles, columnsFor, forceTiles, obdPeakTiles, obdTiles, tabular, useLive, useTheme } from './anzeige';
import { activeCar, carName, carOf, current, runsOf, specText, toPs } from './garage';
import { Garage } from './garageseiten';
import { GPS_KINDS } from './geraete';
import { DeviceSettings } from './geraeteseiten';
import { Charts, RunCharts } from './diagramm';
import { UNITS, fromUnit, shown, toUnit, unitName } from './einheit';
import {
  bestRun, bestValues, byDay, clock, comparison, counted, date, gap, headline, headlineSpan, headlineUnit, headlineValue, inRuns, isBest, isBestAnywhere, maximaOf, obdPeaks, problem, reach, sec, steps, timingFor, timings, usesRollout, wayOf, withRollout,
} from './laeufe';
import { driveChannels, loadPoints } from './fahrt';
import { TrackMap } from './karte';
import { estimate } from './leistung';
import { makeSplit } from './messung';
import { SIGNALS } from './signal';
import { LANGUAGES, decimal, t as text } from './sprache';
import { channels, densityAltitude } from './verlauf';

const MIN_SPAN = 10; // in der gewählten Einheit
const MAX_SPEED = 350; // km/h
const IDLE_CHOICES = [2, 5, 10, 20, 30, 0]; // Minuten, 0 = nie

/** tab = true für die Seiten der Reiter: Dort bleibt oben ein Streifen für die Messanzeige frei. Die ScrollView muss ganz außen stehen, damit iOS die Ränder für Titel und Reiter selbst setzt. */
export function Page({ children, bottom = 20, tab, ...rest }) {
  return (
    <ScrollView contentInsetAdjustmentBehavior="automatic" contentContainerStyle={[styles.page, tab && { paddingTop: BAND + 8 }, { paddingBottom: bottom }]} {...rest}>
      {children}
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
  return <Text style={[s.soft, { fontSize: 16 }, isBest(run, runs, cfg) && { color: C.good, fontWeight: '600' }]}>{result}</Text>;
}

/** Wetter beim Lauf, etwa „5 °C, Wind 18 km/h“. */
function Weather({ run }) {
  const { s } = useTheme();
  const { weather } = run;
  if (!weather) return null;
  const { temperature, wind, station } = weather;
  const values = [`${decimal(temperature, 0)} °C`, wind !== null && text('Wind {x} {u}', { x: shown(wind) })].filter(Boolean).join(', ');
  return <Text style={s.soft}>{station ? text('{x} (Station {y}, DWD)', { x: values, y: placeName(station) }) : `${values} (DWD)`}</Text>;
}

/** Stationen heißen beim DWD teils „KOESCHING“. */
const placeName = (name) => (name === name.toUpperCase() ? name.toLowerCase().replace(/(^|[\s/(-])\p{L}/gu, (c) => c.toUpperCase()) : name);

/** PS auf 5 gerundet, genauer ist die Schätzung nicht. */
const roundPs = (kw) => Math.round(toPs(kw) / 5) * 5;

/** Geschätzte Motorleistung eines Laufs mit Bereich, oder der Grund, warum es keine gibt. */
function PowerCard({ run, runs, cfg, onLoad }) {
  const { C, s } = useTheme();
  const result = estimate(run, runs, cfg);
  if (!result) return null;
  if (result.reason) {
    return (
      <View style={[s.card, { gap: 4 }]}>
        <Text style={s.strong}>{text('Geschätzte Motorleistung')}</Text>
        <Text style={s.soft}>{result.reason}</Text>
      </View>
    );
  }
  const { kw, low, high, hint, paired } = result;
  return (
    <View style={s.list}>
      <View style={{ paddingTop: 16, paddingBottom: 14, gap: 3 }}>
        <Text style={s.strong}>{text('Geschätzte Motorleistung')}</Text>
        <Text style={[styles.power, { color: C.ink }]}>{roundPs(kw)} PS</Text>
        <Text style={s.text}>{roundPs(low)}–{roundPs(high)} PS</Text>
        <Text style={s.soft}>{[text(paired ? 'Bei Vollgas, aus Hin- und Rückfahrt.' : 'Bei Vollgas.'), hint].filter(Boolean).join(' ')}</Text>
      </View>
      <LinkRow label={text('Beladung und Temperatur')} onPress={() => onLoad(run)} />
    </View>
  );
}

/** Ob der Lauf zählt, dazu GPS und Steigung. Läufe von früher haben die Angaben nicht. */
function Quality({ run, cfg }) {
  const { C, s } = useTheme();
  const reason = problem(run);
  if (reason === undefined) return null;
  const { accuracy, grade, gradeSigma, altitude } = run.road;
  const [from, to] = headlineSpan(run, cfg);
  const { way } = channels(run, from);
  const meters = way[Math.min(way.length - 1, Math.round(to))];
  const thin = densityAltitude(run);
  const row = (label, value, color) => (
    <View style={[s.row, color ? null : s.divider]}>
      <Text style={[s.text, { flex: 1 }]}>{label}</Text>
      <Text style={[s.text, tabular, color && { color, fontWeight: '600' }]}>{value}</Text>
    </View>
  );
  return (
    <View style={s.list}>
      {row(text('Wertung'), reason ? text('Ungültig') : text('Gültig'), reason ? C.bad : C.good)}
      {row(GPS_KINDS[run.gps]?.label ?? 'GPS', `±${run.gps ? decimal(accuracy, 1) : Math.round(accuracy)} m`)}
      {row(text('Steigung'), grade === null ? text('unbekannt') : `${grade < 0 ? '−' : '+'}${decimal(Math.abs(grade) * 100, 1)} % ±${decimal(gradeSigma * 100, 1)}`)}
      {row(text('Strecke für {x}', { x: headline(run, cfg).label }), `${Math.round(meters)} m`)}
      {altitude !== null && row(text('Höhe über dem Meer'), `${Math.round(altitude)} m`)}
      {thin !== null && row(text('Dichtehöhe'), `${Math.round(thin / 10) * 10} m`)}
    </View>
  );
}

function Big({ value, unit }) {
  const { C } = useTheme();
  return (
    <View style={styles.bigRow}>
      <Text style={[styles.big, { color: C.ink }]} numberOfLines={1} adjustsFontSizeToFit maxFontSizeMultiplier={1.1}>{value}</Text>
      <Text style={{ color: C.soft, fontSize: 24, fontWeight: '600' }}>{unit}</Text>
    </View>
  );
}

/** Bestwerte zum Wischen: Zeiten, Maxima, kürzeste Wege und Fahrzeugdaten. Leere Seiten fehlen. */
function BestCard({ runs: allRuns, drives: allDrives, cfg }) {
  const all = [...allRuns, ...allDrives];
  if (!all.length) return null;
  // Demos zählen nur, solange es nichts anderes gibt
  const demo = all.every((x) => x.demo);
  const fits = (x) => !x.demo === !demo;
  const runs = allRuns.filter((r) => fits(r) && !problem(r));
  const max = maximaOf(runs, allDrives.filter(fits));
  const times = bestValues(runs, cfg).filter(([x]) => !x.brakes);
  const ways = cfg.splits.map((x) => [x, Math.min(...runs.map((r) => wayOf(r, x, cfg)).filter((w) => w !== null))]).filter(([, w]) => Number.isFinite(w));
  const force = (label, v) => ({ label: text(label), value: v > 0 ? decimal(v, 2) : '–', unit: v > 0 ? 'g' : '' });
  const pages = [
    ['Bestzeiten', times.map(([x, t]) => ({ label: x.label, value: sec(t.seconds), unit: 's' }))],
    ['Maxima', [
      { label: text('Max. Tempo'), value: Math.floor(toUnit(max.speed)), unit: unitName() }, force('Beschleunigung', max.gas), force('Verzögerung', max.brake),
      force('Querkraft', max.side),
    ]],
    ['Kürzeste Wege', ways.map(([x, w]) => ({ label: x.label, value: decimal(w, 1), unit: 'm' }))],
    ['Fahrzeugdaten', obdPeakTiles(max.obd)],
  ].filter(([, items]) => items.length);
  return (
    <SwipeCard
      pages={pages.map(([name, items]) => [
        `${text(name)}${demo ? ` (${text('Demo')})` : ''}`, <Tiles key={name} inner columns={columnsFor(items.length)} items={items} />,
      ])} />
  );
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
      state: record ? 'best' : 'done', title: text(record ? 'Neuer Bestwert' : 'Lauf fertig'), value: headlineValue(finished, cfg),
      unit: headlineUnit(finished, cfg), label: `${split.label} ${unitName()}`,
      detail: record ? text('{x} besser als bisher', { x: amount }) : comparison(finished, runs, cfg),
    };
  }
  const { main } = cfg;
  const target = bestRun(main, counted(runs), cfg);
  const value = target && splitText(main, timingFor(target, main, cfg));
  const known = text(main.brakes ? 'Kürzester Bremsweg' : 'Bisherige Bestzeit');
  if (running) return { state: 'running', title: texts.title, detail: texts.detail, label: value ? `${known}: ${value}` : `${main.label} ${unitName()}` };
  const [number, unit] = value ? value.split(' ') : ['–', main.brakes ? 'm' : 's'];
  return {
    state: off ? 'off' : texts.canGo ? 'ready' : 'wait', title: texts.title, detail: texts.detail, value: number, unit,
    label: value ? `${known}, ${main.label}` : `${main.label} ${unitName()}`,
  };
}

export function MeasurePage({ texts, accuracy, gps, off, running, live, finished, runs: all, drives, cfg, onOpen, onToggle }) {
  const { C, s } = useTheme();
  const runs = runsOf(all, cfg);
  const run = runs[0];
  return (
    <>
      <Page tab bottom={90}>
        <StateCard {...mainCard({ texts, off, running, finished, runs, cfg })} accuracy={accuracy} gps={GPS_KINDS[gps]?.label} live={off ? null : live} />
        {!off && <LiveView live={live} />}
        {/* Während des Laufs zählt nur, was gerade passiert */}
        {!running && run && (
          <Pressable accessibilityRole="button" accessibilityLabel={text('Letzter Lauf, Einzelheiten öffnen')} onPress={() => onOpen(run)} style={s.card}>
            <View style={styles.between}>
              <Text style={[s.strong, { flex: 1 }]}>{text(run.demo ? 'Demo' : 'Letzter Lauf')}, {headline(run, cfg).label}</Text>
              <Text style={s.number}>{headlineValue(run, cfg)} {headlineUnit(run, cfg)}</Text>
              <Icon name="next" color={C.soft} size={20} />
            </View>
            {/* Steht sonst schon in der Hauptkarte */}
            {finished?.time !== run.time && <Comparison run={run} runs={runs} cfg={cfg} />}
            <Curve run={run} runs={runs} cfg={cfg} />
          </Pressable>
        )}
        {!running && !run && <View style={s.card}><Text style={s.soft}>{text('Nach dem ersten Lauf stehen hier Kurve und Bestwerte.')}</Text></View>}
        {!running && <BestCard runs={runs} drives={runsOf(drives, cfg)} cfg={cfg} />}
      </Page>
      {/* Eigener Provider: Sein unterer Rand schließt die Reiterleiste ein */}
      <SafeAreaProvider style={styles.footer} pointerEvents="box-none">
        <Footer><GlassButton primary={off} label={text(off ? 'Messung starten' : 'Messung beenden')} onPress={onToggle} /></Footer>
      </SafeAreaProvider>
    </>
  );
}

/** Alles in Kacheln: oben Tacho oder G-Kreis, darunter die aktuellen Werte mit dem Maximum des Profils. */
export function SpeedPage({ live: source, max, demo, onReset }) {
  const { s } = useTheme();
  const live = useLive(source);
  const extra = obdTiles(live, max.obd ?? {});
  return (
    <SafeAreaProvider style={{ flex: 1 }}>
      {/* Rollt nur, wenn auf kleinen iPhones viele Fahrzeugdaten gewählt sind */}
      <ScrollView
        contentContainerStyle={{ flexGrow: 1, paddingTop: BAND + 8, paddingHorizontal: 16, gap: 8 }} contentInsetAdjustmentBehavior="never"
        alwaysBounceVertical={false}>
        <DialCard live={live} max={max.speed} />
        <Tiles items={forceTiles(live, max)} />
        {extra.length > 0 && <Tiles columns={columnsFor(extra.length)} items={extra} />}
        <Bottom>
          {demo
            ? <View style={styles.reset}><Text style={s.soft}>{text('Demo')}</Text></View>
            : <Pressable accessibilityRole="button" onPress={onReset} style={styles.reset}><Text style={s.link}>{text('Maxima zurücksetzen')}</Text></Pressable>}
        </Bottom>
      </ScrollView>
    </SafeAreaProvider>
  );
}

/** Abstand bis über die Reiterleiste. */
function Bottom({ children }) {
  const { bottom } = useSafeAreaInsets();
  return <View style={{ paddingBottom: bottom }}>{children}</View>;
}

/** Höchste Fahrzeugdaten eines Laufs oder einer Fahrt, nichts ohne OBD-Adapter. */
function CarData({ high = {} }) {
  const { s } = useTheme();
  const items = obdPeakTiles(high);
  if (!items.length) return null;
  return (
    <View style={[s.card, { gap: 12, paddingHorizontal: 14, paddingVertical: 16 }]}>
      <Text accessibilityRole="header" style={[s.strong, { paddingHorizontal: 6 }]}>{text('Fahrzeugdaten, Maximum')}</Text>
      <Tiles inner columns={columnsFor(items.length)} items={items} />
    </View>
  );
}

const endOf = (entry) => entry.time + (entry.seconds ?? 0) * 1000;
const distanceText = (meters) => (meters < 1000 ? `${Math.round(meters)} m` : `${decimal(toUnit(meters / 1000), 1)} ${unitName() === 'mph' ? 'mi' : 'km'}`);
const span = (drive) => text('{x} Uhr', { x: [...new Set([clock(drive), clock({ time: endOf(drive) })])].join('–') });
export const driveTitle = (drive) => date(drive);

function DriveRow({ drive, first, cfg, avatar, onPress, onDelete }) {
  const { C, s } = useTheme();
  const car = carOf(drive, cfg);
  return (
    <SwipeRow label={text('Fahrt')} onDelete={onDelete}>
      {(actions, press) => (
        <Pressable
          {...actions} accessibilityRole="button" onPress={press(onPress)}
          style={({ pressed }) => [s.row, { minHeight: 60 }, !first && s.divider, pressed && { opacity: 0.5 }]}>
          {avatar && <View accessible accessibilityLabel={car ? carName(car) : text('Gast')}><Avatar car={car} size={34} /></View>}
          <View style={{ flex: 1 }}>
            <View style={{ flexDirection: 'row', alignItems: 'center', gap: 6 }}>
              <Icon name="route" color={C.blue} size={18} />
              <Text style={s.strong}>{text('Fahrt')}</Text>
            </View>
            <Text numberOfLines={1} style={[s.soft, { fontSize: 14 }]}>{span(drive)}{drive.demo ? `, ${text('Demo')}` : ''}</Text>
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
export function DriveDetails({ drive, runs, cfg: settings, onMap, onOpen, onDelete, onCar }) {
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
  const data = useMemo(() => (points?.length > 1 ? driveChannels(points, drive.obd) : null), [points]);
  const { max, seconds, meters, climb } = drive;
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
    <Page>
      <View style={s.card}>
        <Text style={s.strong}>{text('Fahrt')}, {span(drive)}</Text>
        <Big value={big} unit={unit} />
        {data && <Charts data={data} step={data.step} />}
      </View>
      {data && (
        <Pressable accessibilityRole="button" accessibilityLabel={text('Karte groß öffnen')} onPress={() => onMap(points)} style={styles.map}>
          <TrackMap track={points} height={220} />
        </Pressable>
      )}
      {inside.length > 0 && (
        <View style={s.list}>
          {inside.map((r, i) => (
            <Pressable key={r.time} accessibilityRole="button" onPress={() => onOpen(r)} style={[s.row, i > 0 && s.divider]}>
              <Text style={[s.text, { flex: 1 }]}>{headline(r, cfg).label} {unitName()}</Text>
              <Text style={s.number}>{headlineValue(r, cfg)} {headlineUnit(r, cfg)}</Text>
              <Icon name="next" color={C.soft} size={20} />
            </Pressable>
          ))}
        </View>
      )}
      <CarData high={max.obd} />
      <View style={s.list}>
        {row(text('Dauer'), duration(seconds), true)}
        {row(text('Durchschnitt'), `${shown((meters / Math.max(1, seconds)) * 3.6)} ${unitName()}`)}
        {row(text('Max. Tempo'), `${shown(max.speed)} ${unitName()}`)}
        {row(text('Beschleunigung'), `${decimal(max.gas, 2)} g`)}
        {row(text('Verzögerung'), `${decimal(max.brake, 2)} g`)}
        {row(text('Querkraft'), `${decimal(max.side, 2)} g`)}
        {row(text('Bergauf'), `${climb} m`)}
      </View>
      {(car || cfg.cars.length > 0) && (
        <View style={s.list}>
          {car && <View style={[s.row, { minHeight: 56 }]}><Avatar car={car} size={34} /><Text style={[s.strong, { flex: 1 }]}>{carName(car)}</Text></View>}
          {cfg.cars.length > 0 && <LinkRow first={!car} label={text(car ? 'Auto neu zuordnen' : 'Auto zuordnen')} onPress={() => onCar(drive)} />}
        </View>
      )}
      <View style={s.list}><LinkRow first danger label={text('Diese Fahrt löschen')} onPress={() => onDelete(drive)} /></View>
    </Page>
  );
}

export function RunsPage({ runs: all, drives: allDrives, cfg: settings, onOpen, onDelete, onOpenDrive, onDeleteDrive, onImport }) {
  const { C, s } = useTheme();
  const [everything, setEverything] = useState(false);
  const { range } = settings;
  const cfg = inRuns(settings);
  const mine = everything ? all : runsOf(all, cfg);
  // Mit festem Bereich nur Läufe, die ihn enthalten. Fahrten haben keinen Bereich und stehen nur bei „Min–Max“.
  const runs = range ? mine.filter((r) => timingFor(r, range, cfg)) : mine;
  const drives = range ? [] : allDrives;
  // Fahrten und Läufe zusammen, neueste zuerst. Ein Lauf steht über der Fahrt, zu der er gehört.
  const entries = [...runs, ...(everything ? drives : runsOf(drives, cfg)).map((d) => ({ ...d, drive: d }))]
    .sort((a, b) => endOf(b) - endOf(a) || (a.drive ? 1 : 0) - (b.drive ? 1 : 0));
  return (
    <Page tab>
      <Chips value={everything} onChange={setEverything} choices={[[false, text(activeCar(cfg) ? 'Dieses Auto' : 'Gast')], [true, text('Alle Läufe')]]} />
      <BestCard runs={mine} drives={everything ? allDrives : runsOf(allDrives, cfg)} cfg={cfg} />
      {!entries.length && (
        <View style={s.card}>
          <Text style={s.soft}>
            {mine.length ? text('Kein Lauf enthält {x} {u}.', { x: range.label, u: unitName() }) : text('Noch keine Läufe. Starte auf der Seite „Messen“.')}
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
              <SwipeRow key={r.time} label={text('Lauf {x}', { x: range?.label ?? reach(r) })} onDelete={() => onDelete(r)}>
                {(actions, press) => (
                  <Pressable
                    {...actions} accessibilityRole="button" onPress={press(() => onOpen(r))}
                    style={({ pressed }) => [s.row, { minHeight: 60 }, i > 0 && s.divider, pressed && { opacity: 0.5 }]}>
                    {everything && (
                      <View accessible accessibilityLabel={r.car ? carName(carOf(r, cfg)) : text('Gast')}><Avatar car={carOf(r, cfg)} size={34} /></View>
                    )}
                    <View style={{ flex: 1 }}>
                      <Text style={s.strong}>{range ? range.label : `${reach(r)} ${unitName()}`}</Text>
                      <Text numberOfLines={1} style={[s.soft, { fontSize: 14 }]}>{text('{x} Uhr', { x: clock(r) })}{r.demo ? `, ${text('Demo')}` : ''}</Text>
                    </View>
                    {(range ? isBest(r, all, cfg) : isBestAnywhere(r, all, cfg)) && <Text style={{ color: C.good, fontSize: 14, fontWeight: '600' }}>{text('Bestwert')}</Text>}
                    {problem(r) && <Text style={[s.soft, { fontSize: 14 }]}>{text('Ungültig')}</Text>}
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
      <View style={[s.list, { marginTop: 10 }]}><LinkRow first label={text('Datei einlesen')} onPress={onImport} /></View>
      <Text style={[s.soft, styles.hint]}>{text('CSV aus Nullhundert, auch von Android, oder GPX.')}</Text>
    </Page>
  );
}

/** Zeiten in 10er-Schritten, erst auf Wunsch. */
function Steps({ run }) {
  const { s } = useTheme();
  const [open, setOpen] = useState(false);
  const list = steps(run);
  if (list.length < 3) return null;
  if (!open) return <View style={s.list}><LinkRow first label={text('Zeiten in 10er-Schritten')} onPress={() => setOpen(true)} /></View>;
  const rollout = withRollout(run);
  const rows = rollout === null ? list : [...list, [`${makeSplit(0, 100).label} (1 ft)`, rollout]];
  const half = Math.ceil(rows.length / 2);
  return (
    <View style={[s.card, { flexDirection: 'row', gap: 24 }]}>
      {[rows.slice(0, half), rows.slice(half)].map((part, side) => (
        <View key={side} style={{ flex: 1 }}>
          {part.map(([label, seconds], i) => (
            <View key={label} style={[styles.step, i > 0 && s.divider]}>
              <Text style={s.soft}>{label}</Text>
              <Text style={[s.text, tabular]}>{sec(seconds)} s</Text>
            </View>
          ))}
        </View>
      ))}
    </View>
  );
}

/** Blatt mit den Einzelheiten eines Laufs. */
export function RunDetails({ run, runs, cfg: settings, onDelete, onCar, onLoad, onMap }) {
  const { C, s } = useTheme();
  const [picked, setPicked] = useState(null); // angetippter Abschnitt, er bestimmt die große Zahl und die Diagramme
  const cfg = picked ? { ...settings, main: picked } : inRuns(settings);
  const shownKey = headline(run, cfg).key;
  const car = carOf(run, cfg);
  return (
    <Page>
      <View style={s.card}>
        <Text style={s.strong}>{headline(run, cfg).label} {unitName()}</Text>
        <Big value={headlineValue(run, cfg)} unit={headlineUnit(run, cfg)} />
        <Comparison run={run} runs={runs} cfg={cfg} />
        <Weather run={run} />
        <RunCharts key={`${run.time} ${shownKey}`} run={run} runs={runs} cfg={cfg} />
      </View>
      <View style={s.list}>
        {timings(run, cfg).map(([x, t], i) => (
          <Pressable
            key={x.key} accessibilityRole="radio" accessibilityState={{ selected: x.key === shownKey }} onPress={() => setPicked(x)}
            style={[s.row, i > 0 && s.divider]}>
            <Text style={[s.text, { flex: 1 }, x.key === shownKey && { color: C.blue, fontWeight: '600' }]}>{x.label} {unitName()}</Text>
            <Text style={s.number}>{x.brakes ? `${splitText(x, t)}  ` : ''}{sec(t.seconds)} s</Text>
            <Text style={[s.soft, tabular, { minWidth: 46, textAlign: 'right' }]}>
              {t.sigma === undefined ? '' : `±${sec(t.sigma * 2)}`}
            </Text>
          </Pressable>
        ))}
      </View>
      {timings(run, cfg).length > 1 && <Text style={[s.soft, styles.hint]}>{text('Antippen zeigt den Abschnitt oben und im Diagramm.')}</Text>}
      {timings(run, cfg).some(([x]) => usesRollout(x, cfg)) && (
        <Text style={[s.soft, styles.hint]}>{text('Zeiten ab 0 mit 1-ft-Rollout')}</Text>
      )}
      <Steps run={run} />
      {run.track && (
        <Pressable accessibilityRole="button" accessibilityLabel={text('Karte groß öffnen')} onPress={() => onMap(run.track)} style={styles.map}>
          <TrackMap track={run.track} height={190} />
        </Pressable>
      )}
      <CarData high={obdPeaks(run)} />
      <Quality run={run} cfg={cfg} />
      <PowerCard run={run} runs={runs} cfg={cfg} onLoad={onLoad} />
      {(car || cfg.cars.length > 0) && (
        <View style={s.list}>
          {car && (
            <View style={{ paddingVertical: 14, gap: 2 }}>
              <Text style={s.strong}>{carName(car)}</Text>
              <Text style={s.soft}>{[specText(current(car)), car.mod && (car.mod.note || text('Umgebaut'))].filter(Boolean).join(' · ')}</Text>
              {car.zero ? <Text style={s.soft}>{text('0–100 laut Hersteller: {x} s', { x: decimal(car.zero, 1) })}</Text> : null}
            </View>
          )}
          {cfg.cars.length > 0 && <LinkRow first={!car} label={text(car ? 'Auto neu zuordnen' : 'Auto zuordnen')} onPress={() => onCar(run)} />}
        </View>
      )}
      <View style={s.list}><LinkRow first danger label={text('Diesen Lauf löschen')} onPress={() => onDelete(run)} /></View>
    </Page>
  );
}

function SwitchRow({ label, value, onChange, first }) {
  const { C, s } = useTheme();
  return (
    <View style={[s.row, { minHeight: 56 }, !first && s.divider]}>
      <Text style={[s.text, { flex: 1 }]}>{label}</Text>
      <Switch
        accessibilityLabel={label} value={value} onValueChange={onChange} style={styles.switch}
        trackColor={{ true: C.button, false: C.off }} />
    </View>
  );
}

const maxSpeed = () => Math.floor(toUnit(MAX_SPEED));

/** Prüft die Eingabe für einen eigenen Abschnitt, null heißt ungültig. */
export function readSplit({ from, to }) {
  const a = /^\d+$/.test(from) ? Number(from) : NaN;
  const b = /^\d+$/.test(to) ? Number(to) : NaN;
  return Math.max(a, b) <= maxSpeed() && Math.abs(a - b) >= MIN_SPAN ? makeSplit(fromUnit(a), fromUnit(b)) : null;
}

/** Blatt für einen eigenen Abschnitt. draft = { from, to, error } */
export function NewSplit({ draft, onChange }) {
  const { C, s } = useTheme();
  const field = (label, key, first) => (
    <View style={[s.row, { minHeight: 56 }, !first && s.divider]}>
      <Text style={[s.text, { flex: 1 }]}>{label}</Text>
      <TextInput
        accessibilityLabel={text('{x} in {u}', { x: label })} value={draft[key]} autoFocus={first} keyboardType="number-pad" maxLength={3}
        onChangeText={(value) => onChange({ ...draft, [key]: value, error: false })}
        placeholder={first ? '0' : '100'} placeholderTextColor={C.soft} style={[styles.input, { color: C.ink }]} />
      <Text style={s.soft}>{unitName()}</Text>
    </View>
  );
  return (
    <Page keyboardShouldPersistTaps="handled">
      <View style={s.list}>
        {field(text('Start'), 'from', true)}
        {field(text('Ziel'), 'to', false)}
      </View>
      {draft.error && (
        <Text accessibilityLiveRegion="assertive" style={[s.soft, styles.hint, { color: C.bad }]}>
          {text('Start und Ziel müssen mindestens {x} {u} auseinanderliegen und dürfen höchstens {y} {u} betragen.', { x: MIN_SPAN, y: maxSpeed() })}
        </Text>
      )}
      <Text style={[s.soft, styles.hint]}>{text('Ist das Ziel kleiner als der Start, misst die App den Bremsweg.')}</Text>
    </Page>
  );
}

export function SettingsPage({ cfg, onChange, off, onDemo, onNew, onSignal, garage, devices }) {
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
    <Page tab>
      <Text accessibilityRole="header" style={[s.heading, { marginTop: 0 }]}>{text('Garage')}</Text>
      <Garage cfg={cfg} {...garage} />

      <DeviceSettings cfg={cfg} {...devices} />

      <Text accessibilityRole="header" style={s.heading}>{text('Abschnitte')}</Text>
      <View style={s.list}>
        {splits.map((x, i) => {
          const isMain = x.key === main.key;
          return (
            <SwipeRow key={x.key} label={x.label} disabled={splits.length < 2} onDelete={() => remove(x)}>
              {(actions, press) => (
                <Pressable
                  {...actions} accessibilityRole="radio" accessibilityState={{ selected: isMain }} onPress={press(() => onChange({ main: x }))}
                  style={[s.row, i > 0 && s.divider]}>
                  <Text style={[s.text, { flex: 1 }, isMain && { fontWeight: '600' }]}>{x.label} {unitName()}</Text>
                  {isMain && <Text style={{ color: C.blue, fontSize: 15, fontWeight: '600' }}>{text('Ziel beim Messen')}</Text>}
                </Pressable>
              )}
            </SwipeRow>
          );
        })}
        <LinkRow label={text('Eigenen Abschnitt anlegen')} onPress={onNew} />
      </View>
      <Text style={[s.soft, styles.hint]}>{text('Alle Abschnitte werden immer gemessen. Der angetippte steht beim Messen groß da, nach links wischen löscht.')}</Text>

      <Text accessibilityRole="header" style={s.heading}>{text('Einheit')}</Text>
      <Chips choices={UNITS} value={cfg.unit} onChange={(unit) => onChange({ unit })} />

      <View style={[s.list, { marginTop: 10 }]}>
        <SwitchRow first label={text('1-ft-Rollout')} value={cfg.rollout} onChange={(rollout) => onChange({ rollout })} />
      </View>
      <Text style={[s.soft, styles.hint]}>{text('Zeiten ab 0 zählen erst nach den ersten 30 cm.')}</Text>

      <Text accessibilityRole="header" style={s.heading}>{text('Anzeige beim Messen')}</Text>
      <View style={s.list}>
        {SIGNALS.map(([key, name], i) => (
          <Pressable
            key={key} accessibilityRole="radio" accessibilityState={{ selected: cfg.signal === key }} onPress={() => onSignal(key)}
            style={[s.row, i > 0 && s.divider]}>
            <Text style={[s.text, { flex: 1 }, cfg.signal === key && { fontWeight: '600' }]}>{text(name)}</Text>
            {cfg.signal === key && <Icon name="check" color={C.blue} size={22} />}
          </Pressable>
        ))}
      </View>
      <Text style={[s.soft, styles.hint]}>{text('Rot heißt außerhalb des Messbereichs, orange darin, grün Ziel erreicht. Antippen zeigt eine Probe.')}</Text>

      <Text accessibilityRole="header" style={s.heading}>{text('Im Auto')}</Text>
      <View style={s.list}>
        <SwitchRow first label={text('Zeiten ansagen')} value={cfg.voice} onChange={(voice) => onChange({ voice })} />
        <SwitchRow label={text('Tempo und G-Kräfte in CarPlay')} value={cfg.carLive} onChange={(carLive) => onChange({ carLive })} />
        <SwitchRow label={text('Startklar bleiben')} value={cfg.standby} onChange={(standby) => onChange({ standby })} />
      </View>
      <Text style={[s.soft, styles.hint]}>{text('Mit CarPlay oder offener Uhr-App lässt sich die Messung nach dem Verlassen noch 30 Minuten über Widget und Uhr starten.')}</Text>

      <Text accessibilityRole="header" style={s.heading}>{text('Im Stand beenden nach Minuten')}</Text>
      <Chips
        value={cfg.idleMinutes} onChange={(idleMinutes) => onChange({ idleMinutes })}
        choices={IDLE_CHOICES.map((m) => (m ? [m, `${m}`, text('{x} Minuten', { x: m })] : [m, text('Nie')]))} />

      <Text accessibilityRole="header" style={s.heading}>{text('Sprache')}</Text>
      <Chips
        value={cfg.language} onChange={(language) => onChange({ language })}
        choices={LANGUAGES.map(([key, name]) => [key, key === 'auto' ? text(name) : name])} />

      {off && <View style={[s.list, { marginTop: 10 }]}><LinkRow first label={text('Demo im Stand abspielen')} onPress={onDemo} /></View>}
      <Text style={[s.soft, styles.hint]}>{text('Nur dort testen, wo es erlaubt und die Strecke frei ist.')}</Text>
      <Text style={[s.soft, styles.hint]}>{text('Wetter vom DWD. Dafür geht der auf 10 km gerundete Ort an Bright Sky.')}</Text>
    </Page>
  );
}

const styles = StyleSheet.create({
  page: { paddingHorizontal: 16, paddingTop: 8, gap: 12 },
  bigRow: { flexDirection: 'row', alignItems: 'baseline', gap: 8 },
  big: { fontSize: 88, fontWeight: '700', letterSpacing: -3.5, flexShrink: 1, ...tabular },
  power: { fontSize: 40, fontWeight: '700', letterSpacing: -1, ...tabular },
  between: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  hint: { paddingHorizontal: 4, fontSize: 14 },
  step: { minHeight: 40, flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  map: { borderRadius: 24, overflow: 'hidden' },
  switch: { alignSelf: 'center' }, // React Native setzt sonst flex-start
  reset: { minHeight: 44, justifyContent: 'center', alignSelf: 'center' },
  input: { width: 90, minHeight: 48, fontSize: 20, textAlign: 'right', ...tabular },
  footer: { position: 'absolute', left: 0, right: 0, bottom: 0, height: 190, justifyContent: 'flex-end' },
});
