// Rohdaten je Lauf ablegen, Dateien teilen und einlesen.
import { Directory, File, Paths } from 'expo-file-system';
import { getDocumentAsync } from 'expo-document-picker';
import * as Sharing from 'expo-sharing';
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
};

/** content ist der Inhalt der Datei, kind = csv oder gpx. */
async function share(name, kind, content) {
  const target = new File(Paths.cache, name.replace(/\.csv$/, `.${kind}`));
  await target.write(content);
  await Sharing.shareAsync(target.uri, KINDS[kind]);
}

export function shareDrive(drive, points, kind, name) {
  const file = fileName(drive).replace('nullhundert_', 'nullhundert_fahrt_');
  return share(file, kind, kind === 'gpx' ? driveGpx(drive, points, name) : driveCsv(drive, points));
}

export async function shareRun(run, kind, name) {
  if (kind === 'gpx') return share(fileName(run), kind, runGpx(run, name));
  const raw = rawFile(run);
  const values = raw.exists ? await raw.text() : curveCsv(run);
  return share(fileName(run), kind, `${runLine(run)}\n${values}`);
}

/** Lässt eine Datei auswählen. Liefert ihren Inhalt, null bei Abbruch. */
export async function pickFile() {
  const answer = await getDocumentAsync({ type: ['text/*', 'application/gpx+xml', 'application/xml', 'application/octet-stream', 'com.topografix.gpx'], copyToCacheDirectory: true });
  if (answer.canceled) return null;
  const file = new File(answer.assets[0].uri);
  if (file.size > 60e6) throw new Error('> 60 MB');
  return file.text();
}
