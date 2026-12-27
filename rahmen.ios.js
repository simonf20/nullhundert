// Rahmen der App aus Bausteinen von iOS selbst: Reiterleiste, Titelleisten, Knöpfe, Menü und Blätter.
// So sieht er immer aus wie im installierten System, ab iOS 26 aus Glas.
import { useRef, useState } from 'react';
import { Platform, StyleSheet } from 'react-native';
import { ScreenStack, ScreenStackItem, Tabs } from 'react-native-screens';

const SYMBOLS = {
  measure: ['speedometer', 'speedometer'],
  runs: ['list.bullet', 'list.bullet'],
  settings: ['gearshape', 'gearshape.fill'],
};
const symbol = (name) => ({ type: 'sfSymbol', name });
// Der Inhalt läuft unter der Titelleiste durch. Vor iOS 26 braucht sie dafür einen eigenen Hintergrund.
const HEADER = { translucent: true, blurEffect: parseInt(Platform.Version, 10) < 26 ? 'systemChromeMaterial' : undefined };

function Item({ id, colors, header, children, ...rest }) {
  return (
    <ScreenStackItem
      screenId={id} activityState={2} style={StyleSheet.absoluteFill} contentStyle={{ backgroundColor: colors.ground }}
      headerConfig={header} {...rest}>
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
 * pages = [{ key, title, menu, content }], sheets = [{ key, title, onClose, action, content }].
 * onReady.current(key) wechselt die Seite vom Code aus.
 */
export function Rahmen({ pages, sheets, colors, onReady }) {
  // iOS führt die Auswahl. provenance ist der letzte Stand, den iOS gemeldet hat.
  const provenance = useRef(0);
  const [request, setRequest] = useState({ selectedScreenKey: pages[0].key, baseProvenance: 0 });
  onReady.current = (key) => setRequest({ selectedScreenKey: key, baseProvenance: provenance.current });

  return (
    <ScreenStack style={styles.fill}>
      <Item id="tabs" colors={colors} header={{ hidden: true }}>
        <Tabs.Host
          navStateRequest={request} nativeContainerStyle={{ backgroundColor: colors.ground }}
          ios={{ tabBarTintColor: colors.blue }}
          onTabSelected={(e) => {
            provenance.current = e.nativeEvent.provenance;
          }}>
          {pages.map(({ key, title, menu, content }) => (
            <Tabs.Screen
              key={key} screenKey={key} title={title} style={{ backgroundColor: colors.ground }}
              ios={{ icon: symbol(SYMBOLS[key][0]), selectedIcon: symbol(SYMBOLS[key][1]) }}>
              <ScreenStack style={styles.fill}>
                <Item
                  id={key} colors={colors}
                  header={{ ...HEADER, title, largeTitle: true, headerRightBarButtonItems: menu ? [menuButton(menu)] : undefined }}>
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
          header={{
            ...HEADER, title,
            headerLeftBarButtonItems: [{ type: 'button', icon: symbol('xmark'), accessibilityLabel: 'Schließen', onPress: onClose }],
            headerRightBarButtonItems: [{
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

const styles = StyleSheet.create({ fill: { flex: 1 } });
