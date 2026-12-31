// Werkzeuge unter „Analyse“: Liste und drei Blätter. Gerechnet wird in werkzeuge.js.
import { useState } from 'react';
import { ActivityIndicator, Alert, Pressable, StyleSheet, Text, TextInput, View } from 'react-native';
import { Chips, Icon, LinkRow, tabular, useTheme } from './anzeige';
import { DRIVES, activeCar, current, parse, toPs } from './garage';
import { inKw, powerName, turnPower } from './einheit';
import { stateText } from './geraeteseiten';
import { date, headline, headlineUnit, headlineValue, sec } from './laeufe';
import { codeParts } from './motortext';
import { choose } from './rahmen';
import { decimal, t } from './sprache';
import { levelInput, powerFromTime } from './werkzeuge';

export const TOOLS = {
  level: ['Korrigierte Zeit', 'Auf 0 % Steigung umrechnen'],
  power: ['Motorleistung', 'Aus einer Fahrt oder einer Zeit berechnen'],
  codes: ['Fehlerspeicher', 'Mit OBD-Adapter auslesen und löschen'],
};

export function ToolList({ onOpen }) {
  const { C, s } = useTheme();
  return (
    <View style={s.list}>
      {Object.entries(TOOLS).map(([key, [name, detail]], i) => (
        <Pressable key={key} accessibilityRole="button" onPress={() => onOpen(key)} style={[s.row, { minHeight: 68 }, i > 0 && s.divider]}>
          <View style={{ flex: 1 }}>
            <Text style={s.strong}>{t(name)}</Text>
            <Text style={[s.soft, { fontSize: 15 }]}>{t(detail)}</Text>
          </View>
          <Icon name="next" color={C.soft} size={20} />
        </Pressable>
      ))}
    </View>
  );
}

const Hint = ({ children }) => {
  const { s } = useTheme();
  return <Text style={[s.soft, styles.hint]}>{children}</Text>;
};

function Input({ label, unit, value, onChange, first, placeholder }) {
  const { C, s } = useTheme();
  return (
    <View style={[s.row, { minHeight: 56 }, !first && s.divider]}>
      <Text style={[s.text, { flex: 1 }]}>{label}</Text>
      <TextInput
        accessibilityLabel={t('{x} in {y}', { x: label, y: unit })} value={value} onChangeText={onChange} keyboardType="decimal-pad" maxLength={7}
        placeholder={placeholder} placeholderTextColor={C.soft} style={[styles.input, { color: C.ink }]} />
      <Text style={[s.soft, { minWidth: 22 }]}>{unit}</Text>
    </View>
  );
}

function Pick({ label, value, first, onPress }) {
  const { C, s } = useTheme();
  return (
    <Pressable accessibilityRole="button" accessibilityLabel={`${label}: ${value}`} onPress={onPress} style={[s.row, { minHeight: 56 }, !first && s.divider]}>
      <Text style={[s.text, { flex: 1 }]}>{label}</Text>
      <Text style={[s.link, tabular]}>{value}</Text>
      <Icon name="next" color={C.soft} size={20} />
    </Pressable>
  );
}

function Result({ title, value, unit, detail, onPress }) {
  const { C, s } = useTheme();
  return (
    <Pressable disabled={!onPress} onPress={onPress} accessible accessibilityLiveRegion="polite" style={[s.card, { gap: 3 }]}>
      <Text style={s.strong}>{title}</Text>
      <Text style={[styles.result, tabular, { color: C.ink }]}>{value}<Text style={{ fontSize: 22 }}> {unit}</Text></Text>
      {detail && <Text style={s.text}>{detail}</Text>}
    </Pressable>
  );
}

const inRange = (v, low, high) => v !== null && v >= low && v <= high;

/** Auswahl des Abschnitts, nur Beschleunigungen. */
function useSplit(cfg) {
  const rising = cfg.splits.filter((x) => !x.brakes && !x.meters);
  const [key, setKey] = useState(null);
  const split = rising.find((x) => x.key === key) ?? rising.find((x) => x.key === '0-100') ?? rising[0];
  const row = split && (
    <Pick
      first label={t('Abschnitt')} value={split.title}
      onPress={() => choose(t('Abschnitt'), rising.map((x) => ({ title: x.title, selected: x.key === split.key, onPress: () => setKey(x.key) })))} />
  );
  return [split, row ?? <Text style={[s0.empty]}>{t('In den Einstellungen ist ein Beschleunigungsabschnitt anzulegen.')}</Text>];
}

/** Korrigierte Zeit aus gemessener Zeit und Steigung. */
export function LevelTool({ cfg }) {
  const { s } = useTheme();
  const [split, splitRow] = useSplit(cfg);
  const [time, setTime] = useState('');
  const [slope, setSlope] = useState('');
  const [down, setDown] = useState(false);
  const seconds = parse(time);
  const percent = parse(slope);
  const ready = split && inRange(seconds, 0.5, 200) && inRange(percent, 0, 30);
  const level = ready ? levelInput({ from: split.from, to: split.to, seconds, grade: ((down ? -1 : 1) * percent) / 100 }) : null;
  const off = level === null ? 0 : level - seconds;
  return (
    <>
      <View style={s.list}>
        {splitRow}
        <Input label={t('Gemessene Zeit')} unit="s" value={time} onChange={setTime} placeholder={decimal(4.5, 1)} />
        <Input label={t(down ? 'Gefälle' : 'Steigung')} unit="%" value={slope} onChange={setSlope} placeholder={decimal(1.5, 1)} />
      </View>
      <Chips value={down} onChange={setDown} choices={[[false, t('Bergauf')], [true, t('Bergab')]]} />
      {level !== null && (
        <Result
          title={t('Korrigierte Zeit')} value={sec(level)} unit="s"
          detail={Math.abs(off) < 0.005 ? t('Kein Unterschied zur gemessenen Zeit') : t(off < 0 ? '{x} s schneller als gemessen' : '{x} s langsamer als gemessen', { x: sec(Math.abs(off)) })} />
      )}
      {ready && level === null && <Hint>{t('Zeit und Steigung sind nicht plausibel.')}</Hint>}
      <Hint>{t('Basiert auf einem typischen Beschleunigungsverlauf. Für gemessene Fahrten steht die korrigierte Zeit auf Basis des realen Verlaufs in den Fahrtdetails.')}</Hint>
    </>
  );
}

const roundPs = (kw) => Math.round(toPs(kw) / 5) * 5;
const round5 = (kw) => Math.round(kw / 5) * 5;

/** Leistung aus einem gespeicherten Lauf oder einer eingetippten Zeit. runs = Läufe des Profils, card(run) zeichnet die Schätzung eines Laufs. */
export function PowerTool({ cfg, runs, card }) {
  const { s } = useTheme();
  const car = activeCar(cfg);
  const rising = runs.filter((r) => !headline(r, cfg).brakes && !headline(r, cfg).meters).slice(0, 20);
  const [typed, setTyped] = useState(!rising.length);
  const [time, setTime] = useState(null);
  const [split, splitRow] = useSplit(cfg);
  const kgOfCar = car && current(car).kg;
  const [kg, setKg] = useState(kgOfCar ? String(Math.round(kgOfCar)) : '');
  const [drive, setDrive] = useState(car?.drive ?? null);
  const [seconds, setSeconds] = useState('');
  const run = rising.find((r) => r.time === time) ?? rising[0];
  const about = (r) => `${headline(r, cfg).label}, ${headlineValue(r, cfg)} ${headlineUnit(r, cfg)}`;
  const input = split && { from: split.from, to: split.to, seconds: parse(seconds), kg: parse(kg), drive, electric: car?.fuel === 'E' };
  const ready = split && inRange(input.seconds, 0.5, 200) && inRange(input.kg, 100, 10000);
  const found = ready ? powerFromTime(input) : null;
  const both = found && [`${roundPs(found.low)}–${roundPs(found.high)} PS`, `${round5(found.low)}–${round5(found.high)} kW`];
  if (both && inKw()) both.reverse();
  return (
    <>
      <Chips value={typed} onChange={setTyped} choices={[[false, t('Aus einer Fahrt')], [true, t('Aus einer Zeit')]]} />
      {!typed && !run && <View style={s.card}><Text style={s.soft}>{t('Auswahl nach der ersten Messfahrt verfügbar.')}</Text></View>}
      {!typed && run && (
        <>
          <View style={s.list}>
            <Pick first label={date(run)} value={about(run)} onPress={() => choose(t('Fahrt auswählen'), rising.map((r) => ({ title: about(r), detail: date(r), selected: r.time === run.time, onPress: () => setTime(r.time) })))} />
          </View>
          {card(run)}
        </>
      )}
      {typed && (
        <>
          <View style={s.list}>
            {splitRow}
            <Input label={t('Zeit')} unit="s" value={seconds} onChange={setSeconds} placeholder={decimal(4.5, 1)} />
            <Input label={t('Gewicht mit Fahrer')} unit="kg" value={kg} onChange={setKg} placeholder="1500" />
          </View>
          <Chips value={drive} onChange={(d) => setDrive(d === drive ? null : d)} choices={DRIVES.map(([key, name]) => [key, t(name)])} />
          {found && <Result title={t('Geschätzte Motorleistung')} value={(inKw() ? round5 : roundPs)(found.kw)} unit={powerName()} onPress={turnPower} detail={`${inKw() ? `${roundPs(found.kw)} PS` : `${round5(found.kw)} kW`}, ${both[0]} (${both[1]})`} />}
          {ready && !found && <Hint>{t('Die Zeit ist für dieses Fahrzeuggewicht nicht plausibel.')}</Hint>}
          {split?.from < 80 && <Hint>{t('Aus dem Stand entscheidet auch der Grip. Mit 100 - 200 wird es deutlich genauer.')}</Hint>}
          <Hint>{t('Fahrzeuggewicht laut Zulassungsbescheinigung Teil I, Feld G (einschließlich Fahrer). Die Berechnung setzt eine ebene Strecke voraus.')}</Hint>
        </>
      )}
    </>
  );
}

const EXAMPLE = { stored: ['P0299'], pending: ['P0171'], permanent: [] };

/** Fehlerspeicher. device = OBD-Adapter mit den zuletzt gelesenen Fehlern, onSave(Felder) merkt sie sich. */
export function CodesTool({ device, status, radio, off, onSave, onConnect }) {
  const { C, s } = useTheme();
  const [busy, setBusy] = useState(false);
  const [example, setExample] = useState(null);
  const connected = status?.state === 'on';
  const known = example ?? (device?.codes ? { stored: device.codes, pending: device.pending ?? [], permanent: device.permanent ?? [] } : null);
  const keep = (codes) => onSave({ codes: codes.stored, pending: codes.pending, permanent: codes.permanent, codesAt: Date.now() });

  async function read() {
    setBusy(true);
    const codes = await radio.readCodes();
    setBusy(false);
    if (codes) keep(codes);
    else Alert.alert(t('Keine Antwort vom Fahrzeug'), t('Zündung einschalten und Vorgang wiederholen.'));
  }

  async function erase() {
    if (example) return setExample({ stored: [], pending: [], permanent: [], cleared: { time: Date.now(), codes: [...EXAMPLE.stored, ...EXAMPLE.pending] } });
    setBusy(true);
    const answer = await radio.clearCodes();
    setBusy(false);
    if (answer?.state !== 'ok') {
      return Alert.alert(t('Nicht gelöscht'), t({
        running: 'Motor abstellen, Zündung eingeschaltet lassen.', refused: 'Das Steuergerät hat das Löschen abgelehnt.',
      }[answer?.state] ?? 'Keine Antwort vom Fahrzeug. Zündung einschalten und Vorgang wiederholen.'));
    }
    const cleared = { time: Date.now(), codes: [...new Set([...known.stored, ...known.pending])] };
    const left = answer.codes ?? { stored: [], pending: [], permanent: [] };
    onSave({ codes: left.stored, pending: left.pending, permanent: left.permanent, codesAt: Date.now(), cleared });
    return undefined;
  }

  const ask = () => Alert.alert(t('Fehlerspeicher löschen?'), t('Voraussetzung: Motor aus, Zündung ein. Dabei gehen auch Diagnosedaten für die Werkstatt verloren, und die Readiness-Tests des Abgassystems werden zurückgesetzt. Vor einer Hauptuntersuchung nicht empfohlen. Die Fehlerursache wird dadurch nicht behoben.'), [
    { text: t('Abbrechen'), style: 'cancel' }, { text: t('Löschen'), style: 'destructive', onPress: erase },
  ]);

  const group = (title, codes) => codes.length > 0 && (
    <View key={title} style={{ gap: 10 }}>
      <Text accessibilityRole="header" style={s.heading}>{t(title)}</Text>
      <View style={s.list}>
        {codes.map((code, i) => {
          const [name, text] = codeParts(code);
          return (
            <View key={code} accessible style={[s.row, { minHeight: 56 }, i > 0 && s.divider]}>
              <Text style={[s.strong, tabular, { width: 72 }]}>{name}</Text>
              <Text style={[s.text, { flex: 1 }]}>{text}</Text>
            </View>
          );
        })}
      </View>
    </View>
  );

  if (!device && !example) {
    return (
      <>
        <View style={s.card}><Text style={s.text}>{t('Auslesen und Löschen gespeicherter Fehlercodes über den OBD-Adapter.')}</Text></View>
        <View style={s.list}>
          <LinkRow first label={t('OBD-Adapter verbinden')} onPress={onConnect} />
          <LinkRow label={t('Beispiel anzeigen')} onPress={() => setExample(EXAMPLE)} />
        </View>
      </>
    );
  }
  const clean = known && !known.stored.length && !known.pending.length && !known.permanent.length;
  const cleared = example ? example.cleared : device.cleared;
  return (
    <>
      <View style={[s.card, { flexDirection: 'row', alignItems: 'center', gap: 12 }]}>
        {busy ? <ActivityIndicator color={C.soft} /> : clean ? <Icon name="check" color={C.good} size={24} /> : null}
        <View style={{ flex: 1 }}>
          <Text style={s.strong}>
            {busy ? t('Vorgang läuft …') : !known ? t('Noch nicht ausgelesen') : clean ? t('Keine Fehler gespeichert')
              : t(known.stored.length + known.pending.length === 1 ? '1 Fehler' : '{x} Fehler', { x: known.stored.length + known.pending.length })}
          </Text>
          <Text style={[s.soft, { fontSize: 15 }]}>
            {example ? t('Beispiel') : [!connected && stateText('obd', status), device.codesAt && t('Ausgelesen: {x}', { x: date({ time: device.codesAt }) })].filter(Boolean).join(' · ') || t('Verbunden')}
          </Text>
        </View>
      </View>
      {known && group('Gespeichert', known.stored)}
      {known && group('Noch nicht bestätigt', known.pending)}
      {known && group('Dauerhaft', known.permanent)}
      {(example || (connected && off)) && !busy && (
        <View style={[s.list, { marginTop: 4 }]}>
          {!example && <LinkRow first label={t('Neu auslesen')} onPress={read} />}
          {known && known.stored.length + known.pending.length > 0 && <LinkRow first={!!example} danger label={t('Fehlerspeicher löschen')} onPress={ask} />}
          {example && <LinkRow first={!(known.stored.length + known.pending.length)} label={t('Beispiel beenden')} onPress={() => setExample(null)} />}
        </View>
      )}
      {connected && !off && <Hint>{t('Auslesen und Löschen sind erst nach Beenden der Messung möglich.')}</Hint>}
      {cleared && <Hint>{t('Zuletzt gelöscht: {x}, {y}', { x: date(cleared), y: cleared.codes.join(', ') })}</Hint>}
      {known?.permanent.length > 0 && <Hint>{t('Permanente Fehler werden ausschließlich vom Fahrzeug gelöscht, sobald sie nicht mehr auftreten.')}</Hint>}
      <Hint>{t('Genormter Fehlerspeicher für Motor und Abgassystem. Airbag, ABS und Komfortsysteme verfügen über eigene Speicher, die ein Werkstattgerät erfordern.')}</Hint>
    </>
  );
}

const s0 = StyleSheet.create({ empty: { paddingVertical: 16, fontSize: 17 } });

const styles = StyleSheet.create({
  hint: { paddingHorizontal: 4, fontSize: 13 },
  input: { width: 110, textAlign: 'right', fontSize: 20, fontWeight: '600', paddingVertical: 10, ...tabular },
  result: { fontSize: 40, fontWeight: '700', letterSpacing: -1 },
});
