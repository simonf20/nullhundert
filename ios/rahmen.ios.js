// Rahmen der App aus Bausteinen von iOS selbst: Reiterleiste, Titelleisten, Knöpfe, Menü und Blätter.
// So sieht er immer aus wie im installierten System, ab iOS 26 aus Glas.
import { useRef, useState } from 'react';
import { ActionSheetIOS, StyleSheet, Text, View } from 'react-native';
import { FullWindowOverlay, ScreenStack, ScreenStackHeaderCenterView, ScreenStackHeaderLeftView, ScreenStackItem, Tabs } from 'react-native-screens';
import { GLASS, Head, Layer, PageTitle, useTheme } from './anzeige';
import { SignalFrame, SignalLine } from './signal';
import { t } from './sprache';

const SYMBOLS = {
  measure: ['stopwatch', 'stopwatch.fill'],
  speed: ['speedometer', 'speedometer'],
  engine: ['engine.combustion', 'engine.combustion.fill'],
  runs: ['list.bullet', 'list.bullet'],
};
const symbol = (name) => ({ type: 'sfSymbol', name });
// Der Inhalt rollt sichtbar unter den Leisten durch: ab iOS 26 blendet das System ihn weich aus, davor ist die Leiste milchig.
const bar = (colors) => ({ hideShadow: true, translucent: true, ...(GLASS ? { backgroundColor: 'transparent' } : { backgroundColor: `${colors.ground}B3`, blurEffect: 'regular' }) });
const edge = (top) => (GLASS ? { scrollEdgeEffects: { top, bottom: 'automatic', left: 'automatic', right: 'automatic' } } : null);
const SOFT = edge('soft');
const NONE = edge('hidden'); // Blätter haben ihren eigenen durchscheinenden Kopf

let openList = null;
/** Meldet an, wie eine lange Auswahl als Blatt aufgeht: open({ title, options }). */
export const setLongList = (open) => {
  openList = open;
};

/** Auswahl als Liste von iOS, bei vielen Einträgen als eigenes Blatt: Dort rutscht der Titel an den Rand. options = [{ title, detail, selected, onPress }] */
export function choose(title, options) {
  if (options.length > 7 || options.some((o) => o.detail)) return openList({ title, options });
  ActionSheetIOS.showActionSheetWithOptions({
    title, options: [...options.map((o) => (o.selected ? `✓ ${o.title}` : o.title)), t('Abbrechen')], cancelButtonIndex: options.length,
  }, (i) => options[i]?.onPress());
}

/** Seiten haben den großen Namen links. */
const pageHeader = (colors, title, profile) => ({
  ...bar(colors), title: '',
  children: (
    <ScreenStackHeaderLeftView hidesSharedBackground>
      <PageTitle title={title} profile={profile} onPress={() => choose(profile.hint, profile.options)} />
    </ScreenStackHeaderLeftView>
  ),
});

/** Blätter haben einen schlichten Kopf, leicht durchscheinend, damit der Inhalt sichtbar darunter durchrollt. over = Titel über einer Karte: Schrift auf einer Kapsel in der Farbe des Designs, sonst ginge sie auf der Karte unter. */
const sheetHeader = (colors, title, dark, over) => ({
  ...bar(colors), ...(!over && { backgroundColor: `${colors.bar}80`, blurEffect: dark ? 'systemUltraThinMaterialDark' : 'systemUltraThinMaterialLight' }), title: over ? '' : title, titleColor: colors.ink,
  ...(over && {
    children: (
      <ScreenStackHeaderCenterView>
        <View style={[styles.over, { backgroundColor: dark ? '#1C1C1EE6' : '#FFFFFFE6' }]}><Text accessibilityRole="header" style={{ color: colors.ink, fontSize: 17, fontWeight: '600' }}>{title}</Text></View>
      </ScreenStackHeaderCenterView>
    ),
  }),
});

function Item({ id, colors, config, children, ...rest }) {
  return (
    <ScreenStackItem
      screenId={id} activityState={2} style={StyleSheet.absoluteFill} contentStyle={{ backgroundColor: colors.ground }}
      headerConfig={config} {...SOFT} {...rest}>
      {children}
    </ScreenStackItem>
  );
}

/** Blatt eine Ebene über den Seiten. Seine Farben sind etwas heller, dahinter bleibt der Hintergrund der Seite zu sehen. */
function Sheet({ id, title, over, onClose, action, content, band, signal }) {
  const { C, dark } = useTheme();
  return (
    <Item
      id={id} colors={C} stackPresentation="pageSheet" onDismissed={onClose} {...NONE}
      config={{
        ...sheetHeader(C, title, dark, over),
        headerLeftBarButtonItems: [{ type: 'button', icon: symbol('xmark'), accessibilityLabel: t('Schließen'), onPress: onClose }],
        headerRightBarButtonItems: action && [{
          type: 'button', icon: symbol(action.symbol), accessibilityLabel: action.label, onPress: action.onPress,
          ...(action.prominent ? { variant: 'prominent', tintColor: C.button } : null),
        }],
      }}>
      {content}
      {band && <SignalLine signal={signal} />}
      {/* Das Blatt verdeckt den Rahmen der App. Die Probe liegt darum über allem, Berührungen gehen hindurch. */}
      {band && signal?.preview && <FullWindowOverlay unstable_accessibilityContainerViewIsModal={false}><SignalFrame signal={signal} /></FullWindowOverlay>}
    </Item>
  );
}

/** Knopf mit Auswahl. Er zeigt, was gewählt ist, oder mit symbols nur ein rundes Symbol. */
function menuButton({ title, label, icon, hint, items }, symbols) {
  return {
    type: 'menu', accessibilityLabel: hint, ...(symbols ? { icon: symbol(icon), sharesBackground: false } : { title: `${label} ▾` }),
    menu: {
      title, singleSelection: true,
      items: items.map((x) => ({ type: 'action', title: x.title, state: x.selected ? 'on' : 'off', onPress: x.onPress })),
    },
  };
}

/**
 * pages = [{ key, title, menu, action, profile, content }], sheets = [{ key, title, onClose, action, content, band }], action darf fehlen, mit band läuft die Messanzeige auch im Blatt.
 * symbols = true zeigt die Auswahl oben nur als Symbol.
 * signal = { kind, ... } zeigt auf jeder Seite, dass gemessen wird, sonst null. onReady.current(key) wechselt die Seite vom Code aus, onSelect(key) meldet jeden Wechsel, onSettings das Zahnrad.
 */
export function Rahmen({ symbols, pages, sheets, signal, colors, onReady, onSelect, onSettings }) {
  // Der letzte Knopf steht ganz rechts
  const gear = { type: 'button', icon: symbol('gearshape'), accessibilityLabel: t('Einstellungen'), sharesBackground: false, onPress: onSettings };
  // iOS führt die Auswahl. provenance ist der letzte Stand, den iOS gemeldet hat.
  const provenance = useRef(0);
  const [request, setRequest] = useState({ selectedScreenKey: pages[0].key, baseProvenance: 0 });
  onReady.current = (key) => setRequest({ selectedScreenKey: key, baseProvenance: provenance.current });

  return (
    <View style={styles.fill}>
      <ScreenStack style={styles.fill}>
        <Item id="tabs" colors={colors} config={{ hidden: true }}>
          <Tabs.Host
            navStateRequest={request} nativeContainerStyle={{ backgroundColor: colors.ground }}
            ios={{ tabBarTintColor: colors.blue }}
            onTabSelected={(e) => {
              provenance.current = e.nativeEvent.provenance;
              onSelect(e.nativeEvent.selectedScreenKey);
            }}>
            {pages.map(({ key, title, menu, action, profile, content }) => (
              <Tabs.Screen
                key={key} screenKey={key} title={title} style={{ backgroundColor: colors.ground }}
                ios={{ icon: symbol(SYMBOLS[key][0]), selectedIcon: symbol(SYMBOLS[key][1]) }}>
                <ScreenStack style={styles.fill}>
                  <Item
                    id={key} colors={colors}
                    config={{ ...pageHeader(colors, title, profile), headerRightBarButtonItems: [menu && menuButton(menu, symbols), action && { type: 'button', icon: symbol(action.symbol), accessibilityLabel: action.label, sharesBackground: false, onPress: action.onPress }, gear].filter(Boolean) }}>
                    {content}
                    <Head />
                    <SignalLine signal={signal} />
                  </Item>
                </ScreenStack>
              </Tabs.Screen>
            ))}
          </Tabs.Host>
        </Item>
        {sheets.map((sheet) => <Layer.Provider key={sheet.key} value><Sheet {...sheet} id={sheet.key} signal={signal} /></Layer.Provider>)}
      </ScreenStack>
      <SignalFrame signal={signal} />
    </View>
  );
}

const styles = StyleSheet.create({
  fill: { flex: 1 },
  over: { borderRadius: 18, paddingHorizontal: 16, paddingVertical: 7 },
});
