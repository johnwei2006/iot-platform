<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import { listUpgradeRecords, type UpgradeRecordRow } from '@/api/iot/firmwareUpgrade';
import UpgradeStepsDialog from './components/UpgradeStepsDialog.vue';

const { t } = useI18n();
const loading = ref(false);
const rows = ref<UpgradeRecordRow[]>([]);
const total = ref(0);
const page = ref(1);
const size = ref(20);

const filters = reactive({
  gatewayCode: '',
  version: '',
  firmwareType: '' as number | '',
  status: '' as number | '',
  dateRange: [] as string[],
});

const typeOptions = [1, 2, 3, 4];
const statusOptions = [1, 2, 3, 4, 5, 6];
const stepsVisible = ref(false);
const selectedRecordId = ref('');

const typeName = (type?: number) => {
  if (!type) return '--';
  const key = `firmware.type_${type}`;
  const translated = t(key);
  return translated === key ? String(type) : translated;
};

const statusName = (status?: number | null, text?: string) => {
  if (text) return text;
  if (!status) return t('firmware.statusPending');
  const key = `firmware.status_${status}`;
  const translated = t(key);
  return translated === key ? String(status) : translated;
};

function formatTime(value?: string) {
  if (!value) return '--';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}

function indexMethod(index: number) {
  return (page.value - 1) * size.value + index + 1;
}

async function load() {
  loading.value = true;
  try {
    const res = await listUpgradeRecords({
      page: page.value,
      size: size.value,
      gatewayCode: filters.gatewayCode || undefined,
      version: filters.version || undefined,
      firmwareType: filters.firmwareType === '' ? undefined : filters.firmwareType,
      status: filters.status === '' ? undefined : filters.status,
      startDate: filters.dateRange[0],
      endDate: filters.dateRange[1],
    });
    rows.value = res.data?.records ?? [];
    total.value = res.data?.total ?? 0;
  } catch {
    ElMessage.error(t('firmware.loadFailed'));
  } finally {
    loading.value = false;
  }
}

function resetFilters() {
  filters.gatewayCode = '';
  filters.version = '';
  filters.firmwareType = '';
  filters.status = '';
  filters.dateRange = [];
  page.value = 1;
  void load();
}

function openSteps(row: UpgradeRecordRow) {
  selectedRecordId.value = row.id;
  stepsVisible.value = true;
}

onMounted(load);
</script>

<template>
  <div class="history-page">
    <div class="toolbar">
      <el-input v-model="filters.gatewayCode" clearable :placeholder="$t('firmware.gatewayCode')" style="width: 170px" />
      <el-input v-model="filters.version" clearable :placeholder="$t('firmware.version')" style="width: 150px" />
      <el-select v-model="filters.firmwareType" clearable :placeholder="$t('firmware.firmwareType')" style="width: 150px">
        <el-option v-for="type in typeOptions" :key="type" :label="typeName(type)" :value="type" />
      </el-select>
      <el-select v-model="filters.status" clearable :placeholder="$t('firmware.status')" style="width: 140px">
        <el-option v-for="status in statusOptions" :key="status" :label="statusName(status)" :value="status" />
      </el-select>
      <el-date-picker
        v-model="filters.dateRange"
        type="daterange"
        value-format="YYYY-MM-DD"
        :range-separator="$t('firmware.to')"
        :start-placeholder="$t('firmware.startDate')"
        :end-placeholder="$t('firmware.endDate')"
        style="width: 240px"
      />
      <el-button type="primary" @click="load">{{ $t('firmware.search') }}</el-button>
      <el-button @click="resetFilters">{{ $t('firmware.reset') }}</el-button>
    </div>

    <el-table :data="rows" border stripe v-loading="loading" size="small">
      <el-table-column type="index" :index="indexMethod" :label="$t('firmware.seq')" width="60" />
      <el-table-column :label="$t('firmware.gatewayCode')" prop="gatewayCode" min-width="150" show-overflow-tooltip />
      <el-table-column :label="$t('firmware.firmwareType')" min-width="120">
        <template #default="{ row }">{{ typeName(row.firmwareType) }}</template>
      </el-table-column>
      <el-table-column :label="$t('firmware.status')" min-width="110">
        <template #default="{ row }">{{ statusName(row.status, row.statusText) }}</template>
      </el-table-column>
      <el-table-column :label="$t('firmware.progress')" prop="percent" min-width="110" />
      <el-table-column :label="$t('firmware.sourceVersion')" prop="sourceVersion" min-width="120" show-overflow-tooltip />
      <el-table-column :label="$t('firmware.targetVersion')" prop="targetVersion" min-width="120" show-overflow-tooltip />
      <el-table-column :label="$t('firmware.startedAt')" min-width="160">
        <template #default="{ row }">{{ formatTime(row.startedAt) }}</template>
      </el-table-column>
      <el-table-column :label="$t('firmware.finishedAt')" min-width="160">
        <template #default="{ row }">{{ formatTime(row.finishedAt) }}</template>
      </el-table-column>
      <el-table-column :label="$t('firmware.steps')" width="100" fixed="right">
        <template #default="{ row }">
          <el-button v-permission="'production:gateway_firmware:history:view'" link type="primary" size="small" @click="openSteps(row)">
            {{ $t('firmware.viewSteps') }}
          </el-button>
        </template>
      </el-table-column>
      <template #empty><div class="empty">{{ $t('firmware.empty') }}</div></template>
    </el-table>

    <div class="pager">
      <el-pagination
        background
        layout="total, sizes, prev, pager, next"
        :total="total"
        :current-page="page"
        :page-size="size"
        :page-sizes="[10, 20, 50, 100]"
        @current-change="(p: number) => { page = p; load(); }"
        @size-change="(s: number) => { size = s; page = 1; load(); }"
      />
    </div>

    <UpgradeStepsDialog v-model:visible="stepsVisible" :record-id="selectedRecordId" />
  </div>
</template>

<style scoped>
.toolbar { display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 12px; }
.pager { display: flex; justify-content: flex-end; margin-top: 12px; }
.empty { padding: 24px; color: #909399; text-align: center; }
:deep(.el-table th.el-table__cell) { background: #f5f7fa; color: #606266; font-weight: 600; }
:deep(.el-table .cell) { font-size: 13px; }
</style>
