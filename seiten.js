// Die drei Seiten der App und die Ansicht eines einzelnen Laufs
import { useState } from 'react';
import {
  ActionSheetIOS, Alert, KeyboardAvoidingView, Modal, Pressable, ScrollView, StyleSheet, Switch, Text, TextInput, View,
} from 'react-native';
import { Curve, Icon, LinkRow, LiveView, tabular, useTheme } from './anzeige';
import { shareRun } from './export';
import {
  bestValues, byDay, clock, comparison, date, gap, headline, headlineUnit, headlineValue, isBest, sec, sortSplits, timings,
} from './laeufe';
import { makeSplit } from './messung';

const MIN_SPAN = 10;
const MAX_SPEED = 350;
const IDLE_CHOICES = [2, 5, 10, 20, 30, 0]; // Minuten, 0 = nie

function Page({ title, right, children }) {
  const { s } = useTheme();
  return (
    <ScrollView contentInsetAdjustmentBehavior="automatic" contentContainerStyle={styles.page}>
      <View style={styles.titleRow}>
        <Text accessibilityRole="header" style={s.title}>{title}</Text>
        {right}
      </View>
      {children}
    </ScrollView>
  );
}

const splitText = (split, t) => `${split.brakes ? `${t.meters.toFixed(1).replace('.', ',')} m` : `${sec(t.seconds)} s`}`;

function Comparison({ run, runs, cfg }) {
  const { C, s } = useTheme();
  const text = comparison(run, runs, cfg);
  if (!text) return null;
  return <Text style={[s.soft, { fontSize: 16 }, gap(run, runs, cfg) < 0 && { color: C.good, fontWeight: '600' }]}>{text}</Text>;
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

export function MeasurePage({ texts, off, running, tracker, runs, cfg, onMain, onOpen }) {
  const { C, s } = useTheme();
  const run = runs[0];
  const main = run ? headline(run, cfg) : cfg.main;

  function chooseMain() {
    ActionSheetIOS.showActionSheetWithOptions(
      { title: 'Hauptwert', options: [...cfg.splits.map((x) => `${x.label} km/h`), 'Abbrechen'], cancelButtonIndex: cfg.splits.length },
      (i) => cfg.splits[i] && onMain(cfg.splits[i]));
  }

  return (
    <Page
      title="Messen"
      right={(
        <Pressable
          accessibilityRole="button" accessibilityLabel={`Hauptwert ${cfg.main.label}, ändern`} onPress={chooseMain}
          style={({ pressed }) => [styles.pill, { backgroundColor: C.card, opacity: pressed ? 0.6 : 1 }]}>
          <Text style={{ color: C.blue, fontSize: 16, fontWeight: '600' }}>{cfg.main.label}</Text>
          <Icon name="down" color={C.blue} size={18} />
        </Pressable>
      )}>
      <View style={s.card}>
        <View style={styles.phase}>
          <View style={[styles.dot, { backgroundColor: texts.canGo ? C.good : C.off }]} />
          <Text accessibilityLiveRegion="polite" style={[s.strong, { color: texts.canGo ? C.good : C.ink }]}>{texts.title}</Text>
        </View>
        {!running && <Big value={run ? headlineValue(run, cfg) : '–'} unit={main.brakes ? 'm' : 's'} />}
        <Text style={[s.soft, { fontSize: 16 }]}>{texts.detail}</Text>
      </View>

      {!off && <LiveView tracker={tracker} />}

      {run ? (
        <Pressable accessibilityRole="button" accessibilityLabel="Letzter Lauf, Einzelheiten öffnen" onPress={() => onOpen(run)} style={s.card}>
          <View style={styles.between}>
            <Text style={s.strong}>{run.demo ? 'Demo' : 'Letzter Lauf'}, {main.label}</Text>
            <Icon name="next" color={C.soft} size={20} />
          </View>
          <Comparison run={run} runs={runs} cfg={cfg} />
          <Curve run={run} runs={runs} cfg={cfg} />
        </Pressable>
      ) : (
        <View style={s.card}><Text style={s.soft}>Nach dem ersten Lauf steht hier deine Zeit mit der Kurve.</Text></View>
      )}

      {run && (
        <View style={styles.tiles}>
          {timings(run, cfg).filter(([x]) => x.key !== main.key).slice(0, 4).map(([x, t]) => (
            <View key={x.key} style={[styles.tile, { backgroundColor: C.card }]}>
              <Text style={s.soft}>{x.label}</Text>
              <Text style={{ color: C.ink, fontSize: 24, fontWeight: '600', ...tabular }}>{splitText(x, t)}</Text>
            </View>
          ))}
        </View>
      )}
    </Page>
  );
}

export function RunsPage({ runs, cfg, onOpen }) {
  const { C, s } = useTheme();
  const best = bestValues(runs, cfg);
  return (
    <Page title="Läufe">
      {best.length > 0 && (
        <View style={[s.card, { gap: 10 }]}>
          <Text accessibilityRole="header" style={s.strong}>Bestwerte</Text>
          <View style={styles.bests}>
            {best.map(([x, t]) => (
              <View key={x.key} style={{ width: '33.33%' }}>
                <Text style={s.soft}>{x.label}</Text>
                <Text style={{ color: C.ink, fontSize: 22, fontWeight: '700', ...tabular }} numberOfLines={1} adjustsFontSizeToFit>
                  {splitText(x, t)}
                </Text>
              </View>
            ))}
          </View>
        </View>
      )}
      {!runs.length && <View style={s.card}><Text style={s.soft}>Noch keine Läufe. Starte auf der Seite „Messen“.</Text></View>}
      {byDay(runs).map(([day, list]) => (
        <View key={day} style={{ gap: 8 }}>
          <Text accessibilityRole="header" style={s.heading}>{day}</Text>
          <View style={s.list}>
            {list.map((r, i) => (
              <Pressable
                key={r.time} accessibilityRole="button" onPress={() => onOpen(r)}
                style={({ pressed }) => [s.row, { minHeight: 60 }, i > 0 && s.divider, pressed && { opacity: 0.5 }]}>
                <View style={{ flex: 1 }}>
                  <Text style={s.strong}>{headline(r, cfg).label}</Text>
                  <Text style={[s.soft, { fontSize: 14 }]}>{clock(r)} Uhr{r.demo ? ', Demo' : ''}</Text>
                </View>
                {isBest(r, runs, cfg) && <Text style={{ color: C.good, fontSize: 14, fontWeight: '600' }}>Bestwert</Text>}
                <Text style={[s.number, { minWidth: 74, textAlign: 'right' }]}>{headlineValue(r, cfg)} {headlineUnit(r, cfg)}</Text>
              </Pressable>
            ))}
          </View>
        </View>
      ))}
    </Page>
  );
}

/** Einzelheiten zu einem Lauf, als Blatt von unten. */
export function RunSheet({ run, runs, cfg, onClose, onDelete }) {
  const { C, s } = useTheme();
  return (
    <Modal visible={!!run} animationType="slide" presentationStyle="pageSheet" onRequestClose={onClose}>
      {run && (
        <View style={{ flex: 1, backgroundColor: C.ground }}>
          <View style={styles.sheetBar}>
            <Text style={s.strong}>{date(run)} Uhr</Text>
            <Pressable accessibilityRole="button" onPress={onClose} hitSlop={8} style={styles.done}>
              <Text style={[s.link, { fontWeight: '600' }]}>Fertig</Text>
            </Pressable>
          </View>
          <ScrollView contentContainerStyle={[styles.page, { paddingTop: 0 }]}>
            <View style={s.card}>
              <Text style={s.strong}>{headline(run, cfg).label} km/h</Text>
              <Big value={headlineValue(run, cfg)} unit={headlineUnit(run, cfg)} />
              <Comparison run={run} runs={runs} cfg={cfg} />
              <Curve run={run} runs={runs} cfg={cfg} height={200} />
            </View>
            <View style={s.list}>
              {timings(run, cfg).map(([x, t], i) => (
                <View key={x.key} style={[s.row, i > 0 && s.divider]}>
                  <Text style={[s.text, { flex: 1 }]}>{x.label} km/h</Text>
                  <Text style={s.number}>{x.brakes ? `${splitText(x, t)}  ` : ''}{sec(t.seconds)} s</Text>
                  <Text style={[s.soft, tabular, { minWidth: 46, textAlign: 'right' }]}>
                    {t.sigma === undefined ? '' : `±${sec(t.sigma * 2)}`}
                  </Text>
                </View>
              ))}
            </View>
            <View style={s.list}>
              <LinkRow
                first label="Als CSV teilen"
                onPress={() => shareRun(run).catch((e) => Alert.alert('Teilen nicht möglich', String(e?.message ?? e)))} />
              <LinkRow danger label="Diesen Lauf löschen" onPress={() => onDelete(run)} />
            </View>
          </ScrollView>
        </View>
      )}
    </Modal>
  );
}

function SwitchRow({ label, value, onChange, first }) {
  const { C, s } = useTheme();
  return (
    <View style={[s.row, { minHeight: 56 }, !first && s.divider]}>
      <Text style={[s.text, { flex: 1 }]}>{label}</Text>
      <Switch accessibilityLabel={label} value={value} onValueChange={onChange} trackColor={{ true: C.button, false: C.off }} />
    </View>
  );
}

function RangeDialog({ visible, onClose, onAdd }) {
  const { C, s } = useTheme();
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
      <Text style={s.soft}>{label}</Text>
      <TextInput
        accessibilityLabel={label} value={value} onChangeText={change} autoFocus={focus} keyboardType="number-pad" maxLength={3}
        style={[styles.input, { color: C.ink, backgroundColor: C.ground }]} />
    </View>
  );
  return (
    <Modal visible={visible} transparent animationType="fade" onRequestClose={close}>
      <KeyboardAvoidingView behavior="padding" style={styles.backdrop}>
        <View style={[s.card, { gap: 14 }]} accessibilityViewIsModal>
          <Text style={[s.strong, { fontSize: 20 }]}>Eigener Abschnitt</Text>
          <View style={{ flexDirection: 'row', gap: 12 }}>
            {input('Start (km/h)', from, setFrom, true)}
            {input('Ziel (km/h)', to, setTo, false)}
          </View>
          <Text style={s.soft}>Ist das Ziel kleiner als der Start, misst die App den Bremsweg.</Text>
          {error && (
            <Text accessibilityLiveRegion="assertive" style={[s.soft, { color: C.bad }]}>
              Start und Ziel müssen mindestens {MIN_SPAN} km/h auseinanderliegen und dürfen höchstens {MAX_SPEED} km/h betragen.
            </Text>
          )}
          <View style={{ flexDirection: 'row', gap: 12 }}>
            {[['Abbrechen', close, C.ground, C.ink], ['Anlegen', save, C.button, '#FFFFFF']].map(([label, press, back, ink]) => (
              <Pressable key={label} accessibilityRole="button" onPress={press} style={[styles.dialogButton, { backgroundColor: back }]}>
                <Text style={{ color: ink, fontSize: 17, fontWeight: '600' }}>{label}</Text>
              </Pressable>
            ))}
          </View>
        </View>
      </KeyboardAvoidingView>
    </Modal>
  );
}

export function SettingsPage({ cfg, onChange, off, onDemo }) {
  const { C, s } = useTheme();
  const [adding, setAdding] = useState(false);
  const { splits, main } = cfg;

  function remove(split) {
    const rest = splits.filter((x) => x.key !== split.key);
    if (!rest.length) return;
    onChange({ splits: rest, main: main.key === split.key ? rest.find((x) => x.key === '0-100') ?? rest[0] : main });
  }

  return (
    <Page title="Einstellungen">
      <Text accessibilityRole="header" style={[s.heading, { marginTop: 0 }]}>Abschnitte</Text>
      <View style={s.list}>
        {splits.map((x, i) => {
          const isMain = x.key === main.key;
          return (
            <View key={x.key} style={[s.row, i > 0 && s.divider]}>
              <Pressable
                accessibilityRole="radio" accessibilityState={{ selected: isMain }} style={styles.range}
                onPress={() => onChange({ main: x })}>
                <Text style={[s.text, { flex: 1 }, isMain && { fontWeight: '600' }]}>{x.label} km/h</Text>
                {isMain && <Text style={{ color: C.blue, fontSize: 15, fontWeight: '600' }}>Hauptwert</Text>}
              </Pressable>
              {splits.length > 1 && (
                <Pressable accessibilityRole="button" accessibilityLabel={`${x.label} entfernen`} style={styles.remove} onPress={() => remove(x)}>
                  <Icon name="remove" color={C.soft} size={20} />
                </Pressable>
              )}
            </View>
          );
        })}
        <LinkRow label="Eigenen Abschnitt anlegen" onPress={() => setAdding(true)} />
      </View>
      <Text style={[s.soft, styles.hint]}>Tippe auf einen Abschnitt, um ihn zum Hauptwert zu machen. Er steht groß im Display und wird angesagt.</Text>

      <Text accessibilityRole="header" style={s.heading}>Im Auto</Text>
      <View style={s.list}>
        <SwitchRow first label="Zeiten ansagen" value={cfg.voice} onChange={(voice) => onChange({ voice })} />
        <SwitchRow label="Tempo und G-Kräfte in CarPlay" value={cfg.carLive} onChange={(carLive) => onChange({ carLive })} />
      </View>

      <Text accessibilityRole="header" style={s.heading}>Im Stand beenden nach Minuten</Text>
      <View style={[s.card, styles.chips]}>
        {IDLE_CHOICES.map((m) => {
          const on = m === cfg.idleMinutes;
          return (
            <Pressable
              key={m} accessibilityRole="radio" accessibilityState={{ selected: on }}
              accessibilityLabel={m ? `${m} Minuten` : 'Nie'} onPress={() => onChange({ idleMinutes: m })}
              style={[styles.chip, { backgroundColor: on ? C.button : C.ground }]}>
              <Text style={{ color: on ? '#FFFFFF' : C.ink, fontSize: 16, fontWeight: '600' }}>{m || 'Nie'}</Text>
            </Pressable>
          );
        })}
      </View>
      <Text style={[s.soft, styles.hint]}>Die Messung läuft auch bei gesperrtem iPhone weiter. Das automatische Ende schont den Akku.</Text>

      {off && <View style={[s.list, { marginTop: 10 }]}><LinkRow first label="Demo im Stand abspielen" onPress={onDemo} /></View>}
      <Text style={[s.soft, styles.hint]}>Nur dort testen, wo es erlaubt und die Strecke frei ist.</Text>
      <RangeDialog
        visible={adding} onClose={() => setAdding(false)}
        onAdd={(x) => onChange({ splits: sortSplits([...splits, x]), main: x })} />
    </Page>
  );
}

const styles = StyleSheet.create({
  page: { paddingHorizontal: 16, paddingTop: 8, paddingBottom: 20, gap: 12 },
  titleRow: { minHeight: 48, flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingHorizontal: 4 },
  pill: { minHeight: 44, flexDirection: 'row', alignItems: 'center', gap: 4, borderRadius: 22, paddingLeft: 16, paddingRight: 12 },
  phase: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  dot: { width: 10, height: 10, borderRadius: 5 },
  bigRow: { flexDirection: 'row', alignItems: 'baseline', gap: 8 },
  big: { fontSize: 88, fontWeight: '700', letterSpacing: -3.5, flexShrink: 1, ...tabular },
  between: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  tiles: { flexDirection: 'row', flexWrap: 'wrap', gap: 12 },
  tile: { flexGrow: 1, flexBasis: '45%', borderRadius: 20, paddingHorizontal: 16, paddingVertical: 14 },
  bests: { flexDirection: 'row', flexWrap: 'wrap', rowGap: 12 },
  sheetBar: { minHeight: 60, flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingHorizontal: 20 },
  done: { minHeight: 44, justifyContent: 'center' },
  range: { flex: 1, flexDirection: 'row', alignItems: 'center', minHeight: 52 },
  remove: { width: 44, height: 44, alignItems: 'center', justifyContent: 'center', marginRight: -12 },
  hint: { paddingHorizontal: 4, fontSize: 14 },
  chips: { flexDirection: 'row', gap: 6, paddingHorizontal: 14, paddingVertical: 14 },
  chip: { flex: 1, minHeight: 44, borderRadius: 22, alignItems: 'center', justifyContent: 'center' },
  backdrop: { flex: 1, justifyContent: 'center', padding: 20, backgroundColor: 'rgba(0,0,0,0.5)' },
  input: { marginTop: 6, minHeight: 50, borderRadius: 14, fontSize: 20, paddingHorizontal: 14, ...tabular },
  dialogButton: { flex: 1, minHeight: 50, borderRadius: 25, alignItems: 'center', justifyContent: 'center' },
});
