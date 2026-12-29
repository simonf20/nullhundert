// Bedient die App im Simulator von selbst
import fs from 'fs';
let s = fs.readFileSync('App.js', 'utf8');
const put = (a, b) => { if (!s.includes(a)) throw new Error(a); s = s.replace(a, b); };
put('  const { main, splits } = settings;\n', `  const auto = useRef({});
  auto.current = { begin, setDraft, setSettings, setSearch, setConfig, setSetup, setOpened, setTools, setTool, setGuide, jump: (k) => jump.current?.(k) };
  useEffect(() => {
    if (!loaded) return;
    // Erst wenn der Simulator flüssig läuft, dann ein Schritt nach dem anderen
    const steps = []; const step = (wait, f) => steps.push([wait, f]); let good = 0;
    const warm = () => { const from = Date.now(); setTimeout(() => { good = Date.now() - from < 1300 ? good + 1 : 0; good > 9 ? next() : warm(); }, 1000); };
    const next = () => { const one = steps.shift(); if (!one) return; one[1](auto.current); setTimeout(next, one[0] * 1000); };
    const roll = (y) => globalThis.roller?.scrollTo({ y, animated: true });
    const rollSheet = (y) => globalThis.sheet?.scrollTo({ y, animated: true });
    const look = (a, x) => a.setSettings((s) => ({ ...s, ...x }));
    const goal = (a, key) => a.setSettings((s) => ({ ...s, main: s.splits.find((x) => x.key.startsWith(key)) }));
    step(13, (a) => { a.setGuide(false); look(a, { design: 'dark', language: 'de' }); a.jump('measure'); });
    step(75, (a) => { goal(a, 'm402'); a.begin('racebox'); });
    step(13, () => globalThis.roller?.scrollTo({ y: 330, animated: true }));
    step(13, (a) => { a.jump('runs'); });
    step(13, (a) => a.setOpened(now.current.runs[0]?.time));
    step(13, () => rollSheet(700));
    step(3, (a) => a.setOpened(null));
    step(13, (a) => { a.jump('engine'); });
    step(13, (a) => a.setTools(true));
    step(5, (a) => a.setTools(false));
    step(13, (a) => { a.setSetup(true); a.setConfig('goal'); });
    step(13, (a) => a.setDraft({ kind: 'way', from: '', to: '', meters: '0,3', unit: 'mi', error: false }));
    step(5, (a) => a.setDraft(null));
    step(5, (a) => a.setConfig(null));
    step(13, (a) => a.setConfig('look'));
    step(13, (a) => look(a, { ground: 'gray', symbols: true }));
    step(13, () => rollSheet(400));
    step(5, (a) => { a.setConfig(null); a.setSetup(false); });
    step(13, (a) => { goal(a, '0-100'); a.jump('measure'); });
    step(45, (a) => a.begin('launch'));
    step(13, (a) => a.jump('runs'));
    step(13, (a) => a.jump('engine'));
    step(13, (a) => { look(a, { design: 'light', ground: '', symbols: false }); a.jump('measure'); });
    step(13, (a) => a.jump('runs'));
    step(13, (a) => a.jump('engine'));
    step(13, (a) => a.setSetup(true));
    step(5, (a) => a.setSetup(false));
    step(13, (a) => a.setOpened(now.current.runs[0]?.time));
    step(5, (a) => a.setOpened(null));
    step(13, (a) => { look(a, { swapped: true }); a.jump('measure'); });
    step(3, (a) => look(a, { swapped: false }));
    step(13, (a) => { look(a, { ground: 'gray' }); a.jump('measure'); });
    step(13, (a) => { a.jump('speed'); });
    warm();
  }, [loaded]);
  const { main, splits } = settings;
`);
fs.writeFileSync('App.js', s);
let q = fs.readFileSync('seiten.js', 'utf8');
const old = '<ScrollView scrollEnabled={!held}';
if (!q.includes(old)) throw new Error(old);
fs.writeFileSync('anzeige.js', fs.readFileSync('anzeige.js', 'utf8').replace('ref={pager} horizontal pagingEnabled', 'ref={(r) => { pager.current = r; (globalThis.pagers ??= new Set()).add(r); if (r && fill) globalThis.pager = r; }} horizontal pagingEnabled'));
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
fs.writeFileSync('seiten.js', q.replace(old, '<ScrollView ref={(r) => { if (r && tab) globalThis.roller = r; if (r && !tab) globalThis.sheet = r; }} scrollEnabled={!held}'));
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
