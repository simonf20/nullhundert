// Rahmen der App aus Bausteinen von iOS selbst: Reiterleiste, Titelleisten, Knöpfe, Menü und Blätter.
// So sieht er immer aus wie im installierten System, ab iOS 26 aus Glas.
import { useRef, useState } from 'react';
import { StyleSheet, Text } from 'react-native';
import { ScreenStack, ScreenStackHeaderLeftView, ScreenStackItem, Tabs } from 'react-native-screens';
import { t } from './sprache';

const SYMBOLS = {
  measure: ['stopwatch', 'stopwatch.fill'],
  speed: ['speedometer', 'speedometer'],
  runs: ['list.bullet', 'list.bullet'],
  settings: ['gearshape', 'gearshape.fill'],
};
const symbol = (name) => ({ type: 'sfSymbol', name });
// Ohne eigene Farbe malt iOS die Leiste reinweiß oder reinschwarz mit einer Trennlinie.
const bar = { hideShadow: true, translucent: true };

/** Seiten haben den großen Namen links, auf dem gleichen Hintergrund wie der Inhalt. */
const pageHeader = (colors, title) => ({
  ...bar, title: '', backgroundColor: colors.ground,
  children: (
    <ScreenStackHeaderLeftView hidesSharedBackground>
      <Text accessibilityRole="header" numberOfLines={1} maxFontSizeMultiplier={1.15} style={[styles.title, { color: colors.ink }]}>{title}</Text>
    </ScreenStackHeaderLeftView>
  ),
});

/** Blätter haben einen schlichten Kopf in der Farbe des Hintergrunds. */
const sheetHeader = (colors, title) => ({ ...bar, title, titleColor: colors.ink, backgroundColor: colors.ground });

function Item({ id, colors, config, children, ...rest }) {
  return (
    <ScreenStackItem
      screenId={id} activityState={2} style={StyleSheet.absoluteFill} contentStyle={{ backgroundColor: colors.ground }}
      headerConfig={config} {...rest}>
      {children}
    </ScreenStackItem>
  );
}

function menuButton({ title, label, hint, items }) {
  return {
    type: 'menu', title: label, accessibilityLabel: hint,
    menu: {
      title, singleSelection: true,
      items: items.map((x) => ({ type: 'action', title: x.title, state: x.selected ? 'on' : 'off', onPress: x.onPress })),
    },
  };
}

/**
 * pages = [{ key, title, menu, content }], sheets = [{ key, title, onClose, action, content }], action darf fehlen.
 * onReady.current(key) wechselt die Seite vom Code aus, onSelect(key) meldet jeden Wechsel.
 */
export function Rahmen({ pages, sheets, colors, onReady, onSelect }) {
  // iOS führt die Auswahl. provenance ist der letzte Stand, den iOS gemeldet hat.
  const provenance = useRef(0);
  const [request, setRequest] = useState({ selectedScreenKey: pages[0].key, baseProvenance: 0 });
  onReady.current = (key) => setRequest({ selectedScreenKey: key, baseProvenance: provenance.current });

  return (
    <ScreenStack style={styles.fill}>
      <Item id="tabs" colors={colors} config={{ hidden: true }}>
        <Tabs.Host
          navStateRequest={request} nativeContainerStyle={{ backgroundColor: colors.ground }}
          ios={{ tabBarTintColor: colors.blue }}
          onTabSelected={(e) => {
            provenance.current = e.nativeEvent.provenance;
            onSelect(e.nativeEvent.selectedScreenKey);
          }}>
          {pages.map(({ key, title, menu, content }) => (
            <Tabs.Screen
              key={key} screenKey={key} title={title} style={{ backgroundColor: colors.ground }}
              ios={{ icon: symbol(SYMBOLS[key][0]), selectedIcon: symbol(SYMBOLS[key][1]) }}>
              <ScreenStack style={styles.fill}>
                <Item
                  id={key} colors={colors}
                  config={{ ...pageHeader(colors, title), headerRightBarButtonItems: menu ? [menuButton(menu)] : undefined }}>
                  {content}
                </Item>
              </ScreenStack>
            </Tabs.Screen>
          ))}
        </Tabs.Host>
      </Item>
      {sheets.map(({ key, title, onClose, action, content }) => (
        <Item
          key={key} id={key} colors={colors} stackPresentation="pageSheet" onDismissed={onClose}
          config={{
            ...sheetHeader(colors, title),
            headerLeftBarButtonItems: [{ type: 'button', icon: symbol('xmark'), accessibilityLabel: t('Schließen'), onPress: onClose }],
            headerRightBarButtonItems: action && [{
              type: 'button', icon: symbol(action.symbol), accessibilityLabel: action.label, onPress: action.onPress,
              ...(action.prominent ? { variant: 'prominent', tintColor: colors.button } : null),
            }],
          }}>
          {content}
        </Item>
      ))}
    </ScreenStack>
  );
}

const styles = StyleSheet.create({
  fill: { flex: 1 },
  title: { fontSize: 28, fontWeight: '700', letterSpacing: -0.4 },
});
