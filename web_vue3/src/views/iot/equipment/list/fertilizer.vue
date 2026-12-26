<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import { sendCommand, listControlLogs } from '@/api/iot/control';
import { listRealtime } from '@/api/iot/gateway';
import { listControlDevices, listDeviceClass, type DeviceClassDict } from '@/api/iot/device';
import { getSensorHistory, type SensorHistoryPoint } from '@/api/iot/sensor';
import { useUserStore } from '@/stores/modules/user';
import type { ControlLog, DeviceEntry } from '@/types/kb';
import './fertilizer-hmi.css';
import FertilizerHmi from './fertilizer-hmi.vue';
import FertilizerDialogs from './fertilizer-dialogs.vue';
import { buildFertilizerModel, type FertDeviceSlot, type FertSensorSlot, type FertRealtimeMap, type FertDeviceStatus } from './fertilizer-utils';
import type { EquipmentDeviceRow, EquipmentPersonalPageProps, EquipmentSensorRow } from './page-props';

const props = defineProps<EquipmentPersonalPageProps>();
const { t } = useI18n();
const userStore = useUserStore();

const POLL_MS = 10_000;
const CONTROL_PERMS = ['iot:control:issue', 'production:device_control:issue', 'iot:control:page', 'production:device_control:page'];
const canControl = computed(() => userStore.superAdmin || CONTROL_PERMS.some((perm) => userStore.perms.includes(perm)));

const realtime = ref<FertRealtimeMap>({});
const lastRefresh = ref('');
const deviceStatus = ref<FertDeviceStatus>({});
const deviceClasses = ref<DeviceClassDict[]>([]);
const applying = reactive(new Set<string>());
const refreshFailed = ref(false);
const refreshing = ref(false);
let refreshId = 0;
let historyId = 0;
let disposed = false;
let pollTimer: number | undefined;

const classMap = computed(() => new Map(deviceClasses.value.map((item) => [item.deviceClass, item])));
const hmiModel = computed(() => buildFertilizerModel(
  { detail: props.detail, sensors: props.sensors, devices: props.devices },
  realtime.value,
  deviceStatus.value,
  classMap.value,
  applying,
  lastRefresh.value,
  (key) => t(key),
));

function refreshAt(): void {
  const date = new Date();
  const pad = (num: number) => String(num).padStart(2, '0');
  lastRefresh.value = `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}

// 传感器和控制器分别读回。旧轮询不能覆盖回执后的刷新，也不能跨装备写入。
async function refreshAll(): Promise<void> {
  const id = ++refreshId;
  refreshing.value = true;
  const [readings, controls] = await Promise.allSettled([listRealtime(), listControlDevices()]);
  if (id !== refreshId) return;

  const map: FertRealtimeMap = {};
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
    console.error('[fertilizer] 实时数据刷新失败:', readings.reason);
  }
  realtime.value = map;

  const byId = new Map<string, FertDeviceStatus[string]>();
  if (controls.status === 'fulfilled') {
    for (const device of controls.value.data ?? []) {
      byId.set(device.id, { status: device.status, online: device.online, updateBy: device.updateBy });
    }
  } else {
    console.error('[fertilizer] 设备状态刷新失败:', controls.reason);
  }
  const next: FertDeviceStatus = {};
  for (const { entity } of props.devices) {
    if (entity) next[entity.id] = byId.get(entity.id) ?? null;
  }
  deviceStatus.value = next;
  refreshFailed.value = readings.status === 'rejected' || controls.status === 'rejected';
  if (!refreshFailed.value) refreshAt();
  refreshing.value = false;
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

async function waitForLog(deviceCode: string, first: ControlLog): Promise<ControlLog | undefined> {
  if (first.result !== 'PENDING') return first;
  if (!first.id) return;
  ElMessage.success(t('equipment.ctrlWaiting'));
  for (let i = 0; i < 30; i += 1) {
    await delay(1000);
    if (disposed) return;
    try {
      const res = await listControlLogs({ deviceId: deviceCode });
      const target = res.data?.find((log) => log.id === first.id);
      if (target && target.result !== 'PENDING') return target;
    } catch (error) {
      console.error('[fertilizer] 控制日志查询失败:', error);
    }
  }
}

async function issue(slot: FertDeviceSlot, action: 'ON' | 'OFF' | 'LEVEL', value?: string): Promise<void> {
  const row = slot.row;
  if (!canControl.value || !row?.entity || !slot.online || slot.applying) return;
  const key = row.entity.id;
  const detail = props.detail;
  if (applying.has(key)) return;
  applying.add(key);
  try {
    const res = await sendCommand([entryOf(row)], action, value);
    const first = res.data?.logs?.[0];
    const target = first && await waitForLog(row.entity.deviceCode, first);
    if (disposed || detail !== props.detail) return;
    if (!first) ElMessage.error(t('control.commandNotSent'));
    else if (target?.result === 'SUCCESS') ElMessage.success(t('equipment.ctrlSuccess'));
    else if (!target || target.result === 'TIMEOUT') ElMessage.warning(t('equipment.ctrlTimeout'));
    else ElMessage.error(target.detail || t('equipment.ctrlFailed'));
  } catch (error) {
    if (!disposed && detail === props.detail) ElMessage.error((error as Error).message || t('control.issueFailed'));
  } finally {
    // 指令成功不等于测到新状态。保持忙碌直至读回，不把请求值写成设备上报。
    if (!disposed && detail === props.detail) await refreshAll();
    applying.delete(key);
  }
}

function toggleFromSlot(slot: FertDeviceSlot): void {
  const current = hmiModel.value.devices[slot.key];
  if (current.row?.entity?.id !== slot.row?.entity?.id) return;
  void issue(current, current.on ? 'OFF' : 'ON');
}

const levelDialog = ref(false);
const levelInput = ref<number>();
const levelTarget = ref<string>();

function openLevel(): void {
  const valve = hmiModel.value.devices.fertValve;
  if (!canControl.value || !valve.row?.entity || valve.applying || !valve.online) return;
  levelTarget.value = valve.row.entity.id;
  levelInput.value = hmiModel.value.valveOpening ?? undefined;
  levelDialog.value = true;
}

function submitLevel(): void {
  const valve = hmiModel.value.devices.fertValve;
  const value = levelInput.value;
  if (!levelDialog.value || valve.row?.entity?.id !== levelTarget.value) return;
  if (value == null || !Number.isFinite(value) || value < 0 || value > 100) return;
  levelDialog.value = false;
  void issue(valve, 'LEVEL', String(Math.round(value)));
}

const historyDialog = ref(false);
const historyLoading = ref(false);
const historyPoints = ref<SensorHistoryPoint[]>([]);
const historySensor = ref<EquipmentSensorRow | null>(null);
const historyTitle = computed(() => historySensor.value?.name || historySensor.value?.entity?.sensorName
  || historySensor.value?.sensorCode || historySensor.value?.entity?.sensorCode || '');
const historyUnit = computed(() => historyPoints.value[0]?.unit || historySensor.value?.entity?.unit || '');

function openHistory(slot: FertSensorSlot): void {
  if (!slot.row?.entity) return;
  historyPoints.value = [];
  historySensor.value = slot.row;
  historyDialog.value = true;
  void loadHistory(slot.row);
}

async function loadHistory(row: EquipmentSensorRow): Promise<void> {
  if (!row.entity) return;
  const request = ++historyId;
  historyLoading.value = true;
  try {
    const to = Date.now();
    const res = await getSensorHistory(row.entity.id, to - 24 * 3600 * 1000, to);
    if (request === historyId) historyPoints.value = res.data ?? [];
  } catch (error) {
    if (request !== historyId) return;
    historyPoints.value = [];
    ElMessage.warning((error as Error).message || t('sensorData.historyLoadFailed'));
  } finally {
    if (request === historyId) historyLoading.value = false;
  }
}

function refreshHistory(): void {
  if (historySensor.value) void loadHistory(historySensor.value);
}

watch(() => props.detail, () => {
  ++historyId;
  historyDialog.value = levelDialog.value = false;
  historySensor.value = null;
  historyPoints.value = [];
  lastRefresh.value = '';
  realtime.value = {};
  deviceStatus.value = {};
  void refreshAll();
}, { immediate: true });

onMounted(async () => {
  pollTimer = window.setInterval(() => {
    if (!refreshing.value) void refreshAll();
  }, POLL_MS);
  try {
    deviceClasses.value = (await listDeviceClass()).data ?? [];
  } catch (error) {
    console.error('[fertilizer] 设备类型字典加载失败:', error);
    deviceClasses.value = [];
  }
});

onUnmounted(() => {
  disposed = true;
  ++refreshId;
  ++historyId;
  if (pollTimer !== undefined) window.clearInterval(pollTimer);
});
</script>

<template>
  <div>
    <FertilizerHmi :model="hmiModel" :can-control="canControl"
      :refreshing="refreshing" :refresh-failed="refreshFailed"
      @refresh="refreshAll" @toggle-device="toggleFromSlot"
      @open-level="openLevel" @open-history="openHistory" />
    <FertilizerDialogs
      :valve="hmiModel.devices.fertValve" :opening="hmiModel.valveOpening" :can-control="canControl"
      v-model:level-visible="levelDialog" v-model:level-value="levelInput"
      v-model:history-visible="historyDialog" :history-title="historyTitle"
      :history-points="historyPoints" :history-unit="historyUnit" :history-loading="historyLoading"
      @submit-level="submitLevel" @refresh-history="refreshHistory" />
  </div>
</template>
