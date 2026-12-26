<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import { sendCommand, listControlLogs } from '@/api/iot/control';
import { listRealtime } from '@/api/iot/gateway';
import { listControlDevices, listDeviceClass, type DeviceClassDict } from '@/api/iot/device';
import { getSensorHistory, type SensorHistoryPoint } from '@/api/iot/sensor';
import { useUserStore } from '@/stores/modules/user';
import type { IaPartSensorSeries } from './ia100g-utils';
import type { ControlLog, DeviceEntry } from '@/types/kb';
import './ia100g-hmi.css';
import Ia100gHmi from './ia100g-hmi.vue';
import Ia100gDialogs from './ia100g-dialogs.vue';
import {
  buildIa100gModel,
  FLOW_SWITCHES,
  type IaDeviceStatus,
  type IaDeviceKey,
  type IaSensorSlot,
} from './ia100g-utils';
import type { EquipmentDeviceRow, EquipmentPersonalPageProps } from './page-props';

const props = defineProps<EquipmentPersonalPageProps>();
const { t } = useI18n();
const userStore = useUserStore();

const POLL_MS = 10_000;
const CONTROL_STATUS_TTL_MS = 30_000;
const CONTROL_PERMS = ['iot:control:issue', 'production:device_control:issue', 'iot:control:page', 'production:device_control:page'];
const canControl = computed(() => userStore.superAdmin || CONTROL_PERMS.some((perm) => userStore.perms.includes(perm)));

const realtime = ref<Record<string, { value: number; unit?: string }>>({});
const lastRefresh = ref('');
const deviceStatus = ref<IaDeviceStatus>({});
const refreshFailed = ref(false);
let refreshId = 0;
let refreshing = false;
let disposed = false;
let historyId = 0;
const deviceClasses = ref<DeviceClassDict[]>([]);
const applying = reactive(new Set<string>());
const controlLocks = new Map<string, number>();
let pollTimer: number | undefined;

const classMap = computed(() => new Map(deviceClasses.value.map((item) => [item.deviceClass, item])));
const hmiModel = computed(() => buildIa100gModel(
  { detail: props.detail, sensors: props.sensors, devices: props.devices },
  realtime.value,
  deviceStatus.value,
  classMap.value,
  applying,
  lastRefresh.value,
  ((key: string) => String(t(key))),
));

function refreshAt(): void {
  const date = new Date();
  const pad = (num: number) => String(num).padStart(2, '0');
  lastRefresh.value = `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}

// 整机和部件共用一份状态。传感器、控制设备同时读回，不让旧请求覆盖指令回执后的新一轮数据。
async function refreshRealtime(): Promise<void> {
  const id = ++refreshId;
  refreshing = true;
  const [readings, controls] = await Promise.allSettled([listRealtime(), listControlDevices()]);
  if (id !== refreshId) return;
  const map: typeof realtime.value = {};
  if (readings.status === 'fulfilled') {
    for (const gateway of readings.value.data ?? []) {
      if (gateway.status === 'OFFLINE') continue;
      for (const sensor of gateway.sensors ?? []) {
        if (sensor.sensorCode && Number.isFinite(sensor.sensorValue)) {
          map[sensor.sensorCode] = { value: sensor.sensorValue, unit: sensor.unit };
        }
      }
    }
  } else {
    console.error('[ia100g] 实时数据刷新失败:', readings.reason);
  }
  realtime.value = map;

  const next: IaDeviceStatus = {};
  const byId = new Map<string, IaDeviceStatus[string]>();
  if (controls.status === 'fulfilled') {
    for (const device of controls.value.data ?? []) {
      byId.set(device.id, { status: device.status, online: device.online, updateBy: device.updateBy });
    }
  } else {
    console.error('[ia100g] 设备状态刷新失败:', controls.reason);
  }
  for (const { entity } of props.devices) {
    if (!entity) continue;
    const lockedUntil = controlLocks.get(entity.id);
    if (lockedUntil && Date.now() < lockedUntil) {
      next[entity.id] = deviceStatus.value[entity.id];
    } else {
      controlLocks.delete(entity.id);
      next[entity.id] = byId.get(entity.id) ?? { online: 0 };
    }
  }
  deviceStatus.value = next;
  const noReadings = props.sensors.length > 0 && !props.sensors.some((row) => {
    const code = row.sensorCode || row.entity?.sensorCode;
    return code && map[code] !== undefined;
  });
  refreshFailed.value = noReadings || readings.status === 'rejected' || controls.status === 'rejected';
  if (!refreshFailed.value) refreshAt();
  refreshing = false;
}

function entryOf(row: EquipmentDeviceRow): DeviceEntry {
  const entity = row.entity!;
  return {
    deviceId: entity.deviceCode,
    nodeId: entity.nodeCode || undefined,
    channel: Number(entity.channel) || 1,
    deviceName: row.name || entity.deviceName || entity.deviceCode,
  };
}

function delay(ms: number): Promise<void> {
  return new Promise((resolve) => window.setTimeout(resolve, ms));
}

function applyControlResult(row: EquipmentDeviceRow, action: string, value?: string): void {
  if (!row.entity) return;
  const status = action === 'ON' || action.endsWith('_ON') || action === 'PID_AUTO' || action === 'MODE_AUTO'
    ? '1'
    : action === 'OFF' || action.endsWith('_OFF') || action === 'PID_MANUAL' || action === 'MODE_DEBUG'
      ? '0'
      : value ?? row.entity.status;
  deviceStatus.value[row.entity.id] = { status, online: 1 };
  controlLocks.set(row.entity.id, Date.now() + CONTROL_STATUS_TTL_MS);
}

async function waitForLog(deviceCode: string, first: ControlLog): Promise<ControlLog | undefined> {
  if (first.result !== 'PENDING') return first;
  const detail = props.detail;
  ElMessage.success(t('equipment.ctrlWaiting'));
  for (let i = 0; i < 30; i += 1) {
    await delay(1000);
    if (disposed || detail !== props.detail) return;
    try {
      const res = await listControlLogs({ deviceId: deviceCode });
      const target = res.data?.find((log) => log.id === first.id);
      if (target && target.result !== 'PENDING') return target;
    } catch (error) {
      console.error('[ia100g] 控制日志查询失败:', error);
    }
  }
}

async function issue(key: IaDeviceKey, action: string, value?: string): Promise<void> {
  const slot = hmiModel.value.devices[key];
  const row = slot.row;
  if (!canControl.value || !row?.entity || slot.applying) return;
  if (FLOW_SWITCHES.has(key) && action === 'ON' && !slot.online) return;
  if (key === 'ozonePower' && action === 'ON' && (!hmiModel.value.canStart || refreshFailed.value)) return;
  const detail = props.detail;
  const id = row.entity.id;
  applying.add(id);
  try {
    const res = await sendCommand([entryOf(row)], action, value);
    if (disposed || detail !== props.detail) return;
    const first = res.data?.logs?.[0];
    if (!first?.id) {
      ElMessage.error(first?.detail || t('control.commandNotSent'));
      return;
    }
    const target = await waitForLog(row.entity.deviceCode, first);
    if (disposed || detail !== props.detail) return;
    if (target?.result === 'SUCCESS') {
      ElMessage.success(t('equipment.ctrlSuccess'));
      // 流程设备不以请求值覆盖上报。模式和设定值仍沿用原有回执逻辑。
      if (!FLOW_SWITCHES.has(key)) {
        applyControlResult(row, action, value);
        return;
      }
    } else if (!target || target.result === 'TIMEOUT') {
      ElMessage.warning(t('equipment.ctrlTimeout'));
    } else {
      ElMessage.error(target.detail || t('equipment.ctrlFailed'));
    }
    await refreshRealtime();
  } catch (error) {
    if (!disposed && detail === props.detail) ElMessage.error((error as Error).message || t('control.issueFailed'));
  } finally {
    applying.delete(id);
  }
}

function onCommand(payload: { key: IaDeviceKey; action: string; value?: string }): void {
  void issue(payload.key, payload.action, payload.value);
}

const historyVisible = ref(false);
const historyLoading = ref(false);
const historyPoints = ref<SensorHistoryPoint[]>([]);
const historySensor = ref<IaSensorSlot | null>(null);
const historyTitle = computed(() => historySensor.value?.name || historySensor.value?.code || '');
const historyUnit = computed(() => historySensor.value?.unit || '');

function openHistory(slot: IaSensorSlot): void {
  if (!slot.row?.entity) return;
  historyPoints.value = [];
  historySensor.value = slot;
  historyVisible.value = true;
  void loadHistory(slot);
}

async function loadHistory(slot: IaSensorSlot): Promise<void> {
  if (!slot.row?.entity) return;
  const request = ++historyId;
  historyLoading.value = true;
  try {
    const to = Date.now();
    const res = await getSensorHistory(slot.row.entity.id, to - 24 * 3600 * 1000, to);
    if (request === historyId) historyPoints.value = res.data ?? [];
  } catch (error) {
    if (request !== historyId) return;
    historyPoints.value = [];
    ElMessage.warning((error as Error).message || t('sensor.noHistoryData'));
  } finally {
    if (request === historyId) historyLoading.value = false;
  }
}

function refreshHistory(): void {
  if (historySensor.value) void loadHistory(historySensor.value);
}

interface PartSensorRef { id: string; name: string; code: string; unit: string }

const PART_COLORS = ['#0ea5e9', '#f59e0b', '#10b981', '#ef4444', '#8b5cf6', '#06b6d4', '#f97316', '#84cc16', '#ec4899', '#6366f1'];
const partDataVisible = ref(false);
const partDataLoading = ref(false);
const partDataTitle = ref('');
const partSeries = ref<IaPartSensorSeries[]>([]);
let lastPartSensors: PartSensorRef[] = [];

function onOpenPartData(payload: { name: string; code: string; sensors: PartSensorRef[] }): void {
  partDataTitle.value = payload.name;
  lastPartSensors = payload.sensors;
  partDataVisible.value = true;
  void loadPartData(payload.sensors);
}

async function loadPartData(sensors: PartSensorRef[]): Promise<void> {
  partDataLoading.value = true;
  try {
    const to = Date.now();
    const results = await Promise.allSettled(
      sensors.map(async (sensor) => ({
        sensor,
        points: (await getSensorHistory(sensor.id, to - 24 * 3600 * 1000, to)).data ?? [],
      })),
    );
    partSeries.value = results.flatMap((result, index) => {
      if (result.status !== 'fulfilled' || !result.value.points.length) return [];
      const { sensor, points } = result.value;
      return [{
        name: sensor.name,
        code: sensor.code,
        unit: sensor.unit,
        color: PART_COLORS[index % PART_COLORS.length],
        points: points.map((point) => ({ ts: point.ts, value: point.senval })),
      }];
    });
  } catch (error) {
    partSeries.value = [];
    ElMessage.warning((error as Error).message || t('sensor.noHistoryData'));
  } finally {
    partDataLoading.value = false;
  }
}

function refreshPartData(): void {
  if (lastPartSensors.length) void loadPartData(lastPartSensors);
}

const setpointVisible = ref(false);
const setpointKey = ref<IaDeviceKey>('ozoneSetpoint');
const setpointTitle = ref('');
const setpointValue = ref(0);
const setpointMin = ref(0);
const setpointMax = ref(220);
const setpointUnit = ref('mg/L');

const SETPOINT_META: Record<string, { action: string; min: number; max: number; unit: string }> = {
  ozoneSetpoint: { action: 'SET_OZONE', min: 0, max: 220, unit: 'mg/L' },
  currentSetpoint: { action: 'SET_CURRENT', min: 0, max: 100, unit: 'A' },
  coolTempSetpoint: { action: 'SET_COOL_TEMP', min: 5, max: 40, unit: '℃' },
};

function openSetpoint(key: IaDeviceKey): void {
  if (!canControl.value) return;
  const slot = hmiModel.value.devices[key];
  if (!slot.row?.entity) return;
  const meta = SETPOINT_META[key];
  setpointKey.value = key;
  setpointTitle.value = slot.name;
  setpointMin.value = meta.min;
  setpointMax.value = meta.max;
  setpointUnit.value = meta.unit;
  setpointValue.value = Number(slot.status) || (key === 'ozoneSetpoint' ? 150 : key === 'coolTempSetpoint' ? 15 : 0);
  setpointVisible.value = true;
}

function submitSetpoint(): void {
  const meta = SETPOINT_META[setpointKey.value];
  setpointVisible.value = false;
  void issue(setpointKey.value, meta.action, String(Math.round(setpointValue.value)));
}

const debugVisible = ref(false);
const infoVisible = ref(false);

watch(() => props.detail, () => {
  ++historyId;
  historyVisible.value = partDataVisible.value = setpointVisible.value = false;
  debugVisible.value = infoVisible.value = false;
  controlLocks.clear();
  lastRefresh.value = '';
  realtime.value = {};
  deviceStatus.value = {};
  refreshFailed.value = false;
  void refreshRealtime();
}, { immediate: true });

onMounted(async () => {
  pollTimer = window.setInterval(() => {
    if (!refreshing) void refreshRealtime();
  }, POLL_MS);
  try {
    deviceClasses.value = (await listDeviceClass()).data ?? [];
  } catch (error) {
    console.error('[ia100g] 设备类型字典加载失败:', error);
    deviceClasses.value = [];
  }
});

onUnmounted(() => {
  disposed = true;
  ++historyId;
  ++refreshId;
  if (pollTimer !== undefined) window.clearInterval(pollTimer);
});
</script>

<template>
  <div>
    <Ia100gHmi :model="hmiModel" :refresh-failed="refreshFailed" :can-control="canControl"
      @refresh="refreshRealtime" @command="onCommand" @open-history="openHistory"
      @open-setpoint="openSetpoint" @open-debug="debugVisible = true" @open-info="infoVisible = true"
      @open-part-data="onOpenPartData" />
    <Ia100gDialogs
      v-model:history-visible="historyVisible" :history-title="historyTitle"
      :history-points="historyPoints" :history-unit="historyUnit" :history-loading="historyLoading"
      v-model:setpoint-visible="setpointVisible" v-model:setpoint-value="setpointValue"
      :setpoint-title="setpointTitle" :setpoint-min="setpointMin" :setpoint-max="setpointMax"
      :setpoint-unit="setpointUnit" :debug-visible="debugVisible" @update:debug-visible="debugVisible = $event"
      :info-visible="infoVisible" @update:info-visible="infoVisible = $event"
      v-model:part-data-visible="partDataVisible" :part-data-title="partDataTitle"
      :part-data-loading="partDataLoading" :part-series="partSeries"
      @refresh-part-data="refreshPartData"
      @submit-setpoint="submitSetpoint" @refresh-history="refreshHistory"
      @debug-command="(payload) => onCommand(payload)" />
  </div>
</template>
