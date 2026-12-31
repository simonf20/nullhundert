// Rahmen, die genau dem Rand des Displays folgen. Dessen Ecken sind bei jedem iPhone anders rund.
import { Dimensions, PixelRatio } from 'react-native';
import { initialWindowMetrics } from 'react-native-safe-area-context';

// Eckenradius in Punkten je Größe des Displays, von Apple nicht dokumentiert, aber bekannt
const RADII = {
  '320x568': 0, '375x667': 0, '414x736': 0, // iPhone SE und ältere mit Home-Taste
  '390x844': 47.33, '428x926': 53.33, // 12 bis 14, 16e, 17e
  '393x852': 55, '430x932': 55, // 14 Pro bis 16
  '402x874': 62, '420x912': 62, '440x956': 62, // 16 Pro, 17, Air, 18 Pro
};

/** Eckenradius des Displays. top ist der Abstand, den iOS oben freihält. Er verrät den Radius auch bei künftigen Größen gut genug. */
export function radiusOf(width, height, scale, top) {
  const size = `${Math.min(width, height)}x${Math.max(width, height)}`;
  if (size === '414x896') return scale < 3 ? 41.5 : 39; // XR und 11, sonst XS Max und 11 Pro Max
  if (size === '375x812' && top < 55) return top >= 50 ? 44 : 39; // 12 mini und 13 mini, sonst X, XS und 11 Pro
  return RADII[size] ?? (top < 40 ? 0 : top < 55 ? 47.33 : top < 60 ? 55 : 62);
}

export function displayRadius() {
  const { width, height } = Dimensions.get('screen');
  return radiusOf(Math.round(width), Math.round(height), PixelRatio.get(), initialWindowMetrics?.insets.top ?? 59);
}

// Ecke wie bei Apple: Sie läuft weich in die Gerade ein, statt als Viertelkreis zu beginnen. Abstände von der Ecke entlang der ersten und der zweiten Kante, als Vielfaches des Radius.
const CORNER = [[1.52866, 0], [1.08849, 0], [0.86841, 0], [0.63149, 0.07491], [0.37282, 0.16906], [0.16906, 0.37282], [0.07491, 0.63149], [0, 0.86841], [0, 1.08849], [0, 1.52866]];

/** Punkte einer Hälfte des Rands, von unten in der Mitte bis oben in der Mitte. right = rechte Hälfte */
function half(width, height, radius, right) {
  const r = Math.min(radius, width / 2 / 1.52866);
  const x = (v) => (right ? width - v : v);
  return [
    [width / 2, height],
    ...CORNER.map(([a, b]) => [x(a * r), height - b * r]),
    ...CORNER.map(([a, b]) => [x(b * r), a * r]),
    [width / 2, 0],
  ];
}

const text = (list) => list.map(([x, y]) => `${x.toFixed(2)} ${y.toFixed(2)}`).join(' ');
/** Hälfte als Pfad: Gerade, Ecke aus drei Bögen, Gerade, Ecke, Gerade */
export const halfPath = (width, height, radius, right) => {
  const p = half(width, height, radius, right);
  return `M${text([p[0]])}L${text([p[1]])}C${text(p.slice(2, 11))}L${text([p[11]])}C${text(p.slice(12, 21))}L${text([p[21]])}`;
};

/** Länge einer Hälfte. Beide sind gleich lang. */
export function halfLength(width, height, radius) {
  const p = half(width, height, radius, true);
  const way = (a, b) => Math.hypot(a[0] - b[0], a[1] - b[1]);
  let sum = way(p[0], p[1]) + way(p[10], p[11]) + way(p[20], p[21]);
  for (const start of [1, 4, 7, 11, 14, 17]) {
    const [a, b, c, d] = p.slice(start, start + 4);
    let last = a;
    for (let i = 1; i <= 16; i++) {
      const t = i / 16;
      const point = [0, 1].map((k) => (1 - t) ** 3 * a[k] + 3 * (1 - t) ** 2 * t * b[k] + 3 * (1 - t) * t * t * c[k] + t ** 3 * d[k]);
      sum += way(last, point);
      last = point;
    }
  }
  return sum;
}
