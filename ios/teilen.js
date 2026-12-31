// Blatt „Teilen“: erst, was sich jeder ansehen kann, dann die Datei für Nullhundert, dann die reinen Daten.
import { useState } from 'react';
import { ActivityIndicator, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { Icon, useTheme } from './anzeige';
import { t } from './sprache';

const GROUPS = [
  ['Zum Ansehen', [
    ['link', 'Interaktiver Link', 'Öffnet sich auf jedem Handy und Computer im Browser, mit Verläufen zum Antippen und Abspielen'],
    ['pdf', 'PDF', 'Alle Zeiten, Werte und Verläufe zum Lesen und Drucken'],
    ['html', 'Interaktive Seite als Datei', 'Für den Webbrowser am Computer. Am Handy zeigt die Vorschau oft nur eine leere Seite, nimm dort den Link'],
  ]],
  ['An andere mit der App Nullhundert', [['send', 'Fahrt zum Einlesen senden', 'Als Datei mit kurzer Anleitung. In der App stehen dann alle Werte wie bei dir']]],
  ['Daten', [
    ['csv', 'CSV', 'Alle Messwerte, für Excel oder zum Einlesen in Nullhundert'],
    ['gpx', 'GPX', 'Der gefahrene Weg für Karten-Apps'],
  ]],
];

/** onShare(kind) liefert ein Promise, solange zeigt die Zeile, dass gearbeitet wird. Ohne Weg gibt es kein GPX. */
export function SharePage({ hasTrack, onShare }) {
  const { C, s } = useTheme();
  const [busy, setBusy] = useState(null);
  const go = (kind) => {
    if (busy) return;
    setBusy(kind);
    onShare(kind).finally(() => setBusy(null));
  };
  return (
    <ScrollView contentInsetAdjustmentBehavior="automatic" contentContainerStyle={styles.page}>
      {GROUPS.map(([title, rows], n) => (
        <View key={title} style={{ gap: 12 }}>
          <Text accessibilityRole="header" style={[s.heading, !n && { marginTop: 0 }]}>{t(title)}</Text>
          <View style={s.list}>
            {rows.filter(([kind]) => hasTrack || kind !== 'gpx').map(([kind, name, detail], i) => (
              <Pressable key={kind} accessibilityRole="button" onPress={() => go(kind)} style={({ pressed }) => [s.row, { minHeight: 64, paddingVertical: 10 }, i > 0 && s.divider, pressed && { opacity: 0.5 }]}>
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
      <Text style={[s.soft, styles.hint]}>{t('Alle Dateien und der Link enthalten den Ort der Fahrt. Beim Link stecken die Werte im Link selbst, es wird nichts hochgeladen.')}</Text>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  page: { paddingHorizontal: 16, paddingTop: 18, paddingBottom: 20, gap: 12 },
  hint: { paddingHorizontal: 4, fontSize: 13 },
});
