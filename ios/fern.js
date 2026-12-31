// Steuerung aus der Ferne: Widget (CarPlay, Home-Bildschirm) und Apple Watch. Gemessen wird immer in der App.
import { requireOptionalNativeModule } from 'expo';
import { t } from './sprache';

// Beides gibt es nur im echten Build, nicht in Expo Go oder im Browser.
const widget = requireOptionalNativeModule('ExpoWidgets') ? require('./widget').default : null;
const timesWidget = requireOptionalNativeModule('ExpoWidgets') ? require('./zeiten').default : null;
const watch = requireOptionalNativeModule('Uhr');

const POLL = 1000; // ms zwischen zwei Blicken in den Speicher des Widgets
const MOST = 4 * 3600000; // ms, so lange zeigt das Widget höchstens eine laufende Messung
const NEAR = 5 * 60000; // ms, um so viel darf der Zeitpunkt im Widget daneben liegen
const ENOUGH = 75 * 60000; // ms, liegt er noch so weit weg, reicht er auch
export const AWAKE = 2 * 3600000; // ms, so weit plant das Widget voraus, solange die App offen oder mit dem Auto verbunden ist

/** CarPlay ist verbunden oder die App auf der Uhr offen. So lange bleibt die App auf jeden Fall startklar. */
export const hasPartner = () => !!watch && (watch.inCar() || watch.isOpen());

export class Remote {
  /** onCommand(name, index): 'start', 'stop' oder 'goal' */
  constructor(onCommand) {
    this.onCommand = onCommand;
    this.told = '';
    this.told2 = '';
    this.planned = 0; // bis wann die App laut Widget wach bleibt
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
    const { key, entries, until } = this.next;
    this.told2 = key;
    this.planned = until;
    try {
      widget.updateTimeline(entries);
    } catch (e) {
      console.warn('Widget nicht aktualisiert', e);
    }
  }

  /** Zeichnet das Widget auf jeden Fall neu, etwa weil die App gerade geöffnet wurde. iOS lässt manche Aktualisierung aus dem Hintergrund weg. */
  refresh() {
    this.told2 = '';
    this.write();
  }

  /**
   * card = { state, title, value, unit, label, detail } wie die Hauptkarte, on = Messung an, until = bis wann die App wach bleibt (ms).
   * goals sind die Namen aller Abschnitte, goal der gewählte, idle je Abschnitt { value, unit, label } ohne Messung. hint steht auf der Uhr statt eines Fehlers.
   */
  publish(card, { on, until, goals, goal, idle, hint, boxed, locked }) {
    if (locked) return this.lock(locked, goals, goal, !!hint);
    const active = t('Messung läuft');
    const still = t(boxed ? 'RaceBox nicht bewegen' : 'iPhone nicht bewegen');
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
      mode: shown, on, value: value || '–', unit, label, goal, idle, start: t('Starten'), stop: t('Beenden'), titleOn: active, noteOn: still, note: on ? still : '', titleOff: t('Messung ist aus'),
      change: t('Ziel wechseln'), asleep: until <= Date.now(), hint: t('Nullhundert auf dem iPhone öffnen'),
      title: shown === mode || !on ? title : active,
    };
    // Danach steht im Widget, dass man die App öffnen soll. Bleibt sie länger wach, muss das Widget es rechtzeitig erfahren.
    // Zu oft darf es sich nicht neu zeichnen, darum bleibt der alte Zeitpunkt stehen, solange er ungefähr stimmt.
    const end = props.asleep ? 0 : on ? Date.now() + MOST : until;
    const fits = this.planned < end + NEAR && (this.planned > end - NEAR || this.planned > Date.now() + ENOUGH);
    const plan = fits ? this.planned : end;
    const key = JSON.stringify([props, plan]);
    const entries = [{ date: new Date(), props }];
    if (!props.asleep) entries.push({ date: new Date(plan), props: { ...props, on: false, mode: 'off', note: '', asleep: true } });
    this.next = { key, entries, until: plan };
    this.write();
  }

  /** Ohne Pro: Widget und Uhr sagen nur, wo man es freischaltet. */
  lock(text, goals, goal, asked) {
    this.goal = goal;
    if (watch) {
      const next = { mode: 'off', title: 'Nullhundert PRO', value: '', unit: '', label: text, detail: '', on: false, button: t('Starten'), goals, goal };
      const key = JSON.stringify(next);
      if (key !== this.told || asked) watch.state({ ...next, stamp: Date.now() });
      this.told = key;
    }
    if (!widget) return;
    const props = { mode: 'off', on: false, value: '–', unit: '', label: '', goal, idle: [], start: t('Starten'), stop: t('Beenden'), titleOn: '', noteOn: '', note: '', titleOff: '', change: t('Ziel wechseln'), asleep: true, hint: text, title: 'Nullhundert PRO' };
    this.next = { key: `pro ${text}`, entries: [{ date: new Date(), props }], until: 0 };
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
