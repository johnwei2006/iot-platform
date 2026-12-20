<script setup lang="ts">
import { reactive, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import AreaSelect from '@/components/AreaSelect.vue';
import { createVideo, updateVideo, type VideoEntity, type VideoInput } from '@/api/iot/video';

const { t } = useI18n();

const props = defineProps<{
  visible: boolean;
  video?: VideoEntity | null;
}>();

const emit = defineEmits<{
  (e: 'update:visible', value: boolean): void;
  (e: 'saved'): void;
}>();

const saving = ref(false);
const form = reactive<VideoInput>({
  cameraName: '',
  sourceCode: '',
  orgCode: '',
  areaId: undefined,
  firm: 1,
  deviceSerial: '',
  channel: '1',
  imageurl: '',
  longitude: '',
  latitude: '',
  appkey: '',
  isHide: 0,
  isCameraTask: 0,
  sort: 0,
});

function close() {
  emit('update:visible', false);
}

function reset() {
  const row = props.video;
  Object.assign(form, {
    cameraName: row?.cameraName ?? '',
    sourceCode: row?.sourceCode ?? '',
    orgCode: row?.orgCode ?? '',
    areaId: row?.areaId ?? undefined,
    firm: row?.firm ?? 1,
    deviceSerial: row?.deviceSerial ?? '',
    channel: row?.channel ?? '1',
    imageurl: row?.imageurl ?? '',
    longitude: row?.longitude ?? '',
    latitude: row?.latitude ?? '',
    appkey: row?.appkey ?? '',
    isHide: row?.isHide ?? 0,
    isCameraTask: row?.isCameraTask ?? 0,
    sort: row?.sort ?? 0,
  });
}

async function submit() {
  if (!form.cameraName?.trim() || !form.deviceSerial?.trim()) {
    ElMessage.warning(t('common.requiredTip'));
    return;
  }
  saving.value = true;
  try {
    const payload: VideoInput = { ...form };
    if (props.video?.id) {
      await updateVideo(props.video.id, payload);
    } else {
      await createVideo(payload);
    }
    ElMessage.success(t('common.success'));
    emit('saved');
    close();
  } catch (error) {
    ElMessage.error((error as Error).message || t('common.failed'));
  } finally {
    saving.value = false;
  }
}

watch(
  () => [props.visible, props.video?.id] as const,
  ([visible]) => {
    if (visible) reset();
  },
  { immediate: true },
);
</script>

<template>
  <el-dialog
    :model-value="visible"
    :title="video ? $t('common.edit') : $t('common.add')"
    width="680px"
    @update:model-value="close"
  >
    <el-form :model="form" label-width="110px" size="small">
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item :label="$t('video.name')" required>
            <el-input v-model="form.cameraName" />
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item :label="$t('video.sourceCode')">
            <el-input v-model="form.sourceCode" />
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item :label="$t('video.firm')">
            <el-select v-model="form.firm" style="width: 100%">
              <el-option :label="$t('video.firmYs')" :value="1" />
              <el-option :label="$t('video.firmLc')" :value="2" />
            </el-select>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item :label="$t('video.serial')" required>
            <el-input v-model="form.deviceSerial" />
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item :label="$t('video.channel')">
            <el-input v-model="form.channel" />
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item :label="$t('video.area')">
            <AreaSelect v-model="form.areaId" :placeholder="$t('video.areaFilter')" />
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item :label="$t('video.longitude')">
            <el-input v-model="form.longitude" />
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item :label="$t('video.latitude')">
            <el-input v-model="form.latitude" />
          </el-form-item>
        </el-col>
      </el-row>
      <el-form-item :label="$t('video.imageUrl')">
        <el-input v-model="form.imageurl" />
      </el-form-item>
      <el-form-item v-if="!video" :label="$t('video.orgCode')">
        <el-input v-model="form.orgCode" :placeholder="$t('video.orgCodeHint')" />
      </el-form-item>
      <el-row :gutter="12">
        <el-col :span="8">
          <el-form-item :label="$t('video.hide')">
            <el-switch v-model="form.isHide" :active-value="1" :inactive-value="0" />
          </el-form-item>
        </el-col>
        <el-col :span="8">
          <el-form-item :label="$t('video.cameraTask')">
            <el-switch v-model="form.isCameraTask" :active-value="1" :inactive-value="0" />
          </el-form-item>
        </el-col>
        <el-col :span="8">
          <el-form-item :label="$t('video.sort')">
            <el-input-number v-model="form.sort" :min="0" controls-position="right" style="width: 100%" />
          </el-form-item>
        </el-col>
      </el-row>
    </el-form>
    <template #footer>
      <el-button size="small" @click="close">{{ $t('common.cancel') }}</el-button>
      <el-button size="small" type="primary" :loading="saving" @click="submit">
        {{ $t('common.save') }}
      </el-button>
    </template>
  </el-dialog>
</template>
