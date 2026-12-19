<script setup lang="ts">
import { formatSensor, type IaDeviceKey, type IaHmiModel, type IaSensorKey, type IaSensorSlot } from './ia100g-utils';

const props = defineProps<{ model: IaHmiModel; canControl: boolean }>();
const emit = defineEmits<{
  refresh: [];
  command: [payload: { key: IaDeviceKey; action: string; value?: string }];
  'open-history': [slot: IaSensorSlot];
  'open-setpoint': [key: IaDeviceKey];
  'open-debug': [];
  'open-info': [];
}>();

function send(key: IaDeviceKey, action: string, value?: string): void {
  if (!props.canControl) return;
  emit('command', { key, action, value });
}

function toggle(key: IaDeviceKey): void {
  send(key, props.model.devices[key].on ? 'OFF' : 'ON');
}

function history(key: IaSensorKey): void {
  const slot = props.model.sensors[key];
  if (slot.row?.entity) emit('open-history', slot);
}

function sensorPairs(keys: IaSensorKey[]): IaSensorSlot[] {
  return keys.map((key) => props.model.sensors[key]);
}

const mainSensors = () => sensorPairs(['ozoneConcentration', 'ozoneOutput', 'workingCurrent', 'runtimeHours']);
const oxygenSensors = () => sensorPairs(['oxygenConcentration', 'oxygenFlow', 'oxygenPressure', 'coolOutTemp']);
const waterSensors = () => sensorPairs(['coolInTemp', 'coolFlow', 'coolPressure', 'waterFlowSwitch']);
const envSensors = () => sensorPairs(['envTemp', 'envHumidity', 'powerVoltage', 'powerCurrent', 'powerFrequency', 'powerPower']);
const flowDevices = () => [props.model.devices.ozonePower, props.model.devices.oxygenGen, props.model.devices.cooler, props.model.devices.fan];
const setpointKeys: IaDeviceKey[] = ['ozoneSetpoint', 'currentSetpoint', 'coolTempSetpoint'];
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
              <div v-for="(slot, index) in flowDevices()" :key="slot.key" class="ia-flow-node">
                <div class="ia-flow-line" :class="{ flowing: slot.on }" />
                <button type="button" class="ia-flow-box" :class="slot.on ? 'on' : 'off'"
                  :disabled="!canControl || !slot.row?.entity || slot.applying" @click="toggle(slot.key)">
                  <span class="ia-flow-icon">{{ index + 1 }}</span>
                  <span class="ia-flow-name">{{ slot.name }}</span>
                  <span class="ia-flow-status">{{ slot.status }}</span>
                </button>
              </div>
              <div class="ia-flow-output">
                <span class="ia-flow-output-label">{{ $t('equipment.ia100gHmi.ozoneOutput') }}</span>
                <strong>{{ formatSensor(model.sensors.ozoneConcentration) }}</strong>
              </div>
            </div>

            <div class="ia-section-title">{{ $t('equipment.ia100gHmi.coreParams') }}<span>{{ $t('equipment.ia100gHmi.live') }}</span></div>
            <div class="ia-sensor-grid">
              <button v-for="slot in mainSensors()" :key="slot.key" type="button" class="ia-sensor-card"
                :disabled="!slot.row?.entity" @click="history(slot.key)">
                <span class="ia-sensor-name">{{ slot.name }}</span>
                <span class="ia-sensor-value">{{ formatSensor(slot) }}</span>
                <span class="ia-sensor-code">{{ slot.code || $t('equipment.ia100gHmi.notConfigured') }}</span>
              </button>
            </div>

            <div class="ia-three-col">
              <div>
                <div class="ia-section-title">{{ $t('equipment.ia100gHmi.oxygenSection') }}</div>
                <div class="ia-sensor-grid compact">
                  <button v-for="slot in oxygenSensors()" :key="slot.key" type="button" class="ia-sensor-card"
                    :disabled="!slot.row?.entity" @click="history(slot.key)">
                    <span class="ia-sensor-name">{{ slot.name }}</span>
                    <span class="ia-sensor-value">{{ formatSensor(slot) }}</span>
                  </button>
                </div>
              </div>
              <div>
                <div class="ia-section-title">{{ $t('equipment.ia100gHmi.waterSection') }}</div>
                <div class="ia-sensor-grid compact">
                  <button v-for="slot in waterSensors()" :key="slot.key" type="button" class="ia-sensor-card"
                    :disabled="!slot.row?.entity" @click="history(slot.key)">
                    <span class="ia-sensor-name">{{ slot.name }}</span>
                    <span class="ia-sensor-value">{{ formatSensor(slot) }}</span>
                  </button>
                </div>
              </div>
              <div>
                <div class="ia-section-title">{{ $t('equipment.ia100gHmi.envPowerSection') }}</div>
                <div class="ia-sensor-grid compact">
                  <button v-for="slot in envSensors()" :key="slot.key" type="button" class="ia-sensor-card"
                    :disabled="!slot.row?.entity" @click="history(slot.key)">
                    <span class="ia-sensor-name">{{ slot.name }}</span>
                    <span class="ia-sensor-value">{{ formatSensor(slot) }}</span>
                  </button>
                </div>
              </div>
            </div>
          </section>

          <aside class="ia-card ia-control-card">
            <div class="ia-section-title">{{ $t('equipment.ia100gHmi.controlSection') }}<span>{{ canControl ? $t('equipment.ia100gHmi.controllable') : $t('equipment.ia100gHmi.readOnly') }}</span></div>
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

            <div class="ia-section-title">{{ $t('equipment.ia100gHmi.setpointSection') }}</div>
            <div v-for="key in setpointKeys" :key="key" class="ia-device-row">
              <span class="ia-device-meta">
                <span class="ia-device-name">{{ model.devices[key].name }}</span>
                <span class="ia-device-status">{{ model.devices[key].status || '--' }}</span>
              </span>
              <button type="button" class="ia-mini-btn amber" :disabled="!canControl || !model.devices[key].row?.entity" @click="emit('open-setpoint', key)">
                {{ $t('equipment.ia100gHmi.set') }}
              </button>
            </div>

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
