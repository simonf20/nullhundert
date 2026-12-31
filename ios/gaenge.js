// Gang aus Drehzahl und Tempo, gleich wie Gears.kt in der Android-App. In jedem Gang gehört zu 1 km/h eine feste Drehzahl.
// Diese Verhältnisse lernt die App beim Fahren und merkt sie sich je Auto als [[Verhältnis, wie oft gesehen], …].

const SAME = 0.05; // so weit dürfen Werte desselben Gangs auseinanderliegen
const SEEN = 4; // so oft muss ein Verhältnis vorkommen, bis es zählt
const DELAY = 0.15; // s, so weit hinkt das Tempo aus dem Auto der Drehzahl hinterher
/** Ein erster Gang dreht mindestens so hoch: 1000 U/min bei höchstens 11 km/h. */
export const FIRST = 92;
/** Fehlt der erste Gang noch, ist es bis hierher der zweite: 1000 U/min bei höchstens 17 km/h. */
const SECOND = 60;
/** Mehr geht nur mit schleifender Kupplung: 1000 U/min bei 6 km/h. */
const MOST = 165;
const STEADY = 0.45; // s, so lange muss das Verhältnis gleich bleiben
/** Ein größerer Sprung heißt: Dazwischen fehlt ein Gang. */
export const JUMP = 2;

/** Nummern zu Verhältnissen, vom ersten oder zweiten Gang abwärts. null, wenn beide noch fehlen. */
export function numbers(ratios) {
  if (!ratios.length || ratios[0] < SECOND) return ratios.map(() => null);
  let n = ratios[0] < FIRST ? 2 : 1;
  let lost = false;
  return ratios.map((r, i) => {
    if (i > 0) n++;
    if (i > 0 && ratios[i - 1] / r > JUMP) lost = true;
    return lost ? null : n;
  });
}

/** Wie weit benachbarte Gänge mindestens auseinanderliegen, vom ersten zum zweiten weiter als oben. */
const apart = (a, b) => Math.max(a, b) / Math.min(a, b) >= (Math.max(a, b) > 75 ? 1.3 : 1.12);

/** Gelernte Verhältnisse, die sicher sind. Liegen zwei dichter beieinander als zwei Gänge, zählt nur das häufigere. */
export function surely(known, seen) {
  const list = [];
  for (const g of [...known].sort((a, b) => b.n - a.n)) if (g.n >= seen && g.r <= MOST && list.every((x) => apart(x.r, g.r))) list.push(g);
  return list.sort((a, b) => b.r - a.r);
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
    // Beim Beschleunigen ist das Auto schon schneller, als es meldet
    const old = this.last.filter((x) => t - x.t > 0.25).pop();
    const now = kmh + (old ? Math.max(-6, Math.min(6, ((kmh - old.kmh) / (t - old.t)) * DELAY)) : 0);
    const ratio = rpm / now;
    this.last = [...this.last.filter((x) => t - x.t < 1.2), { t, ratio, kmh }].slice(-24);
    // Die letzten Werte über mindestens STEADY Sekunden. Ein schneller Adapter hätte drei Werte sonst schon beim Anfahren mit schleifender Kupplung beisammen.
    let from = this.last.length - 1;
    while (from > 0 && (this.last.length - from < 3 || t - this.last[from].t < STEADY)) from--;
    const some = this.last.slice(from);
    const mean = some.reduce((s, x) => s + x.ratio, 0) / some.length;
    // Beim Schalten, Anfahren und Rollen ändert sich das Verhältnis
    const steady = some.length >= 3 && t - some[0].t >= STEADY && kmh >= 12 && some.every((x) => Math.abs(x.ratio / mean - 1) < (kmh < 40 ? 0.04 : 0.025));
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
    const sure = surely(this.known, SEEN);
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
