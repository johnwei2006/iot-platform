<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import { sendCommand, listControlLogs } from '@/api/iot/control';
import { listRealtime } from '@/api/iot/gateway';
import { listControlDevices, listDeviceClass, type DeviceClassDict } from '@/api/iot/device';
import { getSensorHistory, type SensorHistoryPoint } from '@/api/iot/sensor';
import { useUserStore } from '@/stores/modules/user';
import type { DeviceEntry } from '@/types/kb';
import './fertilizer-hmi.css';
import FertilizerHmi from './fertilizer-hmi.vue';
import FertilizerDialogs from './fertilizer-dialogs.vue';
import { buildFertilizerModel, type FertDeviceSlot, type FertSensorSlot, type FertTranslate } from './fertilizer-utils';
import type { EquipmentDeviceRow, EquipmentPersonalPageProps, EquipmentSensorRow } from './page-props';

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
const hmiModel = computed(() => buildFertilizerModel(
  { detail: props.detail, sensors: props.sensors, devices: props.devices },
  realtime.value,
  deviceStatus.value,
  classMap.value,
  applying,
  lastRefresh.value,
  ((key: string) => String(t(key))) as FertTranslate,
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
    console.error('[fertilizer] 实时数据刷新失败:', error);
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
    console.error('[fertilizer] 设备状态刷新失败:', error);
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
  const status = action === 'ON' ? '1' : action === 'OFF' ? '0' : value ?? row.entity.status;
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
      console.error('[fertilizer] 控制日志查询失败:', error);
    }
  }
  ElMessage.warning(t('equipment.ctrlTimeout'));
  void refreshDeviceStatus();
}

async function issue(row: EquipmentDeviceRow, action: string, value?: string): Promise<void> {
  if (!row.entity) return;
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

function toggleFromSlot(slot: FertDeviceSlot): void {
  if (!canControl.value) return;
  void issue(slot.row!, slot.on ? 'OFF' : 'ON');
}

const levelDialog = ref(false);
const levelInput = ref(0);

function openLevel(): void {
  const row = hmiModel.value.devices.fertValve.row;
  if (!canControl.value || !row?.entity) return;
  levelInput.value = hmiModel.value.devices.fertValve.opening ?? 0;
  levelDialog.value = true;
}

function submitLevel(): void {
  const row = hmiModel.value.devices.fertValve.row;
  if (!row?.entity) return;
  const value = Math.max(0, Math.min(100, Math.round(levelInput.value)));
  levelDialog.value = false;
  void issue(row, 'LEVEL', String(value));
}

const historyDialog = ref(false);
const historyLoading = ref(false);
const historyPoints = ref<SensorHistoryPoint[]>([]);
const historySensor = ref<EquipmentSensorRow | null>(null);
const historyTitle = computed(() => historySensor.value?.name || historySensor.value?.sensorCode || '');
const historyUnit = computed(() => historySensor.value?.entity?.unit || '');

function openHistory(slot: FertSensorSlot): void {
  if (!slot.row?.entity) return;
  historySensor.value = slot.row;
  historyDialog.value = true;
  void loadHistory(slot.row);
}

async function loadHistory(row: EquipmentSensorRow): Promise<void> {
  if (!row.entity) return;
  historyLoading.value = true;
  try {
    const to = Date.now();
    const res = await getSensorHistory(row.entity.id, to - 24 * 3600 * 1000, to);
    historyPoints.value = res.data ?? [];
  } catch (error) {
    historyPoints.value = [];
    ElMessage.warning((error as Error).message || t('sensorData.historyLoadFailed'));
  } finally {
    historyLoading.value = false;
  }
}

function refreshHistory(): void {
  if (historySensor.value) void loadHistory(historySensor.value);
}

onMounted(async () => {
  void refreshRealtime();
  pollTimer = window.setInterval(() => void refreshRealtime(), POLL_MS);
  for (const row of props.devices) {
    if (row.entity) deviceStatus.value[row.entity.id] = { status: row.entity.status, online: row.entity.online };
  }
  try {
    deviceClasses.value = (await listDeviceClass()).data ?? [];
  } catch (error) {
    console.error('[fertilizer] 设备类型字典加载失败:', error);
    deviceClasses.value = [];
  }
});

onUnmounted(() => {
  if (pollTimer !== undefined) window.clearInterval(pollTimer);
});
</script>

<template>
  <div>
    <FertilizerHmi :model="hmiModel" :can-control="canControl"
      @refresh="refreshRealtime" @toggle-device="toggleFromSlot"
      @open-level="openLevel" @open-history="openHistory" />
    <FertilizerDialogs
      v-model:level-visible="levelDialog" v-model:level-value="levelInput"
      v-model:history-visible="historyDialog" :history-title="historyTitle"
      :history-points="historyPoints" :history-unit="historyUnit" :history-loading="historyLoading"
      @submit-level="submitLevel" @refresh-history="refreshHistory" />
  </div>
</template>
