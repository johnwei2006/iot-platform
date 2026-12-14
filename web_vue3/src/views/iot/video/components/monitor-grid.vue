<script setup lang="ts">
import { computed } from 'vue';
import { useI18n } from 'vue-i18n';
import { VideoPlay } from '@element-plus/icons-vue';
import type { VideoEntity } from '@/api/iot/video';

/**
 * 视频监控卡片网格：缩略图 + 播放叠加层 + 区域|摄像头标题 + 区域标签 + 回放 + 在线状态。
 */
const props = defineProps<{
  videos: VideoEntity[];
  loading?: boolean;
}>();

const emit = defineEmits<{
  (e: 'play', video: VideoEntity): void;
  (e: 'playback', video: VideoEntity): void;
}>();

const { t } = useI18n();

/** 在线状态：1 在线 / 0 离线 / null 未知。 */
function statusOf(video: VideoEntity): 'onLine' | 'offLine' | 'uncertain' {
  if (video.status === 1) return 'onLine';
  if (video.status === 0) return 'offLine';
  return 'uncertain';
}

function statusLabel(video: VideoEntity): string {
  if (video.status === 1) return t('video.online');
  if (video.status === 0) return t('video.offline');
  return t('video.unknown');
}

/** 区域名，缺省显示「全局」。 */
function areaLabel(video: VideoEntity): string {
  return video.areaName || t('video.global');
}

const cards = computed<VideoEntity[]>(() => props.videos);
</script>

<template>
  <div class="video-grid" v-loading="loading">
    <el-empty v-if="!loading && cards.length === 0" :description="$t('video.empty')" :image-size="180" />
    <el-row :gutter="12" v-else>
      <el-col v-for="item in cards" :key="item.id" :xs="24" :sm="12" :md="8" :lg="6" class="video-grid__col">
        <el-card :body-style="{ padding: '0px' }" shadow="hover" class="video-card">
          <div class="video-card__content" @click="emit('play', item)">
            <div class="video-card__image">
              <img v-if="item.imageurl" :src="item.imageurl" :alt="item.cameraName" />
              <div v-else class="video-card__no-img">{{ $t('video.noImage') }}</div>
              <div class="video-card__cover">
                <el-icon :size="34"><VideoPlay /></el-icon>
              </div>
            </div>

            <div class="video-card__intro">
              <div class="video-card__title">
                <span class="video-card__area">{{ areaLabel(item) }}</span>
                <span class="video-card__sep">|</span>
                <span class="video-card__camera">{{ item.cameraName || '--' }}</span>
              </div>
              <el-tag :type="item.areaId ? 'warning' : 'info'" size="small" effect="light">
                {{ item.areaId ? $t('video.area') : $t('video.global') }}
              </el-tag>
            </div>

            <div v-if="item.firm === 1" class="video-card__playback">
              <el-button type="primary" size="small" @click.stop="emit('playback', item)">
                {{ $t('video.playback') }}
              </el-button>
            </div>

            <div class="video-card__status">
              <span class="video-card__badge" :class="statusOf(item)">
                <span class="video-card__dot"></span>
                <span class="video-card__status-text">{{ statusLabel(item) }}</span>
              </span>
            </div>
          </div>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<style scoped>
.video-grid { min-height: 120px; }
.video-grid__col { margin-bottom: 12px; }
.video-card { border-radius: 4px; overflow: hidden; }
.video-card__content { position: relative; overflow: hidden; cursor: pointer; }
.video-card__image { position: relative; height: 180px; background: #dcdfe6; }
.video-card__image img { display: block; width: 100%; height: 100%; object-fit: cover; background: #dcdfe6; }
.video-card__no-img { width: 100%; height: 100%; display: flex; align-items: center; justify-content: center; color: #909399; font-size: 13px; }
.video-card__cover { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; }
.video-card__cover :deep(.el-icon) { color: #fff; background: rgba(255, 255, 255, 0.6); border-radius: 50%; width: 60px; height: 60px; }
.video-card__intro { display: flex; align-items: center; justify-content: space-between; gap: 8px; padding: 12px; }
.video-card__title { display: flex; align-items: center; gap: 6px; color: #303133; font-size: 14px; line-height: 22px; min-width: 0; }
.video-card__area { max-width: 110px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.video-card__sep { color: #c0c4cc; }
.video-card__camera { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.video-card__playback { position: absolute; top: 10px; left: 10px; }
.video-card__status { position: absolute; top: 10px; right: 10px; }
.video-card__badge { display: inline-flex; align-items: center; gap: 5px; padding: 2px 8px; border-radius: 3px; color: #fff; font-size: 12px; line-height: 20px; }
.video-card__dot { width: 6px; height: 6px; border-radius: 50%; background: #fff; }
.video-card__badge.onLine { background: #67c23a; }
.video-card__badge.offLine { background: #f56c6c; }
.video-card__badge.uncertain { background: #cccccc; }
</style>
