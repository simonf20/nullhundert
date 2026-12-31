// Blatt „Nullhundert PRO“: was dazugehört, Einmalkauf oder Abo.
import { useEffect, useState } from 'react';
import { ActivityIndicator, Alert, AppState, Linking, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { Icon, LinkRow, SwitchRow, tabular, useTheme } from './anzeige';
import { MONTHLY, ONCE, buy, loadPrices, manage, refresh, restore, setPlain, usePro } from './pro';
import { t } from './sprache';

const PRIVACY = 'https://simonf20.github.io/nullhundert/datenschutz.html';
const TERMS = 'https://www.apple.com/legal/internet-services/itunes/dev/stdeula/';

const PARTS = [
  ['car', 'CarPlay und Apple Watch', 'Messung starten und stoppen, Messziel wechseln und Ergebnisse im Auto und am Handgelenk'],
  ['route', 'Support von externen GPS- und OBD-Geräten', 'RaceBox- und dragy-Integration für 25 Hz GPS, OBD2 (ELM327 BLE) für Diagnosemesswerte aus dem Fahrzeug'],
  ['engine', 'Analyse', 'Leistungskurve, Fahrzeugzustand, Vergleich zweier Fahrten und Berechnungstools'],
  ['speed', 'Schaltempfehlung', 'Optischer und akustischer Hinweis für empfohlenen Gangwechsel'],
  ['play', 'Replay der Fahrt in der Karte', 'Mit synchronisierten Messwerten'],
  ['runs', 'Teilen', 'PDF, interaktive Seite, CSV und GPX'],
];

/** onDone schließt das Blatt nach einem Kauf. */
export function ProPage({ onDone }) {
  const { C, s } = useTheme();
  const { owned, tester, plain, prices } = usePro();
  const [busy, setBusy] = useState(null);
  useEffect(() => {
    loadPrices();
    // Nach dem Kündigen in den Einstellungen von Apple
    const sub = AppState.addEventListener('change', (state) => state === 'active' && refresh());
    return () => sub.remove();
  }, []);

  const work = async (what, action) => {
    if (busy) return;
    setBusy(what);
    try {
      await action();
    } catch (e) {
      Alert.alert(t('Das hat nicht geklappt'), String(e?.message ?? e));
    }
    setBusy(null);
  };
  const order = (id) => work(id, async () => {
    const answer = await buy(id);
    if (answer === 'pending') Alert.alert(t('Kauf wartet auf Freigabe'), t('Sobald er erlaubt ist, schaltet sich Pro von selbst frei.'));
    if (answer === 'done') onDone();
  });
  const again = () => work('restore', async () => {
    if (await restore()) return onDone();
    return Alert.alert(t('Kein Kauf gefunden'), t('Prüfe, ob du im App Store mit demselben Account angemeldet bist.'));
  });

  const both = owned.includes(ONCE) && owned.includes(MONTHLY);
  const offer = (id, title, detail, main) => (
    <Pressable
      key={id} accessibilityRole="button" disabled={!!busy} onPress={() => order(id)}
      style={({ pressed }) => [styles.offer, { backgroundColor: main ? C.button : C.card, borderColor: main ? C.button : C.line }, pressed && { opacity: 0.7 }]}>
      <View style={{ flex: 1 }}>
        <Text style={[s.strong, main && { color: '#FFFFFF' }]}>{t(title)}</Text>
        <Text style={[s.soft, { fontSize: 15 }, main && { color: '#FFFFFF' }]}>{t(detail)}</Text>
      </View>
      {busy === id ? <ActivityIndicator color={main ? '#FFFFFF' : C.soft} /> : <Text style={[s.number, tabular, main && { color: '#FFFFFF' }]}>{id === MONTHLY ? t('{x} / Monat', { x: prices[id] }) : prices[id]}</Text>}
    </Pressable>
  );
  const offers = prices && [
    !owned.includes(ONCE) && prices[ONCE] && offer(ONCE, 'Einmal kaufen', 'Einmal zahlen, für immer behalten', true),
    !owned.length && prices[MONTHLY] && offer(MONTHLY, 'Monatlich', 'Jederzeit kündbar', false),
  ].filter(Boolean);

  return (
    <ScrollView contentInsetAdjustmentBehavior="automatic" contentContainerStyle={styles.page}>
      <View style={s.list}>
        {PARTS.map(([icon, name, detail], i) => (
          <View key={name} accessible style={[s.row, { minHeight: 60, gap: 14, paddingVertical: 10 }, i > 0 && s.divider]}>
            <Icon name={icon} color={C.blue} size={26} />
            <View style={{ flex: 1 }}>
              <Text style={s.text}>{t(name)}</Text>
              <Text style={[s.soft, { fontSize: 15 }]}>{t(detail)}</Text>
            </View>
          </View>
        ))}
      </View>
      <Text style={[s.soft, styles.hint]}>{t('Messen, eigene Abschnitte, deine Fahrten und „Live“ mit den Sensoren des iPhones bleiben kostenlos. Demos zeigen dir alles aus Pro.')}</Text>

      {owned.length > 0 && (
        <View style={[s.card, { flexDirection: 'row', alignItems: 'center', gap: 10 }]}>
          <Icon name="check" color={C.good} size={24} />
          <Text style={[s.strong, { flex: 1 }]}>{t(owned.includes(ONCE) ? 'Pro ist freigeschaltet, für immer' : 'Pro ist mit deinem Abo freigeschaltet')}</Text>
        </View>
      )}
      {both && <Text style={[s.soft, styles.hint]}>{t('Dein Abo läuft noch. Du brauchst es nicht mehr und kannst es kündigen.')}</Text>}
      {!prices && <ActivityIndicator color={C.soft} style={{ marginVertical: 20 }} />}
      {offers?.length > 0 && <View style={{ gap: 10 }}>{offers}</View>}
      {offers && !offers.length && !owned.length && <Text style={[s.soft, styles.hint]}>{t('Der App Store zeigt gerade keine Preise. Prüfe die Internetverbindung und öffne die Seite neu.')}</Text>}

      {tester && (
        <>
          <View style={s.list}><SwitchRow first label={t('App ohne PRO ansehen')} value={plain} onChange={setPlain} /></View>
          <Text style={[s.soft, styles.hint]}>{t('Du hast eine Testversion, darin ist Pro frei. Käufe kosten hier nichts.')}</Text>
        </>
      )}

      <View style={s.list}>
        <LinkRow first label={t(busy === 'restore' ? 'Wird geprüft …' : 'Käufe wiederherstellen')} onPress={again} />
        {owned.includes(MONTHLY) && <LinkRow label={t('Abo verwalten oder kündigen')} onPress={() => work('manage', manage)} />}
        <LinkRow label={t('Nutzungsbedingungen')} onPress={() => Linking.openURL(TERMS)} />
        <LinkRow label={t('Datenschutz')} onPress={() => Linking.openURL(PRIVACY)} />
      </View>
      {prices?.[MONTHLY] && (
        <Text style={[s.soft, styles.hint]}>
          {t('Nullhundert PRO monatlich kostet {x} im Monat und verlängert sich von selbst, bis du kündigst, spätestens 24 Stunden vor Ablauf. Bezahlt wird über deinen Apple-Account. Kündigen kannst du jederzeit in den Einstellungen des iPhones unter deinem Namen, Abonnements.', { x: prices[MONTHLY] })}
        </Text>
      )}
    </ScrollView>
  );
}

/** Karte an einer Stelle, die zu Pro gehört */
export function ProCard({ title, text, onOpen }) {
  const { s } = useTheme();
  return (
    <View style={s.list}>
      <View style={{ paddingVertical: 14, gap: 4 }}>
        <Text style={s.strong}>{title}</Text>
        <Text style={s.soft}>{text}</Text>
      </View>
      <LinkRow label={t('Nullhundert PRO ansehen')} onPress={onOpen} />
    </View>
  );
}

const styles = StyleSheet.create({
  page: { paddingHorizontal: 16, paddingTop: 18, paddingBottom: 20, gap: 12 },
  hint: { paddingHorizontal: 4, fontSize: 13 },
  offer: { flexDirection: 'row', alignItems: 'center', gap: 10, minHeight: 68, borderRadius: 22, borderCurve: 'continuous', borderWidth: 1.5, paddingHorizontal: 18, paddingVertical: 12 },
});
