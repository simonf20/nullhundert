// Rohdaten je Lauf ablegen und als CSV teilen.
import { Directory, File, Paths } from 'expo-file-system';
import * as Sharing from 'expo-sharing';
import { curveCsv, fileName, rawCsv } from './laeufe';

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

/** Teilt eine Fahrt mit genauem Weg. */
export async function shareDrive(drive, csv) {
  const target = new File(Paths.cache, fileName(drive).replace('nullhundert_', 'nullhundert_fahrt_'));
  await target.write(csv);
  await Sharing.shareAsync(target.uri, { mimeType: 'text/csv', UTI: 'public.comma-separated-values-text' });
}

export async function shareRun(run) {
  const raw = rawFile(run);
  const target = new File(Paths.cache, fileName(run));
  await target.write(raw.exists ? await raw.text() : curveCsv(run));
  await Sharing.shareAsync(target.uri, { mimeType: 'text/csv', UTI: 'public.comma-separated-values-text' });
}
