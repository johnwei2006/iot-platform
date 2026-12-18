<script setup lang="ts">
import type { CockpitMetric, CockpitStats } from '../cockpit-types';

defineProps<{
  variant: 'metrics' | 'stats';
  metrics: CockpitMetric[];
  stats: CockpitStats;
  loading?: boolean;
}>();

const ICON_PATHS: Record<string, string> = {
  thermometer: 'M14 14.76V5a2 2 0 0 0-4 0v9.76a4 4 0 1 0 4 0Z',
  droplet: 'M12 2.7s6 6.2 6 10.3a6 6 0 0 1-12 0C6 8.9 12 2.7 12 2.7Z',
  sun: 'M12 4V2m0 20v-2M4 12H2m20 0h-2M5.6 5.6 4.2 4.2m15.6 15.6-1.4-1.4M18.4 5.6l1.4-1.4M4.2 19.8l1.4-1.4M12 7a5 5 0 1 0 0 10 5 5 0 0 0 0-10Z',
  gauge: 'M4 18a8 8 0 1 1 16 0M12 14l4-4',
  compass: 'M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20Zm4 4-2.5 6.5L7 16l2.5-6.5L16 6Z',
  wind: 'M3 8h11a3 3 0 1 0-3-3M3 12h15a3 3 0 1 1-3 3M3 16h8',
  'cloud-rain': 'M6 16a4 4 0 0 1 .6-7.9A6 6 0 0 1 18 9a3.5 3.5 0 0 1 0 7H6Zm3 3-1 3m6-3-1 3',
};

function iconPath(icon: string): string {
  return ICON_PATHS[icon] || ICON_PATHS.gauge;
}
</script>

<template>
  <div v-if="variant === 'metrics'" class="cockpit-metrics">
    <div v-for="metric in metrics" :key="metric.key" class="cockpit-metric">
      <svg class="cockpit-metric__icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6">
        <path :d="iconPath(metric.icon)" />
      </svg>
      <div class="cockpit-metric__body">
        <span class="cockpit-metric__label">{{ metric.label }}</span>
        <span class="cockpit-metric__value">{{ metric.value }}<small>{{ metric.unit }}</small></span>
        <span class="cockpit-metric__code">{{ metric.code || '实时传感器' }}</span>
      </div>
    </div>
  </div>
  <aside v-else class="cockpit-side">
    <section class="cockpit-panel">
      <div class="cockpit-panel__title">设备类型</div>
      <div class="cockpit-panel__body cockpit-grid-2">
        <div class="cockpit-tile"><span class="cockpit-tile__value">{{ stats.gatewayCount }}</span><span class="cockpit-tile__label">网关</span></div>
        <div class="cockpit-tile"><span class="cockpit-tile__value">{{ stats.nodeCount }}</span><span class="cockpit-tile__label">节点</span></div>
        <div class="cockpit-tile"><span class="cockpit-tile__value">{{ stats.sensorCount }}</span><span class="cockpit-tile__label">监测设备</span></div>
        <div class="cockpit-tile"><span class="cockpit-tile__value">{{ stats.controlDeviceCount }}</span><span class="cockpit-tile__label">控制设备</span></div>
      </div>
    </section>
    <section class="cockpit-panel">
      <div class="cockpit-panel__title">设备在线数量</div>
      <div class="cockpit-panel__body">
        <div class="cockpit-online-row"><span>在线网关</span><strong>{{ stats.onlineGateway }}</strong></div>
        <div class="cockpit-online-row"><span>在线节点</span><strong>{{ stats.onlineNode }}</strong></div>
      </div>
    </section>
    <section class="cockpit-panel">
      <div class="cockpit-panel__title">传感器数据</div>
      <div class="cockpit-panel__body cockpit-grid-2">
        <div class="cockpit-tile"><span class="cockpit-tile__value">{{ stats.sensorCount }}</span><span class="cockpit-tile__label">传感器</span></div>
        <div class="cockpit-tile"><span class="cockpit-tile__value">{{ stats.equipmentCount }}</span><span class="cockpit-tile__label">装备</span></div>
        <div class="cockpit-tile"><span class="cockpit-tile__value">{{ stats.areaCount }}</span><span class="cockpit-tile__label">区域</span></div>
        <div class="cockpit-tile"><span class="cockpit-tile__value">{{ loading ? '…' : '100%' }}</span><span class="cockpit-tile__label">数据覆盖</span></div>
      </div>
    </section>
  </aside>
</template>
