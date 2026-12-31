// Einfache Zeichnung für die Vorschau im Browser. Auf dem iPhone gilt karte.ios.js.
import { useState } from 'react';
import { View } from 'react-native';
import Svg, { Circle, Polyline } from 'react-native-svg';
import { cameraAbove, cameraFor } from './verlauf';

export function TrackMap({ track, height, interactive = false, car, size: big }) {
  const [size, setSize] = useState(null);
  const { lat, lon, metersPerPoint } = !size ? {} : big ? cameraAbove(track, big.width, big.height, big.hidden) : cameraFor(track, size.width, size.height);
  const point = ([, a, b]) => [
    size.width / 2 + ((b - lon) * 111320 * Math.cos((lat * Math.PI) / 180)) / metersPerPoint, size.height / 2 - ((a - lat) * 111320) / metersPerPoint,
  ];
  return (
    <View onLayout={(e) => setSize(e.nativeEvent.layout)} style={[{ backgroundColor: '#5E6B52' }, interactive ? { flex: 1 } : { height }]}>
      {size && (
        <Svg width={size.width} height={size.height}>
          <Polyline points={track.map((p) => point(p).join()).join(' ')} fill="none" stroke="#4C9BFF" strokeWidth={6} strokeLinecap="round" />
          {[[track[0], '#1B7A35'], [track[track.length - 1], '#C4281C']].map(([p, color]) => (
            <Circle key={color} cx={point(p)[0]} cy={point(p)[1]} r={8} fill={color} stroke="#FFFFFF" strokeWidth={3} />
          ))}
          {car && <Circle cx={point([0, ...car])[0]} cy={point([0, ...car])[1]} r={10} fill="#0060DF" stroke="#FFFFFF" strokeWidth={3} />}
        </Svg>
      )}
    </View>
  );
}
