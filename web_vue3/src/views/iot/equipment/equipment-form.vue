<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import {
  availableEquipmentMembers,
  getEquipment,
  getEquipmentPartClassMembers,
  listEquipmentPartClasses,
  listEquipmentTypes,
  updateEquipment,
  type AvailableEquipmentMembers,
  type EquipmentClassEntity,
  type EquipmentPartClassDeviceEntity,
  type EquipmentPartClassEntity,
  type EquipmentPartClassSensorEntity,
  type EquipmentPartDetail,
  type EquipmentPartMemberRequest,
  type EquipmentPartRequest,
  type EquipmentPartSensorEntity,
  type EquipmentSaveRequest,
} from '@/api/iot/equipment';
import { listSensorClassType, type SensorClassTypeDict } from '@/api/iot/sensor';
import { listDeviceClassType, type DeviceClassTypeDict } from '@/api/iot/device';
import MapPicker from '@/components/MapPicker.vue';
import type { LocationValue } from '@/utils/map';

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
const route = useRoute();
const router = useRouter();
const id = String(route.params.id || '');
const editable = computed(() => route.query.mode === 'edit');

const loading = ref(false);
const saving = ref(false);
const classes = ref<EquipmentClassEntity[]>([]);
const partClasses = ref<EquipmentPartClassEntity[]>([]);
const sensorTypeDicts = ref<SensorClassTypeDict[]>([]);
const deviceTypeDicts = ref<DeviceClassTypeDict[]>([]);
const form = reactive({
  classCode: '', code: '', name: '', uiPageName: '',
  longitude: '', latitude: '', address: '',
});
const orgCode = ref('');
const parts = ref<PartEditor[]>([]);
const activeIndex = ref(-1);

const activePart = computed<PartEditor | null>(() => parts.value[activeIndex.value] ?? null);

/** 地图选点组件与表单经纬度双向绑定 */
const location = computed<LocationValue>({
  get: () => ({ longitude: form.longitude ?? '', latitude: form.latitude ?? '' }),
  set: (value) => {
    form.longitude = value.longitude;
    form.latitude = value.latitude;
  },
});

const classMap = computed(() => new Map(classes.value.map((item) => [item.code, item.defaultName || item.code])));

function className(code?: string) {
  return (code && classMap.value.get(code)) || code || '--';
}

function sensorTypeName(code?: string) {
  if (!code) return '--';
  return sensorTypeDicts.value.find((item) => item.classType === code)?.classTypeName || code;
}

function deviceTypeName(code?: string) {
  if (!code) return '--';
  return deviceTypeDicts.value.find((item) => item.type === code)?.typeName || code;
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

/** 规格行（部件类型定义的成员槽位）+ 已有成员合并成行；只读视图仅展示已有成员 */
function buildSensorRows(part: PartEditor, existing: EquipmentPartSensorEntity[] = []): SensorRuleRow[] {
  const spec = editable.value ? part.specSensors : [];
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

function buildDeviceRows(part: PartEditor, existing: EquipmentPartDetail['devices'] = []): DeviceRuleRow[] {
  const spec = editable.value ? part.specDevices : [];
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

async function load() {
  loading.value = true;
  try {
    const [detailRes, classRes, sensorTypeRes, deviceTypeRes] = await Promise.all([
      getEquipment(id), listEquipmentTypes(), listSensorClassType(), listDeviceClassType(),
    ]);
    const detail = detailRes.data;
    if (!detail) return;
    classes.value = classRes.data ?? [];
    sensorTypeDicts.value = sensorTypeRes.data ?? [];
    deviceTypeDicts.value = deviceTypeRes.data ?? [];
    orgCode.value = detail.equipment.orgCode || '';
    Object.assign(form, {
      classCode: detail.equipment.classCode,
      code: detail.equipment.code || '',
      name: detail.equipment.name || '',
      uiPageName: detail.equipment.uiPageName || '',
      longitude: detail.equipment.longitude ?? '',
      latitude: detail.equipment.latitude ?? '',
      address: detail.equipment.address ?? '',
    });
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
  } finally {
    loading.value = false;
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
  const pickId = value ? String(value) : '';
  row.sensorId = pickId;
  if (!pickId) {
    row.sensorCode = '';
    return;
  }
  const source = activePart.value?.candidates.sensors.find((item) => item.id === pickId);
  row.sensorCode = source?.sensorCode || '';
  if (!row.name) row.name = source?.sensorName || row.defaultName || '';
}

function onDevicePick(row: DeviceRuleRow, value: string | number | undefined) {
  const pickId = value ? String(value) : '';
  row.deviceId = pickId;
  if (!pickId) {
    row.deviceCode = '';
    return;
  }
  const source = activePart.value?.candidates.devices.find((item) => item.id === pickId);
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

/** 地图选点/手输经纬度反算地址：每次位置变化都同步更新地址（支持随后手动修改）。 */
function onAddressResolved(address: string) {
  if (!editable.value) return;
  form.address = address;
}

async function submit() {
  if (!editable.value) return;
  if (!form.code || !form.code.trim()) {
    ElMessage.warning(t('equipment.eqCodeRequired'));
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
  saving.value = true;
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
      orgCode: orgCode.value,
      classCode: form.classCode,
      code: form.code.trim(),
      name: form.name.trim(),
      uiPageName: form.uiPageName,
      longitude: form.longitude ?? '',
      latitude: form.latitude ?? '',
      address: form.address ?? '',
      parts: partRequests,
    };
    await updateEquipment(id, payload);
    ElMessage.success(t('equipment.saved'));
    void router.back();
  } catch (error) {
    ElMessage.error((error as Error).message || t('equipment.saveFailed'));
  } finally {
    saving.value = false;
  }
}

onMounted(load);
</script>

<template>
  <div class="prod-page" v-loading="loading">
    <div class="page-head">
      <h2 class="page-title">{{ editable ? $t('equipment.edit') : $t('common.detail') }}</h2>
      <el-button @click="router.back()">{{ $t('common.cancel') }}</el-button>
    </div>

    <div class="form-card">
      <el-form label-width="110px">
        <el-form-item :label="$t('equipment.className')">
          <el-input :model-value="className(form.classCode)" disabled />
        </el-form-item>
        <el-form-item :label="$t('equipment.code')">
          <el-input v-model="form.code" :disabled="!editable" />
        </el-form-item>
        <el-form-item :label="$t('equipment.name')">
          <el-input v-model="form.name" :disabled="!editable" />
        </el-form-item>
        <el-form-item :label="$t('equipment.pageName')">
          <el-input v-model="form.uiPageName" disabled />
        </el-form-item>
        <el-form-item :label="$t('equipment.location')">
          <MapPicker v-model="location" :emit-address="editable" @address-resolved="onAddressResolved" />
        </el-form-item>
        <el-form-item :label="$t('equipment.address')">
          <el-input v-model="form.address" :disabled="!editable" :placeholder="$t('equipment.addressTip')" />
        </el-form-item>

        <el-form-item :label="$t('equipment.parts')">
          <div class="part-list">
            <el-table :data="parts" border size="small" class="part-table" highlight-current-row
              :empty-text="$t('equipment.noParts')" @current-change="onRowCurrentChange">
              <el-table-column :label="$t('equipment.seq')" width="76" align="center">
                <template #default="{ row }">
                  <el-input v-model.number="row.seq" type="number" class="seq-input" :disabled="!editable" />
                </template>
              </el-table-column>
              <el-table-column :label="$t('equipment.partType')" min-width="220">
                <template #default="{ row }">
                  <el-select v-model="row.partClassCode" filterable style="width: 100%" :disabled="!editable"
                    :placeholder="$t('equipment.partType')" @change="onPartClassChange(row, $event)">
                    <el-option v-for="item in partClasses" :key="item.partClassCode"
                      :label="partClassLabel(item)" :value="item.partClassCode" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column :label="$t('equipment.partName')" min-width="150">
                <template #default="{ row }">
                  <el-input v-model="row.partName" :placeholder="$t('equipment.partName')" :disabled="!editable" />
                </template>
              </el-table-column>
              <el-table-column :label="$t('equipment.sensorMembers')" width="110" align="center">
                <template #default="{ row }">{{ boundSensorCount(row) }}</template>
              </el-table-column>
              <el-table-column :label="$t('equipment.deviceMembers')" width="120" align="center">
                <template #default="{ row }">{{ boundDeviceCount(row) }}</template>
              </el-table-column>
              <el-table-column v-if="editable" :label="$t('common.actions')" width="80" align="center">
                <template #default="{ $index }">
                  <el-button link type="danger" @click="removePart($index)">{{ $t('common.delete') }}</el-button>
                </template>
              </el-table-column>
            </el-table>
            <el-button v-if="editable" type="primary" plain class="add-part-btn" @click="addPart">
              {{ $t('equipment.addPart') }}
            </el-button>
          </div>
        </el-form-item>

        <template v-if="activePart">
          <el-form-item :label="$t('equipment.sensorMembers')">
            <el-table :data="activePart.sensorRows" border size="small" class="member-table"
              :empty-text="$t('equipment.noMembers')">
              <el-table-column :label="$t('equipment.seq')" prop="seq" width="76" align="center" />
              <el-table-column :label="$t('equipment.sensorTypeName')" width="160" show-overflow-tooltip>
                <template #default="{ row }">{{ sensorTypeName(row.sensorClassType) }}</template>
              </el-table-column>
              <el-table-column :label="$t('equipment.sensorCode')" min-width="170" show-overflow-tooltip>
                <template #default="{ row }"><span class="mono">{{ row.sensorCode || '--' }}</span></template>
              </el-table-column>
              <el-table-column :label="$t('equipment.memberName')" min-width="160">
                <template #default="{ row }">
                  <el-input v-model="row.name" :placeholder="$t('equipment.memberName')" :disabled="!editable" />
                </template>
              </el-table-column>
              <el-table-column v-if="editable" :label="$t('equipment.available')" min-width="300">
                <template #default="{ row }">
                  <el-select :model-value="row.sensorId" filterable clearable style="width: 100%"
                    :placeholder="$t('equipment.available')" @change="onSensorPick(row, $event)">
                    <el-option v-for="item in sensorsForRow(row)" :key="item.id"
                      :label="`${item.sensorCode}（${item.sensorName || item.sensorCode}）`" :value="item.id" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column v-if="editable" :label="$t('common.actions')" width="80" align="center">
                <template #default="{ row }">
                  <el-button link type="danger" @click="clearSensor(row)">{{ $t('common.delete') }}</el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-form-item>

          <el-form-item :label="$t('equipment.deviceMembers')">
            <el-table :data="activePart.deviceRows" border size="small" class="member-table"
              :empty-text="$t('equipment.noMembers')">
              <el-table-column :label="$t('equipment.seq')" prop="seq" width="76" align="center" />
              <el-table-column :label="$t('equipment.deviceTypeName')" width="160" show-overflow-tooltip>
                <template #default="{ row }">{{ deviceTypeName(row.deviceClassType) }}</template>
              </el-table-column>
              <el-table-column :label="$t('equipment.deviceCode')" min-width="170" show-overflow-tooltip>
                <template #default="{ row }"><span class="mono">{{ row.deviceCode || '--' }}</span></template>
              </el-table-column>
              <el-table-column :label="$t('equipment.memberName')" min-width="160">
                <template #default="{ row }">
                  <el-input v-model="row.name" :placeholder="$t('equipment.memberName')" :disabled="!editable" />
                </template>
              </el-table-column>
              <el-table-column v-if="editable" :label="$t('equipment.available')" min-width="300">
                <template #default="{ row }">
                  <el-select :model-value="row.deviceId" filterable clearable style="width: 100%"
                    :placeholder="$t('equipment.available')" @change="onDevicePick(row, $event)">
                    <el-option v-for="item in devicesForRow(row)" :key="item.id"
                      :label="`${item.deviceCode}（${item.deviceName || item.deviceCode}）`" :value="item.id" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column v-if="editable" :label="$t('common.actions')" width="80" align="center">
                <template #default="{ row }">
                  <el-button link type="danger" @click="clearDevice(row)">{{ $t('common.delete') }}</el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-form-item>
        </template>
      </el-form>
    </div>

    <div v-if="editable" class="footer-bar">
      <el-button @click="router.back()">{{ $t('common.cancel') }}</el-button>
      <el-button type="primary" :loading="saving" @click="submit">{{ $t('common.save') }}</el-button>
    </div>
  </div>
</template>

<style scoped>
.prod-page { padding: 20px 24px 32px; }
.page-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 16px; }
.page-title { margin: 0; font-size: 20px; font-weight: 600; color: #303133; }
.form-card { background: #fff; border: 1px solid #ebeef5; border-radius: 4px; padding: 20px; }
.part-list { width: 100%; }
.part-table { width: 100%; }
.add-part-btn { margin-top: 8px; }
.member-table { width: 100%; }
.mono { font-family: monospace; }
.footer-bar { margin-top: 16px; display: flex; justify-content: flex-end; gap: 8px; }
:deep(.el-table th.el-table__cell) { background: #f5f7fa; color: #606266; font-weight: 600; }
</style>
