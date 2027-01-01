// Garage in den Einstellungen, Auswahl aus der Autoliste und Formular für ein Auto
import { useEffect, useMemo, useState } from 'react';
import { ActivityIndicator, Alert, FlatList, Pressable, ScrollView, StyleSheet, Switch, Text, TextInput, View } from 'react-native';
import { Avatar, Chips, Icon, LinkRow, SwipeRow, tabular, useTheme } from './anzeige';
import {
  COLORS, DRIVES, carName, current, editPower, emptyCar, engineText, fromList, loadMakes, loadModels, powerText, specText, suggestedArea, toForm,
} from './garage';
import { pickPhoto } from './bilder';
import { decimal, t } from './sprache';
import { Switcher } from './umschalter';

/** Liste der Autos zum Bearbeiten. Welches gerade fährt, wählt man über das Profilbild. */
export function Garage({ cfg, onEdit, onDelete, onAdd }) {
  const { C, s } = useTheme();
  return (
    <View style={s.list}>
      {cfg.cars.map((car, i) => (
        <SwipeRow key={car.id} label={carName(car)} onDelete={() => onDelete(car)}>
          {(actions, press) => (
            <Pressable
              {...actions} accessibilityRole="button" accessibilityHint={t('Öffnet die Angaben')} onPress={press(() => onEdit(car))}
              style={({ pressed }) => [s.row, { minHeight: 64 }, i > 0 && s.divider, pressed && { opacity: 0.5 }]}>
              <Avatar car={car} size={38} />
              <View style={{ flex: 1, paddingVertical: 8 }}>
                <Text style={s.text}>{carName(car)}</Text>
                <Text style={[s.soft, styles.small]}>{specText(current(car)) || t('Keine Werte vorhanden')}</Text>
                {car.mod && <Text style={[styles.small, { color: C.blue, fontWeight: '600' }]}>{car.mod.note || t('Umgebaut')}</Text>}
              </View>
              <Icon name="next" color={C.soft} size={20} />
            </Pressable>
          )}
        </SwipeRow>
      ))}
      <LinkRow first={!cfg.cars.length} label={t('Fahrzeug hinzufügen')} onPress={onAdd} />
    </View>
  );
}

const TITLES = { make: 'Marke', model: 'Modell', year: 'Baujahr', engine: 'Motor' };
/** Titel des Blatts je nach Schritt. */
export const pickerTitle = (picker) => t(TITLES[picker.step]);
export const startPicker = () => ({ step: 'make', make: null, model: null, year: null });

const plain = (v) => v.normalize('NFD').replace(/[^\p{L}\p{N}]/gu, '').toLowerCase();

/** Marke, Modell, Baujahr und Motor nacheinander wählen. onDone(auto) öffnet danach das Formular. */
export function CarPicker({ picker, onChange, onDone }) {
  const { C, s } = useTheme();
  const { step, make, model, year } = picker;
  const [makes, setMakes] = useState(null);
  const [models, setModels] = useState(null);
  const [failed, setFailed] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const [query, setQuery] = useState('');

  useEffect(() => {
    let closed = false;
    setFailed(false);
    if (make) setModels(null);
    (make ? loadModels(make[0]).then((list) => closed || setModels(list)) : loadMakes().then((list) => closed || setMakes(list)))
      .catch(() => closed || setFailed(true));
    return () => {
      closed = true;
    };
  }, [make, attempt]);

  const go = (patch) => {
    setQuery('');
    onChange({ ...picker, ...patch });
  };
  const variants = model?.[1] ?? [];
  const pickYear = (from, chosen) => {
    const list = from[1].filter((v) => v[0] === chosen);
    if (list.length === 1) onDone(fromList(make[1], from[0], list[0]));
    else go({ step: 'engine', model: from, year: chosen });
  };

  const rows = useMemo(() => {
    if (step === 'make') return makes?.map((m) => ({ key: m[0], label: m[1], onPress: () => go({ step: 'model', make: m }) }));
    if (step === 'model') return models?.map((m) => ({ key: m[0], label: m[0], onPress: () => go({ step: 'year', model: m }) }));
    if (step === 'year') {
      return [...new Set(variants.map((v) => v[0]))].map((y) => ({ key: String(y), label: String(y), onPress: () => pickYear(model, y) }));
    }
    return variants.filter((v) => v[0] === year).map((v, i) => ({
      key: String(i),
      label: v[4] ? `${powerText(v[3])} + ${Math.round(v[4])} kW` : powerText(v[3]),
      detail: `${engineText({ ccm: v[2], fuel: v[1] })} · ${v[5]} kg`,
      onPress: () => onDone(fromList(make[1], model[0], v)),
    }));
  }, [picker, makes, models]);
  const searchable = step === 'make' || step === 'model';
  const shown = searchable && query ? rows?.filter((r) => plain(r.label).includes(plain(query))) : rows;

  const back = {
    model: { label: make?.[1], patch: { step: 'make', make: null } },
    year: { label: `${make?.[1]} ${model?.[0]}`, patch: { step: 'model', model: null } },
    engine: { label: `${make?.[1]} ${model?.[0]}, ${year}`, patch: { step: 'year', year: null } },
  }[step];

  const head = (
    <View style={{ gap: 12, paddingBottom: 12 }}>
      {back && (
        <Pressable
          accessibilityRole="button" accessibilityLabel={t('Zurück, gewählt ist {x}', { x: back.label })} onPress={() => go(back.patch)}
          style={styles.back}>
          <Icon name="back" color={C.blue} size={22} />
          <Text style={[s.link, { flex: 1 }]}>{back.label}</Text>
        </Pressable>
      )}
      <View style={s.list}><LinkRow first label={t('Manuell anlegen')} onPress={() => onDone({ ...emptyCar(), make: make?.[1] ?? '', model: model?.[0] ?? '' })} /></View>
      {searchable && (
        <TextInput
          accessibilityLabel={t('Suchen')} placeholder={t('Suchen')} placeholderTextColor={C.soft} value={query} onChangeText={setQuery}
          autoCorrect={false} clearButtonMode="while-editing" style={[styles.search, { backgroundColor: C.card, color: C.ink }]} />
      )}
    </View>
  );
  const empty = failed ? (
    <View style={[s.card, { gap: 6 }]}>
      <Text style={s.text}>{t('Fahrzeugliste nicht verfügbar. Internetverbindung prüfen oder Fahrzeug manuell anlegen.')}</Text>
      <Pressable accessibilityRole="button" onPress={() => setAttempt((n) => n + 1)} style={styles.retry}><Text style={s.link}>{t('Erneut versuchen')}</Text></Pressable>
    </View>
  ) : rows ? (
    <Text style={[s.soft, styles.hint]}>{t('Keine Treffer. Das Fahrzeug kann manuell angelegt werden.')}</Text>
  ) : <ActivityIndicator style={{ marginTop: 30 }} />;

  return (
    <FlatList
      key={step} contentInsetAdjustmentBehavior="automatic" keyboardShouldPersistTaps="handled" keyboardDismissMode="on-drag"
      contentContainerStyle={styles.page} data={failed ? [] : shown ?? []} keyExtractor={(r) => r.key} initialNumToRender={20}
      ListHeaderComponent={head} ListEmptyComponent={empty}
      ListFooterComponent={step === 'engine'
        ? <Text style={[s.soft, styles.hint, { marginTop: 12 }]}>{t('Daten: niederländisches Zulassungsregister (RDW)')}</Text> : null}
      renderItem={({ item, index }) => (
        <Pressable
          accessibilityRole="button" onPress={item.onPress}
          style={({ pressed }) => [
            styles.option, { backgroundColor: C.card }, index === 0 && styles.first, index === shown.length - 1 && styles.last, pressed && { opacity: 0.6 },
          ]}>
          <View style={[s.row, item.detail && { minHeight: 62 }, index > 0 && s.divider]}>
            <View style={{ flex: 1 }}>
              <Text style={s.text}>{item.label}</Text>
              {item.detail && <Text style={[s.soft, styles.small]}>{item.detail}</Text>}
            </View>
            <Icon name="next" color={C.soft} size={18} />
          </View>
        </Pressable>
      )} />
  );
}

function Field({ label, unit, value, onChange, first, numeric, placeholder, keyboard }) {
  const { C, s } = useTheme();
  return (
    <View style={[s.row, { minHeight: 54 }, !first && s.divider]}>
      <Text style={s.text}>{label}</Text>
      <TextInput
        accessibilityLabel={unit ? t('{x} in {y}', { x: label, y: unit }) : label} value={value} onChangeText={onChange} maxLength={numeric ? 6 : 60}
        keyboardType={keyboard ?? (numeric ? 'decimal-pad' : 'default')} autoCorrect={false} placeholder={placeholder} placeholderTextColor={C.soft}
        style={[styles.input, { color: C.ink }]} />
      {unit && <Text style={[s.soft, { minWidth: 26 }]}>{unit}</Text>}
    </View>
  );
}

/** Leistung in kW und PS nebeneinander, beide lassen sich eintippen. */
function Power({ form, onChange, first, stock }) {
  const { C, s } = useTheme();
  const input = (key, unit) => (
    <>
      <TextInput
        accessibilityLabel={t('{x} in {y}', { x: t('Leistung'), y: unit })} value={form[key]} keyboardType="decimal-pad" maxLength={6}
        onChangeText={(v) => onChange(editPower(form, key, v))} placeholder={stock?.[key]} placeholderTextColor={C.soft}
        style={[styles.power, { color: C.ink }]} />
      <Text style={[s.soft, { minWidth: 26 }]}>{unit}</Text>
    </>
  );
  return (
    <View style={[s.row, { minHeight: 54 }, !first && s.divider]}>
      <Text style={[s.text, { flex: 1 }]}>{t('Leistung')}</Text>
      {input('kw', 'kW')}
      {input('ps', 'PS')}
    </View>
  );
}

/** Profilbild: Farbe oder Foto. */
function Look({ form, onChange }) {
  const { C, s } = useTheme();
  const color = form.color ?? COLORS[0];
  const hasPhoto = !!(form.newPhoto ?? form.photo);
  const choose = () => pickPhoto().then((uri) => uri && onChange({ ...form, newPhoto: uri }))
    .catch((e) => Alert.alert(t('Foto nicht verfügbar'), String(e?.message ?? e)));
  return (
    <View style={{ alignItems: 'center', gap: 14, paddingBottom: 6 }}>
      <Pressable accessibilityRole="button" accessibilityLabel={t('Foto wählen')} onPress={choose}>
        <Avatar car={form} uri={form.newPhoto} size={84} />
      </Pressable>
      <View style={styles.colors}>
        {COLORS.map((c, i) => {
          const on = !hasPhoto && c === color;
          return (
            <Pressable
              key={c} accessibilityRole="radio" accessibilityState={{ selected: on }} accessibilityLabel={t('Farbe {x}', { x: i + 1 })}
              onPress={() => onChange({ ...form, color: c, photo: null, newPhoto: null })} style={[styles.ring, { borderColor: on ? C.ink : 'transparent' }]}>
              <View style={[styles.color, { backgroundColor: c }]} />
            </Pressable>
          );
        })}
      </View>
      <Pressable accessibilityRole="button" onPress={choose} style={styles.retry}><Text style={s.link}>{t('Foto wählen')}</Text></Pressable>
    </View>
  );
}

/** Formular für ein Auto, form kommt aus toForm. stored = { runs, drives, max } ist, was onClear löschen würde, null bei einem neuen Auto oder während der Messung. */
export function CarForm({ form, onChange, stored, onClear }) {
  const { C, s } = useTheme();
  const set = (key) => (value) => onChange({ ...form, [key]: value, error: null });
  const setMod = (key) => (value) => onChange({ ...form, mod: { ...form.mod, [key]: value }, error: null });
  return (
    <ScrollView contentInsetAdjustmentBehavior="automatic" automaticallyAdjustKeyboardInsets keyboardShouldPersistTaps="handled" contentContainerStyle={[styles.page, { gap: 12 }]}>
      {form.error && <Text accessibilityLiveRegion="assertive" style={[styles.hint, { color: C.bad, fontSize: 17 }]}>{form.error}</Text>}
      <Look form={form} onChange={onChange} />
      <View style={s.list}>
        <Field first label={t('Marke')} value={form.make} onChange={set('make')} />
        <Field label={t('Modell')} value={form.model} onChange={set('model')} />
        <Field numeric label={t('Baujahr')} value={form.year} onChange={set('year')} />
        {!!engineText(form) && (
          <View style={[s.row, { minHeight: 54 }, s.divider]}>
            <Text style={[s.text, { flex: 1 }]}>{t('Motor')}</Text>
            <Text style={[s.soft, { fontSize: 17 }]}>{engineText(form)}</Text>
          </View>
        )}
      </View>

      <Text accessibilityRole="header" style={s.heading}>{t('Serie')}</Text>
      <View style={s.list}>
        <Power first form={form} onChange={(next) => onChange({ ...next, error: null })} />
        <Field numeric label={t('Drehmoment')} unit="Nm" value={form.nm} onChange={set('nm')} />
        <Field numeric label={t('Gewicht')} unit="kg" value={form.kg} onChange={set('kg')} />
        <Field numeric label={t('0 - 100 laut Hersteller')} unit="s" value={form.zero} onChange={set('zero')} />
      </View>
      <Text style={[s.soft, styles.hint]}>{t('Fahrzeuggewicht einschließlich Fahrer und vollem Tank.')}</Text>
      {form.electricKw ? (
        <Text style={[s.soft, styles.hint]}>
          {t('Hybrid: laut Register {x} kW Verbrennungsmotor und {y} kW Elektromotor. Als Leistung ist die Systemleistung einzutragen.', { x: Math.round(form.engineKw), y: Math.round(form.electricKw) })}
        </Text>
      ) : null}

      {form.more ? (
        <>
          <Text accessibilityRole="header" style={s.heading}>{t('Für die Leistungsschätzung')}</Text>
          <View style={s.list}>
            <View style={[s.row, { minHeight: 60 }]}>
              <Text style={s.text}>{t('Antrieb')}</Text>
              {/* Nochmal antippen hebt die Auswahl auf */}
              <View style={styles.drives}>
                <Switcher names={DRIVES.map(([, label]) => t(label))} at={DRIVES.findIndex(([key]) => key === form.drive)} onChange={(i) => set('drive')(form.drive === DRIVES[i][0] ? null : DRIVES[i][0])} />
              </View>
            </View>
            <Field numeric label={t('Nenndrehzahl')} unit="1/min" value={form.rpm} onChange={set('rpm')} />
            <Field label={t('Reifen')} value={form.tyre} onChange={set('tyre')} placeholder={t('z. B. {x}', { x: '225/45 R17' })} />
            <Field numeric label={t('Breite')} unit="cm" value={form.width} onChange={set('width')} />
            <Field numeric label={t('Höhe')} unit="cm" value={form.height} onChange={set('height')} />
            <Field numeric label={t('Stirnfläche')} unit="m²" value={form.area} onChange={set('area')} placeholder={suggestedArea(form)} />
            <Field numeric label={t('cw-Wert')} value={form.cw} onChange={set('cw')} placeholder={t('z. B. {x}', { x: decimal(0.32, 2) })} />
          </View>
          <Text style={[s.soft, styles.hint]}>
            {t('Optionale Angaben. Breite ohne Außenspiegel.')}
          </Text>
        </>
      ) : (
        <View style={s.list}><LinkRow first label={t('Angaben für genauere Leistung')} onPress={() => onChange({ ...form, more: true })} /></View>
      )}

      <View style={[s.list, { marginTop: 10 }]}>
        <View style={[s.row, { minHeight: 56 }]}>
          <Text style={[s.text, { flex: 1 }]}>{t('Weicht von der Serie ab')}</Text>
          <Switch
            accessibilityLabel={t('Weicht von der Serie ab')} value={form.tuned} onValueChange={set('tuned')} style={{ alignSelf: 'center' }}
            trackColor={{ true: C.button, false: C.off }} />
        </View>
        {form.tuned && (
          <>
            <Power form={form.mod} stock={form} onChange={(mod) => onChange({ ...form, mod, error: null })} />
            <Field numeric label={t('Drehmoment')} unit="Nm" value={form.mod.nm} onChange={setMod('nm')} placeholder={form.nm} />
            <Field numeric label={t('Nenndrehzahl')} unit="1/min" value={form.mod.rpm} onChange={setMod('rpm')} placeholder={form.rpm} />
            <Field numeric label={t('Gewicht')} unit="kg" value={form.mod.kg} onChange={setMod('kg')} placeholder={form.kg} />
            <Field label={t('Reifen')} value={form.mod.tyre} onChange={setMod('tyre')} placeholder={form.tyre} />
            <Field numeric label={t('Stirnfläche')} unit="m²" value={form.mod.area} onChange={setMod('area')} placeholder={form.area || suggestedArea(form)} />
            <Field numeric label={t('cw-Wert')} value={form.mod.cw} onChange={setMod('cw')} placeholder={form.cw} />
            <Field label={t('Notiz')} value={form.mod.note} onChange={setMod('note')} placeholder={t('z. B. {x}', { x: 'Stage 1' })} />
          </>
        )}
      </View>
      {form.tuned && <Text style={[s.soft, styles.hint]}>{t('Gilt für neue Fahrten. Leere Felder entsprechen dem Serienwert.')}</Text>}
      {stored && (stored.runs.length > 0 || stored.drives.length > 0 || stored.max) && (
        <>
          <Text accessibilityRole="header" style={s.heading}>{t('Gespeicherte Daten')}</Text>
          <View style={s.list}><LinkRow first danger label={t('Alle Fahrten und Statistiken löschen')} onPress={onClear} /></View>
          <Text style={[s.soft, styles.hint]}>{t('Fahrten: {x}, Aufzeichnungen: {y}', { x: stored.runs.length, y: stored.drives.length })}</Text>
        </>
      )}
    </ScrollView>
  );
}

const TANKS = [[0.1, 'Leer'], [0.3, '¼'], [0.5, '½'], [0.7, '¾'], [0.9, 'Voll']];

/** Beladung und Temperatur eines Laufs, form kommt aus toLoadForm. */
export function LoadForm({ form, onChange }) {
  const { C, s } = useTheme();
  const set = (key) => (value) => onChange({ ...form, [key]: value, error: null });
  return (
    <ScrollView contentInsetAdjustmentBehavior="automatic" automaticallyAdjustKeyboardInsets keyboardShouldPersistTaps="handled" contentContainerStyle={[styles.page, { gap: 12 }]}>
      {form.error && <Text accessibilityLiveRegion="assertive" style={[styles.hint, { color: C.bad, fontSize: 17 }]}>{form.error}</Text>}
      <Text accessibilityRole="header" style={[s.heading, { marginTop: 0 }]}>{t('Personen im Fahrzeug')}</Text>
      <Chips value={form.people} onChange={set('people')} choices={[1, 2, 3, 4, 5].map((n) => [n, `${n}`, t('{x} Personen', { x: n })])} />
      <Text accessibilityRole="header" style={s.heading}>{t('Tankfüllung')}</Text>
      <Chips value={form.tank} onChange={set('tank')} choices={TANKS.map(([key, label]) => [key, key === 0.1 || key === 0.9 ? t(label) : label])} />
      <View style={[s.list, { marginTop: 10 }]}>
        <Field first numeric label={t('Gepäck')} unit="kg" value={form.extra} onChange={set('extra')} placeholder="0" />
        <Field numeric keyboard="numbers-and-punctuation" label={t('Außentemperatur')} unit="°C" value={form.temperature} onChange={set('temperature')}
          placeholder={form.measured === null ? '' : decimal(form.measured, 1)} />
      </View>
      <Text style={[s.soft, styles.hint]}>{t('Berechnet mit 75 kg je Person. Gilt auch für neue Fahrten innerhalb der nächsten 3 Stunden.')}</Text>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  page: { paddingHorizontal: 16, paddingTop: 12, paddingBottom: 30 },
  hint: { paddingHorizontal: 4, fontSize: 13 },
  small: { fontSize: 15, marginTop: 1 },
  back: { minHeight: 44, flexDirection: 'row', alignItems: 'center', gap: 4 },
  retry: { minHeight: 44, justifyContent: 'center' },
  search: { minHeight: 46, borderRadius: 23, paddingHorizontal: 18, fontSize: 17 },
  option: { paddingHorizontal: 20 },
  first: { borderTopLeftRadius: 24, borderTopRightRadius: 24 },
  last: { borderBottomLeftRadius: 24, borderBottomRightRadius: 24 },
  input: { flex: 1, minWidth: 0, minHeight: 48, fontSize: 17, textAlign: 'right', ...tabular },
  colors: { flexDirection: 'row', gap: 6 },
  ring: { width: 44, height: 44, borderRadius: 22, borderWidth: 2, alignItems: 'center', justifyContent: 'center' },
  color: { width: 32, height: 32, borderRadius: 16 },
  drives: { flex: 1, maxWidth: 240, marginLeft: 'auto' },
  power: { width: 62, minHeight: 48, fontSize: 17, textAlign: 'right', ...tabular },
});
