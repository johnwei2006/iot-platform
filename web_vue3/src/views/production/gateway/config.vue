<script setup lang="ts">
import { onMounted, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage, ElMessageBox } from 'element-plus';
import GatewayConsole from './components/GatewayConsole.vue';
import GatewayConfigForm from './components/GatewayConfigForm.vue';
import GatewaySendLogTable from './components/GatewaySendLogTable.vue';
import GatewayNodeConfigPanel from './components/GatewayNodeConfigPanel.vue';
import {
  GATEWAY_CONFIG_FIELDS,
  configRadio,
  getGatewayInfo,
  listGatewayCommands,
  listGatewayConfigs,
  listGatewayReports,
  queryGatewayConfig,
  rebootGateway,
  type GatewayCommandRecord,
  type GatewayConfigPayload,
  type GatewayConfigRecord,
  type GatewayInfoPayload,
  type GatewayReportRecord,
} from '@/api/iot/gatewayManage';

const { t: $t } = useI18n();
const CONFIG_QUERY_SERVICE_TYPE = 7;
const CONFIG_REPORT_SERVICE_TYPE = 8;
const QUERY_POLL_MS = 1_000;
const QUERY_TIMEOUT_MS = 30_000;

const gatewayCode = ref('');
const configReports = ref<GatewayReportRecord[]>([]);
const configRecords = ref<GatewayConfigRecord[]>([]);
const commands = ref<GatewayCommandRecord[]>([]);
const nodeCommands = ref<GatewayCommandRecord[]>([]);
const config = ref<GatewayConfigPayload>({});
const info = ref<GatewayInfoPayload>({});
const sending = ref(false);
const refreshingConfig = ref(false);

async function loadGatewayInfo() {
  try {
    const res = await getGatewayInfo(gatewayCode.value);
    const { reportedAt: _reportedAt, ...fields } = res.data ?? {};
    info.value = fields;
  } catch (error) {
    console.error('gateway latest info load failed', error);
  }
}

async function loadConfig() {
  try {
    const [configRes, reportRes] = await Promise.all([
      listGatewayConfigs({ gatewayCode: gatewayCode.value, limit: 100 }),
      listGatewayReports({ gatewayCode: gatewayCode.value, serviceType: 8, limit: 20 }),
    ]);
    configRecords.value = configRes.data ?? [];
    configReports.value = reportRes.data ?? [];
  } catch (error) {
    console.error('gateway config load failed', error);
  }
}

/** 预填现有网关配置：历史/记录作底层，网关当前上报信息优先覆盖。 */
function applyConfig() {
  const pending = configRecords.value.find(
    (record) => record.status === 'PENDING' || record.status === 'FAILED');
  const success = configRecords.value.find((record) => record.status === 'SUCCESS');
  const layers: unknown[] = [pending, success, configReports.value[0], info.value];
  const merged: GatewayConfigPayload = {};
  for (const source of layers) {
    if (!source || typeof source !== 'object') continue;
    for (const key of GATEWAY_CONFIG_FIELDS) {
      const value = (source as Record<string, unknown>)[key];
      if (value !== undefined && value !== null) Object.assign(merged, { [key]: value });
    }
  }
  // 版本号自动生成：现有记录最大 configVersion + 1，超过 255 回 1。
  const maxVersion = configRecords.value.reduce(
    (max, record) => Math.max(max, record.configVersion ?? 0), 0);
  merged.configVersion = maxVersion >= 255 ? 1 : maxVersion + 1;
  config.value = merged;
}

async function loadCommands() {
  try {
    const [radioRes, nodeRes] = await Promise.all([
      listGatewayCommands({ gatewayCode: gatewayCode.value, serviceType: 9, limit: 100 }),
      listGatewayCommands({ gatewayCode: gatewayCode.value, serviceType: 13, limit: 100 }),
    ]);
    commands.value = radioRes.data ?? [];
    nodeCommands.value = nodeRes.data ?? [];
  } catch (error) {
    console.error('gateway commands load failed', error);
  }
}

async function load() {
  if (!gatewayCode.value) return;
  await Promise.all([loadGatewayInfo(), loadConfig(), loadCommands()]);
  applyConfig();
}

async function send() {
  if (!gatewayCode.value) return ElMessage.warning($t('gatewayManage.selectGatewayRequired'));
  try {
    await ElMessageBox.confirm(
      $t('gatewayManage.sendConfigConfirm'),
      $t('gatewayManage.send'),
      { type: 'warning' },
    );
  } catch (error) {
    console.error('config send cancelled', error);
    return;
  }
  sending.value = true;
  try {
    await configRadio({
      gatewayCode: gatewayCode.value,
      deviceId: gatewayCode.value,
      requestId: `GWCFG-${Date.now()}`,
      serviceDataDecoded: { ...config.value },
    });
    ElMessage.success($t('gatewayManage.sent'));
    await load();
  } catch (error) {
    ElMessage.error((error as Error).message || $t('common.failed'));
  } finally {
    sending.value = false;
  }
}

async function reboot() {
  if (!gatewayCode.value) return ElMessage.warning($t('gatewayManage.selectGatewayRequired'));
  try {
    await ElMessageBox.confirm($t('gatewayManage.rebootConfirm'), $t('gatewayManage.reboot'), { type: 'warning' });
  } catch (error) {
    console.error('reboot cancelled', error);
    return;
  }
  await rebootGateway({ gatewayCode: gatewayCode.value, deviceId: gatewayCode.value, appType: 1 });
  ElMessage.success($t('gatewayManage.rebooted'));
}

function delay(ms: number) {
  return new Promise<void>((resolve) => window.setTimeout(resolve, ms));
}

/** 等待 0x08 上报：最新上报 reportedAt 变化或 0x07 命令进入终态即完成。 */
async function waitForConfigReport(
  targetGateway: string,
  previousReportedAt: string | undefined,
  requestId: string,
): Promise<'cancelled' | 'updated' | 'failed'> {
  const deadline = Date.now() + QUERY_TIMEOUT_MS;
  while (Date.now() < deadline) {
    await delay(QUERY_POLL_MS);
    if (gatewayCode.value !== targetGateway) return 'cancelled';
    const [reportRes, commandRes] = await Promise.all([
      listGatewayReports({ gatewayCode: targetGateway, serviceType: CONFIG_REPORT_SERVICE_TYPE, limit: 20 }),
      listGatewayCommands({ gatewayCode: targetGateway, serviceType: CONFIG_QUERY_SERVICE_TYPE, limit: 100 }),
    ]);
    const latestReportedAt = reportRes.data?.[0]?.reportedAt;
    const command = commandRes.data?.find((item: GatewayCommandRecord) => item.requestId === requestId);
    if (latestReportedAt && latestReportedAt !== previousReportedAt) return 'updated';
    if (command?.status === 'SUCCESS') return 'updated';
    if (command?.status === 'FAILED' || command?.status === 'TIMEOUT') return 'failed';
  }
  return 'failed';
}

async function queryCommandReason(serviceType: number, targetGateway: string, requestId: string) {
  try {
    const res = await listGatewayCommands({ gatewayCode: targetGateway, serviceType, limit: 100 });
    const command = res.data?.find((item: GatewayCommandRecord) => item.requestId === requestId);
    return command?.reason || command?.result || '';
  } catch {
    return '';
  }
}

/** 0x07 配置查询：网关离线/失败/超时均提醒，成功后按最新 0x08 上报刷新表单。 */
async function refreshConfig() {
  if (!gatewayCode.value) return ElMessage.warning($t('gatewayManage.selectGatewayRequired'));
  if (refreshingConfig.value) return;
  const targetGateway = gatewayCode.value;
  const previousReportedAt = configReports.value[0]?.reportedAt;
  const requestId = `GWCFGQ-${Date.now()}-${Math.floor(Math.random() * 1000)}`;
  refreshingConfig.value = true;
  try {
    await queryGatewayConfig({ gatewayCode: targetGateway, deviceId: targetGateway, requestId });
    ElMessage.info($t('gatewayManage.configQuerySent'));
    const result = await waitForConfigReport(targetGateway, previousReportedAt, requestId);
    if (result === 'cancelled') return;
    if (result === 'updated') {
      await load();
      ElMessage.success($t('gatewayManage.configQueryUpdated'));
    } else {
      const reason = await queryCommandReason(CONFIG_QUERY_SERVICE_TYPE, targetGateway, requestId);
      ElMessage.error(reason
        ? `${$t('gatewayManage.configQueryFailed')}: ${reason}`
        : $t('gatewayManage.configQueryTimeout'));
    }
  } catch (error) {
    ElMessage.error((error as Error).message || $t('gatewayManage.configQueryFailed'));
  } finally {
    refreshingConfig.value = false;
  }
}

function onNodeSent() {
  void loadCommands();
}

watch(gatewayCode, () => {
  info.value = {};
  configRecords.value = [];
  configReports.value = [];
  commands.value = [];
  nodeCommands.value = [];
  config.value = {};
  void load();
});
onMounted(load);
</script>

<template>
  <GatewayConsole v-model:gateway-code="gatewayCode" :title="$t('gatewayManage.configTitle')"
    :description="$t('gatewayManage.configDesc')">
    <div class="config-grid">
      <section class="panel form-panel">
        <h3 class="panel-title">{{ $t('gatewayManage.currentConfigTitle') }}</h3>
        <GatewayConfigForm v-model="config" :sending="sending" :refreshing="refreshingConfig"
          @send="send" @reboot="reboot" @refresh="refreshConfig" />
      </section>
      <section class="panel sendlog-panel">
        <h3 class="panel-title">{{ $t('gatewayManage.configSendHistory') }}</h3>
        <GatewaySendLogTable :commands="commands" />
      </section>
      <section class="panel node-panel">
        <h3 class="panel-title">{{ $t('gatewayManage.nodeConfigPanel.title') }}</h3>
        <GatewayNodeConfigPanel :gateway-code="gatewayCode" @sent="onNodeSent" />
      </section>
      <section class="panel nodesend-panel">
        <h3 class="panel-title">{{ $t('gatewayManage.nodeConfigSendHistory') }}</h3>
        <GatewaySendLogTable :commands="nodeCommands" />
      </section>
    </div>
  </GatewayConsole>
</template>

<style scoped>
.config-grid {
  display: grid;
  grid-template-columns: minmax(0, 0.92fr) minmax(0, 1.08fr);
  grid-template-areas: 'form sendlog' 'node nodesend';
  gap: 16px;
  align-items: stretch;
}
.form-panel { grid-area: form; }
.sendlog-panel { grid-area: sendlog; }
.node-panel { grid-area: node; }
.nodesend-panel { grid-area: nodesend; }
.panel { min-width: 0; min-height: 0; }
@media (max-width: 1100px) {
  .config-grid { grid-template-columns: minmax(0, 1fr); grid-template-areas: 'form' 'sendlog' 'node' 'nodesend'; }
}
</style>
