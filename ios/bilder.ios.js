// Eigene Fotos als Profilbild. Gespeichert wird nur der Dateiname, weil sich der Ordner der App bei Updates ändert.
import { Directory, File, Paths } from 'expo-file-system';
import { launchImageLibraryAsync } from 'expo-image-picker';

const folder = () => new Directory(Paths.document, 'profile');
export const photoUri = (name) => new File(folder(), name).uri;

/** Öffnet die Fotos von iOS mit quadratischem Ausschnitt. Dafür braucht die App keinen Zugriff auf alle Fotos. */
export async function pickPhoto() {
  const answer = await launchImageLibraryAsync({ mediaTypes: ['images'], allowsEditing: true, aspect: [1, 1], quality: 0.5 });
  return answer.canceled ? null : answer.assets[0].uri;
}

export async function keepPhoto(uri, id) {
  folder().create({ intermediates: true, idempotent: true });
  const name = `${id}-${Date.now()}.jpg`;
  await new File(uri).copy(new File(folder(), name));
  return name;
}

export function dropPhoto(name) {
  try {
    const file = new File(folder(), name);
    if (file.exists) file.delete();
  } catch (e) {
    console.warn('Foto nicht gelöscht', e);
  }
}
