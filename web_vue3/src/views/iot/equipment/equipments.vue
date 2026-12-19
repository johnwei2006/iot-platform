<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import { Search } from '@element-plus/icons-vue';
import {
  listEquipments,
  listEquipmentTypes,
  type EquipmentClassEntity,
  type EquipmentEntity,
} from '@/api/iot/equipment';

const { t } = useI18n();
const router = useRouter();
const loading = ref(false);
const rows = ref<EquipmentEntity[]>([]);
const classes = ref<EquipmentClassEntity[]>([]);
const keyword = ref('');
const classFilter = ref('');

const classMap = computed(() => new Map(classes.value.map((item) => [item.code, item.defaultName || item.code])));
const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase();
  return rows.value.filter((row) => {
    const matches = !kw || [row.code, row.name].some((v) => (v || '').toLowerCase().includes(kw));
    return matches && (!classFilter.value || row.classCode === classFilter.value);
  });
});

function className(code?: string) {
  return (code && classMap.value.get(code)) || code || '--';
}

function formatCoords(row: EquipmentEntity) {
  return row.longitude || row.latitude ? `${row.longitude ?? '--'}, ${row.latitude ?? '--'}` : '--';
}

async function load() {
  loading.value = true;
  try {
    const [eqRes, classRes] = await Promise.all([listEquipments(), listEquipmentTypes()]);
    rows.value = eqRes.data ?? [];
    classes.value = classRes.data ?? [];
  } catch (error) {
    ElMessage.error((error as Error).message || t('equipment.loadFailed'));
  } finally {
    loading.value = false;
  }
}

function openForm(row: EquipmentEntity, mode: 'view' | 'edit') {
  if (mode === 'view') {
    // 详情：进入独立装备详情路由（按装备类型页面名称渲染）
    void router.push({ name: 'IotEquipmentView', params: { id: row.id! } });
    return;
  }
  void router.push({ name: 'IotEquipmentForm', params: { id: row.id! }, query: { mode } });
}

onMounted(load);
</script>

<template>
  <div class="prod-page">
    <h2 class="page-title">{{ $t('equipment.listTitle') }}</h2>

    <div class="filter-bar">
      <el-input v-model="keyword" class="keyword-input" clearable :placeholder="$t('common.search')">
        <template #prefix><el-icon><Search /></el-icon></template>
      </el-input>
      <el-select v-model="classFilter" class="class-filter" clearable :placeholder="$t('equipment.className')">
        <el-option v-for="item in classes" :key="item.code" :label="item.defaultName || item.code" :value="item.code" />
      </el-select>
      <el-button type="primary" @click="load">{{ $t('common.search') }}</el-button>
      <el-button @click="keyword = ''; classFilter = ''">{{ $t('common.reset') }}</el-button>
    </div>

    <div class="table-card" v-loading="loading">
      <el-table :data="filtered" border style="width: 100%" :empty-text="$t('equipment.empty')">
        <el-table-column prop="code" :label="$t('equipment.code')" min-width="160" show-overflow-tooltip>
          <template #default="{ row }"><span class="mono">{{ row.code }}</span></template>
        </el-table-column>
        <el-table-column prop="name" :label="$t('equipment.name')" min-width="150" show-overflow-tooltip />
        <el-table-column :label="$t('equipment.className')" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ className(row.classCode) }}</template>
        </el-table-column>
        <el-table-column :label="$t('equipment.coords')" min-width="180" show-overflow-tooltip>
          <template #default="{ row }"><span class="mono">{{ formatCoords(row) }}</span></template>
        </el-table-column>
        <el-table-column prop="address" :label="$t('equipment.address')" min-width="220" show-overflow-tooltip>
          <template #default="{ row }">{{ row.address || '--' }}</template>
        </el-table-column>
        <el-table-column :label="$t('equipment.sensorCount')" width="120" align="center">
          <template #default="{ row }">{{ row.sensorCount ?? 0 }}</template>
        </el-table-column>
        <el-table-column :label="$t('equipment.deviceCount')" width="130" align="center">
          <template #default="{ row }">{{ row.deviceCount ?? 0 }}</template>
        </el-table-column>
        <el-table-column :label="$t('production.createDate')" min-width="170">
          <template #default="{ row }">{{ row.createTime ? row.createTime.replace('T', ' ').slice(0, 19) : '--' }}</template>
        </el-table-column>
        <el-table-column :label="$t('common.actions')" width="150" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" v-permission="'iot:equipment:view'" @click="openForm(row, 'view')">
              {{ $t('common.detail') }}
            </el-button>
            <el-button link type="primary" v-permission="'iot:equipment:edit'" @click="openForm(row, 'edit')">
              {{ $t('common.edit') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<style scoped>
.prod-page { padding: 20px 24px 32px; }
.page-title { margin: 0 0 20px; font-size: 20px; font-weight: 600; color: #303133; }
.filter-bar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 16px; }
.keyword-input { width: 220px; }
.class-filter { width: 180px; }
.table-card { background: #fff; border: 1px solid #ebeef5; border-radius: 4px; padding: 4px; }
.mono { font-family: monospace; }
</style>
