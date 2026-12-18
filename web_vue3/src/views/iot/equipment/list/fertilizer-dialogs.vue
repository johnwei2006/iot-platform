<script setup lang="ts">
import { computed } from 'vue';
import type { SensorHistoryPoint } from '@/api/iot/sensor';
import KbLineChart from '@/components/KbLineChart.vue';

const props = defineProps<{
  levelVisible: boolean;
  levelValue: number;
  historyVisible: boolean;
  historyTitle: string;
  historyPoints: SensorHistoryPoint[];
  historyUnit: string;
  historyLoading: boolean;
}>();
const emit = defineEmits<{
  'update:levelVisible': [value: boolean];
  'update:levelValue': [value: number];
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
  set: (value: number) => emit('update:levelValue', value),
});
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
  <el-dialog v-model="levelVisible" class="fh-dialog" :title="$t('equipment.levelTitle')" width="380px">
    <p class="fh-dialog-hint">{{ $t('equipment.levelPrompt') }}</p>
    <el-input-number v-model="levelValue" :min="0" :max="100" :step="5" style="width: 100%" />
    <template #footer>
      <el-button @click="levelVisible = false">{{ $t('common.cancel') }}</el-button>
      <el-button type="primary" @click="emit('submit-level')">{{ $t('common.confirm') }}</el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="historyVisible" class="fh-dialog" :title="`${$t('equipment.historyTitle')} - ${historyTitle}`" width="760px">
    <div v-loading="historyLoading">
      <KbLineChart v-if="chartPoints.length" :points="chartPoints" :unit="historyUnit" :height="280" area />
      <el-empty v-else :description="$t('sensor.noHistoryData')" :image-size="80" />
    </div>
    <template #footer>
      <el-button @click="emit('refresh-history')">{{ $t('common.refresh') }}</el-button>
      <el-button @click="historyVisible = false">{{ $t('common.cancel') }}</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.fh-dialog-hint { margin: 0 0 10px; color: #64748b; font-size: 12px; }
</style>
