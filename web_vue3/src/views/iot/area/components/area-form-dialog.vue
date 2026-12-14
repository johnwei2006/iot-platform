<script setup lang="ts">
import type { AreaPoint } from '@/api/iot/area';

defineProps<{
  visible: boolean;
  mode: 'create' | 'edit';
  form: { areaName: string; labelAreaMu?: number };
  drawAreaMu?: number;
  boundaryPoints: AreaPoint[];
  saving: boolean;
}>();

const emit = defineEmits<{
  'update:visible': [value: boolean];
  save: [];
  'clear-boundary': [];
}>();
</script>

<template>
  <!--
    必须用非模态 + 穿透（modal=false + modal-penetrable）：本页的流程是「开表单 → 在地图上画边界 → 表单里回显面积 → 保存」，
    模态遮罩和全屏的 overlay-dialog 容器都会吞掉地图上的鼠标事件，导致 MouseTool 收不到点击、永远画不出边界。
    modal-penetrable 让遮罩容器 pointer-events:none、只有表单本体可交互；draggable 让用户把表单拖到一边再画。
  -->
  <el-dialog
    :model-value="visible"
    :title="mode === 'create' ? $t('area.createTitle') : $t('area.editTitle')"
    width="440px"
    :close-on-click-modal="false"
    :modal="false"
    modal-penetrable
    draggable
    @update:model-value="emit('update:visible', Boolean($event))"
  >
    <el-form :model="form" label-width="90px">
      <el-form-item :label="$t('area.name')" required>
        <el-input v-model="form.areaName" maxlength="128" :placeholder="$t('area.namePlaceholder')" />
      </el-form-item>
      <el-form-item :label="$t('area.drawArea')" required>
        <span class="readonly-area">{{ (drawAreaMu ?? 0).toFixed(2) }}{{ $t('area.mu') }}</span>
      </el-form-item>
      <el-form-item v-if="mode === 'create'" :label="$t('area.boundary')">
        <div class="boundary-row">
          <span class="point-hint">{{ $t('area.boundaryPoints', { count: boundaryPoints.length }) }}</span>
          <el-button link type="primary" @click="emit('clear-boundary')">{{ $t('area.clearBoundary') }}</el-button>
        </div>
      </el-form-item>
      <el-form-item :label="$t('area.labelArea')">
        <el-input-number
          v-model="form.labelAreaMu"
          :min="0"
          :precision="2"
          :step="0.1"
          controls-position="right"
          style="width: 100%"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="emit('update:visible', false)">{{ $t('common.cancel') }}</el-button>
      <el-button type="primary" :loading="saving" @click="emit('save')">{{ $t('common.save') }}</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.readonly-area { color: #606266; font-size: 14px; font-weight: 600; }
.boundary-row { display: flex; align-items: center; justify-content: space-between; width: 100%; }
.point-hint { color: #909399; font-size: 12px; }
</style>
