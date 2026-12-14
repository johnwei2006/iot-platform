<script setup lang="ts">
import { computed, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import { Search } from '@element-plus/icons-vue';
import AreaSelect from '@/components/AreaSelect.vue';
import type { VideoEntity } from '@/api/iot/video';

/**
 * 视频设备列表：搜索设备名称 + 选择区域，表格支持多选。
 *
 * <p>与本仓库其它 IoT 列表页一致，过滤在前端本地完成，不分页。</p>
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

const nameFilter = ref('');
const areaFilter = ref('');
const selection = ref<VideoEntity[]>([]);

/** 本地过滤：设备名称模糊匹配 + 区域精确匹配。 */
const filtered = computed<VideoEntity[]>(() => {
  const name = nameFilter.value.trim().toLowerCase();
  return props.videos.filter((v) => {
    const matchName = !name || (v.cameraName ?? '').toLowerCase().includes(name);
    const matchArea = !areaFilter.value || v.areaId === areaFilter.value;
    return matchName && matchArea;
  });
});

function reset() {
  nameFilter.value = '';
  areaFilter.value = '';
  selection.value = [];
}

function onSelectionChange(rows: VideoEntity[]) {
  selection.value = rows;
}

/** 移动设备到区域：本期未开放后端接口，给出明确提示而不是死链。 */
function moveSelected() {
  ElMessage.info(t('video.moveNotSupported'));
}
</script>

<template>
  <div class="video-device">
    <div class="filter-bar">
      <el-input
        v-model="nameFilter"
        class="search-input"
        clearable
        :placeholder="$t('video.namePlaceholder')"
        :aria-label="$t('video.name')"
      >
        <template #prefix><el-icon><Search /></el-icon></template>
      </el-input>
      <AreaSelect v-model="areaFilter" class="area-select" :placeholder="$t('video.areaFilter')" />
      <el-button type="primary" @click="reset">{{ $t('common.search') }}</el-button>
      <el-button @click="reset">{{ $t('common.reset') }}</el-button>
      <el-button
        type="primary"
        plain
        :disabled="selection.length === 0"
        @click="moveSelected"
      >
        {{ $t('video.move') }}
      </el-button>
    </div>

    <div class="table-card" v-loading="loading">
      <el-table
        :data="filtered"
        border
        style="width: 100%"
        :empty-text="$t('video.empty')"
        @selection-change="onSelectionChange"
      >
        <el-table-column type="selection" width="48" align="center" />
        <el-table-column :label="$t('common.page')" type="index" width="60" align="center" />
        <el-table-column :label="$t('video.name')" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">{{ row.cameraName || '--' }}</template>
        </el-table-column>
        <el-table-column :label="$t('video.area')" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.areaName || $t('video.global') }}</template>
        </el-table-column>
        <el-table-column :label="$t('video.firm')" min-width="110" align="center">
          <template #default="{ row }">{{ row.firmName || '--' }}</template>
        </el-table-column>
        <el-table-column prop="deviceSerial" :label="$t('video.serial')" min-width="160" show-overflow-tooltip />
        <el-table-column :label="$t('video.channel')" width="90" align="center">
          <template #default="{ row }">{{ row.channel || '1' }}</template>
        </el-table-column>
        <el-table-column :label="$t('common.actions')" width="150" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="emit('play', row)">{{ $t('video.play') }}</el-button>
            <el-button
              v-if="row.firm === 1"
              link
              type="primary"
              @click="emit('playback', row)"
            >
              {{ $t('video.playback') }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<style scoped>
.filter-bar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 12px; }
.search-input { width: 200px; }
.area-select { width: 180px; }
.table-card { background: #fff; border: 1px solid #ebeef5; border-radius: 4px; padding: 4px; }
:deep(.el-table th.el-table__cell) { background: #f5f7fa; color: #606266; font-weight: 600; }
:deep(.el-table .cell) { font-size: 13px; }
</style>
