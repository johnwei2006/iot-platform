/** 装备类型预设图标：同一套定义同时用于类型配置页与装备分布图 marker。 */

export interface EquipmentIconOption {
  key: string;
  i18nKey: string;
  color: string;
  /** 定位点中心 (14,14)，半径 6 内的白色图形 */
  glyph: string;
}

const DEFAULT_ICON: EquipmentIconOption = {
  key: 'default',
  i18nKey: 'equipment.iconDefault',
  color: '#00d87a',
  glyph: 'M14 10v8M10 14h8',
};

export const EQUIPMENT_ICON_OPTIONS: EquipmentIconOption[] = [
  DEFAULT_ICON,
  { key: 'pump', i18nKey: 'equipment.iconPump', color: '#0a84ff', glyph: 'M14 8.5C14 8.5 9.5 13 9.5 16.5a4.5 4.5 0 0 0 9 0C18.5 13 14 8.5 14 8.5z' },
  { key: 'fertilizer', i18nKey: 'equipment.iconFertilizer', color: '#ff9f43', glyph: 'M10 18c0-5 3.5-8.5 8-9 0 5-3.5 9-8 9zm0 0c2-2.5 4.5-4 7-5' },
  { key: 'valve', i18nKey: 'equipment.iconValve', color: '#a78bfa', glyph: 'M9 18h10M11 18l3-7 3 7M14 11V8' },
  { key: 'sensor', i18nKey: 'equipment.iconSensor', color: '#00d8ff', glyph: 'M9 14c2-3 3 3 5 0s3 3 5 0M9 18c2-3 3 3 5 0s3 3 5 0' },
  { key: 'greenhouse', i18nKey: 'equipment.iconGreenhouse', color: '#2dd4bf', glyph: 'M9 15.5 14 10.5l5 5V19H9zM14 19v-4' },
  { key: 'camera', i18nKey: 'equipment.iconCamera', color: '#f472b6', glyph: 'M10 14h8v6h-8zM12.5 14l1-1.8h1l1 1.8' },
  { key: 'energy', i18nKey: 'equipment.iconEnergy', color: '#fbbf24', glyph: 'M15 9l-4 7h3l-1 5 4-7h-3z' },
];

const PIN_PATH = 'M14 1C6.8 1 1 6.8 1 14c0 10 13 21 13 21s13-11 13-21C27 6.8 21.2 1 14 1Z';

export function resolveEquipmentIcon(key?: string | null): EquipmentIconOption {
  return EQUIPMENT_ICON_OPTIONS.find((item) => item.key === key) || DEFAULT_ICON;
}

/** 未配置图标时按类型编码稳定分配，避免存量类型全部使用同一个图标。 */
export function autoEquipmentIconKey(classCode?: string | null): string {
  if (!classCode) return DEFAULT_ICON.key;
  let hash = 0;
  for (let i = 0; i < classCode.length; i += 1) {
    hash = (hash * 31 + classCode.charCodeAt(i)) >>> 0;
  }
  const candidates = EQUIPMENT_ICON_OPTIONS.slice(1);
  return candidates[hash % candidates.length].key;
}

export function effectiveEquipmentIconKey(classCode?: string | null, configured?: string | null): string {
  if (configured && EQUIPMENT_ICON_OPTIONS.some((item) => item.key === configured)) return configured;
  return autoEquipmentIconKey(classCode);
}

export function equipmentIconSvg(key?: string | null): string {
  const icon = resolveEquipmentIcon(key);
  return `<svg xmlns="http://www.w3.org/2000/svg" width="28" height="36" viewBox="0 0 28 36"><path d="${PIN_PATH}" fill="${icon.color}" stroke="#E8F4FF" stroke-width="1.4"/><circle cx="14" cy="14" r="6.2" fill="#081527" fill-opacity=".85"/><path d="${icon.glyph}" fill="none" stroke="#ffffff" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round"/></svg>`;
}

export function equipmentIconDataUrl(key?: string | null): string {
  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(equipmentIconSvg(key))}`;
}
