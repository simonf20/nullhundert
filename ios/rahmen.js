// Einfacher Rahmen für die Vorschau im Browser. Auf dem iPhone gilt rahmen.ios.js.
import { useState } from 'react';
import { Alert, Modal, Pressable, StyleSheet, Text, View } from 'react-native';
import { Icon, LinkRow, PageTitle, useTheme } from './anzeige';
import { SignalFrame, SignalLine } from './signal';
import { t } from './sprache';

let openList = null;
export const setLongList = (open) => {
  openList = open;
};
export const choose = (title, options) => (options.length > 7 || options.some((o) => o.detail) ? openList({ title, options }) : Alert.alert(title, '', options.map(({ title: text, onPress }) => ({ text, onPress }))));

function Button({ label, onPress }) {
  const { C } = useTheme();
  return (
    <Pressable accessibilityRole="button" onPress={onPress} style={[styles.button, { backgroundColor: C.card }]}>
      <Text style={{ color: C.blue, fontSize: 17, fontWeight: '600' }}>{label}</Text>
    </Pressable>
  );
}

export function Rahmen({ pages, sheets, signal, colors, onReady, onSelect, onSettings }) {
  const { s } = useTheme();
  const [tab, show] = useState(pages[0].key);
  const setTab = (key) => {
    show(key);
    onSelect(key);
  };
  onReady.current = setTab;
  const page = pages.find((p) => p.key === tab);
  const { menu, action, profile } = page;
  const [choosing, setChoosing] = useState(false);
  return (
    <View style={{ flex: 1, backgroundColor: colors.ground }}>
      <View style={styles.head}>
        <PageTitle title={page.title} profile={profile} onPress={() => setChoosing(!choosing)} />
        <View style={{ flexDirection: 'row', gap: 8 }}>
          {menu && (
            <Button
              label={`${menu.label} ▾`}
              onPress={() => menu.items[(menu.items.findIndex((x) => x.selected) + 1) % menu.items.length].onPress()} />
          )}
          {action && <Button label={action.label} onPress={action.onPress} />}
          <Pressable accessibilityRole="button" accessibilityLabel={t('Einstellungen')} onPress={onSettings} style={[styles.button, { backgroundColor: colors.card, paddingHorizontal: 11 }]}>
            <Icon name="settings" color={colors.blue} size={22} />
          </Pressable>
        </View>
      </View>
      <View style={{ flex: 1 }}>
        {page.content}
        <SignalLine signal={signal} />
      </View>
      <SignalFrame signal={signal} />
      {choosing && profile && (
        <View style={[s.list, styles.choice, { borderColor: colors.line }]}>
          {profile.options.map((o, i) => (
            <LinkRow key={o.title} first={!i} label={o.selected ? `✓ ${o.title}` : o.title} onPress={() => {
              setChoosing(false);
              o.onPress();
            }} />
          ))}
        </View>
      )}
      <View accessibilityRole="tablist" style={[styles.tabs, { backgroundColor: colors.bar, borderTopColor: colors.line }]}>
        {pages.map(({ key, title }) => {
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
      {sheets.map(({ key, title, onClose, action, content, band }) => (
        <Modal key={key} visible animationType="slide" onRequestClose={onClose}>
          <View style={{ flex: 1, backgroundColor: colors.ground }}>
            <View style={styles.head}>
              <Button label={t('Schließen')} onPress={onClose} />
              <Text style={s.strong}>{title}</Text>
              {action ? <Button label={action.label} onPress={action.onPress} /> : <View style={{ width: 90 }} />}
            </View>
            <View style={{ flex: 1 }}>
              {content}
              {band && <SignalLine signal={signal} />}
              {band && signal?.preview && <SignalFrame signal={signal} />}
            </View>
          </View>
        </Modal>
      ))}
    </View>
  );
}

const styles = StyleSheet.create({
  head: { minHeight: 60, flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingHorizontal: 20 },
  choice: { position: 'absolute', left: 16, right: 60, top: 62, borderWidth: 1, zIndex: 5 },
  button: { minHeight: 44, justifyContent: 'center', borderRadius: 22, paddingHorizontal: 16 },
  tabs: { flexDirection: 'row', borderTopWidth: StyleSheet.hairlineWidth, paddingVertical: 6 },
  tab: { flex: 1, minHeight: 48, alignItems: 'center', gap: 2 },
});
