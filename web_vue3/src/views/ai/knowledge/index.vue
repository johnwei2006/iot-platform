<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import {
  deleteDocument,
  listDocuments,
  rebuildDocument,
  searchDocuments,
  uploadDocument,
  type KmDocument,
  type KmHit,
} from '@/api/ai';
import { useAiScope } from '@/api/ai/client';
import OrgPicker from '../components/org-picker.vue';

/** 知识库管理：文档上传（自动解析 / 分块 / 向量化入库）、列表、重建索引、删除，以及检索测试。 */
const { t } = useI18n();
const scope = useAiScope();

const documents = ref<KmDocument[]>([]);
const loading = ref(false);
const uploading = ref(false);
const uploadTitle = ref('');
const pendingFile = ref<File | null>(null);
const rebuilding = ref<string | null>(null);
const query = ref('');
const hits = ref<KmHit[] | null>(null);
const searching = ref(false);

const acceptTypes = '.pdf,.docx,.xlsx,.txt,.md';
const canUpload = computed(() => !!pendingFile.value && !uploading.value && scope.ready.value);

async function load() {
  if (!scope.ready.value) {
    documents.value = [];
    return;
  }
  loading.value = true;
  try {
    documents.value = await listDocuments(scope.orgCode.value);
  } catch (error) {
    ElMessage.error((error as Error).message || t('ai.knowledge.loadFailed'));
  } finally {
    loading.value = false;
  }
}

function onFileChange(_file: unknown, files: { raw?: File }[]) {
  const raw = files[files.length - 1]?.raw;
  pendingFile.value = raw || null;
}

function onFileExceed() {
  ElMessage.warning(t('ai.knowledge.uploadTip'));
}

async function submitUpload() {
  const file = pendingFile.value;
  if (!file) return;
  uploading.value = true;
  try {
    const doc = await uploadDocument(scope.orgCode.value, file, uploadTitle.value);
    ElMessage.success(t('ai.knowledge.uploadSuccess', { title: doc.title, count: doc.chunkCount }));
    pendingFile.value = null;
    uploadTitle.value = '';
    await load();
  } catch (error) {
    ElMessage.error((error as Error).message || t('ai.knowledge.uploadFailed'));
    // 文档已登记但索引失败时，列表里会出现 FAILED 记录，刷新让用户看到原因
    await load();
  } finally {
    uploading.value = false;
  }
}

async function rebuild(doc: KmDocument) {
  rebuilding.value = doc.id;
  try {
    await rebuildDocument(scope.orgCode.value, doc.id);
    ElMessage.success(t('ai.knowledge.rebuildSuccess', { title: doc.title }));
    await load();
  } catch (error) {
    ElMessage.error((error as Error).message || t('ai.knowledge.rebuildFailed'));
    await load();
  } finally {
    rebuilding.value = null;
  }
}

async function remove(doc: KmDocument) {
  try {
    await deleteDocument(scope.orgCode.value, doc.id);
    ElMessage.success(t('ai.knowledge.deleteSuccess'));
    await load();
  } catch (error) {
    ElMessage.error((error as Error).message);
  }
}

async function search() {
  const text = query.value.trim();
  if (!text) return;
  searching.value = true;
  try {
    hits.value = await searchDocuments(scope.orgCode.value, text, 5);
  } catch (error) {
    ElMessage.error((error as Error).message);
  } finally {
    searching.value = false;
  }
}

function formatSize(size: number | null): string {
  if (!size) return '-';
  if (size < 1024) return `${size} B`;
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`;
  return `${(size / 1024 / 1024).toFixed(1)} MB`;
}

function statusType(status: KmDocument['status']): 'success' | 'warning' | 'danger' {
  return status === 'READY' ? 'success' : status === 'FAILED' ? 'danger' : 'warning';
}

function statusText(status: KmDocument['status']): string {
  const key = status === 'READY' ? 'ai.knowledge.statusReady' : status === 'FAILED' ? 'ai.knowledge.statusFailed' : 'ai.knowledge.statusPending';
  return t(key);
}

onMounted(load);
</script>

<template>
  <div class="km-page">
    <header class="km-header">
      <h2 class="page-title">{{ $t('ai.knowledge.title') }}</h2>
      <OrgPicker v-if="scope.superAdmin.value" v-model="scope.orgCode.value" @update:model-value="load" />
    </header>

    <el-alert v-if="!scope.ready.value" :title="$t('ai.common.needOrg')" type="warning" :closable="false" show-icon />

    <div v-else class="km-upload">
      <el-upload
        class="km-upload__picker"
        drag
        :accept="acceptTypes"
        :auto-upload="false"
        :show-file-list="false"
        :limit="1"
        :on-change="onFileChange"
        :on-exceed="onFileExceed"
      >
        <div class="km-upload__text">
          <strong>{{ pendingFile ? pendingFile.name : $t('ai.knowledge.upload') }}</strong>
          <span>{{ $t('ai.knowledge.uploadTip') }}</span>
        </div>
      </el-upload>
      <el-input
        v-model="uploadTitle"
        class="km-upload__title"
        :placeholder="$t('ai.knowledge.titlePlaceholder')"
        :maxlength="255"
      />
      <el-button type="primary" :loading="uploading" :disabled="!canUpload" @click="submitUpload">
        {{ $t('ai.knowledge.upload') }}
      </el-button>
    </div>

    <div class="km-search">
      <el-input
        v-model="query"
        :placeholder="$t('ai.knowledge.searchPlaceholder')"
        clearable
        @keyup.enter="search"
        @clear="hits = null"
      >
        <template #append>
          <el-button :loading="searching" @click="search">{{ $t('ai.knowledge.search') }}</el-button>
        </template>
      </el-input>
      <div v-if="hits" class="km-search__result">
        <div class="km-search__label">{{ $t('ai.knowledge.searchResult') }}</div>
        <div v-if="hits.length === 0" class="km-search__empty">{{ $t('ai.knowledge.noHit') }}</div>
        <div v-for="hit in hits" :key="hit.chunk_id" class="km-hit">
          <div class="km-hit__meta">
            <span class="km-hit__title">{{ hit.doc_title }}</span>
            <span class="km-hit__score">{{ $t('ai.knowledge.score') }} {{ (hit.score * 100).toFixed(0) }}%</span>
          </div>
          <div class="km-hit__content">{{ hit.content }}</div>
        </div>
      </div>
    </div>

    <el-table :data="documents" v-loading="loading" :empty-text="$t('ai.knowledge.empty')" stripe>
      <el-table-column prop="title" :label="$t('ai.knowledge.docTitle')" min-width="200" show-overflow-tooltip />
      <el-table-column :label="$t('ai.knowledge.fileName')" min-width="200" show-overflow-tooltip>
        <template #default="{ row }">
          <span>{{ row.fileName || '-' }}</span>
          <span class="km-size">{{ formatSize(row.fileSize) }}</span>
        </template>
      </el-table-column>
      <el-table-column :label="$t('ai.knowledge.status')" width="110">
        <template #default="{ row }">
          <el-tooltip v-if="row.status === 'FAILED' && row.errorMsg" :content="row.errorMsg" placement="top">
            <el-tag :type="statusType(row.status)" size="small">{{ statusText(row.status) }}</el-tag>
          </el-tooltip>
          <el-tag v-else :type="statusType(row.status)" size="small">{{ statusText(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="chunkCount" :label="$t('ai.knowledge.chunkCount')" width="100" />
      <el-table-column prop="createTime" :label="$t('ai.knowledge.createTime')" width="180" />
      <el-table-column :label="$t('ai.knowledge.actions')" width="190" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" :loading="rebuilding === row.id" @click="rebuild(row)">
            {{ $t('ai.knowledge.rebuild') }}
          </el-button>
          <el-popconfirm :title="$t('ai.knowledge.deleteConfirm', { title: row.title })" confirm-button-type="danger" @confirm="remove(row)">
            <template #reference>
              <el-button link type="danger">{{ $t('ai.knowledge.remove') }}</el-button>
            </template>
          </el-popconfirm>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<style scoped>
.km-page { padding: 20px 24px 32px; }
.km-header { display: flex; align-items: center; justify-content: space-between; margin-bottom: 16px; }
.page-title { margin: 0; font-size: 20px; font-weight: 600; color: var(--el-text-color-primary); }
.km-upload { display: flex; gap: 12px; align-items: center; margin-bottom: 16px; padding: 16px; border: 1px solid var(--el-border-color-lighter); border-radius: 8px; background: var(--el-bg-color); }
.km-upload__picker { width: 360px; }
.km-upload__picker :deep(.el-upload-dragger) { padding: 14px 18px; }
.km-upload__text { display: flex; flex-direction: column; gap: 4px; font-size: 13px; line-height: 1.5; }
.km-upload__text strong { color: var(--el-color-primary); }
.km-upload__text span { color: var(--el-text-color-secondary); font-weight: normal; }
.km-upload__title { flex: 1; max-width: 420px; }
.km-search { margin-bottom: 16px; padding: 16px; border: 1px solid var(--el-border-color-lighter); border-radius: 8px; background: var(--el-bg-color); }
.km-search__label { margin: 12px 0 8px; font-size: 13px; font-weight: 600; color: var(--el-text-color-regular); }
.km-search__empty { font-size: 13px; color: var(--el-text-color-placeholder); }
.km-hit { padding: 10px 12px; border-radius: 6px; background: var(--el-fill-color-light); }
.km-hit + .km-hit { margin-top: 8px; }
.km-hit__meta { display: flex; justify-content: space-between; font-size: 13px; color: var(--el-text-color-regular); }
.km-hit__title { font-weight: 600; }
.km-hit__score { color: var(--el-color-primary); }
.km-hit__content { margin-top: 4px; font-size: 13px; line-height: 1.7; color: var(--el-text-color-secondary); }
.km-size { margin-left: 8px; font-size: 12px; color: var(--el-text-color-placeholder); }
</style>
