<script setup lang="ts">
import { computed, useId } from 'vue';
import { useI18n } from 'vue-i18n';
import {
  formatSensor,
  type IaDeviceKey,
  type IaDeviceSlot,
  type IaHmiModel,
  type IaPartGroup,
  type IaSensorSlot,
} from './ia100g-utils';

const props = defineProps<{ model: IaHmiModel; canControl: boolean; refreshFailed?: boolean }>();
const emit = defineEmits<{
  refresh: [];
  command: [payload: { key: IaDeviceKey; action: string; value?: string }];
  'open-history': [slot: IaSensorSlot];
  'open-setpoint': [key: IaDeviceKey];
  'open-debug': [];
  'open-info': [];
  'open-part-data': [payload: { name: string; code: string; sensors: Array<{ id: string; name: string; code: string; unit: string }> }];
}>();

const SETPOINT_KEYS: IaDeviceKey[] = ['ozoneSetpoint', 'currentSetpoint', 'coolTempSetpoint'];

function send(key: IaDeviceKey, action: string, value?: string): void {
  if (!props.canControl) return;
  emit('command', { key, action, value });
}

function toggle(key: IaDeviceKey): void {
  send(key, props.model.devices[key].on ? 'OFF' : 'ON');
}

function isSetpoint(key: IaDeviceKey): boolean {
  return SETPOINT_KEYS.includes(key);
}

function history(slot: IaSensorSlot): void {
  if (slot.row?.entity) emit('open-history', slot);
}

/** 仅引用装备已有的槽位；DBD 放电室是工艺示意，不是新增的可控设备。 */
const uid = useId();
const { locale } = useI18n();
const english = computed(() => locale.value.startsWith('en'));
const equipment = computed(() => [
  { slot: props.model.devices.oxygenGen, x: 85, y: 165, labelX: 0, labelY: 91 },
  { slot: props.model.devices.ozonePower, x: 311, y: 59, labelX: -128, labelY: -6 },
  { slot: props.model.devices.cooler, x: 311, y: 275, labelX: -106, labelY: -6 },
]);
const analyzer = computed(() => props.model.sensors.ozoneConcentration);
const meters = computed(() => [
  { slot: props.model.sensors.workingCurrent, x: 462, y: 30 },
  { slot: props.model.sensors.oxygenFlow, x: 270, y: 139 },
  { slot: props.model.sensors.oxygenConcentration, x: 270, y: 194 },
  { slot: props.model.sensors.coolFlow, x: 468, y: 240 },
  { slot: props.model.sensors.coolOutTemp, x: 468, y: 314 },
  { slot: props.model.sensors.ozoneOutput, x: 842, y: 245 },
]);

function running(slot: IaDeviceSlot): boolean {
  return slot.online && slot.on;
}

function switchable(slot: IaDeviceSlot): boolean {
  return props.canControl && !!slot.row?.entity && slot.online && !slot.applying
    && (slot.key !== 'ozonePower' || slot.on || (props.model.canStart && !props.refreshFailed));
}

function measured(slot: IaSensorSlot): boolean {
  return slot.online && slot.value !== null && slot.value > 0;
}

function deviceName(slot: IaDeviceSlot) {
  if (slot.key === 'oxygenGen' && !slot.row && props.model.sensors.oxygenFlow.row) {
    return english.value ? 'Oxygen inlet' : '氧气输入';
  }
  return slot.name;
}

const cooling = computed(() => running(props.model.devices.cooler)
  && measured(props.model.sensors.coolFlow) && props.model.sensors.waterFlowSwitch.value !== 0);
const oxygen = computed(() => measured(props.model.sensors.oxygenFlow));
// 产量（g/h）不是混合气流量。联动动画只表示设备运行，不回填产量。
const outletMode = computed(() => {
  const { devices, sensors, severeAlarm } = props.model;
  if (measured(sensors.ozoneOutput)) return 'measured';
  if (props.refreshFailed || severeAlarm || (sensors.oxygenFlow.online && !oxygen.value)) return 'idle';
  const oxygenReady = devices.oxygenGen.row ? running(devices.oxygenGen) : oxygen.value;
  return oxygenReady && running(devices.ozonePower) && running(devices.cooler) ? 'linked' : 'idle';
});
const output = computed(() => outletMode.value !== 'idle');
const energized = computed(() => running(props.model.devices.ozonePower)
  && measured(props.model.sensors.workingCurrent));
const pipes = computed(() => [
  { key: 'oxygen', active: oxygen.value, d: 'M122 166 H503' },
  { key: 'outlet', active: output.value, d: 'M660 166 H1010' },
  { key: 'supply', active: cooling.value, d: 'M365 265 H557 Q568 265 568 254 V210' },
  { key: 'return', active: cooling.value, d: 'M616 210 V279 Q616 290 605 290 H365' },
]);

function svgButton(label: string, enabled: boolean, activate: () => void) {
  if (!enabled) return { 'aria-label': label };
  return {
    role: 'button', tabindex: 0, 'aria-label': label, onClick: activate,
    onKeydown(event: KeyboardEvent) {
      if (event.key !== 'Enter' && event.key !== ' ') return;
      event.preventDefault();
      if (!event.repeat) activate();
    },
  };
}

function historyButton(slot: IaSensorSlot) {
  return svgButton(slot.name, !!slot.row?.entity, () => history(slot));
}

/** 主机面板只保留风扇开关与工作电流设定，其余控制已在右侧系统卡展示 */
const hostSwitchesOf = (part: { devices: IaDeviceSlot[] }): IaDeviceSlot[] =>
  part.devices.filter((item) => item.key === 'fan');
const hostSetpointsOf = (part: { devices: IaDeviceSlot[] }): IaDeviceSlot[] =>
  part.devices.filter((item) => item.key === 'currentSetpoint');

/** 主机部件（左侧传感器 / 右侧控制），其余部件进下方 2×2 网格 */
const hostGroup = computed(() => props.model.parts.find((part) => part.partClassCode === 'IA100G01')
  ?? props.model.parts[0]);
const otherParts = computed(() => props.model.parts.filter((part) => part !== hostGroup.value));

/** 部件「数据」曲线：取该部件全部可查历史的传感器（编号-名称） */
function partDataPayload(part: IaPartGroup): { name: string; code: string; sensors: Array<{ id: string; name: string; code: string; unit: string }> } {
  return {
    name: part.partName,
    code: part.partClassCode,
    sensors: part.sensors
      .filter((slot) => slot.row?.entity?.id)
      .map((slot) => ({
        id: slot.row!.entity!.id,
        name: slot.name,
        code: slot.row?.entity?.sensorCode || slot.code,
        unit: slot.unit,
      })),
  };
}
const hasPartData = (part: IaPartGroup): boolean => part.sensors.some((slot) => slot.row?.entity?.id);
const switchDevicesOf = (part: { devices: IaDeviceSlot[] }): IaDeviceSlot[] =>
  part.devices.filter((item) => !isSetpoint(item.key));
const setpointDevicesOf = (part: { devices: IaDeviceSlot[] }): IaDeviceSlot[] =>
  part.devices.filter((item) => isSetpoint(item.key));

const modeKeySuffix: Record<string, string> = {
  AUTO: 'Auto', DEBUG: 'Debug', CYCLE: 'Cycle', TIMER: 'Timer',
};
const modeItems: Array<{ key: IaDeviceKey; action: string; label: string }> = [
  { key: 'workMode', action: 'MODE_AUTO', label: 'Auto' },
  { key: 'workMode', action: 'MODE_DEBUG', label: 'Debug' },
  { key: 'workMode', action: 'MODE_CYCLE', label: 'Cycle' },
  { key: 'workMode', action: 'MODE_TIMER', label: 'Timer' },
];
</script>

<template>
  <div class="ia-hmi-shell">
    <header class="ia-toolbar">
      <svg class="ia-logo" viewBox="0 0 42 42" aria-hidden="true">
        <path d="M9 28 21 10 33 28" fill="none" stroke="#91decf" stroke-width="4"/>
        <circle cx="21" cy="10" r="8" fill="#42d5b9"/>
        <circle cx="9" cy="28" r="8" fill="#e5f6ff"/>
        <circle cx="33" cy="28" r="8" fill="#78cbe9"/>
      </svg>
      <div class="ia-toolbar-title">
        <strong>{{ model.equipmentName }}</strong>
        <small>{{ $t('equipment.ia100gHmi.title') }} · {{ model.equipmentCode }} · {{ model.classCode }}</small>
      </div>
      <div class="ia-toolbar-right">
        <span v-if="refreshFailed" class="ia-sync-error" role="alert">{{ $t('common.loadFailed') }}</span>
        <span class="ia-analyzer" :class="{ online: analyzer.online }">
          O₃ · {{ $t(analyzer.online ? 'common.online' : 'common.offline') }}
        </span>
        <span>{{ $t('equipment.lastRefresh') }} {{ model.lastRefresh || '--' }}</span>
        <span class="ia-access">{{ $t(canControl ? 'equipment.ia100gHmi.controllable' : 'equipment.ia100gHmi.readOnly') }}</span>
        <button type="button" class="ia-refresh" @click="emit('refresh')">
          <svg viewBox="0 0 20 20" aria-hidden="true"><path d="M17 9a7 7 0 1 0-1.4 5M17 3v6h-6" fill="none" stroke="currentColor" stroke-width="2"/></svg>
          {{ $t('common.refresh') }}
        </button>
      </div>
    </header>
    <div class="ia-bezel">
      <div class="ia-screen">
        <div v-if="model.highOzone" class="ia-danger">{{ $t('equipment.ia100gHmi.highOzone') }}</div>

        <div class="ia-main">
          <section class="ia-card ia-process-card">
            <div class="ia-card-head">
              <span class="ia-card-title">{{ english ? 'Ozone process' : '臭氧发生工艺图' }}</span>
              <span class="ia-legend">
                <span><i class="ia-o2"/>{{ $t('equipment.ia100gHmi.legendOxygen') }}</span>
                <span><i class="ia-water"/>{{ $t('equipment.ia100gHmi.legendWater') }}</span>
                <span><i class="ia-o3"/>{{ $t('equipment.ia100gHmi.legendOzone') }}</span>
              </span>
            </div>
            <div class="ia-flow">
              <svg class="ia-schematic" viewBox="0 0 1060 345" role="group" :aria-label="$t('equipment.ia100gHmi.title')">
                <defs>
                  <linearGradient :id="uid + '-steel'">
                    <stop stop-color="#8ca4b9"/><stop offset=".2" stop-color="#d7e6ef"/>
                    <stop offset=".42" stop-color="#fff"/><stop offset=".84" stop-color="#b2c6d6"/>
                    <stop offset="1" stop-color="#738da5"/>
                  </linearGradient>
                  <linearGradient :id="uid + '-shell'" x2="0" y2="1">
                    <stop stop-color="#f9fcff"/><stop offset=".48" stop-color="#ecf3fa"/><stop offset="1" stop-color="#c7d8e6"/>
                  </linearGradient>
                  <linearGradient :id="uid + '-navy'" x2="1" y2="1">
                    <stop stop-color="#335977"/><stop offset="1" stop-color="#102b45"/>
                  </linearGradient>
                  <g :id="uid + '-rotor'">
                    <path v-for="n in 6" :key="n" :transform="`rotate(${n*60})`" d="M0-3 Q-10-12-5-18 Q7-21 4-14 L3-4Z" fill="currentColor"/>
                    <circle r="5" fill="#d9e9f3" stroke="#536d84" stroke-width="2"/>
                  </g>
                </defs>

                <!-- 电源独立接入放电室，蓝色为气路，绿色为冷却水供回路。 -->
                <path d="M345 59H570Q583 59 583 72V124" fill="none" stroke="#70859b" stroke-width="6"/>
                <path v-if="energized" class="ia-stream" d="M345 59H570Q583 59 583 72V124"/>
                <g v-for="pipe in pipes" :key="pipe.key" :data-pipe="pipe.key" class="ia-conduit" :class="{ active: pipe.active }">
                  <path :d="pipe.d" stroke="#9eb3c5" stroke-width="15"/>
                  <path :d="pipe.d" stroke="currentColor" stroke-width="12"/>
                  <path :d="pipe.d" stroke="#ffffff48" stroke-width="6"/>
                  <path v-if="pipe.active" class="ia-stream" :d="pipe.d"/>
                </g>
                <path d="m187 159 8 7-8 7m251-14 8 7-8 7m338-14 8 7-8 7m-296 85 8 7-8 7m-57 11-8 7 8 7"
                  fill="none" stroke="#fff" stroke-width="3" stroke-linejoin="round"/>
                <path d="M1008 151 1033 166 1008 181Z" :fill="output ? 'var(--ia-ozone)' : '#98acbe'"/>
                <text v-if="outletMode === 'linked'" x="758" y="146" text-anchor="middle" class="ia-svg-caption">
                  {{ english ? 'Equipment running' : '设备联动' }}
                </text>
                <text x="978" y="201" text-anchor="middle" class="ia-svg-caption">O₃ + O₂</text>

                <!-- DBD 板式放电室，不添加虚拟控制点。 -->
                <g transform="translate(583 166)" data-part="dbd">
                  <path d="M-88 0H88M-15 37v19m66-19v19M0-59v20" stroke="#3c566e" stroke-width="21"/>
                  <rect x="-87" y="-46" width="174" height="92" rx="11" :fill="`url(#${uid}-shell)`" stroke="#435e79" stroke-width="2.5"/>
                  <rect x="-74" y="-35" width="148" height="70" rx="5" :fill="`url(#${uid}-navy)`"/>
                  <g v-for="x in [-80,80]" :key="x">
                    <circle v-for="y in [-36,36]" :key="y" :cx="x" :cy="y" r="3" fill="#4a6581"/>
                  </g>
                  <g :class="{ 'ia-discharge': energized }">
                    <rect v-for="n in 12" :key="n" :x="-72+n*11" y="-23" width="5" height="46" rx="2" :fill="energized ? '#89d5fa' : '#8094a8'"/>
                  </g>
                  <rect x="-33" y="-14" width="66" height="28" rx="4" fill="#152f4a" stroke="#708fa8"/>
                  <text text-anchor="middle" y="6" fill="#fff" font-size="17" letter-spacing="2" font-weight="700">DBD</text>
                  <text x="25" y="-64" class="ia-svg-label" font-size="17">{{ english ? 'Discharge cell' : '板式放电室' }}</text>
                </g>

                <g v-for="{ slot, x, y, labelX, labelY } in equipment" :key="slot.key"
                  :transform="`translate(${x} ${y})`" :data-device="slot.key" class="ia-machine"
                  :class="{ running: running(slot), pending: slot.applying }"
                  v-bind="svgButton(deviceName(slot), switchable(slot), () => toggle(slot.key))">
                  <title>{{ deviceName(slot) }} · {{ slot.code }} · {{ slot.status }}</title>
                  <g v-if="slot.key === 'ozonePower'">
                    <rect x="-40" y="-44" width="80" height="88" rx="6" :fill="`url(#${uid}-shell)`" stroke="#47647e" stroke-width="2"/>
                    <rect x="-39" y="-43" width="78" height="11" rx="4" fill="#314d65"/>
                    <rect x="-32" y="-25" width="64" height="28" rx="4" fill="#112e47"/>
                    <path d="M-26-11H-17L-11-18 -4-5 3-17 10-11H14" fill="none" :stroke="running(slot) ? '#4de5bf' : '#8ea6b9'" stroke-width="2.5"/>
                    <circle cx="23" cy="-11" r="4" fill="currentColor"/>
                    <path v-for="n in 4" :key="n" :d="`M-30 ${8+n*6}h26`" stroke="#536f88" stroke-width="3"/>
                    <path d="M17 8 33 34H1Z" fill="#ffbf48" stroke="#946517"/>
                    <path d="M17 15 11 25H16L14 31 23 21H18L21 15Z" fill="#253d50"/>
                  </g>
                  <g v-else-if="slot.key === 'oxygenGen'">
                    <path d="M-25-46V-64H25V-46M0-64V-77" stroke="#45657e" stroke-width="7" fill="none" stroke-linejoin="round"/>
                    <circle cy="-76" r="11" fill="#f3fbff" stroke="#52718b" stroke-width="3"/>
                    <text y="-72" font-size="10" text-anchor="middle" fill="#20557f" font-weight="700">O₂</text>
                    <g v-for="xTank in [-25,25]" :key="xTank" :transform="`translate(${xTank} 0)`">
                      <rect x="-19" y="-53" width="38" height="112" rx="17" :fill="`url(#${uid}-steel)`" stroke="#58758e" stroke-width="2"/>
                      <path d="M-19-30h38M-19 37h38" stroke="#347fb0" stroke-width="9"/>
                      <rect x="-6" y="-19" width="12" height="45" rx="5" fill="#294b69"/>
                      <path d="M0 21V-14" stroke="currentColor" stroke-dasharray="4 8" stroke-linecap="round" stroke-width="5"
                        :class="{ 'ia-bubbles': oxygen && running(slot) }"/>
                    </g>
                    <rect x="-52" y="53" width="104" height="11" rx="3" fill="#32536d"/>
                  </g>
                  <g v-else>
                    <rect x="-58" y="-41" width="116" height="83" rx="7" :fill="`url(#${uid}-shell)`" stroke="#49637b" stroke-width="2"/>
                    <rect x="-58" y="-41" width="116" height="15" rx="5" fill="#345673"/>
                    <path d="M-49-34H-24" stroke="#95abbe" stroke-width="3"/>
                    <circle cx="47" cy="-34" r="3.5" fill="currentColor"/>
                    <g v-for="cx in [-27,27]" :key="cx" :transform="`translate(${cx} 4)`">
                      <circle r="23" fill="#19354c" stroke="#829db4" stroke-width="2"/>
                      <g :class="{ 'ia-rotor': running(slot) }"><use :href="'#' + uid + '-rotor'"/></g>
                    </g>
                    <path d="M-54 39H54" stroke="#304962" stroke-width="7"/>
                  </g>
                  <g :transform="`translate(${labelX} ${labelY})`" text-anchor="middle">
                    <text class="ia-svg-label" :font-size="deviceName(slot).length > 10 ? 13 : 17">{{ deviceName(slot) }}</text>
                    <rect x="-46" y="10" width="92" height="28" rx="14" class="ia-status-fill"/>
                    <circle cx="-29" cy="24" r="4" fill="currentColor"/>
                    <text x="5" y="29" class="ia-svg-status">{{ slot.applying ? '…' : slot.status }}</text>
                  </g>
                </g>

                <!-- 旁路仪表接在输出端；浓度和产量来自两个不同的测点。 -->
                <path d="M842 172V230" stroke="#7593aa" stroke-width="2" stroke-dasharray="5 4"/>
                <circle cx="842" cy="166" r="6" fill="#fff" stroke="#526f88" stroke-width="3"/>
                <path d="M903 166V110" fill="none" stroke="#829bb1" stroke-width="6"/>
                <circle cx="903" cy="166" r="7" fill="white" stroke="#506982" stroke-width="3"/>
                <g transform="translate(797 22)" v-bind="historyButton(analyzer)" data-sensor="ozoneConcentration">
                  <title>{{ analyzer.name }} · {{ analyzer.code }}</title>
                  <rect width="212" height="93" rx="10" :fill="`url(#${uid}-navy)`" :stroke="model.highOzone ? '#df4646' : '#587694'" stroke-width="2"/>
                  <circle cx="20" cy="23" r="5" :fill="model.highOzone ? '#ff867d' : analyzer.online ? '#5de3c4' : '#a8bdcb'"/>
                  <text x="34" y="29" fill="#d5e7f6" font-size="16">{{ $t('equipment.ia100gHmi.ozoneOutput') }}</text>
                  <path v-if="analyzer.row?.entity" d="M174 29l8-9 6 4 10-12" stroke="#9ac4e2" stroke-width="2" fill="none"/>
                  <text x="16" y="70" :fill="model.highOzone ? '#ffaaa0' : '#fff'" font-weight="700"
                    :font-size="formatSensor(analyzer).length > 11 ? 21 : 27">{{ formatSensor(analyzer) }}</text>
                </g>
                <g v-for="{ slot, x, y } in meters" :key="slot.key" :transform="`translate(${x} ${y})`"
                  v-bind="historyButton(slot)" :data-sensor="slot.key" text-anchor="middle">
                  <title>{{ slot.name }} · {{ slot.code }}</title>
                  <rect x="-87" y="-15" width="174" height="30" rx="6" fill="#f7fbff" stroke="#ccddeb"/>
                  <text y="5" fill="#516c84" :font-size="slot.name.length + formatSensor(slot).length > 16 ? 12 : 14">{{ slot.name }}<tspan dx="7" fill="#173e62" font-weight="700">{{ formatSensor(slot) }}</tspan></text>
                </g>
              </svg>
              <div class="ia-compact">
                <button v-for="{ slot } in equipment" :key="slot.key" type="button" :disabled="!switchable(slot)"
                  :class="{ running: running(slot) }" @click="toggle(slot.key)">
                  {{ deviceName(slot) }}<strong>{{ slot.applying ? '…' : slot.status }}</strong>
                </button>
                <button type="button" :disabled="!analyzer.row?.entity" @click="history(analyzer)">
                  {{ analyzer.name }}<strong>{{ formatSensor(analyzer) }}</strong>
                </button>
              </div>
            </div>

            <div v-if="hostGroup" class="ia-card ia-part-panel ia-host-panel">
              <div class="ia-section-title">
                <span class="ia-title-main">
                  {{ hostGroup.partName }}
                  <button type="button" class="ia-mini-btn" :disabled="!hasPartData(hostGroup)"
                    @click="emit('open-part-data', partDataPayload(hostGroup))">
                    {{ $t('equipment.ia100gHmi.partData') }}
                  </button>
                </span>
                <span class="ia-part-code">{{ hostGroup.partClassCode }}</span>
              </div>
              <div class="ia-host-split">
                <div class="ia-host-col">
                  <div class="ia-host-col-label">{{ $t('equipment.ia100gHmi.partSensors') }}</div>
                  <div v-if="hostGroup.sensors.length || hostGroup.extraSensors.length" class="ia-sensor-grid compact">
                    <button v-for="slot in hostGroup.sensors" :key="slot.key" type="button" class="ia-sensor-card"
                      :disabled="!slot.row?.entity" @click="history(slot)">
                      <span class="ia-sensor-name">{{ slot.name }}</span>
                      <span class="ia-sensor-value">{{ formatSensor(slot) }}</span>
                    </button>
                    <div v-for="(extra, index) in hostGroup.extraSensors" :key="`host-extra-s-${index}`" class="ia-sensor-card">
                      <span class="ia-sensor-name">{{ extra.name }}</span>
                      <span class="ia-sensor-value">{{ extra.value === null ? '--' : `${extra.value}${extra.unit ? ` ${extra.unit}` : ''}` }}</span>
                    </div>
                  </div>
                </div>
                <div class="ia-host-col">
                  <div class="ia-host-col-label">{{ $t('equipment.ia100gHmi.partControls') }}</div>
                  <div v-for="slot in hostSwitchesOf(hostGroup)"
                    :key="slot.key" class="ia-device-row">
                    <span class="ia-device-meta">
                      <span class="ia-device-name">{{ slot.name }}<span v-if="slot.applying" class="ia-applying">…</span></span>
                      <span class="ia-device-status">{{ slot.status }}</span>
                    </span>
                    <button type="button" class="ia-mini-btn" :class="slot.on ? 'amber' : ''"
                      :disabled="!canControl || !slot.row?.entity || slot.applying" @click="toggle(slot.key)">
                      {{ slot.on ? $t('equipment.ia100gHmi.stop') : $t('equipment.ia100gHmi.start') }}
                    </button>
                  </div>
                  <div v-for="slot in hostSetpointsOf(hostGroup)"
                    :key="`host-set-${slot.key}`" class="ia-device-row">
                    <span class="ia-device-meta">
                      <span class="ia-device-name">{{ slot.name }}</span>
                      <span class="ia-device-status">{{ slot.status || '--' }}</span>
                    </span>
                    <button type="button" class="ia-mini-btn amber"
                      :disabled="!canControl || !slot.row?.entity" @click="emit('open-setpoint', slot.key)">
                      {{ $t('equipment.ia100gHmi.set') }}
                    </button>
                  </div>
                  <div v-for="(extra, index) in hostGroup.extraDevices" :key="`host-extra-d-${index}`" class="ia-device-row">
                    <span class="ia-device-meta">
                      <span class="ia-device-name">{{ extra.name }}</span>
                      <span class="ia-device-status">{{ extra.code || '--' }}</span>
                    </span>
                  </div>
                </div>
              </div>
            </div>

            <div class="ia-part-grid">
              <div v-for="part in otherParts" :key="part.partClassCode" class="ia-card ia-part-panel">
                <div class="ia-section-title">
                  <span class="ia-title-main">
                    {{ part.partName }}
                    <button type="button" class="ia-mini-btn" :disabled="!hasPartData(part)"
                      @click="emit('open-part-data', partDataPayload(part))">
                      {{ $t('equipment.ia100gHmi.partData') }}
                    </button>
                  </span>
                  <span class="ia-part-code">{{ part.partClassCode }}</span>
                </div>

                <div v-if="part.sensors.length || part.extraSensors.length" class="ia-sensor-grid compact">
                  <button v-for="slot in part.sensors" :key="slot.key" type="button" class="ia-sensor-card"
                    :disabled="!slot.row?.entity" @click="history(slot)">
                    <span class="ia-sensor-name">{{ slot.name }}</span>
                    <span class="ia-sensor-value">{{ formatSensor(slot) }}</span>
                  </button>
                  <div v-for="(extra, index) in part.extraSensors" :key="`extra-s-${index}`" class="ia-sensor-card">
                    <span class="ia-sensor-name">{{ extra.name }}</span>
                    <span class="ia-sensor-value">{{ extra.value === null ? '--' : `${extra.value}${extra.unit ? ` ${extra.unit}` : ''}` }}</span>
                  </div>
                </div>

                <div v-for="slot in switchDevicesOf(part)"
                  :key="slot.key" class="ia-device-row">
                  <span class="ia-device-meta">
                    <span class="ia-device-name">{{ slot.name }}<span v-if="slot.applying" class="ia-applying">…</span></span>
                    <span class="ia-device-status">{{ slot.status }}</span>
                  </span>
                  <button type="button" class="ia-mini-btn" :class="slot.on ? 'amber' : ''"
                    :disabled="!canControl || !slot.row?.entity || slot.applying" @click="toggle(slot.key)">
                    {{ slot.on ? $t('equipment.ia100gHmi.stop') : $t('equipment.ia100gHmi.start') }}
                  </button>
                </div>

                <div v-for="slot in setpointDevicesOf(part)"
                  :key="`set-${slot.key}`" class="ia-device-row">
                  <span class="ia-device-meta">
                    <span class="ia-device-name">{{ slot.name }}</span>
                    <span class="ia-device-status">{{ slot.status || '--' }}</span>
                  </span>
                  <button type="button" class="ia-mini-btn amber"
                    :disabled="!canControl || !slot.row?.entity" @click="emit('open-setpoint', slot.key)">
                    {{ $t('equipment.ia100gHmi.set') }}
                  </button>
                </div>

                <div v-for="(extra, index) in part.extraDevices" :key="`extra-d-${index}`" class="ia-device-row">
                  <span class="ia-device-meta">
                    <span class="ia-device-name">{{ extra.name }}</span>
                    <span class="ia-device-status">{{ extra.code || '--' }}</span>
                  </span>
                </div>
              </div>
            </div>
          </section>

          <aside class="ia-card ia-control-card">
            <div class="ia-section-title">{{ $t('equipment.ia100gHmi.hostSection') }}<span>{{ canControl ? $t('equipment.ia100gHmi.controllable') : $t('equipment.ia100gHmi.readOnly') }}</span></div>
            <div class="ia-primary-actions">
              <button type="button" class="ia-action start" :disabled="!canControl || refreshFailed || !model.canStart || !model.devices.ozonePower.online || model.devices.ozonePower.applying"
                @click="send('ozonePower', 'ON')">{{ $t('equipment.ia100gHmi.start') }}</button>
              <button type="button" class="ia-action stop" :disabled="!canControl || !model.devices.ozonePower.row?.entity"
                @click="send('ozonePower', 'STOP')">{{ $t('equipment.ia100gHmi.stop') }}</button>
              <button type="button" class="ia-action ghost" :disabled="!canControl || !model.devices.ozonePower.row?.entity"
                @click="send('ozonePower', 'EXIT')">{{ $t('equipment.ia100gHmi.exit') }}</button>
            </div>
            <div v-if="model.severeAlarm" class="ia-danger small">{{ $t('equipment.ia100gHmi.severeAlarmHint') }}</div>

            <div class="ia-section-title">{{ $t('equipment.ia100gHmi.modeSection') }}<span>{{ $t('equipment.ia100gHmi.currentMode') }}: {{ $t(`equipment.ia100gHmi.mode${modeKeySuffix[model.mode] || 'Auto'}`) }}</span></div>
            <div class="ia-button-grid">
              <button v-for="item in modeItems" :key="item.action" type="button" class="ia-mini-btn"
                :disabled="!canControl || model.modeLocked || !model.devices.workMode.row?.entity"
                @click="send(item.key, item.action)">
                {{ $t(`equipment.ia100gHmi.mode${item.label}`) }}
              </button>
            </div>

            <div class="ia-section-title">{{ $t('equipment.ia100gHmi.pidSection') }}<span>{{ model.pidOn ? $t('equipment.ia100gHmi.pidAuto') : $t('equipment.ia100gHmi.pidManual') }}</span></div>
            <div class="ia-button-grid">
              <button type="button" class="ia-mini-btn" :disabled="!canControl || !model.sensors.ozoneConcentration.online || !model.devices.pidMode.row?.entity"
                @click="send('pidMode', 'PID_AUTO')">{{ $t('equipment.ia100gHmi.pidAuto') }}</button>
              <button type="button" class="ia-mini-btn" :disabled="!canControl || !model.devices.pidMode.row?.entity"
                @click="send('pidMode', 'PID_MANUAL')">{{ $t('equipment.ia100gHmi.pidManual') }}</button>
            </div>
            <div v-if="!model.sensors.ozoneConcentration.online" class="ia-note">{{ $t('equipment.ia100gHmi.pidNeedAnalyzer') }}</div>

            <div class="ia-section-title">{{ $t('equipment.ia100gHmi.secondarySection') }}</div>
            <div class="ia-button-grid">
              <button type="button" class="ia-mini-btn" @click="emit('open-debug')">{{ $t('equipment.ia100gHmi.debug') }}</button>
              <button type="button" class="ia-mini-btn" @click="emit('open-info')">{{ $t('equipment.ia100gHmi.params') }}</button>
              <button type="button" class="ia-mini-btn amber" :disabled="!canControl || !model.devices.alarmSilence.row?.entity" @click="send('alarmSilence', 'ALARM_SILENCE')">{{ $t('equipment.ia100gHmi.silence') }}</button>
              <button type="button" class="ia-mini-btn amber" :disabled="!canControl || !model.devices.alarmClear.row?.entity" @click="send('alarmClear', 'ALARM_CLEAR')">{{ $t('equipment.ia100gHmi.clearAlarm') }}</button>
            </div>

            <div class="ia-alarm-head">{{ $t('equipment.ia100gHmi.alarmSection') }}</div>
            <div class="ia-alarm-bar" :class="{ severe: model.severeAlarm }">
              <span v-if="!model.alarms.length">{{ $t(refreshFailed ? 'common.loadFailed' : 'equipment.ia100gHmi.noAlarm') }}</span>
              <span v-for="alarm in model.alarms" :key="alarm.key" :class="{ severe: alarm.severe }">{{ alarm.text }}</span>
            </div>
          </aside>
        </div>
      </div>
    </div>
  </div>
</template>
