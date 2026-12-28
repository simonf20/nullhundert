// Gang aus Drehzahl und Tempo, gleich wie Gears.kt in der Android-App. In jedem Gang gehört zu 1 km/h eine feste Drehzahl.
// Diese Verhältnisse lernt die App beim Fahren und merkt sie sich je Auto als [[Verhältnis, wie oft gesehen], …].

const SAME = 0.05; // so weit dürfen Werte desselben Gangs auseinanderliegen
const SEEN = 6; // so oft muss ein Verhältnis vorkommen, bis es zählt
/** Ein erster Gang dreht mindestens so hoch: 1000 U/min bei höchstens 11 km/h. */
export const FIRST = 92;
/** Ein größerer Sprung heißt: Dazwischen fehlt ein Gang. */
export const JUMP = 2;

/** Nummern zu Verhältnissen, vom ersten Gang abwärts. null, wenn der erste noch fehlt. */
export function numbers(ratios) {
  if (!ratios.length || ratios[0] < FIRST) return ratios.map(() => null);
  let n = 1;
  let lost = false;
  return ratios.map((r, i) => {
    if (i > 0) n++;
    if (i > 0 && ratios[i - 1] / r > JUMP) lost = true;
    return lost ? null : n;
  });
}

export class GearBox {
  constructor(known = []) {
    this.known = known.map(([r, n]) => ({ r, n }));
    this.last = [];
    this.gear = null;
    this.at = -9;
  }

  get table() {
    return this.known.map(({ r, n }) => [Math.round(r * 100) / 100, Math.min(n, 200)]);
  }

  /** Nimmt einen Messwert auf und liefert den Gang, undefined solange er nicht feststeht. */
  add(t, rpm, kmh) {
    if (kmh < 6 || rpm < 900) {
      this.last = [];
      this.gear = null;
      return undefined;
    }
    const ratio = rpm / kmh;
    this.last = [...this.last.filter((x) => t - x.t < 0.8), { t, ratio }].slice(-4);
    const mean = this.last.reduce((s, x) => s + x.ratio, 0) / this.last.length;
    // Beim Schalten, Anfahren und Rollen ändert sich das Verhältnis
    const steady = this.last.length >= 3 && kmh >= 12 && this.last.every((x) => Math.abs(x.ratio / mean - 1) < 0.025);
    if (steady) {
      const own = this.known.find((g) => Math.abs(mean / g.r - 1) < SAME);
      if (own) {
        const share = Math.min(own.n, 60);
        own.r = (own.r * share + mean) / (share + 1);
        own.n++;
      } else {
        this.known = [...this.known, { r: mean, n: 1 }].sort((a, b) => b.r - a.r);
        // Selten Gesehenes war meist nur ein Schaltvorgang
        if (this.known.length > 14) this.known.splice(this.known.reduce((low, g, i, all) => (g.n < all[low].n ? i : low), 0), 1);
      }
    }
    const sure = this.known.filter((g) => g.n >= SEEN);
    const list = numbers(sure.map((g) => g.r));
    const near = sure.findIndex((g) => Math.abs(ratio / g.r - 1) < 0.08);
    if (near >= 0 && list[near] !== null) {
      this.gear = list[near];
      this.at = t;
    } else if (t - this.at > 0.6) {
      this.gear = null;
    }
    return this.gear ?? undefined;
  }
}
