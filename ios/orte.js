// Koordinaten von Start und Ende. Antippen kopiert sie oder öffnet sie in einer Karten-App.
import { useState } from 'react';
import { Linking, Pressable, Text, View } from 'react-native';
import { setStringAsync } from 'expo-clipboard';
import { Icon, tabular, useTheme } from './anzeige';
import { choose } from './rahmen';
import { t } from './sprache';

/** places = [[Name, Breite, Länge], …] */
export function Places({ places }) {
  const { C, s } = useTheme();
  const [copied, setCopied] = useState(null);
  const use = (name, at) => choose(`${t(name)}: ${at}`, [
    { title: t('Koordinaten kopieren'), onPress: () => setStringAsync(at).then(() => setCopied(name)).catch(() => {}) },
    { title: t('In Apple Karten öffnen'), onPress: () => Linking.openURL(`https://maps.apple.com/?ll=${at}&q=${at}`) },
    { title: t('In Google Maps öffnen'), onPress: () => Linking.openURL(`https://www.google.com/maps/search/?api=1&query=${at}`) },
  ]);
  return (
    <View>
      {places.map(([name, lat, lon], i) => {
        const at = `${lat.toFixed(6)},${lon.toFixed(6)}`;
        return (
          <Pressable key={name} accessibilityRole="button" onPress={() => use(name, at)} style={[s.row, i > 0 && s.divider]}>
            <Text style={[s.text, { flex: 1 }]}>{t(name)}</Text>
            <Text style={[s.soft, tabular]}>{copied === name ? t('Kopiert') : at.replace(',', ', ')}</Text>
            <Icon name="next" color={C.soft} size={20} />
          </Pressable>
        );
      })}
    </View>
  );
}
