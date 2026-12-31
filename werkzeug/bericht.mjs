// Die Vorlage zum Teilen liegt einmal bei Android. Für das iPhone wird daraus eine JS-Datei, für geteilte Links die Seite fahrt.html: node werkzeug/bericht.mjs
// woerter.txt macht die Links kurz. Eine Änderung daran macht schon geteilte Links unlesbar, dann braucht linkOf eine neue Nummer.
import { readFileSync, writeFileSync } from 'node:fs';

const root = new URL('..', import.meta.url);
const page = readFileSync(new URL('android/app/src/main/assets/bericht.html', root), 'utf8');
const words = readFileSync(new URL('android/app/src/main/assets/woerter.txt', root), 'utf8');
const js = JSON.stringify(words).replace(/</g, '\\u003c');
writeFileSync(new URL('ios/woerter.js', root), `// Aus android/app/src/main/assets/woerter.txt erzeugt, siehe werkzeug/bericht.mjs. Nicht von Hand ändern.\nexport default ${js};\n`);
writeFileSync(new URL('ios/berichtseite.js', root), `// Aus android/app/src/main/assets/bericht.html erzeugt, siehe werkzeug/bericht.mjs. Nicht von Hand ändern.\nexport default ${JSON.stringify(page)};\n`);
writeFileSync(new URL('seite/fahrt.html', root), page.replace('__SPRACHE__', 'de').replace('"__DATEN__"', '0').replace('"__WOERTER__"', () => js).replace('<title>', '<meta name="robots" content="noindex">\n<meta property="og:title" content="Nullhundert Fahrtbericht">\n<meta property="og:description" content="Interaktiver Bericht einer Messfahrt">\n<title>'));
