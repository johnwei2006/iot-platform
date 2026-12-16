<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import '@/styles/cockpit.css';
import { loadCockpitData } from './cockpit-data';
import type { CockpitEntity, CockpitEntityKind, CockpitStats, CockpitDataset } from './cockpit-types';
import CockpitStatPanel from './components/cockpit-stat-panel.vue';
import CockpitMap from './components/cockpit-map.vue';
import SensorTrendDialog from './components/sensor-trend-dialog.vue';

const EMPTY_STATS: CockpitStats = {
  areaCount: 0,
  gatewayCount: 0,
  nodeCount: 0,
  sensorCount: 0,
  equipmentCount: 0,
  controlDeviceCount: 0,
  onlineGateway: 0,
  onlineNode: 0,
};

const KIND_OPTIONS: { value: CockpitEntityKind; label: string }[] = [
  { value: 'gateway', label: '网关' },
  { value: 'node', label: '节点' },
  { value: 'equipment', label: '装备' },
];

const dataset = ref<CockpitDataset | null>(null);
const loading = ref(true);
const selected = ref<CockpitEntity | null>(null);
const dialogVisible = ref(false);
const entityCardVisible = ref(false);
const visibleKinds = ref<CockpitEntityKind[]>(['gateway', 'node', 'equipment']);
const clock = ref('');
let clockTimer: number | undefined;

const stats = computed<CockpitStats>(() => dataset.value?.stats || EMPTY_STATS);
const metrics = computed(() => dataset.value?.metrics || []);
const dialogSensors = computed(() => {
  const entity = selected.value;
  if (!entity || entity.kind !== 'node') return [];
  return dataset.value?.sensorsByNode[entity.refId] || [];
});

function updateClock(): void {
  clock.value = new Date().toLocaleString('zh-CN', { hour12: false });
}

function load(): void {
  loading.value = true;
  loadCockpitData()
    .then((data) => {
      dataset.value = data;
      loading.value = false;
      if (data.errors.length) console.warn('[cockpit] 部分数据加载不完整:', data.errors.join('；'));
    })
    .catch((error: unknown) => {
      console.error('[cockpit] 驾驶舱数据加载失败:', error);
      loading.value = false;
    });
}

function onSelect(entity: CockpitEntity): void {
  selected.value = entity;
  const isNode = entity.kind === 'node';
  entityCardVisible.value = !isNode;
  dialogVisible.value = isNode;
}

function closeEntityCard(): void {
  entityCardVisible.value = false;
  selected.value = null;
}

onMounted(() => {
  updateClock();
  clockTimer = window.setInterval(updateClock, 1000);
  load();
});

onBeforeUnmount(() => {
  if (clockTimer !== undefined) window.clearInterval(clockTimer);
});
</script>

<template>
  <div class="cockpit-page">
    <header class="cockpit-topbar">
      <div class="cockpit-topbar__side">
        <span class="cockpit-status-dot" />
        <span>实时接入 · 本机构数据</span>
      </div>
      <h1 class="cockpit-title">中心运营驾驶舱</h1>
      <div class="cockpit-topbar__side cockpit-topbar__side--right">
        <span class="cockpit-topbar__clock">{{ clock }}</span>
        <el-button size="small" :loading="loading" @click="load">刷新</el-button>
      </div>
    </header>

    <div class="cockpit-body">
      <cockpit-stat-panel variant="metrics" :metrics="metrics" :stats="stats" :loading="loading" />
      <el-alert
        v-if="dataset?.errors.length"
        class="cockpit-alert"
        type="warning"
        :closable="false"
        :title="`部分数据未加载：${dataset.errors.join('；')}`"
        show-icon
      />
      <div class="cockpit-main">
        <cockpit-stat-panel variant="stats" :metrics="metrics" :stats="stats" :loading="loading" />
        <div class="cockpit-map-shell">
          <div class="cockpit-layerbar">
            <el-checkbox-group v-model="visibleKinds">
              <el-checkbox v-for="option in KIND_OPTIONS" :key="option.value" :value="option.value">
                {{ option.label }}
              </el-checkbox>
            </el-checkbox-group>
          </div>
          <cockpit-map
            v-if="dataset"
            :areas="dataset.areaFeatures"
            :entities="dataset.entities"
            :visible-kinds="visibleKinds"
            :selected-id="selected?.id"
            @select="onSelect"
          />
          <div v-else class="cockpit-map-fallback">{{ loading ? '正在加载地图数据…' : '暂无地图数据' }}</div>
          <div class="cockpit-map-tint" />
          <div v-if="entityCardVisible && selected" class="cockpit-entity-card">
            <div class="cockpit-entity-card__head">
              <div class="cockpit-entity-card__code">{{ selected.refId }}</div>
              <el-button size="small" @click="closeEntityCard">关闭</el-button>
            </div>
            <div v-for="(value, key) in selected.detail" :key="key" class="cockpit-entity-card__row">
              <span>{{ key }}</span>
              <span>{{ value }}</span>
            </div>
          </div>
        </div>
      </div>
    </div>

    <sensor-trend-dialog
      v-model="dialogVisible"
      :entity="selected"
      :sensors="dialogSensors"
      :latest-values="dataset?.sensorLatest || {}"
    />
  </div>
</template>
