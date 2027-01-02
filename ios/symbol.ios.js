// Symbole aus iOS selbst für die Zeichen, die es dort gibt
import { SymbolView } from 'expo-symbols';
import { View } from 'react-native';

// Name und Anteil an der Fläche, damit sie so groß wirken wie die eigenen Zeichen
const NAMES = {
  next: ['chevron.forward', 0.6], edit: ['pencil', 0.85], back: ['chevron.backward', 0.75], check: ['checkmark', 0.72], car: ['car.fill', 0.95], guest: ['person.fill', 0.8], play: ['play.fill', 0.85], pause: ['pause.fill', 0.85],
};

export function SystemIcon({ name, color, size }) {
  const [symbol, share] = NAMES[name];
  return (
    <View style={{ width: size, height: size, alignItems: 'center', justifyContent: 'center' }}>
      <SymbolView name={symbol} size={size * share} tintColor={color} weight="semibold" resizeMode="scaleAspectFit" />
    </View>
  );
}
SystemIcon.has = (name) => name in NAMES;
