// Hält beim Ziehen an einem Regler die Seite fest. In der App übernimmt das ein kleines eigenes Modul (modules/griff),
// sonst schaltet die Seite solange ihr Rollen ab.
import { requireNativeView, requireOptionalNativeModule } from 'expo';
import { createContext, useContext } from 'react';
import { View } from 'react-native';

const Native = requireOptionalNativeModule('Griff') ? requireNativeView('Griff') : null;
const Lock = createContext(() => {});

/** Für die Seite: onHold(true) hält sie an. */
export const LockProvider = Lock.Provider;

/** Fläche um den Regler. children(hold) bekommt eine Funktion, die Anfang (true) und Ende (false) des Ziehens meldet. */
export function Grip({ children }) {
  const lock = useContext(Lock);
  const Frame = Native ?? View;
  return <Frame>{children(Native ? () => {} : lock)}</Frame>;
}
