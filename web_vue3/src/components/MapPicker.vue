<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import {
  amapKeyReady,
  loadAmap,
  mapCenterForOrg,
  resolveCenter,
  reverseGeocode,
  type LocationValue,
} from '@/utils/map';
import type { AmapMarker, AmapMap, AmapNamespace } from '@/types/amap';

const props = defineProps<{
  modelValue?: LocationValue | null;
  /** 地图初始中心；缺省时用当前账号所属机构位置，再回退默认中心。 */
  center?: [number, number];
  /** 地图高度（px） */
  height?: number;
  /** 选点后是否自动反算地址并通过 address-resolved 抛出（默认关闭，兼容机构页） */
  emitAddress?: boolean;
}>();

const emit = defineEmits<{
  'update:modelValue': [value: LocationValue];
  'address-resolved': [address: string];
}>();

const { t } = useI18n();
const host = ref<HTMLDivElement | null>(null);
const loadError = ref('');
const coordError = ref('');
const keyReady = amapKeyReady();
const longitude = ref(props.modelValue?.longitude ?? '');
const latitude = ref(props.modelValue?.latitude ?? '');
const mapHeight = computed(() => `${props.height ?? 260}px`);

let map: AmapMap | null = null;
let marker: AmapMarker | null = null;
let AMap: AmapNamespace | null = null;

/** 地图点击落点：放置标记并回填经纬度。 */
function handleMapClick(event: unknown) {
  const lnglat = (event as { lnglat?: { getLng(): number; getLat(): number } } | null)?.lnglat;
  if (!lnglat) {
    return;
  }
  const lng = Number(lnglat.getLng().toFixed(6));
  const lat = Number(lnglat.getLat().toFixed(6));
  placeMarker([lng, lat]);
  emitValue(String(lng), String(lat));
}

/** 放置/移动标记。 */
function placeMarker(center: [number, number]) {
  if (!map || !AMap) {
    return;
  }
  if (!marker) {
    marker = new AMap.Marker({ position: center });
    map.add(marker);
  } else {
    marker.setPosition(center);
  }
}

/** 清除标记（位置被清空时）。 */
function clearMarker() {
  if (map && marker) {
    map.remove(marker);
    marker = null;
  }
}

let geocodeSeq = 0;
/** 选点后反算地址；仅 emitAddress 开启时生效，失败不覆盖已有地址。 */
function resolveAddress(lng: string, lat: string) {
  if (!props.emitAddress) return;
  const center = resolveCenter(lng, lat);
  if (!center) return;
  const seq = ++geocodeSeq;
  void reverseGeocode(center[0], center[1]).then((result) => {
    if (seq !== geocodeSeq) return; // 丢弃过期结果，避免快速连点覆盖
    if (result?.formattedAddress) emit('address-resolved', result.formattedAddress);
  });
}

function emitValue(lng: string, lat: string) {
  longitude.value = lng;
  latitude.value = lat;
  emit('update:modelValue', { longitude: lng, latitude: lat });
  resolveAddress(lng, lat);
}

/** 手工输入经纬度：合法则移动标记并同步，非法则提示且不写回。 */
function applyInput() {
  const lngRaw = longitude.value.trim();
  const latRaw = latitude.value.trim();
  if (!lngRaw && !latRaw) {
    coordError.value = '';
    clearMarker();
    emitValue('', '');
    return;
  }
  const center = resolveCenter(lngRaw, latRaw);
  if (!center) {
    coordError.value = t('org.coordInvalid');
    return;
  }
  coordError.value = '';
  placeMarker(center);
  map?.setCenter(center);
  emitValue(lngRaw, latRaw);
}

/** 外部回填（打开编辑弹窗时）。 */
watch(
  () => props.modelValue,
  (value) => {
    const lng = value?.longitude ?? '';
    const lat = value?.latitude ?? '';
    if (lng === longitude.value && lat === latitude.value) {
      return;
    }
    longitude.value = lng;
    latitude.value = lat;
    const center = resolveCenter(lng, lat);
    if (center) {
      placeMarker(center);
    }
  },
);

onMounted(async () => {
  if (!keyReady || !host.value) {
    return;
  }
  try {
    AMap = await loadAmap();
    const initial = props.center ?? mapCenterForOrg().center;
    map = new AMap.Map(host.value, {
      zoom: 15,
      center: initial,
      viewMode: '2D',
    });
    map.on('click', handleMapClick);
    const existing = resolveCenter(longitude.value, latitude.value);
    if (existing) {
      placeMarker(existing);
    }
  } catch (error) {
    loadError.value = (error as Error)?.message || String(error);
    console.error('[map-picker] 高德地图初始化失败:', error);
  }
});

onBeforeUnmount(() => {
  clearMarker();
  map?.destroy();
  map = null;
  marker = null;
  AMap = null;
});
</script>

<template>
  <div class="map-picker">
    <div v-if="keyReady" ref="host" class="map-host" :style="{ height: mapHeight }" />
    <div v-else class="map-placeholder" :style="{ height: mapHeight }">
      {{ $t('area.mapNotConfigured') }}
    </div>
    <div v-if="loadError" class="coord-error">{{ loadError }}</div>
    <div class="coord-row">
      <el-input
        v-model="longitude"
        class="coord-input"
        :placeholder="$t('org.longitude')"
        @change="applyInput"
        @blur="applyInput"
      />
      <el-input
        v-model="latitude"
        class="coord-input"
        :placeholder="$t('org.latitude')"
        @change="applyInput"
        @blur="applyInput"
      />
    </div>
    <div v-if="coordError" class="coord-error">{{ coordError }}</div>
    <div class="coord-tip">{{ $t('org.locationTip') }}</div>
  </div>
</template>

<style scoped>
.map-picker { width: 100%; }
.map-host { width: 100%; border-radius: 6px; overflow: hidden; background: #e8eaed; }
.map-placeholder {
  display: flex; align-items: center; justify-content: center;
  border: 1px dashed #dcdfe6; border-radius: 6px; color: #909399; font-size: 13px;
}
.coord-row { display: flex; gap: 8px; margin-top: 8px; }
.coord-input { flex: 1; }
.coord-error { margin-top: 6px; color: #f56c6c; font-size: 12px; }
.coord-tip { margin-top: 4px; color: #909399; font-size: 12px; }
</style>
