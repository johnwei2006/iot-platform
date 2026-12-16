<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Search } from '@element-plus/icons-vue';
import {
  availableEquipmentMembers,
  createEquipment,
  deleteEquipment,
  getEquipment,
  getEquipmentTypeMembers,
  listEquipments,
  listEquipmentTypes,
  nextEquipmentCode,
  updateEquipment,
  type AvailableEquipmentMembers,
  type EquipmentClassDeviceEntity,
  type EquipmentClassEntity,
  type EquipmentClassSensorEntity,
  type EquipmentDetail,
  type EquipmentEntity,
  type EquipmentMemberRequest,
  type EquipmentSaveRequest,
} from '@/api/iot/equipment';
import { listProductionOrgs } from '@/api/iot/production';
import { listSensorClassType, type SensorClassTypeDict } from '@/api/iot/sensor';
import { listDeviceClassType, type DeviceClassTypeDict } from '@/api/iot/device';
import type { OrgRecord } from '@/types';

interface SensorRuleRow extends EquipmentMemberRequest {
  sensorClassType?: string;
  defaultName?: string;
}

interface DeviceRuleRow extends EquipmentMemberRequest {
  deviceClassType?: string;
  defaultName?: string;
}

const { t } = useI18n();
const loading = ref(false);
const classes = ref<EquipmentClassEntity[]>([]);
const rows = ref<EquipmentEntity[]>([]);
const orgs = ref<OrgRecord[]>([]);
const sensorTypeDicts = ref<SensorClassTypeDict[]>([]);
const deviceTypeDicts = ref<DeviceClassTypeDict[]>([]);
const keyword = ref('');
const classFilter = ref('');

const classMap = computed(() => new Map(classes.value.map((item) => [item.code, item.defaultName || item.code])));
const orgMap = computed(() => new Map(orgs.value.map((item) => [item.code, item.name])));

function sensorTypeName(code?: string) {
  if (!code) return '--';
  return sensorTypeDicts.value.find((item) => item.classType === code)?.classTypeName || code;
}

function deviceTypeName(code?: string) {
  if (!code) return '--';
  return deviceTypeDicts.value.find((item) => item.type === code)?.typeName || code;
}

const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase();
  return rows.value.filter((row) => {
    const matchesKeyword = !kw || [row.code, row.name, row.uiPageName]
      .some((value) => (value || '').toLowerCase().includes(kw));
    return matchesKeyword && (!classFilter.value || row.classCode === classFilter.value);
  });
});

function className(code?: string) {
  return (code && classMap.value.get(code)) || code || '--';
}

function orgName(code?: string) {
  return (code && orgMap.value.get(code)) || code || '--';
}

async function load() {
  loading.value = true;
  try {
    const [classRes, equipmentRes, orgRes, sensorTypeRes, deviceTypeRes] = await Promise.all([
      listEquipmentTypes(), listEquipments(), listProductionOrgs(),
      listSensorClassType(), listDeviceClassType(),
    ]);
    classes.value = classRes.data ?? [];
    rows.value = equipmentRes.data ?? [];
    orgs.value = orgRes.data ?? [];
    sensorTypeDicts.value = sensorTypeRes.data ?? [];
    deviceTypeDicts.value = deviceTypeRes.data ?? [];
  } catch (error) {
    ElMessage.error((error as Error).message || t('equipment.loadFailed'));
  } finally {
    loading.value = false;
  }
}

const dialog = reactive({ visible: false, mode: 'create' as 'create' | 'edit', id: '' });
const form = reactive<EquipmentSaveRequest>({
  orgCode: '', classCode: '', name: '', uiPageName: '', sensors: [], devices: [],
});
const codePreview = ref('');
const candidates = reactive<AvailableEquipmentMembers>({ sensors: [], devices: [] });
const typeSensors = ref<EquipmentClassSensorEntity[]>([]);
const typeDevices = ref<EquipmentClassDeviceEntity[]>([]);
const sensorRows = ref<SensorRuleRow[]>([]);
const deviceRows = ref<DeviceRuleRow[]>([]);

function resetForm() {
  Object.assign(form, {
    orgCode: '', classCode: '', name: '', uiPageName: '', sensors: [], devices: [],
  });
  sensorRows.value = [];
  deviceRows.value = [];
  typeSensors.value = [];
  typeDevices.value = [];
  candidates.sensors = [];
  candidates.devices = [];
  codePreview.value = '';
}

async function loadClassContext(classCode: string) {
  if (!classCode) {
    typeSensors.value = [];
    typeDevices.value = [];
    candidates.sensors = [];
    candidates.devices = [];
    return;
  }
  const [rulesRes, membersRes] = await Promise.all([
    getEquipmentTypeMembers(classCode), availableEquipmentMembers(classCode),
  ]);
  typeSensors.value = rulesRes.data?.sensors ?? [];
  typeDevices.value = rulesRes.data?.devices ?? [];
  candidates.sensors = membersRes.data?.sensors ?? [];
  candidates.devices = membersRes.data?.devices ?? [];
}

function buildSensorRows(existing: EquipmentMemberRequest[] = []): SensorRuleRow[] {
  const size = Math.max(typeSensors.value.length, existing.length);
  return Array.from({ length: size }, (_, index) => {
    const rule = typeSensors.value[index];
    const old = existing[index];
    return {
      seq: old?.seq ?? rule?.seq ?? index,
      sensorClassType: rule?.sensorClassType || '',
      defaultName: rule?.defaultName || '',
      id: old?.id,
      sensorId: old?.sensorId,
      sensorCode: old?.sensorCode,
      name: old?.name || rule?.defaultName || '',
    };
  });
}

function buildDeviceRows(existing: EquipmentMemberRequest[] = []): DeviceRuleRow[] {
  const size = Math.max(typeDevices.value.length, existing.length);
  return Array.from({ length: size }, (_, index) => {
    const rule = typeDevices.value[index];
    const old = existing[index];
    return {
      seq: old?.seq ?? rule?.seq ?? index,
      deviceClassType: rule?.deviceClassType || '',
      defaultName: rule?.defaultName || '',
      id: old?.id,
      deviceId: old?.deviceId,
      deviceCode: old?.deviceCode,
      name: old?.name || rule?.defaultName || '',
    };
  });
}

async function onClassChange() {
  await loadClassContext(form.classCode);
  sensorRows.value = buildSensorRows();
  deviceRows.value = buildDeviceRows();
  if (dialog.mode === 'create' && form.classCode) {
    const selectedType = classes.value.find((item) => item.code === form.classCode);
    form.uiPageName = selectedType?.uiPageName || '';
    const codeRes = await nextEquipmentCode(form.classCode);
    codePreview.value = codeRes.data ?? '';
  }
}

function openCreate() {
  resetForm();
  dialog.mode = 'create';
  dialog.id = '';
  dialog.visible = true;
}

async function openEdit(row: EquipmentEntity) {
  try {
    const res = await getEquipment(row.id!);
    const detail: EquipmentDetail | undefined = res.data;
    if (!detail) return;
    resetForm();
    Object.assign(form, {
      orgCode: detail.equipment.orgCode || '',
      classCode: detail.equipment.classCode,
      name: detail.equipment.name || '',
      uiPageName: detail.equipment.uiPageName || '',
    });
    codePreview.value = detail.equipment.code || '';
    dialog.mode = 'edit';
    dialog.id = detail.equipment.id || '';
    dialog.visible = true;
    await loadClassContext(form.classCode);
    sensorRows.value = buildSensorRows(detail.sensors ?? []);
    deviceRows.value = buildDeviceRows(detail.devices ?? []);
  } catch (error) {
    ElMessage.error((error as Error).message || t('equipment.loadFailed'));
  }
}

function sensorsForRow(row: SensorRuleRow) {
  if (!row.sensorClassType) return candidates.sensors;
  return candidates.sensors.filter((item) => item.sensorClassType === row.sensorClassType);
}

function devicesForRow(row: DeviceRuleRow) {
  if (!row.deviceClassType) return candidates.devices;
  return candidates.devices.filter((item) => item.deviceClassType === row.deviceClassType);
}

function onSensorPick(row: SensorRuleRow, value: string | number | undefined) {
  const id = value ? String(value) : '';
  row.sensorId = id;
  if (!id) {
    row.sensorCode = '';
    return;
  }
  const source = candidates.sensors.find((item) => item.id === id);
  row.sensorCode = source?.sensorCode || '';
  if (!row.name) row.name = source?.sensorName || row.defaultName || '';
}

function onDevicePick(row: DeviceRuleRow, value: string | number | undefined) {
  const id = value ? String(value) : '';
  row.deviceId = id;
  if (!id) {
    row.deviceCode = '';
    return;
  }
  const source = candidates.devices.find((item) => item.id === id);
  row.deviceCode = source?.deviceCode || '';
  if (!row.name) row.name = source?.deviceName || row.defaultName || '';
}

function clearSensor(row: SensorRuleRow) {
  row.sensorId = '';
  row.sensorCode = '';
  row.name = row.defaultName || '';
}

function clearDevice(row: DeviceRuleRow) {
  row.deviceId = '';
  row.deviceCode = '';
  row.name = row.defaultName || '';
}

async function submit() {
  if (!form.classCode) {
    ElMessage.warning(t('equipment.typeRequired'));
    return;
  }
  if (!form.name || !form.name.trim()) {
    ElMessage.warning(t('equipment.nameRequired'));
    return;
  }
  try {
    const payload: EquipmentSaveRequest = {
      orgCode: form.orgCode,
      classCode: form.classCode,
      name: form.name.trim(),
      uiPageName: form.uiPageName,
      sensors: sensorRows.value
        .filter((item) => !!item.sensorId)
        .map((item) => ({
          id: item.id, sensorId: item.sensorId, sensorCode: item.sensorCode,
          seq: item.seq, name: item.name,
        })),
      devices: deviceRows.value
        .filter((item) => !!item.deviceId)
        .map((item) => ({
          id: item.id, deviceId: item.deviceId, deviceCode: item.deviceCode,
          seq: item.seq, name: item.name,
        })),
    };
    if (dialog.mode === 'create') {
      await createEquipment(payload);
    } else {
      await updateEquipment(dialog.id, payload);
    }
    ElMessage.success(t('equipment.saved'));
    dialog.visible = false;
    await load();
  } catch (error) {
    ElMessage.error((error as Error).message || t('equipment.saveFailed'));
  }
}

async function remove(row: EquipmentEntity) {
  try {
    await ElMessageBox.confirm(t('equipment.deleteConfirm', { code: row.code || '' }), t('common.deleteTitle'), { type: 'warning' });
  } catch {
    return;
  }
  try {
    await deleteEquipment(row.id!);
    ElMessage.success(t('equipment.deleted'));
    await load();
  } catch (error) {
    ElMessage.error((error as Error).message || t('equipment.saveFailed'));
  }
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
      <el-button type="primary" v-permission="'production:equipment:create'" @click="openCreate">
        {{ $t('equipment.create') }}
      </el-button>
    </div>

    <div class="table-card" v-loading="loading">
      <el-table :data="filtered" border style="width: 100%" :empty-text="$t('equipment.empty')">
        <el-table-column type="index" width="64" align="center" />
        <el-table-column prop="code" :label="$t('equipment.code')" width="170">
          <template #default="{ row }"><span class="mono">{{ row.code }}</span></template>
        </el-table-column>
        <el-table-column prop="name" :label="$t('equipment.name')" min-width="150" show-overflow-tooltip />
        <el-table-column :label="$t('equipment.className')" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ className(row.classCode) }}</template>
        </el-table-column>
        <el-table-column :label="$t('equipment.sensorCount')" width="110" align="center">
          <template #default="{ row }">{{ row.sensorCount ?? 0 }}</template>
        </el-table-column>
        <el-table-column :label="$t('equipment.deviceCount')" width="120" align="center">
          <template #default="{ row }">{{ row.deviceCount ?? 0 }}</template>
        </el-table-column>
        <el-table-column :label="$t('equipment.org')" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ orgName(row.orgCode) }}</template>
        </el-table-column>
        <el-table-column prop="uiPageName" :label="$t('equipment.pageName')" min-width="150" show-overflow-tooltip />
        <el-table-column prop="createTime" :label="$t('production.createDate')" min-width="170">
          <template #default="{ row }">{{ row.createTime ? row.createTime.replace('T', ' ').slice(0, 19) : '--' }}</template>
        </el-table-column>
        <el-table-column :label="$t('common.actions')" width="150" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" v-permission="'production:equipment:edit'" @click="openEdit(row)">
              {{ $t('common.edit') }}
            </el-button>
            <el-button link type="danger" v-permission="'production:equipment:delete'" @click="remove(row)">
              {{ $t('common.delete') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog v-model="dialog.visible"
      :title="dialog.mode === 'create' ? $t('equipment.create') : $t('equipment.edit')" width="1080px">
      <el-form label-width="110px">
        <el-form-item :label="$t('equipment.className')">
          <el-select v-model="form.classCode" filterable style="width: 100%" :disabled="dialog.mode === 'edit'"
            :placeholder="$t('equipment.selectTypeFirst')" @change="onClassChange">
            <el-option v-for="item in classes" :key="item.code"
              :label="item.defaultName ? `${item.code}（${item.defaultName}）` : item.code" :value="item.code" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('equipment.org')">
          <el-select v-model="form.orgCode" clearable filterable style="width: 100%" :placeholder="$t('equipment.org')">
            <el-option v-for="item in orgs" :key="item.code" :label="item.name" :value="item.code" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('equipment.code')">
          <el-input :model-value="codePreview" disabled />
          <div class="form-tip">{{ $t('equipment.autoCodeTip') }}</div>
        </el-form-item>
        <el-form-item :label="$t('equipment.name')">
          <el-input v-model="form.name" />
        </el-form-item>
        <el-form-item :label="$t('equipment.pageName')">
          <el-input v-model="form.uiPageName" />
        </el-form-item>

        <el-form-item v-if="!form.classCode" :label="$t('equipment.members')">
          <div class="form-tip">{{ $t('equipment.selectTypeFirst') }}</div>
        </el-form-item>
        <template v-else>
          <el-form-item :label="$t('equipment.sensorMembers')">
            <div class="member-list">
              <el-table :data="sensorRows" border size="small" class="member-table"
                :empty-text="$t('equipment.noMembers')">
                <el-table-column :label="$t('equipment.seq')" width="76" align="center">
                  <template #default="{ row }">
                    <el-input v-model.number="row.seq" type="number" class="seq-input" />
                  </template>
                </el-table-column>
                <el-table-column :label="$t('equipment.sensorTypeName')" width="160" show-overflow-tooltip>
                  <template #default="{ row }">{{ sensorTypeName(row.sensorClassType) }}</template>
                </el-table-column>
                <el-table-column :label="$t('equipment.memberName')" min-width="160">
                  <template #default="{ row }">
                    <el-input v-model="row.name" :placeholder="$t('equipment.memberName')" />
                  </template>
                </el-table-column>
                <el-table-column :label="$t('equipment.available')" min-width="300">
                  <template #default="{ row }">
                    <el-select :model-value="row.sensorId" filterable clearable style="width: 100%"
                      :placeholder="$t('equipment.available')" @change="onSensorPick(row, $event)">
                      <el-option v-for="item in sensorsForRow(row)" :key="item.id"
                        :label="`${item.sensorCode}（${item.sensorName || item.sensorCode}）`" :value="item.id" />
                    </el-select>
                  </template>
                </el-table-column>
                <el-table-column :label="$t('common.actions')" width="80" align="center">
                  <template #default="{ row }">
                    <el-button link type="danger" @click="clearSensor(row)">{{ $t('common.delete') }}</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </el-form-item>

          <el-form-item :label="$t('equipment.deviceMembers')">
            <div class="member-list">
              <el-table :data="deviceRows" border size="small" class="member-table"
                :empty-text="$t('equipment.noMembers')">
                <el-table-column :label="$t('equipment.seq')" width="76" align="center">
                  <template #default="{ row }">
                    <el-input v-model.number="row.seq" type="number" class="seq-input" />
                  </template>
                </el-table-column>
                <el-table-column :label="$t('equipment.deviceTypeName')" width="160" show-overflow-tooltip>
                  <template #default="{ row }">{{ deviceTypeName(row.deviceClassType) }}</template>
                </el-table-column>
                <el-table-column :label="$t('equipment.memberName')" min-width="160">
                  <template #default="{ row }">
                    <el-input v-model="row.name" :placeholder="$t('equipment.memberName')" />
                  </template>
                </el-table-column>
                <el-table-column :label="$t('equipment.available')" min-width="300">
                  <template #default="{ row }">
                    <el-select :model-value="row.deviceId" filterable clearable style="width: 100%"
                      :placeholder="$t('equipment.available')" @change="onDevicePick(row, $event)">
                      <el-option v-for="item in devicesForRow(row)" :key="item.id"
                        :label="`${item.deviceCode}（${item.deviceName || item.deviceCode}）`" :value="item.id" />
                    </el-select>
                  </template>
                </el-table-column>
                <el-table-column :label="$t('common.actions')" width="80" align="center">
                  <template #default="{ row }">
                    <el-button link type="danger" @click="clearDevice(row)">{{ $t('common.delete') }}</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </el-form-item>
        </template>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">{{ $t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submit">{{ $t('common.save') }}</el-button>
      </template>
    </el-dialog>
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
.form-tip { color: #909399; font-size: 12px; margin-top: 4px; }
.member-list { width: 100%; }
.member-table { width: 100%; }
.seq-input { width: 64px; }
:deep(.el-table th.el-table__cell) { background: #f5f7fa; color: #606266; font-weight: 600; }
:deep(.el-table .cell) { font-size: 13px; }
</style>
