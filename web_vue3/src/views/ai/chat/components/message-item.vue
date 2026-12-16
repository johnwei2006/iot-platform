<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue';
import { renderMarkdown } from '@/utils/markdown';
import { speak, stopSpeaking, stripMarkdownForSpeech } from '@/utils/speech';
import ControlCard from './control-card.vue';

export interface ChatStep {
  id: string;
  name: string;
  done: boolean;
  ok?: boolean;
}

export interface ChatSource {
  title: string;
  score: number;
}

export interface UiMessage {
  id: string;
  role: 'user' | 'assistant';
  content: string;
  streaming?: boolean;
  steps?: ChatStep[];
  sources?: ChatSource[];
  control?: { pendingId: string; args: Record<string, unknown>; state: 'pending' | 'confirmed' | 'cancelled' };
  error?: string;
}

const props = defineProps<{ message: UiMessage }>();
defineEmits<{ (e: 'respond', payload: { pendingId: string; allow: boolean }): void }>();

/** 工具名 → 语言包键；未登记的工具原样显示名称 */
function toolLabel(name: string, t: (key: string) => string): string {
  const key = `ai.tool.${name}`;
  const text = t(key);
  return text === key ? name : text;
}

const rendered = computed(() => renderMarkdown(props.message.content));;

/* ---------- 手动播报：仅 assistant 且已完成的消息显示 ---------- */
const speaking = ref(false);

function toggleSpeak() {
  if (speaking.value) {
    stopSpeaking();
    speaking.value = false;
    return;
  }
  const started = speak(stripMarkdownForSpeech(props.message.content), () => {
    speaking.value = false;
  });
  speaking.value = started;
}

onBeforeUnmount(() => {
  if (speaking.value) stopSpeaking();
});
</script>

<template>
  <div class="msg" :class="message.role === 'user' ? 'msg--user' : 'msg--assistant'">
    <div class="msg__who">{{ message.role === 'user' ? $t('ai.chat.you') : $t('ai.chat.assistant') }}</div>
    <div class="msg__body">
      <div v-if="message.steps?.length" class="msg__steps">
        <span
          v-for="step in message.steps"
          :key="step.id"
          class="msg__step"
          :class="{ 'is-running': !step.done, 'is-failed': step.done && step.ok === false }"
        >
          {{ toolLabel(step.name, $t) }}
        </span>
      </div>

      <div v-if="message.sources?.length" class="msg__sources">
        <span class="msg__sources-label">{{ $t('ai.chat.sources') }}</span>
        <el-tag v-for="source in message.sources" :key="source.title" size="small" type="info" effect="plain">
          {{ source.title }}
        </el-tag>
      </div>

      <ControlCard
        v-if="message.control"
        :pending-id="message.control.pendingId"
        :args="message.control.args"
        :state="message.control.state"
        @respond="$emit('respond', $event)"
      />

      <div v-if="message.content" class="msg__markdown markdown-body" v-html="rendered" />
      <span v-else-if="message.streaming && !message.control" class="msg__cursor" />
      <div v-if="message.error" class="msg__error">{{ message.error }}</div>
      <div
        v-if="message.role === 'assistant' && message.content && !message.streaming && !message.error"
        class="msg__speak"
      >
        <el-button link size="small" @click="toggleSpeak">
          {{ speaking ? $t('ai.chat.stopSpeak') : $t('ai.chat.speak') }}
        </el-button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.msg { display: flex; gap: 10px; padding: 10px 16px; }
.msg--user { flex-direction: row-reverse; }
.msg__who { flex: none; width: 56px; padding-top: 9px; font-size: 12px; color: var(--el-text-color-secondary); text-align: center; }
.msg--user .msg__who { color: var(--el-color-primary); }
.msg__body { max-width: 76%; padding: 9px 14px; border-radius: 10px; background: var(--el-fill-color-light); line-height: 1.7; word-break: break-word; }
.msg--user .msg__body { background: var(--el-color-primary-light-9); }
.msg__steps { display: flex; flex-wrap: wrap; gap: 6px; margin-bottom: 6px; }
.msg__step { padding: 0 8px; border-radius: 10px; font-size: 12px; line-height: 20px; color: var(--el-text-color-regular); background: var(--el-fill-color); }
.msg__step.is-running { color: var(--el-color-primary); background: var(--el-color-primary-light-9); }
.msg__step.is-failed { color: var(--el-color-danger); background: var(--el-color-danger-light-9); text-decoration: line-through; }
.msg__sources { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; margin-bottom: 6px; }
.msg__sources-label { font-size: 12px; color: var(--el-text-color-secondary); }
.msg__error { margin-top: 6px; font-size: 13px; color: var(--el-color-danger); }
.msg__speak { display: flex; justify-content: flex-end; margin-top: 2px; }
.msg__speak .el-button { font-size: 12px; color: var(--el-text-color-secondary); }
.msg__cursor { display: inline-block; width: 2px; height: 16px; background: var(--el-color-primary); vertical-align: -2px; animation: msg-blink 1s steps(2) infinite; }
@keyframes msg-blink { to { opacity: 0; } }
.markdown-body :deep(p) { margin: 0 0 8px; }
.markdown-body :deep(p:last-child) { margin-bottom: 0; }
.markdown-body :deep(pre) { padding: 10px 12px; border-radius: 6px; overflow: auto; background: var(--el-fill-color-darker); font-size: 13px; }
.markdown-body :deep(code) { font-size: 13px; }
.markdown-body :deep(table) { border-collapse: collapse; margin: 6px 0; font-size: 13px; }
.markdown-body :deep(th),
.markdown-body :deep(td) { padding: 4px 10px; border: 1px solid var(--el-border-color-lighter); }
.markdown-body :deep(ul),
.markdown-body :deep(ol) { padding-left: 20px; margin: 0 0 8px; }
</style>
