<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import {
  listEquipmentTypes,
  listEquipments,
  type EquipmentClassEntity,
  type EquipmentEntity,
} from '@/api/iot/equipment';
import { effectiveEquipmentIconKey, equipmentIconDataUrl } from '@/utils/equipment-icons';
import { resolveCenter } from '@/utils/map';
import '@/styles/cockpit.css';
import EquipmentDistributionMap from './equipment-distribution-map.vue';

const router = useRouter();
const loading = ref(false);
const equipments = ref<EquipmentEntity[]>([]);
const classes = ref<EquipmentClassEntity[]>([]);

const classMap = computed(() => new Map(classes.value.map((item) => [item.code, item.defaultName || item.code])));
const classIconMap = computed(() => new Map(classes.value.map((item) => [item.code, item.icon])));
const located = computed(() => equipments.value.filter((row) => !!resolveCenter(row.longitude, row.latitude)));
const sensorTotal = computed(() => equipments.value.reduce((sum, row) => sum + (row.sensorCount ?? 0), 0));
const deviceTotal = computed(() => equipments.value.reduce((sum, row) => sum + (row.deviceCount ?? 0), 0));

const typeStats = computed(() => {
  const counts = new Map<string, { code: string; label: string; icon: string; count: number }>();
  equipments.value.forEach((row) => {
    const code = row.classCode || 'UNKNOWN';
    const label = classMap.value.get(code) || code;
    const icon = effectiveEquipmentIconKey(code, classIconMap.value.get(code));
    const current = counts.get(code) || { code, label, icon, count: 0 };
    current.count += 1;
    counts.set(code, current);
  });
  return Array.from(counts.values()).sort((a, b) => b.count - a.count);
});

async function load(): Promise<void> {
  loading.value = true;
  try {
    const [eqRes, classRes] = await Promise.all([listEquipments(), listEquipmentTypes()]);
    equipments.value = eqRes.data ?? [];
    classes.value = classRes.data ?? [];
  } catch (error) {
    ElMessage.error((error as Error).message || '加载装备分布数据失败');
  } finally {
    loading.value = false;
  }
}

function openDetail(row: EquipmentEntity): void {
  if (!row.id) return;
  void router.push({ name: 'IotEquipmentView', params: { id: row.id } });
}

onMounted(load);
</script>

<template>
  <div class="cockpit-page">
    <header class="cockpit-topbar">
      <div class="cockpit-topbar__side">
        <span class="cockpit-status-dot" />
        <span>本机构装备 · 地理分布</span>
      </div>
      <h1 class="cockpit-title">装备分布</h1>
      <div class="cockpit-topbar__side cockpit-topbar__side--right">
        <span>{{ equipments.length }} 台装备 · {{ located.length }} 台已定位</span>
        <el-button size="small" :loading="loading" @click="load">刷新</el-button>
      </div>
    </header>

    <div class="cockpit-body">
      <div class="cockpit-main">
        <aside class="cockpit-side">
          <div class="cockpit-panel">
            <div class="cockpit-panel__title">装备统计</div>
            <div class="cockpit-panel__body cockpit-grid-2">
              <div class="cockpit-tile">
                <span class="cockpit-tile__value">{{ equipments.length }}</span>
                <span class="cockpit-tile__label">装备总数</span>
              </div>
              <div class="cockpit-tile">
                <span class="cockpit-tile__value">{{ located.length }}</span>
                <span class="cockpit-tile__label">已定位</span>
              </div>
              <div class="cockpit-tile">
                <span class="cockpit-tile__value">{{ sensorTotal }}</span>
                <span class="cockpit-tile__label">传感器</span>
              </div>
              <div class="cockpit-tile">
                <span class="cockpit-tile__value">{{ deviceTotal }}</span>
                <span class="cockpit-tile__label">控制设备</span>
              </div>
            </div>
          </div>

          <div class="cockpit-panel">
            <div class="cockpit-panel__title">装备类型分布</div>
            <div class="cockpit-panel__body">
              <div v-for="item in typeStats" :key="item.code" class="dist-type-row">
                <div class="dist-type-head">
                  <span class="dist-type-name">
                    <img :src="equipmentIconDataUrl(item.icon)" alt="" />
                    {{ item.label }}
                  </span>
                  <strong>{{ item.count }}</strong>
                </div>
                <div class="dist-type-track">
                  <div class="dist-type-bar" :style="{ width: `${equipments.length ? (item.count / equipments.length) * 100 : 0}%` }" />
                </div>
              </div>
              <div v-if="!typeStats.length" class="dist-empty-tip">暂无装备数据</div>
            </div>
          </div>

          <div class="cockpit-panel">
            <div class="cockpit-panel__title">操作提示</div>
            <div class="cockpit-panel__body dist-tip">
              点击地图上的装备图标，可打开该装备的详情页面。未配置经纬度的装备不参与打点，可在装备列表中编辑补充。
            </div>
          </div>
        </aside>

        <div class="cockpit-map-shell">
          <equipment-distribution-map :equipments="equipments" :classes="classes" @select="openDetail" />
          <div class="cockpit-map-tint" />
          <div v-if="!loading && equipments.length && !located.length" class="dist-empty-tip dist-empty-overlay">
            当前装备均未配置经纬度，请在装备列表中补充位置后刷新。
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.dist-type-row + .dist-type-row { margin-top: 12px; }
.dist-type-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  color: #e8f4ff;
  font-size: 12px;
}
.dist-type-head strong { color: #00d8ff; font-size: 14px; }
.dist-type-name { display: inline-flex; align-items: center; gap: 6px; }
.dist-type-name img { width: 14px; height: 18px; }
.dist-type-track {
  height: 6px;
  margin-top: 6px;
  overflow: hidden;
  border-radius: 3px;
  background: rgba(0, 216, 255, 0.12);
}
.dist-type-bar {
  height: 100%;
  border-radius: 3px;
  background: linear-gradient(90deg, #0a84ff, #00d8ff);
  box-shadow: 0 0 10px rgba(0, 216, 255, 0.55);
}
.dist-tip { color: #9fc4e8; font-size: 12px; line-height: 1.7; }
.dist-empty-tip { color: #6e92b5; font-size: 12px; text-align: center; }
.dist-empty-overlay {
  position: absolute;
  right: 16px;
  bottom: 16px;
  left: 16px;
  z-index: 5;
  padding: 10px 12px;
  border: 1px solid rgba(0, 216, 255, 0.28);
  border-radius: 6px;
  background: rgba(8, 21, 39, 0.92);
}
</style>
