<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import { assignOrgProducts, fetchOrgList, fetchOrgProducts } from '@/api/system/org';
import { fetchProducts } from '@/api/system/product';
import type { OrgRecord, ProductRecord } from '@/types';
import { isTopLevelOrg } from '@/utils/org';

const { t } = useI18n();
const props = withDefaults(
  defineProps<{ modelValue: boolean; orgId?: string; orgName?: string; allowOrgSelect?: boolean }>(),
  { orgId: '', orgName: '', allowOrgSelect: false },
);
const emit = defineEmits<{ (e: 'update:modelValue', value: boolean): void; (e: 'saved'): void }>();

const products = ref<ProductRecord[]>([]);
const selected = ref<string[]>([]);
const loading = ref(false);
const orgs = ref<OrgRecord[]>([]);
const selectedOrgId = ref('');

/** 固定 orgId 模式（机构管理页）与自选机构模式（机构产品页）统一取当前目标机构。 */
const effectiveOrgId = computed(() => (props.allowOrgSelect ? selectedOrgId.value : props.orgId || ''));
const effectiveOrgName = computed(() => {
  if (!props.allowOrgSelect) return props.orgName || '';
  const hit = orgs.value.find((o) => o.id === selectedOrgId.value);
  return hit ? `${hit.name}（${hit.code}）` : '';
});

async function load() {
  const orgId = effectiveOrgId.value;
  if (!orgId) return;
  loading.value = true;
  try {
    const [all, assigned] = await Promise.all([fetchProducts(), fetchOrgProducts(orgId)]);
    products.value = all.filter((p) => !p.status || p.status === 'ENABLED');
    selected.value = assigned.map((p) => p.id);
  } catch (error) {
    ElMessage.error((error as Error).message || t('system.assignLoadFailed'));
  } finally {
    loading.value = false;
  }
}

async function loadOrgs() {
  try {
    const all = await fetchOrgList();
    // 仅一级机构（6 位编码）可直接分配产品，下级机构自动继承
    orgs.value = all.filter(isTopLevelOrg);
  } catch (error) {
    ElMessage.error((error as Error).message || t('system.assignLoadFailed'));
  }
}

function onOrgChange() {
  selected.value = [];
  void load();
}

async function save() {
  const orgId = effectiveOrgId.value;
  if (!orgId) return;
  try {
    await assignOrgProducts(orgId, selected.value);
    ElMessage.success(t('system.assignSaved'));
    emit('saved');
    emit('update:modelValue', false);
  } catch (error) {
    ElMessage.error((error as Error).message || t('gateway.saveFailed'));
  }
}

watch(() => props.modelValue, (visible) => {
  if (!visible) return;
  if (props.allowOrgSelect) {
    orgs.value = [];
    selectedOrgId.value = '';
    products.value = [];
    selected.value = [];
    void loadOrgs();
  } else {
    void load();
  }
});
</script>
<template>
  <el-dialog
    :model-value="modelValue"
    :title="`${$t('org.assignProducts')}${effectiveOrgName ? ` · ${effectiveOrgName}` : ''}`"
    width="520px"
    @update:model-value="(v: boolean) => emit('update:modelValue', v)"
  >
    <div v-loading="loading" class="assign-body">
      <el-select
        v-if="allowOrgSelect"
        v-model="selectedOrgId"
        :placeholder="$t('orgProduct.assignOrgPlaceholder')"
        class="org-select"
        @change="onOrgChange"
      >
        <el-option v-for="o in orgs" :key="o.id" :value="o.id" :label="`${o.name}（${o.code}）`" />
      </el-select>
      <p class="tip">{{ $t('system.assignTip') }}</p>
      <template v-if="effectiveOrgId">
        <el-checkbox-group v-model="selected" class="options">
          <el-checkbox v-for="p in products" :key="p.id" :value="p.id" border class="option">
            <strong>{{ p.name }}</strong>
            <span class="code">{{ p.code }}</span>
          </el-checkbox>
        </el-checkbox-group>
        <div v-if="!products.length && !loading" class="empty">{{ $t('system.noProducts') }}</div>
      </template>
    </div>
    <template #footer>
      <el-button @click="emit('update:modelValue', false)">{{ $t('common.cancel') }}</el-button>
      <el-button type="primary" :disabled="!effectiveOrgId" @click="save">{{ $t('system.saveAssign') }}</el-button>
    </template>
  </el-dialog>
</template>
<style scoped>
.assign-body { min-height: 140px; }
.org-select { width: 100%; margin-bottom: 12px; }
.tip { color: var(--kb-text-muted); font-size: var(--kb-fs-caption); line-height: 1.6; margin: 0 0 12px; }
.options { display: flex; flex-direction: column; gap: 8px; }
.option { width: 100%; margin: 0; border-radius: var(--kb-radius-btn); }
.code { color: var(--kb-text-muted); font-size: 12px; margin-left: 8px; }
.empty { padding: 20px; text-align: center; color: var(--kb-text-muted); }
</style>
