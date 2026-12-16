import type { RealtimeSensor } from '@/types/kb';
import type { CockpitMetric, CockpitPosition, PositionSource } from './cockpit-types';

export const METRIC_RULES = [
  { key: 'airTemperature', label: '空气温度', unit: '℃', icon: 'thermometer', match: /空气温度|气温|air[_ ]?temp|temperature/i },
  { key: 'humidity', label: '相对湿度', unit: '%RH', icon: 'droplet', match: /湿度|humid/i },
  { key: 'radiation', label: '太阳辐射', unit: 'W/m²', icon: 'sun', match: /辐射|radiation|solar/i },
  { key: 'pressure', label: '大气压', unit: 'kPa', icon: 'gauge', match: /气压|pressure/i },
  { key: 'windDirection', label: '风向', unit: '', icon: 'compass', match: /风向|wind[_ ]?direction/i },
  { key: 'windSpeed', label: '风力', unit: 'm/s', icon: 'wind', match: /风速|风力|wind/i },
  { key: 'rainfall', label: '降雨量', unit: 'mm', icon: 'cloud-rain', match: /降雨|雨量|rain/i },
];

export function numberValue(value: unknown): number | null {
  if (value === undefined || value === null || value === '') return null;
  const parsed = Number(value);
  return Number.isFinite(parsed) ? parsed : null;
}

export function valueOf<T>(result: PromiseSettledResult<T>, label: string, fallback: T, errors: string[]): T {
  if (result.status === 'fulfilled') return result.value;
  console.error(`[cockpit] ${label}加载失败:`, result.reason);
  errors.push(`${label}加载失败`);
  return fallback;
}

export async function mapWithLimit<T, R>(items: T[], limit: number, worker: (item: T) => Promise<R>): Promise<R[]> {
  const results = new Array<R>(items.length);
  let cursor = 0;
  const runners = Array.from({ length: Math.min(limit, items.length) }, async () => {
    while (cursor < items.length) {
      const index = cursor;
      cursor += 1;
      results[index] = await worker(items[index]);
    }
  });
  await Promise.all(runners);
  return results;
}

export function centroid(points: [number, number][]): [number, number] {
  if (!points.length) return [0, 0];
  const total = points.reduce((acc, point) => [acc[0] + point[0], acc[1] + point[1]], [0, 0]);
  return [total[0] / points.length, total[1] / points.length];
}

export function resolvePosition(
  longitude: unknown,
  latitude: unknown,
  fallback: [number, number],
  fallbackSource: PositionSource,
): CockpitPosition {
  const lng = numberValue(longitude);
  const lat = numberValue(latitude);
  if (lng !== null && lat !== null && Math.abs(lng) <= 180 && Math.abs(lat) <= 90) {
    return { lng, lat, source: 'self' };
  }
  return { lng: fallback[0], lat: fallback[1], source: fallbackSource };
}

function compass(degree: number): string {
  const names = ['北', '东北偏北', '东北', '东北偏东', '东', '东南偏东', '东南', '东南偏南', '南', '西南偏南', '西南', '西南偏西', '西', '西北偏西', '西北', '西北偏北'];
  return names[Math.round(((degree % 360) + 360) % 360 / 22.5) % 16];
}

export function metricFromRule(rule: typeof METRIC_RULES[number], sensors: RealtimeSensor[]): CockpitMetric | null {
  const hit = sensors.find((sensor) => rule.match.test(sensor.sensorType || sensor.sensorCode || ''));
  if (!hit) return null;
  const numeric = numberValue(hit.sensorValue);
  if (numeric === null) return null;
  const value = rule.key === 'windDirection' ? compass(numeric) : numeric.toFixed(rule.key === 'pressure' ? 1 : 2);
  return {
    key: rule.key,
    label: rule.label,
    value,
    unit: hit.unit || rule.unit,
    code: hit.sensorCode,
    icon: rule.icon,
  };
}
