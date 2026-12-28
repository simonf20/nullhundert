// Wetter zum Zeitpunkt eines Laufs: Messwerte des Deutschen Wetterdienstes über Bright Sky (frei nutzbar, ohne Schlüssel).
const API = 'https://api.brightsky.dev/weather';
const HOUR = 3600000;

/**
 * place = [Breite, Länge], schon auf etwa 10 km gerundet.
 * Liefert { temperature °C, wind km/h, direction (woher, in Grad), pressure hPa auf Meereshöhe, station },
 * false ohne Station in der Nähe. Ohne Netz gibt es einen Fehler, dann später noch einmal versuchen.
 */
export async function loadWeather([lat, lon], time) {
  const hour = Math.floor(time / HOUR) * HOUR;
  const iso = (ms) => new Date(ms).toISOString();
  const stopper = new AbortController();
  const timer = setTimeout(() => stopper.abort(), 15000);
  try {
    const answer = await fetch(`${API}?lat=${lat}&lon=${lon}&date=${iso(hour)}&last_date=${iso(hour + HOUR)}`, { signal: stopper.signal });
    if (answer.status === 404) return false;
    if (!answer.ok) throw new Error(`HTTP ${answer.status}`);
    const { weather, sources } = await answer.json();
    const found = weather.filter((w) => w.temperature !== null)
      .sort((a, b) => Math.abs(Date.parse(a.timestamp) - time) - Math.abs(Date.parse(b.timestamp) - time))[0];
    if (!found) return false;
    return {
      temperature: found.temperature, wind: found.wind_speed ?? null, direction: found.wind_direction ?? null,
      pressure: found.pressure_msl ?? null, station: sources.find((s) => s.id === found.source_id)?.station_name ?? null,
    };
  } finally {
    clearTimeout(timer);
  }
}
