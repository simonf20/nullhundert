// Bedient die App im Simulator von selbst
import fs from 'fs';
let s = fs.readFileSync('App.js', 'utf8');
const put = (a, b) => { if (!s.includes(a)) throw new Error(a); s = s.replace(a, b); };
put('  const { main, splits } = settings;\n', `  const auto = useRef({});

  auto.current = { begin, setDraft, setSettings, setSearch, setConfig, setSetup, setOpened, setView, setTool, stop, setMap, setRuns, editCar: (car) => setForm(toForm(car)), setGuide, jump: (k) => jump.current?.(k) };
  useEffect(() => {
    if (!loaded) return;
    // Erst wenn der Simulator flüssig läuft, dann ein Schritt nach dem anderen
    const steps = []; const step = (wait, f) => steps.push([wait, f]); let good = 0;
    const warm = () => { const from = Date.now(); setTimeout(() => { good = Date.now() - from < 1300 ? good + 1 : 0; good > 9 ? next() : warm(); }, 1000); };
    const next = () => { const one = steps.shift(); if (!one) return; one[1](auto.current); setTimeout(next, one[0] * 1000); };
    const roll = (y) => globalThis.rollers?.forEach((r) => r?.scrollTo?.({ y, animated: true }));
    const rollSheet = (y) => globalThis.sheet?.scrollTo({ y, animated: true });
    const look = (a, x) => a.setSettings((s) => ({ ...s, ...x }));
    const goal = (a, key) => a.setSettings((s) => ({ ...s, main: s.splits.find((x) => x.key.startsWith(key)) }));
    const car = { id: 't1', make: 'Audi', model: 'RS 3', year: 2025, ccm: 2480, fuel: 'B', kw: 294, nm: 500, rpm: 5600, kg: 1650, width: 185, height: 144, area: null, cw: 0.35, zero: 3.8, drive: 'A', tyre: '265/30 R19', mod: null };
    step(13, (a) => { a.setGuide(false); look(a, { design: 'dark', language: 'de', tight: false, cars: [car], car: 't1' }); a.jump('measure'); });
    step(32, (a) => a.begin('launch'));
    step(3, (a) => { look(a, { spot: { time: 1, lat: 48.7118 + 0.0016, lon: 11.5165 + 0.0063, course: 69, rolling: true } }); a.stop(); });
    step(30, (a) => a.begin('rolling'));
    step(12, (a) => { a.stop(); look(a, { spot: null, design: 'light' }); a.jump('engine'); });
    step(12, () => roll(560));
    step(12, () => roll(1100));
    step(12, () => { globalThis.pagers?.forEach((r) => r?.scrollTo?.({ x: 362, animated: true })); });
    step(12, () => roll(1600));
    step(12, (a) => { roll(0); a.setView('compare'); });
    step(12, () => roll(520));
    step(12, () => roll(1150));
    step(12, () => roll(1800));
    step(12, () => roll(2500));
    step(14, (a) => a.setOpened(globalThis.newest?.()));
    step(12, () => { rollSheet(330); globalThis.player?.seek(150); });
    step(12, () => rollSheet(900));
    step(12, () => rollSheet(1300));
    step(14, () => { globalThis.openMap?.(); });
    step(12, (a) => { a.setMap(null); a.setOpened(null); a.setView('run'); look(a, { fuel: 'E', cars: [{ ...car, fuel: 'E', kg: 2050, drive: 'A', ccm: null }], obdValues: ['rpm', 'boost'] }); a.setRuns((all) => all.map((r) => ({ ...r, obd: undefined }))); });
    step(12, () => roll(200));
    step(12, (a) => { a.jump('speed'); });
    step(12, (a) => { a.jump('measure'); a.setSetup(true); a.setConfig('measured'); });
    step(12, (a) => { a.setConfig('values'); });
    step(12, (a) => { a.setConfig('look'); });
    step(12, (a) => { a.setConfig(null); a.editCar({ ...car }); });
    step(12, () => rollSheet(420));
    warm();
  }, [loaded]);
  const { main, splits } = settings;
`);
put('      onOn: (on) => {', '      onOn: globalThis.tryShift = (on) => {');
put('  const openLoad = (r) =>', '  globalThis.newest = () => runs[0]?.time;\n  const openLoad = (r) =>');
put('shiftPreview < 4000', 'shiftPreview < 60000');
fs.writeFileSync('App.js', s);
let m = fs.readFileSync('abspielen.js', 'utf8');
m = m.replace("  const { at } = usePlayer(player);\n  return (\n    <View style={styles.mini}>", "  const { at } = usePlayer(player);\n  globalThis.player = player; globalThis.openMap = onOpen;\n  return (\n    <View style={styles.mini}>").replace("  const [size, setSize] = useState(null);", "  globalThis.bigPlayer = player;\n  const [size, setSize] = useState(null);");
fs.writeFileSync('abspielen.js', m);
fs.writeFileSync('schalten.js', fs.readFileSync('schalten.js', 'utf8').replace('const SHOW = 2600', 'const SHOW = 60000').replace('part * 1.8', '0.75 + part * 0.6').replace('part > 0.55', 'part > 0.1'));
let q = fs.readFileSync('seiten.js', 'utf8');
const old = '<ScrollView scrollEnabled={!held}';
if (!q.includes(old)) throw new Error(old);
fs.writeFileSync('anzeige.js', fs.readFileSync('anzeige.js', 'utf8').replace('ref={pager} horizontal pagingEnabled', 'ref={(r) => { pager.current = r; (globalThis.pagers ??= new Set()).add(r); if (r && fill) globalThis.pager = r; }} horizontal pagingEnabled'));
// Das zweite Widget zum Ansehen auf der Seite „Messen“
fs.writeFileSync('zeitenbild.js', fs.readFileSync('zeiten.js', 'utf8').replace("  'widget';\n", '').replace(/import \{ createWidget \}.*\n/, '').replace(/export default createWidget.*/, 'export default Zeiten;'));
q = `import { Host as WidgetHost } from '@expo/ui/swift-ui';\nimport Zeiten from './zeitenbild';\nimport { lastTimes as widgetTimes } from './laeufe';\n` + q;
const page = '      <Page tab bottom={90}>\n        <SourceBar';
if (!q.includes(page)) throw new Error(page);
q = q.replace(page, `      <Page tab bottom={90}>
        {globalThis.showWidget && [['systemSmall', 158], ['systemMedium', 338]].map(([family, width]) => (
          <View key={family} style={{ width, height: 158, borderRadius: 22, padding: 16, backgroundColor: '#1C1C1E' }}>
            <WidgetHost style={{ flex: 1 }}>{Zeiten(widgetTimes(all, cfg), { widgetFamily: family })}</WidgetHost>
          </View>
        ))}
        <SourceBar`);
fs.writeFileSync('seiten.js', q.replace(old, '<ScrollView ref={(r) => { if (r && tab) { globalThis.roller = r; (globalThis.rollers ??= new Set()).add(r); } if (r && !tab) globalThis.sheet = r; }} scrollEnabled={!held}'));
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
