// Steuerung aus der Ferne: Widget (CarPlay, Home-Bildschirm) und Apple Watch. Gemessen wird immer in der App.
import { requireOptionalNativeModule } from 'expo';
import { t } from './sprache';

// Beides gibt es nur im echten Build, nicht in Expo Go oder im Browser.
const widget = requireOptionalNativeModule('ExpoWidgets') ? require('./widget').default : null;
const watch = requireOptionalNativeModule('Uhr');

const POLL = 1000; // ms zwischen zwei Blicken in den Speicher des Widgets
export const STAY = 30 * 60000; // ms, so lange bleibt die App nach dem Verlassen startklar

/** CarPlay ist verbunden oder die App auf der Uhr offen. Nur dann lohnt es sich, startklar zu bleiben. */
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
    this.subs.forEach((s) => s.remove());
  }

  async look() {
    const entries = await widget.getTimeline().catch(() => []);
    const wish = entries.map((e) => e.props).filter((p) => p?.wish && p.at > this.seen).sort((a, b) => b.at - a.at)[0];
    if (!wish) return;
    this.seen = Date.now();
    this.onCommand(wish.wish, wish.goal);
  }

  /**
   * card = { state, title, value, unit, label } wie die Hauptkarte, on = Messung an, until = bis wann die App wach bleibt (ms).
   * goals sind die Namen aller Abschnitte, goal der gewählte. hint steht auf der Uhr statt eines Fehlers.
   */
  publish(card, { on, until, goals, goal, hint }) {
    const button = t(on ? 'Beenden' : 'Starten');
    const { state: mode, title, label } = card;
    const [value, unit] = [card.value ?? '', card.unit ?? ''];
    if (watch) {
      const next = { mode, title, value, unit, label, on, button, goals, goal, ...(hint ? { hint } : null) };
      const key = JSON.stringify(next);
      if (key !== this.told || hint) watch.state({ ...next, stamp: Date.now() });
      this.told = key;
    }
    if (!widget || mode === 'running') return;
    // iOS begrenzt, wie oft sich ein Widget ändern darf. Zwischenstände wie „Anhalten“ zeigt die Live-Kachel.
    const shown = mode === 'best' || mode === 'done' ? mode : on ? 'running' : 'off';
    const props = {
      mode: shown, on, value: value || '–', unit, label, button, wait: '…', goals, goal, change: t('Ziel wechseln'), asleep: until <= Date.now(), hint: t('Nullhundert auf dem iPhone öffnen'),
      title: shown === mode || !on ? title : t('Messung ist an'),
    };
    // Bis wann die App wach bleibt, darf sich um ein paar Minuten verschieben, ohne das Widget neu zu zeichnen
    const key = JSON.stringify([props, on ? 0 : Math.round(until / 300000)]);
    if (key === this.told2) return;
    this.told2 = key;
    const entries = [{ date: new Date(), props }];
    if (!props.asleep) entries.push({ date: new Date(on ? Date.now() + STAY * 8 : until), props: { ...props, on: false, mode: 'off', asleep: true } });
    try {
      widget.updateTimeline(entries);
    } catch (e) {
      console.warn('Widget nicht aktualisiert', e);
    }
  }

  live(values) {
    if (watch?.isOpen()) watch.live(values);
  }
}
