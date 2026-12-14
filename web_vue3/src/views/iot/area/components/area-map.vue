<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { parseBoundary, type AreaEntity, type AreaPoint } from '@/api/iot/area';
import { useUserStore } from '@/stores/modules/user';
import { DEFAULT_MAP_CENTER, loadAmap, mapCenterForOrg } from '@/utils/map';
import type { AmapLngLat, AmapMap, AmapMouseTool, AmapNamespace, AmapPolygon } from '@/types/amap';

const props = defineProps<{
  areas: AreaEntity[];
  selectedId?: string;
  keyReady: boolean;
}>();

const emit = defineEmits<{
  drawn: [payload: { points: AreaPoint[]; areaMu: number }];
  select: [id: string];
}>();

const host = ref<HTMLDivElement | null>(null);
/** 地图初始化失败原因，直接展示在地图区域，避免只落在控制台里看不到。 */
const loadError = ref('');
let map: AmapMap | null = null;
let mouseTool: AmapMouseTool | null = null;
let AMap: AmapNamespace | null = null;
let overlays: unknown[] = [];
let drawOverlays: unknown[] = [];

/** 经纬度投影后用 shoelace 公式计算面积，换算为亩（1 亩 = 666.6667 平方米）。 */
function polygonAreaMu(points: AreaPoint[]): number {
  if (points.length < 3) return 0;
  let sum = 0;
  for (let i = 0; i < points.length; i += 1) {
    const [lng1, lat1] = points[i];
    const [lng2, lat2] = points[(i + 1) % points.length];
    const x1 = lng1 * 111320 * Math.cos((lat1 * Math.PI) / 180);
    const y1 = lat1 * 110540;
    const x2 = lng2 * 111320 * Math.cos((lat2 * Math.PI) / 180);
    const y2 = lat2 * 110540;
    sum += x1 * y2 - x2 * y1;
  }
  return Math.abs(sum) / 2 / 666.6666667;
}

function centerOf(points: AreaPoint[]): AreaPoint {
  if (!points.length) return DEFAULT_MAP_CENTER;
  const total = points.reduce(
    (acc, p) => [acc[0] + p[0], acc[1] + p[1]] as AreaPoint,
    [0, 0] as AreaPoint,
  );
  return [total[0] / points.length, total[1] / points.length];
}

function removeOverlays(list: unknown[]) {
  for (const overlay of list) {
    try {
      map?.remove(overlay);
    } catch (error) {
      console.error('[area-map] 移除覆盖物失败:', error);
    }
  }
  list.length = 0;
}

function renderAreas() {
  if (!map || !AMap) return;
  removeOverlays(overlays);
  for (const area of props.areas) {
    const points = parseBoundary(area.boundary);
    if (points.length < 3) continue;
    const active = area.id === props.selectedId;
    const polygon: AmapPolygon = new AMap.Polygon({
      path: points.map((p) => new AMap!.LngLat(p[0], p[1])),
      strokeColor: active ? '#0958D9' : '#1677FF',
      strokeWeight: active ? 3 : 2,
      strokeOpacity: 0.9,
      fillColor: active ? '#69b1ff' : '#1677FF',
      fillOpacity: active ? 0.38 : 0.25,
      cursor: 'pointer',
    });
    polygon.on('click', () => emit('select', area.id));
    map.add(polygon);
    overlays.push(polygon);
    const label = new AMap.Text({
      text: `${area.areaName}\n${(area.labelAreaMu ?? area.drawAreaMu ?? 0).toFixed(2)}亩`,
      position: centerOf(points),
      style: {
        fillColor: '#ffffff',
        fontSize: '12px',
        fontWeight: '600',
        textAlign: 'center',
        strokeColor: 'rgba(0,0,0,0.7)',
        strokeWidth: 3,
      },
    });
    map.add(label);
    overlays.push(label);
  }
}

function handleDraw(event: unknown) {
  if (!map || !AMap) return;
  const obj = (event as { obj?: { getPath(): AmapLngLat[] } } | null)?.obj;
  if (!obj) return;
  const points: AreaPoint[] = obj.getPath().map((p) => [p.getLng(), p.getLat()]);
  const areaMu = polygonAreaMu(points);
  removeOverlays(drawOverlays);
  for (let i = 0; i < points.length; i += 1) {
    const a = points[i];
    const b = points[(i + 1) % points.length];
    const dist = AMap.GeometryUtil.distance(
      new AMap.LngLat(a[0], a[1]),
      new AMap.LngLat(b[0], b[1]),
    );
    const label = new AMap.Text({
      text: `${dist.toFixed(2)}m`,
      position: [(a[0] + b[0]) / 2, (a[1] + b[1]) / 2],
      style: {
        fillColor: '#303133',
        backgroundColor: '#ffffff',
        fontSize: '11px',
        padding: '2px 5px',
      },
    });
    map.add(label);
    drawOverlays.push(label);
  }
  emit('drawn', { points, areaMu });
}

function startDraw() {
  removeOverlays(drawOverlays);
  if (!mouseTool) return;
  mouseTool.polygon({
    strokeColor: '#1677FF',
    strokeWeight: 2,
    strokeOpacity: 0.9,
    fillColor: '#1677FF',
    fillOpacity: 0.25,
    cursor: 'crosshair',
  });
}

function clearDraw() {
  removeOverlays(drawOverlays);
  mouseTool?.close(true);
}

function focusArea(id: string) {
  if (!map) return;
  const area = props.areas.find((a) => a.id === id);
  if (!area) return;
  const points = parseBoundary(area.boundary);
  if (points.length) {
    map.setCenter(centerOf(points));
    map.setZoom(17);
  }
}

defineExpose({ startDraw, clearDraw, focusArea });

onMounted(async () => {
  if (!props.keyReady || !host.value) return;
  try {
    AMap = await loadAmap();
    const configuredZoom = Number(useUserStore().parameters['020001']);
    // 地图默认定位到当前账号所属机构的位置；机构未设置位置时回退默认中心
    map = new AMap.Map(host.value, {
      zoom: Number.isFinite(configuredZoom) && configuredZoom > 0 ? configuredZoom : 15,
      center: mapCenterForOrg().center,
      viewMode: '2D',
    });
    map.add(new AMap.TileLayer.Satellite());
    mouseTool = new AMap.MouseTool(map);
    mouseTool.on('draw', handleDraw);
    renderAreas();
  } catch (error) {
    loadError.value = (error as Error)?.message || String(error);
    console.error('[area-map] 高德地图初始化失败:', error);
  }
});

watch(() => props.areas, renderAreas, { deep: true });
watch(() => props.selectedId, renderAreas);

onBeforeUnmount(() => {
  mouseTool?.close(true);
  removeOverlays(overlays);
  removeOverlays(drawOverlays);
  map?.destroy();
  map = null;
  mouseTool = null;
  AMap = null;
});
</script>

<template>
  <div class="area-map-wrap">
    <div v-if="!keyReady" class="map-placeholder">
      <el-result
        icon="warning"
        :title="$t('area.mapNotConfigured')"
        :sub-title="$t('area.mapConfigHint')"
      >
        <template #extra>
          <span class="hint">{{ $t('area.mapFallbackHint') }}</span>
        </template>
      </el-result>
    </div>
    <div v-else-if="loadError" class="map-placeholder">
      <el-result icon="error" :title="$t('area.mapLoadFailed')" :sub-title="loadError" />
    </div>
    <div ref="host" class="map-host" :class="{ hidden: !keyReady || !!loadError }" />
  </div>
</template>

<style scoped>
.area-map-wrap { position: absolute; inset: 0; }
.map-host { width: 100%; height: 100%; background: #e8eaed; }
.map-host.hidden { display: none; }
.map-placeholder { display: flex; align-items: center; justify-content: center; width: 100%; height: 100%; }
.hint { color: #909399; font-size: 13px; }
</style>
