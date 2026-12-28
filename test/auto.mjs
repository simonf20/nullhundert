// Bedient die App im Simulator von selbst
import fs from 'fs';
let s = fs.readFileSync('App.js', 'utf8');
const put = (a, b) => { if (!s.includes(a)) throw new Error(a); s = s.replace(a, b); };
put('  const { main, splits } = settings;\n', `  const auto = useRef({});
  auto.current = { begin, setDeviceSheet, setOpened, setOpenedDrive, jump: (k) => jump.current?.(k) };
  useEffect(() => {
    if (!loaded) return;
    const at = (s, f) => setTimeout(() => f(auto.current), s * 1000);
    at(6, (a) => a.begin('launch'));
    at(22, (a) => a.jump('speed'));
    at(38, (a) => a.jump('settings'));
    at(48, (a) => a.setDeviceSheet('values'));
    at(58, (a) => a.setDeviceSheet('search'));
    at(68, (a) => a.setDeviceSheet(null));
    at(70, (a) => a.jump('runs'));
    at(78, (a) => a.setOpened(now.current.runs[0]?.time));
    at(90, (a) => a.setOpened(null));
    at(92, (a) => a.setOpenedDrive(now.current.settings.drives[0]?.time));
  }, [loaded]);
  const { main, splits } = settings;
`);
fs.writeFileSync('App.js', s);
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
