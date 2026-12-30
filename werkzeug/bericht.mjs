// Die Vorlage zum Teilen liegt einmal bei Android. Für das iPhone wird daraus eine JS-Datei: node werkzeug/bericht.mjs
import { readFileSync, writeFileSync } from 'node:fs';

const root = new URL('..', import.meta.url);
const page = readFileSync(new URL('android/app/src/main/assets/bericht.html', root), 'utf8');
writeFileSync(new URL('ios/berichtseite.js', root), `// Aus android/app/src/main/assets/bericht.html erzeugt, siehe werkzeug/bericht.mjs. Nicht von Hand ändern.\nexport default ${JSON.stringify(page)};\n`);
