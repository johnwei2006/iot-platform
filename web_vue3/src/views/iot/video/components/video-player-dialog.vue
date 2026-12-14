<script setup lang="ts">
import { nextTick, onBeforeUnmount, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import type Hls from 'hls.js';
import { getVideoLive, getVideoPlayback, type VideoEntity } from '@/api/iot/video';

/**
 * 视频播放弹窗：flv / hls 通用播放。
 *
 * <p>不引厂商私有 SDK（EZUIKit / ImouPlayer），统一走后端实时申请的 HTTP 流地址：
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
  flvPlayer = FlvJs.createPlayer({ type: 'flv', url, isLive: true }, { enableWorker: false });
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
      ? await getVideoPlayback(target.id, 1)
      : await getVideoLive(target.id, 1);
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

watch(
  () => [props.visible, props.video?.id, props.mode] as const,
  ([visible]) => {
    if (visible) {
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
    width="820px"
    top="8vh"
    @update:model-value="close"
    @closed="destroyPlayer"
  >
    <div v-loading="loading" class="video-player">
      <video ref="videoEl" class="video-player__media" autoplay muted playsinline controls />
      <div v-if="failed" class="video-player__hint">
        {{ $t('video.playerFailed') }}
      </div>
    </div>
    <template #footer>
      <el-button @click="close">{{ $t('common.cancel') }}</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.video-player { position: relative; min-height: 460px; background: #1f2024; border-radius: 4px; overflow: hidden; }
.video-player__media { width: 100%; height: 460px; display: block; background: #1f2024; }
.video-player__hint { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; color: #ababab; font-size: 15px; }
</style>
