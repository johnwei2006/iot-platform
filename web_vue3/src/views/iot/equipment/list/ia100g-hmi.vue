<script setup lang="ts">
import { computed } from 'vue';
import {
  formatSensor,
  type IaDeviceKey,
  type IaDeviceSlot,
  type IaHmiModel,
  type IaPartGroup,
  type IaSensorSlot,
} from './ia100g-utils';

const props = defineProps<{ model: IaHmiModel; canControl: boolean }>();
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

/** 工艺流程条：电源 → 制氧机 → 冷水机 → 臭氧输出 */
const flowDevices = () => [props.model.devices.ozonePower, props.model.devices.oxygenGen, props.model.devices.cooler];

/** 节点间连接段介质：氧气 → 臭氧气 → 臭氧气；流动随上游设备启停 */
const FLOW_PIPES = ['air', 'ozone', 'ozone'] as const;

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
    <div class="ia-toolbar">
      <div class="ia-toolbar-title">
        {{ model.equipmentName }}
        <small>{{ $t('equipment.ia100gHmi.toolbarTitle') }} · {{ model.equipmentCode }} · {{ model.classCode }}</small>
      </div>
      <div class="ia-toolbar-right">
        <span class="ia-pill" :class="model.sensors.ozoneConcentration.online ? 'online' : 'offline'">
          {{ $t(model.sensors.ozoneConcentration.online ? 'equipment.ia100gHmi.online' : 'equipment.ia100gHmi.offline') }}
        </span>
        <span>{{ $t('equipment.lastRefresh') }}: {{ model.lastRefresh || '--' }}</span>
        <button type="button" class="ia-mini-btn" @click="emit('refresh')">{{ $t('common.refresh') }}</button>
      </div>
    </div>

    <div class="ia-bezel">
      <div class="ia-screen">
        <div class="ia-screen-header">
          <div>
            <span class="ia-badge">IA100G</span>
            <span class="ia-title">{{ $t('equipment.ia100gHmi.title') }}</span>
            <span class="ia-subtitle">{{ $t('equipment.ia100gHmi.subtitle') }}</span>
          </div>
          <div class="ia-screen-pills">
            <span class="ia-pill info">{{ $t('equipment.ia100gHmi.live') }}</span>
            <span class="ia-pill" :class="canControl ? 'online' : 'offline'">
              {{ canControl ? $t('equipment.ia100gHmi.controllable') : $t('equipment.ia100gHmi.readOnly') }}
            </span>
          </div>
        </div>

        <div v-if="model.highOzone" class="ia-danger">{{ $t('equipment.ia100gHmi.highOzone') }}</div>

        <div class="ia-main">
          <section class="ia-card ia-process-card">
            <div class="ia-card-head">
              <span class="ia-card-title">{{ $t('equipment.ia100gHmi.diagramTitle') }}</span>
              <span class="ia-legend">
                <span><i style="background:#0ea5e9" />{{ $t('equipment.ia100gHmi.legendOxygen') }}</span>
                <span><i style="background:#10b981" />{{ $t('equipment.ia100gHmi.legendWater') }}</span>
                <span><i style="background:#f59e0b" />{{ $t('equipment.ia100gHmi.legendOzone') }}</span>
              </span>
            </div>

            <div class="ia-flow">
              <template v-for="(slot, index) in flowDevices()" :key="slot.key">
                <div class="ia-flow-node">
                  <button type="button" class="ia-flow-box" :class="[slot.on ? 'on' : 'off', { cool: slot.key === 'cooler' }]"
                    :disabled="!canControl || !slot.row?.entity || slot.applying" @click="toggle(slot.key)">
                    <span class="ia-flow-step">{{ index + 1 }}</span>
                    <span class="ia-flow-icon">
                      <svg v-if="slot.key === 'ozonePower'" viewBox="0 0 24 24" aria-hidden="true">
                        <path fill="currentColor" d="M13 2 5.5 13.5H10L8.8 22 18.5 10H13L14.5 2Z" />
                      </svg>
                      <svg v-else-if="slot.key === 'oxygenGen'" viewBox="0 0 24 24" fill="none" stroke="currentColor"
                        stroke-width="2" aria-hidden="true">
                        <rect x="7" y="6" width="10" height="15" rx="4.5" />
                        <path d="M12 6V2.5" stroke-linecap="round" />
                        <circle cx="10.2" cy="11" r="1.1" fill="currentColor" stroke="none" />
                        <circle cx="13.8" cy="15" r="1.1" fill="currentColor" stroke="none" />
                        <circle cx="10.8" cy="18.4" r="1.1" fill="currentColor" stroke="none" />
                      </svg>
                      <svg v-else viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"
                        stroke-linecap="round" aria-hidden="true">
                        <path d="M12 3v18M3 12h18M5.5 5.5l13 13M18.5 5.5l-13 13" />
                      </svg>
                    </span>
                    <span class="ia-flow-name">{{ slot.name }}</span>
                    <span class="ia-flow-status"><i class="ia-flow-led" />{{ slot.status }}</span>
                  </button>
                </div>
                <div class="ia-flow-pipe" :class="[FLOW_PIPES[index], { flowing: slot.on }]" aria-hidden="true" />
              </template>
              <div class="ia-flow-node">
                <div class="ia-flow-output"
                  :class="{ active: model.devices.cooler.on && model.sensors.ozoneConcentration.online }">
                  <span class="ia-flow-output-label">{{ $t('equipment.ia100gHmi.ozoneOutput') }}</span>
                  <strong>{{ formatSensor(model.sensors.ozoneConcentration) }}</strong>
                </div>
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
              <button type="button" class="ia-action start" :disabled="!canControl || !model.canStart || !model.devices.ozonePower.row?.entity"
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
              <span v-if="!model.alarms.length">{{ $t('equipment.ia100gHmi.noAlarm') }}</span>
              <span v-for="alarm in model.alarms" :key="alarm.key" :class="{ severe: alarm.severe }">{{ alarm.text }}</span>
            </div>
          </aside>
        </div>
      </div>
    </div>
  </div>
</template>
