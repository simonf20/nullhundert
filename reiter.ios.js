// Reiterleiste von iOS selbst. So sieht sie immer aus wie im installierten System, ab iOS 26 aus Glas.
import { useRef, useState } from 'react';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import { Tabs } from 'react-native-screens';

const SYMBOLS = {
  measure: ['speedometer', 'speedometer'],
  runs: ['list.bullet', 'list.bullet'],
  settings: ['gearshape', 'gearshape.fill'],
};
const symbol = (name) => ({ type: 'sfSymbol', name });

/** pages = [[Schlüssel, Titel, Inhalt]], jump(Schlüssel) aus onReady wechselt die Seite vom Code aus. */
export function Reiter({ pages, colors, onReady }) {
  // iOS führt die Auswahl. provenance ist der letzte Stand, den iOS gemeldet hat.
  const provenance = useRef(0);
  const [request, setRequest] = useState({ selectedScreenKey: pages[0][0], baseProvenance: 0 });
  onReady.current = (key) => setRequest({ selectedScreenKey: key, baseProvenance: provenance.current });

  return (
    <Tabs.Host
      navStateRequest={request} nativeContainerStyle={{ backgroundColor: colors.ground }}
      ios={{ tabBarTintColor: colors.blue }}
      onTabSelected={(e) => {
        provenance.current = e.nativeEvent.provenance;
      }}>
      {pages.map(([key, title, content]) => (
        <Tabs.Screen
          key={key} screenKey={key} title={title} style={{ backgroundColor: colors.ground }}
          ios={{ icon: symbol(SYMBOLS[key][0]), selectedIcon: symbol(SYMBOLS[key][1]) }}>
          {/* Eigener Provider, damit der untere Rand die Leiste einschließt */}
          <SafeAreaProvider>{content}</SafeAreaProvider>
        </Tabs.Screen>
      ))}
    </Tabs.Host>
  );
}
