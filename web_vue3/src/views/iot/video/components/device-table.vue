<script setup lang="ts">
import { computed, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Search, Setting } from '@element-plus/icons-vue';
import AreaSelect from '@/components/AreaSelect.vue';
import {
  allocateVideos,
  deleteVideo,
  moveVideo,
  type VideoEntity,
} from '@/api/iot/video';
import VideoFormDialog from './video-form-dialog.vue';
import CredentialDialog from './credential-dialog.vue';

/**
 * 视频设备列表：搜索/区域过滤 + 增删改 + 移动/分配 + 凭证配置 + 播放入口。
 */
const props = defineProps<{
  videos: VideoEntity[];
  loading?: boolean;
}>();

const emit = defineEmits<{
  (e: 'play', video: VideoEntity): void;
  (e: 'playback', video: VideoEntity): void;
  (e: 'changed'): void;
}>();

const { t } = useI18n();

const nameFilter = ref('');
const areaFilter = ref('');
const selection = ref<VideoEntity[]>([]);

const formVisible = ref(false);
const editingVideo = ref<VideoEntity | null>(null);
const credentialVisible = ref(false);
const moveVisible = ref(false);
const moveAreaId = ref<string | undefined>(undefined);
const allocateVisible = ref(false);
const targetOrgCode = ref('');
const busy = ref(false);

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

function openCreate() {
  editingVideo.value = null;
  formVisible.value = true;
}

function openEdit(row: VideoEntity) {
  editingVideo.value = row;
  formVisible.value = true;
}

function onSaved() {
  emit('changed');
}

async function remove(row: VideoEntity) {
  try {
    await ElMessageBox.confirm(t('common.deleteConfirm'), t('common.deleteTitle'), { type: 'warning' });
    await deleteVideo(row.id);
    ElMessage.success(t('common.success'));
    emit('changed');
  } catch {
    // 取消或接口错误由请求层处理
  }
}

function openMove() {
  if (selection.value.length === 0) return;
  moveAreaId.value = undefined;
  moveVisible.value = true;
}

async function submitMove() {
  busy.value = true;
  try {
    for (const row of selection.value) {
      await moveVideo(row.id, moveAreaId.value);
    }
    ElMessage.success(t('common.success'));
    moveVisible.value = false;
    emit('changed');
  } catch (error) {
    ElMessage.error((error as Error).message || t('common.failed'));
  } finally {
    busy.value = false;
  }
}

function openAllocate() {
  if (selection.value.length === 0) return;
  targetOrgCode.value = '';
  allocateVisible.value = true;
}

async function submitAllocate() {
  if (!targetOrgCode.value.trim()) {
    ElMessage.warning(t('common.requiredTip'));
    return;
  }
  busy.value = true;
  try {
    await allocateVideos(selection.value.map((v) => v.id), targetOrgCode.value.trim());
    ElMessage.success(t('common.success'));
    allocateVisible.value = false;
    emit('changed');
  } catch (error) {
    ElMessage.error((error as Error).message || t('common.failed'));
  } finally {
    busy.value = false;
  }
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
      <el-divider direction="vertical" />
      <el-button type="primary" plain @click="openCreate">{{ $t('common.add') }}</el-button>
      <el-button plain @click="credentialVisible = true">
        <el-icon><Setting /></el-icon>{{ $t('video.credentials') }}
      </el-button>
      <el-button plain :disabled="selection.length === 0" @click="openMove">{{ $t('video.move') }}</el-button>
      <el-button plain :disabled="selection.length === 0" @click="openAllocate">{{ $t('video.allocate') }}</el-button>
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
        <el-table-column :label="$t('common.actions')" width="230" align="center" fixed="right">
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
            <el-button link type="primary" @click="openEdit(row)">{{ $t('common.edit') }}</el-button>
            <el-button link type="danger" @click="remove(row)">{{ $t('common.delete') }}</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <VideoFormDialog v-model:visible="formVisible" :video="editingVideo" @saved="onSaved" />
    <CredentialDialog v-model:visible="credentialVisible" />

    <el-dialog v-model="moveVisible" :title="$t('video.move')" width="420px">
      <el-form label-width="90px" size="small">
        <el-form-item :label="$t('video.area')">
          <AreaSelect v-model="moveAreaId" :placeholder="$t('video.areaFilter')" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button size="small" @click="moveVisible = false">{{ $t('common.cancel') }}</el-button>
        <el-button size="small" type="primary" :loading="busy" @click="submitMove">{{ $t('common.confirm') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="allocateVisible" :title="$t('video.allocate')" width="420px">
      <el-form label-width="110px" size="small">
        <el-form-item :label="$t('video.targetOrg')">
          <el-input v-model="targetOrgCode" :placeholder="$t('video.targetOrgHint')" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button size="small" @click="allocateVisible = false">{{ $t('common.cancel') }}</el-button>
        <el-button size="small" type="primary" :loading="busy" @click="submitAllocate">{{ $t('common.confirm') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.filter-bar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 12px; }
.search-input { width: 200px; }
.area-select { width: 180px; }
.table-card { background: #fff; border: 1px solid #ebeef5; border-radius: 4px; padding: 4px; }
:deep(.el-table th.el-table__cell) { background: #f5f7fa; color: #606266; font-weight: 600; }
:deep(.el-table .cell) { font-size: 13px; }
:deep(.el-button .el-icon) { margin-right: 4px; }
</style>
