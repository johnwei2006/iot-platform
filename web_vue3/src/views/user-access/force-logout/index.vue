<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
  fetchForceLogoutSessions,
  revokeSession,
  revokeUser,
  type ForceLogoutSession,
} from '@/api/system/access';

const { t } = useI18n();
const keyword = ref('');
const records = ref<ForceLogoutSession[]>([]);
const total = ref(0);
const page = ref(1);
const size = ref(10);
const loading = ref(false);

async function load() {
  loading.value = true;
  try {
    const result = await fetchForceLogoutSessions({
      username: keyword.value.trim() || undefined,
      page: page.value,
      size: size.value,
    });
    records.value = result.records;
    total.value = result.total;
  } catch (error) {
    ElMessage.error((error as Error).message || t('forceLogout.loadFailed'));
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

function formatTime(value: string): string {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} `
      + `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}

async function revoke(row: ForceLogoutSession) {
  try {
    await ElMessageBox.confirm(
      t('forceLogout.confirm', { account: row.username || t('forceLogout.unknownAccount') }),
      t('forceLogout.title'),
      { type: 'warning' },
    );
    await revokeSession(row.jti);
    ElMessage.success(t('forceLogout.revoked'));
    await load();
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') {
      ElMessage.error((error as Error).message || t('forceLogout.revokeFailed'));
    }
  }
}

async function revokeAll(row: ForceLogoutSession) {
  try {
    await ElMessageBox.confirm(
      t('forceLogout.confirmAll', { account: row.username || t('forceLogout.unknownAccount') }),
      t('forceLogout.title'),
      { type: 'warning' },
    );
    await revokeUser(row.userId);
    ElMessage.success(t('forceLogout.revokedAll'));
    await load();
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') {
      ElMessage.error((error as Error).message || t('forceLogout.revokeFailed'));
    }
  }
}

onMounted(load);
</script>

<template>
  <div class="force-logout-page">
    <h2>{{ t('forceLogout.title') }}</h2>
    <div class="toolbar">
      <el-input v-model="keyword" :placeholder="t('forceLogout.accountPlaceholder')"
                clearable class="search-input" @keyup.enter="search" />
      <el-button type="primary" @click="search">{{ t('forceLogout.search') }}</el-button>
      <el-button @click="reset">{{ t('forceLogout.reset') }}</el-button>
    </div>

    <el-table v-loading="loading" :data="records" stripe class="logout-table">
      <el-table-column :label="t('forceLogout.index')" width="70">
        <template #default="{ $index }">{{ (page - 1) * size + $index + 1 }}</template>
      </el-table-column>
      <el-table-column prop="username" :label="t('forceLogout.account')" min-width="140" />
      <el-table-column prop="clientId" :label="t('forceLogout.client')" min-width="110">
        <template #default="{ row }">{{ row.clientId || '—' }}</template>
      </el-table-column>
      <el-table-column prop="deviceId" :label="t('forceLogout.device')" min-width="140">
        <template #default="{ row }">{{ row.deviceId || '—' }}</template>
      </el-table-column>
      <el-table-column prop="userIp" :label="t('forceLogout.loginIp')" min-width="160" />
      <el-table-column prop="address" :label="t('forceLogout.loginAddress')" min-width="180">
        <template #default="{ row }">{{ row.address || '—' }}</template>
      </el-table-column>
      <el-table-column :label="t('forceLogout.issuedAt')" min-width="180">
        <template #default="{ row }">{{ formatTime(row.issuedAt) }}</template>
      </el-table-column>
      <el-table-column :label="t('forceLogout.lastAccess')" min-width="180">
        <template #default="{ row }">{{ formatTime(row.lastAccessTime) }}</template>
      </el-table-column>
      <el-table-column :label="t('forceLogout.operation')" width="220">
        <template #default="{ row }">
          <el-button link type="primary" @click="revoke(row)">{{ t('forceLogout.action') }}</el-button>
          <el-button link type="danger" @click="revokeAll(row)">{{ t('forceLogout.actionAll') }}</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pagination">
      <el-pagination v-model:current-page="page" v-model:page-size="size"
                     :page-sizes="[10, 20, 50]" :total="total"
                     layout="total, sizes, prev, pager, next, jumper"
                     @current-change="load" @size-change="search" />
    </div>
  </div>
</template>

<style scoped>
.force-logout-page { padding: 16px; }
.force-logout-page h2 { margin: 0 0 16px; font-size: 18px; }
.toolbar { display: flex; gap: 10px; margin-bottom: 16px; }
.search-input { width: 220px; }
.logout-table { width: 100%; }
.pagination { display: flex; justify-content: flex-end; margin-top: 16px; }
</style>
