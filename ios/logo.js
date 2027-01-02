// Kleines App-Symbol für die Live-Aktivität, dunkel oder hell. Sie liest Bilder nur aus dem gemeinsamen Ordner von App und Widget.
// Welche Symbole in CarPlay eingestellt sind, verrät iOS einer Live-Aktivität nicht, darum wählt man es in den Einstellungen.
import { Directory, File } from 'expo-file-system';
import { widgetsDirectory } from 'expo-widgets';
import { LOGOS } from './logobild';

const uris = {}; // je Aussehen, null, wenn es sich nicht ablegen lässt

export function logoUri(look) {
  if (uris[look] !== undefined) return uris[look];
  try {
    const folder = new Directory(widgetsDirectory);
    if (!folder.exists) folder.create({ intermediates: true, idempotent: true });
    const file = new File(folder, `logo-${look}.png`);
    file.write(Uint8Array.from(atob(LOGOS[look]), (c) => c.charCodeAt(0)));
    uris[look] = file.uri;
  } catch (e) {
    console.warn('App-Symbol nicht abgelegt', e);
    uris[look] = null;
  }
  return uris[look];
}
