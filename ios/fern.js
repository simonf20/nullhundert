// Steuerung aus der Ferne: Widget (CarPlay, Home-Bildschirm) und Apple Watch. Gemessen wird immer in der App.
import { requireOptionalNativeModule } from 'expo';
import { t } from './sprache';

// Beides gibt es nur im echten Build, nicht in Expo Go oder im Browser.
const widget = requireOptionalNativeModule('ExpoWidgets') ? require('./widget').default : null;
const timesWidget = requireOptionalNativeModule('ExpoWidgets') ? require('./zeiten').default : null;
const watch = requireOptionalNativeModule('Uhr');

const POLL = 1000; // ms zwischen zwei Blicken in den Speicher des Widgets
const MOST = 4 * 3600000; // ms, so lange zeigt das Widget höchstens eine laufende Messung

/** CarPlay ist verbunden oder die App auf der Uhr offen. So lange bleibt die App auf jeden Fall startklar. */
export const hasPartner = () => !!watch && (watch.inCar() || watch.isOpen());

export class Remote {
  /** onCommand(name, index): 'start', 'stop' oder 'goal' */
  constructor(onCommand) {
    this.onCommand = onCommand;
    this.told = '';
    this.told2 = '';
    this.seen = Date.now(); // ältere Wünsche sind verfallen
    this.subs = [];
    if (watch) this.subs.push(watch.addListener('command', ({ command, index }) => onCommand(command, index)));
    if (widget) {
      const id = setInterval(() => this.look(), POLL);
      this.subs.push({ remove: () => clearInterval(id) });
    }
  }

  close() {
    clearTimeout(this.check);
    this.subs.forEach((s) => s.remove());
  }

  /** Sucht einen neuen Tipp im Speicher des Widgets. Liefert true, wenn einer da war. */
  async look() {
    const entries = await widget.getTimeline().catch(() => []);
    const wish = entries.map((e) => e.props).filter((p) => p?.wish && p.at > this.seen).sort((a, b) => b.at - a.at)[0];
    if (!wish) return false;
    this.seen = wish.at;
    this.told2 = ''; // Das Widget zeigt schon den gewünschten Zustand. Kommt es anders, muss es das erfahren.
    // Auch ein Zielwechsel kurz vor dem Start zählt
    if (wish.goal !== this.goal) this.onCommand('goal', wish.goal);
    if (wish.wish !== 'goal') this.onCommand(wish.wish);
    clearTimeout(this.check);
    this.check = setTimeout(() => this.write(), 1500);
    return true;
  }

  /** Schreibt den letzten Stand ins Widget, außer es wartet dort noch ein Tipp. */
  async write() {
    if (!this.next || this.next.key === this.told2 || (await this.look())) return;
    const { key, entries } = this.next;
    this.told2 = key;
    try {
      widget.updateTimeline(entries);
    } catch (e) {
      console.warn('Widget nicht aktualisiert', e);
    }
  }

  /**
   * card = { state, title, value, unit, label, detail } wie die Hauptkarte, on = Messung an, until = bis wann die App wach bleibt (ms).
   * goals sind die Namen aller Abschnitte, goal der gewählte, idle je Abschnitt { value, unit, label } ohne Messung. hint steht auf der Uhr statt eines Fehlers.
   */
  publish(card, { on, until, goals, goal, idle, hint, boxed, locked }) {
    if (locked) return this.lock(locked, goals, goal);
    const still = t(boxed ? 'An, RaceBox nicht bewegen' : 'An, Handy nicht bewegen');
    const button = t(on ? 'Beenden' : 'Starten');
    const { state: mode, title, label } = card;
    const [value, unit] = [card.value ?? '', card.unit ?? ''];
    if (watch) {
      const next = { mode, title, value, unit, label, detail: card.detail ?? '', on, button, goals, goal, ...(hint ? { hint } : null) };
      const key = JSON.stringify(next);
      if (key !== this.told || hint) watch.state({ ...next, stamp: Date.now() });
      this.told = key;
    }
    this.goal = goal;
    if (!widget || mode === 'running') return;
    // iOS begrenzt, wie oft sich ein Widget ändern darf. Zwischenstände wie „Anhalten“ zeigt die Live-Kachel.
    const shown = mode === 'best' || mode === 'done' ? mode : on ? 'running' : 'off';
    const props = {
      mode: shown, on, value: value || '–', unit, label, goal, idle, start: t('Starten'), stop: t('Beenden'), titleOn: still, titleOff: t('Messung ist aus'),
      change: t('Ziel wechseln'), asleep: until <= Date.now(), hint: t('Nullhundert auf dem iPhone öffnen'),
      title: shown === mode || !on ? title : still,
    };
    // Bis wann die App wach bleibt, darf sich um ein paar Minuten verschieben, ohne das Widget neu zu zeichnen
    const key = JSON.stringify([props, on ? 0 : Math.round(until / 300000)]);
    const entries = [{ date: new Date(), props }];
    if (!props.asleep) entries.push({ date: new Date(on ? Date.now() + MOST : until), props: { ...props, on: false, mode: 'off', asleep: true } });
    this.next = { key, entries };
    this.write();
  }

  /** Ohne Pro: Widget und Uhr sagen nur, wo man es freischaltet. */
  lock(text, goals, goal) {
    this.goal = goal;
    if (watch) {
      const next = { mode: 'off', title: 'Nullhundert PRO', value: '', unit: '', label: text, detail: '', on: false, button: t('Starten'), goals, goal };
      const key = JSON.stringify(next);
      if (key !== this.told) watch.state({ ...next, stamp: Date.now() });
      this.told = key;
    }
    if (!widget) return;
    const props = { mode: 'off', on: false, value: '–', unit: '', label: '', goal, idle: [], start: t('Starten'), stop: t('Beenden'), titleOn: '', titleOff: '', change: t('Ziel wechseln'), asleep: true, hint: text, title: 'Nullhundert PRO' };
    this.next = { key: `pro ${text}`, entries: [{ date: new Date(), props }] };
    this.write();
  }

  /** Zeiten der letzten Fahrt, siehe lastTimes in laeufe.js */
  publishTimes(props) {
    const key = JSON.stringify(props);
    if (!timesWidget || key === this.told3) return;
    this.told3 = key;
    try {
      timesWidget.updateTimeline([{ date: new Date(), props }]);
    } catch (e) {
      console.warn('Widget nicht aktualisiert', e);
    }
  }

  live(values) {
    if (watch?.isOpen()) watch.live(values);
  }
}
