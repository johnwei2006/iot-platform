<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import {
  deleteSession,
  listMessages,
  listSessions,
  streamChat,
  type ChatEvent,
  type ChatSession,
  type StreamPayload,
} from '@/api/ai';
import { transcribeAudio } from '@/api/ai/asr';
import { useAiScope } from '@/api/ai/client';
import { autoSpeakEnabled, setAutoSpeak, speak, speechSupported, stopSpeaking, stripMarkdownForSpeech } from '@/utils/speech';
import OrgPicker from '../components/org-picker.vue';
import MessageItem, { type UiMessage } from './components/message-item.vue';

/** AI 对话：左侧历史会话，右侧消息流（SSE 流式输出，设备控制需用户确认）。 */
const { t } = useI18n();
const scope = useAiScope();

const sessions = ref<ChatSession[]>([]);
const sessionId = ref<string | null>(null);
const messages = ref<UiMessage[]>([]);
const input = ref('');
const streaming = ref(false);
const stage = ref('');
const listEl = ref<HTMLElement | null>(null);
let controller: AbortController | null = null;
let seq = 0;

const canSend = computed(() => !streaming.value && !!input.value.trim() && scope.ready.value);
const showWelcome = computed(() => messages.value.length === 0);

/* ---------- 语音输入：MediaRecorder 录音 → iot-ai ASR → 回填输入框 ---------- */
const recording = ref(false);
const transcribing = ref(false);
const recordSeconds = ref(0);
let mediaStream: MediaStream | null = null;
let mediaRecorder: MediaRecorder | null = null;
let recordChunks: Blob[] = [];
let recordTimer: number | undefined;

/** 录音依赖安全上下文（HTTPS 或 localhost），HTTP 生产环境会被浏览器拒绝。 */
function micAvailable(): boolean {
  return !!navigator.mediaDevices?.getUserMedia && typeof MediaRecorder !== 'undefined';
}

async function startRecording() {
  if (recording.value || transcribing.value) return;
  if (!micAvailable() || !window.isSecureContext) {
    ElMessage.warning(t('ai.chat.micUnsupported'));
    return;
  }
  try {
    mediaStream = await navigator.mediaDevices.getUserMedia({ audio: true });
  } catch (error) {
    const name = (error as Error).name;
    ElMessage.error(name === 'NotAllowedError' ? t('ai.chat.micDenied') : t('ai.chat.micFailed'));
    return;
  }
  const mimeType = MediaRecorder.isTypeSupported('audio/webm;codecs=opus')
    ? 'audio/webm;codecs=opus'
    : undefined;
  mediaRecorder = mimeType ? new MediaRecorder(mediaStream, { mimeType }) : new MediaRecorder(mediaStream);
  recordChunks = [];
  mediaRecorder.ondataavailable = (event) => {
    if (event.data.size > 0) recordChunks.push(event.data);
  };
  mediaRecorder.onstop = () => void finishRecording();
  mediaRecorder.start();
  recording.value = true;
  recordSeconds.value = 0;
  recordTimer = window.setInterval(() => {
    recordSeconds.value += 1;
    // 60 秒上限（qwen3-asr-flash 支持更长，但对话场景足够且省流量）
    if (recordSeconds.value >= 60) stopRecording();
  }, 1000);
}

function stopRecording() {
  if (recording.value && mediaRecorder?.state === 'recording') {
    mediaRecorder.stop();
  }
  recording.value = false;
  if (recordTimer) {
    window.clearInterval(recordTimer);
    recordTimer = undefined;
  }
  mediaStream?.getTracks().forEach((track) => track.stop());
  mediaStream = null;
}

async function finishRecording() {
  if (!recordChunks.length) return;
  const blob = new Blob(recordChunks, { type: mediaRecorder?.mimeType || 'audio/webm' });
  recordChunks = [];
  transcribing.value = true;
  try {
    const text = await transcribeAudio(scope.orgCode.value, blob);
    if (text) {
      input.value = input.value ? `${input.value} ${text}` : text;
    } else {
      ElMessage.warning(t('ai.chat.asrEmpty'));
    }
  } catch (error) {
    ElMessage.error((error as Error).message || t('ai.chat.asrFailed'));
  } finally {
    transcribing.value = false;
  }
}

/* ---------- 语音播报：speechSynthesis 自动朗读 + 手动重听 ---------- */
const speechOk = speechSupported();
const autoSpeak = ref(speechOk && autoSpeakEnabled());

function toggleAutoSpeak() {
  autoSpeak.value = !autoSpeak.value;
  setAutoSpeak(autoSpeak.value);
  if (!autoSpeak.value) stopSpeaking();
}

function readAloud(message: UiMessage) {
  if (!autoSpeak.value || message.error || !message.content) return;
  speak(stripMarkdownForSpeech(message.content));
}

function newMessage(role: 'user' | 'assistant', content = ''): UiMessage {
  seq += 1;
  return { id: `m${seq}-${Date.now()}`, role, content };
}

function scrollToBottom() {
  nextTick(() => {
    const el = listEl.value;
    if (el) el.scrollTop = el.scrollHeight;
  });
}

/** 超管切换目标机构：会话按机构隔离，需要重新加载 */
function onOrgChange() {
  newChat();
  loadSessions();
}

async function loadSessions() {
  if (!scope.ready.value) return;
  try {
    sessions.value = await listSessions(scope.orgCode.value);
  } catch (error) {
    ElMessage.error((error as Error).message || t('ai.chat.loadSessionsFailed'));
  }
}

async function openSession(id: string) {
  if (streaming.value) stop();
  stopRecording();
  stopSpeaking();
  sessionId.value = id;
  messages.value = [];
  try {
    const data = await listMessages(scope.orgCode.value, id);
    messages.value = data.messages.map((m) => newMessage(m.role, m.content));
  } catch (error) {
    ElMessage.error((error as Error).message || t('ai.chat.loadMessagesFailed'));
  }
  scrollToBottom();
}

function newChat() {
  if (streaming.value) stop();
  stopRecording();
  stopSpeaking();
  sessionId.value = null;
  messages.value = [];
  input.value = '';
}

async function removeSession(id: string) {
  try {
    await deleteSession(scope.orgCode.value, id);
    sessions.value = sessions.value.filter((s) => s.id !== id);
    if (sessionId.value === id) newChat();
  } catch (error) {
    ElMessage.error((error as Error).message);
  }
}

function stop() {
  controller?.abort();
  controller = null;
}

/** 把一轮 SSE 事件应用到目标消息上；返回 whether 需要刷新会话列表 */
function applyEvent(target: UiMessage, event: ChatEvent): boolean {
  switch (event.type) {
    case 'session':
      sessionId.value = event.session_id;
      return true;
    case 'status':
      stage.value = event.stage;
      return false;
    case 'km_sources':
      target.sources = (event.sources || []).map((s) => ({ title: s.title, score: s.score }));
      return false;
    case 'delta':
      target.content += event.text;
      return false;
    case 'tool_call':
      target.steps = [...(target.steps || []), { id: event.id, name: event.name, done: false }];
      return false;
    case 'tool_result':
      target.steps = (target.steps || []).map((s) => (s.id === event.id ? { ...s, done: true, ok: event.ok } : s));
      return false;
    case 'control_request':
      target.control = { pendingId: event.pending_id, args: event.arguments, state: 'pending' };
      return false;
    case 'error':
      target.error = event.message;
      return false;
    default:
      return false;
  }
}

async function run(payload: StreamPayload, target: UiMessage) {
  streaming.value = true;
  stage.value = 'thinking';
  target.streaming = true;
  stopSpeaking();
  controller = new AbortController();
  try {
    let needSessions = false;
    await streamChat(scope.orgCode.value, payload, (event) => {
      if (applyEvent(target, event)) needSessions = true;
      if (event.type === 'delta' || event.type === 'tool_call' || event.type === 'control_request') scrollToBottom();
    }, controller.signal);
    if (needSessions) await loadSessions();
  } catch (error) {
    if ((error as Error).name !== 'AbortError') {
      target.error = (error as Error).message || t('ai.chat.streamFailed');
    }
  } finally {
    target.streaming = false;
    streaming.value = false;
    stage.value = '';
    controller = null;
    scrollToBottom();
    readAloud(target);
  }
}

async function send() {
  const text = input.value.trim();
  if (!text || streaming.value) return;
  input.value = '';
  messages.value.push(newMessage('user', text));
  // 必须持有响应式代理：直接改 push 前的原始对象不会触发界面更新
  const reply = reactive(newMessage('assistant'));
  messages.value.push(reply);
  scrollToBottom();
  await run({ content: text, session_id: sessionId.value }, reply);
}

/** 用户对设备控制请求的答复：确认后服务端才会下发指令 */
async function respond(message: UiMessage, payload: { pendingId: string; allow: boolean }) {
  if (message.control) message.control.state = payload.allow ? 'confirmed' : 'cancelled';
  const reply = reactive(newMessage('assistant'));
  messages.value.push(reply);
  // 确认轮的 content 不落库，但接口要求非空
  await run(
    {
      content: payload.allow ? t('ai.chat.confirm') : t('ai.chat.cancel'),
      confirm: { pending_id: payload.pendingId, allow: payload.allow },
    },
    reply,
  );
}

const stageText = computed(() => {
  if (!streaming.value) return '';
  if (stage.value === 'km_search') return t('ai.chat.kmSearching');
  return t('ai.chat.thinking');
});

watch(() => scope.ready.value, (ready) => {
  if (ready) {
    newChat();
    loadSessions();
  }
});

onMounted(() => {
  if (scope.ready.value) loadSessions();
});

onBeforeUnmount(() => {
  stopRecording();
  stopSpeaking();
});
</script>

<template>
  <div class="chat-page">
    <header class="chat-header">
      <h2 class="page-title">{{ $t('ai.chat.title') }}</h2>
      <OrgPicker v-if="scope.superAdmin.value" v-model="scope.orgCode.value" @update:model-value="onOrgChange" />
    </header>

    <el-alert v-if="!scope.ready.value" :title="$t('ai.common.needOrg')" type="warning" :closable="false" show-icon />

    <div v-else class="chat-layout">
      <aside class="chat-sessions">
        <el-button class="chat-sessions__new" type="primary" plain @click="newChat">
          {{ $t('ai.chat.newChat') }}
        </el-button>
        <div class="chat-sessions__label">{{ $t('ai.chat.sessions') }}</div>
        <div v-if="sessions.length === 0" class="chat-sessions__empty">{{ $t('ai.chat.noSessions') }}</div>
        <div
          v-for="item in sessions"
          :key="item.id"
          class="chat-sessions__item"
          :class="{ 'is-active': item.id === sessionId }"
          @click="openSession(item.id)"
        >
          <span class="chat-sessions__title">{{ item.title }}</span>
          <el-popconfirm
            :title="$t('ai.chat.deleteSession')"
            confirm-button-type="danger"
            @confirm="removeSession(item.id)"
          >
            <template #reference>
              <el-button
                class="chat-sessions__delete"
                link
                size="small"
                @click.stop
              >
                ×
              </el-button>
            </template>
          </el-popconfirm>
        </div>
      </aside>

      <section class="chat-main">
        <div ref="listEl" class="chat-list">
          <div v-if="showWelcome" class="chat-welcome">
            <div class="chat-welcome__title">{{ $t('ai.chat.assistant') }}</div>
            <p>{{ $t('ai.chat.welcome') }}</p>
          </div>
          <MessageItem
            v-for="message in messages"
            :key="message.id"
            :message="message"
            @respond="respond(message, $event)"
          />
          <div v-if="stageText" class="chat-stage">{{ stageText }}</div>
        </div>

        <footer class="chat-input">
          <el-input
            v-model="input"
            type="textarea"
            :rows="3"
            resize="none"
            :placeholder="$t('ai.chat.placeholder')"
            :disabled="!scope.ready.value"
            @keydown.enter.exact.prevent="send"
          />
          <div class="chat-input__actions">
            <el-tooltip :content="$t('ai.chat.micTip')" placement="top">
              <el-button
                v-if="!recording"
                class="chat-input__icon"
                circle
                :disabled="!scope.ready.value || streaming || transcribing"
                @click="startRecording"
              >{{ transcribing ? '⏳' : '🎤' }}</el-button>
              <el-button
                v-else
                class="chat-input__icon is-recording"
                circle
                type="danger"
                @click="stopRecording"
              >⏹ {{ recordSeconds }}s</el-button>
            </el-tooltip>
            <el-tooltip v-if="speechOk" :content="$t('ai.chat.autoSpeakTip')" placement="top">
              <el-button
                class="chat-input__icon"
                circle
                :type="autoSpeak ? 'primary' : 'default'"
                @click="toggleAutoSpeak"
              >🔊</el-button>
            </el-tooltip>
            <el-button v-if="streaming" @click="stop">{{ $t('ai.chat.stop') }}</el-button>
            <el-button v-else type="primary" :disabled="!canSend" @click="send">{{ $t('ai.chat.send') }}</el-button>
          </div>
        </footer>
      </section>
    </div>
  </div>
</template>

<style scoped>
.chat-page { display: flex; flex-direction: column; height: calc(100vh - 100px); min-height: 480px; padding: 20px 24px 24px; box-sizing: border-box; }
.chat-header { display: flex; align-items: center; justify-content: space-between; margin-bottom: 12px; }
.page-title { margin: 0; font-size: 20px; font-weight: 600; color: var(--el-text-color-primary); }
.chat-layout { display: flex; flex: 1; min-height: 0; gap: 16px; }
.chat-sessions { display: flex; flex-direction: column; flex: none; width: 240px; padding: 12px; border: 1px solid var(--el-border-color-lighter); border-radius: 8px; background: var(--el-bg-color); }
.chat-sessions__new { width: 100%; }
.chat-sessions__label { margin: 14px 0 6px; font-size: 12px; color: var(--el-text-color-secondary); }
.chat-sessions__empty { padding: 8px 4px; font-size: 13px; color: var(--el-text-color-placeholder); }
.chat-sessions__item { display: flex; align-items: center; justify-content: space-between; padding: 8px 10px; border-radius: 6px; font-size: 13px; color: var(--el-text-color-regular); cursor: pointer; }
.chat-sessions__item:hover { background: var(--el-fill-color-light); }
.chat-sessions__item.is-active { color: var(--el-color-primary); background: var(--el-color-primary-light-9); }
.chat-sessions__title { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.chat-sessions__delete { flex: none; margin-left: 6px; color: var(--el-text-color-placeholder); }
.chat-main { display: flex; flex: 1; flex-direction: column; min-width: 0; border: 1px solid var(--el-border-color-lighter); border-radius: 8px; background: var(--el-bg-color); }
.chat-list { flex: 1; overflow-y: auto; padding: 12px 8px; }
.chat-welcome { margin: 48px auto 0; max-width: 560px; padding: 20px 24px; border-radius: 10px; background: var(--el-fill-color-light); color: var(--el-text-color-regular); line-height: 1.8; }
.chat-welcome__title { margin-bottom: 6px; font-size: 16px; font-weight: 600; color: var(--el-text-color-primary); }
.chat-welcome p { margin: 0; }
.chat-stage { padding: 4px 16px; font-size: 12px; color: var(--el-text-color-secondary); }
.chat-input { display: flex; flex: none; gap: 12px; align-items: flex-end; padding: 12px; border-top: 1px solid var(--el-border-color-lighter); }
.chat-input :deep(.el-textarea) { flex: 1; }
.chat-input__actions { display: flex; flex: none; gap: 6px; align-items: center; }
.chat-input__icon { font-size: 16px; }
.chat-input__icon.is-recording { animation: mic-pulse 1.2s ease-in-out infinite; }
@keyframes mic-pulse { 50% { opacity: 0.55; } }
</style>
