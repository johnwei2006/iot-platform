<script setup lang="ts">
import { computed } from 'vue';
import type { SensorHistoryPoint } from '@/api/iot/sensor';
import KbLineChart from '@/components/KbLineChart.vue';
import type { IaDeviceKey } from './ia100g-utils';

const props = defineProps<{
  historyVisible: boolean;
  historyTitle: string;
  historyPoints: SensorHistoryPoint[];
  historyUnit: string;
  historyLoading: boolean;
  setpointVisible: boolean;
  setpointValue: number;
  setpointTitle: string;
  setpointMin: number;
  setpointMax: number;
  setpointUnit: string;
  debugVisible: boolean;
  infoVisible: boolean;
}>();

const emit = defineEmits<{
  'update:historyVisible': [value: boolean];
  'update:setpointVisible': [value: boolean];
  'update:setpointValue': [value: number];
  'update:debugVisible': [value: boolean];
  'update:infoVisible': [value: boolean];
  'refresh-history': [];
  'submit-setpoint': [];
  'debug-command': [payload: { key: IaDeviceKey; action: string; value?: string }];
}>();

const historyVisible = computed({
  get: () => props.historyVisible,
  set: (value: boolean) => emit('update:historyVisible', value),
});
const setpointVisible = computed({
  get: () => props.setpointVisible,
  set: (value: boolean) => emit('update:setpointVisible', value),
});
const setpointValue = computed({
  get: () => props.setpointValue,
  set: (value: number) => emit('update:setpointValue', value),
});
const debugVisible = computed({
  get: () => props.debugVisible,
  set: (value: boolean) => emit('update:debugVisible', value),
});
const infoVisible = computed({
  get: () => props.infoVisible,
  set: (value: boolean) => emit('update:infoVisible', value),
});

const chartPoints = computed(() => props.historyPoints.map((point) => {
  const date = new Date(point.ts);
  const pad = (num: number) => String(num).padStart(2, '0');
  return { label: `${pad(date.getHours())}:${pad(date.getMinutes())}`, value: point.senval };
}));

const debugActions: Array<{ key: IaDeviceKey; action: string; label: string }> = [
  { key: 'debugEntry', action: 'DEBUG_OXYGEN_ON', label: 'equipment.ia100gHmi.debugOxygenOn' },
  { key: 'debugEntry', action: 'DEBUG_OXYGEN_OFF', label: 'equipment.ia100gHmi.debugOxygenOff' },
  { key: 'debugEntry', action: 'DEBUG_COOLER_ON', label: 'equipment.ia100gHmi.debugCoolerOn' },
  { key: 'debugEntry', action: 'DEBUG_COOLER_OFF', label: 'equipment.ia100gHmi.debugCoolerOff' },
  { key: 'debugEntry', action: 'DEBUG_POWER_ON', label: 'equipment.ia100gHmi.debugPowerOn' },
  { key: 'debugEntry', action: 'DEBUG_POWER_OFF', label: 'equipment.ia100gHmi.debugPowerOff' },
  { key: 'debugEntry', action: 'TIMER_RESET', label: 'equipment.ia100gHmi.timerReset' },
];
</script>

<template>
  <el-dialog v-model="historyVisible" :title="`${$t('equipment.historyTitle')} - ${historyTitle}`" width="760px">
    <div v-loading="historyLoading">
      <KbLineChart v-if="chartPoints.length" :points="chartPoints" :unit="historyUnit" :height="280" area />
      <el-empty v-else :description="$t('sensor.noHistoryData')" :image-size="80" />
    </div>
    <template #footer>
      <el-button @click="emit('refresh-history')">{{ $t('common.refresh') }}</el-button>
      <el-button @click="historyVisible = false">{{ $t('common.cancel') }}</el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="setpointVisible" :title="setpointTitle" width="380px">
    <p class="ia-dialog-hint">{{ $t('equipment.ia100gHmi.setpointPrompt') }}</p>
    <el-input-number v-model="setpointValue" :min="setpointMin" :max="setpointMax" :step="1" style="width: 100%" />
    <span class="ia-dialog-unit">{{ setpointUnit }}</span>
    <template #footer>
      <el-button @click="setpointVisible = false">{{ $t('common.cancel') }}</el-button>
      <el-button type="primary" @click="emit('submit-setpoint')">{{ $t('common.confirm') }}</el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="debugVisible" :title="$t('equipment.ia100gHmi.debug')" width="520px">
    <p class="ia-dialog-hint">{{ $t('equipment.ia100gHmi.debugHint') }}</p>
    <div class="ia-debug-grid">
      <el-button v-for="item in debugActions" :key="item.action" @click="emit('debug-command', { key: item.key, action: item.action })">
        {{ $t(item.label) }}
      </el-button>
    </div>
    <template #footer>
      <el-button @click="debugVisible = false">{{ $t('common.cancel') }}</el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="infoVisible" :title="$t('equipment.ia100gHmi.params')" width="520px">
    <p class="ia-dialog-hint">{{ $t('equipment.ia100gHmi.paramsHint') }}</p>
    <el-descriptions :column="1" border>
      <el-descriptions-item :label="$t('equipment.ia100gHmi.model')">iA100G-WB-2</el-descriptions-item>
      <el-descriptions-item :label="$t('equipment.ia100gHmi.ozoneSetpoint')">150 mg/L</el-descriptions-item>
      <el-descriptions-item :label="$t('equipment.ia100gHmi.coolTempSetpoint')">15 ℃</el-descriptions-item>
      <el-descriptions-item :label="$t('equipment.ia100gHmi.highOzone')">&gt; 55 mg/L</el-descriptions-item>
    </el-descriptions>
    <template #footer>
      <el-button @click="infoVisible = false">{{ $t('common.cancel') }}</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.ia-dialog-hint { margin: 0 0 10px; color: #64748b; font-size: 12px; }
.ia-dialog-unit { margin-left: 8px; color: #64748b; font-size: 12px; }
.ia-debug-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px; }
</style>
