// Gefahrene Strecke auf Apple Karten
import { AppleMaps } from 'expo-maps';
import { useMemo } from 'react';
import { View, useWindowDimensions } from 'react-native';
import { cameraFor } from './verlauf';

const LOOK = { mapType: AppleMaps.MapType.HYBRID, selectionEnabled: false };

/** car = [Breite, Länge] zeigt dort ein Auto. room = Platz für die ganze Strecke in Punkten, wenn sie sich bewegen lässt. track = [[t, Breite, Länge]]. Ohne interactive ist die Karte nur ein Bild und stört beim Scrollen nicht. */
export function TrackMap({ track, height, interactive = false, car, room }) {
  const { width, height: screen } = useWindowDimensions();
  // Nur das Auto bewegt sich, alles andere bleibt dasselbe Objekt. Sonst zeichnet die Karte jedes Mal alles neu.
  const fixed = useMemo(() => {
    const at = ([, latitude, longitude]) => ({ latitude, longitude });
    const camera = cameraFor(track, width - 32, height ?? room ?? screen * 0.7);
    return {
      camera: { coordinates: { latitude: camera.lat, longitude: camera.lon }, zoom: camera.zoom },
      lines: [{ id: 'weg', coordinates: track.map(at), color: '#0060DF', width: 6 }],
      flags: [
        { id: 'start', coordinates: at(track[0]), tintColor: '#1B7A35', systemImage: 'flag.fill' },
        { id: 'ziel', coordinates: at(track[track.length - 1]), tintColor: '#C4281C', systemImage: 'flag.checkered' },
      ],
    };
  }, [track, width, height, room, screen]);
  return (
    <View style={interactive ? { flex: 1 } : { height }} pointerEvents={interactive ? 'auto' : 'none'}>
      <AppleMaps.View
        style={{ flex: 1 }}
        cameraPosition={fixed.camera} polylines={fixed.lines}
        markers={car ? [...fixed.flags, { id: 'auto', coordinates: { latitude: car[0], longitude: car[1] }, tintColor: '#0060DF', systemImage: 'car.fill' }] : fixed.flags}
        properties={LOOK}
        uiSettings={{ compassEnabled: interactive, myLocationButtonEnabled: false, scaleBarEnabled: interactive, togglePitchEnabled: false }} />
    </View>
  );
}
