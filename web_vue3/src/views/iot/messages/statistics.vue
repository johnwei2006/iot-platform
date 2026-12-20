<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage } from 'element-plus';
import { useUserStore } from '@/stores/modules/user';
import { getMessageStats, type MessageStats, type StatItem } from '@/api/iot/messageAdmin';

const userStore = useUserStore();
const loading = ref(false);
const stats = ref<MessageStats | null>(null);
const filters = reactive({
  orgCode: '',
  range: [] as string[],
});

const summary = computed(() => [
  { label: '消息总数', value: stats.value?.totalMessages ?? 0 },
  { label: '接收人数', value: stats.value?.totalReceivers ?? 0 },
  { label: '渠道投递', value: stats.value?.totalDeliveries ?? 0 },
  { label: '成功投递', value: stats.value?.sentCount ?? 0 },
  { label: '失败投递', value: stats.value?.failedCount ?? 0 },
  { label: '成功率', value: `${stats.value?.successRate ?? 0}%` },
]);

const tables = computed(() => [
  { title: '按机构', items: stats.value?.byOrg ?? [] },
  { title: '按业务类型', items: stats.value?.byType ?? [] },
  { title: '按用户', items: stats.value?.byUser ?? [] },
  { title: '按通知方式', items: stats.value?.byChannel ?? [] },
]);

function percent(item: StatItem) {
  const total = tables.value.reduce((sum, table) => sum + table.items.reduce((s, i) => s + i.count, 0), 0);
  if (!total || !item.count) return 0;
  return Math.round(item.count * 1000 / total) / 10;
}

function formatTime(value?: string) {
  if (!value) return '--';
  return value.replace('T', ' ').slice(0, 19);
}

async function load() {
  if (!userStore.superAdmin) {
    ElMessage.error('仅超级管理员可访问消息统计');
    return;
  }
  loading.value = true;
  try {
    const res = await getMessageStats({
      orgCode: filters.orgCode || undefined,
      startTime: filters.range[0] || undefined,
      endTime: filters.range[1] || undefined,
    });
    stats.value = res.data ?? null;
  } catch {
    ElMessage.error('加载消息统计失败');
  } finally {
    loading.value = false;
  }
}

function resetFilters() {
  filters.orgCode = '';
  filters.range = [];
  void load();
}

onMounted(load);
</script>

<template>
  <div v-loading="loading">
    <el-card shadow="never">
      <template #header><span>消息统计</span></template>
      <el-form :inline="true" class="filter-bar">
        <el-form-item label="机构编码">
          <el-input v-model="filters.orgCode" clearable placeholder="精确匹配" />
        </el-form-item>
        <el-form-item label="统计区间">
          <el-date-picker
            v-model="filters.range"
            type="datetimerange"
            value-format="YYYY-MM-DDTHH:mm:ss"
            start-placeholder="开始"
            end-placeholder="结束"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="load">查询</el-button>
          <el-button @click="resetFilters">重置</el-button>
        </el-form-item>
      </el-form>
      <div class="range-tip">
        统计区间：{{ formatTime(stats?.start) }} ~ {{ formatTime(stats?.end) }}
      </div>
    </el-card>

    <el-row :gutter="12" class="summary">
      <el-col v-for="item in summary" :key="item.label" :span="4">
        <el-card shadow="never" class="summary-card">
          <div class="summary-value">{{ item.value }}</div>
          <div class="summary-label">{{ item.label }}</div>
        </el-card>
      </el-col>
    </el-row>

    <el-row :gutter="12">
      <el-col v-for="table in tables" :key="table.title" :span="12" class="stat-col">
        <el-card shadow="never">
          <template #header><span>{{ table.title }}</span></template>
          <el-table :data="table.items" border size="small" max-height="320">
            <el-table-column type="index" label="#" width="55" />
            <el-table-column prop="name" label="名称" min-width="160" show-overflow-tooltip />
            <el-table-column prop="count" label="数量" width="90" />
            <el-table-column label="占比" width="160">
              <template #default="{ row }">
                <el-progress :percentage="percent(row)" :stroke-width="12" />
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>

    <el-card shadow="never" class="status-card">
      <template #header><span>按消息状态</span></template>
      <el-table :data="stats?.byStatus ?? []" border size="small" max-height="260">
        <el-table-column prop="name" label="状态" width="140" />
        <el-table-column prop="count" label="数量" width="100" />
        <el-table-column label="占比" min-width="240">
          <template #default="{ row }">
            <el-progress :percentage="row.count && stats?.totalMessages ? Math.round(row.count * 1000 / stats.totalMessages) / 10 : 0" :stroke-width="12" />
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<style scoped>
.filter-bar { margin-bottom: 4px; }
.range-tip { color: #909399; font-size: 12px; }
.summary { margin: 12px 0; }
.summary-card { text-align: center; }
.summary-value { font-size: 22px; font-weight: 600; color: #303133; }
.summary-label { font-size: 12px; color: #909399; margin-top: 4px; }
.stat-col { margin-bottom: 12px; }
.status-card { margin-top: 12px; }
</style>
