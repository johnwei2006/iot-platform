<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
  deleteOrgProductAssignment,
  fetchOrgProductsPage,
  updateOrgProductAssignment,
  type OrgProductRecord,
} from '@/api/system/product';
import { useUserStore } from '@/stores/modules/user';
import ProductAssignDialog from '@/views/system/org/ProductAssignDialog.vue';

const { t } = useI18n();
const userStore = useUserStore();
// 产品分配仅平台超管（SUPER_ADMIN）可见，与后端 @RequireRoles 语义一致
const isSuperAdmin = computed(
  () => userStore.superAdmin || userStore.roles.some((r) => String(r).toUpperCase() === 'SUPER_ADMIN'),
);
const assignDialogVisible = ref(false);
const keyword = ref('');
const rows = ref<OrgProductRecord[]>([]);
const total = ref(0);
const page = ref(1);
const size = ref(10);
const loading = ref(false);

const dialog = reactive({
  visible: false,
  row: null as OrgProductRecord | null,
  form: {
    ssoNavName: '',
    validFrom: '',
    validTo: '',
    ssoNavUrl: '',
    status: '正式',
  },
});

async function load() {
  loading.value = true;
  try {
    const result = await fetchOrgProductsPage({
      name: keyword.value.trim() || undefined,
      page: page.value,
      size: size.value,
    });
    rows.value = result.records;
    total.value = result.total;
  } catch (error) {
    ElMessage.error((error as Error).message || t('orgProduct.loadFailed'));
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
  page.value = 1;
  void load();
}

function openEdit(row: OrgProductRecord) {
  if (row.inherited) {
    ElMessage.warning(t('orgProduct.inheritedHint'));
    return;
  }
  dialog.row = row;
  dialog.form = {
    ssoNavName: row.ssoNavName || '',
    validFrom: row.validFrom || '',
    validTo: row.validTo || '',
    ssoNavUrl: row.ssoNavUrl || '',
    status: row.status || '正式',
  };
  dialog.visible = true;
}

async function save() {
  if (!dialog.row) return;
  try {
    await updateOrgProductAssignment(dialog.row.id, { ...dialog.form });
    dialog.visible = false;
    ElMessage.success(t('orgProduct.saved'));
    await load();
  } catch (error) {
    ElMessage.error((error as Error).message || t('orgProduct.saveFailed'));
  }
}

async function remove(row: OrgProductRecord) {
  if (row.inherited) {
    ElMessage.warning(t('orgProduct.inheritedHint'));
    return;
  }
  try {
    await ElMessageBox.confirm(t('orgProduct.confirmDelete', { name: row.productName || '' }),
      t('orgProduct.title'), { type: 'warning' });
    await deleteOrgProductAssignment(row.id);
    ElMessage.success(t('orgProduct.deleted'));
    await load();
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') {
      ElMessage.error((error as Error).message || t('orgProduct.saveFailed'));
    }
  }
}

function formatDate(value?: string | null): string {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} `
    + `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}

function period(row: OrgProductRecord): string {
  if (!row.validFrom && !row.validTo) return '—';
  return `${formatDate(row.validFrom)} — ${formatDate(row.validTo)}`;
}

onMounted(load);
</script>

<template>
  <div class="org-product-page">
    <h2>{{ t('orgProduct.title') }}</h2>
    <div class="toolbar">
      <el-input v-model="keyword" :placeholder="t('orgProduct.namePlaceholder')"
                clearable class="search-input" @keyup.enter="search" />
      <el-button type="primary" @click="search">{{ t('orgProduct.search') }}</el-button>
      <el-button @click="reset">{{ t('orgProduct.reset') }}</el-button>
      <el-button v-if="isSuperAdmin" type="success" @click="assignDialogVisible = true">
        {{ t('orgProduct.assign') }}
      </el-button>
    </div>

    <el-table v-loading="loading" :data="rows" stripe class="org-product-table">
      <el-table-column :label="t('orgProduct.index')" width="70">
        <template #default="{ $index }">{{ (page - 1) * size + $index + 1 }}</template>
      </el-table-column>
      <el-table-column prop="orgName" :label="t('orgProduct.orgName')" min-width="150">
        <template #default="{ row }">
          {{ row.orgName }}
          <el-tag v-if="row.inherited" size="small" type="info">{{ t('orgProduct.inherited') }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="productName" :label="t('orgProduct.productName')" min-width="160" />
      <el-table-column prop="ssoNavName" :label="t('orgProduct.ssoNavName')" min-width="130">
        <template #default="{ row }">{{ row.ssoNavName || '—' }}</template>
      </el-table-column>
      <el-table-column :label="t('orgProduct.validPeriod')" min-width="300">
        <template #default="{ row }">{{ period(row) }}</template>
      </el-table-column>
      <el-table-column prop="ssoNavUrl" :label="t('orgProduct.ssoNavUrl')" min-width="190">
        <template #default="{ row }">{{ row.ssoNavUrl || '—' }}</template>
      </el-table-column>
      <el-table-column :label="t('orgProduct.status')" width="100">
        <template #default="{ row }">
          <el-tag :type="row.status === '停用' ? 'warning' : 'success'" size="small">
            {{ row.status || '正式' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column :label="t('orgProduct.operation')" width="140">
        <template #default="{ row }">
          <el-button link type="primary" :disabled="row.inherited"
                     v-permission="'system:product:org:edit'" @click="openEdit(row)">
            {{ t('orgProduct.edit') }}
          </el-button>
          <el-button link type="danger" :disabled="row.inherited"
                     v-permission="'system:product:org:delete'" @click="remove(row)">
            {{ t('orgProduct.delete') }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination v-model:current-page="page" v-model:page-size="size"
                   :total="total" layout="prev, pager, next" class="pager" @current-change="load" />

    <el-dialog v-model="dialog.visible" :title="t('orgProduct.edit')" width="520px">
      <el-form :model="dialog.form" label-width="110px">
        <el-form-item :label="t('orgProduct.ssoNavName')">
          <el-input v-model="dialog.form.ssoNavName" />
        </el-form-item>
        <el-form-item :label="t('orgProduct.validPeriod')">
          <el-date-picker v-model="dialog.form.validFrom" type="datetime"
                          value-format="YYYY-MM-DD HH:mm:ss" :placeholder="t('orgProduct.validFrom')" />
          <span class="date-sep">—</span>
          <el-date-picker v-model="dialog.form.validTo" type="datetime"
                          value-format="YYYY-MM-DD HH:mm:ss" :placeholder="t('orgProduct.validTo')" />
        </el-form-item>
        <el-form-item :label="t('orgProduct.ssoNavUrl')">
          <el-input v-model="dialog.form.ssoNavUrl" />
        </el-form-item>
        <el-form-item :label="t('orgProduct.status')">
          <el-select v-model="dialog.form.status" style="width: 140px">
            <el-option label="正式" value="正式" />
            <el-option label="停用" value="停用" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">{{ t('orgProduct.cancel') }}</el-button>
        <el-button type="primary" @click="save">{{ t('orgProduct.save') }}</el-button>
      </template>
    </el-dialog>

    <ProductAssignDialog
      v-model="assignDialogVisible"
      allow-org-select
      @saved="load"
    />
  </div>
</template>

<style scoped>
.org-product-page { padding: 16px; }
.org-product-page h2 { margin: 0 0 16px; font-size: 18px; }
.toolbar { display: flex; gap: 10px; margin-bottom: 14px; }
.search-input { width: 240px; }
.org-product-table { width: 100%; }
.pager { margin-top: 16px; justify-content: flex-end; }
.date-sep { margin: 0 8px; }
</style>
