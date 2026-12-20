<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import { listUpgradeSteps, type UpgradeStepRow } from '@/api/iot/firmwareUpgrade';

const props = defineProps<{ visible: boolean; recordId: string }>();
const emit = defineEmits<{ (e: 'update:visible', value: boolean): void }>();

const { t } = useI18n();
const loading = ref(false);
const steps = ref<UpgradeStepRow[]>([]);

const rows = computed(() => [...steps.value].reverse());

function statusText(row: UpgradeStepRow) {
  if (row.statusText) return row.statusText;
  const key = `firmware.status_${row.status}`;
  const translated = t(key);
  return translated === key ? String(row.status) : translated;
}

function formatTime(value?: string) {
  if (!value) return '--';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}

async function load() {
  if (!props.recordId) return;
  loading.value = true;
  try {
    const res = await listUpgradeSteps(props.recordId);
    steps.value = res.data ?? [];
  } catch {
    ElMessage.error(t('firmware.loadFailed'));
  } finally {
    loading.value = false;
  }
}

watch(() => props.visible, (visible) => {
  if (visible) void load();
});

function close() {
  emit('update:visible', false);
}
</script>

<template>
  <el-dialog
    :model-value="visible"
    :title="$t('firmware.stepsTitle')"
    width="720px"
    @update:model-value="close"
  >
    <el-table :data="rows" border stripe size="small" v-loading="loading">
      <el-table-column type="index" :label="$t('firmware.seq')" width="60" />
      <el-table-column :label="$t('firmware.status')" min-width="160">
        <template #default="{ row }">{{ statusText(row) }}</template>
      </el-table-column>
      <el-table-column :label="$t('firmware.reportedAt')" min-width="180">
        <template #default="{ row }">{{ formatTime(row.reportedAt) }}</template>
      </el-table-column>
      <template #empty><div class="empty">{{ $t('firmware.empty') }}</div></template>
    </el-table>
    <template #footer>
      <el-button size="small" @click="close">{{ $t('firmware.close') }}</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.empty { padding: 24px; color: #909399; text-align: center; }
:deep(.el-table th.el-table__cell) { background: #f5f7fa; color: #606266; font-weight: 600; }
:deep(.el-table .cell) { font-size: 13px; }
</style>
