// Zwei Fahrten nebeneinander: Zeiten, Höchstwerte, Motor und alle Kurven. Die zweite Fahrt ist überall gestrichelt.
import { useMemo, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { FORCES, Icon, LinkRow, Rule, single, tabular, useTheme } from './anzeige';
import { Mark, PairCharts, RunChips } from './diagramm';
import { obdShown, obdUnit, powerName, toPower, toUnit, turnPower, unitName } from './einheit';
import { carOf, toPs } from './garage';
import { date, marksOf, maximaOf, rolloutOf, steps, timingFor, wayOf } from './laeufe';
import { estimate } from './leistung';
import { hasEngine, headFigures } from './motor';
import { PowerCurve, engineOf, gearedRun, stateName } from './motorseite';
import { shiftName } from './motortext';
import { VALUES } from './obd';
import { decimal, t, unitText } from './sprache';
import { apart } from './startpunkt';

const number = (v, digits = 0) => decimal(v, digits).replace('-', '−');
const WORSE = ['#B35A00', '#FF9F0A'];
/** Bei diesen Werten sagt das Mittel mehr als der höchste. */
const AVERAGED = ['timing', 'mix', 'lambda', 'trimShort', 'trimLong', 'volt', 'tank', 'ethanol', 'battery', 'outside'];

/** Fahrzeugdaten, die beide Fahrten haben, soweit sie in den Einstellungen gewählt sind */
export const sharedValues = (a, b, cfg) => cfg.obdValues.filter((key) => a.obd?.[key] && b.obd?.[key]);

/** Ob sich das Fahrzeug zwischen beiden Fahrten geändert hat */
export const modified = (a, b) => JSON.stringify(a.car?.mod ?? null) !== JSON.stringify(b.car?.mod ?? null);

/** Wie gut sich beide Fahrten nach ihrem Startpunkt vergleichen lassen. null ohne Ort. */
export function placeNote(a, b) {
  const place = apart(a, b);
  if (!place) return null;
  if (!place.same) return t('Unterschiedliche Fahrtrichtungen: Steigung und Wind wirken sich verschieden aus.');
  return place.meters <= 50 ? t('Gute Vergleichbarkeit: Abstand der Startpunkte {x} m.', { x: place.meters })
    : t('Abstand der Startpunkte: {x}. Bei identischem Startpunkt ist der Vergleich genauer.', { x: place.meters >= 1000 ? `${decimal(place.meters / 1000, 1)} km` : `${place.meters} m` });
}

/** Alle Tabellen des Vergleichs als [{ key, title, unit, rows, note }], für die Ansicht und den Bericht. geared = Fahrten mit nachgerechnetem Gang, infos = Auswertung beider Motoren oder null */
export function pairTables([a, b], [ga, gb], [ia, ib], runs, cfg) {
  const motor = ia && ib;
  const changed = modified(a, b);
  const split = (x) => [x.title, timingFor(a, x, cfg)?.seconds, timingFor(b, x, cfg)?.seconds, 's', 2, false, 0.05];
  const ups = cfg.splits.filter((x) => !x.brakes);
  const downs = cfg.splits.filter((x) => x.brakes);
  const roll = (r) => (cfg.rollout ? rolloutOf(r) : 0);
  const marks = [a, b].map((r) => new Map(marksOf(r, cfg).map((x) => [x.name, { seconds: x.seconds - roll(r), kmh: x.kmh }])));
  const tens = [a, b].map((r) => new Map(steps(r).map(([label, seconds, meters]) => [label, { seconds: seconds - roll(r), meters }])));
  const high = [a, b].map((r) => maximaOf([r], [], cfg));
  const driven = (r) => {
    const found = estimate(r, runs, cfg);
    return found?.kw ? toPs(found.kw) : null;
  };
  const power = (ps) => (ps == null ? ps : toPower(ps));
  const wanted = sharedValues(a, b, cfg);
  const general = (key) => {
    const { name, unit, digits } = VALUES[key];
    const mean = AVERAGED.includes(key);
    const of = (r) => {
      const list = r.obd[key].map((p) => p[1]);
      return mean ? list.reduce((sum, v) => sum + v, 0) / list.length : Math.max(...list);
    };
    // Drehmoment und Leistung folgen dem Schalter in der Leistungskurve, dabei steht, ob die Reibung im Motor abgezogen ist
    const whole = (n) => (cfg.grossCurve ? high[n].gross[key] : undefined);
    const top = (r, n) => (['torque', 'power'].includes(key) ? whole(n) ?? high[n].obd[key] : of([ga, gb][n]));
    const net = [a, b].map((r, n) => whole(n) === undefined && !!(r.net || carOf(r, cfg)?.ccm));
    const kind = ['torque', 'power'].includes(key) && net[0] === net[1] ? `, ${t(net[0] ? 'abzgl. Reibung' : 'inkl. Reibung')}` : '';
    return [t(mean ? '{x}, Mittel' : '{x}, max.', { x: t(name) }) + kind, obdShown(key, top(a, 0)), obdShown(key, top(b, 1)), obdUnit(key, unitText(unit)), digits, null];
  };
  const [fa, fb] = motor ? [headFigures(a, ia), headFigures(b, ib)] : [{}, {}];
  // Angaben des Fahrzeugs je nach Schalter in der Leistungskurve mit oder ohne Reibung, aus der Fahrt immer ohne
  const loss = [ia, ib].map((x) => (x?.measured ? (x.friction === 'without' ? 'abzgl. Reibung' : 'inkl. Reibung') : null));
  const reported = (name) => (loss[0] && loss[0] === loss[1] ? `${t('{x} über OBD', { x: t(name) })}, ${t(loss[0])}` : t(name));
  const shifts = motor ? ia.shifts.map((x) => [x, ib.shifts.find((y) => y.from === x.from && y.to === x.to)]).filter(([, y]) => y) : [];
  return [
    {
      key: 'times', title: t('Zeiten'), note: cfg.rollout ? t('Zeiten ab 0 mit 1-ft-Rollout') : null, unit: 's',
      rows: [...ups.map(split), ...downs.map((x) => [x.title, timingFor(a, x, cfg)?.meters, timingFor(b, x, cfg)?.meters, 'm', 1, false, 0.5])],
    },
    { key: 'ways', title: t('Distanzen'), unit: 'm', rows: ups.filter((x) => !x.meters).map((x) => [x.title, wayOf(a, x, cfg), wayOf(b, x, cfg), 'm', 1, false, 0.5]) },
    {
      key: 'marks', title: t('Distanzmarken'), unit: 's',
      rows: [...marks[0]].flatMap(([name, x]) => {
        const y = marks[1].get(name);
        return y ? [[name, x.seconds, y.seconds, 's', 2, false, 0.05], [t('Geschw. dort'), toUnit(x.kmh), toUnit(y.kmh), unitName(), 1, true, 0.5]] : [];
      }),
    },
    { key: 'steps', title: t('Zwischenzeiten'), unit: 's', rows: [...tens[0]].map(([label, x]) => [`${label} ${unitName()}`, x.seconds, tens[1].get(label)?.seconds, 's', 2, false, 0.05]) },
    { key: 'stepWays', title: t('Teildistanzen'), unit: 'm', rows: [...tens[0]].map(([label, x]) => [`${label} ${unitName()}`, x.meters, tens[1].get(label)?.meters, 'm', 1, false, 0.5]) },
    {
      key: 'peaks', title: t('Höchstwerte'),
      rows: [
        ...single(cfg.seenForces).map((key) => (key === 'speed' ? [t(FORCES.speed), toUnit(high[0].speed), toUnit(high[1].speed), unitName(), 0, null] : [t(FORCES[key]), high[0][key], high[1][key], 'g', 2, null])),
        ...wanted.filter((key) => !['gear', 'car'].includes(key)).map(general),
      ],
    },
    {
      key: 'engine', title: t('Motor'), note: changed ? t('Nach Änderung der Motorsoftware kann das übertragene Drehmoment abweichen. „Geschätzte Leistung aus Beschleunigung“ ist davon unabhängig.') : null,
      rows: [
        [`${t('Geschätzte Leistung aus Beschleunigung')}, ${t('abzgl. Reibung')}`, power(driven(a)), power(driven(b)), powerName(), 0, true, 10], [reported('Leistung'), power(fa.ps), power(fb.ps), powerName(), 0, true, 5],
        [ia?.electric ? t('Drehmoment am Rad') : reported('Drehmoment'), fa.nm, fb.nm, 'Nm', 0, true, 8], [t('Ladedruck'), fa.boost, fb.boost, 'bar', 2, null],
        [t('Druckaufbau'), fa.build, fb.build, 's', 1, false, 0.15], [t('Ansaugluft am Start'), fa.intake, fb.intake, '°C', 0, null], [t('Schaltdauer'), ia?.shiftTime, ib?.shiftTime, 's', 2, false, 0.05],
      ],
    },
    { key: 'shifts', title: t('Schaltpunkte'), unit: unitText('U/min'), rows: shifts.map(([x, y]) => [shiftName(x), x.rpm, y.rpm, unitText('U/min'), 0, null]) },
  ].map((table) => ({ ...table, rows: table.rows.filter(([, x, y]) => Number.isFinite(x) && Number.isFinite(y)) })).filter((table) => table.rows.length);
}

/** Eine Zeile als Text: beide Werte und der Unterschied, dazu, ob er für die erste Fahrt gut oder schlecht ist. null = zu klein oder weder noch. */
export function cellsOf([, x, y, , digits, more, least = 0]) {
  const difference = +x.toFixed(digits) - +y.toFixed(digits); // aus den gezeigten Werten, sonst passt sie manchmal nicht dazu
  const level = Math.abs(difference) < 0.5 * 10 ** -digits;
  const counts = more !== null && !level && Math.abs(difference) >= least;
  return { values: [number(x, digits), number(y, digits), level ? '±0' : `${difference > 0 ? '+' : ''}${number(difference, digits)}`], tone: counts ? (difference > 0 === more ? 'good' : 'bad') : null };
}

/** Karte mit den Werten beider Fahrten. rows = [[Name, erste, zweite, Einheit, Nachkommastellen, mehr ist besser oder null, ab diesem Unterschied zählt es]]. unit = Einheit der Spalten, eine andere steht in Klammern hinter dem Namen. */
function Table({ title, rows, note, unit: common }) {
  const { C, s, dark } = useTheme();
  return (
    <View style={[s.card, { gap: 0 }]}>
      <Text accessibilityRole="header" style={s.strong}>{title}</Text>
      <Rule style={{ marginTop: 10 }} />
      <View style={[styles.line, { paddingTop: 8, paddingBottom: 2 }]}>
        <View style={styles.name} />
        {['1', '2', 'Δ'].map((name, i) => (
          <View key={name} style={{ flex: 1 }} accessible={i === 2} accessibilityLabel={i === 2 ? t('Differenz') : undefined}>
            {[i < 2 ? t('Fahrt {x}', { x: name }) : name, common && `[${common}]`].filter(Boolean).map((x) => <Text key={x} numberOfLines={1} adjustsFontSizeToFit minimumFontScale={0.7} style={[s.soft, { fontSize: 12, textAlign: 'right' }]}>{x}</Text>)}
          </View>
        ))}
      </View>
      {rows.map((row, i) => {
        const [label, , , unit] = row;
        const { values, tone } = cellsOf(row);
        return (
          <Pressable key={`${label}${i}`} accessible disabled={unit !== powerName()} onPress={turnPower} style={[styles.line, styles.row, i > 0 && s.divider]}>
            <Text numberOfLines={3} style={[s.soft, styles.name, { fontSize: 13 }]}>{label}{unit && unit !== common ? <Text style={{ fontSize: 11 }}> [{unit.replace('/', '\u2060/\u2060')}]</Text> : null}</Text>
            {values.map((value, n) => (
              <Text
                key={n} numberOfLines={1} adjustsFontSizeToFit minimumFontScale={0.7}
                style={[tabular, styles.cell, { color: n < 2 ? C.ink : tone ? (tone === 'good' ? C.good : WORSE[dark ? 1 : 0]) : C.soft, fontSize: 16, fontWeight: '600' }]}>
                {value}
              </Text>
            ))}
          </Pressable>
        );
      })}
      {note && <Text style={[s.soft, { fontSize: 13, marginTop: 8 }]}>{note}</Text>}
    </View>
  );
}

/** pair = [erste, zweite Fahrt], about(run) = Kurztext, onPick(0 oder 1) öffnet die Auswahl, onNet(an) zieht in der Leistungskurve die Reibung ab */
export function CompareView({ pair: [a, b], about, onPick, onSwap, onShare, onNet, runs, cfg, onDemo }) {
  const { C, s } = useTheme();
  const both = a && b;
  const motor = both && [a, b].every((r) => hasEngine(r, carOf(r, cfg)));
  const [ia, ib] = useMemo(() => (motor ? [engineOf(a, cfg), engineOf(b, cfg)] : [null, null]), [a, b, cfg.learned, cfg.cars, cfg.grossCurve]);
  const [ga, gb] = useMemo(() => (both ? [gearedRun(a, cfg), gearedRun(b, cfg)] : [a, b]), [a, b, cfg.learned]);
  const place = useMemo(() => both && placeNote(a, b), [a, b]);
  const [front, setFront] = useState(0); // hervorgehobene Fahrt im Diagramm
  if (!both) {
    return (
      <>
        <View style={s.card}><Text style={s.strong}>{t('Zwei Fahrten vergleichen')}</Text><Text style={[s.soft, { marginTop: 4 }]}>{t('Voraussetzung sind mindestens zwei gemessene Fahrten.')}</Text></View>
        <View style={s.list}><LinkRow first label={t('Demo anzeigen')} onPress={onDemo} /></View>
      </>
    );
  }
  const changed = modified(a, b);
  const pick = (run, n) => (
    <Pressable accessibilityRole="button" accessibilityHint={t('Ändern')} onPress={() => onPick(n)} style={[s.row, { minHeight: 62 }, n > 0 && s.divider]}>
      <Mark dashed={n > 0} color={C.blue} />
      <View style={{ flex: 1 }}>
        <Text numberOfLines={1} style={s.strong}>{about(run)}</Text>
        <Text numberOfLines={1} style={[s.soft, { fontSize: 14 }]}>{date(run)}{changed ? `, ${stateName(run)}` : ''}</Text>
      </View>
      <Icon name="next" color={C.soft} size={20} />
    </Pressable>
  );
  const tables = pairTables([a, b], [ga, gb], [ia, ib], runs, cfg);
  return (
    <>
      <View style={s.list}>
        {pick(a, 0)}
        {pick(b, 1)}
        <LinkRow label={t('Tauschen')} onPress={onSwap} />
      </View>
      {place && (
        <Text style={[s.soft, styles.hint]}>
          {place}
        </Text>
      )}
      {motor && ia.torque.length > 0 && ib.torque.length > 0 && !ia.electric === !ib.electric && <PowerCurve info={ia} other={ib} front={front} onFront={setFront} onNet={onNet} />}
      <View style={s.card}>
        <Text accessibilityRole="header" style={[s.strong, { marginBottom: 10 }]}>{t('Verlauf')}</Text>
        <RunChips front={front} onFront={setFront} />
        <PairCharts key={`${a.time} ${b.time}`} run={ga} other={gb} front={front} cfg={cfg} keys={sharedValues(a, b, cfg)} />
      </View>

      {tables.map(({ key, ...table }) => <Table key={key} {...table} />)}
      <View style={s.list}><LinkRow first label={t('Mit KI analysieren')} onPress={() => onShare([ia, ib])} /></View>
      <Text style={[s.soft, styles.hint]}>{t('Übergibt Fragestellung und Messwerte beider Fahrten als Text, z. B. an die Claude-App. Die Übertragung erfolgt erst nach Auswahl der App.')}</Text>
    </>
  );
}

const styles = StyleSheet.create({
  line: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  row: { minHeight: 38, paddingVertical: 5 },
  name: { flex: 2.5 },
  cell: { flex: 1, textAlign: 'right' },
  hint: { paddingHorizontal: 4, fontSize: 13 },
});
