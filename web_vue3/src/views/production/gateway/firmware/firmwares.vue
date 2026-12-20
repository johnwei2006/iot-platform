<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage, ElMessageBox, type UploadFile } from 'element-plus';
import {
  deleteFirmware,
  listFirmwares,
  updateFirmware,
  uploadFirmware,
  type FirmwareRecord,
} from '@/api/iot/firmwareUpgrade';

const { t } = useI18n();
const loading = ref(false);
const uploading = ref(false);
const uploadPercent = ref(0);
const uploaded = ref(false);
const rows = ref<FirmwareRecord[]>([]);
const total = ref(0);
const page = ref(1);
const size = ref(20);

const filters = reactive({
  transferProtocol: '',
  keyword: '',
  firmwareType: '' as number | '',
  differential: '' as number | '',
  dateRange: [] as string[],
});

const dialog = reactive({ visible: false });
const editingId = ref('');
const form = reactive({
  firmwareType: 1,
  version: '',
  transferProtocol: 'http',
  differential: 0,
  baseVersion: '',
  description: '',
  md5: '',
  filePath: '',
  fileSize: 0,
  file: null as File | null,
});

const typeOptions = [1, 2, 3, 4];

const typeName = (type?: number) => {
  if (!type) return '--';
  const key = `firmware.type_${type}`;
  const translated = t(key);
  return translated === key ? String(type) : translated;
};

const differentialName = (value?: number) => (value === 1 ? t('firmware.yes') : t('firmware.no'));

function formatSize(value?: number) {
  if (!value) return '--';
  if (value < 1024) return `${value} B`;
  if (value < 1024 * 1024) return `${(value / 1024).toFixed(1)} KB`;
  return `${(value / 1024 / 1024).toFixed(1)} MB`;
}

function formatTime(value?: string) {
  if (!value) return '--';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function indexMethod(index: number) {
  return (page.value - 1) * size.value + index + 1;
}

async function load() {
  loading.value = true;
  try {
    const res = await listFirmwares({
      page: page.value,
      size: size.value,
      transferProtocol: filters.transferProtocol || undefined,
      keyword: filters.keyword || undefined,
      firmwareType: filters.firmwareType === '' ? undefined : filters.firmwareType,
      differential: filters.differential === '' ? undefined : filters.differential,
      startDate: filters.dateRange[0],
      endDate: filters.dateRange[1],
    });
    rows.value = res.data?.records ?? [];
    total.value = res.data?.total ?? 0;
  } catch {
    ElMessage.error(t('firmware.loadFailed'));
  } finally {
    loading.value = false;
  }
}

function resetFilters() {
  filters.transferProtocol = '';
  filters.keyword = '';
  filters.firmwareType = '';
  filters.differential = '';
  filters.dateRange = [];
  page.value = 1;
  void load();
}

function closeDialog() {
  dialog.visible = false;
  uploaded.value = false;
}

function openCreate() {
  uploaded.value = false;
  editingId.value = '';
  form.firmwareType = 1;
  form.version = '';
  form.transferProtocol = 'http';
  form.differential = 0;
  form.baseVersion = '';
  form.description = '';
  form.md5 = '';
  form.filePath = '';
  form.fileSize = 0;
  form.file = null;
  dialog.visible = true;
}

function openEdit(row: FirmwareRecord) {
  uploaded.value = false;
  editingId.value = row.id;
  form.firmwareType = row.firmwareType;
  form.version = row.version;
  form.transferProtocol = row.transferProtocol;
  form.differential = row.differential;
  form.baseVersion = row.baseVersion ?? '';
  form.description = row.description ?? '';
  form.md5 = row.md5 ?? '';
  form.filePath = row.filePath ?? '';
  form.fileSize = row.fileSize ?? 0;
  form.file = null;
  dialog.visible = true;
}

function onFileChange(file: UploadFile) {
  if (!file.raw) return;
  form.file = file.raw;
  if (!editingId.value) {
    uploaded.value = false;
    form.md5 = '';
    form.filePath = '';
    form.fileSize = 0;
  }
}

async function submit() {
  if (!form.firmwareType) {
    ElMessage.warning(t('firmware.requiredType'));
    return;
  }
  if (!form.version.trim()) {
    ElMessage.warning(t('firmware.requiredVersion'));
    return;
  }
  if (!editingId.value && !form.file) {
    ElMessage.warning(t('firmware.requiredFile'));
    return;
  }
  uploading.value = true;
  uploadPercent.value = 0;
  try {
    if (editingId.value) {
      await updateFirmware(editingId.value, {
        firmwareType: form.firmwareType,
        version: form.version.trim(),
        transferProtocol: form.transferProtocol,
        differential: form.differential,
        baseVersion: form.baseVersion || undefined,
        description: form.description || undefined,
      });
    } else {
      const data = new FormData();
      data.append('file', form.file as File);
      data.append('firmwareType', String(form.firmwareType));
      data.append('version', form.version.trim());
      data.append('transferProtocol', form.transferProtocol);
      data.append('differential', String(form.differential));
      if (form.baseVersion) data.append('baseVersion', form.baseVersion);
      if (form.description) data.append('description', form.description);
      const res = await uploadFirmware(data, (percent) => { uploadPercent.value = percent; });
      form.md5 = res.data?.md5 ?? '';
      form.filePath = res.data?.filePath ?? '';
      form.fileSize = res.data?.fileSize ?? 0;
      uploaded.value = true;
    }
    page.value = 1;
    await load();
    if (uploaded.value) {
      ElMessage.success(t('firmware.uploadSuccess'));
    } else {
      ElMessage.success(t('firmware.saveSuccess'));
      closeDialog();
    }
  } catch (error) {
    ElMessage.error((error as Error).message || t('firmware.loadFailed'));
  } finally {
    uploading.value = false;
  }
}

async function remove(row: FirmwareRecord) {
  try {
    await ElMessageBox.confirm(t('firmware.deleteConfirm'), t('firmware.delete'), { type: 'warning' });
    await deleteFirmware(row.id);
    ElMessage.success(t('firmware.deleteSuccess'));
    await load();
  } catch {
    // 用户取消或接口错误由请求层提示
  }
}

onMounted(load);
</script>

<template>
  <div class="firmware-page">
    <div class="toolbar">
      <el-select v-model="filters.transferProtocol" clearable :placeholder="$t('firmware.transferProtocol')" style="width: 140px">
        <el-option label="http" value="http" />
        <el-option label="https" value="https" />
      </el-select>
      <el-input v-model="filters.keyword" clearable :placeholder="$t('firmware.keywordPlaceholder')" style="width: 200px" />
      <el-select v-model="filters.firmwareType" clearable :placeholder="$t('firmware.firmwareType')" style="width: 150px">
        <el-option v-for="type in typeOptions" :key="type" :label="typeName(type)" :value="type" />
      </el-select>
      <el-select v-model="filters.differential" clearable :placeholder="$t('firmware.differential')" style="width: 140px">
        <el-option :label="$t('firmware.yes')" :value="1" />
        <el-option :label="$t('firmware.no')" :value="0" />
      </el-select>
      <el-date-picker
        v-model="filters.dateRange"
        type="daterange"
        value-format="YYYY-MM-DD"
        :range-separator="$t('firmware.to')"
        :start-placeholder="$t('firmware.startDate')"
        :end-placeholder="$t('firmware.endDate')"
        style="width: 240px"
      />
      <el-button type="primary" @click="load">{{ $t('firmware.search') }}</el-button>
      <el-button @click="resetFilters">{{ $t('firmware.reset') }}</el-button>
      <el-button v-permission="'production:gateway_firmware:firmware:create'" type="primary" @click="openCreate">
        {{ $t('firmware.add') }}
      </el-button>
    </div>

    <el-table :data="rows" border stripe v-loading="loading" size="small">
      <el-table-column type="index" :index="indexMethod" :label="$t('firmware.seq')" width="60" />
      <el-table-column :label="$t('firmware.transferProtocol')" prop="transferProtocol" min-width="100" />
      <el-table-column :label="$t('firmware.firmwareType')" min-width="120">
        <template #default="{ row }">{{ typeName(row.firmwareType) }}</template>
      </el-table-column>
      <el-table-column :label="$t('firmware.version')" prop="version" min-width="120" show-overflow-tooltip />
      <el-table-column :label="$t('firmware.differential')" min-width="90">
        <template #default="{ row }">{{ differentialName(row.differential) }}</template>
      </el-table-column>
      <el-table-column :label="$t('firmware.differentialBase')" prop="baseVersion" min-width="120" show-overflow-tooltip />
      <el-table-column :label="$t('firmware.md5')" prop="md5" min-width="140" show-overflow-tooltip />
      <el-table-column :label="$t('firmware.filePath')" prop="filePath" min-width="180" show-overflow-tooltip />
      <el-table-column :label="$t('firmware.description')" prop="description" min-width="140" show-overflow-tooltip />
      <el-table-column :label="$t('firmware.fileSize')" min-width="100">
        <template #default="{ row }">{{ formatSize(row.fileSize) }}</template>
      </el-table-column>
      <el-table-column :label="$t('firmware.createdAt')" min-width="150">
        <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
      </el-table-column>
      <el-table-column :label="$t('firmware.actions')" width="130" fixed="right">
        <template #default="{ row }">
          <el-button v-permission="'production:gateway_firmware:firmware:edit'" link type="primary" size="small" @click="openEdit(row)">
            {{ $t('firmware.edit') }}
          </el-button>
          <el-button v-permission="'production:gateway_firmware:firmware:delete'" link type="danger" size="small" @click="remove(row)">
            {{ $t('firmware.delete') }}
          </el-button>
        </template>
      </el-table-column>
      <template #empty><div class="empty">{{ $t('firmware.empty') }}</div></template>
    </el-table>

    <div class="pager">
      <el-pagination
        background
        layout="total, sizes, prev, pager, next"
        :total="total"
        :current-page="page"
        :page-size="size"
        :page-sizes="[10, 20, 50, 100]"
        @current-change="(p: number) => { page = p; load(); }"
        @size-change="(s: number) => { size = s; page = 1; load(); }"
      />
    </div>

    <el-dialog v-model="dialog.visible" :title="editingId ? $t('firmware.edit') : $t('firmware.add')" width="620px">
      <el-alert v-if="uploaded" :title="$t('firmware.uploadSuccess')" type="success" :closable="false" show-icon class="upload-result" />
      <el-form label-width="110px" size="small">
        <el-form-item :label="$t('firmware.firmwareType')" required>
          <el-select v-model="form.firmwareType" :disabled="!!editingId" style="width: 100%">
            <el-option v-for="type in typeOptions" :key="type" :label="typeName(type)" :value="type" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('firmware.version')" required>
          <el-input v-model="form.version" :placeholder="$t('firmware.versionPlaceholder')" />
        </el-form-item>
        <el-form-item :label="$t('firmware.transferProtocol')">
          <el-input v-model="form.transferProtocol" />
        </el-form-item>
        <el-form-item :label="$t('firmware.differential')">
          <el-radio-group v-model="form.differential">
            <el-radio :value="0">{{ $t('firmware.no') }}</el-radio>
            <el-radio :value="1">{{ $t('firmware.yes') }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item :label="$t('firmware.differentialBase')">
          <el-input v-model="form.baseVersion" :placeholder="$t('firmware.baseVersionPlaceholder')" :disabled="form.differential !== 1" />
        </el-form-item>
        <el-form-item :label="$t('firmware.description')">
          <el-input v-model="form.description" type="textarea" :rows="2" :placeholder="$t('firmware.descriptionPlaceholder')" />
        </el-form-item>
        <el-form-item :label="$t('firmware.fileUpload')" required>
          <el-upload
            :auto-upload="false"
            :show-file-list="false"
            :disabled="!!editingId"
            :on-change="onFileChange"
            drag
          >
            <div class="upload-box">
              <div>{{ $t('firmware.fileUploadHint') }}</div>
              <div v-if="form.file" class="file-name">{{ form.file.name }}</div>
              <div v-if="uploading" class="progress">{{ uploadPercent }}%</div>
            </div>
          </el-upload>
        </el-form-item>
        <el-form-item :label="$t('firmware.md5')">
          <el-input :model-value="form.md5" disabled />
        </el-form-item>
        <el-form-item :label="$t('firmware.filePath')">
          <el-input :model-value="form.filePath" disabled />
        </el-form-item>
        <el-form-item :label="$t('firmware.fileSize')">
          <el-input :model-value="formatSize(form.fileSize)" disabled />
        </el-form-item>
      </el-form>
      <template #footer>
        <template v-if="uploaded">
          <el-button size="small" type="primary" @click="closeDialog">{{ $t('firmware.close') }}</el-button>
        </template>
        <template v-else>
          <el-button size="small" @click="closeDialog">{{ $t('common.cancel') }}</el-button>
          <el-button size="small" type="primary" :loading="uploading" @click="submit">{{ $t('common.save') }}</el-button>
        </template>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.toolbar { display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 12px; }
.pager { display: flex; justify-content: flex-end; margin-top: 12px; }
.empty { padding: 24px; color: #909399; text-align: center; }
.upload-result { margin-bottom: 12px; }
.upload-box { padding: 18px; color: #606266; font-size: 13px; text-align: center; }
.file-name { margin-top: 6px; color: #409eff; }
.progress { margin-top: 6px; color: #67c23a; }
:deep(.el-table th.el-table__cell) { background: #f5f7fa; color: #606266; font-weight: 600; }
:deep(.el-table .cell) { font-size: 13px; }
</style>
