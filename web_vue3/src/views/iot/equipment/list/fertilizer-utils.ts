import type { DeviceClassDict } from '@/api/iot/device';
import type { EquipmentDetail } from '@/api/iot/equipment';
import type { EquipmentDeviceRow, EquipmentSensorRow } from './page-props';

export type FertDeviceKey = 'waterValve' | 'stirMotor' | 'fertPump' | 'fertValve';
export type FertSensorKey = 'ec' | 'ph' | 'instantFlow' | 'totalFlow' | 'opening';

export interface FertRealtimeValue {
  value: number;
  unit?: string;
}

export type FertRealtimeMap = Record<string, FertRealtimeValue>;
export type FertDeviceStatus = Record<string, { status?: string; online?: number }>;
export type FertClassMap = Map<string, DeviceClassDict>;
export type FertTranslate = (key: string) => string;

export interface FertDeviceSlot {
  key: FertDeviceKey;
  row?: EquipmentDeviceRow;
  name: string;
  code: string;
  status: string;
  on: boolean;
  opening: number | null;
  applying: boolean;
  online: boolean;
  typeName: string;
}

export interface FertSensorSlot {
  key: FertSensorKey;
  row?: EquipmentSensorRow;
  name: string;
  code: string;
  value: number | null;
  unit: string;
  online: boolean;
  typeName: string;
}

export interface FertHmiModel {
  equipmentName: string;
  equipmentCode: string;
  classCode: string;
  lastRefresh: string;
  devices: Record<FertDeviceKey, FertDeviceSlot>;
  sensors: Record<FertSensorKey, FertSensorSlot>;
  extraSensors: EquipmentSensorRow[];
  extraDevices: EquipmentDeviceRow[];
  waterFlow: boolean;
  mixFlow: boolean;
  stirRunning: boolean;
  pumpRunning: boolean;
}

export interface FertPageData {
  detail: EquipmentDetail;
  sensors: EquipmentSensorRow[];
  devices: EquipmentDeviceRow[];
}

export function sensorClassType(row?: EquipmentSensorRow): string {
  return row?.classType || row?.entity?.sensorClassType || '';
}

export function deviceClassType(row?: EquipmentDeviceRow): string {
  return row?.classType || row?.entity?.deviceClassType || '';
}

export function findSensor(rows: EquipmentSensorRow[], match: (type: string) => boolean): EquipmentSensorRow | undefined {
  return rows.find((row) => match(sensorClassType(row)));
}

export function findDevice(rows: EquipmentDeviceRow[], match: (type: string) => boolean): EquipmentDeviceRow | undefined {
  return rows.find((row) => match(deviceClassType(row)));
}

export function isDeviceOn(row: EquipmentDeviceRow | undefined, statusMap: FertDeviceStatus): boolean {
  if (!row?.entity) return false;
  const status = statusMap[row.entity.id]?.status ?? row.entity.status;
  const numeric = Number(status);
  return status === '1' || status === 'ON' || status === 'OPEN' || (numeric > 0 && numeric <= 100);
}

export function openingValue(row: EquipmentDeviceRow | undefined, statusMap: FertDeviceStatus): number | null {
  if (!row?.entity) return null;
  const status = statusMap[row.entity.id]?.status ?? row.entity.status;
  const numeric = Number(status);
  return numeric >= 0 && numeric <= 100 ? numeric : null;
}

export function deviceStatusText(
  row: EquipmentDeviceRow | undefined,
  statusMap: FertDeviceStatus,
  classMap: FertClassMap,
  translate: FertTranslate,
): string {
  if (!row?.entity) return '--';
  const info = statusMap[row.entity.id];
  const online = info?.online ?? row.entity.online;
  if (online === 0) return translate('common.offline');
  const status = info?.status ?? row.entity.status;
  const dict = classMap.get(row.entity.deviceClass || '');
  if (status === '1' || status === 'ON' || status === 'OPEN') return dict?.onName || translate('control.statusOn');
  if (status === '0' || status === 'OFF' || status === 'CLOSE') return dict?.offName || translate('control.statusOff');
  if (status === '2' || status === 'STOP') return dict?.stopName || translate('control.statusStop');
  const numeric = Number(status);
  if (numeric > 0 && numeric <= 100) return `${numeric}%`;
  return status || '--';
}

export function sensorValue(row: EquipmentSensorRow | undefined, realtime: FertRealtimeMap): number | null {
  const code = row?.sensorCode;
  return code && realtime[code] !== undefined ? realtime[code].value : null;
}

export function sensorUnit(row: EquipmentSensorRow | undefined, realtime: FertRealtimeMap): string {
  const code = row?.sensorCode;
  if (code && realtime[code]?.unit) return realtime[code].unit as string;
  return row?.entity?.unit || '';
}

export function sensorOnline(row: EquipmentSensorRow | undefined, realtime: FertRealtimeMap): boolean {
  return Boolean(row?.sensorCode && realtime[row.sensorCode] !== undefined);
}

function deviceSlot(
  key: FertDeviceKey,
  row: EquipmentDeviceRow | undefined,
  statusMap: FertDeviceStatus,
  classMap: FertClassMap,
  applying: Set<string>,
  translate: FertTranslate,
): FertDeviceSlot {
  return {
    key,
    row,
    name: row?.name || row?.entity?.deviceName || row?.deviceCode || '--',
    code: row?.deviceCode || '',
    status: deviceStatusText(row, statusMap, classMap, translate),
    on: isDeviceOn(row, statusMap),
    opening: openingValue(row, statusMap),
    applying: Boolean(row?.entity && applying.has(row.entity.id)),
    online: row?.entity ? (statusMap[row.entity.id]?.online ?? row.entity.online) !== 0 : false,
    typeName: row?.typeName || '',
  };
}

function sensorSlot(
  key: FertSensorKey,
  row: EquipmentSensorRow | undefined,
  realtime: FertRealtimeMap,
  fallbackName: string,
): FertSensorSlot {
  return {
    key,
    row,
    name: row?.name || fallbackName,
    code: row?.sensorCode || '',
    value: sensorValue(row, realtime),
    unit: sensorUnit(row, realtime),
    online: sensorOnline(row, realtime),
    typeName: row?.typeName || '',
  };
}

export function buildFertilizerModel(
  page: FertPageData,
  realtime: FertRealtimeMap,
  statusMap: FertDeviceStatus,
  classMap: FertClassMap,
  applying: Set<string>,
  lastRefresh: string,
  translate: FertTranslate,
): FertHmiModel {
  const waterValve = findDevice(page.devices, (type) => type.startsWith('63'));
  const stirMotor = findDevice(page.devices, (type) => type.startsWith('64'));
  const fertPump = findDevice(page.devices, (type) => type.startsWith('65'));
  const fertValve = findDevice(page.devices, (type) => type.startsWith('90'));
  const openingSensor = findSensor(page.sensors, (type) => type === '9002');
  const ecSensor = findSensor(page.sensors, (type) => type === '1401');
  const phSensor = findSensor(page.sensors, (type) => type === '1501');
  const instantFlow = findSensor(page.sensors, (type) => type.startsWith('43'));
  const totalFlow = findSensor(page.sensors, (type) => type.startsWith('44'));
  const mappedSensors = [openingSensor, ecSensor, phSensor, instantFlow, totalFlow].filter(Boolean);
  const mappedDevices = [waterValve, stirMotor, fertPump, fertValve].filter(Boolean);

  return {
    equipmentName: page.detail.equipment.name || page.detail.equipment.code || '--',
    equipmentCode: page.detail.equipment.code || '--',
    classCode: page.detail.equipment.classCode,
    lastRefresh,
    devices: {
      waterValve: deviceSlot('waterValve', waterValve, statusMap, classMap, applying, translate),
      stirMotor: deviceSlot('stirMotor', stirMotor, statusMap, classMap, applying, translate),
      fertPump: deviceSlot('fertPump', fertPump, statusMap, classMap, applying, translate),
      fertValve: deviceSlot('fertValve', fertValve, statusMap, classMap, applying, translate),
    },
    sensors: {
      ec: sensorSlot('ec', ecSensor, realtime, 'EC'),
      ph: sensorSlot('ph', phSensor, realtime, 'pH'),
      instantFlow: sensorSlot('instantFlow', instantFlow, realtime, translate('equipment.fertHmi.instantFlow')),
      totalFlow: sensorSlot('totalFlow', totalFlow, realtime, translate('equipment.fertHmi.totalFlow')),
      opening: sensorSlot('opening', openingSensor, realtime, translate('equipment.fertHmi.openingSensor')),
    },
    extraSensors: page.sensors.filter((row) => !mappedSensors.includes(row)),
    extraDevices: page.devices.filter((row) => !mappedDevices.includes(row)),
    waterFlow: isDeviceOn(waterValve, statusMap),
    mixFlow: isDeviceOn(fertValve, statusMap) || (openingValue(fertValve, statusMap) ?? 0) > 0,
    stirRunning: isDeviceOn(stirMotor, statusMap),
    pumpRunning: isDeviceOn(fertPump, statusMap),
  };
}
