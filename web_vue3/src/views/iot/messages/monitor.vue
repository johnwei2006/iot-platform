<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { ElMessage } from 'element-plus';
import { useUserStore } from '@/stores/modules/user';
import {
  getMessageDetail,
  listMessageMonitor,
  type MessageDetail,
  type MessageMonitorRow,
} from '@/api/iot/messageAdmin';

const userStore = useUserStore();
const loading = ref(false);
const detailLoading = ref(false);
const detailVisible = ref(false);
const detail = ref<MessageDetail | null>(null);
const rows = ref<MessageMonitorRow[]>([]);
const total = ref(0);
const page = ref(1);
const size = ref(20);

const filters = reactive({
  orgCode: '',
  productCode: '',
  bizType: '',
  status: '',
  creator: '',
  range: [] as string[],
});

const statusOptions = ['CREATED', 'SCHEDULED', 'SENDING', 'SENT', 'PARTIAL', 'FAILED', 'CANCELLED'];

function statusType(status?: string): string {
  if (status === 'SENT') return 'success';
  if (status === 'PARTIAL') return 'warning';
  if (status === 'FAILED') return 'danger';
  if (status === 'CANCELLED') return 'info';
  return 'primary';
}

function formatTime(value?: string) {
  if (!value) return '--';
  return value.replace('T', ' ').slice(0, 19);
}

function indexMethod(index: number) {
  return (page.value - 1) * size.value + index + 1;
}

async function load() {
  if (!userStore.superAdmin) {
    ElMessage.error('仅超级管理员可访问消息监控');
    return;
  }
  loading.value = true;
  try {
    const res = await listMessageMonitor({
      page: page.value,
      size: size.value,
      orgCode: filters.orgCode || undefined,
      productCode: filters.productCode || undefined,
      bizType: filters.bizType || undefined,
      status: filters.status || undefined,
      creator: filters.creator || undefined,
      startTime: filters.range[0] || undefined,
      endTime: filters.range[1] || undefined,
    });
    rows.value = res.data?.records ?? [];
    total.value = res.data?.total ?? 0;
  } catch {
    ElMessage.error('加载消息监控失败');
  } finally {
    loading.value = false;
  }
}

function search() {
  page.value = 1;
  void load();
}

function resetFilters() {
  filters.orgCode = '';
  filters.productCode = '';
  filters.bizType = '';
  filters.status = '';
  filters.creator = '';
  filters.range = [];
  search();
}

async function openDetail(row: MessageMonitorRow) {
  detailVisible.value = true;
  detailLoading.value = true;
  detail.value = null;
  try {
    const res = await getMessageDetail(row.messageId);
    detail.value = res.data ?? null;
  } catch {
    ElMessage.error('加载消息详情失败');
  } finally {
    detailLoading.value = false;
  }
}

onMounted(load);
</script>

<template>
  <div v-loading="loading">
    <el-card shadow="never">
      <template #header>
        <div class="head-bar">
          <span>消息监控</span>
          <el-button type="primary" @click="load">刷新</el-button>
        </div>
      </template>

      <el-form :inline="true" class="filter-bar">
        <el-form-item label="机构编码">
          <el-input v-model="filters.orgCode" clearable placeholder="精确匹配" />
        </el-form-item>
        <el-form-item label="产品编码">
          <el-input v-model="filters.productCode" clearable placeholder="如 IOT" />
        </el-form-item>
        <el-form-item label="业务类型">
          <el-input v-model="filters.bizType" clearable placeholder="如 ALARM" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="filters.status" clearable placeholder="全部" style="width: 140px">
            <el-option v-for="item in statusOptions" :key="item" :label="item" :value="item" />
          </el-select>
        </el-form-item>
        <el-form-item label="调用方">
          <el-input v-model="filters.creator" clearable placeholder="如 platform_java" />
        </el-form-item>
        <el-form-item label="创建时间">
          <el-date-picker
            v-model="filters.range"
            type="datetimerange"
            value-format="YYYY-MM-DDTHH:mm:ss"
            start-placeholder="开始"
            end-placeholder="结束"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="search">查询</el-button>
          <el-button @click="resetFilters">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table :data="rows" border stripe size="small">
        <el-table-column type="index" :index="indexMethod" label="#" width="60" />
        <el-table-column prop="orgCode" label="机构" min-width="120" show-overflow-tooltip />
        <el-table-column prop="productCode" label="产品" width="90" />
        <el-table-column prop="bizType" label="业务类型" width="110" />
        <el-table-column prop="title" label="标题" min-width="180" show-overflow-tooltip />
        <el-table-column prop="status" label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="statusType(row.status)" size="small">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="creator" label="调用方" width="130" show-overflow-tooltip />
        <el-table-column label="接收/成功/失败" width="140">
          <template #default="{ row }">
            {{ row.receiverCount }} / {{ row.sentCount }} / {{ row.failedCount }}
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" width="170">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="80" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">详情</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="size"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="load"
          @size-change="search"
        />
      </div>
    </el-card>

    <el-dialog v-model="detailVisible" title="消息详情" width="920px" destroy-on-close>
      <div v-loading="detailLoading">
        <template v-if="detail">
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="消息ID">{{ detail.message.id }}</el-descriptions-item>
            <el-descriptions-item label="机构">{{ detail.message.orgCode || '--' }}</el-descriptions-item>
            <el-descriptions-item label="标题">{{ detail.message.title || '--' }}</el-descriptions-item>
            <el-descriptions-item label="状态">{{ detail.message.status || '--' }}</el-descriptions-item>
            <el-descriptions-item label="业务">{{ detail.message.productCode }}/{{ detail.message.bizType }}/{{ detail.message.bizId }}</el-descriptions-item>
            <el-descriptions-item label="调用方">{{ detail.message.creator || '--' }}</el-descriptions-item>
            <el-descriptions-item label="模板">{{ detail.message.templateCode || '--' }}</el-descriptions-item>
            <el-descriptions-item label="幂等键">{{ detail.message.idempotencyKey || '--' }}</el-descriptions-item>
            <el-descriptions-item label="内容" :span="2">{{ detail.message.content || '--' }}</el-descriptions-item>
          </el-descriptions>

          <h4>接收人</h4>
          <el-table :data="detail.receivers" border size="small" max-height="180">
            <el-table-column prop="userId" label="用户ID" min-width="140" />
            <el-table-column prop="openid" label="OpenID" min-width="160" show-overflow-tooltip />
            <el-table-column prop="phone" label="手机号" width="130" />
            <el-table-column prop="dingTalkUserId" label="钉钉ID" min-width="140" show-overflow-tooltip />
          </el-table>

          <h4>渠道投递</h4>
          <el-table :data="detail.deliveries" border size="small" max-height="220">
            <el-table-column prop="channel" label="渠道" width="110" />
            <el-table-column prop="status" label="状态" width="100" />
            <el-table-column prop="attempts" label="尝试次数" width="90" />
            <el-table-column prop="providerMsgId" label="供应商ID" min-width="140" show-overflow-tooltip />
            <el-table-column prop="sentAt" label="发送时间" width="170">
              <template #default="{ row }">{{ formatTime(row.sentAt) }}</template>
            </el-table-column>
            <el-table-column prop="failReason" label="失败原因" min-width="180" show-overflow-tooltip />
          </el-table>

          <h4>状态流水</h4>
          <el-table :data="detail.events" border size="small" max-height="180">
            <el-table-column prop="createdAt" label="时间" width="170">
              <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
            </el-table-column>
            <el-table-column prop="fromStatus" label="从" width="110" />
            <el-table-column prop="toStatus" label="到" width="110" />
            <el-table-column prop="operator" label="操作人" width="120" />
            <el-table-column prop="deliveryId" label="投递ID" min-width="160" show-overflow-tooltip />
          </el-table>
        </template>
        <el-empty v-else description="暂无详情" />
      </div>
    </el-dialog>
  </div>
</template>

<style scoped>
.head-bar { display: flex; justify-content: space-between; align-items: center; }
.filter-bar { margin-bottom: 8px; }
.pager { display: flex; justify-content: flex-end; margin-top: 12px; }
h4 { margin: 16px 0 8px; }
</style>
