// Bedient die App im Simulator von selbst
import fs from 'fs';
let s = fs.readFileSync('App.js', 'utf8');
const put = (a, b) => { if (!s.includes(a)) throw new Error(a); s = s.replace(a, b); };
put('  const { main, splits } = settings;\n', `  const auto = useRef({});
  auto.current = { begin, setSettings, setSetup, setOpened, setTools, setTool, setGuide, jump: (k) => jump.current?.(k) };
  useEffect(() => {
    if (!loaded) return;
    const at = (s, f) => setTimeout(() => f(auto.current), s * 1000);
    const roll = (y) => globalThis.roller?.scrollTo({ y, animated: true });
    const rollSheet = (y) => globalThis.sheet?.scrollTo({ y, animated: true });
    const look = (a, x) => a.setSettings((s) => ({ ...s, ...x }));
    at(60, (a) => { a.setGuide(false); look(a, { design: 'dark' }); });
    at(62, (a) => a.begin('launch'));
    at(330, () => { globalThis.showWidget = true; });
    at(332, (a) => { a.jump('measure'); look(a, { design: 'dark', swapped: true }); });
    at(345, () => { globalThis.showWidget = false; });
    at(347, (a) => { a.jump('engine'); });
    at(360, () => roll(420));
    at(375, (a) => look(a, { design: 'light' }));
    at(390, (a) => a.jump('measure'));
    at(405, (a) => look(a, { swapped: false }));
    at(420, (a) => a.jump('engine'));
    at(435, (a) => { look(a, { design: 'dark' }); });
    at(450, (a) => a.jump('speed'));
    at(465, (a) => a.jump('measure'));
    at(480, (a) => a.jump('runs'));
    at(495, (a) => a.setOpened(now.current.runs[0]?.time));
    at(510, () => rollSheet(330));
    at(525, () => rollSheet(1000));
    at(540, (a) => a.setOpened(null));
    at(545, (a) => a.setSetup(true));
    at(560, () => rollSheet(700));
    at(575, () => rollSheet(1500));
  }, [loaded]);
  const { main, splits } = settings;
`);
fs.writeFileSync('App.js', s);
let q = fs.readFileSync('seiten.js', 'utf8');
const old = '<ScrollView scrollEnabled={!held}';
if (!q.includes(old)) throw new Error(old);
// Das zweite Widget zum Ansehen auf der Seite „Messen“
fs.writeFileSync('zeitenbild.js', fs.readFileSync('zeiten.js', 'utf8').replace("  'widget';\n", '').replace(/import \{ createWidget \}.*\n/, '').replace(/export default createWidget.*/, 'export default Zeiten;'));
q = `import { Host as WidgetHost } from '@expo/ui/swift-ui';\nimport Zeiten from './zeitenbild';\nimport { lastTimes as widgetTimes } from './laeufe';\n` + q;
const page = '      <Page tab bottom={90}>\n        <StateCard {...mainCard';
if (!q.includes(page)) throw new Error(page);
q = q.replace(page, `      <Page tab bottom={90}>
        {globalThis.showWidget && [['systemSmall', 158], ['systemMedium', 338]].map(([family, width]) => (
          <View key={family} style={{ width, height: 158, borderRadius: 22, padding: 16, backgroundColor: '#1C1C1E' }}>
            <WidgetHost style={{ flex: 1 }}>{Zeiten(widgetTimes(all, cfg), { widgetFamily: family })}</WidgetHost>
          </View>
        ))}
        <StateCard {...mainCard`);
fs.writeFileSync('seiten.js', q.replace(old, '<ScrollView ref={(r) => { if (r && extra) globalThis.roller = r; if (r && !tab) globalThis.sheet = r; }} scrollEnabled={!held}'));
// Uhr-App mit ins Projekt, dort spielt sie Beispielwerte ab
const app = JSON.parse(fs.readFileSync('app.json', 'utf8'));
app.expo.plugins.push('@bacons/apple-targets');
fs.writeFileSync('app.json', JSON.stringify(app));
let p = fs.readFileSync('targets/uhr/Phone.swift', 'utf8');
p = p.replace('    WCSession.default.activate()\n', `    WCSession.default.activate()
    let goals = ["0–50 km/h", "0–100 km/h", "80–120 km/h", "100–0 km/h"]
    let base: [String: Any] = ["unit": "s", "goals": goals, "goal": 1, "button": "Beenden", "on": true]
    let steps: [[String: Any]] = [
      ["mode": "off", "title": "Messung ist aus", "value": "4,03", "label": "Bisherige Bestzeit, 0–100", "on": false, "button": "Starten"],
      ["mode": "wait", "title": "Kurz stehen bleiben", "value": "4,03", "label": "Bisherige Bestzeit, 0–100", "detail": "Der Sensor stellt sich ein, Handy nicht bewegen", "speed": "0", "speedUnit": "km/h"],
      ["mode": "running", "title": "Messung läuft", "label": "Bisherige Bestzeit: 4,03 s", "speed": "74", "speedUnit": "km/h", "seconds": "2,4 s", "forces": "Längs 0,82 g, quer 0,04 g"],
      ["mode": "best", "title": "Neuer Bestwert", "value": "3,97", "label": "0–100 km/h", "detail": "0,06 s besser als bisher"],
      ["mode": "off", "title": "Messung ist aus", "value": "3,97", "label": "Bisherige Bestzeit, 0–100", "on": false, "button": "Starten", "hint": "Nullhundert auf dem iPhone öffnen"],
    ]
    Task { @MainActor in
      for step in steps { self.take(base.merging(step) { $1 }); try? await Task.sleep(for: .seconds(8)) }
    }
`);
fs.writeFileSync('targets/uhr/Phone.swift', p);
