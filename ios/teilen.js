// Blatt „Teilen“: erst, was sich jeder ansehen kann, dann die Datei für Nullhundert, dann die reinen Daten.
import { useState } from 'react';
import { ActivityIndicator, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { Icon, SwitchRow, useTheme } from './anzeige';
import { t } from './sprache';

const GROUPS = [
  ['Bericht', [
    ['link', 'Interaktiver Link', 'Interaktiver Bericht im Browser, ohne App und ohne Upload'],
    ['pdf', 'PDF', 'Bericht mit allen Zeiten, Messwerten und Diagrammen'],
    ['html', 'Interaktiver Bericht (HTML)', 'Für Desktop-Browser, auf Mobilgeräten den Link verwenden'],
  ]],
  ['Austausch mit Nullhundert', [['send', 'Fahrt exportieren', 'Vollständiger Datensatz für den Import in Nullhundert']]],
  ['Rohdaten', [
    ['csv', 'CSV', 'Messwerte als Tabelle, z. B. für Excel'],
    ['gpx', 'GPX', 'Streckenverlauf für Karten- und Navigations-Apps'],
  ]],
];

// Full = mit den Berichten zu beiden Fahrten
const PAIR = [
  ['Vergleich', [
    ['pdf', 'PDF', 'Leistungskurve, Zeiten und Verläufe beider Fahrten übereinander'],
    ['html', 'Interaktiver Bericht (HTML)', 'Für Desktop-Browser, auf Mobilgeräten das PDF verwenden'],
  ]],
  ['Vergleich mit Einzelberichten', [
    ['pdfFull', 'PDF', 'Erst der Vergleich, danach der ausführliche Bericht zu jeder Fahrt'],
    ['htmlFull', 'Interaktiver Bericht (HTML)', 'Umschalten zwischen Vergleich, Fahrt 1 und Fahrt 2, für Desktop-Browser'],
  ]],
];

/** onShare(kind, place) liefert ein Promise, solange zeigt die Zeile, dass gearbeitet wird. place = Bericht mit Streckenverlauf, bei jedem Öffnen erst einmal aus. Ohne Weg gibt es ihn nicht und kein GPX. pair = Bericht zu zwei Fahrten */
export function SharePage({ hasTrack, pair, onShare }) {
  const { C, s } = useTheme();
  const [busy, setBusy] = useState(null);
  const [place, setPlace] = useState(false);
  const placed = (group) => hasTrack && group === (pair ? 1 : 0); // Der Schalter steht über den Berichten, für die er gilt
  const go = (kind) => {
    if (busy) return;
    setBusy(kind);
    onShare(kind, place).finally(() => setBusy(null));
  };
  return (
    <ScrollView contentInsetAdjustmentBehavior="automatic" contentContainerStyle={styles.page}>
      {(pair ? PAIR : GROUPS).map(([title, rows], n) => (
        <View key={title} style={{ gap: 12 }}>
          <Text accessibilityRole="header" style={[s.heading, !n && { marginTop: 0 }]}>{t(title)}</Text>
          <View style={s.list}>
            {placed(n) && <SwitchRow first label={t('Streckenverlauf mitsenden')} detail={t('Zeigt im Bericht, wo die Fahrt stattfand')} value={place} onChange={setPlace} />}
            {rows.filter(([kind]) => hasTrack || kind !== 'gpx').map(([kind, name, detail], i) => (
              <Pressable key={kind} accessibilityRole="button" onPress={() => go(kind)} style={({ pressed }) => [s.row, { minHeight: 64, paddingVertical: 10 }, (i > 0 || placed(n)) && s.divider, pressed && { opacity: 0.5 }]}>
                <View style={{ flex: 1 }}>
                  <Text style={s.text}>{t(name)}</Text>
                  <Text style={[s.soft, { fontSize: 15 }]}>{t(detail)}</Text>
                </View>
                {busy === kind ? <ActivityIndicator color={C.soft} /> : <Icon name="next" color={C.soft} size={20} />}
              </Pressable>
            ))}
          </View>
        </View>
      ))}
      <Text style={[s.soft, styles.hint]}>{t(pair ? 'Der Vergleich selbst enthält keine Standortdaten.' : 'CSV, GPX und „Fahrt exportieren“ enthalten immer Standortdaten. Beim interaktiven Link sind die Messwerte Bestandteil der Adresse, es erfolgt kein Upload.')}</Text>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  page: { paddingHorizontal: 16, paddingTop: 12, paddingBottom: 20, gap: 12 },
  hint: { paddingHorizontal: 4, fontSize: 13 },
});
