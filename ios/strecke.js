// Zurückgelegte Strecke und Höhenprofil seit dem letzten Zurücksetzen, für die Seite „Live“. Gleich wie Trip.kt in der Android-App.
import AsyncStorage from '@react-native-async-storage/async-storage';
import { toUnit, unitName } from './einheit';
import { decimal } from './sprache';

const STANDS = 0.7; // m/s, langsamer ist Rauschen im Stand
const HILL = 2; // m, kleinere Höhenwechsel sind Rauschen
const MOST = 300; // Punkte, danach fällt jeder zweite weg
const KEY = 'strecke';

export const distanceText = (meters) => (meters < 1000 ? `${Math.round(meters)} m` : `${decimal(toUnit(meters / 1000), 1)} ${unitName() === 'mph' ? 'mi' : 'km'}`);

export class Trip {
  constructor() {
    this.reset();
  }

  reset() {
    this.meters = 0;
    this.up = 0;
    this.down = 0;
    this.points = []; // [m, Höhe in m]
    this.spacing = 10; // m
    this.height = null;
    this.turn = null; // Höhe beim letzten gezählten Wechsel
    this.begin();
  }

  /** Die Sensoren starten neu: Barometer und Zeit fangen von vorn an. */
  begin() {
    this.before = null;
    this.air = null;
    this.base = null; // Meereshöhe, bei der das Barometer null zeigt
  }

  onAir({ altitude }) {
    if (altitude !== undefined) this.air = altitude;
  }

  onFix(fix) {
    const { before } = this;
    this.before = fix;
    const known = fix.altitude !== undefined && !(fix.altitudeSigma > 8);
    if (this.air !== null) {
      if (this.base === null && known) this.base = fix.altitude - this.air;
      if (this.base !== null) this.height = this.base + this.air;
    } else if (known) this.height = this.height === null || !before ? fix.altitude : this.height + (fix.altitude - this.height) * 0.3;
    const seconds = before ? fix.t - before.t : 0;
    if (!(seconds > 0 && seconds < 5) || Math.max(fix.speed, before.speed) < STANDS) return;
    this.meters += ((fix.speed + before.speed) / 2) * seconds;
    if (this.height === null) return;
    this.turn ??= this.height;
    const change = this.height - this.turn;
    if (Math.abs(change) > HILL) {
      if (change > 0) this.up += change;
      else this.down -= change;
      this.turn = this.height;
    }
    const last = this.points[this.points.length - 1];
    if (last && this.meters - last[0] < this.spacing) return;
    this.points = [...this.points, [Math.round(this.meters), Math.round(this.height * 10) / 10]];
    if (this.points.length > MOST) {
      this.points = this.points.filter((_, i) => i % 2 === 0);
      this.spacing *= 2;
    }
  }

  view() {
    return { meters: this.meters, height: this.height, up: this.up, down: this.down, points: this.points };
  }

  save() {
    const { meters, up, down, points, spacing } = this;
    return AsyncStorage.setItem(KEY, JSON.stringify({ meters, up, down, points, spacing })).catch(() => {});
  }

  async load() {
    try {
      const saved = JSON.parse((await AsyncStorage.getItem(KEY)) ?? 'null');
      if (saved && this.meters === 0 && Array.isArray(saved.points)) Object.assign(this, saved);
    } catch (e) {
      console.warn('Strecke nicht geladen', e);
    }
  }
}
