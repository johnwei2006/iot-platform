import type { DeviceClassDict } from '@/api/iot/device';
import type { EquipmentDetail, EquipmentPartDetail } from '@/api/iot/equipment';
import type { EquipmentDeviceRow, EquipmentSensorRow } from './page-props';

export type IaSensorKey =
  | 'ozoneConcentration' | 'ozoneOutput' | 'workingCurrent'
  | 'oxygenConcentration' | 'oxygenFlow' | 'oxygenPressure'
  | 'coolInTemp' | 'coolOutTemp' | 'coolFlow' | 'coolPressure' | 'waterFlowSwitch'
  | 'envTemp' | 'envHumidity'
  | 'powerVoltage' | 'powerCurrent' | 'powerFrequency' | 'powerPower'
  | 'runStatus' | 'runtimeHours';

export type IaDeviceKey =
  | 'ozonePower' | 'oxygenGen' | 'cooler' | 'fan'
  | 'workMode' | 'pidMode' | 'ozoneSetpoint' | 'currentSetpoint' | 'coolTempSetpoint'
  | 'alarmSilence' | 'alarmClear' | 'debugEntry';

export interface IaRealtimeValue { value: number; unit?: string }
export type IaRealtimeMap = Record<string, IaRealtimeValue>;
export type IaDeviceStatus = Record<string, { status?: string; online?: number; updateBy?: string }>;
export const FLOW_SWITCHES: ReadonlySet<IaDeviceKey> = new Set(['ozonePower', 'oxygenGen', 'cooler']);
export type IaClassMap = Map<string, DeviceClassDict>;
export type IaTranslate = (key: string) => string;

export interface IaSensorSlot {
  key: IaSensorKey;
  row?: EquipmentSensorRow;
  name: string;
  code: string;
  value: number | null;
  unit: string;
  online: boolean;
}

export interface IaDeviceSlot {
  key: IaDeviceKey;
  row?: EquipmentDeviceRow;
  name: string;
  code: string;
  status: string;
  on: boolean;
  online: boolean;
  applying: boolean;
}

export interface IaAlarm {
  key: string;
  text: string;
  severe: boolean;
}

/** 未匹配已知槽位 key 的成员兜底展示（不可控，仅显示实时值） */
export interface IaExtraSensor {
  name: string;
  code: string;
  value: number | null;
  unit: string;
}

export interface IaExtraDevice {
  name: string;
  code: string;
}

/** 部件「数据」弹窗的单传感器历史序列（按钮切换显示） */
export interface IaPartSensorSeries {
  name: string;
  code: string;
  unit: string;
  color: string;
  points: { ts: number; value: number }[];
}

/** 部件面板：按装备部件实例聚合的传感器/控制设备展示与操作 */
export interface IaPartGroup {
  partClassCode: string;
  partName: string;
  seq: number;
  sensors: IaSensorSlot[];
  devices: IaDeviceSlot[];
  extraSensors: IaExtraSensor[];
  extraDevices: IaExtraDevice[];
}

export interface IaHmiModel {
  equipmentName: string;
  equipmentCode: string;
  classCode: string;
  lastRefresh: string;
  sensors: Record<IaSensorKey, IaSensorSlot>;
  devices: Record<IaDeviceKey, IaDeviceSlot>;
  parts: IaPartGroup[];
  mode: string;
  pidOn: boolean;
  severeAlarm: boolean;
  canStart: boolean;
  highOzone: boolean;
  modeLocked: boolean;
  alarms: IaAlarm[];
}

export interface IaPageData {
  detail: EquipmentDetail;
  sensors: EquipmentSensorRow[];
  devices: EquipmentDeviceRow[];
}

const SENSOR_NAMES: Record<IaSensorKey, string> = {
  ozoneConcentration: '臭氧浓度',
  ozoneOutput: '臭氧产量',
  workingCurrent: '工作电流',
  oxygenConcentration: '氧气浓度',
  oxygenFlow: '氧气流量',
  oxygenPressure: '氧气压力',
  coolInTemp: '冷水进水温度',
  coolOutTemp: '冷水出水温度',
  coolFlow: '冷却水流量',
  coolPressure: '冷却水压力',
  waterFlowSwitch: '水流开关',
  envTemp: '环境温度',
  envHumidity: '环境湿度',
  powerVoltage: '电源电压',
  powerCurrent: '电源电流',
  powerFrequency: '电源频率',
  powerPower: '功率',
  runStatus: '运行状态',
  runtimeHours: '累计运行',
};

const DEVICE_NAMES: Record<IaDeviceKey, string> = {
  ozonePower: '臭氧发生器电源',
  oxygenGen: '制氧机',
  cooler: '冷水机',
  fan: '风扇',
  workMode: '工作模式',
  pidMode: 'PID 控制',
  ozoneSetpoint: '臭氧浓度设定',
  currentSetpoint: '工作电流设定',
  coolTempSetpoint: '冷水温度设定',
  alarmSilence: '消音',
  alarmClear: '清除报警',
  debugEntry: '单机调试',
};

/** 行 → 已知槽位 key 反查（名称或编码后缀匹配），供部件面板分组使用 */
function sensorKeyOf(row: EquipmentSensorRow): IaSensorKey | undefined {
  return (Object.keys(SENSOR_NAMES) as IaSensorKey[]).find((key) => row.name === SENSOR_NAMES[key]
    || row.sensorCode?.endsWith(`_${key}`)
    || row.entity?.sensorCode?.endsWith(`_${key}`));
}

function deviceKeyOf(row: EquipmentDeviceRow): IaDeviceKey | undefined {
  return (Object.keys(DEVICE_NAMES) as IaDeviceKey[]).find((key) => row.name === DEVICE_NAMES[key]
    || row.deviceCode?.endsWith(`_${key}`)
    || row.entity?.deviceCode?.endsWith(`_${key}`));
}

function sensorOf(rows: EquipmentSensorRow[], key: IaSensorKey): EquipmentSensorRow | undefined {
  return rows.find((row) => sensorKeyOf(row) === key);
}

function deviceOf(rows: EquipmentDeviceRow[], key: IaDeviceKey): EquipmentDeviceRow | undefined {
  return rows.find((row) => deviceKeyOf(row) === key);
}

function valueOf(row: EquipmentSensorRow | undefined, realtime: IaRealtimeMap): number | null {
  const code = row?.sensorCode || row?.entity?.sensorCode;
  return code && realtime[code] !== undefined ? realtime[code].value : null;
}

function unitOf(row: EquipmentSensorRow | undefined, realtime: IaRealtimeMap): string {
  const code = row?.sensorCode || row?.entity?.sensorCode;
  if (code && realtime[code]?.unit) return realtime[code].unit as string;
  return row?.entity?.unit || '';
}

function sensorSlot(key: IaSensorKey, row: EquipmentSensorRow | undefined, realtime: IaRealtimeMap): IaSensorSlot {
  return {
    key,
    row,
    name: row?.name || SENSOR_NAMES[key],
    code: row?.sensorCode || row?.entity?.sensorCode || '',
    value: valueOf(row, realtime),
    unit: unitOf(row, realtime),
    online: valueOf(row, realtime) !== null,
  };
}

function isOn(row: EquipmentDeviceRow | undefined, statusMap: IaDeviceStatus): boolean {
  if (!row?.entity) return false;
  const status = statusMap[row.entity.id]?.status ?? row.entity.status;
  return status === '1' || status === 'ON' || status === 'OPEN' || (Number(status) > 0 && Number(status) <= 100);
}

function statusText(row: EquipmentDeviceRow | undefined, statusMap: IaDeviceStatus, classMap: IaClassMap, translate: IaTranslate): string {
  if (!row?.entity) return '--';
  const info = statusMap[row.entity.id];
  if ((info?.online ?? row.entity.online) === 0) return translate('common.offline');
  const status = info?.status ?? row.entity.status;
  const dict = classMap.get(row.entity.deviceClass || '');
  if (status === '1' || status === 'ON' || status === 'OPEN') return dict?.onName || translate('control.statusOn');
  if (status === '0' || status === 'OFF' || status === 'CLOSE') return dict?.offName || translate('control.statusOff');
  if (status === '2' && (info ?? row.entity).updateBy === 'protocol:0x1A') return dict?.offName || translate('control.statusOff');
  if (status === '2' || status === 'STOP') return dict?.stopName || translate('control.statusStop');
  return status || '--';
}

function deviceSlot(
  key: IaDeviceKey,
  row: EquipmentDeviceRow | undefined,
  statusMap: IaDeviceStatus,
  classMap: IaClassMap,
  applying: Set<string>,
  translate: IaTranslate,
): IaDeviceSlot {
  const info = row?.entity && (statusMap[row.entity.id] ?? row.entity);
  const online = !!info && info.online !== 0;
  // 三个流程开关只认实际开启码，不能把 0x1A 的关状态 2 当作 2% 开度。
  const on = FLOW_SWITCHES.has(key)
    ? online && ['1', 'ON', 'OPEN'].includes(info?.status ?? '')
    : isOn(row, statusMap);
  return {
    key,
    row,
    name: row?.name || DEVICE_NAMES[key],
    code: row?.deviceCode || '',
    status: statusText(row, statusMap, classMap, translate),
    on,
    online,
    applying: Boolean(row?.entity && applying.has(row.entity.id)),
  };
}

/**
 * 按装备部件实例聚合面板：行优先按 partId 归组，兜底 partClassCode，
 * 再兜底主机（IA100G01）或第一个部件；部件缺失时全部行归入一个主机组。
 */
export function buildPartGroups(
  page: IaPageData,
  realtime: IaRealtimeMap,
  statusMap: IaDeviceStatus,
  classMap: IaClassMap,
  applying: Set<string>,
  translate: IaTranslate,
): IaPartGroup[] {
  const newGroup = (partClassCode: string, partName: string, seq: number): IaPartGroup => ({
    partClassCode, partName, seq, sensors: [], devices: [], extraSensors: [], extraDevices: [],
  });

  const parts = [...(page.detail.parts ?? [])]
    .sort((a, b) => (a.part.seq ?? 0) - (b.part.seq ?? 0));
  if (!parts.length) {
    const group = newGroup('IA100G01', translate('equipment.ia100gHmi.hostSection'), 1);
    for (const row of page.sensors) {
      const key = sensorKeyOf(row);
      if (key) group.sensors.push(sensorSlot(key, row, realtime));
      else group.extraSensors.push({
        name: row.name || row.sensorCode || '--', code: row.sensorCode || '',
        value: valueOf(row, realtime), unit: unitOf(row, realtime),
      });
    }
    for (const row of page.devices) {
      const key = deviceKeyOf(row);
      if (key) group.devices.push(deviceSlot(key, row, statusMap, classMap, applying, translate));
      else group.extraDevices.push({ name: row.name || row.deviceCode || '--', code: row.deviceCode || '' });
    }
    return [group];
  }

  const byId = new Map<string, EquipmentPartDetail>();
  const byClass = new Map<string, EquipmentPartDetail>();
  for (const part of parts) {
    if (part.part.id) byId.set(part.part.id, part);
    byClass.set(part.part.partClassCode, part);
  }
  const fallbackPart = parts.find((part) => part.part.partClassCode === 'IA100G01') ?? parts[0];
  const resolvePart = (row: { partId?: string; partClassCode?: string }): EquipmentPartDetail => {
    if (row.partId && byId.has(row.partId)) return byId.get(row.partId)!;
    if (row.partClassCode && byClass.has(row.partClassCode)) return byClass.get(row.partClassCode)!;
    return fallbackPart;
  };

  const groups = new Map<EquipmentPartDetail, IaPartGroup>();
  for (const part of parts) {
    groups.set(part, newGroup(
      part.part.partClassCode,
      part.part.partName || part.part.partClassCode,
      part.part.seq ?? 0,
    ));
  }

  for (const row of page.sensors) {
    const group = groups.get(resolvePart(row))!;
    const key = sensorKeyOf(row);
    if (key) group.sensors.push(sensorSlot(key, row, realtime));
    else group.extraSensors.push({
      name: row.name || row.sensorCode || '--', code: row.sensorCode || '',
      value: valueOf(row, realtime), unit: unitOf(row, realtime),
    });
  }
  for (const row of page.devices) {
    const group = groups.get(resolvePart(row))!;
    const key = deviceKeyOf(row);
    if (key) group.devices.push(deviceSlot(key, row, statusMap, classMap, applying, translate));
    else group.extraDevices.push({ name: row.name || row.deviceCode || '--', code: row.deviceCode || '' });
  }

  const result = [...groups.values()];
  for (const group of result) {
    group.sensors.sort((a, b) => (a.row?.seq ?? 0) - (b.row?.seq ?? 0));
    group.devices.sort((a, b) => (a.row?.seq ?? 0) - (b.row?.seq ?? 0));
  }
  return result;
}

export function buildIa100gModel(
  page: IaPageData,
  realtime: IaRealtimeMap,
  statusMap: IaDeviceStatus,
  classMap: IaClassMap,
  applying: Set<string>,
  lastRefresh: string,
  translate: IaTranslate,
): IaHmiModel {
  const sensors = {} as Record<IaSensorKey, IaSensorSlot>;
  for (const key of Object.keys(SENSOR_NAMES) as IaSensorKey[]) {
    sensors[key] = sensorSlot(key, sensorOf(page.sensors, key), realtime);
  }
  const devices = {} as Record<IaDeviceKey, IaDeviceSlot>;
  for (const key of Object.keys(DEVICE_NAMES) as IaDeviceKey[]) {
    devices[key] = deviceSlot(key, deviceOf(page.devices, key), statusMap, classMap, applying, translate);
  }

  const num = (key: IaSensorKey) => sensors[key].value;
  const alarms: IaAlarm[] = [];
  let severeAlarm = false;
  const check = (key: IaSensorKey, severe: boolean, limit: number, above: boolean, label: string) => {
    const value = num(key);
    if (value !== null && (above ? value > limit : value < limit)) {
      alarms.push({ key, severe, text: `${label} ${value}${sensors[key].unit}` });
      if (severe) severeAlarm = true;
    }
  };
  check('envTemp', true, 45, true, translate('equipment.ia100gHmi.envTemp'));
  check('envHumidity', true, 85, true, translate('equipment.ia100gHmi.envHumidity'));
  check('oxygenConcentration', false, 90, false, translate('equipment.ia100gHmi.oxygenConcentration'));
  check('ozoneConcentration', false, 220, true, translate('equipment.ia100gHmi.ozoneConcentration'));
  check('coolOutTemp', false, 40, true, translate('equipment.ia100gHmi.coolOutTemp'));
  const waterFlow = num('waterFlowSwitch');
  if (waterFlow !== null && waterFlow === 0) {
    alarms.push({ key: 'waterFlowSwitch', severe: true, text: translate('equipment.ia100gHmi.waterFlowAlarm') });
    severeAlarm = true;
  }

  const modeValue = devices.workMode.status;
  const mode = modeValue.includes('调试') ? 'DEBUG' : modeValue.includes('循环') ? 'CYCLE' : modeValue.includes('定时') ? 'TIMER' : 'AUTO';
  const ozone = num('ozoneConcentration');
  return {
    equipmentName: page.detail.equipment.name || page.detail.equipment.code || '--',
    equipmentCode: page.detail.equipment.code || '--',
    classCode: page.detail.equipment.classCode,
    lastRefresh,
    sensors,
    devices,
    parts: buildPartGroups(page, realtime, statusMap, classMap, applying, translate),
    mode,
    pidOn: devices.pidMode.on,
    severeAlarm,
    canStart: !severeAlarm,
    highOzone: ozone !== null && ozone > 55,
    modeLocked: devices.ozonePower.on || devices.oxygenGen.on || devices.cooler.on || devices.fan.on,
    alarms,
  };
}

export function formatSensor(slot: IaSensorSlot): string {
  if (slot.value === null || !slot.online) return '--';
  const text = Number.isInteger(slot.value) ? String(slot.value) : slot.value.toFixed(2);
  return slot.unit ? `${text} ${slot.unit}` : text;
}
