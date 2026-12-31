// Gaspedal anlernen, gleich wie Pedal.kt in der Android-App. Viele Autos melden nicht 0 bis 100 %, sondern die Spannung des Fühlers, etwa 15 bis 80 %.
import { activeCar, ownerOf } from './garage';

const CALM = 1.2; // s ohne Bewegung, dann gilt das Pedal als losgelassen
const STILL = 1.5; // %, so viel darf der Wert dabei schwanken
const TRAVEL = 35; // %, weniger Weg war nicht ganz durchgetreten

/** Angelernte Stellungen [losgelassen, durchgetreten] zu einem Lauf oder { car, guest }, null ohne. */
export const taughtOf = (cfg, run) => (run ? cfg.learned?.[run.demo ? 'demo' : ownerOf(run)]?.taught ?? null : null);
export const taughtNow = (cfg) => taughtOf(cfg, { car: activeCar(cfg), guest: cfg.guest });
/** Pedalweg in %, aus dem Wert vom Auto und den angelernten Stellungen */
export const pedalShare = ([low, high], v) => Math.min(100, Math.max(0, ((v - low) / (high - low)) * 100));
/** Ob beim gewählten Auto noch das Pedal fehlt. Nennt es keins, gibt es nichts anzulernen. */
export const needsPedal = (cfg) => !!cfg.devices.obd?.offers?.includes('pedal') && !taughtNow(cfg);

/** Verfolgt das Anlernen: 'rest' = Pedal nicht berühren, 'press' = ganz durchtreten, 'done' = fertig mit range. */
export class PedalTeacher {
  constructor() {
    this.restart();
  }

  restart() {
    Object.assign(this, { step: 'rest', now: null, low: null, top: null, range: null, calm: null, engine: false });
  }

  /** t in s, values wie vom Adapter */
  add(t, { pedal, rpm }) {
    if (rpm !== undefined) this.engine = rpm > 0;
    // Mit laufendem Motor lernt die App nichts, dann würde er hochdrehen
    if (this.engine) {
      if (this.step !== 'done') Object.assign(this, { step: 'rest', low: null, top: null, calm: null });
      return;
    }
    if (pedal === undefined) return;
    this.now = pedal;
    if (this.step === 'rest') {
      if (!this.calm || Math.abs(pedal - this.calm.v) > STILL) this.calm = { t, v: pedal, least: pedal };
      this.calm.least = Math.min(this.calm.least, pedal);
      // Über 40 % steht der Fuß schon auf dem Pedal
      if (t - this.calm.t >= CALM && pedal < 40) Object.assign(this, { step: 'press', low: this.calm.least, top: pedal });
    } else if (this.step === 'press') {
      this.low = Math.min(this.low, pedal);
      this.top = Math.max(this.top, pedal);
      if (this.top - this.low >= TRAVEL && pedal < this.low + 5) Object.assign(this, { step: 'done', range: [this.low, this.top].map((x) => Math.round(x * 10) / 10) });
    }
  }
}
