<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue';
import type { AmapIcon, AmapMap, AmapMarker, AmapMarkerCluster, AmapNamespace, AmapPolygon } from '@/types/amap';
import { amapKeyReady, loadAmap, mapCenterForOrg } from '@/utils/map';
import type { CockpitAreaFeature, CockpitEntity, CockpitEntityKind } from '../cockpit-types';

const props = defineProps<{
  areas: CockpitAreaFeature[];
  entities: CockpitEntity[];
  visibleKinds: CockpitEntityKind[];
  selectedId?: string;
}>();
const emit = defineEmits<{ select: [entity: CockpitEntity] }>();

const KIND_COLORS: Record<CockpitEntityKind, string> = {
  gateway: '#0a84ff',
  node: '#00d8ff',
  equipment: '#00d87a',
};

const host = ref<HTMLDivElement | null>(null);
const keyReady = amapKeyReady();
const loadError = ref('');
let AMap: AmapNamespace | null = null;
let map: AmapMap | null = null;
let polygons: AmapPolygon[] = [];
let markers: AmapMarker[] = [];
let cluster: AmapMarkerCluster | null = null;
let hasFitted = false;
const clickHandlers = new Map<AmapMarker, () => void>();

function iconFor(kind: CockpitEntityKind): AmapIcon | undefined {
  if (!AMap) return undefined;
  const color = KIND_COLORS[kind];
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="28" height="36" viewBox="0 0 28 36"><path d="M14 1C6.8 1 1 6.8 1 14c0 10 13 21 13 21s13-11 13-21C27 6.8 21.2 1 14 1Z" fill="${color}" stroke="#E8F4FF" stroke-width="1.4"/><circle cx="14" cy="14" r="5" fill="#081527"/></svg>`;
  const image = `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`;
  return new AMap.Icon({ image, size: [28, 36], imageSize: [28, 36], anchor: 'bottom-center' });
}

function labelFor(entity: CockpitEntity): Record<string, unknown> {
  const active = entity.id === props.selectedId;
  return {
    content: entity.name,
    direction: 'right',
    offset: { x: 12, y: -18 },
    style: {
      color: '#e8f4ff',
      backgroundColor: active ? 'rgba(0,216,255,.34)' : 'rgba(8,21,39,.82)',
      border: `1px solid ${active ? '#00d8ff' : 'rgba(0,216,255,.32)'}`,
      borderRadius: '4px',
      fontSize: '11px',
      padding: '2px 6px',
    },
  };
}

function clearOverlays(): void {
  clickHandlers.forEach((handler, marker) => marker.off('click', handler));
  clickHandlers.clear();
  cluster?.setMap(null);
  cluster = null;
  markers.forEach((marker) => marker.setMap(null));
  polygons.forEach((polygon) => polygon.setMap(null));
  markers = [];
  polygons = [];
}

function render(): void {
  clearOverlays();
  const amap = AMap;
  const currentMap = map;
  if (!amap || !currentMap) return;
  props.areas.forEach((feature) => {
    const polygon = new amap.Polygon({
      path: feature.path,
      strokeColor: '#00d8ff',
      strokeWeight: 2,
      strokeOpacity: 0.8,
      fillColor: '#0a84ff',
      fillOpacity: 0.16,
      cursor: 'pointer',
    });
    polygon.on('click', () => {
      currentMap.setCenter(feature.center);
      currentMap.setZoom(16);
    });
    currentMap.add(polygon);
    polygons.push(polygon);
  });
  props.entities
    .filter((entity) => props.visibleKinds.includes(entity.kind))
    .forEach((entity) => {
      const marker = new amap.Marker({
        position: [entity.position.lng, entity.position.lat],
        icon: iconFor(entity.kind),
        title: entity.name,
        label: labelFor(entity),
        zIndex: entity.kind === 'node' ? 120 : 110,
      });
      const handler = () => emit('select', entity);
      marker.on('click', handler);
      clickHandlers.set(marker, handler);
      currentMap.add(marker);
      markers.push(marker);
    });
  if (amap.MarkerCluster && markers.length) {
    cluster = new amap.MarkerCluster(currentMap, markers, { gridSize: 60, maxZoom: 17, averageCenter: true });
  }
  if (!hasFitted && polygons.length) {
    currentMap.setFitView(polygons, true, [40, 40, 40, 40]);
    hasFitted = true;
  }
}

function focusEntity(entity: CockpitEntity): void {
  map?.setCenter([entity.position.lng, entity.position.lat]);
  map?.setZoom(17);
}

defineExpose({ focusEntity });

onMounted(() => {
  if (!keyReady || !host.value) return;
  loadAmap()
    .then((amap) => {
      AMap = amap;
      if (!host.value) return;
      map = new amap.Map(host.value, {
        zoom: 15,
        center: mapCenterForOrg().center,
        viewMode: '2D',
      });
      map.add(new amap.TileLayer.Satellite());
      render();
    })
    .catch((error: unknown) => {
      console.error('[cockpit] 高德地图初始化失败:', error);
      loadError.value = (error as Error)?.message || String(error);
    });
});

watch(() => props.areas, render);
watch(() => props.entities, render);
watch(() => props.visibleKinds, render);
watch(() => props.selectedId, render);

onBeforeUnmount(() => {
  clearOverlays();
  map?.destroy();
  map = null;
  AMap = null;
});
</script>

<template>
  <div class="cockpit-map-wrap">
    <div v-if="!keyReady || loadError" class="cockpit-map-fallback">
      {{ !keyReady ? '未配置高德地图 Key，地图展示已降级；统计与传感器数据仍可查看。' : `地图加载失败：${loadError}` }}
    </div>
    <div ref="host" class="cockpit-map-host" :class="{ 'is-hidden': !keyReady || !!loadError }" />
  </div>
</template>

<style>
/* 高德把 label 固定在 marker 左上角，direction/offset/style 均不生效；按容器覆盖。 */
.cockpit-map-host .amap-marker-label {
  transform: translate(32px, 6px) !important;
  background: rgba(8, 21, 39, 0.94) !important;
  border: 1px solid rgba(0, 216, 255, 0.7) !important;
  border-radius: 5px !important;
  color: #e8f4ff !important;
  font-size: 12px !important;
  font-weight: 600 !important;
  line-height: 16px !important;
  padding: 3px 6px !important;
  box-shadow: 0 2px 10px rgba(0, 0, 0, 0.45) !important;
  white-space: nowrap !important;
}
</style>
