<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Plus } from '@element-plus/icons-vue';
import { createOrg, createOrgWithAdmin, deleteOrg, fetchNextOrgCode, fetchOrgList, fetchOrgTree, updateOrg } from '@/api/system/org';
import { fetchProducts } from '@/api/system/product';
import { useUserStore } from '@/stores/modules/user';
import type { OrgNode, OrgRecord, ProductRecord } from '@/types';
import { ORG_MAX_LEVEL, isTopLevelOrg, isValidOrgCode, orgLevelOf } from '@/utils/org';
import MapPicker from '@/components/MapPicker.vue';
import type { LocationValue } from '@/utils/map';
import ProductAssignDialog from './ProductAssignDialog.vue';

const { t } = useI18n();
const userStore = useUserStore();
// 产品分配仅平台超管（SUPER_ADMIN）可见，与后端 @RequireRoles 语义一致
const isSuperAdmin = computed(
  () => userStore.superAdmin || userStore.roles.some((r) => String(r).toUpperCase() === 'SUPER_ADMIN'),
);
/** 当前登录账号所属机构编码；机构管理员的管理范围为其前缀下的机构。 */
const currentOrgCode = computed(() => (userStore.userInfo?.orgCode ?? '').trim());
const tree = ref<OrgNode[]>([]);
const records = ref<OrgRecord[]>([]);
const loading = ref(false);

const dialog = reactive({
  visible: false,
  mode: 'create' as 'create' | 'edit',
  id: '',
  parentCode: '',
});
const form = reactive({
  code: '', name: '', leader: '', phone: '', sort: '0', status: 'ENABLED',
  adminUsername: '', adminPassword: '',
  // 机构位置：地图选点写入经纬度，供地图默认定位到所属机构
  longitude: '', latitude: '',
});
/** 选点组件与表单的双向绑定。 */
const location = computed<LocationValue>({
  get: () => ({ longitude: form.longitude, latitude: form.latitude }),
  set: (value) => {
    form.longitude = value.longitude;
    form.latitude = value.latitude;
  },
});
const assign = reactive({ visible: false, orgId: '', orgName: '' });

/** 顶级机构创建向导：机构信息 → 分配产品（必选）→ 创建管理员 */
const wizard = reactive({
  step: 1,
  products: [] as ProductRecord[],
  productsLoading: false,
});
const selectedProducts = ref<string[]>([]);
const isWizard = computed(() => dialog.mode === 'create' && !dialog.parentCode);

function isTopLevel(org: { code?: string | null; level?: number }): boolean {
  return isTopLevelOrg(org);
}

/** 该节点是否在当前账号可管理范围内（超管恒真；机构管理员为本级及其下级）。 */
function manageable(org: { code?: string | null }): boolean {
  if (isSuperAdmin.value) {
    return true;
  }
  if (!currentOrgCode.value || !org.code) {
    return false;
  }
  return org.code.startsWith(currentOrgCode.value);
}

/** 是否为本账号所属机构本身（机构管理员不可删除本级机构）。 */
function isSelfOrg(org: { code?: string | null }): boolean {
  return !!currentOrgCode.value && !!org.code && org.code === currentOrgCode.value;
}

/** 是否还能新增下级（层级未达上限）。 */
function canAddChild(org: { code?: string | null; level?: number }): boolean {
  return orgLevelOf(org) < ORG_MAX_LEVEL;
}

/** 是否可删除：超管恒真；机构管理员仅可删除本机构的下级机构。 */
function canDelete(org: { code?: string | null }): boolean {
  if (isSuperAdmin.value) {
    return true;
  }
  return manageable(org) && !isSelfOrg(org);
}

async function refresh() {
  loading.value = true;
  try {
    tree.value = await fetchOrgTree();
    records.value = await fetchOrgList();
  } catch (error) {
    ElMessage.error((error as Error).message || t('org.loadFailed'));
  } finally {
    loading.value = false;
  }
}

/** 新增：服务端预填推荐编码（子机构强制父前缀）；一级机构走三步向导 */
async function openCreate(parent?: OrgRecord) {
  dialog.mode = 'create';
  dialog.id = '';
  form.code = '';
  form.name = '';
  form.leader = '';
  form.phone = '';
  form.sort = '0';
  form.status = 'ENABLED';
  form.adminUsername = '';
  form.adminPassword = '12345687';
  form.longitude = '';
  form.latitude = '';
  dialog.parentCode = parent?.code ?? '';
  wizard.step = 1;
  selectedProducts.value = [];
  dialog.visible = true;
  try {
    form.code = await fetchNextOrgCode(dialog.parentCode || undefined);
  } catch (error) {
    ElMessage.warning((error as Error).message || t('org.codeInvalid'));
  }
  if (isWizard.value) {
    void loadWizardProducts();
  }
}

/** 子机构编码由服务端推荐且锁定，可重新取号 */
async function refreshNextCode() {
  try {
    form.code = await fetchNextOrgCode(dialog.parentCode);
  } catch (error) {
    ElMessage.error((error as Error).message || t('org.codeInvalid'));
  }
}

/** 加载可选产品（仅启用的），供向导第 2 步勾选 */
async function loadWizardProducts() {
  wizard.productsLoading = true;
  try {
    const all = await fetchProducts();
    wizard.products = all.filter((p) => !p.status || p.status === 'ENABLED');
  } catch (error) {
    ElMessage.error((error as Error).message || t('common.loadFailed'));
  } finally {
    wizard.productsLoading = false;
  }
}

/** 向导逐步校验：第 1 步机构信息，第 2 步产品（必选） */
function nextStep() {
  if (wizard.step === 1) {
    const code = form.code.trim();
    if (!isValidOrgCode(code)) {
      ElMessage.warning(t('org.codeInvalid'));
      return;
    }
    if (!form.name.trim()) {
      ElMessage.warning(t('org.nameRequired'));
      return;
    }
    wizard.step = 2;
  } else if (wizard.step === 2) {
    if (!selectedProducts.value.length) {
      ElMessage.warning(t('org.productRequired'));
      return;
    }
    wizard.step = 3;
  }
}

function openEdit(record: OrgRecord) {
  dialog.mode = 'edit';
  dialog.id = record.id;
  form.code = record.code;
  form.name = record.name;
  form.leader = record.leader ?? '';
  form.phone = record.phone ?? '';
  form.sort = record.sort ?? '0';
  form.status = record.status ?? 'ENABLED';
  form.longitude = record.longitude ?? '';
  form.latitude = record.latitude ?? '';
  dialog.visible = true;
}

async function submit() {
  if (!form.name.trim()) {
    ElMessage.warning(t('org.nameRequired'));
    return;
  }
  try {
    if (dialog.mode === 'create') {
      const code = form.code.trim();
      if (!isValidOrgCode(code)) {
        ElMessage.warning(t('org.codeInvalid'));
        return;
      }
      if (dialog.parentCode && (!code.startsWith(dialog.parentCode)
          || code.length !== dialog.parentCode.length + 2)) {
        ElMessage.warning(t('org.codeInvalid'));
        return;
      }
      if (!dialog.parentCode) {
        if (!selectedProducts.value.length) {
          ElMessage.warning(t('org.productRequired'));
          return;
        }
        if (!form.adminUsername.trim() || form.adminPassword.length < 8) {
          ElMessage.warning(t('org.adminRequired'));
          return;
        }
        await createOrgWithAdmin({
          code, name: form.name, leader: form.leader, phone: form.phone, sort: form.sort,
          longitude: form.longitude, latitude: form.latitude,
          productIds: selectedProducts.value,
          adminUsername: form.adminUsername.trim(), adminPassword: form.adminPassword,
        });
        ElMessage.success(t('org.createdWithRole'));
      } else {
        await createOrg({
          code, name: form.name, leader: form.leader, phone: form.phone, sort: form.sort,
          longitude: form.longitude, latitude: form.latitude,
        });
      }
    } else {
      await updateOrg(dialog.id, {
        name: form.name,
        leader: form.leader,
        phone: form.phone,
        longitude: form.longitude,
        latitude: form.latitude,
        sort: form.sort,
        status: form.status,
      });
    }
    ElMessage.success(t('gateway.saved'));
    dialog.visible = false;
    await refresh();
  } catch (error) {
    ElMessage.error((error as Error).message || t('gateway.saveFailed'));
  }
}

function openAssign(record: OrgRecord) {
  if (!isTopLevel(record)) {
    ElMessage.warning(t('org.assignTopOnly'));
    return;
  }
  assign.orgId = record.id;
  assign.orgName = record.name;
  assign.visible = true;
}

async function handleDelete(record: OrgRecord) {
  try {
    await ElMessageBox.confirm(t('org.deleteConfirm', { name: record.name, code: record.code }), t('common.deleteTitle'), {
      type: 'warning',
    });
  } catch {
    return;
  }
  try {
    await deleteOrg(record.id);
    ElMessage.success(t('control.deleted'));
    await refresh();
  } catch (error) {
    ElMessage.error((error as Error).message || t('control.deleteFailed'));
  }
}

onMounted(refresh);
</script>

<template>
  <div v-loading="loading" class="org-page">
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <span class="header-hints">
            <span>{{ $t('org.treeHint') }}</span>
            <span v-if="!isSuperAdmin" class="header-hint">{{ $t('org.productInheritedHint') }}</span>
          </span>
          <el-button
            v-if="isSuperAdmin"
            type="primary"
            size="small"
            :icon="Plus"
            v-permission="'system:org:create'"
            @click="openCreate()"
          >
            {{ $t('org.addOrg') }}
          </el-button>
        </div>
      </template>
      <el-tree
        :data="tree"
        node-key="id"
        :props="{ label: 'name', children: 'children' }"
        default-expand-all
        :expand-on-click-node="false"
      >
        <template #default="{ data }">
          <div class="tree-node">
            <span>
              <el-tag size="small" type="info" class="code-tag">{{ data.code }}</el-tag>
              {{ data.name }}
              <el-tag v-if="data.status === 'DISABLED'" size="small" type="danger">{{ $t('common.disable') }}</el-tag>
            </span>
            <span class="tree-actions">
              <el-button
                v-if="isSuperAdmin && isTopLevel(data)"
                link
                type="primary"
                size="small"
                @click="openAssign(data)"
              >
                {{ $t('org.assignProducts') }}
              </el-button>
              <el-button
                v-if="manageable(data) && canAddChild(data)"
                link
                type="primary"
                size="small"
                v-permission="'system:org:create'"
                @click="openCreate(data)"
              >
                {{ $t('org.addChild') }}
              </el-button>
              <el-button
                v-if="manageable(data)"
                link
                type="primary"
                size="small"
                v-permission="'system:org:edit'"
                @click="openEdit(data)"
              >
                {{ $t('common.edit') }}
              </el-button>
              <el-button
                v-if="canDelete(data)"
                link
                type="danger"
                size="small"
                v-permission="'system:org:delete'"
                @click="handleDelete(data)"
              >
                {{ $t('common.delete') }}
              </el-button>
            </span>
          </div>
        </template>
      </el-tree>
    </el-card>

    <el-dialog
      v-model="dialog.visible"
      :title="dialog.mode === 'create' ? $t('org.addOrg') : $t('org.editOrg')"
      :width="isWizard ? '640px' : '460px'"
    >
      <el-steps v-if="isWizard" :active="wizard.step - 1" align-center finish-status="success" class="steps">
        <el-step :title="$t('org.stepOrgInfo')" />
        <el-step :title="$t('org.stepAssignProducts')" />
        <el-step :title="$t('org.stepAdmin')" />
      </el-steps>
      <el-form label-width="90px">
        <!-- 向导第 1 步 / 非向导模式：机构基础信息 -->
        <template v-if="!isWizard || wizard.step === 1">
          <el-form-item v-if="dialog.mode === 'create'" :label="$t('org.code')">
            <el-input v-if="dialog.parentCode" :model-value="form.code" disabled>
              <template #append>
                <el-button @click="refreshNextCode">{{ $t('common.refresh') }}</el-button>
              </template>
            </el-input>
            <el-input v-else v-model="form.code" :placeholder="$t('org.codePlaceholder')" />
            <div class="form-tip" v-if="dialog.parentCode">
              {{ $t('org.parentCodeTip', { code: dialog.parentCode }) }}
            </div>
          </el-form-item>
          <el-form-item v-else :label="$t('org.code')">
            <el-input :model-value="form.code" disabled />
          </el-form-item>
          <el-form-item :label="$t('org.name')">
            <el-input v-model="form.name" :placeholder="$t('org.namePlaceholder')" />
          </el-form-item>
          <el-form-item :label="$t('org.leader')">
            <el-input v-model="form.leader" :placeholder="$t('org.optional')" />
          </el-form-item>
          <el-form-item :label="$t('org.phone')">
            <el-input v-model="form.phone" :placeholder="$t('org.optional')" />
          </el-form-item>
          <el-form-item :label="$t('org.sort')">
            <el-input v-model="form.sort" :placeholder="$t('org.sortPlaceholder')" />
          </el-form-item>
          <el-form-item :label="$t('org.location')">
            <MapPicker v-model="location" />
          </el-form-item>
        </template>
        <!-- 向导第 2 步：分配产品（必选，至少一个） -->
        <template v-if="isWizard && wizard.step === 2">
          <div v-loading="wizard.productsLoading" class="product-block">
            <p class="tip">{{ $t('org.assignProductTip') }}</p>
            <el-checkbox-group v-model="selectedProducts" class="options">
              <el-checkbox v-for="p in wizard.products" :key="p.id" :value="p.id" border class="option">
                <strong>{{ p.name }}</strong>
                <span class="product-code">{{ p.code }}</span>
              </el-checkbox>
            </el-checkbox-group>
            <div v-if="!wizard.products.length && !wizard.productsLoading" class="empty">
              {{ $t('org.noProducts') }}
            </div>
          </div>
        </template>
        <!-- 向导第 3 步：管理员账号（密码默认 12345687） -->
        <template v-if="isWizard && wizard.step === 3">
          <div class="section-title">{{ $t('org.adminSection') }}</div>
          <el-form-item :label="$t('org.adminUsername')">
            <el-input v-model="form.adminUsername" :placeholder="$t('org.adminUsernamePlaceholder')" />
          </el-form-item>
          <el-form-item :label="$t('org.adminPassword')">
            <el-input v-model="form.adminPassword" type="password" show-password :placeholder="$t('org.adminPasswordPlaceholder')" />
            <div class="form-tip">{{ $t('org.adminPasswordTip') }}</div>
          </el-form-item>
        </template>
        <el-form-item v-if="dialog.mode === 'edit'" :label="$t('common.status')">
          <el-radio-group v-model="form.status">
            <el-radio value="ENABLED">{{ $t('common.enable') }}</el-radio>
            <el-radio value="DISABLED">{{ $t('common.disable') }}</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <template v-if="isWizard">
          <el-button @click="dialog.visible = false">{{ $t('common.cancel') }}</el-button>
          <el-button v-if="wizard.step > 1" @click="wizard.step -= 1">{{ $t('common.prev') }}</el-button>
          <el-button v-if="wizard.step < 3" type="primary" @click="nextStep">{{ $t('common.next') }}</el-button>
          <el-button v-else type="primary" @click="submit">{{ $t('common.save') }}</el-button>
        </template>
        <template v-else>
          <el-button @click="dialog.visible = false">{{ $t('common.cancel') }}</el-button>
          <el-button type="primary" @click="submit">{{ $t('common.save') }}</el-button>
        </template>
      </template>
    </el-dialog>

    <ProductAssignDialog
      v-model="assign.visible"
      :org-id="assign.orgId"
      :org-name="assign.orgName"
      @saved="refresh"
    />
  </div>
</template>

<style scoped>
.org-page {
  padding: 4px;
}
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.header-hints {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.header-hint {
  font-size: var(--kb-fs-caption);
  color: var(--kb-text-muted);
}
.tree-node {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 14px;
  padding-right: 8px;
}
.code-tag {
  font-family: monospace;
  margin-right: 6px;
}
.tree-actions {
  display: flex;
  gap: 4px;
}
.section-title {
  font-size: var(--kb-fs-subheading);
  font-weight: 600;
  color: var(--kb-text);
  margin: 12px 0 4px 90px;
}
.steps {
  margin-bottom: 18px;
}
.product-block {
  min-height: 160px;
}
.tip {
  color: var(--kb-text-muted);
  font-size: var(--kb-fs-caption);
  line-height: 1.6;
  margin: 0 0 12px;
}
.options {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.option {
  width: 100%;
  margin: 0;
  border-radius: var(--kb-radius-btn);
}
.product-code {
  color: var(--kb-text-muted);
  font-size: 12px;
  margin-left: 8px;
}
.empty {
  padding: 20px;
  text-align: center;
  color: var(--kb-text-muted);
}
.form-tip {
  font-size: 12px;
  color: #909399;
  line-height: 1.4;
  margin-top: 4px;
}
</style>
