<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import type { SensorHistoryPoint } from '@/api/iot/sensor';
import KbLineChart from '@/components/KbLineChart.vue';
import type { IaDeviceKey, IaPartSensorSeries } from './ia100g-utils';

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
  partDataVisible: boolean;
  partDataTitle: string;
  partDataLoading: boolean;
  partSeries: IaPartSensorSeries[];
}>();

const emit = defineEmits<{
  'update:historyVisible': [value: boolean];
  'update:setpointVisible': [value: boolean];
  'update:setpointValue': [value: number];
  'update:debugVisible': [value: boolean];
  'update:infoVisible': [value: boolean];
  'update:partDataVisible': [value: boolean];
  'refresh-history': [];
  'refresh-part-data': [];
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
const partDataVisible = computed({
  get: () => props.partDataVisible,
  set: (value: boolean) => emit('update:partDataVisible', value),
});

/** 部件数据弹窗：按钮切换单传感器曲线，默认显示第一个 */
const partSelected = ref(0);
watch(() => props.partSeries, () => { partSelected.value = 0; });
const partSelectedSeries = computed(() => props.partSeries[partSelected.value]);
const partSelectedPoints = computed(() => (partSelectedSeries.value?.points ?? []).map((point) => {
  const date = new Date(point.ts);
  const pad = (num: number) => String(num).padStart(2, '0');
  return { label: `${pad(date.getHours())}:${pad(date.getMinutes())}`, value: point.value };
}));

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
  <el-dialog v-model="historyVisible" :title="`${$t('equipment.historyTitle')} - ${historyTitle}`" width="min(760px, 94vw)">
    <div v-loading="historyLoading">
      <KbLineChart v-if="chartPoints.length" :points="chartPoints" :unit="historyUnit" :height="280" area />
      <el-empty v-else :description="$t('sensor.noHistoryData')" :image-size="80" />
    </div>
    <template #footer>
      <el-button @click="emit('refresh-history')">{{ $t('common.refresh') }}</el-button>
      <el-button @click="historyVisible = false">{{ $t('common.cancel') }}</el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="partDataVisible" :title="`${$t('equipment.ia100gHmi.partData')} - ${partDataTitle}`" width="860px">
    <div v-loading="partDataLoading">
      <div v-if="partSeries.length" class="ia-partdata-grid">
        <button v-for="(series, index) in partSeries" :key="series.code + series.name" type="button"
          class="ia-partdata-btn" :class="{ active: index === partSelected }"
          :style="index === partSelected ? { borderColor: series.color } : {}" @click="partSelected = index">
          <span class="ia-partdata-btn-name" :style="index === partSelected ? { color: series.color } : {}">{{ series.name }}</span>
          <span class="ia-partdata-btn-code">{{ series.code }}{{ series.unit ? ` · ${series.unit}` : '' }}</span>
        </button>
      </div>
      <template v-if="partSelectedSeries">
        <KbLineChart :points="partSelectedPoints" :unit="partSelectedSeries.unit" :height="280" area />
        <div class="ia-partdata-chart-title" :style="{ color: partSelectedSeries.color }">
          {{ partSelectedSeries.code }}-{{ partSelectedSeries.name }}
        </div>
      </template>
      <el-empty v-else :description="$t('sensor.noHistoryData')" :image-size="80" />
    </div>
    <template #footer>
      <el-button @click="emit('refresh-part-data')">{{ $t('common.refresh') }}</el-button>
      <el-button @click="partDataVisible = false">{{ $t('common.cancel') }}</el-button>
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
.ia-partdata-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px; margin-bottom: 12px; }
.ia-partdata-btn { display: flex; flex-direction: column; gap: 2px; align-items: flex-start; padding: 8px 10px; border: 1.5px solid #dbe7f5; border-radius: 8px; background: #fff; cursor: pointer; text-align: left; min-width: 0; }
.ia-partdata-btn:hover { border-color: #60a5fa; }
.ia-partdata-btn.active { background: #f0f9ff; box-shadow: 0 0 0 2px rgba(14,165,233,.12); }
.ia-partdata-btn-name { max-width: 100%; color: #1d3557; font-size: 13px; font-weight: 700; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.ia-partdata-btn-code { max-width: 100%; color: #94a3b8; font-size: 10.5px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.ia-partdata-chart-title { margin-top: 4px; text-align: center; font-size: 12px; font-weight: 700; }
</style>
