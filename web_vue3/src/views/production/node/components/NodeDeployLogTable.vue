<script setup lang="ts">
import type { GatewayCommandRecord } from '@/api/iot/gatewayManage';

const props = defineProps<{ commands: GatewayCommandRecord[] }>();

const statusType: Record<string, string> = {
  PENDING: 'warning', SUCCESS: 'success', FAILED: 'danger', TIMEOUT: 'info',
};

function formatTime(value?: string) {
  if (!value) return '--';
  const d = new Date(value);
  return Number.isNaN(d.getTime()) ? value : d.toLocaleString();
}
</script>

<template>
  <el-table :data="props.commands" size="small" stripe height="100%" empty-text=" ">
    <el-table-column type="expand">
      <template #default="{ row }">
        <pre class="payload">{{ row.payload }}</pre>
      </template>
    </el-table-column>
    <el-table-column :label="$t('gatewayManage.sendTime')" width="160">
      <template #default="{ row }">{{ formatTime(row.sentAt || row.createdAt) }}</template>
    </el-table-column>
    <el-table-column :label="$t('gatewayManage.status')" width="90">
      <template #default="{ row }">
        <el-tag :type="statusType[row.status] || 'info'" size="small" effect="light">{{ row.status }}</el-tag>
      </template>
    </el-table-column>
    <el-table-column prop="commandType" :label="$t('gatewayManage.commandType')" width="120" show-overflow-tooltip />
    <el-table-column prop="requestId" :label="$t('gatewayManage.requestId')" min-width="150" show-overflow-tooltip>
      <template #default="{ row }"><span class="mono">{{ row.requestId || '--' }}</span></template>
    </el-table-column>
    <template #empty><div class="empty">{{ $t('gatewayManage.noSendRecord') }}</div></template>
  </el-table>
</template>

<style scoped>
.payload {
  margin: 0;
  padding: 8px 12px;
  font-size: 12px;
  font-family: monospace;
  white-space: pre-wrap;
  word-break: break-all;
  background: #f8fafc;
  max-height: 220px;
  overflow: auto;
}
.mono { font-family: monospace; }
.empty { color: #909399; font-size: 13px; padding: 12px 0; }
</style>
