<script setup lang="ts">
import { nextTick, onBeforeUnmount, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage, ElMessageBox } from 'element-plus';
import type Hls from 'hls.js';
import {
  addVideoPreset,
  captureVideo,
  controlVideo,
  deleteVideoPreset,
  getVideoLive,
  getVideoPlayback,
  listVideoPresets,
  moveVideoPreset,
  type VideoEntity,
  type VideoPreset,
} from '@/api/iot/video';

/**
 * 视频播放弹窗：直播/回放 + 码流切换 + 抓图 + 云台 + 预置点。
 *
 * <p>不引厂商私有 SDK，统一走后端实时申请的 HTTP 流地址：
 * 萤石走 flv.js，乐橙走 hls.js。</p>
 */
const { t } = useI18n();

const props = defineProps<{
  visible: boolean;
  /** 视频设备 */
  video?: VideoEntity | null;
  /** 播放模式：live=直播 playback=云回放 */
  mode?: 'live' | 'playback';
}>();

const emit = defineEmits<{
  (e: 'update:visible', value: boolean): void;
}>();

const videoEl = ref<HTMLVideoElement | null>(null);
const loading = ref(false);
const failed = ref(false);
const quality = ref(1);
const playbackRange = ref<string[]>([]);
const presets = ref<VideoPreset[]>([]);
const snapshotUrl = ref('');
const snapshotVisible = ref(false);
const busy = ref(false);

/** flv.js 播放器实例：只声明用到的几个方法，结构上与库类型兼容。 */
type FlvPlayer = {
  attachMediaElement(element: HTMLMediaElement): void;
  load(): void;
  unload(): void;
  destroy(): void;
};

let flvPlayer: FlvPlayer | null = null;
let hls: Hls | null = null;

/** 关闭弹窗并清理播放器。 */
function close() {
  emit('update:visible', false);
}

/** 销毁播放器实例，释放解码器与网络连接。 */
function destroyPlayer() {
  if (flvPlayer) {
    try {
      flvPlayer.unload();
      flvPlayer.destroy();
    } catch (error) {
      console.error('[video] 释放 flv 播放器失败:', error);
    }
    flvPlayer = null;
  }
  if (hls) {
    try {
      hls.destroy();
    } catch (error) {
      console.error('[video] 释放 hls 播放器失败:', error);
    }
    hls = null;
  }
}

/** 用 flv.js 播放 flv 流。 */
async function playFlv(url: string) {
  const element = videoEl.value;
  if (!element) return;
  const { default: FlvJs } = await import('flv.js');
  if (!FlvJs.isSupported()) {
    failed.value = true;
    return;
  }
  flvPlayer = FlvJs.createPlayer({ type: 'flv', url, isLive: props.mode !== 'playback' }, { enableWorker: false });
  flvPlayer.attachMediaElement(element);
  flvPlayer.load();
  element.play().catch(() => {
    // 浏览器自动播放策略拦截时，用户点一下播放即可
  });
}

/** 用 hls.js 播放 hls 流。 */
async function playHls(url: string) {
  const element = videoEl.value;
  if (!element) return;
  const { default: Hls } = await import('hls.js');
  if (Hls.isSupported()) {
    hls = new Hls({ enableWorker: false });
    hls.loadSource(url);
    hls.attachMedia(element);
    element.play().catch(() => {
      // 同上：自动播放被拦截时忽略
    });
  } else if (element.canPlayType('application/vnd.apple.mpegurl')) {
    // Safari 原生支持 HLS
    element.src = url;
    element.play().catch(() => {
      // 同上
    });
  } else {
    failed.value = true;
  }
}

/** 取流地址并挂载播放器。 */
async function start() {
  const target = props.video;
  if (!target) return;
  loading.value = true;
  failed.value = false;
  destroyPlayer();
  try {
    const res = props.mode === 'playback'
      ? await getVideoPlayback(
          target.id,
          quality.value,
          playbackRange.value[0] || undefined,
          playbackRange.value[1] || undefined,
        )
      : await getVideoLive(target.id, quality.value);
    const stream = res.data;
    if (!stream?.url) {
      failed.value = true;
      return;
    }
    await nextTick();
    if (stream.protocol === 'hls') {
      await playHls(stream.url);
    } else {
      await playFlv(stream.url);
    }
  } catch (error) {
    // 业务码失败（如凭证未配置）由拦截器 reject，这里给出明确提示
    const message = (error as { message?: string })?.message;
    ElMessage.error(message || t('video.streamFailed'));
    failed.value = true;
  } finally {
    loading.value = false;
  }
}

/** 加载预置点（仅萤石）。 */
async function loadPresets() {
  if (!props.video || props.video.firm !== 1) {
    presets.value = [];
    return;
  }
  try {
    const res = await listVideoPresets(props.video.id);
    presets.value = res.data ?? [];
  } catch {
    presets.value = [];
  }
}

/** 云台控制。 */
async function ptz(direction: number, startMove: boolean) {
  if (!props.video) return;
  try {
    await controlVideo(props.video.id, direction, startMove);
  } catch (error) {
    ElMessage.error((error as Error).message || t('video.controlFailed'));
  }
}

/** 抓图。 */
async function capture() {
  if (!props.video) return;
  busy.value = true;
  try {
    const res = await captureVideo(props.video.id);
    if (!res.data) throw new Error(t('video.captureFailed'));
    snapshotUrl.value = res.data;
    snapshotVisible.value = true;
  } catch (error) {
    ElMessage.error((error as Error).message || t('video.captureFailed'));
  } finally {
    busy.value = false;
  }
}

/** 新增预置点。 */
async function addPreset() {
  if (!props.video) return;
  try {
    const { value } = await ElMessageBox.prompt(t('video.presetNameHint'), t('video.addPreset'), {
      confirmButtonText: t('common.confirm'),
      cancelButtonText: t('common.cancel'),
    });
    if (!value || !value.trim()) return;
    busy.value = true;
    await addVideoPreset(props.video.id, { presetName: value.trim() });
    ElMessage.success(t('common.success'));
    await loadPresets();
  } catch (error) {
    if ((error as { message?: string })?.message) {
      ElMessage.error((error as Error).message || t('common.failed'));
    }
  } finally {
    busy.value = false;
  }
}

/** 调用预置点。 */
async function movePreset(preset: VideoPreset) {
  if (!props.video) return;
  try {
    await moveVideoPreset(props.video.id, preset.presetIndex);
    ElMessage.success(t('common.success'));
  } catch (error) {
    ElMessage.error((error as Error).message || t('common.failed'));
  }
}

/** 删除预置点。 */
async function removePreset(preset: VideoPreset) {
  if (!props.video) return;
  try {
    await ElMessageBox.confirm(t('common.deleteConfirm'), t('common.deleteTitle'), { type: 'warning' });
    await deleteVideoPreset(props.video.id, preset.id);
    ElMessage.success(t('common.success'));
    await loadPresets();
  } catch {
    // 取消或接口错误由请求层处理
  }
}

watch(
  () => [props.visible, props.video?.id, props.mode] as const,
  ([visible]) => {
    if (visible) {
      quality.value = 1;
      playbackRange.value = [];
      void loadPresets();
      start();
    } else {
      destroyPlayer();
      failed.value = false;
    }
  },
);

onBeforeUnmount(destroyPlayer);
</script>

<template>
  <el-dialog
    :model-value="visible"
    :title="mode === 'playback' ? $t('video.playbackTitle') : $t('video.liveTitle')"
    width="900px"
    top="6vh"
    @update:model-value="close"
    @closed="destroyPlayer"
  >
    <div class="player-toolbar">
      <el-radio-group v-model="quality" size="small" @change="start">
        <el-radio-button :value="1">{{ $t('video.hd') }}</el-radio-button>
        <el-radio-button :value="2">{{ $t('video.sd') }}</el-radio-button>
      </el-radio-group>
      <el-button size="small" :loading="busy" @click="capture">{{ $t('video.capture') }}</el-button>
      <el-button size="small" @click="start">{{ $t('video.refreshStream') }}</el-button>
    </div>

    <div v-if="mode === 'playback'" class="playback-bar">
      <el-date-picker
        v-model="playbackRange"
        type="datetimerange"
        value-format="YYYY-MM-DD HH:mm:ss"
        format="YYYY-MM-DD HH:mm:ss"
        :range-separator="$t('video.to')"
        :start-placeholder="$t('video.startTime')"
        :end-placeholder="$t('video.endTime')"
        size="small"
      />
      <el-button size="small" type="primary" @click="start">{{ $t('video.query') }}</el-button>
    </div>

    <div v-loading="loading" class="video-player">
      <video ref="videoEl" class="video-player__media" autoplay muted playsinline controls />
      <div v-if="failed" class="video-player__hint">
        {{ $t('video.playerFailed') }}
      </div>
    </div>

    <div v-if="mode === 'live'" class="control-panel">
      <div class="control-block">
        <div class="control-title">{{ $t('video.ptz') }}</div>
        <div class="ptz-grid">
          <el-button size="small" @mousedown="ptz(2, true)" @mouseup="ptz(2, false)" @mouseleave="ptz(2, false)">↑</el-button>
          <el-button size="small" @mousedown="ptz(0, true)" @mouseup="ptz(0, false)" @mouseleave="ptz(0, false)">←</el-button>
          <el-button size="small" @mousedown="ptz(1, true)" @mouseup="ptz(1, false)" @mouseleave="ptz(1, false)">→</el-button>
          <el-button size="small" @mousedown="ptz(3, true)" @mouseup="ptz(3, false)" @mouseleave="ptz(3, false)">↓</el-button>
          <el-button size="small" @mousedown="ptz(8, true)" @mouseup="ptz(8, false)" @mouseleave="ptz(8, false)">+</el-button>
          <el-button size="small" @mousedown="ptz(9, true)" @mouseup="ptz(9, false)" @mouseleave="ptz(9, false)">−</el-button>
        </div>
      </div>
      <div v-if="video?.firm === 1" class="control-block preset-block">
        <div class="control-title">
          {{ $t('video.presets') }}
          <el-button link type="primary" size="small" :loading="busy" @click="addPreset">
            {{ $t('common.add') }}
          </el-button>
        </div>
        <div class="preset-list">
          <el-tag v-for="preset in presets" :key="preset.id" size="small" class="preset-item">
            <span @click="movePreset(preset)">{{ preset.presetIndex }}. {{ preset.presetName || '--' }}</span>
            <el-button link type="danger" size="small" @click="removePreset(preset)">×</el-button>
          </el-tag>
          <span v-if="presets.length === 0" class="preset-empty">{{ $t('video.noPreset') }}</span>
        </div>
      </div>
    </div>

    <template #footer>
      <el-button @click="close">{{ $t('common.cancel') }}</el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="snapshotVisible" :title="$t('video.capture')" width="760px">
    <el-image :src="snapshotUrl" fit="contain" style="width: 100%; min-height: 360px" />
  </el-dialog>
</template>

<style scoped>
.player-toolbar { display: flex; align-items: center; gap: 10px; margin-bottom: 8px; }
.playback-bar { display: flex; align-items: center; gap: 8px; margin-bottom: 8px; }
.video-player { position: relative; min-height: 460px; background: #1f2024; border-radius: 4px; overflow: hidden; }
.video-player__media { width: 100%; height: 460px; display: block; background: #1f2024; }
.video-player__hint { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; color: #ababab; font-size: 15px; }
.control-panel { display: flex; gap: 24px; margin-top: 12px; }
.control-title { margin-bottom: 8px; color: #606266; font-size: 13px; font-weight: 600; }
.ptz-grid { display: grid; grid-template-columns: repeat(3, 44px); gap: 6px; }
.preset-block { flex: 1; }
.preset-list { display: flex; flex-wrap: wrap; gap: 6px; }
.preset-item { cursor: pointer; }
.preset-empty { color: #909399; font-size: 13px; }
</style>
