// Schaltempfehlung während der Fahrt, gleich wie ShiftCoach.kt in der Android-App. Grundlage sind die idealen Schaltpunkte einer ausgewerteten Fahrt.
// Den Gang liefert der OBD-Adapter. Wann es so weit ist, entscheidet das Tempo: Es kommt öfter als die Drehzahl, und im selben Gang gehört zu jedem Tempo eine feste Drehzahl.
import { useEffect, useRef, useState } from 'react';
import { AppState, StyleSheet, Text, View } from 'react-native';
import { useTheme } from './anzeige';
import { t } from './sprache';

export const SHIFT_KINDS = [['arrow', 'Pfeil'], ['bar', 'Balken'], ['edge', 'Rand']];
// Sähe einer gewählten Anzeige beim Messen zu ähnlich
const LIKE = { bar: ['speed', 'middle'], edge: ['glow', 'grow', 'sides', 'haze'] };
export const freeKinds = (signal) => SHIFT_KINDS.filter(([key]) => !LIKE[key]?.includes(signal));
/** Die gewählte Anzeige, oder die erste freie. */
export const shiftKind = ({ shiftKind: kind, signal }) => (freeKinds(signal).some(([key]) => key === kind) ? kind : freeKinds(signal)[0][0]);

const REACT = 0.35; // s, so lange brauchen Mensch und Getriebe
const RISE = 0.85; // ab diesem Anteil des Schalttempos wächst der Balken
const PUSH = 0.08; // g, darunter beschleunigt das Auto nicht richtig
const PEDAL = 60; // %, mit weniger Gas gilt der Schaltpunkt nicht

/** rows = [{ gear, kmh }]. Liefert { share: 0 bis 1, now, next } oder null, wenn es nichts zu empfehlen gibt. forward in g, pedal in % oder undefined. */
export function shiftAdvice(rows, { kmh, forward, gear, pedal }) {
  const row = rows?.find((r) => r.gear === gear);
  if (!row || (pedal !== undefined ? pedal < PEDAL : forward < PUSH)) return null;
  const ahead = kmh + Math.max(0, forward) * 9.81 * 3.6 * REACT;
  const share = Math.min(1, (ahead / row.kmh - RISE) / (1 - RISE));
  return share > 0 ? { share, now: share >= 1, next: gear + 1 } : null;
}

const PAUSE = 1200; // ms, so lange kommt kein zweiter Ton

/** Gibt den Ton einmal je Schaltvorgang, sobald es so weit ist. */
export class ShiftTone {
  constructor(beep) {
    this.beep = beep;
    this.last = null; // Gang, für den der Ton schon kam
    this.at = 0;
  }

  update(advice, now = Date.now()) {
    if (!advice) this.last = null;
    else if (advice.now && advice.next !== this.last && now - this.at > PAUSE) {
      this.last = advice.next;
      this.at = now;
      this.beep();
    }
  }
}

const SHOW = 2600; // ms für die Probe
export const TONE_AT = SHOW * 0.55; // dann zeigt die Probe den Schaltpunkt

function useAdvice(live, preview) {
  const read = () => {
    const part = (Date.now() - preview) / SHOW;
    if (preview && part < 1) return { share: Math.min(1, part * 1.8), now: part > 0.55, next: 3 };
    return live.current().shift;
  };
  const latest = useRef(read);
  latest.current = read;
  const [state, setState] = useState(null);
  const [lit, setLit] = useState(true); // blinkt
  useEffect(() => {
    let count = 0;
    const id = setInterval(() => {
      if (AppState.currentState !== 'active') return;
      setState(latest.current());
      if (++count % 2 === 0) setLit((on) => !on);
    }, 50);
    return () => clearInterval(id);
  }, []);
  return [state, lit];
}

/** Liegt über dem Bildschirm, Berührungen gehen hindurch. Blau, damit es sich von Rot, Orange und Grün der Messanzeige abhebt. */
export function ShiftHint({ kind, live, preview }) {
  const { C } = useTheme();
  const [state, lit] = useAdvice(live, preview);
  if (!state || (kind !== 'bar' && !state.now)) return null;
  const label = t('In den {x}. Gang schalten', { x: state.next });
  if (kind === 'edge') return <View pointerEvents="none" accessible accessibilityLabel={label} style={[StyleSheet.absoluteFill, styles.edge, { borderColor: C.blue, opacity: lit ? 1 : 0.15 }]} />;
  if (kind === 'bar') {
    return (
      <View pointerEvents="none" accessible accessibilityLabel={label} style={[styles.bar, { backgroundColor: C.card, borderColor: C.line }]}>
        <View style={{ width: `${state.share * 100}%`, height: '100%', borderRadius: 9, backgroundColor: C.blue, opacity: state.now && !lit ? 0.25 : 1 }} />
      </View>
    );
  }
  return (
    <View pointerEvents="none" style={styles.middle}>
      <View accessible accessibilityLabel={label} style={[styles.arrow, { backgroundColor: '#0060DF', opacity: lit ? 1 : 0.8 }]}>
        <Text style={styles.sign}>▲</Text>
        <Text style={styles.gear}>{state.next}</Text>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  edge: { borderWidth: 12, borderRadius: 55, zIndex: 11 },
  bar: { position: 'absolute', left: 24, right: 24, bottom: 172, height: 20, padding: 1, borderWidth: 1, borderRadius: 10, alignItems: 'center', zIndex: 11 },
  middle: { ...StyleSheet.absoluteFill, alignItems: 'center', justifyContent: 'center', zIndex: 11 },
  arrow: { flexDirection: 'row', alignItems: 'center', gap: 14, paddingHorizontal: 34, paddingVertical: 14, borderRadius: 32, borderCurve: 'continuous' },
  sign: { color: '#FFFFFF', fontSize: 44 },
  gear: { color: '#FFFFFF', fontSize: 72, fontWeight: '700', fontVariant: ['tabular-nums'] },
});
