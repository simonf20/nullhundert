// Browser-Vorschau: Das Foto bleibt als Adresse im Speicher. Auf dem iPhone gilt bilder.ios.js.
import { launchImageLibraryAsync } from 'expo-image-picker';

export const photoUri = (name) => name;
export async function pickPhoto() {
  const answer = await launchImageLibraryAsync({ mediaTypes: ['images'], quality: 0.5 });
  return answer.canceled ? null : answer.assets[0].uri;
}
export const keepPhoto = async (uri) => uri;
export const dropPhoto = () => {};
