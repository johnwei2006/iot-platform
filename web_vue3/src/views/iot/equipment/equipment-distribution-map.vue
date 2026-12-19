<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import type { EquipmentClassEntity, EquipmentEntity } from '@/api/iot/equipment';
import type { AmapIcon, AmapMap, AmapMarker, AmapNamespace } from '@/types/amap';
import { effectiveEquipmentIconKey, equipmentIconDataUrl } from '@/utils/equipment-icons';
import { amapKeyReady, loadAmap, mapCenterForOrg, resolveCenter } from '@/utils/map';

const props = defineProps<{ equipments: EquipmentEntity[]; classes: EquipmentClassEntity[] }>();
const emit = defineEmits<{ select: [equipment: EquipmentEntity] }>();

const host = ref<HTMLDivElement | null>(null);
const keyReady = amapKeyReady();
const loadError = ref('');
let AMap: AmapNamespace | null = null;
let map: AmapMap | null = null;
let markers: AmapMarker[] = [];
let resizeObserver: ResizeObserver | null = null;
const clickHandlers = new Map<AmapMarker, () => void>();
const iconCache = new Map<string, AmapIcon>();
const classIconMap = computed(() => new Map(props.classes.map((item) => [item.code, item.icon])));

function iconFor(classCode: string): AmapIcon | undefined {
  if (!AMap) return undefined;
  const key = effectiveEquipmentIconKey(classCode, classIconMap.value.get(classCode));
  let icon = iconCache.get(key);
  if (!icon) {
    icon = new AMap.Icon({
      image: equipmentIconDataUrl(key),
      size: [28, 36],
      imageSize: [28, 36],
      anchor: 'bottom-center',
    });
    iconCache.set(key, icon);
  }
  return icon;
}

function labelFor(row: EquipmentEntity): Record<string, unknown> {
  return {
    content: row.name || row.code || '装备',
    direction: 'right',
    offset: { x: 12, y: -18 },
    style: {
      color: '#e8f4ff',
      backgroundColor: 'rgba(8,21,39,.92)',
      border: '1px solid rgba(0,216,255,.65)',
      borderRadius: '5px',
      fontSize: '13px',
      fontWeight: '600',
      padding: '4px 8px',
    },
  };
}

function clearOverlays(): void {
  markers.forEach((marker) => {
    const handler = clickHandlers.get(marker);
    if (handler) marker.off('click', handler);
    marker.setMap(null);
  });
  clickHandlers.clear();
  markers = [];
}

function render(): void {
  clearOverlays();
  const currentMap = map;
  if (!AMap || !currentMap) return;

  props.equipments.forEach((row) => {
    const center = resolveCenter(row.longitude, row.latitude);
    if (!center) return;
    const marker = new AMap!.Marker({
      position: center,
      icon: iconFor(row.classCode),
      title: row.name || row.code || '装备',
      label: labelFor(row),
      cursor: 'pointer',
      zIndex: 120,
    });
    const handler = () => emit('select', row);
    marker.on('click', handler);
    clickHandlers.set(marker, handler);
    currentMap.add(marker);
    markers.push(marker);
  });

  if (markers.length) {
    currentMap.setFitView(markers, true, [48, 48, 48, 48]);
  } else {
    currentMap.setCenter(mapCenterForOrg().center);
    currentMap.setZoom(13);
  }
}

onMounted(() => {
  if (!keyReady || !host.value) return;
  loadAmap()
    .then((amap) => {
      AMap = amap;
      if (!host.value) return;
      map = new amap.Map(host.value, {
        zoom: 14,
        center: mapCenterForOrg().center,
        viewMode: '2D',
      });
      map.add(new amap.TileLayer.Satellite());
      resizeObserver = new ResizeObserver(() => map?.resize());
      resizeObserver.observe(host.value);
      render();
    })
    .catch((error: unknown) => {
      console.error('[equipment-distribution] 高德地图初始化失败:', error);
      loadError.value = (error as Error)?.message || String(error);
    });
});

watch([() => props.equipments, () => props.classes], render);

onBeforeUnmount(() => {
  clearOverlays();
  resizeObserver?.disconnect();
  resizeObserver = null;
  map?.destroy();
  map = null;
  iconCache.clear();
  AMap = null;
});
</script>

<template>
  <div class="dist-map-wrap">
    <div v-if="!keyReady || loadError" class="dist-map-fallback">
      {{ !keyReady ? '未配置高德地图 Key，地图展示已降级；左侧统计仍可查看。' : `地图加载失败：${loadError}` }}
    </div>
    <div ref="host" class="dist-map-host" :class="{ 'is-hidden': !keyReady || !!loadError }" />
  </div>
</template>

<style scoped>
.dist-map-wrap { position: absolute; inset: 0; }
.dist-map-host { width: 100%; height: 100%; background: #081527; }
.dist-map-host.is-hidden { display: none; }
.dist-map-fallback {
  display: flex;
  height: 100%;
  align-items: center;
  justify-content: center;
  padding: 32px;
  color: #9fc4e8;
  text-align: center;
}
</style>

<style>
/* 高德把 label 固定在 marker 左上角，direction/offset/style 均不生效；按容器覆盖。 */
.dist-map-host .amap-marker-label {
  transform: translate(32px, 6px) !important;
  background: rgba(8, 21, 39, 0.94) !important;
  border: 1px solid rgba(0, 216, 255, 0.7) !important;
  border-radius: 5px !important;
  color: #e8f4ff !important;
  font-size: 13px !important;
  font-weight: 600 !important;
  line-height: 18px !important;
  padding: 4px 8px !important;
  box-shadow: 0 2px 10px rgba(0, 0, 0, 0.45) !important;
  white-space: nowrap !important;
}
</style>
