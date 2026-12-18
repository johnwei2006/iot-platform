<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import MultiSensorChart from './components/multi-sensor-chart.vue';
import { listAreas, type AreaEntity } from '@/api/iot/area';
import { listNodes, type NodeEntity } from '@/api/iot/node';
import {
  getSensorHistory,
  getSensorHistoryPage,
  listSensorGroups,
  listSensors,
  type SensorEntity,
  type SensorGroupEntity,
  type SensorHistoryPoint,
} from '@/api/iot/sensor';

interface ChartSeries {
  name: string;
  unit?: string;
  points: { ts: number; value: number }[];
}

interface TableColumn {
  key: string;
  label: string;
  unit?: string;
}

interface TableRow {
  ts: number;
  [key: string]: number | string;
}

const route = useRoute();
const router = useRouter();
const { t } = useI18n();

const loading = ref(false);
const groups = ref<SensorGroupEntity[]>([]);
const sensors = ref<SensorEntity[]>([]);
const areas = ref<AreaEntity[]>([]);
const nodes = ref<NodeEntity[]>([]);
const activeGroupId = ref('');
const selectedAreaId = ref('');
const selectedNodeCode = ref('');
const dataType = ref<'RAW'>('RAW');
const range = ref<number[]>([]);
const activeTab = ref<'chart' | 'table'>('chart');
const chartSeries = ref<ChartSeries[]>([]);
const tableColumns = ref<TableColumn[]>([]);
const tableRows = ref<TableRow[]>([]);
const tablePage = ref(1);
const tablePageSize = ref(20);
const tableTotal = ref(0);

const groupOptions = computed(() => groups.value.map((g) => ({ label: g.groupName, value: g.id })));
const areaOptions = computed(() => areas.value.map((a) => ({ label: a.areaName, value: a.id })));
const nodeOptions = computed(() => nodes.value.map((n) => ({
  label: n.nodeName ? `${n.nodeCode} - ${n.nodeName}` : n.nodeCode,
  value: n.nodeCode,
})));
const selectedGroup = computed(() => groups.value.find((g) => g.id === activeGroupId.value));
const selectedArea = computed(() => areas.value.find((a) => a.id === selectedAreaId.value));
const selectedNode = computed(() => nodes.value.find((n) => n.nodeCode === selectedNodeCode.value));
const areaSensors = computed(() => sensors.value.filter((s) => s.areaId === selectedAreaId.value));
const nodeSensors = computed(() => sensors.value.filter((s) => s.nodeCode === selectedNodeCode.value));

function parseCodes(raw?: string): string[] {
  if (!raw) return [];
  try {
    const parsed: unknown = JSON.parse(raw);
    if (Array.isArray(parsed)) return parsed.map(String);
  } catch {
    // 兼容旧数据：逗号分隔
  }
  return raw.split(',').map((s) => s.trim()).filter(Boolean);
}

const selectedSensors = computed<SensorEntity[]>(() => {
  const codes = parseCodes(selectedGroup.value?.sensorCodes);
  const list: SensorEntity[] = [];
  for (const code of codes) {
    const s = sensors.value.find((x) => x.sensorCode === code);
    if (s) list.push(s);
  }
  return list;
});

function defaultRange(): number[] {
  const to = Date.now();
  const from = to - 7 * 24 * 60 * 60 * 1000;
  return [from, to];
}

const rangeShortcuts = [
  {
    text: computed(() => t('sensorData.rangeToday')),
    value: (): [Date, Date] => {
      const start = new Date();
      start.setHours(0, 0, 0, 0);
      return [start, new Date()];
    },
  },
  {
    text: computed(() => t('sensorData.range3d')),
    value: (): [Date, Date] => [new Date(Date.now() - 3 * 24 * 60 * 60 * 1000), new Date()],
  },
  {
    text: computed(() => t('sensorData.range7d')),
    value: (): [Date, Date] => [new Date(Date.now() - 7 * 24 * 60 * 60 * 1000), new Date()],
  },
  {
    text: computed(() => t('sensorData.range30d')),
    value: (): [Date, Date] => [new Date(Date.now() - 30 * 24 * 60 * 60 * 1000), new Date()],
  },
];

async function loadBase() {
  loading.value = true;
  try {
    const [groupRes, sensorRes, areaRes, nodeRes] = await Promise.all([
      listSensorGroups(), listSensors(), listAreas(), listNodes(),
    ]);
    groups.value = groupRes.data || [];
    sensors.value = sensorRes.data || [];
    areas.value = areaRes.data || [];
    nodes.value = nodeRes.data || [];
    selectedAreaId.value = areas.value[0]?.id || '';
    const queryId = route.query.groupId as string | undefined;
    activeGroupId.value = queryId && groups.value.some((g) => g.id === queryId)
      ? queryId
      : groups.value[0]?.id || '';
  } catch (error) {
    ElMessage.error((error as Error).message || t('sensorData.loadFailed'));
  } finally {
    loading.value = false;
  }
}

async function loadData() {
  const list = selectedNodeCode.value ? nodeSensors.value : selectedSensors.value;
  if (!list.length || range.value.length !== 2) {
    chartSeries.value = [];
    return;
  }
  const [from, to] = range.value;
  if (!from || !to || from >= to) return;
  loading.value = true;
  try {
    const results = await Promise.all(
      list.map(async (s) => {
        const res = await getSensorHistory(s.id, from, to);
        return { sensor: s, points: res.data || [] };
      }),
    );
    chartSeries.value = results.map(({ sensor, points }) => ({
      name: sensor.sensorName || sensor.sensorCode,
      unit: sensor.unit || undefined,
      points: points.map((p) => ({ ts: p.ts, value: p.senval })),
    }));
  } catch (error) {
    ElMessage.error((error as Error).message || t('sensorData.historyLoadFailed'));
  } finally {
    loading.value = false;
  }
}

interface SensorPoints {
  sensor: SensorEntity;
  points: SensorHistoryPoint[];
}

/** 按时间戳把多传感器读数合并成表格行，时间倒序。 */
function pivotRows(results: SensorPoints[]): TableRow[] {
  const rows = new Map<number, TableRow>();
  for (const { sensor, points } of results) {
    for (const point of points) {
      let row = rows.get(point.ts);
      if (!row) {
        row = { ts: point.ts };
        rows.set(point.ts, row);
      }
      row[sensor.sensorCode] = point.senval;
    }
  }
  return Array.from(rows.values()).sort((a, b) => b.ts - a.ts);
}

/** 表格数据与传感器组合无关：按当前区域下全部传感器 + 时间范围服务端分页展示。 */
async function loadTableData(resetPage = false) {
  if (resetPage) tablePage.value = 1;
  const list = selectedNodeCode.value ? nodeSensors.value : areaSensors.value;
  if (!list.length || range.value.length !== 2) {
    tableColumns.value = [];
    tableRows.value = [];
    tableTotal.value = 0;
    tablePage.value = 1;
    return;
  }
  const [from, to] = range.value;
  if (!from || !to || from >= to) return;
  loading.value = true;
  try {
    const results = await Promise.all(
      list.map(async (s) => {
        const res = await getSensorHistoryPage(s.id, from, to, tablePage.value, tablePageSize.value);
        return {
          sensor: s,
          points: res.data?.data || [],
          total: res.data?.total || 0,
        };
      }),
    );
    tableColumns.value = results.map(({ sensor }) => ({
      key: sensor.sensorCode,
      label: `${sensor.sensorCode} - ${sensor.sensorName || ''}`,
      unit: sensor.unit || undefined,
    }));
    tableRows.value = pivotRows(results);
    // 同一区域/节点下传感器同步上报，点数一致；以第一个传感器的点数作为分页总数。
    tableTotal.value = results[0]?.total || 0;
  } catch (error) {
    ElMessage.error((error as Error).message || t('sensorData.historyLoadFailed'));
  } finally {
    loading.value = false;
  }
}

function onTablePageChange(page: number) {
  if (page === tablePage.value) return;
  tablePage.value = page;
  void loadTableData();
}

function onTableSizeChange(size: number) {
  if (size === tablePageSize.value) return;
  tablePageSize.value = size;
  tablePage.value = 1;
  void loadTableData();
}

function downloadCsv(head: string[], lines: string[]) {
  const blob = new Blob(['\uFEFF' + [head.join(','), ...lines].join('\r\n')], {
    type: 'text/csv;charset=utf-8',
  });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = `${t('sensorData.title')}_${new Date().toISOString().slice(0, 10)}.csv`;
  link.click();
  URL.revokeObjectURL(url);
}

async function exportCsv() {
  if (activeTab.value === 'chart') {
    if (!chartSeries.value.some((s) => s.points.length > 0)) {
      ElMessage.warning(t('sensorData.noExportData'));
      return;
    }
    downloadCsv(
      [t('sensorData.time'), t('sensor.name'), t('sensorData.value'), t('sensor.unit')],
      chartSeries.value.flatMap((s) => s.points.map((p) =>
        [new Date(p.ts).toLocaleString('zh-CN'), s.name, p.value, s.unit || '']
          .map((v) => `"${String(v).replace(/"/g, '""')}"`)
          .join(','),
      )),
    );
    return;
  }

  // 表格导出保留全量历史，不受当前页限制。
  const list = selectedNodeCode.value ? nodeSensors.value : areaSensors.value;
  if (!list.length || range.value.length !== 2) {
    ElMessage.warning(t('sensorData.noExportData'));
    return;
  }
  const [from, to] = range.value;
  loading.value = true;
  try {
    const results = await Promise.all(
      list.map(async (s) => ({
        sensor: s,
        points: (await getSensorHistory(s.id, from, to)).data || [],
      })),
    );
    const cols = results.map(({ sensor }) => ({
      key: sensor.sensorCode,
      label: `${sensor.sensorCode} - ${sensor.sensorName || ''}`,
    }));
    const rows = pivotRows(results);
    if (!rows.length) {
      ElMessage.warning(t('sensorData.noExportData'));
      return;
    }
    downloadCsv(
      [t('sensorData.time'), ...cols.map((c) => c.label)],
      rows.map((r) =>
        [new Date(r.ts).toLocaleString('zh-CN'), ...cols.map((c) => r[c.key] ?? '')]
          .map((v) => `"${String(v).replace(/"/g, '""')}"`)
          .join(','),
      ),
    );
  } catch (error) {
    ElMessage.error((error as Error).message || t('sensorData.historyLoadFailed'));
  } finally {
    loading.value = false;
  }
}

function goGroups() {
  router.push({ name: 'SensorGroupManage' });
}

function refresh() {
  if (activeTab.value === 'table') {
    void loadTableData();
  } else {
    void loadData();
  }
}

watch([activeGroupId, selectedNodeCode, () => range.value[0], () => range.value[1]], () => {
  if (activeTab.value === 'table') {
    void loadTableData(true);
  } else {
    void loadData();
  }
});

watch(selectedAreaId, () => {
  if (activeTab.value === 'table') void loadTableData(true);
});

watch(activeTab, (tab) => {
  if (tab === 'table') void loadTableData(true);
});

onMounted(() => {
  range.value = defaultRange();
  void loadBase();
});
</script>

<template>
  <div v-loading="loading" class="sensor-data">
    <el-card shadow="never">
      <template #header>
        <div class="page-header">
          <span class="page-title">{{ $t('sensorData.title') }}</span>
          <div class="page-actions">
            <el-button v-permission="'iot:sensor_data:group'" plain @click="goGroups">{{ $t('sensorData.groupManage') }}</el-button>
            <el-button v-permission="'iot:sensor_data:export'" @click="exportCsv">{{ $t('common.export') }}</el-button>
            <el-button type="success" plain @click="refresh">{{ $t('common.refresh') }}</el-button>
          </div>
        </div>
      </template>

      <el-form :inline="true" class="filters">
        <el-form-item :label="$t('sensorData.node')">
          <el-select
            v-model="selectedNodeCode"
            :placeholder="$t('sensorData.selectNode')"
            clearable
            filterable
            style="width: 240px"
          >
            <el-option v-for="n in nodeOptions" :key="n.value" :label="n.label" :value="n.value" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="activeTab === 'chart' && !selectedNodeCode" :label="$t('sensorData.group')">
          <el-select
            v-model="activeGroupId"
            :placeholder="$t('sensorData.selectGroup')"
            clearable
            style="width: 240px"
          >
            <el-option v-for="g in groupOptions" :key="g.value" :label="g.label" :value="g.value" />
          </el-select>
        </el-form-item>
        <el-form-item v-else-if="!selectedNodeCode" :label="$t('sensorData.area')">
          <el-select
            v-model="selectedAreaId"
            :placeholder="$t('sensorData.selectArea')"
            clearable
            style="width: 240px"
          >
            <el-option v-for="a in areaOptions" :key="a.value" :label="a.label" :value="a.value" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="activeTab === 'table'" :label="$t('sensorData.dataType')">
          <el-select v-model="dataType" style="width: 140px">
            <el-option :label="$t('sensorData.rawData')" value="RAW" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('sensorData.timeRange')">
          <el-date-picker
            v-model="range"
            type="datetimerange"
            value-format="x"
            :range-separator="$t('sensorData.to')"
            :start-placeholder="$t('sensorData.startTime')"
            :end-placeholder="$t('sensorData.endTime')"
            :shortcuts="rangeShortcuts"
            :clearable="false"
            style="width: 360px"
          />
        </el-form-item>
        <el-form-item>
          <span class="hint">
            {{ activeTab === 'chart'
              ? $t('sensorData.selectedPoints', { count: selectedNodeCode ? nodeSensors.length : selectedSensors.length })
              : $t('sensorData.selectedPoints', { count: selectedNodeCode ? nodeSensors.length : areaSensors.length }) }}
          </span>
        </el-form-item>
      </el-form>

      <el-tabs v-model="activeTab">
        <el-tab-pane :label="$t('sensorData.tabChart')" name="chart">
          <el-empty v-if="!chartSeries.length" :description="$t('sensorData.noChartData')" :image-size="90" />
          <MultiSensorChart v-else :series="chartSeries" :height="480" />
        </el-tab-pane>
        <el-tab-pane :label="$t('sensorData.tabTable')" name="table">
          <div v-if="tableColumns.length" class="table-area-header">
            {{ selectedNode ? (selectedNode.nodeName ? `${selectedNode.nodeCode} - ${selectedNode.nodeName}` : selectedNode.nodeCode) : (selectedArea?.areaName || '--') }}
          </div>
          <el-table
            v-if="tableColumns.length"
            :data="tableRows"
            border
            stripe
            max-height="480"
            default-sort="{ prop: 'ts', order: 'descending' }"
          >
            <el-table-column :label="$t('sensorData.time')" min-width="180" fixed>
              <template #default="{ row }">{{ new Date(row.ts).toLocaleString('zh-CN') }}</template>
            </el-table-column>
            <el-table-column
              v-for="col in tableColumns"
              :key="col.key"
              :label="col.label"
              min-width="170"
            >
              <template #default="{ row }">{{ row[col.key] ?? '--' }}</template>
            </el-table-column>
          </el-table>
          <el-empty v-else :description="$t('sensorData.noTableData')" :image-size="90" />
          <div v-if="tableColumns.length" class="pagination-bar">
            <el-pagination
              :current-page="tablePage"
              :page-size="tablePageSize"
              :page-sizes="[20, 50, 100]"
              :total="tableTotal"
              layout="total, sizes, prev, pager, next, jumper"
              @current-change="onTablePageChange"
              @size-change="onTableSizeChange"
            />
          </div>
        </el-tab-pane>
      </el-tabs>
    </el-card>
  </div>
</template>

<style scoped>
.sensor-data :deep(.el-card__header) { padding: 12px 20px; }
.page-header { display: flex; align-items: center; justify-content: space-between; }
.page-title { font-size: 16px; font-weight: 700; letter-spacing: 0.3px; }
.page-actions { display: flex; gap: 8px; }
.filters { margin-bottom: 6px; }
.hint { color: #909399; font-size: 12px; }
.table-area-header {
  background: #409eff;
  color: #fff;
  font-weight: 600;
  text-align: center;
  padding: 8px 0;
  border: 1px solid #409eff;
  border-bottom: 0;
}
.pagination-bar { display: flex; justify-content: flex-end; margin-top: 10px; }
</style>
