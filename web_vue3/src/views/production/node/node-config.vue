<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { useRoute } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Search } from '@element-plus/icons-vue';
import type { NodeEntity } from '@/api/iot/node';
import {
  createProductionControlDevice,
  createProductionSensor,
  deleteProductionControlDevice,
  deleteProductionSensor,
  listProductionControlDevices,
  listProductionNodes,
  listProductionSensors,
} from '@/api/iot/production';
import {
  configDevice,
  configNode,
  configSensor,
  listGatewayCommands,
  listGatewayReports,
  parseGatewayPayload,
  queryDeviceConfig,
  queryGatewayNodeConfig,
  querySensorConfig,
  type GatewayCommandRecord,
} from '@/api/iot/gatewayManage';
import {
  listSensorClass,
  listSensorClassType,
  listSensors,
  type SensorClassDict,
  type SensorClassTypeDict,
  type SensorEntity,
} from '@/api/iot/sensor';
import {
  listControlDevices,
  listDeviceClass,
  listDeviceClassType,
  type DeviceClassDict,
  type DeviceClassTypeDict,
  type DeviceCtrlEntity,
} from '@/api/iot/device';
import NodeDeployLogTable from './components/NodeDeployLogTable.vue';

const { t } = useI18n();
const route = useRoute();

const QUERY_POLL_MS = 1_000;
const QUERY_TIMEOUT_MS = 30_000;

/* 协议 serviceType：查询命令 / 上报 / 配置下发 */
const NODE_QUERY_ST = 11;
const NODE_REPORT_ST = 12;
const NODE_DEPLOY_ST = 13;
const SENSOR_QUERY_ST = 15;
const SENSOR_REPORT_ST = 16;
const SENSOR_DEPLOY_ST = 17;
const DEVICE_QUERY_ST = 19;
const DEVICE_REPORT_ST = 20;
const DEVICE_DEPLOY_ST = 21;

/* ===================== 节点选择 ===================== */
const loading = ref(false);
const nodes = ref<NodeEntity[]>([]);
const typeFilter = ref<number | ''>('');
const codeFilter = ref('');
const nameFilter = ref('');
const gatewayFilter = ref('');
const page = ref(1);
const pageSize = ref(5);
const sensorCountMap = ref(new Map<string, number>());
const deviceCountMap = ref(new Map<string, number>());

const selected = ref<NodeEntity | null>(null);

const NODE_TYPES: Record<number, string> = { 1: 'node.type_1', 2: 'node.type_2', 3: 'node.type_3', 4: 'node.type_4' };

function typeName(type?: number) {
  if (type === undefined || type === null) return '--';
  const label = NODE_TYPES[type];
  return label ? t(label) : String(type);
}

function formatTime(value?: string) {
  if (!value) return '--';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

/** 筛选（网关模糊匹配）+ 排序（默认创建时间倒序，可按节点编码/创建时间切换）。 */
const sortState = ref<{ prop: 'nodeCode' | 'createTime'; order: 'ascending' | 'descending' | null }>({
  prop: 'createTime', order: 'descending',
});

const filtered = computed(() => {
  const matches = nodes.value.filter((n) => {
    const code = codeFilter.value.trim().toLowerCase();
    const name = nameFilter.value.trim().toLowerCase();
    const gateway = gatewayFilter.value.trim().toLowerCase();
    return (!code || (n.nodeCode || '').toLowerCase().includes(code))
      && (!name || (n.nodeName || '').toLowerCase().includes(name))
      && (!gateway || (n.gatewayCode || '').toLowerCase().includes(gateway))
      && (typeFilter.value === '' || n.nodeType === typeFilter.value);
  });
  const { prop, order } = sortState.value;
  if (!order) return matches;
  const factor = order === 'ascending' ? 1 : -1;
  return [...matches].sort((a, b) => {
    if (prop === 'nodeCode') return factor * (a.nodeCode || '').localeCompare(b.nodeCode || '');
    return factor * (a.createTime || '').localeCompare(b.createTime || '');
  });
});

function onSortChange({ prop, order }: { prop: string; order: 'ascending' | 'descending' | null }) {
  if (prop !== 'nodeCode' && prop !== 'createTime') return;
  sortState.value = { prop, order };
}

const paged = computed(() => filtered.value.slice((page.value - 1) * pageSize.value, page.value * pageSize.value));

watch([typeFilter, codeFilter, nameFilter, gatewayFilter, pageSize], () => {
  page.value = 1;
});

function resetFilter() {
  typeFilter.value = '';
  codeFilter.value = '';
  nameFilter.value = '';
  gatewayFilter.value = '';
  page.value = 1;
}

async function load() {
  loading.value = true;
  try {
    const [nodeRes, sensorRes, deviceRes] = await Promise.all([
      listProductionNodes(),
      listProductionSensors(),
      listProductionControlDevices(),
    ]);
    nodes.value = nodeRes.data ?? [];
    const sCount = new Map<string, number>();
    for (const s of sensorRes.data ?? []) {
      if (s.nodeCode) sCount.set(s.nodeCode, (sCount.get(s.nodeCode) || 0) + 1);
    }
    const dCount = new Map<string, number>();
    for (const d of deviceRes.data ?? []) {
      if (d.nodeCode) dCount.set(d.nodeCode, (dCount.get(d.nodeCode) || 0) + 1);
    }
    sensorCountMap.value = sCount;
    deviceCountMap.value = dCount;
    if (selected.value) {
      const again = nodes.value.find((n) => n.nodeCode === selected.value?.nodeCode);
      if (again) selectNode(again);
      else clearSelected();
    }
  } catch (error) {
    ElMessage.error((error as Error).message || t('production.loadFailed'));
  } finally {
    loading.value = false;
  }
}

function clearSelected() {
  selected.value = null;
  sensors.value = [];
  devices.value = [];
  nodeCommands.value = [];
  sensorCommands.value = [];
  deviceCommands.value = [];
}

async function selectNode(row: NodeEntity | null) {
  if (!row) return;
  selected.value = row;
  nodeForm.nodeCode = row.nodeCode || '';
  nodeForm.nodeType = row.nodeType ?? 1;
  nodeForm.reportInterval = row.reportInterval ?? 60;
  nodeForm.loraFreqGroup = 1;
  sensorDirty.value = false;
  deviceDirty.value = false;
  await Promise.all([loadAssignments(), loadDeployRecords()]);
}

/* ===================== 字典 ===================== */
const sensorClasses = ref<SensorClassDict[]>([]);
const sensorClassTypes = ref<SensorClassTypeDict[]>([]);
const deviceClasses = ref<DeviceClassDict[]>([]);
const deviceClassTypes = ref<DeviceClassTypeDict[]>([]);
const sensorTypeNameMap = computed(() => new Map(sensorClassTypes.value.map((d) => [d.classType, d.classTypeName || d.classType])));
const deviceTypeNameMap = computed(() => new Map(deviceClassTypes.value.map((d) => [d.type, d.typeName || d.type])));
const sensorClassNameMap = computed(() => new Map(sensorClasses.value.map((d) => [d.sensorClass, d.className || d.sensorClass])));
const deviceClassNameMap = computed(() => new Map(deviceClasses.value.map((d) => [d.deviceClass, d.className || d.deviceClass])));

async function loadDicts() {
  try {
    const [sc, sct, dc, dct] = await Promise.all([
      listSensorClass(),
      listSensorClassType(),
      listDeviceClass(),
      listDeviceClassType(),
    ]);
    sensorClasses.value = sc.data ?? [];
    sensorClassTypes.value = sct.data ?? [];
    deviceClasses.value = dc.data ?? [];
    deviceClassTypes.value = dct.data ?? [];
  } catch {
    // 字典加载失败时类型列回退显示编码
  }
}

/* ===================== 当前节点传感器/设备 ===================== */
const detailLoading = ref(false);
const sensors = ref<SensorEntity[]>([]);
const devices = ref<DeviceCtrlEntity[]>([]);

/** 按通道号升序（通道非数字的排最后）。 */
function byChannel<T extends { channel?: string }>(a: T, b: T) {
  const ca = Number(a.channel);
  const cb = Number(b.channel);
  const na = Number.isNaN(ca) ? Number.MAX_SAFE_INTEGER : ca;
  const nb = Number.isNaN(cb) ? Number.MAX_SAFE_INTEGER : cb;
  return na - nb;
}

async function loadAssignments() {
  const node = selected.value;
  if (!node?.nodeCode) return;
  detailLoading.value = true;
  try {
    const [sensorRes, deviceRes] = await Promise.all([
      listSensors(node.nodeCode),
      listControlDevices(node.nodeCode),
    ]);
    sensors.value = (sensorRes.data ?? []).sort(byChannel);
    devices.value = (deviceRes.data ?? []).sort(byChannel);
  } catch (error) {
    ElMessage.error((error as Error).message || t('production.loadFailed'));
  } finally {
    detailLoading.value = false;
  }
}

/* ===================== 新增（从可选类型选择）/ 删除 ===================== */
const assignDialog = reactive<{
  visible: boolean;
  kind: 'SENSOR' | 'CTRL';
  classType: string;
  classTypeName: string;
  parentClass: string;
  channel: string;
  name: string;
}>({ visible: false, kind: 'SENSOR', classType: '', classTypeName: '', parentClass: '', channel: '', name: '' });
const assigning = ref(false);
const typeDialog = reactive<{ visible: boolean; kind: 'SENSOR' | 'CTRL' }>({ visible: false, kind: 'SENSOR' });

/** 数据变化标记：新增/删除后为 true（高亮且可下发），下发成功或切换节点后复位。 */
const sensorDirty = ref(false);
const deviceDirty = ref(false);


function nextChannel(kind: 'SENSOR' | 'CTRL') {
  const list = kind === 'SENSOR' ? sensors.value : devices.value;
  let max = 0;
  for (const item of list) {
    const ch = Number(item.channel);
    if (!Number.isNaN(ch) && ch > max) max = ch;
  }
  return String(max + 1).padStart(2, '0');
}

function sensorClassOf(classType: string) {
  return sensorClassTypes.value.find((d) => d.classType === classType)?.sensorClass || classType.slice(0, 2);
}

function deviceClassOf(type: string) {
  return deviceClassTypes.value.find((d) => d.type === type)?.deviceClass || type.slice(0, 2);
}

function openTypeDialog(kind: 'SENSOR' | 'CTRL') {
  if (!selected.value?.nodeCode) return ElMessage.warning(t('production.nodeConfig.selectNodeFirst'));
  typeDialog.kind = kind;
  typeDialog.visible = true;
}

function chooseType(row: SensorClassTypeDict | DeviceClassTypeDict) {
  if (typeDialog.kind === 'SENSOR') {
    const item = row as SensorClassTypeDict;
    assignDialog.kind = 'SENSOR';
    assignDialog.classType = item.classType;
    assignDialog.classTypeName = item.classTypeName || item.classType;
    assignDialog.parentClass = item.sensorClass || sensorClassOf(item.classType);
    assignDialog.channel = nextChannel('SENSOR');
    assignDialog.name = `${assignDialog.classTypeName} ${assignDialog.channel}`;
  } else {
    const item = row as DeviceClassTypeDict;
    assignDialog.kind = 'CTRL';
    assignDialog.classType = item.type;
    assignDialog.classTypeName = item.typeName || item.type;
    assignDialog.parentClass = item.deviceClass || deviceClassOf(item.type);
    assignDialog.channel = nextChannel('CTRL');
    assignDialog.name = `${assignDialog.classTypeName} ${assignDialog.channel}`;
  }
  typeDialog.visible = false;
  assignDialog.visible = true;
}

function onAssignChannelInput() {
  assignDialog.name = `${assignDialog.classTypeName} ${assignDialog.channel}`;
}

async function submitAssign() {
  const node = selected.value;
  if (!node?.nodeCode) return;
  const channel = assignDialog.channel.trim();
  if (!channel) {
    ElMessage.warning(t('production.channelRequired'));
    return;
  }
  if (!assignDialog.name.trim()) {
    ElMessage.warning(t('production.nameRequired'));
    return;
  }
  assigning.value = true;
  try {
    if (assignDialog.kind === 'SENSOR') {
      const unit = sensorClasses.value.find((c) => c.sensorClass === assignDialog.parentClass)?.unit || '';
      const res = await createProductionSensor({
        nodeCode: node.nodeCode,
        channel,
        sensorName: assignDialog.name.trim(),
        sensorClass: assignDialog.parentClass,
        sensorClassType: assignDialog.classType,
        unit,
      });
      ElMessage.success(t('production.created', { code: res.data?.sensorCode || '' }));
      sensorDirty.value = true;
    } else {
      const res = await createProductionControlDevice({
        nodeCode: node.nodeCode,
        channel,
        deviceName: assignDialog.name.trim(),
        deviceClass: assignDialog.parentClass,
        deviceClassType: assignDialog.classType,
        connectType: 0,
      });
      ElMessage.success(t('production.created', { code: res.data?.deviceCode || '' }));
      deviceDirty.value = true;
    }
    assignDialog.visible = false;
    await Promise.all([loadAssignments(), load()]);
  } catch (error) {
    ElMessage.error((error as Error).message || t('gateway.saveFailed'));
  } finally {
    assigning.value = false;
  }
}

async function removeSensor(row: SensorEntity) {
  try {
    await ElMessageBox.confirm(t('production.deleteConfirm', { code: row.sensorCode }), t('common.deleteTitle'), { type: 'warning' });
  } catch {
    return;
  }
  try {
    await deleteProductionSensor(row.id);
    ElMessage.success(t('control.deleted'));
    sensorDirty.value = true;
    await Promise.all([loadAssignments(), load()]);
  } catch (error) {
    ElMessage.error((error as Error).message || t('control.deleteFailed'));
  }
}

async function removeDevice(row: DeviceCtrlEntity) {
  try {
    await ElMessageBox.confirm(t('production.deleteConfirm', { code: row.deviceCode }), t('common.deleteTitle'), { type: 'warning' });
  } catch {
    return;
  }
  try {
    await deleteProductionControlDevice(row.id);
    ElMessage.success(t('control.deleted'));
    deviceDirty.value = true;
    await Promise.all([loadAssignments(), load()]);
  } catch (error) {
    ElMessage.error((error as Error).message || t('control.deleteFailed'));
  }
}

/* ===================== 通用：等待上报 / 失败原因 ===================== */
function delay(ms: number) {
  return new Promise<void>((resolve) => window.setTimeout(resolve, ms));
}

function boundGateway() {
  return selected.value?.gatewayCode || '';
}

function ensureGateway(): string | null {
  if (!selected.value?.nodeCode) {
    ElMessage.warning(t('production.nodeConfig.selectNodeFirst'));
    return null;
  }
  const gateway = boundGateway();
  if (!gateway) {
    ElMessage.warning(t('gatewayManage.nodeNotBound'));
    return null;
  }
  return gateway;
}

async function waitForReport(
  gateway: string,
  nodeCode: string,
  reportType: number,
  queryType: number,
  requestId: string,
  previousReportedAt: string | undefined,
): Promise<'cancelled' | 'updated' | 'failed'> {
  const deadline = Date.now() + QUERY_TIMEOUT_MS;
  while (Date.now() < deadline) {
    await delay(QUERY_POLL_MS);
    if (selected.value?.nodeCode !== nodeCode || boundGateway() !== gateway) return 'cancelled';
    const [reportRes, commandRes] = await Promise.all([
      listGatewayReports({ gatewayCode: gateway, serviceType: reportType, limit: 20 }),
      listGatewayCommands({ gatewayCode: gateway, serviceType: queryType, limit: 100 }),
    ]);
    const latestReportedAt = reportRes.data?.[0]?.reportedAt;
    const command = commandRes.data?.find((item: GatewayCommandRecord) => item.requestId === requestId);
    if (latestReportedAt && latestReportedAt !== previousReportedAt) return 'updated';
    if (command?.status === 'SUCCESS') return 'updated';
    if (command?.status === 'FAILED' || command?.status === 'TIMEOUT') return 'failed';
  }
  return 'failed';
}

async function commandReason(gateway: string, queryType: number, requestId: string) {
  try {
    const res = await listGatewayCommands({ gatewayCode: gateway, serviceType: queryType, limit: 100 });
    const command = res.data?.find((item: GatewayCommandRecord) => item.requestId === requestId);
    return command?.reason || command?.result || '';
  } catch {
    return '';
  }
}

async function previousReportAt(gateway: string, reportType: number) {
  try {
    const res = await listGatewayReports({ gatewayCode: gateway, serviceType: reportType, limit: 20 });
    return res.data?.[0]?.reportedAt;
  } catch {
    return undefined;
  }
}

/** 查询失败统一提醒：FAILED 取 reason，否则按超时提示。 */
function notifyQueryResult(
  result: 'cancelled' | 'updated' | 'failed',
  reason: string,
  updatedKey: string,
  failedKey: string,
  timeoutKey: string,
) {
  if (result === 'updated') {
    ElMessage.success(t(updatedKey));
  } else if (reason) {
    ElMessage.error(`${t(failedKey)}: ${reason}`);
  } else {
    ElMessage.error(t(timeoutKey));
  }
}

/* ===================== 节点当前配置（0x0B→0x0C / 0x0D） ===================== */
const nodeForm = reactive<{ nodeCode: string; nodeType: number; reportInterval: number; loraFreqGroup: number }>({
  nodeCode: '', nodeType: 1, reportInterval: 60, loraFreqGroup: 1,
});
const refreshingNode = ref(false);
const sendingNode = ref(false);

async function refreshNodeConfig() {
  const gateway = ensureGateway();
  const nodeCode = selected.value?.nodeCode;
  if (!gateway || !nodeCode) return;
  if (refreshingNode.value) return;
  const requestId = `GWNQ-${Date.now()}-${Math.floor(Math.random() * 1000)}`;
  const prev = await previousReportAt(gateway, NODE_REPORT_ST);
  refreshingNode.value = true;
  try {
    await queryGatewayNodeConfig({ gatewayCode: gateway, deviceId: gateway, requestId });
    ElMessage.info(t('gatewayManage.nodeQuerySent'));
    const result = await waitForReport(gateway, nodeCode, NODE_REPORT_ST, NODE_QUERY_ST, requestId, prev);
    if (result === 'cancelled') return;
    if (result === 'updated') {
      const res = await listGatewayReports({ gatewayCode: gateway, serviceType: NODE_REPORT_ST, limit: 20 });
      const report = parseGatewayPayload<{ nodes?: Array<{ nodeId?: string; reportInterval?: number }> }>(res.data?.[0]?.payload);
      const mine = (report.nodes || []).find((n) => n.nodeId === nodeCode);
      if (mine?.reportInterval !== undefined && mine.reportInterval !== null) {
        nodeForm.reportInterval = mine.reportInterval;
      }
      ElMessage.success(t('gatewayManage.nodeQueryUpdated'));
    } else {
      const reason = await commandReason(gateway, NODE_QUERY_ST, requestId);
      notifyQueryResult(result, reason, 'gatewayManage.nodeQueryUpdated', 'gatewayManage.nodeQueryFailed', 'gatewayManage.nodeQueryTimeout');
    }
  } catch (error) {
    ElMessage.error((error as Error).message || t('gatewayManage.nodeQueryFailed'));
  } finally {
    refreshingNode.value = false;
  }
}

async function sendNodeConfig() {
  const gateway = ensureGateway();
  if (!gateway) return;
  if (sendingNode.value) return;
  try {
    await ElMessageBox.confirm(t('gatewayManage.nodeSendConfirm'), t('gatewayManage.nodeConfigPanel.send'), { type: 'warning' });
  } catch {
    return;
  }
  sendingNode.value = true;
  try {
    await configNode({
      gatewayCode: gateway,
      deviceId: gateway,
      requestId: `GWNODE-${Date.now()}`,
      serviceDataDecoded: {
        nodeSize: 1,
        nodes: [{
          nodeType: nodeForm.nodeType,
          nodeId: nodeForm.nodeCode,
          reportInterval: nodeForm.reportInterval,
          loraFreqGroup: nodeForm.loraFreqGroup,
        }],
      },
    });
    ElMessage.success(t('gatewayManage.sent'));
    await loadDeployRecords();
  } catch (error) {
    ElMessage.error((error as Error).message || t('common.failed'));
  } finally {
    sendingNode.value = false;
  }
}

/* ===================== 传感器配置（0x0F→0x10 / 0x11） ===================== */
const refreshingSensors = ref(false);
const sendingSensors = ref(false);

function buildSensorPayload() {
  const invalid = sensors.value.find((s) => !Number.isInteger(Number(s.sensorClassType)));
  if (invalid) {
    ElMessage.warning(`${t('gatewayManage.nodeIdInvalid')}: ${invalid.sensorCode}`);
    return null;
  }
  return {
    nodeId: selected.value?.nodeCode || '',
    sensorSize: sensors.value.length,
    sensors: sensors.value.map((s) => ({
      channel: Number(s.channel) || 0,
      sensorType: Number(s.sensorClassType),
      sensorCode: s.sensorCode,
      readHex: s.commandRead || '',
    })),
  };
}

async function refreshSensorConfig() {
  const gateway = ensureGateway();
  const nodeCode = selected.value?.nodeCode;
  if (!gateway || !nodeCode) return;
  if (refreshingSensors.value) return;
  const requestId = `GWSENSQ-${Date.now()}-${Math.floor(Math.random() * 1000)}`;
  const prev = await previousReportAt(gateway, SENSOR_REPORT_ST);
  refreshingSensors.value = true;
  try {
    await querySensorConfig({
      gatewayCode: gateway,
      deviceId: gateway,
      requestId,
      serviceDataDecoded: { nodeId: nodeCode },
    });
    ElMessage.info(t('gatewayManage.sensorQuerySent'));
    const result = await waitForReport(gateway, nodeCode, SENSOR_REPORT_ST, SENSOR_QUERY_ST, requestId, prev);
    if (result === 'cancelled') return;
    if (result === 'updated') {
      const res = await listGatewayReports({ gatewayCode: gateway, serviceType: SENSOR_REPORT_ST, limit: 20 });
      const report = parseGatewayPayload<{ sensors?: Array<{ channel?: number; sensorType?: number; sensorCode?: string; readHex?: string }> }>(res.data?.[0]?.payload);
      for (const reported of report.sensors || []) {
        const row = sensors.value.find((s) => s.sensorCode === reported.sensorCode)
          || sensors.value.find((s) => Number(s.channel) === reported.channel);
        if (!row) continue;
        if (reported.sensorCode) row.sensorCode = reported.sensorCode;
        if (reported.readHex !== undefined) row.commandRead = reported.readHex;
        if (reported.channel !== undefined && reported.channel !== null) row.channel = String(reported.channel).padStart(2, '0');
      }
      ElMessage.success(t('gatewayManage.sensorQueryUpdated'));
    } else {
      const reason = await commandReason(gateway, SENSOR_QUERY_ST, requestId);
      notifyQueryResult(result, reason, 'gatewayManage.sensorQueryUpdated', 'gatewayManage.sensorQueryFailed', 'gatewayManage.sensorQueryTimeout');
    }
  } catch (error) {
    ElMessage.error((error as Error).message || t('gatewayManage.sensorQueryFailed'));
  } finally {
    refreshingSensors.value = false;
  }
}

async function sendSensorConfig() {
  const gateway = ensureGateway();
  if (!gateway) return;
  const payload = buildSensorPayload();
  if (!payload || payload.sensorSize === 0) return;
  if (sendingSensors.value) return;
  try {
    await ElMessageBox.confirm(
      t('gatewayManage.sensorSendConfirm', { count: payload.sensorSize }),
      t('gatewayManage.sendSensorConfig'),
      { type: 'warning' },
    );
  } catch {
    return;
  }
  sendingSensors.value = true;
  try {
    await configSensor({
      gatewayCode: gateway,
      deviceId: gateway,
      requestId: `GWSENS-${Date.now()}`,
      serviceDataDecoded: payload,
    });
    ElMessage.success(t('gatewayManage.sent'));
    sensorDirty.value = false;
    await loadDeployRecords();
  } catch (error) {
    ElMessage.error((error as Error).message || t('common.failed'));
  } finally {
    sendingSensors.value = false;
  }
}

/* ===================== 设备配置（0x13→0x14 / 0x15） ===================== */
const refreshingDevices = ref(false);
const sendingDevices = ref(false);

function buildDevicePayload() {
  const invalid = devices.value.find((d) => !Number.isInteger(Number(d.deviceClassType)));
  if (invalid) {
    ElMessage.warning(`${t('gatewayManage.nodeIdInvalid')}: ${invalid.deviceCode}`);
    return null;
  }
  return {
    nodeId: selected.value?.nodeCode || '',
    deviceSize: devices.value.length,
    devices: devices.value.map((d) => ({
      channel: Number(d.channel) || 0,
      switchType: d.connectType ?? 0,
      deviceType: Number(d.deviceClassType),
      deviceCode: d.deviceCode,
      onHex: d.commandOn || '',
      offHex: d.commandOff || '',
      setHex: d.commandSet || '',
    })),
  };
}

async function refreshDeviceConfig() {
  const gateway = ensureGateway();
  const nodeCode = selected.value?.nodeCode;
  if (!gateway || !nodeCode) return;
  if (refreshingDevices.value) return;
  const requestId = `GWDEVQ-${Date.now()}-${Math.floor(Math.random() * 1000)}`;
  const prev = await previousReportAt(gateway, DEVICE_REPORT_ST);
  refreshingDevices.value = true;
  try {
    await queryDeviceConfig({
      gatewayCode: gateway,
      deviceId: gateway,
      requestId,
      serviceDataDecoded: { nodeId: nodeCode },
    });
    ElMessage.info(t('gatewayManage.deviceQuerySent'));
    const result = await waitForReport(gateway, nodeCode, DEVICE_REPORT_ST, DEVICE_QUERY_ST, requestId, prev);
    if (result === 'cancelled') return;
    if (result === 'updated') {
      const res = await listGatewayReports({ gatewayCode: gateway, serviceType: DEVICE_REPORT_ST, limit: 20 });
      const report = parseGatewayPayload<{ devices?: Array<{ channel?: number; deviceCode?: string; onHex?: string; offHex?: string; setHex?: string; switchType?: number }> }>(res.data?.[0]?.payload);
      for (const reported of report.devices || []) {
        const row = devices.value.find((d) => d.deviceCode === reported.deviceCode)
          || devices.value.find((d) => Number(d.channel) === reported.channel);
        if (!row) continue;
        if (reported.deviceCode) row.deviceCode = reported.deviceCode;
        if (reported.onHex !== undefined) row.commandOn = reported.onHex;
        if (reported.offHex !== undefined) row.commandOff = reported.offHex;
        if (reported.setHex !== undefined) row.commandSet = reported.setHex;
        if (reported.switchType !== undefined && reported.switchType !== null) row.connectType = reported.switchType;
        if (reported.channel !== undefined && reported.channel !== null) row.channel = String(reported.channel).padStart(2, '0');
      }
      ElMessage.success(t('gatewayManage.deviceQueryUpdated'));
    } else {
      const reason = await commandReason(gateway, DEVICE_QUERY_ST, requestId);
      notifyQueryResult(result, reason, 'gatewayManage.deviceQueryUpdated', 'gatewayManage.deviceQueryFailed', 'gatewayManage.deviceQueryTimeout');
    }
  } catch (error) {
    ElMessage.error((error as Error).message || t('gatewayManage.deviceQueryFailed'));
  } finally {
    refreshingDevices.value = false;
  }
}

async function sendDeviceConfig() {
  const gateway = ensureGateway();
  if (!gateway) return;
  const payload = buildDevicePayload();
  if (!payload || payload.deviceSize === 0) return;
  if (sendingDevices.value) return;
  try {
    await ElMessageBox.confirm(
      t('gatewayManage.deviceSendConfirm', { count: payload.deviceSize }),
      t('gatewayManage.sendDeviceConfig'),
      { type: 'warning' },
    );
  } catch {
    return;
  }
  sendingDevices.value = true;
  try {
    await configDevice({
      gatewayCode: gateway,
      deviceId: gateway,
      requestId: `GWDEV-${Date.now()}`,
      serviceDataDecoded: payload,
    });
    ElMessage.success(t('gatewayManage.sent'));
    deviceDirty.value = false;
    await loadDeployRecords();
  } catch (error) {
    ElMessage.error((error as Error).message || t('common.failed'));
  } finally {
    sendingDevices.value = false;
  }
}

/* ===================== 下发记录（按节点过滤） ===================== */
const nodeCommands = ref<GatewayCommandRecord[]>([]);
const sensorCommands = ref<GatewayCommandRecord[]>([]);
const deviceCommands = ref<GatewayCommandRecord[]>([]);

function filterByNode(list: GatewayCommandRecord[], nodeCode: string, kind: 'node' | 'sensor' | 'device') {
  return list.filter((c) => {
    const payload = parseGatewayPayload<Record<string, unknown>>(c.payload);
    if (kind === 'node') {
      const nodesInPayload = (payload.nodes as Array<{ nodeId?: string }> | undefined) || [];
      return nodesInPayload.some((n) => n.nodeId === nodeCode);
    }
    return payload.nodeId === nodeCode;
  });
}

async function loadDeployRecords() {
  const node = selected.value;
  const gateway = node?.gatewayCode;
  const nodeCode = node?.nodeCode;
  if (!gateway || !nodeCode) {
    nodeCommands.value = [];
    sensorCommands.value = [];
    deviceCommands.value = [];
    return;
  }
  try {
    const [nodeRes, sensorRes, deviceRes] = await Promise.all([
      listGatewayCommands({ gatewayCode: gateway, serviceType: NODE_DEPLOY_ST, limit: 100 }),
      listGatewayCommands({ gatewayCode: gateway, serviceType: SENSOR_DEPLOY_ST, limit: 100 }),
      listGatewayCommands({ gatewayCode: gateway, serviceType: DEVICE_DEPLOY_ST, limit: 100 }),
    ]);
    nodeCommands.value = filterByNode(nodeRes.data ?? [], nodeCode, 'node');
    sensorCommands.value = filterByNode(sensorRes.data ?? [], nodeCode, 'sensor');
    deviceCommands.value = filterByNode(deviceRes.data ?? [], nodeCode, 'device');
  } catch (error) {
    console.error('node deploy records load failed', error);
  }
}

onMounted(async () => {
  void loadDicts();
  await load();
  const preselect = String(route.query.nodeCode || '');
  if (preselect) {
    const target = nodes.value.find((n) => n.nodeCode === preselect);
    if (target) selectNode(target);
  }
});
</script>

<template>
  <div class="prod-page" v-loading="loading">
    <h2 class="page-title">{{ $t('route.productionNodeConfig') }}</h2>

    <div class="filter-bar">
      <el-select v-model="typeFilter" class="type-select" clearable :placeholder="$t('production.nodeConfig.searchNodeType')" :aria-label="$t('production.nodeConfig.searchNodeType')">
        <el-option v-for="(label, value) in NODE_TYPES" :key="value" :label="$t(label)" :value="Number(value)" />
      </el-select>
      <el-input v-model="codeFilter" class="code-input" clearable :placeholder="$t('production.nodeConfig.searchNodeCode')" :aria-label="$t('production.nodeConfig.searchNodeCode')">
        <template #prefix><el-icon><Search /></el-icon></template>
      </el-input>
      <el-input v-model="nameFilter" class="name-input" clearable :placeholder="$t('production.nodeConfig.searchName')" :aria-label="$t('production.nodeConfig.searchName')" />
      <el-input v-model="gatewayFilter" class="gateway-input" clearable :placeholder="$t('production.nodeConfig.searchGateway')" :aria-label="$t('production.nodeConfig.searchGateway')" />
      <el-button type="primary" @click="load">{{ $t('common.search') }}</el-button>
      <el-button @click="resetFilter">{{ $t('common.reset') }}</el-button>
    </div>

    <div class="table-card" v-loading="loading">
      <h3 class="section-title">{{ $t('production.nodeConfig.nodeList') }}</h3>
      <el-table
        :data="paged"
        border
        size="small"
        max-height="260"
        highlight-current-row
        :default-sort="{ prop: 'createTime', order: 'descending' }"
        style="width: 100%"
        :empty-text="$t('production.empty')"
        @current-change="selectNode"
        @sort-change="onSortChange"
      >
        <el-table-column :label="$t('common.page')" type="index" :index="(idx: number) => (page - 1) * pageSize + idx + 1" width="64" align="center" />
        <el-table-column prop="nodeCode" :label="$t('node.nodeCode')" min-width="200" sortable="custom">
          <template #default="{ row }"><span class="mono">{{ row.nodeCode }}</span></template>
        </el-table-column>
        <el-table-column prop="nodeName" :label="$t('node.name')" min-width="140" show-overflow-tooltip />
        <el-table-column :label="$t('node.type')" width="110" align="center">
          <template #default="{ row }">{{ typeName(row.nodeType) }}</template>
        </el-table-column>
        <el-table-column :label="$t('production.boundGateway')" min-width="190">
          <template #default="{ row }"><span class="mono">{{ row.gatewayCode || '--' }}</span></template>
        </el-table-column>
        <el-table-column :label="$t('common.createTime')" min-width="150" align="center" prop="createTime" sortable="custom">
          <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
        </el-table-column>
        <el-table-column :label="$t('production.sensorCount')" width="100" align="center">
          <template #default="{ row }">{{ sensorCountMap.get(row.nodeCode) ?? 0 }}</template>
        </el-table-column>
        <el-table-column :label="$t('production.deviceCount')" width="100" align="center">
          <template #default="{ row }">{{ deviceCountMap.get(row.nodeCode) ?? 0 }}</template>
        </el-table-column>
      </el-table>
      <div class="pager">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="pageSize"
          :total="filtered.length"
          :page-sizes="[5, 10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          background
          small
        />
      </div>
    </div>

    <template v-if="selected">
      <!-- 上：节点当前配置 + 节点配置下发记录 -->
      <div class="split-card">
        <div class="split-left panel">
          <h3 class="section-title">{{ $t('gatewayManage.nodeFormTitle') }}</h3>
          <el-form label-width="90px" class="node-form compact">
            <el-form-item :label="$t('node.nodeCode')">
              <el-input v-model="nodeForm.nodeCode" disabled size="small" />
            </el-form-item>
            <el-form-item :label="$t('node.type')">
              <el-input :model-value="typeName(nodeForm.nodeType)" disabled size="small" />
            </el-form-item>
            <el-form-item :label="$t('gatewayManage.nodePage.reportFrequency')">
              <el-input-number v-model="nodeForm.reportInterval" :min="1" :max="65535" size="small" controls-position="right" />
            </el-form-item>
            <el-form-item :label="$t('gatewayManage.configFields.loraFreqGroup')">
              <el-input-number v-model="nodeForm.loraFreqGroup" :min="0" :max="255" size="small" controls-position="right" />
            </el-form-item>
          </el-form>
          <div class="actions">
            <el-button :loading="refreshingNode" @click="refreshNodeConfig">{{ $t('gatewayManage.refreshConfig') }}</el-button>
            <el-button type="primary" :loading="sendingNode" @click="sendNodeConfig">{{ $t('gatewayManage.nodeConfigPanel.send') }}</el-button>
          </div>
        </div>
        <div class="split-right panel">
          <h3 class="section-title">{{ $t('gatewayManage.nodeSendHistory') }}</h3>
          <NodeDeployLogTable :commands="nodeCommands" />
        </div>
      </div>

      <!-- 中：节点传感器列表 + 传感器配置下发记录 -->
      <div class="split-card" v-loading="detailLoading">
        <div class="split-left panel">
          <div class="panel-head">
            <h3 class="section-title">{{ $t('gatewayManage.sensorListTitle') }}</h3>
            <div class="actions">
              <el-button type="primary" plain v-permission="'production:sensor:create'" @click="openTypeDialog('SENSOR')">
                {{ $t('common.add') }}
              </el-button>
              <el-button :loading="refreshingSensors" @click="refreshSensorConfig">{{ $t('gatewayManage.refreshSensorConfig') }}</el-button>
              <el-button :type="sensorDirty ? 'primary' : undefined" :disabled="!sensorDirty || refreshingSensors" :loading="sendingSensors" @click="sendSensorConfig">
                {{ $t('gatewayManage.sendSensorConfig') }}
              </el-button>
            </div>
          </div>
          <el-table :data="sensors" border style="width: 100%" :empty-text="$t('common.empty')">
            <el-table-column prop="channel" :label="$t('gatewayManage.nodePage.channel')" width="70" align="center" />
            <el-table-column prop="sensorCode" :label="$t('sensor.sensorCode')" min-width="180" show-overflow-tooltip>
              <template #default="{ row }"><span class="mono">{{ row.sensorCode || '--' }}</span></template>
            </el-table-column>
            <el-table-column :label="$t('production.nodeConfig.sensorType')" min-width="140" show-overflow-tooltip>
              <template #default="{ row }">
                {{ (row.sensorClassType && sensorTypeNameMap.get(row.sensorClassType)) || row.sensorClassType || '--' }}
              </template>
            </el-table-column>
            <el-table-column prop="commandRead" :label="$t('gatewayManage.nodePage.readCommand')" min-width="140" show-overflow-tooltip>
              <template #default="{ row }"><span class="mono">{{ row.commandRead || '--' }}</span></template>
            </el-table-column>
            <el-table-column :label="$t('common.actions')" width="80" align="center">
              <template #default="{ row }">
                <el-button link type="danger" v-permission="'production:sensor:delete'" @click="removeSensor(row)">{{ $t('common.delete') }}</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
        <div class="split-right panel">
          <h3 class="section-title">{{ $t('gatewayManage.sensorSendHistory') }}</h3>
          <NodeDeployLogTable :commands="sensorCommands" />
        </div>
      </div>

      <!-- 下：节点设备列表 + 设备配置下发记录 -->
      <div class="split-card" v-loading="detailLoading">
        <div class="split-left panel">
          <div class="panel-head">
            <h3 class="section-title">{{ $t('gatewayManage.deviceListTitle') }}</h3>
            <div class="actions">
              <el-button type="primary" plain v-permission="'production:ctrl:create'" @click="openTypeDialog('CTRL')">
                {{ $t('common.add') }}
              </el-button>
              <el-button :loading="refreshingDevices" @click="refreshDeviceConfig">{{ $t('gatewayManage.refreshDeviceConfig') }}</el-button>
              <el-button :type="deviceDirty ? 'primary' : undefined" :disabled="!deviceDirty || refreshingDevices" :loading="sendingDevices" @click="sendDeviceConfig">
                {{ $t('gatewayManage.sendDeviceConfig') }}
              </el-button>
            </div>
          </div>
          <el-table :data="devices" border style="width: 100%" :empty-text="$t('common.empty')">
            <el-table-column prop="channel" :label="$t('gatewayManage.nodePage.channel')" width="70" align="center" />
            <el-table-column prop="deviceCode" :label="$t('device.code')" min-width="180" show-overflow-tooltip>
              <template #default="{ row }"><span class="mono">{{ row.deviceCode || '--' }}</span></template>
            </el-table-column>
            <el-table-column :label="$t('production.nodeConfig.deviceType')" min-width="140" show-overflow-tooltip>
              <template #default="{ row }">
                {{ (row.deviceClassType && deviceTypeNameMap.get(row.deviceClassType)) || row.deviceClassType || '--' }}
              </template>
            </el-table-column>
            <el-table-column prop="commandOn" :label="$t('gatewayManage.nodePage.onCommand')" min-width="110" show-overflow-tooltip>
              <template #default="{ row }"><span class="mono">{{ row.commandOn || '--' }}</span></template>
            </el-table-column>
            <el-table-column prop="commandOff" :label="$t('gatewayManage.nodePage.offCommand')" min-width="110" show-overflow-tooltip>
              <template #default="{ row }"><span class="mono">{{ row.commandOff || '--' }}</span></template>
            </el-table-column>
            <el-table-column prop="commandSet" :label="$t('gatewayManage.nodePage.setCommand')" min-width="110" show-overflow-tooltip>
              <template #default="{ row }"><span class="mono">{{ row.commandSet || '--' }}</span></template>
            </el-table-column>
            <el-table-column :label="$t('common.actions')" width="80" align="center">
              <template #default="{ row }">
                <el-button link type="danger" v-permission="'production:ctrl:delete'" @click="removeDevice(row)">{{ $t('common.delete') }}</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
        <div class="split-right panel">
          <h3 class="section-title">{{ $t('gatewayManage.deviceSendHistory') }}</h3>
          <NodeDeployLogTable :commands="deviceCommands" />
        </div>
      </div>
    </template>

    <div v-else class="empty-hint">
      <el-empty :description="$t('production.nodeConfig.selectNodeFirst')" />
    </div>

    <!-- 可选类型列表（新增传感器/设备的第一步） -->
    <el-dialog v-model="typeDialog.visible" :title="typeDialog.kind === 'SENSOR' ? $t('production.nodeConfig.sensorConfigList') : $t('production.nodeConfig.deviceConfigList')" width="640px">
      <el-table v-if="typeDialog.kind === 'SENSOR'" :data="sensorClassTypes" border max-height="420" :empty-text="$t('common.empty')">
        <el-table-column prop="classType" :label="$t('production.nodeConfig.typeCode')" width="100" align="center">
          <template #default="{ row }"><span class="mono">{{ row.classType }}</span></template>
        </el-table-column>
        <el-table-column prop="classTypeName" :label="$t('production.nodeConfig.typeName')" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">{{ row.classTypeName || '--' }}</template>
        </el-table-column>
        <el-table-column :label="$t('production.nodeConfig.parentClass')" min-width="120" show-overflow-tooltip>
          <template #default="{ row }">{{ sensorClassNameMap.get(row.sensorClass || '') || row.sensorClass || '--' }}</template>
        </el-table-column>
        <el-table-column :label="$t('common.actions')" width="90" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" v-permission="'production:sensor:create'" @click="chooseType(row)">{{ $t('production.nodeConfig.assign') }}</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-table v-else :data="deviceClassTypes" border max-height="420" :empty-text="$t('common.empty')">
        <el-table-column prop="type" :label="$t('production.nodeConfig.typeCode')" width="100" align="center">
          <template #default="{ row }"><span class="mono">{{ row.type }}</span></template>
        </el-table-column>
        <el-table-column prop="typeName" :label="$t('production.nodeConfig.typeName')" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">{{ row.typeName || '--' }}</template>
        </el-table-column>
        <el-table-column :label="$t('production.nodeConfig.parentClass')" min-width="120" show-overflow-tooltip>
          <template #default="{ row }">{{ deviceClassNameMap.get(row.deviceClass || '') || row.deviceClass || '--' }}</template>
        </el-table-column>
        <el-table-column :label="$t('common.actions')" width="90" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" v-permission="'production:ctrl:create'" @click="chooseType(row)">{{ $t('production.nodeConfig.assign') }}</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>

    <!-- 分配信息（通道/名称） -->
    <el-dialog v-model="assignDialog.visible" :title="$t('production.nodeConfig.assignTitle', { type: assignDialog.classTypeName })" width="460px">
      <el-form label-width="110px">
        <el-form-item :label="$t('production.nodeConfig.typeName')">
          <el-input :model-value="`${assignDialog.classTypeName}（${assignDialog.classType}）`" disabled />
        </el-form-item>
        <el-form-item :label="$t('gatewayManage.nodePage.channel')">
          <el-input v-model="assignDialog.channel" style="width: 140px" :placeholder="$t('production.channelPlaceholder')" @input="onAssignChannelInput" />
          <span class="form-tip">{{ $t('production.channelTip') }}</span>
        </el-form-item>
        <el-form-item :label="$t('node.name')">
          <el-input v-model="assignDialog.name" :placeholder="$t('production.nodeConfig.namePlaceholder')" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="assignDialog.visible = false">{{ $t('common.cancel') }}</el-button>
        <el-button type="primary" :loading="assigning" @click="submitAssign">{{ $t('production.nodeConfig.assign') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.prod-page { padding: 20px 24px 32px; }
.page-title { margin: 0 0 20px; font-size: 20px; font-weight: 600; color: #303133; }
.filter-bar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 12px; }
.type-select { width: 150px; }
.code-input { width: 200px; }
.name-input { width: 180px; }
.gateway-input { width: 200px; }
.pager { display: flex; justify-content: flex-end; margin-top: 10px; }
.table-card {
  background: #fff; border: 1px solid #ebeef5; border-radius: 4px; padding: 12px;
  margin-bottom: 12px;
}
.split-card {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 12px;
  margin-bottom: 12px;
}
.panel {
  background: #fff; border: 1px solid #ebeef5; border-radius: 4px; padding: 12px;
  display: flex; flex-direction: column; min-width: 0;
}
.panel :deep(.el-table) { flex: 1; }
.split-right .panel-title,
.split-right .section-title { margin-bottom: 8px; }
.section-title { margin: 0 0 8px; font-size: 15px; font-weight: 600; color: #1f2937; }
.panel-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; margin-bottom: 12px; }
.panel-head .section-title { margin: 0; }
.node-form :deep(.el-form-item) { margin-bottom: 10px; }
.node-form.compact { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); column-gap: 12px; }
.node-form.compact :deep(.el-form-item) { margin-bottom: 8px; }
.actions { display: flex; gap: 8px; justify-content: flex-end; margin-top: 4px; }
.split-left .node-form + .actions { margin-top: auto; }
.mono { font-family: monospace; }
.form-tip { font-size: 12px; color: #909399; line-height: 1.4; margin-left: 8px; }
.empty-hint { padding-top: 60px; }
@media (max-width: 1100px) { .split-card { grid-template-columns: minmax(0, 1fr); } }
</style>
