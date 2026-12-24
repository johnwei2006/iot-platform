<script setup lang="ts">
import { computed, defineAsyncComponent, markRaw, onMounted, ref, type Component } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import { ArrowLeft } from '@element-plus/icons-vue';
import {
  availableEquipmentMembers,
  getEquipment,
  listEquipments,
  type AvailableEquipmentMembers,
  type EquipmentDetail,
  type EquipmentEntity,
} from '@/api/iot/equipment';
import type { SensorEntity } from '@/api/iot/sensor';
import type { DeviceCtrlEntity } from '@/api/iot/device';
import { listSensorClassType, type SensorClassTypeDict } from '@/api/iot/sensor';
import { listDeviceClassType, type DeviceClassTypeDict } from '@/api/iot/device';
import type {
  EquipmentDeviceRow,
  EquipmentPersonalPageProps,
  EquipmentSensorRow,
} from './list/page-props';

/**
 * 装备详情容器页：
 * - 经菜单进入（/iot/equipment-detail）时展示装备选择器；
 * - 携带 ?id= 直达（装备列表「详情」按钮），加载装备并按
 *   uiPageName（页面名称）动态挂载 ./list/<pageName>.vue 个性化页面；
 * - 无对应个性化页面时回退到通用信息展示。
 */
const { t } = useI18n();
const route = useRoute();
const router = useRouter();

const personalPages = import.meta.glob('./list/*.vue');

const loading = ref(false);
const listing = ref(false);
const equipments = ref<EquipmentEntity[]>([]);
const classes = ref<Record<string, string>>({});
const detail = ref<EquipmentDetail | null>(null);
const sensorRows = ref<EquipmentSensorRow[]>([]);
const deviceRows = ref<EquipmentDeviceRow[]>([]);

const personalComp = ref<Component | null>(null);

function className(code?: string) {
  return (code && classes.value[code]) || code || '--';
}

function formatCoords(row: EquipmentEntity) {
  return row.longitude || row.latitude ? `${row.longitude ?? '--'}, ${row.latitude ?? '--'}` : '--';
}

const pageKey = computed(() =>
  (detail.value?.equipment.uiPageName || detail.value?.equipment.classCode || '').trim());

async function resolvePersonal(page: string) {
  const loader = personalPages[`./list/${page}.vue`] as (() => Promise<{ default: Component }>) | undefined;
  if (!loader) {
    personalComp.value = null;
    return;
  }
  try {
    // 预加载校验页面存在，再用 defineAsyncComponent 包装成异步组件；
    // 直接把 loader 传给 <component :is> 会被当作函数式组件渲染成 [object Promise]
    await loader();
    personalComp.value = markRaw(defineAsyncComponent(loader));
  } catch {
    personalComp.value = null;
  }
}

async function loadEquipment(id: string) {
  loading.value = true;
  try {
    const detailRes = await getEquipment(id);
    const loaded = detailRes.data;
    if (!loaded) {
      ElMessage.error(t('equipment.loadFailed'));
      return;
    }
    // 候选成员按装备各部件类型分别拉取后合并（同一传感器/设备可能出现在多个部件类型下）
    const partClassCodes = [...new Set((loaded.parts ?? [])
      .map((part) => part.part.partClassCode)
      .filter(Boolean))];
    const [sensorTypeRes, deviceTypeRes, ...memberResults] = await Promise.all([
      listSensorClassType(),
      listDeviceClassType(),
      ...partClassCodes.map((partClassCode) =>
        availableEquipmentMembers(loaded.equipment.classCode, partClassCode)
          .catch(() => undefined)),
    ]);
    const candidateMap = new Map<string, SensorEntity | DeviceCtrlEntity>();
    for (const res of memberResults) {
      if (!res?.data) continue;
      for (const sensor of res.data.sensors ?? []) candidateMap.set(sensor.id, sensor);
      for (const device of res.data.devices ?? []) candidateMap.set(device.id, device);
    }
    const candidates: AvailableEquipmentMembers = { sensors: [], devices: [] };
    for (const item of candidateMap.values()) {
      if ('sensorCode' in item) candidates.sensors.push(item);
      else candidates.devices.push(item);
    }
    const sensorTypes = sensorTypeRes.data ?? [];
    const deviceTypes = deviceTypeRes.data ?? [];
    sensorRows.value = (loaded.sensors ?? []).map((row) => {
      const entity = candidates.sensors.find((item) => item.id === row.sensorId);
      return {
        ...row,
        name: row.sensorName,
        entity,
        classType: entity?.sensorClassType,
        typeName: sensorTypes.find((item) => item.classType === entity?.sensorClassType)?.classTypeName
          || entity?.sensorClassType,
      };
    });
    deviceRows.value = (loaded.devices ?? []).map((row) => {
      const entity = candidates.devices.find((item) => item.id === row.deviceId);
      return {
        ...row,
        name: row.deviceName,
        entity,
        classType: entity?.deviceClassType,
        typeName: deviceTypes.find((item) => item.type === entity?.deviceClassType)?.typeName
          || entity?.deviceClassType,
      };
    });
    detail.value = loaded;
    await resolvePersonal(pageKey.value);
    // 旧 ?id= 入口写回 query；静态详情路由已通过 params 携带 id，无需重复。
    if (!route.params.id && route.query.id !== id) {
      void router.replace({ query: { ...route.query, id } });
    }
  } catch (error) {
    ElMessage.error((error as Error).message || t('equipment.loadFailed'));
  } finally {
    loading.value = false;
  }
}

async function loadSelector() {
  listing.value = true;
  try {
    const [eqRes] = await Promise.all([
      listEquipments(),
      listSensorClassType().catch(() => ({ data: [] as SensorClassTypeDict[] })),
      listDeviceClassType().catch(() => ({ data: [] as DeviceClassTypeDict[] })),
    ]);
    equipments.value = eqRes.data ?? [];
  } catch (error) {
    ElMessage.error((error as Error).message || t('equipment.loadFailed'));
  } finally {
    listing.value = false;
  }
}

function choose(row: EquipmentEntity) {
  void loadEquipment(row.id!);
}

function backToList() {
  void router.push({ path: '/iot/equipment-detail' });
}

onMounted(() => {
  const rawId = route.params.id || route.query.id;
  const id = Array.isArray(rawId) ? rawId[0] : rawId ? String(rawId) : '';
  if (id) {
    void loadEquipment(id);
  } else {
    void loadSelector();
  }
});

const personalProps = computed<EquipmentPersonalPageProps | null>(() => {
  if (!detail.value) return null;
  return { detail: detail.value, sensors: sensorRows.value, devices: deviceRows.value };
});
</script>

<template>
  <div class="prod-page" v-loading="loading || listing">
    <!-- 装备选择器（菜单进入、未选装备时） -->
    <template v-if="!detail">
      <h2 class="page-title">{{ $t('equipment.selectEquipment') }}</h2>
      <div class="pick-card">
        <p class="pick-tip">{{ $t('equipment.pickEquipment') }}</p>
        <el-table :data="equipments" border :empty-text="$t('equipment.empty')" @row-click="choose">
          <el-table-column prop="code" :label="$t('equipment.code')" min-width="160" show-overflow-tooltip>
            <template #default="{ row }"><span class="mono">{{ row.code }}</span></template>
          </el-table-column>
          <el-table-column prop="name" :label="$t('equipment.name')" min-width="160" show-overflow-tooltip />
          <el-table-column :label="$t('equipment.className')" min-width="150">
            <template #default="{ row }">{{ className(row.classCode) }}</template>
          </el-table-column>
          <el-table-column :label="$t('equipment.personalizedBy')" min-width="130">
            <template #default="{ row }"><span class="mono">{{ row.uiPageName || '--' }}</span></template>
          </el-table-column>
          <el-table-column :label="$t('equipment.coords')" min-width="180" show-overflow-tooltip>
            <template #default="{ row }"><span class="mono">{{ formatCoords(row) }}</span></template>
          </el-table-column>
          <el-table-column prop="address" :label="$t('equipment.address')" min-width="220" show-overflow-tooltip>
            <template #default="{ row }">{{ row.address || '--' }}</template>
          </el-table-column>
          <el-table-column width="100" align="center">
            <template #default>
              <el-button link type="primary">{{ $t('common.detail') }}</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </template>

    <!-- 已选装备 -->
    <template v-else>
      <div class="detail-head">
        <el-button :icon="ArrowLeft" link @click="backToList">{{ $t('common.back') }}</el-button>
        <h2 class="page-title head-title">
          {{ detail.equipment.name || detail.equipment.code }}
          <span class="head-meta mono">{{ detail.equipment.code }}</span>
        </h2>
      </div>

      <!-- 个性化页面：按 uiPageName/classCode 动态挂载 -->
      <component
        v-if="personalComp && personalProps"
        :is="personalComp"
        v-bind="personalProps"
      />

      <!-- 通用回退展示 -->
      <div v-else class="form-card">
        <el-alert :title="$t('equipment.noCustomPage')" type="info" :closable="false" class="no-page-tip" />
        <el-descriptions :column="2" border size="small" class="desc">
          <el-descriptions-item :label="$t('equipment.code')">
            <span class="mono">{{ detail.equipment.code }}</span>
          </el-descriptions-item>
          <el-descriptions-item :label="$t('equipment.name')">{{ detail.equipment.name || '--' }}</el-descriptions-item>
          <el-descriptions-item :label="$t('equipment.className')">{{ className(detail.equipment.classCode) }}</el-descriptions-item>
          <el-descriptions-item :label="$t('equipment.personalizedBy')">
            <span class="mono">{{ detail.equipment.uiPageName || '--' }}</span>
          </el-descriptions-item>
        </el-descriptions>

        <h3 class="section-title">{{ $t('equipment.sensorMembers') }}</h3>
        <el-table :data="sensorRows" border size="small" :empty-text="$t('equipment.noMembers')">
          <el-table-column prop="seq" :label="$t('equipment.seq')" width="76" align="center" />
          <el-table-column :label="$t('equipment.sensorTypeName')" min-width="150" show-overflow-tooltip>
            <template #default="{ row }">{{ row.typeName || '--' }}</template>
          </el-table-column>
          <el-table-column :label="$t('equipment.sensorCode')" prop="sensorCode" min-width="170" show-overflow-tooltip>
            <template #default="{ row }"><span class="mono">{{ row.sensorCode || '--' }}</span></template>
          </el-table-column>
          <el-table-column :label="$t('equipment.memberName')" prop="name" min-width="150" show-overflow-tooltip />
        </el-table>

        <h3 class="section-title">{{ $t('equipment.deviceMembers') }}</h3>
        <el-table :data="deviceRows" border size="small" :empty-text="$t('equipment.noMembers')">
          <el-table-column prop="seq" :label="$t('equipment.seq')" width="76" align="center" />
          <el-table-column :label="$t('equipment.deviceTypeName')" min-width="150" show-overflow-tooltip>
            <template #default="{ row }">{{ row.typeName || '--' }}</template>
          </el-table-column>
          <el-table-column :label="$t('equipment.deviceCode')" prop="deviceCode" min-width="170" show-overflow-tooltip>
            <template #default="{ row }"><span class="mono">{{ row.deviceCode || '--' }}</span></template>
          </el-table-column>
          <el-table-column :label="$t('equipment.memberName')" prop="name" min-width="150" show-overflow-tooltip />
        </el-table>
      </div>
    </template>
  </div>
</template>

<style scoped>
.prod-page { padding: 20px 24px 32px; }
.page-title { margin: 0 0 16px; font-size: 20px; font-weight: 600; color: #303133; }
.pick-card { background: #fff; border: 1px solid #ebeef5; border-radius: 4px; padding: 16px; }
.pick-tip { margin: 0 0 12px; color: #909399; font-size: 13px; }
.pick-card :deep(.el-table__row) { cursor: pointer; }
.detail-head { display: flex; align-items: center; gap: 8px; margin-bottom: 16px; }
.head-title { margin: 0; display: flex; align-items: baseline; gap: 10px; }
.head-meta { font-size: 13px; font-weight: 400; color: #909399; }
.form-card { background: #fff; border: 1px solid #ebeef5; border-radius: 4px; padding: 20px; }
.no-page-tip { margin-bottom: 16px; }
.desc { margin-bottom: 20px; }
.section-title { margin: 20px 0 8px; font-size: 15px; font-weight: 600; color: #303133; }
.mono { font-family: monospace; }
:deep(.el-table th.el-table__cell) { background: #f5f7fa; color: #606266; font-weight: 600; }
</style>
