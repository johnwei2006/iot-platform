<script setup lang="ts">
import { reactive, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
  createVideoCredential,
  deleteVideoCredential,
  listVideoCredentials,
  updateVideoCredential,
  type VideoCredential,
  type VideoCredentialInput,
} from '@/api/iot/video';

const { t } = useI18n();

const props = defineProps<{ visible: boolean }>();
const emit = defineEmits<{ (e: 'update:visible', value: boolean): void }>();

const loading = ref(false);
const saving = ref(false);
const rows = ref<VideoCredential[]>([]);
const editingId = ref<string | null>(null);
const form = reactive<VideoCredentialInput>({
  orgCode: '',
  firm: 1,
  appKey: '',
  appSecret: '',
  sort: 0,
});

function close() {
  emit('update:visible', false);
}

async function load() {
  loading.value = true;
  try {
    const res = await listVideoCredentials();
    rows.value = res.data ?? [];
  } catch (error) {
    ElMessage.error((error as Error).message || t('video.loadFailed'));
  } finally {
    loading.value = false;
  }
}

function openCreate() {
  editingId.value = null;
  Object.assign(form, { orgCode: '', firm: 1, appKey: '', appSecret: '', sort: 0 });
}

function openEdit(row: VideoCredential) {
  editingId.value = row.id;
  Object.assign(form, {
    orgCode: row.orgCode ?? '',
    firm: row.firm,
    appKey: row.appKey,
    appSecret: '',
    sort: row.sort ?? 0,
  });
}

async function submit() {
  if (!form.appKey.trim() || (!editingId.value && !form.appSecret.trim())) {
    ElMessage.warning(t('common.requiredTip'));
    return;
  }
  saving.value = true;
  try {
    if (editingId.value) {
      await updateVideoCredential(editingId.value, form);
    } else {
      await createVideoCredential(form);
    }
    ElMessage.success(t('common.success'));
    openCreate();
    await load();
  } catch (error) {
    ElMessage.error((error as Error).message || t('common.failed'));
  } finally {
    saving.value = false;
  }
}

async function remove(row: VideoCredential) {
  try {
    await ElMessageBox.confirm(t('common.deleteConfirm'), t('common.deleteTitle'), { type: 'warning' });
    await deleteVideoCredential(row.id);
    ElMessage.success(t('common.success'));
    await load();
  } catch {
    // 取消或接口错误由请求层处理
  }
}

watch(
  () => props.visible,
  (visible) => {
    if (visible) {
      openCreate();
      void load();
    }
  },
  { immediate: true },
);
</script>

<template>
  <el-dialog
    :model-value="visible"
    :title="$t('video.credentials')"
    width="760px"
    @update:model-value="close"
  >
    <div class="credential-toolbar">
      <el-button size="small" type="primary" @click="openCreate">{{ $t('common.add') }}</el-button>
    </div>

    <el-table :data="rows" border size="small" v-loading="loading" class="credential-table">
      <el-table-column :label="$t('video.orgCode')" prop="orgCode" min-width="120" />
      <el-table-column :label="$t('video.firm')" min-width="100">
        <template #default="{ row }">{{ row.firmName || '--' }}</template>
      </el-table-column>
      <el-table-column :label="$t('video.appKey')" prop="appKey" min-width="180" show-overflow-tooltip />
      <el-table-column :label="$t('video.appSecret')" prop="appSecretMask" min-width="120" />
      <el-table-column :label="$t('common.actions')" width="140" align="center">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="openEdit(row)">{{ $t('common.edit') }}</el-button>
          <el-button link type="danger" size="small" @click="remove(row)">{{ $t('common.delete') }}</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-divider />
    <el-form :model="form" label-width="110px" size="small">
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item :label="$t('video.orgCode')">
            <el-input v-model="form.orgCode" :disabled="!!editingId" :placeholder="$t('video.orgCodeHint')" />
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item :label="$t('video.firm')">
            <el-select v-model="form.firm" style="width: 100%">
              <el-option :label="$t('video.firmYs')" :value="1" />
              <el-option :label="$t('video.firmLc')" :value="2" />
            </el-select>
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item :label="$t('video.appKey')" required>
            <el-input v-model="form.appKey" />
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item :label="$t('video.appSecret')" :required="!editingId">
            <el-input v-model="form.appSecret" type="password" show-password :placeholder="editingId ? $t('video.appSecretKeep') : ''" />
          </el-form-item>
        </el-col>
      </el-row>
    </el-form>

    <template #footer>
      <el-button size="small" @click="close">{{ $t('common.cancel') }}</el-button>
      <el-button size="small" type="primary" :loading="saving" @click="submit">
        {{ editingId ? $t('common.save') : $t('common.add') }}
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.credential-toolbar { display: flex; justify-content: flex-end; margin-bottom: 8px; }
.credential-table { max-height: 220px; overflow: auto; }
</style>
