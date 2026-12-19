<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import {
  availableEquipmentMembers,
  getEquipment,
  listEquipmentTypes,
  updateEquipment,
  type AvailableEquipmentMembers,
  type EquipmentClassEntity,
  type EquipmentMemberRequest,
  type EquipmentSaveRequest,
} from '@/api/iot/equipment';
import { listSensorClassType, type SensorClassTypeDict } from '@/api/iot/sensor';
import { listDeviceClassType, type DeviceClassTypeDict } from '@/api/iot/device';
import MapPicker from '@/components/MapPicker.vue';
import type { LocationValue } from '@/utils/map';

const { t } = useI18n();
const route = useRoute();
const router = useRouter();
const id = String(route.params.id || '');
const editable = computed(() => route.query.mode === 'edit');

const loading = ref(false);
const saving = ref(false);
const classes = ref<EquipmentClassEntity[]>([]);
const sensorTypeDicts = ref<SensorClassTypeDict[]>([]);
const deviceTypeDicts = ref<DeviceClassTypeDict[]>([]);
const candidates = reactive<AvailableEquipmentMembers>({ sensors: [], devices: [] });
const form = reactive<EquipmentSaveRequest>({
  classCode: '', code: '', name: '', uiPageName: '',
  longitude: '', latitude: '', address: '', sensors: [], devices: [],
});
const orgCode = ref('');
const sensorRows = ref<EquipmentMemberRequest[]>([]);
const deviceRows = ref<EquipmentMemberRequest[]>([]);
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

function sensorRowType(row: EquipmentMemberRequest): string {
  const source = candidates.sensors.find((item) => item.id === row.sensorId);
  return sensorTypeName(source?.sensorClassType);
}

function deviceRowType(row: EquipmentMemberRequest): string {
  const source = candidates.devices.find((item) => item.id === row.deviceId);
  return deviceTypeName(source?.deviceClassType);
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
      sensors: detail.sensors ?? [],
      devices: detail.devices ?? [],
    });
    sensorRows.value = (detail.sensors ?? []).map((row) => ({ ...row }));
    deviceRows.value = (detail.devices ?? []).map((row) => ({ ...row }));
    const availableRes = await availableEquipmentMembers(form.classCode);
    candidates.sensors = availableRes.data?.sensors ?? [];
    candidates.devices = availableRes.data?.devices ?? [];
  } catch (error) {
    ElMessage.error((error as Error).message || t('equipment.loadFailed'));
  } finally {
    loading.value = false;
  }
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
  saving.value = true;
  try {
    const payload: EquipmentSaveRequest = {
      orgCode: orgCode.value,
      classCode: form.classCode,
      code: form.code.trim(),
      name: form.name.trim(),
      uiPageName: form.uiPageName,
      longitude: form.longitude ?? '',
      latitude: form.latitude ?? '',
      address: form.address ?? '',
      sensors: sensorRows.value.map((row) => ({
        id: row.id, sensorId: row.sensorId, sensorCode: row.sensorCode,
        seq: row.seq, name: row.name,
      })),
      devices: deviceRows.value.map((row) => ({
        id: row.id, deviceId: row.deviceId, deviceCode: row.deviceCode,
        seq: row.seq, name: row.name,
      })),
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

        <el-form-item :label="$t('equipment.sensorMembers')">
          <el-table :data="sensorRows" border size="small" class="member-table" :empty-text="$t('equipment.noMembers')">
            <el-table-column :label="$t('equipment.seq')" prop="seq" width="76" align="center" />
            <el-table-column :label="$t('equipment.sensorTypeName')" width="160" show-overflow-tooltip>
              <template #default="{ row }">{{ sensorRowType(row) }}</template>
            </el-table-column>
            <el-table-column :label="$t('equipment.sensorCode')" prop="sensorCode" min-width="170" show-overflow-tooltip>
              <template #default="{ row }"><span class="mono">{{ row.sensorCode || '--' }}</span></template>
            </el-table-column>
            <el-table-column :label="$t('equipment.memberName')" prop="name" min-width="160" show-overflow-tooltip />
          </el-table>
        </el-form-item>

        <el-form-item :label="$t('equipment.deviceMembers')">
          <el-table :data="deviceRows" border size="small" class="member-table" :empty-text="$t('equipment.noMembers')">
            <el-table-column :label="$t('equipment.seq')" prop="seq" width="76" align="center" />
            <el-table-column :label="$t('equipment.deviceTypeName')" width="160" show-overflow-tooltip>
              <template #default="{ row }">{{ deviceRowType(row) }}</template>
            </el-table-column>
            <el-table-column :label="$t('equipment.deviceCode')" prop="deviceCode" min-width="170" show-overflow-tooltip>
              <template #default="{ row }"><span class="mono">{{ row.deviceCode || '--' }}</span></template>
            </el-table-column>
            <el-table-column :label="$t('equipment.memberName')" prop="name" min-width="160" show-overflow-tooltip />
          </el-table>
        </el-form-item>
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
.member-table { width: 100%; }
.mono { font-family: monospace; }
.footer-bar { margin-top: 16px; display: flex; justify-content: flex-end; gap: 8px; }
:deep(.el-table th.el-table__cell) { background: #f5f7fa; color: #606266; font-weight: 600; }
</style>
