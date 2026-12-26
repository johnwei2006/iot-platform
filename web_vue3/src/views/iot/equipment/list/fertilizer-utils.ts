import type { DeviceClassDict, DeviceCtrlEntity } from '@/api/iot/device';
import type { EquipmentDetail } from '@/api/iot/equipment';
import type { EquipmentDeviceRow, EquipmentSensorRow } from './page-props';

export type FertDeviceKey = 'waterValve' | 'stirMotor' | 'fertPump' | 'fertValve';
export type FertSensorKey = 'ec' | 'ph' | 'instantFlow' | 'totalFlow' | 'opening';

export interface FertRealtimeValue {
  value: number;
  unit?: string;
}

export type FertRealtimeMap = Record<string, FertRealtimeValue>;
export type FertDeviceStatus = Record<string, Pick<DeviceCtrlEntity, 'status' | 'online' | 'updateBy'> | null>;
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
  partName: string;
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
  partName: string;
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
  valveOpening: number | null;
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

// DeviceControlResponseProtocolService 将 0x1A 的 status 优先于 value 落库。
// 这类回执的 1/2 是开关码，不能把它们作为百分比写入开度对话框。
function deviceReading(row: EquipmentDeviceRow | undefined, statusMap: FertDeviceStatus,
  classMap: FertClassMap, translate: FertTranslate) {
  const entity = row?.entity;
  const empty = { online: false, on: false, opening: null, status: '--' };
  if (!entity || statusMap[entity.id] === null) return empty;
  const info = statusMap[entity.id] ?? entity;
  if ((info.online ?? entity.online) === 0) return { ...empty, status: translate('common.offline') };
  const raw = String(info.status ?? '').trim();
  const dict = classMap.get(entity.deviceClass || '');
  const fromFeedback = info.updateBy === 'protocol:0x1A';
  const proportional = deviceClassType(row).startsWith('90');
  const numeric = Number(raw);
  const isPosition = proportional && raw !== '' && numeric >= 0 && numeric <= 100
    && !(fromFeedback && (raw === '1' || raw === '2'));
  if (isPosition) return { online: true, on: numeric > 0, opening: numeric, status: `${numeric}%` };

  const on = raw === '1' || raw === 'ON' || raw === 'OPEN';
  const off = raw === '0' || raw === 'OFF' || raw === 'CLOSE' || (fromFeedback && raw === '2');
  const stopped = raw === 'STOP' || raw === '2' || raw === '4';
  let status = raw || '--';
  if (on) status = dict?.onName || translate('control.statusOn');
  else if (off) status = dict?.offName || translate('control.statusOff');
  else if (stopped) status = dict?.stopName || translate('control.statusStop');
  // 保留旧装备的数字量输出状态；明确的关闭和停止码不启动动画。
  const hasOutput = !off && !stopped && numeric > 0 && numeric <= 100;
  return { online: true, on: on || hasOutput, opening: null, status };
}

export function sensorValue(row: EquipmentSensorRow | undefined, realtime: FertRealtimeMap): number | null {
  const code = row?.sensorCode || row?.entity?.sensorCode;
  const value = code ? realtime[code]?.value : undefined;
  return typeof value === 'number' && Number.isFinite(value) ? value : null;
}

export function sensorUnit(row: EquipmentSensorRow | undefined, realtime: FertRealtimeMap): string {
  const code = row?.sensorCode || row?.entity?.sensorCode;
  if (code && realtime[code]?.unit) return realtime[code].unit as string;
  return row?.entity?.unit || '';
}

export function sensorOnline(row: EquipmentSensorRow | undefined, realtime: FertRealtimeMap): boolean {
  return sensorValue(row, realtime) !== null;
}

// 展平行仍携带所属部件；只按实例 ID 或唯一的部件类型找显示名，不改变指令目标。
function partName(detail: EquipmentDetail, row?: EquipmentDeviceRow | EquipmentSensorRow): string {
  if (!row) return '';
  const parts = detail.parts ?? [];
  const matches = parts.filter(({ part }) => row.partId
    ? part.id === row.partId
    : row.partClassCode && part.partClassCode === row.partClassCode);
  const part = matches.length === 1 ? matches[0].part : undefined;
  return part?.partName || part?.partClassCode || row.partClassCode || '';
}

function deviceSlot(
  detail: EquipmentDetail,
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
    name: row?.name || row?.entity?.deviceName || translate(`equipment.fertHmi.${key}`),
    code: row?.deviceCode || row?.entity?.deviceCode || '',
    ...deviceReading(row, statusMap, classMap, translate),
    applying: Boolean(row?.entity && applying.has(row.entity.id)),
    typeName: row?.typeName || '',
    partName: partName(detail, row),
  };
}

function sensorSlot(
  detail: EquipmentDetail,
  key: FertSensorKey,
  row: EquipmentSensorRow | undefined,
  realtime: FertRealtimeMap,
  fallbackName: string,
): FertSensorSlot {
  return {
    key,
    row,
    name: row?.name || row?.entity?.sensorName || fallbackName,
    code: row?.sensorCode || row?.entity?.sensorCode || '',
    value: sensorValue(row, realtime),
    unit: sensorUnit(row, realtime),
    online: sensorOnline(row, realtime),
    typeName: row?.typeName || '',
    partName: partName(detail, row),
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

  const devices = {
    waterValve: deviceSlot(page.detail, 'waterValve', waterValve, statusMap, classMap, applying, translate),
    stirMotor: deviceSlot(page.detail, 'stirMotor', stirMotor, statusMap, classMap, applying, translate),
    fertPump: deviceSlot(page.detail, 'fertPump', fertPump, statusMap, classMap, applying, translate),
    fertValve: deviceSlot(page.detail, 'fertValve', fertValve, statusMap, classMap, applying, translate),
  };
  const sensors = {
    ec: sensorSlot(page.detail, 'ec', ecSensor, realtime, 'EC'),
    ph: sensorSlot(page.detail, 'ph', phSensor, realtime, 'pH'),
    instantFlow: sensorSlot(page.detail, 'instantFlow', instantFlow, realtime, translate('equipment.fertHmi.instantFlow')),
    totalFlow: sensorSlot(page.detail, 'totalFlow', totalFlow, realtime, translate('equipment.fertHmi.totalFlow')),
    opening: sensorSlot(page.detail, 'opening', openingSensor, realtime, translate('equipment.fertHmi.openingSensor')),
  };
  const active = (slot: FertDeviceSlot) => slot.online && slot.on;
  const position = sensors.opening.value;
  const valveOpening = position !== null && position >= 0 && position <= 100
    ? position : devices.fertValve.opening;

  return {
    equipmentName: page.detail.equipment.name || page.detail.equipment.code || '--',
    equipmentCode: page.detail.equipment.code || '--',
    classCode: page.detail.equipment.classCode,
    lastRefresh,
    devices,
    sensors,
    extraSensors: page.sensors.filter((row) => !mappedSensors.includes(row)),
    extraDevices: page.devices.filter((row) => !mappedDevices.includes(row)),
    // 补水段表示加水阀开启，出肥段只在瞬时流量有正向读数时流动。
    waterFlow: active(devices.waterValve),
    mixFlow: (sensors.instantFlow.value ?? 0) > 0,
    stirRunning: active(devices.stirMotor),
    pumpRunning: active(devices.fertPump),
    valveOpening,
  };
}
