<script setup lang="ts">
import { computed, ref, useId } from 'vue';
import { useI18n } from 'vue-i18n';
import type { FertDeviceKey, FertDeviceSlot, FertHmiModel, FertSensorKey, FertSensorSlot } from './fertilizer-utils';

const props = defineProps<{
  model: FertHmiModel;
  canControl: boolean;
  refreshing: boolean;
  refreshFailed: boolean;
}>();
const emit = defineEmits<{
  refresh: [];
  'toggle-device': [slot: FertDeviceSlot];
  'open-level': [];
  'open-history': [slot: FertSensorSlot];
}>();

const { t } = useI18n();
const uid = useId();
const zoom = ref(false);
const devices = computed(() => Object.values(props.model.devices));
const sensors = computed(() => Object.values(props.model.sensors));
const liveCount = computed(() => sensors.value.filter(s => s.online).length);
const valveOpen = computed(() => props.model.valveOpening === null
  ? props.model.devices.fertValve.online && props.model.devices.fertValve.on
  : props.model.valveOpening > 0);

const meters: { key: FertSensorKey; x: number; y: number; label: string }[] = [
  { key: 'ec', x: 24, y: 287, label: 'EC' },
  { key: 'ph', x: 24, y: 381, label: 'pH' },
  { key: 'instantFlow', x: 523, y: 45, label: 'instantFlow' },
  { key: 'totalFlow', x: 710, y: 45, label: 'totalFlow' },
  { key: 'opening', x: 655, y: 185, label: 'openingSensor' },
];
const deviceLabels: { key: FertDeviceKey; x: number; y: number }[] = [
  { key: 'waterValve', x: 111, y: 212 },
  { key: 'stirMotor', x: 322, y: 38 },
  { key: 'fertPump', x: 550, y: 454 },
  { key: 'fertValve', x: 736, y: 454 },
];

function valueText(slot: FertSensorSlot): string {
  if (slot.value === null || !slot.online) return '--';
  return Number.isInteger(slot.value) ? String(slot.value) : slot.value.toFixed(2);
}

function readingSize(slot: FertSensorSlot): number {
  const width = 136 - slot.unit.length * 7;
  return Math.max(12, Math.min(23, Math.floor(width / (valueText(slot).length * .63))));
}

function enabled(slot: FertDeviceSlot): boolean {
  return props.canControl && !!slot.row?.entity && slot.online && !slot.applying;
}

function toggle(slot: FertDeviceSlot): void {
  if (enabled(slot)) emit('toggle-device', slot);
}

function history(slot: FertSensorSlot): void {
  if (slot.row?.entity) emit('open-history', slot);
}

function buttonAttrs(label: string, available: boolean, activate: () => void) {
  if (!available) return {};
  return {
    'aria-label': label, role: 'button', tabindex: 0, onClick: activate,
    onKeydown(event: KeyboardEvent) {
      if (event.key !== 'Enter' && event.key !== ' ') return;
      event.preventDefault();
      if (!event.repeat) activate();
    },
  };
}

function deviceAttrs(key: FertDeviceKey) {
  const slot = props.model.devices[key];
  const action = t(slot.on ? 'control.statusOff' : 'control.statusOn');
  return { ...buttonAttrs(`${slot.name} · ${action}`, enabled(slot), () => toggle(slot)), 'data-device': key };
}

function meterAttrs(slot: FertSensorSlot) {
  return buttonAttrs(`${slot.name} · ${t('equipment.historyTitle')}`, !!slot.row?.entity, () => history(slot));
}
</script>

<template>
  <div class="fert-hmi-shell">
    <header class="fh-toolbar">
      <svg class="fh-brand" viewBox="0 0 36 36" aria-hidden="true">
        <path d="M18 3C14 10 6 16 6 23a12 12 0 0 0 24 0C30 16 22 10 18 3Z" fill="#27c0ab"/>
        <path d="M11 20q6 0 7 7 0-11 9-12-1 13-9 14-6-1-7-9" fill="white"/>
      </svg>
      <div class="fh-heading">
        <strong>{{ model.equipmentName }}</strong>
        <small>{{ $t('equipment.fertHmi.title') }} · {{ model.equipmentCode }} · {{ model.classCode }}</small>
      </div>
      <div class="fh-refresh">
        <span v-if="refreshFailed" class="fh-warning" role="alert">{{ $t('equipment.loadFailed') }}</span>
        <span>{{ $t('equipment.lastRefresh') }} {{ model.lastRefresh || '--' }}</span>
        <button type="button" :disabled="refreshing" @click="emit('refresh')">
          <svg viewBox="0 0 20 20" aria-hidden="true" :class="{ 'fh-spin': refreshing }">
            <path d="M17 9a7 7 0 1 0-1.4 5M17 3v6h-6" fill="none" stroke="currentColor" stroke-width="2"/>
          </svg>{{ $t('common.refresh') }}
        </button>
      </div>
    </header>

    <div class="fh-layout">
      <section class="fh-card fh-process">
        <div class="fh-section">
          <h3>{{ $t('equipment.fertHmi.diagramTitle') }}</h3>
          <div class="fh-legend">
            <span><i class="water"/>{{ $t('equipment.fertHmi.legendWater') }}</span>
            <span><i class="mix"/>{{ $t('equipment.fertHmi.legendFert') }}</span>
            <span><i/>{{ $t('equipment.fertHmi.legendOff') }}</span>
          </div>
          <button class="fh-zoom" type="button" :aria-pressed="zoom" @click="zoom = !zoom">{{ zoom ? '−' : '+' }} {{ zoom ? '1×' : '2×' }}</button>
        </div>
        <div class="fh-drawing" :class="{ expanded: zoom }">
          <svg viewBox="0 0 920 530" :aria-label="$t('equipment.fertHmi.diagramTitle')" role="group">
            <defs>
              <linearGradient :id="uid + '-steel'">
                <stop stop-color="#627991"/><stop offset=".17" stop-color="#c4d4e0"/>
                <stop offset=".4" stop-color="#f5f9fb"/><stop offset=".76" stop-color="#afc2d4"/>
                <stop offset="1" stop-color="#617b92"/>
              </linearGradient>
              <linearGradient :id="uid + '-tank'">
                <stop stop-color="#bccfdd"/><stop offset=".14" stop-color="#f8fcfe"/>
                <stop offset=".38" stop-color="#fff"/><stop offset=".78" stop-color="#e8f2f7"/>
                <stop offset="1" stop-color="#b8cddc"/>
              </linearGradient>
              <linearGradient :id="uid + '-motor'">
                <stop stop-color="#172f49"/><stop offset=".4" stop-color="#405e7d"/>
                <stop offset="1" stop-color="#122a44"/>
              </linearGradient>
              <g :id="uid + '-valve'">
                <path d="M-30-22 0 0-30 22ZM30-22 0 0 30 22Z" fill="#fff" stroke="currentColor" stroke-width="4" stroke-linejoin="round"/>
                <path d="M-23-10 23 10V-10L-23 10Z" fill="currentColor"/>
                <circle r="7" fill="#f4fbff" stroke="currentColor" stroke-width="3"/>
                <path d="M-36-15v30M36-15v30" stroke="#466078" stroke-width="6"/>
              </g>
            </defs>

            <!-- 补水、混合液分别按阀状态和流量计反馈着色。 -->
            <g v-for="pipe in [
              { kind: 'water', active: model.waterFlow, d: 'M24 166 H234 Q250 166 250 182 V218' },
              { kind: 'mix', active: model.mixFlow, d: 'M420 378 H894' },
            ]" :key="pipe.kind" :class="['fh-pipe', pipe.kind, { flowing: pipe.active }]">
              <path :d="pipe.d" stroke="#9bb0c4" stroke-width="20"/>
              <path :d="pipe.d" stroke="currentColor" stroke-width="16"/>
              <path :d="pipe.d" stroke="white" opacity=".22" stroke-width="8"/>
              <path v-if="pipe.active" class="fh-stream" :d="pipe.d"/>
            </g>
            <path d="m36 159 9 7-9 7m840 202 9 7-9 7" fill="none" stroke="#fff" stroke-width="3"/>
            <text x="111" y="76" text-anchor="middle" class="fh-caption">{{ $t('equipment.fertHmi.legendWater') }}</text>
            <text x="892" y="327" text-anchor="end" class="fh-caption">{{ $t('equipment.fertHmi.legendFert') }}</text>

            <g v-bind="deviceAttrs('waterValve')" transform="translate(111 166)" :class="['fh-hardware', { active: model.waterFlow }]">
              <path d="M0-14V-38" stroke="#41576f" stroke-width="7"/>
              <rect x="-24" y="-70" width="48" height="39" rx="6" fill="currentColor" stroke="#365975" stroke-width="2"/>
              <rect x="-17" y="-63" width="34" height="16" rx="3" fill="#16344e"/>
              <circle cx="0" cy="-55" r="4" :fill="model.waterFlow ? '#70ffd5' : '#acbdcc'"/>
              <use :href="'#' + uid + '-valve'"/>
            </g>

            <!-- 单只施肥桶。无液位测点，桶内仅渲染搅拌机构，不以阀开度代替液位。 -->
            <g data-part="tank">
              <ellipse cx="322" cy="470" rx="128" ry="16" fill="#d5e2ec" opacity=".6"/>
              <path d="M243 428v41h26v-41m106 0v41h26v-41" fill="#425d75"/>
              <path d="M209 213H435V421C435 466 209 466 209 421Z" :fill="`url(#${uid}-tank)`" stroke="#637f98" stroke-width="2.5"/>
              <path d="M210 252c32 22 192 22 224 0M210 406c32 22 192 22 224 0" fill="none" stroke="#9bb4c9" stroke-width="3"/>
              <path d="M210 255c32 22 192 22 224 0M210 409c32 22 192 22 224 0" fill="none" stroke="white" stroke-width="2"/>
              <path d="M225 230V405" stroke="white" stroke-width="6" opacity=".65"/>
              <path d="M203 206Q322 166 441 206V225Q322 261 203 225Z" :fill="`url(#${uid}-motor)`"/>
              <ellipse cx="322" cy="206" rx="119" ry="18" fill="#718da7" stroke="#405d75" stroke-width="3"/>
              <ellipse cx="322" cy="205" rx="104" ry="12" fill="#506c87"/>
              <path d="M238 202h24m-24-8h24" stroke="#273e56" stroke-width="6"/>
              <rect x="429" y="358" width="13" height="40" rx="3" fill="#49657c"/>
              <rect x="446" y="363" width="7" height="30" fill="#73899e"/>
            </g>
            <g v-bind="deviceAttrs('stirMotor')" :class="['fh-hardware', { active: model.stirRunning }]">
              <rect x="289" y="86" width="66" height="85" rx="11" :fill="`url(#${uid}-motor)`" stroke="#17314d" stroke-width="2"/>
              <path v-for="n in 7" :key="n" :d="`M${290 + n * 8} 100v51`" stroke="#708ba6" stroke-width="3"/>
              <rect x="283" y="159" width="78" height="16" rx="4" fill="currentColor"/>
              <rect x="306" y="175" width="32" height="29" :fill="`url(#${uid}-steel)`"/>
              <path d="M290 203h64" stroke="#193650" stroke-width="8"/>
              <circle cx="322" cy="125" r="16" fill="#18334e" stroke="currentColor" stroke-width="3"/>
              <text x="322" y="131" fill="white" font-size="17" text-anchor="middle" font-weight="bold">M</text>
              <rect x="318" y="208" width="8" height="185" :fill="`url(#${uid}-steel)`"/>
              <g :class="{ 'fh-stir': model.stirRunning }">
                <path d="M322 383q-68-35-70-8t70 8q68 35 70 8t-70-8" fill="currentColor" stroke="#345e71" stroke-width="2"/>
                <path d="M258 373l128 20" stroke="#fff" stroke-width="3" opacity=".55"/>
              </g>
              <rect x="313" y="371" width="18" height="25" rx="5" fill="#39546c"/>
              <g v-if="model.stirRunning" class="fh-vortex">
                <ellipse cx="322" cy="378" rx="87" ry="21"/>
                <ellipse cx="322" cy="387" rx="94" ry="24"/>
              </g>
            </g>
            <rect x="259" y="285" width="126" height="48" rx="7" fill="#f7fbfe" stroke="#abc0d1"/>
            <text x="322" y="306" text-anchor="middle" class="fh-label">{{ $t('equipment.fertHmi.tank') }}</text>
            <text x="322" y="323" text-anchor="middle" class="fh-tag">TANK 01</text>

            <!-- 立式施肥泵，只有设备反馈运行时才旋转。 -->
            <g v-bind="deviceAttrs('fertPump')" transform="translate(550 378)" :class="['fh-hardware', { active: model.pumpRunning }]">
              <path d="M-47 47H47M-29 30V48M29 30V48" stroke="#354e64" stroke-width="9"/>
              <rect x="-27" y="-128" width="54" height="104" :fill="`url(#${uid}-steel)`" stroke="#49647c" stroke-width="2"/>
              <path v-for="n in 5" :key="n" :d="`M-28 ${-128 + n * 16}h56`" stroke="#698199" stroke-width="3"/>
              <rect x="-34" y="-197" width="68" height="70" rx="9" :fill="`url(#${uid}-motor)`"/>
              <path v-for="n in 7" :key="n" :d="`M${-32 + n * 8} -186v45`" stroke="#68829b" stroke-width="3"/>
              <rect x="-36" y="-134" width="72" height="19" rx="4" fill="#eb8839"/>
              <rect x="-34" y="-48" width="68" height="15" rx="3" fill="#344f68"/>
              <path d="M-48-18v36M48-18v36" stroke="#395068" stroke-width="8"/>
              <circle r="40" fill="currentColor" stroke="#25445d" stroke-width="4"/>
              <circle r="30" fill="#f5fbfe"/>
              <g :class="{ 'fh-spin': model.pumpRunning }">
                <path v-for="n in 5" :key="n" :transform="`rotate(${n * 72})`" d="M-3 0Q-20-16-2-25Q-5-11 6-5Z" fill="currentColor"/>
                <circle r="7" fill="#27455c"/>
              </g>
            </g>

            <!-- 图中保留开关；开度设置仍经设备面板进入 LEVEL 对话框。 -->
            <g v-bind="deviceAttrs('fertValve')" transform="translate(736 378)" :class="['fh-hardware', { active: valveOpen }]">
              <path d="M0-70V-14" stroke="#486079" stroke-width="9"/>
              <rect x="-34" y="-92" width="68" height="53" rx="7" :fill="`url(#${uid}-motor)`" stroke="#243f59" stroke-width="2"/>
              <rect x="-25" y="-82" width="50" height="22" rx="3" fill="#10283c"/>
              <rect v-if="model.valveOpening !== null" x="-23" y="-80" :width="46 * model.valveOpening / 100" height="18" rx="2" fill="#35d4ae"/>
              <path d="M-23-50H23" stroke="currentColor" stroke-width="5"/>
              <use :href="'#' + uid + '-valve'"/>
            </g>

            <!-- 传感器读数与设备开关分离，点击仪表只查对应测点历史。 -->
            <path d="M173 324H231M173 418H231M736 260V286M604 120V144H837V363M791 120V144" class="fh-wire"/>
            <g v-for="y in [324, 418]" :key="y">
              <rect x="197" :y="y - 9" width="22" height="18" rx="3" fill="#45617a"/>
              <rect x="219" :y="y - 5" width="23" height="10" rx="3" fill="#8f8cc5"/>
            </g>
            <circle cx="837" cy="378" r="19" fill="white" stroke="#466178" stroke-width="3"/>
            <path d="M825 378h6l4-9 5 18 4-9h5" stroke="#078a81" stroke-width="2.5" fill="none"/>
            <g v-for="m in meters" :key="m.key" v-bind="meterAttrs(model.sensors[m.key])"
              :data-sensor="m.key" :transform="`translate(${m.x} ${m.y})`" class="fh-meter">
              <title>{{ model.sensors[m.key].name }} · {{ model.sensors[m.key].code }}</title>
              <rect width="162" height="75" rx="9" fill="#173653" stroke="#436883" stroke-width="1.5"/>
              <circle cx="15" cy="20" r="4" :fill="model.sensors[m.key].online ? '#51daba' : '#849bae'"/>
              <text x="27" y="25" fill="#c8deef" font-size="13">{{ m.key === 'ec' || m.key === 'ph' ? m.label : $t('equipment.fertHmi.' + m.label) }}</text>
              <path v-if="model.sensors[m.key].row?.entity" d="M130 26l6-7 5 3 9-10" fill="none" stroke="#8fb3cc" stroke-width="2"/>
              <text x="12" y="57" class="fh-reading" :font-size="readingSize(model.sensors[m.key])">
                {{ valueText(model.sensors[m.key]) }}
                <tspan font-size="12" fill="#b1cadf">{{ model.sensors[m.key].unit }}</tspan>
              </text>
            </g>
            <g v-for="label in deviceLabels" :key="label.key" :transform="`translate(${label.x} ${label.y})`" text-anchor="middle">
              <text class="fh-label">{{ $t('equipment.fertHmi.' + label.key) }}</text>
              <rect x="-47" y="9" width="94" height="25" rx="12.5" :class="['fh-chip', { on: model.devices[label.key].online && model.devices[label.key].on }]"/>
              <text y="26" class="fh-state">{{ model.devices[label.key].applying ? '…' : model.devices[label.key].status }}</text>
            </g>
          </svg>
        </div>
      </section>

      <aside class="fh-panel">
        <section class="fh-card">
          <div class="fh-section">
            <h3>{{ $t('equipment.fertHmi.deviceSection') }}</h3>
            <span class="fh-access">{{ canControl ? $t('equipment.fertHmi.controllable') : $t('equipment.fertHmi.readOnly') }}</span>
          </div>
          <div v-for="slot in devices" :key="slot.key" class="fh-row" :data-control="slot.key">
            <i :class="['fh-dot', { on: slot.on && slot.online }]"/>
            <div class="fh-info" :title="[slot.name, slot.partName, slot.code].filter(Boolean).join(' · ')">
              <strong>{{ slot.name }}</strong>
              <small>{{ [slot.partName, slot.code].filter(Boolean).join(' · ') || $t('equipment.fertHmi.notConfigured') }}</small>
            </div>
            <span class="fh-status">{{ slot.applying ? $t('common.loading') : slot.status }}</span>
            <button v-if="canControl && slot.row?.entity" type="button" :disabled="!enabled(slot)"
              @click="slot.key === 'fertValve' ? emit('open-level') : toggle(slot)">
              {{ slot.key === 'fertValve' ? $t('equipment.levelTitle') : $t(slot.on ? 'control.statusOff' : 'control.statusOn') }}
            </button>
          </div>
        </section>
        <section class="fh-card">
          <div class="fh-section">
            <h3>{{ $t('equipment.fertHmi.sensorSection') }}</h3>
            <span class="fh-count">{{ liveCount }} / {{ sensors.length }} {{ $t('equipment.fertHmi.online') }}</span>
          </div>
          <button v-for="slot in sensors" :key="slot.key" type="button" class="fh-row fh-sensor"
            :disabled="!slot.row?.entity" :title="$t('equipment.historyTitle')" @click="history(slot)">
            <span class="fh-info" :title="[slot.name, slot.partName, slot.code].filter(Boolean).join(' · ')">
              <strong>{{ slot.name }}</strong>
              <small>{{ [slot.partName, slot.code].filter(Boolean).join(' · ') || $t('equipment.fertHmi.notConfigured') }}</small>
            </span>
            <span class="fh-value">{{ valueText(slot) }} <small>{{ slot.unit }}</small></span>
            <svg v-if="slot.row?.entity" width="18" height="18" viewBox="0 0 18 18" aria-hidden="true">
              <path d="M2 2V16H17M5 11l4-5 3 2 4-5" stroke="currentColor" stroke-width="1.5" fill="none"/>
            </svg>
          </button>
          <div v-if="model.extraSensors.length || model.extraDevices.length" class="fh-extra">
            {{ $t('equipment.fertHmi.extraMembers') }}：{{ model.extraSensors.length + model.extraDevices.length }}
          </div>
        </section>
      </aside>
    </div>
  </div>
</template>
