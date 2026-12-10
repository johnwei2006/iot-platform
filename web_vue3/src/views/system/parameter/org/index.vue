<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import {
  fetchOrgParameters,
  updateOrgParameter,
  type OrgParameterRecord,
} from '@/api/system/parameter';
import { fetchProducts } from '@/api/system/product';
import { fetchOrgTree } from '@/api/system/org';
import { useUserStore } from '@/stores/modules/user';
import { resolveBrandIcon } from '@/utils/brand';
import type { OrgNode, ProductRecord } from '@/types';

const { t } = useI18n();
const userStore = useUserStore();
const IMAGE_PARAM_TYPE = 4;
const tree = ref<OrgNode[]>([]);
const selectedCode = ref('');
const keyword = ref('');
const module = ref('');
const products = ref<ProductRecord[]>([]);
const rows = ref<OrgParameterRecord[]>([]);
const total = ref(0);
const page = ref(1);
const size = ref(10);
const loading = ref(false);

const dialog = reactive({
  visible: false,
  row: null as OrgParameterRecord | null,
  value: '',
});
const iconPreview = computed(() => resolveBrandIcon(dialog.value));

async function load() {
  loading.value = true;
  try {
    const result = await fetchOrgParameters({
      orgCode: selectedCode.value || undefined,
      module: module.value || undefined,
      name: keyword.value.trim() || undefined,
      page: page.value,
      size: size.value,
    });
    rows.value = result.records;
    total.value = result.total;
  } catch (error) {
    ElMessage.error((error as Error).message || t('parameter.loadFailed'));
  } finally {
    loading.value = false;
  }
}

function search() {
  page.value = 1;
  void load();
}

function reset() {
  keyword.value = '';
  module.value = '';
  page.value = 1;
  void load();
}

function selectNode(data: OrgNode) {
  selectedCode.value = data.code || '';
  page.value = 1;
  void load();
}

function openEdit(row: OrgParameterRecord) {
  if (row.isSystem === 1 || row.locked) {
    ElMessage.warning(t('parameter.lockedHint'));
    return;
  }
  dialog.row = row;
  dialog.value = row.value || '';
  dialog.visible = true;
}

async function save() {
  if (!dialog.row) return;
  try {
    await updateOrgParameter(dialog.row.orgId, dialog.row.code, dialog.value);
    dialog.visible = false;
    ElMessage.success(t('parameter.saved'));
    await load();
    // 平台名称/系统图标等参数保存后立即刷新顶栏，无需重新登录或刷新页面
    await userStore.loadParameters();
  } catch (error) {
    ElMessage.error((error as Error).message || t('parameter.saveFailed'));
  }
}

function moduleName(code: string): string {
  return products.value.find((p) => p.code === code)?.name || code;
}

function statusLabel(row: OrgParameterRecord): string {
  return row.isSystem === 1 || row.locked ? t('parameter.locked') : t('parameter.normal');
}

onMounted(async () => {
  const [orgs, productList] = await Promise.all([fetchOrgTree(), fetchProducts()]);
  products.value = productList;
  tree.value = [
    { id: '__all__', code: '', name: t('parameter.allOrgs'), parentCode: null, children: [] },
    ...orgs,
  ];
  await load();
});
</script>

<template>
  <div class="org-parameter-page">
    <h2>{{ t('parameter.orgTitle') }}</h2>
    <div class="org-parameter-body">
      <el-card class="tree-card" shadow="never">
        <el-tree
          :data="tree"
          node-key="id"
          :props="{ label: 'name', children: 'children' }"
          default-expand-all
          :expand-on-click-node="false"
          @node-click="selectNode"
        />
      </el-card>
      <div class="org-parameter-main">
        <div class="toolbar">
          <el-input v-model="keyword" :placeholder="t('parameter.namePlaceholder')"
                    clearable class="search-input" @keyup.enter="search" />
          <el-select v-model="module" :placeholder="t('parameter.allProducts')" clearable class="module-select">
            <el-option v-for="product in products" :key="product.code"
                       :label="product.name" :value="product.code" />
          </el-select>
          <el-button type="primary" @click="search">{{ t('parameter.search') }}</el-button>
          <el-button @click="reset">{{ t('parameter.reset') }}</el-button>
        </div>

        <el-table v-loading="loading" :data="rows" stripe class="parameter-table">
          <el-table-column :label="t('parameter.index')" width="70">
            <template #default="{ $index }">{{ (page - 1) * size + $index + 1 }}</template>
          </el-table-column>
          <el-table-column prop="orgName" :label="t('parameter.orgName')" min-width="140" />
          <el-table-column :label="t('parameter.module')" min-width="180">
            <template #default="{ row }">{{ moduleName(row.module) }}</template>
          </el-table-column>
          <el-table-column prop="name" :label="t('parameter.name')" min-width="180" />
          <el-table-column prop="value" :label="t('parameter.value')" min-width="200" />
          <el-table-column :label="t('parameter.status')" width="100">
            <template #default="{ row }">
              <el-tag :type="row.isSystem === 1 || row.locked ? 'warning' : 'success'" size="small">
                {{ statusLabel(row) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column :label="t('parameter.operation')" width="100">
            <template #default="{ row }">
              <el-button link type="primary" v-permission="'system:parameter:org:edit'"
                         @click="openEdit(row)">{{ t('parameter.edit') }}</el-button>
            </template>
          </el-table-column>
        </el-table>

        <el-pagination v-model:current-page="page" v-model:page-size="size"
                       :total="total" layout="prev, pager, next" class="pager" @current-change="load" />
      </div>
    </div>

    <el-dialog v-model="dialog.visible" :title="t('parameter.editOrgValue')" width="420px">
      <el-form label-width="90px">
        <el-form-item :label="t('parameter.name')">{{ dialog.row?.name }}</el-form-item>
        <el-form-item :label="t('parameter.value')">
          <template v-if="dialog.row?.type === IMAGE_PARAM_TYPE">
            <el-input v-model="dialog.value" :placeholder="t('parameter.imageUrlPlaceholder')" />
            <div class="image-preview">
              <span class="image-preview__label">{{ t('parameter.imagePreview') }}</span>
              <img v-if="iconPreview.isImage" :src="iconPreview.src" class="image-preview__img" :alt="dialog.row?.name" />
              <span v-else class="image-preview__text">{{ iconPreview.text }}</span>
              <span class="image-preview__hint">{{ t('parameter.imageHint') }}</span>
            </div>
          </template>
          <el-input v-else v-model="dialog.value" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">{{ t('parameter.cancel') }}</el-button>
        <el-button type="primary" @click="save">{{ t('parameter.save') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.org-parameter-page { padding: 16px; }
.org-parameter-page h2 { margin: 0 0 16px; font-size: 18px; }
.org-parameter-body { display: flex; gap: 16px; align-items: flex-start; }
.tree-card { width: 260px; max-height: 68vh; overflow: auto; flex: 0 0 auto; }
.org-parameter-main { flex: 1; min-width: 0; }
.toolbar { display: flex; gap: 10px; margin-bottom: 14px; align-items: center; }
.search-input { width: 200px; }
.module-select { width: 200px; }
.parameter-table { width: 100%; }
.pager { margin-top: 16px; justify-content: flex-end; }
.image-preview { display: flex; align-items: center; gap: 10px; margin-top: 8px; flex-wrap: wrap; }
.image-preview__label { color: var(--kb-text-muted); font-size: 12px; }
.image-preview__img { width: 36px; height: 36px; border-radius: 50%; object-fit: cover; background: var(--kb-brand-bright); }
.image-preview__text { min-width: 36px; height: 36px; padding: 0 8px; border-radius: 18px; display: grid; place-items: center; background: var(--kb-brand-bright); color: #fff; font-weight: 700; }
.image-preview__hint { color: var(--kb-text-muted); font-size: 12px; }
</style>
