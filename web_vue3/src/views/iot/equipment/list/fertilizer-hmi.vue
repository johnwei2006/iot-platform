<script setup lang="ts">
import { computed } from 'vue';
import type { FertDeviceSlot, FertHmiModel, FertSensorSlot } from './fertilizer-utils';

const props = defineProps<{ model: FertHmiModel; canControl: boolean }>();
const emit = defineEmits<{
  refresh: [];
  'toggle-device': [slot: FertDeviceSlot];
  'open-level': [];
  'open-history': [slot: FertSensorSlot];
}>();

function valueText(slot: FertSensorSlot): string {
  if (slot.value === null || !slot.online) return '--';
  return Number.isInteger(slot.value) ? String(slot.value) : slot.value.toFixed(2);
}

function toggle(slot: FertDeviceSlot): void {
  if (slot.row?.entity) emit('toggle-device', slot);
}

function history(slot: FertSensorSlot): void {
  if (slot.row?.entity) emit('open-history', slot);
}

const tankLevel = computed(() => {
  const raw = props.model.devices.fertValve.opening;
  if (raw === null || raw === undefined) return null;
  const value = Math.max(0, Math.min(100, Number(raw)));
  return Number.isFinite(value) ? value : null;
});
const tankLevelText = computed(() => tankLevel.value === null ? '--' : `${Math.round(tankLevel.value!)}%`);
// 桶内液面：tankLevel=100 时接近桶顶，0 时到底部；液体高度按桶身内部可用高度映射。
const liquidTop = computed(() => 336 - (tankLevel.value ?? 0) / 100 * 180);
const liquidHeight = computed(() => (tankLevel.value ?? 0) / 100 * 180);
</script>

<template>
  <div class="fert-hmi-shell">
    <div class="fh-toolbar">
      <div class="fh-toolbar-title">
        {{ model.equipmentName }}
        <small>{{ $t('equipment.fertHmi.toolbarTitle') }} · {{ model.equipmentCode }} · {{ model.classCode }}</small>
      </div>
      <div class="fh-toolbar-right">
        <span class="fh-pill" :class="model.sensors.ec.online ? 'online' : 'offline'">
          {{ $t(model.sensors.ec.online ? 'equipment.fertHmi.online' : 'equipment.fertHmi.offline') }}
        </span>
        <span>{{ $t('equipment.lastRefresh') }}: {{ model.lastRefresh || '--' }}</span>
        <button type="button" class="fh-mini-btn" @click="emit('refresh')">{{ $t('common.refresh') }}</button>
      </div>
    </div>

    <div class="fh-bezel">
      <div class="fh-screen">
        <div class="fh-screen-header">
          <div>
            <span class="fh-badge">FERT-1</span>
            <span class="fh-title">{{ $t('equipment.fertHmi.title') }}</span>
            <span class="fh-subtitle">{{ $t('equipment.fertHmi.subtitle') }}</span>
          </div>
          <div class="fh-screen-pills">
            <span class="fh-pill info">{{ $t('equipment.fertHmi.live') }}</span>
            <span class="fh-pill online">{{ canControl ? $t('equipment.fertHmi.controllable') : $t('equipment.fertHmi.readOnly') }}</span>
          </div>
        </div>

        <div class="fh-main">
          <section class="fh-card fh-proc-card">
            <div class="fh-card-head">
              <span class="fh-card-title">{{ $t('equipment.fertHmi.diagramTitle') }}</span>
              <span class="fh-legend">
                <span><i style="background:#0284c7" />{{ $t('equipment.fertHmi.legendWater') }}</span>
                <span><i style="background:#10b981" />{{ $t('equipment.fertHmi.legendFert') }}</span>
                <span><i style="background:#cbd5e1" />{{ $t('equipment.fertHmi.legendOff') }}</span>
              </span>
            </div>
            <div class="fh-statusbar">{{ $t('equipment.fertHmi.statusHint') }}</div>
            <div class="fh-svg-wrap">
              <svg viewBox="0 0 820 430" role="img" :aria-label="$t('equipment.fertHmi.diagramTitle')">
                <defs>
                  <linearGradient id="fh-liquid-gradient" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="0%" stop-color="#6ee7b7" />
                    <stop offset="100%" stop-color="#059669" />
                  </linearGradient>
                  <linearGradient id="fh-tank-body" x1="0" y1="0" x2="1" y2="0">
                    <stop offset="0%" stop-color="#e8f0f6" />
                    <stop offset="18%" stop-color="#ffffff" />
                    <stop offset="82%" stop-color="#ffffff" />
                    <stop offset="100%" stop-color="#dbe6f0" />
                  </linearGradient>
                  <clipPath id="fh-tank-clip">
                    <rect x="292" y="150" width="196" height="186" rx="14" />
                  </clipPath>
                </defs>

                <!-- 水流管道：深蓝管壁 + 内部横向短划虚线（参考样式） -->
                <path :class="['fh-pipe', 'water', { flowing: model.waterFlow }]" d="M20 225 H292" />
                <path :class="['fh-pipe-dash', { flowing: model.waterFlow }]" d="M20 225 H292" />
                <path :class="['fh-pipe', 'mix', { flowing: model.mixFlow }]" d="M488 225 H790" />
                <path :class="['fh-pipe-dash', { flowing: model.mixFlow }]" d="M488 225 H790" />
                <path class="fh-pipe water" d="M390 120 V100" />
                <path class="fh-pipe-dash" d="M390 120 V100" />

                <g :class="['fh-clickable', model.devices.waterValve.on ? 'fh-device-on' : 'fh-device-off']" @click="toggle(model.devices.waterValve)">
                  <rect x="104" y="194" width="64" height="62" rx="8" fill="#fff" stroke="currentColor" stroke-width="2" />
                  <path d="M120 210 L150 225 L120 240 Z" fill="currentColor" />
                  <path d="M152 210 L122 225 L152 240 Z" fill="currentColor" />
                  <text x="136" y="275" text-anchor="middle" class="fh-svg-text">{{ $t('equipment.fertHmi.waterValve') }}</text>
                  <text x="136" y="292" text-anchor="middle" class="fh-svg-sub">{{ model.devices.waterValve.status }}</text>
                </g>

                <!-- 圆柱施肥桶（参考：桶盖 + 搅拌电机 M/V7 + 液位 + 桨叶 + 侧接口） -->
                <g :class="['fh-clickable', model.devices.stirMotor.on ? 'fh-device-on' : 'fh-device-off']" @click="toggle(model.devices.stirMotor)">
                  <rect x="360" y="40" width="60" height="40" rx="7" fill="#475569" stroke="#334155" stroke-width="2" />
                  <text x="390" y="68" text-anchor="middle" fill="#fff" font-size="24" font-weight="800">M</text>
                  <text x="390" y="32" text-anchor="middle" class="fh-svg-sub">V7 {{ $t('equipment.fertHmi.stirMotor') }}</text>
                  <g :class="{ 'fh-spin': model.stirRunning }">
                    <circle cx="390" cy="92" r="14" fill="none" stroke="currentColor" stroke-width="3" />
                    <path d="M390 78 V106 M376 92 H404" stroke="currentColor" stroke-width="3" />
                  </g>
                </g>

                <!-- 桶盖 -->
                <rect x="284" y="138" width="212" height="20" rx="8" fill="#334155" />
                <rect x="292" y="142" width="196" height="7" rx="3.5" fill="#64748b" />
                <!-- 桶身 -->
                <rect x="292" y="150" width="196" height="186" rx="14" fill="url(#fh-tank-body)" stroke="#94a3b8" stroke-width="3" />
                <!-- 液体（按液位裁剪） -->
                <g clip-path="url(#fh-tank-clip)">
                  <rect :class="['fh-liquid', model.mixFlow ? 'fh-liquid-flow' : 'fh-liquid-still']"
                    x="292" :y="liquidTop" width="196" :height="liquidHeight" />
                  <path :class="['fh-liquid-surface', { flowing: model.mixFlow }]"
                    :d="`M292 ${liquidTop} Q320 ${liquidTop - 5} 348 ${liquidTop} T404 ${liquidTop} T460 ${liquidTop} T488 ${liquidTop}`" />
                  <!-- 刻度线 -->
                  <g class="fh-tick">
                    <line x1="300" y1="170" x2="316" y2="170" /><line x1="300" y1="215" x2="310" y2="215" />
                    <line x1="300" y1="260" x2="316" y2="260" /><line x1="300" y1="305" x2="310" y2="305" />
                  </g>
                  <!-- 中心搅拌桨 -->
                  <g :class="{ 'fh-spin': model.stirRunning }">
                    <ellipse cx="390" cy="322" rx="58" ry="11" fill="#0f766e" opacity=".85" />
                    <ellipse cx="390" cy="318" rx="58" ry="9" fill="#134e4a" />
                  </g>
                </g>
                <!-- 桶体高光/边框 -->
                <path d="M306 160 V326" stroke="#ffffff" stroke-width="4" opacity=".55" stroke-linecap="round" />
                <!-- 右侧红色进液口 -->
                <circle cx="486" cy="182" r="8" fill="#ef4444" stroke="#b91c1c" stroke-width="2" />
                <path d="M486 182 H504" stroke="#ef4444" stroke-width="5" stroke-linecap="round" />
                <!-- 桶内液位文字 -->
                <text x="390" y="238" text-anchor="middle" class="fh-tank-title">{{ $t('equipment.fertHmi.tank') }}</text>
                <text x="390" y="270" text-anchor="middle" class="fh-tank-level">{{ $t('equipment.fertHmi.level') }} {{ tankLevelText }}</text>

                <g @click="history(model.sensors.ec)" class="fh-clickable">
                  <rect x="300" y="298" width="78" height="32" rx="8" fill="rgba(239,246,255,.94)" stroke="#93c5fd" />
                  <text x="339" y="312" text-anchor="middle" class="fh-svg-sub">EC</text>
                  <text x="339" y="326" text-anchor="middle" class="fh-svg-num">{{ valueText(model.sensors.ec) }}</text>
                </g>
                <g @click="history(model.sensors.ph)" class="fh-clickable">
                  <rect x="402" y="298" width="78" height="32" rx="8" fill="rgba(239,246,255,.94)" stroke="#93c5fd" />
                  <text x="441" y="312" text-anchor="middle" class="fh-svg-sub">pH</text>
                  <text x="441" y="326" text-anchor="middle" class="fh-svg-num">{{ valueText(model.sensors.ph) }}</text>
                </g>

                <g :class="['fh-clickable', model.devices.fertPump.on ? 'fh-device-on' : 'fh-device-off']" @click="toggle(model.devices.fertPump)">
                  <circle cx="585" cy="225" r="32" fill="#fff" stroke="currentColor" stroke-width="3" />
                  <g :class="{ 'fh-spin': model.pumpRunning }">
                    <path d="M585 203 L602 238 L568 238 Z" fill="currentColor" />
                  </g>
                  <text x="585" y="278" text-anchor="middle" class="fh-svg-text">{{ $t('equipment.fertHmi.fertPump') }}</text>
                  <text x="585" y="295" text-anchor="middle" class="fh-svg-sub">{{ model.devices.fertPump.status }}</text>
                </g>

                <g :class="['fh-clickable', model.devices.fertValve.on ? 'fh-device-on' : 'fh-device-off']" @click="toggle(model.devices.fertValve)">
                  <rect x="662" y="195" width="62" height="60" rx="8" fill="#fff" stroke="currentColor" stroke-width="2" />
                  <path d="M676 210 L708 225 L676 240 Z" fill="currentColor" />
                  <path d="M708 210 L676 225 L708 240 Z" fill="currentColor" />
                  <text x="693" y="275" text-anchor="middle" class="fh-svg-text">{{ $t('equipment.fertHmi.fertValve') }}</text>
                  <text x="693" y="292" text-anchor="middle" class="fh-svg-sub">{{ model.devices.fertValve.opening ?? model.devices.fertValve.status }}</text>
                </g>
                <g @click="history(model.sensors.opening)" class="fh-clickable">
                  <rect x="650" y="312" width="88" height="40" rx="8" fill="#fff" stroke="#93c5fd" />
                  <text x="694" y="328" text-anchor="middle" class="fh-svg-sub">{{ $t('equipment.fertHmi.openingSensor') }}</text>
                  <text x="694" y="346" text-anchor="middle" class="fh-svg-num">{{ valueText(model.sensors.opening) }}</text>
                </g>

                <g @click="history(model.sensors.instantFlow)" class="fh-clickable">
                  <rect x="744" y="128" width="68" height="42" rx="8" fill="#fff" stroke="#93c5fd" />
                  <text x="778" y="144" text-anchor="middle" class="fh-svg-sub">{{ $t('equipment.fertHmi.instantFlow') }}</text>
                  <text x="778" y="162" text-anchor="middle" class="fh-svg-num">{{ valueText(model.sensors.instantFlow) }}</text>
                </g>
                <g @click="history(model.sensors.totalFlow)" class="fh-clickable">
                  <rect x="744" y="286" width="68" height="42" rx="8" fill="#fff" stroke="#93c5fd" />
                  <text x="778" y="302" text-anchor="middle" class="fh-svg-sub">{{ $t('equipment.fertHmi.totalFlow') }}</text>
                  <text x="778" y="320" text-anchor="middle" class="fh-svg-num">{{ valueText(model.sensors.totalFlow) }}</text>
                </g>
              </svg>
            </div>
          </section>

          <aside class="fh-card fh-ctrl-card">
            <div class="fh-section-title">{{ $t('equipment.fertHmi.deviceSection') }}<span>{{ canControl ? $t('equipment.fertHmi.controllable') : $t('equipment.fertHmi.readOnly') }}</span></div>
            <div v-for="slot in [model.devices.waterValve, model.devices.stirMotor, model.devices.fertPump]" :key="slot.key" class="fh-device-row">
              <span class="fh-device-icon" :class="{ on: slot.on }">{{ slot.key === 'waterValve' ? 'W' : slot.key === 'stirMotor' ? 'S' : 'P' }}</span>
              <span class="fh-device-meta">
                <span class="fh-device-name">{{ slot.name }}</span>
                <span class="fh-device-status" :class="{ on: slot.on }">{{ slot.status }}</span>
              </span>
              <button v-if="canControl && slot.row?.entity" type="button" class="fh-mini-btn" :disabled="slot.applying" @click="toggle(slot)">
                {{ slot.on ? $t('control.statusOff') : $t('control.statusOn') }}
              </button>
            </div>
            <div class="fh-device-row">
              <span class="fh-device-icon" :class="{ on: model.devices.fertValve.on }">V</span>
              <span class="fh-device-meta">
                <span class="fh-device-name">{{ model.devices.fertValve.name }}</span>
                <span class="fh-device-status" :class="{ on: model.devices.fertValve.on }">
                  {{ model.devices.fertValve.opening ?? model.devices.fertValve.status }}
                </span>
              </span>
              <button v-if="canControl && model.devices.fertValve.row?.entity" type="button" class="fh-mini-btn amber" @click="emit('open-level')">
                {{ $t('equipment.levelTitle') }}
              </button>
            </div>

            <div class="fh-section-title">{{ $t('equipment.fertHmi.sensorSection') }}<span>{{ $t('equipment.fertHmi.live') }}</span></div>
            <div class="fh-sensor-grid">
              <button v-for="slot in [model.sensors.ec, model.sensors.ph, model.sensors.instantFlow, model.sensors.totalFlow, model.sensors.opening]" :key="slot.key" type="button" class="fh-sensor-card" :disabled="!slot.row?.entity" @click="history(slot)">
                <span class="fh-sensor-name">{{ slot.name }}</span>
                <span class="fh-sensor-value">{{ valueText(slot) }}<small>{{ slot.unit }}</small></span>
                <span class="fh-sensor-code">{{ slot.code || $t('equipment.fertHmi.notConfigured') }}</span>
              </button>
            </div>
            <div v-if="model.extraSensors.length || model.extraDevices.length" class="fh-empty">
              {{ $t('equipment.fertHmi.extraMembers') }}：{{ model.extraSensors.length + model.extraDevices.length }}
            </div>
          </aside>
        </div>
      </div>
    </div>
  </div>
</template>
