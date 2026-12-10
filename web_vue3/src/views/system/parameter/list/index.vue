<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
  createParameter,
  deleteParameter,
  fetchParameters,
  updateParameter,
  type ParameterRecord,
} from '@/api/system/parameter';
import { fetchProducts } from '@/api/system/product';
import type { ProductRecord } from '@/types';

const { t } = useI18n();
const keyword = ref('');
const module = ref('');
const products = ref<ProductRecord[]>([]);
const rows = ref<ParameterRecord[]>([]);
const total = ref(0);
const page = ref(1);
const size = ref(10);
const loading = ref(false);

const dialog = reactive({
  visible: false,
  editing: null as string | null,
  form: {
    module: '',
    code: '',
    name: '',
    type: 2,
    defaultValue: '',
    isSystem: 0,
  },
});

const typeOptions = [0, 1, 2, 3, 4, 5];

async function load() {
  loading.value = true;
  try {
    const result = await fetchParameters({
      name: keyword.value.trim() || undefined,
      module: module.value || undefined,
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

function openCreate() {
  dialog.editing = null;
  dialog.form = {
    module: products.value[0]?.code || 'SYS',
    code: '',
    name: '',
    type: 2,
    defaultValue: '',
    isSystem: 0,
  };
  dialog.visible = true;
}

function openEdit(row: ParameterRecord) {
  dialog.editing = row.id;
  dialog.form = {
    module: row.module,
    code: row.code,
    name: row.name,
    type: row.type,
    defaultValue: row.defaultValue,
    isSystem: row.isSystem,
  };
  dialog.visible = true;
}

async function save() {
  try {
    if (dialog.editing) {
      await updateParameter(dialog.editing, {
        module: dialog.form.module,
        name: dialog.form.name,
        type: dialog.form.type,
        defaultValue: dialog.form.defaultValue,
        isSystem: dialog.form.isSystem,
      });
    } else {
      await createParameter({ ...dialog.form });
    }
    dialog.visible = false;
    ElMessage.success(t('parameter.saved'));
    await load();
  } catch (error) {
    ElMessage.error((error as Error).message || t('parameter.saveFailed'));
  }
}

async function remove(row: ParameterRecord) {
  try {
    await ElMessageBox.confirm(t('parameter.confirmDelete', { name: row.name }), t('parameter.listTitle'), {
      type: 'warning',
    });
    await deleteParameter(row.id);
    ElMessage.success(t('parameter.deleted'));
    await load();
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') {
      ElMessage.error((error as Error).message || t('parameter.saveFailed'));
    }
  }
}

function typeLabel(type: number): string {
  return t(`parameter.types.${type}`);
}

function moduleName(code: string): string {
  return products.value.find((p) => p.code === code)?.name || code;
}

onMounted(async () => {
  try {
    products.value = await fetchProducts();
  } catch {
    products.value = [];
  }
  await load();
});
</script>

<template>
  <div class="parameter-page">
    <h2>{{ t('parameter.listTitle') }}</h2>
    <div class="toolbar">
      <el-input v-model="keyword" :placeholder="t('parameter.namePlaceholder')"
                clearable class="search-input" @keyup.enter="search" />
      <el-select v-model="module" :placeholder="t('parameter.allProducts')" clearable class="module-select">
        <el-option v-for="product in products" :key="product.code"
                   :label="product.name" :value="product.code" />
      </el-select>
      <el-button type="primary" @click="search">{{ t('parameter.search') }}</el-button>
      <el-button @click="reset">{{ t('parameter.reset') }}</el-button>
      <el-button type="success" @click="openCreate">{{ t('parameter.create') }}</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" stripe class="parameter-table">
      <el-table-column :label="t('parameter.index')" width="70">
        <template #default="{ $index }">{{ (page - 1) * size + $index + 1 }}</template>
      </el-table-column>
      <el-table-column :label="t('parameter.module')" min-width="180">
        <template #default="{ row }">{{ moduleName(row.module) }}</template>
      </el-table-column>
      <el-table-column prop="code" :label="t('parameter.code')" min-width="120" />
      <el-table-column prop="name" :label="t('parameter.name')" min-width="180" />
      <el-table-column :label="t('parameter.type')" min-width="140">
        <template #default="{ row }">{{ typeLabel(row.type) }}</template>
      </el-table-column>
      <el-table-column prop="defaultValue" :label="t('parameter.defaultValue')" min-width="220" />
      <el-table-column :label="t('parameter.operation')" width="150">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">{{ t('parameter.edit') }}</el-button>
          <el-button link type="danger" @click="remove(row)">{{ t('parameter.delete') }}</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination v-model:current-page="page" v-model:page-size="size"
                   :total="total" layout="prev, pager, next" class="pager" @current-change="load" />

    <el-dialog v-model="dialog.visible" :title="dialog.editing ? t('parameter.edit') : t('parameter.create')"
               width="460px">
      <el-form :model="dialog.form" label-width="110px">
        <el-form-item :label="t('parameter.module')">
          <el-select v-model="dialog.form.module" :disabled="!!dialog.editing">
            <el-option v-for="product in products" :key="product.code"
                       :label="product.name" :value="product.code" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('parameter.code')">
          <el-input v-model="dialog.form.code" :disabled="!!dialog.editing" />
        </el-form-item>
        <el-form-item :label="t('parameter.name')">
          <el-input v-model="dialog.form.name" />
        </el-form-item>
        <el-form-item :label="t('parameter.type')">
          <el-select v-model="dialog.form.type">
            <el-option v-for="option in typeOptions" :key="option"
                       :label="typeLabel(option)" :value="option" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('parameter.defaultValue')">
          <el-input v-model="dialog.form.defaultValue" />
        </el-form-item>
        <el-form-item :label="t('parameter.isSystem')">
          <el-switch v-model="dialog.form.isSystem" :active-value="1" :inactive-value="0" />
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
.parameter-page { padding: 16px; }
.parameter-page h2 { margin: 0 0 16px; font-size: 18px; }
.toolbar { display: flex; gap: 10px; margin-bottom: 14px; align-items: center; }
.search-input { width: 220px; }
.module-select { width: 220px; }
.parameter-table { width: 100%; }
.pager { margin-top: 16px; justify-content: flex-end; }
</style>
