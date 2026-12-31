// Leiste, die beim schnellen Rollen nach unten verschwindet und beim Rollen nach oben wiederkommt. Gleich wie Hiding.kt in der Android-App.
const FAST = 0.7; // Punkte je Millisekunde, langsamer rollt man beim Lesen
const DOWN = 30; // Punkte, so weit muss es schnell nach unten gehen
const UP = 16;

export class Hiding {
  constructor() {
    this.reset();
  }

  reset() {
    this.hidden = false;
    this.y = null;
    this.time = 0;
    this.way = 0; // am Stück schnell nach unten (positiv) oder nach oben (negativ)
  }

  /** y = Stand beim Rollen, unter 0 ist es ganz oben. most = größter Stand, dahinter federt iOS nur zurück. Liefert, ob die Leiste weg sein soll. */
  scrolled(y, most, time) {
    const step = this.y === null ? 0 : y - this.y;
    const pause = time - this.time;
    const bounce = y >= most || this.y >= most;
    this.y = y;
    this.time = time;
    if (y <= 0) {
      this.hidden = false;
      this.way = 0;
    } else if (bounce || !step || pause <= 0) return this.hidden;
    else if (step > 0) {
      this.way = pause < 100 && step / pause > FAST ? Math.max(0, this.way) + step : 0;
      if (this.way > DOWN) this.hidden = true;
    } else {
      this.way = Math.min(0, this.way) + step;
      if (this.way < -UP) this.hidden = false;
    }
    return this.hidden;
  }
}
