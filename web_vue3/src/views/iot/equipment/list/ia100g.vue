<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import { sendCommand, listControlLogs } from '@/api/iot/control';
import { listRealtime } from '@/api/iot/gateway';
import { listControlDevices, listDeviceClass, type DeviceClassDict } from '@/api/iot/device';
import { getSensorHistory, type SensorHistoryPoint } from '@/api/iot/sensor';
import { useUserStore } from '@/stores/modules/user';
import type { IaPartSensorSeries } from './ia100g-utils';
import type { DeviceEntry } from '@/types/kb';
import './ia100g-hmi.css';
import Ia100gHmi from './ia100g-hmi.vue';
import Ia100gDialogs from './ia100g-dialogs.vue';
import {
  buildIa100gModel,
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
const deviceStatus = ref<Record<string, { status?: string; online?: number }>>({});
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

async function refreshRealtime(): Promise<void> {
  try {
    const res = await listRealtime();
    const map: Record<string, { value: number; unit?: string }> = {};
    for (const status of res.data ?? []) {
      for (const sensor of status.sensors ?? []) {
        if (sensor.sensorCode) map[sensor.sensorCode] = { value: sensor.sensorValue, unit: sensor.unit };
      }
    }
    realtime.value = map;
    refreshAt();
  } catch (error) {
    console.error('[ia100g] 实时数据刷新失败:', error);
  }
}

async function refreshDeviceStatus(): Promise<void> {
  try {
    const res = await listControlDevices();
    for (const device of res.data ?? []) {
      if (!deviceStatus.value[device.id]) continue;
      const lockedUntil = controlLocks.get(device.id);
      if (lockedUntil && Date.now() < lockedUntil) continue;
      if (lockedUntil) controlLocks.delete(device.id);
      deviceStatus.value[device.id] = { status: device.status, online: device.online };
    }
  } catch (error) {
    console.error('[ia100g] 设备状态刷新失败:', error);
  }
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

async function waitForLog(deviceCode: string, logId?: string, row?: EquipmentDeviceRow, action?: string, value?: string): Promise<void> {
  for (let i = 0; i < 30; i += 1) {
    await delay(1000);
    try {
      const res = await listControlLogs({ deviceId: deviceCode });
      const logs = res.data ?? [];
      const target = logId ? logs.find((log) => log.id === logId) : logs[0];
      if (target && target.result !== 'PENDING') {
        let optimistic = false;
        if (target.result === 'SUCCESS') {
          if (row && action) {
            applyControlResult(row, action, value);
            optimistic = true;
          }
          ElMessage.success(t('equipment.ctrlSuccess'));
        } else if (target.result === 'TIMEOUT') ElMessage.warning(t('equipment.ctrlTimeout'));
        else ElMessage.error(`${t('equipment.ctrlFailed')}${target.detail ? `: ${target.detail}` : ''}`);
        if (!optimistic) void refreshDeviceStatus();
        return;
      }
    } catch (error) {
      console.error('[ia100g] 控制日志查询失败:', error);
    }
  }
  ElMessage.warning(t('equipment.ctrlTimeout'));
  void refreshDeviceStatus();
}

async function issue(row: EquipmentDeviceRow | undefined, action: string, value?: string): Promise<void> {
  if (!canControl.value || !row?.entity) return;
  const key = row.entity.id;
  if (applying.has(key)) return;
  applying.add(key);
  try {
    const res = await sendCommand([entryOf(row)], action, value);
    const first = res.data?.logs?.[0];
    if (first?.result === 'FAILED') {
      ElMessage.error(first.detail || t('control.commandNotSent'));
      return;
    }
    ElMessage.success(t('equipment.ctrlWaiting'));
    await waitForLog(row.entity.deviceCode, first?.id, row, action, value);
  } catch (error) {
    ElMessage.error((error as Error).message || t('control.issueFailed'));
  } finally {
    applying.delete(key);
  }
}

function slotRow(key: IaDeviceKey): EquipmentDeviceRow | undefined {
  return hmiModel.value.devices[key].row;
}

function onCommand(payload: { key: IaDeviceKey; action: string; value?: string }): void {
  void issue(slotRow(payload.key), payload.action, payload.value);
}

const historyVisible = ref(false);
const historyLoading = ref(false);
const historyPoints = ref<SensorHistoryPoint[]>([]);
const historySensor = ref<IaSensorSlot | null>(null);
const historyTitle = computed(() => historySensor.value?.name || historySensor.value?.code || '');
const historyUnit = computed(() => historySensor.value?.unit || '');

function openHistory(slot: IaSensorSlot): void {
  if (!slot.row?.entity) return;
  historySensor.value = slot;
  historyVisible.value = true;
  void loadHistory(slot);
}

async function loadHistory(slot: IaSensorSlot): Promise<void> {
  if (!slot.row?.entity) return;
  historyLoading.value = true;
  try {
    const to = Date.now();
    const res = await getSensorHistory(slot.row.entity.id, to - 24 * 3600 * 1000, to);
    historyPoints.value = res.data ?? [];
  } catch (error) {
    historyPoints.value = [];
    ElMessage.warning((error as Error).message || t('sensor.noHistoryData'));
  } finally {
    historyLoading.value = false;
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
  void issue(slotRow(setpointKey.value), meta.action, String(Math.round(setpointValue.value)));
}

const debugVisible = ref(false);
const infoVisible = ref(false);

onMounted(async () => {
  void refreshRealtime();
  pollTimer = window.setInterval(() => void refreshRealtime(), POLL_MS);
  for (const row of props.devices) {
    if (row.entity) deviceStatus.value[row.entity.id] = { status: row.entity.status, online: row.entity.online };
  }
  try {
    deviceClasses.value = (await listDeviceClass()).data ?? [];
  } catch (error) {
    console.error('[ia100g] 设备类型字典加载失败:', error);
    deviceClasses.value = [];
  }
});

onUnmounted(() => {
  if (pollTimer !== undefined) window.clearInterval(pollTimer);
});
</script>

<template>
  <div>
    <Ia100gHmi :model="hmiModel" :can-control="canControl"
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
