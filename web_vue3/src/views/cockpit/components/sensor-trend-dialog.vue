<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import * as echarts from 'echarts';
import { getSensorHistory, type SensorEntity } from '@/api/iot/sensor';
import type { CockpitEntity, SensorLatest } from '../cockpit-types';

interface ChartSeries {
  name: string;
  unit?: string;
  points: [number, number][];
}

type RangeKey = 'today' | '24h' | '7d';
const RANGES: { value: RangeKey; label: string }[] = [
  { value: 'today', label: '今日' },
  { value: '24h', label: '近24小时' },
  { value: '7d', label: '近7天' },
];
const COLORS = ['#00d8ff', '#2fe698', '#f5c344', '#ff8f6b', '#7a8fff', '#4fc3f7', '#ff6b6b', '#b6f36a'];

const props = defineProps<{
  modelValue: boolean;
  entity: CockpitEntity | null;
  sensors: SensorEntity[];
  latestValues: Record<string, SensorLatest>;
}>();
const emit = defineEmits<{ 'update:modelValue': [value: boolean] }>();

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value),
});
const dialogTitle = computed(() => (props.entity ? `${props.entity.name} · 传感器数据` : '传感器数据'));
const host = ref<HTMLDivElement | null>(null);
const range = ref<RangeKey>('today');
const selectedIds = ref<string[]>([]);
const series = ref<ChartSeries[]>([]);
const loading = ref(false);
let chart: echarts.ECharts | null = null;

function latestOf(sensor: SensorEntity): SensorLatest | undefined {
  if (!sensor.sensorCode) return undefined;
  return props.latestValues[sensor.sensorCode];
}

function toggleSensor(id: string): void {
  const index = selectedIds.value.indexOf(id);
  if (index >= 0) selectedIds.value.splice(index, 1);
  else selectedIds.value.push(id);
  if (selectedIds.value.length > 8) selectedIds.value.shift();
}

function timeRange(): [number, number] {
  const to = Date.now();
  if (range.value === '7d') return [to - 7 * 86400000, to];
  if (range.value === '24h') return [to - 86400000, to];
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  return [today.getTime(), to];
}

function renderChart(): void {
  if (!chart) return;
  const units = [...new Set(series.value.map((item) => item.unit).filter(Boolean))] as string[];
  const leftUnit = units[0] || '';
  const rightUnit = units[1] || '';
  const axis = (unit: string, position: 'left' | 'right') => ({
    type: 'value' as const,
    name: unit,
    position,
    scale: true,
    axisLine: { show: false },
    axisLabel: { color: '#9fc4e8' },
    splitLine: { show: position === 'left', lineStyle: { color: 'rgba(42,74,53,.55)' } },
  });
  chart.setOption({
    color: COLORS,
    textStyle: { color: '#9fc4e8' },
    animationDuration: 300,
    tooltip: {
      trigger: 'axis',
      backgroundColor: '#0d2136',
      borderColor: 'rgba(0,216,255,.32)',
      textStyle: { color: '#e8f4ff', fontSize: 12 },
      axisPointer: { type: 'cross', lineStyle: { color: 'rgba(0,216,255,.5)' } },
    },
    legend: { top: 0, type: 'scroll', textStyle: { color: '#e8f4ff' }, itemWidth: 12, itemHeight: 8 },
    grid: { left: 52, right: rightUnit ? 52 : 24, top: 38, bottom: 58 },
    xAxis: {
      type: 'time',
      axisLine: { lineStyle: { color: 'rgba(0,216,255,.24)' } },
      axisLabel: { color: '#9fc4e8', formatter: (value: number) => new Date(value).toTimeString().slice(0, 5) },
      splitLine: { show: false },
    },
    yAxis: [axis(leftUnit, 'left'), ...(rightUnit ? [axis(rightUnit, 'right')] : [])],
    dataZoom: [
      { type: 'inside', throttle: 50 },
      {
        type: 'slider',
        height: 18,
        bottom: 8,
        backgroundColor: '#081527',
        fillerColor: 'rgba(0,216,255,.15)',
        borderColor: 'rgba(0,216,255,.28)',
        handleStyle: { color: '#00d8ff' },
        textStyle: { color: '#9fc4e8' },
      },
    ],
    series: series.value.map((item, index) => ({
      name: item.name,
      type: 'line' as const,
      smooth: true,
      showSymbol: false,
      yAxisIndex: rightUnit && item.unit === rightUnit ? 1 : 0,
      data: item.points,
      lineStyle: { width: 2 },
      itemStyle: { color: COLORS[index % COLORS.length] },
    })),
  }, true);
}

function loadHistory(): void {
  const targets = props.sensors.filter((sensor) => selectedIds.value.includes(sensor.id));
  if (!props.entity || !targets.length) {
    series.value = [];
    nextTick(renderChart);
    return;
  }
  loading.value = true;
  const [from, to] = timeRange();
  Promise.allSettled(targets.map((sensor) => getSensorHistory(sensor.id, from, to)
    .then((res) => ({ sensor, points: res.data || [] }))))
    .then((results) => {
      series.value = results.flatMap((result, index) => {
        if (result.status !== 'fulfilled') {
          console.error(`[cockpit] 传感器曲线加载失败: ${targets[index].id}`, result.reason);
          return [];
        }
        const { sensor, points } = result.value;
        return [{
          name: sensor.sensorName || sensor.sensorCode || sensor.id,
          unit: sensor.unit || points[0]?.unit || '',
          points: points.slice(-720).map((point) => [point.ts, point.senval] as [number, number]),
        }];
      });
      loading.value = false;
      nextTick(renderChart);
    });
}

function resize(): void {
  chart?.resize();
}

watch(() => [props.modelValue, props.entity?.id, props.sensors.length], () => {
  if (!props.modelValue) return;
  selectedIds.value = props.sensors.slice(0, 6).map((sensor) => sensor.id);
  loadHistory();
  nextTick(() => {
    if (!chart && host.value) chart = echarts.init(host.value);
    renderChart();
  });
});
watch([range, selectedIds], loadHistory);
watch(series, () => nextTick(renderChart), { deep: true });

onMounted(() => {
  if (host.value) chart = echarts.init(host.value);
  window.addEventListener('resize', resize);
});
onBeforeUnmount(() => {
  window.removeEventListener('resize', resize);
  chart?.dispose();
  chart = null;
});
</script>

<template>
  <el-dialog v-model="visible" class="cockpit-dialog" width="920px" :title="dialogTitle"
    :close-on-click-modal="false" :destroy-on-close="false">
    <div v-if="entity" class="cockpit-dialog__section-title">基础信息</div>
    <div v-for="(value, key) in entity?.detail || {}" :key="key" class="cockpit-entity-card__row">
      <span>{{ key }}</span>
      <span :class="key === '在线状态' ? (entity?.online ? 'cockpit-entity-card__online' : 'cockpit-entity-card__offline') : ''">{{ value }}</span>
    </div>
    <div class="cockpit-dialog__section-title">实时传感器（点击卡片切换曲线）</div>
    <div class="cockpit-dialog__sensors">
      <button v-for="sensor in sensors" :key="sensor.id" type="button" class="cockpit-dialog__sensor"
        :class="{ 'is-active': selectedIds.includes(sensor.id) }" @click="toggleSensor(sensor.id)">
        <span class="cockpit-dialog__sensor-value">
          {{ latestOf(sensor)?.value ?? '--' }}<small>{{ latestOf(sensor)?.unit || sensor.unit || '' }}</small>
        </span>
        <span class="cockpit-dialog__sensor-name">{{ sensor.sensorName || sensor.sensorCode || sensor.id }}</span>
      </button>
    </div>
    <div class="cockpit-dialog__section-title">
      历史曲线
      <el-radio-group v-model="range" size="small" style="margin-left: 12px">
        <el-radio-button v-for="item in RANGES" :key="item.value" :value="item.value">{{ item.label }}</el-radio-button>
      </el-radio-group>
    </div>
    <div ref="host" class="cockpit-dialog__chart" />
    <div v-if="loading" class="cockpit-dialog__empty">正在加载曲线…</div>
    <div v-else-if="!series.length" class="cockpit-dialog__empty">暂无传感器历史数据，请检查设备上报。</div>
  </el-dialog>
</template>
