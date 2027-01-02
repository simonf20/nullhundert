// Rohdaten je Lauf ablegen, Dateien teilen und einlesen.
import { Directory, File, Paths } from 'expo-file-system';
import { getDocumentAsync } from 'expo-document-picker';
import * as Sharing from 'expo-sharing';
import { Share } from 'react-native';
import { pageOf } from './bericht';
import { curveCsv, fileName, rawCsv } from './laeufe';
import { driveCsv, driveGpx, runGpx, runLine } from './tausch';

const rawFile = (run) => new File(Paths.document, 'raw', `${run.time}.csv`);

export async function saveRaw(run, recording) {
  new Directory(Paths.document, 'raw').create({ intermediates: true, idempotent: true });
  await rawFile(run).write(rawCsv(run, recording));
}

export function removeRaw(run) {
  try {
    const file = rawFile(run);
    if (file.exists) file.delete();
  } catch (e) {
    console.warn('Rohdaten nicht gelöscht', e);
  }
}

const KINDS = {
  csv: { mimeType: 'text/csv', UTI: 'public.comma-separated-values-text' },
  gpx: { mimeType: 'application/gpx+xml', UTI: 'com.topografix.gpx' },
  html: { mimeType: 'text/html', UTI: 'public.html' },
  pdf: { mimeType: 'application/pdf', UTI: 'com.adobe.pdf' },
};

/** content ist der Inhalt der Datei, message ein Text, der mitgeht. Beim PDF ist content die Seite, aus der es entsteht. */
async function share(name, kind, content, message) {
  const target = new File(Paths.cache, name.replace(/\.csv$/, `.${kind}`));
  if (kind === 'pdf') {
    const edge = 36;
    const { uri } = await require('expo-print').printToFileAsync({ html: content, width: 595, height: 842, margins: { top: edge, bottom: edge, left: edge, right: edge } });
    if (target.exists) target.delete();
    await new File(uri).move(target);
  } else await target.write(content);
  if (message) await Share.share({ url: target.uri, message });
  else await Sharing.shareAsync(target.uri, KINDS[kind]);
}

/** kind = csv, gpx, html oder pdf. report() liefert den Inhalt für die beiden Dokumente, siehe bericht.js */
export async function shareDrive(drive, points, kind, { name, message, report }) {
  const file = fileName(drive).replace('nullhundert_', 'nullhundert_fahrt_');
  if (kind === 'html' || kind === 'pdf') return share(file, kind, pageOf(report(), kind === 'pdf'));
  return share(file, kind, kind === 'gpx' ? driveGpx(drive, points, name) : driveCsv(drive, points), message);
}

export async function shareRun(run, kind, { name, message, report }) {
  if (kind === 'html' || kind === 'pdf') return share(fileName(run), kind, pageOf(report(), kind === 'pdf'));
  if (kind === 'gpx') return share(fileName(run), kind, runGpx(run, name));
  const raw = rawFile(run);
  const values = raw.exists ? await raw.text() : curveCsv(run);
  return share(fileName(run), kind, `${runLine(run)}\n${values}`, message);
}

/** Bericht zu zwei Fahrten, kind = html oder pdf */
export const sharePair = (first, kind, report) => share(fileName(first).replace('nullhundert_', 'nullhundert_vergleich_'), kind, pageOf(report, kind === 'pdf'));

/** Lässt eine Datei auswählen. Liefert ihren Inhalt, null bei Abbruch. */
export async function pickFile() {
  const answer = await getDocumentAsync({ type: ['text/*', 'application/gpx+xml', 'application/xml', 'application/octet-stream', 'com.topografix.gpx'], copyToCacheDirectory: true });
  if (answer.canceled) return null;
  const file = new File(answer.assets[0].uri);
  if (file.size > 60e6) throw new Error('> 60 MB');
  return file.text();
}
