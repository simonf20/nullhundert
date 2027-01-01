// Bedient die App im Simulator von selbst
import fs from 'fs';
let s = fs.readFileSync('App.js', 'utf8');
const put = (a, b) => { if (!s.includes(a)) throw new Error(a); s = s.replace(a, b); };
put('  const { main, splits } = settings;\n', `  const auto = useRef({});

  auto.current = { setDevice, setTeach, begin, setDraft, setSettings, setSearch, setConfig, setSetup, setOpened, setView, setTool, stop, setMap, setRuns, editCar: (car) => setForm(toForm(car)), setGuide, setSharing, setPaywall, setForm, setOptions, jump: (k) => jump.current?.(k) };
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
    step(14, (a) => { a.setGuide(false); look(a, { design: 'dark', language: 'de', cars: [car], car: 't1' }); a.jump('measure'); });
    const S = globalThis.LAUF;
    step(6, (a) => { a.setRuns(S.runs); a.setSettings((c) => ({ ...c, ...S.settings, design: 'dark', language: 'de' })); });
    step(6, (a) => { console.warn('BILD analyse'); a.jump('engine'); });
    for (let k = 0; k < 4; k++) for (const v of ['compare', 'tools', 'run']) step(4, (a) => a.setView(v));
    step(7, () => roll(700)); step(7, () => roll(1500)); step(2, () => roll(0));
    step(8, (a) => { a.setOpened(S.runs[0].time); }); step(7, () => rollSheet(600)); step(7, () => rollSheet(1200));
    step(9, () => globalThis.openMap?.()); step(5, (a) => a.setMap(null)); step(4, (a) => a.setOpened(null));
    step(8, (a) => a.setSetup(true)); step(4, () => rollSheet(700)); step(4, (a) => a.setConfig('looks'));  step(6, (a) => a.setConfig(null));
    step(7, (a) => a.editCar({ ...car, id: S.car })); step(7, () => rollSheet(3000)); step(6, (a) => a.setForm(null)); step(4, (a) => a.setSetup(false));
    step(8, (a) => { a.setSettings((c) => ({ ...c, design: 'light' })); a.jump('engine'); });
    for (const v of ['compare', 'tools', 'run']) step(5, (a) => a.setView(v));
    step(6, (a) => { a.setOpened(S.runs[0].time); }); step(8, () => rollSheet(600)); step(4, (a) => a.setOpened(null));
    step(6, (a) => { a.setSettings((c) => ({ ...c, switcher: 'blue' })); }); step(6, (a) => { a.setSettings((c) => ({ ...c, switcher: 'gray' })); });
    warm();
  }, [loaded]);
  const { main, splits } = settings;
`);
put('      onOn: (on) => {', '      onOn: globalThis.tryShift = (on) => {');
put("from './pro';", "from './pro';\nimport { setPlain } from './pro';");
put('  const openLoad = (r) =>', '  globalThis.newest = () => runs[0]?.time; globalThis.shareNow = (kind) => shareAs(runs[0], false, kind);\n  const openLoad = (r) =>');
put('shiftPreview < 4000', 'shiftPreview < 60000');
const L = JSON.parse(fs.readFileSync('../test/lauf.json', 'utf8')); const { runs: R, ...rest } = L;
s += `\nglobalThis.LAUF = ${JSON.stringify({ runs: R, settings: rest, car: L.car })};\n`;
fs.writeFileSync('App.js', s);
let m = fs.readFileSync('abspielen.js', 'utf8');
m = m.replace("  const { at } = usePlayer(player);\n  return (\n    <View style={styles.mini}>", "  const { at } = usePlayer(player);\n  globalThis.player = player; globalThis.openMap = onOpen;\n  return (\n    <View style={styles.mini}>").replace("  const [size, setSize] = useState(null);", "  globalThis.bigPlayer = player;\n  const [size, setSize] = useState(null);");
fs.writeFileSync('abspielen.js', m);
fs.writeFileSync('schalten.js', fs.readFileSync('schalten.js', 'utf8').replace('const SHOW = 2600', 'const SHOW = 60000').replace('part * 1.8', '0.75 + part * 0.6').replace('part > 0.55', 'part > 0.1'));
let q = fs.readFileSync('seiten.js', 'utf8');
const old = '<ScrollView ref={list} scrollEnabled={!held}';
if (!q.includes(old)) throw new Error(old);
fs.writeFileSync('anzeige.js', fs.readFileSync('anzeige.js', 'utf8').replace('ref={pager} horizontal pagingEnabled', 'ref={(r) => { pager.current = r; (globalThis.pagers ??= new Set()).add(r); if (r && fill) globalThis.pager = r; }} horizontal pagingEnabled'));
fs.writeFileSync('seiten.js', q.replace(old, '<ScrollView ref={(r) => { if (r && tab) { globalThis.roller = r; (globalThis.rollers ??= new Set()).add(r); } if (r && !tab) globalThis.sheet = r; if (list) list.current = r; }} scrollEnabled={!held}'));
fs.writeFileSync('willkommen.js', fs.readFileSync('willkommen.js', 'utf8').replace('ref={pager}', 'ref={(r) => { pager.current = r; globalThis.guide = r; }}'));
// Uhr-App mit ins Projekt, dort spielt sie Beispielwerte ab
const app = JSON.parse(fs.readFileSync('app.json', 'utf8'));
if (!app.expo.plugins.includes('@bacons/apple-targets')) app.expo.plugins.push('@bacons/apple-targets');
fs.writeFileSync('app.json', JSON.stringify(app));
let p = fs.readFileSync('targets/uhr/Phone.swift', 'utf8');
p = p.replace('    WCSession.default.activate()\n', `    WCSession.default.activate()
    let goals = ["0–50 km/h", "0–100 km/h", "80–120 km/h", "100–0 km/h"]
    let base: [String: Any] = ["unit": "s", "goals": goals, "goal": 1, "button": "Beenden", "on": true]
    let steps: [[String: Any]] = [
      ["mode": "off", "title": "Messung ist aus", "value": "4,03", "label": "Bisherige Bestzeit, 0–100", "on": false, "button": "Starten"],
      ["mode": "wait", "title": "Kurz stehen bleiben", "value": "4,03", "label": "Bisherige Bestzeit, 0–100", "detail": "Der Sensor stellt sich ein, Handy nicht bewegen", "speed": "0", "speedUnit": "km/h", "dots": "1,-1,0", "dotNames": "GPS,Kalib.,OBD"],
      ["mode": "ready", "title": "Bereit", "label": "Bisherige Bestzeit, 0–100", "detail": "Losfahren startet die Zeit", "speed": "0", "speedUnit": "km/h", "dots": "1,1,2", "dotNames": "GPS,Kalib.,OBD"],
      ["mode": "running", "title": "Messung läuft", "label": "Bisherige Bestzeit: 4,03 s", "speed": "74", "speedUnit": "km/h", "seconds": "2,4 s", "forces": "Längs 0,82 g, quer 0,04 g"],
      ["mode": "best", "title": "Neuer Bestwert", "value": "3,97", "label": "0–100 km/h", "detail": "0,06 s besser als bisher"],
      ["mode": "off", "title": "Messung ist aus", "value": "3,97", "label": "Bisherige Bestzeit, 0–100", "on": false, "button": "Starten", "hint": "Nullhundert auf dem iPhone öffnen"],
    ]
    Task { @MainActor in
      for step in steps { self.take(base.merging(step) { $1 }); try? await Task.sleep(for: .seconds(8)) }
    }
`);
fs.writeFileSync('targets/uhr/Phone.swift', p);

let x = fs.readFileSync('export.js', 'utf8'); const y = '  if (message) await Share.share'; if (!x.includes(y)) throw new Error(y);
fs.writeFileSync('export.js', x.replace(y, '  if (globalThis.quiet) return;\n' + y));
