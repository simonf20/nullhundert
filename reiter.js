// Einfache Reiterleiste für die Vorschau im Browser. Auf dem iPhone gilt reiter.ios.js.
import { useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Icon } from './anzeige';

export function Reiter({ pages, colors, onReady }) {
  const [tab, setTab] = useState(pages[0][0]);
  onReady.current = setTab;
  return (
    <View style={{ flex: 1, backgroundColor: colors.ground }}>
      <View style={{ flex: 1 }}>{pages.find(([key]) => key === tab)[2]}</View>
      <View accessibilityRole="tablist" style={[styles.tabs, { backgroundColor: colors.bar, borderTopColor: colors.line }]}>
        {pages.map(([key, title]) => {
          const color = key === tab ? colors.blue : colors.soft;
          return (
            <Pressable
              key={key} accessibilityRole="tab" accessibilityState={{ selected: key === tab }} style={styles.tab}
              onPress={() => setTab(key)}>
              <Icon name={key} color={color} />
              <Text style={{ color, fontSize: 12, fontWeight: '600' }}>{title}</Text>
            </Pressable>
          );
        })}
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  tabs: { flexDirection: 'row', borderTopWidth: StyleSheet.hairlineWidth, paddingVertical: 6 },
  tab: { flex: 1, minHeight: 48, alignItems: 'center', gap: 2 },
});
