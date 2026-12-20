<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import { listVideos, type VideoEntity } from '@/api/iot/video';
import DeviceTable from './components/device-table.vue';
import MonitorGrid from './components/monitor-grid.vue';
import VideoPlayerDialog from './components/video-player-dialog.vue';

/**
 * 视频管理入口：视频设备列表 / 视频监控 两个 Tab。
 *
 * <p>侧栏只渲染「产品目录 → 一级菜单」两级，故「视频管理」是 /iot 的直接子菜单，
 * 两个视图在同一页面内用 Tab 切换，Tab 状态写入路由 query 以便深链与刷新保持。</p>
 */
const { t } = useI18n();
const route = useRoute();
const router = useRouter();

type TabKey = 'devices' | 'monitor';

const videos = ref<VideoEntity[]>([]);
const loading = ref(false);
const playerVisible = ref(false);
const currentVideo = ref<VideoEntity | null>(null);
const playMode = ref<'live' | 'playback'>('live');

const activeTab = computed<TabKey>(() => (route.query.tab === 'monitor' ? 'monitor' : 'devices'));

/** 切换 Tab：写入路由 query，保证可深链、可刷新、可后退。 */
function onTabChange(name: string | number) {
  router.replace({ path: route.path, query: { ...route.query, tab: String(name) } });
}

async function load() {
  loading.value = true;
  try {
    const res = await listVideos();
    videos.value = res.data ?? [];
  } catch (error) {
    ElMessage.error((error as Error).message || t('video.loadFailed'));
  } finally {
    loading.value = false;
  }
}

function openPlayer(video: VideoEntity, mode: 'live' | 'playback') {
  currentVideo.value = video;
  playMode.value = mode;
  playerVisible.value = true;
}

onMounted(load);
</script>

<template>
  <div class="video-page">
    <h2 class="page-title">{{ $t('video.title') }}</h2>

    <el-tabs :model-value="activeTab" class="video-tabs" @tab-change="onTabChange">
      <el-tab-pane :label="$t('video.tabDevices')" name="devices">
        <DeviceTable
          :videos="videos"
          :loading="loading"
          @play="openPlayer($event, 'live')"
          @playback="openPlayer($event, 'playback')"
          @changed="load"
        />
      </el-tab-pane>
      <el-tab-pane :label="$t('video.tabMonitor')" name="monitor">
        <MonitorGrid
          :videos="videos"
          :loading="loading"
          @play="openPlayer($event, 'live')"
          @playback="openPlayer($event, 'playback')"
        />
      </el-tab-pane>
    </el-tabs>

    <VideoPlayerDialog
      v-model:visible="playerVisible"
      :video="currentVideo"
      :mode="playMode"
    />
  </div>
</template>

<style scoped>
.video-page { padding: 20px 24px 32px; }
.page-title { margin: 0 0 12px; font-size: 20px; font-weight: 600; color: #303133; }
.video-tabs :deep(.el-tabs__header) { margin-bottom: 12px; }
</style>
