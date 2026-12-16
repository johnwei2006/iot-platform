<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import { Refresh } from '@element-plus/icons-vue';
import { sendCommand, listControlLogs } from '@/api/iot/control';
import { listRealtime } from '@/api/iot/gateway';
import { listControlDevices, listDeviceClass, type DeviceClassDict } from '@/api/iot/device';
import { getSensorHistory, type SensorHistoryPoint } from '@/api/iot/sensor';
import { useUserStore } from '@/stores/modules/user';
import type { DeviceEntry } from '@/types/kb';
import KbLineChart from '@/components/KbLineChart.vue';
import type {
  EquipmentDeviceRow,
  EquipmentPersonalPageProps,
  EquipmentSensorRow,
} from './page-props';

/**
 * 水肥机个性化详情页（装备类型页面名称 = fertilizer）。
 * 形象化展示：肥液罐（液体EC/PH）、搅拌电机、加水阀、施肥泵、
 * 施肥阀门开度设备、瞬时/累计流量、施肥阀门开度传感器。
 * 实时值经 /api/devices/realtime 按 sensorCode 轮询（10s）；
 * 控制经 sendCommand 下发并以 /api/control/logs 轮询终态反馈。
 */
const props = defineProps<EquipmentPersonalPageProps>();

const { t } = useI18n();
const userStore = useUserStore();

/* ---------- 类型匹配（按小类 code） ---------- */

function typeOfSensor(row: EquipmentSensorRow) {
  return row.classType || row.entity?.sensorClassType || '';
}
function typeOfDevice(row: EquipmentDeviceRow) {
  return row.classType || row.entity?.deviceClassType || '';
}

const openingSensor = computed(() =>
  props.sensors.find((row) => typeOfSensor(row) === '9002'));
const tankEcSensor = computed(() =>
  props.sensors.find((row) => typeOfSensor(row) === '1401'));
const tankPhSensor = computed(() =>
  props.sensors.find((row) => typeOfSensor(row) === '1501'));
const instantFlowSensor = computed(() =>
  props.sensors.find((row) => typeOfSensor(row).startsWith('43')));
const totalFlowSensor = computed(() =>
  props.sensors.find((row) => typeOfSensor(row).startsWith('44')));

const stirMotor = computed(() =>
  props.devices.find((row) => typeOfDevice(row).startsWith('64')));
const fertPump = computed(() =>
  props.devices.find((row) => typeOfDevice(row).startsWith('65')));
const fertValve = computed(() =>
  props.devices.find((row) => typeOfDevice(row).startsWith('90')));
const waterValve = computed(() =>
  props.devices.find((row) => typeOfDevice(row).startsWith('63')));

/** 未被示意图挂载的成员，归入通用卡片列表兜底 */
const otherSensors = computed(() => props.sensors.filter((row) => ![
  openingSensor.value, tankEcSensor.value, tankPhSensor.value,
  instantFlowSensor.value, totalFlowSensor.value,
].includes(row)));
const otherDevices = computed(() => props.devices.filter((row) => ![
  stirMotor.value, fertPump.value, fertValve.value, waterValve.value,
].includes(row)));

/* ---------- 实时数据（10s 轮询 /api/devices/realtime） ---------- */

const POLL_MS = 10_000;
const realtime = ref<Record<string, { value: number; unit?: string }>>({});
const lastRefresh = ref('');
let pollTimer: number | undefined;

function refreshAt() {
  const d = new Date();
  const pad = (n: number) => String(n).padStart(2, '0');
  lastRefresh.value = `${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`;
}

async function refreshRealtime() {
  try {
    const res = await listRealtime();
    const map: Record<string, { value: number; unit?: string }> = {};
    for (const status of res.data ?? []) {
      for (const sensor of status.sensors ?? []) {
        if (sensor.sensorCode) {
          map[sensor.sensorCode] = { value: sensor.sensorValue, unit: sensor.unit };
        }
      }
    }
    realtime.value = map;
    refreshAt();
  } catch {
    // 轮询失败不打断页面，下一轮继续
  }
}

function sensorValue(row?: EquipmentSensorRow) {
  const code = row?.sensorCode;
  if (!code || realtime.value[code] === undefined) return null;
  return realtime.value[code].value;
}

function sensorUnit(row?: EquipmentSensorRow) {
  const code = row?.sensorCode;
  if (code && realtime.value[code] !== undefined && realtime.value[code].unit) {
    return realtime.value[code].unit;
  }
  return row?.entity?.unit || '';
}

function sensorOnline(row?: EquipmentSensorRow) {
  return row?.sensorCode ? realtime.value[row.sensorCode!] !== undefined : false;
}

/* ---------- 设备状态与控制 ---------- */

const deviceClasses = ref<DeviceClassDict[]>([]);
const deviceStatus = ref<Record<string, { status?: string; online?: number }>>({});
const applying = reactive(new Set<string>());
const CONTROL_PERMS = ['iot:control:issue', 'production:device_control:issue', 'iot:control:page', 'production:device_control:page'];
const canControl = computed(() =>
  userStore.superAdmin || CONTROL_PERMS.some((p) => userStore.perms.includes(p)));

const classMap = computed(() => new Map(deviceClasses.value.map((c) => [c.deviceClass, c])));

function isOn(row: EquipmentDeviceRow) {
  const status = deviceStatus.value[row.entity!.id]?.status ?? row.entity?.status;
  const num = Number(status);
  return status === '1' || status === 'ON' || status === 'OPEN' || (num > 0 && num <= 100);
}

function statusText(row: EquipmentDeviceRow) {
  const info = deviceStatus.value[row.entity!.id];
  const online = info?.online ?? row.entity?.online;
  if (online === 0) return t('common.offline');
  const dict = classMap.value.get(row.entity?.deviceClass || '');
  const status = info?.status ?? row.entity?.status;
  if (status === '1' || status === 'ON' || status === 'OPEN') return dict?.onName || t('control.statusOn');
  if (status === '0' || status === 'OFF' || status === 'CLOSE') return dict?.offName || t('control.statusOff');
  if (status === '2' || status === 'STOP') return dict?.stopName || t('control.statusStop');
  const num = Number(status);
  if (num > 0 && num <= 100) return `${num}%`;
  return status || '--';
}

function openingValue() {
  const row = fertValve.value;
  if (!row?.entity) return null;
  const status = deviceStatus.value[row.entity.id]?.status ?? row.entity.status;
  const num = Number(status);
  return num >= 0 && num <= 100 ? num : null;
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

function delay(ms: number) {
  return new Promise<void>((resolve) => window.setTimeout(resolve, ms));
}

async function refreshDeviceStatus() {
  try {
    const res = await listControlDevices();
    for (const device of res.data ?? []) {
      if (deviceStatus.value[device.id]) {
        deviceStatus.value[device.id] = { status: device.status, online: device.online };
      }
    }
  } catch {
    // 状态刷新失败不影响控制流程
  }
}

/** 轮询 /api/control/logs 直至该设备最新记录进入终态（上限 30s） */
async function waitForLog(deviceCode: string, logId?: string) {
  for (let i = 0; i < 30; i += 1) {
    await delay(1000);
    try {
      const res = await listControlLogs({ deviceId: deviceCode });
      const logs = res.data ?? [];
      const target = logId ? logs.find((log) => log.id === logId) : logs[0];
      if (target && target.result !== 'PENDING') {
        if (target.result === 'SUCCESS') {
          ElMessage.success(t('equipment.ctrlSuccess'));
        } else if (target.result === 'TIMEOUT') {
          ElMessage.warning(t('equipment.ctrlTimeout'));
        } else {
          ElMessage.error(`${t('equipment.ctrlFailed')}${target.detail ? `: ${target.detail}` : ''}`);
        }
        void refreshDeviceStatus();
        return;
      }
    } catch {
      // 单次查询失败继续等待
    }
  }
  ElMessage.warning(t('equipment.ctrlTimeout'));
  void refreshDeviceStatus();
}

async function issue(row: EquipmentDeviceRow, action: string, value?: string) {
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
    await waitForLog(row.entity.deviceCode, first?.id);
  } catch (error) {
    ElMessage.error((error as Error).message || t('control.issueFailed'));
  } finally {
    applying.delete(key);
  }
}

function toggleDevice(row?: EquipmentDeviceRow) {
  if (!row?.entity || !canControl.value) return;
  void issue(row, isOn(row) ? 'OFF' : 'ON');
}

/* ---------- 开度调节弹窗 ---------- */

const levelDialog = ref(false);
const levelInput = ref<number>(0);

function openLevelDialog() {
  const row = fertValve.value;
  if (!row?.entity || !canControl.value) return;
  levelInput.value = openingValue() ?? 0;
  levelDialog.value = true;
}

function submitLevel() {
  const row = fertValve.value;
  if (!row?.entity) return;
  const value = Math.max(0, Math.min(100, Math.round(levelInput.value)));
  levelDialog.value = false;
  void issue(row, 'LEVEL', String(value));
}

/* ---------- 历史曲线弹窗 ---------- */

const historyDialog = ref(false);
const historyLoading = ref(false);
const historyPoints = ref<SensorHistoryPoint[]>([]);
const historySensor = ref<EquipmentSensorRow | null>(null);

function openHistory(row?: EquipmentSensorRow) {
  if (!row?.entity) return;
  historySensor.value = row;
  historyDialog.value = true;
  void loadHistory(row);
}

async function loadHistory(row: EquipmentSensorRow) {
  if (!row.entity) return;
  historyLoading.value = true;
  try {
    const to = Date.now();
    const from = to - 24 * 3600 * 1000;
    const res = await getSensorHistory(row.entity.id, from, to);
    historyPoints.value = res.data ?? [];
  } catch (error) {
    historyPoints.value = [];
    ElMessage.warning((error as Error).message || t('sensorData.historyLoadFailed'));
  } finally {
    historyLoading.value = false;
  }
}

const historyChartPoints = computed(() => historyPoints.value.map((point) => {
  const time = new Date(point.ts);
  const pad = (n: number) => String(n).padStart(2, '0');
  return { label: `${pad(time.getHours())}:${pad(time.getMinutes())}`, value: point.senval };
}));

/* ---------- 初始化 ---------- */

onMounted(async () => {
  void refreshRealtime();
  pollTimer = window.setInterval(() => void refreshRealtime(), POLL_MS);
  for (const row of props.devices) {
    if (row.entity) {
      deviceStatus.value[row.entity.id] = { status: row.entity.status, online: row.entity.online };
    }
  }
  try {
    const res = await listDeviceClass();
    deviceClasses.value = res.data ?? [];
  } catch {
    deviceClasses.value = [];
  }
});

onUnmounted(() => {
  if (pollTimer) window.clearInterval(pollTimer);
});
</script>

<template>
  <div class="fert-page">
    <div class="fert-toolbar">
      <span class="fert-tag">{{ $t('equipment.realTimeTag') }}</span>
      <span class="fert-refresh">{{ $t('equipment.lastRefresh') }}: {{ lastRefresh || '--' }}</span>
      <el-button :icon="Refresh" size="small" @click="refreshRealtime">{{ $t('common.refresh') }}</el-button>
    </div>

    <!-- 水肥机示意图 -->
    <div class="schematic">
      <!-- 进水管路 + 加水阀 -->
      <div class="inlet">
        <div class="pipe pipe-inlet" />
        <div class="device-slot" :class="{ empty: !waterValve }">
          <template v-if="waterValve?.entity">
            <svg class="valve-icon" :class="{ on: isOn(waterValve) }" viewBox="0 0 48 32" width="44" height="30">
              <path d="M4 4 L20 16 L4 28 Z" fill="currentColor" />
              <path d="M44 4 L28 16 L44 28 Z" fill="currentColor" />
              <rect x="20" y="12" width="8" height="8" rx="2" fill="currentColor" />
            </svg>
            <div class="slot-name">{{ waterValve.name || waterValve.entity.deviceName }}</div>
            <div class="slot-status" :class="{ running: isOn(waterValve) }">{{ statusText(waterValve) }}</div>
            <el-button
              v-if="canControl" size="small" type="primary"
              :loading="waterValve.entity && applying.has(waterValve.entity.id)"
              @click="toggleDevice(waterValve)"
            >{{ isOn(waterValve) ? $t('control.statusOff') : $t('control.statusOn') }}</el-button>
          </template>
          <template v-else>
            <svg class="valve-icon" viewBox="0 0 48 32" width="44" height="30">
              <path d="M4 4 L20 16 L4 28 Z" fill="currentColor" />
              <path d="M44 4 L28 16 L44 28 Z" fill="currentColor" />
            </svg>
            <div class="slot-name">{{ $t('equipment.noMembers') }}</div>
          </template>
        </div>
      </div>

      <!-- 肥液罐：罐顶搅拌电机 + 罐内 EC/PH -->
      <div class="tank-wrap">
        <div class="motor-slot device-slot" :class="{ empty: !stirMotor }">
          <template v-if="stirMotor?.entity">
            <svg class="motor-icon" :class="{ spinning: isOn(stirMotor) }" viewBox="0 0 40 40" width="40" height="40">
              <rect x="14" y="2" width="12" height="10" rx="2" fill="currentColor" />
              <circle cx="20" cy="24" r="12" fill="none" stroke="currentColor" stroke-width="3" />
              <path d="M20 14 L20 34 M10 24 L30 24" stroke="currentColor" stroke-width="3" />
            </svg>
            <div class="slot-name">{{ stirMotor.name || stirMotor.entity.deviceName }}</div>
            <div class="slot-status" :class="{ running: isOn(stirMotor) }">{{ statusText(stirMotor) }}</div>
            <el-button
              v-if="canControl" size="small" type="primary"
              :loading="stirMotor.entity && applying.has(stirMotor.entity.id)"
              @click="toggleDevice(stirMotor)"
            >{{ isOn(stirMotor) ? $t('control.statusOff') : $t('control.statusOn') }}</el-button>
          </template>
          <template v-else>
            <svg class="motor-icon" viewBox="0 0 40 40" width="40" height="40">
              <circle cx="20" cy="24" r="12" fill="none" stroke="currentColor" stroke-width="3" />
            </svg>
            <div class="slot-name">--</div>
          </template>
        </div>

        <div class="tank">
          <div class="tank-liquid" />
          <div class="tank-badges">
            <button class="sensor-chip" :disabled="!tankEcSensor" @click="openHistory(tankEcSensor)">
              <span class="chip-name">{{ tankEcSensor?.name || 'EC' }}</span>
              <span class="chip-value" :class="{ stale: !sensorOnline(tankEcSensor) }">
                {{ sensorValue(tankEcSensor) ?? '--' }}<small>{{ sensorUnit(tankEcSensor) }}</small>
              </span>
            </button>
            <button class="sensor-chip" :disabled="!tankPhSensor" @click="openHistory(tankPhSensor)">
              <span class="chip-name">{{ tankPhSensor?.name || 'PH' }}</span>
              <span class="chip-value" :class="{ stale: !sensorOnline(tankPhSensor) }">
                {{ sensorValue(tankPhSensor) ?? '--' }}<small>{{ sensorUnit(tankPhSensor) }}</small>
              </span>
            </button>
          </div>
          <div class="tank-label">{{ tankEcSensor?.typeName || 'EC' }} / {{ tankPhSensor?.typeName || 'PH' }}</div>
        </div>
      </div>

      <!-- 出料管路：施肥泵 -> 施肥阀门开度 -> 流量计 -->
      <div class="outlet">
        <div class="pipe pipe-outlet" />
        <div class="outlet-row">
          <div class="device-slot" :class="{ empty: !fertPump }">
            <template v-if="fertPump?.entity">
              <svg class="pump-icon" :class="{ spinning: isOn(fertPump) }" viewBox="0 0 44 40" width="42" height="38">
                <circle cx="22" cy="22" r="14" fill="none" stroke="currentColor" stroke-width="3" />
                <path d="M22 10 L34 28 L10 28 Z" fill="currentColor" />
                <rect x="16" y="2" width="12" height="8" rx="2" fill="currentColor" />
              </svg>
              <div class="slot-name">{{ fertPump.name || fertPump.entity.deviceName }}</div>
              <div class="slot-status" :class="{ running: isOn(fertPump) }">{{ statusText(fertPump) }}</div>
              <el-button
                v-if="canControl" size="small" type="primary"
                :loading="fertPump.entity && applying.has(fertPump.entity.id)"
                @click="toggleDevice(fertPump)"
              >{{ isOn(fertPump) ? $t('control.statusOff') : $t('control.statusOn') }}</el-button>
            </template>
            <template v-else>
              <svg class="pump-icon" viewBox="0 0 44 40" width="42" height="38">
                <circle cx="22" cy="22" r="14" fill="none" stroke="currentColor" stroke-width="3" />
              </svg>
              <div class="slot-name">--</div>
            </template>
          </div>

          <div class="device-slot" :class="{ empty: !fertValve }">
            <template v-if="fertValve?.entity">
              <svg class="valve-icon level" :class="{ on: (openingValue() ?? 0) > 0 }" viewBox="0 0 48 32" width="44" height="30">
                <path d="M4 4 L20 16 L4 28 Z" fill="currentColor" />
                <path d="M44 4 L28 16 L44 28 Z" fill="currentColor" />
                <rect x="20" y="12" width="8" height="8" rx="2" fill="currentColor" />
              </svg>
              <div class="slot-name">{{ fertValve.name || fertValve.entity.deviceName }}</div>
              <div class="slot-status" :class="{ running: (openingValue() ?? 0) > 0 }">
                {{ openingValue() !== null ? `${openingValue()}%` : statusText(fertValve) }}
              </div>
              <el-button
                v-if="canControl" size="small" type="primary"
                :loading="fertValve.entity && applying.has(fertValve.entity.id)"
                @click="openLevelDialog"
              >{{ $t('equipment.levelTitle') }}</el-button>
            </template>
            <template v-else>
              <svg class="valve-icon level" viewBox="0 0 48 32" width="44" height="30">
                <path d="M4 4 L20 16 L4 28 Z" fill="currentColor" />
                <path d="M44 4 L28 16 L44 28 Z" fill="currentColor" />
              </svg>
              <div class="slot-name">--</div>
            </template>
          </div>

          <div class="device-slot flow-slot">
            <button class="sensor-chip" :disabled="!instantFlowSensor" @click="openHistory(instantFlowSensor)">
              <span class="chip-name">{{ instantFlowSensor?.name || '--' }}</span>
              <span class="chip-value" :class="{ stale: !sensorOnline(instantFlowSensor) }">
                {{ sensorValue(instantFlowSensor) ?? '--' }}<small>{{ sensorUnit(instantFlowSensor) }}</small>
              </span>
            </button>
            <button class="sensor-chip" :disabled="!totalFlowSensor" @click="openHistory(totalFlowSensor)">
              <span class="chip-name">{{ totalFlowSensor?.name || '--' }}</span>
              <span class="chip-value" :class="{ stale: !sensorOnline(totalFlowSensor) }">
                {{ sensorValue(totalFlowSensor) ?? '--' }}<small>{{ sensorUnit(totalFlowSensor) }}</small>
              </span>
            </button>
          </div>
        </div>
        <div class="outlet-meter">
          <button class="sensor-chip" :disabled="!openingSensor" @click="openHistory(openingSensor)">
            <span class="chip-name">{{ openingSensor?.name || '--' }}</span>
            <span class="chip-value" :class="{ stale: !sensorOnline(openingSensor) }">
              {{ sensorValue(openingSensor) ?? '--' }}<small>{{ sensorUnit(openingSensor) }}</small>
            </span>
          </button>
        </div>
      </div>
    </div>

    <!-- 兜底：未挂载到示意图的成员 -->
    <template v-if="otherSensors.length || otherDevices.length">
      <h3 class="extra-title">{{ $t('equipment.members') }}</h3>
      <div class="extra-grid">
        <button
          v-for="row in otherSensors" :key="row.id" class="sensor-chip"
          :disabled="!row.entity" @click="openHistory(row)"
        >
          <span class="chip-name">{{ row.name || row.sensorCode }}</span>
          <span class="chip-sub">{{ row.typeName || row.sensorCode }}</span>
          <span class="chip-value" :class="{ stale: !sensorOnline(row) }">
            {{ sensorValue(row) ?? '--' }}<small>{{ sensorUnit(row) }}</small>
          </span>
        </button>
        <div v-for="row in otherDevices" :key="row.id" class="device-slot plain">
          <template v-if="row.entity">
            <div class="slot-name">{{ row.name || row.entity.deviceName }}</div>
            <div class="slot-status" :class="{ running: isOn(row) }">{{ statusText(row) }}</div>
            <el-button
              v-if="canControl" size="small" type="primary"
              :loading="row.entity && applying.has(row.entity.id)"
              @click="toggleDevice(row)"
            >{{ isOn(row) ? $t('control.statusOff') : $t('control.statusOn') }}</el-button>
          </template>
          <div v-else class="slot-name">{{ row.deviceCode || '--' }}</div>
        </div>
      </div>
    </template>

    <!-- 开度调节弹窗 -->
    <el-dialog v-model="levelDialog" :title="$t('equipment.levelTitle')" width="360px">
      <el-input-number v-model="levelInput" :min="0" :max="100" :step="5" style="width: 100%" />
      <template #footer>
        <el-button @click="levelDialog = false">{{ $t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submitLevel">{{ $t('common.confirm') }}</el-button>
      </template>
    </el-dialog>

    <!-- 传感器历史曲线弹窗 -->
    <el-dialog v-model="historyDialog" :title="`${$t('equipment.historyTitle')} - ${historySensor?.name || historySensor?.sensorCode || ''}`" width="720px">
      <div v-loading="historyLoading">
        <KbLineChart v-if="historyChartPoints.length" :points="historyChartPoints"
                     :unit="sensorUnit(historySensor || undefined) || ''" :height="260" area />
        <el-empty v-else :description="$t('sensor.noHistoryData')" :image-size="70" />
      </div>
      <template #footer>
        <el-button @click="historySensor && loadHistory(historySensor)">{{ $t('common.refresh') }}</el-button>
        <el-button @click="historyDialog = false">{{ $t('common.cancel') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.fert-page { display: flex; flex-direction: column; gap: 16px; }
.fert-toolbar { display: flex; align-items: center; gap: 10px; }
.fert-tag {
  background: var(--el-color-success-light-9, #f0f9eb); color: var(--el-color-success, #67c23a);
  border: 1px solid var(--el-color-success-light-7, #c2e7b0); border-radius: 4px;
  padding: 1px 8px; font-size: 12px;
}
.fert-refresh { color: #909399; font-size: 12px; }

/* 示意图 */
.schematic {
  position: relative; background: #fff; border: 1px solid #ebeef5; border-radius: 6px;
  padding: 20px; display: flex; gap: 24px; min-height: 340px; flex-wrap: wrap;
}
.inlet { display: flex; align-items: flex-start; padding-top: 24px; }
.pipe { background: #c0c4cc; position: relative; }
.pipe-inlet { width: 48px; height: 8px; border-radius: 4px; margin-bottom: 10px; }
.tank-wrap { display: flex; flex-direction: column; align-items: center; gap: 10px; }
.tank {
  position: relative; width: 220px; height: 200px; border: 4px solid #909399;
  border-radius: 8px 8px 14px 14px; overflow: hidden;
  background: linear-gradient(#fdfefe, #f4f6f8);
}
.tank-liquid {
  position: absolute; left: 0; right: 0; bottom: 0; height: 62%;
  background: linear-gradient(#8fd3b6, #5aa88b); opacity: 0.75;
}
.tank-badges {
  position: absolute; inset: 0; display: flex; flex-direction: column;
  align-items: center; justify-content: center; gap: 8px;
}
.tank-label {
  position: absolute; left: 0; right: 0; bottom: 4px; text-align: center;
  color: #eef3f0; font-size: 11px; text-shadow: 0 1px 2px rgba(0,0,0,0.35);
}
.outlet { flex: 1; min-width: 320px; display: flex; flex-direction: column; }
.pipe-outlet { width: 8px; height: 26px; border-radius: 4px; margin-left: 24px; }
.outlet-row { display: flex; align-items: flex-start; gap: 18px; flex-wrap: wrap; }
.outlet-meter { margin-top: 14px; }
.outlet-row + .outlet-meter .pipe-outlet { display: none; }

/* 设备槽位 */
.device-slot {
  display: flex; flex-direction: column; align-items: center; gap: 4px;
  padding: 10px 12px; border: 1px dashed #dcdfe6; border-radius: 8px;
  background: #fafbfc; min-width: 130px;
}
.device-slot.plain { border-style: solid; }
.device-slot.empty { opacity: 0.55; }
.slot-name { font-size: 13px; color: #303133; font-weight: 600; text-align: center; }
.slot-status { font-size: 12px; color: #909399; }
.slot-status.running { color: var(--el-color-success, #67c23a); font-weight: 600; }
.valve-icon, .motor-icon, .pump-icon { color: #606266; }
.valve-icon.on { color: var(--el-color-success, #67c23a); }
.motor-icon.spinning { color: var(--el-color-success, #67c23a); animation: fert-spin 1.4s linear infinite; transform-origin: 20px 24px; }
.pump-icon.spinning { color: var(--el-color-success, #67c23a); animation: fert-spin 1s linear infinite; transform-origin: 22px 22px; }
@keyframes fert-spin { to { transform: rotate(360deg); } }

/* 传感器值牌 */
.sensor-chip {
  display: flex; flex-direction: column; align-items: flex-start; gap: 2px;
  border: 1px solid #ebeef5; border-radius: 6px; background: #fff;
  padding: 8px 12px; min-width: 130px; cursor: pointer; text-align: left;
}
.sensor-chip:disabled { cursor: default; opacity: 0.7; }
.sensor-chip:not(:disabled):hover { border-color: var(--el-color-primary, #409eff); }
.chip-name { font-size: 12px; color: #606266; }
.chip-sub { font-size: 11px; color: #909399; }
.chip-value { font-size: 18px; font-weight: 600; color: #303133; font-family: monospace; }
.chip-value small { font-size: 11px; font-weight: 400; color: #909399; margin-left: 3px; }
.chip-value.stale { color: #c0c4cc; }

/* 兜底成员 */
.extra-title { margin: 4px 0 0; font-size: 15px; font-weight: 600; color: #303133; }
.extra-grid { display: flex; flex-wrap: wrap; gap: 10px; }
</style>
