// Bedient die App im Simulator von selbst
import fs from 'fs';
let s = fs.readFileSync('App.js', 'utf8');
const put = (a, b) => { if (!s.includes(a)) throw new Error(a); s = s.replace(a, b); };
put('  const { main, splits } = settings;\n', `  const auto = useRef({});
  auto.current = { begin, setSetup, setOpened, setTools, setTool, setGuide, jump: (k) => jump.current?.(k) };
  useEffect(() => {
    if (!loaded) return;
    const at = (s, f) => setTimeout(() => f(auto.current), s * 1000);
    const roll = (y) => globalThis.roller?.scrollTo({ y, animated: true });
    const rollSheet = (y) => globalThis.sheet?.scrollTo({ y, animated: true });
    at(60, (a) => a.setGuide(false));
    at(62, (a) => a.begin('launch'));
    at(340, (a) => a.jump('engine'));
    at(360, () => roll(420));
    at(380, (a) => a.setTools(true));
    at(395, (a) => { a.setTools(false); a.jump('speed'); });
    at(410, (a) => { a.jump('measure'); a.begin('launch'); });
    at(425, (a) => a.jump('runs'));
    at(440, (a) => a.setOpened(now.current.runs[0]?.time));
    at(455, () => rollSheet(260));
    at(470, () => rollSheet(900));
    at(485, (a) => a.setOpened(null));
    at(490, (a) => a.setSetup(true));
    at(505, () => rollSheet(700));
    at(520, () => rollSheet(1500));
    at(535, (a) => a.setSetup(false));
    at(540, (a) => a.jump('engine'));
  }, [loaded]);
  const { main, splits } = settings;
`);
fs.writeFileSync('App.js', s);
let q = fs.readFileSync('seiten.js', 'utf8');
const old = '<ScrollView scrollEnabled={!held}';
if (!q.includes(old)) throw new Error(old);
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
      ["mode": "ready", "title": "Bereit", "value": "4,03", "label": "Bisherige Bestzeit, 0–100"],
      ["mode": "running", "title": "Messung läuft", "label": "Bisherige Bestzeit: 4,03 s", "speed": "74", "seconds": "2,4 s"],
      ["mode": "best", "title": "Neuer Bestwert", "value": "3,97", "label": "0–100 km/h"],
      ["mode": "off", "title": "Messung ist aus", "value": "3,97", "label": "Bisherige Bestzeit, 0–100", "on": false, "button": "Starten", "hint": "Nullhundert auf dem iPhone öffnen"],
    ]
    Task { @MainActor in
      for step in steps { self.take(base.merging(step) { $1 }); try? await Task.sleep(for: .seconds(8)) }
    }
`);
fs.writeFileSync('targets/uhr/Phone.swift', p);
