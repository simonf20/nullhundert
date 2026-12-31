// Nullhundert Pro: was dazugehört und ob es freigeschaltet ist. Gekauft wird über den App Store (modules/kauf), ein eigener Server ist nicht nötig.
import AsyncStorage from '@react-native-async-storage/async-storage';
import { requireOptionalNativeModule } from 'expo';
import { useSyncExternalStore } from 'react';

const store = requireOptionalNativeModule('Kauf');

/** Einmalkauf und Monatsabo, wie sie in App Store Connect heißen müssen */
export const ONCE = 'de.nullhundert.app.pro';
export const MONTHLY = 'de.nullhundert.app.pro.monat';
const KEY = 'nullhundert.pro';

/**
 * owned = gültige Käufe, tester = TestFlight, Xcode oder Expo Go, dort ist Pro immer frei. plain = ein Tester sieht sich die App ohne Pro an.
 * Bis der App Store geantwortet hat, gilt der letzte bekannte Stand, beim ersten Start Pro.
 */
let state = { owned: [], tester: !store, plain: false, known: !store, last: true, prices: null };
const listeners = new Set();
const set = (patch) => {
  state = { ...state, ...patch };
  listeners.forEach((f) => f());
};

const rights = ({ owned, tester, plain, known, last }) => (known ? owned.length > 0 || (tester && !plain) : last);
export const isPro = () => rights(state);

async function save() {
  await AsyncStorage.setItem(KEY, JSON.stringify({ last: isPro(), plain: state.plain })).catch(() => {});
}

export async function refresh() {
  if (!store) return;
  try {
    const { owned, tester } = await store.state();
    set({ owned: owned.filter(({ id, until }) => [ONCE, MONTHLY].includes(id) && (!until || until > Date.now())).map(({ id }) => id), tester, known: true });
    await save();
  } catch (e) {
    console.warn('Käufe nicht lesbar', e);
  }
}

/** Preise aus dem App Store. prices = {}, wenn es dort nichts gibt oder das Netz fehlt. */
export async function loadPrices() {
  const list = store ? await store.products([ONCE, MONTHLY]).catch(() => []) : [];
  set({ prices: Object.fromEntries(list.map(({ id, price }) => [id, price])) });
}

/** Liefert 'done', 'pending' oder 'cancelled'. */
export async function buy(id) {
  const answer = await store.buy(id);
  await refresh();
  return answer;
}

/** Liefert, ob danach ein Kauf da ist. */
export async function restore() {
  await store?.restore();
  await refresh();
  return state.owned.length > 0;
}

export const manage = () => store?.manage();

export function setPlain(plain) {
  set({ plain });
  save();
}

let started = false;
function start() {
  if (started) return;
  started = true;
  AsyncStorage.getItem(KEY).then((text) => {
    const { last = true, plain = false } = JSON.parse(text ?? '{}');
    set({ last, plain });
  }).catch(() => {}).then(refresh);
  store?.addListener('onChange', refresh);
}

const subscribe = (f) => {
  start();
  listeners.add(f);
  return () => listeners.delete(f);
};

/** { pro, owned, tester, plain, prices } */
export function usePro() {
  const now = useSyncExternalStore(subscribe, () => state, () => state);
  return { ...now, pro: rights(now) };
}

/** Einstellungen, wie sie ohne Pro gelten. Gespeichert bleibt die eigene Wahl, damit nach einem Kauf alles wieder da ist. */
export const withoutPro = (settings) => ({ ...settings, devices: {}, obdSpeed: false, shiftOn: false, stay: false });
