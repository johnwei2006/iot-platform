<script setup lang="ts">
import { onMounted, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage, ElMessageBox } from 'element-plus';
import GatewayConsole from './components/GatewayConsole.vue';
import GatewayInfoPanel from './components/GatewayInfoPanel.vue';
import GatewayInfoHistory from './components/GatewayInfoHistory.vue';
import GatewayConfigForm from './components/GatewayConfigForm.vue';
import GatewaySendLogTable from './components/GatewaySendLogTable.vue';
import GatewayOnlineLogTable from './components/GatewayOnlineLogTable.vue';
import {
  GATEWAY_CONFIG_FIELDS,
  configRadio,
  getGatewayInfo,
  listGatewayCommands,
  listGatewayConfigs,
  listGatewayInfoHistory,
  listGatewayOnlineLog,
  listGatewayReports,
  queryGatewayInfo,
  rebootGateway,
  type GatewayCommandRecord,
  type GatewayConfigPayload,
  type GatewayConfigRecord,
  type GatewayInfoHistoryRecord,
  type GatewayInfoPayload,
  type GatewayOnlineLogRecord,
  type GatewayReportRecord,
} from '@/api/iot/gatewayManage';

const { t: $t } = useI18n();
const INFO_QUERY_SERVICE_TYPE = 5;
const INFO_QUERY_POLL_MS = 1_000;
const INFO_QUERY_TIMEOUT_MS = 30_000;

const gatewayCode = ref('');
const infoHistory = ref<GatewayInfoHistoryRecord[]>([]);
const infoHistoryPage = ref(1);
const infoHistorySize = ref(10);
const infoHistoryTotal = ref(0);
const infoHistoryLoading = ref(false);
const onlineLog = ref<GatewayOnlineLogRecord[]>([]);
const onlineLogPage = ref(1);
const onlineLogSize = ref(10);
const onlineLogTotal = ref(0);
const onlineLogLoading = ref(false);
const configReports = ref<GatewayReportRecord[]>([]);
const configRecords = ref<GatewayConfigRecord[]>([]);
const commands = ref<GatewayCommandRecord[]>([]);
const config = ref<GatewayConfigPayload>({});
const info = ref<GatewayInfoPayload>({});
const infoReportedAt = ref<string>();
const sending = ref(false);
const refreshingInfo = ref(false);

async function loadGatewayInfo() {
  try {
    const res = await getGatewayInfo(gatewayCode.value);
    const { reportedAt, ...fields } = res.data ?? {};
    info.value = fields;
    infoReportedAt.value = reportedAt;
  } catch (error) {
    console.error('gateway latest info load failed', error);
  }
}

async function loadInfoHistory() {
  infoHistoryLoading.value = true;
  try {
    const res = await listGatewayInfoHistory({
      gatewayCode: gatewayCode.value,
      page: infoHistoryPage.value,
      size: infoHistorySize.value,
    });
    infoHistory.value = res.data?.records ?? [];
    infoHistoryTotal.value = res.data?.total ?? 0;
  } catch (error) {
    console.error('gateway infoHistory load failed', error);
  } finally {
    infoHistoryLoading.value = false;
  }
}

async function loadOnlineLog() {
  onlineLogLoading.value = true;
  try {
    const res = await listGatewayOnlineLog({
      gatewayCode: gatewayCode.value,
      page: onlineLogPage.value,
      size: onlineLogSize.value,
    });
    onlineLog.value = res.data?.records ?? [];
    onlineLogTotal.value = res.data?.total ?? 0;
  } catch (error) {
    console.error('gateway onlineLog load failed', error);
  } finally {
    onlineLogLoading.value = false;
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
  config.value = merged;
}

async function loadCommands() {
  try {
    const commandRes = await listGatewayCommands({ gatewayCode: gatewayCode.value, serviceType: 9, limit: 100 });
    commands.value = commandRes.data ?? [];
  } catch (error) {
    console.error('gateway commands load failed', error);
  }
}

async function load() {
  if (!gatewayCode.value) return;
  await Promise.all([loadGatewayInfo(), loadInfoHistory(), loadOnlineLog(), loadConfig(), loadCommands()]);
  applyConfig();
}

function delay(ms: number) {
  return new Promise<void>((resolve) => window.setTimeout(resolve, ms));
}

/** 等待 0x06 上报：最新 reportedAt 变化或 0x05 命令进入终态即完成。 */
async function waitForInfoReport(
  targetGateway: string,
  previousReportedAt: string | undefined,
  requestId: string,
): Promise<'cancelled' | 'updated' | 'failed' | 'timeout'> {
  const deadline = Date.now() + INFO_QUERY_TIMEOUT_MS;
  while (Date.now() < deadline) {
    await delay(INFO_QUERY_POLL_MS);
    if (gatewayCode.value !== targetGateway) return 'cancelled';
    const [infoRes, commandRes] = await Promise.all([
      getGatewayInfo(targetGateway),
      listGatewayCommands({ gatewayCode: targetGateway, serviceType: INFO_QUERY_SERVICE_TYPE, limit: 100 }),
    ]);
    const latestReportedAt = infoRes.data?.reportedAt;
    const command = commandRes.data?.find((item) => item.requestId === requestId);
    if (latestReportedAt && latestReportedAt !== previousReportedAt) return 'updated';
    if (command?.status === 'SUCCESS') return 'updated';
    if (command?.status === 'FAILED' || command?.status === 'TIMEOUT') return 'failed';
  }
  return 'timeout';
}

async function refreshInfo() {
  if (!gatewayCode.value) return ElMessage.warning($t('gatewayManage.selectGatewayRequired'));
  if (refreshingInfo.value) return;
  const targetGateway = gatewayCode.value;
  const previousReportedAt = infoReportedAt.value;
  const requestId = `GWINFO-${Date.now()}-${Math.floor(Math.random() * 1000)}`;
  refreshingInfo.value = true;
  try {
    await queryGatewayInfo({ gatewayCode: targetGateway, deviceId: targetGateway, requestId });
    ElMessage.info($t('gatewayManage.infoQuerySent'));
    const result = await waitForInfoReport(targetGateway, previousReportedAt, requestId);
    if (result === 'cancelled') return;
    infoHistoryPage.value = 1;
    await load();
    if (result === 'updated') {
      ElMessage.success($t('gatewayManage.infoQueryUpdated'));
    } else if (result === 'failed') {
      ElMessage.error($t('gatewayManage.infoQueryFailed'));
    } else {
      ElMessage.warning($t('gatewayManage.infoQueryTimeout'));
    }
  } catch (error) {
    ElMessage.error((error as Error).message || $t('common.failed'));
  } finally {
    refreshingInfo.value = false;
  }
}

function onInfoHistoryChange(page: number, size: number) {
  infoHistoryPage.value = page;
  infoHistorySize.value = size;
  void loadInfoHistory();
}

function onOnlineLogChange(page: number, size: number) {
  onlineLogPage.value = page;
  onlineLogSize.value = size;
  void loadOnlineLog();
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

watch(gatewayCode, () => {
  infoHistoryPage.value = 1;
  onlineLogPage.value = 1;
  info.value = {};
  infoReportedAt.value = undefined;
  infoHistory.value = [];
  infoHistoryTotal.value = 0;
  onlineLog.value = [];
  onlineLogTotal.value = 0;
  configRecords.value = [];
  configReports.value = [];
  commands.value = [];
  config.value = {};
  void load();
});
onMounted(load);
</script>

<template>
  <GatewayConsole v-model:gateway-code="gatewayCode" :title="$t('gatewayManage.infoConfigTitle')"
    :description="$t('gatewayManage.infoConfigDesc')">
    <div class="quad-grid">
      <section class="panel quadrant info-quadrant">
        <h3 class="panel-title">{{ $t('gatewayManage.gatewayInfo') }}</h3>
        <GatewayInfoPanel :info="info" :reported-at="infoReportedAt" />
      </section>
      <section class="panel quadrant config-quadrant">
        <h3 class="panel-title">{{ $t('gatewayManage.config') }}</h3>
        <GatewayConfigForm v-model="config" :sending="sending" @send="send" @reboot="reboot" />
      </section>
      <section class="panel quadrant history-quadrant">
        <h3 class="panel-title">{{ $t('gatewayManage.infoHistory') }}</h3>
        <GatewayInfoHistory
          :records="infoHistory"
          :total="infoHistoryTotal"
          :page="infoHistoryPage"
          :size="infoHistorySize"
          :loading="infoHistoryLoading"
          :refreshing="refreshingInfo"
          @change="onInfoHistoryChange"
          @refresh="refreshInfo"
        />
      </section>
      <section class="panel quadrant sendlog-quadrant">
        <h3 class="panel-title">{{ $t('gatewayManage.sendRecord') }}</h3>
        <GatewaySendLogTable :commands="commands" />
      </section>
      <section class="panel quadrant onlinelog-quadrant">
        <h3 class="panel-title">{{ $t('gatewayManage.onlineLog') }}</h3>
        <GatewayOnlineLogTable
          :records="onlineLog"
          :total="onlineLogTotal"
          :page="onlineLogPage"
          :size="onlineLogSize"
          :loading="onlineLogLoading"
          @change="onOnlineLogChange"
        />
      </section>
    </div>
  </GatewayConsole>
</template>

<style scoped>
.quad-grid {
  display: grid;
  grid-template-columns: minmax(0, 0.92fr) minmax(0, 1.08fr);
  grid-template-areas: 'info config' 'history sendlog' 'onlinelog onlinelog';
  gap: 16px;
  align-items: stretch;
}
.info-quadrant { grid-area: info; }
.config-quadrant { grid-area: config; }
.history-quadrant { grid-area: history; }
.sendlog-quadrant { grid-area: sendlog; }
.onlinelog-quadrant { grid-area: onlinelog; }
.quadrant { min-width: 0; min-height: 0; }
@media (max-width: 1100px) {
  .quad-grid { grid-template-columns: minmax(0, 1fr); grid-template-areas: 'info' 'config' 'history' 'sendlog' 'onlinelog'; }
}
</style>
