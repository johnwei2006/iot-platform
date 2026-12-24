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
  getEquipmentPartClassMembers,
  listEquipmentPartClasses,
  listEquipments,
  listEquipmentTypes,
  nextEquipmentCode,
  updateEquipment,
  type AvailableEquipmentMembers,
  type EquipmentClassEntity,
  type EquipmentDetail,
  type EquipmentEntity,
  type EquipmentPartClassDeviceEntity,
  type EquipmentPartClassEntity,
  type EquipmentPartClassSensorEntity,
  type EquipmentPartDetail,
  type EquipmentPartMemberRequest,
  type EquipmentPartRequest,
  type EquipmentPartSensorEntity,
  type EquipmentSaveRequest,
} from '@/api/iot/equipment';
import { listProductionOrgs } from '@/api/iot/production';
import { listSensorClassType, type SensorClassTypeDict } from '@/api/iot/sensor';
import { listDeviceClassType, type DeviceClassTypeDict } from '@/api/iot/device';
import type { OrgRecord } from '@/types';

interface SensorRuleRow extends EquipmentPartMemberRequest {
  sensorClassType?: string;
  defaultName?: string;
}

interface DeviceRuleRow extends EquipmentPartMemberRequest {
  deviceClassType?: string;
  defaultName?: string;
}

/** 装备部件编辑器：成员行 + 规格与候选上下文（按 partClassCode 加载） */
interface PartEditor {
  id?: string;
  seq: number;
  partClassCode: string;
  partName: string;
  specSensors: EquipmentPartClassSensorEntity[];
  specDevices: EquipmentPartClassDeviceEntity[];
  candidates: AvailableEquipmentMembers;
  sensorRows: SensorRuleRow[];
  deviceRows: DeviceRuleRow[];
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
const form = reactive({ orgCode: '', classCode: '', name: '', uiPageName: '' });
const codePreview = ref('');
const partClasses = ref<EquipmentPartClassEntity[]>([]);
const parts = ref<PartEditor[]>([]);
const activeIndex = ref(-1);

const activePart = computed<PartEditor | null>(() => parts.value[activeIndex.value] ?? null);

function resetForm() {
  Object.assign(form, { orgCode: '', classCode: '', name: '', uiPageName: '' });
  codePreview.value = '';
  partClasses.value = [];
  parts.value = [];
  activeIndex.value = -1;
}

function emptyPart(seq: number): PartEditor {
  return {
    seq,
    partClassCode: '',
    partName: '',
    specSensors: [],
    specDevices: [],
    candidates: { sensors: [], devices: [] },
    sensorRows: [],
    deviceRows: [],
  };
}

/** 规格行（部件类型定义的成员槽位）+ 已有成员合并成可编辑行 */
function buildSensorRows(part: PartEditor, existing: EquipmentPartSensorEntity[] = []): SensorRuleRow[] {
  const spec = part.specSensors;
  const size = Math.max(spec.length, existing.length);
  return Array.from({ length: size }, (_, index) => {
    const rule = spec[index];
    const old = existing[index];
    const source = old?.sensorId
      ? part.candidates.sensors.find((item) => item.id === old.sensorId)
      : undefined;
    return {
      seq: old?.seq ?? rule?.seq ?? index,
      sensorClassType: source?.sensorClassType || rule?.sensorClassType || '',
      defaultName: rule?.sensorDefaultName || '',
      id: old?.id,
      sensorId: old?.sensorId,
      sensorCode: old?.sensorCode,
      name: old?.sensorName || rule?.sensorDefaultName || '',
    };
  });
}

function buildDeviceRows(
  part: PartEditor,
  existing: Array<EquipmentPartDetail['devices'][number]> = [],
): DeviceRuleRow[] {
  const spec = part.specDevices;
  const size = Math.max(spec.length, existing.length);
  return Array.from({ length: size }, (_, index) => {
    const rule = spec[index];
    const old = existing[index];
    const source = old?.deviceId
      ? part.candidates.devices.find((item) => item.id === old.deviceId)
      : undefined;
    return {
      seq: old?.seq ?? rule?.seq ?? index,
      deviceClassType: source?.deviceClassType || rule?.deviceClassType || '',
      defaultName: rule?.deviceDefaultName || '',
      id: old?.id,
      deviceId: old?.deviceId,
      deviceCode: old?.deviceCode,
      name: old?.deviceName || rule?.deviceDefaultName || '',
    };
  });
}

/** 加载部件的规格与候选成员，并重建成员行 */
async function loadPartContext(part: PartEditor, existing?: EquipmentPartDetail) {
  if (!form.classCode || !part.partClassCode) return;
  const [membersRes, availableRes] = await Promise.all([
    getEquipmentPartClassMembers(form.classCode, part.partClassCode),
    availableEquipmentMembers(form.classCode, part.partClassCode),
  ]);
  part.specSensors = membersRes.data?.sensors ?? [];
  part.specDevices = membersRes.data?.devices ?? [];
  part.candidates = {
    sensors: availableRes.data?.sensors ?? [],
    devices: availableRes.data?.devices ?? [],
  };
  part.sensorRows = buildSensorRows(part, existing?.sensors ?? []);
  part.deviceRows = buildDeviceRows(part, existing?.devices ?? []);
}

async function onClassChange() {
  partClasses.value = [];
  parts.value = [];
  activeIndex.value = -1;
  if (!form.classCode) return;
  const partClassRes = await listEquipmentPartClasses(form.classCode);
  partClasses.value = partClassRes.data ?? [];
  if (dialog.mode === 'create') {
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
    const partClassRes = await listEquipmentPartClasses(form.classCode);
    partClasses.value = partClassRes.data ?? [];
    const partDetails = detail.parts ?? [];
    parts.value = partDetails.map((part, index) => ({
      ...emptyPart(part.part.seq ?? index + 1),
      id: part.part.id,
      partClassCode: part.part.partClassCode,
      partName: part.part.partName || '',
    }));
    activeIndex.value = parts.value.length ? 0 : -1;
    await Promise.all(parts.value.map((part, index) => loadPartContext(part, partDetails[index])));
  } catch (error) {
    ElMessage.error((error as Error).message || t('equipment.loadFailed'));
  }
}

function onRowCurrentChange(row: PartEditor | null) {
  if (!row) return;
  const index = parts.value.indexOf(row);
  if (index >= 0) activeIndex.value = index;
}

function addPart() {
  const nextSeq = parts.value.reduce((max, item) => Math.max(max, item.seq || 0), 0) + 1;
  parts.value.push(emptyPart(nextSeq));
  activeIndex.value = parts.value.length - 1;
}

function removePart(index: number) {
  parts.value.splice(index, 1);
  activeIndex.value = Math.min(activeIndex.value, parts.value.length - 1);
}

async function onPartClassChange(part: PartEditor, value: string | number | undefined) {
  part.partClassCode = value ? String(value) : '';
  part.sensorRows = [];
  part.deviceRows = [];
  await loadPartContext(part);
}

function partClassLabel(item: EquipmentPartClassEntity) {
  return item.partDefaultName ? `${item.partClassCode}（${item.partDefaultName}）` : item.partClassCode;
}

function boundSensorCount(part: PartEditor) {
  return part.sensorRows.filter((item) => !!item.sensorId).length;
}

function boundDeviceCount(part: PartEditor) {
  return part.deviceRows.filter((item) => !!item.deviceId).length;
}

function sensorsForRow(row: SensorRuleRow) {
  if (!activePart.value) return [];
  if (!row.sensorClassType) return activePart.value.candidates.sensors;
  return activePart.value.candidates.sensors
    .filter((item) => item.sensorClassType === row.sensorClassType);
}

function devicesForRow(row: DeviceRuleRow) {
  if (!activePart.value) return [];
  if (!row.deviceClassType) return activePart.value.candidates.devices;
  return activePart.value.candidates.devices
    .filter((item) => item.deviceClassType === row.deviceClassType);
}

function onSensorPick(row: SensorRuleRow, value: string | number | undefined) {
  const id = value ? String(value) : '';
  row.sensorId = id;
  if (!id) {
    row.sensorCode = '';
    return;
  }
  const source = activePart.value?.candidates.sensors.find((item) => item.id === id);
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
  const source = activePart.value?.candidates.devices.find((item) => item.id === id);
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
  if (parts.value.length && parts.value.some((part) => !part.partClassCode)) {
    ElMessage.warning(t('equipment.partTypeRequired'));
    return;
  }
  try {
    const partRequests: EquipmentPartRequest[] = parts.value
      .filter((part) => !!part.partClassCode)
      .map((part) => ({
        id: part.id,
        partClassCode: part.partClassCode,
        seq: part.seq,
        partName: part.partName,
        sensors: part.sensorRows
          .filter((item) => !!item.sensorId)
          .map((item) => ({
            id: item.id, sensorId: item.sensorId, sensorCode: item.sensorCode,
            seq: item.seq, name: item.name,
          })),
        devices: part.deviceRows
          .filter((item) => !!item.deviceId)
          .map((item) => ({
            id: item.id, deviceId: item.deviceId, deviceCode: item.deviceCode,
            seq: item.seq, name: item.name,
          })),
      }));
    const payload: EquipmentSaveRequest = {
      orgCode: form.orgCode,
      classCode: form.classCode,
      name: form.name.trim(),
      uiPageName: form.uiPageName,
      parts: partRequests,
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
        <el-table-column :label="$t('equipment.partCount')" width="110" align="center">
          <template #default="{ row }">{{ row.partCount ?? 0 }}</template>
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

        <el-form-item v-if="!form.classCode" :label="$t('equipment.parts')">
          <div class="form-tip">{{ $t('equipment.selectTypeFirst') }}</div>
        </el-form-item>
        <template v-else>
          <el-form-item :label="$t('equipment.parts')">
            <div class="part-list">
              <el-table :data="parts" border size="small" class="part-table" highlight-current-row
                :empty-text="$t('equipment.noParts')" @current-change="onRowCurrentChange">
                <el-table-column :label="$t('equipment.seq')" width="76" align="center">
                  <template #default="{ row }">
                    <el-input v-model.number="row.seq" type="number" class="seq-input" />
                  </template>
                </el-table-column>
                <el-table-column :label="$t('equipment.partType')" min-width="220">
                  <template #default="{ row }">
                    <el-select v-model="row.partClassCode" filterable style="width: 100%"
                      :placeholder="$t('equipment.partType')" @change="onPartClassChange(row, $event)">
                      <el-option v-for="item in partClasses" :key="item.partClassCode"
                        :label="partClassLabel(item)" :value="item.partClassCode" />
                    </el-select>
                  </template>
                </el-table-column>
                <el-table-column :label="$t('equipment.partName')" min-width="150">
                  <template #default="{ row }">
                    <el-input v-model="row.partName" :placeholder="$t('equipment.partName')" />
                  </template>
                </el-table-column>
                <el-table-column :label="$t('equipment.sensorMembers')" width="110" align="center">
                  <template #default="{ row }">{{ boundSensorCount(row) }}</template>
                </el-table-column>
                <el-table-column :label="$t('equipment.deviceMembers')" width="120" align="center">
                  <template #default="{ row }">{{ boundDeviceCount(row) }}</template>
                </el-table-column>
                <el-table-column :label="$t('common.actions')" width="80" align="center">
                  <template #default="{ $index }">
                    <el-button link type="danger" @click="removePart($index)">{{ $t('common.delete') }}</el-button>
                  </template>
                </el-table-column>
              </el-table>
              <el-button type="primary" plain class="add-part-btn" @click="addPart">
                {{ $t('equipment.addPart') }}
              </el-button>
            </div>
          </el-form-item>

          <template v-if="activePart">
            <el-form-item :label="$t('equipment.sensorMembers')">
              <div class="member-list">
                <el-table :data="activePart.sensorRows" border size="small" class="member-table"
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
                <el-table :data="activePart.deviceRows" border size="small" class="member-table"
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
.part-list { width: 100%; }
.part-table { width: 100%; }
.add-part-btn { margin-top: 8px; }
.member-list { width: 100%; }
.member-table { width: 100%; }
.seq-input { width: 64px; }
:deep(.el-table th.el-table__cell) { background: #f5f7fa; color: #606266; font-weight: 600; }
:deep(.el-table .cell) { font-size: 13px; }
</style>
