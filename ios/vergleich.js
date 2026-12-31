// Zwei Fahrten nebeneinander: Zeiten, Höchstwerte, Motor und alle Kurven. Die zweite Fahrt ist überall gestrichelt.
import { useMemo, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { FORCES, Icon, LinkRow, Rule, tabular, useTheme } from './anzeige';
import { PairCharts } from './diagramm';
import { obdShown, obdUnit, powerName, toPower, toUnit, turnPower, unitName } from './einheit';
import { carOf, toPs } from './garage';
import { date, marksOf, maximaOf, rolloutOf, steps, timingFor, wayOf } from './laeufe';
import { estimate } from './leistung';
import { hasEngine, headFigures } from './motor';
import { PowerCurve, engineOf, stateName } from './motorseite';
import { shiftName } from './motortext';
import { VALUES } from './obd';
import { decimal, t, unitText } from './sprache';
import { apart } from './startpunkt';

const number = (v, digits = 0) => decimal(v, digits).replace('-', '−');
const WORSE = ['#B35A00', '#FF9F0A'];
/** Bei diesen Werten sagt das Mittel mehr als der höchste. */
const AVERAGED = ['timing', 'mix', 'lambda', 'trimShort', 'trimLong', 'volt', 'tank', 'ethanol', 'battery', 'outside'];

/** Strich wie in den Diagrammen */
const Mark = ({ dashed, color }) => (
  <View style={{ width: 22, flexDirection: 'row', gap: 3 }}>
    {(dashed ? [6, 6, 4] : [22]).map((width, i) => <View key={i} style={{ width, height: 3, borderRadius: 2, backgroundColor: color }} />)}
  </View>
);

/** Karte mit den Werten beider Fahrten. rows = [[Name, erste, zweite, Einheit, Nachkommastellen, mehr ist besser oder null, ab diesem Unterschied zählt es]]. unit = Einheit der Spalten, eine andere steht in Klammern hinter dem Namen. */
function Table({ title, rows, note, unit: common }) {
  const { C, s, dark } = useTheme();
  const seen = rows.filter(([, x, y]) => x !== null && x !== undefined && y !== null && y !== undefined && Number.isFinite(x) && Number.isFinite(y));
  if (!seen.length) return null;
  return (
    <View style={[s.card, { gap: 0 }]}>
      <Text accessibilityRole="header" style={s.strong}>{title}</Text>
      <Rule style={{ marginTop: 10 }} />
      <View style={[styles.line, { paddingTop: 8, paddingBottom: 2 }]}>
        <View style={styles.name} />
        {['1', '2', t('Differenz')].map((name, i) => (
          <View key={name} style={{ flex: 1 }}>
            {[i < 2 ? t('Fahrt {x}', { x: name }) : name, common && `[${common}]`].filter(Boolean).map((x) => <Text key={x} numberOfLines={1} adjustsFontSizeToFit minimumFontScale={0.7} style={[s.soft, { fontSize: 12, textAlign: 'right' }]}>{x}</Text>)}
          </View>
        ))}
      </View>
      {seen.map(([label, x, y, unit, digits, more, least = 0], i) => {
        const difference = +x.toFixed(digits) - +y.toFixed(digits); // aus den gezeigten Werten, sonst passt sie manchmal nicht dazu
        const level = Math.abs(difference) < 0.5 * 10 ** -digits;
        const counts = more !== null && !level && Math.abs(difference) >= least;
        const gap = level ? '±0' : `${difference > 0 ? '+' : ''}${number(difference, digits)}`;
        return (
          <Pressable key={`${label}${i}`} accessible disabled={unit !== powerName()} onPress={turnPower} style={[styles.line, styles.row, i > 0 && s.divider]}>
            <Text numberOfLines={2} style={[s.soft, styles.name, { fontSize: 13 }]}>{label}{unit && unit !== common ? <Text style={{ fontSize: 11 }}> [{unit.replace('/', '\u2060/\u2060')}]</Text> : null}</Text>
            {[number(x, digits), number(y, digits), gap].map((value, n) => (
              <Text
                key={n} numberOfLines={1} adjustsFontSizeToFit minimumFontScale={0.7}
                style={[tabular, styles.cell, { color: n < 2 ? C.ink : counts ? (difference > 0 === more ? C.good : WORSE[dark ? 1 : 0]) : C.soft, fontSize: 16, fontWeight: '600' }]}>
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

/** pair = [erste, zweite Fahrt], about(run) = Kurztext, onPick(0 oder 1) öffnet die Auswahl, onSpot merkt den Startpunkt der ersten, onNet(an) zieht in der Leistungskurve die Reibung ab. spot = gemerkter Startpunkt */
export function CompareView({ pair: [a, b], about, onPick, onSwap, onSpot, onShare, onNet, spot, runs, cfg, onDemo }) {
  const { C, s } = useTheme();
  const both = a && b;
  const motor = both && [a, b].every((r) => hasEngine(r, carOf(r, cfg)));
  const [ia, ib] = useMemo(() => (motor ? [engineOf(a, cfg), engineOf(b, cfg)] : [null, null]), [a, b, cfg.learned, cfg.cars, cfg.grossCurve]);
  const place = useMemo(() => both && apart(a, b), [a, b]);
  const [front, setFront] = useState(0); // hervorgehobene Fahrt im Diagramm
  if (!both) {
    return (
      <>
        <View style={s.card}><Text style={s.strong}>{t('Zwei Fahrten vergleichen')}</Text><Text style={[s.soft, { marginTop: 4 }]}>{t('Voraussetzung sind mindestens zwei gemessene Fahrten.')}</Text></View>
        <View style={s.list}><LinkRow first label={t('Demo anzeigen')} onPress={onDemo} /></View>
      </>
    );
  }
  const changed = JSON.stringify(a.car?.mod ?? null) !== JSON.stringify(b.car?.mod ?? null);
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
  const split = (x) => [x.title, timingFor(a, x, cfg)?.seconds, timingFor(b, x, cfg)?.seconds, 's', 2, false, 0.05];
  const ups = cfg.splits.filter((x) => !x.brakes);
  const downs = cfg.splits.filter((x) => x.brakes);
  const roll = (r) => (cfg.rollout ? rolloutOf(r) : 0);
  const marks = [a, b].map((r) => new Map(marksOf(r, cfg).map((x) => [x.name, { seconds: x.seconds - roll(r), kmh: x.kmh }])));
  const tens = [a, b].map((r) => new Map(steps(r).map(([label, seconds]) => [label, seconds - roll(r)])));
  const high = [a, b].map((r) => maximaOf([r], [], cfg));
  const driven = (r) => {
    const found = estimate(r, runs, cfg);
    return found?.kw ? toPs(found.kw) : null;
  };
  const power = (ps) => (ps == null ? ps : toPower(ps));
  // Fahrzeugdaten nur, soweit sie unter „Anzeige“ gewählt sind
  const wanted = cfg.obdValues.filter((key) => a.obd?.[key] && b.obd?.[key]);
  const general = (key) => {
    const { name, unit, digits } = VALUES[key];
    const mean = AVERAGED.includes(key);
    const of = (r) => {
      const list = r.obd[key].map((p) => p[1]);
      return mean ? list.reduce((sum, v) => sum + v, 0) / list.length : Math.max(...list);
    };
    const top = (r, n) => (['torque', 'power'].includes(key) ? high[n].obd[key] : of(r)); // ohne die Reibung im Motor
    return [t(mean ? '{x}, Mittel' : '{x}, max.', { x: t(name) }), obdShown(key, top(a, 0)), obdShown(key, top(b, 1)), obdUnit(key, unitText(unit)), digits, null];
  };
  const [fa, fb] = motor ? [headFigures(a, ia), headFigures(b, ib)] : [{}, {}];
  const shifts = motor ? ia.shifts.map((x) => [x, ib.shifts.find((y) => y.from === x.from && y.to === x.to)]).filter(([, y]) => y) : [];
  return (
    <>
      <View style={s.list}>
        {pick(a, 0)}
        {pick(b, 1)}
        <LinkRow label={t('Tauschen')} onPress={onSwap} />
      </View>
      {place && (
        <Text style={[s.soft, styles.hint]}>
          {!place.same ? t('Unterschiedliche Fahrtrichtungen: Steigung und Wind wirken sich verschieden aus.')
            : place.meters <= 50 ? t('Gute Vergleichbarkeit: Abstand der Startpunkte {x} m.', { x: place.meters })
              : t('Abstand der Startpunkte: {x}. Bei identischem Startpunkt ist der Vergleich genauer.', { x: place.meters >= 1000 ? `${decimal(place.meters / 1000, 1)} km` : `${place.meters} m` })}
        </Text>
      )}
      {onSpot && (
        <View style={s.list}><LinkRow first label={t(spot?.time === a.time ? 'Startpunkt gespeichert' : 'Startpunkt von Fahrt 1 verwenden')} onPress={() => onSpot(a)} /></View>
      )}

      <View style={s.card}>
        <Text accessibilityRole="header" style={[s.strong, { marginBottom: 10 }]}>{t('Verlauf')}</Text>
        <View accessibilityRole="radiogroup" style={{ flexDirection: 'row', gap: 6, marginHorizontal: -6 }}>
          {[a, b].map((r, n) => (
            <Pressable
              key={n} accessibilityRole="radio" accessibilityState={{ selected: front === n }} hitSlop={6} onPress={() => setFront(n)}
              style={[styles.legend, front === n && { backgroundColor: C.inner }]}>
              <Mark dashed={n > 0} color={front === n ? C.blue : C.soft} />
              <Text style={[s.soft, { fontSize: 14 }, front === n && { color: C.ink, fontWeight: '600' }]}>{t('Fahrt {x}', { x: n + 1 })}</Text>
            </Pressable>
          ))}
        </View>
        <PairCharts key={`${a.time} ${b.time}`} run={a} other={b} front={front} cfg={cfg} keys={wanted} />
      </View>

      <Table
        title={t('Zeiten')} note={cfg.rollout ? t('Zeiten ab 0 mit 1-ft-Rollout') : null}
        unit="s" rows={[...ups.map(split), ...downs.map((x) => [x.title, timingFor(a, x, cfg)?.meters, timingFor(b, x, cfg)?.meters, 'm', 1, false, 0.5])]} />
      <Table title={t('Distanzen')} unit="m" rows={ups.filter((x) => !x.meters).map((x) => [x.title, wayOf(a, x, cfg), wayOf(b, x, cfg), 'm', 1, false, 0.5])} />
      <Table
        title={t('Distanzmarken')} unit="s"
        rows={[...marks[0]].flatMap(([name, x]) => {
          const y = marks[1].get(name);
          return y ? [[name, x.seconds, y.seconds, 's', 2, false, 0.05], [t('Geschw. dort'), toUnit(x.kmh), toUnit(y.kmh), unitName(), 1, true, 0.5]] : [];
        })} />
      <Table title={t('Zwischenzeiten')} unit="s" rows={[...tens[0]].map(([label, x]) => [`${label} ${unitName()}`, x, tens[1].get(label), 's', 2, false, 0.05])} />
      <Table
        title={t('Höchstwerte')}
        rows={[
          ...cfg.seenForces.map((key) => (key === 'speed' ? [t(FORCES.speed), toUnit(high[0].speed), toUnit(high[1].speed), unitName(), 0, null] : [t(FORCES[key]), high[0][key], high[1][key], 'g', 2, null])),
          ...wanted.filter((key) => !['gear', 'car'].includes(key)).map(general),
        ]} />
      <Table
        title={t('Motor')} note={changed ? t('Nach Änderung der Motorsoftware kann das übertragene Drehmoment abweichen. „Leistung aus der Fahrt“ ist davon unabhängig.') : null}
        rows={[
          [t('Leistung aus der Fahrt'), power(driven(a)), power(driven(b)), powerName(), 0, true, 10], [t('Leistung'), power(fa.ps), power(fb.ps), powerName(), 0, true, 5],
          [t(ia?.electric ? 'Drehmoment am Rad' : 'Drehmoment'), fa.nm, fb.nm, 'Nm', 0, true, 8], [t('Ladedruck'), fa.boost, fb.boost, 'bar', 2, null],
          [t('Druckaufbau'), fa.build, fb.build, 's', 1, false, 0.15], [t('Ansaugluft am Start'), fa.intake, fb.intake, '°C', 0, null], [t('Schaltdauer'), ia?.shiftTime, ib?.shiftTime, 's', 2, false, 0.05],
        ]} />
      <Table title={t('Schaltpunkte')} unit={unitText('U/min')} rows={shifts.map(([x, y]) => [shiftName(x), x.rpm, y.rpm, unitText('U/min'), 0, null])} />
      <Text style={[s.soft, styles.hint]}>{t('Grün: besser als Fahrt 2. Orange: schlechter. Grau: keine relevante Abweichung.')}</Text>
      {motor && ia.torque.length > 0 && ib.torque.length > 0 && !ia.electric === !ib.electric && <PowerCurve info={ia} other={ib} onNet={onNet} />}
      <View style={s.list}><LinkRow first label={t('Mit KI analysieren')} onPress={() => onShare([ia, ib])} /></View>
      <Text style={[s.soft, styles.hint]}>{t('Übergibt Fragestellung und Messwerte beider Fahrten als Text, z. B. an die Claude-App. Die Übertragung erfolgt erst nach Auswahl der App.')}</Text>
    </>
  );
}

const styles = StyleSheet.create({
  line: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  legend: { flexDirection: 'row', alignItems: 'center', gap: 8, minHeight: 34, paddingHorizontal: 12, borderRadius: 17 },
  row: { minHeight: 38, paddingVertical: 5 },
  name: { flex: 2.5 },
  cell: { flex: 1, textAlign: 'right' },
  hint: { paddingHorizontal: 4, fontSize: 13 },
});
