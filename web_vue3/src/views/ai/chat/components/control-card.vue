<script setup lang="ts">
import { computed } from 'vue';
import { useI18n } from 'vue-i18n';

/** 设备控制确认卡片：AI 只能发起请求，用户在这里点确认后才会真正下发。 */
const props = defineProps<{
  pendingId: string;
  args: Record<string, unknown>;
  state: 'pending' | 'confirmed' | 'cancelled';
}>();
const emit = defineEmits<{ (e: 'respond', payload: { pendingId: string; allow: boolean }): void }>();

const { t } = useI18n();

const action = computed(() => String(props.args.action ?? '').toUpperCase());
const actionText = computed(() => {
  const key = `ai.chat.action.${action.value}`;
  const text = t(key);
  return text === key ? action.value : text;
});
const deviceCode = computed(() => String(props.args.device_code ?? ''));
const value = computed(() => (props.args.value === undefined || props.args.value === null ? '' : `${t('ai.chat.value')} ${props.args.value}%`));
const summary = computed(() => `${actionText.value} · ${t('ai.chat.device')} ${deviceCode.value}${value.value ? ` · ${value.value}` : ''}`);
</script>

<template>
  <div class="control-card" :class="`is-${state}`">
    <div class="control-card__title">{{ $t('ai.chat.confirmTitle') }}</div>
    <div class="control-card__summary">{{ summary }}</div>
    <div v-if="state === 'pending'" class="control-card__tip">{{ $t('ai.chat.confirmText') }}</div>
    <div v-else class="control-card__result">
      {{ state === 'confirmed' ? $t('ai.chat.confirmed') : $t('ai.chat.cancelled') }}
    </div>
    <div v-if="state === 'pending'" class="control-card__actions">
      <el-button type="primary" size="small" @click="emit('respond', { pendingId, allow: true })">
        {{ $t('ai.chat.confirm') }}
      </el-button>
      <el-button size="small" @click="emit('respond', { pendingId, allow: false })">
        {{ $t('ai.chat.cancel') }}
      </el-button>
    </div>
  </div>
</template>

<style scoped>
.control-card {
  margin: 8px 0;
  padding: 12px 14px;
  border: 1px solid var(--el-color-warning-light-5, #f3d19e);
  border-radius: 8px;
  background: var(--el-color-warning-light-9, #fdf6ec);
}
.control-card.is-confirmed { border-color: var(--el-color-success-light-5, #b3e19d); background: var(--el-color-success-light-9, #f0f9eb); }
.control-card.is-cancelled { border-color: var(--el-border-color-lighter); background: var(--el-fill-color-light); opacity: 0.85; }
.control-card__title { font-size: 14px; font-weight: 600; color: var(--el-text-color-primary); }
.control-card__summary { margin-top: 6px; font-size: 15px; font-weight: 600; color: var(--el-color-warning-dark-2, #b88230); }
.control-card.is-confirmed .control-card__summary { color: var(--el-color-success-dark-2, #529b2e); }
.control-card__tip { margin-top: 6px; font-size: 12px; color: var(--el-text-color-secondary); }
.control-card__result { margin-top: 6px; font-size: 13px; color: var(--el-text-color-regular); }
.control-card__actions { margin-top: 10px; display: flex; gap: 8px; }
.control-card__actions .el-button + .el-button { margin-left: 0; }
</style>
