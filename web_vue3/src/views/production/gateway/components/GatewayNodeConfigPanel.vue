<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
  configNode,
  listGatewayCommands,
  listGatewayNodes,
  listGatewayReports,
  parseGatewayPayload,
  queryGatewayNodeConfig,
  type GatewayCommandRecord,
  type GatewayNodeItem,
} from '@/api/iot/gatewayManage';
import { type NodeEntity } from '@/api/iot/node';
import { bindProductionNodeGateway, listProductionNodes } from '@/api/iot/production';

const props = defineProps<{ gatewayCode?: string }>();
const emit = defineEmits<{
  sent: [];
  changed: [];
}>();

const { t } = useI18n();
const NODE_TYPES: Record<number, string> = { 1: 'node.type_1', 2: 'node.type_2', 3: 'node.type_3', 4: 'node.type_4' };
const NODE_QUERY_SERVICE_TYPE = 11;
const NODE_REPORT_SERVICE_TYPE = 12;
const QUERY_POLL_MS = 1_000;
const QUERY_TIMEOUT_MS = 30_000;

interface NodeReportItem {
  nodeId?: string;
  reportInterval?: number;
  sensorCount?: number;
  deviceCount?: number;
}

const nodes = ref<GatewayNodeItem[]>([]);
const nodesLoading = ref(false);
const refreshingNodes = ref(false);
const nodeTableRef = ref<{ clearSelection?: () => void } | null>(null);
const selectedRows = ref<GatewayNodeItem[]>([]);

const addDialogVisible = ref(false);
const unboundNodes = ref<NodeEntity[]>([]);
const unboundLoading = ref(false);
const adding = ref(false);

const sendDialogVisible = ref(false);
const sending = ref(false);
/** 绑定关系变化（新增/解绑）后为 true，提示网关侧节点配置待同步；0x0D 下发成功后复位。 */
const bindingChanged = ref(false);
const sendDraft = ref<Array<{ nodeCode: string; nodeType?: number; reportInterval: number; loraFreqGroup: number }>>([]);

function typeName(type?: number) {
  if (type === undefined || type === null) return '--';
  const label = NODE_TYPES[type];
  return label ? t(label) : String(type);
}

async function loadNodes() {
  if (!props.gatewayCode) {
    nodes.value = [];
    return;
  }
  nodesLoading.value = true;
  try {
    const res = await listGatewayNodes(props.gatewayCode);
    nodes.value = res.data ?? [];
  } catch (error) {
    ElMessage.error((error as Error).message || t('gatewayManage.nodePage.loadFailed'));
  } finally {
    nodesLoading.value = false;
  }
}

function onSelectionChange(rows: GatewayNodeItem[]) {
  selectedRows.value = rows;
}

function delay(ms: number) {
  return new Promise<void>((resolve) => window.setTimeout(resolve, ms));
}

/** 等待 0x0C 上报：最新上报 reportedAt 变化或 0x0B 命令进入终态即完成。 */
async function waitForNodeReport(
  targetGateway: string,
  previousReportedAt: string | undefined,
  requestId: string,
): Promise<'cancelled' | 'updated' | 'failed'> {
  const deadline = Date.now() + QUERY_TIMEOUT_MS;
  while (Date.now() < deadline) {
    await delay(QUERY_POLL_MS);
    if (props.gatewayCode !== targetGateway) return 'cancelled';
    const [reportRes, commandRes] = await Promise.all([
      listGatewayReports({ gatewayCode: targetGateway, serviceType: NODE_REPORT_SERVICE_TYPE, limit: 20 }),
      listGatewayCommands({ gatewayCode: targetGateway, serviceType: NODE_QUERY_SERVICE_TYPE, limit: 100 }),
    ]);
    const latestReportedAt = reportRes.data?.[0]?.reportedAt;
    const command = commandRes.data?.find((item: GatewayCommandRecord) => item.requestId === requestId);
    if (latestReportedAt && latestReportedAt !== previousReportedAt) return 'updated';
    if (command?.status === 'SUCCESS') return 'updated';
    if (command?.status === 'FAILED' || command?.status === 'TIMEOUT') return 'failed';
  }
  return 'failed';
}

async function queryCommandReason(targetGateway: string, requestId: string) {
  try {
    const res = await listGatewayCommands({ gatewayCode: targetGateway, serviceType: NODE_QUERY_SERVICE_TYPE, limit: 100 });
    const command = res.data?.find((item: GatewayCommandRecord) => item.requestId === requestId);
    return command?.reason || command?.result || '';
  } catch {
    return '';
  }
}

/** 用 0x0C 上报的实际节点配置覆盖列表展示（reportInterval/sensorCount/deviceCount）。 */
function applyNodeReport(payload: string | undefined) {
  const decoded = parseGatewayPayload<{ nodes?: NodeReportItem[] }>(payload);
  if (!decoded.nodes || !Array.isArray(decoded.nodes)) return;
  for (const reported of decoded.nodes) {
    const row = nodes.value.find((n) => n.nodeCode === reported.nodeId);
    if (!row) continue;
    if (reported.reportInterval !== undefined && reported.reportInterval !== null) {
      row.reportInterval = reported.reportInterval;
    }
    if (reported.sensorCount !== undefined && reported.sensorCount !== null) {
      row.sensorCount = reported.sensorCount;
    }
    if (reported.deviceCount !== undefined && reported.deviceCount !== null) {
      row.deviceCount = reported.deviceCount;
    }
  }
}

/** 0x0B 节点配置查询：网关离线/失败/超时均提醒，成功后按 0x0C 上报刷新列表。 */
async function refreshNodes() {
  if (!props.gatewayCode) return ElMessage.warning(t('gatewayManage.selectGatewayRequired'));
  if (refreshingNodes.value) return;
  const targetGateway = props.gatewayCode;
  let previousReportedAt: string | undefined;
  try {
    const prevRes = await listGatewayReports({ gatewayCode: targetGateway, serviceType: NODE_REPORT_SERVICE_TYPE, limit: 20 });
    previousReportedAt = prevRes.data?.[0]?.reportedAt;
  } catch {
    // 上报历史获取失败不阻塞查询流程
  }
  const requestId = `GWNQ-${Date.now()}-${Math.floor(Math.random() * 1000)}`;
  refreshingNodes.value = true;
  try {
    await queryGatewayNodeConfig({ gatewayCode: targetGateway, deviceId: targetGateway, requestId });
    ElMessage.info(t('gatewayManage.nodeQuerySent'));
    const result = await waitForNodeReport(targetGateway, previousReportedAt, requestId);
    if (result === 'cancelled') return;
    if (result === 'updated') {
      await loadNodes();
      try {
        const reportRes = await listGatewayReports({ gatewayCode: targetGateway, serviceType: NODE_REPORT_SERVICE_TYPE, limit: 20 });
        applyNodeReport(reportRes.data?.[0]?.payload);
      } catch {
        // 上报覆盖失败时保留列表数据
      }
      ElMessage.success(t('gatewayManage.nodeQueryUpdated'));
    } else {
      const reason = await queryCommandReason(targetGateway, requestId);
      ElMessage.error(reason
        ? `${t('gatewayManage.nodeQueryFailed')}: ${reason}`
        : t('gatewayManage.nodeQueryTimeout'));
    }
  } catch (error) {
    ElMessage.error((error as Error).message || t('gatewayManage.nodeQueryFailed'));
  } finally {
    refreshingNodes.value = false;
  }
}

/** 新增节点：仅列出未绑定任何网关的节点。 */
async function openAddDialog() {
  if (!props.gatewayCode) return ElMessage.warning(t('gatewayManage.selectGatewayRequired'));
  addDialogVisible.value = true;
  unboundLoading.value = true;
  unboundNodes.value = [];
  try {
    const res = await listProductionNodes();
    unboundNodes.value = (res.data ?? []).filter((n) => !n.gatewayCode);
  } catch (error) {
    ElMessage.error((error as Error).message || t('gatewayManage.nodeConfigPanel.loadUnboundFailed'));
  } finally {
    unboundLoading.value = false;
  }
}

async function confirmAdd() {
  if (!props.gatewayCode) return;
  const picked = unboundSelection.value;
  if (picked.length === 0) return ElMessage.warning(t('gatewayManage.nodeConfigPanel.selectNodeRequired'));
  try {
    await ElMessageBox.confirm(
      t('gatewayManage.nodeConfigPanel.bindConfirm', { count: picked.length }),
      t('gatewayManage.nodeConfigPanel.add'),
      { type: 'warning' },
    );
  } catch {
    return;
  }
  adding.value = true;
  try {
    for (const node of picked) {
      await bindProductionNodeGateway(node.id, props.gatewayCode || '');
    }
    ElMessage.success(t('gatewayManage.nodeConfigPanel.bindSuccess'));
    addDialogVisible.value = false;
    bindingChanged.value = true;
    await loadNodes();
    emit('changed');
  } catch (error) {
    ElMessage.error((error as Error).message || t('common.failed'));
  } finally {
    adding.value = false;
  }
}

const unboundSelection = ref<NodeEntity[]>([]);

function onUnboundSelectionChange(rows: NodeEntity[]) {
  unboundSelection.value = rows;
}

/** 删除 = 仅从当前网关解绑，节点保留在全局节点列表。 */
async function unbind() {
  if (!props.gatewayCode) return ElMessage.warning(t('gatewayManage.selectGatewayRequired'));
  if (selectedRows.value.length === 0) return ElMessage.warning(t('gatewayManage.nodeConfigPanel.selectNodeRequired'));
  try {
    await ElMessageBox.confirm(
      t('gatewayManage.nodeConfigPanel.unbindConfirm', { count: selectedRows.value.length }),
      t('gatewayManage.nodeConfigPanel.unbind'),
      { type: 'warning' },
    );
  } catch {
    return;
  }
  try {
    for (const row of selectedRows.value) {
      await bindProductionNodeGateway(row.id, '');
    }
    ElMessage.success(t('gatewayManage.nodeConfigPanel.unbindSuccess'));
    nodeTableRef.value?.clearSelection?.();
    selectedRows.value = [];
    bindingChanged.value = true;
    await loadNodes();
    emit('changed');
  } catch (error) {
    ElMessage.error((error as Error).message || t('common.failed'));
  }
}

/** 0x0D 节点配置下发：nodeType/nodeId(=nodeCode)/reportInterval/loraFreqGroup。 */
function openSendDialog() {
  if (!props.gatewayCode) return ElMessage.warning(t('gatewayManage.selectGatewayRequired'));
  if (selectedRows.value.length === 0) return ElMessage.warning(t('gatewayManage.nodeConfigPanel.selectNodeRequired'));
  if (selectedRows.value.length > 255) return ElMessage.warning(t('gatewayManage.nodeConfigPanel.tooManyNodes'));
  sendDraft.value = selectedRows.value.map((row) => ({
    nodeCode: row.nodeCode,
    nodeType: row.nodeType ?? 1,
    reportInterval: row.reportInterval ?? 60,
    loraFreqGroup: 1,
  }));
  sendDialogVisible.value = true;
}

async function confirmSend() {
  if (!props.gatewayCode) return;
  const invalid = sendDraft.value.find((n) => !n.nodeCode || n.nodeCode.length > 11);
  if (invalid) return ElMessage.warning(t('gatewayManage.nodeConfigPanel.nodeIdInvalid'));
  try {
    await ElMessageBox.confirm(
      t('gatewayManage.nodeConfigPanel.sendConfirm', { count: sendDraft.value.length }),
      t('gatewayManage.nodeConfigPanel.send'),
      { type: 'warning' },
    );
  } catch {
    return;
  }
  sending.value = true;
  try {
    await configNode({
      gatewayCode: props.gatewayCode,
      deviceId: props.gatewayCode,
      requestId: `GWNODE-${Date.now()}`,
      serviceDataDecoded: {
        nodeSize: sendDraft.value.length,
        nodes: sendDraft.value.map((n) => ({
          nodeType: n.nodeType,
          nodeId: n.nodeCode,
          reportInterval: n.reportInterval,
          loraFreqGroup: n.loraFreqGroup,
        })),
      },
    });
    ElMessage.success(t('gatewayManage.sent'));
    sendDialogVisible.value = false;
    bindingChanged.value = false;
    await loadNodes();
    emit('sent');
  } catch (error) {
    ElMessage.error((error as Error).message || t('common.failed'));
  } finally {
    sending.value = false;
  }
}

const hasSelection = computed(() => selectedRows.value.length > 0);

watch(() => props.gatewayCode, () => {
  selectedRows.value = [];
  bindingChanged.value = false;
  void loadNodes();
});
onMounted(loadNodes);
</script>

<template>
  <div class="node-config-panel">
    <div class="toolbar">
      <el-button type="primary" plain :disabled="!gatewayCode" @click="openAddDialog">
        {{ $t('gatewayManage.nodeConfigPanel.add') }}
      </el-button>
      <el-button type="danger" plain :disabled="!hasSelection" @click="unbind">
        {{ $t('gatewayManage.nodeConfigPanel.unbind') }}
      </el-button>
      <el-button :type="bindingChanged ? 'primary' : undefined" :disabled="!hasSelection" @click="openSendDialog">
        {{ $t('gatewayManage.nodeConfigPanel.send') }}
      </el-button>
      <el-button :loading="refreshingNodes" :disabled="!gatewayCode" @click="refreshNodes">
        {{ $t('gatewayManage.refreshNodes') }}
      </el-button>
    </div>
    <el-table
      ref="nodeTableRef"
      :data="nodes"
      v-loading="nodesLoading"
      border
      height="100%"
      :empty-text="$t('gatewayManage.noData')"
      @selection-change="onSelectionChange"
    >
      <el-table-column type="selection" width="44" align="center" />
      <el-table-column :label="$t('common.page')" type="index" width="56" align="center" />
      <el-table-column prop="nodeCode" :label="$t('node.nodeCode')" min-width="160">
        <template #default="{ row }"><span class="mono">{{ row.nodeCode }}</span></template>
      </el-table-column>
      <el-table-column prop="nodeName" :label="$t('node.name')" min-width="110" show-overflow-tooltip>
        <template #default="{ row }">{{ row.nodeName || '--' }}</template>
      </el-table-column>
      <el-table-column :label="$t('node.type')" width="90" align="center">
        <template #default="{ row }">{{ typeName(row.nodeType) }}</template>
      </el-table-column>
      <el-table-column :label="$t('gatewayManage.nodePage.reportFrequency')" width="100" align="center">
        <template #default="{ row }">{{ row.reportInterval ?? '--' }}</template>
      </el-table-column>
      <el-table-column :label="$t('gatewayManage.nodePage.sensorCount')" width="100" align="center">
        <template #default="{ row }">{{ row.sensorCount }}</template>
      </el-table-column>
      <el-table-column :label="$t('gatewayManage.nodePage.deviceCount')" width="100" align="center">
        <template #default="{ row }">{{ row.deviceCount }}</template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="addDialogVisible" :title="$t('gatewayManage.nodeConfigPanel.add')" width="640px">
      <el-table
        :data="unboundNodes"
        v-loading="unboundLoading"
        border
        max-height="420"
        class="unbound-table"
        :empty-text="$t('gatewayManage.noData')"
        @selection-change="onUnboundSelectionChange"
      >
        <el-table-column type="selection" width="44" align="center" />
        <el-table-column prop="nodeCode" :label="$t('node.nodeCode')" min-width="160">
          <template #default="{ row }"><span class="mono">{{ row.nodeCode }}</span></template>
        </el-table-column>
        <el-table-column prop="nodeName" :label="$t('node.name')" min-width="120" show-overflow-tooltip>
          <template #default="{ row }">{{ row.nodeName || '--' }}</template>
        </el-table-column>
        <el-table-column :label="$t('node.type')" width="90" align="center">
          <template #default="{ row }">{{ typeName(row.nodeType) }}</template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="addDialogVisible = false">{{ $t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="adding" @click="confirmAdd">{{ $t('common.confirm') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="sendDialogVisible" :title="$t('gatewayManage.nodeConfigPanel.send')" width="680px">
      <el-table :data="sendDraft" border max-height="420">
        <el-table-column prop="nodeCode" :label="$t('node.nodeCode')" min-width="150">
          <template #default="{ row }"><span class="mono">{{ row.nodeCode }}</span></template>
        </el-table-column>
        <el-table-column :label="$t('node.type')" width="90" align="center">
          <template #default="{ row }">{{ typeName(row.nodeType) }}</template>
        </el-table-column>
        <el-table-column :label="$t('gatewayManage.nodePage.reportFrequency')" width="180" align="center">
          <template #default="{ row }">
            <el-input-number v-model="row.reportInterval" :min="1" :max="65535" size="small" controls-position="right" />
          </template>
        </el-table-column>
        <el-table-column :label="$t('gatewayManage.configFields.loraFreqGroup')" width="160" align="center">
          <template #default="{ row }">
            <el-input-number v-model="row.loraFreqGroup" :min="0" :max="255" size="small" controls-position="right" />
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="sendDialogVisible = false">{{ $t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="sending" @click="confirmSend">{{ $t('gatewayManage.send') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.node-config-panel { display: flex; flex-direction: column; gap: 12px; height: 100%; min-height: 0; }
.toolbar { display: flex; gap: 8px; }
.node-config-panel :deep(.el-table) { flex: 1; }
.mono { font-family: monospace; }
</style>
