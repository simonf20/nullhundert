// Die Vorlage zum Teilen liegt einmal bei Android. Für das iPhone wird daraus eine JS-Datei, für geteilte Links die Seite fahrt.html: node werkzeug/bericht.mjs
import { readFileSync, writeFileSync } from 'node:fs';

const root = new URL('..', import.meta.url);
const page = readFileSync(new URL('android/app/src/main/assets/bericht.html', root), 'utf8');
writeFileSync(new URL('ios/berichtseite.js', root), `// Aus android/app/src/main/assets/bericht.html erzeugt, siehe werkzeug/bericht.mjs. Nicht von Hand ändern.\nexport default ${JSON.stringify(page)};\n`);
writeFileSync(new URL('seite/fahrt.html', root), page.replace('__SPRACHE__', 'de').replace('"__DATEN__"', '0').replace('<title>', '<meta name="robots" content="noindex">\n<title>'));
