<script setup lang="ts">
import { computed } from 'vue';
import type { SensorHistoryPoint } from '@/api/iot/sensor';
import type { FertDeviceSlot } from './fertilizer-utils';
import KbLineChart from '@/components/KbLineChart.vue';

const props = defineProps<{
  levelVisible: boolean;
  levelValue: number | undefined;
  valve: FertDeviceSlot;
  opening: number | null;
  canControl: boolean;
  historyVisible: boolean;
  historyTitle: string;
  historyPoints: SensorHistoryPoint[];
  historyUnit: string;
  historyLoading: boolean;
}>();
const emit = defineEmits<{
  'update:levelVisible': [value: boolean];
  'update:levelValue': [value: number | undefined];
  'update:historyVisible': [value: boolean];
  'submit-level': [];
  'refresh-history': [];
}>();

const levelVisible = computed({
  get: () => props.levelVisible,
  set: (value: boolean) => emit('update:levelVisible', value),
});
const levelValue = computed({
  get: () => props.levelValue,
  set: (value: number | undefined) => emit('update:levelValue', value),
});
const validLevel = computed(() => props.canControl && props.valve.online && !props.valve.applying
  && props.levelValue != null && Number.isFinite(props.levelValue) && props.levelValue >= 0 && props.levelValue <= 100);
const historyVisible = computed({
  get: () => props.historyVisible,
  set: (value: boolean) => emit('update:historyVisible', value),
});
const chartPoints = computed(() => props.historyPoints.map((point) => {
  const date = new Date(point.ts);
  const pad = (num: number) => String(num).padStart(2, '0');
  return { label: `${pad(date.getHours())}:${pad(date.getMinutes())}`, value: point.senval };
}));
</script>

<template>
  <el-dialog v-model="levelVisible" class="fh-dialog" :title="$t('equipment.levelTitle')" width="min(390px, 94vw)" append-to-body>
    <div class="fh-valve-info">
      <span>{{ valve.name }}<small>{{ [valve.partName, valve.code].filter(Boolean).join(' · ') }}</small></span>
      <strong>{{ opening == null ? '--' : opening + '%' }}</strong>
    </div>
    <p class="fh-dialog-hint">{{ $t('equipment.levelPrompt') }}</p>
    <el-input-number v-model="levelValue" :min="0" :max="100" :step="5" :precision="0" style="width: 100%" />
    <template #footer>
      <el-button @click="levelVisible = false">{{ $t('common.cancel') }}</el-button>
      <el-button type="primary" :disabled="!validLevel" @click="emit('submit-level')">{{ $t('common.confirm') }}</el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="historyVisible" class="fh-dialog" :title="`${$t('equipment.historyTitle')} · ${historyTitle} · 24 h`" width="min(760px, 94vw)" append-to-body>
    <div v-loading="historyLoading">
      <KbLineChart v-if="chartPoints.length" :points="chartPoints" :unit="historyUnit" :height="280" area />
      <el-empty v-else :description="$t('sensor.noHistoryData')" :image-size="80" />
    </div>
    <template #footer>
      <el-button :disabled="historyLoading" @click="emit('refresh-history')">{{ $t('common.refresh') }}</el-button>
      <el-button @click="historyVisible = false">{{ $t('common.cancel') }}</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.fh-valve-info { display: flex; align-items: center; justify-content: space-between; gap: 10px;
  margin: 4px 0 16px; padding: 14px; background: #eff6fb; color: #163456; border-radius: 8px; overflow-wrap: anywhere; }
.fh-valve-info small { display: block; color: #597088; margin-top: 4px; }
.fh-valve-info strong { font-size: 22px; color: #077969; }
.fh-dialog-hint { margin: 0 0 10px; color: #64748b; font-size: 12px; }
</style>
