<script setup lang="ts">
import { onMounted, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import { fetchMenuList } from '@/api/system/menu';
import { fetchAdminUsers } from '@/api/system/user';
import { fetchAccessRecords, type AccessRecord } from '@/api/system/access';
import type { AdminUser, MenuNode } from '@/types';

const { t } = useI18n();
const menus = ref<MenuNode[]>([]);
const users = ref<AdminUser[]>([]);
const records = ref<AccessRecord[]>([]);
const total = ref(0);
const loading = ref(false);
const menuId = ref('');
const userId = ref('');
const range = ref<[Date, Date] | null>(null);
const preset = ref<'1' | '7' | '30' | 'custom'>('7');
const page = ref(1);
const size = ref(20);
range.value = defaultRange(7);

const pageMenus = () => menus.value.filter((m) => m.type === 'MENU');

function defaultRange(days: number): [Date, Date] {
  const end = new Date();
  end.setHours(23, 59, 59, 0);
  const start = new Date(end);
  start.setDate(start.getDate() - days + 1);
  start.setHours(0, 0, 0, 0);
  return [start, end];
}

function applyPreset(days: '1' | '7' | '30' | 'custom') {
  preset.value = days;
  if (days !== 'custom') {
    range.value = defaultRange(Number(days));
  }
}

function isoStart(value: Date | undefined): string | undefined {
  if (!value) return undefined;
  const start = new Date(value);
  start.setHours(0, 0, 0, 0);
  return start.toISOString();
}

function isoEnd(value: Date | undefined): string | undefined {
  if (!value) return undefined;
  const end = new Date(value);
  end.setDate(end.getDate() + 1);
  end.setHours(0, 0, 0, 0);
  return end.toISOString();
}

async function loadRecords() {
  loading.value = true;
  try {
    const bounds = range.value;
    const result = await fetchAccessRecords({
      menuId: menuId.value || undefined,
      userId: userId.value || undefined,
      from: isoStart(bounds?.[0]),
      to: isoEnd(bounds?.[1]),
      page: page.value,
      size: size.value,
    });
    records.value = result.records;
    total.value = result.total;
  } catch (error) {
    ElMessage.error((error as Error).message || t('access.loadFailed'));
  } finally {
    loading.value = false;
  }
}

function formatTime(value: string): string {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} `
      + `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}

onMounted(async () => {
  try {
    const [menuList, userList] = await Promise.all([fetchMenuList(), fetchAdminUsers()]);
    menus.value = menuList;
    users.value = userList;
  } catch (error) {
    ElMessage.error((error as Error).message || t('access.loadFailed'));
  }
  await loadRecords();
});

watch([menuId, userId, range, size], () => {
  page.value = 1;
  void loadRecords();
});
</script>

<template>
  <div class="access-page">
    <h2>{{ t('access.title') }}</h2>
    <div class="filters">
      <el-select v-model="menuId" clearable :placeholder="t('access.allPages')" class="filter-select">
        <el-option v-for="menu in pageMenus()" :key="menu.id" :label="menu.name" :value="menu.id" />
      </el-select>
      <el-select v-model="userId" clearable :placeholder="t('access.allUsers')" class="filter-select">
        <el-option v-for="user in users" :key="user.id" :label="user.username" :value="user.id" />
      </el-select>
      <div class="date-block">
        <span class="date-label">{{ t('access.dateRange') }}</span>
        <el-date-picker v-model="range" type="daterange" format="YYYY/MM/DD"
                        :start-placeholder="t('access.startDate')" :end-placeholder="t('access.endDate')" />
        <el-radio-group v-model="preset" @change="applyPreset">
          <el-radio-button value="1">{{ t('access.last1Day') }}</el-radio-button>
          <el-radio-button value="7">{{ t('access.last7Days') }}</el-radio-button>
          <el-radio-button value="30">{{ t('access.last30Days') }}</el-radio-button>
          <el-radio-button value="custom">{{ t('access.custom') }}</el-radio-button>
        </el-radio-group>
      </div>
    </div>

    <el-table v-loading="loading" :data="records" stripe class="access-table">
      <el-table-column :label="t('access.index')" width="70">
        <template #default="{ $index }">{{ (page - 1) * size + $index + 1 }}</template>
      </el-table-column>
      <el-table-column prop="username" :label="t('access.username')" min-width="130" />
      <el-table-column prop="orgName" :label="t('access.orgName')" min-width="160" />
      <el-table-column prop="menuName" :label="t('access.menuName')" min-width="150">
        <template #default="{ row }">{{ row.menuName || '—' }}</template>
      </el-table-column>
      <el-table-column :label="t('access.accessTime')" min-width="180">
        <template #default="{ row }">{{ formatTime(row.updatedTime) }}</template>
      </el-table-column>
      <el-table-column prop="userIp" :label="t('access.userIp')" min-width="140" />
      <el-table-column prop="address" :label="t('access.address')" min-width="180">
        <template #default="{ row }">{{ row.address || '—' }}</template>
      </el-table-column>
    </el-table>

    <div class="pagination">
      <el-pagination v-model:current-page="page" v-model:page-size="size"
                     :page-sizes="[20, 50, 100]" :total="total"
                     layout="total, sizes, prev, pager, next, jumper"
                     @current-change="loadRecords" />
    </div>
  </div>
</template>

<style scoped>
.access-page { padding: 16px; }
.access-page h2 { margin: 0 0 16px; font-size: 18px; }
.filters { display: flex; flex-wrap: wrap; align-items: center; gap: 12px; margin-bottom: 16px; }
.filter-select { width: 180px; }
.date-block { display: flex; align-items: center; gap: 10px; margin-left: auto; }
.date-label { color: #606266; font-size: 13px; }
.access-table { width: 100%; }
.pagination { display: flex; justify-content: flex-end; margin-top: 16px; }
</style>
