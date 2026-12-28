// Gefahrene Strecke auf Apple Karten
import { AppleMaps } from 'expo-maps';
import { View, useWindowDimensions } from 'react-native';
import { cameraFor } from './verlauf';

/** track = [[t, Breite, Länge]]. Ohne interactive ist die Karte nur ein Bild und stört beim Scrollen nicht. */
export function TrackMap({ track, height, interactive = false }) {
  const { width, height: screen } = useWindowDimensions();
  const at = ([, latitude, longitude]) => ({ latitude, longitude });
  const camera = cameraFor(track, width - 32, height ?? screen * 0.7);
  return (
    <View style={interactive ? { flex: 1 } : { height }} pointerEvents={interactive ? 'auto' : 'none'}>
      <AppleMaps.View
        style={{ flex: 1 }}
        cameraPosition={{ coordinates: { latitude: camera.lat, longitude: camera.lon }, zoom: camera.zoom }}
        polylines={[{ id: 'weg', coordinates: track.map(at), color: '#0060DF', width: 6 }]}
        markers={[
          { id: 'start', coordinates: at(track[0]), tintColor: '#1B7A35', systemImage: 'flag.fill' },
          { id: 'ziel', coordinates: at(track[track.length - 1]), tintColor: '#C4281C', systemImage: 'flag.checkered' },
        ]}
        properties={{ mapType: AppleMaps.MapType.HYBRID, selectionEnabled: false }}
        uiSettings={{ compassEnabled: interactive, myLocationButtonEnabled: false, scaleBarEnabled: interactive, togglePitchEnabled: false }} />
    </View>
  );
}
