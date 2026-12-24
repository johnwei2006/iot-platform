<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Search } from '@element-plus/icons-vue';
import { listDeviceClassType, type DeviceClassTypeDict } from '@/api/iot/device';
import { listSensorClassType, type SensorClassTypeDict } from '@/api/iot/sensor';
import {
  createEquipmentPartClass,
  createEquipmentType,
  deleteEquipmentPartClass,
  deleteEquipmentType,
  getEquipmentPartClass,
  listEquipmentPartClasses,
  listEquipmentTypes,
  updateEquipmentPartClass,
  updateEquipmentType,
  type EquipmentClassEntity,
  type EquipmentPartClassEntity,
  type PartClassSaveRequest,
  type TypeMemberRequest,
} from '@/api/iot/equipment';
import {
  EQUIPMENT_ICON_OPTIONS,
  effectiveEquipmentIconKey,
  equipmentIconDataUrl,
  resolveEquipmentIcon,
} from '@/utils/equipment-icons';

const { t } = useI18n();
const loading = ref(false);
const rows = ref<EquipmentClassEntity[]>([]);
const sensorTypes = ref<SensorClassTypeDict[]>([]);
const deviceTypes = ref<DeviceClassTypeDict[]>([]);
const keyword = ref('');
const iconOptions = [{ key: '', i18nKey: 'equipment.iconAuto' }, ...EQUIPMENT_ICON_OPTIONS];

const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase();
  if (!kw) return rows.value;
  return rows.value.filter((row) => [row.code, row.defaultName, row.uiPageName]
    .some((value) => (value || '').toLowerCase().includes(kw)));
});

async function load() {
  loading.value = true;
  try {
    const [typeRes, sensorTypeRes, deviceTypeRes] = await Promise.all([
      listEquipmentTypes(), listSensorClassType(), listDeviceClassType(),
    ]);
    rows.value = typeRes.data ?? [];
    sensorTypes.value = sensorTypeRes.data ?? [];
    deviceTypes.value = deviceTypeRes.data ?? [];
    // 当前选中类型被删除时清空下方面板
    if (selectedType.value && !rows.value.some((row) => row.code === selectedType.value?.code)) {
      selectedType.value = null;
      partRows.value = [];
    }
    if (selectedType.value) {
      await loadPartClasses(selectedType.value.code);
    }
  } catch (error) {
    ElMessage.error((error as Error).message || t('equipment.loadFailed'));
  } finally {
    loading.value = false;
  }
}

/* ---------- 装备类型编辑弹窗 ---------- */

const dialog = reactive({ visible: false, mode: 'create' as 'create' | 'edit', code: '' });
const form = reactive<{ code: string; defaultName: string; uiPageName: string; icon: string }>({
  code: '', defaultName: '', uiPageName: '', icon: '',
});

function resetForm() {
  Object.assign(form, { code: '', defaultName: '', uiPageName: '', icon: '' });
}

function openCreate() {
  resetForm();
  dialog.mode = 'create';
  dialog.code = '';
  dialog.visible = true;
}

function openEdit(row: EquipmentClassEntity) {
  resetForm();
  Object.assign(form, {
    code: row.code,
    defaultName: row.defaultName || '',
    uiPageName: row.uiPageName || '',
    icon: row.icon || '',
  });
  dialog.mode = 'edit';
  dialog.code = row.code;
  dialog.visible = true;
}

async function submit() {
  if (!/^[A-Za-z0-9]{6}$/.test(form.code.trim())) {
    ElMessage.warning(t('equipment.codeRequired'));
    return;
  }
  try {
    if (dialog.mode === 'create') {
      await createEquipmentType({ ...form, code: form.code.trim().toUpperCase() });
    } else {
      await updateEquipmentType(dialog.code, { ...form, code: form.code.trim().toUpperCase() });
    }
    ElMessage.success(t('equipment.saved'));
    dialog.visible = false;
    await load();
  } catch (error) {
    ElMessage.error((error as Error).message || t('equipment.saveFailed'));
  }
}

async function remove(row: EquipmentClassEntity) {
  try {
    await ElMessageBox.confirm(t('equipment.typeDeleteConfirm', { code: row.code }), t('common.deleteTitle'), { type: 'warning' });
  } catch {
    return;
  }
  try {
    await deleteEquipmentType(row.code);
    ElMessage.success(t('equipment.deleted'));
    await load();
  } catch (error) {
    ElMessage.error((error as Error).message || t('equipment.saveFailed'));
  }
}

/* ---------- 装备部件类型管理（主从联动） ---------- */

const selectedType = ref<EquipmentClassEntity | null>(null);
const partLoading = ref(false);
const partRows = ref<EquipmentPartClassEntity[]>([]);

async function selectType(row: EquipmentClassEntity) {
  selectedType.value = row;
  await loadPartClasses(row.code);
}

async function loadPartClasses(classCode: string) {
  partLoading.value = true;
  try {
    const res = await listEquipmentPartClasses(classCode);
    partRows.value = res.data ?? [];
  } catch (error) {
    ElMessage.error((error as Error).message || t('equipment.loadFailed'));
  } finally {
    partLoading.value = false;
  }
}

const partDialog = reactive({ visible: false, mode: 'create' as 'create' | 'edit', classCode: '', code: '' });
const partForm = reactive<PartClassSaveRequest>({
  code: '', seq: 0, defaultName: '', sensors: [], devices: [],
});

function resetPartForm() {
  Object.assign(partForm, { code: '', seq: partRows.value.length, defaultName: '', sensors: [], devices: [] });
}

function openPartCreate() {
  if (!selectedType.value) {
    ElMessage.warning(t('equipment.selectTypeFirst'));
    return;
  }
  resetPartForm();
  partDialog.mode = 'create';
  partDialog.classCode = selectedType.value.code;
  partDialog.code = '';
  partDialog.visible = true;
}

async function openPartEdit(row: EquipmentPartClassEntity) {
  try {
    const res = await getEquipmentPartClass(row.equipmentClassCode || selectedType.value?.code || '', row.partClassCode);
    const detail = res.data;
    if (!detail) return;
    resetPartForm();
    Object.assign(partForm, {
      code: detail.partClass.partClassCode,
      seq: detail.partClass.seq ?? 0,
      defaultName: detail.partClass.partDefaultName || '',
      sensors: (detail.sensors || []).map((item) => ({
        seq: item.seq, sensorClassType: item.sensorClassType, defaultName: item.sensorDefaultName,
      })),
      devices: (detail.devices || []).map((item) => ({
        seq: item.seq, deviceClassType: item.deviceClassType, defaultName: item.deviceDefaultName,
      })),
    });
    partDialog.mode = 'edit';
    partDialog.classCode = detail.partClass.equipmentClassCode || selectedType.value?.code || '';
    partDialog.code = detail.partClass.partClassCode;
    partDialog.visible = true;
  } catch (error) {
    ElMessage.error((error as Error).message || t('equipment.loadFailed'));
  }
}

function addSensorRule() {
  partForm.sensors.push({ seq: partForm.sensors.length, sensorClassType: '', defaultName: '' });
}

function addDeviceRule() {
  partForm.devices.push({ seq: partForm.devices.length, deviceClassType: '', defaultName: '' });
}

function removeSensorRule(index: number) {
  partForm.sensors.splice(index, 1);
}

function removeDeviceRule(index: number) {
  partForm.devices.splice(index, 1);
}

async function submitPart() {
  if (partDialog.mode === 'create' && !/^[A-Za-z0-9]{2,8}$/.test(partForm.code.trim())) {
    ElMessage.warning(t('equipment.partCodeRequired'));
    return;
  }
  const payload: PartClassSaveRequest = {
    code: partForm.code.trim().toUpperCase(),
    seq: partForm.seq,
    defaultName: partForm.defaultName,
    sensors: partForm.sensors.filter((item: TypeMemberRequest) => !!item.sensorClassType),
    devices: partForm.devices.filter((item: TypeMemberRequest) => !!item.deviceClassType),
  };
  try {
    if (partDialog.mode === 'create') {
      await createEquipmentPartClass(partDialog.classCode, payload);
    } else {
      await updateEquipmentPartClass(partDialog.classCode, partDialog.code, payload);
    }
    ElMessage.success(t('equipment.saved'));
    partDialog.visible = false;
    await load();
  } catch (error) {
    ElMessage.error((error as Error).message || t('equipment.saveFailed'));
  }
}

async function removePart(row: EquipmentPartClassEntity) {
  try {
    await ElMessageBox.confirm(
      t('equipment.partDeleteConfirm', { code: row.partClassCode }),
      t('common.deleteTitle'), { type: 'warning' });
  } catch {
    return;
  }
  try {
    await deleteEquipmentPartClass(row.equipmentClassCode || selectedType.value?.code || '', row.partClassCode);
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
    <h2 class="page-title">{{ $t('equipment.typeTitle') }}</h2>

    <div class="filter-bar">
      <el-input v-model="keyword" class="keyword-input" clearable :placeholder="$t('common.search')">
        <template #prefix><el-icon><Search /></el-icon></template>
      </el-input>
      <el-button type="primary" @click="load">{{ $t('common.search') }}</el-button>
      <el-button @click="keyword = ''">{{ $t('common.reset') }}</el-button>
      <el-button type="primary" v-permission="'production:equipment_type:create'" @click="openCreate">
        {{ $t('equipment.createType') }}
      </el-button>
    </div>

    <div class="table-card" v-loading="loading">
      <el-table :data="filtered" border style="width: 100%" :empty-text="$t('equipment.empty')"
        highlight-current-row @current-change="selectType">
        <el-table-column type="index" width="64" align="center" />
        <el-table-column prop="code" :label="$t('equipment.typeCode')" width="130">
          <template #default="{ row }"><span class="mono">{{ row.code }}</span></template>
        </el-table-column>
        <el-table-column prop="defaultName" :label="$t('equipment.defaultName')" min-width="160" show-overflow-tooltip />
        <el-table-column prop="uiPageName" :label="$t('equipment.pageName')" min-width="160" show-overflow-tooltip />
        <el-table-column :label="$t('equipment.icon')" width="100" align="center">
          <template #default="{ row }">
            <img class="type-icon" :src="equipmentIconDataUrl(effectiveEquipmentIconKey(row.code, row.icon))"
              :title="$t(resolveEquipmentIcon(row.icon).i18nKey)" alt="" />
          </template>
        </el-table-column>
        <el-table-column prop="partCount" :label="$t('equipment.partCount')" width="120" align="center" />
        <el-table-column prop="createTime" :label="$t('production.createDate')" min-width="170">
          <template #default="{ row }">{{ row.createTime ? row.createTime.replace('T', ' ').slice(0, 19) : '--' }}</template>
        </el-table-column>
        <el-table-column :label="$t('common.actions')" width="150" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" v-permission="'production:equipment_type:edit'" @click.stop="openEdit(row)">
              {{ $t('common.edit') }}
            </el-button>
            <el-button link type="danger" v-permission="'production:equipment_type:delete'" @click.stop="remove(row)">
              {{ $t('common.delete') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="part-section">
      <div class="part-section__header">
        <h3 class="part-section__title">{{ $t('equipment.partClasses') }}</h3>
        <el-button type="primary" size="small" v-permission="'production:equipment_type:create'" @click="openPartCreate">
          {{ $t('equipment.createPartClass') }}
        </el-button>
      </div>
      <div class="table-card" v-loading="partLoading">
        <el-table :data="partRows" border style="width: 100%"
          :empty-text="selectedType ? $t('equipment.empty') : $t('equipment.selectTypeFirst')">
          <el-table-column :label="$t('equipment.ownType')" width="130">
            <template #default="{ row }"><span class="mono">{{ row.equipmentClassCode }}</span></template>
          </el-table-column>
          <el-table-column prop="seq" :label="$t('equipment.seq')" width="80" align="center" />
          <el-table-column prop="partClassCode" :label="$t('equipment.partClassCode')" width="150">
            <template #default="{ row }"><span class="mono">{{ row.partClassCode }}</span></template>
          </el-table-column>
          <el-table-column prop="partDefaultName" :label="$t('equipment.partDefaultName')" min-width="160" show-overflow-tooltip />
          <el-table-column prop="sensorCount" :label="$t('equipment.sensorCount')" width="120" align="center" />
          <el-table-column prop="deviceCount" :label="$t('equipment.deviceCount')" width="130" align="center" />
          <el-table-column :label="$t('common.actions')" width="150" align="center" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" v-permission="'production:equipment_type:edit'" @click="openPartEdit(row)">
                {{ $t('common.edit') }}
              </el-button>
              <el-button link type="danger" v-permission="'production:equipment_type:delete'" @click="removePart(row)">
                {{ $t('common.delete') }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </div>

    <el-dialog v-model="dialog.visible"
      :title="dialog.mode === 'create' ? $t('equipment.createType') : $t('equipment.editType')" width="640px">
      <el-form label-width="110px">
        <el-form-item :label="$t('equipment.typeCode')">
          <el-input v-model="form.code" :disabled="dialog.mode === 'edit'" maxlength="6" />
          <div class="form-tip">{{ $t('equipment.codeTip') }}</div>
        </el-form-item>
        <el-form-item :label="$t('equipment.defaultName')">
          <el-input v-model="form.defaultName" />
        </el-form-item>
        <el-form-item :label="$t('equipment.pageName')">
          <el-input v-model="form.uiPageName" />
        </el-form-item>
        <el-form-item :label="$t('equipment.icon')">
          <div class="icon-picker">
            <button v-for="option in iconOptions" :key="option.key" type="button" class="icon-picker__item"
              :class="{ 'is-active': form.icon === option.key }" @click="form.icon = option.key">
              <img :src="equipmentIconDataUrl(option.key === '' ? effectiveEquipmentIconKey(form.code, '') : option.key)" alt="" />
              <span>{{ $t(option.i18nKey) }}</span>
            </button>
          </div>
          <div class="form-tip">{{ $t('equipment.iconTip') }}</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">{{ $t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submit">{{ $t('common.save') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="partDialog.visible"
      :title="partDialog.mode === 'create' ? $t('equipment.createPartClass') : $t('equipment.editPartClass')"
      width="820px">
      <el-form label-width="110px">
        <el-form-item :label="$t('equipment.partClassCode')">
          <el-input v-model="partForm.code" :disabled="partDialog.mode === 'edit'" maxlength="8" class="mono-input" />
          <div class="form-tip">{{ $t('equipment.partCodeTip') }}</div>
        </el-form-item>
        <el-form-item :label="$t('equipment.seq')">
          <el-input v-model.number="partForm.seq" type="number" class="seq-input" />
        </el-form-item>
        <el-form-item :label="$t('equipment.partDefaultName')">
          <el-input v-model="partForm.defaultName" />
        </el-form-item>
        <el-form-item :label="$t('equipment.sensorRules')">
          <div class="rule-list">
            <div v-for="(item, index) in partForm.sensors" :key="index" class="rule-row">
              <el-input v-model.number="item.seq" class="seq-input" type="number" :aria-label="$t('equipment.seq')" />
              <el-select v-model="item.sensorClassType" class="type-select" filterable :placeholder="$t('equipment.sensorType')">
                <el-option v-for="type in sensorTypes" :key="type.classType"
                  :label="type.classTypeName || type.classType" :value="type.classType" />
              </el-select>
              <el-input v-model="item.defaultName" class="name-input" :placeholder="$t('equipment.ruleName')" />
              <el-button link type="danger" @click="removeSensorRule(index)">{{ $t('common.delete') }}</el-button>
            </div>
            <el-button link type="primary" @click="addSensorRule">{{ $t('equipment.addSensorRule') }}</el-button>
          </div>
        </el-form-item>
        <el-form-item :label="$t('equipment.deviceRules')">
          <div class="rule-list">
            <div v-for="(item, index) in partForm.devices" :key="index" class="rule-row">
              <el-input v-model.number="item.seq" class="seq-input" type="number" :aria-label="$t('equipment.seq')" />
              <el-select v-model="item.deviceClassType" class="type-select" filterable :placeholder="$t('equipment.deviceType')">
                <el-option v-for="type in deviceTypes" :key="type.type"
                  :label="type.typeName || type.type" :value="type.type" />
              </el-select>
              <el-input v-model="item.defaultName" class="name-input" :placeholder="$t('equipment.ruleName')" />
              <el-button link type="danger" @click="removeDeviceRule(index)">{{ $t('common.delete') }}</el-button>
            </div>
            <el-button link type="primary" @click="addDeviceRule">{{ $t('equipment.addDeviceRule') }}</el-button>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="partDialog.visible = false">{{ $t('common.cancel') }}</el-button>
        <el-button type="primary" @click="submitPart">{{ $t('common.save') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.prod-page { padding: 20px 24px 32px; }
.page-title { margin: 0 0 20px; font-size: 20px; font-weight: 600; color: #303133; }
.filter-bar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 16px; }
.keyword-input { width: 240px; }
.table-card { background: #fff; border: 1px solid #ebeef5; border-radius: 4px; padding: 4px; }
.mono { font-family: monospace; }
.mono-input :deep(input) { font-family: monospace; }
.type-icon { width: 22px; height: 28px; vertical-align: middle; }
.icon-picker { display: flex; flex-wrap: wrap; gap: 8px; }
.icon-picker__item {
  display: flex;
  width: 84px;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 8px 4px;
  border: 1px solid #dcdfe6;
  border-radius: 6px;
  background: #fff;
  color: #606266;
  cursor: pointer;
  font-size: 12px;
}
.icon-picker__item:hover { border-color: #409eff; }
.icon-picker__item.is-active { border-color: #409eff; background: #ecf5ff; color: #409eff; }
.icon-picker__item img { width: 22px; height: 28px; }
.form-tip { color: #909399; font-size: 12px; margin-top: 4px; }
.rule-list { width: 100%; display: flex; flex-direction: column; gap: 8px; }
.rule-row { display: flex; align-items: center; gap: 8px; }
.seq-input { width: 86px; }
.type-select { width: 240px; }
.name-input { width: 240px; }
.part-section { margin-top: 24px; }
.part-section__header { display: flex; align-items: center; justify-content: space-between; margin-bottom: 12px; }
.part-section__title { margin: 0; font-size: 16px; font-weight: 600; color: #303133; }
:deep(.el-table th.el-table__cell) { background: #f5f7fa; color: #606266; font-weight: 600; }
:deep(.el-table .cell) { font-size: 13px; }
</style>
