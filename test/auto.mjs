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
