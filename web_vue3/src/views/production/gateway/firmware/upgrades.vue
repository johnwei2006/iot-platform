<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage, ElMessageBox } from 'element-plus';
import { listProductionOrgs } from '@/api/iot/production';
import type { OrgRecord } from '@/types';
import {
  issueUpgrade,
  listFirmwares,
  listUpgradeGateways,
  type FirmwareRecord,
  type GatewayUpgradeRow,
} from '@/api/iot/firmwareUpgrade';

const { t } = useI18n();
const loading = ref(false);
const rows = ref<GatewayUpgradeRow[]>([]);
const orgs = ref<OrgRecord[]>([]);
const total = ref(0);
const page = ref(1);
const size = ref(20);

const filters = reactive({
  orgName: '',
  version: '',
  gatewayType: '' as number | '',
  status: '',
});

const typeOptions = [1, 2, 3, 4];
const dialog = reactive({ visible: false });
const currentGateway = ref<GatewayUpgradeRow | null>(null);
const firmwareType = ref<number>(1);
const selectedVersion = ref('');
const firmwareOptions = ref<FirmwareRecord[]>([]);
const issuing = ref(false);

const orgNameMap = computed(() => new Map(orgs.value.map((o) => [o.code, o.name])));
const orgCodes = computed(() => {
  const kw = filters.orgName.trim().toLowerCase();
  if (!kw) return [] as string[];
  const matched = orgs.value.filter((o) => (o.name || '').toLowerCase().includes(kw)).map((o) => o.code);
  return matched.length ? matched : ['__none__'];
});

const selectedFirmware = computed(() =>
  firmwareOptions.value.find((f) => f.version === selectedVersion.value) ?? null);

const typeName = (type?: number) => {
  if (!type) return '--';
  const key = `firmware.type_${type}`;
  const translated = t(key);
  return translated === key ? String(type) : translated;
};

function orgName(code?: string) {
  if (!code) return '--';
  return orgNameMap.value.get(code) || code;
}

function formatTime(value?: string) {
  if (!value) return '--';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function indexMethod(index: number) {
  return (page.value - 1) * size.value + index + 1;
}

async function load() {
  loading.value = true;
  try {
    const res = await listUpgradeGateways({
      page: page.value,
      size: size.value,
      orgName: filters.orgName || undefined,
      orgCodes: orgCodes.value,
      version: filters.version || undefined,
      gatewayType: filters.gatewayType === '' ? undefined : filters.gatewayType,
      status: filters.status || undefined,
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
  filters.orgName = '';
  filters.version = '';
  filters.gatewayType = '';
  filters.status = '';
  page.value = 1;
  void load();
}

async function openUpgrade(row: GatewayUpgradeRow) {
  currentGateway.value = row;
  firmwareType.value = row.gatewayType || 1;
  selectedVersion.value = '';
  dialog.visible = true;
  try {
    const res = await listFirmwares({ page: 1, size: 200, firmwareType: firmwareType.value });
    firmwareOptions.value = (res.data?.records ?? []).filter((f) => f.status !== 'DISABLED');
  } catch {
    firmwareOptions.value = [];
  }
}

async function confirmUpgrade() {
  if (!currentGateway.value) return;
  if (!selectedVersion.value) {
    ElMessage.warning(t('firmware.requiredVersion'));
    return;
  }
  try {
    await ElMessageBox.confirm(t('firmware.upgradeConfirmTip'), t('firmware.upgradeDialogTitle'), {
      type: 'warning',
    });
  } catch {
    return;
  }
  issuing.value = true;
  try {
    await issueUpgrade({
      gatewayCode: currentGateway.value.gatewayCode,
      firmwareId: selectedFirmware.value?.id ?? '',
      requestId: crypto.randomUUID(),
    });
    ElMessage.success(t('firmware.upgradeIssued'));
    dialog.visible = false;
    await load();
  } catch (error) {
    ElMessage.error((error as Error).message || t('firmware.loadFailed'));
  } finally {
    issuing.value = false;
  }
}

onMounted(async () => {
  try {
    const res = await listProductionOrgs();
    orgs.value = res.data ?? [];
  } catch {
    orgs.value = [];
  }
  await load();
});
</script>

<template>
  <div class="upgrade-page">
    <div class="toolbar">
      <el-input v-model="filters.orgName" clearable :placeholder="$t('firmware.orgName')" style="width: 180px" />
      <el-input v-model="filters.version" clearable :placeholder="$t('firmware.version')" style="width: 160px" />
      <el-select v-model="filters.gatewayType" clearable :placeholder="$t('firmware.firmwareType')" style="width: 150px">
        <el-option v-for="type in typeOptions" :key="type" :label="typeName(type)" :value="type" />
      </el-select>
      <el-select v-model="filters.status" clearable :placeholder="$t('firmware.gatewayStatusPlaceholder')" style="width: 150px">
        <el-option label="ONLINE" value="ONLINE" />
        <el-option label="OFFLINE" value="OFFLINE" />
      </el-select>
      <el-button type="primary" @click="load">{{ $t('firmware.search') }}</el-button>
      <el-button @click="resetFilters">{{ $t('firmware.reset') }}</el-button>
    </div>

    <el-table :data="rows" border stripe v-loading="loading" size="small">
      <el-table-column type="selection" width="42" />
      <el-table-column type="index" :index="indexMethod" :label="$t('firmware.seq')" width="60" />
      <el-table-column :label="$t('firmware.orgName')" min-width="140">
        <template #default="{ row }">{{ orgName(row.orgCode) }}</template>
      </el-table-column>
      <el-table-column :label="$t('firmware.gatewayCode')" prop="gatewayCode" min-width="140" show-overflow-tooltip />
      <el-table-column :label="$t('firmware.version')" prop="firmwareVersion" min-width="120" show-overflow-tooltip />
      <el-table-column :label="$t('firmware.gatewayType')" min-width="120">
        <template #default="{ row }">{{ typeName(row.gatewayType) }}</template>
      </el-table-column>
      <el-table-column :label="$t('firmware.gatewayStatus')" prop="status" min-width="100" />
      <el-table-column :label="$t('firmware.createdAt')" min-width="150">
        <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column :label="$t('firmware.upgrade')" width="90" fixed="right">
        <template #default="{ row }">
          <el-button v-permission="'production:gateway_firmware:upgrade:issue'" link type="warning" size="small" @click="openUpgrade(row)">
            {{ $t('firmware.upgrade') }}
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

    <el-dialog v-model="dialog.visible" :title="$t('firmware.upgradeDialogTitle')" width="520px">
      <el-form label-width="100px" size="small">
        <el-form-item :label="$t('firmware.firmwareType')" required>
          <el-select v-model="firmwareType" disabled style="width: 100%">
            <el-option v-for="type in typeOptions" :key="type" :label="typeName(type)" :value="type" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('firmware.selectVersion')" required>
          <el-select v-model="selectedVersion" filterable style="width: 100%">
            <el-option v-for="item in firmwareOptions" :key="item.id" :label="item.version" :value="item.version" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('firmware.description')">
          <el-input :model-value="selectedFirmware?.description || ''" readonly type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button size="small" @click="dialog.visible = false">{{ $t('common.cancel') }}</el-button>
        <el-button size="small" type="primary" :loading="issuing" @click="confirmUpgrade">
          {{ $t('firmware.confirmUpgrade') }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.toolbar { display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 12px; }
.pager { display: flex; justify-content: flex-end; margin-top: 12px; }
.empty { padding: 24px; color: #909399; text-align: center; }
:deep(.el-table th.el-table__cell) { background: #f5f7fa; color: #606266; font-weight: 600; }
:deep(.el-table .cell) { font-size: 13px; }
</style>
