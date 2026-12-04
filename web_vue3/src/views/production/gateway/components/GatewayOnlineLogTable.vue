<script setup lang="ts">
import type { GatewayOnlineLogRecord } from '@/api/iot/gatewayManage';

const props = defineProps<{
  records: GatewayOnlineLogRecord[];
  total: number;
  page: number;
  size: number;
  loading?: boolean;
}>();

const emit = defineEmits<{
  (e: 'change', page: number, size: number): void;
}>();

const eventTypeTag: Record<string, string> = {
  ONLINE: 'success',
  OFFLINE: 'danger',
};

function formatTime(value?: string) {
  if (!value) return '--';
  const d = new Date(value);
  return Number.isNaN(d.getTime()) ? value : d.toLocaleString();
}

function formatSource(ip?: string | null, port?: number | null) {
  if (!ip) return '--';
  return port ? `${ip}:${port}` : ip;
}

function indexMethod(index: number) {
  return (props.page - 1) * props.size + index + 1;
}
</script>

<template>
  <div class="online-log">
    <el-table :data="records" size="small" stripe height="250" empty-text=" " v-loading="loading">
      <el-table-column type="index" :index="indexMethod" width="52" />
      <el-table-column :label="$t('gatewayManage.eventTime')" width="160">
        <template #default="{ row }">{{ formatTime(row.eventTime) }}</template>
      </el-table-column>
      <el-table-column :label="$t('gatewayManage.eventType')" width="100">
        <template #default="{ row }">
          <el-tag :type="eventTypeTag[row.eventType] || 'info'" size="small" effect="light">{{ row.eventType }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column :label="$t('gatewayManage.connectType')" width="110">
        <template #default="{ row }">{{ row.connectType || '--' }}</template>
      </el-table-column>
      <el-table-column :label="$t('gatewayManage.sourceAddress')" min-width="140" show-overflow-tooltip>
        <template #default="{ row }">{{ formatSource(row.ip, row.port) }}</template>
      </el-table-column>
      <template #empty><div class="empty">{{ $t('gatewayManage.noOnlineLog') }}</div></template>
    </el-table>

    <div class="pager">
      <el-pagination
        background
        layout="total, sizes, prev, pager, next"
        :total="total"
        :current-page="page"
        :page-size="size"
        :page-sizes="[10, 20, 50, 100]"
        @current-change="emit('change', $event, size)"
        @size-change="emit('change', 1, $event)"
      />
    </div>
  </div>
</template>

<style scoped>
.online-log { display: flex; flex-direction: column; gap: 10px; min-height: 0; }
.empty { padding: 30px; color: var(--el-text-color-secondary); text-align: center; }
.pager { display: flex; justify-content: flex-end; }
</style>
