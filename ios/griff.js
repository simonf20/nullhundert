// Hält beim Ziehen an einem Regler die Seite fest. In der App übernimmt das ein kleines eigenes Modul (modules/griff),
// sonst schaltet die Seite solange ihr Rollen ab.
import { requireNativeView, requireOptionalNativeModule } from 'expo';
import { createContext, useContext } from 'react';
import { View } from 'react-native';

const Native = requireOptionalNativeModule('Griff') ? requireNativeView('Griff') : null;
const Lock = createContext(() => {});

/** Für die Seite: onHold(true) hält sie an. */
export const LockProvider = Lock.Provider;

/** Fläche um den Regler. Mit sideways hält sie die Seite nur beim Ziehen nach links oder rechts fest, nach oben und unten rollt sie weiter. children(hold) bekommt eine Funktion, die Anfang (true) und Ende (false) des Ziehens meldet. */
export function Grip({ children, sideways = false }) {
  const lock = useContext(Lock);
  if (Native) return <Native sideways={sideways}>{children(() => {})}</Native>;
  return <View>{children(lock)}</View>;
}
